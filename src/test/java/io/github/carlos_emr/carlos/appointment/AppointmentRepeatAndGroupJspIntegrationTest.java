/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.appointment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.appointment.service.AppointmentGroupService;
import io.github.carlos_emr.carlos.appointment.service.AppointmentGroupSlotLoader;
import io.github.carlos_emr.carlos.appointment.service.RecurringAppointmentService;
import io.github.carlos_emr.carlos.appointment.service.RecurringAppointmentService.Operation;
import io.github.carlos_emr.carlos.appointment.web.AppointmentForm;
import io.github.carlos_emr.carlos.appointment.web.AppointmentGroupController;
import io.github.carlos_emr.carlos.appointment.web.AppointmentGroupRow;
import io.github.carlos_emr.carlos.appointment.web.RecurrenceForm;
import io.github.carlos_emr.carlos.appointment.web.RepeatBookingController;
import io.github.carlos_emr.carlos.commn.dao.MyGroupDao;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.dao.ScheduleDateDao;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.ProviderPreference;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SessionConstants;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import java.nio.file.Path;
import java.sql.Date;
import java.sql.Time;
import java.util.List;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

/** What the buttons of the two pages send: every field of the appointment, to the address of the action. */
@Tag("integration")
@Tag("appointment")
@DisplayName("Pages for the repeats of an appointment and for the appointments of a group")
class AppointmentRepeatAndGroupJspIntegrationTest {
    private static final String REPEATS = "/appointment/appointmenteditrepeatbooking";
    private static final String GROUP = "/appointment/appointmentgrouprecords";
    private static final String TEXT = "FAKE \"quoted\" <b>note</b> & more";

    @TempDir
    static Path directory;
    private static final RecurringAppointmentService repeats = mock(RecurringAppointmentService.class);
    private static final AppointmentGroupService groups = mock(AppointmentGroupService.class);
    private static JspRenderServer server;
    /** The session of the test, once it has one: a page takes only a token that it has issued in the same session. */
    private static volatile String session;

