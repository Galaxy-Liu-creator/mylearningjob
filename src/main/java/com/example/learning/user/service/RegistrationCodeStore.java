package com.example.learning.user.service;

import com.example.learning.common.exception.BusinessException;
import com.example.learning.common.result.ErrorCode;
import com.example.learning.security.SecurityRateLimiter;
import com.example.learning.user.dto.BindingChannel;
import com.example.learning.user.service.sender.CodeSender;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

@Component
public class RegistrationCodeStore {
    public static final Duration VALIDITY = Duration.ofMinutes(5);
    public static final Duration COOLDOWN = Duration.ofSeconds(60);
    private static final SecureRandom RANDOM = new SecureRandom();
    // Check without consuming: the MySQL transaction records verification_id uniquely.
    // A rolled-back registration can retry; a committed challenge can never register twice.
    private static final DefaultRedisScript<Long> VERIFY = new DefaultRedisScript<>("""
            local stored = redis.call('GET', KEYS[1])
            if not stored or string.sub(stored,1,36) ~= ARGV[1] then return 0 end
            if stored == ARGV[1] .. ':' .. ARGV[2] then return 1 end
            local tries = redis.call('INCR', KEYS[2])
            if redis.call('PTTL',KEYS[2]) < 0 then
                redis.call('PEXPIRE',KEYS[2],redis.call('PTTL',KEYS[1]))
            end
            if tries >= 5 then redis.call('DEL',KEYS[1],KEYS[2]) end
            return -tries
            """, Long.class);
    private static final DefaultRedisScript<Long> CLEAR = new DefaultRedisScript<>("""
            local stored = redis.call('GET',KEYS[1])
            if stored and string.sub(stored,1,36) == ARGV[1] then
                redis.call('DEL',KEYS[1],KEYS[2])
            end
            if ARGV[2] == 'delivery-failed' and redis.call('GET',KEYS[3]) == ARGV[1] then
                redis.call('DEL',KEYS[3])
            end
            return 1
            """, Long.class);

    private final StringRedisTemplate redis;
    private final CodeSender sender;
    private final SecurityRateLimiter failures;
    private final byte[] secret;

    public RegistrationCodeStore(StringRedisTemplate redis, CodeSender sender, SecurityRateLimiter failures,
            @Value("${app.jwt.secret}") String secret) {
        this.redis = redis;
        this.sender = sender;
        this.failures = failures;
        this.secret = secret.getBytes(StandardCharsets.UTF_8);
    }

    public void send(String email) {
        String id = UUID.randomUUID().toString();
        String code = String.format(Locale.ROOT, "%06d", RANDOM.nextInt(1_000_000));
        try {
            if (!Boolean.TRUE.equals(redis.opsForValue().setIfAbsent(cooldownKey(email), id, COOLDOWN))) {
                throw failures.tooManyRequests("registration_code_send");
            }
            redis.opsForValue().set(codeKey(email), id + ":" + signature(email, id, code), VALIDITY);
            redis.delete(triesKey(email));
        } catch (BusinessException exception) {
            throw exception;
        } catch (RuntimeException exception) {
            throw failures.unavailable("registration_code_send", exception);
        }
        try {
            sender.send(BindingChannel.EMAIL, email, code, VALIDITY);
        } catch (RuntimeException exception) {
            clear(email, id, true);
            throw exception;
        }
    }

    public String verify(String email, String code) {
        try {
            String value = redis.opsForValue().get(codeKey(email));
            if (value == null || value.length() != 101 || code == null || !code.matches("[0-9]{6}")) {
                throw new BusinessException(ErrorCode.VERIFY_CODE_INVALID);
            }
            String id = value.substring(0, 36);
            Long result = redis.execute(VERIFY, List.of(codeKey(email), triesKey(email)),
                    id, signature(email, id, code));
            if (result == null) throw new IllegalStateException("验证码校验返回空值");
            if (result != 1) throw new BusinessException(ErrorCode.VERIFY_CODE_INVALID);
            return id;
        } catch (BusinessException exception) {
            throw exception;
        } catch (RuntimeException exception) {
            throw failures.unavailable("registration_code_verify", exception);
        }
    }

    public void clear(String email, String id, boolean deliveryFailed) {
        try {
            Long result = redis.execute(CLEAR, List.of(codeKey(email), triesKey(email), cooldownKey(email)),
                    id, deliveryFailed ? "delivery-failed" : "registered");
            if (result == null) throw new IllegalStateException("验证码清理返回空值");
        } catch (RuntimeException exception) {
            throw failures.unavailable("registration_code_clear", exception);
        }
    }

    private String signature(String email, String id, String code) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret, "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(("REGISTER:" + email + ":" + id + ":" + code)
                    .getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException exception) {
            throw new IllegalStateException(exception);
        }
    }

    static String codeKey(String email) { return "learning:verify:register:code:" + EmailDeliveryRateLimiter.digest(email); }
    static String triesKey(String email) { return "learning:verify:register:tries:" + EmailDeliveryRateLimiter.digest(email); }
    static String cooldownKey(String email) { return "learning:verify:register:cooldown:" + EmailDeliveryRateLimiter.digest(email); }
}
