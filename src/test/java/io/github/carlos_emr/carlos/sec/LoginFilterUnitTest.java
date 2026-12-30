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
package io.github.carlos_emr.carlos.sec;

import java.io.IOException;
import java.util.Date;
import java.util.stream.Stream;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.eform.util.EFormRendererRequestAuthorization;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;

import jakarta.servlet.ServletException;

import org.apache.logging.log4j.Level;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockFilterConfig;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;

import io.github.carlos_emr.carlos.managers.UserSessionManagerImpl;
import io.github.carlos_emr.carlos.security.AccountLivenessResolver;
import io.github.carlos_emr.carlos.utility.SessionConstants;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link LoginFilter#inListOfExemptions(String, String, String[])}.
 *
 * <p>Validates that URL exemption matching enforces proper path boundaries
 * to prevent authentication bypass via crafted URLs (CWE-287).</p>
 *
 * @since 2026-04-08
 */
@Tag("unit")
@Tag("security")
@DisplayName("LoginFilter URL exemption matching")
class LoginFilterUnitTest extends CarlosUnitTestBase {

    private static final String CONTEXT_PATH = "/carlos";
    private static final Integer LIVE_SECURITY_CODE = 42;
    private LoginFilter filter;
    private AccountLivenessResolver accountLivenessResolver;

    @BeforeEach
    void setUp() {
        accountLivenessResolver = mock(AccountLivenessResolver.class);
        when(accountLivenessResolver.isLoginLive(LIVE_SECURITY_CODE)).thenReturn(true);
        registerMock(AccountLivenessResolver.class, accountLivenessResolver);
        filter = new LoginFilter();
        filter.setAccountLivenessResolver(accountLivenessResolver);
    }

    @Nested
    @DisplayName("Unauthenticated route handling")
    class UnauthenticatedRouteHandling {

        @Test
        @DisplayName("An expired session on a protected page redirects to sign-in without a logout broadcast")
        void shouldRedirectToSignIn_whenSessionAlreadyExpired() throws Exception {
            MockHttpServletRequest request = request("GET", CONTEXT_PATH + "/provider/ViewProviderControl");
            request.setRequestedSessionId("expired");
            request.setRequestedSessionIdValid(false);
            MockHttpServletResponse response = new MockHttpServletResponse();
            MockFilterChain chain = new MockFilterChain();

            filter.doFilter(request, response, chain);

            assertThat(chain.getRequest()).isNull();
            assertThat(response.getRedirectedUrl()).isEqualTo(CONTEXT_PATH + "/index");
        }

        @Test
        @DisplayName("should redirect protected browser route when unauthenticated")
        void shouldRedirectProtectedBrowserRoute_whenUnauthenticated()
                throws ServletException, IOException {
            MockHttpServletRequest request = request("GET", CONTEXT_PATH + "/provider/ViewProviderControl");
            MockHttpServletResponse response = new MockHttpServletResponse();

            filter.doFilter(request, response, new MockFilterChain());

            assertThat(response.getRedirectedUrl()).isEqualTo(CONTEXT_PATH + "/logoutPage");
        }

        @Test
        @DisplayName("should reject unauthenticated request whose encoded dot segment leaves an exempt prefix")
        void shouldRejectUnauthenticatedRequest_whenEncodedDotSegmentLeavesExemptPrefix()
                throws ServletException, IOException {
            // The raw URI starts with the exempt /ws/ prefix, but Tomcat decodes %2e%2e and maps
            // (and Struts 7.5 dispatches, S2-086) /admin/secret: the exemption must not apply.
            MockHttpServletRequest request = request("GET", CONTEXT_PATH + "/ws/%2e%2e/admin/secret");
            request.setServletPath("/admin/secret");
            MockHttpServletResponse response = new MockHttpServletResponse();
            MockFilterChain chain = new MockFilterChain();

            filter.doFilter(request, response, chain);

            assertThat(chain.getRequest()).isNull();
            assertThat(response.getRedirectedUrl()).isEqualTo(CONTEXT_PATH + "/logoutPage");
        }

        @ParameterizedTest(name = "user=[{0}]")
        @ValueSource(strings = {"", "   ", "\t\n", "\u2003"})
        @DisplayName("should redirect protected browser route when session user is blank")
        void shouldRedirectProtectedBrowserRoute_whenSessionUserBlank(String blankUser)
                throws ServletException, IOException {
            // A blank "user" is reachable: Login2Action stores strAuth[0].trim() and falls back to
            // "". The canonical gate must fail closed here, because Struts executes PMmodule and
            // other module actions before the per-module defence-in-depth filters run.
            MockHttpServletRequest request = request("GET", CONTEXT_PATH + "/PMmodule/ProgramManager");
            request.getSession(true).setAttribute("user", blankUser);
            MockHttpServletResponse response = new MockHttpServletResponse();
            MockFilterChain chain = new MockFilterChain();

            filter.doFilter(request, response, chain);

            assertThat(response.getRedirectedUrl()).isEqualTo(CONTEXT_PATH + "/logoutPage");
            assertThat(chain.getRequest()).isNull();
        }

        @Test
        @DisplayName("should pass protected browser route when session user is present")
        void shouldPassProtectedBrowserRoute_whenSessionUserPresent()
                throws ServletException, IOException {
            MockHttpServletRequest request = authenticatedRequest();
            MockHttpServletResponse response = new MockHttpServletResponse();
            MockFilterChain chain = new MockFilterChain();

            filter.doFilter(request, response, chain);

            assertThat(response.getRedirectedUrl()).isNull();
            assertThat(chain.getRequest()).isSameAs(request);
        }

        @Test
        @DisplayName("should return 401 for AJAX route when unauthenticated")
        void shouldReturn401ForAjaxRoute_whenUnauthenticated()
                throws ServletException, IOException {
            MockHttpServletRequest request = request("GET", CONTEXT_PATH + "/billing/CA/ON/ViewSearchRefDocAjax");
            request.addHeader("X-Requested-With", "XMLHttpRequest");
            MockHttpServletResponse response = new MockHttpServletResponse();

            filter.doFilter(request, response, new MockFilterChain());

            assertThat(response.getStatus()).isEqualTo(401);
            assertThat(response.getRedirectedUrl()).isNull();
            assertThat(response.getContentType()).isEqualTo("text/plain;charset=UTF-8");
            assertThat(response.getContentAsString()).isEqualTo("Unauthorized");
        }

        @Test
        @DisplayName("should return 401 for JSON route when unauthenticated")
        void shouldReturn401ForJsonRoute_whenUnauthenticated()
                throws ServletException, IOException {
            MockHttpServletRequest request = request("GET", CONTEXT_PATH + "/admin/api/status");
            request.addHeader("Accept", "application/json");
            MockHttpServletResponse response = new MockHttpServletResponse();

            filter.doFilter(request, response, new MockFilterChain());

            assertThat(response.getStatus()).isEqualTo(401);
            assertThat(response.getRedirectedUrl()).isNull();
            assertThat(response.getContentType()).isEqualTo("application/json;charset=UTF-8");
            assertThat(response.getContentAsString()).isEqualTo("{\"error\":\"unauthorized\"}");
        }

        @ParameterizedTest
        @MethodSource("io.github.carlos_emr.carlos.sec.LoginFilterUnitTest#statusCodePaths")
        @DisplayName("should return 401 for status-code route when unauthenticated")
        void shouldReturn401ForStatusCodeRoute_whenUnauthenticated(String statusCodePath)
                throws ServletException, IOException {
            MockHttpServletRequest request = request("GET", CONTEXT_PATH + statusCodePath);
            MockHttpServletResponse response = new MockHttpServletResponse();

            filter.doFilter(request, response, new MockFilterChain());

            assertThat(response.getStatus()).isEqualTo(401);
            assertThat(response.getRedirectedUrl()).isNull();
            assertThat(response.getContentType()).isEqualTo("text/plain;charset=UTF-8");
            assertThat(response.getContentAsString()).isEqualTo("Unauthorized");
        }

        @Test
        @DisplayName("should redirect mixed HTML and JSON accept route when unauthenticated")
        void shouldRedirectMixedHtmlJsonAcceptRoute_whenUnauthenticated()
                throws ServletException, IOException {
            MockHttpServletRequest request = request("GET", CONTEXT_PATH + "/admin/api/status");
            request.addHeader("Accept", "text/html, application/json");
            MockHttpServletResponse response = new MockHttpServletResponse();

            filter.doFilter(request, response, new MockFilterChain());

            assertThat(response.getRedirectedUrl()).isEqualTo(CONTEXT_PATH + "/logoutPage");
        }

        @Test
        @DisplayName("should redirect wildcard accept route when unauthenticated")
        void shouldRedirectWildcardAcceptRoute_whenUnauthenticated()
                throws ServletException, IOException {
            MockHttpServletRequest request = request("GET", CONTEXT_PATH + "/admin/api/status");
            request.addHeader("Accept", "*/*");
            MockHttpServletResponse response = new MockHttpServletResponse();

            filter.doFilter(request, response, new MockFilterChain());

            assertThat(response.getRedirectedUrl()).isEqualTo(CONTEXT_PATH + "/logoutPage");
        }

        @Test
        @DisplayName("should audit remote address after successful unauthenticated rejection")
        void shouldAuditRemoteAddress_afterSuccessfulUnauthenticatedRejection()
                throws ServletException, IOException {
            try (LogCapture capture = LogCapture.forLogger(UnauthenticatedRejectionResolver.class)) {
                MockHttpServletRequest request = request("GET", CONTEXT_PATH + "/admin/api/status");
                request.setRemoteAddr("198.51.100.27");
                request.addHeader("Accept", "application/json");
                MockHttpServletResponse response = new MockHttpServletResponse();

                filter.doFilter(request, response, new MockFilterChain());

                assertThat(response.getStatus()).isEqualTo(401);
                assertThat(capture.events()).anySatisfy(event -> {
                    assertThat(event.getLevel()).isEqualTo(Level.INFO);
                    assertThat(event.getMessage().getFormattedMessage())
                            .contains("Rejected unauthenticated request")
                            .contains("routeType=status-code")
                            .contains("remote=198.51.100.27")
                            .contains("acceptHint=application/json");
                });
            }
        }

        @Test
        @DisplayName("should warn without writing when response is already committed")
        void shouldWarnWithoutWriting_whenResponseAlreadyCommitted()
                throws ServletException, IOException {
            try (LogCapture capture = LogCapture.forLogger(UnauthenticatedRejectionResolver.class)) {
                MockHttpServletRequest request = request("GET", CONTEXT_PATH + "/admin/api/status");
                request.addHeader("Accept", "application/json");
                MockHttpServletResponse response = new MockHttpServletResponse();
                response.getWriter().write("partial response");
                response.flushBuffer();

                filter.doFilter(request, response, new MockFilterChain());

                assertThat(response.isCommitted()).isTrue();
                assertThat(response.getStatus()).isEqualTo(200);
                assertThat(response.getRedirectedUrl()).isNull();
                assertThat(capture.events()).anySatisfy(event -> {
                    assertThat(event.getLevel()).isEqualTo(Level.WARN);
                    assertThat(event.getMessage().getFormattedMessage())
                            .contains("response is already committed")
                            .contains("routeType=status-code")
                            .contains("remote=203.0.113.10")
                            .contains("acceptHint=application/json");
                });
            }
        }

