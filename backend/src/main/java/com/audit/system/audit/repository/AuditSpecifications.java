package com.audit.system.audit.repository;

import com.audit.system.audit.entity.Audit;
import com.audit.system.audit.entity.AuditStatus;
import org.springframework.data.jpa.domain.Specification;

public final class AuditSpecifications {

    private AuditSpecifications() {
    }

    public static Specification<Audit> withFilters(
            AuditStatus status,
            Integer fiscalYear,
            Long departmentId
    ) {
        return Specification.where(hasStatus(status))
                .and(hasFiscalYear(fiscalYear))
                .and(hasDepartmentId(departmentId));
    }

    private static Specification<Audit> hasStatus(AuditStatus status) {
        return (root, query, cb) ->
                status == null ? null : cb.equal(root.get("status"), status);
    }

    private static Specification<Audit> hasFiscalYear(Integer fiscalYear) {
        return (root, query, cb) ->
                fiscalYear == null ? null : cb.equal(root.get("fiscalYear"), fiscalYear);
    }

    private static Specification<Audit> hasDepartmentId(Long departmentId) {
        return (root, query, cb) ->
                departmentId == null ? null : cb.equal(root.get("department").get("id"), departmentId);
    }
}