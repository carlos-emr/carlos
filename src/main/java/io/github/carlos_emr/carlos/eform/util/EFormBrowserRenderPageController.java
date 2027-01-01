/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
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

import io.github.carlos_emr.carlos.app.mvc.BarePage;
import io.github.carlos_emr.carlos.app.mvc.NoHead;
import io.github.carlos_emr.carlos.app.mvc.access.PublicPage;
import io.github.carlos_emr.carlos.commn.dao.EFormDao;
import io.github.carlos_emr.carlos.commn.dao.EFormDataDao;
import io.github.carlos_emr.carlos.commn.dao.EFormValueDao;
import io.github.carlos_emr.carlos.commn.model.EFormData;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.HtmlResponse;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.net.URI;
import java.net.URISyntaxException;
import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * Loopback render-page controller mapped to {@code /EFormViewForPdfGenerationServlet}.
 *
 * <p>Serves composed eForm HTML to the headless browser PDF renderer under a single-use bootstrap
 * render token ({@code browserRender=true}) or to an authenticated, non-forwarded loopback
 * session holding {@code _eform} read and patient/role privileges.</p>
 *
 * @since 2026-12-19
 */
@Controller
public final class EFormBrowserRenderPageController {

    private static final Logger logger = MiscUtils.getLogger();

    private static final String APCACHE_SERVLET_PATH = "/EFormApCacheForPdfGenerationServlet";

    private static final String SESSION_CSP =
            "default-src 'self'; script-src 'none'; object-src 'none'; base-uri 'none'; "
            + "form-action 'none'; frame-ancestors 'none'; frame-src 'none'; child-src 'none'; "
            + "worker-src 'none'; style-src 'self' 'unsafe-inline'; img-src 'self' data:";

    private static final String BROWSER_RENDER_CSP_PREFIX =
            "default-src 'self' data:; script-src 'self' 'unsafe-inline' 'unsafe-eval'; "
            + "object-src 'none'; base-uri 'none'; form-action 'none'; frame-ancestors 'none'; "
            + "child-src 'none'; worker-src 'none'; "
            + "style-src 'self' 'unsafe-inline'; img-src 'self' data: blob:; "
            + "font-src 'self' data:; connect-src ";

    private final EFormDataDao eFormDataDao;
    private final SecurityInfoManager securityInfoManager;
    private final EFormValueDao eFormValueDao;
    private final EFormDao eFormDao;

    /**
     * Constructs a new {@link EFormBrowserRenderPageController}.
     *
     * @param eFormDataDao EFormDataDao used to load stored eForm metadata for session authorization
     * @param securityInfoManager SecurityInfoManager used to verify patient, {@code _eform}, and role privileges
     * @param eFormValueDao EFormValueDao used to load stored field values during PDF HTML composition
     * @param eFormDao EFormDao used to load the blank eForm template during PDF HTML composition
     */
    public EFormBrowserRenderPageController(
            EFormDataDao eFormDataDao, SecurityInfoManager securityInfoManager,
            EFormValueDao eFormValueDao, EFormDao eFormDao) {
        this.eFormDataDao = eFormDataDao;
        this.securityInfoManager = securityInfoManager;
        this.eFormValueDao = eFormValueDao;
        this.eFormDao = eFormDao;
    }

