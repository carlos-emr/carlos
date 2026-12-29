/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.report.reportByTemplate;

import io.github.carlos_emr.carlos.db.LegacyJdbcQuery;
import io.github.carlos_emr.carlos.db.ReportSession;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import io.github.carlos_emr.carlos.demographic.cds.jdbc.CdsBinaryReads;
import io.github.carlos_emr.carlos.demographic.cdsimport.support.CdsJdbcAdmissionState;
import io.github.carlos_emr.carlos.report.data.ConfiguredReportQuery;
import io.github.carlos_emr.carlos.test.base.IsolatedJpaTestDatabase;
import io.github.carlos_emr.carlos.utility.CarlosDataSource;
import io.github.carlos_emr.carlos.utility.ReportCapacityException;
import io.github.carlos_emr.carlos.utility.ReportRun;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.SQLTransientConnectionException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Properties;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.LockSupport;
import javax.xml.parsers.DocumentBuilderFactory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.BeanWrapperImpl;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.MutablePropertySources;
import org.springframework.core.env.PropertySourcesPropertyResolver;
import org.springframework.jdbc.datasource.AbstractDriverBasedDataSource;
import org.w3c.dom.Element;
import static org.junit.jupiter.api.Assertions.*;

/** Actual shipped datasource/property bindings and real JDBC work in a disposable H2/MariaDB schema. */
@Tag("integration")
@Tag("mariadb-native")
@Tag("report")
@Tag("read")
class ReportConnectionLeaseIntegrationTest {
    private IsolatedJpaTestDatabase database;
    private AbstractDriverBasedDataSource direct;
    private boolean mariaDb;

    @BeforeEach
    void prepare() throws Exception {
        database = new IsolatedJpaTestDatabase("report_lease");
        direct = database.dataSource();
        try (var connection = direct.getConnection()) {
            mariaDb = connection.getMetaData().getDatabaseProductName().equals("MariaDB");
            if (!mariaDb) {
                try (var statement = connection.createStatement()) {
                    statement.execute("CREATE ALIAS QUALIFICATION_SLEEP FOR 'java.lang.Thread.sleep(long)'");
                }
            }
        }
    }

    @AfterEach
    void cleanup() throws Exception {
        if (database != null) {
            database.close();
        }
    }

    @Test
    void shouldUseConfiguredStatementLimit_whenOpeningTemplateReportingConnection() throws Exception {
        org.junit.jupiter.api.Assumptions.assumeTrue(mariaDb);
        var service = new ReportTemplateQueryService((ignored, deadlineNanos) -> {
            var connection = direct.getConnection();
            try (var statement = connection.createStatement()) {
                statement.execute("SET SESSION max_statement_time = 1");
            }
            return connection;
        }, (sql, ignored) -> LegacyJdbcQuery.trustedReportSelectSql(sql), Properties::new);
        long deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(10);
        try (var run = service.open(10);
                var rows = run.query("SELECT @@SESSION.max_statement_time", new Object[0], 2, deadline)) {
            assertTrue(rows.next());
            assertEquals(10, rows.getInt(1));
        }
    }

    private Path productionResources() throws Exception {
        var root = Path.of(CarlosDataSource.class.getProtectionDomain()
                .getCodeSource().getLocation().toURI());
        assertTrue(Files.isDirectory(root), "Use the real compiled/installed datasource resource directory");
        return root;
    }

