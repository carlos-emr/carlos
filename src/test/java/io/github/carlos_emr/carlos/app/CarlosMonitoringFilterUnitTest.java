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

import java.lang.reflect.Method;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/**
 * Unit tests for the fail-safe JSP-timing resolution in {@link CarlosMonitoringFilter}: whatever
 * happens to JavaMelody's package-private {@code JspWrapper}, the filter passes the original
 * request through and never falls back to JavaMelody's body-reading payload wrapper (#6854).
 *
 * @since 2026-12-07
 */
@Tag("unit")
@Tag("security")
@Tag("filter")
@DisplayName("CarlosMonitoringFilter JSP timing fail-safe")
class CarlosMonitoringFilterUnitTest {

    private final MockHttpServletRequest request = new MockHttpServletRequest("GET", "/carlos/provider/providercontrol");
    private final MockHttpServletResponse response = new MockHttpServletResponse();

    @Test
    @DisplayName("should report no JspWrapper class when the loader cannot see JavaMelody")
    void shouldReturnNoClass_whenJavaMelodyMissing() {
        // A loader with only the bootstrap classes stands in for a WAR without JavaMelody.
        ClassLoader withoutJavaMelody = new ClassLoader(null) { };

        assertThat(CarlosMonitoringFilter.loadJavaMelodyJspWrapper(withoutJavaMelody)).isNull();
    }

    @Test
    @DisplayName("should disable JSP timing when the JavaMelody class is missing")
    void shouldReturnNoFactory_whenClassMissing() {
        assertThat(CarlosMonitoringFilter.resolveJspTimingWrapper(null)).isNull();
    }

    @Test
    @DisplayName("should disable JSP timing when the class has no factory method")
    void shouldReturnNoFactory_whenMethodMissing() {
        assertThat(CarlosMonitoringFilter.resolveJspTimingWrapper(NoFactory.class)).isNull();
    }

    @Test
    @DisplayName("should disable JSP timing when the factory is no longer static")
    void shouldReturnNoFactory_whenFactoryNotStatic() {
        assertThat(CarlosMonitoringFilter.resolveJspTimingWrapper(InstanceFactory.class)).isNull();
    }

    @Test
    @DisplayName("should disable JSP timing when the factory no longer returns a request")
    void shouldReturnNoFactory_whenFactoryReturnsOtherType() {
        assertThat(CarlosMonitoringFilter.resolveJspTimingWrapper(WrongReturnFactory.class)).isNull();
    }

    @Test
    @DisplayName("should pass the request through when no factory was resolved")
    void shouldPassRequestThrough_whenFactoryAbsent() {
        assertThat(CarlosMonitoringFilter.applyJspTimingWrapper(null, request, response)).isSameAs(request);
    }

    @Test
    @DisplayName("should return the decorated request from a working factory")
    void shouldReturnDecoratedRequest_withWorkingFactory() {
        Method factory = CarlosMonitoringFilter.resolveJspTimingWrapper(DecoratingFactory.class);

        HttpServletRequest wrapped = CarlosMonitoringFilter.applyJspTimingWrapper(factory, request, response);

        assertThat(wrapped).isInstanceOf(HttpServletRequestWrapper.class);
        assertThat(((HttpServletRequestWrapper) wrapped).getRequest()).isSameAs(request);
    }

    @Test
    @DisplayName("should pass the request through when the factory returns null")
    void shouldPassRequestThrough_whenFactoryReturnsNull() {
        Method factory = CarlosMonitoringFilter.resolveJspTimingWrapper(NullFactory.class);

        assertThat(CarlosMonitoringFilter.applyJspTimingWrapper(factory, request, response)).isSameAs(request);
    }

    @Test
    @DisplayName("should pass the request through when the factory throws")
    void shouldPassRequestThrough_whenFactoryThrows() {
        Method factory = CarlosMonitoringFilter.resolveJspTimingWrapper(ThrowingFactory.class);

        assertThat(CarlosMonitoringFilter.applyJspTimingWrapper(factory, request, response)).isSameAs(request);
    }

    @Test
    @DisplayName("should pass the request through when the factory is not accessible")
    void shouldPassRequestThrough_whenFactoryInaccessible() throws Exception {
        Method inaccessible = PrivateFactory.class.getDeclaredMethod("createHttpRequestWrapper",
                HttpServletRequest.class, HttpServletResponse.class);

        assertThat(CarlosMonitoringFilter.applyJspTimingWrapper(inaccessible, request, response)).isSameAs(request);
    }

