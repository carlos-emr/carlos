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
package io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.dao.ConsultationRequestDao;
import io.github.carlos_emr.carlos.commn.dao.ConsultationRequestExtDao;
import io.github.carlos_emr.carlos.commn.model.ConsultationRequestExt;
import io.github.carlos_emr.carlos.commn.dao.CtlDocumentDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.EFormDataDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.ProfessionalSpecialistDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.QueueDocumentLinkDao;
import io.github.carlos_emr.carlos.commn.model.EFormData;
import io.github.carlos_emr.carlos.commn.model.ConsultationRequest;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.enumerator.DocumentType;
import io.github.carlos_emr.carlos.commn.model.DigitalSignature;
import io.github.carlos_emr.carlos.commn.model.ProfessionalSpecialist;
import io.github.carlos_emr.carlos.commn.model.enumerator.ModuleType;
import io.github.carlos_emr.carlos.documentManager.AttachmentOwnershipService;
import io.github.carlos_emr.carlos.documentManager.DocumentAttachmentManager;
import io.github.carlos_emr.carlos.documentManager.EDoc;
import io.github.carlos_emr.carlos.documentManager.EDocUtil;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToDemographicDao;
import io.github.carlos_emr.carlos.lab.ca.on.CommonLabResultData;
import io.github.carlos_emr.carlos.lab.ca.on.LabResultData;
import io.github.carlos_emr.carlos.managers.ConsultationManager;
import io.github.carlos_emr.carlos.managers.ConsultationPreviewSignatureOutcome;
import io.github.carlos_emr.carlos.managers.ConsultationSignatureService;
import io.github.carlos_emr.carlos.managers.ConsultationStampOutcome;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.DigitalSignatureManager;
import io.github.carlos_emr.carlos.managers.FaxManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedConstruction;
import org.mockito.MockedStatic;
import org.mockito.MockitoAnnotations;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

@DisplayName("EctConsultationFormRequestController")
@Tag("unit")
class EctConsultationFormRequestControllerUnitTest extends CarlosUnitTestBase {

    private static final String PDF_BASE64 = "JVBERi0xLjQK";

    private MockedStatic<LoggedInInfo> loggedInInfoMock;
    private AutoCloseable mocks;
    private Path pdfPath;

    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private LoggedInInfo loggedInInfo;
    private SecurityInfoManager securityInfoManager;
    private ConsultationSignatureService consultationSignatureService;
    private DocumentAttachmentManager documentAttachmentManager;
    private DemographicManager demographicManager;
    private DigitalSignatureManager digitalSignatureManager;
    private ConsultationManager consultationManager;
    private ConsultationRequestDao consultationRequestDao;
    private DemographicDao demographicDao;
    private EctConsultationFormRequestController action;
    private final EctConsultationFormRequestForm form = new EctConsultationFormRequestForm();
    private final PageMessages messages = PageRequests.messages();

