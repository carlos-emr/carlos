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
import java.io.OutputStream;
import java.util.List;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.commn.dao.EFormDataDao;
import io.github.carlos_emr.carlos.commn.dao.EFormValueDao;
import io.github.carlos_emr.carlos.commn.model.DigitalSignature;
import io.github.carlos_emr.carlos.commn.model.EFormData;
import io.github.carlos_emr.carlos.commn.model.EFormValue;
import io.github.carlos_emr.carlos.commn.model.enumerator.ModuleType;
import io.github.carlos_emr.carlos.managers.DigitalSignatureManager;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import org.apache.logging.log4j.Logger;

/**
 * Loopback servlet mapped to {@code /EFormSignatureViewForPdfGenerationServlet} streaming
 * PHI-bearing stored digital signature images exclusively under a live browser-render
 * capability cookie bound to the specific saved eForm and patient.
 *
 * @since 2026-12-18
 */
public final class EFormPdfSignatureServlet extends HttpServlet {

    private static final long serialVersionUID = 1L;
    private static final Logger logger = MiscUtils.getLogger();
    private static final String SIGNATURE_PARAM_PREFIX = "digitalSignatureId=";

    public EFormPdfSignatureServlet() {
    }

    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {
        try {
            // 1. Loopback gate (HTTP 403)
            if (!LoopbackRequestGuard.isLoopbackIpLiteral(request.getRemoteAddr())) {
                response.sendError(HttpServletResponse.SC_FORBIDDEN, "Loopback access required");
                return;
            }

            // 2. Render-grant-only authorization (HTTP 401, no HttpSession fallback)
            EFormRenderTokenService.RenderGrant grant = EFormRendererRequestAuthorization.grantFromCookie(request);
            if (grant == null) {
                response.sendError(HttpServletResponse.SC_UNAUTHORIZED, "Valid render capability required");
                return;
            }

            // 3. Parameter validation (HTTP 400)
            String rawSigId = request.getParameter("digitalSignatureId");
            Integer sigId = parseStrictAsciiInt(rawSigId);
            if (sigId == null) {
                response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Invalid digitalSignatureId");
                return;
            }
            String exactDigits = rawSigId;

            // 4. Form reference pre-filter (HTTP 403)
            EFormValueDao eFormValueDao = SpringUtils.getBean(EFormValueDao.class);
            List<EFormValue> formValues = eFormValueDao.findByFormDataId(grant.fdid());
            if (formValues == null || !formReferencesSignatureId(formValues, exactDigits)) {
                response.sendError(HttpServletResponse.SC_FORBIDDEN, "Signature not referenced by form");
                return;
            }

            // 5. Authoritative module & patient binding (HTTP 403 / 404)
            EFormDataDao eFormDataDao = SpringUtils.getBean(EFormDataDao.class);
            EFormData eFormData = eFormDataDao.findByFormDataId(grant.fdid());
            if (eFormData == null) {
                response.sendError(HttpServletResponse.SC_FORBIDDEN, "Bound eForm not found");
                return;
            }

            DigitalSignatureManager signatureManager = SpringUtils.getBean(DigitalSignatureManager.class);
            DigitalSignature metadata = signatureManager.getDigitalSignatureMetadata(sigId);
            if (metadata == null) {
                response.sendError(HttpServletResponse.SC_NOT_FOUND, "Signature not found");
                return;
            }
            if (metadata.getModuleType() != ModuleType.E_FORM
                    || eFormData.getDemographicId() == null
                    || !eFormData.getDemographicId().equals(metadata.getDemographicId())) {
                response.sendError(HttpServletResponse.SC_FORBIDDEN, "Signature module or patient mismatch");
                return;
            }

            // 6. Image retrieval & zero-byte invariant (HTTP 404)
            DigitalSignature signature = signatureManager.getDigitalSignature(sigId);
            if (signature == null) {
                response.sendError(HttpServletResponse.SC_NOT_FOUND, "Signature not found");
                return;
            }
            byte[] imageBytes = signature.getSignatureImage();
            if (imageBytes == null || imageBytes.length == 0) {
                response.sendError(HttpServletResponse.SC_NOT_FOUND, "Signature image data is missing");
                return;
            }

            // 7. Magic-byte MIME detection, security headers & binary streaming
            String contentType = detectImageMimeType(imageBytes);
            response.setHeader("X-Content-Type-Options", "nosniff");
            response.setHeader("Cache-Control", "no-store");
            response.setHeader("Pragma", "no-cache");
            response.setHeader("Referrer-Policy", "no-referrer");
            response.setContentType(contentType);
            response.setContentLength(imageBytes.length);

            OutputStream out = response.getOutputStream();
            out.write(imageBytes);
            out.flush();
        } catch (IOException e) {
            throw e;
        } catch (Exception e) {
            logger.error("Unexpected failure streaming eForm signature image ({}): {}",
                    e.getClass().getName(), RenderLogRedaction.stackSummary(e));
            LoopbackRequestGuard.sendErrorQuietly(
                    response,
                    HttpServletResponse.SC_INTERNAL_SERVER_ERROR,
                    "An internal error occurred while retrieving the signature image.");
        }
    }

    static Integer parseStrictAsciiInt(String raw) {
        if (raw == null || raw.isEmpty()) {
            return null;
        }
        for (int i = 0; i < raw.length(); i++) {
            char ch = raw.charAt(i);
            if (ch < '0' || ch > '9') {
                return null;
            }
        }
        try {
            return Integer.parseInt(raw);
        } catch (NumberFormatException _) {
            return null;
        }
    }

    static boolean formReferencesSignatureId(List<EFormValue> values, String exactDigits) {
        for (EFormValue value : values) {
            if (value == null || value.getVarValue() == null) {
                continue;
            }
            String candidate = value.getVarValue();
            if ("Letter".equals(value.getVarName())) {
                candidate = EFormRtlLetterProcessor.reverseSaveRtlEntities(candidate);
            }
            if (containsSignatureIdParam(candidate, exactDigits)) {
                return true;
            }
        }
        return false;
    }

    static boolean containsSignatureIdParam(String text, String exactDigits) {
        if (text == null || text.isEmpty() || exactDigits == null || exactDigits.isEmpty()) {
            return false;
        }
        int searchFrom = 0;
        int targetLen = SIGNATURE_PARAM_PREFIX.length();
        int digitsLen = exactDigits.length();
        while (true) {
            int idx = text.indexOf(SIGNATURE_PARAM_PREFIX, searchFrom);
            if (idx < 0) {
                return false;
            }
            searchFrom = idx + 1;
            if (!hasValidQueryDelimiterBefore(text, idx)) {
                continue;
            }
            int valueStart = idx + targetLen;
            int valueEnd = valueStart + digitsLen;
            if (valueEnd > text.length()) {
                continue;
            }
            if (!text.regionMatches(valueStart, exactDigits, 0, digitsLen)) {
                continue;
            }
            if (valueEnd == text.length() || !isAsciiDigit(text.charAt(valueEnd))) {
                return true;
            }
        }
    }

    private static boolean hasValidQueryDelimiterBefore(String text, int paramIndex) {
        if (paramIndex >= 1) {
            char prev = text.charAt(paramIndex - 1);
            if (prev == '?' || prev == '&') {
                return true;
            }
        }
        return paramIndex >= 5 && text.regionMatches(paramIndex - 5, "&amp;", 0, 5);
    }

    private static boolean isAsciiDigit(char ch) {
        return ch >= '0' && ch <= '9';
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
