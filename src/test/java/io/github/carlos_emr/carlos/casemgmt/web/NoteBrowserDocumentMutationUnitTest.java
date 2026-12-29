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
package io.github.carlos_emr.carlos.casemgmt.web;

import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext;
import io.github.carlos_emr.carlos.commn.dao.CtlDocumentDao;
import io.github.carlos_emr.carlos.commn.dao.DocumentDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.QueueDocumentLinkDao;
import io.github.carlos_emr.carlos.commn.model.CtlDocument;
import io.github.carlos_emr.carlos.commn.model.CtlDocumentPK;
import io.github.carlos_emr.carlos.commn.model.Document;
import io.github.carlos_emr.carlos.documentManager.EDocUtil;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.*;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;

import java.util.ArrayList;
import java.util.List;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;
import static io.github.carlos_emr.carlos.test.support.ControllerFactory.registered;

@DisplayName("NoteBrowser document mutation action unit tests")
@Tag("unit")
@Tag("caseManagement")
class NoteBrowserDocumentMutationUnitTest extends CarlosUnitTestBase {

    /** Where the browser is sent after a change; NoteBrowserDocumentMutationRoutesUnitTest follows it to the response. */
    private static final String BROWSER = "redirect:/casemgmt/ViewNoteBrowser?demographic_no=1001";

    private MockedStatic<LoggedInInfo> loggedInInfoMock;

    @Mock private SecurityInfoManager mockSecurityInfoManager;
    @Mock private LoggedInInfo mockLoggedInInfo;

    private MockHttpServletRequest mockRequest;
    private MockHttpServletResponse mockResponse;

    static class TestDeleteAction extends NoteBrowserDocumentDeleteController {
        TestDeleteAction() {
            super(registered(SecurityInfoManager.class), registered(CtlDocumentDao.class));
        }

        final List<String> deleted = new ArrayList<>();
        boolean fail;
        @Override protected void deleteDocument(String docNo) throws DocumentMutationException {
            if (fail) {
                throw new DocumentMutationException(new IllegalStateException("simulated delete failure"));
            }
            deleted.add(docNo);
        }
    }

    static class TestUndeleteAction extends NoteBrowserDocumentUndeleteController {
        TestUndeleteAction() {
            super(registered(SecurityInfoManager.class), registered(CtlDocumentDao.class));
        }

        final List<String> undeleted = new ArrayList<>();
        boolean fail;
        @Override protected void undeleteDocument(String docNo) throws DocumentMutationException {
            if (fail) {
                throw new DocumentMutationException(new IllegalStateException("simulated undelete failure"));
            }
            undeleted.add(docNo);
        }
    }

    static class TestRefileAction extends NoteBrowserDocumentRefileController {
        TestRefileAction() {
            super(registered(SecurityInfoManager.class), registered(CtlDocumentDao.class));
        }

        final List<String[]> refiles = new ArrayList<>();
        boolean fail;
        @Override protected void refileDocument(String docNo, String queue) throws DocumentMutationException {
            if (fail) {
                throw new DocumentMutationException(new IllegalStateException("simulated refile failure"));
            }
            refiles.add(new String[]{docNo, queue});
        }
    }

