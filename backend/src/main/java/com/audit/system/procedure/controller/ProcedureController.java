package com.audit.system.procedure.controller;

import com.audit.system.procedure.dto.CreateProcedureRequest;
import com.audit.system.procedure.dto.ProcedureResponse;
import com.audit.system.procedure.dto.UpdateProcedureRequest;
import com.audit.system.procedure.dto.VerifyProcedureRequest;
import com.audit.system.procedure.service.ProcedureService;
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
public class ProcedureController {
    private final ProcedureService procedureService;

    @PostMapping("/audits/{auditId}/procedures")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'AUDITOR')")
    public ResponseEntity<ProcedureResponse> createProcedure(@PathVariable Long auditId, @Valid @RequestBody CreateProcedureRequest request, Authentication auth) {
        return ResponseEntity.status(HttpStatus.CREATED).body(procedureService.createProcedure(auditId, request, auth));
    }

    @PutMapping("/procedures/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'AUDITOR')")
    public ResponseEntity<ProcedureResponse> updateProcedure(@PathVariable Long id, @Valid @RequestBody UpdateProcedureRequest request, Authentication auth) {
        return ResponseEntity.ok(procedureService.updateProcedure(id, request, auth));
    }

    @DeleteMapping("/procedures/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'AUDITOR')")
    public ResponseEntity<Void> deleteProcedure(@PathVariable Long id, Authentication auth) {
        procedureService.deleteProcedure(id, auth);
        return ResponseEntity.noContent().build();
    }

    @PatchMapping("/procedures/{id}/verify")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'AUDITOR')")
    public ResponseEntity<ProcedureResponse> verifyProcedure(@PathVariable Long id, @Valid @RequestBody(required = false) VerifyProcedureRequest request, Authentication auth) {
        return ResponseEntity.ok(procedureService.verifyProcedure(id, request, auth));
    }

    @PatchMapping("/procedures/{id}/unverify")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'AUDITOR')")
    public ResponseEntity<ProcedureResponse> unverifyProcedure(@PathVariable Long id, Authentication auth) {
        return ResponseEntity.ok(procedureService.unverifyProcedure(id, auth));
    }

    @GetMapping("/audits/{auditId}/procedures")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'AUDITOR', 'AUDITEE')")
    public ResponseEntity<Page<ProcedureResponse>> getProceduresByAudit(@PathVariable Long auditId, Pageable pageable, Authentication auth) {
        return ResponseEntity.ok(procedureService.getProceduresByAudit(auditId, pageable, auth));
    }

    @GetMapping("/procedures/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'AUDITOR', 'AUDITEE')")
    public ResponseEntity<ProcedureResponse> getProcedureById(@PathVariable Long id, Authentication auth) {
        return ResponseEntity.ok(procedureService.getProcedureById(id, auth));
    }

}
