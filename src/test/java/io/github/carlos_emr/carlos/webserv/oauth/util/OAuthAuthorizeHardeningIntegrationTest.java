/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
package io.github.carlos_emr.carlos.webserv.oauth.util;

import io.github.carlos_emr.carlos.login.OscarOAuthDataProvider;
import io.github.carlos_emr.carlos.webserv.oauth.AuthorizeResource;
import io.github.carlos_emr.carlos.webserv.oauth.Client;
import io.github.carlos_emr.carlos.webserv.oauth.OAuth1ExceptionMapper;
import io.github.carlos_emr.carlos.webserv.oauth.RequestToken;
import jakarta.servlet.Filter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletConfig;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import org.apache.catalina.Context;
import org.apache.catalina.startup.Tomcat;
import org.apache.cxf.Bus;
import org.apache.cxf.endpoint.Server;
import org.apache.cxf.jaxrs.JAXRSServerFactoryBean;
import org.apache.cxf.jaxrs.provider.FormEncodingProvider;
import org.apache.cxf.transport.servlet.CXFNonSpringServlet;
import org.apache.tomcat.util.descriptor.web.FilterDef;
import org.apache.tomcat.util.descriptor.web.FilterMap;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.ByteArrayInputStream;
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
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Live Tomcat 11 + CXF JAX-RS integration tests for the hardened {@code /ws/oauth/authorize}
 * endpoint (issues #6677 / #6854).
 *
 * <p>Exercises the real CXF JAX-RS pipeline with {@link OAuthRequestGuardInInterceptor},
 * {@link FormEncodingProvider} ({@code formParamsMaxSize=8192}), {@code maxFormParameterSize=8192},
 * {@code maxFormParameterCount=16}, and {@link OAuth1ExceptionMapper} for:</p>
 * <ul>
 *   <li>Unauthenticated {@code POST /ws/oauth/authorize} (401 before form binding);</li>
 *   <li>Fixed-length oversized {@code POST /ws/oauth/authorize} (413);</li>
 *   <li>Chunked/streamed oversized {@code POST /ws/oauth/authorize} (413);</li>
 *   <li>Excess form-parameter count (> 16) on authenticated POST (413);</li>
 *   <li>Normal authenticated consent approval (200 with {@code oauth_verifier}).</li>
 * </ul>
 *
 * @since 2026-12-06
 */
@Tag("integration")
@Tag("security")
@DisplayName("OAuth /ws/oauth/authorize request bounds and session gate over live HTTP")
class OAuthAuthorizeHardeningIntegrationTest {

    private static final String TEST_AUTH_HEADER = "X-Test-Auth-User";
    private static final String TEST_NONCE_HEADER = "X-Test-Stage-Nonce";

    private static Path baseDir;
    private static Tomcat tomcat;
    private static int port;
    private static Bus serverBus;
    private static Server server;
    private static OscarOAuthDataProvider provider;

    @BeforeAll
    static void startServer() throws Exception {
        provider = mock(OscarOAuthDataProvider.class);
        baseDir = Files.createTempDirectory("carlos-oauth-hardening");
        Path docBase = Files.createDirectories(baseDir.resolve("webapp"));

        tomcat = new Tomcat();
        tomcat.setBaseDir(Files.createDirectories(baseDir.resolve("tomcat")).toString());
        tomcat.setPort(0);
        tomcat.getConnector().setProperty("address", "127.0.0.1");
        tomcat.getHost().setAutoDeploy(false);

        Context context = tomcat.addContext("/carlos", docBase.toString());
        context.setParentClassLoader(OAuthAuthorizeHardeningIntegrationTest.class.getClassLoader());
        Tomcat.initWebappDefaults(context);

        // Synthetic test-only session seeding filter (active only when request carries test headers).
        FilterDef sessionSeeding = new FilterDef();
        sessionSeeding.setFilterName("test-session-seed");
        sessionSeeding.setFilter(new Filter() {
            @Override
            public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain)
                    throws IOException, ServletException {
                HttpServletRequest http = (HttpServletRequest) request;
                String user = http.getHeader(TEST_AUTH_HEADER);
                if (user != null) {
                    HttpSession session = http.getSession(true);
                    session.setAttribute("user", user);
                    String nonce = http.getHeader(TEST_NONCE_HEADER);
                    if (nonce != null) {
                        session.setAttribute("oauth.authorize.nonce.req-tok-1", nonce);
                    }
                }
                chain.doFilter(request, response);
            }
        });
        context.addFilterDef(sessionSeeding);
        FilterMap seedMap = new FilterMap();
        seedMap.setFilterName("test-session-seed");
        seedMap.addURLPatternDecoded("/*");
        context.addFilterMap(seedMap);

        CXFNonSpringServlet cxfServlet = new CXFNonSpringServlet() {
            @Override
            protected void loadBus(ServletConfig servletConfig) {
                super.loadBus(servletConfig);
                serverBus = getBus();

                AuthorizeResource resource = new AuthorizeResource();
                ReflectionTestUtils.setField(resource, "provider", provider);

                FormEncodingProvider<Object> formProvider = new FormEncodingProvider<>();
                formProvider.setFormParamsMaxSize(OAuthRequestGuardInInterceptor.MAX_BODY_BYTES);

                JAXRSServerFactoryBean factory = new JAXRSServerFactoryBean();
                factory.setBus(serverBus);
                factory.setAddress("/oauth");
                factory.setServiceBean(resource);
                factory.setInInterceptors(List.of(new OAuthRequestGuardInInterceptor()));
                factory.setProviders(List.of(formProvider, new OAuth1ExceptionMapper()));
                factory.setProperties(Map.of(
                        "maxFormParameterSize", "8192",
                        "maxFormParameterCount", "16"));
                server = factory.create();
            }
        };
        Tomcat.addServlet(context, "cxf", cxfServlet).setLoadOnStartup(1);
        context.addServletMappingDecoded("/ws/*", "cxf");

        tomcat.start();
        port = tomcat.getConnector().getLocalPort();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.destroy();
        }
        if (serverBus != null) {
            serverBus.shutdown(true);
        }
        if (tomcat != null) {
            try {
                tomcat.stop();
            } finally {
                tomcat.destroy();
            }
        }
    }

    @BeforeEach
    void resetProvider() {
        reset(provider);
    }

    @Test
    @DisplayName("should reject unauthenticated POST /ws/oauth/authorize with HTTP 401 before form binding")
    void shouldRejectAnonymousAuthorizePost_withHttp401() throws Exception {
        byte[] largeBody = ("oauth_token=" + "a".repeat(20_000)).getBytes(StandardCharsets.UTF_8);

        HttpResponse<String> response = sendPost(largeBody, false, null, null);

        assertThat(response.statusCode()).isEqualTo(401);
        assertThat(response.body()).contains("login_required");
        verifyNoInteractions(provider);
    }

    @Test
    @DisplayName("should reject fixed-length POST /ws/oauth/authorize over 8 KiB with HTTP 413")
    void shouldRejectOversizedFixedLengthAuthorizePost_withHttp413() throws Exception {
        byte[] oversized = ("oauth_token=" + "a".repeat(9_000)).getBytes(StandardCharsets.UTF_8);

        HttpResponse<String> response = sendPost(oversized, false, "999998", "nonce-1");

        assertThat(response.statusCode()).isEqualTo(413);
        verifyNoInteractions(provider);
    }

    @Test
    @DisplayName("should reject chunked/streamed POST /ws/oauth/authorize over 8 KiB with HTTP 413")
    void shouldRejectOversizedChunkedAuthorizePost_withHttp413() throws Exception {
        byte[] oversized = ("oauth_token=" + "b".repeat(12_000)).getBytes(StandardCharsets.UTF_8);

        HttpResponse<String> response = sendPost(oversized, true, "999998", "nonce-1");

        assertThat(response.statusCode()).isEqualTo(413);
        verifyNoInteractions(provider);
    }

    @Test
    @DisplayName("should reject authenticated POST /ws/oauth/authorize with more than 16 form parameters with HTTP 413")
    void shouldRejectExcessFormParameterCount_withHttp413() throws Exception {
        StringBuilder form = new StringBuilder("oauth_token=req-tok-1&session_authenticity_token=nonce-1&oauthDecision=allow");
        for (int i = 0; i < 18; i++) {
            form.append("&p").append(i).append("=v");
        }

        HttpResponse<String> response = sendPost(
                form.toString().getBytes(StandardCharsets.UTF_8), false, "999998", "nonce-1");

        assertThat(response.statusCode()).isEqualTo(413);
        verifyNoInteractions(provider);
    }

    @Test
    @DisplayName("should complete normal authenticated POST /ws/oauth/authorize within limits")
    void shouldApproveNormalAuthenticatedConsent_withinLimits() throws Exception {
        RequestToken token = new RequestToken(
                new Client("consumer", "secret", "Synthetic App", "https://app.example"),
                "req-tok-1", "req-secret");
        token.setCallback("oob");
        when(provider.getRequestToken("req-tok-1")).thenReturn(token);
        when(provider.finalizeAuthorization(token, "999998")).thenReturn("ver-123");

        byte[] body = "oauth_token=req-tok-1&session_authenticity_token=nonce-1&oauthDecision=allow"
                .getBytes(StandardCharsets.UTF_8);
        HttpResponse<String> response = sendPost(body, false, "999998", "nonce-1");

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.body()).isEqualTo("oauth_verifier=ver-123");
        verify(provider).finalizeAuthorization(token, "999998");
    }

    private static HttpResponse<String> sendPost(byte[] body, boolean chunked, String authUser, String stagedNonce)
            throws Exception {
        try (HttpClient client = HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(Duration.ofSeconds(10))
                .build()) {
            HttpRequest.BodyPublisher publisher = chunked
                    ? HttpRequest.BodyPublishers.ofInputStream(() -> new ByteArrayInputStream(body))
                    : HttpRequest.BodyPublishers.ofByteArray(body);
            HttpRequest.Builder req = HttpRequest.newBuilder(
                            URI.create("http://127.0.0.1:" + port + "/carlos/ws/oauth/authorize"))
                    .timeout(Duration.ofSeconds(20))
                    .header("Content-Type", "application/x-www-form-urlencoded")
                    .POST(publisher);
            if (authUser != null) {
                req.header(TEST_AUTH_HEADER, authUser);
            }
            if (stagedNonce != null) {
                req.header(TEST_NONCE_HEADER, stagedNonce);
            }
            return client.send(req.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        }
    }
}
