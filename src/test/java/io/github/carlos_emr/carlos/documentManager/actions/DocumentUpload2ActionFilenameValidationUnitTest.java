package io.github.carlos_emr.carlos.documentManager.actions;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.documentManager.IncomingDocUtil;
import io.github.carlos_emr.carlos.managers.NioFileManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.io.File;
import java.io.IOException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.ResourceBundle;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

@DisplayName("Document upload filename validation")
@Tag("unit")
@Tag("security")
class DocumentUpload2ActionFilenameValidationUnitTest extends CarlosUnitTestBase {

    private MockedStatic<ServletActionContext> servletActionContextMock;
    private SecurityInfoManager securityInfoManager;
    private NioFileManager nioFileManager;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private File tempUploadFile;
    private File tempUploadDirectory;
    private File tempDestinationFile;
    private File tempDestinationDirectory;
    private String originalDocumentDir;
    private boolean originalDocumentDirPresent;
    private boolean documentDirCaptured;

    @BeforeEach
    void setUp() {
        originalDocumentDirPresent = CarlosProperties.getInstance().containsKey("DOCUMENT_DIR");
        originalDocumentDir = CarlosProperties.getInstance().getProperty("DOCUMENT_DIR");
        documentDirCaptured = true;
        request = new MockHttpServletRequest();
        response = new MockHttpServletResponse();
        servletActionContextMock = mockStatic(ServletActionContext.class);
        servletActionContextMock.when(ServletActionContext::getRequest).thenReturn(request);
        servletActionContextMock.when(ServletActionContext::getResponse).thenReturn(response);

        securityInfoManager = mock(SecurityInfoManager.class);
        registerMock(SecurityInfoManager.class, securityInfoManager);
        when(securityInfoManager.hasPrivilege(nullable(LoggedInInfo.class), eq("_edoc"), eq("w"), isNull()))
                .thenReturn(true);

        nioFileManager = mock(NioFileManager.class);
        registerMock(NioFileManager.class, nioFileManager);
        when(nioFileManager.deleteTempFile(nullable(String.class))).thenAnswer(invocation -> {
            String filePath = invocation.getArgument(0);
            return filePath != null && Files.deleteIfExists(Path.of(filePath));
        });
    }

    @AfterEach
    void tearDown() throws Exception {
        Exception cleanupFailure = null;

        if (documentDirCaptured) {
            if (originalDocumentDirPresent) {
                CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", originalDocumentDir);
            } else {
                CarlosProperties.getInstance().remove("DOCUMENT_DIR");
            }
        }
        cleanupFailure = deleteIfExists(tempDestinationFile, cleanupFailure);
        cleanupFailure = deleteIfExists(tempUploadFile, cleanupFailure);
        cleanupFailure = deleteIfExists(tempDestinationDirectory, cleanupFailure);
        cleanupFailure = deleteIfExists(tempUploadDirectory, cleanupFailure);
        if (servletActionContextMock != null) {
            try {
                servletActionContextMock.close();
            } catch (Exception e) {
                cleanupFailure = appendCleanupFailure(cleanupFailure, e);
            }
        }

        if (cleanupFailure != null) {
            throw cleanupFailure;
        }
    }

    @Test
    @DisplayName("incoming docs upload should reject hidden filename with JSON error")
    void incomingDocsUploadShouldRejectHiddenFilenameWithJsonError() throws Exception {
        DocumentUpload2Action action = incomingDocsAction(".hidden.pdf");

        String result = action.executeUpload();

        assertThat(result).isNull();
        assertThat(response.getContentAsString()).contains("Invalid filename");
    }

    @Test
    @DisplayName("incoming docs upload should reject missing filename with JSON error")
    void incomingDocsUploadShouldRejectMissingFilenameWithJsonError() throws Exception {
        DocumentUpload2Action action = incomingDocsAction(null);

        String result = action.executeUpload();

        assertThat(result).isNull();
        assertThat(response.getContentAsString()).contains("Invalid filename");
    }

    @Test
    @DisplayName("incoming docs upload should keep PDF-only error for non-PDF filename")
    void incomingDocsUploadShouldKeepPdfOnlyErrorForNonPdfFilename() throws Exception {
        DocumentUpload2Action action = incomingDocsAction("report.txt");

        String result = action.executeUpload();

        assertThat(result).isNull();
        assertThat(response.getContentAsString()).contains("Only .pdf file can be uploaded");
    }

