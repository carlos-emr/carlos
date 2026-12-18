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

import jakarta.servlet.ServletContext;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import io.github.carlos_emr.carlos.commn.dao.EFormDataDao;
import io.github.carlos_emr.carlos.commn.model.EFormData;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.HtmlResponse;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import io.github.carlos_emr.carlos.web.eform.EformViewForPdfGenerationServlet;

import org.apache.logging.log4j.Logger;

/**
 * Loopback servlet mapped to {@code /EFormViewForPdfGenerationServlet} serving composed eForm HTML
 * to the headless browser PDF renderer ({@link EFormBrowserPdfService}) or an authorized loopback
 * clinician session.
 *
 * @since 2026-12-18
 */
public final class EFormBrowserRenderPageServlet extends HttpServlet {

    private static final long serialVersionUID = 1L;
    static final String RENDER_TOKEN_PARAM = "renderToken";

    private static final Logger logger = MiscUtils.getLogger();
    private static final String STATIC_RENDER_CSP =
            "default-src 'self'; script-src 'none'; object-src 'none'; base-uri 'none'; "
                    + "form-action 'none'; frame-ancestors 'none'; frame-src 'none'; child-src 'none'; "
                    + "worker-src 'none'; style-src 'self' 'unsafe-inline'; img-src 'self' data:";
    private static final String BROWSER_RENDER_CSP_PREFIX =
            "default-src 'self' data:; script-src 'self' 'unsafe-inline' 'unsafe-eval'; "
                    + "object-src 'none'; base-uri 'none'; form-action 'none'; frame-ancestors 'none'; "
                    + "frame-src 'none'; child-src 'none'; worker-src 'none'; "
                    + "style-src 'self' 'unsafe-inline'; img-src 'self' data: blob:; font-src 'self' data:; "
                    + "connect-src ";

    public EFormBrowserRenderPageServlet() {
    }

    @Override
    public final void doGet(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {
        try {
            // 1. Loopback enforcement (IP literal only, zero DNS)
            if (!LoopbackRequestGuard.isLoopbackIpLiteral(request.getRemoteAddr())) {
                response.sendError(HttpServletResponse.SC_FORBIDDEN, "Loopback access required");
                return;
            }

            // 2. Browser-render flag & downstream HTML-injection bypass
            boolean browserRender = "true".equals(request.getParameter("browserRender"));
            if (browserRender) {
                request.setAttribute(EformViewForPdfGenerationServlet.SKIP_HTML_INJECTION_ATTRIBUTE, Boolean.TRUE);
            }

            // 3. Validate fdid strictly BEFORE redeeming any single-use bootstrap token
            String rawFdid = request.getParameter("fdid");
            if (rawFdid == null || rawFdid.trim().isEmpty()) {
                response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Missing required parameter: fdid");
                return;
            }
            int formDataId;
            try {
                formDataId = Integer.parseInt(rawFdid.trim());
            } catch (NumberFormatException _) {
                response.sendError(HttpServletResponse.SC_BAD_REQUEST,
                        "Invalid parameter: fdid must be a valid number");
                return;
            }

            // 4. Authorization
            EFormRenderTokenService.RenderToken renderToken = null;
            EFormRenderTokenService.RenderGrant browserGrant = null;
            if (browserRender) {
                renderToken = EFormRenderTokenService.RenderToken.fromRequestValue(
                        request.getParameter(RENDER_TOKEN_PARAM));
                EFormRenderTokenService.RenderSession renderSession =
                        EFormRendererRequestAuthorization.exchangeBootstrap(request, renderToken);
                browserGrant = EFormRenderTokenService.getInstance().peek(renderToken);
                if (renderSession == null || browserGrant == null || browserGrant.fdid() != formDataId) {
                    response.sendError(HttpServletResponse.SC_FORBIDDEN,
                            "Saved eForm PDF rendering requires a valid render token");
                    return;
                }
                EFormRendererRequestAuthorization.setRendererCookie(request, response, renderSession);
            } else {
                if (!authorizeSessionRequest(request, response, formDataId)) {
                    return;
                }
            }

            // 5. Security & CSP headers
            String effectiveContextPath = LoopbackRequestGuard.normalizeEffectiveContextPath(request.getContextPath());
            response.setHeader("X-Content-Type-Options", "nosniff");
            response.setHeader("Cache-Control", "no-store");
            response.setHeader("Pragma", "no-cache");
            response.setHeader("Referrer-Policy", "no-referrer");
            response.setHeader("Content-Security-Policy",
                    browserRender ? buildBrowserRenderCsp(request, effectiveContextPath) : STATIC_RENDER_CSP);

            // 6. Compose HTML & authorize static webapp resources
            String html = EFormRenderPdfHtmlComposer.compose(formDataId, request.getContextPath(), renderToken);
            if (browserGrant != null) {
                ServletContext servletContext = getServletConfig() == null ? null : getServletContext();
                EFormRendererRequestAuthorization.authorizeReferencedStaticResources(
                        browserGrant, html, effectiveContextPath, servletContext);
            }

            HtmlResponse.of(HtmlResponse.DEFAULT_HTML_CONTENT_TYPE_WITH_CHARSET, html).writeTo(response);
        } catch (IOException e) {
            logger.debug("Client disconnect while streaming eForm render page: {}",
                    RenderLogRedaction.redactUrls(String.valueOf(e.getMessage())));
        } catch (Exception e) {
            logger.error("Unexpected failure rendering eForm PDF page ({}): {}",
                    e.getClass().getName(), RenderLogRedaction.stackSummary(e));
            LoopbackRequestGuard.sendErrorQuietly(
                    response,
                    HttpServletResponse.SC_INTERNAL_SERVER_ERROR,
                    "An internal error occurred. Please try again or contact your system administrator.");
        }
    }

    private boolean authorizeSessionRequest(
            HttpServletRequest request, HttpServletResponse response, int formDataId) throws IOException {
        if (EFormRendererRequestAuthorization.wasForwarded(request)) {
            response.sendError(HttpServletResponse.SC_FORBIDDEN,
                    "Saved eForm PDF rendering requires an authenticated _eform session");
            return false;
        }
        HttpSession session = request.getSession(false);
        if (session == null) {
            response.sendError(HttpServletResponse.SC_FORBIDDEN,
                    "Saved eForm PDF rendering requires an authenticated _eform session");
            return false;
        }
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(session);
        if (loggedInInfo == null
                || loggedInInfo.getLoggedInProvider() == null
                || loggedInInfo.getLoggedInSecurity() == null) {
            response.sendError(HttpServletResponse.SC_FORBIDDEN,
                    "Saved eForm PDF rendering requires an authenticated _eform session");
            return false;
        }

        EFormDataDao eFormDataDao = SpringUtils.getBean(EFormDataDao.class);
        EFormData eFormData = eFormDataDao.find(formDataId);
        if (eFormData == null) {
            response.sendError(HttpServletResponse.SC_FORBIDDEN,
                    "Saved eForm PDF rendering requires an authenticated _eform session");
            return false;
        }

        SecurityInfoManager securityInfoManager = SpringUtils.getBean(SecurityInfoManager.class);
        Integer demographicId = eFormData.getDemographicId();
        if (demographicId != null
                && !securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, demographicId)) {
            response.sendError(HttpServletResponse.SC_FORBIDDEN,
                    "Saved eForm PDF rendering requires an authenticated _eform session");
            return false;
        }

        String demoIdStr = demographicId != null ? String.valueOf(demographicId) : null;
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_eform", SecurityInfoManager.READ, demoIdStr)) {
            response.sendError(HttpServletResponse.SC_FORBIDDEN,
                    "Saved eForm PDF rendering requires an authenticated _eform session");
            return false;
        }