    @BeforeEach
    void setUp() {
        MockitoAnnotations.openMocks(this);

        mockRequest = new MockHttpServletRequest();
        mockResponse = new MockHttpServletResponse();
        mockRequest.setMethod("POST");
        mockRequest.setParameter("demographicNo", "1001");

        loggedInInfoMock = mockStatic(LoggedInInfo.class);
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(jakarta.servlet.http.HttpServletRequest.class)))
                .thenReturn(mockLoggedInInfo);

        registerMock(SecurityInfoManager.class, mockSecurityInfoManager);
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_eChart"), eq("w"), isNull()))
                .thenReturn(true);
        when(mockSecurityInfoManager.hasPrivilege(eq(mockLoggedInInfo), eq("_edoc"), eq("w"), nullable(String.class)))
                .thenReturn(true);
        when(mockSecurityInfoManager.hasPrivilege(eq(mockLoggedInInfo), eq("_queue.7"), eq("r"), isNull()))
                .thenReturn(true);
        when(mockSecurityInfoManager.isAllowedAccessToPatientRecord(mockLoggedInInfo, 1001)).thenReturn(true);
        CtlDocumentDao links = createAndRegisterMock(CtlDocumentDao.class);
        when(links.findByDocumentNoAndModule(anyInt(), eq("demographic"))).thenAnswer(call -> {
            CtlDocument link = new CtlDocument();
            link.setId(new CtlDocumentPK("demographic", 1001, call.getArgument(0)));
            link.setStatus("A");
            return List.of(link);
        });
        DocumentDao documents = createAndRegisterMock(DocumentDao.class);
        when(documents.find(anyInt())).thenAnswer(call -> {
            Document document = new Document();
            document.setDocumentNo(call.getArgument(0));
            document.setRestrictToProgram(false);
            return document;
        });
        createAndRegisterMock(PatientLabRoutingDao.class);
        createAndRegisterMock(QueueDocumentLinkDao.class);
    }

    @AfterEach
    void tearDown() {
        if (loggedInInfoMock != null) loggedInInfoMock.close();
    }

    @Test
    @DisplayName("should return methodNotAllowed on GET before mutating")
    void shouldReturnMethodNotAllowed_whenRequestIsGet() throws Exception {
        TestDeleteAction action = new TestDeleteAction();
        NoteBrowserDocumentDeleteForm actionForm = new NoteBrowserDocumentDeleteForm();
        mockRequest.setMethod("GET");
        actionForm.setDelDocumentNo("42");

        assertThat(PageRequests.answer(action, mockSecurityInfoManager, mockRequest, mockResponse, actionForm)).isEqualTo(PageSupport.NONE);
        assertThat(mockResponse.getStatus()).isEqualTo(405);
        assertThat(action.deleted).isEmpty();
    }

    @Test
    @DisplayName("should require logged in session")
    void shouldThrow_whenUserSessionMissing() {
        TestDeleteAction action = new TestDeleteAction();
        NoteBrowserDocumentDeleteForm actionForm = new NoteBrowserDocumentDeleteForm();
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(jakarta.servlet.http.HttpServletRequest.class)))
                .thenReturn(null);
        actionForm.setDelDocumentNo("42");

        assertThatThrownBy(() -> PageRequests.answer(action, mockSecurityInfoManager, mockRequest, mockResponse, actionForm))
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_eChart)");
        assertThat(action.deleted).isEmpty();
    }

    @Test
    @DisplayName("should require eChart write privilege")
    void shouldThrow_whenEChartWritePrivilegeMissing() {
        TestDeleteAction action = new TestDeleteAction();
        NoteBrowserDocumentDeleteForm actionForm = new NoteBrowserDocumentDeleteForm();
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_eChart"), eq("w"), isNull()))
                .thenReturn(false);
        actionForm.setDelDocumentNo("42");

        assertThatThrownBy(() -> PageRequests.answer(action, mockSecurityInfoManager, mockRequest, mockResponse, actionForm))
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_eChart)");
        assertThat(action.deleted).isEmpty();
    }

    @Test
    @DisplayName("should reject zero document number")
    void shouldRejectDelete_whenDocumentNoIsZero() throws Exception {
        TestDeleteAction action = new TestDeleteAction();
        NoteBrowserDocumentDeleteForm actionForm = new NoteBrowserDocumentDeleteForm();
        actionForm.setDelDocumentNo("0");

        assertThat(action.execute(mockRequest, mockResponse, actionForm)).isEqualTo("none");
        assertThat(mockResponse.getStatus()).isEqualTo(400);
        assertThat(action.deleted).isEmpty();
    }

    @Test
    @DisplayName("should reject missing delete document number")
    void shouldRejectDelete_whenDocumentNoIsMissing() throws Exception {
        TestDeleteAction action = new TestDeleteAction();

        assertThat(action.execute(mockRequest, mockResponse, new NoteBrowserDocumentDeleteForm())).isEqualTo("none");
        assertThat(mockResponse.getStatus()).isEqualTo(400);
        assertThat(action.deleted).isEmpty();
    }

    @Test
    @DisplayName("should reject empty delete document number")
    void shouldRejectDelete_whenDocumentNoIsEmpty() throws Exception {
        TestDeleteAction action = new TestDeleteAction();
        NoteBrowserDocumentDeleteForm actionForm = new NoteBrowserDocumentDeleteForm();
        actionForm.setDelDocumentNo("");

        assertThat(action.execute(mockRequest, mockResponse, actionForm)).isEqualTo("none");
        assertThat(mockResponse.getStatus()).isEqualTo(400);
        assertThat(action.deleted).isEmpty();
    }

    @Test
    @DisplayName("should delete and return success")
    void shouldDeleteAndReturnSuccess_whenRequestIsValid() throws Exception {
        TestDeleteAction action = new TestDeleteAction();
        NoteBrowserDocumentDeleteForm actionForm = new NoteBrowserDocumentDeleteForm();
        actionForm.setDelDocumentNo("42");
        actionForm.setDemographicNo("1001");
        actionForm.setView("all");
        actionForm.setViewstatus("active");
        actionForm.setSortorder("Content");

        String result = PageRequests.answer(action, mockSecurityInfoManager, mockRequest, mockResponse, actionForm);

        assertThat(result).isEqualTo(BROWSER + "&view=all&viewstatus=active&sortorder=Content");
        assertThat(action.deleted).containsExactly("42");
        assertThat(actionForm.getDemographicNo()).isEqualTo("1001");
        assertThat(actionForm.getView()).isEqualTo("all");
        assertThat(actionForm.getViewstatus()).isEqualTo("active");
        assertThat(actionForm.getSortorder()).isEqualTo("Content");
        assertThat(mockResponse.getRedirectedUrl()).isNull();
        verify(mockSecurityInfoManager).hasPrivilege(any(LoggedInInfo.class), eq("_eChart"), eq("w"), isNull());
        verify(mockSecurityInfoManager, never()).hasPrivilege(any(LoggedInInfo.class), eq("_eChart"), eq("r"), isNull());
    }

    @Test
    @DisplayName("should set generic error message when delete fails")
    void shouldSetErrorMessage_whenDeleteFails() throws Exception {
        TestDeleteAction action = new TestDeleteAction();
        NoteBrowserDocumentDeleteForm actionForm = new NoteBrowserDocumentDeleteForm();
        action.fail = true;
        actionForm.setDelDocumentNo("42");

        assertThat(action.execute(mockRequest, mockResponse, actionForm)).isEqualTo(BROWSER + "&errorMessage=Document+update+failed.");

        assertThat(action.deleted).isEmpty();
    }

    @Test
    @DisplayName("should reject nonnumeric undelete document number")
    void shouldRejectUndelete_whenDocumentNoIsNonNumeric() throws Exception {
        TestUndeleteAction action = new TestUndeleteAction();
        NoteBrowserDocumentUndeleteForm actionForm = new NoteBrowserDocumentUndeleteForm();
        actionForm.setUndelDocumentNo("42x");

        assertThat(action.execute(mockRequest, mockResponse, actionForm)).isEqualTo("none");
        assertThat(mockResponse.getStatus()).isEqualTo(400);
        assertThat(action.undeleted).isEmpty();
    }

    @Test
    @DisplayName("should reject missing undelete document number")
    void shouldRejectUndelete_whenDocumentNoIsMissing() throws Exception {
        TestUndeleteAction action = new TestUndeleteAction();

        assertThat(action.execute(mockRequest, mockResponse, new NoteBrowserDocumentUndeleteForm())).isEqualTo("none");
        assertThat(mockResponse.getStatus()).isEqualTo(400);
        assertThat(action.undeleted).isEmpty();
    }

    @Test
    @DisplayName("should reject empty undelete document number")
    void shouldRejectUndelete_whenDocumentNoIsEmpty() throws Exception {
        TestUndeleteAction action = new TestUndeleteAction();
        NoteBrowserDocumentUndeleteForm actionForm = new NoteBrowserDocumentUndeleteForm();
        actionForm.setUndelDocumentNo("");

        assertThat(action.execute(mockRequest, mockResponse, actionForm)).isEqualTo("none");
        assertThat(mockResponse.getStatus()).isEqualTo(400);
        assertThat(action.undeleted).isEmpty();
    }

    @Test
    @DisplayName("should undelete and return success")
    void shouldUndeleteAndReturnSuccess_whenRequestIsValid() throws Exception {
        TestUndeleteAction action = new TestUndeleteAction();
        NoteBrowserDocumentUndeleteForm actionForm = new NoteBrowserDocumentUndeleteForm();
        actionForm.setUndelDocumentNo("42");

        assertThat(action.execute(mockRequest, mockResponse, actionForm)).isEqualTo(BROWSER);
        assertThat(action.undeleted).containsExactly("42");
        assertThat(mockResponse.getRedirectedUrl()).isNull();
    }

    @Test
    @DisplayName("should set generic error message when undelete fails")
    void shouldSetErrorMessage_whenUndeleteFails() throws Exception {
        TestUndeleteAction action = new TestUndeleteAction();
        NoteBrowserDocumentUndeleteForm actionForm = new NoteBrowserDocumentUndeleteForm();
        action.fail = true;
        actionForm.setUndelDocumentNo("42");

        assertThat(action.execute(mockRequest, mockResponse, actionForm)).isEqualTo(BROWSER + "&errorMessage=Document+update+failed.");

        assertThat(action.undeleted).isEmpty();
    }

    @ParameterizedTest
    @CsvSource({
            "42, queue-1",
            "42x, 7",
            "42, 0",
            "'', 7",
            "42, ''"
    })
    @DisplayName("should reject invalid refile parameters")
    void shouldRejectRefile_whenParametersAreInvalid(String documentNo, String queueId) throws Exception {
        TestRefileAction action = new TestRefileAction();
        NoteBrowserDocumentRefileForm actionForm = new NoteBrowserDocumentRefileForm();
        actionForm.setRefileDocumentNo(documentNo);
        actionForm.setQueueId(queueId);

        assertThat(action.execute(mockRequest, mockResponse, actionForm)).isEqualTo("none");

        assertThat(mockResponse.getStatus()).isEqualTo(400);
        assertThat(action.refiles).isEmpty();
    }

    @Test
    @DisplayName("should reject missing refile document number")
    void shouldRejectRefile_whenDocumentNoIsMissing() throws Exception {
        TestRefileAction action = new TestRefileAction();
        NoteBrowserDocumentRefileForm actionForm = new NoteBrowserDocumentRefileForm();
        actionForm.setQueueId("7");

        assertThat(action.execute(mockRequest, mockResponse, actionForm)).isEqualTo("none");

        assertThat(mockResponse.getStatus()).isEqualTo(400);
        assertThat(action.refiles).isEmpty();
    }

    @Test
    @DisplayName("should reject missing queueId")
    void shouldRejectRefile_whenQueueIdIsMissing() throws Exception {
        TestRefileAction action = new TestRefileAction();
        NoteBrowserDocumentRefileForm actionForm = new NoteBrowserDocumentRefileForm();
        actionForm.setRefileDocumentNo("42");

        assertThat(action.execute(mockRequest, mockResponse, actionForm)).isEqualTo("none");

        assertThat(mockResponse.getStatus()).isEqualTo(400);
        assertThat(action.refiles).isEmpty();
    }

    @Test
    @DisplayName("should refile with validated numeric queueId")
    void shouldRefile_whenDocumentAndQueueAreNumeric() throws Exception {
        TestRefileAction action = new TestRefileAction();
        NoteBrowserDocumentRefileForm actionForm = new NoteBrowserDocumentRefileForm();
        actionForm.setRefileDocumentNo("42");
        actionForm.setQueueId("7");

        assertThat(action.execute(mockRequest, mockResponse, actionForm)).isEqualTo(BROWSER);

        assertThat(action.refiles).hasSize(1);
        assertThat(action.refiles.get(0)).containsExactly("42", "7");
        assertThat(mockResponse.getRedirectedUrl()).isNull();
    }

    @Test
    @DisplayName("should set generic error message when refile fails")
    void shouldSetErrorMessage_whenRefileFails() throws Exception {
        TestRefileAction action = new TestRefileAction();
        NoteBrowserDocumentRefileForm actionForm = new NoteBrowserDocumentRefileForm();
        action.fail = true;
        actionForm.setRefileDocumentNo("42");
        actionForm.setQueueId("7");

        assertThat(action.execute(mockRequest, mockResponse, actionForm)).isEqualTo(BROWSER + "&errorMessage=Document+update+failed.");

        assertThat(action.refiles).isEmpty();
    }

    @Test
    @DisplayName("should expose the parameters of the redirect address")
    void shouldExposeParameters_ofTheRedirectAddress() {
        TestDeleteAction deleteAction = new TestDeleteAction();
        NoteBrowserDocumentDeleteForm deleteActionForm = new NoteBrowserDocumentDeleteForm();
        deleteActionForm.setDemographicNo("1001");
        deleteActionForm.setView("all");
        deleteActionForm.setViewstatus("active");
        deleteActionForm.setSortorder("Content");
        deleteActionForm.setDelDocumentNo("42");

        TestUndeleteAction undeleteAction = new TestUndeleteAction();
        NoteBrowserDocumentUndeleteForm undeleteActionForm = new NoteBrowserDocumentUndeleteForm();
        undeleteActionForm.setUndelDocumentNo("43");

        TestRefileAction refileAction = new TestRefileAction();
        NoteBrowserDocumentRefileForm refileActionForm = new NoteBrowserDocumentRefileForm();
        refileActionForm.setRefileDocumentNo("44");
        refileActionForm.setQueueId("7");

        assertThat(deleteActionForm.getDemographicNo()).isEqualTo("1001");
        assertThat(deleteActionForm.getView()).isEqualTo("all");
        assertThat(deleteActionForm.getViewstatus()).isEqualTo("active");
        assertThat(deleteActionForm.getSortorder()).isEqualTo("Content");
        assertThat(deleteActionForm.getDelDocumentNo()).isEqualTo("42");
        assertThat(undeleteActionForm.getUndelDocumentNo()).isEqualTo("43");
        assertThat(refileActionForm.getRefileDocumentNo()).isEqualTo("44");
        assertThat(refileActionForm.getQueueId()).isEqualTo("7");
    }

    @ParameterizedTest
    @ValueSource(strings = {"Delete", "Undelete", "Refile"})
    @DisplayName("native mutations preserve their signed program through the actual redirect")
    void shouldPreserveOriginalProgram_whenAnotherWindowOpenedSamePatient(String operation) throws Exception {
        MockHttpSession session = new MockHttpSession();
        String original = programToken(session, "1001", "7");
        String later = programToken(session, "1001", "8");
        mockRequest.setSession(session);
        mockRequest.setParameter("demographicNo", "1001");
        mockRequest.setParameter("demographic_no", "1001");
        mockRequest.setParameter("chartContext", original);
        Mutation<?> action = nativeAction(operation);

        String outcome;
        try (MockedStatic<EDocUtil> documents = mockStatic(EDocUtil.class)) {
            outcome = action.execute(mockRequest, mockResponse);
            verifyMutation(documents, operation);
        }

        MockHttpServletRequest returned = returnedBrowser(outcome, session);
        assertThat(original).isNotEqualTo(later);
        assertThat(returned.getParameterValues("chartContext")).containsExactly(original);
        assertThat(ChartProgramContext.resolve(returned)).isEqualTo("7");
        MockHttpServletRequest legacy = new MockHttpServletRequest();
        legacy.setSession(session);
        legacy.setParameter("demographic_no", "1001");
        assertThat(ChartProgramContext.resolve(legacy)).isEqualTo("8");
    }

    @ParameterizedTest
    @ValueSource(strings = {"Delete", "Undelete", "Refile"})
    @DisplayName("native legacy mutations omit the absent context from the actual redirect")
    void shouldPreserveLegacyRequests_withoutAddingBlankChartContext(String operation) throws Exception {
        Mutation<?> action = nativeAction(operation);
        mockRequest.setParameter("demographicNo", "1001");
        String outcome;
        try (MockedStatic<EDocUtil> documents = mockStatic(EDocUtil.class)) {
            outcome = action.execute(mockRequest, mockResponse);
            verifyMutation(documents, operation);
        }
        MockHttpServletRequest returned = returnedBrowser(outcome, new MockHttpSession());
        assertThat(returned.getParameterValues("chartContext")).isNull();
        assertThat(ChartProgramContext.token(returned)).isNull();
    }

    @ParameterizedTest
    @CsvSource({"Delete, blank", "Undelete, blank", "Refile, blank",
            "Delete, forged", "Undelete, forged", "Refile, forged",
            "Delete, patient", "Undelete, patient", "Refile, patient",
            "Delete, ambiguous", "Undelete, ambiguous", "Refile, ambiguous"})
    @DisplayName("invalid supplied contexts are refused before any native document mutation")
    void shouldRejectInvalidContext_beforeDocumentWrite(String operation, String invalid) throws Exception {
        MockHttpSession session = new MockHttpSession();
        String original = programToken(session, "1001", "7");
        String later = programToken(session, "1001", "8");
        mockRequest.setSession(session);
        mockRequest.setParameter("demographicNo", "patient".equals(invalid) ? "1002" : "1001");
        mockRequest.setParameter("chartContext", switch (invalid) {
            case "blank" -> new String[]{""};
            case "forged" -> new String[]{"forged.context"};
            case "ambiguous" -> new String[]{original, later};
            default -> new String[]{original};
        });
        Mutation<?> action = nativeAction(operation);
        try (MockedStatic<EDocUtil> documents = mockStatic(EDocUtil.class)) {
            assertThatThrownBy(() -> action.execute(mockRequest, mockResponse)).isInstanceOf(SecurityException.class);
            documents.verifyNoInteractions();
        }
        assertThat(mockResponse.getRedirectedUrl()).isNull();
    }

    /** A controller with the form that a request to it fills in. */
    private record Mutation<F extends AbstractNoteBrowserDocumentMutationForm>(
            AbstractNoteBrowserDocumentMutationController<F> controller, F form) {

        Mutation {
            form.setDemographicNo("1001");
        }

        String execute(HttpServletRequest request, HttpServletResponse response) throws Exception {
            return controller.execute(request, response, form);
        }
    }

    private Mutation<?> nativeAction(String operation) {
        return switch (operation) {
            case "Delete" -> {
                NoteBrowserDocumentDeleteForm deleteForm = new NoteBrowserDocumentDeleteForm();
                deleteForm.setDelDocumentNo("42");
                yield new Mutation<>(newController(NoteBrowserDocumentDeleteController.class), deleteForm);
            }
            case "Undelete" -> {
                NoteBrowserDocumentUndeleteForm undeleteForm = new NoteBrowserDocumentUndeleteForm();
                undeleteForm.setUndelDocumentNo("42");
                yield new Mutation<>(newController(NoteBrowserDocumentUndeleteController.class), undeleteForm);
            }
            case "Refile" -> {
                NoteBrowserDocumentRefileForm refileForm = new NoteBrowserDocumentRefileForm();
                refileForm.setRefileDocumentNo("42");
                refileForm.setQueueId("7");
                yield new Mutation<>(newController(NoteBrowserDocumentRefileController.class), refileForm);
            }
            default -> throw new IllegalArgumentException(operation);
        };
    }

    private void verifyMutation(MockedStatic<EDocUtil> documents, String operation) throws Exception {
        switch (operation) {
            case "Delete" -> documents.verify(() -> EDocUtil.deleteDocument("42"));
            case "Undelete" -> documents.verify(() -> EDocUtil.undeleteDocument("42"));
            case "Refile" -> documents.verify(() -> EDocUtil.refileDocument("42", "7"));
            default -> throw new IllegalArgumentException(operation);
        }
        documents.verifyNoMoreInteractions();
    }

    private String programToken(MockHttpSession session, String patient, String program) {
        MockHttpServletRequest chart = new MockHttpServletRequest();
        chart.setSession(session);
        chart.setParameter("demographicNo", patient);
        ChartProgramContext.remember(chart, program);
        return ChartProgramContext.token(chart);
    }

    /** What the browser asks for when it follows the redirect that an outcome names. */
    private MockHttpServletRequest returnedBrowser(String outcome, MockHttpSession session) {
        assertThat(outcome).startsWith(BROWSER);
        java.net.URI redirect = java.net.URI.create(outcome.substring("redirect:".length()));
        MockHttpServletRequest returned = new MockHttpServletRequest();
        returned.setSession(session);
        for (String pair : redirect.getRawQuery().split("&")) {
            String[] parts = pair.split("=", 2);
            returned.addParameter(java.net.URLDecoder.decode(parts[0], java.nio.charset.StandardCharsets.UTF_8),
                    java.net.URLDecoder.decode(parts.length == 1 ? "" : parts[1], java.nio.charset.StandardCharsets.UTF_8));
        }
        assertThat(returned.getParameter("demographic_no")).isEqualTo("1001");
        return returned;
    }
}
