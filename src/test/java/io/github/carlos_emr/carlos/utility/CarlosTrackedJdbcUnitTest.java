/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.utility;

import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.sql.CallableStatement;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link CarlosLeaseActivity} and {@link CarlosTrackedJdbc}, verifying lock-free
 * activity tracking, zero-overhead pass-through on hot-path JDBC bindings/getters, exhaustive
 * delegation across {@link Statement}, {@link PreparedStatement}, {@link CallableStatement},
 * {@link ResultSet}, and {@link DatabaseMetaData}, and retirement enforcement.
 *
 * @since 2026-12-25
 */
@Tag("unit")
class CarlosTrackedJdbcUnitTest extends CarlosUnitTestBase {

    @Test
    void shouldTrackInFlightAndIdleRetirement_withoutLocksInLeaseActivity() throws Exception {
        CarlosLeaseActivity activity = new CarlosLeaseActivity();

        assertThat(activity.isRetired()).isFalse();
        assertThat(activity.claimIfIdle(TimeUnit.HOURS.toNanos(1))).isFalse();

        // While an operation is in flight, isIdle and claimIfIdle must both return false.
        assertThat(activity.enter()).isTrue();
        assertThat(activity.isIdle(0L)).isFalse();
        assertThat(activity.claimIfIdle(0L)).isFalse();

        long stateBeforeLeave = readState(activity);
        activity.leave();
        long stateAfterLeave = readState(activity);
        assertThat(stateAfterLeave).isNotEqualTo(stateBeforeLeave);

        // Extra leave() when nothing is in flight is a safe no-op.
        activity.leave();
        assertThat(readState(activity)).isEqualTo(stateAfterLeave);

        assertThat(activity.isIdle(0L)).isTrue();
        assertThat(activity.run(() -> "ok")).isEqualTo("ok");
        activity.runVoid(() -> { });

        // Idle claim retires the lease atomically; subsequent enter/run fail with SQLState 08003.
        assertThat(activity.claimIfIdle(0L)).isTrue();
        assertThat(activity.isRetired()).isTrue();
        assertThat(activity.isIdle(0L)).isFalse();
        assertThat(activity.claimIfIdle(0L)).isFalse();
        assertThat(activity.enter()).isFalse();
        assertThatThrownBy(() -> activity.run(() -> "late"))
                .isInstanceOf(SQLException.class)
                .extracting(e -> ((SQLException) e).getSQLState())
                .isEqualTo("08003");
        assertThatThrownBy(() -> activity.runVoid(() -> { }))
                .isInstanceOf(SQLException.class);

        // enterOrThrow on an already retired activity fails with SQLState 08003.
        assertThatThrownBy(activity::enterOrThrow)
                .isInstanceOf(SQLException.class)
                .extracting(e -> ((SQLException) e).getSQLState())
                .isEqualTo("08003");

        // Explicit retire() is idempotent.
        activity.retire();
        assertThat(activity.isRetired()).isTrue();
    }

    @Test
    void shouldHandleNullAndPolymorphicWrapping_inCarlosTrackedJdbc() {
        Connection owner = mock(Connection.class);
        Statement ownerStmt = mock(Statement.class);
        CarlosLeaseActivity activity = new CarlosLeaseActivity();

        assertThat(CarlosTrackedJdbc.wrapStatement(null, owner, activity)).isNull();
        assertThat(CarlosTrackedJdbc.wrapPreparedStatement(null, owner, activity)).isNull();
        assertThat(CarlosTrackedJdbc.wrapCallableStatement(null, owner, activity)).isNull();
        assertThat(CarlosTrackedJdbc.wrapResultSet(null, ownerStmt, activity)).isNull();
        assertThat(CarlosTrackedJdbc.wrapDatabaseMetaData(null, owner, activity)).isNull();

        assertThat(CarlosTrackedJdbc.wrapStatement(mock(Statement.class), owner, activity))
                .isInstanceOf(CarlosTrackedJdbc.TrackedStatement.class);
        assertThat(CarlosTrackedJdbc.wrapStatement(mock(PreparedStatement.class), owner, activity))
                .isInstanceOf(CarlosTrackedJdbc.TrackedPreparedStatement.class);
        assertThat(CarlosTrackedJdbc.wrapStatement(mock(CallableStatement.class), owner, activity))
                .isInstanceOf(CarlosTrackedJdbc.TrackedCallableStatement.class);
        assertThat(CarlosTrackedJdbc.wrapPreparedStatement(mock(CallableStatement.class), owner, activity))
                .isInstanceOf(CarlosTrackedJdbc.TrackedCallableStatement.class);
    }

