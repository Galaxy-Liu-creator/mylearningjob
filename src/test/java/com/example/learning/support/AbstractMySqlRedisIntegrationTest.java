package com.example.learning.support;

import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.lifecycle.Startables;

import java.util.stream.Stream;

/**
 * 需要完整 Spring 上下文的集成测试共用真实 MySQL 8 与 Redis 7。
 *
 * <p>容器在整个 Gradle 测试 JVM 内复用，避免 Spring Context cache 指向已停止的容器；
 * Testcontainers 的 Ryuk 负责在 JVM/进程结束后回收资源。</p>
 */
@ActiveProfiles("test")
public abstract class AbstractMySqlRedisIntegrationTest {

    protected static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.0")
            .withDatabaseName("learning_test")
            .withUsername("learning")
            .withPassword("learning");

    protected static final GenericContainer<?> REDIS = new GenericContainer<>("redis:7")
            .withExposedPorts(6379);

    static {
        Startables.deepStart(Stream.of(MYSQL, REDIS)).join();
    }

    @DynamicPropertySource
    static void registerContainerProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", MYSQL::getJdbcUrl);
        registry.add("spring.datasource.username", MYSQL::getUsername);
        registry.add("spring.datasource.password", MYSQL::getPassword);
        registry.add("spring.data.redis.host", REDIS::getHost);
        registry.add("spring.data.redis.port", () -> REDIS.getMappedPort(6379));
    }
}
