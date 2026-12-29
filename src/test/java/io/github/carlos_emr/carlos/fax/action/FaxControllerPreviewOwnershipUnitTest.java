/** Copyright (c) 2026 CARLOS Contributors. GPL version 3 or later. */
package io.github.carlos_emr.carlos.fax.action;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.dao.EFormDataDao;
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
import io.github.carlos_emr.carlos.managers.NioFileManager;
import java.io.IOException;
import java.util.List;
import java.util.Locale;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.model.EFormData;
import io.github.carlos_emr.carlos.commn.model.FaxJob;
import io.github.carlos_emr.carlos.documentManager.DocumentAttachmentManager;
import io.github.carlos_emr.carlos.managers.FaxManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

@Tag("unit")
class FaxControllerPreviewOwnershipUnitTest extends CarlosUnitTestBase {
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private FaxManager fax;
    private SecurityInfoManager security;
    private EFormDataDao eforms;
    private CtlDocumentDao links;
    private EFormData eform;
    private LoggedInInfo user;
    private Path directory;
    private Path pdf;
    private MockedStatic<CurrentRequest> context;
    private Map<String, FaxController.FaxPreviewClaim> claims;

    @BeforeEach
    void setUp() throws Exception {
        Path root = Path.of(System.getProperty("java.io.tmpdir"), "carlos-temp");
        Files.createDirectories(root);
        directory = Files.createTempDirectory(root, "preview-claim-test-");
        pdf = directory.resolve("owned.pdf");
        try (PDDocument document = new PDDocument()) {
            document.addPage(new PDPage());
            document.save(pdf.toFile());
        }
        request = new MockHttpServletRequest("GET", "/fax/faxAction");
        response = new MockHttpServletResponse();
        request.setParameter("faxFilePath", pdf.toString());
        user = mock(LoggedInInfo.class);
        when(user.getLoggedInProviderNo()).thenReturn("999998");
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), user);
        fax = createAndRegisterMock(FaxManager.class);
        security = createAndRegisterMock(SecurityInfoManager.class);
        createAndRegisterMock(DocumentAttachmentManager.class);
        eforms = createAndRegisterMock(EFormDataDao.class);
        links = createAndRegisterMock(CtlDocumentDao.class);
        createAndRegisterMock(PatientLabRoutingDao.class);
        createAndRegisterMock(QueueDocumentLinkDao.class);
        Document stored = new Document();
        stored.setDocumentNo(77);
        stored.setRestrictToProgram(false);
        when(createAndRegisterMock(DocumentDao.class).find(77)).thenReturn(stored);
        eform = new EFormData();
        eform.setDemographicId(10);
        when(eforms.find(77)).thenReturn(eform);
        when(security.hasPrivilege(eq(user), anyString(), eq("r"), any())).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(user, 10)).thenReturn(true);
        when(fax.resolveAndValidateFilePath(pdf.toString())).thenReturn(pdf);
        claims = new ConcurrentHashMap<>();
        claims.put(pdf.toString(), new FaxController.FaxPreviewClaim(77, 10, "999998"));
        request.getSession().setAttribute(FaxController.CLAIMED_FAX_FILE_PATHS_SESSION_KEY, claims);
        context = mockStatic(CurrentRequest.class);
        context.when(CurrentRequest::getRequest).thenReturn(request);
        context.when(CurrentRequest::getResponse).thenReturn(response);
    }

    @AfterEach
    void tearDown() throws Exception {
        if (context != null) context.close();
        if (pdf != null) Files.deleteIfExists(pdf);
        if (directory != null) Files.deleteIfExists(directory);
    }

    private void read(String operation) {
        if ("count".equals(operation)) newController(FaxController.class).getPageCount();
        else {
            if ("image".equals(operation)) request.setParameter("showAs", "image");
            newController(FaxController.class).getPreview();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"pdf", "image", "count"})
    void shouldDenyWarmDocumentPreview_whenARestrictedSecondaryPatientIsLinkedLater(String operation) throws Exception {
        claims.put(pdf.toString(), new FaxController.FaxPreviewClaim(FaxManager.TransactionType.DOCUMENT, 77, 10, "999998", false));
        EDoc document = new EDoc();
        document.setFileName("owned.pdf");
        document.setModule("demographic");
        document.setModuleId("10");
        when(links.findByDocumentNoAndModule(77, "demographic")).thenReturn(List.of(patientLink(10)));
        try (MockedStatic<EDocUtil> metadata = mockStatic(EDocUtil.class)) {
            metadata.when(() -> EDocUtil.getDoc("77")).thenReturn(document);
            read("pdf");
            assertThat(response.getStatus()).isEqualTo(200);
            assertThat(response.getContentAsByteArray()).startsWith("%PDF-".getBytes(java.nio.charset.StandardCharsets.US_ASCII));
            when(links.findByDocumentNoAndModule(77, "demographic"))
                    .thenReturn(List.of(patientLink(10), patientLink(20)));
            response = new MockHttpServletResponse();
            context.when(CurrentRequest::getResponse).thenReturn(response);
            clearInvocations(fax);
            metadata.clearInvocations();

            read(operation);

            assertThat(response.getStatus()).isEqualTo(403);
            assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
            assertThat(response.getContentAsByteArray()).isEmpty();
            metadata.verifyNoInteractions();
            verifyNoInteractions(fax);
            assertThat(claims).hasSize(1);
            assertThat(pdf).exists();
        }
    }

    @Test
    void shouldDenyDirectDocumentPreparationBeforeReadingMetadataOrStagingFiles_whenSecondaryPatientIsRestricted() {
        request.setMethod("POST");
        when(fax.getFaxGatewayAccounts(user)).thenReturn(List.of(mock(FaxConfig.class)));
        when(links.findByDocumentNoAndModule(77, "demographic"))
                .thenReturn(List.of(patientLink(10), patientLink(20)));
        NioFileManager files = createAndRegisterMock(NioFileManager.class);
        claims.clear();
        try (MockedStatic<EDocUtil> metadata = mockStatic(EDocUtil.class)) {
            FaxController action = newController(FaxController.class);
            action.setTransactionType("DOCUMENT");
            action.setTransactionId(77);
            action.setDemographicNo(10);
            assertThat(action.prepareFax()).isEqualTo(PageSupport.NONE);
            assertThat(response.getStatus()).isEqualTo(403);
            metadata.verifyNoInteractions();
            verifyNoInteractions(files);
            assertThat(claims).isEmpty();
        }
    }

    @Test
    @DisplayName("should answer 500 in the viewer's language when a document cannot be staged for faxing")
    void shouldAnswerInTheViewersLanguage_whenTheDocumentCannotBeStaged() throws Exception {
        request.setMethod("POST");
        request.addHeader("Accept-Language", "fr-CA");
        request.setPreferredLocales(List.of(Locale.CANADA_FRENCH));
        when(fax.getFaxGatewayAccounts(user)).thenReturn(List.of(mock(FaxConfig.class)));
        when(links.findByDocumentNoAndModule(77, "demographic")).thenReturn(List.of(patientLink(10)));
        NioFileManager files = createAndRegisterMock(NioFileManager.class);
        when(files.createTempFileFrom(eq("owned.pdf"), any())).thenThrow(new IOException("FAKE no space left"));
        EDoc document = new EDoc();
        document.setFileName("owned.pdf");
        document.setContentType("application/pdf");
        document.setModule("demographic");
        document.setModuleId("10");
        claims.clear();
        CarlosProperties properties = CarlosProperties.getInstance();
        String previousDocumentDir = properties.getProperty("DOCUMENT_DIR");
        properties.setProperty("DOCUMENT_DIR", directory.toString());
        try (MockedStatic<EDocUtil> metadata = mockStatic(EDocUtil.class)) {
            metadata.when(() -> EDocUtil.getDoc("77")).thenReturn(document);
            FaxController action = newController(FaxController.class);
            action.setTransactionType("DOCUMENT");
            action.setTransactionId(77);
            action.setDemographicNo(10);
            assertThat(action.prepareFax()).isEqualTo(PageSupport.NONE);
        } finally {
            if (previousDocumentDir == null) {
                properties.remove("DOCUMENT_DIR");
            } else {
                properties.setProperty("DOCUMENT_DIR", previousDocumentDir);
            }
        }
        verify(files).createTempFileFrom(eq("owned.pdf"), any());
        assertThat(response.getStatus()).isEqualTo(500);
        // fax.document.msgNotPrepared in oscarResources_fr, not the English it had before #6162.
        assertThat(response.getErrorMessage())
                .isEqualTo("Le document n\u2019a pas pu \u00eatre pr\u00e9par\u00e9 pour la t\u00e9l\u00e9copie.");
        assertThat(claims).isEmpty();
    }

    private CtlDocument patientLink(int patient) {
        CtlDocument row = new CtlDocument();
        row.setId(new CtlDocumentPK("demographic", patient, 77));
        return row;
    }

    @ParameterizedTest
    @ValueSource(strings = {"pdf", "image", "count"})
    void shouldDenyEveryUnownedOrRevokedPreviewBeforeFileAccess(String operation) {
        for (String reason : new String[] {"unclaimed", "other-session", "provider", "cancelled",
                "moved", "deleted", "eform-permission", "patient-permission"}) {
            claims.put(pdf.toString(), new FaxController.FaxPreviewClaim(77, 10, "999998"));
            request.getSession().setAttribute(FaxController.CLAIMED_FAX_FILE_PATHS_SESSION_KEY, claims);
            eform.setDemographicId(10);
            when(eforms.find(77)).thenReturn(eform);
            when(security.hasPrivilege(user, "_eform", "r", "10")).thenReturn(true);
            when(security.isAllowedAccessToPatientRecord(user, 10)).thenReturn(true);
            switch (reason) {
                case "unclaimed" -> claims.clear();
                case "other-session" -> request.getSession().removeAttribute(FaxController.CLAIMED_FAX_FILE_PATHS_SESSION_KEY);
                case "provider" -> claims.put(pdf.toString(), new FaxController.FaxPreviewClaim(77, 10, "999997"));
                case "cancelled" -> claims.put(pdf.toString(), new FaxController.FaxPreviewClaim(77, 10, "999998", true));
                case "moved" -> eform.setDemographicId(11);
                case "deleted" -> when(eforms.find(77)).thenReturn(null);
                case "eform-permission" -> when(security.hasPrivilege(user, "_eform", "r", "10")).thenReturn(false);
                case "patient-permission" -> when(security.isAllowedAccessToPatientRecord(user, 10)).thenReturn(false);
                default -> throw new AssertionError(reason);
            }
            response = new MockHttpServletResponse();
            context.when(CurrentRequest::getResponse).thenReturn(response);
            clearInvocations(fax);
            read(operation);
            assertThat(response.getStatus()).as(reason).isEqualTo(403);
            verifyNoInteractions(fax);
            assertThat(pdf).exists();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"pdf", "count"})
    void shouldAllowRepeatedOwnedReadsWithoutConsumingTheClaim(String operation) throws Exception {
        for (int i = 0; i < 2; i++) {
            response = new MockHttpServletResponse();
            context.when(CurrentRequest::getResponse).thenReturn(response);
            read(operation);
            assertThat(response.getStatus()).isEqualTo(200);
            if ("count".equals(operation)) assertThat(response.getContentAsString()).contains("\"pageCount\":1");
            else assertThat(response.getContentAsByteArray()).startsWith("%PDF-".getBytes(java.nio.charset.StandardCharsets.US_ASCII));
            assertThat(claims).hasSize(1);
            assertThat(claims.get(pdf.toString()).cancelled()).isFalse();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"pdf", "count"})
    void shouldNotFallBackToAPathWhenTheRequestedJobDoesNotExist(String operation) throws Exception {
        request.setParameter("jobId", "123");
        read(operation);
        assertThat(response.getStatus()).isEqualTo(404);
        verify(fax, never()).resolveAndValidateFilePath(anyString());
    }

    @Test
    void shouldDenyPageCountForAnotherPatientsQueuedJob() {
        request.setParameter("jobId", "123");
        FaxJob job = new FaxJob();
        job.setDemographicNo(11);
        when(fax.getFaxJob(user, 123)).thenReturn(job);
        newController(FaxController.class).getPageCount();
        assertThat(response.getStatus()).isEqualTo(403);
        verify(fax, never()).getPageCount(any(), anyInt());
    }

    @Test
    void shouldCountPages_forQueuedFaxOfUnlinkedDocument() {
        // Faxing a document no patient is linked to stores demographic 0 on the job. There is
        // no patient record to check, so Manage Faxes must still count its pages.
        request.setParameter("jobId", "124");
        FaxJob job = new FaxJob();
        job.setDemographicNo(0);
        when(fax.getFaxJob(user, 124)).thenReturn(job);
        when(fax.getPageCount(user, 124)).thenReturn(3);

        newController(FaxController.class).getPageCount();

        assertThat(response.getStatus()).isEqualTo(200);
        verify(fax).getPageCount(user, 124);
        verify(security, never()).isAllowedAccessToPatientRecord(eq(user), anyInt());
    }

    @Test
    void shouldPreviewQueuedFax_forUnlinkedDocument() throws Exception {
        request.setParameter("jobId", "125");
        FaxJob job = new FaxJob();
        job.setDemographicNo(0);
        job.setFile_name(pdf.toString());
        when(fax.getFaxJob(user, 125)).thenReturn(job);

        newController(FaxController.class).getPreview();

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentType()).startsWith("application/pdf");
        assertThat(response.getContentAsByteArray()).startsWith("%PDF-".getBytes(java.nio.charset.StandardCharsets.US_ASCII));
        verify(fax).resolveAndValidateFilePath(pdf.toString());
        verify(security, never()).isAllowedAccessToPatientRecord(eq(user), anyInt());
    }

    @Test
    void shouldPreviewQueuedFax_withoutDemographic() throws Exception {
        // Jobs that never carried a patient (e.g. received faxes) have no demographic at all.
        request.setParameter("jobId", "126");
        FaxJob job = new FaxJob();
        job.setFile_name(pdf.toString());
        when(fax.getFaxJob(user, 126)).thenReturn(job);

        newController(FaxController.class).getPreview();

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentType()).startsWith("application/pdf");
        assertThat(response.getContentAsByteArray()).startsWith("%PDF-".getBytes(java.nio.charset.StandardCharsets.US_ASCII));
        verify(fax).resolveAndValidateFilePath(pdf.toString());
        verify(security, never()).isAllowedAccessToPatientRecord(eq(user), anyInt());
    }

    @Test
    void shouldCountPages_forQueuedFaxWithoutDemographic() {
        request.setParameter("jobId", "127");
        when(fax.getFaxJob(user, 127)).thenReturn(new FaxJob());
        when(fax.getPageCount(user, 127)).thenReturn(2);

        newController(FaxController.class).getPageCount();

        assertThat(response.getStatus()).isEqualTo(200);
        verify(fax).getPageCount(user, 127);
        verify(security, never()).isAllowedAccessToPatientRecord(eq(user), anyInt());
    }

    @Test
    void shouldCountPages_forQueuedFaxOfAccessiblePatient() {
        request.setParameter("jobId", "128");
        FaxJob job = new FaxJob();
        job.setDemographicNo(10);
        when(fax.getFaxJob(user, 128)).thenReturn(job);
        when(fax.getPageCount(user, 128)).thenReturn(4);

        newController(FaxController.class).getPageCount();

        assertThat(response.getStatus()).isEqualTo(200);
        verify(security).isAllowedAccessToPatientRecord(user, 10);
        verify(fax).getPageCount(user, 128);
    }
}