        @Test
        @DisplayName("should pass exempt login route when unauthenticated")
        void shouldPassExemptLoginRoute_whenUnauthenticated()
                throws ServletException, IOException {
            MockHttpServletRequest request = request("GET", CONTEXT_PATH + "/index");
            MockHttpServletResponse response = new MockHttpServletResponse();
            MockFilterChain chain = new MockFilterChain();

            filter.doFilter(request, response, chain);

            assertThat(chain.getRequest()).isSameAs(request);
            assertThat(response.getRedirectedUrl()).isNull();
        }

        @Test
        @DisplayName("should pass logout post when unauthenticated")
        void shouldPassLogoutPost_whenUnauthenticated()
                throws ServletException, IOException {
            MockHttpServletRequest request = request("POST", CONTEXT_PATH + "/logout");
            MockHttpServletResponse response = new MockHttpServletResponse();
            MockFilterChain chain = new MockFilterChain();

            filter.doFilter(request, response, chain);

            assertThat(chain.getRequest()).isSameAs(request);
            assertThat(response.getRedirectedUrl()).isNull();
        }

        @Test
        @DisplayName("should pass uppercase saved eForm PDF route when unauthenticated")
        void shouldPassUppercaseSavedEformPdfRoute_whenUnauthenticated()
                throws ServletException, IOException {
            // Session-less renderer surface: the servlet itself enforces loopback plus a
            // render-scoped grant (EFormRenderTokenService — peek-repeatable within one render,
            // invalidated at render end), so LoginFilter must let the token-bearing renderer
            // request through without a session.
            MockHttpServletRequest request = request("GET", CONTEXT_PATH + "/EFormViewForPdfGenerationServlet");
            MockHttpServletResponse response = new MockHttpServletResponse();
            MockFilterChain chain = new MockFilterChain();

            filter.doFilter(request, response, chain);

            assertThat(chain.getRequest()).isSameAs(request);
            assertThat(response.getRedirectedUrl()).isNull();
        }

        @Test
        @DisplayName("should pass the signature renderer route when unauthenticated")
        void shouldPassSignatureRendererRoute_whenUnauthenticated()
                throws ServletException, IOException {
            // Same session-less renderer surface: loopback + a mandatory render grant are enforced
            // by the servlet itself, so the exemption must hold for the signature route too.
            MockHttpServletRequest request = request("GET", CONTEXT_PATH + "/EFormSignatureViewForPdfGenerationServlet");
            MockHttpServletResponse response = new MockHttpServletResponse();
            MockFilterChain chain = new MockFilterChain();

            filter.doFilter(request, response, chain);

            assertThat(chain.getRequest()).isSameAs(request);
            assertThat(response.getRedirectedUrl()).isNull();
        }

        @Test
        @DisplayName("should pass the asset image renderer route when unauthenticated")
        void shouldPassAssetImageRendererRoute_whenUnauthenticated()
                throws ServletException, IOException {
            MockHttpServletRequest request = request("GET", CONTEXT_PATH + "/EFormImageViewForPdfGenerationServlet");
            MockHttpServletResponse response = new MockHttpServletResponse();
            MockFilterChain chain = new MockFilterChain();

            filter.doFilter(request, response, chain);

            assertThat(chain.getRequest()).isSameAs(request);
            assertThat(response.getRedirectedUrl()).isNull();
        }

        @Test
        @DisplayName("should pass static calendar widget assets when unauthenticated")
        void shouldPassCalendarWidgetAssets_whenUnauthenticated()
                throws ServletException, IOException {
            // Legacy eForms load the calendar widget, and the sessionless browser-PDF renderer
            // must fetch it like the already-exempt /share/css/ assets (static, no PHI).
            MockHttpServletRequest request = request("GET", CONTEXT_PATH + "/share/calendar/calendar.js");
            MockHttpServletResponse response = new MockHttpServletResponse();
            MockFilterChain chain = new MockFilterChain();

            filter.doFilter(request, response, chain);

            assertThat(chain.getRequest()).isSameAs(request);
            assertThat(response.getRedirectedUrl()).isNull();
        }

        @Test
        @DisplayName("should pass flatpickr assets the calendar shim loads when unauthenticated")
        void shouldPassFlatpickrAssets_whenUnauthenticated()
                throws ServletException, IOException {
            // The /share/calendar/ shim dynamically loads flatpickr; without this exemption the
            // sessionless render browser received the login page as text/html for the script and
            // stylesheet, breaking every date-picker eForm render on MIME checking.
            MockHttpServletRequest request = request("GET", CONTEXT_PATH + "/library/flatpickr/flatpickr.min.js");
            MockHttpServletResponse response = new MockHttpServletResponse();
            MockFilterChain chain = new MockFilterChain();

            filter.doFilter(request, response, chain);

            assertThat(chain.getRequest()).isSameAs(request);
            assertThat(response.getRedirectedUrl()).isNull();
        }

        @Test
        @DisplayName("should require a renderer capability for the eForm runtime compatibility shim")
        void shouldRejectEformRuntimeCompatShim_withoutRendererCapability()
                throws ServletException, IOException {
            MockHttpServletRequest request =
                    request("GET", CONTEXT_PATH + "/eform/eform-runtime-compat.js");
            MockHttpServletResponse response = new MockHttpServletResponse();
            MockFilterChain chain = new MockFilterChain();

            filter.doFilter(request, response, chain);

            assertThat(chain.getRequest()).isNull();
            assertThat(response.getStatus()).isEqualTo(302);
            assertThat(response.getRedirectedUrl()).isNotNull();
        }

        @ParameterizedTest
        @CsvSource({
                "GET, /ws/service",
                "GET, /ws/oauth/authorize",
                "HEAD, /ws/oauth/authorize",
                "POST, /ws/services-legacy"
        })
        @DisplayName("should audit rejected token authentication")
        void shouldAuditRejectedTokenAuthentication_whenTokenManagerRejects(String method, String path)
                throws Exception {
            try (var configuration = RejectingTokenManager.configure();
                    LogCapture capture = LogCapture.forLogger(LoginFilter.class)) {
                MockHttpServletRequest request = request(method, CONTEXT_PATH + path);
                request.setRemoteAddr("198.51.100.42");
                request.addParameter("token", "bad-token");
                MockHttpServletResponse response = new MockHttpServletResponse();
                MockFilterChain chain = new MockFilterChain();

                filter.doFilter(request, response, chain);

                assertThat(chain.getRequest()).isNull();
                assertThat(capture.events()).anySatisfy(event -> {
                    assertThat(event.getLevel()).isEqualTo(Level.WARN);
                    assertThat(event.getMessage().getFormattedMessage())
                            .contains("Rejected token authentication request")
                            .contains("uri=" + CONTEXT_PATH + path)
                            .contains("remote=198.51.100.42");
                });
            }
        }

        @ParameterizedTest
        @ValueSource(strings = {"/forcepasswordreset", "/forcepasswordresetSubmit"})
        @DisplayName("should pass forced reset entrypoints when unauthenticated")
        void shouldPassForcedResetEntrypoints_whenUnauthenticated(String path)
                throws ServletException, IOException {
            String method = path.endsWith("Submit") ? "POST" : "GET";
            MockHttpServletRequest request = request(method, CONTEXT_PATH + path);
            MockHttpServletResponse response = new MockHttpServletResponse();
            MockFilterChain chain = new MockFilterChain();

            filter.doFilter(request, response, chain);

            assertThat(chain.getRequest()).isSameAs(request);
            assertThat(response.getStatus()).isEqualTo(200);
            assertThat(response.getRedirectedUrl()).isNull();
        }

        @ParameterizedTest
        @ValueSource(strings = {
                "/images/favicon.ico",
                // The sign-in flow's shared frame: brand panel logo and stylesheet.
                "/images/carlos-logo.png",
                "/share/css/login-shell.css",
                "/library/jquery/jquery-ui-1.14.2.min.css",
                "/library/jquery/jquery-ui-1.14.2.min.js",
                "/library/jquery/jquery-3.7.1.min.js",
                "/library/jquery/jquery-compat.js",
                "/library/bootstrap/5.3.8/css/bootstrap.min.css",
                "/library/bootstrap/5.3.8/js/bootstrap.bundle.min.js",
                "/share/css/global.css",
                "/share/css/searchBox.css",
                "/share/css/transitions.css",
                "/share/css/future-login.css",
                "/share/javascript/carlos-ajax.js",
                "/share/javascript/Oscar.js",
                "/js/global.js",
                "/css/fontawesome-all.min.css"
        })
        @DisplayName("should pass exact public asset route when unauthenticated")
        void shouldPassExactPublicAssetRoute_whenUnauthenticated(String assetPath)
                throws ServletException, IOException {
            MockHttpServletRequest request = request("GET", CONTEXT_PATH + assetPath);
            MockHttpServletResponse response = new MockHttpServletResponse();
            MockFilterChain chain = new MockFilterChain();

            filter.doFilter(request, response, chain);

            assertThat(chain.getRequest()).isSameAs(request);
            assertThat(response.getRedirectedUrl()).isNull();
        }

        @Test
        @DisplayName("should redirect protected library action when unauthenticated")
        void shouldRedirectProtectedLibraryAction_whenUnauthenticated()
                throws ServletException, IOException {
            MockHttpServletRequest request = request("GET", CONTEXT_PATH + "/library/eforms/signatureControl");
            MockHttpServletResponse response = new MockHttpServletResponse();

            filter.doFilter(request, response, new MockFilterChain());

            assertThat(response.getRedirectedUrl()).isEqualTo(CONTEXT_PATH + "/logoutPage");
        }

        @Test
        @DisplayName("should not pass dynamic JavaScript JSP when unauthenticated")
        void shouldNotPassDynamicJavascriptJsp_whenUnauthenticated()
                throws ServletException, IOException {
            MockHttpServletRequest request = request("GET", CONTEXT_PATH + "/js/checkPassword.js.jsp");
            MockHttpServletResponse response = new MockHttpServletResponse();

            filter.doFilter(request, response, new MockFilterChain());

            assertThat(response.getRedirectedUrl()).isEqualTo(CONTEXT_PATH + "/logoutPage");
        }

