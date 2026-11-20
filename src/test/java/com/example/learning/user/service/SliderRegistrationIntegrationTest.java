package com.example.learning.user.service;

import com.example.learning.common.exception.BusinessException;
import com.example.learning.common.result.ErrorCode;
import com.example.learning.support.AbstractMySqlRedisIntegrationTest;
import com.example.learning.user.dto.RegisterRequest;
import com.example.learning.user.dto.LoginRequest;
import com.example.learning.user.repository.AccountRegistrationRepository;
import com.example.learning.user.repository.UserRepository;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import java.util.*;
import java.util.concurrent.*;
import javax.imageio.ImageIO;
import java.io.ByteArrayInputStream;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(properties = {"app.jwt.secret=test-only-jwt-secret-at-least-32-bytes-long-for-unit-contexts",
        "app.security.password.pwned-check-enabled=false", "management.health.mail.enabled=false"})
class SliderRegistrationIntegrationTest extends AbstractMySqlRedisIntegrationTest {
    @Autowired SliderCaptchaService captcha;
    @Autowired AccountRegistrationService service;
    @Autowired AccountRegistrationRepository registrations;
    @Autowired UserRepository users;
    @Autowired AuthService auth;
    @Autowired StringRedisTemplate redis;
    @Autowired JdbcTemplate jdbc;
    private UUID requestId;
    private String username, ip;
    private final List<String> challenges = new ArrayList<>();
    private static final String PASSWORD = "Synthetic_River#Cloud_49&";

    @BeforeEach void prepare() {
        requestId = UUID.randomUUID();
        username = "s" + requestId.toString().replace("-", "").substring(0, 19);
        ip = "2001:db8:" + requestId.toString().substring(0, 4) + "::1";
    }
    @AfterEach void cleanup() {
        jdbc.update("DELETE FROM auth_session WHERE user_id IN (SELECT id FROM `user` WHERE username=?)", username);
        jdbc.update("DELETE FROM login_log WHERE user_id IN (SELECT id FROM `user` WHERE username=?)", username);
        jdbc.update("DELETE FROM `user` WHERE username=?", username);
        for (String id : challenges) redis.delete(List.of(SliderCaptchaService.key("challenge", id), SliderCaptchaService.key("verified", id)));
    }
    private String create() {
        String id = captcha.create(requestId, ip).challengeId(); challenges.add(id); return id;
    }
    private int answer(String id) {
        String value = redis.opsForValue().get(SliderCaptchaService.key("challenge", id));
        return Integer.parseInt(value.substring(value.lastIndexOf('|') + 1));
    }
    private String solve() { String id = create(); captcha.verify(UUID.fromString(id), requestId, answer(id), ip); return id; }
    private RegisterRequest request(String id) { return new RegisterRequest(username, PASSWORD, "学习者", requestId, UUID.fromString(id)); }
    private void invalid(Runnable action) { assertEquals(ErrorCode.VERIFY_CODE_INVALID, assertThrows(BusinessException.class, action::run).getErrorCode()); }

    @Test void genuineImagesAndServerAnswerCreateUnboundAccountAndUsernameLoginWorks() throws Exception {
        var puzzle = captcha.create(requestId, ip); challenges.add(puzzle.challengeId());
        var png = ImageIO.read(new ByteArrayInputStream(Base64.getDecoder().decode(puzzle.background().split(",")[1])));
        assertEquals(320, png.getWidth()); assertEquals(144, png.getHeight());
        String id = puzzle.challengeId();
        captcha.verify(UUID.fromString(id), requestId, answer(id), ip);
        service.register(request(id), ip);
        var user = users.findByUsername(username).orElseThrow();
        assertNull(user.getPhone()); assertNull(user.getEmail()); assertFalse(user.getPhoneVerified()); assertFalse(user.getEmailVerified());
        assertEquals(user.getId(), auth.login(new LoginRequest(username, PASSWORD), ip, "slider-test").user().id());
        assertEquals(user.getId(), registrations.findById(requestId.toString()).orElseThrow().getUserId());
    }

    @Test void fabricatedUnsolvedAndWrongPositionProofsCannotRegister() {
        String id = create(); int x = answer(id);
        invalid(() -> service.register(request(id), ip));
        invalid(() -> captcha.verify(UUID.fromString(id), requestId, x + 12, ip));
        invalid(() -> captcha.verify(UUID.fromString(id), requestId, x, ip));
        invalid(() -> service.register(request(UUID.randomUUID().toString()), ip));
        assertFalse(users.existsByUsername(username));
    }

    @Test void proofIsBoundToRequestAndIpAndExpires() {
        String id = solve();
        invalid(() -> captcha.assertVerified(id, UUID.randomUUID(), ip));
        invalid(() -> captcha.assertVerified(id, requestId, "203.0.113.19"));
        assertTrue(redis.getExpire(SliderCaptchaService.key("verified", id)) > 0);
        redis.delete(SliderCaptchaService.key("verified", id));
        invalid(() -> service.register(request(id), ip));
        String expired = create(); redis.delete(SliderCaptchaService.key("challenge", expired));
        invalid(() -> captcha.verify(UUID.fromString(expired), requestId, 150, ip));
    }

