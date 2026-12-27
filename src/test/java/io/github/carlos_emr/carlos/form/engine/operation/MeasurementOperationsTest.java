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

import static io.github.carlos_emr.carlos.form.engine.operation.OperationFixture.assertRefused;
import static io.github.carlos_emr.carlos.form.engine.operation.OperationFixture.assertUnanswered;
import static io.github.carlos_emr.carlos.form.engine.operation.OperationFixture.said;
import static io.github.carlos_emr.carlos.form.engine.operation.OperationFixture.told;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anySet;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementDaoImpl.SearchCriteria;
import io.github.carlos_emr.carlos.commn.dao.MeasurementTypeDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementsExtDao;
import io.github.carlos_emr.carlos.commn.dao.ValidationsDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Measurement;
import io.github.carlos_emr.carlos.commn.model.MeasurementType;
import io.github.carlos_emr.carlos.commn.model.MeasurementsExt;
import io.github.carlos_emr.carlos.commn.model.Validations;
import io.github.carlos_emr.carlos.form.engine.operation.OperationResult.Remark;
import io.github.carlos_emr.carlos.managers.MeasurementManager;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

@Tag("unit")
@DisplayName("Measurement operations")
class MeasurementOperationsTest {
    private final OperationFixture fixture = new OperationFixture();
    private final MeasurementManager measurements = mock(MeasurementManager.class);
    private final MeasurementsExtDao details = mock(MeasurementsExtDao.class);
    private final ReportedLabResults reports = mock(ReportedLabResults.class);
    private final MeasurementTypeDao types = mock(MeasurementTypeDao.class);
    private final MeasurementDao readings = mock(MeasurementDao.class);
    private final ChartDetailLoader removed = mock(ChartDetailLoader.class);
    private final ValidationsDao rules = mock(ValidationsDao.class);
    private final Runnable refresh = mock(Runnable.class);
    private final DemographicDao patients = mock(DemographicDao.class);
    private final FormOperation latest = new MeasurementLatestOperation(fixture.security, measurements, details, reports);
    private final FormOperation history = new MeasurementHistoryOperation(fixture.security, measurements, details, reports);
    private final FormOperation lookup = new MeasurementTypeOperation(fixture.security, types, rules);
    private final FormOperation append = new MeasurementAppendOperation(fixture.security, measurements, readings, types, new MeasurementRules(types, rules, refresh), removed, patients);

    private static Measurement reading(int id, String type, String value, String instruction, String observed, String entered) {
        var reading = new Measurement(id);
        reading.setType(type);
        reading.setDataField(value);
        reading.setMeasuringInstruction(instruction);
        reading.setDateObserved(observed == null ? null : Row.stored(LocalDate.parse(observed)));
        reading.setCreateDate(Row.stored(LocalDate.parse(entered)));
        return reading;
    }

    private void chart(Measurement... readings) {
        when(measurements.getMeasurementByType(eq(fixture.user), eq(OperationFixture.PATIENT), anyList())).thenReturn(List.of(readings));
    }

    private static List<Object> values(OperationResult result) {
        assertThat(result.state()).isEqualTo(OperationResult.State.OK);
        return result.rows().stream().map(row -> row.get("value")).toList();
    }

    @Test
    void shouldGiveLatestReadingPerType_inOrderOfRequest() throws Exception {
        chart(reading(1, "WT", "80", "in kg", "2026-01-05", "2026-01-05"), reading(2, "WT", "81", "in kg", "2026-02-05", "2026-02-05"),
                reading(3, "HT", "170", "in cm", "2020-01-01", "2026-03-01"), reading(4, "WT", "82", "in kg", null, "2026-03-05"));
        when(details.getMeasurementsExtListByMeasurementIdList(List.of(1, 2, 3, 4))).thenReturn(List.of(detail(2, "unit", "kg")));

        var result = latest.execute(fixture.reading(), Map.of("types", List.of("HT", "WT", "BP"), "instructions", List.of("in cm", "any", "any"), "units", List.of("", "kg", "")));

        assertThat(result.rows()).containsExactly(
                Map.of("type", "HT", "value", "170", "reading", "170 in cm", "instruction", "in cm", "date", LocalDate.of(2020, 1, 1), "time", "00:00:00",
                        "entered", LocalDate.of(2026, 3, 1), "id", "3"),
                Map.of("type", "WT", "value", "81", "reading", "81 kg", "unit", "kg", "instruction", "in kg", "date", LocalDate.of(2026, 2, 5),
                        "time", "00:00:00", "entered", LocalDate.of(2026, 2, 5), "id", "2"));
    }

    @Test
    void shouldRespectDayInstructionAndEntry_whenLatestIsNarrowed() throws Exception {
        chart(reading(1, "WAIS", "90", "Waist cm", "2026-02-01", "2026-03-01"), reading(2, "WAIS", "36", "Waist inch", "2026-02-20", "2026-02-20"),
                reading(3, "WAIS", "91", "Waist cm", "2026-02-10", "2026-02-10"));
        var types = List.of("WAIS");
        var any = List.of("any");

        assertThat(values(latest.execute(fixture.reading(), Map.of("types", types, "instructions", any, "units", List.of(""))))).containsExactly("36");
        assertThat(values(latest.execute(fixture.reading(), Map.of("types", types, "instructions", List.of("unitless"))))).containsExactly("36");
        assertThat(values(latest.execute(fixture.reading(), Map.of("types", types, "instructions", List.of("Waist cm"))))).containsExactly("91");
        assertThat(values(latest.execute(fixture.reading(), Map.of("types", types, "instructions", List.of("Waist cm"), "by", "entered")))).containsExactly("90");
        assertThat(values(latest.execute(fixture.reading(), Map.of("types", types, "instructions", any, "units", List.of(""), "onOrBefore", LocalDate.of(2026, 2, 10))))).containsExactly("91");
        assertThat(values(latest.execute(fixture.reading(), Map.of("types", types, "instructions", any, "units", List.of(""), "onOrBefore", LocalDate.of(2026, 1, 31))))).isEmpty();
        assertThat(values(latest.execute(fixture.reading(), Map.of("types", types, "instructions", List.of("waist CM"))))).containsExactly("91");
        assertThat(values(latest.execute(fixture.reading(), Map.of("types", types, "instructions", List.of(" waist  CM. "))))).containsExactly("91");
    }

    /** Earlier programs filed the same measurement in other letters, and the database takes them for the same. */
    @Test
    void shouldFindAType_whateverItsLetters() throws Exception {
        chart(reading(1, "Wt", "80", "in kg", "2026-02-01", "2026-02-01"), reading(2, "wt ", "81", "in lbs", "2026-02-02", "2026-02-02"),
                reading(3, "HT", "170", "in cm", "2026-01-01", "2026-01-01"));
        var asked = Map.<String, Object>of("types", List.of("WT", "Ht"), "instructions", List.of("in kg", "in cm"));

        for (var operation : List.of(latest, history)) {
            var result = operation.execute(fixture.reading(), asked);
            assertThat(result.rows()).extracting(row -> row.get("type"), row -> row.get("value")).containsExactly(tuple("WT", "80"), tuple("Ht", "170"));
            assertThat(result.remarks()).isEmpty();
            assertThat(values(operation.execute(fixture.reading(), Map.of("types", List.of("WT", "Wt"), "instructions", List.of("in kg", "in kg"))))).as("asked for in both ways").containsExactly("80");
            assertRefused(() -> operation.execute(fixture.reading(), Map.of("types", List.of("WT"), "instructions", List.of("in stone"))),
                    "measurementOther", "WT", List.of(Remark.quoted("in kg"), Remark.quoted("in lbs")), Remark.quoted("in stone"));
        }
        var clinic = type(3, "Wt", "in kg", null);
        when(types.findAll()).thenReturn(List.of(clinic));
        when(types.findByType("WT")).thenReturn(List.of(clinic));
        when(measurements.addMeasurement(any(), any())).thenReturn(new Measurement(99));
        assertThat(lookup.execute(fixture.reading(), asked).rows()).extracting(row -> row.get("type"), row -> row.get("name")).containsExactly(tuple("WT", "FAKE Wt"));
        assertThat(save("WT", "in kg", "81").rows()).containsExactly(Map.of("id", "99"));
    }

    /** The chart has a weight, but not in the unit of the form: neither its number nor "no weight" may be shown. */
    @Test
    void shouldTellBothUnits_whenTheChartOnlyHasAnotherOne() throws Exception {
        chart(reading(1, "WT", "184", "in lbs", "2026-02-01", "2026-02-01"), reading(2, "WT", "13", "", "2026-01-01", "2026-01-01"),
                reading(3, "HT", "170", "in cm", "2026-01-01", "2026-01-01"));
        var told = List.<Object>of("WT", List.of(Remark.quoted("in lbs"), Remark.of("noUnit")), Remark.quoted("in kg"));

        for (var operation : List.of(latest, history)) {
            var both = operation.execute(fixture.reading(), Map.of("types", List.of("WT", "HT", "BP"), "instructions", List.of("in kg", "in cm", "sitting position")));
            assertThat(values(both)).containsExactly("170");
            assertThat(both.remarks()).containsExactly(new Remark("measurementOther", told));
            // Nothing else was asked for.
            assertRefused(() -> operation.execute(fixture.reading(), Map.of("types", List.of("WT"), "instructions", List.of("in kg"))), "measurementOther", told.toArray());
            assertThat(operation.execute(fixture.reading(), Map.of("types", List.of("BP"), "instructions", List.of("sitting position")))).returns(OperationResult.State.OK, OperationResult::state)
                    .returns(List.of(), OperationResult::rows).returns(List.of(), OperationResult::remarks);
            assertThat(values(operation.execute(fixture.reading(), Map.of("types", List.of("WT", "WT"), "instructions", List.of("in kg", "in lbs"))))).containsExactly("184");
        }
        assertThat(latest.execute(fixture.reading(), Map.of("types", List.of("HT"), "instructions", List.of("in cm"), "onOrBefore", LocalDate.of(2025, 1, 1))).remarks())
                .as("there was none on that day, in whatever unit").isEmpty();
    }

    @Test
    void shouldNameFiveTypes_whenTheChartHasManyInOtherUnits() throws Exception {
        var types = IntStream.rangeClosed(1, 7).mapToObj(number -> "FAKE" + number).toList();
        chart(types.stream().map(type -> reading(1, type, "1", "in lbs", "2026-02-01", "2026-02-01")).toArray(Measurement[]::new));

        assertThat(latest.execute(fixture.reading(), Map.of("types", types, "instructions", Collections.nCopies(7, "in kg"))).remarks())
                .extracting(Remark::key, remark -> remark.arguments().getFirst()).containsExactly(tuple("measurementOther", "FAKE1"), tuple("measurementOther", "FAKE2"),
                        tuple("measurementOther", "FAKE3"), tuple("measurementOther", "FAKE4"), tuple("measurementOther", "FAKE5"), tuple("measurementOtherMore", "2"));
    }

