/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.billing.CA.BC.dao;

import jakarta.persistence.EntityManager;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import javax.sql.DataSource;
import io.github.carlos_emr.carlos.utility.CarlosDataSource;
import org.hibernate.engine.spi.SessionImplementor;
import org.hibernate.resource.jdbc.spi.PhysicalConnectionHandlingMode;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@Tag("unit")
@Tag("billing")
class TeleplanRemittanceLocksUnitTest {
    private final EntityManager manager = mock(EntityManager.class);
    private final SessionImplementor session = mock(SessionImplementor.class, RETURNS_DEEP_STUBS);
    private final Connection connection = mock(Connection.class);
    private final CarlosDataSource source = mock(CarlosDataSource.class);
    private final PreparedStatement acquire = mock(PreparedStatement.class);
    private final PreparedStatement release = mock(PreparedStatement.class);
    private final ResultSet result = mock(ResultSet.class);

    @BeforeEach
    void prepare() throws SQLException {
        TransactionSynchronizationManager.initSynchronization();
        when(manager.unwrap(SessionImplementor.class)).thenReturn(session);
        var logical = session.getJdbcCoordinator().getLogicalConnection();
        when(logical.getConnectionHandlingMode()).thenReturn(PhysicalConnectionHandlingMode.DELAYED_ACQUISITION_AND_HOLD);
        when(logical.getPhysicalConnection()).thenReturn(connection);
        when(connection.getCatalog()).thenReturn("clinic");
        when(connection.prepareStatement("SELECT GET_LOCK(?, 0)")).thenReturn(acquire);
        when(connection.prepareStatement("SELECT RELEASE_LOCK(?)")).thenReturn(release);
        when(acquire.executeQuery()).thenReturn(result);
        when(release.executeQuery()).thenReturn(result);
        when(result.next()).thenReturn(true);
        when(result.getInt(1)).thenReturn(1);
    }

    @AfterEach
    void cleanup() {
        TransactionSynchronizationManager.clearSynchronization();
    }

    private void complete(int outcome) {
        var callbacks = TransactionSynchronizationManager.getSynchronizations();
        assertThat(callbacks).hasSize(1);
        callbacks.getFirst().afterCompletion(outcome);
    }

    @Test
    void shouldReleaseEachDistinctFolioOnce_afterRollback() throws Exception {
        TeleplanRemittanceLocks.acquire(manager, source, "0000001");
        TeleplanRemittanceLocks.acquire(manager, source, "0000002");
        TeleplanRemittanceLocks.acquire(manager, source, "0000001");
        var keys = ArgumentCaptor.forClass(String.class);
        verify(acquire, times(2)).setString(eq(1), keys.capture());
        assertThat(keys.getAllValues()).doesNotHaveDuplicates();
        verify(release, never()).executeQuery();
        complete(TransactionSynchronization.STATUS_ROLLED_BACK);
        for (String key : keys.getAllValues()) verify(release).setString(1, key);
        verify(connection).prepareStatement("SELECT RELEASE_LOCK(?)");
        verify(release, times(2)).executeQuery();
        verify(release).close();
        verifyNoInteractions(source);
    }

    @Test
    void shouldReturnBusyAndReleaseEarlierFolios_whenAnotherWriterHoldsTheNextOne() throws Exception {
        when(result.getInt(1)).thenReturn(1, 0, 1);
        TeleplanRemittanceLocks.acquire(manager, source, "0000001");
        assertThatThrownBy(() -> TeleplanRemittanceLocks.acquire(manager, source, "0000002"))
                .isInstanceOf(TeleplanRemittanceLocks.BusyException.class);
        complete(TransactionSynchronization.STATUS_ROLLED_BACK);
        verify(release).executeQuery();
        verifyNoInteractions(source);
    }

    @Test
    void shouldFailBeforeAcquisition_whenConnectionsCanReturnToThePoolAtCommit() {
        when(session.getJdbcCoordinator().getLogicalConnection().getConnectionHandlingMode())
                .thenReturn(PhysicalConnectionHandlingMode.DELAYED_ACQUISITION_AND_RELEASE_AFTER_TRANSACTION);
        assertThatThrownBy(() -> TeleplanRemittanceLocks.acquire(manager, source, "0000001"))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("holds its connection");
        verifyNoInteractions(acquire);
    }

    @ParameterizedTest
    @NullAndEmptySource
    void shouldRejectTheImport_whenTheDatabaseIsUnknown(String catalog) throws Exception {
        when(connection.getCatalog()).thenReturn(catalog);
        assertThatThrownBy(() -> TeleplanRemittanceLocks.acquire(manager, source, "0000001"))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("database");
        complete(TransactionSynchronization.STATUS_ROLLED_BACK);
        verify(connection, never()).prepareStatement(any());
        verifyNoInteractions(acquire, release);
    }

    private void assertUncertainAcquisition() {
        assertThatThrownBy(() -> TeleplanRemittanceLocks.acquire(manager, source, "0000001"))
                .isInstanceOf(IllegalStateException.class).hasCauseInstanceOf(SQLException.class);
        complete(TransactionSynchronization.STATUS_ROLLED_BACK);
        verify(source).invalidateConnection(connection);
    }

    @Test
    void shouldDiscardTheSession_whenNoRowIsReturned() throws Exception {
        when(result.next()).thenReturn(false);
        assertUncertainAcquisition();
    }

