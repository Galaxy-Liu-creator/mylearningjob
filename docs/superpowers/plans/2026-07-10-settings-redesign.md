# 个人设置页重设计 实施计划

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task.（本仓库 AI 中转站不支持子代理调用，必须走 inline 执行。）Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 重做 `/study/profile` 为侧栏分区布局，新增邮箱/手机验证码绑定（mock 发送）、整站暗色主题与字号偏好、顶栏日夜快捷切换。

**Architecture:** 后端在现有 `UserController`（`/api/users/me` 族）下挂 3 个绑定端点，新增 `VerifyCodeService`（StringRedisTemplate，键前缀 `learning:verify:`）；前端新增 Pinia `preference` store 驱动 `html.dark` class 与 `--ea-zoom` 变量，tokens.css 增加暗色 token 全套覆写，ProfileView 拆为容器 + 4 个分区组件。

**Tech Stack:** Spring Boot 3 (JPA+Flyway+Redis, jakarta validation, Gradle) / Vue 3.5 + TS + Pinia 2 + Element Plus 2.9 + Vite 6

## Global Constraints

- 设计文档：`docs/superpowers/specs/2026-07-09-settings-redesign-design.md`（本计划的唯一需求来源）
- 后端包根：`com.example.learning`；响应包装 `Result<T>`；业务异常 `BusinessException(ErrorCode)`
- 错误码：40003=验证码错误或已失效(HTTP 400)、42900=发送过于频繁(HTTP 429)、40900=已被他人绑定(HTTP 409，复用 CONFLICT)。注意设计文档 §5 写的"40001"是笔误，§3.4 明确 40001 已被占用，一律用 40003
- Redis 键：`learning:verify:code|cooldown|tries:{channel}:{target}`；code TTL 10min、cooldown 60s、错误尝试 ≥5 次作废
- **不加 DB 唯一索引**（存量可能重复），唯一性在服务层校验
- Mock 发送：`log.info("[MOCK-VERIFY] channel={} target={} code={}", ...)`，不接真实邮件/短信
- 前端 localStorage 键：`ea_theme`（system/light/dark）、`ea_font_scale`（s/m/l/xl → zoom 0.9/1.0/1.1/1.2）
- 暗色配色按设计文档 §4.2 表格逐值落地（深墨绿底 #0B1917 + 提亮青 #3BAE9C）
- 契约变化：`UpdateProfileRequest`/`UpdateProfileDTO` 删除 `email`；`UserVO` 增 `phone/emailVerified/phoneVerified` 且邮箱/手机号**后端脱敏**返回
- 测试命令：后端 `./gradlew test`；前端 `npm run build`（含 vue-tsc）
- 提交习惯：中文 conventional commits（参考 git log 风格）

---

### Task 1: V7 迁移 + User 实体绑定字段

**Files:**
- Create: `src/main/resources/db/migration/V7__user_binding.sql`
- Modify: `src/main/java/com/example/learning/user/entity/User.java`

**Interfaces:**
- Produces: `User.getPhone()/setPhone(String)`、`User.getEmailVerified()/setEmailVerified(Boolean)`、`User.getPhoneVerified()/setPhoneVerified(Boolean)`（Lombok @Getter/@Setter 生成）

- [ ] **Step 1: 写迁移脚本**

```sql
-- 账号绑定：手机号 + 邮箱/手机验证标记。
-- 存量邮箱（老表单填写）保持 email_verified=0，界面显示"未验证"并引导重新验证。
-- 不加唯一索引：存量数据可能存在重复邮箱，唯一性由绑定时服务层校验（冲突返回 40900）。
ALTER TABLE `user`
  ADD COLUMN `phone` varchar(20) DEFAULT NULL,
  ADD COLUMN `email_verified` tinyint(1) NOT NULL DEFAULT 0,
  ADD COLUMN `phone_verified` tinyint(1) NOT NULL DEFAULT 0;
```

- [ ] **Step 2: User 实体加字段**（`avatar` 字段后插入）

```java
    @Column(length = 20)
    private String phone;

    @Column(name = "email_verified", nullable = false)
    private Boolean emailVerified = false;

    @Column(name = "phone_verified", nullable = false)
    private Boolean phoneVerified = false;
```

- [ ] **Step 3: 编译 + 既有测试回归**

Run: `./gradlew compileJava test --tests "com.example.learning.user.*"`
Expected: BUILD SUCCESSFUL（ddl-auto=validate 只在运行期校验，启动验证放 Task 11）

- [ ] **Step 4: Commit** `feat(user): V7 迁移增加 phone/email_verified/phone_verified 字段`

---

### Task 2: ErrorCode 扩充 + VerifyCodeService（TDD）

**Files:**
- Modify: `src/main/java/com/example/learning/common/result/ErrorCode.java`
- Create: `src/main/java/com/example/learning/user/dto/BindingChannel.java`
- Create: `src/main/java/com/example/learning/user/service/VerifyCodeService.java`
- Test: `src/test/java/com/example/learning/user/service/VerifyCodeServiceTest.java`

**Interfaces:**
- Produces: `VerifyCodeService.send(BindingChannel, String target)`（冷却中抛 42900）、`VerifyCodeService.verify(BindingChannel, String target, String code)`（错/过期抛 40003，成功删键）；`ErrorCode.VERIFY_CODE_INVALID`、`ErrorCode.TOO_MANY_REQUESTS`；`enum BindingChannel { EMAIL, PHONE }`

- [ ] **Step 1: ErrorCode 加两项**（`DATA_NOT_READY` 后追加）

```java
    /** 账号绑定 */
    VERIFY_CODE_INVALID(40003, 400, "验证码错误或已失效"),
    TOO_MANY_REQUESTS(42900, 429, "发送过于频繁，请稍后再试");
```

- [ ] **Step 2: BindingChannel 枚举**

```java
package com.example.learning.user.dto;

/** 绑定通道：邮箱 / 手机号 */
public enum BindingChannel { EMAIL, PHONE }
```

