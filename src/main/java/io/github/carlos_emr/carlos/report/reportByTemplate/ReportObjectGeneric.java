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

//The main report object, data fields filled in from XML, managed by the ReportManager.java


package io.github.carlos_emr.carlos.report.reportByTemplate;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import io.github.carlos_emr.carlos.report.data.ParameterizedSql;
import io.github.carlos_emr.carlos.util.StringUtils;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;

/*
 * Created on December 19, 2006, 10:46 AM
 *@apavel (Paul)
 */

public class ReportObjectGeneric implements ReportObject {
    private String templateId = "";
    private String title = "";
    private String description = "";
    private String type = "";
    private int active;
    private ArrayList parameters = new ArrayList(0);
    private String uuid;

    private boolean sequence;
    private ReportManager reportManager;

    /**
     * Associates the {@link ReportManager} used to load this template's SQL on demand.
     *
     * @param reportManager ReportManager serving template SQL for this request
     */
    public void setReportManager(ReportManager reportManager) {
        this.reportManager = reportManager;
    }


    public ReportObjectGeneric() {
    }

    public ReportObjectGeneric(String templateId, String title) {
        this.setTemplateId(templateId);
        this.setTitle(title);
    }

    public ReportObjectGeneric(String templateId, String title, String description) {
        this.setTemplateId(templateId);
        this.setTitle(title);
        this.setDescription(description);
    }

    public ReportObjectGeneric(String templateId, String title, String description, String type, ArrayList parameters) {
        this.setTemplateId(templateId);
        this.setTitle(title);
        this.setDescription(description);
        this.setType(type);
        this.setParameters(parameters);
    }

    public String getTemplateId() {
        return templateId;
    }

