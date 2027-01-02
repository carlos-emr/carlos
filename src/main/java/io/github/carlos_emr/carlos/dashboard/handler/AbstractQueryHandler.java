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
package io.github.carlos_emr.carlos.dashboard.handler;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.SQLTimeoutException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.dao.AbstractJpaDao;
import io.github.carlos_emr.carlos.dashboard.query.Column;
import io.github.carlos_emr.carlos.dashboard.query.DrillDownAction;
import io.github.carlos_emr.carlos.dashboard.query.Parameter;
import io.github.carlos_emr.carlos.dashboard.query.RangeInterface;
import io.github.carlos_emr.carlos.db.LegacyJdbcQuery;
import io.github.carlos_emr.carlos.demographic.PatientReadAccess;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.report.data.ConfiguredReportQuery;
import io.github.carlos_emr.carlos.report.data.QueryByExampleAccessDeniedException;
import io.github.carlos_emr.carlos.report.data.QueryByExampleSqlValidator;
import io.github.carlos_emr.carlos.report.data.QueryByExampleValidationException;
import io.github.carlos_emr.carlos.report.data.ReportCohortAccessResolver;
import io.github.carlos_emr.carlos.report.data.ReportingAccountUnavailableException;
import io.github.carlos_emr.carlos.report.data.ReportingConnectionService;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MariaDbSqlParser;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import net.sf.jsqlparser.JSQLParserException;
import net.sf.jsqlparser.schema.Table;
import net.sf.jsqlparser.statement.Statement;
import net.sf.jsqlparser.statement.select.AllColumns;
import net.sf.jsqlparser.statement.select.AllTableColumns;
import net.sf.jsqlparser.statement.select.ParenthesedSelect;
import net.sf.jsqlparser.statement.select.Select;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

/**
 * Base handler for dashboard indicator, drilldown, and export queries.
 *
 * <p>Refactored to execute validated read-only SQL via the restricted reporting
 * database account ({@link ReportingConnectionService}) with JDBC parameter binding,
 * strict statement timeouts, row caps, and row-level patient lockout and site/team
 * access privacy filtering (issues #6680, #6628, #6882).</p>
 */
@Repository
public abstract class AbstractQueryHandler extends AbstractJpaDao {

    private static final Logger logger = MiscUtils.getLogger();

    private static final String PLACE_HOLDER_PATTERN = "(\\$){1}(\\{){1}( )*##( )*(\\}){1}";
    private static final Pattern ANY_PLACEHOLDER = Pattern.compile("\\$\\{\\s*([A-Za-z0-9_.]+)\\s*\\}");
    private static final Pattern PLAIN_NUMBER = Pattern.compile("^-?\\d+(?:\\.\\d+)?$");
    private static final Pattern INTERVAL_PREFIX = Pattern.compile("(?i).*\\binterval\\s+$");
    private static final Pattern PLAIN_POSITIVE_INT = Pattern.compile("^\\d{1,5}$");
    private static final Pattern FROM_KEYWORD = Pattern.compile("(?i)\\bfrom\\b");
    private static final Pattern BLOCK_COMMENT = Pattern.compile("/\\*.*?\\*/", Pattern.DOTALL);
    private static final Set<String> DEMOGRAPHIC_COLUMN_NAMES = Set.of(
            "demographic_no", "demographicno", "demographic", "patient_id", "patientid");

    /**
     * Validated SQL statement and ordered JDBC positional parameters.
     *
     * @param sql                String SQL query text with {@code ?} bind markers
     * @param parameters         List of positional JDBC parameter values in left-to-right order
     * @param validationSql      String SQL shape with pre-validated expression slots normalized to {@code ?}
     * @param inlinedExpressions List of raw SQL expressions inlined from configured XML ranges/parameters
     */
    public record BoundQuery(
            String sql,
            List<Object> parameters,
            String validationSql,
            List<String> inlinedExpressions) {
        public BoundQuery {
            parameters = parameters == null ? List.of() : Collections.unmodifiableList(new ArrayList<>(parameters));
            inlinedExpressions = inlinedExpressions == null
                    ? List.of()
                    : Collections.unmodifiableList(new ArrayList<>(inlinedExpressions));
        }

        public BoundQuery(String sql, List<Object> parameters) {
            this(sql, parameters, sql, List.of());
        }
    }

    @FunctionalInterface
    interface ConnectionProvider {
        Connection open(Properties properties, long deadlineNanos) throws SQLException;
    }

    @FunctionalInterface
    interface StatementValidator {
        LegacyJdbcQuery.TrustedSql validate(String sql, Properties properties) throws SQLException;
    }

    private List<Parameter> parameters;
    private List<RangeInterface> ranges;
    private List<Column> columns;
    private List<DrillDownAction> actions;
    private String query;
    private BoundQuery boundQuery;
    private List<?> queryResultList;
    private LoggedInInfo loggedInInfo;

