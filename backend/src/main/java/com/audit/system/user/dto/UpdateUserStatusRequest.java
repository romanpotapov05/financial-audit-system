package com.audit.system.user.dto;

import jakarta.validation.constraints.NotNull;

public record UpdateUserStatusRequest(
        @NotNull
        Boolean active,
        @NotNull
        Long version
) {
}
