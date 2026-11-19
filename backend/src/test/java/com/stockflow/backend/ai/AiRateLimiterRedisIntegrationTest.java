package com.stockflow.backend.ai;

import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.web.server.ResponseStatusException;
import java.time.Duration;
import java.util.List;
import java.util.ArrayList;
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;

/** Only writes disposable counters for negative test user IDs; never flushes Redis. */
@EnabledIfEnvironmentVariable(named = "STOCKFLOW_TEST_REDIS", matches = "true")
class AiRateLimiterRedisIntegrationTest {
    static LettuceConnectionFactory factory;
    static StringRedisTemplate redis;
    long userId;
    List<String> keys;
    AiRateLimitProperties properties;
    AiRateLimiter limiter;

    @BeforeAll static void connect() {
        factory = new LettuceConnectionFactory("127.0.0.1", Integer.parseInt(System.getenv().getOrDefault("REDIS_TEST_PORT", "6379")));
        factory.afterPropertiesSet();
        factory.start();
        redis = new StringRedisTemplate(factory);
    }

    @AfterAll static void close() { factory.destroy(); }

    @BeforeEach void setup() {
        userId = -java.util.concurrent.ThreadLocalRandom.current().nextLong(1, Long.MAX_VALUE);
        String prefix = "stockflow:ai:quota:{" + userId + "}:";
        keys = List.of(prefix + "minute", prefix + "day");
        properties = new AiRateLimitProperties();
        limiter = new AiRateLimiter(redis, properties);
    }

    @AfterEach void cleanup() { redis.delete(keys); }

    @Test void minuteLimitIsExactAndRejectedRequestsDoNotIncrementDailyCounter() {
        for (int i = 0; i < 10; i++) limiter.consume(userId);
        var exception = assertThrows(ResponseStatusException.class, () -> limiter.consume(userId));
        assertEquals(429, exception.getStatusCode().value());
        assertEquals("10", redis.opsForValue().get(keys.get(0)));
        assertEquals("10", redis.opsForValue().get(keys.get(1)));
        long retry = Long.parseLong(exception.getHeaders().getFirst("Retry-After"));
        assertTrue(retry >= 1 && retry <= 60);
        assertTrue(redis.getExpire(keys.get(1)) > 86300);
    }

    @Test void dailyLimitBlocksEvenWhenMinuteBudgetRemains() {
        properties.setMinuteLimit(200);
        properties.setDailyLimit(3);
        for (int i = 0; i < 3; i++) limiter.consume(userId);
        var exception = assertThrows(ResponseStatusException.class, () -> limiter.consume(userId));
        assertEquals(429, exception.getStatusCode().value());
        assertTrue(Long.parseLong(exception.getHeaders().getFirst("Retry-After")) > 86300);
        assertEquals("3", redis.opsForValue().get(keys.get(0)));
    }

    @Test void twoBackendInstancesCannotOverspendUnderConcurrency() throws Exception {
        var second = new AiRateLimiter(redis, properties);
        var gate = new CountDownLatch(1);
        var executor = Executors.newFixedThreadPool(12);
        try {
            var futures = new ArrayList<Future<Boolean>>();
            for (int i = 0; i < 40; i++) {
                AiRateLimiter target = i % 2 == 0 ? limiter : second;
                futures.add(executor.submit(() -> {
                    gate.await();
                    try { target.consume(userId); return true; }
                    catch (ResponseStatusException exception) {
                        assertEquals(429, exception.getStatusCode().value());
                        return false;
                    }
                }));
            }
            gate.countDown();
            int admitted = 0;
            for (var future : futures) if (future.get(10, TimeUnit.SECONDS)) admitted++;
            assertEquals(10, admitted);
            assertEquals("10", redis.opsForValue().get(keys.get(1)));
        } finally { executor.shutdownNow(); }
    }

    @Test void expiryRestoresMinuteBudgetAndKeepsDailyCount() throws Exception {
        properties.setMinuteLimit(1);
        limiter.consume(userId);
        assertEquals(429, assertThrows(ResponseStatusException.class, () -> limiter.consume(userId)).getStatusCode().value());
        redis.expire(keys.get(0), Duration.ofMillis(20));
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(2);
        while (Boolean.TRUE.equals(redis.hasKey(keys.get(0))) && System.nanoTime() < deadline) Thread.sleep(10);
        assertFalse(Boolean.TRUE.equals(redis.hasKey(keys.get(0))));
        limiter.consume(userId);
        assertEquals("1", redis.opsForValue().get(keys.get(0)));
        assertEquals("2", redis.opsForValue().get(keys.get(1)));
    }

    @Test void usersHaveIndependentBudgetsAndBlockedRequestsDoNotExtendExpiry() {
        properties.setMinuteLimit(1);
        limiter.consume(userId);
        long ttl = redis.getExpire(keys.get(0), TimeUnit.MILLISECONDS);
        assertThrows(ResponseStatusException.class, () -> limiter.consume(userId));
        assertTrue(redis.getExpire(keys.get(0), TimeUnit.MILLISECONDS) <= ttl);
        long secondId = userId + 1;
        String secondPrefix = "stockflow:ai:quota:{" + secondId + "}:";
        try { limiter.consume(secondId); }
        finally { redis.delete(List.of(secondPrefix + "minute", secondPrefix + "day")); }
    }
}