    /** A clinic with its own words for the unit keeps its readings on the form and can go on saving. */
    @ParameterizedTest
    @CsvSource({"WT, in kg, kg, Kg., 83.4", "HR, in bpm (nnn) Range:40-180, '', '', 72"})
    void shouldTakeOtherWordingsForTheSameUnit_whenThePackageListsThem(String type, String form, String listed, String clinic, String value) throws Exception {
        chart(reading(1, type, value, clinic, "2026-02-01", "2026-02-01"), reading(2, type, "999", "in lbs", "2026-03-01", "2026-03-01"));
        var wordings = List.of(Map.of("type", type.toLowerCase(Locale.ROOT), "instruction", listed));
        var asked = Map.<String, Object>of("types", List.of(type), "instructions", List.of(form), "wordings", wordings);
        for (var operation : List.of(latest, history)) assertThat(values(operation.execute(fixture.reading(), asked))).containsExactly(value);

        var pounds = type(3, type, "in lbs", null);
        var own = type(4, type, clinic, null);
        when(types.findAll()).thenReturn(List.of(pounds, own));
        assertThat(lookup.execute(fixture.reading(), asked).rows()).extracting(row -> row.get("name"), row -> row.get("instruction"))
                .containsExactly(tuple("FAKE " + type, clinic.isEmpty() ? null : clinic));

        when(types.findByType(type)).thenReturn(List.of(pounds, own));
        when(measurements.addMeasurement(any(), any())).thenReturn(new Measurement(99));
        var given = Map.<String, Object>of("type", type, "instruction", form, "value", value, "date", OperationFixture.TODAY);
        assertThatThrownBy(() -> fixture.write(append, given)).as("not listed").isInstanceOf(OperationFailure.class).hasMessage("measurementUnit");
        var listing = new HashMap<>(given);
        listing.put("wordings", wordings);
        // A definition of the package is for a clinic that has none of them.
        listing.put("definitions", List.of(Map.of("type", type, "instruction", form, "name", "FAKE", "rule", "FAKE")));
        assertThat(fixture.write(append, listing).rows()).containsExactly(Map.of("id", "99"));

        var stored = ArgumentCaptor.forClass(Measurement.class);
        verify(measurements).addMeasurement(any(), stored.capture());
        assertThat(stored.getValue().getMeasuringInstruction()).isEqualTo(clinic);
        verify(types).lockForMeasurementEntry(4);
        verify(types, never()).lockForAddition();
        // The words of the form come first when the clinic has both.
        var plain = type(5, type, form, null);
        when(types.findByType(type)).thenReturn(List.of(own, plain));
        fixture.write(append, listing);
        verify(types).lockForMeasurementEntry(5);
    }

    @ParameterizedTest
    @CsvSource(nullValues = "none", value = {"none, kg", "' ', kg", "WT, none", "WT, any", "WT, unitless"})
    void shouldRefuseWordings_thatDoNotNameAnInstruction(String type, String instruction) {
        var row = new HashMap<String, Object>();
        row.put("type", type);
        row.put("instruction", instruction);
        for (var operation : List.of(latest, history, lookup, append)) {
            assertThatThrownBy(() -> operation.checkFixed(Map.of("wordings", List.of(row)))).isInstanceOf(IllegalArgumentException.class).hasMessageStartingWith("wordings needs ");
        }
        assertThatThrownBy(() -> append.checkFixed(Map.of("wordings", List.of(Map.of("type", "WT", "instruction", "kg", "unit", "kg"))))).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void shouldBreakTies_byEntryThenIdentifier() throws Exception {
        chart(reading(5, "WT", "a", "", "2026-02-01", "2026-02-01"), reading(7, "WT", "b", "", "2026-02-01", "2026-02-01"),
                reading(6, "WT", "c", "", "2026-02-01", "2026-01-15"));

        assertThat(values(history.execute(fixture.reading(), Map.of("types", List.of("WT"), "instructions", List.of(""))))).containsExactly("b", "a", "c");
        assertThat(values(latest.execute(fixture.reading(), Map.of("types", List.of("WT"), "instructions", List.of(""))))).containsExactly("b");
    }

    @Test
    void shouldKeepNewestReadings_whenHistoryIsLimited() throws Exception {
        chart(reading(1, "HT", "50", "", "2025-01-01", "2025-01-01"), reading(2, "HT", "55", "", "2025-03-01", "2025-03-01"),
                reading(3, "HC", "38", "", "2025-02-01", "2025-02-01"), reading(4, "HT", "0", "", null, "2025-02-01"));
        var types = List.of("HT", "HC");
        var instructions = List.of("", "");

        var limited = history.execute(fixture.reading(), Map.of("types", types, "instructions", instructions, "limit", BigDecimal.TWO, "order", "oldest"));
        assertThat(values(limited)).containsExactly("38", "55");
        assertThat(limited.rows()).allMatch(row -> Boolean.TRUE.equals(row.get("more")));

        var complete = history.execute(fixture.reading(), Map.of("types", types, "instructions", instructions, "since", LocalDate.of(2025, 1, 1), "until", LocalDate.of(2025, 2, 1)));
        assertThat(values(complete)).containsExactly("38", "50");
        assertThat(complete.rows()).noneMatch(row -> row.containsKey("more"));
        assertThat(told(complete)).isEqualTo("1 reading without a date is not listed.");
        assertThatThrownBy(() -> history.execute(fixture.reading(), Map.of("types", types, "instructions", instructions, "limit", BigDecimal.valueOf(1001))))
                .isInstanceOf(OperationFailure.class);
    }

    @Test
    void shouldGiveNoData_whenReadIsDeniedOrFails() throws Exception {
        var input = Map.<String, Object>of("types", List.of("WT"), "instructions", List.of("in kg"));
        when(measurements.getMeasurementByType(any(), anyInt(), anyList())).thenThrow(new IllegalStateException("FAKE detail"));
        assertThat(latest.execute(fixture.reading(), input)).isEqualTo(new OperationResult(OperationResult.State.FAILED, List.of(), null));

        fixture.deny("_measurement", "r");
        assertThat(latest.execute(fixture.reading(), input).state()).isEqualTo(OperationResult.State.DENIED);
        assertThat(history.execute(fixture.reading(), input).state()).isEqualTo(OperationResult.State.DENIED);
        assertThat(lookup.execute(fixture.reading(), input).state()).isEqualTo(OperationResult.State.DENIED);
        verify(measurements, times(1)).getMeasurementByType(any(), anyInt(), anyList());
    }

    /** Instruction of each measurement that the clinic has, by its type. */
    private final Map<String, String> instructions = new HashMap<>();

    private MeasurementType type(int id, String type, String instruction, String rule) {
        instructions.put(type, instruction);
        var configured = new MeasurementType();
        ReflectionTestUtils.setField(configured, "id", id);
        configured.setType(type);
        configured.setTypeDisplayName("FAKE " + type);
        configured.setMeasuringInstruction(instruction);
        configured.setValidation(rule);
        when(types.findByType(type)).thenReturn(List.of(configured));
        when(types.findByTypeAndMeasuringInstruction(type, instruction)).thenReturn(List.of(configured));
        return configured;
    }

    private Validations rule(int id, String name, String pattern, Double least, Double most, Integer longest, Boolean numeric, Boolean date) {
        var rule = new Validations();
        rule.setId(id);
        rule.setName(name);
        rule.setRegularExp(pattern);
        rule.setMinValue(least);
        rule.setMaxValue(most);
        rule.setMaxLength(longest);
        rule.setNumeric(numeric);
        rule.setDate(date);
        when(rules.find(Integer.valueOf(id))).thenReturn(rule);
        return rule;
    }

    /** The rules are the ones that a new installation has, except for the last two. */
    private void clinicRules() {
        rule(4, "Numeric Value: 0 to 100", null, 0d, 100d, null, true, null);
        rule(6, "Blood Pressure", "[0-9]{2,3}/{1}[0-9]{2,3}", null, null, null, null, null);
        rule(8, "Integer: 1 to 5", null, 1d, 5d, 1, null, null);
        rule(11, "No Validations", null, 0d, 0d, 0, false, false);
        rule(12, "Yes/No/X", "YES|yes|Yes|Y|NO|no|No|N|X|x", 0d, 0d, 0, false, false);
        rule(13, "Date", null, null, null, null, null, true);
        rule(14, "Numeric Value greater than or equal to 0", null, 0d, 0d, 0, true, false);
        rule(15, "Not more than 10000", null, null, 10000d, null, true, null);
        rule(16, null, "[0-9]*", null, null, null, null, null).setMinLength(5);
    }

    private OperationResult save(String type, String value) throws Exception {
        return save(type, instructions.getOrDefault(type, ""), value);
    }

    private OperationResult save(String type, String instruction, String value) throws Exception {
        return fixture.write(append, Map.of("type", type, "instruction", instruction, "value", value, "date", OperationFixture.TODAY));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', nullValues = "none", value = {
            "WT|4|0|none", "WT|4|100|none", "WT|4|100.0001|measurementRange", "WT|4|-1|measurementRange", "WT|4|1e1|measurementNumber", "WT|4|eighty|measurementNumber",
            "WT|4|0x1p3|measurementNumber", "PAIN|8|5|none", "PAIN|8|6|measurementRange", "PAIN|8|2.5|measurementLong", "PAIN|8|x|measurementNumber",
            "BP|6|120/80|none", "BP|6|80/120|measurementPressure", "BP|6|301/80|measurementPressure", "BP|6|120|measurementPressure", "BP|6|120/80/70|measurementPressure",
            "BP|11|120/80|none", "BP|11|high|measurementPressure", "FTE|12|yes|none", "FTE|12|maybe|measurementNamedPattern", "FTE|12|yes no|measurementNamedPattern",
            "LMP|13|2026-02-28|none", "LMP|13|2026-02-30|measurementDay", "LMP|13|28/02/2026|measurementDay",
            "UO|14|0|none", "UO|14|2500|none", "UO|14|-5|measurementLeast",
            "STEP|15|10000|none", "STEP|15|10000.5|measurementMost", "ZIP|16|12345|none", "ZIP|16|1234x|measurementPattern", "ZIP|16|1234|measurementShort",
            "NOTE|11|anything at all|none", "NOTE||anything at all|none"})
    void shouldAcceptOnlyValues_thatRuleOfClinicAllows(String type, String rule, String value, String refusal) throws Exception {
        clinicRules();
        type(1, type, "as told", rule);

        when(measurements.addMeasurement(any(), any())).thenReturn(new Measurement(99));
        if (refusal == null) {
            assertThat(save(type, value).rows()).containsExactly(Map.of("id", "99"));
        } else {
            assertThatThrownBy(() -> save(type, value)).hasMessage(refusal).isInstanceOfSatisfying(OperationFailure.class,
                    failure -> assertThat(failure.reason().arguments().stream().map(String.class::cast)).startsWith("FAKE " + type).doesNotContain(value));
            verify(measurements, never()).addMeasurement(any(), any());
        }
    }

