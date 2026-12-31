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
package io.github.carlos_emr.carlos.admin.web;

import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.admin.service.LogReportLoader;
import io.github.carlos_emr.carlos.admin.service.LogReportLoader.Question;
import io.github.carlos_emr.carlos.admin.service.LogReportLoader.ReportProvider;
import io.github.carlos_emr.carlos.admin.service.LogReportLoader.Row;
import io.github.carlos_emr.carlos.admin.service.ServerLogLoader;
import io.github.carlos_emr.carlos.admin.service.ServerLogLoader.ServerLog;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@DisplayName("Security Log Report and the log files of the server")
@Tag("unit")
@Tag("admin")
@Tag("security")
class LogReportControllerUnitTest extends CarlosUnitTestBase {

    private static final String REPORT = "/WEB-INF/jsp/admin/logReport.jsp";
    private static final String SERVER_LOG = "/WEB-INF/jsp/admin/oscarLogging.jsp";
    private static final List<ReportProvider> PROVIDERS = List.of(new ReportProvider("101", "FAKE Adams"));
    private static final List<Row> ROWS = List.of(new Row("2026-04-01 09:00:00.0", "read", "eChart", "1", "10.0.0.1",
            "FAKE Adams", "7", ""));

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final LogReportLoader reports = mock(LogReportLoader.class);
    private final ServerLogLoader serverLogs = mock(ServerLogLoader.class);
    private PageServletFixture servlet;

    @BeforeEach
    void startServlet() {
        grant("_admin", true);
        when(reports.providersFor(any())).thenReturn(PROVIDERS);
        when(reports.rows(any(), eq(PROVIDERS), any())).thenReturn(ROWS);
        servlet = PageServletFixture.with(rights, LogReportController.class, () -> new LogReportController(reports, serverLogs));
    }

    @AfterEach
    void stopServlet() {
        servlet.close();
    }

    private void grant(String object, boolean granted) {
        when(rights.hasPrivilege(any(), eq(object), eq("r"), isNull())).thenReturn(granted);
    }

    private MockHttpServletRequest run(String provider, String content, String from, String to) {
        MockHttpServletRequest request = servlet.signedIn("POST", "/admin/LogReportRun");
        request.setParameter("providerNo", provider);
        request.setParameter("content", content);
        request.setParameter("startDate", from);
        request.setParameter("endDate", to);
        request.setParameter("submit", "FAKE label");
        return request;
    }

    private static Question question(String provider, boolean logins, String from, String until) {
        return new Question(provider, logins, java.sql.Date.valueOf(from), java.sql.Date.valueOf(until));
    }

    @Test
    void shouldOfferTheProviders_beforeAReportHasRun() throws Exception {
        MockHttpServletRequest request = servlet.signedIn("GET", "/admin/LogReport");

        assertThat(servlet.send(request).getForwardedUrl()).isEqualTo(REPORT);

        assertThat(request.getAttribute("providers")).isEqualTo(PROVIDERS);
        assertThat(request.getAttribute("rows")).isNull();
        verify(reports, never()).rows(any(), any(), any());
    }

    @ParameterizedTest
    @CsvSource({"2004-02-29, 2004-02-29, 2004-03-01", "2003-12-31, 2004-01-01, 2004-01-02"})
    void shouldIncludeTheLastDay_ofThePeriod(String from, String to, String until) throws Exception {
        MockHttpServletRequest request = run("*", "admin", from, to);

        assertThat(servlet.send(request).getForwardedUrl()).isEqualTo(REPORT);

        verify(reports).rows(any(), eq(PROVIDERS), eq(question(null, false, from, until)));
        assertThat(request.getAttribute("rows")).isEqualTo(ROWS);
    }

    @ParameterizedTest
    @CsvSource({"101, login, 101, true", "101, admin, 101, false", "*, login, , true", "*, '', , false", "*, other, , false"})
    void shouldPassOnWhatTheFormAsksFor_whenTheReportRuns(String chosen, String content, String provider, boolean logins)
            throws Exception {
        servlet.send(run(chosen, content, "2026-04-01", "2026-04-19"));

        verify(reports).rows(any(), any(), eq(question(provider, logins, "2026-04-01", "2026-04-20")));
    }

    @Test
    void shouldReportWithoutLimits_whereNoDateIsGiven() throws Exception {
        assertThat(servlet.send(run("*", "admin", "", "")).getStatus()).isEqualTo(200);

        verify(reports).rows(any(), any(), eq(question(null, false, "1900-01-01", "2999-01-02")));
    }

