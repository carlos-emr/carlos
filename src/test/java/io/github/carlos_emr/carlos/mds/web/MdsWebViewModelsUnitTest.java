/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.mds.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Locale;
import java.util.Map;

import jakarta.persistence.PersistenceException;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.documentManager.inbox.QueuedDocumentsViewModel;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.MessageHandler;
import io.github.carlos_emr.carlos.lab.ca.on.CommonLabResultData;
import io.github.carlos_emr.carlos.lab.pageUtil.LabPatientController;
import io.github.carlos_emr.carlos.lab.service.LabAssignmentReviewService;
import io.github.carlos_emr.carlos.lab.service.LabPatientUnlinkService;
import io.github.carlos_emr.carlos.lab.service.MrpRoutingService;
import io.github.carlos_emr.carlos.managers.AppointmentManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.mds.data.MDSSegmentData;
import io.github.carlos_emr.carlos.mds.data.PatientData;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Unit tests for the Wave 4 {@code oscarMDS} view models, assemblers, and JSON negotiation helper.
 *
 * @since 2026-12-31
 */
@Tag("unit")
@Tag("lab")
@DisplayName("oscarMDS view models and assemblers")
class MdsWebViewModelsUnitTest {

    @Test
    @DisplayName("should sort doctors and residents by formatted name")
    void shouldSortProviders_byFormattedName() {
        ProviderDao providers = mock(ProviderDao.class);
        Provider second = provider("102", "Zebra", "FAKE", "1");
        Provider first = provider("101", "Alpha", "FAKE", "1");
        when(providers.getProvidersByType(ProviderDao.PR_TYPE_DOCTOR)).thenReturn(List.of(second));
        when(providers.getProvidersByType(ProviderDao.PR_TYPE_RESIDENT)).thenReturn(List.of(first));

        SelectProviderAltViewModel vm = new SelectProviderAltViewModelAssembler(providers).assemble("77", "101");

        assertThat(vm.docId()).isEqualTo("77");
        assertThat(vm.selectedProviderNo()).isEqualTo("101");
        assertThat(vm.providers()).extracting(p -> p.providerNo()).containsExactly("101", "102");
    }

    @Test
    @DisplayName("should reject invalid DOB search without querying DemographicDao")
    void shouldRejectInvalidDobSearch_beforeQueryingDao() {
        DemographicDao demographics = mock(DemographicDao.class);
        ProviderDao providers = mock(ProviderDao.class);
        PatientSearchViewModelAssembler assembler = new PatientSearchViewModelAssembler(
                demographics, providers, id -> mock(MessageHandler.class));

        PatientSearchViewModel vm = assembler.assemble("", "42", "HL7", "not-a-date", "search_dob",
                "last_name", "0", "500", Locale.ENGLISH);

        assertThat(vm.searchUnavailable()).isTrue();
        assertThat(vm.searchErrorMessage()).isEqualTo("oscarMDS.patientSearch.errorInvalidDate");
        assertThat(vm.hasSearch()).isFalse();
        verify(demographics, never()).findLabPatientChoices(anyString(), anyString(), anyString(), anyInt(), anyInt());
    }

    @Test
    @DisplayName("should sanitize invalid orderby and report database failure safely")
    void shouldReportDatabaseError_whenPatientSearchThrowsPersistenceException() {
        DemographicDao demographics = mock(DemographicDao.class);
        ProviderDao providers = mock(ProviderDao.class);
        when(demographics.findLabPatientChoices("search_name", "FAKE", "last_name", 0, 500))
                .thenThrow(new PersistenceException("boom"));
        PatientSearchViewModelAssembler assembler = new PatientSearchViewModelAssembler(
                demographics, providers, id -> mock(MessageHandler.class));

        PatientSearchViewModel vm = assembler.assemble("", "", "", "FAKE", "search_name",
                "last_name; DROP TABLE demographic", "0", "999", Locale.ENGLISH);

        assertThat(vm.searchUnavailable()).isTrue();
        assertThat(vm.searchErrorMessage()).isEqualTo("oscarMDS.patientSearch.errorDatabase");
        assertThat(vm.patientRows()).isEmpty();
    }

