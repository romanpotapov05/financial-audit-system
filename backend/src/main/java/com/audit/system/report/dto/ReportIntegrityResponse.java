package com.audit.system.report.dto;

import java.time.Instant;

public record ReportIntegrityResponse(
        Long reportId,
        String fileName,
        String expectedSha256,
        String actualSha256,
        boolean valid,
        Instant verifiedAt
) {
}