- [ ] **Step 3: 写失败测试**（纯 Mockito，mock `StringRedisTemplate` + `ValueOperations<String,String>`，风格对齐 `AuthServiceTest`）

```java
package com.example.learning.user.service;

import com.example.learning.common.exception.BusinessException;
import com.example.learning.common.result.ErrorCode;
import com.example.learning.user.dto.BindingChannel;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.time.Duration;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** VerifyCodeService 单元测试：发送冷却 / 校验 / 错误累计作废。 */
@ExtendWith(MockitoExtension.class)
class VerifyCodeServiceTest {

    private static final String CODE_KEY = "learning:verify:code:EMAIL:a@b.com";
    private static final String COOLDOWN_KEY = "learning:verify:cooldown:EMAIL:a@b.com";
    private static final String TRIES_KEY = "learning:verify:tries:EMAIL:a@b.com";

    @Mock private StringRedisTemplate redisTemplate;
    @Mock private ValueOperations<String, String> valueOps;

    private VerifyCodeService service;

    @BeforeEach
    void setUp() {
        lenient().when(redisTemplate.opsForValue()).thenReturn(valueOps);
        service = new VerifyCodeService(redisTemplate);
    }

    @Test
    void send_writesCodeWithTtlAndCooldown() {
        when(valueOps.setIfAbsent(eq(COOLDOWN_KEY), eq("1"), eq(Duration.ofSeconds(60)))).thenReturn(true);

        service.send(BindingChannel.EMAIL, "a@b.com");

        verify(valueOps).set(eq(CODE_KEY), matches("\\d{6}"), eq(Duration.ofMinutes(10)));
        verify(redisTemplate).delete(TRIES_KEY);
    }

    @Test
    void send_inCooldown_throws42900() {
        when(valueOps.setIfAbsent(eq(COOLDOWN_KEY), eq("1"), any(Duration.class))).thenReturn(false);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.send(BindingChannel.EMAIL, "a@b.com"));

        assertEquals(ErrorCode.TOO_MANY_REQUESTS, ex.getErrorCode());
        verify(valueOps, never()).set(anyString(), anyString(), any(Duration.class));
    }

    @Test
    void verify_correctCode_deletesKeys() {
        when(valueOps.get(CODE_KEY)).thenReturn("123456");

        assertDoesNotThrow(() -> service.verify(BindingChannel.EMAIL, "a@b.com", "123456"));

        verify(redisTemplate).delete(CODE_KEY);
        verify(redisTemplate).delete(TRIES_KEY);
    }

    @Test
    void verify_expiredCode_throws40003() {
        when(valueOps.get(CODE_KEY)).thenReturn(null);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.verify(BindingChannel.EMAIL, "a@b.com", "123456"));

        assertEquals(ErrorCode.VERIFY_CODE_INVALID, ex.getErrorCode());
    }

    @Test
    void verify_wrongCode_throws40003AndCountsTries() {
        when(valueOps.get(CODE_KEY)).thenReturn("123456");
        when(valueOps.increment(TRIES_KEY)).thenReturn(1L);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.verify(BindingChannel.EMAIL, "a@b.com", "000000"));

        assertEquals(ErrorCode.VERIFY_CODE_INVALID, ex.getErrorCode());
        verify(redisTemplate, never()).delete(CODE_KEY);
    }

    @Test
    void verify_fifthWrongTry_invalidatesCode() {
        when(valueOps.get(CODE_KEY)).thenReturn("123456");
        when(valueOps.increment(TRIES_KEY)).thenReturn(5L);

        assertThrows(BusinessException.class,
                () -> service.verify(BindingChannel.EMAIL, "a@b.com", "000000"));

        verify(redisTemplate).delete(CODE_KEY);
        verify(redisTemplate).delete(TRIES_KEY);
    }
}
```

- [ ] **Step 4: 跑测试确认失败**

Run: `./gradlew test --tests "com.example.learning.user.service.VerifyCodeServiceTest"`
Expected: 编译失败（VerifyCodeService 不存在）

- [ ] **Step 5: 实现 VerifyCodeService**

```java
package com.example.learning.user.service;

import com.example.learning.common.exception.BusinessException;
import com.example.learning.common.result.ErrorCode;
import com.example.learning.user.dto.BindingChannel;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.time.Duration;

/**
 * 账号绑定验证码服务（演示环境 mock 发送：验证码打印到后端日志，不接真实邮件/短信）。
 * Redis 键：learning:verify:code|cooldown|tries:{channel}:{target}
 */
@Slf4j
@Service
public class VerifyCodeService {

    static final Duration CODE_TTL = Duration.ofMinutes(10);
    static final Duration COOLDOWN_TTL = Duration.ofSeconds(60);
    static final int MAX_TRIES = 5;

    private static final String CODE_KEY = "learning:verify:code:%s:%s";
    private static final String COOLDOWN_KEY = "learning:verify:cooldown:%s:%s";
    private static final String TRIES_KEY = "learning:verify:tries:%s:%s";

    private final StringRedisTemplate redisTemplate;
    private final SecureRandom random = new SecureRandom();

    public VerifyCodeService(StringRedisTemplate redisTemplate) {
        this.redisTemplate = redisTemplate;
    }

    /** 发送验证码：60s 冷却（setIfAbsent 原子占位），重置错误计数 */
    public void send(BindingChannel channel, String target) {
        Boolean acquired = redisTemplate.opsForValue()
                .setIfAbsent(COOLDOWN_KEY.formatted(channel, target), "1", COOLDOWN_TTL);
        if (!Boolean.TRUE.equals(acquired)) {
            throw new BusinessException(ErrorCode.TOO_MANY_REQUESTS);
        }
        String code = "%06d".formatted(random.nextInt(1_000_000));
        redisTemplate.opsForValue().set(CODE_KEY.formatted(channel, target), code, CODE_TTL);
        redisTemplate.delete(TRIES_KEY.formatted(channel, target));
        log.info("[MOCK-VERIFY] channel={} target={} code={}", channel, target, code);
    }

    /** 校验验证码：错误累计 ≥5 次作废该码；成功后立即删除（一次性） */
    public void verify(BindingChannel channel, String target, String code) {
        String codeKey = CODE_KEY.formatted(channel, target);
        String triesKey = TRIES_KEY.formatted(channel, target);
        String stored = redisTemplate.opsForValue().get(codeKey);
        if (stored == null || !stored.equals(code)) {
            if (stored != null) {
                Long tries = redisTemplate.opsForValue().increment(triesKey);
                if (tries != null && tries == 1L) {
                    redisTemplate.expire(triesKey, CODE_TTL);
                }
                if (tries != null && tries >= MAX_TRIES) {
                    redisTemplate.delete(codeKey);
                    redisTemplate.delete(triesKey);
                }
            }
            throw new BusinessException(ErrorCode.VERIFY_CODE_INVALID);
        }
        redisTemplate.delete(codeKey);
        redisTemplate.delete(triesKey);
    }
}
```

