package com.audit.system.user.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record UpdateDepartmentRequest(
        @NotBlank
        @Size(max = 32)
        String code,
        @NotBlank
        @Size(max = 150)
        String name,
        @Size(max = 50)
        String costCenter,
        @NotNull
        Long version
) {
}
