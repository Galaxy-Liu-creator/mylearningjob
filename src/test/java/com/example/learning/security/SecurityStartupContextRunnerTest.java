package com.example.learning.security;

import com.example.learning.config.AppProperties;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

class SecurityStartupContextRunnerTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withInitializer(context -> context.getEnvironment().setActiveProfiles("prod"))
            .withUserConfiguration(StartupConfiguration.class)
            .withPropertyValues(
                    "app.jwt.secret=production-context-runner-key-material-at-least-32-bytes",
                    "app.jwt.access-token-ttl=30m",
                    "app.jwt.refresh-token-ttl=7d",
                    "app.security.trusted-proxies=10.0.0.0/8",
                    "app.security.trusted-proxy-hops=1",
                    "app.upload.clamav.enabled=true",
                    "app.upload.clamav.required=true",
                    "app.upload.clamav.host=clamav",
                    "app.upload.clamav.port=3310",
                    "app.upload.cleanup.dry-run=true"
            );

    @Test
    void validProductionConfigurationStarts() {
        runner.run(context -> assertNull(context.getStartupFailure()));
    }

    @Test
    void invalidProductionConfigurationFailsBeforeServingRequests() {
        runner.withPropertyValues("app.upload.cleanup.dry-run=invalid")
                .run(context -> assertNotNull(context.getStartupFailure()));
    }

    @Configuration(proxyBeanMethods = false)
    @EnableConfigurationProperties({AppProperties.class, SecurityProperties.class})
    static class StartupConfiguration {
        @Bean
        SecurityStartupValidator securityStartupValidator(Environment environment,
                                                          SecurityProperties securityProperties,
                                                          AppProperties appProperties) {
            return new SecurityStartupValidator(environment, securityProperties, appProperties);
        }
    }
}
