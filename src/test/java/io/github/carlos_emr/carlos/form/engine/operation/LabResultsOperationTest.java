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
import static io.github.carlos_emr.carlos.form.engine.operation.OperationFixture.told;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anySet;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.dao.MeasurementDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementsExtDao;
import io.github.carlos_emr.carlos.commn.model.Measurement;
import io.github.carlos_emr.carlos.commn.model.MeasurementsExt;
import io.github.carlos_emr.carlos.form.engine.operation.ReportedLabResults.Reported;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.test.util.ReflectionTestUtils;

@Tag("unit")
@DisplayName("Laboratory results")
class LabResultsOperationTest {
    private static final Map<String, Object> INR = Map.of("codes", List.of("INR"), "onePerDay", true, "numeric", true);

    private final OperationFixture fixture = new OperationFixture();
    private final ReportedLabResults reports = mock(ReportedLabResults.class);
    private final MeasurementDao measurements = mock(MeasurementDao.class);
    private final MeasurementsExtDao details = mock(MeasurementsExtDao.class);
    private final FormOperation results = new LabResultsOperation(fixture.security, reports, measurements, details);
    private final List<Measurement> readings = new ArrayList<>();
    private final List<MeasurementsExt> extensions = new ArrayList<>();

    private static Reported report(int id, String time, String value, boolean shared) {
        return new Reported(Integer.toString(id), "INR", time == null ? null : LocalDateTime.parse(time), value, "ratio", "0.9-1.1", "H", "F", "500", shared);
    }

    private static Reported withStatus(int id, String time, String value, String status) {
        return new Reported(Integer.toString(id), "INR", LocalDateTime.parse(time), value, "ratio", "0.9-1.1", "H", status, "500", false);
    }

    private void reported(Reported... all) {
        when(reports.read(anyInt(), anyCollection())).thenReturn(List.of(all));
    }

    private void filed(int id, String type, String value, String... more) {
        var reading = new Measurement();
        ReflectionTestUtils.setField(reading, "id", id);
        reading.setType(type);
        reading.setDataField(value);
        reading.setDateObserved(Row.stored(LocalDate.of(2026, 2, 2)));
        readings.add(reading);
        for (int i = 0; i < more.length; i += 2) {
            var extension = new MeasurementsExt(id);
            extension.setKeyVal(more[i]);
            extension.setVal(more[i + 1]);
            extensions.add(extension);
        }
        when(measurements.findByType(anyInt(), anyList())).thenReturn(readings);
        when(details.getMeasurementsExtListByMeasurementIdList(anyList())).thenReturn(extensions);
    }

    private List<Map<String, Object>> read(Map<String, Object> input) throws Exception {
        var result = results.execute(fixture.reading(), input);
        assertThat(result.state()).isEqualTo(OperationResult.State.OK);
        return result.rows().stream().map(row -> {
            Map<String, Object> words = new HashMap<>(row);
            words.replaceAll((_, value) -> said(value));
            return words;
        }).toList();
    }

    private static List<String> column(List<Map<String, Object>> rows, String name) {
        return rows.stream().map(row -> String.valueOf(row.get(name))).toList();
    }

    @Test
    void shouldGiveReportedResult_withItsReport() throws Exception {
        reported(report(1, "2026-02-01T08:30", "2.4", false));
        assertThat(read(INR)).containsExactly(Map.of("id", "1", "code", "INR", "labId", "500", "origin", "reports", "date", LocalDate.of(2026, 2, 1),
                "value", "2.4", "unit", "ratio", "range", "0.9-1.1", "abnormal", "H", "status", "final"));
    }

    @Test
    void shouldWithholdValue_whenItMustBeLookedUp() throws Exception {
        reported(report(1, "2026-02-01T08:30", "2.4", true), report(2, null, "2.4", false), report(3, "2026-02-03T08:00", "see note", false),
                report(4, "2027-01-01T08:00", "2.1", false), report(5, "1899-12-31T08:00", "2.1", false));

        var rows = read(INR);

        assertThat(rows).noneMatch(row -> row.containsKey("value"));
        assertThat(rows.stream().collect(java.util.stream.Collectors.toMap(row -> row.get("id"), row -> row.get("issue"))))
                .isEqualTo(Map.of("1", "unverified", "2", "date", "3", "value", "4", "date", "5", "date"));
        assertThat(rows).filteredOn(row -> "1".equals(row.get("id"))).noneMatch(row -> row.containsKey("date"));
    }

