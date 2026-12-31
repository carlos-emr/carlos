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
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.app.mvc.PageRoutes;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.OscarLogDao;
import io.github.carlos_emr.carlos.encounter.pageUtil.EctDisplayHRMController;
import io.github.carlos_emr.carlos.encounter.pageUtil.EctSessionBean;
import io.github.carlos_emr.carlos.encounter.pageUtil.NavBarDisplayDAO;
import io.github.carlos_emr.carlos.hospitalReportManager.HRMUtil;
import io.github.carlos_emr.carlos.hospitalReportManager.view.HrmReportDisplayRequest;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMCategoryDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentCommentDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToDemographicDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToProviderDao;
import io.github.carlos_emr.carlos.hospitalReportManager.gate.ViewHRMDocListController;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToDemographic;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.RequestDispatcher;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/**
 * Pure black-box characterization tests for Track 1 Batch 7 external contracts:
 * {@code encounter/displayHRM} ({@link EctDisplayHRMController}),
 * {@code hospitalReportManager/ViewDocList} ({@link ViewHRMDocListController}), and
 * {@code hospitalReportManager/Display}.
 *
 * @since 2026-12-19
 */
@Tag("unit")
@Tag("cleanroom")
@DisplayName("Batch 7 HRM actions and display characterization")
class Batch7CharacterizationTest extends CarlosUnitTestBase {

    private static final String DISPLAY_HRM_ACTION = "hospitalReportManager/Display";
    private static final String VIEW_DOC_LIST_ACTION = "hospitalReportManager/ViewDocList";
    private static final String ECT_DISPLAY_HRM_ACTION = "encounter/displayHRM";

    private SecurityInfoManager securityInfoManager;
    private OscarLogDao oscarLogDao;
    private HRMDocumentDao hrmDocumentDao;
    private HRMDocumentToDemographicDao hrmDocumentToDemographicDao;
    private HRMDocumentToProviderDao hrmDocumentToProviderDao;
    private HRMDocumentCommentDao hrmDocumentCommentDao;
    private HRMCategoryDao hrmCategoryDao;
    private DemographicDao demographicDao;
    private ProviderDao providerDao;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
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

        registerMock(SecurityInfoManager.class, securityInfoManager);
        registerMock(OscarLogDao.class, oscarLogDao);
        registerMock(HRMDocumentDao.class, hrmDocumentDao);
        registerMock(HRMDocumentToDemographicDao.class, hrmDocumentToDemographicDao);
        registerMock(HRMDocumentToProviderDao.class, hrmDocumentToProviderDao);
        registerMock(HRMDocumentCommentDao.class, hrmDocumentCommentDao);
        registerMock(HRMCategoryDao.class, hrmCategoryDao);
        registerMock(DemographicDao.class, demographicDao);
        registerMock(ProviderDao.class, providerDao);

        request = new MockHttpServletRequest();
        request.setContextPath("/carlos");
        request.addPreferredLocale(Locale.CANADA);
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
    void shouldDeclareExternalRoutes_forHrm() {
        assertThat(PageRoutes.has("/" + ECT_DISPLAY_HRM_ACTION)).isTrue();
        assertThat(PageRoutes.has("/" + VIEW_DOC_LIST_ACTION)).isTrue();
        assertThat(PageRoutes.has("/" + DISPLAY_HRM_ACTION)).isTrue();
    }

    @Test
    void shouldFormatWellFormedDuplicateIdsOnly_inEarlierVersionsParameter() {
        assertThat(HrmReportDisplayRequest.earlierVersionsParameter("12,34")).isEqualTo("&duplicateLabIds=12,34");
        assertThat(HrmReportDisplayRequest.earlierVersionsParameter("7")).isEqualTo("&duplicateLabIds=7");
        assertThat(HrmReportDisplayRequest.earlierVersionsParameter(null)).isEmpty();
        assertThat(HrmReportDisplayRequest.earlierVersionsParameter("")).isEmpty();
        assertThat(HrmReportDisplayRequest.earlierVersionsParameter("12,34&x=1")).isEmpty();
        assertThat(HrmReportDisplayRequest.earlierVersionsParameter(42)).isEmpty();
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

        EctDisplayHRMController action = newController(EctDisplayHRMController.class);

        try (MockedStatic<HRMUtil> hrmUtilMock = mockStatic(HRMUtil.class)) {
            hrmUtilMock.when(() -> HRMUtil.listHRMDocumentsWithUnreadable(eq(loggedInInfo), eq("report_date"), eq(false), eq("4242")))
                    .thenReturn(docs);

            boolean ok = action.getInfo(bean, request, PageRequests.messages(), dao);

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

        EctDisplayHRMController action = newController(EctDisplayHRMController.class);
        assertThat(action.getCmd()).isEqualTo("HRM");
        assertThat(action.getInfo(bean, request, PageRequests.messages(), dao)).isTrue();
        assertThat(dao.numItems()).isZero();
        verifyNoInteractions(oscarLogDao);
    }

    @Test
    void shouldRefuseLockedPatient_onViewHrmDocListGate() {
        request.setParameter("demographic_no", "4242");
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_hrm", "r", null)).thenReturn(true);
        when(securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, 4242)).thenReturn(false);

        assertThatThrownBy(() -> newController(ViewHRMDocListController.class).execute(request))
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required patient read access");
    }

    @Test
    void shouldRefuseStandaloneDisplay_whenMissingHrmReadPrivilege() throws Exception {
        request.setMethod("GET");
        request.setParameter("id", "99");
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_hrm", "r", null)).thenReturn(false);
        assertThatThrownBy(() -> answer(DISPLAY_HRM_ACTION)).isInstanceOf(SecurityException.class);
    }

    @Test
    void shouldReturnNoneWithoutThrowing_whenIncludedDisplayLacksHrmReadPrivilege() throws Exception {
        request.setMethod("GET");
        request.setParameter("id", "99");
        request.setAttribute(RequestDispatcher.INCLUDE_REQUEST_URI, "/carlos/oscarMDS/Page");
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_hrm", "r", null)).thenReturn(false);
        assertThat(answer(DISPLAY_HRM_ACTION)).isEqualTo(PageSupport.NONE);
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
        assertThatThrownBy(() -> answer(DISPLAY_HRM_ACTION)).isInstanceOf(SecurityException.class);
    }
}
