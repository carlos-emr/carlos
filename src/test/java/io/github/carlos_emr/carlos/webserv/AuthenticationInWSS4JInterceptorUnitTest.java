/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License, version 3 or any later version.
 */
package io.github.carlos_emr.carlos.webserv;

import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import javax.xml.namespace.QName;
import jakarta.servlet.http.HttpServletRequest;

import org.apache.cxf.binding.soap.Soap11;
import org.apache.cxf.binding.soap.SoapFault;
import org.apache.cxf.binding.soap.SoapMessage;
import org.apache.cxf.message.MessageImpl;
import org.apache.cxf.transport.http.AbstractHTTPDestination;
import org.apache.wss4j.common.ext.WSSecurityException;
import org.apache.wss4j.dom.WSConstants;
import org.apache.wss4j.dom.engine.WSSConfig;
import org.apache.wss4j.dom.engine.WSSecurityEngine;
import org.apache.wss4j.dom.processor.UsernameTokenProcessor;
import org.apache.wss4j.dom.validate.NoOpValidator;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.util.ReflectionTestUtils;

import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.commn.model.OscarLog;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.webserv.oauth.util.OAuthInterceptor.FailureAuditBudget;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;

/**
 * Pins the HTTP status mapping for SOAP WS-Security failures (issue #2954). Authentication
 * failures must surface as 401, client-side malformed/invalid security as 400, and anything
 * not attributable to the request as 500 -- without CXF defaulting every fault to 500 and
 * without disclosing which check failed.
 */
@DisplayName("AuthenticationInWSS4JInterceptor fault status mapping")
@Tag("unit")
@Tag("security")
class AuthenticationInWSS4JInterceptorUnitTest extends CarlosUnitTestBase {

    private static final QName RECEIVER = Soap11.getInstance().getReceiver();

    @Test
    @DisplayName("should map failed authentication to HTTP 401")
    void shouldMapFault_toHttp401WhenFailedAuthentication() {
        SoapFault fault = soapFaultCausedBy(WSSecurityException.ErrorCode.FAILED_AUTHENTICATION);

        assertThat(AuthenticationInWSS4JInterceptor.resolveFaultStatusCode(fault)).isEqualTo(401);
    }

    @Test
    @DisplayName("should map unavailable security token to HTTP 401")
    void shouldMapFault_toHttp401WhenSecurityTokenUnavailable() {
        SoapFault fault = soapFaultCausedBy(WSSecurityException.ErrorCode.SECURITY_TOKEN_UNAVAILABLE);

        assertThat(AuthenticationInWSS4JInterceptor.resolveFaultStatusCode(fault)).isEqualTo(401);
    }

    @Test
    @DisplayName("should map an expired message to HTTP 400")
    void shouldMapFault_toHttp400WhenMessageExpired() {
        SoapFault fault = soapFaultCausedBy(WSSecurityException.ErrorCode.MESSAGE_EXPIRED);

        assertThat(AuthenticationInWSS4JInterceptor.resolveFaultStatusCode(fault)).isEqualTo(400);
    }

    @Test
    @DisplayName("should map invalid security headers to HTTP 400")
    void shouldMapFault_toHttp400WhenInvalidSecurity() {
        SoapFault fault = soapFaultCausedBy(WSSecurityException.ErrorCode.INVALID_SECURITY);

        assertThat(AuthenticationInWSS4JInterceptor.resolveFaultStatusCode(fault)).isEqualTo(400);
    }

    @Test
    @DisplayName("should map an invalid signature/decryption check to HTTP 400")
    void shouldMapFault_toHttp400WhenFailedCheck() {
        SoapFault fault = soapFaultCausedBy(WSSecurityException.ErrorCode.FAILED_CHECK);

        assertThat(AuthenticationInWSS4JInterceptor.resolveFaultStatusCode(fault)).isEqualTo(400);
    }

    @Test
    @DisplayName("should map a server-side signature-creation failure to HTTP 500")
    void shouldMapFault_toHttp500WhenFailedSignature() {
        // WSS4J FAILED_SIGNATURE is "Signature creation failed" -- a server-side operation,
        // not a client request error, so it must not be reported as a 4xx.
        SoapFault fault = soapFaultCausedBy(WSSecurityException.ErrorCode.FAILED_SIGNATURE);

        assertThat(AuthenticationInWSS4JInterceptor.resolveFaultStatusCode(fault)).isEqualTo(500);
    }