        @ParameterizedTest
        @ValueSource(strings = {
                "/js/bootstrap",
                "/css/bootstrap",
                "/library/future-library/future-asset.min.js",
                // Reached without a session only by the PDF renderer, through its per-render grant.
                "/share/javascript/prototype-compat.js",
                // Struts leaves the notes of the Rourke editions to the default servlet, which asks nobody for a login.
                "/form/Rourke2006_Notes.pdf"
        })
        @DisplayName("should redirect non-exempt asset routes when unauthenticated")
        void shouldRedirectNonExemptAssetRoutes_whenUnauthenticated(String assetPath)
                throws ServletException, IOException {
            MockHttpServletRequest request = request("GET", CONTEXT_PATH + assetPath);
            MockHttpServletResponse response = new MockHttpServletResponse();

            filter.doFilter(request, response, new MockFilterChain());

            assertThat(response.getRedirectedUrl()).isEqualTo(CONTEXT_PATH + "/logoutPage");
        }

        /**
         * These exemptions outlived their routes. The lab uploads and the tablet-signature
         * actions check the session themselves, so an exemption only let an anonymous caller
         * spool a multipart upload and mint a session before the action refused it; the other
         * two paths no longer resolve to anything.
         */
        @ParameterizedTest
        @ValueSource(strings = {
                "/lab/CMLlabUpload",
                "/lab/newLabUpload",
                "/LabViewForPdfGenerationServlet",
                "/signature_pad/tabletSignature",
                "/signature_pad/SaveSignatureUpload",
                "/oscarFacesheet/token_error.jsp"
        })
        @DisplayName("should redirect routes whose stale exemptions were retired when unauthenticated")
        void shouldRedirectRetiredExemptions_whenUnauthenticated(String path)
                throws ServletException, IOException {
            MockHttpServletRequest request = request("POST", CONTEXT_PATH + path);
            MockHttpServletResponse response = new MockHttpServletResponse();
            MockFilterChain chain = new MockFilterChain();

            filter.doFilter(request, response, chain);

            assertThat(chain.getRequest()).isNull();
            assertThat(response.getRedirectedUrl()).isEqualTo(CONTEXT_PATH + "/logoutPage");
        }
    }

    @Nested
    @DisplayName("Inactivity timeout")
    class InactivityTimeout {

        @ParameterizedTest
        @CsvSource({"cdsImportStatus,true", "cdsImportStatus,false", "cdsExportStatus,true", "cdsExportStatus,false"})
        void shouldRefreshOnlyManualCdsStatusRequests_byAutoRefreshFlag(String route, String background) throws Exception {
            var request=authenticatedRequest();
            request.setRequestURI(CONTEXT_PATH+"/form/"+route);
            request.setParameter("autoRefresh",background);
            var session=request.getSession(false);
            var previous=new Date(System.currentTimeMillis()-30_000);
            session.setAttribute("last_request_time",previous);
            var response=new MockHttpServletResponse();var chain=new MockFilterChain();
            try(var statics=mockStatic(CarlosProperties.class)) {
                var properties=mock(CarlosProperties.class);
                statics.when(CarlosProperties::getInstance).thenReturn(properties);
                when(properties.getProperty("INACTIVITY_LIMIT_MINS")).thenReturn("60");
                filter.doFilter(request,response,chain);
                assertThat(chain.getRequest()).isNotNull();
                if (Boolean.parseBoolean(background)) assertThat(session.getAttribute("last_request_time")).isSameAs(previous);
                else assertThat((Date)session.getAttribute("last_request_time")).isAfter(previous);
            }
        }

        @ParameterizedTest @ValueSource(strings = {"cdsImportStatus", "cdsExportStatus"})
        void shouldInitializeTimer_forFirstCdsBackgroundRequest(String route) throws Exception {
            var request=authenticatedRequest();
            request.setRequestURI(CONTEXT_PATH+"/form/"+route);
            request.setParameter("autoRefresh","true");
            var chain=new MockFilterChain();
            try(var statics=mockStatic(CarlosProperties.class)) {
                var properties=mock(CarlosProperties.class);
                statics.when(CarlosProperties::getInstance).thenReturn(properties);
                when(properties.getProperty("INACTIVITY_LIMIT_MINS")).thenReturn("60");
                filter.doFilter(request,new MockHttpServletResponse(),chain);
                assertThat(chain.getRequest()).isNotNull();
                assertThat(request.getSession(false).getAttribute("last_request_time")).isInstanceOf(Date.class);
            }
        }

        @ParameterizedTest
        @CsvSource({"/schedule/workspace/poll,true", "/schedule/workspace/pollEvil,true", "/ws/rs/status,false",
                "/provider/ViewTabAlertsRefresh,false"})
        @DisplayName("a session whose first request is the workspace's refresh starts its inactivity timer there; the other ignored addresses start none")
        void shouldStartTimer_forFirstWorkspacePoll(String path, boolean started) throws Exception {
            var request = authenticatedRequest();
            request.setRequestURI(CONTEXT_PATH + path);
            assertThat(filteredTimer(request)).isEqualTo(started);
        }

        @Test
        @DisplayName("a later refresh of the workspace leaves the timer where the user's own last request put it")
        void shouldLeaveTimer_forLaterWorkspacePoll() throws Exception {
            var request = authenticatedRequest();
            request.setRequestURI(CONTEXT_PATH + "/schedule/workspace/poll");
            var previous = new Date(System.currentTimeMillis() - 30_000);
            request.getSession(false).setAttribute("last_request_time", previous);

            assertThat(filteredTimer(request)).isTrue();

            assertThat(request.getSession(false).getAttribute("last_request_time")).isSameAs(previous);
        }

        @Test
        @DisplayName("the schedule page a user signs in to starts the timer, for it may be all that is ever asked for")
        void shouldStartTimer_forTheFirstSchedulePage() throws Exception {
            assertThat(filteredTimer(authenticatedRequest())).isTrue();
        }

        @ParameterizedTest
        @CsvSource({"GET,,false", "GET,?0,false", "GET,?1,true", "POST,,true"})
        @DisplayName("a click on another day, a status click or a change of group in the old schedule is the user's own, its refresh is not")
        void shouldMoveTimer_onlyForWhatTheUserAsksTheSchedulePage(String method, String startedByUser, boolean moves)
                throws Exception {
            var request = authenticatedRequest();
            request.setMethod(method);
            // Browsers send it with a navigation that a person started, and leave it out of a page's own refresh.
            if (startedByUser != null) {
                request.addHeader("Sec-Fetch-User", startedByUser);
            }
            var previous = new Date(System.currentTimeMillis() - 30_000);
            request.getSession(false).setAttribute("last_request_time", previous);

            assertThat(filteredTimer(request)).isTrue();

            assertThat(((Date) request.getSession(false).getAttribute("last_request_time")).after(previous))
                    .isEqualTo(moves);
        }

        @ParameterizedTest
        @ValueSource(strings = {"/schedule/workspace/poll", "/css/topnav.css", "/provider/ViewSchedulePageJs"})
        @DisplayName("a poll or a file of a page is never the user's own, whatever the browser says of it")
        void shouldLeaveTimer_forOtherIgnoredAddresses(String path) throws Exception {
            var request = authenticatedRequest();
            request.setRequestURI(CONTEXT_PATH + path);
            request.addHeader("Sec-Fetch-User", "?1");
            var previous = new Date(System.currentTimeMillis() - 30_000);
            request.getSession(false).setAttribute("last_request_time", previous);

            assertThat(filteredTimer(request)).isTrue();

            assertThat(request.getSession(false).getAttribute("last_request_time")).isSameAs(previous);
        }

        /** Runs an authenticated request through the filter, and tells whether its session has a timer after it. */
        private boolean filteredTimer(MockHttpServletRequest request) throws Exception {
            var chain = new MockFilterChain();
            try (var statics = mockStatic(CarlosProperties.class)) {
                var properties = mock(CarlosProperties.class);
                statics.when(CarlosProperties::getInstance).thenReturn(properties);
                when(properties.getProperty("INACTIVITY_LIMIT_MINS")).thenReturn("60");
                filter.doFilter(request, new MockHttpServletResponse(), chain);
            }
            assertThat(chain.getRequest()).isNotNull();
            return request.getSession(false).getAttribute("last_request_time") instanceof Date;
        }

        @ParameterizedTest @ValueSource(strings = {"cdsImportStatus", "cdsExportStatus"})
        void shouldRejectExpiredCdsBackgroundRequests_beforeAnyTimerReset(String route) throws Exception {
            var request=authenticatedRequest();
            request.setRequestURI(CONTEXT_PATH+"/form/"+route);
            request.setParameter("autoRefresh","true");
            var previous=new Date(System.currentTimeMillis()-7_200_000);
            request.getSession(false).setAttribute("last_request_time",previous);
            var response=new MockHttpServletResponse();var chain=new MockFilterChain();
            try(var statics=mockStatic(CarlosProperties.class)) {
                var properties=mock(CarlosProperties.class);
                statics.when(CarlosProperties::getInstance).thenReturn(properties);
                when(properties.getProperty("INACTIVITY_LIMIT_MINS")).thenReturn("60");
                filter.doFilter(request,response,chain);
                assertThat(chain.getRequest()).isNull();
                assertThat(response.getRedirectedUrl()).isEqualTo(CONTEXT_PATH+"/logoutPage");
                assertThat(request.getSession(false).getAttribute("last_request_time")).isSameAs(previous);
            }
        }

        @Test
        @DisplayName("should fail closed when inactivity limit is malformed")
        void shouldFailClosed_whenInactivityLimitIsMalformed()
                throws ServletException, IOException {
            MockHttpServletRequest request = authenticatedRequest();
            MockHttpSession session = (MockHttpSession) request.getSession(false);
            session.setAttribute("last_request_time", new Date());
            MockHttpServletResponse response = new MockHttpServletResponse();
            MockFilterChain chain = new MockFilterChain();

            try (MockedStatic<CarlosProperties> propertiesStatic = mockStatic(CarlosProperties.class);
                 LogCapture capture = LogCapture.forLogger(LoginFilter.class)) {
                CarlosProperties properties = mock(CarlosProperties.class);
                propertiesStatic.when(CarlosProperties::getInstance).thenReturn(properties);
                when(properties.getProperty("INACTIVITY_LIMIT_MINS")).thenReturn("not-a-number");

                filter.doFilter(request, response, chain);

                assertThat(response.getRedirectedUrl()).isEqualTo(CONTEXT_PATH + "/logoutPage");
                assertThat(chain.getRequest()).isNull();
                assertThat(session.isInvalid()).isTrue();
                assertThat(capture.events()).anySatisfy(event -> {
                    assertThat(event.getLevel()).isEqualTo(Level.ERROR);
                    assertThat(event.getMessage().getFormattedMessage())
                            .contains("ERROR checking for last activity")
                            .contains("not-a-number");
                });
            }
        }

