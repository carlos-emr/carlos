/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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

import static org.mockito.Mockito.verifyNoInteractions;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIOException;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.HashMap;
import io.github.carlos_emr.CarlosProperties;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import jakarta.servlet.http.HttpServletRequest;

import org.apache.struts2.ActionSupport;

import io.github.carlos_emr.carlos.commn.dao.ConsultationRequestDao;
import io.github.carlos_emr.carlos.commn.dao.CtlDocumentDao;
import io.github.carlos_emr.carlos.commn.dao.EFormDataDao;
import io.github.carlos_emr.carlos.commn.dao.EncounterFormDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.QueueDocumentLinkDao;
import io.github.carlos_emr.carlos.commn.model.ConsultationRequest;
import io.github.carlos_emr.carlos.commn.model.EFormData;
import io.github.carlos_emr.carlos.commn.model.EncounterForm;
import io.github.carlos_emr.carlos.documentManager.AttachmentOwnershipService;
import io.github.carlos_emr.carlos.documentManager.EDoc;
import io.github.carlos_emr.carlos.documentManager.EDocUtil;
import io.github.carlos_emr.carlos.encounter.data.EctFormData;
import io.github.carlos_emr.carlos.form.util.FormTransportContainer;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToDemographicDao;
import io.github.carlos_emr.carlos.lab.ca.all.pageUtil.LabPDFCreator;
import io.github.carlos_emr.carlos.lab.ca.on.CommonLabResultData;
import io.github.carlos_emr.carlos.lab.ca.on.LabResultData;
import io.github.carlos_emr.carlos.managers.ConsultationManager;
import io.github.carlos_emr.carlos.managers.FaxManager;
import io.github.carlos_emr.carlos.hospitalReportManager.HRMPDFCreator;
import io.github.carlos_emr.carlos.managers.NioFileManager;
import io.github.carlos_emr.carlos.managers.NioFileManagerImpl;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.util.ConcatPDF;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.PDFGenerationException;

import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedConstruction;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * Error-path unit test for {@link EctConsultationFormRequestPrintAction22Action}: when an attached
 * eForm cannot be rendered, the failing attachment is named in the wrapped
 * {@link PDFGenerationException} (replacing the pre-fix context-free NPE from
 * {@code Files.newInputStream(null)}), and the action returns the {@code "error"} result.
 *
 * <p>The pre-attachment consultation-PDF writer and lab-data loader are stubbed to no-ops (mocked
 * construction) and the document listing is stubbed (mocked static) so the test reaches the
 * eForm-attachment loop without a database.</p>
 */
@DisplayName("EctConsultationFormRequestPrintAction22Action")
@Tag("unit")
@Tag("fast")
class EctConsultationFormRequestPrintAction22ActionUnitTest extends CarlosUnitTestBase {

    private MockedStatic<ServletActionContext> servletActionContextMock;
    private MockedStatic<LoggedInInfo> loggedInInfoMock;
    private MockedStatic<EDocUtil> eDocUtilMock;
    private MockedConstruction<CommonLabResultData> commonLabResultDataConstruction;
    private MockedConstruction<ConsultationPDFCreator> consultationPdfCreatorConstruction;

    @org.junit.jupiter.api.io.TempDir private Path documentDirectory;
    private String previousDocumentDirectory;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private LoggedInInfo loggedInInfo;
    private SecurityInfoManager securityInfoManager;
    private ConsultationManager consultationManager;
    private FaxManager faxManager;
    private ConsultationRequestDao consultationRequestDao;
    private CtlDocumentDao ctlDocumentDao;
    private PatientLabRoutingDao patientLabRoutingDao;
    private EFormDataDao eFormDataDao;

    private EctConsultationFormRequestPrintAction22Action action;
    private Object originalStaticFaxManager;

    @BeforeEach
    void setUp() {
        previousDocumentDirectory = io.github.carlos_emr.CarlosProperties.getInstance().getProperty("DOCUMENT_DIR");
        io.github.carlos_emr.CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", documentDirectory.toString());
        request = new MockHttpServletRequest("POST", "/encounter/PrintConsultation");
        request.setParameter("reqId", "42");
        request.setParameter("demographicNo", "1");
        response = new MockHttpServletResponse();
        loggedInInfo = mock(LoggedInInfo.class);
        securityInfoManager = mock(SecurityInfoManager.class);
        consultationManager = mock(ConsultationManager.class);
        faxManager = mock(FaxManager.class);

        registerMock(SecurityInfoManager.class, securityInfoManager);
        registerMock(ConsultationManager.class, consultationManager);
        registerMock(FaxManager.class, faxManager);
        registerMock(NioFileManager.class, new NioFileManagerImpl());
        // CommonLabResultData resolves these DAOs in its static initializer; register them so the
        // class can initialize when Mockito instruments it for mocked construction below.
        patientLabRoutingDao = mock(PatientLabRoutingDao.class);
        registerMock(PatientLabRoutingDao.class, patientLabRoutingDao);
        registerMock(ProviderLabRoutingDao.class, mock(ProviderLabRoutingDao.class));
        registerMock(QueueDocumentLinkDao.class, mock(QueueDocumentLinkDao.class));
        EncounterFormDao encounterFormDao = mock(EncounterFormDao.class);
        EncounterForm encounterForm = new EncounterForm();
        encounterForm.setFormName("Rourke Growth Chart");
        encounterForm.setFormTable("");
        encounterForm.setFormValue("../form/formrourke.jsp?demographic_no=");
        org.mockito.Mockito.lenient().when(encounterFormDao.findByFormName(any())).thenReturn(List.of(encounterForm));
        registerMock(EncounterFormDao.class, encounterFormDao);

        // Issue #3867: the action takes the patient from the stored consultation and prints only that
        // patient's attachments. A real ownership service over mocked lookups exercises the filter.
        consultationRequestDao = mock(ConsultationRequestDao.class);
        ConsultationRequest consultationRequest = new ConsultationRequest();
        consultationRequest.setDemographicId(1);
        org.mockito.Mockito.lenient().when(consultationRequestDao.find(42)).thenReturn(consultationRequest);
        registerMock(ConsultationRequestDao.class, consultationRequestDao);
        ctlDocumentDao = mock(CtlDocumentDao.class);
        eFormDataDao = mock(EFormDataDao.class);
        org.mockito.Mockito.lenient().when(eFormDataDao.findFdidsForDemographic(eq(1), anyCollection())).thenReturn(List.of(7));
        registerMock(AttachmentOwnershipService.class, new AttachmentOwnershipService(ctlDocumentDao,
                patientLabRoutingDao, eFormDataDao, mock(HRMDocumentToDemographicDao.class), consultationRequestDao));

        servletActionContextMock = mockStatic(ServletActionContext.class);
        servletActionContextMock.when(ServletActionContext::getRequest).thenReturn(request);
        servletActionContextMock.when(ServletActionContext::getResponse).thenReturn(response);

        loggedInInfoMock = mockStatic(LoggedInInfo.class);
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(loggedInInfo);
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn("999998");

        eDocUtilMock = mockStatic(EDocUtil.class);
        eDocUtilMock.when(() -> EDocUtil.listDocs(any(), any(), any(), anyBoolean()))
                .thenReturn(new ArrayList<EDoc>());

        // Keep the pre-loop consultation-PDF writer and lab-data loader inert so the test reaches the
        // eForm attachment loop without a database.
        commonLabResultDataConstruction = mockConstruction(CommonLabResultData.class);
        consultationPdfCreatorConstruction = mockConstruction(ConsultationPDFCreator.class);

        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_con"), eq("r"), isNull())).thenReturn(true);
        org.mockito.Mockito.lenient().when(securityInfoManager.isAllowedAccessToPatientRecord(any(LoggedInInfo.class), eq(1))).thenReturn(true);
        org.mockito.Mockito.lenient().when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_con"), eq("r"), eq("1"))).thenReturn(true);

        action = new EctConsultationFormRequestPrintAction22Action();
        // faxManager is a STATIC field resolved once at class load; capture the original and
        // override it so this test's mock is used regardless of when the class was first loaded.
        // tearDown restores it — a dead mock left on the static field would silently poison any
        // later test (or production-code path) constructing this action in the same fork.
        originalStaticFaxManager = ReflectionTestUtils.getField(
                EctConsultationFormRequestPrintAction22Action.class, "faxManager");
        ReflectionTestUtils.setField(EctConsultationFormRequestPrintAction22Action.class, "faxManager", faxManager);
    }

