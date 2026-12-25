/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.utility;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import java.io.InputStream;
import java.io.Reader;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.math.BigDecimal;
import java.net.URL;
import java.sql.Array;
import java.sql.Blob;
import java.sql.CallableStatement;
import java.sql.Clob;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.Date;
import java.sql.NClob;
import java.sql.ParameterMetaData;
import java.sql.PreparedStatement;
import java.sql.Ref;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.RowId;
import java.sql.SQLException;
import java.sql.SQLType;
import java.sql.SQLWarning;
import java.sql.SQLXML;
import java.sql.Statement;
import java.sql.Time;
import java.sql.Timestamp;
import java.util.Calendar;
import java.util.Map;

/**
 * Concrete, JIT-inlinable JDBC wrappers used when abandoned-connection reclamation is enabled on
 * {@link CarlosDataSource}.
 *
 * <p>Only boundary operations that execute SQL, move streaming cursors, or close JDBC resources
 * touch {@link CarlosLeaseActivity}. High-frequency parameter bindings ({@code PreparedStatement.set*})
 * and column reads ({@code ResultSet.get*}, {@code wasNull}, {@code findColumn}) delegate directly
 * with zero reflection, zero boxing, and zero synchronization.</p>
 *
 * @since 2026-12-25
 */
final class CarlosTrackedJdbc {

    private CarlosTrackedJdbc() {}

    static Statement wrapStatement(Statement delegate, Connection ownerConnection, CarlosLeaseActivity activity) {
        if (delegate == null) {
            return null;
        }
        if (delegate instanceof CallableStatement callable) {
            return new TrackedCallableStatement(callable, ownerConnection, activity);
        }
        if (delegate instanceof PreparedStatement prepared) {
            return new TrackedPreparedStatement(prepared, ownerConnection, activity);
        }
        return new TrackedStatement(delegate, ownerConnection, activity);
    }

    static PreparedStatement wrapPreparedStatement(
            PreparedStatement delegate, Connection ownerConnection, CarlosLeaseActivity activity) {
        if (delegate == null) {
            return null;
        }
        if (delegate instanceof CallableStatement callable) {
            return new TrackedCallableStatement(callable, ownerConnection, activity);
        }
        return new TrackedPreparedStatement(delegate, ownerConnection, activity);
    }

    static CallableStatement wrapCallableStatement(
            CallableStatement delegate, Connection ownerConnection, CarlosLeaseActivity activity) {
        return delegate == null ? null : new TrackedCallableStatement(delegate, ownerConnection, activity);
    }

    static ResultSet wrapResultSet(ResultSet delegate, Statement ownerStatement, CarlosLeaseActivity activity) {
        return wrapResultSet(delegate, ownerStatement, null, activity);
    }

    static ResultSet wrapResultSet(
            ResultSet delegate, Statement ownerStatement, Connection ownerConnection, CarlosLeaseActivity activity) {
        return delegate == null ? null : new TrackedResultSet(delegate, ownerStatement, ownerConnection, activity);
    }

    static DatabaseMetaData wrapDatabaseMetaData(
            DatabaseMetaData delegate, Connection ownerConnection, CarlosLeaseActivity activity) {
        if (delegate == null) {
            return null;
        }
        return (DatabaseMetaData) Proxy.newProxyInstance(
                DatabaseMetaData.class.getClassLoader(),
                new Class<?>[]{DatabaseMetaData.class},
                new TrackedMetaDataHandler(delegate, ownerConnection, activity));
    }

    private record TrackedMetaDataHandler(
            DatabaseMetaData delegate,
            Connection ownerConnection,
            CarlosLeaseActivity activity) implements java.lang.reflect.InvocationHandler {

        @Override
        @SuppressFBWarnings(
                value = "EI_EXPOSE_REP",
                justification = "JDBC DatabaseMetaData.getConnection() must return the owning tracked Connection handle.")
        public Object invoke(Object proxy, Method method, Object[] args) throws Throwable {
            if (method.getDeclaringClass() == Object.class) {
                return switch (method.getName()) {
                    case "hashCode" -> System.identityHashCode(proxy);
                    case "equals" -> proxy == args[0];
                    default -> "TrackedDatabaseMetaData[" + delegate + "]";
                };
            }
            String name = method.getName();
            if ("getConnection".equals(name)) {
                return ownerConnection;
            }
            if ("isWrapperFor".equals(name)) {
                Class<?> requested = (Class<?>) args[0];
                return requested.isInstance(proxy) || activity.run(() -> delegate.isWrapperFor(requested));
            }
            if ("unwrap".equals(name)) {
                Class<?> requested = (Class<?>) args[0];
                return requested.isInstance(proxy) ? proxy : activity.run(() -> delegate.unwrap(requested));
            }
            activity.enterOrThrow();
            try {
                Object result = method.invoke(delegate, args);
                return result instanceof ResultSet rows
                        ? wrapResultSet(rows, null, ownerConnection, activity)
                        : result;
            } catch (InvocationTargetException wrapped) {
                throw wrapped.getCause();
            } finally {
                activity.leave();
            }
        }
    }

    /** Concrete {@link Statement} wrapper tracking SQL execution and cursor handoff. */
    @SuppressFBWarnings(
            value = "SQL_INJECTION_JDBC",
            justification = "JDBC lease activity wrapper delegates caller-supplied SQL verbatim to the underlying Statement.")
    static class TrackedStatement implements Statement {

        final Statement delegate;
        final Connection ownerConnection;
        final CarlosLeaseActivity activity;

        TrackedStatement(Statement delegate, Connection ownerConnection, CarlosLeaseActivity activity) {
            this.delegate = delegate;
            this.ownerConnection = ownerConnection;
            this.activity = activity;
        }

        @Override
        public ResultSet executeQuery(String sql) throws SQLException {
            activity.enterOrThrow();
            try {
                // nosemgrep: hibernate-sqli -- JDBC lease wrapper delegates caller SQL verbatim to underlying Statement
                return wrapResultSet(delegate.executeQuery(sql), this, ownerConnection, activity);
            } finally {
                activity.leave();
            }
        }

        @Override
        public int executeUpdate(String sql) throws SQLException {
            activity.enterOrThrow();
            try {
                // nosemgrep: hibernate-sqli -- JDBC lease wrapper delegates caller SQL verbatim to underlying Statement
                return delegate.executeUpdate(sql);
            } finally {
                activity.leave();
            }
        }

        @Override
        public void close() throws SQLException {
            if (!activity.enter()) {
                return;
            }
            try {
                delegate.close();
            } finally {
                activity.leave();
            }
        }

        @Override
        public int getMaxFieldSize() throws SQLException {
            return delegate.getMaxFieldSize();
        }

        @Override
        public void setMaxFieldSize(int max) throws SQLException {
            delegate.setMaxFieldSize(max);
        }

        @Override
        public int getMaxRows() throws SQLException {
            return delegate.getMaxRows();
        }

        @Override
        public void setMaxRows(int max) throws SQLException {
            delegate.setMaxRows(max);
        }

        @Override
        public void setEscapeProcessing(boolean enable) throws SQLException {
            delegate.setEscapeProcessing(enable);
        }

        @Override
        public int getQueryTimeout() throws SQLException {
            return delegate.getQueryTimeout();
        }

        @Override
        public void setQueryTimeout(int seconds) throws SQLException {
            delegate.setQueryTimeout(seconds);
        }

        @Override
        public void cancel() throws SQLException {
            activity.runVoid(delegate::cancel);
        }

        @Override
        public SQLWarning getWarnings() throws SQLException {
            return delegate.getWarnings();
        }

        @Override
        public void clearWarnings() throws SQLException {
            delegate.clearWarnings();
        }

        @Override
        public void setCursorName(String name) throws SQLException {
            delegate.setCursorName(name);
        }

        @Override
        public boolean execute(String sql) throws SQLException {
            activity.enterOrThrow();
            try {
                // nosemgrep: hibernate-sqli -- JDBC lease wrapper delegates caller SQL verbatim to underlying Statement
                return delegate.execute(sql);
            } finally {
                activity.leave();
            }
        }

        @Override
        public ResultSet getResultSet() throws SQLException {
            activity.enterOrThrow();
            try {
                return wrapResultSet(delegate.getResultSet(), this, ownerConnection, activity);
            } finally {
                activity.leave();
            }
        }

        @Override
        public int getUpdateCount() throws SQLException {
            return delegate.getUpdateCount();
        }

        @Override
        public boolean getMoreResults() throws SQLException {
            return activity.run(delegate::getMoreResults);
        }

        @Override
        public void setFetchDirection(int direction) throws SQLException {
            delegate.setFetchDirection(direction);
        }