    private CarlosDataSource pool(Map<String, String> overrides) throws Exception {
        var defaults = new Properties();
        try (var input = Files.newInputStream(productionResources().resolve("carlos.properties"))) {
            defaults.load(input);
        }
        Map<String, Object> values = new HashMap<>();
        defaults.forEach((key, value) -> values.put(key.toString(), value));
        values.putAll(overrides);
        values.put("db_driver", mariaDb ? "org.mariadb.jdbc.Driver" : "org.h2.Driver");
        values.put("db_uri", direct.getUrl());
        values.put("db_name", "");
        values.put("db_username", direct.getUsername());
        values.put("db_password", direct.getPassword());
        // Three leases reproduce the near-capacity condition without opening a clinic-size pool.
        values.put("db_max_active", overrides.getOrDefault("db_max_active", "3"));
        values.put("db_max_wait", "2000");
        var sources = new MutablePropertySources();
        sources.addFirst(new MapPropertySource("owned-test", values));
        var resolver = new PropertySourcesPropertyResolver(sources);
        var factory = DocumentBuilderFactory.newInstance();
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        factory.setNamespaceAware(true);
        org.w3c.dom.Document xml;
        try (var input = Files.newInputStream(productionResources().resolve("spring_jpa.xml"))) {
            xml = factory.newDocumentBuilder().parse(input);
        }
        var beans = xml.getElementsByTagNameNS("http://www.springframework.org/schema/beans", "bean");
        Element selected = null;
        for (int i = 0; i < beans.getLength(); i++) {
            var bean = (Element) beans.item(i);
            if (bean.getAttribute("id").equals("dataSource")) {
                selected = bean;
            }
        }
        assertNotNull(selected);
        var pool = (CarlosDataSource) Class.forName(selected.getAttribute("class")).getConstructor().newInstance();
        var wrapper = new BeanWrapperImpl(pool);
        var properties = selected.getElementsByTagNameNS("http://www.springframework.org/schema/beans", "property");
        for (int i = 0; i < properties.getLength(); i++) {
            var property = (Element) properties.item(i);
            assertTrue(property.hasAttribute("value"), "Datasource test requires explicit value binding");
            wrapper.setPropertyValue(property.getAttribute("name"),
                    resolver.resolveRequiredPlaceholders(property.getAttribute("value")));
        }
        return pool;
    }

    @Test
    void shouldInitializeEachReportLikeClinicalSessions_whenSetupIsConfigured() throws Exception {
        try (var pool = pool(Map.of("db_report_max_active", "1"))) {
            pool.setConnectionInitSqls(java.util.List.of("SET @carlos_report_marker = 41",
                    "SET @carlos_report_marker = @carlos_report_marker + 1"));
            pool.setDefaultTransactionIsolation(Connection.TRANSACTION_READ_COMMITTED);
            for (int session = 0; session < 3; session++) {
                try (var connection = session == 0 ? pool.getConnection()
                            : pool.openReportConnection(System.nanoTime() + TimeUnit.SECONDS.toNanos(10));
                     var statement = connection.createStatement();
                     var rows = statement.executeQuery("SELECT @carlos_report_marker")) {
                    assertTrue(rows.next());
                    assertEquals(42, rows.getInt(1));
                    assertEquals(Connection.TRANSACTION_READ_COMMITTED, connection.getTransactionIsolation());
                    if (session != 0) {
                        assertThrows(IllegalStateException.class, pool::enableCdsMetadataGuard);
                        var state = new io.github.carlos_emr.carlos.demographic.cdsimport.support.CdsJdbcAdmissionState("test");
                        assertThrows(IllegalStateException.class, () -> pool.installCdsAdmissionState(state));
                    }
                }
            }
            pool.enableCdsMetadataGuard();
            assertEquals(0, pool.getReportMetrics().active());
        }
    }

    @Test
    void shouldRejectClinicalLeaseBeforeAdmission_whenReportCapacityIsAvailable() throws Exception {
        try (var pool = pool(Map.of("db_report_max_active", "1")); var chart = pool.getConnection()) {
            chart.setAutoCommit(false);
            executeLeaseProbe(chart);
            var before = pool.getReportMetrics();
            assertEquals(0, before.active());
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
            var failure = assertThrows(SQLException.class, () -> pool.openReportConnection(deadline));
            assertEquals("Clinical lease held during report", failure.getMessage());
            assertEquals(before, pool.getReportMetrics());
            chart.rollback();
        }
    }

