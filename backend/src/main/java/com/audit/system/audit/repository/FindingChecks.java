package com.audit.system.audit.repository;

public interface FindingChecks {
    boolean hasUnfinishedFindings(Long auditId);
}
