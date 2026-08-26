package com.example.learning.security;

import com.example.learning.config.AppProperties;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

class SecurityStartupValidatorTest {

    @Test
    void productionAcceptsValidJwtProxyClamavAndBooleanDryRunConfiguration() {
        MockEnvironment environment = productionEnvironment()
                .withProperty("app.upload.cleanup.dry-run", "true");

        assertDoesNotThrow(() -> new SecurityStartupValidator(environment,
                securityProperties("10.0.0.0/8", 2), appProperties(validSecret())).validate());
    }

    @Test
    void productionRejectsMalformedDryRunAndShortJwt() {
        MockEnvironment malformedDryRun = productionEnvironment()
                .withProperty("app.upload.cleanup.dry-run", "enabled");
        assertThrows(IllegalStateException.class, () -> new SecurityStartupValidator(malformedDryRun,
                securityProperties("10.0.0.0/8", 1), appProperties(validSecret())).validate());

        MockEnvironment validDryRun = productionEnvironment()
                .withProperty("app.upload.cleanup.dry-run", "false");
        assertThrows(IllegalStateException.class, () -> new SecurityStartupValidator(validDryRun,
                securityProperties("10.0.0.0/8", 1), appProperties("too-short")).validate());
    }

    @Test
    void productionRejectsMissingProxyWithOtherwiseValidRuntimeSettings() {
        MockEnvironment environment = productionEnvironment()
                .withProperty("app.upload.cleanup.dry-run", "true");
        assertThrows(IllegalStateException.class, () -> new SecurityStartupValidator(environment,
                securityProperties("", 1), appProperties(validSecret())).validate());
    }

    @Test
    void productionRejectsInvalidClamavPortWithOtherwiseValidProxySettings() {
        MockEnvironment environment = productionEnvironment()
                .withProperty("app.upload.cleanup.dry-run", "true")
                .withProperty("app.upload.clamav.port", "70000");
        assertThrows(IllegalStateException.class, () -> new SecurityStartupValidator(environment,
                securityProperties("10.0.0.0/8", 1), appProperties(validSecret())).validate());
    }

    private MockEnvironment productionEnvironment() {
        MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles("prod");
        return environment
                .withProperty("app.upload.clamav.enabled", "true")
                .withProperty("app.upload.clamav.required", "true")
                .withProperty("app.upload.clamav.host", "clamav")
                .withProperty("app.upload.clamav.port", "3310");
    }

    private SecurityProperties securityProperties(String proxies, int hops) {
        SecurityProperties properties = new SecurityProperties();
        properties.setTrustedProxies(proxies);
        properties.setTrustedProxyHops(hops);
        return properties;
    }

    private AppProperties appProperties(String secret) {
        return new AppProperties(new AppProperties.Jwt(secret, Duration.ofMinutes(30), Duration.ofDays(7)), null, null);
    }

    private String validSecret() {
        return "production-test-key-material-with-at-least-thirty-two-bytes";
    }
}
