package com.audit.system.finding;

import com.audit.system.AuditIntegrationFixture;
import com.audit.system.auth.service.JwtService;
import com.audit.system.common.exception.BusinessRuleViolationException;
import com.audit.system.finding.dto.FindingResponse;
import com.audit.system.finding.dto.UpdateFindingStatusRequest;
import com.audit.system.finding.entity.FindingStatus;
import com.audit.system.user.entity.RoleName;
import com.audit.system.user.entity.User;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.util.HashSet;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@AutoConfigureMockMvc
class FindingAccessIntegrationTest extends AuditIntegrationFixture {
    @Autowired MockMvc mvc;
    @Autowired JwtService jwt;

    @Test
    void assignedAfterRoleChange() throws Exception {
        var finding = finding(null);
        var originalAuth = auth(assignee);
        assignee.setRoles(new HashSet<>(lead.getRoles()));
        users.saveAndFlush(assignee);
        var request = new UpdateFindingStatusRequest(FindingStatus.IN_REMEDIATION, null, null, finding.version());
        assertThatThrownBy(() -> findings.updateFindingStatus(finding.id(), request, originalAuth))
                .isInstanceOf(BusinessRuleViolationException.class).hasMessageContaining("AUDITEE");
        String bearer = "Bearer " + jwt.generateToken(auth(assignee));
        mvc.perform(patch("/api/findings/{id}/status", finding.id()).header("Authorization", bearer)
                        .contentType("application/json")
                        .content("""
                                {"status":"IN_REMEDIATION","version":%d}
                                """.formatted(finding.version())))
                .andExpect(status().isConflict());
        mvc.perform(get("/api/findings/my").header("Authorization", bearer))
                .andExpect(status().isOk()).andExpect(jsonPath("$.content").isEmpty());
        assertThat(findings.getFindingById(finding.id(), auth(lead)).status()).isEqualTo(FindingStatus.OPEN);
    }

    private FindingResponse resolveFinding() {
        var open = finding(null);
        var active = findings.updateFindingStatus(open.id(),
                new UpdateFindingStatusRequest(FindingStatus.IN_REMEDIATION, null, null, open.version()), auth(assignee));
        return findings.updateFindingStatus(open.id(),
                new UpdateFindingStatusRequest(FindingStatus.RESOLVED, null, null, active.version()), auth(assignee));
    }

    private ResultActions reassign(FindingResponse finding, User actor, Long replacementId, String title) throws Exception {
        return mvc.perform(put("/api/findings/{id}", finding.id())
                .header("Authorization", "Bearer " + jwt.generateToken(auth(actor)))
                .contentType("application/json")
                .content("""
                        {"referenceCode":"F1","title":"%s","description":"Missing invoice","severity":"HIGH",
                         "assignedToId":%s,"version":%d}
                        """.formatted(title, replacementId, finding.version())));
    }

