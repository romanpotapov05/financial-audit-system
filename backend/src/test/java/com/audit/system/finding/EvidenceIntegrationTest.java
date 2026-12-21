package com.audit.system.finding;

import com.audit.system.AbstractIntegrationTest;
import com.audit.system.audit.entity.Audit;
import com.audit.system.audit.entity.AuditStatus;
import com.audit.system.audit.repository.AuditRepository;
import com.audit.system.auth.service.JwtService;
import com.audit.system.finding.entity.AuditEvidence;
import com.audit.system.finding.entity.AuditFinding;
import com.audit.system.finding.entity.FindingSeverity;
import com.audit.system.finding.entity.FindingStatus;
import com.audit.system.finding.repository.AuditEvidenceRepository;
import com.audit.system.finding.repository.AuditFindingRepository;
import com.audit.system.finding.service.AuditEvidenceService;
import com.audit.system.user.entity.RoleName;
import com.audit.system.user.entity.User;
import com.audit.system.user.repository.DepartmentRepository;
import com.audit.system.user.repository.RoleRepository;
import com.audit.system.user.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@AutoConfigureMockMvc
class EvidenceIntegrationTest extends AbstractIntegrationTest {
    @TempDir static Path root;
    @DynamicPropertySource
    static void storage(DynamicPropertyRegistry registry) {
        registry.add("app.storage.evidence-dir", root::toString);
    }

    @Autowired MockMvc mvc;
    @Autowired JwtService jwt;
    @Autowired AuditRepository audits;
    @Autowired AuditFindingRepository findings;
    @Autowired AuditEvidenceRepository evidence;
    @Autowired UserRepository users;
    @Autowired DepartmentRepository departments;
    @Autowired RoleRepository roles;
    @Autowired TransactionTemplate transactions;
    @Autowired AuditEvidenceService service;
    @Autowired JdbcTemplate jdbc;

    private final MockMultipartFile file = new MockMultipartFile(
            "file", "../załącznik.pdf", "application/pdf", "%PDF-1.7\n%%EOF".getBytes());
    private User lead;
    private User assigned;
    private AuditFinding finding;
    private String url;

    @BeforeEach
    void prepare() {
        lead = user(RoleName.AUDITOR, "IT");
        assigned = user(RoleName.AUDITEE, "FIN");
        Audit audit = audits.saveAndFlush(Audit.builder().referenceCode(UUID.randomUUID().toString().substring(0, 12))
                .title("Payments").fiscalYear(2026).department(assigned.getDepartment()).leadAuditor(lead)
                .plannedStartDate(LocalDate.now()).plannedEndDate(LocalDate.now().plusDays(1))
                .status(AuditStatus.IN_PROGRESS).build());
        finding = findings.saveAndFlush(AuditFinding.builder().audit(audit).referenceCode("F1")
                .title("Invoice").description("Missing invoice").assignedTo(assigned).severity(FindingSeverity.HIGH).build());
        url = "/api/findings/" + finding.getId() + "/evidence";
    }

    private User user(RoleName role, String department) {
        return users.saveAndFlush(User.builder().email(UUID.randomUUID() + "@example.org")
                .firstName("Test").lastName("User").passwordHash("unused")
                .roles(Set.of(roles.findByName(role).orElseThrow()))
                .department(departments.findByCode(department).orElseThrow()).build());
    }

    private UsernamePasswordAuthenticationToken auth(User user) {
        return UsernamePasswordAuthenticationToken.authenticated(user.getEmail(), null,
                List.of(new SimpleGrantedAuthority("ROLE_" + user.getRoles().iterator().next().getName())));
    }

    private String token(User user) {
        return "Bearer " + jwt.generateToken(auth(user));
    }

    private ResultActions upload(User user) throws Exception {
        return mvc.perform(multipart(url).file(file).param("description", "  Invoice  ")
                .header("Authorization", token(user)));
    }

    private AuditEvidence stored() {
        return evidence.findByFindingIdOrderByCreatedAtDesc(finding.getId()).getFirst();
    }

