/*
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.appointment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.PMmodule.service.ProgramManager;
import io.github.carlos_emr.carlos.PMmodule.service.ProviderManager;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.commn.dao.AppointmentArchiveDao;
import io.github.carlos_emr.carlos.commn.dao.AppointmentStatusDao;
import io.github.carlos_emr.carlos.commn.dao.AppointmentTypeDao;
import io.github.carlos_emr.carlos.commn.dao.BillingONCHeader1Dao;
import io.github.carlos_emr.carlos.commn.dao.BillingONExtDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicCustDao;
import io.github.carlos_emr.carlos.commn.dao.EncounterFormDao;
import io.github.carlos_emr.carlos.commn.dao.MyGroupDao;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderDataDao;
import io.github.carlos_emr.carlos.commn.dao.ScheduleDateDao;
import io.github.carlos_emr.carlos.commn.dao.SiteDao;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.commn.model.AppointmentStatus;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.ProviderPreference;
import io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsSourceFieldPresenceResolver;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.LookupListManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SessionConstants;
import jakarta.servlet.http.HttpServletRequest;
import java.nio.file.Path;
import java.sql.Date;
import java.sql.Time;
import java.util.List;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * Renders the pages that open from a booking on the schedule, for a time that another program blocked
 * without a patient and without a name: the name is NULL in the table, not empty.
 */
@Tag("integration")
@Tag("appointment")
@DisplayName("Pages of a booking that was stored without a name")
class AppointmentWithoutNameJspIntegrationTest {
    private static final String EDIT = "/WEB-INF/jsp/appointment/editappointment.jsp";
    private static final String GROUP = "/WEB-INF/jsp/appointment/appointmentgrouprecords.jsp";
    private static final String USER = "101";
    private static final String COLLEAGUE = "102";

    @TempDir
    static Path directory;
    private static JspRenderServer server;