    @Test
    void shouldGiveOneResultPerDay_whenTheyAgree() throws Exception {
        reported(report(1, "2026-02-01T08:30", "2.4", false), report(2, "2026-02-01T08:30", "2.4", false), report(3, "2026-02-02T08:30", "2.4", false),
                report(4, "2026-02-02T09:30", "2.4", false), report(5, "2026-02-03T08:30", "2.4", false), report(6, "2026-02-03T08:30", "2.5", false),
                report(7, "2026-02-04T08:30", "2.4", false), report(8, "2026-02-04T08:30", "clotted", false));

        var rows = read(INR);

        assertThat(column(rows, "date")).containsExactly("2026-02-01", "2026-02-02", "2026-02-03", "2026-02-04");
        assertThat(column(rows, "issue")).containsExactly("null", "several", "several", "value");
        assertThat(column(rows, "value")).containsExactly("2.4", "null", "null", "null");
        assertThat(read(Map.of("codes", List.of("INR")))).hasSize(8).filteredOn(row -> "8".equals(row.get("id"))).extracting(row -> row.get("value"))
                .containsExactly("clotted");
    }

    /** Value and unit of the results of one time. */
    @ParameterizedTest
    @CsvSource(delimiter = '|', nullValues = "none", value = {"5.0 mg/L, 5.0 mg/mmol|none", "5.0 mg/L, 5.0 MG/L|5.0", "5.0 mg/L, 5.0|5.0", "5.0, 5.0 mg/L, 5.0 mg/mmol|none", "5.0 mg/L, 5.1 mg/L|none"})
    void shouldCompareTheUnits_ofOneDay(String written, String value) throws Exception {
        var all = Stream.of(written.split(", ")).map(one -> one.split(" ")).toList();
        reported(IntStream.range(0, all.size()).mapToObj(id -> new Reported(Integer.toString(id + 1), "CRP", LocalDateTime.parse("2026-02-01T08:30"), all.get(id)[0],
                all.get(id).length > 1 ? all.get(id)[1] : null, null, null, "F", "500", false)).toArray(Reported[]::new));

        assertThat(read(Map.of("codes", List.of("CRP"), "onePerDay", true))).singleElement()
                .satisfies(row -> assertThat(row).returns(value, one -> one.get("value")).returns(value == null ? "several" : null, one -> one.get("issue")));
    }

    @Test
    void shouldGiveOneRow_whateverTheLettersOfTheCode() throws Exception {
        var small = new Reported("2", "inr", LocalDateTime.parse("2026-02-01T09:30"), "2.6", "ratio", null, null, "F", "501", false);
        reported(report(1, "2026-02-01T08:30", "2.4", false), small);
        assertThat(column(read(INR), "issue")).containsExactly("several");
        assertThat(read(Map.of("codes", List.of("INR")))).as("every result").hasSize(2);
    }

    @Test
    void shouldLimitPeriodAndNumber_keepingTheNewest() throws Exception {
        reported(report(1, "2026-01-01T08:00", "1", false), report(2, "2026-01-02T08:00", "2", false), report(3, "2026-01-03T08:00", "3", false));
        assertThat(column(read(Map.of("codes", List.of("INR"), "since", LocalDate.of(2026, 1, 2), "until", LocalDate.of(2026, 1, 2))), "value")).containsExactly("2");
        var newest = read(Map.of("codes", List.of("INR"), "limit", BigDecimal.TWO));
        assertThat(column(newest, "value")).containsExactly("2", "3");
        assertThat(newest).allMatch(row -> Boolean.TRUE.equals(row.get("more")));
        assertThat(read(Map.of("codes", List.of("INR"), "limit", new BigDecimal(3)))).noneMatch(row -> row.containsKey("more"));
    }

    @Test
    void shouldReadFiledResults_fromLaboratoryReportsOnly() throws Exception {
        filed(1, "FAKE-HbA1c", "0.07", "lab_no", "88", "datetime", "2026-01-05 07:30:00", "unit", "%", "abnormal", "N");
        filed(2, "FAKE-HbA1c", "0.08");
        filed(3, "FAKE-HbA1c", "0.09", "lab_no", "89", "olis_status", "P");
        filed(4, "FAKE-HbA1c", "0.10", "lab_no", "90", "blocked", "BLOCKED", "datetime", "2026-01-06");
        filed(5, "FAKE-HbA1c", "0.11", "lab_no", "91", "datetime", "unknown");
        filed(6, "FAKE-HbA1c", "0.12", "lab_no", "92");

        var rows = read(Map.of("codes", List.of("FAKE-HbA1c"), "origin", "measurements"));

        var byId = new HashMap<Object, Map<String, Object>>();
        rows.forEach(row -> byId.put(row.get("id"), row));
        assertThat(byId).containsOnlyKeys("1", "4", "5", "6");
        assertThat(byId.get("1")).containsAllEntriesOf(Map.of("value", "0.07", "unit", "%", "date", LocalDate.of(2026, 1, 5), "labId", "88", "abnormal", "N"));
        assertThat(byId.get("4")).containsEntry("issue", "blocked").doesNotContainKey("value");
        assertThat(byId.get("5")).containsEntry("issue", "date").doesNotContainKey("date");
        assertThat(byId.get("6")).containsEntry("date", LocalDate.of(2026, 2, 2));
        verifyNoInteractions(reports);
    }

