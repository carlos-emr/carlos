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
import jakarta.xml.soap.MessageFactory;
import jakarta.xml.ws.handler.MessageContext;
import jakarta.xml.ws.handler.soap.SOAPMessageContext;
import jakarta.xml.ws.soap.SOAPFaultException;

import io.github.carlos_emr.carlos.utility.AuthenticationOutWSS4JInterceptor;
import org.apache.wss4j.dom.handler.RequestData;
import org.apache.wss4j.dom.message.token.UsernameToken;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.mock.web.MockHttpServletResponse;
import org.apache.wss4j.common.ext.WSSecurityException;
import org.apache.wss4j.dom.WSConstants;
import org.apache.wss4j.dom.engine.WSSConfig;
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

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Verify the actual Metro SOAP handler, validator, WSS4J policy and bounded failure audits. */
@Tag("unit")
@Tag("security")
class AuthenticationInWSS4JInterceptorUnitTest extends CarlosUnitTestBase {

    @ParameterizedTest
    @CsvSource({"FAILED_AUTHENTICATION,401", "SECURITY_TOKEN_UNAVAILABLE,401",
            "MESSAGE_EXPIRED,400", "INVALID_SECURITY,400", "INVALID_SECURITY_TOKEN,400",
            "UNSUPPORTED_SECURITY_TOKEN,400", "UNSUPPORTED_ALGORITHM,400", "FAILED_CHECK,400",
            "FAILED_SIGNATURE,500", "FAILED_ENCRYPTION,500", "FAILURE,500"})
    void shouldMapFaultToHttpStatus(WSSecurityException.ErrorCode code, int expected) {
        assertThat(SoapAuthentication.status(new WSSecurityException(code))).isEqualTo(expected);
    }

    @Test
    void shouldRetainTheWss4jCallbackContract() {
        var callback = new org.apache.wss4j.common.ext.WSPasswordCallback("42",
                org.apache.wss4j.common.ext.WSPasswordCallback.USERNAME_TOKEN);
        new AuthenticationOutWSS4JInterceptor(42, "synthetic-only")
                .handle(new javax.security.auth.callback.Callback[]{callback});
        assertThat(callback.getPassword()).isEqualTo("synthetic-only");
    }

    /** Generate the real PasswordText token using the JAX-WS outbound handler. */
    private static SOAPMessageContext request(SoapRequestContext input) throws Exception {
        var context = mock(SOAPMessageContext.class);
        when(context.getMessage()).thenReturn(MessageFactory.newInstance().createMessage());
        when(context.get(MessageContext.SERVLET_REQUEST)).thenReturn(input.request());
        when(context.get(MessageContext.MESSAGE_OUTBOUND_PROPERTY)).thenReturn(true);
        new AuthenticationOutWSS4JInterceptor(42, "synthetic-only").handleMessage(context);
        when(context.get(MessageContext.MESSAGE_OUTBOUND_PROPERTY)).thenReturn(false);
        return context;
    }

    @Test
    void shouldSkipInboundAuthenticationForOutboundReplies() throws Exception {
        try (var authentication = new MetroSoapHandler.Authentication(new OscarUsernameTokenValidator());
                var wsdl = getClass().getResourceAsStream("/wsdl/published/ScheduleService.wsdl")) {
            var parser = io.github.carlos_emr.carlos.utility.XmlUtils.createSecureDocumentBuilderFactory();
            parser.setNamespaceAware(true);
            var handler = new MetroSoapHandler(parser.newDocumentBuilder().parse(wsdl).getDocumentElement(), authentication);
            var context = mock(SOAPMessageContext.class);
            when(context.get(MessageContext.MESSAGE_OUTBOUND_PROPERTY)).thenReturn(true);
            assertThat(handler.handleMessage(context)).isTrue();
            logActionMock.verifyNoInteractions();
        }
    }

    @Test
    void shouldReportMissingTokenWithoutExposingDetails() throws Exception {
        var input = new SoapRequestContext(new MockHttpServletRequest(), new MockHttpServletResponse());
        var context = mock(SOAPMessageContext.class);
        when(context.getMessage()).thenReturn(MessageFactory.newInstance().createMessage());
        when(context.get(MessageContext.SERVLET_REQUEST)).thenReturn(input.request());
        assertFailure(input, context, 400);
    }

    @Test
    void shouldSetHttp401AndLogFailure_whenAuthenticationFails() throws Exception {
        var input = new SoapRequestContext(new MockHttpServletRequest(), new MockHttpServletResponse());
        assertFailure(input, request(input), 401);
    }