        @Override
        public int getFetchDirection() throws SQLException {
            return delegate.getFetchDirection();
        }

        @Override
        public void setFetchSize(int rows) throws SQLException {
            delegate.setFetchSize(rows);
        }

        @Override
        public int getFetchSize() throws SQLException {
            return delegate.getFetchSize();
        }

        @Override
        public int getResultSetConcurrency() throws SQLException {
            return delegate.getResultSetConcurrency();
        }

        @Override
        public int getResultSetType() throws SQLException {
            return delegate.getResultSetType();
        }

        @Override
        public void addBatch(String sql) throws SQLException {
            // nosemgrep: hibernate-sqli -- JDBC lease wrapper delegates caller SQL verbatim to underlying Statement
            delegate.addBatch(sql);
        }

        @Override
        public void clearBatch() throws SQLException {
            delegate.clearBatch();
        }

        @Override
        public int[] executeBatch() throws SQLException {
            activity.enterOrThrow();
            try {
                return delegate.executeBatch();
            } finally {
                activity.leave();
            }
        }

        @Override
        @SuppressFBWarnings(
                value = "EI_EXPOSE_REP",
                justification = "JDBC Statement.getConnection() must return the owning tracked Connection handle.")
        public Connection getConnection() throws SQLException {
            return ownerConnection;
        }

        @Override
        public boolean getMoreResults(int current) throws SQLException {
            return activity.run(() -> delegate.getMoreResults(current));
        }

        @Override
        public ResultSet getGeneratedKeys() throws SQLException {
            activity.enterOrThrow();
            try {
                return wrapResultSet(delegate.getGeneratedKeys(), this, ownerConnection, activity);
            } finally {
                activity.leave();
            }
        }

        @Override
        public int executeUpdate(String sql, int autoGeneratedKeys) throws SQLException {
            // nosemgrep: hibernate-sqli -- JDBC lease wrapper delegates caller SQL verbatim to underlying Statement
            return activity.run(() -> delegate.executeUpdate(sql, autoGeneratedKeys));
        }

        @Override
        public int executeUpdate(String sql, int[] columnIndexes) throws SQLException {
            // nosemgrep: hibernate-sqli -- JDBC lease wrapper delegates caller SQL verbatim to underlying Statement
            return activity.run(() -> delegate.executeUpdate(sql, columnIndexes));
        }

        @Override
        public int executeUpdate(String sql, String[] columnNames) throws SQLException {
            // nosemgrep: hibernate-sqli -- JDBC lease wrapper delegates caller SQL verbatim to underlying Statement
            return activity.run(() -> delegate.executeUpdate(sql, columnNames));
        }

        @Override
        public boolean execute(String sql, int autoGeneratedKeys) throws SQLException {
            // nosemgrep: hibernate-sqli -- JDBC lease wrapper delegates caller SQL verbatim to underlying Statement
            return activity.run(() -> delegate.execute(sql, autoGeneratedKeys));
        }

        @Override
        public boolean execute(String sql, int[] columnIndexes) throws SQLException {
            // nosemgrep: hibernate-sqli -- JDBC lease wrapper delegates caller SQL verbatim to underlying Statement
            return activity.run(() -> delegate.execute(sql, columnIndexes));
        }

        @Override
        public boolean execute(String sql, String[] columnNames) throws SQLException {
            // nosemgrep: hibernate-sqli -- JDBC lease wrapper delegates caller SQL verbatim to underlying Statement
            return activity.run(() -> delegate.execute(sql, columnNames));
        }

        @Override
        public int getResultSetHoldability() throws SQLException {
            return delegate.getResultSetHoldability();
        }

        @Override
        public boolean isClosed() throws SQLException {
            return activity.isRetired() || delegate.isClosed();
        }

        @Override
        public void setPoolable(boolean poolable) throws SQLException {
            delegate.setPoolable(poolable);
        }

        @Override
        public boolean isPoolable() throws SQLException {
            return delegate.isPoolable();
        }

        @Override
        public void closeOnCompletion() throws SQLException {
            delegate.closeOnCompletion();
        }

        @Override
        public boolean isCloseOnCompletion() throws SQLException {
            return delegate.isCloseOnCompletion();
        }

        @Override
        public long getLargeUpdateCount() throws SQLException {
            return delegate.getLargeUpdateCount();
        }

        @Override
        public void setLargeMaxRows(long max) throws SQLException {
            delegate.setLargeMaxRows(max);
        }

        @Override
        public long getLargeMaxRows() throws SQLException {
            return delegate.getLargeMaxRows();
        }

        @Override
        public long[] executeLargeBatch() throws SQLException {
            return activity.run(delegate::executeLargeBatch);
        }

        @Override
        public long executeLargeUpdate(String sql) throws SQLException {
            // nosemgrep: hibernate-sqli -- JDBC lease wrapper delegates caller SQL verbatim to underlying Statement
            return activity.run(() -> delegate.executeLargeUpdate(sql));
        }

        @Override
        public long executeLargeUpdate(String sql, int autoGeneratedKeys) throws SQLException {
            // nosemgrep: hibernate-sqli -- JDBC lease wrapper delegates caller SQL verbatim to underlying Statement
            return activity.run(() -> delegate.executeLargeUpdate(sql, autoGeneratedKeys));
        }

        @Override
        public long executeLargeUpdate(String sql, int[] columnIndexes) throws SQLException {
            // nosemgrep: hibernate-sqli -- JDBC lease wrapper delegates caller SQL verbatim to underlying Statement
            return activity.run(() -> delegate.executeLargeUpdate(sql, columnIndexes));
        }

        @Override
        public long executeLargeUpdate(String sql, String[] columnNames) throws SQLException {
            // nosemgrep: hibernate-sqli -- JDBC lease wrapper delegates caller SQL verbatim to underlying Statement
            return activity.run(() -> delegate.executeLargeUpdate(sql, columnNames));
        }

        @Override
        public <T> T unwrap(Class<T> iface) throws SQLException {
            if (iface.isInstance(this)) {
                return iface.cast(this);
            }
            return activity.run(() -> delegate.unwrap(iface));
        }

        @Override
        public boolean isWrapperFor(Class<?> iface) throws SQLException {
            return iface.isInstance(this) || activity.run(() -> delegate.isWrapperFor(iface));
        }
    }

    /** Concrete {@link PreparedStatement} wrapper with direct pass-through for all {@code set*} bindings. */
    static class TrackedPreparedStatement extends TrackedStatement implements PreparedStatement {

        final PreparedStatement prepared;

        TrackedPreparedStatement(PreparedStatement delegate, Connection ownerConnection, CarlosLeaseActivity activity) {
            super(delegate, ownerConnection, activity);
            this.prepared = delegate;
        }

        @Override
        public ResultSet executeQuery() throws SQLException {
            activity.enterOrThrow();
            try {
                return wrapResultSet(prepared.executeQuery(), this, ownerConnection, activity);
            } finally {
                activity.leave();
            }
        }

        @Override
        public int executeUpdate() throws SQLException {
            activity.enterOrThrow();
            try {
                return prepared.executeUpdate();
            } finally {
                activity.leave();
            }
        }

        @Override
        public boolean execute() throws SQLException {
            activity.enterOrThrow();
            try {
                return prepared.execute();
            } finally {
                activity.leave();
            }
        }

        @Override
        public long executeLargeUpdate() throws SQLException {
            activity.enterOrThrow();
            try {
                return prepared.executeLargeUpdate();
            } finally {
                activity.leave();
            }
        }

        @Override
        public void setNull(int parameterIndex, int sqlType) throws SQLException {
            prepared.setNull(parameterIndex, sqlType);
        }

        @Override
        public void setBoolean(int parameterIndex, boolean x) throws SQLException {
            prepared.setBoolean(parameterIndex, x);
        }

        @Override
        public void setByte(int parameterIndex, byte x) throws SQLException {
            prepared.setByte(parameterIndex, x);
        }

        @Override
        public void setShort(int parameterIndex, short x) throws SQLException {
            prepared.setShort(parameterIndex, x);
        }

        @Override
        public void setInt(int parameterIndex, int x) throws SQLException {
            prepared.setInt(parameterIndex, x);
        }

        @Override
        public void setLong(int parameterIndex, long x) throws SQLException {
            prepared.setLong(parameterIndex, x);
        }

        @Override
        public void setFloat(int parameterIndex, float x) throws SQLException {
            prepared.setFloat(parameterIndex, x);
        }

        @Override
        public void setDouble(int parameterIndex, double x) throws SQLException {
            prepared.setDouble(parameterIndex, x);
        }

        @Override
        public void setBigDecimal(int parameterIndex, BigDecimal x) throws SQLException {
            prepared.setBigDecimal(parameterIndex, x);
        }

