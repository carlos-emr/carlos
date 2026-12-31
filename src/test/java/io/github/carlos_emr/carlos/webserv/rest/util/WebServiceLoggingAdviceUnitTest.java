/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: GPL-3.0-or-later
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
package io.github.carlos_emr.carlos.webserv.rest.util;

import java.lang.reflect.Method;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;

import org.apache.catalina.util.ParameterMap;
import org.apache.logging.log4j.Level;
import org.aopalliance.intercept.MethodInvocation;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import io.github.carlos_emr.carlos.commn.model.OscarLog;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.XmlUtils;
import io.github.carlos_emr.carlos.webserv.rest.AllergyService;
import io.github.carlos_emr.carlos.webserv.rest.ConsultationWebService;
import io.github.carlos_emr.carlos.webserv.rest.DemographicService;
import io.github.carlos_emr.carlos.webserv.rest.PatientDetailStatusService;
import io.github.carlos_emr.carlos.webserv.rest.PersonaService;
import io.github.carlos_emr.carlos.webserv.rest.RestRequestContext;
import io.github.carlos_emr.carlos.webserv.rest.to.RestResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link WebServiceLoggingAdvice}.
 *
 * <p>Pins the security-hardening contract for issue #2810: REST WebService access logging through
 * the application logger must stay at DEBUG (off in production by default) and must only carry the
 * {@code service.method} name — never the invocation argument values, which can hold PHI or
 * OAuth-derived context. The intentional, access-controlled OscarLog audit record is still
 * written for each invocation.</p>
 *
 * <p>Also pins how that record is kept apart from the resource's transaction: it is written in a
 * transaction of its own, the advice is ordered outside the transaction advisor that the production
 * Spring files declare, and writing it never changes the outcome of the audited call.
 * {@link WebServiceLoggingAdviceTransactionIntegrationTest} runs the resulting proxy.</p>
 */
@Tag("unit")
@Tag("fast")
class WebServiceLoggingAdviceUnitTest {

    /** Stand-in declaring type so the logged description reads like a real REST service. */
    private interface PharmacyService {
        void getPharmacies();
    }

    private MethodInvocation mockInvocation() throws NoSuchMethodException {
        MethodInvocation invocation = mock(MethodInvocation.class);
        when(invocation.getMethod()).thenReturn(PharmacyService.class.getMethod("getPharmacies"));
        return invocation;
    }

    /** A call of a published service with the arguments its parameters were bound to. */
    private MethodInvocation serviceCall(Class<?> service, String methodName, Object... arguments) {
        Method method = Stream.of(service.getMethods())
                .filter(each -> each.getName().equals(methodName) && each.getParameterCount() == arguments.length)
                .findFirst().orElseThrow();
        MethodInvocation invocation = mock(MethodInvocation.class);
        when(invocation.getMethod()).thenReturn(method);
        when(invocation.getArguments()).thenReturn(arguments);
        return invocation;
    }

    private MethodInvocation allergiesOf(Integer demographicNo) {
        return serviceCall(AllergyService.class, "getCurrentAllergies", demographicNo);
    }

    private MockedStatic<RestRequestContext> stubCurrentRequest() {
        return stubCurrentRequest(mock(HttpServletRequest.class));
    }

    private MockedStatic<RestRequestContext> stubCurrentRequest(HttpServletRequest request) {
        return stubCurrentRequest(request, "https://emr.example/ws/rest/PharmacyService");
    }

    private MockedStatic<RestRequestContext> stubCurrentRequest(HttpServletRequest request, String url) {
        when(request.getRemoteAddr()).thenReturn("127.0.0.1");
        when(request.getRequestURL()).thenReturn(new StringBuffer(url));
        // Parameter values may carry PHI; they belong only in the access-controlled audit store.
        when(request.getParameterMap()).thenReturn(parameters("demographicNo", "12345", "query", "FAKE SECRET"));

        var chain = mockStatic(RestRequestContext.class);
        chain.when(RestRequestContext::current).thenReturn(request);
        return chain;
    }

