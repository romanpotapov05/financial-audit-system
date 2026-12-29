package com.audit.system.report;

import com.audit.system.audit.entity.Audit;
import com.audit.system.audit.entity.AuditStatus;
import com.audit.system.audit.mapper.AuditMapper;
import com.audit.system.finding.entity.AuditFinding;
import com.audit.system.finding.entity.FindingSeverity;
import com.audit.system.finding.entity.FindingStatus;
import com.audit.system.finding.mapper.AuditFindingMapper;
import com.audit.system.procedure.entity.FinancialProcedure;
import com.audit.system.procedure.entity.RiskLevel;
import com.audit.system.procedure.mapper.FinancialProcedureMapper;
import com.audit.system.report.dto.ReportData;
import com.audit.system.report.service.ReportPdfRenderer;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;

class ReportPdfRendererTest {
    @Test
    void paginatesAllFindingsAndSeparatesAmountsWithoutLosingPrecision() throws Exception {
        var resolver = new ClassLoaderTemplateResolver();
        resolver.setPrefix("templates/");
        resolver.setSuffix(".html");
        resolver.setCharacterEncoding(StandardCharsets.UTF_8.name());
        var engine = new SpringTemplateEngine();
        engine.setTemplateResolver(resolver);
        var renderer = new ReportPdfRenderer(engine, "PLN");

        var audit = Audit.builder().referenceCode("AUD-2026-0010").title("Kontrola")
                .fiscalYear(2026).status(AuditStatus.COMPLETED).build();
        var procedureMapper = Mappers.getMapper(FinancialProcedureMapper.class);
        var findingMapper = Mappers.getMapper(AuditFindingMapper.class);
        var procedures = List.of(
                procedureMapper.toResponse(procedure("P1", true, new BigDecimal("98765432101234567.89"))),
                procedureMapper.toResponse(procedure("P2", true, null)),
                procedureMapper.toResponse(procedure("P3", false, BigDecimal.TEN)));
        var findings = IntStream.rangeClosed(1, 25).mapToObj(index -> {
            var finding = AuditFinding.builder().referenceCode("F-" + index).title("Kontrola kosztów")
                    .description("Przegląd\f dokumentacji").severity(FindingSeverity.HIGH).status(FindingStatus.CLOSED)
                    .financialImpact(index == 1 ? null : new BigDecimal("0.10")).build();
            return new ReportData.Finding(findingMapper.toResponse(finding), List.of());
        }).toList();
        var data = new ReportData(Mappers.getMapper(AuditMapper.class).toResponse(audit), procedures, findings);
        assertThat(data.sumVerified()).isEqualByComparingTo("98765432101234567.89");
        assertThat(data.sumImpact()).isEqualByComparingTo("2.40");

        byte[] pdf = renderer.render(data, "auditor@example.org", Instant.parse("2026-07-01T22:30:00Z"));
        try (PDDocument document = PDDocument.load(pdf)) {
            assertThat(document.getNumberOfPages()).isGreaterThan(1);
            String text = new PDFTextStripper().getText(document);
            assertThat(text).contains("98 765 432 101 234 567,89 PLN", "2,40 PLN", "F-25", "P3", "02.07.2026 00:30");
        }
    }

    private FinancialProcedure procedure(String code, boolean verified, BigDecimal amount) {
        return FinancialProcedure.builder().code(code).name("Płatności").riskLevel(RiskLevel.MEDIUM)
                .verified(verified).verifiedAmount(amount).build();
    }
}
