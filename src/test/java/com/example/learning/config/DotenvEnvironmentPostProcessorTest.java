package com.example.learning.config;

import me.paulschwarz.springdotenv.DotenvPropertySource;
import org.junit.jupiter.api.Test;
import org.springframework.core.env.PropertySource;
import org.springframework.core.env.StandardEnvironment;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * DotenvEnvironmentPostProcessor 单测：验证 .env 属性源被加入 Environment，
 * 且优先级低于系统环境变量（CI 用 env var 覆盖、本地用 .env 兜底的关键保证）。
 */
class DotenvEnvironmentPostProcessorTest {

    @Test
    void addsDotenvPropertySourceAfterSystemEnvironment() {
        StandardEnvironment environment = new StandardEnvironment();
        assertNull(environment.getPropertySources()
                .get(DotenvPropertySource.DOTENV_PROPERTY_SOURCE_NAME));

        new DotenvEnvironmentPostProcessor().postProcessEnvironment(environment, null);

        assertNotNull(environment.getPropertySources()
                .get(DotenvPropertySource.DOTENV_PROPERTY_SOURCE_NAME));

        List<String> names = environment.getPropertySources().stream()
                .map(PropertySource::getName)
                .toList();
        assertTrue(names.indexOf(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME)
                        < names.indexOf(DotenvPropertySource.DOTENV_PROPERTY_SOURCE_NAME),
                "dotenv 属性源必须排在系统环境变量之后（优先级更低）");
    }
}
