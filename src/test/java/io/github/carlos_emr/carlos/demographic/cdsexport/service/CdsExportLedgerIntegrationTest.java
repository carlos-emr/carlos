/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.demographic.cdsexport.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import io.github.carlos_emr.carlos.commn.dao.CdsExportEventDao;
import io.github.carlos_emr.carlos.commn.dao.CdsExportRunDao;
import io.github.carlos_emr.carlos.commn.model.AbstractModel;
import io.github.carlos_emr.carlos.commn.model.CdsExportRun;
import io.github.carlos_emr.carlos.commn.model.CdsExportEvent;
import io.github.carlos_emr.carlos.demographic.cds.contract.CdsCategory;
import io.github.carlos_emr.carlos.demographic.cds.contract.CdsLogicalProfile;
import io.github.carlos_emr.carlos.demographic.cdsexport.command.CdsExportCommand;
import io.github.carlos_emr.carlos.demographic.cdsexport.dto.CdsExportActorDto;
import io.github.carlos_emr.carlos.demographic.cdsexport.dto.CdsExportJobDocumentDto;
import io.github.carlos_emr.carlos.demographic.cdsexport.dto.CdsExportState;
import jakarta.persistence.EntityManagerFactory;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.Map;
import java.util.Properties;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean;
import org.springframework.orm.jpa.persistenceunit.PersistenceManagedTypes;
import org.springframework.orm.jpa.support.PersistenceAnnotationBeanPostProcessor;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Real commits, row locks and audit rollback; optional explicit properties run the same cases on
 * fresh MariaDB DDL.
 */
@Tag("integration")
@Tag("cds-export")
class CdsExportLedgerIntegrationTest {
    private static final String COMPATIBLE = "a".repeat(64);

    @Configuration
    @EnableTransactionManagement(proxyTargetClass = true)
    static class Config {}

    static class Audit extends CdsExportEventDao {
        private boolean fail;

        public void failNext() {
            fail = true;
        }

        @Override
        public void persist(AbstractModel<?> model) {
            if (fail) {
                fail = false;
                throw new IllegalStateException("SYNTHETIC_AUDIT_FAILED");
            }
            super.persist(model);
        }
    }

    static class CommitFault implements PlatformTransactionManager {
        private final PlatformTransactionManager delegate;
        boolean loseAcknowledgement;

        CommitFault(PlatformTransactionManager delegate) {
            this.delegate = delegate;
        }

        @Override
        public TransactionStatus getTransaction(TransactionDefinition definition) {
            return delegate.getTransaction(definition);
        }

        @Override
        public void commit(TransactionStatus status) {
            boolean own = status.isNewTransaction();
            delegate.commit(status);
            if (own && loseAcknowledgement) {
                loseAcknowledgement = false;
                throw new org.springframework.transaction.TransactionSystemException(
                        "SYNTHETIC_LOST_ACKNOWLEDGEMENT");
            }
        }

        @Override
        public void rollback(TransactionStatus status) {
            delegate.rollback(status);
        }
    }

    private AnnotationConfigApplicationContext context;
    private CdsExportLedgerService ledger;
    private Audit audit;
    private CommitFault commits;
    private JdbcTemplate sql;
    private boolean nativeDatabase;
    private String operator;

    @BeforeEach
    void initializeOwnedDatabase() throws Exception {
        Properties properties = new Properties();
        String selected = System.getProperty("cds.export.test.properties");
        nativeDatabase = selected != null && !selected.isBlank();
        if (nativeDatabase) {
            try (InputStream input = Files.newInputStream(Path.of(selected))) {
                properties.load(input);
            }
            if (!properties
                            .getProperty("jdbcUrl", "")
                            .matches("jdbc:mariadb://[^/]+/cds_export_test(?:\\?.*)?")
                    || !"true".equals(properties.getProperty("ownedDisposableDatabase"))) {
                throw new IllegalArgumentException(
                        "A fresh disposable cds_export_test database is required");
            }
        }
        String url =
                nativeDatabase
                        ? properties.getProperty("jdbcUrl")
                        : "jdbc:h2:mem:cds_export_"
                                + UUID.randomUUID()
                                + ";MODE=MySQL;DATABASE_TO_UPPER=false;DB_CLOSE_DELAY=-1";
        DataSource source =
                new DriverManagerDataSource(
                        url,
                        nativeDatabase ? properties.getProperty("jdbcUser") : "sa",
                        nativeDatabase ? properties.getProperty("jdbcPassword") : "");
        sql = new JdbcTemplate(source);
        if (nativeDatabase) {
            assertThat(sql.queryForObject("SELECT VERSION()", String.class)).contains("MariaDB");
            assertThat(
                            sql.queryForObject(
                                    "SELECT COUNT(*) FROM secObjectName WHERE"
                                            + " objectName='_cds_export'",
                                    Long.class))
                    .isEqualTo(1);
            assertThat(
                            sql.queryForObject(
                                    "SELECT COUNT(*) FROM information_schema.TABLES WHERE"
                                        + " TABLE_SCHEMA=DATABASE() AND TABLE_NAME='cds_export_run'"
                                        + " AND ENGINE='InnoDB'",
                                    Long.class))
                    .isEqualTo(1);
        }
        operator = "fixture-" + UUID.randomUUID();
        context = new AnnotationConfigApplicationContext();
        context.register(Config.class);
        context.registerBean("dataSource", DataSource.class, () -> source);
        context.registerBean(
                "entityManagerFactory",
                LocalContainerEntityManagerFactoryBean.class,
                () -> {
                    var factory = new LocalContainerEntityManagerFactoryBean();
                    factory.setPersistenceUnitName("entityManagerFactory");
                    factory.setDataSource(source);
                    factory.setJpaVendorAdapter(new HibernateJpaVendorAdapter());
                    factory.setManagedTypes(
                            PersistenceManagedTypes.of(
                                    CdsExportRun.class.getName(),
                                    CdsExportEvent.class.getName(),
                                    io.github.carlos_emr.carlos.commn.model.CdsExportAttempt.class
                                            .getName(),
                                    io.github.carlos_emr.carlos.commn.model.CdsExportHeldPatient
                                            .class
                                            .getName()));
                    factory.setJpaPropertyMap(
                            Map.of(
                                    "hibernate.hbm2ddl.auto",
                                    nativeDatabase ? "validate" : "create-drop",
                                    "hibernate.dialect",
                                    nativeDatabase
                                            ? "org.hibernate.dialect.MariaDBDialect"
                                            : "org.hibernate.dialect.H2Dialect",
                                    "hibernate.jdbc.time_zone",
                                    "UTC",
                                    "hibernate.show_sql",
                                    "false"));
                    return factory;
                });
        context.registerBean(
                "transactionManager",
                PlatformTransactionManager.class,
                () ->
                        new CommitFault(
                                new JpaTransactionManager(
                                        context.getBean(EntityManagerFactory.class))));
        context.registerBean(PersistenceAnnotationBeanPostProcessor.class);
        context.register(
                CdsExportRunDao.class,
                io.github.carlos_emr.carlos.commn.dao.CdsExportAttemptDao.class,
                io.github.carlos_emr.carlos.commn.dao.CdsExportHeldPatientDao.class,
                CdsExportLedgerService.class);
        context.registerBean(CdsExportEventDao.class, Audit::new);
        context.refresh();
        ledger = context.getBean(CdsExportLedgerService.class);
        audit = (Audit) context.getBean(CdsExportEventDao.class);
        commits = (CommitFault) context.getBean(PlatformTransactionManager.class);
    }

    @AfterEach
    void closeOwnedResources() {
        try {
            if (context != null && context.isActive() && sql != null && operator != null) {
                sql.update(
                        "delete from cds_export_attempt where run_id in (select id from"
                                + " cds_export_run where operator=?)",
                        operatorKey());
                sql.update(
                        "delete from cds_export_event where run_id in (select id from"
                                + " cds_export_run where operator=?)",
                        operatorKey());
                sql.update(
                        "delete from cds_export_held_patient where run_id in (select id from"
                                + " cds_export_run where operator=?)",
                        operatorKey());
                sql.update("delete from cds_export_run where operator=?", operatorKey());
            }
        } finally {
            if (context != null) context.close();
        }
    }

    @Test
    void shouldRetainSeparateAttemptOwnership_whenTheSameRunIsResumed() {
        var job = ledger.accept(document("recipient"));
        var first = ledger.claim(job.id(), COMPATIBLE);
        ledger.release(first);
        var second = ledger.claim(job.id(), COMPATIBLE);
        assertThat(second.epoch()).isEqualTo(first.epoch() + 1);
        assertThat(
                        sql.queryForObject(
                                "select count(*) from cds_export_attempt where run_id=?",
                                Long.class,
                                job.id()))
                .isEqualTo(2);
        assertThat(
                        sql.queryForList(
                                "select epoch from cds_export_attempt where run_id=? order by"
                                        + " epoch",
                                Long.class,
                                job.id()))
                .containsExactly(first.epoch(), second.epoch());
    }

    @Test
    void shouldReleaseAbandonedAttemptStagingForRetention_whenAJobFailsOrIsReleased() {
        var job = ledger.accept(document("recipient"));
        var first = ledger.claim(job.id(), COMPATIBLE);
        ledger.release(first);
        var second = ledger.claim(job.id(), COMPATIBLE);
        ledger.stop(second, CdsExportState.REVIEW_REQUIRED, "CDS_EXPORT_UNMAPPED_DATA");
        // Both generations are due for the next retention sweep, not in seven days.
        assertThat(ledger.expiredArtifacts(16)).contains(job.id());
        assertThat(ledger.artifactEpochs(job.id(), 0, 16))
                .containsExactly(first.epoch(), second.epoch());
    }

    private static io.github.carlos_emr.carlos.demographic.cdsexport.dto.CdsExportChartCheckpointDto
            pointer(char member, long charts) {
        return new io.github.carlos_emr.carlos.demographic.cdsexport.dto.CdsExportChartCheckpointDto(
                String.valueOf(member).repeat(64), "f".repeat(64), 128 + charts, charts);
    }

    @Test
    void shouldRecordTheNewestCheckpointMember_onTheAttemptRowUnderTheLiveFence() {
        var job = ledger.accept(document("recipient"));
        var lease = ledger.claim(job.id(), COMPATIBLE);
        ledger.recordCheckpoint(lease, pointer('1', 3), 0);
        ledger.recordCheckpoint(lease, pointer('2', 5), 2);
        assertThat(
                        sql.queryForMap(
                                "select checkpoint_member,checkpoint_digest,checkpoint_bytes,"
                                        + "checkpoint_charts,adopted_charts from cds_export_attempt"
                                        + " where run_id=? and epoch=?",
                                job.id(),
                                lease.epoch()))
                .containsEntry("checkpoint_member", "2".repeat(64))
                .containsEntry("checkpoint_digest", "f".repeat(64))
                .containsEntry("checkpoint_bytes", 133L)
                .containsEntry("checkpoint_charts", 5L)
                .containsEntry("adopted_charts", 2L);
        // The chain only grows: an older pointer, or fewer adopted charts, is refused.
        assertThatThrownBy(() -> ledger.recordCheckpoint(lease, pointer('3', 4), 2))
                .hasMessage("CDS_EXPORT_CHART_CHECKPOINT_INVALID");
        assertThatThrownBy(() -> ledger.recordCheckpoint(lease, pointer('3', 6), 1))
                .hasMessage("CDS_EXPORT_CHART_CHECKPOINT_INVALID");
        assertThatThrownBy(() -> ledger.recordCheckpoint(lease, pointer('3', 6), 7))
                .hasMessage("CDS_EXPORT_CHART_CHECKPOINT_INVALID");
        // A stopped attempt records nothing more.
        ledger.stop(lease, CdsExportState.FAILED, "CDS_EXPORT_IO_FAILED");
        assertThatThrownBy(() -> ledger.recordCheckpoint(lease, pointer('4', 9), 2))
                .isInstanceOf(
                        io.github.carlos_emr.carlos.demographic.cdsexport.support
                                .CdsExportOwnerFencedException.class);
    }

