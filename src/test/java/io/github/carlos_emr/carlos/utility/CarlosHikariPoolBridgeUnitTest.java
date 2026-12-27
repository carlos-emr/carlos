/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.utility;

import com.zaxxer.hikari.HikariDataSource;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.sql.Connection;
import java.sql.Driver;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.SQLTransientConnectionException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests verifying that {@link CarlosDataSource} delegates connection pooling to
 * {@link HikariDataSource} via {@link CarlosHikariPoolBridge}, enforces MariaDB-safe pool
 * lifetimes, executes {@code connectionInitSqls}, supports eviction, and honors the opt-in
 * acquisition stack-trace toggle.
 *
 * @since 2026-12-24
 */
@Tag("unit")
@Isolated
class CarlosHikariPoolBridgeUnitTest extends CarlosUnitTestBase {

    @AfterEach
    void tearDown() {
        CarlosDataSource.clearTrackingState();
    }

    @Test
    void shouldBackDataSourceWithHikariPool_whenBorrowingAndClosingConnections() throws Exception {
        try (CarlosDataSource pool = newH2Pool()) {
            assertThat(pool.isWrapperFor(DataSource.class)).isTrue();
            assertThat(pool.unwrap(DataSource.class)).isSameAs(pool);
            assertThat(pool.isWrapperFor(HikariDataSource.class)).isFalse();
            assertThatThrownBy(() -> pool.unwrap(HikariDataSource.class)).isInstanceOf(SQLException.class);
            assertThat(pool.isPoolInitialized()).isFalse();

            DataSource delegate = pool.createDataSource();
            assertThat(pool.isWrapperFor(HikariDataSource.class)).isFalse();
            assertThatThrownBy(() -> pool.unwrap(HikariDataSource.class)).isInstanceOf(SQLException.class);
            assertThat(delegate).isInstanceOf(HikariDataSource.class);

            HikariDataSource hikari = (HikariDataSource) delegate;
            assertThat(hikari.getMaximumPoolSize()).isEqualTo(4);
            assertThat(hikari.getMinimumIdle()).isEqualTo(2);
            assertThat(hikari.getMaxLifetime()).isEqualTo(CarlosHikariPoolBridge.DEFAULT_MAX_LIFETIME_MS);
            assertThat(hikari.getKeepaliveTime()).isEqualTo(CarlosHikariPoolBridge.DEFAULT_KEEPALIVE_TIME_MS);

            try (Connection conn = pool.getConnection();
                 Statement st = conn.createStatement();
                 ResultSet rs = st.executeQuery("SELECT 1")) {
                assertThat(rs.next()).isTrue();
                assertThat(rs.getInt(1)).isEqualTo(1);
                assertThat(pool.getNumActive()).isEqualTo(1);
            }

            assertThat(pool.getNumActive()).isZero();
            assertThat(pool.getNumIdle()).isGreaterThanOrEqualTo(1);
        }
    }

