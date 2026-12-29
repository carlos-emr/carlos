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
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.hospitalReportManager.gate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;

import jakarta.servlet.http.HttpServletRequest;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.hospitalReportManager.HRMUtil;
import io.github.carlos_emr.carlos.hospitalReportManager.view.HrmDocumentListViewModel;
import io.github.carlos_emr.carlos.hospitalReportManager.view.HrmDocumentListViewModel.HrmDocumentListRow;
import io.github.carlos_emr.carlos.integration.hrm.service.HrmENotificationClassifier.EventType;
import io.github.carlos_emr.carlos.integration.hrm.service.HrmENotificationClassifier.HrmENotificationMetadata;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/**
 * The chart's HRM Documents popup lists one patient's reports. Its gate refuses a patient the
 * provider is locked out of before the page reads anything.
 */
@Tag("unit")
@Tag("hrm")
@Tag("security")
@DisplayName("ViewHRMDocListController patient access")
class ViewHRMDocListControllerUnitTest extends CarlosUnitTestBase {

    private static final int PATIENT = 4242;

    private final SecurityInfoManager security = mock(SecurityInfoManager.class);
    private final LoggedInInfo user = mock(LoggedInInfo.class);
    private MockedStatic<CurrentRequest> servletActionContextMock;
    private MockedStatic<LoggedInInfo> loggedInInfoMock;
    private MockHttpServletRequest request;

