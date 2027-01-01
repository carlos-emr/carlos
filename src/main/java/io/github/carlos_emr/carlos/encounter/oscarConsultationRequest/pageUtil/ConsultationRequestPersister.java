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

import java.util.Date;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.ConsultDocsDao;
import io.github.carlos_emr.carlos.commn.dao.ConsultationRequestDao;
import io.github.carlos_emr.carlos.commn.dao.ConsultationRequestExtDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.model.ConsultationRequest;
import io.github.carlos_emr.carlos.commn.model.ConsultationRequestExt;
import io.github.carlos_emr.carlos.commn.model.DigitalSignature;
import io.github.carlos_emr.carlos.commn.model.enumerator.DocumentType;
import io.github.carlos_emr.carlos.commn.model.enumerator.ModuleType;
import io.github.carlos_emr.carlos.documentManager.DocumentAttachmentManager;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.managers.ConsultationManager;
import io.github.carlos_emr.carlos.managers.ConsultationPreviewSignatureOutcome;
import io.github.carlos_emr.carlos.managers.ConsultationSignatureService;
import io.github.carlos_emr.carlos.managers.ConsultationStampOutcome;
import io.github.carlos_emr.carlos.managers.DigitalSignatureManager;
import io.github.carlos_emr.carlos.managers.SignatureReference;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.time.DateUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Stores consultation requests with their signature, their further fields and the attached records.
 *
 * <p>Every write takes the lock of the patient first and then that of the request, as revisions of an eForm do,
 * and compares the version that the form shows only after that: what a colleague has stored in the meantime is
 * neither overwritten nor missed.</p>
 *
 * @since 2026-12-31
 */
@Service
public class ConsultationRequestPersister {

    private static final Logger logger = MiscUtils.getLogger();

    private final ConsultationRequestDao consultationRequestDao;
    private final ConsultationRequestExtDao consultationRequestExtDao;
    private final ConsultDocsDao consultDocsDao;
    private final DemographicDao demographicDao;
    private final ConsultationManager consultationManager;
    private final DocumentAttachmentManager documentAttachmentManager;
    private final DigitalSignatureManager digitalSignatureManager;
    private final ConsultationSignatureService consultationSignatureService;
    private final PlatformTransactionManager transactionManager;

    /**
     * A form that has passed every check.
     *
     * @param extensions the further fields by their name; {@code null} for one that is to be removed
     */
    record Submission(ConsultationRequestForm form, int demographicId, ConsultationPostedDates dates,
                      ConsultationSubmittedSignature signature, ConsultationConsultantSelection consultant,
                      Map<String, String> extensions) {
    }

    /** @param signatureNotApplied whether the request was stored without the signature that the user gave */
    record Saved(int requestId, boolean signatureNotApplied) {
    }

    /** @param version the version of the request once the signature is stored; {@code null} if it was not */
    record PreviewSignature(ConsultationPreviewSignatureOutcome outcome, String version) {
    }

    /** @param id the number of the signature that the request gets, {@code null} for none */
    private record AppliedSignature(String id, boolean failed) {
    }

    public ConsultationRequestPersister(ConsultationRequestDao consultationRequestDao,
                                        ConsultationRequestExtDao consultationRequestExtDao,
                                        ConsultDocsDao consultDocsDao, DemographicDao demographicDao,
                                        ConsultationManager consultationManager,
                                        DocumentAttachmentManager documentAttachmentManager,
                                        DigitalSignatureManager digitalSignatureManager,
                                        ConsultationSignatureService consultationSignatureService,
                                        PlatformTransactionManager transactionManager) {
        this.consultationRequestDao = consultationRequestDao;
        this.consultationRequestExtDao = consultationRequestExtDao;
        this.consultDocsDao = consultDocsDao;
        this.demographicDao = demographicDao;
        this.consultationManager = consultationManager;
        this.documentAttachmentManager = documentAttachmentManager;
        this.digitalSignatureManager = digitalSignatureManager;
        this.consultationSignatureService = consultationSignatureService;
        this.transactionManager = transactionManager;
    }

