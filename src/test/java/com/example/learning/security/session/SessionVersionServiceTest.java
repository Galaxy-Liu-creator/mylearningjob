package com.example.learning.security.session;

import com.example.learning.user.entity.User;
import com.example.learning.user.repository.UserRepository;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SessionVersionServiceTest {
    @Mock private UserRepository userRepository;
    @Mock private StringRedisTemplate redis;
    @Mock private ValueOperations<String, String> valueOperations;
    @Mock private AuthSessionService authSessionService;

    private SimpleMeterRegistry meterRegistry;
    private SessionVersionService service;

    @BeforeEach
    void setUp() {
        meterRegistry = new SimpleMeterRegistry();
        service = new SessionVersionService(userRepository, redis, authSessionService, meterRegistry);
    }

    @Test
    void staleCachedVersionCannotOverrideTheDatabaseRow() {
        User user = user(42L, 8L);
        when(redis.opsForValue()).thenReturn(valueOperations);
        when(valueOperations.get("auth:session-version:42")).thenReturn("7");

        assertEquals(8L, service.currentVersion(user));

        verify(valueOperations).set("auth:session-version:42", "8", Duration.ofMinutes(10));
    }

    @Test
    void redisFailureStillUsesDatabaseVersionAndEmitsMetric() {
        User user = user(42L, 8L);
        when(redis.opsForValue()).thenThrow(new IllegalStateException("redis unavailable"));

        assertEquals(8L, service.currentVersion(user));
        assertEquals(1.0, meterRegistry.get("security.session_version.cache_failures")
                .tag("operation", "read_or_repair").counter().count());
    }

    private User user(long id, long sessionVersion) {
        User user = new User();
        user.setId(id);
        user.setSessionVersion(sessionVersion);
        return user;
    }
}