    @BeforeEach
    void setUp() {
        registerMock(SecurityInfoManager.class, security);
        request = new MockHttpServletRequest("GET", "/hospitalReportManager/ViewDocList");
        servletActionContextMock = mockStatic(CurrentRequest.class);
        servletActionContextMock.when(CurrentRequest::getRequest).thenReturn(request);
        loggedInInfoMock = mockStatic(LoggedInInfo.class);
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class))).thenReturn(user);
        when(security.hasPrivilege(user, "_hrm", "r", null)).thenReturn(true);
    }

    @AfterEach
    void tearDown() {
        loggedInInfoMock.close();
        servletActionContextMock.close();
    }

    private void permitPatient() {
        when(security.isAllowedAccessToPatientRecord(user, PATIENT)).thenReturn(true);
        when(security.hasPrivilege(user, "_demographic", "r", Integer.toString(PATIENT))).thenReturn(true);
        when(security.hasPrivilege(user, "_hrm", "r", Integer.toString(PATIENT))).thenReturn(true);
    }

    @Test
    @DisplayName("should list the reports of a patient the provider may read")
    void shouldForwardToList_whenPatientIsReadable() throws Exception {
        request.setParameter("demographic_no", Integer.toString(PATIENT));
        permitPatient();

        assertThat(newController(ViewHRMDocListController.class).execute()).isEqualTo(PageSupport.SUCCESS);
        Object vmAttr = request.getAttribute(ViewHRMDocListController.VIEW_MODEL_ATTR);
        assertThat(vmAttr).isInstanceOf(io.github.carlos_emr.carlos.hospitalReportManager.view.HrmDocumentListViewModel.class);
        var vm = (io.github.carlos_emr.carlos.hospitalReportManager.view.HrmDocumentListViewModel) vmAttr;
        assertThat(vm.demographicNo()).isEqualTo(Integer.toString(PATIENT));
        assertThat(vm.orderBy()).isEqualTo("report_date");
        assertThat(vm.orderAsc()).isFalse();
    }

    @Test
    @DisplayName("should populate immutable hrmDocListViewModel rows from HRMUtil")
    void shouldPopulateViewModelRows_whenDocumentsExist() throws Exception {
        request.setParameter("demographic_no", Integer.toString(PATIENT));
        request.setParameter("orderBy", "time_received");
        request.setParameter("orderAsc", "true");
        permitPatient();

        java.util.HashMap<String, Object> doc = new java.util.HashMap<>();
        doc.put("id", 77);
        doc.put("report_type", "Diagnostic Imaging");
        doc.put("description", "FAKE Chest X-Ray");
        doc.put("report_status", "S");
        doc.put("report_date", "2026-10-15");
        doc.put("time_received", "2026-10-15 12:00:00");
        doc.put("category", "Radiology");
        doc.put("class_subclass", "DI / X-Ray");
        doc.put("duplicateLabIds", "71,72");
        doc.put("versionCancelled", true);
        java.util.ArrayList<java.util.HashMap<String, ? extends Object>> docs = new java.util.ArrayList<>();
        docs.add(doc);
        java.util.HashMap<String, Object> unreadable = new java.util.HashMap<>();
        unreadable.put("id", 78);
        unreadable.put("unreadable", true);
        unreadable.put("tooLarge", true);
        docs.add(unreadable);

        try (MockedStatic<io.github.carlos_emr.carlos.hospitalReportManager.HRMUtil> hrmUtilMock =
                     mockStatic(io.github.carlos_emr.carlos.hospitalReportManager.HRMUtil.class)) {
            hrmUtilMock.when(() -> io.github.carlos_emr.carlos.hospitalReportManager.HRMUtil.listHRMDocumentsWithUnreadable(
                    user, "time_received", true, Integer.toString(PATIENT))).thenReturn(docs);

            assertThat(newController(ViewHRMDocListController.class).execute()).isEqualTo(PageSupport.SUCCESS);
        }

        var vm = (io.github.carlos_emr.carlos.hospitalReportManager.view.HrmDocumentListViewModel)
                request.getAttribute(ViewHRMDocListController.VIEW_MODEL_ATTR);
        assertThat(vm).isNotNull();
        assertThat(vm.orderBy()).isEqualTo("time_received");
        assertThat(vm.orderAsc()).isTrue();
        assertThat(vm.documents()).hasSize(2);
        assertThat(request.getAttribute("hrmUnreadableIds")).isEqualTo(java.util.Set.of("78"));
        assertThat(request.getAttribute("hrmTooLargeIds")).isEqualTo(java.util.Set.of("78"));
        assertThat(request.getAttribute("hrmVersionCancelledIds")).isEqualTo(java.util.Set.of("77"));
        assertThat(vm.documents().get(0).id()).isEqualTo("77");
        assertThat(vm.documents().get(0).description()).isEqualTo("FAKE Chest X-Ray");
        assertThat(vm.documents().get(0).duplicateLabIds()).isEqualTo("71,72");
    }

    @Test
    @DisplayName("report identifiers tie notifications to their own row, even with incomplete list entries")
    void shouldIdentifyOnlyActualNotifications_whenMixingOrdinaryAndIncompleteReports() throws Exception {
        request.setParameter("demographic_no", Integer.toString(PATIENT));
        request.setParameter("orderBy", "   ");
        permitPatient();

        var admission = new HashMap<String, Object>();
        admission.put("id", 91);
        admission.put("report_type", "Medical Records Report");
        admission.put("class_subclass", "ADT^A01 Inpatient Admission");
        admission.put("description", "FAKE CHRIS eNotification");
        var summary = new HashMap<String, Object>();
        summary.put("id", 92);
        summary.put("description", "Routine discharge summary");
        summary.put("class_subclass", "Discharge Summary");
        var docs = new ArrayList<HashMap<String, ?>>();
        docs.add(null);
        docs.add(new HashMap<>());
        docs.add(admission);
        docs.add(summary);

        try (MockedStatic<HRMUtil> documents = mockStatic(HRMUtil.class)) {
            documents.when(() -> HRMUtil.listHRMDocumentsWithUnreadable(
                            user, "report_date", false, Integer.toString(PATIENT)))
                    .thenReturn(docs);
            assertThat(newController(ViewHRMDocListController.class).execute()).isEqualTo(PageSupport.SUCCESS);
        }

        var view = (HrmDocumentListViewModel) request.getAttribute(ViewHRMDocListController.VIEW_MODEL_ATTR);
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
    @DisplayName("should refuse the list of a patient the provider is locked out of")
    void shouldRefuse_whenPatientIsLocked() {
        request.setParameter("demographic_no", Integer.toString(PATIENT));
        permitPatient();
        when(security.isAllowedAccessToPatientRecord(user, PATIENT)).thenReturn(false);

        assertThatThrownBy(() -> newController(ViewHRMDocListController.class).execute())
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required patient read access");
    }

    @ParameterizedTest
    @ValueSource(strings = {"_demographic", "_hrm"})
    @DisplayName("should refuse the list when a right is withheld for that patient")
    void shouldRefuse_whenPatientScopedRightIsMissing(String object) {
        request.setParameter("demographic_no", Integer.toString(PATIENT));
        permitPatient();
        when(security.hasPrivilege(user, object, "r", Integer.toString(PATIENT))).thenReturn(false);

        assertThatThrownBy(() -> newController(ViewHRMDocListController.class).execute()).isInstanceOf(SecurityException.class);
    }

    @Test
    @DisplayName("should leave a request that names no patient to the page, as before")
    void shouldForwardToList_whenNoPatientIsNamed() throws Exception {
        assertThat(newController(ViewHRMDocListController.class).execute()).isEqualTo(PageSupport.SUCCESS);
        request.setParameter("demographic_no", "0");
        assertThat(newController(ViewHRMDocListController.class).execute()).isEqualTo(PageSupport.SUCCESS);

        verify(security, never()).isAllowedAccessToPatientRecord(any(LoggedInInfo.class), anyInt());
    }

    @Test
    @DisplayName("should keep refusing a caller without the module right")
    void shouldThrowSecurityException_whenModuleRightIsMissing() {
        when(security.hasPrivilege(user, "_hrm", "r", null)).thenReturn(false);
        request.setParameter("demographic_no", Integer.toString(PATIENT));
        permitPatient();

        assertThatThrownBy(() -> newController(ViewHRMDocListController.class).execute())
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_hrm r)");
    }
}
