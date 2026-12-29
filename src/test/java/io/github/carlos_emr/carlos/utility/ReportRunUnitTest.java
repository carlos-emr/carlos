/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.utility;

import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

/** One report slot throughout, unless a test says otherwise, so that sharing it is always visible. */
@Tag("unit")
class ReportRunUnitTest extends CarlosUnitTestBase {
    private static final long HAND_OVER_AT_ONCE = 0;
    private static final long KEEP = TimeUnit.HOURS.toNanos(1);

    /** Every physical login, in order. */
    private final List<Connection> logins = Collections.synchronizedList(new ArrayList<>());
    private final ExecutorService others = Executors.newVirtualThreadPerTaskExecutor();
    private CarlosDataSource source;

    @BeforeEach
    void openSource() {
        source = source(1);
    }

    @AfterEach
    void closeSource() throws Exception {
        others.close();
        source.close();
    }

    private CarlosDataSource source(int slots) {
        var created = new CarlosDataSource() {
            @Override protected CarlosConnectionFactory createConnectionFactory() {
                return () -> {
                    var raw = mock(Connection.class);
                    logins.add(raw);
                    return raw;
                };
            }
        };
        created.setReportMaxActive(String.valueOf(slots));
        created.setReportMaxWaiting(String.valueOf(slots));
        return created;
    }

    private static long end() {
        return System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
    }

    /** What every report query does: wait for its turn, then open, use and close a connection. */
    private void query() throws SQLException {
        source.awaitReportTurn();
        try (var connection = source.openReportConnection(end())) {
            connection.createStatement();
        }
    }

    private Future<Boolean> anotherReport() throws SQLException {
        var other = others.submit(() -> {
            query();
            return true;
        });
        ReportConnectionGateUnitTest.awaitWaiting(source.reportGate(), 1);
        return other;
    }

    private void assertNothingHeld() {
        assertThat(source.getReportMetrics().active()).isZero();
        assertThat(source.getReportMetrics().waiting()).isZero();
    }

    @Test
    void shouldLogInOnce_forAllQueriesOfAReport() throws Exception {
        int rows = ReportRun.call(() -> {
            for (int patient = 0; patient < 5; patient++) query();
            verify(logins.getFirst(), never()).close();
            return 5;
        });
        assertThat(rows).isEqualTo(5);
        assertThat(logins).singleElement().satisfies(raw -> {
            verify(raw, times(5)).createStatement();
            verify(raw).close();
            verify(raw, never()).abort(any());
        });
        assertNothingHeld();
    }

    @Test
    void shouldLogInForEveryQuery_outsideARun() throws Exception {
        query();
        ReportRun.release();
        query();
        assertThat(logins).hasSize(2).allSatisfy(raw -> verify(raw).close());
        assertNothingHeld();
    }

    @Test
    void shouldKeepTheOuterSession_whenARunIsNested() throws Exception {
        ReportRun.call(() -> {
            query();
            ReportRun.call(() -> {
                query();
                return null;
            });
            verify(logins.getFirst(), never()).close();
            query();
            return null;
        });
        assertThat(logins).singleElement().satisfies(raw -> verify(raw).close());
        assertNothingHeld();
    }

    @Test
    void shouldHandOverItsSession_whenItsTurnIsOverAndAnotherReportWaits() throws Exception {
        ReportRun.call(HAND_OVER_AT_ONCE, () -> {
            query();
            var other = anotherReport();
            query();
            // With one slot, this report could only query again after the other one had finished.
            assertThat(other.get(5, TimeUnit.SECONDS)).isTrue();
            query();
            return null;
        });
        assertThat(logins).hasSize(3).allSatisfy(raw -> verify(raw).close());
        verify(logins.get(2), times(2)).createStatement();
        assertThat(source.getReportMetrics().rejected()).isZero();
        assertNothingHeld();
    }

    @Test
    void shouldKeepItsSession_untilItsTurnIsOver() throws Exception {
        var other = ReportRun.call(KEEP, () -> {
            query();
            var waiting = anotherReport();
            query();
            assertThat(waiting.isDone()).isFalse();
            return waiting;
        });
        assertThat(other.get(5, TimeUnit.SECONDS)).isTrue();
        assertThat(logins).hasSize(2);
        verify(logins.getFirst(), times(2)).createStatement();
        assertNothingHeld();
    }

