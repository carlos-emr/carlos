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

import com.fasterxml.jackson.databind.JsonNode;
import io.github.carlos_emr.carlos.documentManager.htmlpdf.service.HtmlPdfTestServices;
import io.github.carlos_emr.carlos.form.engine.compiler.DefaultPackageCompiler;
import io.github.carlos_emr.carlos.form.engine.contract.DeclaredContracts;
import io.github.carlos_emr.carlos.form.engine.expression.DefaultExpressionCompiler;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.stream.Stream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * Compares the paper of a package with what the original program drew for the same made-up record: every word at the same place. The property
 * {@value #PLACES} names a directory with these records. They belong to the repository of the packages, so without it nothing is compared here.
 *
 * <p>A record is {@code {form, selection, facts, answers, drawn: [[page, word, x, baseline from the top]], differs}}. Words in {@code differs} were
 * compared by a person, who found a reason why the package draws them elsewhere.
 */
@Tag("unit")
class OriginalPlacesUnitTest {
    static final String PLACES = "native.forms.test.places";
    /** Points. The original programs rounded their coordinates and used other fonts. */
    private static final float NEAR = 3;

    static Stream<Path> records() throws Exception {
        String places = System.getProperty(PLACES);
        if (places == null) return Stream.empty();
        try (var found = Files.list(Path.of(places))) {
            return found.filter(file -> file.toString().endsWith(".json")).sorted().toList().stream();
        }
    }

    @ParameterizedTest(allowZeroInvocations = true)
    @MethodSource("records")
    void shouldPrintEveryWord_whereTheOriginalDrewIt(Path file) throws Exception {
        JsonNode original = ReportFixture.JSON.readTree(file.toFile());
        var contracts = new DeclaredContracts();
        var compiler = new DefaultPackageCompiler(new DefaultExpressionCompiler(), contracts, contracts);
        var form = new ReportFixture(compiler.compile(Path.of(System.getProperty(EveryReportUnitTest.PACKAGES), original.get("form").asText())));
        original.get("facts").properties().forEach(fact -> {
            String text = fact.getValue().asText();
            form.facts.put(fact.getKey(), text.startsWith("date:") ? LocalDate.parse(text.substring(5)) : text);
        });
        var answers = new LinkedHashMap<String, Object>();
        original.get("answers").properties().forEach(answer -> { if (form.plan.questions().containsKey(answer.getKey())) answers.put(answer.getKey(), answer.getValue().asText()); });
        var renderer = new PdfReportRenderer(HtmlPdfTestServices.newService(), () -> null, Clock.fixed(Instant.parse("2026-12-22T17:00:00Z"), ZoneOffset.UTC));
        String report = form.plan.reports().reports().keySet().iterator().next();
        var printed = new ArrayList<>(PrintedPdf.words(renderer.render(form.request(report, original.path("selection").asText(null), answers))));
        var missing = new ArrayList<String>();
        for (JsonNode word : original.get("drawn")) {
            var same = printed.stream().filter(run -> run.page() == word.get(0).asInt() && run.text().equals(word.get(1).asText())
                    && Math.abs(run.x() - word.get(2).asDouble()) <= NEAR && Math.abs(run.y() - word.get(3).asDouble()) <= NEAR).findFirst();
            if (same.isEmpty()) missing.add(word.toString());
            else printed.remove(same.get());
        }
        assertThat(original.get("drawn")).as("words of the original").isNotEmpty();
        assertThat(missing).as("%s: words that stood elsewhere on the original", file.getFileName()).isEmpty();
    }
}
