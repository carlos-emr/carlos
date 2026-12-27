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
package io.github.carlos_emr.carlos.form.engine.operation;

import static io.github.carlos_emr.carlos.form.engine.operation.OperationFixture.said;
import static org.assertj.core.api.Assertions.assertThat;

import io.github.carlos_emr.carlos.form.engine.operation.ResultVersions.SentTime;
import io.github.carlos_emr.carlos.form.engine.operation.ResultVersions.Version;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.StringJoiner;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

@Tag("unit")
@DisplayName("COR-199: a result that its laboratory corrected or took back")
class ResultVersionsTest {
    private static final ZoneId ZONE = ZoneId.of("America/Toronto");
    private final Map<String, SentTime> sent = new HashMap<>();

    /** Status, value, number of the report, the day of February on which it was sent, and perhaps the code of the laboratory. A dash is an unknown number or day. */
    private List<Version> results(String written) {
        var results = new ArrayList<Version>();
        for (var one : written.split(", ")) {
            var parts = one.split(" ");
            var report = parts[2].equals("-") ? null : parts[2];
            if (report != null && !parts[3].equals("-")) sent.put(report, SentTime.of(LocalDateTime.of(2026, 2, Integer.parseInt(parts[3]), 9, 30)));
            results.add(new Version(Integer.toString(results.size() + 1), "INR", parts.length > 4 ? parts[4] : null, 1, parts[1], null, ResultStatus.of(parts[0]), report));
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
            "deleted, then re-issued with the same value|F 2.4 500 3, D 2.4 501 5, F 2.4 502 7|3|the laboratory later marked it as \"deleted\"",
            "wrong, then a new final one|F 2.4 500 3, W 2.4 501 5, F 2.9 502 7|3|a later report has \"2.9\" for the same time",
            "final, then combined wrong and replacement final in one report|F 2.4 500 3, W 2.4 501 5, F 3.1 501 5|3|a later report has \"3.1\" for the same time",
            "final, then combined deleted and same replacement final in one report|F 2.4 500 3, D 2.4 501 5, F 2.4 501 5|3|the laboratory later marked it as \"deleted\"",
            "final, then combined wrong and replacement final in unknown order|F 2.4 500 -, W 2.4 501 5, F 3.1 501 5|none|another report marks it as \"wrong\", and it is not clear which one counts",
            "corrected, then wrong|F 2.4 500 3, C 3.1 501 5, W 3.1 502 7|none|the laboratory later marked it as \"wrong\"",
            "wrong on an unknown day|F 2.4 500 -, W 2.4 501 5|none|another report marks it as \"wrong\", and it is not clear which one counts",
            "wrong without a number of the report|F 2.4 500 3, W 2.4 - -|none|another report marks it as \"wrong\", and it is not clear which one counts",
            "not obtainable in the same report|F 2.4 500 3, X - 500 3|1|none",
            "two final ones|F 2.4 500 3, F 3.1 501 5|1 2|none",
            "corrected, then the same as final|F 2.4 500 3, C 3.1 501 5, F 3.1 502 7|2 3|the laboratory has corrected it to \"3.1\"",
            "corrected, then wrong, then a new final one|C 3.1 500 3, W - 501 5, F 2.9 502 7|3|a later report has \"2.9\" for the same time",
            "final, then the same beside one that was not obtainable|F 4.1 500 3, F 4.1 501 5, X - 501 5|1 2|none",
            "corrected, then the same beside one that was not obtainable|F 4.0 499 2, C 4.1 500 3, C 4.1 501 5, X - 501 5|2 3|the laboratory has corrected it to \"4.1\"",
            "final, then another beside one that was not obtainable|F 4.1 500 3, F 4.2 501 5, X - 501 5|1 2|none",
            "final, then another, then corrected|F 4.1 500 3, F 4.2 501 5, C 4.3 502 7|3|the laboratory has corrected it to \"4.3\"",
            "wrong, then two final ones that differ|F 2.4 500 3, W - 501 5, F 2.9 502 7, F 3.1 503 9|none|a report has \"2.9\" for the same time, and it is not clear which one counts",
            "corrected, wrong, final, and the corrected one again|C 3.1 500 3, W - 501 5, F 2.9 502 7, C 3.1 503 9|none|a report has \"2.9\" for the same time, and it is not clear which one counts",
            "beside one that was not obtainable, in an unknown order|F 4.1 500 -, X - 500 -, F 4.1 501 5|1 3|none",
            "corrected, corrected again and back|C 3.1 500 3, C 2.9 501 5, C 3.1 502 7|none|a report has \"2.9\" for the same time, marked as \"corrected\", and it is not clear which one counts",
            "final, corrected, corrected again and back|F 2.4 500 3, C 3.1 501 5, C 2.4 502 7, C 3.1 503 9|none|a report has \"3.1\" for the same time, marked as \"corrected\", and it is not clear which one counts",
            "not clear, then corrected once more|C 3.1 500 3, C 2.9 501 5, C 3.1 502 7, C 2.7 503 9|4|the laboratory has corrected it to \"2.7\"",
            "not clear, then wrong|C 3.1 500 3, C 2.9 501 5, C 3.1 502 7, W - 503 9|none|the laboratory later marked it as \"wrong\"",
            "not obtainable, final and again not obtainable|X clotted 500 3, F 5.2 501 6, X clotted 502 9|none|the laboratory later marked it as \"not obtainable\"",
            "wrong twice, each time after another final one|F 4.1 500 3, W cancelled 501 6, F 2.9 502 9, W cancelled 503 12|none|the laboratory later marked it as \"wrong\"",
            "not obtainable, then final|X clotted 500 3, F 5.2 501 6|2|none",
            "preliminary arrives after the final one|F 3.4 500 3, P 2.9 501 2|1|a report has the final result \"3.4\" for the same time",
            "preliminary, then final|P 2.9 500 2, F 3.4 501 3|2|a report has the final result \"3.4\" for the same time",
            "preliminary on an unknown day|F 3.4 500 3, C 3.6 501 5, P 2.9 502 -|2|the laboratory has corrected it to \"3.6\"",
            "preliminary after the corrected one|C 3.6 501 5, P 2.9 502 6|1|a report has the corrected result \"3.6\" for the same time",
            "preliminary with two final ones|F 3.4 500 3, F 3.6 501 5, P 2.9 502 4|1 2|a report has the final result \"3.4\" for the same time",
            "preliminary, then wrong|P 2.9 500 2, W - 501 3|none|the laboratory later marked it as \"wrong\"",
            "final, then wrong, then a new preliminary one|F 3.4 500 3, W - 501 5, P 3.4 502 6|3|the laboratory later marked it as \"wrong\"",
            "without a status, then wrong, then the same not yet final|- 4.1 500 3, W - 501 5, P 4.1 502 6|3|the laboratory later marked it as \"wrong\"",
            "without a status, then wrong, then another one not yet final|- 4.1 500 3, W - 501 5, P 2.5 502 6|3|the laboratory later marked it as \"wrong\"",
            "wrong, then one without a status and one not yet final|W - 500 3, P 2.5 501 5, - 4.1 501 5|2 3|none",
            "wrong, then one not yet final, then the same without a status|W - 499 2, P 4.1 500 3, - 4.1 501 5|2 3|none",
            "without a status, then the same not yet final beside one that was not obtainable|- 4.1 500 3, X - 501 5, P 4.1 501 5|1 3|none",
            "preliminary, final, then the preliminary one again beside one that was not obtainable|P 4.1 500 3, F 4.1 501 5, X - 502 7, P 4.1 502 7|2|a report has the final result \"4.1\" for the same time",
            "wrong, preliminary, final, then a combined wrong and preliminary report|W - 500 3, P 4.1 501 5, F 4.1 502 7, W - 503 9, P 4.1 503 9|5|the laboratory later marked it as \"wrong\"",
            "without a status, then wrong, then the same beside one not yet final|- 4.1 500 3, W - 501 5, P 4.1 502 7, - 4.1 502 7|3 4|the laboratory later marked it as \"wrong\"",
            "without a status, then wrong, then one not yet final, then a copy of the first|- 4.1 500 3, W - 501 5, P 4.1 502 7, - 4.1 503 9|3|the laboratory later marked it as \"wrong\"",
            "final, then wrong, then one without a status and one not yet final|F 4.3 500 3, W - 501 5, P 2.5 502 6, - 4.1 502 6|3 4|a later report has \"4.1\" for the same time",
            "preliminary beside one without a status|P 2.9 500 2, - 3.4 501 3|1 2|none",
            "two tests of one report|F 5.1 500 3 FAST, C 9.4 500 3 RAND|1 2|none",
            "unobtainable beside another test|F 5.1 500 3 FAST, X - 501 5 fast, F 9.4 501 5 RAND|3|the laboratory later marked it as \"not obtainable\"",
            "unobtainable beside the same test|F 5.1 500 3 FAST, X - 501 5 fast, F 5.1 501 5 FAST|1 3|none",
            "two tests of one report, and its correction|F 5.1 500 3 FAST, F 9.0 500 3 RAND, F 5.1 501 5 FAST, C 9.4 501 5 rand|1 3 4|the laboratory has corrected it to \"9.4\"",
            "another code in another report|F 5.1 500 3 FAST, C 9.4 501 5 RAND|none|a report has \"9.4\" for the same time, marked as \"corrected\", and it is not clear which one counts",
            "another code and wrong|F 5.1 500 3 FAST, W - 501 5 RAND|1|none",
            "another code and preliminary|P 5.1 500 3 FAST, F 9.4 501 5 RAND|1 2|none"})
    @DisplayName("should let the last word of the laboratory count, whatever the order of the rows")
    void shouldLetTheLastWordCount_inTheOrderOfTheReports(String name, String written, String counting, String reason) {
        var results = results(written);
        var reversed = ResultVersions.objections(results.reversed(), _ -> sent, ZONE);
        assertThat(reversed.keySet()).as(name + ", rows the other way round").isEqualTo(ResultVersions.objections(results, _ -> sent, ZONE).keySet());

        var objections = ResultVersions.objections(results, _ -> sent, ZONE);

        assertThat(results.stream().filter(one -> !one.status().isWithdrawn() && !objections.containsKey(one.id())).map(Version::id).collect(Collectors.joining(" ")))
                .as(name).isEqualTo(Objects.toString(counting, ""));
        assertThat(objections.entrySet().stream().sorted(Map.Entry.comparingByKey()).map(Map.Entry::getValue).map(one -> said(one.reason())).findFirst().orElse(null)).as(name).isEqualTo(reason);
    }

