/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
package io.github.carlos_emr.carlos.chartspace;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.List;

/**
 * JSON of a ChartSpace list block (Documents, Labs, Ticklers, Measurements, Consultations, Forms,
 * eForms): {@code {"status":"OK"|"EMPTY"|"NO_ACCESS"|"ERROR","items":[...]}}, one row per item in the
 * legacy eChart box's order. One shape for every list block lets the page render them with one
 * renderer.
 *
 * @param status the block's load status
 * @param items  the rows, empty unless {@code status} is OK
 * @param incomplete true if available rows must be accompanied by a partial-result warning
 * @since 2026-11-30
 */
public record RowBlockDto(BlockStatus status, List<Row> items,
                          @JsonInclude(JsonInclude.Include.NON_DEFAULT) boolean incomplete) implements ChartSpaceBlockData {

    /** The usual response, with no partial-result warning. */
    public RowBlockDto(BlockStatus status, List<Row> items) {
        this(status, items, false);
    }

    public RowBlockDto {
        items = status == BlockStatus.OK && items != null ? List.copyOf(items) : List.of();
    }

    /** @return {@code date} as yyyy-MM-dd, or an empty string for {@code null} */
    public static String isoDay(java.util.Date date) {
        return date == null ? "" : new java.text.SimpleDateFormat("yyyy-MM-dd").format(date);
    }

    /** @return the block's EMPTY or OK answer for {@code rows} */
    public static RowBlockDto of(List<Row> rows) {
        return rows == null || rows.isEmpty() ? new RowBlockDto(BlockStatus.EMPTY, List.of())
                : new RowBlockDto(BlockStatus.OK, rows);
    }

    /**
     * One row. Text is stored text, never markup; the page writes it as text.
     *
     * @param title the row's text (a document description, a lab name, a tickler message...)
     * @param value a short value shown after the title (a measurement's reading), else empty
     * @param date  the row's date (yyyy-MM-dd), else empty
     * @param hint  tooltip text (a document's type, a consultation's status...), else empty
     * @param path  the legacy page that opens the item, relative to the application, else empty
     * @param flags the row's markers
     * @param details labelled facts shown when the pointer rests on the row (the consultant, an
     *              eForm's subject...); blank values are dropped
     */
    public record Row(String title, String value, String date, String hint, String path, List<RowFlag> flags,
                      List<Detail> details) {

        public Row {
            title = title == null ? "" : title;
            value = value == null ? "" : value;
            date = date == null ? "" : date;
            hint = hint == null ? "" : hint;
            path = path == null ? "" : path;
            flags = flags == null ? List.of() : List.copyOf(flags);
            details = details == null ? List.of()
                    : details.stream().filter(detail -> detail != null && !detail.value().isBlank()).toList();
        }

        /** A row without labelled details. */
        public Row(String title, String value, String date, String hint, String path, List<RowFlag> flags) {
            this(title, value, date, hint, path, flags, List.of());
        }
    }

    /**
     * One labelled fact about a row. The page labels it from {@code chartspace.detail.<key>}; for a
     * key in {@link #CODED} the value is a code the page names from the legacy bundle (a
     * consultation's status 1 to 5). Text, never markup. The legacy placeholder "N/A" counts as blank.
     *
     * @param key   one of the {@code chartspace.detail.*} keys (consultant, status, subject...)
     * @param value the fact, or a code for a coded key
     */
    public record Detail(String key, String value) {

        /** Keys whose value is a code, not text. */
        public static final java.util.Set<String> CODED = java.util.Set.of("consultStatus", "urgency");

        public Detail {
            key = key == null ? "" : key;
            value = value == null ? "" : value.strip();
            // "N/A" is the legacy lists' placeholder for "none" (no specialist, no appointment).
            value = "N/A".equals(value) ? "" : value;
        }
    }
}
