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
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.mock.web.MockHttpServletRequest;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

/** Both local issue lists use the same usage flags but obtain write access independently. */
@Tag("unit")
@Tag("casemgmt")
class CaseManagementViewIssueUsageUnitTest extends CarlosUnitTestBase {
    private final CaseManagementManager manager = mock(CaseManagementManager.class);
    private final CaseManagementNoteDAO notes = mock(CaseManagementNoteDAO.class);
    private final IssueDAO issues = mock(IssueDAO.class);

    @Test
    void shouldSkipUsageLookup_whenNoLocalIssuesAreVisible() {
        var chart = mock(CaseManagementView2Action.class, CALLS_REAL_METHODS);
        chart.caseManagementMgr = manager;
        injectDependency(chart, "caseManagementNoteDao", notes);
        var editor = mock(CaseManagementViewAction.class, CALLS_REAL_METHODS);
        injectDependency(editor, "caseManagementManager", manager);
        injectDependency(editor, "caseManagementNoteDao", notes);
        when(manager.getIssues(101, false)).thenReturn(List.of());

        var rows = new ArrayList<CheckBoxBean>();
        chart.addLocalIssues("4249", rows, 101, true, 3);
        editor.addLocalIssues("4249", rows, 101, true, 3);

        assertThat(rows).isEmpty();
        verifyNoInteractions(notes);
    }

    @ParameterizedTest
    @CsvSource({"4249, true", "5000, false"})
    void shouldBatchVisibleChartIssues_whenResolvedIssuesAreHidden(String provider, boolean writable) {
        var view = mock(CaseManagementView2Action.class, CALLS_REAL_METHODS);
        view.caseManagementMgr = manager;
        view.request = new MockHttpServletRequest();
        var actor = mock(LoggedInInfo.class);
        when(actor.getLoggedInProviderNo()).thenReturn(provider);
        LoggedInInfo.setLoggedInInfoIntoSession(view.request.getSession(), actor);
        var used = issue(92L, 7L);
        var unused = issue(91L, 8L);
        when(manager.getIssues(101, false)).thenReturn(List.of(used, unused, used));
        when(manager.writableIssueIdsForDisplay(actor, 3, List.of(used, unused, used)))
                .thenReturn(writable ? Set.of(91L, 92L) : Set.of());

        var rows = new ArrayList<CheckBoxBean>();
        load(view, () -> view.addLocalIssues(provider, rows, 101, true, 3));

        assertRows(rows, used, unused, writable);
    }

    @ParameterizedTest
    @CsvSource({"4249, true", "5000, false"})
    void shouldBatchEditorIssues_includingResolvedRows(String provider, boolean writable) {
        var view = mock(CaseManagementViewAction.class, CALLS_REAL_METHODS);
        injectDependency(view, "caseManagementManager", manager);
        var used = issue(92L, 7L);
        var unused = issue(91L, 8L);
        when(unused.isResolved()).thenReturn(true);
        when(manager.getIssues(101, null)).thenReturn(List.of(used, unused, used));
        when(used.isWriteAccess(provider, 3)).thenReturn(writable);
        when(unused.isWriteAccess(provider, 3)).thenReturn(writable);

        var rows = new ArrayList<CheckBoxBean>();
        load(view, () -> view.addLocalIssues(provider, rows, 101, false, 3));

        assertRows(rows, used, unused, writable);
        assertThat(rows.get(1).getIssueDisplay().getResolved()).isEqualTo("resolved");
    }

    private CaseManagementIssue issue(long caseId, long catalogId) {
        var issue = new Issue();
        issue.setCode("FAKE-" + catalogId);
        when(issues.getIssue(catalogId)).thenReturn(issue);
        var local = mock(CaseManagementIssue.class);
        when(local.getId()).thenReturn(caseId);
        when(local.getIssue_id()).thenReturn(catalogId);
        return local;
    }

    private void load(Object view, Runnable addLocalIssues) {
        injectDependency(view, "issueDao", issues);
        injectDependency(view, "caseManagementNoteDao", notes);
        when(notes.findUsedIssueIds(eq(101), anyCollection())).thenReturn(Set.of(92L));
        var properties = mock(CarlosProperties.class);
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
