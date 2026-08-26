package com.example.learning.config;

import com.example.learning.security.password.PasswordPolicyService;
import com.example.learning.user.entity.User;
import com.example.learning.user.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DataInitializerTest {

    @Mock private UserRepository userRepository;
    @Mock private PasswordEncoder passwordEncoder;
    @Mock private PasswordPolicyService passwordPolicyService;

    @Test
    void doesNothingWhenAnyUserAlreadyExists() throws Exception {
        when(userRepository.count()).thenReturn(1L);

        initializer(null, null).run();

        verify(passwordPolicyService, never()).validatePrivilegedPassword(anyString(), anyString(), anyString(), anyString());
        verify(userRepository, never()).save(org.mockito.ArgumentMatchers.any());
    }

    @Test
    void failsWhenExplicitDemoPasswordsAreMissing() {
        when(userRepository.count()).thenReturn(0L);

        assertThrows(IllegalStateException.class, () -> initializer(null, null).run());
        verify(userRepository, never()).save(org.mockito.ArgumentMatchers.any());
    }

    @Test
    void seedsOnlyExplicitPasswordsAfterPolicyValidation() throws Exception {
        when(userRepository.count()).thenReturn(0L);
        when(passwordEncoder.encode("Admin#Safe_2026")).thenReturn("admin-hash");
        when(passwordEncoder.encode("Student#Safe_2026")).thenReturn("student-hash");

        initializer("Admin#Safe_2026", "Student#Safe_2026").run();

        verify(passwordPolicyService).validatePrivilegedPassword("Admin#Safe_2026", "admin", "管理员", null);
        verify(passwordPolicyService).validateUserPassword("Student#Safe_2026", "student", "学习者小李", null);
        ArgumentCaptor<User> users = ArgumentCaptor.forClass(User.class);
        verify(userRepository, times(2)).save(users.capture());
        assertEquals("ROLE_ADMIN", users.getAllValues().get(0).getRole());
        assertEquals("ROLE_USER", users.getAllValues().get(1).getRole());
    }

    private DataInitializer initializer(String adminPassword, String studentPassword) {
        DemoDataProperties properties = new DemoDataProperties();
        properties.setAdminPassword(adminPassword);
        properties.setStudentPassword(studentPassword);
        return new DataInitializer(userRepository, passwordEncoder, passwordPolicyService, properties);
    }
}
