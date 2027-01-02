/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.dashboard.admin;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import jakarta.servlet.http.HttpServletResponse;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.managers.DashboardManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.report.data.ConfiguredReportQuery;
import io.github.carlos_emr.carlos.report.data.ReportLimitNotice;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.server.ResponseStatusException;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

class ExportResultsControllerUnitTest extends CarlosUnitTestBase {
    private final LoggedInInfo user = mock(LoggedInInfo.class);
    private MockHttpServletRequest request;

    private ExportResultsController action(String csv) {
        var security = mock(SecurityInfoManager.class);
        var dashboard = mock(DashboardManager.class);
        registerMock(SecurityInfoManager.class, security);
        registerMock(DashboardManager.class, dashboard);
        when(security.hasPrivilege(user, "_tickler", SecurityInfoManager.WRITE, null)).thenReturn(true);
        when(security.hasPrivilege(user, "_demographic", SecurityInfoManager.READ, null)).thenReturn(true);
        when(dashboard.exportDrilldownQueryResultsToCSV(user, null, 4174)).thenReturn(csv);
        ExportResultsController action = newController(ExportResultsController.class);
        request = new MockHttpServletRequest();
        return action;
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "null"})
    void shouldWriteExactUtf8Bytes_whenExportContainsNonAsciiWithoutASlice(String metricLabel) throws Exception {
        String csv = "Name,Address\nZoë,東京\n";
        var response = new MockHttpServletResponse();
        action(csv).export(request, response, user, 4174, metricLabel);
        assertThat(response.getContentAsByteArray()).isEqualTo(csv.getBytes(StandardCharsets.UTF_8));
        assertThat(response.getContentLength()).isEqualTo(csv.getBytes(StandardCharsets.UTF_8).length);
        assertThat(response.getCharacterEncoding()).isEqualTo("UTF-8");
        assertThat(response.getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
    }

    @Test
    void shouldSendTheReportLimitNotice_whenTheExportQueryIsStoppedByALimit() throws Exception {
        var response = new MockHttpServletResponse();
        var action = action(null);
        DashboardManager dashboard = SpringUtils.getBean(DashboardManager.class);
        when(dashboard.exportDrilldownQueryResultsToCSV(user, null, 4174)).thenThrow(new RuntimeException(
                "Dashboard query exceeded its time limit",
                new ConfiguredReportQuery.LimitExceededException(ConfiguredReportQuery.Limit.TIME, 30)));

        // Nothing has been written, so the container's error page can name the limit.
        action.export(request, response, user, 4174, null);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
        assertThat(response.getContentAsByteArray()).isEmpty();
        assertThat(response.getHeader("Content-Disposition")).isNull();
        assertThat(request.getAttribute(ReportLimitNotice.KEY_ATTRIBUTE))
                .isEqualTo(ConfiguredReportQuery.Limit.TIME.messageKey());
        assertThat(request.getAttribute(ReportLimitNotice.VALUE_ATTRIBUTE)).isEqualTo(30);
        assertThat(request.getAttribute(ReportLimitNotice.SETTING_ATTRIBUTE))
                .isEqualTo("configured_report.timeout_seconds");
    }

    @Test
    void shouldPropagateOtherExportFailures_toTheErrorMapping() throws Exception {
        var response = new MockHttpServletResponse();
        var action = action(null);
        DashboardManager dashboard = SpringUtils.getBean(DashboardManager.class);
        when(dashboard.exportDrilldownQueryResultsToCSV(user, null, 4174)).thenThrow(new IllegalStateException("FAKE-broken"));

        assertThatThrownBy(() -> action.export(request, response, user, 4174, null)).isInstanceOf(IllegalStateException.class);
        assertThat(request.getAttribute(ReportLimitNotice.KEY_ATTRIBUTE)).isNull();
    }

    @Test
    void shouldPropagateWriteFailure_whenOutputStreamIsUnavailable() throws Exception {
        var response = mock(HttpServletResponse.class);
        when(response.getOutputStream()).thenThrow(new IOException("write failed"));
        var action = action("Name\nZoë\n");
        assertThatThrownBy(() -> action.export(request, response, user, 4174, null)).isInstanceOf(IOException.class).hasMessage("write failed");
    }

    @Test
    void shouldPropagateWriteFailure_whenWritingCsvBytes() throws Exception {
        var response = mock(HttpServletResponse.class);
        var stream = mock(jakarta.servlet.ServletOutputStream.class);
        when(response.getOutputStream()).thenReturn(stream);
        doThrow(new IOException("write failed")).when(stream).write(any(byte[].class));
        String csv = "Name\nZoë\n";
        var action = action(csv);
        assertThatThrownBy(() -> action.export(request, response, user, 4174, null)).isInstanceOf(IOException.class).hasMessage("write failed");
        verify(stream).write(csv.getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void shouldRefuseToExport_withoutTheRightToWriteTicklers() {
        var action = action("Name\n");
        when(SpringUtils.getBean(SecurityInfoManager.class)
                .hasPrivilege(user, "_tickler", SecurityInfoManager.WRITE, null)).thenReturn(false);
        assertThatThrownBy(() -> action.export(request, new MockHttpServletResponse(), user, 4174, null))
                .isInstanceOf(SecurityException.class).hasMessage("missing required sec object (_tickler)");
        verifyNoInteractions(SpringUtils.getBean(DashboardManager.class));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "FAKE", "1.5"})
    void shouldAnswerWithBadRequest_whenTheIndicatorIsNoNumber(String indicator) throws Exception {
        action("Name\n");
        try (var pages = PageServletFixture.withRegisteredMocks(ExportResultsController.class)) {
            var form = pages.signedIn("POST", "/web/dashboard/display/ExportResults");
            LoggedInInfo.setLoggedInInfoIntoSession(form.getSession(), user);
            form.setParameter("indicatorId", indicator);
            assertThat(pages.send(form).getStatus()).isEqualTo(400);
        }
    }

    @Test
    void shouldReturnForbidden_whenManagerDeniesExport() throws Exception {
        var response = new MockHttpServletResponse();
        var action = action(null);
        assertThatThrownBy(() -> action.export(request, response, user, 4174, null))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        refused -> assertThat(refused.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN));
        assertThat(response.getContentAsByteArray()).isEmpty();
    }
}
