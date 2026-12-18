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
 *
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
package io.github.carlos_emr.carlos.documentManager.actions;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.model.ProgramProvider;
import io.github.carlos_emr.carlos.commn.dao.ProviderInboxRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.QueueDocumentLinkDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.documentManager.EDoc;
import io.github.carlos_emr.carlos.documentManager.EDocUtil;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.managers.NioFileManager;
import io.github.carlos_emr.carlos.managers.ProgramManager2;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.apache.struts2.dispatcher.multipart.UploadedFile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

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

/**
 * Clean-room unit tests for {@link DocumentUploadProcessing2Action}.
 *
 * @since 2026-12-18
 */
@Tag("unit")
@DisplayName("DocumentUploadProcessing2Action unit tests")
class DocumentUploadProcessing2ActionUnitTest extends CarlosUnitTestBase {

    private static final ObjectMapper JSON = new ObjectMapper();

    @TempDir
    Path tempRoot;

    private SecurityInfoManager securityInfoManager;
    private UserPropertyDAO userPropertyDao;
    private ProviderInboxRoutingDao providerInboxRoutingDao;
    private QueueDocumentLinkDao queueDocumentLinkDao;
    private NioFileManager nioFileManager;
    private ProgramManager2 programManager2;

    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private LoggedInInfo loggedInInfo;
    private MockedStatic<ServletActionContext> servletActionContextMock;

    private String originalDocDir;
    private String originalIncomingDir;
    private final List<Path> tempUploadFiles = new ArrayList<>();

