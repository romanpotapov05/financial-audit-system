package com.audit.system.audit;

import com.audit.system.AuditIntegrationFixture;
import com.audit.system.audit.dto.UpdateAuditRequest;
import com.audit.system.audit.entity.AuditStatus;
import com.audit.system.common.exception.BusinessRuleViolationException;
import com.audit.system.finding.dto.FindingResponse;
import com.audit.system.finding.dto.UpdateFindingStatusRequest;
import com.audit.system.finding.entity.FindingStatus;
import com.audit.system.finding.service.AuditEvidenceService;
import com.audit.system.procedure.dto.CreateProcedureRequest;
import com.audit.system.procedure.dto.UpdateProcedureRequest;
import com.audit.system.procedure.dto.VerifyProcedureRequest;
import com.audit.system.procedure.entity.RiskLevel;
import com.audit.system.user.entity.RoleName;
import com.audit.system.user.entity.User;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.math.BigDecimal;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.*;

class AuditWorkflowIntegrationTest extends AuditIntegrationFixture {
    @TempDir static Path root;
    @Autowired AuditEvidenceService evidence;
    @Autowired JdbcTemplate jdbc;

    @DynamicPropertySource
    static void storage(DynamicPropertyRegistry registry) {
        registry.add("app.storage.evidence-dir", root::toString);
    }

    private FindingResponse transition(FindingResponse finding, FindingStatus status, User actor) {
        String reason = status == FindingStatus.ACCEPTED_RISK ? "Low impact" : null;
        return findings.updateFindingStatus(finding.id(),
                new UpdateFindingStatusRequest(status, null, reason, finding.version()), auth(actor));
    }

    private void rejectsReview(String reason) {
        assertThatThrownBy(() -> audits.submitForReview(auditId, auth(lead)))
                .isInstanceOf(BusinessRuleViolationException.class).hasMessageContaining(reason);
        assertThat(audits.getAuditById(auditId, auth(lead)).status()).isEqualTo(AuditStatus.IN_PROGRESS);
    }

    @Test
    void completesAuditWithEvidenceAndRemediation() {
        rejectsReview("at least one");
        var p = procedure();
        rejectsReview("verified");
        var verified = procedures.verifyProcedure(p.id(), new VerifyProcedureRequest(new BigDecimal("125.40")), auth(lead));
        var edit = new UpdateProcedureRequest("P2", "Payroll", null, RiskLevel.LOW, verified.version());
        assertThatThrownBy(() -> procedures.updateProcedure(p.id(), edit, auth(lead)))
                .isInstanceOf(BusinessRuleViolationException.class).hasMessage("Unverify the procedure before editing");
        assertThat(procedures.getProcedureById(p.id(), auth(lead)).code()).isEqualTo("P1");

        var open = finding(p.id());
        rejectsReview("findings");
        var file = new MockMultipartFile("file", "invoice.pdf", "application/pdf", "%PDF-1.7\n%%EOF".getBytes());
        var proof = evidence.uploadEvidence(open.id(), file, "Invoice", auth(assignee));
        var active = transition(open, FindingStatus.IN_REMEDIATION, assignee);
        rejectsReview("findings");
        var resolved = transition(active, FindingStatus.RESOLVED, assignee);
        rejectsReview("findings");
        var closed = transition(resolved, FindingStatus.CLOSED, lead);
        assertThat(closed.closedById()).isEqualTo(lead.getId());
        assertThat(audits.submitForReview(auditId, auth(lead)).status()).isEqualTo(AuditStatus.REVIEW);
        var completed = audits.approveAudit(auditId, auth(manager));
        assertThat(completed.status()).isEqualTo(AuditStatus.COMPLETED);
        assertThat(completed.approverId()).isEqualTo(manager.getId());
        assertThat(audits.archiveAudit(auditId, auth(manager)).status()).isEqualTo(AuditStatus.ARCHIVED);
        assertThat(evidence.verifyIntegrity(proof.id(), auth(manager)).valid()).isTrue();
    }

    @Test
    void acceptedRiskWithoutProcedureAllowsReview() {
        procedures.verifyProcedure(procedure().id(), null, auth(lead));
        var open = finding(null);
        rejectsReview("findings");
        transition(open, FindingStatus.ACCEPTED_RISK, manager);
        assertThat(audits.submitForReview(auditId, auth(lead)).status()).isEqualTo(AuditStatus.REVIEW);
    }

    @Test
    void blankRiskReasonBlocksBothSubmissionAndApproval() {
        procedures.verifyProcedure(procedure().id(), null, auth(lead));
        var accepted = transition(finding(null), FindingStatus.ACCEPTED_RISK, manager);
        // PostgreSQL btrim removes spaces but leaves tabs and newlines.
        jdbc.update("update audit_findings set risk_acceptance_reason = ? where id = ?", "\t\n", accepted.id());
        rejectsReview("with a reason");

        jdbc.update("update audits set status = 'REVIEW' where id = ?", auditId);
        assertThatThrownBy(() -> audits.approveAudit(auditId, auth(manager)))
                .isInstanceOf(BusinessRuleViolationException.class).hasMessageContaining("with a reason");
        assertThat(audits.getAuditById(auditId, auth(manager)).status()).isEqualTo(AuditStatus.REVIEW);
    }

    @Test
    void rechecksReadinessForLegacyReview() {
        jdbc.update("update audits set status = 'REVIEW' where id = ?", auditId);
        assertThatThrownBy(() -> audits.approveAudit(auditId, auth(manager)))
                .isInstanceOf(BusinessRuleViolationException.class).hasMessageContaining("at least one");
    }

    @Test
    void formerLeadCannotApproveAfterAnotherAuditorReverifies() {
        var original = createAudit(manager);
        var started = audits.startAudit(original.id(), auth(manager));
        auditId = started.id();
        var p = procedures.createProcedure(auditId,
                new CreateProcedureRequest("P1", "Payments", null, RiskLevel.HIGH),
                auth(manager));
        procedures.verifyProcedure(p.id(), null, auth(manager));
        audits.submitForReview(auditId, auth(manager));
        assertThatThrownBy(() -> audits.approveAudit(auditId, auth(manager)))
                .isInstanceOf(BusinessRuleViolationException.class).hasMessageContaining("Lead auditor");

        var independent = user(RoleName.MANAGER, "OPS");
        var returned = audits.returnToInProgress(auditId, auth(independent));
        audits.updateAudit(auditId, new UpdateAuditRequest(started.title(), null, started.departmentId(), lead.getId(),
                started.fiscalYear(), started.plannedStartDate(), started.plannedEndDate(), returned.version()), auth(independent));
        procedures.unverifyProcedure(p.id(), auth(lead));
        procedures.verifyProcedure(p.id(), null, auth(lead));
        audits.submitForReview(auditId, auth(lead));
        assertThatThrownBy(() -> audits.approveAudit(auditId, auth(manager)))
                .isInstanceOf(BusinessRuleViolationException.class).hasMessageContaining("verifier");
        assertThat(audits.approveAudit(auditId, auth(independent)).status()).isEqualTo(AuditStatus.COMPLETED);
    }
}
