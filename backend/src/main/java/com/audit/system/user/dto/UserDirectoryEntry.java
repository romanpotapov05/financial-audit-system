package com.audit.system.user.dto;

import com.audit.system.user.entity.RoleName;

import java.util.Set;

public record UserDirectoryEntry(
        Long id,
        String email,
        String fullName,
        Long departmentId,
        Set<RoleName> roles
) {
}