    /** The same codes in a report and, as a code or as the word that a message handler stores, at a filed measurement. */
    @ParameterizedTest
    @CsvSource(nullValues = "none", value = {"F, final", "f, final", "Final, final", "U, final", "Changed to Final, final", "C, corrected", "Corrected, corrected", "Edited, corrected",
            "P, none", "Preliminary, none", "I, none", "Pending, none", "R, none", "Entered - Not Verified, none", "S, none", "Partial, none", "X, withdrawn", "DNS, withdrawn",
            "D, withdrawn", "W, withdrawn", "A, unknown", "N, unknown", "FAKE, unknown"})
    void shouldNameStatus_andGiveNoValueForAnUnknownOne(String stored, String status) throws Exception {
        reported(withStatus(1, "2026-02-01T08:30", "2.4", stored));
        filed(1, "FAKE-HbA1c", "0.07", "lab_no", "88", "olis_status", stored);
        for (var input : List.of(INR, Map.<String, Object>of("codes", List.of("FAKE-HbA1c"), "origin", "measurements"))) {
            var rows = read(input).stream().filter(row -> input != INR || "reports".equals(row.get("origin"))).toList();
            if (status == null) {
                assertThat(rows).isEmpty();
            } else if (status.equals("withdrawn")) {
                var word = Map.of("X", "not obtainable", "DNS", "not to be shown", "D", "deleted", "W", "wrong").get(stored);
                assertThat(rows).singleElement().satisfies(row -> assertThat(row).containsAllEntriesOf(Map.of("status", "withdrawn", "statusText", word, "issue", "withdrawn",
                        "reason", "the laboratory marked it as \"" + word + '"')).containsKeys("date", "labId").doesNotContainKeys("value", "reported", "unit", "range", "abnormal"));
            } else if (status.equals("unknown")) {
                assertThat(rows).singleElement().satisfies(row -> assertThat(row).containsAllEntriesOf(Map.of("status", "unknown", "statusText", stored, "issue", "status"))
                        .doesNotContainKeys("value", "unit", "range", "abnormal"));
            } else {
                assertThat(rows).singleElement().satisfies(row -> assertThat(row).containsEntry("status", status).containsKey("value").doesNotContainKeys("statusText", "issue"));
            }
        }
    }

    @ParameterizedTest
    @CsvSource(nullValues = "none", value = {"none", "''", "' '"})
    void shouldNameAbsentStatus_ofBothSources(String stored) throws Exception {
        reported(withStatus(1, "2026-02-01T08:30", "2.4", stored));
        assertThat(read(INR)).singleElement().satisfies(row -> assertThat(row).containsEntry("issue", "status").doesNotContainKeys("value", "statusText"));
        // Not every laboratory files one, so the value is kept and the page can say what is not known.
        filed(1, "FAKE-HbA1c", "0.07", "lab_no", "88", "olis_status", stored);
        assertThat(read(Map.of("codes", List.of("FAKE-HbA1c"), "origin", "measurements"))).singleElement()
                .satisfies(row -> assertThat(row).containsEntry("status", "unknown").containsEntry("value", "0.07").doesNotContainKeys("issue", "statusText"));
    }

    @Test
    void shouldAskToLookUp_whenACorrectionOfAnotherTimeDiffersFromTheResult() throws Exception {
        reported(withStatus(1, "2026-02-01T08:30", "2.4", "F"), withStatus(2, "2026-02-01T09:30", "4.2", "C"), withStatus(3, "2026-02-02T08:30", "2.4", "F"),
                withStatus(4, "2026-02-02T08:30", "2.6", "P"));
        assertThat(column(read(INR), "issue")).containsExactly("several", "null");
        assertThat(column(read(INR), "value")).containsExactly("null", "2.4");
    }

    /** Reports and filed measurements are from laboratories of different kinds, and each kind has its own numbers. */
    @Test
    void shouldNotCompareReportsOfTwoKinds_whichHaveTheSameNumber() throws Exception {
        reported(new Reported("1", "INR", LocalDateTime.parse("2026-02-02T00:00"), "2.4", "ratio", null, null, "F", "500", false));
        filed(1, "INR", "2.9", "lab_no", "500", "olis_status", "C", "unit", "ratio");
        filed(2, "INR", "3.3", "lab_no", "501", "olis_status", "W", "unit", "ratio");
        when(reports.reports(anySet())).thenThrow(new AssertionError("One report has nothing to compare"));
        when(reports.messages(anySet())).thenReturn(Map.of("500", ResultVersions.SentTime.of(LocalDateTime.parse("2026-02-02T10:00")), "501", ResultVersions.SentTime.of(LocalDateTime.parse("2026-02-02T09:00"))));

        var rows = read(Map.of("codes", List.of("INR")));

        assertThat(rows).extracting(row -> row.get("origin"), row -> row.get("labId"), row -> row.get("value"), row -> row.get("issue"))
                .containsExactly(tuple("measurements", "500", "2.9", null), tuple("reports", "500", "2.4", null));
    }

