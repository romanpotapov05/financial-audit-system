package com.audit.system.finding.service;

import com.audit.system.audit.entity.Audit;
import com.audit.system.audit.entity.AuditStatus;
import com.audit.system.common.exception.BusinessRuleViolationException;
import com.audit.system.finding.dto.EvidenceDownload;
import com.audit.system.finding.dto.EvidenceIntegrityResponse;
import com.audit.system.finding.dto.EvidenceResponse;
import com.audit.system.finding.entity.AuditEvidence;
import com.audit.system.finding.entity.AuditFinding;
import com.audit.system.finding.entity.FindingStatus;
import com.audit.system.finding.mapper.AuditEvidenceMapper;
import com.audit.system.finding.repository.AuditEvidenceRepository;
import com.audit.system.finding.repository.AuditFindingRepository;
import com.audit.system.user.entity.RoleName;
import com.audit.system.user.entity.User;
import com.audit.system.user.repository.UserRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityNotFoundException;
import jakarta.persistence.LockModeType;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.Resource;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AuditEvidenceService {

    private static final int MAX_DESCRIPTION_LENGTH = 500;

    private final EntityManager entityManager;
    private final AuditEvidenceRepository evidenceRepository;
    private final AuditFindingRepository findingRepository;
    private final UserRepository userRepository;
    private final AuditEvidenceMapper evidenceMapper;
    private final FileStorageService fileStorageService;

    @Transactional
    public EvidenceResponse uploadEvidence(
            Long findingId,
            MultipartFile file,
            String description,
            Authentication auth
    ) {
        AuditFinding finding = findFindingById(findingId);
        Audit audit = finding.getAudit();

        User currentUser = currentUser(auth);
        Set<RoleName> roles = currentRoles(currentUser, auth);
        assertCanUpload(finding, currentUser, roles);
        assertAuditInProgress(audit);
        assertFindingOpenForEvidence(finding);

        String normalizedDescription = normalizeDescription(description);
        // Recheck both versions at commit in case the audit or finding was finalized concurrently.
        entityManager.lock(audit, LockModeType.OPTIMISTIC);
        entityManager.lock(finding, LockModeType.OPTIMISTIC);
        FileStorageService.StoredFile stored = fileStorageService.store(file);

        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                if (status == STATUS_ROLLED_BACK) {
                    fileStorageService.deleteQuietly(stored.storagePath());
                }
            }
        });

        AuditEvidence evidence = AuditEvidence.builder()
                .finding(finding)
                .fileName(stored.fileName())
                .storagePath(stored.storagePath())
                .contentType(stored.contentType())
                .fileSize(stored.fileSize())
                .sha256Checksum(stored.checksumSha256())
                .description(normalizedDescription)
                .uploadedBy(currentUser)
                .build();

        AuditEvidence saved = evidenceRepository.saveAndFlush(evidence);
        return evidenceMapper.toResponse(saved);
    }

    public List<EvidenceResponse> getEvidenceByFinding(Long findingId, Authentication auth) {
        AuditFinding finding = findFindingById(findingId);
        assertCanRead(finding.getAudit(), auth);

        return evidenceRepository.findByFindingIdOrderByCreatedAtDesc(findingId).stream()
                .map(evidenceMapper::toResponse)
                .toList();
    }

    public EvidenceDownload downloadEvidence(Long id, Authentication auth) {
        AuditEvidence evidence = findEvidenceById(id);
        assertCanRead(evidence.getFinding().getAudit(), auth);

        Resource resource = fileStorageService.loadVerified(
                evidence.getStoragePath(), evidence.getFileSize(), evidence.getSha256Checksum());
        return new EvidenceDownload(
                resource,
                evidence.getFileName(),
                evidence.getContentType(),
                evidence.getFileSize()
        );
    }

    public EvidenceIntegrityResponse verifyIntegrity(Long id, Authentication auth) {
        AuditEvidence evidence = findEvidenceById(id);
        assertCanRead(evidence.getFinding().getAudit(), auth);

        String expectedSha256 = evidence.getSha256Checksum();
        String actualSha256 = fileStorageService.calculateSha256(evidence.getStoragePath());

        boolean valid = actualSha256.equalsIgnoreCase(expectedSha256);

        return new EvidenceIntegrityResponse(
                evidence.getId(),
                evidence.getFileName(),
                expectedSha256,
                actualSha256,
                valid,
                Instant.now()
        );
    }

    private String normalizeDescription(String description) {
        if (description == null) {
            return null;
        }
        String trimmed = description.strip();
        if (trimmed.isEmpty()) {
            return null;
        }
        if (trimmed.length() > MAX_DESCRIPTION_LENGTH) {
            throw new BusinessRuleViolationException(
                    "Evidence description must not exceed " + MAX_DESCRIPTION_LENGTH + " characters"
            );
        }
        return trimmed;
    }

    private void assertCanUpload(AuditFinding finding, User user, Set<RoleName> roles) {
        Audit audit = finding.getAudit();
        if (roles.contains(RoleName.ADMIN) || roles.contains(RoleName.MANAGER)) {
            return;
        }
        if (roles.contains(RoleName.AUDITOR) && user.getId().equals(audit.getLeadAuditor().getId())) {
            return;
        }
        if (roles.contains(RoleName.AUDITEE) && sameDepartment(user, audit)
                && finding.getAssignedTo() != null && user.getId().equals(finding.getAssignedTo().getId())) {
            return;
        }
        throw new AccessDeniedException("Only ADMIN, MANAGER, lead auditor, or assigned auditee can upload evidence");
    }

    private void assertCanRead(Audit audit, Authentication auth) {
        User user = currentUser(auth);
        Set<RoleName> roles = currentRoles(user, auth);
        if (roles.contains(RoleName.ADMIN) || roles.contains(RoleName.MANAGER)
                || roles.contains(RoleName.AUDITOR)
                || (roles.contains(RoleName.AUDITEE) && sameDepartment(user, audit))) {
            return;
        }
        throw new AccessDeniedException("Access to this evidence is denied");
    }

    private boolean sameDepartment(User user, Audit audit) {
        return user.getDepartment() != null && audit.getDepartment().getId().equals(user.getDepartment().getId());
    }

    private User currentUser(Authentication auth) {
        return userRepository.findByEmail(auth.getName())
                .filter(User::isActive)
                .orElseThrow(() -> new AccessDeniedException("Active account required"));
    }

    // Revoked roles must stop working even before the JWT expires.
    private Set<RoleName> currentRoles(User user, Authentication auth) {
        return user.getRoles().stream()
                .map(role -> role.getName())
                .filter(role -> auth.getAuthorities().stream()
                        .anyMatch(a -> a.getAuthority().equals("ROLE_" + role.name())))
                .collect(Collectors.toSet());
    }

    private void assertAuditInProgress(Audit audit) {
        if (audit.getStatus() != AuditStatus.IN_PROGRESS) {
            throw new BusinessRuleViolationException(
                    "Evidence can only be uploaded when audit is IN_PROGRESS, current status: " + audit.getStatus()
            );
        }
    }

    private void assertFindingOpenForEvidence(AuditFinding finding) {
        if (finding.getStatus() == FindingStatus.CLOSED || finding.getStatus() == FindingStatus.ACCEPTED_RISK) {
            throw new BusinessRuleViolationException(
                    "Cannot upload evidence to finalized finding in status: " + finding.getStatus()
            );
        }
    }

    private AuditFinding findFindingById(Long id) {
        return findingRepository.findWithDetailsById(id)
                .orElseThrow(() -> new EntityNotFoundException("Finding not found with id: " + id));
    }

    private AuditEvidence findEvidenceById(Long id) {
        return evidenceRepository.findWithDetailsById(id)
                .orElseThrow(() -> new EntityNotFoundException("Evidence not found with id: " + id));
    }
}
