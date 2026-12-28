/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.utility;

import com.zaxxer.hikari.HikariDataSource;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.SQLTransientConnectionException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import javax.sql.DataSource;

/**
 * One deadline for pool startup, acquisition and any extra validation retries.
 * Warm web borrows stay on the caller thread for Hikari's thread-local cache
 * and leak traces. The bridge bounds aged validation and inline discards.
 * Only the caller registers a lease. Late connections are
 * returned or evicted off the caller thread after timeout or interruption.
 */
final class CarlosConnectionCheckout {
    static final String SQL_STATE_CONNECTION_FAILURE = "08006";
    static final String DEADLINE_EXCEEDED = "JDBC checkout deadline exceeded";

    private final Semaphore startup = new Semaphore(1);

    // Only a known wait or validation timeout should increment the caller's
    // counter. A driver can also throw SQLTransientConnectionException immediately.
    static final class CheckoutTimeout extends SQLTransientConnectionException {
        private static final long serialVersionUID = 1L;
        final SQLTransientConnectionException failure;

        CheckoutTimeout(String message, Exception cause) {
            super(message, SQL_STATE_CONNECTION_FAILURE, cause);
            failure = this;
        }

        CheckoutTimeout(SQLTransientConnectionException poolWait) {
            super(poolWait);
            // Preserve Hikari's SQL state, vendor code and chained exceptions.
            failure = poolWait;
        }
    }

    Connection borrow(CarlosDataSource owner, long maxWaitMillis, boolean validate, int validationSeconds)
            throws SQLException {
        long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(maxWaitMillis);
        if (!validate && owner.isPoolInitialized()
                && owner.createDataSource() instanceof HikariDataSource hikari
                && hikari.getExceptionOverride() instanceof CarlosHikariPoolBridge.ReturnPolicy) {
            return borrowFrom(owner, hikari, deadline);
        }
        var result = new CompletableFuture<Connection>();
        Thread worker = Thread.startVirtualThread(() -> {
            try {
                Connection candidate = acquire(owner, deadline, validate, validationSeconds);
                if (!result.complete(candidate)) {
                    // Cancellation may interrupt this worker even after complete() loses
                    // the race. Keep interrupt-sensitive driver cleanup off that worker.
                    Thread.startVirtualThread(() -> owner.returnOrEvict(candidate));
                }
            } catch (Throwable failure) {
                result.completeExceptionally(failure);
            }
        });
        return await(owner, result, worker, deadline);
    }

    static Connection await(CarlosDataSource owner, CompletableFuture<Connection> result, Thread worker,
                            long deadline) throws SQLException {
        try {
            Connection candidate = result.get(deadline - System.nanoTime(), TimeUnit.NANOSECONDS);
            // Completion can win the race with a timed wait after the deadline.
            if (System.nanoTime() - deadline >= 0L) throw new TimeoutException();
            return candidate;
        } catch (InterruptedException | TimeoutException timeout) {
            if (!result.cancel(false)) {
                // A completed future would otherwise run driver cleanup on the waiting caller.
                result.thenAcceptAsync(owner::returnOrEvict, Thread::startVirtualThread);
            }
            worker.interrupt();
            if (timeout instanceof InterruptedException) {
                Thread.currentThread().interrupt();
                throw new SQLException("Interrupted during JDBC checkout", SQL_STATE_CONNECTION_FAILURE, timeout);
            }
            throw expired(timeout);
        } catch (ExecutionException failure) {
            throw unwrapExecutionFailure(failure.getCause(), "JDBC checkout failed");
        }
    }

    static SQLException unwrapExecutionFailure(Throwable cause, String message) {
        return switch (cause) {
            case SQLException sql -> sql;
            case RuntimeException runtime -> throw runtime;
            case Error error -> throw error;
            default -> new SQLException(message, cause);
        };
    }

    private static SQLTransientConnectionException expired(Exception cause) {
        // CDS retries statement timeouts. No statement has been sent at checkout.
        return new CheckoutTimeout(DEADLINE_EXCEEDED, cause);
    }

    private static Connection borrowFrom(CarlosDataSource owner, DataSource source, long deadline)
            throws SQLException {
        // Startup and previous validation attempts share the same budget. A driver
        // may have ignored interruption while the caller was leaving.
        if (System.nanoTime() - deadline >= 0L) {
            throw expired(null);
        }
        if (Thread.currentThread().isInterrupted()) {
            throw new SQLException("Interrupted during JDBC checkout", SQL_STATE_CONNECTION_FAILURE,
                    new InterruptedException());
        }
        if (source instanceof HikariDataSource hikari
                && hikari.getExceptionOverride() instanceof CarlosHikariPoolBridge.ReturnPolicy policy) {
            try {
                return policy.borrowWarm(owner, hikari, deadline);
            } catch (SQLTransientConnectionException poolWait) {
                // Hikari reports slot exhaustion here. Driver validation during
                // the extra ping below is outside this boundary.
                throw new CheckoutTimeout(poolWait);
            }
        }
        return source.getConnection();
    }

    private DataSource pool(CarlosDataSource owner, long deadline) throws SQLException {
        if (owner.isPoolInitialized()) return owner.createDataSource();

        // Only one worker may enter synchronized pool startup. All the others
        // can leave on timeout even if that driver never responds to interruption.
        try {
            if (!startup.tryAcquire(deadline - System.nanoTime(), TimeUnit.NANOSECONDS)) {
                throw expired(null);
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new SQLException("Interrupted during JDBC startup", SQL_STATE_CONNECTION_FAILURE, interrupted);
        }
        try {
            return owner.createDataSource();
        } finally {
            startup.release();
        }
    }

    private Connection acquire(CarlosDataSource owner, long deadline, boolean validate, int validationSeconds)
            throws SQLException {
        DataSource source = pool(owner, deadline);
        if (!validate) {
            return borrowFrom(owner, source, deadline);
        }
        int maxAttempts = Math.max(2, owner.getMaxTotal() + 1);
        SQLException failure = null;
        for (int attempt = 0; attempt < maxAttempts && System.nanoTime() - deadline < 0L; attempt++) {
            Connection candidate = borrowFrom(owner, source, deadline);
            boolean valid = false;
            try {
                long remaining = deadline - System.nanoTime();
                if (remaining <= 0L) {
                    throw expired(null);
                }
                int seconds = (int) Math.min(validationSeconds, Math.ceilDiv(remaining, TimeUnit.SECONDS.toNanos(1)));
                if (candidate.isValid(seconds)) {
                    valid = true;
                    return candidate;
                }
                failure = new SQLException("JDBC connection failed checkout validation", SQL_STATE_CONNECTION_FAILURE);
            } catch (java.sql.SQLTimeoutException timeout) {
                failure = new CheckoutTimeout("JDBC checkout validation timed out", timeout);
            } catch (SQLException invalid) {
                failure = invalid;
            } catch (RuntimeException invalid) {
                failure = new SQLException("JDBC checkout validation failed", SQL_STATE_CONNECTION_FAILURE, invalid);
            } finally {
                if (!valid) {
                    boolean interrupted = Thread.interrupted();
                    try {
                        owner.evictOrClose(candidate, failure);
                    } finally {
                        if (interrupted) Thread.currentThread().interrupt();
                    }
                }
            }
            if (owner.isClosed() || Thread.currentThread().isInterrupted()) {
                break;
            }
        }
        throw failure != null ? failure : expired(null);
    }
}
