package com.audit.system.report.service;

import com.audit.system.report.dto.ReportData;
import com.openhtmltopdf.outputdevice.helper.BaseRendererBuilder.FontStyle;
import com.openhtmltopdf.pdfboxout.PdfRendererBuilder;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import org.thymeleaf.context.Context;
import org.thymeleaf.spring6.SpringTemplateEngine;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.time.Instant;
import java.util.Locale;
import java.util.Map;

@Component
public class ReportPdfRenderer {
    static final String TEMPLATE_VERSION = "1.0";

    private final SpringTemplateEngine templates;
    private final String currency;

    public ReportPdfRenderer(SpringTemplateEngine templates, @Value("${app.currency:PLN}") String currency) {
        this.templates = templates;
        this.currency = currency;
    }

    public byte[] render(ReportData report, String generatedBy, Instant generatedAt) {
        Context context = new Context(Locale.forLanguageTag("pl-PL"));
        context.setVariable("report", report);
        context.setVariable("audit", report.audit());
        context.setVariable("currency", currency);
        context.setVariable("generatedBy", generatedBy);
        context.setVariable("generatedAt", generatedAt);
        context.setVariable("version", TEMPLATE_VERSION);
        context.setVariable("levels", Map.of("LOW", "niskie", "MEDIUM", "średnie", "HIGH", "wysokie", "CRITICAL", "krytyczne"));
        context.setVariable("severity", Map.of("LOW", "niska", "MEDIUM", "średnia", "HIGH", "wysoka", "CRITICAL", "krytyczna"));
        context.setVariable("statuses", Map.of("OPEN", "Otwarta", "IN_REMEDIATION", "W trakcie naprawy",
                "RESOLVED", "Rozwiązana", "CLOSED", "Zamknięta", "ACCEPTED_RISK", "Ryzyko zaakceptowane"));

        try (var output = new ByteArrayOutputStream()) {
            // Free-text descriptions can contain control characters forbidden in XML 1.0.
            String html = templates.process("report/audit", context)
                    .replaceAll("[\\x00-\\x08\\x0B\\x0C\\x0E-\\x1F\\uFFFE\\uFFFF]", " ");
            PdfRendererBuilder builder = new PdfRendererBuilder();
            builder.useFont(() -> font("DejaVuSans.ttf"), "DejaVu Sans", 400, FontStyle.NORMAL, true);
            builder.useFont(() -> font("DejaVuSans-Bold.ttf"), "DejaVu Sans", 700, FontStyle.NORMAL, true);
            builder.withHtmlContent(html, null);
            builder.toStream(output);
            builder.run();
            return output.toByteArray();
        } catch (Exception ex) {
            throw new ReportRenderingException(ex);
        }
    }

    private InputStream font(String name) {
        try {
            return new ClassPathResource("report/fonts/" + name).getInputStream();
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }

    public static class ReportRenderingException extends RuntimeException {
        public ReportRenderingException(Throwable cause) {
            super("Failed to render audit report", cause);
        }
    }
}
