/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.report;

import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.report.data.ReportBusyNotice;
import io.github.carlos_emr.carlos.report.pageUtil.PrintLabDaySheetController;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.ReportCapacityException;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.server.ResponseStatusException;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@Tag("unit")
class PrintFixedDaySheetActionUnitTest extends CarlosUnitTestBase {
    @Test
    void shouldAuthorizeBeforeLoading_forTheFixedPdfRoute() throws Exception {
        exercise(false, false);
    }

    @Test
    void shouldReturnAnError_withoutASuccessfulDownloadWhenTheServiceFails() throws Exception {
        exercise(true, true);
    }

    @Test
    void shouldPreserveTheTemplateAllowlist_forAnAuthorizedReader() throws Exception {
        exercise(true, false);
    }

    @Test
    void shouldMapInvalidBundledDates_toAnExplicitBadRequest() throws Exception {
        var service = mock(FixedDaySheetReportService.class);
        doThrow(FixedDaySheetReportService.InvalidDateException.class).when(service).writePdf(any(), any(), any(), any());
        var request = new MockHttpServletRequest();
        var response = new MockHttpServletResponse();
        assertThatThrownBy(() -> print(service, request, response))
                .isInstanceOf(ResponseStatusException.class).hasMessageStartingWith("400");
        assertThat(response.getContentType()).isNull();
        assertThat(response.getContentAsByteArray()).isEmpty();
    }

    @Test
    void shouldSayTheServerIsBusy_whenEveryReportSessionIsInUse() throws Exception {
        var service = mock(FixedDaySheetReportService.class);
        doThrow(new ReportCapacityException()).when(service).writePdf(any(), any(), any(), any());
        var request = new MockHttpServletRequest();
        var response = new MockHttpServletResponse();
        try (var logs = LogCapture.forLogger(PrintLabDaySheetController.class)) {
            print(service, request, response);
            assertThat(logs.events()).isEmpty();
        }
        assertThat(response.getStatus()).isEqualTo(503);
        assertThat(response.getContentAsByteArray()).isEmpty();
        assertThat(request.getAttribute(ReportBusyNotice.ATTRIBUTE)).isEqualTo(true);
    }

    private static void print(FixedDaySheetReportService service, MockHttpServletRequest request,
            MockHttpServletResponse response) throws Exception {
        PageRequests.call(new PrintLabDaySheetController(service), "print", request, response);
    }

    private void exercise(boolean allowed, boolean fails) throws Exception {
        var security = mock(SecurityInfoManager.class);
        var service = mock(FixedDaySheetReportService.class);
        var request = new MockHttpServletRequest();
        var response = new MockHttpServletResponse();
        request.setParameter("input_date", "2025-01-01");
        request.setParameter("xmlStyle", "untrusted.xml");
        var login = mock(LoggedInInfo.class);
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), login);
        when(security.hasPrivilege(same(login), eq("_report"), eq("r"), isNull())).thenReturn(allowed);
        if (fails) doThrow(new java.io.IOException("synthetic export failure")).when(service).writePdf(any(), any(), any(), any());
        var action = new PrintLabDaySheetController(service);
        if (!allowed) {
            assertThatThrownBy(() -> DeclaredRights.check(action, "print", security, request)).isInstanceOf(SecurityException.class);
            verifyNoInteractions(service);
        } else {
            print(service, request, response);
            verify(service).writePdf(same(login), eq(response), eq("2025-01-01"), eq(FixedDaySheetReportService.Style.LAB));
            assertThat(response.getStatus()).isEqualTo(fails ? 500 : 200);
            if (fails) {
                assertThat(response.getContentAsByteArray()).isEmpty();
                assertThat(response.getContentType()).isNull();
            }
        }
    }
}