    /**
     * The parameters as the container hands them over. Tomcat's map does not print its content, which a JDK map
     * in its place would hide.
     */
    private static Map<String, String[]> parameters(String... namesAndValues) {
        ParameterMap<String, String[]> parameters = new ParameterMap<>();
        for (int i = 0; i < namesAndValues.length; i += 2) {
            parameters.put(namesAndValues[i], new String[] {namesAndValues[i + 1]});
        }
        parameters.setLocked(true);
        return parameters;
    }

    @Test
    void shouldAuditSuccessfulCallEvenWhenTomcatCannotDecodeItsQuery() throws Throwable {
        MethodInvocation invocation = mockInvocation();
        var ok = org.springframework.http.ResponseEntity.ok("ok");
        when(invocation.proceed()).thenReturn(ok);
        HttpServletRequest request = mock(HttpServletRequest.class);
        try (MockedStatic<RestRequestContext> _ = stubCurrentRequest(request);
             MockedStatic<LogAction> logAction = mockStatic(LogAction.class)) {
            when(request.getParameterMap()).thenThrow(
                    new org.apache.tomcat.util.http.InvalidParameterException("FAKE%FF"));
            assertThat(new WebServiceLoggingAdvice().invoke(invocation)).isSameAs(ok);
            var captor = org.mockito.ArgumentCaptor.forClass(OscarLog.class);
            logAction.verify(() -> LogAction.addLogSynchronousInNewTransaction(captor.capture()));
            assertThat(String.valueOf(captor.getValue().getData())).doesNotContain("FAKE%FF");
        }
    }

    @Test
    @DisplayName("returns the proceed result and logs only the service.method name at DEBUG")
    void shouldReturnProceedResultAndLogMethodNameOnly_whenLoggingAtDebug() throws Throwable {
        MethodInvocation invocation = mockInvocation();
        Object expected = new Object();
        when(invocation.proceed()).thenReturn(expected);

        WebServiceLoggingAdvice advice = new WebServiceLoggingAdvice();

        try (LogCapture capture = LogCapture.forLogger(WebServiceLoggingAdvice.class);
             MockedStatic<RestRequestContext> _ = stubCurrentRequest();
             MockedStatic<LogAction> ignoredLog = mockStatic(LogAction.class)) {

            Object result = advice.invoke(invocation);

            assertThat(result).isSameAs(expected);
            verify(invocation).proceed();

            assertThat(capture.events())
                    .anySatisfy(event -> {
                        assertThat(event.getLevel()).isEqualTo(Level.DEBUG);
                        assertThat(event.getMessage().getFormattedMessage())
                                .isEqualTo("REST WS access: PharmacyService.getPharmacies");
                    })
                    .allSatisfy(event -> assertThat(event.getLevel()).isEqualTo(Level.DEBUG));

            // No leak of parameter/argument values or legacy verbose phrasing.
            assertThat(capture.messages())
                    .noneMatch(message -> message.contains("SECRET") || message.contains("12345"))
                    .noneMatch(message -> message.contains("Logging access for"));
        }
    }

    @Test
    @DisplayName("writes a non-failure OscarLog audit record for a successful call")
    void shouldWriteAuditRecord_whenCallSucceeds() throws Throwable {
        MethodInvocation invocation = mockInvocation();
        when(invocation.proceed()).thenReturn("ok");

        WebServiceLoggingAdvice advice = new WebServiceLoggingAdvice();

        try (MockedStatic<RestRequestContext> _ = stubCurrentRequest();
             MockedStatic<LogAction> logAction = mockStatic(LogAction.class)) {

            advice.invoke(invocation);

            ArgumentCaptor<OscarLog> captor = ArgumentCaptor.forClass(OscarLog.class);
            logAction.verify(() -> LogAction.addLogSynchronousInNewTransaction(captor.capture()));
            assertThat(captor.getValue().getAction()).isEqualTo("REST WS: PharmacyService.getPharmacies");
        }
    }

