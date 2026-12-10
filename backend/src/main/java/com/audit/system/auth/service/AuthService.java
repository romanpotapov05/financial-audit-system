package com.audit.system.auth.service;

import com.audit.system.auth.config.JwtProperties;
import com.audit.system.auth.dto.AuthResponse;
import com.audit.system.auth.dto.LoginRequest;
import com.audit.system.auth.dto.RegisterRequest;
import com.audit.system.common.exception.BusinessRuleViolationException;
import com.audit.system.user.entity.Department;
import com.audit.system.user.entity.Role;
import com.audit.system.user.entity.RoleName;
import com.audit.system.user.entity.User;
import com.audit.system.user.repository.DepartmentRepository;
import com.audit.system.user.repository.RoleRepository;
import com.audit.system.user.repository.UserRepository;
import jakarta.persistence.EntityNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class AuthService {
    private final AuthenticationManager authenticationManager;
    private final JwtService jwtService;
    private final JwtProperties jwtProperties;

    private final UserRepository userRepository;
    private final RoleRepository roleRepository;
    private final DepartmentRepository departmentRepository;
    private final PasswordEncoder passwordEncoder;

    public AuthResponse login(LoginRequest request) {
        String email = request.email().trim().toLowerCase();
        Authentication authentication = authenticationManager.authenticate(
                new UsernamePasswordAuthenticationToken(email, request.password())
        );
        return buildAuthResponse(authentication);
    }
    @Transactional
    public AuthResponse register(RegisterRequest request) {
        if (userRepository.existsByEmail(request.email())){
            throw new BusinessRuleViolationException("Email is already registered: " + request.email());
        }
        String email = request.email().trim().toLowerCase();
        Department department = departmentRepository.findById(request.departmentId()).orElseThrow(() -> new EntityNotFoundException("Department not found with id: " + request.departmentId()));
        Role defaultRole = roleRepository.findByName(RoleName.AUDITEE).orElseThrow(() -> new IllegalStateException("Default role AUDITEE not found"));
        User user = User.builder()
                .email(email)
                .passwordHash(passwordEncoder.encode(request.password()))
                .firstName(request.firstName())
                .lastName(request.lastName())
                .department(department)
                .roles(new HashSet<>(Set.of(defaultRole)))
                .build();
        userRepository.save(user);
        Authentication authentication = authenticationManager.authenticate(new UsernamePasswordAuthenticationToken(request.email(), request.password()));
        return buildAuthResponse(authentication);
    }
    private AuthResponse buildAuthResponse(Authentication authentication) {
        String token = jwtService.generateToken(authentication);
        List<String> roles = authentication.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .filter(authority -> authority.startsWith("ROLE_"))
                .map(role -> role.replace("ROLE_", ""))
                .toList();
        return new AuthResponse(token,
                "Bearer",
                jwtProperties.expirationMinutes() * 60,
                authentication.getName(),
                roles
        );
    }
}