- [ ] **Step 6: 跑测试确认通过**

Run: `./gradlew test --tests "com.example.learning.user.service.VerifyCodeServiceTest"`
Expected: PASS（6 个用例）

- [ ] **Step 7: Commit** `feat(user): 验证码服务(Redis mock 发送/60s 冷却/5 次错码作废) + 40003/42900 错误码`

---

### Task 3: 绑定端点 + UserVO 脱敏 + UpdateProfileRequest 删 email（TDD）

**Files:**
- Create: `src/main/java/com/example/learning/user/dto/SendVerifyCodeRequest.java`
- Create: `src/main/java/com/example/learning/user/dto/BindAccountRequest.java`
- Modify: `src/main/java/com/example/learning/user/dto/UserVO.java`
- Modify: `src/main/java/com/example/learning/user/dto/UpdateProfileRequest.java`（删 email 字段）
- Modify: `src/main/java/com/example/learning/user/repository/UserRepository.java`
- Modify: `src/main/java/com/example/learning/user/service/UserService.java`
- Modify: `src/main/java/com/example/learning/user/controller/UserController.java`
- Test: `src/test/java/com/example/learning/user/service/UserServiceTest.java`（新建）

**Interfaces:**
- Consumes: Task 2 的 `VerifyCodeService.send/verify`、`BindingChannel`
- Produces: `POST /api/users/me/verify-code`、`POST /api/users/me/binding`、`DELETE /api/users/me/binding/{channel}`；`UserVO(Long id, String username, String nickname, String email, String phone, boolean emailVerified, boolean phoneVerified, String avatar, String role, LocalDateTime createdAt)`（email/phone 脱敏）；`UserService.sendBindingCode/bind/unbind`

- [ ] **Step 1: 写失败测试** `UserServiceTest`（Mockito；先 `grep -rn "new UserVO(" src/` 确认没有其他构造点）

```java
package com.example.learning.user.service;

import com.example.learning.common.exception.BusinessException;
import com.example.learning.common.result.ErrorCode;
import com.example.learning.file.service.FileStorage;
import com.example.learning.user.dto.BindAccountRequest;
import com.example.learning.user.dto.BindingChannel;
import com.example.learning.user.dto.SendVerifyCodeRequest;
import com.example.learning.user.dto.UserVO;
import com.example.learning.user.entity.User;
import com.example.learning.user.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/** UserService 绑定/解绑/脱敏 单元测试。 */
@ExtendWith(MockitoExtension.class)
class UserServiceTest {

    @Mock private UserRepository userRepository;
    @Mock private PasswordEncoder passwordEncoder;
    @Mock private FileStorage fileStorage;
    @Mock private VerifyCodeService verifyCodeService;

    private UserService userService;

    @BeforeEach
    void setUp() {
        userService = new UserService(userRepository, passwordEncoder, fileStorage, verifyCodeService);
    }

    private User user(Long id) {
        User user = new User();
        user.setId(id);
        user.setUsername("alice");
        user.setPassword("ENCODED");
        user.setRole("ROLE_USER");
        user.setStatus(1);
        return user;
    }

    // ===== 发送验证码 =====

    @Test
    void sendBindingCode_invalidPhone_throwsParamError() {
        BusinessException ex = assertThrows(BusinessException.class, () ->
                userService.sendBindingCode(1L, new SendVerifyCodeRequest(BindingChannel.PHONE, "12345")));
        assertEquals(ErrorCode.PARAM_ERROR, ex.getErrorCode());
        verifyNoInteractions(verifyCodeService);
    }

    @Test
    void sendBindingCode_validEmail_delegates() {
        userService.sendBindingCode(1L, new SendVerifyCodeRequest(BindingChannel.EMAIL, "a@b.com"));
        verify(verifyCodeService).send(BindingChannel.EMAIL, "a@b.com");
    }

    // ===== 绑定 =====

    @Test
    void bind_emailSuccess_setsVerifiedAndMasks() {
        when(userRepository.existsByEmailAndIdNot("stu@example.com", 1L)).thenReturn(false);
        User u = user(1L);
        when(userRepository.findById(1L)).thenReturn(Optional.of(u));
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

        UserVO vo = userService.bind(1L, new BindAccountRequest(BindingChannel.EMAIL, "stu@example.com", "123456"));

        verify(verifyCodeService).verify(BindingChannel.EMAIL, "stu@example.com", "123456");
        assertEquals("stu@example.com", u.getEmail());
        assertTrue(u.getEmailVerified());
        assertEquals("stu***@example.com", vo.email());
        assertTrue(vo.emailVerified());
    }

    @Test
    void bind_phoneSuccess_setsVerifiedAndMasks() {
        when(userRepository.existsByPhoneAndIdNot("13800000000", 1L)).thenReturn(false);
        User u = user(1L);
        when(userRepository.findById(1L)).thenReturn(Optional.of(u));
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

        UserVO vo = userService.bind(1L, new BindAccountRequest(BindingChannel.PHONE, "13800000000", "123456"));

        assertEquals("13800000000", u.getPhone());
        assertTrue(u.getPhoneVerified());
        assertEquals("138****0000", vo.phone());
    }

    @Test
    void bind_targetTakenByOther_throwsConflict() {
        when(userRepository.existsByEmailAndIdNot("stu@example.com", 1L)).thenReturn(true);

        BusinessException ex = assertThrows(BusinessException.class, () ->
                userService.bind(1L, new BindAccountRequest(BindingChannel.EMAIL, "stu@example.com", "123456")));

        assertEquals(ErrorCode.CONFLICT, ex.getErrorCode());
        verify(userRepository, never()).save(any());
    }

    @Test
    void bind_wrongCode_propagates40003() {
        doThrow(new BusinessException(ErrorCode.VERIFY_CODE_INVALID))
                .when(verifyCodeService).verify(BindingChannel.EMAIL, "stu@example.com", "000000");

        BusinessException ex = assertThrows(BusinessException.class, () ->
                userService.bind(1L, new BindAccountRequest(BindingChannel.EMAIL, "stu@example.com", "000000")));

        assertEquals(ErrorCode.VERIFY_CODE_INVALID, ex.getErrorCode());
        verify(userRepository, never()).save(any());
    }

    // ===== 解绑 =====

    @Test
    void unbind_clearsFieldAndFlag() {
        User u = user(1L);
        u.setEmail("stu@example.com");
        u.setEmailVerified(true);
        when(userRepository.findById(1L)).thenReturn(Optional.of(u));
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

        UserVO vo = userService.unbind(1L, BindingChannel.EMAIL);

        assertNull(u.getEmail());
        assertFalse(u.getEmailVerified());
        assertNull(vo.email());
    }

    // ===== 脱敏 =====

    @Test
    void maskEmail_shortLocalPart() {
        assertEquals("ab***@x.com", UserVO.maskEmail("ab@x.com"));
        assertNull(UserVO.maskEmail(null));
    }
}
```

