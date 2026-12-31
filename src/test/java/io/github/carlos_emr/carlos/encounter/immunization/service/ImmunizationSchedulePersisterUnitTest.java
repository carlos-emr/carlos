/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.encounter.immunization.service;

import io.github.carlos_emr.carlos.commn.dao.ConfigImmunizationDao;
import io.github.carlos_emr.carlos.commn.dao.ImmunizationsDao;
import io.github.carlos_emr.carlos.commn.model.ConfigImmunization;
import io.github.carlos_emr.carlos.commn.model.Immunizations;
import io.github.carlos_emr.carlos.encounter.immunization.service.ImmunizationSchedulePersister.Outcome;
import io.github.carlos_emr.carlos.util.UtilMisc;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** The FAKE patient has version 5 of a schedule, and the clinic has the FAKE set 11. */
@Tag("unit")
@Tag("prevention")
@DisplayName("Text of an immunization schedule")
class ImmunizationSchedulePersisterUnitTest {

    private static final int PATIENT = 900001;
    private static final String AUTHOR = "999998";
    private static final String ONE_SET = "<immunizations><immunizationSet name=\"FAKE first\">"
            + "<row name=\"FAKE vaccine\"><cell index=\"0\"/></row></immunizationSet></immunizations>";

    private final ImmunizationsDao schedules = mock(ImmunizationsDao.class);
    private final ConfigImmunizationDao sets = mock(ConfigImmunizationDao.class);
    private final ImmunizationSchedulePersister persister = new ImmunizationSchedulePersister(schedules, sets);

    @BeforeEach
    void open() {
        ConfigImmunization set = new ConfigImmunization();
        set.setXmlDoc("<immunizationSet name=\"FAKE set\" headers=\"true\"><columnList/><rowList/></immunizationSet>");
        when(sets.find(Integer.valueOf(11))).thenReturn(set);
        when(schedules.replaceCurrent(any(), any(), any(), anyInt())).thenReturn(true);
        store(5, ONE_SET);
    }

    private void store(Integer version, String text) {
        Immunizations current = new Immunizations();
        current.setId(version);
        current.setImmunizations(text);
        when(schedules.findCurrentByDemographicNo(PATIENT)).thenReturn(List.of(current));
    }

    private String stored(int replacedVersion) {
        ArgumentCaptor<String> text = ArgumentCaptor.forClass(String.class);
        verify(schedules).replaceCurrent(eq(PATIENT), eq(AUTHOR), text.capture(), eq(replacedVersion));
        return text.getValue();
    }

    private void assertNothingStored() {
        verify(schedules, never()).replaceCurrent(any(), any(), any(), anyInt());
    }

    private String save(Map<String, String> fields) {
        assertThat(persister.save(PATIENT, AUTHOR, 5, fields::get)).isEqualTo(Outcome.STORED);
        return stored(5);
    }

    // Sets of the clinic

    @Test
    void shouldAddCopiesAtTheEnd_ofTheSchedule() {
        assertThat(persister.addSets(PATIENT, AUTHOR, List.of(11, 11))).isEqualTo(Outcome.STORED);

        assertThat(stored(5)).containsSubsequence("name=\"FAKE first\"", "name=\"FAKE set\"", "name=\"FAKE set\"",
                "</immunizations>");
    }

    @Test
    void shouldBeginTheSchedule_ofAPatientWithoutOne() {
        when(schedules.findCurrentByDemographicNo(PATIENT)).thenReturn(List.of());

        assertThat(persister.addSets(PATIENT, AUTHOR, List.of(11))).isEqualTo(Outcome.STORED);

        assertThat(stored(0)).contains("<immunizations><immunizationSet").contains("name=\"FAKE set\"");
    }

    @Test
    void shouldAddNothing_whenOneSetIsUnknown() {
        assertThat(persister.addSets(PATIENT, AUTHOR, List.of(11, 12))).isEqualTo(Outcome.UNKNOWN_SET);
        assertNothingStored();
    }

    // Deleted sets

    @Test
    void shouldMarkOnlyTheNamedSet_asDeleted() {
        store(5, "<immunizations><immunizationSet name=\"FAKE 0\"/><immunizationSet name=\"FAKE 1\"/></immunizations>");

        assertThat(persister.markSet(PATIENT, AUTHOR, 5, 1, true)).isEqualTo(Outcome.STORED);

        assertThat(stored(5)).contains("<immunizationSet name=\"FAKE 0\"/>", "status=\"deleted\"");
    }