    private String attemptState(String run, long epoch) {
        return sql.queryForObject(
                "select state from cds_export_attempt where run_id=? and epoch=?",
                String.class,
                run,
                epoch);
    }

    // MariaDB stores the ledger's UTC wall clocks in DATETIME(6). Hibernate
    // generates TIMESTAMP WITH TIME ZONE on H2. Bind each as its actual JDBC
    // type so a driver cannot silently apply the JVM's local offset.
    private Instant ledgerInstant(ResultSet row, int index) throws SQLException {
        return nativeDatabase
                ? row.getObject(1, LocalDateTime.class).toInstant(ZoneOffset.UTC)
                : row.getObject(1, OffsetDateTime.class).toInstant();
    }

    private Object utcTimestamp(Instant value) {
        return nativeDatabase
                ? LocalDateTime.ofInstant(value, ZoneOffset.UTC)
                : value.atOffset(ZoneOffset.UTC);
    }

    private Instant attemptExpiry(String run, long epoch) {
        return sql.queryForObject(
                "select expires_at from cds_export_attempt where run_id=? and epoch=?",
                this::ledgerInstant,
                run,
                epoch);
    }

    @Test
    void shouldPreserveUtcMicroseconds_whenCheckingTheExportDeadline() {
        var job = ledger.accept(document("recipient"));
        var lease = ledger.claim(job.id(), COMPATIBLE);
        ledger.recordCheckpoint(lease, pointer('1', 3), 0);
        ledger.stop(lease, CdsExportState.FAILED, "CDS_EXPORT_DATABASE_UNAVAILABLE");
        var deadline = Instant.now().plusSeconds(3600).truncatedTo(java.time.temporal.ChronoUnit.SECONDS)
                .plusNanos(123_456_000);
        assertThat(sql.update(
                        "update cds_export_attempt set expires_at=? where run_id=? and epoch=?",
                        utcTimestamp(deadline),
                        job.id(),
                        lease.epoch()))
                .isOne();
        // Compare the JDBC fixture independently with the application's ORM read.
        assertThat(ledger.status(job.id()).keptUntil()).isEqualTo(deadline);
        assertThat(attemptExpiry(job.id(), lease.epoch())).isEqualTo(deadline);
    }

    private List<String> eventCodes(String run, String type) {
        return sql.queryForList(
                "select safe_code from cds_export_event where run_id=? and event_type=? order by"
                        + " created_at,id",
                String.class,
                run,
                type);
    }

    @Test
    void shouldKeepAStoppedAttemptsFinishedCharts_forSevenDaysAfterItStopped() {
        var job = ledger.accept(document("recipient"));
        var lease = ledger.claim(job.id(), COMPATIBLE);
        ledger.recordCheckpoint(lease, pointer('1', 3), 0);
        ledger.stop(lease, CdsExportState.FAILED, "CDS_EXPORT_DATABASE_UNAVAILABLE");
        assertThat(attemptState(job.id(), lease.epoch())).isEqualTo("KEEPING");
        // Seven days from the stop (the attempt ceiling), not due for the retention sweep now.
        assertThat(attemptExpiry(job.id(), lease.epoch()))
                .isBetween(
                        Instant.now().plus(java.time.Duration.ofDays(7)).minusSeconds(120),
                        Instant.now().plus(java.time.Duration.ofDays(7)).plusSeconds(120));
        assertThat(ledger.expiredArtifacts(16)).doesNotContain(job.id());
        assertThat(eventCodes(job.id(), "CHARTS_KEPT")).containsExactly("CDS_EXPORT_CHARTS_KEPT_3");
        // The job's status says what is kept and until when, and what the attempt built.
        var stopped = ledger.status(job.id());
        assertThat(stopped.keptCharts()).isEqualTo(3);
        var expiry = attemptExpiry(job.id(), lease.epoch());
        assertThat(stopped.keptUntil()).isBetween(expiry.minusSeconds(1), expiry.plusSeconds(1));
        assertThat(stopped.adoptedCharts()).isZero();
        assertThat(stopped.builtCharts()).isEqualTo(3);
        // A resume keeps them for the next attempt, which is a new generation of its own.
        ledger.resume(job.id(), operatorKey(), COMPATIBLE);
        var next = ledger.claim(job.id(), COMPATIBLE);
        assertThat(next.epoch()).isEqualTo(lease.epoch() + 1);
        assertThat(attemptState(job.id(), lease.epoch())).isEqualTo("KEEPING");
        assertThat(ledger.status(job.id()).keptCharts()).isEqualTo(3);
        // The resumed attempt reports what it adopted and built as its checkpoint is recorded.
        ledger.recordCheckpoint(next, pointer('2', 5), 2);
        var resumed = ledger.status(job.id());
        assertThat(resumed.adoptedCharts()).isEqualTo(2);
        assertThat(resumed.builtCharts()).isEqualTo(3);
    }

    @Test
    void shouldKeepNothing_whenAStoppedAttemptSealedNoCheckpoint() {
        var job = ledger.accept(document("recipient"));
        var lease = ledger.claim(job.id(), COMPATIBLE);
        ledger.stop(lease, CdsExportState.FAILED, "CDS_EXPORT_IO_FAILED");
        assertThat(attemptState(job.id(), lease.epoch())).isEqualTo("CAPTURING");
        assertThat(ledger.artifactEpochs(job.id(), 0, 16)).containsExactly(lease.epoch());
        assertThat(eventCodes(job.id(), "CHARTS_KEPT")).isEmpty();
    }

    @Test
    void shouldEraseKeptCharts_whenTheJobIsCancelled() {
        var job = ledger.accept(document("recipient"));
        var lease = ledger.claim(job.id(), COMPATIBLE);
        ledger.recordCheckpoint(lease, pointer('1', 2), 0);
        ledger.stop(lease, CdsExportState.REVIEW_REQUIRED, "CDS_EXPORT_UNMAPPED_DATA");
        assertThat(ledger.expiredArtifacts(16)).doesNotContain(job.id());
        ledger.cancel(job.id(), operatorKey());
        // Cancelling a stopped job erases what it keeps and leaves its recorded outcome.
        var cancelled = ledger.status(job.id());
        assertThat(cancelled.state()).isEqualTo(CdsExportState.REVIEW_REQUIRED);
        assertThat(cancelled.safeCode()).isEqualTo("CDS_EXPORT_UNMAPPED_DATA");
        assertThat(cancelled.cancelRequested()).isTrue();
        // Nothing is kept any more.
        assertThat(cancelled.keptCharts()).isZero();
        assertThat(cancelled.keptUntil()).isNull();
        ledger.cancel(job.id(), operatorKey());
        // Due for the next retention sweep at once, which erases the attempt whole.
        assertThat(ledger.expiredArtifacts(16)).contains(job.id());
        var cleanup = ledger.beginCleanup(job.id(), lease.epoch());
        assertThat(cleanup).isNotNull();
        ledger.finishCleanup(cleanup, true);
        assertThat(attemptState(job.id(), lease.epoch())).isEqualTo("PURGED");
        assertThat(eventCodes(job.id(), "CHARTS_ERASED")).containsExactly("CDS_EXPORT_CHARTS_ERASED_2");
        assertThat(
                        sql.queryForObject(
                                "select count(*) from cds_export_attempt where run_id=? and"
                                        + " checkpoint_member is not null",
                                Long.class,
                                job.id()))
                .isZero();
    }

    @Test
    void shouldEraseKeptCharts_whenTheirSevenDaysHavePassed() {
        var job = ledger.accept(document("recipient"));
        var lease = ledger.claim(job.id(), COMPATIBLE);
        ledger.recordCheckpoint(lease, pointer('1', 4), 0);
        ledger.stop(lease, CdsExportState.FAILED, "CDS_EXPORT_IO_FAILED");
        assertThat(ledger.beginCleanup(job.id(), lease.epoch())).isNull();
        // Seven days later.
        sql.update(
                "update cds_export_attempt set expires_at=? where run_id=?",
                utcTimestamp(Instant.now().minusSeconds(1)),
                job.id());
        assertThat(ledger.expiredArtifacts(16)).contains(job.id());
        assertThat(ledger.untrimmed(16)).extracting(CdsExportLedgerService.Untrimmed::runId)
                .doesNotContain(job.id());
        var cleanup = ledger.beginCleanup(job.id(), lease.epoch());
        ledger.finishCleanup(cleanup, true);
        assertThat(eventCodes(job.id(), "CHARTS_ERASED")).containsExactly("CDS_EXPORT_CHARTS_ERASED_4");
    }

    @Test
    void shouldKeepAReleasedAttemptsCharts_forTheAttemptClaimedNext() {
        var job = ledger.accept(document("recipient"));
        var first = ledger.claim(job.id(), COMPATIBLE);
        ledger.recordCheckpoint(first, pointer('1', 1), 0);
        ledger.release(first);
        assertThat(attemptState(job.id(), first.epoch())).isEqualTo("KEEPING");
        var second = ledger.claim(job.id(), COMPATIBLE);
        assertThat(second).isNotNull();
        assertThat(attemptState(job.id(), first.epoch())).isEqualTo("KEEPING");
        assertThat(ledger.expiredArtifacts(16)).doesNotContain(job.id());
    }

    @Test
    void shouldKeepAnOrphanedAttemptsCharts_untilItsOwnCeilingWhenTheJobIsClaimedAgain() {
        var job = ledger.accept(document("recipient"));
        var orphan = ledger.claim(job.id(), COMPATIBLE);
        ledger.recordCheckpoint(orphan, pointer('1', 6), 0);
        var ceiling = attemptExpiry(job.id(), orphan.epoch());
        // The worker is lost: its lease runs out and nothing records an outcome.
        sql.update(
                "update cds_export_run set lease_until=? where id=?",
                utcTimestamp(Instant.now().minusSeconds(1)),
                job.id());
        var next = ledger.claim(job.id(), COMPATIBLE);
        assertThat(next.epoch()).isEqualTo(orphan.epoch() + 1);
        assertThat(attemptState(job.id(), orphan.epoch())).isEqualTo("KEEPING");
        assertThat(attemptExpiry(job.id(), orphan.epoch())).isEqualTo(ceiling);
        assertThat(eventCodes(job.id(), "CHARTS_KEPT")).containsExactly("CDS_EXPORT_CHARTS_KEPT_6");
    }

    @Test
    void shouldTrimAKeptAttemptOnce_andRejectOneWhoseCheckpointCannotBeTrusted() {
        var job = ledger.accept(document("recipient"));
        var lease = ledger.claim(job.id(), COMPATIBLE);
        ledger.recordCheckpoint(lease, pointer('1', 2), 1);
        ledger.stop(lease, CdsExportState.FAILED, "CDS_EXPORT_IO_FAILED");
        assertThat(ledger.untrimmed(16))
                .contains(new CdsExportLedgerService.Untrimmed(job.id(), lease.epoch()));
        var trim = ledger.beginTrim(job.id(), lease.epoch());
        assertThat(trim.pointer()).isEqualTo(pointer('1', 2));
        // A trim is exclusive with the attempt's erasure and with a second trim.
        assertThat(ledger.beginTrim(job.id(), lease.epoch())).isNull();
        ledger.trimCheckpoint(trim);
        ledger.finishTrim(trim, CdsExportLedgerService.TrimOutcome.TRIMMED);
        assertThat(attemptState(job.id(), lease.epoch())).isEqualTo("KEPT");
        assertThat(ledger.beginTrim(job.id(), lease.epoch())).isNull();
        assertThatThrownBy(() -> ledger.finishTrim(trim, CdsExportLedgerService.TrimOutcome.TRIMMED))
                .hasMessage("CDS_EXPORT_CLEANUP_FENCED");

        var other = ledger.accept(document("recipient", "untrusted-checkpoint"));
        var stopped = ledger.claim(other.id(), COMPATIBLE);
        ledger.recordCheckpoint(stopped, pointer('2', 1), 0);
        ledger.stop(stopped, CdsExportState.FAILED, "CDS_EXPORT_IO_FAILED");
        var rejected = ledger.beginTrim(other.id(), stopped.epoch());
        ledger.finishTrim(rejected, CdsExportLedgerService.TrimOutcome.REJECTED);
        assertThat(ledger.expiredArtifacts(100)).contains(other.id());
        assertThat(eventCodes(other.id(), "CHECKPOINT_REJECTED"))
                .containsExactly("CDS_EXPORT_CHART_CHECKPOINT_INVALID");
    }

