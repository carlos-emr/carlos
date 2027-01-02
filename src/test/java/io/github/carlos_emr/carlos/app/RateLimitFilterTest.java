/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.app;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.app.RateLimitFilter.FixedWindowCounter;
import io.github.carlos_emr.carlos.app.RateLimitFilter.RateConfig;
import io.github.carlos_emr.carlos.app.tracing.RequestNumber;
import io.github.carlos_emr.carlos.test.mocks.MockInvocationReleaseExtension;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import jakarta.servlet.FilterChain;
import jakarta.servlet.FilterConfig;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.logging.log4j.CloseableThreadContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;

import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link RateLimitFilter}.
 *
 * <p>Validates per-IP rate limiting, path-specific tiers, detect/enforce mode,
 * IP exemptions, Retry-After headers, counter reset after window expiry, and
 * the stale counter eviction mechanism.</p>
 *
 * <p>These tests do not require a Spring context or database; all dependencies
 * are satisfied via Mockito mocks and {@link CarlosUnitTestBase}.</p>
 *
 * @since 2026-04-05
 */
@Tag("unit")
@Tag("security")
@DisplayName("RateLimitFilter")
@ExtendWith(MockInvocationReleaseExtension.class)
class RateLimitFilterTest extends CarlosUnitTestBase {

    private MockedStatic<CarlosProperties> carlosPropertiesMock;

    private CarlosProperties mockProperties;

    private RateLimitFilter filter;
    private HttpServletRequest request;
    private HttpServletResponse response;
    private FilterChain chain;

    @BeforeEach
    void setUp() throws Exception {
        mockProperties = mock(CarlosProperties.class);

        // Mock CarlosProperties singleton (Mockito initialized by CarlosUnitTestBase)
        carlosPropertiesMock = mockStatic(CarlosProperties.class);
        carlosPropertiesMock.when(CarlosProperties::getInstance).thenReturn(mockProperties);

        filter = new RateLimitFilter();
        request = mock(HttpServletRequest.class);
        response = mock(HttpServletResponse.class);
        chain = mock(FilterChain.class);

        when(request.getContextPath()).thenReturn("/carlos");
        when(request.getRemoteAddr()).thenReturn("10.0.0.1");
        when(request.getRequestURI()).thenReturn("/carlos/someAction");
    }