    /** Every sequence of up to three reports that have one result each, perhaps beside a withdrawn one. */
    @Test
    void shouldFollowTheRules_forEverySequenceOfReports() {
        var said = Stream.of("P", "F", "C", "-").flatMap(status -> Stream.of(status + " 4.1", status + " 2.5")).toList();
        var reports = Stream.concat(Stream.of("W -", "X -"), Stream.concat(said.stream(), said.stream().flatMap(one -> Stream.of(one + ", W -", one + ", X -")))).toList();
        var sequences = reports.stream().map(List::of).toList();
        for (int length = 1; length <= 3; length++) {
            for (var sequence : sequences) checkRules(sequence);
            sequences = sequences.stream().flatMap(before -> reports.stream().map(next -> Stream.concat(before.stream(), Stream.of(next)).toList())).toList();
        }
    }

    private static Map<String, String> issues(Map<String, ResultVersions.Objection> objections) {
        return objections.entrySet().stream().collect(Collectors.toMap(Map.Entry::getKey, one -> one.getValue().issue()));
    }

    private void checkRules(List<String> sequence) {
        var written = new StringJoiner(", ");
        for (int i = 0; i < sequence.size(); i++) {
            for (var one : sequence.get(i).split(", ")) written.add(one + " " + (500 + i) + " " + (i + 1));
        }
        var results = results(written.toString());
        var objections = ResultVersions.objections(results, _ -> sent, ZONE);
        assertThat(issues(ResultVersions.objections(results.reversed(), _ -> sent, ZONE))).as(written + ", rows the other way round").isEqualTo(issues(objections));
        var given = results.stream().filter(one -> !one.status().isWithdrawn()).toList();
        var counting = given.stream().filter(one -> !objections.containsKey(one.id())).toList();
        var last = sequence.getLast();
        if (last.startsWith("W") || last.startsWith("X")) assertThat(counting).as(written + ": the last report takes everything back").isEmpty();
        if (last.startsWith("C") && sequence.stream().filter(one -> one.startsWith(last.substring(0, 5))).count() == 1) {
            assertThat(counting).as(written + ": a new correction counts").isNotEmpty().allMatch(given.getLast()::isLike);
        }
        if (given.stream().anyMatch(one -> one.status().isCorrected())) {
            assertThat(counting.stream().map(Version::value).distinct()).as(written + ": beside a correction, two numbers never count").hasSizeLessThan(2);
        }
        for (var one : counting) {
            assertThat(one.status().isUnfinished() && counting.stream().anyMatch(other -> other.status().isFinished() && !one.isLike(other))).as(written + ": a finished one counts instead").isFalse();
        }
        for (var one : given) {
            var objection = objections.get(one.id());
            int index = Integer.parseInt(one.report()) - 500;
            boolean takenBack = sequence.subList(index + 1, sequence.size()).stream()
                    .anyMatch(report -> report.startsWith("W") || report.startsWith("X") || report.contains(", W "));
            if (objection != null && objection.issue().equals(ResultVersions.Objection.WITHDRAWN) && !takenBack) {
                assertThat(results.stream().filter(earlier -> earlier.status().equals(one.status()) && one.isLike(earlier)).map(Version::report)).as(written + ": only a copy is taken back by an earlier report")
                        .anyMatch(report -> report.compareTo(one.report()) < 0);
            }
        }
    }

