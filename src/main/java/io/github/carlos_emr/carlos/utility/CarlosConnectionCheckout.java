/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.utility;

import com.zaxxer.hikari.HikariDataSource;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.SQLTimeoutException;
import java.sql.SQLTransientConnectionException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import javax.sql.DataSource;

/**
 * One deadline for pool startup, acquisition and any extra validation retries.
 * Warm non-validated borrows stay on the caller thread with Hikari's live wait
 * budget, bounding only aged-idle validation off-thread so the pool's thread-local
 * bag cache stays intact. Only the caller registers a lease; late connections are
 * returned or evicted off the caller thread after timeout or interruption.
 */
final class CarlosConnectionCheckout {
    static final String SQL_STATE_CONNECTION_FAILURE = "08006";
    static final String DEADLINE_EXCEEDED = "JDBC checkout deadline exceeded";

    private final Semaphore startup = new Semaphore(1);

    Connection borrow(CarlosDataSource owner, long maxWaitMillis, boolean validate, int validationSeconds)
            throws SQLException {
        boolean ordinaryBorrow = !validate && owner.isPoolInitialized();
        long budget = CarlosHikariPoolBridge.normalizeConnectionTimeout(maxWaitMillis);
        long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(budget);
        if (ordinaryBorrow
                && owner.createDataSource() instanceof HikariDataSource hikari
                && hikari.getExceptionOverride() instanceof CarlosHikariPoolBridge.ReturnPolicy policy) {
            return policy.borrowWarm(owner, hikari, budget, deadline);
        }
        var result = new CompletableFuture<Connection>();
        Thread worker = Thread.startVirtualThread(() -> {
            try {
                Connection candidate = acquire(owner, deadline, validate, validationSeconds, ordinaryBorrow);
                if (!result.complete(candidate)) {
                    // Cancellation may interrupt this worker even after complete() loses
                    // the race. Keep interrupt-sensitive driver cleanup off that worker.
                    Thread.startVirtualThread(() -> owner.returnOrEvict(candidate));
                }
            } catch (Throwable failure) {
                result.completeExceptionally(failure);
            }
        });
        return await(owner, result, worker, deadline, ordinaryBorrow);
    }

    static Connection await(CarlosDataSource owner, CompletableFuture<Connection> result, Thread worker,
                            long deadline, boolean ordinaryBorrow) throws SQLException {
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
            throw expired(ordinaryBorrow, timeout);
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

    private static SQLException expired(boolean ordinaryBorrow, Exception cause) {
        // The timeout contract must not depend on which side notices expiry first.
        return ordinaryBorrow
                ? new SQLTransientConnectionException(DEADLINE_EXCEEDED, SQL_STATE_CONNECTION_FAILURE, cause)
                : new SQLTimeoutException(DEADLINE_EXCEEDED, SQL_STATE_CONNECTION_FAILURE, cause);
    }

    private DataSource pool(CarlosDataSource owner, long deadline) throws SQLException {
        if (owner.isPoolInitialized()) return owner.createDataSource();

        // Only one worker may enter synchronized pool startup. All the others
        // can leave on timeout even if that driver never responds to interruption.
        try {
            if (!startup.tryAcquire(deadline - System.nanoTime(), TimeUnit.NANOSECONDS)) {
                throw expired(false, null);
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

    private Connection acquire(CarlosDataSource owner, long deadline, boolean validate, int validationSeconds,
                               boolean ordinaryBorrow) throws SQLException {
        DataSource source = pool(owner, deadline);
        // A driver may ignore interruption during startup. Do not take a slot for
        // a caller that has already left, even when the pool eventually opens.
        if (System.nanoTime() - deadline >= 0L || Thread.currentThread().isInterrupted()) {
            throw expired(ordinaryBorrow, null);
        }
        if (!validate) {
            return source.getConnection();
        }
        int maxAttempts = Math.max(2, owner.getMaxTotal() + 1);
        SQLException failure = null;
        for (int attempt = 0; attempt < maxAttempts && System.nanoTime() - deadline < 0L; attempt++) {
            Connection candidate = source.getConnection();
            boolean valid = false;
            try {
                if (candidate.isValid(validationSeconds)) {
                    valid = true;
                    return candidate;
                }
                failure = new SQLException("JDBC connection failed checkout validation", SQL_STATE_CONNECTION_FAILURE);
            } catch (SQLException invalid) {
                failure = invalid;
            } catch (RuntimeException invalid) {
                failure = new SQLException("JDBC checkout validation failed", SQL_STATE_CONNECTION_FAILURE, invalid);
            } finally {
                if (!valid) {
                    owner.evictOrClose(candidate, failure);
                }
            }
            if (owner.isClosed() || Thread.currentThread().isInterrupted()) {
                break;
            }
        }
        throw failure != null ? failure : expired(false, null);
    }
}
