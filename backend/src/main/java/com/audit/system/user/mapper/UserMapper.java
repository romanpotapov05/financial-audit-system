package com.audit.system.user.mapper;

import com.audit.system.user.dto.UserDirectoryEntry;
import com.audit.system.user.dto.UserResponse;
import com.audit.system.user.entity.Role;
import com.audit.system.user.entity.RoleName;
import com.audit.system.user.entity.User;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

import java.util.Set;
import java.util.stream.Collectors;

@Mapper(componentModel = "spring")
public interface UserMapper {
    @Mapping(source = "department.id", target = "departmentId")
    @Mapping(source = "department.name", target = "departmentName")
    UserResponse toResponse(User user);

    @Mapping(source = "department.id", target = "departmentId")
    @Mapping(target = "fullName", expression = "java(user.getFirstName() + \" \" + user.getLastName())")
    UserDirectoryEntry toDirectoryEntry(User user);

    default Set<RoleName> extractRoleNames(Set<Role> roles) {
        return roles == null ? null : roles.stream().map(Role::getName).collect(Collectors.toSet());
    }
}