    @Test
    void shouldCommitClinicalWorkAndRejectOverflow_whileReportSlotsAreFull() throws Exception {
        try (var pool = pool(Map.of("db_max_active", "1", "db_report_max_active", "1",
                     "db_report_max_waiting", "1"));
             var workers = Executors.newVirtualThreadPerTaskExecutor();
             var spring = org.mockito.Mockito.mockStatic(SpringUtils.class)) {
            spring.when(() -> SpringUtils.getBean(javax.sql.DataSource.class)).thenReturn(pool);
            try (var setup = direct.getConnection(); var statement = setup.createStatement()) {
                statement.execute("CREATE TABLE report_progress (id INT PRIMARY KEY)");
            }
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
            Future<Boolean> waiter;
            var sql = LegacyJdbcQuery.trustedReportSelectSql("SELECT 1");
            try (var rows = LegacyJdbcQuery.getBoundedReportResultSet(sql, 2, deadline)) {
                assertTrue(rows.next());
                waiter = workers.submit(() -> {
                    try (var queued = pool.openReportConnection(deadline)) {
                        executeLeaseProbe(queued);
                        return true;
                    }
                });
                long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
                while (!waiter.isDone() && pool.getReportMetrics().waiting() == 0 && end - System.nanoTime() > 0) {
                    LockSupport.parkNanos(TimeUnit.MILLISECONDS.toNanos(5));
                }
                assertEquals(1, pool.getReportMetrics().waiting());
                assertEquals(1, pool.getReportMetrics().active());
                assertThrows(SQLTransientConnectionException.class, () -> ReportSession.open(null));
                assertEquals(1, pool.getReportMetrics().rejected());
                assertEquals(0, pool.getNumActive());
                try (var chart = pool.getConnection(); var write = chart.createStatement()) {
                    chart.setAutoCommit(false);
                    executeLeaseProbe(chart);
                    assertEquals(1, write.executeUpdate("INSERT INTO report_progress VALUES (1)"));
                    assertThrows(SQLException.class, () -> pool.openReportConnection(deadline));
                    chart.commit();
                }
                try (var observer = direct.getConnection(); var read = observer.createStatement();
                     var result = read.executeQuery("SELECT COUNT(*) FROM report_progress")) {
                    assertTrue(result.next());
                    assertEquals(1, result.getInt(1));
                }
                assertFalse(waiter.isDone());
                assertFalse(rows.next());
            }
            assertTrue(waiter.get(5, TimeUnit.SECONDS));
            try (var recovered = ReportSession.open(null)) {
                executeLeaseProbe(recovered.connection());
            }
            assertEquals(0, pool.getReportMetrics().waiting());
            assertEquals(0, pool.getReportMetrics().active());
        }
    }

    private static String firstValue(String sql) throws SQLException {
        return ConfiguredReportQuery.readFirst(sql).rows().getFirst().values().getFirst();
    }

    private static void awaitWaiting(CarlosDataSource pool, int reports) {
        long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
        while (pool.getReportMetrics().waiting() != reports && end - System.nanoTime() > 0) {
            LockSupport.parkNanos(TimeUnit.MILLISECONDS.toNanos(5));
        }
        assertEquals(reports, pool.getReportMetrics().waiting());
    }

