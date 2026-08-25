package com.example.learning.config;

import com.example.learning.security.password.PasswordPolicyService;
import com.example.learning.user.entity.User;
import com.example.learning.user.repository.UserRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.env.Environment;
import org.springframework.context.annotation.Profile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Component
@Profile("prod")
@ConditionalOnProperty(prefix = "app.bootstrap.admin", name = "enabled", havingValue = "true")
public class AdminBootstrapRunner implements CommandLineRunner {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final PasswordPolicyService passwordPolicyService;
    private final Environment environment;

    public AdminBootstrapRunner(UserRepository userRepository, PasswordEncoder passwordEncoder,
                                PasswordPolicyService passwordPolicyService, Environment environment) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.passwordPolicyService = passwordPolicyService;
        this.environment = environment;
    }

    @Override
    @Transactional
    public void run(String... args) {
        if (userRepository.existsByRole("ROLE_ADMIN")) {
            throw new IllegalStateException("管理员已存在，请关闭 ADMIN_BOOTSTRAP_ENABLED");
        }
        String username = required("ADMIN_BOOTSTRAP_USERNAME");
        String password = required("ADMIN_BOOTSTRAP_PASSWORD");
        if (!username.matches("^[A-Za-z0-9]{4,20}$")) {
            throw new IllegalStateException("ADMIN_BOOTSTRAP_USERNAME 必须为4-20位字母或数字");
        }
        passwordPolicyService.validatePrivilegedPassword(password, username, null, null);

        User admin = new User();
        admin.setUsername(username);
        admin.setNickname("系统管理员");
        admin.setPassword(passwordEncoder.encode(password));
        admin.setRole("ROLE_ADMIN");
        admin.setStatus(1);
        admin.setMustChangePassword(true);
        userRepository.save(admin);
        log.warn("已创建一次性生产管理员 {}，首次登录必须修改密码；请立即关闭管理员引导开关", username);
    }

    private String required(String key) {
        String value = environment.getProperty(key);
        if (value == null || value.isBlank()) {
            throw new IllegalStateException(key + " 未配置");
        }
        return value;
    }
}