    @Test
    @DisplayName("should recognize only static asset extensions for monitoring bypass")
    void shouldRecognizeStaticAssets_forMonitoringBypass() {
        assertThat(CarlosMonitoringFilter.isStaticAssetRequest("/carlos/css/encounterStyles.css")).isTrue();
        assertThat(CarlosMonitoringFilter.isStaticAssetRequest("/carlos/js/select.JS;jsessionid=ABC")).isTrue();
        assertThat(CarlosMonitoringFilter.isStaticAssetRequest("/carlos/images/logo.PNG;jsessionid=123")).isTrue();
        assertThat(CarlosMonitoringFilter.isStaticAssetRequest("/carlos/fonts/icon.woff2")).isTrue();
        assertThat(CarlosMonitoringFilter.isStaticAssetRequest("/carlos/a.css;v=1/action")).isFalse();
        assertThat(CarlosMonitoringFilter.isStaticAssetRequest("/carlos/dir.css/")).isFalse();
        assertThat(CarlosMonitoringFilter.isStaticAssetRequest("/carlos/file.")).isFalse();
        assertThat(CarlosMonitoringFilter.isStaticAssetRequest("/carlos/config.properties")).isFalse();
        assertThat(CarlosMonitoringFilter.isStaticAssetRequest("/carlos/monitoring")).isFalse();
        assertThat(CarlosMonitoringFilter.isStaticAssetRequest("/carlos/provider/providercontrol")).isFalse();
        assertThat(CarlosMonitoringFilter.isStaticAssetRequest("/carlos/oneId/login")).isFalse();
        assertThat(CarlosMonitoringFilter.isStaticAssetRequest("/carlos/casemgmt/ViewNewEncounterLayoutJs")).isFalse();
        assertThat(CarlosMonitoringFilter.isStaticAssetRequest(null)).isFalse();
        assertThat(CarlosMonitoringFilter.isStaticAssetRequest("")).isFalse();
    }

    @Test
    @DisplayName("should bypass JavaMelody doFilter directly for static asset requests")
    void shouldBypassMonitoring_forStaticAssetRequests() throws Exception {
        CarlosMonitoringFilter filter = new CarlosMonitoringFilter();
        MockHttpServletRequest cssRequest = new MockHttpServletRequest("GET", "/carlos/css/encounterStyles.css");
        MockHttpServletResponse cssResponse = new MockHttpServletResponse();
        boolean[] chainInvoked = {false};

        filter.doFilter(cssRequest, cssResponse, (req, res) -> {
            assertThat(req).isSameAs(cssRequest);
            assertThat(res).isSameAs(cssResponse);
            chainInvoked[0] = true;
        });

        assertThat(chainInvoked[0]).isTrue();

        jakarta.servlet.ServletRequest nonHttpRequest = org.mockito.Mockito.mock(jakarta.servlet.ServletRequest.class);
        boolean[] nonHttpChainInvoked = {false};
        filter.doFilter(nonHttpRequest, cssResponse, (req, res) -> nonHttpChainInvoked[0] = true);
        assertThat(nonHttpChainInvoked[0]).isTrue();
    }

    @Test
    @DisplayName("should bypass JavaMelody for ONE ID, FHIR, OAuth2, Mobile, and discovery routes")
    void shouldBypassMonitoring_forSensitiveProtocolRoutes() throws Exception {
        CarlosMonitoringFilter filter = new CarlosMonitoringFilter();
        for (String path : new String[]{
                "/oneId/callback",
                "/fhir/r4",
                "/fhir/r4/Patient",
                "/oauth2/token",
                "/mobile/v1/me",
                "/.well-known/oauth-authorization-server"}) {
            MockHttpServletRequest req = new MockHttpServletRequest("GET", "/carlos" + path);
            req.setContextPath("/carlos");
            req.setServletPath(path);
            MockHttpServletResponse res = new MockHttpServletResponse();
            boolean[] chainInvoked = {false};

            filter.doFilter(req, res, (r, s) -> chainInvoked[0] = true);

            assertThat(chainInvoked[0]).as("path %s should bypass JavaMelody", path).isTrue();
        }
    }

