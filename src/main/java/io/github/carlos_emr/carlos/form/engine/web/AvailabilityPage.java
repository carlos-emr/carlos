/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.form.engine.web;

import io.github.carlos_emr.carlos.form.engine.availability.AvailabilityReport;
import io.github.carlos_emr.carlos.form.engine.availability.AvailabilityReport.Kind;
import io.github.carlos_emr.carlos.form.engine.availability.AvailabilityReport.Line;
import io.github.carlos_emr.carlos.utility.SpreadsheetCsv;
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.ResourceBundle;
import java.util.stream.Stream;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVPrinter;

/**
 * The administration report as the page and its CSV file show it: chosen lines in the chosen order, and the addresses that
 * change the choice.
 */
public record AvailabilityPage(String language, AvailabilityReport report, Choice choice, List<Line> lines) {
    static final String ROUTE = "/form/nativeHandlers";
    /** The same report as a CSV file. */
    static final String FILE = "/form/nativeHandlersExport";
    private static final String TEXTS = "form.engine.report.";
    private static final DateTimeFormatter MINUTE = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    /** Columns that the page can sort by. Numbers and dates start with the greatest. */
    public enum Column {
        KIND(Comparator.comparing(Line::kind), false), LABEL(Comparator.comparing(Line::label, String.CASE_INSENSITIVE_ORDER), false),
        RELEASE(Comparator.comparing(Line::release, Comparator.nullsLast(Comparator.naturalOrder())), false),
        STATE(Comparator.comparing(Line::state), false), RECORDS(Comparator.comparing(Line::records, Comparator.nullsFirst(Comparator.naturalOrder())), true),
        LAST_SAVED(Comparator.comparing(Line::lastSaved, Comparator.nullsFirst(Comparator.naturalOrder())), true);
        private final Comparator<Line> ascending;
        private final boolean startsDescending;

        Column(Comparator<Line> ascending, boolean startsDescending) {
            this.ascending = ascending;
            this.startsDescending = startsDescending;
        }
    }

    /**
     * What the administrator wants to see. An unknown value is no choice.
     *
     * @param all also the lines that need nothing; null when the administrator has not chosen
     * @param kind null for every kind
     * @param state null for every state
     * @param text part of a name, key, release or detail, never null
     * @param sort null for the order of the report
     */
    public record Choice(Boolean all, Kind kind, String state, String text, Column sort, boolean descending) {
        static Choice of(HttpServletRequest request) {
            String show = request.getParameter("show");
            Column sort = constant(Column.class, request.getParameter("sort"));
            String text = Objects.toString(request.getParameter("text"), "").strip();
            return new Choice("all".equals(show) ? Boolean.TRUE : "attention".equals(show) ? Boolean.FALSE : null,
                    constant(Kind.class, request.getParameter("kind")), blankToNull(request.getParameter("state")),
                    text.substring(0, Math.min(text.length(), 100)), sort, "desc".equals(request.getParameter("order")));
        }

        private static <E extends Enum<E>> E constant(Class<E> type, String name) {
            return Stream.of(type.getEnumConstants()).filter(value -> value.name().equals(name)).findFirst().orElse(null);
        }

        private static String blankToNull(String text) {
            return text == null || text.isBlank() ? null : text;
        }

        private boolean takes(Line line) {
            return (all || line.needsAttention()) && (kind == null || line.kind() == kind) && (state == null || line.state().equals(state))
                    && (text.isEmpty() || Stream.of(line.label(), line.key(), line.release(), line.opener(), line.detail())
                    .anyMatch(value -> value != null && value.toLowerCase(Locale.ROOT).contains(text.toLowerCase(Locale.ROOT))));
        }
    }

    static AvailabilityPage of(AvailabilityReport report, Choice wanted, Locale locale) {
        // Without a choice the page starts with what needs attention, and with everything when nothing does.
        Choice choice = wanted.all() != null ? wanted : new Choice(report.lines().stream().noneMatch(Line::needsAttention), wanted.kind(), wanted.state(),
                wanted.text(), wanted.sort(), wanted.descending());
        Stream<Line> lines = report.lines().stream().filter(choice::takes);
        if (choice.sort() != null) lines = lines.sorted(choice.descending() ? choice.sort().ascending.reversed() : choice.sort().ascending);
        return new AvailabilityPage(locale.toLanguageTag(), report, choice, lines.toList());
    }

