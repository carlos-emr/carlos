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
import io.github.carlos_emr.carlos.form.engine.plan.Question;
import io.github.carlos_emr.carlos.form.engine.report.PrintedAnswers.Place;
import io.github.carlos_emr.carlos.form.engine.report.PrintedAnswers.Row;
import io.github.carlos_emr.carlos.form.engine.report.ReportValues.Holds;
import io.github.carlos_emr.carlos.form.engine.store.Answer;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PDFGenerationException;
import io.github.carlos_emr.carlos.utility.SafeEncode;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileAttribute;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.ArrayList;
import java.util.Base64;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import org.apache.logging.log4j.Logger;

/**
 * A sheet written in the layout vocabulary, printed as a document. The page tree becomes escaped markup without script or
 * outside references, and the bundled renderer lays it out. Which answers were printed is read back from the finished pages,
 * so an answer that a style hides or cuts off is noticed.
 */
final class DocumentSheet {
    private static final Logger LOGGER = MiscUtils.getLogger();
    private static final Set<HtmlPdfRenderDegradation> UNFAITHFUL = EnumSet.of(HtmlPdfRenderDegradation.IMAGE_UNAVAILABLE,
            HtmlPdfRenderDegradation.IMAGES_OMITTED_FOR_MEMORY, HtmlPdfRenderDegradation.FALLBACK_FONT_UNAVAILABLE,
            HtmlPdfRenderDegradation.SAFE_MODE, HtmlPdfRenderDegradation.TEXT_ONLY);
    /** Help for the screen. Their words can come from a locale file, and paper shows none of them. */
    private static final Set<String> SCREEN_ATTRIBUTES = Set.of("title", "placeholder", "aria-label");
    private static final Set<String> EMPTY_ELEMENTS = Set.of("br", "hr", "col");
    private static final String CHECKED = "\u2612";
    private static final String UNCHECKED = "\u2610";
    private static final String CHOSEN = "\u25c9";
    private static final String NOT_CHOSEN = "\u25cb";
    /** A shorter text can stand on a page by chance, so it only counts near the place where it is expected. */
    private static final int DISTINCTIVE = 6;
    private static final int NEAR = 80;

    /**
     * Text of the document in its order, without white space.
     *
     * @param proven what the text proves when it is found in the finished pages, null for wording and empty boxes
     */
    private record Piece(String text, Runnable proven) { }

    private final ReportValues values;
    private final PrintedAnswers printed;
    private final Artwork artwork;
    private final StringBuilder html = new StringBuilder();
    private final List<Piece> pieces = new ArrayList<>();
    private final List<String> plots = new ArrayList<>();
    /** Element around the nodes that are being written. */
    private String parent = "";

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
                .append("body{font-size:10pt}table{border-collapse:collapse}.nf-lines{white-space:pre-wrap}")
                // Otherwise the words before a long answer stand beside its last line, perhaps on another page.
                .append(".nf-answer{vertical-align:top}");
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

    private void nodes(Located nodes, ReportContext scope, Row row) {
        nodes.items().forEach(node -> node(node, scope, row));
    }

    private void node(Located node, ReportContext scope, Row row) {
        if (node.node().isTextual()) {
            text(node.node().asText());
            return;
        }
        Holds holds = values.holds(node, "when", scope);
        if (holds == Holds.UNREAD) unread();
        if (holds != Holds.YES) return;
        switch (node.text("kind", "")) {
            case "element" -> {
                String tag = node.text("tag", "span");
                open(tag, node, scope, "");
                if (EMPTY_ELEMENTS.contains(tag)) return;
                String outer = parent;
                parent = tag;
                nodes(node.at("items"), scope, row);
                parent = outer;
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
                if (values.isUnread(node.text("group", ""))) {
                    unread();
                    return;
                }
                List<Map<String, Object>> rows = scope.rows(node.text("group", ""));
                List<Row> keys = printed.rows(node.text("group", ""));
                if (rows.isEmpty()) {
                    nodes(node.at("empty"), scope, row);
                    printed.remarked(node.text("group", "")).forEach(question -> say(values.label(question) + printed.remark(question, null)));
                }
                for (int i = 0; i < rows.size(); i++) nodes(node.at("items"), scope.at(rows.get(i)), keys.get(i).inside(row));
            }
            case "each" -> each(node, scope, row);
            case "plot" -> plots.add(node.text("plot", ""));
            // A command has no meaning on paper, but the wording of a link belongs to the text around it.
            case "button" -> {
                if (!"link".equals(node.text("appearance", ""))) return;
                if (node.has("label")) text(values.message(node.at("label"), scope));
                nodes(node.at("items"), scope, row);
            }
            case "icon" -> { }
            default -> throw new IllegalStateException("reports.json " + node.pointer() + " has an unknown kind");
        }
    }

