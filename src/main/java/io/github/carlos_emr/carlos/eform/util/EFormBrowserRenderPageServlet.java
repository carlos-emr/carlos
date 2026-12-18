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
 *
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
package io.github.carlos_emr.carlos.eform.util;

import java.io.IOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.util.Set;

import io.github.carlos_emr.carlos.commn.dao.EFormDataDao;
import io.github.carlos_emr.carlos.commn.model.EFormData;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.HtmlResponse;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import io.github.carlos_emr.carlos.web.eform.EformViewForPdfGenerationServlet;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.apache.logging.log4j.Logger;

/**
 * Clean-room Tier B loopback servlet serving composed saved eForm HTML to the headless-browser
 * PDF renderer ({@code /EFormViewForPdfGenerationServlet}).
 *
 * @since 2026-12-18
 */
public final class EFormBrowserRenderPageServlet extends HttpServlet {

    private static final long serialVersionUID = 1L;
    private static final Logger logger = MiscUtils.getLogger();

    static final String RENDER_TOKEN_PARAM = "renderToken";
    private static final Set<String> ALLOWED_LOOPBACK_ADDRS = Set.of("127.0.0.1", "0:0:0:0:0:0:0:1", "::1");

    private static final String NON_BROWSER_CSP =
            "default-src 'self'; script-src 'none'; object-src 'none'; base-uri 'none'; "
                    + "form-action 'none'; frame-ancestors 'none'; style-src 'self' 'unsafe-inline'; "
                    + "img-src 'self' data:";

    private static final String BROWSER_RENDER_CSP_PREFIX =
            "default-src 'self' data:; script-src 'self' 'unsafe-inline' 'unsafe-eval'; "
                    + "object-src 'none'; base-uri 'none'; form-action 'none'; frame-ancestors 'none'; "
                    + "style-src 'self' 'unsafe-inline'; img-src 'self' data: blob:; "
                    + "font-src 'self' data:; connect-src ";