    @ParameterizedTest
    @CsvSource({"WT,in kg,81.5,after breakfast", "PEFR,litres per minute,410,"})
    void shouldStoreConfiguredReading_forUnrelatedUses(String type, String instruction, String value, String comment) throws Exception {
        var configured = type(3, type, instruction, null);
        when(measurements.addMeasurement(any(), any())).thenReturn(new Measurement(12));
        var input = new HashMap<String, Object>(Map.of("type", type, "instruction", instruction, "value", value, "date", LocalDate.of(2026, 3, 1)));
        input.put("comments", comment);

        assertThat(fixture.write(append, input).rows()).containsExactly(Map.of("id", "12"));

        var stored = ArgumentCaptor.forClass(Measurement.class);
        var order = inOrder(types, measurements);
        order.verify(types).lockForMeasurementEntry(configured.getId());
        order.verify(measurements).addMeasurement(eq(fixture.user), stored.capture());
        var reading = stored.getValue();
        assertThat(List.of(reading.getType(), reading.getMeasuringInstruction(), reading.getDataField(), reading.getComments(), reading.getProviderNo()))
                .containsExactly(type, instruction, value, comment == null ? "" : comment, OperationFixture.USER);
        assertThat(reading.getDemographicId()).isEqualTo(OperationFixture.PATIENT);
        assertThat(reading.getAppointmentNo()).isEqualTo(55);
        assertThat(Row.day(reading.getDateObserved())).isEqualTo(LocalDate.of(2026, 3, 1));
    }

    @Test
    void shouldRefuseComment_whichIsLongerThanItsColumn() {
        type(3, "WT", "in kg", null);
        assertRefused(() -> fixture.write(append, Map.of("type", "WT", "instruction", "in kg", "value", "7.5", "date", OperationFixture.TODAY, "comments", "x".repeat(256))),
                "measurementComment", 255);
        verifyNoInteractions(measurements);
    }

    @ParameterizedTest
    @CsvSource(nullValues = "none", value = {"2026-03-09, none", "2026-03-10, measurementFuture", "2027-03-09, measurementFuture", "2025-06-01, none", "2025-05-31, measurementBeforeBirth",
            "1899-12-31, measurementDate"})
    void shouldAcceptADay_onlyFromTheBirthUntilToday(LocalDate day, String refusal) throws Exception {
        type(3, "WT", "in kg", null);
        when(measurements.addMeasurement(any(), any())).thenReturn(new Measurement(99));
        var patient = new Demographic();
        patient.setYearOfBirth("2025");
        patient.setMonthOfBirth("06");
        patient.setDateOfBirth("01");
        when(patients.getDemographicById(OperationFixture.PATIENT)).thenReturn(patient);
        var input = Map.<String, Object>of("type", "WT", "instruction", "in kg", "value", "7.5", "date", day);

        if (refusal == null) {
            assertThat(fixture.write(append, input).rows()).hasSize(1);
        } else {
            assertRefused(() -> fixture.write(append, input), refusal, refusal.equals("measurementDate") ? new Object[0] : new Object[] {"FAKE WT"});
            verify(measurements, never()).addMeasurement(any(), any());
        }
        // Only a complete date of birth can be compared.
        patient.setDateOfBirth("");
        if (day.getYear() == 2025) assertThat(fixture.write(append, input).rows()).hasSize(1);
    }

    @Test
    void shouldRefuseAmbiguousOrUnknownTypes_insteadOfGuessing() {
        var first = type(3, "WAIS", "in cm", "4");
        var second = type(4, "WAIS", "in cm", "8");
        when(types.findByType("WAIS")).thenReturn(List.of(first, second));

        assertRefused(() -> save("WAIS", "90"), "measurementTwice", "WAIS");
        assertRefused(() -> save("NONE", "90"), "measurementUnknown", "NONE");
        type(5, "WT", "in kg", "77");
        assertRefused(() -> save("WT", "90"), "measurementRule", "WT");
        verifyNoInteractions(measurements);
    }

    /** The unit of a value is only in the instruction. */
    @ParameterizedTest
    @CsvSource(delimiter = '|', nullValues = "none", value = {
            "WT|in lbs|in kg|in lbs|in kg", "WT|in lbs|''|in lbs|none", "WT|in lbs|none|in lbs|none", "WT|in lbs|any|in lbs|any",
            "TEMP|none|in Celsius|none|in Celsius"})
    void shouldRefuseReading_whenTheClinicMeasuresInAnotherUnit(String type, String clinic, String form, String has, String gives) {
        type(3, type, clinic == null ? "" : clinic, null);
        var input = new HashMap<String, Object>(Map.of("type", type, "value", "83.4", "date", OperationFixture.TODAY));
        input.put("instruction", form);

        var none = Remark.of("noUnit");
        assertRefused(() -> fixture.write(append, input), "measurementUnit", "FAKE " + type + " (" + type + ")", List.of(has == null ? none : Remark.quoted(has)), gives == null ? none : Remark.quoted(gives));
        assertThatThrownBy(() -> repeat(input)).as("also when the form only repeats it").isInstanceOf(OperationFailure.class);
        input.remove("instruction");
        assertUnanswered(() -> fixture.write(append, input), "instruction");
        verifyNoInteractions(measurements);
    }

    @Test
    void shouldTakeOnlyTheNamedInstruction_whenTheClinicHasSeveral() throws Exception {
        var pounds = type(3, "WT", "in lbs", null);
        var plain = type(4, "WT", "", null);
        var kilograms = type(5, "WT", "In kg", null);
        when(types.findByType("WT")).thenReturn(List.of(pounds, plain, kilograms));
        when(measurements.addMeasurement(any(), any())).thenReturn(new Measurement(99));

        save("WT", "in kg", "83.4");
        save("WT", "", "83.4");
        assertRefused(() -> save("WT", "in stone", "13"), "measurementUnit", "FAKE WT (WT)", List.of(Remark.quoted("In kg"), Remark.quoted("in lbs"), Remark.of("noUnit")), Remark.quoted("in stone"));

        var stored = ArgumentCaptor.forClass(Measurement.class);
        verify(measurements, times(2)).addMeasurement(any(), stored.capture());
        assertThat(stored.getAllValues()).extracting(Measurement::getMeasuringInstruction).containsExactly("In kg", "");
        verify(types).lockForMeasurementEntry(5);
        verify(types).lockForMeasurementEntry(4);
    }

    @Test
    void shouldAskForTheInstructionBesideTheValue_unlessThePackageSettlesTheUnit() {
        for (var operation : List.of(latest, history)) {
            // A list lets the clinician choose one of several readings, so what is said about one stands beside it.
            var always = operation == history ? Map.of("reading", "remark") : Map.<String, String>of();
            var open = new HashMap<>(always);
            open.put("value", "reading");
            assertThat(operation.explained(Map.of("types", List.of("WT"), "instructions", List.of("in kg")))).isEqualTo(always);
            assertThat(operation.explained(Map.of("types", List.of("BLDT"), "instructions", List.of("unitless")))).isEqualTo(always);
            assertThat(operation.explained(Map.of("types", List.of("WT", "HT"), "instructions", List.of("in kg", "any"), "units", List.of("", "")))).isEqualTo(open);
            assertThat(operation.explained(Map.of())).as("calculated").isEqualTo(open);
            var inUnits = Map.<String, Object>of("types", List.of("WT", "HT"), "instructions", List.of("in kg", "any"), "units", List.of("", "cm"));
            assertThat(operation.explained(inUnits)).isEqualTo(always);
            assertThat(operation.reasons(inUnits)).isEqualTo(Map.of("value", "otherUnit"));
            assertThat(operation.reasons(Map.of("types", List.of("WT"), "instructions", List.of("in kg")))).isEmpty();
        }
        assertThat(lookup.explained(Map.of("instructions", List.of("any")))).isEqualTo(Map.of("least", "instruction", "most", "instruction"));
        for (var operation : List.of(latest, history, lookup)) {
            assertThatThrownBy(() -> operation.checkFixed(Map.of("types", List.of("WT", "HT"), "instructions", List.of("in kg")))).isInstanceOf(IllegalArgumentException.class)
                    .hasMessage("instructions needs one entry for each of the types");
        }
    }

    /** A page can only take over a {@code value}, and there is none. */
    @Test
    @DisplayName("COR-194: should show a reading in another unit without a value")
    void shouldHoldBackTheNumber_whenTheReadingNamesAnotherUnit() throws Exception {
        chart(reading(1, "WT", "154", "in lbs", "2026-02-03", "2026-02-03"), reading(2, "WT", "70", "in kg", "2026-02-02", "2026-02-02"),
                reading(3, "WT", "71", "without shoes", "2026-02-01", "2026-02-01"), reading(4, "WT", "72", "", "2026-01-31", "2026-01-31"),
                reading(5, "HT", "67", "in inches", "2026-02-03", "2026-02-03"), reading(6, "TEMP", "98.6", "in F", "2026-02-03", "2026-02-03"));
        var weight = Map.<String, Object>of("types", List.of("WT"), "instructions", List.of("any"), "units", List.of("kg"));

        assertThat(history.execute(fixture.reading(), weight).rows()).extracting(row -> row.get("value"), row -> row.get("otherUnit"), row -> row.get("reading"))
                .containsExactly(tuple(null, "lbs", "154 in lbs"), tuple("70", null, "70 in kg"), tuple("71", null, "71 without shoes"), tuple("72", null, "72"));

        var all = Map.<String, Object>of("types", List.of("WT", "HT", "TEMP"), "instructions", List.of("any", "any", "any"), "units", List.of("kg", "cm", ""));
        var newest = latest.execute(fixture.reading(), all);
        assertThat(values(newest)).containsExactly(null, null, "98.6");
        assertThat(newest.remarks()).containsExactly(Remark.of("measurementOtherUnit", "WT", "lbs", "kg"), Remark.of("measurementOtherUnit", "HT", "inches", "cm"));
    }

    @Test
    @DisplayName("COR-194: should hold back a result whose laboratory names another unit")
    void shouldHoldBackTheNumber_whenTheLaboratoryNamesAnotherUnit() throws Exception {
        chart(reading(1, "SCR", "1.1", "", "2026-02-03", "2026-02-03"), reading(2, "SCR", "97", "", "2026-02-02", "2026-02-02"));
        when(details.getMeasurementsExtListByMeasurementIdList(List.of(1, 2))).thenReturn(List.of(detail(1, "unit", "mg/dL"), detail(2, "unit", "umol/L")));

        assertThat(history.execute(fixture.reading(), Map.of("types", List.of("SCR"), "instructions", List.of("any"), "units", List.of("umol/L"))).rows())
                .extracting(row -> row.get("value"), row -> row.get("otherUnit"), row -> row.get("reading"))
                .containsExactly(tuple(null, "mg/dL", "1.1 mg/dL"), tuple("97", null, "97 umol/L"));
    }