    @Test
    @DisplayName("incoming docs upload should sanitize quotes and semicolons out of stored filename")
    void shouldStripHeaderDelimiters_whenIncomingDocsFilenameContainsQuotesAndSemicolons() throws Exception {
        DocumentUpload2Action action = incomingDocsAction("scan\"; filename*=UTF-8''evil.pdf");
        tempDestinationDirectory = Files.createTempDirectory("incoming-docs-sanitized").toFile();

        request.setParameter("destFolder", "Fax");
        try (MockedStatic<IncomingDocUtil> incomingDocUtilMock = mockStatic(IncomingDocUtil.class)) {
            incomingDocUtilMock.when(() -> IncomingDocUtil.isAllowedIncomingDocFolder("Fax")).thenReturn(true);
            incomingDocUtilMock.when(() -> IncomingDocUtil.getAndCreateIncomingDocumentFilePath("1", "Fax"))
                    .thenReturn(tempDestinationDirectory.getPath());

            String result = action.executeUpload();
            tempDestinationFile = tempDestinationDirectory.toPath().resolve("scan_filenameUTF-8evil.pdf").toFile();

            assertThat(result).isNull();
            assertThat(tempDestinationFile).exists();
            assertThat(tempDestinationFile.getName()).doesNotContain("\"").doesNotContain(";").doesNotContain("'");
        }
    }

    @Test
    @DisplayName("incoming docs upload should reject filename that becomes hidden after stripping unsafe characters")
    void shouldRejectIncomingDocsFilename_whenOnlyDelimitersPrecedeExtension() throws Exception {
        DocumentUpload2Action action = incomingDocsAction("\";.pdf");

        String result = action.executeUpload();

        assertThat(result).isNull();
        assertThat(response.getContentAsString()).contains("Invalid filename");
    }

    @Test
    @DisplayName("incoming docs upload should reject outside temp source before cleanup delete")
    void shouldRejectOutsideTempSource_beforeIncomingDocsCleanupDelete() throws Exception {
        request.addParameter("destination", "incomingDocs");
        DocumentUpload2Action action = outsideTempUploadAction("report.pdf");

        String result = action.executeUpload();

        assertThat(result).isNull();
        assertThat(response.getContentAsString()).contains("Invalid file upload");
        assertThat(tempUploadFile).exists();
    }

    @Test
    @DisplayName("document upload should reject outside temp source before cleanup delete")
    void shouldRejectOutsideTempSource_beforeDocumentCleanupDelete() throws Exception {
        DocumentUpload2Action action = outsideTempUploadAction("report.pdf");

        String result = action.executeUpload();

        assertThat(result).isNull();
        assertThat(response.getContentAsString()).contains("Invalid file upload");
        assertThat(tempUploadFile).exists();
    }

    @Test
    @DisplayName("incoming docs upload should delete allowed temp source after successful cleanup")
    void shouldDeleteAllowedTempSource_afterIncomingDocsUploadSucceeds() throws Exception {
        DocumentUpload2Action action = incomingDocsAction("report.pdf");
        // A queue folder is now part of a well-formed incoming-docs upload: the action refuses to
        // build a destination for a folder the allowlist does not carry.
        request.addParameter("destFolder", "Fax");
        tempDestinationDirectory = Files.createTempDirectory("incoming-docs-target").toFile();

        assertThat(PathValidationUtils.isInAllowedTempDirectory(tempUploadFile)).isTrue();

        try (MockedStatic<IncomingDocUtil> incomingDocUtilMock = mockStatic(IncomingDocUtil.class)) {
            incomingDocUtilMock.when(() -> IncomingDocUtil.isAllowedIncomingDocFolder("Fax")).thenReturn(true);
            incomingDocUtilMock.when(() -> IncomingDocUtil.getAndCreateIncomingDocumentFilePath("1", "Fax"))
                    .thenReturn(tempDestinationDirectory.getPath());

            String result = action.executeUpload();
            tempDestinationFile = tempDestinationDirectory.toPath().resolve("report.pdf").toFile();

            assertThat(result).isNull();
            assertThat(response.getContentAsString())
                    .contains("\"size\":3")
                    .doesNotContain("error");
            assertThat(tempDestinationFile).exists();
            assertThat(tempUploadFile).doesNotExist();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"résumé.pdf", "紹介状.pdf"})
    void shouldPreserveUnicodeName_whenUploadingAndDownloadingAnIncomingPdf(String filename, @TempDir Path root)
            throws Exception {
        var config = CarlosProperties.getInstance();
        String previousRoot = config.getProperty("INCOMINGDOCUMENT_DIR");
        config.setProperty("INCOMINGDOCUMENT_DIR", root.toString());
        try {
            DocumentUpload2Action upload = incomingDocsAction(filename);
            String pdf = "%PDF-1.4\n";
            Files.writeString(tempUploadFile.toPath(), pdf);
            request.setParameter("destFolder", "Fax");
            when(securityInfoManager.hasPrivilege(nullable(LoggedInInfo.class), eq("_queue.1"), eq("r"), isNull()))
                    .thenReturn(true);
            when(securityInfoManager.hasPrivilege(nullable(LoggedInInfo.class), eq("_edoc"), eq("r"), isNull()))
                    .thenReturn(true);

            assertThat(upload.executeUpload()).isNull();
            assertThat(response.getContentAsString(java.nio.charset.StandardCharsets.UTF_8))
                    .contains("\"name\":\"" + filename + "\"").doesNotContain("error");
            assertThat(root.resolve("1").resolve("Fax").resolve(filename)).exists();

            request.removeAllParameters();
            request.setParameter("queueId", "1");
            request.setParameter("pdfDir", "Fax");
            request.setParameter("pdfName", filename);
            var download = new MockHttpServletResponse();
            servletActionContextMock.when(ServletActionContext::getResponse).thenReturn(download);
            new ManageDocument2Action(null, null, null, null, null, securityInfoManager).displayIncomingDocs();

            assertThat(download.getContentAsString()).isEqualTo(pdf);
            assertThat(org.springframework.http.ContentDisposition.parse(download.getHeader("Content-Disposition"))
                    .getFilename()).isEqualTo(filename);
        } finally {
            if (previousRoot == null) {
                config.remove("INCOMINGDOCUMENT_DIR");
            } else {
                config.setProperty("INCOMINGDOCUMENT_DIR", previousRoot);
            }
        }
    }

