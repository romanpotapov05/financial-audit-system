package com.audit.system.user.mapper;

import com.audit.system.user.dto.DepartmentResponse;
import com.audit.system.user.entity.Department;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(componentModel = "spring")
public interface DepartmentMapper {
    DepartmentResponse toResponse(Department department);
}