    @ParameterizedTest
    @CsvSource({"FAKE, 2026-04-19", "2026-04-01, FAKE"})
    void shouldAskForAnotherDate_whenATextIsNoDate(String from, String to) throws Exception {
        MockHttpServletRequest request = run("*", "admin", from, to);

        assertThat(servlet.send(request).getForwardedUrl()).isEqualTo(REPORT);

        assertThat(request.getAttribute("dateError")).isEqualTo("Invalid date format. Please use YYYY-MM-DD.");
        assertThat(request.getAttribute("providers")).isEqualTo(PROVIDERS);
        verify(reports, never()).rows(any(), any(), any());
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    @DisplayName("says that the report failed instead of showing it as a period without activity")
    void shouldReportTheFailure_whenAReadFails(boolean providers) throws Exception {
        QueryTimeoutException failure = new QueryTimeoutException("FAKE patient text");
        if (providers) {
            when(reports.providersFor(any())).thenThrow(failure);
        } else {
            when(reports.rows(any(), any(), any())).thenThrow(failure);
        }
        MockHttpServletRequest request = run("*", "admin", "2026-04-01", "2026-04-19");

        try (LogCapture log = LogCapture.forLogger(LogReportController.class)) {
            MockHttpServletResponse response = servlet.send(request);

            assertThat(response.getForwardedUrl()).isEqualTo(REPORT);
            assertThat(response.getStatus()).isEqualTo(500);
            assertThat(log.messages()).singleElement().asString()
                    .contains("The log report failed", "QueryTimeoutException").doesNotContain("FAKE patient text");
        }
        assertThat(request.getAttribute("reportFailed")).isEqualTo(true);
        assertThat(request.getAttribute("rows")).isNull();
    }

    @Test
    void shouldNotReportAFailure_forAPeriodWithoutActivity() throws Exception {
        when(reports.rows(any(), any(), any())).thenReturn(List.of());
        MockHttpServletRequest request = run("*", "admin", "2026-04-01", "2026-04-19");

        assertThat(servlet.send(request).getStatus()).isEqualTo(200);

        assertThat(request.getAttribute("reportFailed")).isNull();
        assertThat(request.getAttribute("rows")).isEqualTo(List.of());
    }

    @ParameterizedTest
    @CsvSource({"GET, 400", "POST, 405"})
    void shouldRunNoReport_atTheAddressOfThePage(String method, int status) throws Exception {
        MockHttpServletRequest request = servlet.signedIn(method, "/admin/LogReport");
        request.setParameter("submit", "FAKE label");

        assertThat(servlet.send(request).getStatus()).isEqualTo(status);

        verifyNoInteractions(reports);
    }

    @ParameterizedTest
    @CsvSource({"_admin, 200", "_admin.reporting, 200", "_site_access_privacy, 403"})
    void shouldAskForTheAdministratorOrTheReportingRight_onEveryAddress(String object, int status) throws Exception {
        grant("_admin", false);
        grant(object, true);

        for (String address : List.of("/admin/LogReport", "/admin/LogReportRun", "/admin/ViewOscarLogging")) {
            assertThat(servlet.send(servlet.signedIn("GET", address)).getStatus()).as(address).isEqualTo(status);
        }
    }

    @Test
    void shouldOfferTodaysServerLog_withoutReadingIt() throws Exception {
        MockHttpServletRequest request = servlet.signedIn("GET", "/admin/ViewOscarLogging");

        assertThat(servlet.send(request).getForwardedUrl()).isEqualTo(SERVER_LOG);

        assertThat(request.getAttribute("reportType")).isEqualTo("general");
        assertThat(LocalDate.parse((String) request.getAttribute("reportDate"))).isAfter(LocalDate.now().minusDays(2));
        verifyNoInteractions(serverLogs);
    }

    @Test
    void shouldShowTheServerLog_ofTheChosenDay() throws Exception {
        when(serverLogs.load("mysql", "2026-04-01")).thenReturn(new ServerLog("FAKE log", "FAKE problem"));
        MockHttpServletRequest request = servlet.signedIn("GET", "/admin/ViewOscarLogging");
        request.setParameter("reportDate", "2026-04-01");
        request.setParameter("reportType", "mysql");

        assertThat(servlet.send(request).getForwardedUrl()).isEqualTo(SERVER_LOG);

        assertThat(request.getAttribute("logText")).isEqualTo("FAKE log");
        assertThat(request.getAttribute("problem")).isEqualTo("FAKE problem");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "nope", "2026-04-01/..", "../../2026-04-01", "٢٠٢٦-04-01"})
    void shouldReadNoServerLog_forATextThatIsNoDay(String day) throws Exception {
        MockHttpServletRequest request = servlet.signedIn("GET", "/admin/ViewOscarLogging");
        request.setParameter("reportDate", day);

        assertThat(servlet.send(request).getStatus()).isEqualTo(400);

        verifyNoInteractions(serverLogs);
    }
}