    @Test
    @DisplayName("incoming docs upload should reject a destination folder outside the allowlist")
    void shouldRejectIncomingDocsUpload_whenDestinationFolderNotAllowed() throws Exception {
        // Before the allowlist check moved ahead of the path build, this reached
        // getAndCreateIncomingDocumentFilePath and came back to the uploader as an HTML 500.
        DocumentUpload2Action action = incomingDocsAction("report.pdf");
        request.addParameter("destFolder", "Fax/../escape");

        String result = action.executeUpload();

        assertThat(result).isNull();
        assertThat(response.getContentAsString())
                .contains("Select a valid incoming documents folder")
                .doesNotContain("\"size\"");
        assertThat(tempUploadFile).doesNotExist();
    }

    @Test
    @DisplayName("incoming docs upload should reject a missing destination folder")
    void shouldRejectIncomingDocsUpload_whenDestinationFolderMissing() throws Exception {
        // No folder used to mean the queue root, where no incoming-docs folder lists the file.
        DocumentUpload2Action action = incomingDocsAction("report.pdf");

        String result = action.executeUpload();

        assertThat(result).isNull();
        assertThat(response.getContentAsString())
                .contains("Select a valid incoming documents folder")
                .doesNotContain("\"size\"");
        assertThat(tempUploadFile).doesNotExist();
    }

    @Test
    @DisplayName("document upload collision should not log a patient-like filename or path")
    void documentUploadCollisionShouldNotLogFilenameOrPath() throws Exception {
        String patientLikeFilename = "DOE_JANE_123456.pdf";
        tempUploadFile = File.createTempFile("document-upload", ".pdf");
        Files.writeString(tempUploadFile.toPath(), "new scan");
        tempDestinationDirectory = Files.createTempDirectory("document-store").toFile();
        tempDestinationFile = tempDestinationDirectory.toPath().resolve(patientLikeFilename).toFile();
        Files.writeString(tempDestinationFile.toPath(), "existing scan");
        CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", tempDestinationDirectory.getPath());

        DocumentUpload2Action action = new DocumentUpload2Action();
        HashMap<String, Object> responseMap = new HashMap<>();
        ResourceBundle props = ResourceBundle.getBundle("oscarResources");

        try (LogCapture logs = LogCapture.forLogger(DocumentUpload2Action.class)) {
            assertThatThrownBy(() -> action.writeLocalFile(tempUploadFile, patientLikeFilename))
                    .isInstanceOf(FileAlreadyExistsException.class);
            assertThat(logs.events()).isEmpty();

            action.recordDuplicateUploadError(responseMap, props);

            assertThat(responseMap.get("error"))
                    .isEqualTo(props.getString("dms.addDocument.errorDuplicate"));
            assertThat(logs.events()).singleElement().satisfies(event -> {
                assertThat(event.getThrown()).isNull();
                assertThat(event.getMessage().getFormattedMessage())
                        .isEqualTo("Uploaded document name already taken; asking the user to retry")
                        .doesNotContain(patientLikeFilename)
                        .doesNotContain(tempDestinationFile.getPath());
            });
        }
    }

