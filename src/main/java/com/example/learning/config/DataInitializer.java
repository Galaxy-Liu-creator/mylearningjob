package com.example.learning.config;

import com.example.learning.user.entity.User;
import com.example.learning.user.repository.UserRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 开发环境演示数据（仅显式开启且 user 表为空时注入）：
 * admin/admin123(ROLE_ADMIN)、student/student123(ROLE_USER)。
 * 题库内容不再预置演示数据，统一通过智能导入功能创建。
 */
@Slf4j
@Component
@Profile("dev")
@ConditionalOnProperty(prefix = "app.bootstrap", name = "demo-data", havingValue = "true")
public class DataInitializer implements CommandLineRunner {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    public DataInitializer(UserRepository userRepository,
                           PasswordEncoder passwordEncoder) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
    }

    @Override
    @Transactional
    public void run(String... args) {
        if (userRepository.count() > 0) {
            return;
        }
        log.info("初始化种子数据（默认账号）...");
        seedUsers();
        log.info("种子数据初始化完成");
    }

    private void seedUsers() {
        User admin = new User();
        admin.setUsername("admin");
        admin.setPassword(passwordEncoder.encode("admin123"));
        admin.setNickname("管理员");
        admin.setRole("ROLE_ADMIN");
        admin.setStatus(1);
        userRepository.save(admin);

        User student = new User();
        student.setUsername("student");
        student.setPassword(passwordEncoder.encode("student123"));
        student.setNickname("学习者小李");
        student.setRole("ROLE_USER");
        student.setStatus(1);
        userRepository.save(student);
    }
}
