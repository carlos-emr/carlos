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
    private static final int ER_STATEMENT_TIMEOUT = 1969;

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
        var pending = new ArrayDeque<Throwable>();
        var seen = Collections.newSetFromMap(new IdentityHashMap<Throwable, Boolean>());
        pending.add(failure);
        // A server timeout counter is evidence for a retry, subject to the same connection checks.
        boolean retry = serverTimeout;
        while (!pending.isEmpty()) {
            Throwable cause = pending.remove();
            if (!seen.add(cause)) continue;
            if (cause instanceof TransactionTimedOutException
                    || cause instanceof CannotCreateTransactionException
                    || cause instanceof DataAccessResourceFailureException
                    || cause instanceof JDBCConnectionException
                    || cause instanceof SQLNonTransientConnectionException
                    || cause instanceof SQLTransientConnectionException
                    || cause instanceof SQLRecoverableException
                    || cause instanceof IOException) return false;
            if (cause instanceof SQLException sql) {
                String state = sql.getSQLState();
                if (state != null && state.startsWith("08")) return false;
                if (sql.getErrorCode() == ER_QUERY_INTERRUPTED) return false;
                if (sql.getErrorCode() == ER_LOCK_WAIT_TIMEOUT
                        || sql.getErrorCode() == ER_LOCK_DEADLOCK
                        || "40001".equals(state)) {
                    if (!wholeTransaction) return false;
                    retry = true;
                } else if (sql instanceof SQLTransactionRollbackException
                        || (state != null && state.startsWith("40"))) {
                    return false;
                } else if (sql instanceof SQLTimeoutException || sql.getErrorCode() == ER_STATEMENT_TIMEOUT) {
                    retry = true;
                }
                if (sql.getNextException() != null) pending.add(sql.getNextException());
            }
            if (cause.getCause() != null) pending.add(cause.getCause());
            Collections.addAll(pending, cause.getSuppressed());
        }
        return retry;
    }
}