    private SecurityInfoManager securityInfoManager;
    private ConnectionProvider connectionProvider = new ReportingConnectionService()::openConnection;
    private StatementValidator statementValidator = QueryByExampleSqlValidator::validateTemplateStatement;
    private Supplier<Properties> propertiesSupplier = CarlosProperties::getInstance;
    private Supplier<ReportCohortAccessResolver> cohortAccessSupplier;

    /**
     * Injects the security manager used to determine whether the caller has restricted patient access.
     *
     * @param securityInfoManager SecurityInfoManager Spring-managed security manager
     */
    @Autowired
    public void setSecurityInfoManager(SecurityInfoManager securityInfoManager) {
        this.securityInfoManager = securityInfoManager;
    }

    /**
     * Injects the resolver used to enforce patient lockout and site/team privacy on drilldown/export rows.
     *
     * @param cohortAccessResolver ReportCohortAccessResolver Spring-managed cohort access resolver
     */
    @Autowired(required = false)
    public void setReportCohortAccessResolver(ReportCohortAccessResolver cohortAccessResolver) {
        if (cohortAccessResolver != null) {
            this.cohortAccessSupplier = () -> cohortAccessResolver;
        }
    }

    /** Test seam for wiring an in-memory JDBC connection, validator, properties, and cohort resolver. */
    void configureExecutionSeams(ConnectionProvider connectionProvider,
                                 StatementValidator statementValidator,
                                 Supplier<Properties> propertiesSupplier,
                                 Supplier<ReportCohortAccessResolver> cohortAccessSupplier) {
        if (connectionProvider != null) {
            this.connectionProvider = connectionProvider;
        }
        if (statementValidator != null) {
            this.statementValidator = statementValidator;
        }
        if (propertiesSupplier != null) {
            this.propertiesSupplier = propertiesSupplier;
        }
        if (cohortAccessSupplier != null) {
            this.cohortAccessSupplier = cohortAccessSupplier;
        }
    }

    /**
     * Indicates whether this handler returns patient-identifying rows that must be
     * filtered by patient lockout and site/team privacy rules.
     *
     * @return boolean true for drilldown and export handlers, false for aggregate indicators
     */
    protected boolean isPatientScopedResult() {
        return false;
    }

    protected List<?> execute(String query) {
        return executeBound(new BoundQuery(query, List.of()));
    }

    public List<?> execute() {
        BoundQuery target = this.boundQuery != null
                ? this.boundQuery
                : new BoundQuery(this.getQuery(), List.of());
        List<?> results = executeBound(target);
        this.setQueryResultList(results);
        return results;
    }

    protected List<?> executeBound(BoundQuery bound) {
        int timeoutSeconds = ConfiguredReportQuery.timeoutSeconds();
        int maxRows = ConfiguredReportQuery.maxRows();
        long deadlineNanos = System.nanoTime() + TimeUnit.SECONDS.toNanos(timeoutSeconds);
        Properties properties = propertiesSupplier.get();

        LegacyJdbcQuery.TrustedSql trusted;
        try {
            trusted = validateBoundQuery(bound, properties, statementValidator);
        } catch (QueryByExampleValidationException e) {
            logger.warn("Dashboard query refused by SQL validator: {}", e.getMessage());
            throw new RuntimeException("Error executing query", e);
        }

        QueryRows result;
        try (Connection connection = connectionProvider.open(properties, deadlineNanos)) {
            LegacyJdbcQuery.configureBoundedReportConnection(connection, deadlineNanos, ready -> {
                ready.setReadOnly(true);
                if ("MariaDB".equals(ready.getMetaData().getDatabaseProductName())) {
                    try (PreparedStatement statement = ready.prepareStatement("SET SESSION max_statement_time = ?")) {
                        statement.setInt(1, timeoutSeconds);
                        statement.execute();
                    }
                }
            });
            result = readRows(connection, trusted, maxRows, deadlineNanos, bound.parameters());
        } catch (ReportingAccountUnavailableException e) {
            logger.warn("Dashboard reporting account unavailable: {}", e.getMessage());
            throw new RuntimeException("Dashboard reporting database account is unavailable", e);
        } catch (SQLTimeoutException e) {
            logger.warn("Dashboard query exceeded timeout of {} seconds", timeoutSeconds);
            // Carried as the TIME limit refusal, as ConfiguredReportQuery does, so the drilldown and
            // export pages can name configured_report.timeout_seconds instead of a bare server error.
            throw new RuntimeException("Dashboard query exceeded its time limit",
                    new ConfiguredReportQuery.LimitExceededException(
                            ConfiguredReportQuery.Limit.TIME, timeoutSeconds, e));
        } catch (ConfiguredReportQuery.LimitExceededException e) {
            logger.warn("Dashboard query exceeded {} limit of {}", e.limit().setting(), e.value());
            throw new RuntimeException("Dashboard query exceeded its " + e.limit().setting() + " limit", e);
        } catch (SQLException e) {
            if (QueryByExampleAccessDeniedException.isAccessDenied(e)) {
                logger.warn("Dashboard query refused by reporting account privileges (errorCode={})", e.getErrorCode());
                throw new RuntimeException("Dashboard query attempted to read restricted data", e);
            }
            logger.error("Error executing dashboard query (SQLState={}, errorCode={})",
                    e.getSQLState(), e.getErrorCode());
            throw new RuntimeException("Error executing query", e);
        }

        return isPatientScopedResult() ? filterPatientRows(result) : result.rows();
    }

