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
package io.github.carlos_emr.carlos.hospitalReportManager.web;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.hospitalReportManager.HRMReport;
import io.github.carlos_emr.carlos.hospitalReportManager.HRMReportParser;
import io.github.carlos_emr.carlos.hospitalReportManager.HrmVersionService;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMCategoryDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentCommentDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToDemographicDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToProviderDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HrmDocumentSubClassDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HrmSubClassMappingDao;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMCategory;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocument;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentSubClass;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToDemographic;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToProvider;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HrmSubClassMapping;
import io.github.carlos_emr.carlos.hospitalReportManager.viewmodel.HrmReportDisplayViewModel;
import io.github.carlos_emr.carlos.hospitalReportManager.viewmodel.HrmReportDisplayViewModelAssembler;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.RequestDispatcher;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Clean-room unit tests for {@link HrmReportDisplay2Action}, {@link HrmReportDisplayViewModelAssembler},
 * and the scriptlet-free {@code displayHRMDocList.jsp} / {@code displayHRMReport.jsp}.
 *
 * @since 2026-12-18
 */
@Tag("unit")
@DisplayName("HrmReportDisplay2Action and HRM JSP unit tests")
class HrmReportDisplay2ActionUnitTest extends CarlosUnitTestBase {

    private SecurityInfoManager securityInfoManager;
    private HRMDocumentDao hrmDocumentDao;
    private HRMDocumentToDemographicDao hrmDocumentToDemographicDao;
    private HRMDocumentToProviderDao hrmDocumentToProviderDao;
    private HrmDocumentSubClassDao hrmDocumentSubClassDao;
    private HrmSubClassMappingDao hrmSubClassMappingDao;
    private HRMCategoryDao hrmCategoryDao;
    private HRMDocumentCommentDao hrmDocumentCommentDao;
    private DemographicDao demographicDao;
    private ProviderDao providerDao;
    private HrmVersionService hrmVersionService;

    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private LoggedInInfo loggedInInfo;
    private MockedStatic<ServletActionContext> servletActionContextMock;