    @Test
    @DisplayName("document upload I/O failure should retain diagnostic exception logging")
    void documentUploadIoFailureShouldRetainDiagnosticLogging() throws Exception {
        tempUploadFile = File.createTempFile("FAKE-PRIVATE-PATIENT-missing", ".pdf");
        Files.delete(tempUploadFile.toPath());
        tempDestinationDirectory = Files.createTempDirectory("document-store").toFile();
        CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", tempDestinationDirectory.getPath());

        DocumentUpload2Action action = new DocumentUpload2Action();
        try (LogCapture logs = LogCapture.forLogger(DocumentUpload2Action.class)) {
            Throwable failure = org.assertj.core.api.Assertions.catchThrowable(
                    () -> action.writeLocalFile(tempUploadFile, "FAKE-PRIVATE-PATIENT.pdf"));
            assertThat(failure).isInstanceOf(IOException.class);

            assertThat(logs.events()).singleElement().satisfies(event -> {
                assertThat(event.getThrown()).isNull();
                assertThat(event.getMessage().getFormattedMessage())
                        .contains("Error writing local file", failure.getClass().getName(), "DocumentUpload2Action.writeLocalFile:")
                        .doesNotContain("FAKE-PRIVATE-PATIENT", tempUploadFile.getPath(), tempDestinationDirectory.getPath());
            });
        }
    }

    @Test
    void shouldReportLostIncomingSource_withoutPublishingOrReplacingExistingFiles() throws Exception {
        DocumentUpload2Action action = incomingDocsAction("FAKE-PRIVATE-NAME.pdf");
        request.setParameter("destFolder", "Fax");
        tempDestinationDirectory = Files.createTempDirectory("incoming-failure-target").toFile();
        tempDestinationFile = tempDestinationDirectory.toPath().resolve("existing.pdf").toFile();
        Files.writeString(tempDestinationFile.toPath(), "SYNTHETIC prior scan");
        try (MockedStatic<IncomingDocUtil> incoming = mockStatic(IncomingDocUtil.class);
                LogCapture logs = LogCapture.forLogger(DocumentUpload2Action.class)) {
            incoming.when(() -> IncomingDocUtil.isAllowedIncomingDocFolder("Fax")).thenReturn(true);
            incoming.when(() -> IncomingDocUtil.getAndCreateIncomingDocumentFilePath("1", "Fax")).thenAnswer(call -> {
                Files.delete(tempUploadFile.toPath()); // a temp-cleanup race after the initial validation
                return tempDestinationDirectory.getPath();
            });
            assertThat(action.executeUpload()).isNull();
            assertThat(response.getContentAsString()).contains("Failed to write file").doesNotContain("\"size\"");
            assertThat(tempDestinationDirectory.toPath().resolve("FAKE-PRIVATE-NAME.pdf")).doesNotExist();
            assertThat(Files.readString(tempDestinationFile.toPath())).isEqualTo("SYNTHETIC prior scan");
            assertThat(tempUploadFile).doesNotExist();
            assertThat(logs.messages().toString()).contains("Error writing file to incoming docs")
                    .doesNotContain("FAKE-PRIVATE-NAME", tempUploadFile.getPath(), tempDestinationDirectory.getPath());
        }
    }

    @Test
    void shouldDenyIncomingDestinationBeforeCreatingQueueOrPublishingUpload() throws Exception {
        DocumentUpload2Action action = incomingDocsAction("report.pdf");
        request.setParameter("queue", "2");
        try (MockedStatic<IncomingDocUtil> incoming = mockStatic(IncomingDocUtil.class)) {
            assertThatThrownBy(() -> action.executeUpload()).isInstanceOf(SecurityException.class);
            incoming.verifyNoInteractions();
        }
        assertThat(tempUploadFile).doesNotExist(); // validated temporary upload is still cleaned
        assertThat(response.getContentAsString()).doesNotContain("\"size\"");
    }

