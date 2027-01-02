/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */


package io.github.carlos_emr.carlos.report.service;

import java.sql.SQLException;
import java.sql.SQLTimeoutException;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.Properties;

import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Service;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.prevention.dto.PreventionDatePrecisionException;
import io.github.carlos_emr.carlos.report.data.QueryByExampleAccessDeniedException;
import io.github.carlos_emr.carlos.report.data.QueryByExampleScopeRefusedException;
import io.github.carlos_emr.carlos.report.data.QueryByExampleValidationException;
import io.github.carlos_emr.carlos.report.data.ReportCohortAccessResolver;
import io.github.carlos_emr.carlos.report.data.ReportingAccountUnavailableException;
import io.github.carlos_emr.carlos.report.data.ReportingConnectionService;
import io.github.carlos_emr.carlos.report.data.RptByExampleData;
import io.github.carlos_emr.carlos.report.data.RptByExampleData.QueryResult;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;

/**
 * Runs the queries of Query by Example.
 *
 * <p>Queries run as the read-only reporting database account, never the application account (issue #3372). Without that
 * account no query runs.</p>
 *
 * <p>Every submitted run, whatever its outcome, leaves exactly one row in the {@code log} audit table
 * ({@code read}/{@code query_by_example}, written by {@link RptByExampleData#auditRow} with the final outcome of the
 * run), and a query that ran is kept in the history.</p>
 */
@Service
public class QueryByExampleService {

    public static final String ENABLED_PROPERTY = "QUERY_BY_EXAMPLE_ENABLED";

    private static final Logger LOGGER = MiscUtils.getLogger();

    /** Why a query has no result. */
    public enum Problem {
        /** The clinic has switched Query by Example off. */
        DISABLED(RptByExampleData.OUTCOME_DISABLED),
        /** No query, or one that the validator does not let through. */
        INVALID(RptByExampleData.OUTCOME_REJECTED),
        /** The reporting account is not set up, or was refused. */
        ACCOUNT_UNAVAILABLE(RptByExampleData.OUTCOME_UNAVAILABLE),
        /** The database refused a table or column that the reporting account is not granted. */
        ACCESS_DENIED(RptByExampleData.OUTCOME_DENIED),
        /** The user sees one site or team only, or no patients. */
        ACCOUNT_SCOPE(RptByExampleData.OUTCOME_DENIED),
        /** The user is locked out of some patients, and the query is not a plain one of the patients. */
        PATIENT_RESTRICTED_SHAPE(RptByExampleData.OUTCOME_DENIED),
        TIMEOUT(RptByExampleData.OUTCOME_TIMEOUT),
        /** The date of a prevention needs a review before the query can run. */
        PREVENTION_DATES(RptByExampleData.OUTCOME_FAILED),
        FAILED(RptByExampleData.OUTCOME_FAILED);

        private final String outcome;

        Problem(String outcome) {
            this.outcome = outcome;
        }
    }

    /**
     * One submitted query.
     *
     * @param result what it found; {@code null} with a problem
     * @param problem why it has no result; {@code null} with a result
     * @param missingInHistory whether it ran but could not be written into the history
     */
    public record Run(QueryResult result, Problem problem, boolean missingInHistory) {

        private static Run without(Problem problem) {
            return new Run(null, problem, false);
        }

        private String outcome() {
            if (problem != null) {
                return problem.outcome;
            }
            return missingInHistory ? RptByExampleData.OUTCOME_HISTORY_FAILED : RptByExampleData.OUTCOME_SUCCESS;
        }
    }

    private final QueryByExampleHistoryService history;
    private final SecurityInfoManager rights;
    private final ReportCohortAccessResolver cohortAccessResolver;

    public QueryByExampleService(QueryByExampleHistoryService history, SecurityInfoManager rights,
            ReportCohortAccessResolver cohortAccessResolver) {
        this.history = history;
        this.rights = rights;
        this.cohortAccessResolver = cohortAccessResolver;
    }

    /** What the user should know before typing a query. Reads the settings only, not the database. */
    public Optional<Problem> knownProblem() {
        Properties settings = CarlosProperties.getInstance();
        return isEnabled(settings) && !ReportingConnectionService.isConfigured(settings)
                ? Optional.of(Problem.ACCOUNT_UNAVAILABLE) : Optional.empty();
    }

