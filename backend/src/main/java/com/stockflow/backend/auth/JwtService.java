package com.stockflow.backend.auth;

import com.stockflow.backend.role.Role;
import com.stockflow.backend.user.User;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;


@Service
public class JwtService {
    private static final long ACCESS_TOKEN_MINUTES = 15;
    private final JwtEncoder jwtEncoder;
    public JwtService(JwtEncoder jwtEncoder) {
        this.jwtEncoder = jwtEncoder;
    }

    public String generateAccessToken(User user) {
        Instant now = Instant.now();
        List<String> roles = user.getRoles()
                .stream()
                .map(Role::getCode)
                .toList();

        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer("stockflow")
                .issuedAt(now)
                .expiresAt(now.plus(ACCESS_TOKEN_MINUTES, ChronoUnit.MINUTES))
                .subject(user.getId().toString())
                .claim("roles", roles)
                .claim("authVersion",user.getAuthVersion())
                .build();

        JwsHeader header = JwsHeader
                .with(MacAlgorithm.HS256)
                .build();

        JwtEncoderParameters parameters =
                JwtEncoderParameters.from(header, claims);

        return jwtEncoder
                .encode(parameters)
                .getTokenValue();
    }
}
