/**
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
 */
package io.github.carlos_emr.carlos.www;

import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;

import io.github.carlos_emr.carlos.admin.service.IssueEditorService;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.casemgmt.model.Issue;
import io.github.carlos_emr.carlos.commn.dao.SecRoleDao;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.services.IssueAdminManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@Tag("unit")
@Tag("admin")
@DisplayName("Issue editor in the administration")
class IssueAdminControllerUnitTest extends CarlosUnitTestBase {
    private static final String LIST = "/WEB-INF/jsp/admin/issues/issueAdminList.jsp";
    private static final String FORM = "/WEB-INF/jsp/admin/issues/issueAdminForm.jsp";

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final IssueAdminManager issues = mock(IssueAdminManager.class);
    private final SecRoleDao roles = mock(SecRoleDao.class);
    private PageServletFixture servlet;

    @BeforeEach
    void startServlet() {
        when(roles.findAllNames()).thenReturn(List.of("doctor", "nurse"));
        servlet = PageServletFixture.with(rights, IssueAdminController.class,
                () -> new IssueAdminController(new IssueEditorService(issues, roles), rights));
    }

    @AfterEach
    void stopServlet() {
        servlet.close();
    }

    private void grant(String object, String... levels) {
        for (String level : levels) {
            when(rights.hasPrivilege(any(), eq(object), eq(level), isNull())).thenReturn(true);
        }
    }

    private Issue stored(long id, String code, String type) {
        Issue issue = new Issue();
        issue.setId(id);
        issue.setCode(code);
        issue.setDescription("FAKE old description");
        issue.setRole("doctor");
        issue.setType(type);
        issue.setPriority("HIGH");
        issue.setSortOrderId(42);
        when(issues.getIssueAdmin(String.valueOf(id))).thenReturn(issue);
        when(issues.findCandidatesByCode(code)).thenReturn(List.of(issue));
        return issue;
    }

    private MockHttpServletRequest form(String... fields) {
        MockHttpServletRequest request = servlet.signedIn("POST", "/issueAdminSave");
        request.setParameter("id", "");
        request.setParameter("code", "FAKE01");
        request.setParameter("description", "FAKE description");
        request.setParameter("role", "doctor");
        for (int i = 0; i < fields.length; i += 2) {
            request.setParameter(fields[i], fields[i + 1]);
        }
        return request;
    }