    @Test
    @DisplayName("should map a generic WS-Security failure to HTTP 500")
    void shouldMapFault_toHttp500WhenGenericFailure() {
        SoapFault fault = soapFaultCausedBy(WSSecurityException.ErrorCode.FAILURE);

        assertThat(AuthenticationInWSS4JInterceptor.resolveFaultStatusCode(fault)).isEqualTo(500);
    }

    @Test
    @DisplayName("should map a fault without a WS-Security cause to HTTP 500")
    void shouldMapFault_toHttp500WhenNoSecurityCause() {
        SoapFault fault = new SoapFault("parse error", new RuntimeException("boom"), RECEIVER);

        assertThat(AuthenticationInWSS4JInterceptor.resolveFaultStatusCode(fault)).isEqualTo(500);
    }

    @Test
    @DisplayName("should find the WS-Security error code nested deeper in the cause chain")
    void shouldMapFault_byNestedSecurityCause() {
        WSSecurityException wss = new WSSecurityException(WSSecurityException.ErrorCode.FAILED_AUTHENTICATION);
        RuntimeException wrapper = new RuntimeException("wrapped", wss);
        SoapFault fault = new SoapFault("auth failed", wrapper, RECEIVER);

        assertThat(AuthenticationInWSS4JInterceptor.resolveFaultStatusCode(fault)).isEqualTo(401);
    }

    private static SoapFault soapFaultCausedBy(WSSecurityException.ErrorCode code) {
        return new SoapFault("ws-security failure", new WSSecurityException(code), RECEIVER);
    }

    // --- handleMessage() wiring -------------------------------------------------
    // These drive the actual handleMessage flow via a test seam (performSecurityCheck)
    // so the failure-path status assignment and the success/failure audit logging are
    // covered without standing up a full CXF/WSS4J SOAP pipeline.

    @Test
    @DisplayName("should skip processing when there is no HTTP request (outgoing message)")
    void shouldSkipProcessing_whenNoHttpRequest() {
        TestInterceptor interceptor = new TestInterceptor(null);
        SoapMessage message = new SoapMessage(new MessageImpl()); // no HTTP_REQUEST set

        interceptor.handleMessage(message); // must not throw

        assertThat(interceptor.securityCheckCalls).isZero();
        logActionMock.verifyNoInteractions();
    }

    @Test
    @DisplayName("should set HTTP 401 on the fault and log a failure when authentication fails")
    void shouldSetHttp401AndLogFailure_whenAuthenticationFails() {
        SoapFault authFailure =
                new SoapFault("auth failed",
                        new WSSecurityException(WSSecurityException.ErrorCode.FAILED_AUTHENTICATION),
                        RECEIVER);
        TestInterceptor interceptor = new TestInterceptor(authFailure);
        ReflectionTestUtils.setField(interceptor, "oscarUsernameTokenValidator",
                mock(OscarUsernameTokenValidator.class));
        SoapMessage message = messageWithRequest(new MockHttpServletRequest());

        SoapFault thrown =
                catchThrowableOfType(() -> interceptor.handleMessage(message), SoapFault.class);

        assertThat(thrown).isSameAs(authFailure);
        assertThat(thrown.getStatusCode()).isEqualTo(401);
        logActionMock.verify(() -> LogAction.addLogSynchronous(any(OscarLog.class)), times(1));
    }

    @Test
    @DisplayName("should wire the validator and log success when authentication succeeds")
    void shouldWireValidatorAndLogSuccess_whenAuthenticationSucceeds() {
        TestInterceptor interceptor = new TestInterceptor(null); // no fault -> success
        OscarUsernameTokenValidator validator = mock(OscarUsernameTokenValidator.class);
        ReflectionTestUtils.setField(interceptor, "oscarUsernameTokenValidator", validator);

        MockHttpServletRequest request = new MockHttpServletRequest();
        LoggedInInfo loggedInInfo = new LoggedInInfo();
        request.setAttribute(loggedInInfo.getLoggedInInfoKey(), loggedInInfo);
        SoapMessage message = messageWithRequest(request);

        interceptor.handleMessage(message);

        assertThat(interceptor.securityCheckCalls).isEqualTo(1);
        assertThat(message.get("ws-security.ut.validator")).isSameAs(validator);
        logActionMock.verify(() -> LogAction.addLogSynchronous(any(OscarLog.class)), times(1));
    }