    private record QueryRows(List<Map<String, Object>> rows, List<List<Integer>> patientIds) {
    }

    private QueryRows readRows(Connection connection, LegacyJdbcQuery.TrustedSql trusted, int maxRows,
                               long deadlineNanos, List<Object> bindParams) throws SQLException {
        List<Map<String, Object>> rows = new ArrayList<>();
        List<List<Integer>> patientIds = new ArrayList<>();
        try (ResultSet rs = LegacyJdbcQuery.getBoundedReportResultSet(
                connection, trusted, maxRows + 1, deadlineNanos, bindParams.toArray())) {
            ResultSetMetaData meta = rs.getMetaData();
            int columnCount = meta.getColumnCount();
            String[] labels = new String[columnCount];
            boolean[] patientColumn = new boolean[columnCount];
            boolean patientScoped = isPatientScopedResult();
            for (int i = 0; i < columnCount; i++) {
                labels[i] = meta.getColumnLabel(i + 1);
                // JDBC supplies the source table and column separately from the display alias.
                // A computed expression or an appointment column cannot authorize a patient row.
                patientColumn[i] = patientScoped && !meta.getTableName(i + 1).isBlank()
                        && DEMOGRAPHIC_COLUMN_NAMES.contains(asciiLower(meta.getColumnName(i + 1)));
            }
            while (rs.next()) {
                if (rows.size() >= maxRows) {
                    throw new ConfiguredReportQuery.LimitExceededException(ConfiguredReportQuery.Limit.ROWS, maxRows);
                }
                Map<String, Object> row = new LinkedHashMap<>();
                List<Integer> rowPatientIds = new ArrayList<>();
                for (int i = 0; i < columnCount; i++) {
                    Object value = rs.getObject(i + 1);
                    row.put(labels[i], value);
                    if (patientColumn[i]) {
                        rowPatientIds.add(parseDemographicId(value));
                    }
                }
                rows.add(row);
                patientIds.add(rowPatientIds);
            }
        }
        return new QueryRows(rows, patientIds);
    }

    private List<Map<String, Object>> filterPatientRows(QueryRows result) {
        List<Map<String, Object>> rows = result.rows();
        if (rows.isEmpty()) {
            return rows;
        }
        if (loggedInInfo == null) {
            throw new SecurityException("missing required sec object (_demographic)");
        }
        if (cohortAccessSupplier == null) {
            throw new IllegalStateException("ReportCohortAccessResolver is required");
        }
        ReportCohortAccessResolver resolver = cohortAccessSupplier.get();
        if (resolver == null) {
            throw new IllegalStateException("ReportCohortAccessResolver is required");
        }
        if (result.patientIds().getFirst().isEmpty()) {
            if (isPatientRestricted(resolver)) {
                throw new SecurityException("Dashboard drilldown/export cannot verify patient access without a demographic identifier column");
            }
            return rows;
        }

        List<Integer> candidateIds = result.patientIds().stream().flatMap(List::stream)
                .filter(Objects::nonNull).toList();
        Set<Integer> allowedIds = candidateIds.isEmpty()
                ? Set.of()
                : resolver.filterAllowedDemographics(loggedInInfo, candidateIds);
        // A patient column that is NULL or holds no patient number (an appointment booked for no
        // patient, an unmatched outer join) names no one the caller could be locked out of. As in
        // Query by Example, such a row stays for a caller with no patient restriction and is left
        // out for a restricted one; the restriction lookup runs only when such a row exists.
        boolean keepUnnamedRows = result.patientIds().stream().anyMatch(ids -> ids.contains(null))
                && !isPatientRestricted(resolver);
        List<Map<String, Object>> filtered = new ArrayList<>(rows.size());
        for (int i = 0; i < rows.size(); i++) {
            if (result.patientIds().get(i).stream()
                    .allMatch(id -> id == null ? keepUnnamedRows : allowedIds.contains(id))) {
                filtered.add(rows.get(i));
            }
        }
        return filtered;
    }

    /**
     * Whether the caller's patient access is narrower than the whole clinic: no general
     * {@code _demographic} read, a site or team privacy scope, or a patient lockout.
     */
    private boolean isPatientRestricted(ReportCohortAccessResolver resolver) {
        if (securityInfoManager == null) {
            return true;
        }
        return !securityInfoManager.hasPrivilege(loggedInInfo, "_demographic", SecurityInfoManager.READ, null)
                || resolver.resolveAllowedProviderNos(loggedInInfo).isPresent()
                || !PatientReadAccess.deniedPatients(securityInfoManager, loggedInInfo, "_demographic", SecurityInfoManager.READ).isEmpty();
    }

    private static Integer parseDemographicId(Object value) {
        if (!(value instanceof Number || value instanceof String)) {
            return null;
        }
        try {
            int id = Integer.parseInt(value.toString().trim());
            return id > 0 ? id : null;
        } catch (NumberFormatException _) {
            return null;
        }
    }

