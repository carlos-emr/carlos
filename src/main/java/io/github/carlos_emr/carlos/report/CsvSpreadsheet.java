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
package io.github.carlos_emr.carlos.report;

import java.io.IOException;
import java.io.OutputStream;
import java.io.Reader;
import java.math.BigDecimal;
import java.util.Iterator;
import java.util.regex.Pattern;

import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;

/**
 * The CSV that the server keeps of a report as an XLSX workbook, read row by row so that no table is ever held whole.
 */
public final class CsvSpreadsheet {

    private static final Pattern CANONICAL_DECIMAL = Pattern.compile("-?(?:0|[1-9]\\d*+)(?:\\.\\d++)?");

    /** A CSV that can be read more than once. */
    @FunctionalInterface
    public interface Source {
        Reader open() throws IOException;
    }

    private CsvSpreadsheet() {
    }

    /**
     * Reads every row and checks that a workbook can hold it.
     *
     * @throws IOException if the CSV cannot be parsed
     * @throws java.io.UncheckedIOException if the CSV cannot be parsed further on
     * @throws IllegalArgumentException if there are too many rows or a cell is too long
     */
    public static void check(Source csv) throws IOException {
        try (CSVParser parser = CSVParser.parse(csv.open(), CSVFormat.DEFAULT)) {
            long rows = 0;
            for (CSVRecord line : parser) {
                if (++rows > SpreadsheetExport.MAX_ROWS) {
                    throw new IllegalArgumentException("Too many spreadsheet rows");
                }
                SpreadsheetExport.checkRow(cells(line, rows == 1));
            }
        }
    }

    /** Writes the workbook; the caller has {@linkplain #check checked} the CSV and owns the stream. */
    public static void write(Source csv, OutputStream output) throws IOException {
        try (CSVParser parser = CSVParser.parse(csv.open(), CSVFormat.DEFAULT)) {
            Iterator<CSVRecord> lines = parser.iterator();
            Iterable<Object[]> rows = () -> new Iterator<>() {
                private boolean header = true;

                @Override
                public boolean hasNext() {
                    return lines.hasNext();
                }

                @Override
                public Object[] next() {
                    Object[] row = cells(lines.next(), header);
                    header = false;
                    return row;
                }
            };
            SpreadsheetExport.writeRows(output, rows);
        }
    }

    /**
     * One CSV record as workbook cells: ordinary numbers become numbers, except in the first (header) row,
     * and everything else stays text.
     */
    private static Object[] cells(CSVRecord line, boolean header) {
        Object[] cells = new Object[line.size()];
        for (int i = 0; i < cells.length; i++) {
            String value = line.get(i);
            // This server-kept CSV was produced by SpreadsheetCsv, which adds exactly
            // one tab before guarded text (including every original leading tab).
            // XLSX string cells cannot execute formulas, so restore the raw value.
            if (value.startsWith("\t")) value = value.substring(1);
            Double numeric = header ? null : exactSpreadsheetNumber(value);
            cells[i] = numeric == null ? value : numeric;
        }
        return cells;
    }

    /**
     * Keeps ordinary report numbers usable in calculations, while preserving ambiguous
     * identifiers and values beyond Excel's 15-digit precision as text. CSV has no type
     * metadata, so only canonical decimal notation is eligible for numeric conversion.
     */
    private static Double exactSpreadsheetNumber(String value) {
        // Restore legacy whitespace handling for numeric detection only; text stays exact.
        value = value.trim();
        // At most 15 digits plus a sign and decimal separator; bound parsing work too.
        if (value.length() > 17 || !CANONICAL_DECIMAL.matcher(value).matches()) return null;
        BigDecimal decimal = new BigDecimal(value);
        if (decimal.precision() > 15 || (decimal.signum() == 0 && value.startsWith("-"))) return null;
        double number = decimal.doubleValue();
        return Double.isFinite(number) && BigDecimal.valueOf(number).compareTo(decimal) == 0 ? number : null;
    }
}
