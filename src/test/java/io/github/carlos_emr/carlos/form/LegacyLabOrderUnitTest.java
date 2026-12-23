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
package io.github.carlos_emr.carlos.form;

import io.github.carlos_emr.carlos.commn.dao.FrmLabReqPreSetDao;
import io.github.carlos_emr.carlos.commn.model.FrmLabReqPreSet;
import io.github.carlos_emr.carlos.form.structured.model.FormBindings;
import io.github.carlos_emr.carlos.form.structured.model.FormBindings.Field;
import io.github.carlos_emr.carlos.form.structured.model.FormBindings.Kind;
import io.github.carlos_emr.carlos.form.structured.service.LabOrderPresets;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.ParameterizedTest;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@Tag("unit")
@Tag("form")
class LegacyLabOrderUnitTest {
    private final FrmLabReqPreSetDao dao = mock(FrmLabReqPreSetDao.class);

    private static final class Row extends FrmLabReqPreSet {
        private static final long serialVersionUID = 1L;

        Row(String key, String value) {
            setPropertyName(key);
            setPropertyValue(value);
        }
    }

    @Test
    void partialBirthDateRetainsOnlyPlausiblePartsWithoutGuessingTheYear() {
        for (String year : List.of("0000", "19XX", "123")) {
            assertThat(LegacyLabOrder.birthDateForPrint(null, year, "1", "1")).isEmpty();
        }
        for (String birth : List.of("2019-02-29", "2020-02/29", "not a date")) {
            assertThat(LegacyLabOrder.birthDateForPrint(birth, null, null, null)).isEmpty();
        }
        assertThat(LegacyLabOrder.birthDateForPrint(null, null, "13", null)).isEmpty();
        assertThat(LegacyLabOrder.birthDateForPrint(null, null, null, "32")).isEmpty();
        assertThat(LegacyLabOrder.birthDateForPrint(null, "", "02", "29")).contains(
                Map.of("patientBirthYear", "", "patientBirthMth", "02", "patientBirthDay", "29"));
        assertThat(LegacyLabOrder.birthDateForPrint(null, "1998", "", "")).contains(
                Map.of("patientBirthYear", "1998", "patientBirthMth", "", "patientBirthDay", ""));
        assertThat(LegacyLabOrder.birthDateForPrint(null, "", "02", "31")).isEmpty();
        assertThat(LegacyLabOrder.birthDateForPrint("", null, "4", "31")).isEmpty();
    }

    /** A lenient calendar makes 1979/12/21 of the first one. */
    @ParameterizedTest
    @CsvSource(nullValues = "NULL", value = {"1980, 00, 21", "1980, 05, 00", "0000, 00, 00", "0000, 05, 01", "1980, 13, 01", "1990, 02, 30", "1980, --, 21",
            "'', 05, 01", "1980, '', 01", "1980, 05, ' '", "NULL, 05, 01", "1980, NULL, 01", "1980, 05, NULL", "80, 05, 01", "-1980, 05, 01"})
    void shouldGiveNoBirthDate_whenThePartsAreNoDayOfTheCalendar(String year, String month, String day) {
        assertThat(LegacyLabOrder.birthDate(year, month, day)).isEmpty();
    }

    @Test
    void shouldGiveTheBirthDate_forADayOfTheCalendar() {
        assertThat(LegacyLabOrder.birthDate("1980", "05", "01")).isEqualTo("1980/05/01");
        assertThat(LegacyLabOrder.birthDate(" 2000 ", "2", "29 ")).isEqualTo("2000/02/29");
    }

    @Test
    void shouldGiveThreeEmptyParts_whenTheBirthDateIsNotComplete() {
        for (String birth : new String[] {null, "", "  ", " / / ", "1980", "1980/05", "1980/05/", "//", "1980/05/01/2", "FAKE"}) {
            assertThat(LegacyLabOrder.birthDateParts(birth)).as("birth date '%s'", birth).containsExactly("", "", "");
        }
        assertThat(LegacyLabOrder.birthDateParts("1980/05/01")).containsExactly("1980", "05", "01");
        assertThat(LegacyLabOrder.birthDateParts(" 1980-5-1 ")).containsExactly("1980", "5", "1");
    }

    @Test
    void dateReviewAcceptsTheJspDateFormatAndLeavesConflictingHistoryIntact() {
        for (String form : List.of("LabReq07", "LabReq10")) {
            var history = new Properties();
            history.setProperty("birthDate", "2020/04/03");
            history.setProperty("patientBirthMth", "4");
            assertThat(new LegacyLabOrder(form, 3, history, false, false, "ignored", dao).warnings()).isEmpty();
            history.setProperty("patientBirthYear", "1980");
            var saved = new LegacyLabOrder(form, 3, history, false, false, "ignored", dao);
            assertThat(saved.warnings()).singleElement().asString().contains("birth date");
            assertThat(saved.values()).isEqualTo(history);
        }
        verifyNoInteractions(dao);
    }

