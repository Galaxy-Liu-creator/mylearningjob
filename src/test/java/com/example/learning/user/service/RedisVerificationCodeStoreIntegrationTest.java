package com.example.learning.user.service;

import com.example.learning.support.TestBackend;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.connection.RedisStandaloneConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RedisVerificationCodeStoreIntegrationTest {
    private LettuceConnectionFactory connectionFactory;
    private StringRedisTemplate redis;
    private RedisVerificationCodeStore store;
    private String codeKey;
    private String triesKey;

    @BeforeEach
    void setUp() {
        RedisStandaloneConfiguration configuration =
                new RedisStandaloneConfiguration(TestBackend.redisHost(), TestBackend.redisPort());
        if (!TestBackend.redisPassword().isEmpty()) {
            configuration.setPassword(TestBackend.redisPassword());
        }
        connectionFactory = new LettuceConnectionFactory(configuration);
        connectionFactory.afterPropertiesSet();
        redis = new StringRedisTemplate(connectionFactory);
        redis.afterPropertiesSet();
        store = new RedisVerificationCodeStore(redis);
        String suffix = UUID.randomUUID().toString();
        codeKey = "security:test:verify:code:" + suffix;
        triesKey = "security:test:verify:tries:" + suffix;
    }

    @AfterEach
    void tearDown() {
        if (redis != null) {
            redis.delete(codeKey);
            redis.delete(triesKey);
        }
        if (connectionFactory != null) connectionFactory.destroy();
    }

    @Test
    void twoConcurrentRequestsCanConsumeTheCodeOnlyOnce() throws Exception {
        redis.opsForValue().set(codeKey, "123456", Duration.ofMinutes(1));
        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        try {
            Future<RedisVerificationCodeStore.VerificationResult> first = executor.submit(() -> {
                ready.countDown();
                assertTrue(start.await(5, TimeUnit.SECONDS));
                return store.verifyAndConsume(codeKey, triesKey, "123456", Duration.ofMinutes(1), 5);
            });
            Future<RedisVerificationCodeStore.VerificationResult> second = executor.submit(() -> {
                ready.countDown();
                assertTrue(start.await(5, TimeUnit.SECONDS));
                return store.verifyAndConsume(codeKey, triesKey, "123456", Duration.ofMinutes(1), 5);
            });
            assertTrue(ready.await(5, TimeUnit.SECONDS));
            start.countDown();

            long matched = java.util.stream.Stream.of(first.get(), second.get())
                    .filter(result -> result == RedisVerificationCodeStore.VerificationResult.MATCHED)
                    .count();
            assertEquals(1L, matched);
            assertFalse(Boolean.TRUE.equals(redis.hasKey(codeKey)));
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void fifthMismatchInvalidatesTheCodeWithinTheSameScript() {
        redis.opsForValue().set(codeKey, "123456", Duration.ofMinutes(1));
        for (int attempt = 0; attempt < 5; attempt++) {
            assertEquals(RedisVerificationCodeStore.VerificationResult.MISMATCHED,
                    store.verifyAndConsume(codeKey, triesKey, "000000", Duration.ofMinutes(1), 5));
        }
        assertFalse(Boolean.TRUE.equals(redis.hasKey(codeKey)));
        assertFalse(Boolean.TRUE.equals(redis.hasKey(triesKey)));
    }
}
