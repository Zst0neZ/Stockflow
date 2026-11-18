package com.stockflow.backend.user;

import java.util.List;

public record UserResponse(
        String id,
        String username,
        String displayName,
        boolean enabled,
        List<String> roles
) {
}