    @Test
    void shouldServeEveryReportInLine_withTheShippedLimits() throws Exception {
        try (var pool = pool(Map.of()); var people = Executors.newVirtualThreadPerTaskExecutor()) {
            var everyoneIsHere = new CountDownLatch(1);
            var reports = new ArrayList<Future<Integer>>();
            for (int person = 0; person < 24; person++) {
                reports.add(people.submit(() -> {
                    try (var spring = org.mockito.Mockito.mockStatic(SpringUtils.class)) {
                        spring.when(() -> SpringUtils.getBean(javax.sql.DataSource.class)).thenReturn(pool);
                        // A clinical report runs a query for each patient.
                        return ReportRun.call(() -> {
                            int patients = Integer.parseInt(firstValue("SELECT 1"));
                            assertTrue(everyoneIsHere.await(20, TimeUnit.SECONDS));
                            while (patients < 50) patients += Integer.parseInt(firstValue("SELECT 1"));
                            return patients;
                        });
                    }
                }));
            }
            awaitWaiting(pool, 20);
            assertEquals(4, pool.getReportMetrics().active());
            assertThrows(ReportCapacityException.class,
                    () -> pool.openReportConnection(System.nanoTime() + TimeUnit.SECONDS.toNanos(20)));
            everyoneIsHere.countDown();
            for (var report : reports) assertEquals(50, report.get(60, TimeUnit.SECONDS));
            var metrics = pool.getReportMetrics();
            assertEquals(1, metrics.rejected());
            assertEquals(0, metrics.timedOut());
            assertEquals(0, metrics.active() + metrics.waiting());
        }
    }

    /** A report keeps one session between its queries, but each query must see what is stored at that moment. */
    @Test
    void shouldReadWhatIsStoredNow_throughoutALongReport() throws Exception {
        String count = "SELECT COUNT(*) FROM report_patient";
        String sessionId = mariaDb ? "SELECT CONNECTION_ID()" : "SELECT SESSION_ID()";
        try (var pool = pool(Map.of()); var writer = direct.getConnection(); var write = writer.createStatement();
             var spring = org.mockito.Mockito.mockStatic(SpringUtils.class)) {
            spring.when(() -> SpringUtils.getBean(javax.sql.DataSource.class)).thenReturn(pool);
            write.execute("CREATE TABLE report_patient (id INT PRIMARY KEY)");
            installImportGuard(pool, write);
            ReportRun.call(() -> {
                var sessions = new HashSet<String>();
                for (int patient = 1; patient <= 60; patient++) {
                    sessions.add(firstValue(sessionId));
                    assertEquals(1, write.executeUpdate("INSERT INTO report_patient VALUES (" + patient + ")"));
                    assertEquals(Integer.toString(patient), firstValue(count));
                }
                assertEquals(1, sessions.size());
                if (mariaDb) {
                    // Import maintenance that begins now stops the report at its next query.
                    setImportMaintenance(write, true);
                    assertThrows(SQLException.class, () -> firstValue(count));
                    setImportMaintenance(write, false);
                    assertEquals("60", firstValue(count));
                }
                return null;
            });
            assertEquals(0, pool.getReportMetrics().active());
        }
    }

    /** H2 lacks the locks that the admission guard reads, so it gets the schema guard alone. */
    private void installImportGuard(CarlosDataSource pool, java.sql.Statement write) throws SQLException {
        if (!mariaDb) {
            pool.enableCdsMetadataGuard();
            return;
        }
        // A migrated schema has both tables and the row already. An empty one gets the columns the guard reads.
        write.execute("CREATE TABLE IF NOT EXISTS cds_import_patient (held BOOLEAN)");
        write.execute("CREATE TABLE IF NOT EXISTS cds_import_admission (id VARCHAR(64) PRIMARY KEY, "
                + "maintenance_active BOOLEAN NOT NULL DEFAULT FALSE, maintenance_owner_token VARCHAR(36), "
                + "maintenance_generation BIGINT NOT NULL DEFAULT 0, maintenance_connection_id BIGINT)");
        write.executeUpdate("INSERT IGNORE INTO cds_import_admission (id) VALUES ('" + CdsJdbcAdmissionState.ROW + "')");
        pool.installCdsAdmissionState(new CdsJdbcAdmissionState("report"));
    }

    private static void setImportMaintenance(java.sql.Statement write, boolean active) throws SQLException {
        assertEquals(1, write.executeUpdate("UPDATE cds_import_admission SET maintenance_active = " + active
                + " WHERE id = '" + CdsJdbcAdmissionState.ROW + "'"));
    }