        @Override
        public void setString(int parameterIndex, String x) throws SQLException {
            prepared.setString(parameterIndex, x);
        }

        @Override
        public void setBytes(int parameterIndex, byte[] x) throws SQLException {
            prepared.setBytes(parameterIndex, x);
        }

        @Override
        public void setDate(int parameterIndex, Date x) throws SQLException {
            prepared.setDate(parameterIndex, x);
        }

        @Override
        public void setTime(int parameterIndex, Time x) throws SQLException {
            prepared.setTime(parameterIndex, x);
        }

        @Override
        public void setTimestamp(int parameterIndex, Timestamp x) throws SQLException {
            prepared.setTimestamp(parameterIndex, x);
        }

        @Override
        public void setAsciiStream(int parameterIndex, InputStream x, int length) throws SQLException {
            prepared.setAsciiStream(parameterIndex, x, length);
        }

        @Override
        @SuppressWarnings("deprecation")
        public void setUnicodeStream(int parameterIndex, InputStream x, int length) throws SQLException {
            prepared.setUnicodeStream(parameterIndex, x, length);
        }

        @Override
        public void setBinaryStream(int parameterIndex, InputStream x, int length) throws SQLException {
            prepared.setBinaryStream(parameterIndex, x, length);
        }

        @Override
        public void clearParameters() throws SQLException {
            prepared.clearParameters();
        }

        @Override
        public void setObject(int parameterIndex, Object x, int targetSqlType) throws SQLException {
            prepared.setObject(parameterIndex, x, targetSqlType);
        }

        @Override
        public void setObject(int parameterIndex, Object x) throws SQLException {
            prepared.setObject(parameterIndex, x);
        }

        @Override
        public void addBatch() throws SQLException {
            prepared.addBatch();
        }

        @Override
        public void setCharacterStream(int parameterIndex, Reader reader, int length) throws SQLException {
            prepared.setCharacterStream(parameterIndex, reader, length);
        }

        @Override
        public void setRef(int parameterIndex, Ref x) throws SQLException {
            prepared.setRef(parameterIndex, x);
        }

        @Override
        public void setBlob(int parameterIndex, Blob x) throws SQLException {
            prepared.setBlob(parameterIndex, x);
        }

        @Override
        public void setClob(int parameterIndex, Clob x) throws SQLException {
            prepared.setClob(parameterIndex, x);
        }

        @Override
        public void setArray(int parameterIndex, Array x) throws SQLException {
            prepared.setArray(parameterIndex, x);
        }

        @Override
        public ResultSetMetaData getMetaData() throws SQLException {
            return activity.run(prepared::getMetaData);
        }

        @Override
        public void setDate(int parameterIndex, Date x, Calendar cal) throws SQLException {
            prepared.setDate(parameterIndex, x, cal);
        }

        @Override
        public void setTime(int parameterIndex, Time x, Calendar cal) throws SQLException {
            prepared.setTime(parameterIndex, x, cal);
        }

        @Override
        public void setTimestamp(int parameterIndex, Timestamp x, Calendar cal) throws SQLException {
            prepared.setTimestamp(parameterIndex, x, cal);
        }

        @Override
        public void setNull(int parameterIndex, int sqlType, String typeName) throws SQLException {
            prepared.setNull(parameterIndex, sqlType, typeName);
        }

        @Override
        public void setURL(int parameterIndex, URL x) throws SQLException {
            prepared.setURL(parameterIndex, x);
        }

        @Override
        public ParameterMetaData getParameterMetaData() throws SQLException {
            return activity.run(prepared::getParameterMetaData);
        }

        @Override
        public void setRowId(int parameterIndex, RowId x) throws SQLException {
            prepared.setRowId(parameterIndex, x);
        }

        @Override
        public void setNString(int parameterIndex, String value) throws SQLException {
            prepared.setNString(parameterIndex, value);
        }

        @Override
        public void setNCharacterStream(int parameterIndex, Reader value, long length) throws SQLException {
            prepared.setNCharacterStream(parameterIndex, value, length);
        }

        @Override
        public void setNClob(int parameterIndex, NClob value) throws SQLException {
            prepared.setNClob(parameterIndex, value);
        }

        @Override
        public void setClob(int parameterIndex, Reader reader, long length) throws SQLException {
            prepared.setClob(parameterIndex, reader, length);
        }

        @Override
        public void setBlob(int parameterIndex, InputStream inputStream, long length) throws SQLException {
            prepared.setBlob(parameterIndex, inputStream, length);
        }

        @Override
        public void setNClob(int parameterIndex, Reader reader, long length) throws SQLException {
            prepared.setNClob(parameterIndex, reader, length);
        }

        @Override
        public void setSQLXML(int parameterIndex, SQLXML xmlObject) throws SQLException {
            prepared.setSQLXML(parameterIndex, xmlObject);
        }

        @Override
        public void setObject(int parameterIndex, Object x, int targetSqlType, int scaleOrLength) throws SQLException {
            prepared.setObject(parameterIndex, x, targetSqlType, scaleOrLength);
        }

        @Override
        public void setAsciiStream(int parameterIndex, InputStream x, long length) throws SQLException {
            prepared.setAsciiStream(parameterIndex, x, length);
        }

        @Override
        public void setBinaryStream(int parameterIndex, InputStream x, long length) throws SQLException {
            prepared.setBinaryStream(parameterIndex, x, length);
        }

        @Override
        public void setCharacterStream(int parameterIndex, Reader reader, long length) throws SQLException {
            prepared.setCharacterStream(parameterIndex, reader, length);
        }

        @Override
        public void setAsciiStream(int parameterIndex, InputStream x) throws SQLException {
            prepared.setAsciiStream(parameterIndex, x);
        }

        @Override
        public void setBinaryStream(int parameterIndex, InputStream x) throws SQLException {
            prepared.setBinaryStream(parameterIndex, x);
        }

        @Override
        public void setCharacterStream(int parameterIndex, Reader reader) throws SQLException {
            prepared.setCharacterStream(parameterIndex, reader);
        }

        @Override
        public void setNCharacterStream(int parameterIndex, Reader value) throws SQLException {
            prepared.setNCharacterStream(parameterIndex, value);
        }

        @Override
        public void setClob(int parameterIndex, Reader reader) throws SQLException {
            prepared.setClob(parameterIndex, reader);
        }

        @Override
        public void setBlob(int parameterIndex, InputStream inputStream) throws SQLException {
            prepared.setBlob(parameterIndex, inputStream);
        }

        @Override
        public void setNClob(int parameterIndex, Reader reader) throws SQLException {
            prepared.setNClob(parameterIndex, reader);
        }

        @Override
        public void setObject(int parameterIndex, Object x, SQLType targetSqlType, int scaleOrLength)
                throws SQLException {
            prepared.setObject(parameterIndex, x, targetSqlType, scaleOrLength);
        }

        @Override
        public void setObject(int parameterIndex, Object x, SQLType targetSqlType) throws SQLException {
            prepared.setObject(parameterIndex, x, targetSqlType);
        }
    }

    /** Concrete {@link CallableStatement} wrapper delegating out-parameter/setter calls directly. */
    static final class TrackedCallableStatement extends TrackedPreparedStatement implements CallableStatement {

        private final CallableStatement callable;

        TrackedCallableStatement(CallableStatement delegate, Connection ownerConnection, CarlosLeaseActivity activity) {
            super(delegate, ownerConnection, activity);
            this.callable = delegate;
        }

        @Override
        public void registerOutParameter(int parameterIndex, int sqlType) throws SQLException {
            callable.registerOutParameter(parameterIndex, sqlType);
        }

        @Override
        public void registerOutParameter(int parameterIndex, int sqlType, int scale) throws SQLException {
            callable.registerOutParameter(parameterIndex, sqlType, scale);
        }

        @Override
        public boolean wasNull() throws SQLException {
            return callable.wasNull();
        }

        @Override
        public String getString(int parameterIndex) throws SQLException {
            return callable.getString(parameterIndex);
        }

        @Override
        public boolean getBoolean(int parameterIndex) throws SQLException {
            return callable.getBoolean(parameterIndex);
        }

        @Override
        public byte getByte(int parameterIndex) throws SQLException {
            return callable.getByte(parameterIndex);
        }

        @Override
        public short getShort(int parameterIndex) throws SQLException {
            return callable.getShort(parameterIndex);
        }

        @Override
        public int getInt(int parameterIndex) throws SQLException {
            return callable.getInt(parameterIndex);
        }

        @Override
        public long getLong(int parameterIndex) throws SQLException {
            return callable.getLong(parameterIndex);
        }

        @Override
        public float getFloat(int parameterIndex) throws SQLException {
            return callable.getFloat(parameterIndex);
        }

