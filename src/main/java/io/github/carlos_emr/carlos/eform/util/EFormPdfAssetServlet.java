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

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.util.Optional;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.carlos.eform.actions.DisplayImage2Action;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.FileValidationException;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import io.github.carlos_emr.carlos.utility.RequestNegotiation;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import org.apache.logging.log4j.Logger;

/**
 * Loopback servlet mapped to {@code /EFormImageViewForPdfGenerationServlet} serving shared eForm
 * template assets (images, scripts, stylesheets, HTML/RTL templates, and {@code vaccine-brands.json})
 * to authorized browser-render sessions or authenticated loopback callers.
 *
 * @since 2026-12-18
 */
public final class EFormPdfAssetServlet extends HttpServlet {

    private static final long serialVersionUID = 1L;
    private static final Logger logger = MiscUtils.getLogger();
    private static final String VACCINE_BRANDS_JSON = "vaccine-brands.json";

    public EFormPdfAssetServlet() {
    }

    @SuppressFBWarnings(value = "IMPROPER_UNICODE",
            justification = "ASCII MIME type comparison for image/svg+xml sandbox header")
    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {
        try {
            // Step 1: Loopback Gate (HTTP 403)
            if (!LoopbackRequestGuard.isLoopbackIpLiteral(request.getRemoteAddr())) {
                response.sendError(HttpServletResponse.SC_FORBIDDEN, "Loopback access required");
                return;
            }

            // Step 2: Authentication Presence & Anti-Proxy Gate (HTTP 401, no session allocation)
            if (EFormRendererRequestAuthorization.wasForwarded(request)) {
                response.sendError(HttpServletResponse.SC_UNAUTHORIZED, "Forwarded requests are not permitted");
                return;
            }

            LoggedInInfo loggedInInfo = resolveAuthenticatedSession(request);
            EFormRenderTokenService.RenderGrant renderGrant = null;
            if (loggedInInfo == null) {
                renderGrant = EFormRendererRequestAuthorization.grantFromCookie(request);
            }
            if (loggedInInfo == null && renderGrant == null) {
                response.sendError(HttpServletResponse.SC_UNAUTHORIZED, "Authentication required");
                return;
            }

            // Step 3: Filename Validation (HTTP 400, direct sanitized assignment)
            String rawFileName = request.getParameter("imagefile");
            if (rawFileName == null || rawFileName.isBlank()) {
                response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Missing required parameter: imagefile");
                return;
            }
            String fileName;
            try {
                fileName = PathValidationUtils.validatePathComponent(rawFileName, "imagefile");
            } catch (FileValidationException | IllegalArgumentException e) {
                response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Invalid imagefile parameter");
                return;
            }

            // Step 4: Resource Authorization (HTTP 403)
            if (loggedInInfo != null) {
                SecurityInfoManager securityInfoManager = SpringUtils.getBean(SecurityInfoManager.class);
                boolean authorized = securityInfoManager.hasPrivilege(
                        loggedInInfo, "_eform", SecurityInfoManager.READ, null);
                if (!authorized && VACCINE_BRANDS_JSON.equals(fileName)) {
                    authorized = securityInfoManager.hasPrivilege(
                            loggedInInfo, "_prevention", SecurityInfoManager.READ, null);
                }
                if (!authorized) {
                    response.sendError(HttpServletResponse.SC_FORBIDDEN, "Insufficient privilege for eForm asset");
                    return;
                }
            } else if (!renderGrant.allowsAsset(fileName)) {
                response.sendError(HttpServletResponse.SC_FORBIDDEN, "Asset not authorized for render grant");
                return;
            }

            // Step 5: Existence, Zero-Byte Invariant (HTTP 404), Direct File Sink & Security Headers
            File file = DisplayImage2Action.getImageFile(fileName);
            if (file == null || !file.isFile() || file.length() == 0L) {
                response.sendError(HttpServletResponse.SC_NOT_FOUND, "eForm asset not found");
                return;
            }

            Optional<String> contentTypeOpt = EFormAssetContentType.forFilename(file.getName());
            if (contentTypeOpt.isEmpty()) {
                response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Unsupported eForm asset media type");
                return;
            }
            String contentType = contentTypeOpt.get();

            response.setHeader("X-Content-Type-Options", "nosniff");
            if (RequestNegotiation.isHtmlContentType(contentType)
                    || "image/svg+xml".equalsIgnoreCase(contentType)) {
                response.setHeader("Content-Security-Policy", "sandbox");
            }
            response.setContentType(contentType);
            response.setHeader("Content-disposition",
                    "inline; filename=\"" + sanitizeDispositionFilename(file.getName()) + "\"");

            // Step 6: Direct file open & binary streaming
            try (InputStream in = Files.newInputStream(file.toPath())) {
                in.transferTo(response.getOutputStream());
            }
        } catch (ServletException | IOException e) {
            throw e;
        } catch (IllegalArgumentException e) {
            logger.warn("Invalid eForm asset request: {}", LogSafe.exceptionTrace(e));
            LoopbackRequestGuard.sendErrorQuietly(
                    response, HttpServletResponse.SC_BAD_REQUEST, "Invalid request");
        } catch (SecurityException e) {
            logger.warn("Forbidden eForm asset request: {}", LogSafe.exceptionTrace(e));
            LoopbackRequestGuard.sendErrorQuietly(
                    response, HttpServletResponse.SC_FORBIDDEN, "Access denied");
        } catch (Exception e) {
            logger.error("Unexpected failure serving eForm PDF asset: {}", LogSafe.exceptionTrace(e));
            LoopbackRequestGuard.sendErrorQuietly(
                    response,
                    HttpServletResponse.SC_INTERNAL_SERVER_ERROR,
                    "An internal error occurred while retrieving the eForm asset.");
        }
    }

    private static LoggedInInfo resolveAuthenticatedSession(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        if (session == null) {
            return null;
        }
        LoggedInInfo info = LoggedInInfo.getLoggedInInfoFromSession(session);
        if (info == null || info.getLoggedInProvider() == null || info.getLoggedInSecurity() == null) {
            return null;
        }
        return info;
    }

    static String sanitizeDispositionFilename(String rawName) {
        if (rawName == null) {
            return "image";
        }
        StringBuilder sb = new StringBuilder(rawName.length());
        for (int i = 0; i < rawName.length(); i++) {
            char ch = rawName.charAt(i);
            if (ch <= 0x1F || (ch >= 0x7F && ch <= 0x9F) || ch == '"' || ch == '\'' || ch == ';') {
                continue;
            }
            sb.append(ch);
        }
        String cleaned = sb.toString().trim();
        return cleaned.isEmpty() ? "image" : cleaned;
    }
}
