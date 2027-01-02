/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
 *
 * The session it sets up comes from CaseManagementObservationDateUnitTest.java.
 */
package io.github.carlos_emr.carlos.casemgmt.web;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.stream.LongStream;
import java.util.stream.Stream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;

import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext;
import io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementIssueDAO;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementIssue;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import io.github.carlos_emr.carlos.casemgmt.model.Issue;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.casemgmt.web.formbeans.CaseManagementEntryFormBean;
import io.github.carlos_emr.carlos.commn.dao.SecObjPrivilegeDao;
import io.github.carlos_emr.carlos.commn.model.SecObjPrivilege;
import io.github.carlos_emr.carlos.commn.model.SecObjPrivilegePrimaryKey;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.model.security.Secuserrole;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * What the classic note editor saves of the rows that a user ticks on its issue search page.
 *
 * <p>The session holds the results of the last search of a chart window only. A search in a second tab replaces those
 * that the first tab still shows. The page therefore sends which issues are ticked, not where they stood, and an issue
 * that the last search did not find is refused.</p>
 *
 * @since 2026-12-29
 */
@Tag("unit")
@Tag("casemgmt")
@DisplayName("Ticked rows of the classic issue search")
class IssueSearchSelectionUnitTest extends CarlosUnitTestBase {

    private static final String RESULTS_REPLACED = "casemgmt.issueSearch.msgResultsReplaced";
    private static final String ISSUES_CHANGED = "casemgmt.issueSearch.msgIssuesChanged";
    private static final String NOTHING_SELECTED = "casemgmt.issueSearch.msgNothingSelected";
    private static final String ONE_ISSUE_ONLY = "casemgmt.issueSearch.msgOneIssueOnly";

    /** What the page was opened for. */
    enum Purpose { ADD_ISSUES, CHANGE_DIAGNOSIS }

    private final MockHttpSession session = new MockHttpSession();
    private final SecurityInfoManager permissions = mock(SecurityInfoManager.class);
    private final CaseManagementManager manager = mock(CaseManagementManager.class);
    private final CaseManagementIssueDAO patientIssues = mock(CaseManagementIssueDAO.class);
    private final CaseManagementEntryFormBean editor = new CaseManagementEntryFormBean();
    private final CheckBoxBean patientIssue = new CheckBoxBean();
    private final List<Long> saved = new ArrayList<>();

    private MockHttpServletResponse response;
    private PageMessages messages;

    @BeforeEach
    void openEditor() {
        LoggedInInfo user = mock(LoggedInInfo.class);
        when(user.getLoggedInProviderNo()).thenReturn("999998");
        LoggedInInfo.setLoggedInInfoIntoSession(session, user);
        session.setAttribute("userrole", "doctor");
        when(permissions.hasPrivilege(eq(user), anyString(), anyString(), any())).thenReturn(true);
        when(permissions.isAllowedAccessToPatientRecord(user, 101)).thenReturn(true);
        Secuserrole doctorRole = new Secuserrole();
        doctorRole.setRoleName("doctor");
        when(permissions.getRoles(user)).thenReturn(List.of(doctorRole));
        SecObjPrivilegeDao privileges = createAndRegisterMock(SecObjPrivilegeDao.class);
        SecObjPrivilege issueWrite = new SecObjPrivilege();
        issueWrite.setId(new SecObjPrivilegePrimaryKey("doctor", "_casemgmt.issues"));
        issueWrite.setPrivilege("x");
        when(privileges.findByObjectNames(List.of("_casemgmt.issues"))).thenReturn(List.of(issueWrite));
        MockHttpServletRequest chart = new MockHttpServletRequest();
        chart.setSession(session);
        chart.setParameter("demographicNo", "101");
        ChartProgramContext.remember(chart, "7");

        patientIssue.getIssue().setId(91L);
        patientIssue.getIssue().setDemographic_no(101);
        patientIssue.getIssue().setIssue(issue(51));
        patientIssue.getIssue().setIssue_id(51L);
        editor.setIssueCheckList(new ArrayList<>(List.of(patientIssue)));
        editor.setCaseNote(new CaseManagementNote());
        session.setAttribute("caseManagementEntryForm101", editor);

        when(patientIssues.findById(91L)).thenReturn(patientIssue.getIssue());
        when(manager.canWriteIssue(eq(user), any(), anyInt())).thenReturn(true);
        LongStream.rangeClosed(51, 55).forEach(id -> when(manager.getIssue(String.valueOf(id))).thenReturn(issue(id)));
        when(manager.addCaseIssues(eq(101), any())).thenAnswer(call -> {
            List<CaseManagementIssue> added = call.getArgument(1);
            added.forEach(issue -> {
                saved.add(issue.getIssue_id());
                issue.setId(100 + issue.getIssue_id());
            });
            return added;
        });
        when(manager.changeDiagnosis(any(), any())).thenAnswer(call -> {
            saved.add(call.getArgument(1));
            return call.getArgument(0);
        });
    }

