package com.audit.system.report.controller;

import com.audit.system.report.dto.ReportDownload;
import com.audit.system.report.dto.ReportIntegrityResponse;
import com.audit.system.report.dto.ReportResponse;
import com.audit.system.report.service.AuditReportService;
import com.audit.system.report.service.ReportPdfRenderer.ReportRenderingException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;

@Slf4j
@RestController
@RequestMapping("/api/audits/{auditId}")
@PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'AUDITOR')")
@RequiredArgsConstructor
public class AuditReportController {
    private final AuditReportService reportService;

    @PostMapping("/report")
    public ResponseEntity<ReportResponse> generateReport(@PathVariable Long auditId, Authentication auth) {
        return ResponseEntity.status(HttpStatus.CREATED).body(reportService.generateReport(auditId, auth));
    }

    @GetMapping("/report")
    public ResponseEntity<ReportResponse> getReport(@PathVariable Long auditId, Authentication auth) {
        return ResponseEntity.ok(reportService.getReport(auditId, auth));
    }

    @GetMapping("/report.pdf")
    public ResponseEntity<Resource> downloadReport(@PathVariable Long auditId, Authentication auth) {
        ReportDownload download = reportService.downloadReport(auditId, auth);
        ContentDisposition disposition = ContentDisposition.attachment()
                .filename(download.fileName(), StandardCharsets.UTF_8)
                .build();
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .contentType(MediaType.APPLICATION_PDF)
                .contentLength(download.fileSize())
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                .header("X-Content-Type-Options", "nosniff")
                .body(download.resource());
    }

    @GetMapping("/report/verify")
    public ResponseEntity<ReportIntegrityResponse> verifyIntegrity(@PathVariable Long auditId, Authentication auth) {
        return ResponseEntity.ok(reportService.verifyIntegrity(auditId, auth));
    }

    @ExceptionHandler({ReportRenderingException.class, UncheckedIOException.class})
    public ProblemDetail handleReportFailure(RuntimeException ex) {
        log.error("Failed to process audit report", ex);
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.INTERNAL_SERVER_ERROR,
                "Could not process the audit report.");
        problem.setProperty("timestamp", Instant.now());
        return problem;
    }
}