    /**
     * Validates both the indicator query and the drilldown query of an uploaded
     * {@link IndicatorTemplateXML} before persisting it.
     *
     * @param template   IndicatorTemplateXML parsed template to validate
     * @param properties Properties application properties providing the allowed schema name
     * @throws QueryByExampleValidationException if either query fails structural SQL validation
     */
    public static void validateIndicatorTemplateSql(IndicatorTemplateXML template, Properties properties)
            throws QueryByExampleValidationException {
        if (template == null) {
            throw new QueryByExampleValidationException("Indicator template is missing");
        }
        String previousProviderNo = template.getProviderNo();
        boolean appliedProbeProvider = false;
        if (previousProviderNo == null && (template.getLoggedInProvider() == null || template.getLoggedInProvider().isBlank())) {
            template.setProviderNo("0");
            appliedProbeProvider = true;
        }
        try {
            String indicatorSql = template.getIndicatorQuery();
            if (indicatorSql != null && !indicatorSql.isBlank()) {
                IndicatorQueryHandler indicatorHandler = new IndicatorQueryHandler();
                indicatorHandler.setParameters(template.getIndicatorParameters());
                indicatorHandler.setRanges(template.getIndicatorRanges());
                BoundQuery bound = indicatorHandler.buildBoundQuery(indicatorSql);
                validateBoundQuery(bound, properties, QueryByExampleSqlValidator::validateTemplateStatement);
            }
            String drilldownSql = template.getDrilldownQuery();
            if (drilldownSql != null && !drilldownSql.isBlank()) {
                DrilldownQueryHandler drilldownHandler = new DrilldownQueryHandler();
                drilldownHandler.setColumns(template.getDrilldownDisplayColumns());
                drilldownHandler.setParameters(template.getDrilldownParameters("validation"));
                drilldownHandler.setRanges(template.getDrilldownRanges());
                BoundQuery bound = drilldownHandler.buildBoundQuery(drilldownSql);
                validateBoundQuery(bound, properties, QueryByExampleSqlValidator::validateTemplateStatement);
                drilldownHandler.setColumns(template.getDrilldownExportColumns());
                BoundQuery export = drilldownHandler.buildBoundQuery(drilldownSql);
                validateBoundQuery(export, properties, QueryByExampleSqlValidator::validateTemplateStatement);
            }
        } catch (IllegalArgumentException e) {
            throw new QueryByExampleValidationException("Dashboard template contains an invalid range or parameter", e);
        } finally {
            if (appliedProbeProvider) {
                template.setProviderNo(null);
            }
        }
    }

    private static LegacyJdbcQuery.TrustedSql validateBoundQuery(
            BoundQuery bound, Properties properties, StatementValidator validator)
            throws QueryByExampleValidationException {
        try {
            try {
                return validator.validate(bound.sql(), properties);
            } catch (QueryByExampleValidationException e) {
                // Only fall back on genuine JSqlParser syntax/lookahead failures (e.g., BETWEEN DATE_SUB/STR_TO_DATE),
                // NEVER on policy violations such as hidden-column exclusions, denied tables, or unsafe functions.
                if (!(e.getCause() instanceof JSQLParserException)) {
                    throw e;
                }
                for (String expr : bound.inlinedExpressions()) {
                    if (!isPureScalarExpression(expr)) {
                        throw e;
                    }
                    validator.validate("SELECT (" + expr + ")", properties);
                }
                String candidate = bound.validationSql();
                List<String> extractedDateCalls = new ArrayList<>();
                String normalized = extractPureStrToDateCalls(candidate, extractedDateCalls);
                if (bound.inlinedExpressions().isEmpty() && extractedDateCalls.isEmpty()) {
                    throw e;
                }
                for (String expr : extractedDateCalls) {
                    validator.validate("SELECT (" + expr + ")", properties);
                }
                validator.validate(normalized, properties);
                return LegacyJdbcQuery.trustedReportSelectSql(bound.sql());
            }
        } catch (QueryByExampleValidationException e) {
            throw e;
        } catch (SQLException e) {
            throw new QueryByExampleValidationException(e.getMessage(), e);
        }
    }

    /**
     * Verifies that {@code expr} parses as a standalone scalar expression containing no column
     * references, table references, wildcards, or subqueries so normalizing it to {@code ?}
     * cannot hide column or table reads from {@link QueryByExampleSqlValidator}.
     */
    private static boolean isPureScalarExpression(String expr) {
        if (expr == null || expr.isBlank()) {
            return false;
        }
        try {
            Statement parsed = MariaDbSqlParser.parse("SELECT (" + expr + ")");
            if (!(parsed instanceof Select select)) {
                return false;
            }
            final boolean[] referencesData = {false};
            var inspector = new MariaDbSqlParser.TableFinder() {
                @Override
                public <S> Void visit(net.sf.jsqlparser.schema.Column column, S context) {
                    referencesData[0] = true;
                    return null;
                }

                @Override
                public <S> Void visit(Table table, S context) {
                    referencesData[0] = true;
                    return null;
                }

                @Override
                public <S> Void visit(AllColumns allColumns, S context) {
                    referencesData[0] = true;
                    return null;
                }

                @Override
                public <S> Void visit(AllTableColumns allTableColumns, S context) {
                    referencesData[0] = true;
                    return null;
                }

                @Override
                public <S> Void visit(ParenthesedSelect subSelect, S context) {
                    referencesData[0] = true;
                    return null;
                }
            };
            inspector.getTables((Statement) select);
            return !referencesData[0];
        } catch (JSQLParserException | RuntimeException _) {
            return false;
        }
    }

