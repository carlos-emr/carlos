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
package io.github.carlos_emr.carlos.webserv;

import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Unit tests for {@link LoopbackOnlyInInterceptor}, verifying loopback address
 * recognition and defense-in-depth refusal of requests carrying client-IP
 * forwarding headers.
 *
 * @since 2026-12-27
 */
@Tag("unit")
@Tag("security")
@DisplayName("LoopbackOnlyInInterceptor")
class LoopbackOnlyInInterceptorUnitTest {

    private final LoopbackOnlyInInterceptor interceptor = new LoopbackOnlyInInterceptor();

    @ParameterizedTest
    @ValueSource(strings = {"127.0.0.1", "127.0.0.42", "::1", "0:0:0:0:0:0:0:1", "::ffff:127.0.0.1"})
    @DisplayName("should allow direct loopback callers without forwarding headers")
    void shouldAllowDirectLoopback_withoutForwardingHeaders(String remoteAddr) {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/carlos/ws/SystemInfoService");
        request.setRemoteAddr(remoteAddr);
        request.addHeader("X-Forwarded-For", "   ");
        request.addHeader("X-Real-IP", "");
        request.addHeader("Forwarded", "  ");

        assertThatCode(() -> interceptor.handleMessage(request)).doesNotThrowAnyException();
    }

    @ParameterizedTest
    @ValueSource(strings = {"X-Forwarded-For", "X-Real-IP", "Forwarded"})
    @DisplayName("should refuse loopback callers when client forwarding headers are present")
    void shouldRefuseLoopback_whenClientForwardingHeaderPresent(String header) {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/carlos/ws/SystemInfoService");
        request.setRemoteAddr("127.0.0.1");
        request.addHeader(header, "203.0.113.42");

        assertThatThrownBy(() -> interceptor.handleMessage(request))
                .isInstanceOf(SoapRequestRejection.class)
                .satisfies(ex -> {
                    SoapRequestRejection rej = (SoapRequestRejection) ex;
                    org.assertj.core.api.Assertions.assertThat(rej.getStatusCode()).isEqualTo(HttpServletResponse.SC_FORBIDDEN);
                });
    }

    @Test
    @DisplayName("should refuse non-loopback, null, and malformed remote addresses")
    void shouldRefuseCaller_whenRemoteAddressNotLoopback() {
        for (String remoteAddr : new String[]{"192.0.2.42", null, "not-an-ip"}) {
            MockHttpServletRequest request = new MockHttpServletRequest("POST", "/carlos/ws/SystemInfoService");
            request.setRemoteAddr(remoteAddr);

            assertThatThrownBy(() -> interceptor.handleMessage(request))
                    .isInstanceOf(SoapRequestRejection.class);
        }
    }
}
