/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License, version 3 or any later version.
 */
package io.github.carlos_emr.carlos.appt.status.web;

import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.appt.status.service.AppointmentStatusMgr;
import io.github.carlos_emr.carlos.commn.model.AppointmentStatus;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.base.CarlosWebTestBase;

import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.registered;

@DisplayName("AppointmentStatusController")
@Tag("unit")
@Tag("appointment")
class AppointmentStatusControllerUnitTest extends CarlosWebTestBase {

    private AppointmentStatusMgr appointmentStatusMgr;
    private TestAppointmentStatusController action;
    private final AppointmentStatusForm form = new AppointmentStatusForm();
    private final PageMessages messages = PageRequests.messageKeys();

    @BeforeEach
    void setUpAction() {
        appointmentStatusMgr = mock(AppointmentStatusMgr.class);
        when(appointmentStatusMgr.getAllStatus()).thenReturn(List.of());

        AppointmentStatus existingStatus = new AppointmentStatus();
        existingStatus.setId(13);
        existingStatus.setStatus("N");
        existingStatus.setDescription("No Show");
        existingStatus.setColor("#cccccc");
        existingStatus.setEditable(1);
        when(appointmentStatusMgr.getStatus(13)).thenReturn(existingStatus);

        action = new TestAppointmentStatusController(appointmentStatusMgr);
    }

    @Test
    void shouldLoadExistingStatus_forEdit() throws Exception {
        addRequestParameter("dispatch", "modify");
        form.setId(13);

        assertThat(executeAction(action, messages, form)).isEqualTo("edit");
        assertThat(form.getId()).isEqualTo(13);
        assertThat(mockRequest.getAttribute("apptStatus")).isEqualTo("N");
        assertThat(form.getApptDesc()).isEqualTo("No Show");
        assertThat(form.getApptColor()).isEqualTo("#cccccc");
        assertThat(mockRequest.getAttribute("legacyColor")).isEqualTo(false);
    }

    @Test
    void shouldRequireScheduleAdminReadPrivilege_forViews() {
        denyPrivilege("_admin.schedule", "r");
        allowPrivilege("_appointment", "w");
        addRequestParameter("dispatch", "view");

        assertThatThrownBy(() -> executeAction(action, messages, form))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("_admin.schedule");
    }

    @Test
    void shouldRequireScheduleAdminWritePrivilege_forMutations() {
        denyPrivilege("_admin.schedule", "w");
        allowPrivilege("_appointment", "w");
        mockRequest.setMethod("POST");
        addRequestParameter("dispatch", "reset");

        assertThatThrownBy(() -> executeAction(action, messages, form))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("_admin.schedule");
        verify(appointmentStatusMgr, never()).reset();
    }

    @Test
    void shouldReportUsedInactiveStatus_fromReturnedListIndex() throws Exception {
        AppointmentStatus firstStatus = new AppointmentStatus();
        firstStatus.setId(901);
        firstStatus.setStatus("H");
        AppointmentStatus usedInactiveStatus = new AppointmentStatus();
        usedInactiveStatus.setId(477);
        usedInactiveStatus.setStatus("c");
        List<AppointmentStatus> reorderedStatuses = List.of(firstStatus, usedInactiveStatus);
        when(appointmentStatusMgr.getAllStatus()).thenReturn(reorderedStatuses);
        when(appointmentStatusMgr.checkStatusUsuage(reorderedStatuses)).thenReturn(1);
        addRequestParameter("dispatch", "view");

        assertThat(executeAction(action, messages, form)).isEqualTo(PageSupport.SUCCESS);
        assertThat(mockRequest.getAttribute("useStatus")).isEqualTo("c");
        verify(appointmentStatusMgr, never()).getStatus(2);
    }

