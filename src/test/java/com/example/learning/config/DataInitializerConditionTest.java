package com.example.learning.config;

import com.example.learning.security.password.PasswordPolicyService;
import com.example.learning.user.entity.User;
import com.example.learning.user.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.security.crypto.password.PasswordEncoder;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** 验证演示初始化仅在显式开发开关下装配，不依赖数据库或完整应用上下文。 */
class DataInitializerConditionTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(InitializerTestConfiguration.class);

    @Test
    void productionNeverRegistersDemoInitializerEvenWhenThePropertyIsTrue() {
        withProfile(runner, "prod")
                .withPropertyValues("app.bootstrap.demo-data=true")
                .run(context -> assertNull(context.getBeanProvider(DataInitializer.class).getIfAvailable()));
    }

    @Test
    void developmentDoesNotRegisterDemoInitializerWithoutExplicitOptIn() {
        withProfile(runner, "dev")
                .run(context -> assertNull(context.getBeanProvider(DataInitializer.class).getIfAvailable()));
    }

    @Test
    void developmentOptInBindsPasswordsAndSeedsOnlyAnEmptyUserStore() throws Exception {
        withProfile(runner, "dev")
                .withPropertyValues(
                        "app.bootstrap.demo-data=true",
                        "app.bootstrap.demo.admin-password=Admin#Safe_2026",
                        "app.bootstrap.demo.student-password=Student#Safe_2026")
                .run(context -> {
                    DataInitializer initializer = context.getBeanProvider(DataInitializer.class).getIfAvailable();
                    assertNotNull(initializer);
                    assertEquals("Admin#Safe_2026", context.getBean(DemoDataProperties.class).getAdminPassword());
                    assertEquals("Student#Safe_2026", context.getBean(DemoDataProperties.class).getStudentPassword());

                    UserRepository repository = context.getBean(UserRepository.class);
                    PasswordEncoder encoder = context.getBean(PasswordEncoder.class);
                    when(repository.count()).thenReturn(0L);
                    when(encoder.encode(anyString())).thenAnswer(invocation -> "encoded:" + invocation.getArgument(0));

                    initializer.run();

                    verify(repository, times(2)).save(any(User.class));
                    verify(context.getBean(PasswordPolicyService.class)).validatePrivilegedPassword(
                            anyString(), anyString(), anyString(), org.mockito.ArgumentMatchers.isNull());
                    verify(context.getBean(PasswordPolicyService.class)).validateUserPassword(
                            anyString(), anyString(), anyString(), org.mockito.ArgumentMatchers.isNull());
                });
    }

    private ApplicationContextRunner withProfile(ApplicationContextRunner source, String profile) {
        return source.withInitializer(context -> ((ConfigurableEnvironment) context.getEnvironment())
                .setActiveProfiles(profile));
    }

    @Configuration(proxyBeanMethods = false)
    @Import(DataInitializer.class)
    @EnableConfigurationProperties(DemoDataProperties.class)
    static class InitializerTestConfiguration {

        @Bean
        UserRepository userRepository() {
            return mock(UserRepository.class);
        }

        @Bean
        PasswordEncoder passwordEncoder() {
            return mock(PasswordEncoder.class);
        }

        @Bean
        PasswordPolicyService passwordPolicyService() {
            return mock(PasswordPolicyService.class);
        }
    }
}
