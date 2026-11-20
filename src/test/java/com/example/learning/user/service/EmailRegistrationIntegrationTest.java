package com.example.learning.user.service;

import com.example.learning.common.exception.BusinessException;
import com.example.learning.common.result.ErrorCode;
import com.example.learning.security.password.PasswordPolicyService;
import com.example.learning.support.AbstractMySqlRedisIntegrationTest;
import com.example.learning.user.dto.BindingChannel;
import com.example.learning.user.dto.EmailRegisterRequest;
import com.example.learning.user.entity.User;
import com.example.learning.user.repository.EmailRegistrationRepository;
import com.example.learning.user.repository.UserRepository;
import com.example.learning.user.service.sender.CodeSender;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** Real MySQL/Flyway and Redis; only the external SMTP/password-check boundaries are replaced. */
@SpringBootTest(properties = {
        "app.jwt.secret=test-only-jwt-secret-at-least-32-bytes-long-for-unit-contexts",
        "app.security.password.pwned-check-enabled=false",
        "management.health.mail.enabled=false"
})
class EmailRegistrationIntegrationTest extends AbstractMySqlRedisIntegrationTest {
    @Autowired EmailRegistrationService service;
    @Autowired AuthService auth;
    @Autowired org.springframework.security.crypto.password.PasswordEncoder encoder;
    @Autowired UserRepository users;
    @Autowired EmailRegistrationRepository registrations;
    @Autowired StringRedisTemplate redis;
    @Autowired JdbcTemplate jdbc;
    @MockitoSpyBean RegistrationCodeStore codes;
    @MockitoBean CodeSender sender;
    @MockitoBean PasswordPolicyService passwords;
    private String username;
    private final java.util.Set<Long> extraUsers = new java.util.HashSet<>();
    private String email;
    private String ip;
    private final AtomicReference<String> delivered = new AtomicReference<>();
    private static final String PASSWORD = "Synthetic_River#Cloud_49&";

    @BeforeEach
    void prepare() {
        username = "s" + UUID.randomUUID().toString().replace("-", "").substring(0, 19);
        email = "registration-" + UUID.randomUUID() + "@example.test";
        String addressSuffix = UUID.randomUUID().toString().replace("-", "");
        ip = "2001:db8::" + addressSuffix.substring(0, 4) + ":" + addressSuffix.substring(4, 8) + ":" + addressSuffix.substring(8, 12);
        doAnswer(invocation -> { delivered.set(invocation.getArgument(2)); return null; })
                .when(sender).send(eq(BindingChannel.EMAIL), eq(email), anyString(), eq(Duration.ofMinutes(5)));
    }

    @AfterEach
    void cleanup() {
        extraUsers.forEach(id -> {
            jdbc.update("DELETE FROM auth_session WHERE user_id = ?", id);
            jdbc.update("DELETE FROM login_log WHERE user_id = ?", id);
            users.deleteById(id);
        });
        extraUsers.clear();
        users.findByEmail(email).ifPresent(user -> users.deleteById(user.getId()));
        // A test can unbind email to prove that a consumed challenge remains consumed.
        jdbc.update("DELETE FROM `user` WHERE id IN (SELECT user_id FROM email_registration WHERE email = ?)", email);
        redis.delete(java.util.List.of(RegistrationCodeStore.codeKey(email), RegistrationCodeStore.triesKey(email),
                RegistrationCodeStore.cooldownKey(email)));
    }

    private EmailRegisterRequest request(String id) {
        return new EmailRegisterRequest(email, delivered.get(), PASSWORD, "测试学习者", id, username);
    }

    @Test
    void codeIsSixDigitsLivesFiveMinutesAndHasASixtySecondCooldown() {
        assertEquals(300, service.sendCode(email, ip).expiresIn());
        assertTrue(delivered.get().matches("[0-9]{6}"));
        long ttl = redis.getExpire(RegistrationCodeStore.codeKey(email));
        assertTrue(ttl > 290 && ttl <= 300);
        assertTrue(redis.getExpire(RegistrationCodeStore.cooldownKey(email)) <= 60);
        assertEquals(ErrorCode.TOO_MANY_REQUESTS,
                assertThrows(BusinessException.class, () -> service.sendCode(email, ip)).getErrorCode());
    }

