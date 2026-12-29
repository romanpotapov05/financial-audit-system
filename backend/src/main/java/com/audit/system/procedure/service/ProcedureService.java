package com.audit.system.procedure.service;

import com.audit.system.finding.repository.AuditFindingRepository;
import com.audit.system.audit.entity.Audit;
import com.audit.system.audit.entity.AuditStatus;
import com.audit.system.audit.repository.AuditRepository;
import com.audit.system.common.exception.BusinessRuleViolationException;
import com.audit.system.procedure.dto.CreateProcedureRequest;
import com.audit.system.procedure.dto.ProcedureResponse;
import com.audit.system.procedure.dto.UpdateProcedureRequest;
import com.audit.system.procedure.dto.VerifyProcedureRequest;
import com.audit.system.procedure.entity.FinancialProcedure;
import com.audit.system.procedure.mapper.FinancialProcedureMapper;
import com.audit.system.procedure.repository.FinancialProcedureRepository;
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

import java.time.Instant;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ProcedureService {

    private final FinancialProcedureRepository procedureRepository;
    private final FinancialProcedureMapper procedureMapper;
    private final UserRepository userRepository;
    private final AuditFindingRepository findingRepository;
    private final AuditRepository auditRepository;

    @Transactional
    public ProcedureResponse createProcedure(Long auditId, CreateProcedureRequest request, Authentication auth) {
        Audit audit = auditRepository.findForUpdateById(auditId)
                .orElseThrow(() -> new EntityNotFoundException("Audit not found with id: " + auditId));
        assertCanModify(audit, auth);
        assertAuditEditable(audit);

        String code = request.code().strip().toUpperCase();

        if (procedureRepository.existsByAuditIdAndCodeIgnoreCase(auditId, code)) {
            throw new BusinessRuleViolationException("Procedure code is already registered in this audit: " + code);
        }

        FinancialProcedure procedure = FinancialProcedure.builder()
                .audit(audit)
                .code(code)
                .name(request.name())
                .description(request.description())
                .riskLevel(request.riskLevel())
                .build();

        FinancialProcedure saved = procedureRepository.saveAndFlush(procedure);
        return procedureMapper.toResponse(saved);
    }

    @Transactional
    public ProcedureResponse updateProcedure(Long id, UpdateProcedureRequest request, Authentication auth) {
        FinancialProcedure procedure = findProcedureForUpdate(id);

        Audit audit = procedure.getAudit();
        assertCanModify(audit, auth);
        assertAuditEditable(audit);

        if (procedure.isVerified()) {
            throw new BusinessRuleViolationException("Unverify the procedure before editing");
        }
        checkVersion(procedure, request.version());

        String code = request.code().strip().toUpperCase();

        if (procedureRepository.existsByAuditIdAndCodeIgnoreCaseAndIdNot(audit.getId(), code, id)) {
            throw new BusinessRuleViolationException("Procedure code is already registered in this audit: " + code);
        }

        procedure.setCode(code);
        procedure.setName(request.name());
        procedure.setDescription(request.description());
        procedure.setRiskLevel(request.riskLevel());

        FinancialProcedure saved = procedureRepository.saveAndFlush(procedure);
        return procedureMapper.toResponse(saved);
    }

    @Transactional
    public void deleteProcedure(Long id, Authentication auth) {
        FinancialProcedure procedure = findProcedureForUpdate(id);

        Audit audit = procedure.getAudit();
        assertCanModify(audit, auth);
        assertAuditEditable(audit);

        if (procedure.isVerified()) {
            throw new BusinessRuleViolationException("Cannot delete verified procedure: " + procedure.getCode());
        }

        if (findingRepository.existsByProcedureId(id)) {
            throw new BusinessRuleViolationException("Cannot delete a procedure linked to findings");
        }
        if (audit.getStatus() == AuditStatus.IN_PROGRESS && procedureRepository.countByAuditId(audit.getId()) == 1) {
            throw new BusinessRuleViolationException("Cannot delete the last procedure of an ongoing audit");
        }

        procedureRepository.delete(procedure);
        procedureRepository.flush();
    }

    @Transactional
    public ProcedureResponse verifyProcedure(Long id, VerifyProcedureRequest request, Authentication auth) {
        FinancialProcedure procedure = findProcedureForUpdate(id);

        Audit audit = procedure.getAudit();
        assertCanModify(audit, auth);
        assertAuditInProgress(audit);

        checkVersion(procedure, request.version());
        if (procedure.isVerified()) {
            throw new BusinessRuleViolationException("Procedure is already verified: " + procedure.getCode());
        }

        User currentUser = findUserByEmail(auth.getName());
        if (currentUser.getDepartment() != null
                && currentUser.getDepartment().getId().equals(audit.getDepartment().getId())) {
            throw new BusinessRuleViolationException("Users cannot verify procedures for their own department");
        }

        procedure.setVerified(true);
        procedure.setVerifiedAmount(request.verifiedAmount());
        procedure.setVerifiedBy(currentUser);
        procedure.setVerifiedAt(Instant.now());

        FinancialProcedure saved = procedureRepository.saveAndFlush(procedure);
        return procedureMapper.toResponse(saved);
    }

    @Transactional
    public ProcedureResponse unverifyProcedure(Long id, Authentication auth) {
        FinancialProcedure procedure = findProcedureForUpdate(id);

        Audit audit = procedure.getAudit();
        assertCanModify(audit, auth);
        assertAuditInProgress(audit);

        if (!procedure.isVerified()) {
            throw new BusinessRuleViolationException("Procedure is not verified: " + procedure.getCode());
        }

        procedure.setVerified(false);
        procedure.setVerifiedAmount(null);
        procedure.setVerifiedBy(null);
        procedure.setVerifiedAt(null);

        FinancialProcedure saved = procedureRepository.saveAndFlush(procedure);
        return procedureMapper.toResponse(saved);
    }

    public Page<ProcedureResponse> getProceduresByAudit(Long auditId, Pageable pageable, Authentication auth) {
        Audit audit = findAuditById(auditId);
        assertCanRead(audit, auth);

        return procedureRepository.findByAuditId(auditId, pageable)
                .map(procedureMapper::toResponse);
    }

    public ProcedureResponse getProcedureById(Long id, Authentication auth) {
        FinancialProcedure procedure = findProcedureById(id);
        assertCanRead(procedure.getAudit(), auth);

        return procedureMapper.toResponse(procedure);
    }

    private void checkVersion(FinancialProcedure procedure, Long version) {
        if (!procedure.getVersion().equals(version)) {
            throw new ObjectOptimisticLockingFailureException(FinancialProcedure.class, procedure.getId());
        }
    }

    private FinancialProcedure findProcedureForUpdate(Long id) {
        auditRepository.lockByProcedureId(id)
                .orElseThrow(() -> new EntityNotFoundException("Procedure not found with id: " + id));
        return findProcedureById(id);
    }

    private FinancialProcedure findProcedureById(Long id) {
        return procedureRepository.findWithDetailsById(id)
                .orElseThrow(() -> new EntityNotFoundException("Procedure not found with id: " + id));
    }

    private Audit findAuditById(Long id) {
        return auditRepository.findById(id)
                .orElseThrow(() -> new EntityNotFoundException("Audit not found with id: " + id));
    }

    private User findUserByEmail(String email) {
        return userRepository.findByEmail(email)
                .orElseThrow(() -> new EntityNotFoundException("User not found with email: " + email));
    }

    private void assertAuditInProgress(Audit audit) {
        if (audit.getStatus() != AuditStatus.IN_PROGRESS) {
            throw new BusinessRuleViolationException("Operation allowed only when audit is IN_PROGRESS, current status: " + audit.getStatus());
        }
    }

    private void assertAuditEditable(Audit audit) {
        if (audit.getStatus() != AuditStatus.PLANNED && audit.getStatus() != AuditStatus.IN_PROGRESS) {
            throw new BusinessRuleViolationException("Audit procedures cannot be modified in status: " + audit.getStatus());
        }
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

        throw new AccessDeniedException("Only ADMIN, MANAGER, or assigned lead auditor can modify audit procedures");
    }

    private void assertCanRead(Audit audit, Authentication auth) {
        if (!isAuditeeOnly(auth)) {
            return;
        }

        User user = findUserByEmail(auth.getName());

        if (user.getDepartment() == null || !audit.getDepartment().getId().equals(user.getDepartment().getId())) {
            throw new AccessDeniedException("Auditee can only access procedures of their own department");
        }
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