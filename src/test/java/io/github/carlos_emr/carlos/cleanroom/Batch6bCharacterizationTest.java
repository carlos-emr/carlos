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
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.app.mvc.PageRoutes;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.dao.DocumentDao;
import io.github.carlos_emr.carlos.commn.dao.InboxCategoryDao;
import io.github.carlos_emr.carlos.commn.dao.InboxCategoryDao.Counts;
import io.github.carlos_emr.carlos.commn.dao.InboxCategoryDao.Operation;
import io.github.carlos_emr.carlos.commn.dao.InboxCategoryDao.PatientCount;
import io.github.carlos_emr.carlos.commn.dao.InboxDocumentResults;
import io.github.carlos_emr.carlos.commn.dao.InboxResultsDao;
import io.github.carlos_emr.carlos.commn.dao.OscarLogDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderInboxRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.QueueDao;
import io.github.carlos_emr.carlos.commn.dao.QueueDocumentLinkDao;
import io.github.carlos_emr.carlos.commn.dao.SystemPreferencesDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.service.InboxDateSearchTypeResolver;
import io.github.carlos_emr.carlos.daos.security.SecObjectNameDao;
import io.github.carlos_emr.carlos.documentManager.IncomingDocumentCapacityResponse;
import io.github.carlos_emr.carlos.documentManager.actions.DocumentInboxController;
import io.github.carlos_emr.carlos.documentManager.inbox.DocumentInboxLoader;
import io.github.carlos_emr.carlos.documentManager.inbox.DocumentInboxSearchForm;
import io.github.carlos_emr.carlos.documentManager.inbox.InboxPageViewModel;
import io.github.carlos_emr.carlos.documentManager.inbox.InboxViewModelAssembler;
import io.github.carlos_emr.carlos.hospitalReportManager.HrmVersionService;
import io.github.carlos_emr.carlos.inboxhub.InboxDateSearchService;
import io.github.carlos_emr.carlos.inboxhub.inboxdata.InboxPatientFilter;
import io.github.carlos_emr.carlos.integration.olis.config.OlisFeatureAvailability;
import io.github.carlos_emr.carlos.lab.ca.on.HRMResultsData;
import io.github.carlos_emr.carlos.lab.ca.on.LabResultData;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.mds.data.CategoryData;
import io.github.carlos_emr.carlos.mds.data.PatientInfo;
import io.github.carlos_emr.carlos.test.mocks.MockInvocationReleaseExtension;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.file.Path;
import java.sql.SQLException;
import java.time.format.DateTimeParseException;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.dao.DataRetrievalFailureException;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.ui.ExtendedModelMap;

/**
 * Pure black-box characterization tests for Track 1 Batch 6b external contracts:
 * {@link CategoryData} and {@link PatientInfo} (minimal Tier B ABI),
 * classic inbox index/content page contracts, and rendered
 * {@code oscarMDS/Index.jsp} and {@code oscarMDS/Page.jsp} HTML invariants.
 *
 * @since 2026-12-19
 */
@Tag("unit")
@Tag("cleanroom")
@DisplayName("Batch 6b oscarMDS inbox UI and CategoryData characterization")
@ExtendWith(MockInvocationReleaseExtension.class)
class Batch6bCharacterizationTest extends CarlosUnitTestBase {

    private static final String INBOX_MANAGE_ACTION = "documentManager/inboxManage";
    private static final String INDEX_JSP = "/WEB-INF/jsp/oscarMDS/Index.jsp";
    private static final String PAGE_JSP = "/WEB-INF/jsp/oscarMDS/Page.jsp";

    private SecurityInfoManager securityInfoManager;
    private InboxResultsDao inboxResultsDao;
    private InboxCategoryDao inboxCategoryDao;
    private HrmVersionService hrmVersionService;
    private OlisFeatureAvailability olisFeatureAvailability;
    private DemographicManager demographicManager;
    private io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentDao hrmDocumentDao;
    private io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToDemographicDao hrmDocumentToDemographicDao;
    private InboxDateSearchTypeResolver dateSearchTypeResolver;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;

