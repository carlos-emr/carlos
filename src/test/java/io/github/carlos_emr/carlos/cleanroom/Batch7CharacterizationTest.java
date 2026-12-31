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
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.OscarLogDao;
import io.github.carlos_emr.carlos.encounter.pageUtil.EctDisplayHRM2Action;
import io.github.carlos_emr.carlos.encounter.pageUtil.EctSessionBean;
import io.github.carlos_emr.carlos.encounter.pageUtil.NavBarDisplayDAO;
import io.github.carlos_emr.carlos.hospitalReportManager.HRMUtil;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMCategoryDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentCommentDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToDemographicDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToProviderDao;
import io.github.carlos_emr.carlos.hospitalReportManager.gate.ViewHRMDocList2Action;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocument;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToDemographic;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToProvider;
import io.github.carlos_emr.carlos.hospitalReportManager.service.HrmProviderRoutingService;
import io.github.carlos_emr.carlos.lab.service.MrpRoutingService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.RequestDispatcher;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.ResourceBundle;
import java.util.Set;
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
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.SimpleTransactionStatus;

/**
 * Pure black-box characterization tests for Track 1 Batch 7 external contracts:
 * {@code encounter/displayHRM} ({@link EctDisplayHRM2Action}),
 * {@code hospitalReportManager/ViewDocList} ({@link ViewHRMDocList2Action}),
 * {@code hospitalReportManager/Display}, and {@code hospitalReportManager/Modify}.
 *
 * @since 2026-12-19
 */
@Tag("unit")
@Tag("cleanroom")
@DisplayName("Batch 7 HRM actions and display characterization")
class Batch7CharacterizationTest extends CarlosUnitTestBase {

    private static final String STRUTS_DOCUMENT_XML = "struts-document.xml";
    private static final String STRUTS_ENCOUNTER_XML = "struts-encounter.xml";
    private static final String DISPLAY_HRM_ACTION = "hospitalReportManager/Display";
    private static final String MODIFY_HRM_ACTION = "hospitalReportManager/Modify";
    private static final String VIEW_DOC_LIST_ACTION = "hospitalReportManager/ViewDocList";
    private static final String ECT_DISPLAY_HRM_ACTION = "encounter/displayHRM";
    private static final int HRM_DESCRIPTION_MAX_CODE_POINTS = 255;
    private static final ObjectMapper JSON = new ObjectMapper();

    private SecurityInfoManager securityInfoManager;
    private OscarLogDao oscarLogDao;
    private HRMDocumentDao hrmDocumentDao;
    private HRMDocumentToDemographicDao hrmDocumentToDemographicDao;
    private HRMDocumentToProviderDao hrmDocumentToProviderDao;
    private HRMDocumentCommentDao hrmDocumentCommentDao;
    private HRMCategoryDao hrmCategoryDao;
    private DemographicDao demographicDao;
    private ProviderDao providerDao;
    private HrmProviderRoutingService hrmProviderRoutingService;
    private MrpRoutingService mrpRoutingService;
    private PlatformTransactionManager transactionManager;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private MockedStatic<ServletActionContext> servletActionContextMock;
    private LoggedInInfo loggedInInfo;

