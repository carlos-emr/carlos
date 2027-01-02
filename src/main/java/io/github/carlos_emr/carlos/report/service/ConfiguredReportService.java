/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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

import java.io.IOException;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVPrinter;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.commn.dao.ReportConfigDao;
import io.github.carlos_emr.carlos.commn.dao.ReportFilterDao;
import io.github.carlos_emr.carlos.commn.model.ReportConfig;
import io.github.carlos_emr.carlos.commn.model.ReportFilter;
import io.github.carlos_emr.carlos.report.data.ConfiguredReportQuery;
import io.github.carlos_emr.carlos.report.data.ParameterizedSql;
import io.github.carlos_emr.carlos.report.data.RptTableShadowFieldConst;
import io.github.carlos_emr.carlos.report.pageUtil.RptFormQuery;
import io.github.carlos_emr.carlos.utility.ReportRun;
import io.github.carlos_emr.carlos.utility.SpreadsheetCsv;

/** Runs a configured report: the chosen fields of the patients and of one encounter form, limited by stored filters. */
@Service
public class ConfiguredReportService {

    private static final int ACTIVE = 1;
    private static final String SAVED_AS = "default";
    private static final CSVFormat TAB_SEPARATED = CSVFormat.DEFAULT.builder().setDelimiter('\t').get();

    private final ReportConfigDao configuredFields;
    private final ReportFilterDao filters;
    private final RptFormQuery query;

    public ConfiguredReportService(ReportConfigDao configuredFields, ReportFilterDao filters, RptFormQuery query) {
        this.configuredFields = configuredFields;
        this.filters = filters;
        this.query = query;
    }

    /** The answer of a report: a caption for each column, and the values of each row in the same order, none of them null. */
    public record Table(List<String> captions, List<List<String>> rows) { }

    /** The filters that a user can tick, in their order. */
    public List<ReportFilter> filters(int reportId) {
        return filters.findByReportIdAndStatus(reportId, ACTIVE);
    }

    /**
     * Runs a report. All of its queries share one database session.
     *
     * @param ticked the numbers of the ticked filters
     * @param values what was entered for the conditions of the filters, under the names that the conditions use
     * @throws RptFormQuery.UnknownReportFilterException            if a ticked filter is not one of the report's filters
     * @throws ConfiguredReportQuery.LimitExceededException         if the report reaches a limit; nothing partial is returned
     * @throws IllegalStateException if the stored report names a table or a field that a report cannot show
     */
    public Table run(int reportId, Set<String> ticked, Map<String, String> values) throws Exception {
        try {
            return ReportRun.call(() -> read(reportId, ticked, values));
        } catch (SecurityException refusedName) {
            // The query builder refuses a stored name, not the user: this is no question of rights.
            throw new IllegalStateException("The configured report cannot be run", refusedName);
        }
    }

    private Table read(int reportId, Set<String> ticked, Map<String, String> values) throws Exception {
        ParameterizedSql statement = query.getQueryStr(reportId, ticked, values);
        List<String> captions = captions(reportId);
        List<List<String>> rows = new ArrayList<>();
        for (ConfiguredReportQuery.Row row : ConfiguredReportQuery.read(statement.getSql(), statement.getParamsArray()).rows()) {
            rows.add(values(row, captions));
        }
        return new Table(captions, rows);
    }

    private List<String> captions(int reportId) {
        return configuredFields.findByReportIdAndSave(reportId, SAVED_AS).stream()
                .filter(field -> !StringUtils.trimToEmpty(field.getName()).matches(RptTableShadowFieldConst.fieldName))
                .map(ConfiguredReportService::caption).toList();
    }

    private static String caption(ReportConfig field) {
        String caption = StringUtils.trimToEmpty(field.getCaption());
        return caption.isEmpty() ? StringUtils.trimToEmpty(field.getName()) : caption;
    }

    private static List<String> values(ConfiguredReportQuery.Row row, List<String> captions) throws SQLException {
        List<String> values = new ArrayList<>();
        for (String caption : captions) {
            values.add(Objects.toString(row.value(caption), ""));
        }
        return values;
    }

    /**
     * The report as a file for a spreadsheet, with tabs between the values. A value that a spreadsheet would take for a
     * formula is made harmless.
     *
     * @throws ConfiguredReportQuery.LimitExceededException if the file is larger than a download may be
     */
    public byte[] csv(Table table) throws IOException, ConfiguredReportQuery.LimitExceededException {
        StringWriter text = new StringWriter();
        try (CSVPrinter csv = new CSVPrinter(text, TAB_SEPARATED)) {
            print(table.captions(), csv);
            for (List<String> row : table.rows()) {
                csv.println();
                print(row, csv);
            }
        }
        byte[] file = text.toString().getBytes(StandardCharsets.UTF_8);
        int maximumMb = ConfiguredReportQuery.Limit.CSV.configured();
        if (file.length > maximumMb * 1024L * 1024) {
            throw new ConfiguredReportQuery.LimitExceededException(ConfiguredReportQuery.Limit.CSV, maximumMb);
        }
        return file;
    }

    private static void print(List<String> values, CSVPrinter csv) throws IOException {
        for (String value : values) {
            csv.print(SpreadsheetCsv.sanitizeCell(value));
        }
    }
}
