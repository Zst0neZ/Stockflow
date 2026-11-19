package com.stockflow.backend.ai;

import com.stockflow.backend.common.GlobalExceptionHandler;
import com.stockflow.backend.config.SecurityConfig;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.*;
import org.springframework.http.MediaType;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.junit.jupiter.SpringExtension;
import org.springframework.test.context.web.WebAppConfiguration;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;

import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@ExtendWith(SpringExtension.class)
@WebAppConfiguration
@ContextConfiguration(classes = AiControllerTest.Config.class)
class AiControllerTest {
    @Autowired WebApplicationContext context;
    @Autowired AiService service;
    @Autowired com.stockflow.backend.inventory.InventoryService inventory;
    MockMvc mvc;

    @BeforeEach
    void setUp() {
        reset(service, inventory);
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    }

    @Test
    void aiUsersCannotBypassExistingInventoryWritePermissions() throws Exception {
        String body = """
                {"operations":[{"requestId":"11111111-1111-1111-1111-111111111111",
                "type":"STOCK_IN","productId":1,"warehouseId":1,"quantity":20,"reason":"采购"}]}
                """;
        for (String role : java.util.List.of("viewer", "admin")) {
            mvc.perform(post("/api/inventory/operations/batch")
                    .with(jwt().jwt(token -> token.subject("7")).authorities(new SimpleGrantedAuthority("ROLE_" + role)))
                    .contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isForbidden());
        }
        verifyNoInteractions(inventory);
        mvc.perform(post("/api/inventory/operations/batch")
                .with(jwt().jwt(token -> token.subject("7")).authorities(new SimpleGrantedAuthority("ROLE_operator")))
                .contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isCreated());
        verify(inventory).operateBatch(any(), eq(7L));
    }

    @Test
    void anonymousRequestDoesNotCallModel() throws Exception {
        mvc.perform(post("/api/ai/chat").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"你好\"}"))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(service);
    }

    @Test
    void authenticatedViewerCanChat() throws Exception {
        when(service.chat(7L, null, "你好")).thenReturn(new AiChatResponse("你好，我是库存助手。", java.util.List.of(), "11111111-1111-1111-1111-111111111111", null, java.util.List.of()));
        mvc.perform(post("/api/ai/chat").with(jwt().jwt(token -> token.subject("7")).authorities(new SimpleGrantedAuthority("ROLE_viewer")))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"message\":\"你好\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reply").value("你好，我是库存助手。"));
    }

    @Test
    void invalidInputDoesNotCallModel() throws Exception {
        for (String body : new String[]{"{}", "{\"message\":\"   \"}",
                "{\"message\":\"" + "a".repeat(2001) + "\"}", "{", "{\"message\":\"你好\",\"conversationId\":\"bad-id\"}"}) {
            mvc.perform(post("/api/ai/chat").with(jwt().jwt(token -> token.subject("7"))).contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message").isString());
        }
        verifyNoInteractions(service);
    }

    @Test
    void conversationUsesJwtIdentityAndDeleteRequiresLogin() throws Exception {
        String id = "11111111-1111-1111-1111-111111111111";
        when(service.chat(7L, id, "继续")).thenReturn(new AiChatResponse("回答", java.util.List.of(), id, null, java.util.List.of()));
        mvc.perform(post("/api/ai/chat").with(jwt().jwt(token -> token.subject("7")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"继续\",\"conversationId\":\"" + id + "\",\"userId\":99}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.conversationId").value(id));
        verify(service).chat(7L, id, "继续");
        mvc.perform(delete("/api/ai/conversations/" + id)).andExpect(status().isUnauthorized());
        verify(service, never()).deleteConversation(anyLong(), anyString());
        mvc.perform(delete("/api/ai/conversations/" + id).with(jwt().jwt(token -> token.subject("7"))))
                .andExpect(status().isNoContent());
        verify(service).deleteConversation(7L, id);
    }

    @Test
    void quotaExceededReturns429WithRetryAfter() throws Exception {
        when(service.chat(7L, null, "你好")).thenThrow(new AiRateLimiter.LimitExceeded(10, 100, 45));
        mvc.perform(post("/api/ai/chat").with(jwt().jwt(token -> token.subject("7")))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"message\":\"你好\",\"userId\":99}"))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().string("Retry-After", "45"))
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("调用次数已达上限")));
        verify(service).chat(7L, null, "你好");
    }

    @Test
    void serviceFailureUsesExistingErrorFormat() throws Exception {
        when(service.chat(7L, null, "你好")).thenThrow(new ResponseStatusException(HttpStatus.BAD_GATEWAY, "AI 服务调用失败"));
        mvc.perform(post("/api/ai/chat").with(jwt().jwt(token -> token.subject("7"))).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"你好\"}"))
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.message").value("AI 服务调用失败"));
    }

    @Configuration
    @EnableWebMvc
    @EnableWebSecurity
    @Import({SecurityConfig.class, AiController.class, GlobalExceptionHandler.class, com.stockflow.backend.inventory.InventoryController.class})
    static class Config {
        @Bean AiService aiService() { return mock(AiService.class); }
        @Bean com.stockflow.backend.inventory.InventoryService inventoryService() { return mock(com.stockflow.backend.inventory.InventoryService.class); }
        @Bean JwtDecoder jwtDecoder() { return mock(JwtDecoder.class); }
    }
}
