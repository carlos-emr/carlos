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
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
package io.github.carlos_emr.carlos.cleanroom;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.commn.dao.CtlDocumentDao;
import io.github.carlos_emr.carlos.commn.dao.DocumentDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.QueueDocumentLinkDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.Document;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.mds.gate.ViewSplit2Action;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import org.apache.struts2.action.Action;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.mockito.Mockito;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.lang.reflect.Constructor;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Pure black-box characterization tests for Track 1 Batch 6a external contracts:
 * {@code documentManager/documentUpload}, {@code documentManager/SplitDocument},
 * and {@code oscarMDS/ViewSplit}.
 *
 * @since 2026-12-18
 */
@Tag("unit")
@DisplayName("Batch 6a document upload and split characterization")
class Batch6aCharacterizationTest extends CarlosUnitTestBase {

    private static final String STRUTS_DOCUMENT_XML = "struts-document.xml";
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

        springUtilsMock.when(() -> SpringUtils.getBean(any(Class.class)))
                .thenAnswer(inv -> {
                    Class<?> type = inv.getArgument(0);
                    return mockedBeans.computeIfAbsent(type, Mockito::mock);
                });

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
        assertThat(StrutsActionDispatchTestHarness.resolveActionClass(STRUTS_DOCUMENT_XML, UPLOAD_ACTION))
                .isPresent();
        assertThat(StrutsActionDispatchTestHarness.resolveActionClass(STRUTS_DOCUMENT_XML, SPLIT_ACTION))
                .isPresent();
        assertThat(StrutsActionDispatchTestHarness.resolveActionClass(STRUTS_DOCUMENT_XML, VIEW_SPLIT_ACTION))
                .isPresent();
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
    void shouldReturn400_whenUploadCalledWithUnknownMethod() throws Exception {
        request.setMethod("POST");
        request.setParameter("method", "unknownUploadOperation");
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
        Action action = instantiateMappedAction(UPLOAD_ACTION);

        action.execute();

        ArgumentCaptor<UserProperty> captor = ArgumentCaptor.forClass(UserProperty.class);
        verify(userPropertyDao).saveProp(captor.capture());
        assertThat(captor.getValue().getProviderNo()).isEqualTo("999998");
        assertThat(captor.getValue().getName()).isEqualTo(UserProperty.UPLOAD_DOCUMENT_DESTINATION);
        assertThat(captor.getValue().getValue()).isEqualTo(UserProperty.INCOMINGDOCS);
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
        Action action = instantiateMappedAction(SPLIT_ACTION);

        String result = action.execute();

        assertThat(result).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
        JsonNode body = JSON.readTree(response.getContentAsString());
        assertThat(body.get("success").asBoolean()).isFalse();
        assertThat(body.get("accepted").asBoolean()).isFalse();
        assertThat(body.get("error").asText()).isEqualTo("Unknown document operation");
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
        when(securityInfoManager.hasPrivilege(eq(loggedInInfo), eq("_edoc"), eq("r"), isNull())).thenReturn(true);
        when(documentDao.find(42)).thenReturn(new Document());
        when(ctlDocumentDao.findByDocumentNoAndModule(42, "demographic")).thenReturn(List.of());
        when(patientLabRoutingDao.findDocByDemographic(42)).thenReturn(List.of());
        when(queueDocumentLinkDao.getQueueFromDocument(42)).thenReturn(List.of());

        ViewSplit2Action allowedAction = new ViewSplit2Action();
        assertThat(allowedAction.execute()).isEqualTo(ActionSupport.SUCCESS);
        assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
    }

    private Action instantiateMappedAction(String actionName) throws Exception {
        Optional<String> configured = StrutsActionDispatchTestHarness.resolveActionClass(STRUTS_DOCUMENT_XML, actionName);
        assertThat(configured).isPresent();
        String className = configured.orElseThrow();
        Assumptions.assumeTrue(className.contains("."), "Spring bean-name mapping requires application context");
        Class<?> actionClass = Class.forName(className);
        Constructor<?>[] constructors = actionClass.getDeclaredConstructors();
        Constructor<?> chosen = java.util.Arrays.stream(constructors)
                .min(Comparator.comparingInt(Constructor::getParameterCount))
                .orElseThrow();
        chosen.setAccessible(true);
        Object[] args = new Object[chosen.getParameterCount()];
        Class<?>[] paramTypes = chosen.getParameterTypes();
        for (int i = 0; i < paramTypes.length; i++) {
            args[i] = mockedBeans.computeIfAbsent(paramTypes[i], Mockito::mock);
        }
        return (Action) chosen.newInstance(args);
    }
}