    @BeforeEach
    void setUp() throws Exception {
        olisFeatureAvailability = new OlisFeatureAvailability();
        registerMock(OlisFeatureAvailability.class, olisFeatureAvailability);
        securityInfoManager = mock(SecurityInfoManager.class);
        inboxResultsDao = mock(InboxResultsDao.class);
        inboxCategoryDao = mock(InboxCategoryDao.class);
        SystemPreferencesDao systemPreferencesDao = mock(SystemPreferencesDao.class);

        when(inboxCategoryDao.count(any(), any(), nullable(String.class)))
                .thenReturn(new Counts(0, List.of()));
        when(inboxCategoryDao.count(any(), any(), nullable(String.class), any()))
                .thenReturn(new Counts(0, List.of()));

        registerMock(SecurityInfoManager.class, securityInfoManager);
        registerMock(ProviderInboxRoutingDao.class, mock(ProviderInboxRoutingDao.class));
        registerMock(QueueDocumentLinkDao.class, mock(QueueDocumentLinkDao.class));
        registerMock(SecObjectNameDao.class, mock(SecObjectNameDao.class));
        registerMock(QueueDao.class, mock(QueueDao.class));
        registerMock(InboxResultsDao.class, inboxResultsDao);
        registerMock(ProviderLabRoutingDao.class, mock(ProviderLabRoutingDao.class));
        registerMock(InboxDateSearchService.class, new InboxDateSearchService(systemPreferencesDao));
        dateSearchTypeResolver = new InboxDateSearchTypeResolver(systemPreferencesDao);
        registerMock(InboxDateSearchTypeResolver.class, dateSearchTypeResolver);
        registerMock(InboxCategoryDao.class, inboxCategoryDao);
        registerMock(DocumentDao.class, mock(DocumentDao.class));
        registerMock(PatientLabRoutingDao.class, mock(PatientLabRoutingDao.class));
        registerMock(OscarLogDao.class, mock(OscarLogDao.class));
        registerMock(SystemPreferencesDao.class, systemPreferencesDao);
        demographicManager = mock(DemographicManager.class);
        registerMock(DemographicManager.class, demographicManager);
        hrmDocumentDao = mock(io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentDao.class);
        hrmDocumentToDemographicDao = mock(io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToDemographicDao.class);
        hrmVersionService = new HrmVersionService(
                hrmDocumentDao,
                hrmDocumentToDemographicDao,
                securityInfoManager);
        registerMock(HrmVersionService.class, hrmVersionService);

        request = new MockHttpServletRequest();
        request.setContextPath("/carlos");
        response = new MockHttpServletResponse();
    }

    @SuppressWarnings("unchecked")
    private DocumentInboxController documentInboxController() {
        return new DocumentInboxController(new DocumentInboxLoader(
                securityInfoManager,
                hrmVersionService,
                inboxResultsDao,
                new InboxViewModelAssembler(),
                olisFeatureAvailability,
                mock(ObjectProvider.class),
                demographicManager,
                mock(io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToProviderDao.class),
                hrmDocumentToDemographicDao,
                hrmDocumentDao,
                dateSearchTypeResolver));
    }

    private static LoggedInInfo signedInUser(String providerNo) {
        LoggedInInfo user = new LoggedInInfo();
        user.setLoggedInProvider(new Provider(providerNo));
        return user;
    }

    @Test
    void shouldDeclareInboxManageRoutes_forDocuments() {
        assertThat(PageRoutes.has("/" + INBOX_MANAGE_ACTION)).isFalse();
        assertThat(PageRoutes.has("/documentManager/InboxManageIndex")).isTrue();
        assertThat(PageRoutes.has("/documentManager/InboxManageContent")).isTrue();
        assertThat(PageRoutes.has("/documentManager/InboxManageDocumentsInQueues")).isTrue();
        assertThat(PageRoutes.has("/documentManager/InboxManageAddQueue")).isTrue();
        assertThat(PageRoutes.has("/documentManager/InboxManageRemoveDocumentFromQueues")).isTrue();
        assertThat(PageRoutes.has("/documentManager/InboxManageDocumentPatient")).isTrue();
        assertThat(PageRoutes.has("/documentManager/InboxManageLabPatient")).isTrue();
    }

