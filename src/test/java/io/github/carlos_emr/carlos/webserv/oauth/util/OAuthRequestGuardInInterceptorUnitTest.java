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
package io.github.carlos_emr.carlos.webserv.oauth.util;

import io.github.carlos_emr.carlos.webserv.rest.util.RestDispatchRequestWrapper;
import io.github.carlos_emr.carlos.webserv.rest.RestConfiguration;
import jakarta.servlet.http.HttpServletRequestWrapper;
import org.springframework.mock.web.DelegatingServletInputStream;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.webserv.oauth.OAuth1Exception;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

/**
 * Unit tests for {@link OAuthRequestGuardInInterceptor} (issues #6677 / #6854).
 *
 * @since 2026-12-06
 */
@Tag("unit")
@Tag("security")
@DisplayName("OAuthRequestGuardInInterceptor session and body bounds")
class OAuthRequestGuardInInterceptorUnitTest extends CarlosUnitTestBase {

    @Test
    void shouldBindEachValueOnce_whenDispatchingAReplayableForm() throws Exception {
        var request = new MockHttpServletRequest("POST", "/carlos/ws/rs/example");
        request.setContextPath("/carlos");
        request.setServletPath("/ws");
        request.setPathInfo("/rs/example");
        request.setContentType("application/x-www-form-urlencoded");
        request.addParameter("shared", "query");
        byte[] body = ("shared=one&shared=two" + "&item=value".repeat(129)).getBytes(StandardCharsets.UTF_8);
        request.setContent(body);
        var bound = OAuthRequestGuardInInterceptor.bindBoundedFormParameters(request, 65536, 256);
        var dispatch = RestDispatchRequestWrapper.wrap(new jakarta.servlet.http.HttpServletRequestWrapper(bound),
                java.util.Map.of());
        dispatch.validateForm();

        assertThat(dispatch.getParameterValues("shared")).containsExactly("query", "one", "two");
        assertThat(dispatch.getParameterValues("item")).hasSize(129).containsOnly("value");
        assertThat(dispatch.getInputStream().readAllBytes()).isEqualTo(body);
    }

    @Test
    @DisplayName("should guard the handshake before Spring MVC binds request entities")
    void shouldGuardBeforeDispatch() throws Exception {
        assertThat(RestConfiguration.classes("oauthEndpoints", "filters"))
                .containsExactly(OAuthRequestGuardInInterceptor.class.getName());
    }

    @Test
    @DisplayName("should reject unauthenticated POST /ws/oauth/authorize with HTTP 401 without reading body")
    void shouldRejectUnauthenticatedAuthorizePost_withHttp401() {
        OAuthRequestGuardInInterceptor interceptor = new OAuthRequestGuardInInterceptor();
        AtomicBoolean bodyRead = new AtomicBoolean();
        MockHttpServletRequest req = new MockHttpServletRequest("POST", "/carlos/ws/oauth/authorize");
        req.setContextPath("/carlos");
        req.setServletPath("/ws");
        req.setPathInfo("/oauth/authorize");
        MockHttpServletResponse res = new MockHttpServletResponse();
        var input = streaming(req, trackingStream(bodyRead));

        OAuth1Exception fault = catchThrowableOfType(() -> interceptor.filter(input, res), OAuth1Exception.class);

        assertThat(fault).isNotNull();
        assertThat(fault.getHttpCode()).isEqualTo(401);
        assertThat(fault).hasMessage("login_required");
        assertThat(req.getSession(false)).isNull();
        assertThat(bodyRead.get()).isFalse();
        assertThat(res.getHeader("Connection")).isEqualTo("close");
    }

    @Test
    @DisplayName("should reject POST /ws/oauth/authorize with blank user session attribute with HTTP 401")
    void shouldRejectAuthorizePost_whenSessionUserIsBlank() {
        OAuthRequestGuardInInterceptor interceptor = new OAuthRequestGuardInInterceptor();
        MockHttpServletRequest req = new MockHttpServletRequest("POST", "/carlos/ws/oauth/authorize");
        req.setContextPath("/carlos");
        req.setServletPath("/ws");
        req.setPathInfo("/oauth/authorize");
        MockHttpSession session = new MockHttpSession();
        session.setAttribute("user", "  ");
        req.setSession(session);
        var input = streaming(req, new ByteArrayInputStream("a=1".getBytes(StandardCharsets.UTF_8)));
        OAuth1Exception fault = catchThrowableOfType(() -> interceptor.filter(input, null), OAuth1Exception.class);

        assertThat(fault.getHttpCode()).isEqualTo(401);
    }

    @Test
    @DisplayName("should allow unauthenticated GET /ws/oauth/authorize to render consent page")
    void shouldAllowAnonymousAuthorizeGet_forConsentPage() {
        OAuthRequestGuardInInterceptor interceptor = new OAuthRequestGuardInInterceptor();
        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/carlos/ws/oauth/authorize");
        req.setContextPath("/carlos");
        req.setServletPath("/ws");
        req.setPathInfo("/oauth/authorize");
        assertThat(interceptor.filter(req, null)).isNotNull();
    }