    @Test
    void shouldRollbackAttemptCreation_whenItsClaimAuditFails() {
        var job = ledger.accept(document("recipient"));
        audit.failNext();
        assertThatThrownBy(() -> ledger.claim(job.id(), COMPATIBLE))
                .hasMessage("SYNTHETIC_AUDIT_FAILED");
        assertThat(
                        sql.queryForObject(
                                "select count(*) from cds_export_attempt where run_id=?",
                                Long.class,
                                job.id()))
                .isZero();
        assertThat(ledger.status(job.id()).state()).isEqualTo(CdsExportState.ACCEPTED);
    }

    @Test
    void shouldRecoverTheSameRunAndUnknownTotals_forAnIdenticalSubmission() {
        var document = document("recipient");
        var first = ledger.accept(document);
        var second = ledger.accept(document);
        assertThat(second.id()).isEqualTo(first.id());
        assertThat(second.totalPatients()).isNull();
        assertThat(second.artifactAvailable()).isFalse();
        assertThat(second.state()).isEqualTo(CdsExportState.ACCEPTED);
        assertThat(
                        sql.queryForObject(
                                "select count(*) from cds_export_event where run_id=?",
                                Long.class,
                                first.id()))
                .isEqualTo(1);
    }

    @Test
    void shouldRefuseChangedIntent_insteadOfReusingAnotherSubmission() {
        ledger.accept(document("recipient"));
        assertThatThrownBy(() -> ledger.accept(document("another")))
                .hasMessage("CDS_EXPORT_SUBMISSION_CONFLICT");
        assertThat(
                        sql.queryForObject(
                                "select count(*) from cds_export_run where operator=?",
                                Long.class,
                                operatorKey()))
                .isEqualTo(1);
    }

    @Test
    void shouldRetainVersionTwoStorageBindings_andRefuseInconsistentProtocolDocuments() {
        var original = document("recipient");
        var binding =
                new io.github.carlos_emr.carlos.demographic.cdsexport.dto
                        .CdsExportStorageBindingDto("primary", "active", "e".repeat(64));
        var current =
                new CdsExportJobDocumentDto(
                        2,
                        original.actor(),
                        original.command(),
                        original.compatibilityDigest(),
                        original.senderNamespace(),
                        original.recipientFingerprint(),
                        original.auditPlanDigest(),
                        binding);
        var accepted = ledger.accept(current);
        assertThat(ledger.document(accepted.id())).isEqualTo(current);
        assertThat(ledger.claim(accepted.id(), COMPATIBLE).document().storage()).isEqualTo(binding);
        assertThatThrownBy(
                        () ->
                                ledger.accept(
                                        new CdsExportJobDocumentDto(
                                                1,
                                                original.actor(),
                                                original.command(),
                                                original.compatibilityDigest(),
                                                original.senderNamespace(),
                                                original.recipientFingerprint(),
                                                original.auditPlanDigest(),
                                                binding)))
                .hasMessage("CDS_EXPORT_JOB_DOCUMENT_INVALID");
        assertThatThrownBy(
                        () ->
                                ledger.accept(
                                        new CdsExportJobDocumentDto(
                                                2,
                                                original.actor(),
                                                original.command(),
                                                original.compatibilityDigest(),
                                                original.senderNamespace(),
                                                original.recipientFingerprint(),
                                                original.auditPlanDigest())))
                .hasMessage("CDS_EXPORT_JOB_DOCUMENT_INVALID");
        assertThat(
                        sql.queryForObject(
                                "select count(*) from cds_export_run where operator=?",
                                Long.class,
                                operatorKey()))
                .isEqualTo(1);
    }

    @Test
    void shouldPreserveTheObservedCancelRevision_acrossACommittedLeaseHeartbeat() throws Exception {
        var job = ledger.accept(document("recipient"));
        var lease = ledger.claim(job.id(), COMPATIBLE);
        var observed = ledger.status(job.id());
        var before =
                sql.queryForObject(
                        "select lease_until from cds_export_run where id=?",
                        this::ledgerInstant,
                        job.id());
        Thread.sleep(1100);
        ledger.checkpoint(lease);
        var renewed = ledger.status(job.id());
        assertThat(renewed.revision()).isEqualTo(observed.revision());
        assertThat(renewed.updatedAt()).isAfter(observed.updatedAt());
        assertThat(
                        sql.queryForObject(
                                "select lease_until from cds_export_run where id=?",
                                this::ledgerInstant,
                                job.id()))
                .isAfter(before);
        ledger.cancel(job.id(), operatorKey(), observed.revision());
        assertThat(ledger.status(job.id()).cancelRequested()).isTrue();
        assertThatThrownBy(() -> ledger.checkpoint(lease))
                .isInstanceOf(java.util.concurrent.CancellationException.class);
    }

    @Test
    void shouldRejectAStaleBrowserControl_withoutChangingTheNewerAttempt() {
        var job = ledger.accept(document("recipient"));
        ledger.cancel(job.id(), operatorKey(), job.revision());
        var cancelled = ledger.status(job.id());
        ledger.resume(job.id(), operatorKey(), COMPATIBLE, cancelled.revision());
        var resumed = ledger.status(job.id());
        assertThatThrownBy(() -> ledger.cancel(job.id(), operatorKey(), job.revision()))
                .isInstanceOf(
                        io.github.carlos_emr.carlos.demographic.cdsexport.support
                                .CdsExportStaleControlException.class);
        assertThatThrownBy(
                        () ->
                                ledger.resume(
                                        job.id(), operatorKey(), COMPATIBLE, cancelled.revision()))
                .isInstanceOf(
                        io.github.carlos_emr.carlos.demographic.cdsexport.support
                                .CdsExportStaleControlException.class);
        assertThat(ledger.status(job.id())).isEqualTo(resumed);
        assertThat(
                        sql.queryForObject(
                                "select count(*) from cds_export_event where run_id=?",
                                Long.class,
                                job.id()))
                .isEqualTo(4);
    }

    @Test
    void shouldRefreshAnOpenViewEntity_beforeCheckingTheLockedControlRevision() throws Exception {
        var job = ledger.accept(document("recipient"));
        var factory = context.getBean(EntityManagerFactory.class);
        var view = factory.createEntityManager();
        org.springframework.transaction.support.TransactionSynchronizationManager.bindResource(
                factory, new org.springframework.orm.jpa.EntityManagerHolder(view));
        try (var external = Executors.newSingleThreadExecutor()) {
            var cached = view.find(CdsExportRun.class, job.id());
            assertThat(cached.getRevision()).isEqualTo(job.revision());
            external.submit(() -> ledger.cancel(job.id(), operatorKey()))
                    .get(5, java.util.concurrent.TimeUnit.SECONDS);
            assertThat(cached.getRevision()).isEqualTo(job.revision());
            assertThatThrownBy(
                            () ->
                                    ledger.resume(
                                            job.id(), operatorKey(), COMPATIBLE, job.revision()))
                    .isInstanceOf(
                            io.github.carlos_emr.carlos.demographic.cdsexport.support
                                    .CdsExportStaleControlException.class);
            assertThat(
                            sql.queryForObject(
                                    "select state from cds_export_run where id=?",
                                    String.class,
                                    job.id()))
                    .isEqualTo("CANCELLED");
        } finally {
            org.springframework.transaction.support.TransactionSynchronizationManager
                    .unbindResource(factory);
            view.close();
        }
    }

    @Test
    void shouldRetireOnlyTheExpiredOwnGeneration_withoutReplacingALiveOrNewerWorker() {
        var job = ledger.accept(document("recipient"));
        var first = ledger.claim(job.id(), COMPATIBLE);
        assertThat(ledger.retireExpiredLease(first)).isFalse();
        sql.update(
                "update cds_export_run set lease_until=? where id=?",
                utcTimestamp(Instant.EPOCH),
                job.id());
        var second = ledger.claim(job.id(), COMPATIBLE);
        assertThat(ledger.retireExpiredLease(first)).isFalse();
        assertThat(ledger.status(job.id()).state()).isEqualTo(CdsExportState.DISCOVERING);
        sql.update(
                "update cds_export_run set lease_until=? where id=?",
                utcTimestamp(Instant.EPOCH),
                job.id());
        assertThat(ledger.retireExpiredLease(second)).isTrue();
        assertThat(ledger.status(job.id()).state()).isEqualTo(CdsExportState.REVIEW_REQUIRED);
        assertThat(ledger.status(job.id()).safeCode())
                .isEqualTo("CDS_EXPORT_EXECUTION_LEASE_EXPIRED");
        assertThat(ledger.pending(100)).doesNotContain(job.id());
    }

    @Test
    void shouldPageNewestSavedJobs_byCreationTimeAndIdentifierWithinTheOwner() {
        var older = ledger.accept(document("recipient", "older"));
        var first = ledger.accept(document("recipient", "first"));
        var second = ledger.accept(document("recipient", "second"));
        sql.update(
                "update cds_export_run set created_at=? where operator=?",
                utcTimestamp(Instant.parse("2026-01-02T00:00:00Z")),
                operatorKey());
        sql.update(
                "update cds_export_run set created_at=? where id=?",
                utcTimestamp(Instant.parse("2026-01-01T00:00:00Z")),
                older.id());
        var tied =
                java.util.stream.Stream.of(first.id(), second.id())
                        .sorted(java.util.Comparator.reverseOrder())
                        .toList();
        assertThat(ledger.history(operatorKey(), "", 1))
                .extracting(row -> row.id())
                .containsExactly(tied.get(0));
        assertThat(ledger.history(operatorKey(), tied.get(0), 10))
                .extracting(row -> row.id())
                .containsExactly(tied.get(1), older.id());
        assertThatThrownBy(() -> ledger.history("unix:foreign", first.id(), 10))
                .hasMessage("CDS_EXPORT_HISTORY_CURSOR_INVALID");
        assertThatThrownBy(() -> ledger.history(operatorKey(), UUID.randomUUID().toString(), 10))
                .hasMessage("CDS_EXPORT_HISTORY_CURSOR_INVALID");
    }

    @Test
    void shouldRecordUnconfirmedCompletion_whenCiphertextWasWrittenButFinalConfirmationFailed()
            throws Exception {
        var ready = readyArtifact();
        var download = ledger.beginDownload(ready.lease().runId(), operatorKey());
        ledger.finishDownload(download, false, true);
        assertThat(
                        sql.queryForList(
                                "select event_type from cds_export_event where run_id=?",
                                String.class,
                                ready.lease().runId()))
                .contains("DOWNLOAD_COMPLETION_UNCONFIRMED")
                .doesNotContain("DOWNLOAD_COMPLETE", "DOWNLOAD_STOPPED");
    }

    @Test
    void shouldMakeCancelledPackagesDueForCleanup_withoutWaitingForTheOriginalRetention()
            throws Exception {
        var ready = readyArtifact();
        var id = ready.lease().runId();
        ledger.cancel(id, operatorKey());
        assertThat(ledger.expiredArtifacts(100)).contains(id);
        assertThat(ledger.beginCleanup(id, ready.lease().epoch())).isNotNull();
    }