        @Test
        @DisplayName("should answer 400 and keep the session when the request's parameters cannot be decoded (issue #6991)")
        void shouldAnswerBadRequestAndKeepSession_whenParametersCannotBeDecoded()
                throws ServletException, IOException {
            // What Tomcat 11 does for "?searchString=1% hydrocortisone": the first parameter read
            // throws, and its message quotes what the user typed.
            String typed = "Jane Roe 1% hydrocortisone";
            MockHttpServletRequest request = new MockHttpServletRequest("POST", CONTEXT_PATH + "/rx/searchAllergy") {
                @Override
                public String getParameter(String name) {
                    throw new org.apache.tomcat.util.http.InvalidParameterException(
                            "Character decoding failed. Parameter [searchString] with value [" + typed
                                    + "] has been ignored.");
                }
            };
            request.setContextPath(CONTEXT_PATH);
            request.setRemoteAddr("203.0.113.10");
            request.getSession(true).setAttribute("user", "999998");
            request.getSession(false).setAttribute(UserSessionManagerImpl.KEY_USER_SECURITY_CODE, LIVE_SECURITY_CODE);
            MockHttpSession session = (MockHttpSession) request.getSession(false);
            Date previous = new Date(System.currentTimeMillis() - 30_000);
            session.setAttribute("last_request_time", previous);
            MockHttpServletResponse response = new MockHttpServletResponse();
            MockFilterChain chain = new MockFilterChain();

            try (MockedStatic<CarlosProperties> propertiesStatic = mockStatic(CarlosProperties.class);
                 LogCapture filterLog = LogCapture.forLogger(LoginFilter.class);
                 LogCapture refusalLog = LogCapture.forLogger(
                         io.github.carlos_emr.carlos.app.MalformedRequestParameters.class)) {
                CarlosProperties properties = mock(CarlosProperties.class);
                propertiesStatic.when(CarlosProperties::getInstance).thenReturn(properties);
                when(properties.getProperty("INACTIVITY_LIMIT_MINS")).thenReturn("60");

                filter.doFilter(request, response, chain);

                // The request is refused; the clinician stays signed in.
                assertThat(response.getStatus()).isEqualTo(400);
                assertThat(response.getRedirectedUrl()).isNull();
                assertThat(chain.getRequest()).isNull();
                assertThat(session.isInvalid()).isFalse();
                assertThat(session.getAttribute("user")).isEqualTo("999998");
                assertThat(session.getAttribute("last_request_time")).isSameAs(previous);
                // Not an inactivity failure, and nothing the user typed reaches the log.
                assertThat(filterLog.events()).noneMatch(
                        event -> event.getMessage().getFormattedMessage().contains("Failing closed"));
                assertThat(filterLog.events()).noneMatch(event -> event.getThrown() != null);
                assertThat(refusalLog.events()).isNotEmpty().allSatisfy(event -> {
                    assertThat(event.getThrown()).isNull();
                    assertThat(event.getMessage().getFormattedMessage())
                            .doesNotContain("Jane Roe", "hydrocortisone");
                });
            }
        }

        @Test
        @DisplayName("should fail closed when last request time has wrong type")
        void shouldFailClosed_whenLastRequestTimeHasWrongType()
                throws ServletException, IOException {
            MockHttpServletRequest request = authenticatedRequest();
            MockHttpSession session = (MockHttpSession) request.getSession(false);
            session.setAttribute("last_request_time", "stale-string");
            MockHttpServletResponse response = new MockHttpServletResponse();
            MockFilterChain chain = new MockFilterChain();

            try (MockedStatic<CarlosProperties> propertiesStatic = mockStatic(CarlosProperties.class)) {
                CarlosProperties properties = mock(CarlosProperties.class);
                propertiesStatic.when(CarlosProperties::getInstance).thenReturn(properties);
                when(properties.getProperty("INACTIVITY_LIMIT_MINS")).thenReturn("60");

                filter.doFilter(request, response, chain);

                assertThat(response.getRedirectedUrl()).isEqualTo(CONTEXT_PATH + "/logoutPage");
                assertThat(chain.getRequest()).isNull();
                assertThat(session.isInvalid()).isTrue();
            }
        }

        @Test
        @DisplayName("should not redirect loop when inactivity check fails on logout page")
        void shouldNotRedirectLoop_whenInactivityCheckFailsOnLogoutPage()
                throws ServletException, IOException {
            MockHttpServletRequest request = request("GET", CONTEXT_PATH + "/logoutPage");
            request.getSession(true).setAttribute("user", "999998");
            request.getSession(false).setAttribute(UserSessionManagerImpl.KEY_USER_SECURITY_CODE, LIVE_SECURITY_CODE);
            request.getSession(false).setAttribute("last_request_time", "stale-string");
            MockHttpServletResponse response = new MockHttpServletResponse();
            MockFilterChain chain = new MockFilterChain();

            try (MockedStatic<CarlosProperties> propertiesStatic = mockStatic(CarlosProperties.class);
                 LogCapture capture = LogCapture.forLogger(LoginFilter.class)) {
                CarlosProperties properties = mock(CarlosProperties.class);
                propertiesStatic.when(CarlosProperties::getInstance).thenReturn(properties);
                when(properties.getProperty("INACTIVITY_LIMIT_MINS")).thenReturn("60");

                filter.doFilter(request, response, chain);

                assertThat(response.getRedirectedUrl()).isNull();
                assertThat(chain.getRequest()).isSameAs(request);
                assertThat(capture.events()).anySatisfy(event -> {
                    assertThat(event.getLevel()).isEqualTo(Level.WARN);
                    assertThat(event.getMessage().getFormattedMessage())
                            .contains("timeout-redirect-exempt public page")
                            .contains("/carlos/logoutPage")
                            .doesNotContain("Failing closed");
                });
            }
        }

        @ParameterizedTest
        @ValueSource(strings = {
                "/images/favicon.ico",
                "/images/carlos-logo.png",
                "/share/css/login-shell.css"
        })
        @DisplayName("should serve the sign-in frame's files to a session past the limit, without restarting its timer")
        void shouldServeSignInFrameAsset_whenSessionIsPastInactivityLimit(String assetPath)
                throws ServletException, IOException {
            // The inactivity redirect lands on /logoutPage while the session is still signed in and
            // over the limit; the page must be able to load the files it is drawn with.
            MockHttpServletRequest request = authenticatedRequest();
            request.setRequestURI(CONTEXT_PATH + assetPath);
            Date lastRequestDate = new Date(System.currentTimeMillis() - 7_200_000);
            request.getSession(false).setAttribute("last_request_time", lastRequestDate);
            MockHttpServletResponse response = new MockHttpServletResponse();
            MockFilterChain chain = new MockFilterChain();

            try (MockedStatic<CarlosProperties> propertiesStatic = mockStatic(CarlosProperties.class)) {
                CarlosProperties properties = mock(CarlosProperties.class);
                propertiesStatic.when(CarlosProperties::getInstance).thenReturn(properties);
                when(properties.getProperty("INACTIVITY_LIMIT_MINS")).thenReturn("60");

                filter.doFilter(request, response, chain);

                assertThat(response.getRedirectedUrl()).isNull();
                assertThat(chain.getRequest()).isSameAs(request);
                assertThat(request.getSession(false).getAttribute("last_request_time"))
                        .as("fetching a frame file must not revive the session being logged out")
                        .isSameAs(lastRequestDate);
            }
        }

        @ParameterizedTest
        @ValueSource(strings = {
                "/share/css/global.css",
                "/js/global.js",
                "/images/Logo.png",
                "/images/carlos-logo.png.bak",
                "/images/carlos-logo.png/providercontrol",
                "/share/css/login-shell.css.map",
                "/share/css/login-shell.css/x",
                "/css/font/example.woff2",
                "/webfonts/fa-solid-900.woff2",
                "/provider/providercontrol"
        })
        @DisplayName("should still redirect anything else a session past the limit asks for")
        void shouldRedirectToLogoutPage_whenSessionPastLimitRequestsOtherPath(String path)
                throws ServletException, IOException {
            MockHttpServletRequest request = authenticatedRequest();
            request.setRequestURI(CONTEXT_PATH + path);
            Date lastRequestDate = new Date(System.currentTimeMillis() - 7_200_000);
            request.getSession(false).setAttribute("last_request_time", lastRequestDate);
            MockHttpServletResponse response = new MockHttpServletResponse();
            MockFilterChain chain = new MockFilterChain();

            try (MockedStatic<CarlosProperties> propertiesStatic = mockStatic(CarlosProperties.class)) {
                CarlosProperties properties = mock(CarlosProperties.class);
                propertiesStatic.when(CarlosProperties::getInstance).thenReturn(properties);
                when(properties.getProperty("INACTIVITY_LIMIT_MINS")).thenReturn("60");

                filter.doFilter(request, response, chain);

                assertThat(response.getRedirectedUrl()).isEqualTo(CONTEXT_PATH + "/logoutPage");
                assertThat(chain.getRequest()).isNull();
                assertThat(request.getSession(false).getAttribute("last_request_time")).isSameAs(lastRequestDate);
            }
        }

        @Test
        @DisplayName("should tell the heartbeat of a session past the limit that the sign-in is over")
        void shouldAnswerNoLongerValid_whenSessionPastLimitSendsHeartbeat() throws Exception {
            MockHttpServletRequest request = authenticatedRequest();
            request.setRequestURI(CONTEXT_PATH + "/status/SessionHeartbeat");
            request.setParameter("autoRefresh", "true");
            Date lastRequestDate = new Date(System.currentTimeMillis() - 61 * 60_000L);
            request.getSession(false).setAttribute("last_request_time", lastRequestDate);
            MockHttpServletResponse response = new MockHttpServletResponse();
            MockFilterChain chain = new MockFilterChain();

            try (MockedStatic<CarlosProperties> propertiesStatic = mockStatic(CarlosProperties.class)) {
                CarlosProperties properties = mock(CarlosProperties.class);
                propertiesStatic.when(CarlosProperties::getInstance).thenReturn(properties);
                when(properties.getProperty("INACTIVITY_LIMIT_MINS")).thenReturn("60");

                filter.doFilter(request, response, chain);
            }

            assertThat(response.getRedirectedUrl()).as("a script follows a redirect without noticing").isNull();
            assertThat(response.getStatus()).isEqualTo(200);
            assertThat(response.getContentType()).startsWith("application/json");
            assertThat(response.getContentAsString()).isEqualTo("{\"valid\":false,\"idle\":true}");
            assertThat(response.getHeader("Cache-Control")).contains("no-store");
            assertThat(chain.getRequest()).isNull();
            assertThat(request.getSession(false).getAttribute("last_request_time")).isSameAs(lastRequestDate);
        }

