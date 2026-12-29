package com.audit.system.report.service;

import com.audit.system.audit.entity.Audit;
import com.audit.system.audit.entity.AuditStatus;
import com.audit.system.audit.repository.AuditRepository;
import com.audit.system.auth.service.JwtService;
import com.audit.system.common.exception.BusinessRuleViolationException;
import com.audit.system.report.dto.ReportDownload;
import com.audit.system.report.dto.ReportIntegrityResponse;
import com.audit.system.report.dto.ReportResponse;
import com.audit.system.report.entity.AuditReport;
import com.audit.system.report.mapper.AuditReportMapper;
import com.audit.system.report.repository.AuditReportRepository;
import com.audit.system.user.entity.Role;
import com.audit.system.user.entity.RoleName;
import com.audit.system.user.entity.User;
import com.audit.system.user.repository.UserRepository;
import jakarta.persistence.EntityNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Instant;
import java.util.Set;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AuditReportService {
    private static final Set<RoleName> REPORT_ROLES = Set.of(RoleName.ADMIN, RoleName.MANAGER, RoleName.AUDITOR);

    private final AuditRepository auditRepository;
    private final AuditReportRepository reportRepository;
    private final UserRepository userRepository;
    private final AuditReportMapper reportMapper;
    private final ReportDataService dataService;
    private final ReportPdfRenderer renderer;
    private final ReportStorageService storage;

    public ReportResponse getReport(Long auditId, Authentication auth) {
        currentUser(auth);
        return reportMapper.toResponse(findReport(auditId));
    }

    @Transactional
    public ReportResponse generateReport(Long auditId, Authentication auth) {
        User user = currentUser(auth);
        // The audit row serializes concurrent exports even before a report exists.
        Audit audit = auditRepository.findForUpdateById(auditId)
                .orElseThrow(() -> new EntityNotFoundException("Audit not found with id: " + auditId));
        assertFinalized(audit);
        if (reportRepository.existsByAuditId(auditId)) {
            throw new BusinessRuleViolationException("Report already exists for audit: " + auditId);
        }
        return reportMapper.toResponse(generate(audit, user));
    }

    public ReportDownload downloadReport(Long auditId, Authentication auth) {
        currentUser(auth);
        AuditReport report = findReport(auditId);
        byte[] pdf = storage.read(report.getStoragePath());
        if (!checkIntegrity(report, pdf).valid()) {
            throw new BusinessRuleViolationException("Report integrity check failed");
        }
        return new ReportDownload(new ByteArrayResource(pdf), report.getFileName(), report.getFileSize());
    }

    public ReportIntegrityResponse verifyIntegrity(Long auditId, Authentication auth) {
        currentUser(auth);
        AuditReport report = findReport(auditId);
        try {
            return checkIntegrity(report, storage.read(report.getStoragePath()));
        } catch (EntityNotFoundException ex) {
            return new ReportIntegrityResponse(report.getId(), report.getFileName(), report.getSha256Checksum(),
                    null, false, Instant.now());
        }
    }

    private AuditReport generate(Audit audit, User user) {
        Instant generatedAt = Instant.now();
        byte[] pdf = renderer.render(dataService.collect(audit), user.getEmail(), generatedAt);
        var stored = storage.store(pdf);
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                if (status == STATUS_ROLLED_BACK) {
                    storage.deleteQuietly(stored.storagePath());
                }
            }
        });

        return reportRepository.saveAndFlush(AuditReport.builder()
                .audit(audit)
                .fileName("report-" + audit.getReferenceCode() + ".pdf")
                .storagePath(stored.storagePath())
                .fileSize(stored.fileSize())
                .sha256Checksum(stored.checksum())
                .templateVersion(ReportPdfRenderer.TEMPLATE_VERSION)
                .generatedBy(user)
                .generatedAt(generatedAt)
                .build());
    }

    private AuditReport findReport(Long auditId) {
        AuditReport report = reportRepository.findByAuditId(auditId)
                .orElseThrow(() -> new EntityNotFoundException("Report not found for audit: " + auditId));
        assertFinalized(report.getAudit());
        return report;
    }

    private ReportIntegrityResponse checkIntegrity(AuditReport report, byte[] pdf) {
        String actual = storage.sha256(pdf);
        boolean valid = pdf.length > 0 && pdf.length == report.getFileSize()
                && actual.equalsIgnoreCase(report.getSha256Checksum());
        return new ReportIntegrityResponse(report.getId(), report.getFileName(), report.getSha256Checksum(),
                actual, valid, Instant.now());
    }

    private void assertFinalized(Audit audit) {
        if (audit.getStatus() != AuditStatus.COMPLETED && audit.getStatus() != AuditStatus.ARCHIVED) {
            throw new BusinessRuleViolationException("Reports require a COMPLETED or ARCHIVED audit");
        }
    }

    private User currentUser(Authentication auth) {
        var authorities = JwtService.roleNames(auth.getAuthorities());
        return userRepository.findByEmail(auth.getName())
                .filter(User::isActive)
                .filter(user -> user.getRoles().stream().map(Role::getName)
                        .anyMatch(role -> REPORT_ROLES.contains(role) && authorities.contains(role.name())))
                .orElseThrow(() -> new AccessDeniedException("Report access denied"));
    }
}