    public void setTemplateId(String templateId) {
        this.templateId = templateId;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public String getType() {
        return type;
    }

    public void setType(String type) {
        this.type = type;
    }

    public ArrayList getParameters() {
        return parameters;
    }

    public void setParameters(ArrayList parameters) {
        this.parameters = parameters;
    }

    public String getPreparedSQL(Map parameters) {
        String sql = Objects.requireNonNull(this.reportManager, "ReportManager is required").getSQL(this.templateId);
        int cursor1 = 0;
        while ((cursor1 = sql.indexOf("{")) != -1) {
            int cursor2 = sql.indexOf("}", cursor1);
            String paramId = sql.substring(cursor1 + 1, cursor2);

            String[] substValues = (String[]) parameters.get(paramId);
            if (substValues == null) { //if type textlist or this param isn't in the request
                substValues = (String[]) parameters.get(paramId + ":list");
                if (substValues != null) {
                    substValues[0] = substValues[0].replaceAll(" ", "");
                    substValues = StringUtils.splitToStringArray(substValues[0], ",");
                } else if (parameters.get(paramId + ":check") != null) {
                    substValues = new String[0];
                } else return "";
            }
            if (substValues.length == 1) //if one valuemnmmnm
                sql = sql.substring(0, cursor1) + substValues[0] + sql.substring(cursor2 + 1);
            else { //if multiple values
                //DynamicElement curelement = getDynamicElement(dynamicElementId);
                if (cursor1 != 0 && (sql.charAt(cursor1 - 1) == '\'' || sql.charAt(cursor1 - 1) == '\"')) {
                    sql = sql.substring(0, cursor1) + String.join(sql.charAt(cursor1 - 1) + "," + sql.charAt(cursor1 - 1), substValues) + sql.substring(cursor2 + 1);
                } else {
                    sql = sql.substring(0, cursor1) + String.join(",", substValues) + sql.substring(cursor2 + 1);
                }

            }
        }
        return sql;
    }

    public String getPreparedSQL(int sequenceNo, Map parameters) {
        String sql = Objects.requireNonNull(this.reportManager, "ReportManager is required").getSQL(this.templateId);

        String parts[] = sql.split(";");

        if (parts.length <= sequenceNo) {
            return null;
        }
        sql = parts[sequenceNo];


        int cursor1 = 0;
        while ((cursor1 = sql.indexOf("{")) != -1) {
            int cursor2 = sql.indexOf("}", cursor1);
            String paramId = sql.substring(cursor1 + 1, cursor2);

            String[] substValues = (String[]) parameters.get(paramId);
            if (substValues == null) { //if type textlist or this param isn't in the request
                substValues = (String[]) parameters.get(paramId + ":list");
                if (substValues != null) {
                    substValues[0] = substValues[0].replaceAll(" ", "");
                    substValues = StringUtils.splitToStringArray(substValues[0], ",");
                } else if (parameters.get(paramId + ":check") != null) {
                    substValues = new String[0];
                } else return "";
            }
            if (substValues.length == 1) //if one valuemnmmnm
                sql = sql.substring(0, cursor1) + substValues[0] + sql.substring(cursor2 + 1);
            else { //if multiple values
                //DynamicElement curelement = getDynamicElement(dynamicElementId);
                if (cursor1 != 0 && (sql.charAt(cursor1 - 1) == '\'' || sql.charAt(cursor1 - 1) == '\"')) {
                    sql = sql.substring(0, cursor1) + String.join(sql.charAt(cursor1 - 1) + "," + sql.charAt(cursor1 - 1), substValues) + sql.substring(cursor2 + 1);
                } else {
                    sql = sql.substring(0, cursor1) + String.join(",", substValues) + sql.substring(cursor2 + 1);
                }

            }
        }
        return sql;
    }

    /**
     * Builds a parameterized SQL query from the template and the provided HTTP request parameters.
     * <p>
     * Each <code>{paramId}</code> placeholder (and any enclosing single/double-quote characters) is
     * replaced with one or more JDBC <code>?</code> placeholders.  The corresponding values are
     * returned in the array elements starting at index&nbsp;1; element&nbsp;0 holds the SQL string.
     * <p>
     * Using this method together with {@link io.github.carlos_emr.carlos.db.LegacyJdbcQuery#getPreparedResultSet} prevents
     * SQL injection because user-supplied values never become part of the SQL text.
     *
     * @param parameters the HTTP request parameter map (from {@code request.getParameterMap()})
     * @return {@code String[]} where {@code [0]} is the parameterized SQL and {@code [1..n]} are the
     *         parameter values in the order they appear in the SQL; returns a one-element array with an
     *         empty string if a required parameter is missing from the request map or if the template
     *         SQL cannot be found for the configured templateId (an error is logged in that case)
     */
    public String[] getParameterizedSQL(Map<String, String[]> parameters) {
        return toLegacyArray(buildParameterizedSql(parameters));
    }

    /**
     * Builds parameterized SQL by converting request parameters to JDBC bind parameters.
     * Returns {@code new ParameterizedSql("", List.of())} when template SQL is missing.
     *
     * @param parameters the HTTP request parameter map
     * @return parameterized SQL and bind parameters
     */
    public ParameterizedSql buildParameterizedSql(Map<String, String[]> parameters) {
        return buildParameterizedSql(Objects.requireNonNull(this.reportManager, "ReportManager is required"), parameters);
    }

    /**
     * Builds parameterized SQL using the supplied {@link ReportManager}.
     * Returns {@code new ParameterizedSql("", List.of())} when template SQL is missing.
     *
     * @param reportManager ReportManager serving template SQL for this request
     * @param parameters    the HTTP request parameter map
     * @return parameterized SQL and bind parameters
     */
    public ParameterizedSql buildParameterizedSql(ReportManager reportManager, Map<String, String[]> parameters) {
        String sql = Objects.requireNonNull(reportManager, "ReportManager is required").getSQL(this.templateId);
        if (sql == null) {
            MiscUtils.getLogger().error("Template SQL not found for templateId: {}", LogSafe.sanitize(this.templateId)); // NOSONAR javasecurity:S5145 — sanitized with LogSafe
            return new ParameterizedSql("", List.of());
        }
        return parameterizeTemplateSql(sql, parameters);
    }

    /**
     * Builds a parameterized SQL query for the specified sequence entry of a multi-statement template.
     * See {@link #getParameterizedSQL(Map)} for full documentation of the return format.
     *
     * @param sequenceNo zero-based index of the SQL statement within the template
     * @param parameters the HTTP request parameter map
     * @return {@code String[]} in the same format as {@link #getParameterizedSQL(Map)}, or {@code null}
     *         if {@code sequenceNo} is out of range
     */
    public String[] getParameterizedSQL(int sequenceNo, Map<String, String[]> parameters) {
        ParameterizedSql parameterizedSql = buildParameterizedSql(sequenceNo, parameters);
        return parameterizedSql == null ? null : toLegacyArray(parameterizedSql);
    }

    /**
     * Builds parameterized SQL for one sequenced template entry by converting request parameters to JDBC bind parameters.
     * Returns {@code new ParameterizedSql("", List.of())} when template SQL is missing, or {@code null}
     * when {@code sequenceNo} is out of range.
     *
     * @param sequenceNo zero-based index of the SQL statement within the template
     * @param parameters the HTTP request parameter map
     * @return parameterized SQL and bind parameters, or {@code null} when the sequence entry is out of range
     */
    public ParameterizedSql buildParameterizedSql(int sequenceNo, Map<String, String[]> parameters) {
        return buildParameterizedSql(Objects.requireNonNull(this.reportManager, "ReportManager is required"), sequenceNo, parameters);
    }

    /**
     * Builds parameterized SQL for one sequenced template entry using the supplied {@link ReportManager}.
     * Returns {@code new ParameterizedSql("", List.of())} when template SQL is missing, or {@code null}
     * when {@code sequenceNo} is out of range.
     *
     * @param reportManager ReportManager serving template SQL for this request
     * @param sequenceNo    zero-based index of the SQL statement within the template
     * @param parameters    the HTTP request parameter map
     * @return parameterized SQL and bind parameters, or {@code null} when the sequence entry is out of range
     */
    public ParameterizedSql buildParameterizedSql(ReportManager reportManager, int sequenceNo, Map<String, String[]> parameters) {
        String sql = Objects.requireNonNull(reportManager, "ReportManager is required").getSQL(this.templateId);
        if (sql == null) {
            MiscUtils.getLogger().error("Template SQL not found for templateId: {}", LogSafe.sanitize(this.templateId)); // NOSONAR javasecurity:S5145 — sanitized with LogSafe
            return new ParameterizedSql("", List.of());
        }
        List<String> parts = splitSequencedSql(sql);
        if (parts.size() <= sequenceNo) {
            return null;
        }
        return parameterizeTemplateSql(parts.get(sequenceNo), parameters);
    }

    static List<String> splitSequencedSql(String sql) {
        List<String> parts = new ArrayList<>();
        StringBuilder currentPart = new StringBuilder();
        boolean inSingleQuote = false;
        boolean inDoubleQuote = false;

        for (int i = 0; i < sql.length(); i++) {
            char current = sql.charAt(i);
            char next = i + 1 < sql.length() ? sql.charAt(i + 1) : '\0';

            if (inSingleQuote) {
                currentPart.append(current);
                if (current == '\'' && next == '\'') {
                    currentPart.append(next);
                    i++;
                } else if (current == '\'') {
                    inSingleQuote = false;
                }
            } else if (inDoubleQuote) {
                currentPart.append(current);
                if (current == '"' && next == '"') {
                    currentPart.append(next);
                    i++;
                } else if (current == '"') {
                    inDoubleQuote = false;
                }
            } else if (current == '\'') {
                inSingleQuote = true;
                currentPart.append(current);
            } else if (current == '"') {
                inDoubleQuote = true;
                currentPart.append(current);
            } else if (current == ';') {
                parts.add(currentPart.toString());
                currentPart.setLength(0);
            } else {
                currentPart.append(current);
            }
        }

        parts.add(currentPart.toString());
        while (parts.size() > 1 && parts.get(parts.size() - 1).trim().isEmpty()) {
            parts.remove(parts.size() - 1);
        }
        return parts;
    }

    /**
     * Replaces <code>{paramId}</code> placeholders in the given SQL with JDBC <code>?</code>
     * placeholders and collects the corresponding parameter values.
     *
     * @param sql        the SQL template fragment to parameterize
     * @param parameters the HTTP request parameter map
     * @return parameterized SQL and parameter values; returns an empty SQL string if a required
     *         parameter is missing
     */
    ParameterizedSql parameterizeTemplateSql(String sql, Map<String, String[]> parameters) {
        List<Object> params = new ArrayList<>();

        int cursor1;
        while ((cursor1 = sql.indexOf("{")) != -1) {
            int cursor2 = sql.indexOf("}", cursor1);
            if (cursor2 == -1) {
                MiscUtils.getLogger().warn("Malformed report template: missing closing '}}' in SQL");
                return new ParameterizedSql("", List.of());
            }
            String paramId = sql.substring(cursor1 + 1, cursor2);

            String[] substValues = requestValues(paramId, parameters);
            if (substValues == null) {
                return new ParameterizedSql("", List.of());
            }

            QuotedPlaceholder quotedPlaceholder = findQuotedPlaceholder(sql, cursor1, cursor2);
            if (quotedPlaceholder != null && holdsRequestPlaceholder(quotedPlaceholder.suffix(), parameters)) {
                // Several placeholders in one quoted value ('{year}-{month}-01'): the value is bound
                // once, so every placeholder in it is filled now. Binding it with the later ones still
                // in the text would search for "2026-{month}-01" and find nothing (#6942).
                String value = fillSharedLiteral(quotedPlaceholder, substValues, parameters);
                if (value == null) {
                    return new ParameterizedSql("", List.of());
                }
                sql = sql.substring(0, quotedPlaceholder.start()) + "?" + sql.substring(quotedPlaceholder.end());
                params.add(value);
                continue;
            }
            int replStart = quotedPlaceholder != null ? quotedPlaceholder.start() : cursor1;
            int replEnd = quotedPlaceholder != null ? quotedPlaceholder.end() : cursor2 + 1;
            String valuePrefix = quotedPlaceholder != null ? unescapeSqlLiteralPart(quotedPlaceholder.prefix(), quotedPlaceholder.quote()) : "";
            String valueSuffix = quotedPlaceholder != null ? unescapeSqlLiteralPart(quotedPlaceholder.suffix(), quotedPlaceholder.quote()) : "";

            if (substValues.length == 1) {
                sql = sql.substring(0, replStart) + "?" + sql.substring(replEnd);
                params.add(valuePrefix + substValues[0] + valueSuffix);
            } else {
                // Multiple values (e.g. for an IN list) – expand to ?,?,?
                StringBuilder placeholders = new StringBuilder();
                for (String v : substValues) {
                    if (placeholders.length() > 0) placeholders.append(",");
                    placeholders.append("?");
                    params.add(valuePrefix + v + valueSuffix);
                }
                sql = sql.substring(0, replStart) + placeholders + sql.substring(replEnd);
            }
        }

        return new ParameterizedSql(sql, params);
    }

    /**
     * The values the request gives a template parameter: the field itself, or its {@code :list} text
     * split at commas.
     *
     * @return the values, or {@code null} (after a warning) when the request gives none, which leaves
     *         the report unrun
     */
    private String[] requestValues(String paramId, Map<String, String[]> parameters) {
        String[] substValues = parameters.get(paramId);
        if (substValues == null) {
            substValues = parameters.get(paramId + ":list");
            if (substValues != null) {
                if (substValues.length == 0 || substValues[0] == null) {
                    MiscUtils.getLogger().warn("Report template list parameter has no values");
                    return null;
                }
                substValues = listValues(substValues[0]);
            } else if (parameters.get(paramId + ":check") != null) {
                MiscUtils.getLogger().warn("Report template checkbox parameter has no selected values");
                return null;
            } else {
                MiscUtils.getLogger().warn("Report template parameter not found in request");
                return null;
            }
        }
        if (substValues.length == 0) {
            MiscUtils.getLogger().warn("Report template parameter has no values");
            return null;
        }
        return substValues;
    }

    /**
     * The values typed into a comma-separated list field, each without the spaces around it; empty
     * items are left out. A space inside a value is kept: removing every space, as before (and as
     * OSCAR 19 did), turned "FAKE Clinic, North" into "FAKEClinic" and "North", so a list of names,
     * descriptions or any other value with a space in it matched nothing (#6942).
     *
     * @param text the field's text, not {@code null}
     * @return the values, in the order typed; empty when the field holds no value
     */
    static String[] listValues(String text) {
        return Arrays.stream(text.split(",", -1))
                .map(String::strip)
                .filter(value -> !value.isEmpty())
                .toArray(String[]::new);
    }

    /**
     * Whether the request has a field for a template parameter: the field itself, its {@code :list}
     * text or its {@code :check} marker. The report form always sends one of the three for every
     * parameter the template declares.
     */
    private static boolean requestNames(String paramId, Map<String, String[]> parameters) {
        return parameters.containsKey(paramId)
                || parameters.containsKey(paramId + ":list")
                || parameters.containsKey(paramId + ":check");
    }

    /**
     * Whether the rest of a quoted value, after its first placeholder, holds another placeholder
     * the request has a field for. Brace text the request has none for is part of the value: a
     * regular expression's count in {@code '^{prefix}[0-9]{2}$'} was bound as written before
     * shared values were filled, and still is.
     */
    private static boolean holdsRequestPlaceholder(String text, Map<String, String[]> parameters) {
        int open;
        int from = 0;
        while ((open = text.indexOf('{', from)) >= 0) {
            int close = text.indexOf('}', open);
            if (close < 0) {
                return false;
            }
            if (requestNames(text.substring(open + 1, close), parameters)) {
                return true;
            }
            from = close + 1;
        }
        return false;
    }

    /**
     * The text of a quoted value that holds more than one placeholder, with every placeholder the
     * request has a field for filled. Each must have exactly one value: a list cannot share a
     * quoted value with other text it would have to be repeated around. Brace text the request has
     * no field for, and a brace that is never closed, stay in the value as written.
     *
     * @param quoted the quoted value and the text around its first placeholder
     * @param firstValues the values of the first placeholder
     * @param parameters the HTTP request parameter map
     * @return the value to bind, or {@code null} (after a warning) when the report cannot be run
     */
    private String fillSharedLiteral(QuotedPlaceholder quoted, String[] firstValues, Map<String, String[]> parameters) {
        if (firstValues.length != 1) {
            MiscUtils.getLogger().warn("Report template list parameter shares a quoted value with another parameter");
            return null;
        }
        StringBuilder value = new StringBuilder(unescapeSqlLiteralPart(quoted.prefix(), quoted.quote()))
                .append(firstValues[0]);
        String rest = quoted.suffix();
        int open;
        while ((open = rest.indexOf('{')) >= 0) {
            int close = rest.indexOf('}', open);
            if (close < 0) {
                break;
            }
            String paramId = rest.substring(open + 1, close);
            if (!requestNames(paramId, parameters)) {
                value.append(unescapeSqlLiteralPart(rest.substring(0, close + 1), quoted.quote()));
                rest = rest.substring(close + 1);
                continue;
            }
            String[] values = requestValues(paramId, parameters);
            if (values == null) {
                return null;
            }
            if (values.length != 1) {
                MiscUtils.getLogger().warn("Report template list parameter shares a quoted value with another parameter");
                return null;
            }
            value.append(unescapeSqlLiteralPart(rest.substring(0, open), quoted.quote())).append(values[0]);
            rest = rest.substring(close + 1);
        }
        return value.append(unescapeSqlLiteralPart(rest, quoted.quote())).toString();
    }

    private QuotedPlaceholder findQuotedPlaceholder(String sql, int placeholderStart, int placeholderEnd) {
        QuoteContext quoteContext = quoteContext(sql, placeholderStart);
        if (quoteContext == null) {
            return null;
        }

        int closeQuote = findClosingQuote(sql, placeholderEnd + 1, quoteContext.quote());
        if (closeQuote < 0) {
            return null;
        }

        return new QuotedPlaceholder(
                quoteContext.openQuote(),
                closeQuote + 1,
                sql.substring(quoteContext.openQuote() + 1, placeholderStart),
                sql.substring(placeholderEnd + 1, closeQuote),
                quoteContext.quote());
    }

    private QuoteContext quoteContext(String sql, int position) {
        boolean inSingleQuote = false;
        boolean inDoubleQuote = false;
        int openQuote = -1;
        for (int i = 0; i < position; i++) {
            char current = sql.charAt(i);
            char next = i + 1 < sql.length() ? sql.charAt(i + 1) : '\0';
            if (inSingleQuote) {
                if (current == '\'' && next == '\'') {
                    i++;
                } else if (current == '\'') {
                    inSingleQuote = false;
                    openQuote = -1;
                }
            } else if (inDoubleQuote) {
                if (current == '"' && next == '"') {
                    i++;
                } else if (current == '"') {
                    inDoubleQuote = false;
                    openQuote = -1;
                }
            } else if (current == '\'') {
                inSingleQuote = true;
                openQuote = i;
            } else if (current == '"') {
                inDoubleQuote = true;
                openQuote = i;
            }
        }
        if (inSingleQuote) {
            return new QuoteContext('\'', openQuote);
        }
        if (inDoubleQuote) {
            return new QuoteContext('"', openQuote);
        }
        return null;
    }

    private int findClosingQuote(String sql, int after, char quote) {
        for (int i = after; i < sql.length(); i++) {
            char current = sql.charAt(i);
            char next = i + 1 < sql.length() ? sql.charAt(i + 1) : '\0';
            if (current == quote && next == quote) {
                i++;
            } else if (current == quote) {
                return i;
            }
        }
        return -1;
    }

    private String unescapeSqlLiteralPart(String value, char quote) {
        String doubledQuote = String.valueOf(quote) + quote;
        return value.replace(doubledQuote, String.valueOf(quote));
    }

    private record QuotedPlaceholder(int start, int end, String prefix, String suffix, char quote) {
    }

    private record QuoteContext(char quote, int openQuote) {
    }

    private String[] toLegacyArray(ParameterizedSql parameterizedSql) {
        List<Object> params = parameterizedSql.getParams();
        String[] result = new String[params.size() + 1];
        result[0] = parameterizedSql.getSql();
        for (int i = 0; i < params.size(); i++) {
            Object param = params.get(i);
            result[i + 1] = param == null ? null : param.toString();
        }
        return result;
    }

    public int getActive() {
        return active;
    }

    public void setActive(int active) {
        this.active = active;
    }

    public boolean isSequence() {
        return sequence;
    }

    public void setSequence(boolean sequence) {
        this.sequence = sequence;
    }

    @Override
    public String getUuid() {
        return uuid;
    }

    @Override
    public void setUuid(String uuid) {
        this.uuid = uuid;

    }

}
