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
 * Unit tests for {@link DocumentRefileController}.
 *
 * @since 2026-04-14
 */
@DisplayName("DocumentRefileController Unit Tests")
@Tag("unit")
@Tag("documentManager")
class DocumentRefileControllerTest extends CarlosUnitTestBase {

    private MockedStatic<LoggedInInfo> loggedInInfoMock;

    @Mock private SecurityInfoManager mockSecurityInfoManager;
    @Mock private LoggedInInfo mockLoggedInInfo;

    private MockHttpServletRequest mockRequest;
    private MockHttpServletResponse mockResponse;
    private TestDocumentRefileController action;
    private final Map<String, Object> form = new HashMap<>();

    /** Subclass that overrides the EDocUtil.refileDocument seam. */
    static class TestDocumentRefileController extends DocumentRefileController {
        TestDocumentRefileController() {
            super(registered(SecurityInfoManager.class));
        }

        final List<String[]> refileCalls = new ArrayList<>();
        Exception throwOnRefile;
        @Override protected void refileDocument(String docNo, String queue) throws Exception {
            refileCalls.add(new String[]{docNo, queue});
            if (throwOnRefile != null) throw throwOnRefile;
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
        var documents = mock(io.github.carlos_emr.carlos.commn.dao.DocumentDao.class);
        registerMock(io.github.carlos_emr.carlos.commn.dao.DocumentDao.class, documents);
        when(documents.find(42)).thenReturn(new io.github.carlos_emr.carlos.commn.model.Document());
        registerMock(io.github.carlos_emr.carlos.commn.dao.CtlDocumentDao.class,
                mock(io.github.carlos_emr.carlos.commn.dao.CtlDocumentDao.class));
        registerMock(io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao.class,
                mock(io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao.class));
        registerMock(io.github.carlos_emr.carlos.commn.dao.QueueDocumentLinkDao.class,
                mock(io.github.carlos_emr.carlos.commn.dao.QueueDocumentLinkDao.class));
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_edoc"), eq("w"), isNull()))
            .thenReturn(true);

        mockRequest.setMethod("POST");
        action = new TestDocumentRefileController();
    }

    @AfterEach
    void tearDown() {
        if (loggedInInfoMock != null) loggedInInfoMock.close();
    }

    @Test
    @DisplayName("should throw when _edoc w missing")
    void shouldThrow_whenPrivilegeMissing() {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_edoc"), eq("w"), isNull()))
            .thenReturn(false);
        form.put("refileDocumentNo", "42");
        form.put("queueId", "1");
        assertThatThrownBy(() -> DeclaredRights.check(action, "execute", mockSecurityInfoManager, mockRequest)).isInstanceOf(SecurityException.class);
    }

    @Test
    @DisplayName("should return methodNotAllowed on GET")
    void shouldReturnMethodNotAllowed_onGet() throws Exception {
        mockRequest.setMethod("GET");
        form.put("refileDocumentNo", "42");
        form.put("queueId", "1");
        DeclaredMethods.refuse(action, "execute", mockRequest, mockResponse);
        assertThat(mockResponse.getStatus()).isEqualTo(405);
        assertThat(action.refileCalls).isEmpty();
    }

    @Test
    @DisplayName("should reject non-numeric params with 400")
    void shouldReject_whenNonNumeric() throws Exception {
        form.put("refileDocumentNo", "abc");
        form.put("queueId", "1");
        action.execute(mockRequest, mockResponse, Forms.of(DocumentRefileForm.class, form));
        assertThat(mockResponse.getStatus()).isEqualTo(400);
        assertThat(action.refileCalls).isEmpty();
    }

    @Test
    @DisplayName("should surface generic errorMessage when refile throws (not raw exception text)")
    void shouldSurfaceGenericError_whenRefileThrows() throws Exception {
        // Simulate an IOException whose message contains PHI-adjacent data.
        action.throwOnRefile = new RuntimeException("Cannot refile document #42 Patient X-ray results ...");
        when(mockLoggedInInfo.getLoggedInProviderNo()).thenReturn("provA");
        form.put("refileDocumentNo", "42");
        form.put("queueId", "1");
        action.execute(mockRequest, mockResponse, Forms.of(DocumentRefileForm.class, form));
        String url = mockResponse.getRedirectedUrl();
        assertThat(url)
            .contains("/documentManager/ViewDocumentBrowser")
            .contains("errorMessage=Refile%20failed")
            .doesNotContain("X-ray")
            .doesNotContain("Patient");
    }

    @Test
    @DisplayName("should propagate SecurityException (never swallow auth failures)")
    void shouldPropagate_whenRefileThrowsSecurityException() {
        action.throwOnRefile = new SecurityException("nope");
        form.put("refileDocumentNo", "42");
        form.put("queueId", "1");
        assertThatThrownBy(() -> action.execute(mockRequest, mockResponse, Forms.of(DocumentRefileForm.class, form)))
            .isInstanceOf(SecurityException.class);
    }