    @BeforeAll
    static void startServer() throws Exception {
        SecurityInfoManager rights = mock(SecurityInfoManager.class);
        when(rights.hasPrivilege(any(), anyString(), anyString(), nullable(String.class))).thenReturn(true);
        Appointment booking = new Appointment();
        ReflectionTestUtils.setField(booking, "id", 77);
        booking.setProviderNo("101");
        booking.setDemographicNo(42);
        booking.setName("FAKE-Patient,Pat");
        booking.setAppointmentDate(Date.valueOf("2031-05-14"));
        booking.setStartTime(Time.valueOf("09:00:00"));
        booking.setEndTime(Time.valueOf("09:14:00"));
        booking.setUpdateDateTime(new java.util.Date(5000));
        OscarAppointmentDao appointments = mock(OscarAppointmentDao.class);
        when(appointments.find(Integer.valueOf(77))).thenReturn(booking);
        when(appointments.findOverlapping(any(), any(), any())).thenReturn(List.of(booking));
        MyGroupDao members = mock(MyGroupDao.class);
        when(members.search_groupprovider("FAKE-group")).thenReturn(List.of(provider("101"), provider("102")));
        AppointmentGroupSlotLoader slots =
                new AppointmentGroupSlotLoader(appointments, members, mock(ScheduleDateDao.class));
        server = JspRenderServer.builder(directory)
                .jsp("/WEB-INF/jsp/appointment/appointmenteditrepeatbooking.jsp",
                        "/WEB-INF/jsp/appointment/appointmentgrouprecords.jsp",
                        "/WEB-INF/jsp/appointment/appointmentGroupResult.jsp")
                .grantRole("doctor", "x", rights)
                .controller(RepeatBookingController.class, () -> new RepeatBookingController(repeats, rights))
                .controller(AppointmentGroupController.class, () -> new AppointmentGroupController(groups, slots))
                .start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    @BeforeEach
    void forgetCalls() {
        reset(repeats, groups);
        session = null;
    }

    private static Provider provider(String number) {
        Provider provider = new Provider(number);
        provider.setLastName("FAKE-Provider " + number);
        provider.setFirstName("Dana");
        return provider;
    }

    private static Document answer(JspRenderServer.Request request) throws Exception {
        if (session != null) {
            request.header("Cookie", "JSESSIONID=" + session);
        }
        return request.render(AppointmentRepeatAndGroupJspIntegrationTest::signIn).assertOk().document();
    }

    private static void signIn(HttpServletRequest request) {
        HttpSession own = request.getSession();
        session = own.getId();
        own.setAttribute("userrole", "doctor");
        own.setAttribute("user", "101");
        ProviderPreference preference = new ProviderPreference();
        preference.setMyGroupNo("FAKE-group");
        own.setAttribute(SessionConstants.LOGGED_IN_PROVIDER_PREFERENCE, preference);
        LoggedInInfo login = new LoggedInInfo();
        login.setLoggedInProvider(provider("101"));
        LoggedInInfo.setLoggedInInfoIntoSession(own, login);
    }

    private static Document open(String address, String appointment) throws Exception {
        JspRenderServer.Request request = server.open(address).post().parameter("provider_no", "101")
                .parameter("demographic_no", "42").parameter("appointment_date", "2031-05-14").parameter("start_time", "09:00")
                .parameter("end_time", "09:14").parameter("keyword", "FAKE-Patient,Pat").parameter("notes", TEXT)
                .parameter("reasonCode", "3").parameter("chart_no", "FAKE").parameter("carlosFormSubmission", "of the form before");
        if (appointment != null) {
            request.parameter("appointment_no", appointment).parameter("appointmentVersion", "5000");
        }
        return answer(request);
    }

    private static Document press(Document page, String address) throws Exception {
        return answer(server.press(page.expectFirst("[type=submit]" + (address.endsWith("Add") ? ":not([formaction])"
                : "[formaction$=" + address + "]"))));
    }

    @Test
    void shouldOfferOnlyNewRepeats_whileTheAppointmentIsNotStored() throws Exception {
        Document page = open("/appointment/appointmentrepeatbooking", null);

        assertThat(page.select("[type=submit]")).hasSize(1);
        assertThat(page.select("select[name=everyNum] option").eachText()).hasSize(11).startsWith("1").endsWith("11");
        assertThat(page.select("input[name=dateUnit][checked]").eachAttr("value")).containsExactly("day");
        assertThat(page.getElementById("everyUnit").val()).isEqualTo("day");
        assertThat(page.getElementById("endDate").val()).isEqualTo("14/06/2031");
        assertThat(page.getElementById("recurrence-result")).isNull();
        assertThat(page.select("input[name=chart_no]")).isEmpty();
    }

    @ParameterizedTest
    @CsvSource({"Add,ADD", "Update,UPDATE", "Cancel,CANCEL", "Delete,DELETE"})
    void shouldSendTheAppointmentAndTheChoice_toTheAddressOfTheButton(String button, Operation operation) throws Exception {
        when(repeats.apply(any(), any(), any(), any(), anyInt())).thenReturn(3);

        Document done = press(open(REPEATS, "77"), "appointmenteditrepeatbooking" + button);

        verify(repeats).apply(any(), eq(operation), eq(form()), eq(new RecurrenceForm(1, "day", "14/06/2031")), eq(0));
        assertThat(done.expectFirst("#recurrence-result[role=status]").text()).startsWith("3 appointment(s) ");
        assertThat(done.select("form, [type=submit]")).isEmpty();
        assertThat(done.select("[data-start=appointmentRepeat.applied]")).hasSize(1);
        assertThat(done.select("script[src*='/js/appointment/appointmenteditrepeatbooking.js']")).hasSize(1);
    }

    private static AppointmentForm form() {
        return new AppointmentForm(77, "5000", "101", 42, "2031-05-14", "09:00", "09:14", "FAKE-Patient,Pat", TEXT, null, null,
                null, null, null, null, null, null, null, 3, null);
    }

    @Test
    void shouldKeepTheChoiceAndTheFieldsOnce_whenTheActionIsRefused() throws Exception {
        when(repeats.apply(any(), any(), any(), any(), anyInt())).thenThrow(new IllegalArgumentException("Choose <another> time."));
        Document page = open(REPEATS, "77");
        page.selectFirst("select[name=everyNum] option[value=4]").attr("selected", "selected");
        page.getElementById("everyUnit").val("week");

        Document refused = press(page, "appointmenteditrepeatbookingUpdate");

        assertThat(refused.expectFirst("#recurrence-result[role=alert]").text()).isEqualTo("Choose <another> time.");
        assertThat(refused.select("select[name=everyNum] option[selected]").eachText()).containsExactly("4");
        assertThat(refused.select("input[name=dateUnit][checked]").eachAttr("value")).containsExactly("week");
        assertThat(refused.select("input[name=notes]").eachAttr("value")).containsExactly(TEXT);
        assertThat(refused.select("[type=submit]")).hasSize(4);
        assertThat(refused.select("[formaction$=Delete]").attr("data-on-click")).isEqualTo("appointmentRepeat.confirmDelete");
        assertThat(refused.select("[formaction$=Delete]").attr("data-confirm-text")).isNotBlank();
    }

    @Test
    void shouldOfferOnlyNewAppointmentsOfTheGroup_whileTheAppointmentIsNotStored() throws Exception {
        when(groups.add(any(), any(), anyList(), anyInt(), any())).thenReturn(true);
        Document page = open(GROUP, null);
        assertThat(page.select("[type=submit]")).hasSize(1);
        assertThat(page.select("input[name=carlosFormSubmission]")).hasSize(1);
        assertThat(page.select("input[name=carlosFormSubmission]").val()).isNotEqualTo("of the form before");

        press(page, "appointmentgrouprecordsAdd");

        verify(groups).add(any(), any(), eq(List.of(new AppointmentGroupRow(true, "101", null, null))), eq(0), any());
    }

    @ParameterizedTest
    @CsvSource({"Update", "Cancel", "Delete"})
    void shouldSendTheTickedRows_toTheAddressOfTheButton(String button) throws Exception {
        Document page = open(GROUP, "77");
        assertThat(page.select("[type=submit]")).hasSize(3);
        assertThat(page.select("[formaction$=Delete]").attr("data-on-click")).isEqualTo("appointmentGroup.confirmDelete");
        assertThat(page.select("[formaction$=Delete]").attr("data-confirm-text")).isNotBlank();

        Document result = press(page, "appointmentgrouprecords" + button);

        ArgumentCaptor<List<AppointmentGroupRow>> rows = ArgumentCaptor.captor();
        switch (button) {
            case "Update" -> verify(groups).update(any(), eq(form()), rows.capture(), eq(0), any());
            case "Cancel" -> verify(groups).cancel(any(), eq(form()), rows.capture(), any());
            default -> verify(groups).delete(any(), eq(form()), rows.capture(), any());
        }
        assertThat(rows.getValue()).containsExactly(new AppointmentGroupRow(true, "101", 77, "5000"));
        assertThat(result.select("h1")).hasSize(1);
        assertThat(result.select("script[src*='/js/appointment/refreshScheduleAndClose.js']")).isEmpty();
    }

    private static void everyActionOfTheGroupAnswers(boolean stored) {
        when(groups.add(any(), any(), anyList(), anyInt(), any())).thenReturn(stored);
        when(groups.update(any(), any(), anyList(), anyInt(), any())).thenReturn(stored);
        when(groups.cancel(any(), any(), anyList(), any())).thenReturn(stored);
        when(groups.delete(any(), any(), anyList(), any())).thenReturn(stored);
    }

    @ParameterizedTest
    @CsvSource({"Add,Successful Addition of a Recurring Record.,'Sorry, addition has failed.'",
            "Update,Successful Update of an Appointment Record.,'Sorry, update has failed.'",
            "Cancel,Successful Update of an Appointment Record.,'Sorry, update has failed.'",
            "Delete,Successful Deletion of an appointment Record.,'Sorry, deletion has failed.'"})
    void shouldNameWhatWasDone_onTheResultPage(String button, String success, String failure) throws Exception {
        String appointment = button.equals("Add") ? null : "77";
        everyActionOfTheGroupAnswers(true);
        Document saved = press(open(GROUP, appointment), "appointmentgrouprecords" + button);
        assertThat(saved.select("h1").eachText()).containsExactly(success);
        assertThat(saved.select("script[src*='/js/appointment/refreshScheduleAndClose.js'][integrity][defer]")).hasSize(1);

        everyActionOfTheGroupAnswers(false);
        Document unchanged = press(open(GROUP, appointment), "appointmentgrouprecords" + button);
        assertThat(unchanged.select("h1").eachText()).containsExactly(failure);
        assertThat(unchanged.select("script[src*='/js/appointment/refreshScheduleAndClose.js']")).isEmpty();
    }

    @Test
    void shouldNotReportAFailedDeletion_forNewAppointmentsInPortuguese() throws Exception {
        everyActionOfTheGroupAnswers(true);

        Document saved = answer(server.press(open(GROUP, null).expectFirst("[type=submit]")).header("Accept-Language", "pt-BR"));

        assertThat(saved.select("h1").text()).startsWith("Adi\u00E7\u00E3o bem-sucedida");
    }
}
