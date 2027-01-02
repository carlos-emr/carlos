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

import io.github.carlos_emr.CarlosProperties;
import jakarta.servlet.Filter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import net.bull.javamelody.internal.model.Counter;
import net.bull.javamelody.internal.model.CounterRequest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockFilterConfig;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockServletContext;

import java.io.IOException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Integration tests for {@link CarlosMonitoringFilter} and the reordered pre-monitoring edge
 * filter chain ({@link XforwardHeaderFilter} -> {@link RateLimitFilter} ->
 * {@link CanonicalRequestPathFilter} -> {@link CarlosMonitoringFilter}) (issues #6588 / #6854).
 *
 * <p>Verifies that:</p>
 * <ul>
 *   <li>SOAP XML ({@code application/soap+xml}, {@code text/xml} + {@code SOAPAction}) and
 *       GWT-RPC ({@code text/x-gwt-rpc}) POST streams are never read, marked, or buffered by
 *       JavaMelody;</li>
 *   <li>Rate-limited (429) and non-canonical (400) requests never reach monitoring;</li>
 *   <li>JavaMelody's {@code /monitoring} {@code allowed-addr-pattern} evaluates the real client
 *       IP resolved by {@link XforwardHeaderFilter} rather than the loopback proxy address.</li>
 *   <li>A session that ends while JavaMelody notes its user does not fail the finished page (#6897).</li>
 * </ul>
 *
 * @since 2026-12-06
 */
@Tag("integration")
@Tag("security")
@Tag("filter")
@DisplayName("CarlosMonitoringFilter ordering and non-buffering behavior")
class CarlosMonitoringFilterIntegrationTest {

    @TempDir
    Path tempDir;

    private CarlosMonitoringFilter monitoringFilter;
    private HttpServletRequest requestOfJavaMelody;
    private XforwardHeaderFilter xforwardHeaderFilter;
    private RateLimitFilter rateLimitFilter;
    private CanonicalRequestPathFilter canonicalRequestPathFilter;

    private String prevTrustedProxies;
    private String prevRateLimitEnabled;
    private String prevRateLimitMode;
    private String prevRateLimitDefault;
    private String prevRateLimitWindow;
    private String prevRateLimitExempt;

    @BeforeEach
    void setUp() throws Exception {
        CarlosProperties props = CarlosProperties.getInstance();
        prevTrustedProxies = props.getProperty("WAF_TRUSTED_PROXY_IPS");
        prevRateLimitEnabled = props.getProperty("WAF_RATE_LIMIT_ENABLED");
        prevRateLimitMode = props.getProperty("WAF_RATE_LIMIT_MODE");
        prevRateLimitDefault = props.getProperty("WAF_RATE_LIMIT_DEFAULT_REQUESTS");
        prevRateLimitWindow = props.getProperty("WAF_RATE_LIMIT_DEFAULT_WINDOW_SECONDS");
        prevRateLimitExempt = props.getProperty("WAF_RATE_LIMIT_EXEMPT_IPS");

        props.setProperty("WAF_TRUSTED_PROXY_IPS", "127.0.0.1");
        props.setProperty("WAF_RATE_LIMIT_ENABLED", "true");
        props.setProperty("WAF_RATE_LIMIT_MODE", "enforce");
        props.setProperty("WAF_RATE_LIMIT_DEFAULT_REQUESTS", "2");
        props.setProperty("WAF_RATE_LIMIT_DEFAULT_WINDOW_SECONDS", "60");
        props.setProperty("WAF_RATE_LIMIT_EXEMPT_IPS", "");

        MockServletContext servletContext = new MockServletContext();
        servletContext.setContextPath("/carlos");
        xforwardHeaderFilter = new XforwardHeaderFilter();
        xforwardHeaderFilter.init(new MockFilterConfig(servletContext, "XforwardHeader"));

        rateLimitFilter = new RateLimitFilter();
        rateLimitFilter.init(new MockFilterConfig(servletContext, "RateLimitFilter"));

        canonicalRequestPathFilter = new CanonicalRequestPathFilter();
        canonicalRequestPathFilter.init(new MockFilterConfig(servletContext, "CanonicalRequestPath"));

        monitoringFilter = new CarlosMonitoringFilter() {
            @Override
            protected HttpServletRequest createRequestWrapper(HttpServletRequest request,
                                                              HttpServletResponse response) {
                requestOfJavaMelody = request;
                return super.createRequestWrapper(request, response);
            }
        };
        MockFilterConfig monConfig = new MockFilterConfig(servletContext, "monitoring");
        monConfig.addInitParameter("system-actions-enabled", "false");
        monConfig.addInitParameter("allowed-addr-pattern", "127\\.0\\.0\\.1|0:0:0:0:0:0:0:1|::1");
        monConfig.addInitParameter("disabled", "false");
        monConfig.addInitParameter("storage-directory", tempDir.resolve("jm").toString());
        monitoringFilter.init(monConfig);
    }

    @AfterEach
    void tearDown() {
        if (monitoringFilter != null) {
            monitoringFilter.destroy();
        }
        if (rateLimitFilter != null) {
            rateLimitFilter.destroy();
        }
        CarlosProperties props = CarlosProperties.getInstance();
        restore(props, "WAF_TRUSTED_PROXY_IPS", prevTrustedProxies);
        restore(props, "WAF_RATE_LIMIT_ENABLED", prevRateLimitEnabled);
        restore(props, "WAF_RATE_LIMIT_MODE", prevRateLimitMode);
        restore(props, "WAF_RATE_LIMIT_DEFAULT_REQUESTS", prevRateLimitDefault);
        restore(props, "WAF_RATE_LIMIT_DEFAULT_WINDOW_SECONDS", prevRateLimitWindow);
        restore(props, "WAF_RATE_LIMIT_EXEMPT_IPS", prevRateLimitExempt);
    }

    @ParameterizedTest(name = "content-type={0} soapAction={1}")
    @CsvSource({
            "application/soap+xml; charset=UTF-8, ''",
            "text/xml; charset=UTF-8, '\"urn:probe\"'",
            "text/x-gwt-rpc; charset=UTF-8, ''"
    })
    @DisplayName("should never read, mark, or buffer SOAP XML or GWT-RPC streams in monitoring")
    void shouldNeverReadOrBufferPayload_forSoapOrGwtRequests(String contentType, String soapAction) throws Exception {
        byte[] payload = "<soap:Envelope xmlns:soap=\"http://schemas.xmlsoap.org/soap/envelope/\"><soap:Body><Op/></soap:Body></soap:Envelope>"
                .getBytes(StandardCharsets.UTF_8);
        StreamTrackingRequest request = new StreamTrackingRequest("POST", "/carlos/unauthenticated");
        request.setContextPath("/carlos");
        request.setServletPath("/unauthenticated");
        request.setRemoteAddr("198.51.100.10");
        request.setContentType(contentType);
        request.setContent(payload);
        if (!soapAction.isEmpty()) {
            request.addHeader("SOAPAction", soapAction);
        }

        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicReference<ServletRequest> downstreamRequest = new AtomicReference<>();
        AtomicBoolean streamAccessedBeforeDownstream = new AtomicBoolean();

        runChain(List.of(xforwardHeaderFilter, rateLimitFilter, canonicalRequestPathFilter, monitoringFilter),
                request, response, (req, res) -> {
                    downstreamRequest.set(req);
                    streamAccessedBeforeDownstream.set(request.streamOpened);
                    ((HttpServletResponse) res).setStatus(200);
                });

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(streamAccessedBeforeDownstream.get())
                .as("monitoring must never open getInputStream() for %s", contentType)
                .isFalse();
        assertThat(downstreamRequest.get().getClass().getName())
                .doesNotContain("PayloadNameRequestWrapper");
    }

    @Test
    @DisplayName("should drop rate-limited and non-canonical requests before monitoring runs")
    void shouldDropRejectedRequests_beforeMonitoringRuns() throws Exception {
        AtomicInteger monitoringReached = new AtomicInteger();
        Filter monitoringSpy = (req, res, chain) -> {
            monitoringReached.incrementAndGet();
            monitoringFilter.doFilter(req, res, chain);
        };

        // 1) Non-canonical path is rejected with 400 by CanonicalRequestPath before monitoring.
        StreamTrackingRequest nonCanonical = new StreamTrackingRequest("POST", "/carlos/ws/..;/monitoring");
        nonCanonical.setContextPath("/carlos");
        nonCanonical.setServletPath("/monitoring");
        nonCanonical.setRemoteAddr("198.51.100.20");
        nonCanonical.setContentType("application/soap+xml");
        nonCanonical.setContent("<x/>".getBytes(StandardCharsets.UTF_8));
        MockHttpServletResponse badPathRes = new MockHttpServletResponse();

        runChain(List.of(xforwardHeaderFilter, rateLimitFilter, canonicalRequestPathFilter, monitoringSpy),
                nonCanonical, badPathRes, (req, res) -> ((HttpServletResponse) res).setStatus(200));

        assertThat(badPathRes.getStatus()).isEqualTo(400);
        assertThat(monitoringReached.get()).isZero();
        assertThat(nonCanonical.streamOpened).isFalse();

        // 2) Rate-limited 3rd request from the same IP is dropped with 429 before monitoring.
        for (int i = 0; i < 2; i++) {
            StreamTrackingRequest ok = new StreamTrackingRequest("POST", "/carlos/probe");
            ok.setContextPath("/carlos");
            ok.setServletPath("/probe");
            ok.setRemoteAddr("198.51.100.30");
            ok.setContentType("application/soap+xml");
            ok.setContent("<x/>".getBytes(StandardCharsets.UTF_8));
            MockHttpServletResponse res = new MockHttpServletResponse();
            runChain(List.of(xforwardHeaderFilter, rateLimitFilter, canonicalRequestPathFilter, monitoringSpy),
                    ok, res, (r, s) -> ((HttpServletResponse) s).setStatus(200));
            assertThat(res.getStatus()).isEqualTo(200);
        }
        assertThat(monitoringReached.get()).isEqualTo(2);

        StreamTrackingRequest throttled = new StreamTrackingRequest("POST", "/carlos/probe");
        throttled.setContextPath("/carlos");
        throttled.setServletPath("/probe");
        throttled.setRemoteAddr("198.51.100.30");
        throttled.setContentType("application/soap+xml");
        throttled.setContent("<x/>".getBytes(StandardCharsets.UTF_8));
        MockHttpServletResponse throttledRes = new MockHttpServletResponse();
        runChain(List.of(xforwardHeaderFilter, rateLimitFilter, canonicalRequestPathFilter, monitoringSpy),
                throttled, throttledRes, (r, s) -> ((HttpServletResponse) s).setStatus(200));

        assertThat(throttledRes.getStatus()).isEqualTo(429);
        assertThat(monitoringReached.get()).isEqualTo(2);
        assertThat(throttled.streamOpened).isFalse();
    }

    @Test
    @DisplayName("should enforce /monitoring loopback restriction using real client IP resolved by XforwardHeaderFilter")
    void shouldEvaluateRealClientIp_forMonitoringAccessControl() throws Exception {
        // Remote client arriving through trusted loopback proxy -> real client IP is 203.0.113.55 -> 403!
        MockHttpServletRequest proxiedRemote = new MockHttpServletRequest("GET", "/carlos/monitoring");
        proxiedRemote.setContextPath("/carlos");
        proxiedRemote.setServletPath("/monitoring");
        proxiedRemote.setRemoteAddr("127.0.0.1");
        proxiedRemote.addHeader("X-Forwarded-For", "203.0.113.55");
        MockHttpServletResponse proxiedRemoteRes = new MockHttpServletResponse();

        runChain(List.of(xforwardHeaderFilter, rateLimitFilter, canonicalRequestPathFilter, monitoringFilter),
                proxiedRemote, proxiedRemoteRes, (req, res) -> ((HttpServletResponse) res).setStatus(200));

        assertThat(proxiedRemoteRes.getStatus())
                .as("proxied remote client must be denied /monitoring even though TCP peer is 127.0.0.1")
                .isEqualTo(403);

        // Untrusted remote peer spoofing X-Forwarded-For: 127.0.0.1 -> real client IP stays 203.0.113.99 -> 403!
        MockHttpServletRequest spoofedRemote = new MockHttpServletRequest("GET", "/carlos/monitoring");
        spoofedRemote.setContextPath("/carlos");
        spoofedRemote.setServletPath("/monitoring");
        spoofedRemote.setRemoteAddr("203.0.113.99");
        spoofedRemote.addHeader("X-Forwarded-For", "127.0.0.1");
        MockHttpServletResponse spoofedRes = new MockHttpServletResponse();

        runChain(List.of(xforwardHeaderFilter, rateLimitFilter, canonicalRequestPathFilter, monitoringFilter),
                spoofedRemote, spoofedRes, (req, res) -> ((HttpServletResponse) res).setStatus(200));

        assertThat(spoofedRes.getStatus())
                .as("untrusted peer spoofing X-Forwarded-For: 127.0.0.1 must still be denied /monitoring")
                .isEqualTo(403);

        // Direct loopback monitor with no X-Forwarded-For -> allowed (200).
        MockHttpServletRequest directLoopback = new MockHttpServletRequest("GET", "/carlos/monitoring");
        directLoopback.setContextPath("/carlos");
        directLoopback.setServletPath("/monitoring");
        directLoopback.setRemoteAddr("127.0.0.1");
        MockHttpServletResponse loopbackRes = new MockHttpServletResponse();

        runChain(List.of(xforwardHeaderFilter, rateLimitFilter, canonicalRequestPathFilter, monitoringFilter),
                directLoopback, loopbackRes, (req, res) -> ((HttpServletResponse) res).setStatus(200));

        assertThat(loopbackRes.getStatus()).isEqualTo(200);
    }

    @Test
    @DisplayName("should keep JavaMelody JSP forward timing for ordinary page requests")
    void shouldRecordJspForwardTiming_forOrdinaryPageRequest() throws Exception {
        Counter jspCounter = jspCounter();
        String jspPath = "/WEB-INF/jsp/monitoring-probe-" + System.nanoTime() + ".jsp";

        StreamTrackingRequest page = new StreamTrackingRequest("GET", "/carlos/provider/providercontrol");
        page.setContextPath("/carlos");
        page.setServletPath("/provider/providercontrol");
        page.setRemoteAddr("198.51.100.40");
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicReference<Object> dispatcher = new AtomicReference<>();

        runChain(List.of(xforwardHeaderFilter, rateLimitFilter, canonicalRequestPathFilter, monitoringFilter),
                page, response, (req, res) -> {
                    RequestDispatcher rd = req.getRequestDispatcher(jspPath);
                    dispatcher.set(rd);
                    // The page servlet shows a JSP through RequestDispatcher.forward().
                    rd.forward(req, res);
                });

        assertThat(Proxy.isProxyClass(dispatcher.get().getClass()))
                .as("the JSP dispatcher must be JavaMelody's timing proxy")
                .isTrue();
        assertThat(jspCounter.getRequests())
                .extracting(CounterRequest::getName)
                .contains(jspPath);
        assertThat(page.streamOpened).isFalse();
    }

    @Test
    @DisplayName("should keep JSP timing while still leaving a SOAP body unread")
    void shouldKeepJspTimingWithoutPayloadInspection_forSoapRequest() throws Exception {
        StreamTrackingRequest request = new StreamTrackingRequest("POST", "/carlos/ws/probe");
        request.setContextPath("/carlos");
        request.setServletPath("/ws/probe");
        request.setRemoteAddr("198.51.100.41");
        request.setContentType("text/xml; charset=UTF-8");
        request.addHeader("SOAPAction", "\"urn:probe\"");
        request.setContent("<x/>".getBytes(StandardCharsets.UTF_8));
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicReference<ServletRequest> downstream = new AtomicReference<>();

        runChain(List.of(xforwardHeaderFilter, rateLimitFilter, canonicalRequestPathFilter, monitoringFilter),
                request, response, (req, res) -> downstream.set(req));

        assertThat(downstream.get().getClass().getName()).contains("JspWrapper");
        assertThat(request.streamOpened).isFalse();
    }

    @Test
    @DisplayName("should resolve the JavaMelody JSP timing factory for the packaged JavaMelody version")
    void shouldResolveJspTimingFactory_forPackagedJavaMelody() {
        // A JavaMelody upgrade that drops or reshapes JspWrapper fails here instead of silently
        // losing every JSP timing in production.
        Class<?> jspWrapper = CarlosMonitoringFilter.loadJavaMelodyJspWrapper(getClass().getClassLoader());

        assertThat(jspWrapper).isNotNull();
        assertThat(CarlosMonitoringFilter.resolveJspTimingWrapper(jspWrapper)).isNotNull();
    }

    @ParameterizedTest(name = "session ends while JavaMelody {0} it")
    @ValueSource(strings = {"reads", "writes"})
    @DisplayName("should keep a finished page when the session ends before JavaMelody notes its user")
    void shouldKeepFinishedPage_whenSessionEndsMeanwhile(String moment) throws Exception {
        EndingSession session = new EndingSession("writes".equals(moment));
        MockHttpServletRequest page = pageRequest(session);
        MockHttpServletResponse response = new MockHttpServletResponse();

        monitoringFilter.doFilter(page, response, (req, res) -> res.getWriter().write("FAKE sign-in page"));

        assertThat(session.isInvalid()).as("the session must have ended during the request").isTrue();
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentAsString()).isEqualTo("FAKE sign-in page");
    }

    @Test
    @DisplayName("should let JavaMelody note the user of a session that goes on")
    void shouldNoteUserInSession_whenSessionGoesOn() throws Exception {
        MockHttpSession session = new MockHttpSession();

        monitoringFilter.doFilter(pageRequest(session), new MockHttpServletResponse(), (req, res) -> { });

        assertThat(session.getAttribute("javamelody.remoteAddr")).isEqualTo("198.51.100.42");
    }

    @Test
    @DisplayName("should pass on an IllegalStateException that the application throws")
    void shouldPassOnFailure_whenApplicationThrowsIllegalState() {
        assertThatThrownBy(() -> monitoringFilter.doFilter(pageRequest(new MockHttpSession()),
                new MockHttpServletResponse(), (req, res) -> {
                    throw new IllegalStateException("FAKE application failure");
                }))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("FAKE application failure");
    }

    @ParameterizedTest(name = "monitored={0}")
    @ValueSource(booleans = {true, false})
    @DisplayName("should give the application its own session, whose end it still notices")
    void shouldKeepSessionStrict_forApplication(boolean monitored) throws Exception {
        // JavaMelody turns a second instance off, which then only hands the request on.
        CarlosMonitoringFilter filter = monitored ? monitoringFilter : new CarlosMonitoringFilter();
        MockHttpSession session = new MockHttpSession();
        AtomicReference<HttpSession> seen = new AtomicReference<>();

        filter.doFilter(pageRequest(session), new MockHttpServletResponse(),
                (req, res) -> seen.set(((HttpServletRequest) req).getSession(false)));

        assertThat(seen.get()).isSameAs(session);
    }

    @Test
    @DisplayName("should hide from JavaMelody only that its session attributes are gone")
    void shouldPassOnEveryOtherSessionFailure_toJavaMelody() throws Exception {
        MockHttpServletRequest page = pageRequest(null);
        monitoringFilter.doFilter(page, new MockHttpServletResponse(), (req, res) -> { });

        assertThat(requestOfJavaMelody.getSession(false)).as("nobody signed in").isNull();
        HttpSession session = requestOfJavaMelody.getSession();
        assertThat(session.getId()).isEqualTo(page.getSession(false).getId());

        page.getSession(false).invalidate();
        assertThatThrownBy(session::getCreationTime).isInstanceOf(IllegalStateException.class);

        page.setSession(new MockHttpSession() {
            @Override
            public Object getAttribute(String name) {
                throw new IllegalArgumentException("FAKE store failure");
            }
        });
        HttpSession failing = requestOfJavaMelody.getSession(false);
        assertThatThrownBy(() -> failing.getAttribute("FAKE"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("FAKE store failure");
    }

    @Test
    @DisplayName("should time the JSPs of a request that did not come through its own filter method")
    void shouldTimeJsps_forPlainRequest() {
        MockHttpServletRequest page = pageRequest(null);

        HttpServletRequest wrapped = monitoringFilter.createRequestWrapper(page, new MockHttpServletResponse());

        assertThat(wrapped).isNotSameAs(page);
        assertThat(wrapped.getRequestURI()).isEqualTo("/carlos/index");
    }

    private static MockHttpServletRequest pageRequest(HttpSession session) {
        MockHttpServletRequest page = new MockHttpServletRequest("GET", "/carlos/index");
        page.setContextPath("/carlos");
        page.setServletPath("/index");
        page.setRemoteAddr("198.51.100.42");
        page.setSession(session);
        return page;
    }

    /** A session that a sign-out in another window ends just as JavaMelody uses it. */
    private static final class EndingSession extends MockHttpSession {
        private final boolean onWrite;

        private EndingSession(boolean onWrite) {
            this.onWrite = onWrite;
        }

        @Override
        public Object getAttribute(String name) {
            if (!onWrite && !isInvalid()) {
                invalidate();
            }
            return super.getAttribute(name);
        }

        @Override
        public void setAttribute(String name, Object value) {
            if (onWrite && !isInvalid()) {
                invalidate();
            }
            super.setAttribute(name, value);
        }
    }

    private static Counter jspCounter() throws Exception {
        Method getter = Class.forName("net.bull.javamelody.JspWrapper").getDeclaredMethod("getJspCounter");
        getter.setAccessible(true);
        return (Counter) getter.invoke(null);
    }

    private static void runChain(List<Filter> filters, ServletRequest request, ServletResponse response,
                                 FilterChain terminal) throws IOException, ServletException {
        FilterChain current = terminal;
        for (int i = filters.size() - 1; i >= 0; i--) {
            Filter filter = filters.get(i);
            FilterChain next = current;
            current = (req, res) -> filter.doFilter(req, res, next);
        }
        current.doFilter(request, response);
    }

    private static void restore(CarlosProperties props, String key, String previous) {
        if (previous == null) {
            props.remove(key);
        } else {
            props.setProperty(key, previous);
        }
    }

    private static final class StreamTrackingRequest extends MockHttpServletRequest {
        private boolean streamOpened;

        private StreamTrackingRequest(String method, String requestURI) {
            super(method, requestURI);
        }

        @Override
        public ServletInputStream getInputStream() {
            streamOpened = true;
            return super.getInputStream();
        }
    }
}
