/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.report.data;

import java.sql.SQLException;
import java.util.Objects;

/**
 * Query by Example refused a query because of the signed-in user's own access, before it reached
 * the database (issue #6628).
 *
 * <p>Distinct from {@link QueryByExampleAccessDeniedException}, which reports the reporting
 * database account's grants: the user needs a different message (there is nothing to fix in
 * the query's column list) and the run is still audited as {@code denied}.</p>
 *
 * @since 2026-12-07
 */
public class QueryByExampleScopeRefusedException extends SQLException {
    private static final long serialVersionUID = 1L;

    /** Why the query was refused. */
    public enum Reason {
        /**
         * The account may not use Query by Example at all: it lacks {@code _demographic} read, or
         * site or team privacy limits it to some patients, which a free-form query cannot honour.
         */
        ACCOUNT_SCOPE,
        /**
         * The account is locked out of some patients' records, so only a plain query of the
         * {@code demographic} table that shows its {@code demographic_no} column can be filtered;
         * this query is not one.
         */
        PATIENT_RESTRICTED_SHAPE
    }

    private final Reason reason;

    /**
     * @param reason why the query was refused
     */
    public QueryByExampleScopeRefusedException(Reason reason) {
        super(reason == Reason.ACCOUNT_SCOPE
                ? "Query by Example is not available to this account"
                : "This account's patient restrictions do not allow this query shape");
        this.reason = Objects.requireNonNull(reason);
    }

    /**
     * @return why the query was refused
     */
    public Reason reason() {
        return reason;
    }
}
