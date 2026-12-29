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

import io.github.carlos_emr.carlos.integration.oneid.config.OneIdFeatureAvailability;
import io.github.carlos_emr.carlos.integration.oneid.filter.OneIdProtocolBoundaryFilter;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdLogoutService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.nio.charset.StandardCharsets;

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
@DisplayName("OneIdBackchannelLogoutController")
class OneIdBackchannelLogoutControllerUnitTest {

    private static OneIdBackchannelLogoutController newAction(
            OneIdFeatureAvailability availability,
            OneIdLogoutService logoutService,
            HttpServletRequest req,
            HttpServletResponse resp) {
        return new OneIdBackchannelLogoutController(availability, providerOf(logoutService)) {
            @Override
            protected HttpServletRequest request() {
                return req;
            }

            @Override
            protected HttpServletResponse response() {
                return resp;
            }
        };
    }

    @Test
    @DisplayName("should reject non-POST methods with 405 and Allow POST header")
    void shouldRejectNonPostMethod_with405() throws Exception {
        OneIdFeatureAvailability availability = mock(OneIdFeatureAvailability.class);
        OneIdLogoutService service = mock(OneIdLogoutService.class);
        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/carlos/oneId/backchannelLogout");
        MockHttpServletResponse resp = new MockHttpServletResponse();

        newAction(availability, service, req, resp).execute();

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
        MockHttpServletResponse resp = new MockHttpServletResponse();

        newAction(availability, service, req, resp).execute();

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
        MockHttpServletResponse resp = new MockHttpServletResponse();

        newAction(availability, service, req, resp).execute();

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
            MockHttpServletResponse resp = new MockHttpServletResponse();

            newAction(availability, service, req, resp).execute();

            assertThat(resp.getStatus()).isEqualTo(400);
            String expected = (code == null || "other".equals(code))
                    ? "{\"error\":\"invalid_request\"}"
                    : "{\"error\":\"" + code + "\"}";
            assertThat(resp.getContentAsString()).isEqualTo(expected);
        }
    }

    @Test
    @DisplayName("should reject empty, oversized, malformed UTF-8, bad percent-encoding, and duplicate logout_token bodies")
    void shouldReturnNull_whenCapturedBodyIsInvalidOrDuplicate() {
        assertThat(OneIdBackchannelLogoutController.parseLogoutTokenFromFormBody(null)).isNull();
        assertThat(OneIdBackchannelLogoutController.parseLogoutTokenFromFormBody(new byte[0])).isNull();
        assertThat(OneIdBackchannelLogoutController.parseLogoutTokenFromFormBody(
                new byte[OneIdProtocolBoundaryFilter.MAX_BACKCHANNEL_LOGOUT_BYTES + 1])).isNull();
        assertThat(OneIdBackchannelLogoutController.parseLogoutTokenFromFormBody(
                new byte[]{(byte) 0xFF, (byte) 0xFE})).isNull();
        assertThat(OneIdBackchannelLogoutController.parseLogoutTokenFromFormBody(
                "logout_token=%ZZ".getBytes(StandardCharsets.UTF_8))).isNull();
        assertThat(OneIdBackchannelLogoutController.parseLogoutTokenFromFormBody(
                "logout_token=one&logout_token=two".getBytes(StandardCharsets.UTF_8))).isNull();
        assertThat(OneIdBackchannelLogoutController.parseLogoutTokenFromFormBody(
                "barekey&other=val".getBytes(StandardCharsets.UTF_8))).isNull();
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
        MockHttpServletResponse resp = new MockHttpServletResponse();

        newAction(availability, service, req, resp).execute();

        assertThat(resp.getStatus()).isEqualTo(429);
        assertThat(resp.getHeader("Retry-After")).isEqualTo("60");
        assertThat(resp.getContentAsString()).isEqualTo("{\"error\":\"rate_limited\"}");
    }
}