    @Override
    public final void doGet(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {
        try {
            handleGet(request, response);
        } catch (IOException e) {
            logger.debug("eForm render page response I/O failed: {}",
                    RenderLogRedaction.redactUrls(String.valueOf(e.getMessage())));
        } catch (Exception e) {
            logger.error("eForm render page generation failed: type={} message={} stack={}",
                    e.getClass().getName(),
                    RenderLogRedaction.redactUrls(String.valueOf(e.getMessage())),
                    RenderLogRedaction.stackSummary(e));
            if (!response.isCommitted()) {
                response.sendError(
                        HttpServletResponse.SC_INTERNAL_SERVER_ERROR,
                        "An internal error occurred. Please try again or contact your system administrator.");
            }
        }
    }

    private void handleGet(HttpServletRequest request, HttpServletResponse response) throws IOException {
        if (!isStrictLoopback(request.getRemoteAddr())) {
            response.sendError(HttpServletResponse.SC_FORBIDDEN);
            return;
        }

        boolean browserRender = "true".equals(request.getParameter("browserRender"));
        if (browserRender) {
            request.setAttribute(EformViewForPdfGenerationServlet.SKIP_HTML_INJECTION_ATTRIBUTE, Boolean.TRUE);
        }

        Integer formDataId = parseFormDataId(request.getParameter("fdid"), response);
        if (formDataId == null) {
            return;
        }

        EFormRenderTokenService.RenderToken renderToken = null;
        EFormRenderTokenService.RenderGrant browserGrant = null;

        if (browserRender) {
            renderToken = EFormRenderTokenService.RenderToken.fromRequestValue(
                    request.getParameter(RENDER_TOKEN_PARAM));
            EFormRenderTokenService.RenderSession renderSession =
                    EFormRendererRequestAuthorization.exchangeBootstrap(request, renderToken);
            browserGrant = EFormRenderTokenService.getInstance().peek(renderToken);
            if (renderSession == null || browserGrant == null || browserGrant.fdid() != formDataId) {
                response.sendError(
                        HttpServletResponse.SC_FORBIDDEN,
                        "Saved eForm PDF rendering requires a valid render token");
                return;
            }
            EFormRendererRequestAuthorization.setRendererCookie(request, response, renderSession);
        } else {
            if (!authorizeSessionRequest(request, response, formDataId)) {
                return;
            }
        }

        applySecurityHeaders(response, browserRender, request);

        String contextPath = request.getContextPath() == null ? "" : request.getContextPath();
        String html = EFormRenderPdfHtmlComposer.buildPdfHtmlForFdid(formDataId, contextPath, renderToken);
        if (browserGrant != null) {
            EFormRendererRequestAuthorization.authorizeReferencedStaticResources(
                    browserGrant,
                    html,
                    contextPath,
                    getServletConfig() == null ? null : getServletContext());
        }

        HtmlResponse.of(HtmlResponse.DEFAULT_HTML_CONTENT_TYPE_WITH_CHARSET, html).writeTo(response);
    }

    private static boolean authorizeSessionRequest(
            HttpServletRequest request, HttpServletResponse response, int formDataId) throws IOException {
        LoggedInInfo loggedInInfo = authorizedEformReadRequest(request, formDataId);
        if (loggedInInfo == null) {
            response.sendError(
                    HttpServletResponse.SC_FORBIDDEN,
                    "Saved eForm PDF rendering requires an authenticated _eform session");
            return false;
        }
        String requestedProvider = request.getParameter("providerId");
        if (requestedProvider != null && !requestedProvider.isBlank()) {
            String sessionProvider = loggedInInfo.getLoggedInProviderNo();
            if (sessionProvider == null || !requestedProvider.trim().equals(sessionProvider)) {
                response.sendError(
                        HttpServletResponse.SC_FORBIDDEN,
                        "Renderer request requires a matching provider session");
                return false;
            }
        }
        return true;
    }

    private static LoggedInInfo authorizedEformReadRequest(HttpServletRequest request, int formDataId) {
        HttpSession session = request.getSession(false);
        if (session == null) {
            return null;
        }
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(session);
        if (loggedInInfo == null
                || loggedInInfo.getLoggedInProvider() == null
                || loggedInInfo.getLoggedInSecurity() == null) {
            return null;
        }
        EFormDataDao eFormDataDao = SpringUtils.getBean(EFormDataDao.class);
        EFormData eFormData = eFormDataDao == null ? null : eFormDataDao.find(formDataId);
        if (eFormData == null) {
            return null;
        }
        String demographicId = eFormData.getDemographicId() == null
                ? null
                : String.valueOf(eFormData.getDemographicId());
        SecurityInfoManager securityInfoManager = SpringUtils.getBean(SecurityInfoManager.class);
        if (securityInfoManager == null
                || !securityInfoManager.hasPrivilege(loggedInInfo, "_eform", SecurityInfoManager.READ, demographicId)) {
            return null;
        }
        return loggedInInfo;
    }

    private static void applySecurityHeaders(
            HttpServletResponse response, boolean browserRender, HttpServletRequest request) {
        response.setHeader("X-Content-Type-Options", "nosniff");
        response.setHeader("Cache-Control", "no-store");
        response.setHeader("Pragma", "no-cache");
        response.setHeader("Referrer-Policy", "no-referrer");
        response.setHeader("Content-Security-Policy", buildContentSecurityPolicy(browserRender, request));
    }

    static String buildContentSecurityPolicy(boolean browserRender) {
        return buildContentSecurityPolicy(browserRender, null);
    }

    static String buildContentSecurityPolicy(boolean browserRender, HttpServletRequest request) {
        if (!browserRender) {
            return NON_BROWSER_CSP;
        }
        return BROWSER_RENDER_CSP_PREFIX + resolveApCacheConnectSource(request);
    }

    private static String resolveApCacheConnectSource(HttpServletRequest request) {
        if (request == null || !EFormRendererRequestAuthorization.isLoopback(request.getServerName())) {
            return "'none'";
        }
        String contextPath = request.getContextPath() == null ? "" : request.getContextPath();
        try {
            URI endpoint = new URI(
                    request.getScheme(),
                    null,
                    request.getServerName(),
                    request.getServerPort(),
                    contextPath + "/EFormApCacheForPdfGenerationServlet",
                    null,
                    null);
            return endpoint.toASCIIString();
        } catch (URISyntaxException e) {
            return "'none'";
        }
    }

    private static Integer parseFormDataId(String id, HttpServletResponse response) throws IOException {
        if (id == null || id.isBlank()) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Missing required parameter: fdid");
            return null;
        }
        try {
            return Integer.valueOf(id.trim());
        } catch (NumberFormatException e) {
            response.sendError(
                    HttpServletResponse.SC_BAD_REQUEST,
                    "Invalid parameter: fdid must be a valid number");
            return null;
        }
    }

    static boolean isStrictLoopback(String remoteAddr) {
        return remoteAddr != null && ALLOWED_LOOPBACK_ADDRS.contains(remoteAddr);
    }
}
