// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (c) 2026 CARLOS Contributors
package io.github.carlos_emr.carlos.documentManager.actions;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.dao.CtlDocumentDao;
import io.github.carlos_emr.carlos.commn.dao.DocumentDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.QueueDocumentLinkDao;
import io.github.carlos_emr.carlos.commn.model.Document;
import io.github.carlos_emr.carlos.commn.model.CtlDocument;
import io.github.carlos_emr.carlos.commn.model.CtlDocumentPK;
import io.github.carlos_emr.carlos.commn.model.FaxConfig;
import io.github.carlos_emr.carlos.documentManager.EDoc;
import io.github.carlos_emr.carlos.documentManager.EDocUtil;
import io.github.carlos_emr.carlos.managers.FaxManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.*;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/** Exercises fax handoff authorization and refusal paths using actual file containment checks.
 * @since 2026-09-20
 */
class FaxDocumentControllerUnitTest extends CarlosUnitTestBase {
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private LoggedInInfo info;
    private SecurityInfoManager security;
    private FaxManager faxManager;
    private CtlDocumentDao links;

    @BeforeEach
    void setUpGate() {
        request = new MockHttpServletRequest();
        request.setMethod("GET");
        request.setParameter("docId", "42");
        response = new MockHttpServletResponse();
        info = mock(LoggedInInfo.class);
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), info);
        security = mock(SecurityInfoManager.class);
        faxManager = mock(FaxManager.class);
        registerMock(SecurityInfoManager.class, security);
        registerMock(FaxManager.class, faxManager);
        links = createAndRegisterMock(CtlDocumentDao.class);
        Document stored = new Document();
        stored.setDocumentNo(42);
        stored.setRestrictToProgram(false);
        createAndRegisterMock(PatientLabRoutingDao.class);
        createAndRegisterMock(QueueDocumentLinkDao.class);
        when(createAndRegisterMock(DocumentDao.class).find(42)).thenReturn(stored);
        when(security.hasPrivilege(eq(info), eq("_edoc"), eq("r"), isNull())).thenReturn(true);
        when(security.hasPrivilege(eq(info), eq("_fax"), eq("r"), isNull())).thenReturn(true);
        when(faxManager.getFaxGatewayAccounts(info)).thenReturn(List.of(mock(FaxConfig.class)));
    }

    @Test
    void shouldRejectRestrictedSecondaryPatientBeforeMetadataOrHandoff() {
        CtlDocument first = new CtlDocument();
        first.setId(new CtlDocumentPK("demographic", 10, 42));
        CtlDocument restricted = new CtlDocument();
        restricted.setId(new CtlDocumentPK("demographic", 20, 42));
        when(links.findByDocumentNoAndModule(42, "demographic")).thenReturn(List.of(first, restricted));
        when(security.isAllowedAccessToPatientRecord(info, 10)).thenReturn(true);
        try (MockedStatic<EDocUtil> metadata = mockStatic(EDocUtil.class)) {
            assertThatThrownBy(this::execute).isInstanceOf(SecurityException.class);
            assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
            assertThat(request.getAttribute("preparedFaxTarget")).isNull();
            metadata.verifyNoInteractions();
        }
    }

    @Test
    void shouldRejectPost_whenMethodIsNotGet() throws Exception {
        request.setMethod("POST");

        assertThat(execute()).isNull();

        assertThat(response.getStatus()).isEqualTo(405);
        assertThat(response.getHeader("Allow")).isEqualTo("GET, HEAD");
        verifyNoInteractions(security, faxManager);
    }

    @Test
    void shouldRefuseDocumentRead_whenPrivilegeMissing() {
        when(security.hasPrivilege(eq(info), eq("_edoc"), eq("r"), isNull())).thenReturn(false);

        assertThatThrownBy(this::execute).isInstanceOf(SecurityException.class)
                .hasMessageContaining("_edoc");

        verifyNoInteractions(faxManager);
    }

    @Test
    void shouldRefuseFaxRead_whenPrivilegeMissing() {
        when(security.hasPrivilege(eq(info), eq("_fax"), eq("r"), isNull())).thenReturn(false);

        assertThatThrownBy(this::execute).isInstanceOf(SecurityException.class)
                .hasMessageContaining("_fax");

        verifyNoInteractions(faxManager);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "not-an-id", "42x"})
    void shouldAnswerBadRequest_forUnreadableNumber(String docId) throws Exception {
        try (PageServletFixture pages = PageServletFixture.withRegisteredMocks(FaxDocumentController.class)) {
            when(security.hasPrivilege(any(), anyString(), eq("r"), isNull())).thenReturn(true);
            MockHttpServletRequest sent = pages.signedIn("GET", "/documentManager/FaxDocument");
            sent.setParameter("docId", docId);

            assertThat(pages.send(sent).getStatus()).isEqualTo(400);
        }
        verifyNoInteractions(faxManager);
    }

    @Test
    void shouldExplainMissingAccount_whenNoActiveAccountExists() throws Exception {
        when(faxManager.getFaxGatewayAccounts(info)).thenReturn(List.of());
        try (MockedStatic<EDocUtil> documents = mockStatic(EDocUtil.class)) {
            assertThat(execute()).isEqualTo("documentManager/faxNotAvailable");
            assertThat(request.getAttribute("message")).asString().contains("No active fax accounts");
            documents.verifyNoInteractions();
        }
    }

    @Test
    void shouldExplainUnknownDocument_whenLookupHasNoFilename() throws Exception {
        try (MockedStatic<EDocUtil> documents = mockStatic(EDocUtil.class)) {
            documents.when(() -> EDocUtil.getDoc("42")).thenReturn(new EDoc());

            assertThat(execute()).isEqualTo("documentManager/faxNotAvailable");

            assertThat(request.getAttribute("message")).isEqualTo("Document not found.");
        }
    }

    @Test
    void shouldRejectNonPdf_whenContentTypeIsNotPdf() throws Exception {
        EDoc document = document("application/pdfx", "/unused/file.pdf");
        try (MockedStatic<EDocUtil> documents = mockStatic(EDocUtil.class)) {
            documents.when(() -> EDocUtil.getDoc("42")).thenReturn(document);

            assertThat(execute()).isEqualTo("documentManager/faxNotAvailable");

            assertThat(request.getAttribute("message")).asString().contains("Only PDF documents");
        }
    }

    @Test
    void shouldRejectStoredPath_whenOutsideDocumentDirectory(@TempDir Path root) throws Exception {
        Path documentDir = Files.createDirectory(root.resolve("document-store"));
        Path outside = Files.write(root.resolve("other-patient.pdf"), new byte[]{1, 2, 3});
        EDoc document = document("application/pdf", outside.toString());
        try (MockedStatic<EDocUtil> documents = mockStatic(EDocUtil.class);
             MockedStatic<CarlosProperties> properties = mockStatic(CarlosProperties.class)) {
            documents.when(() -> EDocUtil.getDoc("42")).thenReturn(document);
            CarlosProperties configuration = mock(CarlosProperties.class);
            properties.when(CarlosProperties::getInstance).thenReturn(configuration);
            when(configuration.getDocumentDirectory()).thenReturn(documentDir.toString());

            assertThat(execute()).isEqualTo("documentManager/faxNotAvailable");

            assertThat(request.getAttribute("message")).isEqualTo("Invalid document path.");
            assertThat(request.getAttribute("preparedFaxTarget")).isNull();
        }
    }

    @Test
    void shouldExplainMissingFile_whenInsideDocumentDirectory(@TempDir Path documentDir) throws Exception {
        EDoc document = document("application/pdf", documentDir.resolve("missing.pdf").toString());
        try (MockedStatic<EDocUtil> documents = mockStatic(EDocUtil.class);
             MockedStatic<CarlosProperties> properties = mockStatic(CarlosProperties.class)) {
            documents.when(() -> EDocUtil.getDoc("42")).thenReturn(document);
            CarlosProperties configuration = mock(CarlosProperties.class);
            properties.when(CarlosProperties::getInstance).thenReturn(configuration);
            when(configuration.getDocumentDirectory()).thenReturn(documentDir.toString());

            assertThat(execute()).isEqualTo("documentManager/faxNotAvailable");

            assertThat(request.getAttribute("message")).isEqualTo("Document file is not available on the server.");
            assertThat(request.getAttribute("preparedFaxTarget")).isNull();
        }
    }

    @Test
    void shouldOfferPreparedFaxHandoff_whenUnlinkedPdfIsValid(@TempDir Path documentDir) throws Exception {
        Path pdf = Files.write(documentDir.resolve("source.pdf"), new byte[]{1, 2, 3});
        EDoc document = document("application/pdf", pdf.toString());
        request.setContextPath("/carlos");
        try (MockedStatic<EDocUtil> documents = mockStatic(EDocUtil.class);
             MockedStatic<CarlosProperties> properties = mockStatic(CarlosProperties.class)) {
            documents.when(() -> EDocUtil.getDoc("42")).thenReturn(document);
            CarlosProperties configuration = mock(CarlosProperties.class);
            properties.when(CarlosProperties::getInstance).thenReturn(configuration);
            when(configuration.getDocumentDirectory()).thenReturn(documentDir.toString());

            assertThat(execute()).isEqualTo("eform/EFormFaxPreparation");

            assertThat(request.getAttribute("preparedFaxTarget")).isEqualTo(
                    "/carlos/fax/PrepareFax?transactionType=DOCUMENT&transactionId=42&demographicNo=0");
            assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
            verify(security, never()).isAllowedAccessToPatientRecord(info, 0);
        }
    }

    @Test
    void shouldRejectLinkedPatient_whenChartAccessMissing(@TempDir Path documentDir) throws Exception {
        Path pdf = Files.write(documentDir.resolve("source.pdf"), new byte[]{1, 2, 3});
        EDoc document = document("application/pdf", pdf.toString());
        document.setModule("demographic");
        document.setModuleId("770001");
        try (MockedStatic<EDocUtil> documents = mockStatic(EDocUtil.class);
             MockedStatic<CarlosProperties> properties = mockStatic(CarlosProperties.class)) {
            documents.when(() -> EDocUtil.getDoc("42")).thenReturn(document);
            CarlosProperties configuration = mock(CarlosProperties.class);
            properties.when(CarlosProperties::getInstance).thenReturn(configuration);
            when(configuration.getDocumentDirectory()).thenReturn(documentDir.toString());

            assertThatThrownBy(this::execute).isInstanceOf(SecurityException.class)
                    .hasMessageContaining("patient record");

            verify(security).isAllowedAccessToPatientRecord(info, 770001);
            assertThat(request.getAttribute("preparedFaxTarget")).isNull();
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

            assertThat(request.getAttribute("message")).isNull();
            verify(security).isAllowedAccessToPatientRecord(info, 770001);
        }
    }

    @Test
    void shouldCheckPatientAccessBeforeRevealingFileType_whenLinkedPatientIsDenied() {
        EDoc document = document("text/plain", "/private/patient-document.txt");
        document.setModule("demographic");
        document.setModuleId("770001");
        try (MockedStatic<EDocUtil> documents = mockStatic(EDocUtil.class)) {
            documents.when(() -> EDocUtil.getDoc("42")).thenReturn(document);

            assertThatThrownBy(this::execute).isInstanceOf(SecurityException.class)
                    .hasMessageContaining("patient record");

            assertThat(request.getAttribute("message")).isNull();
            verify(security).isAllowedAccessToPatientRecord(info, 770001);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "not-a-directory"})
    void shouldRejectDocument_whenConfiguredDocumentDirectoryIsInvalid(String mode, @TempDir Path root)
            throws Exception {
        Path pdf = Files.write(root.resolve("source.pdf"), new byte[]{1, 2, 3});
        String configured = mode.isEmpty() ? "" : pdf.toString();
        EDoc document = document("application/pdf", pdf.toString());
        try (MockedStatic<EDocUtil> documents = mockStatic(EDocUtil.class);
             MockedStatic<CarlosProperties> properties = mockStatic(CarlosProperties.class)) {
            documents.when(() -> EDocUtil.getDoc("42")).thenReturn(document);
            CarlosProperties configuration = mock(CarlosProperties.class);
            properties.when(CarlosProperties::getInstance).thenReturn(configuration);
            when(configuration.getDocumentDirectory()).thenReturn(configured);

            assertThat(execute()).isEqualTo("documentManager/faxNotAvailable");

            assertThat(request.getAttribute("message")).isEqualTo("Invalid document path.");
            assertThat(request.getAttribute("preparedFaxTarget")).isNull();
        }
    }

    private String execute() throws Exception {
        return PageRequests.answer(newController(FaxDocumentController.class), "prepare", security, request, response);
    }

    private static EDoc document(String contentType, String filePath) {
        EDoc document = new EDoc();
        document.setFileName("source.pdf");
        document.setContentType(contentType);
        document.setFilePath(filePath);
        return document;
    }
}
