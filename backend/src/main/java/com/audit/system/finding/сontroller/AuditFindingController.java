package com.audit.system.finding.controller;

import com.audit.system.finding.dto.CreateFindingRequest;
import com.audit.system.finding.dto.FindingResponse;
import com.audit.system.finding.dto.UpdateFindingRequest;
import com.audit.system.finding.dto.UpdateFindingStatusRequest;
import com.audit.system.finding.service.AuditFindingService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class AuditFindingController {

    private final AuditFindingService findingService;

    @PostMapping("/audits/{auditId}/findings")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'AUDITOR')")
    public ResponseEntity<FindingResponse> createFinding(
            @PathVariable Long auditId,
            @Valid @RequestBody CreateFindingRequest request,
            Authentication auth
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(findingService.createFinding(auditId, request, auth));
    }

    @PutMapping("/findings/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'AUDITOR')")
    public ResponseEntity<FindingResponse> updateFinding(
            @PathVariable Long id,
            @Valid @RequestBody UpdateFindingRequest request,
            Authentication auth
    ) {
        return ResponseEntity.ok(findingService.updateFinding(id, request, auth));
    }

    @PatchMapping("/findings/{id}/status")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'AUDITOR', 'AUDITEE')")
    public ResponseEntity<FindingResponse> updateFindingStatus(
            @PathVariable Long id,
            @Valid @RequestBody UpdateFindingStatusRequest request,
            Authentication auth
    ) {
        return ResponseEntity.ok(findingService.updateFindingStatus(id, request, auth));
    }

    @GetMapping("/audits/{auditId}/findings")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'AUDITOR', 'AUDITEE')")
    public ResponseEntity<Page<FindingResponse>> getFindingsByAudit(
            @PathVariable Long auditId,
            Pageable pageable,
            Authentication auth
    ) {
        return ResponseEntity.ok(findingService.getFindingsByAudit(auditId, pageable, auth));
    }

    @GetMapping("/findings/my")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'AUDITOR', 'AUDITEE')")
    public ResponseEntity<Page<FindingResponse>> getMyFindings(
            Pageable pageable,
            Authentication auth
    ) {
        return ResponseEntity.ok(findingService.getMyFindings(pageable, auth));
    }

    @GetMapping("/findings/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'AUDITOR', 'AUDITEE')")
    public ResponseEntity<FindingResponse> getFindingById(
            @PathVariable Long id,
            Authentication auth
    ) {
        return ResponseEntity.ok(findingService.getFindingById(id, auth));
    }
}