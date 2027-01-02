/* Copyright (C) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.appointment.pageUtil;

import java.util.function.Consumer;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.appointment.service.AppointmentRecordService;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.event.EventService;
import io.github.carlos_emr.carlos.managers.ScheduleManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * What the addresses of the window Edit Appointment take.
 *
 * @since 2026-12-31
 */
@Tag("unit")
@Tag("appointment")
class AppointmentChangeAddressesUnitTest extends CarlosUnitTestBase {

    private final Appointment stored = new Appointment();
    private AppointmentRecordService records;
    private ScheduleManager schedule;
    private EventService events;
    private PageServletFixture pages;

    @BeforeEach
    void openPages() {
        SecurityInfoManager security = createAndRegisterMock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), eq("_appointment"), any(), isNull())).thenReturn(true);
        records = createAndRegisterMock(AppointmentRecordService.class);
        schedule = createAndRegisterMock(ScheduleManager.class);
        events = createAndRegisterMock(EventService.class);
        stored.setId(61);
        stored.setProviderNo("999998");
        stored.setDemographicNo(42);
        stored.setReason("FAKE-REASON");
        stored.setStatus("t");
        when(createAndRegisterMock(OscarAppointmentDao.class).find(61)).thenReturn(stored);
        when(records.change(any(), eq(61), any(), any(), any())).thenAnswer(call -> {
            call.<Consumer<Appointment>>getArgument(4).accept(stored);
            return stored;
        });
        pages = PageServletFixture.withRegisteredMocks(AppointmentChangeController.class);
    }

    @AfterEach
    void closePages() {
        pages.close();
    }

    private MockHttpServletRequest form(String address) {
        MockHttpServletRequest form = pages.signedIn("POST", "/appointment/" + address);
        String[][] fields = {{"appointment_no", "61"}, {"demographic_no", "42"}, {"appointment_date", "2027-10-21"},
                {"start_time", "09:00"}, {"end_time", "09:14"}, {"reason", "FAKE-REASON typed"}, {"status", "H"},
                {"appt_mc_number", "FAKE-7"}};
        for (String[] field : fields) {
            form.setParameter(field[0], field[1]);
        }
        return form;
    }

    @ParameterizedTest
    @CsvSource({"CancelRecord, C", "NoShowRecord, N"})
    void shouldChangeTheStatusOnly_atTheAddressOfTheButton(String address, String status) throws Exception {
        MockHttpServletResponse response = pages.send(form(address));

        assertThat(response.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/appointment/appointmentupdatearecord.jsp");
        assertThat(stored.getStatus()).isEqualTo(status);
        assertThat(stored.getReason()).isEqualTo("FAKE-REASON");
        verify(records).change(any(), eq(61), isNull(), eq("FAKE-7"), any());
        verify(events).appointmentStatusChanged(any(), eq("61"), eq("999998"), eq(status));
    }

    /** A window that was open when CARLOS was updated: taken as Update, its Cancel would store the typed fields instead. */
    @ParameterizedTest
    @ValueSource(strings = {"Cancel Appt", "No Show"})
    void shouldRefuseTheOldForm_ofCancelAndNoShow(String button) throws Exception {
        MockHttpServletRequest form = form("UpdateRecord");
        form.setParameter("buttoncancel", button);

        assertThat(pages.send(form).getStatus()).isEqualTo(400);
        verifyNoInteractions(records, events);
    }

    @Test
    void shouldStoreTheForm_whenTheOldFieldIsEmpty() throws Exception {
        MockHttpServletRequest form = form("UpdateRecord");
        form.setParameter("buttoncancel", "");

        assertThat(pages.send(form).getForwardedUrl()).isEqualTo("/WEB-INF/jsp/appointment/appointmentupdatearecord.jsp");
        assertThat(stored.getReason()).isEqualTo("FAKE-REASON typed");
        verify(events).appointmentStatusChanged(any(), eq("61"), eq("999998"), eq("H"));
    }

    @ParameterizedTest
    @CsvSource({"demographic_no, 4x", "appointment_date, ''", "start_time, ''", "end_time, soon"})
    void shouldStoreNothing_whenPatientOrSlotCannotBeRead(String field, String text) throws Exception {
        MockHttpServletRequest form = form("UpdateRecord");
        form.setParameter(field, text);

        assertThat(pages.send(form).getStatus()).isEqualTo(400);
        assertThat(stored.getDemographicNo()).isEqualTo(42);
        verifyNoInteractions(events);
    }

    @ParameterizedTest
    @ValueSource(strings = {"UpdateRecord", "CancelRecord", "NoShowRecord", "CutRecord", "DeleteRecord"})
    void shouldRefuse_withoutTheNumberOfAnAppointment(String address) throws Exception {
        for (String number : new String[] {null, "", "6x"}) {
            MockHttpServletRequest form = form(address);
            form.removeParameter("appointment_no");
            if (number != null) {
                form.setParameter("appointment_no", number);
            }
            assertThat(pages.send(form).getStatus()).isEqualTo(400);
        }
        verifyNoInteractions(records, schedule, events);
    }
}
