/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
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
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.casemgmt.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNoteExt;
import io.github.carlos_emr.carlos.provider.web.CppPreferencesUIBean;

/**
 * The details a provider's CPP preferences add after a CPP note
 * ({@link CppNoteDetails#getCppAdditionalData}), shown by the legacy CPP boxes
 * ({@code viewNotes.jsp}) and ChartSpace's history boxes. Every issue separates its fields with
 * a space; a single field reads as it always has.
 *
 * @since 2026-12-16
 */
@Tag("unit")
@DisplayName("CPP note details")
class CppNoteDetailsUnitTest {

    private static final long NOTE = 41L;

    private static final List<CaseManagementNoteExt> EXTS = List.of(
            dateExt("Start Date", "2015-06-01"), dateExt("Resolution Date", "2020-01-01"),
            textExt("Treatment", "FAKE statin"), textExt("Relationship", "FAKE sibling"));

    private static CaseManagementNoteExt dateExt(String key, String date) {
        CaseManagementNoteExt ext = new CaseManagementNoteExt();
        ext.setNoteId(NOTE);
        ext.setKeyVal(key);
        ext.setDateValue(java.sql.Date.valueOf(date));
        return ext;
    }

    private static CaseManagementNoteExt textExt(String key, String value) {
        CaseManagementNoteExt ext = new CaseManagementNoteExt();
        ext.setNoteId(NOTE);
        ext.setKeyVal(key);
        ext.setValue(value);
        return ext;
    }

    private static CppPreferencesUIBean prefs() {
        CppPreferencesUIBean prefs = mock(CppPreferencesUIBean.class);
        when(prefs.getEnable()).thenReturn("on");
        return prefs;
    }

    /** The formatter {@code viewNotes.jsp} and ChartSpace call. */
    private static String details(String issueCode, CppPreferencesUIBean prefs) {
        return CppNoteDetails.getCppAdditionalData(NOTE, "0;" + issueCode, EXTS, prefs);
    }

    @Test
    @DisplayName("should separate the Risk Factors start and resolution dates")
    void shouldSeparateFields_forRiskFactors() {
        CppPreferencesUIBean prefs = prefs();
        when(prefs.getRiskFactorsStartDate()).thenReturn("on");
        when(prefs.getRiskFactorsResDate()).thenReturn("on");

        assertThat(details("RiskFactors", prefs)).isEqualTo(" (Start Date:2015-06-01 Resolution Date:2020-01-01)");
    }

    @Test
    @DisplayName("should separate the Other Meds start and resolution dates")
    void shouldSeparateFields_forOtherMeds() {
        CppPreferencesUIBean prefs = prefs();
        when(prefs.getOtherMedsStartDate()).thenReturn("on");
        when(prefs.getOtherMedsResDate()).thenReturn("on");

        assertThat(details("OMeds", prefs)).isEqualTo(" (Start Date:2015-06-01 Resolution Date:2020-01-01)");
    }

    @Test
    @DisplayName("should separate every Family History field")
    void shouldSeparateFields_forFamilyHistory() {
        CppPreferencesUIBean prefs = prefs();
        when(prefs.getFamilyHistoryStartDate()).thenReturn("on");
        when(prefs.getFamilyHistoryResDate()).thenReturn("on");
        when(prefs.getFamilyHistoryTreatment()).thenReturn("on");
        when(prefs.getFamilyHistoryRelationship()).thenReturn("on");

        assertThat(details("FamHistory", prefs)).isEqualTo(" (Start Date:2015-06-01 Resolution Date:2020-01-01"
                + " Treatment:FAKE statin Relationship:FAKE sibling)");
    }

    @Test
    @DisplayName("should keep a single field exactly as before, with no leading separator")
    void shouldKeepSingleField_withoutSeparator() {
        CppPreferencesUIBean risk = prefs();
        when(risk.getRiskFactorsStartDate()).thenReturn("off");
        when(risk.getRiskFactorsResDate()).thenReturn("on");
        assertThat(details("RiskFactors", risk)).isEqualTo(" (Resolution Date:2020-01-01)");

        CppPreferencesUIBean family = prefs();
        when(family.getFamilyHistoryStartDate()).thenReturn("off");
        when(family.getFamilyHistoryResDate()).thenReturn("off");
        when(family.getFamilyHistoryTreatment()).thenReturn("off");
        when(family.getFamilyHistoryRelationship()).thenReturn("on");
        assertThat(details("FamHistory", family)).isEqualTo(" (Relationship:FAKE sibling)");
    }

