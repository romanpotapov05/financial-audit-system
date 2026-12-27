package com.audit.system.audit;

import com.audit.system.AuditIntegrationFixture;
import com.audit.system.audit.entity.AuditStatus;
import com.audit.system.common.exception.BusinessRuleViolationException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.*;
import static org.awaitility.Awaitility.await;

class AuditConcurrencyIntegrationTest extends AuditIntegrationFixture {
    @Autowired TransactionTemplate transactions;
    @Autowired JdbcTemplate jdbc;

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void reviewAndUnverifySerializeOnAudit(boolean reviewFirst) {
        var p = procedures.verifyProcedure(procedure().id(), null, auth(lead));
        Runnable review = () -> audits.submitForReview(auditId, auth(lead));
        Runnable unverify = () -> procedures.unverifyProcedure(p.id(), auth(lead));

        try (var pool = Executors.newSingleThreadExecutor()) {
            Future<?> second = transactions.execute(tx -> {
                (reviewFirst ? review : unverify).run();
                int pid = jdbc.queryForObject("select pg_backend_pid()", Integer.class);
                var pending = pool.submit(reviewFirst ? unverify : review);
                // Observe a real PostgreSQL lock wait before committing the first transaction.
                await().atMost(5, TimeUnit.SECONDS).until(() -> jdbc.queryForObject(
                        "select exists (select from pg_stat_activity where ? = any(pg_blocking_pids(pid)))",
                        Boolean.class, pid));
                return pending;
            });
            assertThatThrownBy(() -> second.get(5, TimeUnit.SECONDS))
                    .hasCauseInstanceOf(BusinessRuleViolationException.class)
                    .hasRootCauseMessage(reviewFirst
                            ? "Operation allowed only when audit is IN_PROGRESS, current status: REVIEW"
                            : "All procedures must be verified");
        }
        assertThat(audits.getAuditById(auditId, auth(lead)).status())
                .isEqualTo(reviewFirst ? AuditStatus.REVIEW : AuditStatus.IN_PROGRESS);
        assertThat(procedures.getProcedureById(p.id(), auth(lead)).verified()).isEqualTo(reviewFirst);
    }

    @Test
    void concurrentCreationsGetDistinctYearlyCodes() throws Exception {
        var ready = new CountDownLatch(2);
        try (var pool = Executors.newFixedThreadPool(2)) {
            java.util.concurrent.Callable<String> create = () -> {
                ready.countDown();
                assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
                return createAudit(lead).referenceCode();
            };
            var first = pool.submit(create);
            var second = pool.submit(create);
            assertThat(first.get(10, TimeUnit.SECONDS)).startsWith("AUD-2026-")
                    .isNotEqualTo(second.get(10, TimeUnit.SECONDS));
        }
    }
}
