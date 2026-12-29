package com.audit.system.finding.repository;

import com.audit.system.finding.entity.AuditEvidence;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface AuditEvidenceRepository extends JpaRepository<AuditEvidence, Long> {
    @EntityGraph(attributePaths = "finding.audit.department")
    Optional<AuditEvidence> findWithDetailsById(Long id);

    @EntityGraph(attributePaths = "uploadedBy")
    List<AuditEvidence> findByFindingIdOrderByCreatedAtDesc(Long findingId);

    @EntityGraph(attributePaths = { "finding", "uploadedBy" })
    List<AuditEvidence> findByFindingAuditIdOrderByCreatedAtAsc(Long auditId);

    boolean existsByFindingId(Long findingId);
}
