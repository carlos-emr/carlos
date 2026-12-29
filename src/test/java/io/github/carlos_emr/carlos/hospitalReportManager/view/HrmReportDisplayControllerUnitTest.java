/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.hospitalReportManager.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.hospitalReportManager.HRMReport;
import io.github.carlos_emr.carlos.hospitalReportManager.HRMReportParser;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToDemographicDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToProviderDao;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocument;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToDemographic;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToProvider;
import io.github.carlos_emr.carlos.integration.hrm.service.HrmENotificationClassifier.EventType;
import io.github.carlos_emr.carlos.integration.hrm.service.HrmENotificationClassifier.HrmENotificationMetadata;
import io.github.carlos_emr.carlos.integration.hrm.service.HrmReportStatusBanner.Banner;
import io.github.carlos_emr.carlos.integration.hrm.service.HrmReportStatusBanner.StatusKind;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/** Pins the display action at the boundary between patient access, audit and the rendered report. */
@Tag("unit")
@Tag("hrm")
@DisplayName("HRM report display and patient-linked metadata")
class HrmReportDisplayControllerUnitTest {

    private static final int REPORT_ID = 91;
    private static final int PATIENT = 4242;
    private static final String PROVIDER = "999998";
    private static final String INCLUDE = "/carlos/oscarMDS/Page";

    private final SecurityInfoManager security = mock(SecurityInfoManager.class);
    private final HRMDocumentDao documents = mock(HRMDocumentDao.class);
    private final HRMDocumentToDemographicDao patients = mock(HRMDocumentToDemographicDao.class);
    private final HRMDocumentToProviderDao providers = mock(HRMDocumentToProviderDao.class);
    private final HrmReportDisplayViewModelAssembler assembler = mock(HrmReportDisplayViewModelAssembler.class);
    private final HrmReportDisplayController display =
            new HrmReportDisplayController(security, documents, patients, providers, assembler);
    private final LoggedInInfo user = mock(LoggedInInfo.class);
    private final MockHttpServletRequest request = new MockHttpServletRequest("GET", "/hospitalReportManager/Display");
    private final MockHttpServletResponse response = new MockHttpServletResponse();
    private final HRMDocument document = new HRMDocument();
    private final HRMDocumentToDemographic link = new HRMDocumentToDemographic();

