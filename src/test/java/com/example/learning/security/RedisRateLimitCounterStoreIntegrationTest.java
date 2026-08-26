package com.example.learning.security;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.data.redis.connection.RedisStandaloneConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 真实 Redis 的 Lua/TTL 回归。仅 CI Redis 服务显式启用，开发机不依赖本地 Redis。
 */
@Tag("redis-integration")
@EnabledIfEnvironmentVariable(named = "REDIS_INTEGRATION", matches = "true")
class RedisRateLimitCounterStoreIntegrationTest {

    private LettuceConnectionFactory connectionFactory;
    private StringRedisTemplate redis;
    private RedisRateLimitCounterStore store;
    private String key;

    @BeforeEach
    void setUp() {
        String host = System.getenv().getOrDefault("REDIS_HOST", "127.0.0.1");
        int port = Integer.parseInt(System.getenv().getOrDefault("REDIS_PORT", "6379"));
        connectionFactory = new LettuceConnectionFactory(new RedisStandaloneConfiguration(host, port));
        connectionFactory.afterPropertiesSet();
        redis = new StringRedisTemplate(connectionFactory);
        redis.afterPropertiesSet();
        store = new RedisRateLimitCounterStore(redis);
        key = "security:test:rate:" + UUID.randomUUID();
    }

    @AfterEach
    void tearDown() {
        if (redis != null && key != null) {
            redis.delete(key);
        }
        if (connectionFactory != null) {
            connectionFactory.destroy();
        }
    }

    @Test
    void incrementCreatesTtlAndDoesNotExtendTheExistingWindow() throws Exception {
        assertEquals(1L, store.incrementWithTtl(key, Duration.ofSeconds(10)));
        long firstTtl = redis.getExpire(key, TimeUnit.MILLISECONDS);
        assertTrue(firstTtl > 0, "首次原子计数必须创建 TTL");

        Thread.sleep(25);
        assertEquals(2L, store.incrementWithTtl(key, Duration.ofSeconds(10)));
        long secondTtl = redis.getExpire(key, TimeUnit.MILLISECONDS);
        assertTrue(secondTtl > 0 && secondTtl < firstTtl, "第二次自增不得重置固定窗口 TTL");
    }

    @Test
    void incrementRepairsAHistoricalCounterWithoutTtl() {
        redis.opsForValue().set(key, "8");
        assertEquals(-1L, redis.getExpire(key, TimeUnit.MILLISECONDS));

        assertEquals(9L, store.incrementWithTtl(key, Duration.ofSeconds(10)));
        assertTrue(redis.getExpire(key, TimeUnit.MILLISECONDS) > 0, "无 TTL 的历史键必须被脚本修复");
    }
}
