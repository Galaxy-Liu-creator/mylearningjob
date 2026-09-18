package com.example.learning.security.recovery;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;

@Component
@RequiredArgsConstructor
@Slf4j
@ConditionalOnProperty(prefix = "app.security.admin-recovery", name = "enabled", havingValue = "true")
public class AdminRecoveryCliRunner implements ApplicationRunner {
    static final String CONFIRMATION_PHRASE = "RESET_EXISTING_ADMIN";

    private final AdminRecoveryService recoveryService;
    private final SecurePasswordFileReader passwordFileReader;
    private final Environment environment;

    @Override
    public void run(ApplicationArguments args) {
        requireOfflineProductionMode();
        String confirmation = option(args, "confirm", 64);
        if (!CONFIRMATION_PHRASE.equals(confirmation)) {
            throw new IllegalArgumentException("确认短语无效");
        }

        AdminRecoveryRequest request = new AdminRecoveryRequest(
                option(args, "username", 50),
                option(args, "operator", 100),
                option(args, "approval-ref", 100),
                option(args, "reason", 500));
        Path passwordFile = Path.of(option(args, "password-file", 1024));
        String password = passwordFileReader.read(passwordFile);
        recoveryService.recover(request, password);
        log.warn("离线管理员恢复已完成；必须立即移除密码文件并按审批流程复核审计记录");
    }

    private void requireOfflineProductionMode() {
        boolean production = Arrays.asList(environment.getActiveProfiles()).contains("prod");
        String webType = environment.getProperty("spring.main.web-application-type", "");
        boolean schedulingDisabled = !environment.getProperty("spring.task.scheduling.enabled", Boolean.class, true);
        if (!production || !"none".equalsIgnoreCase(webType) || !schedulingDisabled) {
            throw new IllegalStateException(
                    "管理员恢复只允许在 prod + web-application-type=none + scheduling.enabled=false 的离线进程中运行");
        }
    }

    private String option(ApplicationArguments args, String name, int maxLength) {
        List<String> values = args.getOptionValues(name);
        if (values == null || values.size() != 1) {
            throw new IllegalArgumentException("必须且只能提供一次 --" + name);
        }
        String value = values.getFirst();
        if (value == null || value.isBlank() || value.length() > maxLength) {
            throw new IllegalArgumentException("--" + name + " 无效");
        }
        return value;
    }
}
