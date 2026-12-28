/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;

import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import jakarta.servlet.http.HttpServletRequest;
import org.apache.struts2.ActionInvocation;
import org.apache.struts2.ActionProxy;
import org.apache.struts2.ServletActionContext;
import org.apache.struts2.config.entities.ActionConfig;
import org.apache.struts2.config.entities.ExceptionMappingConfig;
import org.apache.struts2.interceptor.ExceptionHolder;
import org.apache.struts2.util.ValueStack;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/**
 * The contract that replaced struts-default's silent exception mapping: every mapped failure is
 * logged once with an incident id, the same id reaches the result page, the status is real, and
 * request paths and payloads stay outside the log line.
 */
@DisplayName("CarlosExceptionMappingInterceptor")
@Tag("unit")
class CarlosExceptionMappingInterceptorUnitTest {

    private static final String QUERY_VALUE = "hin=9876543210";

    private MockedStatic<ServletActionContext> servletActionContextMock;
    private MockedStatic<LoggedInInfo> loggedInInfoMock;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private ActionInvocation invocation;
    private CarlosExceptionMappingInterceptor interceptor;

    @BeforeEach
    void setUp() {
        request = new MockHttpServletRequest("POST", "/carlos/encounter/RequestConsultation;jsessionid=abc");
        request.setQueryString(QUERY_VALUE);
        response = new MockHttpServletResponse();
        servletActionContextMock = mockStatic(ServletActionContext.class);
        servletActionContextMock.when(ServletActionContext::getRequest).thenReturn(request);
        servletActionContextMock.when(ServletActionContext::getResponse).thenReturn(response);

        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn("999998");
        loggedInInfoMock = mockStatic(LoggedInInfo.class);
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(loggedInInfo);

        ActionConfig config = new ActionConfig.Builder("encounter", "encounter/RequestConsultation", "Some2Action")
                .addExceptionMapping(new ExceptionMappingConfig.Builder("security", SecurityException.class.getName(), "securityError").build())
                .addExceptionMapping(new ExceptionMappingConfig.Builder("any", Exception.class.getName(), "error").build())
                .build();
        ActionProxy proxy = mock(ActionProxy.class);
        when(proxy.getConfig()).thenReturn(config);
        when(proxy.getActionName()).thenReturn("encounter/RequestConsultation");
        invocation = mock(ActionInvocation.class);
        when(invocation.getProxy()).thenReturn(proxy);

        interceptor = new CarlosExceptionMappingInterceptor();
    }

    @AfterEach
    void tearDown() {
        loggedInInfoMock.close();
        servletActionContextMock.close();
    }

    @Test
    @DisplayName("maps an unexpected exception to the error result with a 500, an incident id, and one ERROR line")
    void shouldMapToErrorResult_withIncidentIdAndStatus500() throws Exception {
        when(invocation.invoke()).thenThrow(new IllegalArgumentException("Identifier may not be null"));

        String result;
        List<String> messages;
        try (LogCapture logCapture = LogCapture.forLogger(CarlosExceptionMappingInterceptor.class)) {
            result = interceptor.intercept(invocation);
            messages = logCapture.messages();
        }

        assertThat(result).isEqualTo("error");
        assertThat(response.getStatus()).isEqualTo(500);
        assertThat(request.getAttribute("exception")).isNull();
        Object incidentId = request.getAttribute(CarlosExceptionMappingInterceptor.INCIDENT_ID_ATTRIBUTE);
        assertThat(incidentId).isInstanceOf(String.class);
        assertThat((String) incidentId).matches("[0-9a-f-]{36}");
        assertThat(messages).hasSize(1);
        assertThat(messages.get(0))
                .contains((String) incidentId)
                .contains("IllegalArgumentException")
                .contains("Some2Action")
                .contains("POST")
                .doesNotContain("/carlos/encounter/RequestConsultation")
                .contains("provider=999998");
    }

    @Test
    @DisplayName("keeps the query string, the session id and the exception message out of the log line")
    void shouldKeepRequestDetail_outOfLogLine() throws Exception {
        request.setRequestURI("/carlos/PRIVATE_patient_report.pdf;jsessionid=abc");
        when(invocation.invoke()).thenThrow(new IllegalStateException("value was " + QUERY_VALUE));

        List<String> messages;
        try (LogCapture logCapture = LogCapture.forLogger(CarlosExceptionMappingInterceptor.class)) {
            interceptor.intercept(invocation);
            messages = logCapture.messages();
        }

        assertThat(messages).hasSize(1);
        assertThat(messages.get(0))
                .doesNotContain(QUERY_VALUE)
                .doesNotContain("jsessionid")
                .doesNotContain("value was", "PRIVATE_patient_report", ".pdf");
    }