    private void assertFailure(SoapRequestContext input, SOAPMessageContext context, int status) throws Exception {
        var validator = new OscarUsernameTokenValidator() {
            @Override protected void verifyPlaintextPassword(UsernameToken token, RequestData data) throws WSSecurityException {
                throw new WSSecurityException(WSSecurityException.ErrorCode.FAILED_AUTHENTICATION);
            }
        };
        try (var authentication = new MetroSoapHandler.Authentication(validator)) {
            var failure = catchThrowableOfType(() -> SoapRequestContext.bind(input).call(() -> {
                authentication.check(context);
                return null;
            }), SOAPFaultException.class);
            assertThat(failure).hasMessage("A security error was encountered when verifying the message");
            verify(context).put(MessageContext.HTTP_RESPONSE_CODE, status);
            logActionMock.verify(() -> LogAction.addLogSynchronous(any(OscarLog.class)), times(1));
        }
    }

    @Test
    void shouldWireValidatorAndLogSuccess_whenAuthenticationSucceeds() throws Exception {
        var input = new SoapRequestContext(new MockHttpServletRequest(), new MockHttpServletResponse());
        var context = request(input);
        var validationCount = new AtomicLong();
        var validator = new OscarUsernameTokenValidator() {
            @Override protected void verifyPlaintextPassword(UsernameToken token, RequestData data) {
                assertThat(data.getMsgContext()).isSameAs(input);
                assertThat(token.getName()).isEqualTo("42");
                assertThat(token.getPasswordType()).isEqualTo(WSConstants.PASSWORD_TEXT);
                var actor = new LoggedInInfo();
                input.request().setAttribute(actor.getLoggedInInfoKey(), actor);
                validationCount.incrementAndGet();
            }
        };
        try (var authentication = new MetroSoapHandler.Authentication(validator)) {
            var config = (WSSConfig) ReflectionTestUtils.getField(authentication, "config");
            assertThat(config.getValidator(WSConstants.USERNAME_TOKEN)).isSameAs(validator);
            SoapRequestContext.bind(input).call(() -> {
                authentication.check(context);
                return null;
            });
            assertThat(ReflectionTestUtils.getField(authentication, "config")).isSameAs(config);
            assertThat(validationCount).hasValue(1);
            var entry = ArgumentCaptor.forClass(OscarLog.class);
            logActionMock.verify(() -> LogAction.addLogSynchronous(entry.capture()));
            assertThat(entry.getValue().getAction()).isEqualTo("WS_LOGIN_SUCCESS");
        }
    }

    @Test
    void shouldRestrictWssConfig_toUsernameTokenProcessorOnly() throws Exception {
        WSSConfig config = SoapAuthentication.buildRestrictedWssConfig(true);
        assertThat(config.getProcessor(WSConstants.USERNAME_TOKEN))
                .isInstanceOf(UsernameTokenProcessor.class);
        for (QName disabled : SoapAuthentication.DISABLED_PROCESSORS) {
            assertThat(config.getProcessor(disabled))
                    .as("processor for %s must be disabled pre-auth", disabled)
                    .isNull();
        }
        for (QName disabledValidator : SoapAuthentication.DISABLED_VALIDATORS) {
            assertThat(config.getValidator(disabledValidator))
                    .as("validator for %s must be disabled pre-auth", disabledValidator)
                    .isNull();
        }

        var noCallbacks = SoapAuthentication.buildRestrictedWssConfig(false);
        assertThat(noCallbacks.getValidator(WSConstants.USERNAME_TOKEN)).isInstanceOf(NoOpValidator.class);
        assertThat(noCallbacks.getProcessor(WSConstants.SIGNATURE)).isNull();
        assertThat(noCallbacks).isNotSameAs(config);
    }

