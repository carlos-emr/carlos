/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: GPL-3.0-or-later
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
package io.github.carlos_emr.carlos.report.reportByTemplate.actions;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import jakarta.servlet.http.HttpServletRequest;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;

import io.github.carlos_emr.carlos.report.reportByTemplate.ReportCsvDownloads;
import io.github.carlos_emr.carlos.report.reportByTemplate.ReportObject;

/**
 * View model for {@code resultReport.jsp}, collecting rendered result tables, held-back CSV flags,
 * download token metadata, and SQL preview lines so the JSP requires zero scriptlets and renders
 * table markup through null-safe CARLOS encoding.
 *
 * @param templateId String template identifier
 * @param title String report title
 * @param description String report description
 * @param sequenced boolean whether the template ran multiple sequential queries
 * @param queries List&lt;QueryResultItem&gt; rendered query results and withheld flags
 * @param exports List&lt;ExportItem&gt; downloadable query indices backed by {@link ReportCsvDownloads}
 * @param sqlLines List&lt;SqlLine&gt; formatted SQL preview lines
 * @param csvDownloadToken String opaque token referencing server-stored CSV results, may be {@code null}
 * @param csvWithheldMb Object configured CSV size limit in MiB when a download was withheld
 * @param csvWithheldSetting String optional {@code carlos.properties} key when limit can be raised
 * @since 2027-01-01
 */