    @Test
    void shouldKeepBrowserCancelRevisionValid_acrossPreparedArtifactRetention() throws Exception {
        var fixture = artifactFixture();
        var id = fixture.lease().runId();
        long revision = ledger.status(id).revision();
        ledger.retainPrepared(fixture.lease(), fixture.prepared());
        assertThat(ledger.status(id).revision()).isEqualTo(revision);
        ledger.cancel(id, operatorKey(), revision);
        assertThat(ledger.status(id).cancelRequested()).isTrue();
    }

    @Test
    void shouldQuarantineUnreadableWaitingIntent_withoutRetryingItForever() {
        var job = ledger.accept(document("recipient"));
        sql.update("update cds_export_run set request_document=? where id=?", "null", job.id());
        assertThat(ledger.rejectUnreadableIntent(job.id())).isTrue();
        assertThat(ledger.status(job.id()).safeCode()).isEqualTo("CDS_EXPORT_JOB_DOCUMENT_INVALID");
        assertThat(ledger.pending(100)).doesNotContain(job.id());
    }

    @Test
    void shouldFenceExpiredWorkers_whenASecondNodeClaimsTheJob() {
        var job = ledger.accept(document("recipient"));
        var first = ledger.claim(job.id(), COMPATIBLE);
        assertThat(ledger.claim(job.id(), COMPATIBLE)).isNull();
        sql.update(
                "update cds_export_run set lease_until=? where id=?",
                utcTimestamp(Instant.parse("2000-01-01T00:00:00Z")),
                job.id());
        var second = ledger.claim(job.id(), COMPATIBLE);
        assertThat(second.epoch()).isEqualTo(first.epoch() + 1);
        assertThat(second.token()).isNotEqualTo(first.token());
        assertThatThrownBy(() -> ledger.checkpoint(first)).hasMessage("CDS_EXPORT_OWNER_FENCED");
        assertThatThrownBy(() -> ledger.stop(first, CdsExportState.FAILED, "CDS_EXPORT_FAILURE"))
                .hasMessage("CDS_EXPORT_OWNER_FENCED");
        ledger.checkpoint(second);
    }

    @Test
    void shouldPersistCancellation_andRequireExplicitResumeBeforeAnotherAttempt() {
        var job = ledger.accept(document("recipient"));
        var lease = ledger.claim(job.id(), COMPATIBLE);
        ledger.cancel(job.id(), operatorKey());
        assertThatThrownBy(() -> ledger.checkpoint(lease)).hasMessage("CDS_EXPORT_CANCELLED");
        ledger.stop(lease, CdsExportState.FAILED, "CDS_EXPORT_FAILURE");
        assertThat(ledger.status(job.id()).state()).isEqualTo(CdsExportState.CANCELLED);
        assertThat(ledger.pending(100)).doesNotContain(job.id());
        ledger.resume(job.id(), operatorKey(), COMPATIBLE);
        var resumed = ledger.claim(job.id(), COMPATIBLE);
        assertThat(resumed.epoch()).isEqualTo(2);
        assertThat(ledger.status(job.id()).cancelRequested()).isFalse();
    }

    @Test
    void shouldRollbackTheRun_whenStrictAuditInsertionFails() {
        audit.failNext();
        assertThatThrownBy(() -> ledger.accept(document("recipient")))
                .hasMessage("SYNTHETIC_AUDIT_FAILED");
        assertThat(
                        sql.queryForObject(
                                "select count(*) from cds_export_run where operator=?",
                                Long.class,
                                operatorKey()))
                .isZero();
        var job = ledger.accept(document("recipient"));
        var lease = ledger.claim(job.id(), COMPATIBLE);
        audit.failNext();
        assertThatThrownBy(() -> ledger.stop(lease, CdsExportState.FAILED, "CDS_EXPORT_FAILURE"))
                .hasMessage("SYNTHETIC_AUDIT_FAILED");
        assertThat(ledger.status(job.id()).state()).isEqualTo(CdsExportState.DISCOVERING);
    }

    @Test
    void shouldRecoverDurableAcceptance_afterARealCommitLosesItsAcknowledgement() {
        commits.loseAcknowledgement = true;
        assertThatThrownBy(() -> ledger.accept(document("recipient")))
                .hasMessage("SYNTHETIC_LOST_ACKNOWLEDGEMENT");
        var recovered = ledger.submission(operatorKey(), "fixture");
        assertThat(ledger.accept(document("recipient")).id()).isEqualTo(recovered.id());
        assertThat(
                        sql.queryForObject(
                                "select count(*) from cds_export_event where run_id=?",
                                Long.class,
                                recovered.id()))
                .isEqualTo(1);
    }

    @Test
    void shouldRefuseUnvalidatedReadyTransitions_andIncompatibleRuntimeRecovery() {
        var job = ledger.accept(document("recipient"));
        var lease = ledger.claim(job.id(), COMPATIBLE);
        assertThatThrownBy(() -> ledger.phase(lease, CdsExportState.READY))
                .hasMessage("CDS_EXPORT_PHASE_INVALID");
        assertThatThrownBy(() -> ledger.phase(lease, CdsExportState.CAPTURING))
                .hasMessage("CDS_EXPORT_SELECTION_NOT_SEALED");
        assertThatThrownBy(() -> ledger.phase(lease, CdsExportState.SERIALIZING))
                .hasMessage("CDS_EXPORT_PHASE_INVALID");
        ledger.stop(lease, CdsExportState.FAILED, "CDS_EXPORT_FAILURE");
        assertThatThrownBy(() -> ledger.resume(job.id(), operatorKey(), "b".repeat(64)))
                .hasMessage("CDS_EXPORT_RUNTIME_CHANGED");
    }

    @Test
    void shouldAdmitOneOwner_underConcurrentPhysicalTransactions() throws Exception {
        var job = ledger.accept(document("recipient"));
        var barrier = new CyclicBarrier(2);
        try (var workers = Executors.newFixedThreadPool(2)) {
            var first =
                    workers.submit(
                            () -> {
                                barrier.await();
                                return ledger.claim(job.id(), COMPATIBLE);
                            });
            var second =
                    workers.submit(
                            () -> {
                                barrier.await();
                                return ledger.claim(job.id(), COMPATIBLE);
                            });
            assertThat(
                            java.util.stream.Stream.of(first.get(), second.get())
                                    .filter(java.util.Objects::nonNull)
                                    .count())
                    .isEqualTo(1);
        }
    }

    @Test
    void shouldRejectCorruptedJobBindings_withoutStartingAnAttempt() {
        var job = ledger.accept(document("recipient"));
        sql.update(
                "update cds_export_run set request_digest=? where id=?", "b".repeat(64), job.id());
        assertThatThrownBy(() -> ledger.claim(job.id(), COMPATIBLE))
                .hasMessage("CDS_EXPORT_JOB_DOCUMENT_INVALID");
        assertThat(ledger.status(job.id()).workerOwned()).isFalse();
    }

    @Test
    void shouldPreserveAVerifiedUnixMachineAccount_acrossAcceptanceObservationAndControl() {
        operator = "cds-fixture$";
        var job = ledger.accept(document("recipient"));
        assertThat(ledger.submission(operatorKey(), "fixture").id()).isEqualTo(job.id());
        assertThat(ledger.history(operatorKey(), "", 10))
                .extracting(
                        io.github.carlos_emr.carlos.demographic.cdsexport.dto.CdsExportJobDto::id)
                .contains(job.id());
        ledger.cancel(job.id(), operatorKey());
        assertThat(ledger.status(job.id()).state()).isEqualTo(CdsExportState.CANCELLED);
    }

    @Test
    void shouldPreserveTheRecordedFailure_whenCancellationArrivesAfterTheAttemptStopped() {
        var job = ledger.accept(document("recipient"));
        var lease = ledger.claim(job.id(), COMPATIBLE);
        ledger.stop(lease, CdsExportState.FAILED, "CDS_EXPORT_FAILURE");
        assertThatThrownBy(() -> ledger.cancel(job.id(), operatorKey()))
                .hasMessage("CDS_EXPORT_CANCEL_INVALID");
        assertThat(ledger.status(job.id()).state()).isEqualTo(CdsExportState.FAILED);
        assertThat(ledger.status(job.id()).safeCode()).isEqualTo("CDS_EXPORT_FAILURE");
    }

    @Test
    void shouldKeepIdenticallyNamedUnixAndWebOperators_inDistinctSubmissionNamespaces() {
        operator = "web-7";
        var unixDocument = document("recipient");
        var unix = ledger.accept(unixDocument);
        var webDocument =
                new CdsExportJobDocumentDto(
                        1,
                        new CdsExportActorDto("web-7", "999998", 7, null),
                        unixDocument.command(),
                        COMPATIBLE,
                        unixDocument.senderNamespace(),
                        unixDocument.recipientFingerprint(),
                        unixDocument.auditPlanDigest());
        var web = ledger.accept(webDocument);
        try {
            assertThat(web.id()).isNotEqualTo(unix.id());
            assertThat(ledger.submission("web:7", "fixture").id()).isEqualTo(web.id());
            assertThat(ledger.submission("unix:web-7", "fixture").id()).isEqualTo(unix.id());
            assertThat(ledger.history("unix:web-7", "", 10))
                    .extracting(
                            io.github.carlos_emr.carlos.demographic.cdsexport.dto.CdsExportJobDto
                                    ::id)
                    .containsExactly(unix.id());
        } finally {
            sql.update("delete from cds_export_event where run_id=?", web.id());
            sql.update("delete from cds_export_run where id=?", web.id());
        }
    }

    @Test
    void shouldReleaseAnInterruptedAttempt_withoutCancellingIntentOrRetainingStaleProgress() {
        var job = ledger.accept(document("recipient"));
        var lease = ledger.claim(job.id(), COMPATIBLE);
        sql.update(
                "update cds_export_run set"
                    + " expected_patients=2,processed_patients=1,cohort_digest=?,selected_at=CURRENT_TIMESTAMP"
                    + " where id=?",
                "a".repeat(64),
                job.id());
        ledger.release(lease);
        var waiting = ledger.status(job.id());
        assertThat(waiting.state()).isEqualTo(CdsExportState.ACCEPTED);
        assertThat(waiting.cancelRequested()).isFalse();
        assertThat(waiting.totalPatients()).isNull();
        assertThat(waiting.processedPatients()).isZero();
        assertThatThrownBy(() -> ledger.checkpoint(lease)).hasMessage("CDS_EXPORT_OWNER_FENCED");
        assertThat(ledger.claim(job.id(), COMPATIBLE).epoch()).isEqualTo(lease.epoch() + 1);
    }

    @Test
    void shouldHonorDurableCancellation_whenAnInterruptedWorkerRelinquishesOwnership() {
        var job = ledger.accept(document("recipient"));
        var lease = ledger.claim(job.id(), COMPATIBLE);
        ledger.cancel(job.id(), operatorKey());
        ledger.release(lease);
        assertThat(ledger.status(job.id()).state()).isEqualTo(CdsExportState.CANCELLED);
    }

    @Test
    void shouldRejectAMismatchedAcceptedActorScope_beforeRecordingAnyJob() {
        var valid = document("recipient");
        var changed =
                new CdsExportJobDocumentDto(
                        1,
                        new CdsExportActorDto(operator, "100", null, null),
                        valid.command(),
                        valid.compatibilityDigest(),
                        valid.senderNamespace(),
                        valid.recipientFingerprint(),
                        valid.auditPlanDigest());
        assertThatThrownBy(() -> ledger.accept(changed))
                .hasMessage("CDS_EXPORT_JOB_DOCUMENT_INVALID");
        assertThat(ledger.history(operatorKey(), "", 10)).isEmpty();
    }

    @Test
    void shouldRequireADurableCancelRequest_beforeAnEngineCanMarkIntentCancelled() {
        var job = ledger.accept(document("recipient"));
        var lease = ledger.claim(job.id(), COMPATIBLE);
        assertThatThrownBy(
                        () -> ledger.stop(lease, CdsExportState.CANCELLED, "CDS_EXPORT_CANCELLED"))
                .hasMessage("CDS_EXPORT_DURABLE_CANCEL_REQUIRED");
        assertThat(ledger.status(job.id()).state()).isEqualTo(CdsExportState.DISCOVERING);
    }