    @Test
    void uploadListVerifyDownloadAndDetectChanges() throws Exception {
        upload(assigned).andExpect(status().isCreated()).andExpect(jsonPath("$.storagePath").doesNotExist())
                .andExpect(jsonPath("$.fileName").value("załącznik.pdf"))
                .andExpect(jsonPath("$.description").value("Invoice"));
        AuditEvidence saved = stored();
        assertThat(jdbc.queryForObject("select count(*) from audit_evidences_aud where id=?", Long.class,
                saved.getId())).isEqualTo(1);
        String bearer = token(lead);
        String item = "/api/evidence/" + saved.getId();
        mvc.perform(get(url).header("Authorization", bearer)).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].uploadedByEmail").value(assigned.getEmail()));
        mvc.perform(get(item + "/verify").header("Authorization", bearer))
                .andExpect(status().isOk()).andExpect(jsonPath("$.valid").value(true));
        mvc.perform(get(item + "/download").header("Authorization", bearer))
                .andExpect(status().isOk()).andExpect(content().bytes(file.getBytes()))
                .andExpect(header().exists("Content-Disposition")).andExpect(content().contentType("application/pdf"));
        Path path = root.resolve(saved.getStoragePath());
        Files.writeString(path, "%PDF-1.6\n%%EOF");
        mvc.perform(get(item + "/verify").header("Authorization", bearer))
                .andExpect(status().isOk()).andExpect(jsonPath("$.valid").value(false));
        mvc.perform(get(item + "/download").header("Authorization", bearer)).andExpect(status().isConflict());
        Files.delete(path);
        mvc.perform(get(item + "/download").header("Authorization", bearer)).andExpect(status().isNotFound());
    }

    @Test
    void enforcesDepartmentAssignmentAndRevocation() throws Exception {
        mvc.perform(get(url)).andExpect(status().isUnauthorized());
        upload(lead).andExpect(status().isCreated());
        upload(user(RoleName.AUDITOR, "IT")).andExpect(status().isForbidden());
        User colleague = user(RoleName.AUDITEE, "FIN");
        upload(colleague).andExpect(status().isForbidden());
        mvc.perform(get(url).header("Authorization", token(colleague))).andExpect(status().isOk());
        String outsider = token(user(RoleName.AUDITEE, "OPS"));
        String item = "/api/evidence/" + stored().getId();
        for (String endpoint : List.of(url, item + "/download", item + "/verify")) {
            mvc.perform(get(endpoint).header("Authorization", outsider)).andExpect(status().isForbidden());
        }
        String stale = token(lead);
        lead.setRoles(Set.of());
        users.saveAndFlush(lead);
        mvc.perform(get(url).header("Authorization", stale)).andExpect(status().isUnauthorized());
        assigned.setActive(false);
        users.saveAndFlush(assigned);
        upload(assigned).andExpect(status().isUnauthorized());
    }

    @Test
    void transferRemovesAssignedAuditeeAccessEvenWithExistingToken() throws Exception {
        String bearer = token(assigned);
        assigned.setDepartment(departments.findByCode("OPS").orElseThrow());
        users.saveAndFlush(assigned);
        mvc.perform(multipart(url).file(file).header("Authorization", bearer)).andExpect(status().isForbidden());
        mvc.perform(get(url).header("Authorization", bearer)).andExpect(status().isForbidden());
    }

    @Test
    void validatesDescriptionBeforeStoringFile() throws Exception {
        String bearer = token(user(RoleName.MANAGER, "IT"));
        mvc.perform(multipart(url).file(file).param("description", "a".repeat(501))
                .header("Authorization", bearer)).andExpect(status().isConflict());
        assertThat(evidence.existsByFindingId(finding.getId())).isFalse();
        mvc.perform(multipart(url).file(file).param("description", "a".repeat(500))
                .header("Authorization", bearer)).andExpect(status().isCreated());
    }

    @Test
    void rejectsFinalizedFindingAndAuditUnderReview() throws Exception {
        Audit audit = finding.getAudit();
        audit.setStatus(AuditStatus.REVIEW);
        audit = audits.saveAndFlush(audit);
        upload(lead).andExpect(status().isConflict());
        audit.setStatus(AuditStatus.IN_PROGRESS);
        audits.saveAndFlush(audit);
        finding.setStatus(FindingStatus.CLOSED);
        finding.setClosedBy(lead);
        finding.setClosedAt(Instant.now());
        findings.saveAndFlush(finding);
        upload(user(RoleName.ADMIN, "IT")).andExpect(status().isConflict());
        assertThat(evidence.existsByFindingId(finding.getId())).isFalse();
    }

    @Test
    void rollbackAfterFlushRemovesFileAndMetadata() {
        Path path = transactions.execute(status -> {
            service.uploadEvidence(finding.getId(), file, null, auth(assigned));
            Path created = root.resolve(stored().getStoragePath());
            assertThat(created).exists();
            status.setRollbackOnly();
            return created;
        });
        assertThat(path).doesNotExist();
        assertThat(evidence.existsByFindingId(finding.getId())).isFalse();
    }
}