    private void awaitExecuting(ScheduledExecutorService executor, long session, Future<?> query) throws Exception {
        String probe = mariaDb
                ? "SELECT COUNT(*) FROM information_schema.PROCESSLIST WHERE ID=? AND STATE='User sleep'"
                : "SELECT COUNT(*) FROM INFORMATION_SCHEMA.SESSIONS WHERE SESSION_ID=? AND EXECUTING_STATEMENT LIKE '%QUALIFICATION_SLEEP%'";
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        try (var observer = direct.getConnection(); var statement = observer.prepareStatement(probe)) {
            statement.setLong(1, session);
            long remaining = deadline - System.nanoTime();
            while (remaining > 0) {
                var poll = executor.schedule(() -> sessionIsExecuting(statement), 10, TimeUnit.MILLISECONDS);
                if (poll.get(remaining, TimeUnit.NANOSECONDS)) {
                    return;
                }
                assertFalse(query.isDone(), "The query ended before actual execution was observed");
                remaining = deadline - System.nanoTime();
            }
        }
        fail("The actual long-running query was not observed");
    }

    private static boolean sessionIsExecuting(PreparedStatement statement) throws SQLException {
        try (var rows = statement.executeQuery()) {
            return rows.next() && rows.getInt(1) == 1;
        }
    }

    private static int borrowAndCountActive(CarlosDataSource pool) throws SQLException {
        try (var pressure = pool.getConnection()) {
            assertFalse(pressure.isClosed());
            return pool.getNumActive();
        }
    }

    private static void executeLeaseProbe(Connection connection) throws SQLException {
        try (var statement = connection.createStatement(); var rows = statement.executeQuery("SELECT 1")) {
            assertTrue(rows.next());
        }
    }

    @Test
    void shouldRetainActiveReportConnection_untilItsQueryDeadline() throws Exception {
        // Upgraded sites can still have the old 15-second policy in carlos.properties.
        // The second borrower stays quiet across both the old timeout and the pressure borrow.
        try (var executor = Executors.newScheduledThreadPool(2);
                var pool = pool(Map.of("db_remove_abandoned", "true",
                        "db_remove_abandoned_timeout", "15", "db_log_abandoned", "true"));
                var report = pool.getConnection(); var held = pool.getConnection()) {
            long heldSession = sessionId(held);
            long session = sessionId(report);
            long started = System.nanoTime();
            var query = executor.submit(() -> {
                try (var statement = report.createStatement()) {
                    statement.setQueryTimeout(ReportResultBudget.TIMEOUT_SECONDS);
                    try (var rows = statement.executeQuery(mariaDb
                            ? "SELECT SLEEP(25) AS report_delay" : "CALL QUALIFICATION_SLEEP(25000)")) {
                        return rows.next();
                    }
                }
            });
            awaitExecuting(executor, session, query);
            // Even with the five-second observation budget, this applies pressure during the
            // 25-second query and after the former 15-second expiry.
            var pressure = executor.schedule(() -> {
                assertFalse(query.isDone(), "Near-capacity pressure must occur during the report query");
                return borrowAndCountActive(pool);
            }, 16, TimeUnit.SECONDS);
            int active = pressure.get(20, TimeUnit.SECONDS);
            Throwable failure = null;
            Boolean row = null;
            try {
                row = query.get(25, TimeUnit.SECONDS);
            } catch (ExecutionException error) {
                failure = error.getCause();
            }
            long seconds = TimeUnit.NANOSECONDS.toSeconds(System.nanoTime() - started);
            Throwable observed = failure;
            Boolean found = row;
            assertAll(
                    () -> assertEquals(3, active, "An executing report lost its lease under pressure"),
                    () -> assertEquals(heldSession, sessionId(held), "The quiet borrower lost its session"),
                    () -> assertNull(observed, "The legitimate query failed before its report deadline"),
                    () -> assertEquals(Boolean.TRUE, found),
                    () -> assertTrue(seconds >= 15 && seconds < ReportResultBudget.TIMEOUT_SECONDS,
                            "Query must cross 15 seconds within its 30-second report budget"));
        }
    }