        @Override
        public double getDouble(int parameterIndex) throws SQLException {
            return callable.getDouble(parameterIndex);
        }

        @Override
        @SuppressWarnings("deprecation")
        public BigDecimal getBigDecimal(int parameterIndex, int scale) throws SQLException {
            return callable.getBigDecimal(parameterIndex, scale);
        }

        @Override
        public byte[] getBytes(int parameterIndex) throws SQLException {
            return callable.getBytes(parameterIndex);
        }

        @Override
        public Date getDate(int parameterIndex) throws SQLException {
            return callable.getDate(parameterIndex);
        }

        @Override
        public Time getTime(int parameterIndex) throws SQLException {
            return callable.getTime(parameterIndex);
        }

        @Override
        public Timestamp getTimestamp(int parameterIndex) throws SQLException {
            return callable.getTimestamp(parameterIndex);
        }

        @Override
        public Object getObject(int parameterIndex) throws SQLException {
            return callable.getObject(parameterIndex);
        }

        @Override
        public BigDecimal getBigDecimal(int parameterIndex) throws SQLException {
            return callable.getBigDecimal(parameterIndex);
        }

        @Override
        public Object getObject(int parameterIndex, Map<String, Class<?>> map) throws SQLException {
            return callable.getObject(parameterIndex, map);
        }

        @Override
        public Ref getRef(int parameterIndex) throws SQLException {
            return callable.getRef(parameterIndex);
        }

        @Override
        public Blob getBlob(int parameterIndex) throws SQLException {
            return callable.getBlob(parameterIndex);
        }

        @Override
        public Clob getClob(int parameterIndex) throws SQLException {
            return callable.getClob(parameterIndex);
        }

        @Override
        public Array getArray(int parameterIndex) throws SQLException {
            return callable.getArray(parameterIndex);
        }

        @Override
        public Date getDate(int parameterIndex, Calendar cal) throws SQLException {
            return callable.getDate(parameterIndex, cal);
        }

        @Override
        public Time getTime(int parameterIndex, Calendar cal) throws SQLException {
            return callable.getTime(parameterIndex, cal);
        }

        @Override
        public Timestamp getTimestamp(int parameterIndex, Calendar cal) throws SQLException {
            return callable.getTimestamp(parameterIndex, cal);
        }

        @Override
        public void registerOutParameter(int parameterIndex, int sqlType, String typeName) throws SQLException {
            callable.registerOutParameter(parameterIndex, sqlType, typeName);
        }

        @Override
        public void registerOutParameter(String parameterName, int sqlType) throws SQLException {
            callable.registerOutParameter(parameterName, sqlType);
        }

        @Override
        public void registerOutParameter(String parameterName, int sqlType, int scale) throws SQLException {
            callable.registerOutParameter(parameterName, sqlType, scale);
        }

        @Override
        public void registerOutParameter(String parameterName, int sqlType, String typeName) throws SQLException {
            callable.registerOutParameter(parameterName, sqlType, typeName);
        }

        @Override
        public URL getURL(int parameterIndex) throws SQLException {
            return callable.getURL(parameterIndex);
        }

        @Override
        public void setURL(String parameterName, URL val) throws SQLException {
            callable.setURL(parameterName, val);
        }

        @Override
        public void setNull(String parameterName, int sqlType) throws SQLException {
            callable.setNull(parameterName, sqlType);
        }

        @Override
        public void setBoolean(String parameterName, boolean x) throws SQLException {
            callable.setBoolean(parameterName, x);
        }

        @Override
        public void setByte(String parameterName, byte x) throws SQLException {
            callable.setByte(parameterName, x);
        }

        @Override
        public void setShort(String parameterName, short x) throws SQLException {
            callable.setShort(parameterName, x);
        }

        @Override
        public void setInt(String parameterName, int x) throws SQLException {
            callable.setInt(parameterName, x);
        }

        @Override
        public void setLong(String parameterName, long x) throws SQLException {
            callable.setLong(parameterName, x);
        }

        @Override
        public void setFloat(String parameterName, float x) throws SQLException {
            callable.setFloat(parameterName, x);
        }

        @Override
        public void setDouble(String parameterName, double x) throws SQLException {
            callable.setDouble(parameterName, x);
        }

        @Override
        public void setBigDecimal(String parameterName, BigDecimal x) throws SQLException {
            callable.setBigDecimal(parameterName, x);
        }

        @Override
        public void setString(String parameterName, String x) throws SQLException {
            callable.setString(parameterName, x);
        }

        @Override
        public void setBytes(String parameterName, byte[] x) throws SQLException {
            callable.setBytes(parameterName, x);
        }

        @Override
        public void setDate(String parameterName, Date x) throws SQLException {
            callable.setDate(parameterName, x);
        }

        @Override
        public void setTime(String parameterName, Time x) throws SQLException {
            callable.setTime(parameterName, x);
        }

        @Override
        public void setTimestamp(String parameterName, Timestamp x) throws SQLException {
            callable.setTimestamp(parameterName, x);
        }

        @Override
        public void setAsciiStream(String parameterName, InputStream x, int length) throws SQLException {
            callable.setAsciiStream(parameterName, x, length);
        }

        @Override
        public void setBinaryStream(String parameterName, InputStream x, int length) throws SQLException {
            callable.setBinaryStream(parameterName, x, length);
        }

        @Override
        public void setObject(String parameterName, Object x, int targetSqlType, int scale) throws SQLException {
            callable.setObject(parameterName, x, targetSqlType, scale);
        }

        @Override
        public void setObject(String parameterName, Object x, int targetSqlType) throws SQLException {
            callable.setObject(parameterName, x, targetSqlType);
        }

        @Override
        public void setObject(String parameterName, Object x) throws SQLException {
            callable.setObject(parameterName, x);
        }

        @Override
        public void setCharacterStream(String parameterName, Reader reader, int length) throws SQLException {
            callable.setCharacterStream(parameterName, reader, length);
        }

        @Override
        public void setDate(String parameterName, Date x, Calendar cal) throws SQLException {
            callable.setDate(parameterName, x, cal);
        }

        @Override
        public void setTime(String parameterName, Time x, Calendar cal) throws SQLException {
            callable.setTime(parameterName, x, cal);
        }

        @Override
        public void setTimestamp(String parameterName, Timestamp x, Calendar cal) throws SQLException {
            callable.setTimestamp(parameterName, x, cal);
        }

        @Override
        public void setNull(String parameterName, int sqlType, String typeName) throws SQLException {
            callable.setNull(parameterName, sqlType, typeName);
        }

        @Override
        public String getString(String parameterName) throws SQLException {
            return callable.getString(parameterName);
        }

        @Override
        public boolean getBoolean(String parameterName) throws SQLException {
            return callable.getBoolean(parameterName);
        }

        @Override
        public byte getByte(String parameterName) throws SQLException {
            return callable.getByte(parameterName);
        }

        @Override
        public short getShort(String parameterName) throws SQLException {
            return callable.getShort(parameterName);
        }

        @Override
        public int getInt(String parameterName) throws SQLException {
            return callable.getInt(parameterName);
        }

        @Override
        public long getLong(String parameterName) throws SQLException {
            return callable.getLong(parameterName);
        }

        @Override
        public float getFloat(String parameterName) throws SQLException {
            return callable.getFloat(parameterName);
        }

        @Override
        public double getDouble(String parameterName) throws SQLException {
            return callable.getDouble(parameterName);
        }

        @Override
        public byte[] getBytes(String parameterName) throws SQLException {
            return callable.getBytes(parameterName);
        }

        @Override
        public Date getDate(String parameterName) throws SQLException {
            return callable.getDate(parameterName);
        }

        @Override
        public Time getTime(String parameterName) throws SQLException {
            return callable.getTime(parameterName);
        }

        @Override
        public Timestamp getTimestamp(String parameterName) throws SQLException {
            return callable.getTimestamp(parameterName);
        }

        @Override
        public Object getObject(String parameterName) throws SQLException {
            return callable.getObject(parameterName);
        }

        @Override
        public BigDecimal getBigDecimal(String parameterName) throws SQLException {
            return callable.getBigDecimal(parameterName);
        }

        @Override
        public Object getObject(String parameterName, Map<String, Class<?>> map) throws SQLException {
            return callable.getObject(parameterName, map);
        }

        @Override
        public Ref getRef(String parameterName) throws SQLException {
            return callable.getRef(parameterName);
        }

        @Override
        public Blob getBlob(String parameterName) throws SQLException {
            return callable.getBlob(parameterName);
        }

        @Override
        public Clob getClob(String parameterName) throws SQLException {
            return callable.getClob(parameterName);
        }

