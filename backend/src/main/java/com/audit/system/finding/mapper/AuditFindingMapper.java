package com.audit.system.finding.mapper;

import com.audit.system.finding.dto.FindingResponse;
import com.audit.system.finding.entity.AuditFinding;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(componentModel = "spring")
public interface AuditFindingMapper {

    @Mapping(source = "audit.id", target = "auditId")
    @Mapping(source = "procedure.id", target = "procedureId")
    @Mapping(source = "procedure.code", target = "procedureCode")
    @Mapping(source = "assignedTo.id", target = "assignedToId")
    @Mapping(source = "assignedTo.email", target = "assignedToEmail")
    @Mapping(source = "closedBy.id", target = "closedById")
    @Mapping(source = "closedBy.email", target = "closedByEmail")
    FindingResponse toResponse(AuditFinding finding);
}