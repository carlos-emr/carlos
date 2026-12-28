/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.log;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.carlos_emr.carlos.commn.dao.OscarLogDao;
import io.github.carlos_emr.carlos.commn.dao.OscarLogDaoImpl;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.OscarLog;
import io.github.carlos_emr.carlos.test.base.IsolatedJpaTestDatabase;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.PersistenceContext;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean;
import org.springframework.orm.jpa.persistenceunit.PersistenceManagedTypes;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.junit.jupiter.SpringExtension;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Pins what a synchronous audit write does inside a read-only transaction (issue #6995).
 *
 * <p>The OHIP claim file is built in a read-only transaction. For a billed patient with no MRP
 * the build reads the patient's health care team, and that read is audited through
 * {@link LogAction#addLogSynchronous(OscarLog)}. The row used to join the caller's transaction:
 * MariaDB refused the insert (error 1792), the swallowed refusal left the transaction
 * rollback-only, and the whole claim file failed when the transaction completed. The row is now
 * written in a transaction of its own.</p>
 *
 * <p>The database is a private one from {@link IsolatedJpaTestDatabase}: H2 by default, physical
 * MariaDB when the native test variables are set. H2 does not refuse a write on a read-only
 * connection, so the cases here prove the fix by what both databases agree on: the row outlives a
 * read-only caller that rolls back, which it could not do if it had joined that transaction.</p>
 *
 * @since 2026-12-07
 */
@ExtendWith(SpringExtension.class)
@ContextConfiguration(classes = LogActionReadOnlyTransactionIntegrationTest.Config.class)
@Tag("integration")
class LogActionReadOnlyTransactionIntegrationTest extends CarlosUnitTestBase {

    @Autowired private OscarLogDao logDao;
    @Autowired private PlatformTransactionManager transactions;
    @PersistenceContext private EntityManager entityManager;

    @BeforeAll
    static void configureMariaDbAuditFixture(@Autowired IsolatedJpaTestDatabase database) {
        var source = database.dataSource();
        if (source.getUrl().startsWith("jdbc:h2:")) {
            return;
        }
        // The shared fixture permits truncation. Every audit transaction needs an insert error instead.
        source.getConnectionProperties().setProperty(
                "sessionVariables", "sql_mode='STRICT_ALL_TABLES',innodb_strict_mode=0");
        if ("create-drop".equals(database.jpaProperties().get("hibernate.hbm2ddl.auto"))) {
            // findForReport forces this Flyway index, which Hibernate does not generate from OscarLog.
            new JdbcTemplate(source).execute("CREATE INDEX IF NOT EXISTS `datetime` ON log (dateTime, provider_no)");
        }
    }

    @BeforeEach
    void useTheRealAuditLogger() {
        // The unit base silences audits; these cases need the real logger and a physical row.
        logActionMock.close();
        logActionMock = null;
        registerMock(PlatformTransactionManager.class, transactions);
        registerMock(UserPropertyDAO.class, Mockito.mock(UserPropertyDAO.class));
        LogAction.setOscarLogDaoForTesting(logDao);
    }

    @AfterEach
    void restoreAuditDependencies() {
        LogAction.resetExecutorServiceForTesting();
        LogAction.setOscarLogDaoForTesting(null);
    }

    @Test
    @DisplayName("should let a read-only caller finish and keep its audit row")
    void shouldLetCallerFinishAndKeepAuditRow_whenCallerTransactionIsReadOnly() {
        TransactionTemplate claimFileBuild = readOnly();

        // On MariaDB this used to throw UnexpectedRollbackException as the transaction completed.
        String built = claimFileBuild.execute(status -> {
            LogAction.addLogSynchronous(entry("read-only-commit"));
            return "claim file";
        });

        assertThat(built).isEqualTo("claim file");
        assertThat(rows("read-only-commit")).isEqualTo(1L);
    }

    @Test
    @DisplayName("should keep the audit row of a read-only caller that rolls back")
    void shouldKeepAuditRow_whenReadOnlyCallerRollsBack() {
        readOnly().executeWithoutResult(status -> {
            LogAction.addLogSynchronous(entry("read-only-rollback"));
            status.setRollbackOnly();
        });

        // Written in its own transaction: a row that had joined the caller's would be gone.
        assertThat(rows("read-only-rollback")).isEqualTo(1L);
    }

    @Test
    @DisplayName("should write every audit row of a read-only caller that audits more than once")
    void shouldKeepEveryAuditRow_whenReadOnlyCallerAuditsSeveralPatients() {
        // A claim file reads one patient per claim.
        readOnly().executeWithoutResult(status -> {
            for (int claim = 0; claim < 3; claim++) {
                LogAction.addLogSynchronous(entry("read-only-batch"));
            }
        });

        assertThat(rows("read-only-batch")).isEqualTo(3L);
    }

    @Test
    @DisplayName("should still commit and roll back the audit row with a caller that writes")
    void shouldCommitAndRollBackAuditRowWithCaller_whenCallerTransactionWrites() {
        TransactionTemplate clinicalSave = new TransactionTemplate(transactions);

        clinicalSave.executeWithoutResult(status -> LogAction.addLogSynchronous(entry("write-commit")));
        clinicalSave.executeWithoutResult(status -> {
            LogAction.addLogSynchronous(entry("write-rollback"));
            status.flush();
            status.setRollbackOnly();
        });

        // Unchanged: the row is part of the caller's work.
        assertThat(rows("write-commit")).isEqualTo(1L);
        assertThat(rows("write-rollback")).isZero();
    }

    @Test
    @DisplayName("should write the audit row when the caller has no transaction")
    void shouldWriteAuditRow_whenCallerHasNoTransaction() {
        LogAction.addLogSynchronous(entry("no-transaction"));

        assertThat(rows("no-transaction")).isEqualTo(1L);
    }

    @Test
    @DisplayName("should persist all batched audit rows across read-only caller rollback")
    void shouldPersistAllBatchedAuditRows_whenReadOnlyCallerRollsBack() {
        readOnly().executeWithoutResult(status -> {
            LogAction.addLogsSynchronous(java.util.List.of(
                    entry("batch-ro-1"),
                    entry("batch-ro-2"),
                    entry("batch-ro-3")));
            status.setRollbackOnly();
        });

        assertThat(rows("batch-ro-1")).isEqualTo(1L);
        assertThat(rows("batch-ro-2")).isEqualTo(1L);
        assertThat(rows("batch-ro-3")).isEqualTo(1L);
    }

    @Test
    @DisplayName("should join caller transaction for batched audit rows in read-write transactions")
    void shouldCommitAndRollBackBatchedAuditRowsWithCaller_whenCallerTransactionWrites() {
        TransactionTemplate clinicalSave = new TransactionTemplate(transactions);

        clinicalSave.executeWithoutResult(status -> LogAction.addLogsSynchronous(java.util.List.of(
                entry("batch-rw-commit-1"),
                entry("batch-rw-commit-2"))));
        clinicalSave.executeWithoutResult(status -> {
            LogAction.addLogsSynchronous(java.util.List.of(
                    entry("batch-rw-rollback-1"),
                    entry("batch-rw-rollback-2")));
            status.flush();
            status.setRollbackOnly();
        });

        assertThat(rows("batch-rw-commit-1")).isEqualTo(1L);
        assertThat(rows("batch-rw-commit-2")).isEqualTo(1L);
        assertThat(rows("batch-rw-rollback-1")).isZero();
        assertThat(rows("batch-rw-rollback-2")).isZero();
    }

    @Test
    @DisplayName("should fall back to per-row persistence so valid audit entries survive a malformed row in batch")
    void shouldPreserveValidAuditRows_whenOneRowInBatchFailsConstraint() {
        OscarLog malformed = entry("batch-fallback-bad");
        // Exceeds both Hibernate's default VARCHAR(255) and the migrated table's VARCHAR(10).
        malformed.setProviderNo("X".repeat(300));

        readOnly().executeWithoutResult(status -> LogAction.addLogsSynchronous(java.util.List.of(
                entry("batch-fallback-good-1"),
                malformed,
                entry("batch-fallback-good-2"))));

        assertThat(rows("batch-fallback-good-1")).isEqualTo(1L);
        assertThat(rows("batch-fallback-bad")).isZero();
        assertThat(rows("batch-fallback-good-2")).isEqualTo(1L);
    }

    @Test
    @DisplayName("should roll back all audit entries when a malformed batch joins a clinical write")
    void shouldKeepAuditRowsInTheClinicalTransaction_whenAnInsertFails() {
        OscarLog malformed = entry("batch-write-bad");
        malformed.setProviderNo("X".repeat(300));

        new TransactionTemplate(transactions).executeWithoutResult(status -> {
            LogAction.addLogsSynchronous(java.util.List.of(
                    entry("batch-write-before"), malformed, entry("batch-write-after")));
            assertThat(status.isRollbackOnly()).isTrue();
            status.setRollbackOnly();
        });

        assertThat(rows("batch-write-before")).isZero();
        assertThat(rows("batch-write-bad")).isZero();
        assertThat(rows("batch-write-after")).isZero();
    }

    @Test
    void shouldRetryTheWholeBatchOnce_whenAReadOnlyCallerCannotStartTheAuditTransaction() {
        var proxy = Mockito.mock(OscarLogDao.class, org.mockito.AdditionalAnswers.delegatesTo(logDao));
        var entries = java.util.List.of(entry("begin-first"), entry("begin-second"));
        Mockito.doThrow(new org.springframework.transaction.CannotCreateTransactionException("Pool timeout"))
                .doAnswer(invocation -> {
                    logDao.persistBatchInNewTransaction(entries);
                    return null;
                }).when(proxy).persistBatchInNewTransaction(entries);
        LogAction.setOscarLogDaoForTesting(proxy);

        readOnly().executeWithoutResult(status -> LogAction.addLogsSynchronous(entries));

        assertThat(rows("begin-first")).isEqualTo(1L);
        assertThat(rows("begin-second")).isEqualTo(1L);
    }

    @Test
    void shouldNotReplayDurableRows_whenTheCommitAcknowledgementFails() {
        var failingProxy = Mockito.mock(OscarLogDao.class, org.mockito.AdditionalAnswers.delegatesTo(logDao));
        var entries = java.util.List.of(entry("ack-first"), entry("ack-second"));
        Mockito.doAnswer(invocation -> {
            logDao.persistBatch(entries);
            throw new org.springframework.transaction.TransactionSystemException("Lost commit acknowledgement");
        }).when(failingProxy).persistBatch(entries);
        LogAction.setOscarLogDaoForTesting(failingProxy);

        LogAction.addLogsSynchronous(entries);

        assertThat(rows("ack-first")).isEqualTo(1L);
        assertThat(rows("ack-second")).isEqualTo(1L);
    }

    @Test
    void shouldKeepValidEntries_whenANullEntryOccursInTheBatch() {
        LogAction.addLogsSynchronous(java.util.Arrays.asList(entry("null-before"), null, entry("null-after")));
        assertThat(rows("null-before")).isEqualTo(1L);
        assertThat(rows("null-after")).isEqualTo(1L);
    }

    @Test
    @DisplayName("should retry valid entries when a standalone batch fails")
    void shouldPreserveValidAuditRows_whenStandaloneBatchFails() {
        OscarLog malformed = entry("batch-standalone-bad");
        malformed.setProviderNo("X".repeat(300));

        LogAction.addLogsSynchronous(java.util.List.of(
                entry("batch-standalone-before"), malformed, entry("batch-standalone-after")));

        assertThat(rows("batch-standalone-before")).isEqualTo(1L);
        assertThat(rows("batch-standalone-bad")).isZero();
        assertThat(rows("batch-standalone-after")).isEqualTo(1L);
    }

    private TransactionTemplate readOnly() {
        TransactionTemplate template = new TransactionTemplate(transactions);
        template.setReadOnly(true);
        return template;
    }

    /** A synthetic audit row, found again by its content id. */
    private static OscarLog entry(String contentId) {
        OscarLog entry = new OscarLog();
        entry.setProviderNo("999998");
        entry.setAction("DemographicManager.getHealthCareTeam");
        entry.setContent("synthetic");
        entry.setContentId(contentId);
        return entry;
    }

    private Long rows(String contentId) {
        return new TransactionTemplate(transactions).execute(status -> entityManager.createQuery(
                "select count(l) from OscarLog l where l.contentId = :id", Long.class)
                .setParameter("id", contentId).getSingleResult());
    }

    @Configuration
    @EnableTransactionManagement(proxyTargetClass = true)
    static class Config {
        @Bean(destroyMethod = "close")
        IsolatedJpaTestDatabase database() throws Exception {
            return new IsolatedJpaTestDatabase("audit_read_only");
        }

        @Bean
        DataSource dataSource(IsolatedJpaTestDatabase database) {
            return database.dataSource();
        }

        @Bean
        LocalContainerEntityManagerFactoryBean entityManagerFactory(DataSource dataSource,
                IsolatedJpaTestDatabase database) {
            var factory = new LocalContainerEntityManagerFactoryBean();
            factory.setDataSource(dataSource);
            factory.setManagedTypes(PersistenceManagedTypes.of(OscarLog.class.getName()));
            factory.setJpaVendorAdapter(new HibernateJpaVendorAdapter());
            factory.setJpaPropertyMap(database.jpaProperties());
            return factory;
        }

        @Bean
        PlatformTransactionManager transactionManager(EntityManagerFactory factory) {
            return new JpaTransactionManager(factory);
        }

        @Bean
        OscarLogDao oscarLogDao() {
            return new OscarLogDaoImpl();
        }
    }

    @Test
    void shouldReportDelayedWithdrawalOnTheEventDay_outsideTheSignInReport() {
        var midnight = java.time.LocalDate.of(2026, 6, 2).atStartOfDay(java.time.ZoneId.systemDefault()).toInstant();
        var occurred = midnight.minusSeconds(5);
        var tx = new TransactionTemplate(transactions);
        tx.executeWithoutResult(status -> LogAction.addLogStrict("-1", "Mobile.revoke",
                "mobile.login_withdrawal", "synthetic-event", null, null, "revoked", occurred, null));
        tx.executeWithoutResult(status -> LogAction.addLogStrict("77", "Mobile.revoke",
                "device", "admin-event", null, null, "revoked", occurred, 7));
        var start = java.util.Date.from(midnight.minusSeconds(60));
        var end = java.util.Date.from(midnight);
        tx.executeWithoutResult(status -> {
            assertThat(logDao.findForReport(start, end, "%", "77", null))
                    .anyMatch(row -> "admin-event".equals(row.getContentId()) && Integer.valueOf(7).equals(row.getSecurityId()));
            assertThat(logDao.findForReport(start, end, "%", "-1", null))
                    .anyMatch(row -> "synthetic-event".equals(row.getContentId())
                            && row.getSecurityId() == null && occurred.equals(row.getCreated().toInstant()));
            assertThat(logDao.findForReport(start, end, "login", "-1", null)).isEmpty();
            assertThat(logDao.findForReport(end, java.util.Date.from(midnight.plusSeconds(60)), "%", "-1", null))
                    .isEmpty();
        });
    }

}