    @Test
    void shouldTellBothApart_whenNobodyKnowsWhichOneCounts() {
        assertThat(ResultVersions.objections(results("F 2.4 500 3, C 3.1 501 -"), _ -> sent, ZONE)).extractingByKeys("1", "2").extracting(one -> said(one.reason())).containsExactly(
                "a report has \"3.1\" for the same time, marked as \"corrected\", and it is not clear which one counts",
                "a report has \"2.4\" for the same time, and it is not clear which one counts");
    }

    @Test
    void shouldAskForDates_onlyOfReportsThatMatter() {
        var wrong = ResultStatus.of("W");
        var last = ResultStatus.of("F");
        var asked = new ArrayList<String>();
        var results = List.of(new Version("1", "INR", null, 1, "2.4", null, last, "500"), new Version("2", "INR", null, 2, "2.4", null, wrong, "501"),
                new Version("3", "PT", null, 1, "2.4", null, wrong, "502"), new Version("4", "INR", null, null, "2.4", null, last, "503"), new Version("5", "INR", null, null, "2.4", null, wrong, "504"));
        assertThat(ResultVersions.objections(results, reports -> {
            asked.addAll(reports);
            return Map.of();
        }, ZONE)).as("another time, another test and no time").isEmpty();
        assertThat(asked).isEmpty();

        var more = new ArrayList<>(results);
        more.add(new Version("6", "INR", null, 1, null, null, ResultStatus.of("C"), "505"));
        assertThat(ResultVersions.objections(more, reports -> {
            asked.addAll(reports);
            return Map.of("500", SentTime.of(LocalDateTime.MIN), "505", SentTime.of(LocalDateTime.MAX));
        }, ZONE)).containsOnlyKeys("1").extractingByKey("1").returns("the laboratory has corrected it", one -> said(one.reason()));
        assertThat(asked).containsExactlyInAnyOrder("500", "505");
    }