- [ ] **Step 2: 跑测试确认编译失败**

Run: `./gradlew test --tests "com.example.learning.user.service.UserServiceTest"`

- [ ] **Step 3: 实现**

`SendVerifyCodeRequest.java`：

```java
package com.example.learning.user.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public record SendVerifyCodeRequest(
        @NotNull(message = "channel 不能为空") BindingChannel channel,
        @NotBlank(message = "target 不能为空") String target) {
}
```

`BindAccountRequest.java`：

```java
package com.example.learning.user.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public record BindAccountRequest(
        @NotNull(message = "channel 不能为空") BindingChannel channel,
        @NotBlank(message = "target 不能为空") String target,
        @NotBlank(message = "code 不能为空") String code) {
}
```

`UserVO.java` 重写：

```java
package com.example.learning.user.dto;

import com.example.learning.user.entity.User;

import java.time.LocalDateTime;

/**
 * 契约 0.5：UserVO。邮箱/手机号脱敏返回（stu***@example.com / 138****0000），前端不再自行脱敏。
 */
public record UserVO(Long id, String username, String nickname, String email, String phone,
                     boolean emailVerified, boolean phoneVerified,
                     String avatar, String role, LocalDateTime createdAt) {

    public static UserVO from(User user) {
        return new UserVO(user.getId(), user.getUsername(), user.getNickname(),
                maskEmail(user.getEmail()), maskPhone(user.getPhone()),
                Boolean.TRUE.equals(user.getEmailVerified()), Boolean.TRUE.equals(user.getPhoneVerified()),
                user.getAvatar(), user.getRole(), user.getCreatedAt());
    }

    static String maskEmail(String email) {
        if (email == null || email.isBlank()) {
            return null;
        }
        int at = email.indexOf('@');
        if (at <= 0) {
            return "***";
        }
        return email.substring(0, Math.min(3, at)) + "***" + email.substring(at);
    }

    static String maskPhone(String phone) {
        if (phone == null || phone.isBlank()) {
            return null;
        }
        if (phone.length() != 11) {
            return "***";
        }
        return phone.substring(0, 3) + "****" + phone.substring(7);
    }
}
```

`UpdateProfileRequest.java`（邮箱此后只走验证码流程变更）：

```java
package com.example.learning.user.dto;

import jakarta.validation.constraints.Size;

public record UpdateProfileRequest(
        @Size(max = 50, message = "昵称最长50字符") String nickname) {
}
```

`UserRepository.java` 增：

```java
    boolean existsByEmailAndIdNot(String email, Long id);

    boolean existsByPhoneAndIdNot(String phone, Long id);
```

`UserService.java`：构造器注入 `VerifyCodeService verifyCodeService`；`updateProfile` 删除 email 分支；新增：

```java
    private static final Pattern EMAIL_PATTERN = Pattern.compile("^[\\w.+-]+@[\\w-]+(\\.[\\w-]+)+$");
    private static final Pattern PHONE_PATTERN = Pattern.compile("^1[3-9]\\d{9}$");

    /** 发送绑定验证码（channel 决定 target 格式校验） */
    public void sendBindingCode(Long userId, SendVerifyCodeRequest request) {
        validateTarget(request.channel(), request.target());
        verifyCodeService.send(request.channel(), request.target());
    }

    /** 校验验证码并绑定/更换（覆盖旧值，置 verified） */
    @Transactional
    public UserVO bind(Long userId, BindAccountRequest request) {
        validateTarget(request.channel(), request.target());
        verifyCodeService.verify(request.channel(), request.target(), request.code());
        boolean taken = request.channel() == BindingChannel.EMAIL
                ? userRepository.existsByEmailAndIdNot(request.target(), userId)
                : userRepository.existsByPhoneAndIdNot(request.target(), userId);
        if (taken) {
            throw new BusinessException(ErrorCode.CONFLICT,
                    request.channel() == BindingChannel.EMAIL ? "该邮箱已被其他账号绑定" : "该手机号已被其他账号绑定");
        }
        User user = getUser(userId);
        if (request.channel() == BindingChannel.EMAIL) {
            user.setEmail(request.target());
            user.setEmailVerified(true);
        } else {
            user.setPhone(request.target());
            user.setPhoneVerified(true);
        }
        return UserVO.from(userRepository.save(user));
    }

    /** 解绑：清空字段与 verified 标记 */
    @Transactional
    public UserVO unbind(Long userId, BindingChannel channel) {
        User user = getUser(userId);
        if (channel == BindingChannel.EMAIL) {
            user.setEmail(null);
            user.setEmailVerified(false);
        } else {
            user.setPhone(null);
            user.setPhoneVerified(false);
        }
        return UserVO.from(userRepository.save(user));
    }

    private void validateTarget(BindingChannel channel, String target) {
        boolean ok = channel == BindingChannel.EMAIL
                ? target.length() <= 100 && EMAIL_PATTERN.matcher(target).matches()
                : PHONE_PATTERN.matcher(target).matches();
        if (!ok) {
            throw new BusinessException(ErrorCode.PARAM_ERROR,
                    channel == BindingChannel.EMAIL ? "邮箱格式不正确" : "手机号格式不正确");
        }
    }
```

