package com.audit.system.finding.dto;

import com.audit.system.finding.entity.FindingSeverity;
import com.audit.system.finding.entity.FindingStatus;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

public record FindingResponse(
        Long id,
        Long auditId,
        Long procedureId,
        String procedureCode,
        String referenceCode,
        String title,
        String description,
        FindingSeverity severity,
        FindingStatus status,
        BigDecimal financialImpact,
        String remediationPlan,
        String riskAcceptanceReason,
        LocalDate dueDate,
        Long assignedToId,
        String assignedToEmail,
        Long closedById,
        String closedByEmail,
        Instant closedAt,
        Long version,
        Instant createdAt,
        Instant updatedAt
) {
}
