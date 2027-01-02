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
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.ResourceBundle;
import java.util.Set;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresSignIn;
import io.github.carlos_emr.carlos.commn.dao.ContactDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicContactDao;
import io.github.carlos_emr.carlos.commn.dao.ProfessionalSpecialistDao;
import io.github.carlos_emr.carlos.documentManager.DocumentAttachmentManager;
import io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil.ConsultationPreviewComposer.Preview;
import io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil.ConsultationRequestPersister.Saved;
import io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil.ConsultationRequestPersister.Submission;
import io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil.ConsultationWriteTargetResolver.Target;
import io.github.carlos_emr.carlos.fax.core.FaxRecipient;
import io.github.carlos_emr.carlos.managers.ConsultationSignatureService;
import io.github.carlos_emr.carlos.managers.FaxManager;
import io.github.carlos_emr.carlos.managers.FaxManager.TransactionType;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;

/**
 * Stores what the form of a consultation request sends, and then confirms it, shows the letter or goes on to the
 * cover page of a fax.
 *
 * <p>Where {@code ENABLE_HEALTH_CARE_TEAM_IN_CONSULTATION_REQUESTS} is on, the consultant is a member of the
 * health care team of the patient; otherwise it is a specialist of the directory.</p>
 *
 * @since 2003-07-21
 */
@Controller
@RequiresSignIn("checks _con for the patient, and _fax when the request is to be faxed")
public class ConsultationRequestController {

    private static final Logger logger = MiscUtils.getLogger();
    private static final ObjectMapper JSON = new ObjectMapper();

    private static final String FORM_AGAIN = "forward:/encounter/ViewRequest?error=true";
    /** The numbers under which the page of confirmation knows what was done. */
    private static final String CHANGED = "1";
    private static final String CREATED = "2";
    private static final String ATTR_SIGNATURE_NOT_APPLIED = "signatureNotApplied";
    private static final String ATTR_ERROR_MESSAGE = "errorMessage";
    private static final String ATTACHMENTS_NOT_VERIFIED =
            "One or more attachments could not be verified for this patient. Please re-open the consultation from the patient's chart and attach the documents again.";

    private final SecurityInfoManager securityInfoManager;
    private final ConsultationSignatureService consultationSignatureService;
    private final DocumentAttachmentManager documentAttachmentManager;
    private final ProfessionalSpecialistDao professionalSpecialistDao;
    private final DemographicContactDao demographicContactDao;
    private final ContactDao contactDao;
    private final FaxManager faxManager;
    private final ConsultationFaxCoverAttachmentsLoader faxCoverAttachments;
    private final ConsultationWriteTargetResolver targets;
    private final ConsultationRequestPersister requests;
    private final ConsultationPreviewComposer previews;
    private final CarlosConfirmConsultationViewModelAssembler confirmConsultation;

    /** What the user wants to see once the request is stored. */
    private enum FollowUp { CONFIRMATION, PRINT_PREVIEW, FAX }

    public ConsultationRequestController(SecurityInfoManager securityInfoManager,
                                         ConsultationSignatureService consultationSignatureService,
                                         DocumentAttachmentManager documentAttachmentManager,
                                         ProfessionalSpecialistDao professionalSpecialistDao,
                                         DemographicContactDao demographicContactDao, ContactDao contactDao,
                                         FaxManager faxManager,
                                         ConsultationFaxCoverAttachmentsLoader faxCoverAttachments,
                                         ConsultationWriteTargetResolver targets, ConsultationRequestPersister requests,
                                         ConsultationPreviewComposer previews,
                                         CarlosConfirmConsultationViewModelAssembler confirmConsultation) {
        this.securityInfoManager = securityInfoManager;
        this.consultationSignatureService = consultationSignatureService;
        this.documentAttachmentManager = documentAttachmentManager;
        this.professionalSpecialistDao = professionalSpecialistDao;
        this.demographicContactDao = demographicContactDao;
        this.contactDao = contactDao;
        this.faxManager = faxManager;
        this.faxCoverAttachments = faxCoverAttachments;
        this.targets = targets;
        this.requests = requests;
        this.previews = previews;
        this.confirmConsultation = confirmConsultation;
    }