    @Test
    void shouldHoldBackTheNumber_whenParenthesizedInOrSpacedSlashNamesAnotherUnit() throws Exception {
        chart(reading(1, "HT", "67", "Height (in)", "2026-02-03", "2026-02-03"),
                reading(2, "BG", "126", "in mg / dL", "2026-02-03", "2026-02-03"),
                reading(3, "SCR", "1.1", "", "2026-02-03", "2026-02-03"));
        when(details.getMeasurementsExtListByMeasurementIdList(List.of(1, 2, 3))).thenReturn(List.of(detail(3, "unit", "mg / dL")));

        var result = latest.execute(fixture.reading(), Map.of("types", List.of("HT", "BG", "SCR"),
                "instructions", List.of("any", "any", "any"), "units", List.of("cm", "mmol/L", "umol/L")));
        assertThat(result.rows()).extracting(row -> row.get("type"), row -> row.get("value"), row -> row.get("otherUnit"))
                .containsExactly(tuple("HT", null, "in"), tuple("BG", null, "mg / dL"), tuple("SCR", null, "mg / dL"));
        assertThat(result.remarks()).containsExactly(
                Remark.of("measurementOtherUnit", "HT", "in", "cm"),
                Remark.of("measurementOtherUnit", "BG", "mg / dL", "mmol/L"),
                Remark.of("measurementOtherUnit", "SCR", "mg / dL", "umol/L"));
    }

    @Test
    @DisplayName("COR-194: should ask for the unit of the question when any instruction is read")
    void shouldAskForTheUnitOfTheQuestion_whenAnyInstructionIsRead() {
        var asked = List.of("WT", "BP");
        for (var operation : List.of(latest, history)) {
            operation.checkFixed(Map.of("types", asked, "instructions", List.of("any", "any"), "units", List.of("kg", "")));
            assertThatThrownBy(() -> operation.checkFixed(Map.of("types", asked, "instructions", List.of("in kg", "any")))).isInstanceOf(IllegalArgumentException.class)
                    .hasMessage("units has to give the unit of the question for each of the types, because one is read with \"any\"");
            assertThatThrownBy(() -> operation.checkFixed(Map.of("types", asked, "instructions", List.of("any", "any"), "units", List.of("kg"))))
                    .hasMessage("units needs one entry for each of the types");
            assertThatThrownBy(() -> operation.checkFixed(Map.of("types", asked, "instructions", List.of("any", "any"), "units", List.of("in kg", ""))))
                    .hasMessage("units has \"in kg\", which CARLOS cannot compare. An empty text leaves it open");
        }
    }

    /** The driver gives a zero date as this one. */
    @ParameterizedTest
    @CsvSource({"newest, '2 1 4 3'", "oldest, '1 2 3 4'"})
    @DisplayName("should list readings without a date at the end, whatever the order")
    void shouldListReadingsLast_whenTheirDateIsNotRecorded(String order, String expected) throws Exception {
        var zero = reading(4, "WT", "9", "in kg", null, "2025-09-01");
        zero.setDateObserved(Timestamp.valueOf("0001-01-01 00:00:00"));
        chart(reading(1, "WT", "8", "in kg", "2025-06-01", "2025-06-01"), reading(2, "WT", "10", "in kg", "2025-12-01", "2025-12-01"),
                reading(3, "WT", "7", "in kg", null, "2025-08-01"), zero);
        var weight = Map.<String, Object>of("types", List.of("WT"), "instructions", List.of("in kg"));

        var listed = history.execute(fixture.reading(), with(weight, "order", order));

        assertThat(listed.rows()).extracting(row -> row.get("id")).containsExactly((Object[]) expected.split(" "));
        assertThat(listed.rows().subList(2, 4)).allSatisfy(row -> assertThat(row).doesNotContainKeys("date", "time").containsKeys("value", "entered"));
        assertThat(told(listed)).isNull();
        assertThat(told(history.execute(fixture.reading(), with(weight, "since", LocalDate.of(2025, 7, 1))))).isEqualTo("2 readings without a date are not listed.");
        var before = latest.execute(fixture.reading(), with(weight, "onOrBefore", LocalDate.of(2025, 11, 30)));
        assertThat(values(before)).containsExactly("8");
        assertThat(told(before)).isEqualTo("2 readings without a date are not listed.");
        assertThat(told(latest.execute(fixture.reading(), weight))).isNull();
    }

    /** One of the clinic is only counted. The one of a laboratory has a row or is named, and is not counted once more. */
    @Test
    void shouldCountReadingsOfTheClinic_whenTheyHaveNoDateBeforeTheDay() throws Exception {
        var day = with(LDL, "onOrBefore", LocalDate.of(2026, 1, 31));
        laboratory("1 4.1 - - - -");
        assertThat(latest.execute(fixture.reading(), day)).satisfies(result -> {
            assertThat(result.rows()).isEmpty();
            assertThat(told(result)).isEqualTo("1 reading without a date is not listed.");
        });
        laboratory("1 4.1 - - - -", "2 3.9 2026-01-05T08:00 F 500 1", "9 6.8 - F 501 9");
        assertThat(told(latest.execute(fixture.reading(), day)))
                .isEqualTo("LDL 3.9 from 2026-01-05: Also in the chart, but not offered: 6.8 (the report that arrived on 2026-02-09 has no readable date for it). 1 reading without a date is not listed.");
        laboratory("2 3.9 2026-01-05T08:00 F 500 1", "9 6.8 - F 501 9");
        assertThat(told(latest.execute(fixture.reading(), day))).endsWith("has no readable date for it).");
    }

    private static Map<String, Object> with(Map<String, Object> input, String name, Object value) {
        var more = new HashMap<>(input);
        more.put(name, value);
        return more;
    }

    private static MeasurementsExt detail(int id, String name, String value) {
        var detail = new MeasurementsExt(id);
        detail.setKeyVal(name);
        detail.setVal(value);
        return detail;
    }

    /** @param results identifier, value, time, status, number of the report and the day in February on which it was sent. A dash stands for none */
    private void laboratory(String... results) {
        var stored = new ArrayList<MeasurementsExt>();
        var sent = new HashMap<String, ResultVersions.SentTime>();
        chart(Stream.of(results).map(result -> {
            var parts = result.split(" ");
            int id = Integer.parseInt(parts[0]);
            var reading = reading(id, "LDL", parts[1], "", null, "2026-02-0" + id);
            if (!parts[2].equals("-")) reading.setDateObserved(Timestamp.valueOf(LocalDateTime.parse(parts[2])));
            if (!parts[3].equals("-")) stored.add(detail(id, "olis_status", parts[3]));
            if (!parts[4].equals("-")) stored.add(detail(id, "lab_no", parts[4]));
            if (!parts[5].equals("-")) sent.put(parts[4], ResultVersions.SentTime.of(LocalDateTime.of(2026, 2, Integer.parseInt(parts[5]), 9, 30)));
            return reading;
        }).toArray(Measurement[]::new));
        when(details.getMeasurementsExtListByMeasurementIdList(anyList())).thenReturn(stored);
        when(reports.messages(anySet())).thenReturn(sent);
    }

    private static final Map<String, Object> LDL = Map.of("types", List.of("LDL"), "instructions", List.of(""));

    @ParameterizedTest
    @CsvSource(delimiter = '|', nullValues = "-", value = {
            "F|final|4.1|-", "c|corrected|4.1|LDL 4.1 from 2026-02-03: This is a corrected result.", "-|-|4.1|-",
            "P|unfinished|4.1|LDL 4.1 from 2026-02-03: This laboratory result is not final (\"preliminary\").",
            "A|unknown|4.1|LDL 4.1 from 2026-02-03: The laboratory gave this result the status \"A\".",
            "D|withdrawn|-|LDL from 2026-02-03: This result is not offered, because the laboratory marked it as \"deleted\".",
            "W|withdrawn|-|LDL from 2026-02-03: This result is not offered, because the laboratory marked it as \"wrong\".",
            "X|withdrawn|-|LDL from 2026-02-03: This result is not offered, because the laboratory marked it as \"not obtainable\"."})
    @DisplayName("COR-199: should not offer a result that its laboratory has taken back")
    void shouldTellTheStatusOfAResult_andOfferNoneThatWasTakenBack(String stored, String status, String value, String notice) throws Exception {
        laboratory("1 4.1 2026-02-03T08:00 " + (stored == null ? "-" : stored) + " 500 4");
        for (var operation : List.of(latest, history)) {
            var result = operation.execute(fixture.reading(), LDL);
            assertThat(result.rows()).singleElement().satisfies(row -> assertThat(row).containsEntry("reading", "4.1").returns(status, one -> one.get("status")).returns(value, one -> one.get("value")));
            assertThat(told(result)).isEqualTo(notice);
        }
    }

    /** Two reports that CARLOS did not recognise as versions of one, so that both results are in the chart. {@code ResultVersionsTest} has the other orders. */
    @ParameterizedTest
    @CsvSource(delimiter = '|', nullValues = "-", value = {
            "wrong, sent later|F 500 4|4.1 2026-02-03T08:00 W 501 5|1|-|LDL 4.1 from 2026-02-03: This result is not offered, because the laboratory later marked it as \"wrong\".",
            "wrong, in an unknown order|F 500 4|4.1 2026-02-03T08:00 W 501 -|1|-|LDL 4.1 from 2026-02-03: This result is not offered, because another report marks it as \"wrong\", and it is not clear which one counts.",
            "corrected, sent later|F 500 4|3.1 2026-02-03T08:00 C 501 5|2|3.1|LDL 3.1 from 2026-02-03: This is a corrected result. Also in the chart, but not offered: 4.1 from 2026-02-03 (the laboratory has corrected it to \"3.1\").",
            "corrected, arrived first|C 500 5|4.0 2026-02-03T08:00 F 501 4|1|4.1|LDL 4.1 from 2026-02-03: This is a corrected result. Also in the chart, but not offered: 4.0 from 2026-02-03 (the laboratory has corrected it to \"4.1\").",
            "corrected, in an unknown order|F 500 4|3.1 2026-02-03T08:00 C 501 -|2|-|LDL 3.1 from 2026-02-03: This result is not offered, because a report has \"4.1\" for the same time, and it is not clear which one counts.",
            "another time of the day|F 500 4|4.1 2026-02-03T07:00 D 501 5|1|4.1|LDL 4.1 from 2026-02-03: Also in the chart, but not offered: a result from 2026-02-03 (the laboratory marked it as \"deleted\").",
            "a later day|F 500 4|4.1 2026-02-05T08:00 X 501 5|1|4.1|LDL 4.1 from 2026-02-03: Also in the chart, but not offered: a result from 2026-02-05 (the laboratory marked it as \"not obtainable\").",
            "an earlier day|F 500 4|4.1 2026-02-01T08:00 W 501 5|1|4.1|-",
            "preliminary, arrived last|F 500 4|3.9 2026-02-03T08:00 P 501 3|1|4.1|-",
            "corrected, then one that is not final|C 500 4|3.9 2026-02-03T08:00 P 501 5|1|4.1|LDL 4.1 from 2026-02-03: This is a corrected result.",
            "measured by the clinic|- - -|4.1 2026-02-03T08:00 W 501 5|1|4.1|LDL 4.1 from 2026-02-03: Also in the chart, but not offered: a result from 2026-02-03 (the laboratory marked it as \"wrong\")."})
    @DisplayName("COR-199: should let the last word of the laboratory count and name the other result")
    void shouldNameTheOtherResult_besideTheOneThatCounts(String when, String first, String second, String shown, String value, String notice) throws Exception {
        laboratory("1 4.1 2026-02-03T08:00 " + first, "2 " + second);

        var newest = latest.execute(fixture.reading(), LDL);

        assertThat(newest.rows()).as(when).singleElement().satisfies(row -> assertThat(row).containsEntry("id", shown).returns(value, one -> one.get("value")));
        assertThat(told(newest)).as(when).isEqualTo(notice);
        var listed = history.execute(fixture.reading(), LDL).rows();
        assertThat(listed).as(when).hasSize(2).allMatch(row -> row.containsKey("reading")).filteredOn(row -> row.containsKey("value")).hasSize(value == null ? 0 : 1);
        assertThat(listed).filteredOn(row -> !row.containsKey("value")).allMatch(row -> said(row.get("remark")).toString().startsWith("This result is not offered, because "));
    }

