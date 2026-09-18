package com.example.learning.security.session;

import com.example.learning.common.exception.BusinessException;
import com.example.learning.common.result.ErrorCode;
import com.example.learning.user.entity.User;
import com.example.learning.user.repository.UserRepository;
import io.micrometer.core.instrument.MeterRegistry;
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
    private final MeterRegistry meterRegistry;

    /** The user row loaded for this request is authoritative; Redis is only a repairable mirror. */
    public long currentVersion(User user) {
        String key = PREFIX + user.getId();
        long authoritative = value(user);
        try {
            String cached = redis.opsForValue().get(key);
            if (!Long.toString(authoritative).equals(cached)) {
                redis.opsForValue().set(key, Long.toString(authoritative), Duration.ofMinutes(10));
            }
        } catch (RuntimeException e) {
            cacheFailure("read_or_repair");
        }
        return authoritative;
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
            cacheFailure("revoke_all");
        }
        return value;
    }

    public void evict(Long userId) {
        try {
            redis.delete(PREFIX + userId);
        } catch (RuntimeException ignored) {
            cacheFailure("evict");
        }
    }

    /** 离线管理员恢复使用：Redis 不可用时禁止继续，避免留下无法证明已失效的缓存窗口。 */
    public void assertCacheAvailable() {
        redis.hasKey(PREFIX + "admin-recovery-preflight");
    }

    /** 离线管理员恢复使用：异常必须传播并触发数据库事务回滚。 */
    public void evictRequired(Long userId) {
        redis.delete(PREFIX + userId);
    }

    private void cacheFailure(String operation) {
        meterRegistry.counter("security.session_version.cache_failures", "operation", operation).increment();
    }

    private long value(User user) { return user.getSessionVersion() == null ? 0L : user.getSessionVersion(); }
}
