/**
 * Copyright (c) 2015-2019. The Pharmacists Clinic, Faculty of Pharmaceutical Sciences, University of British Columbia. All Rights Reserved.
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
 * The Pharmacists Clinic
 * Faculty of Pharmaceutical Sciences
 * University of British Columbia
 * Vancouver, British Columbia, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 *
 * Split off from FaxController.java.
 */
package io.github.carlos_emr.carlos.fax.action;

import java.io.IOException;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.logging.log4j.Logger;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.carlos.commn.dao.EFormDataDao;
import io.github.carlos_emr.carlos.commn.model.EFormData;
import io.github.carlos_emr.carlos.documentManager.DocumentAttachmentManager;
import io.github.carlos_emr.carlos.eform.util.EFormRenderApprovalService;
import io.github.carlos_emr.carlos.eform.util.EFormRenderMessage;
import io.github.carlos_emr.carlos.managers.EformDataManager.EformPdfRender;
import io.github.carlos_emr.carlos.managers.FaxManager.TransactionType;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PDFGenerationException;

/**
 * Makes the PDF of a saved eForm with its attachments, or of a stored document, and stages it for the session.
 *
 * @since 2026-12-31
 */
@Service
public class FaxPreparationService {

    private static final Logger LOGGER = MiscUtils.getLogger();

    private final SecurityInfoManager rights;
    private final FaxSourceService sources;
    private final EFormDataDao eforms;
    private final DocumentAttachmentManager attachments;
    private final EFormRenderApprovalService approvals;

    public FaxPreparationService(SecurityInfoManager rights, FaxSourceService sources, EFormDataDao eforms,
            DocumentAttachmentManager attachments, EFormRenderApprovalService approvals) {
        this.rights = rights;
        this.sources = sources;
        this.eforms = eforms;
        this.attachments = attachments;
        this.approvals = approvals;
    }

    /**
     * @throws SecurityException       if the user may not read the record, or it belongs to another patient
     * @throws ResponseStatusException if there is no such record, or its kind has pages of its own for faxing
     * @throws IOException             if the document cannot be copied
     */
    public FaxPreparation prepare(LoggedInInfo user, FaxPreparationForm form, HttpServletRequest request,
            HttpServletResponse response) throws IOException {
        return switch (form.transactionType()) {
            case EFORM -> prepareEForm(user, form, request, response);
            case DOCUMENT -> prepareDocument(user, form, request);
            case CONSULTATION, FORM, RX -> throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        };
    }

    private FaxPreparation prepareDocument(LoggedInInfo user, FaxPreparationForm form, HttpServletRequest request)
            throws IOException {
        int number = form.transactionId();
        FaxSourceService.StagedDocument copy = sources.stageDocument(user, number, form.demographicNo());
        return ready(request, copy.file(),
                FaxPreviewClaim.of(user, TransactionType.DOCUMENT, number, copy.demographicNo()));
    }

    private FaxPreparation prepareEForm(LoggedInInfo user, FaxPreparationForm form, HttpServletRequest request,
            HttpServletResponse response) {
        if (form.demographicNo() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        int number = form.transactionId();
        String patient = String.valueOf(form.demographicNo());
        try {
            requireReadable(user, number, form.demographicNo());
        } catch (SecurityException | ResponseStatusException refused) {
            // An incomplete PDF that waits for approval goes too: nobody can approve it any more.
            approvals.cancelStagedFaxPreview(request, user, number, patient, form.renderApproval());
            throw refused;
        }
        FaxPreviewClaim claim =
                FaxPreviewClaim.of(user, TransactionType.EFORM, form.transactionId(), form.demographicNo());
        EFormRenderApprovalService.StagedFaxPreview approved =
                approvals.consumeStagedFaxPreview(request, user, number, patient, form.renderApproval());
        if (approved != null) {
            // The form can have got another patient while the approval was taken.
            if (!sources.isStillOfPatient(claim)) {
                StagedFaxFile.discard(approved.path());
                throw new FaxRefusedException("The eForm changed while its fax preview was being approved.");
            }
            return ready(request, approved.path(), claim);
        }
        if (form.renderApproval() != null) {
            throw new FaxRefusedException(
                    "The incomplete-render approval is no longer available. Prepare the fax again.");
        }
        return draw(user, form, claim, request, response);
    }

    private void requireReadable(LoggedInInfo user, int number, Integer patient) {
        EFormData eform = eforms.find(number);
        if (eform == null || eform.getDemographicId() == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        if (!eform.getDemographicId().equals(patient)) {
            throw new FaxRefusedException("The eForm no longer belongs to this patient");
        }
        if (!rights.hasPrivilege(user, "_eform", SecurityInfoManager.READ, String.valueOf(patient))) {
            throw new SecurityException("missing required sec object (_eform)");
        }
        if (!rights.isAllowedAccessToPatientRecord(user, patient)) {
            throw new SecurityException("Unauthorized access to patient record");
        }
    }

    private FaxPreparation draw(LoggedInInfo user, FaxPreparationForm form, FaxPreviewClaim claim,
            HttpServletRequest request, HttpServletResponse response) {
        int number = form.transactionId();
        String patient = String.valueOf(form.demographicNo());
        // The renderer takes the form and its patient from here.
        request.setAttribute("fdid", String.valueOf(number));
        request.setAttribute("demographicId", patient);
        EformPdfRender packet;
        try {
            packet = attachments.stageEFormPacketForFaxPreview(request, response,
                    approvals.stagedFaxPreviewApproval(request, user, number, patient));
        } catch (PDFGenerationException failure) {
            if (failure.isRetryable()) {
                return new FaxPreparation.Busy(fields(form));
            }
            LOGGER.error("The PDF of an eForm could not be made for a fax:{}", LogSafe.exceptionTrace(failure));
            return new FaxPreparation.Failed(EFormRenderMessage.withOverflowAdvice(request,
                    EFormRenderMessage.FAX_NOT_PREPARED.text(request), failure));
        }
        if (packet.completeness().hasBlockingOmissions()) {
            return new FaxPreparation.Incomplete(askForApproval(user, number, patient, packet, request), packet);
        }
        return ready(request, packet.path(), claim);
    }

    private String askForApproval(LoggedInInfo user, int number, String patient, EformPdfRender packet,
            HttpServletRequest request) {
        boolean handedOver = false;
        try {
            String approval = approvals.issueStagedFaxPreview(request, user, number, patient, packet.formCompleteness(),
                    packet.completeness().advisoryIssueCount(), packet.path());
            handedOver = true;
            return approval;
        } finally {
            if (!handedOver) {
                StagedFaxFile.discard(packet.path());
            }
        }
    }

    private static Map<String, String> fields(FaxPreparationForm form) {
        Map<String, String> fields = new LinkedHashMap<>();
        fields.put("transactionType", form.transactionType().name());
        fields.put("transactionId", String.valueOf(form.transactionId()));
        fields.put("demographicNo", String.valueOf(form.demographicNo()));
        fields.put("recipient", form.recipient());
        fields.put("recipientFaxNumber", form.recipientFaxNumber());
        fields.put("letterheadFax", form.letterheadFax());
        fields.values().removeIf(value -> value == null);
        return fields;
    }

    private static FaxPreparation ready(HttpServletRequest request, Path file, FaxPreviewClaim claim) {
        boolean handedOver = false;
        try {
            FaxPreviewClaims.issue(request.getSession(), file.toString(), claim);
            handedOver = true;
            return new FaxPreparation.Ready(file.toString(), claim.demographicNo());
        } finally {
            if (!handedOver) {
                StagedFaxFile.discard(file);
            }
        }
    }
}
