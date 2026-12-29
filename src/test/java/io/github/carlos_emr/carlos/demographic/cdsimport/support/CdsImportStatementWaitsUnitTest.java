/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.demographic.cdsimport.support;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import jakarta.persistence.EntityManager;
import jakarta.persistence.QueryTimeoutException;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.SQLNonTransientConnectionException;
import java.sql.SQLTimeoutException;
import java.sql.SQLTransactionRollbackException;
import java.sql.SQLTransientConnectionException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.hibernate.Session;
import org.hibernate.jdbc.Work;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.transaction.TransactionTimedOutException;
import org.springframework.transaction.support.ResourceHolderSupport;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionSynchronizationUtils;

/**
 * A statement's deadline is a wait: a read the server ends there is sent again on the same
 * connection with twice the wait, and nothing but the scope's own end stops it.
 */
@Tag("unit")
class CdsImportStatementWaitsUnitTest {
    @AfterEach
    void leaveNoThreadState() {
        Thread.interrupted();
        if (TransactionSynchronizationManager.isSynchronizationActive())
            TransactionSynchronizationManager.clearSynchronization();
        TransactionSynchronizationManager.setActualTransactionActive(false);
        for (Object key : new ArrayList<>(TransactionSynchronizationManager.getResourceMap().keySet()))
            TransactionSynchronizationManager.unbindResource(key);
    }

    @Test
    void shouldExcludeConnectionFailures_evenWhenTheDriverReportsATimeout() {
        var driver = new SQLTimeoutException("driver");
        var checkout = new SQLTransientConnectionException("checkout", null, driver);
        assertThat(CdsImportStatementWaits.expired(new IllegalStateException(checkout))).isFalse();
        assertThat(CdsImportStatementWaits.expired(new SQLTimeoutException("connection", "08006"))).isFalse();
        assertThat(CdsImportStatementWaits.expired(new SQLException("lost", "08S01", driver))).isFalse();
        assertThat(CdsImportStatementWaits.expired(driver)).isTrue();
        assertThat(CdsImportStatementWaits.expired(null)).isFalse();
        for (Throwable lost : new Throwable[] {
                new java.sql.SQLNonTransientConnectionException("closed"),
                new java.sql.SQLRecoverableException("lost"),
                new java.io.IOException("socket closed"),
                new org.springframework.transaction.TransactionTimedOutException("transaction expired"),
                new org.springframework.transaction.CannotCreateTransactionException("checkout", driver),
                new org.springframework.dao.DataAccessResourceFailureException("checkout", driver),
                new org.hibernate.exception.JDBCConnectionException("validation", driver)
        }) {
            assertThat(CdsImportStatementWaits.expired(new SQLTimeoutException("read", "70100", lost))).isFalse();
        }
    }

    @Test
    void shouldCheckTheWholeDriverChain_whenTimeoutAndDisconnectAreChained() {
        var timeout = new SQLException("statement", "70100", 1969);
        var root = new SQLException("outer");
        root.setNextException(timeout);
        timeout.initCause(root);
        assertThat(CdsImportStatementWaits.expired(root)).isTrue();
        timeout.setNextException(new SQLException("dropped", "08000"));
        assertThat(CdsImportStatementWaits.expired(root)).isFalse();
    }

    @Test
    void shouldSendTheReadAgainWithTwiceTheWait_whenTheServerEndsItAtItsDeadline()
            throws Exception {
        List<Integer> waits = new ArrayList<>();
        String answer =
                CdsImportStatementWaits.await(
                        null,
                        mock(Connection.class),
                        seconds -> {
                            waits.add(seconds);
                            if (waits.size() < 4)
                                throw new SQLTimeoutException("synthetic deadline", "70100", 1969);
                            return "answered";
                        });
        assertThat(answer).isEqualTo("answered");
        assertThat(waits).containsExactly(30, 60, 120, 240);
    }

