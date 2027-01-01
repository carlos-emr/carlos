/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.report.reportByTemplate;

import java.sql.SQLException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

import io.github.carlos_emr.carlos.utility.xml.tree.XmlElement;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.report.data.QueryByExampleSqlValidator;

/**
 * Save-time SQL policy for Report by Template definitions.
 *
 * <p>Validate report SQL in the same executable form used by the reporting-account
 * policy, before persisting a template. The reporting service validates the stored
 * statements again at execution time.</p>
 *
 * @since 2026-10-01
 */
public final class ReportTemplateSqlValidator {

    private ReportTemplateSqlValidator() {
    }

    /**
     * Checks every SQL statement a {@code <report>} element carries.
     *
     * @param report the parsed {@code <report>} element about to be stored
     * @return {@code null} when every statement is an allowed SELECT, otherwise a user-facing
     *         message (starting with {@code "Error:"}) naming the statement that was refused
     */
    public static String validateReport(XmlElement report) {
        return validateReport(report, CarlosProperties.getInstance());
    }

    static String validateReport(XmlElement report, Properties properties) {
        if (report == null) {
            return null;
        }
        XmlElement queryElement = report.getChild("query");
        String tagRefusal = queryElement == null ? null : tagRefusal(queryElement);
        if (tagRefusal != null) {
            return "Error: The <query> was refused: " + tagRefusal;
        }
        String query = queryElement == null ? null : queryElement.getText();
        if ((query == null || query.isBlank()) && runsAsSql(report)) {
            // SQLReporter refuses a missing or blank statement at run time; refuse it here too
            // rather than store a SQL template that can never run. (ReportManager's own check
            // only catches this when <type>sql</type> is explicit, not for the default type.)
            return "Error: The <query> was refused: SQL query must not be empty";
        }
        if (query != null && !query.isBlank()) {
            boolean sequence = Boolean.parseBoolean(report.getAttributeValue("sequence"));
            List<String> statements = sequence
                    ? ReportObjectGeneric.splitSequencedSql(query)
                    : List.of(query);
            for (int i = 0; i < statements.size(); i++) {
                String refusal = templateQueryRefusal(statements.get(i), properties);
                if (refusal != null) {
                    String which = sequence ? " (statement " + (i + 1) + ")" : "";
                    return "Error: The <query>" + which + " was refused: " + refusal;
                }
            }
        }
        for (XmlElement param : report.getChildren("param")) {
            XmlElement paramQuery = param.getChild("param-query");
            if (paramQuery == null) {
                continue;
            }
            String refusal = tagRefusal(paramQuery);
            if (refusal == null) {
                refusal = refusalFor(paramQuery.getText(), properties);
            }
            if (refusal != null) {
                String id = param.getAttributeValue("id");
                return "Error: The <param-query> of parameter '" + (id == null ? "" : id)
                        + "' was refused: " + refusal;
            }
        }
        return null;
    }

    /** Why a statement cannot be stored whole, or null. Its text is kept raw and ends at its closing tag. */
    private static String tagRefusal(XmlElement sql) {
        if (!sql.getChildren().isEmpty()) {
            return "It contains tags, so part of the statement would be lost";
        }
        String closingTag = "</" + sql.getName() + ">";
        return sql.getText().contains(closingTag) ? "It cannot contain the text " + closingTag : null;
    }

    /** Returns the runtime JDBC statement shape, or null for an unclosed placeholder. */
    static String executableShape(String sql) {
        Map<String, String[]> sampleParameters = new HashMap<>();
        int position = 0;
        while ((position = sql.indexOf('{', position)) >= 0) {
            int end = sql.indexOf('}', position + 1);
            if (end < 0) {
                return null;
            }
            sampleParameters.put(sql.substring(position + 1, end), new String[] {"x"});
            position = end + 1;
        }
        return new ReportObjectGeneric().parameterizeTemplateSql(sql, sampleParameters).getSql();
    }

    /** A blank or {@code sql} type is run by SQLReporter (see ReportFactory). */
    // FindSecBugs IMPROPER_UNICODE: the same case-insensitive match of the report type keyword that ReportFactory.createReporter uses to pick SQLReporter, so the two cannot disagree; not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "mirrors ReportFactory.createReporter's case-insensitive report type match; not a security or authorization decision")
    private static boolean runsAsSql(XmlElement report) {
        String type = report.getChildTextTrim("type");
        return type == null || type.isEmpty() || ReportFactory.SQL_TYPE.equalsIgnoreCase(type);
    }

    private static String templateQueryRefusal(String sql, Properties properties) {
        try {
            String shape = executableShape(sql);
            return shape == null ? "A parameter placeholder is not closed" : refusalFor(shape, properties);
        } catch (IllegalArgumentException e) {
            return "Use template parameter placeholders for JDBC values";
        }
    }

    private static String refusalFor(String sql, Properties properties) {
        try {
            QueryByExampleSqlValidator.validateTemplateStatement(sql, properties);
            return null;
        } catch (SQLException e) {
            return e.getMessage();
        }
    }
}