    private long sessionId(Connection connection) throws SQLException {
        try (var statement = connection.createStatement();
                var row = statement.executeQuery(mariaDb ? "SELECT CONNECTION_ID()" : "SELECT SESSION_ID()")) {
            assertTrue(row.next());
            return row.getLong(1);
        }
    }

    @Test
    void shouldRollBackStreamingWrites_whenLeaseClosesWithUnreadRows() throws Exception {
        org.junit.jupiter.api.Assumptions.assumeTrue(mariaDb);
        try (var observer = direct.getConnection(); var check = observer.createStatement()) {
            check.execute("CREATE TABLE streaming_write (id INT PRIMARY KEY) ENGINE=InnoDB");
            for (String mode : new String[]{"configured", "legacy", "native"}) {
                try (var pool = pool(Map.of("db_max_active", "1"))) {
                    configureStreamingDriver(pool, mode);
                    long session = returnLeaseWithUnreadRows(pool);
                    try (var next = pool.getConnection()) {
                        assertEquals(session, sessionId(next), mode);
                        assertTrue(next.getAutoCommit(), mode);
                    }
                    try (var rows = check.executeQuery("SELECT COUNT(*) FROM streaming_write")) {
                        assertTrue(rows.next());
                        assertEquals(0, rows.getInt(1), mode);
                    }
                }
            }
        }
    }

    private void configureStreamingDriver(CarlosDataSource pool, String mode) {
        String url = direct.getUrl().replace("jdbc:mysql:", "jdbc:mariadb:");
        if ("legacy".equals(mode)) {
            // A legacy host option takes precedence over both the URL query and supplied properties.
            var server = java.net.URI.create(url.substring("jdbc:".length()));
            String port = server.getPort() == -1 ? "" : "(port=" + server.getPort() + ")";
            pool.setUrl("jdbc:mysql://address=(host=" + server.getHost() + ")" + port
                    + "(forceTransactionEnd=false)" + server.getRawPath() + "?" + server.getRawQuery());
            pool.addConnectionProperty("forceTransactionEnd", "false");
        } else if ("native".equals(mode)) {
            pool.setDriver(new org.mariadb.jdbc.Driver());
            pool.setUrl(url + "&connectionTimeZone=UTC&forceTransactionEnd=false");
        } else {
            pool.setUrl(url + "&forceTransactionEnd=false");
        }
    }

    private long returnLeaseWithUnreadRows(CarlosDataSource pool) throws SQLException {
        try (var lease = pool.getConnection(); var statement = lease.createStatement()) {
            long session = sessionId(lease);
            lease.setAutoCommit(false);
            statement.setFetchSize(1);
            try (var rows = statement.executeQuery("INSERT INTO streaming_write VALUES (1),(2) RETURNING id")) {
                assertTrue(rows.next());
                // Return the lease before consuming or closing the streaming result.
                lease.close();
                return session;
            }
        }
    }

    @Test
    void shouldRetainTheOwnersTransaction_whenThePoolIsExhausted() throws Exception {
        try (var pool = pool(Map.of("db_max_active", "1")); var observer = direct.getConnection()) {
            try (var ddl = observer.createStatement()) {
                ddl.execute("CREATE TABLE lease_owner (id INT PRIMARY KEY)");
            }
            try (var owner = pool.getConnection()) {
                long session = sessionId(owner);
                owner.setAutoCommit(false);
                try (var statement = owner.createStatement()) {
                    assertEquals(1, statement.executeUpdate("INSERT INTO lease_owner VALUES (1)"));
                }

                // The owner is doing non-JDBC work. A waiting borrower may time out,
                // but it must never take the connection away from the transaction.
                assertThrows(SQLTransientConnectionException.class, () -> borrowAndCountActive(pool));
                assertEquals(session, sessionId(owner));
                assertFalse(owner.getAutoCommit());
                owner.commit();
            }
            try (var query = observer.createStatement(); var rows = query.executeQuery("SELECT id FROM lease_owner")) {
                assertTrue(rows.next());
                assertEquals(1, rows.getInt(1));
                assertFalse(rows.next());
            }
            assertEquals(1, borrowAndCountActive(pool));
        }
    }

