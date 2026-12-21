package com.audit.system.auth.service;

import com.audit.system.user.entity.Role;
import com.audit.system.user.entity.RoleName;
import com.audit.system.user.entity.User;
import com.audit.system.user.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UsernameNotFoundException;

import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CustomUserDetailsServiceTest {
    @InjectMocks
    private CustomUserDetailsService customUserDetailsService;
    @Mock
    private UserRepository userRepository;

    @Test
    void loadUserByUsername_whenActiveUserExists_returnsEnabledUserDetailsWithRoleAuthorities() {
        String email = "test@test.mail";
        User user = createUser(email, RoleName.AUDITOR, true);

        when(userRepository.findByEmailIgnoreCase(email)).thenReturn(Optional.of(user));

        UserDetails result = customUserDetailsService.loadUserByUsername(email);

        assertThat(result.getUsername()).isEqualTo(user.getEmail());
        assertThat(result.getPassword()).isEqualTo(user.getPasswordHash());
        assertThat(result.isEnabled()).isTrue();
        assertThat(result.getAuthorities()).extracting(GrantedAuthority::getAuthority).containsExactlyInAnyOrder("ROLE_AUDITOR");
    }

    @Test
    void loadUserByUsername_whenUserIsInactive_returnsDisabledUserDetails() {
        String email = "test@test.mail";
        User user = createUser(email, RoleName.AUDITEE, false);

        when(userRepository.findByEmailIgnoreCase(email)).thenReturn(Optional.of(user));

        UserDetails result = customUserDetailsService.loadUserByUsername(email);

        assertThat(result.getUsername()).isEqualTo(user.getEmail());
        assertThat(result.getPassword()).isEqualTo(user.getPasswordHash());
        assertThat(result.isEnabled()).isFalse();
        assertThat(result.getAuthorities()).extracting(GrantedAuthority::getAuthority).containsExactlyInAnyOrder("ROLE_AUDITEE");
    }
    @Test
    void loadUserByUsername_whenUserDoesNotExist_throwsUsernameNotFoundException() {
        String email = "test_2@test.mail";

        when(userRepository.findByEmailIgnoreCase(email)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> customUserDetailsService.loadUserByUsername(email))
                .isInstanceOf(UsernameNotFoundException.class)
                .hasMessageContaining("User not found with email: " + email);
    }

    @Test
    void returnsAllRolesAssignedInDatabase() {
        User user = createUser("admin@example.org", RoleName.ADMIN, true);
        user.setRoles(Set.of(new Role(1L, RoleName.ADMIN), new Role(2L, RoleName.MANAGER)));
        when(userRepository.findByEmailIgnoreCase(user.getEmail())).thenReturn(Optional.of(user));

        assertThat(customUserDetailsService.loadUserByUsername(user.getEmail()).getAuthorities())
                .extracting(GrantedAuthority::getAuthority).containsExactlyInAnyOrder("ROLE_ADMIN", "ROLE_MANAGER");
    }

    private User createUser(String email, RoleName roleName, boolean isActive) {
        Role role = new Role();
        role.setName(roleName);

        return User.builder()
                .passwordHash("12345678")
                .active(isActive)
                .roles(Set.of(role))
                .email(email)
                .build();
    }
}