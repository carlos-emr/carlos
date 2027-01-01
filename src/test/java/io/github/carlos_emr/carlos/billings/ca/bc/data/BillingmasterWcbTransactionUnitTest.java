/* Copyright (c) 2027 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.billings.ca.bc.data;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;

import io.github.carlos_emr.carlos.entities.WCB;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard;
import jakarta.persistence.EntityManager;
import java.sql.SQLException;
import java.util.Date;
import java.util.UUID;
import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import org.springframework.transaction.support.TransactionTemplate;

/** Exercise the real Spring propagation rules with a single JDBC insert standing in for JPA. */
@Tag("unit")
@Tag("billing-bc")
class BillingmasterWcbTransactionUnitTest {

    @Test
    void shouldReleaseTheClaimAndRollBackTheReport_whenTheOriginalFormTransactionRollsBack() throws SQLException {
        var session = new MockHttpSession();
        var scope = FormSubmissionGuard.Scope.WCB_REPORT_ADD;
        String token = FormSubmissionGuard.issue(session, scope, "101");
        WCB report = new WCB();
        exercise((dao, outer) -> {
            try (var claim = FormSubmissionGuard.attempt(session, token, scope, "101", 0).claim()) {
                outer.executeWithoutResult(status -> {
                    dao.save(report, claim);
                    assertThat(claim.canRetry()).isFalse();
                    status.setRollbackOnly();
                });
                assertThat(claim.canRetry()).isTrue();
            }
        }, 0);
        assertThat(report.getW_doi()).isNotNull();
        var retry = FormSubmissionGuard.attempt(session, token, scope, "101", 0);
        try (var claim = retry.claim()) {
            assertThat(claim).isNotNull();
            assertThat(retry.verdict()).isEqualTo(FormSubmissionGuard.Verdict.PROCEED);
        }
    }

    @Test
    void shouldRetainTheIndependentSaveAndInjuryDate_whenTheLegacyCallerRollsBack() throws SQLException {
        WCB report = new WCB();
        Date injury = new Date(1000);
        report.setW_doi(injury);
        exercise((dao, outer) -> outer.executeWithoutResult(status -> {
            dao.save(report);
            status.setRollbackOnly();
        }), 1);
        assertThat(report.getW_doi()).isEqualTo(injury);
    }

    private static void exercise(java.util.function.BiConsumer<BillingmasterDAO, TransactionTemplate> save,
                                 int expectedRows) throws SQLException {
        var source = new JdbcDataSource();
        source.setURL("jdbc:h2:mem:wcb-" + UUID.randomUUID());
        try (var connection = source.getConnection(); var setup = connection.createStatement()) {
            setup.execute("CREATE TABLE reports (id INT PRIMARY KEY)");
            var jdbc = new JdbcTemplate(source);
            var manager = new DataSourceTransactionManager(source);
            var target = new BillingmasterDAO();
            target.entityManager = mock(EntityManager.class);
            doAnswer(call -> {
                jdbc.update("INSERT INTO reports VALUES (1)");
                return null;
            }).when(target.entityManager).persist(any(WCB.class));
            var factory = new ProxyFactory(target);
            factory.addAdvice(new TransactionInterceptor(manager, new AnnotationTransactionAttributeSource()));

            save.accept((BillingmasterDAO) factory.getProxy(), new TransactionTemplate(manager));

            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM reports", Integer.class)).isEqualTo(expectedRows);
        }
    }
}
