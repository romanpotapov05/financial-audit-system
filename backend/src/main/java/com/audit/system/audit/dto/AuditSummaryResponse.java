package com.audit.system.audit.dto;

import com.audit.system.audit.entity.AuditStatus;

import java.time.LocalDate;

public record AuditSummaryResponse(
        Long id,
        String referenceCode,
        String title,
        AuditStatus status,
        Integer fiscalYear,

        Long departmentId,
        String departmentName,

        Long leadAuditorId,
        String leadAuditorEmail,

        LocalDate plannedStartDate,
        LocalDate plannedEndDate
) {
}
