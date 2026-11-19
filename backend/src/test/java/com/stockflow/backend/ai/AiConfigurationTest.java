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
    void aiProfileBindsToInstalledDeepSeekVersionWithoutNetworkCalls() {
        var yaml = new YamlPropertiesFactoryBean();
        yaml.setResources(new ClassPathResource("application-ai.yaml"));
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
    }
}
