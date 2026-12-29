package com.audit.system.user.dto;

import java.time.Instant;

public record DepartmentResponse(
        Long id,
        String code,
        String name,
        String costCenter,
        Long version,
        Instant createdAt
) {
}
