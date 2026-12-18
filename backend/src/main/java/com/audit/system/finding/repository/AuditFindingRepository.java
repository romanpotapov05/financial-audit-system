package com.audit.system.finding.repository;

import com.audit.system.finding.entity.AuditFinding;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface AuditFindingRepository extends JpaRepository<AuditFinding, Long> {
    Page<AuditFinding> findByAuditId(Long auditId, Pageable pageable);

    boolean existsByAuditIdAndReferenceCode(Long auditId, String referenceCode);

    boolean existsByAuditIdAndReferenceCodeAndIdNot(Long auditId, String referenceCode, Long id);

    List<AuditFinding> findByAuditId(Long auditId);
}