        @ParameterizedTest
        @ValueSource(strings = {"/logoutPage", "/logout", "/index", "/loginfailed"})
        @DisplayName("should let a session past the limit reach the sign-out and sign-in pages, without restarting its timer")
        void shouldNotRedirect_whenSessionPastLimitRequestsTimeoutRedirectExemptPage(String path)
                throws ServletException, IOException {
            // The redirect for an idle session lands on /logoutPage, which signs it out with
            // POST /logout and then shows the sign-in page. The session is still over the limit at
            // each step, so redirecting any of them would send it round in a loop.
            MockHttpServletRequest request = authenticatedRequest();
            request.setRequestURI(CONTEXT_PATH + path);
            Date lastRequestDate = new Date(System.currentTimeMillis() - 7_200_000);
            request.getSession(false).setAttribute("last_request_time", lastRequestDate);
            MockHttpServletResponse response = new MockHttpServletResponse();
            MockFilterChain chain = new MockFilterChain();

            try (MockedStatic<CarlosProperties> propertiesStatic = mockStatic(CarlosProperties.class)) {
                CarlosProperties properties = mock(CarlosProperties.class);
                propertiesStatic.when(CarlosProperties::getInstance).thenReturn(properties);
                when(properties.getProperty("INACTIVITY_LIMIT_MINS")).thenReturn("60");

                filter.doFilter(request, response, chain);

                assertThat(response.getRedirectedUrl()).isNull();
                assertThat(chain.getRequest()).isSameAs(request);
                assertThat(request.getSession(false).getAttribute("last_request_time"))
                        .as("the sign-out and sign-in pages must not revive the idle session")
                        .isSameAs(lastRequestDate);
            }
        }

        @ParameterizedTest
        @ValueSource(strings = {
                "/library/bootstrap/5.3.8/css/bootstrap.min.css",
                "/library/jquery/jquery-ui-1.14.2.min.js",
                "/share/css/future-login.css",
                "/share/javascript/Oscar.js",
                "/js/global.js",
                "/css/fontawesome-all.min.css",
                "/images/carlos-logo.png",
                "/share/css/login-shell.css"
        })
        @DisplayName("should not reset inactivity timer for public login assets")
        void shouldNotResetInactivityTimer_forPublicLoginAssets(String assetPath)
                throws ServletException, IOException {
            MockHttpServletRequest request = authenticatedRequest();
            request.setRequestURI(CONTEXT_PATH + assetPath);
            Date lastRequestDate = new Date(System.currentTimeMillis() - 1_000);
            request.getSession(false).setAttribute("last_request_time", lastRequestDate);
            MockHttpServletResponse response = new MockHttpServletResponse();
            MockFilterChain chain = new MockFilterChain();

            try (MockedStatic<CarlosProperties> propertiesStatic = mockStatic(CarlosProperties.class)) {
                CarlosProperties properties = mock(CarlosProperties.class);
                propertiesStatic.when(CarlosProperties::getInstance).thenReturn(properties);
                when(properties.getProperty("INACTIVITY_LIMIT_MINS")).thenReturn("60");

                filter.doFilter(request, response, chain);

                assertThat(chain.getRequest()).isSameAs(request);
                assertThat(response.getRedirectedUrl()).isNull();
                assertThat(request.getSession(false).getAttribute("last_request_time"))
                        .isSameAs(lastRequestDate);
            }
        }
    }

    @Nested
    @DisplayName("Inactivity-timer exemptions shared with UserActivityFilter (#5305)")
    class InactivityTimerExemptions {

        @Test
        @DisplayName("should exempt background polls and the heartbeat from the inactivity timer")
        void shouldExemptBackgroundPolls_fromInactivityTimer() {
            assertThat(LoginFilter.isExemptFromInactivityTimer(CONTEXT_PATH + "/provider/ViewTabAlertsRefresh", CONTEXT_PATH)).isTrue();
            assertThat(LoginFilter.isExemptFromInactivityTimer(CONTEXT_PATH + "/status/SessionHeartbeat", CONTEXT_PATH)).isTrue();
            assertThat(LoginFilter.isExemptFromInactivityTimer(CONTEXT_PATH + "/provider/providercontrol;jsessionid=abc", CONTEXT_PATH)).isTrue();
        }

        @Test
        @DisplayName("should exempt the Schedule Workspace background refreshes but not its page or user reads")
        void shouldExemptScheduleWorkspacePolls_fromInactivityTimer() {
            assertThat(LoginFilter.isExemptFromInactivityTimer(CONTEXT_PATH + "/schedule/workspace/poll", CONTEXT_PATH)).isTrue();
            assertThat(LoginFilter.isExemptFromInactivityTimer(CONTEXT_PATH + "/schedule/workspace/tabAlerts", CONTEXT_PATH)).isFalse();
            assertThat(LoginFilter.isExemptFromInactivityTimer(CONTEXT_PATH + "/schedule/workspace", CONTEXT_PATH)).isFalse();
            assertThat(LoginFilter.isExemptFromInactivityTimer(CONTEXT_PATH + "/schedule/workspace/events", CONTEXT_PATH)).isFalse();
            assertThat(LoginFilter.isExemptFromInactivityTimer(CONTEXT_PATH + "/schedule/workspace/move", CONTEXT_PATH)).isFalse();
            assertThat(LoginFilter.isExemptFromInactivityTimer(CONTEXT_PATH + "/schedule/workspace/pollEvil", CONTEXT_PATH)).isFalse();
        }

        @ParameterizedTest
        @ValueSource(strings = {"/css/topnav.css", "/js/any/page.js", "/js/any/page.js.map", "/images/oscar_logo_small.png",
                "/images/BILLED.GIF", "/images/x.jpg", "/images/x.jpeg", "/images/x.svg", "/favicon.ico", "/images/x.webp",
                "/webfonts/fa-solid-900.woff2", "/webfonts/x.woff", "/webfonts/x.ttf", "/webfonts/x.eot",
                "/css/topnav.css;jsessionid=abc", "/csrfguard", "/provider/ViewSchedulePageJs"})
        @DisplayName("should exempt the files a page is drawn with from the inactivity timer")
        void shouldExemptPageFiles_fromInactivityTimer(String path) {
            assertThat(LoginFilter.isExemptFromInactivityTimer(CONTEXT_PATH + path, CONTEXT_PATH)).isTrue();
        }

        @ParameterizedTest
        @ValueSource(strings = {"/css", "/tickler/gif", "/tickler/ticklerMain;x=.css", "/a.css/ticklerMain",
                "/documentManager/letter.pdf", "/report/list.html", "/share/page.json", "/csrfguardEvil"})
        @DisplayName("should count what only looks like a file of a page as user activity")
        void shouldNotExemptOtherAddresses_fromInactivityTimer(String path) {
            assertThat(LoginFilter.isExemptFromInactivityTimer(CONTEXT_PATH + path, CONTEXT_PATH)).isFalse();
        }

        @Test
        @DisplayName("should still ask for a sign-in before a file that is not public is served")
        void shouldRedirectAnonymousRequest_forAFileOffTheTimer() throws ServletException, IOException {
            MockHttpServletResponse response = new MockHttpServletResponse();
            filter.doFilter(request("GET", CONTEXT_PATH + "/css/topnav.css"), response, new MockFilterChain());
            assertThat(response.getRedirectedUrl()).isEqualTo(CONTEXT_PATH + "/logoutPage");
        }

        @Test
        @DisplayName("should count ordinary clinical routes as user activity")
        void shouldNotExemptClinicalRoutes_fromInactivityTimer() {
            assertThat(LoginFilter.isExemptFromInactivityTimer(CONTEXT_PATH + "/tickler/ticklerMain", CONTEXT_PATH)).isFalse();
            assertThat(LoginFilter.isExemptFromInactivityTimer(CONTEXT_PATH + "/provider/providercontrolEvil", CONTEXT_PATH)).isFalse();
            assertThat(LoginFilter.isExemptFromInactivityTimer(null, CONTEXT_PATH)).isFalse();
        }

        @Test
        @DisplayName("should name only the sign-in frame's static files as frame assets")
        void shouldRecognizeSignInFrameAssets_byExactFile() {
            assertThat(LoginFilter.isSignInFrameAsset(CONTEXT_PATH + "/share/css/login-shell.css", CONTEXT_PATH)).isTrue();
            assertThat(LoginFilter.isSignInFrameAsset(CONTEXT_PATH + "/images/carlos-logo.png;jsessionid=abc", CONTEXT_PATH)).isTrue();
            assertThat(LoginFilter.isSignInFrameAsset("/images/favicon.ico", null)).isTrue();
            assertThat(LoginFilter.isSignInFrameAsset(CONTEXT_PATH + "/share/css/global.css", CONTEXT_PATH)).isFalse();
            assertThat(LoginFilter.isSignInFrameAsset(CONTEXT_PATH + "/webfonts/fa-solid-900.woff2", CONTEXT_PATH)).isFalse();
            assertThat(LoginFilter.isSignInFrameAsset(CONTEXT_PATH + "/logoutPage", CONTEXT_PATH)).isFalse();
            assertThat(LoginFilter.isSignInFrameAsset(null, CONTEXT_PATH)).isFalse();
            assertThat(LoginFilter.isSignInFrameAsset(CONTEXT_PATH + "/images/carlos-logo.png/providercontrol", CONTEXT_PATH)).isFalse();
            assertThat(LoginFilter.isSignInFrameAsset(CONTEXT_PATH + "/share/css/login-shell.css/x", CONTEXT_PATH)).isFalse();
        }

        @Test
        @DisplayName("should keep every sign-in frame file public and out of the inactivity timer")
        void shouldKeepEverySignInFrameAsset_publicAndOffInactivityTimer() throws ServletException, IOException {
            // A timed-out session may fetch these, so each must be a file an anonymous visitor can
            // already fetch, and fetching it must never restart the timer of the session being
            // logged out. Driven by the real list, so a new entry is checked too.
            assertThat(LoginFilter.SIGN_IN_FRAME_ASSETS).isNotEmpty();
            for (String path : LoginFilter.SIGN_IN_FRAME_ASSETS) {
                assertThat(LoginFilter.isSignInFrameAsset(CONTEXT_PATH + path, CONTEXT_PATH)).as(path).isTrue();
                assertThat(LoginFilter.isExemptFromInactivityTimer(CONTEXT_PATH + path, CONTEXT_PATH)).as(path).isTrue();

                MockHttpServletRequest anonymous = request("GET", CONTEXT_PATH + path);
                MockHttpServletResponse response = new MockHttpServletResponse();
                MockFilterChain chain = new MockFilterChain();
                filter.doFilter(anonymous, response, chain);
                assertThat(response.getRedirectedUrl()).as(path).isNull();
                assertThat(chain.getRequest()).as(path).isSameAs(anonymous);
            }
        }
    }

    @Nested
    @DisplayName("Exact path matching")
    class ExactPathMatching {

        @Test
        @DisplayName("should match exact exempt URL")
        void shouldMatchExactExemptUrl_whenPathEqualsEntry() {
            String[] exemptUrls = {"/login"};
            assertThat(filter.inListOfExemptions(
                    CONTEXT_PATH + "/login", CONTEXT_PATH, exemptUrls)).isTrue();
        }

