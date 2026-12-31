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
package io.github.carlos_emr.carlos.managers;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.text.DecimalFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import org.apache.commons.validator.EmailValidator;
import org.apache.logging.log4j.Logger;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.EmailConfigDaoImpl;
import io.github.carlos_emr.carlos.commn.dao.EmailLogDaoImpl;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.Consent;
import io.github.carlos_emr.carlos.commn.model.ConsentType;
import io.github.carlos_emr.carlos.commn.model.EmailAttachment;
import io.github.carlos_emr.carlos.commn.model.EmailConfig;
import io.github.carlos_emr.carlos.commn.model.EmailLog;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.commn.model.enumerator.DocumentType;
import io.github.carlos_emr.carlos.documentManager.AttachmentOwnershipService;
import io.github.carlos_emr.carlos.documentManager.DocumentAttachmentManager;
import io.github.carlos_emr.carlos.documentManager.PdfPreviewCapabilityService;
import io.github.carlos_emr.carlos.documentManager.data.LabAttachmentReference;
import io.github.carlos_emr.carlos.email.core.EmailAttachmentSettings;
import io.github.carlos_emr.carlos.email.core.EmailAttachmentStaging;
import io.github.carlos_emr.carlos.lab.ca.on.LabResultData;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PDFGenerationException;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.util.StringUtils;

/**
 * Manager service for composing and preparing healthcare-related email communications.
 *
 * This manager orchestrates the preparation of email data for display on the emailCompose.jsp page,
 * including attachment handling for various healthcare document types (EForms, EDocs, Labs, HRMs, Forms),
 * recipient validation, consent status verification, and sender account management.
 *
 * All operations enforce security privilege checks to ensure HIPAA/PIPEDA compliance for PHI (Patient Health Information).
 * Email communications require explicit patient consent verification through the configured consent types.
 *
 * @see EmailConfig
 * @see EmailLog
 * @see EmailAttachment
 * @see DocumentAttachmentManager
 * @see PatientConsentManager
 * @since 2026-01-24
 */
@Service
public class EmailComposeManager {
    private final Logger logger = MiscUtils.getLogger();

    @Autowired
    private EmailConfigDaoImpl emailConfigDao;
    @Autowired
    private EmailLogDaoImpl emailLogDao;
    @Autowired
    private UserPropertyDAO userPropertyDAO;

    @Autowired
    private DemographicManager demographicManager;
    @Autowired
    private DocumentAttachmentManager documentAttachmentManager;
    @Autowired
    private FormsManager formsManager;
    @Autowired
    private PatientConsentManager patientConsentManager;
    @Autowired
    private NioFileManager nioFileManager;
    @Autowired
    private AttachmentOwnershipService attachmentOwnershipService;
    @Autowired
    private PdfPreviewCapabilityService pdfPreviewCapabilityService;
    private final SecurityInfoManager securityInfoManager;

    /** Without vowels and characters that look alike. */
    private static final String UNAMBIGUOUS_ALPHABET = "bcdfghjkmnpqrstvwxz23456789";
    private static final SecureRandom PASSWORD_RANDOM = new SecureRandom();

    private static final String CONSENT_REFUSED = "Explicit Opt-Out";

    /** The failure for an attachment of another patient, or one that cannot be found; it names no record. */
    private static final String ATTACHMENT_NOT_RENDERED = "A selected email attachment could not be rendered";

    @Autowired
    public EmailComposeManager(SecurityInfoManager securityInfoManager) {
        this.securityInfoManager = java.util.Objects.requireNonNull(securityInfoManager);
    }

    /**
     * Prepares an existing email for resending by retrieving its log entry.
     *
     * This method retrieves the email log for a previously sent email to allow resending
     * with the same content and attachments. Requires READ privilege on the _email security object.
     *
     * @param loggedInInfo LoggedInInfo the current logged-in user session information
     * @param emailLogId Integer the unique identifier of the email log entry to retrieve
     * @return EmailLog the email log entry containing the original email data
     * @throws SecurityException if the user lacks the required _email READ privilege
     */
    public EmailLog prepareEmailForResend(LoggedInInfo loggedInInfo, Integer emailLogId) {
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_email", SecurityInfoManager.READ, null)) {
            throw new SecurityException("missing required sec object (_email)");
        }

