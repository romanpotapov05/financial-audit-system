package com.audit.system.procedure.repository;

import org.springframework.data.jpa.repository.Query;
import com.audit.system.procedure.entity.FinancialProcedure;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface FinancialProcedureRepository extends JpaRepository<FinancialProcedure, Long> {
    @EntityGraph(attributePaths = {"audit", "verifiedBy"})
    Page<FinancialProcedure> findByAuditId(Long auditId, Pageable pageable);

    @EntityGraph(attributePaths = {"audit", "verifiedBy"})
    Optional<FinancialProcedure> findWithDetailsById(Long id);

    boolean existsByAuditIdAndCodeIgnoreCase(Long auditId, String code);
    boolean existsByAuditIdAndCodeIgnoreCaseAndIdNot(Long auditId, String code, Long id);

    // Include earlier verifications even after unverify or reassignment.
    @Query(value = """
            select exists (select 1 from financial_procedures where audit_id = ?1 and verified_by_id = ?2
                           union all
                           select 1 from financial_procedures_aud where audit_id = ?1 and verified_by_id = ?2)
            """, nativeQuery = true)
    boolean hasVerifiedProcedure(Long auditId, Long userId);

    long countByAuditId(Long auditId);
    long countByAuditIdAndVerifiedTrue(Long auditId);
}