    private static Reported from(int report, int id, String value, String status, boolean shared) {
        return new Reported(Integer.toString(id), "INR", LocalDateTime.parse("2026-02-01T08:30"), value, "ratio", "0.9-1.1", "H", status, Integer.toString(report), shared);
    }

    /** The first result has the number 1 and arrived in report 500, the second one in report 501. {@code ResultVersionsTest} has more orders. */
    @ParameterizedTest
    @CsvSource(delimiter = '|', nullValues = "-", value = {
            "final, then corrected|F 2.4 3|C 3.1 5|-, replaced|3.1|the laboratory has corrected it to \"3.1 ratio\"",
            "corrected, then a late copy of the final one|C 3.1 5|F 2.4 3|-, replaced|3.1|the laboratory has corrected it to \"3.1 ratio\"",
            "final, then wrong|F 2.4 3|W 2.4 5|withdrawn|-|the laboratory later marked it as \"wrong\"",
            "wrong arrives before the final one|W 2.4 5|F 2.4 3|withdrawn|-|the laboratory later marked it as \"wrong\"",
            "corrected on an unknown day|F 2.4 3|C 3.1 -|unclear, unclear|-|a report has \"3.1 ratio\" for the same time, marked as \"corrected\", and it is not clear which one counts"})
    @DisplayName("COR-199: should let the last word of the laboratory count, and name the other result with its value")
    void shouldFollowTheOrderOfTheReports_whenAResultIsCorrectedOrTakenBack(String name, String first, String second, String issues, String value, String reason) throws Exception {
        var sent = new HashMap<String, ResultVersions.SentTime>();
        var rows = new ArrayList<Reported>();
        for (var written : List.of(first, second)) {
            var parts = written.split(" ");
            int report = 500 + rows.size();
            if (!parts[2].equals("-")) sent.put(Integer.toString(report), ResultVersions.SentTime.of(LocalDateTime.of(2026, 2, Integer.parseInt(parts[2]), 9, 0)));
            rows.add(from(report, rows.size() + 1, parts[1], parts[0], false));
        }
        reported(rows.toArray(Reported[]::new));
        when(reports.reports(Set.of("500", "501"))).thenReturn(sent);

        var read = read(Map.of("codes", List.of("INR"), "origin", "reports"));

        assertThat(read.stream().map(row -> (String) row.getOrDefault("issue", "-")).sorted().toList()).as(name).containsExactly(issues.split(", "));
        assertThat(read.stream().map(row -> row.get("value")).filter(Objects::nonNull).findFirst().orElse(null)).as(name).isEqualTo(value);
        assertThat(read).as(name).filteredOn(row -> row.containsKey("issue")).allSatisfy(row -> assertThat(row).containsKeys("reported", "reason", "labId", "date", "status").doesNotContainKeys("value", "unit", "range", "abnormal"));
        assertThat(read).as(name).filteredOn(row -> "2.4".equals(row.get("reported"))).singleElement().satisfies(row -> assertThat(row).containsEntry("reason", reason));
        var daily = read(Map.of("codes", List.of("INR"), "origin", "reports", "onePerDay", true));
        assertThat(daily).as(name).singleElement().satisfies(row -> assertThat(row).returns(value, one -> one.get("value")));
    }

    @Test
    @DisplayName("COR-199: should name a withdrawn result by itself where no other result of its time says so")
    void shouldNameAWithdrawnResult_onlyWhereNoOtherDoes() throws Exception {
        reported(withStatus(1, "2026-02-01T08:30", "2.4", "F"), withStatus(2, "2026-02-01T09:30", "2.4", "W"), withStatus(3, "2026-02-02T08:30", "2.4", "F"),
                withStatus(4, "2026-02-02T08:30", "2.4", "X"), withStatus(5, "2026-02-03T08:30", "2.4", "P"), withStatus(6, "2026-02-03T08:30", "2.4", "D"));
        assertThat(read(Map.of("codes", List.of("INR")))).extracting(row -> row.get("id"), row -> row.get("value"), row -> row.get("issue"))
                .containsExactly(tuple("1", "2.4", null), tuple("2", null, "withdrawn"), tuple("3", "2.4", null), tuple("6", null, "withdrawn"));
        assertThat(read(INR)).as("one row for a day").extracting(row -> row.get("id"), row -> row.get("issue"))
                .containsExactly(tuple("1", null), tuple("3", null), tuple("6", "withdrawn"));
    }

