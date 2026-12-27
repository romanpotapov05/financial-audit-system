package com.audit.system.audit.repository;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import com.audit.system.audit.entity.Audit;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import java.util.Optional;

public interface AuditRepository extends JpaRepository<Audit, Long>, JpaSpecificationExecutor<Audit> {

    @Query(value = """
            insert into audit_reference_counters (fiscal_year, last_number) values (?1, 1)
            on conflict (fiscal_year) do update set last_number = audit_reference_counters.last_number + 1
            returning last_number
            """, nativeQuery = true)
    long nextReferenceNumber(Integer fiscalYear);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Audit> findForUpdateById(Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from Audit a where a.id = (select p.audit.id from FinancialProcedure p where p.id = ?1)")
    Optional<Audit> lockByProcedureId(Long procedureId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from Audit a where a.id = (select f.audit.id from AuditFinding f where f.id = ?1)")
    Optional<Audit> lockByFindingId(Long findingId);

    @EntityGraph(attributePaths = {"department", "leadAuditor", "approver"})
    Optional<Audit> findWithDetailsById(Long id);

    @Override
    @EntityGraph(attributePaths = {"department", "leadAuditor", "approver"})
    Page<Audit> findAll(Specification<Audit> spec, Pageable pageable);
}