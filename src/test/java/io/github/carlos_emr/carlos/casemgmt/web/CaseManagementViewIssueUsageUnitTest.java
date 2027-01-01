/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.casemgmt.web;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementNoteDAO;
import io.github.carlos_emr.carlos.casemgmt.dao.IssueDAO;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementIssue;
import io.github.carlos_emr.carlos.casemgmt.model.Issue;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManagerImpl;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

/** The chart and note editor use one list loader. Usage and permission to edit are independent. */
@Tag("unit")
@Tag("casemgmt")
class CaseManagementViewIssueUsageUnitTest extends CarlosUnitTestBase {
    private final CaseManagementManagerImpl manager = mock(CaseManagementManagerImpl.class);
    private final CaseManagementNoteDAO notes = mock(CaseManagementNoteDAO.class);
    private final IssueDAO issues = mock(IssueDAO.class);
    private final CaseManagementIssueListLoader loader = new CaseManagementIssueListLoader(manager, issues, notes);

    @Test
    void shouldSkipUsageLookup_whenNoLocalIssuesAreVisible() {
        var actor = mock(LoggedInInfo.class);
        when(manager.getIssues(101, false)).thenReturn(List.of());
        when(manager.getIssues(101, null)).thenReturn(List.of());

        var rows = new ArrayList<CheckBoxBean>();
        loader.addLocalIssues(actor, "4249", rows, 101, true, 3);
        loader.addLocalIssues(actor, "4249", rows, 101, false, 3);

        assertThat(rows).isEmpty();
        verifyNoInteractions(notes);
    }

    @ParameterizedTest
    @CsvSource({"4249, true", "5000, false"})
    void shouldBatchVisibleChartIssues_whenResolvedIssuesAreHidden(String provider, boolean writable) {
        var actor = mock(LoggedInInfo.class);
        when(actor.getLoggedInProviderNo()).thenReturn(provider);
        var used = issue(92L, 7L);
        var unused = issue(91L, 8L);
        when(manager.getIssues(101, false)).thenReturn(List.of(used, unused, used));
        when(manager.writableIssueIdsForDisplay(actor, 3, List.of(used, unused, used)))
                .thenReturn(writable ? Set.of(91L, 92L) : Set.of());

        var rows = new ArrayList<CheckBoxBean>();
        load(() -> loader.addLocalIssues(actor, provider, rows, 101, true, 3));

        assertRows(rows, used, unused, writable);
    }

    @ParameterizedTest
    @CsvSource({"4249, true", "5000, false"})
    void shouldBatchEditorIssues_includingResolvedRows(String provider, boolean writable) {
        var actor = mock(LoggedInInfo.class);
        when(actor.getLoggedInProviderNo()).thenReturn(provider);
        var used = issue(92L, 7L);
        var unused = issue(91L, 8L);
        when(unused.isResolved()).thenReturn(true);
        when(manager.getIssues(101, null)).thenReturn(List.of(used, unused, used));
        // The editor shares the chart loader. Resolve each distinct issue role once for this provider.
        when(manager.writableIssueIdsForDisplay(actor, 3, List.of(used, unused, used))).thenCallRealMethod();
        when(manager.hasIssueWriteAccess(used, provider, 3)).thenReturn(writable);
        when(manager.hasIssueWriteAccess(unused, provider, 3)).thenReturn(writable);

        var rows = new ArrayList<CheckBoxBean>();
        load(() -> loader.addLocalIssues(actor, provider, rows, 101, false, 3));

        assertRows(rows, used, unused, writable);
        assertThat(rows.get(1).getIssueDisplay().getResolved()).isEqualTo("resolved");
        verify(manager).writableIssueIdsForDisplay(actor, 3, List.of(used, unused, used));
        verify(manager).hasIssueWriteAccess(used, provider, 3);
        verify(manager).hasIssueWriteAccess(unused, provider, 3);
    }

