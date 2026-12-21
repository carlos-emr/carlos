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
package io.github.carlos_emr.carlos.chartspace;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.casemgmt.service.NoteSelectionCriteria;
import io.github.carlos_emr.carlos.casemgmt.service.NoteSelectionResult;
import io.github.carlos_emr.carlos.casemgmt.service.NoteService;
import io.github.carlos_emr.carlos.casemgmt.web.NoteDisplay;
import io.github.carlos_emr.carlos.encounter.display.EchartDisplayPreferenceResolver;
import io.github.carlos_emr.carlos.managers.EmailComposeManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.util.Calendar;
import java.util.Date;
import java.util.GregorianCalendar;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/**
 * Unit tests for {@link ChartSpaceNoteSearchLoader}: which notes match, what a hit carries, and what
 * is passed to the legacy note list.
 */
@Tag("unit")
@DisplayName("ChartSpaceNoteSearchLoader")
class ChartSpaceNoteSearchLoaderUnitTest {

    private NoteService noteService;
    private EmailComposeManager email;
    private EchartDisplayPreferenceResolver displayPreferences;
    private LoggedInInfo info;
    private ChartSpaceNoteSearchLoader loader;
    private NoteSelectionResult result;

    @BeforeEach
    void setUp() {
        noteService = mock(NoteService.class);
        email = mock(EmailComposeManager.class);
        displayPreferences = mock(EchartDisplayPreferenceResolver.class);
        info = mock(LoggedInInfo.class);
        result = new NoteSelectionResult();
        when(noteService.findNotes(eq(info), any(NoteSelectionCriteria.class))).thenReturn(result);
        when(email.hasEmailPrivilege(info, SecurityInfoManager.READ)).thenReturn(false);
        loader = new ChartSpaceNoteSearchLoader(noteService, email, displayPreferences);
    }

    private static Date day(int year, int month, int date) {
        return new GregorianCalendar(year, month - 1, date).getTime();
    }

    private static NoteDisplay note(int id, String text, Date date) {
        NoteDisplay note = mock(NoteDisplay.class);
        when(note.getNoteId()).thenReturn(id);
        when(note.getNote()).thenReturn(text);
        when(note.getObservationDate()).thenReturn(date);
        when(note.getProviderName()).thenReturn("FAKE-doctor, FAKE");
        when(note.isLocked()).thenReturn(false);
        return note;
    }

    @Test
    @DisplayName("should match every word in any order, ignoring case and punctuation")
    void shouldMatchEveryWord_inAnyOrder() {
        result.getNotes().addAll(List.of(
                note(41, "[10-Jun-2024 .: Tel-Progress Note] FAKE bill test", day(2024, 6, 10)),
                note(42, "FAKE progress only", day(2024, 6, 11))));

        assertThat(loader.search(info, 2, "doctor", "carlosdoc", null, "test bill").hits())
                .extracting(ChartSpaceNoteSearchLoader.Hit::anchor).containsExactly("41");
        assertThat(loader.search(info, 2, "doctor", "carlosdoc", null, "tel progress").hits())
                .extracting(ChartSpaceNoteSearchLoader.Hit::anchor).containsExactly("41");
        assertThat(loader.search(info, 2, "doctor", "carlosdoc", null, "progress").total()).isEqualTo(2);
        assertThat(loader.search(info, 2, "doctor", "carlosdoc", null, "progress cough").total()).isZero();
    }

    @Test
    @DisplayName("should also search the author, editors, encounter type and issues")
    void shouldMatchNote_byAuthorTypeAndIssues() {
        NoteDisplay note = note(51, "FAKE plain text", day(2025, 2, 2));
        when(note.getEncounterType()).thenReturn("telephone encounter weekdays 8am-6pm");
        when(note.getIssueDescriptions()).thenReturn(new java.util.ArrayList<>(List.of("FAKE Hypertension")));
        when(note.getEditorNames()).thenReturn(new java.util.ArrayList<>(List.of("FAKE-editor, ED")));
        result.getNotes().add(note);

        for (String query : List.of("telephone", "hypertension", "fake-doctor", "editor ed")) {
            assertThat(loader.search(info, 2, "doctor", "carlosdoc", null, query).total()).as(query).isEqualTo(1);
        }
    }