    @Test
    void historical2010SexDiscrepanciesWarnWithoutApplyingPresetsOrReplacingTheMarker() {
        var history = new Properties();
        history.setProperty("sex", "F");
        history.setProperty("male", "checked='checked'");
        var saved = new LegacyLabOrder("LabReq10", 3, history, false, false, "ignored", dao);
        assertThat(saved.warnings()).singleElement().asString().contains("sex fields", "conflict");
        assertThat(saved.values()).isEqualTo(history);
        history.setProperty("sex", "X");
        var unconfirmed = new LegacyLabOrder("LabReq10", 3, history, false, false, "ignored", dao);
        assertThat(unconfirmed.warnings()).singleElement().asString().contains("cannot be verified");
        assertThat(unconfirmed.values()).isEqualTo(history);
        verifyNoInteractions(dao);
    }

    @Test
    void vitaminDCoverageIsAPatientDecisionEvenWhenAClinicPresetSpecifiesIt() {
        for (String field : List.of("vitd_insured", "vitd_uninsured")) {
            when(dao.findActiveByLabType(field)).thenReturn(List.of(
                    new Row(field, "checked"), new Row("b_vitaminB12", "checked")));
            var order = new LegacyLabOrder("LabReq10", 0, new Properties(), false, false, field, dao);
            assertThat(order.values()).doesNotContainKeys("vitd_insured", "vitd_uninsured")
                    .containsEntry("b_vitaminB12", "checked='checked'");
            assertThat(order.warnings()).singleElement().asString().contains("Vitamin D", "coverage manually");
            var history = new Properties();
            history.setProperty(field, "checked='checked'");
            var saved = new LegacyLabOrder("LabReq10", 3, history, false, false, field, dao);
            assertThat(saved.values()).containsExactlyEntriesOf(history);
            assertThat(saved.warnings()).isEmpty();
        }
    }

    @Test
    void shouldPromptOnlyOncePerTest_whenPresetsOrHandoffsContainCoverageFlags() {
        for (String edition : List.of("LabReq07", "LabReq10")) {
            for (String test : List.of("psa", "vitd")) {
                String covered = test + "_insured";
                String selfPay = test + "_uninsured";
                var draft = new Properties();
                draft.setProperty(covered, "checked='checked'");
                draft.setProperty(selfPay, "on");
                var handoff = new LegacyLabOrder(edition, 0, draft, true, true, null, dao);
                assertThat(handoff.values().getProperty(covered, "")).isEmpty();
                assertThat(handoff.values().getProperty(selfPay, "")).isEmpty();
                assertThat(handoff.warnings()).hasSize(1);
                assertThat(draft.getProperty(covered)).isEqualTo("checked='checked'");
                when(dao.findActiveByLabType(edition)).thenReturn(List.of(new Row(covered, "1"), new Row(selfPay, "on")));
                var preset = new LegacyLabOrder(edition, 0, new Properties(), false, false, edition, dao);
                assertThat(preset.values()).doesNotContainKeys(covered, selfPay);
                assertThat(preset.warnings()).hasSize(1);
                boolean supported = !test.equals("vitd") || edition.equals("LabReq10");
                String expected = supported ? "coverage manually" : "unavailable";
                assertThat(preset.warnings().getFirst()).contains(expected);
                assertThat(handoff.warnings().getFirst()).contains(expected);
                var history = new LegacyLabOrder(edition, 3, draft, false, false, null, dao);
                assertThat(history.values()).containsExactlyEntriesOf(draft);
                assertThat(history.warnings()).hasSize(supported ? 1 : 0);
            }
        }
    }

    @Test
    void shouldLeaveBothBoxesBlank_whenACoveragePresetIsOffOrUnknown() {
        for (String value : List.of("", "off", "0", "unexpected")) {
            when(dao.findActiveByLabType("request")).thenReturn(List.of(new Row("vitd_insured", value)));
            var order = new LegacyLabOrder("LabReq10", 0, new Properties(), false, false, "request", dao);
            assertThat(order.values()).doesNotContainKeys("vitd_insured", "vitd_uninsured");
            assertThat(order.warnings()).hasSize("unexpected".equals(value) ? 1 : 0);
        }
    }

