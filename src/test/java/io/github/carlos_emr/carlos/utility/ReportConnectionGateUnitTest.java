/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.utility;

import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.SQLTimeoutException;
import java.util.ArrayList;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.LockSupport;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

@Tag("unit")
class ReportConnectionGateUnitTest extends CarlosUnitTestBase {
    private static ReportConnectionGate gate(CarlosConnectionFactory factory) {
        return gate(1, 1, factory);
    }

    private static ReportConnectionGate gate(int active, int waiting, CarlosConnectionFactory factory) {
        return new ReportConnectionGate(active, waiting, factory, (raw, cancelled) -> raw);
    }

    private static CarlosDataSource source(Connection raw) {
        var source = new CarlosDataSource() {
            @Override protected CarlosConnectionFactory createConnectionFactory() {
                return () -> raw;
            }
        };
        source.setReportMaxActive("1");
        return source;
    }

    private static long end() {
        return System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
    }

    /** A cleanup thread writes the message, so it can arrive a moment after the slot is free. */
    private static void assertLogged(LogCapture log, String message) {
        long deadline = end();
        while (log.events().isEmpty() && deadline - System.nanoTime() > 0) {
            LockSupport.parkNanos(TimeUnit.MILLISECONDS.toNanos(1));
        }
        assertThat(log.messages()).containsExactly(message);
    }

    static void awaitWaiting(ReportConnectionGate gate, int reports) {
        long deadline = end();
        while (gate.metrics().waiting() != reports && deadline - System.nanoTime() > 0) {
            LockSupport.parkNanos(TimeUnit.MILLISECONDS.toNanos(1));
        }
        assertThat(gate.metrics().waiting()).isEqualTo(reports);
    }

