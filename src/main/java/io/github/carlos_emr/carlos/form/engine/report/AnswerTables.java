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
package io.github.carlos_emr.carlos.form.engine.report;

import io.github.carlos_emr.carlos.commn.printing.PdfFonts;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.plan.Question;
import io.github.carlos_emr.carlos.form.engine.report.PrintedAnswers.Place;
import io.github.carlos_emr.carlos.form.engine.report.PrintedAnswers.Row;
import java.awt.Color;
import java.text.Bidi;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.regex.Pattern;
import org.openpdf.text.Font;
import org.openpdf.text.Rectangle;
import org.openpdf.text.pdf.BaseFont;
import org.openpdf.text.pdf.PdfPCell;
import org.openpdf.text.pdf.PdfPTable;
import org.openpdf.text.pdf.PdfWriter;

/** Pages that list questions with their complete answers: the automatic report and the continuation. */
final class AnswerTables {
    /** A repeating group with more questions than this is printed as one list for each row. */
    private static final int MAX_COLUMNS = 6;
    private static final Pattern SIGNS = Pattern.compile("[^\\p{L}\\p{N}]+");
    private static final Font TITLE = PdfFonts.getFont(BaseFont.HELVETICA_BOLD, 12);
    private static final Font HEADING = PdfFonts.getFont(BaseFont.HELVETICA_BOLD, 9.5f);
    private static final Font LABEL = PdfFonts.getFont(BaseFont.HELVETICA, 8, Font.NORMAL, Color.DARK_GRAY);
    private static final Font TEXT = PdfFonts.getFont(BaseFont.HELVETICA, 9);

    private final ReportValues values;
    private final PrintedAnswers printed;
    private final Paper paper;
    /** Whether a list left out a box without a tick. */
    private boolean openBoxes;

    AnswerTables(ReportValues values, PrintedAnswers printed, Paper paper) {
        this.values = values;
        this.printed = printed;
        this.paper = paper;
    }

    /** Repeated on every listed page: what this is, whose it is, and which revision. */
    PdfPTable heading(String title, Located report) {
        var table = new PdfPTable(1);
        table.addCell(cell(title, TITLE, Rectangle.NO_BORDER));
        table.addCell(cell(whose(values, report), TEXT, Rectangle.BOTTOM));
        return table;
    }

    /**
     * Whose record this is: name, date of birth and number from the chart, what else the package wants said there, such as another name
     * that the form was saved with, and when it was recorded. A loose page with this line can go back into the right chart.
     */
    static String whose(ReportValues values, Located report) {
        var parts = new ArrayList<String>();
        var said = new HashSet<List<String>>();
        String health = fact(values, "patient.hin");
        String[][] chart = {{"chartOf", fact(values, "patient.fullName")}, {"born", fact(values, "patient.birthDate")},
            health.isBlank() ? new String[] {"chartNumber", fact(values, "patient.chartNo")} : new String[] {"healthNumber", (health + " " + fact(values, "patient.hinVersion")).strip()}};
        for (String[] line : chart) {
            if (!line[1].isBlank() && said.add(words(line[1]))) parts.add(values.word(line[0], line[1]));
        }
        for (Located line : report.at("continuation").at("header").items()) {
            String value = values.text(line.at("value"), values.context());
            if (!value.isBlank() && said.add(words(value))) parts.add(values.message(line.at("label"), values.context()) + ": " + value);
        }
        Object edited = values.context().record("edited");
        if (edited != null) parts.add(values.word("recorded", values.text(edited)));
        return String.join("   ", parts);
    }

    private static String fact(ReportValues values, String name) {
        Object value = values.context().fact(name);
        return value == null ? "" : values.text(value);
    }

    /** The same name can be written in another order or with other signs. For a date that would be another day, so digits are the same only when all of them are. */
    private static List<String> words(String text) {
        if (text.chars().noneMatch(Character::isLetter)) return List.of(text.strip());
        return SIGNS.splitAsStream(text.toLowerCase(Locale.ROOT)).filter(word -> !word.isEmpty()).sorted().toList();
    }

