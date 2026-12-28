/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.utility;

import java.sql.SQLTransientConnectionException;

import org.apache.commons.lang3.exception.ExceptionUtils;

/**
 * No database session was free for a report because other reports were using them all. The report
 * itself is fine and nothing ran, so the same request can succeed a moment later.
 *
 * @since 2026-12-28
 */
public final class ReportCapacityException extends SQLTransientConnectionException {
    private static final long serialVersionUID = 1L;

    /**
     * The message holds only these two numbers, so it is safe to log.
     *
     * @param running int reports that had a session at that moment
     * @param waiting int reports that were still waiting in line for one
     */
    public ReportCapacityException(int running, int waiting) {
        super("Report capacity exhausted (" + running + " running, " + waiting + " waiting)");
    }

    /**
     * Tells a busy server apart from every other reason a report can fail.
     *
     * @param failure Throwable what the caller caught, which may wrap this exception; may be null
     * @return boolean true when the report failed because no session came free for it
     */
    public static boolean isCauseOf(Throwable failure) {
        return ExceptionUtils.indexOfType(failure, ReportCapacityException.class) >= 0;
    }
}