        EmailLog emailLog = emailLogDao.find(emailLogId);
        // The log is the authority for the patient. No attachment or message may leave this lookup first.
        if (emailLog != null && (emailLog.getDemographic() == null
                || !securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, emailLog.getDemographic().getDemographicNo()))) {
            throw new SecurityException("Email patient access denied");
        }
        return emailLog;
    }

    /**
     * The attachments of a logged email that are still in its patient's chart, in their order. One that was deleted,
     * or filed under another patient, since the email went out is left out, so that it is neither shown nor sent
     * again. The log itself keeps the full record of what was sent.
     *
     * @param emailLog the logged email
     * @return a new list of the attachments to prepare again
     */
    public List<EmailAttachment> currentAttachments(EmailLog emailLog) {
        List<EmailAttachment> current = new ArrayList<>();
        if (emailLog.getEmailAttachments() == null) {
            return current;
        }
        Integer demographicNo = emailLog.getDemographic().getDemographicNo();
        for (EmailAttachment attachment : emailLog.getEmailAttachments()) {
            DocumentType type = attachment.getDocumentType();
            // As on send, native forms are rendered for the log's patient by FormsManager rather than by document id.
            if (type == DocumentType.FORM || (type != null && attachmentOwnershipService.allBelongToDemographic(
                    type, demographicNo, Collections.singletonList(attachment.getDocumentId())))) {
                current.add(attachment);
            }
        }
        return current;
    }

    /**
     * Makes the files of an email that is about to be written, ready to be shown in its window.
     *
     * <p>They get neutral names, because a file name can say something about the patient. If one of them
     * cannot be made, those before it are deleted: every attempt makes its own.</p>
     *
     * @param email what the eForm chose to attach
     * @param demographicNo the email's patient, whom every attachment must belong to
     * @throws PDFGenerationException if a file cannot be made, or a record cannot be found or belongs to
     *         another patient
     * @throws SecurityException if the user may not read one of the chosen kinds of records
     */
    public List<EmailAttachment> prepareAttachments(HttpServletRequest request, HttpServletResponse response,
            EmailAttachmentSettings email, Integer demographicNo) throws PDFGenerationException {
        LoggedInInfo user = LoggedInInfo.getLoggedInInfoFromSession(request);
        List<EmailAttachment> attachments = new ArrayList<>();
        renderOrDiscard(attachments, () -> {
            attachments.addAll(prepareEFormAttachments(user, email.attachEFormItSelf() ? email.fdid() : "",
                    email.attachedEForms(), demographicNo));
            attachments.addAll(prepareEDocAttachments(user, email.attachedDocuments(), demographicNo));
            attachments.addAll(prepareLabAttachments(user, email.attachedLabs(), demographicNo));
            attachments.addAll(prepareHRMAttachments(user, email.attachedHRMDocuments(), demographicNo));
            attachments.addAll(prepareFormAttachments(request, response, email.attachedForms(), demographicNo));
            sanitizeAttachments(attachments);
            allowPreview(request, user, attachments);
        });
        return attachments;
    }

    /**
     * Makes files of an earlier email once more. The files that went out with it are deleted after sending.
     *
     * @param chosen the attachments of {@code earlier} to make, see {@link #currentAttachments}
     * @throws PDFGenerationException if one of the files cannot be made
     */
    public List<EmailAttachment> prepareAttachmentsAgain(HttpServletRequest request, HttpServletResponse response,
            EmailLog earlier, List<EmailAttachment> chosen) throws PDFGenerationException {
        LoggedInInfo user = LoggedInInfo.getLoggedInInfoFromSession(request);
        List<EmailAttachment> attachments = new ArrayList<>();
        renderOrDiscard(attachments, () -> {
            for (EmailAttachment sent : chosen) {
                DocumentType type = sent.getDocumentType();
                int id = sent.getDocumentId();
                Path file = type == DocumentType.FORM
                        ? formsManager.renderForm(request, response, id, earlier.getDemographic().getDemographicNo())
                        : applicationTempFile(documentAttachmentManager.renderDocument(user, type, id));
                attachments.add(new EmailAttachment(sent.getFileName(), file.toString(), type, id, getFileSize(file)));
            }
            allowPreview(request, user, attachments);
        });
        return attachments;
    }

    private void allowPreview(HttpServletRequest request, LoggedInInfo user, List<EmailAttachment> attachments)
            throws PDFGenerationException {
        for (EmailAttachment attachment : attachments) {
            attachment.setPreviewToken(
                    pdfPreviewCapabilityService.issue(request, user, Path.of(attachment.getFilePath())));
        }
    }

    /**
     * Whether what was prepared for a window may go to this patient now: it was made for this patient, every
     * record still belongs to this patient, and a user who wants the eForm deleted afterwards may do that.
     *
     * <p>An encounter form has no common owner that could be asked. It was made for the window's patient.</p>
     *
     * @param demographicNo the patient whom the window names, {@code null} if it names none
     */
    public boolean mayBeSentTo(LoggedInInfo user, EmailAttachmentStaging.Prepared prepared, Integer demographicNo) {
        if (demographicNo == null || demographicNo != prepared.demographicNo()) {
            logger.warn("Email send refused: the email's patient is not the patient its attachments were prepared for");
            return false;
        }
        Map<DocumentType, List<Integer>> records = new EnumMap<>(DocumentType.class);
        for (EmailAttachment attachment : prepared.attachments()) {
            if (attachment.getDocumentType() != DocumentType.FORM) {
                records.computeIfAbsent(attachment.getDocumentType(), _ -> new ArrayList<>())
                        .add(attachment.getDocumentId());
            }
        }
        if (prepared.formDataId() != null) {
            records.computeIfAbsent(DocumentType.EFORM, _ -> new ArrayList<>()).add(prepared.formDataId());
        }
        if (!attachmentOwnershipService.allBelongToDemographic(records, demographicNo)) {
            logger.warn("Email send refused: an attachment does not belong to the email's patient");
            return false;
        }
        return !prepared.deleteAfterSend() || mayDeleteEForms(user, demographicNo);
    }

    private boolean mayDeleteEForms(LoggedInInfo user, Integer demographicNo) {
        return securityInfoManager.hasPrivilege(user, "_eform", SecurityInfoManager.DELETE, null)
                && securityInfoManager.hasPrivilege(user, "_eform", SecurityInfoManager.DELETE, demographicNo.toString())
                && securityInfoManager.isAllowedAccessToPatientRecord(user, demographicNo);
    }

    /**
     * Prepares EForm attachments for email composition by rendering them as PDF documents.
     *
     * This method converts selected EForms into PDF format for email attachment. The fdid parameter
     * represents a featured form that will be prepended to the list of attached forms. Each EForm
     * is rendered with proper security context and file size calculation.
     *
     * <p>Every eForm, the featured one included, must belong to {@code demographicNo} (its
     * {@code eform_data} patient). If one does not, nothing is rendered and the attachment is refused
     * like one that cannot be found.</p>
     *
     * @param loggedInInfo LoggedInInfo the current logged-in user session information
     * @param fdid String the featured/primary EForm document ID to prepend to attachments (optional, may be null)
     * @param attachedEForms String[] array of EForm IDs to attach to the email
     * @param demographicNo the email's patient, whom every attachment must belong to
     * @return List&lt;EmailAttachment&gt; list of prepared PDF email attachments with metadata
     * @throws PDFGenerationException if PDF rendering fails for any EForm, or an eForm cannot be found
     *         or belongs to another patient
     * @throws SecurityException if the user lacks the required _eform READ privilege
     */
    public List<EmailAttachment> prepareEFormAttachments(LoggedInInfo loggedInInfo, String fdid, String[] attachedEForms,
            Integer demographicNo) throws PDFGenerationException {
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_eform", SecurityInfoManager.READ, null)) {
            throw new SecurityException("missing required sec object (_eform)");
        }

        List<String> attachedEFormIds = convertToList(attachedEForms);
        if (!StringUtils.isNullOrEmpty(fdid)) {
            attachedEFormIds.add(0, fdid);
        }

        List<EmailAttachment> emailAttachments = new ArrayList<>();
        renderOrDiscard(emailAttachments, () -> {
            for (Integer eFormId : patientAttachmentIds(DocumentType.EFORM, attachedEFormIds, demographicNo)) {
                Path eFormPDFPath = documentAttachmentManager.renderDocument(loggedInInfo, DocumentType.EFORM, eFormId);
                if (eFormPDFPath != null) {
                    emailAttachments.add(new EmailAttachment(eFormPDFPath.getFileName().toString(), eFormPDFPath.toString(), DocumentType.EFORM, eFormId, getFileSize(eFormPDFPath)));
                }
            }
        });

        return emailAttachments;
    }

    /**
     * Prepares EDoc (electronic document) attachments for email composition by rendering them as PDF documents.
     *
     * This method converts selected electronic documents into PDF format for email attachment.
     * Each EDoc is rendered with proper security context and file size calculation.
     *
     * <p>Every document must belong to {@code demographicNo} (a {@code ctl_document} link to that
     * patient, not deleted). If one does not, nothing is rendered and the attachment is refused like
     * one that cannot be found.</p>
     *
     * @param loggedInInfo LoggedInInfo the current logged-in user session information
     * @param attachedDocuments String[] array of EDoc IDs to attach to the email
     * @param demographicNo the email's patient, whom every attachment must belong to
     * @return List&lt;EmailAttachment&gt; list of prepared PDF email attachments with metadata
     * @throws PDFGenerationException if PDF rendering fails for any electronic document, or a document
     *         cannot be found or belongs to another patient
     * @throws SecurityException if the user lacks the required _edoc READ privilege
     */
    public List<EmailAttachment> prepareEDocAttachments(LoggedInInfo loggedInInfo, String[] attachedDocuments,
            Integer demographicNo) throws PDFGenerationException {
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_edoc", SecurityInfoManager.READ, null)) {
            throw new SecurityException("missing required sec object (_edoc)");
        }

        List<String> attachedEDocIds = convertToList(attachedDocuments);

        List<EmailAttachment> emailAttachments = new ArrayList<>();
        renderOrDiscard(emailAttachments, () -> {
            for (Integer eDocId : patientAttachmentIds(DocumentType.DOC, attachedEDocIds, demographicNo)) {
                Path eDocPDFPath = applicationTempFile(
                        documentAttachmentManager.renderDocument(loggedInInfo, DocumentType.DOC, eDocId));
                if (eDocPDFPath != null) {
                    emailAttachments.add(new EmailAttachment(eDocPDFPath.getFileName().toString(), eDocPDFPath.toString(), DocumentType.DOC, eDocId, getFileSize(eDocPDFPath)));
                }
            }
        });

        return emailAttachments;
    }

    /**
     * The file an email attachment is prepared from, inside the CARLOS application temp tree.
     *
     * <p>A PDF document renders in place: {@code renderDocument} hands back the stored file itself.
     * The compose window's attachment preview serves only application temp files, so before this a
     * PDF document could never be emailed ("PDF preview is outside the CARLOS temp directory"). It is
     * copied into the temp tree instead, so the preview and the send read the copy and the stored
     * document is never handed on. A rendered file already in the temp tree is used as it is.</p>
     *
     * @param rendered a rendered attachment PDF, or {@code null}
     * @return {@code rendered} if it is already an application temp file (or {@code null}), else a copy
     *         of it in the application temp tree
     * @throws PDFGenerationException if the copy cannot be made
     */
    public Path applicationTempFile(Path rendered) throws PDFGenerationException {
        if (rendered == null || PathValidationUtils.isInApplicationTempDirectory(rendered.toFile())) {
            return rendered;
        }
        try {
            return nioFileManager.createTempFileFrom(rendered.getFileName().toString(), rendered);
        } catch (IOException | RuntimeException e) {
            // No file name or path in the message.
            throw new PDFGenerationException("A document could not be copied for the email", e);
        }
    }

    /**
     * Deletes the files of attachments that were prepared for a compose window which then failed.
     *
     * <p>Attachment types are prepared one after another, so when a later one is refused (another
     * patient's record, a missing privilege) or fails to render, the earlier types' PDFs are
     * already in the application temp tree. (A type that fails part way deletes its own earlier
     * files, through this method, before the failure reaches the caller.) The window gets its draft
     * back for a retry, and each retry renders them again; without this they stay until
     * {@code ApplicationTempPurgeJob} sweeps them. Only files inside the application temp tree are
     * deleted (the attachment preview's own rule), so a stored document can never be. A file that
     * cannot be deleted is logged with its exception class only, never its path, and left to the
     * purge job.</p>
     *
     * @param prepared List&lt;EmailAttachment&gt; the attachments prepared so far; {@code null} or empty
     *        does nothing
     */
    public void discardPreparedAttachments(List<EmailAttachment> prepared) {
        if (prepared == null) {
            return;
        }
        for (EmailAttachment attachment : prepared) {
            discardPreparedAttachment(attachment);
        }
    }

    private void discardPreparedAttachment(EmailAttachment attachment) {
        String filePath = attachment == null ? null : attachment.getFilePath();
        if (filePath == null || filePath.isBlank()) {
            return;
        }
        File owned;
        try {
            // The checked, canonical file is the one deleted, never the path as stored.
            owned = validatePreparedAttachmentPath(filePath);
        } catch (SecurityException _) {
            return;
        }
        try {
            nioFileManager.deleteTempFile(owned.getPath());
        } catch (RuntimeException e) {
            logger.warn("A prepared email attachment could not be deleted; causeType={}", e.getClass().getName());
        }
    }

    @SuppressFBWarnings(value = "PATH_TRAVERSAL_IN", justification = "File construction performs no I/O. "
            + "The validator returns a canonical path within a CARLOS-owned temp subtree.")
    private static File validatePreparedAttachmentPath(String filePath) {
        return PathValidationUtils.validateApplicationTempPath(new File(filePath));
    }

    /** One attachment type's render loop, filling that type's list. */
    @FunctionalInterface
    private interface AttachmentLoop {
        void run() throws PDFGenerationException;
    }

    /**
     * Runs one attachment type's render loop. If it fails part way, the files it already put in
     * {@code emailAttachments} are deleted before the same failure goes on: that list is never
     * returned, so the caller's clean-up cannot reach them.
     */
    private void renderOrDiscard(List<EmailAttachment> emailAttachments, AttachmentLoop loop)
            throws PDFGenerationException {
        try {
            loop.run();
        } catch (PDFGenerationException | RuntimeException e) {
            discardPreparedAttachments(emailAttachments);
            throw e;
        }
    }

    /**
     * Prepares laboratory result attachments for email composition by rendering them as PDF documents.
     *
     * This method converts selected laboratory results into PDF format for email attachment.
     * Each lab result is rendered with proper security context and file size calculation.
     *
     * <p>Every lab must belong to {@code demographicNo} (an HL7 {@code patientLabRouting} row for that
     * patient; the lab renderer renders HL7 labs only). If one does not, nothing is rendered and the
     * attachment is refused like one that cannot be found.</p>
     *
     * @param loggedInInfo LoggedInInfo the current logged-in user session information
     * @param attachedLabs String[] array of lab result IDs to attach to the email
     * @param demographicNo the email's patient, whom every attachment must belong to
     * @return List&lt;EmailAttachment&gt; list of prepared PDF email attachments with metadata
     * @throws PDFGenerationException if PDF rendering fails for any laboratory result, or a lab cannot
     *         be found or belongs to another patient
     * @throws SecurityException if the user lacks the required _lab READ privilege
     */
    public List<EmailAttachment> prepareLabAttachments(LoggedInInfo loggedInInfo, String[] attachedLabs,
            Integer demographicNo) throws PDFGenerationException {
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_lab", SecurityInfoManager.READ, null)) {
            throw new SecurityException("missing required sec object (_lab)");
        }

        List<String> attachedLabIds = new ArrayList<>();
        for (String selected : convertToList(attachedLabs)) {
            attachedLabIds.add(hl7LabId(selected));
        }

        List<EmailAttachment> emailAttachments = new ArrayList<>();
        renderOrDiscard(emailAttachments, () -> {
            for (Integer labId : patientAttachmentIds(DocumentType.LAB, attachedLabIds, demographicNo)) {
                Path labPDFPath = documentAttachmentManager.renderDocument(loggedInInfo, DocumentType.LAB, labId);
                if (labPDFPath != null) {
                    emailAttachments.add(new EmailAttachment(labPDFPath.getFileName().toString(), labPDFPath.toString(), DocumentType.LAB, labId, getFileSize(labPDFPath)));
                }
            }
        });

        return emailAttachments;
    }

    /**
     * Prepares HRM (Hospital Report Manager) attachments for email composition by rendering them as PDF documents.
     *
     * This method converts selected hospital reports into PDF format for email attachment.
     * HRM functionality is only available in Ontario billing regions. If not in Ontario, an empty list is returned.
     * Security violations are logged but do not throw exceptions, instead returning an empty list.
     *
     * <p>Every report must belong to {@code demographicNo} (an {@code HRMDocumentToDemographic} link
     * to that patient). If one does not, nothing is rendered and the attachment is refused like one
     * that cannot be found.</p>
     *
     * @param loggedInInfo LoggedInInfo the current logged-in user session information
     * @param attachedHRMDocuments String[] array of HRM document IDs to attach to the email
     * @param demographicNo the email's patient, whom every attachment must belong to
     * @return List&lt;EmailAttachment&gt; list of prepared PDF email attachments with metadata, or empty list if not in Ontario or lacking privileges
     * @throws PDFGenerationException if PDF rendering fails for any hospital report, or a report cannot
     *         be found or belongs to another patient
     */
    public List<EmailAttachment> prepareHRMAttachments(LoggedInInfo loggedInInfo, String[] attachedHRMDocuments,
            Integer demographicNo) throws PDFGenerationException {
        if (!CarlosProperties.getInstance().isOntarioBillingRegion()) {
            return new ArrayList<>();
        }
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_hrm", SecurityInfoManager.READ, null)) {
            LogAction.addLogSynchronous(loggedInInfo.getLoggedInProviderNo(), "EmailComposeManager.prepareHRMAttachments", "UNAUTHORIZED", "missing required security object (_hrm)", loggedInInfo.getIp());
            logger.warn("missing required security object (_hrm)");
            return new ArrayList<>();
        }

        List<String> attachedHRMIds = convertToList(attachedHRMDocuments);

        List<EmailAttachment> emailAttachments = new ArrayList<>();
        renderOrDiscard(emailAttachments, () -> {
            for (Integer hrmId : patientAttachmentIds(DocumentType.HRM, attachedHRMIds, demographicNo)) {
                Path hrmPDFPath = documentAttachmentManager.renderDocument(loggedInInfo, DocumentType.HRM, hrmId);
                if (hrmPDFPath != null) {
                    emailAttachments.add(new EmailAttachment(hrmPDFPath.getFileName().toString(), hrmPDFPath.toString(), DocumentType.HRM, hrmId, getFileSize(hrmPDFPath)));
                }
            }
        });

        return emailAttachments;
    }

    /**
     * Prepares clinical form attachments for email composition by rendering them as PDF documents.
     *
     * This method converts selected clinical forms into PDF format for email attachment.
     * Forms are rendered with the associated demographic context and require both servlet request/response
     * objects for proper rendering.
     *
     * @param request HttpServletRequest the servlet request object required for form rendering
     * @param response HttpServletResponse the servlet response object required for form rendering
     * @param attachedForms String[] array of form IDs to attach to the email
     * @param demographicId Integer the patient demographic ID associated with the forms
     * @return List&lt;EmailAttachment&gt; list of prepared PDF email attachments with metadata
     * @throws PDFGenerationException if PDF rendering fails for any clinical form
     * @throws SecurityException if the user lacks the required _form READ privilege for the specified demographic
     */
    public List<EmailAttachment> prepareFormAttachments(HttpServletRequest request, HttpServletResponse response, String[] attachedForms, Integer demographicId) throws PDFGenerationException {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_form", SecurityInfoManager.READ, String.valueOf(demographicId))) {
            throw new SecurityException("missing required sec object (_form)");
        }

        List<String> attachedFormIds = convertToList(attachedForms);

        List<EmailAttachment> emailAttachments = new ArrayList<>();
        renderOrDiscard(emailAttachments, () -> {
            for (String formId : attachedFormIds) {
                Path formPDFPath = formsManager.renderForm(request, response, Integer.parseInt(formId), demographicId);
                if (formPDFPath != null) {
                    emailAttachments.add(new EmailAttachment(formPDFPath.getFileName().toString(), formPDFPath.toString(), DocumentType.FORM, Integer.parseInt(formId), getFileSize(formPDFPath)));
                }
            }
        });

        return emailAttachments;
    }

    /**
     * Sanitizes email attachment filenames by replacing them with standardized sequential names.
     *
     * This method renames all attachments to a standardized format (attachment_001.pdf, attachment_002.pdf, etc.)
     * to prevent PHI disclosure through original filenames and ensure consistent naming across all email attachments.
     * This is a security measure to protect patient privacy.
     *
     * @param emailAttachments List&lt;EmailAttachment&gt; the list of email attachments to sanitize (modified in place)
     */
    public void sanitizeAttachments(List<EmailAttachment> emailAttachments) {
        DecimalFormat formatter = new DecimalFormat("000");
        int attachmentNumber = 1;
        for (EmailAttachment emailAttachment : emailAttachments) {
            String attachmentName = "attachment_" + formatter.format(attachmentNumber++) + ".pdf";
            emailAttachment.setFileName(attachmentName);
        }
    }

    /**
     * Retrieves the email communication consent status for a patient.
     *
     * This method checks the patient's consent status for email communications based on the configured
     * consent type in user properties. Returns a two-element array containing the consent type name
     * and the consent status (Unknown, Explicit Opt-In, Implied Opt-In or Explicit Opt-Out). The compose
     * page and the eForm toolbar compare these four texts; only Explicit Opt-In needs no question first.
     *
     * @param loggedInInfo LoggedInInfo the current logged-in user session information
     * @param demographicId Integer the patient demographic ID to check consent for
     * @return String[] array with two elements: [0] consent type name, [1] consent status description
     * @throws SecurityException if the user lacks the required _email READ privilege
     */
    public String[] getEmailConsentStatus(LoggedInInfo loggedInInfo, Integer demographicId) {
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_email", SecurityInfoManager.READ, null)) {
            throw new SecurityException("missing required sec object (_email)");
        }

        String UNKNOWN = "Unknown", OPTIN = "Explicit Opt-In", IMPLIED = "Implied Opt-In";
        UserProperty userProperty = userPropertyDAO.getProp(UserProperty.EMAIL_COMMUNICATION);
        if (userProperty == null || StringUtils.isNullOrEmpty(userProperty.getValue())) {
            return new String[]{"", UNKNOWN};
        }

        String property = userProperty.getValue().split("[,;\\s()]+")[0];
        ConsentType consentType = patientConsentManager.getConsentType(property);
        if (consentType == null || !consentType.isActive()) {
            return new String[]{"", UNKNOWN};
        }

        Consent consent = patientConsentManager.getConsentByDemographicAndConsentType(loggedInInfo, demographicId, consentType);
        if (consent == null) {
            return new String[]{consentType.getName(), UNKNOWN};
        }

        if (!consent.getPatientConsented()) {
            return new String[]{consentType.getName(), CONSENT_REFUSED};
        }
        return new String[]{consentType.getName(), consent.isExplicit() ? OPTIN : IMPLIED};
    }

    /**
     * Whether the chart says now that the patient refused email. No record, and consent that this
     * clinic does not track, are not a refusal.
     *
     * @param loggedInInfo LoggedInInfo the current logged-in user session information
     * @param demographicId Integer the patient
     * @return true when CARLOS must not send this patient an email
     * @throws SecurityException if the user lacks the required _email READ privilege
     */
    public boolean hasRefusedEmail(LoggedInInfo loggedInInfo, Integer demographicId) {
        return CONSENT_REFUSED.equals(getEmailConsentStatus(loggedInInfo, demographicId)[1]);
    }

    /**
     * Checks if email consent tracking is properly configured in the system.
     *
     * This method verifies that a valid and active consent type is configured in user properties
     * for email communication tracking. This is required for PIPEDA/HIPAA compliance before
     * allowing email communications with patients.
     *
     * @return Boolean TRUE if email consent is properly configured with an active consent type, FALSE otherwise
     */
    public Boolean isEmailConsentConfigured() {
        UserProperty userProperty = userPropertyDAO.getProp(UserProperty.EMAIL_COMMUNICATION);
        if (userProperty == null || StringUtils.isNullOrEmpty(userProperty.getValue())) {
            return Boolean.FALSE;
        }

        String property = userProperty.getValue().split("[,;\\s()]+")[0];
        ConsentType consentType = patientConsentManager.getConsentType(property);
        if (consentType == null || !consentType.isActive()) {
            return Boolean.FALSE;
        }

        return Boolean.TRUE;
    }

    /**
     * Retrieves all active email sender account configurations.
     *
     * This method returns all configured and active email sender accounts (SMTP configurations)
     * that can be used for sending patient communications.
     *
     * @return List&lt;EmailConfig&gt; list of all active email configuration accounts
     */
    public List<EmailConfig> getAllSenderAccounts() {
        return emailConfigDao.fillAllActiveEmailConfigs();
    }

    /**
     * Checks if at least one active email sender account is configured.
     *
     * This method verifies that the system has at least one configured SMTP account
     * available for sending emails.
     *
     * @return Boolean TRUE if at least one active sender account exists, FALSE otherwise
     */
    public Boolean hasActiveSenderAccount() {
        if (getAllSenderAccounts().isEmpty()) {
            return false;
        }
        return true;
    }

    /**
     * Checks if a patient has at least one valid email recipient address.
     *
     * This method validates that the patient's demographic record contains at least one
     * properly formatted email address that can be used as a recipient.
     *
     * @param loggedInInfo LoggedInInfo the current logged-in user session information
     * @param demographicId Integer the patient demographic ID to check for valid recipients
     * @return Boolean TRUE if at least one valid email address exists for the patient, FALSE otherwise
     */
    public Boolean hasValidRecipient(LoggedInInfo loggedInInfo, Integer demographicId) {
        List<String> validRecipients = (List<String>) getRecipients(loggedInInfo, demographicId)[0];
        if (validRecipients.isEmpty()) {
            return false;
        }
        return true;
    }

    /**
     * Checks if the email system is fully enabled and ready for use.
     *
     * This method verifies that both email consent tracking is properly configured
     * and at least one active sender account exists. Both conditions must be met
     * for the email system to be considered enabled.
     *
     * @return Boolean TRUE if email consent is configured and sender accounts exist, FALSE otherwise
     */
    public Boolean isEmailEnabled() {
        if (isEmailConsentConfigured() && !getAllSenderAccounts().isEmpty()) {
            return Boolean.TRUE;
        }
        return Boolean.FALSE;
    }

    /**
     * Retrieves and validates email recipients for a patient.
     *
     * This method extracts email addresses from the patient's demographic record and validates
     * each address using RFC-compliant email validation. Returns two lists: one containing
     * valid email addresses and one containing invalid addresses.
     *
     * @param loggedInInfo LoggedInInfo the current logged-in user session information
     * @param demographicId Integer the patient demographic ID to retrieve recipients for
     * @return List&lt;?&gt;[] array of two lists: [0] List&lt;String&gt; valid email addresses, [1] List&lt;String&gt; invalid email addresses
     */
    public List<?>[] getRecipients(LoggedInInfo loggedInInfo, Integer demographicId) {
        String recipientsString = demographicManager.getDemographicEmail(loggedInInfo, demographicId);
        List<String> validRecipients = new ArrayList<>();
        List<String> invalidRecipients = new ArrayList<>();
        if (StringUtils.isNullOrEmpty(recipientsString)) {
            return new List<?>[]{validRecipients, invalidRecipients};
        }

        String[] recipients = recipientsString.split("[,;\\s()]+");
        for (String recipient : recipients) {
            if (isValidEmail(recipient)) {
                validRecipients.add(recipient);
            } else {
                invalidRecipients.add(recipient);
            }
        }

        return new List<?>[]{validRecipients, invalidRecipients};
    }

    /** Whether there is a recipient, and the chart of the patient has each of these addresses now. */
    public boolean areAddressesOf(LoggedInInfo user, Integer demographicNo, List<String> addresses) {
        return !addresses.isEmpty() && getRecipients(user, demographicNo)[0].containsAll(addresses);
    }

    /**
     * Proposes a random password for the encrypted PDF files of one email.
     *
     * It says nothing about the patient, so the email cannot tell how to work it out and staff give it
     * to the patient another way. Its letters and digits are easy to tell apart when read aloud or
     * written down, and it has no vowels, so it spells no words.
     *
     * @return String four groups of four characters, such as {@code kx7d-29wp-hmq4-tz8b}
     */
    public String createEmailPDFPassword() {
        StringBuilder password = new StringBuilder();
        for (int i = 0; i < 16; i++) {
            if (i > 0 && i % 4 == 0) {
                password.append('-');
            }
            password.append(UNAMBIGUOUS_ALPHABET.charAt(PASSWORD_RANDOM.nextInt(UNAMBIGUOUS_ALPHABET.length())));
        }
        return password.toString();
    }

    /**
     * Recognizes the clue of emails logged while CARLOS built the password from patient details. The
     * clue is sent in the open, so such a password must not be used again.
     *
     * @param clue String the logged password clue, may be null
     * @return boolean true when the clue says how to work out the password
     */
    public static boolean clueGivesPasswordAway(String clue) {
        return clue != null && clue.contains("your date of birth in the format YYYYMMDD followed by");
    }

    /**
     * Checks if the current user has a specific privilege for email operations.
     *
     * This method verifies that the logged-in user has the specified privilege level
     * (READ, WRITE, UPDATE, or DELETE) for the _email security object.
     *
     * @param loggedInInfo LoggedInInfo the current logged-in user session information
     * @param privilege String the privilege level to check (e.g., "r", "w", "u", "d")
     * @return boolean true if the user has the specified email privilege, false otherwise
     */
    public boolean hasEmailPrivilege(LoggedInInfo loggedInInfo, String privilege) {
        boolean hasEmailPrivilege = securityInfoManager.hasPrivilege(loggedInInfo, "_email", privilege, null);
        return hasEmailPrivilege;
    }

    /**
     * Validates an email address using RFC-compliant validation rules.
     *
     * This method uses Apache Commons EmailValidator to verify that the email address
     * conforms to RFC 822 standards for email address format.
     *
     * @param email String the email address to validate
     * @return boolean true if the email address is valid according to RFC standards, false otherwise
     */
    private boolean isValidEmail(String email) {
        EmailValidator emailValidator = EmailValidator.getInstance();
        return emailValidator.isValid(email);
    }

    /**
     * The id the lab renderer takes for one selected lab.
     *
     * <p>An eForm names each attached lab with its source ({@code HL7:123}), because HL7, MDS, CML
     * and BCP labs are numbered independently. Reading that as a number failed every eForm email
     * with a lab attached (#6934, {@code W2B-D15-01}). The renderer, like the eForm PDF packet,
     * renders HL7 labs only: an HL7 reference gives its id, and any other source is refused the way
     * a lab that cannot be found is. A bare number is still read as an HL7 id, as before.</p>
     *
     * @param selected one selected lab, {@code HL7:123} or a bare id
     * @return the HL7 lab id to render, as text
     * @throws PDFGenerationException when the selection names another source or is malformed
     */
    static String hl7LabId(String selected) throws PDFGenerationException {
        if (selected == null || selected.indexOf(':') < 0) {
            return selected;
        }
        LabAttachmentReference reference;
        try {
            reference = LabAttachmentReference.parse(selected.trim());
        } catch (IllegalArgumentException malformed) {
            throw new PDFGenerationException(ATTACHMENT_NOT_RENDERED);
        }
        if (!LabResultData.HL7TEXT.equals(reference.source())) {
            throw new PDFGenerationException(ATTACHMENT_NOT_RENDERED);
        }
        return Integer.toString(reference.id());
    }

    /**
     * The selected ids of one attachment type, parsed, once each is known to belong to the email's
     * patient ({@code demographicNo}) through {@link AttachmentOwnershipService}, the rule the send
     * applies too. Email attachments must belong to the email's patient: a record of another patient,
     * or one that cannot be found, is refused the same way, before anything is rendered and with
     * nothing about the record in the failure.
     */
    private List<Integer> patientAttachmentIds(DocumentType type, List<String> selected, Integer demographicNo)
            throws PDFGenerationException {
        List<Integer> ids = new ArrayList<>(selected.size());
        for (String id : selected) {
            ids.add(Integer.parseInt(id));
        }
        if (!ids.isEmpty() && !attachmentOwnershipService.allBelongToDemographic(type, demographicNo, ids)) {
            throw new PDFGenerationException(ATTACHMENT_NOT_RENDERED);
        }
        return ids;
    }

    /**
     * Converts a string array to a mutable ArrayList.
     *
     * This method converts a string array into an ArrayList to allow modification.
     * If the input array is null, an empty list is returned.
     *
     * @param stringArray String[] the array to convert (may be null)
     * @return List&lt;String&gt; a mutable list containing all elements from the array, or empty list if input is null
     */
    private List<String> convertToList(String[] stringArray) {
        List<String> stringList = new ArrayList<>();
        if (stringArray != null) {
            Collections.addAll(stringList, stringArray);
        }
        return stringList;
    }

    /**
     * Retrieves the file size in bytes for a given file path.
     *
     * This method safely retrieves the file size for attachment metadata.
     * If an IOException occurs during file access, the error is logged and 0 is returned.
     *
     * @param filePath Path the file path to get the size for
     * @return Long the file size in bytes, or 0 if the file cannot be accessed
     */
    public Long getFileSize(Path filePath) {
        Long fileSize = 0l;
        try {
            fileSize = Files.size(filePath);
        } catch (IOException e) {
            logger.error("Error accessing file: " + e.getMessage(), e);
        }
        return fileSize;
    }

}