    @PostMapping("/encounter/RequestConsultationCreate")
    public String create(HttpServletRequest request, HttpServletResponse response,
                         @ModelAttribute ConsultationRequestForm form, LoggedInInfo user, PageMessages messages)
            throws IOException {
        return storeNew(request, response, form, user, messages, FollowUp.CONFIRMATION);
    }

    @PostMapping("/encounter/RequestConsultationCreateAndPrintPreview")
    public String createAndPrintPreview(HttpServletRequest request, HttpServletResponse response,
                                        @ModelAttribute ConsultationRequestForm form, LoggedInInfo user,
                                        PageMessages messages) throws IOException {
        return storeNew(request, response, form, user, messages, FollowUp.PRINT_PREVIEW);
    }

    @PostMapping("/encounter/RequestConsultationCreateAndFax")
    public String createAndFax(HttpServletRequest request, HttpServletResponse response,
                               @ModelAttribute ConsultationRequestForm form, LoggedInInfo user, PageMessages messages)
            throws IOException {
        requireFax(user);
        return storeNew(request, response, form, user, messages, FollowUp.FAX);
    }

    @PostMapping("/encounter/RequestConsultationUpdate")
    public String update(HttpServletRequest request, HttpServletResponse response,
                         @ModelAttribute ConsultationRequestForm form, LoggedInInfo user, PageMessages messages)
            throws IOException {
        return storeChanges(request, response, form, user, messages, FollowUp.CONFIRMATION);
    }

    @PostMapping("/encounter/RequestConsultationUpdateAndPrintPreview")
    public String updateAndPrintPreview(HttpServletRequest request, HttpServletResponse response,
                                        @ModelAttribute ConsultationRequestForm form, LoggedInInfo user,
                                        PageMessages messages) throws IOException {
        return storeChanges(request, response, form, user, messages, FollowUp.PRINT_PREVIEW);
    }

    @PostMapping("/encounter/RequestConsultationUpdateAndFax")
    public String updateAndFax(HttpServletRequest request, HttpServletResponse response,
                               @ModelAttribute ConsultationRequestForm form, LoggedInInfo user, PageMessages messages)
            throws IOException {
        requireFax(user);
        return storeChanges(request, response, form, user, messages, FollowUp.FAX);
    }

    /**
     * Refuses before anything is stored: the cover page reads the fax accounts, and sending needs the right to write.
     */
    private void requireFax(LoggedInInfo user) {
        if (!securityInfoManager.hasPrivilege(user, "_fax", SecurityInfoManager.WRITE, null)
                || !securityInfoManager.hasPrivilege(user, "_fax", SecurityInfoManager.READ, null)) {
            throw new SecurityException("missing required sec object (_fax)");
        }
        if (!CarlosProperties.getInstance().isConsultationFaxEnabled()) {
            throw new SecurityException("consultation fax is disabled");
        }
    }