    /**
     * Extracts balanced {@code STR_TO_DATE(...)} calls outside quoted strings, backtick identifiers,
     * and SQL comments, replacing only pure scalar (column-free, subquery-free) calls with {@code ?}
     * so JSqlParser's {@code BETWEEN} lookahead can parse the outer query without hiding any column read.
     */
    private static String extractPureStrToDateCalls(String sql, List<String> extracted) {
        java.util.Objects.requireNonNull(sql, "sql");
        String lower = asciiLower(sql);
        StringBuilder out = new StringBuilder(sql.length());
        int i = 0;
        while (i < sql.length()) {
            char c = sql.charAt(i);
            int skip = skipQuotedOrComment(sql, i);
            if (skip > i) {
                out.append(sql, i, skip);
                i = skip;
                continue;
            }
            if (lower.startsWith("str_to_date", i)
                    && (i == 0 || (!Character.isLetterOrDigit(sql.charAt(i - 1)) && sql.charAt(i - 1) != '_'))) {
                int p = i + "str_to_date".length();
                while (p < sql.length() && Character.isWhitespace(sql.charAt(p))) {
                    p++;
                }
                if (p < sql.length() && sql.charAt(p) == '(') {
                    int end = findBalancedParenEnd(sql, p);
                    if (end > p) {
                        String call = sql.substring(i, end + 1);
                        if (isPureScalarExpression(call)) {
                            extracted.add(call);
                            out.append('?');
                            i = end + 1;
                            continue;
                        }
                    }
                }
            }
            out.append(c);
            i++;
        }
        return out.toString();
    }

    private static int findBalancedParenEnd(String sql, int openParenIndex) {
        int depth = 0;
        int i = openParenIndex;
        while (i < sql.length()) {
            int skip = skipQuotedOrComment(sql, i);
            if (skip > i) {
                i = skip;
                continue;
            }
            char c = sql.charAt(i);
            if (c == '(') {
                depth++;
            } else if (c == ')') {
                depth--;
                if (depth == 0) {
                    return i;
                }
            }
            i++;
        }
        return -1;
    }

    /**
     * Advances past a single-quoted string, double-quoted string/identifier, backtick identifier,
     * or SQL comment starting at {@code pos}, returning the index immediately after it (or {@code pos}
     * if none starts there).
     */
    private static int skipQuotedOrComment(String sql, int pos) {
        int len = sql.length();
        char c = sql.charAt(pos);
        if (c == '\'' || c == '"' || c == '`') {
            int i = pos + 1;
            while (i < len) {
                char cur = sql.charAt(i);
                if (cur == '\\' && c != '`' && i + 1 < len) {
                    i += 2;
                    continue;
                }
                if (cur == c) {
                    if (i + 1 < len && sql.charAt(i + 1) == c) {
                        i += 2;
                        continue;
                    }
                    return i + 1;
                }
                i++;
            }
            return len;
        }
        if (c == '/' && pos + 1 < len && sql.charAt(pos + 1) == '*') {
            int close = sql.indexOf("*/", pos + 2);
            return close >= 0 ? close + 2 : len;
        }
        if ((c == '-' && pos + 1 < len && sql.charAt(pos + 1) == '-') || c == '#') {
            int nl = sql.indexOf('\n', pos + 1);
            return nl >= 0 ? nl + 1 : len;
        }
        return pos;
    }

    private static String asciiLower(String value) {
        if (value == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder(value.length());
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            sb.append(c >= 'A' && c <= 'Z' ? (char) (c + 32) : c);
        }
        return sb.toString();
    }

