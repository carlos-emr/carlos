/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.db;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.SQLTimeoutException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.CarlosDataSource;

/** Keeps connection interruption armed while Connector/J consumes a streaming result. */
final class ReportQueryDeadline implements AutoCloseable {
    private final Connection connection;
    private final long deadlineNanos;
    private final CompletableFuture<Void> cancellation = new CompletableFuture<>();
    private CompletableFuture<Boolean> aborted;
    private boolean closed;
    private volatile boolean expired;

    ReportQueryDeadline(Connection connection, long deadlineNanos) throws SQLTimeoutException {
        this.connection = connection;
        this.deadlineNanos = deadlineNanos;
        long remainingNanos = deadlineNanos - System.nanoTime();
        if (remainingNanos <= 0) {
            throw new SQLTimeoutException("Report query deadline exceeded");
        }
        // The shared timer only dispatches work; driver calls run on a virtual thread.
        cancellation.orTimeout(remainingNanos, TimeUnit.NANOSECONDS).exceptionallyAsync(failure -> {
            expire();
            return null;
        }, Thread::startVirtualThread);
    }

    private synchronized void expire() {
        if (!closed) {
            expired = true;
            abort();
        }
    }

    private void abort() {
        if (aborted == null) {
            // The asynchronous cleanup owns this lease until abort and cursor close finish.
            // Request cleanup must not return it to the pool while the old abort is running.
            CarlosDataSource.detachFromRequestCleanup(connection);
            aborted = CompletableFuture.supplyAsync(() -> {
                try {
                    // Connector/J Statement.cancel() is a no-op after executeQuery().
                    // abort closes its socket without waiting for the streaming read lock.
                    connection.abort(Runnable::run);
                    return true;
                } catch (SQLException | RuntimeException e) {
                    MiscUtils.getLogger().warn("Could not abort report connection ({})", e.getClass().getSimpleName());
                    return false;
                }
            }, Thread::startVirtualThread);
        }
    }

    boolean isExpired() {
        if (!expired && deadlineNanos - System.nanoTime() <= 0) expire();
        return expired;
    }

    /** Finish a Jasper fill or CSV read. A late successful return must not publish output. */
    void finishReport() throws SQLException {
        CompletableFuture<Boolean> pending;
        synchronized (this) {
            isExpired();
            pending = stop(false);
        }
        if (pending == null) {
            connection.close();
            // stop() has disarmed the timer. Check the clock again before publishing a late result.
            if (deadlineNanos - System.nanoTime() <= 0) throw new SQLTimeoutException("Report query deadline exceeded");
            return;
        }
        pending.whenCompleteAsync((ignored, failure) -> {
            try {
                connection.close();
            } catch (SQLException | RuntimeException e) {
                MiscUtils.getLogger().warn("Report close failed ({})", e.getClass().getSimpleName());
            }
        }, Thread::startVirtualThread);
        throw new SQLTimeoutException("Report query deadline exceeded");
    }

    private synchronized CompletableFuture<Boolean> stop(boolean discard) {
        if (!closed && discard) {
            abort();
        }
        close();
        return aborted;
    }

    /** Aborts failed execution before releasing its JDBC resources, without blocking the request. */
    void discard(Runnable cleanup) {
        stop(true).whenCompleteAsync((ignored, failure) -> {
            if (failure != null) {
                Throwable cause = failure instanceof java.util.concurrent.CompletionException && failure.getCause() != null
                        ? failure.getCause() : failure;
                MiscUtils.getLogger().warn("Report connection abort failed ({})", cause.getClass().getSimpleName());
            }
            cleanup.run();
        }, Thread::startVirtualThread);
    }

    /** Transfers ownership of the cursor and its cancellation timer to the returned cursor. */
    static ResultSet wrap(ResultSet owned, ReportQueryDeadline deadline) {
        AtomicBoolean released = new AtomicBoolean();
        AtomicBoolean exhausted = new AtomicBoolean();
        return (ResultSet) Proxy.newProxyInstance(ResultSet.class.getClassLoader(), new Class<?>[]{ResultSet.class},
                (proxy, method, args) -> {
                    if ("close".equals(method.getName())) {
                        if (!released.compareAndSet(false, true)) {
                            return null;
                        }
                        try {
                            closeOwned(owned, deadline, exhausted.get());
                            return null;
                        } finally {
                            LegacyJdbcQuery.unregisterThreadResource((AutoCloseable) proxy);
                        }
                    }
                    try {
                        return invokeOwned(owned, deadline, exhausted, method, args);
                    } catch (InvocationTargetException e) {
                        if (deadline.isExpired() && e.getCause() instanceof SQLException) {
                            throw new SQLTimeoutException("Report query deadline exceeded", e.getCause());
                        }
                        throw e.getCause();
                    }
                });
    }

    private static void closeOwned(ResultSet owned, ReportQueryDeadline deadline, boolean exhausted)
            throws SQLException {
        CompletableFuture<Boolean> abort = deadline.stop(!exhausted);
        if (abort == null) {
            owned.close();
        } else {
            // Never drain unread rows or return the connection to its pool before abort
            // finishes. Slow driver cleanup cannot stall the report refusal response.
            abort.whenCompleteAsync(
                    (abortSucceeded, failure) -> closeAborted(owned, Boolean.TRUE.equals(abortSucceeded) && failure == null),
                    Thread::startVirtualThread);
        }
    }

    private static void closeAborted(ResultSet owned, boolean abortSucceeded) {
        try {
            owned.close();
        } catch (SQLException | RuntimeException e) {
            // Connector/J can still try to read unread packets while closing the cursor after an abort.
            if (abortSucceeded && e instanceof SQLException sqlException && sqlException.getSQLState() != null
                    && sqlException.getSQLState().startsWith("08")) {
                MiscUtils.getLogger().debug("Could not close aborted report resources ({})", e.getClass().getSimpleName());
            } else {
                MiscUtils.getLogger().warn("Could not close aborted report resources ({})", e.getClass().getSimpleName());
            }
        }
    }

    private static Object invokeOwned(ResultSet owned, ReportQueryDeadline deadline, AtomicBoolean exhausted,
            Method method, Object[] args) throws ReflectiveOperationException, SQLTimeoutException {
        if (deadline.isExpired()) {
            throw new SQLTimeoutException("Report query deadline exceeded");
        }
        Object result = method.invoke(owned, args);
        if ("next".equals(method.getName()) && Boolean.FALSE.equals(result)) {
            exhausted.set(true);
        }
        if (deadline.isExpired()) {
            throw new SQLTimeoutException("Report query deadline exceeded");
        }
        return result;
    }

    @Override
    public synchronized void close() {
        closed = true;
        // Completing the future removes its pending JDK timeout task.
        cancellation.complete(null);
    }
}
