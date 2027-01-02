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
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.report.pageUtil;

import java.util.ArrayList;
import java.util.List;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;

/**
 * Structured table view model for Query by Example results so {@code RptByExample.jsp} renders every header
 * and cell through null-safe CARLOS encoding instead of emitting raw HTML.
 *
 * @param rows table rows in rendered order
 * @since 2027-01-01
 */
public record QueryByExampleResultTableViewModel(List<Row> rows) {

    public QueryByExampleResultTableViewModel {
        rows = List.copyOf(rows);
    }

    /**
     * One rendered row of the result table.
     *
     * @param cssClass CSS class attribute of the row, or empty when absent
     * @param cells    header or data cells in column order
     */
    public record Row(String cssClass, List<Cell> cells) {

        public Row {
            cssClass = cssClass == null ? "" : cssClass;
            cells = List.copyOf(cells);
        }
    }

    /**
     * One header or data cell of the result table.
     *
     * @param header   whether the cell is a {@code th} element
     * @param cssClass CSS class attribute of the cell, or empty when absent
     * @param text     decoded plain text content of the cell
     */
    public record Cell(boolean header, String cssClass, String text) {

        public Cell {
            cssClass = cssClass == null ? "" : cssClass;
            text = text == null ? "" : text;
        }
    }

    /**
     * Parses bounded HTML table output produced by {@code RptResultStruct} into structured rows and cells.
     *
     * @param html String bounded HTML markup from {@code QueryResult.html()}
     * @return QueryByExampleResultTableViewModel parsed table model, or {@code null} when {@code html} is {@code null}
     */
    public static QueryByExampleResultTableViewModel fromHtml(String html) {
        if (html == null) {
            return null;
        }
        Document fragment = Jsoup.parseBodyFragment(html);
        Element table = fragment.selectFirst("table#results");
        if (table == null) {
            table = fragment.selectFirst("table");
        }
        if (table == null) {
            return new QueryByExampleResultTableViewModel(List.of());
        }
        List<Row> rows = new ArrayList<>();
        for (Element tr : table.select("tr")) {
            List<Cell> cells = new ArrayList<>();
            for (Element cell : tr.children()) {
                String tag = cell.tagName();
                if ("th".equals(tag) || "td".equals(tag)) {
                    cells.add(new Cell("th".equals(tag), cell.className(), cell.text()));
                }
            }
            rows.add(new Row(tr.className(), cells));
        }
        return new QueryByExampleResultTableViewModel(rows);
    }
}
