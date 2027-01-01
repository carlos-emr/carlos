// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (c) 2026 CARLOS Contributors
package io.github.carlos_emr.carlos.documentManager.actions;

import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.documentManager.EDoc;
import io.github.carlos_emr.carlos.documentManager.EDocUtil;
import io.github.carlos_emr.carlos.documentManager.annotation.AnnotatedDocumentService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.commn.dao.CtlDocumentDao;
import io.github.carlos_emr.carlos.commn.dao.DocumentDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.QueueDocumentLinkDao;
import io.github.carlos_emr.carlos.commn.model.Document;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.io.IOException;
import java.util.Map;
import io.github.carlos_emr.carlos.documentManager.annotation.BoundedPdfTask;
import org.springframework.mock.web.MockHttpServletResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.ui.ExtendedModelMap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.*;

/** Exercises the annotation viewer gate and its patient/document limits.
 * @since 2026-09-20
 */
class AnnotateDocumentControllerUnitTest extends CarlosUnitTestBase {
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private LoggedInInfo info;
    private SecurityInfoManager security;
    private CtlDocumentDao links;

    @BeforeEach
    void setUpGate() {
        request = new MockHttpServletRequest();
        response = new MockHttpServletResponse();
        request.setParameter("docId", "42");
        info = mock(LoggedInInfo.class);
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), info);
        security = mock(SecurityInfoManager.class);
        links = mock(CtlDocumentDao.class);
        Document stored = new Document();
        stored.setDocumentNo(42);
        stored.setRestrictToProgram(false);
        patientLabRoutingDao = createAndRegisterMock(PatientLabRoutingDao.class);
        queueDocumentLinkDao = createAndRegisterMock(QueueDocumentLinkDao.class);
        documentDao = createAndRegisterMock(DocumentDao.class);
        when(documentDao.find(42)).thenReturn(stored);
        when(security.hasPrivilege(eq(info), eq("_edoc"), eq(SecurityInfoManager.WRITE), isNull()))
                .thenReturn(true);
    }

    private PatientLabRoutingDao patientLabRoutingDao;
    private QueueDocumentLinkDao queueDocumentLinkDao;
    private DocumentDao documentDao;

    @Test
    void shouldRefuseViewer_whenDocumentWritePrivilegeMissing() {
        when(security.hasPrivilege(eq(info), eq("_edoc"), eq(SecurityInfoManager.WRITE), isNull()))
                .thenReturn(false);
        try (MockedStatic<EDocUtil> documents = mockStatic(EDocUtil.class)) {
            assertThatThrownBy(this::execute).isInstanceOf(SecurityException.class)
                    .hasMessageContaining("_edoc");
            documents.verifyNoInteractions();
        }
    }

    @Test
    void shouldExplainMissingSelection_whenDocIdIsBlank() throws Exception {
        request.removeParameter("docId");

        assertThat(execute()).containsOnlyKeys("message").extractingByKey("message").asString().contains("must be selected");
    }

    @Test
    void shouldExplainMalformedId_whenDocIdCannotParse() throws Exception {
        request.setParameter("docId", "abc");
        try (MockedStatic<EDocUtil> documents = mockStatic(EDocUtil.class)) {
            assertThat(message()).contains("could not be opened");
            documents.verifyNoInteractions();
        }
    }

    @Test
    void shouldExplainUnknownDocument_whenLookupHasNoFilename() throws Exception {
        try (MockedStatic<EDocUtil> documents = mockStatic(EDocUtil.class)) {
            documents.when(() -> EDocUtil.getDoc("42")).thenReturn(new EDoc());
            assertThat(message()).contains("could not be found");
        }
    }

    @Test
    void shouldRejectNonPdf_whenDocumentHasWrongContentType() throws Exception {
        EDoc document = document("text/plain");
        try (MockedStatic<EDocUtil> documents = mockStatic(EDocUtil.class);
             MockedStatic<AnnotatedDocumentService> annotations = mockStatic(AnnotatedDocumentService.class)) {
            documents.when(() -> EDocUtil.getDoc("42")).thenReturn(document);
            assertThat(message()).contains("Only PDF documents");
            annotations.verifyNoInteractions();
        }
    }

    @Test
    void shouldRejectLinkedPatient_whenChartAccessMissing() {
        EDoc document = document("application/pdf");
        document.setModule("demographic");
        document.setModuleId("770001");
        try (MockedStatic<EDocUtil> documents = mockStatic(EDocUtil.class);
             MockedStatic<AnnotatedDocumentService> annotations = mockStatic(AnnotatedDocumentService.class)) {
            documents.when(() -> EDocUtil.getDoc("42")).thenReturn(document);
            assertThatThrownBy(this::execute).isInstanceOf(SecurityException.class)
                    .hasMessageContaining("patient record");
            annotations.verifyNoInteractions();
            verify(security).isAllowedAccessToPatientRecord(info, 770001);
        }
    }

    @Test
    void shouldCheckPatientAccessBeforeMissingFilename_whenLinkedPatientIsDenied() {
        EDoc document = new EDoc();
        document.setModule("demographic");
        document.setModuleId("770001");
        try (MockedStatic<EDocUtil> documents = mockStatic(EDocUtil.class)) {
            documents.when(() -> EDocUtil.getDoc("42")).thenReturn(document);

            assertThatThrownBy(this::execute).isInstanceOf(SecurityException.class)
                    .hasMessageContaining("patient record");

            verify(security).isAllowedAccessToPatientRecord(info, 770001);
        }
    }

    @Test
    void shouldCheckPatientAccessBeforeRevealingFileType_whenLinkedPatientIsDenied() {
        EDoc document = document("text/plain");
        document.setModule("demographic");
        document.setModuleId("770001");
        try (MockedStatic<EDocUtil> documents = mockStatic(EDocUtil.class)) {
            documents.when(() -> EDocUtil.getDoc("42")).thenReturn(document);

            assertThatThrownBy(this::execute).isInstanceOf(SecurityException.class)
                    .hasMessageContaining("patient record");

            verify(security).isAllowedAccessToPatientRecord(info, 770001);
        }
    }

    @Test
    void shouldExposePageCountAndDigest_whenUnlinkedPdfIsValid() throws Exception {
        EDoc document = document("application/pdf");
        document.setModule("provider");
        document.setModuleId("770001");
        document.setDescription("Referral");
        try (MockedStatic<EDocUtil> documents = mockStatic(EDocUtil.class);
             MockedStatic<AnnotatedDocumentService> annotations = mockStatic(AnnotatedDocumentService.class)) {
            documents.when(() -> EDocUtil.getDoc("42")).thenReturn(document);
            annotations.when(() -> AnnotatedDocumentService.sourceDigest(document)).thenReturn("digest-fixture");
            annotations.when(() -> AnnotatedDocumentService.pageCountOf(document)).thenReturn(2);

            assertThat(execute()).isEqualTo(Map.of("docId", 42, "pageCount", 2, "sourceDigest", "digest-fixture",
                    "documentTitle", "Referral", "demographicNo", 0));
            verify(security, never()).isAllowedAccessToPatientRecord(info, 770001);
        }
    }

    @Test
    void shouldExplainEmptyDocument_whenPageCountIsZero() throws Exception {
        EDoc document = document("application/pdf");
        try (MockedStatic<EDocUtil> documents = mockStatic(EDocUtil.class);
             MockedStatic<AnnotatedDocumentService> annotations = mockStatic(AnnotatedDocumentService.class)) {
            documents.when(() -> EDocUtil.getDoc("42")).thenReturn(document);
            annotations.when(() -> AnnotatedDocumentService.sourceDigest(document)).thenReturn("digest-fixture");
            annotations.when(() -> AnnotatedDocumentService.pageCountOf(document)).thenReturn(0);
            assertThat(message()).contains("no pages");
        }
    }

    @Test
    void shouldExplainOversizedDocument_whenPageCeilingExceeded() throws Exception {
        EDoc document = document("application/pdf");
        try (MockedStatic<EDocUtil> documents = mockStatic(EDocUtil.class);
             MockedStatic<AnnotatedDocumentService> annotations = mockStatic(AnnotatedDocumentService.class)) {
            documents.when(() -> EDocUtil.getDoc("42")).thenReturn(document);
            annotations.when(() -> AnnotatedDocumentService.sourceDigest(document)).thenReturn("digest-fixture");
            annotations.when(() -> AnnotatedDocumentService.pageCountOf(document))
                    .thenReturn(AnnotatedDocumentService.MAX_ANNOTATABLE_PAGES + 1);
            assertThat(message()).contains("Documents longer than");
        }
    }

    @Test
    void shouldExplainUnreadableDocument_whenDigestReadFails() throws Exception {
        EDoc document = document("application/pdf");
        try (MockedStatic<EDocUtil> documents = mockStatic(EDocUtil.class);
             MockedStatic<AnnotatedDocumentService> annotations = mockStatic(AnnotatedDocumentService.class)) {
            documents.when(() -> EDocUtil.getDoc("42")).thenReturn(document);
            annotations.when(() -> AnnotatedDocumentService.sourceDigest(document))
                    .thenThrow(new IOException("fixture read failure"));
            assertThat(message()).contains("could not be opened for annotation");
        }
    }

    @Test
    void shouldExplainRetryableCapacity_whenOtherSessionsHoldPdfWorkers() throws Exception {
        EDoc document = document("application/pdf");
        try (MockedStatic<EDocUtil> documents = mockStatic(EDocUtil.class);
             MockedStatic<AnnotatedDocumentService> annotations = mockStatic(AnnotatedDocumentService.class)) {
            documents.when(() -> EDocUtil.getDoc("42")).thenReturn(document);
            annotations.when(() -> AnnotatedDocumentService.sourceDigest(document)).thenReturn("digest");
            annotations.when(() -> AnnotatedDocumentService.pageCountOf(document))
                    .thenThrow(new BoundedPdfTask.BusyException());
            assertThat(message()).contains("busy");
            assertThat(response.getStatus()).isEqualTo(503);
            assertThat(response.getHeader("Retry-After")).isEqualTo("1");
        }
    }

    @Test
    void shouldReturnForbiddenBeforeMetadata_whenASecondAuthoritativePatientLinkIsRestricted() {
        var allowed = new io.github.carlos_emr.carlos.commn.model.CtlDocument();
        allowed.setId(new io.github.carlos_emr.carlos.commn.model.CtlDocumentPK("demographic", 10, 42));
        var denied = new io.github.carlos_emr.carlos.commn.model.CtlDocument();
        denied.setId(new io.github.carlos_emr.carlos.commn.model.CtlDocumentPK("demographic", 20, 42));
        when(links.findByDocumentNoAndModule(42, "demographic")).thenReturn(java.util.List.of(allowed, denied));
        when(security.isAllowedAccessToPatientRecord(info, 10)).thenReturn(true);
        request.setParameter("demoNo", "10");
        try (MockedStatic<EDocUtil> documents = mockStatic(EDocUtil.class)) {
            assertThatThrownBy(this::execute).isInstanceOf(SecurityException.class);
            assertThat(response.getStatus()).isEqualTo(403);
            assertThat(response.getContentAsByteArray()).isEmpty();
            assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
            documents.verifyNoInteractions();
        }
    }

    /** What the page gets: the values of the editor, or the message that says why there is none. */
    private Map<String, Object> execute() throws Exception {
        ExtendedModelMap model = new ExtendedModelMap();
        String result = PageRequests.answer(new AnnotateDocumentController(security, links,
                patientLabRoutingDao, documentDao, queueDocumentLinkDao,
                mock(io.github.carlos_emr.carlos.managers.ProgramManager2.class)), "execute", security, request, response, model);
        assertThat(result).isEqualTo(model.containsAttribute("message")
                ? "documentManager/faxNotAvailable" : "documentManager/annotateDocument");
        return model;
    }

    private String message() throws Exception {
        return (String) execute().get("message");
    }

    private static EDoc document(String contentType) {
        EDoc document = new EDoc();
        document.setFileName("source.pdf");
        document.setContentType(contentType);
        return document;
    }
}