    @Test
    @DisplayName("COR-199: should give the valid result of a day, and mention the one that the laboratory took back")
    void shouldGiveTheResultOfTheDay_besideAWithdrawnOne() throws Exception {
        reported(withStatus(1, "2026-02-01T08:30", "clotted", "X"), withStatus(2, "2026-02-01T14:00", "2.6", "F"), withStatus(3, "2026-02-02T08:30", "2.4", "F"), withStatus(4, "2026-02-02T14:00", "9.9", "W"),
                withStatus(5, "2026-02-03T08:30", "9.9", "W"), withStatus(6, "2026-02-03T09:30", "2.4", "F"), withStatus(7, "2026-02-03T10:30", "2.5", "F"));

        var daily = results.execute(fixture.reading(), INR);

        var reason = "another result of that day does not count, because the laboratory marked it as ";
        assertThat(daily.rows()).extracting(row -> row.get("id"), row -> row.get("value"), row -> row.get("issue"), row -> said(row.get("reason"))).containsExactly(
                tuple("2", "2.6", null, reason + "\"not obtainable\""), tuple("3", "2.4", null, reason + "\"wrong\""), tuple("6", null, "several", reason + "\"wrong\""));
        assertThat(daily.rows()).noneMatch(row -> row.containsKey("reported"));
        assertThat(told(daily)).isEqualTo("INR from 2026-02-01: another result of that day does not count, because the laboratory marked it as \"not obtainable\"."
                + " INR from 2026-02-02: another result of that day does not count, because the laboratory marked it as \"wrong\".");
        assertThat(told(results.execute(fixture.reading(), Map.of("codes", List.of("INR"))))).as("every result has a row").isNull();
    }

    private List<List<Object>> reasons(boolean isDaily) throws Exception {
        return read(Map.of("codes", List.of("INR"), "onePerDay", isDaily)).stream().map(row -> Arrays.asList(row.get("id"), row.get("value"), row.get("issue"), row.get("reason"), row.get("reported"))).toList();
    }

    /** Report 500 has the result, 501 takes it back, and 502 brings another one. */
    @Test
    @DisplayName("COR-199: should name a withdrawal by itself where the result says only that it must be looked up")
    void shouldNameTheWithdrawal_whenTheResultCannotSayIt() throws Exception {
        when(reports.reports(anySet())).thenReturn(Map.of("500", ResultVersions.SentTime.of(LocalDateTime.of(2026, 2, 3, 9, 0)),
                "501", ResultVersions.SentTime.of(LocalDateTime.of(2026, 2, 5, 9, 0)), "502", ResultVersions.SentTime.of(LocalDateTime.of(2026, 2, 7, 9, 0))));
        var shared = Arrays.<Object>asList("1", null, "unverified", null, null);
        var wrong = Arrays.<Object>asList("2", null, "withdrawn", "the laboratory marked it as \"wrong\"", null);
        for (boolean isDaily : List.of(false, true)) {
            reported(from(500, 1, "2.4", "F", true), from(501, 2, "2.4", "W", false));
            assertThat(reasons(isDaily)).containsExactly(shared, wrong);
            reported(from(500, 1, "2.4", "F", true), from(501, 2, "2.4", "W", true));
            assertThat(reasons(isDaily)).as("both must be looked up").containsExactly(shared, Arrays.asList("2", null, "unverified", null, null));
            reported(from(500, 1, "2.4", "F", true), from(500, 2, "clotted", "X", true), from(501, 3, "2.4", "F", false), from(501, 4, "clotted", "X", false));
            assertThat(reasons(isDaily)).as("the report that is named has both").containsExactly(shared, Arrays.asList("3", "2.4", null, null, null));
        }
        reported(from(500, 1, "2.4", "F", true), from(501, 2, "2.4", "W", false), from(502, 3, "2.9", "F", false));
        assertThat(reasons(false)).containsExactly(shared, wrong, Arrays.asList("3", "2.9", null, null, null));
        assertThat(reasons(true)).containsExactly(shared, Arrays.asList("3", "2.9", null, "another result of that day does not count, because the laboratory marked it as \"wrong\"", null));
    }

    @Test
    @DisplayName("COR-199: should name the withdrawal of a result that the laboratory blocked")
    void shouldNameTheWithdrawal_ofABlockedResult() throws Exception {
        filed(1, "FAKE-HbA1c", "0.07", "lab_no", "88", "olis_status", "F", "blocked", "BLOCKED");
        filed(2, "FAKE-HbA1c", "0.07", "lab_no", "89", "olis_status", "W");
        for (boolean isDaily : List.of(false, true)) {
            assertThat(read(Map.of("codes", List.of("FAKE-HbA1c"), "origin", "measurements", "onePerDay", isDaily))).extracting(row -> row.get("id"), row -> row.get("issue"), row -> row.get("reason"))
                    .containsExactly(tuple("1", "blocked", null), tuple("2", "withdrawn", "the laboratory marked it as \"wrong\""));
        }
    }