    /**
     * Handles {@code GET} requests for loopback eForm PDF rendering.
     *
     * @param request HttpServletRequest incoming HTTP request
     * @param response HttpServletResponse outgoing HTTP response
     */
    @BarePage
    @GetMapping("/EFormViewForPdfGenerationServlet")
    @PublicPage
    @NoHead
    public void renderPage(HttpServletRequest request, HttpServletResponse response) {
        if (!EFormRenderLoopbackSupport.isStrictLoopbackLiteral(request.getRemoteAddr())
                || EFormRendererRequestAuthorization.wasForwarded(request)) {
            EFormRenderLoopbackSupport.sendErrorQuietly(
                    response, HttpServletResponse.SC_FORBIDDEN, "Access denied");
            return;
        }

        boolean browserRender = "true".equals(request.getParameter("browserRender"));
        if (browserRender) {
            request.setAttribute(
                    EFormRendererRequestAuthorization.SKIP_HTML_INJECTION_ATTRIBUTE, Boolean.TRUE);
        }

        Integer formDataId = parseFormDataId(request.getParameter("fdid"));
        if (formDataId == null) {
            EFormRenderLoopbackSupport.sendErrorQuietly(
                    response, HttpServletResponse.SC_BAD_REQUEST, "Invalid form data id");
            return;
        }

        EFormRenderTokenService.RenderToken renderToken = null;
        EFormRenderTokenService.RenderGrant renderGrant = null;

        if (browserRender) {
            renderToken = EFormRenderTokenService.RenderToken.fromRequestValue(
                    request.getParameter(EFormRenderLoopbackSupport.RENDER_TOKEN_PARAM));
            renderGrant = EFormRenderTokenService.getInstance().peek(renderToken);
            if (renderGrant == null || renderGrant.fdid() != formDataId) {
                EFormRenderLoopbackSupport.sendErrorQuietly(
                        response, HttpServletResponse.SC_FORBIDDEN, "Access denied");
                return;
            }
            EFormRenderTokenService.RenderSession renderSession =
                    EFormRendererRequestAuthorization.exchangeBootstrap(request, renderToken);
            if (renderSession == null) {
                EFormRenderLoopbackSupport.sendErrorQuietly(
                        response, HttpServletResponse.SC_FORBIDDEN, "Access denied");
                return;
            }
            EFormRendererRequestAuthorization.setRendererCookie(request, response, renderSession);
        } else {
            if (!authorizeSessionRequest(request, formDataId)) {
                EFormRenderLoopbackSupport.sendErrorQuietly(
                        response, HttpServletResponse.SC_FORBIDDEN, "Access denied");
                return;
            }
        }

        try {
            String effectiveContextPath =
                    EFormRenderLoopbackSupport.resolveEffectiveContextPath(request.getContextPath());
            String html = EFormPdfHtmlPipeline.compose(
                    formDataId, request.getContextPath(), renderToken, eFormValueDao, eFormDao);

            if (renderGrant != null) {
                EFormRendererRequestAuthorization.authorizeReferencedStaticResources(
                        renderGrant, html, effectiveContextPath, request.getServletContext());
            }

            applySecurityHeaders(request, response, browserRender, effectiveContextPath);
            HtmlResponse.of(HtmlResponse.DEFAULT_HTML_CONTENT_TYPE_WITH_CHARSET, html)
                    .writeTo(response);
        } catch (IOException e) {
            logger.debug("eForm browser render response I/O failed: {}",
                    RenderLogRedaction.redactUrls(String.valueOf(e.getMessage())));
        } catch (Exception e) {
            logger.error("eForm browser render failed: type={} stack={}",
                    e.getClass().getName(), RenderLogRedaction.stackSummary(e));
            EFormRenderLoopbackSupport.sendErrorQuietly(
                    response, HttpServletResponse.SC_INTERNAL_SERVER_ERROR, "Unable to render eForm");
        }
    }

    private static Integer parseFormDataId(String rawFdid) {
        if (rawFdid == null || rawFdid.isBlank()) {
            return null;
        }
        try {
            return Integer.parseInt(rawFdid.trim());
        } catch (NumberFormatException _) {
            return null;
        }
    }

    private boolean authorizeSessionRequest(HttpServletRequest request, Integer formDataId) {
        if (EFormRendererRequestAuthorization.wasForwarded(request)) {
            return false;
        }
        LoggedInInfo loggedInInfo = EFormRenderLoopbackSupport.readAuthenticatedSession(request);
        if (loggedInInfo == null) {
            return false;
        }
        EFormData eFormData = eFormDataDao.find(formDataId);
        if (eFormData == null) {
            return false;
        }

        Integer demographicId = eFormData.getDemographicId();
        if (demographicId != null
                && !securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, demographicId)) {
            return false;
        }

        String demographicIdStr = demographicId != null ? demographicId.toString() : null;
        if (!securityInfoManager.hasPrivilege(
                loggedInInfo, "_eform", SecurityInfoManager.READ, demographicIdStr)) {
            return false;
        }

        String roleType = eFormData.getRoleType();
        if (roleType != null && !roleType.isBlank() && !"null".equals(roleType.trim())) {
            if (!securityInfoManager.hasPrivilege(
                    loggedInInfo, "_eform." + roleType.trim(), SecurityInfoManager.READ, null)) {
                return false;
            }
        }

