package com.audit.system.user.service;

import com.audit.system.common.exception.BusinessRuleViolationException;
import com.audit.system.user.dto.UpdateUserRequest;
import com.audit.system.user.dto.UpdateUserRolesRequest;
import com.audit.system.user.dto.UpdateUserStatusRequest;
import com.audit.system.user.dto.UserDirectoryEntry;
import com.audit.system.user.dto.UserResponse;
import com.audit.system.user.entity.Department;
import com.audit.system.user.entity.Role;
import com.audit.system.user.entity.RoleName;
import com.audit.system.user.entity.User;
import com.audit.system.user.mapper.UserMapper;
import com.audit.system.user.repository.DepartmentRepository;
import com.audit.system.user.repository.RoleRepository;
import com.audit.system.user.repository.UserRepository;
import com.audit.system.user.repository.UserSpecifications;
import jakarta.persistence.EntityNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class UserService {
    private final UserRepository userRepository;
    private final UserMapper userMapper;
    private final DepartmentRepository departmentRepository;
    private final RoleRepository roleRepository;

    @Transactional
    public UserResponse updateUser(Long id, UpdateUserRequest request) {
        User user = findForUpdate(id, request.version());

        user.setFirstName(request.firstName());
        user.setLastName(request.lastName());

        if (request.departmentId() != null) {
            Department department = departmentRepository.findById(request.departmentId())
                    .orElseThrow(() -> new EntityNotFoundException("Department not found with id: " + request.departmentId()));

            user.setDepartment(department);
        } else {
            user.setDepartment(null);
        }

        User saved = userRepository.saveAndFlush(user);

        return userMapper.toResponse(saved);
    }

    @Transactional
    public UserResponse updateUserRoles(Long id, UpdateUserRolesRequest request, Authentication auth) {
        User user = findForUpdate(id, request.version());

        if (user.getEmail().equalsIgnoreCase(auth.getName()) && !request.roles().contains(RoleName.ADMIN)) {
            throw new BusinessRuleViolationException("Admins cannot remove their own ADMIN role");
        }

        Set<Role> roles = new HashSet<>(roleRepository.findByNameIn(request.roles()));

        if (roles.size() != request.roles().size()) {
            throw new EntityNotFoundException("One or more requested roles were not found");
        }

        user.getRoles().clear();
        user.getRoles().addAll(roles);

        User saved = userRepository.saveAndFlush(user);

        return userMapper.toResponse(saved);
    }

    @Transactional
    public UserResponse updateUserStatus(Long id, UpdateUserStatusRequest request, Authentication auth) {
        User user = findForUpdate(id, request.version());

        if (user.getEmail().equalsIgnoreCase(auth.getName()) && Boolean.FALSE.equals(request.active())) {
            throw new BusinessRuleViolationException("Admins cannot deactivate their own account");
        }

        user.setActive(request.active());

        User saved = userRepository.saveAndFlush(user);

        return userMapper.toResponse(saved);
    }

    public Page<UserResponse> getUsers(Long departmentId, RoleName role, Boolean active, String search, Pageable pageable) {
        Specification<User> spec = UserSpecifications.withFilters(departmentId, role, active, search);

        return userRepository.findAll(spec, pageable)
                .map(userMapper::toResponse);
    }

    public List<UserDirectoryEntry> getDirectory() {
        return userRepository.findByActiveTrueOrderByLastNameAscFirstNameAscIdAsc().stream()
                .map(userMapper::toDirectoryEntry)
                .toList();
    }

    public UserResponse getUserById(Long id) {
        return userRepository.findWithDetailsById(id)
                .map(userMapper::toResponse)
                .orElseThrow(() -> new EntityNotFoundException("User not found with id: " + id));
    }

    public UserResponse getCurrentUser(Authentication auth) {
        return userRepository.findByEmail(auth.getName())
                .map(userMapper::toResponse)
                .orElseThrow(() -> new EntityNotFoundException("User not found with email: " + auth.getName()));
    }

    private User findForUpdate(Long id, Long version) {
        User user = userRepository.findWithDetailsById(id)
                .orElseThrow(() -> new EntityNotFoundException("User not found with id: " + id));
        if (!user.getVersion().equals(version)) {
            throw new ObjectOptimisticLockingFailureException(User.class, id);
        }
        return user;
    }
}
