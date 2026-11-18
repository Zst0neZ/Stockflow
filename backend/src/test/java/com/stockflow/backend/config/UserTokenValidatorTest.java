package com.stockflow.backend.config;

import com.stockflow.backend.user.User;
import com.stockflow.backend.user.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Instant;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class UserTokenValidatorTest {
    @Test
    void rejectsOldTokenAfterRoleVersionChanges() {
        UserRepository repository = mock(UserRepository.class);
        User user = new User("test", "unused", "Test");
        when(repository.findById(10L)).thenReturn(Optional.of(user));
        UserTokenValidator validator = new UserTokenValidator(repository);
        assertFalse(validator.validate(token(0L)).hasErrors());
        ReflectionTestUtils.setField(user, "authVersion", 1L);
        assertTrue(validator.validate(token(0L)).hasErrors());
        assertFalse(validator.validate(token(1L)).hasErrors());
    }

    @Test
    void rejectsDisabledOrDeletedUserAndMissingVersion() {
        UserRepository repository = mock(UserRepository.class);
        User user = new User("test", "unused", "Test");
        ReflectionTestUtils.setField(user, "enabled", false);
        when(repository.findById(10L)).thenReturn(Optional.of(user));
        UserTokenValidator validator = new UserTokenValidator(repository);
        assertTrue(validator.validate(token(0L)).hasErrors());
        when(repository.findById(10L)).thenReturn(Optional.empty());
        assertTrue(validator.validate(token(0L)).hasErrors());
        assertTrue(validator.validate(token(null)).hasErrors());
    }

    private Jwt token(Long version) {
        Jwt.Builder builder = Jwt.withTokenValue("test-token").header("alg", "HS256")
                .subject("10").expiresAt(Instant.now().plusSeconds(900));
        if (version != null) builder.claim("authVersion", version);
        return builder.build();
    }
}
