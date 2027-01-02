/**
 * Copyright (C) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * You may redistribute it and/or modify it under the terms of the GNU Affero General Public License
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

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNoteExt;
import io.github.carlos_emr.carlos.casemgmt.model.Issue;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.model.security.Secuserrole;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.assertj.core.api.InstanceOfAssertFactories;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.web.ErrorResponse;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests for batched CPP panel loading ({@code /CaseManagementViewListNotesBatch})
 * verifying per-quadrant authorization, collation checks, attribute isolation, and error containment.
 *
 * @since 2026-12-25
 */
@Tag("unit")
@Tag("casemgmt")
@DisplayName("Case management batched CPP panel loading")
class CaseManagementViewBatchNotesUnitTest extends CarlosUnitTestBase {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private CppBoxController action;
    private DispatcherMockRequest request;
    private MockHttpServletResponse response;
    private MockHttpSession session;
    private CaseManagementManager manager;
    private SecurityInfoManager security;
    private LoggedInInfo user;

    @BeforeEach
    void setUp() {
        session = new MockHttpSession();
        request = new DispatcherMockRequest();
        request.setMethod("POST");
        request.setContextPath("/carlos");
        request.setSession(session);
        response = new MockHttpServletResponse();

        session.setAttribute("userrole", "doctor");
        session.setAttribute("user", "4249");
        user = mock(LoggedInInfo.class);
        when(user.getLoggedInProviderNo()).thenReturn("4249");
        LoggedInInfo.setLoggedInInfoIntoSession(session, user);

        manager = mock(CaseManagementManager.class);
        when(manager.isClientInProgramDomain("4249", "101")).thenReturn(true);
        when(manager.filterNotes(any(), anyString(), anyCollection(), anyString()))
                .thenAnswer(inv -> new ArrayList<>(inv.getArgument(2)));

        security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(LoggedInInfo.class), anyString(), anyString(), nullable(String.class)))
                .thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(any(LoggedInInfo.class), anyInt())).thenReturn(true);
        Secuserrole doctorRole = new Secuserrole();
        doctorRole.setRoleName("doctor");
        when(security.getRoles(user)).thenReturn(List.of(doctorRole));

        createAndRegisterMock(UserPropertyDAO.class);
        io.github.carlos_emr.carlos.commn.dao.SecObjPrivilegeDao secObjPrivilegeDao =
                createAndRegisterMock(io.github.carlos_emr.carlos.commn.dao.SecObjPrivilegeDao.class);
        when(secObjPrivilegeDao.findByObjectNames(any())).thenReturn(List.of());
        action = newController(CppBoxController.class, manager, security);
    }

    @Test
    @DisplayName("should refuse with 400 before data reads when patient is missing")
    void shouldRefuseWithBadRequest_whenPatientIsMissing() throws Exception {
        request.addParameter("panelId", "divR1I1");
        request.addParameter("panelIssueCode", "SocHistory");
        request.addParameter("panelTitle", "encounter.socHistory.title");
        request.addParameter("panelHc", "996633");

        assertBadRequest();
        verifyNoInteractions(security, manager);
    }

    @Test
    @DisplayName("should refuse with SecurityException when base chart read privilege is denied")
    void shouldRefuseBeforeDataReads_whenChartReadPrivilegeIsDenied() {
        request.setParameter("demographicNo", "101");
        request.addParameter("panelId", "divR1I1");
        request.addParameter("panelIssueCode", "SocHistory");
        request.addParameter("panelTitle", "encounter.socHistory.title");
        request.addParameter("panelHc", "996633");
        when(security.hasPrivilege(user, "_casemgmt.notes", "r", "101")).thenReturn(false);

        assertThatThrownBy(this::listBatch).isInstanceOf(SecurityException.class);
        verifyNoInteractions(manager);
    }

    @ParameterizedTest
    @CsvSource({
            "panelId,", "panelIssueCode,", "panelTitle,", "panelHc,",
            "panelId,bad;id", "panelIssueCode,' '", "panelTitle,bad title",
            "panelHc,#996633", "providerNo,bad-id"
    })
    void shouldRejectBatchBeforeDataReads_whenAFieldIsMissingOrInvalid(String name, String value) throws Exception {
        request.setParameter("demographicNo", "101");
        addPanel("divR1I1", "SocHistory", "encounter.socHistory.title", "996633");
        if (value == null) request.removeParameter(name);
        else request.setParameter(name, value);
        assertRejectedBatch();
    }

    @ParameterizedTest
    @ValueSource(strings = {"panelIssueCode", "panelTitle", "panelHc"})
    void shouldRejectWholeBatch_whenTheSecondPanelIsIncomplete(String field) throws Exception {
        request.setParameter("demographicNo", "101");
        addPanel("divR1I1", "SocHistory", "encounter.socHistory.title", "996633");
        addPanel("divR1I2", "MedHistory", "encounter.medHistory.title", "996633");
        request.setParameter(field, request.getParameter(field));
        assertRejectedBatch();
    }

    @Test
    void shouldRejectBatch_whenPanelCountExceedsLimit() {
        request.setParameter("demographicNo", "101");
        for (int i = 0; i <= CppBatchPanelSupport.MAX_BATCH_PANELS; i++) {
            addPanel("div" + i, "SocHistory", "encounter.socHistory.title", "996633");
        }
        assertRejectedBatch();
    }

    private void assertRejectedBatch() {
        assertBadRequest();
        verifyNoInteractions(manager);
    }

    private void assertBadRequest() {
        assertThatThrownBy(this::listBatch).asInstanceOf(InstanceOfAssertFactories.type(ErrorResponse.class))
                .extracting(ErrorResponse::getStatusCode).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response.getContentAsByteArray()).isEmpty();
    }

    /** Asks for the boxes as the page servlet does. The answer is written, so there is no page. */
    private void listBatch() throws Exception {
        assertThat(PageRequests.answer(action, "listBatch", security, request, response)).isNull();
    }

    @Test
    void shouldDenyBatchBeforeIssueLookup_whenPatientIsOutsideProgramDomain() {
        request.setParameter("demographicNo", "101");
        addPanel("divR1I1", "SocHistory", "encounter.socHistory.title", "996633");
        when(manager.isClientInProgramDomain("4249", "101")).thenReturn(false);

        assertThatThrownBy(this::listBatch).isInstanceOf(SecurityException.class);
        verify(manager).isClientInProgramDomain("4249", "101");
        verifyNoMoreInteractions(manager);
    }

    @Test
    void shouldRefuseTheWholeBatch_whenTheWindowIsNotOneOfThisChart() {
        request.setParameter("demographicNo", "101");
        request.setParameter("chartContext", "forged.context");
        addPanel("divR1I1", "SocHistory", "encounter.socHistory.title", "996633");

        assertThatThrownBy(this::listBatch).isInstanceOf(SecurityException.class);
        verify(manager, never()).getActiveNotes(anyString(), any());
    }

    @Test
    @DisplayName("should evaluate and isolate each CPP quadrant independently in a single batch")
    void shouldIsolateForbiddenAndFailingQuadrants_withoutAbortingSiblingPanels() throws Exception {
        request.setParameter("demographicNo", "101");
        request.setParameter("providerNo", "4249");
        request.setParameter("appointment_no", "55");
        request.setAttribute("Notes", "outer-sentinel");
        ChartProgramContext.remember(request, "7");

        addPanel("divR1I1", "SocHistory", "encounter.socHistory.title", "996633");
        addPanel("divR1I2", "MedHistory", "encounter.medHistory.title", "996633");
        addPanel("divR2I1", "Concerns", "encounter.onGoing.title", "996633");
        addPanel("divR2I2", "Reminders", "encounter.reminders.title", "996633");

        // Deny MedHistory via its section privilege while keeping the other 3 quadrants readable.
        when(security.hasPrivilege(eq(user), eq("_newCasemgmt.medicalHistory"), eq("r"), eq("101"))).thenReturn(false);

        Issue socIssue = issue(11L, "SocHistory", "Social History");
        Issue concernsIssue = issue(13L, "Concerns", "Ongoing Concerns");
        Issue remindersIssue = issue(14L, "Reminders", "Reminders");
        when(manager.getIssueInfoByCode("4249", new String[]{"SocHistory"}))
                .thenReturn(List.of(socIssue, issue(15L, "SocHistory", "Legacy")));
        when(manager.getIssueInfoByCode("4249", new String[]{"Concerns"})).thenReturn(List.of(concernsIssue));
        when(manager.getIssueInfoByCode("4249", new String[]{"Reminders"})).thenReturn(List.of(remindersIssue));

        CaseManagementNote socNote = note(1001L, "FAKE social note");
        CaseManagementNote reminderNote = note(1004L, "FAKE reminder note");
        when(manager.getActiveNotes("101", new String[]{"11", "15"})).thenReturn(List.of(socNote));
        when(manager.getActiveNotes("101", new String[]{"13"})).thenReturn(List.of());
        when(manager.getActiveNotes("101", new String[]{"14"})).thenReturn(List.of(reminderNote));

        request.setDispatcher(new RequestDispatcher() {
            @Override
            public void forward(ServletRequest req, ServletResponse res) {
                throw new UnsupportedOperationException("batch must use include");
            }

            @Override
            public void include(ServletRequest req, ServletResponse res) throws ServletException, IOException {
                HttpServletRequest httpReq = (HttpServletRequest) req;
                HttpServletResponse httpRes = (HttpServletResponse) res;
                // Simulate JSP setting text/html; outer JSON response must not be overwritten.
                httpRes.setContentType("text/html; charset=UTF-8");
                String cmd = httpReq.getParameter("cmd");
                if ("divR1I1".equals(cmd)) {
                    assertThat(httpReq.getAttribute("issueIds")).isEqualTo("11,15");
                    assertThat(httpReq.getAttribute("cppIssue").toString()).endsWith(";15;SocHistory;Legacy");
                    assertThat(httpReq.getParameter("panelId")).isNull();
                    assertThat(httpReq.getQueryString()).isEqualTo(httpReq.getAttribute("identUrl"));
                }
                if ("divR2I1".equals(cmd)) {
                    throw new ServletException("simulated quadrant render failure");
                }
                String identUrl = String.valueOf(httpReq.getAttribute("identUrl"));
                String issueCode = httpReq.getParameter("issue_code");
                @SuppressWarnings("unchecked")
                List<CaseManagementNote> panelNotes = (List<CaseManagementNote>) httpReq.getAttribute("Notes");
                httpRes.getWriter().write("<div data-cmd=\"" + cmd + "\" data-issue=\"" + issueCode
                        + "\" data-count=\"" + panelNotes.size() + "\" data-ident=\"" + identUrl + "\"></div>");
            }
        });

        listBatch();
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
        assertThat(response.getContentType()).startsWith("application/json");

        // Outer request attribute must be cleanly restored after the batch completes.
        assertThat(request.getAttribute("Notes")).isEqualTo("outer-sentinel");
        assertThat(request.getAttribute("identUrl")).isNull();

        // Forbidden quadrant must never trigger note reads.
        verify(manager, never()).getIssueInfoByCode("4249", new String[]{"MedHistory"});
        verify(manager).filterNotes(user, "4249", List.of(socNote), "7");

        JsonNode root = MAPPER.readTree(response.getContentAsString());
        JsonNode panels = root.get("panels");
        assertThat(panels).hasSize(4);

        assertThat(panels.get(0).get("id").asText()).isEqualTo("divR1I1");
        assertThat(panels.get(0).get("status").asInt()).isEqualTo(200);
        assertThat(panels.get(0).get("html").asText())
                .contains("data-cmd=\"divR1I1\"")
                .contains("data-issue=\"SocHistory\"")
                .contains("data-count=\"1\"")
                .contains("data-ident=\"hc=996633")
                .doesNotContain("method=")
                .contains("chartContext=" + ChartProgramContext.token(request))
                .contains("appointment_no=55")
                .contains("issue_code=SocHistory")
                .contains("cmd=divR1I1");

        assertThat(panels.get(1).get("id").asText()).isEqualTo("divR1I2");
        assertThat(panels.get(1).get("status").asInt()).isEqualTo(403);
        assertThat(panels.get(1).has("html")).isFalse();

        assertThat(panels.get(2).get("id").asText()).isEqualTo("divR2I1");
        assertThat(panels.get(2).get("status").asInt()).isEqualTo(500);
        assertThat(panels.get(2).has("html")).isFalse();

        assertThat(panels.get(3).get("id").asText()).isEqualTo("divR2I2");
        assertThat(panels.get(3).get("status").asInt()).isEqualTo(200);
        assertThat(panels.get(3).get("html").asText())
                .contains("data-cmd=\"divR2I2\"")
                .contains("data-issue=\"Reminders\"")
                .contains("data-count=\"1\"");
    }

    @Test
    void shouldUseExtensionsFetchedWithTheNotes_withoutAQueryPerNote() throws Exception {
        request.setParameter("demographicNo", "101");
        addPanel("divR1I1", "SocHistory", "encounter.socHistory.title", "996633");
        when(manager.getIssueInfoByCode("4249", new String[]{"SocHistory"}))
                .thenReturn(List.of(issue(11L, "SocHistory", "Social History")));
        CaseManagementNote first = note(1001L, "FAKE first note");
        first.setExtend(new LinkedHashSet<>(List.of(extension(1L, 1001L), extension(3L, 1001L))));
        CaseManagementNote second = note(1002L, "FAKE second note");
        second.setExtend(new LinkedHashSet<>(List.of(extension(2L, 1002L), extension(4L, 1002L))));
        when(manager.getActiveNotes("101", new String[]{"11"})).thenReturn(List.of(first, second));

        List<Long> rendered = new ArrayList<>();
        request.setDispatcher(new RequestDispatcher() {
            @Override
            public void forward(ServletRequest req, ServletResponse res) {
                throw new UnsupportedOperationException();
            }

            @Override
            public void include(ServletRequest req, ServletResponse res) {
                @SuppressWarnings("unchecked")
                List<CaseManagementNoteExt> extensions = (List<CaseManagementNoteExt>) req.getAttribute("NoteExts");
                extensions.forEach(extension -> rendered.add(extension.getId()));
            }
        });

        listBatch();
        assertThat(MAPPER.readTree(response.getContentAsString()).get("panels").get(0).get("status").asInt())
                .isEqualTo(200);
        // Note order as shown, newest extension first within each note.
        assertThat(rendered).containsExactly(3L, 1L, 4L, 2L);
        verify(manager, never()).getExtByNote(any());
    }

    @ParameterizedTest
    @CsvSource({"302,403", "403,403", "503,503"})
    void shouldDiscardPartialMarkup_whenIncludedViewRedirectsOrFails(int status, int expected) throws Exception {
        request.setParameter("demographicNo", "101");
        request.setParameter("providerNo", "4249");
        addPanel("divR1I1", "SocHistory", "encounter.socHistory.title", "996633");

        when(manager.getIssueInfoByCode("4249", new String[]{"SocHistory"}))
                .thenReturn(List.of(issue(11L, "SocHistory", "Social History")));
        when(manager.getActiveNotes("101", new String[]{"11"})).thenReturn(List.of());

        request.setDispatcher(new RequestDispatcher() {
            @Override
            public void forward(ServletRequest req, ServletResponse res) {
                throw new UnsupportedOperationException();
            }

            @Override
            public void include(ServletRequest req, ServletResponse res) throws IOException {
                HttpServletResponse panel = (HttpServletResponse) res;
                panel.getWriter().write("partial panel");
                if (status == HttpServletResponse.SC_FOUND) {
                    panel.sendRedirect("/carlos/securityError?type=_casemgmt.notes");
                } else {
                    panel.sendError(status);
                }
            }
        });

        listBatch();
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
        assertThat(response.getRedirectedUrl()).isNull();

        JsonNode panels = MAPPER.readTree(response.getContentAsString()).get("panels");
        assertThat(panels.get(0).get("status").asInt()).isEqualTo(expected);
        assertThat(panels.get(0).has("html")).isFalse();
    }

    @Test
    void shouldReportPanelFailure_whenViewDispatcherIsUnavailable() throws Exception {
        request.setParameter("demographicNo", "101");
        addPanel("divR1I1", "SocHistory", "encounter.socHistory.title", "996633");
        when(manager.getIssueInfoByCode("4249", new String[]{"SocHistory"}))
                .thenReturn(List.of(issue(11L, "SocHistory", "Social History")));
        when(manager.getActiveNotes("101", new String[]{"11"})).thenReturn(List.of());

        listBatch();
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
        JsonNode panel = MAPPER.readTree(response.getContentAsString()).get("panels").get(0);
        assertThat(panel.get("status").asInt()).isEqualTo(500);
        assertThat(panel.has("html")).isFalse();
    }

    @Test
    @DisplayName("should reject resolved issue code when stored collation spelling is forbidden")
    void shouldRejectResolvedIssueCode_whenStoredSpellingIsForbidden() throws Exception {
        request.setParameter("demographicNo", "101");
        request.setParameter("providerNo", "4249");
        addPanel("divR1I2", "MedHistoryAlias", "encounter.medHistory.title", "996633");

        // Caller sends an allowed alias, DB collation resolves canonical "MedHistory" which is denied.
        when(security.hasPrivilege(eq(user), eq("_newCasemgmt.medicalHistory"), eq("r"), eq("101"))).thenReturn(false);
        when(manager.getIssueInfoByCode("4249", new String[]{"MedHistoryAlias"}))
                .thenReturn(List.of(issue(12L, "MedHistory", "Medical History")));

        listBatch();
        verify(manager).getIssueInfoByCode("4249", new String[]{"MedHistoryAlias"});
        verify(manager, never()).getActiveNotes(anyString(), any());

        JsonNode panels = MAPPER.readTree(response.getContentAsString()).get("panels");
        assertThat(panels.get(0).get("status").asInt()).isEqualTo(403);
    }

    private void addPanel(String id, String issueCode, String title, String hc) {
        request.addParameter("panelId", id);
        request.addParameter("panelIssueCode", issueCode);
        request.addParameter("panelTitle", title);
        request.addParameter("panelHc", hc);
    }

    private static Issue issue(long id, String code, String description) {
        Issue issue = new Issue();
        issue.setId(id);
        issue.setCode(code);
        issue.setDescription(description);
        return issue;
    }

    private static CaseManagementNote note(long id, String text) {
        CaseManagementNote note = new CaseManagementNote();
        note.setId(id);
        note.setNote(text);
        return note;
    }

    private static CaseManagementNoteExt extension(long id, long noteId) {
        CaseManagementNoteExt extension = new CaseManagementNoteExt();
        extension.setId(id);
        extension.setNoteId(noteId);
        return extension;
    }

    private static final class DispatcherMockRequest extends MockHttpServletRequest {
        private RequestDispatcher dispatcher;

        void setDispatcher(RequestDispatcher dispatcher) {
            this.dispatcher = dispatcher;
        }

        @Override
        public RequestDispatcher getRequestDispatcher(String path) {
            if ("/WEB-INF/jsp/casemgmt/viewNotes.jsp".equals(path)) {
                return dispatcher;
            }
            return super.getRequestDispatcher(path);
        }
    }
}