    @Test
    void shouldDistinguishDatabaseFailureFromContention_whenTheResultIsNull() throws Exception {
        when(result.getInt(1)).thenReturn(0);
        when(result.wasNull()).thenReturn(true);
        assertUncertainAcquisition();
    }

    @Test
    void shouldDiscardTheSession_whenTheServerReturnsAnUnexpectedValue() throws Exception {
        when(result.getInt(1)).thenReturn(-1);
        assertUncertainAcquisition();
    }

    @Test
    void shouldDiscardTheSession_whenTheDriverFailsDuringAcquisition() throws Exception {
        var failure = new IllegalStateException("lost reply");
        when(acquire.executeQuery()).thenThrow(failure);
        assertThatThrownBy(() -> TeleplanRemittanceLocks.acquire(manager, source, "0000001")).isSameAs(failure);
        complete(TransactionSynchronization.STATUS_ROLLED_BACK);
        verify(source).invalidateConnection(connection);
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 1})
    void shouldDiscardTheSession_whenALaterFolioGetsAConfirmedReplyAfterALostReply(int reply) throws Exception {
        when(acquire.executeQuery()).thenThrow(new SQLException("lost reply")).thenReturn(result);
        when(result.getInt(1)).thenReturn(reply);
        assertThatThrownBy(() -> TeleplanRemittanceLocks.acquire(manager, source, "0000001"))
                .hasRootCauseMessage("lost reply");
        if (reply == 0) {
            assertThatThrownBy(() -> TeleplanRemittanceLocks.acquire(manager, source, "0000002"))
                    .isInstanceOf(TeleplanRemittanceLocks.BusyException.class);
        } else {
            TeleplanRemittanceLocks.acquire(manager, source, "0000002");
        }
        complete(TransactionSynchronization.STATUS_ROLLED_BACK);
        verify(source).invalidateConnection(connection);
        verifyNoInteractions(release);
    }

    @Test
    void shouldDiscardTheSession_whenReleaseThrowsAnUncheckedFailure() throws Exception {
        TeleplanRemittanceLocks.acquire(manager, source, "0000001");
        when(release.executeQuery()).thenThrow(new IllegalStateException("release failed"));
        complete(TransactionSynchronization.STATUS_COMMITTED);
        verify(source).invalidateConnection(connection);
    }

    @Test
    void shouldPropagateDriverErrors_afterDiscardingTheSession() throws Exception {
        TeleplanRemittanceLocks.acquire(manager, source, "0000001");
        var failure = new AssertionError("failed to release");
        when(release.executeQuery()).thenThrow(failure);
        assertThatThrownBy(() -> complete(TransactionSynchronization.STATUS_COMMITTED)).isSameAs(failure);
        verify(source).invalidateConnection(connection);
    }

    @Test
    void shouldDiscardTheSession_whenReleaseIsUnconfirmed() throws Exception {
        TeleplanRemittanceLocks.acquire(manager, source, "0000001");
        when(result.getInt(1)).thenReturn(0);
        complete(TransactionSynchronization.STATUS_COMMITTED);
        verify(source).invalidateConnection(connection);
    }

    @Test
    void shouldAbortTheSession_whenTheTransactionOutcomeIsUncertainAndThePoolCannotInvalidate() throws Exception {
        TeleplanRemittanceLocks.acquire(manager, source, "0000001");
        doThrow(new IllegalStateException("pool failure")).when(source).invalidateConnection(connection);
        complete(TransactionSynchronization.STATUS_UNKNOWN);
        verify(connection).abort(any());
        verify(release, never()).executeQuery();
    }

    @Test
    void shouldPreserveTheOriginalFailure_whenEvenAbortFails() throws Exception {
        doThrow(new SQLException("disconnect")).when(connection).abort(any());
        when(acquire.executeQuery()).thenThrow(new SQLException("lock result lost"));
        var otherSource = mock(DataSource.class);
        assertThatThrownBy(() -> TeleplanRemittanceLocks.acquire(manager, otherSource, "0000001"))
                .hasRootCauseMessage("lock result lost");
        complete(TransactionSynchronization.STATUS_ROLLED_BACK);
        verify(connection).abort(any());
    }

    @Test
    void shouldAbortWrappedConnection_whenRawHikariDataSourceCannotEvictNonProxy() throws Exception {
        var rawHikari = mock(com.zaxxer.hikari.HikariDataSource.class);
        when(rawHikari.isClosed()).thenReturn(false);
        TeleplanRemittanceLocks.acquire(manager, rawHikari, "0000001");
        when(result.getInt(1)).thenReturn(0);

        complete(TransactionSynchronization.STATUS_COMMITTED);

        verify(rawHikari, never()).evictConnection(any());
        verify(connection).abort(any());
    }

    @Test
    void shouldAbortTheSession_whenPoolEvictionThrowsUnexpectedRuntimeException() throws Exception {
        TeleplanRemittanceLocks.acquire(manager, source, "0000001");
        doThrow(new RuntimeException("unexpected pool error")).when(source).invalidateConnection(connection);
        doThrow(new RuntimeException("unexpected abort error")).when(connection).abort(any());

        complete(TransactionSynchronization.STATUS_UNKNOWN);

        verify(source).invalidateConnection(connection);
        verify(connection).abort(any());
    }
}
