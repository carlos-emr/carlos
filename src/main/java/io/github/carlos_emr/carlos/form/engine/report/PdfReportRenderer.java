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

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.documentManager.htmlpdf.service.HtmlPdfRenderService;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.plan.KeptGroup;
import io.github.carlos_emr.carlos.form.engine.plan.Question;
import io.github.carlos_emr.carlos.form.engine.plan.Reports;
import io.github.carlos_emr.carlos.form.engine.report.PrintedAnswers.Place;
import io.github.carlos_emr.carlos.form.engine.report.PrintedAnswers.Row;
import io.github.carlos_emr.carlos.form.engine.report.ReportValues.Holds;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Clock;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/**
 * Prints the reports of a package as PDF: pages drawn by coordinates over page art, documents written in the layout
 * vocabulary, and lists of all questions. A recorded answer that the sheets do not show is listed behind them, or the report is
 * refused; which answers were shown is taken from what was drawn. Every page has the confidentiality statement of the site, its
 * number and the day of printing at the foot. On one day the same revision always gives the same bytes.
 */
@Service
public class PdfReportRenderer implements ReportRenderer {
    private static final Logger LOGGER = MiscUtils.getLogger();
    private static final int NAMED_QUESTIONS = 5;
    private static final int KNOWN_PAGES = 256;
    private final HtmlPdfRenderService documents;
    private final Supplier<String> statement;
    private final Clock clock;
    private final Cache<Artwork.Ink, PageInk> inks = Caffeine.newBuilder().maximumSize(KNOWN_PAGES).build();

    @Autowired
    public PdfReportRenderer(HtmlPdfRenderService documents) {
        this(documents, CarlosProperties::getConfidentialityStatement, Clock.systemUTC());
    }

    /** @param statement confidentiality statement of the site, null or blank when it has none */
    PdfReportRenderer(HtmlPdfRenderService documents, Supplier<String> statement, Clock clock) {
        this.documents = documents;
        this.statement = statement;
        this.clock = clock;
    }

    /** One flowing sheet, using the same pagination, fonts and undisplayed answers as a package report. */
    private static Reports.Report answerList(FormPlan plan) {
        var source = com.fasterxml.jackson.databind.node.JsonNodeFactory.instance.objectNode();
        source.put("title", plan.title());
        source.putArray("sheets").addObject();
        return new Reports.Report("", io.github.carlos_emr.carlos.form.engine.plan.Message.of(plan.title()), null, false, source, Map.of());
    }

    @Override
    public byte[] render(ReportRequest request) throws ReportRefused {
        FormPlan plan = request.plan();
        boolean answers = request.report() == null && request.selection() == null && plan.reports().reports().isEmpty();
        Reports.Report report = answers ? answerList(plan) : plan.reports().reports().get(request.report());
        if (report == null) throw new IllegalArgumentException("Unknown report");
        var values = new ReportValues(request);
        var source = new Located(report.source(), "/reports/" + report.id());
        requireRead(source.at("requires").items().stream().map(name -> request.unavailable().get(name.node().asText())).filter(Objects::nonNull).distinct().toList(), values);
        for (Located check : source.at("checks").items()) {
            switch (values.holds(check, "refuseWhen", values.context())) {
                case YES -> throw new ReportRefused(values.message(check.at("message"), values.context()), items(values, check.pointer()));
                case UNREAD -> requireRead(values.unread(), values);
                case NO -> { }
                default -> throw new IllegalStateException("Unknown answer of a condition");
            }
        }
        List<Located> all = source.at("sheets").items();
        List<Located> chosen = chosen(report, request, all, values);
        Set<String> elsewhere = elsewhere(values, source, chosen);
        // Beside a suggestion stands that it is one. That is not enough for a report of saved records.
        boolean unsaved = isUnsaved(values, source, chosen, elsewhere, request.unsaved(), report.showsUnsaved() ? request.suggested() : Set.of());
        if (unsaved && !report.showsUnsaved()) throw new ReportRefused(values.word("savedOnly"), List.of());
        var printed = new PrintedAnswers(plan, request.answers(), Contradictions.remarks(values, request));
        var warnings = new ArrayList<String>();
        if (unsaved) warnings.add(values.word("unsaved"));
        if (request.correctedFrom() != null) {
            warnings.add(values.word("corrected", request.correctedFrom(), plan.release(), values.context().record("edited").toString()));
        }
        if (source.flag("sampleMark", false)) warnings.add(values.word("sample"));
        String confidential = ReportValues.trimmed(Objects.requireNonNullElse(statement.get(), "").replaceAll("[\\p{Cc}&&[^\\s]]", "")).replaceAll("\\s+", " ");
        try (var paper = new Paper(values, values.message(report.title()), warnings, confidential, LocalDate.now(clock.withZone(values.context().zone())))) {
            var continuation = new Continuation();
            print(values, printed, paper, continuation, source, chosen, request);
            finish(values, printed, paper, continuation, source, elsewhere, request);
            byte[] pdf = paper.finish(edited(values));
            if (!paper.crowded().isEmpty()) LOGGER.warn("reports.json {} of {} has no room for a sentence of the confidentiality statement, or for the page number, at the foot of the sheets {}", source.pointer(), plan.id(), paper.crowded());
            return pdf;
        } catch (Paper.TooLong error) {
            throw new ReportRefused(values.word("tooLong", Paper.MAX_PAGES), List.of());
        }
    }

