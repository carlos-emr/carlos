/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.demographic.cds.jdbc;

import java.io.IOException;
import java.sql.SQLException;
import java.sql.SQLNonTransientConnectionException;
import java.sql.SQLRecoverableException;
import java.sql.SQLTimeoutException;
import java.sql.SQLTransactionRollbackException;
import java.sql.SQLTransientConnectionException;
import java.util.ArrayDeque;
import java.util.Collections;
import java.util.IdentityHashMap;
import org.hibernate.exception.JDBCConnectionException;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.transaction.TransactionTimedOutException;

/** Shared import and export classification for statement and transaction retries. */
public final class CdsStatementTimeouts {
    private static final int ER_LOCK_WAIT_TIMEOUT = 1205;
    private static final int ER_LOCK_DEADLOCK = 1213;
    private static final int ER_QUERY_INTERRUPTED = 1317;
    private static final int ER_CONNECTION_KILLED = 1927;
    private static final int ER_STATEMENT_TIMEOUT = 1969;
    private static final String BINARY_READ_TIMEOUT_MESSAGE = "CDS_BINARY_READ_TIMEOUT";

    private record Node(Throwable throwable, boolean fromBinaryReadTimeout) {}

    private CdsStatementTimeouts() {}

    /** A connection or transaction failure anywhere in the driver chain rules out a retry. */
    public static boolean expired(Throwable failure) {
        return retryable(failure, false, false);
    }

    /** A rolled-back export write may also restart after lock contention, before commit only. */
    public static boolean retryableWrite(Throwable failure, boolean serverTimeout) {
        return retryable(failure, true, serverTimeout);
    }

    private static boolean retryable(Throwable failure, boolean wholeTransaction, boolean serverTimeout) {
        if (failure == null) return false;
        var primaryPending = new ArrayDeque<Node>();
        var suppressedPending = new ArrayDeque<Throwable>();
        var seen = Collections.newSetFromMap(new IdentityHashMap<Throwable, Boolean>());
        primaryPending.add(new Node(failure, false));
        // A server timeout counter is evidence for a retry, subject to the same connection checks.
        boolean retry = serverTimeout;
        while (!primaryPending.isEmpty() || !suppressedPending.isEmpty()) {
            boolean fromSuppressed = primaryPending.isEmpty();
            Throwable cause;
            boolean fromBinaryReadTimeout;
            if (!fromSuppressed) {
                Node node = primaryPending.remove();
                cause = node.throwable();
                fromBinaryReadTimeout = node.fromBinaryReadTimeout();
            } else {
                cause = suppressedPending.remove();
                fromBinaryReadTimeout = false;
            }
            if (!seen.add(cause)) continue;
            if (isConnectionOrTransactionFailure(cause)) return false;
            boolean isBinaryReadTimeout = false;
            if (cause instanceof SQLException sql) {
                String state = sql.getSQLState();
                if (state != null && state.startsWith("08")) return false;
                if (sql.getErrorCode() == ER_CONNECTION_KILLED) return false;
                if (sql.getErrorCode() == ER_QUERY_INTERRUPTED && !fromBinaryReadTimeout) return false;
                isBinaryReadTimeout = !fromSuppressed
                        && sql instanceof SQLTimeoutException
                        && BINARY_READ_TIMEOUT_MESSAGE.equals(sql.getMessage());
                if (sql.getErrorCode() == ER_LOCK_WAIT_TIMEOUT
                        || sql.getErrorCode() == ER_LOCK_DEADLOCK
                        || "40001".equals(state)) {
                    if (!wholeTransaction) return false;
                    if (!fromSuppressed) retry = true;
                } else if (sql instanceof SQLTransactionRollbackException
                        || (state != null && state.startsWith("40"))) {
                    return false;
                } else if (!fromSuppressed
                        && (sql instanceof SQLTimeoutException || sql.getErrorCode() == ER_STATEMENT_TIMEOUT)) {
                    retry = true;
                }
                if (sql.getNextException() != null) {
                    if (fromSuppressed) suppressedPending.add(sql.getNextException());
                    else primaryPending.add(new Node(sql.getNextException(), false));
                }
            }
            if (cause.getCause() != null) {
                if (fromSuppressed) suppressedPending.add(cause.getCause());
                else primaryPending.add(new Node(cause.getCause(), isBinaryReadTimeout));
            }
            Collections.addAll(suppressedPending, cause.getSuppressed());
        }
        return retry;
    }

    private static boolean isConnectionOrTransactionFailure(Throwable cause) {
        return cause instanceof TransactionTimedOutException
                || cause instanceof CannotCreateTransactionException
                || cause instanceof DataAccessResourceFailureException
                || cause instanceof JDBCConnectionException
                || cause instanceof SQLNonTransientConnectionException
                || cause instanceof SQLTransientConnectionException
                || cause instanceof SQLRecoverableException
                || cause instanceof IOException;
    }
}
