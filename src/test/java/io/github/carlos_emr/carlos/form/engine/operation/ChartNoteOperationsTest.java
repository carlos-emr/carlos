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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementIssue;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import io.github.carlos_emr.carlos.casemgmt.model.Issue;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.casemgmt.service.ChartIssueAccess;
import io.github.carlos_emr.carlos.encounter.data.EctProgram;
import io.github.carlos_emr.carlos.encounter.data.EctProgramManager;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

@Tag("unit")
@DisplayName("Issue and note operations")
class ChartNoteOperationsTest {
    private static final String PATIENT = Integer.toString(OperationFixture.PATIENT);

    private final OperationFixture fixture = new OperationFixture();
    private final CaseManagementManager chart = mock(CaseManagementManager.class);
    private final ChartNoteReader reader = new ChartNoteReader(chart, mock(EctProgramManager.class), fixture.security);
    private final FormOperation issues = new IssueListOperation(fixture.security, reader);
    private final FormOperation notes = new NoteByIssueOperation(fixture.security, reader);
    private MockedStatic<ChartIssueAccess> access;
    private MockedStatic<EctProgram> programs;

    @BeforeEach
    void open() {
        access = mockStatic(ChartIssueAccess.class);
        access.when(() -> ChartIssueAccess.canReadIssueCode(any(), any(), anyString(), anyString())).thenReturn(true);
        programs = mockStatic(EctProgram.class);
        programs.when(() -> EctProgram.programFor(any(), anyString())).thenReturn("7");
        when(chart.isClientInProgramDomain(OperationFixture.USER, PATIENT)).thenReturn(true);
        when(chart.filterIssues(any(), anyString(), anyList(), anyString())).thenAnswer(call -> call.getArgument(2));
        when(chart.filterNotes(any(), anyString(), any(), anyString())).thenAnswer(call -> List.copyOf(call.getArgument(2)));
    }

    @AfterEach
    void close() {
        access.close();
        programs.close();
    }

    private static Issue issue(long id, String code) {
        var issue = new Issue();
        issue.setId(id);
        issue.setCode(code);
        issue.setType("icd9");
        issue.setDescription("FAKE " + code);
        return issue;
    }

    private static CaseManagementIssue found(long id, String code, boolean resolved, int day) {
        var found = new CaseManagementIssue();
        found.setId(id);
        found.setIssue(issue(id, code));
        found.setResolved(resolved);
        found.setUpdate_date(Row.stored(LocalDate.of(2026, 1, day)));
        return found;
    }

    private static CaseManagementNote note(String text, boolean locked) {
        var note = mock(CaseManagementNote.class);
        when(note.getNote()).thenReturn(text);
        when(note.isLocked()).thenReturn(locked);
        when(note.getProviderName()).thenReturn("FAKE, Doctor");
        when(note.getObservation_date()).thenReturn(Row.stored(LocalDate.of(2026, 1, 5)));
        return note;
    }

    @Test
    void shouldListUnresolvedIssuesFirst_byLatestChange() throws Exception {
        when(chart.getIssues(OperationFixture.PATIENT, null)).thenReturn(List.of(found(1, "250", true, 9), found(2, "401", false, 1), found(3, "493", false, 3)));

        assertThat(issues.execute(fixture.reading(), Map.of()).rows()).extracting(row -> row.get("code")).containsExactly("493", "401", "250");
        assertThat(issues.execute(fixture.reading(), Map.of("codes", List.of("401"))).rows()).containsExactly(Map.of("code", "401", "system", "icd9",
                "description", "FAKE 401", "date", LocalDate.of(2026, 1, 1), "resolved", false, "acute", false, "certain", false, "major", false));
        assertThat(issues.execute(fixture.reading(), Map.of("codes", List.of())).rows()).isEmpty();
    }

    @Test
    void shouldAskTheChart_forResolvedIssuesOnly() throws Exception {
        when(chart.getIssues(OperationFixture.PATIENT, true)).thenReturn(List.of(found(1, "250", true, 9)));
        assertThat(issues.execute(fixture.reading(), Map.of("resolved", true)).rows()).hasSize(1);
        verify(chart, never()).getIssues(OperationFixture.PATIENT, null);
    }

    @Test
    void shouldLeaveOutIssues_withoutSectionAccess() throws Exception {
        when(chart.getIssues(OperationFixture.PATIENT, null)).thenReturn(List.of(found(1, "FamHistory", false, 9), found(2, "401", false, 1)));
        access.when(() -> ChartIssueAccess.canReadIssueCode(any(), any(), anyString(), org.mockito.ArgumentMatchers.eq("FamHistory"))).thenReturn(false);
        assertThat(issues.execute(fixture.reading(), Map.of()).rows()).extracting(row -> row.get("code"), row -> row.get("withheld")).containsExactly(tuple("401", true));
    }