    @Test
    void shouldOrderByLastThenFirstNameAndCompareEqualityById_inPatientInfo() {
        PatientInfo alice = new PatientInfo(101, "FAKE-Alice", "FAKE-Adams");
        PatientInfo bob = new PatientInfo(102, "FAKE-Bob", "FAKE-Baker");
        PatientInfo clara = new PatientInfo(103, "FAKE-Clara", "FAKE-Baker");
        PatientInfo sameIdAsAlice = new PatientInfo(101, "FAKE-Other", "FAKE-Zebra");

        assertThat(alice.getId()).isEqualTo(101);
        assertThat(alice.getFirstName()).isEqualTo("FAKE-Alice");
        assertThat(alice.getLastName()).isEqualTo("FAKE-Adams");
        assertThat(alice.getDocCount()).isZero();
        assertThat(alice.getLabCount()).isZero();
        assertThat(alice.getHrmCount()).isZero();

        assertThat(alice.compareTo(bob)).isNegative();
        assertThat(bob.compareTo(clara)).isNegative();
        assertThat(clara.compareTo(alice)).isPositive();
        assertThat(alice).isEqualTo(sameIdAsAlice);
        assertThat(alice).isNotEqualTo(bob);
    }

    @Test
    void shouldRejectImpossibleDateBoundBeforeQueryingDao_inCategoryData() {
        CategoryData categoryData = new CategoryData(
                "", "", "", false, true, "999998", "N", "all", "2026-02-30", "");

        assertThatThrownBy(categoryData::populateCountsAndPatients)
                .isInstanceOf(DateTimeParseException.class);
        verifyNoInteractions(inboxCategoryDao);
    }

    @Test
    void shouldAggregateMatchedUnmatchedAndSortedPatients_inCategoryData() throws Exception {
        when(inboxCategoryDao.count(any(), eq(Operation.DOCUMENT_PATIENT), isNull()))
                .thenReturn(new Counts(3, List.of(
                        new PatientCount(20, "FAKE-Zara", "FAKE-Young", 0, 2, 0),
                        new PatientCount(10, "FAKE-Ada", "FAKE-Adams", 0, 1, 0))));
        when(inboxCategoryDao.count(any(), eq(Operation.LAB_PATIENT), isNull()))
                .thenReturn(new Counts(4, List.of(
                        new PatientCount(10, "FAKE-Ada", "FAKE-Adams", 4, 0, 0))));
        when(inboxCategoryDao.count(any(), eq(Operation.HRM_PATIENT), isNull()))
                .thenReturn(new Counts(2, List.of(
                        new PatientCount(10, "FAKE-Ada", "FAKE-Adams", 0, 2, 2))));
        when(inboxCategoryDao.count(any(), eq(Operation.DOCUMENT_UNMATCHED), isNull()))
                .thenReturn(new Counts(5, List.of()));
        when(inboxCategoryDao.count(any(), eq(Operation.LAB_UNMATCHED), isNull()))
                .thenReturn(new Counts(6, List.of()));
        when(inboxCategoryDao.count(any(), eq(Operation.HRM_UNMATCHED), isNull()))
                .thenReturn(new Counts(1, List.of()));

        CategoryData categoryData = new CategoryData(
                "", "", "", false, true, "999998", "N", "all", "", "");
        categoryData.populateCountsAndPatients();

        assertThat(categoryData.getUnmatchedDocs()).isEqualTo(5);
        assertThat(categoryData.getUnmatchedLabs()).isEqualTo(6);
        assertThat(categoryData.getMatchedHRMCount()).isEqualTo(2);
        assertThat(categoryData.getUnmatchedHRMCount()).isEqualTo(1);
        assertThat(categoryData.getTotalDocs()).isEqualTo(11);
        assertThat(categoryData.getTotalLabs()).isEqualTo(10);

        List<PatientInfo> patients = categoryData.getPatientList();
        assertThat(patients).hasSize(2);
        assertThat(patients.get(0).getId()).isEqualTo(10);
        assertThat(patients.get(0).getDocCount()).isEqualTo(3);
        assertThat(patients.get(0).getLabCount()).isEqualTo(4);
        assertThat(patients.get(0).getHrmCount()).isEqualTo(2);
        assertThat(patients.get(1).getId()).isEqualTo(20);
        assertThat(patients.get(1).getDocCount()).isEqualTo(2);
        assertThat(patients.get(1).getLabCount()).isZero();
        assertThat(patients.get(1).getHrmCount()).isZero();
    }

