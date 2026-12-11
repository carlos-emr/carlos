/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.when;

import java.util.concurrent.atomic.AtomicBoolean;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedConstruction;
import org.owasp.csrfguard.CsrfValidator;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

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
        try (CsrfGuardFixture ignored = CsrfGuardFixture.loadShippedConfiguration();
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
    @DisplayName("should preserve a response already committed by a validation action")
    void shouldPreserveCommittedResponse_whenValidationRefuses() throws Exception {
        try (CsrfGuardFixture ignored = CsrfGuardFixture.loadShippedConfiguration();
             MockedConstruction<CsrfValidator> validators = mockConstruction(CsrfValidator.class,
                     (validator, context) -> when(validator.isValid(any(), any())).thenReturn(false))) {
            MockHttpServletRequest request = new MockHttpServletRequest("POST", "/tickler/addTickler");
            request.setServletPath("/tickler/addTickler");
            MockHttpServletResponse response = new MockHttpServletResponse();
            response.setStatus(409);
            response.flushBuffer();
            AtomicBoolean reached = new AtomicBoolean();

            new CarlosCsrfGuardFilter().doFilter(request, response, (req, res) -> reached.set(true));

            assertThat(validators.constructed()).hasSize(1);
            assertThat(reached).isFalse();
            assertThat(response.getStatus()).isEqualTo(409);
        }
    }

    @Test
    @DisplayName("should continue a validated request if its session ends during token generation")
    void shouldContinueValidatedRequest_whenTokenGenerationFails() throws Exception {
        try (CsrfGuardFixture ignored = CsrfGuardFixture.loadShippedConfiguration();
             MockedConstruction<CsrfValidator> validators = mockConstruction(CsrfValidator.class,
                     (validator, context) -> when(validator.isValid(any(), any())).thenReturn(true))) {
            MockHttpServletRequest request = new MockHttpServletRequest("POST", "/tickler/addTickler") {
                @Override
                public jakarta.servlet.http.HttpSession getSession(boolean create) {
                    throw new IllegalStateException("session ended after validation");
                }
            };
            request.setServletPath("/tickler/addTickler");
            MockHttpServletResponse response = new MockHttpServletResponse();
            AtomicBoolean reached = new AtomicBoolean();

            new CarlosCsrfGuardFilter().doFilter(request, response, (req, res) -> reached.set(true));

            assertThat(validators.constructed()).hasSize(1);
            assertThat(reached).isTrue();
            assertThat(response.getStatus()).isEqualTo(200);
        }
    }
}