    @Test
    void shouldReadNotesOfEachIssue_withoutLockedOrEmptyOnes() throws Exception {
        when(chart.getIssueByCode("RiskFactors")).thenReturn(issue(11, "RiskFactors"));
        when(chart.getIssueByCode("Concerns")).thenReturn(issue(12, "Concerns"));
        var risks = List.of(note("FAKE smoker\nsince 1999", false), note("FAKE secret", true), note(" ", false));
        var concerns = List.of(note("FAKE sleep", false));
        when(chart.getActiveNotes(fixture.user, PATIENT, new String[] {"11"})).thenReturn(risks);
        when(chart.getActiveNotes(fixture.user, PATIENT, new String[] {"12"})).thenReturn(concerns);

        assertThat(notes.execute(fixture.reading(), Map.of("issues", List.of("RiskFactors", "Concerns", "Unknown"))).rows()).containsExactly(
                Map.of("issue", "RiskFactors", "text", "FAKE smoker\nsince 1999", "provider", "FAKE, Doctor", "date", LocalDate.of(2026, 1, 5), "withheld", true),
                Map.of("issue", "Concerns", "text", "FAKE sleep", "provider", "FAKE, Doctor", "date", LocalDate.of(2026, 1, 5), "withheld", true));
        verify(chart).filterNotes(fixture.user, OperationFixture.USER, risks, "7");
    }

    @Test
    void shouldDenyNotes_whenProgramSectionOrPrivilegeIsMissing() throws Exception {
        when(chart.getIssueByCode("RiskFactors")).thenReturn(issue(11, "RiskFactors"));
        var input = Map.<String, Object>of("issues", List.of("RiskFactors"));

        access.when(() -> ChartIssueAccess.canReadIssueCode(any(), any(), anyString(), anyString())).thenReturn(false);
        assertThat(notes.execute(fixture.reading(), input).state()).isEqualTo(OperationResult.State.DENIED);

        when(chart.isClientInProgramDomain(OperationFixture.USER, PATIENT)).thenReturn(false);
        assertThat(issues.execute(fixture.reading(), Map.of()).state()).isEqualTo(OperationResult.State.DENIED);

        fixture.deny("_casemgmt.notes", "r");
        assertThat(notes.execute(fixture.reading(), input).state()).isEqualTo(OperationResult.State.DENIED);
        verify(chart, never()).getActiveNotes(any(), anyString(), any());
        verify(chart, never()).getIssues(anyInt(), any());
    }

    @Test
    void shouldSayThatIssuesAreWithheld_withoutNamingThem() throws Exception {
        when(chart.getIssues(OperationFixture.PATIENT, null)).thenReturn(List.of(found(1, "250", false, 9), found(2, "401", false, 1)));
        access.when(() -> ChartIssueAccess.canReadIssueCode(any(), any(), anyString(), org.mockito.ArgumentMatchers.eq("250"))).thenReturn(false);

        var some = issues.execute(fixture.reading(), Map.of("codes", List.of("250", "401")));
        assertThat(some.rows()).singleElement().satisfies(row -> assertThat(row).containsEntry("code", "401").containsEntry("withheld", true));
        assertThat(some.remarks()).as("without the code").containsExactly(OperationResult.Remark.of("withheld"));
        assertThat(issues.execute(fixture.reading(), Map.of("codes", List.of("250")))).isEqualTo(new OperationResult(OperationResult.State.DENIED, List.of(), null));
        var others = issues.execute(fixture.reading(), Map.of("codes", List.of("401")));
        assertThat(others.rows()).noneMatch(row -> row.containsKey("withheld"));
        assertThat(others.remarks()).isEmpty();
    }

    @Test
    void shouldSayThatIssuesAreWithheld_whenTheProgramHidesThem() throws Exception {
        when(chart.getIssues(OperationFixture.PATIENT, null)).thenReturn(List.of(found(1, "250", false, 9)));
        when(chart.filterIssues(any(), anyString(), anyList(), anyString())).thenReturn(List.of());

        assertThat(issues.execute(fixture.reading(), Map.of("codes", List.of("250"))).state()).isEqualTo(OperationResult.State.DENIED);
        assertThat(issues.execute(fixture.reading(), Map.of("codes", List.of("401"))).state()).isEqualTo(OperationResult.State.OK);
    }

    @Test
    void shouldSayThatNotesAreWithheld_whenLockedOrHiddenByTheProgram() throws Exception {
        when(chart.getIssueByCode("RiskFactors")).thenReturn(issue(11, "RiskFactors"));
        var open = note("FAKE smoker", false);
        var locked = note("FAKE secret", true);
        var input = Map.<String, Object>of("issues", List.of("RiskFactors"));
        when(chart.getActiveNotes(fixture.user, PATIENT, new String[] {"11"})).thenReturn(List.of(open, locked));
        assertThat(notes.execute(fixture.reading(), input).rows()).singleElement().satisfies(row -> assertThat(row).containsEntry("withheld", true));

        doReturn(List.of()).when(chart).filterNotes(any(), anyString(), any(), anyString());
        assertThat(notes.execute(fixture.reading(), input).state()).isEqualTo(OperationResult.State.DENIED);
    }
}
