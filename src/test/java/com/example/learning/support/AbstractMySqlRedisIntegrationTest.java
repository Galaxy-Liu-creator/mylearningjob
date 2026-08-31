package com.example.learning.support;

import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * 需要完整 Spring 上下文的集成测试共用真实 MySQL 8 与 Redis 7。
 *
 * <p>依赖来源由 {@link TestBackend} 决定：本地已配置 {@code TEST_DB_HOST} 时连
 * {@code docker compose} 起的长期容器，否则由 Testcontainers 拉起一次性容器（CI 走这条）。
 * 两种模式都经 {@code @DynamicPropertySource} 注入，优先级高于 {@code .env} 与 yml，
 * 因此不会意外落到 {@code application.yml} 默认的本机开发库。</p>
 */
@ActiveProfiles("test")
public abstract class AbstractMySqlRedisIntegrationTest {

    @DynamicPropertySource
    static void registerBackendProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", TestBackend::jdbcUrl);
        registry.add("spring.datasource.username", TestBackend::username);
        registry.add("spring.datasource.password", TestBackend::password);
        registry.add("spring.data.redis.host", TestBackend::redisHost);
        registry.add("spring.data.redis.port", TestBackend::redisPort);
        registry.add("spring.data.redis.password", TestBackend::redisPassword);
    }
}