        @Test
        @DisplayName("should not match URL with extra characters appended")
        void shouldNotMatchUrl_withExtraCharactersAppended() {
            String[] exemptUrls = {"/login"};
            assertThat(filter.inListOfExemptions(
                    CONTEXT_PATH + "/login.doEvil", CONTEXT_PATH, exemptUrls)).isFalse();
        }

        @Test
        @DisplayName("should not match unrelated URL")
        void shouldNotMatchUnrelatedUrl_whenDifferentPath() {
            String[] exemptUrls = {"/login"};
            assertThat(filter.inListOfExemptions(
                    CONTEXT_PATH + "/admin/settings", CONTEXT_PATH, exemptUrls)).isFalse();
        }
    }

    @Nested
    @DisplayName("Directory prefix matching (trailing slash)")
    class DirectoryPrefixMatching {

        @Test
        @DisplayName("should match subpath under directory exempt URL")
        void shouldMatchSubpath_underDirectoryExemptUrl() {
            String[] exemptUrls = {"/ws/"};
            assertThat(filter.inListOfExemptions(
                    CONTEXT_PATH + "/ws/someService", CONTEXT_PATH, exemptUrls)).isTrue();
        }

        @Test
        @DisplayName("should match exact directory URL")
        void shouldMatchExactDirectoryUrl_whenDirectoryEntryRequested() {
            String[] exemptUrls = {"/ws/"};
            assertThat(filter.inListOfExemptions(
                    CONTEXT_PATH + "/ws/", CONTEXT_PATH, exemptUrls)).isTrue();
        }

        @Test
        @DisplayName("should match nested subpath under directory exempt URL")
        void shouldMatchNestedSubpath_underDirectoryExemptUrl() {
            String[] exemptUrls = {"/mfa/"};
            assertThat(filter.inListOfExemptions(
                    CONTEXT_PATH + "/mfa/verify/code", CONTEXT_PATH, exemptUrls)).isTrue();
        }
    }

    @Nested
    @DisplayName("Path boundary enforcement — prevents authentication bypass")
    class PathBoundaryEnforcement {

        @Test
        @DisplayName("should not match crafted URL appending to css/bootstrap prefix")
        void shouldNotMatchCraftedUrl_appendingToCssBootstrapPrefix() {
            String[] exemptUrls = {"/css/bootstrap"};
            assertThat(filter.inListOfExemptions(
                    CONTEXT_PATH + "/css/bootstrapEvil", CONTEXT_PATH, exemptUrls)).isFalse();
        }

        @Test
        @DisplayName("should not match crafted URL appending .jsp to exempt path")
        void shouldNotMatchCraftedUrl_appendingJspToExemptPath() {
            String[] exemptUrls = {"/css/bootstrap"};
            assertThat(filter.inListOfExemptions(
                    CONTEXT_PATH + "/css/bootstrap.jsp", CONTEXT_PATH, exemptUrls)).isFalse();
        }

        @Test
        @DisplayName("should require trailing slash on directory exemption to match subpaths")
        void shouldRequireTrailingSlash_forDirectorySubpathMatch() {
            String[] exactExempt = {"/css/bootstrap"};
            assertThat(filter.inListOfExemptions(
                    CONTEXT_PATH + "/css/bootstrap/file.css", CONTEXT_PATH, exactExempt)).isFalse();

            String[] dirExempt = {"/css/bootstrap/"};
            assertThat(filter.inListOfExemptions(
                    CONTEXT_PATH + "/css/bootstrap/file.css", CONTEXT_PATH, dirExempt)).isTrue();
        }

        @Test
        @DisplayName("should match images/Oscar.ico exactly")
        void shouldMatchImagePathExactly_whenImageEntryRequested() {
            String[] exemptUrls = {"/images/Oscar.ico"};
            assertThat(filter.inListOfExemptions(
                    CONTEXT_PATH + "/images/Oscar.ico", CONTEXT_PATH, exemptUrls)).isTrue();
        }

        @Test
        @DisplayName("should not match crafted URL appending to js/bootstrap prefix")
        void shouldNotMatchCraftedUrl_appendingToJsBootstrapPrefix() {
            String[] exemptUrls = {"/js/bootstrap"};
            assertThat(filter.inListOfExemptions(
                    CONTEXT_PATH + "/js/bootstrapAdmin", CONTEXT_PATH, exemptUrls)).isFalse();
        }

        @Test
        @DisplayName("should match js/bootstrap exactly")
        void shouldMatchJsBootstrapExactly_whenBootstrapEntryRequested() {
            String[] exemptUrls = {"/js/bootstrap"};
            assertThat(filter.inListOfExemptions(
                    CONTEXT_PATH + "/js/bootstrap", CONTEXT_PATH, exemptUrls)).isTrue();
        }

        @Test
        @DisplayName("should not match crafted URL appending to csrfguard")
        void shouldNotMatchCraftedUrl_appendingToCsrfguard() {
            String[] exemptUrls = {"/csrfguard"};
            assertThat(filter.inListOfExemptions(
                    CONTEXT_PATH + "/csrfguardEvil", CONTEXT_PATH, exemptUrls)).isFalse();
        }
    }

    @Nested
    @DisplayName("Context root handling")
    class ContextRootHandling {

        @Test
        @DisplayName("should treat context root as index")
        void shouldTreatContextRoot_asIndexDo() {
            String[] exemptUrls = {"/index"};
            assertThat(filter.inListOfExemptions(
                    CONTEXT_PATH, CONTEXT_PATH, exemptUrls)).isTrue();
        }

        @Test
        @DisplayName("should treat context root with trailing slash as index")
        void shouldTreatContextRootWithTrailingSlash_asIndexDo() {
            String[] exemptUrls = {"/index"};
            assertThat(filter.inListOfExemptions(
                    CONTEXT_PATH + "/", CONTEXT_PATH, exemptUrls)).isTrue();
        }

    }

    @Nested
    @DisplayName("Empty context path")
    class EmptyContextPath {

        @Test
        @DisplayName("should match with empty context path")
        void shouldMatch_withEmptyContextPath() {
            String[] exemptUrls = {"/login"};
            assertThat(filter.inListOfExemptions(
                    "/login", "", exemptUrls)).isTrue();
        }

        @Test
        @DisplayName("should not match crafted URL with empty context path")
        void shouldNotMatchCraftedUrl_withEmptyContextPath() {
            String[] exemptUrls = {"/css/bootstrap"};
            assertThat(filter.inListOfExemptions(
                    "/css/bootstrapEvil", "", exemptUrls)).isFalse();
        }
    }

    @Nested
    @DisplayName("No match scenarios")
    class NoMatchScenarios {

        @Test
        @DisplayName("should return false for empty exemption list")
        void shouldReturnFalse_forEmptyExemptionList() {
            String[] exemptUrls = {};
            assertThat(filter.inListOfExemptions(
                    CONTEXT_PATH + "/login", CONTEXT_PATH, exemptUrls)).isFalse();
        }

        @Test
        @DisplayName("should return false for completely unrelated URL")
        void shouldReturnFalse_forCompletelyUnrelatedUrl() {
            String[] exemptUrls = {"/login", "/logoutPage"};
            assertThat(filter.inListOfExemptions(
                    CONTEXT_PATH + "/provider/dashboard", CONTEXT_PATH, exemptUrls)).isFalse();
        }
    }

    @Nested
    @DisplayName("URI normalization — path parameters")
    class PathParameterNormalization {

        @Test
        @DisplayName("should match exempt URL when path parameter is appended")
        void shouldMatchExemptUrl_whenPathParameterAppended() {
            String[] exemptUrls = {"/login"};
            assertThat(filter.inListOfExemptions(
                    CONTEXT_PATH + "/login;jsessionid=abc123", CONTEXT_PATH, exemptUrls)).isTrue();
        }

        @Test
        @DisplayName("should not match non-exempt URL when path parameter is stripped")
        void shouldNotMatchNonExemptUrl_whenPathParameterStripped() {
            String[] exemptUrls = {"/login"};
            assertThat(filter.inListOfExemptions(
                    CONTEXT_PATH + "/admin/settings;jsessionid=abc123", CONTEXT_PATH, exemptUrls)).isFalse();
        }

        @Test
        @DisplayName("should match directory exempt URL with path parameter")
        void shouldMatchDirectoryExemptUrl_withPathParameter() {
            String[] exemptUrls = {"/ws/"};
            assertThat(filter.inListOfExemptions(
                    CONTEXT_PATH + "/ws/service;v=1.0", CONTEXT_PATH, exemptUrls)).isTrue();
        }

        @Test
        @DisplayName("should match exempt URL with path parameters in multiple segments")
        void shouldMatchExemptUrl_withPathParametersInMultipleSegments() {
            String[] exemptUrls = {"/ws/"};
            assertThat(filter.inListOfExemptions(
                    CONTEXT_PATH + "/ws;param1=a/service;param2=b", CONTEXT_PATH, exemptUrls)).isTrue();
        }
    }

    @Nested
    @DisplayName("URI normalization — repeated slashes")
    class RepeatedSlashNormalization {

        @Test
        @DisplayName("should match exempt URL with double slashes collapsed")
        void shouldMatchExemptUrl_withDoubleSlashesCollapsed() {
            String[] exemptUrls = {"/login"};
            assertThat(filter.inListOfExemptions(
                    CONTEXT_PATH + "//login", CONTEXT_PATH, exemptUrls)).isTrue();
        }

        @Test
        @DisplayName("should not match non-exempt URL after slash collapsing")
        void shouldNotMatchNonExemptUrl_afterSlashCollapsing() {
            String[] exemptUrls = {"/login"};
            assertThat(filter.inListOfExemptions(
                    CONTEXT_PATH + "//admin//settings", CONTEXT_PATH, exemptUrls)).isFalse();
        }
    }

    @Nested
    @DisplayName("URI normalization — dot segment resolution")
    class DotSegmentNormalization {

        @Test
        @DisplayName("should not match non-exempt URL disguised with dot-dot traversal")
        void shouldNotMatchNonExemptUrl_disguisedWithDotDotTraversal() {
            String[] exemptUrls = {"/ws/"};
            assertThat(filter.inListOfExemptions(
                    CONTEXT_PATH + "/ws/../admin/settings", CONTEXT_PATH, exemptUrls)).isFalse();
        }

        @Test
        @DisplayName("should match exempt URL with redundant dot segment")
        void shouldMatchExemptUrl_withRedundantDotSegment() {
            String[] exemptUrls = {"/login"};
            assertThat(filter.inListOfExemptions(
                    CONTEXT_PATH + "/./login", CONTEXT_PATH, exemptUrls)).isTrue();
        }

        @Test
        @DisplayName("should not match non-exempt URL via dot-dot into exempt directory")
        void shouldNotMatchNonExemptUrl_viaDotDotIntoExemptDirectory() {
            String[] exemptUrls = {"/css/bootstrap"};
            assertThat(filter.inListOfExemptions(
                    CONTEXT_PATH + "/css/bootstrap/../../admin/secret", CONTEXT_PATH, exemptUrls)).isFalse();
        }
    }

