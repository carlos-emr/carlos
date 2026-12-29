/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.report;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.report.data.ReportBusyNotice;
import io.github.carlos_emr.carlos.report.pageUtil.PrintLabDaySheetController;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.ReportCapacityException;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockServletContext;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@Tag("unit")
class PrintFixedDaySheetActionUnitTest extends CarlosUnitTestBase {
    @Test
    void shouldConstructAnInjectedAction_asTheApplicationDoes() throws Exception {
        var security = mock(SecurityInfoManager.class);
        var service = mock(FixedDaySheetReportService.class);
        try (var application = new org.springframework.context.annotation.AnnotationConfigApplicationContext();
             var servlet = mockStatic(CurrentRequest.class)) {
            servlet.when(CurrentRequest::getRequest).thenReturn(new MockHttpServletRequest());
            servlet.when(CurrentRequest::getResponse).thenReturn(new MockHttpServletResponse());
            application.registerBean(SecurityInfoManager.class, () -> security);
            application.registerBean(FixedDaySheetReportService.class, () -> service);
            application.refresh();
            var pages = PageServletFixture.createContext(new MockServletContext(), application, List.of(PrintLabDaySheetController.class));
            var action = pages.getBean(PrintLabDaySheetController.class);
            assertThat(action).isNotSameAs(pages.getBean(PrintLabDaySheetController.class));
            assertThat(org.springframework.test.util.ReflectionTestUtils.getField(action, "reportService")).isSameAs(service);
            assertThat(org.springframework.test.util.ReflectionTestUtils.getField(action, "securityInfoManager")).isSameAs(security);
        }
    }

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
        var security = mock(SecurityInfoManager.class);
        var service = mock(FixedDaySheetReportService.class);
        when(security.hasPrivilege(any(), eq("_report"), eq("r"), isNull())).thenReturn(true);
        doThrow(FixedDaySheetReportService.InvalidDateException.class).when(service).writePdf(any(), any(), any(), any());
        var request = new MockHttpServletRequest();
        var response = new MockHttpServletResponse();
        try (var servlet = mockStatic(CurrentRequest.class)) {
            servlet.when(CurrentRequest::getRequest).thenReturn(request);
            servlet.when(CurrentRequest::getResponse).thenReturn(response);
            assertThat(new PrintLabDaySheetController(security, service).execute()).isEqualTo("none");
            assertThat(response.getStatus()).isEqualTo(400);
            assertThat(response.getContentType()).isNull();
            assertThat(response.getContentAsByteArray()).isEmpty();
        }
    }

    @Test
    void shouldSayTheServerIsBusy_whenEveryReportSessionIsInUse() throws Exception {
        var security = mock(SecurityInfoManager.class);
        var service = mock(FixedDaySheetReportService.class);
        when(security.hasPrivilege(any(), eq("_report"), eq("r"), isNull())).thenReturn(true);
        doThrow(new ReportCapacityException()).when(service).writePdf(any(), any(), any(), any());
        var request = new MockHttpServletRequest();
        var response = new MockHttpServletResponse();
        try (var servlet = mockStatic(CurrentRequest.class);
             var logs = LogCapture.forLogger(PrintLabDaySheetController.class)) {
            servlet.when(CurrentRequest::getRequest).thenReturn(request);
            servlet.when(CurrentRequest::getResponse).thenReturn(response);
            assertThat(new PrintLabDaySheetController(security, service).execute()).isEqualTo("none");
            assertThat(logs.events()).isEmpty();
        }
        assertThat(response.getStatus()).isEqualTo(503);
        assertThat(response.getContentAsByteArray()).isEmpty();
        assertThat(request.getAttribute(ReportBusyNotice.ATTRIBUTE)).isEqualTo(true);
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
        try (var context = mockStatic(CurrentRequest.class)) {
            context.when(CurrentRequest::getRequest).thenReturn(request);
            context.when(CurrentRequest::getResponse).thenReturn(response);
            var action = new PrintLabDaySheetController(security, service);
            if (!allowed) {
                assertThatThrownBy(action::execute).isInstanceOf(SecurityException.class);
                verifyNoInteractions(service);
            } else {
                assertThat(action.execute()).isEqualTo("none");
                verify(service).writePdf(same(login), eq(response), eq("2025-01-01"), eq(FixedDaySheetReportService.Style.LAB));
                assertThat(response.getStatus()).isEqualTo(fails ? 500 : 200);
                if (fails) {
                    assertThat(response.getContentAsByteArray()).isEmpty();
                    assertThat(response.getContentType()).isNull();
                }
            }
        }
    }
}
