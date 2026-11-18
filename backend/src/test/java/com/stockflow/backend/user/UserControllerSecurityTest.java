package com.stockflow.backend.user;

import com.stockflow.backend.common.GlobalExceptionHandler;
import com.stockflow.backend.config.JwtConfig;
import com.stockflow.backend.config.SecurityConfig;
import com.stockflow.backend.config.UserTokenValidator;
import com.stockflow.backend.role.Role;
import com.stockflow.backend.role.RoleRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Sort;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.junit.jupiter.SpringExtension;
import org.springframework.test.context.web.WebAppConfiguration;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@ExtendWith(SpringExtension.class)
@WebAppConfiguration
@ContextConfiguration(classes = UserControllerSecurityTest.TestConfig.class)
@TestPropertySource(properties = {
        "jwt.secret=MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY="
})
class UserControllerSecurityTest {
    @Autowired
    private WebApplicationContext context;
    @Autowired
    private JwtEncoder encoder;
    @Autowired
    private UserRepository repository;
    @Autowired
    private RoleRepository roleRepository;

    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        reset(repository);
        reset(roleRepository);
        User user = new User("demo_viewer", "password-hash-must-not-be-exposed", "演示查看者");
        ReflectionTestUtils.setField(user, "id", 7L);
        Role viewer = new Role();
        ReflectionTestUtils.setField(viewer, "code", "viewer");
        user.addRole(viewer);
        when(repository.findAll(any(Sort.class))).thenReturn(List.of(user));
        User actor = new User("admin_test", "unused-hash", "Admin");
        ReflectionTestUtils.setField(actor, "id", 10L);
        Role admin = new Role();
        ReflectionTestUtils.setField(admin, "code", "admin");
        actor.addRole(admin);
        when(repository.findById(10L)).thenReturn(Optional.of(actor));
        when(repository.findById(7L)).thenReturn(Optional.of(user));
        when(repository.findByIdForUpdate(10L)).thenReturn(Optional.of(actor));
        when(repository.findByIdForUpdate(7L)).thenReturn(Optional.of(user));
        when(roleRepository.findByCodeForUpdate("admin")).thenReturn(Optional.of(admin));
        when(roleRepository.findAllByCodeIn(java.util.Set.of("admin"))).thenReturn(List.of(admin));
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    }

    @ParameterizedTest
    @CsvSource({"viewer, 403", "operator, 403", "admin, 200", "admin|operator, 200"})
    void onlyAdminCanListUsers(String roles, int expectedStatus) throws Exception {
        var result = mvc.perform(get("/api/users")
                        .header("Authorization", "Bearer " + token(List.of(roles.split("\\|")))))
                .andExpect(status().is(expectedStatus));
        if (expectedStatus == 200) {
            result.andExpect(content().json("""
                    [{"id":"7","username":"demo_viewer","displayName":"演示查看者",
                      "enabled":true,"roles":["viewer"]}]
                    """))
                    .andExpect(jsonPath("$[0].passwordHash").doesNotExist())
                    .andExpect(jsonPath("$[0].password_hash").doesNotExist());
            verify(repository).findAll(Sort.by(Sort.Direction.ASC, "id"));
        } else {
            result.andExpect(jsonPath("$.message").value("没有权限执行此操作"));
            verify(repository, never()).findAll(any(Sort.class));
        }
    }

    @Test
    void missingTokenCannotReadUsers() throws Exception {
        mvc.perform(get("/api/users"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("未登录或登录凭证已失效，请重新登录"));
        verifyNoInteractions(repository);
    }

    @Test
    void invalidTokenCannotReadUsers() throws Exception {
        mvc.perform(get("/api/users").header("Authorization", "Bearer invalid-token"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").isString());
        verifyNoInteractions(repository);
    }

    @Test
    void emptyUserListReturnsAnArray() throws Exception {
        when(repository.findAll(any(Sort.class))).thenReturn(List.of());
        mvc.perform(get("/api/users").header("Authorization", "Bearer " + token(List.of("admin"))))
                .andExpect(status().isOk())
                .andExpect(content().json("[]"));
    }

    @ParameterizedTest
    @CsvSource({"viewer, 403", "operator, 403", "admin, 200", "admin|operator, 200"})
    void roleUpdateIsAdminOnly(String roles, int expectedStatus) throws Exception {
        mvc.perform(put("/api/users/7/roles")
                        .header("Authorization", "Bearer " + token(List.of(roles.split("\\|"))))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"roles\":[\"admin\"]}"))
                .andExpect(status().is(expectedStatus));
        if (expectedStatus == 403) verify(repository, never()).findByIdForUpdate(anyLong());
    }

    @Test
    void roleUpdateInvalidatesExistingSignedToken() throws Exception {
        String oldToken = tokenForUser(7L, List.of("viewer"), 0L);
        mvc.perform(put("/api/users/7/roles")
                        .header("Authorization", "Bearer " + token(List.of("admin")))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"roles\":[\"admin\"]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.roles[0]").value("admin"));
        mvc.perform(get("/api/users").header("Authorization", "Bearer " + oldToken))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/api/users")
                        .header("Authorization", "Bearer " + tokenForUser(7L, List.of("admin"), 1L)))
                .andExpect(status().isOk());
    }

    @Test
    void validatesRoleSelectionAndRejectsSelfEditing() throws Exception {
        for (String body : List.of("{}", "{\"roles\":[]}", "{\"roles\":[\"root\"]}",
                "{\"roles\":[null]}", "{\"roles\":[\"viewer\",\"viewer\"]}")) {
            mvc.perform(put("/api/users/7/roles")
                            .header("Authorization", "Bearer " + token(List.of("admin")))
                            .contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message").isString());
        }
        mvc.perform(put("/api/users/10/roles")
                        .header("Authorization", "Bearer " + token(List.of("admin")))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"roles\":[\"operator\"]}"))
                .andExpect(status().isForbidden());
    }

    private String token(List<String> roles) {
        return tokenForUser(10L, roles, 0L);
    }

    private String tokenForUser(long userId, List<String> roles, long authVersion) {
        Instant now = Instant.now();
        return encoder.encode(JwtEncoderParameters.from(
                JwsHeader.with(MacAlgorithm.HS256).build(),
                JwtClaimsSet.builder().issuer("stockflow").subject(Long.toString(userId))
                        .issuedAt(now).expiresAt(now.plusSeconds(900))
                        .claim("roles", roles).claim("authVersion", authVersion).build()
        )).getTokenValue();
    }

    @Configuration
    @EnableWebMvc
    @EnableWebSecurity
    @Import({SecurityConfig.class, JwtConfig.class, UserController.class,
            UserService.class, GlobalExceptionHandler.class, UserTokenValidator.class})
    static class TestConfig {
        @Bean
        UserRepository userRepository() {
            return mock(UserRepository.class);
        }

        @Bean
        RoleRepository roleRepository() {
            return mock(RoleRepository.class);
        }
    }
}