    @Test
    @DisplayName("rethrows the original throwable and still records a FAILURE audit record")
    void shouldRethrowAndRecordFailure_whenTargetThrows() throws Throwable {
        MethodInvocation invocation = mockInvocation();
        RuntimeException boom = new RuntimeException("boom");
        when(invocation.proceed()).thenThrow(boom);

        WebServiceLoggingAdvice advice = new WebServiceLoggingAdvice();

        try (LogCapture capture = LogCapture.forLogger(WebServiceLoggingAdvice.class);
             MockedStatic<RestRequestContext> _ = stubCurrentRequest();
             MockedStatic<LogAction> logAction = mockStatic(LogAction.class)) {

            assertThatThrownBy(() -> advice.invoke(invocation)).isSameAs(boom);

            ArgumentCaptor<OscarLog> captor = ArgumentCaptor.forClass(OscarLog.class);
            logAction.verify(() -> LogAction.addLogSynchronousInNewTransaction(captor.capture()));
            assertThat(captor.getValue().getAction()).isEqualTo("REST WS: FAILURE: PharmacyService.getPharmacies");

            // Failure detail is logged at DEBUG only and carries no argument values.
            assertThat(capture.events())
                    .anySatisfy(event -> {
                        assertThat(event.getLevel()).isEqualTo(Level.DEBUG);
                        assertThat(event.getMessage().getFormattedMessage()).isEqualTo("WS Failure");
                        assertThat(event.getThrown()).isSameAs(boom);
                    })
                    .allSatisfy(event -> assertThat(event.getLevel()).isEqualTo(Level.DEBUG));
            assertThat(capture.messages())
                    .noneMatch(message -> message.contains("SECRET") || message.contains("12345"));
        }
    }

    private static final String LOGGED_IN_INFO_KEY = new LoggedInInfo().getLoggedInInfoKey();

    private static LoggedInInfo callerWithProviderNo(String providerNo) {
        Provider provider = new Provider();
        provider.setProviderNo(providerNo);
        LoggedInInfo info = new LoggedInInfo();
        info.setLoggedInProvider(provider);
        return info;
    }

    private static HttpSession sessionWith(LoggedInInfo info) {
        HttpSession session = mock(HttpSession.class);
        when(session.getAttribute(LOGGED_IN_INFO_KEY)).thenReturn(info);
        return session;
    }

    /** Runs a successful call through the advice and returns the single audit record it wrote. */
    private OscarLog auditRecordForSuccessfulCall(HttpServletRequest request) throws Throwable {
        MethodInvocation invocation = mockInvocation();
        when(invocation.proceed()).thenReturn("ok");

        try (MockedStatic<RestRequestContext> _ = stubCurrentRequest(request);
             MockedStatic<LogAction> logAction = mockStatic(LogAction.class)) {

            assertThat(new WebServiceLoggingAdvice().invoke(invocation)).isEqualTo("ok");

            ArgumentCaptor<OscarLog> captor = ArgumentCaptor.forClass(OscarLog.class);
            logAction.verify(() -> LogAction.addLogSynchronousInNewTransaction(captor.capture()));
            return captor.getValue();
        }
    }

    /** Runs one call that returns, or throws, the given outcome and returns the single audit record it wrote. */
    private OscarLog auditRecord(MethodInvocation invocation, Map<String, String[]> parameters, Object outcome)
            throws Throwable {
        if (outcome instanceof Throwable failure) {
            when(invocation.proceed()).thenThrow(failure);
        } else {
            when(invocation.proceed()).thenReturn(outcome);
        }
        HttpServletRequest request = mock(HttpServletRequest.class);
        try (MockedStatic<RestRequestContext> _ = stubCurrentRequest(request);
             MockedStatic<LogAction> logAction = mockStatic(LogAction.class)) {
            when(request.getParameterMap()).thenReturn(parameters);
            try {
                new WebServiceLoggingAdvice().invoke(invocation);
            } catch (Throwable thrown) {
                assertThat(thrown).isSameAs(outcome);
            }
            ArgumentCaptor<OscarLog> captor = ArgumentCaptor.forClass(OscarLog.class);
            logAction.verify(() -> LogAction.addLogSynchronousInNewTransaction(captor.capture()));
            return captor.getValue();
        }
    }