`UserController.java` 增（import `DeleteMapping/PathVariable` 与新 DTO）：

```java
    /** 2.5 发送绑定验证码（演示环境：验证码输出到后端日志） */
    @PostMapping("/me/verify-code")
    public Result<Void> sendVerifyCode(@Valid @RequestBody SendVerifyCodeRequest request) {
        userService.sendBindingCode(SecurityUtils.currentUserId(), request);
        return Result.ok();
    }

    /** 2.6 校验并绑定/更换 */
    @PostMapping("/me/binding")
    public Result<UserVO> bind(@Valid @RequestBody BindAccountRequest request) {
        return Result.ok(userService.bind(SecurityUtils.currentUserId(), request));
    }

    /** 2.7 解绑 */
    @DeleteMapping("/me/binding/{channel}")
    public Result<UserVO> unbind(@PathVariable BindingChannel channel) {
        return Result.ok(userService.unbind(SecurityUtils.currentUserId(), channel));
    }
```

同时：注释 `2.2 修改昵称/邮箱` 改为 `2.2 修改昵称`。

- [ ] **Step 4: 全量后端测试**

Run: `./gradlew test`
Expected: PASS（若 LoginView/AuthService 相关测试因 UserVO 断言字段变化而失败，修正测试断言而非实现）

- [ ] **Step 5: Commit** `feat(user): 邮箱/手机验证码绑定端点 + UserVO 脱敏 + 资料表单移除邮箱`

---

### Task 4: 前端偏好基座（preference store + FOUC + zoom）

**Files:**
- Create: `frontend/src/stores/preference.ts`
- Modify: `frontend/index.html`（head 内联防闪白脚本）
- Modify: `frontend/src/main.ts`（EP dark css-vars + element.css + store init）
- Create: `frontend/src/styles/element.css`
- Modify: `frontend/src/styles/tokens.css`（html zoom 一行，暗色块放 Task 5）

**Interfaces:**
- Produces: `usePreferenceStore()`：state `theme: 'system'|'light'|'dark'`、`fontScale: 's'|'m'|'l'|'xl'`；getter `effectiveDark: boolean`；actions `init()/setTheme()/toggleDark()/setFontScale()`；导出 `FONT_SCALE_MAP`

- [ ] **Step 1: preference store**

```ts
import { defineStore } from 'pinia'

export type ThemePreference = 'system' | 'light' | 'dark'
export type FontScale = 's' | 'm' | 'l' | 'xl'

const THEME_KEY = 'ea_theme'
const FONT_KEY = 'ea_font_scale'

/** 四档字号 → 整站 zoom 缩放（微信"字体大小"同款行为） */
export const FONT_SCALE_MAP: Record<FontScale, number> = { s: 0.9, m: 1, l: 1.1, xl: 1.2 }

function readTheme(): ThemePreference {
  const v = localStorage.getItem(THEME_KEY)
  return v === 'light' || v === 'dark' ? v : 'system'
}

function readFontScale(): FontScale {
  const v = localStorage.getItem(FONT_KEY)
  return v === 's' || v === 'l' || v === 'xl' ? v : 'm'
}

export const usePreferenceStore = defineStore('preference', {
  state: () => ({
    theme: readTheme(),
    fontScale: readFontScale(),
    systemDark: window.matchMedia('(prefers-color-scheme: dark)').matches,
  }),

  getters: {
    effectiveDark: (state) =>
      state.theme === 'dark' || (state.theme === 'system' && state.systemDark),
  },

  actions: {
    /** 应用入口调用一次：挂系统主题监听并应用当前偏好 */
    init() {
      window
        .matchMedia('(prefers-color-scheme: dark)')
        .addEventListener('change', (e) => {
          this.systemDark = e.matches
          this.apply()
        })
      this.apply()
    },

    setTheme(theme: ThemePreference) {
      this.theme = theme
      localStorage.setItem(THEME_KEY, theme)
      this.apply()
    },

    /** 顶栏快捷切换：点按 = 显式设 light/dark（覆盖"跟随系统"） */
    toggleDark() {
      this.setTheme(this.effectiveDark ? 'light' : 'dark')
    },

    setFontScale(scale: FontScale) {
      this.fontScale = scale
      localStorage.setItem(FONT_KEY, scale)
      this.apply()
    },

    apply() {
      document.documentElement.classList.toggle('dark', this.effectiveDark)
      document.documentElement.style.setProperty('--ea-zoom', String(FONT_SCALE_MAP[this.fontScale]))
    },
  },
})
```

- [ ] **Step 2: index.html 防闪白脚本**（`<title>` 之后、`</head>` 前插入；与 store 的 apply 逻辑保持一致）

