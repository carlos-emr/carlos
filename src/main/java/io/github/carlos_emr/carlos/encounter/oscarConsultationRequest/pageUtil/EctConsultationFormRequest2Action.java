/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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

import com.google.common.base.Ascii;
import io.github.carlos_emr.carlos.consultation.ConsultationDemographicResolver;
import io.github.carlos_emr.carlos.consultation.ConsultationDemographicResolver.Resolution;
import jakarta.servlet.ServletOutputStream;
import jakarta.servlet.WriteListener;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletResponseWrapper;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.text.MessageFormat;
import com.fasterxml.jackson.databind.node.ArrayNode;
import io.github.carlos_emr.carlos.consultation.ConsultAttachmentApprovalService;
import io.github.carlos_emr.carlos.consultation.ConsultAttachmentApprovalService.Operation;
import io.github.carlos_emr.carlos.documentManager.ConsultAttachmentWarning;
import io.github.carlos_emr.carlos.commn.dao.*;
import io.github.carlos_emr.carlos.commn.model.*;
import io.github.carlos_emr.carlos.managers.*;
import io.github.carlos_emr.carlos.utility.*;
import org.apache.struts2.ActionSupport;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.time.DateUtils;
import org.apache.logging.log4j.Logger;
import org.apache.struts2.ServletActionContext;
import org.apache.struts2.interceptor.parameter.StrutsParameter;
import io.github.carlos_emr.carlos.commn.model.enumerator.DocumentType;
import io.github.carlos_emr.carlos.commn.model.enumerator.ModuleType;
import io.github.carlos_emr.carlos.documentManager.AttachmentOwnershipService;
import io.github.carlos_emr.carlos.documentManager.DocumentAttachmentManager;
import io.github.carlos_emr.carlos.documentManager.EDoc;
import io.github.carlos_emr.carlos.documentManager.EDocUtil;
import io.github.carlos_emr.carlos.fax.core.FaxRecipient;
import io.github.carlos_emr.carlos.managers.FaxManager.TransactionType;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.encounter.data.EctFormData;
import io.github.carlos_emr.carlos.lab.ca.on.CommonLabResultData;
import io.github.carlos_emr.carlos.lab.ca.on.LabResultData;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.persistence.PersistenceException;
import java.io.IOException;
import java.nio.file.Path;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.*;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import org.springframework.dao.DataAccessException;
import org.springframework.transaction.TransactionException;

/**
 * Struts2 action that handles creating, updating, printing, faxing, and electronically
 * sending consultation requests (clinical referrals).
 *
 * <p>This is the primary controller for the consultation request form. It processes form
 * submissions based on the {@code submission} parameter prefix:</p>
 * <ul>
 *   <li><b>"Submit..."</b> - creates a new {@link ConsultationRequest}, persists it with all
 *       attached documents (labs, forms, eForms, HRM reports), and processes digital signatures</li>
 *   <li><b>"Update..."</b> - archives the existing consultation request, updates it with new
 *       form data, and re-attaches documents</li>
 *   <li><b>"...And Print Preview"</b> - renders the consultation form with attachments as a
 *       base64-encoded PDF for inline preview</li>
 *   <li><b>"...And Fax"</b> - prepares fax parameters (accounts, recipients, attached document
 *       descriptions) and forwards to the fax confirmation page</li>
 * </ul>
 *
 * <p>Supports the Health Care Team integration when the
 * {@code ENABLE_HEALTH_CARE_TEAM_IN_CONSULTATION_REQUESTS} property is enabled,
 * bridging between the newer DemographicContact model and the legacy ProfessionalSpecialist
 * module for backward compatibility.</p>
 *
 * <p>Requires {@code _con} write privilege via {@link SecurityInfoManager}.</p>
 *
 * @see ConsultationPDFCreator
 * @see DocumentAttachmentManager
 * @see ConsultationManager
 * @since 2003-07-21
 */
@SuppressWarnings("java:S2629")
public class EctConsultationFormRequest2Action extends ActionSupport {
    HttpServletRequest request = ServletActionContext.getRequest();
    HttpServletResponse response = ServletActionContext.getResponse();


    private static final Logger logger = MiscUtils.getLogger();
    private SecurityInfoManager securityInfoManager = SpringUtils.getBean(SecurityInfoManager.class);
    private ConsultationManager consultationManager = SpringUtils.getBean(ConsultationManager.class);
    private final DocumentAttachmentManager documentAttachmentManager = SpringUtils.getBean(DocumentAttachmentManager.class);
    private FaxManager faxManager = SpringUtils.getBean(FaxManager.class);

    private final DigitalSignatureManager digitalSignatureManager = SpringUtils.getBean(DigitalSignatureManager.class);
    private transient ConsultationSignatureService consultationSignatureService = SpringUtils.getBean(ConsultationSignatureService.class);

    private static final ObjectMapper objectMapper = new ObjectMapper();
    private static final String ATTR_SIGNATURE_NOT_APPLIED = "signatureNotApplied";
    private static final String ATTR_ERROR_MESSAGE = "errorMessage";
    private static final String ATTR_WARNING_MESSAGE = "warningMessage";
    // Posted form field value that carries the signature reference through existing consultation flows.
    private static final String ATTR_SIGNATURE_IMG = "signatureImg";
    // Preview-only request attribute used to substitute a just-persisted signature id while rendering the PDF.
    private static final String ATTR_PREVIEW_SIGNATURE_IMG = "consultPreviewSignatureImg";
    private static final String EDIT_VERSION_HEADER = "X-Consultation-Version";
    private static final String SIGNATURE_NOT_APPLIED_WARNING = "The captured signature could not be saved and will not appear on the PDF.";
    private static final String INVALID_DEMOGRAPHIC_NUMBER = "Invalid demographic number";
    private static final String INVALID_CONSULTATION_REQUEST_ID = "Invalid consultation request id";
    private static final String PRINT_PREVIEW_ERROR_MESSAGE = "A print preview of this consultation could not be generated. Please try again or contact support.";
    private static final String CONSULTATION_REQUEST_UNAVAILABLE = "Consultation request unavailable";
    private static final String ATTACHMENTS_NOT_VERIFIED =
            "One or more attachments could not be verified for this patient. Please re-open the consultation from the patient's chart and attach the documents again.";
    private static final String CONSULT_PREVIEW_UNAVAILABLE_PREFIX = "A print preview of this consultation could not be generated. \n\n";
    private static final String CONSULT_PREVIEW_UNAVAILABLE_MESSAGE = CONSULT_PREVIEW_UNAVAILABLE_PREFIX + CONSULTATION_REQUEST_UNAVAILABLE + ".";

    private enum ConsultationWriteTargetStatus {
        VERIFIED,
        INVALID_DEMOGRAPHIC,
        INVALID_CONSULTATION_REQUEST_ID,
        CONSULTATION_UNAVAILABLE
    }

    private record ConsultationWriteTarget(ConsultationRequest consult, int consultationRequestId,
                                           int demographicId, String demographicNo) {
    }

    private record ConsultationWriteTargetVerification(ConsultationWriteTargetStatus status,
                                                       ConsultationWriteTarget target,
                                                       Integer consultationRequestId) {
        private static ConsultationWriteTargetVerification verified(ConsultationWriteTarget target) {
            return new ConsultationWriteTargetVerification(ConsultationWriteTargetStatus.VERIFIED, target, target.consultationRequestId());
        }

        private static ConsultationWriteTargetVerification invalidDemographic() {
            return new ConsultationWriteTargetVerification(ConsultationWriteTargetStatus.INVALID_DEMOGRAPHIC, null, null);
        }

        private static ConsultationWriteTargetVerification invalidConsultationRequestId() {
            return new ConsultationWriteTargetVerification(ConsultationWriteTargetStatus.INVALID_CONSULTATION_REQUEST_ID, null, null);
        }

        private static ConsultationWriteTargetVerification consultationUnavailable(int consultationRequestId) {
            return new ConsultationWriteTargetVerification(ConsultationWriteTargetStatus.CONSULTATION_UNAVAILABLE, null, consultationRequestId);
        }

        private boolean isVerified() {
            return status == ConsultationWriteTargetStatus.VERIFIED;
        }

        private boolean hasInvalidInput() {
            return status == ConsultationWriteTargetStatus.INVALID_DEMOGRAPHIC
                    || status == ConsultationWriteTargetStatus.INVALID_CONSULTATION_REQUEST_ID;
        }
    }

    /** Parses the optional service id; consultant ids are validated separately before any write. */
    private static Integer parseOptionalId(String rawValue) {
        String trimmed = StringUtils.trimToNull(rawValue);
        return trimmed == null ? null : Integer.valueOf(trimmed);
    }

    private ConsultationConsultantSelection resolveConsultant(LoggedInInfo loggedInInfo, int demographicId,
            Integer consultationRequestId, ProfessionalSpecialistDao specialists) {
        boolean healthCareTeam = CarlosProperties.getInstance()
                .getBooleanProperty("ENABLE_HEALTH_CARE_TEAM_IN_CONSULTATION_REQUESTS", "true");
        ConsultationConsultantSelection selection = ConsultationConsultantSelection.resolve(specialists,
                healthCareTeam ? SpringUtils.getBean(DemographicContactDao.class) : null,
                healthCareTeam ? SpringUtils.getBean(ContactDao.class) : null,
                demographicId, getSpecialist(), healthCareTeam);
        if (selection == null) {
            rejectForm(demographicId, consultationRequestId,
                    "Please select an active consultant from the consultant directory before saving.");
        }
        return selection;
    }

    private boolean missingSubmittedSignature(LoggedInInfo actor, boolean manual, String submitted, String token,
                                              int patient, Integer consultation) {
        if (manual && submitted.matches("[0-9a-f]{32}")
                && !consultationSignatureService.wasManualSignatureCaptured(actor, token)) {
            rejectForm(patient, consultation, "The signature is no longer available. Please sign again before saving.");
            return true;
        }
        return false;
    }

    private void rejectForm(int demographicId, Integer consultationRequestId, String message) {
        request.setAttribute("demographicId", String.valueOf(demographicId));
        if (consultationRequestId != null) request.setAttribute("reqId", String.valueOf(consultationRequestId));
        request.setAttribute("validateError", Boolean.TRUE);
        Map<String, Object> values = new HashMap<>();
        org.springframework.beans.BeanWrapper submitted = new org.springframework.beans.BeanWrapperImpl(this);
        for (String field : List.of("allergies", "appointmentDate", "appointmentHour", "appointmentMinute",
                "appointmentNotes", "appointmentPm", "clinicalInformation", "concurrentProblems",
                "currentMedications", "patientWillBook", "providerNo", "reasonForConsultation",
                "referalDate", "sendTo", "service", "status", "urgency", "siteName", "signatureImg",
                "followUpDate", "letterheadName", "letterheadAddress", "letterheadPhone", "letterheadFax",
                "appointmentInstructions", "specialist", "docNo", "labNo", "formNo", "eFormNo", "hrmNo", "faxAccount")) {
            values.put(field, submitted.getPropertyValue(field));
        }
        request.setAttribute("consultationSubmittedValues", values);
        rejectInput(message);
        request.setAttribute("actionErrors", new ArrayList<>(getActionErrors()));
    }

    private Integer parseUpdateInteger(String rawValue, String logMessage, String actionErrorMessage) {
        try {
            return Integer.parseInt(rawValue);
        } catch (NumberFormatException e) {
            MiscUtils.getLogger().error(logMessage, LogSafe.sanitize(rawValue));
            rejectInput(actionErrorMessage);
            return null;
        }
    }

