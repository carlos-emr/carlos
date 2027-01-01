/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Published under AGPL v3 or later.
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.documentManager.actions;

import io.github.carlos_emr.carlos.app.mvc.DeclaredMethods;
import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;
import io.github.carlos_emr.carlos.app.mvc.form.Forms;
import io.github.carlos_emr.carlos.documentManager.StoredDocumentLifecycleService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import org.junit.jupiter.api.*;
import org.mockito.*;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.registered;

/**
 * Unit tests for {@link DocumentDeleteController}.
 *
 * @since 2026-04-14
 */
@DisplayName("DocumentDeleteController Unit Tests")
@Tag("unit")
@Tag("documentManager")
class DocumentDeleteControllerTest extends CarlosUnitTestBase {

    private MockedStatic<LoggedInInfo> loggedInInfoMock;

    @Mock private SecurityInfoManager mockSecurityInfoManager;
    @Mock private StoredDocumentLifecycleService mockLifecycleService;
    @Mock private LoggedInInfo mockLoggedInInfo;

    private MockHttpServletRequest mockRequest;
    private MockHttpServletResponse mockResponse;
    private List<String> deletedDocNos;
    private List<String> documentOperations;
    private TestDocumentDeleteController action;
    private final Map<String, Object> form = new HashMap<>();

    static class TestDocumentDeleteController extends DocumentDeleteController {
        TestDocumentDeleteController() {
            super(registered(SecurityInfoManager.class), registered(StoredDocumentLifecycleService.class));
        }

        final List<String> deleted = new ArrayList<>();
        final List<String> operations = new ArrayList<>();
        boolean denyDocumentAccess;

        @Override
        protected void requireDocumentWriteAccess(SecurityInfoManager security, LoggedInInfo info, String docNo) {
            operations.add("authorize " + docNo);
            if (denyDocumentAccess) {
                throw new SecurityException("Patient document write access denied");
            }
        }

        @Override
        protected void deleteDocument(String docNo) {
            operations.add("delete " + docNo);
            deleted.add(docNo);
        }
    }

