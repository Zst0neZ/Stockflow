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

import java.beans.Transient;
import java.nio.charset.StandardCharsets;

@Service
public class AuthServices {
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final RoleRepository roleRepository;

    public AuthServices(UserRepository userRepository, PasswordEncoder passwordEncoder, RoleRepository roleRepository) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.roleRepository = roleRepository;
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
}
