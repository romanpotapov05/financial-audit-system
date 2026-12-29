package com.audit.system.finding.service;

import com.audit.system.audit.entity.Audit;
import com.audit.system.audit.entity.AuditStatus;
import com.audit.system.audit.repository.AuditRepository;
import com.audit.system.common.exception.BusinessRuleViolationException;
import com.audit.system.finding.dto.CreateFindingRequest;
import com.audit.system.finding.dto.FindingResponse;
import com.audit.system.finding.dto.UpdateFindingRequest;
import com.audit.system.finding.dto.UpdateFindingStatusRequest;
import com.audit.system.finding.entity.AuditFinding;
import com.audit.system.finding.entity.FindingStatus;
import com.audit.system.finding.mapper.AuditFindingMapper;
import com.audit.system.finding.repository.AuditFindingRepository;
import com.audit.system.procedure.entity.FinancialProcedure;
import com.audit.system.procedure.repository.FinancialProcedureRepository;
import com.audit.system.user.entity.RoleName;
import com.audit.system.user.entity.User;
import com.audit.system.user.repository.UserRepository;
import jakarta.persistence.EntityNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Comparator;
import java.util.Locale;
import java.util.Objects;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AuditFindingService {

    private final AuditFindingRepository findingRepository;
    private final AuditFindingMapper findingMapper;

    private final AuditRepository auditRepository;
    private final FinancialProcedureRepository procedureRepository;
    private final UserRepository userRepository;

    @Transactional
    public FindingResponse createFinding(Long auditId, CreateFindingRequest request, Authentication auth) {
        Audit audit = auditRepository.findForUpdateById(auditId)
                .orElseThrow(() -> new EntityNotFoundException("Audit not found with id: " + auditId));
        assertCanModify(audit, auth);
        assertAuditInProgress(audit);

        String code = request.referenceCode().strip().toUpperCase(Locale.ROOT);

        if (findingRepository.existsByAuditIdAndReferenceCodeIgnoreCase(auditId, code)) {
            throw new BusinessRuleViolationException("Finding code is already registered in this audit: " + code);
        }

        FinancialProcedure procedure = null;
        if (request.procedureId() != null) {
            procedure = findProcedureById(request.procedureId());
            assertProcedureBelongsToAudit(procedure, audit);
        }

        User assignedTo = null;
        if (request.assignedToId() != null) {
            assignedTo = findUserById(request.assignedToId());
            validateAssignee(assignedTo, audit);
        }

        AuditFinding finding = AuditFinding.builder()
                .audit(audit)
                .procedure(procedure)
                .referenceCode(code)
                .title(request.title())
                .description(request.description())
                .severity(request.severity())
                .financialImpact(request.financialImpact())
                .remediationPlan(request.remediationPlan())
                .dueDate(request.dueDate())
                .assignedTo(assignedTo)
                .build();

        AuditFinding saved = findingRepository.saveAndFlush(finding);
        return findingMapper.toResponse(saved);
    }

    @Transactional
    public FindingResponse updateFinding(Long id, UpdateFindingRequest request, Authentication auth) {
        AuditFinding finding = findFindingForUpdate(id);

        Audit audit = finding.getAudit();
        assertCanModify(audit, auth);
        assertAuditInProgress(audit);

        if (!request.version().equals(finding.getVersion())) {
            throw new ObjectOptimisticLockingFailureException(AuditFinding.class, id);
        }

        String code = request.referenceCode().strip().toUpperCase(Locale.ROOT);
        assertFindingEditable(finding, request, code);
        if (findingRepository.existsByAuditIdAndReferenceCodeIgnoreCaseAndIdNot(audit.getId(), code, id)) {
            throw new BusinessRuleViolationException("Finding code is already registered in this audit: " + code);
        }

        FinancialProcedure procedure = null;
        if (request.procedureId() != null) {
            procedure = findProcedureById(request.procedureId());
            assertProcedureBelongsToAudit(procedure, audit);
        }

        User assignedTo = null;
        if (request.assignedToId() != null) {
            assignedTo = findUserById(request.assignedToId());
            validateAssignee(assignedTo, audit);
        } else if (finding.getStatus() == FindingStatus.IN_REMEDIATION) {
            throw new BusinessRuleViolationException("Cannot unassign user while finding is IN_REMEDIATION");
        }

        finding.setProcedure(procedure);
        finding.setReferenceCode(code);
        finding.setTitle(request.title());
        finding.setDescription(request.description());
        finding.setSeverity(request.severity());
        finding.setFinancialImpact(request.financialImpact());
        finding.setRemediationPlan(request.remediationPlan());
        finding.setDueDate(request.dueDate());
        finding.setAssignedTo(assignedTo);

        AuditFinding saved = findingRepository.saveAndFlush(finding);
        return findingMapper.toResponse(saved);
    }

    @Transactional
    public FindingResponse updateFindingStatus(Long id, UpdateFindingStatusRequest request, Authentication auth) {
        AuditFinding finding = findFindingForUpdate(id);
        Audit audit = finding.getAudit();
        User currentUser = findUserByEmail(auth.getName());
        if (isAuditeeOnly(auth)) {
            assertSameDepartment(currentUser, audit);
        }
        assertAuditInProgress(audit);

        if (!request.version().equals(finding.getVersion())) {
            throw new ObjectOptimisticLockingFailureException(AuditFinding.class, id);
        }

        FindingStatus currentStatus = finding.getStatus();
        FindingStatus targetStatus = request.status();

        if (currentStatus == targetStatus) {
            throw new BusinessRuleViolationException("Finding is already in status: " + targetStatus);
        }

        validateStatusTransition(finding, audit, currentStatus, targetStatus, currentUser, auth);

        if (targetStatus == FindingStatus.ACCEPTED_RISK) {
            if (request.riskAcceptanceReason() == null || request.riskAcceptanceReason().isBlank()) {
                throw new BusinessRuleViolationException("Risk acceptance requires a reason");
            }
            finding.setRiskAcceptanceReason(request.riskAcceptanceReason().strip());
        }
        finding.setStatus(targetStatus);
        if (request.remediationPlan() != null) {
            finding.setRemediationPlan(request.remediationPlan());
        }

        if (targetStatus == FindingStatus.CLOSED || targetStatus == FindingStatus.ACCEPTED_RISK) {
            finding.setClosedBy(currentUser);
            finding.setClosedAt(Instant.now());
        }

        AuditFinding saved = findingRepository.saveAndFlush(finding);
        return findingMapper.toResponse(saved);
    }

    public Page<FindingResponse> getFindingsByAudit(Long auditId, Pageable pageable, Authentication auth) {
        Audit audit = findAuditById(auditId);
        assertCanRead(audit, auth);

        return findingRepository.findByAuditId(auditId, pageable)
                .map(findingMapper::toResponse);
    }

    public FindingResponse getFindingById(Long id, Authentication auth) {
        AuditFinding finding = findFindingById(id);
        assertCanRead(finding.getAudit(), auth);

        return findingMapper.toResponse(finding);
    }

    public Page<FindingResponse> getMyFindings(Pageable pageable, Authentication auth) {
        User currentUser = findUserByEmail(auth.getName());

        if (!currentUser.isActive() || !hasAuditeeRole(currentUser) || currentUser.getDepartment() == null) {
            return Page.empty(pageable);
        }
        return findingRepository.findByAssignedToIdAndAuditDepartmentId(
                        currentUser.getId(), currentUser.getDepartment().getId(), pageable)
                .map(findingMapper::toResponse);
    }

    private void validateStatusTransition(
            AuditFinding finding,
            Audit audit,
            FindingStatus currentStatus,
            FindingStatus targetStatus,
            User currentUser,
            Authentication auth
    ) {
        switch (currentStatus) {
            case OPEN -> {
                if (targetStatus == FindingStatus.IN_REMEDIATION) {
                    assertIsAssignedUser(finding, currentUser);
                } else if (targetStatus == FindingStatus.ACCEPTED_RISK) {
                    assertCanAcceptRisk(finding, currentUser, auth);
                } else {
                    throw invalidTransition(currentStatus, targetStatus);
                }
            }
            case IN_REMEDIATION -> {
                if (targetStatus == FindingStatus.RESOLVED) {
                    assertIsAssignedUser(finding, currentUser);
                } else if (targetStatus == FindingStatus.ACCEPTED_RISK) {
                    assertCanAcceptRisk(finding, currentUser, auth);
                } else {
                    throw invalidTransition(currentStatus, targetStatus);
                }
            }
            case RESOLVED -> {
                if (targetStatus == FindingStatus.CLOSED) {
                    assertCanModify(audit, auth);
                    assertNotSelfClosing(finding, currentUser);
                } else if (targetStatus == FindingStatus.IN_REMEDIATION) {
                    assertCanModify(audit, auth);
                    validateAssignee(finding.getAssignedTo(), audit);
                } else {
                    throw invalidTransition(currentStatus, targetStatus);
                }
            }
            case CLOSED, ACCEPTED_RISK -> throw invalidTransition(currentStatus, targetStatus);
        }
    }

    private void assertIsAssignedUser(AuditFinding finding, User currentUser) {
        assertSameDepartment(currentUser, finding.getAudit());
        if (finding.getAssignedTo() == null) {
            throw new BusinessRuleViolationException("Finding must have an assigned user before remediation");
        }
        if (!finding.getAssignedTo().getId().equals(currentUser.getId())) {
            throw new AccessDeniedException("Only the assigned user can perform this status transition");
        }
        validateAssignee(currentUser, finding.getAudit());
    }

    private void assertCanAcceptRisk(AuditFinding finding, User currentUser, Authentication auth) {
        if (!hasRole(auth, "ADMIN") && !hasRole(auth, "MANAGER")) {
            throw new AccessDeniedException("Only ADMIN or MANAGER can accept risk on a finding");
        }
        assertNotSelfClosing(finding, currentUser);
    }

    private void assertNotSelfClosing(AuditFinding finding, User currentUser) {
        if (finding.getAssignedTo() != null
                && finding.getAssignedTo().getId().equals(currentUser.getId())) {
            throw new AccessDeniedException("Assigned user cannot close or accept risk on their own finding");
        }
    }

    private BusinessRuleViolationException invalidTransition(FindingStatus from, FindingStatus to) {
        return new BusinessRuleViolationException("Invalid finding status transition from " + from + " to " + to);
    }

    private void assertCanModify(Audit audit, Authentication auth) {
        if (hasRole(auth, "ADMIN") || hasRole(auth, "MANAGER")) {
            return;
        }

        if (hasRole(auth, "AUDITOR")
                && audit.getLeadAuditor() != null
                && audit.getLeadAuditor().getEmail().equalsIgnoreCase(auth.getName())) {
            return;
        }

        throw new AccessDeniedException("Only ADMIN, MANAGER, or assigned lead auditor can modify audit findings");
    }

    private void assertCanRead(Audit audit, Authentication auth) {
        if (!isAuditeeOnly(auth)) {
            return;
        }

        assertSameDepartment(findUserByEmail(auth.getName()), audit);
    }

    private void assertSameDepartment(User user, Audit audit) {
        if (user.getDepartment() == null
                || !audit.getDepartment().getId().equals(user.getDepartment().getId())) {
            throw new AccessDeniedException("Auditee can only access findings of their own department");
        }
    }

    private void assertAuditInProgress(Audit audit) {
        if (audit.getStatus() != AuditStatus.IN_PROGRESS) {
            throw new BusinessRuleViolationException("Operation allowed only when audit is IN_PROGRESS, current status: " + audit.getStatus());
        }
    }

    private void assertFindingEditable(AuditFinding finding, UpdateFindingRequest request, String code) {
        if (finding.getStatus() == FindingStatus.OPEN || finding.getStatus() == FindingStatus.IN_REMEDIATION) {
            return;
        }
        if (finding.getStatus() != FindingStatus.RESOLVED) {
            throw new BusinessRuleViolationException("Finding cannot be edited in status: " + finding.getStatus());
        }

        Long procedureId = finding.getProcedure() == null ? null : finding.getProcedure().getId();
        Long assigneeId = finding.getAssignedTo() == null ? null : finding.getAssignedTo().getId();
        if (request.assignedToId() == null || request.assignedToId().equals(assigneeId)
                || !Objects.equals(request.procedureId(), procedureId)
                || !code.equals(finding.getReferenceCode())
                || !Objects.equals(request.title(), finding.getTitle())
                || !Objects.equals(request.description(), finding.getDescription())
                || request.severity() != finding.getSeverity()
                || Objects.compare(request.financialImpact(), finding.getFinancialImpact(),
                        Comparator.nullsFirst(BigDecimal::compareTo)) != 0
                || !Objects.equals(request.remediationPlan(), finding.getRemediationPlan())
                || !Objects.equals(request.dueDate(), finding.getDueDate())) {
            throw new BusinessRuleViolationException("Only reassignment is allowed for a RESOLVED finding");
        }
    }

    private void assertProcedureBelongsToAudit(FinancialProcedure procedure, Audit audit) {
        if (!procedure.getAudit().getId().equals(audit.getId())) {
            throw new BusinessRuleViolationException(
                    "Procedure " + procedure.getId() + " does not belong to audit " + audit.getId()
            );
        }
    }

    private void validateAssignee(User user, Audit audit) {
        if (user == null) {
            throw new BusinessRuleViolationException("Finding must have an assigned user before remediation");
        }
        if (!user.isActive()) {
            throw new BusinessRuleViolationException("Assigned user must be active: " + user.getId());
        }

        if (!hasAuditeeRole(user)) {
            throw new BusinessRuleViolationException("Assigned user must have AUDITEE role: " + user.getId());
        }

        if (user.getDepartment() == null
                || !user.getDepartment().getId().equals(audit.getDepartment().getId())) {
            throw new BusinessRuleViolationException("Assigned user must belong to the audited department");
        }

        if (audit.getLeadAuditor() != null
                && audit.getLeadAuditor().getId().equals(user.getId())) {
            throw new BusinessRuleViolationException("Lead auditor cannot be assigned to a finding");
        }
    }

    private boolean hasAuditeeRole(User user) {
        return user.getRoles().stream().anyMatch(role -> role.getName() == RoleName.AUDITEE);
    }

    private AuditFinding findFindingForUpdate(Long id) {
        auditRepository.lockByFindingId(id)
                .orElseThrow(() -> new EntityNotFoundException("Finding not found with id: " + id));
        return findFindingById(id);
    }

    private AuditFinding findFindingById(Long id) {
        return findingRepository.findWithDetailsById(id)
                .orElseThrow(() -> new EntityNotFoundException("Finding not found with id: " + id));
    }

    private Audit findAuditById(Long id) {
        return auditRepository.findById(id)
                .orElseThrow(() -> new EntityNotFoundException("Audit not found with id: " + id));
    }

    private User findUserById(Long id) {
        return userRepository.findById(id)
                .orElseThrow(() -> new EntityNotFoundException("User not found with id: " + id));
    }

    private User findUserByEmail(String email) {
        return userRepository.findByEmail(email)
                .orElseThrow(() -> new EntityNotFoundException("User not found with email: " + email));
    }

    private FinancialProcedure findProcedureById(Long id) {
        return procedureRepository.findWithDetailsById(id)
                .orElseThrow(() -> new EntityNotFoundException("Procedure not found with id: " + id));
    }

    private boolean isAuditeeOnly(Authentication auth) {
        return !hasRole(auth, "ADMIN")
                && !hasRole(auth, "MANAGER")
                && !hasRole(auth, "AUDITOR");
    }

    private boolean hasRole(Authentication auth, String roleName) {
        String authority = "ROLE_" + roleName;
        return auth.getAuthorities().stream()
                .anyMatch(a -> authority.equals(a.getAuthority()));
    }
}
