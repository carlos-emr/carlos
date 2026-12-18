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
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import io.github.carlos_emr.carlos.commn.dao.EFormDataDao;
import io.github.carlos_emr.carlos.commn.dao.EFormValueDao;
import io.github.carlos_emr.carlos.commn.model.DigitalSignature;
import io.github.carlos_emr.carlos.commn.model.EFormData;
import io.github.carlos_emr.carlos.commn.model.EFormValue;
import io.github.carlos_emr.carlos.commn.model.enumerator.ModuleType;
import io.github.carlos_emr.carlos.managers.DigitalSignatureManager;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.logging.log4j.Logger;

/**
 * Clean-room Tier C loopback servlet streaming PHI-bearing stored eForm digital signatures
 * ({@code /EFormSignatureViewForPdfGenerationServlet}) strictly under a live render capability
 * cookie bound to the specific eForm and patient.
 *
 * @since 2026-12-18
 */
public final class EFormRenderSignatureServlet extends HttpServlet {

    private static final long serialVersionUID = 1L;
    private static final Logger logger = MiscUtils.getLogger();
    private static final Pattern DIGITS_ONLY = Pattern.compile("^\\d+$");
    private static final Pattern SIGNATURE_ID_QUERY_REF = Pattern.compile(
            "(?:\\?|&(?:amp;)?)digitalSignatureId=(\\d+)");

    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {
        try {
            handleGet(request, response);
        } catch (IOException e) {
            throw e;
        } catch (Exception e) {
            logger.error("eForm render signature fetch failed: type={} message={} stack={}",
                    e.getClass().getName(),
                    RenderLogRedaction.redactUrls(String.valueOf(e.getMessage())),
                    RenderLogRedaction.stackSummary(e));
            if (!response.isCommitted()) {
                response.sendError(
                        HttpServletResponse.SC_INTERNAL_SERVER_ERROR,
                        "An internal error occurred");
            }
        }
    }

    private static void handleGet(HttpServletRequest request, HttpServletResponse response) throws IOException {
        if (!EFormBrowserRenderPageServlet.isStrictLoopback(request.getRemoteAddr())) {
            response.sendError(HttpServletResponse.SC_FORBIDDEN);
            return;
        }

        // Strict render-grant-only route: no HttpSession fallback is permitted.
        EFormRenderTokenService.RenderGrant grant = EFormRendererRequestAuthorization.grantFromCookie(request);
        if (grant == null) {
            response.sendError(HttpServletResponse.SC_UNAUTHORIZED);
            return;
        }

        String rawSignatureId = request.getParameter("digitalSignatureId");
        Integer signatureId = parseStrictSignatureId(rawSignatureId);
        if (signatureId == null) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Invalid digitalSignatureId");
            return;
        }

        if (!isSignatureReferencedByForm(grant.fdid(), rawSignatureId)) {
            response.sendError(HttpServletResponse.SC_FORBIDDEN);
            return;
        }

        EFormDataDao eFormDataDao = SpringUtils.getBean(EFormDataDao.class);
        EFormData renderEform = eFormDataDao == null ? null : eFormDataDao.findByFormDataId(grant.fdid());
        if (renderEform == null) {
            response.sendError(HttpServletResponse.SC_FORBIDDEN);
            return;
        }

        DigitalSignatureManager signatureManager = SpringUtils.getBean(DigitalSignatureManager.class);
        DigitalSignature metadata = signatureManager == null
                ? null
                : signatureManager.getDigitalSignatureMetadata(signatureId);
        if (metadata == null) {
            response.sendError(HttpServletResponse.SC_NOT_FOUND);
            return;
        }

        if (metadata.getModuleType() != ModuleType.E_FORM
                || renderEform.getDemographicId() == null
                || !renderEform.getDemographicId().equals(metadata.getDemographicId())) {
            response.sendError(HttpServletResponse.SC_FORBIDDEN);
            return;
        }

        DigitalSignature digitalSignature = signatureManager.getDigitalSignature(signatureId);
        if (digitalSignature == null) {
            response.sendError(HttpServletResponse.SC_NOT_FOUND, "Signature not found");
            return;
        }

        byte[] image = digitalSignature.getSignatureImage();
        if (image == null || image.length == 0) {
            response.sendError(HttpServletResponse.SC_NOT_FOUND, "Signature image data is missing");
            return;
        }

        response.setContentType("image/jpeg");
        response.setContentLength(image.length);
        OutputStream out = response.getOutputStream();
        out.write(image);
        out.flush();
    }

    private static Integer parseStrictSignatureId(String rawSignatureId) {
        if (rawSignatureId == null || !DIGITS_ONLY.matcher(rawSignatureId).matches()) {
            return null;
        }
        try {
            return Integer.valueOf(Integer.parseInt(rawSignatureId));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    static boolean isSignatureReferencedByForm(int formDataId, String signatureIdDigits) {
        EFormValueDao valueDao = SpringUtils.getBean(EFormValueDao.class);
        List<EFormValue> values = valueDao == null ? null : valueDao.findByFormDataId(formDataId);
        if (values == null) {
            return false;
        }
        for (EFormValue value : values) {
            if (value == null || value.getVarValue() == null) {
                continue;
            }
            String text = "Letter".equals(value.getVarName())
                    ? EFormPdfLetterProcessor.decodeStoredLetter(value.getVarValue())
                    : value.getVarValue();
            Matcher matcher = SIGNATURE_ID_QUERY_REF.matcher(text);
            while (matcher.find()) {
                if (signatureIdDigits.equals(matcher.group(1))) {
                    return true;
                }
            }
        }
        return false;
    }
}
