package com.example.learning.user.service;

import com.example.learning.common.exception.BusinessException;
import com.example.learning.common.result.ErrorCode;
import com.example.learning.security.password.PasswordPolicyService;
import com.example.learning.support.AbstractMySqlRedisIntegrationTest;
import com.example.learning.user.dto.PhoneRegisterRequest;
import com.example.learning.user.entity.User;
import com.example.learning.user.repository.PhoneRegistrationRepository;
import com.example.learning.user.repository.UserRepository;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import java.time.Duration;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** Real MySQL/Flyway and Redis. The external paid PNVS boundary is replaced. */
@SpringBootTest(properties = {"app.jwt.secret=test-only-jwt-secret-at-least-32-bytes-long-for-unit-contexts",
        "app.security.password.pwned-check-enabled=false", "management.health.mail.enabled=false"})
class PhoneRegistrationIntegrationTest extends AbstractMySqlRedisIntegrationTest {
    @Autowired PhoneRegistrationService service;
    @Autowired PhoneRegistrationCodes codes;
    @Autowired PhoneRegistrationRepository registrations;
    @Autowired UserRepository users;
    @Autowired StringRedisTemplate redis;
    @Autowired JdbcTemplate jdbc;
    @Autowired AuthService auth;
    @Autowired UserService userService;
    @MockitoBean AliyunPnvsClient provider;
    @MockitoBean PasswordPolicyService passwords;
    private String phone;
    private String username;
    private String ip;
    private String id;
    private static final String PASSWORD = "Synthetic_River#Cloud_49&";

    @BeforeEach void prepare() {
        phone = "138" + String.format(java.util.Locale.ROOT, "%08d", java.util.concurrent.ThreadLocalRandom.current().nextInt(100_000_000));
        username = "p" + UUID.randomUUID().toString().replace("-", "").substring(0, 19);
        String address = UUID.randomUUID().toString().replace("-", "");
        ip = "2001:db8::" + address.substring(0, 4) + ":" + address.substring(4, 8) + ":" + address.substring(8, 12);
        when(provider.verify(eq(phone), anyString(), eq("123456"))).thenReturn(true);
    }

    @AfterEach void cleanup() {
        jdbc.update("DELETE FROM auth_session WHERE user_id IN (SELECT id FROM `user` WHERE username=?)", username);
        jdbc.update("DELETE FROM login_log WHERE user_id IN (SELECT id FROM `user` WHERE username=?)", username);
        jdbc.update("DELETE FROM `user` WHERE username=?", username);
        redis.delete(java.util.List.of(PhoneRegistrationCodes.key("code", phone), PhoneRegistrationCodes.key("tries", phone),
                PhoneRegistrationCodes.key("cooldown", phone), PhoneRegistrationCodes.key("lock", phone)));
    }

    private void send() { var result = service.sendCode(phone, ip); id = result.verificationId(); }
    private PhoneRegisterRequest request(String requestId) {
        return new PhoneRegisterRequest(phone, "123456", PASSWORD, "学习者", requestId, username, id);
    }

    @Test void createsVerifiedPhoneAccountAndReplaysCommittedRequestWithoutCallingProviderAgain() {
        send(); var request = request(UUID.randomUUID().toString()); service.register(request, ip);
        User user = users.findByUsername(username).orElseThrow();
        assertTrue(user.getPhoneVerified()); assertEquals(phone, user.getPhone()); assertNull(user.getEmail());
        assertEquals(user.getId(), auth.login(new com.example.learning.user.dto.LoginRequest(phone, PASSWORD), ip, "test").user().id());
        service.register(request, ip);
        verify(provider, times(1)).verify(phone, id, "123456");
        assertEquals(user.getId(), registrations.findById(request.requestId()).orElseThrow().getUserId());
        assertFalse(redis.opsForValue().get(PhoneRegistrationCodes.key("code", phone)).contains("123456"));
    }

    @Test void realDatabaseRollbackKeepsVerifiedChallengeRetryable() {
        send(); var request = request(UUID.randomUUID().toString());
        String trigger = "phone_failure_" + UUID.randomUUID().toString().replace("-", "");
        jdbc.execute("CREATE TRIGGER " + trigger + " BEFORE INSERT ON phone_registration FOR EACH ROW "
                + "SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='synthetic failure'");
        try {
            assertThrows(RuntimeException.class, () -> service.register(request, ip));
            assertFalse(users.existsByUsername(username)); assertFalse(registrations.existsById(request.requestId()));
        } finally { jdbc.execute("DROP TRIGGER " + trigger); }
        service.register(request, ip);
        assertTrue(users.existsByUsername(username));
        verify(provider, times(1)).verify(phone, id, "123456");
    }

