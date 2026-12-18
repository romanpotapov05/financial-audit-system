package com.audit.system.finding.repository;

import com.audit.system.finding.entity.AuditEvidence;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface AuditEvidenceRepository extends JpaRepository<AuditEvidence, Long> {
    List<AuditEvidence> findByFindingIdOrderByCreatedAtDesc(Long findingId);

    boolean existsByFindingId(Long findingId);
}