    /** A laboratory that files no status still says it when it corrects a result or takes one back. */
    @ParameterizedTest
    @CsvSource(nullValues = "none", value = {"none", "''", "' '"})
    @DisplayName("COR-199: should say what another report says about a result without a status")
    void shouldGiveTheReason_forAResultWithoutAStatus(String stored) throws Exception {
        when(reports.reports(Set.of("500", "501"))).thenReturn(Map.of("500", ResultVersions.SentTime.of(LocalDateTime.of(2026, 2, 3, 9, 0)), "501", ResultVersions.SentTime.of(LocalDateTime.of(2026, 2, 5, 9, 0))));
        for (boolean isDaily : List.of(false, true)) {
            reported(from(500, 1, "2.4", stored, false), from(501, 2, "2.4", "W", false));
            assertThat(reasons(isDaily)).containsExactly(Arrays.asList("1", null, "withdrawn", "the laboratory later marked it as \"wrong\"", "2.4"));
        }
        reported(from(500, 1, "2.4", stored, false), from(501, 2, "3.1", "C", false));
        assertThat(reasons(false)).containsExactly(Arrays.asList("1", null, "replaced", "the laboratory has corrected it to \"3.1 ratio\"", "2.4"), Arrays.asList("2", "3.1", null, null, null));
        assertThat(reasons(true)).containsExactly(Arrays.asList("2", "3.1", null, null, null));
    }

    /** The other result of the day is at 14:00. In the second and the last example nobody knows when the two reports about 08:30 were sent. */
    @ParameterizedTest
    @CsvSource(delimiter = '|', nullValues = "-", value = {
            "F clotted|-|F 5.2|several|-",
            "C 3.1|F 2.9|F 5.2|several|-",
            "F 5.2|-|F clotted|several|-",
            "A 5.1|-|F 5.2|several|-",
            "F clotted|-|X 9.9|value|another result of that day does not count, because the laboratory marked it as \"not obtainable\"",
            "C 3.1|F 2.9|-|unclear|a report has \"2.9 ratio\" for the same time, and it is not clear which one counts",
            "C 3.1|F 2.9|W 9.9|unclear|a report has \"2.9 ratio\" for the same time, and it is not clear which one counts; another result of that day does not count, because the laboratory marked it as \"wrong\""})
    @DisplayName("should not let one doubtful result stand for the whole day")
    void shouldSayThatTheDayHasSeveral_besideADoubtfulResult(String first, String second, String afternoon, String issue, String reason) throws Exception {
        var rows = new ArrayList<Reported>();
        for (var written : Arrays.asList(first, second, afternoon)) {
            if (written == null) continue;
            var parts = written.split(" ");
            int id = rows.size() + 1;
            rows.add(new Reported(Integer.toString(id), "INR", LocalDateTime.parse(written.equals(afternoon) ? "2026-02-01T14:00" : "2026-02-01T08:30"), parts[1], "ratio", "0.9-1.1", "H", parts[0],
                    Integer.toString(500 + id), false));
        }
        reported(rows.toArray(Reported[]::new));

        assertThat(read(INR)).singleElement().satisfies(row -> {
            assertThat(row).containsEntry("id", "1").containsEntry("issue", issue).doesNotContainKey("value");
            assertThat(row.get("reason")).isEqualTo(reason);
            // The number of one of several results would look like the only one.
            assertThat(row.containsKey("reported")).isEqualTo(issue.equals("unclear"));
        });
    }

    @Test
    @DisplayName("COR-199: should not repeat the value of a report that also belongs to somebody else")
    void shouldNotRepeatAValue_ofAReportInAnotherChart() throws Exception {
        reported(from(500, 1, "2.4", "F", false), from(501, 2, "3.1", "C", true));
        when(reports.reports(Set.of("500", "501"))).thenReturn(Map.of("500", ResultVersions.SentTime.of(LocalDateTime.of(2026, 2, 3, 9, 0)), "501", ResultVersions.SentTime.of(LocalDateTime.of(2026, 2, 5, 9, 0))));

        var read = read(Map.of("codes", List.of("INR"), "origin", "reports"));

        assertThat(read).noneMatch(row -> row.containsKey("value") || row.containsValue("3.1")).extracting(row -> row.get("issue")).containsExactly("replaced", "unverified");
        assertThat(read.getFirst()).containsEntry("reason", "the laboratory has corrected it").containsEntry("reported", "2.4");
    }