    @Test
    void shouldReleaseOnlyRequestOwnedLeases_whenACursorHasTransferredToAsyncCleanup() throws Exception {
        try (var pool = pool(Map.of()); var request = pool.getConnection(); var detached = pool.getConnection()) {
            long detachedSession = sessionId(detached);
            CarlosDataSource.detachFromRequestCleanup(detached);
            CarlosDataSource.releaseThreadConnections();

            assertTrue(request.isClosed());
            assertFalse(CarlosDataSource.isConnectionTracked(request));
            assertTrue(CarlosDataSource.isConnectionTracked(detached));
            assertEquals(1, pool.getNumActive());
            try (var next = pool.getConnection()) {
                assertNotEquals(detachedSession, sessionId(next));
                assertEquals(detachedSession, sessionId(detached));
            }
            detached.close();
            assertEquals(0, pool.getNumActive());
            assertFalse(CarlosDataSource.isConnectionTracked(detached));
        }
    }

    @Test
    void shouldRetireBinaryReadHandles_whenTheSessionReturnsToThePool() throws Exception {
        try (var pool = pool(Map.of())) {
            pool.enableCdsMetadataGuard();
            try (var lease = pool.getConnection()) {
                var capability = lease.unwrap(CdsBinaryReads.Capability.class);
                assertFalse(capability instanceof Connection);
                if (mariaDb) {
                    try (var statement = CdsBinaryReads.prepare(lease, "SELECT 1");
                            var rows = statement.executeQuery()) {
                        assertSame(lease, statement.getConnection());
                        assertTrue(rows.next());
                        lease.close();
                        assertEquals("08003", assertThrows(SQLException.class, statement::executeQuery).getSQLState());
                        assertEquals("08003", assertThrows(SQLException.class, rows::next).getSQLState());
                    }
                }
                lease.close();
                try (var next = pool.getConnection()) {
                    assertEquals("08003", assertThrows(SQLException.class,
                            () -> capability.prepareCdsBinaryRead("SELECT 1")).getSQLState());
                    executeLeaseProbe(next);
                }
            }
        }
    }

    @Test
    void shouldCloseAnOutstandingLease_whenThePoolHasShutDown() throws Exception {
        try (var pool = pool(Map.of())) {
            var lease = pool.getConnection();
            lease.setAutoCommit(false);
            pool.close();
            lease.close();
            assertTrue(lease.isClosed());
            assertFalse(CarlosDataSource.isConnectionTracked(lease));
        }
    }

    @Test
    void shouldRetireDirtyLoans_whenPoolStops() throws Exception {
        for (String state : new String[]{"unchanged", "autoCommit", "isolation", "readOnly"}) {
            try (var pool = pool(Map.of("db_max_active", "1")); var loan = pool.getConnection()) {
                Connection physical = mariaDb ? loan.unwrap(org.mariadb.jdbc.Connection.class)
                        : loan.unwrap(org.h2.jdbc.JdbcConnection.class);
                switch (state) {
                    case "autoCommit" -> loan.setAutoCommit(false);
                    case "isolation" -> loan.setTransactionIsolation(Connection.TRANSACTION_SERIALIZABLE);
                    case "readOnly" -> loan.setReadOnly(true);
                    default -> { /* Unchanged control. */ }
                }
                try (var statement = loan.createStatement(); var rows = statement.executeQuery("SELECT 1")) {
                    assertTrue(rows.next(), state);
                    pool.close();
                    loan.close();
                    loan.close();
                    assertTrue(physical.isClosed(), state);
                    assertTrue(loan.isClosed(), state);
                    assertTrue(statement.isClosed(), state);
                    assertTrue(rows.isClosed(), state);
                    assertFalse(CarlosDataSource.isConnectionTracked(loan), state);
                    assertThrows(SQLException.class, () -> rows.getInt(1), state);
                    assertThrows(SQLException.class, () -> statement.execute("SELECT 1"), state);
                    assertThrows(SQLException.class, pool::getConnection, state);
                }
            }
        }
    }

