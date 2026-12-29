package com.audit.system.report.dto;

import java.time.Instant;

public record ReportResponse(
        Long id,
        Long auditId,
        String fileName,
        Long fileSize,
        String sha256Checksum,
        String templateVersion,
        Long generatedById,
        String generatedByEmail,
        Instant generatedAt
) {
}