        @Override
        public Array getArray(String parameterName) throws SQLException {
            return callable.getArray(parameterName);
        }

        @Override
        public Date getDate(String parameterName, Calendar cal) throws SQLException {
            return callable.getDate(parameterName, cal);
        }

        @Override
        public Time getTime(String parameterName, Calendar cal) throws SQLException {
            return callable.getTime(parameterName, cal);
        }

        @Override
        public Timestamp getTimestamp(String parameterName, Calendar cal) throws SQLException {
            return callable.getTimestamp(parameterName, cal);
        }

        @Override
        public URL getURL(String parameterName) throws SQLException {
            return callable.getURL(parameterName);
        }

        @Override
        public RowId getRowId(int parameterIndex) throws SQLException {
            return callable.getRowId(parameterIndex);
        }

        @Override
        public RowId getRowId(String parameterName) throws SQLException {
            return callable.getRowId(parameterName);
        }

        @Override
        public void setRowId(String parameterName, RowId x) throws SQLException {
            callable.setRowId(parameterName, x);
        }

        @Override
        public void setNString(String parameterName, String value) throws SQLException {
            callable.setNString(parameterName, value);
        }

        @Override
        public void setNCharacterStream(String parameterName, Reader value, long length) throws SQLException {
            callable.setNCharacterStream(parameterName, value, length);
        }

        @Override
        public void setNClob(String parameterName, NClob value) throws SQLException {
            callable.setNClob(parameterName, value);
        }

        @Override
        public void setClob(String parameterName, Reader reader, long length) throws SQLException {
            callable.setClob(parameterName, reader, length);
        }

        @Override
        public void setBlob(String parameterName, InputStream inputStream, long length) throws SQLException {
            callable.setBlob(parameterName, inputStream, length);
        }

        @Override
        public void setNClob(String parameterName, Reader reader, long length) throws SQLException {
            callable.setNClob(parameterName, reader, length);
        }

        @Override
        public NClob getNClob(int parameterIndex) throws SQLException {
            return callable.getNClob(parameterIndex);
        }

        @Override
        public NClob getNClob(String parameterName) throws SQLException {
            return callable.getNClob(parameterName);
        }

        @Override
        public void setSQLXML(String parameterName, SQLXML xmlObject) throws SQLException {
            callable.setSQLXML(parameterName, xmlObject);
        }

        @Override
        public SQLXML getSQLXML(int parameterIndex) throws SQLException {
            return callable.getSQLXML(parameterIndex);
        }

        @Override
        public SQLXML getSQLXML(String parameterName) throws SQLException {
            return callable.getSQLXML(parameterName);
        }

        @Override
        public String getNString(int parameterIndex) throws SQLException {
            return callable.getNString(parameterIndex);
        }

        @Override
        public String getNString(String parameterName) throws SQLException {
            return callable.getNString(parameterName);
        }

        @Override
        public Reader getNCharacterStream(int parameterIndex) throws SQLException {
            return callable.getNCharacterStream(parameterIndex);
        }

        @Override
        public Reader getNCharacterStream(String parameterName) throws SQLException {
            return callable.getNCharacterStream(parameterName);
        }

        @Override
        public Reader getCharacterStream(int parameterIndex) throws SQLException {
            return callable.getCharacterStream(parameterIndex);
        }

        @Override
        public Reader getCharacterStream(String parameterName) throws SQLException {
            return callable.getCharacterStream(parameterName);
        }

        @Override
        public void setBlob(String parameterName, Blob x) throws SQLException {
            callable.setBlob(parameterName, x);
        }

        @Override
        public void setClob(String parameterName, Clob x) throws SQLException {
            callable.setClob(parameterName, x);
        }

        @Override
        public void setAsciiStream(String parameterName, InputStream x, long length) throws SQLException {
            callable.setAsciiStream(parameterName, x, length);
        }

        @Override
        public void setBinaryStream(String parameterName, InputStream x, long length) throws SQLException {
            callable.setBinaryStream(parameterName, x, length);
        }

        @Override
        public void setCharacterStream(String parameterName, Reader reader, long length) throws SQLException {
            callable.setCharacterStream(parameterName, reader, length);
        }

        @Override
        public void setAsciiStream(String parameterName, InputStream x) throws SQLException {
            callable.setAsciiStream(parameterName, x);
        }

        @Override
        public void setBinaryStream(String parameterName, InputStream x) throws SQLException {
            callable.setBinaryStream(parameterName, x);
        }

        @Override
        public void setCharacterStream(String parameterName, Reader reader) throws SQLException {
            callable.setCharacterStream(parameterName, reader);
        }

        @Override
        public void setNCharacterStream(String parameterName, Reader value) throws SQLException {
            callable.setNCharacterStream(parameterName, value);
        }

        @Override
        public void setClob(String parameterName, Reader reader) throws SQLException {
            callable.setClob(parameterName, reader);
        }

        @Override
        public void setBlob(String parameterName, InputStream inputStream) throws SQLException {
            callable.setBlob(parameterName, inputStream);
        }

        @Override
        public void setNClob(String parameterName, Reader reader) throws SQLException {
            callable.setNClob(parameterName, reader);
        }

        @Override
        public <T> T getObject(int parameterIndex, Class<T> type) throws SQLException {
            return callable.getObject(parameterIndex, type);
        }

        @Override
        public <T> T getObject(String parameterName, Class<T> type) throws SQLException {
            return callable.getObject(parameterName, type);
        }

        @Override
        public void setObject(String parameterName, Object x, SQLType targetSqlType, int scaleOrLength)
                throws SQLException {
            callable.setObject(parameterName, x, targetSqlType, scaleOrLength);
        }

        @Override
        public void setObject(String parameterName, Object x, SQLType targetSqlType) throws SQLException {
            callable.setObject(parameterName, x, targetSqlType);
        }

        @Override
        public void registerOutParameter(int parameterIndex, SQLType sqlType) throws SQLException {
            callable.registerOutParameter(parameterIndex, sqlType);
        }

        @Override
        public void registerOutParameter(int parameterIndex, SQLType sqlType, int scale) throws SQLException {
            callable.registerOutParameter(parameterIndex, sqlType, scale);
        }

        @Override
        public void registerOutParameter(int parameterIndex, SQLType sqlType, String typeName) throws SQLException {
            callable.registerOutParameter(parameterIndex, sqlType, typeName);
        }

        @Override
        public void registerOutParameter(String parameterName, SQLType sqlType) throws SQLException {
            callable.registerOutParameter(parameterName, sqlType);
        }

        @Override
        public void registerOutParameter(String parameterName, SQLType sqlType, int scale) throws SQLException {
            callable.registerOutParameter(parameterName, sqlType, scale);
        }

        @Override
        public void registerOutParameter(String parameterName, SQLType sqlType, String typeName) throws SQLException {
            callable.registerOutParameter(parameterName, sqlType, typeName);
        }
    }

    /**
     * Concrete {@link ResultSet} wrapper tracking only cursor-movement / row-I/O operations while
     * delegating all hot-path column getters and {@code wasNull()} directly with zero overhead.
     */
    static final class TrackedResultSet implements ResultSet {

        private final ResultSet delegate;
        private final Statement ownerStatement;
        private final Connection ownerConnection;
        private final CarlosLeaseActivity activity;

        TrackedResultSet(
                ResultSet delegate, Statement ownerStatement, Connection ownerConnection, CarlosLeaseActivity activity) {
            this.delegate = delegate;
            this.ownerStatement = ownerStatement;
            this.ownerConnection = ownerConnection;
            this.activity = activity;
        }

        @Override
        public boolean next() throws SQLException {
            activity.enterOrThrow();
            try {
                return delegate.next();
            } finally {
                activity.leave();
            }
        }

        @Override
        public void close() throws SQLException {
            if (!activity.enter()) {
                return;
            }
            try {
                delegate.close();
            } finally {
                activity.leave();
            }
        }

        @Override
        public boolean wasNull() throws SQLException {
            return delegate.wasNull();
        }

        @Override
        public String getString(int columnIndex) throws SQLException {
            return delegate.getString(columnIndex);
        }

        @Override
        public boolean getBoolean(int columnIndex) throws SQLException {
            return delegate.getBoolean(columnIndex);
        }

        @Override
        public byte getByte(int columnIndex) throws SQLException {
            return delegate.getByte(columnIndex);
        }

        @Override
        public short getShort(int columnIndex) throws SQLException {
            return delegate.getShort(columnIndex);
        }

        @Override
        public int getInt(int columnIndex) throws SQLException {
            return delegate.getInt(columnIndex);
        }

        @Override
        public long getLong(int columnIndex) throws SQLException {
            return delegate.getLong(columnIndex);
        }