    @BeforeEach
    void setUp() {
        securityInfoManager = mock(SecurityInfoManager.class);
        oscarLogDao = mock(OscarLogDao.class);
        hrmDocumentDao = mock(HRMDocumentDao.class);
        hrmDocumentToDemographicDao = mock(HRMDocumentToDemographicDao.class);
        hrmDocumentToProviderDao = mock(HRMDocumentToProviderDao.class);
        hrmDocumentCommentDao = mock(HRMDocumentCommentDao.class);
        hrmCategoryDao = mock(HRMCategoryDao.class);
        demographicDao = mock(DemographicDao.class);
        providerDao = mock(ProviderDao.class);
        hrmProviderRoutingService = mock(HrmProviderRoutingService.class);
        mrpRoutingService = mock(MrpRoutingService.class);
        transactionManager = mock(PlatformTransactionManager.class);
        when(transactionManager.getTransaction(any(TransactionDefinition.class)))
                .thenAnswer(inv -> new SimpleTransactionStatus());

        registerMock(SecurityInfoManager.class, securityInfoManager);
        registerMock(OscarLogDao.class, oscarLogDao);
        registerMock(HRMDocumentDao.class, hrmDocumentDao);
        registerMock(HRMDocumentToDemographicDao.class, hrmDocumentToDemographicDao);
        registerMock(HRMDocumentToProviderDao.class, hrmDocumentToProviderDao);
        registerMock(HRMDocumentCommentDao.class, hrmDocumentCommentDao);
        registerMock(HRMCategoryDao.class, hrmCategoryDao);
        registerMock(DemographicDao.class, demographicDao);
        registerMock(ProviderDao.class, providerDao);
        registerMock(HrmProviderRoutingService.class, hrmProviderRoutingService);
        registerMock(MrpRoutingService.class, mrpRoutingService);
        registerMock(PlatformTransactionManager.class, transactionManager);

        request = new MockHttpServletRequest();
        request.setContextPath("/carlos");
        request.addPreferredLocale(Locale.CANADA);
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
    void shouldDeclareExternalHrmRoutes_inStrutsConfigs() throws Exception {
        assertThat(StrutsActionDispatchTestHarness.resolveActionClass(STRUTS_ENCOUNTER_XML, ECT_DISPLAY_HRM_ACTION))
                .isPresent();
        assertThat(StrutsActionDispatchTestHarness.resolveActionClass(STRUTS_DOCUMENT_XML, VIEW_DOC_LIST_ACTION))
                .isPresent();
        assertThat(StrutsActionDispatchTestHarness.resolveActionClass(STRUTS_DOCUMENT_XML, DISPLAY_HRM_ACTION))
                .isPresent();
        assertThat(StrutsActionDispatchTestHarness.resolveActionClass(STRUTS_DOCUMENT_XML, MODIFY_HRM_ACTION))
                .isPresent();
    }

    @Test
    void shouldFormatWellFormedDuplicateIdsOnly_inEarlierVersionsParameter() {
        assertThat(EctDisplayHRM2Action.earlierVersionsParameter("12,34")).isEqualTo("&duplicateLabIds=12,34");
        assertThat(EctDisplayHRM2Action.earlierVersionsParameter("7")).isEqualTo("&duplicateLabIds=7");
        assertThat(EctDisplayHRM2Action.earlierVersionsParameter(null)).isEmpty();
        assertThat(EctDisplayHRM2Action.earlierVersionsParameter("")).isEmpty();
        assertThat(EctDisplayHRM2Action.earlierVersionsParameter("12,34&x=1")).isEmpty();
        assertThat(EctDisplayHRM2Action.earlierVersionsParameter(42)).isEmpty();
    }

    @Test
    void shouldEncodeTitleAndIncludeDuplicateLabIds_inEctDisplayHrmNavbar() {
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_hrm", "r", null)).thenReturn(true);

        EctSessionBean bean = new EctSessionBean();
        bean.demographicNo = "4242";
        NavBarDisplayDAO dao = new NavBarDisplayDAO();

        HashMap<String, Object> doc = new HashMap<>();
        doc.put("id", 55);
        doc.put("name", "FAKE Cardio <script>alert(1)</script>");
        doc.put("report_date", "2026-10-15");
        doc.put("report_type", "Consult");
        doc.put("duplicateLabIds", "51,52");
        ArrayList<HashMap<String, ? extends Object>> docs = new ArrayList<>();
        docs.add(doc);

        EctDisplayHRM2Action action = spy(new EctDisplayHRM2Action());
        doReturn("HRM Documents").when(action).getText(anyString());

        try (MockedStatic<HRMUtil> hrmUtilMock = mockStatic(HRMUtil.class)) {
            hrmUtilMock.when(() -> HRMUtil.listHRMDocumentsWithUnreadable(eq(loggedInInfo), eq("report_date"), eq(false), eq("4242")))
                    .thenReturn(docs);

            boolean ok = action.getInfo(bean, request, dao);

            assertThat(ok).isTrue();
            verify(oscarLogDao).findReadContentIds("999998", "hrm", Set.of("55"));
            assertThat(action.getCmd()).isEqualTo("HRM");
            assertThat(dao.getMap()).isNotNull();
            assertThat(dao.numItems()).isEqualTo(1);
            NavBarDisplayDAO.Item item = dao.getItem(0);
            assertThat(item.getTitle()).isNotBlank().doesNotContain("<script>");
            assertThat(item.getLinkTitle()).doesNotContain("&lt;").contains("FAKE Cardio");
            assertThat(item.getURL())
                    .contains("/hospitalReportManager/Display?id=55&segmentID=55&demographicNo=4242&duplicateLabIds=51,52");
            assertThat(dao.getAutoCompleteItems())
                    .allSatisfy(ac -> assertThat(ac.jsExpression()).doesNotContain("return false"));
        }
    }

    @Test
    void shouldHideNavbarItems_whenEctDisplayHrmLacksReadPrivilege() {
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_hrm", "r", null)).thenReturn(false);

        EctSessionBean bean = new EctSessionBean();
        bean.demographicNo = "4242";
        NavBarDisplayDAO dao = new NavBarDisplayDAO();

        EctDisplayHRM2Action action = new EctDisplayHRM2Action();
        assertThat(action.getCmd()).isEqualTo("HRM");
        assertThat(action.getInfo(bean, request, dao)).isTrue();
        assertThat(dao.numItems()).isZero();
        verifyNoInteractions(oscarLogDao);
    }

    @Test
    void shouldRefuseLockedPatient_onViewHrmDocListGate() {
        request.setParameter("demographic_no", "4242");
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_hrm", "r", null)).thenReturn(true);
        when(securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, 4242)).thenReturn(false);

        assertThatThrownBy(() -> new ViewHRMDocList2Action().execute())
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required patient read access");
    }