    @Test
    void shouldRetainMetadataOwnershipAndCancellation_whenClinicalIntentCannotBeDeserialized() {
        var job = ledger.accept(document("recipient"));
        sql.update(
                "update cds_export_run set request_document=? where id=?",
                "not-valid-intent",
                job.id());
        var owner = ledger.owner(job.id());
        assertThat(owner.operatorKey()).isEqualTo(operatorKey());
        assertThat(owner.providerNo()).isEqualTo("999998");
        assertThat(owner.facilityHint()).isNull();
        assertThatThrownBy(() -> ledger.document(job.id()))
                .hasMessage("CDS_EXPORT_JOB_DOCUMENT_INVALID");
        ledger.cancel(job.id(), operatorKey());
        assertThat(ledger.status(job.id()).state()).isEqualTo(CdsExportState.CANCELLED);
    }

    @Test
    void shouldRejectAmbientTransactions_beforePerformingMetadataWork() {
        var transaction = new TransactionTemplate(commits);
        assertThatThrownBy(
                        () -> transaction.execute(status -> ledger.accept(document("recipient"))))
                .hasMessage("CDS_EXPORT_AMBIENT_TRANSACTION_REFUSED");
    }

    @Test
    void shouldObserveDurableCancellation_fromInsideAStableSourceReadSnapshot() throws Exception {
        var job = ledger.accept(document("recipient"));
        var lease = ledger.claim(job.id(), COMPATIBLE);
        var sourceRead = new TransactionTemplate(commits);
        sourceRead.setReadOnly(true);
        sourceRead.setIsolationLevel(TransactionDefinition.ISOLATION_REPEATABLE_READ);
        try (var external = Executors.newSingleThreadExecutor()) {
            sourceRead.execute(
                    status -> {
                        assertThat(
                                        sql.queryForObject(
                                                "select cancel_requested from cds_export_run where"
                                                        + " id=?",
                                                Boolean.class,
                                                job.id()))
                                .isFalse();
                        ledger.captureCheckpoint(lease);
                        try {
                            external.submit(() -> ledger.cancel(job.id(), operatorKey()))
                                    .get(5, java.util.concurrent.TimeUnit.SECONDS);
                        } catch (Exception failed) {
                            throw new IllegalStateException(failed);
                        }
                        assertThat(
                                        sql.queryForObject(
                                                "select cancel_requested from cds_export_run where"
                                                        + " id=?",
                                                Boolean.class,
                                                job.id()))
                                .isFalse();
                        assertThatThrownBy(() -> ledger.captureCheckpoint(lease))
                                .hasMessage("CDS_EXPORT_CANCELLED");
                        return null;
                    });
        }
        assertThat(ledger.status(job.id()).cancelRequested()).isTrue();
    }

    @Test
    void shouldRestrictTheCaptureProbe_toAnExplicitReadOnlyTransaction() {
        var job = ledger.accept(document("recipient"));
        var lease = ledger.claim(job.id(), COMPATIBLE);
        assertThatThrownBy(() -> ledger.captureCheckpoint(lease))
                .hasMessage("CDS_EXPORT_READ_CAPTURE_TRANSACTION_REQUIRED");
        var ordinaryWrite = new TransactionTemplate(commits);
        assertThatThrownBy(
                        () ->
                                ordinaryWrite.execute(
                                        status -> {
                                            ledger.captureCheckpoint(lease);
                                            return null;
                                        }))
                .hasMessage("CDS_EXPORT_READ_CAPTURE_TRANSACTION_REQUIRED");
    }

    @org.junit.jupiter.api.io.TempDir java.nio.file.Path cohortRoot;

    @Test
    void shouldDurablySealTheExactVerifiedCohort_andRecoverItsPointerWithoutClinicalPublication()
            throws Exception {
        var lease = boundLease();
        var fixture = preparedCohort(lease);
        assertThatThrownBy(() -> ledger.cohort(lease))
                .hasMessage("CDS_EXPORT_SELECTION_NOT_SEALED");
        ledger.sealSelection(lease, fixture.sealed());
        var status = ledger.status(lease.runId());
        assertThat(status.state()).isEqualTo(CdsExportState.CAPTURING);
        assertThat(status.totalPatients()).isEqualTo(1L);
        assertThat(status.processedPatients()).isZero();
        assertThat(status.artifactAvailable()).isFalse();
        assertThat(status.complete()).isFalse();
        assertThat(ledger.cohort(lease)).isEqualTo(fixture.sealed().member());
        try (var cursor = fixture.service().open(lease, cohortControl(lease))) {
            assertThat(cursor.next().patient()).isEqualTo(27);
            assertThat(cursor.next()).isNull();
            assertThat(cursor.complete()).isTrue();
        }
        ledger.sealSelection(lease, fixture.sealed());
        assertThat(
                        sql.queryForObject(
                                "select count(*) from cds_export_event where run_id=? and"
                                        + " event_type='SELECTION_SEALED'",
                                Long.class,
                                lease.runId()))
                .isEqualTo(1);
    }

    @Test
    void shouldRecoverTheSameCohort_afterACommittedSealLosesItsAcknowledgement() throws Exception {
        var lease = boundLease();
        var fixture = preparedCohort(lease);
        commits.loseAcknowledgement = true;
        assertThatThrownBy(() -> ledger.sealSelection(lease, fixture.sealed()))
                .hasMessage("SYNTHETIC_LOST_ACKNOWLEDGEMENT");
        assertThat(ledger.status(lease.runId()).state()).isEqualTo(CdsExportState.CAPTURING);
        ledger.sealSelection(lease, fixture.sealed());
        assertThat(ledger.cohort(lease)).isEqualTo(fixture.sealed().member());
        assertThat(
                        sql.queryForObject(
                                "select count(*) from cds_export_event where run_id=? and"
                                        + " event_type='SELECTION_SEALED'",
                                Long.class,
                                lease.runId()))
                .isEqualTo(1);
    }

    @Test
    void shouldRollbackASeal_whenItsAuditFailsAndRefuseReplacingAnAlreadySealedSelection()
            throws Exception {
        var lease = boundLease();
        var fixture = preparedCohort(lease);
        audit.failNext();
        assertThatThrownBy(() -> ledger.sealSelection(lease, fixture.sealed()))
                .hasMessage("SYNTHETIC_AUDIT_FAILED");
        assertThat(ledger.status(lease.runId()).state()).isEqualTo(CdsExportState.DISCOVERING);
        assertThat(ledger.status(lease.runId()).totalPatients()).isNull();
        ledger.sealSelection(lease, fixture.sealed());
        var replacement = preparedCohort(lease);
        assertThatThrownBy(() -> ledger.sealSelection(lease, replacement.sealed()))
                .hasMessage("CDS_EXPORT_SELECTION_ALREADY_SEALED");
        assertThat(ledger.cohort(lease)).isEqualTo(fixture.sealed().member());
    }

    @Test
    void shouldFenceASealedCohort_afterTakeoverAndResetItsDurableEvidence() throws Exception {
        var first = boundLease();
        var fixture = preparedCohort(first);
        ledger.sealSelection(first, fixture.sealed());
        sql.update(
                "update cds_export_run set lease_until=? where id=?",
                utcTimestamp(Instant.parse("2000-01-01T00:00:00Z")),
                first.runId());
        var successor = ledger.claim(first.runId(), COMPATIBLE);
        assertThatThrownBy(() -> ledger.sealSelection(first, fixture.sealed()))
                .hasMessage("CDS_EXPORT_OWNER_FENCED");
        assertThatThrownBy(() -> ledger.sealSelection(successor, fixture.sealed()))
                .hasMessage("CDS_EXPORT_COHORT_SCOPE_MISMATCH");
        assertThatThrownBy(() -> ledger.cohort(successor))
                .hasMessage("CDS_EXPORT_SELECTION_NOT_SEALED");
        assertThat(ledger.status(first.runId()).totalPatients()).isNull();
    }

    @Test
    void shouldRetainPreparedAndEncryptedEvidence_withoutMakingTheArtifactAvailable()
            throws Exception {
        var f = artifactFixture();
        var context = ledger.retainPrepared(f.lease(), f.prepared());
        assertThat(context.encrypted()).isFalse();
        ledger.retainPrepared(f.lease(), f.prepared());
        assertThat(
                        sql.queryForObject(
                                "select count(*) from cds_export_event where run_id=? and"
                                        + " event_type='PACKAGE_RETAINED'",
                                Long.class,
                                f.lease().runId()))
                .isEqualTo(1);
        ledger.phase(f.lease(), CdsExportState.ENCRYPTING);
        var encrypted = ledger.retainEncrypted(f.lease(), f.encrypted());
        assertThat(encrypted.encrypted()).isTrue();
        assertThat(ledger.status(f.lease().runId()).artifactAvailable()).isFalse();
        assertThat(
                        sql.queryForObject(
                                "select state from cds_export_attempt where run_id=?",
                                String.class,
                                f.lease().runId()))
                .isEqualTo("ENCRYPTED");
    }

    @Test
    void shouldRecordHeldPatientsOnce_andNameThemInTheDiagnosticReport() throws Exception {
        var held =
                List.of(
                        new io.github.carlos_emr.carlos.demographic.cdsexport.dto
                                .CdsExportHeldPatientDto(28, "CDS_EXPORT_UNMAPPED_DATA"));
        var f = artifactFixture(List.of(27, 28), held);
        ledger.retainPrepared(f.lease(), f.prepared());
        ledger.retainPrepared(f.lease(), f.prepared());
        ledger.phase(f.lease(), CdsExportState.ENCRYPTING);
        ledger.retainEncrypted(f.lease(), f.encrypted());
        assertThat(
                        sql.queryForList(
                                "select concat(epoch,':',demographic_no,':',safe_code) from"
                                        + " cds_export_held_patient where run_id=?",
                                String.class,
                                f.lease().runId()))
                .containsExactly(f.lease().epoch() + ":28:CDS_EXPORT_UNMAPPED_DATA");
        assertThat(ledger.status(f.lease().runId()).blockedPatients()).isEqualTo(1);
        var report = ledger.diagnostic(f.lease().runId());
        assertThat(report.heldPatients())
                .containsExactly(
                        new io.github.carlos_emr.carlos.demographic.cdsexport.dto
                                .CdsExportDiagnosticDto.Held(28, "CDS_EXPORT_UNMAPPED_DATA"));
        assertThat(new com.fasterxml.jackson.databind.ObjectMapper().writeValueAsString(report))
                .contains("\"heldPatients\":[{\"patient\":28,\"safeCode\":\"CDS_EXPORT_UNMAPPED_DATA\"}]");
    }

