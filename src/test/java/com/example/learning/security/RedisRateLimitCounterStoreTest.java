package com.example.learning.security;

import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.time.Duration;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class RedisRateLimitCounterStoreTest {

    @Test
    void executesAtomicIncrementScriptWithTheRequestedTtl() {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        RedisRateLimitCounterStore store = new RedisRateLimitCounterStore(redis);
        when(redis.execute(any(), eq(List.of("security:rate:login")), eq("2000"))).thenReturn(2L);

        long count = store.incrementWithTtl("security:rate:login", Duration.ofSeconds(2));

        assertEquals(2L, count);
        verify(redis).execute(any(), eq(List.of("security:rate:login")), eq("2000"));
    }

    @Test
    void rejectsInvalidTtlBeforeCallingRedis() {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        RedisRateLimitCounterStore store = new RedisRateLimitCounterStore(redis);

        assertThrows(IllegalArgumentException.class,
                () -> store.incrementWithTtl("security:rate:login", Duration.ZERO));
        assertThrows(IllegalArgumentException.class,
                () -> store.incrementWithTtl("security:rate:login", Duration.ofSeconds(-1)));

        verifyNoInteractions(redis);
    }

    @Test
    void nullLuaResultIsTreatedAsInfrastructureFailure() {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        RedisRateLimitCounterStore store = new RedisRateLimitCounterStore(redis);
        when(redis.execute(any(), any(), any())).thenReturn(null);

        assertThrows(IllegalStateException.class,
                () -> store.incrementWithTtl("security:rate:login", Duration.ofSeconds(1)));
    }
}