    @Test
    void shouldKeepItsSession_whenNoReportWaits() throws Exception {
        ReportRun.call(HAND_OVER_AT_ONCE, () -> {
            query();
            query();
            return null;
        });
        assertThat(logins).hasSize(1);
        assertNothingHeld();
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldStillGetItsTurn_whenOthersFilledUpTheQueue(boolean awaitsTurn) throws Exception {
        ReportRun.call(KEEP, () -> {
            query();
            ReportRun.release();
            var gate = source.reportGate();
            var running = gate.open(end());
            var waiting = anotherReport();
            assertThatThrownBy(() -> gate.open(end())).isInstanceOf(ReportCapacityException.class);
            var finished = others.submit(() -> {
                ReportConnectionGateUnitTest.awaitWaiting(gate, 2);
                running.close();
                return null;
            });
            if (awaitsTurn) source.awaitReportTurn();
            source.openReportConnection(end()).close();
            finished.get(5, TimeUnit.SECONDS);
            assertThat(waiting.get(5, TimeUnit.SECONDS)).isTrue();
            return null;
        });
        assertThat(source.getReportMetrics().rejected()).isOne();
        assertNothingHeld();
    }

    @Test
    void shouldFreeItsSlot_whenTheReportReleasesIt() throws Exception {
        ReportRun.call(KEEP, () -> {
            query();
            ReportRun.release();
            verify(logins.getFirst()).close();
            assertNothingHeld();
            ReportRun.release();
            source.reportGate().open(end()).close();
            query();
            return null;
        });
        assertThat(logins).hasSize(3).allSatisfy(raw -> verify(raw).close());
        assertNothingHeld();
    }

    @Test
    void shouldNeverReuseASession_whoseQueryWasAborted() throws Exception {
        ReportRun.call(() -> {
            try (var connection = source.openReportConnection(end())) {
                connection.abort(Runnable::run);
                connection.abort(Runnable::run);
            }
            var aborted = logins.getFirst();
            verify(aborted).abort(any());
            verify(aborted).close();
            query();
            return null;
        });
        assertThat(logins).hasSize(2);
        verify(logins.getLast(), never()).abort(any());
        assertThat(source.getReportMetrics().discarded()).isOne();
        assertNothingHeld();
    }

    @Test
    void shouldRetireTheHandle_onceItsQueryHasClosedIt() throws Exception {
        ReportRun.call(() -> {
            var used = source.openReportConnection(end());
            used.close();
            // A late abort or a second close must not touch the session the next query is using.
            try (var next = source.openReportConnection(end())) {
                used.abort(Runnable::run);
                used.close();
                assertThat(used.isClosed()).isTrue();
                assertThatThrownBy(used::createStatement).isInstanceOf(SQLException.class);
                assertThat(next.isClosed()).isFalse();
                next.createStatement();
            }
            query();
            return null;
        });
        assertThat(logins).singleElement().satisfies(raw -> {
            verify(raw, never()).abort(any());
            verify(raw).close();
        });
        assertNothingHeld();
    }

    @Test
    void shouldGiveAQueryItsOwnSession_insideAnotherQuery() throws Exception {
        source.close();
        source = source(2);
        ReportRun.call(() -> {
            try (var outer = source.openReportConnection(end())) {
                query();
                assertThat(outer.isClosed()).isFalse();
                verify(logins.getFirst(), never()).createStatement();
                verify(logins.getLast()).close();
            }
            query();
            return null;
        });
        assertThat(logins).hasSize(2).allSatisfy(raw -> verify(raw).close());
        verify(logins.getFirst()).createStatement();
        assertNothingHeld();
    }

    @Test
    void shouldGiveAQueryItsOwnSession_onAnotherDatabase() throws Exception {
        try (var another = source(1)) {
            ReportRun.call(() -> {
                query();
                another.openReportConnection(end()).close();
                verify(logins.getLast()).close();
                query();
                return null;
            });
            assertThat(another.getReportMetrics().active()).isZero();
        }
        assertThat(logins).hasSize(2);
        verify(logins.getFirst(), times(2)).createStatement();
        assertNothingHeld();
    }

    @Test
    void shouldCloseTheSession_whenAConnectionIsReturnedAfterTheReport() throws Exception {
        // Cleanup after an expired query runs on another thread, and can finish after the report has failed.
        var late = ReportRun.call(() -> source.openReportConnection(end()));
        verify(logins.getFirst(), never()).close();
        assertThat(source.getReportMetrics().active()).isOne();
        others.submit(() -> {
            late.close();
            return null;
        }).get(5, TimeUnit.SECONDS);
        verify(logins.getFirst()).close();
        assertNothingHeld();
    }

    @Test
    void shouldCloseTheSession_whenTheReportFails() {
        var failure = new IllegalStateException("report failed");
        assertThatThrownBy(() -> ReportRun.call(() -> {
            query();
            doThrow(new SQLException("close failed")).when(logins.getFirst()).close();
            throw failure;
        })).isSameAs(failure);
        assertThat(failure.getSuppressed()).extracting(Throwable::getMessage).containsExactly("close failed");
        assertNothingHeld();
    }

    @Test
    void shouldFailTheReport_whenItsSessionCannotBeClosed() {
        assertThatThrownBy(() -> ReportRun.call(() -> {
            query();
            doThrow(new SQLException("close failed")).when(logins.getFirst()).close();
            return "rows";
        })).isInstanceOf(SQLException.class).hasMessage("close failed");
        assertNothingHeld();
    }

    @Test
    void shouldTryAgain_whenTheFirstQueryNeverGotASession() throws Exception {
        var held = source.openReportConnection(end());
        ReportRun.call(() -> {
            assertThatThrownBy(() -> source.openReportConnection(System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(20)))
                    .hasCauseInstanceOf(ReportCapacityException.class);
            held.close();
            query();
            return null;
        });
        assertThat(logins).hasSize(2).allSatisfy(raw -> verify(raw).close());
        assertNothingHeld();
    }

    @Test
    void shouldHoldItsSessionForTheFirstQuery_onceItsTurnHasCome() throws Exception {
        var held = source.openReportConnection(end());
        var report = others.submit(() -> ReportRun.call(() -> {
            source.awaitReportTurn();
            // The wait is over by now, so the time a query is given is all its own.
            assertThat(source.getReportMetrics()).extracting(ReportConnectionGate.Metrics::waiting,
                    ReportConnectionGate.Metrics::active).containsExactly(0, 1);
            query();
            return logins.size();
        }));
        ReportConnectionGateUnitTest.awaitWaiting(source.reportGate(), 1);
        held.close();
        assertThat(report.get(5, TimeUnit.SECONDS)).isEqualTo(2);
        assertNothingHeld();
    }

    @Test
    void shouldRefuseANewReportThatAsksForItsTurn_whenTheLineIsFull() throws Exception {
        var held = source.openReportConnection(end());
        var waiting = anotherReport();
        ReportRun.call(() -> {
            assertThatThrownBy(source::awaitReportTurn).isInstanceOf(ReportCapacityException.class);
            return null;
        });
        held.close();
        assertThat(waiting.get(5, TimeUnit.SECONDS)).isTrue();
        assertNothingHeld();
    }
}
