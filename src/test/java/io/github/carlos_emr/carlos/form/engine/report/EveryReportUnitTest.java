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

import static org.assertj.core.api.Assertions.assertThat;

import io.github.carlos_emr.carlos.documentManager.htmlpdf.service.HtmlPdfTestServices;
import io.github.carlos_emr.carlos.form.engine.compiler.DefaultPackageCompiler;
import io.github.carlos_emr.carlos.form.engine.expression.DefaultExpressionCompiler;
import io.github.carlos_emr.carlos.form.engine.operation.DeclaredOperations;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.plan.Question;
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
    private final PdfReportRenderer renderer = new PdfReportRenderer(HtmlPdfTestServices.newService(), () -> "FAKE statement of the clinic",
            Clock.fixed(Instant.parse("2026-12-22T17:00:00Z"), ZoneOffset.UTC));

    static Stream<Named<ReportFixture>> packages() throws Exception {
        var compiler = new DefaultPackageCompiler(new DefaultExpressionCompiler(), DeclaredOperations.facts(), DeclaredOperations.catalogue());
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
            assertThat(PrintedPdf.pages(renderer.render(form.request(report.id(), null, Map.of())))).as(report.id()).isNotEmpty();
            for (String selection : report.selections().keySet()) {
                assertThat(PrintedPdf.pages(renderer.render(form.request(report.id(), selection, Map.of())))).as("%s %s", report.id(), selection).isNotEmpty();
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
                String text = VisibleText.of(render(form, report.id(), null, answers));
                List<Question> texts = form.plan.questions().values().stream()
                        .filter(question -> isText(question) && !omitted.contains(question.linkId()) && question.group() == null && answers.containsKey(question.linkId())).toList();
                assertThat(texts).as("%s with texts of %d words", report.id(), words).allSatisfy(question -> assertThat(text).contains(((String) answers.get(question.linkId())).split(" ")));
                // A selection has at least what its own pages name.
                for (var selection : report.selections().values()) {
                    String chosen = VisibleText.of(render(form, report.id(), selection.id(), answers));
                    var named = new HashSet<String>();
                    report.source().path("sheets").forEach(sheet -> { if (selection.sheets().contains(sheet.path("id").asText())) named.addAll(sheet.findValuesAsText("item")); });
                    report.source().path("unplaced").forEach(entry -> { if (entry.has("sheets")) named.remove(entry.path("item").asText()); });
                    assertThat(texts).as("%s %s with texts of %d words", report.id(), selection.id(), words).filteredOn(question -> named.contains(question.linkId()))
                            .allSatisfy(question -> assertThat(chosen).contains(((String) answers.get(question.linkId())).split(" ")));
                }
            }
        }
    }

    /** A second page of an order may never reach the laboratory. Where every answer has its place on the only sheet, a full order needs no other. */
    @ParameterizedTest
    @MethodSource("packages")
    void shouldStayOnTheOnlySheet_whateverIsChosen(ReportFixture form) throws Exception {
        int choices = form.plan.questions().values().stream().mapToInt(question -> question.options().size()).max().orElse(0);
        for (var report : form.plan.reports().reports().values()) {
            var sheets = report.source().path("sheets");
            boolean listed = StreamSupport.stream(report.source().path("unplaced").spliterator(), false).anyMatch(entry -> !"omit".equals(entry.path("print").asText()));
            if (sheets.size() != 1 || !sheets.get(0).has("marks") || listed) continue;
            for (int choice = 0; choice < Math.max(1, choices); choice++) {
                var answers = answers(form.plan, 1);
                for (Question question : form.plan.questions().values()) {
                    if (question.group() == null && question.type() == Question.Type.CHOICE && !question.options().isEmpty()) {
                        answers.put(question.linkId(), question.options().get(Math.min(choice, question.options().size() - 1)).code());
                    }
                }
                assertThat(PrintedPdf.pages(render(form, report.id(), null, answers))).as("%s with choice %d", report.id(), choice).hasSize(1);
            }
        }
    }

    /** A package may refuse answers that exclude each other. The person then removes one of them. */
    private byte[] render(ReportFixture form, String report, String selection, Map<String, Object> answers) throws ReportRefused {
        for (int left = 10; ; left--) {
            try {
                return renderer.render(form.request(report, selection, answers));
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
