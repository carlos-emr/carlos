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
import io.github.carlos_emr.carlos.commn.dao.EFormDataDao;
import io.github.carlos_emr.carlos.commn.dao.EFormValueDao;
import io.github.carlos_emr.carlos.commn.model.DigitalSignature;
import io.github.carlos_emr.carlos.commn.model.EFormData;
import io.github.carlos_emr.carlos.commn.model.EFormValue;
import io.github.carlos_emr.carlos.commn.model.enumerator.ModuleType;
import io.github.carlos_emr.carlos.managers.DigitalSignatureManager;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import jakarta.servlet.ServletOutputStream;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * Loopback eForm PDF signature-image controller mapped to
 * {@code /EFormSignatureViewForPdfGenerationServlet}.
 *
 * <p>Streams PHI-bearing stored digital signature images exclusively over loopback under a live,
 * non-forwarded browser render capability cookie (no {@code HttpSession} fallback), enforcing
 * form-value reference pre-filtering, {@link ModuleType#E_FORM} module binding, patient
 * {@code demographicId} binding, non-zero byte validation, and magic-byte MIME detection.</p>
 *
 * @since 2026-12-19
 */
@Controller
public final class EFormRenderSignatureController {

    private static final Logger logger = MiscUtils.getLogger();
    private static final String SIGNATURE_ID_PARAM = "digitalSignatureId";
    private static final String SIGNATURE_ID_PREFIX = "digitalSignatureId=";
    private static final String LETTER_VAR_NAME = "Letter";

    private final EFormValueDao eFormValueDao;
    private final EFormDataDao eFormDataDao;
    private final DigitalSignatureManager digitalSignatureManager;

    /**
     * Constructs a new {@link EFormRenderSignatureController}.
     *
     * @param eFormValueDao EFormValueDao used to check whether the rendered form references the signature
     * @param eFormDataDao EFormDataDao used to resolve the rendered form's owning patient
     * @param digitalSignatureManager DigitalSignatureManager used to load signature metadata and image bytes
     */
    public EFormRenderSignatureController(
            EFormValueDao eFormValueDao,
            EFormDataDao eFormDataDao,
            DigitalSignatureManager digitalSignatureManager) {
        this.eFormValueDao = eFormValueDao;
        this.eFormDataDao = eFormDataDao;
        this.digitalSignatureManager = digitalSignatureManager;
    }

    /**
     * Streams a bound stored digital signature image to the loopback browser PDF renderer.
     *
     * @param request HttpServletRequest incoming HTTP request
     * @param response HttpServletResponse outgoing HTTP response
     * @throws IOException propagated on response stream I/O failure
     */
    @BarePage
    @GetMapping("/EFormSignatureViewForPdfGenerationServlet")
    @PublicPage
    @NoHead
    public void renderSignature(HttpServletRequest request, HttpServletResponse response) throws IOException {
        try {
            // 1. Loopback IP-literal gate (403)
            if (!EFormRenderLoopbackSupport.isStrictLoopbackLiteral(request.getRemoteAddr())) {
                EFormRenderLoopbackSupport.sendErrorQuietly(
                        response, HttpServletResponse.SC_FORBIDDEN, "Access denied");
                return;
            }

            // 2. Render-grant-only authorization (401; NO HttpSession fallback)
            EFormRenderTokenService.RenderGrant grant =
                    EFormRendererRequestAuthorization.grantFromCookie(request);
            if (grant == null) {
                EFormRenderLoopbackSupport.sendErrorQuietly(
                        response, HttpServletResponse.SC_UNAUTHORIZED, "Authentication required");
                return;
            }

            // 3. Strict ASCII digits 32-bit signed integer validation (400)
            String rawSignatureId = request.getParameter(SIGNATURE_ID_PARAM);
            Integer digitalSignatureId = parseStrictSignatureId(rawSignatureId);
            if (digitalSignatureId == null) {
                EFormRenderLoopbackSupport.sendErrorQuietly(
                        response, HttpServletResponse.SC_BAD_REQUEST, "Invalid signature identifier");
                return;
            }

            // 4. Form reference pre-filter (403)
            List<EFormValue> storedValues = eFormValueDao.findByFormDataId(grant.fdid());
            if (!formReferencesSignatureId(storedValues, rawSignatureId)) {
                EFormRenderLoopbackSupport.sendErrorQuietly(
                        response, HttpServletResponse.SC_FORBIDDEN, "Access denied");
                return;
            }

            // 5. Authoritative module & patient binding (403 / 404)
            EFormData eFormData = eFormDataDao.findByFormDataId(grant.fdid());
            if (eFormData == null) {
                EFormRenderLoopbackSupport.sendErrorQuietly(
                        response, HttpServletResponse.SC_FORBIDDEN, "Access denied");
                return;
            }

            DigitalSignature metadata =
                    digitalSignatureManager.getDigitalSignatureMetadata(digitalSignatureId);
            if (metadata == null) {
                EFormRenderLoopbackSupport.sendErrorQuietly(
                        response, HttpServletResponse.SC_NOT_FOUND, "Signature not found");
                return;
            }
            if (metadata.getModuleType() != ModuleType.E_FORM
                    || eFormData.getDemographicId() == null
                    || !eFormData.getDemographicId().equals(metadata.getDemographicId())) {
                EFormRenderLoopbackSupport.sendErrorQuietly(
                        response, HttpServletResponse.SC_FORBIDDEN, "Access denied");
                return;
            }

            // 6. Full image retrieval & zero-byte invariant (404)
            DigitalSignature signature = digitalSignatureManager.getDigitalSignature(digitalSignatureId);
            if (signature == null) {
                EFormRenderLoopbackSupport.sendErrorQuietly(
                        response, HttpServletResponse.SC_NOT_FOUND, "Signature not found");
                return;
            }
            byte[] imageBytes = signature.getSignatureImage();
            if (imageBytes == null || imageBytes.length == 0) {
                EFormRenderLoopbackSupport.sendErrorQuietly(
                        response, HttpServletResponse.SC_NOT_FOUND, "Signature image unavailable");
                return;
            }

            // 7. Magic-byte MIME detection, security headers & binary streaming
            String contentType = detectImageMimeType(imageBytes);
            response.setHeader("Cache-Control", "no-store");
            response.setHeader("Pragma", "no-cache");
            response.setHeader("Referrer-Policy", "no-referrer");
            response.setHeader("X-Content-Type-Options", "nosniff");
            response.setContentType(contentType);
            response.setContentLength(imageBytes.length);

            ServletOutputStream out = response.getOutputStream();
            out.write(imageBytes);
            out.flush();
        } catch (IOException e) {
            throw e;
        } catch (Exception e) {
            logger.error("Failed to render stored signature image: type={} stack={}",
                    e.getClass().getName(), RenderLogRedaction.stackSummary(e));
            EFormRenderLoopbackSupport.sendErrorQuietly(
                    response,
                    HttpServletResponse.SC_INTERNAL_SERVER_ERROR,
                    "Unable to retrieve signature image");
        }
    }

    private static Integer parseStrictSignatureId(String raw) {
        if (!EFormRenderLoopbackSupport.isAsciiDigits(raw)) {
            return null;
        }
        try {
            return Integer.parseInt(raw);
        } catch (NumberFormatException _) {
            return null;
        }
    }

    static boolean formReferencesSignatureId(List<EFormValue> storedValues, String exactDigits) {
        if (storedValues == null || storedValues.isEmpty()) {
            return false;
        }
        for (EFormValue value : storedValues) {
            if (value == null || value.getVarValue() == null) {
                continue;
            }
            String candidate = LETTER_VAR_NAME.equals(value.getVarName())
                    ? EFormRenderLoopbackSupport.decodeRichTextLetterEntities(value.getVarValue())
                    : value.getVarValue();
            if (containsExactSignatureParam(candidate, exactDigits)) {
                return true;
            }
        }
        return false;
    }

    static boolean containsExactSignatureParam(String text, String exactDigits) {
        if (text == null || text.isEmpty()) {
            return false;
        }
        int searchFrom = 0;
        int idx;
        while ((idx = text.indexOf(SIGNATURE_ID_PREFIX, searchFrom)) >= 0) {
            searchFrom = idx + SIGNATURE_ID_PREFIX.length();
            if (!hasValidQueryDelimiterBefore(text, idx)) {
                continue;
            }
            if (text.startsWith(exactDigits, searchFrom)) {
                int afterDigits = searchFrom + exactDigits.length();
                if (afterDigits >= text.length() || !isAsciiDigit(text.charAt(afterDigits))) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean hasValidQueryDelimiterBefore(String text, int paramIndex) {
        if (paramIndex >= 1) {
            char prev = text.charAt(paramIndex - 1);
            if (prev == '?' || prev == '&') {
                return true;
            }
        }
        // Accept HTML-escaped &amp; separator while rejecting malformed ?amp;
        return paramIndex >= 5 && text.regionMatches(true, paramIndex - 5, "&amp;", 0, 5);
    }

    private static boolean isAsciiDigit(char c) {
        return c >= '0' && c <= '9';
    }

    static String detectImageMimeType(byte[] bytes) {
        if (bytes.length >= 8
                && (bytes[0] & 0xFF) == 0x89
                && bytes[1] == 0x50
                && bytes[2] == 0x4E
                && bytes[3] == 0x47
                && bytes[4] == 0x0D
                && bytes[5] == 0x0A
                && bytes[6] == 0x1A
                && bytes[7] == 0x0A) {
            return "image/png";
        }
        if (bytes.length >= 3
                && (bytes[0] & 0xFF) == 0xFF
                && (bytes[1] & 0xFF) == 0xD8
                && (bytes[2] & 0xFF) == 0xFF) {
            return "image/jpeg";
        }
        if (bytes.length >= 6
                && bytes[0] == 'G'
                && bytes[1] == 'I'
                && bytes[2] == 'F'
                && bytes[3] == '8'
                && (bytes[4] == '7' || bytes[4] == '9')
                && bytes[5] == 'a') {
            return "image/gif";
        }
        return "image/jpeg";
    }
}
