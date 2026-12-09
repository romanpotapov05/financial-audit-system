package com.audit.system.auth.dto;

import java.util.List;

public record CurrentUserResponse(
        String email,
        List<String> roles
) {
}
