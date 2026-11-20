package com.example.learning.user.service;

import com.example.learning.common.exception.BusinessException;
import com.example.learning.common.result.ErrorCode;
import com.example.learning.security.RedisRateLimitCounterStore;
import com.example.learning.security.SecurityRateLimiter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

/** Redis holds short-lived challenges/proofs; MySQL uniquely records final consumption. */
@Component
public class PhoneRegistrationCodes {
    private static final DefaultRedisScript<Long> REPLACE = new DefaultRedisScript<>("""
            if redis.call('GET',KEYS[1]) ~= ARGV[1] then return 0 end
            local ttl=redis.call('PTTL',KEYS[1])
            if ttl <= 0 then return 0 end
            redis.call('SET',KEYS[1],ARGV[2],'PX',ttl)
            return 1
            """, Long.class);
    private static final DefaultRedisScript<Long> UNLOCK = new DefaultRedisScript<>("""
            if redis.call('GET',KEYS[1]) == ARGV[1] then return redis.call('DEL',KEYS[1]) end
            return 0
            """, Long.class);
    private static final DefaultRedisScript<Long> WRONG = new DefaultRedisScript<>("""
            local value=redis.call('GET',KEYS[1])
            if not value or string.sub(value,1,36) ~= ARGV[1] then return 0 end
            local ttl=redis.call('PTTL',KEYS[1])
            if ttl <= 0 then return 0 end
            local tries=redis.call('INCR',KEYS[2])
            redis.call('PEXPIRE',KEYS[2],ttl)
            if tries >= 5 then redis.call('DEL',KEYS[1],KEYS[2]) end
            return tries
            """, Long.class);
    private final StringRedisTemplate redis;
    private final RedisRateLimitCounterStore counters;
    private final SecurityRateLimiter failures;
    private final AliyunPnvsClient provider;
    private final PnvsProperties properties;
    private final byte[] secret;

    public PhoneRegistrationCodes(StringRedisTemplate redis, RedisRateLimitCounterStore counters,
            SecurityRateLimiter failures, AliyunPnvsClient provider, PnvsProperties properties,
            @Value("${app.jwt.secret}") String secret) {
        this.redis = redis;
        this.counters = counters;
        this.failures = failures;
        this.provider = provider;
        this.properties = properties;
        this.secret = secret.getBytes(StandardCharsets.UTF_8);
    }

    public String send(String phone, String ip) {
        provider.requireEnabled();
        return locked(phone, () -> {
            String id = UUID.randomUUID().toString();
            if (!Boolean.TRUE.equals(redis.opsForValue().setIfAbsent(key("cooldown", phone), id, Duration.ofSeconds(60)))) {
                throw failures.tooManyRequests("sms_registration_send");
            }
            budget("phone-hour:" + EmailDeliveryRateLimiter.digest(phone), properties.perPhoneHour(), Duration.ofHours(1));
            budget("phone-day:" + EmailDeliveryRateLimiter.digest(phone), properties.perPhoneDay(), Duration.ofDays(1));
            budget("ip-hour:" + EmailDeliveryRateLimiter.digest(ip), properties.perIpHour(), Duration.ofHours(1));
            budget("global-day", properties.globalDay(), Duration.ofDays(1));
            String pending = id + ":PENDING";
            redis.opsForValue().set(key("code", phone), pending, Duration.ofSeconds(300));
            redis.delete(key("tries", phone));
            // Failure stays explicit; retain cooldown/budget after ambiguous delivery.
            provider.send(phone, id);
            if (!Long.valueOf(1).equals(redis.execute(REPLACE, List.of(key("code", phone)), pending, id + ":READY"))) {
                throw failures.unavailable("sms_registration_send", new IllegalStateException("Challenge expired during delivery"));
            }
            return id;
        });
    }

    public void verify(String phone, String id, String code) {
        provider.requireEnabled();
        locked(phone, () -> {
            String stored = redis.opsForValue().get(key("code", phone));
            if (stored == null || !stored.startsWith(id + ":") || stored.endsWith(":PENDING")) throw invalid();
            String proof = id + ":" + signature(phone, id, code);
            if (stored.length() == proof.length()) {
                if (!MessageDigest.isEqual(stored.getBytes(StandardCharsets.UTF_8), proof.getBytes(StandardCharsets.UTF_8))) {
                    wrong(phone, id);
                }
                return null;
            }
            if (!stored.equals(id + ":READY")) throw invalid();
            if (!provider.verify(phone, id, code)) wrong(phone, id);
            // Cache only an HMAC after PNVS PASS. Do not consume before the DB transaction commits.
            if (!Long.valueOf(1).equals(redis.execute(REPLACE, List.of(key("code", phone)), stored, proof))) throw invalid();
            return null;
        });
    }

    private void wrong(String phone, String id) {
        if (redis.execute(WRONG, List.of(key("code", phone), key("tries", phone)), id) == null) {
            throw new IllegalStateException("Missing Redis verification result");
        }
        throw invalid();
    }

    private void budget(String suffix, long limit, Duration ttl) {
        if (counters.incrementWithTtl("security:sms:" + suffix, ttl) > limit) {
            throw failures.tooManyRequests("sms_registration_send");
        }
    }

    private <T> T locked(String phone, Supplier<T> action) {
        String token = UUID.randomUUID().toString();
        String lock = key("lock", phone);
        boolean acquired = false;
        try {
            acquired = Boolean.TRUE.equals(redis.opsForValue().setIfAbsent(lock, token, Duration.ofSeconds(30)));
            if (!acquired) throw failures.tooManyRequests("sms_registration_busy");
            return action.get();
        } catch (BusinessException exception) {
            throw exception;
        } catch (RuntimeException exception) {
            throw failures.unavailable("sms_registration_codes", exception);
        } finally {
            if (acquired) {
                try {
                    if (redis.execute(UNLOCK, List.of(lock), token) == null) throw new IllegalStateException("Missing Redis unlock result");
                } catch (RuntimeException exception) {
                    throw failures.unavailable("sms_registration_unlock", exception);
                }
            }
        }
    }

    private String signature(String phone, String id, String code) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret, "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(("PHONE_REGISTER:" + phone + ":" + id + ":" + code)
                    .getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException exception) { throw new IllegalStateException(exception); }
    }

    static String key(String kind, String phone) {
        return "learning:verify:phone-register:" + kind + ":" + EmailDeliveryRateLimiter.digest(phone);
    }

    private static BusinessException invalid() { return new BusinessException(ErrorCode.VERIFY_CODE_INVALID); }
}