    /** Preferences with exactly the named fields on and every other field of these issues off. */
    private static CppPreferencesUIBean only(String... fields) {
        CppPreferencesUIBean prefs = prefs();
        java.util.Set<String> on = java.util.Set.of(fields);
        when(prefs.getRiskFactorsStartDate()).thenReturn(on.contains("riskStart") ? "on" : "off");
        when(prefs.getRiskFactorsResDate()).thenReturn(on.contains("riskRes") ? "on" : "off");
        when(prefs.getOtherMedsStartDate()).thenReturn(on.contains("medsStart") ? "on" : "off");
        when(prefs.getOtherMedsResDate()).thenReturn(on.contains("medsRes") ? "on" : "off");
        when(prefs.getFamilyHistoryStartDate()).thenReturn(on.contains("famStart") ? "on" : "off");
        when(prefs.getFamilyHistoryResDate()).thenReturn(on.contains("famRes") ? "on" : "off");
        when(prefs.getFamilyHistoryTreatment()).thenReturn(on.contains("famTreatment") ? "on" : "off");
        when(prefs.getFamilyHistoryRelationship()).thenReturn(on.contains("famRelationship") ? "on" : "off");
        return prefs;
    }

    @Test
    @DisplayName("should start with a later field, without a leading separator")
    void shouldOmitLeadingSeparator_whenOnlyLaterFieldChosen() {
        assertThat(details("RiskFactors", only("riskRes"))).isEqualTo(" (Resolution Date:2020-01-01)");
        assertThat(details("OMeds", only("medsRes"))).isEqualTo(" (Resolution Date:2020-01-01)");
        assertThat(details("FamHistory", only("famRes"))).isEqualTo(" (Resolution Date:2020-01-01)");
        assertThat(details("FamHistory", only("famTreatment"))).isEqualTo(" (Treatment:FAKE statin)");
        assertThat(details("FamHistory", only("famRelationship"))).isEqualTo(" (Relationship:FAKE sibling)");
    }

    @Test
    @DisplayName("should show only the first field, unseparated, when it is the only one chosen")
    void shouldShowFirstFieldAlone_whenOnlyStartDateChosen() {
        for (String[] issue : new String[][]{{"RiskFactors", "riskStart"}, {"OMeds", "medsStart"},
                {"FamHistory", "famStart"}}) {
            assertThat(details(issue[0], only(issue[1]))).as(issue[0]).isEqualTo(" (Start Date:2015-06-01)");
        }
    }

    @Test
    @DisplayName("should separate every chosen Family History field, skipping unchosen ones")
    void shouldSeparateChosenFields_forFamilyHistory() {
        assertThat(details("FamHistory", only("famStart", "famRes", "famTreatment", "famRelationship")))
                .isEqualTo(" (Start Date:2015-06-01 Resolution Date:2020-01-01"
                        + " Treatment:FAKE statin Relationship:FAKE sibling)");
        assertThat(details("FamHistory", only("famTreatment", "famRelationship")))
                .isEqualTo(" (Treatment:FAKE statin Relationship:FAKE sibling)");
        assertThat(details("FamHistory", only("famStart", "famRelationship")))
                .isEqualTo(" (Start Date:2015-06-01 Relationship:FAKE sibling)");
        assertThat(details("FamHistory", only())).as("nothing chosen").isEmpty();
    }

    @Test
    @DisplayName("should add nothing when the preferences are off")
    void shouldAddNothing_whenPreferencesOff() {
        CppPreferencesUIBean prefs = mock(CppPreferencesUIBean.class);
        when(prefs.getEnable()).thenReturn("off");

        assertThat(details("RiskFactors", prefs)).isEmpty();
    }
}