        @Override
        public float getFloat(int columnIndex) throws SQLException {
            return delegate.getFloat(columnIndex);
        }

        @Override
        public double getDouble(int columnIndex) throws SQLException {
            return delegate.getDouble(columnIndex);
        }

        @Override
        @SuppressWarnings("deprecation")
        public BigDecimal getBigDecimal(int columnIndex, int scale) throws SQLException {
            return delegate.getBigDecimal(columnIndex, scale);
        }

        @Override
        public byte[] getBytes(int columnIndex) throws SQLException {
            return delegate.getBytes(columnIndex);
        }

        @Override
        public Date getDate(int columnIndex) throws SQLException {
            return delegate.getDate(columnIndex);
        }

        @Override
        public Time getTime(int columnIndex) throws SQLException {
            return delegate.getTime(columnIndex);
        }

        @Override
        public Timestamp getTimestamp(int columnIndex) throws SQLException {
            return delegate.getTimestamp(columnIndex);
        }

        @Override
        public InputStream getAsciiStream(int columnIndex) throws SQLException {
            return delegate.getAsciiStream(columnIndex);
        }

        @Override
        @SuppressWarnings("deprecation")
        public InputStream getUnicodeStream(int columnIndex) throws SQLException {
            return delegate.getUnicodeStream(columnIndex);
        }

        @Override
        public InputStream getBinaryStream(int columnIndex) throws SQLException {
            return delegate.getBinaryStream(columnIndex);
        }

        @Override
        public String getString(String columnLabel) throws SQLException {
            return delegate.getString(columnLabel);
        }

        @Override
        public boolean getBoolean(String columnLabel) throws SQLException {
            return delegate.getBoolean(columnLabel);
        }

        @Override
        public byte getByte(String columnLabel) throws SQLException {
            return delegate.getByte(columnLabel);
        }

        @Override
        public short getShort(String columnLabel) throws SQLException {
            return delegate.getShort(columnLabel);
        }

        @Override
        public int getInt(String columnLabel) throws SQLException {
            return delegate.getInt(columnLabel);
        }

        @Override
        public long getLong(String columnLabel) throws SQLException {
            return delegate.getLong(columnLabel);
        }

        @Override
        public float getFloat(String columnLabel) throws SQLException {
            return delegate.getFloat(columnLabel);
        }

        @Override
        public double getDouble(String columnLabel) throws SQLException {
            return delegate.getDouble(columnLabel);
        }

        @Override
        @SuppressWarnings("deprecation")
        public BigDecimal getBigDecimal(String columnLabel, int scale) throws SQLException {
            return delegate.getBigDecimal(columnLabel, scale);
        }

        @Override
        public byte[] getBytes(String columnLabel) throws SQLException {
            return delegate.getBytes(columnLabel);
        }

        @Override
        public Date getDate(String columnLabel) throws SQLException {
            return delegate.getDate(columnLabel);
        }

        @Override
        public Time getTime(String columnLabel) throws SQLException {
            return delegate.getTime(columnLabel);
        }

        @Override
        public Timestamp getTimestamp(String columnLabel) throws SQLException {
            return delegate.getTimestamp(columnLabel);
        }

        @Override
        public InputStream getAsciiStream(String columnLabel) throws SQLException {
            return delegate.getAsciiStream(columnLabel);
        }

        @Override
        @SuppressWarnings("deprecation")
        public InputStream getUnicodeStream(String columnLabel) throws SQLException {
            return delegate.getUnicodeStream(columnLabel);
        }

        @Override
        public InputStream getBinaryStream(String columnLabel) throws SQLException {
            return delegate.getBinaryStream(columnLabel);
        }

        @Override
        public SQLWarning getWarnings() throws SQLException {
            return delegate.getWarnings();
        }

        @Override
        public void clearWarnings() throws SQLException {
            delegate.clearWarnings();
        }

        @Override
        public String getCursorName() throws SQLException {
            return delegate.getCursorName();
        }

        @Override
        public ResultSetMetaData getMetaData() throws SQLException {
            return delegate.getMetaData();
        }

        @Override
        public Object getObject(int columnIndex) throws SQLException {
            return delegate.getObject(columnIndex);
        }

        @Override
        public Object getObject(String columnLabel) throws SQLException {
            return delegate.getObject(columnLabel);
        }

        @Override
        public int findColumn(String columnLabel) throws SQLException {
            return delegate.findColumn(columnLabel);
        }

        @Override
        public Reader getCharacterStream(int columnIndex) throws SQLException {
            return delegate.getCharacterStream(columnIndex);
        }

        @Override
        public Reader getCharacterStream(String columnLabel) throws SQLException {
            return delegate.getCharacterStream(columnLabel);
        }

        @Override
        public BigDecimal getBigDecimal(int columnIndex) throws SQLException {
            return delegate.getBigDecimal(columnIndex);
        }

        @Override
        public BigDecimal getBigDecimal(String columnLabel) throws SQLException {
            return delegate.getBigDecimal(columnLabel);
        }

        @Override
        public boolean isBeforeFirst() throws SQLException {
            return delegate.isBeforeFirst();
        }

        @Override
        public boolean isAfterLast() throws SQLException {
            return delegate.isAfterLast();
        }

        @Override
        public boolean isFirst() throws SQLException {
            return delegate.isFirst();
        }

        @Override
        @SuppressWarnings("java:S2232") // Required JDBC ResultSet interface delegation.
        public boolean isLast() throws SQLException {
            return delegate.isLast();
        }

        @Override
        public void beforeFirst() throws SQLException {
            activity.runVoid(delegate::beforeFirst);
        }

        @Override
        public void afterLast() throws SQLException {
            activity.runVoid(delegate::afterLast);
        }

        @Override
        public boolean first() throws SQLException {
            return activity.run(delegate::first);
        }

        @Override
        public boolean last() throws SQLException {
            return activity.run(delegate::last);
        }

        @Override
        public int getRow() throws SQLException {
            return delegate.getRow();
        }

        @Override
        public boolean absolute(int row) throws SQLException {
            return activity.run(() -> delegate.absolute(row));
        }

        @Override
        public boolean relative(int rows) throws SQLException {
            return activity.run(() -> delegate.relative(rows));
        }

        @Override
        public boolean previous() throws SQLException {
            return activity.run(delegate::previous);
        }

        @Override
        public void setFetchDirection(int direction) throws SQLException {
            delegate.setFetchDirection(direction);
        }

        @Override
        public int getFetchDirection() throws SQLException {
            return delegate.getFetchDirection();
        }

        @Override
        public void setFetchSize(int rows) throws SQLException {
            delegate.setFetchSize(rows);
        }

        @Override
        public int getFetchSize() throws SQLException {
            return delegate.getFetchSize();
        }

        @Override
        public int getType() throws SQLException {
            return delegate.getType();
        }

        @Override
        public int getConcurrency() throws SQLException {
            return delegate.getConcurrency();
        }

        @Override
        public boolean rowUpdated() throws SQLException {
            return delegate.rowUpdated();
        }

        @Override
        public boolean rowInserted() throws SQLException {
            return delegate.rowInserted();
        }

        @Override
        public boolean rowDeleted() throws SQLException {
            return delegate.rowDeleted();
        }

        @Override
        public void updateNull(int columnIndex) throws SQLException {
            delegate.updateNull(columnIndex);
        }

        @Override
        public void updateBoolean(int columnIndex, boolean x) throws SQLException {
            delegate.updateBoolean(columnIndex, x);
        }

        @Override
        public void updateByte(int columnIndex, byte x) throws SQLException {
            delegate.updateByte(columnIndex, x);
        }

        @Override
        public void updateShort(int columnIndex, short x) throws SQLException {
            delegate.updateShort(columnIndex, x);
        }

        @Override
        public void updateInt(int columnIndex, int x) throws SQLException {
            delegate.updateInt(columnIndex, x);
        }

        @Override
        public void updateLong(int columnIndex, long x) throws SQLException {
            delegate.updateLong(columnIndex, x);
        }

        @Override
        public void updateFloat(int columnIndex, float x) throws SQLException {
            delegate.updateFloat(columnIndex, x);
        }

        @Override
        public void updateDouble(int columnIndex, double x) throws SQLException {
            delegate.updateDouble(columnIndex, x);
        }

        @Override
        public void updateBigDecimal(int columnIndex, BigDecimal x) throws SQLException {
            delegate.updateBigDecimal(columnIndex, x);
        }

        @Override
        public void updateString(int columnIndex, String x) throws SQLException {
            delegate.updateString(columnIndex, x);
        }

        @Override
        public void updateBytes(int columnIndex, byte[] x) throws SQLException {
            delegate.updateBytes(columnIndex, x);
        }

