/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later */
package io.github.carlos_emr.carlos.utility;

import java.sql.SQLException;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Identifies write conflicts from exception types and database error codes.
 *
 * @since 2026-11-29
 */
public final class DatabaseWriteConflict {
    private DatabaseWriteConflict() {}

    /**
     * @since 2026-11-29
     * @param failure Throwable reported by the transaction or persistence layer
     * @return boolean whether a concurrent write, deadlock or lock timeout caused the failure
     */
    public static boolean isConflict(Throwable failure) {
        return hasCause(failure, cause -> cause instanceof org.springframework.dao.ConcurrencyFailureException
                || cause instanceof jakarta.persistence.OptimisticLockException
                || cause instanceof jakarta.persistence.PessimisticLockException
                || cause instanceof jakarta.persistence.LockTimeoutException
                || cause instanceof SQLException sql && ("40001".equals(sql.getSQLState())
                    || sql.getErrorCode() == 1020 || sql.getErrorCode() == 1205 || sql.getErrorCode() == 1213));
    }

    /**
     * @since 2026-11-29
     * @param failure Throwable at the start of the causal chain
     * @param matches Predicate selecting the cause to find
     * @return boolean whether the bounded chain contains a match
     */
    public static boolean hasCause(Throwable failure, Predicate<Throwable> matches) {
        Set<Throwable> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        for (int depth = 0; failure != null && depth < 16 && seen.add(failure); depth++, failure = failure.getCause()) {
            if (matches.test(failure)) return true;
        }
        return false;
    }
}
