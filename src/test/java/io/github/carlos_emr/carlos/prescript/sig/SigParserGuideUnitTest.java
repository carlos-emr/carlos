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

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Keeps {@code docs/sig-parser.md} true: every example in its tables is run through the parser, and every message,
 * doubt and class it lists exists.
 *
 * <p>A table is checked when it has a column {@code Directions}. {@code Product} is a dose form in words, with a
 * strength after a comma; without that column the product is a tablet. {@code Quantity} is a number, with or without a
 * unit, or {@code none}. Columns with other names are explanations.
 *
 * @since 2026-12-23
 */
@Tag("unit")
@Tag("prescription")
@DisplayName("The SIG parser guide")
class SigParserGuideUnitTest {

    private static final Path GUIDE = Path.of("docs/sig-parser.md");
    private static final Path PACKAGE = Path.of("src/main/java/io/github/carlos_emr/carlos/prescript/sig");
    private static final int FEWEST_EXAMPLES = 100;

    /** The dose forms as the guide names them. */
    private static final Map<String, String> FORMS = Map.of("eye drops", "OPHTHALMIC SOLUTION", "ear drops",
            "OTIC SOLUTION", "nasal spray", "NASAL SPRAY", "inhaler", "METERED DOSE AEROSOL", "no product", "");

    private static final Set<String> CHECKED = Set.of("Dose", "Frequency", "Length", "Question", "Reason on the card",
            "Message, after \u201cQuantity not calculated:\u201d");

    private static List<String> lines;
    private static Properties messages;

    @BeforeAll
    static void readGuide() throws IOException {
        lines = Files.readAllLines(GUIDE);
        messages = new Properties();
        try (InputStream in = Files.newInputStream(Path.of("src/main/resources/oscarResources_en.properties"))) {
            messages.load(in);
        }
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("examples")
    void shouldGiveTheAnswer_ofEveryExample(Map<String, String> example) {
        String[] product = example.getOrDefault("Product", "tablet").split(", ", 2);
        String form = FORMS.getOrDefault(product[0], product[0].toUpperCase(Locale.ROOT));
        String strength = product.length > 1 ? product[1] : "";

        ParsedSig answer = SigParser.parse(example.get("Directions"),
                new ProductContext(form, strength, "", "", false, ""));

        assertThat(quantity(answer)).as("quantity").isEqualTo(example.get("Quantity").split(" ")[0]);
        example.forEach((column, text) -> {
            if (CHECKED.contains(column)) {
                assertThat(part(answer, column)).as(column).isEqualTo(text.replace("`", ""));
            }
        });
    }

    @Test
    void shouldHoldEnoughExamples_toExplainEveryRule() {
        assertThat(examples()).hasSizeGreaterThan(FEWEST_EXAMPLES).allSatisfy(example ->
                assertThat(example).as("an example without a quantity").containsKey("Quantity"));
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(NoQuantityReason.class)
    void shouldExplainEveryReason_inTheWordsOfTheCard(NoQuantityReason reason) {
        String message = messages.getProperty("WriteScript.noQuantity." + reason.name());

        assertThat(String.join("\n", lines)).contains(message.replace("{0}", "9")).contains("`" + reason + "`");
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(SigDoubt.class)
    void shouldListEveryDoubt_besideItsReason(SigDoubt doubt) {
        assertThat(lines).anyMatch(line -> line.startsWith("| `" + doubt.reason() + "` |")
                && line.contains("`" + doubt + "`"));
    }

    @Test
    void shouldNameEveryClass_inTheTableOfLayers() throws IOException {
        String layers = String.join("\n", lines.stream().filter(line -> line.startsWith("| ")).toList());
        try (Stream<Path> files = Files.list(PACKAGE)) {
            assertThat(files.map(file -> file.getFileName().toString().replace(".java", ""))
                    .filter(name -> !name.equals("package-info"))).isNotEmpty().allSatisfy(name ->
                    assertThat(layers).contains("`" + name + "`"));
        }
    }

    /** The rows of all tables with a column {@code Directions}, by column. */
    static List<Map<String, String>> examples() {
        List<Map<String, String>> examples = new ArrayList<>();
        List<String> columns = List.of();
        for (String line : lines) {
            List<String> cells = cells(line);
            if (cells.isEmpty()) {
                columns = List.of();
            } else if (columns.isEmpty()) {
                columns = cells;
            } else if (columns.contains("Directions") && !line.contains("---")) {
                Map<String, String> example = new LinkedHashMap<>();
                for (int i = 0; i < columns.size(); i++) {
                    example.put(columns.get(i), cells.get(i));
                }
                if (!example.get("Directions").isEmpty()) {
                    examples.add(example);
                }
            }
        }
        return examples;
    }

    private static List<String> cells(String line) {
        if (!line.startsWith("|")) {
            return List.of();
        }
        String[] cells = line.substring(1, line.lastIndexOf('|')).split("\\|", -1);
        return Stream.of(cells).map(String::strip).toList();
    }

    private static String quantity(ParsedSig answer) {
        return answer.suggestedQuantity() == 0 ? "none" : String.valueOf(answer.suggestedQuantity());
    }

    private static String part(ParsedSig answer, String column) {
        return switch (column) {
            case "Dose" -> answer.minDose().sameValue(answer.maxDose())
                    ? dose(answer.maxDose()) : dose(answer.minDose()) + "-" + dose(answer.maxDose());
            case "Frequency" -> answer.frequencyCode();
            case "Length" -> answer.duration() + answer.durationUnit();
            case "Question" -> Stream.concat(answer.clarifications().stream(), Stream.ofNullable(answer.saveBlocker()))
                    .map(SigClarification::message).distinct().collect(Collectors.joining(" "));
            case "Reason on the card" -> String.valueOf(answer.noQuantityReason());
            default -> messages.getProperty("WriteScript.noQuantity." + answer.noQuantityReason())
                    .replace("{0}", answer.unreadText());
        };
    }

    private static String dose(ExactAmount amount) {
        return amount.isZero() ? "" : amount.wholeValue() > 0 ? String.valueOf(amount.wholeValue()) : amount.toString();
    }
}
