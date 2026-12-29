package com.audit.system.procedure.service;

import com.audit.system.audit.entity.Audit;
import com.audit.system.audit.entity.AuditStatus;
import com.audit.system.audit.repository.AuditRepository;
import com.audit.system.audit.service.AuditAccess;
import com.audit.system.common.exception.BusinessRuleViolationException;
import com.audit.system.procedure.dto.CreateProcedureRequest;
import com.audit.system.procedure.dto.ProcedureResponse;
import com.audit.system.procedure.dto.UpdateProcedureRequest;
import com.audit.system.procedure.dto.VerifyProcedureRequest;
import com.audit.system.procedure.entity.FinancialProcedure;
import com.audit.system.procedure.mapper.FinancialProcedureMapper;
import com.audit.system.procedure.repository.FinancialProcedureRepository;
import com.audit.system.procedure.repository.ProcedureUsage;
import com.audit.system.user.entity.User;
import jakarta.persistence.EntityNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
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
    private final AuditAccess access;
    private final ProcedureUsage procedureUsage;
    private final AuditRepository auditRepository;

    @Transactional
    public ProcedureResponse createProcedure(Long auditId, CreateProcedureRequest request, Authentication auth) {
        Audit audit = auditRepository.findForUpdateById(auditId)
                .orElseThrow(() -> new EntityNotFoundException("Audit not found with id: " + auditId));
        access.assertCanModify(audit, auth);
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
        access.assertCanModify(audit, auth);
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
        access.assertCanModify(audit, auth);
        assertAuditEditable(audit);

        if (procedure.isVerified()) {
            throw new BusinessRuleViolationException("Cannot delete verified procedure: " + procedure.getCode());
        }

        if (procedureUsage.existsByProcedureId(id)) {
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
        access.assertCanModify(audit, auth);
        assertAuditInProgress(audit);

        checkVersion(procedure, request.version());
        if (procedure.isVerified()) {
            throw new BusinessRuleViolationException("Procedure is already verified: " + procedure.getCode());
        }

        User currentUser = access.activeUser(auth);
        if (access.sameDepartment(currentUser, audit.getDepartment())) {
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
        access.assertCanModify(audit, auth);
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
        access.assertCanRead(audit, auth);

        return procedureRepository.findByAuditId(auditId, pageable)
                .map(procedureMapper::toResponse);
    }

    public ProcedureResponse getProcedureById(Long id, Authentication auth) {
        FinancialProcedure procedure = findProcedureById(id);
        access.assertCanRead(procedure.getAudit(), auth);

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
}
