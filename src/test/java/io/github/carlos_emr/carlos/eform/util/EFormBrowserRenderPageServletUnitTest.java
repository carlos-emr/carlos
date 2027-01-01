/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; version 3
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
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.eform.util;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.dao.EFormDao;
import io.github.carlos_emr.carlos.commn.dao.EFormDataDao;
import io.github.carlos_emr.carlos.commn.dao.EFormValueDao;
import io.github.carlos_emr.carlos.commn.model.EFormData;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.managers.NioFileManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Date;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;

/**
 * Unit tests for {@link EFormBrowserRenderPageController}.
 *
 * @since 2026-12-19
 */
@Tag("unit")
@Tag("eform")
@DisplayName("EFormBrowserRenderPageController Unit Tests")
class EFormBrowserRenderPageServletUnitTest extends CarlosUnitTestBase {

    private SecurityInfoManager securityInfoManager;
    private EFormDataDao eFormDataDao;
    private EFormValueDao eFormValueDao;
    private EFormBrowserRenderPageController controller;

    @BeforeEach
    void setUp() {
        securityInfoManager = createAndRegisterMock(SecurityInfoManager.class);
        EFormDao eFormDao = createAndRegisterMock(EFormDao.class);
        eFormDataDao = createAndRegisterMock(EFormDataDao.class);
        eFormValueDao = createAndRegisterMock(EFormValueDao.class);
        createAndRegisterMock(NioFileManager.class);
        controller = new EFormBrowserRenderPageController(eFormDataDao, securityInfoManager, eFormValueDao, eFormDao);
    }

    @Test
    void shouldAcceptIpLiteralLoopbackAndRejectHostnames_withoutDnsLookup() {
        assertThat(EFormRenderLoopbackSupport.isStrictLoopbackLiteral("127.0.0.1")).isTrue();
        assertThat(EFormRenderLoopbackSupport.isStrictLoopbackLiteral("::1")).isTrue();
        assertThat(EFormRenderLoopbackSupport.isStrictLoopbackLiteral("0:0:0:0:0:0:0:1")).isTrue();
        assertThat(EFormRenderLoopbackSupport.isStrictLoopbackLiteral("::ffff:127.0.0.1")).isTrue();
        assertThat(EFormRenderLoopbackSupport.isStrictLoopbackLiteral("localhost")).isFalse();
        assertThat(EFormRenderLoopbackSupport.isStrictLoopbackLiteral("192.0.2.1")).isFalse();
        assertThat(EFormRenderLoopbackSupport.isStrictLoopbackLiteral("")).isFalse();
        assertThat(EFormRenderLoopbackSupport.isStrictLoopbackLiteral(null)).isFalse();
    }