    /** The automatic chart list includes hidden and unticked questions, with an explicit answer when recorded. */
    void questions(boolean complete) {
        FormPlan plan = values.plan();
        var groups = new HashSet<String>();
        String page = null;
        PdfPTable list = null;
        for (Question question : plan.questions().values()) {
            if (!Objects.equals(page, question.page())) {
                list = close(list);
                page = question.page();
                String wanted = page;
                plan.pages().stream().filter(candidate -> candidate.id().equals(wanted)).findFirst().ifPresent(found -> section(values.message(found.label())));
            }
            if (question.group() != null) {
                if (!groups.add(question.group())) continue;
                list = close(list);
                group(question.group(), complete);
                continue;
            }
            List<Place> places = printed.places(question, null);
            // A hidden answer is listed behind the report, with the others that have no question on the form.
            if (!complete && question.isHidden()) continue;
            if (list == null) list = list();
            entry(list, question, null, complete);
            places.forEach(printed::add);
        }
        close(list);
        if (openBoxes) section(values.word("unticked"));
    }

    private void group(String id, boolean complete) {
        FormPlan plan = values.plan();
        List<Question> members = plan.questions().values().stream().filter(question -> id.equals(question.group())).toList();
        FormPlan.Group group = plan.groups().get(id);
        section(group == null || group.text() == null || group.text().isBlank() ? id : group.text());
        List<Row> rows = printed.rows(id);
        if (rows.isEmpty()) {
            PdfPTable none = list();
            List<Question> remarked = printed.remarked(id);
            if (values.isUnread(id) || remarked.isEmpty()) entry(none, values.word(values.isUnread(id) ? "unread" : "noRows"), "");
            (complete ? members : remarked).forEach(member -> entry(none, values.label(member), printed.remark(member, null).strip()));
            close(none);
        } else if (members.size() > MAX_COLUMNS) {
            for (Row row : rows) {
                section(values.word("row", row.number()));
                PdfPTable list = list();
                members.forEach(member -> entry(list, member, row, complete));
                close(list);
            }
        } else {
            var table = table(members.size());
            table.setHeaderRows(1);
            members.forEach(member -> table.addCell(cell(values.label(member), LABEL, Rectangle.BOX)));
            for (Row row : rows) members.forEach(member -> table.addCell(cell(shown(member, row, complete), TEXT, Rectangle.BOX)));
            close(table);
        }
        members.forEach(member -> printed.places(member, null).forEach(printed::add));
    }

    private void entry(PdfPTable list, Question question, Row row, boolean complete) {
        String text = shown(question, row, complete);
        if (!complete && question.isTick() && text.isEmpty()) openBoxes = true;
        else entry(list, values.label(question), text);
    }

    private String shown(Question member, Row row, boolean complete) {
        String value = printed.places(member, row).stream().map(place -> complete ? values.shown(member, place.answer()) : values.listed(member, place.answer())).findFirst().orElse("");
        return (value + printed.remark(member, row)).strip();
    }

    void section(String text) {
        if (text.isBlank()) return;
        var table = table(1);
        table.setSpacingBefore(10);
        table.setKeepTogether(true);
        table.addCell(cell(text, HEADING, Rectangle.NO_BORDER));
        paper.add(table);
    }

    void entries(String title, List<Continuation.Entry> entries) {
        if (entries.isEmpty()) return;
        section(title);
        PdfPTable list = list();
        entries.forEach(entry -> entry(list, (entry.reference() + " " + entry.label()).strip(), entry.text()));
        close(list);
    }

    private static void entry(PdfPTable list, String label, String text) {
        list.addCell(cell(label, LABEL, Rectangle.BOTTOM));
        list.addCell(cell(text, TEXT, Rectangle.BOTTOM));
    }

    private PdfPTable close(PdfPTable table) {
        if (table != null) paper.add(table);
        return null;
    }

    private static PdfPTable list() {
        PdfPTable table = table(2);
        table.setWidths(new float[] {2, 3});
        return table;
    }

    private static PdfPTable table(int columns) {
        var table = new PdfPTable(columns);
        table.setWidthPercentage(100);
        table.setSpacingBefore(3);
        table.setSplitLate(false);
        return table;
    }

    private static PdfPCell cell(String text, Font font, int border) {
        String lines = text.replace("\r\n", "\n").replace('\r', '\n').replace('\t', ' ');
        var cell = new PdfPCell(Paper.phrase(lines, font));
        cell.setBorder(border);
        cell.setBorderColor(Color.LIGHT_GRAY);
        cell.setPadding(3);
        if (Bidi.requiresBidi(lines.toCharArray(), 0, lines.length())) cell.setRunDirection(PdfWriter.RUN_DIRECTION_DEFAULT);
        return cell;
    }
}
