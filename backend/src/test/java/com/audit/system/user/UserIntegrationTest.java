package com.audit.system.user;

import com.audit.system.AuditIntegrationFixture;
import com.audit.system.auth.service.JwtService;
import com.audit.system.common.audit.CustomRevisionEntity;
import com.audit.system.user.dto.UpdateUserRequest;
import com.audit.system.user.dto.UpdateUserStatusRequest;
import com.audit.system.user.entity.Role;
import com.audit.system.user.entity.RoleName;
import com.audit.system.user.entity.User;
import com.audit.system.user.service.UserService;
import jakarta.persistence.EntityManager;
import org.hibernate.envers.AuditReaderFactory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.aMapWithSize;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.everyItem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@AutoConfigureMockMvc
class UserIntegrationTest extends AuditIntegrationFixture {
    @Autowired MockMvc mvc;
    @Autowired JwtService jwt;
    @Autowired UserService service;
    @Autowired TransactionTemplate transactions;
    @Autowired EntityManager entityManager;
    @Autowired JdbcTemplate jdbc;

    private User admin;
    private String bearer;
    private String url;

    @BeforeEach
    void prepareAdmin() {
        admin = user(RoleName.ADMIN, "IT");
        bearer = "Bearer " + jwt.generateToken(auth(admin));
        url = "/api/users/" + assignee.getId();
    }

    @Test
    void directoryOnlyExposesActiveCandidatesToManagersAndAdmins() throws Exception {
        service.updateUserStatus(assignee.getId(), new UpdateUserStatusRequest(false, assignee.getVersion()), auth(admin));
        String managerToken = "Bearer " + jwt.generateToken(auth(manager));
        String directory = "/api/users/directory";
        String candidate = "$[?(@.id == " + lead.getId() + ")]";
        for (String token : List.of(bearer, managerToken)) {
            mvc.perform(get(directory).header("Authorization", token))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$[*]").value(everyItem(aMapWithSize(5))))
                    .andExpect(jsonPath(candidate + ".email").value(contains(lead.getEmail())))
                    .andExpect(jsonPath(candidate + ".fullName").value(contains("Test User")))
                    .andExpect(jsonPath(candidate + ".departmentId").value(contains(lead.getDepartment().getId().intValue())))
                    .andExpect(jsonPath(candidate + ".roles[0]").value(contains("AUDITOR")))
                    .andExpect(jsonPath("$[?(@.id == " + assignee.getId() + ")]").isEmpty());
        }
        mvc.perform(get("/api/users").header("Authorization", managerToken)).andExpect(status().isForbidden());
        mvc.perform(get("/api/users").header("Authorization", bearer)).andExpect(status().isOk());
        mvc.perform(get(directory)).andExpect(status().isUnauthorized());
        for (User denied : List.of(lead, user(RoleName.AUDITEE, "FIN"))) {
            mvc.perform(get(directory).header("Authorization", "Bearer " + jwt.generateToken(auth(denied))))
                    .andExpect(status().isForbidden());
        }
    }

    @Test
    void profileEditDoesNotOverwriteConcurrentStatusChange() throws Exception {
        Long id = assignee.getId();
        try (var pool = Executors.newSingleThreadExecutor()) {
            assertThatThrownBy(() -> transactions.executeWithoutResult(tx -> {
                var profile = service.getUserById(id);
                CompletableFuture.runAsync(() -> service.updateUserStatus(id,
                        new UpdateUserStatusRequest(false, profile.version()), auth(admin)), pool)
                        .orTimeout(10, TimeUnit.SECONDS).join();
                service.updateUser(id, new UpdateUserRequest("New", "Name", null, profile.version()));
            })).isInstanceOf(OptimisticLockingFailureException.class);
        }
        mvc.perform(put(url).header("Authorization", bearer).contentType("application/json")
                        .content("""
                                {"firstName":"New","lastName":"Name","version":0}
                                """))
                .andExpect(status().isConflict());
        var saved = service.getUserById(id);
        assertThat(saved.active()).isFalse();
        assertThat(saved.firstName()).isEqualTo(assignee.getFirstName());
        assertThat(saved.version()).isEqualTo(1);
    }