    @Test
    void shouldReportUsedInactiveStatus_whenItIsFirstListEntry() throws Exception {
        AppointmentStatus usedInactiveStatus = new AppointmentStatus();
        usedInactiveStatus.setId(477);
        usedInactiveStatus.setStatus("c");
        List<AppointmentStatus> statuses = List.of(usedInactiveStatus);
        when(appointmentStatusMgr.getAllStatus()).thenReturn(statuses);
        when(appointmentStatusMgr.checkStatusUsuage(statuses)).thenReturn(0);
        addRequestParameter("dispatch", "view");

        assertThat(executeAction(action, messages, form)).isEqualTo(PageSupport.SUCCESS);
        assertThat(mockRequest.getAttribute("useStatus")).isEqualTo("c");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "invalid"})
    void shouldUseSafeDefault_whenEditingStatusWithLegacyInvalidColour(String legacyColour) throws Exception {
        AppointmentStatus legacyStatus = new AppointmentStatus();
        legacyStatus.setId(14);
        legacyStatus.setStatus("C");
        legacyStatus.setDescription("Cancelled");
        legacyStatus.setColor(legacyColour);
        when(appointmentStatusMgr.getStatus(14)).thenReturn(legacyStatus);
        addRequestParameter("dispatch", "modify");
        form.setId(14);

        assertThat(executeAction(action, messages, form)).isEqualTo("edit");
        assertThat(mockRequest.getAttribute("apptOldColor")).isEqualTo(legacyColour);
        assertThat(form.getApptColor()).isEqualTo("#FFFFFF");
        assertThat(mockRequest.getAttribute("legacyColor")).isEqualTo(true);
    }

    @Test
    void shouldShowValidationError_whenEditIdDoesNotExist() throws Exception {
        addRequestParameter("dispatch", "modify");
        form.setId(9999);

        assertThat(executeAction(action, messages, form)).isEqualTo(PageSupport.SUCCESS);
        assertThat(messages.errors()).isNotEmpty();
    }

    @Test
    void shouldPersistValidatedDescriptionAndColour_whenUpdatingStatus() throws Exception {
        mockRequest.setMethod("POST");
        addRequestParameter("dispatch", "update");
        form.setId(13);
        form.setApptDesc("  Missed appointment  ");
        form.setApptColor("#abcdef");

        assertThat(executeAction(action, messages, form)).isEqualTo(PageSupport.SUCCESS);
        verify(appointmentStatusMgr).modifyStatus(13, "Missed appointment", "#abcdef");
        assertThat(messages.notes()).isNotEmpty();
    }

    @Test
    void shouldPersistDescription_whenOnlyDescriptionEdited() throws Exception {
        mockRequest.setMethod("POST");
        addRequestParameter("dispatch", "update");
        form.setId(13);
        form.setApptDesc("Missed appointment");
        form.setApptColor("#cccccc");

        assertThat(executeAction(action, messages, form)).isEqualTo(PageSupport.SUCCESS);
        verify(appointmentStatusMgr).modifyStatus(13, "Missed appointment", "#cccccc");
    }

    @Test
    void shouldPersistColour_whenOnlyColourEdited() throws Exception {
        mockRequest.setMethod("POST");
        addRequestParameter("dispatch", "update");
        form.setId(13);
        form.setApptDesc("No Show");
        form.setApptColor("#123456");

        assertThat(executeAction(action, messages, form)).isEqualTo(PageSupport.SUCCESS);
        verify(appointmentStatusMgr).modifyStatus(13, "No Show", "#123456");
    }

    @Test
    void shouldPreserveLegacyColour_whenOnlyDescriptionEdited() throws Exception {
        AppointmentStatus legacyStatus = new AppointmentStatus();
        legacyStatus.setId(14);
        legacyStatus.setStatus("C");
        legacyStatus.setDescription("Cancelled");
        legacyStatus.setColor("");
        legacyStatus.setEditable(1);
        when(appointmentStatusMgr.getStatus(14)).thenReturn(legacyStatus);
        mockRequest.setMethod("POST");
        addRequestParameter("dispatch", "update");
        form.setId(14);
        form.setApptDesc("Patient cancelled");
        form.setApptColor("#FFFFFF");

        assertThat(executeAction(action, messages, form)).isEqualTo(PageSupport.SUCCESS);
        verify(appointmentStatusMgr).modifyStatus(14, "Patient cancelled", "");
    }

    @Test
    void shouldPersistWhite_whenLegacyColourExplicitlyChanged() throws Exception {
        AppointmentStatus legacyStatus = new AppointmentStatus();
        legacyStatus.setId(14);
        legacyStatus.setStatus("C");
        legacyStatus.setDescription("Cancelled");
        legacyStatus.setColor("");
        legacyStatus.setEditable(1);
        when(appointmentStatusMgr.getStatus(14)).thenReturn(legacyStatus);
        mockRequest.setMethod("POST");
        addRequestParameter("dispatch", "update");
        form.setId(14);
        form.setApptDesc("Patient cancelled");
        form.setApptColor("#FFFFFF");
        form.setReplaceLegacyColor(true);

        assertThat(executeAction(action, messages, form)).isEqualTo(PageSupport.SUCCESS);
        verify(appointmentStatusMgr).modifyStatus(14, "Patient cancelled", "#FFFFFF");
    }

    @Test
    void shouldRejectUpdate_withoutMutationWhenValuesInvalid() throws Exception {
        mockRequest.setMethod("POST");
        addRequestParameter("dispatch", "update");
        form.setId(13);
        form.setApptDesc(" ");
        form.setApptColor("red");

        assertThat(executeAction(action, messages, form)).isEqualTo("edit");
        assertThat(messages.errors()).hasSize(2);
        verify(appointmentStatusMgr, never()).modifyStatus(anyInt(), anyString(), anyString());
    }

    @Test
    void shouldRejectUpdate_withoutMutationWhenDescriptionOverlength() throws Exception {
        mockRequest.setMethod("POST");
        addRequestParameter("dispatch", "update");
        form.setId(13);
        form.setApptDesc("d".repeat(31));
        form.setApptColor("#abcdef");

        assertThat(executeAction(action, messages, form)).isEqualTo("edit");
        assertThat(messages.errors())
                .containsExactly("admin.appt.status.mgr.error.descriptionLength");
        verify(appointmentStatusMgr, never()).modifyStatus(anyInt(), anyString(), anyString());
    }

    @Test
    void shouldRejectUpdate_withoutMutationWhenIdMissing() throws Exception {
        mockRequest.setMethod("POST");
        addRequestParameter("dispatch", "update");
        form.setApptDesc("Valid description");
        form.setApptColor("#abcdef");

        assertThat(executeAction(action, messages, form)).isEqualTo(PageSupport.SUCCESS);
        assertThat(messages.errors()).isNotEmpty();
        assertThat(mockRequest.getAttribute("allStatus")).isEqualTo(List.of());
        verify(appointmentStatusMgr, never()).modifyStatus(anyInt(), anyString(), anyString());
    }

    @Test
    void shouldChangeStatus_whenPostValuesValid() throws Exception {
        mockRequest.setMethod("POST");
        addRequestParameter("dispatch", "changestatus");
        form.setId(13);
        form.setActive(0);

        assertThat(executeAction(action, messages, form)).isEqualTo(PageSupport.SUCCESS);
        verify(appointmentStatusMgr).changeStatus(13, 0);
    }

    @Test
    void shouldRejectChange_whenActiveValueInvalid() throws Exception {
        mockRequest.setMethod("POST");
        addRequestParameter("dispatch", "changestatus");
        form.setId(13);
        form.setActive(2);

        assertThat(executeAction(action, messages, form)).isEqualTo(PageSupport.SUCCESS);
        assertThat(messages.errors()).isNotEmpty();
        verify(appointmentStatusMgr, never()).changeStatus(13, 2);
    }

    @Test
    void shouldRejectChange_whenStatusIsNotEditable() throws Exception {
        AppointmentStatus protectedStatus = new AppointmentStatus();
        protectedStatus.setId(14);
        protectedStatus.setEditable(0);
        when(appointmentStatusMgr.getStatus(14)).thenReturn(protectedStatus);
        mockRequest.setMethod("POST");
        addRequestParameter("dispatch", "changestatus");
        form.setId(14);
        form.setActive(0);

        assertThat(executeAction(action, messages, form)).isEqualTo(PageSupport.SUCCESS);
        assertThat(messages.errors())
                .containsExactly("admin.appt.status.mgr.error.notEditable");
        verify(appointmentStatusMgr, never()).changeStatus(14, 0);
    }

    @Test
    void shouldResetStatuses_whenRequestIsPost() throws Exception {
        mockRequest.setMethod("POST");
        addRequestParameter("dispatch", "reset");

        assertThat(executeAction(action, messages, form)).isEqualTo(PageSupport.SUCCESS);
        verify(appointmentStatusMgr).reset();
    }

    @ParameterizedTest
    @CsvSource({
            "GET, update",
            "GET, changestatus",
            "GET, reset",
            "HEAD, update",
            "HEAD, changestatus",
            "HEAD, reset"
    })
    void shouldRejectMutationDispatches_whenRequestIsNotPost(String requestMethod, String dispatch)
            throws Exception {
        mockRequest.setMethod(requestMethod);
        addRequestParameter("dispatch", dispatch);

        assertThat(executeAction(action, messages, form)).isEqualTo(PageSupport.NONE);
        assertThat(mockResponse.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        assertThat(mockResponse.getHeader("Allow")).isEqualTo("POST");
        verify(appointmentStatusMgr, never()).reset();
        verify(appointmentStatusMgr, never()).changeStatus(anyInt(), anyInt());
        verify(appointmentStatusMgr, never()).modifyStatus(anyInt(), anyString(), anyString());
    }

    @Test
    void shouldReturnInjectedManager_whenConstructedWithDependencies() throws Exception {
        allowPrivilege("_admin.schedule", "r");
        AppointmentStatusController directAction = new AppointmentStatusController(mockSecurityInfoManager, appointmentStatusMgr);
        assertThat(directAction.getApptStatusMgr()).isSameAs(appointmentStatusMgr);

        addRequestParameter("dispatch", "view");
        assertThat(executeAction(directAction)).isEqualTo("success");
        verify(appointmentStatusMgr).getAllStatus();
    }

    private static final class TestAppointmentStatusController extends AppointmentStatusController {
        private final AppointmentStatusMgr appointmentStatusMgr;

        private TestAppointmentStatusController(AppointmentStatusMgr appointmentStatusMgr) {
            super(registered(SecurityInfoManager.class), registered(AppointmentStatusMgr.class));
            this.appointmentStatusMgr = appointmentStatusMgr;
        }

        @Override
        public AppointmentStatusMgr getApptStatusMgr() {
            return appointmentStatusMgr;
        }
    }
}
