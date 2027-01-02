// SPDX-License-Identifier: AGPL-3.0-or-later
// Copyright (c) 2026 CARLOS Contributors
package io.github.carlos_emr.carlos.inboxhub.display;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.ui.ExtendedModelMap;

import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.inboxhub.display.InboxhubController.LegacyLabSearchParams;
import io.github.carlos_emr.carlos.inboxhub.inboxdata.InboxResultsLoader;
import io.github.carlos_emr.carlos.inboxhub.inboxdata.InboxResultsLoader.InboxCounts;
import io.github.carlos_emr.carlos.inboxhub.inboxdata.InboxResultsLoader.InboxPage;
import io.github.carlos_emr.carlos.inboxhub.query.InboxhubQuery;
import io.github.carlos_emr.carlos.lab.ca.on.LabResultData;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.mds.data.CategoryData;
import io.github.carlos_emr.carlos.mds.data.PatientInfo;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** The page of the inbox and the three parts that its script loads. */
@Tag("unit")
@Tag("lab")
class InboxhubControllerUnitTest extends CarlosUnitTestBase {
    private static final String PAGE = "/web/inboxhub/Inboxhub";
    private static final String LIST = "/web/inboxhub/InboxhubList";
    private static final String PREVIEW = "/web/inboxhub/InboxhubView";
    private static final String PATIENTS = "/web/inboxhub/InboxhubPatients";

    private final InboxResultsLoader inbox = mock(InboxResultsLoader.class);
    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final InboxListFlagsLoader marks = mock(InboxListFlagsLoader.class);
    @SuppressWarnings("unchecked")
    private final ObjectProvider<io.github.carlos_emr.carlos.integration.hrm.dao.HrmAlertEventDao> hrmAlerts =
            mock(ObjectProvider.class);
    @SuppressWarnings("unchecked")
    private final ObjectProvider<io.github.carlos_emr.carlos.integration.hrm.dao.HrmSftpConfigDao> hrmSettings =
            mock(ObjectProvider.class);
    private final CategoryData categories = mock(CategoryData.class);
    private MockHttpServletRequest request;

    @BeforeEach
    void findNothing() {
        when(rights.hasPrivilege(any(), eq("_appointment.doctorLink"), eq("r"), isNull())).thenReturn(true);
        when(inbox.loadTotals(any(), any())).thenReturn(categories);
        when(inbox.loadPatients(any(), any())).thenReturn(categories);
        when(inbox.countsOf(any(), eq(categories))).thenReturn(new InboxCounts(5, 2, 1));
        when(inbox.loadPage(any(), any())).thenReturn(new InboxPage(List.of(), false, false));
    }

    private MockHttpServletResponse send(String method, String address, String... parameters) throws Exception {
        try (PageServletFixture pages = PageServletFixture.with(rights, InboxhubController.class,
                () -> new InboxhubController(inbox, rights, marks, hrmAlerts, hrmSettings))) {
            request = pages.signedIn(method, address);
            for (String parameter : parameters) {
                String[] parts = parameter.split("=", 2);
                request.addParameter(parts[0], parts[1]);
            }
            return pages.send(request);
        }
    }