    @Test
    void shouldTakeTheMarkAway_whenTheSetIsRestored() {
        store(5, "<immunizations><immunizationSet name=\"FAKE 0\" status=\"deleted\"/></immunizations>");

        assertThat(persister.markSet(PATIENT, AUTHOR, 5, 0, false)).isEqualTo(Outcome.STORED);

        assertThat(stored(5)).contains("<immunizationSet name=\"FAKE 0\"/>").doesNotContain("status");
    }

    @ParameterizedTest
    @ValueSource(ints = {-1, 1})
    void shouldMarkNothing_whenTheScheduleHasNoSuchSet(int set) {
        assertThat(persister.markSet(PATIENT, AUTHOR, 5, set, true)).isEqualTo(Outcome.UNKNOWN_SET);
        assertNothingStored();
    }

    // Versions

    @ParameterizedTest
    @CsvSource(nullValues = "NULL", value = {"9,<immunizations/>", "NULL,<immunizations/>", "5,NULL"})
    void shouldChangeNothing_whenTheUserHasSeenAnotherVersion(Integer version, String text) {
        store(version, text);
        assertNothingChanged();
    }

    @Test
    void shouldChangeNothing_whenThePatientHasNoSchedule() {
        when(schedules.findCurrentByDemographicNo(PATIENT)).thenReturn(List.of());
        assertNothingChanged();
    }

    private void assertNothingChanged() {
        assertThat(persister.save(PATIENT, AUTHOR, 5, name -> null)).isEqualTo(Outcome.CHANGED_MEANWHILE);
        assertThat(persister.markSet(PATIENT, AUTHOR, 5, 0, true)).isEqualTo(Outcome.CHANGED_MEANWHILE);
        assertNothingStored();
    }

    @Test
    void shouldSaySo_whenAnotherVersionIsStoredAtTheSameTime() {
        when(schedules.replaceCurrent(any(), any(), any(), anyInt())).thenReturn(false);

        assertThat(persister.save(PATIENT, AUTHOR, 5, name -> null)).isEqualTo(Outcome.CHANGED_MEANWHILE);
        assertThat(persister.markSet(PATIENT, AUTHOR, 5, 0, true)).isEqualTo(Outcome.CHANGED_MEANWHILE);
        assertThat(persister.addSets(PATIENT, AUTHOR, List.of(11))).isEqualTo(Outcome.CHANGED_MEANWHILE);
    }

    // Doses and notes

    @Test
    @DisplayName("should take sets, rows and columns from the stored version and ignore those of a page")
    void shouldIgnoreAForgedSchedule_inTheRequest() {
        String text = save(Map.of("tdSet0_Row0_Col0_lot", "FAKE-LOT",
                "xmlDoc", UtilMisc.encode64("<immunizations><immunizationSet name=\"Injected\">"
                        + "<row name=\"Forged\"><cell index=\"0\"/></row></immunizationSet></immunizations>"),
                "tdSet0_Row1_Col0_lot", "FAKE other row", "tdSet0_Row0_Col7_lot", "FAKE other column",
                "tdSet0_Row0_name_text", "FAKE other name"));

        assertThat(text).contains("lot=\"FAKE-LOT\"", "name=\"FAKE vaccine\"")
                .doesNotContain("Injected", "Forged", "FAKE other");
    }

    @Test
    @DisplayName("should enter the name of a row without one, the fields of a dose and the notes")
    void shouldEnterNameDoseAndNotes_fromTheFields() {
        store(5, "<immunizations><immunizationSet name=\"FAKE set\">"
                + "<row name=\"\"><cell index=\"0\" providers=\"legacy\"/><comments>old</comments></row>"
                + "<row name=\"\"><cell index=\"0\"/></row>"
                + "</immunizationSet></immunizations>");

        assertThat(save(Map.of("tdSet0_Row0_name_text", "FAKE own vaccine",
                "tdSet0_Row0_Col0_givenDate", "2026-12-01",
                "tdSet0_Row0_Col0_refusedDate", "",
                "tdSet0_Row0_Col0_provider", AUTHOR,
                "tdSet0_Row0_Col0_comments", "Right deltoid",
                "tdSet0_Row0_comments_text", "updated",
                "tdSet0_Row1_comments_text", "added")))
                .contains("name=\"FAKE own vaccine\"", "givenDate=\"2026-12-01\"", "refusedDate=\"\"",
                        "provider=\"999998\"", "comments=\"Right deltoid\"",
                        "<comments>updated</comments>", "<comments>added</comments>")
                .doesNotContain("providers=", "legacy");
    }

