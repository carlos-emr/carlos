/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.app.tracing;

import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.MappingMatch;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.http.server.observation.ServerRequestObservationContext;
import org.springframework.mock.web.MockHttpServletMapping;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.filter.ServerHttpObservationFilter;

import io.github.carlos_emr.carlos.test.logging.LogCapture;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** What the summary says about the requests of an hour, and what it must not say. */
@Tag("unit")
@DisplayName("Times and errors of the addresses")
class RequestTimingsUnitTest {

    private final AtomicLong clock = new AtomicLong();
    private final RequestTimings timings = new RequestTimings(clock::get);
    private final RequestTimingFilter filter = new RequestTimingFilter(timings);

    private List<String> published() {
        try (LogCapture log = LogCapture.forLogger(RequestTimings.class)) {
            timings.publish();
            return log.messages();
        }
    }

    /** A request for the page {@code /FAKE/page}, which the servlet for everything answers. */
    private static MockHttpServletRequest request(String method) {
        MockHttpServletRequest request = new MockHttpServletRequest(method, "/carlos/FAKE/page");
        request.setQueryString("demographic_no=FAKE-4711");
        request.setHttpServletMapping(new MockHttpServletMapping("", "/", "pages", MappingMatch.DEFAULT));
        return request;
    }

    /** A handler that takes its time; {@code pattern} is the address it declares, or {@code null} if none is found. */
    private FilterChain handler(String pattern, int status, long milliseconds) {
        return (request, response) -> {
            if (pattern != null) {
                observed((HttpServletRequest) request).setPathPattern(pattern);
            }
            clock.addAndGet(TimeUnit.MILLISECONDS.toNanos(milliseconds));
            ((HttpServletResponse) response).setStatus(status);
        };
    }

    private static ServerRequestObservationContext observed(HttpServletRequest request) {
        return ServerHttpObservationFilter.findObservationContext(request).orElseThrow();
    }

    private void send(String method, String pattern, int status, long milliseconds) throws Exception {
        filter.doFilter(request(method), new MockHttpServletResponse(), handler(pattern, status, milliseconds));
    }

    @Test
    @DisplayName("should have a line for each address, HTTP method and class of answers")
    void shouldAddUp_byAddressMethodAndClass() throws Exception {
        send("GET", "/chart/open", 200, 10);
        send("GET", "/chart/open", 204, 30);
        send("GET", "/chart/open", 500, 7);
        send("POST", "/chart/open", 303, 5);
        send("GET", "/admin/list", 403, 1);

        assertThat(published()).containsExactly(
                "GET /admin/list 4xx count=1 mean=1ms max=1ms",
                "GET /chart/open 2xx count=2 mean=20ms max=30ms",
                "GET /chart/open 5xx count=1 mean=7ms max=7ms",
                "POST /chart/open 3xx count=1 mean=5ms max=5ms");
    }

    @Test
    @DisplayName("should start again after each summary and be silent if nobody asked for anything")
    void shouldStartAgain_afterEachSummary() throws Exception {
        assertThat(published()).isEmpty();
        send("GET", "/chart/open", 200, 10);
        assertThat(published()).hasSize(1);
        send("GET", "/chart/open", 200, 2);

        assertThat(published()).containsExactly("GET /chart/open 2xx count=1 mean=2ms max=2ms");
        assertThat(published()).isEmpty();
    }

    @Test
    @DisplayName("should lose and double no request while others are counted")
    void shouldCountEachRequestOnce_whilePublishing() throws Exception {
        int threads = 4;
        int each = 2_000;
        long counted = 0;
        try (ExecutorService users = Executors.newFixedThreadPool(threads)) {
            for (int user = 0; user < threads; user++) {
                users.submit(() -> {
                    for (int sent = 0; sent < each; sent++) {
                        send("GET", "/chart/open", 200, 0);
                    }
                    return null;
                });
            }
            users.shutdown();
            while (!users.awaitTermination(1, TimeUnit.MILLISECONDS)) {
                counted += count(published());
            }
        }

        assertThat(counted + count(published())).isEqualTo((long) threads * each);
    }

    private static long count(List<String> lines) {
        return lines.stream().map(Pattern.compile("count=(\\d+)")::matcher).filter(Matcher::find)
                .mapToLong(found -> Long.parseLong(found.group(1))).sum();
    }

    @Test
    @DisplayName("should not contain the address of a request that no page answered")
    void shouldNameTheServlet_whenNoPageIsFound() throws Exception {
        send("GET", null, 404, 1);

        assertThat(published()).containsExactly("GET / 4xx count=1 mean=1ms max=1ms");
    }

    @ParameterizedTest
    @CsvSource(nullValues = "none", value = {
            "PATH, /ws/services/*, /demographics/{id}, /ws/services/demographics/{id}",
            "PATH, /ws/services/*, none, /ws/services/*",
            "EXTENSION, *.js, none, *.js",
            "EXACT, /eform/fixed.jsp, /eform/fixed.jsp, /eform/fixed.jsp"})
    @DisplayName("should name an address as the whole application knows it")
    void shouldNameTheWholeAddress_forEveryServlet(MappingMatch match, String servlet, String pattern, String shown)
            throws Exception {
        MockHttpServletRequest request = request("GET");
        request.setHttpServletMapping(new MockHttpServletMapping("FAKE-4711", servlet, "servlet", match));

        filter.doFilter(request, new MockHttpServletResponse(), handler(pattern, 200, 1));

        assertThat(published()).containsExactly("GET " + shown + " 2xx count=1 mean=1ms max=1ms");
    }

    @Test
    @DisplayName("should not repeat an HTTP method that somebody made up")
    void shouldHideTheMethod_whenItIsUnknown() throws Exception {
        send("FAKE-4711", "/chart/open", 405, 1);

        assertThat(published()).containsExactly("UNKNOWN /chart/open 4xx count=1 mean=1ms max=1ms");
    }

    @Test
    @DisplayName("should count a request that fails as an error")
    void shouldCountAnError_whenARequestFails() {
        MockHttpServletRequest request = request("GET");

        assertThatThrownBy(() -> filter.doFilter(request, new MockHttpServletResponse(), (_, _) -> {
            throw new ServletException("FAKE");
        })).isInstanceOf(ServletException.class);

        assertThat(published()).containsExactly("GET / 5xx count=1 mean=0ms max=0ms");
    }

    @Test
    @DisplayName("should not keep the address of a request beside its pattern")
    void shouldKeepNoAddress_inTheObservation() throws Exception {
        MockHttpServletRequest request = request("GET");

        filter.doFilter(request, new MockHttpServletResponse(), handler("/chart/open", 200, 1));

        assertThat(observed(request).getHighCardinalityKeyValues()).isEmpty();
        assertThat(observed(request).getLowCardinalityKeyValues().toString()).contains("/chart/open")
                .doesNotContain("FAKE");
    }
}