    /**
     * @param claim the claim on the form, which learns whether anything was stored; {@code null} without one
     * @throws IllegalArgumentException if a value or an attachment cannot be stored; the request is not stored then
     */
    Saved create(LoggedInInfo user, Submission submission, FormSubmissionGuard.Claim claim) {
        ConsultationRequestForm form = submission.form();
        return new TransactionTemplate(transactionManager).execute(status -> {
            if (claim != null) {
                claim.storageStarted();
            }
            requirePatient(submission.demographicId());
            AppliedSignature signature = apply(user, submission.signature(), submission.demographicId(), null);

            ConsultationRequest request = new ConsultationRequest();
            fill(request, submission, signature.id());
            request.setDemographicId(submission.demographicId());
            request.setProviderNo(form.providerNo());
            request.setReferralDate(submission.dates().referral());
            request.setFollowUpDate(submission.dates().followUp());
            request.setAppointmentInstructions(form.appointmentInstructions());
            request.setPatientWillBook("1".equals(form.patientWillBook()));

            consultationRequestDao.persist(request);
            addExtensions(request.getId(), submission.extensions(), Set.of());
            attach(user, form, request);
            return new Saved(request.getId(), signature.failed());
        });
    }

    /**
     * Files the stored request in the archive and changes it.
     *
     * @return empty if the request was changed since the form was shown; nothing is stored then
     * @throws IllegalArgumentException if a value or an attachment cannot be stored; nothing is stored then
     */
    Optional<Saved> update(LoggedInInfo user, Submission submission, int requestId) {
        return readCommitted().execute(status -> {
            requirePatient(submission.demographicId());
            ConsultationRequest request = lock(requestId, submission.demographicId());
            if (!isCurrent(request, submission.form().consultationVersion())) {
                return Optional.empty();
            }
            consultationManager.archiveConsultationRequest(requestId);
            AppliedSignature signature = apply(user, submission.signature(), submission.demographicId(), request);
            fill(request, submission, signature.id());
            changeWhatTheFormShows(request, submission);
            consultationRequestDao.merge(request);
            changeExtensions(requestId, submission.extensions());
            attach(user, submission.form(), request);
            LogAction.addLogStrict(user, "update", "consultationRequest", Integer.toString(requestId),
                    Integer.toString(submission.demographicId()), "Consultation edited");
            return Optional.of(new Saved(requestId, signature.failed()));
        });
    }

    /**
     * Stores the signature that was drawn in a form which is printed without being saved.
     *
     * @return empty if the request was changed since the form was shown; nothing is stored then
     */
    Optional<PreviewSignature> storeForPreview(LoggedInInfo user, ConsultationRequestForm form,
                                               ConsultationWriteTargetResolver.Target target,
                                               ConsultationSubmittedSignature signature) {
        return readCommitted().execute(status -> {
            if (demographicDao.findForUpdate(target.demographicId()) == null
                    || !isCurrent(lock(target.requestId(), target.demographicId()), form.consultationVersion())) {
                return Optional.empty();
            }
            ConsultationPreviewSignatureOutcome outcome = consultationSignatureService.saveManualSignatureForPreview(user,
                    target.requestId(), target.demographicId(), signature.submitted(), signature.drawing(),
                    signature.providerNo());
            if (!outcome.isSaved()) {
                return Optional.of(new PreviewSignature(outcome, null));
            }
            // The date of the change is set while the changes are written, and stored as exactly as the database can.
            consultationRequestDao.flush();
            return Optional.of(new PreviewSignature(outcome, version(consultationRequestDao.lockForEdit(target.requestId()))));
        });
    }

    /** What comes after a lock has to see what was stored until then. */
    private TransactionTemplate readCommitted() {
        TransactionTemplate transaction = new TransactionTemplate(transactionManager);
        transaction.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        return transaction;
    }

    private void requirePatient(int demographicId) {
        if (demographicDao.findForUpdate(demographicId) == null) {
            throw new IllegalArgumentException("Missing consultation patient");
        }
    }

