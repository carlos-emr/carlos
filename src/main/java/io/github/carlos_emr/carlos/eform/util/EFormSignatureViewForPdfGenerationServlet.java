/**
 * Copyright (c) 2008-2012 Indivica Inc.
 * <p>
 * This software is made available under the terms of the
 * GNU General Public License, Version 2, 1991 (GPLv2).
 * License details are available via "indivica.ca/gplv2"
 * and "gnu.org/licenses/gpl-2.0.html".

 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.eform.util;

import java.io.BufferedOutputStream;
import java.io.IOException;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.commn.dao.EFormDataDao;
import io.github.carlos_emr.carlos.commn.dao.EFormValueDao;
import io.github.carlos_emr.carlos.commn.model.DigitalSignature;
import io.github.carlos_emr.carlos.commn.model.EFormData;
import io.github.carlos_emr.carlos.commn.model.EFormValue;
import io.github.carlos_emr.carlos.managers.DigitalSignatureManager;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;

/**
 * Streams stored digital-signature images — PHI — to the loopback browser PDF renderer while it
 * captures a saved eForm.
 *
 * <p>Contract: requests must originate from a loopback address (checked first) AND carry a live
 * render-scoped grant minted by {@link EFormRenderTokenService}; there is no session alternative
 * on this surface. The requested {@code digitalSignatureId} must be referenced by the stored
 * values of the grant's own eForm ({@code fdid} binding) — a pre-filter over attacker-editable
 * form text — AND the signature row must belong to the same patient as that eForm
 * ({@code DigitalSignature.demographicId} equals {@code EFormData.demographicId}), which is the
 * authoritative authorization: a crafted form value referencing another patient's signature id
 * is denied. Misses are deterministic 404s; a malformed id is a 400.</p>
 */
public final class EFormSignatureViewForPdfGenerationServlet extends HttpServlet {

    private static final Logger logger = MiscUtils.getLogger();

    /** Matches a {@code digitalSignatureId=<n>} reference in a stored eForm value's query string. */
    // Accept the reference as a first query parameter ("?digitalSignatureId="), a raw subsequent
    // parameter ("&digitalSignatureId="), or its HTML-escaped form ("&amp;digitalSignatureId=").
    // The "amp;" is scoped to the "&" branch only, so a malformed "?amp;digitalSignatureId=" (neither
    // a raw parameter nor a valid escape) is NOT accepted.
    private static final Pattern DIGITAL_SIGNATURE_ID_REFERENCE = Pattern.compile("(?:\\?|&(?:amp;)?)digitalSignatureId=(\\d+)");

