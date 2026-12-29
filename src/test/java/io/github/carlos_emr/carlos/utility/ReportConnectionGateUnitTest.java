/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.utility;

import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.SQLTimeoutException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.LockSupport;
import java.util.function.UnaryOperator;
import org.apache.logging.log4j.Level;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

@Tag("unit")
class ReportConnectionGateUnitTest extends CarlosUnitTestBase {
    private static ReportConnectionGate gate(CarlosConnectionFactory factory) {
        return gate(1, 1, factory);
    }

    private static ReportConnectionGate gate(int limit, int waitLimit, CarlosConnectionFactory factory) {
        return gate(limit, waitLimit, Duration.ofMinutes(1), factory, UnaryOperator.identity());
    }

    private static ReportConnectionGate gate(int limit, int waitLimit, Duration keep,
            CarlosConnectionFactory factory, UnaryOperator<Connection> guard) {
        return new ReportConnectionGate(limit, waitLimit, keep, factory, (raw, cancelled) -> { }, guard);
    }

    private static CarlosDataSource source(Connection raw) {
        var source = new CarlosDataSource() {
            @Override protected CarlosConnectionFactory createConnectionFactory() {
                return () -> raw;
            }
        };
        source.setReportMaxActive(1);
        return source;
    }

    private static long end() {
        return System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
    }

