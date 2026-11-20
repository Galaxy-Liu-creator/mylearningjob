package com.example.learning.user.service;

import com.example.learning.common.exception.BusinessException;
import com.example.learning.common.result.ErrorCode;
import com.example.learning.file.service.StoredFileService;
import com.example.learning.security.session.AuthSessionService;
import com.example.learning.security.session.SessionVersionService;
import com.example.learning.user.dto.BindAccountRequest;
import com.example.learning.user.dto.BindingChannel;
import com.example.learning.user.dto.ChangePasswordRequest;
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

    @Mock
    private UserRepository userRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    @Mock
    private StoredFileService storedFileService;

    @Mock
    private VerifyCodeService verifyCodeService;

    @Mock
    private com.example.learning.user.repository.LoginLogRepository loginLogRepository;

    @Mock
    private AuthSessionService authSessionService;

    @Mock
    private SessionVersionService sessionVersionService;

    @Mock
    private com.example.learning.security.password.PasswordPolicyService passwordPolicyService;

    private UserService userService;

    @BeforeEach
    void setUp() {
        userService = new UserService(userRepository, passwordEncoder, storedFileService, verifyCodeService,
                loginLogRepository, passwordPolicyService, authSessionService, sessionVersionService);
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

    // ===== 资料更新（bio） =====

    @Test
    void updateProfile_updatesNicknameAndBio() {
        User u = user(1L);
        u.setNickname("旧昵称");
        when(userRepository.findById(1L)).thenReturn(Optional.of(u));
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

        UserVO vo = userService.updateProfile(1L,
                new com.example.learning.user.dto.UpdateProfileRequest("新昵称", "热爱学习的工程师"));

        assertEquals("新昵称", u.getNickname());
        assertEquals("热爱学习的工程师", u.getBio());
        assertEquals("热爱学习的工程师", vo.bio());
    }

    @Test
    void updateProfile_nullBio_keepsExisting() {
        User u = user(1L);
        u.setBio("原简介");
        when(userRepository.findById(1L)).thenReturn(Optional.of(u));
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

        userService.updateProfile(1L, new com.example.learning.user.dto.UpdateProfileRequest("昵称", null));

        assertEquals("原简介", u.getBio());
    }

    // ===== 注销账号 =====

    @Test
    void deleteAccount_softDeletesAndRewritesUniqueKeys() {
        User u = user(7L);
        u.setEmail("a@qq.com");
        u.setPhone("13800000000");
        when(userRepository.findById(7L)).thenReturn(Optional.of(u));
        when(passwordEncoder.matches("pw123456", "ENCODED")).thenReturn(true);
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

        userService.deleteAccount(7L, "pw123456");

        assertEquals(1, u.getDeleted());
        assertEquals(0, u.getStatus());
        assertEquals("alice#deleted7", u.getUsername());
        assertEquals("a@qq.com#deleted7", u.getEmail());
        assertNull(u.getPhone());
        assertFalse(u.getPhoneVerified());
        verify(authSessionService).revokeAll(7L);
        verify(sessionVersionService).evict(7L);
    }

    @Test
    void deleteAccount_wrongPassword_throwsParamError() {
        User u = user(7L);
        when(userRepository.findById(7L)).thenReturn(Optional.of(u));
        when(passwordEncoder.matches("bad", "ENCODED")).thenReturn(false);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> userService.deleteAccount(7L, "bad"));

        assertEquals(ErrorCode.PARAM_ERROR, ex.getErrorCode());
        assertEquals(0, u.getDeleted());
        verify(userRepository, never()).save(any());
    }

    @Test
    void changePassword_regularUser_usesRegularPolicyWithAllKnownContext() {
        User u = user(7L);
        u.setNickname("Alice N");
        u.setEmail("alice.mail@example.test");
        when(userRepository.findById(7L)).thenReturn(Optional.of(u));
        when(passwordEncoder.matches("old", "ENCODED")).thenReturn(true);
        when(passwordEncoder.encode("New#Password_2026")).thenReturn("NEW_ENCODED");

        userService.changePassword(7L, new ChangePasswordRequest("old", "New#Password_2026"));

        verify(passwordPolicyService).validateUserPassword(
                "New#Password_2026", "alice", "Alice N", "alice.mail@example.test");
        verify(passwordPolicyService, never()).validatePrivilegedPassword(any(), any(), any(), any());
        verify(authSessionService).revokeAll(7L);
        verify(sessionVersionService).evict(7L);
    }

    @Test
    void changePassword_privilegedRole_usesPrivilegedPolicy() {
        User u = user(8L);
        u.setRole("ROLE_REVIEWER");
        u.setNickname("Reviewer");
        u.setEmail("reviewer@example.test");
        when(userRepository.findById(8L)).thenReturn(Optional.of(u));
        when(passwordEncoder.matches("old", "ENCODED")).thenReturn(true);
        when(passwordEncoder.encode("New#Password_2026")).thenReturn("NEW_ENCODED");

        userService.changePassword(8L, new ChangePasswordRequest("old", "New#Password_2026"));

        verify(passwordPolicyService).validatePrivilegedPassword(
                "New#Password_2026", "alice", "Reviewer", "reviewer@example.test");
        verify(passwordPolicyService, never()).validateUserPassword(any(), any(), any(), any());
    }

    // ===== 脱敏 =====

    @Test
    void maskEmail_shortLocalPart() {
        assertEquals("ab***@x.com", UserVO.maskEmail("ab@x.com"));
        assertNull(UserVO.maskEmail(null));
    }
}
