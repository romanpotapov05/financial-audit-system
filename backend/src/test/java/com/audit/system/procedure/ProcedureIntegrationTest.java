package com.audit.system.procedure;

import com.audit.system.AuditIntegrationFixture;
import com.audit.system.auth.service.JwtService;
import com.audit.system.procedure.dto.UpdateProcedureRequest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@AutoConfigureMockMvc
class ProcedureIntegrationTest extends AuditIntegrationFixture {
    @Autowired MockMvc mvc;
    @Autowired JwtService jwt;

    private ResultActions verifyAsLead(Long id, String body) throws Exception {
        return mvc.perform(patch("/api/procedures/{id}/verify", id)
                .header("Authorization", "Bearer " + jwt.generateToken(auth(lead)))
                .contentType("application/json").content(body));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "{}", "{\"version\":null}", "{\"verifiedAmount\":12.34}"})
    void verificationRequiresVersion(String body) throws Exception {
        verifyAsLead(procedure().id(), body).andExpect(status().isBadRequest());
    }

    @Test
    void auditorMustReviewRenamedProcedureBeforeVerification() throws Exception {
        var original = procedure();
        var renamed = procedures.updateProcedure(original.id(), new UpdateProcedureRequest(original.code(),
                "Payroll", original.description(), original.riskLevel(), original.version()), auth(manager));
        assertThat(original.version()).isZero();
        assertThat(renamed.version()).isEqualTo(1);

        verifyAsLead(original.id(), "{\"version\":0}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.title").value("Optimistic Locking Conflict"));
        assertThat(procedures.getProcedureById(original.id(), auth(lead)).verified()).isFalse();
        verifyAsLead(original.id(), "{\"version\":1}").andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Payroll"))
                .andExpect(jsonPath("$.verified").value(true))
                .andExpect(jsonPath("$.version").value(2));
    }
}