    @BeforeEach
    void setUp() throws Exception {
        mocks = MockitoAnnotations.openMocks(this);
        request = new MockHttpServletRequest("POST", "/encounter/RequestConsultation");
        response = new MockHttpServletResponse();
        loggedInInfo = mock(LoggedInInfo.class);
        securityInfoManager = mock(SecurityInfoManager.class);
        consultationSignatureService = mock(ConsultationSignatureService.class);
        documentAttachmentManager = mock(DocumentAttachmentManager.class);
        demographicManager = mock(DemographicManager.class);
        digitalSignatureManager = mock(DigitalSignatureManager.class);
        consultationManager = mock(ConsultationManager.class);
        consultationRequestDao = mock(ConsultationRequestDao.class);
        demographicDao = createAndRegisterMock(DemographicDao.class);
        when(demographicDao.findForUpdate(1)).thenReturn(new Demographic());

        var transactions = createAndRegisterMock(org.springframework.transaction.PlatformTransactionManager.class);
        when(transactions.getTransaction(any())).thenReturn(new org.springframework.transaction.support.SimpleTransactionStatus());
        registerMock(SecurityInfoManager.class, securityInfoManager);
        registerMock(ConsultationManager.class, consultationManager);
        registerMock(DocumentAttachmentManager.class, documentAttachmentManager);
        registerMock(FaxManager.class, mock(FaxManager.class));
        registerMock(DigitalSignatureManager.class, digitalSignatureManager);
        registerMock(ConsultationSignatureService.class, consultationSignatureService);
        registerMock(ConsultationRequestDao.class, consultationRequestDao);
        registerMock(ConsultationRequestExtDao.class, mock(ConsultationRequestExtDao.class));
        createAndRegisterMock(io.github.carlos_emr.carlos.commn.dao.ConsultDocsDao.class);
        ProfessionalSpecialistDao specialists = mock(ProfessionalSpecialistDao.class);
        ProfessionalSpecialist activeConsultant = new ProfessionalSpecialist();
        ReflectionTestUtils.setField(activeConsultant, "id", 7);
        when(specialists.find((Object) 7)).thenReturn(activeConsultant);
        registerMock(ProfessionalSpecialistDao.class, specialists);
        registerMock(DemographicManager.class, demographicManager);

        loggedInInfoMock = mockStatic(LoggedInInfo.class);
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(loggedInInfo);

        when(loggedInInfo.getLoggedInProviderNo()).thenReturn("999998");
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_fax", SecurityInfoManager.WRITE, null)).thenReturn(true);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_fax", SecurityInfoManager.READ, null)).thenReturn(true);
        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_con"), eq("w"), eq("1")))
                .thenReturn(true);
        when(securityInfoManager.isAllowedAccessToPatientRecord(any(LoggedInInfo.class), eq(1))).thenReturn(true);
        when(consultationSignatureService.resolveManualSignatureRequestId("", "sig-request"))
                .thenReturn("sig-request");
        when(consultationSignatureService.resolveSignatureProviderNo("999998", "999998", "999998"))
                .thenReturn("999998");
        when(demographicManager.getDemographicFormattedName(loggedInInfo, 1)).thenReturn("Patient, Test");

        pdfPath = Files.createTempFile("consult-preview", ".pdf");
        when(documentAttachmentManager.renderConsultationFormWithAttachments(request, response)).thenReturn(pdfPath);
        when(documentAttachmentManager.convertPDFToBase64(pdfPath)).thenReturn(PDF_BASE64);
        openEditForm(consultationRequest(1));

        action = newController(EctConsultationFormRequestController.class);
        form.setSubmission("And Print Preview");
        form.setRequestId("9");
        form.setDemographicNo("1");
        form.setProviderNo("999998");
        form.setAppointmentHour("");
        form.setAppointmentPm("");
        form.setSignatureImg("");

        request.addParameter("newSignature", "false");
        request.addParameter("newSignatureImg", "sig-request");
        request.addParameter("signatureProviderNo", "999998");
    }

    @AfterEach
    void tearDown() throws Exception {
        if (loggedInInfoMock != null) {
            loggedInInfoMock.close();
        }
        if (mocks != null) {
            mocks.close();
        }
        if (pdfPath != null) {
            Files.deleteIfExists(pdfPath);
        }
    }

    @Test
    @DisplayName("persists a captured manual signature before direct print preview")
    void shouldPersistManualSignature_beforeDirectPrintPreview() throws Exception {
        var current = consultationRequest(1);
        openEditForm(current);
        form.setSignatureImg("9999981000");
        request.setParameter("newSignature", "true");
        request.setParameter("newSignatureImg", "9999981000");
        when(consultationSignatureService.resolveManualSignatureRequestId("9999981000", "9999981000"))
                .thenReturn("9999981000");
        when(consultationSignatureService.saveManualSignatureForPreview(
                loggedInInfo, 9, 1, "9999981000", "9999981000", "999998"))
                .thenAnswer(call -> {
                    current.setSignatureImg("77");
                    return new ConsultationPreviewSignatureOutcome(ConsultationPreviewSignatureOutcome.Status.SAVED, "77");
                });

        String result = action.execute(request, response, form, PageRequests.noProblems(), messages);

        assertThat(result).isEqualTo(PageSupport.NONE);
        assertThat(response.getHeader("X-Consultation-Version"))
                .isEqualTo(ConsultationEditVersion.of(current, List.of(), List.of()))
                .isNotEqualTo(request.getParameter(ConsultationEditVersion.PARAMETER));
        assertThat(response.getContentType()).isEqualTo("application/json;charset=UTF-8");
        assertThat(response.getContentAsString()).contains("\"consultPDF\":\"" + PDF_BASE64 + "\"");
        assertThat(response.getContentAsString()).contains("\"errorMessage\":null");
        assertThat(response.getContentAsString()).contains("\"warningMessage\":null");
        assertThat(response.getContentAsString()).contains("\"signatureImg\":\"77\"");
        var order = org.mockito.Mockito.inOrder(demographicDao, consultationRequestDao, consultationSignatureService);
        order.verify(demographicDao).findForUpdate(1);
        order.verify(consultationRequestDao).lockForEdit(9);
        order.verify(consultationSignatureService).saveManualSignatureForPreview(
                loggedInInfo, 9, 1, "9999981000", "9999981000", "999998");
        verify(documentAttachmentManager).renderConsultationFormWithAttachments(request, response);
    }

    @ParameterizedTest
    @ValueSource(strings = {"missing", "stale", "duplicate", "missing-patient"})
    void unverifiedPrintPreviewCannotReplaceTheCurrentConsultationSignature(String version) throws Exception {
        var current = consultationRequest(1);
        openEditForm(current);
        if ("missing".equals(version)) request.removeParameter(ConsultationEditVersion.PARAMETER);
        if ("duplicate".equals(version)) request.addParameter(ConsultationEditVersion.PARAMETER, "second");
        if ("stale".equals(version)) current.setSignatureImg("newer-signature");
        if ("missing-patient".equals(version)) when(demographicDao.findForUpdate(1)).thenReturn(null);
        request.setParameter("newSignature", "true");
        action.execute(request, response, form, PageRequests.noProblems(), messages);
        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(new ObjectMapper().readTree(response.getContentAsString()).path("errorMessage").asText())
                .contains("consultation has changed");
        verify(consultationSignatureService, never()).saveManualSignatureForPreview(any(), anyInt(), anyInt(), any(), any(), any());
        verify(documentAttachmentManager, never()).renderConsultationFormWithAttachments(any(), any());
    }

    @Test
    @DisplayName("returns the base64 PDF JSON without creating a duplicate signature for direct print preview")
    void shouldReturnJsonPdfWithoutDuplicateSignature_forDirectPrintPreview() throws Exception {
        request.removeParameter(ConsultationEditVersion.PARAMETER);
        form.setSignatureImg("123");
        request.setParameter("newSignature", "false");

        String result = action.execute(request, response, form, PageRequests.noProblems(), messages);

        assertThat(result).isEqualTo(PageSupport.NONE);
        assertThat(response.getContentType()).isEqualTo("application/json;charset=UTF-8");
        assertThat(response.getContentAsString()).contains("\"consultPDF\":\"" + PDF_BASE64 + "\"");
        assertThat(response.getContentAsString()).contains("\"errorMessage\":null");
        assertThat(response.getContentAsString()).contains("\"warningMessage\":null");
        assertThat(response.getContentAsString()).contains("\"signatureImg\":null");
        verify(digitalSignatureManager, never()).processAndSaveDigitalSignature(any(), any(), any(), any());
        verify(consultationRequestDao, never()).merge(any());
    }

    @Test
    @DisplayName("warns but still returns unsigned PDF JSON when a submitted manual signature cannot be persisted")
    void shouldWarnButReturnPdf_whenManualSignatureCannotBePersistedForDirectPrintPreview() throws Exception {
        form.setSignatureImg("9999981000");
        request.setParameter("newSignature", "true");
        request.setParameter("newSignatureImg", "9999981000");
        when(consultationSignatureService.resolveManualSignatureRequestId("9999981000", "9999981000"))
                .thenReturn("9999981000");
        when(consultationSignatureService.saveManualSignatureForPreview(
                loggedInInfo, 9, 1, "9999981000", "9999981000", "999998"))
                .thenReturn(new ConsultationPreviewSignatureOutcome(ConsultationPreviewSignatureOutcome.Status.PERSIST_FAILED, ""));

        String result = action.execute(request, response, form, PageRequests.noProblems(), messages);

        assertThat(result).isEqualTo(PageSupport.NONE);
        assertThat(response.getContentAsString()).contains("\"consultPDF\":\"" + PDF_BASE64 + "\"");
        assertThat(response.getContentAsString()).contains("The captured signature could not be saved and will not appear on the PDF.");
        assertThat(response.getContentAsString()).contains("\"signatureImg\":null");
        assertThat(request.getAttribute(ConsultationSignatureService.SUPPRESS_SIGNATURE_ATTRIBUTE)).isEqualTo(Boolean.TRUE);
        verify(consultationRequestDao, never()).merge(any());
        verify(documentAttachmentManager).renderConsultationFormWithAttachments(request, response);
    }

    @Test
    @DisplayName("warns but returns unsigned PDF JSON when preview signature persistence throws")
    void shouldReturnUnsignedPdfWithWarning_whenManualSignaturePersistenceThrowsForDirectPrintPreview() throws Exception {
        form.setSignatureImg("9999981000");
        request.setParameter("newSignature", "true");
        request.setParameter("newSignatureImg", "9999981000");
        when(consultationSignatureService.resolveManualSignatureRequestId("9999981000", "9999981000"))
                .thenReturn("9999981000");
        when(consultationSignatureService.saveManualSignatureForPreview(
                loggedInInfo, 9, 1, "9999981000", "9999981000", "999998"))
                .thenThrow(new DataIntegrityViolationException("database commit failed"));

        String result = action.execute(request, response, form, PageRequests.noProblems(), messages);

        assertThat(result).isEqualTo(PageSupport.NONE);
        assertThat(response.getContentAsString()).contains("\"consultPDF\":\"" + PDF_BASE64 + "\"");
        assertThat(response.getContentAsString()).contains("The captured signature could not be saved and will not appear on the PDF.");
        assertThat(request.getAttribute(ConsultationSignatureService.SUPPRESS_SIGNATURE_ATTRIBUTE)).isEqualTo(Boolean.TRUE);
        verify(documentAttachmentManager).renderConsultationFormWithAttachments(request, response);
    }

    /**
     * Issue #4693: the packet names the attached labs it cannot include on a page of its own; the
     * clinician who pressed Print is told in the same reply that brings the PDF.
     */
    @Test
    @DisplayName("should warn in the preview reply about attached labs the PDF could not include")
    void shouldWarnAboutLabsNotIncluded_forDirectPrintPreview() throws Exception {
        form.setSignatureImg("123");
        when(documentAttachmentManager.renderConsultationFormWithAttachments(request, response)).thenAnswer(invocation -> {
            request.setAttribute(ConsultationLabsNotIncluded.REQUEST_ATTRIBUTE,
                    List.of("MDS lab result: Hem/Chem/Other, 2024-03-05 10:22:00"));
            return pdfPath;
        });

        String result = action.execute(request, response, form, PageRequests.noProblems(), messages);

        assertThat(result).isEqualTo(PageSupport.NONE);
        JsonNode json = new ObjectMapper().readTree(response.getContentAsString());
        assertThat(json.get("consultPDF").asText()).isEqualTo(PDF_BASE64);
        assertThat(json.get("warningMessage").asText())
                .startsWith("The PDF was created, but these attached lab results could not be included in it:")
                .contains("\n- MDS lab result: Hem/Chem/Other, 2024-03-05 10:22:00\n");
    }

    @Test
    @DisplayName("should keep the signature warning when the preview also leaves out labs")
    void shouldKeepSignatureWarning_whenPreviewAlsoLeavesOutLabs() throws Exception {
        form.setSignatureImg("9999981000");
        request.setParameter("newSignature", "true");
        request.setParameter("newSignatureImg", "9999981000");
        when(consultationSignatureService.resolveManualSignatureRequestId("9999981000", "9999981000"))
                .thenReturn("9999981000");
        when(consultationSignatureService.saveManualSignatureForPreview(
                loggedInInfo, 9, 1, "9999981000", "9999981000", "999998"))
                .thenReturn(new ConsultationPreviewSignatureOutcome(ConsultationPreviewSignatureOutcome.Status.PERSIST_FAILED, ""));
        when(documentAttachmentManager.renderConsultationFormWithAttachments(request, response)).thenAnswer(invocation -> {
            request.setAttribute(ConsultationLabsNotIncluded.REQUEST_ATTRIBUTE, List.of("Lab result (source not confirmed)"));
            return pdfPath;
        });

        action.execute(request, response, form, PageRequests.noProblems(), messages);

        String warning = new ObjectMapper().readTree(response.getContentAsString()).get("warningMessage").asText();
        assertThat(warning).contains("The captured signature could not be saved and will not appear on the PDF.");
        assertThat(warning).contains("- Lab result (source not confirmed)");
    }

    @Test
    @DisplayName("returns an error without rendering when direct print preview targets a missing consultation")
    void shouldReturnErrorWithoutRendering_whenDirectPrintPreviewTargetMissing() throws Exception {
        when(consultationRequestDao.find(9)).thenReturn(null);
        form.setSignatureImg("9999981000");
        request.setParameter("newSignature", "true");
        request.setParameter("newSignatureImg", "9999981000");

        String result = action.execute(request, response, form, PageRequests.noProblems(), messages);

        assertThat(result).isEqualTo(PageSupport.NONE);
        assertThat(response.getContentAsString()).contains("Consultation request unavailable.");
        verify(consultationSignatureService, never()).saveManualSignatureForPreview(any(), anyInt(), anyInt(), any(), any(), any());
        verify(documentAttachmentManager, never()).renderConsultationFormWithAttachments(any(), any());
    }

    @Test
    @DisplayName("returns an error without rendering when direct print preview demographic does not match the consultation")
    void shouldReturnErrorWithoutRendering_whenDirectPrintPreviewDemographicMismatches() throws Exception {
        when(consultationRequestDao.find(9)).thenReturn(consultationRequest(2));
        form.setSignatureImg("9999981000");
        request.setParameter("newSignature", "true");
        request.setParameter("newSignatureImg", "9999981000");

        String result = action.execute(request, response, form, PageRequests.noProblems(), messages);

        assertThat(result).isEqualTo(PageSupport.NONE);
        assertThat(response.getContentAsString()).contains("Consultation request unavailable.");
        verify(consultationSignatureService, never()).saveManualSignatureForPreview(any(), anyInt(), anyInt(), any(), any(), any());
        verify(documentAttachmentManager, never()).renderConsultationFormWithAttachments(any(), any());
    }

    @Test
    @DisplayName("returns an indistinguishable preview error before lookup when consult write is missing")
    void shouldReturnUnavailablePreviewError_withoutLookupWhenConsultWriteMissing() throws Exception {
        form.setDemographicNo("2");
        form.setSignatureImg("9999981000");
        request.setParameter("newSignature", "true");
        request.setParameter("newSignatureImg", "9999981000");

        String result = action.execute(request, response, form, PageRequests.noProblems(), messages);

        assertThat(result).isEqualTo(PageSupport.NONE);
        assertThat(response.getContentAsString()).contains("Consultation request unavailable.");
        verify(securityInfoManager).hasPrivilege(loggedInInfo, "_con", "w", "2");
        verify(consultationRequestDao, never()).find(9);
        verify(consultationSignatureService, never()).saveManualSignatureForPreview(any(), anyInt(), anyInt(), any(), any(), any());
        verify(documentAttachmentManager, never()).renderConsultationFormWithAttachments(any(), any());
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {false, true})
    @DisplayName("keeps print preview errors generic when rendering fails")
    void shouldReturnGenericErrorMessage_whenDirectPrintPreviewFails(boolean checkedFailure) throws Exception {
        Exception failure = checkedFailure
                ? new io.github.carlos_emr.carlos.utility.PDFGenerationException("PRIVATE_RENDER_MESSAGE", new IllegalStateException("PRIVATE_RENDER_CAUSE"))
                : new RuntimeException("PRIVATE_RENDER_MESSAGE", new IllegalStateException("PRIVATE_RENDER_CAUSE"));
        when(documentAttachmentManager.renderConsultationFormWithAttachments(request, response))
                .thenThrow(failure);

        String result;
        try (var capture = io.github.carlos_emr.carlos.test.logging.LogCapture.forLogger(EctConsultationFormRequestController.class)) {
            result = action.execute(request, response, form, PageRequests.noProblems(), messages);
            assertThat(capture.messages()).anyMatch(message -> message.contains(failure.getClass().getSimpleName()));
            assertThat(capture.messages().toString()).doesNotContain("PRIVATE_RENDER_MESSAGE", "PRIVATE_RENDER_CAUSE");
            assertThat(capture.events()).allMatch(event -> event.getThrown() == null);
        }

        assertThat(result).isEqualTo(PageSupport.NONE);
        assertThat(response.getContentType()).isEqualTo("application/json;charset=UTF-8");
        assertThat(response.getContentAsString())
                .contains("A print preview of this consultation could not be generated. Please try again or contact support.")
                .doesNotContain("PRIVATE_RENDER_MESSAGE", "PRIVATE_RENDER_CAUSE");
    }

    @Test
    @DisplayName("names the attached image that no print or fax can show")
    void shouldNameTheDocumentAndItsFormat_whenAnAttachedImageIsJpeg2000(@org.junit.jupiter.api.io.TempDir java.nio.file.Path docDir)
            throws Exception {
        java.nio.file.Path scan = java.nio.file.Files.write(docDir.resolve("scan.jp2"),
                java.util.HexFormat.of().parseHex("0000000C6A5020200D0A870A"));
        String previous = io.github.carlos_emr.CarlosProperties.getInstance().getProperty("DOCUMENT_DIR", "");
        io.github.carlos_emr.CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", docDir.toString());
        Throwable refused;
        try {
            refused = org.assertj.core.api.Assertions.catchThrowable(() ->
                    new ImagePDFCreator(scan.toString(), "FAKE old scan", new java.io.ByteArrayOutputStream()).printPdf());
        } finally {
            io.github.carlos_emr.CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", previous);
        }
        when(documentAttachmentManager.renderConsultationFormWithAttachments(request, response)).thenThrow(
                new io.github.carlos_emr.carlos.utility.PDFGenerationException("PRIVATE_RENDER_MESSAGE", refused));

        assertThat(action.execute(request, response, form, PageRequests.noProblems(), messages)).isEqualTo(PageSupport.NONE);
        assertThat(response.getContentAsString()).contains("FAKE old scan", "JPEG 2000").doesNotContain("PRIVATE_RENDER_MESSAGE");
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {false, true})
    @DisplayName("should bound consultation JSON and fallback response diagnostics")
    void shouldKeepResponseDiagnosticsPrivate_whenWritingFails(boolean fallbackFails) throws Exception {
        var failedResponse = mock(HttpServletResponse.class);
        when(failedResponse.getWriter()).thenThrow(new java.io.IOException("PRIVATE_RESPONSE_MESSAGE",
                new IllegalStateException("PRIVATE_RESPONSE_CAUSE")));
        if (fallbackFails) org.mockito.Mockito.doThrow(new java.io.IOException("PRIVATE_FALLBACK_MESSAGE",
                new IllegalStateException("PRIVATE_FALLBACK_CAUSE"))).when(failedResponse).sendError(500);
        try (var logs = io.github.carlos_emr.carlos.test.logging.LogCapture.forLogger(EctConsultationFormRequestController.class)) {
            org.springframework.test.util.ReflectionTestUtils.invokeMethod(action, "generatePDFResponse", request, failedResponse);
            verify(failedResponse).sendError(500);
            assertThat(logs.messages()).hasSize(fallbackFails ? 2 : 1);
            assertThat(logs.messages().toString()).contains("IOException").doesNotContain("PRIVATE_");
            assertThat(logs.events()).allMatch(event -> event.getThrown() == null);
        }
    }

    @Test
    @DisplayName("reuses the stored signature id when a manual re-sign produces no new signature on update")
    void shouldReuseStoredSignatureId_whenManualReSignReturnsNullOnUpdate() throws Exception {
        ConsultationRequest existing = consultationRequest(1, "123"); // pre-existing DB-stored signature id
        openEditForm(existing);

        form.setSubmission("Update");
        form.setRequestId("9");
        form.setService("1");
        form.setSpecialist("7");
        form.setSignatureImg("123"); // submitted form value — now untrusted for fallback
        request.setParameter("newSignature", "true");

        when(consultationSignatureService.resolveManualSignatureRequestId("123", "sig-request"))
                .thenReturn("sig-request");
        when(digitalSignatureManager.processAndSaveDigitalSignature(
                loggedInInfo, "sig-request", 1, ModuleType.CONSULTATION))
                .thenReturn(null);

        action.execute(request, response, form, PageRequests.noProblems(), messages);

        assertThat(existing.getSignatureImg()).isEqualTo("123");
        verify(consultationRequestDao).merge(existing);
        verify(consultationSignatureService, never()).saveConsultationStamp(any(), any(), any());
    }

    @Test
    @DisplayName("returns input without archiving when the consultation update request id is malformed")
    void shouldReturnInput_withoutArchivingWhenUpdateRequestIdIsMalformed() throws Exception {
        form.setSubmission("Update");
        form.setRequestId("../9");
        form.setDemographicNo("1");
        form.setService("1");
        form.setSpecialist("7");

        String result = action.execute(request, response, form, PageRequests.noProblems(), messages);

        assertThat(result).isEqualTo(PageSupport.INPUT);
        verify(consultationManager, never()).archiveConsultationRequest(any(Integer.class));
        verifyNoInteractions(consultationRequestDao);
    }

    @Test
    @DisplayName("returns input without archiving when the consultation update target no longer exists")
    void shouldReturnInput_whenConsultationUpdateTargetIsMissing() throws Exception {
        when(consultationRequestDao.find(9)).thenReturn(null);

        form.setSubmission("Update");
        form.setRequestId("9");
        form.setDemographicNo("1");
        form.setService("1");
        form.setSpecialist("7");

        String result = action.execute(request, response, form, PageRequests.noProblems(), messages);

        assertThat(result).isEqualTo(PageSupport.INPUT);
        assertThat(messages.errors()).containsExactly("Consultation request unavailable");
        // The input result forwards to ViewRequest, so the form's alert reads this attribute; the
        // action errors do not survive the forward.
        assertThat(request.getAttribute("errorMessage")).isEqualTo("Consultation request unavailable");
        verify(consultationManager, never()).archiveConsultationRequest(9);
        verify(consultationRequestDao).find(9);
        verify(consultationRequestDao, never()).merge(any());
    }

    @Test
    @DisplayName("returns input without archiving when the stored demographic does not match the submitted patient")
    void shouldReturnInput_beforeArchivingWhenStoredDemographicMismatches() throws Exception {
        when(consultationRequestDao.find(9)).thenReturn(consultationRequest(2));

        form.setSubmission("Update");
        form.setRequestId("9");
        form.setDemographicNo("1");
        form.setService("1");
        form.setSpecialist("7");

        String result = action.execute(request, response, form, PageRequests.noProblems(), messages);

        assertThat(result).isEqualTo(PageSupport.INPUT);
        assertThat(messages.errors()).containsExactly("Consultation request unavailable");
        verify(consultationManager, never()).archiveConsultationRequest(any(Integer.class));
        verify(consultationRequestDao, never()).merge(any());
    }

    @Test
    @DisplayName("denies update before lookup when scoped consult write is missing for the submitted patient")
    void shouldDenyUpdate_beforeLookupWhenSubmittedPatientWritePrivilegeMissing() {
        form.setSubmission("Update");
        form.setRequestId("9");
        form.setDemographicNo("2");
        form.setService("1");
        form.setSpecialist("7");

        assertThatThrownBy(() -> action.execute(request, response, form, PageRequests.noProblems(), messages))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("missing required sec object (_con)");

        verify(securityInfoManager).hasPrivilege(loggedInInfo, "_con", "w", "2");
        verify(consultationRequestDao, never()).find(9);
        verify(consultationManager, never()).archiveConsultationRequest(any(Integer.class));
        verify(consultationRequestDao, never()).merge(any());
    }

    @Test
    @DisplayName("denies standalone fax before lookup when consult write is missing")
    void shouldDenyStandaloneFax_beforeLookupWhenSubmittedPatientWritePrivilegeMissing() {
        form.setSubmission("And Fax");
        form.setRequestId("9");
        form.setDemographicNo("2");

        assertThatThrownBy(() -> action.execute(request, response, form, PageRequests.noProblems(), messages))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("missing required sec object (_con)");

        verify(securityInfoManager).hasPrivilege(loggedInInfo, "_con", "w", "2");
        verify(consultationRequestDao, never()).find(9);
        verifyNoInteractions(documentAttachmentManager);
    }

    @Test
    void shouldDenySubmitAndFax_beforeAnySaveWhenFeatureIsDisabled() {
        form.setSubmission("Submit And Fax");
        CarlosProperties properties = mock(CarlosProperties.class);
        when(properties.isConsultationFaxEnabled()).thenReturn(false);
        try (MockedStatic<CarlosProperties> propertiesMock = mockStatic(CarlosProperties.class)) {
            propertiesMock.when(CarlosProperties::getInstance).thenReturn(properties);
            assertThatThrownBy(() -> action.execute(request, response, form, PageRequests.noProblems(), messages)).isInstanceOf(SecurityException.class)
                    .hasMessage("consultation fax is disabled");
            verify(properties).isConsultationFaxEnabled();
            verifyNoInteractions(consultationRequestDao, documentAttachmentManager, consultationManager);
        }
    }

    @Test
    void shouldDenySubmitAndFax_beforeAnySaveWhenFaxWriteMissing() {
        form.setSubmission("Submit And Fax");
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_fax", SecurityInfoManager.WRITE, null)).thenReturn(false);
        assertThatThrownBy(() -> action.execute(request, response, form, PageRequests.noProblems(), messages)).isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_fax)");
        verifyNoInteractions(consultationManager, consultationRequestDao, documentAttachmentManager,
                consultationSignatureService, demographicManager, digitalSignatureManager);
    }

    @Test
    void shouldDenyUpdateAndFax_beforeArchiveWhenFaxAccountReadMissing() {
        form.setSubmission("Update And Fax");
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_fax", SecurityInfoManager.READ, null)).thenReturn(false);
        assertThatThrownBy(() -> action.execute(request, response, form, PageRequests.noProblems(), messages)).isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_fax)");
        verifyNoInteractions(consultationManager, consultationRequestDao, documentAttachmentManager,
                consultationSignatureService, demographicManager, digitalSignatureManager);
    }

    @Test
    @DisplayName("saves a stamp for the selected signature provider when an update has no stored signature")
    void shouldSaveStampForSelectedProvider_whenUpdateHasNoStoredSignature() throws Exception {
        ConsultationRequest existing = consultationRequest(1);
        openEditForm(existing);

        DigitalSignature savedStamp = mock(DigitalSignature.class);
        when(savedStamp.getId()).thenReturn(55);

        form.setSubmission("Update");
        form.setRequestId("9");
        form.setService("1");
        form.setSpecialist("7");
        form.setSignatureImg("");
        request.setParameter("newSignature", "false");

        when(consultationSignatureService.saveConsultationStamp(loggedInInfo, "999998", 1))
                .thenReturn(new ConsultationStampOutcome(ConsultationStampOutcome.Status.SAVED, savedStamp));

        action.execute(request, response, form, PageRequests.noProblems(), messages);

        assertThat(existing.getSignatureImg()).isEqualTo("55");
        verify(consultationSignatureService).saveConsultationStamp(loggedInInfo, "999998", 1);
        verify(consultationRequestDao).merge(existing);
    }

    @ParameterizedTest
    @ValueSource(strings = {"Submit", "Update"})
    void shouldLockPatientBeforeParentAndLinks_whenSavingConsultationWithAttachments(String submission) throws Exception {
        if ("Submit".equals(submission)) capturePersistedConsultationRequest();
        form.setSubmission(submission);
        form.setService("1");
        form.setSpecialist("7");
        when(consultationSignatureService.saveConsultationStamp(loggedInInfo, "999998", 1))
                .thenReturn(new ConsultationStampOutcome(ConsultationStampOutcome.Status.SIGNATURES_DISABLED, null));
        form.setDocNo(new String[]{"10"});
        form.seteFormNo(new String[]{"11"});

        action.execute(request, response, form, PageRequests.noProblems(), messages);

        var transactions = io.github.carlos_emr.carlos.utility.SpringUtils.getBean(org.springframework.transaction.PlatformTransactionManager.class);
        var order = org.mockito.Mockito.inOrder(transactions, demographicDao, consultationRequestDao,
                consultationManager, documentAttachmentManager);
        order.verify(transactions).getTransaction(any());
        order.verify(demographicDao).findForUpdate(1);
        if ("Submit".equals(submission)) {
            order.verify(consultationRequestDao).persist(any());
        } else {
            order.verify(consultationRequestDao).lockForEdit(9);
            order.verify(consultationManager).archiveConsultationRequest(9);
            order.verify(consultationRequestDao).merge(any());
        }
        order.verify(documentAttachmentManager).attachToConsult(eq(loggedInInfo), eq(DocumentType.DOC), any(), any(), any(), eq(1));
        order.verify(documentAttachmentManager).attachToConsult(eq(loggedInInfo), eq(DocumentType.EFORM), any(), any(), any(), eq(1));
        order.verify(transactions).commit(any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"Submit", "Update"})
    void shouldRollBackBeforeParentOrLinks_whenConsultationPatientDisappears(String submission) throws Exception {
        when(demographicDao.findForUpdate(1)).thenReturn(null);
        form.setSubmission(submission);
        form.setService("1");
        form.setSpecialist("7");
        when(consultationSignatureService.saveConsultationStamp(loggedInInfo, "999998", 1))
                .thenReturn(new ConsultationStampOutcome(ConsultationStampOutcome.Status.SIGNATURES_DISABLED, null));

        action.execute(request, response, form, PageRequests.noProblems(), messages);

        assertThat(response.getStatus()).isEqualTo(400);
        verify(consultationRequestDao, never()).persist(any());
        verify(consultationRequestDao, never()).lockForEdit(any());
        verify(consultationManager, never()).archiveConsultationRequest(anyInt());
        verify(consultationRequestDao, never()).merge(any());
        verify(documentAttachmentManager, never()).attachToConsult(any(), any(), any(), any(), any(), any());
        var transactions = io.github.carlos_emr.carlos.utility.SpringUtils.getBean(org.springframework.transaction.PlatformTransactionManager.class);
        verify(transactions).rollback(any());
        verify(transactions, never()).commit(any());
    }

    @Test
    void shouldRollBackConsultationSave_whenAttachmentSelectionFails() throws Exception {
        capturePersistedConsultationRequest();
        form.setSubmission("Submit");
        form.setService("1");
        form.setSpecialist("7");
        request.setParameter("newSignature", "true");
        org.mockito.Mockito.doThrow(new IllegalArgumentException("ambiguous lab source"))
                .when(documentAttachmentManager).attachToConsult(eq(loggedInInfo),
                        eq(io.github.carlos_emr.carlos.commn.model.enumerator.DocumentType.LAB), any(), any(), any(), any());

        assertThat(action.execute(request, response, form, PageRequests.noProblems(), messages)).isEqualTo(PageSupport.NONE);

        assertThat(response.getStatus()).isEqualTo(400);
        var transactions = io.github.carlos_emr.carlos.utility.SpringUtils.getBean(org.springframework.transaction.PlatformTransactionManager.class);
        verify(transactions).rollback(any());
        verify(transactions, never()).commit(any());
        assertThat(response.getRedirectedUrl()).isNull();
    }

    /**
     * Pins the intended create/update asymmetry: unlike the update branch, a new consultation has no
     * stored-id fallback, so a manual re-sign that yields no DigitalSignature persists a null signatureImg
     * (and never falls back to a stamp).
     */
    @Test
    @DisplayName("persists a null signature without a stored-id fallback when a manual sign yields nothing on create")
    void shouldPersistNullSignature_whenManualSignYieldsNothingOnCreate() throws Exception {
        ConsultationRequest[] persisted = capturePersistedConsultationRequest();

        form.setSubmission("Submit");
        form.setService("1");
        form.setSpecialist("7");
        form.setSignatureImg("123");
        request.setParameter("newSignature", "true");

        when(consultationSignatureService.resolveManualSignatureRequestId("123", "sig-request"))
                .thenReturn("sig-request");
        when(digitalSignatureManager.processAndSaveDigitalSignature(
                loggedInInfo, "sig-request", 1, ModuleType.CONSULTATION))
                .thenReturn(null);

        action.execute(request, response, form, PageRequests.noProblems(), messages);

        assertThat(persisted[0]).isNotNull();
        assertThat(persisted[0].getSignatureImg()).isNull();
        verify(consultationSignatureService, never()).saveConsultationStamp(any(), any(), any());
    }

    /**
     * Regression for #2241. Both {@code serviceId} and {@code specId} are nullable columns, so a
     * blank field is a legitimate "not chosen" value. Parsing them eagerly threw out of the action
     * into an error mapping that logged nothing, so the
     * clinician's referral was discarded with only a blank page to show for it.
     *
     * <p>Every other create test in this class supplies both fields, which is exactly why the
     * defect survived: the unfilled form was never exercised.</p>
     */
    @Test
    @DisplayName("persists a null serviceId instead of throwing when the service is blank on create")
    void shouldPersistNullServiceId_whenServiceIsBlankOnCreate() throws Exception {
        ConsultationRequest[] persisted = capturePersistedConsultationRequest();

        form.setSubmission("Submit");
        form.setService("");
        form.setSpecialist("7");

        when(consultationSignatureService.saveConsultationStamp(loggedInInfo, "999998", 1))
                .thenReturn(new ConsultationStampOutcome(ConsultationStampOutcome.Status.SIGNATURES_DISABLED, null));

        action.execute(request, response, form, PageRequests.noProblems(), messages);

        assertThat(persisted[0]).isNotNull();
        assertThat(persisted[0].getServiceId()).isNull();
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "0", "-1", "abc", "2147483648", "999999"})
    void shouldRejectConsultant_beforeAnyCreateSideEffect(String specialist) throws Exception {
        form.setSubmission("Submit");
        form.setService("1");
        form.setSpecialist(specialist);
        form.setReasonForConsultation("Entered referral reason");
        form.setClinicalInformation("Entered clinical information");
        form.setAppointmentNotes("Entered appointment notes");

        assertThat(action.execute(request, response, form, PageRequests.noProblems(), messages)).isEqualTo(PageSupport.INPUT);

        assertThat(request.getAttribute("demographicId")).isEqualTo("1");
        assertThat(request.getAttribute("errorMessage")).asString().contains("active consultant");
        assertThat(((java.util.Map<?, ?>) request.getAttribute("consultationSubmittedValues")).get("reasonForConsultation"))
                .isEqualTo("Entered referral reason");
        verify(consultationRequestDao, never()).persist(any());
        verifyNoInteractions(consultationManager, digitalSignatureManager);
        verify(consultationSignatureService, never()).saveConsultationStamp(any(), any(), anyInt());
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"0", "-1", "abc", "2147483648", "999999"})
    void shouldRejectConsultant_beforeArchivingOrMutatingExistingRequest(String specialist) throws Exception {
        ConsultationRequest stored = consultationRequest(1);
        ProfessionalSpecialist original = new ProfessionalSpecialist();
        stored.setProfessionalSpecialist(original);
        stored.setReasonForReferral("Original reason");
        when(consultationRequestDao.find(9)).thenReturn(stored);
        form.setSubmission("Update");
        form.setSpecialist(specialist);
        form.setReasonForConsultation("Unsaved reason");

        assertThat(action.execute(request, response, form, PageRequests.noProblems(), messages)).isEqualTo(PageSupport.INPUT);

        assertThat(stored.getProfessionalSpecialist()).isSameAs(original);
        assertThat(stored.getReasonForReferral()).isEqualTo("Original reason");
        assertThat(request.getAttribute("reqId")).isEqualTo("9");
        verify(consultationRequestDao, never()).merge(any());
        verifyNoInteractions(consultationManager, digitalSignatureManager);
    }

    @Test
    void shouldRejectInactiveConsultant_beforeSaving() throws Exception {
        ProfessionalSpecialist inactive = new ProfessionalSpecialist();
        ReflectionTestUtils.setField(inactive, "id", 8);
        inactive.setDeleted(true);
        ProfessionalSpecialistDao specialists = mock(ProfessionalSpecialistDao.class);
        when(specialists.find((Object) 8)).thenReturn(inactive);
        registerMock(ProfessionalSpecialistDao.class, specialists);
        form.setSubmission("Submit");
        form.setSpecialist("8");

        assertThat(action.execute(request, response, form, PageRequests.noProblems(), messages)).isEqualTo(PageSupport.INPUT);
        verify(consultationRequestDao, never()).persist(any());
        verifyNoInteractions(consultationManager, digitalSignatureManager);
    }

    /**
     * Regression for #2241. The blank-service parse existed on the update branch too, so clearing
     * the service on an existing consultation discarded the edit the same way.
     */
    @Test
    @DisplayName("merges a null serviceId instead of throwing when the service is blank on update")
    void shouldMergeNullServiceId_whenServiceIsBlankOnUpdate() throws Exception {
        form.setSubmission("Update");
        form.setService("");
        form.setSpecialist("7");

        when(consultationSignatureService.saveConsultationStamp(loggedInInfo, "999998", 1))
                .thenReturn(new ConsultationStampOutcome(ConsultationStampOutcome.Status.SIGNATURES_DISABLED, null));

        action.execute(request, response, form, PageRequests.noProblems(), messages);

        ArgumentCaptor<ConsultationRequest> mergedConsultation =
                ArgumentCaptor.forClass(ConsultationRequest.class);
        verify(consultationRequestDao).merge(mergedConsultation.capture());
        assertThat(mergedConsultation.getValue().getServiceId()).isNull();
    }

    private void openEditForm(ConsultationRequest stored) {
        when(consultationRequestDao.find(9)).thenReturn(stored);
        when(consultationRequestDao.lockForEdit(9)).thenReturn(stored);
        request.setParameter(ConsultationEditVersion.PARAMETER, ConsultationEditVersion.of(stored, List.of(), List.of()));
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void currentFormPreservesUnrenderedExtensionsAndOnlyClearsAnExplicitlyUncheckedTitle(boolean titleShown) throws Exception {
        var current = updateWithStoredFollowUp();
        var responseStatus = storedExtension(1, "referralResponse", "Received");
        var appointment = storedExtension(2, "appNo", "123");
        var title = storedExtension(3, "letterheadTitle", "Dr");
        var changed = storedExtension(4, "custom", "before");
        var records = List.of(responseStatus, appointment, title, changed);
        var extras = io.github.carlos_emr.carlos.utility.SpringUtils.getBean(ConsultationRequestExtDao.class);
        when(extras.getConsultationRequestExts(9)).thenReturn(records);
        request.setParameter(ConsultationEditVersion.PARAMETER, ConsultationEditVersion.of(current, records, List.of()));
        request.setParameter("ext_appNo", "");
        request.setParameter("ext_custom", "after");
        if (titleShown) request.setParameter("letterheadTitleShown", "true");

        action.execute(request, response, form, PageRequests.noProblems(), messages);

        verify(consultationRequestDao).merge(current);
        verify(extras, never()).clear(9);
        verify(extras, never()).remove(responseStatus);
        verify(extras, never()).remove(appointment);
        verify(extras, titleShown ? org.mockito.Mockito.times(1) : never()).remove(title);
        verify(extras).merge(changed);
        assertThat(changed.getValue()).isEqualTo("after");
        assertThat(appointment.getValue()).isEqualTo("123");
        assertThat(responseStatus.getValue()).isEqualTo("Received");
    }

    private ConsultationRequestExt storedExtension(int id, String name, String value) {
        var extension = new ConsultationRequestExt();
        ReflectionTestUtils.setField(extension, "id", id);
        extension.setRequestId(9);
        extension.setKey(name);
        extension.setValue(value);
        return extension;
    }

    @ParameterizedTest
    @ValueSource(strings = {"status", "content", "extra", "attachment", "oldForm", "duplicate"})
    void refusesChangedOrUnverifiableFormBeforeArchiveOrSignatureAndKeepsEnteredText(String change) throws Exception {
        ConsultationRequest current = updateWithStoredFollowUp();
        form.setReasonForConsultation("Entered referral reason");
        form.setClinicalInformation("Unsaved clinical text");
        switch (change) {
            case "status" -> current.setStatus("4");
            case "content" -> current.setClinicalInfo("Newer clinician's text");
            case "extra" -> {
                var extra = new io.github.carlos_emr.carlos.commn.model.ConsultationRequestExt();
                ReflectionTestUtils.setField(extra, "id", 2);
                extra.setKey("response"); extra.setValue("Received");
                var extras = io.github.carlos_emr.carlos.utility.SpringUtils.getBean(ConsultationRequestExtDao.class);
                when(extras.getConsultationRequestExts(9)).thenReturn(List.of(extra));
            }
            case "attachment" -> {
                var attachment = new io.github.carlos_emr.carlos.commn.model.ConsultDocs();
                attachment.setId(2); attachment.setDocumentNo(44); attachment.setDocType("D");
                var docs = io.github.carlos_emr.carlos.utility.SpringUtils.getBean(io.github.carlos_emr.carlos.commn.dao.ConsultDocsDao.class);
                when(docs.findByRequestId(9)).thenReturn(List.of(attachment));
            }
            case "oldForm" -> request.removeParameter(ConsultationEditVersion.PARAMETER);
            case "duplicate" -> request.addParameter(ConsultationEditVersion.PARAMETER, "duplicate");
            default -> throw new AssertionError(change);
        }
        assertThat(action.execute(request, response, form, PageRequests.noProblems(), messages)).isEqualTo(PageSupport.INPUT);
        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
        assertThat(request.getAttribute("consultationEditConflict")).isEqualTo(true);
        assertThat(((java.util.Map<?, ?>) request.getAttribute("consultationSubmittedValues")).get("clinicalInformation"))
                .isEqualTo("Unsaved clinical text");
        assertThat(request.getAttribute("reqId")).isEqualTo("9");
        verify(consultationManager, never()).archiveConsultationRequest(anyInt());
        verify(consultationSignatureService, never()).saveConsultationStamp(any(), any(), any());
        verify(consultationRequestDao, never()).merge(any());
    }

    @Test
    void successfulUpdateAuditsTheSignedInEditorAndRejectsReplay() throws Exception {
        ConsultationRequest current = updateWithStoredFollowUp();
        form.setClinicalInformation("First editor's change");
        action.execute(request, response, form, PageRequests.noProblems(), messages);
        assertThat(current.getClinicalInfo()).isEqualTo("First editor's change");
        logActionMock.verify(() -> io.github.carlos_emr.carlos.log.LogAction.addLogStrict(loggedInInfo,
                "update", "consultationRequest", "9", "1", "Consultation edited"));
        response = new MockHttpServletResponse();
        form.setRequestId("9");
        form.setClinicalInformation("Second editor's stale draft");
        assertThat(action.execute(request, response, form, PageRequests.noProblems(), messages)).isEqualTo(PageSupport.INPUT);
        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(current.getClinicalInfo()).isEqualTo("First editor's change");
        verify(consultationManager).archiveConsultationRequest(9);
        verify(consultationRequestDao).merge(current);
    }

    /** Prepares an Update of request 9 whose stored Last Follow-up is 2026-11-04. */
    private ConsultationRequest updateWithStoredFollowUp() throws Exception {
        ConsultationRequest existing = consultationRequest(1);
        existing.setFollowUpDate(org.apache.commons.lang3.time.DateUtils.parseDateStrictly("2026-11-04", "yyyy-MM-dd"));
        openEditForm(existing);
        form.setSubmission("Update Consultation Request");
        form.setRequestId("9");
        form.setService("1");
        form.setSpecialist("7");
        when(consultationSignatureService.saveConsultationStamp(loggedInInfo, "999998", 1))
                .thenReturn(new ConsultationStampOutcome(ConsultationStampOutcome.Status.SIGNATURES_DISABLED, null));
        return existing;
    }

    /**
     * The form of a saved request posts no practitioner when it does not offer the list: the
     * editor has no fax rights, or the clinic switched faxing or the list off.
     */
    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = "  ")
    @DisplayName("keeps the stored referring practitioner when the update posts none")
    void shouldKeepReferringPractitioner_whenNoneIsPostedOnUpdate(String posted) throws Exception {
        ConsultationRequest existing = updateWithStoredFollowUp();
        existing.setProviderNo("900001");
        openEditForm(existing);
        form.setProviderNo(posted);
        form.setDocNo(new String[]{"44"});
        when(consultationSignatureService.resolveSignatureProviderNo(eq("999998"), any(), eq("999998"))).thenReturn("999998");

        action.execute(request, response, form, PageRequests.noProblems(), messages);

        verify(consultationRequestDao).merge(existing);
        assertThat(existing.getProviderNo()).isEqualTo("900001");
        // consultdocs.provider_no is NOT NULL and names who attached the record.
        verify(documentAttachmentManager).attachToConsult(loggedInInfo, DocumentType.DOC, new String[]{"44"},
                "999998", 9, 1);
    }

    @Test
    @DisplayName("stores the referring practitioner the editor picked from the list")
    void shouldReplaceReferringPractitioner_whenOneIsPostedOnUpdate() throws Exception {
        ConsultationRequest existing = updateWithStoredFollowUp();
        existing.setProviderNo("900001");
        openEditForm(existing);
        form.setProviderNo("900002");
        when(consultationSignatureService.resolveSignatureProviderNo("999998", "900002", "999998")).thenReturn("999998");

        action.execute(request, response, form, PageRequests.noProblems(), messages);

        verify(consultationRequestDao).merge(existing);
        assertThat(existing.getProviderNo()).isEqualTo("900002");
    }

    @ParameterizedTest
    @CsvSource({"true, 2026-03-04", "false, 2026-12-24"})
    @DisplayName("keeps the referral date on update when the clinic locks it")
    void shouldKeepTheReferralDate_onlyWhenItIsLocked(String locked, String expected) throws Exception {
        ConsultationRequest existing = updateWithStoredFollowUp();
        existing.setReferralDate(java.sql.Date.valueOf("2026-03-04"));
        openEditForm(existing);
        form.setReferalDate("2026-12-24");
        CarlosProperties properties = CarlosProperties.getInstance();
        Object before = properties.setProperty("CONSULTATION_LOCK_REFERRAL_DATE", locked);
        try {
            action.execute(request, response, form, PageRequests.noProblems(), messages);
        } finally {
            if (before == null) properties.remove("CONSULTATION_LOCK_REFERRAL_DATE");
            else properties.put("CONSULTATION_LOCK_REFERRAL_DATE", before);
        }

        verify(consultationRequestDao).merge(existing);
        assertThat(existing.getReferralDate()).isEqualToIgnoringHours(expected);
    }

    /** A clinic can switch off the instruction list and the Patient Will Book box; the form then posts neither. */
    @Test
    @DisplayName("keeps the stored instruction and Patient Will Book when the form does not show them")
    void shouldKeepInstructionAndWillBook_whenTheFormShowsNeither() throws Exception {
        ConsultationRequest existing = updateWithStoredFollowUp();
        existing.setAppointmentInstructions("fake-instruction");
        existing.setPatientWillBook(true);
        openEditForm(existing);

        action.execute(request, response, form, PageRequests.noProblems(), messages);

        verify(consultationRequestDao).merge(existing);
        assertThat(existing.getAppointmentInstructions()).isEqualTo("fake-instruction");
        assertThat(existing.isPatientWillBook()).isTrue();
    }

    @ParameterizedTest
    @CsvSource(value = {"NONE, false", "1, true"}, nullValues = "NONE")
    @DisplayName("stores a cleared instruction and the state of the Patient Will Book box when the form shows them")
    void shouldStoreInstructionAndWillBook_whenTheFormShowsThem(String box, boolean expected) throws Exception {
        ConsultationRequest existing = updateWithStoredFollowUp();
        existing.setAppointmentInstructions("fake-instruction");
        existing.setPatientWillBook(!expected);
        openEditForm(existing);
        form.setAppointmentInstructions("");
        request.setParameter("appointmentInstructions", "");
        request.setParameter("patientWillBookRendered", "1");
        form.setPatientWillBook(box);

        action.execute(request, response, form, PageRequests.noProblems(), messages);

        verify(consultationRequestDao).merge(existing);
        assertThat(existing.getAppointmentInstructions()).isEmpty();
        assertThat(existing.isPatientWillBook()).isEqualTo(expected);
    }

    /**
     * Issue #5272: the form posts Last Follow-up empty when the clinician clears it. The update
     * branch only ever set a non-blank date, so a cleared field kept the stored date.
     */
    @Test
    @DisplayName("clears the stored follow-up date when the form posts the field empty on update")
    void shouldClearFollowUpDate_whenFieldIsPostedEmptyOnUpdate() throws Exception {
        ConsultationRequest existing = updateWithStoredFollowUp();
        form.setFollowUpDate("");
        request.addParameter("followUpDate", "");

        action.execute(request, response, form, PageRequests.noProblems(), messages);

        verify(consultationRequestDao).merge(existing);
        assertThat(existing.getFollowUpDate()).isNull();
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({"'', '', ''", "'', '', AM", "'', '', PM", "9, '', AM"})
    @DisplayName("keeps an appointment date without a time, and never the time that was cleared")
    void shouldStoreTheDateWithoutATime_whenTheTimeIsPostedBlank(String hour, String minute, String half) throws Exception {
        ConsultationRequest existing = updateWithStoredFollowUp();
        existing.setAppointmentDate(java.sql.Date.valueOf("2026-12-30"));
        existing.setAppointmentTime(java.sql.Time.valueOf("14:05:00"));
        openEditForm(existing);
        form.setAppointmentDate("2026-12-30");
        form.setAppointmentHour(hour);
        form.setAppointmentMinute(minute);
        form.setAppointmentPm(half);

        action.execute(request, response, form, PageRequests.noProblems(), messages);

        verify(consultationRequestDao).merge(existing);
        assertThat(existing.getAppointmentDate())
                .isEqualTo(org.apache.commons.lang3.time.DateUtils.parseDateStrictly("2026-12-30", "yyyy-MM-dd"));
        assertThat(existing.getAppointmentTime()).isNull();
    }

    /** A client that does not post the field at all is not asking to clear it. */
    @Test
    @DisplayName("keeps the stored follow-up date when the update does not post the field")
    void shouldKeepFollowUpDate_whenFieldIsNotPostedOnUpdate() throws Exception {
        ConsultationRequest existing = updateWithStoredFollowUp();

        action.execute(request, response, form, PageRequests.noProblems(), messages);

        verify(consultationRequestDao).merge(existing);
        assertThat(existing.getFollowUpDate())
                .isEqualTo(org.apache.commons.lang3.time.DateUtils.parseDateStrictly("2026-11-04", "yyyy-MM-dd"));
    }

    @Test
    @DisplayName("replaces the stored follow-up date with a posted valid one on update")
    void shouldReplaceFollowUpDate_whenValidDateIsPostedOnUpdate() throws Exception {
        ConsultationRequest existing = updateWithStoredFollowUp();
        form.setFollowUpDate("2026-12-01");
        request.addParameter("followUpDate", "2026-12-01");

        action.execute(request, response, form, PageRequests.noProblems(), messages);

        verify(consultationRequestDao).merge(existing);
        assertThat(existing.getFollowUpDate())
                .isEqualTo(org.apache.commons.lang3.time.DateUtils.parseDateStrictly("2026-12-01", "yyyy-MM-dd"));
    }

    /**
     * Issue #5272: commons-lang's lenient parseDate stored 2026-02-30 as 2026-03-02. An impossible
     * date is now refused before the archive copy, the stamp and the merge, so nothing changes.
     */
    @ParameterizedTest
    @ValueSource(strings = {"followUp:2026-02-30", "followUp:2026-13-01", "appointment:2026-04-31",
            "referral:2026-00-10", "followUp:20260-01-01", "followUp:0999-12-31"})
    @DisplayName("refuses an impossible posted date on update before archiving or saving anything")
    void shouldRefuseImpossibleDate_beforeAnyUpdateSideEffect(String fieldAndValue) throws Exception {
        ConsultationRequest existing = updateWithStoredFollowUp();
        String value = fieldAndValue.substring(fieldAndValue.indexOf(':') + 1);
        switch (fieldAndValue.substring(0, fieldAndValue.indexOf(':'))) {
            case "followUp" -> form.setFollowUpDate(value);
            case "appointment" -> form.setAppointmentDate(value);
            default -> form.setReferalDate(value);
        }

        String result = action.execute(request, response, form, PageRequests.noProblems(), messages);

        assertThat(result).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
        verify(consultationManager, never()).archiveConsultationRequest(anyInt());
        verify(consultationSignatureService, never()).saveConsultationStamp(any(), any(), any());
        verify(consultationRequestDao, never()).merge(any());
        assertThat(existing.getFollowUpDate())
                .isEqualTo(org.apache.commons.lang3.time.DateUtils.parseDateStrictly("2026-11-04", "yyyy-MM-dd"));
    }

    @Test
    @DisplayName("refuses an impossible follow-up date on create before the stamp or the consultation is saved")
    void shouldRefuseImpossibleDate_beforeAnyCreateSideEffect() throws Exception {
        form.setSubmission("Submit Consultation Request");
        form.setService("1");
        form.setSpecialist("7");
        form.setFollowUpDate("2026-02-30");

        String result = action.execute(request, response, form, PageRequests.noProblems(), messages);

        assertThat(result).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
        verify(consultationSignatureService, never()).saveConsultationStamp(any(), any(), any());
        verify(consultationRequestDao, never()).persist(any());
    }

    /**
     * A whitespace date passes the up-front check as "no date"; the save paths must read it the same
     * way, or it would fail to parse after the stamp or the archive copy had been written.
     */
    @Test
    @DisplayName("saves a new consultation without dates when the dates are posted as whitespace")
    void shouldSaveWithoutDates_whenCreateDatesAreWhitespace() throws Exception {
        ConsultationRequest[] persisted = capturePersistedConsultationRequest();
        form.setSubmission("Submit Consultation Request");
        form.setService("1");
        form.setSpecialist("7");
        form.setReferalDate(" ");
        form.setAppointmentDate("  ");
        form.setFollowUpDate(" ");
        when(consultationSignatureService.saveConsultationStamp(loggedInInfo, "999998", 1))
                .thenReturn(new ConsultationStampOutcome(ConsultationStampOutcome.Status.SIGNATURES_DISABLED, null));

        action.execute(request, response, form, PageRequests.noProblems(), messages);

        assertThat(response.getStatus()).isNotEqualTo(HttpServletResponse.SC_BAD_REQUEST);
        assertThat(persisted[0]).isNotNull();
        assertThat(persisted[0].getReferralDate()).isNull();
        assertThat(persisted[0].getAppointmentDate()).isNull();
        assertThat(persisted[0].getFollowUpDate()).isNull();
    }

    @Test
    @DisplayName("clears the follow-up date when the update posts it as whitespace, with no refusal")
    void shouldClearFollowUpDate_whenFieldIsPostedAsWhitespaceOnUpdate() throws Exception {
        ConsultationRequest existing = updateWithStoredFollowUp();
        form.setFollowUpDate(" ");
        request.addParameter("followUpDate", " ");

        action.execute(request, response, form, PageRequests.noProblems(), messages);

        assertThat(response.getStatus()).isNotEqualTo(HttpServletResponse.SC_BAD_REQUEST);
        verify(consultationManager).archiveConsultationRequest(9);
        verify(consultationRequestDao).merge(existing);
        assertThat(existing.getFollowUpDate()).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"2026-02-28", "2028-02-29", "2026/02/28", "1000-01-01", "9999-12-31", "", " "})
    @DisplayName("accepts real calendar dates and blank values")
    void shouldAcceptPostedDates_whenEachIsBlankOrARealDate(String value) {
        form.setFollowUpDate(value);
        form.setAppointmentDate(value);
        form.setReferalDate(value);

        assertThat(action.postedDatesAreValid(form, new String[]{"yyyy-MM-dd", "yyyy/MM/dd"})).isTrue();
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"GET", "HEAD", "PUT", "PATCH", "DELETE", "OPTIONS", "TRACE", "post", "PoSt", "POſT"})
    @DisplayName("rejects every non-POST verb with 405 and performs no persistence")
    void shouldRejectNonPost_withMethodNotAllowed(String verb) throws Exception {
        request.setMethod(verb);

        String result = action.execute(request, response, form, PageRequests.noProblems(), messages);

        assertThat(result).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        assertThat(response.getHeader("Allow")).isEqualTo("POST");
        verify(consultationRequestDao, never()).persist(any());
        verify(consultationRequestDao, never()).merge(any());
        verify(consultationSignatureService, never()).saveConsultationStamp(any(), any(), any());
        verify(documentAttachmentManager, never()).renderConsultationFormWithAttachments(any(), any());
    }

    @Test
    @DisplayName("warns the provider but still saves when a stamp cannot be applied on create")
    void shouldWarnButStillSave_whenStampFailsOnCreate() throws Exception {
        ConsultationRequest[] persisted = capturePersistedConsultationRequest();

        form.setSubmission("Submit");
        form.setService("1");
        form.setSpecialist("7");
        form.setSignatureImg("");
        request.setParameter("newSignature", "false");

        when(consultationSignatureService.saveConsultationStamp(loggedInInfo, "999998", 1))
                .thenReturn(new ConsultationStampOutcome(ConsultationStampOutcome.Status.STAMP_FILE_MISSING, null));

        action.execute(request, response, form, PageRequests.noProblems(), messages);

        assertThat(persisted[0]).isNotNull();
        assertThat(persisted[0].getSignatureImg()).isNull();
        // The warning must survive the post-save redirect, so assert the redirect URL carries the flag
        // rather than the request attribute (which is discarded by the 302).
        assertThat(response.getRedirectedUrl()).contains("signatureNotApplied=1");
    }

    @Test
    void shouldKeepTheFormAndAskForANewSignature_whenSubmittedDrawingExpired() throws Exception {
        ConsultationRequest[] persisted = capturePersistedConsultationRequest();
        String token = "1234567812345678123456781234abcd";
        form.setSubmission("Submit");
        form.setService("1");
        form.setSpecialist("7");
        form.setSignatureImg(token);
        request.setParameter("newSignature", "true");
        request.setParameter("newSignatureImg", token);
        when(consultationSignatureService.resolveManualSignatureRequestId(token, token)).thenReturn(token);
        when(consultationSignatureService.wasManualSignatureCaptured(loggedInInfo, token)).thenReturn(false);

        assertThat(action.execute(request, response, form, PageRequests.noProblems(), messages)).isEqualTo("input");
        assertThat(persisted[0]).isNull();
        assertThat(request.getAttribute("errorMessage").toString()).contains("sign again");
        assertThat(request.getAttribute("consultationSubmittedValues")).isNotNull();
    }

    @Test
    @DisplayName("warns the provider but still saves when a manual signature cannot be persisted on create")
    void shouldWarnButStillSave_whenManualFailsOnCreate() throws Exception {
        ConsultationRequest[] persisted = capturePersistedConsultationRequest();

        form.setSubmission("Submit");
        form.setService("1");
        form.setSpecialist("7");
        form.setSignatureImg("");
        request.setParameter("newSignature", "true");

        when(consultationSignatureService.resolveManualSignatureRequestId("", "sig-request"))
                .thenReturn("sig-request");
        when(consultationSignatureService.wasManualSignatureCaptured(loggedInInfo, "sig-request")).thenReturn(true);
        when(digitalSignatureManager.processAndSaveDigitalSignature(
                loggedInInfo, "sig-request", 1, ModuleType.CONSULTATION))
                .thenReturn(null);

        action.execute(request, response, form, PageRequests.noProblems(), messages);

        assertThat(persisted[0]).isNotNull();
        assertThat(response.getRedirectedUrl()).contains("signatureNotApplied=1");
        verify(consultationSignatureService, never()).saveConsultationStamp(any(), any(), any());
    }

    @Test
    @DisplayName("does not warn when no manual signature was collected on create")
    void shouldNotWarn_whenNoManualSignatureCollectedOnCreate() throws Exception {
        ConsultationRequest[] persisted = capturePersistedConsultationRequest();

        form.setSubmission("Submit");
        form.setService("1");
        form.setSpecialist("7");
        form.setSignatureImg("");
        request.setParameter("newSignature", "true");

        when(consultationSignatureService.resolveManualSignatureRequestId("", "sig-request"))
                .thenReturn("sig-request");
        when(consultationSignatureService.wasManualSignatureCaptured(loggedInInfo, "sig-request")).thenReturn(false);
        when(digitalSignatureManager.processAndSaveDigitalSignature(
                loggedInInfo, "sig-request", 1, ModuleType.CONSULTATION))
                .thenReturn(null);

        action.execute(request, response, form, PageRequests.noProblems(), messages);

        assertThat(persisted[0]).isNotNull();
        assertThat(persisted[0].getSignatureImg()).isNull();
        // Benign unsigned save: the redirect must NOT carry the warning flag.
        assertThat(response.getRedirectedUrl()).doesNotContain("signatureNotApplied");
    }

    @Test
    @DisplayName("preserves an existing stored signature when stamp mode is skipped for a benign update outcome")
    void shouldPreserveStoredSignature_whenStampUpdateReturnsBenignNonSavedOutcome() throws Exception {
        ConsultationRequest existing = consultationRequest(1, "123");
        openEditForm(existing);

        form.setSubmission("Update");
        form.setRequestId("9");
        form.setService("1");
        form.setSpecialist("7");
        form.setSignatureImg("");
        request.setParameter("newSignature", "false");

        when(consultationSignatureService.saveConsultationStamp(loggedInInfo, "999998", 1))
                .thenReturn(new ConsultationStampOutcome(ConsultationStampOutcome.Status.SIGNATURES_DISABLED, null));

        action.execute(request, response, form, PageRequests.noProblems(), messages);

        assertThat(existing.getSignatureImg()).isEqualTo("123");
        assertThat(response.getRedirectedUrl()).doesNotContain("signatureNotApplied");
        verify(consultationSignatureService).saveConsultationStamp(loggedInInfo, "999998", 1);
        verify(consultationRequestDao).merge(existing);
    }

    @Test
    @DisplayName("warns the provider but preserves an existing stored signature when a stamp cannot be applied on update")
    void shouldWarnButPreserveStoredSignature_whenStampFailsOnUpdate() throws Exception {
        ConsultationRequest existing = consultationRequest(1, "123");
        openEditForm(existing);

        form.setSubmission("Update");
        form.setRequestId("9");
        form.setService("1");
        form.setSpecialist("7");
        form.setSignatureImg("");
        request.setParameter("newSignature", "false");

        when(consultationSignatureService.saveConsultationStamp(loggedInInfo, "999998", 1))
                .thenReturn(new ConsultationStampOutcome(ConsultationStampOutcome.Status.STAMP_FILE_MISSING, null));

        action.execute(request, response, form, PageRequests.noProblems(), messages);

        assertThat(existing.getSignatureImg()).isEqualTo("123");
        assertThat(response.getRedirectedUrl()).contains("signatureNotApplied=1");
        verify(consultationSignatureService).saveConsultationStamp(loggedInInfo, "999998", 1);
        verify(consultationRequestDao).merge(existing);
    }

    @Test
    @DisplayName("warns the provider but still saves when a collected manual signature fails to persist on update")
    void shouldWarnButStillSave_whenCapturedManualFailsOnUpdate() throws Exception {
        ConsultationRequest existing = consultationRequest(1);
        openEditForm(existing);

        form.setSubmission("Update");
        form.setRequestId("9");
        form.setService("1");
        form.setSpecialist("7");
        form.setSignatureImg("");
        request.setParameter("newSignature", "true");

        when(consultationSignatureService.resolveManualSignatureRequestId("", "sig-request"))
                .thenReturn("sig-request");
        when(consultationSignatureService.wasManualSignatureCaptured(loggedInInfo, "sig-request")).thenReturn(true);
        when(digitalSignatureManager.processAndSaveDigitalSignature(
                loggedInInfo, "sig-request", 1, ModuleType.CONSULTATION))
                .thenReturn(null);

        action.execute(request, response, form, PageRequests.noProblems(), messages);

        assertThat(existing.getSignatureImg()).isNull();
        assertThat(response.getRedirectedUrl()).contains("signatureNotApplied=1");
        verify(consultationRequestDao).merge(existing);
        verify(consultationSignatureService, never()).saveConsultationStamp(any(), any(), any());
    }

    /**
     * The record already carries a stored signature and the provider signs again. When the new
     * drawing was collected but could not be saved, the older signature stays on the record: the
     * provider must be told, or the letter looks newly signed. With nothing collected there is
     * nothing to report.
     */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    @DisplayName("warns on update when a collected replacement signature is lost and the stored one is kept")
    void shouldWarnOnlyForACollectedReplacement_whenUpdateKeepsTheStoredSignature(boolean collected) throws Exception {
        ConsultationRequest existing = consultationRequest(1, "123");
        openEditForm(existing);

        form.setSubmission("Update");
        form.setRequestId("9");
        form.setService("1");
        form.setSpecialist("7");
        form.setSignatureImg("");
        request.setParameter("newSignature", "true");

        when(consultationSignatureService.resolveManualSignatureRequestId("", "sig-request"))
                .thenReturn("sig-request");
        when(consultationSignatureService.wasManualSignatureCaptured(loggedInInfo, "sig-request")).thenReturn(collected);
        when(digitalSignatureManager.processAndSaveDigitalSignature(
                loggedInInfo, "sig-request", 1, ModuleType.CONSULTATION))
                .thenReturn(null);

        action.execute(request, response, form, PageRequests.noProblems(), messages);

        assertThat(existing.getSignatureImg()).isEqualTo("123");
        verify(consultationRequestDao).merge(existing);
        if (collected) {
            assertThat(response.getRedirectedUrl()).contains("signatureNotApplied=1");
        } else {
            assertThat(response.getRedirectedUrl()).doesNotContain("signatureNotApplied");
        }
    }

    @Test
    @DisplayName("hands the signature warning to the fax cover page when Update And Fax loses the replacement signature")
    void shouldCarrySignatureWarningToFaxCover_whenUpdateAndFaxLosesTheReplacement() throws Exception {
        ConsultationRequest existing = consultationRequest(1, "123");
        openEditForm(existing);
        form.setSubmission("Update And Fax");
        form.setRequestId("9");
        form.setService("1");
        form.setSpecialist("7");
        form.setSignatureImg("");
        request.setParameter("newSignature", "true");
        when(consultationSignatureService.resolveManualSignatureRequestId("", "sig-request"))
                .thenReturn("sig-request");
        when(consultationSignatureService.wasManualSignatureCaptured(loggedInInfo, "sig-request")).thenReturn(true);
        when(digitalSignatureManager.processAndSaveDigitalSignature(
                loggedInInfo, "sig-request", 1, ModuleType.CONSULTATION))
                .thenReturn(null);
        PatientLabRoutingDao patientLabRoutingDao = mock(PatientLabRoutingDao.class);
        registerMock(AttachmentOwnershipService.class, new AttachmentOwnershipService(mock(CtlDocumentDao.class),
                patientLabRoutingDao, mock(EFormDataDao.class), mock(HRMDocumentToDemographicDao.class), consultationRequestDao));
        CarlosProperties properties = mock(CarlosProperties.class);
        when(properties.isConsultationFaxEnabled()).thenReturn(true);

        String result;
        try (MockedStatic<CarlosProperties> propertiesMock = mockStatic(CarlosProperties.class);
             MockedStatic<EDocUtil> eDocUtilMock = mockStatic(EDocUtil.class);
             MockedConstruction<CommonLabResultData> labConstruction = mockConstruction(CommonLabResultData.class,
                     (labData, context) -> when(labData.populateLabResultsData(any(), eq("1"), eq("9"), anyBoolean()))
                             .thenReturn(new ArrayList<>()))) {
            propertiesMock.when(CarlosProperties::getInstance).thenReturn(properties);
            eDocUtilMock.when(() -> EDocUtil.listDocs(any(), eq("1"), eq("9"), anyBoolean())).thenReturn(new ArrayList<>());

            result = action.execute(request, response, form, PageRequests.noProblems(), messages);
        }

        // The fax result forwards to the cover page in this same request, so the flag must still be
        // on the request for that page to warn before Send; no redirect carries it here.
        assertThat(result).isEqualTo("fax");
        assertThat(response.getRedirectedUrl()).isNull();
        assertThat(request.getAttribute("signatureNotApplied")).isEqualTo(Boolean.TRUE);
        assertThat(existing.getSignatureImg()).isEqualTo("123");
        verify(consultationRequestDao).merge(existing);
    }

    private ConsultationRequest consultationRequest(Integer demographicId) {
        ConsultationRequest consult = new ConsultationRequest();
        ReflectionTestUtils.setField(consult, "id", 9);
        consult.setProviderNo("999998");
        consult.setDemographicId(demographicId);
        return consult;
    }

    /**
     * Issue #3867: reject foreign attachments before saving the signature or consultation
     * so the user gets the form's alert and can correct the selection.
     */
    @Test
    @DisplayName("rejects a create with a foreign attachment before the consultation or signature is saved")
    void shouldReturnInput_beforeAnyWriteWhenCreateAttachmentNotOwned() throws Exception {
        form.setSubmission("Submit");
        form.setService("1");
        form.setSpecialist("7");
        form.setDocNo(new String[] {"10"});
        form.setLabNo(new String[] {"999"});
        org.mockito.Mockito.doThrow(new SecurityException("attachment does not belong to the consultation patient"))
                .when(documentAttachmentManager).verifyConsultAttachments(eq(loggedInInfo), org.mockito.ArgumentMatchers.isNull(),
                        eq(1), org.mockito.ArgumentMatchers.anyMap());

        String result = action.execute(request, response, form, PageRequests.noProblems(), messages);

        assertThat(result).isEqualTo(PageSupport.INPUT);
        assertThat(request.getAttribute("errorMessage")).asString()
                .startsWith("One or more attachments could not be verified for this patient.")
                .doesNotContain("999");
        // The retry form must render for the consultation patient, not as a blank "null, null".
        assertThat(request.getAttribute("demographicId")).isEqualTo("1");
        assertThat(request.getAttribute("reqId")).isNull();
        verify(consultationRequestDao, never()).persist(any());
        verify(documentAttachmentManager, never()).attachToConsult(any(), any(), any(), any(), any(), any());
        verifyNoInteractions(digitalSignatureManager);
        verify(consultationSignatureService, never()).saveConsultationStamp(any(), any(), any());
    }

    @Test
    @DisplayName("rejects an update with a foreign attachment before archiving or merging the consultation")
    void shouldReturnInput_beforeArchivingWhenUpdateAttachmentNotOwned() throws Exception {
        form.setSubmission("Update");
        form.setRequestId("9");
        form.setService("1");
        form.setSpecialist("7");
        form.setDocNo(new String[] {"999"});
        org.mockito.Mockito.doThrow(new SecurityException("attachment does not belong to the consultation patient"))
                .when(documentAttachmentManager).verifyConsultAttachments(eq(loggedInInfo), eq(9), eq(1),
                        org.mockito.ArgumentMatchers.anyMap());

        String result = action.execute(request, response, form, PageRequests.noProblems(), messages);

        assertThat(result).isEqualTo(PageSupport.INPUT);
        assertThat(request.getAttribute("demographicId")).isEqualTo("1");
        assertThat(request.getAttribute("reqId")).isEqualTo("9");
        verify(consultationManager, never()).archiveConsultationRequest(any(Integer.class));
        verify(consultationRequestDao, never()).merge(any());
        verify(documentAttachmentManager, never()).attachToConsult(any(), any(), any(), any(), any(), any());
    }

    /**
     * A patient-scoped {@code _con} write grant is not the circle-of-care check: attaching records to,
     * previewing or faxing a consultation discloses the patient's chart, so it also requires access
     * to the patient's record, before anything is written.
     */
    @Test
    @DisplayName("returns the indistinguishable preview error without rendering when patient record access is denied")
    void shouldReturnUnavailablePreviewError_whenPatientRecordAccessDenied() throws Exception {
        when(securityInfoManager.isAllowedAccessToPatientRecord(any(LoggedInInfo.class), eq(1))).thenReturn(false);
        form.setSignatureImg("9999981000");
        request.setParameter("newSignature", "true");
        request.setParameter("newSignatureImg", "9999981000");

        String result = action.execute(request, response, form, PageRequests.noProblems(), messages);

        assertThat(result).isEqualTo(PageSupport.NONE);
        assertThat(response.getContentAsString()).contains("Consultation request unavailable.");
        verify(consultationSignatureService, never()).saveManualSignatureForPreview(any(), anyInt(), anyInt(), any(), any(), any());
        verify(documentAttachmentManager, never()).renderConsultationFormWithAttachments(any(), any());
    }

    @Test
    @DisplayName("denies a create that attaches records before any write when patient record access is denied")
    void shouldDenyCreateWithAttachments_whenPatientRecordAccessDenied() {
        when(securityInfoManager.isAllowedAccessToPatientRecord(any(LoggedInInfo.class), eq(1))).thenReturn(false);
        form.setSubmission("Submit");
        form.setService("1");
        form.setSpecialist("7");
        form.setDocNo(new String[] {"10"});

        assertThatThrownBy(() -> action.execute(request, response, form, PageRequests.noProblems(), messages))
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_con)");

        verify(consultationRequestDao, never()).persist(any());
        verifyNoInteractions(documentAttachmentManager, digitalSignatureManager);
        verify(consultationSignatureService, never()).saveConsultationStamp(any(), any(), any());
    }

    @Test
    @DisplayName("denies an update that attaches records before archiving when patient record access is denied")
    void shouldDenyUpdateWithAttachments_whenPatientRecordAccessDenied() {
        when(securityInfoManager.isAllowedAccessToPatientRecord(any(LoggedInInfo.class), eq(1))).thenReturn(false);
        form.setSubmission("Update");
        form.setRequestId("9");
        form.setService("1");
        form.setSpecialist("7");
        form.setLabNo(new String[] {"20"});

        assertThatThrownBy(() -> action.execute(request, response, form, PageRequests.noProblems(), messages))
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_con)");

        verify(consultationManager, never()).archiveConsultationRequest(any(Integer.class));
        verify(consultationRequestDao, never()).merge(any());
        verifyNoInteractions(documentAttachmentManager);
    }

    @Test
    @DisplayName("denies an update-and-fax before archiving when patient record access is denied")
    void shouldDenyUpdateAndFax_whenPatientRecordAccessDenied() {
        when(securityInfoManager.isAllowedAccessToPatientRecord(any(LoggedInInfo.class), eq(1))).thenReturn(false);
        form.setSubmission("Update And Fax");
        form.setRequestId("9");
        form.setService("1");
        form.setSpecialist("7");
        CarlosProperties properties = mock(CarlosProperties.class);
        when(properties.isConsultationFaxEnabled()).thenReturn(true);
        try (MockedStatic<CarlosProperties> propertiesMock = mockStatic(CarlosProperties.class)) {
            propertiesMock.when(CarlosProperties::getInstance).thenReturn(properties);

            assertThatThrownBy(() -> action.execute(request, response, form, PageRequests.noProblems(), messages))
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (_con)");
        }

        verify(consultationManager, never()).archiveConsultationRequest(any(Integer.class));
        verify(consultationRequestDao, never()).merge(any());
        verifyNoInteractions(documentAttachmentManager);
    }

    @Test
    @DisplayName("still saves an update with no attachments when patient record access is denied")
    void shouldSaveUpdateWithoutAttachments_whenPatientRecordAccessDenied() throws Exception {
        when(securityInfoManager.isAllowedAccessToPatientRecord(any(LoggedInInfo.class), eq(1))).thenReturn(false);
        form.setSubmission("Update");
        form.setService("1");
        form.setSpecialist("7");
        when(consultationSignatureService.saveConsultationStamp(loggedInInfo, "999998", 1))
                .thenReturn(new ConsultationStampOutcome(ConsultationStampOutcome.Status.SIGNATURES_DISABLED, null));

        action.execute(request, response, form, PageRequests.noProblems(), messages);

        verify(consultationRequestDao).merge(any(ConsultationRequest.class));
    }

    @Test
    @DisplayName("verifies every attachment type once before the create path writes anything")
    void shouldVerifyAllAttachmentTypes_beforeCreateWrites() throws Exception {
        ConsultationRequest[] persisted = capturePersistedConsultationRequest();
        form.setSubmission("Submit");
        form.setService("1");
        form.setSpecialist("7");
        form.setDocNo(new String[] {"10"});
        when(consultationSignatureService.saveConsultationStamp(loggedInInfo, "999998", 1))
                .thenReturn(new ConsultationStampOutcome(ConsultationStampOutcome.Status.SIGNATURES_DISABLED, null));

        action.execute(request, response, form, PageRequests.noProblems(), messages);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<java.util.Map<io.github.carlos_emr.carlos.commn.model.enumerator.DocumentType, String[]>> verified =
                ArgumentCaptor.forClass(java.util.Map.class);
        org.mockito.InOrder order = org.mockito.Mockito.inOrder(documentAttachmentManager, consultationRequestDao);
        order.verify(documentAttachmentManager).verifyConsultAttachments(eq(loggedInInfo),
                org.mockito.ArgumentMatchers.isNull(), eq(1), verified.capture());
        order.verify(consultationRequestDao).persist(any(ConsultationRequest.class));
        assertThat(verified.getValue()).containsKeys(
                io.github.carlos_emr.carlos.commn.model.enumerator.DocumentType.DOC,
                io.github.carlos_emr.carlos.commn.model.enumerator.DocumentType.LAB,
                io.github.carlos_emr.carlos.commn.model.enumerator.DocumentType.EFORM,
                io.github.carlos_emr.carlos.commn.model.enumerator.DocumentType.HRM);
        assertThat(persisted[0]).isNotNull();
    }

    private ConsultationRequest[] capturePersistedConsultationRequest() {
        ConsultationRequest[] persisted = new ConsultationRequest[1];
        doAnswer(invocation -> {
            ConsultationRequest consult = invocation.getArgument(0);
            // ConsultationRequest#id is a generated @Id with no setter; assign it so the action's
            // post-persist attachment path has the generated request id.
            ReflectionTestUtils.setField(consult, "id", 7);
            persisted[0] = consult;
            return null;
        }).when(consultationRequestDao).persist(org.mockito.ArgumentMatchers.any(ConsultationRequest.class));
        return persisted;
    }

    /** Enter pressed twice on Submit: both posts end on the confirmation page and one referral is stored. */
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldStoreOneConsultation_whenTheSameFormIsSubmittedTwice(boolean signatureFailed) throws Exception {
        capturePersistedConsultationRequest();
        renderNewConsultationForm();
        when(consultationSignatureService.saveConsultationStamp(loggedInInfo, "999998", 1))
                .thenReturn(new ConsultationStampOutcome(signatureFailed ? ConsultationStampOutcome.Status.STAMP_FILE_MISSING
                        : ConsultationStampOutcome.Status.SIGNATURES_DISABLED, null));

        String first = submitNewConsultation("Submit Consultation Request");
        String firstPage = response.getRedirectedUrl();
        String second = submitNewConsultation("Submit Consultation Request");

        assertThat(List.of(first, second)).containsOnly(PageSupport.NONE);
        assertThat(firstPage).contains("ViewConfirmConsultationRequest?de=1&transType=2");
        assertThat(firstPage.contains("signatureNotApplied=1")).isEqualTo(signatureFailed);
        assertThat(response.getRedirectedUrl()).isEqualTo(firstPage);
        verify(consultationRequestDao, org.mockito.Mockito.times(1)).persist(any());
        verify(consultationSignatureService, org.mockito.Mockito.times(1)).saveConsultationStamp(any(), any(), any());
    }

    /** The cover page is rendered straight from the POST, so reloading it sends the form again. */
    @Test
    void shouldShowTheCoverPageOfTheStoredConsultation_whenItIsReloadedAfterSubmitAndFax() throws Exception {
        ConsultationRequest[] persisted = capturePersistedConsultationRequest();
        when(consultationRequestDao.find(7)).thenAnswer(call -> persisted[0]);
        renderNewConsultationForm();
        registerMock(AttachmentOwnershipService.class, new AttachmentOwnershipService(mock(CtlDocumentDao.class),
                mock(PatientLabRoutingDao.class), mock(EFormDataDao.class), mock(HRMDocumentToDemographicDao.class), consultationRequestDao));
        registerMock(PatientLabRoutingDao.class, mock(PatientLabRoutingDao.class));
        registerMock(ProviderLabRoutingDao.class, mock(ProviderLabRoutingDao.class));
        registerMock(QueueDocumentLinkDao.class, mock(QueueDocumentLinkDao.class));
        CarlosProperties properties = mock(CarlosProperties.class);
        when(properties.isConsultationFaxEnabled()).thenReturn(true);

        try (MockedStatic<CarlosProperties> propertiesMock = mockStatic(CarlosProperties.class);
             MockedStatic<EDocUtil> eDocUtilMock = mockStatic(EDocUtil.class);
             MockedConstruction<CommonLabResultData> labConstruction = mockConstruction(CommonLabResultData.class,
                     (labData, context) -> when(labData.populateLabResultsData(any(), any(), any(), anyBoolean()))
                             .thenReturn(new ArrayList<>()))) {
            propertiesMock.when(CarlosProperties::getInstance).thenReturn(properties);
            eDocUtilMock.when(() -> EDocUtil.listDocs(any(), any(), any(), anyBoolean())).thenReturn(new ArrayList<>());

            assertThat(submitNewConsultation("Submit And Fax")).isEqualTo("fax");
            Object recipient = request.getAttribute("professionalSpecialistName");
            for (String shown : List.of("reqId", "professionalSpecialistName", "documents")) request.removeAttribute(shown);
            assertThat(submitNewConsultation("Submit And Fax")).isEqualTo("fax");

            assertThat(request.getAttribute("reqId")).isEqualTo("7");
            assertThat(request.getAttribute("professionalSpecialistName")).isNotNull().isEqualTo(recipient);
            assertThat(request.getAttribute("documents")).isEqualTo(List.of());
        }
        verify(consultationRequestDao, org.mockito.Mockito.times(1)).persist(any());
    }

    /** Back, a changed reason, Submit again: neither a second referral nor "saved" for a change that was not. */
    @Test
    void shouldRefuseAChangedReferral_whenItsFormWasAlreadySaved() throws Exception {
        capturePersistedConsultationRequest();
        renderNewConsultationForm();
        request.setParameter("reasonForConsultation", "FAKE first reason");
        submitNewConsultation("Submit Consultation Request");
        request.setParameter("reasonForConsultation", "FAKE second reason");

        assertThat(submitNewConsultation("Submit Consultation Request")).isEqualTo(FormSubmissionGuard.REFUSED_RESULT);

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_CONFLICT);
        assertThat(request.getAttribute("formSubmissionMessageKey")).isEqualTo("global.formSubmission.unconfirmed");
        verify(consultationRequestDao, org.mockito.Mockito.times(1)).persist(any());
    }

    @Test
    void shouldAcceptTheFormAgain_whenItsFirstSubmissionWasRefused() throws Exception {
        ConsultationRequest[] persisted = capturePersistedConsultationRequest();
        renderNewConsultationForm();
        org.mockito.Mockito.doThrow(new SecurityException("not this patient's")).doNothing()
                .when(documentAttachmentManager).verifyConsultAttachments(any(), any(), any(), any());

        assertThat(submitNewConsultation("Submit Consultation Request")).isEqualTo(PageSupport.INPUT);
        assertThat(persisted[0]).isNull();
        assertThat(submitNewConsultation("Submit Consultation Request")).isEqualTo(PageSupport.NONE);
        assertThat(persisted[0]).isNotNull();
    }

    private void renderNewConsultationForm() {
        request.setParameter(FormSubmissionGuard.PARAMETER, FormSubmissionGuard.issue(
                request.getSession(), FormSubmissionGuard.Scope.CONSULTATION_CREATE, "1"));
        when(consultationSignatureService.saveConsultationStamp(loggedInInfo, "999998", 1))
                .thenReturn(new ConsultationStampOutcome(ConsultationStampOutcome.Status.SIGNATURES_DISABLED, null));
    }

    /** One POST of the rendered form, with an action and a response of its own. */
    private String submitNewConsultation(String submission) throws Exception {
        response = new MockHttpServletResponse();
        for (String attribute : List.of("signatureNotApplied", "transType")) request.removeAttribute(attribute);
        EctConsultationFormRequestController create = newController(EctConsultationFormRequestController.class);
        EctConsultationFormRequestForm createForm = new EctConsultationFormRequestForm();
        createForm.setSubmission(submission);
        createForm.setDemographicNo("1");
        createForm.setProviderNo("999998");
        createForm.setAppointmentHour("");
        createForm.setAppointmentPm("");
        createForm.setSignatureImg("");
        createForm.setService("1");
        createForm.setSpecialist("7");
        return create.execute(request, response, createForm, PageRequests.noProblems(), PageRequests.messages());
    }

    private ConsultationRequest consultationRequest(Integer demographicId, String signatureImg) {
        ConsultationRequest consult = consultationRequest(demographicId);
        consult.setSignatureImg(signatureImg);
        return consult;
    }

    /**
     * Issue #3867: the fax cover page listed attachment names looked up by consultation id alone, so
     * a legacy consult_docs row could put another patient's document description or eForm name on
     * the cover. It now lists only what the faxed packet contains.
     */
    @Test
    @DisplayName("should list only the patient's own documents, eForms and HL7 labs on the fax cover")
    void shouldOmitForeignAttachmentNames_fromFaxCoverList() {
        CtlDocumentDao ctlDocumentDao = mock(CtlDocumentDao.class);
        PatientLabRoutingDao patientLabRoutingDao = mock(PatientLabRoutingDao.class);
        EFormDataDao eFormDataDao = mock(EFormDataDao.class);
        registerMock(PatientLabRoutingDao.class, patientLabRoutingDao);
        registerMock(ProviderLabRoutingDao.class, mock(ProviderLabRoutingDao.class));
        registerMock(QueueDocumentLinkDao.class, mock(QueueDocumentLinkDao.class));
        registerMock(AttachmentOwnershipService.class, new AttachmentOwnershipService(ctlDocumentDao,
                patientLabRoutingDao, eFormDataDao, mock(HRMDocumentToDemographicDao.class), consultationRequestDao));
        when(ctlDocumentDao.findDocumentNosForDemographic(eq(1), anyCollection())).thenReturn(List.of(10, 12));
        when(eFormDataDao.findFdidsForDemographic(eq(1), anyCollection())).thenReturn(List.of(7));
        when(patientLabRoutingDao.findLabNosForDemographic(eq(1), eq(PatientLabRoutingDao.HL7), anyCollection()))
                .thenReturn(List.of(30));

        EDoc ownDoc = mock(EDoc.class);
        when(ownDoc.getDocId()).thenReturn("10");
        when(ownDoc.getDescription()).thenReturn("Own referral letter");
        when(ownDoc.isPrintable()).thenReturn(true);
        EDoc ownNonPrintableDoc = mock(EDoc.class);
        when(ownNonPrintableDoc.getDocId()).thenReturn("12");
        when(ownNonPrintableDoc.isPrintable()).thenReturn(false);
        EDoc foreignDoc = mock(EDoc.class);
        when(foreignDoc.getDocId()).thenReturn("11");
        when(foreignDoc.getDescription()).thenReturn("Foreign discharge summary");
        EFormData ownEForm = mock(EFormData.class);
        when(ownEForm.getId()).thenReturn(7);
        when(ownEForm.getFormName()).thenReturn("Own eForm");
        EFormData foreignEForm = mock(EFormData.class);
        when(foreignEForm.getId()).thenReturn(8);
        when(foreignEForm.getFormName()).thenReturn("Foreign eForm");
        when(consultationManager.getAttachedEForms("9")).thenReturn(List.of(ownEForm, foreignEForm));
        LabResultData ownLab = mock(LabResultData.class);
        when(ownLab.getSegmentID()).thenReturn("30");
        when(ownLab.getDisciplineDisplayString()).thenReturn("Own lab");
        when(ownLab.isHL7TEXT()).thenReturn(true);
        LabResultData foreignLab = mock(LabResultData.class);
        when(foreignLab.isHL7TEXT()).thenReturn(true);
        when(foreignLab.getSegmentID()).thenReturn("31");
        when(foreignLab.getDisciplineDisplayString()).thenReturn("Foreign lab");
        // A CML lab whose number collides with the patient's own HL7 lab 30: the packet would print
        // lab 30 in its place, so the cover must not list it either.
        LabResultData collidingCmlLab = mock(LabResultData.class);
        when(collidingCmlLab.isHL7TEXT()).thenReturn(false);
        org.mockito.Mockito.lenient().when(collidingCmlLab.getSegmentID()).thenReturn("30");
        org.mockito.Mockito.lenient().when(collidingCmlLab.getDisciplineDisplayString()).thenReturn("Legacy CML lab");

        try (MockedStatic<EDocUtil> eDocUtilMock = mockStatic(EDocUtil.class);
             MockedConstruction<CommonLabResultData> labConstruction = mockConstruction(CommonLabResultData.class,
                     (labData, context) -> when(labData.populateLabResultsData(any(), eq("1"), eq("9"), anyBoolean()))
                             .thenReturn(new ArrayList<>(List.of(ownLab, foreignLab, collidingCmlLab))))) {
            eDocUtilMock.when(() -> EDocUtil.listDocs(any(), eq("1"), eq("9"), anyBoolean()))
                    .thenReturn(new ArrayList<>(List.of(ownDoc, ownNonPrintableDoc, foreignDoc)));

            List<String> names = newController(ConsultationFaxCoverAttachmentsLoader.class)
                    .load(loggedInInfo, "9", "1", Locale.ENGLISH).documents();

            assertThat(names).containsExactly("Own referral letter", "Own lab", "Own eForm");
        }
    }

    @Test
    void shouldWarnAboutAMissingDocumentAndEForm_onFaxCover() {
        registerMock(PatientLabRoutingDao.class, mock(PatientLabRoutingDao.class));
        registerMock(ProviderLabRoutingDao.class, mock(ProviderLabRoutingDao.class));
        registerMock(QueueDocumentLinkDao.class, mock(QueueDocumentLinkDao.class));
        registerMock(AttachmentOwnershipService.class, new AttachmentOwnershipService(mock(CtlDocumentDao.class),
                mock(PatientLabRoutingDao.class), mock(EFormDataDao.class), mock(HRMDocumentToDemographicDao.class), consultationRequestDao));
        for (String type : List.of("D", "E")) {
            when(consultationManager.getAttachedDocumentsByType(loggedInInfo, 9, type))
                    .thenReturn(List.of(new io.github.carlos_emr.carlos.commn.model.ConsultDocs(9, 701, type, "999998")));
        }
        EDoc deleted = new EDoc();
        deleted.setDocId("701");
        deleted.setDescription("FAKE deleted letter");

        try (MockedStatic<EDocUtil> eDocUtilMock = mockStatic(EDocUtil.class);
             MockedConstruction<CommonLabResultData> labConstruction = mockConstruction(CommonLabResultData.class,
                     (labData, context) -> when(labData.populateLabResultsData(any(), eq("1"), eq("9"), anyBoolean()))
                             .thenReturn(new ArrayList<>()))) {
            eDocUtilMock.when(() -> EDocUtil.listDocs(any(), eq("1"), eq("9"), anyBoolean())).thenReturn(new ArrayList<>(List.of(deleted)));

            var cover = newController(ConsultationFaxCoverAttachmentsLoader.class).load(loggedInInfo, "9", "1", Locale.ENGLISH);

            assertThat(cover.documents()).isEmpty();
            assertThat(cover.attachmentsNotIncluded()).containsExactly(
                    "An attached document is unavailable or cannot be printed, and has not been included.",
                    "An attached eForm is unavailable and has not been included.");
        }
    }

    /**
     * Issue #4693: the faxed packet cannot hold a CML, MDS or PathNet lab. The cover page used to
     * list only what the packet contains, so the sender never learned that such a lab was left out.
     * It is now named apart from the attachments the fax does contain.
     */
    @Test
    @DisplayName("should name each attached lab the fax cannot include, apart from what it does include")
    void shouldNameLabsNotIncluded_onFaxCover() {
        PatientLabRoutingDao patientLabRoutingDao = mock(PatientLabRoutingDao.class);
        registerMock(PatientLabRoutingDao.class, patientLabRoutingDao);
        registerMock(ProviderLabRoutingDao.class, mock(ProviderLabRoutingDao.class));
        registerMock(QueueDocumentLinkDao.class, mock(QueueDocumentLinkDao.class));
        registerMock(AttachmentOwnershipService.class, new AttachmentOwnershipService(mock(CtlDocumentDao.class),
                patientLabRoutingDao, mock(EFormDataDao.class), mock(HRMDocumentToDemographicDao.class), consultationRequestDao));
        // Number 20 is also one of the patient's HL7 labs; only the listed type keeps the MDS lab out
        // of the "included" names.
        when(patientLabRoutingDao.findLabNosForDemographic(eq(1), eq(PatientLabRoutingDao.HL7), anyCollection()))
                .thenReturn(List.of(30, 20));
        LabResultData hl7Lab = new LabResultData(LabResultData.HL7TEXT);
        hl7Lab.setSegmentID("30");
        hl7Lab.discipline = "CHEM";
        LabResultData mdsLab = new LabResultData(LabResultData.MDS);
        mdsLab.setSegmentID("20");
        mdsLab.discipline = "Hem/Chem/Other";
        mdsLab.dateTime = "2024-03-05 10:22:00";
        when(consultationManager.getAttachedEForms("9")).thenReturn(List.of());

        try (MockedStatic<EDocUtil> eDocUtilMock = mockStatic(EDocUtil.class);
             MockedConstruction<CommonLabResultData> labConstruction = mockConstruction(CommonLabResultData.class,
                     (labData, context) -> when(labData.populateLabResultsData(any(), eq("1"), eq("9"), anyBoolean()))
                             .thenReturn(new ArrayList<>(List.of(hl7Lab, mdsLab))))) {
            eDocUtilMock.when(() -> EDocUtil.listDocs(any(), eq("1"), eq("9"), anyBoolean())).thenReturn(new ArrayList<>());

            var loader = newController(ConsultationFaxCoverAttachmentsLoader.class);
            ConsultationFaxCoverAttachmentsLoader.FaxCoverAttachments cover = loader.load(loggedInInfo, "9", "1", Locale.ENGLISH);

            assertThat(cover.documents()).containsExactly("CHEM");
            assertThat(cover.labsNotIncluded()).containsExactly("MDS lab result: Hem/Chem/Other, 2024-03-05 10:22:00");

            request.addPreferredLocale(Locale.ENGLISH);
            loader.publish(request, loggedInInfo, "9", "1");
            assertThat(request.getAttribute("documents")).isEqualTo(cover.documents());
            assertThat(request.getAttribute(ConsultationLabsNotIncluded.REQUEST_ATTRIBUTE)).isEqualTo(cover.labsNotIncluded());
            assertThat(request.getAttribute(ConsultationAttachmentsNotIncluded.REQUEST_ATTRIBUTE))
                    .isEqualTo(cover.attachmentsNotIncluded());
        }
    }
}