    @Test
    @DisplayName("should restrict WSSConfig to UsernameTokenProcessor and disable all SAML/crypto/BST/Timestamp processors")
    void shouldRestrictWssConfig_toUsernameTokenProcessorOnly() throws Exception {
        AuthenticationInWSS4JInterceptor interceptor = new AuthenticationInWSS4JInterceptor();
        interceptor.initialize();

        WSSecurityEngine engineWithCallbacks = interceptor.getSecurityEngine(true);
        WSSConfig config = engineWithCallbacks.getWssConfig();
        assertThat(config.getProcessor(WSConstants.USERNAME_TOKEN))
                .isInstanceOf(UsernameTokenProcessor.class);
        for (QName disabled : AuthenticationInWSS4JInterceptor.DISABLED_PROCESSORS) {
            assertThat(config.getProcessor(disabled))
                    .as("processor for %s must be disabled pre-auth", disabled)
                    .isNull();
        }
        for (QName disabledValidator : AuthenticationInWSS4JInterceptor.DISABLED_VALIDATORS) {
            assertThat(config.getValidator(disabledValidator))
                    .as("validator for %s must be disabled pre-auth", disabledValidator)
                    .isNull();
        }

        WSSecurityEngine engineWithoutCallbacks = interceptor.getSecurityEngine(false);
        assertThat(engineWithoutCallbacks.getWssConfig().getValidator(WSConstants.USERNAME_TOKEN))
                .isInstanceOf(NoOpValidator.class);
        assertThat(engineWithoutCallbacks.getWssConfig().getProcessor(WSConstants.SIGNATURE)).isNull();

        // Repeated calls must reuse the cached restricted WSSConfig instances instead of calling
        // synchronized WSSConfig.getNewInstance() on every SOAP request.
        assertThat(interceptor.getSecurityEngine(true).getWssConfig()).isSameAs(config);
        assertThat(interceptor.getSecurityEngine(false).getWssConfig())
                .isSameAs(engineWithoutCallbacks.getWssConfig())
                .isNotSameAs(config);

        WSSConfig fresh = AuthenticationInWSS4JInterceptor.createRestrictedWssConfig();
        assertThat(fresh.getProcessor(WSConstants.USERNAME_TOKEN)).isInstanceOf(UsernameTokenProcessor.class);
        assertThat(fresh.getProcessor(WSConstants.BINARY_TOKEN)).isNull();
    }

    @Test
    @DisplayName("should cap WS_LOGIN_FAILURE audit writes per address and record one suppression marker")
    void shouldCapFailureAuditsPerAddress_whenFloodedFromSingleIp() {
        AtomicLong now = new AtomicLong(1_000L);
        SoapFault authFailure = soapFaultCausedBy(WSSecurityException.ErrorCode.FAILED_AUTHENTICATION);
        TestInterceptor interceptor = new TestInterceptor(authFailure, new FailureAuditBudget(now::get));
        ReflectionTestUtils.setField(interceptor, "oscarUsernameTokenValidator",
                mock(OscarUsernameTokenValidator.class));

        int attempts = FailureAuditBudget.PER_ADDRESS_LIMIT + 15;
        for (int i = 0; i < attempts; i++) {
            MockHttpServletRequest request = new MockHttpServletRequest();
            request.setRemoteAddr("198.51.100.42");
            SoapFault thrown = catchThrowableOfType(
                    () -> interceptor.handleMessage(messageWithRequest(request)), SoapFault.class);
            assertThat(thrown.getStatusCode()).isEqualTo(401);
        }

        ArgumentCaptor<OscarLog> captor = ArgumentCaptor.forClass(OscarLog.class);
        logActionMock.verify(() -> LogAction.addLogSynchronous(captor.capture()),
                times(FailureAuditBudget.PER_ADDRESS_LIMIT + 1));
        List<OscarLog> written = captor.getAllValues();
        assertThat(written.subList(0, FailureAuditBudget.PER_ADDRESS_LIMIT))
                .extracting(OscarLog::getAction)
                .containsOnly("WS_LOGIN_FAILURE");
        assertThat(written.get(FailureAuditBudget.PER_ADDRESS_LIMIT).getAction())
                .isEqualTo("WS_LOGIN_FAILURES_SUPPRESSED");
        assertThat(written.get(FailureAuditBudget.PER_ADDRESS_LIMIT).getContent())
                .isEqualTo("per-address limit reached");

        // After the 60s window expires, auditing resumes.
        now.addAndGet(FailureAuditBudget.WINDOW_MILLIS);
        MockHttpServletRequest afterWindow = new MockHttpServletRequest();
        afterWindow.setRemoteAddr("198.51.100.42");
        catchThrowableOfType(() -> interceptor.handleMessage(messageWithRequest(afterWindow)), SoapFault.class);
        logActionMock.verify(() -> LogAction.addLogSynchronous(any(OscarLog.class)),
                times(FailureAuditBudget.PER_ADDRESS_LIMIT + 2));
    }

