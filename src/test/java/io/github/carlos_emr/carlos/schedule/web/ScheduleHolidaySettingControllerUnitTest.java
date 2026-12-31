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
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.schedule.service.ScheduleHolidayService;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.mock.web.MockHttpServletRequest;

@Tag("unit")
@Tag("schedule")
@DisplayName("Access to the holidays of the clinic")
class ScheduleHolidaySettingControllerUnitTest {
    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final ScheduleHolidayService holidays = mock(ScheduleHolidayService.class);
    private PageServletFixture servlet;

    @BeforeEach
    void startServlet() {
        when(rights.hasPrivilege(any(), eq("_admin.schedule"), eq("w"), isNull())).thenReturn(true);
        servlet = PageServletFixture.with(rights, ScheduleHolidaySettingController.class,
                () -> new ScheduleHolidaySettingController(holidays));
    }

    @AfterEach
    void stopServlet() {
        servlet.close();
    }

    private MockHttpServletRequest request(String method, String operation) {
        MockHttpServletRequest request = servlet.signedIn(method,
                "/schedule/HolidaySetting" + (operation == null ? "" : operation));
        request.setParameter("holiday_name", "FAKE holiday");
        request.setParameter("day", "2032-02-09", "2032-02-10");
        request.setParameter("year", "2032");
        request.setParameter("month", "2");
        return request;
    }

    @ParameterizedTest
    @CsvSource(value = {"GET,", "POST,Save", "POST,Delete"})
    void shouldRefuseEverybody_withoutTheRightToWrite(String method, String operation) throws Exception {
        when(rights.hasPrivilege(any(), eq("_admin.schedule"), eq("w"), isNull())).thenReturn(false);
        when(rights.hasPrivilege(any(), eq("_admin.schedule"), eq("r"), isNull())).thenReturn(true);

        assertThat(servlet.send(request(method, operation)).getStatus()).isEqualTo(403);
        verifyNoInteractions(holidays);
    }

    @ParameterizedTest
    @CsvSource(value = {"GET,Save", "HEAD,Save", "GET,Delete", "HEAD,Delete", "POST,"})
    void shouldChangeNothing_byAnotherMethod(String method, String operation) throws Exception {
        assertThat(servlet.send(request(method, operation)).getStatus()).isEqualTo(405);
        verifyNoInteractions(holidays);
    }

    @Test
    void shouldRefuseAnOperation_atTheAddressOfThePage() throws Exception {
        MockHttpServletRequest request = request("GET", null);
        request.setParameter("dboperation", "Save");

        assertThat(servlet.send(request).getStatus()).isEqualTo(400);
    }

    @ParameterizedTest
    @CsvSource({"Save,day,x", "Delete,day,2032-02-30", "Save,holiday_name,' '", "Save,year,x", "Delete,month,''"})
    void shouldRefuseTheRequest_withAnUnusableValue(String operation, String field, String value) throws Exception {
        MockHttpServletRequest request = request("POST", operation);
        request.setParameter(field, value);

        assertThat(servlet.send(request).getStatus()).isEqualTo(400);
        verifyNoInteractions(holidays);
    }

    /** The calendars of the schedule fill their copy again when it is missing. */
    @ParameterizedTest
    @CsvSource(value = {"GET,", "POST,Save", "POST,Delete"})
    void shouldForgetTheCopyInTheSession_whereverThePageIsShown(String method, String operation) throws Exception {
        MockHttpServletRequest request = request(method, operation);
        request.getSession().setAttribute("scheduleHolidayBean", Map.of());

        assertThat(servlet.send(request).getForwardedUrl()).isEqualTo("/WEB-INF/jsp/schedule/scheduleholidaysetting.jsp");
        assertThat(request.getSession().getAttribute("scheduleHolidayBean")).isNull();
    }

    @Test
    void shouldPassOnTheDays_whenTheyAreSaved() throws Exception {
        servlet.send(request("POST", "Save"));

        verify(holidays).save(List.of(LocalDate.of(2032, 2, 9), LocalDate.of(2032, 2, 10)), "FAKE holiday");
    }
}