    @Test
    void shouldSendTheReadAgain_whenMariaDbNamesItsStatementTimeoutWithoutTheTimeoutType()
            throws Exception {
        AtomicInteger sent = new AtomicInteger();
        Integer answeredWithin =
                CdsImportStatementWaits.await(
                        null,
                        mock(Connection.class),
                        seconds -> {
                            if (sent.incrementAndGet() == 1)
                                throw new SQLException("max_statement_time", "HY000", 1969);
                            return seconds;
                        });
        assertThat(answeredWithin).isEqualTo(60);
        assertThat(sent).hasValue(2);
    }

    @ParameterizedTest
    @ValueSource(ints = {1205, 1213})
    void shouldPropagateLockFailureOnce_whenTheDriverChainsAStatementTimeout(int code) {
        var failure = new SQLException("lock failure", "HY000", code);
        failure.setNextException(new SQLTimeoutException("statement timeout", "70100", 1969));
        var connection = mock(Connection.class);
        var attempts = new AtomicInteger();
        assertThatThrownBy(() -> CdsImportStatementWaits.await(null, connection, seconds -> {
            if (attempts.incrementAndGet() == 1) throw failure;
            return null;
        })).isSameAs(failure);
        assertThat(attempts).hasValue(1);
    }

    @ParameterizedTest
    @ValueSource(ints = {1205, 1213, 2013})
    void shouldPassTheFailureOnUnsent_whenTheServerEndedTheStatementForAnotherReason(int code) {
        AtomicInteger sent = new AtomicInteger();
        SQLException failure =
                switch (code) {
                    case 1213 -> new SQLTransactionRollbackException("deadlock", "40001", code);
                    case 2013 -> new SQLNonTransientConnectionException("lost", "08S01", code);
                    default -> new SQLException("lock wait timeout", "HY000", code);
                };
        assertThatThrownBy(
                        () ->
                                CdsImportStatementWaits.await(
                                        null,
                                        mock(Connection.class),
                                        seconds -> {
                                            sent.incrementAndGet();
                                            throw failure;
                                        }))
                .isSameAs(failure);
        assertThat(sent).hasValue(1);
    }

    @Test
    void shouldShortenAStatementWaitAndStopRetrying_whenTheTransactionDeadlinePasses() {
        var holder = mock(ResourceHolderSupport.class);
        when(holder.hasTimeout()).thenReturn(true);
        var expired = new TransactionTimedOutException("transaction deadline");
        when(holder.getTimeToLiveInMillis()).thenReturn(1_500L).thenThrow(expired);
        TransactionSynchronizationManager.bindResource("transaction", holder);
        List<Integer> waits = new ArrayList<>();
        assertThatThrownBy(
                        () -> CdsImportStatementWaits.await(null, mock(Connection.class), seconds -> {
                            waits.add(seconds);
                            throw new SQLTimeoutException("statement deadline");
                        }))
                .isSameAs(expired);
        assertThat(waits).containsExactly(2);
    }

    @Test
    void shouldPassTheTransactionsOwnDeadlineOn_withoutSendingAgain() {
        AtomicInteger sent = new AtomicInteger();
        var ended =
                new TransactionTimedOutException(
                        "transaction deadline", new SQLTimeoutException("statement"));
        assertThatThrownBy(
                        () ->
                                CdsImportStatementWaits.query(
                                        null,
                                        seconds -> {
                                            sent.incrementAndGet();
                                            throw ended;
                                        }))
                .isSameAs(ended);
        assertThat(sent).hasValue(1);
    }

    @Test
    void shouldBuildTheQueryAgainForEverySending_whenJpaReportsTheDeadline() {
        var em = mock(EntityManager.class);
        var session = mock(Session.class);
        var transaction = mock(org.hibernate.Transaction.class);
        when(em.unwrap(Session.class)).thenReturn(session);
        when(session.getTransaction()).thenReturn(transaction);
        List<Integer> waits = new ArrayList<>();
        List<String> rows =
                CdsImportStatementWaits.query(
                        em,
                        seconds -> {
                            waits.add(seconds);
                            if (waits.size() == 1)
                                throw new QueryTimeoutException(
                                        "synthetic", new SQLTimeoutException("deadline"), null);
                            return List.of("run");
                        });
        assertThat(rows).containsExactly("run");
        assertThat(waits).containsExactly(30, 60);
        assertThat(CdsImportStatementWaits.hintMillis(60)).isEqualTo(60_000);
    }

