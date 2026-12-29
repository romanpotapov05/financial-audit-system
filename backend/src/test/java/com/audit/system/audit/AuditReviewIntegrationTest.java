package com.audit.system.audit;

import com.audit.system.AuditIntegrationFixture;
import com.audit.system.audit.dto.UpdateAuditRequest;
import com.audit.system.audit.entity.AuditStatus;
import com.audit.system.auth.service.JwtService;
import com.audit.system.user.entity.RoleName;
import com.audit.system.user.entity.User;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@AutoConfigureMockMvc
class AuditReviewIntegrationTest extends AuditIntegrationFixture {
    @Autowired MockMvc mvc;
    @Autowired JwtService jwt;

    private String token(User user) {
        return "Bearer " + jwt.generateToken(auth(user));
    }

    private ResultActions decision(String action, User reviewer, Long version) throws Exception {
        return mvc.perform(post("/api/audits/{id}/{action}", auditId, action)
                .header("Authorization", token(reviewer)).contentType("application/json")
                .content("{\"version\":" + version + "}"));
    }

    @Test
    void formerLeadWithoutPersonalVerification() throws Exception {
        auditId = createAudit(manager).id();
        var started = audits.startAudit(auditId, auth(manager));
        var independent = user(RoleName.MANAGER, "OPS");
        audits.updateAudit(auditId, new UpdateAuditRequest(started.title(), null, started.departmentId(), lead.getId(),
                started.fiscalYear(), started.plannedStartDate(), started.plannedEndDate(), started.version()),
                auth(independent));
        verify(procedure(), lead);
        var review = audits.submitForReview(auditId, auth(lead));

        decision("approve", manager, review.version()).andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value(containsString("Former lead auditor")));
        assertThat(audits.getAuditById(auditId, auth(manager)).status()).isEqualTo(AuditStatus.REVIEW);
        decision("approve", independent, review.version()).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED"))
                .andExpect(jsonPath("$.approverId").value(independent.getId()));
    }

    @Test
    void leadTransferredIntoAuditedDepartment() throws Exception {
        verify(procedure(), lead);
        String bearer = token(lead);
        lead.setDepartment(assignee.getDepartment());
        users.saveAndFlush(lead);

        mvc.perform(post("/api/audits/{id}/submit-review", auditId).header("Authorization", bearer))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.detail").value(containsString("own department")));
        assertThat(audits.getAuditById(auditId, auth(manager)).status()).isEqualTo(AuditStatus.IN_PROGRESS);
    }

    @Test
    void staleReviewAction() throws Exception {
        var procedure = verify(procedure(), lead);
        var original = audits.submitForReview(auditId, auth(lead));
        decision("return", manager, original.version()).andExpect(status().isOk());
        var unverified = procedures.unverifyProcedure(procedure.id(), auth(lead));
        verify(unverified, lead);
        var revised = audits.submitForReview(auditId, auth(lead));

        decision("return", manager, original.version()).andExpect(status().isConflict());
        decision("approve", manager, original.version()).andExpect(status().isConflict());
        assertThat(audits.getAuditById(auditId, auth(manager)).status()).isEqualTo(AuditStatus.REVIEW);
        decision("approve", manager, revised.version()).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"approve", "return"})
    void reviewActionRequiresVersion(String action) throws Exception {
        for (String body : new String[]{"", "{}", "{\"version\":null}"}) {
            mvc.perform(post("/api/audits/{id}/{action}", auditId, action)
                            .header("Authorization", token(manager)).contentType("application/json").content(body))
                    .andExpect(status().isBadRequest());
        }
    }
}