    @Test
    void shouldDelegateEveryMethod_acrossTrackedStatementsAndResultSet() throws Exception {
        Connection owner = mock(Connection.class);
        CarlosLeaseActivity activity = new CarlosLeaseActivity();

        Statement rawStmt = mock(Statement.class);
        Statement trackedStmt = CarlosTrackedJdbc.wrapStatement(rawStmt, owner, activity);
        invokeAllInterfaceMethods(Statement.class, trackedStmt);

        PreparedStatement rawPs = mock(PreparedStatement.class);
        PreparedStatement trackedPs = CarlosTrackedJdbc.wrapPreparedStatement(rawPs, owner, activity);
        invokeAllInterfaceMethods(PreparedStatement.class, trackedPs);

        CallableStatement rawCs = mock(CallableStatement.class);
        CallableStatement trackedCs = CarlosTrackedJdbc.wrapCallableStatement(rawCs, owner, activity);
        invokeAllInterfaceMethods(CallableStatement.class, trackedCs);

        ResultSet rawRs = mock(ResultSet.class);
        ResultSet trackedRs = CarlosTrackedJdbc.wrapResultSet(rawRs, trackedStmt, activity);
        invokeAllInterfaceMethods(ResultSet.class, trackedRs);

        // Verify Wrapper and back-reference contracts.
        assertThat(trackedStmt.getConnection()).isSameAs(owner);
        assertThat(trackedStmt.isWrapperFor(Statement.class)).isTrue();
        assertThat(trackedStmt.unwrap(Statement.class)).isSameAs(trackedStmt);
        assertThat(trackedStmt.isWrapperFor(String.class)).isFalse();
        trackedStmt.unwrap(String.class);
        verify(rawStmt).unwrap(String.class);

        assertThat(trackedRs.getStatement()).isSameAs(trackedStmt);
        assertThat(trackedRs.isWrapperFor(ResultSet.class)).isTrue();
        assertThat(trackedRs.unwrap(ResultSet.class)).isSameAs(trackedRs);
        assertThat(trackedRs.isWrapperFor(String.class)).isFalse();
        trackedRs.unwrap(String.class);
        verify(rawRs).unwrap(String.class);
    }

    @Test
    void shouldKeepHotPathBindingsAndGettersLockFree_whileTrackingBoundaryCalls() throws Exception {
        Connection owner = mock(Connection.class);
        CarlosLeaseActivity activity = new CarlosLeaseActivity();

        PreparedStatement rawPs = mock(PreparedStatement.class);
        ResultSet rawRs = mock(ResultSet.class);
        when(rawPs.executeQuery()).thenReturn(rawRs);
        when(rawRs.next()).thenReturn(true);
        when(rawRs.getString(1)).thenReturn("FAKE-val");
        when(rawRs.getInt(2)).thenReturn(7);
        when(rawRs.wasNull()).thenReturn(false);
        when(rawRs.findColumn("col")).thenReturn(1);

        PreparedStatement trackedPs = CarlosTrackedJdbc.wrapPreparedStatement(rawPs, owner, activity);

        long stateBeforeBind = readState(activity);
        trackedPs.setString(1, "FAKE-param");
        trackedPs.setInt(2, 42);
        trackedPs.setLong(3, 99L);
        assertThat(readState(activity))
                .as("PreparedStatement.set* must not touch CarlosLeaseActivity")
                .isEqualTo(stateBeforeBind);

        ResultSet trackedRs = trackedPs.executeQuery();
        long stateAfterExecute = readState(activity);
        assertThat(stateAfterExecute)
                .as("executeQuery must advance CarlosLeaseActivity epoch")
                .isNotEqualTo(stateBeforeBind);

        assertThat(trackedRs.next()).isTrue();
        long stateAfterNext = readState(activity);
        assertThat(stateAfterNext)
                .as("ResultSet.next must advance CarlosLeaseActivity epoch")
                .isNotEqualTo(stateAfterExecute);

        assertThat(trackedRs.getString(1)).isEqualTo("FAKE-val");
        assertThat(trackedRs.getInt(2)).isEqualTo(7);
        assertThat(trackedRs.wasNull()).isFalse();
        assertThat(trackedRs.findColumn("col")).isEqualTo(1);
        assertThat(readState(activity))
                .as("ResultSet.get*/wasNull/findColumn must not touch CarlosLeaseActivity")
                .isEqualTo(stateAfterNext);

        // Once retired, isClosed reports true, boundary methods reject further use, and close() is a no-op.
        activity.retire();
        assertThat(trackedPs.isClosed()).isTrue();
        assertThat(trackedRs.isClosed()).isTrue();
        assertThatThrownBy(trackedPs::executeQuery).isInstanceOf(SQLException.class);
        assertThatThrownBy(trackedRs::next).isInstanceOf(SQLException.class);
        trackedRs.close();
        trackedPs.close();
        verify(rawRs, never()).close();
        verify(rawPs, never()).close();
    }

