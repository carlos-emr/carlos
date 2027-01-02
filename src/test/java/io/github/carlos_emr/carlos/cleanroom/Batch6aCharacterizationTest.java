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
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.cleanroom;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.app.mvc.PageRoutes;
import io.github.carlos_emr.carlos.commn.dao.CtlDocumentDao;
import io.github.carlos_emr.carlos.commn.dao.DocumentDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderInboxRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.QueueDao;
import io.github.carlos_emr.carlos.commn.dao.QueueDocumentLinkDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.Document;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.managers.NioFileManager;
import io.github.carlos_emr.carlos.managers.ProgramManager2;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.web.server.ResponseStatusException;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/**
 * Pure black-box characterization tests for Track 1 Batch 6a external contracts:
 * {@code documentManager/ViewDocumentUploader}, {@code documentManager/documentUpload},
 * {@code documentManager/SplitDocumentPages}, {@code documentManager/RotateDocument},
 * {@code documentManager/RemoveFirstDocumentPage}, and {@code oscarMDS/ViewSplit}.
 *
 * @since 2026-12-19
 */
@Tag("unit")
@Tag("cleanroom")
@DisplayName("Batch 6a document upload and split characterization")
class Batch6aCharacterizationTest extends CarlosUnitTestBase {

    private static final String VIEW_UPLOADER_ACTION = "documentManager/ViewDocumentUploader";
    private static final String UPLOAD_ACTION = "documentManager/documentUpload";
    private static final String SAVE_DESTINATION = "documentManager/SaveUploadDestination";
    private static final String SAVE_FOLDER = "documentManager/SaveUploadIncomingFolder";
    private static final String SPLIT_PAGES_ACTION = "documentManager/SplitDocumentPages";
    private static final String ROTATE_ACTION = "documentManager/RotateDocument";
    private static final String REMOVE_FIRST_PAGE_ACTION = "documentManager/RemoveFirstDocumentPage";
    private static final String VIEW_SPLIT_ACTION = "oscarMDS/ViewSplit";
    private static final ObjectMapper JSON = new ObjectMapper();

    private SecurityInfoManager securityInfoManager;
    private DocumentDao documentDao;
    private UserPropertyDAO userPropertyDao;
    private CtlDocumentDao ctlDocumentDao;
    private PatientLabRoutingDao patientLabRoutingDao;
    private QueueDocumentLinkDao queueDocumentLinkDao;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private LoggedInInfo loggedInInfo;

