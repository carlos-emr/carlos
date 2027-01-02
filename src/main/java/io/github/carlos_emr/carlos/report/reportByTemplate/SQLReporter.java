/**
 * Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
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
 * This software was written for
 * Centre for Research on Inner City Health, St. Michael's Hospital,
 * Toronto, Ontario, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */


package io.github.carlos_emr.carlos.report.reportByTemplate;

import java.io.IOException;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.SQLTimeoutException;
import java.util.Map;
import java.util.function.LongSupplier;

import jakarta.servlet.http.HttpServletRequest;

import io.github.carlos_emr.carlos.commn.dao.ReportTemplatesDao;
import io.github.carlos_emr.carlos.commn.model.ReportTemplates;
import io.github.carlos_emr.carlos.report.data.ParameterizedSql;
import io.github.carlos_emr.carlos.util.ConversionUtils;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;

/**
 * @author rjonasz
 */
public class SQLReporter implements Reporter {

    /**
     * Default size, in UTF-8 bytes, of one query's CSV download ({@code report_by_template.max_csv_mb}, 5 MiB).
     * A larger CSV is held back from the downloads; each kept CSV is heap until it expires
     * ({@link ReportCsvDownloads}).
     */
    public static final int MAX_CSV_EXPORT_LENGTH = 5 * 1024 * 1024;

    /** Value of {@link ReportTemplates#getActive()} that indicates an active template. */
    private static final int ACTIVE_STATUS = 1;

    private final ReportManager reportManager;
    private final ReportTemplatesDao reportTemplatesDao;
    private final ReportResultBudget.Limits limits;
    private final LongSupplier nanoTime;
    private final ReportTemplateQueryService queries;

    /**
     * Runs reports under the limits set in carlos.properties (#5849); see {@link ReportResultBudget.Limits}.
     *
     * @param reportManager ReportManager used to load report template metadata
     * @param reportTemplatesDao ReportTemplatesDao used to validate active report templates
     */
    public SQLReporter(ReportManager reportManager, ReportTemplatesDao reportTemplatesDao) {
        // ReportFactory builds a reporter for each report run, so the settings are read at use time.
        this(reportManager, reportTemplatesDao, ReportResultBudget.Limits.configured(),
                System::nanoTime, new ReportTemplateQueryService());
    }

    SQLReporter(ReportManager reportManager, ReportTemplatesDao reportTemplatesDao,
                ReportResultBudget.Limits limits, LongSupplier nanoTime, ReportTemplateQueryService queries) {
        this.reportManager = reportManager;
        this.reportTemplatesDao = reportTemplatesDao;
        this.limits = limits;
        this.nanoTime = nanoTime;
        this.queries = queries;
    }

    /**
     * One query's outcome. A null {@code csv} means a limit refusal or a failed sequence; {@code html} then
     * holds the English message, and {@code refusal} (for a limit) names the translated one.
     */
    private record QueryResult(String html, String csv, boolean csvWithheld,
                               ReportResultBudget.LimitExceededException refusal) {
    }

    /**
     * Puts a refusal on the configuration page: the English text as {@code errormsg} (logs, older pages) and,
     * for a limit, the bundle key and value that the page shows in the user's language (D262). When an
     * administrator can still raise the limit, {@code errormsgSetting} names its carlos.properties setting
     * and the page says so after the message.
     */
    private static void showRefusal(HttpServletRequest request, QueryResult result) {
        request.setAttribute("errormsg", result.html());
        if (result.refusal() != null) {
            ReportResultBudget.LimitExceededException refusal = result.refusal();
            request.setAttribute("errormsgKey", refusal.limit().key());
            request.setAttribute("errormsgArg", refusal.value());
            String setting = refusal.limit().raisableSetting(refusal.value());
            if (setting != null) {
                request.setAttribute("errormsgSetting", setting);
            }
        }
    }

    /**
     * The report is shown, but a CSV over its limit is held back from the CSV and XLSX downloads (D260). The flag
     * is {@code csvWithheld}, or {@code csvWithheld-N} for a sequence's query N (counting from 0), so the page puts
     * the note on that query.
     */
    private void markCsvWithheld(HttpServletRequest request, String flag) {
        ReportCsvDownloads.markWithheld(request, flag, limits.maxCsvBytes());
    }

