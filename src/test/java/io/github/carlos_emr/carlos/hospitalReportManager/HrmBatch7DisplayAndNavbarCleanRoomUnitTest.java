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
package io.github.carlos_emr.carlos.hospitalReportManager;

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
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.OscarLogDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.encounter.pageUtil.EctDisplayHRM2Action;
import io.github.carlos_emr.carlos.encounter.pageUtil.EctSessionBean;
import io.github.carlos_emr.carlos.encounter.pageUtil.NavBarDisplayDAO;
import io.github.carlos_emr.carlos.hospitalReportManager.HRMReport.AccompanyingObservation;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMCategoryDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentCommentDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToDemographicDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToProviderDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HrmFacilitySubClassRuleRepository;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HrmReportSubClassAssignmentRepository;
import io.github.carlos_emr.carlos.hospitalReportManager.gate.ViewHRMDocList2Action;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMCategory;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocument;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentComment;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentSubClass;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToDemographic;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToProvider;
import io.github.carlos_emr.carlos.hospitalReportManager.view.HrmDocumentListViewModel;
import io.github.carlos_emr.carlos.hospitalReportManager.view.HrmDocumentListViewModel.HrmDocumentListRow;
import io.github.carlos_emr.carlos.hospitalReportManager.view.HrmReportDisplay2Action;
import io.github.carlos_emr.carlos.hospitalReportManager.view.HrmReportDisplayRequest;
import io.github.carlos_emr.carlos.hospitalReportManager.view.HrmReportDisplayViewModel;
import io.github.carlos_emr.carlos.hospitalReportManager.view.HrmReportDisplayViewModel.AssignedProviderRow;
import io.github.carlos_emr.carlos.hospitalReportManager.view.HrmReportDisplayViewModel.BinaryPreviewKind;
import io.github.carlos_emr.carlos.hospitalReportManager.view.HrmReportDisplayViewModel.CategoryChoiceRow;
import io.github.carlos_emr.carlos.hospitalReportManager.view.HrmReportDisplayViewModel.CommentRow;
import io.github.carlos_emr.carlos.hospitalReportManager.view.HrmReportDisplayViewModel.RelatedReportRow;
import io.github.carlos_emr.carlos.hospitalReportManager.view.HrmReportDisplayViewModel.VersionHistoryRow;
import io.github.carlos_emr.carlos.hospitalReportManager.view.HrmReportDisplayViewModelAssembler;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.RequestDispatcher;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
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

/**
 * Clean-room unit and embedded-Tomcat JSP render tests for Batch 7:
 * {@link EctDisplayHRM2Action}, {@link HrmReportDisplay2Action},
 * {@link HrmReportDisplayViewModelAssembler}, {@code displayHRMDocList.jsp}, and
 * {@code displayHRMReport.jsp}.
 *
 * @since 2026-12-19
 */
@Tag("unit")
@Tag("hrm")
@DisplayName("Batch 7 HRM display, navbar, and rendered JSP clean-room tests")
class HrmBatch7DisplayAndNavbarCleanRoomUnitTest extends CarlosUnitTestBase {

    private SecurityInfoManager securityInfoManager;
    private OscarLogDao oscarLogDao;
    private HRMDocumentDao hrmDocumentDao;
    private HRMDocumentToDemographicDao hrmDocumentToDemographicDao;
    private HRMDocumentToProviderDao hrmDocumentToProviderDao;
    private HRMDocumentCommentDao hrmDocumentCommentDao;
    private HRMCategoryDao hrmCategoryDao;
    private HrmReportSubClassAssignmentRepository subClassAssignmentRepository;
    private HrmFacilitySubClassRuleRepository facilitySubClassRuleRepository;
    private DemographicDao demographicDao;
    private ProviderDao providerDao;
    private HrmVersionService hrmVersionService;
    private HrmReportDisplayViewModelAssembler assembler;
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
        subClassAssignmentRepository = mock(HrmReportSubClassAssignmentRepository.class);
        facilitySubClassRuleRepository = mock(HrmFacilitySubClassRuleRepository.class);
        demographicDao = mock(DemographicDao.class);
        providerDao = mock(ProviderDao.class);
        hrmVersionService = mock(HrmVersionService.class);

