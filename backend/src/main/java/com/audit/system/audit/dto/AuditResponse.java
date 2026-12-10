package com.audit.system.audit.dto;

import com.audit.system.audit.entity.AuditStatus;

import java.time.Instant;
import java.time.LocalDate;

public record AuditResponse(
        Long id,
        Long version,
        String referenceCode,
        String title,
        String description,
        AuditStatus status,
        Integer fiscalYear,

        Long departmentId,
        String departmentName,

        Long leadAuditorId,
        String leadAuditorEmail,

        Long approverId,
        String approverEmail,

        LocalDate plannedStartDate,
        LocalDate plannedEndDate,

        LocalDate actualStartDate,
        LocalDate actualEndDate,

        Instant createdAt,
        Instant updatedAt
) {
}
