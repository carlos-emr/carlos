/**
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (c) 2023. Magenta Health. All Rights Reserved.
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
 * This software was written for
 * Magenta Health
 * Toronto, Ontario, Canada
 */
package io.github.carlos_emr.carlos.documentManager.actions;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.RequestParam;

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresSignIn;
import io.github.carlos_emr.carlos.commn.dao.EFormDataDao;
import io.github.carlos_emr.carlos.commn.model.EFormData;
import io.github.carlos_emr.carlos.documentManager.DocumentAttachmentManager;
import io.github.carlos_emr.carlos.eform.SavedEFormAccess;
import io.github.carlos_emr.carlos.eform.util.EFormRenderApproval;
import io.github.carlos_emr.carlos.eform.util.EFormRenderApprovalService;
import io.github.carlos_emr.carlos.eform.util.EFormRenderApprovalService.Operation;
import io.github.carlos_emr.carlos.eform.util.EFormRenderCompletenessReport;
import io.github.carlos_emr.carlos.eform.util.EFormRenderMessage;
import io.github.carlos_emr.carlos.managers.EformDataManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.EformContentUnavailableException;
import io.github.carlos_emr.carlos.utility.EformTextOverflowException;
import io.github.carlos_emr.carlos.utility.JsonResponseWriter;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PDFGenerationException;

/**
 * Shows a saved eForm as a PDF before it is attached. The answer is JSON like that of {@link AttachmentPreviewController}.
 *
 * <p>An eForm is drawn by a browser on the server. If the result is not complete, the user is told what is missing and
 * can approve exactly that: the page then asks again with the approval that came with the answer.</p>
 *
 * @since 2026-12-31
 */
@Controller
public class EFormPreviewController {
    private static final Logger logger = MiscUtils.getLogger();

    private static final int SECONDS_UNTIL_NEXT_TRY = 2;

    private final SecurityInfoManager rights;
    private final DocumentAttachmentManager attachments;
    private final EFormRenderApprovalService approvals;
    private final EFormDataDao eForms;

    public EFormPreviewController(SecurityInfoManager rights, DocumentAttachmentManager attachments,
            EFormRenderApprovalService approvals, EFormDataDao eForms) {
        this.rights = rights;
        this.attachments = attachments;
        this.approvals = approvals;
        this.eForms = eForms;
    }

    /** @param renderApproval the approval of an earlier answer. It can be used once. */
    @GetOrPostMapping("/previewEForm")
    @RequiresSignIn("checks _eform and the record of the patient")
    public void preview(@RequestParam int eFormId, @RequestParam int demographicNo,
            @RequestParam(required = false) String renderApproval, LoggedInInfo user, HttpServletRequest request,
            HttpServletResponse response) throws IOException {
        if (renderApproval != null && !"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST");
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return;
        }
        String patient = String.valueOf(demographicNo);
        requireEFormOfPatient(user, eFormId, demographicNo);
        EFormRenderApproval approval =
                approvals.consume(request, user, eFormId, patient, Operation.PREVIEW, renderApproval);
        if (renderApproval != null && approval == null) {
            JsonResponseWriter.write(response, HttpServletResponse.SC_FORBIDDEN, message("eform_approval_invalid",
                    EFormRenderMessage.PREVIEW_APPROVAL_INVALID, request));
            return;
        }

