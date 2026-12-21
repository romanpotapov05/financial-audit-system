package com.audit.system.finding.dto;

import java.time.Instant;

public record EvidenceIntegrityResponse(
        Long evidenceId,
        String fileName,
        String expectedSha256,
        String actualSha256,
        boolean valid,
        Instant verifiedAt
) {
}