    @Test
    @DisplayName("keeps messages out of the entire rendered diagnostic including causes and suppressed failures")
    void shouldWithholdClinicalMessages_fromRenderedExceptionDiagnostic() throws Exception {
        IllegalArgumentException cause = new IllegalArgumentException("FAKE-Patient cause");
        IllegalStateException failure = new IllegalStateException("FAKE-Patient top", cause);
        failure.addSuppressed(new java.io.IOException("FAKE-Patient suppressed"));
        cause.initCause(failure); // Legal cyclic cause graphs must not loop during logging.
        when(invocation.invoke()).thenThrow(failure);

        try (LogCapture capture = LogCapture.forLogger(CarlosExceptionMappingInterceptor.class)) {
            assertThat(interceptor.intercept(invocation)).isEqualTo("error");
            assertThat(capture.events()).hasSize(1);
            var event = capture.events().get(0);
            String rendered = org.apache.logging.log4j.core.layout.PatternLayout.newBuilder()
                    .withPattern("%m%n%throwable").build().toSerializable(event);
            assertThat(rendered).doesNotContain("FAKE-Patient", QUERY_VALUE, "jsessionid")
                    .contains("IllegalStateException", "IllegalArgumentException", "IOException",
                            "CarlosExceptionMappingInterceptorUnitTest", "incident");
            assertThat(event.getThrown()).isNull();
        }
        assertThat(response.getStatus()).isEqualTo(500);
        assertThat(request.getAttribute("exception")).isNull();
        assertThat(failure.getCause()).isSameAs(cause);
        assertThat(cause.getCause()).isSameAs(failure);
        assertThat(failure.getMessage()).isEqualTo("FAKE-Patient top");
    }

    @Test
    @DisplayName("maps a SecurityException to the security result with a 403 and a WARN line naming the security object")
    void shouldMapSecurityException_toSecurityErrorWith403() throws Exception {
        when(invocation.invoke()).thenThrow(new SecurityException("missing required sec object (_con)"));

        String result;
        List<String> messages;
        try (LogCapture logCapture = LogCapture.forLogger(CarlosExceptionMappingInterceptor.class)) {
            result = interceptor.intercept(invocation);
            messages = logCapture.messages();
        }

        assertThat(result).isEqualTo("securityError");
        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(request.getAttribute("exception")).isNull();
        assertThat(request.getAttribute(CarlosExceptionMappingInterceptor.INCIDENT_ID_ATTRIBUTE)).isNotNull();
        assertThat(messages).hasSize(1);
        assertThat(messages.get(0))
                .startsWith("Authorization refused")
                .contains("missing required sec object (_con)")
                .contains("provider=999998");
    }

    /**
     * struts-admin.xml maps Spring Security's AccessDeniedException to securityError as well; the
     * refusal classification must follow that configured mapping, not the exception type alone.
     */
    @Test
    @DisplayName("treats any exception the package maps to securityError as a refusal")
    void shouldTreatMappedSecurityResult_asRefusal() throws Exception {
        ActionConfig config = new ActionConfig.Builder("admin", "admin/x", "Some2Action")
                .addExceptionMapping(new ExceptionMappingConfig.Builder("denied", IllegalStateException.class.getName(), "securityError").build())
                .addExceptionMapping(new ExceptionMappingConfig.Builder("any", Exception.class.getName(), "error").build())
                .build();
        ActionProxy proxy = mock(ActionProxy.class);
        when(proxy.getConfig()).thenReturn(config);
        when(proxy.getActionName()).thenReturn("admin/x");
        when(invocation.getProxy()).thenReturn(proxy);
        when(invocation.invoke()).thenThrow(new IllegalStateException("Access is denied"));

        String result;
        List<String> messages;
        try (LogCapture logCapture = LogCapture.forLogger(CarlosExceptionMappingInterceptor.class)) {
            result = interceptor.intercept(invocation);
            messages = logCapture.messages();
        }

        assertThat(result).isEqualTo("securityError");
        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(request.getAttribute("exception")).isNull();
        assertThat(messages).hasSize(1);
        assertThat(messages.get(0))
                .startsWith("Authorization refused")
                .doesNotContain("Access is denied")
                .contains("refusal message withheld");
    }