        @Override
        public void updateDate(int columnIndex, Date x) throws SQLException {
            delegate.updateDate(columnIndex, x);
        }

        @Override
        public void updateTime(int columnIndex, Time x) throws SQLException {
            delegate.updateTime(columnIndex, x);
        }

        @Override
        public void updateTimestamp(int columnIndex, Timestamp x) throws SQLException {
            delegate.updateTimestamp(columnIndex, x);
        }

        @Override
        public void updateAsciiStream(int columnIndex, InputStream x, int length) throws SQLException {
            delegate.updateAsciiStream(columnIndex, x, length);
        }

        @Override
        public void updateBinaryStream(int columnIndex, InputStream x, int length) throws SQLException {
            delegate.updateBinaryStream(columnIndex, x, length);
        }

        @Override
        public void updateCharacterStream(int columnIndex, Reader x, int length) throws SQLException {
            delegate.updateCharacterStream(columnIndex, x, length);
        }

        @Override
        public void updateObject(int columnIndex, Object x, int scaleOrLength) throws SQLException {
            delegate.updateObject(columnIndex, x, scaleOrLength);
        }

        @Override
        public void updateObject(int columnIndex, Object x) throws SQLException {
            delegate.updateObject(columnIndex, x);
        }

        @Override
        public void updateNull(String columnLabel) throws SQLException {
            delegate.updateNull(columnLabel);
        }

        @Override
        public void updateBoolean(String columnLabel, boolean x) throws SQLException {
            delegate.updateBoolean(columnLabel, x);
        }

        @Override
        public void updateByte(String columnLabel, byte x) throws SQLException {
            delegate.updateByte(columnLabel, x);
        }

        @Override
        public void updateShort(String columnLabel, short x) throws SQLException {
            delegate.updateShort(columnLabel, x);
        }

        @Override
        public void updateInt(String columnLabel, int x) throws SQLException {
            delegate.updateInt(columnLabel, x);
        }

        @Override
        public void updateLong(String columnLabel, long x) throws SQLException {
            delegate.updateLong(columnLabel, x);
        }

        @Override
        public void updateFloat(String columnLabel, float x) throws SQLException {
            delegate.updateFloat(columnLabel, x);
        }

        @Override
        public void updateDouble(String columnLabel, double x) throws SQLException {
            delegate.updateDouble(columnLabel, x);
        }

        @Override
        public void updateBigDecimal(String columnLabel, BigDecimal x) throws SQLException {
            delegate.updateBigDecimal(columnLabel, x);
        }

        @Override
        public void updateString(String columnLabel, String x) throws SQLException {
            delegate.updateString(columnLabel, x);
        }

        @Override
        public void updateBytes(String columnLabel, byte[] x) throws SQLException {
            delegate.updateBytes(columnLabel, x);
        }

        @Override
        public void updateDate(String columnLabel, Date x) throws SQLException {
            delegate.updateDate(columnLabel, x);
        }

        @Override
        public void updateTime(String columnLabel, Time x) throws SQLException {
            delegate.updateTime(columnLabel, x);
        }

        @Override
        public void updateTimestamp(String columnLabel, Timestamp x) throws SQLException {
            delegate.updateTimestamp(columnLabel, x);
        }

        @Override
        public void updateAsciiStream(String columnLabel, InputStream x, int length) throws SQLException {
            delegate.updateAsciiStream(columnLabel, x, length);
        }

        @Override
        public void updateBinaryStream(String columnLabel, InputStream x, int length) throws SQLException {
            delegate.updateBinaryStream(columnLabel, x, length);
        }

        @Override
        public void updateCharacterStream(String columnLabel, Reader reader, int length) throws SQLException {
            delegate.updateCharacterStream(columnLabel, reader, length);
        }

        @Override
        public void updateObject(String columnLabel, Object x, int scaleOrLength) throws SQLException {
            delegate.updateObject(columnLabel, x, scaleOrLength);
        }

        @Override
        public void updateObject(String columnLabel, Object x) throws SQLException {
            delegate.updateObject(columnLabel, x);
        }

        @Override
        public void insertRow() throws SQLException {
            activity.runVoid(delegate::insertRow);
        }

        @Override
        public void updateRow() throws SQLException {
            activity.runVoid(delegate::updateRow);
        }

        @Override
        public void deleteRow() throws SQLException {
            activity.runVoid(delegate::deleteRow);
        }

        @Override
        public void refreshRow() throws SQLException {
            activity.runVoid(delegate::refreshRow);
        }

        @Override
        public void cancelRowUpdates() throws SQLException {
            activity.runVoid(delegate::cancelRowUpdates);
        }

        @Override
        public void moveToInsertRow() throws SQLException {
            activity.runVoid(delegate::moveToInsertRow);
        }

        @Override
        public void moveToCurrentRow() throws SQLException {
            activity.runVoid(delegate::moveToCurrentRow);
        }

        @Override
        public Statement getStatement() throws SQLException {
            if (ownerStatement != null) {
                return ownerStatement;
            }
            return wrapStatement(delegate.getStatement(), ownerConnection, activity);
        }

        @Override
        public Object getObject(int columnIndex, Map<String, Class<?>> map) throws SQLException {
            return delegate.getObject(columnIndex, map);
        }

        @Override
        public Ref getRef(int columnIndex) throws SQLException {
            return delegate.getRef(columnIndex);
        }

        @Override
        public Blob getBlob(int columnIndex) throws SQLException {
            return delegate.getBlob(columnIndex);
        }

        @Override
        public Clob getClob(int columnIndex) throws SQLException {
            return delegate.getClob(columnIndex);
        }

        @Override
        public Array getArray(int columnIndex) throws SQLException {
            return delegate.getArray(columnIndex);
        }

        @Override
        public Object getObject(String columnLabel, Map<String, Class<?>> map) throws SQLException {
            return delegate.getObject(columnLabel, map);
        }

        @Override
        public Ref getRef(String columnLabel) throws SQLException {
            return delegate.getRef(columnLabel);
        }

        @Override
        public Blob getBlob(String columnLabel) throws SQLException {
            return delegate.getBlob(columnLabel);
        }

        @Override
        public Clob getClob(String columnLabel) throws SQLException {
            return delegate.getClob(columnLabel);
        }

        @Override
        public Array getArray(String columnLabel) throws SQLException {
            return delegate.getArray(columnLabel);
        }

        @Override
        public Date getDate(int columnIndex, Calendar cal) throws SQLException {
            return delegate.getDate(columnIndex, cal);
        }

        @Override
        public Date getDate(String columnLabel, Calendar cal) throws SQLException {
            return delegate.getDate(columnLabel, cal);
        }

        @Override
        public Time getTime(int columnIndex, Calendar cal) throws SQLException {
            return delegate.getTime(columnIndex, cal);
        }

        @Override
        public Time getTime(String columnLabel, Calendar cal) throws SQLException {
            return delegate.getTime(columnLabel, cal);
        }

        @Override
        public Timestamp getTimestamp(int columnIndex, Calendar cal) throws SQLException {
            return delegate.getTimestamp(columnIndex, cal);
        }

        @Override
        public Timestamp getTimestamp(String columnLabel, Calendar cal) throws SQLException {
            return delegate.getTimestamp(columnLabel, cal);
        }

        @Override
        public URL getURL(int columnIndex) throws SQLException {
            return delegate.getURL(columnIndex);
        }

        @Override
        public URL getURL(String columnLabel) throws SQLException {
            return delegate.getURL(columnLabel);
        }

        @Override
        public void updateRef(int columnIndex, Ref x) throws SQLException {
            delegate.updateRef(columnIndex, x);
        }

        @Override
        public void updateRef(String columnLabel, Ref x) throws SQLException {
            delegate.updateRef(columnLabel, x);
        }

        @Override
        public void updateBlob(int columnIndex, Blob x) throws SQLException {
            delegate.updateBlob(columnIndex, x);
        }

        @Override
        public void updateBlob(String columnLabel, Blob x) throws SQLException {
            delegate.updateBlob(columnLabel, x);
        }

        @Override
        public void updateClob(int columnIndex, Clob x) throws SQLException {
            delegate.updateClob(columnIndex, x);
        }

        @Override
        public void updateClob(String columnLabel, Clob x) throws SQLException {
            delegate.updateClob(columnLabel, x);
        }

        @Override
        public void updateArray(int columnIndex, Array x) throws SQLException {
            delegate.updateArray(columnIndex, x);
        }

        @Override
        public void updateArray(String columnLabel, Array x) throws SQLException {
            delegate.updateArray(columnLabel, x);
        }

        @Override
        public RowId getRowId(int columnIndex) throws SQLException {
            return delegate.getRowId(columnIndex);
        }

