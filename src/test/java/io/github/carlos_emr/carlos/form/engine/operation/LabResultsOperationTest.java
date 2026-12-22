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

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.dao.MeasurementDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementsExtDao;
import io.github.carlos_emr.carlos.commn.model.Measurement;
import io.github.carlos_emr.carlos.commn.model.MeasurementsExt;
import io.github.carlos_emr.carlos.form.engine.operation.ReportedLabResults.Reported;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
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
        return result.rows();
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
            "P, none", "Preliminary, none", "I, none", "Pending, none", "R, none", "Entered - Not Verified, none", "S, none", "Partial, none", "X, none", "DNS, none", "D, none",
            "W, none", "A, unknown", "N, unknown", "FAKE, unknown"})
    void shouldNameStatus_andGiveNoValueForAnUnknownOne(String stored, String status) throws Exception {
        reported(withStatus(1, "2026-02-01T08:30", "2.4", stored));
        filed(1, "FAKE-HbA1c", "0.07", "lab_no", "88", "olis_status", stored);
        for (var input : List.of(INR, Map.<String, Object>of("codes", List.of("FAKE-HbA1c"), "origin", "measurements"))) {
            var rows = read(input).stream().filter(row -> input != INR || "reports".equals(row.get("origin"))).toList();
            if (status == null) {
                assertThat(rows).isEmpty();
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
    void shouldAskToLookUp_whenACorrectionDiffersFromTheResult() throws Exception {
        reported(withStatus(1, "2026-02-01T08:30", "2.4", "F"), withStatus(2, "2026-02-01T08:30", "4.2", "C"), withStatus(3, "2026-02-02T08:30", "2.4", "F"),
                withStatus(4, "2026-02-02T08:30", "2.6", "P"));
        assertThat(column(read(INR), "issue")).containsExactly("several", "null");
        assertThat(column(read(INR), "value")).containsExactly("null", "2.4");
    }

    @Test
    void shouldGiveNoResult_withoutPrivilege() throws Exception {
        fixture.deny("_lab", "r");
        assertThat(results.execute(fixture.reading(), INR)).isEqualTo(new OperationResult(OperationResult.State.DENIED, List.of(), null));
        verifyNoInteractions(reports, measurements);
    }
}