    @AfterEach
    void tearDown() {
        if (previousDocumentDirectory == null) io.github.carlos_emr.CarlosProperties.getInstance().remove("DOCUMENT_DIR");
        else io.github.carlos_emr.CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", previousDocumentDirectory);
        ReflectionTestUtils.setField(
                EctConsultationFormRequestPrintAction22Action.class, "faxManager", originalStaticFaxManager);
        if (consultationPdfCreatorConstruction != null) {
            consultationPdfCreatorConstruction.close();
        }
        if (commonLabResultDataConstruction != null) {
            commonLabResultDataConstruction.close();
        }
        if (eDocUtilMock != null) {
            eDocUtilMock.close();
        }
        if (loggedInInfoMock != null) {
            loggedInInfoMock.close();
        }
        if (servletActionContextMock != null) {
            servletActionContextMock.close();
        }
    }

    @Test
    @DisplayName("should confine stored PDF names to the document directory while keeping legacy names printable")
    void shouldConfineStoredPdfPaths_whilePreservingLegacyNames(@TempDir Path temporary)
            throws Exception {
        Path root = Files.createDirectory(temporary.resolve("documents"));
        Path stored = Files.createFile(root.resolve("Consultation résumé (2).pdf"));
        assertThat(EctConsultationFormRequestPrintAction22Action.consultationPdfPath(root.toFile(),
                stored.getFileName().toString())).isEqualTo(stored.toRealPath().toString());
        assertThatIOException().isThrownBy(() ->
                EctConsultationFormRequestPrintAction22Action.consultationPdfPath(stored.toFile(), "report.pdf"))
                .withMessageContaining("DOCUMENT_DIR");
        Path outside = Files.createFile(temporary.resolve("outside.pdf"));
        Files.createSymbolicLink(root.resolve("linked.pdf"), outside);
        for (String invalid : List.of("../outside.pdf", "linked.pdf", outside.toString())) {
            assertThatIOException().isThrownBy(() ->
                    EctConsultationFormRequestPrintAction22Action.consultationPdfPath(root.toFile(), invalid))
                    .withMessage("Invalid consultation PDF attachment");
        }
    }

