/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 *
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */

package io.github.carlos_emr.carlos.db;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.concurrent.atomic.AtomicBoolean;

import javax.sql.DataSource;

import org.springframework.jdbc.datasource.DataSourceUtils;

/**
 * A {@link ResultSet} wrapper that ensures the parent {@link Statement} is closed
 * when {@link ResultSet#close()} is called on the result set.
 *
 * <p>{@link LegacyJdbcQuery} creates a {@code Statement} or {@code PreparedStatement},
 * executes it and returns only the {@link ResultSet} to the caller. Because the
 * caller has no reference to the underlying statement it can never close it, which
 * causes a resource (cursor/memory) leak on every call.
 *
 * <p>This class wraps the {@link ResultSet} via a JDK dynamic proxy so that all
 * method calls are forwarded transparently to the real result set. The only
 * behaviour that is changed is {@code close()}: it closes the result set first
 * and then closes the parent statement in a {@code finally} block, guaranteeing
 * that the statement is always released even if closing the result set throws.
 *
 * <p>Usage (inside {@link LegacyJdbcQuery}):
 * <pre>
 *     ResultSet rs = stmt.executeQuery(sql);
 *     return StatementClosingResultSet.wrap(rs, stmt);
 * </pre>
 *
 * <p>Callers need make no changes — the existing {@code rs.close()} already
 * correctly closes both the result set and the statement once this wrapper is
 * in place.
 *
 * @since 2026-04-07
 * @see LegacyJdbcQuery
 */
final class StatementClosingResultSet implements InvocationHandler {

    private final ResultSet delegate;
    private final Statement statement;
    private final Connection connection;
    private final DataSource dataSource;
    private final AtomicBoolean released;

    private StatementClosingResultSet(ResultSet delegate, Statement statement) {
        this(delegate, statement, null, null);
    }

    private StatementClosingResultSet(ResultSet delegate, Statement statement, Connection connection, DataSource dataSource) {
        if (connection == null && dataSource != null) {
            throw new IllegalArgumentException("A managed DataSource needs its Connection");
        }
        this.delegate = delegate;
        this.statement = statement;
        this.connection = connection;
        this.dataSource = dataSource;
        this.released = new AtomicBoolean(false);
    }

    /**
     * Wraps {@code rs} so that closing the returned {@link ResultSet} also closes
     * the parent {@code stmt}.
     *
     * @param rs   the real {@link ResultSet} to delegate all method calls to; must not be null
     * @param stmt the {@link Statement} that produced {@code rs}; closed after
     *             {@code rs} on {@link ResultSet#close()}; must not be null
     * @return a proxy {@link ResultSet} that forwards all calls to {@code rs}
     *         and additionally closes {@code stmt} when {@code close()} is called
     * @throws IllegalArgumentException if either {@code rs} or {@code stmt} is null
     */
    static ResultSet wrap(ResultSet rs, Statement stmt) {
        if (rs == null) {
            throw new IllegalArgumentException("ResultSet must not be null");
        }
        if (stmt == null) {
            throw new IllegalArgumentException("Statement must not be null");
        }
        return (ResultSet) Proxy.newProxyInstance(
            rs.getClass().getClassLoader(),
            new Class<?>[] { ResultSet.class },
            new StatementClosingResultSet(rs, stmt)
        );
    }

    /** Own an independent report session. Close failures abort it and must reach the caller. */
    static ResultSet wrapReport(ResultSet rs, Statement stmt, Connection connection) {
        return (ResultSet) Proxy.newProxyInstance(rs.getClass().getClassLoader(), new Class<?>[]{ResultSet.class},
                new StatementClosingResultSet(rs, stmt, connection, null));
    }

    static ResultSet wrap(ResultSet rs, Statement stmt, Connection connection, DataSource dataSource) {
        if (rs == null) {
            throw new IllegalArgumentException("ResultSet must not be null");
        }
        if (stmt == null) {
            throw new IllegalArgumentException("Statement must not be null");
        }
        if (connection == null) {
            throw new IllegalArgumentException("Connection must not be null");
        }
        if (dataSource == null) {
            throw new IllegalArgumentException("DataSource must not be null");
        }
        return (ResultSet) Proxy.newProxyInstance(
            rs.getClass().getClassLoader(),
            new Class<?>[] { ResultSet.class },
            new StatementClosingResultSet(rs, stmt, connection, dataSource)
        );
    }

    /**
     * Intercepts all {@link ResultSet} method calls.
     *
     * <p>For {@code close()}: closes the delegate result set and then the parent
     * statement. If both operations throw, the statement's exception is attached
     * as a {@linkplain Throwable#addSuppressed suppressed exception} on the
     * result-set exception so no information is lost.
     * <p>For all other methods: forwards the call directly to the delegate.
     */
    @Override
    public Object invoke(Object proxy, Method method, Object[] args) throws Throwable {
        if ("close".equals(method.getName())) {
            return close(proxy);
        }
        try {
            return method.invoke(delegate, args);
        } catch (InvocationTargetException e) {
            // Unwrap so callers see the real SQLException, not a reflection wrapper
            throw e.getCause();
        }
    }

    private Object close(Object proxy) throws SQLException {
        if (!released.compareAndSet(false, true)) {
            return null;
        }

        Connection report = dataSource == null ? connection : null;
        try (report) {
            closeCursor(report);
        } finally {
            releaseConnection(proxy);
        }
        return null;
    }

    private void closeCursor(Connection report) throws SQLException {
        try {
            Exception closeFailure = closeDelegate();
            closeStatement(closeFailure);
            if (closeFailure != null) {
                rethrowCloseFailure(closeFailure);
            }
        } catch (SQLException | RuntimeException failure) {
            if (report != null) {
                abort(report, failure);
            }
            throw failure;
        }
    }

    /** A healthy report session can serve the next query. One that could not end its cursor must not. */
    private static void abort(Connection report, Exception failure) {
        try {
            report.abort(Runnable::run);
        } catch (SQLException | RuntimeException abortFailure) {
            if (abortFailure != failure) {
                failure.addSuppressed(abortFailure);
            }
        }
    }

    private Exception closeDelegate() {
        try {
            delegate.close();
            return null;
        } catch (SQLException | RuntimeException e) {
            return e;
        }
    }

    private void closeStatement(Exception resultSetFailure) throws SQLException {
        try {
            statement.close();
        } catch (SQLException | RuntimeException statementFailure) {
            if (resultSetFailure == null) {
                rethrowCloseFailure(statementFailure);
                return;
            }
            resultSetFailure.addSuppressed(statementFailure);
        }
    }

    private static void rethrowCloseFailure(Exception failure) throws SQLException {
        if (failure instanceof SQLException sqlException) {
            throw sqlException;
        }
        if (failure instanceof RuntimeException runtimeException) {
            throw runtimeException;
        }
    }

    private void releaseConnection(Object proxy) {
        // connection/dataSource are null for the legacy wrap(rs, stmt) factory,
        // where there is no Spring-managed connection to release.
        if (connection != null && dataSource != null) {
            DataSourceUtils.releaseConnection(connection, dataSource);
        }
        LegacyJdbcQuery.unregisterThreadResource((AutoCloseable) proxy);
    }
}
