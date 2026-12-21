package com.audit.system.finding.dto;

import org.springframework.core.io.Resource;

public record EvidenceDownload(
        Resource resource,
        String fileName,
        String contentType,
        long fileSize
) {
}