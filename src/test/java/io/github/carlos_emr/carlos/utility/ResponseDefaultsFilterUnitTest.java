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

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockFilterConfig;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import jakarta.servlet.http.HttpServletResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests for {@link ResponseDefaultsFilter} and {@link ResponseDefaultsFilterResponseWrapper}.
 *
 * @since 2026-05-30
 */
@Tag("unit")
@Tag("security")
@DisplayName("ResponseDefaultsFilter")
class ResponseDefaultsFilterUnitTest {

    @ParameterizedTest
    @ValueSource(strings = {"", "/carlos"})
    @DisplayName("should keep a single indexing policy on login redirects at either context root")
    void shouldKeepRobotsHeader_whenRedirectCommitsDuringChain(String context) throws Exception {
        var request = new MockHttpServletRequest("GET", context + "/");
        request.setContextPath(context);
        var response = new MockHttpServletResponse();

        new ResponseDefaultsFilter().doFilter(request, response, (req, res) -> {
            var http = (HttpServletResponse) res;
            assertThat(http.getHeaders("X-Robots-Tag")).containsExactly("noindex, nofollow");
            http.setHeader("x-robots-tag", "index");
            http.addHeader("X-ROBOTS-TAG", "follow");
            http.setIntHeader("X-Robots-Tag", 1);
            http.addIntHeader("x-robots-tag", 2);
            http.setDateHeader("X-ROBOTS-TAG", 0L);
            http.addDateHeader("X-Robots-Tag", 1000L);
            http.setIntHeader("X-Count", 2);
            http.addIntHeader("X-Count", 3);
            http.setDateHeader("Expires", 0L);
            http.addDateHeader("Expires", 1000L);
            assertThat(http.getHeaders("X-Count")).containsExactly("2", "3");
            assertThat(http.getHeaders("Expires")).containsExactly(
                    "Thu, 01 Jan 1970 00:00:00 GMT", "Thu, 01 Jan 1970 00:00:01 GMT");
            http.sendRedirect(context + "/login.jsp");
        });

        assertThat(response.getRedirectedUrl()).isEqualTo(context + "/login.jsp");
        assertThat(response.getHeaders("X-Robots-Tag")).containsExactly("noindex, nofollow");
    }

    @Test
    @DisplayName("should retain the indexing policy and PDF metadata when a download commits")
    void shouldKeepRobotsHeader_onPdfDownload() throws Exception {
        var config = new MockFilterConfig();
        config.addInitParameter("warnCharsetCacheChange", "true");
        var filter = new ResponseDefaultsFilter();
        filter.init(config);
        var request = new MockHttpServletRequest("GET", "/form/createpdf");
        var response = new MockHttpServletResponse();

        filter.doFilter(request, response, (req, res) -> {
            var http = (HttpServletResponse) res;
            http.setContentType("application/pdf");
            http.setHeader("ETag", null);
            http.setHeader("ETag", "\"pdf-fixture\"");
            http.setHeader("X-Robots-Tag", null);
            http.flushBuffer();
        });

        assertThat(response.getContentType()).startsWith("application/pdf");
        assertThat(response.getHeader("ETag")).isEqualTo("\"pdf-fixture\"");
        assertThat(response.getHeaders("X-Robots-Tag")).containsExactly("noindex, nofollow");
    }

    @Test
    @DisplayName("should keep one copy of each policy when a download repeats its configured headers")
    void shouldKeepBothPolicies_whenScopedDirectiveComesFirst() {
        var raw = new MockHttpServletResponse();
        String invariant = ResponseDefaultsFilter.BASELINE_CONTENT_SECURITY_POLICY_WITHOUT_FORM_ACTION;
        String baseline = "form-action 'self'; " + invariant;
        raw.setHeader("Content-Security-Policy", baseline);
        raw.setHeader("X-Robots-Tag", "noindex, nofollow");
        var wrapped = new ResponseDefaultsFilterResponseWrapper(raw, false, false, baseline, invariant, null);

        wrapped.addHeader("X-Robots-Tag", "noindex, nofollow");
        wrapped.setHeader("Content-Security-Policy", baseline);

        assertThat(raw.getHeaders("X-Robots-Tag")).containsExactly("noindex, nofollow");
        assertThat(raw.getHeaders("Content-Security-Policy")).containsExactly(baseline);
    }

    @Test
    @DisplayName("should apply the indexing policy on an error dispatch")
    void shouldSetRobotsHeader_onErrorDispatch() throws Exception {
        var request = new MockHttpServletRequest("GET", "/error.jsp");
        request.setDispatcherType(jakarta.servlet.DispatcherType.ERROR);
        var response = new MockHttpServletResponse();
        new ResponseDefaultsFilter().doFilter(request, response, (req, res) -> res.flushBuffer());
        assertThat(response.getHeaders("X-Robots-Tag")).containsExactly("noindex, nofollow");
    }