    @Test
    void shouldUseGuardedSessionForAbortAndClose_whenTheGuardDecoratesTheConnection() throws Exception {
        Connection raw = mock(Connection.class);
        Connection guarded = mock(Connection.class);
        var gate = gate(1, 1, Duration.ofMinutes(1), () -> raw, session -> {
            assertThat(session).isSameAs(raw);
            return guarded;
        });
        try (var lease = gate.open(end(), false)) {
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
        assertThatThrownBy(() -> login.open(end(), false)).isSameAs(failure);
        assertThat(login.metrics().active()).isZero();

        Connection raw = mock(Connection.class);
        var setup = new ReportConnectionGate(1, 1, Duration.ofMinutes(1), () -> raw,
                (session, cancelled) -> { throw failure; }, UnaryOperator.identity());
        assertThatThrownBy(() -> setup.open(end(), false)).isSameAs(failure);
        verify(raw).close();
        assertThat(setup.metrics().active()).isZero();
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
        var lease = gate.open(end(), false);
        assertThatThrownBy(lease::close).isInstanceOf(SQLException.class).hasMessage("close");
        assertThat(gate.metrics().active()).isOne();
        long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(50);
        assertThatThrownBy(() -> gate.open(deadline, false)).isInstanceOf(SQLTimeoutException.class);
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
            assertThatThrownBy(() -> gate.open(System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(500), false))
                    .isInstanceOf(SQLTimeoutException.class);
            assertThat(entered.getCount()).isZero();
            assertThat(gate.metrics().active()).isOne();
            assertThatThrownBy(() -> gate.open(System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(50), false))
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
            var caller = executor.submit(() -> gate.open(end(), false));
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
        try (var executor = Executors.newVirtualThreadPerTaskExecutor(); var lease = gate.open(end(), false)) {
            assertThat(lease.isClosed()).isFalse();
            var waiter = executor.submit(() -> gate.open(end(), false));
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
            assertThatThrownBy(() -> gate.open(end(), false)).isInstanceOf(SQLException.class);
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
        assertThatThrownBy(() -> gate.open(end(), false)).isInstanceOf(SQLException.class);
        var broken = gate.open(end(), false);
        assertThatThrownBy(broken::close).isInstanceOf(SQLException.class).hasMessage("close");
        verify(failed).abort(any());
        try (var recovered = gate.open(end(), false)) {
            assertThat(recovered.isClosed()).isFalse();
        }
        verify(healthy).close();
        assertThat(gate.metrics().active()).isZero();
    }

    private static Connection await(java.util.concurrent.Future<Connection> opening) throws Exception {
        return opening.get(5, TimeUnit.SECONDS);
    }

    private static void awaitWaiting(ReportConnectionGate gate, int reports) {
        long deadline = end();
        while (gate.metrics().waiting() != reports && deadline - System.nanoTime() > 0) {
            LockSupport.parkNanos(TimeUnit.MILLISECONDS.toNanos(1));
        }
        assertThat(gate.metrics().waiting()).isEqualTo(reports);
    }

    @Test
    void shouldAdmitTheNextReport_whenAWaiterHasNotWokenYet() throws Exception {
        var gate = gate(() -> mock(Connection.class));
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            var running = gate.open(end(), false);
            var waiter = executor.submit(() -> gate.open(end(), false));
            awaitWaiting(gate, 1);
            // Holding the monitor keeps the waiter asleep after its slot is free, as a busy server can.
            synchronized (gate) {
                running.close();
                long soon = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(50);
                assertThatThrownBy(() -> gate.open(soon, false)).isInstanceOf(SQLTimeoutException.class);
            }
            await(waiter).close();
        }
        assertThat(gate.metrics().rejected()).isZero();
        assertThat(gate.metrics().active()).isZero();
    }

    /** Hand-written, because Mockito would record every call of the busy test below. */
    private static final class BusySession extends ForwardingConnection {
        private final AtomicInteger open;
        private final AtomicInteger users = new AtomicInteger();

        BusySession(AtomicInteger open) {
            this.open = open;
        }

        @Override Connection connection() {
            throw new AssertionError("Unexpected call");
        }

        @Override public PreparedStatement prepareStatement(String sql, int type, int concurrency) throws SQLException {
            if (users.incrementAndGet() != 1) throw new SQLException("Two reports share a session");
            Thread.yield();
            users.decrementAndGet();
            return null;
        }

        @Override public boolean isClosed() {
            return false;
        }

        @Override public boolean getAutoCommit() {
            return true;
        }

        @Override public void abort(java.util.concurrent.Executor executor) {
            // The close that follows ends the session.
        }

        @Override public void close() {
            open.decrementAndGet();
        }
    }

    @Test
    void shouldNeverRefuseOrShareSessions_whileReportsFitIntoBothLimits() throws Exception {
        var open = new AtomicInteger();
        var most = new AtomicInteger();
        var gate = gate(4, 4, () -> {
            most.accumulateAndGet(open.incrementAndGet(), Math::max);
            return new BusySession(open);
        });
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            var reports = new ArrayList<Future<?>>();
            for (int report = 0; report < 8; report++) {
                reports.add(executor.submit(() -> {
                    for (int query = 0; query < 2_000; query++) {
                        // Mostly configured queries, some jobs that need a new session, some failures.
                        try (var lease = gate.open(end(), query % 5 != 0)) {
                            lease.prepareStatement("select 1", ResultSet.TYPE_FORWARD_ONLY, ResultSet.CONCUR_READ_ONLY);
                            if (query % 7 == 0) lease.abort(Runnable::run);
                        }
                    }
                    return null;
                }));
            }
            for (var report : reports) report.get(30, TimeUnit.SECONDS);
        }
        gate.shutdown().get(5, TimeUnit.SECONDS);
        assertThat(most.get()).isBetween(1, 4);
        assertThat(open.get()).isZero();
        var metrics = gate.metrics();
        assertThat(metrics.rejected()).isZero();
        assertThat(metrics.timedOut()).isZero();
        assertThat(metrics.active() + metrics.idle() + metrics.waiting()).isZero();
        assertThat(metrics.aborted()).isEqualTo(8 * 286L);
        assertThat(metrics.logins()).isBetween(8 * 400L, 8 * 1_000L);
    }

    @Test
    void shouldRefuseOnlyTheReportBeyondBothLimits_withOneWarning() throws Exception {
        var gate = gate(2, 3, () -> mock(Connection.class));
        try (var executor = Executors.newVirtualThreadPerTaskExecutor();
             var log = LogCapture.forLogger(ReportConnectionGate.class)) {
            var finish = new CountDownLatch(1);
            var reports = new ArrayList<Future<Boolean>>();
            for (int report = 0; report < 5; report++) {
                reports.add(executor.submit(() -> {
                    try (var lease = gate.open(end(), false)) {
                        return finish.await(5, TimeUnit.SECONDS) && !lease.isClosed();
                    }
                }));
            }
            awaitWaiting(gate, 3);
            assertThatThrownBy(() -> gate.open(end(), false)).isInstanceOf(ReportCapacityException.class)
                    .hasMessage("Report capacity exhausted (2 running, 3 waiting)");
            assertThat(log.messages()).containsExactly("Report refused: Report capacity exhausted "
                    + "(2 running, 3 waiting). Limits: db_report_max_active=2, db_report_max_waiting=3");
            assertThat(log.events()).allMatch(event -> event.getLevel() == Level.WARN && event.getThrown() == null);
            assertThat(gate.metrics().rejected()).isOne();
            finish.countDown();
            for (var report : reports) assertThat(report.get(5, TimeUnit.SECONDS)).isTrue();
            gate.open(end(), false).close();
        }
        assertThat(gate.metrics().rejected()).isOne();
        assertThat(gate.metrics().logins()).isEqualTo(6);
    }