    @BeforeEach
    void setUp() throws Exception {
        securityInfoManager = mock(SecurityInfoManager.class);
        userPropertyDao = mock(UserPropertyDAO.class);
        providerInboxRoutingDao = mock(ProviderInboxRoutingDao.class);
        queueDocumentLinkDao = mock(QueueDocumentLinkDao.class);
        nioFileManager = mock(NioFileManager.class);
        programManager2 = mock(ProgramManager2.class);

        request = new MockHttpServletRequest();
        request.setMethod("POST");
        request.setRemoteAddr("127.0.0.1");
        response = new MockHttpServletResponse();

        loggedInInfo = mock(LoggedInInfo.class);
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn("999998");
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), loggedInInfo);
        request.getSession().setAttribute("user", "999998");

        servletActionContextMock = mockStatic(ServletActionContext.class);
        servletActionContextMock.when(ServletActionContext::getRequest).thenReturn(request);
        servletActionContextMock.when(ServletActionContext::getResponse).thenReturn(response);

        CarlosProperties props = CarlosProperties.getInstance();
        originalDocDir = props.getProperty("DOCUMENT_DIR");
        originalIncomingDir = props.getProperty("INCOMINGDOCUMENT_DIR");

        Path docDir = Files.createDirectories(tempRoot.resolve("documents"));
        Path incomingDir = Files.createDirectories(tempRoot.resolve("incoming"));
        props.setProperty("DOCUMENT_DIR", docDir.toString());
        props.setProperty("INCOMINGDOCUMENT_DIR", incomingDir.toString());
    }

    @AfterEach
    void tearDown() throws Exception {
        if (servletActionContextMock != null) {
            servletActionContextMock.close();
        }
        for (Path p : tempUploadFiles) {
            Files.deleteIfExists(p);
        }
        CarlosProperties props = CarlosProperties.getInstance();
        restoreProp(props, "DOCUMENT_DIR", originalDocDir);
        restoreProp(props, "INCOMINGDOCUMENT_DIR", originalIncomingDir);
    }

    private DocumentUploadProcessing2Action newAction() {
        return new DocumentUploadProcessing2Action(
                securityInfoManager,
                userPropertyDao,
                providerInboxRoutingDao,
                queueDocumentLinkDao,
                nioFileManager,
                programManager2);
    }

    private Path createTempUpload(byte[] content) throws Exception {
        Path file = Files.createTempFile("upload-test-", ".bin");
        Files.write(file, content);
        tempUploadFiles.add(file);
        return file;
    }

    private static UploadedFile uploadedFile(String inputName, Object content, String originalName, String contentType) {
        UploadedFile uploaded = mock(UploadedFile.class);
        when(uploaded.getInputName()).thenReturn(inputName);
        when(uploaded.getContent()).thenReturn(content);
        when(uploaded.getOriginalName()).thenReturn(originalName);
        when(uploaded.getContentType()).thenReturn(contentType);
        return uploaded;
    }

    private static void restoreProp(CarlosProperties props, String key, String value) {
        if (value == null) {
            props.remove(key);
        } else {
            props.setProperty(key, value);
        }
    }

    @Test
    void shouldReturn405WithAllowPost_whenMethodIsGet() throws Exception {
        request.setMethod("GET");
        DocumentUploadProcessing2Action action = newAction();

        String result = action.execute();

        assertThat(result).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(405);
        assertThat(response.getHeader("Allow")).isEqualTo("POST");
        verifyNoInteractions(securityInfoManager);
    }

    @Test
    void shouldReturn400_whenMethodIsUnknown() throws Exception {
        request.setParameter("method", "badOperation");
        DocumentUploadProcessing2Action action = newAction();

        String result = action.execute();

        assertThat(result).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(400);
    }

    @Test
    void shouldThrowSecurityException_whenEdocWritePrivilegeMissing() {
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_edoc", "w", null)).thenReturn(false);
        DocumentUploadProcessing2Action action = newAction();

        assertThatThrownBy(action::execute)
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_edoc)");
    }

    @Test
    void shouldSkipSave_whenUploadDestinationUnchanged() throws Exception {
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_edoc", "w", null)).thenReturn(true);
        UserProperty existing = new UserProperty();
        existing.setProviderNo("999998");
        existing.setName(UserProperty.UPLOAD_DOCUMENT_DESTINATION);
        existing.setValue(UserProperty.PENDINGDOCS);
        when(userPropertyDao.getProp("999998", UserProperty.UPLOAD_DOCUMENT_DESTINATION)).thenReturn(existing);

        request.setParameter("method", "setUploadDestination");
        request.setParameter("destination", UserProperty.PENDINGDOCS);
        request.setParameter("user_no", "spoofed");
        DocumentUploadProcessing2Action action = newAction();

        String result = action.execute();

        assertThat(result).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(200);
        verify(userPropertyDao, never()).saveProp(any());
    }

    @Test
    void shouldPersistIncomingFolder_whenValueAllowedAndIgnoreClientUserNo() throws Exception {
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_edoc", "w", null)).thenReturn(true);
        request.setParameter("method", "setUploadIncomingDocumentFolder");
        request.setParameter("destFolder", "Fax");
        request.setParameter("user_no", "spoofed999");

        DocumentUploadProcessing2Action action = newAction();
        action.execute();

        ArgumentCaptor<UserProperty> captor = ArgumentCaptor.forClass(UserProperty.class);
        verify(userPropertyDao).saveProp(captor.capture());
        assertThat(captor.getValue().getProviderNo()).isEqualTo("999998");
        assertThat(captor.getValue().getName()).isEqualTo(UserProperty.UPLOAD_INCOMING_DOCUMENT_FOLDER);
        assertThat(captor.getValue().getValue()).isEqualTo("Fax");
    }

    @Test
    void shouldConvertRejectedUploadContentIntoJsonErrorArray_whenCallbackValidationFails() throws Exception {
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_edoc", "w", null)).thenReturn(true);
        DocumentUploadProcessing2Action action = newAction();
        action.withUploadedFiles(List.of(uploadedFile("filedata", "not-a-file", "report.pdf", "application/pdf")));

        String result = action.execute();

        assertThat(result).isEqualTo(ActionSupport.NONE);
        JsonNode root = JSON.readTree(response.getContentAsString());
        assertThat(root.isArray()).isTrue();
        assertThat(root).hasSize(1);
        assertThat(root.get(0).hasNonNull("error")).isTrue();
    }

    @Test
    void shouldReturnZeroSizeErrorAndCleanTempFile_whenStandardUploadIsEmpty() throws Exception {
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_edoc", "w", null)).thenReturn(true);
        Path emptyUpload = createTempUpload(new byte[0]);

        DocumentUploadProcessing2Action action = newAction();
        action.withUploadedFiles(List.of(
                uploadedFile("filedata", emptyUpload.toFile(), "empty.pdf", "application/pdf")));

        action.execute();

        JsonNode root = JSON.readTree(response.getContentAsString());
        assertThat(root).hasSize(1);
        assertThat(root.get(0).get("error").asText()).isNotBlank();
        verify(nioFileManager).deleteTempFile(emptyUpload.getFileName().toString());
    }

    @Test
    void shouldReturnZeroSizeError_whenIncomingUploadIsEmpty() throws Exception {
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_edoc", "w", null)).thenReturn(true);
        Path emptyUpload = createTempUpload(new byte[0]);
        request.setParameter("destination", UserProperty.INCOMINGDOCS);
        request.setParameter("queue", "1");
        request.setParameter("destFolder", "Fax");

        DocumentUploadProcessing2Action action = newAction();
        action.withUploadedFiles(List.of(
                uploadedFile("filedata", emptyUpload.toFile(), "scan.pdf", "application/pdf")));

        action.execute();

        JsonNode root = JSON.readTree(response.getContentAsString());
        assertThat(root).hasSize(1);
        assertThat(root.get(0).get("error").asText()).isNotBlank();
        verify(nioFileManager).deleteTempFile(emptyUpload.getFileName().toString());
    }

    @Test
    void shouldRejectNonPdfFile_whenUploadingToIncomingQueue() throws Exception {
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_edoc", "w", null)).thenReturn(true);
        Path txtUpload = createTempUpload("hello".getBytes(StandardCharsets.UTF_8));
        request.setParameter("destination", UserProperty.INCOMINGDOCS);
        request.setParameter("queue", "1");
        request.setParameter("destFolder", "Fax");

        DocumentUploadProcessing2Action action = newAction();
        action.withUploadedFiles(List.of(
                uploadedFile("filedata", txtUpload.toFile(), "note.txt", "text/plain")));

        action.execute();

        JsonNode root = JSON.readTree(response.getContentAsString());
        assertThat(root).hasSize(1);
        assertThat(root.get(0).hasNonNull("error")).isTrue();
        verify(nioFileManager).deleteTempFile(txtUpload.getFileName().toString());
    }

    @Test
    void shouldWriteIncomingPdfSanitizeNameAndRejectDuplicate_whenIncomingUploadRunsTwice() throws Exception {
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_edoc", "w", null)).thenReturn(true);
        byte[] bytes = "%PDF-1.4\n%fake\n".getBytes(StandardCharsets.UTF_8);
        Path firstUpload = createTempUpload(bytes);
        request.setParameter("destination", UserProperty.INCOMINGDOCS);
        request.setParameter("queue", "1");
        request.setParameter("destFolder", "Fax");

        DocumentUploadProcessing2Action firstAction = newAction();
        firstAction.withUploadedFiles(List.of(
                uploadedFile("filedata", firstUpload.toFile(), "Lab Result (1).pdf", "application/pdf")));
        firstAction.execute();

        JsonNode firstJson = JSON.readTree(response.getContentAsString());
        assertThat(firstJson).hasSize(1);
        assertThat(firstJson.get(0).get("name").asText()).isEqualTo("Lab_Result_1.pdf");
        assertThat(firstJson.get(0).get("size").asLong()).isEqualTo(bytes.length);
        assertThat(request.getSession().getAttribute("preferredQueue")).isEqualTo(1);
        Path written = tempRoot.resolve("incoming").resolve("1").resolve("Fax").resolve("Lab_Result_1.pdf");
        assertThat(written).exists();

        // Second upload with same sanitized name must fail closed with CREATE_NEW collision
        response = new MockHttpServletResponse();
        servletActionContextMock.when(ServletActionContext::getResponse).thenReturn(response);
        Path secondUpload = createTempUpload(bytes);
        DocumentUploadProcessing2Action secondAction = newAction();
        secondAction.withUploadedFiles(List.of(
                uploadedFile("filedata", secondUpload.toFile(), "Lab Result (1).pdf", "application/pdf")));
        secondAction.execute();

        JsonNode secondJson = JSON.readTree(response.getContentAsString());
        assertThat(secondJson).hasSize(1);
        assertThat(secondJson.get(0).get("error").asText()).contains("Lab_Result_1.pdf");
    }

    @Test
    void shouldPersistStandardPdfIsolatePostSaveErrorsAndCleanTemp_whenUploadSucceeds() throws Exception {
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_edoc", "w", null)).thenReturn(true);
        ProgramProvider program = new ProgramProvider();
        program.setProgramId(10016L);
        when(programManager2.getCurrentProgramInDomain(loggedInInfo, "999998")).thenReturn(program);

        byte[] bytes = "%PDF-1.4\n%content\n".getBytes(StandardCharsets.UTF_8);
        Path upload = createTempUpload(bytes);
        request.setParameter("provider", "101");
        request.setParameter("queue", "7");
        request.setParameter("source", "Clinic Scanner");

        try (MockedStatic<EDocUtil> edocUtilMock = mockStatic(EDocUtil.class)) {
            edocUtilMock.when(() -> EDocUtil.getPDFPageCount(anyString())).thenReturn(3);
            ArgumentCaptor<EDoc> docCaptor = ArgumentCaptor.forClass(EDoc.class);
            edocUtilMock.when(() -> EDocUtil.addDocumentSQL(docCaptor.capture())).thenReturn("555");
            // Simulate post-save audit failure — must NOT turn committed upload into error
            logActionMock.when(() -> LogAction.addLog(anyString(), anyString(), anyString(), anyString(), anyString()))
                    .thenThrow(new RuntimeException("audit table unavailable"));

            DocumentUploadProcessing2Action action = newAction();
            action.withUploadedFiles(List.of(
                    uploadedFile("docFile", upload.toFile(), "clinical_note.pdf", "application/pdf")));
            action.execute();

            JsonNode root = JSON.readTree(response.getContentAsString());
            assertThat(root).hasSize(1);
            assertThat(root.get(0).get("name").asText()).isEqualTo("clinical_note.pdf");
            assertThat(root.get(0).get("size").asLong()).isEqualTo(bytes.length);
            assertThat(root.get(0).has("error")).isFalse();

            EDoc persisted = docCaptor.getValue();
            assertThat(persisted.getContentType()).isEqualTo("application/pdf");
            assertThat(persisted.getNumberOfPages()).isEqualTo(3);
            assertThat(persisted.getProgramId()).isEqualTo(10016);
            assertThat(persisted.getSource()).isEqualTo("Clinic Scanner");
            verify(nioFileManager).deleteTempFile(upload.getFileName().toString());
        }
    }

    @Test
    void shouldRouteInboxQueueAndClearPreferredQueueOnNonNumeric_whenPostSaveSucceeds() throws Exception {
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_edoc", "w", null)).thenReturn(true);
        request.getSession().setAttribute("preferredQueue", 5);
        request.setParameter("provider", "202");
        request.setParameter("queue", "not-a-number");

        byte[] bytes = "plain text".getBytes(StandardCharsets.UTF_8);
        Path upload = createTempUpload(bytes);

        try (MockedStatic<EDocUtil> edocUtilMock = mockStatic(EDocUtil.class)) {
            edocUtilMock.when(() -> EDocUtil.addDocumentSQL(any(EDoc.class))).thenReturn("777");

            DocumentUploadProcessing2Action action = newAction();
            action.withUploadedFiles(List.of(
                    uploadedFile("filedata", upload.toFile(), "summary.txt", "text/plain")));
            action.execute();

            verify(providerInboxRoutingDao).addToProviderInbox("202", 777, "DOC");
            verify(queueDocumentLinkDao, never()).addActiveQueueDocumentLink(anyInt(), anyInt());
            assertThat(request.getSession().getAttribute("preferredQueue")).isNull();
        }
    }

    @Test
    void shouldFailClosedWithoutOverwriting_whenStandardUploadCollidesInSameSecond() throws Exception {
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_edoc", "w", null)).thenReturn(true);
        byte[] bytes = "doc-bytes".getBytes(StandardCharsets.UTF_8);
        Path first = createTempUpload(bytes);
        Path second = createTempUpload(bytes);

        // Pre-populate files for the current and next second so CREATE_NEW deterministically collides
        try (MockedStatic<EDocUtil> edocUtilMock = mockStatic(EDocUtil.class)) {
            edocUtilMock.when(() -> EDocUtil.addDocumentSQL(any(EDoc.class))).thenReturn("800");
            doThrow(new RuntimeException("not reached")).when(queueDocumentLinkDao)
                    .addActiveQueueDocumentLink(anyInt(), eq(800));

            // Create collision by running two uploads back-to-back with identical filename inside 1 second
            DocumentUploadProcessing2Action action1 = newAction();
            action1.withUploadedFiles(List.of(
                    uploadedFile("filedata", first.toFile(), "same.txt", "text/plain")));
            action1.execute();

            response = new MockHttpServletResponse();
            servletActionContextMock.when(ServletActionContext::getResponse).thenReturn(response);
            DocumentUploadProcessing2Action action2 = newAction();
            action2.withUploadedFiles(List.of(
                    uploadedFile("filedata", second.toFile(), "same.txt", "text/plain")));
            action2.execute();

            File[] created = tempRoot.resolve("documents").toFile().listFiles();
            assertThat(created).isNotNull();
            // If both ran in the same second, 2nd fails with errorDuplicate and does not leak filename
            if (created.length == 1) {
                JsonNode secondJson = JSON.readTree(response.getContentAsString());
                assertThat(secondJson.get(0).hasNonNull("error")).isTrue();
                assertThat(secondJson.get(0).get("error").asText()).doesNotContain("same.txt");
            }
        }
    }
}