    @Test
    void shouldKeepWhatThePageDoesNotSend_whenAnotherFieldIsSaved() {
        store(5, "<immunizations><immunizationSet name=\"FAKE set\">"
                + "<row name=\"FAKE MMR\"><cell index=\"0\" givenDate=\"2025-01-15\" refusedDate=\"\" "
                + "lot=\"OLD-LOT\" provider=\"999998\" comments=\"Left arm\"/><comments>Existing row note</comments></row>"
                + "</immunizationSet></immunizations>");

        assertThat(save(Map.of("tdSet0_Row0_Col0_lot", "NEW-LOT")))
                .contains("lot=\"NEW-LOT\"", "givenDate=\"2025-01-15\"", "provider=\"999998\"",
                        "comments=\"Left arm\"", "<comments>Existing row note</comments>");
    }

    @Test
    @DisplayName("should keep a note that the page cannot edit, and one that the user did not change")
    void shouldKeepStoredMarkup_whenAnotherFieldIsSaved() {
        String qualified = "<html xmlns=\"urn:medical\">note</html>";
        String multiline = "<comments>first&#xD;second\nthird</comments>";
        String mixed = "<comments>before<html><b>value</b></html>after</comments>";
        store(5, "<immunizations><immunizationSet><columnList/><rowList>"
                + "<row><cell index=\"0\"/>" + mixed + "</row>"
                + "<row><comments><b>note</b></comments></row>"
                + "<row><comments>clear me</comments></row>"
                + "<row>" + multiline + "</row>"
                + "<row>" + multiline + "</row>"
                + "<row><comments>" + qualified + "</comments></row>"
                + "<row><comments>" + qualified + "</comments></row>"
                + "</rowList></immunizationSet></immunizations>");

        assertThat(save(Map.of("tdSet0_Row0_Col0_lot", "FAKE-LOT",
                "tdSet0_Row0_comments_text", "",
                "tdSet0_Row1_comments_text", "<?xml version=\"1.0\" encoding=\"UTF-8\"?><b>note</b>",
                "tdSet0_Row2_comments_text", "",
                "tdSet0_Row3_comments_text", "firstsecondthird",
                "tdSet0_Row4_comments_text", "edited",
                "tdSet0_Row5_comments_text", "<?xml version=\"1.0\" encoding=\"UTF-8\"?>" + qualified,
                "tdSet0_Row6_comments_text", "updated")))
                .contains("lot=\"FAKE-LOT\"", mixed,
                        "<row><comments><b>note</b></comments></row>", "<row><comments/></row>",
                        "<row>" + multiline + "</row><row><comments>edited</comments></row>",
                        "<row><comments>" + qualified + "</comments></row><row><comments>updated</comments></row>")
                .doesNotContain("clear me");
    }

    // Texts that cannot be read or written

    @Test
    void shouldKeepTheStoredVersion_whenTheNewOneCannotBeWritten() {
        store(5, "<immunizations><immunizationSet><row/></immunizationSet></immunizations>");

        assertThatThrownBy(() -> persister.save(PATIENT, AUTHOR, 5,
                Map.of("tdSet0_Row0_comments_text", "invalid\ud800")::get)).isInstanceOf(IllegalStateException.class);
        assertNothingStored();
    }

    @Test
    void shouldKeepTheStoredVersion_whenItCannotBeRead() {
        store(5, "<not-valid-xml");

        assertThatThrownBy(() -> persister.save(PATIENT, AUTHOR, 5, name -> null))
                .isInstanceOf(IllegalStateException.class).hasMessageNotContaining("not-valid");
        assertThatThrownBy(() -> persister.addSets(PATIENT, AUTHOR, List.of(11))).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> persister.markSet(PATIENT, AUTHOR, 5, 0, true)).isInstanceOf(IllegalStateException.class);
        assertNothingStored();
    }
}
