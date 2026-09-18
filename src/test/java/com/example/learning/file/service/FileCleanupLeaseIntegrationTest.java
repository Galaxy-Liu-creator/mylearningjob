package com.example.learning.file.service;

import com.example.learning.support.AbstractMySqlRedisIntegrationTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest(properties = {
        "app.jwt.secret=test-only-jwt-secret-at-least-32-bytes-long-for-unit-contexts",
        "app.security.password.pwned-check-enabled=false",
        "app.upload.cleanup.dry-run=true"
})
class FileCleanupLeaseIntegrationTest extends AbstractMySqlRedisIntegrationTest {
    @Autowired private FileCleanupLeaseManager leaseManager;
    @Autowired private JdbcTemplate jdbcTemplate;

    @BeforeEach
    void resetLease() {
        jdbcTemplate.update("update file_cleanup_control set enabled=1,lease_owner=null,"
                + "lease_expires_at=null,lease_heartbeat_at=null where id=1");
    }

    @Test
    void onlyOneInstanceCanHoldTheDatabaseLease() {
        assertTrue(leaseManager.tryAcquire("instance-a", Duration.ofMinutes(5)));
        assertFalse(leaseManager.tryAcquire("instance-a", Duration.ofMinutes(5)),
                "同一 owner 也不得在租约未过期时重入");
        assertFalse(leaseManager.tryAcquire("instance-b", Duration.ofMinutes(5)));
        assertTrue(leaseManager.isActive("instance-a"));
        assertFalse(leaseManager.isActive("instance-b"));

        assertTrue(leaseManager.release("instance-a"));
        assertTrue(leaseManager.tryAcquire("instance-b", Duration.ofMinutes(5)));
    }

    @Test
    void expiredLeaseCanBeTakenOverButPausedCleanupCannotBeAcquired() {
        assertTrue(leaseManager.tryAcquire("instance-a", Duration.ofMinutes(5)));
        jdbcTemplate.update("update file_cleanup_control set lease_expires_at=timestampadd(second,-1,now(6)) where id=1");
        assertTrue(leaseManager.tryAcquire("instance-b", Duration.ofMinutes(5)));

        jdbcTemplate.update("update file_cleanup_control set enabled=0 where id=1");
        assertFalse(leaseManager.renew("instance-b", Duration.ofMinutes(5)));
        assertFalse(leaseManager.tryAcquire("instance-c", Duration.ofMinutes(5)));
    }
}
