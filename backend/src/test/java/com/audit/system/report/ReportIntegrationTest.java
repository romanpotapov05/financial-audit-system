package com.audit.system.report;

import com.audit.system.AuditIntegrationFixture;
import com.audit.system.auth.service.JwtService;
import com.audit.system.common.exception.BusinessRuleViolationException;
import com.audit.system.finding.dto.CreateFindingRequest;
import com.audit.system.finding.dto.UpdateFindingStatusRequest;
import com.audit.system.finding.entity.FindingSeverity;
import com.audit.system.finding.entity.FindingStatus;
import com.audit.system.finding.service.AuditEvidenceService;
import com.audit.system.procedure.dto.VerifyProcedureRequest;
import com.audit.system.report.repository.AuditReportRepository;
import com.audit.system.report.service.AuditReportService;
import com.audit.system.user.entity.RoleName;
import com.audit.system.user.entity.User;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@AutoConfigureMockMvc
class ReportIntegrationTest extends AuditIntegrationFixture {
    private static final String URL = "/api/audits/{id}/report";
    @TempDir static Path root;
    @Autowired MockMvc mvc;
    @Autowired JwtService jwt;
    @Autowired AuditEvidenceService evidence;
    @Autowired AuditReportRepository reports;
    @Autowired AuditReportService service;
    @Autowired TransactionTemplate transactions;

    @DynamicPropertySource
    static void storage(DynamicPropertyRegistry registry) {
        registry.add("app.storage.report-dir", () -> root.resolve("reports").toString());
        registry.add("app.storage.evidence-dir", () -> root.resolve("evidence").toString());
    }

    private String token(User user) {
        return "Bearer " + jwt.generateToken(auth(user));
    }

    private void complete() {
        var p = procedure();
        procedures.verifyProcedure(p.id(), new VerifyProcedureRequest(new BigDecimal("125.40"), p.version()), auth(lead));
        var review = audits.submitForReview(auditId, auth(lead));
        audits.approveAudit(auditId, review.version(), auth(manager));
    }