    /**
     * Validates that the given templateId refers to an active report template.
     * Returns the {@link ReportTemplates} entity when valid, or {@code null} when the
     * id is missing, non-numeric, zero, or does not correspond to an active template.
     *
     * @param templateId the raw string value of the {@code templateId} HTTP parameter
     * @return the active {@link ReportTemplates} record, or {@code null} if invalid
     */
    private ReportTemplates resolveActiveTemplate(String templateId) {
        if (templateId == null || templateId.isEmpty()) {
            return null;
        }
        int id = ConversionUtils.fromIntString(templateId);
        if (id <= 0) {
            return null;
        }
        ReportTemplates rt = reportTemplatesDao.find(id);
        if (rt == null || rt.getActive() != ACTIVE_STATUS) {
            return null;
        }
        return rt;
    }

    public boolean generateReport(HttpServletRequest request) {
        String templateId = request.getParameter("templateId");

        // Validate templateId against the database before executing any query (CWE-501)
        if (resolveActiveTemplate(templateId) == null) {
            MiscUtils.getLogger().warn("generateReport: invalid or inactive templateId '{}'", LogSafe.sanitize(templateId)); // NOSONAR javasecurity:S5145 — sanitized with LogSafe
            request.setAttribute("errormsg", "Error: Invalid or inactive report template.");
            return false;
        }

        ReportObject curReport = reportManager.getReportTemplateNoParam(templateId);
        Map<String, String[]> parameterMap = request.getParameterMap();

        if (curReport.isSequence()) {
            return generateSequencedReport(request);
        }

        ParameterizedSql query;

        if (curReport instanceof ReportObjectGeneric) {
            try {
                query = ((ReportObjectGeneric) curReport).buildParameterizedSql(reportManager, parameterMap);
            } catch (IllegalArgumentException invalidParameters) {
                logParameterMismatch(templateId);
                query = null;
            }
            if (query == null || query.getSql().trim().isEmpty()) {
                request.setAttribute("errormsg", "Error: Cannot find all parameters for the query.  Check the template.");
                request.setAttribute("templateid", templateId);
                return false;
            }
        } else {
            MiscUtils.getLogger().error("Report template {} uses unsupported legacy non-parameterized report type. Refusing to execute.", LogSafe.sanitize(templateId)); // NOSONAR javasecurity:S5145 — sanitized with LogSafe
            request.setAttribute("errormsg", "Error: This report template uses a legacy format that is no longer supported. Please contact your administrator to update the template.");
            request.setAttribute("templateid", templateId);
            return false;
        }

        QueryResult result;
        try (ReportTemplateQueryService.Run run = queries.open(limits.timeoutSeconds())) {
            result = executeQuery(run, query, false, new ReportResultBudget(limits, nanoTime), templateId);
        }
        if (result.csv() == null) {
            showRefusal(request, result);
            request.setAttribute("templateid", templateId);
            request.setAttribute("csv", "");
            return false;
        }

        request.setAttribute("csv", result.csv());
        if (result.csvWithheld()) {
            markCsvWithheld(request, "csvWithheld");
        }
        request.setAttribute("sql", query.getSql());
        request.setAttribute("reportobject", curReport);
        request.setAttribute("resultsethtml", result.html());

        return true;
    }

