/*
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.appointment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.PMmodule.service.ProgramManager;
import io.github.carlos_emr.carlos.PMmodule.service.ProviderManager;
import io.github.carlos_emr.carlos.commn.dao.AppointmentStatusDao;
import io.github.carlos_emr.carlos.commn.dao.AppointmentTypeDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicCustDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.EncounterFormDao;
import io.github.carlos_emr.carlos.commn.dao.MyGroupDao;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.dao.SiteDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.commn.model.AppointmentStatus;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.ProviderPreference;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.LookupListManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SessionConstants;
import jakarta.servlet.http.HttpServletRequest;
import java.nio.file.Path;
import java.util.List;
import java.util.Properties;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Renders the booking form at a time that another visit of the provider already takes. */
@Tag("integration")
@Tag("appointment")
class AddAppointmentDoubleBookingJspIntegrationTest {
    private static final String PAGE = "/WEB-INF/jsp/appointment/addappointment.jsp";
    private static final String USER = "999998";

    @TempDir
    static Path directory;
    private static final OscarAppointmentDao APPOINTMENTS = mock(OscarAppointmentDao.class);
    private static JspRenderServer server;

    @BeforeAll
    static void startServer() throws Exception {
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), anyString(), anyString(), nullable(String.class))).thenReturn(true);
        AppointmentStatus toDo = new AppointmentStatus();
        toDo.setStatus("t");
        toDo.setDescription("To Do");
        toDo.setColor("#FDFEC7");
        AppointmentStatusDao statuses = mock(AppointmentStatusDao.class);
        when(statuses.findActive()).thenReturn(List.of(toDo));
        server = JspRenderServer.builder(directory)
                .jsp(PAGE)
                .grantRole("doctor", "x", security)
                .bean(OscarAppointmentDao.class, APPOINTMENTS)
                .bean(AppointmentStatusDao.class, statuses)
                .bean(AppointmentTypeDao.class, mock(AppointmentTypeDao.class))
                .bean(DemographicCustDao.class, mock(DemographicCustDao.class))
                .bean(DemographicDao.class, mock(DemographicDao.class))
                .bean(DemographicManager.class, mock(DemographicManager.class))
                .bean(EncounterFormDao.class, mock(EncounterFormDao.class))
                .bean(LookupListManager.class, mock(LookupListManager.class))
                .bean(MyGroupDao.class, mock(MyGroupDao.class))
                .bean(ProgramManager.class, mock(ProgramManager.class))
                .bean(ProviderDao.class, mock(ProviderDao.class))
                .bean(ProviderManager.class, mock(ProviderManager.class))
                .bean(SiteDao.class, mock(SiteDao.class))
                .bean(UserPropertyDAO.class, mock(UserPropertyDAO.class))
                .start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) server.close();
    }

    /** The name column may be empty: only another program or an old import leaves it so. */
    @Test
    void shouldWarnOfADoubleBooking_whenTheOtherVisitHasNoName() throws Exception {
        assertThat(warnings(null)).singleElement().asString().contains("Double Booking").doesNotContain("CANNOT");
    }

    @Test
    void shouldSayThatTheTimeCannotBeBooked_whenItIsBlocked() throws Exception {
        assertThat(warnings("do_not_book")).singleElement().asString().contains("Double Booking", "You CANNOT book");
    }

    private static List<String> warnings(String otherName) throws Exception {
        Appointment other = new Appointment();
        other.setName(otherName);
        when(APPOINTMENTS.search_appt(any(), eq(USER), any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(List.of(other));
        Document page = server.request(PAGE).parameter("bFirstDisp", "true").parameter("provider_no", USER)
                .parameter("year", "2027").parameter("month", "2").parameter("day", "2")
                .parameter("start_time", "18:30").parameter("duration", "15")
                .render(AddAppointmentDoubleBookingJspIntegrationTest::signIn).assertOk().document();
        return page.select("div.alert-danger[role=alert]:contains(Double Booking)").eachText();
    }

    private static void signIn(HttpServletRequest request) {
        var session = request.getSession();
        session.setAttribute("userrole", "doctor");
        session.setAttribute("user", USER);
        session.setAttribute("userfirstname", "FAKE");
        session.setAttribute("userlastname", "User");
        session.setAttribute("programId_oscarView", "0");
        session.setAttribute("providerBean", new Properties());
        ProviderPreference preference = new ProviderPreference();
        preference.setMyGroupNo("FAKE-group");
        session.setAttribute(SessionConstants.LOGGED_IN_PROVIDER_PREFERENCE, preference);
        LoggedInInfo login = new LoggedInInfo();
        login.setLoggedInProvider(new Provider(USER));
        LoggedInInfo.setLoggedInInfoIntoSession(session, login);
    }
}
