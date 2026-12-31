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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.hospitalReportManager.HRMReport;
import io.github.carlos_emr.carlos.hospitalReportManager.HRMReportParser;
import io.github.carlos_emr.carlos.hospitalReportManager.HRMUtil;
import io.github.carlos_emr.carlos.hospitalReportManager.HrmAttachmentNotPrintableException;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToDemographicDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToProviderDao;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocument;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToDemographic;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToProvider;
import io.github.carlos_emr.carlos.hospitalReportManager.service.HrmReportPrintService;
import io.github.carlos_emr.carlos.hospitalReportManager.view.HrmDocumentListViewModel.HrmDocumentListRow;
import io.github.carlos_emr.carlos.integration.hrm.service.HrmENotificationClassifier.EventType;
import io.github.carlos_emr.carlos.integration.hrm.service.HrmENotificationClassifier.HrmENotificationMetadata;
import io.github.carlos_emr.carlos.integration.hrm.service.HrmReportStatusBanner.Banner;
import io.github.carlos_emr.carlos.integration.hrm.service.HrmReportStatusBanner.StatusKind;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.PDFGenerationException;
import jakarta.servlet.RequestDispatcher;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.ui.ExtendedModelMap;

/** One report, the list of a patient and the print, through the page servlet: rights, audit and what the pages get. */
@Tag("unit")
@Tag("hrm")
@Tag("security")
class HrmReportControllerUnitTest extends CarlosUnitTestBase {

    private static final int REPORT_ID = 91;
    private static final int PATIENT = 4242;
    private static final String PROVIDER = "999998";
    private static final String SHOW = "/hospitalReportManager/Display";
    private static final String REPORT_PAGE = "/WEB-INF/jsp/hospitalReportManager/displayHRMReport.jsp";

    private final SecurityInfoManager security = mock(SecurityInfoManager.class);
    private final HRMDocumentDao documents = mock(HRMDocumentDao.class);
    private final HRMDocumentToDemographicDao patients = mock(HRMDocumentToDemographicDao.class);
    private final HRMDocumentToProviderDao providers = mock(HRMDocumentToProviderDao.class);
    private final HrmReportDisplayViewModelAssembler assembler = mock(HrmReportDisplayViewModelAssembler.class);
    private final HrmReportPrintService prints = mock(HrmReportPrintService.class);
    private final HrmReportController controller =
            new HrmReportController(security, documents, patients, providers, assembler, prints);
    private final PageServletFixture pages =
            PageServletFixture.with(security, HrmReportController.class, () -> controller);
    private final LoggedInInfo user = new LoggedInInfo();
    private final HRMDocument document = new HRMDocument();

    @BeforeEach
    void setUp() {
        Provider provider = new Provider();
        provider.setProviderNo(PROVIDER);
        user.setLoggedInProvider(provider);
        when(security.hasPrivilege(user, "_hrm", "r", null)).thenReturn(true);
        permit(PATIENT);
        file(REPORT_ID, PATIENT);
        document.setId(REPORT_ID);
        document.setReportFile("synthetic-report.xml");
    }

    @AfterEach
    void close() {
        pages.close();
    }

    private void permit(int patient) {
        when(security.isAllowedAccessToPatientRecord(user, patient)).thenReturn(true);
        when(security.hasPrivilege(user, "_demographic", "r", Integer.toString(patient))).thenReturn(true);
        when(security.hasPrivilege(user, "_hrm", "r", Integer.toString(patient))).thenReturn(true);
    }

    private List<HRMDocumentToDemographic> file(int report, int patient) {
        HRMDocumentToDemographic link = new HRMDocumentToDemographic();
        link.setHrmDocumentId(report);
        link.setDemographicNo(patient);
        List<HRMDocumentToDemographic> links = List.of(link);
        when(patients.findByHrmDocumentId(report)).thenReturn(links);
        return links;
    }

