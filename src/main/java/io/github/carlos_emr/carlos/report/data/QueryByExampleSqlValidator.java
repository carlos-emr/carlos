/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 * Modifications made by CARLOS Contributors in 2026: enforce CDS maintenance and disclosure compatibility.
 */
package io.github.carlos_emr.carlos.report.data;

import java.io.IOException;
import java.sql.SQLException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Properties;
import java.util.Set;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.google.common.base.Ascii;
import io.github.carlos_emr.carlos.db.LegacyJdbcQuery;
import io.github.carlos_emr.carlos.utility.MariaDbSqlParser;
import net.sf.jsqlparser.JSQLParserException;
import net.sf.jsqlparser.expression.AnalyticExpression;
import net.sf.jsqlparser.expression.Expression;
import net.sf.jsqlparser.expression.Function;
import net.sf.jsqlparser.expression.MySQLGroupConcat;
import net.sf.jsqlparser.expression.NextValExpression;
import net.sf.jsqlparser.expression.StringValue;
import net.sf.jsqlparser.expression.UserVariable;
import net.sf.jsqlparser.expression.WindowDefinition;
import net.sf.jsqlparser.expression.WindowElement;
import net.sf.jsqlparser.schema.Column;
import net.sf.jsqlparser.schema.Table;
import net.sf.jsqlparser.statement.Statement;
import net.sf.jsqlparser.statement.piped.FromQuery;
import net.sf.jsqlparser.statement.select.AllColumns;
import net.sf.jsqlparser.statement.select.AllTableColumns;
import net.sf.jsqlparser.statement.select.FromItem;
import net.sf.jsqlparser.statement.select.GroupByElement;
import net.sf.jsqlparser.statement.select.LateralSubSelect;
import net.sf.jsqlparser.statement.select.Limit;
import net.sf.jsqlparser.statement.select.OrderByElement;
import net.sf.jsqlparser.statement.select.ParenthesedSelect;
import net.sf.jsqlparser.statement.select.PlainSelect;
import net.sf.jsqlparser.statement.select.Select;
import net.sf.jsqlparser.statement.select.SelectVisitor;
import net.sf.jsqlparser.statement.select.SetOperationList;
import net.sf.jsqlparser.statement.select.TableStatement;
import net.sf.jsqlparser.statement.select.Values;
import net.sf.jsqlparser.statement.select.WithItem;

/**
 * Fail-closed SQL validation for Query by Example and Report by Template.
 *
 * <p>Accepted input is one non-locking, non-output {@code SELECT} whose table
 * references are unqualified or belong to the configured application schema.
 * Comments, stacked statements, write/control keywords and prohibited database functions are
 * rejected. Report by Template supports set operations for existing template definitions and
 * checks every referenced table and hidden column against the reporting grants.</p>
 *
 * <p>A {@code SELECT} may begin with a {@code WITH} clause. A name that the clause defines is read
 * as that common table expression, not as a table, only where the database reads it so: unqualified,
 * spelled exactly as defined, and in the clause's scope. The query of each common table expression is
 * checked like any other, so a table it reads is checked where it is read (#6942).</p>
 *
 * @since 2026-08-06
 */
public final class QueryByExampleSqlValidator {
    public static final int MAX_SQL_CHARACTERS = 16_384;