    @Test
    void shouldRefuseStandaloneDisplay_whenMissingHrmReadPrivilege() throws Exception {
        request.setMethod("GET");
        request.setParameter("id", "99");
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_hrm", "r", null)).thenReturn(false);
        Action action = instantiateMappedAction(STRUTS_DOCUMENT_XML, DISPLAY_HRM_ACTION);

        assertThatThrownBy(action::execute).isInstanceOf(SecurityException.class);
    }

    @Test
    void shouldReturnNoneWithoutThrowing_whenIncludedDisplayLacksHrmReadPrivilege() throws Exception {
        request.setMethod("GET");
        request.setParameter("id", "99");
        request.setAttribute(RequestDispatcher.INCLUDE_REQUEST_URI, "/carlos/oscarMDS/Page");
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_hrm", "r", null)).thenReturn(false);
        Action action = instantiateMappedAction(STRUTS_DOCUMENT_XML, DISPLAY_HRM_ACTION);

        assertThat(action.execute()).isEqualTo(ActionSupport.NONE);
    }

    @Test
    void shouldRefuseStandaloneDisplay_whenReportPatientIsLockedOut() throws Exception {
        request.setMethod("GET");
        request.setParameter("id", "99");
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_hrm", "r", null)).thenReturn(true);
        HRMDocumentToDemographic link = new HRMDocumentToDemographic();
        link.setDemographicNo(4242);
        when(hrmDocumentToDemographicDao.findByHrmDocumentId(99)).thenReturn(List.of(link));
        when(securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, 4242)).thenReturn(false);
        Action action = instantiateMappedAction(STRUTS_DOCUMENT_XML, DISPLAY_HRM_ACTION);

