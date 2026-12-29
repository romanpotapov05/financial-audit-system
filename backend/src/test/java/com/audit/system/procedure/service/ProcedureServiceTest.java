package com.audit.system.procedure.service;

import com.audit.system.audit.entity.Audit;
import com.audit.system.audit.entity.AuditStatus;
import com.audit.system.audit.repository.AuditRepository;
import com.audit.system.audit.service.AuditAccess;
import com.audit.system.common.exception.BusinessRuleViolationException;
import com.audit.system.procedure.dto.UpdateProcedureRequest;
import com.audit.system.procedure.dto.VerifyProcedureRequest;
import com.audit.system.procedure.entity.FinancialProcedure;
import com.audit.system.procedure.entity.RiskLevel;
import com.audit.system.procedure.mapper.FinancialProcedureMapper;
import com.audit.system.procedure.repository.FinancialProcedureRepository;
import com.audit.system.procedure.repository.ProcedureUsage;
import com.audit.system.user.entity.Department;
import com.audit.system.user.entity.User;
import com.audit.system.user.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ProcedureServiceTest {
    @Mock AuditRepository audits;
    @Mock ProcedureUsage findings;
    @Mock UserRepository users;
    private ProcedureService service;

    private final Department department = Department.builder().id(1L).build();
    private final Audit audit = Audit.builder().id(2L).department(department).status(AuditStatus.IN_PROGRESS).build();

    @Mock FinancialProcedureRepository procedures;
    @Mock FinancialProcedureMapper mapper;

    private final FinancialProcedure procedure = FinancialProcedure.builder()
            .id(3L).audit(audit).code("P1").version(1L).build();
    private final UsernamePasswordAuthenticationToken manager = UsernamePasswordAuthenticationToken.authenticated(
            "manager", null, List.of(new SimpleGrantedAuthority("ROLE_MANAGER")));
    private final UpdateProcedureRequest update = new UpdateProcedureRequest("P2", "Payroll", null, RiskLevel.HIGH, 1L);

    @BeforeEach
    void prepare() {
        service = new ProcedureService(procedures, mapper, new AuditAccess(users), findings, audits);
        when(audits.lockByProcedureId(3L)).thenReturn(Optional.of(audit));
        when(procedures.findWithDetailsById(3L)).thenReturn(Optional.of(procedure));
    }

    @Test
    void verifiedProcedureCannotBeEdited() {
        procedure.setVerified(true);
        assertThatThrownBy(() -> service.updateProcedure(3L, update, manager))
                .isInstanceOf(BusinessRuleViolationException.class).hasMessage("Unverify the procedure before editing");
        assertThat(procedure.getCode()).isEqualTo("P1");
        verify(procedures, never()).saveAndFlush(any());
    }

    @Test
    void verifiedProcedureCannotBeDeleted() {
        procedure.setVerified(true);
        assertThatThrownBy(() -> service.deleteProcedure(3L, manager))
                .isInstanceOf(BusinessRuleViolationException.class).hasMessageContaining("verified");
        verify(procedures, never()).delete(any());
    }

    @Test
    void linkedProcedureCannotBeDeleted() {
        when(findings.existsByProcedureId(3L)).thenReturn(true);
        assertThatThrownBy(() -> service.deleteProcedure(3L, manager))
                .isInstanceOf(BusinessRuleViolationException.class).hasMessageContaining("linked");
        verify(procedures, never()).delete(any());
    }

    @Test
    void lastProcedureCannotBeDeletedAfterStart() {
        when(procedures.countByAuditId(2L)).thenReturn(1L);
        assertThatThrownBy(() -> service.deleteProcedure(3L, manager))
                .isInstanceOf(BusinessRuleViolationException.class).hasMessageContaining("last");
        verify(procedures, never()).delete(any());
    }

    @Test
    void canDeleteLastProcedureDuringPlanning() {
        audit.setStatus(AuditStatus.PLANNED);
        service.deleteProcedure(3L, manager);
        verify(procedures).delete(procedure);
    }

    @Test
    void canDeleteUnlinkedProcedureWhenOthersRemain() {
        when(procedures.countByAuditId(2L)).thenReturn(2L);
        service.deleteProcedure(3L, manager);
        verify(procedures).delete(procedure);
    }

    @ParameterizedTest
    @EnumSource(value = AuditStatus.class, names = {"REVIEW", "COMPLETED", "ARCHIVED"})
    void reviewAndFinalStatesPreventEditing(AuditStatus status) {
        audit.setStatus(status);
        assertThatThrownBy(() -> service.updateProcedure(3L, update, manager))
                .isInstanceOf(BusinessRuleViolationException.class).hasMessageContaining(status.name());
    }

    @Test
    void staleEditFails() {
        procedure.setVersion(2L);
        assertThatThrownBy(() -> service.updateProcedure(3L, update, manager))
                .isInstanceOf(ObjectOptimisticLockingFailureException.class);
    }

    @Test
    void cannotVerifyOwnDepartment() {
        when(users.findByEmail("manager")).thenReturn(Optional.of(User.builder().department(department).build()));
        assertThatThrownBy(() -> service.verifyProcedure(3L, new VerifyProcedureRequest(null, 1L), manager))
                .isInstanceOf(BusinessRuleViolationException.class).hasMessageContaining("own department");
    }
}
