/* Copyright (c) 2026 CARLOS Contributors. GPL-3.0-or-later. */
package io.github.carlos_emr.carlos.report;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.Map;
import net.sf.jasperreports.engine.JRDataset;
import net.sf.jasperreports.engine.JRException;
import net.sf.jasperreports.engine.JasperFillManager;
import net.sf.jasperreports.engine.JasperPrint;
import net.sf.jasperreports.engine.JasperReport;
import net.sf.jasperreports.engine.query.JRJdbcQueryExecuterFactory;
import io.github.carlos_emr.carlos.db.LegacyJdbcQuery;

/** Compatibility boundary for administrator-installed arbitrary-SQL templates only.
 * Fixed bundled reports must use typed data sources; configurable SQL is never sent to JPA.
 */
final class ConfiguredJasperTemplateRenderer {
    private static final String JDBC_QUERY_TIMEOUT_PROPERTY =
            JRJdbcQueryExecuterFactory.PROPERTY_JDBC_QUERY_TIMEOUT;
    private static final String DEFAULT_QUERY_TIMEOUT_SECONDS = "60";

    private ConfiguredJasperTemplateRenderer() { }
    static JasperPrint fill(JasperReport report, Map<String, Object> parameters) throws JRException, SQLException {
        if (report.getProperty(JDBC_QUERY_TIMEOUT_PROPERTY) == null) {
            report.setProperty(JDBC_QUERY_TIMEOUT_PROPERTY, DEFAULT_QUERY_TIMEOUT_SECONDS);
        }
        JRDataset[] datasets = report.getDatasets();
        if (datasets != null) {
            for (JRDataset dataset : datasets) {
                if (dataset != null && dataset.getPropertiesMap() != null
                        && dataset.getPropertiesMap().getProperty(JDBC_QUERY_TIMEOUT_PROPERTY) == null) {
                    dataset.getPropertiesMap().setProperty(JDBC_QUERY_TIMEOUT_PROPERTY, DEFAULT_QUERY_TIMEOUT_SECONDS);
                }
            }
        }
        Map<String, Object> mutableParameters = parameters == null ? new HashMap<>() : new HashMap<>(parameters);
        try (Connection connection = LegacyJdbcQuery.getConnection()) {
            return JasperFillManager.fillReport(report, mutableParameters, connection);
        }
    }
}
