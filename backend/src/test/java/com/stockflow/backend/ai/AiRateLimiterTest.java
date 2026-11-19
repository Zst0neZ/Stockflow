package com.stockflow.backend.ai;

import org.junit.jupiter.api.Test;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.web.server.ResponseStatusException;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

class AiRateLimiterTest {
    final StringRedisTemplate redis = mock(StringRedisTemplate.class);
    final AiRateLimitProperties properties = new AiRateLimitProperties();
    final AiRateLimiter limiter = new AiRateLimiter(redis, properties);

    @Test void usesAuthenticatedUserKeysAndConfiguredLimits() {
        doReturn(List.of(1L, 0L)).when(redis).execute(any(RedisScript.class), anyList(), any(Object[].class));
        limiter.consume(7L);
        verify(redis).execute(any(RedisScript.class), eq(List.of("stockflow:ai:quota:{7}:minute", "stockflow:ai:quota:{7}:day")),
                eq("10"), eq("60000"), eq("100"), eq("86400000"));
    }

    @Test void quotaExceededCarriesRetryAfterAndDoesNotExposeRedisInternals() {
        doReturn(List.of(0L, 42L)).when(redis).execute(any(RedisScript.class), anyList(), any(Object[].class));
        var exception = assertThrows(ResponseStatusException.class, () -> limiter.consume(7L));
        assertEquals(429, exception.getStatusCode().value());
        assertEquals("42", exception.getHeaders().getFirst("Retry-After"));
        assertTrue(exception.getReason().contains("每24小时 100 次"));
    }

    @Test void redisFailureAndInvalidResultsFailClosed() {
        doThrow(new RedisConnectionFailureException("sensitive-connection-details")).when(redis)
                .execute(any(RedisScript.class), anyList(), any(Object[].class));
        var exception = assertThrows(ResponseStatusException.class, () -> limiter.consume(7L));
        assertEquals(503, exception.getStatusCode().value());
        assertFalse(exception.getReason().contains("sensitive"));
        reset(redis);
        assertEquals(503, assertThrows(ResponseStatusException.class, () -> limiter.consume(7L)).getStatusCode().value());
        doReturn(List.of(9L, 0L)).when(redis).execute(any(RedisScript.class), anyList(), any(Object[].class));
        assertEquals(503, assertThrows(ResponseStatusException.class, () -> limiter.consume(7L)).getStatusCode().value());
    }

    @Test void explicitlyDisabledLimiterDoesNotContactRedis() {
        properties.setEnabled(false);
        limiter.consume(7L);
        verifyNoInteractions(redis);
    }
}
