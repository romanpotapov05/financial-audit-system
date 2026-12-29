package com.audit.system.user.service;

import com.audit.system.common.exception.BusinessRuleViolationException;
import com.audit.system.user.dto.CreateDepartmentRequest;
import com.audit.system.user.dto.DepartmentResponse;
import com.audit.system.user.dto.UpdateDepartmentRequest;
import com.audit.system.user.entity.Department;
import com.audit.system.user.mapper.DepartmentMapper;
import com.audit.system.user.repository.DepartmentRepository;
import jakarta.persistence.EntityNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Sort;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Locale;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class DepartmentService {
    private final DepartmentRepository departmentRepository;
    private final DepartmentMapper departmentMapper;

    @Transactional
    public DepartmentResponse createDepartment(CreateDepartmentRequest request) {
        String normalizedCode = request.code().trim().toUpperCase(Locale.ROOT);

        if (departmentRepository.existsByCode(normalizedCode)) {
            throw new BusinessRuleViolationException("Department with code " + normalizedCode + " already exists");
        }

        Department department = Department.builder()
                .name(request.name())
                .code(normalizedCode)
                .costCenter(request.costCenter())
                .build();

        Department saved = departmentRepository.save(department);

        return departmentMapper.toResponse(saved);
    }

    @Transactional
    public DepartmentResponse updateDepartment(Long id, UpdateDepartmentRequest request) {
        String normalizedCode = request.code().trim().toUpperCase(Locale.ROOT);

        Department department = departmentRepository.findById(id)
                .orElseThrow(() -> new EntityNotFoundException("Department with id " + id + " not found"));
        if (!department.getVersion().equals(request.version())) {
            throw new ObjectOptimisticLockingFailureException(Department.class, id);
        }

        if (departmentRepository.existsByCodeAndIdNot(normalizedCode, id)) {
            throw new BusinessRuleViolationException("Department code " + normalizedCode + " already exists");
        }

        department.setCode(normalizedCode);
        department.setName(request.name());
        department.setCostCenter(request.costCenter());

        Department saved = departmentRepository.saveAndFlush(department);

        return departmentMapper.toResponse(saved);
    }

    public List<DepartmentResponse> getDepartments() {
        return departmentRepository.findAll(Sort.by(Sort.Direction.ASC, "name"))
                .stream()
                .map(departmentMapper::toResponse)
                .toList();
    }

    public DepartmentResponse getDepartmentById(Long id) {
        return departmentRepository.findById(id)
                .map(departmentMapper::toResponse)
                .orElseThrow(() -> new EntityNotFoundException("Department not found with id: " + id));
    }
}
