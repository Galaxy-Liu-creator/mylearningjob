package com.example.learning.security;

import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.List;

/**
 * Refresh Token 服务端存储（Redis，key: refresh:{uid}），支持原子轮换式刷新。
 * rotate() 使用 Lua 脚本保证"比对旧 token + 写入新 token"原子执行，防止并发重放攻击。
 */
@Component
public class RefreshTokenStore {

    private static final String KEY_PREFIX = "refresh:";

    /** Lua 脚本：原子"比对旧 token 并替换为新 token" */
    private static final String ROTATE_SCRIPT = """
            local current = redis.call('GET', KEYS[1])
            if current == ARGV[1] then
                redis.call('SET', KEYS[1], ARGV[2], 'PX', ARGV[3])
                return 1
            end
            return 0
            """;

    private final StringRedisTemplate redisTemplate;
    private final DefaultRedisScript<Long> rotateScript;

    public RefreshTokenStore(StringRedisTemplate redisTemplate) {
        this.redisTemplate = redisTemplate;
        this.rotateScript = new DefaultRedisScript<>(ROTATE_SCRIPT, Long.class);
    }

    /** 保存（登录时首次保存） */
    public void save(Long uid, String refreshToken, Duration ttl) {
        redisTemplate.opsForValue().set(key(uid), refreshToken, ttl);
    }

    /** 原子轮换：比对 oldToken，匹配则替换为 newToken，返回是否成功 */
    public boolean rotate(Long uid, String oldToken, String newToken, Duration ttl) {
        Long result = redisTemplate.execute(
                rotateScript,
                List.of(key(uid)),
                oldToken,
                newToken,
                String.valueOf(ttl.toMillis())
        );
        return result != null && result == 1L;
    }

    /** 注销 / 封禁踢下线 */
    public void delete(Long uid) {
        redisTemplate.delete(key(uid));
    }

    private String key(Long uid) {
        return KEY_PREFIX + uid;
    }
}
