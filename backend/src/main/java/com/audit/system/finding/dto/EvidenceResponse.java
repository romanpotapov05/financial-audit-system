package com.audit.system.finding.dto;

import java.time.Instant;

public record EvidenceResponse(
        Long id,
        Long findingId,
        String fileName,
        String contentType,
        Long fileSize,
        String sha256Checksum,
        String description,
        Long uploadedById,
        String uploadedByEmail,
        Instant createdAt,
        Instant updatedAt
) {
}