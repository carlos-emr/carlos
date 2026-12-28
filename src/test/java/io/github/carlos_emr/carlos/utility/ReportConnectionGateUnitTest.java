/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.utility;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.SQLTimeoutException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

@Tag("unit")
class ReportConnectionGateUnitTest {
    private static long end() {
        return System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
    }

    @Test
    void shouldReleaseOnlyAfterClosing_whenSessionInitializationFails() throws Exception {
        Connection raw = mock(Connection.class);
        var statement = mock(java.sql.Statement.class);
        when(raw.createStatement()).thenReturn(statement);
        SQLException failure = new SQLException("setup failed");
        when(statement.execute("SET @marker = 1")).thenThrow(failure);
        var pool = new CarlosDataSource() {
            @Override protected CarlosConnectionFactory createConnectionFactory() {
                return () -> raw;
            }
        };
        try (pool) {
            pool.setConnectionInitSqls(java.util.List.of("SET @marker = 1", "SET @marker = 2"));
            assertThatThrownBy(() -> pool.openReportConnection(end())).isSameAs(failure);
            verify(statement, never()).execute("SET @marker = 2");
            verify(statement).close();
            verify(raw).close();
            assertThat(pool.getReportMetrics().active()).isZero();
        }
    }

    @Test
    void shouldStopFurtherSetup_whenLoginIsCancelled() throws Exception {
        Connection raw = mock(Connection.class);
        var statement = mock(java.sql.Statement.class);
        when(raw.createStatement()).thenReturn(statement);
        var cancelled = new java.util.concurrent.atomic.AtomicBoolean();
        when(statement.execute("SET @marker = 1")).thenAnswer(invocation -> {
            cancelled.set(true);
            return false;
        });
        assertThatThrownBy(() -> CarlosHikariPoolBridge.initializeSession(raw,
                java.util.List.of("SET @marker = 1", "SET @marker = 2"), cancelled::get))
                .isInstanceOf(SQLTimeoutException.class);
        verify(statement, never()).execute("SET @marker = 2");
        verify(statement).close();
    }

    @Test
    void shouldRetainSlotForLateLogin_whenDriverOutlivesDeadline() throws Exception {
        Connection late = mock(Connection.class);
        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var gate = new ReportConnectionGate(1, cancelled -> {
            entered.countDown();
            try {
                if (!release.await(10, TimeUnit.SECONDS)) throw new SQLException("Test barrier timed out");
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new SQLException(e);
            }
            return late;
        });
        try {
            assertThatThrownBy(() -> gate.open(System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(500)))
                    .isInstanceOf(SQLTimeoutException.class);
            assertThat(entered.getCount()).isZero();
            assertThat(gate.metrics().active()).isOne();
            assertThatThrownBy(() -> gate.open(System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(50)))
                    .isInstanceOf(SQLTimeoutException.class);
            assertThat(gate.metrics().waiting()).isZero();
        } finally {
            release.countDown();
        }
        verify(late, timeout(5000)).close();
        verify(late, never()).createStatement();
        assertThat(gate.metrics().timedOut()).isEqualTo(2);
    }

    @Test
    void shouldInterruptWaitersAndRetireSessions_whenShuttingDown() throws Exception {
        Connection raw = mock(Connection.class);
        var gate = new ReportConnectionGate(1, cancelled -> raw);
        try (var executor = Executors.newVirtualThreadPerTaskExecutor(); var lease = gate.open(end())) {
            var waiter = executor.submit(() -> gate.open(end()));
            long deadline = end();
            while (gate.metrics().waiting() == 0 && System.nanoTime() < deadline) Thread.sleep(5);
            assertThat(gate.metrics().waiting()).isOne();
            gate.shutdown();
            gate.shutdown();
            assertThatThrownBy(() -> waiter.get(2, TimeUnit.SECONDS)).hasCauseInstanceOf(SQLException.class);
            verify(raw, timeout(5000)).abort(any());
            verify(raw, timeout(5000)).close();
            assertThatThrownBy(() -> gate.open(end())).isInstanceOf(SQLException.class);
        }
        verify(raw).close();
        assertThat(gate.metrics().active()).isZero();
        assertThat(gate.metrics().discarded()).isOne();
    }

    @Test
    void shouldRecoverAfterFailure_whenLoginOrCloseFails() throws Exception {
        var factory = mock(CarlosConnectionFactory.class);
        var failed = mock(Connection.class);
        var healthy = mock(Connection.class);
        when(factory.createConnection()).thenThrow(new SQLException("login")).thenReturn(failed, healthy);
        doThrow(new SQLException("close")).when(failed).close();
        var gate = new ReportConnectionGate(1, cancelled -> factory.createConnection());
        assertThatThrownBy(() -> gate.open(end())).isInstanceOf(SQLException.class);
        assertThatThrownBy(() -> gate.open(end()).close()).isInstanceOf(SQLException.class);
        verify(failed).abort(any());
        try (var recovered = gate.open(end())) {
            assertThat(recovered.isClosed()).isFalse();
        }
        verify(healthy).close();
        assertThat(gate.metrics().active()).isZero();
    }
}