    @Test
    void shouldPreserveOwnerConnectionAndTrackCalls_forDatabaseMetaDataWrapper() throws Exception {
        Connection owner = mock(Connection.class);
        DatabaseMetaData rawMeta = mock(DatabaseMetaData.class);
        ResultSet rawTables = mock(ResultSet.class);
        Statement rawMetaStmt = mock(Statement.class);
        when(rawMeta.getDatabaseProductName()).thenReturn("MariaDB");
        when(rawMeta.getTables(null, null, "%", null)).thenReturn(rawTables);
        when(rawTables.getStatement()).thenReturn(rawMetaStmt);
        when(rawMeta.getSchemas()).thenThrow(new SQLException("synthetic metadata failure"));
        when(rawMeta.isWrapperFor(String.class)).thenReturn(false);

        CarlosLeaseActivity activity = new CarlosLeaseActivity();
        DatabaseMetaData trackedMeta = CarlosTrackedJdbc.wrapDatabaseMetaData(rawMeta, owner, activity);

        assertThat(trackedMeta.getConnection()).isSameAs(owner);
        assertThat(trackedMeta).isEqualTo(trackedMeta).isNotEqualTo(rawMeta);
        assertThat(trackedMeta.hashCode()).isEqualTo(System.identityHashCode(trackedMeta));
        assertThat(trackedMeta.toString()).startsWith("TrackedDatabaseMetaData[");
        assertThat(trackedMeta.isWrapperFor(DatabaseMetaData.class)).isTrue();
        assertThat(trackedMeta.isWrapperFor(String.class)).isFalse();
        assertThat(trackedMeta.unwrap(DatabaseMetaData.class)).isSameAs(trackedMeta);

        long stateBefore = readState(activity);
        assertThat(trackedMeta.getDatabaseProductName()).isEqualTo("MariaDB");
        assertThat(readState(activity)).isNotEqualTo(stateBefore);

        ResultSet tables = trackedMeta.getTables(null, null, "%", null);
        assertThat(tables).isInstanceOf(CarlosTrackedJdbc.TrackedResultSet.class);
        Statement wrappedMetaStmt = tables.getStatement();
        assertThat(wrappedMetaStmt).isInstanceOf(CarlosTrackedJdbc.TrackedStatement.class);
        assertThat(wrappedMetaStmt.getConnection()).isSameAs(owner);

        assertThatThrownBy(trackedMeta::getSchemas)
                .isInstanceOf(SQLException.class)
                .hasMessage("synthetic metadata failure");

        activity.retire();
        assertThatThrownBy(trackedMeta::getDatabaseProductName)
                .isInstanceOf(SQLException.class)
                .extracting(e -> ((SQLException) e).getSQLState())
                .isEqualTo("08003");
    }

    @Test
    void shouldPreventIdleRetirement_whenLeaseActivityIsDetached() throws Exception {
        CarlosLeaseActivity activity = new CarlosLeaseActivity();
        assertThat(activity.isDetached()).isFalse();
        assertThat(activity.isIdle(0L)).isTrue();

        activity.detach();
        assertThat(activity.isDetached()).isTrue();
        assertThat(activity.isIdle(0L)).isFalse();
        assertThat(activity.claimIfIdle(0L)).isFalse();
        assertThat(activity.isRetired()).isFalse();

        // Detached leases stay usable for their asynchronous owner until explicitly retired.
        assertThat(activity.run(() -> "async-ok")).isEqualTo("async-ok");
        assertThat(activity.isDetached()).isTrue();
        assertThat(activity.claimIfIdle(0L)).isFalse();

        activity.retire();
        assertThat(activity.isRetired()).isTrue();

        // Saturating the 14-bit in-flight counter refuses further concurrent operations.
        CarlosLeaseActivity saturated = new CarlosLeaseActivity();
        Field stateField = CarlosLeaseActivity.class.getDeclaredField("state");
        stateField.setAccessible(true);
        ((AtomicLong) stateField.get(saturated)).set(0x3FFF_0000_0000_0000L);
        assertThatThrownBy(saturated::enter)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Too many concurrent JDBC operations");
    }

    private static long readState(CarlosLeaseActivity activity) throws Exception {
        Field field = CarlosLeaseActivity.class.getDeclaredField("state");
        field.setAccessible(true);
        return ((AtomicLong) field.get(activity)).get();
    }

    private static void invokeAllInterfaceMethods(Class<?> iface, Object target) throws Exception {
        for (Method method : iface.getMethods()) {
            if (method.getDeclaringClass() == Object.class) {
                continue;
            }
            Object[] args = new Object[method.getParameterCount()];
            Class<?>[] paramTypes = method.getParameterTypes();
            for (int i = 0; i < paramTypes.length; i++) {
                args[i] = defaultArgument(paramTypes[i]);
            }
            method.invoke(target, args);
        }
    }

    private static Object defaultArgument(Class<?> type) {
        if (!type.isPrimitive()) {
            if (type == Class.class) {
                return Object.class;
            }
            if (type == String.class) {
                return "col";
            }
            return null;
        }
        if (type == boolean.class) {
            return Boolean.FALSE;
        }
        if (type == byte.class) {
            return (byte) 0;
        }
        if (type == short.class) {
            return (short) 0;
        }
        if (type == int.class) {
            return 0;
        }
        if (type == long.class) {
            return 0L;
        }
        if (type == float.class) {
            return 0.0f;
        }
        if (type == double.class) {
            return 0.0d;
        }
        if (type == char.class) {
            return '\0';
        }
        return null;
    }
}