    @Test
    @DisplayName("names the patient a successful call was made for in the data and in the patient column")
    void shouldRecordThePatient_whenTheServiceTookOne() throws Throwable {
        OscarLog byNumber = auditRecord(allergiesOf(880401), parameters("demographicNo", "880401"), "ok");
        assertThat(byNumber.getData()).isEqualTo("demographicNo=880401");
        assertThat(byNumber.getDemographicId()).isEqualTo(880401);

        OscarLog byIdentifier = auditRecord(
                serviceCall(ConsultationWebService.class, "getRequestAttachments", 0, 880401, false),
                parameters("requestId", "0", "demographicId", "880401"), "ok");
        assertThat(byIdentifier.getData()).isEqualTo("demographicId=880401 requestId=0");
        assertThat(byIdentifier.getDemographicId()).isEqualTo(880401);
    }

    @Test
    @DisplayName("leaves the patient column empty when the service has no use for the patient the caller added")
    void shouldLeaveThePatientColumnEmpty_whenTheServiceIgnoresTheParameter() throws Throwable {
        OscarLog entry = auditRecord(serviceCall(PersonaService.class, "getMyRights"),
                parameters("demographicNo", "1"), "ok");

        assertThat(entry.getData()).isEqualTo("demographicNo=1");
        assertThat(entry.getDemographicId()).isNull();
    }

    @Test
    @DisplayName("names the patient from @PathParam demographicNo/demoNo/demographicId, ignoring spurious query params")
    void shouldRecordThePatient_whenPassedAsPathParameter() throws Throwable {
        OscarLog summary = auditRecord(serviceCall(DemographicService.class, "getDemographicSummary", 880401),
                parameters("demographicNo", "1"), "ok");
        assertThat(summary.getDemographicId()).isEqualTo(880401);

        OscarLog forms = auditRecord(
                serviceCall(io.github.carlos_emr.carlos.webserv.rest.FormsService.class, "getFormOptions", "880401"),
                parameters(), "ok");
        assertThat(forms.getDemographicId()).isEqualTo(880401);

        OscarLog byDemoNo = auditRecord(serviceCall(PathParamProbeService.class, "readByDemoNo", "770123"),
                parameters(), "ok");
        assertThat(byDemoNo.getDemographicId()).isEqualTo(770123);

        OscarLog byDemographicId = auditRecord(serviceCall(PathParamProbeService.class, "readByDemographicId", 770456),
                parameters(), "ok");
        assertThat(byDemographicId.getDemographicId()).isEqualTo(770456);

        OscarLog nonPositive = auditRecord(serviceCall(PathParamProbeService.class, "readByDemoNo", "not-a-number"),
                parameters(), "ok");
        assertThat(nonPositive.getDemographicId()).isNull();
    }

    private interface PathParamProbeService {
        String readByDemoNo(@PathVariable("demoNo") String demoNo);

        String readByDemographicId(@PathVariable("demographicId") Integer demographicId);
    }

    @ParameterizedTest
    @MethodSource("callsThatOpenNoChart")
    @DisplayName("leaves the patient column empty for a call that opens no chart")
    void shouldLeaveThePatientColumnEmpty_whenNoChartIsOpened(Class<?> service, String method, Object[] arguments)
            throws Throwable {
        OscarLog entry = auditRecord(serviceCall(service, method, arguments), parameters("demographicNo", "880401"),
                "ok");

        assertThat(entry.getData()).isEqualTo("demographicNo=880401");
        assertThat(entry.getDemographicId()).isNull();
    }

    static Stream<Arguments> callsThatOpenNoChart() {
        return Stream.of(Arguments.of(PatientDetailStatusService.class, "getStatus", new Object[] {880401}),
                Arguments.of(PatientDetailStatusService.class, "isUniqueHC", new Object[] {"FAKE", 880401}),
                Arguments.of(PersonaService.class, "hasRight", new Object[] {"_demographic", "r", "880401"}));
    }

    /**
     * The recent-patient lists count every row of the patient column whose action is not 'no right', so a call that
     * was refused or failed names the patient in the data only.
     */
    @ParameterizedTest
    @MethodSource("failedOutcomes")
    @DisplayName("names the patient of a failed call in the data only")
    void shouldLeaveThePatientColumnEmpty_whenTheCallFailed(Object outcome) throws Throwable {
        OscarLog entry = auditRecord(allergiesOf(880401), parameters("demographicNo", "880401"), outcome);

        assertThat(entry.getData()).isEqualTo("demographicNo=880401");
        assertThat(entry.getDemographicId()).isNull();
    }