    public long attention() {
        return report.lines().stream().filter(Line::needsAttention).count();
    }

    /** Saved records that a setting leaves out of the chart. The page always says so, because nobody else sees it. */
    public long notListed() {
        return report.lines().stream().filter(line -> line.state().equals(AvailabilityReport.NOT_LISTED)).mapToLong(Line::records).sum();
    }

    public String notListedUrl() {
        return ROUTE + "?show=all&state=" + AvailabilityReport.NOT_LISTED;
    }

    public List<Kind> kinds() {
        return List.of(Kind.values());
    }

    public List<String> states() {
        return report.lines().stream().map(Line::state).distinct().sorted().toList();
    }

    public List<Column> columns() {
        return List.of(Column.values());
    }

    public String created() {
        return MINUTE.format(report.created());
    }

    public String saved(Line line) {
        return text(line.lastSaved());
    }

    /** Name of the text that says what to do about a line. */
    public String remedy(Line line) {
        return line.kind() == Kind.MENU ? Kind.MENU.name() : line.state();
    }

    /** For {@code aria-sort}. */
    public String sorted(Column column) {
        return column != choice.sort() ? "none" : choice.descending() ? "descending" : "ascending";
    }

    public String sortUrl(Column column) {
        boolean descending = column == choice.sort() ? !choice.descending() : column.startsDescending;
        return url(ROUTE, choice.all(), column, descending);
    }

    public String showUrl(boolean all) {
        return url(ROUTE, all, choice.sort(), choice.descending());
    }

    public String csvUrl() {
        return url(FILE, choice.all(), choice.sort(), choice.descending());
    }

    public String againUrl() {
        return FormUrls.add(showUrl(choice.all()), "again", "true");
    }

    private String url(String path, boolean all, Column sort, boolean descending) {
        String url = FormUrls.add(path, "show", all ? "all" : "attention");
        if (choice.kind() != null) url = FormUrls.add(url, "kind", choice.kind().name());
        if (choice.state() != null) url = FormUrls.add(url, "state", choice.state());
        if (!choice.text().isEmpty()) url = FormUrls.add(url, "text", choice.text());
        return sort == null ? url : FormUrls.add(FormUrls.add(url, "sort", sort.name()), "order", descending ? "desc" : "asc");
    }

    /** The shown lines, with a mark at the start that makes spreadsheets read the file as UTF-8. */
    String csv(ResourceBundle texts) throws IOException {
        var file = new StringBuilder("\uFEFF");
        try (var printer = new CSVPrinter(file, CSVFormat.EXCEL)) {
            for (String column : List.of("column.KIND", "column.LABEL", "column.key", "column.RELEASE", "column.policy", "column.required", "column.STATE",
                    "column.attention", "column.RECORDS", "column.LAST_SAVED", "column.opener", "column.detail", "column.remedy")) {
                printer.print(SpreadsheetCsv.sanitizeCell(texts.getString(TEXTS + column)));
            }
            printer.println();
            for (Line line : lines) {
                for (String cell : cells(line, texts)) printer.print(SpreadsheetCsv.sanitizeCell(cell));
                printer.println();
            }
        }
        return file.toString();
    }

    private String[] cells(Line line, ResourceBundle texts) {
        return new String[] {texts.getString(TEXTS + "kind." + line.kind()), line.label(), line.key(), line.release(),
                line.policy() == null ? null : texts.getString(TEXTS + "policy." + line.policy()), answer(line.required(), texts),
                texts.getString(TEXTS + "state." + line.state()), answer(line.needsAttention(), texts), line.records() == null ? null : line.records().toString(),
                text(line.lastSaved()), line.opener(), line.detail(), texts.getString(TEXTS + "remedy." + remedy(line))};
    }

    private static String answer(boolean yes, ResourceBundle texts) {
        return texts.getString(TEXTS + (yes ? "yes" : "no"));
    }

    private static String text(LocalDateTime moment) {
        return moment == null ? "" : MINUTE.format(moment);
    }
}
