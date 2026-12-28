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
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import io.github.carlos_emr.carlos.casemgmt.model.Issue;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Unit tests for {@link CppNoteBlockLoader} and the beans of {@link ChartSpaceCppBlocks} (#4349):
 * the history boxes read what the legacy CPP boxes read, with the same checks.
 *
 * @since 2026-12-03
 */
@Tag("unit")
@DisplayName("ChartSpace history boxes")
class CppNoteBlockLoaderUnitTest {

    private LoggedInInfo info;
    private SecurityInfoManager security;
    private CaseManagementManager notes;
    private ChartSpaceRoleChecks roles;
    private CppNoteBlockLoader loader;

    @BeforeEach
    void setUp() {
        info = mock(LoggedInInfo.class);
        when(info.getLoggedInProviderNo()).thenReturn("999998");
        security = mock(SecurityInfoManager.class);
        notes = mock(CaseManagementManager.class);
        when(notes.filterNotes(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.anyCollection(), org.mockito.ArgumentMatchers.any()))
                .thenAnswer(call -> new java.util.ArrayList<>(call.<java.util.Collection<CaseManagementNote>>getArgument(2)));
        roles = mock(ChartSpaceRoleChecks.class);
        when(roles.canReadIssueNotes(info, "RiskFactors", 2)).thenReturn(true);
        Issue issue = new Issue();
        issue.setId(7L);
        when(notes.getIssueInfoByCode(eq("999998"), any(String[].class))).thenReturn(List.of(issue));
        loader = new CppNoteBlockLoader("riskFactors", "RiskFactors", notes, roles, providerNo -> null);
    }

    private static CaseManagementNote note(String text) {
        CaseManagementNote note = new CaseManagementNote();
        note.setNote(text);
        return note;
    }

    private RowBlockDto load(String program) {
        return loader.load(new ChartSpaceBlockContext(info, 2, program));
    }

    @Test
    @DisplayName("should list the issue's active notes, first line as the row and the whole note as its tooltip")
    void shouldListActiveNotes_firstLineAsRow() {
        when(notes.getActiveNotes(info, "2", new String[]{"7"})).thenReturn(List.of(
                note("Smoker, 20 pack-years\nQuit 2015"), note("  "), note("Family history of premature CAD")));

        RowBlockDto dto = load(null);

        assertThat(dto.status()).isEqualTo(BlockStatus.OK);
        assertThat(dto.items()).extracting(RowBlockDto.Row::title)
                .containsExactly("Smoker, 20 pack-years …", "Family history of premature CAD");
        assertThat(dto.items().get(0).hint()).isEqualTo("Smoker, 20 pack-years\nQuit 2015");
        assertThat(dto.items()).allSatisfy(row -> {
            assertThat(row.path()).as("read-only: no link").isEmpty();
            assertThat(row.date()).isEmpty();
        });
    }

    @Test
    @DisplayName("should add the dates the provider's CPP preferences choose, as the legacy box does")
    void shouldAddPreferenceDetails_whenPreferencesOn() {
        io.github.carlos_emr.carlos.provider.web.CppPreferencesUIBean prefs =
                org.mockito.Mockito.mock(io.github.carlos_emr.carlos.provider.web.CppPreferencesUIBean.class);
        when(prefs.getEnable()).thenReturn("on");
        when(prefs.getRiskFactorsStartDate()).thenReturn("on");
        when(prefs.getRiskFactorsResDate()).thenReturn("");
        CaseManagementNote smoker = note("Smoker");
        smoker.setId(41L);
        io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNoteExt start =
                new io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNoteExt();
        start.setNoteId(41L);
        start.setKeyVal("Start Date");
        start.setDateValue(java.sql.Date.valueOf("2015-06-01"));
        when(notes.getExtByNote(41L)).thenReturn(List.of(start));
        when(notes.getActiveNotes(info, "2", new String[]{"7"})).thenReturn(List.of(smoker));
        CppNoteBlockLoader withPrefs = new CppNoteBlockLoader("riskFactors", "RiskFactors", notes, roles, providerNo -> prefs);

        RowBlockDto dto = withPrefs.load(new ChartSpaceBlockContext(info, 2, null));

        assertThat(dto.items().get(0).title()).isEqualTo("Smoker (Start Date:2015-06-01)");
    }

    private static io.github.carlos_emr.carlos.provider.web.CppPreferencesUIBean riskFactorDates() {
        io.github.carlos_emr.carlos.provider.web.CppPreferencesUIBean prefs =
                mock(io.github.carlos_emr.carlos.provider.web.CppPreferencesUIBean.class);
        when(prefs.getEnable()).thenReturn("on");
        when(prefs.getRiskFactorsStartDate()).thenReturn("on");
        when(prefs.getRiskFactorsResDate()).thenReturn("on");
        return prefs;
    }

    private static io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNoteExt dateExt(long noteId, String key,
                                                                                         String date) {
        io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNoteExt ext =
                new io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNoteExt();
        ext.setNoteId(noteId);
        ext.setKeyVal(key);
        ext.setDateValue(java.sql.Date.valueOf(date));
        return ext;
    }

    @Test
    @DisplayName("should show the preference details after the first line of a multi-line note, separated, and in the tooltip")
    void shouldAppendDetailsAfterFirstLine_forMultiLineNote() {
        CaseManagementNote smoker = note("Smoker, 20 pack-years\nQuit 2015");
        smoker.setId(41L);
        when(notes.getExtByNote(41L)).thenReturn(List.of(dateExt(41L, "Start Date", "2015-06-01"),
                dateExt(41L, "Resolution Date", "2020-01-01")));
        when(notes.getActiveNotes(info, "2", new String[]{"7"})).thenReturn(List.of(smoker));
        io.github.carlos_emr.carlos.provider.web.CppPreferencesUIBean prefs = riskFactorDates();

        RowBlockDto.Row row = new CppNoteBlockLoader("riskFactors", "RiskFactors", notes, roles, providerNo -> prefs)
                .load(new ChartSpaceBlockContext(info, 2, null)).items().get(0);

        assertThat(row.title())
                .isEqualTo("Smoker, 20 pack-years … (Start Date:2015-06-01 Resolution Date:2020-01-01)");
        assertThat(row.hint())
                .isEqualTo("Smoker, 20 pack-years\nQuit 2015 (Start Date:2015-06-01 Resolution Date:2020-01-01)");
    }

    @Test
    @DisplayName("should keep the preference details after a first line cut for length")
    void shouldKeepDetails_whenFirstLineIsCut() {
        CaseManagementNote longNote = note("x".repeat(5000));
        longNote.setId(41L);
        when(notes.getExtByNote(41L)).thenReturn(List.of(dateExt(41L, "Start Date", "2015-06-01")));
        when(notes.getActiveNotes(info, "2", new String[]{"7"})).thenReturn(List.of(longNote));
        io.github.carlos_emr.carlos.provider.web.CppPreferencesUIBean prefs = riskFactorDates();

        RowBlockDto.Row row = new CppNoteBlockLoader("riskFactors", "RiskFactors", notes, roles, providerNo -> prefs)
                .load(new ChartSpaceBlockContext(info, 2, null)).items().get(0);

        assertThat(row.title()).isEqualTo("x".repeat(CppNoteBlockLoader.MAX_ROW_LENGTH)
                + " … (Start Date:2015-06-01 Resolution Date:)");
        assertThat(row.hint()).hasSize(CppNoteBlockLoader.MAX_HINT_LENGTH + 1).endsWith("…");
    }

    @Test
    @DisplayName("should cap long free-text details separately, keeping the dates in the row text of a long multi-line note")
    void shouldCapFreeTextDetails_keepingDatesInRowText() {
        when(roles.canReadIssueNotes(info, "MedHistory", 2)).thenReturn(true);
        io.github.carlos_emr.carlos.provider.web.CppPreferencesUIBean prefs =
                mock(io.github.carlos_emr.carlos.provider.web.CppPreferencesUIBean.class);
        when(prefs.getEnable()).thenReturn("on");
        when(prefs.getMedHxStartDate()).thenReturn("on");
        when(prefs.getMedHxResDate()).thenReturn("on");
        when(prefs.getMedHxProcedureDate()).thenReturn("");
        when(prefs.getMedHxTreatment()).thenReturn("on");
        CaseManagementNote history = note("y".repeat(5000) + "\nsecond line");
        history.setId(41L);
        io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNoteExt treatment =
                new io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNoteExt();
        treatment.setNoteId(41L);
        treatment.setKeyVal("Treatment");
        treatment.setValue("FAKE treatment " + "z".repeat(100_000));
        when(notes.getExtByNote(41L)).thenReturn(List.of(dateExt(41L, "Start Date", "2015-06-01"),
                dateExt(41L, "Resolution Date", "2020-01-01"), treatment));
        when(notes.getActiveNotes(info, "2", new String[]{"7"})).thenReturn(List.of(history));

        RowBlockDto.Row row = new CppNoteBlockLoader("medHistory", "MedHistory", notes, roles, providerNo -> prefs)
                .load(new ChartSpaceBlockContext(info, 2, null)).items().get(0);

        String firstLine = "y".repeat(CppNoteBlockLoader.MAX_ROW_LENGTH) + " …";
        assertThat(row.title()).startsWith(firstLine + " (Start Date:2015-06-01 Resolution Date:2020-01-01 Treatment:FAKE treatment z")
                .endsWith("z…)")
                .hasSize(firstLine.length() + CppNoteBlockLoader.MAX_DETAILS_LENGTH);
        assertThat(row.hint()).hasSize(CppNoteBlockLoader.MAX_HINT_LENGTH + 1);
    }

    @Test
    @DisplayName("should keep short details whole and cut long ones without splitting a character")
    void shouldCapDetails_withoutSplittingCharacter() {
        assertThat(CppNoteBlockLoader.capDetails(" (Start Date:2015-06-01)")).isEqualTo(" (Start Date:2015-06-01)");
        String exact = "d".repeat(CppNoteBlockLoader.MAX_DETAILS_LENGTH);
        assertThat(CppNoteBlockLoader.capDetails(exact)).isSameAs(exact);
        // The emoji's high surrogate is the last character the cut would keep.
        String emoji = "d".repeat(CppNoteBlockLoader.MAX_DETAILS_LENGTH - 3) + "\uD83D\uDE00" + "d".repeat(10);
        String capped = CppNoteBlockLoader.capDetails(emoji);
        assertThat(capped).isEqualTo("d".repeat(CppNoteBlockLoader.MAX_DETAILS_LENGTH - 3) + "…)");
        assertThat(capped.chars().anyMatch(c -> Character.isSurrogate((char) c))).as("no half character").isFalse();
    }

    @Test
    @DisplayName("should skip a blank note even when the preferences give it details")
    void shouldSkipBlankNote_whenOnlyDetailsWouldShow() {
        CaseManagementNote blank = note("  \n ");
        blank.setId(42L);
        when(notes.getExtByNote(42L)).thenReturn(List.of(dateExt(42L, "Start Date", "2015-06-01")));
        when(notes.getActiveNotes(info, "2", new String[]{"7"})).thenReturn(List.of(blank));
        io.github.carlos_emr.carlos.provider.web.CppPreferencesUIBean prefs = riskFactorDates();

        RowBlockDto dto = new CppNoteBlockLoader("riskFactors", "RiskFactors", notes, roles, providerNo -> prefs)
                .load(new ChartSpaceBlockContext(info, 2, null));

        assertThat(dto.status()).isEqualTo(BlockStatus.EMPTY);
    }

    @Test
    @DisplayName("should list the notes without details, logging no note text, when the preferences cannot be read")
    void shouldListNotesWithoutDetails_whenPreferencesFail() {
        when(notes.getActiveNotes(info, "2", new String[]{"7"})).thenReturn(List.of(note("FAKE Smoker")));
        CppNoteBlockLoader failing = new CppNoteBlockLoader("riskFactors", "RiskFactors", notes, roles, providerNo -> {
            throw new IllegalStateException("FAKE Smoker preference row");
        });

        try (io.github.carlos_emr.carlos.test.logging.LogCapture log =
                     io.github.carlos_emr.carlos.test.logging.LogCapture.forLogger(CppNoteBlockLoader.class)) {
            RowBlockDto dto = failing.load(new ChartSpaceBlockContext(info, 2, null));

            assertThat(dto.status()).isEqualTo(BlockStatus.OK);
            assertThat(dto.items()).extracting(RowBlockDto.Row::title).containsExactly("FAKE Smoker");
            assertThat(log.messages()).singleElement().asString()
                    .contains("riskFactors").contains("IllegalStateException").doesNotContain("FAKE");
        }
    }

    @Test
    @DisplayName("should list every note without details when one note's extensions cannot be read")
    void shouldListNotesWithoutDetails_whenExtensionsFail() {
        CaseManagementNote first = note("FAKE First");
        first.setId(41L);
        CaseManagementNote second = note("FAKE Second");
        second.setId(42L);
        when(notes.getExtByNote(41L)).thenReturn(List.of(dateExt(41L, "Start Date", "2015-06-01")));
        when(notes.getExtByNote(42L)).thenThrow(new IllegalStateException("FAKE database failure"));
        when(notes.getActiveNotes(info, "2", new String[]{"7"})).thenReturn(List.of(first, second));
        io.github.carlos_emr.carlos.provider.web.CppPreferencesUIBean prefs = riskFactorDates();

        try (io.github.carlos_emr.carlos.test.logging.LogCapture log =
                     io.github.carlos_emr.carlos.test.logging.LogCapture.forLogger(CppNoteBlockLoader.class)) {
            RowBlockDto dto = new CppNoteBlockLoader("riskFactors", "RiskFactors", notes, roles, providerNo -> prefs)
                    .load(new ChartSpaceBlockContext(info, 2, null));

            assertThat(dto.status()).isEqualTo(BlockStatus.OK);
            assertThat(dto.items()).extracting(RowBlockDto.Row::title).containsExactly("FAKE First", "FAKE Second");
            assertThat(dto.items()).extracting(RowBlockDto.Row::hint).containsExactly("FAKE First", "FAKE Second");
            assertThat(log.messages()).singleElement().asString().doesNotContain("FAKE");
        }
    }

    @Test
    @DisplayName("should read no note extensions when the provider's CPP preferences are off")
    void shouldReadNoExtensions_whenPreferencesOff() {
        CaseManagementNote smoker = note("Smoker");
        smoker.setId(41L);
        when(notes.getActiveNotes(info, "2", new String[]{"7"})).thenReturn(List.of(smoker));
        CppNoteBlockLoader withoutPrefs = new CppNoteBlockLoader("riskFactors", "RiskFactors", notes, roles, providerNo -> null);

        assertThat(withoutPrefs.load(new ChartSpaceBlockContext(info, 2, null)).items().get(0).title()).isEqualTo("Smoker");
        verify(notes, never()).getExtByNote(any());
    }

    @Test
    @DisplayName("should be empty when the issue lookup, the note list or the filtered note list comes back null")
    void shouldBeEmpty_whenLookupsReturnNull() {

        when(notes.getIssueInfoByCode(eq("999998"), any(String[].class))).thenReturn(null);
        assertThat(load(null).status()).isEqualTo(BlockStatus.EMPTY);
        verify(notes, never()).getActiveNotes(any(), any(), any());

        Issue issue = new Issue();
        issue.setId(7L);
        when(notes.getIssueInfoByCode(eq("999998"), any(String[].class))).thenReturn(List.of(issue));
        when(notes.getActiveNotes(info, "2", new String[]{"7"})).thenReturn(null);
        assertThat(load(null).status()).isEqualTo(BlockStatus.EMPTY);

        when(notes.getActiveNotes(info, "2", new String[]{"7"})).thenReturn(List.of(note("Smoker")));
        when(notes.filterNotes(any(), any(), org.mockito.ArgumentMatchers.anyCollection(), any())).thenReturn(null);
        assertThat(load(null).status()).isEqualTo(BlockStatus.EMPTY);
    }

    @Test
    @DisplayName("should read no extensions for an unsaved note, and skip a note with no text, when preferences are on")
    void shouldSkipExtensionsAndEmptyNotes_withPreferencesOn() {
        io.github.carlos_emr.carlos.provider.web.CppPreferencesUIBean prefs =
                org.mockito.Mockito.mock(io.github.carlos_emr.carlos.provider.web.CppPreferencesUIBean.class);
        CaseManagementNote unsaved = note("Smoker");
        CaseManagementNote blank = note(null);
        blank.setId(42L);
        when(notes.getExtByNote(42L)).thenReturn(List.of());
        when(notes.getActiveNotes(info, "2", new String[]{"7"})).thenReturn(List.of(unsaved, blank));
        CppNoteBlockLoader withPrefs = new CppNoteBlockLoader("riskFactors", "RiskFactors", notes, roles, providerNo -> prefs);

        RowBlockDto dto = withPrefs.load(new ChartSpaceBlockContext(info, 2, null));

        assertThat(dto.items()).extracting(RowBlockDto.Row::title).containsExactly("Smoker");
        verify(notes, never()).getExtByNote(null);
    }

    @Test
    @DisplayName("should cap a very long note's tooltip")
    void shouldCapTooltip_whenLong() {
        when(notes.getActiveNotes(info, "2", new String[]{"7"})).thenReturn(List.of(note("x".repeat(5000))));

        assertThat(load(null).items().get(0).hint()).hasSize(CppNoteBlockLoader.MAX_HINT_LENGTH + 1).endsWith("…");
    }

    @Test
    @DisplayName("should cap a long tooltip before a character whose two halves straddle the cap, never splitting it")
    void shouldCapTooltipBeforeSurrogatePair_whenCapFallsInsideIt() {
        // The emoji's high surrogate is the last character the cap would keep: cutting there
        // would leave half a character, which the browser shows as a replacement glyph.
        String text = "x".repeat(CppNoteBlockLoader.MAX_HINT_LENGTH - 1) + "\uD83D\uDE00" + "y".repeat(10);
        when(notes.getActiveNotes(info, "2", new String[]{"7"})).thenReturn(List.of(note(text)));

        String hint = load(null).items().get(0).hint();

        assertThat(hint).isEqualTo("x".repeat(CppNoteBlockLoader.MAX_HINT_LENGTH - 1) + "…");
        assertThat(hint.chars().anyMatch(c -> Character.isSurrogate((char) c))).as("no half character").isFalse();
    }

    @Test
    @DisplayName("should cap a very long first line, without splitting a character")
    void shouldCapRowText_whenFirstLineLong() {
        assertThat(CppNoteBlockLoader.firstLine("x".repeat(5000)))
                .isEqualTo("x".repeat(CppNoteBlockLoader.MAX_ROW_LENGTH) + " …");
        String emoji = "x".repeat(CppNoteBlockLoader.MAX_ROW_LENGTH - 1) + "\uD83D\uDE00" + "y";
        assertThat(CppNoteBlockLoader.firstLine(emoji)).isEqualTo("x".repeat(CppNoteBlockLoader.MAX_ROW_LENGTH - 1) + " …");
        assertThat(CppNoteBlockLoader.firstLine("short")).isEqualTo("short");
    }

    @Test
    @DisplayName("should filter by the chart's program when there is one")
    void shouldFilterByProgram_whenThereIsOne() {
        List<CaseManagementNote> all = List.of(note("kept"), note("filtered out"));
        when(notes.getActiveNotes(info, "2", new String[]{"7"})).thenReturn(all);
        when(notes.filterNotes(info, "999998", all, "10016")).thenReturn(List.of(all.get(0)));

        assertThat(load("10016").items()).extracting(RowBlockDto.Row::title).containsExactly("kept");
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"0", " "})
    @DisplayName("should apply role and facility filtering without an active program")
    void shouldFilter_withoutProgram(String program) {
        List<CaseManagementNote> all = List.of(note("visible"), note("denied"));
        when(notes.getActiveNotes(info, "2", new String[]{"7"})).thenReturn(all);
        when(notes.filterNotes(info, "999998", all, program)).thenReturn(List.of(all.get(0)));

        assertThat(load(program).items()).extracting(RowBlockDto.Row::title).containsExactly("visible");
        verify(notes).filterNotes(eq(info), eq("999998"), any(), eq(program));
    }

    @Test
    @DisplayName("should answer no access when the legacy issue check refuses the notes, reading nothing")
    void shouldAnswerNoAccess_whenLegacyIssueCheckRefuses() {
        when(roles.canReadIssueNotes(info, "RiskFactors", 2)).thenReturn(false);

        assertThat(load(null).status()).isEqualTo(BlockStatus.NO_ACCESS);
        verify(notes, never()).getIssueInfoByCode(anyString(), any(String[].class));
        verify(notes, never()).getActiveNotes(any(LoggedInInfo.class), anyString(), any());
    }

    @Test
    @DisplayName("should make the same check when loaded without the chart's program")
    void shouldMakeLegacyIssueCheck_withoutProgram() {
        when(roles.canReadIssueNotes(info, "RiskFactors", 2)).thenReturn(false);

        assertThat(loader.load(info, 2).status()).isEqualTo(BlockStatus.NO_ACCESS);
        verify(roles).canReadIssueNotes(info, "RiskFactors", 2);
    }

    @Test
    @DisplayName("should be empty when the issue does not exist or has no notes")
    void shouldBeEmpty_whenNoIssueOrNoNotes() {
        when(notes.getActiveNotes(info, "2", new String[]{"7"})).thenReturn(List.of());
        assertThat(load(null).status()).isEqualTo(BlockStatus.EMPTY);

        when(notes.getIssueInfoByCode(eq("999998"), any(String[].class))).thenReturn(List.of());
        assertThat(load(null).status()).isEqualTo(BlockStatus.EMPTY);
    }

    @Test
    @DisplayName("should ask the endpoint for the chart's program")
    void shouldNeedProgram_forCppBoxes() {
        assertThat(loader.needsProgram()).isTrue();
    }

    @Test
    @DisplayName("should register one box per CPP issue")
    void shouldRegisterOneBox_perCppIssue() {
        ChartSpaceCppBlocks config = new ChartSpaceCppBlocks();
        Map<String, CppNoteBlockLoader> boxes = Stream.of(
                        config.socialHistoryBlock(security, notes), config.medicalHistoryBlock(security, notes),
                        config.concernsBlock(security, notes), config.remindersBlock(security, notes),
                        config.familyHistoryBlock(security, notes), config.otherMedsBlock(security, notes),
                        config.riskFactorsBlock(security, notes))
                .map(CppNoteBlockLoader.class::cast)
                .collect(Collectors.toMap(CppNoteBlockLoader::blockId, Function.identity()));

        assertThat(boxes).hasSize(7);
        assertThat(boxes.get("socialHistory").issueCode()).isEqualTo("SocHistory");
        assertThat(boxes.get("medicalHistory").issueCode()).isEqualTo("MedHistory");
        assertThat(boxes.get("concerns").issueCode()).isEqualTo("Concerns");
        assertThat(boxes.get("reminders").issueCode()).isEqualTo("Reminders");
        assertThat(boxes.get("familyHistory").issueCode()).isEqualTo("FamHistory");
        assertThat(boxes.get("otherMeds").issueCode()).isEqualTo("OMeds");
        assertThat(boxes.get("riskFactors").issueCode()).isEqualTo("RiskFactors");
        // Every id is a valid block id, so the resolver accepts them all together.
        assertThat(new ChartSpaceBlockResolver(List.copyOf(boxes.values())).blockIds()).hasSize(7);
    }
}