    static Stream<Object> failedOutcomes() {
        return Stream.of(new SecurityException("FAKE refusal"), ResponseEntity.status(403).build(),
                ResponseEntity.status(404).build(), ResponseEntity.internalServerError().build(),
                RestResponse.errorResponse("Access denied"));
    }

    @Test
    @DisplayName("counts a response object that reports no error as a successful call")
    void shouldRecordThePatient_whenTheResponseIsNoError() throws Throwable {
        for (Object outcome : List.of(ResponseEntity.ok("ok"), RestResponse.successResponse("ok"))) {
            assertThat(auditRecord(allergiesOf(880401), parameters("demographicNo", "880401"), outcome)
                    .getDemographicId()).isEqualTo(880401);
        }
    }

    @Test
    @DisplayName("stores identifiers only, never the other parameters or a value that is no identifier")
    void shouldLeaveOutEverythingElse_whenOtherParametersAreSent() throws Throwable {
        OscarLog entry = auditRecord(allergiesOf(null), parameters("query", "FAKE-Patient", "hin", "9876543225", "string", "FAKE",
                "demographicNo", "1\nURL=https://forged.example", "noteUUID", "3f0c-FAKE-uuid", "requestId", ""), "ok");

        assertThat(entry.getData()).isEqualTo("noteUUID=3f0c-FAKE-uuid");
        assertThat(entry.getDemographicId()).isNull();
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(ints = {0, -1})
    @DisplayName("leaves the patient column empty for a number that is no patient")
    void shouldLeaveThePatientColumnEmpty_whenTheNumberIsNoPatient(Integer number) throws Throwable {
        assertThat(auditRecord(allergiesOf(number), parameters("demographicNo", String.valueOf(number)), "ok")
                .getDemographicId()).isNull();
    }

    @Test
    @DisplayName("stores no data for a call without identifiers")
    void shouldStoreNoData_whenTheCallHasNoIdentifiers() throws Throwable {
        assertThat(auditRecord(allergiesOf(null), parameters("startIndex", "0"), "ok").getData()).isNull();
    }

    @Test
    @DisplayName("keeps an 80-character URL intact and preserves a longer URL in the audit data")
    void shouldPreserveFullUrl_whenAuditContentReachesColumnLimit() throws Throwable {
        String base = "https://emr.example/ws/services/";
        String prefix = base + "a".repeat(76 - base.length()) + "\uD83D\uDE00";
        for (String url : List.of(prefix + "123", prefix + "1234")) {
            MethodInvocation invocation = mockInvocation();
            try (MockedStatic<RestRequestContext> _ = stubCurrentRequest(mock(HttpServletRequest.class), url);
                 MockedStatic<LogAction> logAction = mockStatic(LogAction.class)) {
                new WebServiceLoggingAdvice().invoke(invocation);
                ArgumentCaptor<OscarLog> captor = ArgumentCaptor.forClass(OscarLog.class);
                logAction.verify(() -> LogAction.addLogSynchronousInNewTransaction(captor.capture()));
                OscarLog entry = captor.getValue();
                assertThat(entry.getData()).startsWith("demographicNo=12345");
                if (url.endsWith("123")) {
                    assertThat(entry.getContent()).isEqualTo(url);
                    assertThat(entry.getData()).doesNotContain("URL=");
                } else {
                    assertThat(entry.getContent()).isEqualTo(prefix + "...");
                    assertThat(entry.getData()).endsWith("\nURL=" + url);
                }
            }
        }
    }

    @Test
    @DisplayName("records the OAuth request principal as the audit author")
    void shouldRecordRequestPrincipal_whenOAuthCallerAuthenticated() throws Throwable {
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getAttribute(LOGGED_IN_INFO_KEY)).thenReturn(callerWithProviderNo("999998"));

        assertThat(auditRecordForSuccessfulCall(request).getProviderNo()).isEqualTo("999998");
    }