    @Nested
    @DisplayName("normalizeUri static method")
    class NormalizeUri {

        @Test
        @DisplayName("should strip path parameters")
        void shouldStripPathParameters_whenSessionIdPresent() {
            assertThat(LoginFilter.normalizeUri("/carlos/login;jsessionid=abc"))
                    .isEqualTo("/carlos/login");
        }

        @Test
        @DisplayName("should strip path parameters from multiple segments")
        void shouldStripPathParameters_fromMultipleSegments() {
            assertThat(LoginFilter.normalizeUri("/carlos/ws;param1=a/service;param2=b"))
                    .isEqualTo("/carlos/ws/service");
        }

        @Test
        @DisplayName("should collapse repeated slashes")
        void shouldCollapseRepeatedSlashes_whenUriHasDuplicateSeparators() {
            assertThat(LoginFilter.normalizeUri("//carlos///login"))
                    .isEqualTo("/carlos/login");
        }

        @Test
        @DisplayName("should resolve dot-dot segments")
        void shouldResolveDotDotSegments_whenUriContainsParentReference() {
            assertThat(LoginFilter.normalizeUri("/carlos/ws/../admin/secret"))
                    .isEqualTo("/carlos/admin/secret");
        }

        @Test
        @DisplayName("should resolve single dot segments")
        void shouldResolveSingleDotSegments_whenUriContainsCurrentReference() {
            assertThat(LoginFilter.normalizeUri("/carlos/./login"))
                    .isEqualTo("/carlos/login");
        }

        @Test
        @DisplayName("should preserve trailing slash")
        void shouldPreserveTrailingSlash_whenUriEndsWithSlash() {
            assertThat(LoginFilter.normalizeUri("/carlos/ws/"))
                    .isEqualTo("/carlos/ws/");
        }

        @Test
        @DisplayName("should handle null input")
        void shouldHandleNullInput_whenUriIsNull() {
            assertThat(LoginFilter.normalizeUri(null)).isNull();
        }

        @Test
        @DisplayName("should handle empty input")
        void shouldHandleEmptyInput_whenUriIsEmpty() {
            assertThat(LoginFilter.normalizeUri("")).isEmpty();
        }

        @Test
        @DisplayName("should handle combined normalization")
        void shouldHandleCombinedNormalization_whenUriHasMultipleUnsafeSegments() {
            assertThat(LoginFilter.normalizeUri("//carlos/./ws/../admin///secret;jsessionid=x"))
                    .isEqualTo("/carlos/admin/secret");
        }
    }

    /**
     * The sessionless browser-PDF renderer fetches static eForm control scripts and webfonts over
     * loopback with no {@code JSESSIONID}. Those paths are exempt from the login redirect for loopback
     * callers ONLY — an off-host caller must still authenticate, so the renderer's need does not open
     * an anonymous surface on an internet-facing deployment.
     */
    @Nested
    @DisplayName("Loopback-only renderer asset exemption")
    class LoopbackOnlyRendererAssets {

        private static final String CONTROL_SCRIPT = CONTEXT_PATH + "/library/eforms/printControl.js";

        @Test
        @DisplayName("should serve a renderer control script for an unauthenticated loopback request")
        void shouldServeRendererAsset_forLoopbackRequest() throws ServletException, IOException {
            MockHttpServletRequest request = request("GET", CONTROL_SCRIPT);
            request.setRemoteAddr("127.0.0.1");
            MockHttpServletResponse response = new MockHttpServletResponse();

            try (MockedStatic<EFormRendererRequestAuthorization> authorization =
                    mockStatic(EFormRendererRequestAuthorization.class)) {
                authorization.when(() ->
                        EFormRendererRequestAuthorization.permitsStaticRequest(request))
                        .thenReturn(true);
                filter.doFilter(request, response, new MockFilterChain());
            }

            assertThat(response.getRedirectedUrl()).isNull();
            assertThat(response.getStatus()).isEqualTo(200);
        }

        @Test
        @DisplayName("should serve a renderer webfont for an unauthenticated IPv6 loopback request")
        void shouldServeRendererWebfont_forIpv6LoopbackRequest() throws ServletException, IOException {
            MockHttpServletRequest request = request("GET", CONTEXT_PATH + "/webfonts/fa-solid-900.woff2");
            request.setRemoteAddr("::1");
            MockHttpServletResponse response = new MockHttpServletResponse();

            try (MockedStatic<EFormRendererRequestAuthorization> authorization =
                    mockStatic(EFormRendererRequestAuthorization.class)) {
                authorization.when(() ->
                        EFormRendererRequestAuthorization.permitsStaticRequest(request))
                        .thenReturn(true);
                filter.doFilter(request, response, new MockFilterChain());
            }

            assertThat(response.getRedirectedUrl()).isNull();
        }

        @Test
        @DisplayName("should still require authentication for an off-host request")
        void shouldRejectRendererAsset_forRemoteRequest() throws ServletException, IOException {
            MockHttpServletRequest request = request("GET", CONTROL_SCRIPT);
            MockHttpServletResponse response = new MockHttpServletResponse();

            filter.doFilter(request, response, new MockFilterChain());

            assertThat(response.getRedirectedUrl()).isEqualTo(CONTEXT_PATH + "/logoutPage");
        }

        @Test
        @DisplayName("should ignore a forwarded header claiming loopback for an off-host request")
        void shouldRejectRendererAsset_whenForwardedHeaderClaimsLoopback()
                throws ServletException, IOException {
            // X-Forwarded-For is attacker-controlled; trusting it would restore the blanket exemption.
            MockHttpServletRequest request = request("GET", CONTROL_SCRIPT);
            request.addHeader("X-Forwarded-For", "127.0.0.1");
            MockHttpServletResponse response = new MockHttpServletResponse();

            filter.doFilter(request, response, new MockFilterChain());

            assertThat(response.getRedirectedUrl()).isEqualTo(CONTEXT_PATH + "/logoutPage");
        }

        @Test
        @DisplayName("should not extend the exemption to a sibling authenticated route over loopback")
        void shouldRejectProtectedRoute_forLoopbackRequest() throws ServletException, IOException {
            MockHttpServletRequest request = request("GET", CONTEXT_PATH + "/provider/ViewProviderControl");
            request.setRemoteAddr("127.0.0.1");
            MockHttpServletResponse response = new MockHttpServletResponse();

            filter.doFilter(request, response, new MockFilterChain());

            assertThat(response.getRedirectedUrl()).isEqualTo(CONTEXT_PATH + "/logoutPage");
        }
    }

    @Nested
    @DisplayName("Account liveness enforcement")
    class AccountLivenessEnforcement {

        @Test
        @DisplayName("should invalidate session and redirect browser when backing login is no longer live")
        void shouldInvalidateSessionAndRedirect_whenLoginNoLongerLive() throws ServletException, IOException {
            MockHttpServletRequest request = authenticatedRequest();
            MockHttpSession session = (MockHttpSession) request.getSession(false);
            when(accountLivenessResolver.isLoginLive(LIVE_SECURITY_CODE)).thenReturn(false);
            MockHttpServletResponse response = new MockHttpServletResponse();
            MockFilterChain chain = new MockFilterChain();

            filter.doFilter(request, response, chain);

            assertThat(session.isInvalid()).isTrue();
            assertThat(response.getRedirectedUrl()).isEqualTo(CONTEXT_PATH + "/logoutPage");
            assertThat(chain.getRequest()).isNull();
        }

        @Test
        @DisplayName("should invalidate session and return 401 for AJAX when backing login is no longer live")
        void shouldInvalidateSessionAndReturn401_whenAjaxLoginNoLongerLive() throws ServletException, IOException {
            MockHttpServletRequest request = authenticatedRequest();
            request.addHeader("X-Requested-With", "XMLHttpRequest");
            MockHttpSession session = (MockHttpSession) request.getSession(false);
            when(accountLivenessResolver.isLoginLive(LIVE_SECURITY_CODE)).thenReturn(false);
            MockHttpServletResponse response = new MockHttpServletResponse();
            MockFilterChain chain = new MockFilterChain();

            filter.doFilter(request, response, chain);

            assertThat(session.isInvalid()).isTrue();
            assertThat(response.getStatus()).isEqualTo(401);
            assertThat(chain.getRequest()).isNull();
        }

        @Test
        @DisplayName("should invalidate session when UserSecurityCode attribute is missing")
        void shouldInvalidateSession_whenSecurityCodeAttributeMissing() throws ServletException, IOException {
            MockHttpServletRequest request = request("GET", CONTEXT_PATH + "/provider/providercontrol");
            MockHttpSession session = (MockHttpSession) request.getSession(true);
            session.setAttribute("user", "999998");
            MockHttpServletResponse response = new MockHttpServletResponse();
            MockFilterChain chain = new MockFilterChain();

            filter.doFilter(request, response, chain);

            assertThat(session.isInvalid()).isTrue();
            assertThat(response.getRedirectedUrl()).isEqualTo(CONTEXT_PATH + "/logoutPage");
            assertThat(chain.getRequest()).isNull();
        }

        @Test
        @DisplayName("should answer 503 and preserve session when liveness lookup throws transient error")
        void shouldAnswer503AndKeepSession_whenLivenessLookupThrows() throws ServletException, IOException {
            MockHttpServletRequest request = authenticatedRequest();
            MockHttpSession session = (MockHttpSession) request.getSession(false);
            when(accountLivenessResolver.isLoginLive(LIVE_SECURITY_CODE))
                    .thenThrow(new RuntimeException("FAKE-transient-db-error"));
            MockHttpServletResponse response = new MockHttpServletResponse();
            MockFilterChain chain = new MockFilterChain();

            filter.doFilter(request, response, chain);

            assertThat(response.getStatus()).isEqualTo(503);
            assertThat(session.isInvalid()).isFalse();
            assertThat(chain.getRequest()).isNull();
        }

        @Test
        @DisplayName("should lazily resolve AccountLivenessResolver from SpringUtils when not pre-injected")
        void shouldLazilyResolveLivenessResolver_fromSpringUtils() throws ServletException, IOException {
            LoginFilter freshFilter = new LoginFilter();
            freshFilter.init(new MockFilterConfig());
            AccountLivenessResolver lazyResolver = mock(AccountLivenessResolver.class);
            when(lazyResolver.isLoginLive(LIVE_SECURITY_CODE)).thenReturn(true);
            registerMock(AccountLivenessResolver.class, lazyResolver);

            MockHttpServletRequest request = authenticatedRequest();
            MockHttpServletResponse response = new MockHttpServletResponse();
            MockFilterChain chain = new MockFilterChain();

            freshFilter.doFilter(request, response, chain);

            assertThat(chain.getRequest()).isSameAs(request);
            verify(lazyResolver).isLoginLive(LIVE_SECURITY_CODE);
        }

