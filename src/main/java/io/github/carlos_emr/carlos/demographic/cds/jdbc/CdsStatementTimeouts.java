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

/** Shared import and export classification for retrying a statement on the same session. */
public final class CdsStatementTimeouts {
    private static final int ER_LOCK_WAIT_TIMEOUT = 1205;
    private static final int ER_LOCK_DEADLOCK = 1213;
    private static final int ER_STATEMENT_TIMEOUT = 1969;

    private CdsStatementTimeouts() {}

    /** A connection or transaction failure anywhere in the driver chain rules out a retry. */
    public static boolean expired(Throwable failure) {
        if (failure == null) return false;
        var pending = new ArrayDeque<Throwable>();
        var seen = Collections.newSetFromMap(new IdentityHashMap<Throwable, Boolean>());
        pending.add(failure);
        boolean timeout = false;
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
                if (preventsStatementRetry(sql)) return false;
                if (sql instanceof SQLTimeoutException || sql.getErrorCode() == ER_STATEMENT_TIMEOUT)
                    timeout = true;
                if (sql.getNextException() != null) pending.add(sql.getNextException());
            }
            if (cause.getCause() != null) pending.add(cause.getCause());
        }
        return timeout;
    }

    // A lock failure can undo the whole transaction, even if another entry reports a deadline.
    private static boolean preventsStatementRetry(SQLException sql) {
        String state = sql.getSQLState();
        return sql instanceof SQLTransactionRollbackException
                || sql.getErrorCode() == ER_LOCK_WAIT_TIMEOUT
                || sql.getErrorCode() == ER_LOCK_DEADLOCK
                || (state != null && (state.startsWith("08") || state.startsWith("40")));
    }
}