    @Test
    void shouldQueueANewReport_whenASlotIsFreeButItsWaiterHasNotWoken() throws Exception {
        var raw = mock(Connection.class);
        var gate = gate(() -> raw);
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            var first = gate.open(end());
            var second = executor.submit(() -> {
                gate.open(end()).close();
                return true;
            });
            awaitWaiting(gate, 1);
            // The second report cannot leave the queue while this thread holds the monitor, so the queue
            // still looks full although the slot is free. The third report's own wait lets the second go.
            synchronized (gate) {
                first.close();
                assertThat(gate.metrics()).extracting(ReportConnectionGate.Metrics::waiting,
                        ReportConnectionGate.Metrics::active).containsExactly(1, 0);
                gate.open(end()).close();
            }
            assertThat(second.get(5, TimeUnit.SECONDS)).isTrue();
        }
        verify(raw, times(3)).close();
        assertThat(gate.metrics().rejected()).isZero();
        assertThat(gate.metrics().active()).isZero();
    }

    @Test
    void shouldQueueOnlyAStartedReport_whenSlotsAndQueueAreFull() throws Exception {
        var gate = gate(() -> mock(Connection.class));
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            var first = gate.open(end());
            var second = executor.submit(() -> gate.open(end()));
            awaitWaiting(gate, 1);
            assertThatThrownBy(() -> gate.open(end())).isInstanceOf(ReportCapacityException.class);
            assertThat(gate.metrics().rejected()).isOne();

            var started = executor.submit(() -> gate.open(end(), true));
            awaitWaiting(gate, 2);
            first.close();
            second.get(5, TimeUnit.SECONDS).close();
            started.get(5, TimeUnit.SECONDS).close();
        }
        assertThat(gate.metrics().rejected()).isOne();
        assertThat(gate.metrics().waiting()).isZero();
        assertThat(gate.metrics().active()).isZero();
    }

    @Test
    void shouldRefuseOnlyTheReportBeyondBothLimits_whenSlotsAndLineAreFull() throws Exception {
        var gate = gate(2, 3, () -> mock(Connection.class));
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            var finish = new CountDownLatch(1);
            var reports = new ArrayList<Future<Boolean>>();
            for (int report = 0; report < 5; report++) {
                reports.add(executor.submit(() -> {
                    try (var lease = gate.open(end())) {
                        return finish.await(5, TimeUnit.SECONDS) && !lease.isClosed();
                    }
                }));
            }
            awaitWaiting(gate, 3);
            assertThatThrownBy(() -> gate.open(end())).isInstanceOf(ReportCapacityException.class);
            finish.countDown();
            for (var report : reports) assertThat(report.get(5, TimeUnit.SECONDS)).isTrue();
        }
        assertThat(gate.metrics()).isEqualTo(new ReportConnectionGate.Metrics(0, 0, 1, 0, 0, 0));
    }

    @Test
    void shouldServeReportsInOrder_whenSeveralWait() throws Exception {
        var gate = gate(1, 3, () -> mock(Connection.class));
        var served = new ConcurrentLinkedQueue<Integer>();
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            var running = gate.open(end());
            for (int report = 0; report < 3; report++) {
                int place = report;
                executor.submit(() -> {
                    try (var lease = gate.open(end())) {
                        if (!lease.isClosed()) served.add(place);
                    }
                    return null;
                });
                awaitWaiting(gate, place + 1);
            }
            running.close();
        }
        assertThat(served).containsExactly(0, 1, 2);
    }

    @Test
    void shouldLetTheNextReportMoveUp_whenAWaiterIsInterrupted() throws Exception {
        var gate = gate(1, 2, () -> mock(Connection.class));
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            var running = gate.open(end());
            var interrupted = executor.submit(() -> gate.open(end()));
            awaitWaiting(gate, 1);
            var next = executor.submit(() -> gate.open(end()));
            awaitWaiting(gate, 2);
            interrupted.cancel(true);
            awaitWaiting(gate, 1);
            running.close();
            next.get(5, TimeUnit.SECONDS).close();
        }
        assertThat(gate.metrics()).isEqualTo(new ReportConnectionGate.Metrics(0, 0, 0, 0, 0, 0));
    }

    @Test
    void shouldRefuseAtOnce_whenWaitingIsSwitchedOff() throws Exception {
        var gate = gate(1, 0, () -> mock(Connection.class));
        try (var running = gate.open(end())) {
            assertThat(running.isClosed()).isFalse();
            assertThatThrownBy(() -> gate.open(end())).isInstanceOf(ReportCapacityException.class);
        }
        gate.open(end()).close();
    }

    @ParameterizedTest
    @CsvSource({"1,0,1,0,false", "64,100,64,100,false", "' 2 ',' 3 ',2,3,false", "'',' ',4,20,false", ",,4,20,false",
            "0,-1,4,20,true", "65,101,4,20,true", "four,many,4,20,true", "99999999999,1.5,4,20,true"})
    void shouldKeepTheDefaults_forReportLimitsThatAreNotAllowed(String active, String waiting, int usedActive,
            int usedWaiting, boolean warned) throws Exception {
        try (var pool = new CarlosDataSource(); var log = LogCapture.forLogger(CarlosDataSource.logger.getName())) {
            pool.setReportMaxActive(active);
            pool.setReportMaxWaiting(waiting);
            assertThat(pool.reportMaxActive()).isEqualTo(usedActive);
            assertThat(pool.reportMaxWaiting()).isEqualTo(usedWaiting);
            if (warned) {
                assertThat(log.messages()).containsExactly(
                        "Unsupported report limit. Set db_report_max_active to a number from 1 to 64. "
                                + "Using db_report_max_active=4.",
                        "Unsupported report limit. Set db_report_max_waiting to a number from 0 to 100. "
                                + "Using db_report_max_waiting=20.");
            } else {
                assertThat(log.messages()).isEmpty();
            }
        }
    }

    @Test
    void shouldGiveALoginAsLongAsTheClinicalPoolDoes_forAReportSession() throws Exception {
        var driver = mock(org.mariadb.jdbc.Driver.class);
        when(driver.connect(any(), any())).thenReturn(mock(org.mariadb.jdbc.Connection.class));
        try (var pool = new CarlosDataSource() {
            @Override protected CarlosConnectionFactory createConnectionFactory() {
                return new CarlosDriverConnectionFactory(driver, "jdbc:mariadb://localhost/fixture", null);
            }
        }) {
            pool.setMaxWaitMillis(12_000);
            pool.openReportConnection(end()).close();
        }
        verify(driver).connect(endsWith("&connectTimeout=12000"), any());
    }

    @Test
    void shouldNameFullCapacityAsTheCause_whenNoSlotFreesBeforeTheDeadline() throws Exception {
        var gate = gate(() -> mock(Connection.class));
        try (var held = gate.open(end())) {
            assertThat(held.isClosed()).isFalse();
            assertThatThrownBy(() -> gate.open(System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(20)))
                    .isInstanceOf(SQLTimeoutException.class).hasCauseInstanceOf(ReportCapacityException.class);
        }
        // An expired deadline with a free slot is not a capacity problem, and neither is a slow login.
        var slow = gate(() -> {
            LockSupport.parkNanos(TimeUnit.MILLISECONDS.toNanos(200));
            return mock(Connection.class);
        });
        assertThatThrownBy(() -> slow.open(System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(100)))
                .isInstanceOf(SQLTimeoutException.class).hasNoCause();
        slow.shutdown().get(5, TimeUnit.SECONDS);
    }

    @Test
    void shouldUseGuardedSessionForAbortAndClose_whenInitializationDecoratesTheConnection() throws Exception {
        Connection raw = mock(Connection.class);
        Connection guarded = mock(Connection.class);
        var gate = new ReportConnectionGate(1, 1, () -> raw, (session, cancelled) -> {
            assertThat(session).isSameAs(raw);
            return guarded;
        });
        try (var lease = gate.open(end())) {
            assertThat(lease.getAutoCommit()).isFalse();
            lease.abort(Runnable::run);
        }
        verify(guarded).getAutoCommit();
        verify(guarded).abort(any());
        verify(guarded).close();
        verifyNoInteractions(raw);
        assertThat(gate.metrics().active()).isZero();
    }

    @Test
    void shouldPropagateDriverErrorsWithoutLosingCapacity_whenLoginOrSetupFails() throws Exception {
        var failure = new LinkageError("driver unavailable");
        var login = gate(() -> { throw failure; });
        assertThatThrownBy(() -> login.open(end())).isSameAs(failure);
        assertThat(login.metrics().active()).isZero();

        Connection raw = mock(Connection.class);
        var setup = new ReportConnectionGate(1, 1, () -> raw, (session, cancelled) -> { throw failure; });
        assertThatThrownBy(() -> setup.open(end())).isSameAs(failure);
        verify(raw).close();
        assertThat(setup.metrics().active()).isZero();
    }

    @Test
    void shouldFreeTheSlot_whenTheDriverClosesWithAnError() throws Exception {
        var failure = new LinkageError("driver unavailable");
        var raw = mock(Connection.class);
        doThrow(failure).when(raw).close();
        var gate = gate(() -> raw);
        var lease = gate.open(end());

        assertThatThrownBy(lease::close).isSameAs(failure);

        verify(raw).abort(any());
        assertThat(gate.metrics().active()).isZero();
        assertThat(gate.metrics().discarded()).isOne();
    }

    @Test
    void shouldFreeTheSlotAndLogTheFailure_whenACancelledSetupAbortsWithAnError() throws Exception {
        var raw = mock(Connection.class);
        doThrow(new LinkageError("driver unavailable")).when(raw).abort(any());
        var refused = new CountDownLatch(1);
        var gate = new ReportConnectionGate(1, 1, () -> raw, (session, cancelled) -> {
            try {
                refused.await(10, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                throw new SQLException(e);
            }
            return session;
        });
        try (var log = LogCapture.forLogger(ReportConnectionGate.Lease.class)) {
            assertThatThrownBy(() -> gate.open(System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(100)))
                    .isInstanceOf(SQLTimeoutException.class);
            refused.countDown();

            gate.shutdown().get(5, TimeUnit.SECONDS);
            verify(raw).close();
            assertThat(gate.metrics().active()).isZero();
            assertLogged(log, "Report setup abort failed (LinkageError)");
        }
    }

    @Test
    void shouldFreeTheSlotAndLogTheFailure_whenShutdownAbortsASessionWithAnError() throws Exception {
        var raw = mock(Connection.class);
        doThrow(new LinkageError("driver unavailable")).when(raw).abort(any());
        var gate = gate(() -> raw);
        gate.open(end());
        try (var log = LogCapture.forLogger(ReportConnectionGate.Lease.class)) {
            gate.shutdown().get(5, TimeUnit.SECONDS);

            verify(raw).close();
            assertThat(gate.metrics().active()).isZero();
            assertLogged(log, "Report cleanup failed (LinkageError)");
        }
    }

    @Test
    void shouldLogAndTryAgain_whenARetriedCloseFailsWithAnError() throws Exception {
        var failure = new LinkageError("driver unavailable");
        var raw = mock(Connection.class);
        var checked = new CountDownLatch(1);
        doThrow(failure).doThrow(failure).doAnswer(_ -> checked.await(10, TimeUnit.SECONDS)).when(raw).close();
        doThrow(failure).when(raw).abort(any());
        var gate = gate(() -> raw);
        var lease = gate.open(end());
        try (var log = LogCapture.forLogger(ReportConnectionGate.Lease.class)) {
            assertThatThrownBy(lease::close).isSameAs(failure);
            assertLogged(log, "Report close retry failed (LinkageError)");
            assertThat(gate.metrics().active()).isOne();
            checked.countDown();

            gate.shutdown().get(10, TimeUnit.SECONDS);
            assertThat(gate.metrics().active()).isZero();
        }
    }

    @Test
    void shouldReleaseOnlyAfterClosing_whenSessionInitializationFails() throws Exception {
        Connection raw = mock(Connection.class);
        var statement = mock(java.sql.Statement.class);
        when(raw.createStatement()).thenReturn(statement);
        SQLException failure = new SQLException("setup failed");
        when(statement.execute("SET @marker = 1")).thenThrow(failure);
        try (var pool = source(raw)) {
            pool.setConnectionInitSqls(java.util.List.of("SET @marker = 1", "SET @marker = 2"));
            assertThatThrownBy(() -> pool.openReportConnection(end())).isSameAs(failure);
            verify(statement, never()).execute("SET @marker = 2");
            verify(statement).close();
            verify(raw).close();
            assertThat(pool.getReportMetrics().active()).isZero();
        }
    }

    @Test
    void shouldAbortAfterCloseFailure_whenSetupFails() throws Exception {
        var raw = mock(Connection.class);
        var setup = new SQLException("setup");
        when(raw.getAutoCommit()).thenThrow(setup);
        doThrow(new SQLException("close")).when(raw).close();
        try (var pool = source(raw)) {
            assertThatThrownBy(() -> pool.openReportConnection(end())).isSameAs(setup);
            assertThat(setup.getSuppressed()).extracting(Throwable::getMessage).containsExactly("close");
            verify(raw).abort(any());
            assertThat(pool.getReportMetrics().active()).isZero();
        }
    }

    @Test
    void shouldAbortBlockedInitialization_whenAcquisitionTimesOut() throws Exception {
        var raw = mock(Connection.class);
        var statement = mock(java.sql.Statement.class);
        var entered = new CountDownLatch(1);
        var aborted = new CountDownLatch(1);
        when(raw.createStatement()).thenReturn(statement);
        when(statement.execute("SET @marker = 1")).thenAnswer(invocation -> {
            entered.countDown();
            if (!aborted.await(10, TimeUnit.SECONDS)) throw new SQLException("Missing abort");
            return false;
        });
        doAnswer(invocation -> { aborted.countDown(); return null; }).when(raw).abort(any());
        try (var pool = source(raw)) {
            pool.setConnectionInitSqls(java.util.List.of("SET @marker = 1", "SET @marker = 2"));
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(1);
            assertThatThrownBy(() -> pool.openReportConnection(deadline)).isInstanceOf(SQLTimeoutException.class);
            assertThat(entered.getCount()).isZero();
            assertThat(aborted.await(3, TimeUnit.SECONDS)).isTrue();
            verify(raw, timeout(3000)).close();
            verify(statement, never()).execute("SET @marker = 2");
        }
        verify(raw).abort(any());
        verify(raw).close();
    }

    @Test
    void shouldKeepSlotThroughRetry_whenPhysicalCloseAndAbortFail() throws Exception {
        var raw = mock(Connection.class);
        doThrow(new SQLException("close")).doNothing().when(raw).close();
        doThrow(new SQLException("abort")).when(raw).abort(any());
        var gate = gate(() -> raw);
        var lease = gate.open(end());
        assertThatThrownBy(lease::close).isInstanceOf(SQLException.class).hasMessage("close");
        assertThat(gate.metrics().active()).isOne();
        long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(50);
        assertThatThrownBy(() -> gate.open(deadline)).isInstanceOf(SQLTimeoutException.class);
        verify(raw, timeout(5000).times(2)).close();
        gate.shutdown().get(5, TimeUnit.SECONDS);
        verify(raw, times(2)).close();
        assertThat(gate.metrics().active()).isZero();
        assertThat(gate.metrics().discarded()).isOne();
    }

    @Test
    void shouldWaitForReportCleanup_whenClosingAnOtherwiseUnusedDataSource() throws Exception {
        var raw = mock(Connection.class);
        var closing = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        doAnswer(invocation -> {
            closing.countDown();
            if (!release.await(10, TimeUnit.SECONDS)) throw new SQLException("Missing release");
            return null;
        }).when(raw).close();
        try (var pool = source(raw); var executor = Executors.newVirtualThreadPerTaskExecutor();
             var lease = pool.openReportConnection(end())) {
            assertThat(lease.isClosed()).isFalse();
            var shutdown = executor.submit(() -> { pool.close(); return null; });
            try {
                assertThat(closing.await(2, TimeUnit.SECONDS)).isTrue();
                assertThat(shutdown.isDone()).isFalse();
                assertThat(pool.getReportMetrics().active()).isOne();
            } finally {
                release.countDown();
            }
            shutdown.get(2, TimeUnit.SECONDS);
            assertThat(pool.getReportMetrics().active()).isZero();
        }
        verify(raw).close();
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
        var gate = gate(() -> {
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
    void shouldWaitForLateLoginCleanup_whenShutdownWinsDuringConnect() throws Exception {
        var raw = mock(Connection.class);
        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var gate = gate(() -> {
            entered.countDown();
            try {
                if (!release.await(10, TimeUnit.SECONDS)) throw new SQLException("Missing release");
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new SQLException(e);
            }
            return raw;
        });
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            var caller = executor.submit(() -> gate.open(end()));
            try {
                assertThat(entered.await(3, TimeUnit.SECONDS)).isTrue();
                var drain = gate.shutdown();
                assertThatThrownBy(() -> caller.get(3, TimeUnit.SECONDS)).hasCauseInstanceOf(SQLException.class);
                assertThat(drain).isNotDone();
                assertThat(gate.metrics().active()).isOne();
            } finally {
                release.countDown();
            }
            gate.shutdown().get(3, TimeUnit.SECONDS);
        }
        verify(raw).close();
        assertThat(gate.metrics().active()).isZero();
    }

    @Test
    void shouldInterruptWaitersAndRetireSessions_whenShuttingDown() throws Exception {
        Connection raw = mock(Connection.class);
        var gate = gate(() -> raw);
        try (var executor = Executors.newVirtualThreadPerTaskExecutor(); var lease = gate.open(end())) {
            assertThat(lease.isClosed()).isFalse();
            var waiter = executor.submit(() -> gate.open(end()));
            long deadline = end();
            while (!waiter.isDone() && gate.metrics().waiting() == 0 && deadline - System.nanoTime() > 0) {
                LockSupport.parkNanos(TimeUnit.MILLISECONDS.toNanos(5));
            }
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
        var gate = gate(factory);
        assertThatThrownBy(() -> gate.open(end())).isInstanceOf(SQLException.class);
        var broken = gate.open(end());
        assertThatThrownBy(broken::close).isInstanceOf(SQLException.class).hasMessage("close");
        verify(failed).abort(any());
        try (var recovered = gate.open(end())) {
            assertThat(recovered.isClosed()).isFalse();
        }
        verify(healthy).close();
        assertThat(gate.metrics().active()).isZero();
    }
}