    @Test
    @DisplayName("should cap WS_LOGIN_FAILURE audit writes per address and record one suppression marker")
    void shouldCapFailureAuditsPerAddress_whenFloodedFromSingleIp() {
        AtomicLong now = new AtomicLong(1_000L);
        var audit = new SoapAuthentication(new FailureAuditBudget(now::get));

        int attempts = FailureAuditBudget.PER_ADDRESS_LIMIT + 15;
        for (int i = 0; i < attempts; i++) {
            audit.failure("198.51.100.42");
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
        audit.failure("198.51.100.42");
        logActionMock.verify(() -> LogAction.addLogSynchronous(any(OscarLog.class)),
                times(FailureAuditBudget.PER_ADDRESS_LIMIT + 2));
    }

    @Test
    @DisplayName("should cap WS_LOGIN_FAILURE audit writes server-wide across distinct client addresses")
    void shouldCapFailureAuditsServerWide_whenFloodedAcrossManyIps() {
        AtomicLong now = new AtomicLong(5_000L);
        var audit = new SoapAuthentication(new FailureAuditBudget(now::get));

        int total = FailureAuditBudget.SERVER_WIDE_LIMIT + 20;
        for (int i = 0; i < total; i++) {
            audit.failure("192.0.2." + (i % 250) + "-" + (i / 250));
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
    void shouldPreserveFaultStatus_whenFailureAuditWriteThrows() throws Exception {
        logActionMock.when(() -> LogAction.addLogSynchronous(any(OscarLog.class)))
                .thenThrow(new RuntimeException("audit DB down"));
        var input = new SoapRequestContext(new MockHttpServletRequest(), new MockHttpServletResponse());
        assertFailure(input, request(input), 401);
    }

    @Test
    @DisplayName("should hash and bound nonce replay cache entries with capped TTL")
    void shouldBoundAndExpireReplayCache_whenNoncesAreRecorded() {
        var now = new AtomicLong(java.time.Instant.parse("2026-12-27T12:00:00Z").toEpochMilli());
        java.time.Clock clock = new java.time.Clock() {
            @Override public java.time.ZoneId getZone() { return java.time.ZoneOffset.UTC; }
            @Override public java.time.Clock withZone(java.time.ZoneId zone) { return this; }
            @Override public java.time.Instant instant() { return java.time.Instant.ofEpochMilli(now.get()); }
        };
        try (var cache = new MetroSoapHandler.BoundedReplayCache(clock, 100, MetroSoapHandler.BoundedReplayCache.MAX_TTL)) {
            assertThat(cache.contains(null)).isFalse();
            assertThat(cache.contains("")).isFalse();
            cache.add(null);
            cache.add("");
            cache.add("expired-nonce", clock.instant().minusSeconds(1));
            assertThat(cache.contains("expired-nonce")).isFalse();

            cache.add("nonce-1");
            assertThat(cache.contains("nonce-1")).isTrue();
            // Far-future TTL must be clamped to MAX_TTL (5 minutes).
            cache.add("nonce-clamped", clock.instant().plusSeconds(3600));
            assertThat(cache.contains("nonce-clamped")).isTrue();

            now.addAndGet(MetroSoapHandler.BoundedReplayCache.MAX_TTL.toMillis() + 1);
            assertThat(cache.contains("nonce-1")).isFalse();
            assertThat(cache.contains("nonce-clamped")).isFalse();

            cache.add("nonce-2", null);
            assertThat(cache.contains("nonce-2")).isTrue();
            cache.close();
            assertThat(cache.contains("nonce-2")).isFalse();
        }
    }

    @Test
    @DisplayName("should skip duplicate WSS4J validation in handler when pre-SAAJ auth already succeeded")
    void shouldSkipDuplicateValidation_whenPreSaajAuthSucceeded() throws Exception {
        var input = new SoapRequestContext(new MockHttpServletRequest(), new MockHttpServletResponse());
        var msgContext = request(input);
        var validationCount = new AtomicLong();
        var validator = new OscarUsernameTokenValidator() {
            @Override protected void verifyPlaintextPassword(UsernameToken token, RequestData data) {
                var actor = new LoggedInInfo();
                ((SoapRequestContext) data.getMsgContext()).request().setAttribute(actor.getLoggedInInfoKey(), actor);
                validationCount.incrementAndGet();
            }
        };
        try (var authentication = new MetroSoapHandler.Authentication(validator);
                var wsdl = getClass().getResourceAsStream("/wsdl/published/ScheduleService.wsdl")) {
            assertThat(authentication.checkPreSaaj(input, msgContext.getMessage())).isZero();
            assertThat(input.isAuthenticated()).isTrue();
            assertThat(validationCount).hasValue(1);

            var parser = io.github.carlos_emr.carlos.utility.XmlUtils.createSecureDocumentBuilderFactory();
            parser.setNamespaceAware(true);
            var handler = new MetroSoapHandler(parser.newDocumentBuilder().parse(wsdl).getDocumentElement(), authentication);
            msgContext.getMessage().getSOAPBody()
                    .addBodyElement(new QName("http://ws.oscarehr.org/", "getAppointment", "c"));
            SoapRequestContext.bind(input).call(() -> {
                assertThat(handler.handleMessage(msgContext)).isTrue();
                return null;
            });
            assertThat(validationCount).hasValue(1);

            // Direct handler invocation without pre-SAAJ authentication still authenticates via WSS4J.
            var unpreauthed = new SoapRequestContext(new MockHttpServletRequest(), new MockHttpServletResponse());
            var directCtx = request(unpreauthed);
            directCtx.getMessage().getSOAPBody()
                    .addBodyElement(new QName("http://ws.oscarehr.org/", "getAppointment", "c"));
            SoapRequestContext.bind(unpreauthed).call(() -> {
                assertThat(handler.handleMessage(directCtx)).isTrue();
                return null;
            });
            assertThat(validationCount).hasValue(2);
        }
    }
}
