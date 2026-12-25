/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.report.reportByTemplate;

import io.github.carlos_emr.carlos.db.LegacyJdbcQuery;
import io.github.carlos_emr.carlos.test.base.IsolatedJpaTestDatabase;
import io.github.carlos_emr.carlos.utility.CarlosDataSource;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.Map;
import java.util.Properties;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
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
        values.put("db_max_active", "3");
        values.put("db_min_idle", "0");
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
        try (var executor = Executors.newScheduledThreadPool(2); var pool = pool(Map.of());
                var report = pool.getConnection(); var held = pool.getConnection()) {
            assertFalse(held.isClosed(), "The other active loan creates near-capacity pressure");
            long session;
            try (var statement = report.createStatement();
                    var row = statement.executeQuery(mariaDb ? "SELECT CONNECTION_ID()" : "SELECT SESSION_ID()")) {
                assertTrue(row.next());
                session = row.getLong(1);
            }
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
            boolean reclaimed = pressure.get(20, TimeUnit.SECONDS) != 3;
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
                    () -> assertFalse(reclaimed, "An executing report was reclaimed as an abandoned lease"),
                    () -> assertNull(observed, "The legitimate query failed before its report deadline"),
                    () -> assertEquals(Boolean.TRUE, found),
                    () -> assertTrue(seconds >= 15 && seconds < ReportResultBudget.TIMEOUT_SECONDS,
                            "Query must cross 15 seconds within its 30-second report budget"),
                    () -> assertTrue(pool.getRemoveAbandonedTimeoutDuration().getSeconds()
                            > ReportResultBudget.TIMEOUT_SECONDS_CEILING,
                            "Default reclamation must exceed every supported report deadline"));
        }
    }

    @Test
    void shouldRetireIdleAbandonedLeases_withExplicitShortTimeoutOverride() throws Exception {
        try (var executor = Executors.newSingleThreadScheduledExecutor();
                var pool = pool(Map.of("db_remove_abandoned_timeout", "1"))) {
            pool.setRemoveAbandonedOnMaintenance(false);
            try (var idle = pool.getConnection(); var held = pool.getConnection()) {
                assertEquals(2, pool.getNumActive());
                long delayMs = pool.getRemoveAbandonedTimeoutDuration().plusMillis(200).toMillis();
                int activeAfterReclaim = executor
                        .schedule(() -> borrowAndCountActive(pool), delayMs, TimeUnit.MILLISECONDS)
                        .get(5, TimeUnit.SECONDS);
                assertEquals(1, activeAfterReclaim);
                assertTrue(idle.isClosed());
                assertTrue(held.isClosed());
                assertThrows(SQLException.class, () -> executeLeaseProbe(idle));
            }
        }
    }

    @Test
    void shouldReclaimOnlyIdleLeases_whenMaintenanceRunsDuringALongQuery() throws Exception {
        try (var executor = Executors.newScheduledThreadPool(2);
                var pool = pool(Map.of("db_remove_abandoned_timeout", "1"))) {
            pool.setRemoveAbandonedOnBorrow(false);
            try (var report = pool.getConnection(); var detached = pool.getConnection();
                    var idle = pool.getConnection()) {
                CarlosDataSource.detachFromRequestCleanup(detached);
                long session;
                try (var statement = report.createStatement();
                        var row = statement.executeQuery(mariaDb ? "SELECT CONNECTION_ID()" : "SELECT SESSION_ID()")) {
                    assertTrue(row.next());
                    session = row.getLong(1);
                }
                var query = executor.submit(() -> {
                    try (var statement = report.prepareStatement(mariaDb
                            ? "SELECT SLEEP(4)" : "CALL QUALIFICATION_SLEEP(4000)");
                            var rows = statement.executeQuery()) {
                        return rows.next();
                    }
                });
                awaitExecuting(executor, session, query);
                long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(3);
                long remaining = deadline - System.nanoTime();
                while (pool.getNumActive() == 3 && remaining > 0) {
                    if (executor.schedule(() -> pool.getNumActive() < 3, 25, TimeUnit.MILLISECONDS)
                            .get(remaining, TimeUnit.NANOSECONDS)) {
                        break;
                    }
                    remaining = deadline - System.nanoTime();
                }
                assertTrue(idle.isClosed(), "Maintenance must run without another borrow");
                assertFalse(query.isDone());
                assertTrue(query.get(6, TimeUnit.SECONDS));
                executeLeaseProbe(report);
                executeLeaseProbe(detached);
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
                    lease.close();
                    assertTrue(lease.isClosed());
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
            pool.invalidateConnection(leased);
            assertEquals(1, pool.getNumActive(), "Evicted lease must immediately free pool capacity");
            assertEquals(2, borrowAndCountActive(pool));
            if (mariaDb) {
                assertThrows(SQLException.class, () -> executeLeaseProbe(leased),
                        "The evicted physical lease should no longer execute queries");
            }
        }
    }

    @Test
    void shouldHonorConfiguredTimeout_withoutDisablingLeakDetection() throws Exception {
        try (var pool = pool(Map.of(
                "db_remove_abandoned_timeout", "17",
                "db_leak_detection_threshold_ms", "15000"))) {
            assertEquals(17, pool.getRemoveAbandonedTimeoutDuration().getSeconds());
            assertEquals(15000L, pool.getLeakDetectionThresholdMillis());
            assertTrue(pool.getRemoveAbandonedOnBorrow());
            assertTrue(pool.getRemoveAbandonedOnMaintenance());
            assertTrue(pool.getLogAbandoned());
            assertFalse(pool.isCaptureAcquisitionTraces());
            assertFalse(pool.isTestOnBorrow());
        }
        try (var optedIn = pool(Map.of("db_test_on_borrow", "true"))) {
            assertTrue(optedIn.isTestOnBorrow());
        }
    }
}
