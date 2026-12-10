package com.stockflow.backend.inventory;

import com.stockflow.backend.common.GlobalExceptionHandler;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.security.web.method.annotation.AuthenticationPrincipalArgumentResolver;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class InventoryControllerTest {
    private final InventoryService service = mock(InventoryService.class);
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        Jwt jwt = Jwt.withTokenValue("inventory-test").header("alg", "none").subject("7").build();
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt));
        mvc = MockMvcBuilders.standaloneSetup(new InventoryController(service))
                .setControllerAdvice(new GlobalExceptionHandler())
                .setCustomArgumentResolvers(new AuthenticationPrincipalArgumentResolver())
                .build();
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void staleAdjustmentReturnsCodeAndMessage() throws Exception {
        when(service.operateBatch(any(), eq(7L))).thenThrow(new InventoryPreviewStaleException());
        mvc.perform(post("/api/inventory/operations/batch").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"operations":[{"requestId":"11111111-1111-1111-1111-111111111111",
                                "type":"ADJUSTMENT","productId":1,"warehouseId":1,"quantity":8,"reason":"盘点",
                                "expectedInventoryVersion":-1}]}
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVENTORY_PREVIEW_STALE"))
                .andExpect(jsonPath("$.message").isString());
    }

    @Test
    void batchCannotContainNullOperations() throws Exception {
        mvc.perform(post("/api/inventory/operations/batch").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"operations\":[null]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("库存操作不能为空"));
        verifyNoInteractions(service);
    }
}