    @Test
    void shouldRecordUnlinkedInboxCountsOnce_andListThemInTheDiagnosticReport() throws Exception {
        var lease = boundLease(List.of(27));
        var cohort = preparedCohort(lease, List.of(27));
        ledger.sealSelection(lease, cohort.sealed());
        var counts =
                List.of(
                        new io.github.carlos_emr.carlos.commn.dto.CdsExportUnlinkedSourceDto(
                                "providerLabRouting", 43),
                        new io.github.carlos_emr.carlos.commn.dto.CdsExportUnlinkedSourceDto(
                                "HRMDocument", 4));
        ledger.recordUnlinkedSources(lease, counts);
        // A replay of the same generation records nothing new; different counts are refused.
        ledger.recordUnlinkedSources(lease, counts);
        assertThatThrownBy(() -> ledger.recordUnlinkedSources(lease, counts.subList(0, 1)))
                .hasMessage("CDS_EXPORT_UNLINKED_SOURCE_CONFLICT");
        assertThat(
                        sql.queryForList(
                                "select safe_code from cds_export_event where run_id=? and"
                                        + " event_type='UNLINKED_SOURCE_ROWS' order by safe_code",
                                String.class,
                                lease.runId()))
                .containsExactly(
                        "CDS_EXPORT_UNLINKED_HRMDOCUMENT_ROWS_4",
                        "CDS_EXPORT_UNLINKED_PROVIDERLABROUTING_ROWS_43");
        var report = ledger.diagnostic(lease.runId());
        assertThat(report.unlinkedSourceRows())
                .containsExactly(
                        new io.github.carlos_emr.carlos.demographic.cdsexport.dto
                                .CdsExportDiagnosticDto.Unlinked("HRMDocument", 4),
                        new io.github.carlos_emr.carlos.demographic.cdsexport.dto
                                .CdsExportDiagnosticDto.Unlinked("providerLabRouting", 43));
        assertThat(new com.fasterxml.jackson.databind.ObjectMapper().writeValueAsString(report))
                .contains(
                        "\"unlinkedSourceRows\":[{\"table\":\"HRMDocument\",\"rows\":4},"
                                + "{\"table\":\"providerLabRouting\",\"rows\":43}]");
        ledger.phase(lease, CdsExportState.RECONCILING);
        // Only while the generation is capturing.
        assertThatThrownBy(() -> ledger.recordUnlinkedSources(lease, counts))
                .hasMessage("CDS_EXPORT_PHASE_INVALID");
    }

    @Test
    void shouldRefuseAHeldListThatChanges_betweenPreparedAndEncryptedRetention() throws Exception {
        var f =
                artifactFixture(
                        List.of(27, 28),
                        List.of(
                                new io.github.carlos_emr.carlos.demographic.cdsexport.dto
                                        .CdsExportHeldPatientDto(28, "CDS_EXPORT_UNMAPPED_DATA")));
        ledger.retainPrepared(f.lease(), f.prepared());
        org.mockito.Mockito.when(f.prepared().metadata().heldPatients())
                .thenReturn(
                        List.of(
                                new io.github.carlos_emr.carlos.demographic.cdsexport.dto
                                        .CdsExportHeldPatientDto(28, "CDS_EXPORT_SOURCE_CHANGED")));
        ledger.phase(f.lease(), CdsExportState.ENCRYPTING);
        assertThatThrownBy(() -> ledger.retainEncrypted(f.lease(), f.encrypted()))
                .hasMessage("CDS_EXPORT_ARTIFACT_CONTEXT_INVALID");
        assertThat(
                        sql.queryForObject(
                                "select safe_code from cds_export_held_patient where run_id=?",
                                String.class,
                                f.lease().runId()))
                .isEqualTo("CDS_EXPORT_UNMAPPED_DATA");
    }

    @Test
    void shouldRefuseToRetainAPackage_whenEverySelectedPatientWasHeld() throws Exception {
        var everyone =
                artifactFixture(
                        List.of(27),
                        List.of(
                                new io.github.carlos_emr.carlos.demographic.cdsexport.dto
                                        .CdsExportHeldPatientDto(27, "CDS_EXPORT_UNMAPPED_DATA")));
        assertThatThrownBy(() -> ledger.retainPrepared(everyone.lease(), everyone.prepared()))
                .hasMessage("CDS_EXPORT_ARTIFACT_CONTEXT_INVALID");
        assertThat(
                        sql.queryForObject(
                                "select count(*) from cds_export_held_patient where run_id=?",
                                Long.class,
                                everyone.lease().runId()))
                .isZero();
        assertThat(ledger.status(everyone.lease().runId()).blockedPatients()).isZero();
    }

    @Test
    void shouldRequirePreparedEvidence_beforeRetainingCiphertext() throws Exception {
        var f = artifactFixture();
        ledger.phase(f.lease(), CdsExportState.ENCRYPTING);
        assertThatThrownBy(() -> ledger.retainEncrypted(f.lease(), f.encrypted()))
                .hasMessage("CDS_EXPORT_ARTIFACT_CONTEXT_INVALID");
        assertThat(
                        sql.queryForObject(
                                "select context_document from cds_export_attempt where run_id=?",
                                String.class,
                                f.lease().runId()))
                .isNull();
    }

    @Test
    void shouldAtomicallyPublish_andRecoverALostCommitAcknowledgement() throws Exception {
        var f = artifactFixture();
        ledger.retainPrepared(f.lease(), f.prepared());
        ledger.phase(f.lease(), CdsExportState.ENCRYPTING);
        var service = publication(f, () -> commits.loseAcknowledgement = true);
        var ready =
                service.publish(
                        f.lease(),
                        f.encrypted(),
                        3600,
                        org.mockito.Mockito.mock(
                                io.github.carlos_emr.carlos.demographic.cdsexport.engine
                                        .CdsExportRunControl.class));
        assertThat(ready.state()).isEqualTo(CdsExportState.READY);
        assertThat(ready.complete()).isTrue();
        assertThat(ready.artifactAvailable()).isTrue();
        assertThat(ready.workerOwned()).isFalse();
        assertThat(
                        sql.queryForObject(
                                "select state from cds_export_attempt where run_id=?",
                                String.class,
                                f.lease().runId()))
                .isEqualTo("PUBLISHED");
        assertThat(
                        sql.queryForObject(
                                "select count(*) from cds_export_event where run_id=? and"
                                        + " event_type='READY'",
                                Long.class,
                                f.lease().runId()))
                .isEqualTo(1);
    }

    @Test
    void shouldRefusePublication_whenTheFinalScopeCheckCancelsTheRun() throws Exception {
        var f = artifactFixture();
        ledger.retainPrepared(f.lease(), f.prepared());
        ledger.phase(f.lease(), CdsExportState.ENCRYPTING);
        var service = publication(f, () -> ledger.cancel(f.lease().runId(), operatorKey()));
        assertThatThrownBy(
                        () ->
                                service.publish(
                                        f.lease(), f.encrypted(), 3600, cohortControl(f.lease())))
                .hasMessage("CDS_EXPORT_CANCELLED");
        assertThat(ledger.status(f.lease().runId()).artifactAvailable()).isFalse();
        assertThat(
                        sql.queryForObject(
                                "select artifact_member from cds_export_run where id=?",
                                String.class,
                                f.lease().runId()))
                .isNull();
    }

    @Test
    void shouldLeaveThePackagePrivate_whenNoClinicalEngineIsQualified() throws Exception {
        var f = artifactFixture();
        ledger.retainPrepared(f.lease(), f.prepared());
        ledger.phase(f.lease(), CdsExportState.ENCRYPTING);
        var service =
                new CdsExportPublicationService(
                        new CdsExportEngineRegistry(List.of()),
                        ledger,
                        org.mockito.Mockito.mock(CdsExportDisclosureScopeService.class),
                        org.mockito.Mockito.mock(CdsExportDisclosurePolicyService.class));
        assertThatThrownBy(
                        () ->
                                service.publish(
                                        f.lease(), f.encrypted(), 3600, cohortControl(f.lease())))
                .hasMessage("CDS_EXPORT_PROFILE_NOT_QUALIFIED");
        assertThat(ledger.status(f.lease().runId()).artifactAvailable()).isFalse();
    }

    @Test
    void shouldRejectTamperedRetainedContext_beforeReplacingItWithEncryptedEvidence()
            throws Exception {
        var f = artifactFixture();
        ledger.retainPrepared(f.lease(), f.prepared());
        ledger.phase(f.lease(), CdsExportState.ENCRYPTING);
        sql.update(
                "update cds_export_attempt set context_document=? where run_id=?",
                "{}",
                f.lease().runId());
        assertThatThrownBy(() -> ledger.retainEncrypted(f.lease(), f.encrypted()))
                .hasMessage("CDS_EXPORT_ARTIFACT_CONTEXT_INVALID");
        assertThat(ledger.status(f.lease().runId()).artifactAvailable()).isFalse();
    }

    private record ArtifactFixture(
            io.github.carlos_emr.carlos.demographic.cdsexport.dto.CdsExportLeaseDto lease,
            CdsExportClinicalPackageService.Prepared prepared,
            CdsExportDeliveryService.Encrypted encrypted) {}

    private ArtifactFixture artifactFixture() throws Exception {
        return artifactFixture(List.of(27), List.of());
    }

    private ArtifactFixture artifactFixture(
            List<Integer> patients,
            List<io.github.carlos_emr.carlos.demographic.cdsexport.dto.CdsExportHeldPatientDto>
                    held)
            throws Exception {
        var lease = boundLease(patients);
        var cohort = preparedCohort(lease, patients);
        ledger.sealSelection(lease, cohort.sealed());
        for (var phase :
                List.of(
                        CdsExportState.RECONCILING,
                        CdsExportState.SERIALIZING,
                        CdsExportState.VALIDATING,
                        CdsExportState.PACKAGING)) ledger.phase(lease, phase);
        var prepared = org.mockito.Mockito.mock(CdsExportClinicalPackageService.Prepared.class);
        org.mockito.Mockito.when(prepared.runId()).thenReturn(lease.runId());
        org.mockito.Mockito.when(prepared.epoch()).thenReturn(lease.epoch());
        org.mockito.Mockito.when(prepared.patients()).thenReturn((long) patients.size());
        var metadata =
                org.mockito.Mockito.mock(
                        io.github.carlos_emr.carlos.demographic.cdsexport.dto
                                .CdsExportPackageMetadataDto.class);
        org.mockito.Mockito.when(metadata.heldPatients()).thenReturn(held);
        org.mockito.Mockito.when(prepared.metadata()).thenReturn(metadata);
        org.mockito.Mockito.when(prepared.cohortSha256())
                .thenReturn(cohort.sealed().member().plaintextSha256());
        var authorization = artifactFile("DISCLOSURE_MANIFEST");
        var ownership = artifactFile("ATTEMPT_MEMBERS");
        var readMe = artifactFile("SUPPORTING_README");
        var eventLog = artifactFile("SUPPORTING_EVENT_LOG");
        var zip =
                new io.github.carlos_emr.carlos.demographic.cdsexport.dto.CdsExportPackageDto(
                        artifactFile("PACKAGE_ZIP"), 3, 3, "d".repeat(64));
        org.mockito.Mockito.when(prepared.authorization()).thenReturn(authorization);
        org.mockito.Mockito.when(prepared.ownership()).thenReturn(ownership);
        org.mockito.Mockito.when(prepared.readMe()).thenReturn(readMe);
        org.mockito.Mockito.when(prepared.eventLog()).thenReturn(eventLog);
        org.mockito.Mockito.when(prepared.archive()).thenReturn(zip);
        var encrypted = org.mockito.Mockito.mock(CdsExportDeliveryService.Encrypted.class);
        var cipher = artifactFile("DELIVERY_CMS");
        var proof =
                new io.github.carlos_emr.carlos.demographic.cdsexport.dto.CdsExportDeliveryDto(
                        "cms-aes256gcm-rsa-oaep-sha256-v1",
                        lease.document().recipientFingerprint(),
                        zip.archive().plaintextSha256(),
                        zip.archive().plaintextBytes(),
                        cipher.plaintextSha256(),
                        cipher.plaintextBytes());
        org.mockito.Mockito.when(encrypted.prepared()).thenReturn(prepared);
        org.mockito.Mockito.when(encrypted.ciphertext()).thenReturn(cipher);
        org.mockito.Mockito.when(encrypted.proof()).thenReturn(proof);
        return new ArtifactFixture(lease, prepared, encrypted);
    }

    private static io.github.carlos_emr.carlos.demographic.cdsexport.dto.CdsExportStagedFileDto
            artifactFile(String purpose) {
        return new io.github.carlos_emr.carlos.demographic.cdsexport.dto.CdsExportStagedFileDto(
                UUID.randomUUID().toString().replace("-", "").repeat(2),
                purpose,
                "e".repeat(64),
                1);
    }

