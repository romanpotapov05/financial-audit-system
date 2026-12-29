package com.audit.system.user.dto;

import com.audit.system.user.entity.RoleName;

import java.time.Instant;
import java.util.Set;

public record UserResponse(
        Long id,
        String email,
        String firstName,
        String lastName,
        Long departmentId,
        String departmentName,
        boolean active,
        Set<RoleName> roles,
        Long version,
        Instant createdAt,
        Instant updatedAt
) {
}