    @Test
    void shouldAllowAuthorizedNamedIncomingDestination() throws Exception {
        DocumentUpload2Action action = incomingDocsAction("report.pdf");
        request.setParameter("queue", "2");
        request.addParameter("destFolder", "Fax");
        when(securityInfoManager.hasPrivilege(nullable(LoggedInInfo.class), eq("_queue.2"), eq("r"), isNull())).thenReturn(true);
        tempDestinationDirectory = Files.createTempDirectory("incoming-authorized-target").toFile();
        try (MockedStatic<IncomingDocUtil> incoming = mockStatic(IncomingDocUtil.class)) {
            incoming.when(() -> IncomingDocUtil.isAllowedIncomingDocFolder("Fax")).thenReturn(true);
            incoming.when(() -> IncomingDocUtil.getAndCreateIncomingDocumentFilePath("2", "Fax"))
                    .thenReturn(tempDestinationDirectory.getPath());
            assertThat(action.executeUpload()).isNull();
        }
        tempDestinationFile = tempDestinationDirectory.toPath().resolve("report.pdf").toFile();
        assertThat(tempDestinationFile).exists();
        assertThat(Files.readString(tempDestinationFile.toPath())).isEqualTo("pdf");
        assertThat(tempUploadFile).doesNotExist();
        assertThat(response.getContentAsString()).contains("\"size\":3").doesNotContain("error");
    }

    private DocumentUpload2Action incomingDocsAction(String filename) throws Exception {
        tempUploadFile = File.createTempFile("document-upload", ".pdf");
        Files.writeString(tempUploadFile.toPath(), "pdf");
        request.addParameter("destination", "incomingDocs");
        request.setParameter("queue", "1");

        DocumentUpload2Action action = new DocumentUpload2Action();
        action.setFiledata(tempUploadFile);
        action.setFiledataFileName(filename);
        return action;
    }

    private DocumentUpload2Action outsideTempUploadAction(String filename) throws Exception {
        Path outsideDir = createTempDirectoryOutsideAllowedTemp();
        tempUploadDirectory = outsideDir.toFile();
        Path outsideUpload = Files.writeString(outsideDir.resolve("document-upload.pdf"), "pdf");
        tempUploadFile = outsideUpload.toFile();

        assertThat(PathValidationUtils.isInAllowedTempDirectory(tempUploadFile)).isFalse();

        DocumentUpload2Action action = new DocumentUpload2Action();
        action.setFiledata(tempUploadFile);
        action.setFiledataFileName(filename);
        return action;
    }

    private Path createTempDirectoryOutsideAllowedTemp() throws Exception {
        List<Path> candidateParents = List.of(
                Path.of(System.getProperty("user.home", ".")),
                Path.of("/workspace"),
                Path.of(".").toAbsolutePath()
        );

        for (Path candidateParent : candidateParents) {
            if (!Files.isDirectory(candidateParent) || !Files.isWritable(candidateParent)) {
                continue;
            }

            Path candidate = Files.createTempDirectory(candidateParent, "outside-upload-");
            if (!PathValidationUtils.isInAllowedTempDirectory(candidate.toFile())) {
                return candidate;
            }
            Files.deleteIfExists(candidate);
        }

        org.junit.jupiter.api.Assumptions.assumeTrue(false, "Unable to create a test upload directory outside allowed temp roots");
        return null;
    }

    private Exception deleteIfExists(File file, Exception cleanupFailure) {
        if (file == null) {
            return cleanupFailure;
        }

        try {
            Files.deleteIfExists(file.toPath());
            return cleanupFailure;
        } catch (IOException e) {
            return appendCleanupFailure(cleanupFailure, e);
        }
    }

    private Exception appendCleanupFailure(Exception cleanupFailure, Exception exception) {
        if (cleanupFailure == null) {
            return exception;
        }
        cleanupFailure.addSuppressed(exception);
        return cleanupFailure;
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({
            "setUploadDestination,destination,incomingDocs",
            "setUploadDestination,destination,pendingDocs",
            "setUploadIncomingDocumentFolder,destFolder,Refile"
    })
    void shouldDispatchOnlyKnownPreferences_forTheCurrentProvider(String method, String field, String value)
            throws Exception {
        var actor = mock(LoggedInInfo.class);
        when(actor.getLoggedInProviderNo()).thenReturn("999998");
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), actor);
        request.getSession().setAttribute("user", "other");
        request.setMethod("POST");
        request.setParameter("method", method);
        request.setParameter(field, value);
        var dao = createAndRegisterMock(io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO.class);
        var upload = new DocumentUpload2Action();
        assertThat(upload.execute()).isNull();
        var saved = org.mockito.ArgumentCaptor.forClass(io.github.carlos_emr.carlos.commn.model.UserProperty.class);
        org.mockito.Mockito.verify(dao).saveProp(saved.capture());
        assertThat(saved.getValue().getProviderNo()).isEqualTo("999998");
        assertThat(saved.getValue().getValue()).isEqualTo(value);
        request.setParameter(field, "unknown");
        assertThat(upload.execute()).isEqualTo(DocumentUpload2Action.NONE);
        assertThat(response.getStatus()).isEqualTo(400);
        org.mockito.Mockito.verify(dao).saveProp(org.mockito.ArgumentMatchers.any());
    }
}
