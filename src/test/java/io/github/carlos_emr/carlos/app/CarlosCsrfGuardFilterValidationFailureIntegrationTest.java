/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.concurrent.atomic.AtomicBoolean;

import io.github.carlos_emr.carlos.test.logging.LogCapture;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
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

    @Test
    void shouldLogFailureAndRenderTheValidatedRead_whenTokenGenerationFails() throws Exception {
        try (CsrfGuardFixture fixture = CsrfGuardFixture.loadShippedConfiguration();
             LogCapture logs = LogCapture.forLogger(CarlosCsrfGuardFilter.class)) {
            MockHttpServletRequest request = scheduleRequest("GET");
            MockHttpServletResponse response = new MockHttpServletResponse();
            CsrfGuard guard = spy(fixture.guard());
            var tokens = spy(fixture.guard().getTokenService());
            var sessionKey = fixture.guard().getLogicalSessionExtractor().extract(request).getKey();
            var failure = new IllegalStateException("FAKE token service failure");
            doReturn(tokens).when(guard).getTokenService();
            doThrow(failure).when(tokens).generateTokensIfAbsent(sessionKey, request.getMethod(), request.getRequestURI());

            try (MockedStatic<CsrfGuard> configured = mockStatic(CsrfGuard.class)) {
                configured.when(CsrfGuard::getInstance).thenReturn(guard);
                new CarlosCsrfGuardFilter().doFilter(request, response,
                        (req, res) -> res.getWriter().write("FAKE validated read"));
            }

            verify(tokens).generateTokensIfAbsent(sessionKey, request.getMethod(), request.getRequestURI());
            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
            assertThat(response.getContentAsString()).isEqualTo("FAKE validated read");
            assertThat(logs.events()).singleElement().satisfies(event -> {
                assertThat(event.getLevel()).isEqualTo(Level.ERROR);
                assertThat(event.getMessage().getFormattedMessage()).startsWith("Failed to generate CSRF tokens for validated GET request");
                assertThat(event.getThrown()).isSameAs(failure);
            });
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
    void shouldContinueTheValidatedRequest_whenGeneratingNewTokensFails() throws Exception {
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
                assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
                assertThat(reached).isTrue();
                org.mockito.Mockito.verify(guard).getLogicalSessionExtractor();
            }
        }
    }

    @Test
    @DisplayName("should continue a validated request if its session ends during token generation")
    void shouldContinueValidatedRequest_whenTokenGenerationFails() throws Exception {
        try (var _ = CsrfGuardFixture.loadShippedConfiguration();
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
        }
    }

    private static MockHttpServletRequest scheduleRequest(String method) {
        MockHttpServletRequest request = new MockHttpServletRequest(method, "/schedule/DisplaySchedule");
        request.setServletPath("/schedule/DisplaySchedule");
        request.getSession();
        return request;
    }
}
