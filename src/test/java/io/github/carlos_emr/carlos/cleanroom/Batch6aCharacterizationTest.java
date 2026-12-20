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
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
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
import io.github.carlos_emr.carlos.mds.gate.ViewSplit2Action;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.util.ArrayList;
import java.util.List;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.apache.struts2.action.Action;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.transaction.PlatformTransactionManager;

/**
 * Pure black-box characterization tests for Track 1 Batch 6a external contracts:
 * {@code documentManager/ViewDocumentUploader}, {@code documentManager/documentUpload},
 * {@code documentManager/SplitDocument}, and {@code oscarMDS/ViewSplit}.
 *
 * @since 2026-12-19
 */
@Tag("unit")
@Tag("cleanroom")
@DisplayName("Batch 6a document upload and split characterization")
class Batch6aCharacterizationTest extends CarlosUnitTestBase {

    private static final String STRUTS_DOCUMENT_XML = "struts-document.xml";
    private static final String VIEW_UPLOADER_ACTION = "documentManager/ViewDocumentUploader";
    private static final String UPLOAD_ACTION = "documentManager/documentUpload";
    private static final String SPLIT_ACTION = "documentManager/SplitDocument";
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
    private MockedStatic<ServletActionContext> servletActionContextMock;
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

        servletActionContextMock = mockStatic(ServletActionContext.class);
        servletActionContextMock.when(ServletActionContext::getRequest).thenReturn(request);
        servletActionContextMock.when(ServletActionContext::getResponse).thenReturn(response);
    }

    @AfterEach
    void tearDown() {
        if (servletActionContextMock != null) {
            servletActionContextMock.close();
        }
    }

    @Test
    void shouldDeclareExternalRoutes_inStrutsDocumentXml() throws Exception {
        assertThat(StrutsActionDispatchTestHarness.resolveActionClass(STRUTS_DOCUMENT_XML, VIEW_UPLOADER_ACTION))
                .isPresent();
        assertThat(StrutsActionDispatchTestHarness.resolveActionClass(STRUTS_DOCUMENT_XML, UPLOAD_ACTION))
                .isPresent();
        assertThat(StrutsActionDispatchTestHarness.resolveActionClass(STRUTS_DOCUMENT_XML, SPLIT_ACTION))
                .isPresent();
        assertThat(StrutsActionDispatchTestHarness.resolveActionClass(STRUTS_DOCUMENT_XML, VIEW_SPLIT_ACTION))
                .isPresent();
    }

    @Test
    void shouldEnforceEdocWritePrivilege_onViewDocumentUploader() throws Exception {
        request.setMethod("GET");
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_edoc", "w", null)).thenReturn(false);
        Action action = instantiateMappedAction(VIEW_UPLOADER_ACTION);

        assertThatThrownBy(action::execute).isInstanceOf(SecurityException.class);
    }

    @Test
    void shouldReturn405WithAllowPost_whenUploadCalledWithGet() throws Exception {
        request.setMethod("GET");
        Action action = instantiateMappedAction(UPLOAD_ACTION);

        String result = action.execute();

        assertThat(result).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(405);
        assertThat(response.getHeader("Allow")).isEqualTo("POST");
        verifyNoInteractions(securityInfoManager);
    }

    @Test
    void shouldThrowSecurityException_whenUploadPostLacksEdocWritePrivilege() throws Exception {
        request.setMethod("POST");
        request.setParameter("method", "unknownUploadOperation");
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_edoc", "w", null)).thenReturn(false);
        Action action = instantiateMappedAction(UPLOAD_ACTION);

        assertThatThrownBy(action::execute).isInstanceOf(SecurityException.class);
        verifyNoInteractions(userPropertyDao);
    }

    @Test
    void shouldReturn400_whenUploadCalledWithUnknownMethod() throws Exception {
        request.setMethod("POST");
        request.setParameter("method", "unknownUploadOperation");
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_edoc", "w", null)).thenReturn(true);
        Action action = instantiateMappedAction(UPLOAD_ACTION);

        String result = action.execute();

        assertThat(result).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(400);
    }

    @Test
    void shouldReturn400_whenUploadDestinationOutsideAllowlist() throws Exception {
        request.setMethod("POST");
        request.setParameter("method", "setUploadDestination");
        request.setParameter("destination", "arbitraryDir");
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_edoc", "w", null)).thenReturn(true);
        Action action = instantiateMappedAction(UPLOAD_ACTION);

        String result = action.execute();

        assertThat(result).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(400);
        verifyNoInteractions(userPropertyDao);
    }

    @Test
    void shouldIgnoreClientUserNo_whenSavingUploadDestination() throws Exception {
        request.setMethod("POST");
        request.setParameter("method", "setUploadDestination");
        request.setParameter("destination", UserProperty.INCOMINGDOCS);
        request.setParameter("user_no", "attacker999");
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_edoc", "w", null)).thenReturn(true);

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

        Action action = instantiateMappedAction(UPLOAD_ACTION);

        action.execute();

        assertThat(savedProps).hasSize(1);
        assertThat(savedProps.get(0)[0]).isEqualTo("999998");
        assertThat(savedProps.get(0)[1]).isEqualTo(UserProperty.UPLOAD_DOCUMENT_DESTINATION);
        assertThat(savedProps.get(0)[2]).isEqualTo(UserProperty.INCOMINGDOCS);
    }

    @Test
    void shouldReturn400_whenIncomingFolderOutsideAllowlist() throws Exception {
        request.setMethod("POST");
        request.setParameter("method", "setUploadIncomingDocumentFolder");
        request.setParameter("destFolder", "../etc");
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_edoc", "w", null)).thenReturn(true);
        Action action = instantiateMappedAction(UPLOAD_ACTION);

        String result = action.execute();

        assertThat(result).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(400);
        verifyNoInteractions(userPropertyDao);
    }

    @Test
    void shouldIgnoreClientUserNo_whenSavingIncomingFolder() throws Exception {
        request.setMethod("POST");
        request.setParameter("method", "setUploadIncomingDocumentFolder");
        request.setParameter("destFolder", "Fax");
        request.setParameter("user_no", "attacker999");
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_edoc", "w", null)).thenReturn(true);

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

        Action action = instantiateMappedAction(UPLOAD_ACTION);

        action.execute();

        assertThat(savedProps).hasSize(1);
        assertThat(savedProps.get(0)[0]).isEqualTo("999998");
        assertThat(savedProps.get(0)[1]).isEqualTo(UserProperty.UPLOAD_INCOMING_DOCUMENT_FOLDER);
        assertThat(savedProps.get(0)[2]).isEqualTo("Fax");
    }

    @Test
    void shouldReturnSingleElementJsonErrorArray_whenUploadFileMissing() throws Exception {
        request.setMethod("POST");
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_edoc", "w", null)).thenReturn(true);
        Action action = instantiateMappedAction(UPLOAD_ACTION);

        action.execute();

        assertThat(response.getContentType()).startsWith("application/json");
        JsonNode root = JSON.readTree(response.getContentAsString());
        assertThat(root.isArray()).isTrue();
        assertThat(root).hasSize(1);
        assertThat(root.get(0).hasNonNull("error")).isTrue();
    }

    @Test
    void shouldReturn405JsonWithNoStore_whenSplitCalledWithGet() throws Exception {
        request.setMethod("GET");
        request.setParameter("method", "split");
        Action action = instantiateMappedAction(SPLIT_ACTION);

        String result = action.execute();

        assertThat(result).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(405);
        assertThat(response.getHeader("Allow")).isEqualTo("POST");
        assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
        JsonNode body = JSON.readTree(response.getContentAsString());
        assertThat(body.get("success").asBoolean()).isFalse();
        assertThat(body.get("accepted").asBoolean()).isFalse();
        assertThat(body.get("retryable").asBoolean()).isFalse();
        verifyNoInteractions(securityInfoManager);
    }

    @Test
    void shouldReturn400Json_whenSplitCalledWithUnknownMethod() throws Exception {
        request.setMethod("POST");
        request.setParameter("method", "deleteAll");
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_edoc", "w", null)).thenReturn(true);
        Action action = instantiateMappedAction(SPLIT_ACTION);

        String result = action.execute();

        assertThat(result).isEqualTo(ActionSupport.NONE);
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
        request.setParameter("method", "split");
        request.setParameter("document", "42");
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_edoc", "w", null)).thenReturn(false);
        Action action = instantiateMappedAction(SPLIT_ACTION);

        String result = action.execute();

        assertThat(result).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
        JsonNode body = JSON.readTree(response.getContentAsString());
        assertThat(body.get("success").asBoolean()).isFalse();
        assertThat(body.get("accepted").asBoolean()).isFalse();
    }

    @Test
    void shouldReturn409SourceChangedJson_whenSplitSourceRevisionMissing() throws Exception {
        request.setMethod("POST");
        request.setParameter("method", "split");
        request.setParameter("document", "42");
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_edoc", "w", null)).thenReturn(true);
        Action action = instantiateMappedAction(SPLIT_ACTION);

        String result = action.execute();

        assertThat(result).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
        JsonNode body = JSON.readTree(response.getContentAsString());
        assertThat(body.get("success").asBoolean()).isFalse();
        assertThat(body.get("accepted").asBoolean()).isFalse();
        assertThat(body.get("retryable").asBoolean()).isFalse();
        assertThat(body.get("sourceChanged").asBoolean()).isTrue();
    }

    @Test
    void shouldEnforceLabPrivilegeAndPositiveDocument_onViewSplitGate() {
        request.setParameter("document", "42");
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_lab", "r", null)).thenReturn(false);

        ViewSplit2Action missingPrivilegeAction = new ViewSplit2Action();
        assertThatThrownBy(missingPrivilegeAction::execute).isInstanceOf(SecurityException.class);

        when(securityInfoManager.hasPrivilege(loggedInInfo, "_lab", "r", null)).thenReturn(true);
        request.setParameter("document", "0");
        ViewSplit2Action invalidDocAction = new ViewSplit2Action();
        assertThat(invalidDocAction.execute()).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");

        request.setParameter("document", "42");
        response = new MockHttpServletResponse();
        servletActionContextMock.when(ServletActionContext::getResponse).thenReturn(response);
        when(securityInfoManager.hasPrivilege(eq(loggedInInfo), eq("_edoc"), eq("r"), isNull())).thenReturn(true);
        Document activeDoc = new Document();
        activeDoc.setStatus('A');
        when(documentDao.find(42)).thenReturn(activeDoc);
        when(ctlDocumentDao.findByDocumentNoAndModule(42, "demographic")).thenReturn(List.of());
        when(patientLabRoutingDao.findDocByDemographic(42)).thenReturn(List.of());
        when(queueDocumentLinkDao.getQueueFromDocument(42)).thenReturn(List.of());

        ViewSplit2Action allowedAction = new ViewSplit2Action();
        assertThat(allowedAction.execute()).isEqualTo(ActionSupport.SUCCESS);
        assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
    }

    private Action instantiateMappedAction(String actionName) throws Exception {
        return (Action) StrutsActionDispatchTestHarness.instantiateAction(STRUTS_DOCUMENT_XML, actionName);
    }
}
