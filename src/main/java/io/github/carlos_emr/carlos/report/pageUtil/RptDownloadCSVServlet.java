/**
 * Copyright (c) 2006-. OSCARservice, OpenSoft System. All Rights Reserved.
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
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */

package io.github.carlos_emr.carlos.report.pageUtil;

import io.github.carlos_emr.carlos.report.data.ReportCohortAccessResolver;
import io.github.carlos_emr.carlos.report.data.ReportRowAccess;
import io.github.carlos_emr.carlos.phone.PhoneColumn;

import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.ContentDispositionHeader;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.RefusalNotice;
import io.github.carlos_emr.carlos.utility.ReportRun;
import io.github.carlos_emr.carlos.utility.SpreadsheetCsv;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import io.github.carlos_emr.carlos.commn.dao.AntenatalReportDao;

import java.io.BufferedOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.StringWriter;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;
import java.util.Map;
import java.util.HashMap;
import java.util.Properties;
import java.util.Vector;

import jakarta.servlet.ServletConfig;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.utility.MiscUtils;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.report.data.ConfiguredReportQuery;
import io.github.carlos_emr.carlos.report.data.ParameterizedSql;
import io.github.carlos_emr.carlos.report.data.ReportBusyNotice;
import io.github.carlos_emr.carlos.report.data.ReportLimitNotice;
import io.github.carlos_emr.carlos.report.data.RptReportConfigData;
import io.github.carlos_emr.carlos.report.data.RptReportCreator;
import io.github.carlos_emr.carlos.report.data.RptReportItem;

import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVPrinter;

/**
 * CSV download of a configured form report, and of the legacy demographic/antenatal report
 * ({@code demoReport}), at {@code /report/reportDownload}.
 *
 * <p>The report filter page posts to {@code report/ViewReportResult}, whose JSP forwards the
 * "Report in CSV" submission here by servlet name. The servlet is also mapped directly, so it
 * enforces the same access rule itself: {@code _report} or {@code _admin.reporting} read, as
 * {@code reportResult.jsp} requires (#5831).</p>
 *
 * <p>Both branches build their WHERE clause from the stored filter definitions of the report
 * named by {@code id}: the request only ticks {@code filter_<n>} and supplies the bound
 * {@code ${...}} placeholder values. SQL text posted in {@code value_<n>} is ignored, and a
 * ticked filter the report does not define is answered 400 (see {@link RptFormQuery#checkedFilters}).</p>
 */
public class RptDownloadCSVServlet extends HttpServlet {

    private static final Logger _logger = MiscUtils.getLogger();
    /** Default size limit of the download; {@code configured_report.max_csv_mb} in carlos.properties changes it. */
    public static final int MAX_CSV_EXPORT_BYTES = ConfiguredReportQuery.MAX_CSV_MB * 1024 * 1024;
    private static final String SQL_AND = " and ";

    String DELIMETER = "\t";

    private final transient SecurityInfoManager securityInfoManager;

    /** Container constructor; authorization uses the security manager from the current Spring context. */
    public RptDownloadCSVServlet() {
        this(null);
    }

    /** Test constructor. */
    RptDownloadCSVServlet(SecurityInfoManager securityInfoManager) {
        this.securityInfoManager = securityInfoManager;
    }

    /** The report filter page's own rule: {@code _report} or {@code _admin.reporting} read. */
    private boolean mayReadReports(LoggedInInfo loggedInInfo) {
        SecurityInfoManager security = securityInfoManager == null
                ? SpringUtils.getBean(SecurityInfoManager.class) : securityInfoManager;
        return security.hasPrivilege(loggedInInfo, "_report", SecurityInfoManager.READ, null)
                || security.hasPrivilege(loggedInInfo, "_admin.reporting", SecurityInfoManager.READ, null);
    }