    /** The search as the first call of the loader got it. The same object is completed and passed on. */
    private InboxhubQuery search() {
        ArgumentCaptor<InboxhubQuery> query = ArgumentCaptor.forClass(InboxhubQuery.class);
        verify(inbox).complete(any(), query.capture(), any(), any());
        return query.getValue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"show", "showPatients", "showList", "showPreview"})
    void shouldNeedTheDoctorLink_forEveryPart(String handler) {
        DeclaredRights.assertNeeds(new InboxhubController(inbox, rights, marks, hrmAlerts, hrmSettings),
                handler, "r", "_appointment.doctorLink");
    }

    @ParameterizedTest
    @CsvSource({"GET," + PAGE + ",Inboxhub", "POST," + PAGE + ",Inboxhub", "GET," + PATIENTS + ",InboxhubPatients",
            "POST," + PATIENTS + ",InboxhubPatients", "POST," + LIST + ",InboxhubListMode",
            "POST," + PREVIEW + ",InboxhubViewMode"})
    void shouldShowItsPage_forEachAddress(String method, String address, String page) throws Exception {
        MockHttpServletResponse response = send(method, address);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/web/inboxhub/" + page + ".jsp");
    }

    @Test
    void shouldShowTheTotals_forTheStoredLinkWithItsOldParameter() throws Exception {
        MockHttpServletResponse response = send("GET", PAGE, "method=displayInboxForm");

        assertThat(response.getForwardedUrl()).endsWith("/Inboxhub.jsp");
        assertThat(request.getAttribute("query")).isSameAs(search());
        assertThat(request.getAttribute("categoryData")).isSameAs(categories);
        assertThat(List.of(request.getAttribute("totalDocsCount"), request.getAttribute("totalLabsCount"),
                request.getAttribute("totalHRMCount"), request.getAttribute("totalResultsCount")))
                .containsExactly(5, 2, 1, 8);
        verify(inbox, never()).loadPatients(any(), any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"displayInboxList", "displayInboxView", "displayInboxPatients"})
    void shouldRefuseTheOldForm_ofAPart(String method) throws Exception {
        assertThat(send("POST", PAGE, "method=" + method).getStatus()).isEqualTo(400);
        verifyNoInteractions(inbox);
    }

    @Test
    void shouldReadTheSearch_fromTheFieldsOfThePage() throws Exception {
        send("POST", PAGE, "viewMode=true", "doc=true", "unmatched=false", "acknowledgedToday=true", "status=",
                "abnormal=abnormalOnly", "searchAll=", "searchProviderNo=5", "searchProviderName=FAKE-Provider",
                "patientFirstName=FAKE-First", "patientLastName=FAKE-Last", "patientHealthNumber=FAKE-1",
                "startDate=2026-01-02", "endDate=2026-01-03", "demographicNo=7", "page=3");

        assertThat(search()).usingRecursiveComparison().isEqualTo(expectedSearch());
    }

    private static InboxhubQuery expectedSearch() {
        InboxhubQuery query = new InboxhubQuery();
        query.setViewMode(true);
        query.setDoc(true);
        query.setAcknowledgedToday(true);
        query.setStatus("");
        query.setAbnormal("abnormalOnly");
        query.setSearchProviderNo("5");
        query.setSearchProviderName("FAKE-Provider");
        query.setPatientFirstName("FAKE-First");
        query.setPatientLastName("FAKE-Last");
        query.setPatientHealthNumber("FAKE-1");
        query.setStartDate("2026-01-02");
        query.setEndDate("2026-01-03");
        return query;
    }

    @ParameterizedTest
    @CsvSource({"1,false,N", "0,'',A", "true,'',A"})
    void shouldShowUnclaimedReports_onlyForTheValueOne(String unclaimed, String searchAll, String status) throws Exception {
        send("GET", PAGE, "unclaimed=" + unclaimed, "status=A");

        assertThat(search().getSearchAll()).isEqualTo(searchAll);
        assertThat(search().getStatus()).isEqualTo(status);
    }

    @Test
    void shouldMapLegacyPatientFields_whenSubmittingSearchJspForm() throws Exception {
        send("POST", PAGE, "fname=FAKE-First", "lname=FAKE-Last", "hnum=FAKE-999", "status=A");

        InboxhubQuery query = search();
        assertThat(query.getPatientFirstName()).isEqualTo("FAKE-First");
        assertThat(query.getPatientLastName()).isEqualTo("FAKE-Last");
        assertThat(query.getPatientHealthNumber()).isEqualTo("FAKE-999");
        assertThat(query.getStatus()).isEqualTo("A");
    }

    @ParameterizedTest
    @CsvSource(value = {
            "-1,NONE,NONE,true,-1,''",
            "0,NONE,NONE,false,-1,''",
            "NONE,-1,NONE,true,-1,''",
            "NONE,123,FAKE-Doc,'',123,FAKE-Doc"
    }, nullValues = "NONE")
    void shouldMapLegacyProviderScope_whenSubmittingSearchJspForm(
            String searchProviderAll, String searchProviderNo, String demographicKeyword,
            String expectedSearchAll, String expectedProviderNo, String expectedProviderName) throws Exception {
        List<String> params = new ArrayList<>();
        // Ensure LegacyLabSearchParams#isPresent() matches Search.jsp form submission.
        params.add("lname=");
        if (searchProviderAll != null) {
            params.add("searchProviderAll=" + searchProviderAll);
        }
        if (searchProviderNo != null) {
            params.add("searchProviderNo=" + searchProviderNo);
        }
        if (demographicKeyword != null) {
            params.add("demographicKeyword=" + demographicKeyword);
        }

        send("POST", PAGE, params.toArray(String[]::new));

        InboxhubQuery query = search();
        assertThat(query.getSearchAll()).isEqualTo(expectedSearchAll);
        assertThat(query.getSearchProviderNo()).isEqualTo(expectedProviderNo);
        assertThat(query.getSearchProviderName()).isEqualTo(expectedProviderName);
    }

    @Test
    void shouldLeaveDefaultQueryUnchanged_forPlainGetWithoutLegacyParams() throws Exception {
        send("GET", PAGE);

        assertThat(search()).usingRecursiveComparison().isEqualTo(new InboxhubQuery());
        assertThat(new LegacyLabSearchParams(null, null, null, null, null).isPresent()).isFalse();
    }

    @ParameterizedTest
    @CsvSource({"false", "''"})
    void shouldPreferNativeInboxhubSearchParams_overLegacySearchParams(String nativeSearchAll) throws Exception {
        send("POST", PAGE,
                "patientFirstName=FAKE-NativeFirst", "fname=FAKE-LegacyFirst",
                "patientLastName=FAKE-NativeLast", "lname=FAKE-LegacyLast",
                "patientHealthNumber=FAKE-NativeHin", "hnum=FAKE-LegacyHin",
                "searchProviderName=FAKE-NativeDoc", "demographicKeyword=FAKE-LegacyDoc",
                "searchAll=" + nativeSearchAll, "searchProviderAll=-1");

        InboxhubQuery query = search();
        assertThat(query.getPatientFirstName()).isEqualTo("FAKE-NativeFirst");
        assertThat(query.getPatientLastName()).isEqualTo("FAKE-NativeLast");
        assertThat(query.getPatientHealthNumber()).isEqualTo("FAKE-NativeHin");
        assertThat(query.getSearchProviderName()).isEqualTo("FAKE-NativeDoc");
        assertThat(query.getSearchAll()).isEqualTo(nativeSearchAll);
    }

    @Test
    void shouldReturnUnclaimedQuery_whenUnclaimedOneWithLegacyParams() throws Exception {
        send("POST", PAGE, "unclaimed=1", "lname=FAKE-Legacy", "fname=FAKE-First",
                "hnum=FAKE-1", "searchProviderAll=-1", "status=A");

        assertThat(search()).usingRecursiveComparison().isEqualTo(InboxhubQuery.unclaimed());
    }

    @Test
    void shouldHandleNullLegacyParams_whenShowCalledDirectly() {
        InboxhubController controller = new InboxhubController(inbox, rights, marks, hrmAlerts, hrmSettings);
        LoggedInInfo user = new LoggedInInfo();
        user.setLoggedInProvider(new Provider("999998"));
        ExtendedModelMap model = new ExtendedModelMap();

        String view = controller.show(new InboxhubSearchForm(
                        null, null, null, null, null, null, null, null, null,
                        null, null, null, null, null, null, null),
                null, null, user, new MockHttpServletRequest(), model);

        assertThat(view).isEqualTo("web/inboxhub/Inboxhub");
        assertThat(search()).usingRecursiveComparison().isEqualTo(new InboxhubQuery());
    }

    @ParameterizedTest
    @CsvSource({"1,true,true", "1,false,false", "2,true,false"})
    void shouldRefreshTheTotals_onlyWithTheFirstPageOfTheList(String page, String refresh, boolean expected) throws Exception {
        send("POST", LIST, "page=" + page, "pageSize=20", "refreshTotals=" + refresh);

        assertThat(request.getAttribute("inboxListTotals")).isEqualTo(expected ? "5,2,1,8" : null);
        verify(inbox, times(expected ? 1 : 0)).loadTotals(any(), any());
        verify(inbox).loadPage(any(), any());
    }

    @ParameterizedTest
    @CsvSource({LIST + ",false,false,false", PREVIEW + ",false,false,false", LIST + ",false,true,false",
            PREVIEW + ",true,false,false", LIST + ",false,false,true", PREVIEW + ",false,true,true"})
    void shouldContinue_whenThePageHasShownOrOmittedResults(String address, boolean filtered, boolean incomplete,
            boolean visible) throws Exception {
        List<LabResultData> items = visible ? List.of(mock(LabResultData.class)) : List.of();
        when(inbox.loadPage(any(), any())).thenReturn(new InboxPage(items, filtered, incomplete));
        when(inbox.linksOf(eq(items), any(), eq("/carlos"), eq("999998"))).thenReturn(List.of("/carlos/FAKE"));
        when(marks.unreadMarkers(items, "999998")).thenReturn(List.of("*"));

        send("POST", address, "page=2", "pageSize=10", "demographicFilter=770001", "typeFilter=DOC");

        InboxhubQuery query = (InboxhubQuery) request.getAttribute("query");
        verify(inbox).complete(any(), eq(query), eq("770001"), eq("DOC"));
        assertThat(query.getPage()).isEqualTo(2);
        assertThat(query.getPageSize()).isEqualTo(10);
        assertThat(request.getAttribute("page")).isEqualTo(2);
        assertThat(request.getAttribute("hasMoreData")).isEqualTo(filtered || incomplete || visible);
        assertThat(request.getAttribute("inboxDocumentsIncomplete")).isEqualTo(incomplete);
        assertThat(request.getAttribute("labDocs")).isEqualTo(items);
        assertThat(request.getAttribute("labLinks")).isEqualTo(List.of("/carlos/FAKE"));
        assertThat(request.getAttribute("unreadMarkers")).isEqualTo(address.equals(LIST) ? List.of("*") : null);
        verify(marks, times(address.equals(LIST) ? 1 : 0)).preloadListFlags(items);
    }

    @ParameterizedTest
    @CsvSource({"'',1,20", "page=0&pageSize=0,1,1"})
    void shouldBeginWithTheFirstPage_whenNoneIsNamed(String sent, int page, int pageSize) throws Exception {
        send("POST", LIST, sent.isEmpty() ? new String[0] : sent.split("&"));

        assertThat(search().getPage()).isEqualTo(page);
        assertThat(search().getPageSize()).isEqualTo(pageSize);
    }

    @ParameterizedTest
    @CsvSource({LIST + ",page", PREVIEW + ",pageSize", PATIENTS + ",patientPage"})
    void shouldAnswerBadRequest_whenANumberIsUnreadable(String address, String name) throws Exception {
        assertThat(send("POST", address, name + "=bad").getStatus()).isEqualTo(400);
        verifyNoInteractions(inbox);
    }

    @ParameterizedTest
    @CsvSource({
            LIST + ",-2147483648,1",
            LIST + ",-5,1",
            LIST + ",0,1",
            LIST + ",20,20",
            LIST + ",100,100",
            LIST + ",200,200",
            LIST + ",201,200",
            LIST + ",9000,200",
            LIST + ",2147483647,200",
            PREVIEW + ",-2147483648,1",
            PREVIEW + ",-5,1",
            PREVIEW + ",0,1",
            PREVIEW + ",201,200",
            PREVIEW + ",9000,200",
            PREVIEW + ",2147483647,200"
    })
    void shouldCapPageSize_withinAllowedBounds(String address, int requested, int expected) throws Exception {
        send("POST", address, "page=1", "pageSize=" + requested);

        assertThat(search().getPageSize()).isEqualTo(expected);
    }

    @Test
    void shouldClampPageAndPageSize_whenFormConstructedDirectly() {
        InboxhubPageForm defaults = new InboxhubPageForm(null, null, null, null, null);
        InboxhubPageForm tooLow = new InboxhubPageForm(-3, -10, null, null, null);
        InboxhubPageForm tooHigh = new InboxhubPageForm(2, 500, null, null, null);

        assertThat(defaults.page()).isEqualTo(1);
        assertThat(defaults.pageSize()).isEqualTo(20);
        assertThat(tooLow.page()).isEqualTo(1);
        assertThat(tooLow.pageSize()).isEqualTo(1);
        assertThat(tooHigh.page()).isEqualTo(2);
        assertThat(tooHigh.pageSize()).isEqualTo(InboxhubPageForm.MAX_PAGE_SIZE);
    }

    /** 28 patients: the first has a hospital report, the second a document, the others laboratory reports. */
    private static List<PatientInfo> patients() {
        return IntStream.rangeClosed(1, 28).mapToObj(number -> {
            PatientInfo patient = new PatientInfo(number, "Synthetic", "Patient");
            if (number == 1) {
                patient.addHrmCount(1);
            }
            if (number <= 2) {
                patient.addDocCount(1);
            } else {
                patient.addLabCount(1);
            }
            return patient;
        }).toList();
    }

    @ParameterizedTest
    @CsvSource({"-2,all,1,1,25,true", "1,lab,1,3,25,true", "2,lab,2,28,1,false", "1,doc,1,2,1,false", "1,hrm,1,1,1,false",
            "1,unmatched,1,0,0,false", "2147483647,all,2147483647,0,0,false"})
    void shouldPageOnlyVisibleSelectedCategories_whenRequestingPatients(String page, String kind, int expectedPage,
            int first, int expectedCount, boolean more) throws Exception {
        when(categories.getPatientList()).thenReturn(new ArrayList<>(patients()));

        send("POST", PATIENTS, "patientPage=" + page, kind + "=true", "pageSize=9000", "demographicFilter=9");

        boolean unmatched = kind.equals("unmatched");
        verify(inbox).complete(any(), any(), isNull(), isNull());
        verify(inbox, times(unmatched ? 0 : 1)).loadPatients(any(), any());
        verify(inbox, times(unmatched ? 1 : 0)).loadTotals(any(), any());
        assertThat(request.getAttribute("patientPage")).isEqualTo(expectedPage);
        assertThat(request.getAttribute("morePatients")).isEqualTo(more);
        List<?> rows = (List<?>) request.getAttribute("patientRows");
        assertThat(rows).hasSize(expectedCount);
        if (first > 0) {
            assertThat(((PatientInfo) rows.getFirst()).getId()).isEqualTo(first);
        }
    }
}
