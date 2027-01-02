/*
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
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
import io.github.carlos_emr.carlos.commn.dao.RScheduleDao;
import io.github.carlos_emr.carlos.commn.dao.ScheduleTemplateDao;
import io.github.carlos_emr.carlos.commn.dao.SiteDao;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.schedule.service.ScheduleTemplateService;
import java.sql.Date;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;

@Tag("unit")
@Tag("schedule")
@DisplayName("Week setting of a provider")
class ScheduleTemplateApplyingControllerUnitTest {
    private static final String PAGE = "/schedule/TemplateApplying";
    private static final String DELETE = "/schedule/TemplatePeriodDelete";

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final ScheduleTemplateService templates = mock(ScheduleTemplateService.class);
    private PageServletFixture servlet;

    @BeforeEach
    void startServlet() {
        when(rights.hasPrivilege(any(), eq("_admin.schedule"), eq("w"), isNull())).thenReturn(true);
        SiteDao sites = mock(SiteDao.class);
        ScheduleTemplateApplyingViewModelAssembler assembler = new ScheduleTemplateApplyingViewModelAssembler(
                mock(RScheduleDao.class), mock(ScheduleTemplateDao.class), sites, rights);
        servlet = PageServletFixture.with(rights, ScheduleTemplateApplyingController.class,
                () -> new ScheduleTemplateApplyingController(rights, sites, templates, assembler));
    }

    @AfterEach
    void stopServlet() {
        servlet.close();
    }

    private MockHttpServletRequest request(String method, String address) {
        MockHttpServletRequest request = servlet.signedIn(method, address);
        request.setParameter("provider_no", "999997");
        request.setParameter("provider_name", "FAKE-Dubé, Anne & Co");
        request.setParameter("sdate", "2031-05-14");
        return request;
    }

    @Test
    void shouldShowThePage_onGet() throws Exception {
        assertThat(servlet.send(request("GET", PAGE)).getForwardedUrl())
                .isEqualTo("/WEB-INF/jsp/schedule/scheduletemplateapplying.jsp");
    }

    @ParameterizedTest
    @CsvSource({"GET," + PAGE, "POST," + DELETE})
    void shouldRefuseEverybody_whoMayOnlyReadTheSetting(String method, String address) throws Exception {
        when(rights.hasPrivilege(any(), any(), any(), any())).thenAnswer(call -> "r".equals(call.getArgument(2)));

        assertThat(servlet.send(request(method, address)).getStatus()).isEqualTo(403);
        verifyNoInteractions(templates);
    }

    @Test
    void shouldDeleteThePeriod_andShowTheSettingOfTheSameProvider() throws Exception {
        String shown = servlet.send(request("POST", DELETE)).getRedirectedUrl();

        verify(templates).deletePeriod("999997", Date.valueOf("2031-05-14"));
        assertThat(shown).endsWith(PAGE + "?provider_no=999997&provider_name=FAKE-Dub%C3%A9%2C+Anne+%26+Co");
    }

    @ParameterizedTest
    @CsvSource({"GET," + DELETE + ",,405", "HEAD," + DELETE + ",,405", "GET," + PAGE + ",1,400", "POST," + PAGE + ",1,405"})
    void shouldDeleteNothing_withoutAPostToTheAddressOfTheDelete(String method, String address, String delete, int status)
            throws Exception {
        MockHttpServletRequest request = request(method, address);
        if (delete != null) {
            request.setParameter("delete", delete);
        }

        assertThat(servlet.send(request).getStatus()).isEqualTo(status);
        verifyNoInteractions(templates);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "today", "2031-02-30"})
    void shouldDeleteNothing_forADateThatIsNone(String start) throws Exception {
        MockHttpServletRequest request = request("POST", DELETE);
        request.setParameter("sdate", start);

        assertThat(servlet.send(request).getStatus()).isEqualTo(400);
        verifyNoInteractions(templates);
    }
}
