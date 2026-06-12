package com.example.learning.config;

import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.cache.CacheKeyPrefix;
import org.springframework.data.redis.cache.RedisCacheConfiguration;
import org.springframework.data.redis.cache.RedisCacheManager;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.serializer.RedisSerializationContext;

import java.time.Duration;

/**
 * 缓存配置：默认 TTL 10 分钟；看板 / 趋势 / 个人统计单独 5 分钟。
 *
 * <p>值序列化器使用 JDK 序列化（Spring 默认）。注意 spring-boot-devtools 的 RestartClassLoader
 * 会导致"同名类跨加载器强转 ClassCastException"，已在 application.yml 禁用 restart（生产环境本不启用）。
 * 若需开发期热重启，改用 JRebel 或 spring-devtools.restart.exclude 排除缓存相关类。
 */
@Configuration
@EnableCaching
public class CacheConfig {

    public static final String CACHE_CATEGORIES = "categories";
    public static final String CACHE_STUDY_STATS = "studyStats";
    public static final String CACHE_ADMIN_OVERVIEW = "adminOverview";
    public static final String CACHE_ADMIN_TREND = "adminTrend";

    @Bean
    public CacheManager cacheManager(RedisConnectionFactory connectionFactory) {
        RedisCacheConfiguration defaults = RedisCacheConfiguration.defaultCacheConfig()
                .computePrefixWith(CacheKeyPrefix.prefixed("learning:cache:"))
                .entryTtl(Duration.ofMinutes(10));

        Duration statsTtl = Duration.ofMinutes(5);
        var perCache = java.util.Map.of(
                CACHE_STUDY_STATS, defaults.entryTtl(statsTtl),
                CACHE_ADMIN_OVERVIEW, defaults.entryTtl(statsTtl),
                CACHE_ADMIN_TREND, defaults.entryTtl(statsTtl));

        return RedisCacheManager.builder(connectionFactory)
                .cacheDefaults(defaults)
                .withInitialCacheConfigurations(perCache)
                .build();
    }
}