    @ParameterizedTest
    @EnumSource
    @DisplayName("should save the issue the user has ticked, when a search in another tab has put another one in its row")
    void shouldSaveTheTickedIssue_whenAnotherSearchHasPutAnotherOneInItsRow(Purpose purpose) throws Exception {
        search(52, 53);
        search(53, 52);

        assertThat(add(purpose, "52")).isEqualTo("casemgmt/CaseManagementEntry");

        assertThat(saved).containsExactly(52L);
    }

    @ParameterizedTest
    @CsvSource({"ADD_ISSUES, 52", "ADD_ISSUES, 53 52", "ADD_ISSUES, 999", "CHANGE_DIAGNOSIS, 52", "CHANGE_DIAGNOSIS, FAKE"})
    @DisplayName("should save nothing and say so, when a ticked issue is not among the results of the last search")
    void shouldSaveNothing_whenATickedIssueIsNotInTheLastResults(Purpose purpose, String ticked) throws Exception {
        search(52, 53);
        CheckIssueBoxBean[] lastResults = search(53, 54);

        assertRefused(add(purpose, ticked.split(" ")), 409, RESULTS_REPLACED, lastResults);
    }

    @Test
    @DisplayName("should ask for another search, when the note was opened again and has no results")
    void shouldAskForAnotherSearch_whenTheEditorHasNoResults() throws Exception {
        search(52, 53);
        editor.setNewIssueCheckList(null);

        assertRefused(add(Purpose.ADD_ISSUES, "52"), 409, RESULTS_REPLACED, null);
    }

    @Test
    @DisplayName("should ask for another search, when the note editor is gone")
    void shouldAskForAnotherSearch_whenTheEditorIsGone() throws Exception {
        CheckIssueBoxBean[] results = search(52, 53);
        session.removeAttribute("caseManagementEntryForm101");

        assertRefused(add(Purpose.ADD_ISSUES, "52"), 409, RESULTS_REPLACED, results);
    }

    @Test
    @DisplayName("should show the search page with the reason, when a search is sent after the note editor is gone")
    void shouldSayThatTheEditorIsGone_whenAnotherSearchIsSent() throws Exception {
        CheckIssueBoxBean[] results = search(52, 53);
        session.removeAttribute("caseManagementEntryForm101");
        when(manager.searchIssues("999998", "7", "FAKE")).thenReturn(List.of(issue(54)));

        assertRefused(send("issueSearch", fields -> { }), 409, ISSUES_CHANGED, results);
    }

    @Test
    @DisplayName("should give the typed text back, when the search page is asked for after the note editor is gone")
    void shouldGiveTheTypedTextBack_whenTheEditorIsGone() throws Exception {
        session.removeAttribute("caseManagementEntryForm101");
        MockHttpServletRequest[] sent = new MockHttpServletRequest[1];

        String outcome = send("addNewIssue", fields -> {
            fields.setParameter("caseNote_note", "FAKE text that is not saved");
            sent[0] = fields;
        });

        assertThat(outcome).isEqualTo("casemgmt/closeWithError");
        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(sent[0].getAttribute("unsavedNoteText")).isEqualTo("FAKE text that is not saved");
    }

    @ParameterizedTest
    @EnumSource
    @DisplayName("should say that nothing is ticked")
    void shouldAskForATick_whenNothingIsTicked(Purpose purpose) throws Exception {
        CheckIssueBoxBean[] results = search(52, 53);

        assertRefused(add(purpose), 400, NOTHING_SELECTED, results);
    }

    /** A page that is open since before an update sends the position of a row. It can mean another issue. */
    @Test
    @DisplayName("should not take the position of a row for a tick")
    void shouldAskForATick_whenOnlyAPositionIsSent() throws Exception {
        CheckIssueBoxBean[] results = search(52, 53);

        String outcome = send("issueAdd", fields -> fields.setParameter("newIssueCheckList[0].checked", "true"));

        assertRefused(outcome, 400, NOTHING_SELECTED, results);
    }

