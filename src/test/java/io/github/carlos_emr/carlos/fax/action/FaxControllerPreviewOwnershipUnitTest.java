/** Copyright (c) 2026 CARLOS Contributors. GPL version 3 or later. */
package io.github.carlos_emr.carlos.fax.action;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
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

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.CtlDocumentDao;
import io.github.carlos_emr.carlos.commn.dao.DocumentDao;
import io.github.carlos_emr.carlos.commn.dao.EFormDataDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.QueueDocumentLinkDao;
import io.github.carlos_emr.carlos.commn.model.CtlDocument;
import io.github.carlos_emr.carlos.commn.model.CtlDocumentPK;
import io.github.carlos_emr.carlos.commn.model.Document;
import io.github.carlos_emr.carlos.commn.model.EFormData;
import io.github.carlos_emr.carlos.commn.model.FaxConfig;
import io.github.carlos_emr.carlos.documentManager.DocumentAttachmentManager;
import io.github.carlos_emr.carlos.documentManager.EDoc;
import io.github.carlos_emr.carlos.documentManager.EDocUtil;
import io.github.carlos_emr.carlos.managers.FaxManager.TransactionType;
import io.github.carlos_emr.carlos.managers.FaxManager;
import io.github.carlos_emr.carlos.managers.NioFileManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import static io.github.carlos_emr.carlos.fax.action.FaxRequests.pageCount;
import static io.github.carlos_emr.carlos.fax.action.FaxRequests.prepare;
import static io.github.carlos_emr.carlos.fax.action.FaxRequests.preview;
import static io.github.carlos_emr.carlos.fax.action.FaxRequests.previewPage;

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
    private Map<String, FaxPreviewClaim> claims;

    @BeforeEach
    void setUp() throws IOException {
        Path root = Path.of(System.getProperty("java.io.tmpdir"), "carlos-temp");
        Files.createDirectories(root);
        directory = Files.createTempDirectory(root, "preview-claim-test-");
        pdf = directory.resolve("owned.pdf");
        try (PDDocument document = new PDDocument()) {
            document.addPage(new PDPage());
            document.save(pdf.toFile());
        }
        request = new MockHttpServletRequest("GET", "/fax/PreviewFax");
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
        claims.put(pdf.toString(), new FaxPreviewClaim(TransactionType.EFORM, 77, 10, "999998", false));
        request.getSession().setAttribute(FaxPreviewClaims.SESSION_KEY, claims);
    }

    @AfterEach
    void tearDown() throws IOException {
        if (pdf != null) Files.deleteIfExists(pdf);
        if (directory != null) Files.deleteIfExists(directory);
    }

    private void read(String operation) {
        switch (operation) {
            case "count" -> pageCount(request, response);
            case "image" -> {
                request.setParameter("pageNumber", "1");
                previewPage(request, response);
            }
            default -> preview(request, response);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"pdf", "image", "count"})
    void shouldDenyWarmDocumentPreview_whenARestrictedSecondaryPatientIsLinkedLater(String operation) {
        claims.put(pdf.toString(), new FaxPreviewClaim(TransactionType.DOCUMENT, 77, 10, "999998", false));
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
            request.setParameter("transactionType", "DOCUMENT");
            request.setParameter("transactionId", "77");
            request.setParameter("demographicNo", "10");
            assertThat(prepare(request, response)).isNull();
            assertThat(response.getStatus()).isEqualTo(403);
            metadata.verifyNoInteractions();
            verifyNoInteractions(files);
            assertThat(claims).isEmpty();
        }
    }

    @Test
    @DisplayName("should answer 500 in the viewer's language when a document cannot be staged for faxing")
    void shouldAnswerInTheViewersLanguage_whenTheDocumentCannotBeStaged() throws IOException {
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
            request.setParameter("transactionType", "DOCUMENT");
            request.setParameter("transactionId", "77");
            request.setParameter("demographicNo", "10");
            assertThat(prepare(request, response)).isEqualTo("documentManager/faxNotAvailable");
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
        assertThat(request.getAttribute("message"))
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
            claims.put(pdf.toString(), new FaxPreviewClaim(TransactionType.EFORM, 77, 10, "999998", false));
            request.getSession().setAttribute(FaxPreviewClaims.SESSION_KEY, claims);
            eform.setDemographicId(10);
            when(eforms.find(77)).thenReturn(eform);
            when(security.hasPrivilege(user, "_eform", "r", "10")).thenReturn(true);
            when(security.isAllowedAccessToPatientRecord(user, 10)).thenReturn(true);
            switch (reason) {
                case "unclaimed" -> claims.clear();
                case "other-session" -> request.getSession().removeAttribute(FaxPreviewClaims.SESSION_KEY);
                case "provider" -> claims.put(pdf.toString(), new FaxPreviewClaim(TransactionType.EFORM, 77, 10, "999997", false));
                case "cancelled" -> claims.put(pdf.toString(), new FaxPreviewClaim(TransactionType.EFORM, 77, 10, "999998", true));
                case "moved" -> eform.setDemographicId(11);
                case "deleted" -> when(eforms.find(77)).thenReturn(null);
                case "eform-permission" -> when(security.hasPrivilege(user, "_eform", "r", "10")).thenReturn(false);
                case "patient-permission" -> when(security.isAllowedAccessToPatientRecord(user, 10)).thenReturn(false);
                default -> throw new AssertionError(reason);
            }
            response = new MockHttpServletResponse();
            clearInvocations(fax);
            read(operation);
            assertThat(response.getStatus()).as(reason).isEqualTo(403);
            verifyNoInteractions(fax);
            assertThat(pdf).exists();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"pdf", "count"})
    void shouldAllowRepeatedOwnedReadsWithoutConsumingTheClaim(String operation) throws IOException {
        for (int i = 0; i < 2; i++) {
            response = new MockHttpServletResponse();
            read(operation);
            assertThat(response.getStatus()).isEqualTo(200);
            if ("count".equals(operation)) assertThat(response.getContentAsString()).contains("\"pageCount\":1");
            else assertThat(response.getContentAsByteArray()).startsWith("%PDF-".getBytes(java.nio.charset.StandardCharsets.US_ASCII));
            assertThat(claims).hasSize(1);
            assertThat(claims.get(pdf.toString()).cancelled()).isFalse();
        }
    }
}