    @Test
    @DisplayName("should cap WS_LOGIN_FAILURE audit writes server-wide across distinct client addresses")
    void shouldCapFailureAuditsServerWide_whenFloodedAcrossManyIps() {
        AtomicLong now = new AtomicLong(5_000L);
        SoapFault authFailure = soapFaultCausedBy(WSSecurityException.ErrorCode.FAILED_AUTHENTICATION);
        TestInterceptor interceptor = new TestInterceptor(authFailure, new FailureAuditBudget(now::get));
        ReflectionTestUtils.setField(interceptor, "oscarUsernameTokenValidator",
                mock(OscarUsernameTokenValidator.class));

        int total = FailureAuditBudget.SERVER_WIDE_LIMIT + 20;
        for (int i = 0; i < total; i++) {
            MockHttpServletRequest request = new MockHttpServletRequest();
            request.setRemoteAddr("192.0.2." + (i % 250) + "-" + (i / 250));
            catchThrowableOfType(() -> interceptor.handleMessage(messageWithRequest(request)), SoapFault.class);
        }

        ArgumentCaptor<OscarLog> captor = ArgumentCaptor.forClass(OscarLog.class);
        logActionMock.verify(() -> LogAction.addLogSynchronous(captor.capture()),
                times(FailureAuditBudget.SERVER_WIDE_LIMIT + 1));
        assertThat(captor.getAllValues().get(FailureAuditBudget.SERVER_WIDE_LIMIT).getAction())
                .isEqualTo("WS_LOGIN_FAILURES_SUPPRESSED");
        assertThat(captor.getAllValues().get(FailureAuditBudget.SERVER_WIDE_LIMIT).getContent())
                .isEqualTo("server-wide limit reached");
    }

    @Test
    @DisplayName("should still preserve HTTP 401 fault status if synchronous audit logging throws")
    void shouldPreserveFaultStatus_whenFailureAuditWriteThrows() {
        logActionMock.when(() -> LogAction.addLogSynchronous(any(OscarLog.class)))
                .thenThrow(new RuntimeException("audit DB down"));
        SoapFault authFailure = soapFaultCausedBy(WSSecurityException.ErrorCode.FAILED_AUTHENTICATION);
        TestInterceptor interceptor = new TestInterceptor(authFailure);
        ReflectionTestUtils.setField(interceptor, "oscarUsernameTokenValidator",
                mock(OscarUsernameTokenValidator.class));

        SoapFault thrown = catchThrowableOfType(
                () -> interceptor.handleMessage(messageWithRequest(new MockHttpServletRequest())), SoapFault.class);

        assertThat(thrown).isSameAs(authFailure);
        assertThat(thrown.getStatusCode()).isEqualTo(401);
    }

    private static SoapMessage messageWithRequest(HttpServletRequest request) {
        SoapMessage message = new SoapMessage(new MessageImpl());
        message.put(AbstractHTTPDestination.HTTP_REQUEST, request);
        return message;
    }

    /**
     * Replaces the real {@link org.apache.cxf.ws.security.wss4j.WSS4JInInterceptor} processing
     * with a deterministic outcome: throw {@code faultToThrow} to simulate a WS-Security failure,
     * or return normally to simulate a successful authentication.
     */
    private static final class TestInterceptor extends AuthenticationInWSS4JInterceptor {
        private final SoapFault faultToThrow;
        private int securityCheckCalls;

        private TestInterceptor(SoapFault faultToThrow) {
            this.faultToThrow = faultToThrow;
        }

        private TestInterceptor(SoapFault faultToThrow, FailureAuditBudget budget) {
            super(budget);
            this.faultToThrow = faultToThrow;
        }

        @Override
        protected void performSecurityCheck(SoapMessage message) {
            securityCheckCalls++;
            if (faultToThrow != null) {
                throw faultToThrow;
            }
        }
    }
}