        ObjectNode answer;
        EformDataManager.EformPdfRender rendered = null;
        try {
            rendered = attachments.renderEform(user, eFormId, approval);
            answer = JsonNodeFactory.instance.objectNode()
                    .put("base64Data", attachments.convertPDFToBase64(rendered.path()));
            // Something that the user should know, but that does not keep the document back.
            if (rendered.completeness() != null && rendered.completeness().advisoryIssueCount() > 0) {
                answer.put("advisoryIssues", rendered.completeness().advisoryIssueCount());
            }
        } catch (EformContentUnavailableException e) {
            logger.warn("eForm preview incomplete: offering exact-issue approval (issues={})", e.getIssueCount());
            String token = approvals.issue(request, user, eFormId, patient, Operation.PREVIEW, e.getReport(), approval,
                    e.getFdid());
            answer = missingContent(e, token, request);
        } catch (PDFGenerationException e) {
            if (e.isRetryable()) {
                sendBusy(response, request,
                        approvals.reissueAfterCapacity(request, user, eFormId, patient, Operation.PREVIEW, approval));
                return;
            }
            // The renderer writes this message for the administrator, without patient data.
            logger.error("Error occurred while rendering eForm {}. {} {}", eFormId,
                    LogSafe.sanitize(e.getMessage(), 500), LogSafe.exceptionTrace(e));
            answer = e instanceof EformTextOverflowException
                    ? message("eform_text_overflow", EFormRenderMessage.TEXT_OVERFLOW, request)
                    : message("eform_render_failed", EFormRenderMessage.PREVIEW_RENDER_FAILED, request);
        } finally {
            delete(rendered == null ? null : rendered.path());
        }
        JsonResponseWriter.write(response, answer);
    }

    private void requireEFormOfPatient(LoggedInInfo user, int eFormId, Integer demographicNo) {
        if (!rights.hasPrivilege(user, "_eform", SecurityInfoManager.READ, String.valueOf(demographicNo))) {
            throw new SecurityException("missing required sec object (_eform)");
        }
        if (demographicNo <= 0 || !rights.isAllowedAccessToPatientRecord(user, demographicNo)) {
            throw new SecurityException("Patient record access denied");
        }
        EFormData eForm = eForms.find(eFormId);
        if (eForm == null || !demographicNo.equals(eForm.getDemographicId())) {
            throw new SecurityException("eForm does not match demographic");
        }
        SavedEFormAccess.requireRole(rights, user, eForm);
    }

    private static void delete(Path pdf) {
        try {
            if (pdf != null) {
                Files.deleteIfExists(pdf);
            }
        } catch (IOException failure) {
            logger.warn("Could not delete a temporary eForm preview PDF:{}", LogSafe.exceptionTrace(failure));
        }
    }

    private static ObjectNode message(String code, EFormRenderMessage message, HttpServletRequest request) {
        return JsonNodeFactory.instance.objectNode()
                .put("errorCode", code)
                .put("errorMessage", message.text(request));
    }

    /** Only when no rendering has begun: the page then sends the same request again without asking the user. */
    private static void sendBusy(HttpServletResponse response, HttpServletRequest request, String approval)
            throws IOException {
        response.setHeader("Retry-After", String.valueOf(SECONDS_UNTIL_NEXT_TRY));
        response.setHeader("Cache-Control", "no-store");
        JsonResponseWriter.write(response, HttpServletResponse.SC_SERVICE_UNAVAILABLE,
                message("eform_render_busy", EFormRenderMessage.PREVIEW_RENDER_BUSY, request)
                        .put("retryable", true)
                        .put("retryAfterSeconds", SECONDS_UNTIL_NEXT_TRY)
                        .put("renderApproval", approval));
    }

    /**
     * Everything that the report counts must be in the answer: the approval holds for the complete list, and the user
     * must see what they approve.
     */
    private static ObjectNode missingContent(EformContentUnavailableException missing, String approval,
            HttpServletRequest request) {
        EFormRenderCompletenessReport report = missing.getReport();
        ObjectNode answer = message("eform_missing_content", EFormRenderMessage.PREVIEW_MISSING_CONTENT, request)
                .put("missingContent", true)
                .put("renderApproval", approval)
                .put("failedContentResources", report.failedContentResources())
                .put("excludedContentElements", report.excludedContentElements())
                .put("signatureMissing", report.signatureMissing())
                .put("providerStampMissing", report.providerStampMissing())
                .put("timerCompatibilityFailure", report.timerCompatibilityFailure())
                .put("severeConsoleErrors", report.severeConsoleErrors())
                .put("containedInteractions", report.containedInteractions())
                .put("decorativeExcludedElements", report.decorativeExcludedElements())
                .put("stabilizationCapped", report.stabilizationCapped())
                .put("labDecisionSupportStubbed", report.labDecisionSupportStubbed());
        // The kind and the place of each script error, without patient data. The approval does not depend on them.
        ArrayNode details = answer.putArray("severeConsoleErrorDetails");
        if (missing.getSevereConsoleDetails() != null) {
            missing.getSevereConsoleDetails().forEach(details::add);
        }
        return answer;
    }
}
