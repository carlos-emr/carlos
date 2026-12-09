package io.github.carlos_emr.carlos.managers;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.DecimalFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import org.apache.commons.validator.EmailValidator;
import org.apache.logging.log4j.Logger;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.EmailConfigDaoImpl;
import io.github.carlos_emr.carlos.commn.dao.EmailLogDaoImpl;
import io.github.carlos_emr.carlos.commn.model.EmailAttachment;
import io.github.carlos_emr.carlos.commn.model.EmailConfig;
import io.github.carlos_emr.carlos.commn.model.EmailLog;
import io.github.carlos_emr.carlos.commn.model.enumerator.DocumentType;
import io.github.carlos_emr.carlos.documentManager.DocumentAttachmentManager;
import io.github.carlos_emr.carlos.email.core.EmailComposeWorkingDirectory;
import io.github.carlos_emr.carlos.email.core.EmailConsentResolver;
import io.github.carlos_emr.carlos.email.core.EmailConsentResult;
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

    public EmailComposeManager() { }

    @Autowired
    public EmailComposeManager(SecurityInfoManager securityInfoManager) {
        this.securityInfoManager = java.util.Objects.requireNonNull(securityInfoManager);
    }

    @Autowired
    private EmailConfigDaoImpl emailConfigDao;
    @Autowired
    private EmailLogDaoImpl emailLogDao;
    @Autowired
    private DemographicManager demographicManager;
    @Autowired
    private DocumentAttachmentManager documentAttachmentManager;
    @Autowired
    private FormsManager formsManager;
    @Autowired
    private SecurityInfoManager securityInfoManager;
    @Autowired
    private EmailConsentResolver emailConsentResolver;
    @Autowired
    private NioFileManager nioFileManager;
    private io.github.carlos_emr.carlos.documentManager.AttachmentOwnershipService attachmentOwnershipService;

    @Autowired
    public void setAttachmentOwnershipService(io.github.carlos_emr.carlos.documentManager.AttachmentOwnershipService service) {
        this.attachmentOwnershipService = java.util.Objects.requireNonNull(service);
    }

    /** Checks the complete draft before any attachment is rendered or copied. */
    public void requirePatientAttachments(Integer demographicNo, String fdid, String[] eForms,
            String[] documents, String[] labs, String[] hrms) throws PDFGenerationException {
        List<String> selectedEForms = convertToList(eForms);
        if (!StringUtils.isNullOrEmpty(fdid)) selectedEForms.add(0, fdid);
        requirePatientAttachmentSelection(DocumentType.EFORM, demographicNo, selectedEForms.toArray(String[]::new));
        requirePatientAttachmentSelection(DocumentType.DOC, demographicNo, documents);
        requirePatientAttachmentSelection(DocumentType.LAB, demographicNo, labs);
        requirePatientAttachmentSelection(DocumentType.HRM, demographicNo, hrms);
    }

    /** Refuses a missing or foreign record without disclosing its identity. */
    public void requirePatientAttachmentSelection(DocumentType type, Integer demographicNo, String... selected)
            throws PDFGenerationException {
        List<Integer> ids = new ArrayList<>();
        try {
            for (String id : convertToList(selected)) ids.add(Integer.parseInt(id));
        } catch (NumberFormatException invalid) {
            throw new PDFGenerationException("A selected email attachment could not be rendered");
        }
        if (!ids.isEmpty() && !attachmentOwnershipService.allBelongToDemographic(type, demographicNo, ids)) {
            throw new PDFGenerationException("A selected email attachment could not be rendered");
        }
    }

    /**
     * Prepares an existing email for resending by retrieving its log entry.
     *
     * This method retrieves the email log for a previously sent email to allow resending
     * with the same content and attachments. Requires email READ privilege and access to the
     * associated patient record before any message content is returned.
     *
     * @param loggedInInfo LoggedInInfo the current logged-in user session information
     * @param emailLogId Integer the unique identifier of the email log entry to retrieve
     * @return EmailLog the email log entry containing the original email data
     * @throws RuntimeException if the user lacks the required _email READ privilege
     * @throws PortalInviteEmailException if the email is a patient portal invitation
     * @throws DeviceCodeEmailException if the email carried a myCarlos device approval code
     */
    public EmailLog prepareEmailForResend(LoggedInInfo loggedInInfo, Integer emailLogId) {
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_email", SecurityInfoManager.READ, null)) {
            throw new SecurityException("missing required sec object (_email)");
        }

        EmailLog emailLog = emailLogDao.find(emailLogId);
        if (emailLog == null || emailLog.getDemographic() == null
                || emailLog.getDemographic().getDemographicNo() == null) {
            return null;
        }
        Integer demographicNo = emailLog.getDemographic().getDemographicNo();
        String patientId = String.valueOf(demographicNo);
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_demographic", SecurityInfoManager.READ, patientId)
                || !securityInfoManager.hasPrivilege(loggedInInfo, "_email", SecurityInfoManager.READ, patientId)
                || !securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, demographicNo)) {
            throw new SecurityException("Access to the email patient record is denied");
        }
        if (EmailLog.TransactionType.PORTAL_INVITE.equals(emailLog.getTransactionType())) {
            // A portal invitation carried a one-time code that activates a patient's portal account.
            // Reopening it in the compose window would hand that credential to anyone who may read the
            // patient's email history, so the invitation is resent from the portal panel instead.
            throw new PortalInviteEmailException(demographicNo);
        }
        if (EmailLog.TransactionType.MYCARLOS_CODE.equals(emailLog.getTransactionType())) {
            // Like an invitation, a device approval code is single-use and short-lived, and the
            // device-code job sends a new one when the device asks again. Its log row is not a draft
            // to reopen in the compose window.
            throw new DeviceCodeEmailException();
        }
        return emailLog;
    }

    /**
     * Refuses to reopen a patient portal invitation email, and names the patient whose portal page
     * resends it instead, so a caller can send staff there. Checked only after the caller was allowed
     * to read that patient's email.
     */
    /**
     * Refuses to reopen an email that carried a myCarlos device approval code. The device-code job
     * sends a fresh code when the device asks again. Checked only after the caller was allowed to
     * read that patient's email.
     */
    public static final class DeviceCodeEmailException extends SecurityException {
        private static final long serialVersionUID = 1L;

        public DeviceCodeEmailException() {
            super("myCarlos device code emails cannot be reopened");
        }
    }

    public static final class PortalInviteEmailException extends SecurityException {
        private static final long serialVersionUID = 1L;

        private final int demographicNo;

        public PortalInviteEmailException(int demographicNo) {
            super("portal invitation emails cannot be reopened");
            this.demographicNo = demographicNo;
        }

        /** @return the patient the invitation was sent to */
        public int demographicNo() {
            return demographicNo;
        }
    }

    /**
     * Prepares EForm attachments for email composition by rendering them as PDF documents.
     *
     * This method converts selected EForms into PDF format for email attachment. The fdid parameter
     * represents a featured form that will be prepended to the list of attached forms. Each EForm
     * is rendered with proper security context and file size calculation.
     *
     * @param loggedInInfo LoggedInInfo the current logged-in user session information
     * @param fdid String the featured/primary EForm document ID to prepend to attachments (optional, may be null)
     * @param attachedEForms String[] array of EForm IDs to attach to the email
     * @return List&lt;EmailAttachment&gt; list of prepared PDF email attachments with metadata
     * @throws PDFGenerationException if PDF rendering fails for any EForm
     * @throws SecurityException if the user lacks the required _eform READ privilege
     */
    public List<EmailAttachment> prepareEFormAttachments(LoggedInInfo loggedInInfo, String fdid, String[] attachedEForms) throws PDFGenerationException {
        return prepareEFormAttachments(loggedInInfo, fdid, attachedEForms, null);
    }

    /**
     * Renders selected eForm attachments and optionally transfers their files to a compose directory.
     * The caller retains ownership of the directory and must close it after use or transfer it to
     * submission state. This method does not close it on failure, allowing the caller to clean the
     * entire attempt, including attachments prepared by earlier calls.
     *
     * @param loggedInInfo current provider and security context
     * @param fdid optional source eForm data identifier
     * @param attachedEForms additional selected eForm identifiers
     * @param workingDirectory caller-owned directory, or null to retain legacy renderer paths
     * @return prepared attachment metadata; empty when no attachments are selected
     * @throws PDFGenerationException if a selected attachment cannot be rendered or safely adopted
     */
    public List<EmailAttachment> prepareEFormAttachments(
            LoggedInInfo loggedInInfo,
            String fdid,
            String[] attachedEForms,
            EmailComposeWorkingDirectory workingDirectory
    ) throws PDFGenerationException {
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_eform", SecurityInfoManager.READ, null)) {
            throw new SecurityException("missing required sec object (_eform)");
        }

        List<String> attachedEFormIds = convertToList(attachedEForms);
        if (!StringUtils.isNullOrEmpty(fdid)) {
            attachedEFormIds.add(0, fdid);
        }

        List<EmailAttachment> emailAttachments = new ArrayList<>();
        renderOrDiscard(emailAttachments, () -> {
            for (String eFormId : attachedEFormIds) {
                Path eFormPDFPath = documentAttachmentManager.renderDocument(loggedInInfo, DocumentType.EFORM, Integer.parseInt(eFormId));
                eFormPDFPath = ownGeneratedPdf(eFormPDFPath, workingDirectory);
                emailAttachments.add(new EmailAttachment(eFormPDFPath.getFileName().toString(), eFormPDFPath.toString(), DocumentType.EFORM, Integer.parseInt(eFormId), getFileSize(eFormPDFPath)));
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
     * @param loggedInInfo LoggedInInfo the current logged-in user session information
     * @param attachedDocuments String[] array of EDoc IDs to attach to the email
     * @return List&lt;EmailAttachment&gt; list of prepared PDF email attachments with metadata
     * @throws PDFGenerationException if PDF rendering fails for any electronic document
     * @throws SecurityException if the user lacks the required _edoc READ privilege
     */
    public List<EmailAttachment> prepareEDocAttachments(LoggedInInfo loggedInInfo, String[] attachedDocuments) throws PDFGenerationException {
        return prepareEDocAttachments(loggedInInfo, attachedDocuments, null);
    }

    /**
     * Renders selected document attachments and optionally transfers their files to a compose directory.
     * The caller retains ownership of the directory and must close it after use or transfer it to
     * submission state. This method does not close it on failure, allowing the caller to clean the
     * entire attempt, including attachments prepared by earlier calls.
     *
     * @param loggedInInfo current provider and security context
     * @param attachedDocuments selected document identifiers
     * @param workingDirectory caller-owned directory, or null to retain legacy renderer paths
     * @return prepared attachment metadata; empty when no attachments are selected
     * @throws PDFGenerationException if a selected attachment cannot be rendered or safely adopted
     */
    public List<EmailAttachment> prepareEDocAttachments(
            LoggedInInfo loggedInInfo,
            String[] attachedDocuments,
            EmailComposeWorkingDirectory workingDirectory
    ) throws PDFGenerationException {
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_edoc", SecurityInfoManager.READ, null)) {
            throw new SecurityException("missing required sec object (_edoc)");
        }

        List<String> attachedEDocIds = convertToList(attachedDocuments);

        List<EmailAttachment> emailAttachments = new ArrayList<>();
        renderOrDiscard(emailAttachments, () -> {
            for (String eDocId : attachedEDocIds) {
                Path eDocPDFPath = documentAttachmentManager.renderDocument(loggedInInfo, DocumentType.DOC, Integer.parseInt(eDocId));
                if (workingDirectory == null) eDocPDFPath = applicationTempFile(eDocPDFPath);
                eDocPDFPath = ownGeneratedPdf(eDocPDFPath, workingDirectory);
                emailAttachments.add(new EmailAttachment(eDocPDFPath.getFileName().toString(), eDocPDFPath.toString(), DocumentType.DOC, Integer.parseInt(eDocId), getFileSize(eDocPDFPath)));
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
     * @param loggedInInfo LoggedInInfo the current logged-in user session information
     * @param attachedLabs String[] array of lab result IDs to attach to the email
     * @return List&lt;EmailAttachment&gt; list of prepared PDF email attachments with metadata
     * @throws PDFGenerationException if PDF rendering fails for any laboratory result
     * @throws SecurityException if the user lacks the required _lab READ privilege
     */
    public List<EmailAttachment> prepareLabAttachments(LoggedInInfo loggedInInfo, String[] attachedLabs) throws PDFGenerationException {
        return prepareLabAttachments(loggedInInfo, attachedLabs, null);
    }

    /**
     * Renders selected lab attachments and optionally transfers their files to a compose directory.
     * The caller retains ownership of the directory and must close it after use or transfer it to
     * submission state. This method does not close it on failure, allowing the caller to clean the
     * entire attempt, including attachments prepared by earlier calls.
     *
     * @param loggedInInfo current provider and security context
     * @param attachedLabs selected lab identifiers
     * @param workingDirectory caller-owned directory, or null to retain legacy renderer paths
     * @return prepared attachment metadata; empty when no attachments are selected
     * @throws PDFGenerationException if a selected attachment cannot be rendered or safely adopted
     */
    public List<EmailAttachment> prepareLabAttachments(
            LoggedInInfo loggedInInfo,
            String[] attachedLabs,
            EmailComposeWorkingDirectory workingDirectory
    ) throws PDFGenerationException {
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_lab", SecurityInfoManager.READ, null)) {
            throw new SecurityException("missing required sec object (_lab)");
        }

        List<String> attachedLabIds = convertToList(attachedLabs);

        List<EmailAttachment> emailAttachments = new ArrayList<>();
        renderOrDiscard(emailAttachments, () -> {
            for (String labId : attachedLabIds) {
                Path labPDFPath = documentAttachmentManager.renderDocument(loggedInInfo, DocumentType.LAB, Integer.parseInt(labId));
                labPDFPath = ownGeneratedPdf(labPDFPath, workingDirectory);
                emailAttachments.add(new EmailAttachment(labPDFPath.getFileName().toString(), labPDFPath.toString(), DocumentType.LAB, Integer.parseInt(labId), getFileSize(labPDFPath)));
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
     * @param loggedInInfo LoggedInInfo the current logged-in user session information
     * @param attachedHRMDocuments String[] array of HRM document IDs to attach to the email
     * @return List&lt;EmailAttachment&gt; list of prepared PDF email attachments with metadata, or empty list if not in Ontario or lacking privileges
     * @throws PDFGenerationException if PDF rendering fails for any hospital report
     */
    public List<EmailAttachment> prepareHRMAttachments(LoggedInInfo loggedInInfo, String[] attachedHRMDocuments) throws PDFGenerationException {
        return prepareHRMAttachments(loggedInInfo, attachedHRMDocuments, null);
    }

    /**
     * Renders selected HRM report attachments and optionally transfers their files to a compose directory.
     * The caller retains ownership of the directory and must close it after use or transfer it to
     * submission state. This method does not close it on failure, allowing the caller to clean the
     * entire attempt, including attachments prepared by earlier calls.
     *
     * @param loggedInInfo current provider and security context
     * @param attachedHRMDocuments selected hospital-report identifiers
     * @param workingDirectory caller-owned directory, or null to retain legacy renderer paths
     * @return prepared attachment metadata; empty when no attachments are selected
     * @throws PDFGenerationException if a selected attachment cannot be rendered or safely adopted
     */
    public List<EmailAttachment> prepareHRMAttachments(
            LoggedInInfo loggedInInfo,
            String[] attachedHRMDocuments,
            EmailComposeWorkingDirectory workingDirectory
    ) throws PDFGenerationException {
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
            for (String hrmId : attachedHRMIds) {
                Path hrmPDFPath = documentAttachmentManager.renderDocument(loggedInInfo, DocumentType.HRM, Integer.parseInt(hrmId));
                hrmPDFPath = ownGeneratedPdf(hrmPDFPath, workingDirectory);
                emailAttachments.add(new EmailAttachment(hrmPDFPath.getFileName().toString(), hrmPDFPath.toString(), DocumentType.HRM, Integer.parseInt(hrmId), getFileSize(hrmPDFPath)));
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
        return prepareFormAttachments(request, response, attachedForms, demographicId, null);
    }

    /**
     * Renders selected form attachments and optionally transfers their files to a compose directory.
     * The caller retains ownership of the directory and must close it after use or transfer it to
     * submission state. This method does not close it on failure, allowing the caller to clean the
     * entire attempt, including attachments prepared by earlier calls.
     *
     * @param request current authenticated request
     * @param response current servlet response
     * @param attachedForms selected form identifiers
     * @param demographicId patient whose forms are rendered
     * @param workingDirectory caller-owned directory, or null to retain legacy renderer paths
     * @return prepared attachment metadata; empty when no attachments are selected
     * @throws PDFGenerationException if a selected attachment cannot be rendered or safely adopted
     */
    public List<EmailAttachment> prepareFormAttachments(
            HttpServletRequest request,
            HttpServletResponse response,
            String[] attachedForms,
            Integer demographicId,
            EmailComposeWorkingDirectory workingDirectory
    ) throws PDFGenerationException {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_form", SecurityInfoManager.READ, String.valueOf(demographicId))) {
            throw new SecurityException("missing required sec object (_form)");
        }

        List<String> attachedFormIds = convertToList(attachedForms);

        List<EmailAttachment> emailAttachments = new ArrayList<>();
        renderOrDiscard(emailAttachments, () -> {
            for (String formId : attachedFormIds) {
                Path formPDFPath = formsManager.renderForm(request, response, Integer.parseInt(formId), demographicId);
                formPDFPath = ownGeneratedPdf(formPDFPath, workingDirectory);
                emailAttachments.add(new EmailAttachment(formPDFPath.getFileName().toString(), formPDFPath.toString(), DocumentType.FORM, Integer.parseInt(formId), getFileSize(formPDFPath)));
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
     * consent type in user properties. Returns the consent type name, stable status code, and
     * resource-bundle key used to localize the status at the view boundary.
     *
     * @param loggedInInfo LoggedInInfo the current logged-in user session information
     * @param demographicId Integer the patient demographic ID to check consent for
     * @return String[] array with three elements: [0] consent type name, [1] status code,
     *         [2] status message key
     * @throws RuntimeException if the user lacks the required _email READ privilege
     */
    public String[] getEmailConsentStatus(LoggedInInfo loggedInInfo, Integer demographicId) {
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_email", SecurityInfoManager.READ, null)) {
            throw new SecurityException("missing required sec object (_email)");
        }

        EmailConsentResult consent = emailConsentResolver.resolve(loggedInInfo, demographicId);
        return new String[]{consent.getConsentName(), consent.getStatusCode(), consent.getMessageKey()};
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
        return emailConsentResolver.isConfigured();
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

    private static Path ownGeneratedPdf(
            Path generatedPdf,
            EmailComposeWorkingDirectory workingDirectory
    ) throws PDFGenerationException {
        if (generatedPdf == null) {
            throw new PDFGenerationException("A selected email attachment could not be rendered");
        }
        if (workingDirectory == null) {
            return generatedPdf;
        }
        try {
            return workingDirectory.adoptGeneratedPdf(generatedPdf);
        } catch (IOException e) {
            throw new PDFGenerationException("Unable to secure generated email attachment", e);
        }
    }

}
