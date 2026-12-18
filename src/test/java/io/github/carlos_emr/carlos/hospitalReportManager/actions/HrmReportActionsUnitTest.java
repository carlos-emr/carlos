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
package io.github.carlos_emr.carlos.hospitalReportManager.actions;

import java.nio.file.Path;
import java.util.Date;
import java.util.List;
import java.util.Locale;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.RequestDispatcher;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.jsoup.nodes.Document;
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
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.SimpleTransactionStatus;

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
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HrmFacilitySubClassRuleRepository;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HrmReportSubClassAssignmentRepository;
import io.github.carlos_emr.carlos.hospitalReportManager.gate.HrmDocumentListViewModel;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMCategory;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocument;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentSubClass;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToDemographic;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToProvider;
import io.github.carlos_emr.carlos.hospitalReportManager.service.HrmProviderRoutingService;
import io.github.carlos_emr.carlos.lab.service.MrpRoutingService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Clean-room unit tests for {@link HrmReportDisplay2Action}, {@link HrmReportDisplayViewModelAssembler},
 * {@link HrmReportMutation2Action}, {@link HrmReportMutationService}, and rendered HRM JSPs.
 *
 * @since 2026-12-18
 */
@Tag("unit")
@DisplayName("HRM report display and mutation actions unit tests")
class HrmReportActionsUnitTest extends CarlosUnitTestBase {

    private static final ObjectMapper JSON = new ObjectMapper();

    private SecurityInfoManager securityInfoManager;
    private HRMDocumentDao hrmDocumentDao;
    private HRMDocumentToDemographicDao hrmDocumentToDemographicDao;
    private HRMDocumentToProviderDao hrmDocumentToProviderDao;
    private HRMDocumentCommentDao hrmDocumentCommentDao;
    private HRMCategoryDao hrmCategoryDao;
    private HrmReportSubClassAssignmentRepository subClassRepo;
    private HrmFacilitySubClassRuleRepository facilityRuleRepo;
    private DemographicDao demographicDao;
    private ProviderDao providerDao;
    private HrmProviderRoutingService hrmProviderRoutingService;
    private MrpRoutingService mrpRoutingService;
    private HrmVersionService hrmVersionService;
    private PlatformTransactionManager transactionManager;

    private HrmReportDisplayViewModelAssembler assembler;
    private HrmReportDisplay2Action displayAction;
    private HrmReportMutationService mutationService;
    private HrmReportMutation2Action mutationAction;

    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private MockedStatic<ServletActionContext> servletCtx;
    private LoggedInInfo loggedInInfo;