    private String storeNew(HttpServletRequest request, HttpServletResponse response, ConsultationRequestForm form,
                            LoggedInInfo user, PageMessages messages, FollowUp followUp) throws IOException {
        showConsultantAgain(request, form);
        Integer patient = ConsultationWriteTargetResolver.number(form.demographicNo());
        if (patient == null) {
            return reject(request, messages, Target.INVALID_DEMOGRAPHIC);
        }
        int demographicId = patient;
        targets.requireWrite(user, demographicId);
        requirePatientRecordAccess(user, demographicId, form, followUp);

        // Before the checks: a repeat's drawn signature has already been stored with the first
        // save, so the signature check would ask for a new one and lead to a second consultation.
        String digest = FormSubmissionGuard.digest(request.getParameterMap());
        FormSubmissionGuard.Attempt attempt = FormSubmissionGuard.attempt(request.getSession(),
                request.getParameter(FormSubmissionGuard.PARAMETER), FormSubmissionGuard.Scope.CONSULTATION_CREATE,
                String.valueOf(demographicId), FormSubmissionGuard.DEFAULT_WAIT_MILLIS);
        if (attempt.verdict() == FormSubmissionGuard.Verdict.ALREADY_SAVED) {
            ConsultationCreateSubmission first = ConsultationCreateSubmission.parse(attempt.result());
            if (!first.digest().equals(digest)) {
                // The user went back and changed the referral that is already saved. Ending as the
                // first save did would report the changes as saved.
                return refuseRepeat(request, response, FormSubmissionGuard.Verdict.UNCONFIRMED);
            }
            return proceed(request, response, form, user, followUp, demographicId, CREATED,
                    new Saved(Integer.parseInt(first.requestId()), first.signatureNotApplied()),
                    selectedConsultant(form, demographicId));
        }
        if (attempt.verdict() != FormSubmissionGuard.Verdict.PROCEED
                && attempt.verdict() != FormSubmissionGuard.Verdict.ABSENT) {
            return refuseRepeat(request, response, attempt.verdict());
        }

        ConsultationConsultantSelection consultant;
        Saved saved;
        try (FormSubmissionGuard.Claim claim = attempt.claim()) {
            var signature = ConsultationSubmittedSignature.of(form, user, consultationSignatureService);
            consultant = check(request, form, user, messages, signature, demographicId, null);
            if (consultant == null) {
                return FORM_AGAIN;
            }
            Optional<ConsultationPostedDates> dates = ConsultationPostedDates.read(form);
            if (dates.isEmpty()) {
                return refuseDates(response);
            }
            saved = requests.create(user, new Submission(form, demographicId, dates.get(), signature, consultant,
                    extensions(request, form)), claim);
            if (claim != null) {
                claim.saved(new ConsultationCreateSubmission(String.valueOf(saved.requestId()), digest,
                        saved.signatureNotApplied()).result());
            }
        } catch (IllegalArgumentException _) {
            return refuseValues(response);
        }
        return proceed(request, response, form, user, followUp, demographicId, CREATED, saved, consultant);
    }

    private String storeChanges(HttpServletRequest request, HttpServletResponse response, ConsultationRequestForm form,
                                LoggedInInfo user, PageMessages messages, FollowUp followUp) throws IOException {
        showConsultantAgain(request, form);
        Target target = targets.resolve(user, form);
        if (target.refusal() != null) {
            return reject(request, messages, target.refusal());
        }
        int demographicId = target.demographicId();
        requirePatientRecordAccess(user, demographicId, form, followUp);

        var signature = ConsultationSubmittedSignature.of(form, user, consultationSignatureService);
        ConsultationConsultantSelection consultant = check(request, form, user, messages, signature, demographicId,
                target.requestId());
        if (consultant == null) {
            return FORM_AGAIN;
        }
        Optional<ConsultationPostedDates> dates = ConsultationPostedDates.read(form);
        if (dates.isEmpty()) {
            return refuseDates(response);
        }
        Optional<Saved> saved;
        try {
            saved = requests.update(user, new Submission(form, demographicId, dates.get(), signature, consultant,
                    extensions(request, form)), target.requestId());
        } catch (IllegalArgumentException _) {
            return refuseValues(response);
        }
        if (saved.isEmpty()) {
            response.setStatus(HttpServletResponse.SC_CONFLICT);
            response.setHeader("Cache-Control", "no-store");
            request.setAttribute("consultationEditConflict", Boolean.TRUE);
            return rejectForm(request, form, messages, demographicId, target.requestId(),
                    ResourceBundle.getBundle("oscarResources", request.getLocale())
                            .getString("consultation.editConflict.message"));
        }
        return proceed(request, response, form, user, followUp, demographicId, CHANGED, saved.get(), consultant);
    }

