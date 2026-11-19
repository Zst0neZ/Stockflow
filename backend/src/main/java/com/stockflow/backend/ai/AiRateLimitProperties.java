package com.stockflow.backend.ai;

import jakarta.validation.constraints.Min;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties("stockflow.ai.rate-limit")
public class AiRateLimitProperties {
    private boolean enabled = true;
    @Min(1) private int minuteLimit = 10;
    @Min(1) private int dailyLimit = 100;

    public boolean isEnabled() { return enabled; }
    public void setEnabled(boolean enabled) { this.enabled = enabled; }
    public int getMinuteLimit() { return minuteLimit; }
    public void setMinuteLimit(int minuteLimit) { this.minuteLimit = minuteLimit; }
    public int getDailyLimit() { return dailyLimit; }
    public void setDailyLimit(int dailyLimit) { this.dailyLimit = dailyLimit; }
}
