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

import static org.assertj.core.api.Assertions.assertThat;

import io.github.carlos_emr.carlos.documentManager.htmlpdf.service.HtmlPdfTestServices;
import io.github.carlos_emr.carlos.form.engine.compiler.DefaultPackageCompiler;
import io.github.carlos_emr.carlos.form.engine.contract.DeclaredContracts;
import io.github.carlos_emr.carlos.form.engine.expression.DefaultExpressionCompiler;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.plan.Question;
import io.github.carlos_emr.carlos.form.engine.plan.Reports;
import java.awt.Point;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Properties;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;
import org.junit.jupiter.api.Named;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * Prints every report of a package with no answers, with every answer and with answers that are far longer than their place, so that a page that
 * cannot be printed is found before a clinician needs it. The property {@value #PACKAGES} names a directory with more packed packages.
 */
@Tag("unit")
class EveryReportUnitTest {
    static final String PACKAGES = "native.forms.test.packages";
    private static final String SAMPLES = "src/test/resources/native-forms/samples/packed";
    /** The text that a clinic has as long as it writes no other one, which is long. */
    private static final String STATEMENT = delivered();
    private final PdfReportRenderer renderer = new PdfReportRenderer(HtmlPdfTestServices.newService(), () -> STATEMENT,
            Clock.fixed(Instant.parse("2026-12-22T17:00:00Z"), ZoneOffset.UTC));

    private static String delivered() {
        var settings = new Properties();
        try (var file = Files.newBufferedReader(Path.of("src/main/resources/carlos.properties"), StandardCharsets.ISO_8859_1)) {
            settings.load(file);
        } catch (IOException error) {
            throw new UncheckedIOException(error);
        }
        return settings.getProperty("confidentiality_statement.v1");
    }

    static Stream<Named<ReportFixture>> packages() throws Exception {
        var contracts = new DeclaredContracts();
        var compiler = new DefaultPackageCompiler(new DefaultExpressionCompiler(), contracts, contracts);
        var folders = new ArrayList<Path>();
        for (String place : Stream.of(SAMPLES, System.getProperty(PACKAGES)).filter(Objects::nonNull).toList()) {
            try (var found = Files.list(Path.of(place))) {
                found.filter(folder -> Files.isRegularFile(folder.resolve("manifest.json"))).sorted().forEach(folders::add);
            }
        }
        var forms = new ArrayList<Named<ReportFixture>>();
        for (Path folder : folders) {
            FormPlan plan = compiler.compile(folder);
            if (!plan.reports().reports().isEmpty()) forms.add(Named.of(folder.getFileName().toString(), new ReportFixture(plan)));
        }
        return forms.stream();
    }

    @ParameterizedTest
    @MethodSource("packages")
    void shouldPrintEverySelection_withoutAnAnswer(ReportFixture form) throws Exception {
        for (var report : form.plan.reports().reports().values()) {
            String sentence = STATEMENT.substring(0, STATEMENT.indexOf('.') + 1).replace(" ", "");
            var selections = new ArrayList<>(report.selections().keySet());
            selections.addFirst(null);
            for (String selection : selections) {
                if (isEmpty(form, report, selection, Map.of())) continue;
                // Every sheet has room for its number and for the first sentence of the statement, or says at least that it is confidential.
                assertThat(PrintedPdf.pages(render(form, report.id(), selection, Map.of()))).as("%s %s", report.id(), selection).isNotEmpty()
                        .allSatisfy(page -> assertThat(page.replaceAll("\\s", "")).containsPattern("Page\\d+of\\d").containsAnyOf(sentence, "Confidential\u00b7"));
            }
        }
    }

    /** Every word of every text is on the paper, whatever its length. The renderer proves the other answers by what it has drawn. */
    @ParameterizedTest
    @MethodSource("packages")
    void shouldPrintEveryAnswer_ofUsualAndOfGreatLength(ReportFixture form) throws Exception {
        for (var report : form.plan.reports().reports().values()) {
            var omitted = new ArrayList<String>();
            report.source().path("unplaced").forEach(entry -> { if ("omit".equals(entry.path("print").asText())) omitted.add(entry.path("item").asText()); });
            for (int words : new int[] {1, 200}) {
                var answers = answers(form.plan, words);
                List<Question> texts = form.plan.questions().values().stream()
                        .filter(question -> isText(question) && !omitted.contains(question.linkId()) && question.group() == null && answers.containsKey(question.linkId())).toList();
                String what = "%s with texts of %d words".formatted(report.id(), words);
                if (isEmpty(form, report, null, answers)) {
                    // Only charts without a point: a page for an answer that is there may not be refused.
                    assertThat(texts).as(what).noneMatch(question -> named(report, null).contains(question.linkId()));
                    continue;
                }
                String text = String.join("", VisibleText.of(render(form, report.id(), null, answers)));
                assertThat(texts).as(what).allSatisfy(question -> assertThat(text).contains(((String) answers.get(question.linkId())).split(" ")));
                // A selection has at least what its own pages name.
                for (var selection : report.selections().values()) {
                    List<Question> own = texts.stream().filter(question -> named(report, selection.sheets()).contains(question.linkId())).toList();
                    if (isEmpty(form, report, selection.id(), answers)) {
                        // Its own condition can exclude it, such as two of three parts when the third has answers too.
                        if (selection.when() == null) assertThat(own).as("%s, %s", what, selection.id()).isEmpty();
                        continue;
                    }
                    String chosen = String.join("", VisibleText.of(render(form, report.id(), selection.id(), answers)));
                    assertThat(own).as("%s, %s", what, selection.id()).allSatisfy(question -> assertThat(chosen).contains(((String) answers.get(question.linkId())).split(" ")));
                }
            }
        }
    }

    /** The questions that these sheets print themselves, all sheets without a choice. */
    private static Set<String> named(Reports.Report report, List<String> sheets) {
        var named = new HashSet<String>();
        report.source().path("sheets").forEach(sheet -> { if (sheets == null || sheets.contains(sheet.path("id").asText())) named.addAll(sheet.findValuesAsText("item")); });
        report.source().path("unplaced").forEach(entry -> { if (sheets != null && entry.has("sheets")) named.remove(entry.path("item").asText()); });
        return named;
    }

    /** Nobody may take the paper for the record, and nobody may read these words as part of an answer. Every answer has words that are longer than its box. */
    @ParameterizedTest
    @MethodSource("packages")
    void shouldSayUnsaved_besideEveryAnswer(ReportFixture form) throws Exception {
        for (var report : form.plan.reports().reports().values()) {
            var full = answers(form.plan, 200);
            if (!report.showsUnsaved() || isEmpty(form, report, null, full)) continue;
            byte[] written = render(form, report.id(), null, full);
            byte[] marked = render(form, report.id(), null, full, true);
            assertThat(PrintedPdf.pages(marked)).as(report.id()).hasSameSizeAs(PrintedPdf.pages(written));
            // The line with the name of the patient at the head of a later page ends before the words.
            List<Rectangle2D> answers = areas(marked, "Q\\d+w\\d*");
            var words = areas(marked, "UNSAVED|ANSWERS");
            // With empty boxes there seems to be more room.
            if (!isEmpty(form, report, null, Map.of())) words.addAll(areas(render(form, report.id(), null, Map.of(), true), "UNSAVED|ANSWERS"));
            assertThat(words).as(report.id()).allSatisfy(word -> assertThat(answers).noneMatch(word::intersects));
            for (int page = 1; page <= PrintedPdf.pages(marked).size(); page++) {
                assertThat(changes(PrintedPdf.image(written, page), PrintedPdf.image(marked, page))).as("%s, page %d", report.id(), page).isEmpty();
            }
        }
    }

    /** Where these words stand, with a page below the other. */
    private static List<Rectangle2D> areas(byte[] pdf, String words) {
        return PrintedPdf.words(pdf).stream().filter(word -> word.text().matches(words))
                .map(word -> (Rectangle2D) new Rectangle2D.Float(word.x(), word.page() * 10_000 + word.y() - 0.7f * word.size(), word.width(), 0.7f * word.size())).collect(Collectors.toCollection(ArrayList::new));
    }

    /** Places between the edges that the words about unsaved answers changed. */
    private static List<Point> changes(BufferedImage without, BufferedImage with) {
        return IntStream.range(48, without.getHeight() - 48).boxed().flatMap(y -> IntStream.range(0, without.getWidth()).filter(x -> without.getRGB(x, y) != with.getRGB(x, y)).mapToObj(x -> new Point(x, y))).limit(5).toList();
    }

    /** A second page of an order may never reach the laboratory. Only an answer for which the paper has no place, such as one of an earlier version, needs another page. */
    @ParameterizedTest
    @MethodSource("packages")
    void shouldStayOnTheOnlySheet_whateverIsChosen(ReportFixture form) throws Exception {
        int choices = form.plan.questions().values().stream().mapToInt(question -> question.options().size()).max().orElse(0);
        for (var report : form.plan.reports().reports().values()) {
            var sheets = report.source().path("sheets");
            if (sheets.size() != 1 || !sheets.get(0).has("marks")) continue;
            // Whether an answer with a condition is printed depends on what the other answers say.
            var listed = StreamSupport.stream(report.source().path("unplaced").spliterator(), false).filter(entry -> !"omit".equals(entry.path("print").asText()) || entry.has("when"))
                    .map(entry -> entry.path("item").asText()).toList();
            for (int choice = 0; choice < Math.max(1, choices); choice++) {
                var answers = answers(form.plan, 1);
                for (Question question : form.plan.questions().values()) {
                    if (question.group() == null && question.type() == Question.Type.CHOICE && !question.options().isEmpty()) {
                        answers.put(question.linkId(), question.options().get(Math.min(choice, question.options().size() - 1)).code());
                    }
                }
                form.plan.questions().values().stream().filter(question -> question.group() == null && isText(question)).forEach(question -> answers.put(question.linkId(), usual(question)));
                answers.keySet().removeAll(listed);
                // Rows of a group may go on behind the form, however many there are.
                answers.values().removeIf(answer -> answer instanceof List);
                assertThat(PrintedPdf.pages(render(form, report.id(), null, answers))).as("%s with choice %d", report.id(), choice).hasSize(1);
            }
        }
    }

    /** What people write there. Words in a field for a number or for a date are listed behind the form, because no expression can use them. */
    private static String usual(Question question) {
        var control = question.control().source();
        if (control.has("date")) {
            String[] parts = switch (control.path("date").path("order").asText()) {
                case "day-first" -> new String[] {"31", "12", "2026"};
                case "month-first" -> new String[] {"12", "31", "2026"};
                default -> new String[] {"2026", "12", "31"};
            };
            return String.join(control.path("date").path("separator").asText("-"), parts);
        }
        return control.has("number") ? "102.5" : question.maxLength() == 1 ? "1" : "10";
    }

    /** Whether these pages have a condition, each or all together, and none is met, as for a chart without a point. */
    private boolean isEmpty(ReportFixture form, Reports.Report report, String selection, Map<String, Object> answers) {
        var chosen = selection == null ? null : report.selections().get(selection).sheets();
        boolean conditions = StreamSupport.stream(report.source().path("sheets").spliterator(), false).filter(sheet -> chosen == null || chosen.contains(sheet.path("id").asText())).allMatch(sheet -> sheet.has("when"));
        if (!conditions && (selection == null || report.selections().get(selection).when() == null)) return false;
        try {
            renderer.render(form.request(report.id(), selection, answers));
            return false;
        } catch (ReportRefused refused) {
            return refused.items().isEmpty();
        }
    }

    /** A package may refuse answers that exclude each other. The person then removes one of them. */
    private byte[] render(ReportFixture form, String report, String selection, Map<String, Object> answers) throws ReportRefused {
        return render(form, report, selection, answers, false);
    }

    private byte[] render(ReportFixture form, String report, String selection, Map<String, Object> answers, boolean unsaved) throws ReportRefused {
        for (int left = 10; ; left--) {
            try {
                return renderer.render(form.request(report, selection, answers, List.of(), unsaved, "en"));
            } catch (ReportRefused refused) {
                if (left == 0 || refused.items().size() < 2 || !answers.keySet().containsAll(refused.items())) throw refused;
                answers.remove(refused.items().getLast());
            }
        }
    }

    /** An answer to every question. A text consists of words that no other question has. */
    private static Map<String, Object> answers(FormPlan plan, int words) {
        var answers = new LinkedHashMap<String, Object>();
        var groups = new LinkedHashMap<String, List<Map<String, Object>>>();
        int number = 0;
        for (Question question : plan.questions().values()) {
            String word = "Q" + ++number + "w";
            String whole = IntStream.range(0, words).mapToObj(i -> word + i).collect(Collectors.joining(" "));
            int most = question.maxLength() == 0 ? whole.length() : question.maxLength();
            Object answer = switch (question.type()) {
                case BOOLEAN -> true;
                case DATE -> "2026-12-31";
                case DECIMAL -> "102.5";
                case CHOICE -> question.options().isEmpty() ? word : question.options().getFirst().code();
                case STRING, TEXT -> whole.length() <= most ? whole : whole.substring(0, Math.max(whole.lastIndexOf(' ', most), Math.min(most, word.length())));
            };
            if (question.group() == null) answers.put(question.linkId(), answer);
            else groups.computeIfAbsent(question.group(), _ -> Stream.<Map<String, Object>>generate(LinkedHashMap::new).limit(words == 1 ? 3 : 40).toList())
                    .forEach(row -> row.put(question.linkId(), answer));
        }
        answers.putAll(groups);
        return answers;
    }

    private static boolean isText(Question question) {
        return question.type() == Question.Type.STRING || question.type() == Question.Type.TEXT;
    }
}