    @AfterEach
    void tearDown() {
        // Always destroy the filter to shut down the ScheduledExecutorService started by init()
        filter.destroy();
        if (carlosPropertiesMock != null) {
            carlosPropertiesMock.close();
        }
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    /**
     * Initialises the filter as enabled, with the given enforce flag and default rate.
     */
    private void initFilter(boolean enforcing, int requests, int windowSeconds) throws Exception {
        when(mockProperties.isPropertyActive("WAF_RATE_LIMIT_ENABLED")).thenReturn(true);
        when(mockProperties.getProperty("WAF_RATE_LIMIT_MODE")).thenReturn(enforcing ? "enforce" : "detect");
        when(mockProperties.getProperty("WAF_RATE_LIMIT_DEFAULT_REQUESTS")).thenReturn(String.valueOf(requests));
        when(mockProperties.getProperty("WAF_RATE_LIMIT_DEFAULT_WINDOW_SECONDS")).thenReturn(String.valueOf(windowSeconds));
        when(mockProperties.getProperty("WAF_RATE_LIMIT_PATHS")).thenReturn("");
        when(mockProperties.getProperty("WAF_RATE_LIMIT_EXEMPT_IPS")).thenReturn("127.0.0.1,::1,0:0:0:0:0:0:0:1");
        when(mockProperties.getProperty("WAF_RATE_LIMIT_CLEANUP_INTERVAL_SECONDS")).thenReturn("300");
        FilterConfig fc = mock(FilterConfig.class);
        filter.init(fc);
    }

    /**
     * Initialises the filter as enabled with the given enforce flag, global rate, and
     * a path-specific tier configuration string (e.g. {@code "/ws/=2/60"}).
     */
    private void initFilterWithPaths(boolean enforcing, int requests, int windowSeconds, String paths)
            throws Exception {
        initFilterWithPaths(enforcing, requests, windowSeconds, paths, null);
    }

    /**
     * Like {@link #initFilterWithPaths(boolean, int, int, String)}, also naming the tiers counted
     * apart from the global counter ({@code WAF_RATE_LIMIT_INDEPENDENT_PATHS}; {@code null} = key
     * missing).
     */
    private void initFilterWithPaths(boolean enforcing, int requests, int windowSeconds, String paths,
            String independentPaths) throws Exception {
        when(mockProperties.getProperty("WAF_RATE_LIMIT_INDEPENDENT_PATHS")).thenReturn(independentPaths);
        when(mockProperties.isPropertyActive("WAF_RATE_LIMIT_ENABLED")).thenReturn(true);
        when(mockProperties.getProperty("WAF_RATE_LIMIT_MODE")).thenReturn(enforcing ? "enforce" : "detect");
        when(mockProperties.getProperty("WAF_RATE_LIMIT_DEFAULT_REQUESTS")).thenReturn(String.valueOf(requests));
        when(mockProperties.getProperty("WAF_RATE_LIMIT_DEFAULT_WINDOW_SECONDS")).thenReturn(String.valueOf(windowSeconds));
        when(mockProperties.getProperty("WAF_RATE_LIMIT_PATHS")).thenReturn(paths);
        when(mockProperties.getProperty("WAF_RATE_LIMIT_EXEMPT_IPS")).thenReturn("127.0.0.1,::1,0:0:0:0:0:0:0:1");
        when(mockProperties.getProperty("WAF_RATE_LIMIT_CLEANUP_INTERVAL_SECONDS")).thenReturn("300");
        filter.init(mock(FilterConfig.class));
    }

    /**
     * Initialises the filter, in enforce mode, with the global rate and the tiers the shipped
     * {@code carlos.properties} sets.
     *
     * @return the shipped global request limit per window
     */
    private int initFilterFromShippedProperties() throws Exception {
        Properties shipped = new Properties();
        try (Reader reader = Files.newBufferedReader(Path.of("src/main/resources/carlos.properties"))) {
            shipped.load(reader);
        }
        int globalLimit = Integer.parseInt(shipped.getProperty("WAF_RATE_LIMIT_DEFAULT_REQUESTS"));
        initFilterWithPaths(true, globalLimit,
                Integer.parseInt(shipped.getProperty("WAF_RATE_LIMIT_DEFAULT_WINDOW_SECONDS")),
                shipped.getProperty("WAF_RATE_LIMIT_PATHS"),
                shipped.getProperty("WAF_RATE_LIMIT_INDEPENDENT_PATHS"));
        return globalLimit;
    }

    private HttpServletRequest requestForPath(String uri) {
        HttpServletRequest r = mock(HttpServletRequest.class);
        when(r.getContextPath()).thenReturn("/carlos");
        when(r.getRemoteAddr()).thenReturn("10.0.0.1");
        when(r.getRequestURI()).thenReturn(uri);
        return r;
    }

    private HttpServletRequest requestForIp(String ip) {
        HttpServletRequest r = mock(HttpServletRequest.class);
        when(r.getContextPath()).thenReturn("/carlos");
        when(r.getRemoteAddr()).thenReturn(ip);
        when(r.getRequestURI()).thenReturn("/carlos/someAction");
        return r;
    }

    /**
     * Initialises the filter as disabled.
     */
    private void initFilterDisabled() throws Exception {
        when(mockProperties.isPropertyActive("WAF_RATE_LIMIT_ENABLED")).thenReturn(false);
        FilterConfig fc = mock(FilterConfig.class);
        filter.init(fc);
    }

    // -------------------------------------------------------------------------
    // Disabled
    // -------------------------------------------------------------------------

    @Nested
    @DisplayName("When filter is disabled")
    class WhenDisabled {

        @Test
        @DisplayName("should pass through all requests when disabled")
        void shouldPassThrough_whenDisabled() throws Exception {
            initFilterDisabled();

            filter.doFilter(request, response, chain);

            verify(chain).doFilter(request, response);
            verify(response, never()).sendError(anyInt(), anyString());
        }
    }

    // -------------------------------------------------------------------------
    // Mode configuration
    // -------------------------------------------------------------------------

    @Nested
    @DisplayName("Mode configuration")
    class ModeConfiguration {

        @Test
        @DisplayName("should default to detect mode when mode value is unrecognized typo")
        void shouldDefaultToDetectMode_whenModeIsUnrecognizedTypo() throws Exception {
            // "enforced" (not "enforce") should NOT activate blocking — must default to detect
            when(mockProperties.isPropertyActive("WAF_RATE_LIMIT_ENABLED")).thenReturn(true);
            when(mockProperties.getProperty("WAF_RATE_LIMIT_MODE")).thenReturn("enforced");
            when(mockProperties.getProperty("WAF_RATE_LIMIT_DEFAULT_REQUESTS")).thenReturn("1");
            when(mockProperties.getProperty("WAF_RATE_LIMIT_DEFAULT_WINDOW_SECONDS")).thenReturn("60");
            when(mockProperties.getProperty("WAF_RATE_LIMIT_PATHS")).thenReturn("");
            when(mockProperties.getProperty("WAF_RATE_LIMIT_EXEMPT_IPS")).thenReturn("127.0.0.1,::1");
            when(mockProperties.getProperty("WAF_RATE_LIMIT_CLEANUP_INTERVAL_SECONDS")).thenReturn("300");
            filter.init(mock(FilterConfig.class));

            assertThat(filter.isEnforcing()).isFalse();
        }

        @Test
        @DisplayName("should default to detect mode when mode is arbitrary garbage value")
        void shouldDefaultToDetectMode_whenModeIsGarbageValue() throws Exception {
            when(mockProperties.isPropertyActive("WAF_RATE_LIMIT_ENABLED")).thenReturn(true);
            when(mockProperties.getProperty("WAF_RATE_LIMIT_MODE")).thenReturn("BLOCKER");
            when(mockProperties.getProperty("WAF_RATE_LIMIT_DEFAULT_REQUESTS")).thenReturn("5");
            when(mockProperties.getProperty("WAF_RATE_LIMIT_DEFAULT_WINDOW_SECONDS")).thenReturn("60");
            when(mockProperties.getProperty("WAF_RATE_LIMIT_PATHS")).thenReturn("");
            when(mockProperties.getProperty("WAF_RATE_LIMIT_EXEMPT_IPS")).thenReturn("127.0.0.1,::1");
            when(mockProperties.getProperty("WAF_RATE_LIMIT_CLEANUP_INTERVAL_SECONDS")).thenReturn("300");
            filter.init(mock(FilterConfig.class));

            // With detect mode (due to unrecognized value), requests over limit are logged but not blocked
            for (int i = 0; i < 6; i++) {
                filter.doFilter(request, response, chain);
            }

            verify(chain, org.mockito.Mockito.times(6)).doFilter(request, response);
            verify(response, never()).sendError(anyInt(), anyString());
        }

        @Test
        @DisplayName("should activate enforce mode only when mode is explicitly 'enforce'")
        void shouldActivateEnforceMode_whenModeIsExplicitlyEnforce() throws Exception {
            when(mockProperties.isPropertyActive("WAF_RATE_LIMIT_ENABLED")).thenReturn(true);
            when(mockProperties.getProperty("WAF_RATE_LIMIT_MODE")).thenReturn("ENFORCE");
            when(mockProperties.getProperty("WAF_RATE_LIMIT_DEFAULT_REQUESTS")).thenReturn("1");
            when(mockProperties.getProperty("WAF_RATE_LIMIT_DEFAULT_WINDOW_SECONDS")).thenReturn("60");
            when(mockProperties.getProperty("WAF_RATE_LIMIT_PATHS")).thenReturn("");
            when(mockProperties.getProperty("WAF_RATE_LIMIT_EXEMPT_IPS")).thenReturn("127.0.0.1,::1");
            when(mockProperties.getProperty("WAF_RATE_LIMIT_CLEANUP_INTERVAL_SECONDS")).thenReturn("300");
            filter.init(mock(FilterConfig.class));

            assertThat(filter.isEnforcing()).isTrue();
        }

        @Test
        @DisplayName("should pass through non-HTTP requests without rate limiting")
        void shouldPassThrough_forNonHttpRequests() throws Exception {
            initFilter(true, 1, 60); // enforce mode, very tight limit

            // Pass a raw ServletRequest (not HttpServletRequest) — should bypass rate limiting entirely
            jakarta.servlet.ServletRequest rawRequest = mock(jakarta.servlet.ServletRequest.class);
            jakarta.servlet.ServletResponse rawResponse = mock(jakarta.servlet.ServletResponse.class);

            filter.doFilter(rawRequest, rawResponse, chain);

            verify(chain).doFilter(rawRequest, rawResponse);
        }
    }

    // -------------------------------------------------------------------------
    // Global rate limiting
    // -------------------------------------------------------------------------

    @Nested
    @DisplayName("Global rate limiting")
    class GlobalRateLimiting {

        @Test
        @DisplayName("should allow request when within global limit")
        void shouldAllowRequest_whenWithinGlobalLimit() throws Exception {
            initFilter(true, 100, 60);

            filter.doFilter(request, response, chain);

            verify(chain).doFilter(request, response);
            verify(response, never()).sendError(anyInt(), anyString());
        }

        @Test
        void shouldThrottleLoopbackOnTokenRoute_whenExemptionsAreEmptyAndForwardedAddressMatches() throws Exception {
            when(mockProperties.isPropertyActive("WAF_RATE_LIMIT_ENABLED")).thenReturn(true);
            when(mockProperties.getProperty("WAF_RATE_LIMIT_MODE")).thenReturn("enforce");
            when(mockProperties.getProperty("WAF_RATE_LIMIT_DEFAULT_REQUESTS")).thenReturn("1");
            when(mockProperties.getProperty("WAF_RATE_LIMIT_EXEMPT_IPS")).thenReturn("");
            filter.init(mock(FilterConfig.class));
            when(request.getRemoteAddr()).thenReturn("127.0.0.1");
            when(request.getHeader("X-Forwarded-For")).thenReturn("127.0.0.1");
            when(request.getRequestURI()).thenReturn("/carlos/oauth2/token");
            when(request.getServletPath()).thenReturn("/oauth2/token");
            when(response.getWriter()).thenReturn(new java.io.PrintWriter(new java.io.StringWriter()));

            filter.doFilter(request, response, chain);
            filter.doFilter(request, response, chain);

            verify(chain).doFilter(request, response);
            verify(response).setStatus(429);
        }

        @Test
        void shouldPreventCaching_whenMobileAuthorizationIsThrottled() throws Exception {
            initFilter(true, 1, 60);
            when(request.getRequestURI()).thenReturn("/carlos/oauth2/authorize");
            when(request.getServletPath()).thenReturn("/oauth2/authorize");
            when(response.getWriter()).thenReturn(new java.io.PrintWriter(new java.io.StringWriter()));
            filter.doFilter(request, response, chain);
            filter.doFilter(request, response, chain);
            verify(response).setHeader("Cache-Control", "no-store");
            verify(response).setStatus(429);
        }

        @ParameterizedTest
        @ValueSource(strings = {"/mobile/v1/schedule", "/fhir/r4/Patient"})
        void shouldAnswerWithTheRequestNumber_whenAProgramIsThrottled(String path) throws Exception {
            initFilter(true, 1, 60);
            when(request.getRequestURI()).thenReturn("/carlos" + path);
            when(request.getServletPath()).thenReturn(path);
            var body = new java.io.StringWriter();
            when(response.getWriter()).thenReturn(new java.io.PrintWriter(body));

            try (var _ = CloseableThreadContext.put(RequestNumber.KEY, "FAKE-number")) {
                filter.doFilter(request, response, chain);
                filter.doFilter(request, response, chain);
            }

            verify(response).setHeader("X-Correlation-ID", "FAKE-number");
            assertThat(body.toString()).contains("FAKE-number");
        }

        @Test
        void shouldReturnJson429_whenOAuthDiscoveryIsThrottled() throws Exception {
            for (String path : new String[]{
                    "/.well-known/oauth-authorization-server",
                    "/oauth2/token",
                    "/fhir/r4/.well-known/smart-configuration",
                    "/fhir/r4/.well-known/openid-configuration",
                    "/mobile/v1/schedule"}) {
                // Each initialised filter owns a cleanup executor; release it before the next one.
                filter.destroy();
                filter = new RateLimitFilter();
                initFilter(true, 1, 60);
                HttpServletRequest req = mock(HttpServletRequest.class);
                HttpServletResponse res = mock(HttpServletResponse.class);
                when(req.getContextPath()).thenReturn("/carlos");
                when(req.getRemoteAddr()).thenReturn("10.0.0.1");
                when(req.getRequestURI()).thenReturn("/carlos" + path);
                when(req.getServletPath()).thenReturn(path);
                var body = new java.io.StringWriter();
                when(res.getWriter()).thenReturn(new java.io.PrintWriter(body));
                filter.doFilter(req, res, chain);
                filter.doFilter(req, res, chain);
                verify(res).setHeader("Cache-Control", "no-store");
                verify(res).setContentType("application/json");
                verify(res).setStatus(429);
                assertThat(body.toString()).contains("\"error\":\"rate_limited\"");
            }
        }

        @Test
        @DisplayName("should block with 429 when global limit exceeded in enforce mode")
        void shouldBlock429_whenGlobalLimitExceeded() throws Exception {
            initFilter(true, 5, 60); // limit of 5

            // Send 5 allowed requests
            for (int i = 0; i < 5; i++) {
                filter.doFilter(request, response, chain);
            }
            // 6th request should be blocked
            filter.doFilter(request, response, chain);

            verify(response).sendError(eq(429), anyString());
        }

        @Test
        @DisplayName("should include Retry-After header when blocked")
        void shouldIncludeRetryAfterHeader_whenBlocked() throws Exception {
            initFilter(true, 1, 60); // limit of 1

            filter.doFilter(request, response, chain); // 1st — allowed
            filter.doFilter(request, response, chain); // 2nd — blocked

            verify(response).setHeader(eq("Retry-After"), anyString());
            verify(response).sendError(eq(429), anyString());
        }

        /**
         * A response something earlier already committed cannot take a status or a header, so
         * the refusal writes neither; the request still never reaches the chain.
         */
        @Test
        @DisplayName("should refuse without writing to a response that is already committed")
        void shouldRefuseWithoutWriting_whenResponseIsAlreadyCommitted() throws Exception {
            initFilter(true, 1, 60); // limit of 1
            when(response.isCommitted()).thenReturn(true);

            filter.doFilter(request, response, chain); // 1st — allowed
            filter.doFilter(request, response, chain); // 2nd — refused

            verify(chain, times(1)).doFilter(request, response);
            verify(response, never()).setHeader(eq("Retry-After"), anyString());
            verify(response, never()).sendError(anyInt(), anyString());
        }

        @Test
        @DisplayName("should fallback to global rate when no path matches")
        void shouldFallbackToGlobalRate_whenNoPathMatch() throws Exception {
            // Enable with path-specific rates that don't match the request URI
            when(mockProperties.isPropertyActive("WAF_RATE_LIMIT_ENABLED")).thenReturn(true);
            when(mockProperties.getProperty("WAF_RATE_LIMIT_MODE")).thenReturn("enforce");
            when(mockProperties.getProperty("WAF_RATE_LIMIT_DEFAULT_REQUESTS")).thenReturn("3");
            when(mockProperties.getProperty("WAF_RATE_LIMIT_DEFAULT_WINDOW_SECONDS")).thenReturn("60");
            when(mockProperties.getProperty("WAF_RATE_LIMIT_PATHS")).thenReturn("/login=10/60");
            when(mockProperties.getProperty("WAF_RATE_LIMIT_EXEMPT_IPS")).thenReturn("127.0.0.1,::1");
            when(mockProperties.getProperty("WAF_RATE_LIMIT_CLEANUP_INTERVAL_SECONDS")).thenReturn("300");
            filter.init(mock(FilterConfig.class));

            // Request URI doesn't match /login, so global limit of 3 applies
            when(request.getRequestURI()).thenReturn("/carlos/someOtherAction");

            for (int i = 0; i < 3; i++) {
                filter.doFilter(request, response, chain);
            }
            filter.doFilter(request, response, chain); // 4th — should be blocked by global

            verify(response).sendError(eq(429), anyString());
        }
    }

    // -------------------------------------------------------------------------
    // Path-specific rate limiting
    // -------------------------------------------------------------------------

    @Nested
    @DisplayName("Path-specific rate limiting")
    class PathSpecificRateLimiting {

        @Test
        @DisplayName("should apply path-specific rate when path matches")
        void shouldApplyPathSpecificRate_whenPathMatches() throws Exception {
            when(mockProperties.isPropertyActive("WAF_RATE_LIMIT_ENABLED")).thenReturn(true);
            when(mockProperties.getProperty("WAF_RATE_LIMIT_MODE")).thenReturn("enforce");
            when(mockProperties.getProperty("WAF_RATE_LIMIT_DEFAULT_REQUESTS")).thenReturn("100");
            when(mockProperties.getProperty("WAF_RATE_LIMIT_DEFAULT_WINDOW_SECONDS")).thenReturn("60");
            when(mockProperties.getProperty("WAF_RATE_LIMIT_PATHS")).thenReturn("/login=2/60");
            when(mockProperties.getProperty("WAF_RATE_LIMIT_EXEMPT_IPS")).thenReturn("127.0.0.1,::1");
            when(mockProperties.getProperty("WAF_RATE_LIMIT_CLEANUP_INTERVAL_SECONDS")).thenReturn("300");
            filter.init(mock(FilterConfig.class));

            // /login has a limit of 2, far below global 100
            when(request.getRequestURI()).thenReturn("/carlos/login");

            filter.doFilter(request, response, chain); // 1st — allowed
            filter.doFilter(request, response, chain); // 2nd — allowed
            filter.doFilter(request, response, chain); // 3rd — blocked (path limit exceeded)

            verify(response).sendError(eq(429), anyString());
        }

        @Test
        @DisplayName("should track separate counters per path tier for same IP")
        void shouldTrackSeparateCounters_perPathTier() throws Exception {
            when(mockProperties.isPropertyActive("WAF_RATE_LIMIT_ENABLED")).thenReturn(true);
            when(mockProperties.getProperty("WAF_RATE_LIMIT_MODE")).thenReturn("enforce");
            when(mockProperties.getProperty("WAF_RATE_LIMIT_DEFAULT_REQUESTS")).thenReturn("100");
            when(mockProperties.getProperty("WAF_RATE_LIMIT_DEFAULT_WINDOW_SECONDS")).thenReturn("60");
            when(mockProperties.getProperty("WAF_RATE_LIMIT_PATHS")).thenReturn("/login=1/60,/mfa/=1/60");
            when(mockProperties.getProperty("WAF_RATE_LIMIT_EXEMPT_IPS")).thenReturn("127.0.0.1,::1");
            when(mockProperties.getProperty("WAF_RATE_LIMIT_CLEANUP_INTERVAL_SECONDS")).thenReturn("300");
            filter.init(mock(FilterConfig.class));

            // Exhaust /login counter
            when(request.getRequestURI()).thenReturn("/carlos/login");
            filter.doFilter(request, response, chain);

            // /mfa/ should still have its own counter and allow 1 request
            when(request.getRequestURI()).thenReturn("/carlos/mfa/validate");
            filter.doFilter(request, response, chain);

            // Both paths exhausted — next /mfa/ request should be blocked
            filter.doFilter(request, response, chain);
            verify(response).sendError(eq(429), anyString());
        }

        @Test
        @DisplayName("should apply forced-reset submit rate to submit endpoint")
        void shouldApplyForcedResetSubmitRate_whenSubmitPathMatches() throws Exception {
            when(mockProperties.isPropertyActive("WAF_RATE_LIMIT_ENABLED")).thenReturn(true);
            when(mockProperties.getProperty("WAF_RATE_LIMIT_MODE")).thenReturn("enforce");
            when(mockProperties.getProperty("WAF_RATE_LIMIT_DEFAULT_REQUESTS")).thenReturn("100");
            when(mockProperties.getProperty("WAF_RATE_LIMIT_DEFAULT_WINDOW_SECONDS")).thenReturn("60");
            when(mockProperties.getProperty("WAF_RATE_LIMIT_PATHS"))
                    .thenReturn("/forcepasswordreset=20/60,/forcepasswordresetSubmit=2/60");
            when(mockProperties.getProperty("WAF_RATE_LIMIT_EXEMPT_IPS")).thenReturn("127.0.0.1,::1");
            when(mockProperties.getProperty("WAF_RATE_LIMIT_CLEANUP_INTERVAL_SECONDS")).thenReturn("300");
            filter.init(mock(FilterConfig.class));

            when(request.getRequestURI()).thenReturn("/carlos/forcepasswordresetSubmit");

            filter.doFilter(request, response, chain);
            filter.doFilter(request, response, chain);
            filter.doFilter(request, response, chain);

            verify(response).sendError(eq(429), anyString());
        }

        /**
         * Boundary check: an attacker cookie-rewriting their session as a
         * matrix-param suffix on /login (e.g., {@code /login;jsessionid=…})
         * must still hit the /login rate-limit tier — appending a path
         * parameter is not a rate-limit bypass. Locks in the {@code ;}
         * boundary handling added at {@code RateLimitFilter#findMatchingPath}.
         */
        @Test
        @DisplayName("should match /login path-rate when request is /login;jsessionid=...")
        void shouldMatchLoginRate_whenJsessionidMatrixParamPresent() throws Exception {
            when(mockProperties.isPropertyActive("WAF_RATE_LIMIT_ENABLED")).thenReturn(true);
            when(mockProperties.getProperty("WAF_RATE_LIMIT_MODE")).thenReturn("enforce");
            when(mockProperties.getProperty("WAF_RATE_LIMIT_DEFAULT_REQUESTS")).thenReturn("100");
            when(mockProperties.getProperty("WAF_RATE_LIMIT_DEFAULT_WINDOW_SECONDS")).thenReturn("60");
            when(mockProperties.getProperty("WAF_RATE_LIMIT_PATHS")).thenReturn("/login=2/60");
            when(mockProperties.getProperty("WAF_RATE_LIMIT_EXEMPT_IPS")).thenReturn("127.0.0.1,::1");
            when(mockProperties.getProperty("WAF_RATE_LIMIT_CLEANUP_INTERVAL_SECONDS")).thenReturn("300");
            filter.init(mock(FilterConfig.class));

            when(request.getRequestURI())
                    .thenReturn("/carlos/login;jsessionid=TEST_SESSION_ID_4Q5R");

            // /login limit of 2 should still apply — three requests on the
            // matrix-param-suffixed path should yield a 429 on the third.
            filter.doFilter(request, response, chain);
            filter.doFilter(request, response, chain);
            filter.doFilter(request, response, chain);

            verify(response).sendError(eq(429), anyString());
        }

        /**
         * A percent-encoded path ({@code /%6cogin}) is decoded by Tomcat and runs {@code /login}, so
         * it must count against the /login tier. The rate tier is chosen from the container's
         * servlet path, not the raw request URI.
         */
        @Test
        @DisplayName("should match /login path-rate when the request path is percent-encoded")
        void shouldMatchLoginRate_whenLoginPathIsPercentEncoded() throws Exception {
            when(mockProperties.isPropertyActive("WAF_RATE_LIMIT_ENABLED")).thenReturn(true);
            when(mockProperties.getProperty("WAF_RATE_LIMIT_MODE")).thenReturn("enforce");
            when(mockProperties.getProperty("WAF_RATE_LIMIT_DEFAULT_REQUESTS")).thenReturn("100");
            when(mockProperties.getProperty("WAF_RATE_LIMIT_DEFAULT_WINDOW_SECONDS")).thenReturn("60");
            when(mockProperties.getProperty("WAF_RATE_LIMIT_PATHS")).thenReturn("/login=2/60");
            when(mockProperties.getProperty("WAF_RATE_LIMIT_EXEMPT_IPS")).thenReturn("127.0.0.1,::1");
            when(mockProperties.getProperty("WAF_RATE_LIMIT_CLEANUP_INTERVAL_SECONDS")).thenReturn("300");
            filter.init(mock(FilterConfig.class));

            when(request.getRequestURI()).thenReturn("/carlos/%6cogin");
            when(request.getServletPath()).thenReturn("/login");

            filter.doFilter(request, response, chain);
            filter.doFilter(request, response, chain);
            filter.doFilter(request, response, chain);

            verify(response).sendError(eq(429), anyString());
        }

        /**
         * Boundary check: paths that begin with {@code /login} but extend
         * with a non-{@code /;?} character (e.g., {@code /loginfailed}) MUST
         * NOT match the /login path-rate tier — they fall to the global
         * default. Locks in the prefix-boundary check that distinguishes
         * "/login*" patterns from "/login" exactly.
         */
        @Test
        @DisplayName("should NOT match /login path-rate for /loginfailed")
        void shouldNotMatchLoginRate_whenPathIsLoginfailed() throws Exception {
            when(mockProperties.isPropertyActive("WAF_RATE_LIMIT_ENABLED")).thenReturn(true);
            when(mockProperties.getProperty("WAF_RATE_LIMIT_MODE")).thenReturn("enforce");
            when(mockProperties.getProperty("WAF_RATE_LIMIT_DEFAULT_REQUESTS")).thenReturn("5");
            when(mockProperties.getProperty("WAF_RATE_LIMIT_DEFAULT_WINDOW_SECONDS")).thenReturn("60");
            // Set /login VERY tight (1/60). If /loginfailed leaks into this
            // tier, the second request will block. The global default of 5
            // must be the actual cap.
            when(mockProperties.getProperty("WAF_RATE_LIMIT_PATHS")).thenReturn("/login=1/60");
            when(mockProperties.getProperty("WAF_RATE_LIMIT_EXEMPT_IPS")).thenReturn("127.0.0.1,::1");
            when(mockProperties.getProperty("WAF_RATE_LIMIT_CLEANUP_INTERVAL_SECONDS")).thenReturn("300");
            filter.init(mock(FilterConfig.class));

            when(request.getRequestURI()).thenReturn("/carlos/loginfailed");

            // Three requests — would be blocked if /loginfailed matched
            // the /login=1/60 tier. Should pass under the global 5/60.
            filter.doFilter(request, response, chain);
            filter.doFilter(request, response, chain);
            filter.doFilter(request, response, chain);

            verify(response, never()).sendError(eq(429), anyString());
        }

        @Test
        @DisplayName("should match /login path-rate when query string is separate")
        void shouldMatchLoginRate_whenQueryStringIsSeparate() throws Exception {
            when(mockProperties.isPropertyActive("WAF_RATE_LIMIT_ENABLED")).thenReturn(true);
            when(mockProperties.getProperty("WAF_RATE_LIMIT_MODE")).thenReturn("enforce");
            when(mockProperties.getProperty("WAF_RATE_LIMIT_DEFAULT_REQUESTS")).thenReturn("5");
            when(mockProperties.getProperty("WAF_RATE_LIMIT_DEFAULT_WINDOW_SECONDS")).thenReturn("60");
            when(mockProperties.getProperty("WAF_RATE_LIMIT_PATHS")).thenReturn("/login=1/60");
            when(mockProperties.getProperty("WAF_RATE_LIMIT_EXEMPT_IPS")).thenReturn("127.0.0.1,::1");
            when(mockProperties.getProperty("WAF_RATE_LIMIT_CLEANUP_INTERVAL_SECONDS")).thenReturn("300");
            filter.init(mock(FilterConfig.class));

            when(request.getRequestURI()).thenReturn("/carlos/login");

            filter.doFilter(request, response, chain);
            filter.doFilter(request, response, chain);

            verify(response).sendError(eq(429), anyString());
        }
    }

    // -------------------------------------------------------------------------
    // API /ws path tiers (SOAP, session REST, OAuth setup, OAuth REST)
    // -------------------------------------------------------------------------

    /**
     * Locks in how the broad {@code /ws/} tier matches real CARLOS API request URIs after
     * context-path stripping. The servlet container reports the context path (e.g.
     * {@code /carlos}) separately from {@link HttpServletRequest#getRequestURI()}, and the
     * query string (e.g. {@code ?wsdl}) is not part of the request URI, so the filter only
     * ever matches against the context-stripped path (e.g. {@code /ws/ScheduleService}).
     *
     * <p>These tests cover the four representative API families called out in the rate-limit
     * hardening investigation: SOAP {@code /ws/ScheduleService}, session REST {@code /ws/rs},
     * OAuth setup {@code /ws/oauth}, and OAuth-protected REST {@code /ws/services}. They prove
     * each family falls under the single shared {@code /ws/} bucket and exercise the 429 +
     * {@code Retry-After} enforce path and the detect-mode pass-through on those paths.</p>
     */
    @Nested
    @DisplayName("API /ws path tiers")
    class ApiWebServicePathRateLimiting {

        @Test
        @DisplayName("should apply /ws tier to SOAP /ws/ScheduleService after context-path stripping")
        void shouldApplyWsTier_forSoapScheduleServicePath() throws Exception {
            // global is deliberately high (100) so any 429 must come from the /ws/=2/60 tier
            initFilterWithPaths(true, 100, 60, "/ws/=2/60");

            // ?wsdl lives in the query string, not the request URI
            when(request.getRequestURI()).thenReturn("/carlos/ws/ScheduleService");

            filter.doFilter(request, response, chain); // 1st — allowed
            filter.doFilter(request, response, chain); // 2nd — allowed
            filter.doFilter(request, response, chain); // 3rd — blocked by /ws/ tier

            verify(response).sendError(eq(429), anyString());
        }

        @Test
        @DisplayName("should apply /ws tier to session REST /ws/rs path")
        void shouldApplyWsTier_forSessionRestPath() throws Exception {
            initFilterWithPaths(true, 100, 60, "/ws/=2/60");

            when(request.getRequestURI()).thenReturn("/carlos/ws/rs/appointment/123");

            filter.doFilter(request, response, chain);
            filter.doFilter(request, response, chain);
            filter.doFilter(request, response, chain);

            verify(response).sendError(eq(429), anyString());
        }

        @Test
        @DisplayName("should apply /ws tier to OAuth setup /ws/oauth path")
        void shouldApplyWsTier_forOauthInitiatePath() throws Exception {
            initFilterWithPaths(true, 100, 60, "/ws/=2/60");

            when(request.getRequestURI()).thenReturn("/carlos/ws/oauth/initiate");

            filter.doFilter(request, response, chain);
            filter.doFilter(request, response, chain);
            filter.doFilter(request, response, chain);

            verify(response).sendError(eq(429), anyString());
        }

        @Test
        @DisplayName("should apply /ws tier to OAuth-protected REST /ws/services path")
        void shouldApplyWsTier_forOauthRestServicesPath() throws Exception {
            initFilterWithPaths(true, 100, 60, "/ws/=2/60");

            when(request.getRequestURI()).thenReturn("/carlos/ws/services/ScheduleService");

            filter.doFilter(request, response, chain);
            filter.doFilter(request, response, chain);
            filter.doFilter(request, response, chain);

            verify(response).sendError(eq(429), anyString());
        }

        @Test
        @DisplayName("should return 429 with Retry-After when /ws tier exceeded in enforce mode")
        void shouldReturn429WithRetryAfter_whenWsTierExceededInEnforceMode() throws Exception {
            initFilterWithPaths(true, 100, 60, "/ws/=1/60");

            when(request.getRequestURI()).thenReturn("/carlos/ws/ScheduleService");

            filter.doFilter(request, response, chain); // 1st — allowed
            filter.doFilter(request, response, chain); // 2nd — blocked

            verify(response).setHeader(eq("Retry-After"), anyString());
            verify(response).sendError(eq(429), anyString());
        }

        @Test
        @DisplayName("should log but pass through when /ws tier exceeded in detect mode")
        void shouldLogButPassThrough_whenWsTierExceededInDetectMode() throws Exception {
            initFilterWithPaths(false, 100, 60, "/ws/=1/60");

            when(request.getRequestURI()).thenReturn("/carlos/ws/ScheduleService");

            filter.doFilter(request, response, chain);
            filter.doFilter(request, response, chain);
            filter.doFilter(request, response, chain);

            // detect mode never blocks — all three requests proceed down the chain
            verify(chain, org.mockito.Mockito.times(3)).doFilter(request, response);
            verify(response, never()).sendError(anyInt(), anyString());
        }

        /**
         * Locks in (does NOT change) the current global-before-path interaction flagged in
         * the investigation: the global counter is acquired first, so when the shipped global
         * default is stricter than the {@code /ws/} tier, global enforcement blocks API traffic
         * before the broader {@code /ws/} tier is ever consulted. Here global {@code 2/60} is
         * stricter than {@code /ws/=200/60}; the third request is blocked even though the
         * {@code /ws/} tier alone would allow 200. This is a regression guard documenting
         * present behavior so a future redesign is a deliberate, reviewed decision.
         */
        @Test
        @DisplayName("should block on stricter global counter before /ws tier is reached")
        void shouldBlockOnGlobalCounter_whenGlobalStricterThanWsTier() throws Exception {
            initFilterWithPaths(true, 2, 60, "/ws/=200/60");

            when(request.getRequestURI()).thenReturn("/carlos/ws/ScheduleService");

            filter.doFilter(request, response, chain); // 1st — allowed
            filter.doFilter(request, response, chain); // 2nd — allowed
            filter.doFilter(request, response, chain); // 3rd — blocked by global, not /ws/

            verify(response).sendError(eq(429), anyString());
        }

        /**
         * A stolen SOAP token flooding {@code /ws/} from one address uses up that address's whole
         * {@code /ws/} allowance at the start of every window. An administrator behind the same address
         * (one clinic NAT) must still be able to revoke the token, so the shipped tiers give the
         * revocation route its own counter. Uses the shipped {@code carlos.properties} values.
         */
        @Test
        @DisplayName("should let SOAP token revocation through when the address's shared /ws tier is used up")
        void shouldAllowTokenRevocation_whenSharedWsTierIsExhausted() throws Exception {
            initFilterFromShippedProperties();
            int wsLimit = filter.getPathRates().get("/ws/").requests;

            when(request.getRequestURI()).thenReturn("/carlos/ws/services/ScheduleService");
            for (int i = 0; i <= wsLimit; i++) {
                filter.doFilter(request, response, chain);
            }
            verify(response).sendError(eq(429), anyString());

            HttpServletRequest revocation = requestForPath("/carlos/ws/rs/soapTokens");
            HttpServletResponse revocationResponse = mock(HttpServletResponse.class);

            filter.doFilter(revocation, revocationResponse, chain);

            verify(revocationResponse, never()).sendError(anyInt(), anyString());
            verify(chain).doFilter(revocation, revocationResponse);
        }

        /**
         * Every other request from the address, static assets included, also counts against its
         * global allowance, so busy clinic traffic or a stolen token's flood can use that up too. The
         * shipped configuration lists the revocation tier in
         * {@code WAF_RATE_LIMIT_INDEPENDENT_PATHS}, so only the revocation tier's own counter applies
         * to it. Uses the shipped {@code carlos.properties} values.
         */
        @Test
        @DisplayName("should let SOAP token revocation through when the address's global allowance is used up")
        void shouldAllowTokenRevocation_whenGlobalCounterIsExhausted() throws Exception {
            int globalLimit = initFilterFromShippedProperties();

            when(request.getRequestURI()).thenReturn("/carlos/provider/providercontrol");
            for (int i = 0; i <= globalLimit; i++) {
                filter.doFilter(request, response, chain);
            }
            verify(response).sendError(eq(429), anyString());

            HttpServletRequest revocation = requestForPath("/carlos/ws/rs/soapTokens");
            HttpServletResponse revocationResponse = mock(HttpServletResponse.class);

            filter.doFilter(revocation, revocationResponse, chain);

            verify(revocationResponse, never()).sendError(anyInt(), anyString());
            verify(chain).doFilter(revocation, revocationResponse);
        }

        /**
         * Independent from the global counter is not unlimited: the tier's own counter still
         * refuses a flood aimed at the route itself.
         */
        @Test
        @DisplayName("should still refuse an independent tier's requests beyond its own limit")
        void shouldBlock429_whenIndependentTierIsExhausted() throws Exception {
            initFilterWithPaths(true, 100, 60, "/ws/rs/soapTokens=2/60,/ws/=200/60", "/ws/rs/soapTokens");

            when(request.getRequestURI()).thenReturn("/carlos/ws/rs/soapTokens");
            filter.doFilter(request, response, chain); // 1st — allowed
            filter.doFilter(request, response, chain); // 2nd — allowed
            filter.doFilter(request, response, chain); // 3rd — blocked by its own tier

            verify(response).sendError(eq(429), anyString());
            verify(chain, times(2)).doFilter(request, response);
        }

        /**
         * A request on an independent tier is counted on that tier alone, so it takes nothing from
         * the allowance the address's other traffic shares.
         */
        @Test
        @DisplayName("should leave the global allowance untouched by an independent tier's requests")
        void shouldLeaveGlobalAllowanceUntouched_whenRequestMatchesIndependentTier() throws Exception {
            initFilterWithPaths(true, 2, 60, "/ws/rs/soapTokens=30/60", "/ws/rs/soapTokens");

            HttpServletRequest revocation = requestForPath("/carlos/ws/rs/soapTokens");
            HttpServletResponse revocationResponse = mock(HttpServletResponse.class);
            for (int i = 0; i < 5; i++) {
                filter.doFilter(revocation, revocationResponse, chain);
            }
            verify(revocationResponse, never()).sendError(anyInt(), anyString());

            filter.doFilter(request, response, chain); // 1st ordinary request — allowed
            filter.doFilter(request, response, chain); // 2nd ordinary request — allowed
            verify(response, never()).sendError(anyInt(), anyString());
            filter.doFilter(request, response, chain); // 3rd — global limit of 2 reached
            verify(response).sendError(eq(429), anyString());
        }

        /**
         * An override of {@code WAF_RATE_LIMIT_PATHS} that drops the revocation tier must not leave
         * the route with no limit: an independent entry without its own tier is ignored, and the
         * request keeps the global counter (and the broader tier it now matches).
         */
        @Test
        @DisplayName("should keep the global counter for an independent entry that has no tier of its own")
        void shouldApplyGlobalCounter_whenIndependentPathHasNoTier() throws Exception {
            initFilterWithPaths(true, 1, 60, "/ws/=200/60", "/ws/rs/soapTokens");

            when(request.getRequestURI()).thenReturn("/carlos/ws/rs/soapTokens");
            filter.doFilter(request, response, chain); // 1st — allowed
            filter.doFilter(request, response, chain); // 2nd — blocked by the global limit of 1

            verify(response).sendError(eq(429), anyString());
        }
    }

    @Test
    void shouldReturnTheBrokerJsonError_whenTheLogoutTierIsExhausted() throws Exception {
        initFilterFromShippedProperties();
        var req = new org.springframework.mock.web.MockHttpServletRequest("POST", "/carlos/oneId/backchannelLogout");
        req.setContextPath("/carlos");
        req.setServletPath("/oneId/backchannelLogout");
        req.setRemoteAddr("10.0.0.1");
        var reply = new org.springframework.mock.web.MockHttpServletResponse();
        for (int i = 0; i < 61; i++) {
            filter.doFilter(req, reply, chain);
        }
        verify(chain, times(60)).doFilter(req, reply);
        assertThat(reply.getStatus()).isEqualTo(429);
        assertThat(reply.getContentType()).isEqualTo("application/json;charset=UTF-8");
        assertThat(reply.getContentAsString()).isEqualTo("{\"error\":\"rate_limited\"}");
        assertThat(reply.getHeader("Cache-Control")).isEqualTo("no-store");
        assertThat(reply.getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
        assertThat(Integer.parseInt(reply.getHeader("Retry-After"))).isBetween(1, 60);
    }

    @Test
    void shouldCountChallengeViewsAndProofsSeparately_whenStaffShareAnAddress() throws Exception {
        initFilterFromShippedProperties();
        HttpServletRequest login = requestForPath("/carlos/oneId/login");
        HttpServletRequest callback = requestForPath("/carlos/oneId/callback");
        HttpServletRequest continuation = requestForPath("/carlos/oneId/callbackContinue");
        HttpServletRequest picker = requestForPath("/carlos/oneId/uaoSelect");
        HttpServletRequest view = requestForPath("/carlos/oneId/directChallenge");
        HttpServletRequest proof = requestForPath("/carlos/oneId/directChallenge");
        when(view.getMethod()).thenReturn("GET");
        when(proof.getMethod()).thenReturn("POST");
        for (int i = 0; i < 30; i++) {
            filter.doFilter(login, response, chain);
            filter.doFilter(callback, response, chain);
            if (i < 15) {
                filter.doFilter(continuation, response, chain);
            }
            filter.doFilter(view, response, chain);
            filter.doFilter(proof, response, chain);
            filter.doFilter(picker, response, chain); // Display
            filter.doFilter(picker, response, chain); // Submit
        }
        verify(response, never()).sendError(anyInt(), anyString());
        filter.doFilter(proof, response, chain);
        when(view.getMethod()).thenReturn("HEAD");
        filter.doFilter(view, response, chain);
        verify(chain, times(30)).doFilter(view, response);
        verify(chain, times(30)).doFilter(proof, response);
        verify(response, times(2)).sendError(eq(429), anyString());
    }

    // -------------------------------------------------------------------------
    // IP exemptions
    // -------------------------------------------------------------------------

    @Nested
    @DisplayName("IP exemptions")
    class IpExemptions {

        @Test
        void shouldExemptOnlyTheResolvedClient_whenATrustedProxyForwardsRequests() throws Exception {
            String proxy = "192.0.2.10";
            String client = "198.51.100.24";
            when(mockProperties.isPropertyActive("WAF_RATE_LIMIT_ENABLED")).thenReturn(true);
            when(mockProperties.getProperty("WAF_RATE_LIMIT_MODE")).thenReturn("enforce");
            when(mockProperties.getProperty("WAF_RATE_LIMIT_DEFAULT_REQUESTS")).thenReturn("1");
            when(mockProperties.getProperty("WAF_RATE_LIMIT_EXEMPT_IPS")).thenReturn(client + "," + proxy + ",invalid");
            when(mockProperties.getProperty(XforwardHeaderFilter.TRUSTED_PROXY_IPS_PROPERTY)).thenReturn(proxy);
            filter.init(mock(FilterConfig.class));

            var inbound = new org.springframework.mock.web.MockHttpServletRequest("GET", "/carlos/someAction");
            inbound.setRemoteAddr(proxy);
            inbound.addHeader("X-Forwarded-For", client);
            inbound.addHeader("X-Real-IP", client);
            var resolved = new XforwardHeaderFilter.ModifyRemoteAddress(inbound, Set.of(proxy), Set.of());
            assertThat(resolved.getRemoteAddr()).isEqualTo(client);
            filter.doFilter(resolved, response, chain);
            filter.doFilter(resolved, response, chain);
            verify(chain, times(2)).doFilter(resolved, response);

            // Neither an unresolved proxy nor an invalid address can pass on its own exemption.
            for (String peer : Set.of(proxy, "invalid", "192.0.2.20")) {
                HttpServletRequest unresolved = requestForIp(peer);
                when(unresolved.getHeader("X-Real-IP")).thenReturn(client);
                HttpServletResponse reply = mock(HttpServletResponse.class);
                filter.doFilter(unresolved, reply, chain);
                filter.doFilter(unresolved, reply, chain);
                verify(reply).sendError(eq(429), anyString());
            }
        }

        @Test
        @DisplayName("should exempt configured IPs from rate limiting")
        void shouldExemptConfiguredIps_fromRateLimiting() throws Exception {
            initFilter(true, 1, 60); // very tight limit

            // Use an exempt IP
            when(request.getRemoteAddr()).thenReturn("127.0.0.1");

            // Should never be blocked, even beyond the limit
            for (int i = 0; i < 10; i++) {
                filter.doFilter(request, response, chain);
            }

            verify(response, never()).sendError(anyInt(), anyString());
            verify(chain, org.mockito.Mockito.times(10)).doFilter(request, response);
        }
    }

    // -------------------------------------------------------------------------
    // Detect mode
    // -------------------------------------------------------------------------

    @Nested
    @DisplayName("Detect mode")
    class DetectMode {

        @Test
        @DisplayName("should log but allow request when detect mode and limit exceeded")
        void shouldLogButAllow_whenDetectMode() throws Exception {
            initFilter(false, 2, 60); // detect mode, limit of 2

            for (int i = 0; i < 3; i++) {
                filter.doFilter(request, response, chain);
            }

            // All 3 requests should pass through — detect mode never blocks
            verify(chain, org.mockito.Mockito.times(3)).doFilter(request, response);
            verify(response, never()).sendError(anyInt(), anyString());
        }

        @Test
        @DisplayName("should block immediately when enforce mode and limit exceeded")
        void shouldBlockImmediately_whenEnforceMode() throws Exception {
            initFilter(true, 1, 60); // enforce mode, limit of 1

            filter.doFilter(request, response, chain); // 1st — allowed
            filter.doFilter(request, response, chain); // 2nd — blocked

            verify(chain, org.mockito.Mockito.times(1)).doFilter(request, response);
            verify(response).sendError(eq(429), anyString());
        }
    }

    // -------------------------------------------------------------------------
    // Independent counters per IP
    // -------------------------------------------------------------------------

    @Nested
    @DisplayName("Per-IP counter isolation")
    class PerIpCounterIsolation {

        @Test
        @DisplayName("should track separate counters per client IP")
        void shouldTrackSeparateCounters_perClientIp() throws Exception {
            initFilter(true, 1, 60); // limit of 1 per IP

            // First IP exhausts its limit
            when(request.getRemoteAddr()).thenReturn("10.0.0.1");
            filter.doFilter(request, response, chain); // allowed
            filter.doFilter(request, response, chain); // blocked

            // Second IP still has its own fresh counter
            HttpServletRequest request2 = mock(HttpServletRequest.class);
            when(request2.getRemoteAddr()).thenReturn("10.0.0.2");
            when(request2.getRequestURI()).thenReturn("/carlos/someAction");
            when(request2.getContextPath()).thenReturn("/carlos");

            filter.doFilter(request2, response, chain); // allowed — different IP

            // Verify 2 chains proceeded (1 from IP1, 1 from IP2), and 1 was blocked
            verify(chain, org.mockito.Mockito.times(2)).doFilter(org.mockito.ArgumentMatchers.any(), eq(response));
            verify(response).sendError(eq(429), anyString());
        }
    }

    // -------------------------------------------------------------------------
    // Window reset
    // -------------------------------------------------------------------------

    @Nested
    @DisplayName("Window reset")
    class WindowReset {

        @Test
        @DisplayName("should reset counter when window expires")
        void shouldResetCounter_whenWindowExpires() {
            AtomicLong fakeNow = new AtomicLong(0L);
            FixedWindowCounter counter = new FixedWindowCounter(2, 50L, fakeNow::get);

            assertThat(counter.tryAcquire()).isTrue();  // 1
            assertThat(counter.tryAcquire()).isTrue();  // 2
            assertThat(counter.tryAcquire()).isFalse(); // 3 — exceeds limit

            // Advance clock past the 50ms window — no Thread.sleep needed
            fakeNow.addAndGet(51L);

            // Counter should reset; first request in the new window is allowed
            assertThat(counter.tryAcquire()).isTrue();
        }
    }

    // -------------------------------------------------------------------------
    // Path rate config parsing
    // -------------------------------------------------------------------------

    @Nested
    @DisplayName("Path rate config parsing")
    class PathRateConfigParsing {

        @Test
        @DisplayName("should parse valid path rate config")
        void shouldParsePathRateConfig_withValidFormat() {
            Map<String, RateConfig> result = filter.parsePathRates("/login=10/60,/ws/=200/60");

            assertThat(result).hasSize(2);
            assertThat(result.get("/login").requests).isEqualTo(10);
            assertThat(result.get("/login").windowSeconds).isEqualTo(60);
            assertThat(result.get("/ws/").requests).isEqualTo(200);
            assertThat(result.get("/ws/").windowSeconds).isEqualTo(60);
        }

        @Test
        @DisplayName("should ignore invalid path rate config entries with malformed format")
        void shouldIgnoreInvalidPathRateConfig_withMalformedFormat() {
            // Malformed entries should be skipped silently (with a warning log)
            Map<String, RateConfig> result = filter.parsePathRates("abc/xyz,/valid=5/30,,=10/60");

            // Only the valid entry should be parsed
            assertThat(result).hasSize(1);
            assertThat(result).containsKey("/valid");
            assertThat(result.get("/valid").requests).isEqualTo(5);
        }

        @Test
        @DisplayName("should return empty map for blank path config")
        void shouldReturnEmptyMap_forBlankPathConfig() {
            assertThat(filter.parsePathRates("")).isEmpty();
            assertThat(filter.parsePathRates(null)).isEmpty();
            assertThat(filter.parsePathRates("   ")).isEmpty();
        }
    }

    // -------------------------------------------------------------------------
    // Stale counter eviction
    // -------------------------------------------------------------------------

    @Nested
    @DisplayName("Stale counter eviction")
    class StaleCounterEviction {

        @Test
        @DisplayName("should evict stale counters on cleanup run")
        void shouldEvictStaleCounters_onCleanupRun() throws Exception {
            AtomicLong fakeNow = new AtomicLong(0L);
            // Inject clock before init so counters created by the filter use it
            filter.setClock(fakeNow::get);

            when(mockProperties.isPropertyActive("WAF_RATE_LIMIT_ENABLED")).thenReturn(true);
            when(mockProperties.getProperty("WAF_RATE_LIMIT_MODE")).thenReturn("enforce");
            when(mockProperties.getProperty("WAF_RATE_LIMIT_DEFAULT_REQUESTS")).thenReturn("100");
            when(mockProperties.getProperty("WAF_RATE_LIMIT_DEFAULT_WINDOW_SECONDS")).thenReturn("1"); // 1s = 1000ms
            when(mockProperties.getProperty("WAF_RATE_LIMIT_PATHS")).thenReturn("");
            when(mockProperties.getProperty("WAF_RATE_LIMIT_EXEMPT_IPS")).thenReturn("127.0.0.1,::1");
            when(mockProperties.getProperty("WAF_RATE_LIMIT_CLEANUP_INTERVAL_SECONDS")).thenReturn("300");
            filter.init(mock(FilterConfig.class));

            // Register a counter (windowStart = fakeNow.get() = 0)
            filter.doFilter(request, response, chain);
            assertThat(filter.getCounters()).isNotEmpty();
            int sizeWithActive = filter.getCounters().size();

            // Advance clock by > 2 * windowMillis (window = 1000ms, stale threshold = 2000ms)
            // Deterministic — no Thread.sleep needed
            fakeNow.addAndGet(2100L);

            // Run eviction — all counters should be evicted
            filter.evictStaleCounters();

            assertThat(filter.getCounters().size()).isLessThan(sizeWithActive);
        }

        @Test
        @DisplayName("should cap stored counters when many client IPs rotate")
        void shouldCapStoredCounters_whenManyClientIpsRotate() throws Exception {
            when(mockProperties.isPropertyActive("WAF_RATE_LIMIT_ENABLED")).thenReturn(true);
            when(mockProperties.getProperty("WAF_RATE_LIMIT_MODE")).thenReturn("detect");
            when(mockProperties.getProperty("WAF_RATE_LIMIT_DEFAULT_REQUESTS")).thenReturn("100");
            when(mockProperties.getProperty("WAF_RATE_LIMIT_DEFAULT_WINDOW_SECONDS")).thenReturn("60");
            when(mockProperties.getProperty("WAF_RATE_LIMIT_PATHS")).thenReturn("");
            when(mockProperties.getProperty("WAF_RATE_LIMIT_EXEMPT_IPS")).thenReturn("127.0.0.1,::1");
            when(mockProperties.getProperty("WAF_RATE_LIMIT_CLEANUP_INTERVAL_SECONDS")).thenReturn("300");
            when(mockProperties.getProperty("WAF_RATE_LIMIT_MAX_COUNTERS")).thenReturn("2");
            filter.init(mock(FilterConfig.class));

            for (int i = 1; i <= 5; i++) {
                when(request.getRemoteAddr()).thenReturn("10.0.0." + i);
                filter.doFilter(request, response, chain);
            }

            assertThat(filter.getCounters()).hasSizeLessThanOrEqualTo(2);
        }

        @Test
        @DisplayName("should keep new clients isolated when counter cap is reached")
        void shouldKeepNewClientsIsolated_whenCounterCapReached() throws Exception {
            when(mockProperties.isPropertyActive("WAF_RATE_LIMIT_ENABLED")).thenReturn(true);
            when(mockProperties.getProperty("WAF_RATE_LIMIT_MODE")).thenReturn("enforce");
            when(mockProperties.getProperty("WAF_RATE_LIMIT_DEFAULT_REQUESTS")).thenReturn("1");
            when(mockProperties.getProperty("WAF_RATE_LIMIT_DEFAULT_WINDOW_SECONDS")).thenReturn("60");
            when(mockProperties.getProperty("WAF_RATE_LIMIT_PATHS")).thenReturn("");
            when(mockProperties.getProperty("WAF_RATE_LIMIT_EXEMPT_IPS")).thenReturn("127.0.0.1,::1");
            when(mockProperties.getProperty("WAF_RATE_LIMIT_CLEANUP_INTERVAL_SECONDS")).thenReturn("300");
            when(mockProperties.getProperty("WAF_RATE_LIMIT_MAX_COUNTERS")).thenReturn("2");
            filter.init(mock(FilterConfig.class));

            filter.doFilter(requestForIp("10.0.0.1"), response, chain);
            filter.doFilter(requestForIp("10.0.0.2"), response, chain);

            HttpServletResponse thirdResponse = mock(HttpServletResponse.class);
            filter.doFilter(requestForIp("10.0.0.3"), thirdResponse, chain);
            filter.doFilter(requestForIp("10.0.0.3"), thirdResponse, chain);
            verify(thirdResponse).sendError(eq(429), anyString());

            HttpServletResponse fourthResponse = mock(HttpServletResponse.class);
            filter.doFilter(requestForIp("10.0.0.4"), fourthResponse, chain);

            verify(fourthResponse, never()).sendError(eq(429), anyString());
            assertThat(filter.getCounters()).hasSizeLessThanOrEqualTo(2);
        }

        @Test
        @DisplayName("should cap forwarded-address warning suppression set")
        void shouldCapForwardedWarningSet_whenProxyIpsRotate() throws Exception {
            when(mockProperties.isPropertyActive("WAF_RATE_LIMIT_ENABLED")).thenReturn(true);
            when(mockProperties.getProperty("WAF_RATE_LIMIT_MODE")).thenReturn("detect");
            when(mockProperties.getProperty("WAF_RATE_LIMIT_DEFAULT_REQUESTS")).thenReturn("100");
            when(mockProperties.getProperty("WAF_RATE_LIMIT_DEFAULT_WINDOW_SECONDS")).thenReturn("60");
            when(mockProperties.getProperty("WAF_RATE_LIMIT_PATHS")).thenReturn("");
            when(mockProperties.getProperty("WAF_RATE_LIMIT_EXEMPT_IPS")).thenReturn("127.0.0.1,::1");
            when(mockProperties.getProperty("WAF_RATE_LIMIT_CLEANUP_INTERVAL_SECONDS")).thenReturn("300");
            when(mockProperties.getProperty("WAF_RATE_LIMIT_MAX_COUNTERS")).thenReturn("2");
            when(mockProperties.getProperty(XforwardHeaderFilter.TRUSTED_PROXY_IPS_PROPERTY))
                    .thenReturn("10.0.0.1,10.0.0.2,10.0.0.3,10.0.0.4,10.0.0.5");
            filter.init(mock(FilterConfig.class));

            for (int i = 1; i <= 5; i++) {
                HttpServletRequest forwardedRequest = requestForIp("10.0.0." + i);
                when(forwardedRequest.getHeader("X-Forwarded-For")).thenReturn("192.0.2." + i);
                filter.doFilter(forwardedRequest, response, chain);
            }

            assertThat(filter.forwardedAddressWarningIpCount()).isLessThanOrEqualTo(2);
        }
    }

    // -------------------------------------------------------------------------
    // FixedWindowCounter unit tests
    // -------------------------------------------------------------------------

    @Nested
    @DisplayName("FixedWindowCounter")
    class FixedWindowCounterTests {

        @Test
        @DisplayName("should return true while within limit")
        void shouldReturnTrue_whileWithinLimit() {
            FixedWindowCounter counter = new FixedWindowCounter(3, 60_000L);

            assertThat(counter.tryAcquire()).isTrue();
            assertThat(counter.tryAcquire()).isTrue();
            assertThat(counter.tryAcquire()).isTrue();
        }

        @Test
        @DisplayName("should return false when limit exceeded")
        void shouldReturnFalse_whenLimitExceeded() {
            FixedWindowCounter counter = new FixedWindowCounter(2, 60_000L);

            counter.tryAcquire();
            counter.tryAcquire();

            assertThat(counter.tryAcquire()).isFalse();
        }

        @Test
        @DisplayName("should return positive retry-after seconds when blocked")
        void shouldReturnPositiveRetryAfterSeconds_whenBlocked() {
            FixedWindowCounter counter = new FixedWindowCounter(1, 60_000L);

            counter.tryAcquire(); // consume the only token

            assertThat(counter.retryAfterSeconds()).isGreaterThanOrEqualTo(1L);
        }

        @Test
        @DisplayName("should report stale after two window durations")
        void shouldReportStale_afterTwoWindowDurations() {
            AtomicLong fakeNow = new AtomicLong(0L);
            FixedWindowCounter counter = new FixedWindowCounter(10, 50L, fakeNow::get);
            // Advance clock by > 2 * 50ms — no Thread.sleep needed
            fakeNow.addAndGet(101L);
            assertThat(counter.isStale(fakeNow.get())).isTrue();
        }

        @Test
        @DisplayName("should not report stale within one window duration")
        void shouldNotReportStale_withinOneWindowDuration() {
            AtomicLong fakeNow = new AtomicLong(0L);
            FixedWindowCounter counter = new FixedWindowCounter(10, 60_000L, fakeNow::get);
            assertThat(counter.isStale(fakeNow.get())).isFalse();
        }
    }
    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({"true,false","false,false","true,true","false,true"})
    void shouldRetainRateDecisions_withoutLoggingPrivateRequestOrConfiguredFilePaths(boolean enforce, boolean pathTier) throws Exception {
        String privatePath = "/documents/PRIVATE_patient_report.pdf";
        if (pathTier) initFilterWithPaths(enforce,100,60,privatePath+"=1/60");
        else initFilter(enforce,1,60);
        when(request.getRequestURI()).thenReturn("/carlos"+privatePath);
        try (var capture = io.github.carlos_emr.carlos.test.logging.LogCapture.forLogger("waf.ratelimit")) {
            filter.doFilter(request,response,chain); filter.doFilter(request,response,chain);
            assertThat(capture.messages()).anyMatch(message -> message.contains(enforce ? "RATE BLOCK" : "RATE DETECT"));
            assertThat(String.join("\n",capture.messages())).doesNotContain("PRIVATE_patient_report", ".pdf", privatePath);
        }
        if (enforce) verify(response).sendError(429,"Too Many Requests");
        verify(chain,org.mockito.Mockito.times(enforce ? 1 : 2)).doFilter(request,response);
    }

    // -------------------------------------------------------------------------
    // IPv4 / IPv6 normalization & prefix aggregation (#6777 / #6891)
    // -------------------------------------------------------------------------

    @Nested
    @DisplayName("IPv4/IPv6 key normalization and prefix aggregation")
    class IpKeyNormalization {

        @Test
        @DisplayName("should aggregate distinct IPv6 interface identifiers within the same /64 prefix")
        void shouldAggregateIpv6Clients_withinSameSlash64Prefix() throws Exception {
            initFilter(true, 2, 60);

            HttpServletResponse res1 = mock(HttpServletResponse.class);
            HttpServletResponse res2 = mock(HttpServletResponse.class);
            HttpServletResponse res3 = mock(HttpServletResponse.class);
            HttpServletResponse otherPrefixRes = mock(HttpServletResponse.class);

            filter.doFilter(requestForIp("2001:db8:abcd:1234::1"), res1, chain);
            filter.doFilter(requestForIp("2001:0db8:abcd:1234:ffff:eeee:dddd:cccc"), res2, chain);
            filter.doFilter(requestForIp("2001:db8:abcd:1234::9999"), res3, chain);
            filter.doFilter(requestForIp("2001:db8:abcd:1235::1"), otherPrefixRes, chain);

            verify(res1, never()).sendError(anyInt(), anyString());
            verify(res2, never()).sendError(anyInt(), anyString());
            verify(res3).sendError(eq(429), anyString());
            verify(otherPrefixRes, never()).sendError(anyInt(), anyString());
            assertThat(filter.getCounters().keySet()).containsExactlyInAnyOrder(
                    "2001:db8:abcd:1234:0:0:0:0/64",
                    "2001:db8:abcd:1235:0:0:0:0/64");
        }

        @Test
        @DisplayName("should unwrap IPv4-mapped IPv6 addresses onto the same IPv4 /32 bucket")
        void shouldShareIpv4Bucket_forIpv4AndIpv4MappedIpv6() throws Exception {
            initFilter(true, 2, 60);

            HttpServletResponse res1 = mock(HttpServletResponse.class);
            HttpServletResponse res2 = mock(HttpServletResponse.class);
            HttpServletResponse res3 = mock(HttpServletResponse.class);
            HttpServletResponse adjacentRes = mock(HttpServletResponse.class);

            filter.doFilter(requestForIp("192.0.2.10"), res1, chain);
            filter.doFilter(requestForIp("::ffff:192.0.2.10"), res2, chain);
            filter.doFilter(requestForIp("0:0:0:0:0:ffff:192.0.2.10"), res3, chain);
            filter.doFilter(requestForIp("192.0.2.11"), adjacentRes, chain);

            verify(res1, never()).sendError(anyInt(), anyString());
            verify(res2, never()).sendError(anyInt(), anyString());
            verify(res3).sendError(eq(429), anyString());
            verify(adjacentRes, never()).sendError(anyInt(), anyString());
            assertThat(filter.getCounters().keySet()).containsExactlyInAnyOrder("192.0.2.10", "192.0.2.11");
        }

        @Test
        @DisplayName("should respect configurable WAF_RATE_LIMIT_IPV6_PREFIX_LENGTH and fall back to 64 on invalid values")
        void shouldConfigureIpv6PrefixLength_andFallbackWhenInvalid() throws Exception {
            when(mockProperties.getProperty(RateLimitFilter.IPV6_PREFIX_LENGTH_PROPERTY)).thenReturn("48");
            initFilter(true, 1, 60);
            assertThat(filter.getIpv6PrefixLength()).isEqualTo(48);

            HttpServletResponse res1 = mock(HttpServletResponse.class);
            HttpServletResponse res2 = mock(HttpServletResponse.class);
            filter.doFilter(requestForIp("2001:db8:abcd:0001::1"), res1, chain);
            filter.doFilter(requestForIp("2001:db8:abcd:0002::9"), res2, chain);
            verify(res2).sendError(eq(429), anyString());
            assertThat(filter.getCounters().keySet()).containsExactly("2001:db8:abcd:0:0:0:0:0/48");

            // Out-of-range, blank, and non-numeric values fall back cleanly to /64
            for (String invalid : new String[]{"   ", "0", "129", "-1", "not-a-number"}) {
                filter.destroy();
                filter = new RateLimitFilter();
                when(mockProperties.getProperty(RateLimitFilter.IPV6_PREFIX_LENGTH_PROPERTY)).thenReturn(invalid);
                initFilter(true, 10, 60);
                assertThat(filter.getIpv6PrefixLength()).as("invalid prefix %s", invalid).isEqualTo(64);
            }
        }

        @Test
        @DisplayName("should match exempt IPs by exact host address before IPv6 /64 prefix masking")
        void shouldMatchExemptIpsByExactHost_beforeIpv6PrefixMasking() throws Exception {
            initFilter(true, 1, 60);

            // Both loopback forms (::1 and expanded, plus IPv4-mapped loopback) are exempt
            for (String loopback : new String[]{"127.0.0.1", "::ffff:127.0.0.1", "::1", "0:0:0:0:0:0:0:1"}) {
                HttpServletResponse res = mock(HttpServletResponse.class);
                filter.doFilter(requestForIp(loopback), res, chain);
                filter.doFilter(requestForIp(loopback), res, chain);
                verify(res, never()).sendError(anyInt(), anyString());
            }

            // Blank remoteAddr is not exempt
            HttpServletResponse blankRes = mock(HttpServletResponse.class);
            filter.doFilter(requestForIp("   "), blankRes, chain);
            filter.doFilter(requestForIp("   "), blankRes, chain);
            verify(blankRes).sendError(eq(429), anyString());

            // ::2 shares ::/64 with ::1, so it MUST NOT inherit ::1's exemption
            HttpServletResponse nonLoopbackRes = mock(HttpServletResponse.class);
            filter.doFilter(requestForIp("::2"), nonLoopbackRes, chain);
            filter.doFilter(requestForIp("::2"), nonLoopbackRes, chain);
            verify(nonLoopbackRes).sendError(eq(429), anyString());
        }

        @Test
        @DisplayName("should handle brackets, IPv6 zone IDs, non-IP strings, non-byte-aligned prefixes, and blanks safely")
        void shouldNormalizeEdgeCaseIpInputs_withoutThrowing() throws Exception {
            assertThat(RateLimitFilter.normalizeRateLimitKey("[2001:db8:1:2::5]", 64))
                    .isEqualTo("2001:db8:1:2:0:0:0:0/64");
            assertThat(RateLimitFilter.normalizeRateLimitKey("[unclosed", 64)).isEqualTo("[unclosed");
            assertThat(RateLimitFilter.normalizeRateLimitKey("fe80::1%eth0", 64))
                    .isEqualTo("fe80:0:0:0:0:0:0:0/64");
            assertThat(RateLimitFilter.normalizeRateLimitKey("host%1", 64)).isEqualTo("host%1");
            assertThat(RateLimitFilter.normalizeRateLimitKey("2001:db8:abcd:ffff::1", 52))
                    .isEqualTo("2001:db8:abcd:f000:0:0:0:0/52");
            assertThat(RateLimitFilter.normalizeRateLimitKey("2001:db8::1", 128))
                    .isEqualTo("2001:db8:0:0:0:0:0:1/128");
            assertThat(RateLimitFilter.normalizeRateLimitKey("2001:db8::1", -8))
                    .isEqualTo("0:0:0:0:0:0:0:0/1");
            assertThat(RateLimitFilter.normalizeRateLimitKey("2001:db8::1", 256))
                    .isEqualTo("2001:db8:0:0:0:0:0:1/128");
            assertThat(RateLimitFilter.normalizeRateLimitKey("not-an-ip", 64)).isEqualTo("not-an-ip");
            assertThat(RateLimitFilter.normalizeRateLimitKey("   ", 64)).isEmpty();
            assertThat(RateLimitFilter.normalizeRateLimitKey(null, 64)).isEmpty();
            assertThat(RateLimitFilter.canonicalExactIp("::ffff:10.1.2.3")).isEqualTo("10.1.2.3");
            assertThat(RateLimitFilter.canonicalExactIp("not-an-ip")).isEqualTo("not-an-ip");
            assertThat(RateLimitFilter.canonicalExactIp(null)).isEmpty();

            // Leading-comma X-Forwarded-For (empty first hop) and repeated trusted-proxy mismatch suppression
            when(mockProperties.getProperty(XforwardHeaderFilter.TRUSTED_PROXY_IPS_PROPERTY)).thenReturn("10.0.0.1");
            initFilter(true, 10, 60);
            HttpServletRequest emptyFirstHop = requestForIp("10.0.0.1");
            when(emptyFirstHop.getHeader("X-Forwarded-For")).thenReturn(" , 203.0.113.5");
            filter.doFilter(emptyFirstHop, mock(HttpServletResponse.class), chain);
            assertThat(filter.forwardedAddressWarningIpCount()).isZero();

            HttpServletRequest mismatchReq = requestForIp("10.0.0.1");
            when(mismatchReq.getHeader("X-Forwarded-For")).thenReturn("203.0.113.5");
            filter.doFilter(mismatchReq, mock(HttpServletResponse.class), chain);
            filter.doFilter(mismatchReq, mock(HttpServletResponse.class), chain);
            assertThat(filter.forwardedAddressWarningIpCount()).isEqualTo(1);

            // Exempt loopback IP carrying X-Forwarded-For, X-Real-IP, or Forwarded must NOT be
            // exempted from rate limiting and must record a mismatch warning.
            filter.destroy();
            filter = new RateLimitFilter();
            when(mockProperties.getProperty(XforwardHeaderFilter.TRUSTED_PROXY_IPS_PROPERTY)).thenReturn("");
            initFilter(true, 1, 60);

            HttpServletRequest loopbackXff = requestForIp("127.0.0.1");
            when(loopbackXff.getHeader("X-Forwarded-For")).thenReturn("203.0.113.9");
            HttpServletResponse resp1 = mock(HttpServletResponse.class);
            filter.doFilter(loopbackXff, resp1, chain);
            filter.doFilter(loopbackXff, resp1, chain);
            verify(resp1).sendError(eq(429), anyString());
            assertThat(filter.forwardedAddressWarningIpCount()).isEqualTo(1);

            HttpServletRequest loopbackRealIp = requestForIp("::1");
            when(loopbackRealIp.getHeader("X-Forwarded-For")).thenReturn("   ");
            when(loopbackRealIp.getHeader("X-Real-IP")).thenReturn("203.0.113.10");
            HttpServletResponse resp2 = mock(HttpServletResponse.class);
            filter.doFilter(loopbackRealIp, resp2, chain);
            filter.doFilter(loopbackRealIp, resp2, chain);
            verify(resp2).sendError(eq(429), anyString());

            HttpServletRequest loopbackForwarded = requestForIp("0:0:0:0:0:0:0:1");
            when(loopbackForwarded.getHeader("X-Real-IP")).thenReturn("   ");
            when(loopbackForwarded.getHeader("Forwarded")).thenReturn("for=203.0.113.11");
            HttpServletResponse resp3 = mock(HttpServletResponse.class);
            filter.doFilter(loopbackForwarded, resp3, chain);
            verify(resp3).sendError(eq(429), anyString());

            HttpServletRequest loopbackBlankAll = requestForIp("127.0.0.1");
            when(loopbackBlankAll.getHeader("Forwarded")).thenReturn("   ");
            HttpServletResponse resp4 = mock(HttpServletResponse.class);
            filter.doFilter(loopbackBlankAll, resp4, chain);
            verify(resp4, never()).sendError(eq(429), anyString());

            // Untrusted non-exempt IP supplying X-Forwarded-For exercises debug-only logging and suppression.
            HttpServletRequest untrustedXff = requestForIp("198.51.100.77");
            when(untrustedXff.getHeader("X-Forwarded-For")).thenReturn("203.0.113.55");
            filter.doFilter(untrustedXff, mock(HttpServletResponse.class), chain);
            filter.doFilter(untrustedXff, mock(HttpServletResponse.class), chain);
        }

        @Test
        @DisplayName("should safely report empty state when filter is disabled")
        void shouldReturnEmptyState_whenDisabled() throws Exception {
            initFilterDisabled();
            assertThat(filter.getCounters()).isEmpty();
            assertThat(filter.forwardedAddressWarningIpCount()).isZero();
            filter.evictStaleCounters();
            filter.destroy();
        }
    }

    // -------------------------------------------------------------------------
    // Bounded Caffeine eviction & concurrency (#6777 / #6891)
    // -------------------------------------------------------------------------

    @Nested
    @DisplayName("Bounded Caffeine eviction under contention")
    class BoundedCaffeineEviction {

        @Test
        @DisplayName("should keep counter cache bounded under concurrent rotating clients without losing hot-client enforcement")
        void shouldStayBoundedAndRetainHotClient_underConcurrentRotatingTraffic() throws Exception {
            when(mockProperties.isPropertyActive("WAF_RATE_LIMIT_ENABLED")).thenReturn(true);
            when(mockProperties.getProperty("WAF_RATE_LIMIT_MODE")).thenReturn("enforce");
            when(mockProperties.getProperty("WAF_RATE_LIMIT_DEFAULT_REQUESTS")).thenReturn("5");
            when(mockProperties.getProperty("WAF_RATE_LIMIT_DEFAULT_WINDOW_SECONDS")).thenReturn("60");
            when(mockProperties.getProperty("WAF_RATE_LIMIT_PATHS")).thenReturn("");
            when(mockProperties.getProperty("WAF_RATE_LIMIT_EXEMPT_IPS")).thenReturn("127.0.0.1,::1");
            when(mockProperties.getProperty("WAF_RATE_LIMIT_CLEANUP_INTERVAL_SECONDS")).thenReturn("300");
            when(mockProperties.getProperty("WAF_RATE_LIMIT_MAX_COUNTERS")).thenReturn("64");
            filter.init(mock(FilterConfig.class));

            // Warm cache to capacity so Caffeine's W-TinyLFU frequency sketch is active (as on a live server at capacity)
            for (int i = 1; i <= 64; i++) {
                filter.doFilter(requestForIp("198.51.101." + i), mock(HttpServletResponse.class), chain);
            }
            filter.evictStaleCounters();

            // Prime a hot client well past its limit so W-TinyLFU records high frequency and promotes it
            HttpServletResponse hotResp = mock(HttpServletResponse.class);
            for (int i = 0; i < 12; i++) {
                filter.doFilter(requestForIp("198.51.100.42"), hotResp, chain);
            }
            verify(hotResp, org.mockito.Mockito.atLeastOnce()).sendError(eq(429), anyString());
            filter.evictStaleCounters();

            // Flood concurrently from 8 threads x 40 rotating single-hit IPs (320 > maxCounterEntries)
            int threadCount = 8;
            var pool = java.util.concurrent.Executors.newFixedThreadPool(threadCount);
            try {
                java.util.List<java.util.concurrent.Future<?>> futures = new java.util.ArrayList<>();
                for (int t = 0; t < threadCount; t++) {
                    final int threadIdx = t;
                    futures.add(pool.submit(() -> {
                        for (int i = 1; i <= 40; i++) {
                            try {
                                filter.doFilter(
                                        requestForIp("203.0." + threadIdx + "." + i),
                                        mock(HttpServletResponse.class),
                                        mock(FilterChain.class));
                            } catch (Exception e) {
                                throw new RuntimeException(e);
                            }
                        }
                    }));
                }
                for (var f : futures) {
                    f.get();
                }
            } finally {
                pool.shutdownNow();
            }

            assertThat(filter.getCounters().size()).isLessThanOrEqualTo(64);
            assertThat(filter.getCounters()).containsKey("198.51.100.42");
            HttpServletResponse postFloodResp = mock(HttpServletResponse.class);
            filter.doFilter(requestForIp("198.51.100.42"), postFloodResp, chain);
            verify(postFloodResp).sendError(eq(429), anyString());
        }

        @Test
        @DisplayName("should expire shorter global counters independently of longer path-tier windows")
        void shouldExpireEachTierIndependently_withPerEntryCounterExpiry() throws Exception {
            var fakeNow = new java.util.concurrent.atomic.AtomicLong(10_000L);
            filter.setClock(fakeNow::get);
            initFilterWithPaths(true, 10, 1, "/login=5/60");

            HttpServletRequest loginReq = requestForIp("198.51.100.77");
            when(loginReq.getRequestURI()).thenReturn("/carlos/login");
            filter.doFilter(loginReq, mock(HttpServletResponse.class), chain);
            assertThat(filter.getCounters()).containsKeys("198.51.100.77", "198.51.100.77|/login");

            // After 2.5s the 1s global counter is stale (> 2s) while the 60s /login counter stays live (< 120s)
            fakeNow.addAndGet(2_500L);
            filter.evictStaleCounters();
            assertThat(filter.getCounters()).doesNotContainKey("198.51.100.77");
            assertThat(filter.getCounters()).containsKey("198.51.100.77|/login");

            // Exercise all three Expiry callbacks directly and verify monotonic ticker against backward steps
            var expiry = new RateLimitFilter.CounterExpiry();
            var shortCounter = new RateLimitFilter.FixedWindowCounter(10, 1_000L, fakeNow::get);
            long expectedNanos = java.util.concurrent.TimeUnit.SECONDS.toNanos(2L);
            assertThat(expiry.expireAfterCreate("k", shortCounter, 0L)).isEqualTo(expectedNanos);
            assertThat(expiry.expireAfterUpdate("k", shortCounter, 0L, 0L)).isEqualTo(expectedNanos);
            assertThat(expiry.expireAfterRead("k", shortCounter, 0L, 0L)).isEqualTo(expectedNanos);

            var steppingClock = new java.util.concurrent.atomic.AtomicLong(5_000L);
            var ticker = RateLimitFilter.monotonicClockTicker(steppingClock::get);
            assertThat(ticker.read()).isZero();
            steppingClock.set(6_500L);
            long t1 = ticker.read();
            assertThat(t1).isEqualTo(java.util.concurrent.TimeUnit.MILLISECONDS.toNanos(1_500L));
            steppingClock.set(4_000L);
            assertThat(ticker.read()).isEqualTo(t1);
        }
    }

}
