/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.ResourceBundle;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresSignIn;
import io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil.ConsultationPreviewComposer.Preview;
import io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil.ConsultationRequestPersister.PreviewSignature;
import io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil.ConsultationWriteTargetResolver.Target;
import io.github.carlos_emr.carlos.managers.ConsultationPreviewSignatureOutcome;
import io.github.carlos_emr.carlos.managers.ConsultationSignatureService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import jakarta.persistence.PersistenceException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Controller;
import org.springframework.transaction.TransactionException;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;

/**
 * Prints a stored consultation request as its form shows it, with what the user has not saved.
 *
 * <p>The script of the form asks for it, so that the user stays in the form, and shows the PDF or the reason
 * why there is none. Nothing is stored but a signature that the user has just drawn.</p>
 *
 * @since 2026-12-31
 */
@Controller
public class ConsultationPrintPreviewController {

    private static final Logger logger = MiscUtils.getLogger();
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String EDIT_VERSION_HEADER = "X-Consultation-Version";
    private static final String REFUSED = "A print preview of this consultation could not be generated. \n\n";
    private static final String SIGNATURE_NOT_APPLIED =
            "The captured signature could not be saved and will not appear on the PDF.";

    private final SecurityInfoManager securityInfoManager;
    private final ConsultationSignatureService consultationSignatureService;
    private final ConsultationWriteTargetResolver targets;
    private final ConsultationRequestPersister requests;
    private final ConsultationPreviewComposer previews;

    /**
     * What became of the signature that the user drew.
     *
     * @param id its number, {@code null} if none was stored
     * @param warning what the user has to know about the PDF
     * @param refusal why there will be no PDF
     */
    private record Drawing(String id, String warning, String refusal) {
    }

    public ConsultationPrintPreviewController(SecurityInfoManager securityInfoManager,
                                              ConsultationSignatureService consultationSignatureService,
                                              ConsultationWriteTargetResolver targets,
                                              ConsultationRequestPersister requests,
                                              ConsultationPreviewComposer previews) {
        this.securityInfoManager = securityInfoManager;
        this.consultationSignatureService = consultationSignatureService;
        this.targets = targets;
        this.requests = requests;
        this.previews = previews;
    }

    @PostMapping("/encounter/RequestConsultationPrintPreview")
    @RequiresSignIn("checks _con for the patient, and that the user may open the record of the patient")
    public void preview(HttpServletRequest request, HttpServletResponse response,
                        @ModelAttribute ConsultationRequestForm form, LoggedInInfo user) {
        if (StringUtils.isBlank(form.requestId())) {
            write(response, Preview.failed(REFUSED + "Missing consultation request id."), null, null);
            return;
        }
        Target target = target(user, form);
        if (target.refusal() != null) {
            write(response, Preview.failed(REFUSED + target.refusal() + "."), null, null);
            return;
        }
        Drawing drawing = new Drawing(null, null, null);
        Preview preview;
        try {
            var signature = ConsultationSubmittedSignature.of(form, user, consultationSignatureService);
            if (signature.isDrawn()) {
                drawing = store(request, response, user, form, target, signature);
            } else {
                showSignature(request, user, form, signature);
            }
            if (drawing.refusal() == null) {
                // The PDF is to show what is in the form and not what is stored (issue #3721).
                request.setAttribute(ConsultationPreviewOverlay.PREVIEW_USES_UNSAVED_VALUES_ATTRIBUTE, Boolean.TRUE);
                preview = previews.compose(request, response, user, target.requestId(), target.demographicId());
            } else {
                preview = Preview.failed(drawing.refusal());
            }
        } catch (RuntimeException e) {
            // The texts of these exceptions can contain clinical text and the paths of attachments.
            logger.error("Consultation print preview failed ({})", LogSafe.exceptionTrace(e));
            preview = Preview.failed(ConsultationPreviewComposer.FAILED);
        }
        write(response, preview, warning(request, drawing.warning()), drawing.id());
    }

    /** A missing right gets the same answer as a request that does not exist. */
    private Target target(LoggedInInfo user, ConsultationRequestForm form) {
        try {
            Target target = targets.resolve(user, form);
            if (target.refusal() != null
                    || securityInfoManager.isAllowedAccessToPatientRecord(user, target.demographicId())) {
                return target;
            }
        } catch (SecurityException _) {
            logger.warn("Consultation print preview refused: the user may not write consultations of the patient");
        }
        return new Target(0, 0, Target.UNAVAILABLE);
    }

    private void showSignature(HttpServletRequest request, LoggedInInfo user, ConsultationRequestForm form,
                               ConsultationSubmittedSignature signature) {
        byte[] image = consultationSignatureService.resolvePreviewSignatureImage(user, false, signature.submitted(),
                StringUtils.trimToEmpty(form.newSignatureImg()), signature.providerNo());
        if (image != null && image.length > 0) {
            request.setAttribute(ConsultationSignatureService.SIGNATURE_IMAGE_OVERRIDE_ATTRIBUTE, image);
        }
    }