    /**
     * Serves a stored signature only for the patient and eForm bound to a live render grant.
     * Unprovable or conflicting bindings fail closed before signature bytes are loaded.
     */
    @Override
    public final void doGet(HttpServletRequest request, HttpServletResponse response) throws ServletException, IOException {
        // ensure it's a local machine request... no one else should be calling this servlet.
        String remoteAddress = request.getRemoteAddr();
        logger.debug("EFormSignatureViewForPdfGenerationServlet request from : {}", io.github.carlos_emr.carlos.utility.LogSafe.sanitize(remoteAddress));

        if (!"127.0.0.1".equals(remoteAddress) && !"0:0:0:0:0:0:0:1".equals(remoteAddress) && !"::1".equals(remoteAddress)) {
            logger.warn("Unauthorised request made to EFormSignatureViewForPdfGenerationServlet from address : {}", io.github.carlos_emr.carlos.utility.LogSafe.sanitize(remoteAddress));
            response.sendError(HttpServletResponse.SC_FORBIDDEN);
            return;
        }

        // Digital signatures are PHI. The only live consumer is the server-side PDF renderer, whose
        // sessionless browser fetches signature images over loopback under a render-scoped grant
        // (minted only after an _eform privilege check, invalidated when the render finishes). Require
        // that grant so this loopback endpoint is no longer a bare, always-open enumeration surface
        // for any local process. The grant is carried only by the renderer capability cookie.
        EFormRenderTokenService.RenderGrant grant =
                EFormRendererRequestAuthorization.grantFromCookie(request);
        if (grant == null) {
            logger.warn("Rejected EFormSignatureViewForPdfGenerationServlet request lacking a valid render grant");
            // Handle the sendError IOException locally so it never escapes the servlet method.
            try {
                response.sendError(HttpServletResponse.SC_UNAUTHORIZED);
            } catch (IOException ioException) {
                logger.debug("Unable to send unauthorized response for EFormSignatureViewForPdfGenerationServlet", ioException);
            }
            return;
        }


        try {
            // get signature image by digitalSignatureId
            String signatureIdParam = request.getParameter("digitalSignatureId");
            if (signatureIdParam == null || !signatureIdParam.matches("\\d+")) {
                response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Invalid digitalSignatureId");
                return;
            }
            final int digitalSignatureId;
            try {
                digitalSignatureId = Integer.parseInt(signatureIdParam);
            } catch (NumberFormatException _) {
                // \d+ admits digit strings beyond Integer range; an over-range id is a bad request,
                // not a server error.
                response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Invalid digitalSignatureId");
                return;
            }
            // Bind the fetch to the render's own eForm: a grant is minted for one fdid, so it may only
            // retrieve a signature that eForm actually references. Without this, a valid render token
            // (or any local process holding one) could enumerate arbitrary signature ids and pull an
            // unrelated patient's signature image into the generated PDF.
            if (!isSignatureReferencedByEform(grant.fdid(), signatureIdParam, request.getContextPath())) {
                logger.warn("Rejected signature fetch for a digitalSignatureId not referenced by the render's eForm");
                response.sendError(HttpServletResponse.SC_FORBIDDEN);
                return;
            }
            // The stored-value reference above proves only that the form's TEXT mentions this id —
            // text a form-filling user controls. The authoritative binding is the demographic
            // comparison below: the signature row must belong to the same patient as the eForm
            // being rendered. Fail closed on any null (an unprovable binding must not stream PHI).
            EFormData renderEform = SpringUtils.getBean(EFormDataDao.class).findByFormDataId(grant.fdid());
            if (renderEform == null) {
                // Distinct from the mismatch below: the eForm row vanished between grant mint and
                // fetch (delete race) — an unprovable binding, not a merge-tooling symptom.
                if (logger.isWarnEnabled()) {
                    logger.warn("Rejected signature fetch: render eForm row no longer exists: fdid={}",
                            LogSafe.sanitize(String.valueOf(grant.fdid())));
                }
                response.sendError(HttpServletResponse.SC_FORBIDDEN);
                return;
            }
            Integer renderDemographic = renderEform.getDemographicId();
			DigitalSignatureManager digitalSignatureManager = SpringUtils.getBean(DigitalSignatureManager.class);
			DigitalSignature metadata = digitalSignatureManager.getDigitalSignatureMetadata(digitalSignatureId);
			if (metadata == null) {
				if (logger.isWarnEnabled()) {
					logger.warn("Rejected signature fetch: no readable signature metadata for render eForm: fdid={}",
							LogSafe.sanitize(String.valueOf(grant.fdid())));
				}
				response.sendError(HttpServletResponse.SC_NOT_FOUND);
				return;
			}
			if (metadata.getModuleType() != io.github.carlos_emr.carlos.commn.model.enumerator.ModuleType.E_FORM
					|| renderDemographic == null || !renderDemographic.equals(metadata.getDemographicId())) {
				if (logger.isWarnEnabled()) {
					logger.warn("Rejected signature fetch: signature module or patient does not match render eForm: fdid={}",
							LogSafe.sanitize(String.valueOf(grant.fdid())));
				}
				response.sendError(HttpServletResponse.SC_FORBIDDEN);
				return;
			}
			DigitalSignature digitalSignature = digitalSignatureManager
					.getDigitalSignature(digitalSignatureId);
            if (digitalSignature != null) {
                //renderImage(response, digitalSignature.getSignatureImage(), "jpeg");

                byte[] image = digitalSignature.getSignatureImage();
                // length == 0 as well as null. An empty blob set Content-Length: 0 and committed a
                // 200 with no body — which is exactly the "falling through to an empty 200" this
                // file's own comment below refuses to do, and it bypasses the decrypt-failure
                // defence in DigitalSignatureManagerImpl, which nulls undecryptable bytes SO THAT
                // this branch 404s. A zero-length blob never enters that catch, so looksLikeImage
                // never runs. The renderer's naturalWidth check only covers the first
                // #signatureDisplay img, so a signature referenced from letter content — precisely
                // what this servlet serves — had no other detector.
                if (image == null || image.length == 0) {
                    // Referenced signature row exists but carries no image bytes. No id in the message
                    // (signatures are PHI); a blank signature in a PDF is now traceable to this branch.
                    logger.debug("eForm signature fetch: referenced signature has no image data (404)");
                    response.sendError(HttpServletResponse.SC_NOT_FOUND, "Signature image data is missing");
                    return;
                }
                String imageType = "jpeg";
                response.setContentType("image/" + imageType);
                response.setContentLength(image.length);
                BufferedOutputStream bos = new BufferedOutputStream(response.getOutputStream());
                bos.write(image); // nosemgrep: java.lang.security.audit.xss.no-direct-response-writer.no-direct-response-writer -- image/jpeg binary write
                bos.flush();

                // only image.length is logged, not image content or request text.
                // nosemgrep: carlos.crlf-injection-logs
                logger.debug("Streamed eForm signature image to render browser ({} bytes)", image.length);
                return;
            }
            // The id is referenced by the render's eForm but no signature row exists for it (e.g. the
            // signature was deleted). Fail deterministically with 404 rather than falling through to an
            // empty 200, so the renderer sees a clear missing-resource result and logs are unambiguous.
            response.sendError(HttpServletResponse.SC_NOT_FOUND, "Signature not found");
        } catch (IOException e) {
            throw e;
        } catch (Exception e) {
            // Same redaction contract as the renderer and render-page servlet: this route's
            // request URL carries the live render token, and container/machinery exceptions can
            // embed the request URI — log the type, a redacted message, and a frame-only stack
            // summary, never the raw throwable.
            logger.error("Unexpected error in EFormSignatureViewForPdfGenerationServlet: type={} error={} at={}",
                    e.getClass().getName(), RenderLogRedaction.redactUrls(String.valueOf(e.getMessage())),
                    RenderLogRedaction.stackSummary(e));
            if (!response.isCommitted()) {
                response.sendError(HttpServletResponse.SC_INTERNAL_SERVER_ERROR,
                    "An internal error occurred. Please try again or contact your system administrator.");
            }
        }
    }