    @Test void committedRequestReplaysAfterRedisExpiryAndRejectsChangedPayload() {
        String id = solve(); var original = request(id); service.register(original, ip);
        redis.delete(SliderCaptchaService.key("verified", id));
        service.register(original, ip);
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM account_registration WHERE request_id=?", Integer.class, requestId.toString()));
        assertEquals(ErrorCode.CONFLICT, assertThrows(BusinessException.class, () -> service.register(
                new RegisterRequest(username, "Different_Password#4962", "学习者", requestId, UUID.fromString(id)), ip)).getErrorCode());
        String reused = id;
        invalid(() -> service.register(new RegisterRequest("OtherScholar49", PASSWORD, null, UUID.randomUUID(), UUID.fromString(reused)), ip));
    }

    @Test void databaseRollbackLeavesProofRetryableWithoutOrphanUser() {
        String id = solve(); String trigger = "slider_failure_" + UUID.randomUUID().toString().replace("-", "");
        jdbc.execute("CREATE TRIGGER " + trigger + " BEFORE INSERT ON account_registration FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='synthetic failure'");
        try {
            assertThrows(RuntimeException.class, () -> service.register(request(id), ip));
            assertFalse(users.existsByUsername(username)); assertFalse(registrations.existsById(requestId.toString()));
        } finally { jdbc.execute("DROP TRIGGER " + trigger); }
        service.register(request(id), ip); assertTrue(users.existsByUsername(username));
    }

    @Test void concurrentExactRetriesCreateOneAccountAndOneConsumptionRecord() throws Exception {
        String id = solve(); var ready = new CountDownLatch(2); var start = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(2)) {
            Callable<Boolean> action = () -> { ready.countDown(); assertTrue(start.await(10, TimeUnit.SECONDS)); service.register(request(id), ip); return true; };
            var a = pool.submit(action); var b = pool.submit(action); assertTrue(ready.await(10, TimeUnit.SECONDS)); start.countDown();
            assertTrue(a.get(30, TimeUnit.SECONDS)); assertTrue(b.get(30, TimeUnit.SECONDS));
        }
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM `user` WHERE username=?", Integer.class, username));
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM account_registration WHERE challenge_id=?", Integer.class, id));
    }

    @Test void passwordPolicyRemainsEnforcedBeforeAccountCreation() {
        String id = solve();
        assertThrows(BusinessException.class, () -> service.register(new RegisterRequest(username, "password1234", null, requestId, UUID.fromString(id)), ip));
        assertFalse(users.existsByUsername(username));
    }

    @Test void phoneSliderSavesUnverifiedNumberAndDoesNotEnablePhoneLogin() {
        String phone = "138" + String.format(java.util.Locale.ROOT, "%08d", ThreadLocalRandom.current().nextInt(100_000_000));
        String id = solve();
        var payload = new RegisterRequest(username, PASSWORD, "学习者", requestId, UUID.fromString(id), phone);
        service.register(payload, ip);
        var user = users.findByUsername(username).orElseThrow();
        assertEquals(phone, user.getPhone()); assertFalse(user.getPhoneVerified());
        assertEquals(user.getId(), auth.login(new LoginRequest(username, PASSWORD), ip, "phone-slider-test").user().id());
        assertEquals(ErrorCode.UNAUTHORIZED, assertThrows(BusinessException.class,
                () -> auth.login(new LoginRequest(phone, PASSWORD), ip, "test")).getErrorCode());
        service.register(payload, ip);
        assertEquals(ErrorCode.CONFLICT, assertThrows(BusinessException.class, () -> service.register(
                new RegisterRequest(username, PASSWORD, "学习者", requestId, UUID.fromString(id), "13900000000"), ip)).getErrorCode());
    }

    @Test void claimedPhoneCannotReplaceAnExistingVerifiedBinding() {
        String phone = "139" + String.format(java.util.Locale.ROOT, "%08d", ThreadLocalRandom.current().nextInt(100_000_000));
        var existing = new com.example.learning.user.entity.User();
        existing.setUsername("v" + UUID.randomUUID().toString().replace("-", "").substring(0, 19));
        existing.setPassword("synthetic"); existing.setRole("ROLE_USER"); existing.setStatus(1);
        existing.setPhone(phone); existing.setPhoneVerified(true);
        users.saveAndFlush(existing);
        try {
            String id = solve();
            assertEquals(ErrorCode.CONFLICT, assertThrows(BusinessException.class, () -> service.register(
                    new RegisterRequest(username, PASSWORD, null, requestId, UUID.fromString(id), phone), ip)).getErrorCode());
            assertFalse(users.existsByUsername(username));
            assertEquals(existing.getId(), users.findTop2ByPhoneAndPhoneVerifiedTrue(phone).getFirst().getId());
        } finally { users.deleteById(existing.getId()); }
    }

    @Test void challengeCreationHasAnIpBudgetInRealRedis() {
        for (int i = 0; i < 60; i++) create();
        assertEquals(ErrorCode.TOO_MANY_REQUESTS, assertThrows(BusinessException.class, this::create).getErrorCode());
    }
}
