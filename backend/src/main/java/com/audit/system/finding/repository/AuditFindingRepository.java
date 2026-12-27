package com.audit.system.finding.repository;

import java.util.Set;
import com.audit.system.finding.entity.FindingStatus;
import com.audit.system.finding.entity.AuditFinding;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface AuditFindingRepository extends JpaRepository<AuditFinding, Long> {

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

    boolean existsByProcedureId(Long procedureId);

    boolean existsByAuditIdAndStatusNotIn(Long auditId, Set<FindingStatus> statuses);

    boolean existsByAuditIdAndReferenceCodeIgnoreCase(Long auditId, String referenceCode);

    boolean existsByAuditIdAndReferenceCodeIgnoreCaseAndIdNot(Long auditId, String referenceCode, Long id);
}