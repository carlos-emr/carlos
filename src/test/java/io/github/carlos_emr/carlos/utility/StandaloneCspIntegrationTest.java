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
package io.github.carlos_emr.carlos.utility;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.app.RateLimitFilter;
import io.github.carlos_emr.carlos.app.XforwardHeaderFilter;
import jakarta.servlet.DispatcherType;
import jakarta.servlet.Filter;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.catalina.Context;
import org.apache.catalina.startup.Tomcat;
import org.apache.tomcat.util.descriptor.web.ErrorPage;
import org.apache.tomcat.util.descriptor.web.FilterDef;
import org.apache.tomcat.util.descriptor.web.FilterMap;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Embedded Tomcat integration test verifying standalone (non-proxied) baseline
 * {@code Content-Security-Policy} coverage across standard routes, direct streaming views,
 * container error dispatches, exact-origin {@code form-action} exceptions, and
 * {@link RateLimitFilter} IPv6 {@code /64} aggregation through the real servlet container.
 *
 * @since 2026-12-06
 */
@Tag("integration")
@Tag("security")
@DisplayName("Standalone Tomcat CSP and RateLimitFilter integration")
class StandaloneCspIntegrationTest {

    private static final Properties ORIGINAL_PROPERTIES = new Properties();

    @TempDir
    static Path tempDir;

    private static Tomcat tomcat;
    private static HttpClient client;
    private static int port;

