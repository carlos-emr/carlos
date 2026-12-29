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
 */
package io.github.carlos_emr.carlos.signature.action;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.io.PrintWriter;

import org.owasp.encoder.Encode;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

import com.google.common.base.Ascii;
import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.model.DigitalSignature;
import io.github.carlos_emr.carlos.commn.model.enumerator.ModuleType;
import io.github.carlos_emr.carlos.managers.DigitalSignatureManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.DigitalSignatureUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;

/**
 * POST-only endpoint that receives a Base64-encoded signature image (IPAD
 * branch) or raw-stream upload, writes it to a temp file, and optionally
 * persists the signature record to the database via
 * {@link DigitalSignatureManager#processAndSaveDigitalSignature}.
 *
 * <p>Replaces the scriptlet in the former
 * {@code /signature_pad/uploadSignature.jsp}. Preserves the JSP's
 * HTML-fragment response contract — writes
 * {@code <input type="hidden" name="signatureId" value="…"/>} so existing
 * iframe-scraping JS callers continue to work without modification.
 *
 * <p>Requires POST and patient write access for the issued module. The opaque token
 * is looked up in the issuing session. It never identifies a file on disk.
 *
 * <p><b>Response contract:</b>
 * <ul>
 *   <li>405 — non-POST method</li>
 *   <li>400 — missing/non-alphanumeric {@code signatureKey}, or malformed
 *       {@code demographicNo} when {@code saveToDB=true}</li>
 *   <li>400 — malformed {@code data:} URI or non-Base64 {@code signatureImage}
 *       on the IPAD branch</li>
 *   <li>413 — raw-stream upload exceeds {@value #MAX_UPLOAD_BYTES} bytes</li>
 *   <li>500 "Upload failed" — I/O error writing the temp file</li>
 *   <li>500 "Save failed" — DB persistence failed after a successful upload
 *       (null return or propagated exception from
 *       {@link DigitalSignatureManager#processAndSaveDigitalSignature})</li>
 *   <li>200 — HTML fragment with hidden {@code signatureId} input</li>
 * </ul>
 * Partial temp files from rejected uploads and orphaned temp files from
 * failed persistence are deleted before returning.
 */
@PageController
public final class SaveSignatureUploadController extends PageSupport {

    private final SecurityInfoManager securityInfoManager;
    private final DigitalSignatureManager digitalSignatureManager;

    public SaveSignatureUploadController(SecurityInfoManager securityInfoManager,
            DigitalSignatureManager digitalSignatureManager) {
        this.securityInfoManager = securityInfoManager;
        this.digitalSignatureManager = digitalSignatureManager;
    }

