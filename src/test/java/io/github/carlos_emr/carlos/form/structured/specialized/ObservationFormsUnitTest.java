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
package io.github.carlos_emr.carlos.form.structured.specialized;

import io.github.carlos_emr.carlos.form.structured.service.FormBindingParser;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Regression coverage for the native measurement worksheet's sparse answer semantics. */
@Tag("unit")
@Tag("form")
class ObservationFormsUnitTest {
    private final Properties row = new Properties();
    private final HashSet<String> changed = new HashSet<>();
    private final List<String> errors = new ArrayList<>();

    private void amend(String json) {
        changed.clear();
        ObservationForms.apply(row, FormBindingParser.parseChanges(json), changed, errors);
    }

    @Test
    void independentNotesAndGroupsPreserveImportedFlagsDatesAndMissingValues() {
        row.setProperty("WHRValue", " 0.80 ");
        row.setProperty("WHRComments", "");
        row.setProperty("iExComments", "  rétine\r\n");
        row.setProperty("FTNeDate", "2020-04-01");
        row.setProperty("FTIsDate", "2020-04-02");
        row.setProperty("DMValue", "Y");
        amend("""
                {"value_plan_":"  Follow up\\nnext month  ","SmkDate":"2026-10-23",
                 "FTComments":"foot","iComments":"eye","value_iDiaValue_":false,"value_iDiaValue__2":true}
                """);
        assertThat(errors).isEmpty();
        assertThat(row).containsEntry("Plan", "  Follow up\nnext month  ").containsEntry("WHRValue", " 0.80 ")
                .containsEntry("WHRComments", "").doesNotContainKey("WHRDate")
                .containsEntry("iExComments", "  rétine\r\n").containsEntry("DMValue", "Y")
                .containsEntry("FTNeDate", "2020-04-01").containsEntry("FTIsDate", "2020-04-02")
                .containsEntry("iDiaValue", "no");
        for (String name : List.of("SmkS", "SmkH", "SmkC")) assertThat(row).containsEntry(name + "Date", "2026-10-23");
        for (String name : List.of("FTEx", "FTNe", "FTIs", "FTUl", "FTIn", "FTOt", "FTRe")) {
            assertThat(row).containsEntry(name + "Comments", "foot");
        }
        for (String name : List.of("iDia", "iHyp", "iOth", "iRef")) assertThat(row).containsEntry(name + "Comments", "eye");
        assertThat(changed).doesNotContain("iEx", "WHR");
    }

    @Test
    void peripheralVascularDiseaseEnablesOnlyFootAndClearIsDistinctFromNo() {
        amend("""
                {"value_PVDValue_":true,"value_FTExValue_":true,"value_FTExValue__2":false}
                """);
        assertThat(ObservationForms.enabled("FTNe", row)).isTrue();
        for (var key : List.of("HbA1", "iHyp", "DiaC")) assertThat(ObservationForms.enabled(key, row)).isFalse();
        assertThat(row).containsEntry("FTExValue", "yes");
        amend("""
                {"value_FTExValue_":false,"value_FTExValue__2":false}
                """);
        assertThat(row).doesNotContainKey("FTExValue");
        amend("""
                {"value_PVDValue_":false}
                """);
        assertThat(ObservationForms.enabled("FTNe", row)).isFalse();
        assertThat(errors).isEmpty();
    }

    @Test
    void importedCheckBoxAliasesEnableClinicalSectionsWithoutRewritingStoredCodes() {
        for (String code : List.of("on", "true", "1", "yes", "Y")) {
            row.setProperty("DMValue", code);
            assertThat(ObservationForms.enabled("HbA1", row)).isTrue();
            assertThat(ObservationForms.enabled("FTNe", row)).isTrue();
            assertThat(row).containsEntry("DMValue", code);
        }
        assertThat(ObservationForms.clinicalValue("DM", "on")).isEqualTo("yes");
        assertThat(ObservationForms.clinicalValue("PVD", "off")).isEqualTo("no");
        assertThat(ObservationForms.clinicalValue("WT", "1")).isEqualTo("1");
    }

    @Test
    void sharedExamDetailsDoNotActivateResultsOrReplaceRetainedHistory() {
        row.setProperty("FTNeValue", "yes");
        row.setProperty("iHypValue", "no");
        row.setProperty("iExComments", "  previous eye exam  ");
        amend("""
                {"FTDate":"2026-03-01","FTComments":"foot review","iDate":"2026-03-02","iComments":"eye review"}
                """);
        assertThat(errors).isEmpty();
        assertThat(changed).isEmpty();
        for (String type : List.of("FTEx", "FTNe", "FTIs", "FTUl", "FTIn", "FTOt", "FTRe")) {
            assertThat(row).containsEntry(type + "Date", "2026-03-01").containsEntry(type + "Comments", "foot review");
        }
        for (String type : List.of("iDia", "iHyp", "iOth", "iRef")) {
            assertThat(row).containsEntry(type + "Date", "2026-03-02").containsEntry(type + "Comments", "eye review");
        }
        assertThat(row).containsEntry("FTNeValue", "yes").containsEntry("iHypValue", "no")
                .containsEntry("iExComments", "  previous eye exam  ").doesNotContainKeys("DMValue", "PVDValue");
    }