    private CdsExportPublicationService publication(ArtifactFixture f, Runnable finalAction)
            throws Exception {
        var engine =
                org.mockito.Mockito.mock(
                        io.github.carlos_emr.carlos.demographic.cdsexport.engine.CdsExportEngine
                                .class);
        org.mockito.Mockito.when(engine.compatibilityDigest()).thenReturn(COMPATIBLE);
        org.mockito.Mockito.when(engine.qualifiedProfiles())
                .thenReturn(Set.of(f.lease().document().command().profile()));
        var scopes = org.mockito.Mockito.mock(CdsExportDisclosureScopeService.class);
        var scope = org.mockito.Mockito.mock(CdsExportDisclosureScopeService.Verified.class);
        org.mockito.Mockito.when(scope.runId()).thenReturn(f.lease().runId());
        org.mockito.Mockito.when(scope.epoch()).thenReturn(f.lease().epoch());
        org.mockito.Mockito.when(scope.patients()).thenReturn(1L);
        String cohortSha = f.prepared().cohortSha256(),
                authSha = f.prepared().authorization().plaintextSha256();
        org.mockito.Mockito.when(scope.cohortSha256()).thenReturn(cohortSha);
        org.mockito.Mockito.when(scope.authorizationSha256()).thenReturn(authSha);
        // The final no-op checkpoint is outside metadata transactions; only READY's commit
        // acknowledgement is lost.
        org.mockito.Mockito.when(
                        scopes.verify(
                                org.mockito.ArgumentMatchers.any(),
                                org.mockito.ArgumentMatchers.any(),
                                org.mockito.ArgumentMatchers.any()))
                .thenAnswer(
                        call -> {
                            finalAction.run();
                            return scope;
                        });
        return new CdsExportPublicationService(
                new CdsExportEngineRegistry(List.of(engine)),
                ledger,
                scopes,
                org.mockito.Mockito.mock(CdsExportDisclosurePolicyService.class));
    }

    @Test
    void shouldAuditACompleteDownload_withAnIndependentRetainedArtifactLease() throws Exception {
        var f = readyArtifact();
        var download = ledger.beginDownload(f.lease().runId(), operatorKey());
        assertThat(download.context().encrypted()).isTrue();
        ledger.downloadCheckpoint(download);
        ledger.finishDownload(download, true);
        assertThat(
                        sql.queryForObject(
                                "select download_token from cds_export_attempt where run_id=?",
                                String.class,
                                f.lease().runId()))
                .isNull();
        assertThat(
                        sql.queryForObject(
                                "select count(*) from cds_export_event where run_id=? and"
                                        + " event_type='DOWNLOAD_COMPLETE'",
                                Long.class,
                                f.lease().runId()))
                .isEqualTo(1);
        assertThatThrownBy(() -> ledger.downloadCheckpoint(download))
                .hasMessage("CDS_EXPORT_DOWNLOAD_FENCED");
    }

    @Test
    void shouldPreventConcurrentDownloads_insteadOfOverwritingTheActiveLease() throws Exception {
        var f = readyArtifact();
        var download = ledger.beginDownload(f.lease().runId(), operatorKey());
        assertThatThrownBy(() -> ledger.beginDownload(f.lease().runId(), operatorKey()))
                .hasMessage("CDS_EXPORT_ARTIFACT_BUSY");
        ledger.finishDownload(download, false);
        assertThat(ledger.beginDownload(f.lease().runId(), operatorKey()).token())
                .isNotEqualTo(download.token());
    }

    @Test
    void shouldStopDownloadsImmediately_afterDurableCancellation() throws Exception {
        var f = readyArtifact();
        var download = ledger.beginDownload(f.lease().runId(), operatorKey());
        ledger.cancel(f.lease().runId(), operatorKey());
        assertThatThrownBy(() -> ledger.downloadCheckpoint(download))
                .hasMessage("CDS_EXPORT_ARTIFACT_UNAVAILABLE");
        assertThatThrownBy(() -> ledger.finishDownload(download, true))
                .hasMessage("CDS_EXPORT_ARTIFACT_UNAVAILABLE");
        ledger.finishDownload(download, false);
        assertThat(
                        sql.queryForObject(
                                "select count(*) from cds_export_event where run_id=? and"
                                        + " event_type='DOWNLOAD_COMPLETE'",
                                Long.class,
                                f.lease().runId()))
                .isZero();
    }

    @Test
    void shouldFenceAnExpiredDownload_evenIfNoSuccessorHasClaimedIt() throws Exception {
        var f = readyArtifact();
        var download = ledger.beginDownload(f.lease().runId(), operatorKey());
        sql.update(
                "update cds_export_attempt set download_until=? where run_id=?",
                utcTimestamp(Instant.parse("2000-01-01T00:00:00Z")),
                f.lease().runId());
        assertThatThrownBy(() -> ledger.downloadCheckpoint(download))
                .hasMessage("CDS_EXPORT_DOWNLOAD_FENCED");
        var successor = ledger.beginDownload(f.lease().runId(), operatorKey());
        assertThatThrownBy(() -> ledger.finishDownload(download, false))
                .hasMessage("CDS_EXPORT_DOWNLOAD_FENCED");
        ledger.finishDownload(successor, false);
    }

    private ArtifactFixture readyArtifact() throws Exception {
        var f = artifactFixture();
        ledger.retainPrepared(f.lease(), f.prepared());
        ledger.phase(f.lease(), CdsExportState.ENCRYPTING);
        publication(f, () -> {}).publish(f.lease(), f.encrypted(), 3600, cohortControl(f.lease()));
        return f;
    }

    @Test
    void shouldExcludeALiveDownloadFromCleanup_evenWhenItsRetentionIsDue() throws Exception {
        var f = readyArtifact();
        var download = ledger.beginDownload(f.lease().runId(), operatorKey());
        sql.update(
                "update cds_export_attempt set expires_at=? where run_id=?",
                utcTimestamp(Instant.parse("2000-01-01T00:00:00Z")),
                f.lease().runId());
        assertThat(ledger.beginCleanup(f.lease().runId(), f.lease().epoch())).isNull();
        ledger.finishDownload(download, false);
        var cleanup = ledger.beginCleanup(f.lease().runId(), f.lease().epoch());
        assertThat(cleanup).isNotNull();
        assertThat(ledger.status(f.lease().runId()).state()).isEqualTo(CdsExportState.EXPIRED);
        assertThatThrownBy(() -> ledger.beginDownload(f.lease().runId(), operatorKey()))
                .hasMessage("CDS_EXPORT_ARTIFACT_UNAVAILABLE");
        ledger.cleanupCheckpoint(cleanup);
        ledger.finishCleanup(cleanup, true);
        assertThat(
                        sql.queryForObject(
                                "select state from cds_export_attempt where run_id=?",
                                String.class,
                                f.lease().runId()))
                .isEqualTo("PURGED");
        assertThat(
                        sql.queryForObject(
                                "select context_document from cds_export_attempt where run_id=?",
                                String.class,
                                f.lease().runId()))
                .isNull();
    }

    @Test
    void shouldExcludeTheLiveWorkerFromCleanup_evenWhenAttemptRetentionIsDue() {
        var lease = boundLease();
        sql.update(
                "update cds_export_attempt set expires_at=? where run_id=?",
                utcTimestamp(Instant.parse("2000-01-01T00:00:00Z")),
                lease.runId());
        assertThat(ledger.beginCleanup(lease.runId(), lease.epoch())).isNull();
    }

    @Test
    void shouldRetainFailureEvidence_andAllowAnExplicitCleanupRetry() throws Exception {
        var f = readyArtifact();
        sql.update(
                "update cds_export_attempt set expires_at=? where run_id=?",
                utcTimestamp(Instant.parse("2000-01-01T00:00:00Z")),
                f.lease().runId());
        var first = ledger.beginCleanup(f.lease().runId(), f.lease().epoch());
        ledger.finishCleanup(first, false);
        assertThat(
                        sql.queryForObject(
                                "select state from cds_export_attempt where run_id=?",
                                String.class,
                                f.lease().runId()))
                .isEqualTo("CLEANUP_FAILED");
        assertThat(
                        sql.queryForObject(
                                "select context_document from cds_export_attempt where run_id=?",
                                String.class,
                                f.lease().runId()))
                .isNotNull();
        assertThat(ledger.beginCleanup(f.lease().runId(), f.lease().epoch())).isNull();
        sql.update(
                "update cds_export_attempt set expires_at=? where run_id=?",
                utcTimestamp(Instant.parse("2000-01-01T00:00:00Z")),
                f.lease().runId());
        var retry = ledger.beginCleanup(f.lease().runId(), f.lease().epoch());
        assertThat(retry.token()).isNotEqualTo(first.token());
        assertThatThrownBy(() -> ledger.finishCleanup(first, true))
                .hasMessage("CDS_EXPORT_CLEANUP_FENCED");
        ledger.finishCleanup(retry, true);
    }

    @Test
    void shouldExposeOnlyBoundedMetadataDiagnostics_withoutRequiringAnArtifactOrClinicalEngine()
            throws Exception {
        var job = ledger.accept(document("recipient"));
        var report = ledger.diagnostic(job.id());
        assertThat(report.totalPatients()).isNull();
        assertThat(report.complete()).isFalse();
        assertThat(report.artifactAvailable()).isFalse();
        assertThat(report.recentEvents())
                .extracting(
                        io.github.carlos_emr.carlos.demographic.cdsexport.dto.CdsExportDiagnosticDto
                                        .Audit
                                ::type)
                .containsExactly("ACCEPTED");
        var encoded = new com.fasterxml.jackson.databind.ObjectMapper().writeValueAsString(report);
        assertThat(encoded)
                .contains("DIAGNOSTIC_REPORT")
                .doesNotContain(
                        operator,
                        "999998",
                        "recipient",
                        "submissionKey",
                        "context",
                        "token",
                        "member");
    }

    @Test
    void shouldListEveryEvent_inTheDiagnosticReportNewestFirst() throws Exception {
        // The report once named the 128 most recent events and marked the rest truncated.
        var job = ledger.accept(document("recipient"));
        for (int i = 0; i < 65; i++) {
            var lease = ledger.claim(job.id(), COMPATIBLE);
            ledger.release(lease);
        }
        // More events than one page of the report's read, many sharing one time.
        var at = utcTimestamp(Instant.parse("2026-11-01T00:00:00Z"));
        for (int i = 0; i < 1_500; i++)
            sql.update(
                    "insert into cds_export_event (id, run_id, epoch, event_type, operator,"
                            + " safe_code, created_at) values (?, ?, 0, 'SYNTHETIC_EVENT', ?, null, ?)",
                    UUID.randomUUID().toString(),
                    job.id(),
                    operator,
                    at);
        long recorded =
                sql.queryForObject(
                        "select count(*) from cds_export_event where run_id=?", Long.class, job.id());
        assertThat(recorded).isGreaterThan(1_500 + 128);
        var report = ledger.diagnostic(job.id());
        assertThat(report.recentEvents()).hasSize((int) recorded);
        assertThat(report.recentEvents().getFirst().type()).isNotEqualTo("SYNTHETIC_EVENT");
        assertThat(report.recentEvents().getLast().type()).isEqualTo("SYNTHETIC_EVENT");
        assertThat(
                        report.recentEvents().stream()
                                .filter(event -> event.type().equals("SYNTHETIC_EVENT"))
                                .count())
                .isEqualTo(1_500);
        assertThat(new com.fasterxml.jackson.databind.ObjectMapper().writeValueAsString(report))
                .doesNotContain("Truncated");
    }