    /** Without these results nobody can say what belongs on the paper, or the package does not want a paper without them. */
    private static void requireRead(List<String> reasons, ReportValues values) throws ReportRefused {
        if (!reasons.isEmpty()) throw new ReportRefused(values.word("unreadRefused", String.join(" ", reasons)), List.of());
    }

    private static List<Located> chosen(Reports.Report report, ReportRequest request, List<Located> sheets, ReportValues values) throws ReportRefused {
        String wanted = request.selection() == null ? report.source().path("defaultSelection").textValue() : request.selection();
        if (wanted == null) return sheets;
        List<Reports.Selection> chosen = report.chosen(wanted);
        if (chosen.isEmpty()) throw new IllegalArgumentException("Unknown selection");
        for (Reports.Selection selection : chosen) {
            Holds holds = values.holds(selection.when());
            if (holds == Holds.UNREAD) requireRead(values.unread(), values);
            if (holds != Holds.YES) throw new ReportRefused(values.word("nothing"), List.of());
        }
        return sheets.stream().filter(sheet -> chosen.stream().anyMatch(selection -> selection.sheets().contains(sheet.text("id", "")))).toList();
    }

    private void print(ReportValues values, PrintedAnswers printed, Paper paper, Continuation continuation, Located source, List<Located> sheets,
                       ReportRequest request) throws ReportRefused {
        var artwork = new Artwork(values.plan().assets(), inks, paper);
        boolean nothing = true;
        for (Located sheet : sheets) {
            Holds holds = values.holds(sheet, "when", values.context());
            if (holds == Holds.UNREAD) requireRead(values.unread(), values);
            if (holds != Holds.YES) continue;
            nothing = false;
            if (sheet.has("marks")) {
                new MarkSheet(values, printed, continuation, artwork, paper, source, sheet).draw(sheet.at("marks"), values.context());
            } else if (sheet.has("body")) {
                var document = new DocumentSheet(values, printed, artwork, documents);
                append(paper, sheet.text("id", ""), document.render(sheet), document.pages(), AnswerTables.whose(values, source));
                for (String plot : document.plots()) {
                    Located art = ChartPlot.source(values, plot);
                    if (!art.present()) throw new IllegalStateException("Unknown plot in report");
                    new MarkSheet(values, printed, continuation, artwork, paper, Located.NONE, art).drawPlot(plot, values.context());
                }
            } else {
                var tables = new AnswerTables(values, printed, paper);
                float width = sheet.has("size") ? (float) sheet.node().get("size").get(0).asDouble() : 612;
                float height = sheet.has("size") ? (float) sheet.node().get("size").get(1).asDouble() : 792;
                paper.flow(width, height, tables.heading(values.message(source.at("title"), values.context()), source));
                tables.questions(request.report() == null);
            }
        }
        if (nothing) throw new ReportRefused(values.word("nothing"), List.of());
    }

    /** @param whose stands on every page after the first, which begins somewhere in the document */
    private static void append(Paper paper, String id, byte[] pdf, List<String> text, String whose) {
        try {
            var inks = new EnumMap<PageInk.Edge, PageInk[]>(PageInk.Edge.class);
            var reader = paper.reader(pdf);
            for (int page = 1; page <= reader.getNumberOfPages(); page++) {
                var size = reader.getPageSize(page);
                int index = page - 1;
                paper.sheet(id, size.getWidth(), size.getHeight(), true, edge -> inks.computeIfAbsent(edge, own -> inks(pdf, own))[index], null).addTemplate(paper.imported(reader, page), -size.getLeft(), -size.getBottom());
                if (text.get(page - 1).indexOf(Paper.REPLACEMENT) >= 0) paper.replaced();
                if (page > 1) paper.head(whose);
            }
        } catch (IOException error) {
            throw new UncheckedIOException(error);
        }
    }