    /** Both Struts publication paths must receive a safe copy while preserving the typed result. */
    @Test
    @DisplayName("preserves a typed result and status while withholding original diagnostics from both publication paths")
    void shouldPreserveTypedMapping_forPackageHandledException() throws Exception {
        ActionConfig config = new ActionConfig.Builder("billing", "billing/CreateBill", "Some2Action")
                .addExceptionMapping(new ExceptionMappingConfig.Builder("validation", io.github.carlos_emr.carlos.billings.ca.on.validator.BillingValidationException.class.getName(), "billingValidationError").build())
                .addExceptionMapping(new ExceptionMappingConfig.Builder("any", Exception.class.getName(), "error").build())
                .build();
        ActionProxy proxy = mock(ActionProxy.class);
        when(proxy.getConfig()).thenReturn(config);
        when(proxy.getActionName()).thenReturn("billing/CreateBill");
        ValueStack stack = mock(ValueStack.class);
        when(invocation.getProxy()).thenReturn(proxy);
        when(invocation.getStack()).thenReturn(stack);
        var failure = new io.github.carlos_emr.carlos.billings.ca.on.validator.BillingValidationException(
                "Cannot create batch bill: demographicNo=PRIVATE_PATIENT",
                new IllegalStateException("PRIVATE_CAUSE"));
        failure.addSuppressed(new IllegalArgumentException("PRIVATE_SUPPRESSED"));
        when(invocation.invoke()).thenThrow(failure);

        String result;
        List<String> messages;
        try (LogCapture logCapture = LogCapture.forLogger(CarlosExceptionMappingInterceptor.class)) {
            result = interceptor.intercept(invocation);
            messages = logCapture.messages();
        }

        assertThat(result).isEqualTo("billingValidationError");
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(request.getAttribute(CarlosExceptionMappingInterceptor.INCIDENT_ID_ATTRIBUTE)).isNotNull();
        var holder = org.mockito.ArgumentCaptor.forClass(ExceptionHolder.class);
        verify(stack).push(holder.capture());
        Throwable visible = (Throwable) request.getAttribute("exception");
        assertThat(visible).isNotSameAs(failure).isSameAs(holder.getValue().getException());
        assertThat(visible.getMessage()).isEqualTo(
                "Billing information could not be validated. Reload the chart and review the selected records, form values and existing entries before retrying.");
        assertThat(visible.getCause()).isNull();
        assertThat(visible.getSuppressed()).isEmpty();
        assertThat(visible.getStackTrace()).isEmpty();
        assertThat(messages).hasSize(1);
        assertThat(messages.get(0))
                .startsWith("Handled")
                .contains("BillingValidationException")
                .contains("Some2Action")
                .doesNotContain("billing/CreateBill")
                .doesNotContain("PRIVATE_");
    }

    /**
     * Not every SecurityException carries the canonical static text: document and fax sites build
     * theirs from a filename or a resource name, which can carry a patient's name. The WARN line
     * must never repeat such a message.
     */
    @Test
    @DisplayName("withholds a refusal message that is not the canonical security-object form")
    void shouldWithholdRefusalMessage_whenNotCanonicalSecurityObjectForm() throws Exception {
        when(invocation.invoke()).thenThrow(new SecurityException("Invalid filename: FAKE-Patient-lab-report.pdf"));

        List<String> messages;
        try (LogCapture logCapture = LogCapture.forLogger(CarlosExceptionMappingInterceptor.class)) {
            interceptor.intercept(invocation);
            messages = logCapture.messages();
        }

        assertThat(messages).hasSize(1);
        assertThat(messages.get(0))
                .startsWith("Authorization refused")
                .doesNotContain("FAKE-Patient")
                .doesNotContain("Invalid filename")
                .contains("refusal message withheld");
    }

    @Test
    @DisplayName("leaves a committed response's status alone but still records the incident")
    void shouldNotTouchStatus_whenResponseIsCommitted() throws Exception {
        response.setStatus(200);
        response.setCommitted(true);
        when(invocation.invoke()).thenThrow(new IllegalStateException("after the first byte"));

        String result;
        try (LogCapture logCapture = LogCapture.forLogger(CarlosExceptionMappingInterceptor.class)) {
            result = interceptor.intercept(invocation);
            assertThat(logCapture.messages()).hasSize(1);
        }

        assertThat(result).isEqualTo("error");
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(request.getAttribute(CarlosExceptionMappingInterceptor.INCIDENT_ID_ATTRIBUTE)).isNotNull();
    }