    @BeforeEach
    void setUp() {
        securityInfoManager = mock(SecurityInfoManager.class);
        hrmDocumentDao = mock(HRMDocumentDao.class);
        hrmDocumentToDemographicDao = mock(HRMDocumentToDemographicDao.class);
        hrmDocumentToProviderDao = mock(HRMDocumentToProviderDao.class);
        hrmDocumentCommentDao = mock(HRMDocumentCommentDao.class);
        hrmCategoryDao = mock(HRMCategoryDao.class);
        subClassRepo = mock(HrmReportSubClassAssignmentRepository.class);
        facilityRuleRepo = mock(HrmFacilitySubClassRuleRepository.class);
        demographicDao = mock(DemographicDao.class);
        providerDao = mock(ProviderDao.class);
        hrmProviderRoutingService = mock(HrmProviderRoutingService.class);
        mrpRoutingService = mock(MrpRoutingService.class);
        hrmVersionService = mock(HrmVersionService.class);
        transactionManager = mock(PlatformTransactionManager.class);
        when(transactionManager.getTransaction(any(TransactionDefinition.class)))
                .thenAnswer(inv -> new SimpleTransactionStatus());

        assembler = new HrmReportDisplayViewModelAssembler(
                securityInfoManager, hrmDocumentDao, hrmDocumentToDemographicDao,
                hrmDocumentToProviderDao, hrmDocumentCommentDao, hrmCategoryDao,
                subClassRepo, facilityRuleRepo, demographicDao, providerDao, hrmVersionService);
        displayAction = new HrmReportDisplay2Action(
                securityInfoManager, hrmDocumentDao, hrmDocumentToDemographicDao, assembler);

        mutationService = new HrmReportMutationService(
                securityInfoManager, hrmDocumentDao, hrmDocumentToDemographicDao,
                hrmDocumentToProviderDao, hrmDocumentCommentDao, hrmCategoryDao,
                subClassRepo, demographicDao, providerDao,
                hrmProviderRoutingService, mrpRoutingService, transactionManager);
        mutationAction = new HrmReportMutation2Action(securityInfoManager, mutationService);

        request = new MockHttpServletRequest("GET", "/hospitalReportManager/Display");
        request.setContextPath("/carlos");
        request.addPreferredLocale(Locale.CANADA);
        response = new MockHttpServletResponse();

        loggedInInfo = mock(LoggedInInfo.class);
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn("999998");
        when(loggedInInfo.getIp()).thenReturn("127.0.0.1");
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), loggedInInfo);

        servletCtx = mockStatic(ServletActionContext.class);
        servletCtx.when(ServletActionContext::getRequest).thenReturn(request);
        servletCtx.when(ServletActionContext::getResponse).thenReturn(response);
    }

    @AfterEach
    void tearDown() {
        servletCtx.close();
    }

    @Test
    void shouldReturnNoneQuietly_whenDisplayIncludedWithoutReadPrivilege() throws Exception {
        request.setAttribute(RequestDispatcher.INCLUDE_REQUEST_URI, "/documentManager/inboxManage");
        request.setParameter("id", "99");
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_hrm", "r", null)).thenReturn(false);

        assertThat(displayAction.execute()).isEqualTo(ActionSupport.NONE);
        verifyNoInteractions(hrmDocumentDao);
    }

    @Test
    void shouldRejectStandaloneWithSecurityException_evenWhenInboxInlineSpoofed() {
        request.setParameter("id", "99");
        request.setParameter("inboxInline", "true");
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_hrm", "r", null)).thenReturn(false);

        assertThatThrownBy(displayAction::execute)
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("_hrm");
    }

    @Test
    void shouldRenderInlineRefusalBeforeReadingDocument_whenDisplayIncludedForLockedPatient() throws Exception {
        request.setAttribute(RequestDispatcher.INCLUDE_REQUEST_URI, "/documentManager/inboxManage");
        request.setParameter("id", "99");
        request.setParameter("inboxInline", "true");
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_hrm", "r", null)).thenReturn(true);
        HRMDocumentToDemographic link = new HRMDocumentToDemographic();
        link.setDemographicNo(4242);
        when(hrmDocumentToDemographicDao.findByHrmDocumentId(99)).thenReturn(List.of(link));
        when(securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, 4242)).thenReturn(false);

        assertThat(displayAction.execute()).isEqualTo(HrmReportDisplay2Action.RESULT_DISPLAY);
        HrmReportDisplayViewModel vm = (HrmReportDisplayViewModel) request.getAttribute(HrmReportDisplay2Action.VIEW_MODEL_ATTR);
        assertThat(vm.accessRefused()).isTrue();
        verifyNoInteractions(hrmDocumentDao);
    }

    @Test
    void shouldNotMarkViewed_whenXmlReportCannotBeParsed() throws Exception {
        request.setParameter("id", "99");
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_hrm", "r", null)).thenReturn(true);
        when(hrmDocumentToDemographicDao.findByHrmDocumentId(99)).thenReturn(List.of());
        HRMDocument doc = new HRMDocument();
        doc.setId(99);
        doc.setReportFile("missing.xml");
        when(hrmDocumentDao.find(99)).thenReturn(doc);

        try (MockedStatic<HRMReportParser> parser = mockStatic(HRMReportParser.class)) {
            parser.when(() -> HRMReportParser.parseReport(loggedInInfo, "missing.xml")).thenReturn(null);

            assertThat(displayAction.execute()).isEqualTo(HrmReportDisplay2Action.RESULT_DISPLAY);
            HrmReportDisplayViewModel vm =
                    (HrmReportDisplayViewModel) request.getAttribute(HrmReportDisplay2Action.VIEW_MODEL_ATTR);
            assertThat(vm.reportParsed()).isFalse();
            verify(hrmDocumentToProviderDao, never()).merge(any());
        }
    }

    @Test
    void shouldClassifyVersionedExtensionsAndResolveDefaultCategory_whenDisplaySucceeds() throws Exception {
        assertThat(HrmReportDisplayViewModelAssembler.classifyMediaPreviewKind(true, "PDF 1.4"))
                .isEqualTo(HrmReportDisplayViewModel.PREVIEW_PDF);
        assertThat(HrmReportDisplayViewModelAssembler.classifyMediaPreviewKind(true, "PDF/A"))
                .isEqualTo(HrmReportDisplayViewModel.PREVIEW_PDF);
        assertThat(HrmReportDisplayViewModelAssembler.classifyMediaPreviewKind(true, ".jpg"))
                .isEqualTo(HrmReportDisplayViewModel.PREVIEW_IMAGE);
        assertThat(HrmReportDisplayViewModelAssembler.classifyMediaPreviewKind(true, ".rtf"))
                .isEqualTo(HrmReportDisplayViewModel.PREVIEW_DOWNLOAD);

        request.setParameter("id", "99");
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_hrm", "r", null)).thenReturn(true);
        when(hrmDocumentToDemographicDao.findByHrmDocumentId(99)).thenReturn(List.of());
        when(hrmDocumentToDemographicDao.findByHrmDocumentId(100)).thenReturn(List.of());
        HRMDocumentToDemographic lockedLink = new HRMDocumentToDemographic();
        lockedLink.setDemographicNo(8888);
        when(hrmDocumentToDemographicDao.findByHrmDocumentId(101)).thenReturn(List.of(lockedLink));
        when(securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, 8888)).thenReturn(false);

        HRMDocument doc99 = new HRMDocument();
        doc99.setId(99);
        doc99.setParentReport(100);
        doc99.setReportFile("sample.xml");
        doc99.setReportHash("deadbeef");
        HRMDocument doc100 = new HRMDocument();
        doc100.setId(100);
        HRMDocument doc101 = new HRMDocument();
        doc101.setId(101);
        when(hrmDocumentDao.find(99)).thenReturn(doc99);
        when(hrmDocumentDao.findAllDocumentsWithRelationship(99)).thenReturn(List.of(doc99, doc100, doc101));
        when(hrmDocumentDao.getAllChildrenOf(99)).thenReturn(List.of());

        HRMDocumentToProvider provLink = new HRMDocumentToProvider();
        provLink.setId(10);
        provLink.setHrmDocumentId(99);
        provLink.setProviderNo("999998");
        provLink.setViewed(0);
        when(hrmDocumentToProviderDao.findByHrmDocumentIdAndProviderNo(99, "999998")).thenReturn(provLink);
        when(hrmDocumentToProviderDao.findByHrmDocumentId(99)).thenReturn(List.of(provLink));

        HRMCategory defaultCat = new HRMCategory();
        defaultCat.setId(1);
        defaultCat.setCategoryName("Default");
        when(hrmCategoryDao.findBySubClassNameMnemonic("DEFAULT")).thenReturn(defaultCat);
        when(hrmCategoryDao.findAll()).thenReturn(List.of(defaultCat));
        when(hrmVersionService.history(eq(loggedInInfo), eq(doc99), any(), any(), any()))
                .thenReturn(new HrmVersionService.History(List.of(), false));

        HRMReport parsed = mock(HRMReport.class);
        when(parsed.isBinary()).thenReturn(true);
        when(parsed.getFileExtension()).thenReturn("PDF 1.4");
        when(parsed.getFirstReportClass()).thenReturn("Consult");
        when(parsed.getAccompanyingSubclassList()).thenReturn(List.of());

        try (MockedStatic<HRMReportParser> parser = mockStatic(HRMReportParser.class)) {
            parser.when(() -> HRMReportParser.parseReport(loggedInInfo, "sample.xml")).thenReturn(parsed);

            assertThat(displayAction.execute()).isEqualTo(HrmReportDisplay2Action.RESULT_DISPLAY);
            HrmReportDisplayViewModel vm =
                    (HrmReportDisplayViewModel) request.getAttribute(HrmReportDisplay2Action.VIEW_MODEL_ATTR);
            assertThat(vm.reportParsed()).isTrue();
            assertThat(vm.notMostCurrentVersion()).isTrue();
            assertThat(vm.mediaPreviewKind()).isEqualTo(HrmReportDisplayViewModel.PREVIEW_PDF);
            assertThat(vm.activeCategory().name()).isEqualTo("Default");
            // Locked sibling doc101 must be filtered out by HRMReportAccess.listFilter.
            assertThat(vm.relatedReports()).extracting(HrmReportDisplayViewModel.RelatedReportItem::id)
                    .containsExactly(99, 100);
            assertThat(vm.relatedReports().get(0).current()).isTrue();
            assertThat(provLink.getViewed()).isEqualTo(1);
            verify(hrmDocumentToProviderDao).merge(provLink);
        }
    }

    @Test
    void shouldRejectBlankCommentWith400_whenAddCommentCalled() throws Exception {
        request.setMethod("POST");
        request.setParameter("method", "addComment");
        request.setParameter("reportId", "77");
        request.setParameter("comment", "   ");
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_hrm", "w", null)).thenReturn(true);

        assertThat(mutationAction.execute()).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(400);
        JsonNode body = JSON.readTree(response.getContentAsString());
        assertThat(body.get("success").asBoolean()).isFalse();
        verifyNoInteractions(hrmDocumentCommentDao);
    }

    @Test
    void shouldUseReadCommittedIsolationAndBulkDeleteWithUnclaimedPlaceholder_whenRemovingLastProvider() throws Exception {
        request.setMethod("POST");
        request.setParameter("method", "removeProvider");
        request.setParameter("providerMappingId", "301");
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_hrm", "w", null)).thenReturn(true);

        HRMDocument doc = new HRMDocument();
        doc.setId(77);
        when(hrmDocumentDao.findForUpdate(77)).thenReturn(doc);
        when(hrmDocumentToDemographicDao.findByHrmDocumentId(77)).thenReturn(List.of());
        HRMDocumentToProvider mapping = new HRMDocumentToProvider();
        mapping.setId(301);
        mapping.setHrmDocumentId(77);
        mapping.setProviderNo("999998");
        when(hrmDocumentToProviderDao.find(301)).thenReturn(mapping);
        when(hrmDocumentToProviderDao.findByHrmDocumentId(77)).thenReturn(List.of());

        assertThat(mutationAction.execute()).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(200);
        ArgumentCaptor<TransactionDefinition> txDef = ArgumentCaptor.forClass(TransactionDefinition.class);
        verify(transactionManager).getTransaction(txDef.capture());
        assertThat(txDef.getValue().getIsolationLevel()).isEqualTo(TransactionDefinition.ISOLATION_READ_COMMITTED);
        verify(hrmDocumentToProviderDao).deleteById(301);
        ArgumentCaptor<HRMDocumentToProvider> persistedCap = ArgumentCaptor.forClass(HRMDocumentToProvider.class);
        verify(hrmDocumentToProviderDao).persist(persistedCap.capture());
        HRMDocumentToProvider persisted = persistedCap.getValue();
        assertThat(persisted.getHrmDocumentId()).isEqualTo(77);
        assertThat(persisted.getProviderNo()).isEqualTo(HrmProviderRoutingService.UNCLAIMED_PROVIDER_NO);
        assertThat(persisted.getSignedOff()).isEqualTo(0);
    }

    @Test
    void shouldVerifyOwnershipBeforeDeactivation_whenMakeActiveSubClassCalled() throws Exception {
        request.setMethod("POST");
        request.setParameter("method", "makeActiveSubClass");
        request.setParameter("reportId", "77");
        request.setParameter("subClassId", "900");
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_hrm", "w", null)).thenReturn(true);

        HRMDocument doc = new HRMDocument();
        doc.setId(77);
        when(hrmDocumentDao.findForUpdate(77)).thenReturn(doc);
        when(hrmDocumentToDemographicDao.findByHrmDocumentId(77)).thenReturn(List.of());
        HRMDocumentSubClass foreignSubClass = new HRMDocumentSubClass();
        foreignSubClass.setId(900);
        foreignSubClass.setHrmDocumentId(999);
        when(subClassRepo.find(900)).thenReturn(foreignSubClass);

        assertThat(mutationAction.execute()).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(400);
        verify(subClassRepo, never()).deactivateAllForDocument(anyInt());
    }

    @Test
    void shouldPromoteEarliestChildAndClearSelfParent_whenMakeIndependentCalled() throws Exception {
        request.setMethod("POST");
        request.setParameter("method", "makeIndependent");
        request.setParameter("reportId", "10");
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_hrm", "w", null)).thenReturn(true);

        HRMDocument root = new HRMDocument();
        root.setId(10);
        root.setParentReport(10); // self-parent guard
        HRMDocument child1 = new HRMDocument();
        child1.setId(11);
        child1.setParentReport(10);
        HRMDocument child2 = new HRMDocument();
        child2.setId(12);
        child2.setParentReport(10);

        when(hrmDocumentDao.findForUpdate(10)).thenReturn(root);
        when(hrmDocumentToDemographicDao.findByHrmDocumentId(10)).thenReturn(List.of());
        when(hrmDocumentDao.getAllChildrenOf(10)).thenReturn(List.of(child1, child2));

        assertThat(mutationAction.execute()).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(root.getParentReport()).isNull();
        assertThat(child1.getParentReport()).isNull();
        assertThat(child2.getParentReport()).isEqualTo(11);
    }

    @Test
    void shouldReturnProvidersExcludingUnclaimed_whenAssignDemographicSucceeds() throws Exception {
        request.setMethod("POST");
        request.setParameter("method", "assignDemographic");
        request.setParameter("reportId", "77");
        request.setParameter("demographicNo", "4242");
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_hrm", "w", null)).thenReturn(true);
        when(securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, 4242)).thenReturn(true);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_demographic", "r", "4242")).thenReturn(true);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_hrm", "r", "4242")).thenReturn(true);

        Demographic demo = new Demographic();
        demo.setDemographicNo(4242);
        when(demographicDao.getDemographicById(4242)).thenReturn(demo);
        HRMDocument doc = new HRMDocument();
        doc.setId(77);
        when(hrmDocumentDao.findForUpdate(77)).thenReturn(doc);
        when(hrmDocumentToDemographicDao.findByHrmDocumentId(77)).thenReturn(List.of());
        when(mrpRoutingService.routeMatchedHrmToMrp(77, 4242, "999998")).thenReturn(true);

        HRMDocumentToProvider realProv = new HRMDocumentToProvider();
        realProv.setId(50);
        realProv.setProviderNo("100");
        realProv.setSignedOff(0);
        HRMDocumentToProvider unclaimed = new HRMDocumentToProvider();
        unclaimed.setId(51);
        unclaimed.setProviderNo("-1");
        when(hrmDocumentToProviderDao.findByHrmDocumentId(77)).thenReturn(List.of(realProv, unclaimed));
        Provider p100 = new Provider();
        p100.setFirstName("FAKE-Jane");
        p100.setLastName("FAKE-Doctor");
        when(providerDao.getProvider("100")).thenReturn(p100);

        assertThat(mutationAction.execute()).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(200);
        JsonNode body = JSON.readTree(response.getContentAsString());
        assertThat(body.get("success").asBoolean()).isTrue();
        assertThat(body.get("mrpRouted").asBoolean()).isTrue();
        assertThat(body.get("providers")).hasSize(1);
        assertThat(body.get("providers").get(0).get("id").asInt()).isEqualTo(50);
    }

    @Test
    void shouldRenderScriptletFreeReportAndDocListJspsWithDomContracts_inTomcat(@TempDir Path tempDir)
            throws Exception {
        HrmReportDisplayViewModel reportVm = new HrmReportDisplayViewModel(
                99, false, false, false, true, true, true,
                HrmReportDisplayViewModel.PREVIEW_PDF, "PDF 1.4", "abc123hash", List.of(),
                "2026-10-15 10:00", "2026-10-15 10:05", "Consult", "Cardiology",
                "Dr. FAKE-Author", "FAC1", "RPT1", "Hospital A", "Chest pain consult",
                "FAKE-Doe, John", "1980-01-01", "1234567890", "M", "123 Main St", "555-0100",
                "4242", "FAKE-Doe, John",
                List.of(new HrmReportDisplayViewModel.AssignedProviderItem(10, "999998", "Dr. FAKE-One", false, "")),
                List.of(),
                new HrmReportDisplayViewModel.CategoryItem(1, "Cardiology"),
                List.of(new HrmReportDisplayViewModel.CategoryItem(1, "Cardiology")),
                List.of(), List.of(),
                List.of(new HrmReportDisplayViewModel.CommentItem(501, "Dr. FAKE-One", "Reviewed", "2026-10-15 11:00")),
                List.of(
                        new HrmReportDisplayViewModel.RelatedReportItem(99, "2026-10-15", "2026-10-15", true),
                        new HrmReportDisplayViewModel.RelatedReportItem(100, "2026-10-16", "2026-10-16", false)),
                List.of(),
                new HrmVersionService.History(
                        List.of(new HrmVersionService.Version(98, "2026-10-01", "2026-10-01", "Report: 2026-10-01")),
                        true),
                false, "2026-12-18", HRMDocument.DESCRIPTION_MAX_LENGTH);

        HrmDocumentListViewModel docListVm = new HrmDocumentListViewModel(
                "4242", "report_date", false,
                List.of(new HrmDocumentListViewModel.HrmDocumentListRow(
                        "99", "Consult", "Chest pain", "F", "2026-10-15", "2026-10-15", "Cardiology", "Consult/Cardio", "98")));

        try (JspRenderServer server = JspRenderServer.builder(tempDir)
                .jsp("/WEB-INF/jsp/hospitalReportManager/displayHRMReport.jsp")
                .jsp("/WEB-INF/jsp/hospitalReportManager/displayHRMDocList.jsp")
                .grantRole("doctor", "x")
                .start()) {

            Document reportHtml = server.render("/WEB-INF/jsp/hospitalReportManager/displayHRMReport.jsp", req -> {
                req.getSession().setAttribute("userrole", "doctor");
                req.getSession().setAttribute("user", "999998");
                req.setAttribute(HrmReportDisplay2Action.VIEW_MODEL_ATTR, reportVm);
            }).assertOk().document();

            assertThat(reportHtml.selectFirst("html").attr("lang")).isNotBlank();
            assertThat(reportHtml.getElementById("hrmdoc_99")).isNotNull();
            assertThat(reportHtml.getElementById("msgBtn_99")).isNotNull();
            assertThat(reportHtml.getElementById("mainTickler_99")).isNotNull();
            assertThat(reportHtml.getElementById("mainEchart_99")).isNotNull();
            assertThat(reportHtml.getElementById("mainMaster_99")).isNotNull();
            assertThat(reportHtml.getElementById("mainApptHistory_99")).isNotNull();
            assertThat(reportHtml.getElementById("descriptionField_99_hrm").attr("data-max-code-points")).isEqualTo("255");
            assertThat(reportHtml.getElementById("descriptionField_99_hrm").hasAttr("maxlength")).isFalse();
            assertThat(reportHtml.getElementById("commentBox").text()).contains("Displaying 1 comment");
            assertThat(reportHtml.getElementById("commentBox").text()).contains("(Delete this comment)");
            assertThat(reportHtml.select("iframe[src*=disposition=inline]")).hasSize(1);
            assertThat(reportHtml.select("#chooseCategory_99 #categorystatus99")).isEmpty();
            assertThat(reportHtml.select("#showCategory_99 #categorystatus99")).isEmpty();
            assertThat(reportHtml.getElementById("categorystatus99")).isNotNull();
            assertThat(reportHtml.select("#similarNotice99 a")).hasSize(2); // sibling [100] + (Make Independent); self [99] is non-clickable
            assertThat(reportHtml.select("#duplicatesMessage [role=alert]")).isNotEmpty();
            assertThat(reportHtml.html()).doesNotContain("function popupPatient(")
                    .doesNotContain("window.popupPatient =")
                    .doesNotContain("window.popupPage =");

            Document listHtml = server.render("/WEB-INF/jsp/hospitalReportManager/displayHRMDocList.jsp", req -> {
                req.getSession().setAttribute("userrole", "doctor");
                req.getSession().setAttribute("user", "999998");
                req.setAttribute(io.github.carlos_emr.carlos.hospitalReportManager.gate.ViewHRMDocList2Action.VIEW_MODEL_ATTR,
                        docListVm);
            }).assertOk().document();

            assertThat(listHtml.selectFirst("html").attr("lang")).isNotBlank();
            assertThat(listHtml.getElementById("tblHRM")).isNotNull();
            assertThat(listHtml.select("#tblHRM tbody a").first().attr("onclick"))
                    .contains("/hospitalReportManager/Display?id=99&");
        }
    }
}