    @BeforeAll
    static void startServer() throws Exception {
        Appointment nameless = booking(77, USER, null);
        // A colleague's booking of the same time under a name does not belong to it.
        List<Appointment> sameTime = List.of(nameless, booking(78, COLLEAGUE, "FAKE-Walkin, Wim"));
        OscarAppointmentDao appointments = mock(OscarAppointmentDao.class);
        when(appointments.find(77)).thenReturn(nameless);
        when(appointments.findOverlapping(Date.valueOf("2027-02-01"), Time.valueOf("09:00:00"), Time.valueOf("09:29:00")))
                .thenReturn(sameTime);
        Appointment partial = booking(79, COLLEAGUE, null);
        partial.setStartTime(Time.valueOf("09:05:00"));
        partial.setEndTime(Time.valueOf("09:19:00"));
        when(appointments.findOverlapping(Date.valueOf("2027-02-01"), Time.valueOf("09:00:00"), Time.valueOf("09:14:00")))
                .thenReturn(List.of(partial));

        AppointmentStatus toDo = new AppointmentStatus();
        toDo.setStatus("t");
        toDo.setDescription("To Do");
        toDo.setColor("#FDFEC7");
        AppointmentStatusDao statuses = mock(AppointmentStatusDao.class);
        when(statuses.findActive()).thenReturn(List.of(toDo));
        List<Provider> group = List.of(provider(USER), provider(COLLEAGUE));
        MyGroupDao groups = mock(MyGroupDao.class);
        when(groups.search_groupprovider("FAKE-group")).thenReturn(group);
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), anyString(), anyString(), nullable(String.class))).thenReturn(true);

        server = JspRenderServer.builder(directory)
                .jsp(EDIT, GROUP)
                .grantRole("doctor", "x", security)
                .bean(OscarAppointmentDao.class, appointments)
                .bean(AppointmentArchiveDao.class, mock(AppointmentArchiveDao.class))
                .bean(AppointmentStatusDao.class, statuses)
                .bean(AppointmentTypeDao.class, mock(AppointmentTypeDao.class))
                .bean(BillingONCHeader1Dao.class, mock(BillingONCHeader1Dao.class))
                .bean(BillingONExtDao.class, mock(BillingONExtDao.class))
                .bean(CaseManagementManager.class, mock(CaseManagementManager.class))
                .bean(CdsSourceFieldPresenceResolver.class, mock(CdsSourceFieldPresenceResolver.class))
                .bean(DemographicCustDao.class, mock(DemographicCustDao.class))
                .bean(DemographicManager.class, mock(DemographicManager.class))
                .bean(EncounterFormDao.class, mock(EncounterFormDao.class))
                .bean(LookupListManager.class, mock(LookupListManager.class))
                .bean(MyGroupDao.class, groups)
                .bean(ProgramManager.class, mock(ProgramManager.class))
                .bean(ProviderDao.class, mock(ProviderDao.class))
                .bean(ProviderDataDao.class, mock(ProviderDataDao.class))
                .bean(ProviderManager.class, mock(ProviderManager.class))
                .bean(ScheduleDateDao.class, mock(ScheduleDateDao.class))
                .bean(SiteDao.class, mock(SiteDao.class))
                .start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) server.close();
    }

    @Test
    @DisplayName("the form opens with an empty name, for Update stores what the field holds")
    void shouldLeaveTheNameEmpty_onTheEditAppointmentForm() throws Exception {
        Document form = server.request(EDIT)
                .parameter("appointment_no", "77").parameter("provider_no", USER).parameter("demographic_no", "0")
                .render(AppointmentWithoutNameJspIntegrationTest::signIn).assertOk().document();

        assertThat(form.getElementById("keyword").val()).isEmpty();
        assertThat(form.select("input[value=null]").eachAttr("name")).isEmpty();
    }

    @Test
    @DisplayName("Group Action opens, with this booking marked and the one under a name not")
    void shouldMarkOnlyThisBooking_onTheGroupPage() throws Exception {
        Document page = server.request(GROUP).post()
                .parameter("appointment_no", "77").parameter("provider_no", USER).parameter("demographic_no", "0")
                .parameter("appointment_date", "2027-02-01").parameter("start_time", "09:00")
                .parameter("end_time", "09:29").parameter("keyword", "")
                .render(AppointmentWithoutNameJspIntegrationTest::signIn).assertOk().document();

        Element own = rowOf(page, USER);
        assertThat(own.select("input[name^=two]").hasAttr("checked")).isTrue();
        assertThat(own.select("input[name^=appointment_no]").val()).isEqualTo("77");
        Element other = rowOf(page, COLLEAGUE);
        assertThat(other.text()).contains("FAKE-Walkin, Wim");
        assertThat(other.select("input[checked], input[name^=appointment_no]")).isEmpty();
    }

    @Test
    @DisplayName("Group Appt lists a partial overlap without selecting the colleague")
    void shouldShowPartialOverlap_whenOpeningANewGroupAppointment() throws Exception {
        Document page = server.request(GROUP).post()
                .parameter("provider_no", USER).parameter("demographic_no", "1")
                .parameter("appointment_date", "2027-02-01").parameter("start_time", "09:00")
                .parameter("end_time", "09:14").parameter("keyword", "FAKE-Reed, Rob")
                .render(AppointmentWithoutNameJspIntegrationTest::signIn).assertOk().document();

        Element other = rowOf(page, COLLEAGUE);
        assertThat(other.text()).contains("09:05-09:19");
        assertThat(other.select("input[checked], input[name^=appointment_no]")).isEmpty();
    }

    private static Element rowOf(Document page, String provider) {
        Elements rows = page.select("tr:has(input[name^=provider_no][value=" + provider + "])");
        assertThat(rows).as("rows of provider " + provider).hasSize(1);
        return rows.first();
    }

    private static void signIn(HttpServletRequest request) {
        var session = request.getSession();
        session.setAttribute("userrole", "doctor");
        session.setAttribute("user", USER);
        session.setAttribute("userfirstname", "Dana");
        session.setAttribute("userlastname", "FAKE-User");
        session.setAttribute("programId_oscarView", "0");
        ProviderPreference preference = new ProviderPreference();
        preference.setMyGroupNo("FAKE-group");
        session.setAttribute(SessionConstants.LOGGED_IN_PROVIDER_PREFERENCE, preference);
        LoggedInInfo login = new LoggedInInfo();
        login.setLoggedInProvider(provider(USER));
        LoggedInInfo.setLoggedInInfoIntoSession(session, login);
    }

    private static Appointment booking(int number, String provider, String name) {
        Appointment booking = new Appointment();
        ReflectionTestUtils.setField(booking, "id", number);
        booking.setProviderNo(provider);
        booking.setDemographicNo(0);
        booking.setName(name);
        booking.setStatus("t");
        booking.setAppointmentDate(Date.valueOf("2027-02-01"));
        booking.setStartTime(Time.valueOf("09:00:00"));
        booking.setEndTime(Time.valueOf("09:29:00"));
        return booking;
    }

    private static Provider provider(String number) {
        Provider provider = new Provider(number);
        provider.setLastName("FAKE-Provider " + number);
        provider.setFirstName("Dana");
        return provider;
    }
}