    @Test
    @DisplayName("should set Referrer-Policy same-origin before and after filter chain")
    void shouldSetReferrerPolicySameOrigin_beforeAndAfterFilterChain() throws Exception {
        ResponseDefaultsFilter filter = new ResponseDefaultsFilter();
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/demographic/search");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, (servletRequest, servletResponse) -> {
            HttpServletResponse httpResponse = (HttpServletResponse) servletResponse;
            assertThat(httpResponse.getHeader("Referrer-Policy")).isEqualTo("same-origin");
            httpResponse.setHeader("Referrer-Policy", "unsafe-url");
            response.setHeader("X-Robots-Tag", "index");
        });

        assertThat(response.getHeader("Referrer-Policy")).isEqualTo("same-origin");
        assertThat(response.getHeaders("X-Robots-Tag")).containsExactly("noindex, nofollow");
        assertThat(response.getHeader("Cross-Origin-Resource-Policy")).isEqualTo("same-origin");
    }

    /**
     * Tomcat strips a path parameter before mapping, so {@code consultationClinicalData;.png} runs
     * the clinical-data action (Struts 7.5 dispatches it). The cache decision must follow the path
     * that runs, not the raw URI's static-looking suffix.
     */
    @Test
    @DisplayName("should disable caching when a path parameter makes an action URI look static")
    void shouldDisableCaching_whenPathParameterGivesActionStaticSuffix() throws Exception {
        ResponseDefaultsFilter filter = new ResponseDefaultsFilter();
        MockHttpServletRequest request = new MockHttpServletRequest("GET",
                "/carlos/oscarConsultationRequest/consultationClinicalData;.png");
        request.setContextPath("/carlos");
        request.setServletPath("/oscarConsultationRequest/consultationClinicalData");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, (servletRequest, servletResponse) -> { });

        assertThat(response.getHeader("Cache-Control")).contains("no-store");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "/", "/login.jsp", "/login.jsp/", "/oauth2/consent//"})
    @DisplayName("should keep dynamic entries and staff forms out of caches at both context roots")
    void shouldPreventCaching_whenStaffPathHasAnOptionalTrailingSlash(String path) throws Exception {
        var filter = new ResponseDefaultsFilter();
        var request = new MockHttpServletRequest("GET", "/carlos" + path);
        request.setContextPath("/carlos");
        var response = new MockHttpServletResponse();
        filter.doFilter(request, response, (req, res) -> { });
        assertThat(response.getHeader("Cache-Control")).contains("no-store");
    }

    @Test
    @DisplayName("should leave caching alone for a real static file")
    void shouldLeaveCachingUnset_forStaticImage() throws Exception {
        ResponseDefaultsFilter filter = new ResponseDefaultsFilter();
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/carlos/images/Logo.png");
        request.setContextPath("/carlos");
        request.setServletPath("/images/Logo.png");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, (servletRequest, servletResponse) -> { });

        assertThat(response.getHeader("Cache-Control")).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "/provider/providercontrol",
            "/schedule/scheduleDisplay",
            "/form/createpdf",
            "/ws/rs/status/checkIfAuthed",
            "/images/Logo.png",
            "/common/OntarioMDRedirectEvil",
            "/ws/oauth/authorizeEvil"
    })
    @DisplayName("should enforce baseline Content-Security-Policy across Struts, basic-stack, non-Struts and static routes")
    void shouldEnforceBaselineCsp_forStandardApplicationRoutes(String servletPath) throws Exception {
        ResponseDefaultsFilter filter = new ResponseDefaultsFilter();
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/carlos" + servletPath);
        request.setContextPath("/carlos");
        request.setServletPath(servletPath);
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, (req, res) -> {
            HttpServletResponse httpRes = (HttpServletResponse) res;
            assertThat(httpRes.getHeaders("X-Robots-Tag")).containsExactly("noindex, nofollow");
            assertThat(httpRes.getHeaders(ResponseDefaultsFilter.CONTENT_SECURITY_POLICY_HEADER))
                    .containsExactly(ResponseDefaultsFilter.BASELINE_CONTENT_SECURITY_POLICY);
        });

        assertThat(response.getHeaders(ResponseDefaultsFilter.CONTENT_SECURITY_POLICY_HEADER))
                .containsExactly(ResponseDefaultsFilter.BASELINE_CONTENT_SECURITY_POLICY);
    }

    @Test
    @DisplayName("should preserve stricter downstream sandbox CSP alongside invariant baseline even when committed")
    void shouldPreserveStricterDownstreamCsp_whenResponseCommitsDuringChain() throws Exception {
        ResponseDefaultsFilter filter = new ResponseDefaultsFilter();
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/carlos/report/DownloadLetter");
        request.setContextPath("/carlos");
        request.setServletPath("/report/DownloadLetter");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, (req, res) -> {
            HttpServletResponse httpRes = (HttpServletResponse) res;
            httpRes.setHeader(ResponseDefaultsFilter.CONTENT_SECURITY_POLICY_HEADER, "sandbox; default-src 'none'");
            httpRes.getOutputStream().write("template".getBytes(StandardCharsets.UTF_8));
            httpRes.flushBuffer();
        });

        assertThat(response.isCommitted()).isTrue();
        assertThat(response.getHeaders(ResponseDefaultsFilter.CONTENT_SECURITY_POLICY_HEADER))
                .containsExactly(
                        "sandbox; default-src 'none'",
                        ResponseDefaultsFilter.BASELINE_CONTENT_SECURITY_POLICY);
    }

    @Test
    @DisplayName("should prevent downstream setHeader or addHeader from erasing or weakening baseline CSP")
    void shouldPreventWeakeningOrClearingBaselineCsp_byDownstreamHandlers() throws Exception {
        ResponseDefaultsFilter filter = new ResponseDefaultsFilter();
        MockFilterConfig config = new MockFilterConfig();
        config.addInitParameter("forceStrongETag", "false");
        config.addInitParameter("warnCharsetCacheChange", "false");
        filter.init(config);

        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/carlos/provider/providercontrol");
        request.setContextPath("/carlos");
        request.setServletPath("/provider/providercontrol");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, (req, res) -> {
            HttpServletResponse httpRes = (HttpServletResponse) res;
            httpRes.setHeader(ResponseDefaultsFilter.CONTENT_SECURITY_POLICY_HEADER, "   ");
            httpRes.setHeader(ResponseDefaultsFilter.CONTENT_SECURITY_POLICY_HEADER, null);
            httpRes.addHeader(ResponseDefaultsFilter.CONTENT_SECURITY_POLICY_HEADER, "");
            httpRes.addHeader(ResponseDefaultsFilter.CONTENT_SECURITY_POLICY_HEADER, null);
            assertThat(httpRes.getHeaders(ResponseDefaultsFilter.CONTENT_SECURITY_POLICY_HEADER))
                    .containsExactly(ResponseDefaultsFilter.BASELINE_CONTENT_SECURITY_POLICY);

            httpRes.setHeader(ResponseDefaultsFilter.CONTENT_SECURITY_POLICY_HEADER, "default-src *");
            httpRes.addHeader(ResponseDefaultsFilter.CONTENT_SECURITY_POLICY_HEADER, "img-src 'self'");
        });

        assertThat(response.getHeaders(ResponseDefaultsFilter.CONTENT_SECURITY_POLICY_HEADER))
                .contains("default-src *", ResponseDefaultsFilter.BASELINE_CONTENT_SECURITY_POLICY, "img-src 'self'");
    }

    @Test
    @DisplayName("should restore baseline CSP and security headers when downstream calls response.reset()")
    void shouldRestoreBaselineCspAndSecurityHeaders_whenResponseIsReset() throws Exception {
        ResponseDefaultsFilter filter = new ResponseDefaultsFilter();
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/carlos/casemgmt/print");
        request.setContextPath("/carlos");
        request.setServletPath("/casemgmt/print");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, (req, res) -> {
            HttpServletResponse httpRes = (HttpServletResponse) res;
            httpRes.reset();
            assertThat(httpRes.getHeaders("X-Robots-Tag")).containsExactly("noindex, nofollow");
            assertThat(httpRes.getHeader("X-Frame-Options")).isEqualTo("SAMEORIGIN");
            assertThat(httpRes.getHeader(ResponseDefaultsFilter.CONTENT_SECURITY_POLICY_HEADER))
                    .isEqualTo(ResponseDefaultsFilter.BASELINE_CONTENT_SECURITY_POLICY);
            httpRes.sendError(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
        });

        assertThat(response.getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
        assertThat(response.getHeader(ResponseDefaultsFilter.CONTENT_SECURITY_POLICY_HEADER))
                .isEqualTo(ResponseDefaultsFilter.BASELINE_CONTENT_SECURITY_POLICY);
    }

    @Test
    @DisplayName("should restore baseline CSP after chain if raw response lost CSP headers")
    void shouldRestoreBaselineCspAfterChain_whenRawResponseLacksCspHeader() throws Exception {
        ResponseDefaultsFilter filter = new ResponseDefaultsFilter();
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/carlos/someAction");
        request.setContextPath("/carlos");
        request.setServletPath("/someAction");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, (req, res) -> response.setHeader(
                ResponseDefaultsFilter.CONTENT_SECURITY_POLICY_HEADER, ""));

        assertThat(response.getHeaders(ResponseDefaultsFilter.CONTENT_SECURITY_POLICY_HEADER))
                .containsExactly(ResponseDefaultsFilter.BASELINE_CONTENT_SECURITY_POLICY);
    }

    @Test
    @DisplayName("should scope form-action to OntarioMD origin only on /common/OntarioMDRedirect")
    void shouldScopeFormActionToOntarioMd_forOntarioMdRedirectRoute() throws Exception {
        ResponseDefaultsFilter filter = new ResponseDefaultsFilter();
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/carlos/common/OntarioMDRedirect");
        request.setContextPath("/carlos");
        request.setServletPath("/common/OntarioMDRedirect");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, (req, res) -> { });

        assertThat(response.getHeaders(ResponseDefaultsFilter.CONTENT_SECURITY_POLICY_HEADER))
                .containsExactly(ResponseDefaultsFilter.ONTARIO_MD_FORM_ACTION_CSP);
    }

    @ParameterizedTest
    @ValueSource(strings = {"/ws/oauth/authorize", "/ws/oauth/authorize/"})
    @DisplayName("should allow exact-origin form-action override on GET/HEAD /ws/oauth/authorize while keeping base directives invariant")
    void shouldAllowScopedFormActionOverride_onOAuthAuthorizeRoute(String authorizePath) throws Exception {
        ResponseDefaultsFilter filter = new ResponseDefaultsFilter();
        String scopedPolicy = ResponseDefaultsFilter.BASELINE_CONTENT_SECURITY_POLICY_WITHOUT_FORM_ACTION
                + "; form-action 'self' https://partner.example";

        for (String method : new String[]{"GET", "HEAD"}) {
            MockHttpServletRequest request = new MockHttpServletRequest(method, "/carlos" + authorizePath);
            request.setContextPath("/carlos");
            request.setServletPath(authorizePath);
            MockHttpServletResponse response = new MockHttpServletResponse();

            filter.doFilter(request, response, (req, res) -> {
                HttpServletResponse httpRes = (HttpServletResponse) res;
                assertThat(httpRes.getHeader(ResponseDefaultsFilter.CONTENT_SECURITY_POLICY_HEADER))
                        .isEqualTo(ResponseDefaultsFilter.BASELINE_CONTENT_SECURITY_POLICY);
                httpRes.setHeader(ResponseDefaultsFilter.CONTENT_SECURITY_POLICY_HEADER, scopedPolicy);
            });

            assertThat(response.getHeaders(ResponseDefaultsFilter.CONTENT_SECURITY_POLICY_HEADER))
                    .containsExactly(scopedPolicy);
        }
    }

    @Test
    @DisplayName("should keep strict baseline form-action on POST /ws/oauth/authorize and when GET sets a partial CSP without form-action")
    void shouldRetainStrictBaselineCsp_whenOAuthAuthorizeIsPostOrLacksFormAction() throws Exception {
        ResponseDefaultsFilter filter = new ResponseDefaultsFilter();
        String scopedPolicy = ResponseDefaultsFilter.BASELINE_CONTENT_SECURITY_POLICY_WITHOUT_FORM_ACTION
                + "; form-action 'self' https://partner.example";

        // POST /ws/oauth/authorize must never drop form-action 'self'
        MockHttpServletRequest postRequest = new MockHttpServletRequest("POST", "/carlos/ws/oauth/authorize");
        postRequest.setContextPath("/carlos");
        postRequest.setServletPath("/ws/oauth/authorize");
        MockHttpServletResponse postResponse = new MockHttpServletResponse();
        filter.doFilter(postRequest, postResponse, (req, res) -> ((HttpServletResponse) res)
                .setHeader(ResponseDefaultsFilter.CONTENT_SECURITY_POLICY_HEADER, scopedPolicy));
        assertThat(postResponse.getHeaders(ResponseDefaultsFilter.CONTENT_SECURITY_POLICY_HEADER))
                .containsExactly(scopedPolicy, ResponseDefaultsFilter.BASELINE_CONTENT_SECURITY_POLICY);

        // GET /ws/oauth/authorize setting a policy without '; form-action ' must retain baselineCsp (including form-action 'self')
        for (String partialPolicy : new String[]{
                "sandbox",
                ResponseDefaultsFilter.BASELINE_CONTENT_SECURITY_POLICY_WITHOUT_FORM_ACTION,
                ResponseDefaultsFilter.BASELINE_CONTENT_SECURITY_POLICY_WITHOUT_FORM_ACTION + "; img-src 'self'",
                "form-action 'self' https://partner.example"
        }) {
            MockHttpServletRequest getRequest = new MockHttpServletRequest("GET", "/carlos/ws/oauth/authorize");
            getRequest.setContextPath("/carlos");
            getRequest.setServletPath("/ws/oauth/authorize");
            MockHttpServletResponse getResponse = new MockHttpServletResponse();
            filter.doFilter(getRequest, getResponse, (req, res) -> ((HttpServletResponse) res)
                    .setHeader(ResponseDefaultsFilter.CONTENT_SECURITY_POLICY_HEADER, partialPolicy));
            assertThat(getResponse.getHeaders(ResponseDefaultsFilter.CONTENT_SECURITY_POLICY_HEADER))
                    .as("partial policy %s on GET /ws/oauth/authorize", partialPolicy)
                    .containsExactly(partialPolicy, ResponseDefaultsFilter.BASELINE_CONTENT_SECURITY_POLICY);
        }

        // Setting the exact baseline on GET /ws/oauth/authorize must not duplicate the header
        MockHttpServletRequest exactRequest = new MockHttpServletRequest("GET", "/carlos/ws/oauth/authorize");
        exactRequest.setContextPath("/carlos");
        exactRequest.setServletPath("/ws/oauth/authorize");
        MockHttpServletResponse exactResponse = new MockHttpServletResponse();
        filter.doFilter(exactRequest, exactResponse, (req, res) -> ((HttpServletResponse) res)
                .setHeader(ResponseDefaultsFilter.CONTENT_SECURITY_POLICY_HEADER,
                        ResponseDefaultsFilter.BASELINE_CONTENT_SECURITY_POLICY));
        assertThat(exactResponse.getHeaders(ResponseDefaultsFilter.CONTENT_SECURITY_POLICY_HEADER))
                .containsExactly(ResponseDefaultsFilter.BASELINE_CONTENT_SECURITY_POLICY);
    }

    @Test
    @DisplayName("should match CSP header name and OAuth GET/HEAD methods using ASCII-only case folding")
    void shouldMatchCspHeaderAndHttpMethods_usingAsciiCaseFoldingOnly() {
        assertThat(ResponseDefaultsFilter.isContentSecurityPolicyHeader("Content-Security-Policy")).isTrue();
        assertThat(ResponseDefaultsFilter.isContentSecurityPolicyHeader("content-security-policy")).isTrue();
        assertThat(ResponseDefaultsFilter.isContentSecurityPolicyHeader("CONTENT-SECURITY-POLICY")).isTrue();
        assertThat(ResponseDefaultsFilter.isContentSecurityPolicyHeader(null)).isFalse();
        assertThat(ResponseDefaultsFilter.isContentSecurityPolicyHeader("X-Other")).isFalse();
        assertThat(ResponseDefaultsFilter.isContentSecurityPolicyHeader("Content-Security-PolicX")).isFalse();
        // Unicode long s (\u017F) must not case-fold to ASCII 's'
        assertThat(ResponseDefaultsFilter.isContentSecurityPolicyHeader("Content-\u017Fecurity-Policy")).isFalse();

        String baseline = ResponseDefaultsFilter.BASELINE_CONTENT_SECURITY_POLICY;
        assertThat(ResponseDefaultsFilter.invariantContentSecurityPolicyFor("/ws/oauth/authorize", "get", baseline))
                .isEqualTo(ResponseDefaultsFilter.BASELINE_CONTENT_SECURITY_POLICY_WITHOUT_FORM_ACTION);
        assertThat(ResponseDefaultsFilter.invariantContentSecurityPolicyFor("/ws/oauth/authorize", "head", baseline))
                .isEqualTo(ResponseDefaultsFilter.BASELINE_CONTENT_SECURITY_POLICY_WITHOUT_FORM_ACTION);
        assertThat(ResponseDefaultsFilter.invariantContentSecurityPolicyFor("/ws/oauth/authorize", "PUT", baseline))
                .isEqualTo(baseline);
        assertThat(ResponseDefaultsFilter.invariantContentSecurityPolicyFor("/ws/oauth/authorize", null, baseline))
                .isEqualTo(baseline);
    }

    @Test
    @DisplayName("should scope the mobile return exception to the exact consent GET")
    void shouldKeepStaffFormPolicy_whenNotRenderingMobileConsent() {
        String baseline = ResponseDefaultsFilter.BASELINE_CONTENT_SECURITY_POLICY;
        assertThat(ResponseDefaultsFilter.invariantContentSecurityPolicyFor("/oauth2/consent", "GET", baseline))
                .isEqualTo(ResponseDefaultsFilter.CONSENT_CONTENT_SECURITY_POLICY_WITHOUT_FORM_ACTION);
        assertThat(ResponseDefaultsFilter.invariantContentSecurityPolicyFor("/smart/consent", "GET", baseline))
                .isEqualTo(ResponseDefaultsFilter.CONSENT_CONTENT_SECURITY_POLICY_WITHOUT_FORM_ACTION);
        assertThat(ResponseDefaultsFilter.invariantContentSecurityPolicyFor("/oauth2/consent", "POST", baseline))
                .isEqualTo(baseline);
        assertThat(ResponseDefaultsFilter.invariantContentSecurityPolicyFor("/oauth2/consent", "HEAD", baseline))
                .isEqualTo(baseline);
        assertThat(ResponseDefaultsFilter.invariantContentSecurityPolicyFor("/oauth2/consent/", "GET", baseline))
                .isEqualTo(baseline);
        assertThat(ResponseDefaultsFilter.invariantContentSecurityPolicyFor("/select_facility", "GET", baseline))
                .isEqualTo(baseline);
    }

    @Test
    @DisplayName("should preserve ETag stripping and null-safe setContentType on wrapper")
    void shouldStripWeakETagAndHandleNullContentType_onResponseWrapper() {
        MockHttpServletResponse raw = new MockHttpServletResponse();
        ResponseDefaultsFilterResponseWrapper wrapper = new ResponseDefaultsFilterResponseWrapper(raw, true, true);

        wrapper.setHeader("ETag", "W/\"abc123\"");
        wrapper.setContentType(null);
        wrapper.setContentType("text/html; charset=UTF-8");
        wrapper.setCharacterEncoding("UTF-8");
        wrapper.setHeader("Content-Type", null);
        wrapper.setHeader("Content-Type", "text/plain");
        wrapper.setHeader("Content-Type", "text/plain; charset=UTF-8");
        wrapper.setHeader("Content-Type", "text/plain; charset=ISO-8859-1");
        wrapper.setHeader("Cache-Control", "no-store");
        wrapper.addHeader("X-Test-Header", "1");
        wrapper.setHeader("X-Robots-Tag", "noindex");
        assertThat(raw.getHeader("X-Robots-Tag")).isEqualTo("noindex");
        wrapper.reset();

        assertThat(raw.getHeader("ETag")).isNull();
        wrapper.setHeader("ETag", "W/\"def456\"");
        assertThat(raw.getHeader("ETag")).isEqualTo("\"def456\"");

        MockHttpServletResponse rawWithCsp = new MockHttpServletResponse();
        ResponseDefaultsFilterResponseWrapper cspWrapper = new ResponseDefaultsFilterResponseWrapper(
                rawWithCsp, false, false,
                ResponseDefaultsFilter.BASELINE_CONTENT_SECURITY_POLICY,
                ResponseDefaultsFilter.BASELINE_CONTENT_SECURITY_POLICY,
                null);
        cspWrapper.setHeader(ResponseDefaultsFilter.CONTENT_SECURITY_POLICY_HEADER,
                ResponseDefaultsFilter.BASELINE_CONTENT_SECURITY_POLICY);
        cspWrapper.addHeader("X-Other", "val");
        assertThat(rawWithCsp.getHeaders(ResponseDefaultsFilter.CONTENT_SECURITY_POLICY_HEADER))
                .containsExactly(ResponseDefaultsFilter.BASELINE_CONTENT_SECURITY_POLICY);
        assertThat(rawWithCsp.getHeader("X-Other")).isEqualTo("val");
    }

    @Test
    @DisplayName("should map ResponseDefaultsFilter ahead of Struts on REQUEST and ERROR dispatches in web.xml")
    void shouldMapResponseDefaultsFilterBeforeStrutsOnRequestAndError_inWebXml() throws Exception {
        String webXml = Files.readString(Path.of("src/main/webapp/WEB-INF/web.xml"), StandardCharsets.UTF_8);
        java.util.regex.Matcher matcher = java.util.regex.Pattern
                .compile("<filter-name>ResponseDefaultsFilter</filter-name>\\s*<url-pattern>/\\*</url-pattern>")
                .matcher(webXml);
        assertThat(matcher.find()).isTrue();
        int filterMappingIdx = matcher.start();
        int strutsMappingIdx = webXml.indexOf("<filter-name>struts2-execute</filter-name>");
        assertThat(filterMappingIdx).isLessThan(strutsMappingIdx);
        int mappingEnd = webXml.indexOf("</filter-mapping>", filterMappingIdx);
        String mappingBlock = webXml.substring(filterMappingIdx, mappingEnd);
        assertThat(mappingBlock)
                .contains("<dispatcher>REQUEST</dispatcher>")
                .contains("<dispatcher>ERROR</dispatcher>");
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({
            "GET, /carlos, /carlos/encounter/chartspace, camera=(self)",
            "GET, '', /encounter/chartspace, camera=(self)",
            "POST, /carlos, /carlos/encounter/chartspace, camera=()",
            "GET, /carlos, /carlos/encounter/chartspace/photo, camera=()",
            "GET, /carlos, /carlos/encounter/chartspace/block, camera=()",
            "GET, /carlos, /carlos/encounter/chartspaceX, camera=()",
            "GET, /carlos, /carlos/demographic/search, camera=()",
            "GET, /carlos, /carlos/x/encounter/chartspace, camera=()"})
    @DisplayName("should allow the camera from this origin on the ChartSpace page only, before and after the chain")
    void shouldAllowCamera_onChartSpacePageOnly(String method, String context, String uri, String camera) throws Exception {
        ResponseDefaultsFilter filter = new ResponseDefaultsFilter();
        MockHttpServletRequest request = new MockHttpServletRequest(method, uri);
        request.setContextPath(context);
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, (servletRequest, servletResponse) ->
                ((HttpServletResponse) servletResponse).setHeader("Permissions-Policy", "camera=*"));

        assertThat(response.getHeader("Permissions-Policy")).isEqualTo(camera + ", microphone=(), geolocation=()");
    }

    @Test
    @DisplayName("should set Cache-Control no-store for canonical and trailing-slash REST endpoints")
    void shouldSetNoStoreCacheControl_forTrailingSlashRestEndpoints() throws Exception {
        ResponseDefaultsFilter filter = new ResponseDefaultsFilter();
        for (String uri : new String[]{
                "/carlos/ws/services/eform/instance/5",
                "/carlos/ws/services/eform/instance/5/",
                "/carlos/ws/services/demographics/",
                "/carlos/ws/rs/eform/instance/5//"}) {
            MockHttpServletRequest request = new MockHttpServletRequest("GET", uri);
            MockHttpServletResponse response = new MockHttpServletResponse();

            filter.doFilter(request, response, (req, res) -> {});

            assertThat(response.getHeader("Cache-Control"))
                    .as("Cache-Control for %s", uri)
                    .isEqualTo("no-store, no-cache, must-revalidate");
        }
    }

    @Test
    @DisplayName("should require revalidation (no-cache, not no-store) for unversioned first-party JS and CSS")
    void shouldSetNoCacheRevalidation_forUnversionedFirstPartyScriptsAndStyles() throws Exception {
        ResponseDefaultsFilter filter = new ResponseDefaultsFilter();
        for (String uri : new String[]{"/carlos/js/app.js", "/js/native-form/model.js", "/css/native-form/form.css"}) {
            MockHttpServletRequest request = new MockHttpServletRequest("GET", uri);
            MockHttpServletResponse response = new MockHttpServletResponse();

            filter.doFilter(request, response, (req, res) -> {});

            assertThat(response.getHeader("Cache-Control"))
                    .as("Cache-Control for %s", uri)
                    .isEqualTo("no-cache");
        }
    }

    @Test
    @DisplayName("should leave Cache-Control unset for build-versioned first-party assets and vendor library assets")
    void shouldLeaveCacheControlUnset_forVersionedFirstPartyAndLibraryAssets() throws Exception {
        Properties stamp = new Properties();
        stamp.setProperty(BuildInfo.VERSION_KEY, "2026.08.0");
        stamp.setProperty(BuildInfo.DATE_KEY, "2026-09-01 10:15:07 AM");
        stamp.setProperty(BuildInfo.ASSETS_KEY, "FAKE-native-form-assets");
        BuildInfo build = new BuildInfo(stamp);
        ResponseDefaultsFilter filter = new ResponseDefaultsFilter(build);

        MockHttpServletRequest versioned = new MockHttpServletRequest("GET", "/carlos/css/native-form/form.css");
        versioned.setContextPath("/carlos");
        versioned.setServletPath("/css/native-form/form.css");
        versioned.setQueryString("v=" + build.getAssetVersion());
        MockHttpServletResponse versionedResponse = new MockHttpServletResponse();
        filter.doFilter(versioned, versionedResponse, (req, res) -> {});
        assertThat(versionedResponse.getHeader("Cache-Control")).isNull();
        assertThat(versionedResponse.getHeader("X-Carlos-Asset-Build")).isEqualTo("current");

        MockHttpServletRequest staleVersion = new MockHttpServletRequest("GET", "/carlos/css/native-form/form.css");
        staleVersion.setContextPath("/carlos");
        staleVersion.setServletPath("/css/native-form/form.css");
        staleVersion.setQueryString("v=0000000000");
        MockHttpServletResponse staleResponse = new MockHttpServletResponse();
        filter.doFilter(staleVersion, staleResponse, (req, res) -> {});
        assertThat(staleResponse.getHeader("Cache-Control")).isEqualTo("no-cache");
        assertThat(staleResponse.getHeader("X-Carlos-Asset-Build")).isNull();

        MockHttpServletRequest vendor = new MockHttpServletRequest("GET", "/carlos/library/bootstrap/5.3.3/bootstrap.min.css");
        vendor.setContextPath("/carlos");
        vendor.setServletPath("/library/bootstrap/5.3.3/bootstrap.min.css");
        MockHttpServletResponse vendorResponse = new MockHttpServletResponse();
        filter.doFilter(vendor, vendorResponse, (req, res) -> {});
        assertThat(vendorResponse.getHeader("Cache-Control")).isNull();
    }

    @Test
    @DisplayName("should say that a static file's address is this build's own only when it is (#7452)")
    void shouldNameTheAssetBuild_forItsOwnAddressOnly() throws Exception {
        Properties stamp = new Properties();
        stamp.setProperty(BuildInfo.VERSION_KEY, "2026.08.0");
        stamp.setProperty(BuildInfo.ASSETS_KEY, "FAKE-checksum-1");
        BuildInfo build = new BuildInfo(stamp);
        stamp.setProperty(BuildInfo.ASSETS_KEY, "FAKE-checksum-2");
        String own = "v=" + build.getAssetVersion();
        String next = "v=" + new BuildInfo(stamp).getAssetVersion();

        assertThat(assetBuild(build, "GET", own)).isEqualTo("current");
        assertThat(assetBuild(build, "HEAD", own)).isEqualTo("current");
        for (String other : new String[]{next, own + "&x=1", "v=", "", null}) {
            assertThat(assetBuild(build, "GET", other)).as("query %s", other).isNull();
        }
    }

    private static String assetBuild(BuildInfo build, String method, String query) throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest(method, "/carlos/share/javascript/mainMenu.js");
        request.setQueryString(query);
        MockHttpServletResponse response = new MockHttpServletResponse();
        new ResponseDefaultsFilter(build).doFilter(request, response, (req, res) -> {});
        return response.getHeader("X-Carlos-Asset-Build");
    }

    @Test
    @DisplayName("should take the cache endings and the encoding from the filter's own settings")
    void shouldApplyEndingsAndEncoding_fromFilterConfig() throws Exception {
        MockFilterConfig config = new MockFilterConfig();
        config.addInitParameter("noCacheEndings", " .fake, ,.other ");
        config.addInitParameter("setEncoding", "true");
        config.addInitParameter("encoding", "ISO-8859-1");

        assertThat(configured(config, "/carlos/page.fake").getHeader("Cache-Control")).contains("no-store");
        assertThat(configured(config, "/carlos/page.other").getHeader("Cache-Control")).contains("no-store");
        // Not in the configured list, and no blank entry that every path would end with.
        MockHttpServletResponse unlisted = configured(config, "/carlos/page.json");
        assertThat(unlisted.getHeader("Cache-Control")).isNull();
        assertThat(unlisted.getCharacterEncoding()).isEqualTo("ISO-8859-1");
    }

    @Test
    @DisplayName("should leave the encoding and caching alone when the filter's settings turn them off")
    void shouldLeaveEncodingAndCaching_whenFilterConfigTurnsThemOff() throws Exception {
        MockFilterConfig config = new MockFilterConfig();
        config.addInitParameter("setEncoding", "false");
        config.addInitParameter("encoding", "UTF-8");
        config.addInitParameter("setNoCache", "false");

        MockHttpServletResponse response = configured(config, "/carlos/page.json");

        assertThat(response.getHeader("Cache-Control")).isNull();
        assertThat(response.isCharset()).isFalse();
        assertThat(response.getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
    }

    private static MockHttpServletResponse configured(MockFilterConfig config, String uri) throws Exception {
        ResponseDefaultsFilter filter = new ResponseDefaultsFilter();
        filter.init(config);
        MockHttpServletResponse response = new MockHttpServletResponse();
        filter.doFilter(new MockHttpServletRequest("GET", uri), response, (req, res) -> {});
        return response;
    }

    @Test
    @DisplayName("should refuse framing and stay on the origin on both consent pages")
    void shouldSetConsentPolicy_forConsentPages() {
        for (String page : new String[]{"/oauth2/consent", "/smart/consent"}) {
            assertThat(ResponseDefaultsFilter.baselineContentSecurityPolicyFor(page)).as(page)
                    .isEqualTo(ResponseDefaultsFilter.CONSENT_CONTENT_SECURITY_POLICY);
        }
    }

    @Test
    @DisplayName("should preserve stricter downstream X-Frame-Options DENY and Referrer-Policy no-referrer")
    void shouldPreserveStricterFrameAndReferrerHeaders_whenSetDownstream() throws Exception {
        ResponseDefaultsFilter filter = new ResponseDefaultsFilter();
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/carlos/oauth2/consent");
        request.setContextPath("/carlos");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, (req, res) -> {
            HttpServletResponse httpRes = (HttpServletResponse) res;
            httpRes.setHeader("X-Frame-Options", "DENY");
            httpRes.setHeader("Referrer-Policy", "no-referrer");
        });

        assertThat(response.getHeader("X-Frame-Options")).isEqualTo("DENY");
        assertThat(response.getHeader("Referrer-Policy")).isEqualTo("no-referrer");

        MockHttpServletResponse weakened = new MockHttpServletResponse();
        filter.doFilter(request, weakened, (req, res) -> {
            HttpServletResponse httpRes = (HttpServletResponse) res;
            httpRes.setHeader("X-Frame-Options", "ALLOWALL");
            httpRes.setHeader("Referrer-Policy", "unsafe-url");
        });

        assertThat(weakened.getHeader("X-Frame-Options")).isEqualTo("SAMEORIGIN");
        assertThat(weakened.getHeader("Referrer-Policy")).isEqualTo("same-origin");
    }
}
