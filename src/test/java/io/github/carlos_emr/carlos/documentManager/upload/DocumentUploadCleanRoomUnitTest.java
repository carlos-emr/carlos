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
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.PMmodule.model.ProgramProvider;
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.form.Forms;
import io.github.carlos_emr.carlos.app.mvc.upload.UploadedFile;
import io.github.carlos_emr.carlos.commn.dao.ProviderInboxRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.QueueDao;
import io.github.carlos_emr.carlos.commn.dao.QueueDocumentLinkDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.documentManager.EDoc;
import io.github.carlos_emr.carlos.documentManager.EDocUtil;
import io.github.carlos_emr.carlos.documentManager.actions.DocumentIntakeUploadController;
import io.github.carlos_emr.carlos.documentManager.actions.DocumentIntakeUploadForm;
import io.github.carlos_emr.carlos.documentManager.actions.ViewDocumentUploaderController;
import io.github.carlos_emr.carlos.managers.NioFileManager;
import io.github.carlos_emr.carlos.managers.ProgramManager2;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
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
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/**
 * Clean-room unit tests for {@link ViewDocumentUploaderController},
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
    private NioFileManager nioFileManager;

    private MockHttpServletRequest request;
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
        nioFileManager = mock(NioFileManager.class);

        registerMock(SecurityInfoManager.class, securityInfoManager);
        registerMock(ProviderDao.class, providerDao);
        registerMock(QueueDao.class, queueDao);
        registerMock(UserPropertyDAO.class, userPropertyDao);
        registerMock(ProviderInboxRoutingDao.class, providerInboxRoutingDao);
        registerMock(QueueDocumentLinkDao.class, queueDocumentLinkDao);
        registerMock(ProgramManager2.class, programManager2);
        registerMock(NioFileManager.class, nioFileManager);

        request = new MockHttpServletRequest();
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

        ViewDocumentUploaderController action = new ViewDocumentUploaderController(
                securityInfoManager, providerDao, queueDao, userPropertyDao);
        assertThat(action.execute(request)).isEqualTo(PageSupport.SUCCESS);

        DocumentUploaderViewModel vm =
                (DocumentUploaderViewModel) request.getAttribute(ViewDocumentUploaderController.VIEW_MODEL_ATTRIBUTE);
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

        new ViewDocumentUploaderController(securityInfoManager, providerDao, queueDao, userPropertyDao).execute(request);

        DocumentUploaderViewModel vm =
                (DocumentUploaderViewModel) request.getAttribute(ViewDocumentUploaderController.VIEW_MODEL_ATTRIBUTE);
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

        ViewDocumentUploaderController action = new ViewDocumentUploaderController(
                securityInfoManager, providerDao, queueDao, userPropertyDao);
        assertThat(action.execute(request)).isEqualTo(PageSupport.SUCCESS);

        DocumentUploaderViewModel vm =
                (DocumentUploaderViewModel) request.getAttribute(ViewDocumentUploaderController.VIEW_MODEL_ATTRIBUTE);
        assertThat(vm.selectedQueueId()).isEqualTo(1);
        assertThat(vm.uploadDestination()).isEqualTo(UserProperty.PENDINGDOCS);
        assertThat(vm.incomingFolder()).isEqualTo("Mail");
    }

    @Test
    void shouldSkipSaveProp_whenUserPropertyUnchanged() throws Exception {
        request.setMethod("POST");
        request.setParameter("method", "setUploadDestination");
        request.setParameter("destination", UserProperty.PENDINGDOCS);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_edoc", "w", null)).thenReturn(true);

        UserProperty existing = new UserProperty();
        existing.setProviderNo("999998");
        existing.setName(UserProperty.UPLOAD_DOCUMENT_DESTINATION);
        existing.setValue(UserProperty.PENDINGDOCS);
        when(userPropertyDao.getProp("999998", UserProperty.UPLOAD_DOCUMENT_DESTINATION)).thenReturn(existing);

        DocumentIntakeUploadController action = newController(DocumentIntakeUploadController.class);
        assertThat(action.execute(request, response, Forms.of(DocumentIntakeUploadForm.class, Map.of()), PageRequests.noProblems(), PageRequests.messages())).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(200);
        verify(userPropertyDao, never()).saveProp(any(UserProperty.class));
        verify(userPropertyDao, never()).saveProp(anyString(), anyString(), anyString());
    }

    @Test
    void shouldHandleUploadedFilesAwareSecurityExceptionGracefully_withoutThrowing500() throws Exception {
        request.setMethod("POST");
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_edoc", "w", null)).thenReturn(true);

        UploadedFile badUpload = mock(UploadedFile.class);
        when(badUpload.getInputName()).thenReturn("filedata");
        when(badUpload.getContent()).thenReturn(new File("/etc/passwd"));
        when(badUpload.getOriginalName()).thenReturn("passwd.pdf");

        DocumentIntakeUploadController action = newController(DocumentIntakeUploadController.class);
        action.withUploadedFiles(List.of(badUpload));

        assertThat(action.execute(request, response, Forms.of(DocumentIntakeUploadForm.class, Map.of()), PageRequests.noProblems(), PageRequests.messages())).isEqualTo(PageSupport.NONE);
        JsonNode root = JSON.readTree(response.getContentAsString());
        assertThat(root.isArray()).isTrue();
        assertThat(root).hasSize(1);
        assertThat(root.get(0).hasNonNull("error")).isTrue();
        verifyNoInteractions(nioFileManager);
    }

    @Test
    void shouldStoreIncomingPdfExclusivelyAndCleanTempFile_whenValid(@TempDir Path tempRoot) throws Exception {
        Path incomingRoot = Files.createDirectory(tempRoot.resolve("incoming"));
        CarlosProperties.getInstance().setProperty("INCOMINGDOCUMENT_DIR", incomingRoot.toString());

        Path stagedUpload = Files.createTempFile("carlos-upload-inc-", ".pdf");
        Files.write(stagedUpload, MINIMAL_PDF);
        try {
            request.setMethod("POST");
            request.setParameter("method", "executeUpload");
            request.setParameter("destination", UserProperty.INCOMINGDOCS);
            request.setParameter("destFolder", "Fax");
            request.setParameter("queue", "1");
            when(securityInfoManager.hasPrivilege(loggedInInfo, "_edoc", "w", null)).thenReturn(true);

            UploadedFile uploaded = mockUploadedFile("filedata", stagedUpload.toFile(), "lab scan 1.pdf");
            DocumentIntakeUploadController action = newController(DocumentIntakeUploadController.class);
            action.withUploadedFiles(List.of(uploaded));

            assertThat(action.execute(request, response, Forms.of(DocumentIntakeUploadForm.class, Map.of()), PageRequests.noProblems(), PageRequests.messages())).isEqualTo(PageSupport.NONE);
            assertThat(response.getStatus()).isEqualTo(200);
            JsonNode root = JSON.readTree(response.getContentAsString());
            assertThat(root.get(0).get("name").asText()).isEqualTo("lab_scan_1.pdf");
            assertThat(root.get(0).get("size").asLong()).isEqualTo(MINIMAL_PDF.length);
            assertThat(request.getSession().getAttribute("preferredQueue")).isEqualTo("1");
            assertThat(Files.exists(incomingRoot.resolve("1").resolve("Fax").resolve("lab_scan_1.pdf"))).isTrue();
            verify(nioFileManager).deleteTempFile(stagedUpload.toRealPath().toString());

            // Second identical upload triggers CREATE_NEW collision error.
            response = new MockHttpServletResponse();
            DocumentIntakeUploadController dupAction = newController(DocumentIntakeUploadController.class);
            dupAction.withUploadedFiles(List.of(uploaded));
            dupAction.execute(request, response, Forms.of(DocumentIntakeUploadForm.class, Map.of()), PageRequests.noProblems(), PageRequests.messages());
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
        request.setMethod("POST");
        request.setParameter("destination", UserProperty.INCOMINGDOCS);
        request.setParameter("destFolder", "Mail");
        request.setParameter("queue", "1");
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_edoc", "w", null)).thenReturn(true);

        DocumentIntakeUploadController action = newController(DocumentIntakeUploadController.class);
        action.withUploadedFiles(List.of(mockUploadedFile("filedata", staged.toFile(), "scan.pdf")));
        assertThat(action.execute(request, response, Forms.of(DocumentIntakeUploadForm.class, Map.of()),
                PageRequests.noProblems(), PageRequests.messages())).isEqualTo(PageSupport.NONE);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(JSON.readTree(response.getContentAsString()).get(0).get("error").asText())
                .isEqualTo("File could not be saved. Upload failed.");
        assertThat(missingRoot).doesNotExist();
        verify(nioFileManager).deleteTempFile(staged.toRealPath().toString());
    }

    @Test
    void shouldRejectIncomingZeroByteAndNonPdf_inSingleElementJsonArray(@TempDir Path tempRoot) throws Exception {
        Path incomingRoot = Files.createDirectory(tempRoot.resolve("incoming"));
        CarlosProperties.getInstance().setProperty("INCOMINGDOCUMENT_DIR", incomingRoot.toString());

        Path emptyPdf = Files.createTempFile("carlos-upload-empty-", ".pdf");
        try {
            request.setMethod("POST");
            request.setParameter("destination", UserProperty.INCOMINGDOCS);
            request.setParameter("destFolder", "Mail");
            request.setParameter("queue", "1");
            when(securityInfoManager.hasPrivilege(loggedInInfo, "_edoc", "w", null)).thenReturn(true);

            DocumentIntakeUploadController nonPdfAction = newController(DocumentIntakeUploadController.class);
            nonPdfAction.withUploadedFiles(List.of(mockUploadedFile("filedata", emptyPdf.toFile(), "note.txt")));
            nonPdfAction.execute(request, response, Forms.of(DocumentIntakeUploadForm.class, Map.of()), PageRequests.noProblems(), PageRequests.messages());
            assertThat(JSON.readTree(response.getContentAsString()).get(0).get("error").asText())
                    .contains(".pdf");

            response = new MockHttpServletResponse();
            DocumentIntakeUploadController emptyAction = newController(DocumentIntakeUploadController.class);
            emptyAction.withUploadedFiles(List.of(mockUploadedFile("filedata", emptyPdf.toFile(), "empty.pdf")));
            emptyAction.execute(request, response, Forms.of(DocumentIntakeUploadForm.class, Map.of()), PageRequests.noProblems(), PageRequests.messages());
            assertThat(JSON.readTree(response.getContentAsString()).get(0).get("error").asText())
                    .contains("Empty files");
        } finally {
            Files.deleteIfExists(emptyPdf);
        }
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
        request.setMethod("POST");
        request.setParameter("destination", destination);
        request.setParameter("destFolder", "Mail");
        request.setParameter("queue", queue);
        request.getSession().setAttribute("preferredQueue", "3");
        request.addPreferredLocale(Locale.FRENCH);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_edoc", "w", null)).thenReturn(true);

        DocumentIntakeUploadController action = newController(DocumentIntakeUploadController.class);
        action.withUploadedFiles(List.of(mockUploadedFile("filedata", staged.toFile(), filename)));
        action.execute(request, response, Forms.of(DocumentIntakeUploadForm.class, Map.of()), PageRequests.noProblems(), PageRequests.messages());

        assertThat(response.getStatus()).isEqualTo(status);
        assertThat(JSON.readTree(response.getContentAsString()).get(0).path("error").asText()).isEqualTo(error);
        assertThat(storage).isEmptyDirectory();
        assertThat(request.getSession().getAttribute("preferredQueue")).isEqualTo("3");
        verifyNoInteractions(providerInboxRoutingDao, queueDocumentLinkDao);
        verify(nioFileManager).deleteTempFile(staged.toRealPath().toString());
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = "9")
    void shouldReplaceStaleQueuePreference_whenPendingUploadSucceeds(String queue, @TempDir Path root)
            throws Exception {
        Path storage = Files.createDirectory(root.resolve("docs"));
        CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", storage.toString());
        Path staged = Files.write(root.resolve("scan.pdf"), MINIMAL_PDF);
        request.setMethod("POST");
        request.setParameter("destination", UserProperty.PENDINGDOCS);
        request.getSession().setAttribute("preferredQueue", "3");
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_edoc", "w", null)).thenReturn(true);
        if (queue != null) {
            request.setParameter("queue", queue);
            when(securityInfoManager.hasPrivilege(loggedInInfo, "_queue.9", "r", (String) null)).thenReturn(true);
        }

        try (var documents = mockStatic(EDocUtil.class)) {
            documents.when(() -> EDocUtil.addDocumentSQL(any(EDoc.class))).thenReturn("777");
            DocumentIntakeUploadController action = newController(DocumentIntakeUploadController.class);
            action.withUploadedFiles(List.of(mockUploadedFile("filedata", staged.toFile(), "scan.pdf")));
            action.execute(request, response, Forms.of(DocumentIntakeUploadForm.class, Map.of()), PageRequests.noProblems(), PageRequests.messages());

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

            request.setMethod("POST");
            request.setParameter("destination", UserProperty.PENDINGDOCS);
            request.setParameter("queue", "-1");
            when(securityInfoManager.hasPrivilege(loggedInInfo, "_edoc", "w", null)).thenReturn(true);

            DocumentIntakeUploadController action = newController(DocumentIntakeUploadController.class);
            action.withUploadedFiles(List.of(mockUploadedFile("filedata", uploadTmp.toFile(), "orphan.pdf")));
            action.execute(request, response, Forms.of(DocumentIntakeUploadForm.class, Map.of()), PageRequests.noProblems(), PageRequests.messages());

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
                    .when(providerInboxRoutingDao).addToProviderInbox(anyString(), anyInt(), eq("DOC"));

            request.setMethod("POST");
            request.setParameter("destination", UserProperty.PENDINGDOCS);
            request.setParameter("provider", "101");
            request.setParameter("queue", "1");
            request.setParameter("source", "scanner");
            when(securityInfoManager.hasPrivilege(loggedInInfo, "_edoc", "w", null)).thenReturn(true);

            DocumentIntakeUploadController action = newController(DocumentIntakeUploadController.class);
            action.withUploadedFiles(List.of(mockUploadedFile("filedata", uploadTmp.toFile(), "scan.pdf")));
            action.execute(request, response, Forms.of(DocumentIntakeUploadForm.class, Map.of()), PageRequests.noProblems(), PageRequests.messages());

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
        assertThat(jsp).doesNotContain("<%=");
        assertThat(jsp).doesNotContain("<%!");
        assertThat(jsp.replaceAll("(?s)<%--.*?--%>", "").replaceAll("<%@", "")).doesNotContain("<%");
        assertThat(jsp).contains("fontawesome-all.min.css");
        assertThat(jsp).contains("bootstrap.min.css");
        assertThat(jsp).contains("id=\"fileupload\"");
        assertThat(jsp).contains("id=\"btnUpload\"");
        assertThat(jsp).contains("id=\"btnReset\"");
        assertThat(jsp).contains("id=\"drop-area\"");
        assertThat(jsp).contains("id=\"fileList\"");
        assertThat(jsp).contains("btn-remove");
        assertThat(jsp).doesNotContain("innerHTML");
        assertThat(jsp).doesNotContain("DMSLoader.gif");
        assertThat(jsp).doesNotContain("images/icons/");
        assertThat(jsp).doesNotContain("jquery.rotate");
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

    private UploadedFile mockUploadedFile(String partName, File file, String originalName) {
        UploadedFile uploaded = mock(UploadedFile.class);
        when(uploaded.getInputName()).thenReturn(partName);
        when(uploaded.getContent()).thenReturn(file);
        when(uploaded.getOriginalName()).thenReturn(originalName);
        when(uploaded.getContentType()).thenReturn("application/pdf");
        return uploaded;
    }

    private void restoreProperty(String key, String previous) {
        if (previous == null) {
            CarlosProperties.getInstance().remove(key);
        } else {
            CarlosProperties.getInstance().setProperty(key, previous);
        }
    }
}