    @ParameterizedTest
    @CsvSource({"ADMIN,true", "MANAGER,false", "AUDITOR,true"})
    void canReassignAndReturnAfterAssigneeLosesAccess(RoleName role, boolean disabled) throws Exception {
        var resolved = resolveFinding();
        if (disabled) {
            assignee.setActive(false);
        } else {
            assignee.setRoles(new HashSet<>(lead.getRoles()));
        }
        users.saveAndFlush(assignee);

        User actor = role == RoleName.AUDITOR ? lead : user(role, "OPS");
        var request = new UpdateFindingStatusRequest(FindingStatus.IN_REMEDIATION, null, null, resolved.version());
        assertThatThrownBy(() -> findings.updateFindingStatus(resolved.id(), request, auth(actor)))
                .isInstanceOf(BusinessRuleViolationException.class).hasMessageContaining(disabled ? "active" : "AUDITEE");

        User replacement = user(RoleName.AUDITEE, "FIN");
        reassign(resolved, actor, replacement.getId(), resolved.title())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("RESOLVED"))
                .andExpect(jsonPath("$.assignedToId").value(replacement.getId()))
                .andExpect(jsonPath("$.version").value(resolved.version() + 1));
        var reassigned = findings.getFindingById(resolved.id(), auth(actor));
        var returned = findings.updateFindingStatus(resolved.id(),
                new UpdateFindingStatusRequest(FindingStatus.IN_REMEDIATION, null, null, reassigned.version()), auth(actor));
        assertThat(returned.status()).isEqualTo(FindingStatus.IN_REMEDIATION);
        var fixed = findings.updateFindingStatus(resolved.id(),
                new UpdateFindingStatusRequest(FindingStatus.RESOLVED, null, null, returned.version()), auth(replacement));
        assertThat(fixed.status()).isEqualTo(FindingStatus.RESOLVED);
    }

    @Test
    void resolvedFindingOnlyAllowsAnEligibleReplacementByAnEditor() throws Exception {
        var resolved = findings.getFindingById(resolveFinding().id(), auth(manager));
        var candidate = user(RoleName.AUDITEE, "FIN");
        var otherAuditor = user(RoleName.AUDITOR, "FIN");
        reassign(resolved, otherAuditor, candidate.getId(), resolved.title()).andExpect(status().isForbidden());
        reassign(resolved, manager, candidate.getId(), "Changed").andExpect(status().isConflict());
        reassign(resolved, manager, null, resolved.title()).andExpect(status().isConflict());
        reassign(resolved, manager, otherAuditor.getId(), resolved.title()).andExpect(status().isConflict());
        reassign(resolved, manager, user(RoleName.AUDITEE, "OPS").getId(), resolved.title())
                .andExpect(status().isConflict());
        candidate.setActive(false);
        users.saveAndFlush(candidate);
        reassign(resolved, manager, candidate.getId(), resolved.title()).andExpect(status().isConflict());
        assertThat(findings.getFindingById(resolved.id(), auth(manager))).isEqualTo(resolved);
    }

    @Test
    void disabledAssigneeCannotResolveFinding() {
        var open = finding(null);
        var active = findings.updateFindingStatus(open.id(),
                new UpdateFindingStatusRequest(FindingStatus.IN_REMEDIATION, null, null, open.version()), auth(assignee));
        assignee.setActive(false);
        users.saveAndFlush(assignee);
        var request = new UpdateFindingStatusRequest(FindingStatus.RESOLVED, null, null, active.version());
        assertThatThrownBy(() -> findings.updateFindingStatus(open.id(), request, auth(assignee)))
                .isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void riskAcceptanceRequiresReasonAsInDiagram04() throws Exception {
        var open = finding(null);
        String bearer = "Bearer " + jwt.generateToken(auth(manager));
        String url = "/api/findings/" + open.id() + "/status";
        for (String reason : new String[]{"null", "\"   \""}) {
            mvc.perform(patch(url).header("Authorization", bearer).contentType("application/json")
                            .content("""
                                    {"status":"ACCEPTED_RISK","remediationPlan":"Plan","riskAcceptanceReason":%s,"version":0}
                                    """.formatted(reason)))
                    .andExpect(status().isConflict());
        }
        var active = findings.updateFindingStatus(open.id(),
                new UpdateFindingStatusRequest(FindingStatus.IN_REMEDIATION, "Plan", null, open.version()), auth(assignee));
        mvc.perform(patch(url).header("Authorization", bearer).contentType("application/json")
                        .content("""
                                {"status":"ACCEPTED_RISK","riskAcceptanceReason":" Low impact ","version":%d}
                                """.formatted(active.version())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.riskAcceptanceReason").value("Low impact"))
                .andExpect(jsonPath("$.remediationPlan").value("Plan"))
                .andExpect(jsonPath("$.closedById").value(manager.getId()));
        assertThat(findings.getFindingById(open.id(), auth(lead)).riskAcceptanceReason()).isEqualTo("Low impact");
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = "OPS")
    void existingTokenCannotAccessFormerAssignments(String newDepartment) throws Exception {
        var finding = finding(null);
        String bearer = "Bearer " + jwt.generateToken(auth(assignee));
        mvc.perform(get("/api/findings/my").header("Authorization", bearer))
                .andExpect(status().isOk()).andExpect(jsonPath("$.content[0].id").value(finding.id()));

        assignee.setDepartment(newDepartment == null ? null : departments.findByCode(newDepartment).orElseThrow());
        users.saveAndFlush(assignee);

        mvc.perform(get("/api/findings/my").header("Authorization", bearer))
                .andExpect(status().isOk()).andExpect(jsonPath("$.content").isEmpty())
                .andExpect(jsonPath("$.totalElements").value(0));
        mvc.perform(get("/api/findings/{id}", finding.id()).header("Authorization", bearer))
                .andExpect(status().isForbidden());
        mvc.perform(patch("/api/findings/{id}/status", finding.id()).header("Authorization", bearer)
                        .contentType("application/json")
                        .content("""
                                {"status":"IN_REMEDIATION","version":%d}
                                """.formatted(finding.version())))
                .andExpect(status().isForbidden());
        assertThat(findings.getFindingById(finding.id(), auth(lead)).status()).isEqualTo(FindingStatus.OPEN);
    }
}