    @Test
    @DisplayName("should refuse loopback /monitoring carrying client forwarding headers while preserving X-Forwarded-Proto and non-proxied access")
    void shouldRefuseLoopbackMonitoring_whenClientForwardingHeadersPresent() throws Exception {
        CarlosMonitoringFilter filter = new CarlosMonitoringFilter();
        org.springframework.mock.web.MockFilterConfig disabledConfig = new org.springframework.mock.web.MockFilterConfig();
        disabledConfig.addInitParameter("disabled", "true");
        filter.init(disabledConfig);

        // Each client-IP forwarding header on loopback /monitoring must be refused with 403.
        for (String header : new String[]{"X-Forwarded-For", "X-Real-IP", "Forwarded"}) {
            MockHttpServletRequest req = new MockHttpServletRequest("GET", "/carlos/monitoring");
            req.setContextPath("/carlos");
            req.setServletPath("/monitoring");
            req.setRemoteAddr("127.0.0.1");
            req.addHeader(header, "203.0.113.5");
            MockHttpServletResponse res = new MockHttpServletResponse();
            boolean[] chainInvoked = {false};

            filter.doFilter(req, res, (r, s) -> chainInvoked[0] = true);

            assertThat(chainInvoked[0]).as("header %s must block loopback /monitoring", header).isFalse();
            assertThat(res.getStatus()).isEqualTo(HttpServletResponse.SC_FORBIDDEN);
        }

        // Blank forwarding headers and X-Forwarded-Proto alone on loopback /monitoring must pass to super.doFilter.
        MockHttpServletRequest protoOnly = new MockHttpServletRequest("GET", "/carlos/monitoring");
        protoOnly.setContextPath("/carlos");
        protoOnly.setServletPath("/monitoring");
        protoOnly.setRemoteAddr("::1");
        protoOnly.addHeader("X-Forwarded-Proto", "https");
        protoOnly.addHeader("X-Forwarded-For", "   ");
        MockHttpServletResponse protoResp = new MockHttpServletResponse();
        boolean[] protoChain = {false};
        filter.doFilter(protoOnly, protoResp, (r, s) -> protoChain[0] = true);
        assertThat(protoChain[0]).isTrue();

        // Non-loopback, null, and malformed remoteAddr on /monitoring pass through to JavaMelody's own allowlist.
        for (String addr : new String[]{"192.0.2.10", null, "not-an-ip"}) {
            MockHttpServletRequest req = new MockHttpServletRequest("GET", "/carlos/monitoring");
            req.setContextPath("/carlos");
            req.setServletPath("/monitoring");
            req.setRemoteAddr(addr);
            req.addHeader("X-Forwarded-For", "203.0.113.5");
            MockHttpServletResponse res = new MockHttpServletResponse();
            boolean[] chainInvoked = {false};
            filter.doFilter(req, res, (r, s) -> chainInvoked[0] = true);
            assertThat(chainInvoked[0]).isTrue();
        }

        // Non-/monitoring route on loopback with forwarding headers passes through normally.
        MockHttpServletRequest nonMon = new MockHttpServletRequest("GET", "/carlos/provider/providercontrol");
        nonMon.setContextPath("/carlos");
        nonMon.setServletPath("/provider/providercontrol");
        nonMon.setRemoteAddr("127.0.0.1");
        nonMon.addHeader("X-Forwarded-For", "203.0.113.5");
        MockHttpServletResponse nonMonResp = new MockHttpServletResponse();
        boolean[] nonMonChain = {false};
        filter.doFilter(nonMon, nonMonResp, (r, s) -> nonMonChain[0] = true);
        assertThat(nonMonChain[0]).isTrue();
    }

    static final class NoFactory {
    }

    static final class InstanceFactory {
        HttpServletRequest createHttpRequestWrapper(HttpServletRequest request, HttpServletResponse response) {
            return request;
        }
    }

    static final class WrongReturnFactory {
        static Object createHttpRequestWrapper(HttpServletRequest request, HttpServletResponse response) {
            return request;
        }
    }

    static final class DecoratingFactory {
        static HttpServletRequest createHttpRequestWrapper(HttpServletRequest request, HttpServletResponse response) {
            return new HttpServletRequestWrapper(request);
        }
    }

    static final class NullFactory {
        static HttpServletRequest createHttpRequestWrapper(HttpServletRequest request, HttpServletResponse response) {
            return null;
        }
    }

    static final class ThrowingFactory {
        static HttpServletRequest createHttpRequestWrapper(HttpServletRequest request, HttpServletResponse response) {
            throw new IllegalStateException("synthetic JavaMelody failure");
        }
    }

    static final class PrivateFactory {
        private static HttpServletRequest createHttpRequestWrapper(HttpServletRequest request,
                                                                   HttpServletResponse response) {
            return request;
        }
    }
}