    @Test
    void departmentEditCannotOverwriteConcurrentRename() throws Exception {
        var stale = departments.findByCode("FIN").orElseThrow();
        String departmentUrl = "/api/departments/" + stale.getId();
        assertThat(stale.getVersion()).isZero();
        mvc.perform(put(departmentUrl).header("Authorization", bearer).contentType("application/json")
                        .content("""
                                {"code":"FIN","name":"Accounting"}
                                """))
                .andExpect(status().isBadRequest());
        mvc.perform(put(departmentUrl).header("Authorization", bearer).contentType("application/json")
                        .content("""
                                {"code":"FIN","name":"Accounting","version":0}
                                """))
                .andExpect(status().isOk()).andExpect(jsonPath("$.version").value(1));

        stale.setName("Treasury");
        assertThatThrownBy(() -> departments.saveAndFlush(stale))
                .isInstanceOf(OptimisticLockingFailureException.class);
        mvc.perform(put(departmentUrl).header("Authorization", bearer).contentType("application/json")
                        .content("""
                                {"code":"FIN","name":"Treasury","version":0}
                                """))
                .andExpect(status().isConflict());
        var saved = departments.findById(stale.getId()).orElseThrow();
        assertThat(saved.getName()).isEqualTo("Accounting");
        assertThat(saved.getVersion()).isEqualTo(1);
    }

    @Test
    void recordsProfileDepartmentRolesAndStatusWithAdminAndTime() throws Exception {
        Long departmentId = manager.getDepartment().getId();
        mvc.perform(put(url).header("Authorization", bearer).contentType("application/json")
                        .content("""
                                {"firstName":"Jan","lastName":"Test","departmentId":%d,"version":0}
                                """.formatted(departmentId)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.version").value(1));
        mvc.perform(patch(url + "/roles").header("Authorization", bearer).contentType("application/json")
                        .content("""
                                {"roles":["AUDITOR"],"version":1}
                                """))
                .andExpect(status().isOk()).andExpect(jsonPath("$.version").value(2));
        mvc.perform(patch(url + "/status").header("Authorization", bearer).contentType("application/json")
                        .content("""
                                {"active":false,"version":2}
                                """))
                .andExpect(status().isOk()).andExpect(jsonPath("$.version").value(3));
        transactions.executeWithoutResult(tx -> {
            var reader = AuditReaderFactory.get(entityManager);
            var revisions = reader.getRevisions(User.class, assignee.getId());
            assertThat(revisions).hasSize(4);
            for (var revision : revisions.subList(1, 4)) {
                var info = reader.findRevision(CustomRevisionEntity.class, revision);
                assertThat(info.getUsername()).isEqualTo(admin.getEmail());
                assertThat(info.getRevtstmp()).isPositive();
            }
            var profile = reader.find(User.class, assignee.getId(), revisions.get(1));
            assertThat(profile.getFirstName()).isEqualTo("Jan");
            assertThat(profile.getDepartment().getId()).isEqualTo(departmentId);
            assertThat(profile.getRoles()).extracting(Role::getName).containsExactly(RoleName.AUDITEE);
            var disabled = reader.find(User.class, assignee.getId(), revisions.getLast());
            assertThat(disabled.isActive()).isFalse();
            assertThat(disabled.getRoles()).extracting(Role::getName).containsExactly(RoleName.AUDITOR);
            assertThat(disabled.getPasswordHash()).isNull();
        });
        assertThat(jdbc.queryForList("""
                select column_name from information_schema.columns where table_name = 'users_aud'
                """, String.class)).doesNotContain("password_hash");
    }

    @Test
    void allUserChangesRequireCurrentVersion() throws Exception {
        for (String version : new String[]{"", ",\"version\":7"}) {
            var expected = version.isEmpty() ? status().isBadRequest() : status().isConflict();
            mvc.perform(put(url).header("Authorization", bearer).contentType("application/json")
                            .content("{\"firstName\":\"Jan\",\"lastName\":\"Test\"" + version + "}"))
                    .andExpect(expected);
            mvc.perform(patch(url + "/roles").header("Authorization", bearer).contentType("application/json")
                            .content("{\"roles\":[\"AUDITOR\"]" + version + "}"))
                    .andExpect(expected);
            mvc.perform(patch(url + "/status").header("Authorization", bearer).contentType("application/json")
                            .content("{\"active\":false" + version + "}"))
                    .andExpect(expected);
        }
    }
}
