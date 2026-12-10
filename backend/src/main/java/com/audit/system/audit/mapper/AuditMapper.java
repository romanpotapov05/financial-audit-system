package com.audit.system.audit.mapper;

import com.audit.system.audit.dto.AuditResponse;
import com.audit.system.audit.dto.AuditSummaryResponse;
import com.audit.system.audit.entity.Audit;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(componentModel = "spring")
public interface AuditMapper {

    @Mapping(source = "department.id", target = "departmentId")
    @Mapping(source = "department.name", target = "departmentName")
    @Mapping(source = "leadAuditor.id", target = "leadAuditorId")
    @Mapping(source = "leadAuditor.email", target = "leadAuditorEmail")
    @Mapping(source = "approver.id", target = "approverId")
    @Mapping(source = "approver.email", target = "approverEmail")
    AuditResponse toResponse(Audit audit);

    @Mapping(source = "department.id", target = "departmentId")
    @Mapping(source = "department.name", target = "departmentName")
    @Mapping(source = "leadAuditor.id", target = "leadAuditorId")
    @Mapping(source = "leadAuditor.email", target = "leadAuditorEmail")
    AuditSummaryResponse toSummaryResponse(Audit audit);
}