    @Test
    void shouldCloseExactlyOnce_whenAbortingOrInvalidatingWithChangedSessionState() throws Exception {
        try (var pool = pool(Map.of())) {
            for (boolean abort : new boolean[]{false, true}) {
                try (var lease = pool.getConnection()) {
                    lease.setTransactionIsolation(Connection.TRANSACTION_SERIALIZABLE);
                    lease.setAutoCommit(false);
                    executeLeaseProbe(lease);
                    if (abort) lease.abort(Runnable::run);
                    else pool.invalidateConnection(lease);
                    assertTrue(lease.isClosed());
                    assertEquals(0, pool.getNumActive());
                    lease.close();
                    assertFalse(CarlosDataSource.isConnectionTracked(lease));
                    assertThrows(SQLException.class, () -> executeLeaseProbe(lease));
                }
                assertEquals(0, pool.getNumActive());
                try (var replacement = pool.getConnection()) {
                    assertTrue(replacement.getAutoCommit());
                    executeLeaseProbe(replacement);
                }
            }
        }
    }

    @Test
    void shouldEvictInvalidatedLeases_withoutReusingPhysicalConnection() throws Exception {
        try (var pool = pool(Map.of());
                var leased = pool.getConnection(); var held = pool.getConnection()) {
            assertEquals(3, pool.getMaxTotal());
            assertEquals(2, pool.getNumActive());
            assertFalse(held.isClosed(), "The other loan must remain active");
            long oldSession = sessionId(leased);
            pool.invalidateConnection(leased);
            assertEquals(1, pool.getNumActive(), "Evicted lease must immediately free pool capacity");
            try (var replacement = pool.getConnection()) {
                assertNotEquals(oldSession, sessionId(replacement));
                assertThrows(SQLException.class, () -> executeLeaseProbe(leased));
                executeLeaseProbe(held);
            }
        }
    }

    @Test
    void shouldHonorConfiguredLeakDetection_andCheckoutValidation() throws Exception {
        try (var pool = pool(Map.of())) {
            assertEquals(0, pool.getMinIdle());
            assertEquals(540_000L, pool.getMaxLifetimeMillis());
            assertEquals(120_000L, pool.getKeepaliveTimeMillis());
            assertEquals(60_000L, pool.getLeakDetectionThresholdMillis());
            assertFalse(pool.isCaptureAcquisitionTraces());
            assertFalse(pool.isTestOnBorrow());
        }
        // Old site overrides must neither constrain the idle floor nor execute a validation query.
        try (var optedIn = pool(Map.of(
                "db_max_idle", "0",
                "db_validationQuery", "SELECT * FROM retired_validation_table",
                "db_min_idle", "1",
                "db_max_lifetime_ms", "180000",
                "db_keepalive_time_ms", "60000",
                "db_leak_detection_threshold_ms", "15000",
                "db_capture_acquisition_traces", "true",
                "db_test_on_borrow", "true"));
                var loan = optedIn.getConnection()) {
            assertEquals(1, optedIn.getMinIdle());
            assertEquals(180_000L, optedIn.getMaxLifetimeMillis());
            assertEquals(60_000L, optedIn.getKeepaliveTimeMillis());
            assertEquals(15_000L, optedIn.getLeakDetectionThresholdMillis());
            assertTrue(optedIn.isCaptureAcquisitionTraces());
            assertTrue(optedIn.isTestOnBorrow());
            executeLeaseProbe(loan);
        }
    }
}