    private static PageInk[] inks(byte[] pdf, PageInk.Edge edge) {
        try {
            return PageInk.ofPages(pdf, edge);
        } catch (IOException error) {
            throw new UncheckedIOException(error);
        }
    }

    /** Lists what is not on the sheets, or refuses. */
    private static void finish(ReportValues values, PrintedAnswers printed, Paper paper, Continuation continuation, Located source,
                               Set<String> elsewhere, ReportRequest request) throws ReportRefused {
        Map<String, Located> unplaced = unplaced(source);
        var missing = new ArrayList<Continuation.Entry>();
        var kept = new ArrayList<Continuation.Entry>();
        for (Place place : printed.missing()) {
            Question question = place.question();
            Located rule = unplaced.get(question.linkId());
            String print = leftover(values, rule, question);
            if ("omit".equals(print) || elsewhere.contains(question.linkId())) continue;
            if ("refuse".equals(print)) continuation.refused.add(question.linkId());
            String label = rule != null && rule.has("label") ? values.message(rule.at("label"), values.context()) : values.label(question);
            (question.isHidden() ? kept : missing).add(entry(values, printed, label, place));
        }
        if (!continuation.refused.isEmpty()) {
            String named = continuation.refused.stream().map(id -> values.plan().questions().get(id)).filter(Objects::nonNull)
                    .map(values::label).limit(NAMED_QUESTIONS).collect(Collectors.joining(", "));
            throw new ReportRefused(values.word("noRoom", named), List.copyOf(continuation.refused));
        }
        for (ReportRequest.Kept value : request.undisplayed()) {
            String text = ReportValues.trimmed(value.text());
            if (!value.details() && !text.isEmpty()) kept.add(new Continuation.Entry("", Objects.requireNonNullElse(value.label(), ""), values.stored(text)));
        }
        var remarks = new ArrayList<>(continuation.notes.stream().map(note -> new Continuation.Entry("", "", note)).toList());
        printed.openRemarks().forEach((cell, words) -> {
            Question question = values.plan().questions().get(cell.item());
            if (elsewhere.contains(cell.item())) return;
            ReportContext.Unread unread = values.context().unread();
            // A list that cannot be read has one line for all its questions.
            if (question.group() != null && cell.row() == null && unread.isAsked(ReportRequest.stored(question.group()))) return;
            Row row = cell.row() == null ? null : printed.rows(question.group()).stream().filter(own -> own.key().equals(cell.row())).findFirst().orElse(null);
            // A remark about a question in every row has no single answer beside it.
            String text = question.group() != null && row == null ? "" : printed.places(question, row).stream().map(place -> values.listed(question, place.answer())).findFirst().orElse("");
            if (text.isBlank() && cell.row() == null && unread.isAsked(ReportRequest.stored(cell.item()))) return;
            remarks.add(new Continuation.Entry("", label(values, values.label(question), row), text.isBlank() ? words : text + " \u2013 " + words));
        });
        if (continuation.overflowing.isEmpty() && continuation.notOnChart.isEmpty() && missing.isEmpty() && kept.isEmpty() && remarks.isEmpty()
                && values.unread().isEmpty()) return;
        var tables = new AnswerTables(values, printed, paper);
        Located title = source.at("continuation").at("title");
        boolean small = paper.width() < 300 || paper.height() < 400;
        paper.continuation(small ? 612 : paper.width(), small ? 792 : paper.height(), tables.heading(title.present() ? values.message(title, values.context())
                : values.word("continuation", values.message(source.at("title"), values.context())), source));
        tables.entries(values.word("overflowing"), continuation.overflowing);
        tables.entries(values.word("withoutPlace"), missing);
        tables.entries(PrintedAnswers.REMARK + " " + values.word("notOnChart"), continuation.notOnChart);
        tables.entries(values.word("unreadList"), values.unread().stream().map(reason -> new Continuation.Entry("", "", reason)).toList());
        tables.entries(PrintedAnswers.REMARK + " " + values.word("remarks"), remarks);
        tables.entries(values.word("undisplayed"), kept);
    }

    private static Map<String, Located> unplaced(Located source) {
        var unplaced = new HashMap<String, Located>();
        source.at("unplaced").items().forEach(entry -> unplaced.put(entry.text("item", ""), entry));
        return unplaced;
    }

