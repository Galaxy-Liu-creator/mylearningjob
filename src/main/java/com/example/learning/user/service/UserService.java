package com.example.learning.user.service;

import com.example.learning.common.exception.BusinessException;
import com.example.learning.common.result.ErrorCode;
import com.example.learning.file.entity.StoredFile;
import com.example.learning.file.service.StoredFileService;
import com.example.learning.security.session.AuthSessionService;
import com.example.learning.security.session.SessionVersionService;
import com.example.learning.user.dto.AvatarVO;
import com.example.learning.user.dto.BindAccountRequest;
import com.example.learning.user.dto.BindingChannel;
import com.example.learning.user.dto.ChangePasswordRequest;
import com.example.learning.user.dto.SendVerifyCodeRequest;
import com.example.learning.user.dto.UpdateProfileRequest;
import com.example.learning.user.dto.UserVO;
import com.example.learning.user.entity.User;
import com.example.learning.user.repository.UserRepository;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.util.regex.Pattern;

@Service
public class UserService {

    private static final Pattern EMAIL_PATTERN = Pattern.compile("^[\\w.+-]+@[\\w-]+(\\.[\\w-]+)+$");
    private static final Pattern PHONE_PATTERN = Pattern.compile("^1[3-9]\\d{9}$");

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final StoredFileService storedFileService;
    private final VerifyCodeService verifyCodeService;
    private final com.example.learning.user.repository.LoginLogRepository loginLogRepository;
    private final com.example.learning.security.password.PasswordPolicyService passwordPolicyService;
    private final AuthSessionService authSessionService;
    private final SessionVersionService sessionVersionService;

    public UserService(UserRepository userRepository, PasswordEncoder passwordEncoder,
                       StoredFileService storedFileService, VerifyCodeService verifyCodeService,
                       com.example.learning.user.repository.LoginLogRepository loginLogRepository,
                       com.example.learning.security.password.PasswordPolicyService passwordPolicyService,
                       AuthSessionService authSessionService, SessionVersionService sessionVersionService) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.storedFileService = storedFileService;
        this.verifyCodeService = verifyCodeService;
        this.loginLogRepository = loginLogRepository;
        this.passwordPolicyService = passwordPolicyService;
        this.authSessionService = authSessionService;
        this.sessionVersionService = sessionVersionService;
    }

    /** 注销账号：软删除 + 唯一键改写（原值#deleted{id}，释放用户名/邮箱/手机号）+ refresh token 全部失效 */
    @Transactional
    public void deleteAccount(Long userId, String password) {
        User user = getUser(userId);
        if (!passwordEncoder.matches(password, user.getPassword())) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "密码不正确");
        }
        String suffix = "#deleted" + user.getId();
        user.setDeleted(1);
        user.setStatus(0);
        user.setSessionVersion((user.getSessionVersion() == null ? 0L : user.getSessionVersion()) + 1);
        user.setUsername(user.getUsername() + suffix);
        if (user.getEmail() != null) {
            user.setEmail(user.getEmail() + suffix);
        }
        if (user.getPhone() != null) {
            // Phone is only 20 chars; suffixing an account ID can overflow it.
            user.setPhone(null);
            user.setPhoneVerified(false);
        }
        userRepository.save(user);
        revokeAllSessions(userId);
    }

    /** 最近 5 条登录记录 */
    public java.util.List<com.example.learning.user.dto.LoginLogVO> recentLoginLogs(Long userId) {
        return loginLogRepository.findTop5ByUserIdOrderByCreatedAtDesc(userId).stream()
                .map(com.example.learning.user.dto.LoginLogVO::from)
                .toList();
    }

    public UserVO getMe(Long userId) {
        return UserVO.from(getUser(userId));
    }

    @Transactional
    public UserVO updateProfile(Long userId, UpdateProfileRequest request) {
        User user = getUser(userId);
        if (request.nickname() != null && !request.nickname().isBlank()) {
            user.setNickname(request.nickname());
        }
        if (request.bio() != null) {
            user.setBio(request.bio().trim());
        }
        return UserVO.from(userRepository.save(user));
    }

    @Transactional
    public void changePassword(Long userId, ChangePasswordRequest request) {
        User user = getUser(userId);
        if (!passwordEncoder.matches(request.oldPassword(), user.getPassword())) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "旧密码不正确");
        }
        if ("ROLE_ADMIN".equals(user.getRole()) || "ROLE_REVIEWER".equals(user.getRole())) {
            passwordPolicyService.validatePrivilegedPassword(
                    request.newPassword(), user.getUsername(), user.getNickname(), user.getEmail());
        } else {
            passwordPolicyService.validateUserPassword(
                    request.newPassword(), user.getUsername(), user.getNickname(), user.getEmail());
        }
        user.setPassword(passwordEncoder.encode(request.newPassword()));
        user.setMustChangePassword(false);
        user.setSessionVersion((user.getSessionVersion() == null ? 0L : user.getSessionVersion()) + 1);
        userRepository.save(user);
        revokeAllSessions(userId);
    }

    @Transactional
    public AvatarVO uploadAvatar(Long userId, MultipartFile file) {
        StoredFile stored = storedFileService.uploadAvatar(userId, file);
        String url = "/api/files/" + stored.getId() + "/download?inline=true";
        User user = getUser(userId);
        user.setAvatar(url);
        userRepository.save(user);
        return new AvatarVO(url);
    }

    /** 发送绑定验证码（channel 决定 target 格式校验） */
    public void sendBindingCode(Long userId, SendVerifyCodeRequest request) {
        String target = normalizedTarget(request.channel(), request.target());
        verifyCodeService.send(request.channel(), target);
    }

    /** 校验验证码并绑定/更换（覆盖旧值，置 verified） */
    @Transactional
    public UserVO bind(Long userId, BindAccountRequest request) {
        String target = normalizedTarget(request.channel(), request.target());
        verifyCodeService.verify(request.channel(), target, request.code());
        boolean taken = request.channel() == BindingChannel.EMAIL
                ? userRepository.existsByEmailAndIdNot(target, userId)
                : userRepository.existsByPhoneAndIdNot(target, userId);
        if (taken) {
            throw new BusinessException(ErrorCode.CONFLICT,
                    request.channel() == BindingChannel.EMAIL ? "该邮箱已被其他账号绑定" : "该手机号已被其他账号绑定");
        }
        User user = getUser(userId);
        if (request.channel() == BindingChannel.EMAIL) {
            user.setEmail(target);
            user.setEmailVerified(true);
        } else {
            user.setPhone(target);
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

    private String normalizedTarget(BindingChannel channel, String target) {
        if (channel == BindingChannel.EMAIL) return EmailAddress.normalize(target);
        validateTarget(channel, target);
        return target;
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

    private User getUser(Long userId) {
        return userRepository.findById(userId)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "用户不存在"));
    }

    private void revokeAllSessions(Long userId) {
        authSessionService.revokeAll(userId);
        sessionVersionService.evict(userId);
    }
}
