/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-only
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, version 3 of the License.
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

import com.fasterxml.jackson.databind.JsonNode;
import io.github.carlos_emr.carlos.documentManager.htmlpdf.dto.HtmlPdfRenderDegradation;
import io.github.carlos_emr.carlos.documentManager.htmlpdf.dto.HtmlPdfRenderRequest;
import io.github.carlos_emr.carlos.documentManager.htmlpdf.dto.HtmlPdfRenderResult;
import io.github.carlos_emr.carlos.documentManager.htmlpdf.dto.HtmlPdfRenderSource;
import io.github.carlos_emr.carlos.documentManager.htmlpdf.service.HtmlPdfRenderService;
import io.github.carlos_emr.carlos.form.engine.expression.EvaluationContext;
import io.github.carlos_emr.carlos.form.engine.plan.Question;
import io.github.carlos_emr.carlos.form.engine.report.PrintedAnswers.Place;
import io.github.carlos_emr.carlos.form.engine.report.PrintedAnswers.Row;
import io.github.carlos_emr.carlos.form.engine.store.Answer;
import io.github.carlos_emr.carlos.utility.PDFGenerationException;
import io.github.carlos_emr.carlos.utility.SafeEncode;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Base64;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;

/**
 * A sheet written in the layout vocabulary, printed as a document. The page tree becomes escaped markup without script or
 * outside references, and the bundled renderer lays it out. Which answers were printed is read back from the finished pages,
 * so an answer that a style hides or cuts off is noticed.
 */
final class DocumentSheet {
    private static final Set<HtmlPdfRenderDegradation> UNFAITHFUL = EnumSet.of(HtmlPdfRenderDegradation.IMAGE_UNAVAILABLE,
            HtmlPdfRenderDegradation.IMAGES_OMITTED_FOR_MEMORY, HtmlPdfRenderDegradation.FALLBACK_FONT_UNAVAILABLE,
            HtmlPdfRenderDegradation.SAFE_MODE, HtmlPdfRenderDegradation.TEXT_ONLY);
    private static final Set<String> EMPTY_ELEMENTS = Set.of("br", "hr", "col");
    private static final String CHECKED = "\u2612";
    private static final String UNCHECKED = "\u2610";
    private static final String CHOSEN = "\u25c9";
    /** A shorter text can stand on a page by chance, so it only counts where it is expected. */
    private static final int DISTINCTIVE = 6;

    /** Text that must be found in the finished pages before the answers behind it count as printed. */
    private record Expected(String text, Runnable proven) { }

    private final ReportValues values;
    private final PrintedAnswers printed;
    private final Artwork artwork;
    private final StringBuilder html = new StringBuilder();
    private final List<Expected> expected = new ArrayList<>();
    private final List<String> plots = new ArrayList<>();

    DocumentSheet(ReportValues values, PrintedAnswers printed, Artwork artwork) {
        this.values = values;
        this.printed = printed;
        this.artwork = artwork;
    }

    /** Plots named in the text. Each is printed on a page of its own behind the document. */
    List<String> plots() {
        return plots;
    }

    byte[] render(HtmlPdfRenderService renderer, Located sheet) throws ReportRefused {
        html.append("<!DOCTYPE html><html lang=\"").append(SafeEncode.forHtmlAttribute(values.language())).append("\"><head><meta charset=\"utf-8\"/><style>")
                .append("body{font-size:10pt}table{border-collapse:collapse}.nf-lines{white-space:pre-wrap}");
        styles(sheet.has("styles") ? sheet.node().get("styles") : values.plan().layout().path("styles"));
        html.append("</style></head><body>");
        nodes(sheet.at("body"), values.context(), null);
        html.append("</body></html>");
        byte[] pdf = print(renderer);
        prove(pdf);
        return pdf;
    }

    private void styles(JsonNode styles) {
        for (JsonNode style : styles) {
            if ("screen".equals(style.path("media").asText())) continue;
            String rule = style.path("select").asText() + "{" + declarations(style.path("set"), style.path("important").asBoolean()) + "}";
            // The compiler has checked selectors and values; this keeps one mistake there from closing the style element.
            if (rule.indexOf('<') >= 0 || rule.indexOf('{') != rule.lastIndexOf('{') || rule.indexOf('@') >= 0) throw new IllegalStateException("A style of the package is not a plain rule");
            html.append(rule);
        }
    }