    @Test
    @DisplayName("COR-199: should offer the last result that nothing speaks against")
    void shouldOfferAnEarlierResult_whenLaterOnesWereTakenBack() throws Exception {
        laboratory("1 3.0 2026-01-03T08:00 P 400 1", "2 4.1 2026-02-03T08:00 F 500 4", "3 4.1 2026-02-03T08:00 W 501 5", "4 5.0 2026-02-04T08:00 D 502 6", "5 9.9 - D 503 7");
        assertThat(latest.execute(fixture.reading(), LDL)).satisfies(result -> {
            assertThat(values(result)).containsExactly("3.0");
            // The last one has no time. Its report arrived after the day of the offered result, so it can be a later one.
            assertThat(told(result)).isEqualTo("LDL 3.0 from 2026-01-03: This laboratory result is not final (\"preliminary\"). Also in the chart, but not offered: a result from 2026-02-04 (the laboratory marked it as"
                    + " \"deleted\"), a result from 2026-02-03 (the laboratory marked it as \"wrong\"), 4.1 from 2026-02-03 (the laboratory later marked it as \"wrong\"),"
                    + " a result (the laboratory marked it as \"deleted\").");
        });
        laboratory("1 9.9 - D 503 7");
        assertThat(told(latest.execute(fixture.reading(), LDL))).isEqualTo("LDL: This result is not offered, because the laboratory marked it as \"deleted\".");
    }

    /** The report of the result with the number 9 arrived on 9 February. */
    @ParameterizedTest
    @CsvSource(delimiter = '|', nullValues = "-", value = {
            "one without a time arrived later|1 4.1 2026-02-03T08:00 F 500 4, 2 4.1 2026-02-03T08:00 W 501 5, 9 6.9 - F 502 9|LDL 4.1 from 2026-02-03|the laboratory later marked it as \"wrong\""
                    + "|6.9 (the report that arrived on 2026-02-09 has no readable date for it)",
            "one without a time arrived before|1 6.9 - F 499 1, 2 4.1 2026-02-03T08:00 F 500 4, 3 4.1 2026-02-03T08:00 W 501 5|LDL 4.1 from 2026-02-03|the laboratory later marked it as \"wrong\"|-",
            "two without a time, the newer one not final|1 4.1 - F 500 1, 9 6.9 - P 501 9|LDL 6.9|the report that arrived on 2026-02-09 has no readable date for it"
                    + "|4.1 (the report that arrived on 2026-02-01 has no readable date for it)",
            "another time of the day|1 5.1 2026-02-03T07:00 F 500 4, 2 5.1 2026-02-03T07:00 W 501 5, 3 6.1 2026-02-03T08:00 F 502 6, 4 6.1 2026-02-03T08:00 D 503 7"
                    + "|LDL 6.1 from 2026-02-03|the laboratory later marked it as \"deleted\""
                    + "|a result from 2026-02-03 (the laboratory marked it as \"wrong\"), 5.1 from 2026-02-03 (the laboratory later marked it as \"wrong\")",
            "an earlier day|1 4.1 2026-02-01T08:00 F 500 4, 2 4.1 2026-02-01T08:00 W 501 5, 3 5.0 2026-02-03T08:00 F 502 6, 4 5.0 2026-02-03T08:00 W 503 7"
                    + "|LDL 5.0 from 2026-02-03|the laboratory later marked it as \"wrong\"|-",
            "one of a later day was taken back|1 4.1 2026-02-03T08:00 F 500 4, 2 4.1 2026-02-03T08:00 W 501 5, 3 5.0 2026-02-05T08:00 D 502 6"
                    + "|LDL 4.1 from 2026-02-03|the laboratory later marked it as \"wrong\"|a result from 2026-02-05 (the laboratory marked it as \"deleted\")",
            "three numbers of one time|1 5.1 2026-02-03T08:00 F 500 4, 2 5.3 2026-02-03T08:00 F 501 5, 3 5.9 2026-02-03T08:00 F 502 6"
                    + "|LDL 5.9 from 2026-02-03|a report has \"5.1\" for the same time, and it is not clear which one counts"
                    + "|5.3 from 2026-02-03 (a report has \"5.1\" for the same time, and it is not clear which one counts)",
            "copies of both|1 5.1 2026-02-03T08:00 F 500 4, 2 5.3 2026-02-03T08:00 F 501 5, 3 5.1 2026-02-03T08:00 F 502 6, 4 5.3 2026-02-03T08:00 F 503 7"
                    + "|LDL 5.3 from 2026-02-03|a report has \"5.1\" for the same time, and it is not clear which one counts|-",
            "copies, then taken back twice|1 4.1 2026-02-03T08:00 F 500 4, 2 4.1 2026-02-03T08:00 F 501 5, 3 4.1 2026-02-03T08:00 W 502 6, 4 4.1 2026-02-03T08:00 W 503 7"
                    + "|LDL 4.1 from 2026-02-03|the laboratory later marked it as \"wrong\"|-",
            "taken back in two ways|1 4.1 2026-02-03T08:00 F 500 4, 2 4.1 2026-02-03T08:00 X 501 5, 3 4.1 2026-02-03T08:00 W 502 6"
                    + "|LDL 4.1 from 2026-02-03|the laboratory later marked it as \"wrong\"|a result from 2026-02-03 (the laboratory marked it as \"not obtainable\")",
            "nothing but withdrawn ones|1 4.1 2026-02-03T07:00 D 500 4, 2 4.1 2026-02-03T08:00 W 501 5|LDL from 2026-02-03|the laboratory marked it as \"wrong\""
                    + "|a result from 2026-02-03 (the laboratory marked it as \"deleted\")"})
    @DisplayName("COR-199: should name the other results also when none can be offered")
    void shouldNameTheOtherResults_whenNoneCanBeOffered(String when, String written, String shown, String reason, String others) throws Exception {
        laboratory(written.split(", "));

        var result = latest.execute(fixture.reading(), LDL);

        assertThat(values(result)).as(when).containsExactly((String) null);
        assertThat(told(result)).as(when).isEqualTo(shown + ": This result is not offered, because " + reason + "." + (others == null ? "" : " Also in the chart, but not offered: " + others + "."));
    }

    @Test
    void shouldNameFiveOthers_andCountTheRest() throws Exception {
        laboratory(IntStream.rangeClosed(1, 8).mapToObj(id -> id + " 4." + id + " - F 50" + id + " 9").toArray(String[]::new));
        assertThat(told(latest.execute(fixture.reading(), LDL))).startsWith("LDL 4.8: This result is not offered, because ").contains(" 4.7 (", " 4.3 (").doesNotContain(" 4.2 (").endsWith("and 2 more.");
    }

    /** A type of a clinic, a result, what its laboratory calls the unit, the value for the form, and the remark. */
    @ParameterizedTest
    @CsvSource(delimiter = '|', nullValues = "-", value = {
            "in mmol/L (nn.n) Range:1.5-30.0|126|mg/dL|-|mg/dL|126 mg/dL|This result is not offered, because the laboratory gave it in mg/dL and this form takes it in mmol/L.",
            "in mmol/L (nn.n) Range:1.5-30.0|7|mmol/l|7|-|7 mmol/l|-",
            "in mmol/L (nn.n) Range:1.5-30.0|7|mEq/L|-|mEq/L|7 mEq/L|This result is not offered, because the laboratory gave it in mEq/L and this form takes it in mmol/L.",
            "in mmol/L (nn.n) Range:1.5-30.0|7|-|7|-|7 in mmol/L (nn.n) Range:1.5-30.0|-",
            "in mmol/L (nn.n) Range:1.5-30.0|7|mmol|7|-|7 mmol|The laboratory gave this result in \"mmol\". CARLOS cannot compare that with the unit of this form. Check the unit before you use the result.",
            "(n.nn) Range:0.04-0.20 Target:<0.07|7.1|%|7.1|-|7.1 %|The laboratory gave this result in \"%\". CARLOS cannot compare that with the unit of this form. Check the unit before you use the result.",
            "in mg/mmol (nnn.n)|2.4|MG/MMOL|2.4|-|2.4 MG/MMOL|-",
            "in mg/mmol (nnn.n)|2.4|g/mmol|-|g/mmol|2.4 g/mmol|This result is not offered, because the laboratory gave it in g/mmol and this form takes it in mg/mmol.",
            "in mg/24h (nnn.n)|2.4|g/24h|2.4|-|2.4 g/24h|The laboratory gave this result in \"g/24h\". CARLOS cannot compare that with the unit of this form. Check the unit before you use the result.",
            "-|61|mL/min/1.73m2|61|-|61 mL/min/1.73m2|-"})
    @DisplayName("COR-194: should compare the unit of the laboratory also where the package names the instruction")
    void shouldCompareTheUnitOfTheLaboratory_withAnExactInstruction(String instruction, String stored, String unit, String value, String other, String reading, String remark) throws Exception {
        var named = instruction == null ? "" : instruction;
        chart(reading(1, "GLU", stored, named, "2026-02-03", "2026-02-03"));
        if (unit != null) when(details.getMeasurementsExtListByMeasurementIdList(List.of(1))).thenReturn(List.of(detail(1, "unit", unit), detail(1, "lab_no", "500")));

        for (var operation : List.of(latest, history)) {
            var result = operation.execute(fixture.reading(), Map.of("types", List.of("GLU"), "instructions", List.of(named)));
            assertThat(result.rows()).singleElement().satisfies(row -> assertThat(row).returns(value, one -> one.get("value")).returns(other, one -> one.get("otherUnit"))
                    .returns(reading, one -> one.get("reading")).returns(remark, one -> said(one.get("remark"))));
            assertThat(told(result)).isEqualTo(remark == null ? null : "GLU " + reading + " from 2026-02-03: " + remark);
        }
    }

