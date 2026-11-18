package com.stockflow.backend.user;

import com.stockflow.backend.role.Role;
import com.stockflow.backend.role.RoleRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class UserRoleUpdateTest {
    private UserRepository users;
    private RoleRepository roles;
    private UserService service;
    private User actor;
    private User target;
    private Role admin;
    private Role viewer;
    private Role operator;

    @BeforeEach
    void setUp() {
        users = mock(UserRepository.class);
        roles = mock(RoleRepository.class);
        service = new UserService(users, roles);
        admin = role("admin");
        viewer = role("viewer");
        operator = role("operator");
        actor = user(10L, admin);
        target = user(7L, viewer);
        when(roles.findByCodeForUpdate("admin")).thenReturn(Optional.of(admin));
        when(users.findByIdForUpdate(10L)).thenReturn(Optional.of(actor));
        when(users.findByIdForUpdate(7L)).thenReturn(Optional.of(target));
    }

    @Test
    void replacesRolesAndIncrementsVersionOnce() {
        when(roles.findAllByCodeIn(Set.of("admin", "operator"))).thenReturn(List.of(admin, operator));
        UserResponse response = service.updateRoles(10L, 7L, List.of("operator", "admin"));
        assertEquals(List.of("admin", "operator"), response.roles());
        assertEquals(1L, target.getAuthVersion());
        assertFalse(target.getRoles().contains(viewer));
        var order = inOrder(roles, users);
        order.verify(roles).findByCodeForUpdate("admin");
        order.verify(users).findByIdForUpdate(10L);
        order.verify(users).findByIdForUpdate(7L);
    }

    @Test
    void unchangedRolesDoNotInvalidateTokens() {
        service.updateRoles(10L, 7L, List.of("viewer"));
        assertEquals(0L, target.getAuthVersion());
        verify(roles, never()).findAllByCodeIn(any());
    }

    @Test
    void cannotEditOwnRoles() {
        assertStatus(403, () -> service.updateRoles(10L, 10L, List.of("operator")));
        verifyNoInteractions(users, roles);
    }

    @Test
    void rejectsEmptyUnknownAndDuplicateRoles() {
        assertStatus(400, () -> service.updateRoles(10L, 7L, List.of()));
        assertStatus(400, () -> service.updateRoles(10L, 7L, List.of("root")));
        assertStatus(400, () -> service.updateRoles(10L, 7L, List.of("viewer", "viewer")));
        verifyNoInteractions(users, roles);
    }

    @Test
    void rechecksActorsCurrentDatabaseRole() {
        when(users.findByIdForUpdate(10L)).thenReturn(Optional.of(user(10L, viewer)));
        assertStatus(403, () -> service.updateRoles(10L, 7L, List.of("operator")));
        verify(users, never()).findByIdForUpdate(7L);
    }

    @Test
    void disabledActorCannotManageRoles() {
        ReflectionTestUtils.setField(actor, "enabled", false);
        assertStatus(403, () -> service.updateRoles(10L, 7L, List.of("operator")));
    }

    @Test
    void protectsLastEnabledAdmin() {
        target.addRole(admin);
        when(users.countEnabledAdmins()).thenReturn(1L);
        assertStatus(409, () -> service.updateRoles(10L, 7L, List.of("viewer")));
        assertEquals(0L, target.getAuthVersion());
        assertTrue(target.getRoles().contains(admin));
    }

    @Test
    void canDemoteAnotherAdminWhenAnEnabledAdminRemains() {
        target.addRole(admin);
        when(users.countEnabledAdmins()).thenReturn(2L);
        when(roles.findAllByCodeIn(Set.of("viewer"))).thenReturn(List.of(viewer));
        assertEquals(List.of("viewer"), service.updateRoles(10L, 7L, List.of("viewer")).roles());
        assertEquals(1L, target.getAuthVersion());
    }

    @Test
    void rejectsMissingUserAndMissingRoleConfiguration() {
        when(users.findByIdForUpdate(7L)).thenReturn(Optional.empty());
        assertStatus(404, () -> service.updateRoles(10L, 7L, List.of("operator")));
        when(users.findByIdForUpdate(7L)).thenReturn(Optional.of(target));
        when(roles.findAllByCodeIn(Set.of("operator"))).thenReturn(List.of());
        assertStatus(400, () -> service.updateRoles(10L, 7L, List.of("operator")));
        assertEquals(0L, target.getAuthVersion());
    }

    private void assertStatus(int status, Runnable action) {
        assertEquals(status, assertThrows(ResponseStatusException.class, action::run).getStatusCode().value());
    }

    private Role role(String code) {
        Role role = new Role();
        ReflectionTestUtils.setField(role, "code", code);
        return role;
    }

    private User user(long id, Role role) {
        User user = new User("user" + id, "unused-hash", "User");
        ReflectionTestUtils.setField(user, "id", id);
        user.addRole(role);
        return user;
    }
}
