package com.example.learning.file.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.health.contributor.Health;
import org.springframework.boot.health.contributor.HealthIndicator;
import org.springframework.stereotype.Component;

/** 仅报告实际 clamd 连通性；病毒库新鲜度由 freshclam 侧的外部监控负责。 */
@Component("clamav")
public class ClamAvHealthIndicator implements HealthIndicator {

    private final ClamAvMalwareScanner scanner;
    private final boolean required;

    public ClamAvHealthIndicator(ClamAvMalwareScanner scanner,
                                 @Value("${app.upload.clamav.required:false}") boolean required) {
        this.scanner = scanner;
        this.required = required;
    }

    @Override
    public Health health() {
        ClamAvMalwareScanner.HealthSnapshot snapshot = scanner.healthCheck();
        if (!snapshot.enabled()) {
            return required ? Health.down().withDetail("reason", "scanner_required_but_disabled").build()
                    : Health.up().withDetail("enabled", false).build();
        }
        if (!snapshot.reachable()) {
            return required ? Health.down().withDetail("reason", "scanner_unreachable").build()
                    : Health.up().withDetail("reachable", false).build();
        }
        Health.Builder builder = Health.up().withDetail("reachable", true);
        if (snapshot.version() != null) {
            builder.withDetail("version", snapshot.version());
        }
        return builder.build();
    }
}