    /** The filter selection named a filter the report does not define, anywhere in the cause chain. */
    private static RptFormQuery.UnknownReportFilterException unknownFilter(Throwable failure) {
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            if (cause instanceof RptFormQuery.UnknownReportFilterException unknown) {
                return unknown;
            }
        }
        return null;
    }

    private record GeneratedCsv(String reportName, String content) { }
    private record ExtensionColumn(String key, String caption) { }
    private record ExtensionValueKey(String demographic, String key) { }

    /**
     * Answers a download whose report could not be generated: status 500, or 503 when others were using
     * every report session. Nothing partial is sent.
     *
     * <p>A configured_report.* limit refusal is the user's to fix (narrow the report, or ask for the limit
     * to be raised), not a defect: this servlet logs it once, as a warning naming the setting and its value
     * without the trace, and the error page names the limit. Any other failure is logged as an error with its
     * trace. (The container's error page adds its own generic line for every error status.)</p>
     */
    private static void reportFailed(HttpServletRequest request, HttpServletResponse response, String failureMessage,
                                     Exception failure) throws IOException {
        if (ReportBusyNotice.send(request, response, failure)) {
            return;
        }
        var refusal = ReportLimitNotice.find(failure);
        if (refusal != null) {
            _logger.warn("Report download refused by its {} limit of {}", refusal.limit().setting(), refusal.value());
            ReportLimitNotice.publish(request, refusal.limit(), refusal.value());
        } else {
            _logger.error(failureMessage, failure);
        }
        response.sendError(HttpServletResponse.SC_INTERNAL_SERVER_ERROR, "Unable to generate report");
    }

    public void service(HttpServletRequest request, HttpServletResponse response) throws ServletException, IOException {
        HttpSession session = request.getSession(false);
        if (session == null)
            return;
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(session);
        if (loggedInInfo == null || !mayReadReports(loggedInInfo)) {
            RefusalNotice.send(request, response, HttpServletResponse.SC_FORBIDDEN,
                    "error.refusal.reportAccess", "missing required sec object (_report)");
            return;
        }
        if (request.getParameter("demoReport") == null) {
            SecurityInfoManager security = securityInfoManager == null
                    ? SpringUtils.getBean(SecurityInfoManager.class) : securityInfoManager;
            ReportRowAccess.resolve(security, loggedInInfo).requireUnrestricted();
        }
        ReportRowAccess.audit(loggedInInfo, "Report CSV");
        GeneratedCsv report;
        try {
            report = request.getParameter("demoReport") != null ? demoReport(request) : formReport(request);
        } catch (Exception e1) {
            RptFormQuery.UnknownReportFilterException unknown = unknownFilter(e1);
            if (unknown != null) {
                // A stale or hand-built selection: the user can reload the filter page and retry.
                _logger.warn("Report download refused: the selected filters are not this report's active filters");
                RefusalNotice.send(request, response, HttpServletResponse.SC_BAD_REQUEST,
                        "error.refusal.reportFilterSelection", unknown.getMessage());
            } else if (e1 instanceof ServletException) {
                reportFailed(request, response, "RptDownloadCSVServlet service() - form report failed", e1);
            } else {
                reportFailed(request, response, "RptDownloadCSVServlet service() - report generation failed", e1);
            }
            return;
        }

        String in = report.content();
        if (in == null) {
            return;
        }
        byte[] bytes = in.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        // configured_report.max_csv_mb, read for each download; MAX_CSV_EXPORT_BYTES is its default.
        int maximumMb = ConfiguredReportQuery.Limit.CSV.configured();
        if (bytes.length > (long) maximumMb * 1024 * 1024) {
            // The same refusal as a query limit: one warning naming the setting, no trace.
            _logger.warn("Report download refused by its {} limit of {}", ConfiguredReportQuery.Limit.CSV.setting(), maximumMb);
            ReportLimitNotice.publish(request, ConfiguredReportQuery.Limit.CSV, maximumMb);
            response.sendError(HttpServletResponse.SC_REQUEST_ENTITY_TOO_LARGE,
                    ConfiguredReportQuery.Limit.CSV.english(maximumMb));
            return;
        }

        String safeReportName = ContentDispositionHeader.sanitizeStrictFilename(report.reportName(), "report");
        String contentDisposition = ContentDispositionHeader.attachment(safeReportName + ".csv", "report.csv");
        try (OutputStream out = new BufferedOutputStream(response.getOutputStream())) {
            response.setContentType("text/csv; charset=UTF-8");
            response.setHeader("Content-Disposition", contentDisposition);
            response.setHeader("X-Content-Type-Options", "nosniff");
            out.write(bytes); // nosemgrep: java.lang.security.audit.xss.no-direct-response-writer.no-direct-response-writer -- bounded UTF-8 CSV attachment with text/csv and nosniff headers; not HTML
        }
    }

    public void init(ServletConfig config) throws ServletException {
        super.init(config);
    }

    private GeneratedCsv formReport(HttpServletRequest request) throws ServletException {


        String SAVE_AS = "default";
        String reportId = request.getParameter("id") != null ? request.getParameter("id") : "0";
        // get form name
        String reportName;
        String in = "";
        try {
            reportName = (new RptReportItem()).getReportName(reportId);
            Vector vecFieldCaption = new Vector();
            // One database session for the report's column, record number and row queries.
            Vector vecFieldValue = ReportRun.call(() -> {
                ParameterizedSql psql = new RptFormQuery().getQueryStr(reportId, request);
                vecFieldCaption.addAll(new RptReportConfigData().getAllFieldNameValue(SAVE_AS, reportId)[1]);
                return new RptReportCreator().query(psql.getSql(), vecFieldCaption, psql.getParamsArray());
            });

            StringWriter swr = new StringWriter();
            CSVFormat format = CSVFormat.Builder.create(CSVFormat.DEFAULT)
                .setDelimiter('\t')
                .build();
            CSVPrinter csvp = new CSVPrinter(swr, format);

            // Every header and cell goes through the spreadsheet formula guard, as the
            // demographic branch below does: these values include patient-entered text (#5846).
            for (int i = 0; i < vecFieldCaption.size(); i++) {
                csvp.print(SpreadsheetCsv.sanitizeCell((String) vecFieldCaption.get(i)));
            }

            for (int i = 0; i < vecFieldValue.size(); i++) {
                Properties prop = (Properties) vecFieldValue.get(i);
                csvp.println();
                for (int j = 0; j < vecFieldCaption.size(); j++) {
                    csvp.print(SpreadsheetCsv.sanitizeCell(prop.getProperty((String) vecFieldCaption.get(j), "")));
                }
            }
            csvp.flush();
            in = swr.toString();


        } catch (Exception e1) {
            throw new ServletException("Unable to generate form report", e1);
        }
        return new GeneratedCsv(reportName, in);
    }

    private GeneratedCsv demoReport(HttpServletRequest request) throws Exception {
        SecurityInfoManager security = securityInfoManager == null
                ? SpringUtils.getBean(SecurityInfoManager.class) : securityInfoManager;
        return new DemographicCsvReport(request).generate(security);
    }

    /** Selected columns and bound predicates for one report data source. */
    private static final class ReportColumns {
        private final Properties captions = new Properties();
        private final java.util.StringJoiner selection = new java.util.StringJoiner(",");
        private final java.util.StringJoiner filter = new java.util.StringJoiner(SQL_AND);
        private final List<Object> parameters = new ArrayList<>();
        private boolean selected;
        private boolean filtered;
    }

    /** Request-owned phases for the legacy demographic/antenatal CSV combinations. */
    private static final class DemographicCsvReport {
        private static final String DEMOGRAPHIC_NUMBER = "demographic_no";
        private static final String DEMOGRAPHIC_PREFIX = "demographic.";
        private static final String EXTENSION_PREFIX = "demographicExt.";
        private static final String FROM_DEMOGRAPHIC = " from demographic where ";
        private static final String ORDER_BY = " order by demographic.last_name, demographic.first_name";
        private static final List<String> DEMOGRAPHIC_FIELDS = List.of("last_name", "first_name", "date_joined",
                "hin", "hc_type", "address", "city", "postal", "phone", "phone2", "email");

        private final HttpServletRequest request;
        private final ReportColumns demographicColumns = new ReportColumns();
        private final ReportColumns extensionColumns = new ReportColumns();
        private final ReportColumns antenatalColumns = new ReportColumns();
        private final String antenatalTable;
        private final java.util.Set<String> selectedDemographics = new java.util.HashSet<>();
        private final List<RptFormQuery.CheckedFilter> filters = new ArrayList<>();
        private final Vector<String> fieldCaptions = new Vector<>();
        private final Vector<String> fieldNames = new Vector<>();
        private final List<ExtensionColumn> selectedExtensionColumns = new ArrayList<>();
        private final Map<ExtensionValueKey, String> extensionValues = new HashMap<>();
        private Vector<Properties> fieldValues = new Vector<>();

        private DemographicCsvReport(HttpServletRequest request) {
            this.request = request;
            antenatalTable = "BCAR2007".equals(request.getParameter("bcartype")) ? "formBCAR2007" : "formBCAR";
            String[] captions = {"Last Name", "First Name", "Date Joined", "Health Ins.", "HC Type", "Address",
                    "City", "Postal Code", "Phone (H)", "Phone (W)", "Email"};
            for (int i = 0; i < DEMOGRAPHIC_FIELDS.size(); i++) {
                demographicColumns.captions.setProperty(DEMOGRAPHIC_FIELDS.get(i), captions[i]);
            }
            extensionColumns.captions.setProperty("prefer_language", "Preferred Language");
            String configuredExtensions = CarlosProperties.getInstance().getProperty("demographicExt");
            if (configuredExtensions != null) {
                for (String caption : configuredExtensions.split("\\|")) {
                    extensionColumns.captions.setProperty(caption.replace(' ', '_'), caption);
                }
            }
            antenatalColumns.captions.setProperty("c_EDD", "EDD");
            antenatalColumns.captions.setProperty("pg1_famPhy", "Family Physician");
            antenatalColumns.captions.setProperty("pg1_partnerName", "Partner Name");
            antenatalColumns.captions.setProperty("ga", "GA Today");
            antenatalColumns.captions.setProperty("b_primiparous", "Primiparous");
        }

        private GeneratedCsv generate(SecurityInfoManager security) throws Exception {
            readSelections();
            // The predicates are the stored filters of the report named by id; the request only
            // ticks them and supplies their bound placeholder values (#5831).
            String reportId = request.getParameter("id") != null ? request.getParameter("id") : "0";
            filters.addAll(new RptFormQuery().checkedFilters(reportId, request));
            readFilters();
            // One database session for all of the report's queries.
            ReportRun.call(() -> {
                queryDemographics();
                queryDemographicExtensions();
                queryAntenatal();
                queryAllTables();
                return null;
            });
            var login = LoggedInInfo.getLoggedInInfoFromSession(request);
            var allowed = ReportCohortAccessResolver.withSecurityManager(security).filterAllowedDemographics(login,
                    fieldValues.stream().map(row -> Integer.valueOf(row.getProperty(DEMOGRAPHIC_NUMBER))).toList());
            fieldValues.removeIf(row -> !allowed.contains(Integer.valueOf(row.getProperty(DEMOGRAPHIC_NUMBER))));
            return new GeneratedCsv("clientDatabaseReport", renderCsv());
        }

        private void readSelections() {
            Enumeration<String> names = request.getParameterNames();
            while (names.hasMoreElements()) {
                selectField(names.nextElement());
            }
            for (String field : DEMOGRAPHIC_FIELDS) {
                if (selectedDemographics.contains(field)) {
                    demographicColumns.selection.add(DEMOGRAPHIC_PREFIX + field);
                }
            }
        }

        private void selectField(String name) {
            if (demographicColumns.captions.containsKey(name)) {
                demographicColumns.selected = true;
                selectedDemographics.add(name);
            }
            if (antenatalColumns.captions.containsKey(name)) {
                antenatalColumns.selected = true;
                if (!name.equals("ga") && !name.equals("b_primiparous")) {
                    antenatalColumns.selection.add(antenatalTable + "." + name);
                }
            }
            if (extensionColumns.captions.containsKey(name)) {
                extensionColumns.selected = true;
                extensionColumns.selection.add(EXTENSION_PREFIX + name);
            }
        }

        private void readFilters() throws Exception {
            for (RptFormQuery.CheckedFilter checked : filters) {
                ParameterizedSql filter = bindFilter(checked.predicate(), checked.dateFormat());
                String sql = filter.getSql();
                if (sql.contains(DEMOGRAPHIC_PREFIX)) {
                    demographicColumns.filtered = true;
                    demographicColumns.filter.add(sql);
                    demographicColumns.parameters.addAll(filter.getParams());
                }
                if (sql.contains(EXTENSION_PREFIX)) {
                    extensionColumns.filtered = true;
                    extensionColumns.filter.add(sql);
                    extensionColumns.parameters.addAll(filter.getParams());
                }
                if (sql.contains(antenatalTable + ".")) {
                    antenatalColumns.filtered = true;
                    ParameterizedSql antenatal = replaceBirthSummaryFilter(filter);
                    antenatalColumns.filter.add(antenatal.getSql());
                    antenatalColumns.parameters.addAll(antenatal.getParams());
                }
            }
        }

        private ParameterizedSql bindFilter(String value, String dateFormat) throws Exception {
            Vector<?> variables = RptReportCreator.getVarVec(value);
            Vector<String> values = new Vector<>();
            for (Object variable : variables) {
                String name = (String) variable;
                String parameter = request.getParameter(name);
                if (name.matches("startDate\\d|endDate\\d") && dateFormat != null && dateFormat.length() > 1) {
                    parameter = RptReportCreator.getDiffDateFormat(parameter, dateFormat, "yyyy-MM-dd");
                }
                values.add(parameter);
            }
            return RptReportCreator.getWhereValueClauseParameterized(value, values);
        }

        private ParameterizedSql replaceBirthSummaryFilter(ParameterizedSql filter) throws java.sql.SQLException {
            if (filter.getSql().indexOf("formBCBirthSumMo") <= 0) {
                return filter;
            }
            List<Integer> numbers = SpringUtils.getBean(AntenatalReportDao.class).birthSummaryDemographics();
            String identifiers = identifierList(numbers.stream().map(String::valueOf).toList());
            return new ParameterizedSql(" " + antenatalTable + ".demographic_no in (" + identifiers + ")", List.of());
        }

        private void queryDemographics() throws java.sql.SQLException {
            if (demographicColumns.selected && !antenatalColumns.selected && !extensionColumns.selected
                    && demographicColumns.filtered && !antenatalColumns.filtered && !extensionColumns.filtered) {
                String sql = "select demographic_no," + demographicColumns.selection + FROM_DEMOGRAPHIC + demographicColumns.filter + ORDER_BY;
                fieldNames.add(DEMOGRAPHIC_NUMBER);
                addDemographicFields();
                fieldValues = new RptReportCreator().query(sql, fieldNames, demographicColumns.parameters.toArray());
                fieldNames.remove(0);
            }
        }

        private void queryDemographicExtensions() throws java.sql.SQLException {
            if (!((demographicColumns.selected && !antenatalColumns.selected && extensionColumns.selected && !antenatalColumns.filtered)
                    || (!antenatalColumns.filtered && extensionColumns.filtered))) {
                return;
            }
            if (demographicColumns.selected && !antenatalColumns.selected && extensionColumns.selected && !extensionColumns.filtered) {
                queryDemographicsWithExtensions();
            }
            if (extensionColumns.filtered) {
                queryFilteredExtensions();
            }
        }

        private void queryDemographicsWithExtensions() throws java.sql.SQLException {
            fieldNames.add(DEMOGRAPHIC_NUMBER);
            String sql = "select demographic_no," + demographicColumns.selection + FROM_DEMOGRAPHIC + demographicColumns.filter + ORDER_BY;
            addDemographicFields();
            fieldValues = new RptReportCreator().query(sql, fieldNames, demographicColumns.parameters.toArray());
            fieldNames.remove(0);
            readExtensionValues(resultDemographics());
        }

        private void queryFilteredExtensions() throws java.sql.SQLException {
            fieldNames.add(DEMOGRAPHIC_NUMBER);
            List<String> demographics = extensionDemographics();
            readExtensionValues(demographics);
            String sql = "select demographic.demographic_no," + demographicColumns.selection + FROM_DEMOGRAPHIC
                    + " demographic.demographic_no in (" + identifierList(demographics) + ") " + ORDER_BY;
            addDemographicFields();
            fieldValues = new RptReportCreator().query(sql, fieldNames);
            fieldNames.remove(0);
        }

        private List<String> extensionDemographics() throws java.sql.SQLException {
            String sql = "select distinct(demographic.demographic_no) from demographicExt, demographic where demographic.demographic_no=demographicExt.demographic_no ";
            String joined = RptReportCreator.joinPredicates(demographicColumns.filter.toString(), extensionColumns.filter.toString());
            if (!joined.isEmpty()) {
                sql += SQL_AND + joined + "  ";
            }
            List<Object> parameters = new ArrayList<>(demographicColumns.parameters);
            parameters.addAll(extensionColumns.parameters);
            return ConfiguredReportQuery.identifiers(sql, parameters.toArray()).stream().map(String::valueOf).toList();
        }

        private void queryAntenatal() throws java.sql.SQLException {
            if ((demographicColumns.selected && antenatalColumns.selected && !extensionColumns.selected && !extensionColumns.filtered)
                    || (!extensionColumns.selected && antenatalColumns.filtered && !extensionColumns.filtered)) {
                fieldNames.add(DEMOGRAPHIC_NUMBER);
                queryAntenatalRows(null);
                fieldNames.remove(0);
            }
        }

        private void queryAllTables() throws java.sql.SQLException {
            if (!((demographicColumns.selected && antenatalColumns.selected && extensionColumns.selected) || (antenatalColumns.filtered && extensionColumns.filtered))) {
                return;
            }
            if (demographicColumns.selected && antenatalColumns.selected && extensionColumns.selected && !extensionColumns.filtered) {
                fieldNames.add(DEMOGRAPHIC_NUMBER);
                queryAntenatalRows(null);
                fieldNames.remove(0);
                readExtensionValues(resultDemographics());
            }
            if (antenatalColumns.filtered && extensionColumns.filtered) {
                fieldNames.add(DEMOGRAPHIC_NUMBER);
                List<String> demographics = extensionDemographics();
                readExtensionValues(demographics);
                queryAntenatalRows(demographics);
                fieldNames.remove(0);
            }
        }

        private String antenatalIdentifiers() throws java.sql.SQLException {
            String joined = RptReportCreator.joinPredicates(demographicColumns.filter.toString(), antenatalColumns.filter.toString());
            String sql = "select max(ID) from " + antenatalTable + ", demographic where demographic.demographic_no="
                    + antenatalTable + ".demographic_no ";
            if (!joined.isEmpty()) {
                sql += SQL_AND + joined;
            }
            sql += " group by " + antenatalTable + ".demographic_no," + antenatalTable + ".formCreated ";
            List<Object> parameters = new ArrayList<>(demographicColumns.parameters);
            parameters.addAll(antenatalColumns.parameters);
            return identifierList(ConfiguredReportQuery.identifiers(sql, parameters.toArray()).stream().map(String::valueOf).toList());
        }

        private void queryAntenatalRows(List<String> demographics) throws java.sql.SQLException {
            String identifiers = antenatalIdentifiers();
            String selectedAntenatalColumns = antenatalColumns.selection.length() > 0 ? "," + antenatalColumns.selection : "";
            String sql = "select demographic.demographic_no," + demographicColumns.selection + selectedAntenatalColumns
                    + " from demographic," + antenatalTable + " where ";
            if (demographics != null) {
                sql += " demographic.demographic_no in (" + identifierList(demographics) + ") and ";
            }
            // Both IN lists contain only integer identifiers obtained from the bounded readers.
            sql += " " + antenatalTable + ".ID in (" + identifiers + ") and demographic.demographic_no="
                    + antenatalTable + ".demographic_no " + ORDER_BY;
            addDemographicFields();
            if (antenatalColumns.selected) {
                addFields(antenatalColumns.selection.toString(), antenatalTable + ".", antenatalColumns.captions);
            }
            fieldValues = new RptReportCreator().query(sql, fieldNames);
        }

        private void addDemographicFields() {
            addFields(demographicColumns.selection.toString(), DEMOGRAPHIC_PREFIX, demographicColumns.captions);
        }

        private void addFields(String selection, String prefix, Properties captions) {
            for (String column : selection.replaceAll(prefix, "").split(",")) {
                fieldCaptions.add(captions.getProperty(column.trim()));
                fieldNames.add(column.trim());
            }
        }

        private List<String> resultDemographics() {
            return fieldValues.stream().map(row -> row.getProperty(DEMOGRAPHIC_NUMBER)).toList();
        }

        private void readExtensionValues(List<String> demographics) throws java.sql.SQLException {
            for (String column : extensionColumns.selection.toString().replaceAll(EXTENSION_PREFIX, "").split(",")) {
                String key = column.trim();
                selectedExtensionColumns.add(new ExtensionColumn(key, extensionColumns.captions.getProperty(key)));
            }
            if (demographics.isEmpty()) return;
            // One bounded read covers all selected patient/key values, including their combined text.
            // The derived keys preserve the requested spelling under a case-insensitive database collation.
            String keys = String.join(" UNION ALL ", java.util.Collections.nCopies(
                    selectedExtensionColumns.size(), "SELECT ? AS extension_key"));
            String patients = String.join(",", java.util.Collections.nCopies(demographics.size(), "?"));
            List<Object> parameters = new ArrayList<>();
            selectedExtensionColumns.forEach(column -> parameters.add(column.key()));
            demographics.forEach(number -> parameters.add(Integer.valueOf(number)));
            String sql = "select x.demographic_no, k.extension_key, x.value from demographicExt x join (" + keys
                    + ") k on x.key_val=k.extension_key where x.demographic_no in (" + patients
                    + ") order by x.date_time, x.id";
            for (var extension : ConfiguredReportQuery.read(sql, parameters.toArray()).rows()) {
                String value = PhoneColumn.shownKeyValue("demographicExt", extension.value("extension_key"),
                        extension.value("value"));
                extensionValues.put(new ExtensionValueKey(extension.value(DEMOGRAPHIC_NUMBER), extension.value("extension_key")),
                        value == null ? "" : value);
            }
        }

        private static String identifierList(List<String> identifiers) {
            return identifiers.isEmpty() ? "0" : String.join(",", identifiers);
        }

        private String renderCsv() throws IOException {
            StringWriter text = new StringWriter();
            CSVFormat format = CSVFormat.Builder.create(CSVFormat.DEFAULT).setDelimiter('\t').get();
            try (CSVPrinter csv = new CSVPrinter(text, format)) {
                csv.print("id");
                for (String caption : fieldCaptions) {
                    csv.print(SpreadsheetCsv.sanitizeCell(caption));
                }
                if (extensionColumns.selected) {
                    for (ExtensionColumn extension : selectedExtensionColumns) {
                        csv.print(SpreadsheetCsv.sanitizeCell(extension.caption()));
                    }
                }
                for (int i = 0; i < fieldValues.size(); i++) {
                    renderRow(csv, fieldValues.get(i), i + 1);
                }
            }
            return text.toString();
        }

        private void renderRow(CSVPrinter csv, Properties row, int number) throws IOException {
            csv.println();
            csv.print(String.valueOf(number));
            for (String name : fieldNames) {
                String value = io.github.carlos_emr.carlos.report.data.DemographicReportColumns.display(
                        name, row.getProperty(name, ""));
                csv.print(SpreadsheetCsv.sanitizeCell(value));
            }
            if (extensionColumns.selected) {
                String demographic = row.getProperty(DEMOGRAPHIC_NUMBER);
                for (ExtensionColumn extension : selectedExtensionColumns) {
                    csv.print(SpreadsheetCsv.sanitizeCell(extensionValues.getOrDefault(new ExtensionValueKey(demographic, extension.key()), "")));
                }
            }
        }
    }
}