    @Test
    void shouldWithholdUnreadableHrmPatientsAndApplyVisibilityFilter_inCategoryData() throws Exception {
        LoggedInInfo actor = mock(LoggedInInfo.class);
        InboxPatientFilter visibility = CategoryData.visibilityFor(securityInfoManager, actor);
        assertThat(visibility).isNotNull();

        when(inboxCategoryDao.count(any(), eq(Operation.HRM_PATIENT), isNull()))
                .thenReturn(new Counts(5, List.of(
                        new PatientCount(10, "FAKE-Ada", "FAKE-Adams", 0, 2, 2),
                        new PatientCount(99, "FAKE-Locked", "FAKE-Patient", 0, 3, 3))));

        CategoryData categoryData = new CategoryData(
                "", "", "", false, true, "999998", "N", "all", "", "");
        categoryData.setPatientFilter(visibility);
        categoryData.setHrmPatientReadable(patientId -> patientId != 99);
        categoryData.populateCountsAndPatients();

        assertThat(categoryData.getMatchedHRMCount()).isEqualTo(2);
        assertThat(categoryData.getTotalDocs()).isEqualTo(2);
        assertThat(categoryData.getPatientList())
                .extracting(PatientInfo::getId)
                .containsExactly(10);
    }

    @Test
    void shouldSkipHrmQueriesWhenAbnormalOnlyAndFailClosedOnDaoError_inCategoryData() throws Exception {
        CategoryData abnormalOnly = new CategoryData(
                "", "", "", false, true, "999998", "N", "abnormalOnly", "", "");
        abnormalOnly.populateCountsAndPatients();

        verify(inboxCategoryDao, never()).count(any(), eq(Operation.HRM_PATIENT), nullable(String.class));
        verify(inboxCategoryDao, never()).count(any(), eq(Operation.HRM_UNMATCHED), nullable(String.class));
        assertThat(abnormalOnly.getMatchedHRMCount()).isZero();
        assertThat(abnormalOnly.getUnmatchedHRMCount()).isZero();

        when(inboxCategoryDao.count(any(), eq(Operation.DOCUMENT_PATIENT), isNull()))
                .thenThrow(new DataRetrievalFailureException("simulated count failure"));
        CategoryData failing = new CategoryData(
                "", "", "", false, true, "999998", "N", "all", "", "");

        assertThatThrownBy(failing::populateCountsAndPatients)
                .isInstanceOf(SQLException.class);
        assertThatThrownBy(failing::getTotalDocs)
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(failing::getTotalLabs)
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(failing::getPatientList)
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void shouldReturn403_whenMissingEdocReadForInboxViews() throws Exception {
        when(securityInfoManager.hasPrivilege(nullable(LoggedInInfo.class), eq("_edoc"), eq("r"), isNull()))
                .thenReturn(false);

        try (PageServletFixture servlet = PageServletFixture.with(
                securityInfoManager, DocumentInboxController.class, this::documentInboxController)) {
            assertThat(servlet.send(servlet.signedIn("GET", "/documentManager/InboxManageIndex")).getStatus())
                    .isEqualTo(403);
            assertThat(servlet.send(servlet.signedIn("GET", "/documentManager/InboxManageContent")).getStatus())
                    .isEqualTo(403);
        }
        verifyNoInteractions(inboxCategoryDao, inboxResultsDao);
    }

    @Test
    void shouldReturn403_whenIndexSessionUnauthenticated() throws Exception {
        try (PageServletFixture servlet = PageServletFixture.with(
                securityInfoManager, DocumentInboxController.class, this::documentInboxController)) {
            assertThat(servlet.send(servlet.request("GET", "/documentManager/InboxManageIndex")).getStatus())
                    .isEqualTo(403);
        }
        verifyNoInteractions(inboxCategoryDao, inboxResultsDao);
    }

    @Test
    void shouldReturn403_whenContentSessionUnauthenticated() throws Exception {
        try (PageServletFixture servlet = PageServletFixture.with(
                securityInfoManager, DocumentInboxController.class, this::documentInboxController)) {
            assertThat(servlet.send(servlet.request("GET", "/documentManager/InboxManageContent")).getStatus())
                    .isEqualTo(403);
        }
        verifyNoInteractions(inboxCategoryDao, inboxResultsDao);
    }

    @Test
    void shouldReturnError_whenContentPageHasMalformedStartDate() {
        ExtendedModelMap model = new ExtendedModelMap();

        String result = documentInboxController().showContent(
                null, null, null, null, null, null,
                null, null, null, "not-a-date", null,
                signedInUser("999998"), request, response, model);

        assertThat(result).isEqualTo("error/errorpage");
        assertThat(response.getStatus()).isEqualTo(400);
    }

    @Test
    void shouldFlagInboxPageFiltered_whenAllDocumentsOnPageAreLockedOut() {
        request.setParameter("isListView", "true");
        LabResultData hidden = hiddenDoc77();
        when(inboxResultsDao.readDocumentResults(anyString(), nullable(String.class), nullable(String.class),
                nullable(String.class), nullable(String.class), anyString(), eq(true), eq(0), eq(20),
                eq(false), isNull(), nullable(Date.class), isNull(), isNull()))
                .thenReturn(new InboxDocumentResults(List.of(hidden), 0));

        ExtendedModelMap model = new ExtendedModelMap();
        try (var hrm = mockConstruction(HRMResultsData.class);
             var access = mockStatic(IncomingDocumentCapacityResponse.class, CALLS_REAL_METHODS)) {
            access.when(() -> IncomingDocumentCapacityResponse.requireStoredDocumentListReadAccess(any(), any(), eq(77)))
                    .thenThrow(new SecurityException("locked patient"));

            String result = documentInboxController().showContent(
                    null, null, null, null, null, null,
                    null, null, "documents", null, null,
                    signedInUser("999998"), request, response, model);

            assertThat(result).isEqualTo("oscarMDS/Page");
            InboxPageViewModel vm = (InboxPageViewModel) model.getAttribute("inboxPageViewModel");
            assertThat(vm).isNotNull();
            assertThat(vm.rows()).isEmpty();
            assertThat(vm.pageFiltered()).isTrue();
            assertThat(vm.inboxDocumentsIncomplete()).isFalse();
        }
    }

    @Test
    void shouldFlagInboxDocumentsIncomplete_whenReadDocumentResultsOmitsRows() {
        request.setParameter("isListView", "true");
        when(inboxResultsDao.readDocumentResults(anyString(), nullable(String.class), nullable(String.class),
                nullable(String.class), nullable(String.class), anyString(), eq(true), eq(0), eq(20),
                eq(false), isNull(), nullable(Date.class), isNull(), isNull()))
                .thenReturn(new InboxDocumentResults(List.of(), 2));

        ExtendedModelMap model = new ExtendedModelMap();
        try (var hrm = mockConstruction(HRMResultsData.class)) {
            String result = documentInboxController().showContent(
                    null, null, null, null, null, null,
                    null, null, "documents", null, null,
                    signedInUser("999998"), request, response, model);

            assertThat(result).isEqualTo("oscarMDS/Page");
            InboxPageViewModel vm = (InboxPageViewModel) model.getAttribute("inboxPageViewModel");
            assertThat(vm).isNotNull();
            assertThat(vm.inboxDocumentsIncomplete()).isTrue();
            assertThat(vm.pageFiltered()).isTrue();
        }
    }

    @Test
    void shouldRenderIndexShellWithCsrfFetchAndNoNestedForms_whenPreparingIndexPage(@TempDir Path tempDir)
            throws Exception {
        DocumentInboxSearchForm form = new DocumentInboxSearchForm(
                null, null, null, null, null, null, null, null, null);
        ExtendedModelMap model = new ExtendedModelMap();

        String result = documentInboxController().showIndex(form, signedInUser("999998"), request, response, model);
        assertThat(result).isEqualTo("oscarMDS/Index");
        Map<String, Object> attrs = new LinkedHashMap<>(model.asMap());

        try (JspRenderServer server = JspRenderServer.builder(tempDir)
                .jsp(INDEX_JSP)
                .grantRole("doctor", "x")
                .start()) {
            Document html = server.render(INDEX_JSP, tomcatReq -> {
                tomcatReq.getSession().setAttribute("userrole", "doctor");
                tomcatReq.getSession().setAttribute("user", "999998");
                attrs.forEach(tomcatReq::setAttribute);
            }).assertOk().document();

            assertThat(html.selectFirst("html").attr("lang")).isNotBlank();
            assertThat(html.getElementById("carlos-inbox-shell")).isNotNull();
            assertThat(html.getElementById("docViews")).isNotNull();
            assertThat(html.getElementById("dialog")).isNotNull();
            assertThat(html.getElementById("categoryList")).isNotNull();
            assertThat(html.select("head script[src*=csrfTokenFetch.js]")).isNotEmpty();
            assertThat(html.select("form form")).isEmpty();
        }
    }

    @Test
    void shouldRenderPagePaginationAndReaderModeHrmIncludeWithCatchIsolation_whenPreparingContentPage(
            @TempDir Path tempDir) throws Exception {
        AtomicBoolean failHrmInclude = new AtomicBoolean(false);
        HttpServlet hrmDisplayStub = new HttpServlet() {
            @Override
            protected void doGet(HttpServletRequest req, HttpServletResponse resp)
                    throws ServletException, IOException {
                if (failHrmInclude.get()) {
                    throw new ServletException("simulated HRM include error");
                }
                resp.getWriter().write("<div data-hrm-display-stub=\"ok\">HRM</div>");
            }
        };

        try (JspRenderServer server = JspRenderServer.builder(tempDir)
                .jsp(PAGE_JSP)
                .grantRole("doctor", "x")
                .servlet("/hospitalReportManager/Display", hrmDisplayStub)
                .start()) {
            // 1. Locked-out empty page suppresses end-of-results marker and renders incomplete banner when flagged
            request.setParameter("isListView", "true");
            when(inboxResultsDao.readDocumentResults(anyString(), nullable(String.class), nullable(String.class),
                    nullable(String.class), nullable(String.class), anyString(), eq(true), eq(0), eq(20),
                    eq(false), isNull(), nullable(Date.class), isNull(), isNull()))
                    .thenReturn(new InboxDocumentResults(List.of(), 2));
            ExtendedModelMap filteredModel = new ExtendedModelMap();
            try (var hrm = mockConstruction(HRMResultsData.class)) {
                assertThat(documentInboxController().showContent(
                        null, null, null, null, null, null,
                        null, null, "documents", null, null,
                        signedInUser("999998"), request, response, filteredModel)).isEqualTo("oscarMDS/Page");
            }
            Map<String, Object> filteredAttrs = new LinkedHashMap<>(filteredModel.asMap());
            Document filteredHtml = server.request(PAGE_JSP)
                    .parameter("isListView", "true")
                    .render(tomcatReq -> {
                        tomcatReq.getSession().setAttribute("userrole", "doctor");
                        tomcatReq.getSession().setAttribute("user", "999998");
                        filteredAttrs.forEach(tomcatReq::setAttribute);
                    }).assertOk().document();
            assertThat(filteredHtml.select("[data-carlos-inbox-end=true]")).isEmpty();
            assertThat(filteredHtml.select("div[data-inbox-incomplete=true][role=alert]")).isNotEmpty();

            // 2. Truly empty page emits data-carlos-inbox-end="true"
            request = new MockHttpServletRequest();
            request.setContextPath("/carlos");
            request.setParameter("isListView", "true");
            when(inboxResultsDao.readDocumentResults(anyString(), nullable(String.class), nullable(String.class),
                    nullable(String.class), nullable(String.class), anyString(), eq(true), eq(0), eq(20),
                    eq(false), isNull(), nullable(Date.class), isNull(), isNull()))
                    .thenReturn(new InboxDocumentResults(List.of(), 0));
            ExtendedModelMap emptyModel = new ExtendedModelMap();
            try (var hrm = mockConstruction(HRMResultsData.class)) {
                assertThat(documentInboxController().showContent(
                        null, null, null, null, null, null,
                        null, null, "documents", null, null,
                        signedInUser("999998"), request, response, emptyModel)).isEqualTo("oscarMDS/Page");
            }
            Map<String, Object> emptyAttrs = new LinkedHashMap<>(emptyModel.asMap());
            Document emptyHtml = server.request(PAGE_JSP)
                    .parameter("isListView", "true")
                    .render(tomcatReq -> {
                        tomcatReq.getSession().setAttribute("userrole", "doctor");
                        tomcatReq.getSession().setAttribute("user", "999998");
                        emptyAttrs.forEach(tomcatReq::setAttribute);
                    }).assertOk().document();
            assertThat(emptyHtml.select("[data-carlos-inbox-end=true]")).isNotEmpty();

            // 3. Reader mode includes /hospitalReportManager/Display directly and isolates item failures via c:catch
            request = new MockHttpServletRequest();
            request.setContextPath("/carlos");
            request.setParameter("isListView", "false");

            LabResultData hrmRow = new LabResultData(LabResultData.HRM);
            hrmRow.setSegmentID("55");
            hrmRow.patientName = "FAKE-Pat, FAKE-Sample";
            ExtendedModelMap readerModel = new ExtendedModelMap();
            try (var hrm = mockConstruction(HRMResultsData.class, (mock, ctx) ->
                    when(mock.populateHRMdocumentsResultsData(any(), anyString(), nullable(String.class),
                            nullable(String.class), nullable(String.class), nullable(String.class),
                            anyString(), nullable(Date.class), nullable(Date.class), anyBoolean(),
                            any(), any()))
                            .thenReturn(List.of(hrmRow)))) {
                assertThat(documentInboxController().showContent(
                        null, null, null, null, null, null,
                        null, null, "documents", null, null,
                        signedInUser("999998"), request, response, readerModel)).isEqualTo("oscarMDS/Page");
            }
            Map<String, Object> readerAttrs = new LinkedHashMap<>(readerModel.asMap());

            failHrmInclude.set(false);
            Document readerHtml = server.request(PAGE_JSP)
                    .parameter("isListView", "false")
                    .render(tomcatReq -> {
                        tomcatReq.getSession().setAttribute("userrole", "doctor");
                        tomcatReq.getSession().setAttribute("user", "999998");
                        readerAttrs.forEach(tomcatReq::setAttribute);
                    }).assertOk().document();
            assertThat(readerHtml.select("[data-hrm-display-stub=ok]")).hasSize(1);

            failHrmInclude.set(true);
            server.request(PAGE_JSP)
                    .parameter("isListView", "false")
                    .render(tomcatReq -> {
                        tomcatReq.getSession().setAttribute("userrole", "doctor");
                        tomcatReq.getSession().setAttribute("user", "999998");
                        readerAttrs.forEach(tomcatReq::setAttribute);
                    }).assertOk();
        }
    }

    private static LabResultData hiddenDoc77() {
        LabResultData hiddenDoc = new LabResultData(LabResultData.DOCUMENT);
        hiddenDoc.setSegmentID("77");
        return hiddenDoc;
    }
}