    /**
     * Returns true when the saved eForm identified by {@code fdid} references {@code signatureId} in
     * any of its stored values. This binds the render-scoped grant to the eForm it was minted for:
     * the renderer only ever embeds signatures the form itself declares (in its {@code signatureValue}
     * or letter content), so authorizing exactly that set prevents a crafted form from fetching an
     * unrelated signature. The comparison is on the numeric string so an unbounded stored id cannot
     * throw while parsing.
     */
    static boolean isSignatureReferencedByEform(int fdid, String signatureId, String contextPath) {
        EFormValueDao eFormValueDao = SpringUtils.getBean(EFormValueDao.class);
        List<EFormValue> storedValues = eFormValueDao.findByFormDataId(fdid);
        if (storedValues == null) {
            // Fail closed: an absent value set cannot reference the requested signature, so a null
            // return denies the fetch rather than throwing an NPE that would surface as a 500.
            return false;
        }
        for (EFormValue value : storedValues) {
            String stored = value.getVarValue();
            if (stored == null) {
                continue;
            }
            if ("signatureValue".equals(value.getVarName())) {
                // A pad is a single reference. Reuse the composer's parser so an encoded id
                // grants only the requested image, and duplicate ids grant neither.
                var pad = EFormRenderPdfHtmlComposer.resolvePdfSignature(stored, contextPath);
                if (pad != null && signatureId.equals(pad.id())) {
                    return true;
                }
                continue;
            }
            if ("Letter".equals(value.getVarName())) {
                if (EFormRenderPdfHtmlComposer.letterReferencesSignature(stored, contextPath, signatureId)) {
                    return true;
                }
                continue;
            }
            Matcher matcher = DIGITAL_SIGNATURE_ID_REFERENCE.matcher(stored);
            while (matcher.find()) {
                if (signatureId.equals(matcher.group(1))) {
                    return true;
                }
            }
        }
        return false;
    }
}