    @Test
    void shouldRetryOnlyAStatementDeadline_whenTransactionStatusIsUnavailable() {
        var em = mock(EntityManager.class);
        var session = mock(Session.class);
        when(em.unwrap(Session.class)).thenReturn(null, session).thenThrow(new IllegalStateException("detached"));
        var attempts = new AtomicInteger();
        CdsImportStatementWaits.query(em, seconds -> {
            if (attempts.incrementAndGet() <= 3)
                throw new QueryTimeoutException("synthetic", new SQLTimeoutException(), null);
            return null;
        });
        assertThat(attempts).hasValue(4);
    }

    @Test
    void shouldPassTheDeadlineOn_whenTheTransactionCanNoLongerCommit() {
        var em = mock(EntityManager.class);
        var session = mock(Session.class);
        var transaction = mock(org.hibernate.Transaction.class);
        when(em.unwrap(Session.class)).thenReturn(session);
        when(session.getTransaction()).thenReturn(transaction);
        when(transaction.getRollbackOnly()).thenReturn(true);
        var deadline = new QueryTimeoutException("synthetic", new SQLTimeoutException(), null);
        AtomicInteger sent = new AtomicInteger();
        assertThatThrownBy(
                        () ->
                                CdsImportStatementWaits.query(
                                        em,
                                        seconds -> {
                                            sent.incrementAndGet();
                                            throw deadline;
                                        }))
                .isSameAs(deadline);
        assertThat(sent).hasValue(1);
    }

    @Test
    void shouldNotRetry_whenSuppressedConnectionFailureIsAttachedToTimeout() {
        var timeout = new SQLTimeoutException("statement timeout", "70100", 1969);
        timeout.addSuppressed(new java.sql.SQLNonTransientConnectionException("session aborted", "08003"));
        assertThat(io.github.carlos_emr.carlos.demographic.cds.jdbc.CdsStatementTimeouts.expired(timeout))
                .isFalse();
        assertThat(io.github.carlos_emr.carlos.demographic.cds.jdbc.CdsStatementTimeouts.retryableWrite(timeout, true))
                .isFalse();

        var ioSuppressed = new SQLTimeoutException("statement timeout", "70100", 1969);
        ioSuppressed.addSuppressed(new java.io.IOException("socket reset"));
        assertThat(io.github.carlos_emr.carlos.demographic.cds.jdbc.CdsStatementTimeouts.expired(ioSuppressed))
                .isFalse();

        // A suppressed cleanup timeout must never promote a permanent primary failure to retryable.
        var permanent = new java.sql.SQLException("CDS maintenance active", "45000");
        permanent.addSuppressed(new SQLTimeoutException("cleanup timeout", "70100", 1969));
        assertThat(io.github.carlos_emr.carlos.demographic.cds.jdbc.CdsStatementTimeouts.expired(permanent))
                .isFalse();
        assertThat(io.github.carlos_emr.carlos.demographic.cds.jdbc.CdsStatementTimeouts.retryableWrite(permanent, false))
                .isFalse();
    }

