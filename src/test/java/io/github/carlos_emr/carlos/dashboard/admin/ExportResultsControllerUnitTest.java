/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.dashboard.admin;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import jakarta.servlet.http.HttpServletResponse;
import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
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
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

class ExportResultsControllerUnitTest extends CarlosUnitTestBase {
    private ExportResultsController action(String csv, HttpServletResponse response) {
        var security = mock(SecurityInfoManager.class);
        var dashboard = mock(DashboardManager.class);
        var user = mock(LoggedInInfo.class);
        registerMock(SecurityInfoManager.class, security);
        registerMock(DashboardManager.class, dashboard);
        when(security.hasPrivilege(user, "_tickler", SecurityInfoManager.WRITE, null)).thenReturn(true);
        when(security.hasPrivilege(user, "_demographic", SecurityInfoManager.READ, null)).thenReturn(true);
        when(dashboard.exportDrilldownQueryResultsToCSV(user, 4174)).thenReturn(csv);
        ExportResultsController action;
        try (var servlet = mockStatic(CurrentRequest.class)) {
            action = newController(ExportResultsController.class);
        }
        var request = new MockHttpServletRequest();
        action.request = request;
        action.response = response;
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), user);
        request.setParameter("indicatorId", "4174");
        return action;
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "null"})
    void shouldWriteExactUtf8Bytes_whenExportContainsNonAsciiWithoutASlice(String metricLabel) throws Exception {
        String csv = "Name,Address\nZoë,東京\n";
        var response = new MockHttpServletResponse();
        var action = action(csv, response);
        if (metricLabel != null) {
            ((MockHttpServletRequest) action.request).setParameter("sharedMetricLabel", metricLabel);
        }
        assertThat(action.execute()).isEqualTo("none");
        assertThat(response.getContentAsByteArray()).isEqualTo(csv.getBytes(StandardCharsets.UTF_8));
        assertThat(response.getContentLength()).isEqualTo(csv.getBytes(StandardCharsets.UTF_8).length);
        assertThat(response.getCharacterEncoding()).isEqualTo("UTF-8");
        assertThat(response.getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
    }

    @Test
    void shouldSendTheReportLimitNotice_whenTheExportQueryIsStoppedByALimit() throws Exception {
        var response = new MockHttpServletResponse();
        var action = action(null, response);
        DashboardManager dashboard = SpringUtils.getBean(DashboardManager.class);
        LoggedInInfo user = LoggedInInfo.getLoggedInInfoFromSession((MockHttpServletRequest) action.request);
        when(dashboard.exportDrilldownQueryResultsToCSV(user, 4174)).thenThrow(new RuntimeException(
                "Dashboard query exceeded its time limit",
                new ConfiguredReportQuery.LimitExceededException(ConfiguredReportQuery.Limit.TIME, 30)));

        // Nothing has been written, so the container's error page can name the limit.
        assertThat(action.execute()).isEqualTo("none");
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
        assertThat(response.getContentAsByteArray()).isEmpty();
        assertThat(response.getHeader("Content-Disposition")).isNull();
        assertThat(action.request.getAttribute(ReportLimitNotice.KEY_ATTRIBUTE))
                .isEqualTo(ConfiguredReportQuery.Limit.TIME.messageKey());
        assertThat(action.request.getAttribute(ReportLimitNotice.VALUE_ATTRIBUTE)).isEqualTo(30);
        assertThat(action.request.getAttribute(ReportLimitNotice.SETTING_ATTRIBUTE))
                .isEqualTo("configured_report.timeout_seconds");
    }

    @Test
    void shouldPropagateOtherExportFailures_toTheErrorMapping() throws Exception {
        var response = new MockHttpServletResponse();
        var action = action(null, response);
        DashboardManager dashboard = SpringUtils.getBean(DashboardManager.class);
        LoggedInInfo user = LoggedInInfo.getLoggedInInfoFromSession((MockHttpServletRequest) action.request);
        when(dashboard.exportDrilldownQueryResultsToCSV(user, 4174)).thenThrow(new IllegalStateException("FAKE-broken"));

        assertThatThrownBy(action::execute).isInstanceOf(IllegalStateException.class);
        assertThat(action.request.getAttribute(ReportLimitNotice.KEY_ATTRIBUTE)).isNull();
    }

    @Test
    void shouldPropagateWriteFailure_whenOutputStreamIsUnavailable() throws Exception {
        var response = mock(HttpServletResponse.class);
        when(response.getOutputStream()).thenThrow(new IOException("write failed"));
        var action = action("Name\nZoë\n", response);
        assertThatThrownBy(action::execute).isInstanceOf(IOException.class).hasMessage("write failed");
    }

    @Test
    void shouldPropagateWriteFailure_whenWritingCsvBytes() throws Exception {
        var response = mock(HttpServletResponse.class);
        var stream = mock(jakarta.servlet.ServletOutputStream.class);
        when(response.getOutputStream()).thenReturn(stream);
        doThrow(new IOException("write failed")).when(stream).write(any(byte[].class));
        String csv = "Name\nZoë\n";
        var action = action(csv, response);
        assertThatThrownBy(action::execute).isInstanceOf(IOException.class).hasMessage("write failed");
        verify(stream).write(csv.getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void shouldReturnForbidden_whenManagerDeniesExport() throws Exception {
        var response = new MockHttpServletResponse();
        assertThat(action(null, response).execute()).isEqualTo("none");
        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(response.getContentAsByteArray()).isEmpty();
    }
}
