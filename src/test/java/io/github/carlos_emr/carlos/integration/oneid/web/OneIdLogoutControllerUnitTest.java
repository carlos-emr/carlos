/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.oneid.web;

import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.ParameterizedTest;
import java.util.stream.Stream;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdFeatureAvailability;
import io.github.carlos_emr.carlos.integration.oneid.filter.OneIdProtocolBoundaryFilter;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdLogoutService;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.nio.charset.StandardCharsets;

import static org.mockito.ArgumentMatchers.isNull;
import static org.junit.jupiter.params.provider.Arguments.arguments;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.providerOf;

/**
 * Unit tests for {@link OneIdBackchannelLogoutController}, including captured form-body
 * token extraction, duplicate/malformed body rejection, and allowlisted JSON responses.
 *
 * @since 2026-12-27
 */
@Tag("unit")
@Tag("security")
@DisplayName("Logout notice of ONE ID")
class OneIdLogoutControllerUnitTest {

    private static MockHttpServletResponse send(OneIdFeatureAvailability availability, OneIdLogoutService endings,
            MockHttpServletRequest request) throws Exception {
        try (PageServletFixture pages = PageServletFixture.with(mock(SecurityInfoManager.class),
                OneIdLogoutController.class,
                () -> new OneIdLogoutController(availability, providerOf(endings), providerOf(null)))) {
            request.setContextPath("/carlos");
            request.setServletPath("/oneId/backchannelLogout");
            return pages.send(request);
        }
    }

