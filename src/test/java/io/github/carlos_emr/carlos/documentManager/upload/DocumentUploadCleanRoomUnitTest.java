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
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.documentManager.upload;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.PMmodule.model.ProgramProvider;
import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.commn.dao.ProviderInboxRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.QueueDao;
import io.github.carlos_emr.carlos.commn.dao.QueueDocumentLinkDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.documentManager.EDoc;
import io.github.carlos_emr.carlos.documentManager.EDocUtil;
import io.github.carlos_emr.carlos.documentManager.actions.DocumentIntakeUploadController;
import io.github.carlos_emr.carlos.documentManager.actions.DocumentUploaderController;
import io.github.carlos_emr.carlos.managers.ProgramManager2;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.SequenceInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.mock.web.MockMultipartHttpServletRequest;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/**
 * Clean-room unit tests for {@link DocumentUploaderViewModelAssembler},
 * {@link DocumentIntakeUploadController}, {@link DocumentUploadService}, and {@code documentUploader.jsp}.
 *
 * @since 2026-12-19
 */
@Tag("unit")
@DisplayName("Batch 6a document uploader MVC and upload endpoint tests")
class DocumentUploadCleanRoomUnitTest extends CarlosUnitTestBase {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final byte[] MINIMAL_PDF = ("%PDF-1.4\n1 0 obj<</Type/Catalog/Pages 2 0 R>>endobj\n"
            + "2 0 obj<</Type/Pages/Kids[3 0 R]/Count 1>>endobj\n"
            + "3 0 obj<</Type/Page/Parent 2 0 R/MediaBox[0 0 100 100]>>endobj\n"
            + "trailer<</Root 1 0 R>>\n%%EOF\n").getBytes(StandardCharsets.ISO_8859_1);

    private SecurityInfoManager securityInfoManager;
    private ProviderDao providerDao;
    private QueueDao queueDao;
    private UserPropertyDAO userPropertyDao;
    private ProviderInboxRoutingDao providerInboxRoutingDao;
    private QueueDocumentLinkDao queueDocumentLinkDao;
    private ProgramManager2 programManager2;

    private MockMultipartHttpServletRequest request;
    private MockHttpServletResponse response;
    private LoggedInInfo loggedInInfo;
    private String prevDocDir;
    private String prevIncomingDir;