    @Test
    @DisplayName("should keep the notes between searches, per chart view, until forgotten")
    void shouldKeepNotes_betweenSearchesUntilForgotten() {
        result.getNotes().add(note(61, "FAKE pain", day(2025, 1, 1)));

        loader.search(info, 2, "doctor", "carlosdoc", null, "pain");
        loader.search(info, 2, "doctor", "carlosdoc", null, "pa");
        org.mockito.Mockito.verify(noteService, org.mockito.Mockito.times(1)).findNotes(eq(info), any());

        loader.search(info, 2, "nurse", "carlosdoc", null, "pain");
        org.mockito.Mockito.verify(noteService, org.mockito.Mockito.times(2)).findNotes(eq(info), any());

        loader.forget(2);
        loader.search(info, 2, "doctor", "carlosdoc", null, "pain");
        org.mockito.Mockito.verify(noteService, org.mockito.Mockito.times(3)).findNotes(eq(info), any());
    }

    @Test
    @DisplayName("should evict only the patient, even when a different chart has that program number")
    void shouldEvictOnlyThatPatient_whenAnotherChartSharesProgram() {
        result.getNotes().add(note(8, "FAKE pulse", null));
        loader.search(info, 7, "doctor", "999998", "2", "pulse");
        loader.search(info, 2, "doctor", "999998", "7", "pulse");
        result.getNotes().clear();

        loader.forget(2);

        assertThat(loader.search(info, 2, "doctor", "999998", "7", "pulse").total()).isZero();
        assertThat(loader.search(info, 7, "doctor", "999998", "2", "pulse").total()).isOne();
    }

    @Test
    @DisplayName("should keep cached dates immutable and separate group notes, program and provider")
    void shouldKeepDatesImmutable_perClinicalView() {
        Date observed = day(2025, 1, 1);
        result.getNotes().add(note(8, "FAKE pulse", observed));
        when(info.getLoggedInProviderNo()).thenReturn("999998");
        io.github.carlos_emr.carlos.commn.dao.SystemPreferencesDao prefs =
                mock(io.github.carlos_emr.carlos.commn.dao.SystemPreferencesDao.class);
        when(prefs.isReadBooleanPreference(
                io.github.carlos_emr.carlos.commn.model.SystemPreferences.CLINIC_SETTINGS_KEYS.enable_group_notes))
                .thenReturn(false);
        try (var spring = org.mockito.Mockito.mockStatic(io.github.carlos_emr.carlos.utility.SpringUtils.class)) {
            spring.when(() -> io.github.carlos_emr.carlos.utility.SpringUtils.getBean(
                    io.github.carlos_emr.carlos.commn.dao.SystemPreferencesDao.class)).thenReturn(prefs);
            loader.search(info, 2, "doctor", "999998", "7", "pulse");
            observed.setTime(0);
            result.getNotes().clear();
            assertThat(loader.search(info, 2, "doctor", "999998", "7", "pulse").hits().getFirst().date())
                    .isEqualTo("2025-01-01");
            assertThat(loader.search(info, 2, "doctor", "999998", "8", "pulse").total()).isZero();
            when(prefs.isReadBooleanPreference(
                    io.github.carlos_emr.carlos.commn.model.SystemPreferences.CLINIC_SETTINGS_KEYS.enable_group_notes))
                    .thenReturn(true);
            assertThat(loader.search(info, 2, "doctor", "999998", "7", "pulse").total()).isZero();
            when(prefs.isReadBooleanPreference(
                    io.github.carlos_emr.carlos.commn.model.SystemPreferences.CLINIC_SETTINGS_KEYS.enable_group_notes))
                    .thenReturn(false);
            when(info.getLoggedInProviderNo()).thenReturn("999997");
            assertThat(loader.search(info, 2, "doctor", "999998", "7", "pulse").total()).isZero();
        }
    }

    @Test
    @DisplayName("should re-read after the cache lifetime without waiting for an explicit refresh")
    void shouldReadAgain_afterCacheLifetime() {
        var immediate = new ChartSpaceNoteSearchLoader(noteService, email, displayPreferences, java.time.Duration.ZERO);
        result.getNotes().add(note(8, "FAKE pulse", null));
        assertThat(immediate.search(info, 2, "doctor", "999998", null, "pulse").total()).isOne();
        result.getNotes().clear();
        assertThat(immediate.search(info, 2, "doctor", "999998", null, "pulse").total()).isZero();
    }

    @Test
    @DisplayName("should refuse a query with no letter or digit")
    void shouldRefuseQuery_withoutWords() {
        assertThat(ChartSpaceNoteSearchLoader.normalize("--")).isEmpty();
        assertThat(ChartSpaceNoteSearchLoader.words("Tel-Progress, tel")).containsExactly("tel", "progress");
    }

    @Test
    @DisplayName("should normalize a query and refuse one too short or too long")
    void shouldNormalizeQuery_forLengthLimits() {
        assertThat(ChartSpaceNoteSearchLoader.normalize("  Chest PAIN ")).contains("chest pain");
        assertThat(ChartSpaceNoteSearchLoader.normalize("c")).isEmpty();
        assertThat(ChartSpaceNoteSearchLoader.normalize(null)).isEmpty();
        assertThat(ChartSpaceNoteSearchLoader.normalize("x".repeat(101))).isEmpty();
    }