    /**
     * Builds a parameterized {@link BoundQuery} from a template SQL string, replacing
     * dynamic and literal placeholders with JDBC {@code ?} bind markers in exact
     * left-to-right occurrence order.
     *
     * @param query String raw SQL template
     * @return BoundQuery parameterized SQL and ordered JDBC bind values
     */
    public BoundQuery buildBoundQuery(String query) {
        String working = filterQueryString(query);
        if (this.getColumns() != null) {
            working = this.addColumns(working);
        }
        Map<String, Parameter> paramLookup = indexParameters(this.getParameters());
        Map<String, RangeInterface> rangeLookup = indexRanges(this.getRanges());

        StringBuilder sql = new StringBuilder(working.length());
        StringBuilder validationSql = new StringBuilder(working.length());
        List<Object> bindParams = new ArrayList<>();
        List<String> inlinedExpressions = new ArrayList<>();
        Matcher matcher = ANY_PLACEHOLDER.matcher(working);
        int cursor = 0;
        for (int start = 0; start < working.length();) {
            int next = skipQuotedOrComment(working, start);
            if (next > start) {
                char delimiter = working.charAt(start);
                if ((delimiter == '\'' || delimiter == '"') && working.charAt(next - 1) == delimiter) {
                    String bound = bindQuotedLiteral(working.substring(start + 1, next - 1),
                            delimiter, paramLookup, rangeLookup);
                    if (bound != null) {
                        sql.append(working, cursor, start).append('?');
                        validationSql.append(working, cursor, start).append('?');
                        bindParams.add(bound);
                        cursor = next;
                    }
                }
                start = next;
                continue;
            }
            if (working.charAt(start) != '$' || !matcher.region(start, working.length()).lookingAt()) {
                start++;
                continue;
            }

            int end = matcher.end();
            String key = asciiLower(matcher.group(1));
            Parameter parameter = paramLookup.get(key);
            RangeInterface range = rangeLookup.get(key);
            if (parameter != null || range != null) {
                sql.append(working, cursor, start);
                validationSql.append(working, cursor, start);
                if (parameter != null && "excludedpatient".equals(key)) {
                    appendIntegerInList(singleValue(parameter.getValue()), sql, validationSql, bindParams);
                } else if (parameter != null && parameter.getValue() != null && parameter.getValue().length > 1) {
                    appendStringInList(parameter.getValue(), sql, validationSql, bindParams);
                } else if (parameter != null && ("provider".equals(key) || "sharedmetriclabel".equals(key))) {
                    sql.append('?');
                    validationSql.append('?');
                    bindParams.add(scalarParameterValue(key, parameter));
                } else {
                    String value = parameter != null ? singleValue(parameter.getValue()) : range.getValue();
                    appendSingleConfiguredValue(value, sql, validationSql, bindParams, inlinedExpressions);
                }
                cursor = end;
            }
            start = end;
        }
        sql.append(working, cursor, working.length());
        validationSql.append(working, cursor, working.length());
        return new BoundQuery(sql.toString(), bindParams, validationSql.toString(), inlinedExpressions);
    }

    private static String bindQuotedLiteral(String text, char delimiter, Map<String, Parameter> parameters,
                                             Map<String, RangeInterface> ranges) {
        Matcher matcher = ANY_PLACEHOLDER.matcher(text);
        StringBuilder value = new StringBuilder(text.length());
        int cursor = 0;
        while (matcher.find()) {
            String key = asciiLower(matcher.group(1));
            Parameter parameter = parameters.get(key);
            RangeInterface range = ranges.get(key);
            if (parameter == null && range == null) {
                continue;
            }
            if (parameter != null && ("excludedpatient".equals(key)
                    || parameter.getValue() != null && parameter.getValue().length > 1)) {
                throw new IllegalArgumentException("A SQL string cannot contain a list placeholder");
            }
            value.append(unescapeSqlLiteral(text.substring(cursor, matcher.start()), delimiter));
            String raw = parameter == null ? range.getValue() : scalarParameterValue(key, parameter);
            value.append(raw == null ? "" : raw);
            cursor = matcher.end();
        }
        return cursor == 0 ? null : value.append(unescapeSqlLiteral(text.substring(cursor), delimiter)).toString();
    }

    private static String scalarParameterValue(String key, Parameter parameter) {
        String raw = singleValue(parameter.getValue());
        if ("provider".equals(key) && !raw.isEmpty()) {
            String validated = IndicatorTemplateXML.validateProviderNo(raw, true);
            return validated == null ? "" : validated;
        }
        return "sharedmetriclabel".equals(key) ? raw : raw.trim();
    }

    private static void appendSingleConfiguredValue(String rawValue, StringBuilder sql, StringBuilder validationSql,
                                                     List<Object> bindParams, List<String> inlinedExpressions) {
        String trimmed = rawValue == null ? "" : rawValue.trim();
        if (isSingleQuotedSqlLiteral(trimmed)) {
            sql.append('?');
            validationSql.append('?');
            bindParams.add(unescapeSqlLiteral(trimmed.substring(1, trimmed.length() - 1), '\''));
        } else if (PLAIN_NUMBER.matcher(trimmed).matches()) {
            // MariaDB/H2 INTERVAL clauses take an integer literal; bind all other numeric literals as JDBC parameters.
            if (INTERVAL_PREFIX.matcher(sql).matches() && PLAIN_POSITIVE_INT.matcher(trimmed).matches()) {
                sql.append(trimmed);
                validationSql.append(trimmed);
            } else {
                sql.append('?');
                validationSql.append('?');
                bindParams.add(numericBindValue(trimmed));
            }
        } else {
            sql.append(trimmed);
            validationSql.append('?');
            if (!trimmed.isEmpty()) {
                inlinedExpressions.add(trimmed);
            }
        }
    }

    private static Number numericBindValue(String number) {
        if (!number.contains(".")) {
            try {
                return Long.valueOf(number);
            } catch (NumberFormatException _) {
                // Preserve an exact integer outside the range of a JDBC long.
            }
        }
        return new BigDecimal(number);
    }