    private MockHttpServletRequest page(MockHttpServletRequest request, String jsp) throws Exception {
        MockHttpServletResponse response = servlet.send(request);
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getForwardedUrl()).isEqualTo(jsp);
        return request;
    }

    private Issue saved() {
        ArgumentCaptor<Issue> saved = ArgumentCaptor.captor();
        verify(issues).saveIssueAdmin(saved.capture());
        return saved.getValue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"_admin", "_admin.issueEditor"})
    void shouldListTheIssues_withEitherReadRight(String right) throws Exception {
        grant(right, "r");
        List<Issue> all = List.of(stored(1, "250", Issue.SYSTEM));
        when(issues.getIssueAdmins()).thenReturn(all);

        assertThat(page(servlet.signedIn("GET", "/issueAdmin"), LIST).getAttribute("issueAdmins")).isEqualTo(all);
    }

    @ParameterizedTest
    @CsvSource({"GET, /issueAdmin, 'r'", "GET, /issueAdminEdit, 'w'", "POST, /issueAdminSave, 'w'"})
    void shouldRefuseTheUser_withoutTheRightOfTheOperation(String method, String address, String level) throws Exception {
        for (String object : List.of("_admin", "_admin.issueEditor")) {
            grant(object, level.equals("w") ? "r" : "w");
        }

        assertThat(servlet.send(servlet.signedIn(method, address)).getStatus()).isEqualTo(403);
        verifyNoInteractions(issues);
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "HEAD"})
    void shouldStoreNothing_forAnotherMethodThanPost(String method) throws Exception {
        grant("_admin.issueEditor", "r", "w");
        MockHttpServletRequest request = form();
        request.setMethod(method);

        MockHttpServletResponse response = servlet.send(request);

        assertThat(response.getStatus()).isEqualTo(405);
        assertThat(response.getHeader("Allow")).contains("POST");
        verifyNoInteractions(issues);
    }

    @ParameterizedTest
    @ValueSource(strings = {"save", "delete", "edit"})
    void shouldRefuseAnOperation_atTheAddressOfTheList(String operation) throws Exception {
        grant("_admin", "r", "w");
        MockHttpServletRequest request = servlet.signedIn("GET", "/issueAdmin");
        request.setParameter("method", operation);

        assertThat(servlet.send(request).getStatus()).isEqualTo(400);
        verifyNoInteractions(issues);
    }

    @Test
    void shouldOpenAnEmptyForm_forANewIssue() throws Exception {
        grant("_admin.issueEditor", "w");

        MockHttpServletRequest request = page(servlet.signedIn("GET", "/issueAdminEdit"), FORM);

        assertThat(request.getAttribute("issueAdmin")).isEqualTo(new IssueAdminForm(null, null, null, null));
        assertThat(request.getAttribute("roles")).isEqualTo(List.of("doctor", "nurse"));
    }

    @Test
    void shouldFillTheForm_withAnIssueOfTheClinic() throws Exception {
        grant("_admin.issueEditor", "w");
        stored(12, "FAKE12", Issue.CUSTOM_ISSUE);
        MockHttpServletRequest request = servlet.signedIn("GET", "/issueAdminEdit");
        request.setParameter("id", "12");

        assertThat(page(request, FORM).getAttribute("issueAdmin"))
                .isEqualTo(new IssueAdminForm(12L, "FAKE12", "FAKE old description", "doctor"));
    }

    @Test
    void shouldProtectTheIssuesOfACodingSystem_fromEditAndSave() throws Exception {
        grant("_admin.issueEditor", "r", "w");
        stored(55, "250", Issue.SYSTEM);
        MockHttpServletRequest edit = servlet.signedIn("GET", "/issueAdminEdit");
        edit.setParameter("id", "55");

        for (MockHttpServletRequest request : List.of(edit, form("id", "55"))) {
            assertThat(page(request, LIST).getAttribute("actionErrors")).asList()
                    .containsExactly("System coding issues cannot be modified.");
        }
        verify(issues, never()).saveIssueAdmin(any());
        logActionMock.verifyNoInteractions();
    }

    @Test
    void shouldShowTheListWithAnError_whenTheIssueIsGone() throws Exception {
        grant("_admin.issueEditor", "r", "w");
        MockHttpServletRequest edit = servlet.signedIn("GET", "/issueAdminEdit");
        edit.setParameter("id", "999");

        for (MockHttpServletRequest request : List.of(edit, form("id", "999"))) {
            assertThat(page(request, LIST).getAttribute("actionErrors")).asList()
                    .containsExactly("No issue found with this id.");
        }
        verify(issues, never()).saveIssueAdmin(any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"not-a-number", "0", "-1"})
    void shouldRefuseANumberThatNoIssueCanHave_onEditAndSave(String id) throws Exception {
        grant("_admin.issueEditor", "w");
        MockHttpServletRequest edit = servlet.signedIn("GET", "/issueAdminEdit");
        edit.setParameter("id", id);

        assertThat(servlet.send(edit).getStatus()).isEqualTo(400);
        assertThat(servlet.send(form("id", id)).getStatus()).isEqualTo(400);
        verifyNoInteractions(issues);
    }

    @Test
    void shouldStoreANewIssueAsOneOfTheClinic_andGoToTheList() throws Exception {
        grant("_admin.issueEditor", "w");

        MockHttpServletResponse response = servlet.send(form("code", " FAKE01 ", "description", " FAKE description "));

        assertThat(response.getRedirectedUrl()).isEqualTo("/carlos/issueAdmin?saved=true");
        Issue issue = saved();
        assertThat(issue.getCode()).isEqualTo("FAKE01");
        assertThat(issue.getDescription()).isEqualTo("FAKE description");
        assertThat(issue.getRole()).isEqualTo("doctor");
        assertThat(issue.getType()).isEqualTo(Issue.CUSTOM_ISSUE);
        assertThat(issue.getUpdate_date()).isNotNull();
        logActionMock.verify(() -> LogAction.addLogSynchronous(any(), eq("IssueAdmin.create"), eq("issueId=null")));
    }

    @Test
    void shouldSayThatTheIssueWasSaved_onTheList() throws Exception {
        grant("_admin", "r");
        MockHttpServletRequest request = servlet.signedIn("GET", "/issueAdmin");
        request.setParameter("saved", "true");

        assertThat(page(request, LIST).getAttribute("actionMessages")).asList()
                .containsExactly("Issue has been saved successfully.");
    }

    @Test
    void shouldKeepWhatTheFormDoesNotShow_whenAnIssueIsChanged() throws Exception {
        grant("_admin.issueEditor", "w");
        stored(88, "FAKE88", Issue.CUSTOM_ISSUE);

        assertThat(servlet.send(form("id", "88", "code", "FAKE88", "description", "FAKE new")).getStatus()).isEqualTo(302);

        Issue issue = saved();
        assertThat(issue.getId()).isEqualTo(88L);
        assertThat(issue.getType()).isEqualTo(Issue.CUSTOM_ISSUE);
        assertThat(issue.getPriority()).isEqualTo("HIGH");
        assertThat(issue.getSortOrderId()).isEqualTo(42);
        assertThat(issue.getDescription()).isEqualTo("FAKE new");
        logActionMock.verify(() -> LogAction.addLogSynchronous(any(), eq("IssueAdmin.update"), eq("issueId=88")));
    }

    @Test
    void shouldChangeAnOldIssueWithoutAType_andGiveItTheTypeOfTheClinic() throws Exception {
        grant("_admin.issueEditor", "w");
        stored(42, "LEGACY_1", null);

        assertThat(servlet.send(form("id", "42", "code", "LEGACY_1")).getStatus()).isEqualTo(302);

        assertThat(saved().getType()).isEqualTo(Issue.CUSTOM_ISSUE);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
        "code        |       | Code and description are required.",
        "description |       | Code and description are required.",
        "role        |       | Issue role is required.",
        "role        | clerk | Selected role is not valid."})
    void shouldShowTheFormAgainWithWhatWasEntered_whenAValueIsNotAccepted(String field, String value, String text)
            throws Exception {
        grant("_admin.issueEditor", "w");
        String entered = value == null ? "" : value;

        MockHttpServletRequest request = page(form(field, entered), FORM);

        assertThat(request.getAttribute("actionErrors")).asList().containsExactly(text);
        assertThat(request.getAttribute("issueAdmin")).isEqualTo(new IssueAdminForm(null,
                field.equals("code") ? entered : "FAKE01", field.equals("description") ? entered : "FAKE description",
                field.equals("role") ? entered : "doctor"));
        assertThat(request.getAttribute("roles")).isEqualTo(List.of("doctor", "nurse"));
        verify(issues, never()).saveIssueAdmin(any());
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
        "code        | 20  | Issue code must be 20 characters or fewer.",
        "description | 255 | Issue description must be 255 characters or fewer.",
        "role        | 100 | Issue role must be 100 characters or fewer."})
    void shouldRefuseATextOverItsLimit_andAcceptOneAtTheLimit(String field, int limit, String text) throws Exception {
        grant("_admin.issueEditor", "w");
        when(roles.findAllNames()).thenReturn(List.of("doctor", "F".repeat(100)));

        assertThat(page(form(field, "F".repeat(limit + 1)), FORM).getAttribute("actionErrors")).asList().containsExactly(text);
        verify(issues, never()).saveIssueAdmin(any());

        assertThat(servlet.send(form(field, "F".repeat(limit))).getStatus()).isEqualTo(302);
    }

    @Test
    void shouldRefuseTheCodeOfAnotherIssue_whateverItsLetterCase() throws Exception {
        grant("_admin.issueEditor", "w");
        Issue other = stored(10, "Asthma", Issue.CUSTOM_ISSUE);
        when(issues.findCandidatesByCode("ASTHMA")).thenReturn(List.of(other));

        assertThat(page(form("code", "ASTHMA"), FORM).getAttribute("actionErrors")).asList()
                .containsExactly("Issue code already exists.");
        verify(issues, never()).saveIssueAdmin(any());
    }

    /** Opens the form for a new issue and returns the token it was given. */
    private String openedForm(MockHttpSession session) throws Exception {
        MockHttpServletRequest request = servlet.signedIn("GET", "/issueAdminEdit");
        request.setSession(session);
        return (String) page(request, FORM).getAttribute("submissionToken");
    }

    private MockHttpServletRequest sent(MockHttpSession session, String token, String... fields) {
        MockHttpServletRequest request = form(fields);
        request.setSession(session);
        request.setParameter(FormSubmissionGuard.PARAMETER, token);
        return request;
    }

    private MockHttpSession session() {
        return (MockHttpSession) servlet.signedIn("GET", "/issueAdmin").getSession();
    }

    /** A code looked up before the lock could be stored by a colleague while this request waits for it. */
    @Test
    void shouldWaitForAColleague_beforeTheCodeIsLookedUp() throws Exception {
        grant("_admin", "w");
        stored(7, "FAKE07", Issue.CUSTOM_ISSUE);

        assertThat(servlet.send(form("id", "7")).getStatus()).isEqualTo(302);

        InOrder steps = inOrder(roles, issues);
        steps.verify(roles).lockRoleAdministration();
        steps.verify(issues).getIssueAdmin("7");
        steps.verify(issues).findCandidatesByCode("FAKE01");
        steps.verify(issues).saveIssueAdmin(any());
    }

    @Test
    void shouldReportTheIssueAsSaved_whenTheFormIsSentTwice() throws Exception {
        grant("_admin.issueEditor", "w");
        when(issues.saveIssueAdmin(any())).thenAnswer(call -> {
            when(issues.findCandidatesByCode("FAKE01")).thenReturn(List.of(call.<Issue>getArgument(0)));
            return call.getArgument(0);
        });
        MockHttpSession session = session();
        String token = openedForm(session);

        assertThat(servlet.send(sent(session, token)).getRedirectedUrl()).isEqualTo("/carlos/issueAdmin?saved=true");
        assertThat(servlet.send(sent(session, token)).getRedirectedUrl()).isEqualTo("/carlos/issueAdmin?saved=true");

        verify(issues).saveIssueAdmin(any());
    }

    @Test
    void shouldAcceptTheCorrectedForm_afterARefusal() throws Exception {
        grant("_admin.issueEditor", "w");
        MockHttpSession session = session();

        String next = (String) page(sent(session, openedForm(session), "code", ""), FORM).getAttribute("submissionToken");

        assertThat(servlet.send(sent(session, next)).getRedirectedUrl()).isEqualTo("/carlos/issueAdmin?saved=true");
        verify(issues).saveIssueAdmin(any());
    }

    @Test
    void shouldStoreNothing_forAFormThisSessionDidNotOpen() throws Exception {
        grant("_admin.issueEditor", "w");

        MockHttpServletResponse response = servlet.send(sent(session(), "FAKE-unknown"));

        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(response.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/common/formSubmissionRefused.jsp");
        verify(issues, never()).saveIssueAdmin(any());
    }
}