    @BeforeEach
    void setUp() {
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), user);
        request.setParameter("id", Integer.toString(REPORT_ID));
        request.setParameter("demographicNo", Integer.toString(PATIENT));
        when(user.getLoggedInProviderNo()).thenReturn(PROVIDER);
        when(security.hasPrivilege(user, "_hrm", SecurityInfoManager.READ, null)).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(user, PATIENT)).thenReturn(true);
        when(security.hasPrivilege(user, "_demographic", SecurityInfoManager.READ, Integer.toString(PATIENT)))
                .thenReturn(true);
        when(security.hasPrivilege(user, "_hrm", SecurityInfoManager.READ, Integer.toString(PATIENT)))
                .thenReturn(true);
        link.setHrmDocumentId(REPORT_ID);
        link.setDemographicNo(PATIENT);
        when(patients.findByHrmDocumentId(REPORT_ID)).thenReturn(List.of(link));
        document.setId(REPORT_ID);
        document.setReportFile("synthetic-report.xml");
    }

    @ParameterizedTest
    @CsvSource({"A, AMENDED", "C, CANCELLED"})
    void shouldShowLinkedAdmissionAndStatusBanner_whenTheProviderReadsTheReport(
            String status, StatusKind expectedKind) throws IOException {
        when(documents.find(REPORT_ID)).thenReturn(document);
        HRMReport report = mock(HRMReport.class);
        when(report.getFirstReportClass()).thenReturn("Medical Records Report");
        when(report.getFirstReportSubClass()).thenReturn("ADT^A01 Inpatient Admission");
        when(report.getSendingFacilityId()).thenReturn("FAKE-CHRIS-001");
        HrmReportDisplayViewModel view = mock(HrmReportDisplayViewModel.class);
        when(view.patientLinked()).thenReturn(true);
        when(view.reportStatus()).thenReturn(status);
        when(assembler.assemble(user, HrmReportDisplayRequest.from(request), document, report, List.of(link),
                request.getLocale())).thenReturn(view);
        HRMDocumentToProvider unread = providerLink(21, 0);
        HRMDocumentToProvider viewed = providerLink(22, 1);
        when(providers.findByHrmDocumentIdAndProviderNoList(REPORT_ID, PROVIDER))
                .thenReturn(List.of(unread, viewed));

        try (MockedStatic<HRMReportParser> parser = mockStatic(HRMReportParser.class);
                MockedStatic<LogAction> audit = mockStatic(LogAction.class)) {
            parser.when(() -> HRMReportParser.parseReport(user, document.getReportFile())).thenReturn(report);
            assertThat(execute()).isEqualTo(HrmReportDisplayController.RESULT_DISPLAY);
            audit.verify(() -> LogAction.addLog(user, LogConst.READ, LogConst.CON_HRM,
                    Integer.toString(REPORT_ID), Integer.toString(PATIENT), null));
        }

        assertThat(unread.getViewed()).isEqualTo(1);
        verify(providers).merge(unread);
        verify(providers, never()).merge(viewed);
        assertThat(request.getAttribute(HrmReportDisplayController.VIEW_MODEL_ATTR)).isSameAs(view);
        assertThat(request.getAttribute("hrmENotification")).isInstanceOfSatisfying(
                HrmENotificationMetadata.class, event -> {
                    assertThat(event.eventType()).isEqualTo(EventType.ADMISSION);
                    assertThat(event.patientLinked()).isTrue();
                });
        assertThat(request.getAttribute("hrmStatusBanner")).isInstanceOfSatisfying(Banner.class, banner -> {
            assertThat(banner.kind()).isEqualTo(expectedKind);
            assertThat(banner.rawCode()).isEqualTo(status);
            assertThat(banner.bannerRequired()).isTrue();
        });
    }

    @Test
    void shouldLeaveUnreadAndOmitPatientMetadata_whenTheFallbackReportCannotBeParsed() throws IOException {
        when(documents.findById(REPORT_ID)).thenReturn(List.of(document));
        try (MockedStatic<HRMReportParser> parser = mockStatic(HRMReportParser.class);
                MockedStatic<LogAction> audit = mockStatic(LogAction.class)) {
            assertThat(execute()).isEqualTo(HrmReportDisplayController.RESULT_DISPLAY);
            parser.verify(() -> HRMReportParser.parseReport(user, document.getReportFile()));
            audit.verifyNoInteractions();
        }
        assertThat(view().reportUnparseable()).isTrue();
        assertThat(view().reportId()).isEqualTo(REPORT_ID);
        assertNoReportDetails();
    }

    @Test
    void shouldShowOnlyTheRefusal_whenAnIncludedPatientReportIsUnavailableToTheProvider() throws IOException {
        request.setAttribute(RequestDispatcher.INCLUDE_REQUEST_URI, INCLUDE);
        when(security.isAllowedAccessToPatientRecord(user, PATIENT)).thenReturn(false);

        assertThat(execute()).isEqualTo(HrmReportDisplayController.RESULT_DISPLAY);
        assertThat(view().accessRefused()).isTrue();
        verifyNoInteractions(documents);
        assertNoReportDetails();
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldSendNotFoundOnlyForStandaloneDisplay_whenTheDocumentIsAbsent(boolean included) throws IOException {
        if (included) {
            request.setAttribute(RequestDispatcher.INCLUDE_REQUEST_URI, INCLUDE);
        }

        assertThat(execute()).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(included ? HttpServletResponse.SC_OK : HttpServletResponse.SC_NOT_FOUND);
        assertThat(request.getAttribute(HrmReportDisplayController.VIEW_MODEL_ATTR)).isNull();
        assertNoReportDetails();
    }

    private String execute() throws IOException {
        try (MockedStatic<CurrentRequest> servlet = mockStatic(CurrentRequest.class)) {
            servlet.when(CurrentRequest::getRequest).thenReturn(request);
            servlet.when(CurrentRequest::getResponse).thenReturn(response);
            return display.execute();
        }
    }

    private HrmReportDisplayViewModel view() {
        return (HrmReportDisplayViewModel) request.getAttribute(HrmReportDisplayController.VIEW_MODEL_ATTR);
    }

    private void assertNoReportDetails() {
        verifyNoInteractions(providers, assembler);
        assertThat(request.getAttribute("hrmENotification")).isNull();
        assertThat(request.getAttribute("hrmStatusBanner")).isNull();
    }

    private static HRMDocumentToProvider providerLink(int id, int viewed) {
        var row = new HRMDocumentToProvider();
        row.setId(id);
        row.setProviderNo(PROVIDER);
        row.setHrmDocumentId(REPORT_ID);
        row.setViewed(viewed);
        return row;
    }
}