    private static void appendIntegerInList(String raw, StringBuilder sql, StringBuilder validationSql, List<Object> bindParams) {
        String stripped = raw == null ? "" : raw.trim();
        if (stripped.startsWith("(") && stripped.endsWith(")")) {
            stripped = stripped.substring(1, stripped.length() - 1);
        }
        List<Integer> ids = new ArrayList<>();
        if (!stripped.isBlank()) {
            for (String token : stripped.split(",", -1)) {
                try {
                    ids.add(Integer.valueOf(token.trim()));
                } catch (NumberFormatException _) {
                    throw new IllegalArgumentException("Excluded patient IDs must be 32-bit integers");
                }
            }
        }
        if (ids.isEmpty()) {
            ids.add(-1);
        }
        sql.append('(');
        validationSql.append('(');
        for (int i = 0; i < ids.size(); i++) {
            if (i > 0) {
                sql.append(',');
                validationSql.append(',');
            }
            sql.append('?');
            validationSql.append('?');
            bindParams.add(ids.get(i));
        }
        sql.append(')');
        validationSql.append(')');
    }

    private static void appendStringInList(String[] values, StringBuilder sql, StringBuilder validationSql, List<Object> bindParams) {
        sql.append('(');
        validationSql.append('(');
        for (int i = 0; i < values.length; i++) {
            if (i > 0) {
                sql.append(',');
                validationSql.append(',');
            }
            sql.append('?');
            validationSql.append('?');
            bindParams.add(values[i] == null ? "" : values[i].trim());
        }
        sql.append(')');
        validationSql.append(')');
    }

    private static String singleValue(String[] values) {
        if (values == null || values.length == 0 || values[0] == null) {
            return "";
        }
        return values[0].trim();
    }

    private static Map<String, Parameter> indexParameters(List<Parameter> params) {
        if (params == null) {
            return Map.of();
        }
        Map<String, Parameter> map = new HashMap<>();
        for (Parameter parameter : params) {
            if (parameter != null && parameter.getId() != null) {
                map.putIfAbsent(asciiLower(parameter.getId().trim()), parameter);
            }
        }
        return map;
    }

    private static Map<String, RangeInterface> indexRanges(List<RangeInterface> rangeList) {
        if (rangeList == null) {
            return Map.of();
        }
        Map<String, RangeInterface> map = new HashMap<>();
        for (RangeInterface range : rangeList) {
            if (range != null && range.getId() != null) {
                String className = range.getClass().getSimpleName();
                String prefix = RangeInterface.Limit.RangeUpperLimit.name().equals(className)
                        ? IndicatorTemplateXML.RangeType.upperLimit.name()
                        : IndicatorTemplateXML.RangeType.lowerLimit.name();
                String key = asciiLower(prefix + "." + range.getId().trim());
                map.putIfAbsent(key, range);
            }
        }
        return map;
    }

    private static boolean isSingleQuotedSqlLiteral(String text) {
        if (text.length() < 2 || text.charAt(0) != '\'' || text.charAt(text.length() - 1) != '\'') {
            return false;
        }
        for (int i = 1; i < text.length() - 1; i++) {
            char c = text.charAt(i);
            if (c == '\\') {
                if (i + 1 >= text.length() - 1) {
                    return false;
                }
                i++;
            } else if (c == '\'') {
                if (i + 1 < text.length() - 1 && text.charAt(i + 1) == '\'') {
                    i++;
                } else {
                    return false;
                }
            }
        }
        return true;
    }

    private static String unescapeSqlLiteral(String inner, char delimiter) {
        StringBuilder out = new StringBuilder(inner.length());
        for (int i = 0; i < inner.length(); i++) {
            char c = inner.charAt(i);
            if (c == delimiter && i + 1 < inner.length() && inner.charAt(i + 1) == delimiter) {
                out.append(delimiter);
                i++;
            } else if (c == '\\' && i + 1 < inner.length()) {
                out.append(inner.charAt(i + 1));
                i++;
            } else {
                out.append(c);
            }
        }
        return out.toString();
    }

    /**
     * Retained for legacy substitution parity tests; production execution uses {@link #buildBoundQuery(String)}.
     */
    protected String buildQuery(String query) {
        String queryString = filterQueryString(query);

        if (this.getColumns() != null) {
            queryString = this.addColumns(queryString);
        }

        if (this.getParameters() != null) {
            queryString = this.addParameters(this.getParameters(), queryString);
        }

        if (this.getRanges() != null) {
            queryString = this.addRanges(this.getRanges(), queryString);
        }

        return queryString;
    }

    protected String filterQueryString(String queryString) {
        queryString = BLOCK_COMMENT.matcher(queryString).replaceAll("");
        StringBuilder stringBuilder = new StringBuilder();
        String[] lines = queryString.split("\\r?\\n");
        for (String rawLine : lines) {
            String line = rawLine.trim();
            if (!line.startsWith("--") && !line.isEmpty() && !line.startsWith("#")) {
                line = line.replaceAll("[?:]", "");
                stringBuilder.append(line).append(' ');
            }
        }
        if (!stringBuilder.isEmpty()) {
            stringBuilder.deleteCharAt(stringBuilder.length() - 1);
        }
        return stringBuilder.toString();
    }

