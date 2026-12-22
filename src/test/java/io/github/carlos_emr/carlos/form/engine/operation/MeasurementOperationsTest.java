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
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.dao.MeasurementTypeDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementsExtDao;
import io.github.carlos_emr.carlos.commn.dao.ValidationsDao;
import io.github.carlos_emr.carlos.commn.model.Measurement;
import io.github.carlos_emr.carlos.commn.model.MeasurementType;
import io.github.carlos_emr.carlos.commn.model.MeasurementsExt;
import io.github.carlos_emr.carlos.commn.model.Validations;
import io.github.carlos_emr.carlos.managers.MeasurementManager;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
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
    private final MeasurementTypeDao types = mock(MeasurementTypeDao.class);
    private final ValidationsDao rules = mock(ValidationsDao.class);
    private final FormOperation latest = new MeasurementLatestOperation(fixture.security, measurements, details);
    private final FormOperation history = new MeasurementHistoryOperation(fixture.security, measurements, details);
    private final FormOperation lookup = new MeasurementTypeOperation(fixture.security, types, rules);
    private final FormOperation append = new MeasurementAppendOperation(fixture.security, measurements, types, new MeasurementRules(types, rules));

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
        var unit = new MeasurementsExt(2);
        unit.setVal("kg");
        when(details.findByMeasurementIdsAndKey(List.of(3, 2), "unit")).thenReturn(List.of(unit));

        var result = latest.execute(fixture.reading(), Map.of("types", List.of("HT", "WT", "BP")));

        assertThat(result.rows()).containsExactly(
                Map.of("type", "HT", "value", "170", "instruction", "in cm", "date", LocalDate.of(2020, 1, 1), "entered", LocalDate.of(2026, 3, 1), "id", "3"),
                Map.of("type", "WT", "value", "81", "unit", "kg", "instruction", "in kg", "date", LocalDate.of(2026, 2, 5),
                        "entered", LocalDate.of(2026, 2, 5), "id", "2"));
    }

    @Test
    void shouldRespectDayInstructionAndEntry_whenLatestIsNarrowed() throws Exception {
        chart(reading(1, "WAIS", "90", "Waist cm", "2026-02-01", "2026-03-01"), reading(2, "WAIS", "36", "Waist inch", "2026-02-20", "2026-02-20"),
                reading(3, "WAIS", "91", "Waist cm", "2026-02-10", "2026-02-10"));
        var types = List.of("WAIS");

        assertThat(values(latest.execute(fixture.reading(), Map.of("types", types)))).containsExactly("36");
        assertThat(values(latest.execute(fixture.reading(), Map.of("types", types, "instructions", List.of("Waist cm"))))).containsExactly("91");
        assertThat(values(latest.execute(fixture.reading(), Map.of("types", types, "instructions", List.of("Waist cm"), "by", "entered")))).containsExactly("90");
        assertThat(values(latest.execute(fixture.reading(), Map.of("types", types, "onOrBefore", LocalDate.of(2026, 2, 10))))).containsExactly("91");
        assertThat(values(latest.execute(fixture.reading(), Map.of("types", types, "onOrBefore", LocalDate.of(2026, 1, 31))))).isEmpty();
        assertThat(values(latest.execute(fixture.reading(), Map.of("types", types, "instructions", List.of(""))))).containsExactly("36");
    }

    @Test
    void shouldBreakTies_byEntryThenIdentifier() throws Exception {
        chart(reading(5, "WT", "a", "", "2026-02-01", "2026-02-01"), reading(7, "WT", "b", "", "2026-02-01", "2026-02-01"),
                reading(6, "WT", "c", "", "2026-02-01", "2026-01-15"));

        assertThat(values(history.execute(fixture.reading(), Map.of("types", List.of("WT"))))).containsExactly("b", "a", "c");
        assertThat(values(latest.execute(fixture.reading(), Map.of("types", List.of("WT"))))).containsExactly("b");
    }

    @Test
    void shouldKeepNewestReadings_whenHistoryIsLimited() throws Exception {
        chart(reading(1, "HT", "50", "", "2025-01-01", "2025-01-01"), reading(2, "HT", "55", "", "2025-03-01", "2025-03-01"),
                reading(3, "HC", "38", "", "2025-02-01", "2025-02-01"), reading(4, "HT", "0", "", null, "2025-02-01"));
        var types = List.of("HT", "HC");

        var limited = history.execute(fixture.reading(), Map.of("types", types, "limit", BigDecimal.TWO, "order", "oldest"));
        assertThat(values(limited)).containsExactly("38", "55");
        assertThat(limited.rows()).allMatch(row -> Boolean.TRUE.equals(row.get("more")));

        var complete = history.execute(fixture.reading(), Map.of("types", types, "since", LocalDate.of(2025, 1, 1), "until", LocalDate.of(2025, 2, 1)));
        assertThat(values(complete)).containsExactly("38", "50");
        assertThat(complete.rows()).noneMatch(row -> row.containsKey("more"));
        assertThatThrownBy(() -> history.execute(fixture.reading(), Map.of("types", types, "limit", BigDecimal.valueOf(1001))))
                .isInstanceOf(OperationFailure.class);
    }

    @Test
    void shouldGiveNoData_whenReadIsDeniedOrFails() throws Exception {
        var input = Map.<String, Object>of("types", List.of("WT"));
        when(measurements.getMeasurementByType(any(), anyInt(), anyList())).thenThrow(new IllegalStateException("FAKE detail"));
        assertThat(latest.execute(fixture.reading(), input)).isEqualTo(new OperationResult(OperationResult.State.FAILED, List.of(), null));

        fixture.deny("_measurement", "r");
        assertThat(latest.execute(fixture.reading(), input).state()).isEqualTo(OperationResult.State.DENIED);
        assertThat(history.execute(fixture.reading(), input).state()).isEqualTo(OperationResult.State.DENIED);
        assertThat(lookup.execute(fixture.reading(), input).state()).isEqualTo(OperationResult.State.DENIED);
        verify(measurements, times(1)).getMeasurementByType(any(), anyInt(), anyList());
    }

    private MeasurementType type(int id, String type, String instruction, String rule) {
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

    /** The rules are the ones that a new installation has. */
    private void clinicRules() {
        rule(4, "Numeric Value: 0 to 100", null, 0d, 100d, null, true, null);
        rule(6, "Blood Pressure", "[0-9]{2,3}/{1}[0-9]{2,3}", null, null, null, null, null);
        rule(8, "Integer: 1 to 5", null, 1d, 5d, 1, null, null);
        rule(11, "No Validations", null, 0d, 0d, 0, false, false);
        rule(12, "Yes/No/X", "YES|yes|Yes|Y|NO|no|No|N|X|x", 0d, 0d, 0, false, false);
        rule(13, "Date", null, null, null, null, null, true);
        rule(14, "Numeric Value greater than or equal to 0", null, 0d, 0d, 0, true, false);
    }

    private OperationResult save(String type, String value) throws Exception {
        when(measurements.addMeasurementUnlessStored(any(), any())).thenReturn(new Measurement(99));
        return fixture.write(append, Map.of("type", type, "value", value, "date", OperationFixture.TODAY));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "WT|4|0|true", "WT|4|100|true", "WT|4|100.0001|false", "WT|4|-1|false", "WT|4|1e1|false", "WT|4|eighty|false", "WT|4|0x1p3|false",
            "PAIN|8|5|true", "PAIN|8|6|false", "PAIN|8|2.5|false", "PAIN|8|x|false",
            "BP|6|120/80|true", "BP|6|80/120|false", "BP|6|301/80|false", "BP|6|120|false", "BP|6|120/80/70|false", "BP|11|120/80|true", "BP|11|high|false",
            "FTE|12|yes|true", "FTE|12|maybe|false", "FTE|12|yes no|false",
            "LMP|13|2026-02-28|true", "LMP|13|2026-02-30|false", "LMP|13|28/02/2026|false",
            "UO|14|0|true", "UO|14|2500|true", "UO|14|-5|false",
            "NOTE|11|anything at all|true", "NOTE||anything at all|true"})
    void shouldAcceptOnlyValues_thatRuleOfClinicAllows(String type, String rule, String value, boolean accepted) throws Exception {
        clinicRules();
        type(1, type, "as told", rule);

        if (accepted) {
            assertThat(save(type, value).rows()).containsExactly(Map.of("id", "99"));
        } else {
            assertThatThrownBy(() -> save(type, value)).isInstanceOf(OperationFailure.class).hasMessageStartingWith("FAKE " + type)
                    .extracting(Throwable::getMessage).asString().doesNotContain(value + " ");
            verify(measurements, never()).addMeasurementUnlessStored(any(), any());
        }
    }

    @ParameterizedTest
    @CsvSource({"WT,in kg,81.5,after breakfast", "PEFR,litres per minute,410,"})
    void shouldStoreConfiguredReading_forUnrelatedUses(String type, String instruction, String value, String comment) throws Exception {
        var configured = type(3, type, instruction, null);
        when(measurements.addMeasurementUnlessStored(any(), any())).thenReturn(new Measurement(12));
        var input = new HashMap<String, Object>(Map.of("type", type, "instruction", instruction, "value", value, "date", LocalDate.of(2026, 3, 1)));
        input.put("comments", comment);

        assertThat(fixture.write(append, input).rows()).containsExactly(Map.of("id", "12"));

        var stored = ArgumentCaptor.forClass(Measurement.class);
        var order = inOrder(types, measurements);
        order.verify(types).lockForMeasurementEntry(configured.getId());
        order.verify(measurements).addMeasurementUnlessStored(eq(fixture.user), stored.capture());
        var reading = stored.getValue();
        assertThat(List.of(reading.getType(), reading.getMeasuringInstruction(), reading.getDataField(), reading.getComments(), reading.getProviderNo()))
                .containsExactly(type, instruction, value, comment == null ? "" : comment, OperationFixture.USER);
        assertThat(reading.getDemographicId()).isEqualTo(OperationFixture.PATIENT);
        assertThat(reading.getAppointmentNo()).isEqualTo(55);
        assertThat(Row.day(reading.getDateObserved())).isEqualTo(LocalDate.of(2026, 3, 1));
    }

    @Test
    void shouldRefuseAmbiguousOrUnknownTypes_insteadOfGuessing() {
        var first = type(3, "WAIS", "in cm", "4");
        var second = type(4, "WAIS", "in inch", "4");
        when(types.findByType("WAIS")).thenReturn(List.of(first, second));

        assertThatThrownBy(() -> save("WAIS", "90")).isInstanceOf(OperationFailure.class).hasMessageContaining("more than one");
        assertThatThrownBy(() -> save("NONE", "90")).isInstanceOf(OperationFailure.class).hasMessageContaining("no measurement NONE");
        type(5, "WT", "in kg", "77");
        assertThatThrownBy(() -> save("WT", "90")).isInstanceOf(OperationFailure.class).hasMessageContaining("rule");
        verifyNoInteractions(measurements);
    }

    @Test
    void shouldTellClinician_whenSameReadingWasRemoved() {
        type(3, "WT", "in kg", null);
        when(measurements.addMeasurementUnlessStored(any(), any())).thenThrow(new MeasurementManager.ArchivedReadingConflict());

        assertThatThrownBy(() -> fixture.write(append, Map.of("type", "WT", "value", "80"))).isInstanceOf(OperationFailure.class).hasMessageContaining("removed");
    }

    @Test
    void shouldRefuseWrite_outsideSaveOrWithoutPrivilege() {
        type(3, "WT", "in kg", null);
        var input = Map.<String, Object>of("type", "WT", "value", "80");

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

        var result = lookup.execute(fixture.reading(), Map.of("types", List.of("PAIN", "UNKNOWN", "WT", "NOTE")));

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
        assertThat(values(latest.execute(fixture.reading(), Map.of("types", List.of("BP", "BP"), "instructions", List.of("standing", "")))))
                .containsExactly("110/70", "105/65");
    }

    @ParameterizedTest
    @ValueSource(strings = {"onOrBefore", "instructions", "types"})
    void shouldNotReadUnfiltered_whenBoundInputHasNoValue(String name) {
        chart(reading(1, "WT", "80", "in kg", "2026-01-05", "2026-01-05"));
        var input = new HashMap<String, Object>(Map.of("types", List.of("WT")));
        input.put(name, null);

        assertThatThrownBy(() -> latest.execute(fixture.reading(), input)).isInstanceOf(OperationFailure.class).hasMessage("Not available: " + name + " has no value.");
        verifyNoInteractions(measurements);
    }

    @Test
    void shouldRefuseReading_withoutItsDay() {
        type(3, "WT", "in kg", null);
        var input = new HashMap<String, Object>(Map.of("type", "WT", "value", "80"));

        assertThatThrownBy(() -> fixture.write(append, input)).isInstanceOf(OperationFailure.class).hasMessageContaining("date has no value");
        input.put("date", null);
        assertThatThrownBy(() -> fixture.write(append, input)).isInstanceOf(OperationFailure.class).hasMessageContaining("date has no value");
        verifyNoInteractions(measurements);
    }
}
