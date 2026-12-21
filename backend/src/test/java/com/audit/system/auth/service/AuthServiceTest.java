package com.audit.system.auth.service;

import com.audit.system.auth.config.JwtProperties;
import com.audit.system.auth.dto.AuthResponse;
import com.audit.system.auth.dto.LoginRequest;
import com.audit.system.auth.dto.RegisterRequest;
import com.audit.system.common.exception.BusinessRuleViolationException;
import com.audit.system.user.entity.Role;
import com.audit.system.user.entity.RoleName;
import com.audit.system.user.entity.User;
import com.audit.system.user.mapper.UserMapper;
import com.audit.system.user.repository.RoleRepository;
import com.audit.system.user.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {
    private static final String EMAIL = "alice@example.org";
    private static final String INPUT = "\u2003ALICE@Example.org  ";
    private static final String PASSWORD = " password ";
    private final RegisterRequest registration = new RegisterRequest(INPUT, PASSWORD, "Alice", "Smith");

    @Mock AuthenticationManager manager;
    @Mock JwtService jwt;
    @Mock JwtProperties properties;
    @Mock UserRepository users;
    @Mock RoleRepository roles;
    @Mock PasswordEncoder passwords;
    @Mock UserMapper mapper;
    @InjectMocks AuthService service;

    @Test
    void registrationStoresInactiveAuditeeWithEncodedPassword() {
        Role role = new Role(1L, RoleName.AUDITEE);
        when(roles.findByName(RoleName.AUDITEE)).thenReturn(Optional.of(role));
        when(passwords.encode(PASSWORD)).thenReturn("hash");
        when(users.saveAndFlush(any(User.class))).thenAnswer(call -> call.getArgument(0));

        service.register(registration);

        verify(users).existsByEmailIgnoreCase(EMAIL);
        verify(mapper).toResponse(assertArg(user -> {
            assertThat(user.getEmail()).isEqualTo(EMAIL);
            assertThat(user.getPasswordHash()).isEqualTo("hash");
            assertThat(user.isActive()).isFalse();
            assertThat(user.getRoles()).containsExactly(role);
        }));
    }

    @Test
    void duplicateIsRejectedBeforeEncoding() {
        when(users.existsByEmailIgnoreCase(EMAIL)).thenReturn(true);
        assertThatThrownBy(() -> service.register(registration)).isInstanceOf(BusinessRuleViolationException.class);
        verifyNoInteractions(roles, passwords, mapper);
        verify(users, never()).saveAndFlush(any());
    }

    @Test
    void loginNormalizesOnlyEmailAndReportsExpiryInSeconds() {
        var authenticated = UsernamePasswordAuthenticationToken.authenticated(EMAIL, null,
                List.of(new SimpleGrantedAuthority("ROLE_MANAGER"), new SimpleGrantedAuthority("FACTOR_PASSWORD")));
        when(manager.authenticate(UsernamePasswordAuthenticationToken.unauthenticated(EMAIL, PASSWORD)))
                .thenReturn(authenticated);
        when(jwt.generateToken(authenticated)).thenReturn("token");
        when(properties.expirationMinutes()).thenReturn(15L);

        assertThat(service.login(new LoginRequest(INPUT, PASSWORD)))
                .isEqualTo(new AuthResponse("token", "Bearer", 900, EMAIL, List.of("MANAGER")));
    }

    @Test
    void disabledUserNeverReceivesToken() {
        when(manager.authenticate(any())).thenThrow(new DisabledException("Disabled"));
        assertThatThrownBy(() -> service.login(new LoginRequest(INPUT, PASSWORD))).isInstanceOf(DisabledException.class);
        verifyNoInteractions(jwt);
    }
}
