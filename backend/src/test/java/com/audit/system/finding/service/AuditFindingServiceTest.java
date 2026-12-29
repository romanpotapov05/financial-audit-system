package com.audit.system.finding.service;

import com.audit.system.audit.entity.Audit;
import com.audit.system.audit.entity.AuditStatus;
import com.audit.system.audit.repository.AuditRepository;
import com.audit.system.audit.service.AuditAccess;
import com.audit.system.common.exception.BusinessRuleViolationException;
import com.audit.system.finding.dto.UpdateFindingStatusRequest;
import com.audit.system.finding.entity.AuditFinding;
import com.audit.system.finding.entity.FindingStatus;
import com.audit.system.finding.mapper.AuditFindingMapper;
import com.audit.system.finding.repository.AuditFindingRepository;
import com.audit.system.procedure.repository.FinancialProcedureRepository;
import com.audit.system.user.entity.Department;
import com.audit.system.user.entity.Role;
import com.audit.system.user.entity.RoleName;
import com.audit.system.user.entity.User;
import com.audit.system.user.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AuditFindingServiceTest {
    @Mock AuditRepository audits;
    @Mock AuditFindingRepository findings;
    @Mock UserRepository users;
    @Mock FinancialProcedureRepository procedures;
    private AuditFindingService service;

    private final Department department = Department.builder().id(1L).build();
    private final Audit audit = Audit.builder().id(2L).department(department).status(AuditStatus.IN_PROGRESS).build();

    @Mock AuditFindingMapper mapper;

    private final User assignee = User.builder().id(3L).department(department)
            .roles(Set.of(new Role(1L, RoleName.AUDITEE))).build();
    private final User manager = User.builder().id(4L).build();
    private final AuditFinding finding = AuditFinding.builder()
            .id(5L).audit(audit).assignedTo(assignee).version(1L).build();

    @BeforeEach
    void prepare() {
        service = new AuditFindingService(findings, mapper, audits, procedures, users, new AuditAccess(users));
        when(audits.lockByFindingId(5L)).thenReturn(Optional.of(audit));
        when(findings.findWithDetailsById(5L)).thenReturn(Optional.of(finding));
    }

    private void transition(User actor, String role, FindingStatus target) {
        when(users.findByEmail("actor")).thenReturn(Optional.of(actor));
        var auth = UsernamePasswordAuthenticationToken.authenticated("actor", null,
                List.of(new SimpleGrantedAuthority("ROLE_" + role)));
        service.updateFindingStatus(5L, new UpdateFindingStatusRequest(target, null, "Low impact", 1L), auth);
    }

    @ParameterizedTest
    @CsvSource({"OPEN,IN_REMEDIATION", "IN_REMEDIATION,RESOLVED"})
    void assigneeCanRemediate(FindingStatus from, FindingStatus to) {
        finding.setStatus(from);
        transition(assignee, "AUDITEE", to);
        assertThat(finding.getStatus()).isEqualTo(to);
        assertThat(finding.getClosedAt()).isNull();
        verify(findings).saveAndFlush(finding);
    }

    @ParameterizedTest
    @CsvSource({"OPEN,ACCEPTED_RISK", "IN_REMEDIATION,ACCEPTED_RISK", "RESOLVED,CLOSED"})
    void managerCanFinalize(FindingStatus from, FindingStatus to) {
        finding.setStatus(from);
        transition(manager, "MANAGER", to);
        assertThat(finding.getStatus()).isEqualTo(to);
        assertThat(finding.getClosedBy()).isSameAs(manager);
        assertThat(finding.getClosedAt()).isNotNull();
    }

    @Test
    void managerCanReturnResolvedFinding() {
        finding.setStatus(FindingStatus.RESOLVED);
        transition(manager, "MANAGER", FindingStatus.IN_REMEDIATION);
        assertThat(finding.getStatus()).isEqualTo(FindingStatus.IN_REMEDIATION);
    }

    @ParameterizedTest
    @CsvSource({"OPEN,OPEN", "OPEN,CLOSED", "OPEN,RESOLVED", "IN_REMEDIATION,CLOSED",
            "RESOLVED,ACCEPTED_RISK", "CLOSED,OPEN", "ACCEPTED_RISK,OPEN"})
    void rejectsInvalidTransitions(FindingStatus from, FindingStatus to) {
        finding.setStatus(from);
        assertThatThrownBy(() -> transition(manager, "MANAGER", to))
                .isInstanceOf(BusinessRuleViolationException.class);
        assertThat(finding.getStatus()).isEqualTo(from);
        verify(findings, never()).saveAndFlush(any());
    }

    @ParameterizedTest
    @CsvSource({"OPEN,ACCEPTED_RISK", "RESOLVED,CLOSED"})
    void managerCannotFinalizeOwnAssignment(FindingStatus from, FindingStatus to) {
        finding.setStatus(from);
        assertThatThrownBy(() -> transition(assignee, "MANAGER", to))
                .isInstanceOf(AccessDeniedException.class).hasMessageContaining("own finding");
    }

    @Test
    void staleVersionFails() {
        finding.setVersion(2L);
        assertThatThrownBy(() -> transition(assignee, "AUDITEE", FindingStatus.IN_REMEDIATION))
                .isInstanceOf(ObjectOptimisticLockingFailureException.class);
    }

    @Test
    void anotherEmployeeOfSameDepartmentCannotRemediate() {
        var other = User.builder().id(6L).department(department).build();
        assertThatThrownBy(() -> transition(other, "AUDITEE", FindingStatus.IN_REMEDIATION))
                .isInstanceOf(AccessDeniedException.class).hasMessageContaining("assigned user");
    }

    @Test
    void missingDepartmentPreventsRemediation() {
        assignee.setDepartment(null);
        assertThatThrownBy(() -> transition(assignee, "AUDITEE", FindingStatus.IN_REMEDIATION))
                .isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void transferredAssigneeCannotResolveEvenWithManagerRole() {
        finding.setStatus(FindingStatus.IN_REMEDIATION);
        assignee.setDepartment(Department.builder().id(7L).build());
        assertThatThrownBy(() -> transition(assignee, "MANAGER", FindingStatus.RESOLVED))
                .isInstanceOf(AccessDeniedException.class);
    }

    @ParameterizedTest
    @EnumSource(value = AuditStatus.class, mode = EnumSource.Mode.EXCLUDE, names = "IN_PROGRESS")
    void requiresOngoingAudit(AuditStatus status) {
        audit.setStatus(status);
        assertThatThrownBy(() -> transition(assignee, "AUDITEE", FindingStatus.IN_REMEDIATION))
                .isInstanceOf(BusinessRuleViolationException.class).hasMessageContaining("IN_PROGRESS");
    }
}