```html
    <script>
      // 防闪白（FOUC）：Vue 挂载前读偏好直接设 html.dark 与 --ea-zoom
      ;(function () {
        try {
          var theme = localStorage.getItem('ea_theme')
          var dark =
            theme === 'dark' ||
            ((theme === null || theme === 'system') &&
              window.matchMedia('(prefers-color-scheme: dark)').matches)
          if (dark) document.documentElement.classList.add('dark')
          var map = { s: '0.9', m: '1', l: '1.1', xl: '1.2' }
          var scale = map[localStorage.getItem('ea_font_scale')] || '1'
          if (scale !== '1') document.documentElement.style.setProperty('--ea-zoom', scale)
        } catch (e) {}
      })()
    </script>
```

- [ ] **Step 3: tokens.css 加 zoom**（`html {}` 规则内加一行）

```css
html {
  -webkit-text-size-adjust: 100%;
  scroll-behavior: smooth;
  zoom: var(--ea-zoom, 1); /* 字号偏好：整体缩放（Chrome/Edge/Firefox 126+/Safari 已标准化） */
}
```

- [ ] **Step 4: styles/element.css 新建**（EP 品牌色对齐 + 暗色校准）

```css
/* =========================================================
   Element Plus 品牌对齐：主色对齐品牌青（日/夜两套），
   暗色下再校准背景/描边到品牌 token（html.dark 由偏好 store 控制）
   ========================================================= */
:root {
  --el-color-primary: var(--primary-600);
  --el-color-primary-light-3: var(--primary-500);
  --el-color-primary-light-5: #7fb5ad;
  --el-color-primary-light-7: var(--primary-100);
  --el-color-primary-light-8: var(--primary-100);
  --el-color-primary-light-9: var(--primary-50);
  --el-color-primary-dark-2: var(--primary-700);
}

html.dark {
  --el-color-primary-light-5: #2a6e63;
  --el-bg-color: var(--bg-surface);
  --el-bg-color-page: var(--bg-page);
  --el-bg-color-overlay: #16302b;
  --el-border-color: var(--border-200);
  --el-border-color-light: var(--border-200);
  --el-border-color-lighter: #1e3833;
  --el-text-color-primary: var(--text-900);
  --el-text-color-regular: var(--text-700);
  --el-text-color-secondary: var(--text-500);
  --el-fill-color-blank: var(--bg-surface);
  --el-fill-color-light: var(--primary-50);
}
```

- [ ] **Step 5: main.ts 接线**

```ts
import { createApp } from 'vue'
import { createPinia } from 'pinia'
import ElementPlus from 'element-plus'
import zhCn from 'element-plus/es/locale/lang/zh-cn'
import 'element-plus/dist/index.css'
import 'element-plus/theme-chalk/dark/css-vars.css'
import '@/styles/tokens.css'
import '@/styles/element.css'
import App from './App.vue'
import router from './router'
import { usePreferenceStore } from '@/stores/preference'

const app = createApp(App)

app.use(createPinia())
app.use(router)
app.use(ElementPlus, { locale: zhCn })

// 偏好（主题/字号）：挂载前应用，避免闪烁；index.html 内联脚本已做首帧兜底
usePreferenceStore().init()

app.mount('#app')
```

- [ ] **Step 6: 构建验证**

Run: `cd frontend && npm run build`
Expected: vue-tsc 无错误，构建成功

- [ ] **Step 7: Commit** `feat(theme): 偏好 store(主题/字号)+FOUC 防闪白+EP 暗色基座+整站 zoom 字号`

---

### Task 5: tokens.css 暗色 token 全套覆写

**Files:**
- Modify: `frontend/src/styles/tokens.css`（`:root` 块之后插入 `html.dark` 块及配套适配）

**Interfaces:**
- Produces: `html.dark` 下全部色彩 token 覆写（供全站与 Task 8/9 组件直接生效）

- [ ] **Step 1: 在 `:root {}` 结束后插入**

```css
/* =========================================================
   夜间主题：深墨绿底 + 提亮青强调（非纯黑冷灰），金铜点缀微提亮。
   由 html.dark 激活（偏好 store / index.html 前置脚本控制）。
   ========================================================= */
html.dark {
  --ink-900: #071210;
  --ink-800: #0d201d;
  --primary-700: #4cc0ae;   /* 暗色下 hover 提亮 */
  --primary-600: #3bae9c;
  --primary-500: #2f9788;
  --primary-100: #183a34;
  --primary-50:  #12312c;
  --accent-500:  #d9ac5c;
  --accent-100:  #3a2f1b;
  --bg-page:     #0b1917;
  --bg-surface:  #122522;
  --border-200:  #26433d;
  --text-900:    #ecf4f1;
  --text-700:    #c2d2ce;
  --text-500:    #89a19b;
  --success-600: #4caf87;
  --danger-600:  #e07b72;
  --warning-600: #d9a254;
  --on-dark:     #f2f7f5;
  --on-dark-muted: rgba(242, 247, 245, 0.64);
  --shadow-card: 0 1px 2px rgba(0, 0, 0, 0.3), 0 4px 16px rgba(0, 0, 0, 0.35);
  --shadow-lift: 0 8px 30px rgba(0, 0, 0, 0.5);

  color-scheme: dark; /* 原生控件（滚动条/输入框自动填充）跟随暗色 */
}
```

- [ ] **Step 2: 暗色下的选区/骨架屏/滚动条适配**（追加到文件对应区块附近）

```css
html.dark ::selection {
  background: var(--primary-100);
  color: var(--text-900);
}

html.dark .ea-skeleton { background: #1b332f; }
html.dark .ea-skeleton::after {
  background: linear-gradient(90deg, transparent, rgba(255, 255, 255, 0.08), transparent);
}

@media (pointer: fine) {
  html.dark ::-webkit-scrollbar-thumb {
    background: #2e4a44;
    border-color: var(--bg-page);
  }
  html.dark ::-webkit-scrollbar-thumb:hover { background: #3d5f57; }
}
```

