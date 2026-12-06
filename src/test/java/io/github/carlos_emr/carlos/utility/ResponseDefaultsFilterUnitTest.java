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
        });

        assertThat(response.getHeader("Referrer-Policy")).isEqualTo("same-origin");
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
    @DisplayName("should allow exact-origin form-action override on /ws/oauth/authorize while keeping base directives invariant")
    void shouldAllowScopedFormActionOverride_onOAuthAuthorizeRoute(String authorizePath) throws Exception {
        ResponseDefaultsFilter filter = new ResponseDefaultsFilter();
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/carlos" + authorizePath);
        request.setContextPath("/carlos");
        request.setServletPath(authorizePath);
        MockHttpServletResponse response = new MockHttpServletResponse();
        String scopedPolicy = ResponseDefaultsFilter.BASELINE_CONTENT_SECURITY_POLICY_WITHOUT_FORM_ACTION
                + "; form-action 'self' https://partner.example";

        filter.doFilter(request, response, (req, res) -> {
            HttpServletResponse httpRes = (HttpServletResponse) res;
            // Before AuthorizeResource overrides it, default policy enforces form-action 'self'
            assertThat(httpRes.getHeader(ResponseDefaultsFilter.CONTENT_SECURITY_POLICY_HEADER))
                    .isEqualTo(ResponseDefaultsFilter.BASELINE_CONTENT_SECURITY_POLICY);
            httpRes.setHeader(ResponseDefaultsFilter.CONTENT_SECURITY_POLICY_HEADER, scopedPolicy);
        });

        assertThat(response.getHeaders(ResponseDefaultsFilter.CONTENT_SECURITY_POLICY_HEADER))
                .containsExactly(scopedPolicy);
    }

    @Test
    @DisplayName("should retain invariant base directives if /ws/oauth/authorize sets a partial CSP")
    void shouldRetainInvariantBaseDirectives_whenOAuthAuthorizeSetsPartialCsp() throws Exception {
        ResponseDefaultsFilter filter = new ResponseDefaultsFilter();
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/carlos/ws/oauth/authorize");
        request.setContextPath("/carlos");
        request.setServletPath("/ws/oauth/authorize");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, (req, res) -> ((HttpServletResponse) res)
                .setHeader(ResponseDefaultsFilter.CONTENT_SECURITY_POLICY_HEADER, "form-action 'self' https://partner.example"));

        assertThat(response.getHeaders(ResponseDefaultsFilter.CONTENT_SECURITY_POLICY_HEADER))
                .containsExactly(
                        "form-action 'self' https://partner.example",
                        ResponseDefaultsFilter.BASELINE_CONTENT_SECURITY_POLICY_WITHOUT_FORM_ACTION);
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
        wrapper.setHeader("Content-Type", "text/plain; charset=ISO-8859-1");
        wrapper.setHeader("Cache-Control", "no-store");
        wrapper.reset();

        assertThat(raw.getHeader("ETag")).isNull();
        wrapper.setHeader("ETag", "W/\"def456\"");
        assertThat(raw.getHeader("ETag")).isEqualTo("\"def456\"");
    }

    @Test
    @DisplayName("should map ResponseDefaultsFilter ahead of Struts on REQUEST and ERROR dispatches in web.xml")
    void shouldMapResponseDefaultsFilterBeforeStrutsOnRequestAndError_inWebXml() throws Exception {
        String webXml = Files.readString(Path.of("src/main/webapp/WEB-INF/web.xml"), StandardCharsets.UTF_8);
        int filterMappingIdx = webXml.indexOf("<filter-name>ResponseDefaultsFilter</filter-name>\n\t\t<url-pattern>/*</url-pattern>");
        assertThat(filterMappingIdx).isGreaterThan(0);
        int strutsMappingIdx = webXml.indexOf("<filter-name>struts2-execute</filter-name>");
        assertThat(filterMappingIdx).isLessThan(strutsMappingIdx);
        int mappingEnd = webXml.indexOf("</filter-mapping>", filterMappingIdx);
        String mappingBlock = webXml.substring(filterMappingIdx, mappingEnd);
        assertThat(mappingBlock)
                .contains("<dispatcher>REQUEST</dispatcher>")
                .contains("<dispatcher>ERROR</dispatcher>");
    }
}
