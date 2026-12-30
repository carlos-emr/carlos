/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License, version 3 or any later version.
 */
package io.github.carlos_emr;

import io.github.carlos_emr.carlos.app.MultiReadHttpServletRequest;
import io.github.carlos_emr.carlos.app.mvc.upload.PostedForm;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingOnRaService;
import io.github.carlos_emr.carlos.billings.ca.on.service.OnRaImportService;
import io.github.carlos_emr.carlos.billings.ca.on.service.RaAlreadyImportedException;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;

import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.Part;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryNotEmptyException;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockPart;
import org.springframework.mock.web.MockServletConfig;
import org.springframework.mock.web.MockServletContext;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("DocumentUploadServlet authorization")
@Tag("unit")
@Tag("security")
class DocumentUploadServletUnitTest extends CarlosUnitTestBase {

    private SecurityInfoManager securityInfoManager;
    private MockedStatic<LoggedInInfo> loggedInInfoMock;
    @TempDir private Path tempDir;

    @BeforeEach
    void setUp() {
        securityInfoManager = mock(SecurityInfoManager.class);
        registerMock(SecurityInfoManager.class, securityInfoManager);
        loggedInInfoMock = mockStatic(LoggedInInfo.class);
    }

    @AfterEach
    void tearDown() {
        if (loggedInInfoMock != null) {
            loggedInInfoMock.close();
        }
    }

