package com.example.learning.security;

import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.List;

/**
 * 统一封装限流计数的 Redis 原子操作。
 * 脚本会修复历史上没有 TTL 的计数键，避免永久锁定账号或 IP。
 */
@Component
@RequiredArgsConstructor
public class RedisRateLimitCounterStore {

    private static final DefaultRedisScript<Long> INCREMENT_WITH_TTL = new DefaultRedisScript<>("""
            local value = redis.call('INCR', KEYS[1])
            local ttl = redis.call('PTTL', KEYS[1])
            if ttl < 0 then
                redis.call('PEXPIRE', KEYS[1], ARGV[1])
            end
            return value
            """, Long.class);

    private final StringRedisTemplate redis;

    public String get(String redisKey) {
        return redis.opsForValue().get(redisKey);
    }

    public long incrementWithTtl(String redisKey, Duration ttl) {
        if (ttl == null || ttl.isZero() || ttl.isNegative()) {
            throw new IllegalArgumentException("限流计数 TTL 必须为正数");
        }
        Long value = redis.execute(INCREMENT_WITH_TTL, List.of(redisKey), Long.toString(ttl.toMillis()));
        if (value == null) {
            throw new IllegalStateException("Redis 限流计数器返回空值");
        }
        return value;
    }

    public void delete(String redisKey) {
        redis.delete(redisKey);
    }
}
