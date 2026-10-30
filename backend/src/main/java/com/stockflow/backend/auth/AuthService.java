package com.stockflow.backend.auth;


import com.stockflow.backend.role.RoleRepository;
import com.stockflow.backend.user.UserRepository;
import jakarta.transaction.Transactional;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import com.stockflow.backend.role.Role;
import com.stockflow.backend.user.User;
import com.stockflow.backend.auth.JwtService;

import java.nio.charset.StandardCharsets;

@Service
public class AuthService {
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final RoleRepository roleRepository;
    private final JwtService jwtService;

    public AuthService(UserRepository userRepository,
                       PasswordEncoder passwordEncoder,
                       RoleRepository roleRepository,
                        JwtService jwtService) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.roleRepository = roleRepository;
        this.jwtService = jwtService;

    }
    @Transactional
    public long register(RegisterRequest request){
        //检查账号存在
        if (userRepository.existsByUsername(request.username())){
            throw new ResponseStatusException(HttpStatus.CONFLICT,"账号已存在");
        }
        //BCrypt输入密码不能超过72字节
        if (request.password().getBytes(StandardCharsets.UTF_8).length>72){
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"密码长度不能超过72字节");
        }

        //查询viewer角色
        Role viewerRole = roleRepository.findByCode("viewer").orElseThrow(()->new IllegalStateException("viewer角色不存在"));

        //转换密码为hash
        String passwordHash = passwordEncoder.encode(request.password());

        User user = new User(
                request.username(),
                passwordHash,
                request.displayName()
        );

        user.addRole(viewerRole);

        User savedUser = userRepository.save(user);

        return savedUser.getId();
    }

    @Transactional
    public LoginResponse login(LoginRequest request){
        User user = userRepository.findByUsername(request.username()).orElseThrow(()->new ResponseStatusException(HttpStatus.UNAUTHORIZED,"账号或密码错误"));
        if (!user.isEnabled()){
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,"账号已被禁用");
        }
        boolean psswordMatches = passwordEncoder.matches(request.password(),user.getPasswordHash());
        if (!psswordMatches){
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED,"账号或密码错误");
        }
        String token = jwtService.generateAccessToken(user);
        LoginResponse.UserInfo userInfo =
                new LoginResponse.UserInfo(user.getId().toString(),
                        user.getUsername(),
                        user.getDisplayName(),
                        user.getRoles().stream().map(Role::getCode).toList());
        return new LoginResponse(token, "Bearer", userInfo);
    }

}
