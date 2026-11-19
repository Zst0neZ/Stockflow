package com.stockflow.backend.ai;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.core.io.ClassPathResource;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import java.util.List;

@Service
@EnableConfigurationProperties(AiRateLimitProperties.class)
public class AiRateLimiter {
    private final StringRedisTemplate redis;
    private final AiRateLimitProperties properties;
    private static final DefaultRedisScript<List> SCRIPT = new DefaultRedisScript<>();
    static {
        SCRIPT.setLocation(new ClassPathResource("redis/ai-rate-limit.lua"));
        SCRIPT.setResultType(List.class);
    }

    public AiRateLimiter(StringRedisTemplate redis, AiRateLimitProperties properties) {
        this.redis = redis;
        this.properties = properties;
    }

    public void consume(long userId) {
        if (!properties.isEnabled()) return;
        // User identity comes from verified JWT, never from a request body or client-provided key.
        String prefix = "stockflow:ai:quota:{" + userId + "}:";
        List<?> result;
        try {
            result = redis.execute(SCRIPT, List.of(prefix + "minute", prefix + "day"),
                    Integer.toString(properties.getMinuteLimit()), "60000",
                    Integer.toString(properties.getDailyLimit()), "86400000");
        } catch (DataAccessException exception) {
            throw unavailable();
        }
        if (result == null || result.size() != 2 || !(result.get(0) instanceof Number allowed)
                || !(result.get(1) instanceof Number retry)) throw unavailable();
        if (allowed.longValue() == 1) return;
        if (allowed.longValue() != 0 || retry.longValue() < 1) throw unavailable();
        throw new LimitExceeded(properties.getMinuteLimit(), properties.getDailyLimit(), retry.longValue());
    }

    private static ResponseStatusException unavailable() {
        return new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "AI 次数校验暂不可用，请稍后重试");
    }

    static class LimitExceeded extends ResponseStatusException {
        private final HttpHeaders headers = new HttpHeaders();
        LimitExceeded(int minuteLimit, int dailyLimit, long retrySeconds) {
            super(HttpStatus.TOO_MANY_REQUESTS, "AI 调用次数已达上限（每分钟 " + minuteLimit
                    + " 次、每24小时 " + dailyLimit + " 次），请在 " + retrySeconds + " 秒后重试");
            headers.set(HttpHeaders.RETRY_AFTER, Long.toString(retrySeconds));
        }
        @Override public HttpHeaders getHeaders() { return headers; }
    }
}
