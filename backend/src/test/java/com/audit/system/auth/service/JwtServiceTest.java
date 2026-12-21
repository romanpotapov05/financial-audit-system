package com.audit.system.auth.service;

import com.audit.system.auth.config.JwtProperties;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;

import java.time.Duration;
import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class JwtServiceTest {

    @Mock
    private JwtProperties jwtProperties;

    @Mock
    private JwtEncoder jwtEncoder;

    @InjectMocks
    private JwtService jwtService;

    @Test
    void generateToken_whenValidAuthentication_returnsTokenWithExpectedClaims() {
        Authentication authentication = createAuth("auditor@test.audit", "ROLE_AUDITOR", "ROLE_MANAGER");
        when(jwtProperties.expirationMinutes()).thenReturn(60L);

        Jwt mockJwt = mock(Jwt.class);
        when(mockJwt.getTokenValue()).thenReturn("signed-jwt-token");
        when(jwtEncoder.encode(any(JwtEncoderParameters.class))).thenReturn(mockJwt);

        String generatedToken = jwtService.generateToken(authentication);

        assertThat(generatedToken).isEqualTo("signed-jwt-token");

        ArgumentCaptor<JwtEncoderParameters> captor = ArgumentCaptor.forClass(JwtEncoderParameters.class);
        verify(jwtEncoder).encode(captor.capture());

        JwtClaimsSet claims = captor.getValue().getClaims();
        assertThat(claims.getClaimAsString("iss")).isEqualTo("financial-audit-system");
        assertThat(claims.getSubject()).isEqualTo("auditor@test.audit");
        assertThat(claims.getClaimAsStringList("roles"))
                .containsExactlyInAnyOrder("AUDITOR", "MANAGER");
        assertThat(Duration.between(claims.getIssuedAt(), claims.getExpiresAt()))
                .isEqualTo(Duration.ofMinutes(60));
    }

    @Test
    void generateToken_whenAuthenticationHasNonRoleAuthorities_includesOnlyRolesWithoutPrefix() {
        Authentication authentication = createAuth("auditor@test.audit", "ROLE_AUDITOR", "FACTOR_PASSWORD", "SCOPE_read");
        when(jwtProperties.expirationMinutes()).thenReturn(60L);

        Jwt mockJwt = mock(Jwt.class);
        when(mockJwt.getTokenValue()).thenReturn("signed-jwt-token");
        when(jwtEncoder.encode(any(JwtEncoderParameters.class))).thenReturn(mockJwt);

        jwtService.generateToken(authentication);

        ArgumentCaptor<JwtEncoderParameters> captor = ArgumentCaptor.forClass(JwtEncoderParameters.class);
        verify(jwtEncoder).encode(captor.capture());

        JwtClaimsSet claims = captor.getValue().getClaims();
        assertThat(claims.getClaimAsStringList("roles")).containsExactly("AUDITOR");
    }

    @Test
    void roleNamesStripsOnlyTheLeadingPrefix() {
        Authentication auth = createAuth("user@example.org", "ROLE_ROLE_MANAGER", "SCOPE_ROLE_ADMIN");
        assertThat(JwtService.roleNames(auth.getAuthorities())).containsExactly("ROLE_MANAGER");
    }

    private Authentication createAuth(String email, String... authorities) {
        List<SimpleGrantedAuthority> grantedAuthorities = Arrays.stream(authorities)
                .map(SimpleGrantedAuthority::new)
                .toList();

        return new UsernamePasswordAuthenticationToken(email, null, grantedAuthorities);
    }
}