    /** Where any instruction is read, the unit of the box is what the package says. */
    @Test
    void shouldTellAUnitThatNobodyCanCompare_whenAnyInstructionIsRead() throws Exception {
        chart(reading(1, "GLU", "7", "in mmol/L", "2026-02-03", "2026-02-03"), reading(2, "K", "4", "in mmol/L", "2026-02-03", "2026-02-03"));
        when(details.getMeasurementsExtListByMeasurementIdList(List.of(1, 2))).thenReturn(List.of(detail(1, "unit", "FAKE/L"), detail(2, "unit", "ug/dL")));
        var result = latest.execute(fixture.reading(), Map.of("types", List.of("GLU", "K"), "instructions", List.of("any", "any"), "units", List.of("mmol/L", "mmol/L")));
        assertThat(values(result)).containsExactly("7", null);
        assertThat(told(result)).isEqualTo("GLU 7 FAKE/L from 2026-02-03: The laboratory gave this result in \"FAKE/L\". CARLOS cannot compare that with the unit of this form. Check the unit before you use the result."
                + " K: The reading in the chart is in ug/dL. This form uses mmol/L, so the reading is not offered here.");
        var open = latest.execute(fixture.reading(), Map.of("types", List.of("GLU"), "instructions", List.of("any"), "units", List.of("")));
        assertThat(values(open)).containsExactly("7");
        assertThat(told(open)).as("the package shows the reading").isNull();
    }

    /** The filing of a report writes the moment of its arrival when the report has no time. */
    @ParameterizedTest
    @ValueSource(strings = {"unknown", ""})
    void shouldNotInventADate_whenTheReportHasNone(String time) throws Exception {
        var arrival = reading(2, "LDL", "6.8", "", null, "2026-02-03");
        arrival.setDateObserved(Timestamp.valueOf("2026-02-03 09:31:00"));
        chart(reading(1, "LDL", "4.1", "", "2026-01-05", "2026-01-06"), arrival, reading(3, "LDL", "5.0", "", "2025-12-01", "2025-12-01"));
        when(details.getMeasurementsExtListByMeasurementIdList(anyList())).thenReturn(List.of(detail(1, "lab_no", "499"), detail(1, "datetime", "2026-01-05 08:15"), detail(2, "lab_no", "500"),
                detail(2, "datetime", time), detail(3, "lab_no", "498"), detail(3, "datetime", time)));

        var listed = history.execute(fixture.reading(), LDL);
        assertThat(listed.rows()).extracting(row -> row.get("id"), row -> row.get("value"), row -> row.get("date"), row -> row.get("time")).containsExactly(
                tuple("1", "4.1", LocalDate.of(2026, 1, 5), "08:15:00"), tuple("2", null, null, null), tuple("3", null, null, null));
        assertThat(told(listed)).startsWith("LDL 6.8: This result is not offered, because the report that arrived on 2026-02-03 has no readable date for it.");
        assertThat(told(history.execute(fixture.reading(), with(LDL, "since", LocalDate.of(2026, 1, 1))))).isEqualTo("2 readings without a date are not listed.");

        for (var input : List.of(LDL, with(LDL, "onOrBefore", LocalDate.of(2026, 1, 31)))) {
            var newest = latest.execute(fixture.reading(), input);
            assertThat(values(newest)).containsExactly("4.1");
            assertThat(told(newest)).as("the other one arrived before that day").isEqualTo("LDL 4.1 from 2026-01-05: Also in the chart, but not offered: 6.8 (the report that arrived on 2026-02-03 has no readable date for it).");
        }
        assertThat(latest.execute(fixture.reading(), with(LDL, "onOrBefore", LocalDate.of(2026, 1, 4))).rows()).as("nothing else before that day").singleElement()
                .satisfies(row -> assertThat(row).containsEntry("id", "2").containsKey("remark").doesNotContainKeys("value", "date"));
    }

    /** The laboratory calls them FAST and RAND, the clinic has one type for both. */
    @ParameterizedTest
    @CsvSource(delimiter = '|', nullValues = "-", value = {
            "F|mmol/L|3.0|LDL 3.0 mmol/L from 2026-01-05: Also in the chart, but not offered: 9.4 mmol/L from 2026-02-03 (a report has \"5.1 mmol/L\" for the same time, and it is not clear which one counts),"
                    + " 5.1 mmol/L from 2026-02-03 (a report has \"9.4 mmol/L\" for the same time, and it is not clear which one counts).",
            "F|mg/dL|3.0|LDL 3.0 mmol/L from 2026-01-05: Also in the chart, but not offered: 9.4 mg/dL from 2026-02-03 (a report has \"5.1 mmol/L\" for the same time, and it is not clear which one counts),"
                    + " 5.1 mmol/L from 2026-02-03 (a report has \"9.4 mg/dL\" for the same time, and it is not clear which one counts).",
            "P|mmol/L|5.1|LDL 5.1 mmol/L from 2026-02-03: Also in the chart, but not offered: 9.4 mmol/L from 2026-02-03 (a report has the final result \"5.1 mmol/L\" for the same time)."})
    @DisplayName("COR-199: should not choose between two tests that the clinic files under one type")
    void shouldNotChoose_betweenTwoTestsOfOneType(String status, String unit, String value, String message) throws Exception {
        chart(reading(1, "LDL", "3.0", "", "2026-01-05", "2026-01-06"), reading(2, "LDL", "5.1", "", "2026-02-03", "2026-02-04"), reading(3, "LDL", "9.4", "", "2026-02-03", "2026-02-04"));
        when(details.getMeasurementsExtListByMeasurementIdList(anyList())).thenReturn(List.of(detail(1, "lab_no", "499"), detail(1, "identifier", "FAST"), detail(1, "unit", "mmol/L"),
                detail(2, "lab_no", "500"), detail(2, "identifier", "FAST"), detail(2, "olis_status", "F"), detail(2, "unit", "mmol/L"),
                detail(3, "lab_no", "500"), detail(3, "identifier", "RAND"), detail(3, "olis_status", status), detail(3, "unit", unit)));

        var newest = latest.execute(fixture.reading(), LDL);
        assertThat(values(newest)).containsExactly(value);
        assertThat(told(newest)).isEqualTo(message);
        assertThat(values(history.execute(fixture.reading(), LDL))).as("a list has room for both").containsExactly("9.4", "5.1", "3.0");
    }

    /** Not every laboratory marks its corrections. */
    @ParameterizedTest
    @CsvSource(delimiter = '|', nullValues = "-", value = {
            "other numbers|F 500 4|3.1 2026-02-03T08:00 F 501 5|-|LDL 3.1 from 2026-02-03: This result is not offered, because a report has \"4.1\" for the same time, and it is not clear which one counts.",
            "other numbers, no status|- 500 4|3.1 2026-02-03T08:00 - 501 5|-|LDL 3.1 from 2026-02-03: This result is not offered, because a report has \"4.1\" for the same time, and it is not clear which one counts.",
            "the same number|F 500 4|4.1 2026-02-03T08:00 F 501 5|4.1|-",
            "marked as corrected|F 500 4|3.1 2026-02-03T08:00 C 501 5|3.1|LDL 3.1 from 2026-02-03: This is a corrected result. Also in the chart, but not offered: 4.1 from 2026-02-03 (the laboratory has corrected it to \"3.1\").",
            "final beside preliminary|P 500 4|3.1 2026-02-03T08:00 F 501 5|3.1|-",
            "another time|F 500 4|3.1 2026-02-03T09:00 F 501 5|3.1|-"})
    @DisplayName("COR-199: should not choose between two numbers that no report marks as corrected")
    void shouldNotChoose_betweenTwoNumbersOfOneTest(String when, String first, String second, String value, String message) throws Exception {
        var rows = List.of("1 4.1 2026-02-03T08:00 " + first, "2 " + second);
        for (var order : List.of(rows, rows.reversed())) {
            laboratory(order.toArray(String[]::new));
            var newest = latest.execute(fixture.reading(), LDL);
            assertThat(values(newest)).as(when).containsExactly(value);
            assertThat(told(newest)).as(when).isEqualTo(message);
        }
    }

    /** It can be about the result that is offered. */
    @Test
    void shouldNameAWithdrawnResult_whenItsReportHasNoTime() throws Exception {
        chart(reading(1, "LDL", "4.1", "", "2026-01-05", "2026-01-06"), reading(2, "LDL", "9.9", "", "2026-02-03", "2026-02-03"));
        when(details.getMeasurementsExtListByMeasurementIdList(anyList())).thenReturn(List.of(detail(1, "lab_no", "499"), detail(1, "datetime", "2026-01-05 08:15"), detail(2, "lab_no", "500"),
                detail(2, "datetime", ""), detail(2, "olis_status", "W")));
        var newest = latest.execute(fixture.reading(), LDL);
        assertThat(values(newest)).containsExactly("4.1");
        assertThat(told(newest)).isEqualTo("LDL 4.1 from 2026-01-05: Also in the chart, but not offered: a result (the laboratory marked it as \"wrong\").");
    }

    @Test
    @DisplayName("COR-199: should tell five remarks and the number of the others")
    void shouldTellFiveRemarks_whenThereAreMany() throws Exception {
        laboratory(IntStream.rangeClosed(1, 8).mapToObj(id -> id + " 4.1 2026-01-0" + id + "T08:00 S " + id + " -").toArray(String[]::new));
        assertThat(told(history.execute(fixture.reading(), LDL))).startsWith("LDL 4.1 from 2026-01-08: ").contains("LDL 4.1 from 2026-01-04: ").doesNotContain("2026-01-03")
                .endsWith("There are remarks on more laboratory results that are not listed here: 3.");
        verify(reports, never()).messages(anySet());
    }

    /** A save that only repeats what the record already said. */
    private OperationResult repeat(Map<String, Object> input) throws Exception {
        return OperationFixture.inTransaction(() -> append.execute(fixture.saved().entered(false), input));
    }

    private static void assertLeftOut(String name, OperationResult result) {
        assertThat(result.state()).isEqualTo(OperationResult.State.OK);
        assertThat(result.rows()).containsExactly(Map.of("leftOut", name));
        assertThat(result.remarks()).containsExactly(Remark.of("measurementRemoved", name, "2026-02-14"));
    }

