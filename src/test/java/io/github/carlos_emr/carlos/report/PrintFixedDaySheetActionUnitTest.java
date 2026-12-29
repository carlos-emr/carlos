/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.report;

import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.report.pageUtil.printLabDaySheet2Action;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@Tag("unit")
class PrintFixedDaySheetActionUnitTest extends CarlosUnitTestBase {
    @Test
    void shouldConstructAnInjectedAction_throughTheConfiguredStrutsSpringFactory() throws Exception {
        var security = mock(SecurityInfoManager.class);
        var service = mock(FixedDaySheetReportService.class);
        try (var application = new org.springframework.context.annotation.AnnotationConfigApplicationContext();
             var servlet = mockStatic(ServletActionContext.class)) {
            servlet.when(ServletActionContext::getRequest).thenReturn(new MockHttpServletRequest());
            servlet.when(ServletActionContext::getResponse).thenReturn(new MockHttpServletResponse());
            application.registerBean(SecurityInfoManager.class, () -> security);
            application.registerBean(FixedDaySheetReportService.class, () -> service);
            application.refresh();
            var factory = new org.apache.struts2.spring.StrutsSpringObjectFactory();
            factory.setApplicationContext(application);
            var action = (printLabDaySheet2Action) factory.buildBean(printLabDaySheet2Action.class, java.util.Map.of());
            assertThat(action).isNotNull();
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
        try (var servlet = mockStatic(ServletActionContext.class)) {
            servlet.when(ServletActionContext::getRequest).thenReturn(request);
            servlet.when(ServletActionContext::getResponse).thenReturn(response);
            assertThat(new printLabDaySheet2Action(security, service).execute()).isEqualTo("none");
            assertThat(response.getStatus()).isEqualTo(400);
            // Sent as an error, so the container shows the error page instead of an empty window.
            assertThat(response.isCommitted()).isTrue();
            assertThat(response.getContentType()).isNull();
            assertThat(response.getContentAsByteArray()).isEmpty();
        }
    }

    @Test
    void shouldPrintTheChosenSheet_whenThePageNamesAKnownStyle() throws Exception {
        var security = mock(SecurityInfoManager.class);
        var service = mock(FixedDaySheetReportService.class);
        when(security.hasPrivilege(any(), eq("_report"), eq("r"), isNull())).thenReturn(true);
        var request = new MockHttpServletRequest();
        var response = new MockHttpServletResponse();
        request.setParameter("xmlStyle", "billDaySheet.xml");
        try (var servlet = mockStatic(ServletActionContext.class)) {
            servlet.when(ServletActionContext::getRequest).thenReturn(request);
            servlet.when(ServletActionContext::getResponse).thenReturn(response);
            assertThat(new printLabDaySheet2Action(security, service).execute()).isEqualTo("none");
        }
        verify(service).writePdf(any(), eq(response), isNull(), eq(FixedDaySheetReportService.Style.BILLING));
    }

    @Test
    void shouldLeaveTheDownloadAlone_whenItBreaksOffAfterBytesWereSent() throws Exception {
        var security = mock(SecurityInfoManager.class);
        var service = mock(FixedDaySheetReportService.class);
        when(security.hasPrivilege(any(), eq("_report"), eq("r"), isNull())).thenReturn(true);
        var response = new MockHttpServletResponse();
        doAnswer(call -> {
            response.getOutputStream().write("%PDF-1.7".getBytes(java.nio.charset.StandardCharsets.US_ASCII));
            response.flushBuffer();
            throw new java.io.IOException("synthetic lost connection");
        }).when(service).writePdf(any(), any(), any(), any());
        try (var servlet = mockStatic(ServletActionContext.class)) {
            servlet.when(ServletActionContext::getRequest).thenReturn(new MockHttpServletRequest());
            servlet.when(ServletActionContext::getResponse).thenReturn(response);
            assertThat(new printLabDaySheet2Action(security, service).execute()).isEqualTo("none");
        }
        // Too late for an error page: it would end up inside the PDF.
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getErrorMessage()).isNull();
        assertThat(response.getContentAsString()).isEqualTo("%PDF-1.7");
    }

    @Test
    void shouldAnswerServerBusyWithoutLogging_whenNoReportSessionWasFree() throws Exception {
        var security = mock(SecurityInfoManager.class);
        var service = mock(FixedDaySheetReportService.class);
        when(security.hasPrivilege(any(), eq("_report"), eq("r"), isNull())).thenReturn(true);
        doThrow(new net.sf.jasperreports.engine.JRException("Could not fill",
                new io.github.carlos_emr.carlos.utility.ReportCapacityException(4, 20))).when(service).writePdf(any(), any(), any(), any());
        var request = new MockHttpServletRequest();
        var response = new MockHttpServletResponse();
        try (var servlet = mockStatic(ServletActionContext.class);
             var log = io.github.carlos_emr.carlos.test.logging.LogCapture.forLogger(printLabDaySheet2Action.class)) {
            servlet.when(ServletActionContext::getRequest).thenReturn(request);
            servlet.when(ServletActionContext::getResponse).thenReturn(response);
            assertThat(new printLabDaySheet2Action(security, service).execute()).isEqualTo("none");
            assertThat(log.events()).noneMatch(event -> event.getLevel().isMoreSpecificThan(org.apache.logging.log4j.Level.WARN));
        }
        assertThat(response.getStatus()).isEqualTo(503);
        assertThat(response.getContentAsByteArray()).isEmpty();
        assertThat(request.getAttribute("carlosReportLimitKey")).isEqualTo("report.busy");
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
        try (var context = mockStatic(ServletActionContext.class)) {
            context.when(ServletActionContext::getRequest).thenReturn(request);
            context.when(ServletActionContext::getResponse).thenReturn(response);
            var action = new printLabDaySheet2Action(security, service);
            if (!allowed) {
                assertThatThrownBy(action::execute).isInstanceOf(SecurityException.class);
                verifyNoInteractions(service);
            } else {
                assertThat(action.execute()).isEqualTo("none");
                verify(service).writePdf(same(login), eq(response), eq("2025-01-01"), eq(FixedDaySheetReportService.Style.LAB));
                assertThat(response.getStatus()).isEqualTo(fails ? 500 : 200);
                if (fails) {
                    assertThat(response.isCommitted()).isTrue();
                    assertThat(response.getContentAsByteArray()).isEmpty();
                    assertThat(response.getContentType()).isNull();
                }
            }
        }
    }
}