    @Test
    void appliesAllOntarioLabPresetsToNewOrdersWithoutDiscardingConflicts() throws IOException {
        String sql = Files.readString(Path.of("database/mysql/migration/on/V1.0.2__on_data.sql"));
        int start = sql.indexOf("INSERT INTO `frm_labreq_preset` VALUES");
        var tuples = Pattern.compile("\\(\\d+,'(\\w+)','(\\w+)','([^']*)',1\\)")
                .matcher(sql.substring(start, sql.indexOf(';', start)));
        var presets = new HashMap<String, List<FrmLabReqPreSet>>();
        int count = 0;
        while (tuples.find()) {
            presets.computeIfAbsent(tuples.group(1), _ -> new ArrayList<>())
                    .add(new Row(tuples.group(2), tuples.group(3).replace("\\n", "\n")));
            count++;
        }
        assertThat(count).isEqualTo(193);
        presets.forEach((key, rows) -> when(dao.findActiveByLabType(key)).thenReturn(rows));

        var aliases = Pattern.compile("formlabreq(07|10)\\.jsp\\?labType=(\\w+)&").matcher(sql);
        var totals = new HashMap<String, Integer>();
        while (aliases.find()) {
            String edition = "LabReq" + aliases.group(1);
            String preset = aliases.group(2);
            totals.merge(edition, 1, Integer::sum);
            var order = new LegacyLabOrder(edition, 0, new Properties(), false, false, preset, dao);
            var controls = LegacyLabOrder.controls(edition);
            var fields = controls.entrySet().stream().map(entry ->
                    new FormBindings.Field(entry.getKey(), entry.getValue(), 1, false, null, List.of())).toList();
            var bindings = new FormBindings(edition, "legacy", fields, List.of());
            var projection = LabOrderPresets.resolve(dao, 0, preset, bindings, controls.keySet());
            assertThat(projection.warnings()).isEqualTo(order.warnings());
            assertThat(order.warnings()).as(preset).hasSize(Set.of("Fatigue", "AHEf").contains(preset) ? 1 : 0);
            for (var row : presets.get(preset)) {
                String name = row.getPropertyName();
                String value = row.getPropertyValue();
                if ("Fatigue".equals(preset) && "o_otherTests1".equals(name)
                        || "AHEf".equals(preset) && "m_chlamydia".equals(name)) {
                    assertThat(order.warnings().getFirst()).contains(value);
                    assertThat(order.values()).doesNotContainKey(name);
                    assertThat(projection.defaults().flags()).doesNotContainKey(name);
                    assertThat(projection.defaults().columns()).doesNotContainKey(name);
                } else if ("checked".equals(value)) {
                    assertThat(order.values()).as(preset).containsEntry(name, "checked='checked'");
                    assertThat(projection.defaults().flags()).containsEntry(name, true);
                    totals.merge("flags", 1, Integer::sum);
                } else {
                    assertThat(order.values()).as(preset).containsEntry(name, value);
                    assertThat(projection.defaults().columns()).containsEntry(name, value);
                    totals.merge("text", 1, Integer::sum);
                }
            }
        }
        assertThat(totals).isEqualTo(Map.of("LabReq07", 28, "LabReq10", 27, "flags", 209, "text", 119));
    }

    @Test
    void neverLoadsDefaultsForHistoricalOrdersOrChangesSessionValues() {
        var original = new Properties();
        original.setProperty("aci", "  Original\n\t");
        original.setProperty("b_glucose", "");
        for (String edition : List.of("LabReq", "LabReq07", "LabReq10")) {
            var order = new LegacyLabOrder(edition, 45, original, true, true, "AHEf", dao);
            assertThat(order.values()).isNotSameAs(original).isEqualTo(original);
            assertThat(order.warnings()).isEmpty();
            assertThat(LabOrderPresets.resolve(dao, 45, "Acne", LegacyLabOrder.controls(edition))
                    .defaults().flags()).isEmpty();
        }
        verifyNoInteractions(dao);
    }

    @Test
    void acceptsPrenatalCheckboxEncodingOnDetachedDraftOnlyAndWarnsOfMissingDraft() {
        var draft = new Properties();
        draft.setProperty("h_cbc", "checked=\"checked\"");
        draft.setProperty("b_ferritin", "checked");
        draft.setProperty("m_urine", "checked='checked'");
        draft.setProperty("i_repeatPrenatalAntibodies", "on");
        draft.setProperty("o_otherTests1", "  Hb Electrophoresis");
        var order = new LegacyLabOrder("LabReq10", 0, draft, true, true, null, dao);
        assertThat(order.warnings()).isEmpty();
        for (String key : List.of("h_cbc", "b_ferritin", "m_urine", "i_repeatPrenatalAntibodies")) {
            assertThat(order.values()).containsEntry(key, "checked='checked'");
        }
        assertThat(order.values()).containsEntry("o_otherTests1", "  Hb Electrophoresis");
        assertThat(draft).containsEntry("h_cbc", "checked=\"checked\"").containsEntry("b_ferritin", "checked");
        assertThat(new LegacyLabOrder("LabReq07", 0, draft, true, true, "Acne", dao).warnings()).hasSize(1);
        assertThat(new LegacyLabOrder("LabReq07", 0, new Properties(), true, false, null, dao).warnings()).hasSize(1);
        verifyNoInteractions(dao);
    }

