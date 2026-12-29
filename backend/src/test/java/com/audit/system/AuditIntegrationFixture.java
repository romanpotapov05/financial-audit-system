package com.audit.system;

import com.audit.system.audit.dto.AuditResponse;
import com.audit.system.audit.dto.CreateAuditRequest;
import com.audit.system.audit.service.AuditService;
import com.audit.system.finding.dto.CreateFindingRequest;
import com.audit.system.finding.dto.FindingResponse;
import com.audit.system.finding.entity.FindingSeverity;
import com.audit.system.finding.service.AuditFindingService;
import com.audit.system.procedure.dto.CreateProcedureRequest;
import com.audit.system.procedure.dto.ProcedureResponse;
import com.audit.system.procedure.dto.VerifyProcedureRequest;
import com.audit.system.procedure.entity.RiskLevel;
import com.audit.system.procedure.service.ProcedureService;
import com.audit.system.user.entity.RoleName;
import com.audit.system.user.entity.User;
import com.audit.system.user.repository.DepartmentRepository;
import com.audit.system.user.repository.RoleRepository;
import com.audit.system.user.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;

public abstract class AuditIntegrationFixture extends AbstractIntegrationTest {
    @Autowired protected AuditService audits;
    @Autowired protected ProcedureService procedures;
    @Autowired protected AuditFindingService findings;
    @Autowired protected UserRepository users;
    @Autowired protected DepartmentRepository departments;
    @Autowired private RoleRepository roles;

    protected User lead;
    protected User manager;
    protected User assignee;
    protected Long auditId;

    @BeforeEach
    void startAudit() {
        lead = user(RoleName.AUDITOR, "IT");
        manager = user(RoleName.MANAGER, "OPS");
        assignee = user(RoleName.AUDITEE, "FIN");
        auditId = createAudit(lead).id();
        audits.startAudit(auditId, auth(lead));
    }

    protected AuditResponse createAudit(User owner) {
        return audits.createAudit(new CreateAuditRequest("Payments", null, assignee.getDepartment().getId(),
                owner.getId(), 2026, LocalDate.now(), LocalDate.now().plusDays(1)));
    }

    protected ProcedureResponse procedure() {
        return procedures.createProcedure(auditId, new CreateProcedureRequest("P1", "Invoices", null, RiskLevel.HIGH),
                auth(lead));
    }

    protected ProcedureResponse verify(ProcedureResponse procedure, User verifier) {
        return procedures.verifyProcedure(procedure.id(), new VerifyProcedureRequest(null, procedure.version()), auth(verifier));
    }

    protected FindingResponse finding(Long procedureId) {
        return findings.createFinding(auditId, new CreateFindingRequest(procedureId, "F1", "Invoice",
                "Missing invoice", FindingSeverity.HIGH, null, null, null, assignee.getId()), auth(lead));
    }

    protected User user(RoleName role, String department) {
        return users.saveAndFlush(User.builder().email(UUID.randomUUID() + "@example.org")
                .firstName("Test").lastName("User").passwordHash("unused")
                .roles(Set.of(roles.findByName(role).orElseThrow()))
                .department(departments.findByCode(department).orElseThrow()).build());
    }

    protected Authentication auth(User user) {
        return UsernamePasswordAuthenticationToken.authenticated(user.getEmail(), null,
                List.of(new SimpleGrantedAuthority("ROLE_" + user.getRoles().iterator().next().getName())));
    }
}