    @BeforeEach
    void setUp() {
        securityInfoManager = mock(SecurityInfoManager.class);
        hrmDocumentDao = mock(HRMDocumentDao.class);
        hrmDocumentToDemographicDao = mock(HRMDocumentToDemographicDao.class);
        hrmDocumentToProviderDao = mock(HRMDocumentToProviderDao.class);
        hrmDocumentSubClassDao = mock(HrmDocumentSubClassDao.class);
        hrmSubClassMappingDao = mock(HrmSubClassMappingDao.class);
        hrmCategoryDao = mock(HRMCategoryDao.class);
        hrmDocumentCommentDao = mock(HRMDocumentCommentDao.class);
        demographicDao = mock(DemographicDao.class);
        providerDao = mock(ProviderDao.class);
        hrmVersionService = mock(HrmVersionService.class);

        request = new MockHttpServletRequest("GET", "/hospitalReportManager/Display");
        request.setRemoteAddr("127.0.0.1");
        request.addPreferredLocale(Locale.CANADA);
        response = new MockHttpServletResponse();

        loggedInInfo = mock(LoggedInInfo.class);
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn("999998");
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), loggedInInfo);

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

    private HrmReportDisplay2Action newAction() {
        return new HrmReportDisplay2Action(
                securityInfoManager,
                hrmDocumentDao,
                hrmDocumentToDemographicDao,
                hrmDocumentToProviderDao,
                hrmDocumentSubClassDao,
                hrmSubClassMappingDao,
                hrmCategoryDao,
                hrmDocumentCommentDao,
                demographicDao,
                providerDao,
                hrmVersionService);
    }

    @Test
    void shouldNotAllowClientInboxInlineToBypassStandaloneAuthorization_whenMissingPrivilegeOrLocked() {
        request.setParameter("id", "99");
        request.setParameter("inboxInline", "true");
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_hrm", "r", null)).thenReturn(false);

        assertThatThrownBy(() -> newAction().execute())
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_hrm)");
    }

    @Test
    void shouldReturnNoneQuietly_whenServerSideIncludeLacksPrivilegeOrDocumentMissing() throws Exception {
        request.setAttribute(RequestDispatcher.INCLUDE_REQUEST_URI, "/hospitalReportManager/Display");
        request.setParameter("id", "99");
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_hrm", "r", null)).thenReturn(false);

        assertThat(newAction().execute()).isEqualTo(ActionSupport.NONE);

        when(securityInfoManager.hasPrivilege(loggedInInfo, "_hrm", "r", null)).thenReturn(true);
        when(hrmDocumentToDemographicDao.findByHrmDocumentId(99)).thenReturn(List.of());
        when(hrmDocumentDao.find(99)).thenReturn(null);
        assertThat(newAction().execute()).isEqualTo(ActionSupport.NONE);
    }

    @Test
    void shouldRenderInlineRefusalWithoutLoadingReport_whenServerSideIncludeLockedOut() throws Exception {
        request.setAttribute(RequestDispatcher.INCLUDE_REQUEST_URI, "/hospitalReportManager/Display");
        request.setParameter("id", "99");
        request.setParameter("inboxInline", "true");
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_hrm", "r", null)).thenReturn(true);
        HRMDocumentToDemographic link = new HRMDocumentToDemographic();
        link.setDemographicNo(4242);
        when(hrmDocumentToDemographicDao.findByHrmDocumentId(99)).thenReturn(List.of(link));
        when(securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, 4242)).thenReturn(false);

        String result = newAction().execute();

        assertThat(result).isEqualTo("display");
        HrmReportDisplayViewModel vm = (HrmReportDisplayViewModel)
                request.getAttribute(HrmReportDisplayViewModelAssembler.VIEW_MODEL_ATTRIBUTE);
        assertThat(vm.isAccessDenied()).isTrue();
        verify(hrmDocumentDao, never()).find(99);
    }

    @Test
    void shouldReturn404_whenStandaloneReportMissingOrIdMalformed() throws Exception {
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_hrm", "r", null)).thenReturn(true);
        request.setParameter("id", "not-a-number");

        assertThat(newAction().execute()).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(404);
    }

    @Test
    void shouldRenderNotFoundViewModel_whenDocumentExistsButXmlUnparseable() throws Exception {
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_hrm", "r", null)).thenReturn(true);
        request.setParameter("id", "55");
        when(hrmDocumentToDemographicDao.findByHrmDocumentId(55)).thenReturn(List.of());
        HRMDocument doc = new HRMDocument();
        ReflectionTestUtils.setField(doc, "id", 55);
        doc.setReportFile("missing.xml");
        when(hrmDocumentDao.find(55)).thenReturn(doc);

        try (MockedStatic<HRMReportParser> parserMock = mockStatic(HRMReportParser.class)) {
            parserMock.when(() -> HRMReportParser.parseReport(loggedInInfo, "missing.xml")).thenReturn(null);

            assertThat(newAction().execute()).isEqualTo("display");
            HrmReportDisplayViewModel vm = (HrmReportDisplayViewModel)
                    request.getAttribute(HrmReportDisplayViewModelAssembler.VIEW_MODEL_ATTRIBUTE);
            assertThat(vm.isReportNotFound()).isTrue();
        }
    }

    @Test
    void shouldAuditMarkViewedResolveCategoryViaBatch3aSubClassMappingAndAssembleNullSafely() throws Exception {
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_hrm", "r", null)).thenReturn(true);
        when(securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, 501)).thenReturn(true);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_demographic", "r", "501")).thenReturn(true);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_hrm", "r", "501")).thenReturn(true);

        request.setParameter("id", "77");
        request.setParameter("demographicNo", "501");
        request.setParameter("inWindow", "true");

        HRMDocumentToDemographic demoLink = new HRMDocumentToDemographic();
        demoLink.setDemographicNo(501);
        demoLink.setHrmDocumentId(77);
        when(hrmDocumentToDemographicDao.findByHrmDocumentId(77)).thenReturn(List.of(demoLink));

        Demographic demo = new Demographic();
        demo.setFirstName("Jane");
        demo.setLastName("Doe");
        when(demographicDao.getDemographicById(501)).thenReturn(demo);

        HRMDocument doc = new HRMDocument();
        ReflectionTestUtils.setField(doc, "id", 77);
        doc.setReportFile("sample.xml");
        doc.setReportHash("abc123hash");
        doc.setDescription("Cardiology consult");
        when(hrmDocumentDao.find(77)).thenReturn(doc);

        HRMDocumentToProvider provLink = new HRMDocumentToProvider();
        ReflectionTestUtils.setField(provLink, "id", 12);
        provLink.setHrmDocumentId(77);
        provLink.setProviderNo("999998");
        provLink.setViewed(0);
        provLink.setSignedOff(1);
        when(hrmDocumentToProviderDao.findByHrmDocumentIdAndProviderNo(77, "999998")).thenReturn(provLink);
        when(hrmDocumentToProviderDao.findByHrmDocumentIdNoSystemUser(77)).thenReturn(List.of(provLink));

        Provider prov = new Provider();
        prov.setFirstName("Alex");
        prov.setLastName("Clinician");
        when(providerDao.getProvider("999998")).thenReturn(prov);

        HRMDocumentSubClass activeSub = new HRMDocumentSubClass();
        ReflectionTestUtils.setField(activeSub, "id", 301);
        activeSub.setHrmDocumentId(77);
        activeSub.setSubClass("Cardiology");
        activeSub.setSubClassMnemonic("CARD");
        activeSub.setActive(true);
        activeSub.setSendingFacilityId("FAC1");
        when(hrmDocumentSubClassDao.findByHrmDocumentId(77)).thenReturn(List.of(activeSub));

        HRMCategory mappedCategory = new HRMCategory();
        ReflectionTestUtils.setField(mappedCategory, "id", 9);
        mappedCategory.setCategoryName("Cardiology Reports");
        HrmSubClassMapping mapping = new HrmSubClassMapping();
        mapping.setHrmCategory(mappedCategory);
        when(hrmCategoryDao.findBySubClassNameMnemonic("FAC1", "Cardiology:CARD")).thenReturn(null);
        when(hrmSubClassMappingDao.findApplicable("Consultant Report", "Cardiology", "CARD", "FAC1"))
                .thenReturn(mapping);
        when(hrmCategoryDao.findAll()).thenReturn(List.of(mappedCategory));
        when(hrmDocumentDao.findAllDocumentsWithRelationship(77)).thenReturn(List.of(doc));
        when(hrmDocumentCommentDao.getCommentsForDocument(77)).thenReturn(List.of());
        when(hrmVersionService.history(eq(loggedInInfo), eq(doc), any(), any(), any()))
                .thenReturn(new HrmVersionService.History(List.of(), false));

        HRMReport parsed = mock(HRMReport.class);
        when(parsed.isBinary()).thenReturn(true);
        when(parsed.getFileExtension()).thenReturn(".pdf");
        when(parsed.getFirstReportClass()).thenReturn("Consultant Report");
        when(parsed.getSendingFacilityId()).thenReturn("FAC1");
        when(parsed.getAccompanyingSubclassList()).thenReturn(List.of(List.of("Sub", "MN")));

        try (MockedStatic<HRMReportParser> parserMock = mockStatic(HRMReportParser.class)) {
            parserMock.when(() -> HRMReportParser.parseReport(loggedInInfo, "sample.xml")).thenReturn(parsed);

            assertThat(newAction().execute()).isEqualTo("display");

            assertThat(provLink.getViewed()).isEqualTo(1);
            verify(hrmDocumentToProviderDao).merge(provLink);
            logActionMock.verify(() -> LogAction.addLog("999998", LogConst.READ, LogConst.CON_HRM, "77", "127.0.0.1", "501"));

            HrmReportDisplayViewModel vm = (HrmReportDisplayViewModel)
                    request.getAttribute(HrmReportDisplayViewModelAssembler.VIEW_MODEL_ATTRIBUTE);
            assertThat(vm.isPdfAttachment()).isTrue();
            assertThat(vm.isInWindow()).isTrue();
            assertThat(vm.getReportHash()).isEqualTo("abc123hash");
            assertThat(vm.getCurrentCategoryName()).isEqualTo("Cardiology Reports");
            assertThat(vm.isCurrentUserSignedOff()).isTrue();
            assertThat(vm.getAccompanyingSubClasses()).hasSize(1);
            assertThat(vm.getAccompanyingSubClasses().get(0).getObservationDateTime()).isEmpty();
        }
    }

    @Test
    void shouldHaveZeroScriptletsAndRequiredContracts_inHrmJsps() throws Exception {
        String listJsp = Files.readString(Path.of("src/main/webapp/WEB-INF/jsp/hospitalReportManager/displayHRMDocList.jsp"));
        String reportJsp = Files.readString(Path.of("src/main/webapp/WEB-INF/jsp/hospitalReportManager/displayHRMReport.jsp"));

        for (String jsp : List.of(listJsp, reportJsp)) {
            assertThat(jsp).doesNotContain("<%=");
            assertThat(jsp).doesNotContain("<% ");
            assertThat(jsp).doesNotContain("<%!");
            assertThat(jsp).doesNotContain("${param.");
        }

        assertThat(listJsp).contains("id=\"scrollNumber1\"");
        assertThat(listJsp).contains("id=\"tblHRM\"");
        assertThat(listJsp).contains("/hospitalReportManager/Display?id=");
        assertThat(listJsp).contains("eform.showmyform.msgNoData");

        assertThat(reportJsp).contains("id=\"hrmdoc_");
        assertThat(reportJsp).contains("data-inbox-inline=");
        assertThat(reportJsp).contains("data-inbox-window=");
        assertThat(reportJsp).contains("hrmLinkedDemographic(");
        assertThat(reportJsp).contains("HRMDownloadFile?hash=");
        assertThat(reportJsp).contains("disposition=inline");
        assertThat(reportJsp).doesNotContain("<object").doesNotContain("<embed");
        assertThat(reportJsp).contains("data-max-code-points=");
        assertThat(reportJsp).doesNotContain("maxlength=");
        assertThat(reportJsp).contains("id=\"categorystatus");
        assertThat(reportJsp).contains("hrm-report-refused");
        assertThat(reportJsp).contains("hrm.version.unavailable");
    }
}
