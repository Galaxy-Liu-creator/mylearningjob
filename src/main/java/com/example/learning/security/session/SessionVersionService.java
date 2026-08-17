package com.example.learning.security.session;

import com.example.learning.common.exception.BusinessException;
import com.example.learning.common.result.ErrorCode;
import com.example.learning.user.entity.User;
import com.example.learning.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;

@Service
@RequiredArgsConstructor
public class SessionVersionService {
    private static final String PREFIX = "auth:session-version:";
    private final UserRepository userRepository;
    private final StringRedisTemplate redis;
    private final AuthSessionService authSessionService;

    public long currentVersion(User user) {
        String key = PREFIX + user.getId();
        try {
            String cached = redis.opsForValue().get(key);
            if (cached != null) return Long.parseLong(cached);
            long value = value(user);
            redis.opsForValue().set(key, Long.toString(value), Duration.ofMinutes(10));
            return value;
        } catch (RuntimeException e) {
            return value(user);
        }
    }

    @Transactional
    public long revokeAll(Long userId) {
        User user = userRepository.findById(userId).orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
        long value = value(user) + 1;
        user.setSessionVersion(value);
        userRepository.save(user);
        authSessionService.revokeAll(userId);
        try {
            redis.opsForValue().set(PREFIX + userId, Long.toString(value), Duration.ofMinutes(10));
        } catch (RuntimeException ignored) {
            // 数据库版本仍是最终裁决者。
        }
        return value;
    }

    public void evict(Long userId) {
        try { redis.delete(PREFIX + userId); } catch (RuntimeException ignored) { }
    }

    private long value(User user) { return user.getSessionVersion() == null ? 0L : user.getSessionVersion(); }
}
