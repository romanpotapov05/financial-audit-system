package com.audit.system.procedure.dto;

import com.audit.system.procedure.entity.RiskLevel;

import java.math.BigDecimal;
import java.time.Instant;

public record ProcedureResponse(
        Long id,
        Long auditId,
        String auditReferenceCode,
        String code,
        String name,
        String description,
        RiskLevel riskLevel,
        Boolean verified,
        BigDecimal verifiedAmount,
        Long verifiedById,
        String verifiedByEmail,
        String verifiedByFirstName,
        String verifiedByLastName,
        Instant verifiedAt,
        Long version,
        Instant createdAt,
        Instant updatedAt
) {
}