    @Test
    @DisplayName("should ask the legacy note list for every note, with the session's roles and the program")
    void shouldAskForEveryNote_withRolesAndProgram() {
        loader.search(info, 2, "doctor", "carlosdoc", "10016", "pain");

        ArgumentCaptor<NoteSelectionCriteria> criteria = ArgumentCaptor.forClass(NoteSelectionCriteria.class);
        org.mockito.Mockito.verify(noteService).findNotes(eq(info), criteria.capture());
        assertThat(criteria.getValue().getDemographicId()).isEqualTo(2);
        assertThat(criteria.getValue().getUserRole()).isEqualTo("doctor");
        assertThat(criteria.getValue().getUserName()).isEqualTo("carlosdoc");
        assertThat(criteria.getValue().getProgramId()).isEqualTo("10016");
        assertThat(criteria.getValue().getMaxResults()).isEqualTo(Integer.MAX_VALUE);
    }

    @Test
    @DisplayName("should leave the program out when the chart has none")
    void shouldOmitProgram_whenZero() {
        loader.search(info, 2, "doctor", "carlosdoc", "0", "pain");

        ArgumentCaptor<NoteSelectionCriteria> criteria = ArgumentCaptor.forClass(NoteSelectionCriteria.class);
        org.mockito.Mockito.verify(noteService).findNotes(eq(info), criteria.capture());
        assertThat(criteria.getValue().getProgramId()).isNull();
    }

    @Test
    @DisplayName("should return matching notes newest first, ignoring case, with date, author and anchor")
    void shouldReturnMatches_newestFirst() {
        result.getNotes().addAll(List.of(
                note(11, "FAKE Chest pain on exertion", day(2024, 3, 1)),
                note(12, "FAKE follow-up, no complaints", day(2025, 1, 5)),
                note(13, "FAKE chest PAIN resolved", day(2025, 6, 9))));

        ChartSpaceNoteSearchLoader.Result found = loader.search(info, 2, "doctor", "carlosdoc", null, "chest pain");

        assertThat(found.total()).isEqualTo(2);
        assertThat(found.hits()).extracting(ChartSpaceNoteSearchLoader.Hit::anchor).containsExactly("13", "11");
        assertThat(found.hits().get(0).date()).isEqualTo("2025-06-09");
        assertThat(found.hits().get(0).provider()).isEqualTo("FAKE-doctor, FAKE");
        assertThat(found.hits().get(0).snippet()).isEqualTo("FAKE chest PAIN resolved");
    }

    @Test
    @DisplayName("should never match a locked note, nor an email note without the email privilege")
    void shouldSkipLockedAndEmailNotes_whenNotReadable() {
        NoteDisplay locked = note(21, "FAKE secret pain", day(2025, 1, 1));
        when(locked.isLocked()).thenReturn(true);
        NoteDisplay emailed = note(22, "FAKE emailed pain", day(2025, 1, 2));
        when(emailed.isEmailNote()).thenReturn(true);
        result.getNotes().addAll(List.of(locked, emailed));

        assertThat(loader.search(info, 2, "doctor", "carlosdoc", null, "pain").total()).isZero();

        when(email.hasEmailPrivilege(info, SecurityInfoManager.READ)).thenReturn(true);
        assertThat(loader.search(info, 2, "doctor", "carlosdoc", null, "pain").hits())
                .extracting(ChartSpaceNoteSearchLoader.Hit::anchor).containsExactly("22");
    }

    @Test
    @DisplayName("should cap the hits but count every match")
    void shouldCapHits_butCountAll() {
        Calendar when = new GregorianCalendar(2020, Calendar.JANUARY, 1);
        for (int i = 0; i < ChartSpaceNoteSearchLoader.MAX_HITS + 5; i++) {
            when.add(Calendar.DATE, 1);
            result.getNotes().add(note(100 + i, "FAKE pain " + i, when.getTime()));
        }

        ChartSpaceNoteSearchLoader.Result found = loader.search(info, 2, "doctor", "carlosdoc", null, "pain");

        assertThat(found.total()).isEqualTo(ChartSpaceNoteSearchLoader.MAX_HITS + 5);
        assertThat(found.hits()).hasSize(ChartSpaceNoteSearchLoader.MAX_HITS);
    }

