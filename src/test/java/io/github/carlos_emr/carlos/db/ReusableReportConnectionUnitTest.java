/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.db;

import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.CarlosConnectionFactory;
import io.github.carlos_emr.carlos.utility.CarlosDataSource;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.locks.LockSupport;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static io.github.carlos_emr.carlos.db.ReusableReportConnection.TURN_NANOS;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@Tag("unit")
@Tag("report")
class ReusableReportConnectionUnitTest extends CarlosUnitTestBase {
    private static final long END = 42;

    // The nanoTime clock can wrap around in the middle of a turn.
    private final AtomicLong clock = new AtomicLong(Long.MAX_VALUE);
    private final ReusableReportConnection.Opener opener = mock(ReusableReportConnection.Opener.class);
    private final ReusableReportConnection report = new ReusableReportConnection(opener, clock::get);
    private final Connection first = mock(Connection.class);
    private final Connection second = mock(Connection.class);

    private void read() throws SQLException {
        report.borrow(END).close();
    }

    @Test
    void shouldKeepOneSession_untilTheTurnEnds() throws Exception {
        when(opener.open(END)).thenReturn(first, second);
        read();
        clock.addAndGet(TURN_NANOS - 1);
        read();
        verify(opener).open(END);
        verify(first, never()).close();

        clock.incrementAndGet();
        read();
        var order = inOrder(opener, first);
        order.verify(opener).open(END);
        order.verify(first).close();
        order.verify(opener).open(END);
        verify(second, never()).close();

        report.close();
        verify(second).close();
    }

    @Test
    void shouldOpenNothing_withoutAnyRead() {
        report.close();
        verifyNoInteractions(opener);
    }

    @Test
    void shouldOpenAnotherSession_afterAnAbortedRead() throws Exception {
        when(opener.open(END)).thenReturn(first, second);
        var loan = report.borrow(END);
        loan.abort(Runnable::run);
        loan.close();
        verify(first).abort(any());
        verify(first).close();

        read();
        verify(second, never()).close();
        report.close();
        verify(second).close();
        verify(first).close();
    }

    @Test
    void shouldOpenAgain_afterAFailedLogin() throws Exception {
        var refused = new SQLException("login");
        when(opener.open(END)).thenThrow(refused).thenReturn(first);
        assertThatThrownBy(this::read).isSameAs(refused);
        read();
        verify(first, never()).close();
    }

    @Test
    void shouldKeepTheReport_whenAnIdleSessionCannotClose() throws Exception {
        when(opener.open(END)).thenReturn(first, second);
        doThrow(new SQLException("FAKE detail")).when(first).close();
        doThrow(new IllegalStateException("FAKE detail")).when(second).close();
        try (var logs = LogCapture.forLogger(ReusableReportConnection.class)) {
            read();
            clock.addAndGet(TURN_NANOS);
            read();
            report.close();
            assertThat(logs.messages()).containsExactly("Could not close reused report session (SQLException)",
                    "Could not close reused report session (IllegalStateException)");
        }
    }

    @Test
    void shouldCloseTheSessionOnce_whenALoanOutlivesTheReport() throws Exception {
        when(opener.open(END)).thenReturn(first);
        var loan = report.borrow(END);
        report.close();
        verify(first, never()).close();
        loan.close();
        loan.close();
        verify(first).close();
    }

    @Test
    void shouldKeepOnlyOneSession_whenReadsOverlap() throws Exception {
        when(opener.open(END)).thenReturn(first, second);
        var outer = report.borrow(END);
        read();
        verify(second, never()).close();
        outer.close();
        verify(first).close();

        report.close();
        verify(first).close();
        verify(second).close();
    }

    @Test
    void shouldThrowTheDriversOwnFailure_fromALoan() throws Exception {
        var failure = new SQLException("driver");
        when(opener.open(END)).thenReturn(first);
        when(first.getMetaData()).thenThrow(failure);
        try (var loan = report.borrow(END)) {
            assertThatThrownBy(loan::getMetaData).isSameAs(failure);
        }
    }

    @Test
    void shouldLetAWaitingReportIn_whenTheTurnEnds() throws Exception {
        long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        var otherRan = new AtomicBoolean();
        try (var pool = new CarlosDataSource() {
                 @Override protected CarlosConnectionFactory createConnectionFactory() {
                     return () -> first;
                 }
             };
             var others = Executors.newVirtualThreadPerTaskExecutor();
             var running = new ReusableReportConnection(pool::openReportConnection, clock::get)) {
            pool.setReportMaxActive(1);
            running.borrow(end).close();
            var other = others.submit(() -> {
                try (var session = pool.openReportConnection(end)) {
                    otherRan.set(!session.isClosed());
                }
                return null;
            });
            while (!other.isDone() && pool.getReportMetrics().waiting() == 0 && end - System.nanoTime() > 0) {
                LockSupport.parkNanos(TimeUnit.MILLISECONDS.toNanos(5));
            }
            assertThat(pool.getReportMetrics().waiting()).isOne();
            running.borrow(end).close();
            assertThat(otherRan).isFalse();

            clock.addAndGet(TURN_NANOS);
            running.borrow(end).close();
            assertThat(otherRan).isTrue();
            assertThat(pool.getReportMetrics().rejected()).isZero();
        }
    }
}