    @Test
    void preservesStandardNarrativeAndDoesNotApplyUnknownOrForeignFields() {
        String text = "\n  Test α  \t";
        when(dao.findActiveByLabType("Local")).thenReturn(List.of(new Row("otherTest", text),
                new Row("h_hematocrit", "checked"), new Row("h_hematocrit", "checked"),
                new Row("provider_no", "136"), new Row("ohip", "checked"), new Row("m_other", "a\nb")));
        var order = new LegacyLabOrder("LabReq", 0, new Properties(), false, false, "Local", dao);
        assertThat(order.values()).hasSize(2).containsEntry("otherTest", text)
                .containsEntry("h_hematocrit", "checked='checked'");
        assertThat(order.warnings()).hasSize(3);
        assertThat(new LegacyLabOrder("LabReq", 0, new Properties(), false, false, "empty", dao)
                .warnings()).hasSize(1);
        var emptyBindings = new FormBindings("legacy", "one", List.of(), List.of());
        var reservedKeys = Set.of("provider_no");
        assertThatThrownBy(() -> LabOrderPresets.resolve(dao, 0, "Local", emptyBindings, reservedKeys))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void shouldPreservePartialDatesAndWarnAboutUnknownChartCodes_whenReviewingHistoricalAnswers() {
        for (String year : List.of("", "2020")) {
            assertThat(LegacyLabOrder.birthDateForPrint(null, year, "6", ""))
                    .contains(Map.of("patientBirthYear", year, "patientBirthMth", "6", "patientBirthDay", ""));
        }
        for (String date : List.of("", " ")) {
            assertThat(LegacyLabOrder.birthDateForPrint(date, "2020", "6", "3")).isPresent();
        }
        for (String field : List.of("male", "female")) {
            var original = new Properties();
            original.setProperty(field, "?");
            var order = new LegacyLabOrder("LabReq10", 5, original, false, false, null, dao);
            assertThat(order.values()).containsExactlyEntriesOf(original);
            assertThat(order.warnings()).singleElement().asString().contains("sex fields", "conflict");
        }
        verifyNoInteractions(dao);
    }

    @Test
    void shouldRejectUnknownEditionsOrUnsafeControls_beforeLoadingAPreset() {
        assertThatThrownBy(() -> LegacyLabOrder.controls("LabReqUnrecognized"))
                .isInstanceOf(IllegalArgumentException.class);
        for (var field : List.of(new Field("protected", Kind.TEXT, 1, true, null, List.of()),
                new Field("group", Kind.CHECKBOX, 1, false, "pair", List.of()),
                new Field("menu", Kind.SELECT, 1, false, null, List.of("A", "B")))) {
            var bindings = new FormBindings("legacy", "one", List.of(field), List.of());
            var allowedKeys = Set.of(field.key());
            assertThatThrownBy(() -> LabOrderPresets.resolve(dao, 0, "Local", bindings, allowedKeys))
                    .isInstanceOf(IllegalArgumentException.class);
            assertThat(LabOrderPresets.resolve(dao, 0, null, bindings, Set.of()).warnings()).isEmpty();
        }
        verifyNoInteractions(dao);
    }

    @Test
    void shouldHonorExplicitOffValuesAndRejectLineBreaks_whenReadingSingleLineControls() {
        when(dao.findActiveByLabType("Local")).thenReturn(List.of(new Row("h_hematocrit", "off"),
                new Row("m_other", "a\rb")));
        var order = new LegacyLabOrder("LabReq", 0, new Properties(), false, false, "Local", dao);
        assertThat(order.values()).containsEntry("h_hematocrit", "").doesNotContainKey("m_other");
        assertThat(order.warnings()).singleElement().asString().contains("Invalid default");
    }

    @Test
    void optsInOnlyTheSelectedTextColumnsForUntrimmedReopenAndPrint() throws SQLException {
        ResultSet rs = mock(ResultSet.class);
        String exact = " \t\n  Review note\r\n \t";
        when(rs.getString(1)).thenReturn(exact);
        var lab = new FrmRecordHelp(Set.of("aci", "copyAddress"));
        assertThat(lab.readText(rs, 1, "aci")).isEqualTo(exact);
        assertThat(lab.readText(rs, 1, "copyAddress")).isEqualTo(exact);
        assertThat(lab.readText(rs, 1, "patientName")).isEqualTo("Review note");
        assertThat(new FrmRecordHelp().readText(rs, 1, "aci")).isEqualTo("Review note");
        assertThat(lab.readText(rs, 2, "aci")).isEmpty();
    }
}
