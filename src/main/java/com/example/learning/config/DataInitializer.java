package com.example.learning.config;

import com.example.learning.user.entity.User;
import com.example.learning.user.repository.UserRepository;
import com.example.learning.security.password.PasswordPolicyService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 开发环境演示数据（仅显式开启、user 表为空且本地环境变量提供凭据时注入）。
 * 题库内容不再预置演示数据，统一通过智能导入功能创建。
 */
@Slf4j
@Component
@Profile("dev")
@ConditionalOnProperty(prefix = "app.bootstrap", name = "demo-data", havingValue = "true")
public class DataInitializer implements CommandLineRunner {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final PasswordPolicyService passwordPolicyService;
    private final DemoDataProperties demoDataProperties;

    public DataInitializer(UserRepository userRepository,
                           PasswordEncoder passwordEncoder,
                           PasswordPolicyService passwordPolicyService,
                           DemoDataProperties demoDataProperties) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.passwordPolicyService = passwordPolicyService;
        this.demoDataProperties = demoDataProperties;
    }

    @Override
    @Transactional
    public void run(String... args) {
        if (userRepository.count() > 0) {
            return;
        }
        requireConfiguredPasswords();
        log.info("初始化开发种子数据...");
        seedUsers();
        log.info("种子数据初始化完成");
    }

    private void seedUsers() {
        User admin = new User();
        admin.setUsername("admin");
        passwordPolicyService.validatePrivilegedPassword(demoDataProperties.getAdminPassword(),
                admin.getUsername(), "管理员", null);
        admin.setPassword(passwordEncoder.encode(demoDataProperties.getAdminPassword()));
        admin.setNickname("管理员");
        admin.setRole("ROLE_ADMIN");
        admin.setStatus(1);
        userRepository.save(admin);

        User student = new User();
        student.setUsername("student");
        passwordPolicyService.validateUserPassword(demoDataProperties.getStudentPassword(),
                student.getUsername(), "学习者小李", null);
        student.setPassword(passwordEncoder.encode(demoDataProperties.getStudentPassword()));
        student.setNickname("学习者小李");
        student.setRole("ROLE_USER");
        student.setStatus(1);
        userRepository.save(student);
    }

    private void requireConfiguredPasswords() {
        if (demoDataProperties.getAdminPassword() == null || demoDataProperties.getAdminPassword().isBlank()
                || demoDataProperties.getStudentPassword() == null || demoDataProperties.getStudentPassword().isBlank()) {
            throw new IllegalStateException("启用 DEMO_DATA_ENABLED 时必须设置 DEMO_ADMIN_PASSWORD 和 DEMO_STUDENT_PASSWORD");
        }
    }
}