    @Test
    @DisplayName("should reject GET before upload processing")
    void shouldRejectGet_beforeUploadProcessing() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET",
                "/servlet/io.github.carlos_emr.DocumentUploadServlet");
        MockHttpServletResponse response = new MockHttpServletResponse();

        new DocumentUploadServlet().service(request, response);

        assertThat(response.getStatus()).isEqualTo(405);
        verify(securityInfoManager, never()).hasPrivilege(any(), any(), any(), any());
    }

    @Test
    @DisplayName("should reject POST when session is unauthenticated")
    void shouldRejectPost_whenSessionUnauthenticated() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST",
                "/servlet/io.github.carlos_emr.DocumentUploadServlet");
        MockHttpServletResponse response = new MockHttpServletResponse();
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(null);

        new DocumentUploadServlet().service(request, response);

        assertThat(response.getStatus()).isEqualTo(401);
        verify(securityInfoManager, never()).hasPrivilege(any(), any(), any(), any());
    }

    @Test
    @DisplayName("should reject POST when upload privilege is missing")
    void shouldRejectPost_whenUploadPrivilegeMissing() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST",
                "/servlet/io.github.carlos_emr.DocumentUploadServlet");
        MockHttpServletResponse response = new MockHttpServletResponse();
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(loggedInInfo);
        when(securityInfoManager.hasPrivilege(eq(loggedInInfo), eq("_admin.billing"), eq("w"), isNull()))
                .thenReturn(false);

        new DocumentUploadServlet().service(request, response);

        assertThat(response.getStatus()).isEqualTo(403);
        verify(securityInfoManager).hasPrivilege(eq(loggedInInfo), eq("_admin.billing"), eq("w"), isNull());
    }

    @Test
    @DisplayName("should copy inbox document and forward when upload is authorized")
    void shouldCopyInboxDocumentAndForward_whenUploadAuthorized() throws Exception {
        Path documentDir = Files.createDirectories(tempDir.resolve("documents"));
        Path inboxDir = Files.createDirectories(tempDir.resolve("inbox"));
        Path archiveDir = Files.createDirectories(tempDir.resolve("archive"));
        Files.writeString(inboxDir.resolve("claim.txt"), "claim body", StandardCharsets.UTF_8);
        String previousForward = CarlosProperties.getInstance().getProperty("RA_FORWORD");
        String previousDocumentDir = CarlosProperties.getInstance().getProperty("DOCUMENT_DIR");
        String previousInbox = CarlosProperties.getInstance().getProperty("ONEDT_INBOX");
        String previousArchive = CarlosProperties.getInstance().getProperty("ONEDT_ARCHIVE");
        MockHttpServletRequest request = new MockHttpServletRequest("POST",
                "/servlet/io.github.carlos_emr.DocumentUploadServlet");
        request.addParameter("filename", "claim.txt");
        MockHttpServletResponse response = new MockHttpServletResponse();
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(loggedInInfo);
        when(securityInfoManager.hasPrivilege(eq(loggedInInfo), eq("_admin.billing"), eq("w"), isNull()))
                .thenReturn(true);
        DocumentUploadServlet servlet = new DocumentUploadServlet();
        servlet.init(new MockServletConfig(new MockServletContext()));

        try {
            CarlosProperties.getInstance().setProperty("RA_FORWORD", "/WEB-INF/jsp/billing/ra-upload.jsp");
            CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", documentDir.toString());
            CarlosProperties.getInstance().setProperty("ONEDT_INBOX", inboxDir.toString());
            CarlosProperties.getInstance().setProperty("ONEDT_ARCHIVE", archiveDir.toString());

            servlet.service(request, response);

            assertThat(Files.readString(documentDir.resolve("claim.txt"), StandardCharsets.UTF_8))
                    .isEqualTo("claim body");
            DocumentBean documentBean = (DocumentBean) request.getAttribute("documentBean");
            assertThat(documentBean.getFilename()).isEqualTo("claim.txt");
            assertThat(response.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/billing/ra-upload.jsp");
        } finally {
            restoreProperty("RA_FORWORD", previousForward);
            restoreProperty("DOCUMENT_DIR", previousDocumentDir);
            restoreProperty("ONEDT_INBOX", previousInbox);
            restoreProperty("ONEDT_ARCHIVE", previousArchive);
        }
    }

    @Test
    @DisplayName("should store an upload under a numbered name when an older file has its name")
    void shouldStoreUnderNumberedName_whenAnOlderFileHasTheUploadedName() throws Exception {
        Path documentDir = Files.createDirectories(tempDir.resolve("documents"));
        Files.writeString(documentDir.resolve("PA1234.001"), "older remittance", StandardCharsets.UTF_8);
        MockHttpServletRequest request = authorizedUploadRequest();
        request.addPart(new MockPart("file1", "PA1234.001", "newer remittance".getBytes(StandardCharsets.UTF_8)));

        MockHttpServletResponse response = serviceWithDirectories(request, documentDir);

        assertThat(Files.readString(documentDir.resolve("PA1234.001"), StandardCharsets.UTF_8))
                .isEqualTo("older remittance");
        assertThat(Files.readString(documentDir.resolve("PA1234.001-2"), StandardCharsets.UTF_8))
                .isEqualTo("newer remittance");
        assertThat(((DocumentBean) request.getAttribute("documentBean")).getFilename()).isEqualTo("PA1234.001-2");
        assertThat(request.getAttribute("raImportFailed")).isNull();
        assertThat(response.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/billing/ra-upload.jsp");
    }

    @Test
    @DisplayName("should keep the name when the same file is uploaded again")
    void shouldKeepTheName_whenTheSameFileIsUploadedAgain() throws Exception {
        Path documentDir = Files.createDirectories(tempDir.resolve("documents"));
        Files.writeString(documentDir.resolve("PA1234.001"), "same remittance", StandardCharsets.UTF_8);
        MockHttpServletRequest request = authorizedUploadRequest();
        request.addPart(new MockPart("file1", "PA1234.001", "same remittance".getBytes(StandardCharsets.UTF_8)));

        serviceWithDirectories(request, documentDir);

        assertThat(((DocumentBean) request.getAttribute("documentBean")).getFilename()).isEqualTo("PA1234.001");
        try (var stored = Files.list(documentDir)) {
            assertThat(stored.map(path -> path.getFileName().toString())).containsExactly("PA1234.001");
        }
    }

    @Test
    void shouldKeepOwnerOnlyPermissions_whenSpoolingUploadedBytes() throws Exception {
        assumeTrue(FileSystems.getDefault().supportedFileAttributeViews().contains("posix"));
        String content = "fake remittance for spool testing";
        MockPart part = new MockPart("file1", "PA1234.001", content.getBytes(StandardCharsets.UTF_8));

        Path spool = DocumentUploadServlet.spool(part);

        try {
            assertThat(Files.readString(spool, StandardCharsets.UTF_8)).isEqualTo(content);
            assertThat(Files.getPosixFilePermissions(spool))
                    .isEqualTo(PosixFilePermissions.fromString("rw-------"));
        } finally {
            Files.deleteIfExists(spool);
        }
    }

    @Test
    void shouldDeleteSpool_whenTheUploadStreamFails() throws Exception {
        Path spoolFile = Files.createFile(tempDir.resolve("part.tmp"));
        Part part = mock(Part.class);
        IOException readFailure = new IOException("fixture cannot read upload");
        when(part.getInputStream()).thenThrow(readFailure);

        try (var paths = mockStatic(PathValidationUtils.class)) {
            paths.when(() -> PathValidationUtils.createSecureTempFile("carlos-moh-upload-", ".tmp"))
                    .thenReturn(spoolFile.toFile());

            IOException failure = assertThrows(IOException.class, () -> DocumentUploadServlet.spool(part));

            assertThat(failure).isSameAs(readFailure);
            assertThat(spoolFile).doesNotExist();
        }
    }

    @Test
    void shouldKeepUploadFailure_whenSpoolCleanupAlsoFails() throws Exception {
        Path nonEmptyDirectory = Files.createDirectory(tempDir.resolve("spool-directory"));
        Files.createFile(nonEmptyDirectory.resolve("fixture-entry"));
        Part part = mock(Part.class);
        IOException readFailure = new IOException("fixture cannot read upload");
        when(part.getInputStream()).thenThrow(readFailure);

        try (var paths = mockStatic(PathValidationUtils.class)) {
            paths.when(() -> PathValidationUtils.createSecureTempFile("carlos-moh-upload-", ".tmp"))
                    .thenReturn(nonEmptyDirectory.toFile());

            IOException failure = assertThrows(IOException.class, () -> DocumentUploadServlet.spool(part));

            assertThat(failure).isSameAs(readFailure);
            assertThat(failure.getSuppressed()).singleElement().isInstanceOf(DirectoryNotEmptyException.class);
        }
    }

    @ParameterizedTest
    @NullAndEmptySource
    void shouldSkipUpload_whenForwardingIsDisabled(String forward) throws Exception {
        MockHttpServletRequest request = spy(authorizedUploadRequest());
        String previous = CarlosProperties.getInstance().getProperty("RA_FORWORD");
        try {
            restoreProperty("RA_FORWORD", forward);
            new DocumentUploadServlet().service(request, new MockHttpServletResponse());
        } finally {
            restoreProperty("RA_FORWORD", previous);
        }

        verify(request, never()).getParts();
        assertThat(request.getAttribute("documentBean")).isNull();
    }

    @Test
    void shouldIgnoreParts_whenTheyHaveNoFileName() throws Exception {
        Path documentDir = Files.createDirectory(tempDir.resolve("documents"));
        MockHttpServletRequest request = authorizedUploadRequest();
        request.addPart(new MockPart("notes", new byte[] {'1'}));
        request.addPart(new MockPart("blankFilename", "", new byte[] {'2'}));
        serviceWithDirectories(request, documentDir);

        assertThat(((DocumentBean) request.getAttribute("documentBean")).getFilename()).isEmpty();
        assertThat(request.getAttribute("raImportFailed")).isNull();
        assertThat(documentDir).isEmptyDirectory();
    }

    @Test
    void shouldStoreNothingAndFlagTheImport_whenTheFormIsRefused() throws Exception {
        Path documentDir = Files.createDirectory(tempDir.resolve("documents"));
        var form = new MultiReadHttpServletRequest(PostedForm.request(
                PostedForm.file("file1", "PA1234.001", "text/plain", "FAKE remittance"),
                PostedForm.text("note", "x".repeat((16 << 20) + 1))));
        MockHttpServletRequest request = spy(authorizedUploadRequest());
        doAnswer(call -> form.getParts()).when(request).getParts();
        MockHttpServletResponse response = serviceWithDirectories(request, documentDir);

        assertThat(((DocumentBean) request.getAttribute("documentBean")).getFilename()).isEmpty();
        assertThat(request.getAttribute("raImportFailed")).isEqualTo(Boolean.TRUE);
        assertThat(response.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/billing/ra-upload.jsp");
        assertThat(documentDir).isEmptyDirectory();
    }

    @Test
    void shouldFlagFailedImport_whenMultipartParsingFails() throws Exception {
        Path documentDir = Files.createDirectory(tempDir.resolve("documents"));
        MockHttpServletRequest request = spy(authorizedUploadRequest());
        doThrow(new IllegalStateException("fixture multipart parsing failed")).when(request).getParts();
        serviceWithDirectories(request, documentDir);

        assertThat(((DocumentBean) request.getAttribute("documentBean")).getFilename()).isEmpty();
        assertThat(request.getAttribute("raImportFailed")).isEqualTo(Boolean.TRUE);
        assertThat(documentDir).isEmptyDirectory();
    }

    @Test
    @DisplayName("should not overwrite a stored file when an inbox file of that name is processed")
    void shouldNotOverwriteStoredFile_whenAnInboxFileOfThatNameIsProcessed() throws Exception {
        Path documentDir = Files.createDirectories(tempDir.resolve("documents"));
        Path inboxDir = Files.createDirectories(tempDir.resolve("inbox"));
        Files.writeString(documentDir.resolve("PA1234.001"), "older remittance", StandardCharsets.UTF_8);
        Files.writeString(inboxDir.resolve("PA1234.001"), "newer remittance", StandardCharsets.UTF_8);
        MockHttpServletRequest request = authorizedUploadRequest();
        request.addParameter("filename", "PA1234.001");

        serviceWithDirectories(request, documentDir);

        assertThat(Files.readString(documentDir.resolve("PA1234.001"), StandardCharsets.UTF_8))
                .isEqualTo("older remittance");
        assertThat(Files.readString(documentDir.resolve("PA1234.001-2"), StandardCharsets.UTF_8))
                .isEqualTo("newer remittance");
        assertThat(((DocumentBean) request.getAttribute("documentBean")).getFilename()).isEqualTo("PA1234.001-2");
    }

    @Test
    @DisplayName("should name no file and flag the import when the upload cannot be stored")
    void shouldNameNoFileAndFlagTheImport_whenTheUploadCannotBeStored() throws Exception {
        Path missingDocumentDir = tempDir.resolve("no-such-directory");
        MockHttpServletRequest request = authorizedUploadRequest();
        request.addPart(new MockPart("file1", "PA1234.001", "newer remittance".getBytes(StandardCharsets.UTF_8)));

        MockHttpServletResponse response = serviceWithDirectories(request, missingDocumentDir);

        assertThat(((DocumentBean) request.getAttribute("documentBean")).getFilename()).isEmpty();
        assertThat(request.getAttribute("raImportFailed")).isEqualTo(Boolean.TRUE);
        assertThat(response.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/billing/ra-upload.jsp");
    }

    @ParameterizedTest
    @ValueSource(strings = {"PA9999.001", "..", "subfolder/", "PA1234.001\0.txt"})
    @DisplayName("should show the RA page with the import flagged when a named Ministry file cannot be found")
    void shouldFlagTheImportAndForward_whenTheNamedFileCannotBeFound(String filename) throws Exception {
        Path documentDir = Files.createDirectories(tempDir.resolve("documents"));
        Files.createDirectories(tempDir.resolve("inbox"));
        Files.createDirectories(tempDir.resolve("archive"));
        MockHttpServletRequest request = authorizedUploadRequest();
        request.addParameter("filename", filename);

        MockHttpServletResponse response = serviceWithDirectories(request, documentDir);

        assertThat(((DocumentBean) request.getAttribute("documentBean")).getFilename()).isEmpty();
        assertThat(request.getAttribute("raImportFailed")).isEqualTo(Boolean.TRUE);
        assertThat(response.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/billing/ra-upload.jsp");
    }

    @Test
    @DisplayName("should show the RA page with the import flagged when a named Ministry file cannot be stored")
    void shouldFlagTheImportAndForward_whenTheNamedFileCannotBeStored() throws Exception {
        Path inboxDir = Files.createDirectories(tempDir.resolve("inbox"));
        Files.writeString(inboxDir.resolve("PA1234.001"), "newer remittance", StandardCharsets.UTF_8);
        MockHttpServletRequest request = authorizedUploadRequest();
        request.addParameter("filename", "PA1234.001");

        MockHttpServletResponse response = serviceWithDirectories(request, tempDir.resolve("no-such-directory"));

        assertThat(((DocumentBean) request.getAttribute("documentBean")).getFilename()).isEmpty();
        assertThat(request.getAttribute("raImportFailed")).isEqualTo(Boolean.TRUE);
        assertThat(response.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/billing/ra-upload.jsp");
    }

    @Test
    void shouldDiscardOnlyNewCopies_whenRenamedUploadIsRefused() throws Exception {
        Path documents = Files.createDirectory(tempDir.resolve("documents"));
        Path inbox = Files.createDirectory(tempDir.resolve("inbox"));
        Files.writeString(documents.resolve("PA0001.001"), "original");
        Files.writeString(documents.resolve("PA0002.001"), "different");
        MockHttpServletRequest request = authorizedUploadRequest();
        request.addPart(new MockPart("file1", "PA0003.001", "original".getBytes(StandardCharsets.UTF_8)));
        request.addPart(new MockPart("file2", "PA0002.001", "original".getBytes(StandardCharsets.UTF_8)));

        uploadAndRefuseDuplicate(request, documents, "PA0002.001-2");

        assertThat(documents.resolve("PA0002.001-2")).doesNotExist();
        assertThat(inbox.resolve("PA0002.001-2")).doesNotExist();
        assertThat(documents.resolve("PA0001.001")).hasContent("original");
        assertThat(documents.resolve("PA0002.001")).hasContent("different");
        assertThat(documents.resolve("PA0003.001")).hasContent("original");
        assertThat(inbox.resolve("PA0003.001")).hasContent("original");
    }

    @Test
    void shouldKeepNamedSource_whenImportFromInboxIsRefused() throws Exception {
        Path documents = Files.createDirectory(tempDir.resolve("documents"));
        Path inbox = Files.createDirectory(tempDir.resolve("inbox"));
        Files.writeString(documents.resolve("PA0001.001"), "original");
        Files.writeString(inbox.resolve("PA0002.001"), "original");
        MockHttpServletRequest request = authorizedUploadRequest();
        request.addParameter("filename", "PA0002.001");

        uploadAndRefuseDuplicate(request, documents, "PA0002.001");

        assertThat(documents.resolve("PA0002.001")).doesNotExist();
        assertThat(inbox.resolve("PA0002.001")).hasContent("original");
    }

    @ParameterizedTest
    @ValueSource(strings = {"original", "different"})
    void shouldKeepExistingFiles_whenDuplicateUploadReusesAName(String inboxContents) throws Exception {
        Path documents = Files.createDirectory(tempDir.resolve("documents"));
        Path inbox = Files.createDirectory(tempDir.resolve("inbox"));
        Files.writeString(documents.resolve("PA0001.001"), "original");
        Files.writeString(documents.resolve("PA0002.001"), "original");
        Files.writeString(inbox.resolve("PA0002.001"), inboxContents);
        MockHttpServletRequest request = authorizedUploadRequest();
        request.addPart(new MockPart("file", "PA0002.001", "original".getBytes(StandardCharsets.UTF_8)));

        uploadAndRefuseDuplicate(request, documents, "PA0002.001");

        assertThat(documents.resolve("PA0002.001")).hasContent("original");
        assertThat(inbox.resolve("PA0002.001")).hasContent(inboxContents);
    }

    private void uploadAndRefuseDuplicate(MockHttpServletRequest request, Path documents, String filename)
            throws Exception {
        BillingOnRaService importer = mock(BillingOnRaService.class);
        when(importer.importRAFile(documents.resolve(filename).toString()))
                .thenThrow(new RaAlreadyImportedException("PA0001.001", "20261115", "123.45"));
        MockServletContext context = spy(new MockServletContext());
        RequestDispatcher dispatcher = mock(RequestDispatcher.class);
        when(context.getRequestDispatcher("/WEB-INF/jsp/billing/ra-upload.jsp")).thenReturn(dispatcher);
        doAnswer(call -> {
            assertThat(documents.resolve(filename)).hasContent("original");
            assertThat(new OnRaImportService(importer).importDocumentBeanFileOutcome(request))
                    .isEqualTo(OnRaImportService.ImportOutcome.ALREADY_IMPORTED);
            return null;
        }).when(dispatcher).forward(eq(request), any());

        serviceWithDirectories(request, documents, true, tempDir.resolve("inbox").toString(), context);
        assertThat(request.getAttribute("raAlreadyImportedFile")).isEqualTo("PA0001.001");
    }

    @Test
    @DisplayName("should copy the stored upload to the inbox under its stored name when file management is on")
    void shouldCopyStoredUploadToInbox_whenFileManagementIsOn() throws Exception {
        Path documentDir = Files.createDirectories(tempDir.resolve("documents"));
        Path inboxDir = Files.createDirectories(tempDir.resolve("inbox"));
        Files.writeString(documentDir.resolve("PA1234.001"), "older remittance", StandardCharsets.UTF_8);
        MockHttpServletRequest request = authorizedUploadRequest();
        request.addPart(new MockPart("file1", "PA1234.001", "newer remittance".getBytes(StandardCharsets.UTF_8)));

        serviceWithDirectories(request, documentDir, true);

        assertThat(Files.readString(inboxDir.resolve("PA1234.001-2"), StandardCharsets.UTF_8))
                .isEqualTo("newer remittance");
        assertThat(((DocumentBean) request.getAttribute("documentBean")).getFilename()).isEqualTo("PA1234.001-2");
        assertThat(request.getAttribute("raInboxCopyFailed")).isNull();
    }

    @Test
    @DisplayName("should leave the inbox file alone and warn when the inbox holds a different file under the stored name")
    void shouldNotCopyToInboxAndWarn_whenTheInboxHoldsADifferentFileUnderTheStoredName() throws Exception {
        Path documentDir = Files.createDirectories(tempDir.resolve("documents"));
        Path inboxDir = Files.createDirectories(tempDir.resolve("inbox"));
        // A Ministry file of that name is in the inbox but was never imported, so the document
        // directory has the name free and the upload is stored under it.
        Files.writeString(inboxDir.resolve("PA1234.001"), "inbox remittance", StandardCharsets.UTF_8);
        MockHttpServletRequest request = authorizedUploadRequest();
        request.addPart(new MockPart("file1", "PA1234.001", "uploaded remittance".getBytes(StandardCharsets.UTF_8)));

        MockHttpServletResponse response = serviceWithDirectories(request, documentDir, true);

        assertThat(((DocumentBean) request.getAttribute("documentBean")).getFilename()).isEqualTo("PA1234.001");
        assertThat(Files.readString(documentDir.resolve("PA1234.001"), StandardCharsets.UTF_8))
                .isEqualTo("uploaded remittance");
        // No copy under a numbered name, which the MOH files page would import as a new RA.
        try (var inbox = Files.list(inboxDir)) {
            assertThat(inbox.map(path -> path.getFileName().toString())).containsExactly("PA1234.001");
        }
        assertThat(Files.readString(inboxDir.resolve("PA1234.001"), StandardCharsets.UTF_8))
                .isEqualTo("inbox remittance");
        assertThat(request.getAttribute(DocumentUploadServlet.INBOX_NAME_TAKEN_ATTRIBUTE)).isEqualTo(Boolean.TRUE);
        assertThat(request.getAttribute(DocumentUploadServlet.INBOX_COPY_FAILED_ATTRIBUTE)).isNull();
        assertThat(request.getAttribute("raImportFailed")).isNull();
        assertThat(response.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/billing/ra-upload.jsp");
    }

    @Test
    @DisplayName("should count the inbox copy as made when the inbox already holds the same file under the stored name")
    void shouldTreatInboxCopyAsMade_whenTheInboxHoldsTheSameFileUnderTheStoredName() throws Exception {
        Path documentDir = Files.createDirectories(tempDir.resolve("documents"));
        Path inboxDir = Files.createDirectories(tempDir.resolve("inbox"));
        Files.writeString(inboxDir.resolve("PA1234.001"), "same remittance", StandardCharsets.UTF_8);
        MockHttpServletRequest request = authorizedUploadRequest();
        request.addPart(new MockPart("file1", "PA1234.001", "same remittance".getBytes(StandardCharsets.UTF_8)));

        serviceWithDirectories(request, documentDir, true);

        try (var inbox = Files.list(inboxDir)) {
            assertThat(inbox.map(path -> path.getFileName().toString())).containsExactly("PA1234.001");
        }
        assertThat(request.getAttribute(DocumentUploadServlet.INBOX_NAME_TAKEN_ATTRIBUTE)).isNull();
        assertThat(request.getAttribute(DocumentUploadServlet.INBOX_COPY_FAILED_ATTRIBUTE)).isNull();
    }

    @Test
    @DisplayName("should resolve a later inbox import of the copy to the file already stored")
    void shouldResolveInboxImportToTheStoredFile_whenTheCopyIsImportedFromTheInbox() throws Exception {
        Path documentDir = Files.createDirectories(tempDir.resolve("documents"));
        Path inboxDir = Files.createDirectories(tempDir.resolve("inbox"));
        Files.writeString(documentDir.resolve("PA1234.001"), "older remittance", StandardCharsets.UTF_8);
        MockHttpServletRequest upload = authorizedUploadRequest();
        upload.addPart(new MockPart("file1", "PA1234.001", "newer remittance".getBytes(StandardCharsets.UTF_8)));
        serviceWithDirectories(upload, documentDir, true);
        String storedName = ((DocumentBean) upload.getAttribute("documentBean")).getFilename();

        MockHttpServletRequest fromInbox = authorizedUploadRequest();
        fromInbox.addParameter("filename", storedName);
        serviceWithDirectories(fromInbox, documentDir, true);

        // The same name, so RA import finds the file it already imported instead of a new one.
        assertThat(storedName).isEqualTo("PA1234.001-2");
        assertThat(Files.readString(inboxDir.resolve(storedName), StandardCharsets.UTF_8)).isEqualTo("newer remittance");
        assertThat(((DocumentBean) fromInbox.getAttribute("documentBean")).getFilename()).isEqualTo(storedName);
        try (var stored = Files.list(documentDir)) {
            assertThat(stored.map(path -> path.getFileName().toString()))
                    .containsExactlyInAnyOrder("PA1234.001", "PA1234.001-2");
        }
    }

    @Test
    @DisplayName("should flag the import when one upload of several cannot be stored")
    void shouldFlagTheImport_whenOneOfSeveralUploadsCannotBeStored() throws Exception {
        Path documentDir = Files.createDirectories(tempDir.resolve("documents"));
        MockHttpServletRequest request = authorizedUploadRequest();
        request.addPart(new MockPart("file1", "PA1234.001", "remittance".getBytes(StandardCharsets.UTF_8)));
        // Every stored name leaves the document directory, so this one cannot be stored.
        request.addPart(new MockPart("file2", "..", "other remittance".getBytes(StandardCharsets.UTF_8)));

        serviceWithDirectories(request, documentDir);

        assertThat(Files.readString(documentDir.resolve("PA1234.001"), StandardCharsets.UTF_8)).isEqualTo("remittance");
        assertThat(((DocumentBean) request.getAttribute("documentBean")).getFilename()).isEqualTo("PA1234.001");
        assertThat(request.getAttribute("raImportFailed")).isEqualTo(Boolean.TRUE);
    }

    @Test
    @DisplayName("should store and import the upload but warn when its inbox copy cannot be made")
    void shouldImportTheStoredUploadAndWarn_whenTheInboxCopyFails() throws Exception {
        Path documentDir = Files.createDirectories(tempDir.resolve("documents"));
        // The configured inbox folder does not exist, so the copy cannot be written.
        MockHttpServletRequest request = authorizedUploadRequest();
        request.addPart(new MockPart("file1", "PA1234.001", "newer remittance".getBytes(StandardCharsets.UTF_8)));

        MockHttpServletResponse response = serviceWithDirectories(request, documentDir, true);

        assertThat(Files.readString(documentDir.resolve("PA1234.001"), StandardCharsets.UTF_8))
                .isEqualTo("newer remittance");
        assertThat(((DocumentBean) request.getAttribute("documentBean")).getFilename()).isEqualTo("PA1234.001");
        assertThat(request.getAttribute("raImportFailed")).isNull();
        assertThat(request.getAttribute("raInboxCopyFailed")).isEqualTo(Boolean.TRUE);
        assertThat(response.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/billing/ra-upload.jsp");
    }

    @ParameterizedTest
    @NullAndEmptySource
    @DisplayName("should store and import the upload but warn when no inbox folder is configured")
    void shouldImportTheStoredUploadAndWarn_whenNoInboxIsConfigured(String inbox) throws Exception {
        Path documentDir = Files.createDirectories(tempDir.resolve("documents"));
        MockHttpServletRequest request = authorizedUploadRequest();
        request.addPart(new MockPart("file1", "PA1234.001", "newer remittance".getBytes(StandardCharsets.UTF_8)));

        serviceWithDirectories(request, documentDir, true, inbox);

        assertThat(((DocumentBean) request.getAttribute("documentBean")).getFilename()).isEqualTo("PA1234.001");
        assertThat(request.getAttribute("raImportFailed")).isNull();
        assertThat(request.getAttribute("raInboxCopyFailed")).isEqualTo(Boolean.TRUE);
    }

    @Test
    void shouldShowTheInboxCopyWarning_onTheRaPage() throws Exception {
        String page = Files.readString(Path.of("src/main/webapp/WEB-INF/jsp/billing/CA/ON/onGenRA.jsp"),
                StandardCharsets.UTF_8);

        assertThat(page).contains("<c:if test=\"${" + DocumentUploadServlet.IMPORT_FAILED_ATTRIBUTE + "}\">",
                "<c:if test=\"${" + DocumentUploadServlet.INBOX_COPY_FAILED_ATTRIBUTE + "}\">",
                "<c:if test=\"${" + DocumentUploadServlet.INBOX_NAME_TAKEN_ATTRIBUTE + "}\">");
    }

    @Test
    @DisplayName("should store one copy when the same file is stored by several requests at once")
    void shouldStoreOneCopy_whenTheSameFileIsStoredConcurrently() throws Exception {
        Path documentDir = Files.createDirectories(tempDir.resolve("documents"));
        Path upload = tempDir.resolve("upload.tmp");
        byte[] content = new byte[8 * 1024 * 1024];
        new java.util.Random(7).nextBytes(content);
        Files.write(upload, content);
        int requests = 8;
        java.util.concurrent.CountDownLatch start = new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.ExecutorService pool = java.util.concurrent.Executors.newFixedThreadPool(requests);
        try {
            java.util.List<java.util.concurrent.Future<String>> stored = new java.util.ArrayList<>();
            for (int i = 0; i < requests; i++) {
                stored.add(pool.submit(() -> {
                    start.await();
                    return DocumentUploadServlet.storeWithoutOverwriting(upload, "PA1234.001", documentDir.toFile());
                }));
            }
            start.countDown();
            for (java.util.concurrent.Future<String> name : stored) {
                assertThat(name.get(60, java.util.concurrent.TimeUnit.SECONDS)).isEqualTo("PA1234.001");
            }
        } finally {
            pool.shutdownNow();
        }
        try (var files = Files.list(documentDir)) {
            assertThat(files.map(path -> path.getFileName().toString())).containsExactly("PA1234.001");
        }
        assertThat(Files.mismatch(upload, documentDir.resolve("PA1234.001"))).isEqualTo(-1L);
    }

    @Test
    @DisplayName("should keep a numbered name within the stored RA file name width")
    void shouldKeepNumberedName_withinTheStoredFileNameWidth() {
        String longName = "P" + "x".repeat(29);

        assertThat(DocumentUploadServlet.numberedName("PA1234.001", 1)).isEqualTo("PA1234.001");
        assertThat(DocumentUploadServlet.numberedName(longName + "yz", 1))
                .isEqualTo(longName);
        assertThat(DocumentUploadServlet.numberedName("PA1234.001", 2)).isEqualTo("PA1234.001-2");
        assertThat(DocumentUploadServlet.numberedName(longName, 12))
                .hasSize(DocumentUploadServlet.MAX_STORED_NAME_LENGTH)
                .startsWith("P")
                .endsWith("-12");
    }

    private MockHttpServletRequest authorizedUploadRequest() {
        MockHttpServletRequest request = new MockHttpServletRequest("POST",
                "/servlet/io.github.carlos_emr.DocumentUploadServlet");
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(loggedInInfo);
        when(securityInfoManager.hasPrivilege(eq(loggedInInfo), eq("_admin.billing"), eq("w"), isNull()))
                .thenReturn(true);
        return request;
    }

    /**
     * Runs the servlet with the document directory given and the inbox and archive under
     * {@link #tempDir}, with Ministry file management off, restoring the properties after.
     */
    private MockHttpServletResponse serviceWithDirectories(MockHttpServletRequest request, Path documentDir)
            throws Exception {
        return serviceWithDirectories(request, documentDir, false);
    }

    private MockHttpServletResponse serviceWithDirectories(MockHttpServletRequest request, Path documentDir,
                                                           boolean mohFileManagement) throws Exception {
        return serviceWithDirectories(request, documentDir, mohFileManagement, tempDir.resolve("inbox").toString());
    }

    /** As above, with {@code ONEDT_INBOX} set to {@code inbox}, or not set when it is null. */
    private MockHttpServletResponse serviceWithDirectories(MockHttpServletRequest request, Path documentDir,
                                                           boolean mohFileManagement, String inbox) throws Exception {
        return serviceWithDirectories(request, documentDir, mohFileManagement, inbox, new MockServletContext());
    }

    private MockHttpServletResponse serviceWithDirectories(MockHttpServletRequest request, Path documentDir,
                                                           boolean mohFileManagement, String inbox,
                                                           MockServletContext context) throws Exception {
        String[] keys = {"RA_FORWORD", "DOCUMENT_DIR", "ONEDT_INBOX", "ONEDT_ARCHIVE", "moh_file_management_enabled"};
        String[] previous = new String[keys.length];
        for (int i = 0; i < keys.length; i++) {
            previous[i] = CarlosProperties.getInstance().getProperty(keys[i]);
        }
        MockHttpServletResponse response = new MockHttpServletResponse();
        DocumentUploadServlet servlet = new DocumentUploadServlet();
        servlet.init(new MockServletConfig(context));
        try {
            CarlosProperties.getInstance().setProperty("RA_FORWORD", "/WEB-INF/jsp/billing/ra-upload.jsp");
            CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", documentDir.toString());
            if (inbox == null) {
                CarlosProperties.getInstance().remove("ONEDT_INBOX");
            } else {
                CarlosProperties.getInstance().setProperty("ONEDT_INBOX", inbox);
            }
            CarlosProperties.getInstance().setProperty("ONEDT_ARCHIVE", tempDir.resolve("archive").toString());
            CarlosProperties.getInstance().setProperty("moh_file_management_enabled", String.valueOf(mohFileManagement));

            servlet.service(request, response);
            return response;
        } finally {
            for (int i = 0; i < keys.length; i++) {
                restoreProperty(keys[i], previous[i]);
            }
        }
    }

    private static void restoreProperty(String key, String previousValue) {
        if (previousValue == null) {
            CarlosProperties.getInstance().remove(key);
        } else {
            CarlosProperties.getInstance().setProperty(key, previousValue);
        }
    }
}