    @Test
    void expiredCodesFailOnTheServer() throws Exception {
        service.sendCode(email, ip);
        redis.expire(RegistrationCodeStore.codeKey(email), Duration.ofMillis(1));
        Thread.sleep(10);
        assertEquals(ErrorCode.VERIFY_CODE_INVALID,
                assertThrows(BusinessException.class, () -> codes.verify(email, delivered.get())).getErrorCode());
    }

    @Test
    void fiveWrongAttemptsInvalidateTheCodeAndCorrectAttemptsDoNotExtendTtl() {
        service.sendCode(email, ip);
        String wrong = delivered.get().equals("000000") ? "000001" : "000000";
        long before = redis.getExpire(RegistrationCodeStore.codeKey(email), TimeUnit.MILLISECONDS);
        codes.verify(email, delivered.get());
        assertTrue(redis.getExpire(RegistrationCodeStore.codeKey(email), TimeUnit.MILLISECONDS) <= before);
        for (int i = 0; i < 5; i++) assertThrows(BusinessException.class, () -> codes.verify(email, wrong));
        assertThrows(BusinessException.class, () -> codes.verify(email, delivered.get()));
    }

    @Test
    void resendReplacesTheOldChallengeAndCannotBeUsedForBinding() {
        service.sendCode(email, ip);
        String oldChallenge = codes.verify(email, delivered.get());
        redis.delete(RegistrationCodeStore.cooldownKey(email));
        service.sendCode(email, ip);
        assertNotEquals(oldChallenge, codes.verify(email, delivered.get()));
        assertFalse(Boolean.TRUE.equals(redis.hasKey("learning:verify:code:EMAIL:" + email)));
    }

    @Test
    void createsVerifiedAccountAndReplaysTheSameRequestAfterCodeConsumption() {
        service.sendCode(email.toUpperCase(), ip);
        EmailRegisterRequest request = request(UUID.randomUUID().toString());
        service.register(request, ip);
        User user = users.findByEmail(email).orElseThrow();
        assertEquals(username, user.getUsername());
        assertTrue(user.getEmailVerified());
        assertNotEquals(PASSWORD, user.getPassword());
        service.register(request, ip);
        assertEquals(user.getId(), registrations.findById(request.requestId()).orElseThrow().getUserId());
        assertFalse(Boolean.TRUE.equals(redis.hasKey(RegistrationCodeStore.codeKey(email))));
    }

    @Test
    void databaseFailureRollsBackTheUserAndLeavesTheCodeRetryable() {
        service.sendCode(email, ip);
        EmailRegisterRequest request = request(UUID.randomUUID().toString());
        String trigger = "email_registration_failure_" + UUID.randomUUID().toString().replace("-", "");
        jdbc.execute("CREATE TRIGGER " + trigger + " BEFORE INSERT ON email_registration FOR EACH ROW "
                + "SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'synthetic registration failure'");
        try {
            assertThrows(RuntimeException.class, () -> service.register(request, ip));
            assertTrue(users.findByEmail(email).isEmpty());
            assertTrue(registrations.findById(request.requestId()).isEmpty());
        } finally { jdbc.execute("DROP TRIGGER " + trigger); }
        service.register(request, ip);
        assertTrue(users.findByEmail(email).isPresent());
    }

    @Test
    void staleRedisCodeCannotRegisterAgainAfterUnbindingEmail() {
        service.sendCode(email, ip);
        String stale = redis.opsForValue().get(RegistrationCodeStore.codeKey(email));
        service.register(request(UUID.randomUUID().toString()), ip);
        User user = users.findByEmail(email).orElseThrow();
        user.setEmail(null);
        user.setEmailVerified(false);
        users.saveAndFlush(user);
        redis.opsForValue().set(RegistrationCodeStore.codeKey(email), stale, Duration.ofMinutes(5));
        username = "s" + UUID.randomUUID().toString().replace("-", "").substring(0, 19);
        assertEquals(ErrorCode.VERIFY_CODE_INVALID, assertThrows(BusinessException.class,
                () -> service.register(request(UUID.randomUUID().toString()), ip)).getErrorCode());
        assertTrue(users.findByEmail(email).isEmpty());
    }

