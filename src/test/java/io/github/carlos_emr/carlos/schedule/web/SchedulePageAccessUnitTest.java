/*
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
package io.github.carlos_emr.carlos.schedule.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.dao.MyGroupDao;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.dao.ScheduleTemplateCodeDao;
import io.github.carlos_emr.carlos.commn.dao.ScheduleTemplateDao;
import io.github.carlos_emr.carlos.commn.dao.SiteDao;
import io.github.carlos_emr.carlos.commn.model.ScheduleTemplate;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import java.util.List;
import java.util.function.BiFunction;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.mock.web.MockHttpServletResponse;

@Tag("unit")
@Tag("security")
@Tag("schedule")
@DisplayName("Access to the pages that only show a schedule")
class SchedulePageAccessUnitTest {
    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);

    private <C> void shouldAnswer(Class<C> controller, BiFunction<SecurityInfoManager, SiteDao, C> construct, String method,
                                  String address, int status, String page) throws Exception {
        try (PageServletFixture servlet =
                     PageServletFixture.with(rights, controller, () -> construct.apply(rights, mock(SiteDao.class)))) {
            MockHttpServletResponse response = servlet.send(servlet.signedIn(method, address));

            assertThat(response.getStatus()).isEqualTo(status);
            assertThat(response.getForwardedUrl()).isEqualTo(switch (status) {
                case 200 -> "/WEB-INF/jsp/schedule/" + page + ".jsp";
                case 403 -> "/WEB-INF/jsp/error/securityError.jsp";
                default -> null;
            });
        }
    }

    private void allow(String object, String level) {
        when(rights.hasPrivilege(any(), eq(object), eq(level), isNull())).thenReturn(true);
    }

    @ParameterizedTest
    @CsvSource({"_admin.schedule,r,GET,200", "_appointment,w,GET,403", "_admin.schedule,r,POST,405"})
    void shouldShowTheScheduleSetting_forTheRightToReadIt(String object, String level, String method, int status)
            throws Exception {
        allow(object, level);
        shouldAnswer(ScheduleTemplateSettingController.class,
                (sec, _) -> new ScheduleTemplateSettingController(
                        new ScheduleTemplateSettingViewModelAssembler(sec, mock(ProviderDao.class))),
                method, "/schedule/TemplateSetting", status, "scheduletemplatesetting");
    }

    @ParameterizedTest
    @CsvSource({"_appointment,r,GET,200", "_admin.schedule,w,GET,403", "_appointment,r,POST,405"})
    void shouldShowTheFreeTimes_forTheRightToReadAppointments(String object, String level, String method, int status)
            throws Exception {
        allow(object, level);
        shouldAnswer(ScheduleFlipViewController.class,
                (sec, sites) -> new ScheduleFlipViewController(sec, sites, new ScheduleFlipViewViewModelAssembler(
                        mock(ProviderDao.class), mock(MyGroupDao.class), mock(OscarAppointmentDao.class),
                        mock(ScheduleTemplateDao.class), mock(ScheduleTemplateCodeDao.class), sites)),
                method, "/schedule/FlipView", status, "scheduleflipview");
    }

    @ParameterizedTest
    @CsvSource({"_admin.schedule,w,GET,200", "_appointment,r,GET,200", "_admin.schedule,r,GET,403", "_appointment,w,GET,403",
        "_admin.schedule,w,POST,405"})
    void shouldShowPreviewAndLastPage_forOneOfTheTwoRights(String object, String level, String method, int status)
            throws Exception {
        allow(object, level);
        ScheduleTemplateDao templates = mock(ScheduleTemplateDao.class);
        ScheduleTemplate stub = new ScheduleTemplate();
        stub.setTimecode("6".repeat(24));
        when(templates.findByProviderNoAndName(any(), any())).thenReturn(List.of(stub));
        shouldAnswer(ScheduleDisplayTemplateController.class,
                (sec, sites) -> new ScheduleDisplayTemplateController(sec, sites,
                        new ScheduleDisplayTemplateViewModelAssembler(templates, mock(ScheduleTemplateCodeDao.class))),
                method, "/schedule/DisplayTemplate", status, "scheduleDisplayTemplate");
        shouldAnswer(ScheduleDateFinalController.class, ScheduleDateFinalController::new, method, "/schedule/DateFinal", status,
                "scheduledatefinal");
    }
}
