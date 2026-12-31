/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License, version 3 or any later version.
 */
package io.github.carlos_emr.carlos.appt.status.web;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.ui.ExtendedModelMap;

import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.appt.status.service.AppointmentStatusMgr;
import io.github.carlos_emr.carlos.commn.model.AppointmentStatus;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@DisplayName("AppointmentStatusController")
@Tag("unit")
@Tag("appointment")
class AppointmentStatusControllerUnitTest {

    private static final String LIST = "appointment/appointmentstatussetting";
    private static final String EDITOR = "appointment/appointmentstatusedit";

    private final AppointmentStatusMgr statuses = mock(AppointmentStatusMgr.class);
    private final AppointmentStatusController controller = new AppointmentStatusController(statuses);
    private final ExtendedModelMap model = new ExtendedModelMap();
    private final PageMessages messages = PageRequests.messageKeys();

    @BeforeEach
    void storeStatuses() {
        when(statuses.checkStatusUsuage(any())).thenReturn(-1);
        store(13, "N", "No Show", "#cccccc", 1);
        store(14, "C", "Cancelled", "", 0);
    }

    @ParameterizedTest
    @CsvSource({"0,H", "1,c"})
    void shouldNameTheInactiveStatus_whenAppointmentsHaveIt(int place, String code) {
        List<AppointmentStatus> all = List.of(status(901, "H", "Here", "#00ee00", 1), status(477, "c", "Own", "#897DF8", 1));
        when(statuses.getAllStatus()).thenReturn(all);
        when(statuses.checkStatusUsuage(all)).thenReturn(place);

        assertThat(controller.showStatuses(model)).isEqualTo(LIST);
        assertThat(model.getAttribute("allStatus")).isEqualTo(all);
        assertThat(model.getAttribute("useStatus")).isEqualTo(code);
    }