        @Test
        @DisplayName("should still reject dead login cleanly when session.invalidate throws IllegalStateException")
        void shouldRejectDeadLogin_whenSessionAlreadyInvalidated() throws ServletException, IOException {
            MockHttpServletRequest request = request("GET", CONTEXT_PATH + "/provider/providercontrol");
            MockHttpSession alreadyInvalidating = new MockHttpSession() {
                @Override
                public void invalidate() {
                    throw new IllegalStateException("already invalidated");
                }
            };
            alreadyInvalidating.setAttribute("user", "999998");
            alreadyInvalidating.setAttribute(UserSessionManagerImpl.KEY_USER_SECURITY_CODE, LIVE_SECURITY_CODE);
            request.setSession(alreadyInvalidating);
            when(accountLivenessResolver.isLoginLive(LIVE_SECURITY_CODE)).thenReturn(false);
            MockHttpServletResponse response = new MockHttpServletResponse();
            MockFilterChain chain = new MockFilterChain();

            filter.doFilter(request, response, chain);

            assertThat(response.getRedirectedUrl()).isEqualTo(CONTEXT_PATH + "/logoutPage");
            assertThat(chain.getRequest()).isNull();
        }

        @Test
        @DisplayName("should allow logout routes through during transient liveness lookup failure instead of 503")
        void shouldAllowLogoutRoutes_whenLivenessLookupThrows() throws ServletException, IOException {
            MockHttpServletRequest request = request("GET", CONTEXT_PATH + "/logoutPage");
            request.getSession(true).setAttribute("user", "999998");
            request.getSession(false).setAttribute(UserSessionManagerImpl.KEY_USER_SECURITY_CODE, LIVE_SECURITY_CODE);
            when(accountLivenessResolver.isLoginLive(LIVE_SECURITY_CODE))
                    .thenThrow(new RuntimeException("FAKE-transient-db-error"));
            MockHttpServletResponse response = new MockHttpServletResponse();
            MockFilterChain chain = new MockFilterChain();

            filter.doFilter(request, response, chain);

            assertThat(response.getStatus()).isEqualTo(200);
            assertThat(chain.getRequest()).isSameAs(request);
        }

        @Test
        @DisplayName("should allow SecurityTokenManager token-authenticated sessions via provider liveness")
        void shouldVerifyProviderLiveness_forSecurityTokenAuthenticatedSessions() throws Exception {
            SecurityTokenManager acceptingStm = new SecurityTokenManager() {
                @Override
                public void requestToken(jakarta.servlet.http.HttpServletRequest req,
                        jakarta.servlet.http.HttpServletResponse resp, jakarta.servlet.FilterChain ch) {
                }

                @Override
                public boolean handleToken(jakarta.servlet.http.HttpServletRequest req,
                        jakarta.servlet.http.HttpServletResponse resp, jakarta.servlet.FilterChain ch) {
                    req.getSession(true).setAttribute("user", "999998");
                    return true;
                }
            };
            when(accountLivenessResolver.isProviderLive("999998")).thenReturn(true);
            try (MockedStatic<SecurityTokenManager> stmStatic = mockStatic(SecurityTokenManager.class)) {
                stmStatic.when(SecurityTokenManager::getInstance).thenReturn(acceptingStm);

                MockHttpServletRequest request = request("GET", CONTEXT_PATH + "/provider/providercontrol");
                request.setParameter("token", "FAKE-API-TOKEN");
                MockHttpServletResponse response = new MockHttpServletResponse();
                MockFilterChain chain = new MockFilterChain();

                filter.doFilter(request, response, chain);

                assertThat(chain.getRequest()).isSameAs(request);
                verify(accountLivenessResolver).isProviderLive("999998");

                // Dead token-authenticated provider is rejected and invalidated
                when(accountLivenessResolver.isProviderLive("999998")).thenReturn(false);
                MockHttpServletRequest deadReq = request("GET", CONTEXT_PATH + "/provider/providercontrol");
                deadReq.setParameter("token", "FAKE-API-TOKEN");
                MockHttpServletResponse deadResp = new MockHttpServletResponse();
                filter.doFilter(deadReq, deadResp, new MockFilterChain());
                assertThat(deadResp.getRedirectedUrl()).isEqualTo(CONTEXT_PATH + "/logoutPage");

                // Non-String user attribute on token-authenticated session fails closed
                MockHttpServletRequest nonStringReq = request("GET", CONTEXT_PATH + "/provider/providercontrol");
                MockHttpSession nonStringSession = (MockHttpSession) nonStringReq.getSession(true);
                nonStringSession.setAttribute("user", Integer.valueOf(99));
                nonStringSession.setAttribute(LoginFilter.class.getName() + ".securityTokenAuthenticated", Boolean.TRUE);
                MockHttpServletResponse nonStringResp = new MockHttpServletResponse();
                filter.doFilter(nonStringReq, nonStringResp, new MockFilterChain());
                assertThat(nonStringResp.getRedirectedUrl()).isEqualTo(CONTEXT_PATH + "/logoutPage");

                // handleToken returning true without creating a session does not throw
                SecurityTokenManager sessionlessStm = new SecurityTokenManager() {
                    @Override
                    public void requestToken(jakarta.servlet.http.HttpServletRequest req,
                            jakarta.servlet.http.HttpServletResponse resp, jakarta.servlet.FilterChain ch) {
                    }

                    @Override
                    public boolean handleToken(jakarta.servlet.http.HttpServletRequest req,
                            jakarta.servlet.http.HttpServletResponse resp, jakarta.servlet.FilterChain ch) {
                        return true;
                    }
                };
                stmStatic.when(SecurityTokenManager::getInstance).thenReturn(sessionlessStm);
                MockHttpServletRequest sessionlessReq = request("GET", CONTEXT_PATH + "/provider/providercontrol");
                sessionlessReq.setParameter("token", "FAKE-TOKEN");
                MockHttpServletResponse sessionlessResp = new MockHttpServletResponse();
                filter.doFilter(sessionlessReq, sessionlessResp, new MockFilterChain());
                assertThat(sessionlessResp.getRedirectedUrl()).isEqualTo(CONTEXT_PATH + "/logoutPage");
            }
        }

        @Test
        @DisplayName("should handle concurrent IllegalStateException on session attribute access cleanly")
        void shouldHandleIllegalStateException_whenSessionConcurrentlyInvalidated() throws ServletException, IOException {
            // 1) Session invalidated before hasAuthenticatedUser reads "user"
            MockHttpServletRequest req1 = request("GET", CONTEXT_PATH + "/provider/providercontrol");
            MockHttpSession throwingOnUser = new MockHttpSession() {
                @Override
                public Object getAttribute(String name) {
                    throw new IllegalStateException("session invalidated concurrently");
                }
            };
            req1.setSession(throwingOnUser);
            MockHttpServletResponse resp1 = new MockHttpServletResponse();
            filter.doFilter(req1, resp1, new MockFilterChain());
            assertThat(resp1.getRedirectedUrl()).isEqualTo(CONTEXT_PATH + "/logoutPage");

            // 2) Session invalidated between hasAuthenticatedUser and checkLoginLiveness
            MockHttpServletRequest req2 = request("GET", CONTEXT_PATH + "/provider/providercontrol");
            var throwingOnSecurityCode = new MockHttpSession() {
                boolean securityCodeRead;

                @Override
                public Object getAttribute(String name) {
                    if (UserSessionManagerImpl.KEY_USER_SECURITY_CODE.equals(name)) {
                        securityCodeRead = true;
                        throw new IllegalStateException("session invalidated concurrently");
                    }
                    return super.getAttribute(name);
                }
            };
            throwingOnSecurityCode.setAttribute("user", "999998");
            req2.setSession(throwingOnSecurityCode);
            MockHttpServletResponse resp2 = new MockHttpServletResponse();
            filter.doFilter(req2, resp2, new MockFilterChain());
            assertThat(throwingOnSecurityCode.securityCodeRead).isTrue();
            assertThat(resp2.getRedirectedUrl()).isEqualTo(CONTEXT_PATH + "/logoutPage");

            // 3) Session invalidated right after token auth stamps marker
            SecurityTokenManager invalidatingStm = new SecurityTokenManager() {
                @Override
                public void requestToken(jakarta.servlet.http.HttpServletRequest req,
                        jakarta.servlet.http.HttpServletResponse resp, jakarta.servlet.FilterChain ch) {
                }

                @Override
                public boolean handleToken(jakarta.servlet.http.HttpServletRequest req,
                        jakarta.servlet.http.HttpServletResponse resp, jakarta.servlet.FilterChain ch) {
                    return true;
                }
            };
            try (MockedStatic<SecurityTokenManager> stmStatic = mockStatic(SecurityTokenManager.class)) {
                stmStatic.when(SecurityTokenManager::getInstance).thenReturn(invalidatingStm);
                MockHttpServletRequest req3 = request("GET", CONTEXT_PATH + "/provider/providercontrol");
                req3.setParameter("token", "FAKE-TOKEN");
                req3.setSession(new MockHttpSession() {
                    @Override
                    public void setAttribute(String name, Object value) {
                        throw new IllegalStateException("session invalidated");
                    }
                });
                MockHttpServletResponse resp3 = new MockHttpServletResponse();
                filter.doFilter(req3, resp3, new MockFilterChain());
                assertThat(resp3.getRedirectedUrl()).isEqualTo(CONTEXT_PATH + "/logoutPage");
            }
        }

        @Test
        @DisplayName("should not consult AccountLivenessResolver for sessionless requests")
        void shouldNotConsultLivenessResolver_whenRequestHasNoSession() throws ServletException, IOException {
            MockHttpServletRequest request = request("GET", CONTEXT_PATH + "/logoutPage");
            MockHttpServletResponse response = new MockHttpServletResponse();
            MockFilterChain chain = new MockFilterChain();

            filter.doFilter(request, response, chain);

            assertThat(chain.getRequest()).isSameAs(request);
            org.mockito.Mockito.verifyNoInteractions(accountLivenessResolver);
        }
    }

    private static MockHttpServletRequest request(String method, String uri) {
        MockHttpServletRequest request = new MockHttpServletRequest(method, uri);
        request.setContextPath(CONTEXT_PATH);
        request.setRemoteAddr("203.0.113.10");
        return request;
    }

    private static MockHttpServletRequest authenticatedRequest() {
        MockHttpServletRequest request = request("GET", CONTEXT_PATH + "/provider/providercontrol");
        request.getSession(true).setAttribute("user", "999998");
        request.getSession(false).setAttribute(UserSessionManagerImpl.KEY_USER_SECURITY_CODE, LIVE_SECURITY_CODE);
        return request;
    }

    private static Stream<String> statusCodePaths() {
        return UnauthenticatedRejectionResolver.statusCodePathsForTesting();
    }
}
