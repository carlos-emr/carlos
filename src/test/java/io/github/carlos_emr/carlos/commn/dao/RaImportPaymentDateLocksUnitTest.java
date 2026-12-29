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
package io.github.carlos_emr.carlos.commn.dao;

import io.github.carlos_emr.carlos.billings.ca.on.service.RaImportLockException;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.Set;
import java.util.function.LongSupplier;
import javax.sql.DataSource;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@Tag("unit")
@Tag("billing")
class RaImportPaymentDateLocksUnitTest {
    @Test
    void shouldAcquireAnUncontendedDate_whenAnEarlierAcquisitionUsedTheWaitBudget() throws Exception {
        var connection = mock(Connection.class);
        var statement = mock(PreparedStatement.class);
        var first = mock(ResultSet.class);
        var second = mock(ResultSet.class);
        var clock = mock(LongSupplier.class);
        when(connection.getCatalog()).thenReturn("fake_ra_database");
        when(connection.getTransactionIsolation()).thenReturn(Connection.TRANSACTION_READ_COMMITTED);
        when(connection.prepareStatement("SELECT GET_LOCK(?, ?)")).thenReturn(statement);
        when(statement.executeQuery()).thenReturn(first, second);
        when(first.next()).thenReturn(true);
        when(second.next()).thenReturn(true);
        when(first.getInt(1)).thenReturn(1);
        when(second.getInt(1)).thenReturn(1);
        when(clock.getAsLong()).thenReturn(0L, 1L, 5_000_000_000L);

        new RaImportPaymentDateLocks(connection, mock(DataSource.class), clock)
                .acquire(Set.of("20261115", "20261215"));

        var order = inOrder(statement);
        order.verify(statement).setInt(2, 4);
        order.verify(statement).setInt(2, 0);
    }

    @Test
    void shouldReportBusy_whenTheImmediateRetryIsActuallyContended() throws Exception {
        var connection = mock(Connection.class);
        var statement = mock(PreparedStatement.class);
        var rows = mock(ResultSet.class);
        var clock = mock(LongSupplier.class);
        when(connection.getCatalog()).thenReturn("fake_ra_database");
        when(connection.getTransactionIsolation()).thenReturn(Connection.TRANSACTION_READ_COMMITTED);
        when(connection.prepareStatement("SELECT GET_LOCK(?, ?)")).thenReturn(statement);
        when(statement.executeQuery()).thenReturn(rows);
        when(rows.next()).thenReturn(true);
        when(rows.getInt(1)).thenReturn(0);
        when(clock.getAsLong()).thenReturn(0L, 5_000_000_000L);

        assertThatThrownBy(() -> new RaImportPaymentDateLocks(connection, mock(DataSource.class), clock)
                .acquire(Set.of("20261115"))).isInstanceOfSatisfying(RaImportLockException.class,
                refused -> org.assertj.core.api.Assertions.assertThat(refused.isBusy()).isTrue());

        verify(statement).setInt(2, 0);
    }

    @Test
    void shouldAbortWrappedConnection_whenReleaseFailsOnRawHikariDataSourceWithNonProxy() throws Exception {
        var connection = mock(Connection.class);
        var acquire = mock(PreparedStatement.class);
        var release = mock(PreparedStatement.class);
        var acquiredRow = mock(ResultSet.class);
        var failedReleaseRow = mock(ResultSet.class);
        var rawHikari = mock(com.zaxxer.hikari.HikariDataSource.class);
        when(rawHikari.isClosed()).thenReturn(false);
        when(connection.getCatalog()).thenReturn("fake_ra_database");
        when(connection.getTransactionIsolation()).thenReturn(Connection.TRANSACTION_READ_COMMITTED);
        when(connection.prepareStatement("SELECT GET_LOCK(?, ?)")).thenReturn(acquire);
        when(connection.prepareStatement("SELECT RELEASE_LOCK(?)")).thenReturn(release);
        when(acquire.executeQuery()).thenReturn(acquiredRow);
        when(acquiredRow.next()).thenReturn(true);
        when(acquiredRow.getInt(1)).thenReturn(1);
        when(release.executeQuery()).thenReturn(failedReleaseRow);
        when(failedReleaseRow.next()).thenReturn(true);
        when(failedReleaseRow.getInt(1)).thenReturn(0);

        var locks = new RaImportPaymentDateLocks(connection, rawHikari, () -> 0L);
        locks.acquire(Set.of("20261115"));
        locks.afterCompletion(org.springframework.transaction.support.TransactionSynchronization.STATUS_COMMITTED);

        verify(rawHikari, never()).evictConnection(any());
        verify(connection).abort(any());
    }