        @Override
        public RowId getRowId(String columnLabel) throws SQLException {
            return delegate.getRowId(columnLabel);
        }

        @Override
        public void updateRowId(int columnIndex, RowId x) throws SQLException {
            delegate.updateRowId(columnIndex, x);
        }

        @Override
        public void updateRowId(String columnLabel, RowId x) throws SQLException {
            delegate.updateRowId(columnLabel, x);
        }

        @Override
        public int getHoldability() throws SQLException {
            return delegate.getHoldability();
        }

        @Override
        public boolean isClosed() throws SQLException {
            return activity.isRetired() || delegate.isClosed();
        }

        @Override
        public void updateNString(int columnIndex, String nString) throws SQLException {
            delegate.updateNString(columnIndex, nString);
        }

        @Override
        public void updateNString(String columnLabel, String nString) throws SQLException {
            delegate.updateNString(columnLabel, nString);
        }

        @Override
        public void updateNClob(int columnIndex, NClob nClob) throws SQLException {
            delegate.updateNClob(columnIndex, nClob);
        }

        @Override
        public void updateNClob(String columnLabel, NClob nClob) throws SQLException {
            delegate.updateNClob(columnLabel, nClob);
        }

        @Override
        public NClob getNClob(int columnIndex) throws SQLException {
            return delegate.getNClob(columnIndex);
        }

        @Override
        public NClob getNClob(String columnLabel) throws SQLException {
            return delegate.getNClob(columnLabel);
        }

        @Override
        public SQLXML getSQLXML(int columnIndex) throws SQLException {
            return delegate.getSQLXML(columnIndex);
        }

        @Override
        public SQLXML getSQLXML(String columnLabel) throws SQLException {
            return delegate.getSQLXML(columnLabel);
        }

        @Override
        public void updateSQLXML(int columnIndex, SQLXML xmlObject) throws SQLException {
            delegate.updateSQLXML(columnIndex, xmlObject);
        }

        @Override
        public void updateSQLXML(String columnLabel, SQLXML xmlObject) throws SQLException {
            delegate.updateSQLXML(columnLabel, xmlObject);
        }

        @Override
        public String getNString(int columnIndex) throws SQLException {
            return delegate.getNString(columnIndex);
        }

        @Override
        public String getNString(String columnLabel) throws SQLException {
            return delegate.getNString(columnLabel);
        }

        @Override
        public Reader getNCharacterStream(int columnIndex) throws SQLException {
            return delegate.getNCharacterStream(columnIndex);
        }

        @Override
        public Reader getNCharacterStream(String columnLabel) throws SQLException {
            return delegate.getNCharacterStream(columnLabel);
        }

        @Override
        public void updateNCharacterStream(int columnIndex, Reader x, long length) throws SQLException {
            delegate.updateNCharacterStream(columnIndex, x, length);
        }

        @Override
        public void updateNCharacterStream(String columnLabel, Reader reader, long length) throws SQLException {
            delegate.updateNCharacterStream(columnLabel, reader, length);
        }

        @Override
        public void updateAsciiStream(int columnIndex, InputStream x, long length) throws SQLException {
            delegate.updateAsciiStream(columnIndex, x, length);
        }

        @Override
        public void updateBinaryStream(int columnIndex, InputStream x, long length) throws SQLException {
            delegate.updateBinaryStream(columnIndex, x, length);
        }

        @Override
        public void updateCharacterStream(int columnIndex, Reader x, long length) throws SQLException {
            delegate.updateCharacterStream(columnIndex, x, length);
        }

        @Override
        public void updateAsciiStream(String columnLabel, InputStream x, long length) throws SQLException {
            delegate.updateAsciiStream(columnLabel, x, length);
        }

        @Override
        public void updateBinaryStream(String columnLabel, InputStream x, long length) throws SQLException {
            delegate.updateBinaryStream(columnLabel, x, length);
        }

        @Override
        public void updateCharacterStream(String columnLabel, Reader reader, long length) throws SQLException {
            delegate.updateCharacterStream(columnLabel, reader, length);
        }

        @Override
        public void updateBlob(int columnIndex, InputStream inputStream, long length) throws SQLException {
            delegate.updateBlob(columnIndex, inputStream, length);
        }

        @Override
        public void updateBlob(String columnLabel, InputStream inputStream, long length) throws SQLException {
            delegate.updateBlob(columnLabel, inputStream, length);
        }

        @Override
        public void updateClob(int columnIndex, Reader reader, long length) throws SQLException {
            delegate.updateClob(columnIndex, reader, length);
        }

        @Override
        public void updateClob(String columnLabel, Reader reader, long length) throws SQLException {
            delegate.updateClob(columnLabel, reader, length);
        }

        @Override
        public void updateNClob(int columnIndex, Reader reader, long length) throws SQLException {
            delegate.updateNClob(columnIndex, reader, length);
        }

        @Override
        public void updateNClob(String columnLabel, Reader reader, long length) throws SQLException {
            delegate.updateNClob(columnLabel, reader, length);
        }

        @Override
        public void updateNCharacterStream(int columnIndex, Reader x) throws SQLException {
            delegate.updateNCharacterStream(columnIndex, x);
        }

        @Override
        public void updateNCharacterStream(String columnLabel, Reader reader) throws SQLException {
            delegate.updateNCharacterStream(columnLabel, reader);
        }

        @Override
        public void updateAsciiStream(int columnIndex, InputStream x) throws SQLException {
            delegate.updateAsciiStream(columnIndex, x);
        }

        @Override
        public void updateBinaryStream(int columnIndex, InputStream x) throws SQLException {
            delegate.updateBinaryStream(columnIndex, x);
        }

        @Override
        public void updateCharacterStream(int columnIndex, Reader x) throws SQLException {
            delegate.updateCharacterStream(columnIndex, x);
        }

        @Override
        public void updateAsciiStream(String columnLabel, InputStream x) throws SQLException {
            delegate.updateAsciiStream(columnLabel, x);
        }

        @Override
        public void updateBinaryStream(String columnLabel, InputStream x) throws SQLException {
            delegate.updateBinaryStream(columnLabel, x);
        }

        @Override
        public void updateCharacterStream(String columnLabel, Reader reader) throws SQLException {
            delegate.updateCharacterStream(columnLabel, reader);
        }

        @Override
        public void updateBlob(int columnIndex, InputStream inputStream) throws SQLException {
            delegate.updateBlob(columnIndex, inputStream);
        }

        @Override
        public void updateBlob(String columnLabel, InputStream inputStream) throws SQLException {
            delegate.updateBlob(columnLabel, inputStream);
        }

        @Override
        public void updateClob(int columnIndex, Reader reader) throws SQLException {
            delegate.updateClob(columnIndex, reader);
        }

        @Override
        public void updateClob(String columnLabel, Reader reader) throws SQLException {
            delegate.updateClob(columnLabel, reader);
        }

        @Override
        public void updateNClob(int columnIndex, Reader reader) throws SQLException {
            delegate.updateNClob(columnIndex, reader);
        }

        @Override
        public void updateNClob(String columnLabel, Reader reader) throws SQLException {
            delegate.updateNClob(columnLabel, reader);
        }

        @Override
        public <T> T getObject(int columnIndex, Class<T> type) throws SQLException {
            return delegate.getObject(columnIndex, type);
        }

        @Override
        public <T> T getObject(String columnLabel, Class<T> type) throws SQLException {
            return delegate.getObject(columnLabel, type);
        }

        @Override
        public void updateObject(int columnIndex, Object x, SQLType targetSqlType, int scaleOrLength)
                throws SQLException {
            delegate.updateObject(columnIndex, x, targetSqlType, scaleOrLength);
        }

        @Override
        public void updateObject(String columnLabel, Object x, SQLType targetSqlType, int scaleOrLength)
                throws SQLException {
            delegate.updateObject(columnLabel, x, targetSqlType, scaleOrLength);
        }

        @Override
        public void updateObject(int columnIndex, Object x, SQLType targetSqlType) throws SQLException {
            delegate.updateObject(columnIndex, x, targetSqlType);
        }

        @Override
        public void updateObject(String columnLabel, Object x, SQLType targetSqlType) throws SQLException {
            delegate.updateObject(columnLabel, x, targetSqlType);
        }

        @Override
        public <T> T unwrap(Class<T> iface) throws SQLException {
            if (iface.isInstance(this)) {
                return iface.cast(this);
            }
            return activity.run(() -> delegate.unwrap(iface));
        }

        @Override
        public boolean isWrapperFor(Class<?> iface) throws SQLException {
            return iface.isInstance(this) || activity.run(() -> delegate.isWrapperFor(iface));
        }
    }
}