    @Test
    @DisplayName("should reject declared oversized Content-Length on /ws/oauth/* with HTTP 413")
    void shouldRejectOversizedContentLength_withHttp413() {
        OAuthRequestGuardInInterceptor interceptor = new OAuthRequestGuardInInterceptor(64);
        AtomicBoolean bodyRead = new AtomicBoolean();
        MockHttpServletRequest req = authenticatedAuthorizePost();
        MockHttpServletResponse res = new MockHttpServletResponse();
        var input = streaming(req, trackingStream(bodyRead));
        req.addHeader("Content-Length", "65");

        OAuth1Exception fault = catchThrowableOfType(() -> interceptor.filter(input, res), OAuth1Exception.class);

        assertThat(fault.getHttpCode()).isEqualTo(413);
        assertThat(bodyRead.get()).isFalse();
        assertThat(res.getHeader("Connection")).isEqualTo("close");
    }

    @Test
    @DisplayName("should abort streamed POST /ws/oauth/authorize exceeding byte limit with OAuth1Exception 413")
    void shouldAbortOversizedChunkedAuthorizeBody_withHttp413() {
        OAuthRequestGuardInInterceptor interceptor = new OAuthRequestGuardInInterceptor(64);
        MockHttpServletRequest req = authenticatedAuthorizePost();
        MockHttpServletResponse res = new MockHttpServletResponse();
        var input = streaming(req, new ByteArrayInputStream("x".repeat(200).getBytes(StandardCharsets.UTF_8)));
        OAuth1Exception ex = catchThrowableOfType(() -> interceptor.filter(input, res), OAuth1Exception.class);
        assertThat(ex).isNotNull();
        assertThat(ex.getHttpCode()).isEqualTo(413);
        assertThat(res.getHeader("Connection")).isEqualTo("close");
    }

    @Test
    @DisplayName("should reject oversized chunked form POST to /ws/oauth/initiate with HTTP 413")
    void shouldRejectOversizedChunkedInitiateFormPost_withHttp413() {
        OAuthRequestGuardInInterceptor interceptor = new OAuthRequestGuardInInterceptor(64);
        MockHttpServletRequest req = new MockHttpServletRequest("POST", "/carlos/ws/oauth/initiate");
        req.setContextPath("/carlos");
        req.setServletPath("/ws");
        req.setPathInfo("/oauth/initiate");
        req.setContentType("application/x-www-form-urlencoded");
        MockHttpServletResponse res = new MockHttpServletResponse();
        var input = streaming(req, new ByteArrayInputStream("k=".concat("v".repeat(200)).getBytes(StandardCharsets.UTF_8)));
        OAuth1Exception fault = catchThrowableOfType(() -> interceptor.filter(input, res), OAuth1Exception.class);

        assertThat(fault).isNotNull();
        assertThat(fault.getHttpCode()).isEqualTo(413);
        assertThat(res.getHeader("Connection")).isEqualTo("close");
    }

    @Test
    @DisplayName("should preserve merged query and bounded form parameters on HTTP_REQUEST for /ws/oauth/initiate")
    void shouldPreserveBoundedFormParameters_onInitiateFormPost() throws Exception {
        OAuthRequestGuardInInterceptor interceptor = new OAuthRequestGuardInInterceptor(1024, 16);
        MockHttpServletRequest req = new MockHttpServletRequest("POST", "/carlos/ws/oauth/initiate");
        req.setContextPath("/carlos");
        req.setServletPath("/ws");
        req.setPathInfo("/oauth/initiate");
        req.setContentType("application/x-www-form-urlencoded; charset=UTF-8");
        req.addParameter("shared", "fromQuery");
        byte[] body = "oauth_consumer_key=ck&shared=fromBody&scope=demographic.read%20provider.read"
                .getBytes(StandardCharsets.UTF_8);
        req.setContent(body);
        HttpServletRequest wrapped = interceptor.filter(req, null);

        assertThat(wrapped).isNotSameAs(req);
        assertThat(wrapped.getParameter("oauth_consumer_key")).isEqualTo("ck");
        assertThat(wrapped.getParameter("scope")).isEqualTo("demographic.read provider.read");
        assertThat(wrapped.getParameterValues("shared")).containsExactly("fromQuery", "fromBody");
        assertThat(Collections.list(wrapped.getParameterNames()))
                .containsExactly("shared", "oauth_consumer_key", "scope");
        assertThat(wrapped.getParameterMap()).containsKeys("shared", "oauth_consumer_key", "scope");
        assertThat(wrapped.getInputStream().readAllBytes()).isEqualTo(body);
    }