    @Test
    void shouldNotRetryExternalKill_butKeepRetryForBinaryReadTimeout() {
        var interrupted = new SQLTimeoutException("Query execution was interrupted", "70100", 1317);
        assertThat(io.github.carlos_emr.carlos.demographic.cds.jdbc.CdsStatementTimeouts.expired(interrupted))
                .isFalse();
        assertThat(io.github.carlos_emr.carlos.demographic.cds.jdbc.CdsStatementTimeouts.retryableWrite(interrupted, false))
                .isFalse();

        var connectionKilled = new SQLTimeoutException("Connection was killed", "70100", 1927);
        assertThat(io.github.carlos_emr.carlos.demographic.cds.jdbc.CdsStatementTimeouts.expired(connectionKilled))
                .isFalse();
        assertThat(io.github.carlos_emr.carlos.demographic.cds.jdbc.CdsStatementTimeouts.retryableWrite(connectionKilled, false))
                .isFalse();

        // CdsMariaDbBinaryRead cancels via raw.cancel() -> MariaDB 1317 wrapped as CDS_BINARY_READ_TIMEOUT.
        var binaryReadTimeout = new SQLTimeoutException("CDS_BINARY_READ_TIMEOUT", "70100", interrupted);
        assertThat(io.github.carlos_emr.carlos.demographic.cds.jdbc.CdsStatementTimeouts.expired(binaryReadTimeout))
                .isTrue();
        assertThat(io.github.carlos_emr.carlos.demographic.cds.jdbc.CdsStatementTimeouts.retryableWrite(binaryReadTimeout, false))
                .isTrue();

        // If the wrapped cause is a connection kill (1927), CDS_BINARY_READ_TIMEOUT must still stop.
        var binaryReadKilled = new SQLTimeoutException("CDS_BINARY_READ_TIMEOUT", "70100", connectionKilled);
        assertThat(io.github.carlos_emr.carlos.demographic.cds.jdbc.CdsStatementTimeouts.expired(binaryReadKilled))
                .isFalse();
    }

    @Test
    void shouldEndTheWait_whenTheScopesStallWindowHasPassed() {
        List<Long> told = new ArrayList<>();
        AtomicInteger sent = new AtomicInteger();
        try (var bound =
                CdsImportStatementWaits.observe(
                        waited -> {
                            told.add(waited);
                            if (told.size() == 2)
                                throw new CdsImportException("IMPORT_WORKER_STALLED");
                            return 0;
                        })) {
            assertThatThrownBy(
                            () ->
                                    CdsImportStatementWaits.await(
                                            null,
                                            mock(Connection.class),
                                            seconds -> {
                                                sent.incrementAndGet();
                                                throw new SQLTimeoutException("deadline");
                                            }))
                    .isInstanceOfSatisfying(
                            CdsImportException.class,
                            stopped -> assertThat(stopped.getCode()).isEqualTo("IMPORT_WORKER_STALLED"));
            bound.close();
        }
        // A wait is told how long it has waited, never counted as progress.
        assertThat(told).containsExactly(30_000L, 90_000L);
        assertThat(sent).hasValue(2);
    }

    @Test
    void shouldBoundEveryLaterWait_byTheObserversWindow() throws Exception {
        List<Integer> waits = new ArrayList<>();
        try (var bound = CdsImportStatementWaits.observe(waited -> 45_000)) {
            CdsImportStatementWaits.await(
                    null,
                    mock(Connection.class),
                    seconds -> {
                        waits.add(seconds);
                        if (waits.size() < 4) throw new SQLTimeoutException("deadline");
                        return null;
                    });
        }
        assertThat(waits).containsExactly(30, 45, 45, 45);
    }

    @Test
    void shouldRestoreTheEnclosingScopesObserver_whenANestedBindingCloses() throws Exception {
        List<String> scopes = new ArrayList<>();
        try (var outer =
                CdsImportStatementWaits.observe(
                        waited -> {
                            scopes.add("attempt");
                            return 0;
                        })) {
            try (var inner =
                    CdsImportStatementWaits.observe(
                            waited -> {
                                scopes.add("report");
                                return 0;
                            })) {
                timesOutOnce();
                inner.close();
            }
            timesOutOnce();
        }
        timesOutOnce();
        assertThat(scopes).containsExactly("report", "attempt");
    }