        String roleType = eFormData.getRoleType();
        if (roleType != null && !roleType.isBlank() && !"null".equals(roleType)
                && !securityInfoManager.hasPrivilege(
                        loggedInInfo, "_eform." + roleType, SecurityInfoManager.READ, null)) {
            response.sendError(HttpServletResponse.SC_FORBIDDEN,
                    "Saved eForm PDF rendering requires an authenticated _eform session");
            return false;
        }

        String providerIdParam = request.getParameter("providerId");
        if (providerIdParam != null && !providerIdParam.isBlank()) {
            String sessionProviderNo = loggedInInfo.getLoggedInProviderNo();
            if (sessionProviderNo == null || !providerIdParam.trim().equals(sessionProviderNo)) {
                response.sendError(HttpServletResponse.SC_FORBIDDEN,
                        "Renderer request requires a matching provider session");
                return false;
            }
        }
        return true;
    }

    static String buildBrowserRenderCsp(HttpServletRequest request, String effectiveContextPath) {
        return BROWSER_RENDER_CSP_PREFIX + resolveConnectSource(request, effectiveContextPath);
    }

    static String resolveConnectSource(HttpServletRequest request, String effectiveContextPath) {
        if (request == null) {
            return "'none'";
        }
        String scheme = request.getScheme();
        if (!"http".equals(scheme) && !"https".equals(scheme)) {
            return "'none'";
        }
        String loopbackHost = LoopbackRequestGuard.formatLoopbackOriginHost(request.getLocalAddr());
        int localPort = request.getLocalPort();
        if (loopbackHost == null || localPort <= 0 || localPort > 65535) {
            return "'none'";
        }
        String path = (effectiveContextPath == null ? "" : effectiveContextPath)
                + "/EFormApCacheForPdfGenerationServlet";
        try {
            URI uri = new URI(scheme + "://" + loopbackHost + ":" + localPort + path);
            return uri.toASCIIString();
        } catch (URISyntaxException _) {
            return "'none'";
        }
    }
}