    @Test
    @DisplayName("COR-199: should follow the messages from which measurements were filed")
    void shouldFollowTheOrderOfTheMessages_forFiledResults() throws Exception {
        filed(1, "FAKE-HbA1c", "0.07", "lab_no", "88", "olis_status", "F");
        filed(2, "FAKE-HbA1c", "0.09", "lab_no", "89", "olis_status", "C");
        when(reports.messages(Set.of("88", "89"))).thenReturn(Map.of("88", ResultVersions.SentTime.of(LocalDateTime.of(2026, 2, 3, 9, 0)), "89", ResultVersions.SentTime.of(LocalDateTime.of(2026, 2, 5, 9, 0))));

        assertThat(read(Map.of("codes", List.of("FAKE-HbA1c"), "origin", "measurements"))).extracting(row -> row.get("value"), row -> row.get("issue"), row -> row.get("reported"))
                .containsExactly(tuple(null, "replaced", "0.07"), tuple("0.09", null, null));
    }

    @Test
    void shouldWithdrawOnlyTheAffectedCode_whenAnotherTestSharesTheMeasurementType() throws Exception {
        filed(1, "GLU", "5.1", "lab_no", "88", "identifier", "FAST", "olis_status", "F");
        filed(2, "GLU", "clotted", "lab_no", "89", "identifier", "fast", "olis_status", "X");
        filed(3, "GLU", "9.4", "lab_no", "89", "identifier", "RAND", "olis_status", "F");
        when(reports.messages(Set.of("88", "89"))).thenReturn(Map.of(
                "88", ResultVersions.SentTime.of(LocalDateTime.of(2026, 2, 2, 9, 0)),
                "89", ResultVersions.SentTime.of(LocalDateTime.of(2026, 2, 2, 10, 0))));

        assertThat(read(Map.of("codes", List.of("GLU"), "origin", "measurements")))
                .extracting(row -> row.get("id"), row -> row.get("value"), row -> row.get("issue"))
                .containsExactly(tuple("1", null, "withdrawn"), tuple("3", "9.4", null));
    }

    @Test
    void shouldWithdrawEarlierFinal_whenLaterReportCombinesRetractionAndReplacement() throws Exception {
        reported(from(500, 1, "2.4", "F", false), from(501, 2, "2.4", "W", false), from(501, 3, "3.1", "F", false));
        when(reports.reports(Set.of("500", "501"))).thenReturn(Map.of(
                "500", ResultVersions.SentTime.of(LocalDateTime.of(2026, 2, 3, 9, 0)),
                "501", ResultVersions.SentTime.of(LocalDateTime.of(2026, 2, 5, 9, 0))));

        assertThat(reasons(false)).containsExactly(
                Arrays.asList("1", null, "replaced", "a later report has \"3.1 ratio\" for the same time", "2.4"),
                Arrays.asList("3", "3.1", null, null, null));
        assertThat(reasons(true)).containsExactly(Arrays.asList("3", "3.1", null, null, null));
    }

    @Test
    void shouldAcceptReissuedFinalWithSameValue_afterWithdrawal() throws Exception {
        reported(from(500, 1, "2.4", "F", false), from(501, 2, "2.4", "W", false), from(502, 3, "2.4", "F", false));
        when(reports.reports(Set.of("500", "501", "502"))).thenReturn(Map.of(
                "500", ResultVersions.SentTime.of(LocalDateTime.of(2026, 2, 3, 9, 0)),
                "501", ResultVersions.SentTime.of(LocalDateTime.of(2026, 2, 5, 9, 0)),
                "502", ResultVersions.SentTime.of(LocalDateTime.of(2026, 2, 7, 9, 0))));

        assertThat(reasons(false)).containsExactly(
                Arrays.asList("1", null, "withdrawn", "the laboratory later marked it as \"wrong\"", "2.4"),
                Arrays.asList("3", "2.4", null, null, null));
        assertThat(reasons(true)).containsExactly(
                Arrays.asList("3", "2.4", null, "another result of that day does not count, because the laboratory later marked it as \"wrong\"", null));
    }

    @Test
    void shouldKeepValidFinal_whenUnobtainableRowAppearsInSameReport() throws Exception {
        reported(from(500, 1, "2.4", "F", false), from(500, 2, "clotted", "X", false));
        assertThat(reasons(false)).containsExactly(Arrays.asList("1", "2.4", null, null, null));
        assertThat(reasons(true)).containsExactly(Arrays.asList("1", "2.4", null, null, null));
    }

    @Test
    void shouldAskForTheReason_whereAPackageShowsWhatWasReported() {
        assertThat(results.explained(Map.of())).isEqualTo(Map.of("reported", "reason"));
    }