    @BeforeAll
    static void startTomcat() throws Exception {
        ORIGINAL_PROPERTIES.putAll(CarlosProperties.getInstance());
        CarlosProperties props = CarlosProperties.getInstance();
        props.setProperty("WAF_TRUSTED_PROXY_IPS", "127.0.0.1");
        props.setProperty("WAF_RATE_LIMIT_ENABLED", "true");
        props.setProperty("WAF_RATE_LIMIT_MODE", "enforce");
        props.setProperty("WAF_RATE_LIMIT_DEFAULT_REQUESTS", "100");
        props.setProperty("WAF_RATE_LIMIT_DEFAULT_WINDOW_SECONDS", "60");
        props.setProperty("WAF_RATE_LIMIT_PATHS", "/login=2/60");
        props.setProperty("WAF_RATE_LIMIT_EXEMPT_IPS", "");
        props.setProperty("WAF_RATE_LIMIT_IPV6_PREFIX_LENGTH", "64");

        Path docBase = Files.createDirectories(tempDir.resolve("webapp"));
        Files.writeString(docBase.resolve("static.txt"), "hello", StandardCharsets.UTF_8);

        tomcat = new Tomcat();
        tomcat.setBaseDir(tempDir.resolve("tomcat").toString());
        tomcat.setPort(0);
        tomcat.getConnector().setProperty("address", "127.0.0.1");
        tomcat.getHost().setAutoDeploy(false);

        Context context = tomcat.addContext("/carlos", docBase.toString());
        registerFilter(context, "XforwardHeader", new XforwardHeaderFilter(),
                List.of(DispatcherType.REQUEST));
        registerFilter(context, "RateLimitFilter", new RateLimitFilter(),
                List.of(DispatcherType.REQUEST));
        registerFilter(context, "ResponseDefaultsFilter", new ResponseDefaultsFilter(),
                List.of(DispatcherType.REQUEST, DispatcherType.ERROR));

        Tomcat.addServlet(context, "app", new HttpServlet() {
            @Override
            protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws IOException {
                String path = req.getServletPath();
                switch (path) {
                    case "/sandbox-stream" -> {
                        resp.setContentType("application/octet-stream");
                        resp.setHeader(ResponseDefaultsFilter.CONTENT_SECURITY_POLICY_HEADER,
                                "sandbox; default-src 'none'");
                        resp.getOutputStream().write("bytes".getBytes(StandardCharsets.UTF_8));
                        resp.flushBuffer();
                    }
                    case "/ws/oauth/authorize" -> {
                        if ("web".equals(req.getParameter("mode"))) {
                            resp.setHeader(ResponseDefaultsFilter.CONTENT_SECURITY_POLICY_HEADER,
                                    ResponseDefaultsFilter.BASELINE_CONTENT_SECURITY_POLICY_WITHOUT_FORM_ACTION
                                            + "; form-action 'self' http://127.0.0.1:41234");
                        }
                        resp.setContentType("text/html;charset=UTF-8");
                        resp.getWriter().write("<form id=\"scopeForm\" method=\"post\"></form>");
                    }
                    case "/trigger-error" -> resp.sendError(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
                    case "/error-page" -> {
                        resp.setContentType("text/html;charset=UTF-8");
                        resp.getWriter().write("<h1>Error</h1>");
                    }
                    default -> {
                        resp.setContentType("text/html;charset=UTF-8");
                        resp.getWriter().write("<p>ok</p>");
                    }
                }
            }
        });
        context.addServletMappingDecoded("/provider/providercontrol", "app");
        context.addServletMappingDecoded("/form/createpdf", "app");
        context.addServletMappingDecoded("/sandbox-stream", "app");
        context.addServletMappingDecoded("/common/OntarioMDRedirect", "app");
        context.addServletMappingDecoded("/ws/oauth/authorize", "app");
        context.addServletMappingDecoded("/login", "app");
        context.addServletMappingDecoded("/trigger-error", "app");
        context.addServletMappingDecoded("/error-page", "app");

        ErrorPage errorPage = new ErrorPage();
        errorPage.setLocation("/error-page");
        context.addErrorPage(errorPage);

        tomcat.start();
        port = tomcat.getConnector().getLocalPort();
        client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    }

    @AfterAll
    static void stopTomcat() throws Exception {
        try {
            if (tomcat != null) {
                tomcat.stop();
                tomcat.destroy();
            }
        } finally {
            CarlosProperties props = CarlosProperties.getInstance();
            props.clear();
            props.putAll(ORIGINAL_PROPERTIES);
        }
    }

    @Test
    @DisplayName("should emit baseline CSP across standard, basic-stack, error, sandbox, and exact-origin form-action routes")
    void shouldEmitExpectedCspHeaders_acrossStandaloneTomcatRoutes() throws Exception {
        HttpResponse<String> standard = get("/carlos/provider/providercontrol", "198.51.100.1");
        assertThat(standard.statusCode()).isEqualTo(200);
        assertThat(standard.headers().allValues("Content-Security-Policy"))
                .containsExactly(ResponseDefaultsFilter.BASELINE_CONTENT_SECURITY_POLICY);

        HttpResponse<String> basicPdf = get("/carlos/form/createpdf", "198.51.100.2");
        assertThat(basicPdf.statusCode()).isEqualTo(200);
        assertThat(basicPdf.headers().allValues("Content-Security-Policy"))
                .containsExactly(ResponseDefaultsFilter.BASELINE_CONTENT_SECURITY_POLICY);

        HttpResponse<String> sandbox = get("/carlos/sandbox-stream", "198.51.100.3");
        assertThat(sandbox.statusCode()).isEqualTo(200);
        assertThat(sandbox.headers().allValues("Content-Security-Policy"))
                .containsExactly(
                        "sandbox; default-src 'none'",
                        ResponseDefaultsFilter.BASELINE_CONTENT_SECURITY_POLICY);

        HttpResponse<String> errorDispatch = get("/carlos/trigger-error", "198.51.100.4");
        assertThat(errorDispatch.statusCode()).isEqualTo(500);
        assertThat(errorDispatch.headers().allValues("Content-Security-Policy"))
                .containsExactly(ResponseDefaultsFilter.BASELINE_CONTENT_SECURITY_POLICY);

        HttpResponse<String> ontarioMd = get("/carlos/common/OntarioMDRedirect", "198.51.100.5");
        assertThat(ontarioMd.statusCode()).isEqualTo(200);
        assertThat(ontarioMd.headers().allValues("Content-Security-Policy"))
                .containsExactly(ResponseDefaultsFilter.ONTARIO_MD_FORM_ACTION_CSP);

        HttpResponse<String> oauthWeb = get("/carlos/ws/oauth/authorize?mode=web", "198.51.100.6");
        assertThat(oauthWeb.statusCode()).isEqualTo(200);
        assertThat(oauthWeb.headers().allValues("Content-Security-Policy"))
                .containsExactly(ResponseDefaultsFilter.BASELINE_CONTENT_SECURITY_POLICY_WITHOUT_FORM_ACTION
                        + "; form-action 'self' http://127.0.0.1:41234");

        HttpResponse<String> oauthOob = get("/carlos/ws/oauth/authorize?mode=oob", "198.51.100.7");
        assertThat(oauthOob.statusCode()).isEqualTo(200);
        assertThat(oauthOob.headers().allValues("Content-Security-Policy"))
                .containsExactly(ResponseDefaultsFilter.BASELINE_CONTENT_SECURITY_POLICY);
    }

    @Test
    @DisplayName("should throttle rotating IPv6 interface IDs in the same /64 on /login and keep baseline CSP on 429")
    void shouldThrottleRotatingIpv6HostsInSameSlash64_onStandaloneTomcat() throws Exception {
        assertThat(get("/carlos/login", "2001:db8:feed:1::1").statusCode()).isEqualTo(200);
        assertThat(get("/carlos/login", "2001:db8:feed:1:aaaa:bbbb:cccc:dddd").statusCode()).isEqualTo(200);
        HttpResponse<String> throttled = get("/carlos/login", "2001:db8:feed:1::9999");
        assertThat(throttled.statusCode()).isEqualTo(429);
        assertThat(throttled.headers().allValues("Content-Security-Policy"))
                .containsExactly(ResponseDefaultsFilter.BASELINE_CONTENT_SECURITY_POLICY);
        assertThat(get("/carlos/login", "2001:db8:feed:2::1").statusCode()).isEqualTo(200);
    }

    private static HttpResponse<String> get(String path, String forwardedIp) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path))
                .header("X-Forwarded-For", forwardedIp)
                .timeout(Duration.ofSeconds(5))
                .GET()
                .build();
        return client.send(request, HttpResponse.BodyHandlers.ofString());
    }

    private static void registerFilter(
            Context context, String name, Filter filter, List<DispatcherType> dispatchers) {
        FilterDef def = new FilterDef();
        def.setFilterName(name);
        def.setFilter(filter);
        context.addFilterDef(def);

        FilterMap map = new FilterMap();
        map.setFilterName(name);
        map.addURLPatternDecoded("/*");
        for (DispatcherType dispatcher : dispatchers) {
            map.setDispatcher(dispatcher.name());
        }
        context.addFilterMap(map);
    }
}