    @Test
    void shouldStopWaitingAsCancelled_whenTheThreadIsInterrupted() {
        AtomicInteger sent = new AtomicInteger();
        assertThatThrownBy(
                        () ->
                                CdsImportStatementWaits.await(
                                        null,
                                        mock(Connection.class),
                                        seconds -> {
                                            sent.incrementAndGet();
                                            Thread.currentThread().interrupt();
                                            throw new SQLTimeoutException("deadline");
                                        }))
                .isInstanceOfSatisfying(
                        CdsImportException.class,
                        cancelled -> assertThat(cancelled.getCode()).isEqualTo("IMPORT_CANCELLED"));
        assertThat(sent).hasValue(1);
    }

    @Test
    void shouldRaiseADedicatedConnectionsSocketTimeout_onlyWhileItsStatementWaits()
            throws Exception {
        var socket = new AtomicInteger(60_000);
        Connection owner = connection(socket);
        List<Integer> seenBySend = new ArrayList<>();
        CdsImportStatementWaits.awaitOwned(
                owner,
                seconds -> {
                    seenBySend.add(socket.get());
                    if (seenBySend.size() < 3) throw new SQLTimeoutException("deadline");
                    return null;
                });
        // 30 s fits the 60 s socket with its 30 s grace; 60 s and 120 s do not.
        assertThat(seenBySend).containsExactly(60_000, 90_000, 150_000);
        assertThat(socket).hasValue(60_000);
    }

    @Test
    void shouldRaiseATransactionsSocketTimeout_untilTheTransactionCompletes() throws Exception {
        TransactionSynchronizationManager.initSynchronization();
        TransactionSynchronizationManager.setActualTransactionActive(true);
        var socket = new AtomicInteger(60_000);
        Connection lent = connection(socket);
        var em = sessionUsing(lent);
        AtomicInteger sent = new AtomicInteger();
        CdsImportStatementWaits.await(
                em,
                lent,
                seconds -> {
                    if (sent.incrementAndGet() == 1) throw new SQLTimeoutException("deadline");
                    return null;
                });
        // The pooled connection keeps the raised timeout for the rest of its transaction...
        assertThat(socket).hasValue(90_000);
        TransactionSynchronizationUtils.triggerBeforeCompletion();
        // ...and goes back to its pool with the timeout it came with.
        assertThat(socket).hasValue(60_000);
    }

