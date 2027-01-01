/*
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.appointment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.appointment.gate.ViewAppointmentWriteController;
import io.github.carlos_emr.carlos.appointment.service.AppointmentCardSaveService;
import io.github.carlos_emr.carlos.appointment.web.AddAppointmentViewModelAssembler;
import io.github.carlos_emr.carlos.commn.OtherIdManager;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.dao.OtherIdDAO;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.commn.model.OtherId;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.demographic.data.DemographicMergeResolver;
import io.github.carlos_emr.carlos.event.EventService;
import io.github.carlos_emr.carlos.managers.AppointmentUpdateException;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.ScheduleManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import io.github.carlos_emr.carlos.test.web.JspRenderServer.RenderedPage;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import java.nio.file.Path;
import java.sql.Date;
import java.sql.Time;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.test.util.ReflectionTestUtils;

/** Books a visit through the pages that save it and print it in one step, at a time that another patient has already. */
@Tag("integration")
@Tag("appointment")
@DisplayName("Pages that save a visit and print it")
class AppointmentAddAndPrintJspIntegrationTest {
    private static final String CARD = "/WEB-INF/jsp/appointment/appointmentaddrecordcard.jsp";
    private static final String USER = "101";
    private static final String DAY = "2027-03-15";
    private static final int PATIENT = 2002;

    @TempDir
    static Path directory;
    /** The appointment table. */
    private static final List<Appointment> STORED = new ArrayList<>();
    private static final List<String> EVENTS = new ArrayList<>();
    private static final List<OtherId> NUMBERS = new ArrayList<>();
    private static final ScheduleManager SCHEDULE = mock(ScheduleManager.class);
    private static final SecurityInfoManager SECURITY = mock(SecurityInfoManager.class);
    private static JspRenderServer server;

