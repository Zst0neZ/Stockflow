package com.stockflow.backend.config;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.core.annotation.Order;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.junit.jupiter.SpringExtension;
import org.springframework.test.context.web.WebAppConfiguration;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.test.util.ReflectionTestUtils;
import com.stockflow.backend.user.User;
import com.stockflow.backend.user.UserRepository;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@ExtendWith(SpringExtension.class)
@WebAppConfiguration
@ContextConfiguration(classes = SecurityRoleAuthorizationTest.TestConfig.class)
// Fixed test-only key; never read or replace the application's real JWT_SECRET.
@TestPropertySource(properties = {
        "jwt.secret=MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY="
})
class SecurityRoleAuthorizationTest {
    @Autowired
    private WebApplicationContext context;

    @Autowired
    private JwtEncoder encoder;

    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    }

    @ParameterizedTest(name = "roles={0}: admin={1}, operator={2}")
    @CsvSource({
            "viewer, 403, 403",
            "admin, 200, 403",
            "operator, 403, 200",
            "admin|operator, 200, 200"
    })
    void rolesControlBothEndpoints(String roles, int adminStatus, int operatorStatus) throws Exception {
        String token = issueToken(List.of(roles.split("\\|")), Instant.now().plusSeconds(900));
        assertAccess("admin", token, adminStatus);
        assertAccess("operator", token, operatorStatus);
    }

    @ParameterizedTest
    @CsvSource({"viewer,403", "operator,403", "admin,200", "admin|operator,200"})
    void onlyAdminCanImportOrDirectlySearchKnowledge(String roles, int expected) throws Exception {
        String token = issueToken(List.of(roles.split("\\|")), Instant.now().plusSeconds(900));
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/knowledge/reindex")
                .header("Authorization", "Bearer " + token)).andExpect(status().is(expected));
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/knowledge/search")
                .header("Authorization", "Bearer " + token).contentType("application/json")
                .content("{\"query\":\"盘点怎么填\"}")).andExpect(status().is(expected));
    }

    @org.junit.jupiter.api.Test
    void anonymousCannotImportKnowledge() throws Exception {
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/knowledge/reindex"))
                .andExpect(status().isUnauthorized());
    }

    @ParameterizedTest
    @ValueSource(strings = {"admin", "operator"})
    void missingTokenReturns401(String endpoint) throws Exception {
        mvc.perform(get("/api/role-check/" + endpoint))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string("WWW-Authenticate", "Bearer"))
                .andExpect(jsonPath("$.message").value("未登录或登录凭证已失效，请重新登录"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"admin", "operator"})
    void modifiedSignatureReturns401(String endpoint) throws Exception {
        String token = issueToken(List.of("admin", "operator"), Instant.now().plusSeconds(900));
        int signatureStart = token.lastIndexOf('.') + 1;
        char replacement = token.charAt(signatureStart) == 'A' ? 'B' : 'A';
        String modified = token.substring(0, signatureStart) + replacement
                + token.substring(signatureStart + 1);
        assertAccess(endpoint, modified, 401);
    }

    @ParameterizedTest
    @ValueSource(strings = {"admin", "operator"})
    void expiredTokenReturns401(String endpoint) throws Exception {
        // Well outside the decoder's default clock-skew tolerance.
        String token = issueToken(List.of("admin", "operator"), Instant.now().minusSeconds(600));
        assertAccess(endpoint, token, 401);
    }

    @ParameterizedTest
    @ValueSource(strings = {"admin", "operator"})
    void tokenWithoutRolesReturns403(String endpoint) throws Exception {
        assertAccess(endpoint, issueToken(null, Instant.now().plusSeconds(900)), 403);
    }

    private String issueToken(List<String> roles, Instant expiry) {
        JwtClaimsSet.Builder claims = JwtClaimsSet.builder()
                .issuer("stockflow")
                .subject("10")
                .issuedAt(Instant.now().minusSeconds(3600))
                .claim("authVersion", 0L)
                .expiresAt(expiry);
        if (roles != null) {
            claims.claim("roles", roles);
        }
        return encoder.encode(JwtEncoderParameters.from(
                JwsHeader.with(MacAlgorithm.HS256).build(), claims.build())).getTokenValue();
    }

    private void assertAccess(String endpoint, String token, int expectedStatus) throws Exception {
        var result = mvc.perform(get("/api/role-check/" + endpoint)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().is(expectedStatus));
        if (expectedStatus == 200) {
            result.andExpect(jsonPath("$.message").value("访问成功"));
        } else {
            result.andExpect(jsonPath("$.message").value(expectedStatus == 403
                    ? "没有权限执行此操作"
                    : "未登录或登录凭证已失效，请重新登录"));
        }
    }

    @Configuration
    @EnableWebMvc
    @EnableWebSecurity
    @Import({SecurityConfig.class, JwtConfig.class, UserTokenValidator.class,
            com.stockflow.backend.knowledge.KnowledgeController.class})
    static class TestConfig {
        @Bean
        com.stockflow.backend.knowledge.KnowledgeService knowledgeService() {
            var service = mock(com.stockflow.backend.knowledge.KnowledgeService.class);
            when(service.reindex(false)).thenReturn(new com.stockflow.backend.knowledge.KnowledgeService.IndexResult("INDEXED", 66, "test"));
            when(service.search("盘点怎么填")).thenReturn(new com.stockflow.backend.knowledge.KnowledgeService.SearchResult("NO_MATCH", "未找到", List.of()));
            return service;
        }
        @Bean
        UserRepository userRepository() {
            UserRepository repository = mock(UserRepository.class);
            User user = new User("test", "unused-hash", "Test");
            ReflectionTestUtils.setField(user, "id", 10L);
            when(repository.findById(10L)).thenReturn(Optional.of(user));
            return repository;
        }

        @Bean
        @Order(0)
        SecurityFilterChain roleCheckFilterChain(
                HttpSecurity http, JwtAuthenticationConverter converter
        ) throws Exception {
            http.securityMatcher("/api/role-check/**")
                    .authorizeHttpRequests(auth -> auth
                            .requestMatchers("/api/role-check/admin").hasRole("admin")
                            .requestMatchers("/api/role-check/operator").hasRole("operator"));
            // Reuse the actual filter-chain configuration and handlers, adding only test routes.
            // Direct construction avoids calling a proxied @Bean method that would return
            // the already-created production chain instead of building this test-only chain.
            return new SecurityConfig().securityFilterChain(http, converter);
        }

        @Bean
        RoleCheckController roleCheckController() {
            return new RoleCheckController();
        }
    }

    @RestController
    static class RoleCheckController {
        @GetMapping({"/api/role-check/admin", "/api/role-check/operator"})
        Map<String, String> check() {
            return Map.of("message", "访问成功");
        }
    }
}