        String requestedProviderId = request.getParameter("providerId");
        if (requestedProviderId != null && !requestedProviderId.isBlank()) {
            String sessionProviderNo = loggedInInfo.getLoggedInProviderNo();
            if (sessionProviderNo == null || !requestedProviderId.trim().equals(sessionProviderNo)) {
                return false;
            }
        }
        return true;
    }

    private static void applySecurityHeaders(
            HttpServletRequest request,
            HttpServletResponse response,
            boolean browserRender,
            String effectiveContextPath) {
        response.setHeader("Cache-Control", "no-store");
        response.setHeader("Pragma", "no-cache");
        response.setHeader("Referrer-Policy", "no-referrer");
        response.setHeader("X-Content-Type-Options", "nosniff");
        if (browserRender) {
            String connectSource = buildLoopbackConnectSource(request, effectiveContextPath);
            // An eForm may show a page of the eForm image folder in a frame. Only the endpoint that serves those files
            // is named: it checks that this form refers to the file and sandboxes the page. 'self' would let a form
            // frame every other address of the server.
            String frameSource = buildLoopbackSource(
                    request, effectiveContextPath + EFormPdfAssetUrlRewriter.IMAGE_SERVLET_PATH);
            response.setHeader("Content-Security-Policy",
                    BROWSER_RENDER_CSP_PREFIX + connectSource + "; frame-src " + frameSource);
        } else {
            response.setHeader("Content-Security-Policy", SESSION_CSP);
        }
    }

    /** The CSP {@code connect-src} endpoint: the APCache bridge; see {@link #buildLoopbackSource}. */
    static String buildLoopbackConnectSource(
            HttpServletRequest request, String effectiveContextPath) {
        return buildLoopbackSource(request, effectiveContextPath + APCACHE_SERVLET_PATH);
    }

    /**
     * Derives the CSP source for one path of this server from the request's loopback-validated
     * {@code serverName}/{@code serverPort}, falling back to {@code localAddr}/{@code localPort}
     * only when {@code serverName} is blank or {@code serverPort} is outside {@code 1..65535}.
     * Refuses any non-loopback host by returning {@code 'none'}.
     */
    private static String buildLoopbackSource(HttpServletRequest request, String path) {
        String rawScheme = request.getScheme();
        if (rawScheme == null) {
            return "'none'";
        }
        String scheme;
        if ("http".equalsIgnoreCase(rawScheme)) {
            scheme = "http";
        } else if ("https".equalsIgnoreCase(rawScheme)) {
            scheme = "https";
        } else {
            return "'none'";
        }

        String rawServerName = request.getServerName();
        String host;
        if (rawServerName != null && !rawServerName.isBlank()) {
            String trimmedServer = rawServerName.trim();
            if ("localhost".equalsIgnoreCase(trimmedServer)) {
                host = "localhost";
            } else {
                String literalCandidate = (trimmedServer.startsWith("[")
                        && trimmedServer.endsWith("]")
                        && trimmedServer.length() > 2)
                        ? trimmedServer.substring(1, trimmedServer.length() - 1)
                        : trimmedServer;
                host = EFormRenderLoopbackSupport.formatLoopbackHostForOrigin(literalCandidate);
            }
        } else {
            host = EFormRenderLoopbackSupport.formatLoopbackHostForOrigin(request.getLocalAddr());
        }

        int serverPort = request.getServerPort();
        int port = (serverPort >= 1 && serverPort <= 65_535) ? serverPort : request.getLocalPort();
        if (host == null || port < 1 || port > 65_535) {
            return "'none'";
        }

        String candidate = scheme + "://" + host + ":" + port + path;
        if (candidate.indexOf(';') >= 0 || candidate.indexOf('\r') >= 0
                || candidate.indexOf('\n') >= 0 || candidate.indexOf(' ') >= 0) {
            return "'none'";
        }
        try {
            URI uri = new URI(candidate);
            if (!scheme.equals(uri.getScheme()) || uri.getPort() != port) {
                return "'none'";
            }
            return uri.toASCIIString();
        } catch (URISyntaxException _) {
            return "'none'";
        }
    }
}