    private static String declarations(JsonNode set, boolean important) {
        var text = new StringBuilder();
        for (var entry : set.properties()) text.append(entry.getKey()).append(':').append(entry.getValue().asText()).append(important ? "!important;" : ";");
        return text.toString();
    }

    private void nodes(Located nodes, EvaluationContext scope, Row row) {
        nodes.items().forEach(node -> node(node, scope, row));
    }

    private void node(Located node, EvaluationContext scope, Row row) {
        if (node.node().isTextual()) {
            text(node.node().asText());
            return;
        }
        if (!values.holds(node, "when", scope)) return;
        switch (node.text("kind", "")) {
            case "element" -> {
                String tag = node.text("tag", "span");
                open(tag, node, scope, "");
                if (EMPTY_ELEMENTS.contains(tag)) return;
                nodes(node.at("items"), scope, row);
                html.append("</").append(tag).append('>');
            }
            case "text" -> text(values.message(node.at("text"), scope));
            case "field", "mirror" -> field(node, scope, row);
            case "value" -> value(node, scope, row);
            case "image" -> {
                String path = node.text("asset", "");
                open("img", node, scope, " src=\"data:" + artwork.contentType(path) + ";base64," + Base64.getEncoder().encodeToString(artwork.content(path)) + "\" alt=\""
                        + SafeEncode.forHtmlAttribute(values.message(node.at("alt"), scope)) + "\"");
            }
            case "repeat" -> {
                List<Map<String, Object>> rows = scope.rows(node.text("group", ""));
                List<Row> keys = printed.rows(node.text("group", ""));
                if (rows.isEmpty()) nodes(node.at("empty"), scope, row);
                for (int i = 0; i < rows.size(); i++) nodes(node.at("items"), scope.at(rows.get(i)), keys.get(i));
            }
            case "each" -> each(node, scope, row);
            case "plot" -> plots.add(node.text("plot", ""));
            // Commands and their icons have no meaning on paper.
            case "button", "icon" -> { }
            default -> throw new IllegalStateException("reports.json " + node.pointer() + " has an unknown kind");
        }
    }

    @SuppressWarnings("unchecked")
    private void each(Located node, EvaluationContext scope, Row row) {
        Object found = values.evaluate(node.at("from"), scope);
        var rows = found == null ? List.<Map<String, Object>>of() : (List<Map<String, Object>>) found;
        if (rows.isEmpty()) nodes(node.at("empty"), scope, row);
        rows.forEach(entry -> nodes(node.at("items"), new RowContext(scope, node.text("as", "row"), entry), row));
    }

    private void text(String text) {
        html.append(SafeEncode.forHtmlContent(text));
    }

    private void open(String tag, Located node, EvaluationContext scope, String more) {
        html.append('<').append(tag);
        for (var attribute : node.node().path("attributes").properties()) attribute(attribute.getKey(), attribute.getValue().asText());
        var classes = new ArrayList<String>();
        node.node().path("classes").forEach(name -> classes.add(name.asText()));
        for (Located conditional : node.at("styleWhen").items()) {
            if (values.holds(conditional, "when", scope)) conditional.node().path("classes").forEach(name -> classes.add(name.asText()));
        }
        if (!classes.isEmpty()) attribute("class", String.join(" ", classes));
        if (node.has("style")) attribute("style", declarations(node.node().get("style"), false));
        html.append(more).append(EMPTY_ELEMENTS.contains(tag) || "img".equals(tag) || "input".equals(tag) ? "/>" : ">");
    }

    private void attribute(String name, String value) {
        html.append(' ').append(name).append("=\"").append(SafeEncode.forHtmlAttribute(value)).append('"');
    }

    private void value(Located node, EvaluationContext scope, Row row) {
        String text = values.text(node.at("value"), scope);
        open("span", node, scope, "");
        html.append(node.flag("lines", false) ? "<span class=\"nf-lines\">" : "<span>");
        if (text.isBlank()) text(values.message(node.at("empty"), scope));
        else {
            text(text);
            expected.add(new Expected(text, () -> printed.text(node, values.expression(node.at("value")), text, row)));
        }
        html.append("</span></span>");
    }