    @ParameterizedTest
    @CsvSource({"WT,80", "PEFR,410"})
    void shouldLeaveOutRemovedReading_whenTheFormOnlyRepeatsIt(String type, String value) throws Exception {
        type(3, type, "", null);
        var input = Map.<String, Object>of("type", type, "instruction", "", "value", value, "date", LocalDate.of(2026, 2, 14));
        when(measurements.addMeasurement(any(), any())).thenReturn(new Measurement(99));
        assertThat(repeat(input)).isEqualTo(OperationResult.ok(List.of(Map.of("id", "99"))));

        when(removed.isRemoved(any())).thenReturn(true);
        assertLeftOut("FAKE " + type, repeat(input));
        verify(measurements, times(1)).addMeasurement(any(), any());
    }

    /** A form for a school visit and one for a wound: the value of a day was corrected, or taken out of the form. */
    @ParameterizedTest
    @CsvSource({"WT, In kg., 84.3, FAKE weight", "WNDL, '', 12, WNDL"})
    void shouldTellThatTheEarlierReadingStays_afterACorrectionOrARemoval(String code, String instruction, String value, String name) {
        type(3, code, instruction, null).setTypeDisplayName(name.equals(code) ? " " : name);
        when(readings.find(any(SearchCriteria.class))).thenReturn(List.of(reading(31, code, value, instruction, "2026-02-14", "2026-02-14")));
        var before = new HashMap<String, Object>(Map.of("type", code, "instruction", instruction.toLowerCase(Locale.ROOT), "value", value, "date", LocalDate.of(2026, 2, 14)));
        var now = new HashMap<>(before);
        now.put("value", "9");
        var context = fixture.saved();

        var expected = Remark.of("measurementStays", name, value, "2026-02-14");
        assertThat(append.leftBehind(context, before, now)).isEqualTo(expected);
        assertThat(append.leftBehind(context, before, null)).isEqualTo(expected);
        var asked = ArgumentCaptor.forClass(SearchCriteria.class);
        verify(readings, times(2)).find(asked.capture());
        assertThat(asked.getValue()).returns(OperationFixture.PATIENT, SearchCriteria::getDemographicNo).returns(code, SearchCriteria::getType).returns(value, SearchCriteria::getDataField)
                .returns(Row.stored(LocalDate.of(2026, 2, 14)), SearchCriteria::getDateObserved);

        assertThat(append.leftBehind(context, before, new HashMap<>(before))).as("nothing has changed").isNull();
        for (var changed : List.of(Map.of("instruction", "in lbs"), Map.of("comments", "FAKE"), Map.of("value", "84"))) {
            var other = new HashMap<>(before);
            other.putAll(changed);
            assertThat(append.leftBehind(context, other, now)).as("the chart has another reading: " + changed).isNull();
        }
        before.put("date", null);
        assertThat(append.leftBehind(context, before, now)).as("nothing was filed without a day").isNull();
    }

    @Test
    void shouldAddReading_whenTheClinicianEnteredWhatWasRemovedBefore() throws Exception {
        type(3, "WT", "in kg", null);
        when(removed.isRemoved(any())).thenReturn(true);
        when(measurements.addMeasurement(any(), any())).thenReturn(new Measurement(99));

        assertThat(save("WT", "80")).isEqualTo(OperationResult.ok(List.of(Map.of("id", "99"))));
        verify(measurements).addMeasurement(eq(fixture.user), any());
    }

    @Test
    void shouldKeepActiveReading_whenAnEqualOneWasRemoved() throws Exception {
        type(3, "WT", "", null);
        when(removed.isRemoved(any())).thenReturn(true);
        when(readings.find(any(SearchCriteria.class))).thenReturn(List.of(reading(31, "WT", "80", "", "2026-02-14", "2026-02-14")));

        var input = Map.<String, Object>of("type", "WT", "instruction", "", "value", "80", "date", LocalDate.of(2026, 2, 14));
        assertThat(repeat(input)).isEqualTo(OperationResult.ok(List.of(Map.of("id", "31"))));
        assertThat(fixture.write(append, input)).isEqualTo(OperationResult.ok(List.of(Map.of("id", "31"))));
        verify(measurements, never()).addMeasurement(any(), any());
    }

    /** The definitions of an older cardiology form and of an invented exercise programme. */
    private static final List<Map<String, Object>> DEFINITIONS = List.of(
            Map.of("type", "BG", "instruction", "in mmol/L", "name", "FAKE glucose", "description", "FAKE blood glucose", "rule", "Numeric Value: 1.5 to 30.0",
                    "least", new BigDecimal("1.5"), "most", new BigDecimal("30.0")),
            Map.of("type", "BP", "instruction", "at rest", "name", "FAKE pressure", "rule", "FAKE rest pressure", "pressure", true),
            Map.of("type", "WALK", "instruction", "without a stick", "name", "FAKE walking", "rule", "Yes/No", "words", "yes|no"),
            Map.of("type", "START", "name", "FAKE first day", "rule", "Date", "date", true),
            Map.of("type", "STEP", "name", "FAKE steps", "rule", "FAKE from 0", "least", BigDecimal.ZERO),
            Map.of("type", "MOOD", "name", "FAKE mood", "rule", "FAKE any text"));

    private OperationResult saveDefined(String type, String value) throws Exception {
        return saveDefined(DEFINITIONS, type, value);
    }

    private OperationResult saveDefined(List<Map<String, Object>> definitions, String type, String value) throws Exception {
        var input = new HashMap<String, Object>(Map.of("type", type, "instruction", instructions.getOrDefault(type, ""), "value", value, "date", OperationFixture.TODAY, "definitions", definitions));
        DEFINITIONS.stream().filter(each -> each.get("type").equals(type) && each.containsKey("instruction")).forEach(each -> input.put("instruction", each.get("instruction")));
        return fixture.write(append, input);
    }

    @ParameterizedTest
    @CsvSource({"BG,5.5,true", "BG,30,true", "BG,30.01,false", "BG,1.4,false", "BG,yes,false", "BP,120/80,true", "BP,80/120,false", "BP,1200/80,false", "BP,120,false",
            "WALK,yes,true", "WALK,Yes,false", "WALK,yes|no,false", "START,2026-02-28,true", "START,2026-02-30,false", "STEP,0,true", "STEP,90000,true", "STEP,-1,false",
            "MOOD,anything at all,true"})
    void shouldCheckValue_byTheDefinitionThatReplacesTheRuleOfTheClinic(String type, String value, boolean accepted) throws Exception {
        clinicWithOtherRules();
        var replacing = DEFINITIONS.stream().map(each -> {
            var definition = new HashMap<>(each);
            definition.put("replaces", true);
            return (Map<String, Object>) definition;
        }).toList();
        when(measurements.addMeasurement(any(), any())).thenReturn(new Measurement(99));

        if (accepted) {
            assertThat(saveDefined(replacing, type, value).rows()).containsExactly(Map.of("id", "99"));
        } else {
            assertThatThrownBy(() -> saveDefined(replacing, type, value)).isInstanceOfSatisfying(OperationFailure.class, failure -> assertThat(failure.reason().arguments().getFirst().toString()).startsWith("FAKE "));
            verifyNoInteractions(measurements);
        }
        verify(types, never()).persist(any());
        verify(rules, never()).persist(any());
    }

    /** The clinic has the same measurements with another rule, as the seed data has for glucose. */
    private void clinicWithOtherRules() {
        rule(7, "Yes/No/NA", "YES|yes|Yes|Y|NO|no|No|N|NotApplicable|NA", null, null, null, null, null);
        DEFINITIONS.forEach(each -> type(7, (String) each.get("type"), (String) each.getOrDefault("instruction", ""), "7"));
    }

    @ParameterizedTest
    @CsvSource({"BG,5.5", "WALK,maybe"})
    void shouldKeepTheRuleOfTheClinic_unlessTheDefinitionReplacesIt(String type, String value) throws Exception {
        clinicWithOtherRules();
        when(measurements.addMeasurement(any(), any())).thenReturn(new Measurement(99));

        assertRefused(() -> saveDefined(type, value), "measurementNamedPattern", "FAKE " + type, "Yes/No/NA");
        assertThat(saveDefined(type, "NA").rows()).containsExactly(Map.of("id", "99"));
        verify(types, times(2)).lockForMeasurementEntry(7);
    }

    @Test
    void shouldGiveClinicTheMeasurement_whenItHasNone() throws Exception {
        when(measurements.addMeasurement(any(), any())).thenReturn(new Measurement(99));
        doAnswer(call -> {
            call.<Validations>getArgument(0).setId(40);
            return null;
        }).when(rules).persist(any());

        saveDefined("BG", "5.5");

        var rule = ArgumentCaptor.forClass(Validations.class);
        verify(rules).persist(rule.capture());
        assertThat(rule.getValue()).returns("Numeric Value: 1.5 to 30.0", Validations::getName).returns(1.5, Validations::getMinValue).returns(30.0, Validations::getMaxValue)
                .returns(true, Validations::isNumeric).returns(null, Validations::getRegularExp).returns(null, Validations::isDate);
        var added = ArgumentCaptor.forClass(MeasurementType.class);
        verify(types).persist(added.capture());
        assertThat(added.getValue()).returns("BG", MeasurementType::getType).returns("in mmol/L", MeasurementType::getMeasuringInstruction)
                .returns("FAKE glucose", MeasurementType::getTypeDisplayName).returns("FAKE blood glucose", MeasurementType::getTypeDescription)
                .returns("40", MeasurementType::getValidation);
        verify(refresh).run();
    }

    /** Two forms can need the same missing measurement at once, and the table takes both. */
    @Test
    void shouldLookAgainUnderTheLock_beforeItAddsAMeasurement() throws Exception {
        when(measurements.addMeasurement(any(), any())).thenReturn(new Measurement(99));
        doAnswer(_ -> type(7, "BG", "in mmol/L", null)).when(types).lockForAddition();

        assertThat(saveDefined("BG", "5.5").rows()).containsExactly(Map.of("id", "99"));
        assertThat(saveDefined("BG", "5.5").rows()).containsExactly(Map.of("id", "99"));

        verify(types, times(1)).lockForAddition();
        verify(types, never()).persist(any());
        verify(types, times(2)).lockForMeasurementEntry(7);
    }

    @Test
    void shouldRefreshTheListOfMeasurementsOnce_howeverManyOneSaveAdds() throws Exception {
        when(measurements.addMeasurement(any(), any())).thenReturn(new Measurement(99));
        doAnswer(call -> {
            call.<Validations>getArgument(0).setId(40);
            return null;
        }).when(rules).persist(any());

        OperationFixture.inTransaction(() -> {
            for (var type : List.of("STEP", "MOOD")) {
                append.execute(fixture.saved(), Map.of("type", type, "instruction", "", "value", "7", "date", OperationFixture.TODAY, "definitions", DEFINITIONS));
            }
            verifyNoInteractions(refresh);
            return null;
        });

        verify(types, times(2)).persist(any());
        verify(refresh).run();
    }