    @SuppressWarnings("unchecked")
    private void each(Located node, ReportContext scope, Row row) {
        Object found = values.evaluate(node.at("from"), scope);
        if (found == ReportValues.UNREAD) {
            unread();
            return;
        }
        var rows = found == null ? List.<Map<String, Object>>of() : (List<Map<String, Object>>) found;
        if (rows.isEmpty()) nodes(node.at("empty"), scope, row);
        rows.forEach(entry -> nodes(node.at("items"), scope.with(node.text("as", "row"), entry), row));
    }

    /** Says at the place itself that something could not be read. */
    private void unread() {
        say(values.word("unread"));
    }

    /** Words of the engine in an element that may stand here. */
    private void say(String text) {
        expect(text, null);
        String around = switch (parent) {
            case "table", "thead", "tbody", "tfoot" -> "<tr><td>%s</td></tr>";
            case "tr" -> "<td>%s</td>";
            case "ul", "ol" -> "<li>%s</li>";
            default -> "<span>%s</span>";
        };
        html.append(around.formatted(SafeEncode.forHtmlContent(text)));
    }

    /** Wording. In an element of its own it is drawn between the boxes beside it and not before them. */
    private void text(String text) {
        if (text.isBlank()) html.append(SafeEncode.forHtmlContent(text));
        else html.append("<nf-text>").append(SafeEncode.forHtmlContent(text)).append("</nf-text>");
        expect(text, null);
    }

    private void expect(String text, Runnable proven) {
        String compact = PrintedAnswers.compact(text);
        if (!compact.isEmpty()) pieces.add(new Piece(compact, proven));
    }

    private void open(String tag, Located node, ReportContext scope, String more) {
        html.append('<').append(tag);
        for (var attribute : node.node().path("attributes").properties()) if (!SCREEN_ATTRIBUTES.contains(attribute.getKey())) attribute(attribute.getKey(), attribute.getValue().asText());
        var classes = new ArrayList<String>();
        if ("textarea".equals(tag)) classes.add("nf-answer");
        node.node().path("classes").forEach(name -> classes.add(name.asText()));
        for (Located conditional : node.at("styleWhen").items()) {
            if (values.holds(conditional, "when", scope) == Holds.YES) conditional.node().path("classes").forEach(name -> classes.add(name.asText()));
        }
        if (!classes.isEmpty()) attribute("class", String.join(" ", classes));
        if (node.has("style")) attribute("style", declarations(node.node().get("style"), false));
        html.append(more).append(EMPTY_ELEMENTS.contains(tag) || "img".equals(tag) || "input".equals(tag) ? "/>" : ">");
    }

    private void attribute(String name, String value) {
        html.append(' ').append(name).append("=\"").append(SafeEncode.forHtmlAttribute(value)).append('"');
    }

    private void value(Located node, ReportContext scope, Row row) {
        Located source = node.at("value");
        Object value = values.evaluate(source, scope);
        String text = values.text(source, value);
        open("span", node, scope, "");
        html.append(node.flag("lines", false) ? "<span class=\"nf-lines\">" : "<span>");
        if (text.isBlank()) text(values.message(node.at("empty"), scope));
        else {
            html.append(SafeEncode.forHtmlContent(text));
            expect(text, value == ReportValues.UNREAD ? null : () -> printed.text(source.node(), scope, row));
        }
        if (printed.isRemarked(values.expression(source), row)) text(" " + PrintedAnswers.REMARK);
        html.append("</span></span>");
    }

