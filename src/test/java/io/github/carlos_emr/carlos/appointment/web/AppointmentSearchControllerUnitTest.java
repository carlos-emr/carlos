/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.appointment.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.dao.ScheduleTemplateCodeDao;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

@Tag("unit")
@Tag("appointment")
@DisplayName("Search for a free time")
class AppointmentSearchControllerUnitTest {
    private static final String FORM = "/appointment/appointmentsearch";
    private static final String RESULT = "/appointment/appointmentsearchResults";
    private static final String PAGE = "/WEB-INF/jsp/appointment/appointmentsearch.jsp";

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final NextAppointmentSearchHelper schedules = mock(NextAppointmentSearchHelper.class);
    private PageServletFixture pages;
    private MockHttpServletRequest last;

    @BeforeEach
    void startServlet() {
        when(rights.hasPrivilege(any(), eq("_appointment"), eq("r"), isNull())).thenReturn(true);
        pages = PageServletFixture.with(rights, AppointmentSearchController.class, () -> new AppointmentSearchController(
                mock(ProviderDao.class), mock(ScheduleTemplateCodeDao.class), schedules));
    }

    @AfterEach
    void stopServlet() {
        pages.close();
    }

    private MockHttpServletResponse send(String method, String address, Map<String, String> values) throws Exception {
        last = pages.signedIn(method, address);
        values.forEach(last::setParameter);
        return pages.send(last);
    }

    private NextAppointmentSearchBean searched() {
        ArgumentCaptor<NextAppointmentSearchBean> search = ArgumentCaptor.forClass(NextAppointmentSearchBean.class);
        verify(schedules).search(search.capture());
        return search.getValue();
    }

    @Test
    void shouldSearchNothing_whenTheWindowOpens() throws Exception {
        assertThat(send("GET", FORM, Map.of("provider_no", "101")).getForwardedUrl()).isEqualTo(PAGE);

        assertThat(last.getAttribute("results")).isNull();
        assertThat(last.getAttribute("form")).isEqualTo(new AppointmentSearchForm("101", "daily", 9, 17, "", 3));
        verifyNoInteractions(schedules);
    }

    @Test
    void shouldShowAsManyTimesAsAskedFor_whenTheSearchFindsMore() throws Exception {
        NextAppointmentSearchResult first = new NextAppointmentSearchResult();
        NextAppointmentSearchResult second = new NextAppointmentSearchResult();
        when(schedules.search(any())).thenReturn(List.of(first, second, new NextAppointmentSearchResult()));

        MockHttpServletResponse response = send("GET", RESULT, Map.of("provider_no", "101", "dayOfWeek", "2",
                "startTime", "8", "endTime", "12", "code", "A", "numberOfResults", "2"));

        assertThat(response.getForwardedUrl()).isEqualTo(PAGE);
        assertThat(last.getAttribute("results")).isEqualTo(List.of(first, second));
        assertThat(searched()).usingRecursiveComparison().isEqualTo(search("101", "2", "8", "12", "A", 2));
    }

    @Test
    void shouldSearchWithTheValuesOfTheWindow_whenNoneIsSent() throws Exception {
        send("GET", RESULT, Map.of());

        assertThat(searched()).usingRecursiveComparison().isEqualTo(search("", "daily", "9", "17", "", 3));
    }

    private static NextAppointmentSearchBean search(String provider, String day, String start, String end, String code,
                                                    int results) {
        NextAppointmentSearchBean search = new NextAppointmentSearchBean();
        search.setProviderNo(provider);
        search.setDayOfWeek(day);
        search.setStartTimeOfDay(start);
        search.setEndTimeOfDay(end);
        search.setCode(code);
        search.setNumResults(results);
        return search;
    }

    @ParameterizedTest
    @CsvSource({"dayOfWeek, 8", "dayOfWeek, monday", "startTime, x", "endTime, 9:00",
            "numberOfResults, many", "numberOfResults, 0", "numberOfResults, -1",
            "numberOfResults, 2.5", "numberOfResults, 9999999999"})
    void shouldAnswerBadRequest_forAValueThatNoListOffers(String field, String value) throws Exception {
        assertThat(send("GET", RESULT, Map.of(field, value)).getStatus()).isEqualTo(400);

        verifyNoInteractions(schedules);
    }

    @Test
    void shouldAnswerBadRequest_whenNumberOfResultsIsUnreadableOnTheForm() throws Exception {
        assertThat(send("GET", FORM, Map.of("numberOfResults", "many")).getStatus()).isEqualTo(400);

        verifyNoInteractions(schedules);
    }

    @Test
    void shouldRefuseTheSearch_atTheAddressOfTheWindow() throws Exception {
        assertThat(send("GET", FORM, Map.of("method", "search")).getStatus()).isEqualTo(400);

        verifyNoInteractions(schedules);
    }

    @ParameterizedTest
    @ValueSource(strings = {FORM, RESULT})
    void shouldRefuse_withoutTheRightForAppointments(String address) throws Exception {
        when(rights.hasPrivilege(any(), eq("_appointment"), eq("r"), isNull())).thenReturn(false);

        assertThat(send("GET", address, Map.of()).getStatus()).isEqualTo(403);

        verifyNoInteractions(schedules);
    }
}
