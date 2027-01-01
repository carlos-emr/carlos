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

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.carlos.app.mvc.BarePage;
import io.github.carlos_emr.carlos.app.mvc.NoHead;
import io.github.carlos_emr.carlos.app.mvc.access.PublicPage;
import io.github.carlos_emr.carlos.eform.EFormImageFolder;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.FileValidationException;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import io.github.carlos_emr.carlos.utility.RequestNegotiation;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.util.Optional;
import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * Loopback eForm PDF asset controller mapped to {@code /EFormImageViewForPdfGenerationServlet}.
 *
 * <p>Enforces the strict gate order: loopback IP-literal check ({@code 403}) &rarr; non-forwarded
 * authentication presence ({@code 401}, without allocating a session) &rarr;
 * {@link PathValidationUtils#validatePathComponent} filename validation, for each part of a name with
 * folders ({@code 400}) &rarr;
 * resource privilege or render-grant check ({@code 403}) &rarr; existence and non-zero-byte check
 * ({@code 404}) &rarr; allowlisted MIME typing with {@code nosniff} and {@code sandbox} CSP on
 * HTML/SVG assets.</p>
 *
 * @since 2026-12-19
 */
@Controller
public final class EFormRenderAssetController {

    private static final Logger logger = MiscUtils.getLogger();
    private static final String VACCINE_BRANDS_FILE = "vaccine-brands.json";
    private static final String SVG_CONTENT_TYPE = "image/svg+xml";

    private final SecurityInfoManager securityInfoManager;

    /**
     * Constructs a new {@link EFormRenderAssetController}.
     *
     * @param securityInfoManager SecurityInfoManager used to authorize authenticated session asset requests
     */
    public EFormRenderAssetController(SecurityInfoManager securityInfoManager) {
        this.securityInfoManager = securityInfoManager;
    }

    /**
     * Streams an authorized eForm template asset over loopback.
     *
     * @param request HttpServletRequest incoming HTTP request
     * @param response HttpServletResponse outgoing HTTP response
     * @throws IOException propagated on response stream I/O failure
     */
    @BarePage
    @GetMapping("/EFormImageViewForPdfGenerationServlet")
    @PublicPage
    @NoHead
    @SuppressFBWarnings(
            value = "PATH_TRAVERSAL_IN",
            justification = "Filename validated via PathValidationUtils.validatePathComponent and confined via EFormImageFolder.getImageFile before opening")
    public void renderAsset(HttpServletRequest request, HttpServletResponse response) throws IOException {
        try {
            // Step 1: Loopback IP-literal gate (403)
            if (!EFormRenderLoopbackSupport.isStrictLoopbackLiteral(request.getRemoteAddr())) {
                EFormRenderLoopbackSupport.sendErrorQuietly(
                        response, HttpServletResponse.SC_FORBIDDEN, "Access denied");
                return;
            }

            // Step 2: Authentication presence & anti-proxy gate (401, no session allocation)
            if (EFormRendererRequestAuthorization.wasForwarded(request)) {
                EFormRenderLoopbackSupport.sendErrorQuietly(
                        response, HttpServletResponse.SC_UNAUTHORIZED, "Authentication required");
                return;
            }
            LoggedInInfo loggedInInfo = EFormRenderLoopbackSupport.readAuthenticatedSession(request);
            EFormRenderTokenService.RenderGrant grant = (loggedInInfo == null)
                    ? EFormRendererRequestAuthorization.grantFromCookie(request)
                    : null;
            if (loggedInInfo == null && grant == null) {
                EFormRenderLoopbackSupport.sendErrorQuietly(
                        response, HttpServletResponse.SC_UNAUTHORIZED, "Authentication required");
                return;
            }

            // Step 3: Filename validation with direct sanitization assignment (400)
            final String validatedFileName;
            try {
                String requestedName = request.getParameter("imagefile");
                validatedFileName = EFormAssetResolver.isInSubfolder(requestedName)
                        ? EFormAssetResolver.validateName(requestedName)
                        : PathValidationUtils.validatePathComponent(requestedName, "imagefile");
            } catch (FileValidationException | IllegalArgumentException _) {
                EFormRenderLoopbackSupport.sendErrorQuietly(
                        response, HttpServletResponse.SC_BAD_REQUEST, "Invalid imagefile parameter");
                return;
            }

            // Step 4: Resource authorization (403)
            if (!isAuthorizedForAsset(loggedInInfo, grant, validatedFileName)) {
                EFormRenderLoopbackSupport.sendErrorQuietly(
                        response, HttpServletResponse.SC_FORBIDDEN, "Access denied");
                return;
            }

            if (EFormAssetResolver.isInSubfolder(validatedFileName)) {
                serveFromSubfolder(validatedFileName, response, request.getParameter(EFormLegacyLayout.CSS_FLAG));
                return;
            }

            // Step 5: Directory-confined resolution, existence & zero-byte invariant (404), MIME
            File assetFile = EFormImageFolder.getImageFile(validatedFileName);
            if (assetFile == null
                    || !assetFile.exists()
                    || !assetFile.isFile()
                    || assetFile.length() == 0L) {
                EFormRenderLoopbackSupport.sendErrorQuietly(
                        response, HttpServletResponse.SC_NOT_FOUND, "Asset not found");
                return;
            }

            Optional<String> resolvedType = EFormAssetContentType.forFilename(assetFile.getName());
            if (resolvedType.isEmpty()) {
                EFormRenderLoopbackSupport.sendErrorQuietly(
                        response, HttpServletResponse.SC_BAD_REQUEST, "Unsupported asset type");
                return;
            }
            setAssetHeaders(response, resolvedType.get(), validatedFileName);

            // Step 6: Direct file-open sink alongside PathValidationUtils validation
            // nosemgrep: semgrep.carlos.httpservlet-path-traversal -- assetFile is the file that EFormImageFolder.getImageFile confined to the image folder, from a validated single name
            try (InputStream stream = Files.newInputStream(assetFile.toPath())) {
                EFormLegacyLayout.transferAsset(stream, response.getOutputStream(), resolvedType.get(),
                        request.getParameter(EFormLegacyLayout.CSS_FLAG));
            }
        } catch (IOException e) {
            throw e;
        } catch (IllegalArgumentException e) {
            logger.debug("eForm PDF asset request rejected: {}", LogSafe.exceptionTrace(e));
            EFormRenderLoopbackSupport.sendErrorQuietly(
                    response, HttpServletResponse.SC_BAD_REQUEST, "Invalid asset request");
        } catch (SecurityException e) {
            logger.debug("eForm PDF asset request forbidden: {}", LogSafe.exceptionTrace(e));
            EFormRenderLoopbackSupport.sendErrorQuietly(
                    response, HttpServletResponse.SC_FORBIDDEN, "Access denied");
        } catch (Exception e) {
            logger.error("Failed to serve eForm PDF asset: {}", LogSafe.exceptionTrace(e));
            EFormRenderLoopbackSupport.sendErrorQuietly(
                    response,
                    HttpServletResponse.SC_INTERNAL_SERVER_ERROR,
                    "Unable to serve eForm asset");
        }
    }

    /** Step 5 and 6 for a file in a folder of its own: exactly the named one, under the same rules. */
    private static void serveFromSubfolder(String relativeName, HttpServletResponse response, String cssFlag)
            throws IOException {
        Optional<String> contentType = EFormAssetResolver.contentTypeInSubfolder(relativeName);
        if (contentType.isEmpty()) {
            EFormRenderLoopbackSupport.sendErrorQuietly(
                    response, HttpServletResponse.SC_BAD_REQUEST, "Unsupported asset type");
            return;
        }
        Optional<EFormAssetResolver.OpenAsset> found = EFormAssetResolver.openInSubfolder(relativeName);
        if (found.isEmpty()) {
            EFormRenderLoopbackSupport.sendErrorQuietly(
                    response, HttpServletResponse.SC_NOT_FOUND, "Asset not found");
            return;
        }
        try (EFormAssetResolver.OpenAsset asset = found.get()) {
            if (asset.size() == 0L) {
                EFormRenderLoopbackSupport.sendErrorQuietly(
                        response, HttpServletResponse.SC_NOT_FOUND, "Asset not found");
                return;
            }
            setAssetHeaders(response, contentType.get(), EFormAssetResolver.fileNameOf(relativeName));
            EFormLegacyLayout.transferAsset(asset.content(), response.getOutputStream(), contentType.get(), cssFlag);
        }
    }

    private static void setAssetHeaders(HttpServletResponse response, String contentType, String fileName) {
        response.setHeader("X-Content-Type-Options", "nosniff");
        if (RequestNegotiation.isHtmlContentType(contentType)
                || SVG_CONTENT_TYPE.equalsIgnoreCase(contentType)) {
            response.setHeader("Content-Security-Policy", "sandbox");
        }
        response.setContentType(contentType);
        response.setHeader(
                "Content-Disposition",
                "inline; filename=\"" + sanitizeDispositionFilename(fileName) + "\"");
    }

    private boolean isAuthorizedForAsset(
            LoggedInInfo loggedInInfo,
            EFormRenderTokenService.RenderGrant grant,
            String validatedFileName) {
        if (loggedInInfo != null) {
            if (securityInfoManager.hasPrivilege(
                    loggedInInfo, "_eform", SecurityInfoManager.READ, null)) {
                return true;
            }
            return VACCINE_BRANDS_FILE.equals(validatedFileName)
                    && securityInfoManager.hasPrivilege(
                            loggedInInfo, "_prevention", SecurityInfoManager.READ, null);
        }
        return grant != null && grant.allowsAsset(validatedFileName);
    }

    static String sanitizeDispositionFilename(String fileName) {
        if (fileName == null) {
            return "asset";
        }
        StringBuilder sanitized = new StringBuilder(fileName.length());
        for (int i = 0; i < fileName.length(); i++) {
            char c = fileName.charAt(i);
            if (c <= 0x1F || (c >= 0x7F && c <= 0x9F) || c == '"' || c == '\'' || c == ';') {
                continue;
            }
            sanitized.append(c);
        }
        String result = sanitized.toString().trim();
        return result.isEmpty() ? "asset" : result;
    }
}