    private ConsultationRequest lock(int requestId, int demographicId) {
        ConsultationRequest request = consultationRequestDao.lockForEdit(requestId);
        if (request == null || !Objects.equals(request.getDemographicId(), demographicId)) {
            throw new SecurityException(ConsultationWriteTargetResolver.Target.UNAVAILABLE);
        }
        return request;
    }

    private boolean isCurrent(ConsultationRequest request, String[] shown) {
        return shown.length == 1 && version(request).equals(shown[0]);
    }

    private String version(ConsultationRequest request) {
        return ConsultationEditVersion.current(request, consultationRequestExtDao, consultDocsDao);
    }

    /**
     * Stores the signature that the form names. A signature that cannot be stored does not keep the request from
     * being saved; the user is told.
     *
     * @param stored the request that is changed, {@code null} for a new one
     */
    private AppliedSignature apply(LoggedInInfo user, ConsultationSubmittedSignature signature, int demographicId,
                                   ConsultationRequest stored) {
        String before = stored == null ? null : stored.getSignatureImg();
        // The number is taken from the stored request and never from the form, which could name any signature.
        String kept = SignatureReference.isStoredId(before) ? before : null;
        if (signature.isDrawn()) {
            // Asked first: that nothing was stored is a failure only if something had been drawn.
            boolean captured = consultationSignatureService.wasManualSignatureCaptured(user, signature.drawing());
            DigitalSignature drawn = digitalSignatureManager.processAndSaveDigitalSignature(user, signature.drawing(),
                    demographicId, ModuleType.CONSULTATION);
            if (drawn != null) {
                return new AppliedSignature(drawn.getId().toString(), false);
            }
            if (captured) {
                logger.error("The drawn signature of provider {} could not be stored with consultation request {}",
                        LogSafe.sanitize(signature.providerNo()), stored == null ? "(new)" : stored.getId());
            }
            // A request that keeps an older signature would otherwise look as if it had just been signed.
            return new AppliedSignature(kept, captured);
        }
        if (stored != null && signature.reference().isStored()) {
            return new AppliedSignature(before, false);
        }
        ConsultationStampOutcome stamp = consultationSignatureService.saveConsultationStamp(user, signature.providerNo(),
                demographicId);
        return stamp.isSaved() ? new AppliedSignature(stamp.signature().getId().toString(), false)
                : new AppliedSignature(kept, stamp.isGenuineFailure());
    }

    /** What a new request and a changed one take from the form alike. */
    private static void fill(ConsultationRequest request, Submission submission, String signatureId) {
        ConsultationRequestForm form = submission.form();
        request.setServiceId(form.service().isEmpty() ? null : Integer.valueOf(form.service()));
        request.setSignatureImg(signatureId);
        request.setLetterheadName(form.letterheadName());
        request.setLetterheadAddress(form.letterheadAddress());
        request.setLetterheadPhone(form.letterheadPhone());
        request.setLetterheadFax(form.letterheadFax());
        request.setProfessionalSpecialist(submission.consultant().specialist());
        request.setDemographicContact(submission.consultant().contact());
        setAppointment(request, submission.dates(), form.appointmentMinute());
        request.setReasonForReferral(form.reasonForConsultation());
        request.setClinicalInfo(form.clinicalInformation());
        request.setCurrentMeds(form.currentMedications());
        request.setAllergies(form.allergies());
        request.setStatus(form.status());
        request.setStatusText(form.appointmentNotes());
        request.setSendTo(form.sendTo());
        request.setConcurrentProblems(form.concurrentProblems());
        request.setUrgency(form.urgency());
        request.setSiteName(form.siteName());
    }

