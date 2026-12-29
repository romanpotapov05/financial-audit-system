package com.audit.system.audit.service;

import com.audit.system.audit.dto.AuditResponse;
import com.audit.system.audit.dto.AuditSummaryResponse;
import com.audit.system.audit.dto.CreateAuditRequest;
import com.audit.system.audit.dto.UpdateAuditRequest;
import com.audit.system.audit.entity.Audit;
import com.audit.system.audit.entity.AuditStatus;
import com.audit.system.audit.mapper.AuditMapper;
import com.audit.system.audit.repository.AuditRepository;
import com.audit.system.audit.repository.AuditSpecifications;
import com.audit.system.common.exception.BusinessRuleViolationException;
import com.audit.system.finding.repository.AuditFindingRepository;
import com.audit.system.procedure.repository.FinancialProcedureRepository;
import com.audit.system.user.entity.Department;
import com.audit.system.user.entity.RoleName;
import com.audit.system.user.entity.User;
import com.audit.system.user.repository.DepartmentRepository;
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

import java.time.LocalDate;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AuditService {
    private final FinancialProcedureRepository procedureRepository;
    private final AuditFindingRepository findingRepository;
    private final AuditRepository auditRepository;
    private final DepartmentRepository departmentRepository;
    private final UserRepository userRepository;
    private final AuditMapper auditMapper;
    private final AuditHistoryService historyService;

    @Transactional
    public AuditResponse createAudit(CreateAuditRequest request) {
        validateDates(request.plannedStartDate(), request.plannedEndDate());

        Department department = findDepartmentOrThrow(request.departmentId());
        User leadAuditor = findLeadAuditorOrThrow(request.leadAuditorId());

        validateLeadAuditor(leadAuditor, department);

        Audit audit = Audit.builder()
                .referenceCode(generateReferenceCode(request.fiscalYear()))
                .title(request.title())
                .description(request.description())
                .department(department)
                .leadAuditor(leadAuditor)
                .fiscalYear(request.fiscalYear())
                .plannedStartDate(request.plannedStartDate())
                .plannedEndDate(request.plannedEndDate())
                .build();
        Audit saved = auditRepository.saveAndFlush(audit);

        return auditMapper.toResponse(saved);
    }

    public Page<AuditSummaryResponse> getAudits(
            AuditStatus status,
            Integer fiscalYear,
            Long departmentId,
            Pageable pageable,
            Authentication auth
    ) {
        Long effectiveDepartmentId = departmentId;

        if (isAuditeeOnly(auth)) {
            User currentUser = findCurrentUserOrThrow(auth);

            if (currentUser.getDepartment() == null) {
                return Page.empty(pageable);
            }
            if (departmentId != null && !currentUser.getDepartment().getId().equals(departmentId)) {
                throw new AccessDeniedException("Auditee cannot access audits of another department");
            }
            effectiveDepartmentId = currentUser.getDepartment().getId();
        }

        return auditRepository.findAll(
                AuditSpecifications.withFilters(status, fiscalYear, effectiveDepartmentId),
                pageable
        ).map(auditMapper::toSummaryResponse);
    }

    public AuditResponse getAuditById(Long id, Authentication auth) {
        Audit audit = findAuditOrThrow(id);
        if (isAuditeeOnly(auth)) {
            User currentUser = findCurrentUserOrThrow(auth);
            if (currentUser.getDepartment() == null
                    || !currentUser.getDepartment().getId().equals(audit.getDepartment().getId())) {
                throw new AccessDeniedException("Auditee cannot access audits of another department");
            }
        }
        return auditMapper.toResponse(audit);
    }

    @Transactional
    public AuditResponse updateAudit(Long id, UpdateAuditRequest request, Authentication auth) {
        Audit audit = findAuditForUpdate(id);

        if (!hasRole(auth, "ADMIN") && !hasRole(auth, "MANAGER") && !isLeadAuditor(audit, auth)) {
            throw new AccessDeniedException("Only ADMIN, MANAGER, or the assigned lead auditor can edit this audit");
        }
        if (audit.getStatus() == AuditStatus.COMPLETED || audit.getStatus() == AuditStatus.ARCHIVED || audit.getStatus() == AuditStatus.REVIEW) {
            throw new BusinessRuleViolationException("Audit cannot be modified in status: " + audit.getStatus());
        }
        checkVersion(audit, request.version());
        if (isLeadAuditor(audit, auth)) {
            assertIndependentLead(audit.getLeadAuditor(), audit.getDepartment());
        }

        if (!audit.getFiscalYear().equals(request.fiscalYear())) {
            throw new BusinessRuleViolationException("Fiscal year cannot be changed");
        }
        if (audit.getStatus() != AuditStatus.PLANNED && !audit.getDepartment().getId().equals(request.departmentId())) {
            throw new BusinessRuleViolationException("Department can only be changed while PLANNED");
        }
        validateDates(request.plannedStartDate(), request.plannedEndDate());

        Department department = findDepartmentOrThrow(request.departmentId());
        User leadAuditor = findLeadAuditorOrThrow(request.leadAuditorId());

        validateLeadAuditor(leadAuditor, department);

        if (!leadAuditor.getId().equals(audit.getLeadAuditor().getId())
                && leadAuditor.getRoles().stream().noneMatch(role -> role.getName() == RoleName.AUDITOR)) {
            throw new BusinessRuleViolationException("New lead auditor must have AUDITOR role");
        }

        audit.setTitle(request.title());
        audit.setDescription(request.description());
        audit.setDepartment(department);
        audit.setLeadAuditor(leadAuditor);
        audit.setPlannedStartDate(request.plannedStartDate());
        audit.setPlannedEndDate(request.plannedEndDate());

        Audit saved = auditRepository.saveAndFlush(audit);

        return auditMapper.toResponse(saved);
    }

    @Transactional
    public AuditResponse startAudit(Long id, Authentication auth) {
        Audit audit = findAuditForUpdate(id);

        if (!hasRole(auth, "ADMIN") && !hasRole(auth, "MANAGER") && !isLeadAuditor(audit, auth)) {
            throw new AccessDeniedException("Only ADMIN, MANAGER, or the assigned lead auditor can start this audit");
        }

        if (audit.getStatus() != AuditStatus.PLANNED) {
            throw new BusinessRuleViolationException(
                    "Only PLANNED audits can be started. Current status: " + audit.getStatus()
            );
        }

        assertIndependentLead(audit.getLeadAuditor(), audit.getDepartment());
        audit.setStatus(AuditStatus.IN_PROGRESS);
        audit.setActualStartDate(LocalDate.now());

        Audit saved = auditRepository.saveAndFlush(audit);
        return auditMapper.toResponse(saved);
    }

    @Transactional
    public AuditResponse submitForReview(Long id, Authentication auth) {
        Audit audit = findAuditForUpdate(id);

        if (!hasRole(auth, "ADMIN") && !isLeadAuditor(audit, auth)) {
            throw new AccessDeniedException("Only ADMIN or the assigned lead auditor can submit this audit for review");
        }
        if (audit.getStatus() != AuditStatus.IN_PROGRESS) {
            throw new BusinessRuleViolationException(
                    "Only IN_PROGRESS audits can be reviewed. Current status: " + audit.getStatus()
            );
        }

        assertIndependentLead(audit.getLeadAuditor(), audit.getDepartment());
        validateAuditReadiness(id);
        audit.setStatus(AuditStatus.REVIEW);

        Audit saved = auditRepository.saveAndFlush(audit);
        return auditMapper.toResponse(saved);
    }

    @Transactional
    public AuditResponse returnToInProgress(Long id, Long version, Authentication auth) {
        Audit audit = findAuditForUpdate(id);
        checkVersion(audit, version);

        if (!hasRole(auth, "ADMIN") && !hasRole(auth, "MANAGER")) {
            throw new AccessDeniedException("Only ADMIN or MANAGER can return this audit");
        }
        if (isLeadAuditor(audit, auth)) {
            throw new BusinessRuleViolationException("Lead auditor cannot return their own audit (SoD violation)");
        }
        if (audit.getStatus() != AuditStatus.REVIEW) {
            throw new BusinessRuleViolationException(
                    "Only REVIEW audits can be returned to IN_PROGRESS. Current status: " + audit.getStatus()
            );
        }

        audit.setStatus(AuditStatus.IN_PROGRESS);

        Audit saved = auditRepository.saveAndFlush(audit);
        return auditMapper.toResponse(saved);
    }

    @Transactional
    public AuditResponse approveAudit(Long id, Long version, Authentication auth) {
        Audit audit = findAuditForUpdate(id);
        checkVersion(audit, version);

        if (!hasRole(auth, "ADMIN") && !hasRole(auth, "MANAGER")) {
            throw new AccessDeniedException("Only ADMIN or MANAGER can approve this audit");
        }
        if (isLeadAuditor(audit, auth)) {
            throw new BusinessRuleViolationException("Lead auditor cannot approve their own audit (SoD violation)");
        }
        if (audit.getStatus() != AuditStatus.REVIEW) {
            throw new BusinessRuleViolationException(
                    "Only REVIEW audits can be approved. Current status: " + audit.getStatus()
            );
        }

        User approver = findCurrentUserOrThrow(auth);
        if (!approver.isActive()) {
            throw new AccessDeniedException("User account is deactivated");
        }
        if (approver.getDepartment() != null
                && approver.getDepartment().getId().equals(audit.getDepartment().getId())) {
            throw new BusinessRuleViolationException(
                    "Approver cannot approve an audit of their own department (SoD violation)"
            );
        }

        if (historyService.wasLeadAuditor(id, approver.getId())) {
            throw new BusinessRuleViolationException("Former lead auditor cannot approve this audit (SoD violation)");
        }
        if (procedureRepository.hasVerifiedProcedure(id, approver.getId())) {
            throw new BusinessRuleViolationException("Procedure verifier cannot approve this audit (SoD violation)");
        }
        assertIndependentLead(audit.getLeadAuditor(), audit.getDepartment());
        validateAuditReadiness(id);
        audit.setApprover(approver);
        audit.setStatus(AuditStatus.COMPLETED);
        audit.setActualEndDate(LocalDate.now());

        Audit saved = auditRepository.saveAndFlush(audit);
        return auditMapper.toResponse(saved);
    }

    @Transactional
    public AuditResponse archiveAudit(Long id, Authentication auth) {
        Audit audit = findAuditForUpdate(id);

        if (!hasRole(auth, "ADMIN") && !hasRole(auth, "MANAGER")) {
            throw new AccessDeniedException("Only ADMIN, MANAGER can archive this audit");
        }
        if (audit.getStatus() != AuditStatus.COMPLETED) {
            throw new BusinessRuleViolationException(
                    "Only COMPLETED audits can be archived. Current status: " + audit.getStatus()
            );
        }

        audit.setStatus(AuditStatus.ARCHIVED);
        Audit saved = auditRepository.saveAndFlush(audit);

        return auditMapper.toResponse(saved);
    }

    private void checkVersion(Audit audit, Long version) {
        if (!audit.getVersion().equals(version)) {
            throw new ObjectOptimisticLockingFailureException(Audit.class, audit.getId());
        }
    }

    private void validateAuditReadiness(Long id) {
        long total = procedureRepository.countByAuditId(id);
        if (total == 0) {
            throw new BusinessRuleViolationException("Audit requires at least one procedure");
        }
        if (procedureRepository.countByAuditIdAndVerifiedTrue(id) != total) {
            throw new BusinessRuleViolationException("All procedures must be verified");
        }
        if (findingRepository.hasUnfinishedFindings(id)) {
            throw new BusinessRuleViolationException("All findings must be closed or have risk accepted with a reason");
        }
    }

    private void validateDates(LocalDate plannedStartDate, LocalDate plannedEndDate) {
        if (plannedEndDate.isBefore(plannedStartDate)) {
            throw new BusinessRuleViolationException("Planned end date cannot be before planned start date");
        }
    }

    private String generateReferenceCode(Integer fiscalYear) {
        return String.format(java.util.Locale.ROOT, "AUD-%d-%04d", fiscalYear, auditRepository.nextReferenceNumber(fiscalYear));
    }

    private void validateLeadAuditor(User leadAuditor, Department department) {
        if (!leadAuditor.isActive()) {
            throw new BusinessRuleViolationException("Lead auditor account is inactive");
        }
        boolean hasAuditRole = leadAuditor.getRoles().stream()
                .map(role -> role.getName().toString())
                .anyMatch(name -> name.equals("AUDITOR") || name.equals("MANAGER"));
        if (!hasAuditRole) {
            throw new BusinessRuleViolationException(
                    "Assigned lead auditor must have AUDITOR or MANAGER role"
            );
        }
        assertIndependentLead(leadAuditor, department);
    }

    private void assertIndependentLead(User leadAuditor, Department department) {
        if (leadAuditor.getDepartment() != null
                && leadAuditor.getDepartment().getId().equals(department.getId())) {
            throw new BusinessRuleViolationException(
                    "Lead auditor cannot audit their own department (SoD violation)"
            );
        }
    }

    private boolean isAuditeeOnly(Authentication auth) {
        return !hasRole(auth, "ADMIN")
                && !hasRole(auth, "MANAGER")
                && !hasRole(auth, "AUDITOR");
    }

    private User findCurrentUserOrThrow(Authentication auth) {
        return userRepository.findByEmail(auth.getName())
                .orElseThrow(() -> new EntityNotFoundException("User not found: " + auth.getName()));
    }

    private Audit findAuditForUpdate(Long id) {
        return auditRepository.findForUpdateById(id)
                .orElseThrow(() -> new EntityNotFoundException("Audit not found with id: " + id));
    }

    private Audit findAuditOrThrow(Long id) {
        return auditRepository.findWithDetailsById(id)
                .orElseThrow(() -> new EntityNotFoundException("Audit not found with id: " + id));
    }

    private User findLeadAuditorOrThrow(Long id) {
        return userRepository.findById(id)
                .orElseThrow(() -> new EntityNotFoundException("Lead auditor not found with id: " + id));
    }

    private Department findDepartmentOrThrow(Long id) {
        return departmentRepository.findById(id)
                .orElseThrow(() -> new EntityNotFoundException("Department not found with id: " + id));
    }

    private boolean hasRole(Authentication auth, String roleName) {
        String authority = "ROLE_" + roleName;
        return auth.getAuthorities().stream()
                .anyMatch(a -> authority.equals(a.getAuthority()));
    }

    private boolean isLeadAuditor(Audit audit, Authentication auth) {
        return audit.getLeadAuditor() != null && audit.getLeadAuditor().getEmail().equalsIgnoreCase(auth.getName());
    }
}
