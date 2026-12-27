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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anySet;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.dao.MeasurementDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementsExtDao;
import io.github.carlos_emr.carlos.commn.model.Measurement;
import io.github.carlos_emr.carlos.commn.model.MeasurementsExt;
import io.github.carlos_emr.carlos.form.engine.operation.ReportedLabResults.Reported;
import io.github.carlos_emr.carlos.managers.MeasurementManager;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * The same results in the chart, read by the three operations that give results of a laboratory. A form must not hear one thing
 * from one of them and something else from another.
 */
@Tag("unit")
@DisplayName("COR-199: every operation tells the same about the results of a laboratory")
class LaboratoryAnswersTest {
    private static final String TYPE = "K";
    private static final Map<String, Object> READ = Map.of("types", List.of(TYPE), "instructions", List.of("in mmol/L"));

    private final OperationFixture fixture = new OperationFixture();
    private final MeasurementManager manager = mock(MeasurementManager.class);
    private final MeasurementDao measurements = mock(MeasurementDao.class);
    private final MeasurementsExtDao details = mock(MeasurementsExtDao.class);
    private final ReportedLabResults reports = mock(ReportedLabResults.class);
    private final FormOperation latest = new MeasurementLatestOperation(fixture.security, manager, details, reports);
    private final FormOperation history = new MeasurementHistoryOperation(fixture.security, manager, details, reports);
    private final FormOperation results = new LabResultsOperation(fixture.security, reports, measurements, details);

    /** One result of 3 February. {@code sent} is the day of its report, {@code hour} the one of the test. A dash is an unknown day or hour. */
    private record Laboratory(String status, String value, String report, String sent, String hour, String code) {
        static Laboratory of(String written) {
            var parts = written.split(" ");
            return new Laboratory(parts[0].equals("none") ? " " : parts[0], parts[1], parts[2], parts[3], parts.length > 4 ? parts[4] : "08", parts.length > 5 ? parts[5] : "FAKE-K");
        }

        String time() {
            return hour.equals("-") ? "unknown" : "2026-02-03 " + hour + ":00:00";
        }
    }

    private void chart(List<Laboratory> rows) {
        var filed = new ArrayList<Measurement>();
        var beside = new ArrayList<MeasurementsExt>();
        var reported = new ArrayList<Reported>();
        var sent = new HashMap<String, ResultVersions.SentTime>();
        for (var row : rows) {
            int id = filed.size() + 1;
            var reading = new Measurement(id);
            reading.setType(TYPE);
            reading.setDataField(row.value());
            reading.setMeasuringInstruction("in mmol/L");
            reading.setDateObserved(Timestamp.valueOf(row.hour().equals("-") ? "2026-02-0" + id + " 09:31:00" : row.time()));
            reading.setCreateDate(Row.stored(LocalDate.of(2026, 2, 10)));
            filed.add(reading);
            Map.of("lab_no", row.report(), "olis_status", row.status(), "unit", "mmol/L", "datetime", row.time(), "identifier", row.code()).forEach((name, text) -> {
                var detail = new MeasurementsExt(id);
                detail.setKeyVal(name);
                detail.setVal(text);
                beside.add(detail);
            });
            reported.add(new Reported(Integer.toString(id), row.code(), row.hour().equals("-") ? null : Timestamp.valueOf(row.time()).toLocalDateTime(), row.value(), "mmol/L", null, null,
                    row.status(), row.report(), false));
            if (!row.sent().equals("-")) sent.put(row.report(), ResultVersions.SentTime.of(LocalDateTime.of(2026, 2, Integer.parseInt(row.sent()), 9, 30)));
        }
        when(manager.getMeasurementByType(any(), anyInt(), anyList())).thenReturn(filed);
        when(measurements.findByType(anyInt(), anyList())).thenReturn(filed);
        when(details.getMeasurementsExtListByMeasurementIdList(anyList())).thenReturn(beside);
        when(reports.read(anyInt(), anyCollection())).thenReturn(reported);
        when(reports.messages(anySet())).thenReturn(sent);
        when(reports.reports(anySet())).thenReturn(sent);
    }

