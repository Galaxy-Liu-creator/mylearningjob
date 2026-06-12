package com.example.learning.security;

import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Access token blacklist backed by Redis, with a small in-process TTL cache to
 * reduce repeated Redis reads for recently revoked tokens.
 */
@Component
public class TokenBlacklist {

    private static final String KEY_PREFIX = "blacklist:";
    private static final Duration LOCAL_CACHE_TTL = Duration.ofMinutes(1);
    private static final int MAX_LOCAL_CACHE_SIZE = 10_000;

    private final StringRedisTemplate redisTemplate;
    private final Map<String, Long> localCache = new ConcurrentHashMap<>();

    public TokenBlacklist(StringRedisTemplate redisTemplate) {
        this.redisTemplate = redisTemplate;
    }

    public void add(String jti, Duration remainingTtl) {
        if (jti == null || remainingTtl == null || remainingTtl.isNegative() || remainingTtl.isZero()) {
            return;
        }
        redisTemplate.opsForValue().set(KEY_PREFIX + jti, "1", remainingTtl);
        putLocal(jti);
    }

    public boolean contains(String jti) {
        if (jti == null) {
            return false;
        }
        if (isLocalHit(jti)) {
            return true;
        }
        boolean inRedis = Boolean.TRUE.equals(redisTemplate.hasKey(KEY_PREFIX + jti));
        if (inRedis) {
            putLocal(jti);
        }
        return inRedis;
    }

    private boolean isLocalHit(String jti) {
        Long expiresAt = localCache.get(jti);
        if (expiresAt == null) {
            return false;
        }
        if (expiresAt > System.nanoTime()) {
            return true;
        }
        localCache.remove(jti, expiresAt);
        return false;
    }

    private void putLocal(String jti) {
        if (localCache.size() >= MAX_LOCAL_CACHE_SIZE) {
            cleanupExpiredLocalEntries();
        }
        if (localCache.size() < MAX_LOCAL_CACHE_SIZE) {
            localCache.put(jti, System.nanoTime() + LOCAL_CACHE_TTL.toNanos());
        }
    }

    private void cleanupExpiredLocalEntries() {
        long now = System.nanoTime();
        localCache.entrySet().removeIf(entry -> entry.getValue() <= now);
    }
}