        registerMock(SecurityInfoManager.class, securityInfoManager);
        registerMock(OscarLogDao.class, oscarLogDao);
        registerMock(HRMDocumentDao.class, hrmDocumentDao);
        registerMock(HRMDocumentToDemographicDao.class, hrmDocumentToDemographicDao);
        registerMock(HRMDocumentToProviderDao.class, hrmDocumentToProviderDao);

        assembler = new HrmReportDisplayViewModelAssembler(
                hrmDocumentDao,
                hrmDocumentToDemographicDao,
                hrmDocumentToProviderDao,
                hrmDocumentCommentDao,
                hrmCategoryDao,
                subClassAssignmentRepository,
                facilitySubClassRuleRepository,
                demographicDao,
                providerDao,
                hrmVersionService,
                securityInfoManager);

        request = new MockHttpServletRequest("GET", "/carlos/hospitalReportManager/Display");
        request.setContextPath("/carlos");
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

    @Test
    @DisplayName("EctDisplayHRM2Action handles malformed duplicateLabIds, null/bad dates, read/unread colors, and ViewDocList URL")
    void shouldHandleEdgeCases_inEctDisplayHrmNavbar() {
        assertThat(EctDisplayHRM2Action.earlierVersionsParameter("1,2,3")).isEqualTo("&duplicateLabIds=1,2,3");
        assertThat(EctDisplayHRM2Action.earlierVersionsParameter(",1,2")).isEmpty();
        assertThat(EctDisplayHRM2Action.earlierVersionsParameter("1,2,")).isEmpty();
        assertThat(EctDisplayHRM2Action.earlierVersionsParameter("1,,2")).isEmpty();
        assertThat(EctDisplayHRM2Action.earlierVersionsParameter("1, 2")).isEmpty();

        when(securityInfoManager.hasPrivilege(loggedInInfo, "_hrm", "r", null)).thenReturn(true);
        when(oscarLogDao.hasRead("999998", "hrm", "10")).thenReturn(false);
        when(oscarLogDao.hasRead("999998", "hrm", "11")).thenReturn(true);

        EctSessionBean bean = new EctSessionBean();
        bean.demographicNo = "4242";
        NavBarDisplayDAO dao = new NavBarDisplayDAO();

        HashMap<String, Object> unreadDoc = new HashMap<>();
        unreadDoc.put("id", 10);
        unreadDoc.put("name", "FAKE Unread & <Tag>");
        unreadDoc.put("report_date", null);
        unreadDoc.put("duplicateLabIds", "8,9");

        HashMap<String, Object> readDoc = new HashMap<>();
        readDoc.put("id", 11);
        readDoc.put("name", "");
        readDoc.put("report_type", "FAKE Consult");
        readDoc.put("report_date", "not-a-date");

        ArrayList<HashMap<String, ? extends Object>> docs = new ArrayList<>();
        docs.add(unreadDoc);
        docs.add(readDoc);

        EctDisplayHRM2Action action = spy(new EctDisplayHRM2Action());
        doReturn("HRM Documents").when(action).getText("encounter.Index.msgHRMDocuments");

        try (MockedStatic<HRMUtil> hrmUtilMock = mockStatic(HRMUtil.class)) {
            hrmUtilMock.when(() -> HRMUtil.listHRMDocuments(loggedInInfo, "report_date", false, "4242", true))
                    .thenReturn(docs);

            assertThat(action.getInfo(bean, request, dao)).isTrue();
        }

        assertThat(dao.getLeftHeading()).isEqualTo("HRM Documents");
        assertThat(dao.getLeftURL()).contains("/carlos/hospitalReportManager/ViewDocList?demographic_no=4242");
        assertThat(dao.numItems()).isEqualTo(2);
        assertThat(dao.getItem(0).getBgColour()).isEqualTo("#FF6600");
        assertThat(dao.getItem(0).getTitle()).contains("&lt;Tag&gt;").doesNotContain("<Tag>");
        assertThat(dao.getItem(0).getLinkTitle()).isEqualTo("FAKE Unread & <Tag>");
        assertThat(dao.getItem(0).getURL())
                .contains("/carlos/hospitalReportManager/Display?id=10&segmentID=10&demographicNo=4242&duplicateLabIds=8,9");
        assertThat(dao.getItem(1).getBgColour()).isEqualTo("#FFFFFF");
        assertThat(dao.getItem(1).getLinkTitle()).isEqualTo("FAKE Consult");
    }

