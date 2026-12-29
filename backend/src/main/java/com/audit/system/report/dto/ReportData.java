package com.audit.system.report.dto;

import com.audit.system.audit.dto.AuditResponse;
import com.audit.system.finding.dto.EvidenceResponse;
import com.audit.system.finding.dto.FindingResponse;
import com.audit.system.procedure.dto.ProcedureResponse;

import java.math.BigDecimal;
import java.util.List;
import java.util.Objects;

public record ReportData(
        AuditResponse audit,
        List<ProcedureResponse> procedures,
        List<Finding> findings
) {
    public BigDecimal sumVerified() {
        return procedures.stream()
                .filter(p -> Boolean.TRUE.equals(p.verified()))
                .map(ProcedureResponse::verifiedAmount)
                .filter(Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    public BigDecimal sumImpact() {
        return findings.stream()
                .map(f -> f.details().financialImpact())
                .filter(Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    public record Finding(FindingResponse details, List<EvidenceResponse> evidence) {
    }
}
