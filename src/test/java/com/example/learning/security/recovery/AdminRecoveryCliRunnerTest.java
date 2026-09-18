package com.example.learning.security.recovery;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.core.env.Environment;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AdminRecoveryCliRunnerTest {
    @Mock private AdminRecoveryService recoveryService;
    @Mock private SecurePasswordFileReader passwordFileReader;
    @Mock private Environment environment;

    private AdminRecoveryCliRunner runner;

    @BeforeEach
    void setUp() {
        runner = new AdminRecoveryCliRunner(recoveryService, passwordFileReader, environment);
        when(environment.getActiveProfiles()).thenReturn(new String[]{"prod"});
        when(environment.getProperty("spring.main.web-application-type", "")).thenReturn("none");
    }

    @Test
    void runsOnlyInOfflineProductionModeWithSchedulingDisabled() {
        when(environment.getProperty("spring.task.scheduling.enabled", Boolean.class, true)).thenReturn(false);
        when(passwordFileReader.read(any(Path.class))).thenReturn("Valid#Privileged_Password_83");

        runner.run(arguments());

        verify(recoveryService).recover(
                new AdminRecoveryRequest("admin", "operator-1", "approval-1", "approved recovery"),
                "Valid#Privileged_Password_83");
    }

    @Test
    void rejectsAProcessThatCouldRunScheduledJobs() {
        when(environment.getProperty("spring.task.scheduling.enabled", Boolean.class, true)).thenReturn(true);

        assertThrows(IllegalStateException.class, () -> runner.run(arguments()));

        verify(passwordFileReader, never()).read(any());
        verify(recoveryService, never()).recover(any(), any());
    }

    private DefaultApplicationArguments arguments() {
        return new DefaultApplicationArguments(
                "--username=admin",
                "--operator=operator-1",
                "--approval-ref=approval-1",
                "--reason=approved recovery",
                "--password-file=controlled-password.txt",
                "--confirm=RESET_EXISTING_ADMIN");
    }
}
