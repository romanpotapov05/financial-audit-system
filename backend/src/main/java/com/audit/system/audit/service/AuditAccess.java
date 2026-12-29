package com.audit.system.audit.service;

import com.audit.system.audit.entity.Audit;
import com.audit.system.common.exception.BusinessRuleViolationException;
import com.audit.system.user.entity.Department;
import com.audit.system.user.entity.Role;
import com.audit.system.user.entity.RoleName;
import com.audit.system.user.entity.User;
import com.audit.system.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;

import java.util.Set;
import java.util.stream.Collectors;

@Component
@RequiredArgsConstructor
public class AuditAccess {
    private final UserRepository userRepository;

    public User activeUser(Authentication auth) {
        return userRepository.findByEmail(auth.getName())
                .filter(User::isActive)
                .orElseThrow(() -> new AccessDeniedException("User account is deactivated or missing"));
    }

    public boolean hasRole(Authentication auth, RoleName role) {
        String authority = "ROLE_" + role.name();
        return auth.getAuthorities().stream().anyMatch(a -> authority.equals(a.getAuthority()));
    }

    public boolean hasRole(User user, RoleName role) {
        return user.getRoles().stream().anyMatch(r -> r.getName() == role);
    }

    public Set<RoleName> currentRoles(User user, Authentication auth) {
        return user.getRoles().stream().map(Role::getName)
                .filter(role -> hasRole(auth, role))
                .collect(Collectors.toSet());
    }

    public boolean isManagerOrAdmin(Authentication auth) {
        return hasRole(auth, RoleName.ADMIN) || hasRole(auth, RoleName.MANAGER);
    }

    public boolean isAuditeeOnly(Authentication auth) {
        return !isManagerOrAdmin(auth) && !hasRole(auth, RoleName.AUDITOR);
    }

    public boolean isLeadAuditor(Audit audit, Authentication auth) {
        return audit.getLeadAuditor() != null && audit.getLeadAuditor().getEmail().equalsIgnoreCase(auth.getName());
    }

    public boolean sameDepartment(User user, Department department) {
        return user.getDepartment() != null && user.getDepartment().getId().equals(department.getId());
    }

    public void assertIndependentLead(User lead, Department department) {
        if (sameDepartment(lead, department)) {
            throw new BusinessRuleViolationException("Lead auditor cannot audit their own department (SoD violation)");
        }
    }

    public void assertCanModify(Audit audit, Authentication auth) {
        boolean lead = isLeadAuditor(audit, auth);
        if (!isManagerOrAdmin(auth) && !(lead && hasRole(auth, RoleName.AUDITOR))) {
            throw new AccessDeniedException("Only ADMIN, MANAGER, or the assigned lead auditor can modify audit data");
        }
        if (lead) {
            assertIndependentLead(audit.getLeadAuditor(), audit.getDepartment());
        }
    }

    public void assertCanRead(Audit audit, Authentication auth) {
        if (isAuditeeOnly(auth)) {
            assertSameDepartment(activeUser(auth), audit);
        }
    }

    public void assertSameDepartment(User user, Audit audit) {
        if (!sameDepartment(user, audit.getDepartment())) {
            throw new AccessDeniedException("Auditee cannot access audits of another department");
        }
    }
}