    @Test
    void shouldEvictTheSession_whenTheDriverFailsDuringLockOperations() throws Exception {
        for (String operation : new String[]{"acquire", "verify", "release"}) {
            var connection = mock(Connection.class);
            var pool = mock(io.github.carlos_emr.carlos.utility.CarlosDataSource.class);
            var statement = mock(PreparedStatement.class);
            var row = mock(ResultSet.class);
            when(connection.getCatalog()).thenReturn("fake_ra_database");
            when(connection.getTransactionIsolation()).thenReturn(Connection.TRANSACTION_READ_COMMITTED);
            when(connection.prepareStatement(any(String.class))).thenReturn(statement);
            when(row.next()).thenReturn(true);
            when(row.getInt(1)).thenReturn(1);
            var failure = new IllegalStateException("lost reply");
            var locks = new RaImportPaymentDateLocks(connection, pool, () -> 0L);
            if (operation.equals("acquire")) {
                when(statement.executeQuery()).thenThrow(failure);
                assertThatThrownBy(() -> locks.acquire(Set.of("20261115"))).isSameAs(failure);
            } else {
                when(statement.executeQuery()).thenReturn(row).thenThrow(failure);
                locks.acquire(Set.of("20261115"));
                if (operation.equals("verify")) assertThatThrownBy(() -> locks.beforeCommit(false)).isSameAs(failure);
            }
            locks.afterCompletion(org.springframework.transaction.support.TransactionSynchronization.STATUS_ROLLED_BACK);
            verify(pool).invalidateConnection(connection);
        }
    }

    @Test
    void shouldDiscardTheSession_whenMariaDbCannotConfirmOwnership() throws Exception {
        for (boolean acquiring : new boolean[]{true, false}) {
            var connection = mock(Connection.class);
            var pool = mock(io.github.carlos_emr.carlos.utility.CarlosDataSource.class);
            var statement = mock(PreparedStatement.class);
            var rows = mock(ResultSet.class);
            when(connection.getCatalog()).thenReturn("fake_ra_database");
            when(connection.getTransactionIsolation()).thenReturn(Connection.TRANSACTION_READ_COMMITTED);
            when(connection.prepareStatement(any(String.class))).thenReturn(statement);
            when(statement.executeQuery()).thenReturn(rows);
            when(rows.next()).thenReturn(true, false);
            when(rows.getInt(1)).thenReturn(1);
            when(rows.wasNull()).thenReturn(acquiring);
            var locks = new RaImportPaymentDateLocks(connection, pool, () -> 0L);
            assertThatThrownBy(() -> {
                locks.acquire(Set.of("20261115"));
                locks.beforeCommit(false);
            }).isInstanceOf(RaImportLockException.class);
            locks.afterCompletion(org.springframework.transaction.support.TransactionSynchronization.STATUS_ROLLED_BACK);
            verify(pool).invalidateConnection(connection);
        }
    }

    @Test
    void shouldInvalidateCarlosDataSourceConnection_whenTransactionOutcomeIsUnknown() throws Exception {
        var connection = mock(Connection.class);
        var pool = mock(io.github.carlos_emr.carlos.utility.CarlosDataSource.class);
        var locks = new RaImportPaymentDateLocks(connection, pool, () -> 0L);

        locks.afterCompletion(org.springframework.transaction.support.TransactionSynchronization.STATUS_UNKNOWN);

        verify(pool).invalidateConnection(connection);
        verify(connection, never()).abort(any());
    }