    public Run run(LoggedInInfo user, String sql) {
        Properties settings = CarlosProperties.getInstance();
        if (!isEnabled(settings)) {
            return notStarted(user, sql, Problem.DISABLED);
        }
        if (sql.isBlank()) {
            return notStarted(user, sql, Problem.INVALID);
        }
        long startedAt = System.nanoTime();
        Run run = Run.without(Problem.FAILED);
        try {
            run = execute(user, sql, settings);
            if (run.result() != null && !keep(user, sql)) {
                run = new Run(run.result(), null, true);
                RptByExampleData.audit(user.getLoggedInProviderNo(), sql, run.result().durationMillis(),
                        run.result().rowCount(), run.outcome());
            }
            return run;
        } finally {
            // One audit row per run, written last so that it carries the final outcome (history_failed
            // replaces success rather than following it). A run without a result showed no rows; its
            // duration is measured here, around the same call.
            QueryResult result = run.result();
            if (result != null) {
                RptByExampleData.auditRow(user, sql, result.durationMillis(), result.rowCount(), run.outcome());
            } else {
                RptByExampleData.auditRow(user, sql, (System.nanoTime() - startedAt) / 1_000_000L, 0, run.outcome());
            }
        }
    }

    private static Run notStarted(LoggedInInfo user, String sql, Problem problem) {
        RptByExampleData.audit(user.getLoggedInProviderNo(), sql, 0, 0, problem.outcome);
        RptByExampleData.auditRow(user, sql, 0, 0, problem.outcome);
        return Run.without(problem);
    }

    /** {@link RptByExampleData} has already logged each of these failures. */
    private Run execute(LoggedInInfo user, String sql, Properties settings) {
        try {
            QueryResult result = new RptByExampleData(user, rights, cohortAccessResolver)
                    .execute(sql, settings, user.getLoggedInProviderNo());
            return new Run(Objects.requireNonNull(result), null, false);
        } catch (QueryByExampleValidationException _) {
            return Run.without(Problem.INVALID);
        } catch (ReportingAccountUnavailableException _) {
            return Run.without(Problem.ACCOUNT_UNAVAILABLE);
        } catch (QueryByExampleAccessDeniedException _) {
            return Run.without(Problem.ACCESS_DENIED);
        } catch (QueryByExampleScopeRefusedException refused) {
            // Refused by the user's own access, not the reporting account's grants: say which, so
            // the user is not told to rewrite a column list that was never the problem.
            return Run.without(refused.reason() == QueryByExampleScopeRefusedException.Reason.ACCOUNT_SCOPE
                    ? Problem.ACCOUNT_SCOPE : Problem.PATIENT_RESTRICTED_SHAPE);
        } catch (SQLTimeoutException _) {
            return Run.without(Problem.TIMEOUT);
        } catch (PreventionDatePrecisionException _) {
            return Run.without(Problem.PREVENTION_DATES);
        } catch (SQLException | RuntimeException _) {
            return Run.without(Problem.FAILED);
        }
    }

    /** The user keeps the result of a query that ran, also when its history cannot be written. */
    private boolean keep(LoggedInInfo user, String sql) {
        try {
            history.add(user.getLoggedInProviderNo(), sql);
            return true;
        } catch (RuntimeException failure) {
            LOGGER.error("A query that ran was not written into the history of Query by Example: {}",
                    LogSafe.exceptionTrace(failure));
            return false;
        }
    }

    // Locale.ROOT normalization is safe for controlled ASCII feature-flag values.
    @SuppressFBWarnings(
            value = "IMPROPER_UNICODE",
            justification = "Locale.ROOT normalization is safe for controlled ASCII feature-flag values")
    private static boolean isEnabled(Properties settings) {
        String configured = settings.getProperty(ENABLED_PROPERTY);
        if (configured == null || configured.isBlank()) {
            return true;
        }
        String normalized = configured.trim().toLowerCase(Locale.ROOT);
        return normalized.equals("true") || normalized.equals("yes") || normalized.equals("on");
    }
}
