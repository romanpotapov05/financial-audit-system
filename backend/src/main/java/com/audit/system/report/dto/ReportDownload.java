package com.audit.system.report.dto;

import org.springframework.core.io.Resource;

public record ReportDownload(Resource resource, String fileName, long fileSize) {
}