    @Test
    void shouldGiveNoResult_withoutPrivilege() throws Exception {
        fixture.deny("_lab", "r");
        assertThat(results.execute(fixture.reading(), INR)).isEqualTo(new OperationResult(OperationResult.State.DENIED, List.of(), null));
        verifyNoInteractions(reports, measurements);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            ">=90|true", "<=0.5|true", "< 0.5|true", "> 100|true", "-2.1|true", "+1.5|true", ".5|true", "-.5|true", "<0.1|true",
            ">=|false", "5.|false", "see note|false", "1e3|false"})
    void shouldAcceptExtendedNumericFormats_whenNumericFilterIsEnabled(String value, boolean accepted) throws Exception {
        reported(report(1, "2026-02-01T08:30", value, false));

        var rows = read(INR);

        assertThat(rows).singleElement().satisfies(row -> {
            if (accepted) {
                assertThat(row).containsEntry("value", value).doesNotContainKey("issue");
            } else {
                assertThat(row).containsEntry("issue", "value").doesNotContainKey("value");
            }
        });
    }

    @Test
    void shouldParseFiledObservationTimesAsWallClock_withoutTimezoneShift() throws Exception {
        filed(1, "FAKE-HbA1c", "0.07", "lab_no", "88", "datetime", "2026-03-08 02:30:00");
        filed(2, "FAKE-HbA1c", "0.08", "lab_no", "89", "datetime", "2026-01-05 07:30");
        filed(3, "FAKE-HbA1c", "0.09", "lab_no", "90", "datetime", "2026-01-06 07");
        filed(4, "FAKE-HbA1c", "0.10", "lab_no", "91", "datetime", "2026-01-07");
        filed(5, "FAKE-HbA1c", "0.11", "lab_no", "92", "datetime", "2026-02-29");
        var sqlTimestampReading = new Measurement();
        ReflectionTestUtils.setField(sqlTimestampReading, "id", 6);
        sqlTimestampReading.setType("FAKE-HbA1c");
        sqlTimestampReading.setDataField("0.12");
        sqlTimestampReading.setDateObserved(Timestamp.valueOf("2026-03-08 02:30:00"));
        readings.add(sqlTimestampReading);
        var labNo = new MeasurementsExt(6);
        labNo.setKeyVal("lab_no");
        labNo.setVal("93");
        extensions.add(labNo);

        var rows = read(Map.of("codes", List.of("FAKE-HbA1c"), "origin", "measurements"));

        var byId = new HashMap<Object, Map<String, Object>>();
        rows.forEach(row -> byId.put(row.get("id"), row));
        assertThat(byId.get("1")).containsEntry("date", LocalDate.of(2026, 3, 8)).containsEntry("value", "0.07");
        assertThat(byId.get("2")).containsEntry("date", LocalDate.of(2026, 1, 5)).containsEntry("value", "0.08");
        assertThat(byId.get("3")).containsEntry("date", LocalDate.of(2026, 1, 6)).containsEntry("value", "0.09");
        assertThat(byId.get("4")).containsEntry("date", LocalDate.of(2026, 1, 7)).containsEntry("value", "0.10");
        assertThat(byId.get("5")).containsEntry("issue", "date").doesNotContainKeys("date", "value");
        assertThat(byId.get("6")).containsEntry("date", LocalDate.of(2026, 3, 8)).containsEntry("value", "0.12");
    }

    @Test
    void shouldUseContextZone_whenComparingOffsetLessReportsAcrossDst() throws Exception {
        reported(from(500, 1, "2.4", "F", false), from(501, 2, "2.4", "W", false));
        when(reports.reports(Set.of("500", "501"))).thenReturn(Map.of(
                "500", ResultVersions.SentTime.of(LocalDateTime.of(2026, 11, 1, 1, 50)),
                "501", ResultVersions.SentTime.of(LocalDateTime.of(2026, 11, 1, 1, 10))));

        var toronto = new OperationContext(fixture.user, "example", OperationFixture.PATIENT, null, OperationFixture.TODAY,
                ZoneId.of("America/Toronto"), null, null);
        var utc = new OperationContext(fixture.user, "example", OperationFixture.PATIENT, null, OperationFixture.TODAY,
                ZoneId.of("UTC"), null, null);
        var input = Map.<String, Object>of("codes", List.of("INR"), "origin", "reports");

        // In America/Toronto, 01:10 and 01:50 fall inside the DST fall-back overlap hour, so order is unclear.
        assertThat(results.execute(toronto, input).rows()).singleElement().satisfies(row -> assertThat(row).containsEntry("issue", "unclear"));
        // In UTC (no DST), 01:10 strictly precedes 01:50, so the 01:50 final supersedes the earlier 01:10 withdrawal.
        assertThat(results.execute(utc, input).rows()).singleElement().satisfies(row -> assertThat(row).containsEntry("value", "2.4").doesNotContainKey("issue"));
    }
}
