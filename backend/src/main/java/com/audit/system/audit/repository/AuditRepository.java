package com.audit.system.audit.repository;

import com.audit.system.audit.entity.Audit;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import java.util.Optional;

public interface AuditRepository extends JpaRepository<Audit, Long>, JpaSpecificationExecutor<Audit> {

    boolean existsByReferenceCode(String referenceCode);

    long countByFiscalYear(Integer fiscalYear);

    @EntityGraph(attributePaths = {"department", "leadAuditor", "approver"})
    Optional<Audit> findWithDetailsById(Long id);

    @Override
    @EntityGraph(attributePaths = {"department", "leadAuditor", "approver"})
    Page<Audit> findAll(Specification<Audit> spec, Pageable pageable);
}