- [ ] **Step 3: 手动验证**：`cd frontend && npm run dev`，浏览器控制台执行 `document.documentElement.classList.add('dark')`，确认页面整体转暗、无大面积白块（个别页面残留写死色值属 Task 9 范围）

- [ ] **Step 4: Commit** `feat(theme): tokens.css 夜间主题全套 token 覆写(深墨绿+提亮青)`

---

### Task 6: 顶栏日/夜快捷切换（StudyLayout + PublicLayout）

**Files:**
- Modify: `frontend/src/layouts/StudyLayout.vue`（`.topbar-user` 内、user-chip 前加按钮）
- Modify: `frontend/src/layouts/PublicLayout.vue`（`.header-actions` 内第一个元素位置加按钮，登录/未登录都显示）

**Interfaces:**
- Consumes: Task 4 `usePreferenceStore().toggleDark()` / `effectiveDark`

- [ ] **Step 1: 两个布局各加按钮**。script 增加：

```ts
import { Moon, Sun } from 'lucide-vue-next'
import { usePreferenceStore } from '@/stores/preference'

const preferenceStore = usePreferenceStore()
```

template（StudyLayout 放 `.topbar-user` 开头；PublicLayout 放 `.header-actions` 开头）：

```vue
<button
  type="button"
  class="theme-toggle"
  :aria-label="preferenceStore.effectiveDark ? '切换到日间模式' : '切换到夜间模式'"
  @click="preferenceStore.toggleDark()"
>
  <Sun v-if="preferenceStore.effectiveDark" :size="18" :stroke-width="1.75" />
  <Moon v-else :size="18" :stroke-width="1.75" />
</button>
```

两文件 style 各加（对齐现有 `.logout-btn` 的观感）：

```css
.theme-toggle {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 36px;
  height: 36px;
  border-radius: 50%;
  color: var(--text-500);
  transition: all var(--dur-fast) var(--ease-out);
}

.theme-toggle:hover {
  color: var(--primary-600);
  background: var(--primary-50);
}
```

- [ ] **Step 2: 手动验证**：dev 页面点按钮，整站日/夜切换、刷新后保持
- [ ] **Step 3: Commit** `feat(theme): 顶部导航栏日/夜快捷切换(学习中心+公共布局)`

---

### Task 7: 前端 API 层与类型契约更新

**Files:**
- Modify: `frontend/src/types/api.d.ts`（UserVO 增字段、UpdateProfileDTO 删 email）
- Modify: `frontend/src/api/user.ts`（增 3 个函数）

**Interfaces:**
- Consumes: Task 3 的后端端点
- Produces: `sendVerifyCode({channel,target}): Promise<null>`、`bindAccount({channel,target,code}): Promise<UserVO>`、`unbindAccount(channel): Promise<UserVO>`、`type BindingChannel = 'EMAIL' | 'PHONE'`

- [ ] **Step 1: types/api.d.ts**

```ts
export interface UserVO {
  id: number
  username: string
  nickname: string
  /** 后端脱敏返回，如 stu***@example.com */
  email: string | null
  /** 后端脱敏返回，如 138****0000 */
  phone: string | null
  emailVerified: boolean
  phoneVerified: boolean
  avatar: string | null
  role: Role
  createdAt: string
}

export interface UpdateProfileDTO {
  nickname?: string
}
```

- [ ] **Step 2: api/user.ts 追加**

```ts
export type BindingChannel = 'EMAIL' | 'PHONE'

/** 2.5 发送绑定验证码（演示环境：验证码在后端日志查看） */
export function sendVerifyCode(data: { channel: BindingChannel; target: string }): Promise<null> {
  return post<null>('/api/users/me/verify-code', data)
}

/** 2.6 校验并绑定/更换 */
export function bindAccount(data: { channel: BindingChannel; target: string; code: string }): Promise<UserVO> {
  return post<UserVO>('/api/users/me/binding', data)
}

/** 2.7 解绑 */
export function unbindAccount(channel: BindingChannel): Promise<UserVO> {
  return del<UserVO>(`/api/users/me/binding/${channel}`)
}
```

（import 行改为 `import { del, get, post, put, upload } from '@/utils/request'`）

- [ ] **Step 3: 类型检查**：`cd frontend && npx vue-tsc --noEmit`——此时 ProfileView 旧代码对 `email` 的引用会报错，属预期，Task 8 重写时消除；先确认**除 ProfileView 外**无其他报错（若 LoginView 等有 email 引用一并处理）
- [ ] **Step 4: Commit**（与 Task 8 合并提交亦可，若单独提交需保证 build 通过，否则顺延）

---

### Task 8: ProfileView 重写 + 四个分区组件

**Files:**
- Rewrite: `frontend/src/views/study/ProfileView.vue`（容器：侧栏+面板，`?tab=` 深链）
- Create: `frontend/src/views/study/profile/BasicProfileSection.vue`
- Create: `frontend/src/views/study/profile/BindingSection.vue`
- Create: `frontend/src/views/study/profile/SecuritySection.vue`
- Create: `frontend/src/views/study/profile/PreferenceSection.vue`

**Interfaces:**
- Consumes: Task 7 API、Task 4 preference store、`useUserStore()`
- 分区组件均无 props/emits，自行读写 store

**要点（用户已确认的 IA/流程）：**
- 侧栏顶部：头像（带相机角标可换，迁移现有上传逻辑）· 昵称 · @用户名 · 角色徽章 · 加入时间；退出登录沉底
- 4 个分区菜单：基本资料 / 账号绑定 / 安全 · 密码 / 偏好设置；`?tab=basic|binding|security|preference` 同步 URL
- <768px：侧栏折叠为顶部横向段控，面板全宽
- 绑定状态机（每通道独立）：未绑定→[输入+发码]→待验证(60s 倒计时重发)→[填码+确认]→已绑定；已绑定→[更换]（同流程）/[解绑]（二次确认 ElMessageBox）；存量未验证邮箱→"未验证"徽章+[去验证]（**因 VO 脱敏，无法预填原值，进入流程后要求重新输入完整邮箱**——对设计文档"目标预填"的已知偏差，执行时在提交信息注明）
- 发送成功提示"演示环境请在后端日志查看验证码"；40003 在验证码输入框下红字（catch `ApiError` code===40003）；42900 置灰按钮并提示
- 偏好分区：主题三档段控（跟随系统/日间/夜间）+ 字号四档段控 + 即时预览块（预览块文字随档位说明"影响整体显示大小"）
- 全部用现有原语：`.ea-field/.ea-label/.ea-input/.ea-error-text`、`AppButton`、token 变量；**不写死 hex**