    @Test
    @DisplayName("should anchor documents, eForms and invoices as the notes frame names them")
    void shouldAnchorNoteKinds_asFrameDoes() {
        NoteDisplay doc = note(31, "x", null);
        when(doc.isDocument()).thenReturn(true);
        NoteDisplay eform = note(32, "x", null);
        when(eform.isEformData()).thenReturn(true);
        NoteDisplay invoice = note(33, "x", null);
        when(invoice.isInvoice()).thenReturn(true);
        NoteDisplay form = note(34, "x", null);
        when(form.getNoteId()).thenReturn(null);

        assertThat(ChartSpaceNoteSearchLoader.anchor(doc)).isEqualTo("DOC31");
        assertThat(ChartSpaceNoteSearchLoader.anchor(eform)).isEqualTo("EFORM32");
        assertThat(ChartSpaceNoteSearchLoader.anchor(invoice)).isEqualTo("INV33");
        assertThat(ChartSpaceNoteSearchLoader.anchor(form)).isNull();
    }

    @Test
    @DisplayName("should cut a long note around the match and collapse its whitespace")
    void shouldCutSnippet_aroundMatch() {
        String text = "A".repeat(80) + "\n\nFAKE  chest pain\n" + "B".repeat(200);

        String snippet = ChartSpaceNoteSearchLoader.snippet(text, List.of("chest", "pain"));

        assertThat(snippet).startsWith("…").endsWith("…").contains("FAKE chest pain B");
        assertThat(ChartSpaceNoteSearchLoader.snippet("FAKE only text", List.of("doctor")))
                .as("a match outside the text starts the snippet at the beginning").isEqualTo("FAKE only text");
        assertThat(snippet.length()).isLessThan(text.length());
    }

    @Test
    @DisplayName("should keep the snippet on the match when lower-casing the text would change its length")
    void shouldKeepSnippetOnMatch_whenLowerCaseChangesLength() {
        // "İ" lower-cases to two characters; an index into the lower-cased text would land early.
        String text = "İ".repeat(60) + " FAKE chest pain " + "B".repeat(200);

        String snippet = ChartSpaceNoteSearchLoader.snippet(text, List.of("chest"));

        // "chest" is at 66 in the text: the snippet keeps the 50 characters before it.
        assertThat(snippet).startsWith("…" + "İ".repeat(44) + " FAKE chest pain B");
        assertThat(ChartSpaceNoteSearchLoader.indexIgnoringCase("FAKE CHEST", "chest")).isEqualTo(5);
        assertThat(ChartSpaceNoteSearchLoader.indexIgnoringCase("FAKE", "chest")).isEqualTo(-1);
    }

    @Test
    @DisplayName("should show a note's text as typed, marks included, when formatting is off for the provider")
    void shouldKeepMarksInSnippet_whenFormattingOff() {
        NoteDisplay typed = note(51, "FAKE take 2*5mg*bid for **pain**", day(2025, 2, 1));
        when(typed.isTypedEncounterNote()).thenReturn(true);
        result.getNotes().add(typed);

        assertThat(loader.search(info, 2, "doctor", "carlosdoc", null, "pain").hits())
                .extracting(ChartSpaceNoteSearchLoader.Hit::snippet)
                .containsExactly("FAKE take 2*5mg*bid for **pain**");
    }

    @Test
    @DisplayName("should take the marks out of a typed note only, when formatting is on for the provider")
    void shouldTakeMarksOutOfTypedNotes_whenFormattingOn() {
        when(info.getLoggedInProviderNo()).thenReturn("999998");
        when(displayPreferences.isNoteFormattingShown("999998")).thenReturn(true);
        NoteDisplay typed = note(52, "FAKE seen for **pain**", day(2025, 2, 2));
        when(typed.isTypedEncounterNote()).thenReturn(true);
        NoteDisplay document = note(53, "FAKE scanned **pain** report", day(2025, 2, 1));
        when(document.isDocument()).thenReturn(true);
        result.getNotes().addAll(List.of(typed, document));

        assertThat(loader.search(info, 2, "doctor", "carlosdoc", null, "pain").hits())
                .extracting(ChartSpaceNoteSearchLoader.Hit::snippet)
                .containsExactly("FAKE seen for pain", "FAKE scanned **pain** report");
    }

    @Test
    @DisplayName("should weigh a chart's kept notes by their characters")
    void shouldWeighKeptNotes_byCharacters() {
        var short1 = new ChartSpaceNoteSearchLoader.Searchable("1", null, "", "abc", " abc ");
        var long1 = new ChartSpaceNoteSearchLoader.Searchable("2", null, "", "x".repeat(1000), " x ");

        assertThat(ChartSpaceNoteSearchLoader.weight(List.of())).isEqualTo(1);
        assertThat(ChartSpaceNoteSearchLoader.weight(List.of(short1, long1))).isEqualTo(1 + 3 + 5 + 1000 + 3);
    }
}
