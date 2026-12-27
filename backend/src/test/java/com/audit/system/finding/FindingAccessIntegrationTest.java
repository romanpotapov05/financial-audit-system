package com.audit.system.finding;

import com.audit.system.AuditIntegrationFixture;
import com.audit.system.auth.service.JwtService;
import com.audit.system.finding.entity.FindingStatus;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@AutoConfigureMockMvc
class FindingAccessIntegrationTest extends AuditIntegrationFixture {
    @Autowired MockMvc mvc;
    @Autowired JwtService jwt;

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