    /** The form gets the new version with the answer, because this change is its own. */
    private Drawing store(HttpServletRequest request, HttpServletResponse response, LoggedInInfo user,
                          ConsultationRequestForm form, Target target, ConsultationSubmittedSignature signature) {
        Optional<PreviewSignature> stored;
        try {
            stored = requests.storeForPreview(user, form, target, signature);
        } catch (DataAccessException | PersistenceException | TransactionException e) {
            logger.error("The signature drawn for a print preview could not be stored (requestId={}, provider={}): {}",
                    target.requestId(), LogSafe.sanitize(signature.providerNo()), LogSafe.exceptionTrace(e));
            return withoutSignature(request);
        }
        if (stored.isEmpty()) {
            response.setStatus(HttpServletResponse.SC_CONFLICT);
            return new Drawing(null, null, ResourceBundle.getBundle("oscarResources", request.getLocale())
                    .getString("consultation.editConflict.message"));
        }
        if (stored.get().version() != null) {
            response.setHeader(EDIT_VERSION_HEADER, stored.get().version());
        }
        ConsultationPreviewSignatureOutcome outcome = stored.get().outcome();
        return switch (outcome.status()) {
            case SAVED -> new Drawing(outcome.signatureId(), null, null);
            case NOT_CAPTURED -> new Drawing(null, null, null);
            case PERSIST_FAILED -> withoutSignature(request);
            case REQUEST_NOT_FOUND, DEMOGRAPHIC_MISMATCH -> new Drawing(null, null, REFUSED + Target.UNAVAILABLE + ".");
        };
    }

    /** The user gets the PDF all the same, but without an older signature that could be taken for the new one. */
    private static Drawing withoutSignature(HttpServletRequest request) {
        request.setAttribute(ConsultationSignatureService.SUPPRESS_SIGNATURE_ATTRIBUTE, Boolean.TRUE);
        return new Drawing(null, SIGNATURE_NOT_APPLIED, null);
    }

    /**
     * What the script says after the download: what became of the signature, then the attachments that the PDF
     * could not include (issue #4693).
     *
     * @return {@code null} when there is nothing to warn about
     */
    private static String warning(HttpServletRequest request, String signature) {
        List<String> warnings = new ArrayList<>();
        if (signature != null) {
            warnings.add(signature);
        }
        List<String> labs = names(request, ConsultationLabsNotIncluded.REQUEST_ATTRIBUTE);
        if (!labs.isEmpty()) {
            warnings.add(ConsultationLabsNotIncluded.previewWarning(labs, LocaleUtils.resolveBundleLocale(request)));
        }
        List<String> others = names(request, ConsultationAttachmentsNotIncluded.REQUEST_ATTRIBUTE);
        if (!others.isEmpty()) {
            warnings.add(ConsultationAttachmentsNotIncluded.previewWarning(others, LocaleUtils.resolveBundleLocale(request)));
        }
        return warnings.isEmpty() ? null : String.join("\n\n", warnings);
    }

    private static List<String> names(HttpServletRequest request, String attribute) {
        return request.getAttribute(attribute) instanceof List<?> names ? names.stream().map(String::valueOf).toList()
                : List.of();
    }

    /** Answers a failure to write with status 500 as long as that is possible: half an answer has status 200. */
    // FindSecBugs XSS_SERVLET: the answer is JSON.
    @SuppressFBWarnings(value = "XSS_SERVLET", justification = "the answer is JSON")
    private static void write(HttpServletResponse response, Preview preview, String warning, String signatureId) {
        ObjectNode answer = JSON.createObjectNode();
        answer.put("consultPDF", preview.pdf());
        answer.put("consultPDFName", preview.fileName());
        answer.put("errorMessage", preview.failure());
        answer.put("warningMessage", warning);
        answer.put("signatureImg", signatureId);
        try {
            if (!response.isCommitted()) {
                response.resetBuffer();
            }
            response.setCharacterEncoding("UTF-8");
            response.setContentType("application/json;charset=UTF-8");
            response.getWriter().write(answer.toString());
            response.getWriter().flush();
        } catch (IOException | IllegalStateException e) {
            logger.error("Unable to write consultation print preview JSON response ({})", LogSafe.exceptionTrace(e));
            if (!response.isCommitted()) {
                try {
                    response.sendError(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
                } catch (IOException | IllegalStateException failed) {
                    logger.error("Unable to send error response for consultation print preview ({})",
                            LogSafe.exceptionTrace(failed));
                }
            }
        }
    }
}
