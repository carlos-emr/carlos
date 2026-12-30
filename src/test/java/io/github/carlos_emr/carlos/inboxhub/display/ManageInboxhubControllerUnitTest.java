// SPDX-License-Identifier: AGPL-3.0-or-later
// Copyright (c) 2026 CARLOS Contributors
package io.github.carlos_emr.carlos.inboxhub.display;

import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.documentManager.inbox.InboxViewModelAssembler;
import io.github.carlos_emr.carlos.inboxhub.inboxdata.LabDataController;
import io.github.carlos_emr.carlos.lab.ca.on.LabResultData;
import io.github.carlos_emr.carlos.mds.data.CategoryData;
import io.github.carlos_emr.carlos.mds.data.PatientInfo;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.mockito.MockedConstruction;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

import static org.mockito.ArgumentMatchers.any;

class ManageInboxhubControllerUnitTest extends CarlosUnitTestBase {
    @ParameterizedTest @NullSource
    @ValueSource(strings = {"displayInboxForm", "displayInboxPatients", "displayInboxList", "displayInboxView", "unexpected"})
    void shouldDenyEveryDispatch_beforeConstructingDataController(String method) throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        if (method != null) request.setParameter("method", method);
        PageServletFixture.signIn(request.getSession());
        SecurityInfoManager security = createAndRegisterMock(SecurityInfoManager.class);
        try (MockedConstruction<LabDataController> controllers = mockConstruction(LabDataController.class)) {
            assertThatThrownBy(() -> PageRequests.answer(newController(ManageInboxhubController.class), "execute", security, request, new MockHttpServletResponse()))
                    .isInstanceOf(SecurityException.class).hasMessage("missing required sec object (_appointment.doctorLink)");
            assertThat(controllers.constructed()).isEmpty();
        }
    }
    @ParameterizedTest
    @CsvSource({"1,true,true", "1,false,false", "2,true,false"})
    void shouldRefreshToolbarTotals_onlyOnRequestedFirstListPage(String page, String refresh, boolean expected)
            throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setParameter("method", "displayInboxList");
        request.setParameter("page", page);
        request.setParameter("pageSize", "20");
        request.setParameter("refreshTotals", refresh);
        LoggedInInfo info = mock(LoggedInInfo.class);
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), info);
        SecurityInfoManager security = createAndRegisterMock(SecurityInfoManager.class);
        when(security.hasPrivilege(info, "_appointment.doctorLink", SecurityInfoManager.READ, null)).thenReturn(true);
        CategoryData categories = mock(CategoryData.class);
        try (MockedStatic<InboxViewModelAssembler> flags = mockStatic(InboxViewModelAssembler.class);
             MockedConstruction<LabDataController> controllers = mockConstruction(LabDataController.class, (mock, context) -> {
                 when(mock.getLabData(same(request), eq(info), any())).thenReturn(new ArrayList<>());
                 when(mock.getCategoryTotals(eq(info), any())).thenReturn(categories);
                 when(mock.getTotalResultsCountBasedOnQuery(any(), eq(categories))).thenReturn(new int[] {5, 2, 1, 8});
             })) {
            ManageInboxhubController action = newController(ManageInboxhubController.class);
            assertThat(action.execute(request)).isEqualTo("displayList");
            assertThat(request.getAttribute("inboxListTotals")).isEqualTo(expected ? "5,2,1,8" : null);
            verify(controllers.constructed().getFirst(), times(expected ? 1 : 0)).getCategoryTotals(info, action.getQuery());
            verify(controllers.constructed().getLast()).getLabData(request, info, action.getQuery());
        }
    }

    @ParameterizedTest @CsvSource({"displayInboxList,displayList,false,false", "displayInboxView,displayView,false,false",
            "displayInboxList,displayList,true,false", "displayInboxView,displayView,true,false",
            "displayInboxList,displayList,false,true", "displayInboxView,displayView,true,true"})
    void shouldContinueWhenThePageHasRenderableOrOmittedResults(String method, String result, boolean omitted,
            boolean hasVisibleItem) throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest(); request.setParameter("method", method);
        request.setParameter("page", "2"); request.setParameter("pageSize", "10");
        request.setParameter("demographicFilter", "770001"); request.setParameter("typeFilter", "DOC");
        request.getSession().setAttribute("user", "999998");
        if (omitted) request.setAttribute(method.equals("displayInboxView")
                ? "inboxPageFiltered" : "inboxDocumentsIncomplete", true);
        var items = new ArrayList<LabResultData>();
        if (hasVisibleItem) items.add(mock(LabResultData.class));
        LoggedInInfo info = mock(LoggedInInfo.class); LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), info);
        SecurityInfoManager security = createAndRegisterMock(SecurityInfoManager.class);
        when(security.hasPrivilege(info, "_appointment.doctorLink", SecurityInfoManager.READ, null)).thenReturn(true);
        try (MockedStatic<InboxViewModelAssembler> flags = mockStatic(InboxViewModelAssembler.class);
             MockedConstruction<LabDataController> controllers = mockConstruction(LabDataController.class,
                (mock, context) -> when(mock.getLabData(any(), eq(info), any())).thenReturn(items))) {
            var markers = java.util.List.of("*");
            flags.when(() -> InboxViewModelAssembler.unreadMarkers(items, "999998")).thenReturn(markers);
            ManageInboxhubController action = newController(ManageInboxhubController.class);
            assertThat(action.execute(request)).isEqualTo(result);
            assertThat(action.getQuery().getPage()).isEqualTo(2); assertThat(action.getQuery().getPageSize()).isEqualTo(10);
            assertThat(request.getAttribute("page")).isEqualTo("2");
            assertThat(request.getAttribute("pageSize")).isEqualTo("10");
            assertThat(request.getAttribute("hasMoreData")).isEqualTo(omitted || hasVisibleItem);
            assertThat(request.getAttribute("labDocs")).isSameAs(items);
            assertThat(request.getAttribute("unreadMarkers")).isSameAs(method.equals("displayInboxList") ? markers : null);
            flags.verify(() -> InboxViewModelAssembler.preloadListFlags(items),
                    times(method.equals("displayInboxList") ? 1 : 0));
            verify(controllers.constructed().get(0)).sanitizeInboxFormQuery(info, action.getQuery(), "770001", "DOC");
            verify(controllers.constructed().get(0), times(hasVisibleItem ? 1 : 0))
                    .getLabLink(items, action.getQuery(), request.getContextPath(), "999998");
        }
    }
    @ParameterizedTest
    @CsvSource({"bad,all,1,25,true", "-2,lab,1,25,true", "2,lab,2,1,false", "1,doc,1,1,false",
            "1,hrm,1,1,false", "1,unmatched,1,0,false", "2147483647,all,2147483647,0,false"})
    void shouldPageOnlyVisibleSelectedCategories_whenRequestingPatients(String page, String type, int expectedPage,
            int expectedCount, boolean more) throws Exception {
        var request = new MockHttpServletRequest();
        request.setParameter("method", "displayInboxPatients");
        request.setParameter("patientPage", page);
        request.setParameter("pageSize", "9000");
        request.setParameter("demographicFilter", "9");
        LoggedInInfo info = mock(LoggedInInfo.class);
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), info);
        SecurityInfoManager security = createAndRegisterMock(SecurityInfoManager.class);
        when(security.hasPrivilege(info, "_appointment.doctorLink", SecurityInfoManager.READ, null)).thenReturn(true);
        var categories = mock(CategoryData.class);
        var patients = new ArrayList<PatientInfo>();
        for (int i = 1; i <= 28; i++) {
            var patient = new PatientInfo(i, "Synthetic", "Patient");
            if (i == 1) patient.addHrmCount(1);
            if (i <= 2) patient.addDocCount(1);
            else patient.addLabCount(1);
            patients.add(patient);
        }
        when(categories.getPatientList()).thenReturn(patients);
        try (var controllers = mockConstruction(LabDataController.class, (mock, context) -> {
                 when(mock.getCategoryData(eq(info), any())).thenReturn(categories);
                 when(mock.getCategoryTotals(eq(info), any())).thenReturn(categories);
             })) {
            var action = newController(ManageInboxhubController.class);
            var query = action.getQuery();
            query.setDoc(type.equals("doc"));
            query.setLab(type.equals("lab"));
            query.setHrm(type.equals("hrm"));
            query.setUnmatched(type.equals("unmatched"));

            assertThat(action.execute(request)).isEqualTo("displayPatients");
            var controller = controllers.constructed().getFirst();
            verify(controller).sanitizeInboxFormQuery(info, query, null, null);
            verify(controller, times(query.getUnmatched() ? 0 : 1)).getCategoryData(info, query);
            verify(controller, times(query.getUnmatched() ? 1 : 0)).getCategoryTotals(info, query);
            assertThat(request.getAttribute("categoryData")).isSameAs(categories);
            assertThat(request.getAttribute("patientPage")).isEqualTo(expectedPage);
            assertThat(request.getAttribute("morePatients")).isEqualTo(more);
            var rows = (List<?>) request.getAttribute("patientRows");
            assertThat(rows).hasSize(expectedCount);
            if (expectedPage == 2) assertThat(rows.getFirst()).isSameAs(patients.getLast());
            if (type.equals("doc")) assertThat(rows.getFirst()).isSameAs(patients.get(1));
            if (type.equals("hrm")) assertThat(rows.getFirst()).isSameAs(patients.getFirst());
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "POST"})
    void shouldForwardToThePatientFragment_withTheSubmittedFilters(String method) throws Exception {
        SecurityInfoManager security = createAndRegisterMock(SecurityInfoManager.class);
        var categories = mock(CategoryData.class);
        when(categories.getPatientList()).thenReturn(List.of());
        try (var pages = PageServletFixture.withRegisteredMocks(ManageInboxhubController.class);
             var data = mockConstruction(LabDataController.class, (mock, context) ->
                     when(mock.getCategoryData(any(), any())).thenReturn(categories))) {
            var request = pages.signedIn(method, "/web/inboxhub/Inboxhub");
            var info = LoggedInInfo.getLoggedInInfoFromSession(request);
            when(security.hasPrivilege(info, "_appointment.doctorLink", SecurityInfoManager.READ, null)).thenReturn(true);
            request.setParameter("method", "displayInboxPatients");
            request.setParameter("patientPage", "2");
            request.setParameter("query.lab", "true");

            var response = pages.send(request);

            assertThat(response.getStatus()).isEqualTo(200);
            assertThat(response.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/web/inboxhub/InboxhubPatients.jsp");
            assertThat(request.getAttribute("patientPage")).isEqualTo(2);
            assertThat(request.getAttribute("categoryData")).isSameAs(categories);
            verify(data.constructed().getFirst()).getCategoryData(eq(info), argThat(query -> query.getLab()));
        }
    }

    @ParameterizedTest @NullSource @ValueSource(strings = {"displayInboxForm", "unexpected"})
    void shouldRenderSummary_whenDispatchDefaultsToForm(String method) throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        if (method != null) request.setParameter("method", method);
        request.setParameter("unclaimed", "true");
        LoggedInInfo info = mock(LoggedInInfo.class); LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), info);
        SecurityInfoManager security = createAndRegisterMock(SecurityInfoManager.class);
        when(security.hasPrivilege(info, "_appointment.doctorLink", SecurityInfoManager.READ, null)).thenReturn(true);
        CategoryData categories = mock(CategoryData.class);
        try (MockedConstruction<LabDataController> controllers = mockConstruction(LabDataController.class, (mock, context) -> {
                 when(mock.getCategoryTotals(any(), any())).thenReturn(categories);
                 when(mock.getTotalResultsCountBasedOnQuery(any(), eq(categories))).thenReturn(new int[] {2, 3, 4, 9});
             })) {
            ManageInboxhubController action = newController(ManageInboxhubController.class); assertThat(action.execute(request)).isEqualTo("success");
            assertThat(request.getAttribute("totalDocsCount")).isEqualTo(2);
            assertThat(request.getAttribute("totalLabsCount")).isEqualTo(3);
            assertThat(request.getAttribute("totalHRMCount")).isEqualTo(4);
            assertThat(request.getAttribute("totalResultsCount")).isEqualTo(9);
            assertThat(request.getAttribute("categoryData")).isSameAs(categories);
            verify(controllers.constructed().get(0)).setInboxFormQueryUnclaimed(action.getQuery(), "true");
            verify(controllers.constructed().get(0)).getCategoryTotals(info, action.getQuery());
            verify(controllers.constructed().get(0), never()).getCategoryData(any(), any());
        }
    }
}