    private void field(Located node, EvaluationContext scope, Row row) {
        Question question = Objects.requireNonNull(values.plan().questions().get(node.text("item", "")), "Unknown question in a report");
        // Outside its group a question of a group has no single answer; the rows are listed instead.
        List<Place> places = question.group() != null && (row == null || !question.group().equals(row.group())) ? List.of() : printed.places(question, row);
        Place place = places.isEmpty() ? null : places.getFirst();
        Answer answer = place == null ? Answer.NULL : place.answer();
        String control = ReportValues.control(question);
        String option = node.text("option", null);
        boolean plain = answer.state() == Answer.State.VALUE;
        if (answer.state() == Answer.State.UNREPRESENTED) written(node, scope, question, place, answer.text());
        else switch (control) {
            case "checkbox" -> tick(node, scope, "checkbox", Answer.YES.equals(answer), place);
            case "yesno" -> {
                if (option == null || "yes".equals(option)) tick(node, scope, "radio", Answer.YES.equals(answer), place);
                if (option == null) text(" " + values.word("yes") + " ");
                if (option == null || "no".equals(option)) tick(node, scope, "radio", Answer.NO.equals(answer), place);
                if (option == null) text(" " + values.word("no"));
            }
            case "radio" -> {
                if (question.type() == Question.Type.BOOLEAN) tick(node, scope, "radio", Answer.YES.equals(answer), place);
                else if (option != null) tick(node, scope, "radio", plain && option.equals(answer.text()), place);
                else for (Question.Option choice : question.options()) {
                    tick(node, scope, "radio", plain && choice.code().equals(answer.text()), place);
                    text(" " + Objects.requireNonNullElse(choice.display(), choice.code()) + " ");
                }
            }
            case "hidden" -> { }
            default -> written(node, scope, question, place, values.shown(question, answer));
        }
    }

    private void tick(Located node, EvaluationContext scope, String type, boolean on, Place place) {
        open("input", node, scope, " type=\"" + type + "\"" + (on ? " checked=\"checked\"" : ""));
        if (place != null && (on || "checkbox".equals(type))) expected.add(new Expected("radio".equals(type) ? CHOSEN : on ? CHECKED : UNCHECKED, () -> printed.add(place)));
    }

    private void written(Located node, EvaluationContext scope, Question question, Place place, String text) {
        JsonNode control = question.control() == null ? com.fasterxml.jackson.databind.node.MissingNode.getInstance() : question.control().source();
        if (text.indexOf('\n') >= 0 || "textarea".equals(ReportValues.control(question))) {
            open("textarea", node, scope, "");
            // The parser drops one line break behind the start tag, so an answer that begins with one needs a second.
            html.append('\n');
            text(text);
            html.append("</textarea>");
        } else {
            open("input", node, scope, (control.has("size") ? " size=\"" + control.get("size").asInt() + "\"" : "") + " type=\"text\" value=\"" + SafeEncode.forHtmlAttribute(text) + "\"");
        }
        if (place != null && !text.isBlank()) expected.add(new Expected(text, () -> printed.add(place)));
    }

    private byte[] print(HtmlPdfRenderService renderer) throws ReportRefused {
        Path empty = null;
        try {
            empty = Files.createTempDirectory("native-form-report");
            HtmlPdfRenderResult result = renderer.render(new HtmlPdfRenderRequest(html.toString(), empty, List.of(empty), HtmlPdfRenderSource.FORM));
            if (result.degradations().contains(HtmlPdfRenderDegradation.IMAGES_OMITTED_FOR_MEMORY)) throw new ReportRefused(values.word("busy"), List.of());
            if (result.degradations().stream().anyMatch(UNFAITHFUL::contains)) throw new ReportRefused(values.word("notPrintable"), List.of());
            return result.pdf();
        } catch (PDFGenerationException error) {
            // Its message and cause never quote the document.
            throw new IllegalStateException("The document sheet could not be laid out", error);
        } catch (IOException error) {
            throw new java.io.UncheckedIOException(error);
        } finally {
            if (empty != null) empty.toFile().delete();
        }
    }

    /** Follows the document: every expected text must stand behind the one before it. */
    private void prove(byte[] pdf) {
        String text;
        try (var document = Loader.loadPDF(pdf)) {
            text = PrintedAnswers.compact(new PDFTextStripper().getText(document));
        } catch (IOException error) {
            throw new java.io.UncheckedIOException(error);
        }
        int from = 0;
        for (Expected wanted : expected) {
            String compact = PrintedAnswers.compact(wanted.text());
            int found = text.indexOf(compact, from);
            if (found >= 0) from = found + compact.length();
            if (found >= 0 || compact.length() >= DISTINCTIVE && text.contains(compact)) wanted.proven().run();
        }
    }
}