    @ParameterizedTest
    @CsvSource({"true, false", "false, true"})
    void shouldKeepUsageAndWriteAccessIndependent_whenTheBatchHasMixedPermissions(
            boolean usedWritable, boolean unusedWritable) {
        var actor = mock(LoggedInInfo.class);
        when(actor.getLoggedInProviderNo()).thenReturn("4249");
        var used = issue(92L, 7L);
        var unused = issue(91L, 8L);
        var local = List.of(used, unused, used);
        when(manager.getIssues(101, false)).thenReturn(local);
        when(manager.writableIssueIdsForDisplay(actor, 3, local)).thenCallRealMethod();
        when(manager.hasIssueWriteAccess(used, "4249", 3)).thenReturn(usedWritable);
        when(manager.hasIssueWriteAccess(unused, "4249", 3)).thenReturn(unusedWritable);

        var rows = new ArrayList<CheckBoxBean>();
        load(() -> loader.addLocalIssues(actor, "4249", rows, 101, true, 3));

        assertThat(rows).extracting(CheckBoxBean::getIssue).containsExactly(used, unused, used);
        assertThat(rows.getFirst()).isNotSameAs(rows.getLast());
        assertThat(rows).extracting(CheckBoxBean::isUsed).containsExactly(true, false, true);
        assertThat(rows).extracting(row -> row.getIssueDisplay().isWriteAccess())
                .containsExactly(usedWritable, unusedWritable, usedWritable);
        verify(manager).writableIssueIdsForDisplay(actor, 3, local);
        verify(manager).hasIssueWriteAccess(used, "4249", 3);
        verify(manager).hasIssueWriteAccess(unused, "4249", 3);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = "5000")
    void shouldSkipPermissionLookup_whenTheActorIsAbsentOrDiffersFromTheProvider(String signedInProvider) {
        LoggedInInfo actor = signedInProvider == null ? null : mock(LoggedInInfo.class);
        if (actor != null) when(actor.getLoggedInProviderNo()).thenReturn(signedInProvider);
        var used = issue(92L, 7L);
        var unused = issue(91L, 8L);
        when(manager.getIssues(101, false)).thenReturn(List.of(used, unused, used));

        var rows = new ArrayList<CheckBoxBean>();
        load(() -> loader.addLocalIssues(actor, "4249", rows, 101, true, 3));

        assertRows(rows, used, unused, false);
        verify(manager).getIssues(101, false);
        verifyNoMoreInteractions(manager);
    }

    private CaseManagementIssue issue(long caseId, long catalogId) {
        var issue = new Issue();
        issue.setCode("FAKE-" + catalogId);
        issue.setRole("FAKE-ROLE-" + catalogId);
        when(issues.getIssue(catalogId)).thenReturn(issue);
        var local = mock(CaseManagementIssue.class);
        when(local.getId()).thenReturn(caseId);
        when(local.getIssue_id()).thenReturn(catalogId);
        when(local.getIssue()).thenReturn(issue);
        return local;
    }

    private void load(Runnable addLocalIssues) {
        when(notes.findUsedIssueIds(eq(101), anyCollection())).thenReturn(Set.of(92L));
        var properties = mock(CarlosProperties.class);
        when(properties.isProgramsEnabled()).thenReturn(true);
        when(properties.getProperty("COMMUNITY_ISSUE_CODETYPE")).thenReturn("icd10");
        try (var config = mockStatic(CarlosProperties.class)) {
            config.when(CarlosProperties::getInstance).thenReturn(properties);
            addLocalIssues.run();
        }
        verify(notes).findUsedIssueIds(eq(101), argThat(ids -> Set.copyOf(ids).equals(Set.of(91L, 92L))));
        verifyNoMoreInteractions(notes);
    }

    private static void assertRows(List<CheckBoxBean> rows, CaseManagementIssue used, CaseManagementIssue unused,
                                   boolean writable) {
        assertThat(rows).extracting(CheckBoxBean::getIssue).containsExactly(used, unused, used);
        assertThat(rows.getFirst()).isNotSameAs(rows.getLast());
        assertThat(rows).extracting(CheckBoxBean::isUsed).containsExactly(true, false, true);
        assertThat(rows).extracting(CheckBoxBean::getChecked).containsOnly("off");
        assertThat(rows).extracting(row -> row.getIssueDisplay().getLocation()).containsOnly("local");
        assertThat(rows).extracting(row -> row.getIssueDisplay().isWriteAccess()).containsOnly(writable);
    }
}