    @Test
    void shouldUseEqualRuleAgain_andOnlyAddWhenTheReadingIsAdded() throws Exception {
        var equal = rule(6, "Blood Pressure", "[0-9]{2,3}/{1}[0-9]{2,3}", null, null, 0, null, null);
        when(rules.findByDefinition(any())).thenReturn(List.of(equal));
        when(measurements.addMeasurement(any(), any())).thenReturn(new Measurement(99));
        when(removed.isRemoved(any())).thenReturn(true);
        assertLeftOut("FAKE pressure", repeat(Map.of("type", "BP", "instruction", "at rest", "value", "120/80", "date", LocalDate.of(2026, 2, 14), "definitions", DEFINITIONS)));
        verify(types, never()).persist(any());

        saveDefined("BP", "120/80");
        var added = ArgumentCaptor.forClass(MeasurementType.class);
        verify(types).persist(added.capture());
        assertThat(added.getValue()).returns("6", MeasurementType::getValidation).returns("FAKE pressure", MeasurementType::getTypeDescription);
        verify(rules, never()).persist(any());
    }

    @Test
    void shouldUseRuleOfTheClinic_forMeasurementsThatThePackageDoesNotDefine() {
        clinicRules();
        type(1, "WT", "in kg", "4");
        assertRefused(() -> saveDefined("WT", "101"), "measurementRange", "FAKE WT", "0", "100");
        assertRefused(() -> saveDefined("GONE", "1"), "measurementUnknown", "GONE");
        // Another instruction is another measurement.
        assertRefused(() -> fixture.write(append, Map.of("type", "BG", "instruction", "in mg/dL", "value", "5", "date", OperationFixture.TODAY, "definitions", DEFINITIONS)),
                "measurementUnknown", "BG");
    }

    @Test
    void shouldKeepReadingOnce_whoeverSavesTheFormAgain() throws Exception {
        type(3, "WT", "in kg", null);
        type(4, "MOOD", "", null);
        var other = reading(31, "WT", "80", "in kg", "2026-03-09", "2026-03-09");
        other.setProviderNo("202");
        when(readings.find(any(SearchCriteria.class))).thenReturn(List.of(other));

        assertThat(save("WT", "80").rows()).containsExactly(Map.of("id", "31"));
        verify(measurements, never()).addMeasurement(any(), any());
        var asked = ArgumentCaptor.forClass(SearchCriteria.class);
        verify(readings).find(asked.capture());
        assertThat(asked.getValue()).returns(OperationFixture.PATIENT, SearchCriteria::getDemographicNo).returns("WT", SearchCriteria::getType)
                .returns("80", SearchCriteria::getDataField).returns("in kg", SearchCriteria::getMeasuringInstrc)
                .returns(OperationFixture.TODAY, criteria -> Row.day(criteria.getDateObserved()));

        // The database finds "Calm" for "calm", and a reading with another comment is another reading.
        var similar = reading(32, "MOOD", "Calm", "", "2026-03-09", "2026-03-09");
        var commented = reading(33, "MOOD", "calm", "", "2026-03-09", "2026-03-09");
        commented.setComments("FAKE after lunch");
        when(readings.find(any(SearchCriteria.class))).thenReturn(List.of(similar, commented));
        when(measurements.addMeasurement(any(), any())).thenReturn(new Measurement(34));
        assertThat(save("MOOD", "calm").rows()).containsExactly(Map.of("id", "34"));
    }

    @ParameterizedTest
    @CsvSource(delimiter = ';', value = {"rule; ; no rule", "name; ; no name", "type; ; no type", "words; yes|(a+)+$; separated", "words; yes||no; separated", "replaces; yes; another type", "gone; x; unknown field",
            "least; 1; another type", "words; yes|no; more than one kind", "most; 1; leave no value", "most; 1.5; leave no value"})
    void shouldRefuseDefinition_thatCannotBeUsed(String field, String value, String message) {
        var definition = new HashMap<>(DEFINITIONS.get(message.equals("separated") ? 2 : 0));
        if (value == null) definition.remove(field);
        else definition.put(field, field.equals("most") ? new BigDecimal(value) : value);
        assertThatThrownBy(() -> append.checkFixed(Map.of("definitions", List.of(definition)))).isInstanceOf(IllegalArgumentException.class)
                .hasMessageStartingWith("definitions has ").hasMessageContaining(message);
    }

    @Test
    void shouldRefuseTwoDefinitions_ofOneMeasurement() {
        append.checkFixed(Map.of("definitions", DEFINITIONS));
        assertThatThrownBy(() -> append.checkFixed(Map.of("definitions", List.of(DEFINITIONS.get(3), DEFINITIONS.get(3))))).hasMessageContaining("twice");
        assertThatThrownBy(() -> append.checkFixed(Map.of("definitions", List.of(Map.of("type", "X", "name", "X", "rule", "X", "most", BigDecimal.ZERO)))))
                .hasMessageContaining("leave no value");
    }

    @Test
    void shouldRefuseWrite_outsideSaveOrWithoutPrivilege() {
        type(3, "WT", "in kg", null);
        var input = Map.<String, Object>of("type", "WT", "instruction", "in kg", "value", "80", "date", OperationFixture.TODAY);

        assertThatThrownBy(() -> append.execute(fixture.saved(), input)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> OperationFixture.inTransaction(() -> append.execute(fixture.reading(), input))).isInstanceOf(IllegalStateException.class);
        fixture.deny("_measurement", "w");
        assertThatThrownBy(() -> fixture.write(append, input)).isInstanceOf(SecurityException.class).hasMessage("missing required sec object (_measurement)");
        verifyNoInteractions(measurements);
    }

    @Test
    void shouldDescribeConfiguredTypes_withTheirLimits() throws Exception {
        var weight = type(1, "WT", "in kg", "4");
        weight.setTypeDescription("FAKE body weight");
        var pain = type(2, "PAIN", "0 to 5", "8");
        var configured = List.of(weight, pain, type(3, "NOTE", "", null));
        var allowed = List.of(rule(4, "Numeric Value: 0 to 100", null, 0d, 100d, null, true, null), rule(8, "Integer: 1 to 5", null, 1d, 5d, 1, null, null));
        when(types.findAll()).thenReturn(configured);
        when(rules.findAll()).thenReturn(allowed);

        var result = lookup.execute(fixture.reading(), Map.of("types", List.of("PAIN", "UNKNOWN", "WT", "NOTE"), "instructions", List.of("0 to 5", "", "any", "")));

        assertThat(result.rows()).containsExactly(
                Map.of("type", "PAIN", "name", "FAKE PAIN", "instruction", "0 to 5", "rule", "Integer: 1 to 5", "least", new BigDecimal("1"),
                        "most", new BigDecimal("5"), "longest", new BigDecimal("1"), "numeric", false),
                Map.of("type", "WT", "name", "FAKE WT", "description", "FAKE body weight", "instruction", "in kg", "rule", "Numeric Value: 0 to 100",
                        "least", new BigDecimal("0"), "most", new BigDecimal("100"), "numeric", true),
                Map.of("type", "NOTE", "name", "FAKE NOTE"));
        verify(types, times(1)).findAll();
        verify(rules, times(1)).findAll();
    }

    @Test
    void shouldKeepEveryInstruction_ofOneType() throws Exception {
        chart(reading(1, "BP", "120/80", "sitting", "2026-02-01", "2026-02-01"), reading(2, "BP", "110/70", "standing", "2026-02-02", "2026-02-02"),
                reading(3, "BP", "118/78", "sitting", "2026-02-03", "2026-02-03"), reading(4, "BP", "105/65", "lying", "2026-02-04", "2026-02-04"));
        var input = Map.<String, Object>of("types", List.of("BP", "BP"), "instructions", List.of("sitting", "standing"));

        assertThat(values(latest.execute(fixture.reading(), input))).containsExactly("118/78", "110/70");
        assertThat(values(history.execute(fixture.reading(), input))).containsExactly("118/78", "110/70", "120/80");
        assertThat(values(latest.execute(fixture.reading(), Map.of("types", List.of("BP", "BP"), "instructions", List.of("standing", "any"), "units", List.of("", "")))))
                .containsExactly("110/70", "105/65");
    }

    @ParameterizedTest
    @ValueSource(strings = {"onOrBefore", "instructions", "types"})
    void shouldNotReadUnfiltered_whenBoundInputHasNoValue(String name) {
        chart(reading(1, "WT", "80", "in kg", "2026-01-05", "2026-01-05"));
        var input = new HashMap<String, Object>(Map.of("types", List.of("WT"), "instructions", List.of("in kg")));
        input.put(name, null);

        assertUnanswered(() -> latest.execute(fixture.reading(), input), name);
        verifyNoInteractions(measurements);
    }

    @Test
    void shouldRefuseReading_withoutItsDay() {
        type(3, "WT", "in kg", null);
        var input = new HashMap<String, Object>(Map.of("type", "WT", "instruction", "in kg", "value", "80"));

        assertUnanswered(() -> fixture.write(append, input), "date");
        input.put("date", null);
        assertUnanswered(() -> fixture.write(append, input), "date");
        verifyNoInteractions(measurements);
    }

    @Test
    void shouldUseContextZone_whenComparingFiledLabMeasurementsAcrossDst() throws Exception {
        laboratory("1 4.1 2026-02-03T08:00 F 500 -", "2 4.1 2026-02-03T08:00 W 501 -");
        when(reports.messages(anySet())).thenReturn(Map.of(
                "500", ResultVersions.SentTime.of(LocalDateTime.of(2026, 11, 1, 1, 50)),
                "501", ResultVersions.SentTime.of(LocalDateTime.of(2026, 11, 1, 1, 10))));

        var toronto = new OperationContext(fixture.user, "example", OperationFixture.PATIENT, null, OperationFixture.TODAY,
                ZoneId.of("America/Toronto"), null, null);
        var utc = new OperationContext(fixture.user, "example", OperationFixture.PATIENT, null, OperationFixture.TODAY,
                ZoneId.of("UTC"), null, null);

        // In America/Toronto, 01:10 and 01:50 fall inside the DST overlap hour, so the final is held back as unclear.
        assertThat(values(latest.execute(toronto, LDL))).containsExactly((Object) null);
        // In UTC (no DST), 01:10 precedes 01:50, so the later final counts.
        assertThat(values(latest.execute(utc, LDL))).containsExactly("4.1");
    }

    @Test
    void shouldWithholdHeight_whenInchesComeFirstInTheLabel() throws Exception {
        chart(reading(1, "HT", "67", "Height (in/cm)", "2026-02-03", "2026-02-03"));
        var result = latest.execute(fixture.reading(), Map.of("types", List.of("HT"),
                "instructions", List.of("any"), "units", List.of("cm")));
        assertThat(result.rows()).singleElement().satisfies(row -> assertThat(row).doesNotContainKey("value"));
    }

}
