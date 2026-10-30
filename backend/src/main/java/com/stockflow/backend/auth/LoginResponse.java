package com.stockflow.backend.auth;

import java.util.List;

public record LoginResponse(String token,
                            String tokenType,
                            UserInfo user) {
    public record UserInfo (String id, String username,
                            String displayName, List<String> roles) {
    }
}