    @Test void cooldownResendAndFiveWrongAttemptsAreEnforcedByRealRedis() {
        send();
        assertEquals(ErrorCode.TOO_MANY_REQUESTS, assertThrows(BusinessException.class, () -> service.sendCode(phone, ip)).getErrorCode());
        for (int i=0; i<5; i++) assertEquals(ErrorCode.VERIFY_CODE_INVALID,
                assertThrows(BusinessException.class, () -> codes.verify(phone, id, "000000")).getErrorCode());
        assertThrows(BusinessException.class, () -> codes.verify(phone, id, "123456"));
        verify(provider, never()).verify(phone, id, "123456");
        String old = id; redis.delete(PhoneRegistrationCodes.key("cooldown", phone)); send();
        assertNotEquals(old, id);
        assertThrows(BusinessException.class, () -> codes.verify(phone, old, "123456"));
        codes.verify(phone, id, "123456");
    }

    @Test void expiredChallengeAndProviderOutageFailClosed() {
        send(); redis.delete(PhoneRegistrationCodes.key("code", phone));
        assertThrows(BusinessException.class, () -> codes.verify(phone, id, "123456"));
        redis.delete(PhoneRegistrationCodes.key("cooldown", phone));
        doThrow(new BusinessException(ErrorCode.SMS_UNAVAILABLE)).when(provider).send(eq(phone), anyString());
        assertEquals(ErrorCode.SMS_UNAVAILABLE, assertThrows(BusinessException.class, () -> service.sendCode(phone, ip)).getErrorCode());
        assertTrue(redis.opsForValue().get(PhoneRegistrationCodes.key("code", phone)).endsWith(":PENDING"));
    }

    @Test void staleProofCannotCreateAnotherAccountAfterPhoneUnbinding() {
        send(); var request = request(UUID.randomUUID().toString()); service.register(request, ip);
        jdbc.update("UPDATE `user` SET phone=NULL, phone_verified=0 WHERE username=?", username);
        String other = "p" + UUID.randomUUID().toString().replace("-", "").substring(0, 19);
        var reused = new PhoneRegisterRequest(phone, "123456", PASSWORD, null, UUID.randomUUID().toString(), other, id);
        assertEquals(ErrorCode.VERIFY_CODE_INVALID, assertThrows(BusinessException.class, () -> service.register(reused, ip)).getErrorCode());
        assertFalse(users.existsByUsername(other));
    }

    @Test void databaseUniquenessAlsoProtectsConcurrentPhoneBindings() {
        send(); service.register(request(UUID.randomUUID().toString()), ip);
        User duplicate = new User(); duplicate.setUsername("p" + UUID.randomUUID().toString().replace("-", "").substring(0, 19));
        duplicate.setPassword("synthetic"); duplicate.setPhone(phone); duplicate.setPhoneVerified(false);
        duplicate.setRole("ROLE_USER"); duplicate.setStatus(1);
        assertThrows(org.springframework.dao.DataIntegrityViolationException.class, () -> users.saveAndFlush(duplicate));
    }

    @Test void deletingPhoneAccountReleasesNumberWithoutOverflowingItsColumn() {
        send(); service.register(request(UUID.randomUUID().toString()), ip);
        User user = users.findByUsername(username).orElseThrow();
        userService.deleteAccount(user.getId(), PASSWORD);
        username = user.getUsername() + "#deleted" + user.getId();
        User deleted = users.findById(user.getId()).orElseThrow();
        assertNull(deleted.getPhone()); assertFalse(deleted.getPhoneVerified());
        redis.delete(PhoneRegistrationCodes.key("cooldown", phone));
        assertNotNull(service.sendCode(phone, ip).verificationId());
    }

    @Test void perPhoneBudgetCannotBeBypassedByChangingIp() {
        for (int i=0; i<5; i++) {
            redis.delete(PhoneRegistrationCodes.key("cooldown", phone)); service.sendCode(phone, ip + i);
        }
        redis.delete(PhoneRegistrationCodes.key("cooldown", phone));
        assertEquals(ErrorCode.TOO_MANY_REQUESTS,
                assertThrows(BusinessException.class, () -> service.sendCode(phone, ip + "other")).getErrorCode());
        verify(provider, times(5)).send(eq(phone), anyString());
    }

    @Test void simultaneousRegistrationsConsumeChallengeExactlyOnce() throws Exception {
        send();
        var start = new java.util.concurrent.CountDownLatch(1);
        try (var executor = java.util.concurrent.Executors.newFixedThreadPool(2)) {
            java.util.concurrent.Callable<Integer> attempt = () -> {
                start.await();
                try { service.register(request(UUID.randomUUID().toString()), ip); return 1; }
                catch (BusinessException exception) {
                    assertTrue(exception.getErrorCode() == ErrorCode.CONFLICT || exception.getErrorCode() == ErrorCode.TOO_MANY_REQUESTS
                            || exception.getErrorCode() == ErrorCode.VERIFY_CODE_INVALID);
                    return 0;
                }
            };
            var a = executor.submit(attempt); var b = executor.submit(attempt); start.countDown();
            assertEquals(1, a.get(20, java.util.concurrent.TimeUnit.SECONDS) + b.get(20, java.util.concurrent.TimeUnit.SECONDS));
        }
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM phone_registration WHERE phone=?", Integer.class, phone));
    }
}