    /** A verification failure must leave no printable consultation PDF behind. */
    @Test
    @DisplayName("should refuse direct printing when the stored consultation signature cannot be verified")
    void shouldRefuseDirectPrint_whenStoredSignatureCannotBeVerified() {
        consultationPdfCreatorConstruction.close();
        consultationPdfCreatorConstruction = mockConstruction(ConsultationPDFCreator.class,
                (mock, context) -> doAnswer(invocation -> {
                    throw ConsultationPDFCreator.reportSignaturePrintFailure(request,
                            new ConsultationPDFCreator.SignatureRenderingException(
                                    "signature ownership cannot be established", null));
                }).when(mock).printPdf(any()));

        String result = action.execute();

        assertThat(result).isEqualTo("error");
        assertThat(request.getAttribute("printError")).isEqualTo(Boolean.TRUE);
        assertThat((String) request.getAttribute("errorMessage"))
                .contains("stored signature could not be verified or rendered");
        assertThat(response.getContentAsByteArray()).isEmpty();
        assertThat(response.getContentType()).isNull();
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 1, 31, 32, 33, 1025})
    @SuppressWarnings("unchecked")
    void shouldPreserveExactPdfBytes_whenBuffersHaveUnusedCapacity(int length) throws Exception {
        byte[] payload = new byte[length];
        for (int index = 0; index < length; index++) {
            payload[index] = (byte) (index * 31 + length);
        }
        consultationPdfCreatorConstruction.close();
        consultationPdfCreatorConstruction = mockConstruction(ConsultationPDFCreator.class, (creator, context) ->
                doAnswer(invocation -> {
                    ((OutputStream) context.arguments().get(1)).write(payload);
                    return null;
                }).when(creator).printPdf(any()));

        EDoc image = mock(EDoc.class);
        when(image.getDocId()).thenReturn("10");
        Path imageRoot = Path.of(io.github.carlos_emr.CarlosProperties.getInstance().getProperty("DOCUMENT_DIR"));
        Files.createDirectories(imageRoot);
        Path imageFile = Files.createTempFile(imageRoot, "consult-image-", ".png");
        when(image.getFileName()).thenReturn(imageFile.getFileName().toString());
        when(image.isPrintable()).thenReturn(true);
        when(image.isImage()).thenReturn(true);
        eDocUtilMock.when(() -> EDocUtil.listDocs(any(), eq("1"), eq("42"), anyBoolean()))
                .thenReturn(new ArrayList<>(List.of(image)));
        when(ctlDocumentDao.findDocumentNosForDemographic(eq(1), anyCollection())).thenReturn(List.of(10));
        commonLabResultDataConstruction.close();
        LabResultData lab = new LabResultData(LabResultData.HL7TEXT);
        lab.setSegmentID("30");
        commonLabResultDataConstruction = mockConstruction(CommonLabResultData.class, (data, context) ->
                when(data.populateLabResultsData(any(), eq("1"), eq("42"), anyBoolean()))
                        .thenReturn(new ArrayList<>(List.of(lab))));
        when(patientLabRoutingDao.findLabNosForDemographic(eq(1), eq(PatientLabRoutingDao.HL7), anyCollection()))
                .thenReturn(List.of(30));
        HashMap<String, Object> hrm = new HashMap<>();
        hrm.put("id", 7);
        when(consultationManager.getAttachedHRMDocuments(loggedInInfo, "1", "42"))
                .thenReturn(new ArrayList<>(List.of(hrm)));

        List<Path> labFiles = new ArrayList<>();
        NioFileManager fileManager = spy(new NioFileManagerImpl());
        doAnswer(invocation -> {
            Path file = (Path) invocation.callRealMethod();
            labFiles.add(file);
            return file;
        }).when(fileManager).saveTempFile(eq("consultationLab"), any(ByteArrayOutputStream.class));
        registerMock(NioFileManager.class, fileManager);
        try (MockedConstruction<ImagePDFCreator> images = mockConstruction(ImagePDFCreator.class, (creator, context) ->
                     doAnswer(invocation -> {
                         ((OutputStream) context.arguments().get(1)).write(payload);
                         return null;
                     }).when(creator).printPdf());
             MockedConstruction<LabPDFCreator> labs = mockConstruction(LabPDFCreator.class, (creator, context) ->
                     doAnswer(invocation -> {
                         Path labFile = invocation.getArgument(0, java.io.File.class).toPath();
                         if (Files.getFileStore(labFile).supportsFileAttributeView("posix")) {
                             assertThat(Files.getPosixFilePermissions(labFile.getParent())).isEqualTo(
                                     java.nio.file.attribute.PosixFilePermissions.fromString("rwx------"));
                         }
                         invocation.getArgument(1, OutputStream.class).write(payload);
                         return null;
                     }).when(creator).addEmbeddedDocuments(any(), any()));
             MockedConstruction<HRMPDFCreator> hrms = mockConstruction(HRMPDFCreator.class, (creator, context) ->
                     doAnswer(invocation -> {
                         ((OutputStream) context.arguments().getFirst()).write(payload);
                         return null;
                     }).when(creator).printPdf());
             MockedStatic<ConcatPDF> concat = mockStatic(ConcatPDF.class)) {
            concat.when(() -> ConcatPDF.concat(any(List.class), any(OutputStream.class))).thenAnswer(invocation -> {
                List<Object> streams = invocation.getArgument(0);
                assertThat(streams).hasSize(4);
                for (Object stream : streams) {
                    assertThat(((InputStream) stream).readAllBytes()).containsExactly(payload);
                }
                invocation.getArgument(1, OutputStream.class).write(payload);
                return 0;
            });

            assertThat(action.execute()).isEqualTo(ActionSupport.NONE);
            assertThat(response.getContentAsByteArray()).containsExactly(payload);
            assertThat(images.constructed()).hasSize(1);
            assertThat(labs.constructed()).hasSize(1);
            assertThat(hrms.constructed()).hasSize(1);
            assertThat(labFiles).hasSize(1);
            assertThat(labFiles.getFirst()).doesNotExist();
            assertThat(labFiles.getFirst().getParent()).doesNotExist();
        } finally {
            Files.deleteIfExists(imageFile);
        }
    }

    @Test
    @DisplayName("should refuse to print a consult for a patient the provider is restricted from, before reading attachments")
    void shouldRefusePrint_whenPatientIsRestricted() {
        // General consult read is granted; the restriction is on this consult's own patient.
        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_con"), eq("r"), eq("1"))).thenReturn(false);

        assertThatThrownBy(action::execute)
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_con)");

        eDocUtilMock.verifyNoInteractions();
        verifyNoInteractions(consultationManager, faxManager);
        assertThat(response.getContentAsByteArray()).isEmpty();
    }

    @Test
    @DisplayName("should check the consult's own patient, not the submitted one, before reading attachments")
    void shouldRefusePrint_whenOnlyTheSubmittedPatientIsAllowed() {
        // The submitted patient is one the provider may read; consult 42's saved patient (1) is not.
        request.setParameter("demographicNo", "2");
        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_con"), eq("r"), eq("2"))).thenReturn(true);
        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_con"), eq("r"), eq("1"))).thenReturn(false);

        assertThatThrownBy(action::execute)
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_con)");

        verify(securityInfoManager).hasPrivilege(loggedInInfo, "_con", "r", "1");
        eDocUtilMock.verifyNoInteractions();
        assertThat(response.getContentAsByteArray()).isEmpty();
    }

    @Test
    @DisplayName("should fail the print, streaming nothing, when an attached document's file cannot be read")
    void shouldFailPrint_whenAttachedDocumentFileCannotBeRead() throws Exception {
        EDoc missing = new EDoc();
        missing.setDocId("41");
        missing.setFileName("FAKE-missing-" + System.nanoTime() + ".pdf");
        missing.setContentType("application/pdf");
        eDocUtilMock.when(() -> EDocUtil.listDocs(any(), any(), any(), anyBoolean()))
                .thenReturn(new ArrayList<>(List.of(missing)));
        // The patient's own document, so it passes the owner filter and reaches the readability check.
        when(ctlDocumentDao.findDocumentNosForDemographic(eq(1), anyCollection())).thenReturn(List.of(41));

        try (MockedStatic<ConcatPDF> concatPdfMock = mockStatic(ConcatPDF.class)) {
            String result = action.execute();

            assertThat(result).isEqualTo("error");
            assertThat(request.getAttribute("printError")).isEqualTo(Boolean.TRUE);
            assertThat(response.getContentAsByteArray()).isEmpty();
            concatPdfMock.verifyNoInteractions();
        }
    }

    @Test
    @DisplayName("should return NONE after a successful print whose bytes were already streamed")
    void shouldReturnNone_afterSuccessfulPrintStreaming() throws Exception {
        // No attachments; ConcatPDF is stubbed inert so the (mock-inert) consultation PDF
        // concatenates trivially. The direct-response contract requires NONE after streaming —
        // a named result (or bare null) lets Struts write page content into the committed
        // binary response.
        try (MockedStatic<ConcatPDF> concatPdfMock = mockStatic(ConcatPDF.class)) {
            String result = action.execute();

            assertThat(result).isEqualTo(ActionSupport.NONE);
            assertThat(request.getAttribute("printError")).isNull();
        }
    }

    @Test
    @DisplayName("should return NONE when a stream close fails after a fully successful print")
    void shouldReturnNone_whenStreamCloseFailsAfterSuccessfulPrint() throws Exception {
        // A cleanup-only close failure after the PDF bytes were streamed must not flip the
        // result to "error": Struts would forward an error JSP into the committed binary
        // response — exactly the direct-response corruption CLAUDE.md forbids.
        Path attachedForm = createRenderedPdf();
        try {
            EFormData eForm = mock(EFormData.class);
            when(eForm.getId()).thenReturn(7);
            when(eForm.getDemographicId()).thenReturn(1);
            when(eForm.getFormName()).thenReturn("Diabetes Flow Sheet");
            when(consultationManager.getAttachedEForms("42")).thenReturn(List.of(eForm));
            when(faxManager.renderFaxDocument(loggedInInfo, FaxManager.TransactionType.EFORM, 7, 1))
                    .thenReturn(attachedForm);

            InputStream closeThrowingStream = new ByteArrayInputStream(new byte[0]) {
                @Override
                public void close() throws IOException {
                    throw new IOException("close failed");
                }
            };

            try (MockedStatic<ConcatPDF> concatPdfMock = mockStatic(ConcatPDF.class);
                 MockedStatic<Files> filesMock = mockStatic(Files.class, CALLS_REAL_METHODS)) {
                filesMock.when(() -> Files.newInputStream(attachedForm)).thenReturn(closeThrowingStream);

                String result = action.execute();

                assertThat(result).isEqualTo(ActionSupport.NONE);
                assertThat(request.getAttribute("printError")).isNull();
            }
        } finally {
            Files.deleteIfExists(attachedForm);
        }
    }

    @Test
    void shouldStreamOmissionNoticeBeforeAttachments_whenStoredFormAndHrmAreUnavailable() throws Exception {
        var formRow = new io.github.carlos_emr.carlos.commn.model.ConsultDocs(42, 701, "F", "999998");
        var hrmRow = new io.github.carlos_emr.carlos.commn.model.ConsultDocs(42, 801, "H", "999998");
        when(consultationManager.getAttachedDocumentsByType(loggedInInfo, 42, "F")).thenReturn(List.of(formRow));
        when(consultationManager.getAttachedDocumentsByType(loggedInInfo, 42, "H")).thenReturn(List.of(hrmRow));
        Path attachedForm = createRenderedPdf();
        EFormData eform = mock(EFormData.class);
        when(eform.getId()).thenReturn(7);
        when(eform.getDemographicId()).thenReturn(1);
        when(consultationManager.getAttachedEForms("42")).thenReturn(List.of(eform));
        when(faxManager.renderFaxDocument(loggedInInfo, FaxManager.TransactionType.EFORM, 7, 1)).thenReturn(attachedForm);
        try (MockedStatic<ConcatPDF> concat = mockStatic(ConcatPDF.class)) {
            concat.when(() -> ConcatPDF.concat(org.mockito.ArgumentMatchers.<List<Object>>any(), any(java.io.OutputStream.class))).thenAnswer(invocation -> {
                List<?> parts = invocation.getArgument(0);
                assertThat(parts).hasSize(3);
                try (var notice = org.apache.pdfbox.Loader.loadPDF(((InputStream) parts.get(1)).readAllBytes())) {
                    String text = new org.apache.pdfbox.text.PDFTextStripper().getText(notice);
                    assertThat(text).contains("Attachments not included", "clinical form", "An attachment is unavailable")
                            .doesNotContain("701", "801", "HRM");
                }
                return 0;
            });
            assertThat(action.execute()).isEqualTo(ActionSupport.NONE);
            assertThat(response.getContentType()).isEqualTo("application/pdf");
        } finally {
            Files.deleteIfExists(attachedForm);
        }
    }

    @Test
    @DisplayName("should return error when an attached form has no metadata")
    void shouldReturnError_whenAttachedFormMetadataIsMissing() throws Exception {
        when(consultationManager.getAttachedForms(loggedInInfo, 42, 1))
                .thenReturn(Collections.singletonList(null));

        try (LogCapture logCapture = LogCapture.forLogger(EctConsultationFormRequestPrintAction22Action.class)) {
            String result = action.execute();

            assertThat(result).isEqualTo("error");
            assertThat(request.getAttribute("printError")).isEqualTo(Boolean.TRUE);
            assertThat(logCapture.events())
                    .anySatisfy(event -> {
                        assertThat(event.getThrown()).isInstanceOf(PDFGenerationException.class);
                        assertThat(event.getThrown().getMessage())
                                .contains("Attached form \"unknown\"")
                                .contains("form metadata is missing");
                    });
        }
    }

    private Path createRenderedPdf() throws IOException {
        Path root = Files.createDirectories(Path.of(System.getProperty("java.io.tmpdir"), "carlos-temp"));
        return Files.createTempFile(root, "consult-print-", ".pdf");
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {false, true})
    @DisplayName("should refuse a rendered attachment outside the application temp, directly or through a symlink")
    void shouldRefuseRenderedAttachmentOutsideApplicationTemp_withDirectPathOrSymlink(boolean symlink) throws Exception {
        Path foreign = Files.createTempFile("not-carlos-owned-", ".pdf");
        Path rendered = symlink ? createRenderedPdf() : foreign;
        try {
            if (symlink) {
                Files.delete(rendered);
                try {
                    Files.createSymbolicLink(rendered, foreign);
                } catch (UnsupportedOperationException | java.io.IOException unavailable) {
                    // Windows without the privilege, or a filesystem without symlinks: the direct case still runs.
                    org.junit.jupiter.api.Assumptions.assumeTrue(false, "symbolic links are not available here");
                }
            }
            EFormData eForm = mock(EFormData.class);
            when(eForm.getId()).thenReturn(7);
            when(eForm.getDemographicId()).thenReturn(1);
            when(consultationManager.getAttachedEForms("42")).thenReturn(List.of(eForm));
            when(faxManager.renderFaxDocument(loggedInInfo, FaxManager.TransactionType.EFORM, 7, 1))
                    .thenReturn(rendered);
            try (MockedStatic<ConcatPDF> concat = mockStatic(ConcatPDF.class)) {
                org.assertj.core.api.Assertions.assertThatThrownBy(action::execute)
                        .isInstanceOf(SecurityException.class);
                assertThat(response.getContentAsByteArray()).isEmpty();
                concat.verifyNoInteractions();
            }
        } finally {
            Files.deleteIfExists(rendered);
            Files.deleteIfExists(foreign);
        }
    }

    @Test
    @DisplayName("should return error and name the failing attachment when an attached form cannot be rendered")
    void shouldReturnErrorNamingFailedAttachment_whenAttachedFormRenderFails() throws Exception {
        servletActionContextMock.when(ServletActionContext::getServletContext)
                .thenReturn(new org.springframework.mock.web.MockServletContext());
        EctFormData.PatientForm form = mock(EctFormData.PatientForm.class);
        when(form.getFormName()).thenReturn("Rourke Growth Chart");
        when(form.getDemoNo()).thenReturn("2");
        when(form.getFormId()).thenReturn("55");
        when(consultationManager.getAttachedForms(loggedInInfo, 42, 1)).thenReturn(List.of(form));
        when(faxManager.renderFaxDocument(eq(loggedInInfo), eq(FaxManager.TransactionType.FORM),
                any(FormTransportContainer.class)))
                .thenThrow(new PDFGenerationException("renderer unavailable"));

        try (MockedConstruction<FormTransportContainer> transportConstruction =
                     mockConstruction(FormTransportContainer.class);
             LogCapture logCapture = LogCapture.forLogger(EctConsultationFormRequestPrintAction22Action.class)) {
            String result = action.execute();

            assertThat(result).isEqualTo("error");
            assertThat(request.getAttribute("printError")).isEqualTo(Boolean.TRUE);
            assertThat(transportConstruction.constructed()).hasSize(1);
            org.mockito.Mockito.verify(transportConstruction.constructed().get(0)).setDemographicNo("2");
            // The FORM leg wraps identically to the EFORM leg: attachment named, reason preserved.
            assertThat(logCapture.events())
                    .anySatisfy(event -> {
                        assertThat(event.getThrown()).isInstanceOf(PDFGenerationException.class);
                        assertThat(event.getThrown().getMessage())
                                .contains("Rourke Growth Chart")
                                .contains("renderer unavailable");
                    });
        }
    }

    @Test
    @DisplayName("should return error and name the failing attachment in the wrapped PDFGenerationException when an attached eForm cannot be rendered")
    void shouldReturnErrorNamingFailedAttachment_whenAttachedEformRenderFails() throws Exception {
        EFormData eForm = mock(EFormData.class);
        when(eForm.getId()).thenReturn(7);
        when(eForm.getDemographicId()).thenReturn(1);
        when(eForm.getFormName()).thenReturn("Diabetes Flow Sheet");
        when(consultationManager.getAttachedEForms("42")).thenReturn(List.of(eForm));
        when(faxManager.renderFaxDocument(loggedInInfo, FaxManager.TransactionType.EFORM, 7, 1))
                .thenThrow(new PDFGenerationException("renderer unavailable"));

        try (LogCapture logCapture = LogCapture.forLogger(EctConsultationFormRequestPrintAction22Action.class)) {
            String result = action.execute();

            assertThat(result).isEqualTo("error");
            assertThat(request.getAttribute("printError")).isEqualTo(Boolean.TRUE);
            // The wrapped exception names the failing attachment and preserves the renderer's reason,
            // replacing the pre-fix context-free NPE from Files.newInputStream(null).
            assertThat(logCapture.events())
                    .anySatisfy(event -> {
                        assertThat(event.getThrown()).isInstanceOf(PDFGenerationException.class);
                        assertThat(event.getThrown().getMessage())
                                .contains("Diabetes Flow Sheet")
                                .contains("renderer unavailable");
                    });
        }
    }

    @Test
    @DisplayName("should print only the consultation patient's own eForms and documents when consult docs reference another patient's")
    void shouldPrintOnlyOwnedAttachments_whenConsultDocsReferenceAnotherPatient(@TempDir Path documents) throws Exception {
        Path ownForm = createRenderedPdf();
        // The print refuses a document whose file cannot be read, so the owned one must exist.
        Path documentDir = Files.createTempDirectory("consult-print-docs-");
        Path ownPdf = Files.writeString(documentDir.resolve("own.pdf"), "FAKE PDF fixture");
        io.github.carlos_emr.CarlosProperties properties = io.github.carlos_emr.CarlosProperties.getInstance();
        String oldDocumentDir = properties.getProperty("DOCUMENT_DIR");
        properties.setProperty("DOCUMENT_DIR", documentDir.toString());
        try {
            EFormData ownEForm = mock(EFormData.class);
            when(ownEForm.getId()).thenReturn(7);
            when(ownEForm.getDemographicId()).thenReturn(1);
            EFormData foreignEForm = mock(EFormData.class);
            when(foreignEForm.getId()).thenReturn(8);
            when(consultationManager.getAttachedEForms("42")).thenReturn(List.of(ownEForm, foreignEForm));
            when(faxManager.renderFaxDocument(loggedInInfo, FaxManager.TransactionType.EFORM, 7, 1)).thenReturn(ownForm);

            EDoc ownDoc = printablePdf("10", "own.pdf");
            EDoc foreignDoc = printablePdf("11", "foreign.pdf");
            eDocUtilMock.when(() -> EDocUtil.listDocs(any(), eq("1"), eq("42"), anyBoolean()))
                    .thenReturn(new ArrayList<>(List.of(ownDoc, foreignDoc)));
            when(ctlDocumentDao.findDocumentNosForDemographic(eq(1), anyCollection())).thenReturn(List.of(10));

            Files.copy(ownForm, documents.resolve("own.pdf"));
            CarlosProperties config = spy(CarlosProperties.getInstance());
            doReturn(documents.toString()).when(config).getProperty("DOCUMENT_DIR");
            try (var propertyMock = mockStatic(CarlosProperties.class);
                 MockedStatic<ConcatPDF> concatPdfMock = mockStatic(ConcatPDF.class)) {
                propertyMock.when(CarlosProperties::getInstance).thenReturn(config);
                String result = action.execute();

                assertThat(result).isEqualTo(ActionSupport.NONE);
                verify(faxManager, never()).renderFaxDocument(loggedInInfo, FaxManager.TransactionType.EFORM, 8, 1);
                @SuppressWarnings("unchecked")
                ArgumentCaptor<List<Object>> printed = ArgumentCaptor.forClass(List.class);
                concatPdfMock.verify(() -> ConcatPDF.concat(printed.capture(), any()));
                assertThat(printed.getValue()).anySatisfy(item -> assertThat(String.valueOf(item)).endsWith("own.pdf"));
                assertThat(printed.getValue()).noneSatisfy(item -> assertThat(String.valueOf(item)).endsWith("foreign.pdf"));
            }
        } finally {
            if (oldDocumentDir == null) properties.remove("DOCUMENT_DIR");
            else properties.setProperty("DOCUMENT_DIR", oldDocumentDir);
            Files.deleteIfExists(ownPdf);
            Files.deleteIfExists(documentDir);
            Files.deleteIfExists(ownForm);
        }
    }

    @Test
    @DisplayName("should log and leave out a printable document that is neither an image nor a PDF")
    void shouldLeaveOutPrintableDocument_whenItIsNeitherImageNorPdf() {
        EDoc spreadsheet = mock(EDoc.class);
        when(spreadsheet.getDocId()).thenReturn("10");
        when(spreadsheet.isPrintable()).thenReturn(true);
        when(spreadsheet.getType()).thenReturn("spreadsheet");
        eDocUtilMock.when(() -> EDocUtil.listDocs(any(), eq("1"), eq("42"), anyBoolean()))
                .thenReturn(new ArrayList<>(List.of(spreadsheet)));
        when(ctlDocumentDao.findDocumentNosForDemographic(eq(1), anyCollection())).thenReturn(List.of(10));

        try (var _ = withDocumentDir(null);
             MockedStatic<ConcatPDF> concatPdfMock = mockStatic(ConcatPDF.class);
             LogCapture logCapture = LogCapture.forLogger(EctConsultationFormRequestPrintAction22Action.class)) {
            assertThat(action.execute()).isEqualTo(ActionSupport.NONE);

            @SuppressWarnings("unchecked")
            ArgumentCaptor<List<Object>> printed = ArgumentCaptor.forClass(List.class);
            concatPdfMock.verify(() -> ConcatPDF.concat(printed.capture(), any()));
            // Only the consultation letter is printed; the unsupported document is named in the log.
            assertThat(printed.getValue()).hasSize(1);
            assertThat(logCapture.messages()).anySatisfy(message ->
                    assertThat(message).contains("spreadsheet is marked as printable"));
        }
    }

    @Test
    @DisplayName("should return the print error before writing when the packet merger skips a document")
    void shouldReturnPrintErrorBeforeWriting_whenPacketMergerSkipsDocument() {
        try (MockedStatic<ConcatPDF> concat = mockStatic(ConcatPDF.class)) {
            concat.when(() -> ConcatPDF.concat(anyList(), any(OutputStream.class))).thenReturn(1);

            assertThat(action.execute()).isEqualTo("error");

            assertThat(request.getAttribute("printError")).isEqualTo(Boolean.TRUE);
            assertThat(response.getHeader("Content-Disposition")).isNull();
            assertThat(response.getContentAsByteArray()).isEmpty();
        }
    }

    @org.junit.jupiter.params.ParameterizedTest
    @ValueSource(strings = {"success", "render", "embed"})
    @DisplayName("should protect and remove managed lab PDFs after successful or failed rendering")
    void shouldRemoveManagedLabPdf_whenRenderingCompletesOrFails(String outcome) throws Exception {
        Path temporaryRoot = Path.of(System.getProperty("java.io.tmpdir"));
        List<Path> staged = new ArrayList<>();
        try {
            NioFileManager fileManager = spy(new NioFileManagerImpl());
            doAnswer(invocation -> {
                Path file = (Path) invocation.callRealMethod();
                staged.add(file);
                assertThat(file).startsWith(temporaryRoot);
                if (file.getFileSystem().supportedFileAttributeViews().contains("posix")) {
                    assertThat(Files.getPosixFilePermissions(file.getParent())).isEqualTo(
                            java.nio.file.attribute.PosixFilePermissions.fromString("rwx------"));
                }
                return file;
            }).when(fileManager).saveTempFile(eq("consultationLab"), any(ByteArrayOutputStream.class));
            registerMock(NioFileManager.class, fileManager);
            listOwnedHl7Lab();
            try (MockedStatic<ConcatPDF> concat = mockStatic(ConcatPDF.class);
                 MockedConstruction<LabPDFCreator> creators = mockConstruction(LabPDFCreator.class, (creator, context) -> {
                         doAnswer(invocation -> {
                             assertThat(staged.getFirst()).exists();
                             if (outcome.equals("render")) throw new IOException("synthetic lab render failure");
                             return null;
                         }).when(creator).printPdf();
                         doAnswer(invocation -> {
                             assertThat(staged.getFirst()).exists();
                             if (outcome.equals("embed")) throw new IOException("synthetic lab embed failure");
                             return null;
                         }).when(creator).addEmbeddedDocuments(any(), any());
                 })) {
                assertThat(action.execute()).isEqualTo(outcome.equals("success") ? ActionSupport.NONE : "error");
                assertThat(request.getAttribute("printError")).isEqualTo(outcome.equals("success") ? null : Boolean.TRUE);
                assertThat(creators.constructed()).hasSize(1);
                assertThat(staged).hasSize(1);
                assertThat(staged.getFirst()).doesNotExist();
                assertThat(staged.getFirst().getParent()).doesNotExist();
            }
        } finally {
            for (Path file : staged) {
                Files.deleteIfExists(file);
                Files.deleteIfExists(file.getParent());
            }
        }
    }

    @org.junit.jupiter.params.ParameterizedTest
    @CsvSource({"false, IOException", "true, IOException", "false, SecurityException", "true, SecurityException"})
    @DisplayName("should preserve the render result and attempt both deletions when cleanup fails")
    void shouldPreserveRenderResult_whenLabCleanupFails(boolean renderFails, String cleanupType) throws Exception {
        Path labPdf = new NioFileManagerImpl().saveTempFile("consultationLab", new ByteArrayOutputStream());
        NioFileManager fileManager = mock(NioFileManager.class);
        when(fileManager.saveTempFile(eq("consultationLab"), any(ByteArrayOutputStream.class))).thenReturn(labPdf);
        registerMock(NioFileManager.class, fileManager);
        listOwnedHl7Lab();
        String primaryMessage = "synthetic primary lab failure";
        try (LogCapture logs = LogCapture.forLogger(EctConsultationFormRequestPrintAction22Action.class);
             MockedStatic<ConcatPDF> concat = mockStatic(ConcatPDF.class);
             MockedStatic<Files> files = mockStatic(Files.class, invocation -> {
                 if (invocation.getMethod().getName().equals("deleteIfExists")) {
                     if (cleanupType.equals("SecurityException")) {
                         throw new SecurityException("sensitive patient path");
                     }
                     throw new IOException("sensitive patient path");
                 }
                 return invocation.callRealMethod();
             });
             MockedConstruction<LabPDFCreator> creators = mockConstruction(LabPDFCreator.class, (creator, context) ->
                     doAnswer(invocation -> {
                         if (renderFails) throw new IOException(primaryMessage);
                         return null;
                     }).when(creator).printPdf())) {
            assertThat(action.execute()).isEqualTo(renderFails ? "error" : ActionSupport.NONE);
            files.verify(() -> Files.deleteIfExists(labPdf));
            files.verify(() -> Files.deleteIfExists(labPdf.getParent()));
            assertThat(logs.events()).filteredOn(event -> event.getLevel() == org.apache.logging.log4j.Level.WARN)
                    .hasSize(2).allSatisfy(event -> {
                        assertThat(event.getMessage().getFormattedMessage()).isIn(
                                "Failed to remove consultation lab temporary file (" + cleanupType + ")",
                                "Failed to remove consultation lab temporary directory (" + cleanupType + ")");
                        assertThat(event.getThrown()).isNull();
                    });
            if (renderFails) {
                assertThat(logs.events()).anySatisfy(event -> {
                    assertThat(event.getLevel()).isEqualTo(org.apache.logging.log4j.Level.ERROR);
                    assertThat(event.getThrown()).isInstanceOf(PDFGenerationException.class)
                            .hasMessageContaining("Attached LAB 30", "IOException");
                });
            }
        } finally {
            Files.deleteIfExists(labPdf);
            Files.deleteIfExists(labPdf.getParent());
        }
    }

    private void listOwnedHl7Lab() {
        commonLabResultDataConstruction.close();
        LabResultData lab = new LabResultData(LabResultData.HL7TEXT);
        lab.setSegmentID("30");
        commonLabResultDataConstruction = mockConstruction(CommonLabResultData.class, (data, context) ->
                when(data.populateLabResultsData(any(), eq("1"), eq("42"), anyBoolean()))
                        .thenReturn(new ArrayList<>(List.of(lab))));
        when(patientLabRoutingDao.findLabNosForDemographic(eq(1), eq(PatientLabRoutingDao.HL7), anyCollection()))
                .thenReturn(List.of(30));
    }

    @Test
    @DisplayName("should not render an attached lab that is not the consultation patient's HL7 lab")
    void shouldSkipLab_whenNotOwnedAsHl7ByConsultationPatient() throws Exception {
        commonLabResultDataConstruction.close();
        LabResultData foreignLab = new LabResultData(LabResultData.HL7TEXT);
        foreignLab.setSegmentID("999");
        commonLabResultDataConstruction = mockConstruction(CommonLabResultData.class, (labData, context) ->
                when(labData.populateLabResultsData(any(), eq("1"), eq("42"), anyBoolean()))
                        .thenReturn(new ArrayList<>(List.of(foreignLab))));

        try (MockedStatic<ConcatPDF> concatPdfMock = mockStatic(ConcatPDF.class);
             MockedConstruction<LabPDFCreator> labPdfConstruction = mockConstruction(LabPDFCreator.class)) {
            String result = action.execute();

            assertThat(result).isEqualTo(ActionSupport.NONE);
            assertThat(labPdfConstruction.constructed()).isEmpty();
            verify(patientLabRoutingDao).findLabNosForDemographic(eq(1), eq(PatientLabRoutingDao.HL7), anyCollection());
        }
    }

    /**
     * Lab identifier consistency: a consultation stores a lab as a bare number. A CML lab whose
     * number equals one of the patient's own HL7 lab numbers passed the HL7-only ownership check by
     * number alone, and LabPDFCreator then printed that other, unattached HL7 lab.
     */
    @Test
    @DisplayName("should not render a non-HL7 lab even when its number matches one of the patient's HL7 labs")
    void shouldSkipLab_whenListedLabTypeIsNotHl7() throws Exception {
        commonLabResultDataConstruction.close();
        LabResultData cmlLab = new LabResultData(LabResultData.CML);
        cmlLab.setSegmentID("30");
        commonLabResultDataConstruction = mockConstruction(CommonLabResultData.class, (labData, context) ->
                when(labData.populateLabResultsData(any(), eq("1"), eq("42"), anyBoolean()))
                        .thenReturn(new ArrayList<>(List.of(cmlLab))));
        org.mockito.Mockito.lenient().when(patientLabRoutingDao.findLabNosForDemographic(eq(1), eq(PatientLabRoutingDao.HL7), anyCollection()))
                .thenReturn(List.of(30));

        try (MockedStatic<ConcatPDF> concatPdfMock = mockStatic(ConcatPDF.class);
             MockedConstruction<LabPDFCreator> labPdfConstruction = mockConstruction(LabPDFCreator.class)) {
            String result = action.execute();

            assertThat(result).isEqualTo(ActionSupport.NONE);
            assertThat(labPdfConstruction.constructed()).isEmpty();
        }
    }

    /**
     * Issue #4693: the lab the PDF cannot draw is still attached. The legacy print names it on a
     * page right after the consultation letter instead of leaving it out without a word.
     */
    @Test
    @DisplayName("should print the HL7 lab and name the MDS lab on a page after the consultation letter")
    @SuppressWarnings("unchecked")
    void shouldNameMdsLabAfterConsultationLetter_whenConsultHasHl7AndMdsLabs() throws Exception {
        commonLabResultDataConstruction.close();
        LabResultData hl7Lab = new LabResultData(LabResultData.HL7TEXT);
        hl7Lab.setSegmentID("30");
        LabResultData mdsLab = new LabResultData(LabResultData.MDS);
        mdsLab.setSegmentID("20");
        mdsLab.discipline = "Hem/Chem/Other";
        mdsLab.dateTime = "2024-03-05 10:22:00";
        commonLabResultDataConstruction = mockConstruction(CommonLabResultData.class, (labData, context) ->
                when(labData.populateLabResultsData(any(), eq("1"), eq("42"), anyBoolean()))
                        .thenReturn(new ArrayList<>(List.of(hl7Lab, mdsLab))));
        when(patientLabRoutingDao.findLabNosForDemographic(eq(1), eq(PatientLabRoutingDao.HL7), anyCollection()))
                .thenReturn(List.of(30));

        try (MockedStatic<ConcatPDF> concatPdfMock = mockStatic(ConcatPDF.class);
             MockedConstruction<LabPDFCreator> labPdfConstruction = mockConstruction(LabPDFCreator.class)) {
            String result = action.execute();

            assertThat(result).isEqualTo(ActionSupport.NONE);
            ArgumentCaptor<List<Object>> packet = ArgumentCaptor.forClass(List.class);
            concatPdfMock.verify(() -> ConcatPDF.concat(packet.capture(), any(java.io.OutputStream.class)));
            // The consultation letter, the page naming the MDS lab, then the HL7 lab.
            assertThat(packet.getValue()).hasSize(3);
            byte[] notice = ((InputStream) packet.getValue().get(1)).readAllBytes();
            try (org.apache.pdfbox.pdmodel.PDDocument document = org.apache.pdfbox.Loader.loadPDF(notice)) {
                assertThat(new org.apache.pdfbox.text.PDFTextStripper().getText(document))
                        .contains("MDS lab result: Hem/Chem/Other, 2024-03-05 10:22:00");
            }
            assertThat(labPdfConstruction.constructed()).hasSize(1);
            assertThat(request.getAttribute("segmentID")).isEqualTo("30");
        }
    }

    @Test
    @DisplayName("should take the patient from the stored consultation when the demographicNo parameter names another patient")
    void shouldUseStoredConsultationPatient_whenDemographicParameterDiffers() throws Exception {
        request.setParameter("demographicNo", "2");

        try (MockedStatic<ConcatPDF> concatPdfMock = mockStatic(ConcatPDF.class)) {
            String result = action.execute();

            assertThat(result).isEqualTo(ActionSupport.NONE);
            eDocUtilMock.verify(() -> EDocUtil.listDocs(any(), eq("1"), eq("42"), anyBoolean()));
            eDocUtilMock.verify(() -> EDocUtil.listDocs(any(), eq("2"), any(), anyBoolean()), never());
            verify(consultationManager).getAttachedForms(loggedInInfo, 42, 1);
            verify(consultationManager).getAttachedHRMDocuments(loggedInInfo, "1", "42");
        }
    }

    @Test
    @DisplayName("should return error without rendering when the consultation request does not exist")
    void shouldReturnError_whenConsultationRequestUnknown() {
        request.setParameter("reqId", "43");

        String result = action.execute();

        assertThat(result).isEqualTo("error");
        assertThat(request.getAttribute("printError")).isEqualTo(Boolean.TRUE);
        assertThat(consultationPdfCreatorConstruction.constructed()).isEmpty();
        verify(consultationManager, never()).getAttachedEForms(any());
    }

    private static EDoc printablePdf(String docId, String fileName) {
        EDoc doc = mock(EDoc.class);
        when(doc.getDocId()).thenReturn(docId);
        org.mockito.Mockito.lenient().when(doc.isPrintable()).thenReturn(true);
        org.mockito.Mockito.lenient().when(doc.isPDF()).thenReturn(true);
        org.mockito.Mockito.lenient().when(doc.getFileName()).thenReturn(fileName);
        return doc;
    }

    @Test
    @DisplayName("should refuse to print when the user may not access the stored consultation's patient")
    void shouldRefusePrint_whenPatientAccessDenied() {
        when(securityInfoManager.isAllowedAccessToPatientRecord(any(LoggedInInfo.class), eq(1))).thenReturn(false);

        org.assertj.core.api.Assertions.assertThatThrownBy(() -> action.execute())
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_con)");

        assertThat(consultationPdfCreatorConstruction.constructed()).isEmpty();
        eDocUtilMock.verifyNoInteractions();
        verify(consultationManager, never()).getAttachedEForms(any());
    }

    @Test
    @DisplayName("should refuse to print when the user lacks consultation read access for the stored patient")
    void shouldRefusePrint_whenPatientScopedConsultReadDenied() {
        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_con"), eq("r"), eq("1"))).thenReturn(false);

        org.assertj.core.api.Assertions.assertThatThrownBy(() -> action.execute())
                .isInstanceOf(SecurityException.class);

        assertThat(consultationPdfCreatorConstruction.constructed()).isEmpty();
        verify(consultationManager, never()).getAttachedEForms(any());
    }

    /**
     * Issue #6345: only a printed stored document reads {@code DOCUMENT_DIR}. A packet without one
     * prints while the setting is absent or blank; the letter and an attached eForm are merged and
     * streamed as before.
     */
    @ParameterizedTest
    @org.junit.jupiter.params.provider.NullAndEmptySource
    @ValueSource(strings = "   ")
    @DisplayName("should print the packet when no stored document needs the unset document directory")
    void shouldPrintPacket_whenNoStoredDocumentNeedsUnsetDocumentDir(String documentDir) throws Exception {
        byte[] letter = "%PDF-1.4 synthetic consultation letter".getBytes(java.nio.charset.StandardCharsets.US_ASCII);
        byte[] eFormPdf = "%PDF-1.4 synthetic eForm".getBytes(java.nio.charset.StandardCharsets.US_ASCII);
        consultationPdfCreatorConstruction.close();
        consultationPdfCreatorConstruction = mockConstruction(ConsultationPDFCreator.class, (creator, context) ->
                doAnswer(invocation -> {
                    ((OutputStream) context.arguments().get(1)).write(letter);
                    return null;
                }).when(creator).printPdf(any()));
        Path renderedEForm = createRenderedPdf();
        try {
            Files.write(renderedEForm, eFormPdf);
            EFormData eForm = mock(EFormData.class);
            when(eForm.getId()).thenReturn(7);
            when(eForm.getDemographicId()).thenReturn(1);
            when(consultationManager.getAttachedEForms("42")).thenReturn(List.of(eForm));
            when(faxManager.renderFaxDocument(loggedInInfo, FaxManager.TransactionType.EFORM, 7, 1))
                    .thenReturn(renderedEForm);

            try (var _ = withDocumentDir(documentDir);
                 MockedStatic<ConcatPDF> concat = mockStatic(ConcatPDF.class)) {
                concat.when(() -> ConcatPDF.concat(anyList(), any(OutputStream.class))).thenAnswer(invocation -> {
                    OutputStream merged = invocation.getArgument(1);
                    for (Object part : invocation.<List<?>>getArgument(0)) {
                        merged.write(((InputStream) part).readAllBytes());
                    }
                    return 0;
                });

                assertThat(action.execute()).isEqualTo(ActionSupport.NONE);

                assertThat(request.getAttribute("printError")).isNull();
                assertThat(response.getContentType()).isEqualTo("application/pdf");
                assertThat(response.getHeader("Content-Disposition")).startsWith("inline; filename=\"combinedPDF-");
                ByteArrayOutputStream expected = new ByteArrayOutputStream();
                expected.write(letter);
                expected.write(eFormPdf);
                assertThat(response.getContentAsByteArray()).isEqualTo(expected.toByteArray());
            }
        } finally {
            Files.deleteIfExists(renderedEForm);
        }
    }

    /**
     * Issue #6345: a printed stored image or PDF needs {@code DOCUMENT_DIR}. With the setting absent
     * or blank the action gives its ordinary print error before anything is rendered, merged or
     * written, so no error page can be appended to a committed PDF response.
     */
    @ParameterizedTest
    @CsvSource(value = {"true, UNSET", "false, UNSET", "true, ''", "false, '   '"}, nullValues = "UNSET")
    @DisplayName("should return the print error before writing when a stored document needs the unset document directory")
    void shouldReturnPrintErrorBeforeWriting_whenStoredDocumentNeedsUnsetDocumentDir(boolean image, String documentDir) {
        listOwnedStoredDocument(image, image ? "synthetic-scan.png" : "synthetic-report.pdf");

        try (var _ = withDocumentDir(documentDir);
             MockedStatic<ConcatPDF> concat = mockStatic(ConcatPDF.class);
             MockedConstruction<ImagePDFCreator> images = mockConstruction(ImagePDFCreator.class);
             LogCapture logs = LogCapture.forLogger(EctConsultationFormRequestPrintAction22Action.class)) {
            assertThat(action.execute()).isEqualTo("error");

            assertThat(request.getAttribute("printError")).isEqualTo(Boolean.TRUE);
            assertThat(images.constructed()).isEmpty();
            concat.verifyNoInteractions();
            assertThat(response.isCommitted()).isFalse();
            assertThat(response.getContentType()).isNull();
            assertThat(response.getHeader("Content-Disposition")).isNull();
            assertThat(response.getContentAsByteArray()).isEmpty();
            assertThat(logs.events()).anySatisfy(event -> {
                assertThat(event.getThrown()).isInstanceOf(IOException.class);
                assertThat(event.getThrown().getMessage()).contains("DOCUMENT_DIR");
            });
        }
    }

    /** A DOCUMENT_DIR configured without a trailing separator still resolves the stored name inside it. */
    @Test
    @DisplayName("should resolve the stored image inside a document directory configured without a trailing separator")
    void shouldResolveStoredImageInsideDocumentDir_whenConfiguredWithoutTrailingSeparator(@TempDir Path documentDir)
            throws IOException {
        String storedName = "synthetic-scan.png";
        Path stored = Files.write(documentDir.resolve(storedName), new byte[]{1, 2, 3});
        listOwnedStoredDocument(true, storedName);

        try (var _ = withDocumentDir(documentDir.toString());
             var _ = mockStatic(ConcatPDF.class);
             MockedConstruction<ImagePDFCreator> images = mockConstruction(ImagePDFCreator.class)) {
            assertThat(action.execute()).isEqualTo(ActionSupport.NONE);

            assertThat(images.constructed()).hasSize(1);
            assertThat(request.getAttribute("imagePath")).isEqualTo(stored.toFile().getCanonicalPath());
        }
    }

    /** Attaches one printable stored document that belongs to the consultation patient. */
    private void listOwnedStoredDocument(boolean image, String fileName) {
        EDoc stored = mock(EDoc.class);
        when(stored.getDocId()).thenReturn("10");
        when(stored.isPrintable()).thenReturn(true);
        when(stored.isImage()).thenReturn(image);
        when(stored.isPDF()).thenReturn(!image);
        when(stored.getFileName()).thenReturn(fileName);
        eDocUtilMock.when(() -> EDocUtil.listDocs(any(), eq("1"), eq("42"), anyBoolean()))
                .thenReturn(new ArrayList<>(List.of(stored)));
        when(ctlDocumentDao.findDocumentNosForDemographic(eq(1), anyCollection())).thenReturn(List.of(10));
    }

    /**
     * Serves this thread the bundled configuration with {@code DOCUMENT_DIR} replaced by the given
     * value, {@code null} meaning absent; every other setting is read as usual.
     */
    private static MockedStatic<io.github.carlos_emr.CarlosProperties> withDocumentDir(String documentDir) {
        io.github.carlos_emr.CarlosProperties configuration = spy(io.github.carlos_emr.CarlosProperties.getInstance());
        doReturn(documentDir).when(configuration).getProperty("DOCUMENT_DIR");
        MockedStatic<io.github.carlos_emr.CarlosProperties> properties =
                mockStatic(io.github.carlos_emr.CarlosProperties.class, CALLS_REAL_METHODS);
        properties.when(io.github.carlos_emr.CarlosProperties::getInstance).thenReturn(configuration);
        return properties;
    }
}
