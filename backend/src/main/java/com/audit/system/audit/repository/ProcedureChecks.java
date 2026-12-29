package com.audit.system.audit.repository;

public interface ProcedureChecks {
    long countByAuditId(Long auditId);

    long countByAuditIdAndVerifiedTrue(Long auditId);

    boolean hasVerifiedProcedure(Long auditId, Long userId);
}