    @Test
    @DisplayName("answers a report refused by a busy server with 503 and its message, without an incident or a log line")
    void shouldAnswerServerBusy_whenNoReportSessionWasFree() throws Exception {
        when(invocation.invoke()).thenThrow(new IllegalStateException("Clinical report could not be completed",
                new io.github.carlos_emr.carlos.utility.ReportCapacityException(4, 20)));

        String result;
        try (LogCapture logCapture = LogCapture.forLogger(CarlosExceptionMappingInterceptor.class)) {
            result = interceptor.intercept(invocation);
            // The report queue has logged the refusal once, with its numbers.
            assertThat(logCapture.events()).isEmpty();
        }

        assertThat(result).isEqualTo("error");
        assertThat(response.getStatus()).isEqualTo(503);
        assertThat(request.getAttribute("carlosReportLimitKey")).isEqualTo("report.busy");
        assertThat(request.getAttribute(CarlosExceptionMappingInterceptor.INCIDENT_ID_ATTRIBUTE)).isNull();
        assertThat(request.getAttribute("exception")).isNull();
    }

    @Test
    @DisplayName("keeps a permission refusal a 403 whatever caused it")
    void shouldKeepPermissionRefusal_whenItsCauseIsABusyServer() throws Exception {
        when(invocation.invoke()).thenThrow(new SecurityException("missing required sec object (_report)",
                new io.github.carlos_emr.carlos.utility.ReportCapacityException(4, 20)));

        try (LogCapture logCapture = LogCapture.forLogger(CarlosExceptionMappingInterceptor.class)) {
            assertThat(interceptor.intercept(invocation)).isEqualTo("securityError");
            assertThat(logCapture.messages()).singleElement().asString().startsWith("Authorization refused");
        }
        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(request.getAttribute("carlosReportLimitKey")).isNull();
    }

    @Test
    @DisplayName("names the limit on the error page when a report limit caused an unexpected failure")
    void shouldNameTheLimit_whenAReportLimitCausedTheFailure() throws Exception {
        when(invocation.invoke()).thenThrow(new IllegalStateException("Form report columns could not be read",
                new io.github.carlos_emr.carlos.report.data.ConfiguredReportQuery.LimitExceededException(
                        io.github.carlos_emr.carlos.report.data.ConfiguredReportQuery.Limit.TIME, 30)));

        try (LogCapture logCapture = LogCapture.forLogger(CarlosExceptionMappingInterceptor.class)) {
            assertThat(interceptor.intercept(invocation)).isEqualTo("error");
            assertThat(logCapture.messages()).hasSize(1);
        }
        assertThat(response.getStatus()).isEqualTo(500);
        assertThat(request.getAttribute("carlosReportLimitKey")).isEqualTo("report.configured.limitTime");
        assertThat(request.getAttribute("carlosReportLimitValue")).isEqualTo(30);
        assertThat(request.getAttribute(CarlosExceptionMappingInterceptor.INCIDENT_ID_ATTRIBUTE)).isNotNull();
    }

    @Test
    @DisplayName("leaves a committed response's status alone when the server was busy")
    void shouldNotTouchCommittedStatus_whenServerIsBusy() throws Exception {
        response.setStatus(200);
        response.setCommitted(true);
        when(invocation.invoke()).thenThrow(new IllegalStateException("late",
                new io.github.carlos_emr.carlos.utility.ReportCapacityException(4, 20)));

        assertThat(interceptor.intercept(invocation)).isEqualTo("error");
        assertThat(response.getStatus()).isEqualTo(200);
    }

    @Test
    @DisplayName("rethrows an exception no mapping covers, unchanged and unlogged here")
    void shouldRethrow_whenNoMappingMatches() throws Exception {
        ActionConfig unmapped = new ActionConfig.Builder("encounter", "x", "Some2Action").build();
        ActionProxy proxy = mock(ActionProxy.class);
        when(proxy.getConfig()).thenReturn(unmapped);
        when(proxy.getActionName()).thenReturn("x");
        when(invocation.getProxy()).thenReturn(proxy);
        IllegalStateException failure = new IllegalStateException("unmapped");
        when(invocation.invoke()).thenThrow(failure);

        try (LogCapture logCapture = LogCapture.forLogger(CarlosExceptionMappingInterceptor.class)) {
            assertThatThrownBy(() -> interceptor.intercept(invocation)).isSameAs(failure);
            assertThat(logCapture.messages()).isEmpty();
        }
        assertThat(request.getAttribute(CarlosExceptionMappingInterceptor.INCIDENT_ID_ATTRIBUTE)).isNull();
        assertThat(response.getStatus()).isEqualTo(200);
    }
}
