package com.audit.system.audit.service;

import com.audit.system.audit.dto.AuditResponse;
import com.audit.system.audit.dto.CreateAuditRequest;
import com.audit.system.audit.entity.Audit;
import com.audit.system.audit.entity.AuditStatus;
import com.audit.system.audit.mapper.AuditMapper;
import com.audit.system.audit.repository.AuditRepository;
import com.audit.system.common.exception.BusinessRuleViolationException;
import com.audit.system.user.entity.Department;
import com.audit.system.user.entity.Role;
import com.audit.system.user.entity.RoleName;
import com.audit.system.user.entity.User;
import com.audit.system.user.repository.DepartmentRepository;
import com.audit.system.user.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import java.time.LocalDate;
import java.util.Optional;
import java.util.Set;

@ExtendWith(MockitoExtension.class)
class AuditServiceTest {
    @Mock
    private AuditRepository auditRepository;
    @Mock
    private DepartmentRepository departmentRepository;
    @Mock
    private UserRepository userRepository;
    @Mock
    private AuditMapper auditMapper;
    @InjectMocks
    private AuditService auditService;

    @Test
    void createAudit_whenPlannedEndDateBeforeStartDate_throwsBusinessRuleViolation() {
        CreateAuditRequest request = createAuditRequestWithInvalidDates();
        assertThatThrownBy(() -> auditService.createAudit(request))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("Planned end date");
        verifyNoInteractions(auditRepository, departmentRepository, userRepository, auditMapper);
    }

    @Test
    void createAudit_whenValidRequest_savesPlannedAuditAndReturnsResponse() {
        Department auditDepartment = createDepartment(1L, "Department 1");
        Department auditorDepartment = createDepartment(2L, "Department 2");

        User leadAuditor = createUser(1L, auditorDepartment, RoleName.AUDITOR, true);

        CreateAuditRequest request = createAuditRequest();

        AuditResponse expectedResponse = mock(AuditResponse.class);

        when(departmentRepository.findById(1L)).thenReturn(Optional.of(auditDepartment));
        when(userRepository.findById(1L)).thenReturn(Optional.of(leadAuditor));
        when(auditRepository.countByFiscalYear(2026)).thenReturn(0L);
        when(auditRepository.existsByReferenceCode("AUD-2026-0001")).thenReturn(false);
        when(auditRepository.saveAndFlush(any(Audit.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(auditMapper.toResponse(any(Audit.class))).thenReturn(expectedResponse);

        AuditResponse actual = auditService.createAudit(request);

        assertThat(actual).isSameAs(expectedResponse);

        ArgumentCaptor<Audit> auditCaptor = ArgumentCaptor.forClass(Audit.class);
        verify(auditRepository).saveAndFlush(auditCaptor.capture());

        Audit savedAudit = auditCaptor.getValue();
        assertThat(savedAudit.getTitle()).isEqualTo("Q2 Audit");
        assertThat(savedAudit.getStatus()).isEqualTo(AuditStatus.PLANNED);
        assertThat(savedAudit.getReferenceCode()).isEqualTo("AUD-2026-0001");
        assertThat(savedAudit.getDepartment()).isSameAs(auditDepartment);
        assertThat(savedAudit.getLeadAuditor()).isSameAs(leadAuditor);
    }

    @Test
    void createAudit_whenLeadAuditorInSameDepartment_throwsSoDViolation() {
        Department auditDepartment = createDepartment(1L, "Department 1");

        User leadAuditor = createUser(1L, auditDepartment, RoleName.AUDITOR, true);

        CreateAuditRequest request = createAuditRequest();

        when(departmentRepository.findById(1L)).thenReturn(Optional.of(auditDepartment));
        when(userRepository.findById(1L)).thenReturn(Optional.of(leadAuditor));

        assertThatThrownBy(() -> auditService.createAudit(request))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("Lead auditor cannot audit their own department (SoD violation)");
        verifyNoInteractions(auditRepository, auditMapper);
    }

    @Test
    void createAudit_whenLeadAuditorHasOnlyAuditeeRole_throwsBusinessRuleViolation() {
        Department auditDepartment = createDepartment(1L, "Department 1");
        Department auditorDepartment = createDepartment(2L, "Department 2");

        User leadAuditor = createUser(1L, auditorDepartment, RoleName.AUDITEE, true);

        CreateAuditRequest request = createAuditRequest();

        when(departmentRepository.findById(1L)).thenReturn(Optional.of(auditDepartment));
        when(userRepository.findById(1L)).thenReturn(Optional.of(leadAuditor));

        assertThatThrownBy(() -> auditService.createAudit(request))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("Assigned lead auditor must have AUDITOR or MANAGER role");
        verifyNoInteractions(auditRepository, auditMapper);
    }

    @Test
    void createAudit_whenLeadAuditorManagerIsInactive_throwsBusinessRuleViolation() {
        Department auditDepartment = createDepartment(1L, "Department 1");
        Department auditorDepartment = createDepartment(2L, "Department 2");

        User leadAuditor = createUser(1L, auditorDepartment, RoleName.MANAGER, false);

        CreateAuditRequest request = createAuditRequest();

        when(departmentRepository.findById(1L)).thenReturn(Optional.of(auditDepartment));
        when(userRepository.findById(1L)).thenReturn(Optional.of(leadAuditor));

        assertThatThrownBy(() -> auditService.createAudit(request))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("Lead auditor account is inactive");
        verifyNoInteractions(auditRepository, auditMapper);
    }

    @Test
    void createAudit_whenReferenceCodeExists_incrementsSequence() {
        Department auditDepartment = createDepartment(1L, "Department 1");
        Department auditorDepartment = createDepartment(2L, "Department 2");

        User leadAuditor = createUser(1L, auditorDepartment, RoleName.AUDITOR, true);

        CreateAuditRequest request = createAuditRequest();

        when(departmentRepository.findById(1L)).thenReturn(Optional.of(auditDepartment));
        when(userRepository.findById(1L)).thenReturn(Optional.of(leadAuditor));
        when(auditRepository.countByFiscalYear(2026)).thenReturn(0L);
        when(auditRepository.existsByReferenceCode("AUD-2026-0001")).thenReturn(true);
        when(auditRepository.existsByReferenceCode("AUD-2026-0002")).thenReturn(false);

        auditService.createAudit(request);

        ArgumentCaptor<Audit> auditCaptor = ArgumentCaptor.forClass(Audit.class);
        verify(auditRepository).saveAndFlush(auditCaptor.capture());

        Audit savedAudit = auditCaptor.getValue();

        assertThat(savedAudit.getReferenceCode()).isEqualTo("AUD-2026-0002");
    }

    private User createUser(Long id, Department department, RoleName roleName, boolean active) {
        Role userRole = new Role();
        userRole.setName(roleName);
        return User.builder()
                .id(id)
                .department(department)
                .active(active)
                .roles(Set.of(userRole))
                .build();
    }

    private Department createDepartment(Long id, String name) {
        return Department.builder()
                .id(id)
                .name(name)
                .build();
    }

    private CreateAuditRequest createAuditRequest() {
        return new CreateAuditRequest(
                "Q2 Audit",
                "Q2 Audit description",
                1L,
                1L,
                2026,
                LocalDate.of(2026, 6, 15),
                LocalDate.of(2026, 6, 20)
        );
    }

    private CreateAuditRequest createAuditRequestWithInvalidDates() {
        return new CreateAuditRequest(
                "Q2 Audit",
                "Q2 Audit description",
                1L,
                1L,
                2026,
                LocalDate.of(2026, 6, 20),
                LocalDate.of(2026, 6, 15)
        );
    }
}