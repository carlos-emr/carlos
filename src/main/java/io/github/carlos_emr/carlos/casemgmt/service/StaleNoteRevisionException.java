/* Copyright (c) 2026 CARLOS Contributors. GPL-2.0-or-later. */
package io.github.carlos_emr.carlos.casemgmt.service;

import jakarta.persistence.LockTimeoutException;
import jakarta.persistence.OptimisticLockException;
import jakarta.persistence.PessimisticLockException;
import java.sql.SQLException;
import org.hibernate.exception.SnapshotIsolationException;
import org.springframework.dao.ConcurrencyFailureException;

/**
 * The submitted edit no longer describes the latest persisted note revision.
 *
 * @since 2026-10-14
 */
public class StaleNoteRevisionException extends RuntimeException {
    private static final long serialVersionUID = 1L;
    private static final int MARIADB_RECORD_CHANGED = 1020;

    public StaleNoteRevisionException() {
        this(null);
    }

    public StaleNoteRevisionException(Throwable cause) {
        super("The note has a newer revision. Reload it before saving another edit.", cause);
    }

    /**
     * Classifies note contention using typed exceptions or MariaDB's ER_CHECKREAD code.
     * Some Hibernate dialect and driver combinations leave ER_CHECKREAD in a generic JDBC exception.
     */
    public static boolean isConflict(RuntimeException failure) {
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            if (cause instanceof StaleNoteRevisionException
                    || cause instanceof ConcurrencyFailureException
                    || cause instanceof PessimisticLockException
                    || cause instanceof LockTimeoutException
                    || cause instanceof OptimisticLockException
                    || cause instanceof org.hibernate.PessimisticLockException
                    || cause instanceof SnapshotIsolationException
                    || (cause instanceof SQLException sql && sql.getErrorCode() == MARIADB_RECORD_CHANGED
                            && "HY000".equals(sql.getSQLState()))) {
                return true;
            }
        }
        return false;
    }
}
