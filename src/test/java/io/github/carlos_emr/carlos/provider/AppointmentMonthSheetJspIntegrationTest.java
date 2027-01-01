/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.provider;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.appointment.service.AppointmentStatusTransitionService;
import io.github.carlos_emr.carlos.commn.dao.MyGroupAccessRestrictionDao;
import io.github.carlos_emr.carlos.commn.dao.MyGroupDao;
import io.github.carlos_emr.carlos.commn.dao.ScheduleDateDao;
import io.github.carlos_emr.carlos.commn.dao.ScheduleHolidayDao;
import io.github.carlos_emr.carlos.commn.dao.SiteDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.ProviderPreference;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.provider.web.ProviderScheduleController;
import io.github.carlos_emr.carlos.provider.web.ScheduleDayViewModelAssembler;
import io.github.carlos_emr.carlos.provider.web.ScheduleMonthViewModelAssembler;
import io.github.carlos_emr.carlos.schedule.workspace.ScheduleWorkspacePreferenceResolver;
import io.github.carlos_emr.carlos.schedule.workspace.ScheduleWorkspacePreferenceResolver.ScheduleWorkspacePreferences;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import io.github.carlos_emr.carlos.utility.SessionConstants;
import java.nio.file.Path;
import java.time.LocalDate;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

@Tag("integration")
@Tag("appointment")
@DisplayName("The month sheet of the schedule")
class AppointmentMonthSheetJspIntegrationTest {
    private static final String PAGE = "/WEB-INF/jsp/provider/appointmentprovideradminmonth.jsp";

    @TempDir
    static Path directory;
    private static JspRenderServer server;

    @BeforeAll
    static void startServer() throws Exception {
        SecurityInfoManager rights = mock(SecurityInfoManager.class);
        when(rights.hasPrivilege(any(), eq("_appointment"), eq("r"), isNull())).thenReturn(true);
        ScheduleWorkspacePreferenceResolver workspace = mock(ScheduleWorkspacePreferenceResolver.class);
        when(workspace.resolve("101")).thenReturn(new ScheduleWorkspacePreferences(false, true, true));
        ScheduleMonthViewModelAssembler monthAssembler = new ScheduleMonthViewModelAssembler(
                rights,
                mock(UserPropertyDAO.class),
                mock(ScheduleHolidayDao.class),
                mock(MyGroupDao.class),
                mock(ProviderDao.class),
                mock(ScheduleDateDao.class),
                mock(MyGroupAccessRestrictionDao.class),
                mock(SiteDao.class));
        server = JspRenderServer.builder(directory)
                .jsp(PAGE)
                .file("/WEB-INF/jsp/provider/mainMenu.jsp", "")
                .grantRole("doctor", "x", rights)
                .controller(ProviderScheduleController.class, () -> new ProviderScheduleController(
                        rights,
                        workspace,
                        mock(AppointmentStatusTransitionService.class),
                        mock(ScheduleDayViewModelAssembler.class),
                        monthAssembler))
                .start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    private static Document open(String year, String month, String day) throws Exception {
        JspRenderServer.Request page = server.open("/provider/providercontrol")
                .parameter("displaymode", "month")
                .parameter("dboperation", "searchappointmentmonth");
        if (year != null) page.parameter("year", year);
        if (month != null) page.parameter("month", month);
        if (day != null) page.parameter("day", day);
        return page.render(request -> {
            request.getSession().setAttribute("user", "101");
            request.getSession().setAttribute("userrole", "doctor");
            request.getSession().setAttribute(SessionConstants.LOGGED_IN_PROVIDER_PREFERENCE, new ProviderPreference());
        }).assertOk().document();
    }

    private static String shown(Document sheet) {
        return sheet.expectFirst("input[name=year]").val() + "-" + Integer.parseInt(sheet.expectFirst("input[name=month]").val());
    }

    @Test
    void shouldShowTheCurrentMonth_withoutADate() throws Exception {
        LocalDate today = LocalDate.now();

        assertThat(shown(open(null, null, null))).isEqualTo(today.getYear() + "-" + today.getMonthValue());
        assertThat(shown(open("", "", ""))).isEqualTo(today.getYear() + "-" + today.getMonthValue());
    }

    @ParameterizedTest
    @CsvSource(value = {"2031,2,14,2031-2", "2031,2,,2031-2", "2031,13,1,2032-1", "' 2031',' 5 ','1 ',2031-5"})
    void shouldShowTheMonth_thatIsAskedFor(String year, String month, String day, String shown) throws Exception {
        assertThat(shown(open(year, month, day))).isEqualTo(shown);
    }
}
