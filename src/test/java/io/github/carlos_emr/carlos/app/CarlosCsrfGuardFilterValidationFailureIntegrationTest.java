/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Stream;

import io.github.carlos_emr.carlos.test.logging.LogCapture;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.apache.logging.log4j.Level;
import org.mockito.MockedConstruction;
import org.mockito.MockedStatic;
import org.owasp.csrfguard.CsrfGuard;
import org.owasp.csrfguard.CsrfValidator;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

/**
 * What {@link CarlosCsrfGuardFilter} answers when token validation itself fails.
 *
 * <p>A body the container cannot decode is a malformed request and is answered with the
 * container's own status (issue #6991; see {@code MalformedRequestParametersTomcatIntegrationTest}).
 * Every other failure must stay a refusal: a request whose token could not be checked is never
 * let through, and is never reported as the client's malformed request.</p>
 *
 * @since 2026-12-08
 */
@Tag("integration")
@Tag("security")
@Tag("filter")
@DisplayName("CSRF validation that fails unexpectedly")
class CarlosCsrfGuardFilterValidationFailureIntegrationTest {

    @Test
    @DisplayName("should refuse the request with 403 when validation fails for a reason other than a malformed body")
    void shouldRefuseWithForbidden_whenValidationFailsUnexpectedly() throws Exception {
        try (var _ = CsrfGuardFixture.loadShippedConfiguration();
             MockedConstruction<CsrfValidator> validators = mockConstruction(CsrfValidator.class,
                     (validator, context) -> when(validator.isValid(any(), any()))
                             .thenThrow(new IllegalStateException("token store unavailable")))) {
            MockHttpServletRequest request = new MockHttpServletRequest("POST", "/tickler/addTickler");
            request.setContextPath("");
            request.setServletPath("/tickler/addTickler");
            request.getSession();
            MockHttpServletResponse response = new MockHttpServletResponse();
            AtomicBoolean reached = new AtomicBoolean();

            new CarlosCsrfGuardFilter().doFilter(request, response, (req, res) -> reached.set(true));

            assertThat(validators.constructed()).as("the request was validated").hasSize(1);
            assertThat(reached).as("the action ran").isFalse();
            assertThat(response.getStatus()).isEqualTo(403);
        }
    }