    private void field(Located node, ReportContext scope, Row row) {
        Question question = Objects.requireNonNull(values.plan().questions().get(node.text("item", "")), "Unknown question in a report");
        // Outside its group a question of a group has no single answer; the rows are listed instead.
        List<Place> places = question.group() != null && Row.of(question.group(), row) == null ? List.of() : printed.places(question, row);
        Place place = places.isEmpty() ? null : places.getFirst();
        Answer answer = place == null ? Answer.NULL : place.answer();
        // The paper can have a box that the page on the screen dropped. A sheet that names a hidden question means it.
        String control = question.isHidden() ? question.type() == Question.Type.BOOLEAN ? "checkbox" : "text" : question.control().control();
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
                    text(" " + words(question, choice.code(), Objects.requireNonNullElse(choice.display(), choice.code()), scope) + " ");
                }
            }
            default -> written(node, scope, question, place, plain ? words(question, answer.text(), values.shown(question, answer), scope) : values.shown(question, answer));
        }
        // Each choice of a question can be a field of its own; the words follow every one of them.
        text(printed.remark(question, row));
    }

    /** A document is the page on paper, so an option has the words of the page, which the package can give it for this control. */
    private String words(Question question, String code, String otherwise, ReportContext scope) {
        JsonNode words = question.control().source().path("choices").path(code);
        return words.isMissingNode() ? otherwise : values.message(new Located(words, ""), scope);
    }

    private void tick(Located node, ReportContext scope, String type, boolean on, Place place) {
        open("input", node, scope, " type=\"" + type + "\"" + (on ? " checked=\"checked\"" : ""));
        boolean radio = "radio".equals(type);
        expect(radio ? on ? CHOSEN : NOT_CHOSEN : on ? CHECKED : UNCHECKED, place != null && (on || !radio) ? () -> printed.add(place) : null);
    }

    private void written(Located node, ReportContext scope, Question question, Place place, String text) {
        JsonNode control = question.control().source();
        if (text.indexOf('\n') >= 0 || "textarea".equals(question.control().control())) {
            open("textarea", node, scope, "");
            html.append(SafeEncode.forHtmlContent(text)).append("</textarea>");
        } else {
            open("input", node, scope, (control.has("size") ? " size=\"" + control.get("size").asInt() + "\"" : "") + " type=\"text\" value=\"" + SafeEncode.forHtmlAttribute(text) + "\"");
        }
        expect(text, place == null ? null : () -> printed.add(place));
    }

    private byte[] print(HtmlPdfRenderService renderer) throws ReportRefused {
        Path empty = null;
        try {
            empty = privateDirectory(Path.of(System.getProperty("java.io.tmpdir")));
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
            if (empty != null) delete(empty);
        }
    }

    /** Nobody else may put a file where the renderer looks for one, not even between the creation and a later change of the rights. */
    private static Path privateDirectory(Path parent) throws IOException {
        boolean posix = parent.getFileSystem().supportedFileAttributeViews().contains("posix");
        FileAttribute<?>[] rights = posix ? new FileAttribute<?>[] {PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------"))} : new FileAttribute<?>[0];
        return Files.createTempDirectory(parent, "native-form-report", rights).toAbsolutePath().normalize();
    }

    /** The report is good without this, but a directory that stays or is not empty is worth a look. */
    private static void delete(Path empty) {
        try {
            Files.delete(empty);
        } catch (IOException error) {
            LOGGER.warn("The working directory of a report could not be deleted: {}", error.getClass().getSimpleName());
        }
    }

    /**
     * Follows the document through its finished pages. Answers count when they stand there complete, in order, and with nothing
     * else between the wording before and behind them. Finding the text of an answer somewhere proves nothing.
     */
    private void prove(byte[] pdf) {
        String paper;
        try {
            paper = VisibleText.of(pdf);
        } catch (IOException error) {
            throw new java.io.UncheckedIOException(error);
        }
        int from = 0;
        var answers = new ArrayList<Piece>();
        for (Piece piece : pieces) {
            if (piece.proven() != null) {
                answers.add(piece);
                continue;
            }
            int expected = from + answers.stream().mapToInt(answer -> answer.text().length()).sum();
            int at = expected <= paper.length() && paper.startsWith(piece.text(), expected) && isRow(paper.substring(from, expected), answers) ? expected : paper.indexOf(piece.text(), from);
            // Wording that a style hides or changes is passed over; the answers around it still have to stand side by side.
            if (at < 0 || piece.text().length() < DISTINCTIVE && at > expected + NEAR) continue;
            proven(paper.substring(from, at), answers).forEach(answer -> answer.proven().run());
            from = at + piece.text().length();
            answers.clear();
        }
        proven(paper.substring(from), answers).forEach(answer -> answer.proven().run());
    }

    private static boolean isRow(String text, List<Piece> answers) {
        return text.equals(answers.stream().map(Piece::text).collect(Collectors.joining()));
    }

    /** The answers that make up a text. When a style hides some of them, the others count only if no other choice gives the same text. */
    private static List<Piece> proven(String text, List<Piece> answers) {
        if (isRow(text, answers)) return answers;
        // ways[i][at]: how many choices from answer i on give the text from at on; more than one is as good as none
        var ways = new int[answers.size() + 1][text.length() + 1];
        ways[answers.size()][text.length()] = 1;
        for (int i = answers.size() - 1; i >= 0; i--) {
            String own = answers.get(i).text();
            for (int at = 0; at <= text.length(); at++) {
                ways[i][at] = Math.min(2, ways[i + 1][at] + (text.startsWith(own, at) ? ways[i + 1][at + own.length()] : 0));
            }
        }
        if (ways[0][0] != 1) return List.of();
        var found = new ArrayList<Piece>();
        for (int i = 0, at = 0; i < answers.size(); i++) {
            if (ways[i + 1][at] == 1) continue;
            found.add(answers.get(i));
            at += answers.get(i).text().length();
        }
        return found;
    }
}
