/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.phone.conversion;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import db.migration.common.V1_0_59_72__Convert_phone_numbers;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.concurrent.Executor;
import org.flywaydb.core.api.migration.Context;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** The migration may own a transaction or join Flyway's existing transaction. */
@Tag("unit")
class PhoneMigrationUnitTest {
    private final Connection connection = mock(Connection.class);
    private final Context context = mock(Context.class);
    private final V1_0_59_72__Convert_phone_numbers migration = new V1_0_59_72__Convert_phone_numbers();

    @BeforeEach
    void supplyConnection() {
        when(context.getConnection()).thenReturn(connection);
    }

    @Test
    void commitsBeforeRestoringAutocommitWhenItOwnsTheTransaction() throws SQLException {
        when(connection.getAutoCommit()).thenReturn(true);
        try (var conversion = mockStatic(PhoneNumberConversion.class)) {
            migration.migrate(context);
            conversion.verify(() -> PhoneNumberConversion.run(same(connection), argThat(options ->
                    options.mode() == PhoneNumberConversion.Mode.CONVERT && "migration".equals(options.route())
                            && options.schema() == null && options.staleArchiveTables().isEmpty())));
        }
        var order = inOrder(connection);
        order.verify(connection).getAutoCommit();
        order.verify(connection).setAutoCommit(false);
        order.verify(connection).commit();
        order.verify(connection).setAutoCommit(true);
        verifyNoMoreInteractions(connection);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void leavesFlywaysTransactionToFlywayEvenOnFailure(boolean fail) throws SQLException {
        when(connection.getAutoCommit()).thenReturn(false);
        try (var conversion = mockStatic(PhoneNumberConversion.class)) {
            if (fail) {
                var failure = new SQLException("conversion failure");
                conversion.when(() -> PhoneNumberConversion.run(same(connection), any())).thenThrow(failure);
                assertThatThrownBy(() -> migration.migrate(context)).isSameAs(failure);
            } else {
                migration.migrate(context);
            }
            conversion.verify(() -> PhoneNumberConversion.run(same(connection), any()));
        }
        verify(connection).getAutoCommit();
        verifyNoMoreInteractions(connection);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void rollsBackBeforeRestoringAutocommitWhenConversionOrCommitFails(boolean commitFails)
            throws SQLException {
        when(connection.getAutoCommit()).thenReturn(true);
        try (var conversion = mockStatic(PhoneNumberConversion.class)) {
            var failure = new SQLException("write failure");
            if (commitFails) doThrow(failure).when(connection).commit();
            else conversion.when(() -> PhoneNumberConversion.run(same(connection), any())).thenThrow(failure);
            assertThatThrownBy(() -> migration.migrate(context)).isSameAs(failure);
        }
        var order = inOrder(connection);
        order.verify(connection).getAutoCommit();
        order.verify(connection).setAutoCommit(false);
        if (commitFails) order.verify(connection).commit();
        order.verify(connection).rollback();
        order.verify(connection).setAutoCommit(true);
        verifyNoMoreInteractions(connection);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void neverImplicitlyCommitsWhenRollbackFailsEvenIfAbortAlsoFails(boolean abortFails) throws SQLException {
        when(connection.getAutoCommit()).thenReturn(true);
        var original = new IllegalStateException("conversion failure");
        var rollback = new SQLException("rollback failure");
        var abort = new SQLException("abort failure");
        doThrow(rollback).when(connection).rollback();
        if (abortFails) doThrow(abort).when(connection).abort(any(Executor.class));
        try (var conversion = mockStatic(PhoneNumberConversion.class)) {
            conversion.when(() -> PhoneNumberConversion.run(same(connection), any())).thenThrow(original);
            assertThatThrownBy(() -> migration.migrate(context)).isSameAs(original);
        }
        if (abortFails) assertThat(original.getSuppressed()).containsExactly(rollback, abort);
        else assertThat(original.getSuppressed()).containsExactly(rollback);
        var order = inOrder(connection);
        order.verify(connection).getAutoCommit();
        order.verify(connection).setAutoCommit(false);
        order.verify(connection).rollback();
        order.verify(connection).abort(any(Executor.class));
        // setAutoCommit(true) would commit every remaining write on a live MariaDB connection.
        verifyNoMoreInteractions(connection);
    }
}