    /** Status, value, unit and code of the laboratory, all of one time. */
    @ParameterizedTest
    @CsvSource(delimiter = '|', nullValues = "none", value = {
            "F 5.1 mmol/L FAST, F 9.4 mmol/L RAND|1 2|a report has \"9.4 mmol/L\" for the same time, and it is not clear which one counts",
            "F 5.1 mmol/L FAST, C 9.4 mmol/L RAND|1 2|a report has \"9.4 mmol/L\" for the same time, marked as \"corrected\", and it is not clear which one counts",
            "F 5.1 mmol/L FAST, F 92 mg/dL FAST|1 2|a report has \"92 mg/dL\" for the same time, and it is not clear which one counts",
            "F 5.1 mmol/L FAST, F 5.1 MMOL/L RAND|none|none",
            "F 5.1 mmol/L FAST, F 5.2 mmol/L fast|1 2|a report has \"5.2 mmol/L\" for the same time, and it is not clear which one counts",
            "F 5.1 mmol/L FAST, F 5.1 mmol/L FAST, F 5.2 mmol/L FAST|1 2 3|a report has \"5.2 mmol/L\" for the same time, and it is not clear which one counts",
            "- 5.1 mmol/L FAST, F 9.4 mmol/L RAND|1 2|a report has \"9.4 mmol/L\" for the same time, and it is not clear which one counts",
            "P 5.1 mmol/L FAST, F 9.4 mmol/L RAND|1|a report has the final result \"9.4 mmol/L\" for the same time",
            "P 5.1 mmol/L FAST, P 9.4 mmol/L RAND|1 2|a report has \"9.4 mmol/L\" for the same time, and it is not clear which one counts",
            "P 5.1 mmol/L FAST, - 9.4 mmol/L RAND, C 9.6 mmol/L OTHER|1 2 3|a report has the corrected result \"9.6 mmol/L\" for the same time"})
    void shouldNotChoose_betweenSeveralNumbers(String written, String doubtful, String reason) {
        var results = new ArrayList<Version>();
        for (var one : written.split(", ")) {
            var parts = one.split(" ");
            results.add(new Version(Integer.toString(results.size() + 1), "GLU", parts[3], 1, parts[1], parts[2], ResultStatus.of(parts[0]), "500"));
        }
        for (var rows : List.of(results, results.reversed())) {
            var objections = ResultVersions.choices(rows);
            assertThat(objections.keySet().stream().sorted().collect(Collectors.joining(" "))).isEqualTo(Objects.toString(doubtful, ""));
            assertThat(objections.isEmpty() ? null : said(objections.get("1").reason())).isEqualTo(reason);
        }
        assertThat(ResultVersions.choices(List.of(new Version("1", "GLU", "FAST", 1, "5.1", null, ResultStatus.of("F"), "500"), new Version("2", "GLU", "RAND", 2, "9.4", null, ResultStatus.of("F"), "500"),
                new Version("3", "K", "K", 1, "4.1", null, ResultStatus.of("F"), "500"), new Version("4", "GLU", "RAND", null, "9.4", null, ResultStatus.of("F"), "500")))).as("other times, another type and no time").isEmpty();
    }