    @RequestMapping(path = "/signature_pad/SaveSignatureUpload", method = {RequestMethod.GET, RequestMethod.POST})
    public String execute() throws Exception {
        HttpServletRequest request = CurrentRequest.getRequest();
        HttpServletResponse response = CurrentRequest.getResponse();

        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (loggedInInfo == null) {
            MiscUtils.getLogger().warn("Denied SaveSignatureUpload: no session");
            throw new SecurityException("No authenticated provider");
        }
        if (!"POST".equalsIgnoreCase(request.getMethod())) {
            response.setHeader("Allow", "POST");
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }

        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_con", "w", (String) null)
                && !securityInfoManager.hasPrivilege(loggedInInfo, "_rx", "w", (String) null)
                && !securityInfoManager.hasPrivilege(loggedInInfo, "_eform", "w", (String) null)) {
            response.sendError(HttpServletResponse.SC_FORBIDDEN);
            return NONE;
        }
        String signatureId = "";
        String signatureKey = request.getParameter(DigitalSignatureUtils.SIGNATURE_REQUEST_ID_KEY);
        if (signatureKey != null && !signatureKey.matches("[a-zA-Z0-9]+")) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Invalid signature key");
            return NONE;
        }

        if (signatureKey == null) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Missing signature key");
            return NONE;
        }

        var session = request.getSession(false);
        var capture = DigitalSignatureUtils.forUpload(session, loggedInInfo.getLoggedInProviderNo(), signatureKey);
        if (capture == null) {
            response.sendError(HttpServletResponse.SC_FORBIDDEN);
            return NONE;
        }
        if (!capture.beginUpload()) {
            response.sendError(HttpServletResponse.SC_CONFLICT);
            return NONE;
        }
        boolean keepForPreview = false;
        try {
            String uploadSource = request.getParameter("source");
            if ("cancel".equals(uploadSource)) {
                response.setStatus(HttpServletResponse.SC_NO_CONTENT);
                return NONE;
            }
            String declaredModule = request.getParameter(ModuleType.class.getSimpleName());
            if (!capture.writable(loggedInInfo, securityInfoManager)
                    || (declaredModule != null && capture.module() != ModuleType.getByName(declaredModule))) {
                response.sendError(HttpServletResponse.SC_FORBIDDEN);
                return NONE;
            }
            boolean saveToDB = "true".equals(request.getParameter("saveToDB"));
            String demographic = request.getParameter("demographicNo");
            if (saveToDB || (demographic != null && !demographic.isEmpty())) {
                Integer patient = patientNumber(demographic);
                if (patient == null) {
                    response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Invalid demographicNo");
                    return NONE;
                }
                if (capture.patient() != patient) {
                    response.sendError(HttpServletResponse.SC_FORBIDDEN);
                    return NONE;
                }
            }
            String imageString = request.getParameter("signatureImage");
            byte[] data;
            if (uploadSource != null && Ascii.equalsIgnoreCase("IPAD", uploadSource)) {
                if (imageString == null || imageString.isEmpty()) {
                    response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Missing signatureImage");
                    return NONE;
                }
                String encoded = imageString.substring(imageString.indexOf(',') + 1);
                if (encoded.length() > MAX_BASE64_CHARS) {
                    response.sendError(HttpServletResponse.SC_REQUEST_ENTITY_TOO_LARGE);
                    return NONE;
                }
                try {
                    data = java.util.Base64.getDecoder().decode(encoded);
                } catch (IllegalArgumentException e) {
                    response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Invalid image data");
                    return NONE;
                }
            } else if (uploadSource == null) {
                try (var stream = request.getInputStream()) {
                    data = stream.readNBytes(MAX_UPLOAD_BYTES + 1);
                }
            } else {
                response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Unknown source");
                return NONE;
            }
            if (data.length == 0) {
                response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Invalid image data");
                return NONE;
            }
            if (data.length > MAX_UPLOAD_BYTES) {
                response.sendError(HttpServletResponse.SC_REQUEST_ENTITY_TOO_LARGE);
                return NONE;
            }
            if (saveToDB) {
                // The next drawing needs a different token. On persistence failure the pad
                // retains its canvas and can retry with this replacement as well.
                response.setHeader("X-Carlos-Next-Signature", DigitalSignatureUtils.issue(session,
                        loggedInInfo.getLoggedInProviderNo(), capture.module(), capture.patient()));
                Integer saved;
                try {
                    saved = capture.savedId(data);
                } catch (IllegalArgumentException conflict) {
                    response.sendError(HttpServletResponse.SC_CONFLICT);
                    return NONE;
                }
                if (saved == null) {
                    capture.write(data);
                    DigitalSignature signature = digitalSignatureManager
                            .processAndSaveDigitalSignature(loggedInInfo, signatureKey, capture.patient(), capture.module());
                    if (signature == null || signature.getId() == null) {
                        response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
                        return NONE;
                    }
                    saved = signature.getId();
                    capture.remember(data, saved);
                }
                signatureId = saved.toString();
            } else {
                capture.write(data);
                keepForPreview = true;
            }
        } catch (IOException | RuntimeException e) {
            MiscUtils.getLogger().error("Signature processing failed ({})", e.getClass().getSimpleName());
            response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
            return NONE;
        } finally {
            if (!keepForPreview) capture.discard();
            capture.endUpload();
        }

        response.setStatus(HttpServletResponse.SC_OK);

        // Preserve the JSP's HTML-fragment response contract so existing
        // iframe-scraping JS callers continue to work unchanged. signatureId
        // is a numeric DB id; encode for the HTML attribute context as
        // defence-in-depth if that type ever widens.
        response.setContentType("text/html;charset=UTF-8");
        try (PrintWriter out = response.getWriter()) {
            out.write("<input type=\"hidden\" name=\"signatureId\" value=\"");
            out.write(Encode.forHtmlAttribute(signatureId));
            out.write("\"/>");
        }
        return NONE;
    }

    private static Integer patientNumber(String value) {
        try {
            int number = Integer.parseInt(value);
            return number > 0 ? number : null;
        } catch (NumberFormatException invalid) {
            return null;
        }
    }

    private static final int MAX_UPLOAD_BYTES = DigitalSignatureUtils.MAX_UPLOAD_BYTES;
    private static final int MAX_BASE64_CHARS = ((MAX_UPLOAD_BYTES + 2) / 3) * 4;
}
