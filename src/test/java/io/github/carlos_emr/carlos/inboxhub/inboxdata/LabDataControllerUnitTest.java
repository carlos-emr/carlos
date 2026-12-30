/*
 * Copyright (c) 2026 CARLOS Contributors.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.inboxhub.inboxdata;

import io.github.carlos_emr.carlos.commn.dao.InboxResultsDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.QueueDocumentLinkDao;
import io.github.carlos_emr.carlos.inboxhub.query.InboxhubQuery;
import io.github.carlos_emr.carlos.lab.ca.on.CommonLabResultData;
import io.github.carlos_emr.carlos.lab.ca.on.HRMResultsData;
import io.github.carlos_emr.carlos.lab.ca.on.LabResultData;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Guards against silently dropping status-filtered or unrelated patient reports after pagination. */
@Tag("unit")
@Tag("lab")
class LabDataControllerUnitTest extends CarlosUnitTestBase {
    @Test
    void shouldRefuseInboxQuery_whenNoLoginIsGiven() {
        InboxhubQuery query = new InboxhubQuery();

        // An explicit refusal, not a NullPointerException from the session lookup.
        org.assertj.core.api.Assertions.assertThatThrownBy(
                        () -> new LabDataController().sanitizeInboxFormQuery(null, query, null, null))
                .isInstanceOf(SecurityException.class).hasMessage("missing session");
    }

    @Test
    void shouldEncodeHrmDuplicateIdsOnce_whenBuildingInboxLink() {
        createAndRegisterMock(PatientLabRoutingDao.class);
        createAndRegisterMock(ProviderLabRoutingDao.class);
        createAndRegisterMock(QueueDocumentLinkDao.class);
        createAndRegisterMock(SecurityInfoManager.class);
        LabResultData report = new LabResultData(LabResultData.HRM);
        report.setSegmentID("42");
        report.patientName = "Anne Marie & Zoë";
        report.resultStatus = "F";
        report.getDuplicateLabIds().addAll(List.of(40, 41));
        InboxhubQuery query = new InboxhubQuery();

        String link = new LabDataController().getLabLink(new ArrayList<>(List.of(report)),
                query, "/carlos", "999998").get(0);

        assertThat(link).contains("duplicateLabIds=40%2C41", "&id=42", "inWindow=true");
        assertThat(java.net.URLDecoder.decode(link, java.nio.charset.StandardCharsets.UTF_8))
                .contains("duplicateLabIds=40,41", "Anne Marie & Zoë");
        assertThat(link).doesNotContain("%252C");
    }

    @Test
    void shouldBuildLinksForEveryResult_whenHrmReportHasNoResultStatus() {
        createAndRegisterMock(PatientLabRoutingDao.class);
        createAndRegisterMock(ProviderLabRoutingDao.class);
        createAndRegisterMock(QueueDocumentLinkDao.class);
        createAndRegisterMock(SecurityInfoManager.class);
        LabResultData withoutStatus = new LabResultData(LabResultData.HRM);
        withoutStatus.setSegmentID("42");
        withoutStatus.patientName = "Patient A";
        withoutStatus.resultStatus = null;
        LabResultData withStatus = new LabResultData(LabResultData.HRM);
        withStatus.setSegmentID("43");
        withStatus.patientName = "Patient B";
        withStatus.resultStatus = "F";

        List<String> links = new LabDataController().getLabLink(
                new ArrayList<>(List.of(withoutStatus, withStatus)),
                new InboxhubQuery(), "/carlos", "999998");

        assertThat(links).hasSize(2);
        assertThat(links.get(0)).contains("&id=42", "&status=&demoName=").doesNotContain("null");
        assertThat(links.get(1)).contains("&id=43", "&status=F&demoName=");
    }

    @Test
    void shouldOpenSelectedReport_whenLinkingHistoricalLabVersion() {
        createAndRegisterMock(PatientLabRoutingDao.class);
        createAndRegisterMock(ProviderLabRoutingDao.class);
        createAndRegisterMock(QueueDocumentLinkDao.class);
        createAndRegisterMock(SecurityInfoManager.class);
        LabResultData report = report("10", "Patient A", "F");
        report.discipline = "CHEM";
        report.resultStatus = "F";
        assertThat(new LabDataController().getLabLink(new ArrayList<>(List.of(report)),
                new InboxhubQuery(), "/carlos", "999998"))
                .singleElement().asString().contains("segmentID=10", "showLatest=false");
    }

