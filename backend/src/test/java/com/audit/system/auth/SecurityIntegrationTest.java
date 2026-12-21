package com.audit.system.auth;

import com.audit.system.AbstractIntegrationTest;
import com.audit.system.auth.service.JwtService;
import com.audit.system.common.config.DataInitializer;
import com.audit.system.user.entity.RoleName;
import com.audit.system.user.entity.User;
import com.audit.system.user.repository.RoleRepository;
import com.audit.system.user.repository.UserRepository;
import jakarta.persistence.EntityManager;
import jakarta.validation.Validator;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@AutoConfigureMockMvc
@Transactional
class SecurityIntegrationTest extends AbstractIntegrationTest {
    private static final String EMAIL = "alice@example.org";
    private static final String PASSWORD = "password123";
    private static final String ME = "/api/auth/me";
    private static final String ORIGIN = "http://localhost:4200";

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper mapper;
    @Autowired UserRepository users;
    @Autowired RoleRepository roles;
    @Autowired JwtEncoder encoder;
    @Autowired PasswordEncoder passwords;
    @Autowired EntityManager em;
    @Autowired Validator validator;

    @Test
    void registrationRequiresActivationBeforeLogin() throws Exception {
        register("  ALIce@Example.org  ").andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNumber())
                .andExpect(jsonPath("$.email").value(EMAIL))
                .andExpect(jsonPath("$.active").value(false))
                .andExpect(jsonPath("$.roles").value(contains("AUDITEE")))
                .andExpect(jsonPath("$.passwordHash").doesNotExist());
        login(EMAIL, "wrong-password").andExpect(status().isUnauthorized());
        login(EMAIL, PASSWORD).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.accessToken").doesNotExist());
        activate();
        String token = token();
        request(ME, token).andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(EMAIL))
                .andExpect(jsonPath("$.roles").value(contains("AUDITEE")))
                .andExpect(header().string("Access-Control-Expose-Headers", "Content-Disposition"));
    }

    @Test
    void duplicateEmailIgnoresCase() throws Exception {
        register(EMAIL).andExpect(status().isCreated());
        register("Alice@EXAMPLE.org").andExpect(status().isConflict());
    }

    @Test
    void wrongPasswordAndUnknownEmailHaveSameResponse() throws Exception {
        createActiveUser();
        for (String email : List.of(EMAIL, "missing@example.org")) {
            login(email, "wrong-password").andExpect(status().isUnauthorized())
                    .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                    .andExpect(jsonPath("$.detail").value("Invalid email or password."));
        }
    }

    @Test
    void missingBrokenAndTamperedTokensAreRejected() throws Exception {
        unauthorized(mvc.perform(get(ME)));
        unauthorized(request(ME, "broken"));
        createActiveUser();
        String token = token();
        int start = token.lastIndexOf('.') + 1;
        String forged = token.substring(0, start) + (token.charAt(start) == 'A' ? 'B' : 'A')
                + token.substring(start + 1);
        unauthorized(request(ME, forged));
    }

    @Test
    void expirationIsRequiredAndEnforcedWithoutGracePeriod() throws Exception {
        createActiveUser();
        JwtClaimsSet.Builder claims = JwtClaimsSet.builder().issuer(JwtService.ISSUER)
                .subject(EMAIL).issuedAt(Instant.now().minusSeconds(120)).claim("roles", List.of("AUDITEE"));
        unauthorized(request(ME, signed(claims.build())));
        unauthorized(request(ME, signed(claims.expiresAt(Instant.now().minusSeconds(1)).build())));
    }

    @Test
    void newRoleIsEffectiveImmediatelyAndRevocationInvalidatesEntireToken() throws Exception {
        User user = createActiveUser();
        String original = token();
        request("/api/users", original).andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.title").value("Forbidden"))
                .andExpect(jsonPath("$.timestamp").exists());
        user.getRoles().add(roles.findByName(RoleName.ADMIN).orElseThrow());
        users.flush();
        request("/api/users", original).andExpect(status().isOk());
        String elevated = token();
        user.getRoles().removeIf(role -> role.getName() == RoleName.ADMIN);
        users.flush();
        em.clear();
        unauthorized(request("/api/users", elevated));
        unauthorized(request(ME, elevated));
    }

    @Test
    void disablingOrDeletingUserInvalidatesExistingToken() throws Exception {
        User user = createActiveUser();
        String token = token();
        request("/api/users/me", token).andExpect(status().isOk());
        user.setActive(false);
        users.flush();
        em.clear();
        unauthorized(request("/api/users/me", token));
        users.deleteById(user.getId());
        users.flush();
        em.clear();
        unauthorized(request(ME, token));
    }

    @Test
    void preflightAllowsAngularWithAuthorization() throws Exception {
        mvc.perform(options("/api/users").header("Origin", ORIGIN)
                        .header("Access-Control-Request-Method", "PATCH")
                        .header("Access-Control-Request-Headers", "Authorization, Content-Type"))
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Origin", ORIGIN))
                .andExpect(header().string("Access-Control-Allow-Methods", containsString("PATCH")))
                .andExpect(header().string("Access-Control-Allow-Headers", containsString("Authorization")));
    }

    @Test
    void bootstrapCreatesOnlyFirstAdminWithEncodedPassword() throws Exception {
        new DataInitializer(users, roles, passwords, validator, EMAIL, PASSWORD).run(null);
        new DataInitializer(users, roles, passwords, validator, "second@example.org", PASSWORD).run(null);
        users.flush();
        em.clear();
        assertThat(users.existsByEmailIgnoreCase("second@example.org")).isFalse();
        User admin = users.findByEmail(EMAIL).orElseThrow();
        assertThat(admin.getPasswordHash()).isNotEqualTo(PASSWORD);
        request("/api/users", token()).andExpect(status().isOk());
    }

    @Test
    void bootstrapRejectsInvalidCredentialsAndNeverPromotesRegisteredUser() throws Exception {
        for (String password : List.of("short", "я".repeat(37))) {
            assertThatThrownBy(() -> new DataInitializer(users, roles, passwords, validator, EMAIL, password).run(null))
                    .isInstanceOf(IllegalStateException.class);
        }
        assertThatThrownBy(() -> new DataInitializer(users, roles, passwords, validator, "invalid", PASSWORD).run(null))
                .isInstanceOf(IllegalStateException.class);
        register(EMAIL).andExpect(status().isCreated());
        assertThatThrownBy(() -> new DataInitializer(users, roles, passwords, validator, EMAIL, PASSWORD).run(null))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("already in use");
        assertThat(users.existsByRoles_Name(RoleName.ADMIN)).isFalse();
    }

    private ResultActions register(String email) throws Exception {
        return mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                .content(mapper.writeValueAsString(Map.of("email", email, "password", PASSWORD,
                        "firstName", "Alice", "lastName", "Smith"))));
    }

    private ResultActions login(String email, String password) throws Exception {
        return mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content(mapper.writeValueAsString(Map.of("email", email, "password", password))));
    }

    private User createActiveUser() throws Exception {
        register(EMAIL).andExpect(status().isCreated());
        return activate();
    }

    private User activate() {
        User user = users.findByEmail(EMAIL).orElseThrow();
        user.setActive(true);
        users.flush();
        return user;
    }

    private String token() throws Exception {
        String body = login("  ALICE@example.org  ", PASSWORD).andExpect(status().isOk())
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andReturn().getResponse().getContentAsString();
        return mapper.readTree(body).get("accessToken").asString();
    }

    private String signed(JwtClaimsSet claims) {
        return encoder.encode(JwtEncoderParameters.from(claims)).getTokenValue();
    }

    private ResultActions request(String path, String token) throws Exception {
        return mvc.perform(get(path).header("Authorization", "Bearer " + token).header("Origin", ORIGIN));
    }

    private void unauthorized(ResultActions result) throws Exception {
        result.andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(header().string("WWW-Authenticate", "Bearer"))
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.title").value("Unauthorized"))
                .andExpect(jsonPath("$.detail").value("Authentication required."))
                .andExpect(jsonPath("$.instance").exists())
                .andExpect(jsonPath("$.timestamp").exists());
    }
}
