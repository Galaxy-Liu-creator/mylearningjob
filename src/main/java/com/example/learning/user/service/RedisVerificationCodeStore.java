package com.example.learning.user.service;

import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.List;

/** Redis-backed, atomic one-time verification-code consumption. */
@Component
public class RedisVerificationCodeStore {
    private static final DefaultRedisScript<Long> VERIFY_AND_CONSUME = new DefaultRedisScript<>("""
            local stored = redis.call('get', KEYS[1])
            if not stored then
              return 0
            end
            if stored == ARGV[1] then
              redis.call('del', KEYS[1])
              redis.call('del', KEYS[2])
              return 1
            end
            local tries = redis.call('incr', KEYS[2])
            if redis.call('pttl', KEYS[2]) < 0 then
              redis.call('pexpire', KEYS[2], ARGV[2])
            end
            if tries >= tonumber(ARGV[3]) then
              redis.call('del', KEYS[1])
              redis.call('del', KEYS[2])
            end
            return -tries
            """, Long.class);

    private final StringRedisTemplate redis;

    public RedisVerificationCodeStore(StringRedisTemplate redis) {
        this.redis = redis;
    }

    public VerificationResult verifyAndConsume(String codeKey, String triesKey, String submittedCode,
                                               Duration triesTtl, int maxTries) {
        Long result = redis.execute(VERIFY_AND_CONSUME, List.of(codeKey, triesKey), submittedCode,
                Long.toString(triesTtl.toMillis()), Integer.toString(maxTries));
        if (result == null) {
            throw new IllegalStateException("Redis verification script returned no result");
        }
        if (result == 1L) return VerificationResult.MATCHED;
        if (result == 0L) return VerificationResult.MISSING;
        return VerificationResult.MISMATCHED;
    }

    public enum VerificationResult {
        MATCHED,
        MISSING,
        MISMATCHED
    }
}