    @BeforeEach
    void setUp() {
        securityInfoManager = mock(SecurityInfoManager.class);
        providerDao = mock(ProviderDao.class);
        queueDao = mock(QueueDao.class);
        userPropertyDao = mock(UserPropertyDAO.class);
        providerInboxRoutingDao = mock(ProviderInboxRoutingDao.class);
        queueDocumentLinkDao = mock(QueueDocumentLinkDao.class);
        programManager2 = mock(ProgramManager2.class);

        registerMock(SecurityInfoManager.class, securityInfoManager);
        registerMock(ProviderDao.class, providerDao);
        registerMock(QueueDao.class, queueDao);
        registerMock(UserPropertyDAO.class, userPropertyDao);
        registerMock(ProviderInboxRoutingDao.class, providerInboxRoutingDao);
        registerMock(QueueDocumentLinkDao.class, queueDocumentLinkDao);
        registerMock(ProgramManager2.class, programManager2);

        request = new MockMultipartHttpServletRequest();
        request.setContextPath("/carlos");
        response = new MockHttpServletResponse();

        loggedInInfo = mock(LoggedInInfo.class);
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn("999998");
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), loggedInInfo);

        prevDocDir = CarlosProperties.getInstance().getProperty("DOCUMENT_DIR");
        prevIncomingDir = CarlosProperties.getInstance().getProperty("INCOMINGDOCUMENT_DIR");
    }

    @AfterEach
    void tearDown() {
        restoreProperty("DOCUMENT_DIR", prevDocDir);
        restoreProperty("INCOMINGDOCUMENT_DIR", prevIncomingDir);
    }

    @ParameterizedTest
    @ValueSource(strings = {"upload", "saveDestination", "saveIncomingFolder"})
    void shouldNeedTheRightToWriteDocuments_forEachUploadAddress(String handler) {
        DeclaredRights.assertNeeds(newController(DocumentIntakeUploadController.class), handler, "w", "_edoc");
        DeclaredRights.assertNeeds(newController(DocumentUploaderController.class), "show", "w", "_edoc");
    }

    @Test
    void shouldPopulateImmutableViewModel_whenViewDocumentUploaderAuthorized() {
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_edoc", "w", null)).thenReturn(true);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_queue.2", "r", (String) null)).thenReturn(true);
        Provider p1 = new Provider();
        p1.setProviderNo("101");
        p1.setLastName("Doctor");
        p1.setFirstName("Alpha");
        when(providerDao.getActiveProviders()).thenReturn(List.of(p1));

        HashMap<Integer, String> queues = new HashMap<>();
        queues.put(2, "Radiology");
        queues.put(1, "Default");
        when(queueDao.getHashMapOfQueues()).thenReturn(queues);

        request.getSession().setAttribute("preferredQueue", " 2 ");

        UserProperty destProp = new UserProperty();
        destProp.setValue(UserProperty.INCOMINGDOCS);
        when(userPropertyDao.getProp("999998", UserProperty.UPLOAD_DOCUMENT_DESTINATION)).thenReturn(destProp);

        UserProperty folderProp = new UserProperty();
        folderProp.setValue("Fax");
        when(userPropertyDao.getProp("999998", UserProperty.UPLOAD_INCOMING_DOCUMENT_FOLDER)).thenReturn(folderProp);

        DocumentUploaderViewModel vm = openPage();
        assertThat(vm).isNotNull();
        assertThat(vm.selectedProviderNo()).isEqualTo("0");
        assertThat(vm.selectedQueueId()).isEqualTo(2);
        assertThat(vm.uploadDestination()).isEqualTo(UserProperty.INCOMINGDOCS);
        assertThat(vm.incomingFolder()).isEqualTo("Fax");
        assertThat(vm.providers()).hasSize(1);
        assertThat(vm.providers().get(0).providerNo()).isEqualTo("101");
        assertThat(vm.queues()).extracting(DocumentUploaderViewModel.QueueOption::queueId)
                .containsExactly(1, 2);
    }

    @Test
    void shouldOfferOnlyQueuesThatAcceptTheUpload_forUserWithoutQueueRight() {
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_edoc", "w", null)).thenReturn(true);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_queue.3", "r", (String) null)).thenReturn(true);
        HashMap<Integer, String> queues = new HashMap<>();
        queues.put(1, "Default");
        queues.put(2, "FAKE-Radiology");
        queues.put(3, "FAKE-Referrals");
        when(queueDao.getHashMapOfQueues()).thenReturn(queues);
        request.getSession().setAttribute("preferredQueue", "2");

        DocumentUploaderViewModel vm = openPage();
        assertThat(vm.queues()).extracting(DocumentUploaderViewModel.QueueOption::queueId)
                .containsExactly(1, 3);
        assertThat(vm.selectedQueueId()).as("a queue the page does not offer is not preselected").isEqualTo(1);
    }

    @Test
    void shouldDefaultPreferencesAndFallbackQueue_whenSessionOrPropsInvalid() {
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_edoc", "w", null)).thenReturn(true);
        when(providerDao.getActiveProviders()).thenReturn(List.of());
        when(queueDao.getHashMapOfQueues()).thenReturn(new HashMap<>());
        request.getSession().setAttribute("preferredQueue", "not-a-number");

        DocumentUploaderViewModel vm = openPage();
        assertThat(vm.selectedQueueId()).isEqualTo(1);
        assertThat(vm.uploadDestination()).isEqualTo(UserProperty.PENDINGDOCS);
        assertThat(vm.incomingFolder()).isEqualTo("Mail");
    }

    /** The part that was written would look like a document in the folder, and block the name for the next attempt. */
    @ParameterizedTest
    @ValueSource(strings = {UserProperty.PENDINGDOCS, UserProperty.INCOMINGDOCS})
    void shouldLeaveNoFile_whenTheUploadCannotBeReadToItsEnd(String destination, @TempDir Path storage) throws Exception {
        CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", storage.toString());
        CarlosProperties.getInstance().setProperty("INCOMINGDOCUMENT_DIR", storage.toString());
        request.setParameter("destination", destination);
        request.setParameter("destFolder", "Mail");
        request.setParameter("queue", "1");
        request.addFile(new MockMultipartFile("filedata", "scan.pdf", "application/pdf", MINIMAL_PDF) {
            @Override
            public InputStream getInputStream() {
                return new SequenceInputStream(new ByteArrayInputStream(MINIMAL_PDF), new InputStream() {
                    @Override
                    public int read() throws IOException {
                        throw new IOException("FAKE-disk failure");
                    }
                });
            }
        });

        assertThat(upload().get("error").asText()).isEqualTo("File could not be saved. Upload failed.");

        try (var files = Files.walk(storage)) {
            assertThat(files.filter(Files::isRegularFile)).isEmpty();
        }
    }

    @Test
    void shouldStoreIncomingPdfExclusivelyAndCleanTempFile_whenValid(@TempDir Path tempRoot) throws Exception {
        Path incomingRoot = Files.createDirectory(tempRoot.resolve("incoming"));
        CarlosProperties.getInstance().setProperty("INCOMINGDOCUMENT_DIR", incomingRoot.toString());

        Path stagedUpload = Files.createTempFile("carlos-upload-inc-", ".pdf");
        Files.write(stagedUpload, MINIMAL_PDF);
        try {
            request.setParameter("destination", UserProperty.INCOMINGDOCS);
            request.setParameter("destFolder", "Fax");
            request.setParameter("queue", "1");
            when(securityInfoManager.hasPrivilege(loggedInInfo, "_edoc", "w", null)).thenReturn(true);

            sending(stagedUpload.toFile(), "lab scan 1.pdf");

            upload();
            assertThat(response.getStatus()).isEqualTo(200);
            JsonNode root = JSON.readTree(response.getContentAsString());
            assertThat(root.get(0).get("name").asText()).isEqualTo("lab_scan_1.pdf");
            assertThat(root.get(0).get("size").asLong()).isEqualTo(MINIMAL_PDF.length);
            assertThat(request.getSession().getAttribute("preferredQueue")).isEqualTo("1");
            assertThat(Files.exists(incomingRoot.resolve("1").resolve("Fax").resolve("lab_scan_1.pdf"))).isTrue();

            // Second identical upload triggers CREATE_NEW collision error.
            response = new MockHttpServletResponse();
            sending(stagedUpload.toFile(), "lab scan 1.pdf");
            upload();
            JsonNode dupRoot = JSON.readTree(response.getContentAsString());
            assertThat(dupRoot.get(0).get("error").asText()).startsWith("lab_scan_1.pdf already exists");
        } finally {
            Files.deleteIfExists(stagedUpload);
        }
    }

    @Test
    void shouldReportStorageFailure_whenIncomingRootMissing(@TempDir Path tempRoot) throws Exception {
        Path missingRoot = tempRoot.resolve("unmounted");
        CarlosProperties.getInstance().setProperty("INCOMINGDOCUMENT_DIR", missingRoot.toString());
        Path staged = Files.write(tempRoot.resolve("scan.pdf"), MINIMAL_PDF);
        request.setParameter("destination", UserProperty.INCOMINGDOCS);
        request.setParameter("destFolder", "Mail");
        request.setParameter("queue", "1");
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_edoc", "w", null)).thenReturn(true);

        sending(staged.toFile(), "scan.pdf");
        upload();

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(JSON.readTree(response.getContentAsString()).get(0).get("error").asText())
                .isEqualTo("File could not be saved. Upload failed.");
        assertThat(missingRoot).doesNotExist();
    }

    @ParameterizedTest
    @CsvSource({"note.txt,.pdf", "empty.pdf,Empty files"})
    void shouldRejectIncomingZeroByteAndNonPdf_inSingleElementJsonArray(String name, String message,
            @TempDir Path tempRoot) throws Exception {
        Path incomingRoot = Files.createDirectory(tempRoot.resolve("incoming"));
        CarlosProperties.getInstance().setProperty("INCOMINGDOCUMENT_DIR", incomingRoot.toString());
        request.setParameter("destination", UserProperty.INCOMINGDOCS);
        request.setParameter("destFolder", "Mail");
        request.setParameter("queue", "1");
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_edoc", "w", null)).thenReturn(true);
        sending(Files.createFile(tempRoot.resolve("FAKE-empty")).toFile(), name);

        assertThat(upload().get("error").asText()).contains(message);
    }

    @ParameterizedTest
    @ValueSource(strings = {UserProperty.PENDINGDOCS, UserProperty.INCOMINGDOCS})
    void shouldReturn403BeforeWritingBytes_whenNamedQueueDenied(String destination, @TempDir Path tempRoot)
            throws Exception {
        assertUploadRefused(tempRoot, destination, "9", "report.pdf", 403,
                "Vous n\u2019avez pas acc\u00e8s \u00e0 cette file de documents.");
        verify(securityInfoManager).hasPrivilege(loggedInInfo, "_queue.9", "r", (String) null);
    }

    @ParameterizedTest
    @CsvSource({"pendingDocs, .hidden.pdf", "incomingDocs,", "incomingDocs, ''", "incomingDocs, folder/",
            "incomingDocs, ***", "incomingDocs, scan.@.pdf"})
    void shouldRejectInvalidFilenameBeforeStorage(String destination, String filename, @TempDir Path tempRoot)
            throws Exception {
        // Validation errors use the uploader's HTTP 200 error payload. The last name becomes scan..pdf.
        assertUploadRefused(tempRoot, destination, "1", filename, 200, "Nom de fichier non valide");
    }

    private void assertUploadRefused(Path root, String destination, String queue, String filename,
            int status, String error) throws Exception {
        Path storage = Files.createDirectory(root.resolve("docs"));
        CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", storage.toString());
        CarlosProperties.getInstance().setProperty("INCOMINGDOCUMENT_DIR", storage.toString());
        Path staged = Files.write(root.resolve("scan.pdf"), MINIMAL_PDF);
        request.setParameter("destination", destination);
        request.setParameter("destFolder", "Mail");
        request.setParameter("queue", queue);
        request.getSession().setAttribute("preferredQueue", "3");
        request.addPreferredLocale(Locale.FRENCH);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_edoc", "w", null)).thenReturn(true);

        sending(staged.toFile(), filename);
        upload();

        assertThat(response.getStatus()).isEqualTo(status);
        assertThat(JSON.readTree(response.getContentAsString()).get(0).path("error").asText()).isEqualTo(error);
        assertThat(storage).isEmptyDirectory();
        assertThat(request.getSession().getAttribute("preferredQueue")).isEqualTo("3");
        verifyNoInteractions(providerInboxRoutingDao, queueDocumentLinkDao);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = "9")
    void shouldReplaceStaleQueuePreference_whenPendingUploadSucceeds(String queue, @TempDir Path root)
            throws Exception {
        Path storage = Files.createDirectory(root.resolve("docs"));
        CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", storage.toString());
        Path staged = Files.write(root.resolve("scan.pdf"), MINIMAL_PDF);
        request.setParameter("destination", UserProperty.PENDINGDOCS);
        request.getSession().setAttribute("preferredQueue", "3");
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_edoc", "w", null)).thenReturn(true);
        if (queue != null) {
            request.setParameter("queue", queue);
            when(securityInfoManager.hasPrivilege(loggedInInfo, "_queue.9", "r", (String) null)).thenReturn(true);
        }

        try (var documents = mockStatic(EDocUtil.class)) {
            documents.when(() -> EDocUtil.addDocumentSQL(any(EDoc.class))).thenReturn("777");
            sending(staged.toFile(), "scan.pdf");
            upload();

            assertThat(response.getStatus()).isEqualTo(200);
            JsonNode result = JSON.readTree(response.getContentAsString()).get(0);
            assertThat(result.path("name").asText()).isEqualTo("scan.pdf");
            assertThat(result.has("warning")).isFalse();
            assertThat(request.getSession().getAttribute("preferredQueue")).isEqualTo(queue);
            if (queue == null) {
                verifyNoInteractions(queueDocumentLinkDao);
            } else {
                verify(queueDocumentLinkDao).addActiveQueueDocumentLink(9, 777);
            }
        }
    }

    @Test
    void shouldDeleteOrphanFile_whenAddDocumentSqlThrows(@TempDir Path tempRoot) throws Exception {
        Path docDir = Files.createDirectory(tempRoot.resolve("docs"));
        CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", docDir.toString());

        Path uploadTmp = Files.createTempFile("carlos-upload-orphan-", ".pdf");
        Files.write(uploadTmp, MINIMAL_PDF);
        try (MockedStatic<EDocUtil> edocUtilMock = mockStatic(EDocUtil.class)) {
            edocUtilMock.when(() -> EDocUtil.getPDFPageCount(anyString())).thenReturn(1);
            edocUtilMock.when(() -> EDocUtil.addDocumentSQL(any(EDoc.class)))
                    .thenThrow(new IllegalStateException("Simulated DB failure"));
            request.setParameter("destination", UserProperty.PENDINGDOCS);
            request.setParameter("queue", "-1");
            when(securityInfoManager.hasPrivilege(loggedInInfo, "_edoc", "w", null)).thenReturn(true);

            sending(uploadTmp.toFile(), "orphan.pdf");
            upload();

            assertThat(response.getStatus()).isEqualTo(200);
            assertThat(JSON.readTree(response.getContentAsString()).get(0).hasNonNull("error")).isTrue();
            try (var files = Files.list(docDir)) {
                assertThat(files.toList()).isEmpty();
            }
        } finally {
            Files.deleteIfExists(uploadTmp);
        }
    }

    @Test
    void shouldIsolatePostSaveFailureAndStillReturnSuccessJson_whenInboxRoutingThrows(@TempDir Path tempRoot)
            throws Exception {
        Path docDir = Files.createDirectory(tempRoot.resolve("docs"));
        CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", docDir.toString());

        Path uploadTmp = Files.createTempFile("carlos-upload-ok-", ".pdf");
        Files.write(uploadTmp, MINIMAL_PDF);
        try (MockedStatic<EDocUtil> edocUtilMock = mockStatic(EDocUtil.class)) {
            edocUtilMock.when(() -> EDocUtil.getPDFPageCount(anyString())).thenReturn(1);
            ArgumentCaptor<EDoc> docCaptor = ArgumentCaptor.forClass(EDoc.class);
            edocUtilMock.when(() -> EDocUtil.addDocumentSQL(docCaptor.capture())).thenReturn("777");

            ProgramProvider prog = new ProgramProvider();
            prog.setProgramId(12L);
            when(programManager2.getCurrentProgramInDomain(loggedInInfo)).thenReturn(prog);
            doThrow(new RuntimeException("Inbox routing timeout"))
                    .when(providerInboxRoutingDao).addToProviderInboxStrict(anyString(), anyInt(), eq("DOC"));
            request.setParameter("destination", UserProperty.PENDINGDOCS);
            request.setParameter("provider", "101");
            request.setParameter("queue", "1");
            request.setParameter("source", "scanner");
            when(securityInfoManager.hasPrivilege(loggedInInfo, "_edoc", "w", null)).thenReturn(true);

            sending(uploadTmp.toFile(), "scan.pdf");
            upload();

            assertThat(response.getStatus()).isEqualTo(200);
            JsonNode root = JSON.readTree(response.getContentAsString());
            assertThat(root.get(0).get("name").asText()).isEqualTo("scan.pdf");
            assertThat(root.get(0).get("size").asLong()).isEqualTo(MINIMAL_PDF.length);
            // The lost routing is reported, and never as an error: the page offers files with an error again.
            assertThat(root.get(0).get("warning").asText()).startsWith("The document was saved");
            assertThat(root.get(0).has("error")).isFalse();
            assertThat(docCaptor.getValue().getProgramId()).isEqualTo(12);
            assertThat(docCaptor.getValue().getSource()).isEqualTo("scanner");
            assertThat(docCaptor.getValue().getContentType()).isEqualTo("application/pdf");
            assertThat(docCaptor.getValue().getNumberOfPages()).isEqualTo(1);
        } finally {
            Files.deleteIfExists(uploadTmp);
        }
    }

    @Test
    void shouldRenderDocumentUploaderJspWithZeroScriptletsAndRequiredContracts() throws Exception {
        String jsp = Files.readString(Path.of("src/main/webapp/WEB-INF/jsp/documentManager/documentUploader.jsp"));
        String js = Files.readString(Path.of("src/main/webapp/js/documentManager/documentUploader.js"));
        assertThat(jsp).doesNotContain("<%=");
        assertThat(jsp).doesNotContain("<%!");
        assertThat(jsp.replaceAll("(?s)<%--.*?--%>", "").replaceAll("<%@", "")).doesNotContain("<%");
        assertThat(jsp).contains("<carlos:scriptPolicy/>");
        assertThat(jsp).contains("fontawesome-all.min.css");
        assertThat(jsp).contains("bootstrap.min.css");
        assertThat(jsp).contains("/js/documentManager/documentUploader.js");
        assertThat(jsp).contains("id=\"fileupload\"");
        assertThat(jsp).contains("id=\"btnUpload\"");
        assertThat(jsp).contains("id=\"btnReset\"");
        assertThat(jsp).contains("id=\"drop-area\"");
        assertThat(jsp).contains("id=\"fileList\"");
        assertThat(js).contains("btn-remove");
        assertThat(js).contains("xhr.status !== 204");
        assertThat(js).contains("MSG_CHOICE_NOT_SAVED");
        assertThat(jsp).doesNotContain("innerHTML");
        assertThat(js).doesNotContain("innerHTML");
        assertThat(jsp).doesNotContain("DMSLoader.gif");
        assertThat(jsp).doesNotContain("images/icons/");
        assertThat(jsp).doesNotContain("jquery.rotate");
    }

    @Test
    void shouldWriteJsonErrorArray_whenUploadRefusedExceptionHandled() throws Exception {
        DocumentIntakeUploadController controller = newController(DocumentIntakeUploadController.class);
        org.springframework.context.support.StaticMessageSource source =
                new org.springframework.context.support.StaticMessageSource();
        source.addMessage("fake.upload.refused", Locale.ENGLISH, "Bad \"file\" \\ line\nbreak");
        source.addMessage("dms.addDocument.errorZeroSize", Locale.ENGLISH, "Empty file");
        io.github.carlos_emr.carlos.app.mvc.PageMessages messages =
                new io.github.carlos_emr.carlos.app.mvc.PageMessages(source, Locale.ENGLISH);
        io.github.carlos_emr.carlos.app.mvc.upload.UploadRefusedException refused =
                new io.github.carlos_emr.carlos.app.mvc.upload.UploadRefusedException(
                        List.of(new io.github.carlos_emr.carlos.app.mvc.upload.UploadRefusal("fake.upload.refused",
                                List.of())));

        controller.refused(refused, messages, response);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentType()).startsWith("application/json");
        JsonNode root = JSON.readTree(response.getContentAsString());
        assertThat(root.isArray()).isTrue();
        assertThat(root).hasSize(1);
        assertThat(root.get(0).get("error").asText()).isEqualTo("Bad \"file\" \\ line\nbreak");
    }

    @Test
    void shouldFallbackToZeroSizeMessage_whenUploadRefusedHasNoEntries() throws Exception {
        DocumentIntakeUploadController controller = newController(DocumentIntakeUploadController.class);
        org.springframework.context.support.StaticMessageSource source =
                new org.springframework.context.support.StaticMessageSource();
        source.addMessage("dms.addDocument.errorZeroSize", Locale.ENGLISH, "Empty file");
        io.github.carlos_emr.carlos.app.mvc.PageMessages messages =
                new io.github.carlos_emr.carlos.app.mvc.PageMessages(source, Locale.ENGLISH);
        io.github.carlos_emr.carlos.app.mvc.upload.UploadRefusedException refused =
                new io.github.carlos_emr.carlos.app.mvc.upload.UploadRefusedException(List.of());

        controller.refused(refused, messages, response);

        assertThat(response.getStatus()).isEqualTo(200);
        JsonNode root = JSON.readTree(response.getContentAsString());
        assertThat(root.get(0).get("error").asText()).isEqualTo("Empty file");
    }

    @Test
    void shouldRejectTraversalInIncomingFilenameSanitizer() {
        assertThatThrownBy(() -> DocumentUploadService.sanitizeIncomingFilename(".."))
                .isInstanceOf(RuntimeException.class);
        assertThatThrownBy(() -> DocumentUploadService.sanitizeIncomingFilename("a..b.pdf"))
                .isInstanceOf(RuntimeException.class);
        assertThat(DocumentUploadService.sanitizeIncomingFilename("C:\\fakepath\\Patient Scan 01.pdf"))
                .isEqualTo("Patient_Scan_01.pdf");
    }

    @ParameterizedTest
    @ValueSource(strings = {"abc", "1;drop", "0", "-2"})
    void shouldRejectMalformedQueueId_beforeWritingBytes(String queueId, @TempDir Path root) throws Exception {
        assertUploadRefused(root, UserProperty.PENDINGDOCS, queueId, "report.pdf", 200,
                "Le t\u00e9l\u00e9versement du document a \u00e9chou\u00e9");
    }

    @ParameterizedTest
    @ValueSource(strings = {UserProperty.PENDINGDOCS, UserProperty.INCOMINGDOCS})
    void shouldRejectSpoofedPdf_withoutPdfHeader(String destination, @TempDir Path tempRoot) throws Exception {
        Path storage = Files.createDirectory(tempRoot.resolve("docs"));
        CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", storage.toString());
        CarlosProperties.getInstance().setProperty("INCOMINGDOCUMENT_DIR", storage.toString());
        request.setParameter("destination", destination);
        request.setParameter("destFolder", "Mail");
        request.setParameter("queue", "1");
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_edoc", "w", null)).thenReturn(true);
        request.addFile(new MockMultipartFile("filedata", "fake.pdf", "application/pdf",
                "<html>fake</html>".getBytes(StandardCharsets.UTF_8)));

        JsonNode result = upload();

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(result.hasNonNull("error")).isTrue();
        assertThat(storage).isEmptyDirectory();
    }

    @Test
    void shouldBoundSourceToColumnLimit_whenSourceExceedsSixtyChars(@TempDir Path tempRoot) throws Exception {
        Path docDir = Files.createDirectory(tempRoot.resolve("docs"));
        CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", docDir.toString());
        String overlongSource = "a".repeat(59) + "\uD83D\uDCC4" + "tail";
        try (MockedStatic<EDocUtil> edocUtilMock = mockStatic(EDocUtil.class)) {
            edocUtilMock.when(() -> EDocUtil.getPDFPageCount(anyString())).thenReturn(1);
            ArgumentCaptor<EDoc> docCaptor = ArgumentCaptor.forClass(EDoc.class);
            edocUtilMock.when(() -> EDocUtil.addDocumentSQL(docCaptor.capture())).thenReturn("777");
            request.setParameter("destination", UserProperty.PENDINGDOCS);
            request.setParameter("queue", "-1");
            request.setParameter("source", overlongSource);
            when(securityInfoManager.hasPrivilege(loggedInInfo, "_edoc", "w", null)).thenReturn(true);
            request.addFile(new MockMultipartFile("filedata", "bounded.pdf", "application/pdf", MINIMAL_PDF));

            JsonNode result = upload();

            assertThat(result.path("name").asText()).isEqualTo("bounded.pdf");
            String storedSource = docCaptor.getValue().getSource();
            assertThat(storedSource.codePointCount(0, storedSource.length())).isEqualTo(60);
            assertThat(storedSource).isEqualTo("a".repeat(59) + "\uD83D\uDCC4");
        }
    }

    @ParameterizedTest
    @CsvSource({
            "text/html; charset=utf-8, application/octet-stream",
            "image/svg+xml, application/octet-stream",
            "application/xhtml+xml, application/octet-stream",
            "text/javascript, application/octet-stream",
            "image/png; charset=binary, image/png"
    })
    void shouldNormalizeContentType_forNonPdfUploads(String rawContentType, String expectedContentType,
            @TempDir Path tempRoot) throws Exception {
        Path docDir = Files.createDirectory(tempRoot.resolve("docs"));
        CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", docDir.toString());
        try (MockedStatic<EDocUtil> edocUtilMock = mockStatic(EDocUtil.class)) {
            ArgumentCaptor<EDoc> docCaptor = ArgumentCaptor.forClass(EDoc.class);
            edocUtilMock.when(() -> EDocUtil.addDocumentSQL(docCaptor.capture())).thenReturn("778");
            request.setParameter("destination", UserProperty.PENDINGDOCS);
            request.setParameter("queue", "-1");
            when(securityInfoManager.hasPrivilege(loggedInInfo, "_edoc", "w", null)).thenReturn(true);
            request.addFile(new MockMultipartFile("filedata", "note.bin", rawContentType,
                    "FAKE-content".getBytes(StandardCharsets.UTF_8)));

            JsonNode result = upload();

            assertThat(result.path("name").asText()).isEqualTo("note.bin");
            assertThat(docCaptor.getValue().getContentType()).isEqualTo(expectedContentType);
        }
    }

    @Test
    void shouldNormalizeContentTypeContainingCrlf_toOctetStream(@TempDir Path tempRoot) throws Exception {
        Path docDir = Files.createDirectory(tempRoot.resolve("docs"));
        CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", docDir.toString());
        try (MockedStatic<EDocUtil> edocUtilMock = mockStatic(EDocUtil.class)) {
            ArgumentCaptor<EDoc> docCaptor = ArgumentCaptor.forClass(EDoc.class);
            edocUtilMock.when(() -> EDocUtil.addDocumentSQL(docCaptor.capture())).thenReturn("779");
            request.setParameter("destination", UserProperty.PENDINGDOCS);
            request.setParameter("queue", "-1");
            when(securityInfoManager.hasPrivilege(loggedInInfo, "_edoc", "w", null)).thenReturn(true);
            request.addFile(new MockMultipartFile("filedata", "note.txt", "text/plain\r\nX-Injected: 1",
                    "FAKE-content".getBytes(StandardCharsets.UTF_8)));

            upload();

            assertThat(docCaptor.getValue().getContentType()).isEqualTo("application/octet-stream");
        }
    }

    @Test
    void shouldDowngradeSpoofedApplicationPdfOnNonPdfFilename_toOctetStream(@TempDir Path tempRoot) throws Exception {
        Path docDir = Files.createDirectory(tempRoot.resolve("docs"));
        CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", docDir.toString());
        try (MockedStatic<EDocUtil> edocUtilMock = mockStatic(EDocUtil.class)) {
            ArgumentCaptor<EDoc> docCaptor = ArgumentCaptor.forClass(EDoc.class);
            edocUtilMock.when(() -> EDocUtil.addDocumentSQL(docCaptor.capture())).thenReturn("780");
            request.setParameter("destination", UserProperty.PENDINGDOCS);
            request.setParameter("queue", "-1");
            when(securityInfoManager.hasPrivilege(loggedInInfo, "_edoc", "w", null)).thenReturn(true);
            request.addFile(new MockMultipartFile("filedata", "note.bin", "application/pdf",
                    "FAKE-not-a-pdf".getBytes(StandardCharsets.UTF_8)));

            upload();

            assertThat(docCaptor.getValue().getContentType()).isEqualTo("application/octet-stream");
        }
    }

    /** What the page gets when this user opens it. */
    private DocumentUploaderViewModel openPage() {
        return new DocumentUploaderViewModelAssembler(securityInfoManager, providerDao, queueDao,
                new DocumentUploadPreferencesService(userPropertyDao)).assemble(loggedInInfo, request.getSession());
    }

    /** Puts one file into the request, in the place of the last one. */
    private void sending(File file, String originalName) throws IOException {
        request.getMultiFileMap().clear();
        request.addFile(new MockMultipartFile("filedata", originalName, "application/pdf",
                Files.readAllBytes(file.toPath())));
    }

    /** @return the only entry of the answer */
    private JsonNode upload() throws Exception {
        PageRequests.call(newController(DocumentIntakeUploadController.class), "upload", request, response);
        JsonNode answer = JSON.readTree(response.getContentAsString());
        assertThat(answer.isArray()).isTrue();
        assertThat(answer).hasSize(1);
        return answer.get(0);
    }

    private void restoreProperty(String key, String previous) {
        if (previous == null) {
            CarlosProperties.getInstance().remove(key);
        } else {
            CarlosProperties.getInstance().setProperty(key, previous);
        }
    }
}