public record ReportTemplateResultViewModel(
        String templateId,
        String title,
        String description,
        boolean sequenced,
        List<QueryResultItem> queries,
        List<ExportItem> exports,
        List<SqlLine> sqlLines,
        String csvDownloadToken,
        Object csvWithheldMb,
        String csvWithheldSetting) {

    private static final String DEFAULT_TABLE_CLASS = "reportTable";
    private static final String CLOSING_TABLE_TAG = "</table>";

    /**
     * Structured table model parsed from reporter HTML so {@code resultReport.jsp} encodes every
     * class attribute and cell value instead of emitting raw HTML.
     *
     * @param tableClass String CSS class attribute of the table, defaulting to {@code "reportTable"} when blank
     * @param rows List&lt;TableRow&gt; table rows in rendered order
     * @param headerRows List&lt;TableRow&gt; leading rows consisting entirely of header cells
     * @param bodyRows List&lt;TableRow&gt; remaining rows rendered inside {@code <tbody>}
     */
    public record ResultTable(
            String tableClass,
            List<TableRow> rows,
            List<TableRow> headerRows,
            List<TableRow> bodyRows) {

        public ResultTable {
            tableClass = tableClass == null || tableClass.isBlank() ? DEFAULT_TABLE_CLASS : tableClass;
            rows = rows == null ? List.of() : List.copyOf(rows);
            headerRows = headerRows == null ? List.of() : List.copyOf(headerRows);
            bodyRows = bodyRows == null ? List.of() : List.copyOf(bodyRows);
        }

        /**
         * Creates a table model splitting leading header rows from body rows automatically.
         *
         * @param tableClass String CSS class attribute of the table, defaulting to {@code "reportTable"} when blank
         * @param rows List&lt;TableRow&gt; table rows in rendered order
         */
        public ResultTable(String tableClass, List<TableRow> rows) {
            this(tableClass,
                    rows == null ? List.of() : List.copyOf(rows),
                    splitHeaderRows(rows),
                    splitBodyRows(rows));
        }

        /**
         * Returns leading rows consisting entirely of header cells so the JSP can emit
         * {@code <thead>} markup expected by DataTables even for legacy bare {@code <th>} output.
         *
         * @return List&lt;TableRow&gt; leading header rows
         */
        public List<TableRow> getHeaderRows() {
            return headerRows;
        }

        /**
         * Returns non-header rows rendered inside {@code <tbody>}.
         *
         * @return List&lt;TableRow&gt; body rows after the leading header rows
         */
        public List<TableRow> getBodyRows() {
            return bodyRows;
        }

        private static int headerRowCount(List<TableRow> rows) {
            if (rows == null) {
                return 0;
            }
            int count = 0;
            while (count < rows.size() && rows.get(count).isHeaderRow()) {
                count++;
            }
            return count;
        }

        private static List<TableRow> splitHeaderRows(List<TableRow> rows) {
            if (rows == null || rows.isEmpty()) {
                return List.of();
            }
            return List.copyOf(rows.subList(0, headerRowCount(rows)));
        }

        private static List<TableRow> splitBodyRows(List<TableRow> rows) {
            if (rows == null || rows.isEmpty()) {
                return List.of();
            }
            return List.copyOf(rows.subList(headerRowCount(rows), rows.size()));
        }

        /**
         * Parses reporter-generated HTML table markup into structured rows and cells.
         *
         * @param html String HTML fragment produced by a {@code Reporter}
         * @return ResultTable parsed table model, or {@code null} when {@code html} is {@code null}
         */
        public static ResultTable fromHtml(String html) {
            if (html == null) {
                return null;
            }
            Document fragment = Jsoup.parseBodyFragment(html);
            Element table = fragment.selectFirst("table");
            if (table == null) {
                return new ResultTable(DEFAULT_TABLE_CLASS, List.of());
            }
            List<TableRow> rows = new ArrayList<>();
            for (Element tr : table.select("tr")) {
                List<TableCell> cells = new ArrayList<>();
                for (Element cell : tr.children()) {
                    String tag = cell.tagName();
                    if ("th".equals(tag) || "td".equals(tag)) {
                        cells.add(new TableCell("th".equals(tag), cell.className(), cell.text()));
                    }
                }
                rows.add(new TableRow(tr.className(), cells));
            }
            return new ResultTable(table.className(), rows);
        }
    }

    /**
     * One rendered row of a parsed report result table.
     *
     * @param cssClass String CSS class attribute of the row, or empty when absent
     * @param cells List&lt;TableCell&gt; header or data cells in column order
     */
    public record TableRow(String cssClass, List<TableCell> cells) {

        public TableRow {
            cssClass = cssClass == null ? "" : cssClass;
            cells = cells == null ? List.of() : List.copyOf(cells);
        }

        /**
         * Returns whether this row contains at least one cell and every cell is a {@code th} element.
         *
         * @return boolean {@code true} when all cells in the row are header cells
         */
        public boolean isHeaderRow() {
            return !cells.isEmpty() && cells.stream().allMatch(TableCell::header);
        }
    }

    /**
     * One header or data cell of a parsed report result table.
     *
     * @param header boolean whether the cell is a {@code th} element
     * @param cssClass String CSS class attribute of the cell, or empty when absent
     * @param text String decoded plain text content of the cell
     */
    public record TableCell(boolean header, String cssClass, String text) {

        public TableCell {
            cssClass = cssClass == null ? "" : cssClass;
            text = text == null ? "" : text;
        }
    }

    /**
     * One query section rendered inside the report result container.
     *
     * @param index int zero-based query index
     * @param count int one-based query number
     * @param html String reporter-rendered HTML table or error message text
     * @param tableResult boolean whether {@code html} starts with {@code <table}
     * @param csvWithheld boolean whether this query's CSV exceeded the download limit
     * @param table ResultTable parsed table model when {@code tableResult} is {@code true}, otherwise {@code null}
     * @param trailingText String trimmed plain text following a closing {@code </table>} tag, or empty
     */
    public record QueryResultItem(
            int index,
            int count,
            String html,
            boolean tableResult,
            boolean csvWithheld,
            ResultTable table,
            String trailingText) {

        public QueryResultItem {
            html = html == null ? "" : html;
            trailingText = trailingText == null ? "" : trailingText;
        }

        /**
         * Creates a query result item, extracting any trailing text after {@code </table>}.
         *
         * @param index int zero-based query index
         * @param count int one-based query number
         * @param html String reporter-rendered HTML table or error message text
         * @param tableResult boolean whether {@code html} starts with {@code <table}
         * @param csvWithheld boolean whether this query's CSV exceeded the download limit
         * @param table ResultTable parsed table model when {@code tableResult} is {@code true}, otherwise {@code null}
         */
        public QueryResultItem(
                int index,
                int count,
                String html,
                boolean tableResult,
                boolean csvWithheld,
                ResultTable table) {
            this(index, count, html, tableResult, csvWithheld, table, extractTrailingText(tableResult, html));
        }

        /**
         * Returns plain text following a closing {@code </table>} tag (for example, the empty-state
         * notice appended by {@code INRReporter}).
         *
         * @return String trimmed trailing plain text, or empty when absent
         */
        public String getTrailingText() {
            return trailingText;
        }

        private static String extractTrailingText(boolean tableResult, String html) {
            if (!tableResult || html == null || html.isEmpty()) {
                return "";
            }
            int closeIndex = html.lastIndexOf(CLOSING_TABLE_TAG);
            if (closeIndex < 0) {
                return "";
            }
            String tail = html.substring(closeIndex + CLOSING_TABLE_TAG.length());
            if (tail.isBlank()) {
                return "";
            }
            return Jsoup.parseBodyFragment(tail).body().text().trim();
        }
    }

    /**
     * One downloadable query export form.
     *
     * @param queryIndex int zero-based query index posted as {@code resultIndex}
     * @param queryNumber int one-based query number shown for sequenced reports
     */
    public record ExportItem(int queryIndex, int queryNumber) { }

    /**
     * One query SQL preview line.
     *
     * @param lineNumber int one-based query number
     * @param text String trimmed SQL text (encoded by the JSP before display)
     */
    public record SqlLine(int lineNumber, String text) { }

    /**
     * Builds the result view model from attributes set by the active {@code Reporter}
     * and {@link ReportCsvDownloads#offer(HttpServletRequest, String, jakarta.servlet.http.HttpSession)}.
     *
     * @param request HttpServletRequest completed report request
     * @return ReportTemplateResultViewModel view model for {@code resultReport.jsp}
     */
    public static ReportTemplateResultViewModel from(HttpServletRequest request) {
        Object reportAttr = request.getAttribute("reportobject");
        if (!(reportAttr instanceof ReportObject report)) {
            return new ReportTemplateResultViewModel("", "", "", false, List.of(), List.of(), List.of(), null, null, null);
        }
        boolean sequenced = report.isSequence();
        List<QueryResultItem> queries = new ArrayList<>();
        List<SqlLine> sqlLines = new ArrayList<>();
        if (sequenced) {
            int length = request.getAttribute("sequenceLength") instanceof Integer count ? count : 0;
            for (int x = 0; x < length; x++) {
                String sql = asText(request.getAttribute("sql-" + x)).trim();
                String html = asText(request.getAttribute("resultsethtml-" + x));
                boolean tableResult = html.startsWith("<table");
                boolean withheld = Boolean.TRUE.equals(request.getAttribute("csvWithheld-" + x));
                queries.add(new QueryResultItem(x, x + 1, html, tableResult, withheld,
                        tableResult ? ResultTable.fromHtml(html) : null));
                sqlLines.add(new SqlLine(x + 1, sql));
            }
        } else {
            String sql = asText(request.getAttribute("sql")).trim();
            String html = asText(request.getAttribute("resultsethtml"));
            boolean tableResult = html.startsWith("<table");
            boolean withheld = Boolean.TRUE.equals(request.getAttribute("csvWithheld"));
            queries.add(new QueryResultItem(0, 1, html, tableResult, withheld,
                    tableResult ? ResultTable.fromHtml(html) : null));
            sqlLines.add(new SqlLine(1, sql));
        }
        Object downloadsAttr = request.getAttribute(ReportCsvDownloads.DOWNLOADS_ATTRIBUTE);
        List<?> downloads = downloadsAttr instanceof List<?> list ? list : List.of();
        String token = request.getAttribute(ReportCsvDownloads.TOKEN_ATTRIBUTE) instanceof String value ? value : null;
        List<ExportItem> exports = new ArrayList<>();
        if (token != null) {
            for (int x = 0; x < downloads.size(); x++) {
                if (Boolean.TRUE.equals(downloads.get(x))) {
                    exports.add(new ExportItem(x, x + 1));
                }
            }
        }
        Object withheldMb = request.getAttribute("csvWithheldMb");
        String withheldSetting = request.getAttribute("csvWithheldSetting") instanceof String setting ? setting : null;
        return new ReportTemplateResultViewModel(
                Objects.toString(report.getTemplateId(), ""),
                Objects.toString(report.getTitle(), ""),
                Objects.toString(report.getDescription(), ""),
                sequenced,
                List.copyOf(queries),
                List.copyOf(exports),
                List.copyOf(sqlLines),
                token,
                withheldMb,
                withheldSetting);
    }

    private static String asText(Object value) {
        return value instanceof String text ? text : "";
    }
}