- [ ] **Step 1: 写 4 个分区组件**（BasicProfile=昵称表单迁移；Security=密码表单迁移含 40000→"当前密码不正确"内联错误；Binding=状态机；Preference=段控+预览）
- [ ] **Step 2: 重写 ProfileView 容器**（TABS 常量数组 + `route.query.tab` 计算 activeTab + `router.replace` 切换 + `<component :is>` 渲染 + 侧栏样式 + 响应式折叠）
- [ ] **Step 3: 构建**：`cd frontend && npm run build` 通过
- [ ] **Step 4: 手动走查**：4 个 tab 切换、URL 深链（直接访问 `/study/profile?tab=binding`）、昵称保存、密码修改错误提示、主题/字号即时生效
- [ ] **Step 5: Commit** `feat(profile): 个人设置页重写——侧栏分区布局+账号绑定+偏好设置`

---

### Task 9: 写死色值清理（暗色回归清单页面）

**Files:**（QA 清单覆盖页优先：登录/注册、学习中心首页、学科详情三页、练习/考试、错题本、导入向导、个人设置）
- Modify: `frontend/src/components/AppButton.vue`、`OptionItem.vue`、`QuestionPalette.vue`、`QuestionTypeBadge.vue`、`ConfirmModal.vue`、`MarkdownStream.vue`、`AiExplanationStream.vue`、`SkeletonList.vue`(若有)
- Modify: `frontend/src/views/auth/LoginView.vue`、`RegisterView.vue`、`views/study/DashboardView.vue`、`ReviewView.vue`、`WrongBookView.vue`(若有)、`views/subject/SubjectHomeView.vue`、`SubjectDetailView.vue`、`SubjectAssistantView.vue`、`SubjectQuestionsView.vue`(若有)、`views/practice/PracticeView.vue`、`ResultView.vue`、`views/import/ImportUploadView.vue`、`ImportPreviewView.vue`、`layouts/StudyLayout.vue`、`PublicLayout.vue`

**处理规则（逐条匹配，不盲改）：**
1. 与现有 token 值语义一致的写死 hex（如 `#ECF1F0` 骨架底、`#FBF0EF` 危险淡底）→ 换 token 或补新 token；危险淡底新增 `--danger-50: #FBF0EF`（日）/ `#3a221f`（夜）到 tokens.css
2. 深底装饰（渐变、英雄区、`--ink-*` 上的白字 `#fff`）→ 保留（两主题下都成立）
3. 无法映射 token 的特例 → 组件内补 `html.dark & { … }` 局部覆写（scoped 下用 `:global(html.dark) .selector` 或 `html.dark .x` 非 scoped 块）

- [ ] **Step 1: 逐文件扫描替换**：`grep -rn --include="*.vue" -E "#[0-9A-Fa-f]{3,6}\b" frontend/src`，按上述规则处理 QA 清单页面及其引用组件
- [ ] **Step 2: 构建**：`npm run build` 通过
- [ ] **Step 3: Commit** `refactor(theme): 写死色值清理——QA 清单页换 token/补暗色覆写`

---

### Task 10: 启动前后端 + 端到端验证（含暗色/字号回归）

**Files:** 无新增（验证任务）

- [ ] **Step 1: 启动后端**：项目根 `./gradlew bootRun`（后台），等日志出现 `Started LearningApplication`；确认 Flyway 执行 V7
- [ ] **Step 2: 启动前端**：`cd frontend && npm run dev`（后台，端口 5173，/api 代理 8080）
- [ ] **Step 3: Playwright 走查**：
  1. 登录（无账号则注册 e2e 临时账号）→ 进 `/study/profile`
  2. 四分区切换 + `?tab=` 深链
  3. 昵称修改保存 → 侧栏与顶栏昵称同步
  4. 绑定流程：绑定 tab 输入邮箱 → 发送验证码 → 从后端日志抓 `[MOCK-VERIFY]` 码 → 填码确认 → 已绑定✓ + 脱敏显示；错码验证 40003 红字；解绑二次确认
  5. 手机号同流程（`138xxxxxx` 合法号）
  6. 偏好：主题切三档（夜间下截图确认深墨绿底）、字号四档预览与整站缩放
  7. 顶栏日/夜切换按钮（Study + Public 布局各一）、刷新后保持
  8. 暗色回归截图抽查：登录页、学习中心首页、学科详情、练习页、个人设置
- [ ] **Step 4: 全量测试**：`./gradlew test` + `cd frontend && npm run build`
- [ ] **Step 5: Commit（如有修复）** + 汇报结果

---

## Self-Review 记录

- 规格覆盖：§3.1→Task 1；§3.2/3.4→Task 2/3；§3.3→Task 2；§4.1→Task 4；§4.2→Task 4(EP)/5(tokens)/9(清理)；§4.3→Task 4；§4.4/4.5→Task 8；§4.6→Task 7；§2 契约（UpdateProfileRequest 删 email）→Task 3/7/8；顶栏切换→Task 6；§5 测试→Task 2/3(后端)/8(走查)/10(QA)
- 已知偏差：①"去验证/更换预填目标"因后端脱敏改为要求重输完整值（安全上更优）；②设计文档 §5"40001"笔误按 §3.4 用 40003
- 类型一致性：`BindingChannel` 前后端字面量一致（EMAIL/PHONE）；`UserVO` 10 字段前后端对齐；`FONT_SCALE_MAP` 与 index.html 内联 map 数值一致