    @Test
    void shouldNameEveryHeldChart_inTheDiagnosticReportWhenFiveThousandAreHeld() throws Exception {
        // The report once named at most 4,096 held charts and marked the rest truncated.
        var patients = java.util.stream.IntStream.rangeClosed(1, 5_001).boxed().toList();
        var held =
                patients.subList(1, 5_001).stream()
                        .map(
                                patient ->
                                        new io.github.carlos_emr.carlos.demographic.cdsexport.dto
                                                .CdsExportHeldPatientDto(
                                                patient, "CDS_EXPORT_UNMAPPED_DATA"))
                        .toList();
        var f = artifactFixture(patients, held);
        ledger.retainPrepared(f.lease(), f.prepared());
        // A replay checks the recorded list page by page against the same 5,000 charts.
        ledger.retainPrepared(f.lease(), f.prepared());
        var report = ledger.diagnostic(f.lease().runId());
        assertThat(report.heldPatients())
                .hasSize(5_000)
                .extracting(
                        io.github.carlos_emr.carlos.demographic.cdsexport.dto.CdsExportDiagnosticDto
                                        .Held
                                ::patient)
                .containsExactlyElementsOf(patients.subList(1, 5_001));
        assertThat(new com.fasterxml.jackson.databind.ObjectMapper().writeValueAsString(report))
                .contains("{\"patient\":5001,\"safeCode\":\"CDS_EXPORT_UNMAPPED_DATA\"}")
                .doesNotContain("Truncated");
    }

    @Test
    void shouldKeepCorruptArtifactEvidenceUnavailable_inMetadataObservation() throws Exception {
        var f = readyArtifact();
        sql.update(
                "update cds_export_attempt set context_document=? where run_id=?",
                "{}",
                f.lease().runId());
        var observed = ledger.status(f.lease().runId());
        assertThat(observed.complete()).isFalse();
        assertThat(observed.artifactAvailable()).isFalse();
        assertThat(observed.state()).isEqualTo(CdsExportState.READY);
    }

    @Test
    void shouldAttributeOldAttemptCleanup_toItsOwnEpochWithoutChangingTheCurrentWorker() {
        var first = boundLease();
        ledger.release(first);
        var current = ledger.claim(first.runId(), COMPATIBLE);
        sql.update(
                "update cds_export_attempt set expires_at=? where run_id=? and epoch=?",
                utcTimestamp(Instant.parse("2000-01-01T00:00:00Z")),
                first.runId(),
                first.epoch());
        var cleanup = ledger.beginCleanup(first.runId(), first.epoch());
        assertThat(cleanup).isNotNull();
        ledger.finishCleanup(cleanup, true);
        assertThat(ledger.status(first.runId()).epoch()).isEqualTo(current.epoch());
        assertThat(ledger.status(first.runId()).workerOwned()).isTrue();
        assertThat(
                        sql.queryForList(
                                "select epoch from cds_export_event where run_id=? and event_type"
                                        + " in ('CLEANUP_STARTED','CLEANUP_COMPLETE')",
                                Long.class,
                                first.runId()))
                .containsOnly(first.epoch())
                .hasSize(2);
    }

    private record CohortFixture(
            CdsExportCohortService service, CdsExportCohortService.Sealed sealed) {}

    private io.github.carlos_emr.carlos.demographic.cdsexport.dto.CdsExportLeaseDto boundLease() {
        return boundLease(List.of(27));
    }

    private io.github.carlos_emr.carlos.demographic.cdsexport.dto.CdsExportLeaseDto boundLease(
            List<Integer> patients) {
        var original = document("recipient", "fixture", patients);
        var document =
                new CdsExportJobDocumentDto(
                        2,
                        original.actor(),
                        original.command(),
                        original.compatibilityDigest(),
                        original.senderNamespace(),
                        original.recipientFingerprint(),
                        original.auditPlanDigest(),
                        new io.github.carlos_emr.carlos.demographic.cdsexport.dto
                                .CdsExportStorageBindingDto("primary", "primary", "f".repeat(64)));
        var job = ledger.accept(document);
        return ledger.claim(job.id(), COMPATIBLE);
    }

    private CdsExportRunControlForCohort cohortControl(
            io.github.carlos_emr.carlos.demographic.cdsexport.dto.CdsExportLeaseDto lease) {
        return new CdsExportRunControlForCohort(ledger, lease);
    }

    private static final class CdsExportRunControlForCohort
            implements io.github.carlos_emr.carlos.demographic.cdsexport.engine
                    .CdsExportRunControl {
        private final CdsExportLedgerService ledger;
        private final io.github.carlos_emr.carlos.demographic.cdsexport.dto.CdsExportLeaseDto lease;

        CdsExportRunControlForCohort(
                CdsExportLedgerService ledger,
                io.github.carlos_emr.carlos.demographic.cdsexport.dto.CdsExportLeaseDto lease) {
            this.ledger = ledger;
            this.lease = lease;
        }

        @Override
        public void checkpoint() {
            ledger.checkpoint(lease);
        }

        @Override
        public void captureCheckpoint() {
            throw new AssertionError("Cohort I/O must remain outside source transactions");
        }

        @Override
        public void authorizePatient(int patient) {}

        @Override
        public void authorizeCategory(int patient, CdsCategory category, boolean sensitive) {}
    }

    private CohortFixture preparedCohort(
            io.github.carlos_emr.carlos.demographic.cdsexport.dto.CdsExportLeaseDto lease)
            throws Exception {
        return preparedCohort(lease, List.of(27));
    }

    private CohortFixture preparedCohort(
            io.github.carlos_emr.carlos.demographic.cdsexport.dto.CdsExportLeaseDto lease,
            List<Integer> patients)
            throws Exception {
        java.nio.file.Files.setPosixFilePermissions(
                cohortRoot, java.nio.file.attribute.PosixFilePermissions.fromString("rwx------"));
        var store =
                new CdsExportStagingService(
                        cohortRoot,
                        lease.runId(),
                        lease.epoch(),
                        new javax.crypto.spec.SecretKeySpec(new byte[32], "AES"),
                        0,
                        () -> {});
        var factory =
                new CdsExportStagingFactory(new Properties(), ledger) {
                    @Override
                    public CdsExportStagingService openExisting(
                            String run,
                            long epoch,
                            io.github.carlos_emr.carlos.demographic.cdsexport.dto
                                            .CdsExportStorageBindingDto
                                    binding,
                            Runnable checkpoint) {
                        assertThat(run).isEqualTo(lease.runId());
                        assertThat(epoch).isEqualTo(lease.epoch());
                        return store;
                    }
                };
        var service = new CdsExportCohortService(factory, ledger);
        var inventory =
                store.stage(
                        "PATIENT_SELECTION",
                        output -> {
                            for (int patient : patients)
                                output.write(
                                        ("{\"demographicNo\":"
                                                        + patient
                                                        + ",\"physicianNo\":\"999998\"}\n")
                                                .getBytes(
                                                        java.nio.charset.StandardCharsets.UTF_8));
                        });
        var now = Instant.now().truncatedTo(java.time.temporal.ChronoUnit.MICROS);
        var selection =
                new io.github.carlos_emr.carlos.demographic.cdsexport.dto.CdsExportSelectionDto(
                        now, now, patients.size(), inventory);
        return new CohortFixture(service, service.prepare(lease, selection, cohortControl(lease)));
    }

    private String operatorKey() {
        return "unix:" + operator;
    }

    @Test
    void shouldAcceptClaimAndProveAnExplicitSelection_ofAnyLength() {
        // 120,000 patients make a job document of about 800,000 characters; a document past
        // 262,144 was once refused (CDS_EXPORT_REQUEST_TOO_LARGE) and the command past 10,000.
        var patients = java.util.stream.IntStream.rangeClosed(1, 120_000).boxed().toList();
        var document = document("recipient", "long-selection", patients);

        var job = ledger.accept(document);

        String stored =
                sql.queryForObject(
                        "select request_document from cds_export_run where id=?",
                        String.class,
                        job.id());
        assertThat(stored.length()).isGreaterThan(262_144);
        assertThat(stored.indexOf('\n')).isBetween(1, 262_144);
        assertThat(ledger.document(job.id())).isEqualTo(document);
        assertThat(ledger.document(job.id()).command().patientNos()).isEqualTo(patients);
        assertThat(ledger.owner(job.id()).operatorKey()).isEqualTo(operatorKey());
        // The same submission is the same job; one patient fewer is another intent.
        assertThat(ledger.accept(document("recipient", "long-selection", patients)).id())
                .isEqualTo(job.id());
        var fewer = document("recipient", "long-selection", patients.subList(0, 119_999));
        assertThatThrownBy(() -> ledger.accept(fewer))
                .isInstanceOf(
                        io.github.carlos_emr.carlos.demographic.cdsexport.support
                                .CdsExportSubmissionConflictException.class);

        var lease = ledger.claim(job.id(), COMPATIBLE);
        assertThat(lease.document()).isEqualTo(document);
        ledger.checkpoint(lease);
        ledger.checkpoint(lease);
        assertThat(ledger.status(job.id()).workerOwned()).isTrue();
    }

    @Test
    void shouldBindALongRosterOfPhysicians_theSameWay() {
        var physicians =
                java.util.stream.IntStream.rangeClosed(1, 40_000)
                        .mapToObj(number -> "PHY-" + number)
                        .toList();
        var command =
                new CdsExportCommand(
                        "long-roster",
                        "999998",
                        null,
                        CdsLogicalProfile.ONTARIO_MD_5_2,
                        CdsExportCommand.Selection.PHYSICIAN_ROSTER,
                        physicians,
                        List.of(),
                        EnumSet.allOf(CdsCategory.class),
                        "recipient",
                        "retained-source");
        var document =
                new CdsExportJobDocumentDto(
                        1,
                        new CdsExportActorDto(operator, "999998", null, null),
                        command,
                        COMPATIBLE,
                        "fixture-sender",
                        "c".repeat(64),
                        "d".repeat(64));

        var job = ledger.accept(document);

        assertThat(ledger.document(job.id())).isEqualTo(document);
        assertThat(ledger.claim(job.id(), COMPATIBLE).document().command().physicianNos())
                .hasSize(40_000)
                .isSorted();
    }

    @Test
    void shouldRefuseALongSelection_whenItsStoredListIsNotTheOneTheDocumentNames() {
        var patients = java.util.stream.IntStream.rangeClosed(1, 120_000).boxed().toList();
        var job = ledger.accept(document("recipient", "tampered-selection", patients));
        String stored =
                sql.queryForObject(
                        "select request_document from cds_export_run where id=?",
                        String.class,
                        job.id());
        // One patient replaced in the second line; the first line and its digest are untouched.
        int cut = stored.indexOf('\n') + 1;
        String changed =
                stored.substring(0, cut)
                        + stored.substring(cut).replace("[1,2,3,", "[1,2,130000,");
        assertThat(changed).isNotEqualTo(stored);
        sql.update("update cds_export_run set request_document=? where id=?", changed, job.id());

        assertThatThrownBy(() -> ledger.document(job.id()))
                .hasMessage("CDS_EXPORT_JOB_DOCUMENT_INVALID");
        assertThatThrownBy(() -> ledger.claim(job.id(), COMPATIBLE))
                .hasMessage("CDS_EXPORT_JOB_DOCUMENT_INVALID");
        // Ownership metadata never depended on the selection.
        assertThat(ledger.owner(job.id()).operatorKey()).isEqualTo(operatorKey());
    }

    private CdsExportJobDocumentDto document(String recipient) {
        return document(recipient, "fixture");
    }

    private CdsExportJobDocumentDto document(String recipient, String submissionKey) {
        return document(recipient, submissionKey, List.of(27));
    }

    private CdsExportJobDocumentDto document(
            String recipient, String submissionKey, List<Integer> patients) {
        var command =
                new CdsExportCommand(
                        submissionKey,
                        "999998",
                        null,
                        CdsLogicalProfile.ONTARIO_MD_5_2,
                        CdsExportCommand.Selection.SELECTED_PATIENTS,
                        List.of(),
                        patients,
                        EnumSet.allOf(CdsCategory.class),
                        recipient,
                        "retained-source");
        return new CdsExportJobDocumentDto(
                1,
                new CdsExportActorDto(operator, "999998", null, null),
                command,
                COMPATIBLE,
                "fixture-sender",
                "c".repeat(64),
                "d".repeat(64));
    }
}
