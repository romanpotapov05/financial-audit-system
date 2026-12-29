package com.audit.system.report.mapper;

import com.audit.system.report.dto.ReportResponse;
import com.audit.system.report.entity.AuditReport;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(componentModel = "spring")
public interface AuditReportMapper {
    @Mapping(source = "audit.id", target = "auditId")
    @Mapping(source = "generatedBy.id", target = "generatedById")
    @Mapping(source = "generatedBy.email", target = "generatedByEmail")
    ReportResponse toResponse(AuditReport report);
}
