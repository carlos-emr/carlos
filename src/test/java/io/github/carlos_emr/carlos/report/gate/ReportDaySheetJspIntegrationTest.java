/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.report.gate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.nio.file.Path;
import java.util.List;

import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.appointment.service.AppointmentDaySheetService;
import io.github.carlos_emr.carlos.appointment.service.DaySheetLoader;
import io.github.carlos_emr.carlos.appointment.service.DaySheetQuery;
import io.github.carlos_emr.carlos.commn.dao.AppointmentDaySheetRow;
import io.github.carlos_emr.carlos.commn.dao.OscarLogDao;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import jakarta.servlet.http.HttpServletRequest;

/** The day sheet as a browser gets it, and its button pressed as a browser does it. */
@Tag("integration")
@Tag("report")
@DisplayName("Page of the day sheet")
class ReportDaySheetJspIntegrationTest {
    private static final String DAY = "2026-11-06";
    private static final String FORM = "form[action$=/report/ReportDaySheetAcknowledge]";
    private static final AppointmentDaySheetRow FIRST = row(1, "1000");
    private static final AppointmentDaySheetRow SECOND = row(2, "unversioned");
    private static final DaySheetLoader DAY_SHEETS = mock(DaySheetLoader.class);
    private static final AppointmentDaySheetService ACKNOWLEDGEMENTS = mock(AppointmentDaySheetService.class);
    private static final SecurityInfoManager SECURITY = mock(SecurityInfoManager.class);

    @TempDir
    static Path directory;
    private static JspRenderServer server;

    @BeforeAll
    static void startServer() throws Exception {
        server = JspRenderServer.builder(directory)
                .jsp("/WEB-INF/jsp/report/reportdaysheet.jsp")
                .bean(OscarLogDao.class, mock(OscarLogDao.class))
                .bean(ProviderDao.class, mock(ProviderDao.class))
                .controller(ReportDaySheetController.class,
                        () -> new ReportDaySheetController(DAY_SHEETS, ACKNOWLEDGEMENTS, SECURITY, mock(ProviderDao.class)))
                .grantRole("doctor", "x", SECURITY)
                .start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    @BeforeEach
    void listTwoAppointments() {
        reset(DAY_SHEETS, ACKNOWLEDGEMENTS, SECURITY);
        when(SECURITY.hasPrivilege(any(), any(), any(), nullable(String.class))).thenReturn(true);
        when(DAY_SHEETS.load(any(), any())).thenReturn(List.of(FIRST, SECOND));
    }

    @Test
    void shouldAcknowledgeWhatItShows_whenTheButtonIsPressed() throws Exception {
        when(ACKNOWLEDGEMENTS.acknowledge(any(), any())).thenReturn(List.of(SECOND));
        Document page = draw(sheet("new"));
        assertThat(page.select(FORM + " input[name=displayedAppointment]").eachAttr("value"))
                .containsExactly("1:1000", "2:unversioned");

        Document answer = draw(press(page.selectFirst(FORM)));

        verify(ACKNOWLEDGEMENTS).acknowledge(eq(List.of(FIRST, SECOND)), eq("999998"));
        verify(DAY_SHEETS, times(2)).load(eq(
                new DaySheetQuery("_grp_FAKE & group", DAY, "2026-11-07", "8", "20", "name", true, true)), any());
        assertThat(answer.selectFirst("[role=status]").text()).contains("Acknowledged 1").contains("Skipped 1");
        assertThat(answer.select("tbody tr")).hasSize(1);
        assertThat(answer.select(FORM)).isEmpty();
    }

    @Test
    void shouldHaveNoButton_whenAllAppointmentsAreListed() throws Exception {
        Document page = draw(sheet("all"));

        assertThat(page.select("tbody tr")).hasSize(2);
        assertThat(page.select(FORM)).isEmpty();
    }

    @Test
    void shouldHaveNoButton_whenTheUserMayNotWriteAppointments() throws Exception {
        when(SECURITY.hasPrivilege(any(), eq("_appointment"), any(), nullable(String.class))).thenReturn(false);

        Document page = draw(sheet("new"));

        assertThat(page.select("tbody tr")).hasSize(2);
        assertThat(page.select(FORM)).isEmpty();
    }

    @Test
    void shouldKeepTheChoice_whenAColumnIsPressed() throws Exception {
        String link = draw(sheet("all")).select("th a").get(1).attr("href");

        assertThat(link).startsWith("/carlos/report/ViewReportdaysheet?provider_no=_grp_FAKE%20%26%20group&sdate=" + DAY)
                .contains("&edate=2026-11-07&sTime=8&eTime=20&rosteredStatus=true&orderby=name&dsmode=all");
    }

    private static JspRenderServer.Request sheet(String mode) {
        return server.open("/report/ViewReportdaysheet").parameter("dsmode", mode)
                .parameter("provider_no", "_grp_FAKE & group").parameter("sdate", DAY).parameter("edate", "2026-11-07")
                .parameter("sTime", "8").parameter("eTime", "20").parameter("orderby", "name")
                .parameter("rosteredStatus", "true");
    }

    private static JspRenderServer.Request press(Element form) {
        assertThat(form.attr("method")).isEqualTo("post");
        JspRenderServer.Request request = server.open(form.attr("action").substring(JspRenderServer.CONTEXT_PATH.length())).post();
        for (Element field : form.select("input")) {
            request.parameter(field.attr("name"), field.attr("value"));
        }
        return request;
    }

    private static Document draw(JspRenderServer.Request request) throws Exception {
        return request.render(ReportDaySheetJspIntegrationTest::signIn).assertOk().document();
    }

    private static void signIn(HttpServletRequest request) {
        PageServletFixture.signIn(request.getSession());
        request.getSession().setAttribute("userrole", "doctor");
        request.getSession().setAttribute("user", "999998");
    }

    private static AppointmentDaySheetRow row(int id, String version) {
        return new AppointmentDaySheetRow("1990-01-15", null, DAY, "P1", "09:00:00", "09:14:00", "", "FAKE-Patient, Sam",
                null, "FAKE-Patient", "Sam", "F", null, null, null, null, null, null, null, null, id, version);
    }
}
