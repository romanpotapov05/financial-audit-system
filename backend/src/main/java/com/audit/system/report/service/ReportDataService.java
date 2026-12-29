package com.audit.system.report.service;

import com.audit.system.audit.entity.Audit;
import com.audit.system.audit.mapper.AuditMapper;
import com.audit.system.finding.dto.EvidenceResponse;
import com.audit.system.finding.entity.AuditFinding;
import com.audit.system.finding.mapper.AuditEvidenceMapper;
import com.audit.system.finding.mapper.AuditFindingMapper;
import com.audit.system.finding.repository.AuditEvidenceRepository;
import com.audit.system.finding.repository.AuditFindingRepository;
import com.audit.system.procedure.mapper.FinancialProcedureMapper;
import com.audit.system.procedure.repository.FinancialProcedureRepository;
import com.audit.system.report.dto.ReportData;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;

import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
class ReportDataService {
    private final FinancialProcedureRepository procedureRepository;
    private final AuditFindingRepository findingRepository;
    private final AuditEvidenceRepository evidenceRepository;
    private final AuditMapper auditMapper;
    private final FinancialProcedureMapper procedureMapper;
    private final AuditFindingMapper findingMapper;
    private final AuditEvidenceMapper evidenceMapper;

    ReportData collect(Audit audit) {
        Long auditId = audit.getId();
        var procedures = procedureRepository.findByAuditId(auditId, Pageable.unpaged(Sort.by("code")))
                .stream().map(procedureMapper::toResponse).toList();

        // Findings may belong to the audit directly, without a procedure.
        var findings = findingRepository.findByAuditId(auditId);
        if (findings.isEmpty()) {
            return new ReportData(auditMapper.toResponse(audit), procedures, List.of());
        }
        var evidence = evidenceRepository.findByFindingAuditIdOrderByCreatedAtAsc(auditId).stream()
                .map(evidenceMapper::toResponse)
                .collect(Collectors.groupingBy(EvidenceResponse::findingId));

        var entries = findings.stream()
                .sorted(Comparator.comparing(AuditFinding::getReferenceCode))
                .map(f -> new ReportData.Finding(findingMapper.toResponse(f), evidence.getOrDefault(f.getId(), List.of())))
                .toList();
        return new ReportData(auditMapper.toResponse(audit), procedures, entries);
    }
}
