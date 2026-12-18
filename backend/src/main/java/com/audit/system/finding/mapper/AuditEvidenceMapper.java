package com.audit.system.finding.mapper;

import com.audit.system.finding.dto.EvidenceResponse;
import com.audit.system.finding.entity.AuditEvidence;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(componentModel = "spring")
public interface AuditEvidenceMapper {

    @Mapping(source = "finding.id", target = "findingId")
    @Mapping(source = "uploadedBy.id", target = "uploadedById")
    @Mapping(source = "uploadedBy.email", target = "uploadedByEmail")
    EvidenceResponse toResponse(AuditEvidence evidence);
}