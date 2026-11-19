package com.stockflow.backend.ai;

import org.junit.jupiter.api.Test;
import org.springframework.ai.model.deepseek.autoconfigure.DeepSeekChatProperties;
import org.springframework.beans.factory.config.YamlPropertiesFactoryBean;
import org.springframework.boot.context.properties.bind.Bindable;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.core.env.PropertiesPropertySource;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.io.ClassPathResource;

import java.util.Properties;

import static org.junit.jupiter.api.Assertions.*;

class AiConfigurationTest {
    @Test
    void rateLimitConfigurationUsesDefaultsAndAllowsEnvironmentOverrides() {
        var yaml = new YamlPropertiesFactoryBean();
        yaml.setResources(new ClassPathResource("application.yaml"));
        var properties = yaml.getObject();
        assertNotNull(properties);
        var environment = new StandardEnvironment();
        environment.getPropertySources().addFirst(new PropertiesPropertySource("redis-test", properties));
        var defaults = Binder.get(environment).bind("stockflow.ai.rate-limit", Bindable.of(AiRateLimitProperties.class)).get();
        assertTrue(defaults.isEnabled());
        assertEquals(10, defaults.getMinuteLimit());
        assertEquals(100, defaults.getDailyLimit());
        properties.setProperty("AI_RATE_LIMIT_MINUTE_LIMIT", "3");
        properties.setProperty("AI_RATE_LIMIT_DAILY_LIMIT", "7");
        var custom = Binder.get(environment).bind("stockflow.ai.rate-limit", Bindable.of(AiRateLimitProperties.class)).get();
        assertEquals(3, custom.getMinuteLimit());
        assertEquals(7, custom.getDailyLimit());
    }

    @Test
    void mainConfigurationEnablesDeepSeekWithoutAnAiProfileOrNetworkCalls() {
        var yaml = new YamlPropertiesFactoryBean();
        yaml.setResources(new ClassPathResource("application.yaml"));
        Properties properties = yaml.getObject();
        assertNotNull(properties);
        properties.setProperty("DEEPSEEK_API_KEY", "test-only-not-a-real-key");
        var environment = new StandardEnvironment();
        environment.getPropertySources().addFirst(new PropertiesPropertySource("ai-test", properties));
        var bound = Binder.get(environment).bind("spring.ai.deepseek.chat",
                Bindable.of(DeepSeekChatProperties.class)).get();
        assertEquals("deepseek-flash", bound.getModel());
        assertEquals(1024, bound.getMaxTokens());
        assertNotNull(bound.getThinking());
        assertEquals("DISABLED", bound.getThinking().type().toString());
        assertEquals("deepseek", environment.getProperty("spring.ai.model.chat"));
        assertEquals("test-only-not-a-real-key", environment.getProperty("spring.ai.deepseek.api-key"));
        assertFalse(new ClassPathResource("application-ai.yaml").exists());
    }
}