    @Test
    @DisplayName("should assemble MDS segment display safely when patient record is absent")
    void shouldAssembleMdsSegmentSafely_whenPatientIsMissing() {
        MDSSegmentData segmentData = new MDSSegmentData();
        segmentData.reportDate = "01-Jan-2026";
        segmentData.reportStatus = "Final";
        segmentData.clientNo = "C1";
        segmentData.accessionNo = "A1";
        CommonLabResultData clrd = mock(CommonLabResultData.class);
        when(clrd.getMatchingLabs("55", "MDS")).thenReturn("55");
        when(clrd.getDemographicNo("55", "MDS")).thenReturn("12");
        PatientData patientData = mock(PatientData.class);
        when(patientData.getPatient("55")).thenReturn(null);
        AppointmentManager appointments = mock(AppointmentManager.class);
        when(appointments.getNextAppointmentDate(12)).thenReturn("2027-02-03");

        MdsSegmentDisplayViewModelAssembler assembler = new MdsSegmentDisplayViewModelAssembler(
                appointments, () -> segmentData, () -> clrd, () -> patientData);

        MdsSegmentDisplayViewModel vm = assembler.assemble("55", "999998", null, "N");

        assertThat(vm.segmentId()).isEqualTo("55");
        assertThat(vm.calledFromEChart()).isTrue();
        assertThat(vm.hasDemo()).isTrue();
        assertThat(vm.nextAppointment()).isEqualTo("2027-02-03");
        assertThat(vm.patientName()).isEmpty();
        assertThat(vm.patientSearchUrl()).isEqualTo("/oscarMDS/SearchPatient?labType=MDS&segmentID=55&name=");
        assertThat(vm.apptHistoryUrl()).contains("demographic_no=12");
        assertThat(vm.versions()).isEmpty();
    }

    @Test
    @DisplayName("should build JSON-safe client data and queue summaries from QueuedDocumentsViewModel")
    void shouldBuildQueueClientData_fromQueuedDocumentsViewModel() {
        QueuedDocumentsViewModel vm = new QueuedDocumentsViewModel(
                Map.of(1, "Default"),
                Map.of(1, List.of(10, 11)),
                Map.of(-1, List.of(10), 42, List.of(11)),
                ";-1=Not, Assigned;42=FAKE, Pat",
                Map.of(10, "N"),
                List.of(10, 11));

        assertThat(vm.queueEntries()).containsExactly(new QueuedDocumentsViewModel.QueueSummary("1", "Default", 2));
        QueuedDocumentsViewModel.QueueClientData data = vm.clientData("999998", "999998", "Documents", "HL7");
        assertThat(data.queueDocNos()).containsEntry("1", List.of("10", "11"));
        assertThat(data.patientIdNames()).containsEntry("-1", "Not, Assigned").containsEntry("42", "FAKE, Pat");
        assertThat(data.docType()).containsEntry("10", "DOC").containsEntry("11", "DOC");
        assertThat(data.docStatus()).containsEntry("10", "N");
    }

    @Test
    @DisplayName("should return JSON for XMLHttpRequest patient match calls")
    void shouldReturnJson_whenMatchUsesXmlHttpRequestHeader() throws Exception {
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        MrpRoutingService mrpRouting = mock(MrpRoutingService.class);
        LabPatientController controller = new LabPatientController(mock(PatientLabRoutingDao.class),
                mock(LabAssignmentReviewService.class), mrpRouting, mock(LabPatientUnlinkService.class),
                mock(PatientSearchViewModelAssembler.class));
        LoggedInInfo user = new LoggedInInfo();
        user.setLoggedInProvider(new Provider("999998"));
        when(security.hasPrivilege(user, "_lab", "w", null)).thenReturn(true);

        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/oscarMDS/PatientMatch");
        request.addHeader("X-Requested-With", "XMLHttpRequest");
        request.setParameter("labNo", "555");
        request.setParameter("labType", "HL7");
        request.setParameter("assignmentRevision", "rev-1");
        request.setParameter("demographicNo", "42");
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), user);
        MockHttpServletResponse response = new MockHttpServletResponse();

        String view = PageRequests.answer(controller, "match", security, request, response);

        assertThat(view).isNull();
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentType()).startsWith("application/json");
        assertThat(response.getContentAsString()).isEqualTo("{\"success\":true}");
    }

    private static Provider provider(String no, String lastName, String firstName, String status) {
        Provider provider = new Provider(no);
        provider.setLastName(lastName);
        provider.setFirstName(firstName);
        provider.setStatus(status);
        return provider;
    }
}