    public boolean generateSequencedReport(HttpServletRequest request) {
        String templateId = request.getParameter("templateId");

        // Validate templateId against the database before executing any query (CWE-501)
        if (resolveActiveTemplate(templateId) == null) {
            MiscUtils.getLogger().warn("generateSequencedReport: invalid or inactive templateId '{}'", LogSafe.sanitize(templateId)); // NOSONAR javasecurity:S5145 — sanitized with LogSafe
            request.setAttribute("errormsg", "Error: Invalid or inactive report template.");
            return false;
        }

        ReportObject curReport = reportManager.getReportTemplateNoParam(templateId);
        Map<String, String[]> parameterMap = request.getParameterMap();

        int x = 0;
        ReportResultBudget budget = new ReportResultBudget(limits, nanoTime);
        if (!(curReport instanceof ReportObjectGeneric genericReport)) {
            MiscUtils.getLogger().error("Sequenced report template {} uses an unsupported legacy format",
                    LogSafe.sanitize(templateId));
            request.setAttribute("errormsg", "Error: This report template uses a legacy format that is no longer supported. Please contact your administrator to update the template.");
            request.setAttribute("templateid", templateId);
            return false;
        }
        try (ReportTemplateQueryService.Run run = queries.open(limits.timeoutSeconds())) {
            while (true) {
                ParameterizedSql query;
                try {
                    query = genericReport.buildParameterizedSql(reportManager, x, parameterMap);
                } catch (IllegalArgumentException invalidParameters) {
                    logParameterMismatch(templateId);
                    clearSequenceOutput(request, x);
                    request.setAttribute("errormsg", "Error: Cannot find all parameters for the query.  Check the template.");
                    request.setAttribute("templateid", templateId);
                    return false;
                }
                if (query == null) {
                    break;
                }
                if (query.getSql().isBlank()) {
                    clearSequenceOutput(request, x);
                    request.setAttribute("errormsg", "Error: Cannot find all parameters for the query.  Check the template.");
                    request.setAttribute("templateid", templateId);
                    return false;
                }
                QueryResult result = executeQuery(run, query, true, budget, templateId);
                if (result.csv() == null) {
                    // Do not retain earlier successful subreports after the sequence fails.
                    clearSequenceOutput(request, x);
                    request.setAttribute("csv-" + x, "");
                    showRefusal(request, result);
                    request.setAttribute("templateid", templateId);
                    return false;
                }
                request.setAttribute("csv-" + x, result.csv());
                if (result.csvWithheld()) {
                    markCsvWithheld(request, "csvWithheld-" + x);
                }
                request.setAttribute("sql-" + x, query.getSql());
                request.setAttribute("resultsethtml-" + x, result.html());
                x++;
            }
        }

        request.setAttribute("sequenceLength", x);
        request.setAttribute("reportobject", curReport);

        return true;
    }

    private static void logParameterMismatch(String templateId) {
        MiscUtils.getLogger().warn("Report template {} has mismatched parameter placeholders",
                LogSafe.sanitize(templateId));
    }

    private void clearSequenceOutput(HttpServletRequest request, int count) {
        for (int previous = 0; previous < count; previous++) {
            request.removeAttribute("csv-" + previous);
            request.removeAttribute("csvWithheld-" + previous);
            request.removeAttribute("sql-" + previous);
            request.removeAttribute("resultsethtml-" + previous);
        }
        request.removeAttribute("csvWithheldMb");
        request.removeAttribute("csvWithheldSetting");
    }

    /** Null CSV denotes a limit refusal or a failed sequence; ordinary single-query errors retain result navigation. */
    private QueryResult executeQuery(ReportTemplateQueryService.Run run, ParameterizedSql query,
            boolean sequenced, ReportResultBudget budget, String templateId) {
        try (ResultSet rs = openReportQuery(run, query, budget)) {
            ReportResultBudget.Rendered out = budget.render(rs, sequenced ? query.getSql() : null);
            return new QueryResult(out.html(), out.csv(), out.csvWithheld(), null);
        } catch (ReportResultBudget.LimitExceededException e) {
            return new QueryResult(e.getMessage(), null, false, e);
        } catch (SQLTimeoutException _) {
            // The JDBC deadline: before or after a connection is acquired, the driver's query timeout, or an abort
            // while streaming. The time limit's message names both a large report and a busy server.
            return timeLimit(budget);
        } catch (SQLException | IOException e) {
            if (e instanceof SQLException sqlFailure) {
                String refusal = ReportTemplateQueryService.refusalMessage(sqlFailure);
                if (refusal != null) {
                    MiscUtils.getLogger().warn("Refused query for report template {} ({})",
                            LogSafe.sanitize(templateId), ReportTemplateQueryService.diagnostic(e));
                    return new QueryResult("Error: " + refusal, null, false, null);
                }
            }
            MiscUtils.getLogger().error("Could not generate report template {} ({})",
                    LogSafe.sanitize(templateId), ReportTemplateQueryService.diagnostic(e));
            if (budget.pastDeadline()) {
                return timeLimit(budget);
            }
            return new QueryResult("An SQL query error has occurred. Contact your administrator.",
                    sequenced ? null : "", false, null);
        }
    }

    private static QueryResult timeLimit(ReportResultBudget budget) {
        ReportResultBudget.LimitExceededException time = budget.timeLimit();
        return new QueryResult(time.getMessage(), null, false, time);
    }

    private ResultSet openReportQuery(ReportTemplateQueryService.Run run, ParameterizedSql query,
            ReportResultBudget budget) throws IOException, SQLException {
        budget.startQuery();
        return run.query(query.getSql(), query.getParamsArray(), budget.remainingRows() + 1, budget.deadlineNanos());
    }

}
