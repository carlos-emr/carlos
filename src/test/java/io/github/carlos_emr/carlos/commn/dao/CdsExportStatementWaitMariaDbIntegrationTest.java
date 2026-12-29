/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.commn.dao;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.AdditionalAnswers.delegatesTo;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;

import io.github.carlos_emr.carlos.demographic.cdsexport.support.CdsExportSourceReadLock;
import io.github.carlos_emr.carlos.demographic.cdsexport.support.CdsExportDatabaseUnavailableException;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.UUID;
import javax.sql.DataSource;
import io.github.carlos_emr.carlos.utility.CarlosDataSource;
import org.hibernate.Session;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.parallel.Isolated;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DelegatingDataSource;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean;
import org.springframework.orm.jpa.SharedEntityManagerCreator;
import org.springframework.orm.jpa.persistenceunit.PersistenceManagedTypes;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * A statement's deadline on a real MariaDB: the server ends the statement, the connection and its
 * read-only snapshot stay as they were, the statement sent again reads the same snapshot, and the
 * transaction still commits. A write unit (the ledger's metadata transactions) whose statement the
 * server ended, or whose lock wait ran out, is rolled back with every write before it and written
 * again, and commits once. Works in an owned temporary database; it never touches another.
 */
@Tag("integration")
@Tag("cds-export")
@Isolated("Owned temporary database and deliberately slow statements")
@EnabledIfSystemProperty(named = "cds.export.test.properties", matches = ".+")
class CdsExportStatementWaitMariaDbIntegrationTest {
    private CarlosDataSource admin, source;
    private JdbcTemplate sql;
    private LocalContainerEntityManagerFactoryBean factory;
    private TransactionTemplate snapshot;
    private EntityManager em;
    private String url, owned, account, secret;
    private boolean created;

    @BeforeEach
    void createOwnedDatabase() throws Exception {
        var properties = new Properties();
        try (var input =
                Files.newInputStream(Path.of(System.getProperty("cds.export.test.properties")))) {
            properties.load(input);
        }
        url = properties.getProperty("jdbcUrl", "");
        if (!url.matches("jdbc:mariadb://[^/]+/cds_export_test(?:\\?.*)?")
                || !"true".equals(properties.getProperty("ownedDisposableDatabase")))
            throw new IllegalArgumentException(
                    "An owned disposable cds_export_test database is required");
        account = properties.getProperty("jdbcUser");
        secret = properties.getProperty("jdbcPassword");
        owned = "cds_wait_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        admin = pool(url, 2);
        sql = new JdbcTemplate(admin);
        assertThat(sql.queryForObject("select VERSION()", String.class)).contains("MariaDB");
        sql.execute("create database `" + owned + "`");
        created = true;
        sql.execute("create table `" + owned + "`.`chart` (id int primary key) engine=InnoDB");
        sql.execute("insert into `" + owned + "`.`chart` values (1),(2),(3)");
        // A lease row and a journal, as the export's ledger writes them: InnoDB, row locks.
        sql.execute(
                "create table `" + owned + "`.`lease` (id int primary key, renewals int not null)"
                        + " engine=InnoDB");
        sql.execute("insert into `" + owned + "`.`lease` values (1,0)");
        sql.execute(
                "create table `" + owned + "`.`journal` (id varchar(64) primary key)"
                        + " engine=InnoDB");
        sql.execute(
                "create table `"
                        + owned
                        + "`.`"
                        + CdsExportSourceReadLock.TABLE
                        + "` (id int primary key) engine=Aria");
    }

    private CarlosDataSource pool(String jdbcUrl, int size) {
        var pool = new CarlosDataSource();
        pool.setUrl(jdbcUrl);
        pool.setUsername(account);
        pool.setPassword(secret);
        pool.setMaxTotal(size);
        return pool;
    }

    @Test
    void shouldEnforceAndRestoreTheGuardedDeadline_withoutCommittingTheTransaction()
            throws Exception {
        String ownedUrl = url.replace("/cds_export_test", "/" + owned);
        try (var raw = DriverManager.getConnection(ownedUrl, account, secret)) {
            raw.setAutoCommit(false);
            try (var update = raw.prepareStatement("UPDATE lease SET renewals=1 WHERE id=1")) {
                assertThat(update.executeUpdate()).isEqualTo(1);
            }
            var guarded = io.github.carlos_emr.carlos.demographic.cdsimport.support
                    .CdsJdbcAdmissionGuard.wrap(raw,
                            new io.github.carlos_emr.carlos.demographic.cdsimport.support
                                    .CdsJdbcAdmissionState(owned));
            double original;
            long ended;
            try (var read = guarded.prepareStatement(CdsExportStatementWaitReadSupport.SEEN);
                    var rows = read.executeQuery()) {
                assertThat(rows.next()).isTrue();
                original = rows.getDouble(1);
                ended = rows.getLong(2);
            }
            try (var set = guarded.prepareStatement(CdsExportStatementWaitReadSupport.DEADLINE)) {
                set.setDouble(1, 0.05);
                set.execute();
                try (var slow = raw.prepareStatement("SELECT SLEEP(0.2)")) {
                    assertThatThrownBy(slow::executeQuery).isInstanceOf(java.sql.SQLException.class)
                            .satisfies(failure -> assertThat(((java.sql.SQLException) failure)
                                    .getErrorCode()).isEqualTo(1969));
                } finally {
                    set.setDouble(1, original);
                    set.execute();
                }
            }
            try (var read = guarded.prepareStatement(CdsExportStatementWaitReadSupport.SEEN);
                    var rows = read.executeQuery()) {
                assertThat(rows.next()).isTrue();
                assertThat(rows.getDouble(1)).isEqualTo(original);
                assertThat(rows.getLong(2)).isGreaterThan(ended);
            }
            guarded.rollback();
        }
        assertThat(sql.queryForObject("SELECT renewals FROM `" + owned + "`.lease WHERE id=1",
                Integer.class)).isZero();
    }

    /** One physical connection with the given socket timeout, behind a real entity manager. */
    private void open(int socketTimeoutMillis) {
        open(socketTimeoutMillis, java.util.function.UnaryOperator.identity());
    }

    private void open(int socketTimeoutMillis, java.util.function.UnaryOperator<DataSource> decorate) {
        String ownedUrl = url.replace("/cds_export_test", "/" + owned);
        source =
                pool(
                        ownedUrl
                                + (ownedUrl.contains("?") ? "&" : "?")
                                + "socketTimeout="
                                + socketTimeoutMillis,
                        1);
        DataSource bound = decorate.apply(source);
        factory = new LocalContainerEntityManagerFactoryBean();
        factory.setPersistenceUnitName("entityManagerFactory");
        factory.setDataSource(bound);
        factory.setJpaVendorAdapter(new HibernateJpaVendorAdapter());
        factory.setManagedTypes(PersistenceManagedTypes.of());
        factory.setJpaPropertyMap(
                Map.of(
                        "hibernate.hbm2ddl.auto",
                        "none",
                        "hibernate.dialect",
                        "org.hibernate.dialect.MariaDBDialect"));
        factory.afterPropertiesSet();
        EntityManagerFactory emf = factory.getObject();
        snapshot = new TransactionTemplate(new JpaTransactionManager(emf));
        snapshot.setReadOnly(true);
        snapshot.setIsolationLevel(TransactionDefinition.ISOLATION_REPEATABLE_READ);
        em = SharedEntityManagerCreator.createSharedEntityManager(emf);
    }

    @AfterEach
    void dropOwnedDatabase() throws Exception {
        try {
            if (factory != null) factory.destroy();
            if (source != null) source.close();
        } finally {
            try {
                if (created) sql.execute("drop database `" + owned + "`");
            } finally {
                admin.close();
            }
        }
    }

    private long rows() {
        Object[] row =
                (Object[])
                        CdsExportStatementWaitReadSupport.waiting(
                                        em,
                                        em.createNativeQuery(
                                                "select count(*),1 from `chart`", Object[].class))
                                .getSingleResult();
        return ((Number) row[0]).longValue();
    }

    @Test
    void shouldReadTheSameSnapshotAndCommit_whenAStatementIsEndedAtItsDeadlineAndSentAgain() {
        open(60_000);
        var hints = new ArrayList<Long>();
        Long seen =
                snapshot.execute(
                        status -> {
                            // The snapshot is taken by its first read.
                            assertThat(rows()).isEqualTo(3);
                            // Another session commits a row the snapshot must never see.
                            sql.execute("insert into `" + owned + "`.`chart` values (4)");
                            long connection = connectionId();
                            // 2.5 s of work under a first wait of 1 s: ended at 1 s, ended again
                            // at 2 s, answered within the third wait of 4 s.
                            long started = System.nanoTime();
                            Object[] row =
                                    (Object[])
                                            CdsExportStatementWaitReadSupport.waiting(
                                                            em,
                                                            em.createNativeQuery(
                                                                    "select (select count(*) from"
                                                                        + " `chart`),sleep(2.5)",
                                                                    Object[].class),
                                                            1)
                                                    .getSingleResult();
                            hints.add((System.nanoTime() - started) / 1_000_000L);
                            // The same connection and the same snapshot, before and after.
                            assertThat(connectionId()).isEqualTo(connection);
                            assertThat(rows()).isEqualTo(3);
                            return ((Number) row[0]).longValue();
                        });
        // The statement that was sent again read the snapshot, not the committed fourth row,
        // and the transaction committed: nothing marked it for rollback.
        assertThat(seen).isEqualTo(3);
        // 1 s and 2 s of ended waits, then 2.5 s of work.
        assertThat(hints.getFirst()).isBetween(5_000L, 20_000L);
        Long afterwards = snapshot.execute(status -> rows());
        assertThat(afterwards).isEqualTo(4);
    }

    private long connectionId() {
        Object[] row =
                (Object[])
                        em.createNativeQuery("select connection_id(),1", Object[].class)
                                .getSingleResult();
        return ((Number) row[0]).longValue();
    }

    @Test
    void shouldOutlastAShorterSocketTimeout_andPutItBackBeforeTheConnectionReturnsToItsPool() {
        // The pool's one connection gives up on a silent socket after 1.5 s.
        open(1_500);
        List<Integer> during = new ArrayList<>();
        snapshot.executeWithoutResult(
                status -> {
                    // 3 s without a byte from the server: longer than the socket timeout, and
                    // answered, because the wait raised it for this transaction.
                    Object[] row =
                            (Object[])
                                    CdsExportStatementWaitReadSupport.waiting(
                                                    em,
                                                    em.createNativeQuery(
                                                            "select sleep(3),1", Object[].class),
                                                    10)
                                            .getSingleResult();
                    assertThat(((Number) row[0]).intValue()).isZero();
                    em.unwrap(Session.class)
                            .doWork(connection -> during.add(connection.getNetworkTimeout()));
                });
        assertThat(during).containsExactly(40_000);
        // The same physical connection, back in its pool with the socket timeout it had.
        List<Integer> after = new ArrayList<>();
        snapshot.executeWithoutResult(
                status ->
                        em.unwrap(Session.class)
                                .doWork(connection -> after.add(connection.getNetworkTimeout())));
        assertThat(after).containsExactly(1_500);
    }

    /** A new read-committed, read-only transaction for each sending of a unit, as callers use. */
    private TransactionTemplate units() {
        var units = new TransactionTemplate(snapshot.getTransactionManager());
        units.setReadOnly(true);
        units.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        units.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        return units;
    }

    /** The pooled connection's socket timeout and own statement deadline, read in a transaction. */
    private List<Object> pooled() {
        List<Object> found = new ArrayList<>();
        snapshot.executeWithoutResult(
                status ->
                        em.unwrap(Session.class)
                                .doWork(
                                        connection -> {
                                            found.add(connection.getNetworkTimeout());
                                            try (var statement = connection.createStatement();
                                                    var rows =
                                                            statement.executeQuery(
                                                                    "select"
                                                                        + " @@SESSION.max_statement_time")) {
                                                rows.next();
                                                found.add(rows.getDouble(1));
                                            }
                                        }));
        return found;
    }

    @Test
    void shouldReadASharedUnitAgainWhole_whenTheServerEndsAStatementTheSharedCodeSwallowed() {
        // The pool's one connection gives up on a silent socket after 1.5 s.
        open(1_500);
        var sendings = new int[1];
        long started = System.nanoTime();
        String answer =
                CdsExportStatementWaitReadSupport.transaction(
                        units(),
                        1,
                        status -> {
                            sendings[0]++;
                            CdsExportStatementWaitReadSupport.arm();
                            try {
                                // A plain statement, as code shared with the rest of CARLOS sends
                                // it: no deadline of its own, 2.5 s of work.
                                Object[] row =
                                        (Object[])
                                                em.createNativeQuery(
                                                                "select sleep(2.5),1",
                                                                Object[].class)
                                                        .getSingleResult();
                                return ((Number) row[0]).intValue() == 0 ? "granted" : "cut";
                            } catch (RuntimeException failed) {
                                // What the shared privilege check makes of a failed read.
                                return "refused";
                            }
                        });
        // Ended at 1 s and at 2 s and answered within 4 s, never cut off by the 1.5 s socket
        // timeout: the refusals were the deadline's, and the third reading is the answer.
        assertThat(answer).isEqualTo("granted");
        assertThat(sendings[0]).isEqualTo(3);
        assertThat((System.nanoTime() - started) / 1_000_000L).isBetween(5_000L, 30_000L);
        // The same physical connection, back in its pool as it was: its own socket timeout and
        // no deadline left behind.
        assertThat(pooled()).containsExactly(1_500, 0.0d);
    }

    @Test
    void shouldRecognizeLostSnapshot_whenJpaRollbackReplacesTheDisconnect() {
        open(60_000);
        assertThatThrownBy(() -> snapshot.executeWithoutResult(status -> {
            long session = ((Number) em.createNativeQuery("select connection_id()").getSingleResult()).longValue();
            sql.execute("kill connection " + session);
            em.createNativeQuery("select 1").getSingleResult();
        })).matches(CdsExportDatabaseUnavailableException::lost);
    }

    @Test
    void shouldReportTheDatabase_whenAnArmedReadSwallowsTheDisconnect() {
        open(60_000);
        var sendings = new int[1];
        assertThatThrownBy(() -> CdsExportStatementWaitReadSupport.transaction(units(), status -> {
            if (++sendings[0] > 1) return "repeated";
            CdsExportStatementWaitReadSupport.arm();
            long session = ((Number) em.createNativeQuery("select connection_id()").getSingleResult()).longValue();
            sql.execute("kill connection " + session);
            try {
                em.createNativeQuery("select 1").getSingleResult();
                return "unexpected";
            } catch (RuntimeException failed) {
                return "refused";
            }
        })).isInstanceOf(CdsExportDatabaseUnavailableException.class);
        assertThat(sendings[0]).isOne();
    }

    @Test
    void shouldPassASharedReadsOwnFailureOn_withoutReadingTheUnitAgain() {
        open(1_500);
        var sendings = new int[1];
        assertThatThrownBy(
                        () ->
                                CdsExportStatementWaitReadSupport.transaction(
                                        units(),
                                        1,
                                        status -> {
                                            sendings[0]++;
                                            CdsExportStatementWaitReadSupport.arm();
                                            return em.createNativeQuery(
                                                            "select missing from `chart`")
                                                    .getResultList();
                                        }))
                .isInstanceOf(RuntimeException.class);
        assertThat(sendings[0]).isEqualTo(1);
        assertThat(pooled()).containsExactly(1_500, 0.0d);
    }

    /** A new read-write read-committed transaction for each sending, as the ledger's are. */
    private TransactionTemplate writes() {
        var writes = new TransactionTemplate(snapshot.getTransactionManager());
        writes.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        return writes;
    }

    /** Another session that holds the lease row's lock until {@code millis} have passed. */
    private Thread holdLeaseRow(java.sql.Connection holder, long millis) throws Exception {
        holder.setAutoCommit(false);
        try (var lock = holder.createStatement();
                var rows = lock.executeQuery("select renewals from `lease` where id = 1 for update")) {
            assertThat(rows.next()).isTrue();
        }
        var releaser =
                new Thread(
                        () -> {
                            try {
                                Thread.sleep(millis);
                                holder.commit();
                            } catch (Exception failed) {
                                throw new IllegalStateException(failed);
                            }
                        });
        releaser.start();
        return releaser;
    }

    private long count(String table) {
        return sql.queryForObject("select count(*) from `" + owned + "`.`" + table + "`", Long.class);
    }

    private int renewals() {
        return sql.queryForObject(
                "select renewals from `" + owned + "`.`lease` where id = 1", Integer.class);
    }

    @Test
    void shouldKeepItsTransactionAndEarlierWrites_whenTheServerEndsAStatementAtItsDeadline()
            throws Exception {
        String ownedUrl = url.replace("/cds_export_test", "/" + owned);
        try (var holder = DriverManager.getConnection(ownedUrl, account, secret);
                var writer = DriverManager.getConnection(ownedUrl, account, secret)) {
            var releaser = holdLeaseRow(holder, 3_000);
            writer.setAutoCommit(false);
            try (var statement = writer.createStatement()) {
                statement.execute("insert into `journal` values ('before')");
                // Waits for the row lock and is ended by the server at its 1 s deadline.
                assertThatThrownBy(
                                () ->
                                        statement.execute(
                                                "set statement max_statement_time=1 for update"
                                                        + " `lease` set renewals = renewals + 1"
                                                        + " where id = 1"))
                        .isInstanceOfSatisfying(
                                java.sql.SQLException.class,
                                ended -> assertThat(ended.getErrorCode()).isEqualTo(1969));
                // The transaction is still open, and still holds the write sent before it.
                try (var rows =
                        statement.executeQuery(
                                "select count(*), @@in_transaction from `journal`")) {
                    assertThat(rows.next()).isTrue();
                    assertThat(rows.getLong(1)).isEqualTo(1);
                    assertThat(rows.getInt(2)).isEqualTo(1);
                }
                writer.commit();
            }
            releaser.join();
        }
        // The write before it committed; the ended statement changed nothing.
        assertThat(count("journal")).isEqualTo(1);
        assertThat(renewals()).isZero();
    }

    @Test
    void shouldWriteAUnitOnce_whenTheServerEndsItsLockedStatementAndItIsWrittenAgain()
            throws Exception {
        // The pool's one connection gives up on a silent socket after 1.5 s.
        open(1_500);
        String ownedUrl = url.replace("/cds_export_test", "/" + owned);
        var sendings = new int[1];
        try (var holder = DriverManager.getConnection(ownedUrl, account, secret)) {
            var releaser = holdLeaseRow(holder, 2_500);
            Integer renewed =
                    CdsExportStatementWaitReadSupport.writing(
                            writes(),
                            1,
                            status -> {
                                sendings[0]++;
                                // A write before the locked statement, under a key that a second
                                // commit of it could not take.
                                em.createNativeQuery("insert into `journal` values ('renewal')")
                                        .executeUpdate();
                                em.createNativeQuery(
                                                "select renewals from `lease` where id = 1 for"
                                                        + " update")
                                        .getSingleResult();
                                return em.createNativeQuery(
                                                "update `lease` set renewals = renewals + 1"
                                                        + " where id = 1")
                                        .executeUpdate();
                            });
            releaser.join();
            assertThat(renewed).isEqualTo(1);
        }
        // Ended at 1 s and rolled back with the write before it; written again with 2 s, when
        // the lock was free at 2.5 s; committed once.
        assertThat(sendings[0]).isEqualTo(2);
        assertThat(count("journal")).isEqualTo(1);
        assertThat(renewals()).isEqualTo(1);
        // Back in its pool as it was: its own socket timeout and no deadline left behind.
        assertThat(pooled()).containsExactly(1_500, 0.0d);
    }

    @Test
    void shouldRetryAfterDeliberateAbort_whenJpaRollsBackTheRetiredLease() {
        verifyRetryAfterAbort(false);
    }

    @Test
    void shouldRetryAfterDeliberateAbort_whenRestorationFailsDuringTimeoutRollback() {
        verifyRetryAfterAbort(true);
    }

    private void verifyRetryAfterAbort(boolean timeout) {
        var refuseRestore = new java.util.concurrent.atomic.AtomicBoolean();
        open(30_000, pool -> new DelegatingDataSource(pool) {
            @Override
            public Connection getConnection() throws SQLException {
                var lease = super.getConnection();
                var connection = mock(Connection.class, delegatesTo(lease));
                // Only the restore fails. Abort and JPA rollback both reach the real lease.
                doAnswer(call -> {
                    if (refuseRestore.getAndSet(false)) throw new SQLException("restore", "HY000", 1105);
                    return lease.prepareStatement(CdsExportStatementWaitReadSupport.DEADLINE);
                }).when(connection).prepareStatement(CdsExportStatementWaitReadSupport.DEADLINE);
                return connection;
            }
        });
        var sendings = new int[1];
        CdsExportStatementWaitReadSupport.writing(writes(), status -> {
            int inserted = em.createNativeQuery("insert into journal values ('checkpoint')").executeUpdate();
            if (++sendings[0] == 1) {
                refuseRestore.set(true);
                if (timeout) em.createNativeQuery("set statement max_statement_time=0.05 for select sleep(1)")
                        .getSingleResult();
            }
            return inserted;
        });
        assertThat(sendings[0]).isEqualTo(2);
        assertThat(count("journal")).isEqualTo(1);
    }

    @Test
    void shouldWriteAUnitAgain_whenItsLockWaitRunsOutBeforeItsDeadline() throws Exception {
        open(60_000);
        String ownedUrl = url.replace("/cds_export_test", "/" + owned);
        var sendings = new int[1];
        try (var holder = DriverManager.getConnection(ownedUrl, account, secret)) {
            // Retain the lock until the first sending has actually timed out. A timer
            // started before opening its transaction could expire before its SELECT
            // reached MariaDB on a busy runner, exercising no retry at all.
            holder.setAutoCommit(false);
            try (var lock = holder.createStatement();
                    var rows = lock.executeQuery(
                            "select renewals from `lease` where id = 1 for update")) {
                assertThat(rows.next()).isTrue();
            }
            CdsExportStatementWaitReadSupport.writing(
                    writes(),
                    status -> {
                        if (++sendings[0] == 2) {
                            try {
                                holder.commit();
                            } catch (java.sql.SQLException failed) {
                                throw new IllegalStateException("Could not release the fixture lock", failed);
                            }
                        }
                        em.createNativeQuery("insert into `journal` values ('stop')")
                                .executeUpdate();
                        // InnoDB gives up the lock wait after 1 s (error 1205), long before the
                        // unit's 30 s deadline: the statement alone is undone.
                        em.createNativeQuery(
                                        "set statement innodb_lock_wait_timeout=1 for select"
                                                + " renewals from `lease` where id = 1 for update")
                                .getSingleResult();
                        return em.createNativeQuery(
                                        "update `lease` set renewals = renewals + 1 where id = 1")
                                .executeUpdate();
                    });
        }
        // Lock waits that ran out had their sendings rolled back; a later one got the lock.
        assertThat(sendings[0]).isEqualTo(2);
        assertThat(count("journal")).isEqualTo(1);
        assertThat(renewals()).isEqualTo(1);
        assertThat(pooled()).containsExactly(60_000, 0.0d);
    }

    @Test
    void shouldWaitForAWriterOfTheLegacyTable_andPinItOnceTheWriterIsDone() throws Exception {
        String ownedUrl = url.replace("/cds_export_test", "/" + owned);
        try (var writer = DriverManager.getConnection(ownedUrl, account, secret);
                var statement = writer.createStatement()) {
            statement.execute("lock tables `" + CdsExportSourceReadLock.TABLE + "` write");
            var releaser =
                    new Thread(
                            () -> {
                                try {
                                    Thread.sleep(1_500);
                                    statement.execute("unlock tables");
                                } catch (Exception failed) {
                                    throw new IllegalStateException(failed);
                                }
                            });
            releaser.start();
            long started = System.nanoTime();
            try (var guard =
                    CdsExportSourceReadLock.guard(
                            () -> DriverManager.getConnection(ownedUrl, account, secret))) {
                guard.pin();
                long waited = (System.nanoTime() - started) / 1_000_000L;
                // The pin waited for the writer and holds the table now.
                assertThat(waited).isGreaterThanOrEqualTo(1_000L);
                guard.verify();
                guard.release();
            }
            releaser.join();
        }
    }
}
