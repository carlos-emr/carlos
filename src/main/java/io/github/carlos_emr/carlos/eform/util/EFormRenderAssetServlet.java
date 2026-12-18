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
import java.io.OutputStream;
import java.nio.file.Files;
import java.util.Optional;
import java.util.regex.Pattern;

import io.github.carlos_emr.carlos.eform.actions.DisplayImage2Action;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.FileValidationException;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import io.github.carlos_emr.carlos.utility.RequestNegotiation;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.apache.logging.log4j.Logger;

/**
 * Clean-room Tier C loopback servlet streaming allowlisted eForm template assets
 * ({@code /EFormImageViewForPdfGenerationServlet}) to the headless-browser PDF renderer or
 * authenticated loopback sessions.
 *
 * @since 2026-12-18
 */
public final class EFormRenderAssetServlet extends HttpServlet {

    private static final long serialVersionUID = 1L;
    private static final Logger logger = MiscUtils.getLogger();
    private static final String VACCINE_BRANDS_FILENAME = "vaccine-brands.json";
    private static final String DEFAULT_DISPOSITION_FILENAME = "image";
    private static final Pattern UNSAFE_DISPOSITION_CHARS = Pattern.compile("[\\u0000-\\u001F\\u007F-\\u009F\"';]");
    private static final int STREAM_BUFFER_BYTES = 8192;

    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {
        try {
            handleGet(request, response);
        } catch (ServletException | IOException e) {
            throw e;
        } catch (FileValidationException | IllegalArgumentException e) {
            logger.warn("Rejected invalid eForm PDF asset request: {}", LogSafe.exceptionTrace(e));
            sendErrorIfUncommitted(response, HttpServletResponse.SC_BAD_REQUEST, "Invalid asset request");
        } catch (SecurityException e) {
            logger.warn("Denied eForm PDF asset request: {}", LogSafe.exceptionTrace(e));
            sendErrorIfUncommitted(response, HttpServletResponse.SC_FORBIDDEN, "Access denied");
        } catch (Exception e) {
            logger.error("Unexpected error serving eForm PDF asset: {}", LogSafe.exceptionTrace(e));
            sendErrorIfUncommitted(
                    response,
                    HttpServletResponse.SC_INTERNAL_SERVER_ERROR,
                    "An internal error occurred");
        }
    }

    private static void handleGet(HttpServletRequest request, HttpServletResponse response) throws Exception {
        if (!EFormBrowserRenderPageServlet.isStrictLoopback(request.getRemoteAddr())) {
            response.sendError(HttpServletResponse.SC_FORBIDDEN);
            return;
        }

        String fileName = request.getParameter("imagefile");
        PathValidationUtils.validatePathComponent(fileName, "imagefile");

        if (!authorizeRequest(request, response, fileName)) {
            return;
        }

        File file = DisplayImage2Action.getImageFile(fileName);
        if (file == null || !file.exists() || !file.isFile() || file.length() == 0L) {
            response.sendError(HttpServletResponse.SC_NOT_FOUND);
            return;
        }

        Optional<String> contentTypeOpt = EFormAssetContentType.forFilename(file.getName());
        if (contentTypeOpt.isEmpty()) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Unsupported asset type");
            return;
        }

        String contentType = contentTypeOpt.get();
        response.setHeader("X-Content-Type-Options", "nosniff");
        if (RequestNegotiation.isHtmlContentType(contentType) || "image/svg+xml".equalsIgnoreCase(contentType)) {
            response.setHeader("Content-Security-Policy", "sandbox");
        }
        response.setContentType(contentType);
        response.setHeader("Content-disposition", "inline; filename=\"" + sanitizeDispositionName(file.getName()) + "\"");

        try (InputStream in = Files.newInputStream(file.toPath());
             OutputStream out = response.getOutputStream()) {
            byte[] buffer = new byte[STREAM_BUFFER_BYTES];
            int read;
            while ((read = in.read(buffer)) != -1) {
                out.write(buffer, 0, read);
            }
            out.flush();
        }
    }

    private static boolean authorizeRequest(
            HttpServletRequest request, HttpServletResponse response, String fileName) throws IOException {
        HttpSession session = request.getSession(false);
        LoggedInInfo loggedInInfo = session == null ? null : LoggedInInfo.getLoggedInInfoFromSession(session);

        if (loggedInInfo != null) {
            SecurityInfoManager securityInfoManager = SpringUtils.getBean(SecurityInfoManager.class);
            boolean allowed = securityInfoManager != null
                    && (securityInfoManager.hasPrivilege(loggedInInfo, "_eform", SecurityInfoManager.READ, null)
                            || (VACCINE_BRANDS_FILENAME.equals(fileName)
                                    && securityInfoManager.hasPrivilege(
                                            loggedInInfo, "_prevention", SecurityInfoManager.READ, null)));
            if (!allowed) {
                response.sendError(HttpServletResponse.SC_FORBIDDEN);
                return false;
            }
            return true;
        }

        EFormRenderTokenService.RenderGrant grant = EFormRendererRequestAuthorization.grantFromCookie(request);
        if (grant == null) {
            response.sendError(HttpServletResponse.SC_UNAUTHORIZED);
            return false;
        }
        if (!grant.allowsAsset(fileName)) {
            response.sendError(HttpServletResponse.SC_FORBIDDEN);
            return false;
        }
        return true;
    }

    static String sanitizeDispositionName(String rawName) {
        if (rawName == null) {
            return DEFAULT_DISPOSITION_FILENAME;
        }
        String sanitized = UNSAFE_DISPOSITION_CHARS.matcher(rawName).replaceAll("").trim();
        return sanitized.isEmpty() ? DEFAULT_DISPOSITION_FILENAME : sanitized;
    }

    private static void sendErrorIfUncommitted(HttpServletResponse response, int status, String message)
            throws IOException {
        if (!response.isCommitted()) {
            response.sendError(status, message);
        }
    }
}