    private static final Pattern LOCKING_SELECT = Pattern.compile(
            "\\bfor\\s+(?:update|share)\\b|\\block\\s+in\\s+share\\s+mode\\b",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern OUTPUT_OR_PROCEDURE_OPERATION = Pattern.compile(
            "\\b(?:into|procedure)\\b", Pattern.CASE_INSENSITIVE);

    private static final Pattern SELECT_KEYWORD = Pattern.compile("\\bselect\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern PROHIBITED_FUNCTION = Pattern.compile(
            "\\b(?:sleep|benchmark|get_lock|release_lock|release_all_locks|is_free_lock|is_used_lock"
                    + "|master_pos_wait|master_gtid_wait|load_file)\\s*\\(",
            Pattern.CASE_INSENSITIVE);
    /** Quoted text, a run of name characters, or any other single character. Only spaces are left out. */
    private static final Pattern SQL_WORD = Pattern.compile(
            "'[^']*'|\"[^\"]*\"|`[^`]*`|[\\w$\\x80-\\x{10FFFF}]+|\\S");

    /**
     * Tables containing reusable authentication material, private cryptographic keys, live
     * HTTP session identifiers or integration configuration. Query-by-Example is a reporting
     * surface, so even administrators must use the purpose-built management flows rather than
     * exporting these records as report data.
     *
     * <p>This list must name exactly the tables that {@code db/reporting/carlos_report_grants.sql}
     * classifies as {@code restricted}: the database never grants them to the reporting account,
     * and this application-level check refuses them before a query is sent, as defense in depth.
     * {@code QueryByExampleReportingClassificationUnitTest} keeps the two in step (issue #3372).</p>
     */
    static final Set<String> SECURITY_SENSITIVE_TABLES = Set.of(
            "appdefinition",
            "appointmentsearch",
            "appuser",
            "casemgmt_note_lock",
            "cds_export_attempt",
            "cds_export_event",
            "cds_export_held_patient",
            "cds_export_run",
            "cds_import_admission",
            "cds_import_checkpoint",
            "cds_import_dependency",
            "cds_import_diagnostic",
            "cds_import_event",
            "cds_import_field",
            "cds_import_file",
            "cds_import_file_reference",
            "cds_import_identity",
            "cds_import_lineage",
            "cds_import_patient",
            "cds_import_preparation",
            "cds_import_review",
            "cds_import_run",
            "cds_import_unit",
            "cds_import_upload",
            "cds_laboratory_result",
            "clinical_program_referral",
            "cms_context_log",
            "cms_context_session",
            "dhdr_config",
            "dhdr_consent_override",
            "dhdr_transaction_log",
            "dhdr_viewlet_attempt",
            "emailattachment",
            "emailconfig",
            "emaillog",
            "ereferral_audit_log",
            "ereferral_communication",
            "ereferral_config",
            "ereferral_credential_vault",
            "ereferral_message_log",
            "ereferral_questionnaire_response",
            "ereferral_request",
            "fax_config",
            "fhir_smart_audit_log",
            "forminvoice",
            "fhir_smart_authorization",
            "fhir_smart_client",
            "fhir_smart_config",
            "fhir_smart_jti_replay",
            "fhir_smart_launch_context",
            "fhir_smart_signing_key",
            "hrm_alert_event",
            "hrm_poll_item",
            "hrm_poll_lock",
            "hrm_poll_run",
            "hrm_sftp_config",
            "labmeasurementfilingqueue",
            "mobile_authorization",
            "mobile_client",
            "mobile_device",
            "mobile_proof",
            "mobile_revocation",
            "native_form_answer",
            "native_form_binding",
            "native_form_delivery",
            "native_form_draft",
            "native_form_instance",
            "native_form_ledger",
            "native_form_note",
            "native_form_release",
            "native_form_revision",
            "native_form_source",
            "oceansetting",
            "o19_imported_signature_owner",
            "olis_alert_event",
            "olis_config",
            "olis_consent_override_log",
            "olis_poll_lock",
            "olis_poll_run",
            "olis_provider_poll_state",
            "olis_request_nomenclature",
            "olis_result_nomenclature",
            "olis_transaction_log",
            "oneid_account_link",
            "oneid_account_link_history",
            "oneid_auth_attempt",
            "oneid_browser_grant",
            "oneid_consumed_token_jti",
            "oneid_gateway_transaction_log",
            "oneid_notification_outbox",
            "oneid_profile_config",
            "oneid_security_audit",
            "oneid_security_epoch",
            "oneid_token_cleanup_queue",
            "oneid_uao_authority",
            "oscarcommlocations",
            "oscarjob",
            "oscarkeys",
            "pagemonitor",
            "phone_number_original",
            "professionalspecialists",
            "property",
            "publickeys",
            "legacyidentifierreview",
            "report_date",
            "rx_submission_receipt",
            "security",
            "securityarchive",
            "securitytoken",
            "serviceaccesstoken",
            "serviceclient",
            "serviceoauthnonce",
            "servicerequesttoken",
            "studylogin");

    /**
     * Reporting-safe built-ins. Anything not listed is rejected so stored functions and
     * newly introduced vendor functions cannot silently cross the validation boundary.
     */
    private static final Set<String> ALLOWED_FUNCTIONS = Set.of(
            "abs", "acos", "adddate", "addtime", "ascii", "asin", "atan", "atan2", "avg",
            "bin", "bit_and", "bit_length", "bit_or", "bit_xor", "ceil", "ceiling", "char_length",
            "character_length", "coalesce", "concat", "concat_ws", "conv", "convert", "convert_tz", "cos", "cot",
            "count", "crc32", "curdate", "current_date", "current_time", "current_timestamp", "curtime",
            "date", "date_add", "date_format", "date_sub", "datediff", "day", "dayname", "dayofmonth",
            "dayofweek", "dayofyear", "degrees", "elt", "exp", "field", "find_in_set", "floor", "format",
            "from_base64", "from_days", "from_unixtime", "get_format", "greatest", "hex", "hour", "if",
            "ifnull", "instr", "lcase", "least", "left", "length", "ln", "localtime", "localtimestamp",
            "locate", "log", "log10", "log2", "lower", "ltrim", "makedate", "maketime", "max",
            "md5", "microsecond", "mid", "min", "minute", "mod", "month", "monthname", "now", "nullif",
            "oct", "octet_length", "ord", "period_add", "period_diff", "pi", "pow", "power", "quarter",
            "quote", "radians", "rand", "replace", "reverse", "right", "round", "rtrim", "sec_to_time",
            "second", "sha", "sha1", "sha2", "sign", "sin", "soundex", "sqrt",
            "std", "stddev", "stddev_pop", "stddev_samp", "str_to_date", "strcmp", "subdate", "substr",
            "substring", "substring_index", "subtime", "sum", "sysdate", "tan", "time", "time_format",
            "time_to_sec", "timediff", "timestamp", "timestampadd", "timestampdiff", "to_base64", "to_days",
            "trim", "truncate", "ucase", "unhex", "unix_timestamp", "upper", "utc_date", "utc_time",
            "utc_timestamp", "variance", "var_pop", "var_samp", "week", "weekday", "weekofyear", "year",
            "yearweek", "cume_dist", "dense_rank", "first_value", "lag", "last_value", "lead", "nth_value",
            "ntile", "percent_rank", "rank", "row_number");

    private QueryByExampleSqlValidator() {
    }

    /** Shared recognition of side-effect-free built-ins; does not change reporting SQL policy. */
    public static boolean isKnownReadOnlyBuiltin(String name) {
        return name != null && ALLOWED_FUNCTIONS.contains(name.toLowerCase(Locale.ROOT));
    }

    /**
     * Recognizes the unquoted, unqualified aggregate that JSqlParser 5.4 represents as a
     * {@link Function} instead of a {@link MySQLGroupConcat}. Reporting and CDS admission
     * must still inspect the arguments and ORDER BY expressions under their respective policies.
     *
     * @param function parsed function call
     * @return whether the call has the supported GROUP_CONCAT syntax
     */
    public static boolean isSupportedGroupConcat(Function function) {
        String name = function.getName();
        if (name == null || !Ascii.equalsIgnoreCase("GROUP_CONCAT", name) || function.getParameters() == null
                || function.getLimit() != null || function.getHavingClause() != null
                || function.getNamedParameters() != null || function.getChainedParameters() != null
                || function.getAttribute() != null || function.getKeep() != null) {
            return false;
        }
        List<Function.KeywordArgument> keywords = function.getKeywordArguments();
        return keywords == null || (keywords.size() == 1
                && keywords.getFirst().getKeyword() != null
                && Ascii.equalsIgnoreCase("SEPARATOR", keywords.getFirst().getKeyword())
                && keywords.getFirst().getExpression() instanceof StringValue);
    }

    /**
     * Validates SQL and expands supported import-table wildcards for the trusted JDBC boundary.
     *
     * @param sql request-submitted SQL to validate
     * @param properties application properties containing a non-blank {@code db_name}
     * @return the validated report projection represented as {@link LegacyJdbcQuery.TrustedSql}
     * @throws QueryByExampleValidationException if the SQL is empty, cannot be parsed,
     *         is not one allowed {@code SELECT}, or references an unapproved schema or operation
     */
    public static LegacyJdbcQuery.TrustedSql validate(String sql, Properties properties)
            throws QueryByExampleValidationException {
        return validate(sql, properties, false);
    }

    /** Validates one template statement after its placeholders are converted to JDBC parameters. */
    public static LegacyJdbcQuery.TrustedSql validateTemplateStatement(String sql, Properties properties)
            throws QueryByExampleValidationException {
        return validate(sql, properties, true);
    }

    private static LegacyJdbcQuery.TrustedSql validate(String sql, Properties properties, boolean template)
            throws QueryByExampleValidationException {
        validateSqlText(sql);
        Select select = parseSingleSelect(sql, template);
        String syntax = stripQuotedSections(sql);
        rejectUnsafeTextOperations(syntax);
        var sources = rejectUnsafeExpressionsAndTables(select, applicationSchema(properties), syntax, template);
        try {
            // Template uploads run offline. Only a statement with a star needs to ask
            // its reporting connection which columns the account may read.
            String preview = new OscarReportProjection(null, sources.cteReferences).expand(sql, sources.queryBlocks);
            var validated = trusted(preview, template);
            requireSameWords(sql, select);
            if (!sources.wildcard) return validated;
            return validated.withReportProjection(connection -> {
                var projection = new OscarReportProjection(connection, sources.cteReferences);
                return trusted(projection.expand(sql, sources.queryBlocks), template);
            });
        } catch (QueryByExampleValidationException e) {
            throw e;
        } catch (SQLException e) {
            throw new QueryByExampleValidationException(e.getMessage(), e);
        }
    }

    private static LegacyJdbcQuery.TrustedSql trusted(String sql, boolean template) throws SQLException {
        // Only templates can start with WITH. The parser checked the entire statement
        // and each common table expression as a SELECT before wildcard expansion.
        return template ? LegacyJdbcQuery.trustedParsedReportSelectSql(sql) : LegacyJdbcQuery.trustedSelectSql(sql);
    }

    private static void validateSqlText(String sql) throws QueryByExampleValidationException {
        if (sql == null) {
            throw new QueryByExampleValidationException("SQL query must not be empty");
        }
        if (sql.length() > MAX_SQL_CHARACTERS) {
            throw new QueryByExampleValidationException("SQL query exceeds the allowed length");
        }
        if (sql.isBlank()) {
            throw new QueryByExampleValidationException("SQL query must not be empty");
        }
    }

    private static Select parseSingleSelect(String sql, boolean template) throws QueryByExampleValidationException {
        Statement statement;
        try {
            statement = MariaDbSqlParser.parse(sql);
        } catch (JSQLParserException | RuntimeException e) {
            throw new QueryByExampleValidationException("The query could not be parsed as a single SELECT", e);
        }

        if (!(statement instanceof Select select) || (!template && containsSetOperation(select))) {
            throw new QueryByExampleValidationException(
                    template ? "Only SELECT statements are allowed" : "Only one SELECT statement is allowed");
        }
        return select;
    }

    private static void rejectUnsafeTextOperations(String sqlWithoutQuotedSections)
            throws QueryByExampleValidationException {
        if (LOCKING_SELECT.matcher(sqlWithoutQuotedSections).find()) {
            throw new QueryByExampleValidationException("Locking SELECT statements are not allowed");
        }
        if (OUTPUT_OR_PROCEDURE_OPERATION.matcher(sqlWithoutQuotedSections).find()) {
            throw new QueryByExampleValidationException("SELECT output operations are not allowed");
        }
    }

    static String applicationSchema(Properties properties) throws QueryByExampleValidationException {
        String configuredName = properties == null ? null : properties.getProperty("db_name");
        if (configuredName == null || configuredName.isBlank()) {
            throw new QueryByExampleValidationException("The application database schema is not configured");
        }
        String schema = configuredName.split("\\?", 2)[0].trim();
        if (schema.isEmpty()) {
            throw new QueryByExampleValidationException("The application database schema is not configured");
        }
        return unquoteIdentifier(schema);
    }

    private static SqlSafetyVisitor rejectUnsafeExpressionsAndTables(
            Select select, String applicationSchema, String syntax, boolean template)
            throws QueryByExampleValidationException {
        SqlSafetyVisitor visitor = new SqlSafetyVisitor();
        try {
            visitor.getTables((Statement) select);
        } catch (RuntimeException e) {
            throw new QueryByExampleValidationException("The query table references could not be validated", e);
        }
        if (visitor.outputOperation) {
            throw new QueryByExampleValidationException("SELECT output operations are not allowed");
        }
        if (visitor.nonSelectCommonTableExpression) {
            throw new QueryByExampleValidationException("Only SELECT statements are allowed");
        }
        if (visitor.lockingOperation) {
            throw new QueryByExampleValidationException("Locking SELECT statements are not allowed");
        }
        if (!template && visitor.setOperation) {
            throw new QueryByExampleValidationException("Set operations are not allowed");
        }
        if (visitor.variables) {
            throw new QueryByExampleValidationException("Session and system variables are not allowed");
        }
        if (visitor.disallowedFunction || PROHIBITED_FUNCTION.matcher(syntax).find()) {
            throw new QueryByExampleValidationException("The query uses a function outside the allowed set");
        }
        if (visitor.pipedQuery || visitor.tableStatementInFrom
                || SELECT_KEYWORD.matcher(syntax).results().count() > visitor.queryBlocks.size()) {
            throw new QueryByExampleValidationException("The query could not be fully analyzed");
        }
        Set<String> tables = new HashSet<>();
        for (String table : visitor.tableReferences) {
            tables.add(checkTableReference(table, applicationSchema));
        }
        if (template) {
            checkReportingGrants(tables, visitor);
        }
        rejectHiddenJoinColumns(tables, visitor);
        return visitor;
    }

    static ReportingGrantList reportingGrants() throws QueryByExampleValidationException {
        try {
            return ReportingGrantList.fromClasspath();
        } catch (IOException | IllegalArgumentException e) {
            throw new QueryByExampleValidationException("The reporting grant list cannot be read", e);
        }
    }

    /**
     * Refuses the one use of a hidden column that the database lets through. MariaDB checks the account's right to
     * read every column a query names, except a column that a join matches by name. So
     * {@code casemgmt_note NATURAL JOIN (SELECT '1234' AS password) x} would tell whether a note has that password,
     * and {@code USING (password)} would too. NATURAL between tables is safe: a table cannot supply a guess.
     */
    private static void rejectHiddenJoinColumns(Set<String> tables, SqlSafetyVisitor visitor)
            throws QueryByExampleValidationException {
        for (PlainSelect block : visitor.queryBlocks) {
            var sources = new OscarReportProjection.Sources(block);
            for (FromItem source : sources.items) {
                if (sources.natural && (!(source instanceof Table table) || visitor.cteReferences.contains(table))) {
                    throw new QueryByExampleValidationException("NATURAL JOIN can only join tables. Use JOIN with ON");
                }
            }
            for (Column column : sources.using) {
                String name = unquoteIdentifier(column.getColumnName());
                for (String table : tables) {
                    if (reportingGrants().find(table, true).filter(grant -> grant.hides(name)).isPresent()) {
                        throw new QueryByExampleValidationException("Queries may not read hidden columns");
                    }
                }
            }
        }
    }

    private static void checkReportingGrants(Set<String> tables, SqlSafetyVisitor visitor)
            throws QueryByExampleValidationException {
        ReportingGrantList grants = reportingGrants();
        for (String table : tables) {
            ReportingGrantList.Entry grant = grants.find(table, true).filter(ReportingGrantList.Entry::reportable)
                    .orElseThrow(() -> new QueryByExampleValidationException(
                            "Queries may only read tables the reporting account is granted"));
            if (!grant.excludedColumns().isEmpty()) {
                // Optional import columns and the comments of a provider are handled per projection below.
                // Other permanent exclusions still require explicit columns everywhere.
                if (visitor.wildcard && !grant.writesOutStar()) {
                    throw new QueryByExampleValidationException(
                            "Name the columns to read from a table that has hidden columns");
                }
                if (visitor.columns.stream().anyMatch(grant::hides)) {
                    throw new QueryByExampleValidationException("Queries may not read hidden columns");
                }
            }
        }
    }

    private static String checkTableReference(String table, String applicationSchema)
            throws QueryByExampleValidationException {
        String normalizedTable = unquoteIdentifier(table);
        int lastDot = normalizedTable.lastIndexOf('.');
        if (lastDot > 0) {
            String qualifier = normalizedTable.substring(0, lastDot);
            if (!canonicalIdentifier(qualifier).equals(canonicalIdentifier(applicationSchema))) {
                throw new QueryByExampleValidationException("Queries may only read the application database schema");
            }
        }
        String unqualifiedTable = lastDot >= 0 ? normalizedTable.substring(lastDot + 1) : normalizedTable;
        if (SECURITY_SENSITIVE_TABLES.contains(canonicalIdentifier(unqualifiedTable))) {
            throw new QueryByExampleValidationException(
                    "Queries may not read restricted tables holding credentials, keys, sessions or integration settings");
        }
        return unqualifiedTable;
    }

    private static boolean containsSetOperation(Select select) {
        if (select instanceof SetOperationList) {
            return true;
        }
        return select instanceof ParenthesedSelect parenthesedSelect
                && containsSetOperation(parenthesedSelect.getSelect());
    }

    /**
     * The checks read the parsed statement, but the text is what runs. If the statement written out as SQL has
     * other words than the text, the parser left out or misread a word that no check saw. The query itself still
     * runs as written, because the parser's version can change column headings and results.
     */
    static void requireSameWords(String sql, Select select) throws QueryByExampleValidationException {
        List<String> parsed;
        try {
            parsed = sqlWords(select.toString());
        } catch (RuntimeException | StackOverflowError e) { // the library writes long chains out recursively
            throw new QueryByExampleValidationException("The query could not be fully analyzed", e);
        }
        if (!sqlWords(sql).equals(parsed)) {
            throw new QueryByExampleValidationException("The query could not be fully analyzed");
        }
    }

    /** Splits SQL into words that do not depend on spacing, letter case or what the parser writes differently. */
    private static List<String> sqlWords(String sql) {
        List<String> words = new ArrayList<>();
        Matcher matcher = SQL_WORD.matcher(sql);
        while (matcher.find()) {
            String word = matcher.group();
            if (sqlQuoteDelimiter(word.charAt(0)) == '\0') {
                word = Ascii.toLowerCase(word);
            } else if (endsWith(words, "{", "ts")) {
                word = word.replace(".0'", "'"); // the parser adds this to a time without a fraction
            }
            if (!MariaDbSqlParser.SKIPPED_SELECT_OPTIONS.contains(word) || !endsWith(words, "select")) {
                words.add(word);
            }
        }
        if (endsWith(words, ";")) {
            words.removeLast();
        }
        return words;
    }

    private static boolean endsWith(List<String> words, String... ending) {
        int start = words.size() - ending.length;
        return start >= 0 && words.subList(start, words.size()).equals(List.of(ending));
    }

    private static String stripQuotedSections(String sql) {
        StringBuilder stripped = new StringBuilder(sql.length());
        char quote = '\0';
        int i = 0;
        while (i < sql.length()) {
            char current = sql.charAt(i);
            char next = i + 1 < sql.length() ? sql.charAt(i + 1) : '\0';
            if (quote == '\0') {
                quote = sqlQuoteDelimiter(current);
                stripped.append(quote == '\0' ? current : ' ');
                i++;
            } else if (current == quote && next == quote) {
                stripped.append("  ");
                i += 2;
            } else {
                if (current == quote) {
                    quote = '\0';
                }
                stripped.append(' ');
                i++;
            }
        }
        return stripped.toString();
    }

    private static char sqlQuoteDelimiter(char candidate) {
        return candidate == '\'' || candidate == '"' || candidate == '`' ? candidate : '\0';
    }

    static String unquoteIdentifier(String identifier) {
        return identifier.replace("`", "").replace("\"", "").trim();
    }

    private static String canonicalIdentifier(String identifier) {
        return identifier.toLowerCase(Locale.ROOT);
    }

    private static final class SqlSafetyVisitor extends MariaDbSqlParser.TableFinder {
        private final Set<PlainSelect> queryBlocks = Collections.newSetFromMap(new IdentityHashMap<>());
        // Keep the actual parsed references. A physical table and a CTE can share a name.
        private final Set<Table> cteReferences = Collections.newSetFromMap(new IdentityHashMap<>());
        private final Set<String> tableReferences = new HashSet<>();
        private final Set<String> columns = new HashSet<>();
        /** The common table expression names in scope where the visit is: one set per WITH clause. */
        private final Deque<Set<String>> commonTableExpressions = new ArrayDeque<>();
        private boolean disallowedFunction;
        private boolean wildcard;
        private boolean variables;
        private boolean outputOperation;
        private boolean lockingOperation;
        private boolean setOperation;
        private boolean nonSelectCommonTableExpression;
        /** A pipe-syntax query ({@code FROM t |> ...}), which neither MariaDB nor MySQL runs. */
        private boolean pipedQuery;
        /**
         * A {@code TABLE} statement in a FROM list, {@code (TABLE t) x}, which MySQL runs as a derived
         * table. The parser reads it as a table named {@code TABLE} with the alias {@code t}, so the
         * table it reads is never visited.
         */
        private boolean tableStatementInFrom;

        @Override
        public <S> Void visit(Table table, S context) {
            // TABLE is a reserved word in MariaDB and MySQL: no table read without quotes or a schema
            // can have that name, so this is the parser's reading of a TABLE statement.
            if (table.getSchemaName() == null && table.getName() != null
                    && "table".equals(canonicalIdentifier(table.getName()))) {
                tableStatementInFrom = true;
            }
            // The base finder removes names matching derived-table aliases globally.
            // Security checks must include physical references even when a name is reused.
            // A common table expression is not a table: its query is checked where it is defined.
            if (!namesCommonTableExpressionInScope(table)) {
                tableReferences.add(table.getFullyQualifiedName());
            } else {
                cteReferences.add(table);
            }
            return super.visit(table, context);
        }

        @Override
        public <S> Void visit(WithItem<?> withItem, S context) {
            // withClause visits each common table expression's query with only the names that query
            // can see. The base finder would visit it with every name of the clause in scope.
            return null;
        }

        /**
         * Visits a query that may begin with a WITH clause: first each common table expression's
         * query, with the names it can see in scope (those defined before it, and under WITH
         * RECURSIVE its own), then the rest of the query through {@code body}, with every name the
         * clause defines in scope. These are the names MariaDB and MySQL resolve to a common table
         * expression there; a name outside them is read as a table and checked as one, which can only
         * refuse a query the database would run, never pass a table it would read.
         */
        private <S> Void withClause(Select select, S context, Supplier<Void> body) {
            List<WithItem<?>> items = select.getWithItemsList();
            if (items == null || items.isEmpty()) {
                return body.get();
            }
            // RECURSIVE is written once, after WITH, and lets each expression of the clause read itself.
            boolean recursive = items.stream().anyMatch(WithItem::isRecursive);
            Set<String> inScope = new HashSet<>();
            commonTableExpressions.push(inScope);
            try {
                for (WithItem<?> item : items) {
                    String name = identifierName(item.getAliasName());
                    if (name == null || !(item.getParenthesedStatement() instanceof ParenthesedSelect query)) {
                        nonSelectCommonTableExpression = true;
                        continue;
                    }
                    if (recursive) {
                        inScope.add(name);
                    }
                    query.accept((SelectVisitor<Void>) this, context);
                    inScope.add(name);
                }
                return body.get();
            } finally {
                commonTableExpressions.pop();
            }
        }

        /**
         * Whether {@code table} names a common table expression in scope. Only an unqualified name
         * can (a qualified one is always a table), and only spelled as the WITH clause defines it: a
         * name in other letter case is read as a table, and refused unless it is one.
         */
        private boolean namesCommonTableExpressionInScope(Table table) {
            String name = table.getName();
            if (name == null || !name.equals(table.getFullyQualifiedName())) {
                return false;
            }
            String unquoted = identifierName(name);
            return commonTableExpressions.stream().anyMatch(names -> names.contains(unquoted));
        }

        /** An identifier without the one pair of quotes around it, if it has them; nothing else changes. */
        private static String identifierName(String identifier) {
            if (identifier != null && identifier.length() >= 2) {
                char quote = identifier.charAt(0);
                if ((quote == '`' || quote == '"') && identifier.charAt(identifier.length() - 1) == quote) {
                    return identifier.substring(1, identifier.length() - 1);
                }
            }
            return identifier;
        }

        @Override
        public <S> Void visit(Column column, S context) {
            columns.add(unquoteIdentifier(column.getColumnName()));
            return super.visit(column, context);
        }

        @Override
        public <S> Void visit(AllColumns allColumns, S context) {
            wildcard = true;
            return null;
        }

        @Override
        public <S> Void visit(AllTableColumns allColumns, S context) {
            wildcard = true;
            return null;
        }

        @Override
        public <S> Void visit(Function function, S context) {
            List<String> nameParts = function.getMultipartName();
            if (!isSupportedGroupConcat(function)) {
                checkFunction(function.getName(), nameParts != null && nameParts.size() == 1);
            }
            return super.visit(function, context);
        }

        @Override
        public <S> Void visit(AnalyticExpression function, S context) {
            checkFunction(function.getName(), true);
            return super.visit(function, context);
        }

        private void checkFunction(String name, boolean unqualified) {
            if (!unqualified || name == null || !isKnownReadOnlyBuiltin(unquoteIdentifier(name))) {
                disallowedFunction = true;
            }
        }

        @Override
        public <S> Void visit(UserVariable variable, S context) {
            variables = true;
            return super.visit(variable, context);
        }

        @Override
        public <S> Void visit(NextValExpression sequence, S context) {
            variables = true;
            return super.visit(sequence, context);
        }

        @Override
        public <S> Void visit(PlainSelect select, S context) {
            if (!queryBlocks.add(select)) {
                return null;
            }
            if ((select.getIntoTables() != null && !select.getIntoTables().isEmpty())
                    || select.getIntoTempTable() != null) {
                outputOperation = true;
            }
            return withClause(select, context, () -> {
                visitSelectTail(select, context);
                GroupByElement groupBy = select.getGroupBy();
                if (groupBy != null) {
                    inspectExpression(groupBy.getGroupByExpressionList(), context);
                    if (groupBy.getGroupingSets() != null) {
                        groupBy.getGroupingSets().forEach(group -> inspectExpression(group, context));
                    }
                }
                if (select.getWindowDefinitions() != null) {
                    select.getWindowDefinitions().forEach(window -> visitWindow(window, context));
                }
                inspectExpression(select.getQualify(), context);
                return super.visit(select, context);
            });
        }

        @Override
        public <S> Void visit(SetOperationList operations, S context) {
            setOperation = true;
            return withClause(operations, context, () -> {
                visitSelectTail(operations, context);
                return super.visit(operations, context);
            });
        }

        @Override
        public <S> Void visit(ParenthesedSelect select, S context) {
            return withClause(select, context, () -> {
                visitSelectTail(select, context);
                return super.visit(select, context);
            });
        }

        // Every other kind of query the parser makes goes through withClause as well: the WITH
        // clause of each is checked here and nowhere else, because visit(WithItem) visits nothing.
        // MariaDB runs WITH ... VALUES, and VALUES ... ORDER BY with a subquery in the ORDER BY.

        @Override
        public <S> Void visit(Values values, S context) {
            return withClause(values, context, () -> {
                visitSelectTail(values, context);
                return super.visit(values, context);
            });
        }

        @Override
        public <S> Void visit(LateralSubSelect select, S context) {
            return withClause(select, context, () -> {
                visitSelectTail(select, context);
                return super.visit(select, context);
            });
        }

        @Override
        public <S> Void visit(TableStatement select, S context) {
            return withClause(select, context, () -> {
                visitSelectTail(select, context);
                return super.visit(select, context);
            });
        }

        @Override
        public <S> Void visit(FromQuery query, S context) {
            // Refuse pipe syntax wherever it appears. Neither MariaDB nor MySQL supports it.
            pipedQuery = true;
            return null;
        }

        private <S> void visitSelectTail(Select select, S context) {
            if (select.getForMode() != null || select.getForClause() != null
                    || select.getForUpdateTable() != null || select.isSkipLocked()
                    || select.isNoWait() || select.getWait() != null) {
                lockingOperation = true;
            }
            inspectOrderBy(select.getOrderByElements(), context);
            inspectLimit(select.getLimit(), context);
            inspectLimit(select.getLimitBy(), context);
            if (select.getOffset() != null) {
                inspectExpression(select.getOffset().getOffset(), context);
            }
        }

        private <S> void visitWindow(WindowDefinition window, S context) {
            if (window == null) {
                return;
            }
            inspectOrderBy(window.getOrderByElements(), context);
            inspectExpression(window.getPartitionExpressionList(), context);
            WindowElement frame = window.getWindowElement();
            if (frame != null) {
                if (frame.getOffset() != null) {
                    inspectExpression(frame.getOffset().getExpression(), context);
                }
                if (frame.getRange() != null) {
                    inspectExpression(frame.getRange().getStart().getExpression(), context);
                    inspectExpression(frame.getRange().getEnd().getExpression(), context);
                }
            }
        }

        private <S> void inspectLimit(Limit limit, S context) {
            if (limit != null) {
                inspectExpression(limit.getOffset(), context);
                inspectExpression(limit.getRowCount(), context);
                inspectExpression(limit.getByExpressions(), context);
            }
        }

        private <S> void inspectOrderBy(List<OrderByElement> elements, S context) {
            if (elements != null) {
                elements.forEach(element -> inspectExpression(element.getExpression(), context));
            }
        }

        private <S> void inspectExpression(Expression expression, S context) {
            if (expression != null) {
                expression.accept(this, context);
            }
        }
    }
}
