package com.audit.system.audit.dto;

import com.audit.system.audit.entity.AuditStatus;

import java.time.Instant;

public record AuditRevisionResponse(
        Long revisionNumber,
        String revisionType,
        Instant revisionTimestamp,
        String modifiedBy,
        AuditStatus status,
        String title,
        Long departmentId,
        Long leadAuditorId,
        Long approverId
) {
}
