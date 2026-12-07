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

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContextFilter;
import io.github.carlos_emr.carlos.commn.dao.SecurityDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.managers.UserSessionManagerImpl;
import io.github.carlos_emr.carlos.security.AccountLivenessResolver;
import io.github.carlos_emr.carlos.commn.model.ServiceAccessToken;
import io.github.carlos_emr.carlos.login.OscarOAuthDataProvider;
import io.github.carlos_emr.carlos.login.OscarRequestTokenService;
import io.github.carlos_emr.carlos.sec.LoginFilter;
import io.github.carlos_emr.carlos.sec.RejectingTokenManager;
import io.github.carlos_emr.carlos.webserv.oauth.AccessToken;
import io.github.carlos_emr.carlos.webserv.oauth.AccessTokenResource;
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
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.FormParam;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.MediaType;
import org.apache.catalina.startup.Tomcat;
import org.apache.cxf.Bus;
import org.apache.cxf.endpoint.Server;
import org.apache.cxf.jaxrs.JAXRSServerFactoryBean;
import org.apache.cxf.jaxrs.provider.FormEncodingProvider;
import org.apache.cxf.transport.servlet.CXFNonSpringServlet;
import org.apache.tomcat.util.descriptor.web.FilterDef;
import org.apache.tomcat.util.descriptor.web.FilterMap;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AutoClose;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.util.ReflectionTestUtils;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Live Tomcat 11 + CXF JAX-RS tests with {@link LoginFilter}, a configured token manager, and
 * {@link ChartProgramContextFilter} for the
 * hardened {@code /ws/oauth/*} and {@code /ws/services/*} endpoints (issues #6677 / #6854).
 *
 * <p>Exercises the real CXF JAX-RS pipeline with {@link OAuthRequestGuardInInterceptor},
 * {@link OAuthInterceptor}, {@link FormEncodingProvider} ({@code formParamsMaxSize=8192}),
 * {@code maxFormParameterSize=8192}, {@code maxFormParameterCount=16}, and
 * {@link OAuth1ExceptionMapper} for:</p>
 * <ul>
 *   <li>Unauthenticated {@code POST /ws/oauth/authorize} (401 before form binding);</li>
 *   <li>Fixed-length and chunked oversized {@code POST /ws/oauth/authorize} (413);</li>
 *   <li>Excess form-parameter count (> 16) on authenticated POST (413);</li>
 *   <li>Normal authenticated consent approval (200 with {@code oauth_verifier});</li>
 *   <li>Form-encoded {@code POST /ws/oauth/initiate}, {@code POST /ws/oauth/token}, and
 *       {@code POST /ws/services/*} (fixed-length and chunked) preserving body OAuth and form
 *       parameters end-to-end when {@link ChartProgramContextFilter} skips pre-CXF parsing.</li>
 * </ul>
 *
 * @since 2026-12-06
 */
@Tag("integration")
@Tag("security")
@DisplayName("OAuth /ws/oauth/* and /ws/services/* request bounds and form parameter preservation over live HTTP")
class OAuthAuthorizeHardeningIntegrationTest {

    private static final String TEST_AUTH_HEADER = "X-Test-Auth-User";
    private static final String TEST_NONCE_HEADER = "X-Test-Stage-Nonce";
    private static final String CONSUMER_KEY = "consumer-key";
    private static final String CONSUMER_SECRET = "consumer-secret";
    private static final int SECURITY_NO = 42;

    private static java.nio.file.Path baseDir;
    private static Tomcat tomcat;
    private static int port;
    private static Bus serverBus;
    private static Server oauthServer;
    private static Server restServer;
    private static OscarOAuthDataProvider provider;
    private static ProviderDao providerDao;
    private static SecurityDao securityDao;
    private static AccountLivenessResolver accountLivenessResolver;
    @AutoClose
    private static AutoCloseable tokenManagerConfiguration;

    /**
     * Minimal form-accepting JAX-RS resource exposed under {@code /ws/services/oauth/info} to
     * verify form-body parameter preservation through {@link OAuthInterceptor} on live Tomcat 11.
     */
    @Path("/oauth/info")
    public static class FormEchoService {
        /**
         * Echoes the received form parameter from both JAX-RS {@code @FormParam} binding and
         * {@link HttpServletRequest#getParameter(String)}.
         *
         * @param note String form parameter bound by JAX-RS
         * @param request HttpServletRequest the CXF-injected servlet request
         * @return String combined echo of both views
         */
        @POST
        @Consumes(MediaType.APPLICATION_FORM_URLENCODED)
        @Produces(MediaType.TEXT_PLAIN)
        public String echoForm(@FormParam("note") String note, @Context HttpServletRequest request) {
            return "form=" + note + ";param=" + request.getParameter("note");
        }
    }

    @BeforeAll
    static void startServer() throws Exception {
        tokenManagerConfiguration = RejectingTokenManager.configure();
        provider = mock(OscarOAuthDataProvider.class);
        providerDao = mock(ProviderDao.class);
        securityDao = mock(SecurityDao.class);
        accountLivenessResolver = mock(AccountLivenessResolver.class);
        baseDir = Files.createTempDirectory("carlos-oauth-hardening");
        java.nio.file.Path docBase = Files.createDirectories(baseDir.resolve("webapp"));

        tomcat = new Tomcat();
        tomcat.setBaseDir(Files.createDirectories(baseDir.resolve("tomcat")).toString());
        tomcat.setPort(0);
        tomcat.getConnector().setProperty("address", "127.0.0.1");
        // With Expect: 100-continue, the client only sends the form if Tomcat reads it.
        tomcat.getConnector().setProperty("continueResponseTiming", "onRead");
        tomcat.getHost().setAutoDeploy(false);

        org.apache.catalina.Context context = tomcat.addContext("/carlos", docBase.toString());
        context.setParentClassLoader(OAuthAuthorizeHardeningIntegrationTest.class.getClassLoader());
        Tomcat.initWebappDefaults(context);

        // Synthetic test-only session seeding filter (active only when request carries test headers).
        addFilter(context, "test-session-seed", new Filter() {
            @Override
            public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain)
                    throws IOException, ServletException {
                HttpServletRequest http = (HttpServletRequest) request;
                String user = http.getHeader(TEST_AUTH_HEADER);
                if (user != null) {
                    HttpSession session = http.getSession(true);
                    session.setAttribute("user", user);
                    // AuthorizeResource re-reads the session's login before approving consent.
                    session.setAttribute(UserSessionManagerImpl.KEY_USER_SECURITY_CODE, SECURITY_NO);
                    String nonce = http.getHeader(TEST_NONCE_HEADER);
                    if (nonce != null) {
                        session.setAttribute("oauth.authorize.nonce.req-tok-1", nonce);
                    }
                }
                chain.doFilter(request, response);
            }
        });
        LoginFilter loginFilter = new LoginFilter();
        // The seeded session is a signed-in login; LoginFilter re-checks it is still live on every request.
        ReflectionTestUtils.invokeMethod(loginFilter, "setAccountLivenessResolver", accountLivenessResolver);
        addFilter(context, "LoginFilter", loginFilter);
        addFilter(context, "ChartProgramContextFilter", new ChartProgramContextFilter());

        CXFNonSpringServlet cxfServlet = new CXFNonSpringServlet() {
            @Override
            protected void loadBus(ServletConfig servletConfig) {
                super.loadBus(servletConfig);
                serverBus = getBus();

                OAuth1ParamParser paramParser = new OAuth1ParamParser();
                OAuth1SignatureVerifierImplementation verifier =
                        new OAuth1SignatureVerifierImplementation(provider);

                OscarRequestTokenService initiateResource = new OscarRequestTokenService(provider, paramParser);
                ReflectionTestUtils.setField(initiateResource, "verifier", verifier);

                AuthorizeResource authorizeResource = new AuthorizeResource();
                ReflectionTestUtils.setField(authorizeResource, "provider", provider);
                ReflectionTestUtils.setField(authorizeResource, "providerDao", providerDao);
                ReflectionTestUtils.setField(authorizeResource, "securityDao", securityDao);

                AccessTokenResource tokenResource = new AccessTokenResource(provider, paramParser, verifier);

                FormEncodingProvider<Object> formProvider = new FormEncodingProvider<>();
                formProvider.setFormParamsMaxSize(OAuthRequestGuardInInterceptor.MAX_BODY_BYTES);

                JAXRSServerFactoryBean oauthFactory = new JAXRSServerFactoryBean();
                oauthFactory.setBus(serverBus);
                oauthFactory.setAddress("/oauth");
                oauthFactory.setServiceBeans(List.of(initiateResource, authorizeResource, tokenResource));
                oauthFactory.setInInterceptors(List.of(new OAuthRequestGuardInInterceptor()));
                oauthFactory.setProviders(List.of(formProvider, new OAuth1ExceptionMapper()));
                oauthFactory.setExtensionMappings(new java.util.LinkedHashMap<>(OAuthRequestGuardInInterceptor.MEDIA_TYPE_EXTENSIONS));
                oauthFactory.setProperties(Map.of(
                        "maxFormParameterSize", "8192",
                        "maxFormParameterCount", "16"));
                oauthServer = oauthFactory.create();

                OAuthInterceptor oauthInterceptor = new OAuthInterceptor();
                ReflectionTestUtils.setField(oauthInterceptor, "oauthDataProvider", provider);
                ReflectionTestUtils.setField(oauthInterceptor, "providerDao", providerDao);
                ReflectionTestUtils.setField(oauthInterceptor, "accountLivenessResolver", accountLivenessResolver);
                ReflectionTestUtils.setField(oauthInterceptor, "verifier", verifier);

                JAXRSServerFactoryBean restFactory = new JAXRSServerFactoryBean();
                restFactory.setBus(serverBus);
                restFactory.setAddress("/services");
                restFactory.setServiceBean(new FormEchoService());
                restFactory.setInInterceptors(List.of(oauthInterceptor));
                restFactory.setProviders(List.of(new OAuth1ExceptionMapper()));
                restServer = restFactory.create();
            }
        };
        Tomcat.addServlet(context, "cxf", cxfServlet).setLoadOnStartup(1);
        context.addServletMappingDecoded("/ws/*", "cxf");

        tomcat.start();
        port = tomcat.getConnector().getLocalPort();
    }

    private static void addFilter(org.apache.catalina.Context context, String name, Filter filter) {
        FilterDef definition = new FilterDef();
        definition.setFilterName(name);
        definition.setFilter(filter);
        context.addFilterDef(definition);
        FilterMap mapping = new FilterMap();
        mapping.setFilterName(name);
        mapping.addURLPatternDecoded("/*");
        context.addFilterMap(mapping);
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (restServer != null) {
            restServer.destroy();
        }
        if (oauthServer != null) {
            oauthServer.destroy();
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
    void resetMocks() {
        reset(provider, providerDao, securityDao, accountLivenessResolver);
        when(accountLivenessResolver.isLoginLive(SECURITY_NO)).thenReturn(true);
    }

    /** Makes provider 999998 an active account whose login is the seeded session's. */
    private static void stubLiveProvider() {
        Provider activeProvider = new Provider();
        activeProvider.setProviderNo("999998");
        activeProvider.setStatus("1");
        when(providerDao.getProvider("999998")).thenReturn(activeProvider);
        Security login = new Security();
        login.setId(SECURITY_NO);
        login.setProviderNo("999998");
        login.setBExpireset(0);
        login.setForcePasswordReset(Boolean.FALSE);
        // AuthorizeResource passes a boxed Integer, which resolves to find(Object), not find(int).
        when(securityDao.find((Object) Integer.valueOf(SECURITY_NO))).thenReturn(login);
        when(accountLivenessResolver.isProviderLive("999998")).thenReturn(true);
    }

    @Test
    @DisplayName("should reject unauthenticated POST /ws/oauth/authorize with HTTP 401 before form binding")
    void shouldRejectAnonymousAuthorizePost_withHttp401() throws Exception {
        byte[] largeBody = ("oauth_token=" + "a".repeat(20_000)).getBytes(StandardCharsets.UTF_8);

        HttpResponse<String> response = sendPost("/carlos/ws/oauth/authorize", largeBody, false, null, null);

        assertThat(response.statusCode()).isEqualTo(401);
        assertThat(response.body()).contains("login_required");
        verifyNoInteractions(provider);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", ".xml", ".json"})
    @DisplayName("should refuse anonymous consent before Tomcat asks for the form body")
    void shouldRejectAnonymousConsent_withoutReadingForm(String extension) throws Exception {
        AtomicBoolean bodyRequested = new AtomicBoolean();
        HttpRequest.BodyPublisher form = HttpRequest.BodyPublishers.ofInputStream(() -> {
            bodyRequested.set(true);
            return new ByteArrayInputStream("oauthDecision=allow".getBytes(StandardCharsets.UTF_8));
        });

        HttpResponse<String> response = sendPost("/carlos/ws/oauth/authorize" + extension, form, true, null, null);

        assertThat(response.statusCode()).isEqualTo(401);
        assertThat(response.body()).contains("login_required");
        assertThat(bodyRequested).isFalse();
        assertThat(response.headers().allValues("Set-Cookie")).isEmpty();
        verifyNoInteractions(provider);
    }

    @Test
    @DisplayName("should reject fixed-length POST /ws/oauth/authorize over 8 KiB with HTTP 413")
    void shouldRejectOversizedFixedLengthAuthorizePost_withHttp413() throws Exception {
        byte[] oversized = ("oauth_token=" + "a".repeat(9_000)).getBytes(StandardCharsets.UTF_8);

        HttpResponse<String> response = sendPost("/carlos/ws/oauth/authorize", oversized, false, "999998", "nonce-1");

        assertThat(response.statusCode()).isEqualTo(413);
        verifyNoInteractions(provider);
    }

    @Test
    @DisplayName("should reject chunked/streamed POST /ws/oauth/authorize over 8 KiB with HTTP 413")
    void shouldRejectOversizedChunkedAuthorizePost_withHttp413() throws Exception {
        byte[] oversized = ("oauth_token=" + "b".repeat(12_000)).getBytes(StandardCharsets.UTF_8);

        HttpResponse<String> response = sendPost("/carlos/ws/oauth/authorize", oversized, true, "999998", "nonce-1");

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
                "/carlos/ws/oauth/authorize",
                form.toString().getBytes(StandardCharsets.UTF_8), false, "999998", "nonce-1");

        assertThat(response.statusCode()).isEqualTo(413);
        verifyNoInteractions(provider);
    }

    @Test
    @DisplayName("should complete normal authenticated POST /ws/oauth/authorize within limits")
    void shouldApproveNormalAuthenticatedConsent_withinLimits() throws Exception {
        RequestToken token = new RequestToken(
                new Client(CONSUMER_KEY, CONSUMER_SECRET, "Synthetic App", "https://app.example"),
                "req-tok-1", "req-secret");
        token.setCallback("oob");
        when(provider.getRequestToken("req-tok-1")).thenReturn(token);
        when(provider.finalizeAuthorization(token, "999998")).thenReturn("ver-123");
        stubLiveProvider();

        byte[] body = "oauth_token=req-tok-1&session_authenticity_token=nonce-1&oauthDecision=allow"
                .getBytes(StandardCharsets.UTF_8);
        HttpResponse<String> response = sendPost("/carlos/ws/oauth/authorize", body, false, "999998", "nonce-1");

        assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
        assertThat(response.body()).isEqualTo("oauth_verifier=ver-123");
        verify(provider).finalizeAuthorization(token, "999998");
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    @DisplayName("should preserve form-encoded OAuth body parameters on POST /ws/oauth/initiate (fixed and chunked)")
    void shouldPreserveFormBodyParameters_onInitiatePost(boolean chunked) throws Exception {
        Client client = new Client(CONSUMER_KEY, CONSUMER_SECRET, "Synthetic App", "oob");
        client.setCallbackUri("oob");
        RequestToken issued = new RequestToken(client, "rt-init", "rt-init-secret");
        when(provider.getClient(CONSUMER_KEY)).thenReturn(client);
        when(provider.createRequestToken(any())).thenReturn(issued);

        String path = "/carlos/ws/oauth/initiate";
        Map<String, String> params = baseOAuthParams("nonce-init-" + chunked);
        params.put("oauth_callback", "oob");
        byte[] body = signedFormBody("POST", path, params, CONSUMER_SECRET, "");

        HttpResponse<String> response = sendPost(path, body, chunked, null, null);

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.body()).contains("oauth_token=rt-init")
                .contains("oauth_token_secret=rt-init-secret")
                .contains("oauth_callback_confirmed=true");
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    @DisplayName("should preserve form-encoded OAuth body parameters on POST /ws/oauth/token (fixed and chunked)")
    void shouldPreserveFormBodyParameters_onTokenExchangePost(boolean chunked) throws Exception {
        Client client = new Client(CONSUMER_KEY, CONSUMER_SECRET, "Synthetic App", "oob");
        RequestToken rt = new RequestToken(client, "rt-exch", "rt-exch-secret");
        rt.setVerifier("ver-exch");
        AccessToken at = new AccessToken(client, "at-final", "at-final-secret", 3600L, System.currentTimeMillis() / 1000L);
        when(provider.getClient(CONSUMER_KEY)).thenReturn(client);
        when(provider.getRequestTokenSecret("rt-exch", CONSUMER_KEY)).thenReturn("rt-exch-secret");
        when(provider.getRequestToken("rt-exch")).thenReturn(rt);
        when(provider.createAccessToken(rt)).thenReturn(at);

        String path = "/carlos/ws/oauth/token";
        Map<String, String> params = baseOAuthParams("nonce-token-" + chunked);
        params.put("oauth_token", "rt-exch");
        params.put("oauth_verifier", "ver-exch");
        byte[] body = signedFormBody("POST", path, params, CONSUMER_SECRET, "rt-exch-secret");

        HttpResponse<String> response = sendPost(path, body, chunked, null, null);

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.body()).contains("oauth_token=at-final")
                .contains("oauth_token_secret=at-final-secret");
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    @DisplayName("should preserve form-encoded OAuth body parameters on POST /ws/services/* (fixed and chunked)")
    void shouldPreserveFormBodyParameters_onRestServiceOAuthPost(boolean chunked) throws Exception {
        Client client = new Client(CONSUMER_KEY, CONSUMER_SECRET, "Synthetic App", "oob");
        ServiceAccessToken sat = new ServiceAccessToken();
        sat.setTokenId("at-res");
        sat.setTokenSecret("at-res-secret");
        sat.setProviderNo("999998");
        stubLiveProvider();

        when(provider.getClient(CONSUMER_KEY)).thenReturn(client);
        when(provider.getAccessTokenSecret("at-res", CONSUMER_KEY)).thenReturn("at-res-secret");
        when(provider.findUnexpiredAccessToken("at-res", CONSUMER_KEY)).thenReturn(sat);

        String path = "/carlos/ws/services/oauth/info";
        Map<String, String> params = baseOAuthParams("nonce-rest-" + chunked);
        params.put("oauth_token", "at-res");
        params.put("note", "clinical-form-value");
        byte[] body = signedFormBody("POST", path, params, CONSUMER_SECRET, "at-res-secret");

        HttpResponse<String> response = sendPost(path, body, chunked, null, null);

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.body()).isEqualTo("form=clinical-form-value;param=clinical-form-value");
    }

    private static Map<String, String> baseOAuthParams(String nonce) {
        Map<String, String> params = new LinkedHashMap<>();
        params.put("oauth_consumer_key", CONSUMER_KEY);
        params.put("oauth_signature_method", "HMAC-SHA256");
        params.put("oauth_timestamp", Long.toString(System.currentTimeMillis() / 1000L));
        params.put("oauth_nonce", nonce);
        params.put("oauth_version", "1.0");
        return params;
    }

    private static byte[] signedFormBody(
            String method,
            String path,
            Map<String, String> params,
            String consumerSecret,
            String tokenSecret) throws Exception {
        String baseUrl = "http://127.0.0.1:" + port + path;
        List<Map.Entry<String, String>> sorted = new ArrayList<>(params.entrySet());
        sorted.sort((a, b) -> {
            int cmp = pct(a.getKey()).compareTo(pct(b.getKey()));
            return cmp != 0 ? cmp : pct(a.getValue()).compareTo(pct(b.getValue()));
        });
        StringBuilder norm = new StringBuilder();
        for (int i = 0; i < sorted.size(); i++) {
            if (i > 0) {
                norm.append('&');
            }
            norm.append(pct(sorted.get(i).getKey())).append('=').append(pct(sorted.get(i).getValue()));
        }
        String baseString = method.toUpperCase(Locale.ROOT) + '&' + pct(baseUrl) + '&' + pct(norm.toString());
        String signingKey = pct(consumerSecret) + '&' + pct(tokenSecret);
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(signingKey.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        String signature = Base64.getEncoder().encodeToString(mac.doFinal(baseString.getBytes(StandardCharsets.UTF_8)));

        StringBuilder form = new StringBuilder();
        for (Map.Entry<String, String> entry : params.entrySet()) {
            if (form.length() > 0) {
                form.append('&');
            }
            form.append(URLEncoder.encode(entry.getKey(), StandardCharsets.UTF_8))
                    .append('=')
                    .append(URLEncoder.encode(entry.getValue(), StandardCharsets.UTF_8));
        }
        form.append("&oauth_signature=").append(URLEncoder.encode(signature, StandardCharsets.UTF_8));
        return form.toString().getBytes(StandardCharsets.UTF_8);
    }

    private static String pct(String s) {
        StringBuilder out = new StringBuilder();
        for (byte b : s.getBytes(StandardCharsets.UTF_8)) {
            int c = b & 0xFF;
            if ((c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z')
                    || (c >= '0' && c <= '9') || c == '-' || c == '.' || c == '_' || c == '~') {
                out.append((char) c);
            } else {
                out.append('%');
                String hex = Integer.toHexString(c).toUpperCase(Locale.ROOT);
                if (hex.length() == 1) {
                    out.append('0');
                }
                out.append(hex);
            }
        }
        return out.toString();
    }

    private static HttpResponse<String> sendPost(
            String path, byte[] body, boolean chunked, String authUser, String stagedNonce)
            throws Exception {
        HttpRequest.BodyPublisher publisher = chunked
                ? HttpRequest.BodyPublishers.ofInputStream(() -> new ByteArrayInputStream(body))
                : HttpRequest.BodyPublishers.ofByteArray(body);
        return sendPost(path, publisher, false, authUser, stagedNonce);
    }

    private static HttpResponse<String> sendPost(
            String path, HttpRequest.BodyPublisher publisher, boolean expectContinue, String authUser, String stagedNonce)
            throws Exception {
        try (HttpClient client = HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(Duration.ofSeconds(10))
                .build()) {
            HttpRequest.Builder req = HttpRequest.newBuilder(
                            URI.create("http://127.0.0.1:" + port + path))
                    .timeout(Duration.ofSeconds(20))
                    .header("Content-Type", "application/x-www-form-urlencoded")
                    .expectContinue(expectContinue)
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