    private MockHttpServletRequest request(String address) {
        MockHttpServletRequest request = pages.signedIn("GET", address);
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), user);
        return request;
    }

    @Nested
    class Report {

        private final MockHttpServletRequest request = request(SHOW);

        @BeforeEach
        void askForTheReport() {
            request.setParameter("id", Integer.toString(REPORT_ID));
            request.setParameter("demographicNo", Integer.toString(PATIENT));
        }

        @ParameterizedTest
        @CsvSource({"A, AMENDED", "C, CANCELLED"})
        void shouldShowLinkedAdmissionAndStatusBanner_whenTheProviderReadsTheReport(
                String status, StatusKind expectedKind) throws Exception {
            when(documents.findById(REPORT_ID)).thenReturn(List.of(document));
            HRMReport report = mock(HRMReport.class);
            when(report.getFirstReportClass()).thenReturn("Medical Records Report");
            when(report.getFirstReportSubClass()).thenReturn("ADT^A01 Inpatient Admission");
            when(report.getSendingFacilityId()).thenReturn("FAKE-CHRIS-001");
            HrmReportDisplayViewModel view = mock(HrmReportDisplayViewModel.class);
            when(view.patientLinked()).thenReturn(true);
            when(view.reportStatus()).thenReturn(status);
            List<HRMDocumentToDemographic> links = file(REPORT_ID, PATIENT);
            when(assembler.assemble(user, HrmReportDisplayRequest.from(request), document, report, links,
                    request.getLocale())).thenReturn(view);
            HRMDocumentToProvider unread = providerLink(21, 0);
            HRMDocumentToProvider viewed = providerLink(22, 1);
            when(providers.findByHrmDocumentIdAndProviderNoList(REPORT_ID, PROVIDER))
                    .thenReturn(List.of(unread, viewed));

            try (MockedStatic<HRMReportParser> parser = mockStatic(HRMReportParser.class)) {
                parser.when(() -> HRMReportParser.parseReport(user, document.getReportFile())).thenReturn(report);
                assertThat(pages.send(request).getForwardedUrl()).isEqualTo(REPORT_PAGE);
            }

            logActionMock.verify(() -> LogAction.addLog(user, LogConst.READ, LogConst.CON_HRM,
                    Integer.toString(REPORT_ID), Integer.toString(PATIENT), null));
            assertThat(unread.getViewed()).isEqualTo(1);
            verify(providers).merge(unread);
            verify(providers, never()).merge(viewed);
            assertThat(request.getAttribute("hrmReportViewModel")).isSameAs(view);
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
        void shouldLeaveUnreadAndOmitPatientMetadata_whenTheReportCannotBeParsed() throws Exception {
            when(documents.findById(REPORT_ID)).thenReturn(List.of(document));
            try (MockedStatic<HRMReportParser> parser = mockStatic(HRMReportParser.class)) {
                assertThat(pages.send(request).getForwardedUrl()).isEqualTo(REPORT_PAGE);
                parser.verify(() -> HRMReportParser.parseReport(user, document.getReportFile()));
            }
            logActionMock.verifyNoInteractions();
            assertThat(request.getAttribute("hrmReportViewModel"))
                    .isInstanceOfSatisfying(HrmReportDisplayViewModel.class, view -> {
                        assertThat(view.reportUnparseable()).isTrue();
                        assertThat(view.reportId()).isEqualTo(REPORT_ID);
                    });
            assertThat(request.getAttribute("hrmENotification")).isNull();
            assertThat(request.getAttribute("hrmStatusBanner")).isNull();
            verifyNoInteractions(providers, assembler);
        }

        @Test
        void shouldShowOnlyTheRefusal_whenAnIncludedPatientReportIsUnavailableToTheProvider() throws Exception {
            when(security.isAllowedAccessToPatientRecord(user, PATIENT)).thenReturn(false);
            include();

            assertThat(pages.send(request).getIncludedUrl()).isEqualTo(REPORT_PAGE);

            // The servlet takes the values of an included page back afterwards, so they are read from the handler.
            ExtendedModelMap model = new ExtendedModelMap();
            controller.show(request, new MockHttpServletResponse(), user, model);
            assertThat(model).containsOnlyKeys("hrmReportViewModel");
            assertThat(((HrmReportDisplayViewModel) model.get("hrmReportViewModel")).accessRefused()).isTrue();
            verifyNoInteractions(documents, providers, assembler);
        }

        @Test
        void shouldAnswer403_whenTheReportIsFiledToAPatientWhoseChartIsClosed() throws Exception {
            when(security.isAllowedAccessToPatientRecord(user, PATIENT)).thenReturn(false);

            assertThat(pages.send(request).getStatus()).isEqualTo(403);

            verifyNoInteractions(documents, providers, assembler);
        }

        @Test
        void shouldLeaveTheInboxAsItIs_whenTheRightIsMissing() throws Exception {
            when(security.hasPrivilege(user, "_hrm", "r", null)).thenReturn(false);

            assertThat(pages.send(request).getStatus()).isEqualTo(403);
            include();
            MockHttpServletResponse included = pages.send(request);

            assertThat(included.getStatus()).isEqualTo(200);
            assertThat(included.getContentAsString()).isEmpty();
            assertThat(included.getIncludedUrl()).isNull();
            verifyNoInteractions(patients, documents, providers, assembler);
        }

        @ParameterizedTest
        @CsvSource({"91, false", "91, true", "0, false", "x, false", "x, true"})
        void shouldAnswer404OnlyToTheBrowser_whenThereIsNoSuchReport(String id, boolean included) throws Exception {
            request.setParameter("id", id);
            if (included) {
                include();
            }

            MockHttpServletResponse response = pages.send(request);

            assertThat(response.getStatus()).isEqualTo(included ? 200 : 404);
            assertThat(response.getForwardedUrl()).isNull();
            assertThat(response.getIncludedUrl()).isNull();
            verifyNoInteractions(providers, assembler);
        }

        private void include() {
            request.setAttribute(RequestDispatcher.INCLUDE_REQUEST_URI, PageServletFixture.CONTEXT_PATH + SHOW);
            request.setAttribute(RequestDispatcher.INCLUDE_CONTEXT_PATH, PageServletFixture.CONTEXT_PATH);
            request.setAttribute(RequestDispatcher.INCLUDE_SERVLET_PATH, SHOW);
        }

        private HRMDocumentToProvider providerLink(int id, int viewed) {
            var row = new HRMDocumentToProvider();
            row.setId(id);
            row.setProviderNo(PROVIDER);
            row.setHrmDocumentId(REPORT_ID);
            row.setViewed(viewed);
            return row;
        }
    }

    /** The chart opens the list of one patient. A patient whose chart is closed is refused before anything is read. */
    @Nested
    class ReportsOfAPatient {

        private final MockHttpServletRequest request = request("/hospitalReportManager/ViewDocList");

        @BeforeEach
        void askForThePatient() {
            request.setParameter("demographic_no", Integer.toString(PATIENT));
        }

        private HrmDocumentListViewModel list(String orderBy, boolean orderAsc,
                                              List<HashMap<String, ?>> found) throws Exception {
            try (MockedStatic<HRMUtil> util = mockStatic(HRMUtil.class)) {
                util.when(() -> HRMUtil.listHRMDocumentsWithUnreadable(
                        user, orderBy, orderAsc, Integer.toString(PATIENT))).thenReturn(new ArrayList<>(found));
                assertThat(pages.send(request).getForwardedUrl())
                        .isEqualTo("/WEB-INF/jsp/hospitalReportManager/displayHRMDocList.jsp");
            }
            return (HrmDocumentListViewModel) request.getAttribute("hrmDocListViewModel");
        }

        @Test
        void shouldListTheNewestFirst_whenNoOrderIsNamed() throws Exception {
            assertThat(list("report_date", false, List.of())).satisfies(view -> {
                assertThat(view.demographicNo()).isEqualTo(Integer.toString(PATIENT));
                assertThat(view.orderBy()).isEqualTo("report_date");
                assertThat(view.orderAsc()).isFalse();
                assertThat(view.documents()).isEmpty();
            });
        }

        @Test
        void shouldMarkEachReport_whenDocumentsExist() throws Exception {
            request.setParameter("orderBy", "time_received");
            request.setParameter("orderAsc", "true");
            var report = new HashMap<String, Object>(Map.of("id", 77, "report_type", "Diagnostic Imaging",
                    "description", "FAKE Chest X-Ray", "report_status", "S", "report_date", "2026-10-15",
                    "time_received", "2026-10-15 12:00:00", "category", "Radiology", "class_subclass", "DI / X-Ray",
                    "duplicateLabIds", "71,72", "versionCancelled", true));
            var unreadable = new HashMap<String, Object>(Map.of("id", 78, "unreadable", true, "tooLarge", true));

            HrmDocumentListViewModel view = list("time_received", true, List.of(report, unreadable));

            assertThat(view.orderBy()).isEqualTo("time_received");
            assertThat(view.orderAsc()).isTrue();
            assertThat(view.documents()).containsExactly(
                    new HrmDocumentListRow("77", "Diagnostic Imaging", "FAKE Chest X-Ray", "S", "2026-10-15",
                            "2026-10-15 12:00:00", "Radiology", "DI / X-Ray", "71,72"),
                    new HrmDocumentListRow("78", "", "", "", "", "", "", "", ""));
            assertThat(request.getAttribute("hrmUnreadableIds")).isEqualTo(Set.of("78"));
            assertThat(request.getAttribute("hrmTooLargeIds")).isEqualTo(Set.of("78"));
            assertThat(request.getAttribute("hrmVersionCancelledIds")).isEqualTo(Set.of("77"));
        }

        @Test
        @DisplayName("report identifiers tie notifications to their own row, even with incomplete list entries")
        void shouldIdentifyOnlyActualNotifications_whenMixingOrdinaryAndIncompleteReports() throws Exception {
            request.setParameter("orderBy", "   ");
            var admission = new HashMap<String, Object>(Map.of("id", 91, "report_type", "Medical Records Report",
                    "class_subclass", "ADT^A01 Inpatient Admission", "description", "FAKE CHRIS eNotification"));
            var summary = new HashMap<String, Object>(Map.of("id", 92, "description", "Routine discharge summary",
                    "class_subclass", "Discharge Summary"));
            var found = new ArrayList<HashMap<String, ?>>();
            found.add(null);
            found.add(new HashMap<>());
            found.add(admission);
            found.add(summary);

            HrmDocumentListViewModel view = list("report_date", false, found);

            assertThat(view.orderBy()).isEqualTo("report_date");
            assertThat(view.documents()).extracting(HrmDocumentListRow::id).containsExactly("91", "92");
            assertThat(view.documents().get(1).reportType()).isEmpty();
            var notifications = (Map<?, ?>) request.getAttribute("hrmENotificationsById");
            assertThat(notifications).hasSize(1);
            assertThat(notifications.get("91")).isInstanceOfSatisfying(HrmENotificationMetadata.class, event -> {
                assertThat(event.eventType()).isEqualTo(EventType.ADMISSION);
                assertThat(event.patientLinked()).isTrue();
            });
        }

        @Test
        void shouldNotShowAnEmptyList_whenTheReportsCannotBeRead() throws Exception {
            try (MockedStatic<HRMUtil> util = mockStatic(HRMUtil.class)) {
                util.when(() -> HRMUtil.listHRMDocumentsWithUnreadable(any(), any(), org.mockito.ArgumentMatchers.anyBoolean(),
                        any())).thenThrow(new IllegalStateException("FAKE failure"));

                assertThat(pages.send(request).getStatus()).isEqualTo(500);
            }
        }

        @Test
        void shouldRefuse_whenPatientIsLocked() throws Exception {
            when(security.isAllowedAccessToPatientRecord(user, PATIENT)).thenReturn(false);

            assertRefusedBeforeReading();
        }

        @ParameterizedTest
        @ValueSource(strings = {"_demographic", "_hrm"})
        void shouldRefuse_whenPatientScopedRightIsMissing(String object) throws Exception {
            when(security.hasPrivilege(user, object, "r", Integer.toString(PATIENT))).thenReturn(false);

            assertRefusedBeforeReading();
        }

        @Test
        void shouldRefuse_whenModuleRightIsMissing() throws Exception {
            when(security.hasPrivilege(user, "_hrm", "r", null)).thenReturn(false);

            assertRefusedBeforeReading();
        }

        private void assertRefusedBeforeReading() throws Exception {
            try (MockedStatic<HRMUtil> util = mockStatic(HRMUtil.class)) {
                assertThat(pages.send(request).getStatus()).isEqualTo(403);
                util.verifyNoInteractions();
            }
        }

        @ParameterizedTest
        @ValueSource(strings = {"", "0", "x"})
        void shouldShowAnEmptyList_whenNoPatientIsNamed(String patient) throws Exception {
            request.setParameter("demographic_no", patient);
            try (MockedStatic<HRMUtil> util = mockStatic(HRMUtil.class)) {
                assertThat(pages.send(request).getStatus()).isEqualTo(200);
                util.verifyNoInteractions();
            }

            assertThat(((HrmDocumentListViewModel) request.getAttribute("hrmDocListViewModel")).documents()).isEmpty();
            verify(security, never()).isAllowedAccessToPatientRecord(any(LoggedInInfo.class), anyInt());
        }
    }

    @Nested
    class Print {

        private static final byte[] PDF = "%PDF-1.4 FAKE".getBytes(StandardCharsets.US_ASCII);

        private final MockHttpServletRequest request = request("/hospitalReportManager/PrintHRMReport");

        @BeforeEach
        void askForTwoReports() {
            request.setParameter("hrmReportId", "91", "102");
            permit(7);
            file(102, 7);
        }

        @Test
        void shouldSendOnePdfWithoutANameInIt_whenEachReportMayBeRead() throws Exception {
            when(prints.print(user, List.of(91, 102))).thenReturn(PDF);

            MockHttpServletResponse response = pages.send(request);

            assertThat(response.getStatus()).isEqualTo(200);
            assertThat(response.getContentType()).isEqualTo("application/pdf");
            assertThat(response.getHeader("Content-Disposition")).matches("attachment; filename=\"HRMReport_\\d+\\.pdf\"");
            assertThat(response.getContentAsByteArray()).isEqualTo(PDF);
        }

        @Test
        void shouldPrintAReportOfNoPatient_whenTheUserHasTheModuleRight() throws Exception {
            request.setParameter("hrmReportId", "103");
            when(patients.findByHrmDocumentId(103)).thenReturn(List.of());
            when(prints.print(user, List.of(103))).thenReturn(PDF);

            assertThat(pages.send(request).getContentAsByteArray()).isEqualTo(PDF);

            verify(security, never()).isAllowedAccessToPatientRecord(any(LoggedInInfo.class), anyInt());
        }

        @Test
        void shouldRefuseTheWholePacket_whenOneReportIsFiledToALockedPatient() throws Exception {
            when(security.hasPrivilege(user, "_hrm", "r", "7")).thenReturn(false);

            MockHttpServletResponse response = pages.send(request);

            assertThat(response.getStatus()).isEqualTo(403);
            assertThat(response.getHeader("Content-Disposition")).isNull();
            verifyNoInteractions(prints);
        }

        @ParameterizedTest
        @ValueSource(strings = {"../patient-name", "", "7.5"})
        void shouldAnswer400_whenOneNumberCannotBeRead(String unreadable) throws Exception {
            request.setParameter("hrmReportId", "91", unreadable);

            assertThat(pages.send(request).getStatus()).isEqualTo(400);

            verifyNoInteractions(prints);
        }

        @Test
        void shouldAnswer400_whenNoReportIsNamed() throws Exception {
            request.removeParameter("hrmReportId");

            assertThat(pages.send(request).getStatus()).isEqualTo(400);

            verifyNoInteractions(prints);
        }

        @Test
        void shouldAskForTheDownload_whenAnAttachmentCannotBePrinted() throws Exception {
            when(prints.print(user, List.of(91, 102))).thenThrow(new HrmAttachmentNotPrintableException());

            MockHttpServletResponse response = pages.send(request);

            assertThat(response.getStatus()).isEqualTo(422);
            assertThat(request.getAttribute("carlosRefusalKey")).isEqualTo("hrm.print.attachmentNotPrintable");
            assertThat(response.getHeader("Content-Disposition")).isNull();
            assertThat(response.getContentAsByteArray()).isEmpty();
        }

        @Test
        void shouldSendNoPartOfThePacket_whenAReportCannotBePrinted() throws Exception {
            when(prints.print(user, List.of(91, 102))).thenThrow(new PDFGenerationException("FAKE failure"));

            MockHttpServletResponse response = pages.send(request);

            assertThat(response.getStatus()).isEqualTo(500);
            assertThat(response.getContentType()).isNotEqualTo("application/pdf");
            assertThat(response.getHeader("Content-Disposition")).isNull();
            assertThat(response.getContentAsString()).doesNotContain("FAKE");
        }
    }
}