    @Test
    void shouldOpenStoredReferral_inTheHl7Viewer() {
        createAndRegisterMock(PatientLabRoutingDao.class);
        createAndRegisterMock(ProviderLabRoutingDao.class);
        createAndRegisterMock(QueueDocumentLinkDao.class);
        createAndRegisterMock(SecurityInfoManager.class);
        LabResultData referral = report("10", "Patient A", "F");
        referral.discipline = "REF_I12";
        referral.resultStatus = "F";

        // The consultation page has no local patient for a lab number and shows an empty form.
        assertThat(new LabDataController().getLabLink(new ArrayList<>(List.of(referral)),
                new InboxhubQuery(), "/carlos", "999998"))
                .singleElement().asString().startsWith("/carlos/lab/CA/ALL/ViewLabDisplay?")
                .contains("segmentID=10", "showLatest=false");
    }

    @Test
    void shouldExcludeReportWhenOneStoredPatientIsLockedOrTheDisplayedPatientIsMissing() {
        var links = createAndRegisterMock(PatientLabRoutingDao.class);
        var security = createAndRegisterMock(SecurityInfoManager.class);
        when(security.readOnlySnapshot(any(), any())).thenCallRealMethod();
        var actor = mock(io.github.carlos_emr.carlos.utility.LoggedInInfo.class);
        when(security.hasPrivilegeReadOnly(actor, "_lab", "r", null)).thenReturn(true);
        when(security.hasPrivilegeReadOnly(actor, "_lab", "r", "42")).thenReturn(true);
        when(security.hasPrivilegeReadOnly(actor, "_lab", "r", "43")).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(actor, 42)).thenReturn(true);
        var ids = List.of(10, 11, 12, 13, 14);
        when(links.findRoutesByLabNos(ids)).thenReturn(List.of(
                route(10, 42), route(10, 43), route(11, 42), route(13, 0), route(14, 0), route(14, 43)));
        var filter = new InboxPatientFilter(security, actor, links::findRoutesByLabNos, ignored -> List.of());
        filter.prepareLabs(ids);
        assertThat(filter.lab(10, "HL7", 42)).isFalse();
        assertThat(filter.lab(10, "HL7", null)).isFalse();
        assertThat(filter.lab(11, "HL7", 42)).isTrue();
        assertThat(filter.lab(12, "HL7", 42)).isFalse();
        assertThat(filter.lab(13, "HL7", 0)).isTrue();
        assertThat(filter.lab(13, "HL7", null)).isTrue();
        assertThat(filter.lab(13, "HL7", 42)).isFalse();
        assertThat(filter.lab(14, "HL7", 0)).isFalse();
        verify(links).findRoutesByLabNos(ids);
        org.mockito.Mockito.verifyNoMoreInteractions(links);
        assertThat(filter.document(40)).isFalse();
    }

    private static io.github.carlos_emr.carlos.commn.model.PatientLabRouting route(int id, int patient) {
        var link = new io.github.carlos_emr.carlos.commn.model.PatientLabRouting();
        link.setLabNo(id);
        link.setLabType("HL7");
        link.setDemographicNo(patient);
        return link;
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "N", "A", "F"})
    void shouldPreserveEverySelectedReport_withSharedAccessionNumbers(String status) {
        createAndRegisterMock(PatientLabRoutingDao.class);
        createAndRegisterMock(ProviderLabRoutingDao.class);
        createAndRegisterMock(QueueDocumentLinkDao.class);
        var security = createAndRegisterMock(SecurityInfoManager.class);
        when(security.readOnlySnapshot(any(), any())).thenCallRealMethod();
        var actor = mock(io.github.carlos_emr.carlos.utility.LoggedInInfo.class);
        when(security.hasPrivilegeReadOnly(actor, "_lab", "r", null)).thenReturn(true);
        LabResultData first = report("10", "Patient A", "N");
        LabResultData second = report("11", "Patient A", "F");
        LabResultData unrelated = report("12", "Patient B", "N");
        ArrayList<LabResultData> selected = new ArrayList<>(List.of(first, second, unrelated));
        if (!status.isEmpty()) {
            selected.removeIf(report -> !status.equals(report.acknowledgedStatus));
        }
        try (var construction = mockConstruction(CommonLabResultData.class, (mock, context) ->
                when(mock.populateLabResultsData(any(), anyString(), any(), anyString(), anyString(),
                        anyString(), anyString(), anyBoolean(), anyInt(), anyInt(), anyBoolean(),
                        any(), any(), any(), any())).thenReturn(new ArrayList<>(selected)))) {
            InboxhubQuery query = new InboxhubQuery();
            query.setLab(true);
            query.setPage(1);
            query.setPageSize(20);
            query.setStatus(status);
            assertThat(new LabDataController().getLabData(actor, query)).containsExactlyElementsOf(selected);
        }
    }

    /**
     * The toolbar's Acknowledged toggle lists what was acknowledged today. Each source has to get
     * the same bound -- the start of the clinic's day -- or the one that does not pages in its
     * whole acknowledged history, which is what left an alpha tester's inbox loading until Stop.
     */
    @Test
    void shouldBoundEverySourceToStartOfToday_whenToolbarListsAcknowledgedResults() {
        // 14:30 on 2026-10-15 in Toronto (EDT, UTC-4): the clinic's day began at 04:00 UTC.
        Clock clock = Clock.fixed(Instant.parse("2026-10-15T18:30:00Z"), ZoneId.of("America/Toronto"));
        InboxhubQuery query = allTypesQuery("A");
        query.setAcknowledgedToday(true);

        assertThat(boundsPassedToEachSource(new LabDataController(clock), query))
                .containsExactly(Date.from(Instant.parse("2026-10-15T04:00:00Z")),
                        Date.from(Instant.parse("2026-10-15T04:00:00Z")),
                        Date.from(Instant.parse("2026-10-15T04:00:00Z")));
    }

    /**
     * Only the toggle's own Acknowledged list is bounded. A New, Filed or All search is never
     * narrowed to today, and an Acknowledged search made from the search panel -- the way to
     * reach older acknowledgements -- keeps its full reach.
     */
    @ParameterizedTest
    @CsvSource(value = {"A,false", "N,true", "F,true", "'',true", "N,false"})
    void shouldNotBoundAnySource_unlessToolbarListsAcknowledgedResults(String status, boolean acknowledgedToday) {
        Clock clock = Clock.fixed(Instant.parse("2026-10-15T18:30:00Z"), ZoneId.of("America/Toronto"));
        InboxhubQuery query = allTypesQuery(status);
        query.setAcknowledgedToday(acknowledgedToday);

        assertThat(boundsPassedToEachSource(new LabDataController(clock), query)).containsExactly(null, null, null);
    }

    @ParameterizedTest
    @CsvSource({"A,true,true", "A,false,false", "N,true,false"})
    void shouldUseSameClinicDayForTotalsAndPatients_whenListingTodaysAcknowledgements(
            String status, boolean today, boolean bounded) {
        createAndRegisterMock(io.github.carlos_emr.carlos.hospitalReportManager.HrmVersionService.class);
        createAndRegisterMock(SecurityInfoManager.class);
        var actor = mock(io.github.carlos_emr.carlos.utility.LoggedInInfo.class);
        var clock = Clock.fixed(Instant.parse("2026-10-15T18:30:00Z"), ZoneId.of("America/Toronto"));
        var controller = new LabDataController(clock);
        var query = emptyPatientQuery();
        query.setStatus(status);
        query.setAcknowledgedToday(today);

        try (var categories = mockConstruction(io.github.carlos_emr.carlos.mds.data.CategoryData.class)) {
            controller.getCategoryTotals(actor, query);
            controller.getCategoryData(actor, query);
            assertThat(categories.constructed()).hasSize(2).allSatisfy(category -> {
                if (bounded) {
                    verify(category).setAcknowledgedSince(Instant.parse("2026-10-15T04:00:00Z"));
                } else {
                    verify(category, org.mockito.Mockito.never()).setAcknowledgedSince(any());
                }
            });
        }
    }

    @Test
    void shouldWrapSqlExceptionAsIllegalStateException_whenCategoryDataPopulationFails() {
        createAndRegisterMock(io.github.carlos_emr.carlos.hospitalReportManager.HrmVersionService.class);
        InboxhubQuery query = new InboxhubQuery();
        query.setSearchProviderNo("-1");
        query.setDemographicNo("0");
        query.setPatientFirstName("");
        query.setPatientLastName("");
        query.setPatientHealthNumber("");
        try (var categoryData = mockConstruction(io.github.carlos_emr.carlos.mds.data.CategoryData.class,
                (mock, context) -> org.mockito.Mockito.doThrow(new java.sql.SQLException("boom"))
                        .when(mock).populateCountsAndPatients())) {
            org.assertj.core.api.Assertions.assertThatThrownBy(() -> new LabDataController().getCategoryData(query))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("Could not read inbox category counts")
                    .hasCauseInstanceOf(java.sql.SQLException.class);
        }
    }

    @Test
    void shouldReturnPopulatedCountsWithoutPatientRule_whenNoLoginIsGiven() throws Exception {
        createAndRegisterMock(io.github.carlos_emr.carlos.hospitalReportManager.HrmVersionService.class);
        InboxhubQuery query = emptyPatientQuery();
        try (var categoryData = mockConstruction(io.github.carlos_emr.carlos.mds.data.CategoryData.class)) {
            var result = new LabDataController().getCategoryData(query);

            assertThat(categoryData.constructed()).containsExactly(result);
            verify(result).populateCountsAndPatients();
            org.mockito.Mockito.verify(result, org.mockito.Mockito.never()).setHrmPatientReadable(any());
        }
    }

    @Test
    void shouldLimitHrmCountsToReadablePatients_whenALoginIsGiven() throws Exception {
        createAndRegisterMock(io.github.carlos_emr.carlos.hospitalReportManager.HrmVersionService.class);
        createAndRegisterMock(SecurityInfoManager.class);
        InboxhubQuery query = emptyPatientQuery();
        try (var categoryData = mockConstruction(io.github.carlos_emr.carlos.mds.data.CategoryData.class)) {
            var result = new LabDataController().getCategoryData(mock(io.github.carlos_emr.carlos.utility.LoggedInInfo.class), query);

            // The HRM counts and patient list are filtered by what this login may open, before they are read.
            var order = org.mockito.Mockito.inOrder(result);
            order.verify(result).setHrmPatientReadable(org.mockito.ArgumentMatchers.notNull());
            order.verify(result).setHrmVersions(org.mockito.ArgumentMatchers.notNull());
            order.verify(result).populateCountsAndPatients();
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldSetBothVisibilityFiltersBeforeReadingTotals_whenSidebarIsClosed(boolean unmatched) throws Exception {
        createAndRegisterMock(io.github.carlos_emr.carlos.hospitalReportManager.HrmVersionService.class);
        createAndRegisterMock(SecurityInfoManager.class);
        InboxhubQuery query = emptyPatientQuery();
        query.setUnmatched(unmatched);
        try (var categoryData = mockConstruction(io.github.carlos_emr.carlos.mds.data.CategoryData.class)) {
            var result = new LabDataController().getCategoryTotals(mock(io.github.carlos_emr.carlos.utility.LoggedInInfo.class), query);
            var order = org.mockito.Mockito.inOrder(result);
            order.verify(result).setPatientFilter(org.mockito.ArgumentMatchers.notNull());
            order.verify(result).setHrmPatientReadable(org.mockito.ArgumentMatchers.notNull());
            order.verify(result).setHrmVersions(org.mockito.ArgumentMatchers.notNull());
            order.verify(result).populateCountsOnly(unmatched);
            verify(result, org.mockito.Mockito.never()).populateCountsAndPatients();
        }
    }

    private static InboxhubQuery emptyPatientQuery() {
        InboxhubQuery query = new InboxhubQuery();
        query.setSearchProviderNo("-1");
        query.setDemographicNo("0");
        query.setPatientFirstName("");
        query.setPatientLastName("");
        query.setPatientHealthNumber("");
        return query;
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldPreservePaginationOnFullyFilteredDocumentOrLabPage(boolean documentsOnly) {
        createAndRegisterMock(PatientLabRoutingDao.class);
        createAndRegisterMock(ProviderLabRoutingDao.class);
        createAndRegisterMock(QueueDocumentLinkDao.class);
        createAndRegisterMock(SecurityInfoManager.class);
        var documents = mock(InboxResultsDao.class);
        var hidden = report("99", "Patient A", "N");
        if (documentsOnly) {
            when(documents.readDocumentResults(anyString(), any(), anyString(), anyString(), anyString(),
                    anyString(), anyBoolean(), anyInt(), anyInt(), anyBoolean(), any(), any(), any(), any()))
                    .thenReturn(new io.github.carlos_emr.carlos.commn.dao.InboxDocumentResults(
                            new ArrayList<>(List.of(hidden)), 0));
        }
        springUtilsMock.when(() -> SpringUtils.getBean("inboxResultsDao")).thenReturn(documents);
        var request = new org.springframework.mock.web.MockHttpServletRequest();
        try (var servlet = org.mockito.Mockito.mockStatic(org.apache.struts2.ServletActionContext.class);
             var labs = mockConstruction(CommonLabResultData.class, (mock, context) -> {
                 if (!documentsOnly) {
                     when(mock.populateLabResultsData(any(), anyString(), any(), anyString(), anyString(),
                             anyString(), anyString(), anyBoolean(), anyInt(), anyInt(), anyBoolean(),
                             any(), any(), any(), any())).thenReturn(new ArrayList<>(List.of(hidden)));
                 }
             })) {
            servlet.when(org.apache.struts2.ServletActionContext::getRequest).thenReturn(request);
            var query = allTypesQuery("N");
            query.setDoc(documentsOnly);
            query.setLab(!documentsOnly);
            assertThat(new LabDataController().getLabData(null, query)).isEmpty();
            assertThat(request.getAttribute("inboxPageFiltered")).isEqualTo(Boolean.TRUE);
            assertThat(request.getAttribute("inboxDocumentsIncomplete")).isNull();
        }
    }

    @Test
    void shouldMarkInboxDocumentsIncomplete_whenDocumentResultsOmitRows() {
        createAndRegisterMock(PatientLabRoutingDao.class);
        createAndRegisterMock(ProviderLabRoutingDao.class);
        createAndRegisterMock(QueueDocumentLinkDao.class);
        var security = createAndRegisterMock(SecurityInfoManager.class);
        when(security.readOnlySnapshot(any(), any())).thenCallRealMethod();
        when(security.hasPrivilegeReadOnly(any(), eq("_edoc"), eq("r"), isNull())).thenReturn(true);
        var reader = createAndRegisterMock(io.github.carlos_emr.carlos.commn.dao.DocumentDao.class);
        var stored = new io.github.carlos_emr.carlos.commn.model.Document(99);
        when(reader.findInboxDocuments(List.of(99))).thenReturn(List.of(stored));
        InboxResultsDao documents = mock(InboxResultsDao.class);
        LabResultData doc = report("99", "Patient A", "N");
        when(documents.readDocumentResults(anyString(), any(), anyString(), anyString(), anyString(),
                anyString(), anyBoolean(), anyInt(), anyInt(), anyBoolean(), any(), any(), any(), any()))
                .thenReturn(new io.github.carlos_emr.carlos.commn.dao.InboxDocumentResults(
                        new ArrayList<>(List.of(doc)), 2));
        springUtilsMock.when(() -> SpringUtils.getBean("inboxResultsDao")).thenReturn(documents);

        org.springframework.mock.web.MockHttpServletRequest request =
                new org.springframework.mock.web.MockHttpServletRequest();
        try (var servletContext = org.mockito.Mockito.mockStatic(org.apache.struts2.ServletActionContext.class);
             var permission = org.mockito.Mockito.mockStatic(io.github.carlos_emr.carlos.documentManager.DocumentListAccess.class)) {
            permission.when(() -> io.github.carlos_emr.carlos.documentManager.DocumentListAccess
                    .readableStoredDocuments(any(), eq(security), eq(List.of(stored)))).thenReturn(List.of(stored));
            servletContext.when(org.apache.struts2.ServletActionContext::getRequest).thenReturn(request);

            InboxhubQuery query = new InboxhubQuery();
            query.setDoc(true);
            query.setSearchProviderNo("999998");
            query.setPage(1);
            query.setPageSize(20);

            ArrayList<LabResultData> result = new LabDataController().getLabData(
                    mock(io.github.carlos_emr.carlos.utility.LoggedInInfo.class), query);
            assertThat(result).containsExactly(doc);
            assertThat(request.getAttribute("inboxDocumentsIncomplete")).isEqualTo(Boolean.TRUE);
        }
    }

    private static InboxhubQuery allTypesQuery(String status) {
        InboxhubQuery query = new InboxhubQuery();
        query.setStatus(status);
        query.setSearchProviderNo("999998");
        query.setPage(1);
        query.setPageSize(20);
        return query;
    }

    @Test
    void shouldIncludeTheEndOfTheLastDay_whenSearchingHospitalReportsByDate() {
        createAndRegisterMock(PatientLabRoutingDao.class);
        createAndRegisterMock(ProviderLabRoutingDao.class);
        createAndRegisterMock(QueueDocumentLinkDao.class);
        createAndRegisterMock(SecurityInfoManager.class);
        springUtilsMock.when(() -> SpringUtils.getBean("inboxResultsDao")).thenReturn(mock(InboxResultsDao.class));
        LabDataController controller = new LabDataController();
        InboxhubQuery query = allTypesQuery("N");
        query.setHrm(true);
        query.setStartDate("2026-03-03");
        query.setEndDate("2026-03-05");
        try (var labs = mockConstruction(CommonLabResultData.class);
             var reports = mockConstruction(HRMResultsData.class)) {
            controller.getLabData(null, query);
            Date newest = new Date(controller.convertDate("2026-03-06").getTime() - 1);
            verify(reports.constructed().get(0)).populateHRMdocumentsResultsData(isNull(), eq("999998"),
                    eq(""), eq(""), eq(""), isNull(), eq("N"), eq(newest), eq(controller.convertDate("2026-03-03")),
                    eq(true), eq(0), eq(20), isNull());
        }
    }

    /** The acknowledgement bound each source received: documents, labs, then HRM reports. */
    private List<Date> boundsPassedToEachSource(LabDataController controller, InboxhubQuery query) {
        // CommonLabResultData's static fields read these beans. Without them, a JVM where this is
        // the first test to touch the class fails to initialize it for every later test too.
        createAndRegisterMock(PatientLabRoutingDao.class);
        createAndRegisterMock(ProviderLabRoutingDao.class);
        createAndRegisterMock(QueueDocumentLinkDao.class);
        createAndRegisterMock(SecurityInfoManager.class);
        InboxResultsDao documents = mock(InboxResultsDao.class);
        org.mockito.Mockito.doCallRealMethod().when(documents).readDocumentResults(anyString(), any(), anyString(),
                anyString(), anyString(), anyString(), anyBoolean(), anyInt(), anyInt(), anyBoolean(),
                any(), any(), any(), any());
        springUtilsMock.when(() -> SpringUtils.getBean("inboxResultsDao")).thenReturn(documents);
        ArgumentCaptor<Date> documentBound = ArgumentCaptor.forClass(Date.class);
        ArgumentCaptor<Date> labBound = ArgumentCaptor.forClass(Date.class);
        ArgumentCaptor<Date> hrmBound = ArgumentCaptor.forClass(Date.class);
        try (var labs = mockConstruction(CommonLabResultData.class);
             var hrm = mockConstruction(HRMResultsData.class)) {
            controller.getLabData(null, query);

            verify(documents).populateDocumentResultsData(eq("999998"), isNull(), eq(""), eq(""), eq(""),
                    eq(query.getStatus()), eq(true), eq(0), eq(20), eq(false), isNull(), isNull(), isNull(),
                    documentBound.capture());
            verify(labs.constructed().get(0)).populateLabResultsData(isNull(), eq("999998"), isNull(), eq(""),
                    eq(""), eq(""), eq(query.getStatus()), eq(true), eq(0), eq(100), eq(false), isNull(), isNull(),
                    isNull(), labBound.capture());
            verify(hrm.constructed().get(0)).populateHRMdocumentsResultsData(isNull(), eq("999998"), eq(""), eq(""),
                    eq(""), isNull(), eq(query.getStatus()), isNull(), isNull(), eq(true), eq(0), eq(20),
                    hrmBound.capture());
        }
        return Arrays.asList(documentBound.getValue(), labBound.getValue(), hrmBound.getValue());
    }

    private static LabResultData report(String id, String patient, String status) {
        LabResultData report = new LabResultData();
        report.setSegmentID(id);
        report.labType = "HL7";
        report.accessionNumber = "SHARED-ACCESSION";
        report.patientName = patient;
        report.acknowledgedStatus = status;
        report.setDateObj(new Date(1700000000000L));
        return report;
    }
}
