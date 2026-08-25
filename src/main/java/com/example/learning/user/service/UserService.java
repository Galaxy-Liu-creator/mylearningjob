package com.example.learning.user.service;

import com.example.learning.common.exception.BusinessException;
import com.example.learning.common.result.ErrorCode;
import com.example.learning.file.entity.StoredFile;
import com.example.learning.file.service.StoredFileService;
import com.example.learning.file.service.FileStorage;
import com.example.learning.security.RefreshTokenStore;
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

import java.util.Set;
import java.util.regex.Pattern;

@Service
public class UserService {

    private static final long AVATAR_MAX_SIZE = 2L * 1024 * 1024;
    private static final Set<String> AVATAR_CONTENT_TYPES = Set.of("image/jpeg", "image/png", "image/webp");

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
    private final FileStorage legacyFileStorage;
    private final RefreshTokenStore legacyRefreshTokenStore;

    @org.springframework.beans.factory.annotation.Autowired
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
        this.legacyFileStorage = null;
        this.legacyRefreshTokenStore = null;
    }

    UserService(UserRepository userRepository, PasswordEncoder passwordEncoder,
                FileStorage fileStorage, VerifyCodeService verifyCodeService,
                com.example.learning.user.repository.LoginLogRepository loginLogRepository,
                RefreshTokenStore refreshTokenStore,
                com.example.learning.security.password.PasswordPolicyService passwordPolicyService) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.storedFileService = null;
        this.verifyCodeService = verifyCodeService;
        this.loginLogRepository = loginLogRepository;
        this.passwordPolicyService = passwordPolicyService;
        this.authSessionService = null;
        this.sessionVersionService = null;
        this.legacyFileStorage = fileStorage;
        this.legacyRefreshTokenStore = refreshTokenStore;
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
            user.setPhone(user.getPhone() + suffix);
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
        passwordPolicyService.validateUserPassword(request.newPassword(), user.getUsername(), user.getNickname(), user.getEmail());
        user.setPassword(passwordEncoder.encode(request.newPassword()));
        user.setMustChangePassword(false);
        user.setSessionVersion((user.getSessionVersion() == null ? 0L : user.getSessionVersion()) + 1);
        userRepository.save(user);
        revokeAllSessions(userId);
    }

    @Transactional
    public AvatarVO uploadAvatar(Long userId, MultipartFile file) {
        String url;
        if (storedFileService != null) {
            StoredFile stored = storedFileService.uploadImage(userId, file);
            url = "/api/files/" + stored.getId() + "/download?inline=true";
        } else {
            if (file == null || file.isEmpty()) throw new BusinessException(ErrorCode.PARAM_ERROR, "请选择头像文件");
            if (file.getSize() > AVATAR_MAX_SIZE) throw new BusinessException(ErrorCode.PARAM_ERROR, "头像文件不能超过2MB");
            if (file.getContentType() == null || !AVATAR_CONTENT_TYPES.contains(file.getContentType())) {
                throw new BusinessException(ErrorCode.PARAM_ERROR, "头像仅支持 jpg/png/webp 格式");
            }
            url = "/upload/" + legacyFileStorage.store(file);
        }
        User user = getUser(userId);
        user.setAvatar(url);
        userRepository.save(user);
        return new AvatarVO(url);
    }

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

    private User getUser(Long userId) {
        return userRepository.findById(userId)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "用户不存在"));
    }

    private void revokeAllSessions(Long userId) {
        if (authSessionService != null) {
            authSessionService.revokeAll(userId);
            sessionVersionService.evict(userId);
        } else {
            legacyRefreshTokenStore.delete(userId);
        }
    }
}
