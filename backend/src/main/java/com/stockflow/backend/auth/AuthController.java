package com.stockflow.backend.auth;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    public RegisterResponse register(
            @Valid @RequestBody RegisterRequest request
    ) {
        long userId = authService.register(request);

        return new RegisterResponse(userId, "注册成功");
    }

    public record RegisterResponse(
            long userId,
            String message
    ) {
    }

    @PostMapping("/login")
    public LoginResponse login(
            @Valid @RequestBody LoginRequest request
    ) {
        String token = authService.login(request);
        return new LoginResponse(token, "Bearer");
    }
    public record LoginResponse(
            String token,
            String tokenType
    ){

    }
    @GetMapping("/me")
    public MeResponse me(
            @AuthenticationPrincipal Jwt jwt
    ){
        return new MeResponse(jwt.getSubject());
    }
    public record MeResponse(
            String userId
    ){
    }
}