    /**
     * Requires access to the patient's record when the request attaches records or its letter is shown or faxed.
     * A patient-scoped {@code _con} write grant is not the circle-of-care check: a provider can hold it while
     * blocked from the patient's chart.
     */
    private void requirePatientRecordAccess(LoggedInInfo user, int demographicId, ConsultationRequestForm form,
                                            FollowUp followUp) {
        boolean disclosesRecords = followUp != FollowUp.CONFIRMATION
                || ConsultationRequestPersister.attachments(form).values().stream().flatMap(Arrays::stream)
                        .anyMatch(StringUtils::isNotBlank);
        if (disclosesRecords && !securityInfoManager.isAllowedAccessToPatientRecord(user, demographicId)) {
            throw new SecurityException("missing required sec object (_con)");
        }
    }

    /**
     * Checks what the form names, before the first write: the records to attach (issue #3867), the consultant and
     * the signature. Storing checks the records again, under the lock of the patient.
     *
     * @param requestId the stored request, {@code null} for a new one
     * @return the consultant; {@code null} once the reason why the form is shown again is recorded
     */
    private ConsultationConsultantSelection check(HttpServletRequest request, ConsultationRequestForm form,
                                                  LoggedInInfo user, PageMessages messages,
                                                  ConsultationSubmittedSignature signature, int demographicId,
                                                  Integer requestId) {
        try {
            documentAttachmentManager.verifyConsultAttachments(user, requestId, demographicId,
                    ConsultationRequestPersister.attachments(form));
        } catch (SecurityException | IllegalArgumentException _) {
            // Neither the log nor the user is told which of them it was.
            logger.warn("Rejected consultation save: attachments could not be verified for the consultation patient");
            showSamePatient(request, demographicId, requestId);
            reject(request, messages, ATTACHMENTS_NOT_VERIFIED);
            return null;
        }
        ConsultationConsultantSelection consultant = selectedConsultant(form, demographicId);
        if (consultant == null) {
            rejectForm(request, form, messages, demographicId, requestId,
                    "Please select an active consultant from the consultant directory before saving.");
            return null;
        }
        if (signature.isDrawn() && signature.submitted().matches("[0-9a-f]{32}")
                && !consultationSignatureService.wasManualSignatureCaptured(user, signature.drawing())) {
            rejectForm(request, form, messages, demographicId, requestId,
                    "The signature is no longer available. Please sign again before saving.");
            return null;
        }
        return consultant;
    }

    private ConsultationConsultantSelection selectedConsultant(ConsultationRequestForm form, int demographicId) {
        boolean healthCareTeam = CarlosProperties.getInstance()
                .getBooleanProperty("ENABLE_HEALTH_CARE_TEAM_IN_CONSULTATION_REQUESTS", "true");
        return ConsultationConsultantSelection.resolve(professionalSpecialistDao,
                healthCareTeam ? demographicContactDao : null, healthCareTeam ? contactDao : null, demographicId,
                form.specialist(), healthCareTeam);
    }

    /** The fields that a clinic adds to the form; their names start with {@code ext_}. */
    private static Map<String, String> extensions(HttpServletRequest request, ConsultationRequestForm form) {
        Map<String, String> extensions = new LinkedHashMap<>();
        // A box that is not ticked is missing in the request, and some clinicians do not see this one at all.
        if (form.letterheadTitleShown() != null) {
            extensions.put("letterheadTitle", null);
        }
        for (String name : Collections.list(request.getParameterNames())) {
            if (name.startsWith("ext_")) {
                extensions.put(name.substring("ext_".length()), request.getParameter(name));
            }
        }
        return extensions;
    }

