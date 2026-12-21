package com.audit.system.finding.controller;

import com.audit.system.finding.dto.EvidenceDownload;
import com.audit.system.finding.dto.EvidenceIntegrityResponse;
import com.audit.system.finding.dto.EvidenceResponse;
import com.audit.system.finding.service.AuditEvidenceService;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.Resource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.nio.charset.StandardCharsets;
import java.util.List;

@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class AuditEvidenceController {

    private final AuditEvidenceService evidenceService;

    @PostMapping(value = "/findings/{findingId}/evidence", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'AUDITOR', 'AUDITEE')")
    public ResponseEntity<EvidenceResponse> uploadEvidence(
            @PathVariable Long findingId,
            @RequestParam("file") MultipartFile file,
            @RequestParam(value = "description", required = false) String description,
            Authentication auth
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(evidenceService.uploadEvidence(findingId, file, description, auth));
    }

    @GetMapping("/findings/{findingId}/evidence")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'AUDITOR', 'AUDITEE')")
    public ResponseEntity<List<EvidenceResponse>> getEvidenceByFinding(
            @PathVariable Long findingId,
            Authentication auth
    ) {
        return ResponseEntity.ok(evidenceService.getEvidenceByFinding(findingId, auth));
    }

    @GetMapping("/evidence/{id}/download")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'AUDITOR', 'AUDITEE')")
    public ResponseEntity<Resource> downloadEvidence(
            @PathVariable Long id,
            Authentication auth
    ) {
        EvidenceDownload download = evidenceService.downloadEvidence(id, auth);

        ContentDisposition contentDisposition = ContentDisposition.attachment()
                .filename(download.fileName(), StandardCharsets.UTF_8)
                .build();

        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(download.contentType()))
                .contentLength(download.fileSize())
                .header(HttpHeaders.CONTENT_DISPOSITION, contentDisposition.toString())
                .header("X-Content-Type-Options", "nosniff")
                .body(download.resource());
    }

    @GetMapping("/evidence/{id}/verify")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'AUDITOR', 'AUDITEE')")
    public ResponseEntity<EvidenceIntegrityResponse> verifyIntegrity(
            @PathVariable Long id,
            Authentication auth
    ) {
        return ResponseEntity.ok(evidenceService.verifyIntegrity(id, auth));
    }
}