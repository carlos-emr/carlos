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
package io.github.carlos_emr.carlos.web.eform;

import jakarta.servlet.RequestDispatcher;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

@DisplayName("EformViewForPdfGenerationServlet unit tests")
@Tag("unit")
@Tag("fast")
@Tag("eform")
class EformViewForPdfGenerationServletUnitTest {

    @Test
    @DisplayName("should allow local renderer requests when the existing authenticated session matches providerId")
    void shouldForwardToShowData_whenAuthenticatedLoopbackSessionMatchesProvider() throws Exception {
        RequestDispatcher dispatcher = mock(RequestDispatcher.class);
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/carlos/eformViewForPdfGenerationServlet") {
            @Override
            public RequestDispatcher getRequestDispatcher(String path) {
                assertThat(path).isEqualTo("/eform/efmshowform_data");
                return dispatcher;
            }
        };
        request.setRemoteAddr("127.0.0.1");
        request.setParameter("providerId", " 999998 ");
        request.setParameter("fdid", "250");
        installLoggedInInfo(request, "999998");
        MockHttpServletResponse response = new MockHttpServletResponse();

        new EformViewForPdfGenerationServlet().doGet(request, response);

        verify(dispatcher).forward(argThat(forwardedRequest -> {
            jakarta.servlet.http.HttpServletRequest forwarded = (jakarta.servlet.http.HttpServletRequest) forwardedRequest;
            return "999998".equals(forwarded.getParameter("providerId"))
                    && java.util.Arrays.equals(new String[] {"999998"}, forwarded.getParameterValues("providerId"))
                    && java.util.Arrays.equals(new String[] {"999998"}, forwarded.getParameterMap().get("providerId"));
        }), eq(response));
        assertThat(response.getStatus()).isEqualTo(200);
        // The gate servlet sets the anti-MIME-sniffing header on the success path; lock it in.
        assertThat(response.getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
        // The forwarded efmshowform_data view owns the CSP; the gate servlet must not set one.
        assertThat(response.getHeader("Content-Security-Policy")).isNull();
    }

    @Test
    @DisplayName("should reject renderer requests without an authenticated session")
    void shouldRejectRendererRequest_whenNoAuthenticatedSessionExists() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/carlos/eformViewForPdfGenerationServlet");
        request.setRemoteAddr("127.0.0.1");
        request.setParameter("providerId", "999998");
        MockHttpServletResponse response = new MockHttpServletResponse();

        new EformViewForPdfGenerationServlet().doGet(request, response);

        assertThat(response.getStatus()).isEqualTo(403);
        // Rejected renderer probes must not create a new HTTP session.
        assertThat(request.getSession(false)).isNull();
    }

    @Test
    @DisplayName("should reject renderer requests when providerId does not match the authenticated session")
    void shouldRejectRendererRequest_whenProviderDoesNotMatchSession() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/carlos/eformViewForPdfGenerationServlet");
        request.setRemoteAddr("127.0.0.1");
        request.setParameter("providerId", "999998");
        installLoggedInInfo(request, "111111");
        MockHttpServletResponse response = new MockHttpServletResponse();

        new EformViewForPdfGenerationServlet().doGet(request, response);

        assertThat(response.getStatus()).isEqualTo(403);
    }

    @Test
    @DisplayName("should answer bad request when the providerId parameter is missing")
    void shouldSendBadRequest_whenProviderIdMissing() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/carlos/eformViewForPdfGenerationServlet");
        request.setRemoteAddr("127.0.0.1");
        MockHttpServletResponse response = new MockHttpServletResponse();

        new EformViewForPdfGenerationServlet().doGet(request, response);

        assertThat(response.getStatus()).isEqualTo(400);
        // A rejected request must not allocate a session.
        assertThat(request.getSession(false)).isNull();
    }

    @Test
    @DisplayName("should reject renderer requests from non-local addresses")
    void shouldRejectRendererRequest_fromNonLocalAddress() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/carlos/eformViewForPdfGenerationServlet");
        request.setRemoteAddr("192.168.1.20");
        request.setParameter("providerId", "999998");
        MockHttpServletResponse response = new MockHttpServletResponse();

        new EformViewForPdfGenerationServlet().doGet(request, response);

        assertThat(response.getStatus()).isEqualTo(403);
        // The loopback gate is checked before anything else, so no session is created.
        assertThat(request.getSession(false)).isNull();
    }

    @org.junit.jupiter.params.ParameterizedTest(name = "forwarded via {0}")
    @org.junit.jupiter.params.provider.ValueSource(strings = {
        "X-Forwarded-For", "Forwarded", "X-Real-IP", "X-Forwarded-Host", "X-Forwarded-Proto"})
    @DisplayName("should reject a loopback renderer request that arrived through a proxy")
    void shouldRejectRendererRequest_whenRequestWasForwarded(String header) throws Exception {
        // F-16: behind a same-host proxy every remote request has a loopback TCP peer, so the
        // address check alone cannot tell the renderer from a remote browser. The renderer talks
        // to Tomcat directly and never sends forwarding headers.
        RequestDispatcher dispatcher = mock(RequestDispatcher.class);
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/carlos/eformViewForPdfGenerationServlet") {
            @Override
            public RequestDispatcher getRequestDispatcher(String path) {
                return dispatcher;
            }
        };
        request.setRemoteAddr("127.0.0.1");
        request.addHeader(header, "203.0.113.7");
        request.setParameter("providerId", "999998");
        installLoggedInInfo(request, "999998");
        MockHttpServletResponse response = new MockHttpServletResponse();

        new EformViewForPdfGenerationServlet().doGet(request, response);

        assertThat(response.getStatus()).isEqualTo(403);
        org.mockito.Mockito.verifyNoInteractions(dispatcher);
    }

    private static void installLoggedInInfo(MockHttpServletRequest request, String providerNo) {
        Provider provider = new Provider();
        provider.setProviderNo(providerNo);
        Security security = new Security();
        security.setProviderNo(providerNo);
        LoggedInInfo loggedInInfo = new LoggedInInfo();
        loggedInInfo.setSession(request.getSession(true));
        loggedInInfo.setLoggedInProvider(provider);
        loggedInInfo.setLoggedInSecurity(security);
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), loggedInInfo);
    }
}