    @Test
    void shouldRestoreOnlyTheResumedTransactionsSocket_whenAnotherTransactionUsesJpa()
            throws Exception {
        TransactionSynchronizationManager.initSynchronization();
        TransactionSynchronizationManager.setActualTransactionActive(true);
        var socket = new AtomicInteger(5_000);
        var outer = sessionUsing(connection(socket));
        CdsImportStatementWaits.query(outer, seconds -> null);
        var suspended = TransactionSynchronizationManager.getSynchronizations().getFirst();
        suspended.suspend();
        TransactionSynchronizationManager.clearSynchronization();

        TransactionSynchronizationManager.initSynchronization();
        var inner = connection(new AtomicInteger(0));
        CdsImportStatementWaits.query(sessionUsing(inner), seconds -> null);
        TransactionSynchronizationUtils.triggerBeforeCompletion();
        TransactionSynchronizationUtils.triggerAfterCompletion(TransactionSynchronization.STATUS_COMMITTED);
        TransactionSynchronizationManager.clearSynchronization();
        verify(inner, never()).setNetworkTimeout(any(), anyInt());
        assertThat(socket).hasValue(60_000);

        TransactionSynchronizationManager.initSynchronization();
        suspended.resume();
        TransactionSynchronizationManager.registerSynchronization(suspended);
        CdsImportStatementWaits.query(outer, seconds -> null);
        TransactionSynchronizationUtils.triggerBeforeCompletion();
        TransactionSynchronizationUtils.triggerAfterCompletion(TransactionSynchronization.STATUS_COMMITTED);
        assertThat(socket).hasValue(5_000);
        assertThat(TransactionSynchronizationManager.getResourceMap()).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldPropagateNestedCheckoutFailureOnce_whenTheJpaSessionIsUnavailable(boolean unwrapThrows) {
        TransactionSynchronizationManager.initSynchronization();
        TransactionSynchronizationManager.setActualTransactionActive(true);
        var em = mock(EntityManager.class);
        if (unwrapThrows) when(em.unwrap(Session.class)).thenThrow(new IllegalStateException("no session"));
        var failure = new IllegalStateException(
                new SQLTransientConnectionException("checkout", "08006", new SQLTimeoutException()));
        var attempts = new AtomicInteger();
        assertThatThrownBy(
                        () -> CdsImportStatementWaits.query(em, seconds -> {
                            if (attempts.incrementAndGet() == 1) throw failure;
                            return null;
                        }))
                .isSameAs(failure);
        assertThat(attempts).hasValue(1);
    }

    @Test
    void shouldPreserveTheConnectionFailure_whenRestoringTheDedicatedSocketAlsoFails()
            throws Exception {
        var owner = mock(Connection.class);
        when(owner.getNetworkTimeout()).thenReturn(5_000, 5_000).thenThrow(new SQLException("closed"));
        var lost = new SQLException("connection lost", "08S01", new SQLTimeoutException());
        var attempts = new AtomicInteger();
        assertThatThrownBy(
                        () -> CdsImportStatementWaits.awaitOwned(owner, seconds -> {
                            if (attempts.incrementAndGet() == 1) throw lost;
                            return null;
                        }))
                .isSameAs(lost);
        assertThat(attempts).hasValue(1);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldRetryStatementDeadlines_whenTheDriverCannotReadTheNetworkTimeout(boolean owned)
            throws Exception {
        var connection = mock(Connection.class);
        when(connection.getNetworkTimeout()).thenThrow(new java.sql.SQLFeatureNotSupportedException());
        List<Integer> waits = new ArrayList<>();
        CdsImportStatementWaits.Statement<Void> read = seconds -> {
            waits.add(seconds);
            if (waits.size() == 1) throw new SQLTimeoutException();
            return null;
        };
        if (owned) {
            CdsImportStatementWaits.OWNED.await(connection, read::send);
        } else {
            TransactionSynchronizationManager.initSynchronization();
            TransactionSynchronizationManager.setActualTransactionActive(true);
            CdsImportStatementWaits.await(sessionUsing(connection), connection, read);
        }
        assertThat(waits).containsExactly(30, 60);
        verify(connection, never()).setNetworkTimeout(any(), anyInt());
    }

    private static EntityManager sessionUsing(Connection lent) {
        var em = mock(EntityManager.class);
        var session = mock(Session.class);
        when(em.unwrap(Session.class)).thenReturn(session);
        doAnswer(
                        call -> {
                            ((Work) call.getArgument(0)).execute(lent);
                            return null;
                        })
                .when(session)
                .doWork(any());
        return em;
    }

    @Test
    void shouldLeaveTheSocketTimeoutAlone_whenNoTransactionCanPutItBack() throws Exception {
        var socket = new AtomicInteger(60_000);
        Connection borrowed = connection(socket);
        AtomicInteger sent = new AtomicInteger();
        CdsImportStatementWaits.await(
                null,
                borrowed,
                seconds -> {
                    if (sent.incrementAndGet() < 3) throw new SQLTimeoutException("deadline");
                    return null;
                });
        verify(borrowed, never()).setNetworkTimeout(any(), anyInt());
        assertThat(sent).hasValue(3);
    }

    private static void timesOutOnce() throws SQLException {
        AtomicInteger sent = new AtomicInteger();
        CdsImportStatementWaits.await(
                null,
                mock(Connection.class),
                seconds -> {
                    if (sent.incrementAndGet() == 1) throw new SQLTimeoutException("deadline");
                    return null;
                });
    }

    /** A connection whose socket timeout is the given counter. */
    private static Connection connection(AtomicInteger socket) throws SQLException {
        Connection connection = mock(Connection.class);
        when(connection.getNetworkTimeout()).thenAnswer(call -> socket.get());
        doAnswer(
                        call -> {
                            socket.set(call.getArgument(1));
                            return null;
                        })
                .when(connection)
                .setNetworkTimeout(any(), anyInt());
        return connection;
    }
}