    @Test
    @DisplayName("HrmReportDisplay2Action refuses spoofed inboxInline=true on direct request and renders inline refusal only on INCLUDE_REQUEST_URI")
    void shouldUseServerSideIncludeAttributeOnly_forLockoutAndMissingIdRefusals() throws Exception {
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_hrm", SecurityInfoManager.READ, null)).thenReturn(true);
        HRMDocumentToDemographic lockedLink = new HRMDocumentToDemographic();
        lockedLink.setDemographicNo(4242);
        when(hrmDocumentToDemographicDao.findByHrmDocumentId(99)).thenReturn(List.of(lockedLink));
        when(securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, 4242)).thenReturn(false);

        HrmReportDisplay2Action action = new HrmReportDisplay2Action(
                securityInfoManager, hrmDocumentDao, hrmDocumentToDemographicDao, hrmDocumentToProviderDao, assembler);

        // Client spoofing inboxInline=true on a direct request MUST STILL throw SecurityException
        request.setParameter("id", "99");
        request.setParameter("inboxInline", "true");
        assertThatThrownBy(action::execute).isInstanceOf(SecurityException.class);

        // True server-side include renders accessRefused ViewModel cleanly
        request.setAttribute(RequestDispatcher.INCLUDE_REQUEST_URI, "/carlos/oscarMDS/Page");
        assertThat(action.execute()).isEqualTo(HrmReportDisplay2Action.RESULT_DISPLAY);
        HrmReportDisplayViewModel vm = (HrmReportDisplayViewModel) request.getAttribute(HrmReportDisplay2Action.VIEW_MODEL_ATTR);
        assertThat(vm.accessRefused()).isTrue();
        assertThat(vm.inboxInline()).isTrue();

        // Missing/invalid ID: standalone sends 404, include returns NONE without 404
        MockHttpServletRequest badIdStandalone = new MockHttpServletRequest("GET", "/carlos/hospitalReportManager/Display");
        badIdStandalone.setParameter("id", "not-a-number");
        LoggedInInfo.setLoggedInInfoIntoSession(badIdStandalone.getSession(), loggedInInfo);
        MockHttpServletResponse badIdResponse = new MockHttpServletResponse();
        servletActionContextMock.when(ServletActionContext::getRequest).thenReturn(badIdStandalone);
        servletActionContextMock.when(ServletActionContext::getResponse).thenReturn(badIdResponse);
        assertThat(action.execute()).isEqualTo(ActionSupport.NONE);
        assertThat(badIdResponse.getStatus()).isEqualTo(404);