    /**
     * Records why the submission is being turned away. The action error is the Struts-side record;
     * the request attribute is what the form's alert actually reads, because the {@code input}
     * result forwards to another action (ViewRequest) and the value stack does not survive that.
     * Before this the {@code input} result had no mapping at all, so every one of these rejections
     * ended in the framework's error page.
     */
    private void rejectInput(String message) {
        addActionError(message);
        request.setAttribute(ATTR_ERROR_MESSAGE, message);
    }

    /**
     * Rejects the save, before its first write, when a newly attached DOC/LAB/EFORM/HRM id is not
     * the consultation patient's (issue #3867). The transactional save repeats validation under the parent lock; this preflight
     * reports an actionable form error before entering that transaction.
     * The message is deliberately generic: it does not say which attachment failed.
     *
     * @return {@code true} to continue; {@code false} after recording the input error
     */
    private boolean consultAttachmentsVerified(LoggedInInfo loggedInInfo, Integer requestId, int demographicId,
                                               String[] attachedDocuments, String[] attachedLabs, String[] attachedForms,
                                               String[] attachedEForms, String[] attachedHRMDocuments) {
        Map<DocumentType, String[]> attachmentsByType = new EnumMap<>(DocumentType.class);
        attachmentsByType.put(DocumentType.DOC, attachedDocuments);
        attachmentsByType.put(DocumentType.LAB, attachedLabs);
        attachmentsByType.put(DocumentType.FORM, attachedForms);
        attachmentsByType.put(DocumentType.EFORM, attachedEForms);
        attachmentsByType.put(DocumentType.HRM, attachedHRMDocuments);
        try {
            documentAttachmentManager.verifyConsultAttachments(loggedInInfo, requestId, demographicId, attachmentsByType);
            return true;
        } catch (SecurityException | IllegalArgumentException e) {
            logger.warn("Rejected consultation save: attachments could not be verified for the consultation patient");
            // The input result forwards to ViewRequest, which reads the patient from "de" or this
            // attribute. Without it the retry form rendered as "null, null" with every patient
            // field blank. The form re-runs its own patient-scoped _con check on this value.
            request.setAttribute("demographicId", String.valueOf(demographicId));
            if (requestId != null) {
                request.setAttribute("reqId", String.valueOf(requestId));
            }
            rejectInput(ATTACHMENTS_NOT_VERIFIED);
            return false;
        }
    }

