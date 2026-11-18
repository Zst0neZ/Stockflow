package com.stockflow.backend.user;

import com.stockflow.backend.role.Role;
import com.stockflow.backend.role.RoleRepository;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.HashSet;
import java.util.Set;
import java.util.stream.Collectors;

@Service
public class UserService {
    private final UserRepository userRepository;
    private final RoleRepository roleRepository;

    public UserService(UserRepository userRepository, RoleRepository roleRepository) {
        this.userRepository = userRepository;
        this.roleRepository = roleRepository;
    }

    @Transactional(readOnly = true)
    public List<UserResponse> listUsers() {
        return userRepository.findAll(Sort.by(Sort.Direction.ASC, "id")).stream()
                .map(this::toResponse)
                .toList();
    }

    @Transactional
    public UserResponse updateRoles(long actorId, long userId, List<String> requestedRoles) {
        if (actorId == userId) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "请由其他管理员修改你的角色");
        }

        Set<String> codes = new HashSet<>(requestedRoles);
        if (codes.isEmpty() || codes.size() != requestedRoles.size()
                || !Set.of("admin", "operator", "viewer").containsAll(codes)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "请选择有效且不重复的角色");
        }

        // All role changes lock this existing row first, serializing admin-count checks.
        roleRepository.findByCodeForUpdate("admin")
                .orElseThrow(() -> new IllegalStateException("admin角色不存在"));

        User actor = userRepository.findByIdForUpdate(actorId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.FORBIDDEN, "管理员账号不存在"));
        if (!actor.isEnabled() || actor.getRoles().stream().noneMatch(role -> "admin".equals(role.getCode()))) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "当前账号没有管理用户的权限");
        }

        User user = userRepository.findByIdForUpdate(userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "用户不存在"));
        Set<String> currentRoles = user.getRoles().stream().map(Role::getCode).collect(Collectors.toSet());
        if (currentRoles.equals(codes)) {
            return toResponse(user);
        }

        if (user.isEnabled() && currentRoles.contains("admin") && !codes.contains("admin")
                && userRepository.countEnabledAdmins() <= 1) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "不能移除最后一个启用管理员的角色");
        }

        List<Role> roles = roleRepository.findAllByCodeIn(codes);
        if (roles.size() != codes.size()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "角色配置不完整，请联系管理员");
        }

        user.replaceRoles(new HashSet<>(roles));
        // The managed entity is flushed with its role associations and authVersion in this transaction.
        return toResponse(user);
    }

    private UserResponse toResponse(User user) {
        return new UserResponse(user.getId().toString(), user.getUsername(), user.getDisplayName(),
                user.isEnabled(), user.getRoles().stream().map(Role::getCode).sorted().toList());
    }
}