    private static void setAppointment(ConsultationRequest request, ConsultationPostedDates dates, String minute) {
        Date day = dates.appointment();
        request.setAppointmentDate(day);
        if (day == null || dates.appointmentHour().isEmpty() || minute.isEmpty()) {
            request.setAppointmentTime(null);
            return;
        }
        try {
            request.setAppointmentTime(DateUtils.setMinutes(
                    DateUtils.setHours(day, Integer.parseInt(dates.appointmentHour())), Integer.parseInt(minute)));
        } catch (NumberFormatException e) {
            logger.error("Invalid Time ({})", LogSafe.exceptionTrace(e));
        }
    }

    /** What the form leaves out, the user did not change. */
    private static void changeWhatTheFormShows(ConsultationRequest request, Submission submission) {
        ConsultationRequestForm form = submission.form();
        // A clinic that locks the date keeps the day the referral was made, whatever is posted.
        if (submission.dates().referral() != null
                && !CarlosProperties.getInstance().isPropertyActive("CONSULTATION_LOCK_REFERRAL_DATE")) {
            request.setReferralDate(submission.dates().referral());
        }
        // The form posts a referring practitioner only when it offers the list to choose from.
        if (!form.providerNo().isEmpty()) {
            request.setProviderNo(form.providerNo());
        }
        // A clinic can switch off the list of instructions and the box Patient Will Book.
        if (form.appointmentInstructions() != null) {
            request.setAppointmentInstructions(form.appointmentInstructions());
        }
        if (form.patientWillBookRendered() != null) {
            request.setPatientWillBook("1".equals(form.patientWillBook()));
        }
        // An empty date clears the stored one (issue #5272); a client that does not send the field keeps it.
        if (form.followUpDate() != null) {
            request.setFollowUpDate(submission.dates().followUp());
        }
    }

    private void attach(LoggedInInfo user, ConsultationRequestForm form, ConsultationRequest request) {
        // Who attached the records. The column is NOT NULL, and the form may name no referring practitioner.
        String provider = StringUtils.defaultIfEmpty(form.providerNo(), user.getLoggedInProviderNo());
        Map<DocumentType, String[]> attachments = attachments(form);
        attachments.forEach((type, ids) -> documentAttachmentManager.attachToConsult(user, type, ids, provider,
                request.getId(), request.getDemographicId()));
    }

    /** The numbers of the records that the form attaches, by their kind. */
    static Map<DocumentType, String[]> attachments(ConsultationRequestForm form) {
        Map<DocumentType, String[]> attachments = new LinkedHashMap<>();
        attachments.put(DocumentType.DOC, form.docNo());
        attachments.put(DocumentType.LAB, form.labNo());
        attachments.put(DocumentType.FORM, form.formNo());
        attachments.put(DocumentType.EFORM, form.eFormNo());
        attachments.put(DocumentType.HRM, form.hrmNo());
        return attachments;
    }

    private void changeExtensions(int requestId, Map<String, String> entered) {
        Map<String, String> changes = new LinkedHashMap<>(entered);
        // An existing appointment link isn't editable in the consultation form.
        if (StringUtils.isBlank(changes.get("appNo"))) {
            changes.remove("appNo");
        }
        Set<String> kept = new HashSet<>();
        if (!changes.isEmpty()) {
            for (ConsultationRequestExt stored : consultationRequestExtDao.getConsultationRequestExts(requestId)) {
                String key = stored.getKey();
                if (!changes.containsKey(key)) {
                    continue;
                }
                String value = changes.get(key);
                if (value == null || !kept.add(key)) {
                    consultationRequestExtDao.remove(stored);
                } else if (!Objects.equals(stored.getValue(), value)) {
                    stored.setValue(value);
                    consultationRequestExtDao.merge(stored);
                }
            }
        }
        addExtensions(requestId, changes, kept);
    }

    private void addExtensions(int requestId, Map<String, String> values, Set<String> stored) {
        values.forEach((key, value) -> {
            if (value != null && !stored.contains(key)) {
                ConsultationRequestExt extension = new ConsultationRequestExt();
                extension.setDateCreated(new Date());
                extension.setKey(key);
                extension.setValue(value);
                extension.setRequestId(requestId);
                consultationRequestExtDao.persist(extension);
            }
        });
    }
}
