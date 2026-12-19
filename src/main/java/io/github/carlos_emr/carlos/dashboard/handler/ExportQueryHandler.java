/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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

import java.util.List;
import java.util.Map;

import org.apache.commons.text.StringEscapeUtils;

import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.dashboard.query.Column;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SpreadsheetCsv;

public class ExportQueryHandler extends AbstractQueryHandler {

    private static Logger logger = MiscUtils.getLogger();
    private static final char SEPARATOR = ',';

    private String csvFile;

    private String[] columnNames;

    private int exportedRowCount;

    public ExportQueryHandler() {
        // default
    }

    @Override
    protected boolean isPatientScopedResult() {
        return true;
    }

    @Override
    public List<?> execute() {

        logger.info("Executing Export Query");

        List<?> results = super.execute();
        setCsvFile(results);
        return results;
    }

    @Override
    public void setQuery(String query) {
        BoundQuery built = super.buildBoundQuery(query);
        super.setBoundQuery(built);
        super.setQuery(built.sql());
    }

    @Override
    public void setColumns(List<Column> columns) {
        columnNames = new String[columns.size()];

        for (int i = 0; i < columns.size(); i++) {
            columnNames[i] = columns.get(i).getTitle();
        }
        super.setColumns(columns);
    }

    public String getCsvFile() {
        return csvFile;
    }

    public int getExportedRowCount() {
        return exportedRowCount;
    }

    @SuppressWarnings("unchecked")
    private void setCsvFile(List<?> results) {
        if (columnNames == null) {
            this.csvFile = "";
            this.exportedRowCount = 0;
            return;
        }

        StringBuilder stringBuilder = new StringBuilder();

        stringBuilder.append(writeLine(columnNames));

        for (int rowIndex = 0; rowIndex < results.size(); rowIndex++) {
            Map<String, ?> result = (Map<String, ?>) results.get(rowIndex);
            Object[] resultArray = new Object[columnNames.length];

            for (int columnIndex = 0; columnIndex < columnNames.length; columnIndex++) {
                resultArray[columnIndex] = result.get(columnNames[columnIndex]);
            }

            stringBuilder.append(writeLine(resultArray));
        }

        this.exportedRowCount = results.size();
        this.csvFile = stringBuilder.toString();
    }

    /** Serializes one CSV record, preserving embedded delimiters and representing SQL NULL as empty. */
    static String writeLine(Object[] line) {
        StringBuilder record = new StringBuilder();
        for (int i = 0; i < line.length; i++) {
            if (i > 0) record.append(SEPARATOR);
            record.append(escapeCell(line[i] == null ? "" : line[i].toString()));
        }
        return record.append("\n").toString();
    }
    /** Neutralizes spreadsheet formulas before applying CSV quoting, retaining plain negative amounts. */
    private static String escapeCell(String text) {
        text = SpreadsheetCsv.sanitizeCell(text);
        // A tab alone does not cause escapeCsv to quote a field, but spreadsheet guards need quoting.
        if (text.startsWith("\t")) return "\"" + text.replace("\"", "\"\"") + "\"";
        return StringEscapeUtils.escapeCsv(text);
    }

}