    @Test
    @DisplayName("records the session provider when the request carries no principal")
    void shouldRecordSessionProvider_whenNoRequestPrincipal() throws Throwable {
        HttpServletRequest request = mock(HttpServletRequest.class);
        HttpSession session = sessionWith(callerWithProviderNo("999998"));
        when(request.getSession(false)).thenReturn(session);

        assertThat(auditRecordForSuccessfulCall(request).getProviderNo()).isEqualTo("999998");
    }

    @Test
    @DisplayName("prefers the request principal over the session provider, like AbstractServiceImpl")
    void shouldPreferRequestPrincipal_overSession() throws Throwable {
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getAttribute(LOGGED_IN_INFO_KEY)).thenReturn(callerWithProviderNo("999998"));
        HttpSession session = sessionWith(callerWithProviderNo("999997"));
        when(request.getSession(false)).thenReturn(session);

        assertThat(auditRecordForSuccessfulCall(request).getProviderNo()).isEqualTo("999998");
    }

    @Test
    @DisplayName("keeps N/A without a caller and never creates a session to look for one")
    void shouldKeepNotApplicableWithoutSession_whenNoCaller() throws Throwable {
        HttpServletRequest request = mock(HttpServletRequest.class);

        assertThat(auditRecordForSuccessfulCall(request).getProviderNo()).isEqualTo("N/A");
        verify(request, never()).getSession();
        verify(request, never()).getSession(true);
    }

    @Test
    void shouldKeepNotApplicable_whenSessionHasNoPrincipal() throws Throwable {
        HttpServletRequest request = mock(HttpServletRequest.class);
        HttpSession session = mock(HttpSession.class);
        when(request.getSession(false)).thenReturn(session);

        assertThat(auditRecordForSuccessfulCall(request).getProviderNo()).isEqualTo("N/A");
    }

    @Test
    @DisplayName("records the authenticated provider on the FAILURE audit record too")
    void shouldRecordProvider_onFailureRecord() throws Throwable {
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getAttribute(LOGGED_IN_INFO_KEY)).thenReturn(callerWithProviderNo("999998"));
        MethodInvocation invocation = mockInvocation();
        RuntimeException boom = new RuntimeException("boom");
        when(invocation.proceed()).thenThrow(boom);

        try (MockedStatic<RestRequestContext> _ = stubCurrentRequest(request);
             MockedStatic<LogAction> logAction = mockStatic(LogAction.class)) {

            assertThatThrownBy(() -> new WebServiceLoggingAdvice().invoke(invocation)).isSameAs(boom);

            ArgumentCaptor<OscarLog> captor = ArgumentCaptor.forClass(OscarLog.class);
            logAction.verify(() -> LogAction.addLogSynchronousInNewTransaction(captor.capture()));
            assertThat(captor.getValue().getAction()).isEqualTo("REST WS: FAILURE: PharmacyService.getPharmacies");
            assertThat(captor.getValue().getProviderNo()).isEqualTo("999998");
        }
    }

    @Test
    @DisplayName("keeps N/A and the successful result when the session was invalidated")
    void shouldKeepNotApplicable_whenSessionInvalidated() throws Throwable {
        HttpServletRequest request = mock(HttpServletRequest.class);
        HttpSession session = mock(HttpSession.class);
        when(session.getAttribute(LOGGED_IN_INFO_KEY))
                .thenThrow(new IllegalStateException("getAttribute: Session already invalidated"));
        when(request.getSession(false)).thenReturn(session);

        // auditRecordForSuccessfulCall asserts the "ok" result and exactly one audit record.
        OscarLog auditRecord = auditRecordForSuccessfulCall(request);
        assertThat(auditRecord.getAction()).isEqualTo("REST WS: PharmacyService.getPharmacies");
        assertThat(auditRecord.getProviderNo()).isEqualTo("N/A");
    }

    @ParameterizedTest(name = "providerNo = [{0}]")
    @NullSource
    @ValueSource(strings = {"", "  "})
    @DisplayName("keeps N/A when the authenticated caller has no usable provider number")
    void shouldKeepNotApplicable_whenProviderNoBlank(String providerNo) throws Throwable {
        HttpServletRequest request = mock(HttpServletRequest.class);
        // WsUtils leaves the provider unset when the security record has no provider number.
        LoggedInInfo caller = providerNo == null ? new LoggedInInfo() : callerWithProviderNo(providerNo);
        when(request.getAttribute(LOGGED_IN_INFO_KEY)).thenReturn(caller);

        assertThat(auditRecordForSuccessfulCall(request).getProviderNo()).isEqualTo("N/A");
    }

    @Test
    @DisplayName("returns the result of a successful call although the audit record cannot be built")
    void shouldReturnResult_whenSuccessAuditRecordCannotBeBuilt() throws Throwable {
        MethodInvocation invocation = mockInvocation();
        when(invocation.proceed()).thenReturn("ok");
        HttpServletRequest request = mock(HttpServletRequest.class);

        try (MockedStatic<RestRequestContext> _ = stubCurrentRequest(request);
             MockedStatic<LogAction> logAction = mockStatic(LogAction.class)) {
            // After stubCurrentRequest: the resource's transaction has committed by the time the
            // audit record is built, so this must not surface as a failed call.
            when(request.getParameterMap()).thenThrow(new IllegalStateException("synthetic request failure"));

            assertThat(new WebServiceLoggingAdvice().invoke(invocation)).isEqualTo("ok");

            verify(invocation).proceed();
            logAction.verifyNoInteractions();
        }
    }

    @Test
    @DisplayName("rethrows the failure of the call although the FAILURE audit record cannot be built")
    void shouldRethrowOriginalFailure_whenFailureAuditRecordCannotBeBuilt() throws Throwable {
        MethodInvocation invocation = mockInvocation();
        RuntimeException boom = new RuntimeException("boom");
        when(invocation.proceed()).thenThrow(boom);
        HttpServletRequest request = mock(HttpServletRequest.class);

        try (MockedStatic<RestRequestContext> _ = stubCurrentRequest(request);
             MockedStatic<LogAction> _ = mockStatic(LogAction.class)) {
            when(request.getParameterMap()).thenThrow(new IllegalStateException("synthetic request failure"));

            assertThatThrownBy(() -> new WebServiceLoggingAdvice().invoke(invocation)).isSameAs(boom);
        }
    }

    @Test
    @DisplayName("exposes the order used by Spring to sort advisors")
    void shouldCarryItsOrder_forSpringAdviceChain() {
        assertThat(new WebServiceLoggingAdvice().getOrder()).isEqualTo(WebServiceLoggingAdvice.ORDER);
    }

    /**
     * A lower order is the outer advice. Every {@code <tx:annotation-driven>} in the production
     * Spring files must state the transaction advisor's order, and state one that keeps that advisor
     * inside the audit advice: Spring configures the advisor from whichever of them it parses first.
     */
    @Test
    @DisplayName("is ordered outside the transaction advisor declared by the production Spring files")
    void shouldPrecedeTransactionAdvisor_inEveryProductionSpringFile() throws Exception {
        Map<String, String> declaredOrders = new LinkedHashMap<>();
        try (DirectoryStream<Path> files = Files.newDirectoryStream(Path.of("src/main/resources"), "*.xml")) {
            for (Path file : files) {
                // Not every XML file there is a Spring file; parse only those that can hold one.
                if (!Files.readString(file).contains("annotation-driven")) {
                    continue;
                }
                var parser = XmlUtils.createSecureDocumentBuilderFactory();
                parser.setNamespaceAware(true);
                NodeList declarations = parser.newDocumentBuilder().parse(file.toFile())
                        .getElementsByTagNameNS("http://www.springframework.org/schema/tx", "annotation-driven");
                for (int i = 0; i < declarations.getLength(); i++) {
                    declaredOrders.put(file.getFileName() + "#" + i, ((Element) declarations.item(i)).getAttribute("order"));
                }
            }
        }

        assertThat(declaredOrders).containsOnlyKeys("applicationContext.xml#0", "spring_jpa.xml#0");
        assertThat(declaredOrders.values()).allSatisfy(order -> {
            assertThat(order).as("explicit transaction advisor order").isNotEmpty();
            assertThat(Integer.parseInt(order)).isGreaterThan(WebServiceLoggingAdvice.ORDER);
        });
        assertThat(declaredOrders.values()).as("one order in every file").containsOnly(
                WebServiceLoggingAdviceTransactionIntegrationTest.productionTransactionAdvisorOrder());
    }
}
