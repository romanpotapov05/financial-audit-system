package com.audit.system.common.config;

import com.audit.system.auth.dto.RegisterRequest;
import com.audit.system.user.entity.Role;
import com.audit.system.user.entity.RoleName;
import com.audit.system.user.entity.User;
import com.audit.system.user.repository.RoleRepository;
import com.audit.system.user.repository.UserRepository;
import jakarta.validation.Validator;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.Set;

@Component
@Profile("!test")
@ConditionalOnProperty(name = "app.bootstrap.enabled", havingValue = "true")
public class DataInitializer implements ApplicationRunner {
    private final UserRepository users;
    private final RoleRepository roles;
    private final PasswordEncoder encoder;
    private final Validator validator;
    private final RegisterRequest admin;

    public DataInitializer(UserRepository users, RoleRepository roles, PasswordEncoder encoder, Validator validator,
                           @Value("${app.bootstrap.email}") String email,
                           @Value("${app.bootstrap.password}") String password) {
        this.users = users;
        this.roles = roles;
        this.encoder = encoder;
        this.validator = validator;
        this.admin = new RegisterRequest(email, password, "System", "Administrator");
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (users.existsByRoles_Name(RoleName.ADMIN)) {
            return;
        }
        if (!validator.validate(admin).isEmpty()) {
            throw new IllegalStateException("Configure bootstrap email and password (8+ characters, max 72 bytes)");
        }
        if (users.existsByEmailIgnoreCase(admin.email())) {
            throw new IllegalStateException("Bootstrap email is already in use");
        }
        Role adminRole = roles.findByName(RoleName.ADMIN).orElseThrow();
        users.save(User.builder()
                .email(admin.email())
                .passwordHash(encoder.encode(admin.password()))
                .firstName(admin.firstName())
                .lastName(admin.lastName())
                .roles(Set.of(adminRole))
                .active(true)
                .build());
    }
}
