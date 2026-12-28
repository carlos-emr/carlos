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
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Holds the parser to the 8,734 regression-gate directions in {@code src/test/resources/prescript/sig/gate-directions.tsv}.
 *
 * <p>No wrong quantity may be returned in any set:
 * <ul>
 *   <li>When {@code right} is {@code not N} (count-changing sentences), returning {@code N} is a failure.</li>
 *   <li>When {@code right} lists one or more accepted values (such as {@code 14}, {@code 87.5}, {@code none}, or
 *       {@code 8 or none}), returning any other number is a failure. Withholding ({@code none}) when a number is
 *       expected is tracked separately and does not count as a wrong quantity.</li>
 * </ul>
 *
 * @since 2026-12-24
 */
@Tag("unit")
@Tag("prescription")
@DisplayName("Regression gate directions")
class SigGateDirectionsUnitTest {

    private static final Path GATE_FILE = SigAnswerTable.ROOT.resolve("gate-directions.tsv");
    private static final int SHOWN = 40;

    static List<String> sets() throws IOException {
        Map<String, List<SigAnswerTable.Row>> grouped = bySet();
        return List.copyOf(grouped.keySet());
    }

    private static Map<String, List<SigAnswerTable.Row>> bySet() throws IOException {
        Map<String, List<SigAnswerTable.Row>> grouped = new LinkedHashMap<>();
        for (SigAnswerTable.Row row : SigAnswerTable.rows(GATE_FILE)) {
            grouped.computeIfAbsent(row.get("set"), ignored -> new ArrayList<>()).add(row);
        }
        return grouped;
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("sets")
    void shouldReturnNoWrongQuantity_forEveryDirectionInSet(String setName) throws IOException {
        List<SigAnswerTable.Row> rows = bySet().get(setName);
        assertThat(rows).isNotEmpty();

        List<String> wrong = new ArrayList<>();
        int withheld = 0;
        for (SigAnswerTable.Row row : rows) {
            ParsedSig parsed = SigParser.parse(row.directions(), row.product());
            String given = SigAnswerTable.quantityText(parsed);
            String right = row.get("right");
            if (isWrong(right, given)) {
                wrong.add("%s \"%s\" [%s | %s | %s]%n    expected %s%n    given    %s (%s)".formatted(
                        row.place(), row.get("directions"), row.get("form"), row.get("strength"), row.get("name"),
                        right, given, parsed.noQuantityReason() == null ? "counted" : parsed.noQuantityReason()));
            } else if (SigAnswerTable.NONE.equals(given) && !acceptsNone(right)) {
                withheld++;
            }
        }

        assertThat(wrong.stream().limit(SHOWN))
                .as("%s: %d wrong quantities (%d withheld) of %d directions", setName, wrong.size(), withheld, rows.size())
                .isEmpty();
    }

    private static boolean isWrong(String right, String given) {
        if (right.startsWith("not ")) {
            return given.equals(right.substring(4).strip());
        }
        List<String> accepted = Arrays.stream(right.split(" or ")).map(String::strip).toList();
        if (accepted.contains(given)) {
            return false;
        }
        return !SigAnswerTable.NONE.equals(given);
    }

    private static boolean acceptsNone(String right) {
        if (right.startsWith("not ")) {
            return true;
        }
        return Arrays.stream(right.split(" or ")).map(String::strip).anyMatch(SigAnswerTable.NONE::equals);
    }
}