    @Test
    void shouldOfferTheStoredValues_whenAStatusIsEdited() {
        assertThat(controller.editStatus(13, model, messages)).isEqualTo(EDITOR);
        assertThat(model).containsEntry("id", 13).containsEntry("apptStatus", "N").containsEntry("apptDesc", "No Show")
                .containsEntry("apptColor", "#cccccc").containsEntry("legacyColor", false);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "invalid", "#ccc"})
    void shouldOfferWhite_whenNoColourFieldCanShowTheStoredOne(String stored) {
        store(14, "C", "Cancelled", stored, 1);

        assertThat(controller.editStatus(14, model, messages)).isEqualTo(EDITOR);
        assertThat(model).containsEntry("apptOldColor", stored).containsEntry("apptColor", "#FFFFFF")
                .containsEntry("legacyColor", true);
    }

    @ParameterizedTest
    @CsvSource({"13,'  Missed appointment  ',#abcdef,false,Missed appointment,#abcdef",
            "13,No Show,#123456,false,No Show,#123456",
            "14,Patient cancelled,#FFFFFF,false,Patient cancelled,''",
            "14,Patient cancelled,#FFFFFF,true,Patient cancelled,#FFFFFF",
            "14,Patient cancelled,#123456,false,Patient cancelled,#123456"})
    void shouldStoreWhatTheUserChanged_andNoOtherColour(int id, String description, String colour, boolean replace,
                                                        String storedDescription, String storedColour) {
        assertThat(controller.saveStatus(new AppointmentStatusForm(id, description, colour, replace), model, messages))
                .isEqualTo(LIST);

        verify(statuses).modifyStatus(id, storedDescription, storedColour);
        assertThat(messages.notes()).containsExactly("admin.appt.status.mgr.message.updated");
        assertThat(messages.hasErrors()).isFalse();
    }

    @ParameterizedTest
    @CsvSource({",#abcdef,descriptionRequired", "'  ',#abcdef,descriptionRequired",
            "1234567890123456789012345678901,#abcdef,descriptionLength", "No Show,red,color", "No Show,,color"})
    void shouldShowTheEditorAgain_whenATextIsRefused(String description, String colour, String reason) {
        assertThat(controller.saveStatus(new AppointmentStatusForm(13, description, colour, false), model, messages))
                .isEqualTo(EDITOR);

        assertThat(messages.errors()).containsExactly("admin.appt.status.mgr.error." + reason);
        assertThat(model).containsEntry("apptDesc", description).containsEntry("apptColor", colour)
                .containsEntry("apptOldColor", "#cccccc");
        verifyNothingChanged();
    }

    @ParameterizedTest
    @CsvSource({",invalidId", "0,invalidId", "9999,notFound"})
    void shouldShowTheListWithTheReason_whenThereIsNoSuchStatus(Integer id, String reason) {
        AppointmentStatusForm form = new AppointmentStatusForm(id, "Valid description", "#abcdef", false);

        assertThat(controller.editStatus(id, model, messages)).isEqualTo(LIST);
        assertThat(controller.saveStatus(form, model, messages)).isEqualTo(LIST);
        assertThat(controller.setActive(id, 1, model, messages)).isEqualTo(LIST);

        assertThat(messages.errors()).hasSize(3).containsOnly("admin.appt.status.mgr.error." + reason);
        assertThat(model.getAttribute("allStatus")).isNotNull();
        verifyNothingChanged();
    }

    @ParameterizedTest
    @CsvSource({"GET,/appointment/apptStatusSettingEdit,not-a-number,1", "POST,/appointment/apptStatusSettingSave,not-a-number,1",
            "POST,/appointment/apptStatusSettingSetActive,not-a-number,1", "POST,/appointment/apptStatusSettingSetActive,13,false"})
    void shouldAnswerBadRequest_whenAValueIsNoNumber(String method, String address, String id, String active)
            throws Exception {
        SecurityInfoManager rights = mock(SecurityInfoManager.class);
        when(rights.hasPrivilege(any(), any(), any(), any())).thenReturn(true);
        clearInvocations(statuses);
        try (PageServletFixture pages = PageServletFixture.with(rights, AppointmentStatusController.class,
                () -> controller)) {
            MockHttpServletRequest request = pages.signedIn(method, address);
            request.setParameter("id", id);
            request.setParameter("active", active);

            MockHttpServletResponse response = pages.send(request);

            assertThat(response.getStatus()).isEqualTo(400);
            assertThat(response.getForwardedUrl()).isNull();
        }
        verifyNoInteractions(statuses);
    }

    @Test
    void shouldSwitchTheStatusOff_whenItIsEditable() {
        assertThat(controller.setActive(13, 0, model, messages)).isEqualTo(LIST);

        verify(statuses).changeStatus(13, 0);
        assertThat(messages.notes()).containsExactly("admin.appt.status.mgr.message.activationUpdated");
    }

    @ParameterizedTest
    @CsvSource({"14,0,notEditable", "13,2,invalidActive", "13,,invalidActive"})
    void shouldSayWhy_whenAStatusCannotBeSwitched(int id, Integer active, String reason) {
        assertThat(controller.setActive(id, active, model, messages)).isEqualTo(LIST);

        assertThat(messages.errors()).containsExactly("admin.appt.status.mgr.error." + reason);
        verifyNothingChanged();
    }

    private void verifyNothingChanged() {
        verify(statuses, never()).modifyStatus(anyInt(), any(), any());
        verify(statuses, never()).changeStatus(anyInt(), anyInt());
    }

    private void store(int id, String code, String description, String colour, int editable) {
        AppointmentStatus stored = status(id, code, description, colour, editable);
        when(statuses.getStatus(id)).thenReturn(stored);
    }

    private static AppointmentStatus status(int id, String code, String description, String colour, int editable) {
        AppointmentStatus status = new AppointmentStatus();
        status.setId(id);
        status.setStatus(code);
        status.setDescription(description);
        status.setColor(colour);
        status.setEditable(editable);
        return status;
    }
}