    @Test
    @DisplayName("should reject when queueId is missing")
    void shouldReject_whenQueueIdMissing() throws Exception {
        form.put("refileDocumentNo", "42");
        form.put("queueId", null);
        action.execute(mockRequest, mockResponse, Forms.of(DocumentRefileForm.class, form));
        assertThat(mockResponse.getStatus()).isEqualTo(400);
        assertThat(action.refileCalls).isEmpty();
    }

    @Test
    @DisplayName("should refile and redirect to browser on success")
    void shouldRefileAndRedirect_onSuccess() throws Exception {
        form.put("refileDocumentNo", "42");
        form.put("queueId", "1");
        form.put("categorykey", "Inbox");
        action.execute(mockRequest, mockResponse, Forms.of(DocumentRefileForm.class, form));
        assertThat(action.refileCalls).hasSize(1);
        assertThat(action.refileCalls.get(0)).containsExactly("42", "1");
        assertThat(mockResponse.getRedirectedUrl())
            .contains("/documentManager/ViewDocumentBrowser")
            .contains("categorykey=Inbox");
    }
    @Test
    void shouldRejectDeniedDestinationBeforeRefiling() {
        form.put("refileDocumentNo", "42");
        form.put("queueId", "2");
        assertThatThrownBy(() -> action.execute(mockRequest, mockResponse, Forms.of(DocumentRefileForm.class, form))).isInstanceOf(SecurityException.class);
        assertThat(action.refileCalls).isEmpty();
        assertThat(mockResponse.getRedirectedUrl()).isNull();
    }

    @Test
    void shouldAllowAuthorizedNamedDestination() throws Exception {
        form.put("refileDocumentNo", "42");
        form.put("queueId", "2");
        when(mockSecurityInfoManager.hasPrivilege(mockLoggedInInfo, "_queue.2", "r", (String) null)).thenReturn(true);
        action.execute(mockRequest, mockResponse, Forms.of(DocumentRefileForm.class, form));
        assertThat(action.refileCalls).singleElement().satisfies(call -> assertThat(call).containsExactly("42", "2"));
    }

    @Test
    void shouldRejectDeniedSourceQueueBeforeRefilingIntoSharedQueue() {
        var links = mock(io.github.carlos_emr.carlos.commn.dao.QueueDocumentLinkDao.class);
        registerMock(io.github.carlos_emr.carlos.commn.dao.QueueDocumentLinkDao.class, links);
        var source = new io.github.carlos_emr.carlos.commn.model.QueueDocumentLink();
        source.setQueueId(2);
        source.setStatus("A");
        when(links.getQueueFromDocument(42)).thenReturn(List.of(source));
        form.put("refileDocumentNo", "42");
        form.put("queueId", "1");
        assertThatThrownBy(() -> action.execute(mockRequest, mockResponse, Forms.of(DocumentRefileForm.class, form))).isInstanceOf(SecurityException.class);
        assertThat(action.refileCalls).isEmpty();
    }

    @Test
    void shouldAllowAccessibleActiveSourceWithoutRequiringHistoricalQueues() throws Exception {
        var links = mock(io.github.carlos_emr.carlos.commn.dao.QueueDocumentLinkDao.class);
        registerMock(io.github.carlos_emr.carlos.commn.dao.QueueDocumentLinkDao.class, links);
        var historic = new io.github.carlos_emr.carlos.commn.model.QueueDocumentLink();
        historic.setQueueId(2);
        historic.setStatus("I");
        var active = new io.github.carlos_emr.carlos.commn.model.QueueDocumentLink();
        active.setQueueId(3);
        active.setStatus("A");
        when(links.getQueueFromDocument(42)).thenReturn(List.of(historic, active));
        when(mockSecurityInfoManager.hasPrivilege(mockLoggedInInfo, "_queue.3", "r", (String) null)).thenReturn(true);
        form.put("refileDocumentNo", "42");
        form.put("queueId", "1");
        action.execute(mockRequest, mockResponse, Forms.of(DocumentRefileForm.class, form));
        assertThat(action.refileCalls).hasSize(1);
        verify(mockSecurityInfoManager, never()).hasPrivilege(mockLoggedInInfo, "_queue.2", "r", (String) null);
    }

    @Test
    void shouldDenySourcePatientEvenWhenDestinationIsShared() {
        var links = mock(io.github.carlos_emr.carlos.commn.dao.CtlDocumentDao.class);
        registerMock(io.github.carlos_emr.carlos.commn.dao.CtlDocumentDao.class, links);
        var source = new io.github.carlos_emr.carlos.commn.model.CtlDocument();
        source.setId(new io.github.carlos_emr.carlos.commn.model.CtlDocumentPK("demographic", 100, 42));
        when(links.findByDocumentNoAndModule(42, "demographic")).thenReturn(List.of(source));
        form.put("refileDocumentNo", "42");
        form.put("queueId", "1");
        assertThatThrownBy(() -> action.execute(mockRequest, mockResponse, Forms.of(DocumentRefileForm.class, form))).isInstanceOf(SecurityException.class);
        assertThat(action.refileCalls).isEmpty();
    }

}
