package com.audit.system.audit.controller;

import com.audit.system.audit.dto.*;
import com.audit.system.audit.entity.AuditStatus;
import com.audit.system.audit.service.AuditHistoryService;
import com.audit.system.audit.service.AuditService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/audits")
@RequiredArgsConstructor
public class AuditController {
    private final AuditService auditService;
    private final AuditHistoryService auditHistoryService;

    @PostMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER')")
    public ResponseEntity<AuditResponse> createAudit(@Valid @RequestBody CreateAuditRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(auditService.createAudit(request));
    }

    @GetMapping
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<Page<AuditSummaryResponse>> getAudits(
            @RequestParam(required = false) AuditStatus status,
            @RequestParam(required = false) Integer fiscalYear,
            @RequestParam(required = false) Long departmentId,
            @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable,
            Authentication auth
    ) {
        return ResponseEntity.ok(auditService.getAudits(status, fiscalYear, departmentId, pageable, auth));
    }

    @GetMapping("/{id}")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<AuditResponse> getAuditById(@PathVariable Long id, Authentication auth) {
        return ResponseEntity.ok(auditService.getAuditById(id, auth));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'AUDITOR')")
    public ResponseEntity<AuditResponse> updateAudit(
            @PathVariable Long id,
            @Valid @RequestBody UpdateAuditRequest request,
            Authentication auth
    ) {
        return ResponseEntity.ok(auditService.updateAudit(id, request, auth));
    }

    @PostMapping("/{id}/start")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'AUDITOR')")
    public ResponseEntity<AuditResponse> startAudit(@PathVariable Long id, Authentication auth) {
        return ResponseEntity.ok(auditService.startAudit(id, auth));
    }

    @PostMapping("/{id}/submit-review")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'AUDITOR')")
    public ResponseEntity<AuditResponse> submitForReview(@PathVariable Long id, Authentication auth) {
        return ResponseEntity.ok(auditService.submitForReview(id, auth));
    }

    @PostMapping("/{id}/return")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER')")
    public ResponseEntity<AuditResponse> returnToInProgress(
            @PathVariable Long id, @Valid @RequestBody ReviewActionRequest request, Authentication auth
    ) {
        return ResponseEntity.ok(auditService.returnToInProgress(id, request.version(), auth));
    }

    @PostMapping("/{id}/approve")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER')")
    public ResponseEntity<AuditResponse> approveAudit(
            @PathVariable Long id, @Valid @RequestBody ReviewActionRequest request, Authentication auth
    ) {
        return ResponseEntity.ok(auditService.approveAudit(id, request.version(), auth));
    }

    @PostMapping("/{id}/archive")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER')")
    public ResponseEntity<AuditResponse> archiveAudit(@PathVariable Long id, Authentication auth) {
        return ResponseEntity.ok(auditService.archiveAudit(id, auth));
    }

    @GetMapping("/{id}/history")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'AUDITOR')")
    public ResponseEntity<List<AuditRevisionResponse>> getAuditHistory(@PathVariable Long id) {
        return ResponseEntity.ok(auditHistoryService.getAuditHistory(id));
    }
}