    /**
     * Requires access to the patient's record when this submission attaches records or discloses the
     * consultation packet (print preview, fax). A patient-scoped {@code _con} write grant is not the
     * circle-of-care check: a provider can hold it while blocked from the patient's chart. Runs before
     * the consultation, its signature or any attachment is written.
     */
    private void requirePatientRecordAccessForDisclosure(LoggedInInfo loggedInInfo, int demographicId, String submission,
                                                         String[]... attachmentLists) {
        boolean disclosesRecords = submission.endsWith("And Fax") || submission.endsWith("And Print Preview");
        for (String[] attachments : attachmentLists) {
            disclosesRecords |= hasAttachmentIds(attachments);
        }
        if (disclosesRecords && !securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, demographicId)) {
            throw new SecurityException("missing required sec object (_con)");
        }
    }

    private static boolean hasAttachmentIds(String[] attachments) {
        if (attachments == null) {
            return false;
        }
        for (String id : attachments) {
            if (StringUtils.isNotBlank(id)) {
                return true;
            }
        }
        return false;
    }

    private void requireConsultWritePrivilege(LoggedInInfo loggedInInfo, String demographicNo) {
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_con", "w", demographicNo)) {
            throw new SecurityException("missing required sec object (_con)");
        }
    }

    private String requireMatchingConsultationDemographic(ConsultationRequest consult, int submittedDemographicId) {
        Integer storedDemographicId = consult == null ? null : consult.getDemographicId();
        if (storedDemographicId == null || !storedDemographicId.equals(submittedDemographicId)) {
            throw new SecurityException("consultation request does not match demographic");
        }
        return String.valueOf(storedDemographicId);
    }

    private String consultationUpdateUnavailable(int consultationRequestId) {
        MiscUtils.getLogger().error("Consultation request unavailable for update: {}", consultationRequestId);
        rejectInput(CONSULTATION_REQUEST_UNAVAILABLE);
        return INPUT;
    }

    private String consultationWriteTargetFailureResult(ConsultationWriteTargetVerification verification) {
        if (verification.hasInvalidInput()) {
            return INPUT;
        }
        return consultationUpdateUnavailable(verification.consultationRequestId());
    }

    private ConsultationWriteTargetVerification verifyConsultationWriteTarget(LoggedInInfo loggedInInfo,
                                                                             ConsultationRequestDao consultationRequestDao,
                                                                             String requestId,
                                                                             String demographicNo,
                                                                             String demographicLogMessage,
                                                                             String consultationRequestLogMessage) {
        Integer parsedDemographicId = parseUpdateInteger(demographicNo, demographicLogMessage, INVALID_DEMOGRAPHIC_NUMBER);
        if (parsedDemographicId == null) {
            return ConsultationWriteTargetVerification.invalidDemographic();
        }

        String submittedDemographicNo = String.valueOf(parsedDemographicId);
        requireConsultWritePrivilege(loggedInInfo, submittedDemographicNo);

        Integer parsedConsultationRequestId = parseUpdateInteger(requestId, consultationRequestLogMessage, INVALID_CONSULTATION_REQUEST_ID);
        if (parsedConsultationRequestId == null) {
            return ConsultationWriteTargetVerification.invalidConsultationRequestId();
        }
        int consultationRequestId = parsedConsultationRequestId;

        ConsultationRequest consult = consultationRequestDao.find(consultationRequestId);
        if (consult == null) {
            return ConsultationWriteTargetVerification.consultationUnavailable(consultationRequestId);
        }

        try {
            String verifiedDemographicNo = requireMatchingConsultationDemographic(consult, parsedDemographicId);
            ConsultationWriteTarget target = new ConsultationWriteTarget(
                    consult, consultationRequestId, parsedDemographicId, verifiedDemographicNo);
            return ConsultationWriteTargetVerification.verified(target);
        } catch (SecurityException e) {
            return ConsultationWriteTargetVerification.consultationUnavailable(consultationRequestId);
        }
    }

    private String resolveConsultationPreviewDemographicNoOrSetError(LoggedInInfo loggedInInfo,
            ConsultationRequestDao consultationRequestDao, String requestId, String demographicNo,
            boolean newSignature) {
        if (StringUtils.isBlank(requestId)) {
            request.setAttribute(ATTR_ERROR_MESSAGE, CONSULT_PREVIEW_UNAVAILABLE_PREFIX + "Missing consultation request id.");
            return null;
        }

        if (newSignature) {
            ConsultationWriteTargetVerification verification;
            try {
                verification = verifyConsultationWriteTarget(
                        loggedInInfo, consultationRequestDao, requestId, demographicNo,
                        "Invalid demographic number for consultation print preview: {}",
                        "Invalid consultation request id for print preview: {}");
            } catch (SecurityException e) {
                request.setAttribute(ATTR_ERROR_MESSAGE, CONSULT_PREVIEW_UNAVAILABLE_MESSAGE);
                return null;
            }
            if (verification.isVerified()) {
                // The preview is the consultation packet with every attachment: same indistinguishable
                // refusal as a failed write check when the user may not access this patient's record.
                if (!securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, verification.target().demographicId())) {
                    request.setAttribute(ATTR_ERROR_MESSAGE, CONSULT_PREVIEW_UNAVAILABLE_MESSAGE);
                    return null;
                }
                return verification.target().demographicNo();
            }
            request.setAttribute(ATTR_ERROR_MESSAGE, CONSULT_PREVIEW_UNAVAILABLE_MESSAGE);
            return null;
        }

        Resolution resolution = ConsultationDemographicResolver.resolve(
                consultationRequestDao, requestId, demographicNo, "preview", logger);
        if (!resolution.isResolved()) {
            if (resolution.failureReason() == ConsultationDemographicResolver.FailureReason.INVALID_REQUEST_ID) {
                request.setAttribute(ATTR_ERROR_MESSAGE,
                        CONSULT_PREVIEW_UNAVAILABLE_PREFIX + INVALID_CONSULTATION_REQUEST_ID + ".");
            } else {
                request.setAttribute(ATTR_ERROR_MESSAGE, CONSULT_PREVIEW_UNAVAILABLE_MESSAGE);
            }
            return null;
        }

        try {
            requireConsultWritePrivilege(loggedInInfo, resolution.demographicId());
        } catch (SecurityException e) {
            request.setAttribute(ATTR_ERROR_MESSAGE, CONSULT_PREVIEW_UNAVAILABLE_MESSAGE);
            return null;
        }
        if (!securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, Integer.valueOf(resolution.demographicId()))) {
            request.setAttribute(ATTR_ERROR_MESSAGE, CONSULT_PREVIEW_UNAVAILABLE_MESSAGE);
            return null;
        }
        return resolution.demographicId();
    }

    private String storedEditVersion(ConsultationRequest current) {
        return ConsultationEditVersion.current(current, SpringUtils.getBean(ConsultationRequestExtDao.class),
                SpringUtils.getBean(ConsultDocsDao.class));
    }

    /** Called only with the current consultation locked and its form version verified. */
    private void applyConsultationUpdate(LoggedInInfo loggedInInfo, ConsultationRequest consult,
            ConsultationConsultantSelection consultant, SignatureReference signatureRef, String manualSignatureRequestId,
            String signatureProviderNo, String appointmentHour, String[] format) throws ParseException {
        int consultationRequestId = consult.getId();
        int demographicId = consult.getDemographicId();
        String signatureId;
        consultationManager.archiveConsultationRequest(consultationRequestId);

        String existingSignatureId = consult.getSignatureImg();
        String preservedStoredSignatureId = SignatureReference.isStoredId(existingSignatureId)
                ? existingSignatureId
                : null;

        if (signatureRef.isManual()) {
            // Manual re-sign from tablet/signature pad. See create-path note: warn only when a
            // signature was actually collected but failed to persist.
            boolean manualCaptured = consultationSignatureService.wasManualSignatureCaptured(loggedInInfo, manualSignatureRequestId);
            DigitalSignature signature = digitalSignatureManager.processAndSaveDigitalSignature(loggedInInfo, manualSignatureRequestId, demographicId, ModuleType.CONSULTATION);
            if (signature != null) {
                signatureId = "" + signature.getId();
            } else if (preservedStoredSignatureId != null) {
                // Manual capture failed - fall back to the existing stored signature already on the
                // consultation record; do not trust the submitted field value.
                signatureId = preservedStoredSignatureId;
            } else if (manualCaptured) {
                // A signature was collected but could not be persisted and there is nothing to fall
                // back to; the update still saves. Log at error and warn the provider.
                signatureId = null;
                logger.error("Captured manual signature could not be persisted for provider {} on consultation update (requestId={})", LogSafe.sanitize(signatureProviderNo), consultationRequestId);
                request.setAttribute(ATTR_SIGNATURE_NOT_APPLIED, Boolean.TRUE);
            } else {
                // No signature was collected - benign, leave the update unsigned silently.
                signatureId = null;
                logger.debug("No manual signature captured for consultation update (requestId={}); saved without a signature", consultationRequestId);
            }
        } else if (signatureRef.isStamp()) {
            // Stamp signature with no existing DigitalSignature - create immutable copy.
            ConsultationStampOutcome outcome = consultationSignatureService.saveConsultationStamp(
                    loggedInInfo, signatureProviderNo, demographicId);
            if (outcome.isSaved()) {
                signatureId = "" + outcome.signature().getId();
            } else {
                signatureId = preservedStoredSignatureId;
                if (outcome.isGenuineFailure()) {
                    // Update is still persisted; the service logged the specific failure at error.
                    // Warn the provider that the stamp was not applied.
                    request.setAttribute(ATTR_SIGNATURE_NOT_APPLIED, Boolean.TRUE);
                }
            }
        } else {
            // Already has a DigitalSignature ID - preserve the DB-stored value, not the submitted field.
            signatureId = existingSignatureId;
        }
        Date date = null;

        // By default, the referral date will not have a value on edit, so we need to make sure
        // that the newly inputted date is parsed, or pulled from the previous date value
        if (StringUtils.isNotBlank(this.getReferalDate())) {
            date = DateUtils.parseDateStrictly(this.getReferalDate(), format);
        } else {
            date = consult.getReferralDate();
        }

        consult.setReferralDate(date);
        consult.setServiceId(parseOptionalId(this.getService()));
        consult.setSignatureImg(signatureId);
        consult.setProviderNo(this.getProviderNo());
        consult.setLetterheadName(this.getLetterheadName());
        consult.setLetterheadAddress(this.getLetterheadAddress());
        consult.setLetterheadPhone(this.getLetterheadPhone());
        consult.setLetterheadFax(this.getLetterheadFax());

        consult.setProfessionalSpecialist(consultant.specialist());
        consult.setDemographicContact(consultant.contact());
        request.setAttribute("professionalSpecialistName", consultant.displayName());

        if (StringUtils.isNotBlank(this.getAppointmentDate())) {
            date = DateUtils.parseDateStrictly(this.getAppointmentDate(), format);
            consult.setAppointmentDate(date);
            try {
                date = DateUtils.setHours(date, Integer.valueOf(appointmentHour));
                date = DateUtils.setMinutes(date, Integer.valueOf(this.getAppointmentMinute()));
                consult.setAppointmentTime(date);
            } catch (NumberFormatException nfEx) {
                MiscUtils.getLogger().error("Invalid Time ({})", nfEx.getClass().getSimpleName());
            }
        } else {
            consult.setAppointmentDate(null);
            consult.setAppointmentTime(null);
        }
        consult.setReasonForReferral(this.getReasonForConsultation());
        consult.setClinicalInfo(this.getClinicalInformation());
        consult.setCurrentMeds(this.getCurrentMedications());
        consult.setAllergies(this.getAllergies());
        consult.setDemographicId(demographicId);
        consult.setStatus(this.getStatus());
        consult.setStatusText(this.getAppointmentNotes());
        consult.setSendTo(this.getSendTo());
        consult.setConcurrentProblems(this.getConcurrentProblems());
        consult.setUrgency(this.getUrgency());
        consult.setAppointmentInstructions(this.getAppointmentInstructions());
        consult.setSiteName(this.getSiteName());
        Boolean pWillBook = false;
        if (this.getPatientWillBook() != null) {
            pWillBook = this.getPatientWillBook().equals("1");
        }
        consult.setPatientWillBook(pWillBook);

        if (StringUtils.isNotBlank(this.getFollowUpDate())) {
            date = DateUtils.parseDateStrictly(this.getFollowUpDate(), format);
            consult.setFollowUpDate(date);
        } else if (request.getParameter("followUpDate") != null) {
            // The form posted Last Follow-up empty: the clinician cleared it. Keeping the
            // stored date here made the field impossible to clear (issue #5272). A client
            // that does not post the field at all still keeps the stored date.
            consult.setFollowUpDate(null);
        }
        saveConsultationWithAttachments(loggedInInfo, consult, false);
    }

    /** Take the same patient lock as eForm revisions before locking the consultation or any attachments. */
    private static boolean lockConsultationPatient(int patient) {
        return SpringUtils.getBean(DemographicDao.class).findForUpdate(patient) != null;
    }

    /** Saves the consultation, extras and all attachment families in the caller's patient-locked transaction. */
    private int saveConsultationWithAttachments(LoggedInInfo loggedInInfo, ConsultationRequest consult, boolean create) {
        int patient = consult.getDemographicId();
        ConsultationRequestDao requests = SpringUtils.getBean(ConsultationRequestDao.class);
        ConsultationRequestExtDao extras = SpringUtils.getBean(ConsultationRequestExtDao.class);
        if (create) requests.persist(consult);
        else requests.merge(consult);
        int id = consult.getId();
        saveFormExtensions(extras, id, create);
        String provider = consult.getProviderNo();
        documentAttachmentManager.attachToConsult(loggedInInfo, DocumentType.DOC, getDocNo(), provider, id, patient);
        documentAttachmentManager.attachToConsult(loggedInInfo, DocumentType.LAB, getLabNo(), provider, id, patient);
        documentAttachmentManager.attachToConsult(loggedInInfo, DocumentType.FORM, getFormNo(), provider, id, patient);
        documentAttachmentManager.attachToConsult(loggedInInfo, DocumentType.EFORM, geteFormNo(), provider, id, patient);
        documentAttachmentManager.attachToConsult(loggedInInfo, DocumentType.HRM, getHrmNo(), provider, id, patient);
        return id;
    }

    private void saveFormExtensions(ConsultationRequestExtDao extras, int id, boolean create) {
        Map<String, String> posted = new LinkedHashMap<>();
        // An unchecked box is omitted from a POST. Some clinicians do not see this box at all.
        if (request.getParameter("letterheadTitleShown") != null) posted.put("letterheadTitle", null);
        for (String name : Collections.list(request.getParameterNames())) {
            if (!name.startsWith("ext_")) continue;
            String key = name.substring(4);
            String value = request.getParameter(name);
            // An existing appointment link isn't editable in the consultation form.
            if (!create && "appNo".equals(key) && StringUtils.isBlank(value)) continue;
            posted.put(key, value);
        }
        Set<String> retained = new HashSet<>();
        if (!create && !posted.isEmpty()) {
            for (ConsultationRequestExt stored : extras.getConsultationRequestExts(id)) {
                String key = stored.getKey();
                if (!posted.containsKey(key)) continue;
                String value = posted.get(key);
                if (value == null || !retained.add(key)) {
                    extras.remove(stored);
                } else if (!Objects.equals(stored.getValue(), value)) {
                    stored.setValue(value);
                    extras.merge(stored);
                }
            }
        }
        posted.forEach((key, value) -> {
            if (value != null && !retained.contains(key)) extras.persist(createExtEntry(id, key, value));
        });
    }

    /**
     * Processes the consultation request form submission.
     *
     * <p>Dispatches to create, update, print preview, fax, or HL7 e-send based on the
     * {@code submission} parameter. All paths enforce {@code _con} write privilege.</p>
     *
     * @return String the Struts2 result name ("success", "fax", "error", or NONE for redirects)
     * @throws ServletException when form rendering encounters a servlet error
     * @throws IOException      when an I/O error occurs during response writing or HL7 sending
     */
    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    // FindSecBugs UNVALIDATED_REDIRECT: redirect target is a same-origin application path or validated internal path, not an attacker-controlled external URL.
    @SuppressFBWarnings(value = {"IMPROPER_UNICODE", "UNVALIDATED_REDIRECT"}, justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. UNVALIDATED_REDIRECT: redirect target is a same-origin application path or validated internal path, not an attacker-controlled external URL")
    @Override
    public String execute() throws ServletException, IOException {
        request = ServletActionContext.getRequest();
        response = ServletActionContext.getResponse();

        // Mutator: every legitimate entry (form submit and the AJAX print-preview fetch) is a POST.
        // Reject every other verb before any side effect. See MutatorActionGetRejectionContractUnitTest.
        if (!"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST");
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }

        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        String submission = this.getSubmission();
        // Fax preparation reads gateway accounts and the final send requires
        // WRITE. Refuse before creating/archiving a consultation, not after save.
        if (submission != null && submission.endsWith("And Fax")
                && (loggedInInfo == null
                    || !securityInfoManager.hasPrivilege(loggedInInfo, "_fax", SecurityInfoManager.WRITE, null)
                    || !securityInfoManager.hasPrivilege(loggedInInfo, "_fax", SecurityInfoManager.READ, null))) {
            throw new SecurityException("missing required sec object (_fax)");
        }
        if (submission != null && submission.endsWith("And Fax")
                && !CarlosProperties.getInstance().isConsultationFaxEnabled()) {
            throw new SecurityException("consultation fax is disabled");
        }

        // Approval after Submit/Update must not execute the save or signature side effects again.
        if ("Review And Print Preview".equals(submission)) {
            String patient = resolveConsultationPreviewDemographicNoOrSetError(loggedInInfo,
                    SpringUtils.getBean(ConsultationRequestDao.class), getRequestId(), getDemographicNo(), false);
            if (patient == null) return "error";
            return renderConsultationFormWithAttachments(request, response, getRequestId(), patient)
                    || Boolean.TRUE.equals(request.getAttribute(ConsultAttachmentApprovalService.REVIEW_REQUIRED))
                    ? SUCCESS : "error";
        }

        String appointmentHour = this.getAppointmentHour();
        String appointmentPm = this.getAppointmentPm();


        if (appointmentPm.equals("PM") && Integer.parseInt(appointmentHour) < 12) {
            appointmentHour = Integer.toString(Integer.parseInt(appointmentHour) + 12);
        } else if (appointmentHour.equals("12") && appointmentPm.equals("AM")) {
            appointmentHour = "0";
        }

        String sendTo = this.getSendTo();
        String providerNo = this.getProviderNo();
        String demographicNo = this.getDemographicNo();
        String submittedRequestId = this.getRequestId();

        String requestId = "";
        boolean consultTargetWriteVerified = false;

        boolean newSignature = request.getParameter("newSignature") != null && request.getParameter("newSignature").equalsIgnoreCase("true");
        String signatureId = null;
        String trimmedSignatureImg = StringUtils.trimToEmpty(this.getSignatureImg());
        String newSignatureImg = StringUtils.trimToEmpty(request.getParameter("newSignatureImg"));
        String manualSignatureRequestId = consultationSignatureService.resolveManualSignatureRequestId(trimmedSignatureImg, newSignatureImg);
        // Classify the overloaded signatureImg field once (stored id / manual re-sign / stamp).
        SignatureReference signatureRef = SignatureReference.parse(newSignature, trimmedSignatureImg, newSignatureImg);
        String signatureProviderNo = consultationSignatureService.resolveSignatureProviderNo(
                request.getParameter("signatureProviderNo"), providerNo, loggedInInfo.getLoggedInProviderNo());

        ConsultationRequestDao consultationRequestDao = (ConsultationRequestDao) SpringUtils.getBean(ConsultationRequestDao.class);
        ProfessionalSpecialistDao professionalSpecialistDao = (ProfessionalSpecialistDao) SpringUtils.getBean(ProfessionalSpecialistDao.class);
        DemographicManager demographicManager = SpringUtils.getBean(DemographicManager.class);

        String[] format = new String[]{"yyyy-MM-dd", "yyyy/MM/dd"};

        if (submission.startsWith("Submit")) {

            try {
                int demographicId;
                try {
                    demographicId = Integer.parseInt(demographicNo);
                } catch (NumberFormatException e) {
                    MiscUtils.getLogger().error("Invalid demographic number for new consultation: {}", LogSafe.sanitize(demographicNo));
                    rejectInput(INVALID_DEMOGRAPHIC_NUMBER);
                    return INPUT;
                }
                demographicNo = String.valueOf(demographicId);
                requireConsultWritePrivilege(loggedInInfo, demographicNo);
                requirePatientRecordAccessForDisclosure(loggedInInfo, demographicId, submission, getDocNo(),
                        getLabNo(), getFormNo(), geteFormNo(), getHrmNo());

                // Before the signature, the consultation and any attachment are written (#3867).
                if (!consultAttachmentsVerified(loggedInInfo, null, demographicId, getDocNo(),
                        getLabNo(), getFormNo(), geteFormNo(), getHrmNo())) {
                    return INPUT;
                }

                ConsultationConsultantSelection consultant = resolveConsultant(loggedInInfo, demographicId,
                        null, professionalSpecialistDao);
                if (consultant == null || missingSubmittedSignature(loggedInInfo, newSignature, trimmedSignatureImg,
                        manualSignatureRequestId, demographicId, null)) return INPUT;

                // Before the signature and the consultation are written (issue #5272).
                if (!postedDatesAreValid(format)) {
                    return refuseInvalidDates();
                }

                if (newSignature) {
                    // Manual signature from tablet/signature pad. Capture intent up front: a null result
                    // is a genuine failure only when a signature was actually collected (a stamp-less
                    // provider who simply did not sign is the benign, common case).
                    boolean manualCaptured = consultationSignatureService.wasManualSignatureCaptured(loggedInInfo, manualSignatureRequestId);
                    DigitalSignature signature = digitalSignatureManager.processAndSaveDigitalSignature(loggedInInfo, manualSignatureRequestId, demographicId, ModuleType.CONSULTATION);
                    if (signature != null) {
                        signatureId = "" + signature.getId();
                    } else if (manualCaptured) {
                        // A signature was collected but could not be persisted; the consultation is still
                        // saved. Log at error so it surfaces at the production default root level and warn
                        // the provider that the consultation saved without a signature.
                        logger.error("Captured manual signature could not be persisted for provider {} on new consultation", LogSafe.sanitize(signatureProviderNo));
                        request.setAttribute(ATTR_SIGNATURE_NOT_APPLIED, Boolean.TRUE);
                    } else {
                        // No signature was collected - benign, save unsigned without alarming the provider.
                        logger.debug("No manual signature captured for new consultation; saved without a signature");
                    }
                } else {
                    // Stamp signature - create immutable copy from the selected consultation provider's stamp file.
                    ConsultationStampOutcome outcome = consultationSignatureService.saveConsultationStamp(
                            loggedInInfo, signatureProviderNo, demographicId);
                    if (outcome.isSaved()) {
                        signatureId = "" + outcome.signature().getId();
                    } else if (outcome.isGenuineFailure()) {
                        // Consultation is still persisted; the service logged the specific failure at
                        // error. Warn the provider that the stamp was not applied (benign disabled /
                        // no-session outcomes are intentionally silent).
                        request.setAttribute(ATTR_SIGNATURE_NOT_APPLIED, Boolean.TRUE);
                    }
                }


                ConsultationRequest consult = new ConsultationRequest();
                String dateString = this.getReferalDate();
                Date date = null;
                if (StringUtils.isNotBlank(dateString)) {
                    date = DateUtils.parseDateStrictly(dateString, format);
                }
                consult.setReferralDate(date);
                consult.setServiceId(parseOptionalId(this.getService()));

                consult.setSignatureImg(signatureId);

                consult.setLetterheadName(this.getLetterheadName());
                consult.setLetterheadAddress(this.getLetterheadAddress());
                consult.setLetterheadPhone(this.getLetterheadPhone());
                consult.setLetterheadFax(this.getLetterheadFax());

                if (StringUtils.isNotBlank(this.getAppointmentDate())) {
                    date = DateUtils.parseDateStrictly(this.getAppointmentDate(), format);
                    consult.setAppointmentDate(date);

                    if (!StringUtils.isEmpty(appointmentHour) && !StringUtils.isEmpty(this.getAppointmentMinute())) {
                        try {
                            date = DateUtils.setHours(date, Integer.valueOf(appointmentHour));
                            date = DateUtils.setMinutes(date, Integer.valueOf(this.getAppointmentMinute()));
                            consult.setAppointmentTime(date);
                        } catch (NumberFormatException nfEx) {
                            MiscUtils.getLogger().error("Invalid Time ({})", nfEx.getClass().getSimpleName());
                        }
                    }
                } else {
                    consult.setAppointmentDate(null);
                    consult.setAppointmentTime(null);
                }
                consult.setReasonForReferral(this.getReasonForConsultation());
                consult.setClinicalInfo(this.getClinicalInformation());
                consult.setCurrentMeds(this.getCurrentMedications());
                consult.setAllergies(this.getAllergies());
                consult.setProviderNo(this.getProviderNo());
                consult.setDemographicId(demographicId);
                consult.setStatus(this.getStatus());
                consult.setStatusText(this.getAppointmentNotes());
                consult.setSendTo(this.getSendTo());
                consult.setConcurrentProblems(this.getConcurrentProblems());
                consult.setUrgency(this.getUrgency());
                consult.setAppointmentInstructions(this.getAppointmentInstructions());
                consult.setSiteName(this.getSiteName());
                Boolean pWillBook = false;
                if (this.getPatientWillBook() != null) {
                    pWillBook = this.getPatientWillBook().equals("1");
                }
                consult.setPatientWillBook(pWillBook);

                if (StringUtils.isNotBlank(this.getFollowUpDate())) {
                    date = DateUtils.parseDateStrictly(this.getFollowUpDate(), format);
                    consult.setFollowUpDate(date);
                }

                consult.setProfessionalSpecialist(consultant.specialist());
                consult.setDemographicContact(consultant.contact());
                request.setAttribute("professionalSpecialistName", consultant.displayName());

                var transaction = new org.springframework.transaction.support.TransactionTemplate(
                        SpringUtils.getBean(org.springframework.transaction.PlatformTransactionManager.class));
                int consultationRequestId = transaction.execute(status -> {
                    if (!lockConsultationPatient(demographicId)) {
                        throw new IllegalArgumentException("Missing consultation patient");
                    }
                    return saveConsultationWithAttachments(loggedInInfo, consult, true);
                });
                requestId = String.valueOf(consultationRequestId);
                consultTargetWriteVerified = true;
            } catch (ParseException | IllegalArgumentException e) {
                response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Invalid consultation date or attachment selection");
                return NONE;
            }
            request.setAttribute("reqId", requestId);
            request.setAttribute("transType", "2");

        } else if (submission.startsWith("Update")) {
            requestId = submittedRequestId;

            // Load the consultation record before signature assignment so fallback branches use the
            // DB-stored signature id rather than the client-submitted field (prevents a tampered
            // form from associating an arbitrary DigitalSignature id with this consultation).
            ConsultationWriteTargetVerification verification = verifyConsultationWriteTarget(loggedInInfo, consultationRequestDao, requestId, demographicNo,
                    "Invalid demographic number for consultation update: {}",
                    "Invalid consultation request id for update: {}");
            if (!verification.isVerified()) {
                return consultationWriteTargetFailureResult(verification);
            }
            ConsultationWriteTarget target = verification.target();
            int consultationRequestId = target.consultationRequestId();
            int demographicId = target.demographicId();
            demographicNo = target.demographicNo();
            consultTargetWriteVerified = true;
            requirePatientRecordAccessForDisclosure(loggedInInfo, demographicId, submission, getDocNo(),
                    getLabNo(), getFormNo(), geteFormNo(), getHrmNo());

            // Before the archive copy, the merge and any attachment are written (#3867).
            if (!consultAttachmentsVerified(loggedInInfo, consultationRequestId, demographicId, getDocNo(),
                    getLabNo(), getFormNo(), geteFormNo(), getHrmNo())) {
                return INPUT;
            }

            ConsultationConsultantSelection consultant = resolveConsultant(loggedInInfo, demographicId,
                    consultationRequestId, professionalSpecialistDao);
            if (consultant == null || missingSubmittedSignature(loggedInInfo, newSignature, trimmedSignatureImg,
                    manualSignatureRequestId, demographicId, consultationRequestId)) return INPUT;

            // Before the archive copy, the signature and the merge are written (issue #5272).
            if (!postedDatesAreValid(format)) {
                return refuseInvalidDates();
            }

            String updateHour = appointmentHour;
            var transaction = new org.springframework.transaction.support.TransactionTemplate(
                    SpringUtils.getBean(org.springframework.transaction.PlatformTransactionManager.class));
            transaction.setIsolationLevel(org.springframework.transaction.TransactionDefinition.ISOLATION_READ_COMMITTED);
            try {
                boolean saved = Boolean.TRUE.equals(transaction.execute(status -> {
                    if (!lockConsultationPatient(demographicId)) {
                        throw new IllegalArgumentException("Missing consultation patient");
                    }
                    ConsultationRequest current = consultationRequestDao.lockForEdit(consultationRequestId);
                    if (current == null || !Objects.equals(current.getDemographicId(), demographicId)) {
                        throw new SecurityException(CONSULTATION_REQUEST_UNAVAILABLE);
                    }
                    String[] posted = request.getParameterValues(ConsultationEditVersion.PARAMETER);
                    if (posted == null || posted.length != 1 || !storedEditVersion(current).equals(posted[0])) {
                        return false;
                    }
                    try {
                        applyConsultationUpdate(loggedInInfo, current, consultant, signatureRef, manualSignatureRequestId,
                                signatureProviderNo, updateHour, format);
                    } catch (ParseException invalidDate) {
                        throw new IllegalArgumentException("Invalid consultation date", invalidDate);
                    }
                    io.github.carlos_emr.carlos.log.LogAction.addLogStrict(loggedInInfo, "update", "consultationRequest",
                            current.getId().toString(), Integer.toString(demographicId), "Consultation edited");
                    return true;
                }));
                if (!saved) {
                    response.setStatus(HttpServletResponse.SC_CONFLICT);
                    response.setHeader("Cache-Control", "no-store");
                    request.setAttribute("consultationEditConflict", Boolean.TRUE);
                    rejectForm(demographicId, consultationRequestId,
                            ResourceBundle.getBundle("oscarResources", request.getLocale()).getString("consultation.editConflict.message"));
                    return INPUT;
                }
            } catch (IllegalArgumentException e) {
                response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Invalid consultation date or attachment selection");
                return NONE;
            }

            request.setAttribute(DocumentAttachmentManager.ATTACHMENT_WARNINGS_ATTRIBUTE,
                    documentAttachmentManager.getUnavailableConsultAttachmentWarnings(consultationRequestId));
            request.setAttribute("transType", "1");

        } else if (Ascii.equalsIgnoreCase(submission, "And Print Preview")) {
            requestId = submittedRequestId;
            String previewDemographicNo = resolveConsultationPreviewDemographicNoOrSetError(loggedInInfo, consultationRequestDao, requestId, demographicNo, newSignature);
            if (previewDemographicNo != null) {
                try {
                    if (persistManualSignatureForRendering(loggedInInfo, requestId, previewDemographicNo,
                            newSignature, trimmedSignatureImg, manualSignatureRequestId,
                            signatureProviderNo)) {
                        if (!newSignature) {
                            byte[] signatureImageOverride = consultationSignatureService.resolvePreviewSignatureImage(
                                    loggedInInfo, false, trimmedSignatureImg, newSignatureImg, signatureProviderNo);
                            if (signatureImageOverride != null && signatureImageOverride.length > 0) {
                                request.setAttribute(ConsultationSignatureService.SIGNATURE_IMAGE_OVERRIDE_ATTRIBUTE, signatureImageOverride);
                            }
                        }
                        // THIS branch is the one Print uses, and Print never saves: the form was
                        // POSTed by AJAX precisely so the clinician keeps their edits. Ask the PDF
                        // to render those edits rather than the stored record (issue #3721).
                        request.setAttribute(ConsultationPreviewOverlay.PREVIEW_USES_UNSAVED_VALUES_ATTRIBUTE, Boolean.TRUE);
                        HttpServletResponse renderResponse = createRenderOnlyResponse(response);
                        HttpServletResponse previousResponse = ServletActionContext.getResponse();
                        // The helper withholds PDF bytes until the provider has reviewed and
                        // approved the omissions found by this render.
                        request.setAttribute(DocumentAttachmentManager.ALLOW_SKIPPED_ATTACHMENTS_ATTRIBUTE, Boolean.TRUE);
                        ServletActionContext.setResponse(renderResponse);
                        try {
                            renderConsultationFormWithAttachments(
                                    request, renderResponse, requestId, previewDemographicNo);
                        } finally {
                            ServletActionContext.setResponse(previousResponse);
                            request.removeAttribute(DocumentAttachmentManager.ALLOW_SKIPPED_ATTACHMENTS_ATTRIBUTE);
                        }
                    }
                } catch (RuntimeException e) {
                    // Renderer exceptions can contain clinical text and attachment paths;
                    // neither the browser response nor operational logs may disclose them.
                    logger.error("Consultation print preview failed ({})", e.getClass().getSimpleName());
                    request.setAttribute(ATTR_ERROR_MESSAGE, "A print preview of this consultation could not be generated. Please try again or contact support.");
                }
            }
            generatePDFResponse(request, response);
            return NONE;
        }


        this.setRequestId("");

        request.setAttribute("teamVar", sendTo);

        if (submission.endsWith("And Print Preview")) {
            if (renderConsultationFormWithAttachments(request, response, requestId, demographicNo)
                    || Boolean.TRUE.equals(request.getAttribute(ConsultAttachmentApprovalService.REVIEW_REQUIRED))) {
                return SUCCESS;
            }
            return "error";
        } else if (submission.endsWith("And Fax")) {
            if (!consultTargetWriteVerified) {
                if (StringUtils.isBlank(requestId)) {
                    requestId = submittedRequestId;
                }

                ConsultationWriteTargetVerification verification = verifyConsultationWriteTarget(loggedInInfo, consultationRequestDao, requestId, demographicNo,
                        "Invalid demographic number for consultation fax: {}",
                        "Invalid consultation request id for consultation fax: {}");
                if (!verification.isVerified()) {
                    return consultationWriteTargetFailureResult(verification);
                }
                ConsultationWriteTarget target = verification.target();
                demographicNo = target.demographicNo();
                requestId = String.valueOf(target.consultationRequestId());
                requirePatientRecordAccessForDisclosure(loggedInInfo, target.demographicId(), submission);
            }

            String[] faxRecipients = request.getParameterValues("faxRecipients");
            HashSet<FaxRecipient> copytoRecipients = new HashSet<FaxRecipient>();

            if (faxRecipients != null) {
                for (String recipient : faxRecipients) {
                    ObjectNode jsonObject = (ObjectNode) objectMapper.readTree(recipient);
                    String fax = jsonObject.get("fax").asText();
                    String name = jsonObject.get("name").asText();
                    copytoRecipients.add(new FaxRecipient(name, fax));
                }
            }


            // call-back document descriptions into documents parameter.
            describeFaxCoverAttachments(request, loggedInInfo, requestId, demographicNo, consultationManager);

            List<FaxConfig>	accounts = faxManager.getFaxGatewayAccounts(loggedInInfo);

			// fax number that will display on the letterhead
	        request.setAttribute("letterheadFax", this.getLetterheadFax());
			// fax account that will be used to send the fax
			request.setAttribute("faxAccount", this.getFaxAccount());
			request.setAttribute("copyToRecipients", copytoRecipients);
			request.setAttribute("reqId", requestId);
			request.setAttribute("accounts", accounts);
			request.setAttribute("transactionType", TransactionType.CONSULTATION.name());
			request.setAttribute("transType", "consultRequest");
			
			return "fax";
			
		}

        // An Update that kept unavailable attachments names them on the confirmation page. The
        // redirect below starts a new request, which would drop the warnings, so forward to that
        // page instead, as "Update And Print Preview" does.
        if (request.getAttribute(DocumentAttachmentManager.ATTACHMENT_WARNINGS_ATTRIBUTE) instanceof Collection<?> warnings
                && !warnings.isEmpty()) {
            return SUCCESS;
        }
        String contextPath = request.getContextPath();
        String forward = contextPath + "/encounter/oscarConsultationRequest/ViewConfirmConsultationRequest?de=" + demographicNo;
        Object savedTransactionType = request.getAttribute("transType");
        if ("1".equals(savedTransactionType) || "2".equals(savedTransactionType)) {
            forward += "&transType=" + savedTransactionType;
        }
        // A genuine signature failure was flagged as a request attribute above, but this is a 302
        // redirect to a separate request, so request attributes do not survive. Re-encode the signal as
        // a query parameter (a non-sensitive constant) so the confirmation page can render the warning.
        if (Boolean.TRUE.equals(request.getAttribute(ATTR_SIGNATURE_NOT_APPLIED))) {
            forward += "&signatureNotApplied=1";
        }
        response.sendRedirect(forward);
        return NONE;
    }

    /**
     * The years a MariaDB DATE column supports (1000-9999). A date input accepts a five-digit year,
     * so a posted date outside them is refused rather than stored mangled or failing the save.
     */
    private static final int FIRST_STORABLE_YEAR = 1000;
    private static final int LAST_STORABLE_YEAR = 9999;

    /**
     * Whether every date this submission posts is either blank or a real calendar date.
     *
     * <p>Parsing is strict: the lenient {@code DateUtils.parseDate} this action used turned an
     * impossible date such as {@code 2026-02-30} into {@code 2026-03-02} and saved it as if the
     * clinician had typed it (issue #5272). Callers run this before the archive copy, the
     * signature and the consultation are written, so a refusal leaves nothing behind.</p>
     *
     * @param format the accepted patterns, as the save paths use them
     * @return {@code false} when any posted referral, appointment or follow-up date is not a real date
     */
    boolean postedDatesAreValid(String[] format) {
        for (String value : new String[]{getReferalDate(), getAppointmentDate(), getFollowUpDate()}) {
            // Blank, whitespace included, is "no date", exactly as the save paths read it, so a value
            // accepted here can never fail to parse after a side effect. Each save path decides
            // whether no date keeps or clears the stored one.
            if (StringUtils.isBlank(value)) {
                continue;
            }
            try {
                Calendar parsed = Calendar.getInstance();
                parsed.setTime(DateUtils.parseDateStrictly(value, format));
                int year = parsed.get(Calendar.YEAR);
                if (year < FIRST_STORABLE_YEAR || year > LAST_STORABLE_YEAR) {
                    return false;
                }
            } catch (ParseException e) {
                return false;
            }
        }
        return true;
    }

    /** Answers an impossible posted date with 400, before anything is written. */
    private String refuseInvalidDates() throws IOException {
        logger.warn("Consultation save refused: a posted date is not a real calendar date");
        response.sendError(HttpServletResponse.SC_BAD_REQUEST,
                "A consultation date is not a real calendar date. Nothing was saved; go back and correct it.");
        return NONE;
    }

    /**
     * The fax cover page's attachment lists.
     *
     * @param documents names of what the faxed packet contains
     * @param labsNotIncluded names of the attached labs the faxed PDF cannot draw (issue #4693)
     */
    record FaxCoverAttachments(List<String> documents, List<String> labsNotIncluded, List<String> attachmentsNotIncluded) {
    }

    static void describeFaxCoverAttachments(HttpServletRequest request, LoggedInInfo info, String requestId,
                                            String demographicNo, ConsultationManager manager) {
        FaxCoverAttachments attachments = faxCoverAttachments(info, requestId, demographicNo,
                LocaleUtils.resolveBundleLocale(request), manager);
        request.setAttribute("documents", attachments.documents());
        request.setAttribute(ConsultationLabsNotIncluded.REQUEST_ATTRIBUTE, attachments.labsNotIncluded());
        request.setAttribute(ConsultationAttachmentsNotIncluded.REQUEST_ATTRIBUTE, attachments.attachmentsNotIncluded());
    }

    /**
     * Names of the consultation's attachments for the fax cover page: what the faxed packet
     * contains, and, apart from those, the attached labs it cannot include.
     *
     * <p>Issue #3867: document descriptions, lab disciplines and eForm names are PHI, and the
     * lookups below resolve attachments by consultation id alone. The cover page lists only the
     * patient's own documents, HL7 labs (by listed lab type as well as number) and eForms, i.e. what the faxed packet itself contains
     * ({@code renderConsultationFormWithAttachments} applies the same filter). HRMs and forms are
     * already looked up per patient.</p>
     *
     * <p>Issue #4693: the CML, MDS, PathNet and unconfirmed-source labs the packet cannot draw are
     * named apart, from the same lab listing, so the sender knows before sending that the fax will
     * name them on a page instead of including them.</p>
     *
     * @param demographicNo the consultation's verified (stored) patient
     * @param locale the reader's locale for the lab names
     */
    static FaxCoverAttachments faxCoverAttachments(LoggedInInfo loggedInInfo, String requestId, String demographicNo,
                                                  Locale locale, ConsultationManager consultationManager) {
        AttachmentOwnershipService ownership = SpringUtils.getBean(AttachmentOwnershipService.class);
        Integer ownerDemographicNo = Integer.valueOf(demographicNo);
        List<String> documents = new ArrayList<>();
        List<EDoc> attachedDocumentList = ownership.retainOwned(DocumentType.DOC, ownerDemographicNo,
                EDocUtil.listDocs(loggedInInfo, demographicNo, requestId, EDocUtil.ATTACHED), EDoc::getDocId);
        CommonLabResultData commonLabResultData = new CommonLabResultData();
        List<LabResultData> listedLabs = commonLabResultData.populateLabResultsData(
                loggedInInfo, demographicNo, requestId, CommonLabResultData.ATTACHED);
        List<LabResultData> attachedLabList = ownership.retainOwned(DocumentType.LAB, ownerDemographicNo,
                AttachmentOwnershipService.renderableLabsOnly(listedLabs), LabResultData::getSegmentID);
        List<String> labsNotIncluded = ConsultationLabsNotIncluded.describe(
                AttachmentOwnershipService.labsNotRenderable(listedLabs), locale);

        List<EctFormData.PatientForm> attachedFormsList = consultationManager.getAttachedForms(loggedInInfo, Integer.parseInt(requestId), Integer.parseInt(demographicNo));

        List<EFormData> attachedEFormsList = ownership.retainOwned(DocumentType.EFORM, ownerDemographicNo,
                consultationManager.getAttachedEForms(requestId),
                eForm -> eForm.getId() == null ? null : String.valueOf(eForm.getId()));

        ArrayList<HashMap<String, ? extends Object>> attachedHRMDocumentsList = consultationManager.getAttachedHRMDocuments(loggedInInfo, demographicNo, requestId);

        if (attachedDocumentList != null) {
            for (EDoc documentItem : attachedDocumentList) {
                String description = documentItem.getDescription();
                if (StringUtils.isEmpty(description)) {
                    description = documentItem.getFileName();
                }
                documents.add(description);
            }
        }

        if (attachedLabList != null) {
            for (LabResultData labResultData : attachedLabList) {
                documents.add(labResultData.getDisciplineDisplayString());
            }
        }

        if (attachedFormsList != null && !attachedFormsList.isEmpty()) {
            for (EctFormData.PatientForm attachedForm : attachedFormsList) {
                documents.add(attachedForm.formName);
            }
        }

        if (attachedEFormsList != null && !attachedEFormsList.isEmpty()) {
            for (EFormData attachedEForm : attachedEFormsList) {
                documents.add(attachedEForm.getFormName());
            }
        }

        if (attachedHRMDocumentsList != null && !attachedHRMDocumentsList.isEmpty()) {
            for (HashMap<String, ? extends Object> attachedHRMDocument : attachedHRMDocumentsList) {
                documents.add(attachedHRMDocument.get("name") + "");
            }
        }
        return new FaxCoverAttachments(documents, labsNotIncluded,
                ConsultationAttachmentsNotIncluded.describe(consultationManager, loggedInInfo,
                        Integer.parseInt(requestId), attachedFormsList, attachedHRMDocumentsList, locale));
    }

    private boolean persistManualSignatureForRendering(LoggedInInfo loggedInInfo, String requestId, String demographicNo,
                                                       boolean newSignature, String submittedSignatureImg,
                                                       String manualSignatureRequestId, String signatureProviderNo) {
        if (!newSignature) {
            return true;
        }

        Integer demographicId = parseUpdateInteger(demographicNo,
                "Invalid demographic number for consultation print preview signature: {}",
                INVALID_DEMOGRAPHIC_NUMBER);
        if (demographicId == null) {
            request.setAttribute(ATTR_ERROR_MESSAGE, CONSULT_PREVIEW_UNAVAILABLE_PREFIX + "Invalid demographic number.");
            return false;
        }

        Integer parsedConsultationRequestId = parseUpdateInteger(requestId,
                "Invalid consultation request id for print preview signature update: {}",
                INVALID_CONSULTATION_REQUEST_ID);
        if (parsedConsultationRequestId == null) {
            request.setAttribute(ATTR_ERROR_MESSAGE, CONSULT_PREVIEW_UNAVAILABLE_PREFIX + INVALID_CONSULTATION_REQUEST_ID + ".");
            return false;
        }
        int consultationRequestId = parsedConsultationRequestId;

        // The signature pad's Print Preview can itself update the parent row. Serialize it with
        // ordinary saves and return a fresh token only for this form's own successful mutation.
        record SignaturePreview(ConsultationPreviewSignatureOutcome outcome, String refreshedVersion) { }
        ConsultationPreviewSignatureOutcome outcome;
        try {
            var transaction = new org.springframework.transaction.support.TransactionTemplate(
                    SpringUtils.getBean(org.springframework.transaction.PlatformTransactionManager.class));
            transaction.setIsolationLevel(org.springframework.transaction.TransactionDefinition.ISOLATION_READ_COMMITTED);
            Optional<SignaturePreview> result = transaction.execute(status -> {
                if (!lockConsultationPatient(demographicId)) return Optional.empty();
                var requests = SpringUtils.getBean(ConsultationRequestDao.class);
                ConsultationRequest current = requests.lockForEdit(consultationRequestId);
                if (current == null || !demographicId.equals(current.getDemographicId())) {
                    throw new SecurityException(CONSULTATION_REQUEST_UNAVAILABLE);
                }
                String[] posted = request.getParameterValues(ConsultationEditVersion.PARAMETER);
                if (posted == null || posted.length != 1 || !storedEditVersion(current).equals(posted[0])) {
                    return Optional.empty();
                }
                var saved = consultationSignatureService.saveManualSignatureForPreview(loggedInInfo, consultationRequestId,
                        demographicId, submittedSignatureImg, manualSignatureRequestId, signatureProviderNo);
                String version = null;
                if (saved.isSaved()) {
                    // lastUpdateDate is assigned during flush and stored with the database's precision.
                    requests.flush();
                    version = storedEditVersion(requests.lockForEdit(consultationRequestId));
                }
                return Optional.of(new SignaturePreview(saved, version));
            });
            if (result.isEmpty()) {
                request.setAttribute("consultationEditConflict", Boolean.TRUE);
                request.setAttribute(ATTR_ERROR_MESSAGE, ResourceBundle.getBundle("oscarResources", request.getLocale())
                        .getString("consultation.editConflict.message"));
                return false;
            }
            SignaturePreview preview = result.orElseThrow();
            outcome = preview.outcome();
            if (preview.refreshedVersion() != null) response.setHeader(EDIT_VERSION_HEADER, preview.refreshedVersion());
        } catch (DataAccessException | PersistenceException | TransactionException e) {
            logger.error("Unable to persist captured consultation signature before print preview (requestId={}, provider={})",
                    consultationRequestId, LogSafe.sanitize(signatureProviderNo), e);
            // Preserve preview access and warn the provider; the failed signature is not applied to the generated PDF.
            warnSignatureNotApplied();
            return true;
        }
        if (outcome.isSaved()) {
            this.setSignatureImg(outcome.signatureId());
            request.setAttribute(ATTR_PREVIEW_SIGNATURE_IMG, outcome.signatureId());
            return true;
        }
        if (outcome.status() == ConsultationPreviewSignatureOutcome.Status.PERSIST_FAILED) {
            warnSignatureNotApplied();
            return true;
        }
        if (outcome.status() == ConsultationPreviewSignatureOutcome.Status.NOT_CAPTURED) {
            return true;
        }
        if (outcome.status() == ConsultationPreviewSignatureOutcome.Status.REQUEST_NOT_FOUND) {
            request.setAttribute(ATTR_ERROR_MESSAGE, CONSULT_PREVIEW_UNAVAILABLE_MESSAGE);
            return false;
        }

        request.setAttribute(ATTR_ERROR_MESSAGE, CONSULT_PREVIEW_UNAVAILABLE_MESSAGE);
        return false;
    }

    private void warnSignatureNotApplied() {
        request.setAttribute(ATTR_SIGNATURE_NOT_APPLIED, Boolean.TRUE);
        request.setAttribute(ATTR_WARNING_MESSAGE, SIGNATURE_NOT_APPLIED_WARNING);
        request.setAttribute(ConsultationSignatureService.SUPPRESS_SIGNATURE_ATTRIBUTE, Boolean.TRUE);
    }

    /**
     * Creates a consultation request extension entry for storing custom form fields.
     *
     * <p>Extension entries store additional key-value data beyond the core consultation
     * request fields, identified by the {@code ext_} parameter name prefix.</p>
     *
     * @param requestId int the consultation request ID
     * @param name      String the extension key (parameter name after "ext_" prefix)
     * @param value     String the extension value
     * @return ConsultationRequestExt the new extension entry ready for persistence
     */
    private ConsultationRequestExt createExtEntry(int requestId, String name, String value) {
        ConsultationRequestExt obj = new ConsultationRequestExt();
        obj.setDateCreated(new Date());
        obj.setKey(name);
        obj.setValue(value);
        obj.setRequestId(requestId);
        return obj;
    }

    /**
     * Renders the consultation form with all attachments as a base64-encoded PDF.
     *
     * <p>Sets the generated PDF and a suggested filename as request attributes for
     * the print preview page. Returns false and sets an error message attribute
     * if PDF generation fails.</p>
     *
     * @param request       HttpServletRequest the current request
     * @param response      HttpServletResponse the current response
     * @param requestId     String the consultation request ID
     * @param demographicNo String the patient demographic number
     * @return boolean true if PDF generation succeeded, false on error
     */
    private boolean renderConsultationFormWithAttachments(HttpServletRequest request, HttpServletResponse response, String requestId, String demographicNo) {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        request.setAttribute("reqId", requestId);
        request.setAttribute("demographicId", demographicNo);
        String fileName = generateFileName(loggedInInfo, Integer.parseInt(demographicNo));
        String base64PDF = "";
        Path pdfPath = null;
        String submission = getSubmission();
        boolean preview = submission != null && Ascii.equalsIgnoreCase("And Print Preview", submission);
        Object previousAllow = request.getAttribute(DocumentAttachmentManager.ALLOW_SKIPPED_ATTACHMENTS_ATTRIBUTE);
        try {
            request.setAttribute(DocumentAttachmentManager.ALLOW_SKIPPED_ATTACHMENTS_ATTRIBUTE, Boolean.TRUE);
            pdfPath = documentAttachmentManager.renderConsultationFormWithAttachments(request, response);
            List<ConsultAttachmentWarning> warnings = ConsultAttachmentWarning.fromRequest(request);
            if ((!warnings.isEmpty() || request.getParameter(ConsultAttachmentApprovalService.TOKEN) != null)
                    && SpringUtils.getBean(ConsultAttachmentApprovalService.class)
                    .requiresReview(request, loggedInInfo, requestId, demographicNo, preview ? Operation.PREVIEW : Operation.PRINT, warnings)) {
                return false;
            }
            base64PDF = documentAttachmentManager.convertPDFToBase64(pdfPath);
        } catch (PDFGenerationException e) {
            // Neither application logs nor the browser may receive renderer paths or causes.
            logger.error("Consultation attachment rendering failed ({})", e.getClass().getSimpleName());
            request.setAttribute(ATTR_ERROR_MESSAGE, printFailureMessage(request));
            return false;
        } finally {
            if (previousAllow == null) request.removeAttribute(DocumentAttachmentManager.ALLOW_SKIPPED_ATTACHMENTS_ATTRIBUTE);
            else request.setAttribute(DocumentAttachmentManager.ALLOW_SKIPPED_ATTACHMENTS_ATTRIBUTE, previousAllow);
            // The base64 copy (or warning decision) owns the response now. Never retain patient PDFs.
            if (pdfPath != null && PathValidationUtils.isInApplicationTempDirectory(pdfPath.toFile())) {
                try { java.nio.file.Files.deleteIfExists(pdfPath); }
                catch (IOException e) { logger.warn("Could not delete temporary consultation PDF"); }
            }
        }

        request.setAttribute("consultPDFName", fileName);
        request.setAttribute("consultPDF", base64PDF);
        request.setAttribute("isPreviewReady", "true");
        return true;
    }

    private static String printFailureMessage(HttpServletRequest request) {
        List<ConsultAttachmentWarning> notRendered = ConsultAttachmentWarning.notRenderedOnly(
                ConsultAttachmentWarning.fromRequest(request));
        if (notRendered.isEmpty()) {
            return PRINT_PREVIEW_ERROR_MESSAGE;
        }
        return MessageFormat.format(
                ConsultAttachmentWarning.bundleText(request.getLocale(), "encounter.oscarConsultationRequest.attachmentWarning.printBlocked"),
                ConsultAttachmentWarning.formatNames(notRendered, request.getLocale()));
    }

    /**
     * Writes a JSON response containing the base64-encoded PDF, filename, and any error message.
     *
     * @param request  HttpServletRequest containing the PDF data and filename as attributes
     * @param response HttpServletResponse where the JSON is written
     */
    // FindSecBugs XSS_SERVLET: response is JSON/encoded/static/binary/text content, not an HTML XSS sink.
    @SuppressFBWarnings(value = "XSS_SERVLET", justification = "response is JSON/encoded/static/binary/text content, not an HTML XSS sink")
    private void generatePDFResponse(HttpServletRequest request, HttpServletResponse response) {
        ObjectNode json = objectMapper.createObjectNode();
        json.put("consultPDF", (String) request.getAttribute("consultPDF"));
        json.put("consultPDFName", (String) request.getAttribute("consultPDFName"));
        json.put(ConsultAttachmentApprovalService.REVIEW_REQUIRED,
                Boolean.TRUE.equals(request.getAttribute(ConsultAttachmentApprovalService.REVIEW_REQUIRED)));
        json.put(ConsultAttachmentApprovalService.TOKEN, (String) request.getAttribute(ConsultAttachmentApprovalService.TOKEN));
        // One sentence per left-out attachment, in the reader's language, naming its type and id.
        ArrayNode attachmentWarnings = json.putArray(DocumentAttachmentManager.ATTACHMENT_WARNINGS_ATTRIBUTE);
        for (ConsultAttachmentWarning warning : ConsultAttachmentWarning.fromRequest(request)) {
            attachmentWarnings.add(warning.format(request.getLocale()));
        }
        json.put(ATTR_ERROR_MESSAGE, (String) request.getAttribute(ATTR_ERROR_MESSAGE));
        json.put(ATTR_WARNING_MESSAGE, previewWarning(request));
        json.put(ATTR_SIGNATURE_IMG, (String) request.getAttribute(ATTR_PREVIEW_SIGNATURE_IMG));
        try {
            if (!response.isCommitted()) {
                response.resetBuffer();
            }
            response.setStatus(Boolean.TRUE.equals(request.getAttribute("consultationEditConflict"))
                    ? HttpServletResponse.SC_CONFLICT : HttpServletResponse.SC_OK);
            response.setCharacterEncoding("UTF-8");
            response.setContentType("application/json;charset=UTF-8");
            byte[] jsonBytes = json.toString().getBytes(StandardCharsets.UTF_8);
            response.setContentLength(jsonBytes.length);
            response.getOutputStream().write(jsonBytes);
            response.getOutputStream().flush();
        } catch (IOException | IllegalStateException e) {
            // IOException: write/flush failed (often a client disconnect). IllegalStateException:
            // a response-pipeline state bug or a post-commit client disconnect.
            logger.error("Unable to write consultation print preview JSON response ({})", e.getClass().getSimpleName());
            // Own the error response: if nothing has been committed yet, send a real 500 so the
            // client's response.json() handler surfaces the failure instead of a truncated 200.
            if (!response.isCommitted()) {
                try {
                    response.sendError(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
                } catch (IOException | IllegalStateException sendErrorException) {
                    logger.error("Unable to send error response for consultation print preview ({})", sendErrorException.getClass().getSimpleName());
                }
            }
        }
    }

    private HttpServletResponse createRenderOnlyResponse(HttpServletResponse response) {
        return new RenderOnlyResponseWrapper(response);
    }

    private static final class RenderOnlyResponseWrapper extends HttpServletResponseWrapper {
        private final StringWriter body = new StringWriter();
        private final PrintWriter writer = new PrintWriter(body);
        private final ServletOutputStream outputStream = new ServletOutputStream() {
            @Override
            public boolean isReady() {
                return true;
            }

            @Override
            public void setWriteListener(WriteListener writeListener) {
                // Intentionally ignored; this wrapper discards nested render output.
            }

            @Override
            public void write(int value) {
                // Intentionally ignored; the final AJAX response is written separately.
            }
        };
        private int status = HttpServletResponse.SC_OK;
        private String contentType;
        private String characterEncoding;

        RenderOnlyResponseWrapper(HttpServletResponse response) {
            super(response);
        }

        @Override
        public PrintWriter getWriter() {
            return writer;
        }

        @Override
        public ServletOutputStream getOutputStream() {
            return outputStream;
        }

        @Override
        public void sendError(int statusCode) {
            status = statusCode;
        }

        @Override
        public void sendError(int statusCode, String message) {
            status = statusCode;
        }

        @Override
        public void sendRedirect(String location) {
            status = HttpServletResponse.SC_FOUND;
        }

        @Override
        public void setStatus(int statusCode) {
            status = statusCode;
        }

        @Override
        public int getStatus() {
            return status;
        }

        @Override
        public void flushBuffer() {
            writer.flush();
        }

        @Override
        public void resetBuffer() {
            body.getBuffer().setLength(0);
        }

        @Override
        public void reset() {
            resetBuffer();
            status = HttpServletResponse.SC_OK;
            contentType = null;
            characterEncoding = null;
        }

        @Override
        public boolean isCommitted() {
            return false;
        }

        @Override
        public void addCookie(Cookie cookie) {
            // Intentionally ignored; nested cookies must not leak to the caller response.
        }

        @Override
        public void setHeader(String name, String value) {
            // Intentionally ignored; nested headers must not leak to the caller response.
        }

        @Override
        public void addHeader(String name, String value) {
            // Intentionally ignored; nested headers must not leak to the caller response.
        }

        @Override
        public void setDateHeader(String name, long date) {
            // Intentionally ignored; nested headers must not leak to the caller response.
        }

        @Override
        public void addDateHeader(String name, long date) {
            // Intentionally ignored; nested headers must not leak to the caller response.
        }

        @Override
        public void setIntHeader(String name, int value) {
            // Intentionally ignored; nested headers must not leak to the caller response.
        }

        @Override
        public void addIntHeader(String name, int value) {
            // Intentionally ignored; nested headers must not leak to the caller response.
        }

        @Override
        public void setContentLength(int length) {
            // Intentionally ignored; nested content length must not leak to JSON output.
        }

        @Override
        public void setContentLengthLong(long length) {
            // Intentionally ignored; nested content length must not leak to JSON output.
        }

        @Override
        public void setContentType(String contentType) {
            this.contentType = contentType;
        }

        @Override
        public String getContentType() {
            return contentType;
        }

        @Override
        public void setCharacterEncoding(String characterEncoding) {
            this.characterEncoding = characterEncoding;
        }

        @Override
        public String getCharacterEncoding() {
            return characterEncoding != null ? characterEncoding : super.getCharacterEncoding();
        }
    }

    /**
     * The Print reply's warning, raised as an alert after the download: the signature warning, if
     * any, then the attached labs the PDF could not include (issue #4693), which the packet names
     * on a page after the letter.
     *
     * @return the warning, or {@code null} when there is nothing to warn about
     */
    private static String previewWarning(HttpServletRequest request) {
        List<String> warnings = new ArrayList<>();
        Object signatureWarning = request.getAttribute(ATTR_WARNING_MESSAGE);
        if (signatureWarning instanceof String text && !text.isBlank()) {
            warnings.add(text);
        }
        if (request.getAttribute(ConsultationLabsNotIncluded.REQUEST_ATTRIBUTE) instanceof List<?> names && !names.isEmpty()) {
            List<String> labNames = new ArrayList<>(names.size());
            for (Object name : names) {
                labNames.add(String.valueOf(name));
            }
            warnings.add(ConsultationLabsNotIncluded.previewWarning(labNames, LocaleUtils.resolveBundleLocale(request)));
        }
        if (request.getAttribute(ConsultationAttachmentsNotIncluded.REQUEST_ATTRIBUTE) instanceof List<?> names && !names.isEmpty()) {
            warnings.add(ConsultationAttachmentsNotIncluded.previewWarning(
                    names.stream().map(String::valueOf).toList(), LocaleUtils.resolveBundleLocale(request)));
        }
        return warnings.isEmpty() ? null : String.join("\n\n", warnings);
    }

    /**
     * Generates a PDF filename in the format {@code yyyy_MM_dd_LastName.pdf} for the given patient.
     *
     * @param loggedInInfo  LoggedInInfo the authenticated session context
     * @param demographicNo int the patient demographic number
     * @return String the generated filename
     */
    private String generateFileName(LoggedInInfo loggedInInfo, int demographicNo) {
        DemographicManager demographicManager = SpringUtils.getBean(DemographicManager.class);
        String demographicLastName = demographicManager.getDemographicFormattedName(loggedInInfo, demographicNo).split(", ")[0];

        Date currentDate = new Date();
        SimpleDateFormat dateFormat = new SimpleDateFormat("yyyy_MM_dd");
        String formattedDate = dateFormat.format(currentDate);

        return formattedDate + "_" + demographicLastName + ".pdf";
    }

    String allergies;

    String appointmentDate;

    String appointmentHour;

    String appointmentMinute;

    String appointmentNotes;

    String appointmentPm;

    String appointmentTime;

    String clinicalInformation;

    String concurrentProblems;

    String currentMedications;

    String demographicNo;

    // Patient Will Book Field, can be either "1" or "0"
    String patientWillBook;

    String providerNo;

    String reasonForConsultation;

    String referalDate;

    String requestId;

    String sendTo;

    String service;

    String specialist;

    String status;

    String submission;

    String urgency;

    //multi-site
    String siteName;

    private String signatureImg;
    private String patientFirstName;
    private String patientLastName;
    private String patientAddress;
    private String patientPhone;
    private String patientWPhone;
    private String patientCellPhone;
    private String patientEmail;
    private String patientDOB;
    private String patientSex;
    private String patientHealthNum;
    private String patientHealthCardVersionCode;
    private String patientHealthCardType;
    private String patientAge;
    private String providerName;
    private String professionalSpecialistName;
    private String professionalSpecialistPhone;
    private String professionalSpecialistAddress;
    private String followUpDate;
    private boolean eReferral = false;
    private String eReferralService = "";
    private String eReferralId = null;
    private Integer hl7TextMessageId;

    private String letterheadName, letterheadAddress, letterheadPhone, letterheadFax;

    private Integer fdid;
    private String source;

    private String appointmentInstructions;
    private String appointmentInstructionsLabel;

    private String[] docNo;
    private String[] labNo;

	private String[] formNo;
	private String[] eFormNo;
	private String[] hrmNo;

	private String faxAccount;


    public String getProfessionalSpecialistName() {
        return (StringUtils.trimToEmpty(professionalSpecialistName));
    }

    @StrutsParameter
    public void setProfessionalSpecialistName(String professionalSpecialistName) {
        this.professionalSpecialistName = professionalSpecialistName;
    }

    public String getProfessionalSpecialistPhone() {
        return (StringUtils.trimToEmpty(professionalSpecialistPhone));
    }

    @StrutsParameter
    public void setProfessionalSpecialistPhone(String professionalSpecialistPhone) {
        this.professionalSpecialistPhone = professionalSpecialistPhone;
    }

    public String getProfessionalSpecialistAddress() {
        return (StringUtils.trimToEmpty(professionalSpecialistAddress));
    }

    @StrutsParameter
    public void setProfessionalSpecialistAddress(String professionalSpecialistAddress) {
        this.professionalSpecialistAddress = professionalSpecialistAddress;
    }

    public boolean iseReferral() {
        return eReferral;
    }

    @StrutsParameter
    public void seteReferral(boolean eReferral) {
        this.eReferral = eReferral;
    }

    public String geteReferralService() {
        return eReferralService;
    }

    @StrutsParameter
    public void seteReferralService(String eReferralService) {
        this.eReferralService = eReferralService;
    }

    public String geteReferralId() {
        return eReferralId;
    }

    @StrutsParameter
    public void seteReferralId(String eReferralId) {
        this.eReferralId = eReferralId;
    }

    public String getProviderName() {
        return (StringUtils.trimToEmpty(providerName));
    }

    @StrutsParameter
    public void setProviderName(String providerName) {
        this.providerName = providerName;
    }

    public String getPatientAge() {
        return (StringUtils.trimToEmpty(patientAge));
    }

    @StrutsParameter
    public void setPatientAge(String patientAge) {
        this.patientAge = patientAge;
    }

    public String getAllergies() {
        return (StringUtils.trimToEmpty(allergies));
    }

    public String getAppointmentDate() {
        return (StringUtils.trimToEmpty(appointmentDate));
    }

    public String getAppointmentHour() {
        return (StringUtils.trimToEmpty(appointmentHour));
    }

    public String getAppointmentMinute() {
        return (StringUtils.trimToEmpty(appointmentMinute));
    }

    public String getAppointmentNotes() {
        return (StringUtils.trimToEmpty(appointmentNotes));
    }

    public String getAppointmentPm() {
        return (StringUtils.trimToEmpty(appointmentPm));
    }

    public String getAppointmentTime() {
        return (StringUtils.trimToEmpty(appointmentTime));
    }

    public String getClinicalInformation() {
        return (StringUtils.trimToEmpty(clinicalInformation));
    }

    public String getConcurrentProblems() {
        return (StringUtils.trimToEmpty(concurrentProblems));
    }

    public String getCurrentMedications() {
        return (StringUtils.trimToEmpty(currentMedications));
    }

    public String getDemographicNo() {
        return (StringUtils.trimToEmpty(demographicNo));
    }

    public String getPatientWillBook() {
        return patientWillBook;
    }

    public String getProviderNo() {
        return (StringUtils.trimToEmpty(providerNo));
    }

    public String getReasonForConsultation() {
        return (StringUtils.trimToEmpty(reasonForConsultation));
    }

    public String getReferalDate() {
        return (StringUtils.trimToEmpty(referalDate));
    }

    public String getRequestId() {
        return (StringUtils.trimToEmpty(requestId));
    }

    public String getSendTo() {
        return (StringUtils.trimToEmpty(sendTo));
    }

    public String getService() {
        return (StringUtils.trimToEmpty(service));
    }

    public String getSpecialist() {
        return (StringUtils.trimToEmpty(specialist));
    }

    public String getStatus() {
        return (StringUtils.trimToEmpty(status));
    }

    public String getSubmission() {
        return (StringUtils.trimToEmpty(submission));
    }

    public String getUrgency() {
        return (StringUtils.trimToEmpty(urgency));
    }


    @StrutsParameter
    public void setAllergies(String str) {
        allergies = str;
    }

    @StrutsParameter
    public void setAppointmentDate(String str) {
        appointmentDate = str;
    }

    @StrutsParameter
    public void setAppointmentHour(String str) {
        appointmentHour = str;
    }

    @StrutsParameter
    public void setAppointmentMinute(String str) {
        appointmentMinute = str;
    }

    @StrutsParameter
    public void setAppointmentNotes(String str) {
        appointmentNotes = str;
    }

    @StrutsParameter
    public void setAppointmentPm(String str) {
        appointmentPm = str;
    }

    @StrutsParameter
    public void setAppointmentTime(String str) {
        appointmentTime = str;
    }

    @StrutsParameter
    public void setClinicalInformation(String str) {
        clinicalInformation = str;
    }

    @StrutsParameter
    public void setConcurrentProblems(String str) {
        concurrentProblems = str;
    }

    @StrutsParameter
    public void setCurrentMedications(String str) {
        currentMedications = str;
    }

    @StrutsParameter
    public void setDemographicNo(String str) {
        demographicNo = str;
    }

    @StrutsParameter
    public void setPatientWillBook(String str) {
        this.patientWillBook = str;
    }

    @StrutsParameter
    public void setProviderNo(String str) {
        providerNo = str;
    }

    @StrutsParameter
    public void setReasonForConsultation(String str) {
        reasonForConsultation = str;
    }

    @StrutsParameter
    public void setReferalDate(String str) {
        referalDate = str;
    }

    @StrutsParameter
    public void setRequestId(String str) {
        requestId = str;
    }

    @StrutsParameter
    public void setSendTo(String str) {
        sendTo = str;
    }

    @StrutsParameter
    public void setService(String str) {
        service = str;
    }

    @StrutsParameter
    public void setSpecialist(String str) {
        specialist = str;
    }

    @StrutsParameter
    public void setStatus(String str) {
        status = str;
    }

    @StrutsParameter
    public void setSubmission(String str) {
        submission = str;
    }

    @StrutsParameter
    public void setUrgency(String str) {
        urgency = str;
    }

    public String getPatientName() {
        return (StringUtils.trimToEmpty(patientLastName + ", " + patientFirstName));
    }

    public String getPatientAddress() {
        return (StringUtils.trimToEmpty(patientAddress));
    }

    @StrutsParameter
    public void setPatientAddress(String patientAddress) {
        this.patientAddress = patientAddress;
    }

    public String getPatientPhone() {
        return (StringUtils.trimToEmpty(patientPhone));
    }

    @StrutsParameter
    public void setPatientPhone(String patientPhone) {
        this.patientPhone = patientPhone;
    }

    public String getPatientWPhone() {
        return (StringUtils.trimToEmpty(patientWPhone));
    }

    @StrutsParameter
    public void setPatientWPhone(String patientWPhone) {
        this.patientWPhone = patientWPhone;
    }

    public String getPatientCellPhone() {
        return StringUtils.trimToEmpty(patientCellPhone);
    }

    @StrutsParameter
    public void setPatientCellPhone(String patientCellPhone) {
        this.patientCellPhone = patientCellPhone;
    }

    @StrutsParameter
    public void setPatientEmail(String patientEmail) {
        this.patientEmail = patientEmail;
    }

    public String getPatientEmail() {
        return (StringUtils.trimToEmpty(patientEmail));
    }

    public String getPatientDOB() {
        return (StringUtils.trimToEmpty(patientDOB));
    }

    @StrutsParameter
    public void setPatientDOB(String patientDOB) {
        this.patientDOB = patientDOB;
    }

    public String getPatientSex() {
        return (StringUtils.trimToEmpty(patientSex));
    }

    @StrutsParameter
    public void setPatientSex(String patientSex) {
        this.patientSex = patientSex;
    }

    public String getPatientHealthNum() {
        return (StringUtils.trimToEmpty(patientHealthNum));
    }

    @StrutsParameter
    public void setPatientHealthNum(String patientHealthNum) {
        this.patientHealthNum = patientHealthNum;
    }

    public String getPatientHealthCardVersionCode() {
        return (StringUtils.trimToEmpty(patientHealthCardVersionCode));
    }

    @StrutsParameter
    public void setPatientHealthCardVersionCode(String patientHealthCardVersionCode) {
        this.patientHealthCardVersionCode = patientHealthCardVersionCode;
    }

    public String getPatientHealthCardType() {
        return (StringUtils.trimToEmpty(patientHealthCardType));
    }

    @StrutsParameter
    public void setPatientHealthCardType(String patientHealthCardType) {
        this.patientHealthCardType = patientHealthCardType;
    }

    public Integer getHl7TextMessageId() {
        return hl7TextMessageId;
    }

    @StrutsParameter
    public void setHl7TextMessageId(Integer hl7TextMessageId) {
        this.hl7TextMessageId = hl7TextMessageId;
    }

    public String getPatientFirstName() {
        return patientFirstName;
    }

    @StrutsParameter
    public void setPatientFirstName(String patientFirstName) {
        this.patientFirstName = patientFirstName;
    }

    public String getPatientLastName() {
        return patientLastName;
    }

    @StrutsParameter
    public void setPatientLastName(String patientLastName) {
        this.patientLastName = patientLastName;
    }

    /**
     * Returns the follow-up date for the consultation request.
     *
     * @return String the follow-up date in yyyy-MM-dd or yyyy/MM/dd format
     */
    public String getFollowUpDate() {
        return followUpDate;
    }

    /**
     * Sets the follow-up date for the consultation request.
     *
     * @param followUpDate String the follow-up date in yyyy-MM-dd or yyyy/MM/dd format
     */
    @StrutsParameter
    public void setFollowUpDate(String followUpDate) {
        this.followUpDate = followUpDate;
    }

    public String getSiteName() {
        if (siteName == null) {
            siteName = new String();
        }
        return siteName;
    }

    @StrutsParameter
    public void setSiteName(String str) {
        this.siteName = str;
    }

    public String getSignatureImg() {
        return signatureImg;
    }

    @StrutsParameter
    public void setSignatureImg(String signatureImg) {
        this.signatureImg = signatureImg;
    }

    public String getLetterheadName() {
        return letterheadName;
    }

    @StrutsParameter
    public void setLetterheadName(String letterheadName) {
        this.letterheadName = letterheadName;
    }

    public String getLetterheadAddress() {
        return letterheadAddress;
    }

    @StrutsParameter
    public void setLetterheadAddress(String letterheadAddress) {
        this.letterheadAddress = letterheadAddress;
    }

    public String getLetterheadPhone() {
        return letterheadPhone;
    }

    @StrutsParameter
    public void setLetterheadPhone(String letterheadPhone) {
        this.letterheadPhone = letterheadPhone;
    }

    public String getLetterheadFax() {
        return letterheadFax;
    }

    @StrutsParameter
    public void setLetterheadFax(String letterheadFax) {
        this.letterheadFax = letterheadFax;
    }

    public Integer getFdid() {
        return fdid;
    }

    @StrutsParameter
    public void setFdid(Integer fdid) {
        this.fdid = fdid;
    }

    public String getSource() {
        return source;
    }

    @StrutsParameter
    public void setSource(String source) {
        this.source = source;
    }

    public String getAppointmentInstructions() {
        return appointmentInstructions;
    }

    @StrutsParameter
    public void setAppointmentInstructions(String appointmentInstructions) {
        this.appointmentInstructions = appointmentInstructions;
    }

    public String getAppointmentInstructionsLabel() {
        return appointmentInstructionsLabel;
    }

    @StrutsParameter
    public void setAppointmentInstructionsLabel(String appointmentInstructionsLabel) {
        this.appointmentInstructionsLabel = appointmentInstructionsLabel;
    }

    public String[] getDocNo() {
        if (docNo == null) {
            return new String[]{};
        }
        return docNo;
    }

    @StrutsParameter
    public void setDocNo(String[] docNo) {
        this.docNo = docNo;
    }

    public String[] getLabNo() {
        if (labNo == null) {
            return new String[]{};
        }
        return labNo;
    }

    @StrutsParameter
    public void setLabNo(String[] labNo) {
        this.labNo = labNo;
    }

    public String[] getFormNo() {
        if (formNo == null) {
            return new String[]{};
        }
        return formNo;
    }

    @StrutsParameter
    public void setFormNo(String[] formNo) {
        this.formNo = formNo;
    }

    public String[] geteFormNo() {
        if (eFormNo == null) {
            return new String[]{};
        }
        return eFormNo;
    }

    @StrutsParameter
    public void seteFormNo(String[] eFormNo) {
        this.eFormNo = eFormNo;
    }

	public String[] getHrmNo() {
		if (hrmNo == null) {
			return new String[]{};
		}
		return hrmNo;
	}
	
	@StrutsParameter
	public void setHrmNo(String[] hrmNo) {
		this.hrmNo = hrmNo;
	}

	public String getFaxAccount() {
		return faxAccount;
	}

	@StrutsParameter
	public void setFaxAccount(String faxAccount) {
		this.faxAccount = faxAccount;
	}
}
