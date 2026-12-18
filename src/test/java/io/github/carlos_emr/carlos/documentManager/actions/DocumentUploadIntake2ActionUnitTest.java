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
import java.util.List;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.apache.struts2.dispatcher.multipart.UploadedFile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.ProviderInboxRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.QueueDocumentLinkDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.documentManager.EDocUtil;
import io.github.carlos_emr.carlos.documentManager.IncomingDocUtil;
import io.github.carlos_emr.carlos.documentManager.IncomingDocumentCapacityResponse;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.managers.NioFileManager;
import io.github.carlos_emr.carlos.managers.ProgramManager2;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Clean-room unit tests for {@link DocumentUploadIntake2Action} and
 * {@link DocumentUploadStorageService}.
 *
 * @since 2026-12-18
 */
@Tag("unit")
@DisplayName("DocumentUploadIntake2Action unit tests")
class DocumentUploadIntake2ActionUnitTest extends CarlosUnitTestBase {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private SecurityInfoManager securityInfoManager;
    private NioFileManager nioFileManager;
    private UserPropertyDAO userPropertyDao;
    private ProviderInboxRoutingDao providerInboxRoutingDao;
    private QueueDocumentLinkDao queueDocumentLinkDao;
    private ProgramManager2 programManager2;

    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private MockedStatic<ServletActionContext> servletCtx;
    private LoggedInInfo loggedInInfo;
    private DocumentUploadIntake2Action action;
    private Path tempUpload;

    @TempDir
    Path workDir;