        MockHttpServletRequest badIdIncluded = new MockHttpServletRequest("GET", "/carlos/hospitalReportManager/Display");
        badIdIncluded.setAttribute(RequestDispatcher.INCLUDE_REQUEST_URI, "/carlos/oscarMDS/Page");
        badIdIncluded.setParameter("id", "not-a-number");
        LoggedInInfo.setLoggedInInfoIntoSession(badIdIncluded.getSession(), loggedInInfo);
        MockHttpServletResponse badIdIncludedResponse = new MockHttpServletResponse();
        servletActionContextMock.when(ServletActionContext::getRequest).thenReturn(badIdIncluded);
        servletActionContextMock.when(ServletActionContext::getResponse).thenReturn(badIdIncludedResponse);
        assertThat(action.execute()).isEqualTo(ActionSupport.NONE);
        assertThat(badIdIncludedResponse.getStatus()).isEqualTo(200);
    }

    @Test
    @DisplayName("HrmReportDisplay2Action marks viewed=1 and logs READ audit ONLY after parseReport succeeds")
    void shouldMarkViewedAndAuditOnlyAfterSuccessfulParse() throws Exception {
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_hrm", SecurityInfoManager.READ, null)).thenReturn(true);
        when(hrmDocumentToDemographicDao.findByHrmDocumentId(55)).thenReturn(List.of());

        HRMDocument doc = new HRMDocument();
        doc.setId(55);
        doc.setReportFile("fake-report-55.xml");
        doc.setReportHash("hash55");
        doc.setSourceFacility("DEMO");
        when(hrmDocumentDao.find(55)).thenReturn(doc);

        HRMDocumentToProvider providerRow = new HRMDocumentToProvider();
        providerRow.setId(101);
        providerRow.setHrmDocumentId(55);
        providerRow.setProviderNo("999998");
        providerRow.setViewed(0);
        providerRow.setSignedOff(0);
        when(hrmDocumentToProviderDao.findByHrmDocumentIdAndProviderNoList(55, "999998")).thenReturn(List.of(providerRow));
        when(hrmDocumentToProviderDao.findByHrmDocumentId(55)).thenReturn(List.of(providerRow));
        when(hrmDocumentDao.findChildrenOfParent(55)).thenReturn(List.of());

        HrmReportDisplay2Action action = new HrmReportDisplay2Action(
                securityInfoManager, hrmDocumentDao, hrmDocumentToDemographicDao, hrmDocumentToProviderDao, assembler);
        request.setParameter("id", "55");

        // Case 1: parseReport returns null -> unparseable ViewModel, NEVER mark viewed, NEVER audit
        try (MockedStatic<HRMReportParser> parserMock = mockStatic(HRMReportParser.class)) {
            parserMock.when(() -> HRMReportParser.parseReport(loggedInInfo, "fake-report-55.xml")).thenReturn(null);

            assertThat(action.execute()).isEqualTo(HrmReportDisplay2Action.RESULT_DISPLAY);
            HrmReportDisplayViewModel vm =
                    (HrmReportDisplayViewModel) request.getAttribute(HrmReportDisplay2Action.VIEW_MODEL_ATTR);
            assertThat(vm.reportUnparseable()).isTrue();
            verify(hrmDocumentToProviderDao, never()).merge(any());
            logActionMock.verifyNoInteractions();
        }

        // Case 2: parseReport succeeds -> marks viewed=1, records LogAction READ CON_HRM audit
        HRMReport parsed = mock(HRMReport.class);
        when(parsed.isBinary()).thenReturn(false);
        when(parsed.getFirstReportTextContent()).thenReturn("FAKE clinical body");
        when(parsed.getAccompanyingObservations()).thenReturn(List.of(
                new AccompanyingObservation("X-Ray", "CXR", "FAKE Chest", null)));
        when(hrmVersionService.history(eq(loggedInInfo), eq(doc), eq(parsed), any(), eq(Locale.CANADA)))
                .thenReturn(new HrmVersionService.History(List.of(), false));

        try (MockedStatic<HRMReportParser> parserMock = mockStatic(HRMReportParser.class)) {
            parserMock.when(() -> HRMReportParser.parseReport(loggedInInfo, "fake-report-55.xml")).thenReturn(parsed);

            assertThat(action.execute()).isEqualTo(HrmReportDisplay2Action.RESULT_DISPLAY);
            assertThat(providerRow.getViewed()).isEqualTo(1);
            verify(hrmDocumentToProviderDao).merge(providerRow);
            logActionMock.verify(() -> LogAction.addLog(loggedInInfo, LogConst.READ, LogConst.CON_HRM, "55", null, null));
        }
    }

    @Test
    @DisplayName("HrmReportDisplayViewModelAssembler classifies versioned binary extensions, filters locked related reports, and tolerates nulls")
    void shouldClassifyBinaryExtensionsFilterRelatedReportsAndHandleNulls() {
        assertThat(HrmReportDisplayViewModelAssembler.classifyBinaryPreview(false, ".pdf")).isEqualTo(BinaryPreviewKind.NONE);
        assertThat(HrmReportDisplayViewModelAssembler.classifyBinaryPreview(true, ".pdf")).isEqualTo(BinaryPreviewKind.PDF);
        assertThat(HrmReportDisplayViewModelAssembler.classifyBinaryPreview(true, "pdf")).isEqualTo(BinaryPreviewKind.PDF);
        assertThat(HrmReportDisplayViewModelAssembler.classifyBinaryPreview(true, "PDF 1.4")).isEqualTo(BinaryPreviewKind.PDF);
        assertThat(HrmReportDisplayViewModelAssembler.classifyBinaryPreview(true, "PDF/A")).isEqualTo(BinaryPreviewKind.PDF);
        assertThat(HrmReportDisplayViewModelAssembler.classifyBinaryPreview(true, ".jpg")).isEqualTo(BinaryPreviewKind.IMAGE);
        assertThat(HrmReportDisplayViewModelAssembler.classifyBinaryPreview(true, "JPEG")).isEqualTo(BinaryPreviewKind.IMAGE);
        assertThat(HrmReportDisplayViewModelAssembler.classifyBinaryPreview(true, ".rtf")).isEqualTo(BinaryPreviewKind.DOWNLOAD_ONLY);
        assertThat(HrmReportDisplayViewModelAssembler.classifyBinaryPreview(true, null)).isEqualTo(BinaryPreviewKind.DOWNLOAD_ONLY);

        HRMDocument root = new HRMDocument();
        root.setId(50);
        root.setReportDate(null); // BUG-D10-05 null date safety
        root.setHrmCategoryId(2);
        root.setReportHash("deadbeef");

        HRMDocument lockedChild = new HRMDocument();
        lockedChild.setId(51);
        lockedChild.setParentReport(50);
        lockedChild.setReportDate(new Date(1000L));

        HRMDocument visibleChild = new HRMDocument();
        visibleChild.setId(52);
        visibleChild.setParentReport(50);
        visibleChild.setReportDate(new Date(2000L));

        when(hrmDocumentDao.findChildrenOfParent(50)).thenReturn(List.of(lockedChild, visibleChild));

        HRMDocumentToDemographic lockedDemoLink = new HRMDocumentToDemographic();
        lockedDemoLink.setDemographicNo(9001);
        when(hrmDocumentToDemographicDao.findByHrmDocumentId(51)).thenReturn(List.of(lockedDemoLink));
        when(hrmDocumentToDemographicDao.findByHrmDocumentId(52)).thenReturn(List.of());
        when(hrmDocumentToDemographicDao.findByHrmDocumentId(50)).thenReturn(List.of());
        when(securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, 9001)).thenReturn(false);

        HRMCategory cat = new HRMCategory();
        cat.setId(2);
        cat.setCategoryName("Radiology");
        when(hrmCategoryDao.find(2)).thenReturn(cat);
        when(hrmCategoryDao.listAllOrdered()).thenReturn(List.of(cat));

        HRMDocumentSubClass subClass = new HRMDocumentSubClass();
        subClass.setId(7);
        subClass.setSubClass("X-Ray");
        subClass.setSubClassDateTime(null); // BUG-D10-05 null date safety
        when(subClassAssignmentRepository.findByDocumentId(50)).thenReturn(List.of(subClass));

        HRMDocumentComment liveComment = new HRMDocumentComment();
        liveComment.setId(1);
        liveComment.setProviderNo("999998");
        liveComment.setComment("FAKE live comment");
        liveComment.setDeleted(false);
        HRMDocumentComment deletedComment = new HRMDocumentComment();
        deletedComment.setId(2);
        deletedComment.setProviderNo("999998");
        deletedComment.setComment("FAKE hidden comment");
        deletedComment.setDeleted(true);
        when(hrmDocumentCommentDao.getCommentsForDocument(50)).thenReturn(List.of(liveComment, deletedComment));

        Provider prov = new Provider();
        prov.setProviderNo("999998");
        prov.setFirstName("FAKE");
        prov.setLastName("Doctor");
        when(providerDao.getProvider("999998")).thenReturn(prov);

        Demographic demo = new Demographic();
        demo.setDemographicNo(4242);
        demo.setFirstName("FAKE");
        demo.setLastName("Patient");
        when(demographicDao.getDemographicById(4242)).thenReturn(demo);

        HRMReport parsed = mock(HRMReport.class);
        when(parsed.isBinary()).thenReturn(true);
        when(parsed.getFileExtension()).thenReturn("PDF 1.4");
        when(parsed.getAccompanyingObservations()).thenReturn(List.of());

        when(hrmVersionService.history(eq(loggedInInfo), eq(root), eq(parsed), eq("49"), eq(Locale.CANADA)))
                .thenReturn(new HrmVersionService.History(
                        List.of(new HrmVersionService.Version(49, "Unknown date", "2026-01-01", "Report: Unknown date")),
                        true));

        HRMDocumentToDemographic ownDemoLink = new HRMDocumentToDemographic();
        ownDemoLink.setDemographicNo(4242);
        HrmReportDisplayRequest req = new HrmReportDisplayRequest(50, "4242", "49", false, true, "999998", "N");

        HrmReportDisplayViewModel vm = assembler.assemble(
                loggedInInfo, req, root, parsed, List.of(ownDemoLink), Locale.CANADA);

        assertThat(vm.binaryPreviewKind()).isEqualTo(BinaryPreviewKind.PDF);
        assertThat(vm.downloadHash()).isEqualTo("deadbeef");
        assertThat(vm.assignedCategoryName()).isEqualTo("Radiology");
        assertThat(vm.notLatestVersion()).isTrue();
        assertThat(vm.relatedReports()).extracting(RelatedReportRow::id).containsExactly(50, 52);
        assertThat(vm.relatedReports().get(0).currentReport()).isTrue();
        assertThat(vm.relatedReports().get(1).currentReport()).isFalse();
        assertThat(vm.comments()).extracting(CommentRow::commentText).containsExactly("FAKE live comment");
        assertThat(vm.versionHistoryIncomplete()).isTrue();
        assertThat(vm.versionHistory()).hasSize(1);
    }

    @Test
    @DisplayName("displayHRMDocList.jsp renders 7 columns, #tblHRM DataTable config, and single-escaped Display links")
    void shouldRenderDisplayHrmDocListJspWithoutDoubleEscaping(@org.junit.jupiter.api.io.TempDir Path tempDir) throws Exception {
        HrmDocumentListViewModel vm = new HrmDocumentListViewModel(
                "4242", "report_date", false,
                List.of(new HrmDocumentListRow(
                        "55", "Diagnostic Imaging", "FAKE <script>desc</script>", "S",
                        "2026-10-15", "2026-10-15 12:00:00", "Radiology", "DI / X-Ray", "51,52")));

        try (JspRenderServer server = JspRenderServer.builder(tempDir)
                .jsp("/WEB-INF/jsp/hospitalReportManager/displayHRMDocList.jsp")
                .start()) {
            JspRenderServer.RenderedPage rendered = server.render(
                    "/WEB-INF/jsp/hospitalReportManager/displayHRMDocList.jsp",
                    req -> req.setAttribute(ViewHRMDocList2Action.VIEW_MODEL_ATTR, vm))
                    .assertOk();

            String html = rendered.body();
            assertThat(html).contains("<html lang=");
            assertThat(html).contains("id=\"tblHRM\"");
            assertThat(html).contains("order: []");
            assertThat(html).contains("onclick=\"return openHrmReportWindow('/carlos/hospitalReportManager/Display?id=55&amp;demographicNo=4242&amp;duplicateLabIds=51%2C52');\"");
            assertThat(html).doesNotContain("&amp;amp;");
            assertThat(html).doesNotContain("<script>desc</script>");
        }
    }

    @Test
    @DisplayName("displayHRMReport.jsp renders standalone and inline contracts, live #demofind buttons, PDF iframe, and #duplicatesMessage")
    void shouldRenderDisplayHrmReportJspInStandaloneInlineAndRefusedModes(@org.junit.jupiter.api.io.TempDir Path tempDir) throws Exception {
        HrmReportDisplayViewModel standaloneVm = new HrmReportDisplayViewModel(
                false, false, false, true, 55,
                "2026-10-15 10:15:00", "2026-10-15 12:00:00",
                "Diagnostic Imaging Report", "X-Ray", "S",
                "DEMO", "FAKE-RPT-55", "Demo Radiologist", "MSG-55",
                "FAKE, Patient", "1980-01-02", "F", "0000000000", "XX",
                "123 Main St", "555-0100",
                true, "4242", "FAKE, Patient",
                false, true,
                BinaryPreviewKind.PDF, "PDF 1.4", "sha256hash55",
                "", "FAKE desc", 255, "Description is too long",
                2, "Radiology", "", "999998", "N", "2026-12-19",
                true,
                List.of(new AssignedProviderRow(301, "999998", "Doctor, FAKE", false, "")),
                List.of(),
                List.of(),
                List.of(
                        new RelatedReportRow(55, true, "2026-10-15", "Current"),
                        new RelatedReportRow(56, false, "2026-10-16", "Newer")),
                List.of(new CommentRow(701, "999998", "Doctor, FAKE", "FAKE comment body", "2026-10-15 13:00:00")),
                List.of(new CategoryChoiceRow(2, "Radiology")),
                List.of(new VersionHistoryRow(51, "Unknown date", "2026-09-01", "Report: Unknown date")));

        try (JspRenderServer server = JspRenderServer.builder(tempDir)
                .jsp("/WEB-INF/jsp/hospitalReportManager/displayHRMReport.jsp")
                .start()) {
            // Standalone mode
            JspRenderServer.RenderedPage standalone = server.render(
                    "/WEB-INF/jsp/hospitalReportManager/displayHRMReport.jsp",
                    req -> req.setAttribute(HrmReportDisplay2Action.VIEW_MODEL_ATTR, standaloneVm))
                    .assertOk();
            String html = standalone.body();
            assertThat(html).contains("<!DOCTYPE html>").contains("<html lang=");
            assertThat(html).contains("id=\"hrmdoc_55\"").contains("data-inbox-window=\"true\"");
            assertThat(html).contains("id=\"demofind55hrm\"");
            assertThat(html).contains("id=\"mainMaster_55\"").contains("id=\"mainApptHistory_55\"")
                    .contains("id=\"msgBtn_55\"").contains("id=\"mainTickler_55\"").contains("id=\"mainEchart_55\"");
            assertThat(html).contains("window.carlosHrmPopupPatient");
            assertThat(html).doesNotContain("function popupPatient(")
                    .doesNotContain("function popupPatientTickler(")
                    .doesNotContain("function popupPage(");
            assertThat(html).contains("initProviderAutocomplete");
            assertThat(html).contains("form method=\"post\" action=\"/carlos/hospitalReportManager/PrintHRMReport\"");
            assertThat(html).contains("id=\"showCategory_55\"").contains("(edit)");
            assertThat(html).contains("id=\"chooseCategory_55\" style=\"display:none;\"");
            assertThat(html).contains("id=\"descriptionField_55_hrm\"")
                    .contains("data-max-code-points=\"255\"");
            assertThat(html).contains("<iframe src=\"/carlos/hospitalReportManager/HRMDownloadFile?hash=sha256hash55&amp;disposition=inline\"");
            assertThat(html).contains("href=\"/carlos/hospitalReportManager/HRMDownloadFile?hash=sha256hash55\"");
            assertThat(html).contains("id=\"duplicatesMessage\"")
                    .contains("Unknown date")
                    .contains("role=\"alert\"");
            assertThat(html).contains("<span>#55</span>");
            assertThat(html).contains("Display?id=56\">#56</a>");
            assertThat(html).contains("Displaying 1 comment");

            // Inline mode: no <!DOCTYPE html>, no <form>, calls printHrm
            HrmReportDisplayViewModel inlineVm = new HrmReportDisplayViewModel(
                    false, false, true, false, 55,
                    "2026-10-15 10:15:00", "2026-10-15 12:00:00",
                    "Diagnostic Imaging Report", "X-Ray", "S",
                    "DEMO", "FAKE-RPT-55", "Demo Radiologist", "MSG-55",
                    "FAKE, Patient", "1980-01-02", "F", "0000000000", "XX",
                    "", "", false, "", "",
                    false, false, BinaryPreviewKind.NONE, "", "",
                    "FAKE body", "", 255, "Too long",
                    null, "", "", "", "", "2026-12-19", false,
                    List.of(), List.of(), List.of(), List.of(), List.of(), List.of(), List.of());
            JspRenderServer.RenderedPage inline = server.render(
                    "/WEB-INF/jsp/hospitalReportManager/displayHRMReport.jsp",
                    req -> req.setAttribute(HrmReportDisplay2Action.VIEW_MODEL_ATTR, inlineVm))
                    .assertOk();
            assertThat(inline.body()).doesNotContain("<!DOCTYPE html>").doesNotContain("<form");
            assertThat(inline.body()).contains("data-inbox-inline=\"true\"").contains("printHrm('55')");

            // Inline access refused mode
            JspRenderServer.RenderedPage refused = server.render(
                    "/WEB-INF/jsp/hospitalReportManager/displayHRMReport.jsp",
                    req -> req.setAttribute(
                            HrmReportDisplay2Action.VIEW_MODEL_ATTR,
                            HrmReportDisplayViewModel.refused(55, true, false)))
                    .assertOk();
            assertThat(refused.body()).contains("hrm-report-refused").doesNotContain("hrmReportContent");
        }
    }
}