        assertThatThrownBy(action::execute).isInstanceOf(SecurityException.class);
    }

    @Test
    void shouldReturn405_whenModifyCalledWithGet() throws Exception {
        request.setMethod("GET");
        request.setParameter("method", "signOff");
        Action action = instantiateMappedAction(STRUTS_DOCUMENT_XML, MODIFY_HRM_ACTION);

        String result = action.execute();

        assertThat(result).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(405);
        verifyNoInteractions(securityInfoManager);
    }

    @Test
    void shouldThrowSecurityException_whenModifyLacksHrmWritePrivilege() throws Exception {
        request.setMethod("POST");
        request.setParameter("method", "signOff");
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_hrm", "w", null)).thenReturn(false);
        Action action = instantiateMappedAction(STRUTS_DOCUMENT_XML, MODIFY_HRM_ACTION);

        assertThatThrownBy(action::execute).isInstanceOf(SecurityException.class);
    }

    @Test
    void shouldReturn400Json_whenModifyMethodIsUnknown() throws Exception {
        request.setMethod("POST");
        request.setParameter("method", "notARealOperation");
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_hrm", "w", null)).thenReturn(true);
        Action action = instantiateMappedAction(STRUTS_DOCUMENT_XML, MODIFY_HRM_ACTION);

        String result = action.execute();

        assertThat(result).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(response.getContentType()).startsWith("application/json");
        JsonNode body = JSON.readTree(response.getContentAsString());
        assertThat(body.get("success").asBoolean()).isFalse();
        assertThat(body.path("message").asText()).isNotBlank();
    }

    @Test
    void shouldReturn400Json_whenSignOffReceivesInvalidFlagOrMultipleReportIds() throws Exception {
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_hrm", "w", null)).thenReturn(true);
        when(hrmDocumentToDemographicDao.findByHrmDocumentId(77)).thenReturn(List.of());
        when(hrmDocumentToDemographicDao.findByHrmDocumentId(78)).thenReturn(List.of());

        // Case 1: invalid signedOff flag ("2")
        request.setMethod("POST");
        request.setParameter("method", "signOff");
        request.setParameter("reportId", "77");
        request.setParameter("signedOff", "2");
        Action invalidFlagAction = instantiateMappedAction(STRUTS_DOCUMENT_XML, MODIFY_HRM_ACTION);

        String invalidFlagResult = invalidFlagAction.execute();

        assertThat(invalidFlagResult).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(400);
        JsonNode invalidFlagBody = JSON.readTree(response.getContentAsString());
        assertThat(invalidFlagBody.get("success").asBoolean()).isFalse();
        verifyNoInteractions(hrmProviderRoutingService);

        // Case 2: multiple reportId values
        request = new MockHttpServletRequest();
        request.setContextPath("/carlos");
        request.addPreferredLocale(Locale.CANADA);
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), loggedInInfo);
        request.getSession().setAttribute("user", "999998");
        request.setMethod("POST");
        request.setParameter("method", "signOff");
        request.setParameter("reportId", new String[] {"77", "78"});
        request.setParameter("signedOff", "1");
        response = new MockHttpServletResponse();
        servletActionContextMock.when(ServletActionContext::getRequest).thenReturn(request);
        servletActionContextMock.when(ServletActionContext::getResponse).thenReturn(response);

        Action multiIdAction = instantiateMappedAction(STRUTS_DOCUMENT_XML, MODIFY_HRM_ACTION);

        String multiIdResult = multiIdAction.execute();

        assertThat(multiIdResult).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(400);
        JsonNode multiIdBody = JSON.readTree(response.getContentAsString());
        assertThat(multiIdBody.get("success").asBoolean()).isFalse();
        verifyNoInteractions(hrmProviderRoutingService);
    }

    @Test
    void shouldRejectOverlongDescriptionByCodePoints_whenSettingDescription() throws Exception {
        request.setMethod("POST");
        request.setParameter("method", "setDescription");
        request.setParameter("reportId", "77");
        request.setParameter("description", "\uD83D\uDE00".repeat(HRM_DESCRIPTION_MAX_CODE_POINTS + 1));
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_hrm", "w", null)).thenReturn(true);
        when(hrmDocumentToDemographicDao.findByHrmDocumentId(77)).thenReturn(List.of());
        when(hrmDocumentDao.findForUpdate(77)).thenReturn(new HRMDocument());
        Action action = instantiateMappedAction(STRUTS_DOCUMENT_XML, MODIFY_HRM_ACTION);

        String result = action.execute();

        assertThat(result).isEqualTo(ActionSupport.NONE);
        JsonNode body = JSON.readTree(response.getContentAsString());
        assertThat(body.get("success").asBoolean()).isFalse();
        assertThat(body.get("message").asText())
                .isEqualTo(ResourceBundle.getBundle("oscarResources", Locale.CANADA).getString("dms.error.descriptionTooLong"));
        verify(hrmDocumentDao, never()).merge(any());
    }

    @Test
    void shouldReturn400Json_whenAddCommentReceivesBlankText() throws Exception {
        request.setMethod("POST");
        request.setParameter("method", "addComment");
        request.setParameter("reportId", "77");
        request.setParameter("comment", "   ");
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_hrm", "w", null)).thenReturn(true);
        when(hrmDocumentToDemographicDao.findByHrmDocumentId(77)).thenReturn(List.of());
        when(hrmDocumentDao.findForUpdate(77)).thenReturn(new HRMDocument());
        Action action = instantiateMappedAction(STRUTS_DOCUMENT_XML, MODIFY_HRM_ACTION);

        String result = action.execute();

        assertThat(result).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(400);
        JsonNode body = JSON.readTree(response.getContentAsString());
        assertThat(body.get("success").asBoolean()).isFalse();
        verify(hrmDocumentCommentDao, never()).persist(any());
        verify(hrmDocumentCommentDao, never()).merge(any());
    }

    @Test
    void shouldReturn403Json_whenRemoveProviderTargetsLockedReport() throws Exception {
        request.setMethod("POST");
        request.setParameter("method", "removeProvider");
        request.setParameter("providerMappingId", "301");
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_hrm", "w", null)).thenReturn(true);
        HRMDocument doc99 = new HRMDocument();
        when(hrmDocumentDao.find(99)).thenReturn(doc99);
        when(hrmDocumentDao.findForUpdate(99)).thenReturn(doc99);
        HRMDocumentToProvider mapping = new HRMDocumentToProvider();
        mapping.setHrmDocumentId(99);
        when(hrmDocumentToProviderDao.find(301)).thenReturn(mapping);
        HRMDocumentToDemographic link = new HRMDocumentToDemographic();
        link.setDemographicNo(4242);
        when(hrmDocumentToDemographicDao.findByHrmDocumentId(99)).thenReturn(List.of(link));
        when(securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, 4242)).thenReturn(false);
        Action action = instantiateMappedAction(STRUTS_DOCUMENT_XML, MODIFY_HRM_ACTION);

        String result = action.execute();

        assertThat(result).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(403);
        JsonNode body = JSON.readTree(response.getContentAsString());
        assertThat(body.get("success").asBoolean()).isFalse();
        verify(hrmDocumentToProviderDao, never()).persist(any());
        verify(hrmDocumentToProviderDao, never()).merge(any());
        verify(hrmDocumentToProviderDao, never()).deleteByHrmDocumentIdAndProviderNo(anyInt(), anyString());
    }

    @Test
    void shouldReportFailureJson_whenDeleteCommentTargetsMissingComment() throws Exception {
        request.setMethod("POST");
        request.setParameter("method", "deleteComment");
        request.setParameter("commentId", "501");
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_hrm", "w", null)).thenReturn(true);
        when(hrmDocumentCommentDao.find(501)).thenReturn(null);
        Action action = instantiateMappedAction(STRUTS_DOCUMENT_XML, MODIFY_HRM_ACTION);

        String result = action.execute();

        assertThat(result).isEqualTo(ActionSupport.NONE);
        JsonNode body = JSON.readTree(response.getContentAsString());
        assertThat(body.get("success").asBoolean()).isFalse();
        verify(hrmDocumentCommentDao, never()).merge(any());
        verify(hrmDocumentCommentDao, never()).remove(any());
    }

    @Test
    void shouldReportFailureJson_whenUpdateCategoryTargetsMissingReport() throws Exception {
        request.setMethod("POST");
        request.setParameter("method", "updateCategory");
        request.setParameter("reportId", "888");
        request.setParameter("categoryId", "5");
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_hrm", "w", null)).thenReturn(true);
        when(hrmDocumentToDemographicDao.findByHrmDocumentId(888)).thenReturn(List.of());
        when(hrmDocumentDao.find(888)).thenReturn(null);
        when(hrmDocumentDao.findForUpdate(888)).thenReturn(null);
        Action action = instantiateMappedAction(STRUTS_DOCUMENT_XML, MODIFY_HRM_ACTION);

        String result = action.execute();

        assertThat(result).isEqualTo(ActionSupport.NONE);
        JsonNode body = JSON.readTree(response.getContentAsString());
        assertThat(body.get("success").asBoolean()).isFalse();
        verify(hrmDocumentDao, never()).merge(any());
    }

    private Action instantiateMappedAction(String strutsXml, String actionName) throws Exception {
        return (Action) StrutsActionDispatchTestHarness.instantiateAction(strutsXml, actionName);
    }
}