    @Test
    @DisplayName("should save nothing and ask for one issue, when two are ticked to replace one diagnosis")
    void shouldAskForOneIssue_whenTwoAreTickedToReplaceOneDiagnosis() throws Exception {
        CheckIssueBoxBean[] results = search(52, 53);

        assertRefused(add(Purpose.CHANGE_DIAGNOSIS, "52", "53"), 400, ONE_ISSUE_ONLY, results);
    }

    @Test
    @DisplayName("should add every ticked issue once, in the order of the page")
    void shouldAddEveryTickedIssueOnce_inTheOrderOfThePage() throws Exception {
        search(52, 53, 54);

        assertThat(add(Purpose.ADD_ISSUES, "54", "52", "54")).isEqualTo("casemgmt/CaseManagementEntry");

        assertThat(saved).containsExactly(54L, 52L);
        assertThat(editor.getIssueCheckList()).hasSize(3).startsWith(patientIssue)
                .allSatisfy(row -> assertThat(row.getIssue().getDemographic_no()).isEqualTo(101));
        assertThat(editor.getIssueCheckList().subList(1, 3)).allSatisfy(row -> assertThat(row.getChecked()).isEqualTo("on"));
    }

    @Test
    @DisplayName("should leave the search results alone, when the autocomplete field adds an issue")
    void shouldKeepTheSearchResults_whenTheAutocompleteFieldAddsAnIssue() throws Exception {
        CheckIssueBoxBean[] results = search(52, 53);

        assertThat(send("makeIssue", fields -> fields.setParameter("newIssueId", "55")))
                .isEqualTo("casemgmt/CaseManagementEntry");

        assertThat(saved).containsExactly(55L);
        assertThat(editor.getNewIssueCheckList()).isSameAs(results);
    }

    /** A search of this chart window, in whichever tab, and what the session holds of it. */
    private CheckIssueBoxBean[] search(long... found) throws Exception {
        List<Issue> issues = LongStream.of(found).mapToObj(IssueSearchSelectionUnitTest::issue).toList();
        when(manager.searchIssues("999998", "7", "FAKE")).thenReturn(issues);
        assertThat(send("issueSearch", fields -> { })).isEqualTo("casemgmt/IssueSearch");
        return editor.getNewIssueCheckList();
    }

    /** The button "add checked issue" of the search page. */
    private String add(Purpose purpose, String... ticked) throws Exception {
        return send(purpose == Purpose.CHANGE_DIAGNOSIS ? "submitChangeDiagnosis" : "issueAdd", fields -> {
            if (purpose == Purpose.CHANGE_DIAGNOSIS) {
                fields.setParameter("change_diagnosis", "true");
                fields.setParameter("changeDiagnosisIssueId", "91:51");
            }
            Stream.of(ticked).forEach(id -> fields.addParameter("issueId", id));
        });
    }

    /** Every request has a controller of its own, and all of a chart window share its editor in the session. */
    private String send(String operation, Consumer<MockHttpServletRequest> fields) throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/CaseManagementEntry");
        request.setSession(session);
        request.setParameter("demographicNo", "101");
        fields.accept(request);
        response = new MockHttpServletResponse();
        messages = PageRequests.messageKeys();
        CaseManagementIssueController controller = newController(CaseManagementIssueController.class, manager,
                permissions, patientIssues, mock(CaseManagementIssueListLoader.class));
        request.setParameter("searString", "FAKE");
        return PageRequests.call(controller, operation, request, response, messages);
    }

    /** The search page comes back with a reason. Nothing is saved, and the editor in the session is as it was. */
    private void assertRefused(String outcome, int status, String reason, CheckIssueBoxBean[] results) {
        assertThat(saved).isEmpty();
        assertThat(outcome).isEqualTo("casemgmt/IssueSearch");
        assertThat(response.getStatus()).isEqualTo(status);
        assertThat(messages.errors()).containsExactly(reason);
        assertThat(editor.getNewIssueCheckList()).isSameAs(results);
        assertThat(editor.getIssueCheckList()).containsExactly(patientIssue);
        assertThat(patientIssue.getIssue().getIssue_id()).isEqualTo(51L);
        assertThat(patientIssue.getChecked()).isEqualTo("off");
    }

    private static Issue issue(long id) {
        Issue issue = new Issue();
        issue.setId(id);
        issue.setCode("FAKE" + id);
        issue.setRole("doctor");
        issue.setDescription("FAKE diagnosis " + id);
        return issue;
    }
}