    /** By identifier, what a form can use of each result: its value, or else why there is none. */
    private Map<String, String> answers(FormOperation operation, Map<String, Object> input, String reason) throws Exception {
        var result = operation.execute(fixture.reading(), input);
        assertThat(result.state()).isEqualTo(OperationResult.State.OK);
        return result.rows().stream().collect(Collectors.toMap(row -> (String) row.get("id"), row -> row.containsKey("value") ? "= " + row.get("value") : Objects.toString(said(row.get(reason))), (one, _) -> one, TreeMap::new));
    }

    /** @return what the history tells of each result, by its identifier */
    private Map<String, String> requireOneAnswer(String name, List<Laboratory> order, String counting) throws Exception {
        chart(order);
        var listed = answers(history, READ, "remark");
        var filed = answers(results, Map.of("codes", List.of(TYPE), "origin", "measurements"), "reason");
        var sent = answers(results, Map.of("codes", List.of(TYPE), "origin", "reports"), "reason");

        assertThat(sent).as(name + ", the report and the chart").isEqualTo(filed);
        assertThat(listed.values().stream().filter(one -> one.startsWith("= ")).map(one -> one.substring(2)).distinct().sorted().collect(Collectors.joining(" "))).as(name).isEqualTo(Objects.toString(counting, ""));
        // Only here a result that is not finished has a row, and a withdrawn one beside a result of the same test and time.
        filed.forEach((id, answer) -> assertThat(listed.get(id)).as(name + ", result " + id).contains(answer.equals("null") ? "has no readable date for it" : answer));
        // After a withdrawal, the one that is not finished counts.
        assertThat(listed.entrySet()).filteredOn(one -> !filed.containsKey(one.getKey()) && !(one.getValue().startsWith("= ") && order.get(Integer.parseInt(one.getKey()) - 1).status().equals("P")))
                .allSatisfy(one -> assertThat(one.getValue()).as(name).startsWith("This result is not offered, because "));
        return listed;
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "1: sent twice, the second time with one that was not obtainable|F 5.2 700 3, F 5.2 701 6, X clotted 701 6|5.2",
            "1: the same for a correction|F 5.0 699 2, C 5.2 700 3, C 5.2 701 6, X clotted 701 6|5.2",
            "the same, and a third one that is marked|F 5.1 700 3, F 5.3 701 6, C 5.4 702 9|5.4",
            "1: both in one report|F 5.2 700 3, X clotted 700 3|5.2",
            "5: not obtainable beside a result, in an unknown order|F 5.2 700 -, X clotted 700 -, F 5.2 701 6|5.2",
            "4: not obtainable in the morning, repeated in the afternoon|X clotted 700 3 08, F 2.6 701 4 14|2.6",
            "4: a result in the morning, not obtainable in the afternoon|F 2.6 700 3 08, X clotted 701 4 14|2.6",
            "6: preliminary arrives after the final one|F 3.4 700 3, P 2.9 701 2|3.4",
            "6: preliminary, then final|P 2.9 700 2, F 3.4 701 3|3.4",
            "6: preliminary after a correction|F 3.4 700 3, C 3.6 701 5, P 2.9 702 4|3.6",
            "m3: two tests of one report with the same value|F 5.1 700 3 08 FAST, F 5.1 700 3 08 RAND|5.1",
            "without a status, then corrected|none 4.1 700 3, C 3.1 701 6|3.1",
            "without a status, then wrong, then preliminary|none 4.1 700 3, W 4.1 701 6, P 4.1 702 9|4.1",
            "the same with another number|none 4.1 700 3, W 4.1 701 6, P 2.5 702 9|2.5",
            "final, then wrong, then preliminary|F 4.1 700 3, W 4.1 701 6, P 2.5 702 9|2.5",
            "final, then corrected|F 4.1 700 3, C 3.1 701 6|3.1",
            "corrected, then a late copy of the first one|F 4.1 700 3, C 3.1 701 6, F 4.1 702 9|3.1"})
    @DisplayName("should give the same values and the same reasons")
    void shouldGiveOneAnswer_whicheverOperationReads(String name, String written, String counting) throws Exception {
        var rows = Stream.of(written.split(", ")).map(Laboratory::of).toList();
        for (var order : List.of(rows, rows.reversed())) {
            requireOneAnswer(name, order, counting);
            assertThat(answers(latest, READ, "remark").values()).as(name).containsExactly("= " + counting);
        }
    }

    /** The latest reading can give one result only, so of two valid ones it gives none and names both. The last text is for the rows the other way round. */
    @ParameterizedTest
    @CsvSource(delimiter = '|', nullValues = "none", value = {
            "1: another value beside one that was not obtainable|F 5.2 700 3, F 5.3 701 6, X clotted 701 6|5.2 5.3"
                    + "|a report has \"5.2 mmol/L\" for the same time, and it is not clear which one counts. Also in the chart, but not offered: a result from 2026-02-03 (the laboratory marked it as \"not obtainable\")"
                    + "|a report has \"5.3 mmol/L\" for the same time, and it is not clear which one counts. Also in the chart, but not offered: a result from 2026-02-03 (the laboratory marked it as \"not obtainable\")",
            "two reports with other numbers, none marked as corrected|F 5.1 700 3, F 5.3 701 6|5.1 5.3"
                    + "|a report has \"5.1 mmol/L\" for the same time, and it is not clear which one counts"
                    + "|a report has \"5.3 mmol/L\" for the same time, and it is not clear which one counts",
            "2: corrected, corrected again and back|C 5.2 700 3, C 6.8 701 6, C 5.2 702 9|none"
                    + "|a report has \"6.8 mmol/L\" for the same time, marked as \"corrected\", and it is not clear which one counts"
                    + "|a report has \"6.8 mmol/L\" for the same time, marked as \"corrected\", and it is not clear which one counts",
            "2: final, corrected, corrected again and back|F 2.5 700 3, C 5.2 701 6, C 2.5 702 9, C 5.2 703 12|none"
                    + "|a report has \"2.5 mmol/L\" for the same time, marked as \"corrected\", and it is not clear which one counts"
                    + "|a report has \"5.2 mmol/L\" for the same time, marked as \"corrected\", and it is not clear which one counts",
            "m1: not obtainable twice, with a result between|X clotted 700 3, F 5.2 701 6, X clotted 702 9|none"
                    + "|the laboratory later marked it as \"not obtainable\""
                    + "|the laboratory later marked it as \"not obtainable\"",
            "m1: wrong twice, each time after a result|F 4.1 700 3, W cancelled 701 6, F 2.9 702 9, W cancelled 703 12|none"
                    + "|the laboratory later marked it as \"wrong\". Also in the chart, but not offered: 4.1 mmol/L from 2026-02-03 (the laboratory later marked it as \"wrong\")"
                    + "|the laboratory later marked it as \"wrong\". Also in the chart, but not offered: 2.9 mmol/L from 2026-02-03 (the laboratory later marked it as \"wrong\")",
            "m1: wrong twice with the value beside it|F 4.1 700 3, W 4.1 701 6, F 2.9 702 9, W 2.9 703 12|none"
                    + "|the laboratory later marked it as \"wrong\". Also in the chart, but not offered: 4.1 mmol/L from 2026-02-03 (the laboratory later marked it as \"wrong\")"
                    + "|the laboratory later marked it as \"wrong\". Also in the chart, but not offered: 2.9 mmol/L from 2026-02-03 (the laboratory later marked it as \"wrong\")",
            "m2: no time in the report, then corrected|F 6.8 700 3 -, C 4.1 702 6 -|none"
                    + "|the report that arrived on 2026-02-10 has no readable date for it. Also in the chart, but not offered: 6.8 mmol/L (the report that arrived on 2026-02-10 has no readable date for it)"
                    + "|the report that arrived on 2026-02-10 has no readable date for it. Also in the chart, but not offered: 4.1 mmol/L (the report that arrived on 2026-02-10 has no readable date for it)",
            "m2: no time in the report, then wrong|F 6.8 700 3 -, W 6.8 702 6 -|none"
                    + "|the report that arrived on 2026-02-10 has no readable date for it. Also in the chart, but not offered: a result (the laboratory marked it as \"wrong\")"
                    + "|the report that arrived on 2026-02-10 has no readable date for it. Also in the chart, but not offered: a result (the laboratory marked it as \"wrong\")",
            "m2: the same with a time|F 6.8 700 3, W 6.8 702 6|none"
                    + "|the laboratory later marked it as \"wrong\""
                    + "|the laboratory later marked it as \"wrong\"",
            "m3: two tests of one report|F 5.1 700 3 08 FAST, C 9.4 700 3 08 RAND|5.1 9.4"
                    + "|a report has \"5.1 mmol/L\" for the same time, and it is not clear which one counts"
                    + "|a report has \"9.4 mmol/L\" for the same time, marked as \"corrected\", and it is not clear which one counts",
            "m3: two tests of one report, both final|F 5.1 700 3 08 FAST, F 9.4 700 3 08 RAND|5.1 9.4"
                    + "|a report has \"5.1 mmol/L\" for the same time, and it is not clear which one counts"
                    + "|a report has \"9.4 mmol/L\" for the same time, and it is not clear which one counts",
            "two valid ones, and a preliminary one that arrived last|F 5.1 700 3, F 5.3 701 6, P 4.9 702 9|5.1 5.3"
                    + "|a report has \"5.1 mmol/L\" for the same time, and it is not clear which one counts"
                    + "|a report has \"5.3 mmol/L\" for the same time, and it is not clear which one counts",
            "without a status, then wrong|none 4.1 700 3, W 4.1 701 6|none"
                    + "|the laboratory later marked it as \"wrong\""
                    + "|the laboratory later marked it as \"wrong\"",
            "corrected, in an unknown order|F 4.1 700 3, C 3.1 701 -|none"
                    + "|a report has \"4.1 mmol/L\" for the same time, and it is not clear which one counts"
                    + "|a report has \"3.1 mmol/L\" for the same time, marked as \"corrected\", and it is not clear which one counts"})
    @DisplayName("should give the same reasons where no single value counts")
    void shouldGiveOneReason_whenNothingCanBeOffered(String name, String written, String counting, String reason, String reversed) throws Exception {
        var rows = Stream.of(written.split(", ")).map(Laboratory::of).toList();
        for (var order : List.of(rows, rows.reversed())) {
            var listed = requireOneAnswer(name, order, counting);

            assertThat(answers(latest, READ, "remark")).as(name).hasSize(1).allSatisfy((id, answer) -> {
                assertThat(answer).isEqualTo("This result is not offered, because " + (order == rows ? reason : reversed) + ".");
                assertThat(answer).as("the same reason in the history").startsWith(listed.get(id).startsWith("= ") ? "This result is not offered, because a report has " : listed.get(id));
            });
        }
    }

    /** The preliminary result is always the last one that was entered. It knows only one of the results between which nobody can choose. */
    @ParameterizedTest
    @CsvSource(delimiter = '|', nullValues = "none", value = {
            "F 4.1 700 -, W 4.1 701 6, P 2.5 702 9|1|another report marks it as \"wrong\", and it is not clear which one counts|none",
            "C 3.1 700 3, F 2.9 701 6, P 2.5 702 9|2|a report has \"3.1 mmol/L\" for the same time, marked as \"corrected\", and it is not clear which one counts|none",
            "F 4.1 700 3, F 5.3 701 6, P 2.5 702 9|2|a report has \"4.1 mmol/L\" for the same time, and it is not clear which one counts|none",
            "F 5.1 700 3 08 FAST, F 9.4 700 3 08 RAND, P 4.9 701 6 08 OTHER|2|a report has \"5.1 mmol/L\" for the same time, and it is not clear which one counts"
                    + "|4.9 mmol/L from 2026-02-03 (a report has the final result \"5.1 mmol/L\" for the same time)",
            "F 5.1 700 3 07, F 5.3 701 6 07, P 2.5 702 7 08, W 2.5 703 9 08|3|the laboratory later marked it as \"wrong\""
                    + "|5.3 mmol/L from 2026-02-03 (a report has \"5.1 mmol/L\" for the same time, and it is not clear which one counts),"
                    + " 5.1 mmol/L from 2026-02-03 (a report has \"5.3 mmol/L\" for the same time, and it is not clear which one counts)"})
    @DisplayName("should tell what is in doubt, and not only that a preliminary result has become final")
    void shouldTellWhatIsInDoubt_whenAPreliminaryResultCameLast(String written, String id, String reason, String others) throws Exception {
        chart(Stream.of(written.split(", ")).map(Laboratory::of).toList());

        var result = latest.execute(fixture.reading(), READ);

        assertThat(answers(latest, READ, "remark")).isEqualTo(Map.of(id, "This result is not offered, because " + reason + "." + (others == null ? "" : " Also in the chart, but not offered: " + others + ".")));
        assertThat(told(result)).contains(reason);
    }
}
