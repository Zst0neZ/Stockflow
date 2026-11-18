package com.stockflow.backend.config;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.junit.jupiter.SpringExtension;
import org.springframework.test.context.web.WebAppConfiguration;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

import static org.hamcrest.Matchers.hasItems;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@ExtendWith(SpringExtension.class)
@WebAppConfiguration
@ContextConfiguration(classes = SecurityErrorResponseTest.TestConfig.class)
class SecurityErrorResponseTest {
    @Autowired
    private WebApplicationContext context;

    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    }

    @Test
    void missingTokenReturnsJsonAndBearerChallenge() throws Exception {
        mvc.perform(get("/api/private"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string("WWW-Authenticate", "Bearer"))
                .andExpect(content().json("{\"message\":\"未登录或登录凭证已失效，请重新登录\"}"));
    }

    @Test
    void invalidTokenReturnsSameJsonContract() throws Exception {
        mvc.perform(get("/api/private").header("Authorization", "Bearer invalid-token"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().json("{\"message\":\"未登录或登录凭证已失效，请重新登录\"}"));
    }

    @Test
    void bearerRequestMapsAllRolesAndPreservesSubject() throws Exception {
        mvc.perform(get("/api/private").header("Authorization", "Bearer multi-role-token"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.userId").value("10"))
                .andExpect(jsonPath("$.authorities", hasItems("ROLE_admin", "ROLE_operator")));
    }

    @Test
    void adminDoesNotAutomaticallyGainOperatorRole() throws Exception {
        mvc.perform(get("/api/private").header("Authorization", "Bearer admin-token"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.authorities", hasItem("ROLE_admin")))
                .andExpect(jsonPath("$.authorities", not(hasItem("ROLE_operator"))));
    }

    @Test
    void tokenWithoutRolesDoesNotGainBusinessRoles() throws Exception {
        mvc.perform(get("/api/private").header("Authorization", "Bearer no-roles-token"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.authorities", not(hasItem("ROLE_admin"))))
                .andExpect(jsonPath("$.authorities", not(hasItem("ROLE_operator"))))
                .andExpect(jsonPath("$.authorities", not(hasItem("ROLE_viewer"))));
    }

    @Configuration
    @EnableWebMvc
    @EnableWebSecurity
    @Import(SecurityConfig.class)
    static class TestConfig {
        @Bean
        JwtDecoder jwtDecoder() {
            JwtDecoder decoder = mock(JwtDecoder.class);
            when(decoder.decode(anyString())).thenThrow(new BadJwtException("Invalid token"));
            doReturn(Jwt.withTokenValue("multi-role-token")
                    .header("alg", "HS256").subject("10")
                    .claim("roles", List.of("admin", "operator")).build())
                    .when(decoder).decode("multi-role-token");
            doReturn(Jwt.withTokenValue("admin-token")
                    .header("alg", "HS256").subject("10")
                    .claim("roles", List.of("admin")).build())
                    .when(decoder).decode("admin-token");
            doReturn(Jwt.withTokenValue("no-roles-token")
                    .header("alg", "HS256").subject("10").build())
                    .when(decoder).decode("no-roles-token");
            return decoder;
        }

        @Bean
        TestController testController() {
            return new TestController();
        }
    }

    @RestController
    static class TestController {
        @GetMapping("/api/private")
        Identity identity(Authentication authentication) {
            return new Identity(authentication.getName(), authentication.getAuthorities().stream()
                    .map(GrantedAuthority::getAuthority).toList());
        }
    }

    record Identity(String userId, List<String> authorities) {
    }
}