    @Test
    void shouldPreserveCommittedResponse_whenValidationRefusesTheRequest() throws Exception {
        try (var _ = CsrfGuardFixture.loadShippedConfiguration();
             MockedConstruction<CsrfValidator> validators = mockConstruction(CsrfValidator.class,
                     (validator, context) -> when(validator.isValid(any(), any())).thenReturn(false))) {
            MockHttpServletRequest request = scheduleRequest("POST");
            MockHttpServletResponse response = new MockHttpServletResponse();
            response.setStatus(HttpServletResponse.SC_CONFLICT);
            response.getWriter().write("FAKE response already committed");
            response.flushBuffer();
            AtomicBoolean reached = new AtomicBoolean();

            new CarlosCsrfGuardFilter().doFilter(request, response, (req, res) -> reached.set(true));

            assertThat(validators.constructed()).hasSize(1);
            assertThat(reached).isFalse();
            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_CONFLICT);
            assertThat(response.getContentAsString()).isEqualTo("FAKE response already committed");
        }
    }

    static Stream<RuntimeException> tokenServiceFailures() {
        return Stream.of(new IllegalStateException("FAKE token service unavailable"),
                new IllegalArgumentException("FAKE invalid token configuration"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("tokenServiceFailures")
    @DisplayName("should reject with 503 and log an error when token generation fails on an active session")
    void shouldRejectWithServiceUnavailable_whenTokenGenerationFailsOnActiveSession(RuntimeException failure) throws Exception {
        try (CsrfGuardFixture fixture = CsrfGuardFixture.loadShippedConfiguration();
             LogCapture logs = LogCapture.forLogger(CarlosCsrfGuardFilter.class)) {
            MockHttpServletRequest request = scheduleRequest("GET");
            MockHttpServletResponse response = new MockHttpServletResponse();
            CsrfGuard guard = spy(fixture.guard());
            var tokens = spy(fixture.guard().getTokenService());
            var sessionKey = fixture.guard().getLogicalSessionExtractor().extract(request).getKey();
            var reached = new AtomicBoolean();
            doReturn(tokens).when(guard).getTokenService();
            doThrow(failure).when(tokens).generateTokensIfAbsent(sessionKey, request.getMethod(), request.getRequestURI());

            try (MockedStatic<CsrfGuard> configured = mockStatic(CsrfGuard.class)) {
                configured.when(CsrfGuard::getInstance).thenReturn(guard);
                new CarlosCsrfGuardFilter().doFilter(request, response, (req, res) -> reached.set(true));
            }

            verify(tokens).generateTokensIfAbsent(sessionKey, request.getMethod(), request.getRequestURI());
            assertThat(reached).as("downstream chain must not render a tokenless form").isFalse();
            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
            assertThat(logs.events()).singleElement().satisfies(event -> {
                assertThat(event.getLevel()).isEqualTo(Level.ERROR);
                assertThat(event.getMessage().getFormattedMessage()).startsWith("Failed to generate CSRF tokens for validated GET request");
                assertThat(event.getThrown()).isSameAs(failure);
            });
        }
    }

    @Test
    @DisplayName("should preserve an already committed response when token generation fails")
    void shouldPreserveCommittedResponse_whenTokenGenerationFails() throws Exception {
        try (CsrfGuardFixture fixture = CsrfGuardFixture.loadShippedConfiguration()) {
            MockHttpServletRequest request = scheduleRequest("GET");
            MockHttpServletResponse response = new MockHttpServletResponse();
            response.setStatus(HttpServletResponse.SC_ACCEPTED);
            response.getWriter().write("FAKE already committed");
            response.flushBuffer();
            CsrfGuard guard = spy(fixture.guard());
            var tokens = spy(fixture.guard().getTokenService());
            var sessionKey = fixture.guard().getLogicalSessionExtractor().extract(request).getKey();
            var reached = new AtomicBoolean();
            doReturn(tokens).when(guard).getTokenService();
            doThrow(new IllegalStateException("FAKE token service failure"))
                    .when(tokens).generateTokensIfAbsent(sessionKey, request.getMethod(), request.getRequestURI());

            try (MockedStatic<CsrfGuard> configured = mockStatic(CsrfGuard.class)) {
                configured.when(CsrfGuard::getInstance).thenReturn(guard);
                new CarlosCsrfGuardFilter().doFilter(request, response, (req, res) -> reached.set(true));
            }

            assertThat(reached).isFalse();
            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_ACCEPTED);
            assertThat(response.getContentAsString()).isEqualTo("FAKE already committed");
        }
    }

    @Test
    void shouldPreserveTheCommittedResponse_whenTheCsrfFailureActionAlreadyResponded() throws Exception {
        try (CsrfGuardFixture ignored = CsrfGuardFixture.loadShippedConfiguration();
             MockedConstruction<CsrfValidator> validators = mockConstruction(CsrfValidator.class,
                     (validator, context) -> when(validator.isValid(any(), any())).thenAnswer(call -> {
                         HttpServletResponse response = call.getArgument(1);
                         response.sendError(HttpServletResponse.SC_BAD_REQUEST);
                         return false;
                     }))) {
            var request = new MockHttpServletRequest("POST", "/tickler/addTickler");
            var response = new MockHttpServletResponse();
            var reached = new AtomicBoolean();

            new CarlosCsrfGuardFilter().doFilter(request, response, (req, res) -> reached.set(true));

            assertThat(validators.constructed()).hasSize(1);
            assertThat(response.isCommitted()).isTrue();
            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
            assertThat(reached).isFalse();
        }
    }

    @Test
    @DisplayName("should reject with 503 when the logical session extractor fails unexpectedly")
    void shouldRejectWithServiceUnavailable_whenLogicalSessionExtractorFails() throws Exception {
        try (CsrfGuardFixture fixture = CsrfGuardFixture.loadShippedConfiguration()) {
            CsrfGuard guard = spy(fixture.guard());
            doThrow(new IllegalStateException("session store unavailable")).when(guard).getLogicalSessionExtractor();
            try (var singleton = mockStatic(CsrfGuard.class);
                 var validators = mockConstruction(CsrfValidator.class,
                         (validator, context) -> when(validator.isValid(any(), any())).thenReturn(true))) {
                singleton.when(CsrfGuard::getInstance).thenReturn(guard);
                var request = new MockHttpServletRequest("POST", "/tickler/addTickler");
                var response = new MockHttpServletResponse();
                var reached = new AtomicBoolean();

                new CarlosCsrfGuardFilter().doFilter(request, response, (req, res) -> reached.set(true));

                assertThat(validators.constructed()).hasSize(1);
                assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
                assertThat(reached).isFalse();
                org.mockito.Mockito.verify(guard).getLogicalSessionExtractor();
            }
        }
    }

    @Test
    @DisplayName("should continue a validated request when getSession(false) throws IllegalStateException")
    void shouldContinueValidatedRequest_whenSessionEndedDuringTokenGeneration() throws Exception {
        try (var _ = CsrfGuardFixture.loadShippedConfiguration();
             LogCapture logs = LogCapture.forLogger(CarlosCsrfGuardFilter.class);
             MockedConstruction<CsrfValidator> validators = mockConstruction(CsrfValidator.class,
                     (validator, context) -> when(validator.isValid(any(), any())).thenReturn(true))) {
            MockHttpServletRequest request = new MockHttpServletRequest("POST", "/tickler/addTickler") {
                @Override
                public HttpSession getSession(boolean create) {
                    throw new IllegalStateException("session ended after validation");
                }
            };
            request.setServletPath("/tickler/addTickler");
            MockHttpServletResponse response = new MockHttpServletResponse();
            AtomicBoolean reached = new AtomicBoolean();

            new CarlosCsrfGuardFilter().doFilter(request, response, (req, res) -> reached.set(true));

            assertThat(validators.constructed()).hasSize(1);
            assertThat(reached).isTrue();
            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
            assertThat(logs.events()).singleElement().satisfies(event ->
                    assertThat(event.getLevel()).isEqualTo(Level.WARN));
        }
    }

    @Test
    @DisplayName("should continue a validated request when the session is invalidated concurrently and getSession(false) returns null")
    void shouldContinueValidatedRequest_whenSessionIsInvalidatedConcurrently() throws Exception {
        try (CsrfGuardFixture fixture = CsrfGuardFixture.loadShippedConfiguration();
             LogCapture logs = LogCapture.forLogger(CarlosCsrfGuardFilter.class)) {
            MockHttpServletRequest request = scheduleRequest("GET");
            HttpSession activeSession = request.getSession(false);
            MockHttpServletResponse response = new MockHttpServletResponse();
            CsrfGuard guard = spy(fixture.guard());
            var tokens = spy(fixture.guard().getTokenService());
            var sessionKey = fixture.guard().getLogicalSessionExtractor().extract(request).getKey();
            var reached = new AtomicBoolean();
            doReturn(tokens).when(guard).getTokenService();
            doAnswer(_ -> {
                activeSession.invalidate();
                throw new IllegalStateException("getAttribute: Session already invalidated");
            }).when(tokens).generateTokensIfAbsent(sessionKey, request.getMethod(), request.getRequestURI());

            try (MockedStatic<CsrfGuard> configured = mockStatic(CsrfGuard.class)) {
                configured.when(CsrfGuard::getInstance).thenReturn(guard);
                new CarlosCsrfGuardFilter().doFilter(request, response, (req, res) -> reached.set(true));
            }

            assertThat(request.getSession(false)).as("container returns null after invalidation").isNull();
            assertThat(reached).isTrue();
            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
            assertThat(logs.events()).singleElement().satisfies(event -> {
                assertThat(event.getLevel()).isEqualTo(Level.WARN);
                assertThat(event.getMessage().getFormattedMessage())
                        .startsWith("Session ended during CSRF token generation for validated GET request");
            });
        }
    }

    @Test
    @DisplayName("should reject with 503 when a non-IllegalStateException token failure occurs even if the session was invalidated")
    void shouldRejectWithServiceUnavailable_whenNonIllegalStateFailureOccursAfterSessionInvalidation() throws Exception {
        try (CsrfGuardFixture fixture = CsrfGuardFixture.loadShippedConfiguration();
             LogCapture logs = LogCapture.forLogger(CarlosCsrfGuardFilter.class)) {
            MockHttpServletRequest request = scheduleRequest("GET");
            HttpSession activeSession = request.getSession(false);
            MockHttpServletResponse response = new MockHttpServletResponse();
            CsrfGuard guard = spy(fixture.guard());
            var tokens = spy(fixture.guard().getTokenService());
            var sessionKey = fixture.guard().getLogicalSessionExtractor().extract(request).getKey();
            var reached = new AtomicBoolean();
            doReturn(tokens).when(guard).getTokenService();
            doAnswer(_ -> {
                activeSession.invalidate();
                throw new IllegalArgumentException("FAKE token service fault");
            }).when(tokens).generateTokensIfAbsent(sessionKey, request.getMethod(), request.getRequestURI());

            try (MockedStatic<CsrfGuard> configured = mockStatic(CsrfGuard.class)) {
                configured.when(CsrfGuard::getInstance).thenReturn(guard);
                new CarlosCsrfGuardFilter().doFilter(request, response, (req, res) -> reached.set(true));
            }

            assertThat(reached).isFalse();
            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
            assertThat(logs.events()).singleElement().satisfies(event ->
                    assertThat(event.getLevel()).isEqualTo(Level.ERROR));
        }
    }

    @ParameterizedTest(name = "{0} {1}")
    @CsvSource({"GET, /logoutPage", "POST, /logout"})
    @DisplayName("should skip token generation for CSRF-exempt logout routes so clinicians can always sign out")
    void shouldSkipTokenGeneration_forLogoutRoutesWhenTokenServiceUnavailable(String method, String path) throws Exception {
        try (CsrfGuardFixture fixture = CsrfGuardFixture.loadShippedConfiguration()) {
            CsrfGuard guard = spy(fixture.guard());
            doThrow(new IllegalStateException("FAKE session store unavailable")).when(guard).getLogicalSessionExtractor();
            MockHttpServletRequest request = new MockHttpServletRequest(method, path);
            request.setServletPath(path);
            request.getSession();
            MockHttpServletResponse response = new MockHttpServletResponse();
            var reached = new AtomicBoolean();

            try (MockedStatic<CsrfGuard> configured = mockStatic(CsrfGuard.class)) {
                configured.when(CsrfGuard::getInstance).thenReturn(guard);
                new CarlosCsrfGuardFilter().doFilter(request, response, (req, res) -> reached.set(true));
            }

            assertThat(reached).as("logout route must proceed even when token generation is unavailable").isTrue();
            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
            verify(guard, never()).getLogicalSessionExtractor();
        }
    }

    private static MockHttpServletRequest scheduleRequest(String method) {
        MockHttpServletRequest request = new MockHttpServletRequest(method, "/schedule/DisplaySchedule");
        request.setServletPath("/schedule/DisplaySchedule");
        request.getSession();
        return request;
    }
}
