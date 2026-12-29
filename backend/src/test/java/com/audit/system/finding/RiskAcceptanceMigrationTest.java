package com.audit.system.finding;

import liquibase.Contexts;
import liquibase.LabelExpression;
import liquibase.Liquibase;
import liquibase.database.jvm.JdbcConnection;
import liquibase.resource.ClassLoaderResourceAccessor;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Testcontainers
class RiskAcceptanceMigrationTest {
    @Container
    private final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17-alpine");

    @Test
    void migrationBackfillsOnlyLegacyAcceptedRisksAndEnforcesReason() throws Exception {
        try (var connection = postgres.createConnection("");
             var liquibase = new Liquibase("db/changelog/db.changelog-master.yaml",
                     new ClassLoaderResourceAccessor(), new JdbcConnection(connection))) {
            var changes = liquibase.getDatabaseChangeLog().getChangeSets();
            var migration = changes.stream().filter(c -> c.getId().equals("007-user-history-and-risk-acceptance"))
                    .findFirst().orElseThrow();
            liquibase.update(changes.indexOf(migration), new Contexts(), new LabelExpression());

            var jdbc = new JdbcTemplate(new SingleConnectionDataSource(connection, true));
            jdbc.update("""
                    insert into users (email, password_hash, first_name, last_name)
                    values ('lead@example.org', 'unused', 'Lead', 'Auditor')
                    """);
            jdbc.update("""
                    insert into audits (reference_code, title, department_id, lead_auditor_id, status,
                                        fiscal_year, planned_start_date, planned_end_date)
                    select 'AUD-2026-0001', 'Payments', d.id, u.id, 'REVIEW', 2026, current_date, current_date
                    from departments d cross join users u where d.code = 'FIN'
                    """);
            jdbc.update("""
                    insert into audit_findings (audit_id, reference_code, title, description, severity,
                                                status, closed_by_id, closed_at)
                    select id, 'F1', 'Invoice', 'Missing invoice', 'LOW',
                           'ACCEPTED_RISK', lead_auditor_id, current_timestamp from audits
                    union all
                    select id, 'F2', 'Receipt', 'Missing receipt', 'LOW', 'OPEN', null, null from audits
                    """);
            connection.commit();

            liquibase.update(new Contexts(), new LabelExpression());
            assertThat(jdbc.queryForObject("""
                    select risk_acceptance_reason from audit_findings where status = 'ACCEPTED_RISK'
                    """, String.class)).contains("przed migracją 007");
            assertThat(jdbc.queryForObject("""
                    select risk_acceptance_reason from audit_findings where status = 'OPEN'
                    """, String.class)).isNull();
            assertThatThrownBy(() -> jdbc.update("""
                    update audit_findings set risk_acceptance_reason = '   ' where status = 'ACCEPTED_RISK'
                    """)).isInstanceOf(DataIntegrityViolationException.class)
                    .hasMessageContaining("ck_audit_findings_risk_reason");
        }
    }
}