    /** A laboratory can also correct the unit alone. */
    @ParameterizedTest
    @CsvSource(nullValues = "none", value = {"g/L, the laboratory has corrected it to \"2.4 g/L\"", "MMOL/L, none", "none, none"})
    void shouldCompareTheUnit_whereBothReportsNameIt(String unit, String reason) {
        var results = List.of(new Version("1", "LDL", null, 1, "2.4", "mmol/L", ResultStatus.of("F"), "500"), new Version("2", "LDL", null, 1, "2.4", unit, ResultStatus.of("C"), "501"));
        var objections = ResultVersions.objections(results, _ -> Map.of("500", SentTime.of(LocalDateTime.of(2026, 2, 3, 9, 0)), "501", SentTime.of(LocalDateTime.of(2026, 2, 5, 9, 0))), ZONE);
        assertThat(objections.values()).extracting(one -> said(one.reason())).isEqualTo(reason == null ? List.of() : List.of(reason));
    }

    @Test
    void shouldCompareOnlyTheMatchingCode_whenReportsHaveDifferentTimeZonePrecision() {
        var rows = results("F 5.1 500 3 FAST, X - 501 5 FAST, F 9.4 501 5 RAND");
        var earlier = SentTime.of(OffsetDateTime.parse("2026-02-03T09:00:00-05:00"));
        var later = SentTime.of(LocalDateTime.of(2026, 2, 5, 9, 0));
        var reports = Map.of("500", earlier, "501", later);

        assertThat(issues(ResultVersions.objections(rows, _ -> reports, ZONE))).containsOnly(Map.entry("1", "withdrawn"));
        assertThat(issues(ResultVersions.objections(rows.reversed(), _ -> reports, ZONE))).containsOnly(Map.entry("1", "withdrawn"));

        // When the timestamps could overlap, only the fasting result needs review.
        var nearby = SentTime.of(LocalDateTime.of(2026, 2, 3, 10, 0));
        assertThat(issues(ResultVersions.objections(rows, _ -> Map.of("500", earlier, "501", nearby), ZONE)))
                .containsOnly(Map.entry("1", "unclear"));
    }

    @Test
    void shouldOrderAcrossDstFallBack_whenMsh7HasTimezoneOffsets() {
        var results = List.of(
                new Version("1", "INR", null, 1, "2.4", null, ResultStatus.of("F"), "500"),
                new Version("2", "INR", null, 1, "2.4", null, ResultStatus.of("W"), "501"));
        var beforeFallback = ReportedLabResults.sent(hl7("20261101015000-0400"));
        var afterFallback = ReportedLabResults.sent(hl7("20261101011000-0500"));
        assertThat(beforeFallback).isEqualTo(SentTime.of(OffsetDateTime.parse("2026-11-01T01:50:00-04:00")));
        assertThat(afterFallback).isEqualTo(SentTime.of(OffsetDateTime.parse("2026-11-01T01:10:00-05:00")));

        // 01:50-0400 (05:50Z) precedes 01:10-0500 (06:10Z), so the withdrawal at 01:10-0500 takes back the 01:50-0400 final.
        var withdrawn = ResultVersions.objections(results, _ -> Map.of("500", beforeFallback, "501", afterFallback), ZoneId.of("America/Toronto"));
        assertThat(withdrawn).containsOnlyKeys("1").extractingByKey("1")
                .returns(ResultVersions.Objection.WITHDRAWN, ResultVersions.Objection::issue)
                .returns("the laboratory later marked it as \"wrong\"", one -> said(one.reason()));

        // Reversed: withdrawal at 01:50-0400, followed by new final at 01:10-0500 — the new final counts.
        var reissued = ResultVersions.objections(results, _ -> Map.of("500", afterFallback, "501", beforeFallback), ZoneId.of("America/Toronto"));
        assertThat(reissued).isEmpty();
    }