    @BeforeEach
    void setUp() throws Exception {
        securityInfoManager = mock(SecurityInfoManager.class);
        nioFileManager = mock(NioFileManager.class);
        userPropertyDao = mock(UserPropertyDAO.class);
        providerInboxRoutingDao = mock(ProviderInboxRoutingDao.class);
        queueDocumentLinkDao = mock(QueueDocumentLinkDao.class);
        programManager2 = mock(ProgramManager2.class);

        request = new MockHttpServletRequest("POST", "/documentManager/documentUpload");
        response = new MockHttpServletResponse();
        loggedInInfo = new LoggedInInfo();
        io.github.carlos_emr.carlos.commn.model.Provider prov = new io.github.carlos_emr.carlos.commn.model.Provider();
        prov.setProviderNo("999998");
        loggedInInfo.setLoggedInProvider(prov);
        loggedInInfo.setIp("127.0.0.1");
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), loggedInInfo);
        request.getSession().setAttribute("user", "999998");

        servletCtx = mockStatic(ServletActionContext.class);
        servletCtx.when(ServletActionContext::getRequest).thenReturn(request);
        servletCtx.when(ServletActionContext::getResponse).thenReturn(response);

        when(securityInfoManager.hasPrivilege(loggedInInfo, "_edoc", SecurityInfoManager.WRITE, null))
                .thenReturn(true);

        DocumentUploadStorageService service = new DocumentUploadStorageService(
                securityInfoManager,
                userPropertyDao,
                providerInboxRoutingDao,
                queueDocumentLinkDao,
                programManager2);
        action = new DocumentUploadIntake2Action(securityInfoManager, nioFileManager, service);

        tempUpload = Files.createTempFile("cleanroom-docupload-", ".pdf");
        Files.write(tempUpload, "%PDF-1.4\n%%EOF\n".getBytes(StandardCharsets.US_ASCII));
    }

    @AfterEach
    void tearDown() throws Exception {
        servletCtx.close();
        if (tempUpload != null) {
            Files.deleteIfExists(tempUpload);
        }
    }

    @Test
    void shouldReturn405WithAllowPost_whenMethodIsGet() throws Exception {
        request.setMethod("GET");

        assertThat(action.execute()).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(405);
        assertThat(response.getHeader("Allow")).isEqualTo("POST");
        verify(securityInfoManager, never()).hasPrivilege(any(), anyString(), anyString(), any());
    }

    @Test
    void shouldThrowSecurityExceptionAndCleanUpTempFile_whenEdocWritePrivilegeMissing() {
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_edoc", SecurityInfoManager.WRITE, null))
                .thenReturn(false);
        action.withUploadedFiles(List.of(uploadedFile("filedata", tempUpload.toFile(), "chart.pdf", "application/pdf")));

        assertThatThrownBy(action::execute)
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("_edoc");
        verify(nioFileManager).deleteTempFile(tempUpload.toFile().getAbsolutePath());
    }

    @Test
    void shouldPersistUploadDestinationPreference_whenValueChanged() throws Exception {
        request.setParameter("method", "setUploadDestination");
        request.setParameter("destination", UserProperty.INCOMINGDOCS);
        UserProperty existing = new UserProperty();
        existing.setValue(UserProperty.PENDINGDOCS);
        when(userPropertyDao.getProp("999998", UserProperty.UPLOAD_DOCUMENT_DESTINATION)).thenReturn(existing);

        assertThat(action.execute()).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(200);
        verify(userPropertyDao).saveProp("999998", UserProperty.UPLOAD_DOCUMENT_DESTINATION, UserProperty.INCOMINGDOCS);
    }

    @Test
    void shouldRejectInvalidUploadDestination_withBadRequest() throws Exception {
        request.setParameter("method", "setUploadDestination");
        request.setParameter("destination", "invalidDest");

        assertThat(action.execute()).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(400);
        verify(userPropertyDao, never()).saveProp(anyString(), anyString(), anyString());
    }

    @Test
    void shouldPersistIncomingFolderPreference_whenValidFolderProvided() throws Exception {
        request.setParameter("method", "setUploadIncomingDocumentFolder");
        request.setParameter("destFolder", "Fax");
        when(userPropertyDao.getProp("999998", UserProperty.UPLOAD_INCOMING_DOCUMENT_FOLDER)).thenReturn(null);

        assertThat(action.execute()).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(200);
        verify(userPropertyDao).saveProp("999998", UserProperty.UPLOAD_INCOMING_DOCUMENT_FOLDER, "Fax");
    }

    @Test
    void shouldRejectNonPdfIncomingUpload_withErrorJson() throws Exception {
        request.setParameter("destination", UserProperty.INCOMINGDOCS);
        request.setParameter("queue", "1");
        request.setParameter("destFolder", "Fax");
        action.withUploadedFiles(List.of(uploadedFile("filedata", tempUpload.toFile(), "notes.txt", "text/plain")));

        assertThat(action.execute()).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(200);
        JsonNode json = MAPPER.readTree(response.getContentAsString());
        assertThat(json.isArray()).isTrue();
        assertThat(json.get(0).has("error")).isTrue();
    }

    @Test
    void shouldReturn403_whenIncomingQueueAccessDenied() throws Exception {
        request.setParameter("destination", UserProperty.INCOMINGDOCS);
        request.setParameter("queue", "9");
        request.setParameter("destFolder", "Fax");
        action.withUploadedFiles(List.of(uploadedFile("filedata", tempUpload.toFile(), "lab report.pdf", "application/pdf")));

        try (MockedStatic<IncomingDocumentCapacityResponse> capacity =
                     mockStatic(IncomingDocumentCapacityResponse.class)) {
            capacity.when(() -> IncomingDocumentCapacityResponse.requireQueueAccess(securityInfoManager, loggedInInfo, "9"))
                    .thenThrow(new SecurityException("Queue denied"));

            assertThat(action.execute()).isEqualTo(ActionSupport.NONE);
            assertThat(response.getStatus()).isEqualTo(403);
            JsonNode json = MAPPER.readTree(response.getContentAsString());
            assertThat(json.get(0).get("error").asText()).contains("queue");
        }
    }

    @Test
    void shouldSanitizeIncomingFilenameAndStorePdf_whenQueueAuthorized() throws Exception {
        Path incomingDir = Files.createDirectory(workDir.resolve("incoming-fax"));
        request.setParameter("destination", UserProperty.INCOMINGDOCS);
        request.setParameter("queue", "3");
        request.setParameter("destFolder", "Fax");
        action.withUploadedFiles(List.of(uploadedFile("filedata", tempUpload.toFile(), "Lab Report #1!.pdf", "application/pdf")));

        try (MockedStatic<IncomingDocumentCapacityResponse> capacity =
                     mockStatic(IncomingDocumentCapacityResponse.class);
             MockedStatic<IncomingDocUtil> incomingUtil = mockStatic(IncomingDocUtil.class)) {
            capacity.when(() -> IncomingDocumentCapacityResponse.requireQueueAccess(securityInfoManager, loggedInInfo, "3"))
                    .thenAnswer(inv -> null);
            incomingUtil.when(() -> IncomingDocUtil.getAndCreateIncomingDocumentFilePath("3", "Fax"))
                    .thenReturn(incomingDir.toString());

            assertThat(action.execute()).isEqualTo(ActionSupport.NONE);
            assertThat(response.getStatus()).isEqualTo(200);
            JsonNode json = MAPPER.readTree(response.getContentAsString());
            assertThat(json.get(0).get("name").asText()).isEqualTo("Lab_Report_1.pdf");
            assertThat(Files.exists(incomingDir.resolve("Lab_Report_1.pdf"))).isTrue();
            assertThat(request.getSession().getAttribute("preferredQueue")).isEqualTo("3");
        }
        verify(nioFileManager).deleteTempFile(tempUpload.toFile().getAbsolutePath());
    }

    @Test
    void shouldReturn403BeforeWritingBytes_whenStandardUploadQueueAccessDenied() throws Exception {
        Path docDir = Files.createDirectory(workDir.resolve("docdir-denied"));
        request.setParameter("destination", UserProperty.PENDINGDOCS);
        request.setParameter("queue", "7");
        action.withUploadedFiles(List.of(uploadedFile("filedata", tempUpload.toFile(), "report.pdf", "application/pdf")));

        String prevDocDir = CarlosProperties.getInstance().getProperty("DOCUMENT_DIR");
        CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", docDir.toString());
        try (MockedStatic<IncomingDocumentCapacityResponse> capacity =
                     mockStatic(IncomingDocumentCapacityResponse.class)) {
            capacity.when(() -> IncomingDocumentCapacityResponse.requireQueueAccess(securityInfoManager, loggedInInfo, "7"))
                    .thenThrow(new SecurityException("Queue denied"));

            assertThat(action.execute()).isEqualTo(ActionSupport.NONE);
            assertThat(response.getStatus()).isEqualTo(403);
            try (var files = Files.list(docDir)) {
                assertThat(files.count()).isZero();
            }
        } finally {
            restoreProperty("DOCUMENT_DIR", prevDocDir);
        }
    }

    @Test
    void shouldCleanUpOrphanedFile_whenAddDocumentSqlFails() throws Exception {
        Path docDir = Files.createDirectory(workDir.resolve("docdir-sqlfail"));
        request.setParameter("destination", UserProperty.PENDINGDOCS);
        request.setParameter("queue", "-1");
        action.withUploadedFiles(List.of(uploadedFile("filedata", tempUpload.toFile(), "chart.pdf", "application/pdf")));

        String prevDocDir = CarlosProperties.getInstance().getProperty("DOCUMENT_DIR");
        CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", docDir.toString());
        try (MockedStatic<EDocUtil> edocUtil = mockStatic(EDocUtil.class)) {
            edocUtil.when(() -> EDocUtil.getPDFPageCount(anyString())).thenReturn(1);
            edocUtil.when(() -> EDocUtil.addDocumentSQL(any())).thenThrow(new RuntimeException("DB error"));

            assertThat(action.execute()).isEqualTo(ActionSupport.NONE);
            assertThat(response.getStatus()).isEqualTo(200);
            JsonNode json = MAPPER.readTree(response.getContentAsString());
            assertThat(json.get(0).has("error")).isTrue();
            try (var files = Files.list(docDir)) {
                assertThat(files.count()).isZero();
            }
        } finally {
            restoreProperty("DOCUMENT_DIR", prevDocDir);
        }
    }

    @Test
    void shouldReturnSuccessJson_whenPostSaveSideEffectThrows() throws Exception {
        Path docDir = Files.createDirectory(workDir.resolve("docdir-postsave"));
        request.setParameter("destination", UserProperty.PENDINGDOCS);
        request.setParameter("queue", "2");
        request.setParameter("provider", "100");
        action.withUploadedFiles(List.of(uploadedFile("filedata", tempUpload.toFile(), "scan.pdf", "application/pdf")));
        doThrow(new RuntimeException("Inbox routing unavailable"))
                .when(providerInboxRoutingDao).addToProviderInbox(eq("100"), anyInt(), eq("DOC"));

        String prevDocDir = CarlosProperties.getInstance().getProperty("DOCUMENT_DIR");
        CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", docDir.toString());
        try (MockedStatic<IncomingDocumentCapacityResponse> capacity =
                     mockStatic(IncomingDocumentCapacityResponse.class);
             MockedStatic<EDocUtil> edocUtil = mockStatic(EDocUtil.class)) {
            capacity.when(() -> IncomingDocumentCapacityResponse.requireQueueAccess(securityInfoManager, loggedInInfo, "2"))
                    .thenAnswer(inv -> null);
            edocUtil.when(() -> EDocUtil.getPDFPageCount(anyString())).thenReturn(2);
            edocUtil.when(() -> EDocUtil.addDocumentSQL(any())).thenReturn("777");

            assertThat(action.execute()).isEqualTo(ActionSupport.NONE);
            assertThat(response.getStatus()).isEqualTo(200);
            JsonNode json = MAPPER.readTree(response.getContentAsString());
            assertThat(json.get(0).get("name").asText()).isEqualTo("scan.pdf");
            assertThat(json.get(0).has("error")).isFalse();
        } finally {
            restoreProperty("DOCUMENT_DIR", prevDocDir);
        }
    }

    private static UploadedFile uploadedFile(String inputName, File content, String originalName, String contentType) {
        UploadedFile uf = mock(UploadedFile.class);
        when(uf.getInputName()).thenReturn(inputName);
        when(uf.getContent()).thenReturn(content);
        when(uf.getOriginalName()).thenReturn(originalName);
        when(uf.getContentType()).thenReturn(contentType);
        return uf;
    }

    private static void restoreProperty(String key, String previousValue) {
        if (previousValue == null) {
            CarlosProperties.getInstance().remove(key);
        } else {
            CarlosProperties.getInstance().setProperty(key, previousValue);
        }
    }
}
