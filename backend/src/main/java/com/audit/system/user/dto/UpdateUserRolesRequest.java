package com.audit.system.user.dto;

import com.audit.system.user.entity.RoleName;
import jakarta.validation.constraints.NotEmpty;

import java.util.Set;

public record UpdateUserRolesRequest(
        @NotEmpty
        Set<RoleName> roles
) {
}
