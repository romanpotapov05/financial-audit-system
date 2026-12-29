package com.audit.system.report.repository;

import com.audit.system.report.entity.AuditReport;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface AuditReportRepository extends JpaRepository<AuditReport, Long> {

    @EntityGraph(attributePaths = {"audit", "audit.department", "generatedBy"})
    Optional<AuditReport> findByAuditId(Long auditId);

    boolean existsByAuditId(Long auditId);
}