    @Test
    @DisplayName("should reject non-POST methods with 405 and Allow POST header")
    void shouldRejectNonPostMethod_with405() throws Exception {
        OneIdFeatureAvailability availability = mock(OneIdFeatureAvailability.class);
        OneIdLogoutService service = mock(OneIdLogoutService.class);
        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/carlos/oneId/backchannelLogout");

        MockHttpServletResponse resp = send(availability, service, req);

        assertThat(resp.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        assertThat(resp.getHeader("Allow")).isEqualTo("POST");
        verifyNoInteractions(service);
    }

    @Test
    @DisplayName("should return unavailable response outside Ontario billing region")
    void shouldReturnUnavailable_whenOutsideOntario() throws Exception {
        OneIdFeatureAvailability availability = new OneIdFeatureAvailability(() -> "BC");
        OneIdLogoutService service = mock(OneIdLogoutService.class);
        MockHttpServletRequest req = new MockHttpServletRequest("POST", "/carlos/oneId/backchannelLogout");

        MockHttpServletResponse resp = send(availability, service, req);

        assertThat(resp.getStatus()).isEqualTo(HttpServletResponse.SC_NOT_FOUND);
        verifyNoInteractions(service);
    }

    @Test
    @DisplayName("should extract logout_token from filter-captured form body attribute and return 200 ok")
    void shouldExtractLogoutToken_fromCapturedFormBodyAttribute() throws Exception {
        OneIdFeatureAvailability availability = new OneIdFeatureAvailability(() -> "ON");
        OneIdLogoutService service = mock(OneIdLogoutService.class);
        when(service.handleBackchannelLogout("hdr.pay.sig", "198.51.100.7"))
                .thenReturn(new OneIdLogoutService.BackchannelLogoutOutcome(200, null));

        MockHttpServletRequest req = new MockHttpServletRequest("POST", "/carlos/oneId/backchannelLogout");
        req.setRemoteAddr("198.51.100.7");
        req.setAttribute(
                OneIdProtocolBoundaryFilter.ATTR_CAPTURED_BACKCHANNEL_LOGOUT_BODY,
                "extra=ignored&logout_token=hdr.pay.sig&".getBytes(StandardCharsets.UTF_8));

        MockHttpServletResponse resp = send(availability, service, req);

        verify(service).handleBackchannelLogout("hdr.pay.sig", "198.51.100.7");
        assertThat(resp.getStatus()).isEqualTo(200);
        assertThat(resp.getContentType()).startsWith("application/json");
        assertThat(resp.getContentAsString()).isEqualTo("{\"status\":\"ok\"}");
    }

    @Test
    @DisplayName("should fall back to getParameter when boundary filter attribute is absent and map error codes")
    void shouldFallbackToGetParameter_andEmitAllowlistedErrorJson() throws Exception {
        OneIdFeatureAvailability availability = new OneIdFeatureAvailability(() -> "ON");
        OneIdLogoutService service = mock(OneIdLogoutService.class);
        for (String code : new String[]{"maintenance_active", "backchannel_logout_disabled", "invalid_logout_token", "other", null}) {
            when(service.handleBackchannelLogout(eq("tok"), any()))
                    .thenReturn(new OneIdLogoutService.BackchannelLogoutOutcome(400, code));
            MockHttpServletRequest req = new MockHttpServletRequest("POST", "/carlos/oneId/backchannelLogout");
            req.setParameter("logout_token", "tok");

            MockHttpServletResponse resp = send(availability, service, req);

            assertThat(resp.getStatus()).isEqualTo(400);
            String expected = (code == null || "other".equals(code))
                    ? "{\"error\":\"invalid_request\"}"
                    : "{\"error\":\"" + code + "\"}";
            assertThat(resp.getContentAsString()).isEqualTo(expected);
        }
    }

    /** Bodies in which CARLOS finds no single token. */
    static Stream<Arguments> bodiesWithoutOneToken() {
        return Stream.of(arguments("empty", new byte[0]),
                arguments("too long", new byte[OneIdProtocolBoundaryFilter.MAX_BACKCHANNEL_LOGOUT_BYTES + 1]),
                arguments("not UTF-8", new byte[] {(byte) 0xFF, (byte) 0xFE}),
                arguments("bad percent encoding", bytes("logout_token=%ZZ")),
                arguments("two tokens", bytes("logout_token=one&logout_token=two")),
                arguments("no token", bytes("barekey&other=val")));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("bodiesWithoutOneToken")
    @DisplayName("should pass on no token when the body is invalid or names it twice")
    void shouldPassOnNoToken_whenTheBodyIsInvalid(String name, byte[] body) throws Exception {
        OneIdLogoutService service = mock(OneIdLogoutService.class);
        when(service.handleBackchannelLogout(any(), any()))
                .thenReturn(new OneIdLogoutService.BackchannelLogoutOutcome(400, "invalid_logout_token"));
        MockHttpServletRequest req = new MockHttpServletRequest("POST", "/carlos/oneId/backchannelLogout");
        req.setAttribute(OneIdProtocolBoundaryFilter.ATTR_CAPTURED_BACKCHANNEL_LOGOUT_BODY, body);

        MockHttpServletResponse resp = send(new OneIdFeatureAvailability(() -> "ON"), service, req);

        assertThat(resp.getStatus()).isEqualTo(400);
        verify(service).handleBackchannelLogout(isNull(), any());
    }

    private static byte[] bytes(String body) {
        return body.getBytes(StandardCharsets.UTF_8);
    }

    @Test
    @DisplayName("should return 429 with Retry-After header and rate_limited error JSON when throttled")
    void shouldReturnTooManyRequests_whenRateLimited() throws Exception {
        OneIdFeatureAvailability availability = new OneIdFeatureAvailability(() -> "ON");
        OneIdLogoutService service = mock(OneIdLogoutService.class);
        when(service.handleBackchannelLogout(eq("tok"), any()))
                .thenReturn(new OneIdLogoutService.BackchannelLogoutOutcome(429, "rate_limited"));

        MockHttpServletRequest req = new MockHttpServletRequest("POST", "/carlos/oneId/backchannelLogout");
        req.setParameter("logout_token", "tok");

        MockHttpServletResponse resp = send(availability, service, req);

        assertThat(resp.getStatus()).isEqualTo(429);
        assertThat(resp.getHeader("Retry-After")).isEqualTo("60");
        assertThat(resp.getContentAsString()).isEqualTo("{\"error\":\"rate_limited\"}");
    }
}