    @BeforeEach
    void setUp() {
        securityInfoManager = mock(SecurityInfoManager.class);
        documentDao = mock(DocumentDao.class);
        userPropertyDao = mock(UserPropertyDAO.class);
        ctlDocumentDao = mock(CtlDocumentDao.class);
        patientLabRoutingDao = mock(PatientLabRoutingDao.class);
        queueDocumentLinkDao = mock(QueueDocumentLinkDao.class);

        registerMock(SecurityInfoManager.class, securityInfoManager);
        registerMock(DocumentDao.class, documentDao);
        registerMock(UserPropertyDAO.class, userPropertyDao);
        registerMock(CtlDocumentDao.class, ctlDocumentDao);
        registerMock(PatientLabRoutingDao.class, patientLabRoutingDao);
        registerMock(QueueDocumentLinkDao.class, queueDocumentLinkDao);
        registerMock(ProviderInboxRoutingDao.class, mock(ProviderInboxRoutingDao.class));
        registerMock(ProviderLabRoutingDao.class, mock(ProviderLabRoutingDao.class));
        registerMock(QueueDao.class, mock(QueueDao.class));
        registerMock(NioFileManager.class, mock(NioFileManager.class));
        registerMock(ProgramManager2.class, mock(ProgramManager2.class));
        registerMock(PlatformTransactionManager.class, mock(PlatformTransactionManager.class));

        request = new MockHttpServletRequest();
        request.setContextPath("/carlos");
        response = new MockHttpServletResponse();

        loggedInInfo = mock(LoggedInInfo.class);
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn("999998");
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), loggedInInfo);
        request.getSession().setAttribute("user", "999998");
    }

    private String answer(String address) throws Exception {
        return PageRequests.answer(PageRoutes.of("/"+address).newController(), PageRoutes.of("/"+address).handler(), securityInfoManager, request, response);
    }

    @Test
    void shouldDeclareExternalRoutes_forDocuments() {
        assertThat(PageRoutes.has("/" + VIEW_UPLOADER_ACTION)).isTrue();
        assertThat(PageRoutes.has("/" + UPLOAD_ACTION)).isTrue();
        assertThat(PageRoutes.has("/" + SAVE_DESTINATION)).isTrue();
        assertThat(PageRoutes.has("/" + SAVE_FOLDER)).isTrue();
        assertThat(PageRoutes.has("/" + SPLIT_PAGES_ACTION)).isTrue();
        assertThat(PageRoutes.has("/" + ROTATE_ACTION)).isTrue();
        assertThat(PageRoutes.has("/" + REMOVE_FIRST_PAGE_ACTION)).isTrue();
        assertThat(PageRoutes.has("/" + VIEW_SPLIT_ACTION)).isTrue();
    }

    @Test
    void shouldEnforceEdocWritePrivilege_onViewDocumentUploader() throws Exception {
        request.setMethod("GET");
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_edoc", "w", null)).thenReturn(false);
        assertThatThrownBy(() -> answer(VIEW_UPLOADER_ACTION)).isInstanceOf(SecurityException.class);
    }

    @Test
    void shouldReturn405WithAllowPost_whenUploadCalledWithGet() throws Exception {
        request.setMethod("GET");
        answer(UPLOAD_ACTION);

        assertThat(response.getStatus()).isEqualTo(405);
        assertThat(response.getHeader("Allow")).isEqualTo("POST");
        verifyNoInteractions(securityInfoManager);
    }

    @Test
    void shouldThrowSecurityException_whenUploadPostLacksEdocWritePrivilege() throws Exception {
        request.setMethod("POST");
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_edoc", "w", null)).thenReturn(false);
        assertThatThrownBy(() -> answer(UPLOAD_ACTION)).isInstanceOf(SecurityException.class);
        verifyNoInteractions(userPropertyDao);
    }

    @Test
    void shouldReturn400_whenUploadDestinationOutsideAllowlist() throws Exception {
        request.setMethod("POST");
        request.setParameter("destination", "arbitraryDir");
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_edoc", "w", null)).thenReturn(true);

        assertThatThrownBy(() -> answer(SAVE_DESTINATION)).isInstanceOfSatisfying(ResponseStatusException.class,
                refused -> assertThat(refused.getStatusCode().value()).isEqualTo(400));
        verifyNoInteractions(userPropertyDao);
    }

    @Test
    void shouldIgnoreClientUserNo_whenSavingUploadDestination() throws Exception {
        request.setMethod("POST");
        request.setParameter("destination", UserProperty.INCOMINGDOCS);
        request.setParameter("user_no", "attacker999");
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_edoc", "w", null)).thenReturn(true);

        when(userPropertyDao.lockProviderPreferences("999998")).thenReturn(true);

        List<String[]> savedProps = new ArrayList<>();
        doAnswer(inv -> {
            UserProperty prop = inv.getArgument(0);
            savedProps.add(new String[] {prop.getProviderNo(), prop.getName(), prop.getValue()});
            return null;
        }).when(userPropertyDao).saveProp(any(UserProperty.class));
        doAnswer(inv -> {
            savedProps.add(new String[] {inv.getArgument(0), inv.getArgument(1), inv.getArgument(2)});
            return null;
        }).when(userPropertyDao).saveProp(anyString(), anyString(), anyString());

        answer(SAVE_DESTINATION);

        assertThat(savedProps).hasSize(1);
        assertThat(savedProps.get(0)[0]).isEqualTo("999998");
        assertThat(savedProps.get(0)[1]).isEqualTo(UserProperty.UPLOAD_DOCUMENT_DESTINATION);
        assertThat(savedProps.get(0)[2]).isEqualTo(UserProperty.INCOMINGDOCS);
    }

    @Test
    void shouldReturn400_whenIncomingFolderOutsideAllowlist() throws Exception {
        request.setMethod("POST");
        request.setParameter("destFolder", "../etc");
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_edoc", "w", null)).thenReturn(true);

        assertThatThrownBy(() -> answer(SAVE_FOLDER)).isInstanceOfSatisfying(ResponseStatusException.class,
                refused -> assertThat(refused.getStatusCode().value()).isEqualTo(400));
        verifyNoInteractions(userPropertyDao);
    }

    @Test
    void shouldIgnoreClientUserNo_whenSavingIncomingFolder() throws Exception {
        request.setMethod("POST");
        request.setParameter("destFolder", "Fax");
        request.setParameter("user_no", "attacker999");
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_edoc", "w", null)).thenReturn(true);

        when(userPropertyDao.lockProviderPreferences("999998")).thenReturn(true);

        List<String[]> savedProps = new ArrayList<>();
        doAnswer(inv -> {
            UserProperty prop = inv.getArgument(0);
            savedProps.add(new String[] {prop.getProviderNo(), prop.getName(), prop.getValue()});
            return null;
        }).when(userPropertyDao).saveProp(any(UserProperty.class));
        doAnswer(inv -> {
            savedProps.add(new String[] {inv.getArgument(0), inv.getArgument(1), inv.getArgument(2)});
            return null;
        }).when(userPropertyDao).saveProp(anyString(), anyString(), anyString());

        answer(SAVE_FOLDER);

        assertThat(savedProps).hasSize(1);
        assertThat(savedProps.get(0)[0]).isEqualTo("999998");
        assertThat(savedProps.get(0)[1]).isEqualTo(UserProperty.UPLOAD_INCOMING_DOCUMENT_FOLDER);
        assertThat(savedProps.get(0)[2]).isEqualTo("Fax");
    }

    @Test
    void shouldReturnSingleElementJsonErrorArray_whenUploadFileMissing() throws Exception {
        request.setMethod("POST");
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_edoc", "w", null)).thenReturn(true);
        answer(UPLOAD_ACTION);

        assertThat(response.getContentType()).startsWith("application/json");
        JsonNode root = JSON.readTree(response.getContentAsString());
        assertThat(root.isArray()).isTrue();
        assertThat(root).hasSize(1);
        assertThat(root.get(0).hasNonNull("error")).isTrue();
    }

    @Test
    void shouldReturn405_whenSplitCalledWithGet() throws Exception {
        for (String action : List.of(SPLIT_PAGES_ACTION, ROTATE_ACTION, REMOVE_FIRST_PAGE_ACTION)) {
            request.setMethod("GET");
            response = new MockHttpServletResponse();
            String result = answer(action);

            assertThat(result).isNull();
            assertThat(response.getStatus()).isEqualTo(405);
            assertThat(response.getHeader("Allow")).isEqualTo("POST");
            // The page refuses the method for the handler, so there is no JSON; the splitter only ever posts.
            assertThat(response.getContentAsString()).isEmpty();
        }
        verifyNoInteractions(securityInfoManager);
    }

    @Test
    void shouldReturn400Json_whenRotateCalledWithUnknownDegrees() throws Exception {
        request.setMethod("POST");
        request.setParameter("degrees", "45");
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_edoc", "w", null)).thenReturn(true);
        String result = answer(ROTATE_ACTION);

        assertThat(result).isNull();
        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
        JsonNode body = JSON.readTree(response.getContentAsString());
        assertThat(body.get("success").asBoolean()).isFalse();
        assertThat(body.get("accepted").asBoolean()).isFalse();
        assertThat(body.path("error").asText()).isNotBlank();
    }

    @Test
    void shouldReturn400Json_whenRotateCalledWithDuplicateDegrees() throws Exception {
        request.setMethod("POST");
        request.addParameter("degrees", "90");
        request.addParameter("degrees", "180");
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_edoc", "w", null)).thenReturn(true);
        String result = answer(ROTATE_ACTION);

        assertThat(result).isNull();
        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
        JsonNode body = JSON.readTree(response.getContentAsString());
        assertThat(body.get("success").asBoolean()).isFalse();
        assertThat(body.get("accepted").asBoolean()).isFalse();
        assertThat(body.path("error").asText()).isNotBlank();
    }

    @Test
    void shouldReturn403Json_whenSplitLacksEdocWritePrivilege() throws Exception {
        request.setMethod("POST");
        request.setParameter("document", "42");
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_edoc", "w", null)).thenReturn(false);
        String result = answer(SPLIT_PAGES_ACTION);

        assertThat(result).isNull();
        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
        JsonNode body = JSON.readTree(response.getContentAsString());
        assertThat(body.get("success").asBoolean()).isFalse();
        assertThat(body.get("accepted").asBoolean()).isFalse();
    }

    @Test
    void shouldReturn409SourceChangedJson_whenSplitSourceRevisionMissing() throws Exception {
        request.setMethod("POST");
        request.setParameter("document", "42");
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_edoc", "w", null)).thenReturn(true);
        String result = answer(SPLIT_PAGES_ACTION);

        assertThat(result).isNull();
        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
        JsonNode body = JSON.readTree(response.getContentAsString());
        assertThat(body.get("success").asBoolean()).isFalse();
        assertThat(body.get("accepted").asBoolean()).isFalse();
        assertThat(body.get("retryable").asBoolean()).isFalse();
        assertThat(body.get("sourceChanged").asBoolean()).isTrue();
    }

    @Test
    void shouldReturn400Json_whenRotateCalledWithoutDegrees() throws Exception {
        request.setMethod("POST");
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_edoc", "w", null)).thenReturn(true);
        String result = answer(ROTATE_ACTION);

        assertThat(result).isNull();
        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
        JsonNode body = JSON.readTree(response.getContentAsString());
        assertThat(body.get("success").asBoolean()).isFalse();
        assertThat(body.get("accepted").asBoolean()).isFalse();
        assertThat(body.path("error").asText()).isNotBlank();
    }

    @Test
    void shouldReturn403Json_whenRotateOrRemoveFirstPageLacksEdocWritePrivilege() throws Exception {
        for (String action : List.of(ROTATE_ACTION, REMOVE_FIRST_PAGE_ACTION)) {
            setUp();
            when(securityInfoManager.hasPrivilege(loggedInInfo, "_edoc", "w", null)).thenReturn(false);
            request.setMethod("POST");
            request.setParameter("document", "42");
            if (ROTATE_ACTION.equals(action)) {
                request.setParameter("degrees", "90");
            }
            String result = answer(action);

            assertThat(result).isNull();
            assertThat(response.getStatus()).isEqualTo(403);
            assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
            JsonNode body = JSON.readTree(response.getContentAsString());
            assertThat(body.get("success").asBoolean()).isFalse();
            assertThat(body.get("accepted").asBoolean()).isFalse();
        }
    }

    @Test
    void shouldReturn409SourceChangedJson_whenRotateOrRemoveFirstPageSourceRevisionMissing() throws Exception {
        for (String action : List.of(ROTATE_ACTION, REMOVE_FIRST_PAGE_ACTION)) {
            setUp();
            when(securityInfoManager.hasPrivilege(loggedInInfo, "_edoc", "w", null)).thenReturn(true);
            request.setMethod("POST");
            request.setParameter("document", "42");
            if (ROTATE_ACTION.equals(action)) {
                request.setParameter("degrees", "90");
            }
            String result = answer(action);

            assertThat(result).isNull();
            assertThat(response.getStatus()).isEqualTo(409);
            assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
            JsonNode body = JSON.readTree(response.getContentAsString());
            assertThat(body.get("success").asBoolean()).isFalse();
            assertThat(body.get("accepted").asBoolean()).isFalse();
            assertThat(body.get("retryable").asBoolean()).isFalse();
            assertThat(body.get("sourceChanged").asBoolean()).isTrue();
        }
    }

    @Test
    void shouldEnforceLabPrivilegeAndPositiveDocument_onViewSplitGate() throws Exception {
        request.setParameter("document", "42");
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_lab", "r", null)).thenReturn(false);

        assertThatThrownBy(() -> answer(VIEW_SPLIT_ACTION)).isInstanceOf(SecurityException.class);

        when(securityInfoManager.hasPrivilege(loggedInInfo, "_lab", "r", null)).thenReturn(true);
        request.setParameter("document", "0");
        assertThatThrownBy(() -> answer(VIEW_SPLIT_ACTION)).isInstanceOfSatisfying(ResponseStatusException.class,
                refusal -> assertThat(refusal.getStatusCode().value()).isEqualTo(400));
        assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");

        request.setParameter("document", "42");
        response = new MockHttpServletResponse();
        when(securityInfoManager.hasPrivilege(eq(loggedInInfo), eq("_edoc"), eq("r"), isNull())).thenReturn(true);
        Document activeDoc = new Document();
        activeDoc.setStatus('A');
        when(documentDao.find(42)).thenReturn(activeDoc);
        when(ctlDocumentDao.findByDocumentNoAndModule(42, "demographic")).thenReturn(List.of());
        when(patientLabRoutingDao.findDocByDemographic(42)).thenReturn(List.of());
        when(queueDocumentLinkDao.getQueueFromDocument(42)).thenReturn(List.of());

        assertThat(answer(VIEW_SPLIT_ACTION)).isEqualTo("oscarMDS/Split");
        assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
    }

}
