package com.audit.system.procedure.mapper;

import com.audit.system.procedure.dto.ProcedureResponse;
import com.audit.system.procedure.entity.FinancialProcedure;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(componentModel = "spring")
public interface FinancialProcedureMapper {
    @Mapping(source = "audit.id", target = "auditId")
    @Mapping(source = "audit.referenceCode", target = "auditReferenceCode")
    @Mapping(source = "verifiedBy.id", target = "verifiedById")
    @Mapping(source = "verifiedBy.email", target = "verifiedByEmail")
    @Mapping(source = "verifiedBy.firstName", target = "verifiedByFirstName")
    @Mapping(source = "verifiedBy.lastName", target = "verifiedByLastName")
    ProcedureResponse toResponse(FinancialProcedure procedure);
}