    /** What happens to an answer that is not on the sheets: "list", "omit" or "refuse". {@code rule} is null when the package says nothing. */
    private static String leftover(ReportValues values, Located rule, Question question) {
        boolean hidden = question.isHidden();
        // Details that nobody typed and that the original did not print stay off the paper unless the package asks for them.
        boolean details = hidden && question.keptGroup() == KeptGroup.DETAILS;
        String print = rule == null || values.holds(rule, "when", values.context()) != Holds.YES ? details ? "omit" : "list" : rule.text("print", "list");
        // A package can leave out an answer that the page shows, but not one that nobody would know of.
        return "omit".equals(print) && hidden && !details ? "list" : print;
    }

    /**
     * Whether something on this paper is not saved: an answer on a sheet or on the additional page, or a value that is made of one.
     *
     * @param remarked those of {@code unsaved} of which the paper says in words that they are not saved, where it has them or a value that is made of them
     */
    private static boolean isUnsaved(ReportValues values, Located source, List<Located> chosen, Set<String> elsewhere, Set<String> unsaved, Set<String> remarked) {
        if (unsaved.isEmpty()) return false;
        // The words about a question stand on the additional page, but not when the question belongs to a sheet that was not chosen.
        Set<String> silent = unsaved.stream().filter(item -> !remarked.contains(item) || elsewhere.contains(item)).collect(Collectors.toSet());
        var own = new HashSet<String>();
        chosen.forEach(sheet -> own.addAll(named(values, sheet)));
        Map<String, Located> unplaced = unplaced(source);
        for (String item : silent) {
            if (own.contains(item)) return true;
            if (elsewhere.contains(item)) continue;
            Located rule = unplaced.get(item);
            // A rule with a condition can depend on the answers, so the mark stands in both cases.
            boolean certain = rule == null || !rule.has("when");
            Question question = values.plan().questions().get(item);
            if (question == null) continue;
            if (!certain || !"omit".equals(leftover(values, rule, question))) return true;
        }
        return new UnsavedValues(values.plan(), silent).areOn(source, chosen);
    }

    private static Continuation.Entry entry(ReportValues values, PrintedAnswers printed, String label, Place place) {
        return new Continuation.Entry("", label(values, label, place.row()), values.listed(place.question(), place.answer()) + printed.remark(place.question(), place.row()));
    }

    private static String label(ReportValues values, String label, Row row) {
        return row == null ? label : label + " (" + values.word("row", row.number()) + ")";
    }

    /**
     * Questions that belong to sheets that were not asked for and to none that was. A question that a chosen sheet names stays with this paper:
     * when its answer could not be drawn there, the reader has to find it on the additional page.
     */
    private static Set<String> elsewhere(ReportValues values, Located source, List<Located> chosen) {
        var ids = chosen.stream().map(sheet -> sheet.text("id", "")).toList();
        var others = new HashSet<String>();
        var own = new HashSet<String>();
        for (Located sheet : source.at("sheets").items()) (ids.contains(sheet.text("id", "")) ? own : others).addAll(named(values, sheet));
        others.removeAll(own);
        // What the package says itself about an answer without a place comes first.
        for (Located entry : source.at("unplaced").items()) {
            if (!entry.has("sheets")) continue;
            if (entry.at("sheets").items().stream().anyMatch(sheet -> ids.contains(sheet.node().asText()))) others.remove(entry.text("item", ""));
            else others.add(entry.text("item", ""));
        }
        return others;
    }

    /** Questions that a sheet names as a field, as a list beside a mark or in an expression. A sheet without content lists them all. */
    private static Set<String> named(ReportValues values, Located sheet) {
        if (!sheet.has("marks") && !sheet.has("body")) return values.plan().questions().keySet();
        var items = new HashSet<>(items(values, sheet.pointer()));
        sheet.node().findValues("item").forEach(found -> {
            if (found.isTextual()) items.add(found.asText());
            else found.forEach(item -> items.add(item.asText()));
        });
        return items;
    }

    private static List<String> items(ReportValues values, String pointer) {
        var items = new LinkedHashSet<String>();
        values.plan().reports().expressions().forEach((key, expression) -> {
            if (key.startsWith(pointer + "/")) expression.references().stream().filter(reference -> PrintedAnswers.ANSWERS.contains(reference.kind())).map(reference -> reference.name()).sorted().forEach(items::add);
        });
        return List.copyOf(items);
    }

    private static LocalDate edited(ReportValues values) {
        String edited = values.text(values.context().record("edited"));
        try {
            return edited.length() < 10 ? null : LocalDate.parse(edited.substring(0, 10));
        } catch (DateTimeException error) {
            return null;
        }
    }
}