    @BeforeAll
    static void startServer() throws Exception {
        OscarAppointmentDao appointments = mock(OscarAppointmentDao.class);
        when(appointments.search_appt(any(), any(), any(), any(), any(), any(), any(), any(), any()))
                .thenAnswer(call -> List.copyOf(STORED));
        when(appointments.search_appt_future(anyInt(), any(), any())).thenAnswer(call -> STORED.stream()
                .filter(visit -> visit.getDemographicNo() == (int) call.getArgument(0))
                .map(visit -> new Object[]{visit, provider()}).toList());
        EventService events = mock(EventService.class);
        doAnswer(call -> EVENTS.add(call.getArgument(1))).when(events).appointmentCreated(any(), anyString(), any());
        OtherIdDAO numbers = mock(OtherIdDAO.class);
        doAnswer(call -> NUMBERS.add(call.getArgument(0))).when(numbers).save(any());

        AppointmentCardSaveService cardSaveService = new AppointmentCardSaveService(
                SCHEDULE, SECURITY, appointments, mock(DemographicManager.class),
                mock(DemographicMergeResolver.class), events);
        server = JspRenderServer.builder(directory)
                .jsp(CARD, "/WEB-INF/jsp/appointment/appointmentEditConflict.jsp")
                .isolateClass(OtherIdManager.class)
                .grantRole("doctor", "x", SECURITY)
                .controller(ViewAppointmentWriteController.class,
                        () -> new ViewAppointmentWriteController(
                                mock(AddAppointmentViewModelAssembler.class), cardSaveService))
                .bean(OtherIdDAO.class, numbers)
                .start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) server.close();
    }

    @BeforeEach
    void bookTheOtherPatientFirst() {
        STORED.clear();
        EVENTS.clear();
        NUMBERS.clear();
        allowPatients(true);
        doAnswer(call -> store(call.getArgument(2))).when(SCHEDULE).addAppointment(any(), any(), any());
        doAnswer(call -> {
            Appointment visit = STORED.get(call.<Integer>getArgument(1) - 1);
            call.<Consumer<Appointment>>getArgument(3).accept(visit);
            return visit;
        }).when(SCHEDULE).updateAppointment(any(), anyInt(), nullable(String.class), any());
        store(visit("FAKE-FIRST, ANNA", 2001));
    }

    @Test
    void shouldPrintTheNameOfTheNewVisit_whenAnotherPatientHasTheSameTime() throws Exception {
        var card = book().parameter("appt_mc_number", "FAKE-77").render(AppointmentAddAndPrintJspIntegrationTest::signIn).assertOk();

        assertThat(card.document().select("th[colspan=3]").eachText()).containsExactly("FAKE-SECOND, BEN");
        assertThat(card.body()).doesNotContain("FAKE-FIRST");
        assertThat(card.document().select("tr[bgcolor=#eeeeff]").eachText()).containsExactly(DAY + " 10:00am FAKE-Doctor, D");
        assertThat(EVENTS).containsExactly("2");
        assertThat(NUMBERS).singleElement().satisfies(number -> {
            assertThat(number.getTableId()).isEqualTo("2");
            assertThat(number.getOtherId()).isEqualTo("FAKE-77");
        });
    }

    @Test
    void shouldPrintTheNameOfTheChangedVisit_whenAnotherPatientHasTheSameTime() throws Exception {
        store(visit("FAKE-SECOND, OLD NAME", PATIENT));

        var card = book().parameter("appointment_no", "2").render(AppointmentAddAndPrintJspIntegrationTest::signIn).assertOk();

        assertThat(card.document().select("th[colspan=3]").eachText()).containsExactly("FAKE-SECOND, BEN");
        assertThat(card.body()).doesNotContain("FAKE-FIRST");
    }

    @Test
    void shouldLeaveTheNameEmpty_whenTheNewVisitHasNone() throws Exception {
        var card = book("", "").render(AppointmentAddAndPrintJspIntegrationTest::signIn).assertOk();

        assertThat(card.document().select("th[colspan=3]")).singleElement().satisfies(name -> assertThat(name.text()).isEmpty());
        assertThat(card.body()).doesNotContain("FAKE-FIRST");
    }

    @Test
    void shouldPrintNoCard_whenTheVisitWasNotSaved() throws Exception {
        doAnswer(call -> null).when(SCHEDULE).addAppointment(any(), any(), any());

        assertNoCard(book().render(AppointmentAddAndPrintJspIntegrationTest::signIn).assertOk());
    }

    @Test
    void shouldPrintNoCard_whenAnotherUserChangedTheVisit() throws Exception {
        doThrow(new AppointmentUpdateException(AppointmentUpdateException.Reason.STALE_VERSION))
                .when(SCHEDULE).updateAppointment(any(), anyInt(), nullable(String.class), any());

        var refused = book().parameter("appointment_no", "2").render(AppointmentAddAndPrintJspIntegrationTest::signIn);

        assertThat(refused.status()).isEqualTo(409);
        assertNoCard(refused);
    }

    @Test
    void shouldPrintNoCard_whenTheUserMayNotOpenThePatient() throws Exception {
        allowPatients(false);

        var refused = book().render(AppointmentAddAndPrintJspIntegrationTest::signIn);

        assertThat(refused.status()).isEqualTo(403);
        assertNoCard(refused);
        assertThat(STORED).hasSize(1);
    }

    private static void assertNoCard(RenderedPage page) {
        assertThat(page.body()).doesNotContain("FAKE-", "window.print()");
        assertThat(EVENTS).isEmpty();
        assertThat(NUMBERS).isEmpty();
    }

    private static JspRenderServer.Request book() {
        return book("FAKE-SECOND, BEN", Integer.toString(PATIENT));
    }

    private static JspRenderServer.Request book(String name, String patient) {
        return server.open("/appointment/appointmentaddrecordcard").post().parameter("provider_no", USER).parameter("demographic_no", patient)
                .parameter("keyword", name).parameter("appointment_date", DAY)
                .parameter("start_time", "10:00").parameter("end_time", "10:14").parameter("status", "t")
                .parameter("reasonCode", "17").parameter("createdatetime", DAY);
    }

    private static void allowPatients(boolean allowed) {
        when(SECURITY.hasPrivilege(any(), anyString(), anyString(), nullable(String.class))).thenReturn(allowed);
        when(SECURITY.hasPrivilege(any(), anyString(), anyString(), anyInt())).thenReturn(allowed);
        when(SECURITY.isAllowedAccessToPatientRecord(any(), anyInt())).thenReturn(allowed);
    }

    private static Appointment store(Appointment visit) {
        STORED.add(visit);
        ReflectionTestUtils.setField(visit, "id", STORED.size());
        return visit;
    }

    private static Appointment visit(String name, int patient) {
        Appointment visit = new Appointment();
        visit.setProviderNo(USER);
        visit.setDemographicNo(patient);
        visit.setName(name);
        visit.setStatus("t");
        visit.setAppointmentDate(Date.valueOf(DAY));
        visit.setStartTime(Time.valueOf("10:00:00"));
        visit.setEndTime(Time.valueOf("10:14:00"));
        return visit;
    }

    private static Provider provider() {
        Provider provider = new Provider(USER);
        provider.setLastName("FAKE-Doctor");
        provider.setFirstName("Dana");
        return provider;
    }

    private static void signIn(HttpServletRequest request) {
        var session = request.getSession();
        session.setAttribute("userrole", "doctor");
        session.setAttribute("user", USER);
        session.setAttribute("programId_oscarView", "0");
        LoggedInInfo login = new LoggedInInfo();
        login.setLoggedInProvider(provider());
        login.setLoggedInSecurity(new Security());
        LoggedInInfo.setLoggedInInfoIntoSession(session, login);
    }
}
