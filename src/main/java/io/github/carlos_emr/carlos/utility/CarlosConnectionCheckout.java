/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.utility;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.SQLTimeoutException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import javax.sql.DataSource;

/**
 * One deadline for pool startup, acquisition and any extra validation retries.
 * Only the caller registers a lease. The worker discards a late connection
 * when the caller has timed out or been interrupted.
 */
final class CarlosConnectionCheckout {
    private static final String SQL_STATE_CONNECTION_FAILURE = "08006";

    private final Semaphore startup = new Semaphore(1);

    Connection borrow(CarlosDataSource owner, long maxWaitMillis, boolean validate, int validationSeconds)
            throws SQLException {
        // Hikari bounds ordinary pool waits. Only startup and additional checkout
        // validation can spend time outside that wait, so keep warm borrows direct.
        if (!validate && owner.isPoolInitialized()) {
            return owner.createDataSource().getConnection();
        }
        long budget = CarlosHikariPoolBridge.normalizeConnectionTimeout(maxWaitMillis);
        long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(budget);
        var result = new CompletableFuture<Connection>();
        Thread worker = Thread.startVirtualThread(() -> {
            try {
                Connection candidate = acquire(owner, deadline, validate, validationSeconds);
                if (!result.complete(candidate)) {
                    owner.evictOrClose(candidate, null);
                }
            } catch (Throwable failure) {
                result.completeExceptionally(failure);
            }
        });
        try {
            return result.get(deadline - System.nanoTime(), TimeUnit.NANOSECONDS);
        } catch (InterruptedException | TimeoutException timeout) {
            if (!result.cancel(false)) {
                result.thenAccept(connection -> owner.evictOrClose(connection, null));
            }
            worker.interrupt();
            if (timeout instanceof InterruptedException) {
                Thread.currentThread().interrupt();
                throw new SQLException("Interrupted during JDBC checkout", SQL_STATE_CONNECTION_FAILURE, timeout);
            }
            throw new SQLTimeoutException("JDBC checkout deadline exceeded", SQL_STATE_CONNECTION_FAILURE, timeout);
        } catch (ExecutionException failure) {
            throw switch (failure.getCause()) {
                case SQLException sql -> sql;
                case RuntimeException runtime -> throw runtime;
                case Error error -> throw error;
                default -> new SQLException("JDBC checkout failed", failure.getCause());
            };
        }
    }

    private static SQLTimeoutException expired() {
        return new SQLTimeoutException("JDBC checkout deadline exceeded", SQL_STATE_CONNECTION_FAILURE);
    }

    private DataSource pool(CarlosDataSource owner, long deadline) throws SQLException {
        if (owner.isPoolInitialized()) return owner.createDataSource();

        // Only one worker may enter synchronized pool startup. All the others
        // can leave on timeout even if that driver never responds to interruption.
        try {
            if (!startup.tryAcquire(deadline - System.nanoTime(), TimeUnit.NANOSECONDS)) {
                throw expired();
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
        // A driver may ignore interruption during startup. Do not take a slot for
        // a caller that has already left, even when the pool eventually opens.
        if (System.nanoTime() - deadline >= 0L || Thread.currentThread().isInterrupted()) {
            throw expired();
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
        throw failure != null ? failure : expired();
    }
}
