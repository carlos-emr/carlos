/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.utility;

import com.zaxxer.hikari.HikariDataSource;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import java.util.UUID;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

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
            assertThat(pool.isWrapperFor(HikariDataSource.class)).isTrue();
            assertThat(pool.unwrap(HikariDataSource.class)).isSameAs(delegate);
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
    void shouldKeepJdbcBackReferencesOnTheTrackedLease_whenReclamationIsEnabled() throws Exception {
        try (var pool = newH2Pool()) {
            pool.setRemoveAbandonedOnBorrow(true);
            try (var lease = pool.getConnection();
                    var statement = lease.prepareStatement("SELECT 1");
                    var rows = statement.executeQuery()) {
                assertThat(lease.unwrap(Connection.class)).isSameAs(lease);
                assertThat(lease.getMetaData().getConnection()).isSameAs(lease);
                assertThat(rows.getStatement()).isSameAs(statement);
                assertThat(statement.getConnection()).isSameAs(lease);
                pool.invalidateConnection(lease);
                assertThat(rows.isClosed()).isTrue();
                assertThat(statement.isClosed()).isTrue();
                assertThatThrownBy(rows::next).isInstanceOf(SQLException.class);
            }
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
    void shouldPropagateValidationTimeout_toHikariConfigAndLiveMxBean() throws Exception {
        try (CarlosDataSource pool = newH2Pool()) {
            pool.setMaxWaitMillis(15_000L);
            pool.setValidationQueryTimeout(java.time.Duration.ofSeconds(11));

            HikariDataSource hikari = (HikariDataSource) pool.createDataSource();
            assertThat(hikari.getValidationTimeout()).isEqualTo(11_000L);
            assertThat(pool.getValidationQueryTimeoutDuration()).isEqualTo(java.time.Duration.ofSeconds(11));

            // Updating validation timeout dynamically clamps to connection timeout.
            pool.setValidationQueryTimeout(java.time.Duration.ofSeconds(30));
            assertThat(hikari.getValidationTimeout()).isEqualTo(15_000L);

            // Tightening connection timeout also clamps live validation timeout.
            pool.setMaxWaitMillis(4_000L);
            assertThat(hikari.getConnectionTimeout()).isEqualTo(4_000L);
            assertThat(hikari.getValidationTimeout()).isEqualTo(4_000L);
        }
    }

    @Test
    void shouldExecuteMultipleConnectionInitSqlsViaBatch_withoutAllowMultiQueries() throws Exception {
        try (CarlosDataSource pool = newH2Pool()) {
            pool.setConnectionInitSqls(List.of("SET @carlos_init_a = 10", "SET @carlos_init_b = 32"));
            try (Connection conn = pool.getConnection();
                 Statement st = conn.createStatement();
                 ResultSet rs = st.executeQuery("SELECT @carlos_init_a + @carlos_init_b")) {
                assertThat(rs.next()).isTrue();
                assertThat(rs.getInt(1)).isEqualTo(42);
            }
        }
    }

    @Test
    void shouldRejectNonProxyOrClosedPoolConnections_whenEvictingDirectlyThroughBridge() throws Exception {
        Connection nonProxy = org.mockito.Mockito.mock(Connection.class);
        assertThat(CarlosHikariPoolBridge.tryEvict(null, nonProxy)).isFalse();
        assertThat(CarlosDataSource.tryEvictFromPool(null, nonProxy)).isFalse();
        assertThatThrownBy(() -> CarlosHikariPoolBridge.validateEvictable(null, nonProxy))
                .isInstanceOf(IllegalStateException.class);

        try (CarlosDataSource pool = newH2Pool()) {
            HikariDataSource hikari = (HikariDataSource) pool.createDataSource();
            assertThat(CarlosHikariPoolBridge.tryEvict(hikari, nonProxy)).isFalse();
            assertThat(CarlosDataSource.tryEvictFromPool(hikari, nonProxy)).isFalse();
            assertThatThrownBy(() -> CarlosHikariPoolBridge.validateEvictable(hikari, nonProxy))
                    .isInstanceOf(IllegalStateException.class);

            try (Connection raw = hikari.getConnection()) {
                assertThat(CarlosDataSource.tryEvictFromPool(hikari, raw)).isTrue();
                assertThat(pool.getNumActive()).isZero();
            }

            pool.close();
            assertThat(CarlosHikariPoolBridge.tryEvict(hikari, nonProxy)).isFalse();
            assertThatThrownBy(() -> CarlosHikariPoolBridge.evict(hikari, nonProxy))
                    .isInstanceOf(IllegalStateException.class);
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
