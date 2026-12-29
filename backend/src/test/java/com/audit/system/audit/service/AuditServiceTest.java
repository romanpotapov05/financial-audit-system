package com.audit.system.audit.service;

import com.audit.system.audit.dto.AuditResponse;
import com.audit.system.audit.dto.AuditSummaryResponse;
import com.audit.system.audit.dto.CreateAuditRequest;
import com.audit.system.audit.dto.UpdateAuditRequest;
import com.audit.system.audit.entity.Audit;
import com.audit.system.audit.entity.AuditStatus;
import com.audit.system.audit.mapper.AuditMapper;
import com.audit.system.audit.repository.AuditRepository;
import com.audit.system.audit.repository.FindingChecks;
import com.audit.system.audit.repository.ProcedureChecks;
import com.audit.system.common.exception.BusinessRuleViolationException;
import com.audit.system.user.entity.Department;
import com.audit.system.user.entity.Role;
import com.audit.system.user.entity.RoleName;
import com.audit.system.user.entity.User;
import com.audit.system.user.repository.DepartmentRepository;
import com.audit.system.user.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import org.mockito.ArgumentMatchers;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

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
    @Mock
    private ProcedureChecks procedureChecks;
    @Mock
    private FindingChecks findingChecks;
    @Mock
    private AuditHistoryService historyService;
    private AuditService auditService;

    @BeforeEach
    void prepare() {
        auditService = new AuditService(procedureChecks, findingChecks, auditRepository, departmentRepository,
                userRepository, auditMapper, historyService, new AuditAccess(userRepository));
    }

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
        when(auditRepository.nextReferenceNumber(2026)).thenReturn(1L);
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
    void createAudit_usesNextReferenceNumberForYear() {
        Department auditDepartment = createDepartment(1L, "Department 1");
        Department auditorDepartment = createDepartment(2L, "Department 2");

        User leadAuditor = createUser(1L, auditorDepartment, RoleName.AUDITOR, true);

        CreateAuditRequest request = createAuditRequest();

        when(departmentRepository.findById(1L)).thenReturn(Optional.of(auditDepartment));
        when(userRepository.findById(1L)).thenReturn(Optional.of(leadAuditor));
        when(auditRepository.nextReferenceNumber(2026)).thenReturn(2L);

        auditService.createAudit(request);

        ArgumentCaptor<Audit> auditCaptor = ArgumentCaptor.forClass(Audit.class);
        verify(auditRepository).saveAndFlush(auditCaptor.capture());

        Audit savedAudit = auditCaptor.getValue();

        assertThat(savedAudit.getReferenceCode()).isEqualTo("AUD-2026-0002");
    }

    @Test
    void startAudit_whenPlannedAndCalledByLeadAuditor_setsInProgressAndActualStartDate() {
        User leadAuditor = User.builder()
                .email("test@test.audit")
                .build();

        Audit audit = createAudit(leadAuditor, AuditStatus.PLANNED);
        Authentication auth = createAuth("test@test.audit", RoleName.AUDITOR);
        AuditResponse expectedResponse = mock(AuditResponse.class);

        when(auditRepository.findForUpdateById(1L)).thenReturn(Optional.of(audit));
        when(auditRepository.saveAndFlush(audit)).thenReturn(audit);
        when(auditMapper.toResponse(audit)).thenReturn(expectedResponse);

        AuditResponse actual = auditService.startAudit(1L, auth);

        assertThat(actual).isSameAs(expectedResponse);
        assertThat(audit.getStatus()).isEqualTo(AuditStatus.IN_PROGRESS);
        assertThat(audit.getActualStartDate()).isEqualTo(LocalDate.now());

        verify(auditRepository).saveAndFlush(audit);
    }

    @Test
    void startAudit_whenCalledByAnotherAuditor_throwsAccessDenied() {
        User leadAuditor = User.builder()
                .email("test@test.audit")
                .build();

        Audit audit = createAudit(leadAuditor, AuditStatus.PLANNED);
        Authentication auth = createAuth("test1@test.audit", RoleName.AUDITOR);

        when(auditRepository.findForUpdateById(1L)).thenReturn(Optional.of(audit));

        assertThatThrownBy(() -> auditService.startAudit(1L, auth))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessageContaining("Only ADMIN, MANAGER, or the assigned lead auditor can start this audit");

        verify(auditRepository, never()).saveAndFlush(any());
        verifyNoInteractions(auditMapper);
    }

    @ParameterizedTest
    @EnumSource(value = AuditStatus.class, names = "PLANNED", mode = EnumSource.Mode.EXCLUDE)
    void startAudit_whenStatusIsNotPlanned_throwsBusinessRuleViolation(AuditStatus status) {
        User leadAuditor = User.builder()
                .email("test@test.audit")
                .build();

        Audit audit = createAudit(leadAuditor, status);
        Authentication auth = createAuth("test@test.audit", RoleName.AUDITOR);

        when(auditRepository.findForUpdateById(1L)).thenReturn(Optional.of(audit));

        assertThatThrownBy(() -> auditService.startAudit(1L, auth))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("Only PLANNED audits can be started. Current status: " + status);

        verify(auditRepository, never()).saveAndFlush(any());
        verifyNoInteractions(auditMapper);
    }

    @Test
    void submitForReview_whenInProgressAndCalledByLeadAuditor_setsReview() {
        User leadAuditor = User.builder()
                .email("auditor@test.audit")
                .build();

        Audit audit = createAudit(leadAuditor, AuditStatus.IN_PROGRESS);
        Authentication auth = createAuth("auditor@test.audit", RoleName.AUDITOR);
        AuditResponse expectedResponse = mock(AuditResponse.class);

        when(procedureChecks.countByAuditId(1L)).thenReturn(1L);
        when(procedureChecks.countByAuditIdAndVerifiedTrue(1L)).thenReturn(1L);
        when(auditRepository.findForUpdateById(1L)).thenReturn(Optional.of(audit));
        when(auditRepository.saveAndFlush(audit)).thenReturn(audit);
        when(auditMapper.toResponse(audit)).thenReturn(expectedResponse);

        AuditResponse actual = auditService.submitForReview(1L, auth);

        assertThat(actual).isSameAs(expectedResponse);
        assertThat(audit.getStatus()).isEqualTo(AuditStatus.REVIEW);
        verify(auditRepository).saveAndFlush(audit);
    }

    @Test
    void submitForReview_whenCalledByManagerWhoIsNotLeadAuditor_throwsAccessDenied() {
        User leadAuditor = User.builder()
                .email("auditor@test.audit")
                .build();

        Audit audit = createAudit(leadAuditor, AuditStatus.IN_PROGRESS);
        Authentication auth = createAuth("manager@test.audit", RoleName.MANAGER);

        when(auditRepository.findForUpdateById(1L)).thenReturn(Optional.of(audit));

        assertThatThrownBy(() -> auditService.submitForReview(1L, auth))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessageContaining("Only ADMIN or the assigned lead auditor can submit this audit for review");

        verify(auditRepository, never()).saveAndFlush(any());
        verifyNoInteractions(auditMapper);
    }

    @ParameterizedTest
    @EnumSource(value = AuditStatus.class, names = "IN_PROGRESS", mode = EnumSource.Mode.EXCLUDE)
    void submitForReview_whenStatusIsNotInProgress_throwsBusinessRuleViolation(AuditStatus status) {
        User leadAuditor = User.builder()
                .email("auditor@test.audit")
                .build();

        Audit audit = createAudit(leadAuditor, status);
        Authentication auth = createAuth("auditor@test.audit", RoleName.AUDITOR);

        when(auditRepository.findForUpdateById(1L)).thenReturn(Optional.of(audit));

        assertThatThrownBy(() -> auditService.submitForReview(1L, auth))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("Only IN_PROGRESS audits can be reviewed. Current status: " + status);

        verify(auditRepository, never()).saveAndFlush(any());
        verifyNoInteractions(auditMapper);
    }

    @Test
    void returnToInProgress_whenReviewAndCalledByEligibleManager_setsInProgress() {
        User leadAuditor = User.builder()
                .email("auditor@test.audit")
                .build();

        Audit audit = createAudit(leadAuditor, AuditStatus.REVIEW);
        Authentication auth = createAuth("manager@test.audit", RoleName.MANAGER);
        AuditResponse expectedResponse = mock(AuditResponse.class);

        when(auditRepository.findForUpdateById(1L)).thenReturn(Optional.of(audit));
        when(auditRepository.saveAndFlush(audit)).thenReturn(audit);
        when(auditMapper.toResponse(audit)).thenReturn(expectedResponse);

        AuditResponse actual = auditService.returnToInProgress(1L, 1L, auth);

        assertThat(actual).isSameAs(expectedResponse);
        assertThat(audit.getStatus()).isEqualTo(AuditStatus.IN_PROGRESS);
        verify(auditRepository).saveAndFlush(audit);
    }

    @Test
    void returnToInProgress_whenCalledByAuditor_throwsAccessDenied() {
        User leadAuditor = User.builder()
                .email("auditor@test.audit")
                .build();

        Audit audit = createAudit(leadAuditor, AuditStatus.REVIEW);
        Authentication auth = createAuth("auditor@test.audit", RoleName.AUDITOR);

        when(auditRepository.findForUpdateById(1L)).thenReturn(Optional.of(audit));

        assertThatThrownBy(() -> auditService.returnToInProgress(1L, 1L, auth))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessageContaining("Only ADMIN or MANAGER can return this audit");

        verify(auditRepository, never()).saveAndFlush(any());
        verifyNoInteractions(auditMapper);
    }

    @Test
    void returnToInProgress_whenManagerIsLeadAuditor_throwsSoDViolation() {
        User leadAuditor = User.builder()
                .email("manager@test.audit")
                .build();

        Audit audit = createAudit(leadAuditor, AuditStatus.REVIEW);
        Authentication auth = createAuth("manager@test.audit", RoleName.MANAGER);

        when(auditRepository.findForUpdateById(1L)).thenReturn(Optional.of(audit));

        assertThatThrownBy(() -> auditService.returnToInProgress(1L, 1L, auth))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("Lead auditor cannot return their own audit (SoD violation)");

        verify(auditRepository, never()).saveAndFlush(any());
        verifyNoInteractions(auditMapper);
    }

    @ParameterizedTest
    @EnumSource(value = AuditStatus.class, names = "REVIEW", mode = EnumSource.Mode.EXCLUDE)
    void returnToInProgress_whenStatusIsNotReview_throwsBusinessRuleViolation(AuditStatus status) {
        User leadAuditor = User.builder()
                .email("auditor@test.audit")
                .build();

        Audit audit = createAudit(leadAuditor, status);
        Authentication auth = createAuth("manager@test.audit", RoleName.MANAGER);

        when(auditRepository.findForUpdateById(1L)).thenReturn(Optional.of(audit));

        assertThatThrownBy(() -> auditService.returnToInProgress(1L, 1L, auth))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("Only REVIEW audits can be returned to IN_PROGRESS. Current status: " + status);

        verify(auditRepository, never()).saveAndFlush(any());
        verifyNoInteractions(auditMapper);
    }

    @Test
    void approveAudit_whenReviewAndCalledByEligibleManager_completesAuditAndSetsApprover() {
        Department auditDepartment = createDepartment(1L, "Finance");
        Department managerDepartment = createDepartment(2L, "Internal Audit");

        User leadAuditor = User.builder()
                .email("auditor@test.audit")
                .build();
        User approver = createUser(2L, "manager@test.audit", managerDepartment, RoleName.MANAGER, true);

        Audit audit = createAudit(leadAuditor, auditDepartment, AuditStatus.REVIEW);
        Authentication auth = createAuth("manager@test.audit", RoleName.MANAGER);
        AuditResponse expectedResponse = mock(AuditResponse.class);

        when(procedureChecks.countByAuditId(1L)).thenReturn(1L);
        when(procedureChecks.countByAuditIdAndVerifiedTrue(1L)).thenReturn(1L);
        when(auditRepository.findForUpdateById(1L)).thenReturn(Optional.of(audit));
        when(userRepository.findByEmail("manager@test.audit")).thenReturn(Optional.of(approver));
        when(auditRepository.saveAndFlush(audit)).thenReturn(audit);
        when(auditMapper.toResponse(audit)).thenReturn(expectedResponse);

        AuditResponse actual = auditService.approveAudit(1L, 1L, auth);

        assertThat(actual).isSameAs(expectedResponse);
        assertThat(audit.getStatus()).isEqualTo(AuditStatus.COMPLETED);
        assertThat(audit.getApprover()).isSameAs(approver);
        assertThat(audit.getActualEndDate()).isEqualTo(LocalDate.now());
        verify(auditRepository).saveAndFlush(audit);
    }

    @Test
    void approveAudit_whenCalledByAuditor_throwsAccessDenied() {
        User leadAuditor = User.builder()
                .email("auditor@test.audit")
                .build();

        Audit audit = createAudit(leadAuditor, AuditStatus.REVIEW);
        Authentication auth = createAuth("other.auditor@test.audit", RoleName.AUDITOR);

        when(auditRepository.findForUpdateById(1L)).thenReturn(Optional.of(audit));

        assertThatThrownBy(() -> auditService.approveAudit(1L, 1L, auth))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessageContaining("Only ADMIN or MANAGER can approve this audit");

        verify(auditRepository, never()).saveAndFlush(any());
        verifyNoInteractions(userRepository, auditMapper);
    }

    @Test
    void approveAudit_whenManagerIsLeadAuditor_throwsSoDViolation() {
        User leadAuditor = User.builder()
                .email("manager@test.audit")
                .build();

        Audit audit = createAudit(leadAuditor, AuditStatus.REVIEW);
        Authentication auth = createAuth("manager@test.audit", RoleName.MANAGER);

        when(auditRepository.findForUpdateById(1L)).thenReturn(Optional.of(audit));

        assertThatThrownBy(() -> auditService.approveAudit(1L, 1L, auth))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("Lead auditor cannot approve their own audit (SoD violation)");

        verify(auditRepository, never()).saveAndFlush(any());
        verifyNoInteractions(userRepository, auditMapper);
    }

    @ParameterizedTest
    @EnumSource(value = AuditStatus.class, names = "REVIEW", mode = EnumSource.Mode.EXCLUDE)
    void approveAudit_whenStatusIsNotReview_throwsBusinessRuleViolation(AuditStatus status) {
        User leadAuditor = User.builder()
                .email("auditor@test.audit")
                .build();

        Audit audit = createAudit(leadAuditor, status);
        Authentication auth = createAuth("manager@test.audit", RoleName.MANAGER);

        when(auditRepository.findForUpdateById(1L)).thenReturn(Optional.of(audit));

        assertThatThrownBy(() -> auditService.approveAudit(1L, 1L, auth))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("Only REVIEW audits can be approved. Current status: " + status);

        verify(auditRepository, never()).saveAndFlush(any());
        verifyNoInteractions(userRepository, auditMapper);
    }

    @Test
    void approveAudit_whenApproverIsInactive_throwsAccessDenied() {
        Department auditDepartment = createDepartment(1L, "Finance");
        Department managerDepartment = createDepartment(2L, "Internal Audit");

        User leadAuditor = User.builder()
                .email("auditor@test.audit")
                .build();
        User inactiveApprover = createUser(2L, "manager@test.audit", managerDepartment, RoleName.MANAGER, false);

        Audit audit = createAudit(leadAuditor, auditDepartment, AuditStatus.REVIEW);
        Authentication auth = createAuth("manager@test.audit", RoleName.MANAGER);

        when(auditRepository.findForUpdateById(1L)).thenReturn(Optional.of(audit));
        when(userRepository.findByEmail("manager@test.audit")).thenReturn(Optional.of(inactiveApprover));

        assertThatThrownBy(() -> auditService.approveAudit(1L, 1L, auth))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessageContaining("User account is deactivated");

        verify(auditRepository, never()).saveAndFlush(any());
        verifyNoInteractions(auditMapper);
    }

    @Test
    void approveAudit_whenApproverInSameDepartment_throwsSoDViolation() {
        Department auditDepartment = createDepartment(1L, "Finance");

        User leadAuditor = User.builder()
                .email("auditor@test.audit")
                .build();
        User sameDeptApprover = createUser(2L, "manager@test.audit", auditDepartment, RoleName.MANAGER, true);

        Audit audit = createAudit(leadAuditor, auditDepartment, AuditStatus.REVIEW);
        Authentication auth = createAuth("manager@test.audit", RoleName.MANAGER);

        when(auditRepository.findForUpdateById(1L)).thenReturn(Optional.of(audit));
        when(userRepository.findByEmail("manager@test.audit")).thenReturn(Optional.of(sameDeptApprover));

        assertThatThrownBy(() -> auditService.approveAudit(1L, 1L, auth))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("Approver cannot approve an audit of their own department (SoD violation)");

        verify(auditRepository, never()).saveAndFlush(any());
        verifyNoInteractions(auditMapper);
    }

    @Test
    void archiveAudit_whenCompletedAndCalledByManager_setsArchived() {
        User leadAuditor = User.builder()
                .email("auditor@test.audit")
                .build();

        Audit audit = createAudit(leadAuditor, AuditStatus.COMPLETED);
        Authentication auth = createAuth("manager@test.audit", RoleName.MANAGER);
        AuditResponse expectedResponse = mock(AuditResponse.class);

        when(auditRepository.findForUpdateById(1L)).thenReturn(Optional.of(audit));
        when(auditRepository.saveAndFlush(audit)).thenReturn(audit);
        when(auditMapper.toResponse(audit)).thenReturn(expectedResponse);

        AuditResponse actual = auditService.archiveAudit(1L, auth);

        assertThat(actual).isSameAs(expectedResponse);
        assertThat(audit.getStatus()).isEqualTo(AuditStatus.ARCHIVED);
        verify(auditRepository).saveAndFlush(audit);
    }

    @Test
    void archiveAudit_whenCalledByAuditor_throwsAccessDenied() {
        User leadAuditor = User.builder()
                .email("auditor@test.audit")
                .build();

        Audit audit = createAudit(leadAuditor, AuditStatus.COMPLETED);
        Authentication auth = createAuth("auditor@test.audit", RoleName.AUDITOR);

        when(auditRepository.findForUpdateById(1L)).thenReturn(Optional.of(audit));

        assertThatThrownBy(() -> auditService.archiveAudit(1L, auth))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessageContaining("Only ADMIN, MANAGER can archive this audit");

        verify(auditRepository, never()).saveAndFlush(any());
        verifyNoInteractions(auditMapper);
    }

    @ParameterizedTest
    @EnumSource(value = AuditStatus.class, names = "COMPLETED", mode = EnumSource.Mode.EXCLUDE)
    void archiveAudit_whenStatusIsNotCompleted_throwsBusinessRuleViolation(AuditStatus status) {
        User leadAuditor = User.builder()
                .email("auditor@test.audit")
                .build();

        Audit audit = createAudit(leadAuditor, status);
        Authentication auth = createAuth("manager@test.audit", RoleName.MANAGER);

        when(auditRepository.findForUpdateById(1L)).thenReturn(Optional.of(audit));

        assertThatThrownBy(() -> auditService.archiveAudit(1L, auth))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("Only COMPLETED audits can be archived. Current status: " + status);

        verify(auditRepository, never()).saveAndFlush(any());
        verifyNoInteractions(auditMapper);
    }

    @Test
    void updateAudit_whenCalledByAnotherAuditor_throwsAccessDenied() {
        User leadAuditor = User.builder()
                .email("auditor@test.audit")
                .build();

        Audit audit = createAudit(leadAuditor, AuditStatus.PLANNED);
        Authentication auth = createAuth("other@test.audit", RoleName.AUDITOR);
        UpdateAuditRequest request = mock(UpdateAuditRequest.class);

        when(auditRepository.findForUpdateById(1L)).thenReturn(Optional.of(audit));

        assertThatThrownBy(() -> auditService.updateAudit(1L, request, auth))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessageContaining("Only ADMIN, MANAGER, or the assigned lead auditor can edit this audit");

        verify(auditRepository, never()).saveAndFlush(any());
        verifyNoInteractions(departmentRepository, userRepository, auditMapper);
    }

    @ParameterizedTest
    @EnumSource(value = AuditStatus.class, names = {"REVIEW", "COMPLETED", "ARCHIVED"})
    void updateAudit_whenStatusIsNotModifiable_throwsBusinessRuleViolation(AuditStatus status) {
        User leadAuditor = User.builder()
                .email("auditor@test.audit")
                .build();

        Audit audit = createAudit(leadAuditor, status);
        Authentication auth = createAuth("auditor@test.audit", RoleName.AUDITOR);
        UpdateAuditRequest request = mock(UpdateAuditRequest.class);

        when(auditRepository.findForUpdateById(1L)).thenReturn(Optional.of(audit));

        assertThatThrownBy(() -> auditService.updateAudit(1L, request, auth))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("Audit cannot be modified in status: " + status);

        verify(auditRepository, never()).saveAndFlush(any());
        verifyNoInteractions(departmentRepository, userRepository, auditMapper);
    }

    @Test
    void updateAudit_whenVersionMismatch_throwsOptimisticLockingFailure() {
        User leadAuditor = User.builder()
                .email("auditor@test.audit")
                .build();

        Audit audit = Audit.builder()
                .status(AuditStatus.PLANNED)
                .leadAuditor(leadAuditor)
                .version(1L)
                .build();
        Authentication auth = createAuth("auditor@test.audit", RoleName.AUDITOR);
        UpdateAuditRequest request = mock(UpdateAuditRequest.class);

        when(auditRepository.findForUpdateById(1L)).thenReturn(Optional.of(audit));
        when(request.version()).thenReturn(2L);

        assertThatThrownBy(() -> auditService.updateAudit(1L, request, auth))
                .isInstanceOf(ObjectOptimisticLockingFailureException.class);

        verify(auditRepository, never()).saveAndFlush(any());
        verifyNoInteractions(departmentRepository, userRepository, auditMapper);
    }

    @Test
    void updateAudit_rejectsFiscalYearChange() {
        Audit audit = Audit.builder().status(AuditStatus.PLANNED).version(1L).fiscalYear(2026).build();
        when(auditRepository.findForUpdateById(1L)).thenReturn(Optional.of(audit));
        var request = new UpdateAuditRequest("Audit", null, 1L, 2L, 2027, LocalDate.now(), LocalDate.now(), 1L);
        assertThatThrownBy(() -> auditService.updateAudit(1L, request, createAuth("admin@test.audit", RoleName.ADMIN)))
                .isInstanceOf(BusinessRuleViolationException.class).hasMessageContaining("Fiscal year");
    }

    @Test
    void updateAudit_rejectsDepartmentChangeAfterStart() {
        Audit audit = Audit.builder().status(AuditStatus.IN_PROGRESS).version(1L).fiscalYear(2026)
                .department(createDepartment(3L, "Finance")).build();
        when(auditRepository.findForUpdateById(1L)).thenReturn(Optional.of(audit));
        var request = new UpdateAuditRequest("Audit", null, 1L, 2L, 2026, LocalDate.now(), LocalDate.now(), 1L);
        assertThatThrownBy(() -> auditService.updateAudit(1L, request, createAuth("admin@test.audit", RoleName.ADMIN)))
                .isInstanceOf(BusinessRuleViolationException.class).hasMessageContaining("Department");
    }

    @Test
    void updateAudit_whenValidRequest_updatesAuditAndReturnsResponse() {
        Department newAuditDepartment = createDepartment(10L, "Treasury");
        Department auditorDepartment = createDepartment(20L, "Internal Audit");

        User currentLead = User.builder()
                .email("auditor@test.audit")
                .build();
        User newLead = createUser(2L, "new.auditor@test.audit", auditorDepartment, RoleName.AUDITOR, true);

        Audit audit = Audit.builder()
                .status(AuditStatus.PLANNED)
                .leadAuditor(currentLead)
                .fiscalYear(2026)
                .version(1L)
                .build();
        Authentication auth = createAuth("auditor@test.audit", RoleName.AUDITOR);

        UpdateAuditRequest request = mock(UpdateAuditRequest.class);
        when(request.version()).thenReturn(1L);
        when(request.plannedStartDate()).thenReturn(LocalDate.of(2026, 7, 1));
        when(request.plannedEndDate()).thenReturn(LocalDate.of(2026, 7, 15));
        when(request.departmentId()).thenReturn(10L);
        when(request.leadAuditorId()).thenReturn(2L);
        when(request.title()).thenReturn("Updated Q3 Audit");
        when(request.description()).thenReturn("Updated description");
        when(request.fiscalYear()).thenReturn(2026);

        AuditResponse expectedResponse = mock(AuditResponse.class);

        when(auditRepository.findForUpdateById(1L)).thenReturn(Optional.of(audit));
        when(departmentRepository.findById(10L)).thenReturn(Optional.of(newAuditDepartment));
        when(userRepository.findById(2L)).thenReturn(Optional.of(newLead));
        when(auditRepository.saveAndFlush(audit)).thenReturn(audit);
        when(auditMapper.toResponse(audit)).thenReturn(expectedResponse);

        AuditResponse actual = auditService.updateAudit(1L, request, auth);

        assertThat(actual).isSameAs(expectedResponse);
        assertThat(audit.getTitle()).isEqualTo("Updated Q3 Audit");
        assertThat(audit.getDescription()).isEqualTo("Updated description");
        assertThat(audit.getDepartment()).isSameAs(newAuditDepartment);
        assertThat(audit.getLeadAuditor()).isSameAs(newLead);
        assertThat(audit.getFiscalYear()).isEqualTo(2026);
        assertThat(audit.getPlannedStartDate()).isEqualTo(LocalDate.of(2026, 7, 1));
        assertThat(audit.getPlannedEndDate()).isEqualTo(LocalDate.of(2026, 7, 15));
        verify(auditRepository).saveAndFlush(audit);
    }

    @Test
    void getAudits_whenAuditeeHasNoDepartment_returnsEmptyPage() {
        User auditee = createUser(1L, "auditee@test.audit", null, RoleName.AUDITEE, true);
        Authentication auth = createAuth("auditee@test.audit", RoleName.AUDITEE);
        Pageable pageable = PageRequest.of(0, 10);

        when(userRepository.findByEmail("auditee@test.audit")).thenReturn(Optional.of(auditee));

        Page<AuditSummaryResponse> actual = auditService.getAudits(null, null, null, pageable, auth);

        assertThat(actual).isEmpty();
        verifyNoInteractions(auditRepository, auditMapper);
    }

    @Test
    void getAudits_whenAuditeeRequestsAnotherDepartment_throwsAccessDenied() {
        Department ownDepartment = createDepartment(1L, "Finance");
        User auditee = createUser(1L, "auditee@test.audit", ownDepartment, RoleName.AUDITEE, true);
        Authentication auth = createAuth("auditee@test.audit", RoleName.AUDITEE);
        Pageable pageable = PageRequest.of(0, 10);

        when(userRepository.findByEmail("auditee@test.audit")).thenReturn(Optional.of(auditee));

        assertThatThrownBy(() -> auditService.getAudits(null, null, 2L, pageable, auth))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessageContaining("Auditee cannot access audits of another department");

        verifyNoInteractions(auditRepository, auditMapper);
    }

    @Test
    void getAudits_whenAuditeeRequestsOwnDepartment_returnsMappedPage() {
        Department ownDepartment = createDepartment(1L, "Finance");
        User auditee = createUser(1L, "auditee@test.audit", ownDepartment, RoleName.AUDITEE, true);
        Authentication auth = createAuth("auditee@test.audit", RoleName.AUDITEE);
        Pageable pageable = PageRequest.of(0, 10);

        Audit audit = createAudit(auditee, ownDepartment, AuditStatus.PLANNED);
        AuditSummaryResponse summaryResponse = mock(AuditSummaryResponse.class);

        when(userRepository.findByEmail("auditee@test.audit")).thenReturn(Optional.of(auditee));
        when(auditRepository.findAll(ArgumentMatchers.<Specification<Audit>>any(), eq(pageable)))
                .thenReturn(new PageImpl<>(List.of(audit), pageable, 1));
        when(auditMapper.toSummaryResponse(audit)).thenReturn(summaryResponse);

        Page<AuditSummaryResponse> actual = auditService.getAudits(null, 2026, null, pageable, auth);

        assertThat(actual.getContent()).containsExactly(summaryResponse);
    }

    @Test
    void getAuditById_whenAuditeeRequestsAnotherDepartmentAudit_throwsAccessDenied() {
        Department auditDepartment = createDepartment(1L, "Finance");
        Department otherDepartment = createDepartment(2L, "HR");

        Audit audit = createAudit(null, auditDepartment, AuditStatus.PLANNED);
        User auditee = createUser(1L, "auditee@test.audit", otherDepartment, RoleName.AUDITEE, true);
        Authentication auth = createAuth("auditee@test.audit", RoleName.AUDITEE);

        when(auditRepository.findWithDetailsById(1L)).thenReturn(Optional.of(audit));
        when(userRepository.findByEmail("auditee@test.audit")).thenReturn(Optional.of(auditee));

        assertThatThrownBy(() -> auditService.getAuditById(1L, auth))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessageContaining("Auditee cannot access audits of another department");

        verifyNoInteractions(auditMapper);
    }

    @Test
    void getAuditById_whenAuditeeRequestsOwnDepartmentAudit_returnsResponse() {
        Department ownDepartment = createDepartment(1L, "Finance");

        Audit audit = createAudit(null, ownDepartment, AuditStatus.PLANNED);
        User auditee = createUser(1L, "auditee@test.audit", ownDepartment, RoleName.AUDITEE, true);
        Authentication auth = createAuth("auditee@test.audit", RoleName.AUDITEE);
        AuditResponse expectedResponse = mock(AuditResponse.class);

        when(auditRepository.findWithDetailsById(1L)).thenReturn(Optional.of(audit));
        when(userRepository.findByEmail("auditee@test.audit")).thenReturn(Optional.of(auditee));
        when(auditMapper.toResponse(audit)).thenReturn(expectedResponse);

        AuditResponse actual = auditService.getAuditById(1L, auth);

        assertThat(actual).isSameAs(expectedResponse);
    }

    private User createUser(Long id, Department department, RoleName roleName, boolean active) {
        return createUser(id, "user" + id + "@test.audit", department, roleName, active);
    }

    private User createUser(Long id, String email, Department department, RoleName roleName, boolean active) {
        Role userRole = new Role();
        userRole.setName(roleName);
        return User.builder()
                .id(id)
                .email(email)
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

    private Authentication createAuth(String email, RoleName role) {
        return new UsernamePasswordAuthenticationToken(
                email,
                null,
                List.of(new SimpleGrantedAuthority("ROLE_" + role.name()))
        );
    }

    private Audit createAudit(User leadAuditor, AuditStatus auditStatus) {
        return createAudit(leadAuditor, null, auditStatus);
    }

    private Audit createAudit(User leadAuditor, Department department, AuditStatus auditStatus) {
        return Audit.builder()
                .version(1L)
                .status(auditStatus)
                .leadAuditor(leadAuditor)
                .department(department)
                .build();
    }
}