    @Test
    void shouldServeReportsInOrder_whenSeveralWait() throws Exception {
        var gate = gate(1, 3, () -> mock(Connection.class));
        var served = new ConcurrentLinkedQueue<Integer>();
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            var running = gate.open(end(), false);
            for (int report = 0; report < 3; report++) {
                int place = report;
                executor.submit(() -> {
                    try (var lease = gate.open(end(), false)) {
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
    void shouldNameTheFullQueue_whenAReportTimesOutInLine() throws Exception {
        var gate = gate(() -> mock(Connection.class));
        try (var running = gate.open(end(), false); var log = LogCapture.forLogger(ReportConnectionGate.class)) {
            assertThat(running.isClosed()).isFalse();
            long soon = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(50);
            assertThatThrownBy(() -> gate.open(soon, false)).isInstanceOf(SQLTimeoutException.class)
                    .hasCauseInstanceOf(ReportCapacityException.class);
            assertThat(log.messages()).containsExactly("Report timed out in line: Report capacity exhausted "
                    + "(1 running, 0 waiting). Limits: db_report_max_active=1, db_report_max_waiting=1");
        }
        assertThat(gate.metrics()).isEqualTo(new ReportConnectionGate.Metrics(0, 0, 0, 1, 0, 1, 0, 0));
    }

    @Test
    void shouldNotBlameTheQueue_whenTheDeadlineHasAlreadyPassed() throws Exception {
        var gate = gate(() -> mock(Connection.class));
        // The report used up its own time before it asked for a session. The server was not busy.
        assertThatThrownBy(() -> gate.open(System.nanoTime() - 1, false))
                .isInstanceOf(SQLTimeoutException.class).hasNoCause();
        assertThat(gate.metrics()).isEqualTo(new ReportConnectionGate.Metrics(0, 0, 0, 0, 0, 1, 0, 0));
    }

    @Test
    void shouldLetTheNextReportMoveUp_whenAWaiterIsInterrupted() throws Exception {
        var gate = gate(1, 2, () -> mock(Connection.class));
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            var running = gate.open(end(), false);
            var interrupted = executor.submit(() -> gate.open(end(), false));
            awaitWaiting(gate, 1);
            var next = executor.submit(() -> gate.open(end(), false));
            awaitWaiting(gate, 2);
            interrupted.cancel(true);
            awaitWaiting(gate, 1);
            running.close();
            await(next).close();
        }
        assertThat(gate.metrics()).isEqualTo(new ReportConnectionGate.Metrics(0, 0, 0, 2, 0, 0, 0, 0));
    }

    @Test
    void shouldRefuseAtOnce_whenWaitingIsSwitchedOff() throws Exception {
        var gate = gate(1, 0, () -> mock(Connection.class));
        try (var running = gate.open(end(), false)) {
            assertThat(running.isClosed()).isFalse();
            assertThatThrownBy(() -> gate.open(end(), false)).isInstanceOf(ReportCapacityException.class);
        }
        gate.open(end(), false).close();
    }

    @ParameterizedTest
    @CsvSource({"1,0,1,0", "64,100,64,100", "0,-1,4,20", "65,101,4,20"})
    void shouldKeepTheDefaults_forReportLimitsOutOfRange(int active, int waiting, int usedActive, int usedWaiting)
            throws Exception {
        try (var pool = new CarlosDataSource(); var log = LogCapture.forLogger(CarlosDataSource.logger.getName())) {
            pool.setReportMaxActive(active);
            pool.setReportMaxWaiting(waiting);
            assertThat(pool.getReportMaxActive()).isEqualTo(usedActive);
            assertThat(pool.getReportMaxWaiting()).isEqualTo(usedWaiting);
            if (active == usedActive) {
                assertThat(log.messages()).isEmpty();
            } else {
                assertThat(log.messages()).containsExactly(
                        "Unsupported report limit. Set db_report_max_active to a number from 1 to 64. "
                                + "Using db_report_max_active=4.",
                        "Unsupported report limit. Set db_report_max_waiting to a number from 0 to 100. "
                                + "Using db_report_max_waiting=20.");
            }
        }
    }

    private static Connection healthy() throws SQLException {
        var raw = mock(Connection.class);
        when(raw.getAutoCommit()).thenReturn(true);
        return raw;
    }

    @Test
    void shouldLogInOnce_forConsecutiveConfiguredQueries() throws Exception {
        var raw = healthy();
        var gate = gate(() -> raw);
        for (int query = 0; query < 50; query++) {
            try (var lease = gate.open(end(), true)) {
                lease.getMetaData();
                lease.prepareStatement("select 1", ResultSet.TYPE_FORWARD_ONLY, ResultSet.CONCUR_READ_ONLY);
            }
        }
        assertThat(gate.metrics()).isEqualTo(new ReportConnectionGate.Metrics(0, 0, 1, 1, 0, 0, 0, 0));
        verify(raw, never()).close();
        gate.shutdown().get(5, TimeUnit.SECONDS);
        verify(raw).close();
        assertThat(gate.metrics().idle()).isZero();
    }

    @ParameterizedTest
    @ValueSource(strings = {"new session requested", "aborted", "other method used", "transaction open",
            "closed by the server", "state unknown"})
    void shouldNotLendASessionAgain_afterAnyDoubt(String doubt) throws Exception {
        var first = healthy();
        var second = healthy();
        var sessions = new ConcurrentLinkedQueue<>(java.util.List.of(first, second));
        var gate = gate(sessions::remove);
        var lease = gate.open(end(), !doubt.equals("new session requested"));
        var broken = new SQLException("state");
        switch (doubt) {
            case "aborted" -> lease.abort(Runnable::run);
            case "other method used" -> lease.createStatement();
            case "transaction open" -> when(first.getAutoCommit()).thenReturn(false);
            case "closed by the server" -> when(first.isClosed()).thenReturn(true);
            case "state unknown" -> when(first.getAutoCommit()).thenThrow(broken);
            default -> { }
        }
        if (doubt.equals("state unknown")) assertThatThrownBy(lease::close).isSameAs(broken);
        else lease.close();

        // A session of unknown state is aborted, which also ends it. Any other one is closed.
        if (doubt.equals("state unknown")) verify(first).abort(any());
        else verify(first).close();
        gate.open(end(), true).close();
        verify(second, never()).close();
        assertThat(gate.metrics().logins()).isEqualTo(2);
        assertThat(gate.metrics().idle()).isOne();
        assertThat(gate.metrics().active()).isZero();
    }

    @Test
    void shouldLeaveTheNextQueryAlone_whenTheLastOneActsLate() throws Exception {
        var raw = healthy();
        var gate = gate(() -> raw);
        var first = gate.open(end(), true);
        first.close();
        var second = gate.open(end(), true);
        assertThat(gate.metrics().logins()).isOne();

        first.abort(Runnable::run);
        first.close();
        assertThat(first.isClosed()).isTrue();
        assertThatThrownBy(() -> first.prepareStatement("select 1", ResultSet.TYPE_FORWARD_ONLY,
                ResultSet.CONCUR_READ_ONLY)).isInstanceOf(SQLException.class)
                .extracting(failure -> ((SQLException) failure).getSQLState()).isEqualTo("08003");
        assertThatThrownBy(first::getMetaData).isInstanceOf(SQLException.class);
        assertThatThrownBy(first::createStatement).isInstanceOf(SQLException.class);
        verify(raw, never()).abort(any());
        verify(raw, never()).close();
        verify(raw, never()).prepareStatement(anyString(), anyInt(), anyInt());
        assertThat(second.isClosed()).isFalse();
        second.close();
        assertThat(gate.metrics()).isEqualTo(new ReportConnectionGate.Metrics(0, 0, 1, 1, 0, 0, 0, 0));
    }

    @Test
    void shouldCloseAnIdleSession_whenNoQueryFollows() throws Exception {
        var raw = healthy();
        var gate = gate(1, 1, Duration.ofMillis(50), () -> raw, UnaryOperator.identity());
        // Holding the monitor stops the timer, so that the state in between can be seen.
        synchronized (gate) {
            gate.open(end(), true).close();
            assertThat(gate.metrics().idle()).isOne();
            verify(raw, never()).close();
        }
        verify(raw, timeout(5_000)).close();
        assertThat(gate.metrics().idle()).isZero();
    }

    @Test
    void shouldNotLendAnExpiredSession_beforeItsTimerRuns() throws Exception {
        var expired = healthy();
        var next = healthy();
        var sessions = new ConcurrentLinkedQueue<>(java.util.List.of(expired, next));
        var gate = gate(2, 1, Duration.ZERO, sessions::remove, UnaryOperator.identity());
        gate.open(end(), true).close();
        gate.open(end(), true).close();
        assertThat(gate.metrics().logins()).isEqualTo(2);
        verify(expired, timeout(5_000)).close();
        verify(next, timeout(5_000)).close();
    }

    @Test
    void shouldCloseAnIdleSessionFirst_whenAReportNeedsANewOne() throws Exception {
        var idle = healthy();
        var fresh = healthy();
        var sessions = new ConcurrentLinkedQueue<>(java.util.List.of(idle, fresh));
        var gate = gate(() -> {
            // The limit covers idle sessions too, so the old one has to be gone before this login.
            if (sessions.size() == 1) verify(idle).close();
            return sessions.remove();
        });
        gate.open(end(), true).close();
        verify(idle, never()).close();
        gate.open(end(), false).close();
        verify(fresh).close();
        assertThat(gate.metrics()).isEqualTo(new ReportConnectionGate.Metrics(0, 0, 0, 2, 0, 0, 0, 0));
    }

    @Test
    void shouldKeepTheSlot_whenAnIdleSessionWillNotClose() throws Exception {
        var stuck = healthy();
        doThrow(new SQLException("close")).doNothing().when(stuck).close();
        doThrow(new SQLException("abort")).when(stuck).abort(any());
        var sessions = new ConcurrentLinkedQueue<>(java.util.List.of(stuck, healthy()));
        var gate = gate(sessions::remove);
        gate.open(end(), true).close();
        long soon = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(100);
        assertThatThrownBy(() -> gate.open(soon, false)).isInstanceOf(SQLTimeoutException.class);
        assertThat(gate.metrics().logins()).isOne();
        // The retry after one second ends the old session and frees the slot.
        gate.open(end(), false).close();
        verify(stuck, times(2)).close();
        assertThat(gate.metrics().logins()).isEqualTo(2);
    }

    @Test
    void shouldGuardEachLoanAnew_whenGuardsChangeBetweenQueries() throws Exception {
        var raw = healthy();
        var guards = new ArrayList<Connection>();
        var installed = new java.util.concurrent.atomic.AtomicBoolean();
        var gate = gate(1, 1, Duration.ofMinutes(1), () -> raw, session -> {
            if (!installed.get()) return session;
            guards.add(mock(Connection.class));
            return guards.getLast();
        });
        gate.open(end(), true).close();
        installed.set(true);
        for (int query = 0; query < 2; query++) {
            try (var lease = gate.open(end(), true)) {
                lease.prepareStatement("select 1", ResultSet.TYPE_FORWARD_ONLY, ResultSet.CONCUR_READ_ONLY);
            }
        }
        assertThat(guards).hasSize(2);
        for (var guard : guards) {
            verify(guard).prepareStatement(anyString(), anyInt(), anyInt());
            verify(guard, never()).close();
        }
        verify(raw, never()).prepareStatement(anyString(), anyInt(), anyInt());
        assertThat(gate.metrics().logins()).isOne();
    }

    @Test
    void shouldCloseThroughTheGuard_whenASessionIsNotKept() throws Exception {
        var raw = healthy();
        var guard = mock(Connection.class);
        var gate = gate(1, 1, Duration.ofMinutes(1), () -> raw, session -> guard);
        gate.open(end(), false).close();
        verify(guard).close();
        verify(raw, never()).close();
    }

    @Test
    void shouldRefuseEverything_afterShutdown() throws Exception {
        var gate = gate(() -> mock(Connection.class));
        gate.shutdown().get(5, TimeUnit.SECONDS);
        assertThatThrownBy(() -> gate.open(end(), true)).hasMessage("Report admission closed");
        assertThat(gate.metrics()).isEqualTo(new ReportConnectionGate.Metrics(0, 0, 0, 0, 0, 0, 0, 0));
    }
}
