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
package io.github.carlos_emr.carlos.form.engine.operation;

import static io.github.carlos_emr.carlos.form.engine.operation.OperationFixture.said;
import static org.assertj.core.api.Assertions.assertThat;

import io.github.carlos_emr.carlos.form.engine.operation.ResultVersions.Version;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

@Tag("unit")
@DisplayName("COR-199: a result that its laboratory corrected or took back")
class ResultVersionsTest {
    private final Map<String, LocalDateTime> sent = new HashMap<>();

    /** Status, value, number of the report, and the day of February on which it was sent. A dash is an unknown number or day. */
    private List<Version> results(String written) {
        var results = new ArrayList<Version>();
        for (var one : written.split(", ")) {
            var parts = one.split(" ");
            var report = parts[2].equals("-") ? null : parts[2];
            if (report != null && !parts[3].equals("-")) sent.put(report, LocalDateTime.of(2026, 2, Integer.parseInt(parts[3]), 9, 30));
            results.add(new Version(Integer.toString(results.size() + 1), "INR", 1, parts[1], null, ResultStatus.of(parts[0]), report));
        }
        return results;
    }

    /** The reports arrive in the order of their numbers. */
    @ParameterizedTest
    @CsvSource(delimiter = '|', nullValues = "none", value = {
            "final, then corrected|F 2.4 500 3, C 3.1 501 5|2|the laboratory has corrected it to \"3.1\"",
            "corrected, then the final one that was sent before|C 3.1 500 5, F 2.4 501 3|1|the laboratory has corrected it to \"3.1\"",
            "corrected, then a copy of the final one|F 2.4 500 3, C 3.1 501 5, F 2.4 502 7|2|the laboratory has corrected it to \"3.1\"",
            "corrected, then a copy of the correction|F 2.4 500 3, C 3.1 501 5, C 3.1 502 7|2 3|the laboratory has corrected it to \"3.1\"",
            "corrected twice|F 2.4 500 3, C 3.1 501 5, C 2.9 502 7|3|the laboratory has corrected it to \"2.9\"",
            "corrected, then another final one|F 2.4 500 3, C 3.1 501 5, F 2.9 502 7|none|a report has \"3.1\" for the same time, marked as \"corrected\", and it is not clear which one counts",
            "corrected on an unknown day|F 2.4 500 3, C 3.1 501 -|none|a report has \"3.1\" for the same time, marked as \"corrected\", and it is not clear which one counts",
            "corrected at the same time|F 2.4 500 3, C 3.1 501 3|none|a report has \"3.1\" for the same time, marked as \"corrected\", and it is not clear which one counts",
            "corrected in the same report|F 2.4 500 -, C 3.1 500 -|2|the laboratory has corrected it to \"3.1\"",
            "corrected without a change|F 2.4 500 3, C 2.4 501 -|1 2|none",
            "final, then wrong|F 2.4 500 3, W 2.4 501 5|none|the laboratory later marked it as \"wrong\"",
            "wrong, then the final one that was sent before|W 2.4 500 5, F 2.4 501 3|none|the laboratory later marked it as \"wrong\"",
            "wrong, then a copy of the final one|F 2.4 500 3, D 2.4 501 5, F 2.4 502 7|none|the laboratory later marked it as \"deleted\"",
            "wrong, then a new final one|F 2.4 500 3, W 2.4 501 5, F 2.9 502 7|3|a later report has \"2.9\" for the same time",
            "corrected, then wrong|F 2.4 500 3, C 3.1 501 5, W 3.1 502 7|none|the laboratory later marked it as \"wrong\"",
            "wrong on an unknown day|F 2.4 500 -, W 2.4 501 5|none|another report marks it as \"wrong\", and it is not clear which one counts",
            "wrong without a number of the report|F 2.4 500 3, W 2.4 - -|none|another report marks it as \"wrong\", and it is not clear which one counts",
            "not obtainable in the same report|F 2.4 500 3, X - 500 3|1|none",
            "two final ones|F 2.4 500 3, F 3.1 501 5|1 2|none"})
    void shouldLetTheLastWordCount_inTheOrderOfTheReports(String name, String written, String counting, String reason) {
        var results = results(written);

        var objections = ResultVersions.objections(results, _ -> sent);

        assertThat(results.stream().filter(one -> !one.status().isWithdrawn() && !objections.containsKey(one.id())).map(Version::id).collect(Collectors.joining(" ")))
                .as(name).isEqualTo(Objects.toString(counting, ""));
        assertThat(objections.entrySet().stream().sorted(Map.Entry.comparingByKey()).map(Map.Entry::getValue).map(one -> said(one.reason())).findFirst().orElse(null)).as(name).isEqualTo(reason);
    }

    @Test
    void shouldTellBothApart_whenNobodyKnowsWhichOneCounts() {
        assertThat(ResultVersions.objections(results("F 2.4 500 3, C 3.1 501 -"), _ -> sent)).extractingByKeys("1", "2").extracting(one -> said(one.reason())).containsExactly(
                "a report has \"3.1\" for the same time, marked as \"corrected\", and it is not clear which one counts",
                "a report has \"2.4\" for the same time, and it is not clear which one counts");
    }

    @Test
    void shouldAskForDates_onlyOfReportsThatMatter() {
        var wrong = ResultStatus.of("W");
        var last = ResultStatus.of("F");
        var asked = new ArrayList<String>();
        var results = List.of(new Version("1", "INR", 1, "2.4", null, last, "500"), new Version("2", "INR", 2, "2.4", null, wrong, "501"), new Version("3", "PT", 1, "2.4", null, wrong, "502"),
                new Version("4", "INR", null, "2.4", null, last, "503"), new Version("5", "INR", null, "2.4", null, wrong, "504"));
        assertThat(ResultVersions.objections(results, reports -> {
            asked.addAll(reports);
            return Map.of();
        })).as("another time, another test and no time").isEmpty();
        assertThat(asked).isEmpty();

        var more = new ArrayList<>(results);
        more.add(new Version("6", "INR", 1, null, null, ResultStatus.of("C"), "505"));
        assertThat(ResultVersions.objections(more, reports -> {
            asked.addAll(reports);
            return Map.of("500", LocalDateTime.MIN, "505", LocalDateTime.MAX);
        })).containsOnlyKeys("1").extractingByKey("1").returns("the laboratory has corrected it", one -> said(one.reason()));
        assertThat(asked).containsExactlyInAnyOrder("500", "505");
    }

    /** A laboratory can also correct the unit alone. */
    @ParameterizedTest
    @CsvSource(nullValues = "none", value = {"g/L, the laboratory has corrected it to \"2.4 g/L\"", "MMOL/L, none", "none, none"})
    void shouldCompareTheUnit_whereBothReportsNameIt(String unit, String reason) {
        var results = List.of(new Version("1", "LDL", 1, "2.4", "mmol/L", ResultStatus.of("F"), "500"), new Version("2", "LDL", 1, "2.4", unit, ResultStatus.of("C"), "501"));
        var objections = ResultVersions.objections(results, _ -> Map.of("500", LocalDateTime.of(2026, 2, 3, 9, 0), "501", LocalDateTime.of(2026, 2, 5, 9, 0)));
        assertThat(objections.values()).extracting(one -> said(one.reason())).isEqualTo(reason == null ? List.of() : List.of(reason));
    }
}