    @Test
    @DisplayName("should reject form POST to /ws/oauth/token exceeding maxFormParameters with HTTP 413")
    void shouldRejectExcessFormParameters_onTokenFormPost() {
        OAuthRequestGuardInInterceptor interceptor = new OAuthRequestGuardInInterceptor(1024, 2);
        MockHttpServletRequest req = new MockHttpServletRequest("POST", "/carlos/ws/oauth/token");
        req.setContextPath("/carlos");
        req.setServletPath("/ws");
        req.setPathInfo("/oauth/token");
        req.setContentType("application/x-www-form-urlencoded");
        byte[] body = "a=1&b=2&c=3".getBytes(StandardCharsets.UTF_8);
        var input = streaming(req, new ByteArrayInputStream(body));
        OAuth1Exception fault = catchThrowableOfType(() -> interceptor.filter(input, null), OAuth1Exception.class);

        assertThat(fault).isNotNull();
        assertThat(fault.getHttpCode()).isEqualTo(413);
    }

    @Test
    @DisplayName("should reject malformed percent-encoding in form POST body with HTTP 400")
    void shouldRejectMalformedFormEncoding_withHttp400() {
        OAuthRequestGuardInInterceptor interceptor = new OAuthRequestGuardInInterceptor(1024, 16);
        MockHttpServletRequest req = new MockHttpServletRequest("POST", "/carlos/ws/oauth/token");
        req.setContextPath("/carlos");
        req.setServletPath("/ws");
        req.setPathInfo("/oauth/token");
        req.setContentType("application/x-www-form-urlencoded");
        byte[] body = "oauth_token=%ZZ".getBytes(StandardCharsets.UTF_8);
        var input = streaming(req, new ByteArrayInputStream(body));
        OAuth1Exception fault = catchThrowableOfType(() -> interceptor.filter(input, null), OAuth1Exception.class);

        assertThat(fault).isNotNull();
        assertThat(fault.getHttpCode()).isEqualTo(400);
    }

    @Test
    @DisplayName("should allow authenticated POST /ws/oauth/authorize within byte limit")
    void shouldAllowAuthenticatedAuthorizePost_whenBodyWithinLimit() throws Exception {
        OAuthRequestGuardInInterceptor interceptor = new OAuthRequestGuardInInterceptor(256);
        byte[] body = "oauth_token=t&session_authenticity_token=n&oauthDecision=allow".getBytes(StandardCharsets.UTF_8);
        MockHttpServletRequest req = authenticatedAuthorizePost();
        req.setContent(body);
        HttpServletRequest wrapped = interceptor.filter(req, null);

        assertThat(wrapped.getInputStream().readAllBytes()).isEqualTo(body);
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.NullSource
    @org.junit.jupiter.params.provider.ValueSource(strings = {"application/json", "application/x-www-form-urlencoded"})
    @DisplayName("should convert malformed query parameter errors to OAuth1Exception 400 invalid_request")
    void shouldConvertMalformedQueryParameters_toHttp400InvalidRequest(String contentType) {
        OAuthRequestGuardInInterceptor interceptor = new OAuthRequestGuardInInterceptor(1024, 16);
        MockHttpServletRequest req = new MockHttpServletRequest("POST", "/carlos/ws/oauth/token");
        req.setContextPath("/carlos");
        req.setServletPath("/ws");
        req.setPathInfo("/oauth/token");
        req.setContentType(contentType);
        HttpServletRequest malformed = new HttpServletRequestWrapper(req) {
            @Override
            public java.util.Map<String, String[]> getParameterMap() {
                throw new org.apache.tomcat.util.http.InvalidParameterException("bad % encoding");
            }
        };

        OAuth1Exception fault = catchThrowableOfType(() -> interceptor.filter(malformed, null), OAuth1Exception.class);
        assertThat(fault).isNotNull();
        assertThat(fault.getHttpCode()).isEqualTo(400);
        assertThat(fault).hasMessage("invalid_request");

        HttpServletRequest unexpected = new HttpServletRequestWrapper(req) {
            @Override
            public java.util.Map<String, String[]> getParameterMap() {
                throw new IllegalStateException("unrelated");
            }
        };
        assertThat(catchThrowableOfType(() -> interceptor.filter(unexpected, null), IllegalStateException.class))
                .hasMessage("unrelated");
    }

    private static MockHttpServletRequest authenticatedAuthorizePost() {
        MockHttpServletRequest req = new MockHttpServletRequest("POST", "/carlos/ws/oauth/authorize");
        req.setContextPath("/carlos");
        req.setServletPath("/ws");
        req.setPathInfo("/oauth/authorize");
        req.setContentType("application/x-www-form-urlencoded");
        MockHttpSession session = new MockHttpSession();
        session.setAttribute("user", "999998");
        req.setSession(session);
        return req;
    }

    private static HttpServletRequest streaming(MockHttpServletRequest req, InputStream body) {
        return new HttpServletRequestWrapper(req) {
            @Override public int getContentLength() { return -1; }
            @Override public long getContentLengthLong() { return -1; }
            @Override public jakarta.servlet.ServletInputStream getInputStream() {
                return new DelegatingServletInputStream(body);
            }
        };
    }

    private static InputStream trackingStream(AtomicBoolean readFlag) {
        return new InputStream() {
            @Override
            public int read() {
                readFlag.set(true);
                return -1;
            }
        };
    }
}