    public String addParameters(List<Parameter> parameters, String query) {
        String newQuery = query;
        for (Parameter parameter : parameters) {
            String key = parameter.getId().trim();
            String value = parseParameterValue(parameter.getValue());
            String placeHolder = PLACE_HOLDER_PATTERN.replace("##", key);
            newQuery = newQuery.replaceAll(placeHolder, Matcher.quoteReplacement(value));
        }
        return newQuery;
    }

    public String addRanges(List<RangeInterface> ranges, String query) {
        String newQuery = query;
        for (RangeInterface range : ranges) {
            String className = range.getClass().getSimpleName();
            String key = range.getId().trim();
            String value = range.getValue();
            if (RangeInterface.Limit.RangeUpperLimit.name().equals(className)) {
                key = IndicatorTemplateXML.RangeType.upperLimit.name() + "\\." + key;
            }
            if (RangeInterface.Limit.RangeLowerLimit.name().equals(className)) {
                key = IndicatorTemplateXML.RangeType.lowerLimit.name() + "\\." + key;
            }
            String placeHolder = PLACE_HOLDER_PATTERN.replace("##", key);
            newQuery = newQuery.replaceAll(placeHolder, Matcher.quoteReplacement(value));
        }
        return newQuery;
    }

    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    protected String addColumns(String query) {
        if (this.getColumns() == null || this.getColumns().isEmpty()) {
            return query;
        }
        int from = outerFrom(query);
        if (from < 0) {
            logger.warn("Dashboard column projection has no outer FROM clause");
            return query;
        }
        StringBuilder stringBuilder = new StringBuilder("SELECT ");
        for (Column column : this.getColumns()) {
            String safeTitle = column.getTitle() == null ? ""
                    : column.getTitle().replace("\\", "\\\\").replace("'", "''");
            stringBuilder.append(column.getName()).append(" AS '").append(safeTitle).append("',");
        }
        stringBuilder.deleteCharAt(stringBuilder.length() - 1);
        return stringBuilder + " " + query.substring(from);
    }

    private static int outerFrom(String query) {
        Matcher matcher = FROM_KEYWORD.matcher(query).useTransparentBounds(true);
        int depth = 0;
        for (int start = 0; start < query.length();) {
            int next = skipQuotedOrComment(query, start);
            if (next > start) {
                start = next;
                continue;
            }
            switch (query.charAt(start)) {
                case '(' -> depth++;
                case ')' -> depth--;
                case 'f', 'F' -> {
                    if (depth == 0 && matcher.region(start, query.length()).lookingAt()) {
                        return start;
                    }
                }
                default -> { }
            }
            start++;
        }
        return -1;
    }

    protected static String parseParameterValue(String[] values) {
        if (values == null || values.length == 0) {
            return "";
        }
        if (values.length > 1) {
            StringBuilder stringBuilder = new StringBuilder("(");
            for (String value : values) {
                stringBuilder.append("'").append(escapeSqlStringLiteral(value)).append("',");
            }
            stringBuilder.deleteCharAt(stringBuilder.length() - 1);
            stringBuilder.append(")");
            return stringBuilder.toString();
        }
        return values[0] == null ? "" : values[0].trim();
    }

    private static String escapeSqlStringLiteral(String value) {
        if (value == null) {
            return "";
        }
        return value.trim().replace("\\", "\\\\").replace("'", "''");
    }

    public List<Parameter> getParameters() {
        return parameters;
    }

    public void setParameters(List<Parameter> parameters) {
        this.parameters = parameters;
    }

    public List<RangeInterface> getRanges() {
        return ranges;
    }

    public void setRanges(List<RangeInterface> ranges) {
        this.ranges = ranges;
    }

    public List<Column> getColumns() {
        return columns;
    }

    public void setColumns(List<Column> columns) {
        this.columns = columns;
    }

    public List<DrillDownAction> getActions() {
        return actions;
    }

    public void setActions(List<DrillDownAction> actions) {
        this.actions = actions;
    }

    public String getQuery() {
        if (query == null) {
            return "";
        }
        return query;
    }

    public void setQuery(String query) {
        this.query = query;
    }

    protected void setBoundQuery(BoundQuery boundQuery) {
        this.boundQuery = boundQuery;
    }

    public BoundQuery getBoundQuery() {
        return boundQuery;
    }

    public LoggedInInfo getLoggedInInfo() {
        return loggedInInfo;
    }

    public void setLoggedInInfo(LoggedInInfo loggedInInfo) {
        this.loggedInInfo = loggedInInfo;
    }

    public List<?> getResultList() {
        return queryResultList;
    }

    public List<?> getQueryResultList() {
        return queryResultList;
    }

    protected void setQueryResultList(List<?> queryResultList) {
        this.queryResultList = queryResultList;
    }
}