    /** Leads to what the user asked for, once the request is stored. */
    private String proceed(HttpServletRequest request, HttpServletResponse response, ConsultationRequestForm form,
                           LoggedInInfo user, FollowUp followUp, int demographicId, String change, Saved saved,
                           ConsultationConsultantSelection consultant) throws IOException {
        if (saved.signatureNotApplied()) {
            request.setAttribute(ATTR_SIGNATURE_NOT_APPLIED, Boolean.TRUE);
        }
        return switch (followUp) {
            case CONFIRMATION -> "redirect:" + LocalAddress
                    .of("/encounter/oscarConsultationRequest/ViewConfirmConsultationRequest").with("de", demographicId)
                    .with("transType", change)
                    .withOptional(ATTR_SIGNATURE_NOT_APPLIED, saved.signatureNotApplied() ? "1" : null);
            case PRINT_PREVIEW -> {
                request.setAttribute("transType", change);
                Preview preview = previews.compose(request, response, user, saved.requestId(), demographicId);
                if (preview.failure() != null) {
                    request.setAttribute(ATTR_ERROR_MESSAGE, preview.failure());
                    yield FORM_AGAIN;
                }
                request.setAttribute("consultPDFName", preview.fileName());
                request.setAttribute("consultPDF", preview.pdf());
                request.setAttribute("isPreviewReady", "true");
                request.setAttribute("page", confirmConsultation.assemble(request));
                yield "encounter/oscarConsultationRequest/ConfirmConsultationRequest";
            }
            case FAX -> {
                String requestId = String.valueOf(saved.requestId());
                faxCoverAttachments.publish(request, user, requestId, String.valueOf(demographicId));
                if (consultant != null) {
                    request.setAttribute("professionalSpecialistName", consultant.displayName());
                }
                // The number that the letterhead shows, and the account that sends the fax.
                request.setAttribute("letterheadFax", form.letterheadFax());
                request.setAttribute("faxAccount", form.faxAccount());
                request.setAttribute("copyToRecipients", recipients(form));
                request.setAttribute("reqId", requestId);
                request.setAttribute("accounts", faxManager.getFaxGatewayAccounts(user));
                request.setAttribute("transactionType", TransactionType.CONSULTATION.name());
                request.setAttribute("transType", "consultRequest");
                yield "fax/CoverPage";
            }
        };
    }

    private static Set<FaxRecipient> recipients(ConsultationRequestForm form) throws IOException {
        Set<FaxRecipient> recipients = new HashSet<>();
        for (String recipient : form.faxRecipients()) {
            JsonNode entry = JSON.readTree(recipient);
            recipients.add(new FaxRecipient(entry.get("name").asText(), entry.get("fax").asText()));
        }
        return recipients;
    }

    /** For every answer, that of a failure included: the form selects the consultant again. */
    private static void showConsultantAgain(HttpServletRequest request, ConsultationRequestForm form) {
        request.setAttribute("specialist", form.specialist());
    }

    /** Without the patient the form would be shown again for nobody. It checks the right to the patient itself. */
    private static void showSamePatient(HttpServletRequest request, int demographicId, Integer requestId) {
        request.setAttribute("demographicId", String.valueOf(demographicId));
        if (requestId != null) {
            request.setAttribute("reqId", String.valueOf(requestId));
        }
    }

    /** Shows the form again with what the user entered. */
    private static String rejectForm(HttpServletRequest request, ConsultationRequestForm form, PageMessages messages,
                                     int demographicId, Integer requestId, String message) {
        showSamePatient(request, demographicId, requestId);
        request.setAttribute("validateError", Boolean.TRUE);
        request.setAttribute("consultationSubmittedValues", form.entered());
        return reject(request, messages, message);
    }

    /** The alert of the form reads the attribute, which the forward to the address of the form leaves as it is. */
    private static String reject(HttpServletRequest request, PageMessages messages, String message) {
        messages.addErrorText(message);
        request.setAttribute(ATTR_ERROR_MESSAGE, message);
        return FORM_AGAIN;
    }

    private static String refuseRepeat(HttpServletRequest request, HttpServletResponse response,
                                       FormSubmissionGuard.Verdict verdict) {
        FormSubmissionGuard.refuse(request, response, verdict);
        return "common/formSubmissionRefused";
    }

    private static String refuseDates(HttpServletResponse response) throws IOException {
        logger.warn("Consultation save refused: a posted date is not a real calendar date");
        response.sendError(HttpServletResponse.SC_BAD_REQUEST,
                "A consultation date is not a real calendar date. Nothing was saved; go back and correct it.");
        return null;
    }

    private static String refuseValues(HttpServletResponse response) throws IOException {
        response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Invalid consultation date or attachment selection");
        return null;
    }
}