    @Test
    void concurrentRegistrationsCreateExactlyOneAccount() throws Exception {
        service.sendCode(email, ip);
        CountDownLatch verified = new CountDownLatch(2);
        doAnswer(invocation -> {
            String id = (String) invocation.callRealMethod();
            verified.countDown();
            if (!verified.await(10, TimeUnit.SECONDS)) throw new IllegalStateException("verification barrier timeout");
            return id;
        }).when(codes).verify(email, delivered.get());
        try (var executor = Executors.newFixedThreadPool(2)) {
            var first = executor.submit(() -> attempt(request(UUID.randomUUID().toString())));
            var second = executor.submit(() -> attempt(request(UUID.randomUUID().toString())));
            int successes = first.get(20, TimeUnit.SECONDS) + second.get(20, TimeUnit.SECONDS);
            assertEquals(1, successes);
        }
        assertTrue(users.findByEmail(email).isPresent());
    }

    @Test
    void duplicateUsernameDoesNotConsumeCodeAndRetryCannotChangeUsername() {
        service.sendCode(email, ip);
        User taken = persisted(username, null, false);
        assertEquals(ErrorCode.CONFLICT, assertThrows(BusinessException.class,
                () -> service.register(request(UUID.randomUUID().toString()), ip)).getErrorCode());
        assertNotNull(codes.verify(email, delivered.get()));
        username = "s" + UUID.randomUUID().toString().replace("-", "").substring(0, 19);
        EmailRegisterRequest original = request(UUID.randomUUID().toString());
        service.register(original, ip);
        username = taken.getUsername();
        assertEquals(ErrorCode.CONFLICT, assertThrows(BusinessException.class,
                () -> service.register(request(original.requestId()), ip)).getErrorCode());
    }

    @Test
    void usernameAndVerifiedEmailAndVerifiedPhoneReachTheSameAccount() {
        String phone = randomPhone();
        User user = persisted(username, phone, true);
        user.setEmail(email); user.setEmailVerified(true); users.saveAndFlush(user);
        for (String identifier : java.util.List.of(username, email.toUpperCase(), phone)) {
            var result = auth.login(new com.example.learning.user.dto.LoginRequest(identifier, PASSWORD), ip, "test");
            assertEquals(user.getId(), result.user().id());
            assertEquals(username, result.user().username());
        }
    }

    @Test
    void unverifiedOrAmbiguousPhonesCannotAuthenticate() {
        String phone = randomPhone();
        User first = persisted(username, phone, false);
        assertLoginRejected(phone);
        first.setPhoneVerified(true); users.saveAndFlush(first);
        assertThrows(org.springframework.dao.DataIntegrityViolationException.class,
                () -> persisted("s" + UUID.randomUUID().toString().replace("-", "").substring(0, 19), phone, true));
        User numeric = persisted(phone, null, false);
        assertLoginRejected(phone);
        assertNotEquals(first.getId(), numeric.getId());
    }

    private void assertLoginRejected(String identifier) {
        assertEquals(ErrorCode.UNAUTHORIZED, assertThrows(BusinessException.class,
                () -> auth.login(new com.example.learning.user.dto.LoginRequest(identifier, PASSWORD), ip, "test"))
                .getErrorCode());
    }

    private String randomPhone() {
        return "138" + String.format(java.util.Locale.ROOT, "%08d", java.util.concurrent.ThreadLocalRandom.current().nextInt(100_000_000));
    }

    private User persisted(String name, String phone, boolean verified) {
        User user = new User(); user.setUsername(name); user.setPassword(encoder.encode(PASSWORD));
        user.setRole("ROLE_USER"); user.setStatus(1); user.setPhone(phone); user.setPhoneVerified(verified);
        users.saveAndFlush(user); extraUsers.add(user.getId()); return user;
    }

    private int attempt(EmailRegisterRequest request) {
        try { service.register(request, ip); return 1; }
        catch (BusinessException exception) {
            assertEquals(ErrorCode.CONFLICT, exception.getErrorCode());
            return 0;
        }
    }
}