    @Test
    void shouldAbortConnection_whenPoolEvictionThrowsRuntimeException() throws Exception {
        var connection = mock(Connection.class);
        var pool = mock(io.github.carlos_emr.carlos.utility.CarlosDataSource.class);
        org.mockito.Mockito.doThrow(new RuntimeException("unexpected pool error"))
                .when(pool).invalidateConnection(connection);
        org.mockito.Mockito.doThrow(new RuntimeException("unexpected abort error"))
                .when(connection).abort(any());
        var locks = new RaImportPaymentDateLocks(connection, pool, () -> 0L);

        locks.afterCompletion(org.springframework.transaction.support.TransactionSynchronization.STATUS_UNKNOWN);

        verify(pool).invalidateConnection(connection);
        verify(connection).abort(any());
    }

    @Test
    void shouldRefuseSecondAcquireAndBeforeCommit_whenFirstAcquireWasUncertain() throws Exception {
        var connection = mock(Connection.class);
        var pool = mock(io.github.carlos_emr.carlos.utility.CarlosDataSource.class);
        var statement = mock(PreparedStatement.class);
        when(connection.getCatalog()).thenReturn("fake_ra_database");
        when(connection.getTransactionIsolation()).thenReturn(Connection.TRANSACTION_READ_COMMITTED);
        when(connection.prepareStatement(any(String.class))).thenReturn(statement);
        when(statement.executeQuery()).thenThrow(new java.sql.SQLException("lost lock reply", "08S01"));

        var locks = new RaImportPaymentDateLocks(connection, pool, () -> 0L);
        var first = Set.of("20261115");
        var second = Set.of("20261116");
        assertThatThrownBy(() -> locks.acquire(first))
                .isInstanceOf(RaImportLockException.class);
        assertThatThrownBy(() -> locks.acquire(second))
                .isInstanceOf(RaImportLockException.class)
                .hasMessageContaining("already uncertain");
        assertThatThrownBy(() -> locks.beforeCommit(false))
                .isInstanceOf(RaImportLockException.class)
                .hasMessageContaining("uncertain");

        locks.afterCompletion(org.springframework.transaction.support.TransactionSynchronization.STATUS_ROLLED_BACK);
        verify(pool).invalidateConnection(connection);
    }

    @Test
    void shouldStayUncertainAndRejectCommit_whenLockReplyIsUnconfirmed() throws Exception {
        var connection = mock(Connection.class);
        var pool = mock(io.github.carlos_emr.carlos.utility.CarlosDataSource.class);
        var statement = mock(PreparedStatement.class);
        var rows = mock(ResultSet.class);
        when(connection.getCatalog()).thenReturn("fake_ra_database");
        when(connection.getTransactionIsolation()).thenReturn(Connection.TRANSACTION_READ_COMMITTED);
        when(connection.prepareStatement(any(String.class))).thenReturn(statement);
        when(statement.executeQuery()).thenReturn(rows);
        when(rows.next()).thenReturn(true);
        when(rows.getInt(1)).thenReturn(2);
        when(rows.wasNull()).thenReturn(false);

        var locks = new RaImportPaymentDateLocks(connection, pool, () -> 0L);
        var first = Set.of("20261115");
        var second = Set.of("20261116");
        assertThatThrownBy(() -> locks.acquire(first))
                .isInstanceOf(RaImportLockException.class)
                .hasMessageContaining("did not confirm");
        assertThatThrownBy(() -> locks.acquire(second))
                .isInstanceOf(RaImportLockException.class)
                .hasMessageContaining("already uncertain");
        assertThatThrownBy(() -> locks.beforeCommit(false))
                .isInstanceOf(RaImportLockException.class)
                .hasMessageContaining("uncertain");

        locks.afterCompletion(org.springframework.transaction.support.TransactionSynchronization.STATUS_ROLLED_BACK);
        verify(connection).prepareStatement("SELECT GET_LOCK(?, ?)");
        verify(pool).invalidateConnection(connection);
    }
}
