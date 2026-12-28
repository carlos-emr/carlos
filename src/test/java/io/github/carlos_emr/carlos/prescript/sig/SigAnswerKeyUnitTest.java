/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.prescript.sig;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Holds the parser to the answer key, {@code src/test/resources/prescript/sig/answer-key}.
 *
 * <p>Every line there is one direction with its product, the answer, the arithmetic behind the quantity and what an
 * independent reader made of it. A line is never changed to make this test pass: either the parser is wrong, or the
 * line is, and then its note says why.
 *
 * @since 2026-12-22
 */
@Tag("unit")
@Tag("prescription")
@DisplayName("Answer key of prescription directions")
class SigAnswerKeyUnitTest {

    private static final int SHOWN = 40;

    static List<Path> files() throws IOException {
        return SigAnswerTable.files("answer-key");
    }

    static List<Path> withholdingCases() throws IOException {
        return SigAnswerTable.files("withhold");
    }

    /**
     * The unedited source may lack a duration, product or other essential information.
     * Test the dispensing decision without treating inferred fields as reviewed answers.
     */
    @ParameterizedTest(name = "{0}")
    @MethodSource("withholdingCases")
    void shouldWithholdQuantity_whenPublishedDirectionsDoNotDetermineATotal(Path file) throws IOException {
        List<SigAnswerTable.Row> rows = SigAnswerTable.rows(file);
        assertThat(rows).isNotEmpty();
        for (SigAnswerTable.Row row : rows) {
            assertThat(row.names()).as(row.place()).containsExactly("directions", "source", "note");
            assertThat(row.values()).as(row.place()).allMatch(value -> !value.isBlank());
            ParsedSig result = SigParser.parse(row.directions(), ProductContext.EMPTY);
            assertThat(result.suggestedQuantityText()).as("%s %s", row.place(), row.get("note")).isEmpty();
            assertThat(result.suggestedQuantity()).as(row.place()).isZero();
            assertThat(result.noQuantityReason()).as(row.place()).isNotNull();
        }
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("files")
    void shouldGiveTheReviewedAnswer_forEveryDirection(Path file) throws IOException {
        List<SigAnswerTable.Row> rows = SigAnswerTable.rows(file);
        List<String> wrongQuantity = new ArrayList<>();
        List<String> wrongFields = new ArrayList<>();
        for (SigAnswerTable.Row row : rows) {
            SigAnswerTable.Answer expected = SigAnswerTable.Answer.expected(row);
            SigAnswerTable.Answer given = SigAnswerTable.Answer.of(SigParser.parse(row.directions(), row.product()));
            boolean acceptedGap = SigAnswerTable.NONE.equals(row.get("gap"))
                    && SigAnswerTable.NONE.equals(given.quantity());
            if (!acceptedGap && !given.quantity().equals(expected.quantity())) {
                wrongQuantity.add("%s \"%s\" [%s %s %s]%n    expected %s%n    given    %s".formatted(row.place(),
                        row.get("directions"), row.get("form"), row.get("strength"), row.get("name"),
                        expected.summary(), given.summary()));
            } else if (!acceptedGap && !given.equals(expected)) {
                wrongFields.add("%s \"%s\" [%s %s %s]%n    expected %s%n    given    %s".formatted(row.place(),
                        row.get("directions"), row.get("form"), row.get("strength"), row.get("name"),
                        expected.summary(), given.summary()));
            }
        }

        List<String> allWrong = new ArrayList<>(wrongQuantity);
        allWrong.addAll(wrongFields);
        assertThat(rows).isNotEmpty();
        assertThat(allWrong.stream().limit(SHOWN))
                .as("%d quantity mismatches and %d field/reason mismatches of %d directions",
                        wrongQuantity.size(), wrongFields.size(), rows.size())
                .isEmpty();
    }

    /** The key itself has to be right: the quantity is what the arithmetic comes to (exact volume or rounded up). */
    @ParameterizedTest(name = "{0}")
    @MethodSource("files")
    void shouldComeToTheQuantity_byTheWrittenArithmetic(Path file) throws IOException {
        List<String> wrong = new ArrayList<>();
        for (SigAnswerTable.Row row : SigAnswerTable.rows(file)) {
            boolean none = SigAnswerTable.NONE.equals(row.get("quantity"));
            boolean right;
            if (none) {
                right = row.get("working").isEmpty() && !row.get("reason").isEmpty();
            } else {
                ExactAmount evaluated = SigAnswerTable.evaluate(row.get("working"));
                String qty = row.get("quantity");
                right = row.get("reason").isEmpty()
                        && (qty.equals(String.valueOf(evaluated.ceilingUnits()))
                        || qty.equals(SigAnswerTable.plain(evaluated)));
            }
            if (!right) {
                wrong.add(row.place() + " " + row.get("directions") + ": " + row.get("quantity") + " = "
                        + row.get("working") + " " + row.get("reason"));
            }
        }

        assertThat(wrong).isEmpty();
    }

    /**
     * Where the key has a quantity and the independent reader another one or none, it says why. Where only the reader
     * has a quantity, the reason in the answer says why.
     */
    @ParameterizedTest(name = "{0}")
    @MethodSource("files")
    void shouldHaveANote_whereTheReaderGaveAnotherAnswer(Path file) throws IOException {
        List<String> unexplained = SigAnswerTable.rows(file).stream()
                .filter(row -> !SigAnswerTable.NONE.equals(row.get("quantity")))
                .filter(row -> !row.get("reader").isEmpty() && !row.get("reader").startsWith("same"))
                .filter(row -> row.get("note").isEmpty())
                .map(row -> row.place() + " " + row.get("directions")).toList();

        assertThat(unexplained).isEmpty();
    }

    /** Keep verbatim FDA examples within the privacy-filtered selection and their source links exact. */
    @Test
    void shouldMatchTheCitedFilteredDirection_forEveryFaersExample() throws IOException {
        List<SigAnswerTable.Row> source = SigAnswerTable.rows(SigAnswerTable.ROOT.resolve("recorded/faers.tsv"));
        for (String folder : List.of("answer-key", "withhold")) {
            for (SigAnswerTable.Row row : SigAnswerTable.rows(SigAnswerTable.ROOT.resolve(folder + "/faers.tsv"))) {
                String reference = row.get("source");
                assertThat(reference).as(row.place()).matches("recorded/faers[.]tsv#L[0-9]+");
                int index = Integer.parseInt(reference.substring(reference.indexOf('#') + 2)) - 2;
                assertThat(index).as(row.place()).isBetween(0, source.size() - 1);
                assertThat(row.directions()).as(row.place()).isEqualTo(source.get(index).directions());
            }
        }
    }

    @Test
    void shouldHoldEveryDirectionOnce_forTheSameProduct() throws IOException {
        Set<String> seen = new HashSet<>();
        List<String> twice = new ArrayList<>();
        List<Path> allFiles = new ArrayList<>(files());
        allFiles.addAll(withholdingCases());
        for (Path file : allFiles) {
            for (SigAnswerTable.Row row : SigAnswerTable.rows(file)) {
                String key = String.join("|", row.get("directions"), row.get("form"), row.get("strength"),
                        row.get("name"));
                if (!seen.add(key)) {
                    twice.add(row.place() + " " + key);
                }
            }
        }

        assertThat(twice).isEmpty();
    }
}