    @Test
    void onlyTheFinalDiagnosisStateDeterminesWhichMeasurementsNeedValidation() {
        amend("""
                {"iDate":"2026-03-01","FTComments":"foot","value_PVDValue_":true}
                """);
        assertThat(changed).contains("PVD", "FTNe").doesNotContain("iDia");
        amend("""
                {"iComments":"eye","value_DMValue_":true,"value_PVDValue_":false}
                """);
        assertThat(changed).contains("iDia", "iRef");
        amend("""
                {"iComments":"new eye","value_DMValue_":false,"FTComments":"new foot"}
                """);
        assertThat(changed).containsExactly("DM");
        assertThat(row).doesNotContainKey("FTNeDate").containsEntry("iHypDate", "2026-03-01");
        assertThat(errors).isEmpty();
    }

    @Test
    void changingDiagnosesAndPlanPreservesDifferentMemberDatesAndComments() {
        row.setProperty("FTExComments", "  foot one  ");
        row.setProperty("FTNeComments", "foot two");
        row.setProperty("FTNeDate", "2026-02-01");
        row.setProperty("FTIsDate", "2026-02-03");
        row.setProperty("iDiaComments", "eye one");
        row.setProperty("iHypComments", "eye two");
        row.setProperty("iExComments", "legacy");
        var expected = new Properties();
        expected.putAll(row);
        expected.setProperty("Plan", "unrelated");
        amend("{\"value_DMValue_\":true,\"value_PVDValue_\":true}");
        amend("{\"value_DMValue_\":false,\"value_PVDValue_\":false,\"value_plan_\":\"unrelated\"}");
        assertThat(row).isEqualTo(expected);
        assertThat(errors).isEmpty();
    }

    @Test
    void inactiveResultsRemainForbiddenEvenAlongsideValidSupportFields() {
        for (String invalid : List.of(
                "{\"iComments\":\"eye\",\"value_iDiaValue_\":true,\"value_iDiaValue__2\":false}",
                "{\"value_FTNeValue_\":false,\"value_FTNeValue__2\":true,\"FTComments\":\"foot\"}",
                "{\"iDate\":\"2026-02-01\",\"value_HbA1Date_\":\"2026-02-01\"}",
                "{\"value_DiaCValue_\":true,\"iComments\":\"eye\"}")) {
            assertThatThrownBy(() -> amend(invalid)).isInstanceOf(IllegalArgumentException.class);
        }
        amend("{\"FTDate\":\"2025-02-29\",\"iComments\":\"" + "a".repeat(256) + "\"}");
        assertThat(errors).hasSize(2);
    }

    @Test
    void rejectMalformedHiddenAndInactiveAnswers() {
        for (String invalid : List.of("{\"value_FTNeValue_\":true}", "{\"value_iExValue_\":true}",
                "{\"value_WHRValue_\":\"1\"}", "{\"value_HbA1Comments_\":\"inactive\"}", "{\"value_DMValue_\":\"yes\"}",
                "{\"value_DpScValue_\":true,\"value_DpScValue__2\":true}", "{\"value_HTValue_\":\"x\\ny\"}",
                "{\"provider_no\":\"123\"}", "{\"value_DMValue_\":true,\"value_DMValue_\":false}")) {
            assertThatThrownBy(() -> amend(invalid)).isInstanceOf(IllegalArgumentException.class);
        }
    }

    @Test
    void flagImpossibleCalendarDatesOverlongMeasurementsAndInconsistentFindings() {
        assertThat(ObservationForms.date("2024-02-29")).isTrue();
        for (String invalid : List.of("2024-02-30", "2026-01-01 extra", "0000-12-10", "01/04/2026", "")) {
            assertThat(ObservationForms.date(invalid)).isFalse();
        }
        amend("""
                {"value_DMValue_":true,"value_FTExValue_":false,"value_FTExValue__2":true,
                 "value_FTUlValue_":true,"value_FTUlValue__2":false,
                 "value_BPValue_":"12345678901","value_HbA1Date_":"2026-02-29"}
                """);
        assertThat(errors).hasSize(3);
        assertThat(row).containsEntry("BPValue", "12345678901").containsEntry("HbA1Date", "2026-02-29");
    }
}