    @Test
    void shouldFlagUnclear_whenOffsetsAreMixedIdenticalOrDstAmbiguous() {
        var toronto = ZoneId.of("America/Toronto");
        var results = List.of(
                new Version("1", "INR", null, 1, "2.4", null, ResultStatus.of("F"), "500"),
                new Version("2", "INR", null, 1, "2.4", null, ResultStatus.of("W"), "501"));

        // Mixed offset vs offset-less cannot be ordered safely.
        var mixed = ResultVersions.objections(results, _ -> Map.of(
                "500", ReportedLabResults.sent(hl7("20261101015000-0400")),
                "501", ReportedLabResults.sent(hl7("20261101021000"))), toronto);
        assertThat(mixed).containsOnlyKeys("1").extractingByKey("1").returns(ResultVersions.Objection.UNCLEAR, ResultVersions.Objection::issue);

        // Identical UTC instant expressed with different offsets (01:50-0400 == 00:50-0500).
        var identicalInstant = ResultVersions.objections(results, _ -> Map.of(
                "500", ReportedLabResults.sent(hl7("20261101015000-0400")),
                "501", ReportedLabResults.sent(hl7("20261101005000-0500"))), toronto);
        assertThat(identicalInstant).containsOnlyKeys("1").extractingByKey("1").returns(ResultVersions.Objection.UNCLEAR, ResultVersions.Objection::issue);

        // Missing offsets inside the DST fall-back overlap hour (01:50 vs 01:10 in America/Toronto) cannot drop a withdrawal.
        var dstAmbiguous = ResultVersions.objections(results, _ -> Map.of(
                "500", SentTime.of(LocalDateTime.of(2026, 11, 1, 1, 50)),
                "501", SentTime.of(LocalDateTime.of(2026, 11, 1, 1, 10))), toronto);
        assertThat(dstAmbiguous).containsOnlyKeys("1").extractingByKey("1").returns(ResultVersions.Objection.UNCLEAR, ResultVersions.Objection::issue);

        // Offset-less timestamp inside DST overlap vs a clearly later day still orders cleanly.
        var clearlyLater = ResultVersions.objections(results, _ -> Map.of(
                "500", SentTime.of(LocalDateTime.of(2026, 11, 1, 1, 30)),
                "501", SentTime.of(LocalDateTime.of(2026, 11, 2, 9, 0))), toronto);
        assertThat(clearlyLater).containsOnlyKeys("1").extractingByKey("1").returns(ResultVersions.Objection.WITHDRAWN, ResultVersions.Objection::issue);
    }

    @Test
    void shouldParseMsh7OffsetsAndFractionalSeconds_andRejectMalformedOffsets() {
        assertThat(ReportedLabResults.sent(hl7("202611010150-0400"))).isEqualTo(SentTime.of(OffsetDateTime.parse("2026-11-01T01:50:00-04:00")));
        assertThat(ReportedLabResults.sent(hl7("20261101015015.25-0400"))).isEqualTo(SentTime.of(OffsetDateTime.parse("2026-11-01T01:50:15.250-04:00")));
        assertThat(ReportedLabResults.sent(hl7("20261101015015-2500"))).isNull();
        assertThat(ReportedLabResults.sent(hl7("20261101015015+0560"))).isNull();
    }

    @Test
    void shouldThrowNullPointerException_whenZoneIsNull() {
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> ResultVersions.objections(List.of(), _ -> Map.of(), null))
                .isInstanceOf(NullPointerException.class);
    }

    private static String hl7(String msh7) {
        return Base64.getEncoder().encodeToString(("MSH|^~\\&|FAKE|LAB|||" + msh7 + "||ORU^R01").getBytes(StandardCharsets.UTF_8));
    }
}