    @Test
    void shouldKeepCredentialsAndPoolControlsPrivate_whenHikariUsesThePhysicalFactory() throws Exception {
        try (var pool = newH2Pool()) {
            pool.setDefaultTransactionIsolation(Connection.TRANSACTION_READ_COMMITTED);
            var hikari = (HikariDataSource) pool.createDataSource();
            var physicalFactory = hikari.getDataSource();
            for (DataSource source : List.of(pool, physicalFactory)) {
                assertThat(source.isWrapperFor(DataSource.class)).isTrue();
                assertThat(source.unwrap(DataSource.class)).isSameAs(source);
                assertThat(source.isWrapperFor(HikariDataSource.class)).isFalse();
                assertThatThrownBy(() -> source.unwrap(HikariDataSource.class)).isInstanceOf(SQLException.class);
                assertThatThrownBy(() -> source.getConnection("unused", "unused"))
                        .isInstanceOf(java.sql.SQLFeatureNotSupportedException.class);
                assertThatThrownBy(source::getParentLogger)
                        .isInstanceOf(java.sql.SQLFeatureNotSupportedException.class);
                var log = new java.io.PrintWriter(java.io.Writer.nullWriter());
                source.setLogWriter(log);
                assertThat(source.getLogWriter()).isSameAs(log);
            }
            try (var lease = pool.getConnection()) {
                assertThat(lease.getTransactionIsolation()).isEqualTo(Connection.TRANSACTION_READ_COMMITTED);
            }
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldReplenishThePool_whenMariaDbAcceptsButNeverSendsItsGreeting(boolean nativeDriver) throws Exception {
        var transport = new org.mariadb.jdbc.Driver();
        var opens = new AtomicInteger();
        // Script healthy sessions on either side of a real, stalled Connector/J handshake.
        var first = healthySession();
        var replacement = healthySession();
        try (var server = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"));
             var drivers = mockConstruction(org.mariadb.jdbc.Driver.class, (driver, context) ->
                     when(driver.connect(any(), any())).thenAnswer(call -> switch (opens.incrementAndGet()) {
                         case 1 -> first;
                         case 2 -> transport.connect(call.getArgument(0), call.getArgument(1));
                         default -> replacement;
                     }));
             var pool = new CarlosDataSource()) {
            server.setSoTimeout(5000);
            if (nativeDriver) pool.setDriver(new org.mariadb.jdbc.Driver());
            pool.setUrl("jdbc:mariadb://127.0.0.1:" + server.getLocalPort()
                    + "/fixture?connectTimeout=0&socketTimeout=0");
            pool.setMaxTotal(1);
            pool.setMinIdle(1);
            pool.setMaxWaitMillis(500);
            // Initialize on this thread so the driver construction is in the mock scope.
            pool.createDataSource();
            assertThat(drivers.constructed()).hasSize(1);
            try (var lease = pool.getConnection()) {
                pool.invalidateConnection(lease);
            }
            try (var stalled = server.accept()) {
                stalled.setSoTimeout(5000);
                // The client must abandon the socket without a server-side close.
                assertThat(stalled.getInputStream().read()).isEqualTo(-1);
                try (var next = pool.getConnection()) {
                    assertThat(next.unwrap(org.mariadb.jdbc.Connection.class)).isSameAs(replacement);
                }
            }
        }
    }

    private static org.mariadb.jdbc.Connection healthySession() throws SQLException {
        var session = mock(org.mariadb.jdbc.Connection.class, org.mockito.Answers.RETURNS_DEEP_STUBS);
        when(session.unwrap(org.mariadb.jdbc.Connection.class)).thenReturn(session);
        when(session.getContext().getConnectionTimeZone()).thenReturn(java.util.TimeZone.getTimeZone("UTC"));
        when(session.getAutoCommit()).thenReturn(true);
        when(session.isValid(org.mockito.ArgumentMatchers.anyInt())).thenReturn(true);
        return session;
    }

    @ParameterizedTest
    @CsvSource({
            "mariadb,0,65000,750", "mariadb,60000,65000,750", "mariadb,200,65000,200",
            "mysql,0,65000,750", "mysql,100,65000,100",
            "mariadb,0,150,150", "mariadb,400,150,400", "mysql,0,0,750"
    })
    void shouldCapOnlyTheHandshake_whenOpeningPooledMariaDbSessions(
            String scheme, int configured, int socket, int expected) throws Exception {
        var session = healthySession();
        var captured = new Properties();
        try (var drivers = mockConstruction(org.mariadb.jdbc.Driver.class, (driver, context) ->
                     when(driver.connect(any(), any())).thenAnswer(call -> {
                         captured.putAll(call.<Properties>getArgument(1));
                         return session;
                     }));
             var pool = new CarlosDataSource()) {
            pool.setUrl("jdbc:" + scheme + "://localhost/fixture?connectTimeout=" + configured
                    + "&socketTimeout=" + socket);
            pool.setMaxWaitMillis(750);
            pool.setMinIdle(1);
            pool.setMaxTotal(1);
            pool.createDataSource();
            assertThat(drivers.constructed()).hasSize(1);
            assertThat(captured).containsEntry("connectTimeout", Integer.toString(expected))
                    .containsEntry("socketTimeout", Integer.toString(socket));
        }
    }

    @Test
    void shouldForceTransactionEndOnlyForPooledOpens_whenGivenANativeDriverAndBareUrl() throws SQLException {
        var driver = mock(org.mariadb.jdbc.Driver.class);
        var url = "jdbc:mariadb://localhost/fixture";
        var factory = new CarlosDriverConnectionFactory(driver, url, new Properties());
        when(driver.connect(any(), any())).thenAnswer(call -> healthySession());
        try (var pooled = factory.createConnection(750); var direct = factory.createConnection()) {
            verify(driver).connect(eq(url + "?forceTransactionEnd=true&connectTimeout=750"), any());
            verify(driver).connect(eq(url), any());
        }
    }

    @ParameterizedTest
    @CsvSource({
            "0,0,750", "0,150,150", "400,150,400", "2000,65000,750"
    })
    void shouldBoundNativeLoginOnly_whenUrlOverridesProperties(int connect, int socket, int expected)
            throws SQLException {
        var driver = mock(org.mariadb.jdbc.Driver.class);
        var options = new Properties();
        options.setProperty("connectTimeout", "100");
        var url = "jdbc:mariadb://localhost/fixture?connectTimeout=" + connect
                + "&socketTimeout=" + socket + "&forceTransactionEnd=false";
        var factory = new CarlosDriverConnectionFactory(driver, url, options);
        when(driver.connect(any(), any())).thenAnswer(call -> {
            var config = org.mariadb.jdbc.Configuration.parse(call.getArgument(0), call.getArgument(1));
            assertThat(config.connectTimeout()).isEqualTo(expected);
            assertThat(config.socketTimeout()).isEqualTo(socket);
            assertThat(config.nonMappedOptions()).containsEntry("forceTransactionEnd", "true");
            return healthySession();
        });
        try (var ignored = factory.createConnection(750)) {
            assertThat(factory.properties()).containsOnlyKeys("connectTimeout").containsEntry("connectTimeout", "100");
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"jdbc:other:fixture", "jdbc:mariadb://localhost/fixture?connectTimeout=-1"})
    void shouldRejectInvalidNativeSettings_beforePooledLogin(String url) {
        var factory = new CarlosDriverConnectionFactory(new org.mariadb.jdbc.Driver(), url, new Properties());
        assertThatThrownBy(() -> factory.createConnection(750)).isInstanceOf(SQLException.class);
    }

    @Test
    void shouldKeepPoolLoginAndReportDeadlinesSeparate_whenUsingTheSameDriver() throws Exception {
        var url = "jdbc:mysql://localhost/fixture?connectTimeout=0&socketTimeout=65000&forceTransactionEnd=false";
        var options = new Properties();
        options.setProperty("connectTimeout", "3000");
        var captured = new Properties();
        try (var drivers = mockConstruction(org.mariadb.jdbc.Driver.class, (driver, context) ->
                     when(driver.connect(any(), any())).thenAnswer(call -> {
                         captured.putAll(call.<Properties>getArgument(1));
                         return healthySession();
                     }));
             var pool = new CarlosDataSource()) {
            var driver = new MariaDbCompatibilityDriver();
            pool.setDriver(driver);
            pool.setUrl(url);
            pool.setConnectionProperties("connectTimeout=3000");
            pool.setMaxWaitMillis(5000);
            pool.setMinIdle(1);
            pool.setMaxTotal(1);
            var physical = ((HikariDataSource) pool.createDataSource()).getDataSource();
            assertThat(drivers.constructed()).hasSize(1);
            assertThat(captured).containsEntry("connectTimeout", "3000").containsEntry("forceTransactionEnd", "true");
            physical.setLoginTimeout(1);
            try (var ignored = physical.getConnection()) {
                assertThat(physical.getLoginTimeout()).isOne();
                assertThat(captured).containsEntry("connectTimeout", "1000").containsEntry("socketTimeout", "65000");
            }
            physical.setLoginTimeout(0);
            try (var ignored = physical.getConnection()) {
                assertThat(captured).containsEntry("connectTimeout", "3000").containsEntry("socketTimeout", "65000");
            }
            try (var ignored = driver.connect(url, options, 250)) {
                assertThat(captured).containsEntry("connectTimeout", "250").containsEntry("socketTimeout", "250")
                        .containsEntry("forceTransactionEnd", "false");
            }
            assertThat(options).containsOnlyKeys("connectTimeout").containsEntry("connectTimeout", "3000");
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"-1", "bad"})
    void shouldRejectInvalidConnectTimeout_beforeOpeningAPooledSocket(String value) {
        var factory = new CarlosDriverConnectionFactory(new MariaDbCompatibilityDriver(),
                "jdbc:mariadb://localhost/fixture?connectTimeout=" + value, new Properties());
        assertThatThrownBy(() -> factory.createConnection(750))
                .isInstanceOfSatisfying(SQLException.class, failure -> assertThat(failure.getSQLState()).isEqualTo("08001"));
    }

    @Test
    void shouldExecuteConnectionInitSqls_whenOpeningPhysicalConnections() throws Exception {
        try (CarlosDataSource pool = newH2Pool()) {
            pool.setConnectionInitSqls(List.of("SET @carlos_init_marker = 42"));
            try (Connection conn = pool.getConnection();
                 Statement st = conn.createStatement();
                 ResultSet rs = st.executeQuery("SELECT @carlos_init_marker")) {
                assertThat(rs.next()).isTrue();
                assertThat(rs.getInt(1)).isEqualTo(42);
            }
        }
    }

    @Test
    void shouldPreserveWrapperIdentityAndNativeUnwrap_whenGuardingPhysicalConnections() throws Exception {
        var policy = new CarlosHikariPoolBridge.ReturnPolicy();
        try (var physical = java.sql.DriverManager.getConnection("jdbc:h2:mem:identity_" + UUID.randomUUID())) {
            var guarded = policy.guard(physical);
            assertThat(java.lang.reflect.Proxy.isProxyClass(guarded.getClass())).isFalse();
            assertThat(guarded.equals(guarded)).isTrue();
            assertThat(guarded.equals(physical)).isFalse();
            assertThat(guarded.hashCode()).isEqualTo(System.identityHashCode(guarded));
            assertThat(guarded.toString()).isEqualTo(physical.toString());
            assertThat(guarded.isWrapperFor(org.h2.jdbc.JdbcConnection.class)).isTrue();
            assertThat(guarded.unwrap(org.h2.jdbc.JdbcConnection.class)).isSameAs(physical);
        }
    }

    @Test
    void shouldKeepJdbcBackReferencesOnTheTrackedLease_whenUsingPooledConnections() throws Exception {
        try (var pool = newH2Pool()) {
            try (var lease = pool.getConnection();
                    var statement = lease.prepareStatement("SELECT 1");
                    var rows = statement.executeQuery()) {
                assertThat(lease.unwrap(Connection.class)).isSameAs(lease);
                assertThat(lease.getMetaData().getConnection()).isSameAs(lease);
                assertThat(rows.getStatement()).isSameAs(statement);
                assertThat(statement.getConnection()).isSameAs(lease);
                assertThat(statement.isWrapperFor(Statement.class)).isTrue();
                assertThat(statement.unwrap(Statement.class)).isSameAs(statement);
                assertThat(rows.isWrapperFor(ResultSet.class)).isTrue();
                assertThat(rows.unwrap(ResultSet.class)).isSameAs(rows);
                assertThat(rows.isClosed()).isFalse();
                pool.invalidateConnection(lease);
                assertThat(rows.isClosed()).isTrue();
                assertThat(statement.isClosed()).isTrue();
                assertThatThrownBy(rows::next).isInstanceOf(SQLException.class);
            }
        }
    }

    @Test
    void shouldPreserveDriverCursorSemantics_whenReadingDatabaseMetadata() throws Exception {
        try (var pool = newH2Pool(); var lease = pool.getConnection();
                var tables = lease.getMetaData().getTables(null, null, "%", null)) {
            // H2 creates its metadata cursor without a statement.
            assertThat(tables.getStatement()).isNull();
            assertThat(tables.isWrapperFor(Connection.class)).isFalse();
            assertThatThrownBy(() -> tables.unwrap(Connection.class)).isInstanceOf(SQLException.class);
            assertThat(tables.next()).isTrue();
            assertThat(tables.getString("TABLE_NAME")).isNotBlank();
            tables.close();
            assertThat(tables.isClosed()).isTrue();
            assertThat(lease.isValid(1)).isTrue();
        }
    }

    @Test
    void shouldBoundTheEntireValidatedCheckout_whenTheReplacementDriverIgnoresInterruption() throws Exception {
        DataSource source = mock(DataSource.class);
        Connection stale = mock(Connection.class);
        Connection late = mock(Connection.class);
        var validating = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var discarded = new CountDownLatch(1);
        when(source.getConnection()).thenReturn(stale, late);
        when(late.isValid(org.mockito.ArgumentMatchers.anyInt())).thenAnswer(invocation -> {
            validating.countDown();
            // Simulate a driver that can finish validation after the caller times out.
            while (release.getCount() != 0) {
                try {
                    if (!release.await(10, TimeUnit.SECONDS)) throw new AssertionError("Driver never released");
                } catch (InterruptedException ignored) {
                    // No interrupt support in this synthetic driver.
                }
            }
            return true;
        });
        org.mockito.Mockito.doAnswer(call -> {
            discarded.countDown();
            return null;
        }).when(late).close();
        try (var pool = new CarlosDataSource() {
            @Override protected DataSource createDataSource() { return source; }
        }; var callers = Executors.newSingleThreadExecutor()) {
            pool.setTestOnBorrow(true);
            pool.setMaxWaitMillis(500);
            var checkout = callers.submit(() -> pool.getConnection());
            try {
                assertThat(validating.await(3, TimeUnit.SECONDS)).isTrue();
                assertThatThrownBy(() -> checkout.get(3, TimeUnit.SECONDS))
                        .hasCauseInstanceOf(SQLTransientConnectionException.class);
                verify(stale).close();
            } finally {
                release.countDown();
            }
            assertThat(discarded.await(3, TimeUnit.SECONDS)).isTrue();
            assertThat(CarlosDataSource.trackedConnectionCount()).isZero();
        }
    }

    @Test
    void shouldRejectForeignHikariProxies_whenTheSourceCannotProveOwnership() throws Exception {
        try (var first = newH2Pool(); var second = newH2Pool()) {
            var foreign = (HikariDataSource) first.createDataSource();
            var owner = (HikariDataSource) second.createDataSource();
            try (var raw = owner.getConnection()) {
                assertThat(CarlosDataSource.tryEvictFromPool(foreign, raw)).isFalse();
                assertThat(raw.isValid(1)).isTrue();
                assertThat(second.getNumActive()).isOne();
            }
            assertThat(second.getNumActive()).isZero();
        }
    }

    @Test
    void shouldEvictAndUntrackConnection_whenInvalidated() throws Exception {
        try (CarlosDataSource pool = newH2Pool()) {
            Connection conn = pool.getConnection();
            assertThat(pool.getNumActive()).isEqualTo(1);
            assertThat(CarlosDataSource.isConnectionTracked(conn)).isTrue();

            pool.invalidateConnection(conn);

            assertThat(CarlosDataSource.isConnectionTracked(conn)).isFalse();
            assertThat(pool.getNumActive()).isZero();
        }
    }

    @Test
    void shouldSkipAcquisitionStackTraceCapture_whenDisabledForProduction() throws Exception {
        try (CarlosDataSource pool = newH2Pool()) {
            pool.setCaptureAcquisitionTraces(false);
            try (Connection conn = pool.getConnection();
                 LogCapture capture = LogCapture.forLogger(CarlosDataSource.logger.getName())) {
                assertThat(CarlosDataSource.isConnectionTracked(conn)).isTrue();
                CarlosDataSource.logDebugMapToError();
                assertThat(capture.messages()).anySatisfy(msg ->
                        assertThat(msg).contains(conn.toString()).doesNotContain(".trackConnection("));
            }
        }
    }

    @Test
    void shouldRejectBorrowAfterClose_whenPoolIsClosed() throws Exception {
        CarlosDataSource pool = newH2Pool();
        try (Connection conn = pool.getConnection()) {
            assertThat(conn.isClosed()).isFalse();
        }
        pool.close();

        assertThat(pool.isClosed()).isTrue();
        assertThat(pool.getNumActive()).isZero();
        assertThat(pool.getNumIdle()).isZero();
        assertThatThrownBy(pool::getConnection).isInstanceOf(SQLException.class);
    }

    @Test
    void shouldRejectCheckoutBeforeStartingPoolWork_whenAlreadyClosed() throws Exception {
        var pool = org.mockito.Mockito.spy(new CarlosDataSource());
        pool.close();
        assertThatThrownBy(pool::getConnection).isInstanceOf(SQLException.class)
                .hasMessage("Data source is closed");
        assertThatThrownBy(pool::acquireOrdinaryAdmissionLease).isInstanceOf(SQLException.class)
                .hasMessage("Data source closed");
        verify(pool, org.mockito.Mockito.never()).createDataSource();
    }

    @ParameterizedTest
    @CsvSource({"15000,11,11000", "15000,30,15000", "4000,11,4000", "250,5,250"})
    void shouldBoundValidationByTheCheckoutWait_whenInitializing(long wait, int seconds, long expected)
            throws Exception {
        try (CarlosDataSource pool = newH2Pool()) {
            pool.setValidationQueryTimeout(java.time.Duration.ofSeconds(seconds));
            pool.setMaxWaitMillis(wait);
            HikariDataSource hikari = (HikariDataSource) pool.createDataSource();
            assertThat(hikari.getConnectionTimeout()).isEqualTo(wait);
            assertThat(hikari.getValidationTimeout()).isEqualTo(expected);
            assertThat(pool.getValidationQueryTimeoutDuration()).isEqualTo(java.time.Duration.ofSeconds(seconds));
        }
    }

    @ParameterizedTest
    @CsvSource({"-1,0,32,20000,1", "0,-1,32,20000,1", "2,1,2,250,1", "3,249,3,250,1",
            "4,250,4,250,0", "12,90000,12,90000,0"})
    void shouldWarnOnlyOnce_whenNormalizingLegacyLimits(int capacity, long wait, int expectedSize,
            long expectedWait, int warnings) throws Exception {
        try (CarlosDataSource pool = newH2Pool();
             LogCapture capture = LogCapture.forLogger(CarlosDataSource.logger.getName())) {
            pool.setMaxTotal(capacity);
            pool.setMaxWaitMillis(wait);
            HikariDataSource hikari = (HikariDataSource) pool.createDataSource();
            assertThat(pool.createDataSource()).isSameAs(hikari);
            assertThat(hikari.getMaximumPoolSize()).isEqualTo(expectedSize);
            assertThat(hikari.getConnectionTimeout()).isEqualTo(expectedWait);
            assertThat(capture.messages()).filteredOn(message -> message.contains("Unsupported JDBC limits"))
                    .hasSize(warnings)
                    .allSatisfy(message -> assertThat(message).contains(
                            "db_max_active=" + expectedSize, "db_max_wait=" + expectedWait));
        }
    }

    @Test
    void shouldExecuteMixedSetAndSelectConnectionInitSqls_whenOpeningPhysicalConnections() throws Exception {
        try (CarlosDataSource pool = newH2Pool()) {
            pool.setConnectionInitSqls(List.of(
                    "SET @carlos_init_a = 10",
                    "SELECT 1",
                    "SET @carlos_init_b = 32"));
            try (Connection conn = pool.getConnection();
                 Statement st = conn.createStatement();
                 ResultSet rs = st.executeQuery("SELECT @carlos_init_a + @carlos_init_b")) {
                assertThat(rs.next()).isTrue();
                assertThat(rs.getInt(1)).isEqualTo(42);
            }
        }
    }

    @Test
    void shouldProtectFactoryProperties_whenDriverMutatesPropertiesOnConnect() throws Exception {
        Properties initial = new Properties();
        initial.setProperty("user", "FAKE-user");
        initial.setProperty("customOpt", "kept");
        List<String> observedValues = new ArrayList<>();
        Driver mutatingDriver = mock(Driver.class);
        when(mutatingDriver.connect(eq("jdbc:h2:mem:mutating"), any(Properties.class))).thenAnswer(call -> {
            Properties passed = call.getArgument(1);
            observedValues.add(passed.getProperty("customOpt"));
            passed.clear();
            return mock(Connection.class);
        });

        CarlosDriverConnectionFactory factory =
                new CarlosDriverConnectionFactory(mutatingDriver, "jdbc:h2:mem:mutating", initial);
        initial.clear();

        assertThat(factory.createConnection()).isNotNull();
        assertThat(factory.createConnection()).isNotNull();
        assertThat(observedValues).containsExactly("kept", "kept");
        assertThat(factory.properties().getProperty("customOpt")).isEqualTo("kept");
    }

    @Test
    void shouldClosePhysicalConnection_whenInitSqlFails() throws Exception {
        assertInitFailure(new SQLException("synthetic init SQL failure"), new SQLException("synthetic close failure"));
        assertInitFailure(new AssertionError("synthetic init error"), null);
        assertInitFailure(new AssertionError("synthetic init error"), new IllegalStateException("close failed"));
        var same = new IllegalStateException("same driver failure");
        assertInitFailure(same, same);
    }

    private static void assertInitFailure(Throwable initFailure, Throwable closeFailure) throws Exception {
        Connection physical = mock(Connection.class);
        Statement initStmt = mock(Statement.class);
        when(physical.createStatement()).thenReturn(initStmt);
        when(initStmt.execute("SET @carlos_bad = 1")).thenThrow(initFailure);
        if (closeFailure != null) doThrow(closeFailure).when(physical).close();

        try (CarlosDataSource pool = new CarlosDataSource() {
            @Override
            protected CarlosConnectionFactory createConnectionFactory() {
                return () -> physical;
            }
        }) {
            pool.setConnectionInitSqls(List.of("SET @carlos_bad = 1"));
            pool.setMaxTotal(1);
            pool.setMaxWaitMillis(1_000L);

            var thrown = assertThatThrownBy(pool::createDataSource);
            if (initFailure instanceof SQLException) thrown.isSameAs(initFailure);
            else thrown.rootCause().isSameAs(initFailure);
            verify(physical).close();
            if (closeFailure == null || closeFailure == initFailure) assertThat(initFailure.getSuppressed()).isEmpty();
            else assertThat(initFailure.getSuppressed()).containsExactly(closeFailure);
        }
    }

    @Test
    void shouldRejectNonProxyOrClosedPoolConnections_whenEvictingDirectlyThroughBridge() throws Exception {
        Connection nonProxy = mock(Connection.class);
        assertThat(CarlosHikariPoolBridge.tryEvict(null, nonProxy)).isFalse();
        assertThat(CarlosDataSource.tryEvictFromPool(null, nonProxy)).isFalse();
        assertThatThrownBy(() -> CarlosHikariPoolBridge.validateEvictable(null, nonProxy))
                .isInstanceOf(IllegalStateException.class);

        assertThat(CarlosHikariPoolBridge.threadsAwaitingConnection(null)).isZero();
        assertThat(CarlosHikariPoolBridge.normalizeConnectionTimeout(0L))
                .isEqualTo(CarlosHikariPoolBridge.DEFAULT_CONNECTION_TIMEOUT_MS);

        try (CarlosDataSource pool = newH2Pool()) {
            HikariDataSource hikari = (HikariDataSource) pool.createDataSource();
            assertThat(CarlosHikariPoolBridge.tryEvict(hikari, nonProxy)).isFalse();
            assertThat(CarlosDataSource.tryEvictFromPool(hikari, nonProxy)).isFalse();
            assertThatThrownBy(() -> CarlosHikariPoolBridge.validateEvictable(hikari, nonProxy))
                    .isInstanceOf(IllegalStateException.class);

            try (Connection raw = hikari.getConnection()) {
                assertThat(CarlosDataSource.tryEvictFromPool(hikari, raw)).isFalse();
                assertThat(raw.isValid(1)).isTrue();
                assertThat(pool.getNumActive()).isOne();
            }

            pool.close();
            assertThat(CarlosHikariPoolBridge.activeConnections(hikari)).isZero();
            assertThat(CarlosHikariPoolBridge.idleConnections(hikari)).isZero();
            assertThat(CarlosHikariPoolBridge.threadsAwaitingConnection(hikari)).isZero();
            assertThat(CarlosHikariPoolBridge.tryEvict(hikari, nonProxy)).isFalse();
            assertThatThrownBy(() -> CarlosHikariPoolBridge.evict(hikari, nonProxy))
                    .isInstanceOf(IllegalStateException.class);
        }
    }

    @Test
    void shouldAvoidReflectiveProxiesAndHandleRetiredMetadataSafely_whenPoolHandlesRetire() throws Exception {
        try (CarlosDataSource pool = newH2Pool();
             Connection lease = pool.getConnection();
             Statement stmt = lease.createStatement();
             java.sql.PreparedStatement prepared = lease.prepareStatement("SELECT 1");
             java.sql.CallableStatement callable = lease.prepareCall("SELECT 1")) {
            java.sql.DatabaseMetaData metaData = lease.getMetaData();
            try (ResultSet rows = prepared.executeQuery();
                 ResultSet callableRows = callable.executeQuery();
                 ResultSet metaRows = metaData.getTables(null, null, "%", null)) {
                assertThat(java.lang.reflect.Proxy.isProxyClass(stmt.getClass())).isFalse();
                assertThat(java.lang.reflect.Proxy.isProxyClass(prepared.getClass())).isFalse();
                assertThat(java.lang.reflect.Proxy.isProxyClass(callable.getClass())).isFalse();
                assertThat(java.lang.reflect.Proxy.isProxyClass(metaData.getClass())).isFalse();
                assertThat(java.lang.reflect.Proxy.isProxyClass(rows.getClass())).isFalse();
                assertThat(callableRows.getStatement()).isSameAs(callable);

                assertThat(stmt.getConnection()).isSameAs(lease);
                assertThat(prepared.getConnection()).isSameAs(lease);
                assertThat(callable.getConnection()).isSameAs(lease);
                assertThat(metaData.getConnection()).isSameAs(lease);
                assertThat(metaData.isWrapperFor(java.sql.DatabaseMetaData.class)).isTrue();
                assertThat(metaData.unwrap(java.sql.DatabaseMetaData.class)).isSameAs(metaData);
                assertThat(metaData.isWrapperFor(String.class)).isFalse();
                assertThat(rows.isWrapperFor(ResultSet.class)).isTrue();
                assertThat(rows.unwrap(ResultSet.class)).isSameAs(rows);
                assertThat(rows.isWrapperFor(String.class)).isFalse();
                assertThat(stmt.toString()).isNotBlank();
                assertThat(prepared.toString()).isNotBlank();
                assertThat(callable.toString()).isNotBlank();
                assertThat(metaData.toString()).isNotBlank();
                assertThat(rows.toString()).isNotBlank();
                int major = metaData.getDriverMajorVersion();
                int minor = metaData.getDriverMinorVersion();

                var policy = new CarlosHikariPoolBridge.ReturnPolicy();
                Connection guardedClose = policy.guardClose(lease);
                assertThat(java.lang.reflect.Proxy.isProxyClass(guardedClose.getClass())).isFalse();
                assertThat(guardedClose.toString()).isEqualTo(lease.toString());

                pool.invalidateConnection(lease);

                // Non-SQLException Object/DatabaseMetaData methods must not throw UndeclaredThrowableException.
                assertThat(stmt.toString()).startsWith("Retired");
                assertThat(prepared.toString()).startsWith("Retired");
                assertThat(callable.toString()).startsWith("Retired");
                assertThat(metaData.toString()).isEqualTo("RetiredDatabaseMetaData");
                assertThat(rows.toString()).isEqualTo("RetiredResultSet");
                assertThat(metaData.getDriverMajorVersion()).isEqualTo(major);
                assertThat(metaData.getDriverMinorVersion()).isEqualTo(minor);

                assertThat(stmt.isClosed()).isTrue();
                assertThat(prepared.isClosed()).isTrue();
                assertThat(callable.isClosed()).isTrue();
                assertThat(rows.isClosed()).isTrue();
                assertThat(metaRows.isClosed()).isTrue();

                assertThatThrownBy(rows::getStatement)
                        .isInstanceOfSatisfying(SQLException.class,
                                ex -> assertThat(ex.getSQLState()).isEqualTo("08003"));
                assertThatThrownBy(metaRows::getStatement)
                        .isInstanceOfSatisfying(SQLException.class,
                                ex -> assertThat(ex.getSQLState()).isEqualTo("08003"));
                assertThatThrownBy(metaData::getURL)
                        .isInstanceOfSatisfying(SQLException.class,
                                ex -> assertThat(ex.getSQLState()).isEqualTo("08003"));
                assertThatThrownBy(() -> metaData.unwrap(String.class))
                        .isInstanceOfSatisfying(SQLException.class,
                                ex -> assertThat(ex.getSQLState()).isEqualTo("08003"));
                assertThatThrownBy(() -> metaData.isWrapperFor(String.class))
                        .isInstanceOfSatisfying(SQLException.class,
                                ex -> assertThat(ex.getSQLState()).isEqualTo("08003"));
            }
        }
    }

    @Test
    void shouldNormalizePoolLimitsAndKeepIdleTimeoutConsistent_whenInitializing() throws Exception {
        try (CarlosDataSource pool = newH2Pool()) {
            pool.setMinIdle(-5);
            assertThat(pool.getMinIdle()).isZero();
            pool.setMaxWaitMillis(10L);
            assertThat(pool.getMaxWaitMillis()).isEqualTo(250L);
            pool.setMaxWait(null);
            assertThat(pool.getMaxWaitMillis()).isEqualTo(CarlosHikariPoolBridge.DEFAULT_CONNECTION_TIMEOUT_MS);
            pool.setLeakDetectionThresholdMillis(500L);
            assertThat(pool.getLeakDetectionThresholdMillis()).isEqualTo(2_000L);
            pool.setLeakDetectionThresholdMillis(-1L);
            assertThat(pool.getLeakDetectionThresholdMillis()).isZero();
            pool.setMinIdle(1);
            pool.setMaxLifetimeMillis(10_000L);
            HikariDataSource hikari = (HikariDataSource) pool.createDataSource();
            assertThat(pool.getMaxLifetimeMillis()).isEqualTo(30_000L);
            assertThat(hikari.getMaxLifetime()).isEqualTo(30_000L);
            assertThat(hikari.getIdleTimeout()).isLessThan(30_000L);
        }

        // Cover keepalive halving/disabling and all JDBC transaction isolation mappings.
        try (CarlosDataSource pool = newH2Pool()) {
            pool.setDefaultTransactionIsolation(Connection.TRANSACTION_NONE);
            assertThatThrownBy(pool::createDataSource).isInstanceOf(SQLException.class);
        }
        int[] isolations = {
                Connection.TRANSACTION_READ_UNCOMMITTED,
                Connection.TRANSACTION_REPEATABLE_READ,
                Connection.TRANSACTION_SERIALIZABLE
        };
        long[][] keepaliveCases = {
                {0L, 0L, 0L},
                {80_000L, 80_000L, 40_000L},
                {40_000L, 40_000L, 0L}
        };
        for (int i = 0; i < isolations.length; i++) {
            try (CarlosDataSource pool = newH2Pool()) {
                pool.setMaxLifetimeMillis(keepaliveCases[i][0]);
                pool.setKeepaliveTimeMillis(keepaliveCases[i][1]);
                pool.setDefaultTransactionIsolation(isolations[i]);
                HikariDataSource hikari = (HikariDataSource) pool.createDataSource();
                assertThat(hikari.getKeepaliveTime()).isEqualTo(keepaliveCases[i][2]);
            }
        }
    }

    @ParameterizedTest
    @CsvSource({"45000,60000,45000,0", "120000,90000,90000,60000", "0,75000,75000,120000"})
    void shouldApplyRelatedLimitsInEitherSetterOrder_whenOpeningThePool(long lifetime, long leak,
            long expectedLeak, long expectedKeepalive) throws Exception {
        for (boolean limitsFirst : new boolean[]{false, true}) {
            try (CarlosDataSource pool = newH2Pool()) {
                if (limitsFirst) {
                    pool.setMaxTotal(2);
                    pool.setMaxLifetimeMillis(lifetime);
                }
                pool.setMinIdle(10);
                pool.setLeakDetectionThresholdMillis(leak);
                pool.setKeepaliveTimeMillis(120_000L);
                if (!limitsFirst) {
                    pool.setMaxTotal(2);
                    pool.setMaxLifetimeMillis(lifetime);
                }
                HikariDataSource hikari = (HikariDataSource) pool.createDataSource();
                assertThat(pool.getMinIdle()).isEqualTo(2);
                assertThat(hikari.getMinimumIdle()).isEqualTo(2);
                assertThat(hikari.getMaximumPoolSize()).isEqualTo(2);
                assertThat(hikari.getMaxLifetime()).isEqualTo(lifetime);
                assertThat(pool.getLeakDetectionThresholdMillis()).isEqualTo(expectedLeak);
                assertThat(hikari.getLeakDetectionThreshold()).isEqualTo(expectedLeak);
                assertThat(pool.getKeepaliveTimeMillis()).isEqualTo(expectedKeepalive);
                assertThat(hikari.getKeepaliveTime()).isEqualTo(expectedKeepalive);
            }
        }
    }

    @ParameterizedTest
    @CsvSource({"false, false", "true, false", "true, true"})
    void shouldCloseDiscardedEntryOffCaller_whenCloseTimeoutIsUnsupportedOrFails(
            boolean supportsTimeout, boolean alreadyClosed) throws Exception {
        var source = mock(HikariDataSource.class);
        var physical = mock(Connection.class);
        var policy = new CarlosHikariPoolBridge.ReturnPolicy();
        var guarded = policy.guard(physical);
        var closedBy = new java.util.concurrent.CompletableFuture<Thread>();
        when(physical.isClosed()).thenReturn(alreadyClosed);
        doThrow(new SQLException("cannot set timeout")).when(physical).setNetworkTimeout(any(), eq(15_000));
        org.mockito.Mockito.doAnswer(call -> {
            closedBy.complete(Thread.currentThread());
            return null;
        }).when(physical).close();
        when(source.getConnection()).thenAnswer(call -> {
            // Hikari's inline discard must defer even the physical isClosed probe.
            if (!guarded.isClosed() && supportsTimeout) guarded.setNetworkTimeout(Runnable::run, 15_000);
            guarded.close();
            throw new SQLTransientConnectionException("pool wait exhausted");
        });
        try (var pool = new CarlosDataSource()) {
            assertThatThrownBy(() -> policy.borrowWarm(pool, source, System.nanoTime() + 500_000_000L))
                    .isInstanceOf(SQLTransientConnectionException.class);
            assertThat(closedBy.get(3, TimeUnit.SECONDS)).isNotSameAs(Thread.currentThread());
            verify(physical, org.mockito.Mockito.times(supportsTimeout && !alreadyClosed ? 1 : 0))
                    .setNetworkTimeout(any(), eq(15_000));
            verify(physical).close();
        }
    }

    @Test
    void shouldAvoidSocketWork_whenTheDeadlineExpiresWaitingForAnAgedEntry() throws Exception {
        var source = mock(HikariDataSource.class);
        var physical = mock(Connection.class);
        var policy = new CarlosHikariPoolBridge.ReturnPolicy();
        var guarded = policy.guard(physical);
        when(source.getConnection()).thenAnswer(call -> {
            guarded.setNetworkTimeout(Runnable::run, 5_000);
            try {
                assertThat(guarded.isValid(5)).isFalse();
            } finally {
                guarded.setNetworkTimeout(Runnable::run, 30_000);
            }
            throw new java.sql.SQLTransientConnectionException("pool wait exhausted");
        });
        try (var pool = new CarlosDataSource()) {
            assertThatThrownBy(() -> policy.borrowWarm(pool, source, System.nanoTime() - 1L))
                    .isInstanceOf(java.sql.SQLTransientConnectionException.class);
            org.mockito.Mockito.verifyNoInteractions(physical);
        }
    }

    @Test
    void shouldReturnLateWarmHandoff_whenHikariSkipsValidation() throws Exception {
        var source = mock(HikariDataSource.class);
        var candidate = mock(Connection.class);
        when(source.getConnection()).thenReturn(candidate);
        var policy = new CarlosHikariPoolBridge.ReturnPolicy();
        try (var pool = new CarlosDataSource()) {
            long expired = System.nanoTime() - 1L;
            assertThatThrownBy(() -> policy.borrowWarm(pool, source, expired))
                    .isInstanceOf(java.sql.SQLTransientConnectionException.class)
                    .hasMessage("JDBC checkout deadline exceeded");
            verify(candidate, org.mockito.Mockito.timeout(3_000)).close();
            assertThat(CarlosDataSource.trackedConnectionCount()).isZero();
        }
    }

    @Test
    void shouldFallbackGracefully_whenWarmPoolIsClosedOrOverridden() throws Exception {
        // The public Hikari API reports a closed pool without inspecting its MXBean.
        try (CarlosDataSource pool = newH2Pool()) {
            HikariDataSource hikari = (HikariDataSource) pool.createDataSource();
            hikari.close();
            assertThatThrownBy(pool::getConnection)
                    .isInstanceOf(SQLException.class);
        }

        // Unmanaged sources have no CARLOS policy. Keep their checkout off the caller.
        HikariDataSource stubHikari = mock(HikariDataSource.class);
        Connection stubConn = mock(Connection.class);
        when(stubHikari.getConnection()).thenReturn(stubConn);
        assertThat(CarlosHikariPoolBridge.activeConnections(stubHikari)).isZero();
        assertThat(CarlosHikariPoolBridge.idleConnections(stubHikari)).isZero();
        assertThat(CarlosHikariPoolBridge.threadsAwaitingConnection(stubHikari)).isZero();
        Connection nonHikariConn = mock(Connection.class);
        DataSource nonHikariSource = mock(DataSource.class);
        when(nonHikariSource.getConnection()).thenReturn(nonHikariConn);
        var overrideSource = new java.util.concurrent.atomic.AtomicReference<DataSource>();
        try (CarlosDataSource pool = new CarlosDataSource() {
            @Override
            protected DataSource createDataSource() throws SQLException {
                DataSource custom = overrideSource.get();
                return custom != null ? custom : super.createDataSource();
            }
        }) {
            pool.setDriverClassName("org.h2.Driver");
            pool.setUrl("jdbc:h2:mem:fallback_override_" + UUID.randomUUID().toString().replace("-", "") + ";DB_CLOSE_DELAY=-1");
            pool.setUsername("sa");
            pool.setPassword("");
            pool.createDataSource();

            overrideSource.set(nonHikariSource);
            try (Connection leased = pool.getConnection()) {
                assertThat(leased.isClosed()).isFalse();
            }
            verify(nonHikariConn).close();

            overrideSource.set(stubHikari);
            try (Connection leased = pool.getConnection()) {
                assertThat(leased.isClosed()).isFalse();
            }
            verify(stubConn).close();
        }

        // Aged validation completing after an already-expired deadline still rejects the borrow
        // and returns the healthy connection asynchronously.
        try (CarlosDataSource pool = newH2Pool()) {
            pool.setMaxTotal(1);
            pool.setMinIdle(1);
            HikariDataSource hikari = (HikariDataSource) pool.createDataSource();
            var policy = (CarlosHikariPoolBridge.ReturnPolicy) hikari.getExceptionOverride();
            try (Connection first = pool.getConnection()) {
                assertThat(first.isValid(1)).isTrue();
            }
            Thread.sleep(java.time.Duration.ofMillis(600));
            assertThatThrownBy(() -> policy.borrowWarm(pool, hikari, System.nanoTime() - 1L))
                    .isInstanceOf(java.sql.SQLTransientConnectionException.class);
            long waitUntil = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
            while ((pool.getNumActive() != 0 || pool.getNumIdle() != 1) && System.nanoTime() < waitUntil) {
                java.util.concurrent.locks.LockSupport.parkNanos(TimeUnit.MILLISECONDS.toNanos(10));
            }
            assertThat(pool.getNumActive()).isZero();
            assertThat(pool.getNumIdle()).isOne();
        }
    }

    private static CarlosDataSource newH2Pool() {
        CarlosDataSource pool = new CarlosDataSource();
        pool.setDriverClassName("org.h2.Driver");
        pool.setUrl("jdbc:h2:mem:hikari_bridge_" + UUID.randomUUID().toString().replace("-", "") + ";DB_CLOSE_DELAY=-1");
        pool.setUsername("sa");
        pool.setPassword("");
        pool.setMaxTotal(4);
        pool.setMinIdle(2);
        return pool;
    }
}
