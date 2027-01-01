/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.documentManager.actions;

import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.commn.dao.*;
import io.github.carlos_emr.carlos.commn.model.*;
import io.github.carlos_emr.carlos.managers.ProgramManager2;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@Tag("unit")
@Tag("fast")
class DocumentEditorControllerUnitTest extends CarlosUnitTestBase {
    private final MockHttpServletRequest request = new MockHttpServletRequest();
    private final SecurityInfoManager security = mock(SecurityInfoManager.class);
    private final LoggedInInfo info = mock(LoggedInInfo.class);
    private final DocumentDao documents = mock(DocumentDao.class);
    private final CtlDocumentDao links = mock(CtlDocumentDao.class);
    private final Document document = new Document();
    private final DocumentEditorController controller = new DocumentEditorController(
            security,
            mock(io.github.carlos_emr.carlos.documentManager.EditDocumentViewModelAssembler.class),
            mock(io.github.carlos_emr.carlos.documentManager.AddEditHtmlViewModelAssembler.class),
            mock(io.github.carlos_emr.carlos.documentManager.Html5AddDocumentsViewModelAssembler.class));
    private MockedStatic<LoggedInInfo> login;

    @BeforeEach void setUpView() {
        login = mockStatic(LoggedInInfo.class); login.when(() -> LoggedInInfo.getLoggedInInfoFromSession(request)).thenReturn(info);
        registerMock(SecurityInfoManager.class, security); registerMock(DocumentDao.class, documents);
        registerMock(CtlDocumentDao.class, links); registerMock(PatientLabRoutingDao.class, mock(PatientLabRoutingDao.class));
        registerMock(QueueDocumentLinkDao.class, mock(QueueDocumentLinkDao.class));
        when(security.hasPrivilege(info, "_edoc", "w", (String) null)).thenReturn(true);
        when(documents.find(42)).thenReturn(document);
    }
    @AfterEach void closeStatics() {login.close(); }

    private String open(String handler) throws Exception {
        return PageRequests.call(controller, handler, request, new MockHttpServletResponse());
    }

    private static String page(String handler) {
        return "documentManager/" + (handler.equals("edit") ? "editDocument" : "addedithtmldocument");
    }

    @ParameterizedTest @ValueSource(strings = {"edit", "editHtml", "addSeveral"})
    void shouldNeedTheRightToChangeDocuments_forEveryWindow(String handler) {
        login.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class))).thenReturn(info);
        DeclaredRights.assertNeeds(controller, handler, "w", "_edoc");
    }

    @ParameterizedTest @ValueSource(strings = {"edit", "editHtml"}) void editRenderCannotTrustSubmittedAccessiblePatient(String handler) {
        request.setParameter("editDocumentNo", "42"); request.setParameter("functionid", "100");
        CtlDocument link = new CtlDocument(); link.setId(new CtlDocumentPK("demographic", 200, 42));
        when(links.findByDocumentNoAndModule(42, "demographic")).thenReturn(List.of(link));
        assertThatThrownBy(() -> open(handler)).isInstanceOf(SecurityException.class);
        verify(security).isAllowedAccessToPatientRecord(info, 200);
    }

    @ParameterizedTest @ValueSource(strings = {"edit", "editHtml"}) void editRenderCannotExposeAnotherProgramDocument(String handler) {
        request.setParameter("editDocumentNo", "42"); document.setRestrictToProgram(true); document.setProgramId(17);
        registerMock(ProgramManager2.class, mock(ProgramManager2.class));
        assertThatThrownBy(() -> open(handler)).isInstanceOf(SecurityException.class).hasMessageContaining("program");
    }

    @ParameterizedTest @ValueSource(strings = {"edit", "editHtml"}) void legitimateUnfiledEditStillRenders(String handler) throws Exception {
        request.setParameter("editDocumentNo", "42");
        assertThat(open(handler)).isEqualTo(page(handler));
    }

    @ParameterizedTest @ValueSource(strings = {"edit", "editHtml"}) void newDocumentUploadFormDoesNotRequireAnExistingDocument(String handler) throws Exception {
        assertThat(open(handler)).isEqualTo(page(handler)); verifyNoInteractions(documents);
    }

    @ParameterizedTest @ValueSource(strings = {"edit", "editHtml"}) void malformedEditIdIsRejectedBeforeDocumentRead(String handler) {
        request.setParameter("editDocumentNo", "42/other");
        assertThatThrownBy(() -> open(handler)).isInstanceOf(SecurityException.class);
        verifyNoInteractions(documents);
    }

    @Test void shouldEnforceDocumentAccess_whenEditHtmlReceivesFallbackDocumentNo() {
        request.setParameter("documentNo", "42");
        CtlDocument link = new CtlDocument();
        link.setId(new CtlDocumentPK("demographic", 200, 42));
        when(links.findByDocumentNoAndModule(42, "demographic")).thenReturn(List.of(link));
        assertThatThrownBy(() -> open("editHtml")).isInstanceOf(SecurityException.class);
        verify(security).isAllowedAccessToPatientRecord(info, 200);
    }
}
