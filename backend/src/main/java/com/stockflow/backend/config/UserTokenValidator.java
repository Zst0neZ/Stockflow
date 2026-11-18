package com.stockflow.backend.config;

import com.stockflow.backend.user.User;
import com.stockflow.backend.user.UserRepository;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;

@Component
public class UserTokenValidator implements OAuth2TokenValidator<Jwt> {
    private final UserRepository userRepository;

    public UserTokenValidator(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    @Override
    public OAuth2TokenValidatorResult validate(Jwt jwt) {
        long userId;
        long version;
        try {
            userId = Long.parseLong(jwt.getSubject());
            Object claim = jwt.getClaim("authVersion");
            if (!(claim instanceof Number number) || jwt.getExpiresAt() == null) {
                return invalid();
            }
            version = number.longValue();
        } catch (IllegalArgumentException exception) {
            return invalid();
        }

        User user = userRepository.findById(userId).orElse(null);
        return user != null && user.isEnabled() && user.getAuthVersion() == version
                ? OAuth2TokenValidatorResult.success() : invalid();
    }

    private OAuth2TokenValidatorResult invalid() {
        return OAuth2TokenValidatorResult.failure(
                new OAuth2Error("invalid_token", "用户状态或安全版本已变化", null));
    }
}