    @Test
    void shouldValidateFdidBeforeRedeemingBootstrapToken_whenFdidIsMalformed() throws Exception {
        EFormRenderTokenService tokenService = EFormRenderTokenService.getInstance();
        try (EFormRenderTokenService.RenderLease lease = tokenService.lease(55, "999998")) {
            MockHttpServletRequest badReq = new MockHttpServletRequest("GET", "/EFormViewForPdfGenerationServlet");
            badReq.setRemoteAddr("127.0.0.1");
            badReq.setParameter("browserRender", "true");
            badReq.setParameter("fdid", "invalid");
            badReq.setParameter(EFormRenderLoopbackSupport.RENDER_TOKEN_PARAM, lease.token().queryValue());
            MockHttpServletResponse badResp = new MockHttpServletResponse();

            controller.renderPage(badReq, badResp);

            assertThat(badResp.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
            assertThat(badReq.getAttribute(EFormRendererRequestAuthorization.SKIP_HTML_INJECTION_ATTRIBUTE))
                    .isEqualTo(Boolean.TRUE);
            // Bootstrap token must still be unredeemed so a valid subsequent call succeeds.
            assertThat(tokenService.exchange(lease.token(), null)).isNotNull();
        }
    }

    @Test
    void shouldRejectForwardedBrowserRenderRequest_beforeValidatingFdid() throws Exception {
        MockHttpServletRequest forwardedReq = new MockHttpServletRequest("GET", "/EFormViewForPdfGenerationServlet");
        forwardedReq.setRemoteAddr("127.0.0.1");
        forwardedReq.addHeader("X-Forwarded-For", "203.0.113.10");
        forwardedReq.setParameter("browserRender", "true");
        forwardedReq.setParameter("fdid", "invalid");
        MockHttpServletResponse forwardedResp = new MockHttpServletResponse();

        controller.renderPage(forwardedReq, forwardedResp);

        assertThat(forwardedResp.getStatus()).isEqualTo(HttpServletResponse.SC_FORBIDDEN);

        MockHttpServletRequest nonLoopbackReq = new MockHttpServletRequest("GET", "/EFormViewForPdfGenerationServlet");
        nonLoopbackReq.setRemoteAddr("203.0.113.10");
        nonLoopbackReq.setParameter("browserRender", "true");
        nonLoopbackReq.setParameter("fdid", "invalid");
        MockHttpServletResponse nonLoopbackResp = new MockHttpServletResponse();

        controller.renderPage(nonLoopbackReq, nonLoopbackResp);

        assertThat(nonLoopbackResp.getStatus()).isEqualTo(HttpServletResponse.SC_FORBIDDEN);
    }

    @Test
    void shouldRenderHtmlWithStrictBrowserCspAndCookie_whenBrowserRenderTokenValid() throws Exception {
        EFormData data = savedEForm(501, 1001, "999998", null,
                "<html><head><title>Test</title></head><body><p>Hello</p></body></html>");
        when(eFormDataDao.find(Integer.valueOf(501))).thenReturn(data);
        when(eFormValueDao.findByFormDataId(501)).thenReturn(List.of());

        EFormRenderTokenService tokenService = EFormRenderTokenService.getInstance();
        try (EFormRenderTokenService.RenderLease lease = tokenService.lease(501, "999998")) {
            MockHttpServletRequest request = new MockHttpServletRequest("GET", "/carlos/EFormViewForPdfGenerationServlet");
            request.setContextPath("/carlos");
            request.setRemoteAddr("::ffff:127.0.0.1");
            request.setScheme("http");
            request.setLocalAddr("::ffff:127.0.0.1");
            request.setLocalPort(8080);
            request.setServerName("localhost");
            request.setServerPort(8080);
            request.setParameter("browserRender", "true");
            request.setParameter("fdid", "501");
            request.setParameter(EFormRenderLoopbackSupport.RENDER_TOKEN_PARAM, lease.token().queryValue());
            MockHttpServletResponse response = new MockHttpServletResponse();

            controller.renderPage(request, response);

            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
            assertThat(response.getHeader("Set-Cookie")).contains(EFormRendererRequestAuthorization.COOKIE_NAME + "=");
            assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
            assertThat(response.getHeader("Pragma")).isEqualTo("no-cache");
            assertThat(response.getHeader("Referrer-Policy")).isEqualTo("no-referrer");
            assertThat(response.getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
            assertThat(response.getHeader("Content-Security-Policy"))
                    .contains("child-src 'none'")
                    .contains("worker-src 'none'")
                    .contains("connect-src http://localhost:8080/carlos/EFormApCacheForPdfGenerationServlet");
            // A form may frame a page of the eForm image folder, and nothing else on this server.
            assertThat(response.getHeader("Content-Security-Policy").split("; "))
                    .filteredOn(directive -> directive.startsWith("frame-src "))
                    .containsExactly("frame-src http://localhost:8080/carlos/EFormImageViewForPdfGenerationServlet");
            assertThat(response.getContentAsString())
                    .contains("window.__carlosEformPdfRender=true;")
                    .contains("/carlos/eform/eform-runtime-compat.js");
        }
    }

    @Test
    void shouldBracketIpv6LoopbackAndFailClosedOnNonLoopbackHost_inBrowserConnectSrc() {
        MockHttpServletRequest localhostReq = new MockHttpServletRequest("GET", "/carlos/EFormViewForPdfGenerationServlet");
        localhostReq.setScheme("http");
        localhostReq.setServerName("LOCALHOST");
        localhostReq.setServerPort(8080);
        assertThat(EFormBrowserRenderPageController.buildLoopbackConnectSource(localhostReq, "/carlos"))
                .isEqualTo("http://localhost:8080/carlos/EFormApCacheForPdfGenerationServlet");

        MockHttpServletRequest ipv6Server = new MockHttpServletRequest("GET", "/EFormViewForPdfGenerationServlet");
        ipv6Server.setScheme("http");
        ipv6Server.setServerName("[::1]");
        ipv6Server.setServerPort(8443);
        assertThat(EFormBrowserRenderPageController.buildLoopbackConnectSource(ipv6Server, ""))
                .isEqualTo("http://[::1]:8443/EFormApCacheForPdfGenerationServlet");

        MockHttpServletRequest ipv6Fallback = new MockHttpServletRequest("GET", "/EFormViewForPdfGenerationServlet");
        ipv6Fallback.setScheme("http");
        ipv6Fallback.setServerName("");
        ipv6Fallback.setServerPort(0);
        ipv6Fallback.setLocalAddr("0:0:0:0:0:0:0:1");
        ipv6Fallback.setLocalPort(8443);
        ipv6Fallback.setContextPath("");

        assertThat(EFormBrowserRenderPageController.buildLoopbackConnectSource(ipv6Fallback, ""))
                .isEqualTo("http://[::1]:8443/EFormApCacheForPdfGenerationServlet");

        MockHttpServletRequest nonLoopbackServer = new MockHttpServletRequest("GET", "/EFormViewForPdfGenerationServlet");
        nonLoopbackServer.setScheme("http");
        nonLoopbackServer.setServerName("evil.example");
        nonLoopbackServer.setServerPort(8080);
        nonLoopbackServer.setLocalAddr("127.0.0.1");
        nonLoopbackServer.setLocalPort(8080);
        assertThat(EFormBrowserRenderPageController.buildLoopbackConnectSource(nonLoopbackServer, "/carlos"))
                .isEqualTo("'none'");

        MockHttpServletRequest nonLoopbackLocal = new MockHttpServletRequest("GET", "/EFormViewForPdfGenerationServlet");
        nonLoopbackLocal.setScheme("http");
        nonLoopbackLocal.setServerName("");
        nonLoopbackLocal.setServerPort(0);
        nonLoopbackLocal.setLocalAddr("192.0.2.5");
        nonLoopbackLocal.setLocalPort(8080);

        assertThat(EFormBrowserRenderPageController.buildLoopbackConnectSource(nonLoopbackLocal, ""))
                .isEqualTo("'none'");
    }

    @Test
    void shouldAllowNoFrame_whenRequestHasNoLoopbackAddress() throws Exception {
        EFormData data = savedEForm(502, 1001, "999998", null, "<html><body><p>Hello</p></body></html>");
        when(eFormDataDao.find(Integer.valueOf(502))).thenReturn(data);
        when(eFormValueDao.findByFormDataId(502)).thenReturn(List.of());
        try (EFormRenderTokenService.RenderLease lease =
                EFormRenderTokenService.getInstance().lease(502, "999998")) {
            MockHttpServletRequest request = new MockHttpServletRequest("GET", "/carlos/EFormViewForPdfGenerationServlet");
            request.setContextPath("/carlos");
            request.setRemoteAddr("127.0.0.1");
            request.setServerName("clinic.example.invalid");
            request.setParameter("browserRender", "true");
            request.setParameter("fdid", "502");
            request.setParameter(EFormRenderLoopbackSupport.RENDER_TOKEN_PARAM, lease.token().queryValue());
            MockHttpServletResponse response = new MockHttpServletResponse();

            controller.renderPage(request, response);

            assertThat(response.getHeader("Content-Security-Policy").split("; "))
                    .contains("frame-src 'none'", "connect-src 'none'");
        }
    }

    @Test
    void shouldEnforceSessionRolePatientProviderAndAntiProxyGates_inSessionMode() throws Exception {
        EFormData data = savedEForm(601, 2002, "999998", "nurse",
                "<html><body><p>Session Render</p></body></html>");
        when(eFormDataDao.find(Integer.valueOf(601))).thenReturn(data);
        when(eFormValueDao.findByFormDataId(601)).thenReturn(List.of());
        when(securityInfoManager.isAllowedAccessToPatientRecord(any(LoggedInInfo.class), eq(2002))).thenReturn(true);
        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_eform"), eq(SecurityInfoManager.READ), eq("2002")))
                .thenReturn(true);
        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_eform.nurse"), eq(SecurityInfoManager.READ), isNull()))
                .thenReturn(true);

        // Forwarded header rejected with 403
        MockHttpServletRequest forwarded = authenticatedSessionRequest("999998");
        forwarded.addHeader("X-Forwarded-For", "198.51.100.1");
        forwarded.setParameter("fdid", "601");
        MockHttpServletResponse forwardedResp = new MockHttpServletResponse();
        controller.renderPage(forwarded, forwardedResp);
        assertThat(forwardedResp.getStatus()).isEqualTo(HttpServletResponse.SC_FORBIDDEN);

        // Mismatched providerId rejected with 403
        MockHttpServletRequest wrongProv = authenticatedSessionRequest("999998");
        wrongProv.setParameter("fdid", "601");
        wrongProv.setParameter("providerId", "111111");
        MockHttpServletResponse wrongProvResp = new MockHttpServletResponse();
        controller.renderPage(wrongProv, wrongProvResp);
        assertThat(wrongProvResp.getStatus()).isEqualTo(HttpServletResponse.SC_FORBIDDEN);

        // Authorized session succeeds with script-src 'none' CSP
        MockHttpServletRequest valid = authenticatedSessionRequest("999998");
        valid.setParameter("fdid", "601");
        valid.setParameter("providerId", "999998");
        MockHttpServletResponse validResp = new MockHttpServletResponse();
        controller.renderPage(valid, validResp);
        assertThat(validResp.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
        assertThat(validResp.getHeader("Content-Security-Policy"))
                .contains("script-src 'none'")
                .contains("frame-src 'none'")
                .contains("child-src 'none'")
                .contains("worker-src 'none'");
    }

    @Test
    void shouldRejectMismatchedGrantFdid_inBrowserRenderMode() throws Exception {
        EFormRenderTokenService tokenService = EFormRenderTokenService.getInstance();
        try (EFormRenderTokenService.RenderLease lease = tokenService.lease(700, "999998")) {
            MockHttpServletRequest request = new MockHttpServletRequest("GET", "/EFormViewForPdfGenerationServlet");
            request.setRemoteAddr("127.0.0.1");
            request.setParameter("browserRender", "true");
            request.setParameter("fdid", "701");
            request.setParameter(EFormRenderLoopbackSupport.RENDER_TOKEN_PARAM, lease.token().queryValue());
            MockHttpServletResponse response = new MockHttpServletResponse();

            controller.renderPage(request, response);

            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_FORBIDDEN);
        }
    }

    private static EFormData savedEForm(
            int fdid, int demographicId, String providerNo, String roleType, String html) {
        EFormData data = new EFormData();
        data.setFormId(10);
        data.setDemographicId(demographicId);
        data.setProviderNo(providerNo);
        data.setFormName("FAKE Test Form");
        data.setSubject("FAKE Subject");
        data.setFormDate(new Date());
        data.setFormData(html);
        data.setRoleType(roleType);
        return data;
    }

    private static MockHttpServletRequest authenticatedSessionRequest(String providerNo) {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/EFormViewForPdfGenerationServlet");
        request.setRemoteAddr("127.0.0.1");
        request.setContextPath("");
        MockHttpSession session = new MockHttpSession();
        LoggedInInfo info = new LoggedInInfo();
        Provider provider = mock(Provider.class);
        when(provider.getProviderNo()).thenReturn(providerNo);
        info.setLoggedInProvider(provider);
        info.setLoggedInSecurity(mock(Security.class));
        session.setAttribute(LoggedInInfo.class.getName() + ".LOGGED_IN_INFO_KEY", info);
        request.setSession(session);
        return request;
    }
}