    @Test
    void exportsOnceWithStandaloneFindingAndEvidenceAndKeepsOriginalAfterArchiving() throws Exception {
        LocalDate dueDate = LocalDate.now().plusDays(2);
        var finding = findings.createFinding(auditId, new CreateFindingRequest(null, "F1", "Płatność",
                "Zażółć gęślą jaźń <test> & kontrola", FindingSeverity.HIGH, new BigDecimal("12.34"),
                "Przegląd faktur", dueDate, assignee.getId()), auth(lead));
        var file = new MockMultipartFile("file", "załącznik.pdf", "application/pdf", "%PDF-1.7\n%%EOF".getBytes());
        var proof = evidence.uploadEvidence(finding.id(), file, "Faktura", auth(lead));
        findings.updateFindingStatus(finding.id(), new UpdateFindingStatusRequest(FindingStatus.ACCEPTED_RISK,
                "Przegląd faktur", "Koszt naprawy przewyższa stratę", finding.version()), auth(manager));
        complete();
        mvc.perform(get(URL + ".pdf", auditId).header("Authorization", token(manager)))
                .andExpect(status().isNotFound());
        assertThat(reports.existsByAuditId(auditId)).isFalse();

        mvc.perform(post(URL, auditId).header("Authorization", token(lead)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.auditId").value(auditId))
                .andExpect(jsonPath("$.generatedByEmail").value(lead.getEmail()))
                .andExpect(jsonPath("$.generatedAt").isNotEmpty())
                .andExpect(jsonPath("$.storagePath").doesNotExist());
        var report = reports.findByAuditId(auditId).orElseThrow();
        mvc.perform(post(URL, auditId).header("Authorization", token(manager))).andExpect(status().isConflict());
        mvc.perform(get(URL, auditId).header("Authorization", token(manager)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.sha256Checksum").value(report.getSha256Checksum()));
        byte[] pdf = mvc.perform(get(URL + ".pdf", auditId).header("Authorization", token(manager)))
                .andExpect(status().isOk()).andExpect(content().contentType(MediaType.APPLICATION_PDF))
                .andExpect(header().string("Content-Disposition", containsString(report.getFileName())))
                .andReturn().getResponse().getContentAsByteArray();
        assertThat((long) pdf.length).isEqualTo(report.getFileSize());
        try (PDDocument document = PDDocument.load(pdf)) {
            String text = new PDFTextStripper().getText(document);
            String generatedAt = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm")
                    .withZone(ZoneId.of("Europe/Warsaw")).format(report.getGeneratedAt());
            assertThat(text.lines()).anyMatch(line -> line.contains("Do użytku wewnętrznego") && line.contains(generatedAt));
            assertThat(text).contains("Wygenerowano " + generatedAt,
                    "Termin " + dueDate.format(DateTimeFormatter.ofPattern("dd.MM.yyyy")));
            assertThat(text).contains("Payments", "Invoices", "125,40 PLN", "12,34 PLN",
                    "Bez powiązanej procedury", "Zażółć gęślą jaźń <test> & kontrola", "Przegląd faktur",
                    "Koszt naprawy przewyższa stratę", "załącznik.pdf", proof.sha256Checksum());
        }
        audits.archiveAudit(auditId, auth(manager));
        mvc.perform(get(URL + ".pdf", auditId).header("Authorization", token(user(RoleName.ADMIN, "IT"))))
                .andExpect(status().isOk()).andExpect(content().bytes(pdf));
        mvc.perform(get(URL + "/verify", auditId).header("Authorization", token(lead)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.valid").value(true));
    }

    @Test
    void generatesReportWithoutFindingsOrVerifiedAmount() throws Exception {
        verify(procedure(), lead);
        var review = audits.submitForReview(auditId, auth(lead));
        audits.approveAudit(auditId, review.version(), auth(manager));
        service.generateReport(auditId, auth(lead));
        var download = service.downloadReport(auditId, auth(manager));
        try (PDDocument document = PDDocument.load(download.resource().getInputStream())) {
            assertThat(new PDFTextStripper().getText(document)).contains("Invoices", "Zweryfikowana kwota —",
                    "0,00 PLN", "Nie stwierdzono niezgodności.");
        }
    }

    @Test
    @Transactional
    void freezesDepartmentNameAtGeneration() throws Exception {
        complete();
        var department = departments.findById(assignee.getDepartment().getId()).orElseThrow();
        department.setName("Finance at generation");
        departments.flush();
        service.generateReport(auditId, auth(manager));
        department.setName("Finance after generation");
        departments.flush();

        var download = service.downloadReport(auditId, auth(lead));
        try (PDDocument document = PDDocument.load(download.resource().getInputStream())) {
            assertThat(new PDFTextStripper().getText(document))
                    .contains("Finance at generation").doesNotContain("Finance after generation");
        }
    }

    @Test
    void deniesUnauthenticatedAuditeesAndUnfinishedAudits() throws Exception {
        mvc.perform(post(URL, auditId)).andExpect(status().isUnauthorized());
        mvc.perform(post(URL, auditId).header("Authorization", token(assignee))).andExpect(status().isForbidden());
        for (String path : new String[]{URL, URL + ".pdf", URL + "/verify"}) {
            mvc.perform(get(path, auditId).header("Authorization", token(assignee))).andExpect(status().isForbidden());
        }
        mvc.perform(post(URL, auditId).header("Authorization", token(lead))).andExpect(status().isConflict());
        mvc.perform(post(URL, -1).header("Authorization", token(lead))).andExpect(status().isNotFound());
        assertThat(reports.existsByAuditId(auditId)).isFalse();
    }

    @Test
    void detectsTamperingAndNeverRecreatesMissingFiles() throws Exception {
        complete();
        audits.archiveAudit(auditId, auth(manager));
        mvc.perform(get(URL + "/verify", auditId).header("Authorization", token(manager)))
                .andExpect(status().isNotFound());
        service.generateReport(auditId, auth(manager));
        var report = reports.findByAuditId(auditId).orElseThrow();
        Path path = root.resolve("reports").resolve(report.getStoragePath());
        byte[] changed = Files.readAllBytes(path);
        changed[0] ^= 1;
        Files.write(path, changed);
        mvc.perform(get(URL + "/verify", auditId).header("Authorization", token(manager)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.valid").value(false));
        mvc.perform(get(URL + ".pdf", auditId).header("Authorization", token(manager)))
                .andExpect(status().isConflict());
        Files.delete(path);
        mvc.perform(get(URL + "/verify", auditId).header("Authorization", token(manager)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.valid").value(false))
                .andExpect(jsonPath("$.expectedSha256").value(report.getSha256Checksum()))
                .andExpect(jsonPath("$.actualSha256").value(nullValue()));
        mvc.perform(get(URL + ".pdf", auditId).header("Authorization", token(manager)))
                .andExpect(status().isNotFound());
        mvc.perform(post(URL, auditId).header("Authorization", token(manager))).andExpect(status().isConflict());
        assertThat(path).doesNotExist();
    }

    @Test
    void reportsEmptyFileChecksumAndBlocksDownload() throws Exception {
        complete();
        service.generateReport(auditId, auth(manager));
        var report = reports.findByAuditId(auditId).orElseThrow();
        Files.write(root.resolve("reports").resolve(report.getStoragePath()), new byte[0]);

        mvc.perform(get(URL + "/verify", auditId).header("Authorization", token(manager)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.valid").value(false))
                .andExpect(jsonPath("$.expectedSha256").value(report.getSha256Checksum()))
                .andExpect(jsonPath("$.actualSha256").value(
                        "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855"));
        mvc.perform(get(URL + ".pdf", auditId).header("Authorization", token(manager)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("Report integrity check failed"));
    }

    @Test
    void rollbackRemovesGeneratedFile() {
        complete();
        Path path = transactions.execute(status -> {
            service.generateReport(auditId, auth(lead));
            var stored = reports.findByAuditId(auditId).orElseThrow();
            Path file = root.resolve("reports").resolve(stored.getStoragePath());
            assertThat(file).isRegularFile();
            status.setRollbackOnly();
            return file;
        });
        assertThat(path).doesNotExist();
        assertThat(reports.existsByAuditId(auditId)).isFalse();
    }

    @Test
    void onlyOneConcurrentExportSucceeds() throws Exception {
        complete();
        var start = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var first = pool.submit(() -> tryExport(start, lead));
            var second = pool.submit(() -> tryExport(start, manager));
            start.countDown();
            assertThat(java.util.List.of(first.get(30, TimeUnit.SECONDS), second.get(30, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(true, false);
        }
        assertThat(service.verifyIntegrity(auditId, auth(lead)).valid()).isTrue();
    }

    private boolean tryExport(CountDownLatch start, User user) throws InterruptedException {
        start.await();
        try {
            service.generateReport(auditId, auth(user));
            return true;
        } catch (BusinessRuleViolationException ex) {
            assertThat(ex).hasMessageContaining("already exists");
            return false;
        }
    }
}