    @BeforeEach
    void setUp() {
        MockitoAnnotations.openMocks(this);

        mockRequest = new MockHttpServletRequest();
        mockResponse = new MockHttpServletResponse();

        loggedInInfoMock = mockStatic(LoggedInInfo.class);
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(jakarta.servlet.http.HttpServletRequest.class)))
            .thenReturn(mockLoggedInInfo);

        registerMock(SecurityInfoManager.class, mockSecurityInfoManager);
        registerMock(StoredDocumentLifecycleService.class, mockLifecycleService);

        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_edoc"), eq("w"), isNull()))
            .thenReturn(true);

        mockRequest.setMethod("POST");
        action = new TestDocumentDeleteController();
        deletedDocNos = action.deleted;
        documentOperations = action.operations;
    }

    @AfterEach
    void tearDown() {
        if (loggedInInfoMock != null) loggedInInfoMock.close();
    }

    @Test
    @DisplayName("should throw SecurityException when _edoc w missing")
    void shouldThrow_whenPrivilegeMissing() {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_edoc"), eq("w"), isNull()))
            .thenReturn(false);
        form.put("delDocumentNo", "42");
        assertThatThrownBy(() -> DeclaredRights.check(action, "execute", mockSecurityInfoManager, mockRequest))
            .isInstanceOf(SecurityException.class)
            .hasMessage("missing required sec object (_edoc)");
        assertThat(deletedDocNos).isEmpty();
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"GET", "HEAD", "PUT", "PATCH", "DELETE", "OPTIONS", "TRACE", "post", "PoSt", "POſT"})
    @DisplayName("should return methodNotAllowed on every non-POST verb")
    void shouldReturnMethodNotAllowed_onNonPost(String verb) throws Exception {
        mockRequest.setMethod(verb);
        form.put("delDocumentNo", "42");
        DeclaredMethods.refuse(action, "execute", mockRequest, mockResponse);
        assertThat(mockResponse.getHeader("Allow")).isEqualTo("POST");
        assertThat(deletedDocNos).isEmpty();
    }

    @Test
    @DisplayName("should reject non-numeric delDocumentNo with 400")
    void shouldReject_whenDocNoNotNumeric() throws Exception {
        form.put("delDocumentNo", "abc; DROP TABLE");
        action.execute(mockRequest, mockResponse, Forms.of(DocumentDeleteForm.class, form));
        assertThat(mockResponse.getStatus()).isEqualTo(400);
        assertThat(deletedDocNos).isEmpty();
    }

    @Test
    @DisplayName("should delete and redirect to report view by default")
    void shouldDeleteAndRedirectToReport_byDefault() throws Exception {
        form.put("delDocumentNo", "42");
        form.put("function", "demographic");
        form.put("functionid", "1001");
        form.put("viewstatus", "active");
        action.execute(mockRequest, mockResponse, Forms.of(DocumentDeleteForm.class, form));
        assertThat(deletedDocNos).containsExactly("42");
        assertThat(documentOperations).containsExactly("authorize 42", "delete 42");
        assertThat(mockResponse.getRedirectedUrl())
            .contains("/documentManager/ViewDocumentReport")
            .contains("function=demographic")
            .contains("functionid=1001")
            .contains("viewstatus=active");
    }

    @Test
    @DisplayName("should redirect to browser view when source=browser")
    void shouldRedirectToBrowser_whenSourceBrowser() throws Exception {
        form.put("delDocumentNo", "42");
        form.put("source", "browser");
        form.put("categorykey", "Private Documents");
        action.execute(mockRequest, mockResponse, Forms.of(DocumentDeleteForm.class, form));
        assertThat(mockResponse.getRedirectedUrl())
            .contains("/documentManager/ViewDocumentBrowser")
            .contains("categorykey=");
    }

    @Test
    @DisplayName("should preserve all seven redirect params")
    void shouldPreserveAllParams_onRedirect() throws Exception {
        form.put("delDocumentNo", "42");
        form.put("function", "demographic");
        form.put("functionid", "1001");
        form.put("doctype", "lab");
        form.put("curUser", "provA");
        form.put("view", "all");
        form.put("viewstatus", "active");
        form.put("categorykey", "Private");
        action.execute(mockRequest, mockResponse, Forms.of(DocumentDeleteForm.class, form));
        String url = mockResponse.getRedirectedUrl();
        assertThat(url)
            .contains("function=demographic")
            .contains("functionid=1001")
            .contains("doctype=lab")
            .contains("curUser=provA")
            .contains("view=all")
            .contains("viewstatus=active")
            .contains("categorykey=Private");
    }

    @Test
    @DisplayName("should keep scheduleNav on the redirect when posted from the schedule shell")
    void shouldKeepScheduleNav_whenPostedFromScheduleShell() throws Exception {
        // documentReport.jsp's submitDocAction() already posts scheduleNav=1; the redirect back
        // has to carry it or the report re-renders without the navigation header tabs.
        mockRequest.addParameter("scheduleNav", "1");
        form.put("delDocumentNo", "42");
        action.execute(mockRequest, mockResponse, Forms.of(DocumentDeleteForm.class, form));
        assertThat(mockResponse.getRedirectedUrl()).contains("scheduleNav=1");
    }

    @Test
    @DisplayName("should omit scheduleNav from the redirect outside the schedule shell")
    void shouldOmitScheduleNav_whenNotInScheduleShell() throws Exception {
        form.put("delDocumentNo", "42");
        action.execute(mockRequest, mockResponse, Forms.of(DocumentDeleteForm.class, form));
        assertThat(mockResponse.getRedirectedUrl()).doesNotContain("scheduleNav");
    }

    @Test
    @DisplayName("should redirect without deleting when delDocumentNo is empty")
    void shouldRedirectWithoutDeleting_whenEmpty() throws Exception {
        form.put("delDocumentNo", "");
        action.execute(mockRequest, mockResponse, Forms.of(DocumentDeleteForm.class, form));
        assertThat(deletedDocNos).isEmpty();
        assertThat(mockResponse.getStatus()).isNotEqualTo(400);
        assertThat(mockResponse.getRedirectedUrl()).contains("ViewDocumentReport");
    }

    @Test
    void shouldRefuseDelete_whenStoredDocumentAccessIsDenied() {
        form.put("delDocumentNo", "42");
        action.denyDocumentAccess = true;

        assertThatThrownBy(() -> action.execute(mockRequest, mockResponse, Forms.of(DocumentDeleteForm.class, form))).isInstanceOf(SecurityException.class);
        assertThat(documentOperations).containsExactly("authorize 42");
        assertThat(deletedDocNos).isEmpty();
        assertThat(mockResponse.getRedirectedUrl()).isNull();
    }

    @Test
    void shouldClosePopup_afterAuthorizedDelete() throws Exception {
        form.put("source", "popup");
        form.put("delDocumentNo", "42");

        assertThat(action.execute(mockRequest, mockResponse, Forms.of(DocumentDeleteForm.class, form)))
                .isEqualTo("common/closenreload");
        assertThat(documentOperations).containsExactly("authorize 42", "delete 42");
        assertThat(mockResponse.getRedirectedUrl()).isNull();
    }

    @Test
    void shouldClosePopup_withoutCheckingOrDeletingAnEmptySelection() throws Exception {
        form.put("source", "popup");
        form.put("delDocumentNo", "");

        assertThat(action.execute(mockRequest, mockResponse, Forms.of(DocumentDeleteForm.class, form)))
                .isEqualTo("common/closenreload");
        assertThat(documentOperations).isEmpty();
        assertThat(mockResponse.getRedirectedUrl()).isNull();
    }

    @Test
    @DisplayName("should delegate deleteDocument to StoredDocumentLifecycleService")
    void shouldDelegateDelete_toStoredDocumentLifecycleService() {
        DocumentDeleteController controller = new DocumentDeleteController(mockSecurityInfoManager, mockLifecycleService);

        controller.deleteDocument("42");

        verify(mockLifecycleService).deleteDocument(42);
    }
}
