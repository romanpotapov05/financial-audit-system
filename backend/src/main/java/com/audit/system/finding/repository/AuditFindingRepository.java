package com.audit.system.finding.repository;

import com.audit.system.audit.repository.FindingChecks;
import com.audit.system.finding.entity.AuditFinding;
import com.audit.system.procedure.repository.ProcedureUsage;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

public interface AuditFindingRepository extends JpaRepository<AuditFinding, Long>, FindingChecks, ProcedureUsage {

    @EntityGraph(attributePaths = {
            "audit",
            "audit.department",
            "audit.leadAuditor",
            "procedure",
            "assignedTo",
            "closedBy"
    })
    Optional<AuditFinding> findWithDetailsById(Long id);

    @EntityGraph(attributePaths = {"audit", "procedure", "assignedTo", "closedBy"})
    Page<AuditFinding> findByAuditId(Long auditId, Pageable pageable);

    @EntityGraph(attributePaths = {"audit", "procedure", "assignedTo", "closedBy"})
    List<AuditFinding> findByAuditId(Long auditId);

    @EntityGraph(attributePaths = {"audit", "procedure", "assignedTo", "closedBy"})
    Page<AuditFinding> findByAssignedToIdAndAuditDepartmentId(Long assignedToId, Long departmentId, Pageable pageable);

    @Override
    @Query(value = """
            select exists (
                select 1 from audit_findings
                where audit_id = ?1 and (
                    status not in ('CLOSED', 'ACCEPTED_RISK')
                    or (status = 'ACCEPTED_RISK' and coalesce(risk_acceptance_reason, '') ~ '^[[:space:]]*$')
                )
            )
            """, nativeQuery = true)
    boolean hasUnfinishedFindings(Long auditId);

    boolean existsByAuditIdAndReferenceCodeIgnoreCase(Long auditId, String referenceCode);

    boolean existsByAuditIdAndReferenceCodeIgnoreCaseAndIdNot(Long auditId, String referenceCode, Long id);
}
