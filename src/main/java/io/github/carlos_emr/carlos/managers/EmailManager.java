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

import io.github.carlos_emr.carlos.utility.PatientRecordAccess;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Objects;
import java.util.Set;

import org.apache.commons.lang3.math.NumberUtils;
import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.PMmodule.model.ProgramProvider;
import io.github.carlos_emr.carlos.PMmodule.service.ProgramManager;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNoteLink;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.commn.dao.EmailConfigDaoImpl;
import io.github.carlos_emr.carlos.commn.dao.EmailLogDaoImpl;
import io.github.carlos_emr.carlos.commn.dao.ProviderExtDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.EmailAttachment;
import io.github.carlos_emr.carlos.commn.model.EmailConfig;
import io.github.carlos_emr.carlos.commn.model.EmailLog;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.EmailLog.ChartDisplayOption;
import io.github.carlos_emr.carlos.commn.model.EmailLog.EmailStatus;
import io.github.carlos_emr.carlos.commn.model.SecRole;
import io.github.carlos_emr.carlos.commn.model.enumerator.DocumentType;
import io.github.carlos_emr.carlos.documentManager.ConvertToEdoc;
import io.github.carlos_emr.carlos.documentManager.DocumentAttachmentManager;
import io.github.carlos_emr.carlos.documentManager.htmlpdf.service.HtmlPdfRenderService;
import jakarta.servlet.ServletContext;
import io.github.carlos_emr.carlos.email.core.EmailConsentRefusedException;
import io.github.carlos_emr.carlos.email.core.EmailData;
import io.github.carlos_emr.carlos.email.core.EmailFailureMessage;
import io.github.carlos_emr.carlos.email.core.EmailAttachmentSettings;
import io.github.carlos_emr.carlos.email.core.EmailFieldLengthException;
import io.github.carlos_emr.carlos.email.core.EmailFieldLengthValidator;
import io.github.carlos_emr.carlos.email.core.EmailSender;
import io.github.carlos_emr.carlos.email.core.EmailStatusResult;
import io.github.carlos_emr.carlos.email.util.EmailNoteUtil;
import io.github.carlos_emr.carlos.utility.EmailSendingException;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import io.github.carlos_emr.carlos.utility.PDFEncryptionUtil;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import org.owasp.encoder.Encode;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.encounter.data.EctProgram;
import io.github.carlos_emr.carlos.util.StringUtils;

/**
 * Email management service for the OpenO EMR healthcare system.
 *
 * This manager provides comprehensive email functionality for healthcare providers,
 * including secure email transmission, encryption support for PHI (Protected Health Information),
 * attachment handling, and integration with patient charts through case management notes.
 *
 * Key Features:
 * - Secure email sending with role-based access control (_email privilege)
 * - Optional PDF encryption for messages and attachments containing PHI
 * - Email status tracking and audit logging
 * - Integration with patient demographic records and provider profiles
 * - Automatic chart note creation with configurable display options
 * - Email outbox management with status monitoring
 *
 * Security Considerations:
 * - All operations require _email security privilege (READ or WRITE)
 * - PHI content can be encrypted using password-protected PDFs
 * - Email activity is logged for audit compliance
 * - User inputs are sanitized using OWASP encoding
 *
 * @see EmailLog
 * @see EmailConfig
 * @see EmailData
 * @see EmailSender
 * @see CaseManagementNote
 * @since 2026-01-24
 */
@Service
public class EmailManager {
    private final Logger logger = MiscUtils.getLogger();

    @Autowired
    private EmailConfigDaoImpl emailConfigDao;
    @Autowired
    private EmailLogDaoImpl emailLogDao;
    @Autowired
    private CaseManagementManager caseManagementManager;
    @Autowired
    private DemographicManager demographicManager;
    @Autowired
    private DocumentAttachmentManager documentAttachmentManager;
    @Autowired
    private ProgramManager programManager;
    @Autowired
    private ProviderManager2 providerManager;
    @Autowired
    private SecurityInfoManager securityInfoManager;
    @Autowired
    private EmailComposeManager emailComposeManager;
    @Autowired
    private EformDataManager eformDataManager;
    @Autowired
    private FormsManager formsManager;
    @Autowired
    private ProviderExtDao providerExtDao;
    @Autowired
    private NioFileManager nioFileManager;
    @Autowired
    private HtmlPdfRenderService htmlPdfRenderService;
    @Autowired(required = false)
    private ServletContext servletContext;

    /**
     * Sends an email with optional encryption and creates a corresponding email log entry.
     *
     * This method orchestrates the complete email sending workflow including field sanitization,
     * outbox preparation, optional encryption, transmission, and status tracking. If configured
     * to display in the patient chart, it also creates a case management note documenting the
     * email communication.
     *
     * The method performs the following steps:
     * 1. Validates user has _email WRITE privilege
     * 2. Sanitizes email data fields and rejects any that would not fit the email log, then refuses
     *    an email to a patient whose chart says that they refused email
     * 3. Creates an email log entry in UNCONFIRMED status
     * 4. Encrypts message and/or attachments if requested
     * 5. Sends email via configured email server
     * 6. Updates log status to SUCCESS or FAILED, or leaves it UNCONFIRMED when the mail service got
     *    the email and did not say whether it accepted it
     * 7. Creates chart note if configured for WITH_FULL_NOTE display. The email has been delivered by
     *    then, so a note that cannot be written is reported by {@link EmailLog#isChartNoteMissing()}
     *    and not by an exception, which would read as a failed send and invite a second one.
     *
     * @param loggedInInfo LoggedInInfo the logged-in user session information
     * @param emailData EmailData containing email subject, body, recipients, attachments, and configuration options
     * @return EmailLog the persisted email log entry with final status and metadata
     * @throws RuntimeException if user lacks _email WRITE privilege
     * @throws EmailFieldLengthException if a field is too long for the email log; nothing is
     *         persisted or sent in that case
     * @throws EmailConsentRefusedException if the patient refused email; nothing is persisted or sent
     */
    public EmailLog sendEmail(LoggedInInfo loggedInInfo, EmailData emailData) {
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_email", SecurityInfoManager.WRITE, null)) {
            throw new RuntimeException("missing required sec object (_email)");
        }

        sanitizeEmailFields(emailData);
        // Validate after sanitizing so fields that will not be stored (e.g. the password when
        // encryption is off) are not reported. The emailLog insert below would otherwise truncate
        // or fail on an over-length value, so reject before anything is persisted or sent.
        List<EmailFieldLengthValidator.Violation> violations = EmailFieldLengthValidator.validate(emailData);
        if (!violations.isEmpty()) {
            throw new EmailFieldLengthException(violations);
        }
        // Read here and not from the request: the window can be a copy of an older email, or was opened
        // before the patient refused.
        if (emailComposeManager.hasRefusedEmail(loggedInInfo, emailData.getDemographicNo())) {
            LogAction.addLog(loggedInInfo, "EmailManager.sendEmail", "Email", "refused: patient consent",
                    String.valueOf(emailData.getDemographicNo()), "");
            throw new EmailConsentRefusedException();
        }
        EmailLog emailLog = prepareEmailForOutbox(loggedInInfo, emailData);
        List<Path> madeFiles = new ArrayList<>();
        try {
            if (emailData.getIsEncrypted()) {
                encryptEmail(emailData, madeFiles);
            }
            EmailSender emailSender = new EmailSender(loggedInInfo, emailLog.getEmailConfig(), emailData, securityInfoManager);
            emailSender.send();
            updateEmailStatus(loggedInInfo, emailLog, EmailStatus.SUCCESS, "");
            if (emailLog.getChartDisplayOption().equals(ChartDisplayOption.WITH_FULL_NOTE)) {
                addNoteOfDeliveredEmail(loggedInInfo, emailLog);
            }
        } catch (EmailSendingException e) {
            EmailStatus status = e.getReason() == EmailSendingException.Reason.UNCONFIRMED
                    ? EmailStatus.UNCONFIRMED : EmailStatus.FAILED;
            updateEmailStatus(loggedInInfo, emailLog, status, EmailFailureMessage.ofSend(loggedInInfo.getLocale(), e));
            // The trace leaves the messages out: a mail server's reply can name the patient's address.
            logger.error("Email {} ended {} ({}, code {}): {}",
                    emailLog.getId(), status, e.getReason(), e.getReplyCode(), LogSafe.exceptionTrace(e));
        } finally {
            // One of them is the message in the clear. A resend makes its own.
            deleteFiles(madeFiles);
        }
        return emailLog;
    }

    private void deleteFiles(List<Path> files) {
        for (Path file : files) {
            try {
                Files.deleteIfExists(file);
            } catch (IOException | RuntimeException e) {
                logger.warn("A file made for an email could not be deleted; causeType={}", e.getClass().getName());
            }
        }
    }

    private void addNoteOfDeliveredEmail(LoggedInInfo loggedInInfo, EmailLog emailLog) {
        try {
            addEmailNote(loggedInInfo, emailLog);
        } catch (RuntimeException e) {
            emailLog.setChartNoteMissing(true);
            // The trace leaves the message out: a database error can quote the text of the note.
            logger.error("Email {} was sent, but its chart note could not be written: {}",
                    emailLog.getId(), LogSafe.exceptionTrace(e));
        }
    }

    /**
     * Prepares an email for sending by creating and persisting an email log entry in the outbox.
     *
     * This method creates a comprehensive email log record that captures all email metadata,
     * configuration, and content. The log remains UNCONFIRMED until a transport outcome is
     * recorded. An interrupted send can therefore remain visible for manual reconciliation.
     *
     * The method:
     * 1. Retrieves active email configuration for the sender
     * 2. Loads demographic and provider information
     * 3. Creates EmailLog entity with all email data
     * 4. Persists the email log to database
     * 5. Creates audit log entry for compliance tracking
     *
     * @param loggedInInfo LoggedInInfo the logged-in user session information
     * @param emailData EmailData containing email content, recipients, and configuration
     * @return EmailLog the persisted email log entry ready for transmission
     * @throws RuntimeException if user lacks _email WRITE privilege
     */
    public EmailLog prepareEmailForOutbox(LoggedInInfo loggedInInfo, EmailData emailData) {
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_email", SecurityInfoManager.WRITE, null)) {
            throw new RuntimeException("missing required sec object (_email)");
        }

        if (emailData.getSenderConfigId() == null) {
            throw new IllegalArgumentException("Sender email configuration ID is required");
        }
        // An account entered since the last start of CARLOS still has its password in plain text.
        emailConfigDao.encryptCredentials(emailData.getSenderConfigId());
        EmailConfig emailConfig = emailConfigDao.findActiveEmailConfigById(emailData.getSenderConfigId());
        if (emailConfig == null) {
            throw new IllegalArgumentException("No active email configuration found for ID " + emailData.getSenderConfigId());
        }
        Demographic demographic = demographicManager.getDemographic(loggedInInfo, emailData.getDemographicNo());
        Provider provider = providerManager.getProvider(loggedInInfo, emailData.getProviderNo());

        EmailLog emailLog = new EmailLog(emailConfig, emailConfig.getSenderEmail(), emailData.getRecipients(), emailData.getSubject(), emailData.getBody(), EmailStatus.UNCONFIRMED);
        setEmailAttachments(emailLog, emailData.getAttachments());
        emailLog.setEncryptedMessage(emailData.getEncryptedMessage());
        emailLog.setPassword(emailData.getPassword());
        emailLog.setPasswordClue(emailData.getPasswordClue());
        emailLog.setIsEncrypted(emailData.getIsEncrypted());
        emailLog.setIsAttachmentEncrypted(emailData.getIsAttachmentEncrypted());
        emailLog.setChartDisplayOption(emailData.getChartDisplayOption());
        emailLog.setInternalComment(emailData.getInternalComment());
        emailLog.setTransactionType(emailData.getTransactionType());
        emailLog.setAdditionalParams(emailData.getAdditionalParams());
        emailLog.setDemographic(demographic);
        emailLog.setProvider(provider);
        emailLogDao.persistForCurrentRecipients(emailLog);

        LogAction.addLog(loggedInInfo, "EmailManager.prepareEmailForOutbox", "Email", "emailLogId=" + emailLog.getId(), String.valueOf(emailLog.getDemographic().getDemographicNo()), "");

        return emailLog;
    }

    /**
     * Updates the status of an email log entry by ID.
     *
     * This is a convenience method that loads the email log by ID and delegates to the
     * main status update method. It is useful when only the email log ID is available.
     *
     * @param loggedInInfo LoggedInInfo the logged-in user session information
     * @param emailLogId Integer the unique identifier of the email log entry to update
     * @param emailStatus EmailStatus the new status to set (SUCCESS, FAILED, RESOLVED, etc.)
     * @param errorMessage String the error message to store, empty string if no error
     * @return EmailLog the updated transport log, or the refreshed stored state after resolution;
     *         null if the log is missing
     * @throws SecurityException if user lacks _email WRITE privilege
     * @throws NullPointerException if emailStatus is null and the log exists
     */
    public EmailLog updateEmailStatus(LoggedInInfo loggedInInfo, Integer emailLogId, EmailStatus emailStatus, String errorMessage) {
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_email", SecurityInfoManager.WRITE, null)) {
            throw new SecurityException("missing required sec object (_email)");
        }

        EmailLog emailLog = emailLogDao.find(emailLogId);
        if (emailLog == null) {
            return null;
        }
        if (emailStatus == EmailStatus.RESOLVED && emailLog.getDemographic() != null
                && !securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, emailLog.getDemographic().getDemographicNo())) {
            throw new SecurityException("Email patient access denied");
        }
        return updateEmailStatus(loggedInInfo, emailLog, emailStatus, errorMessage);
    }

    /**
     * Updates the status of an email log entry with new status and error message.
     *
     * Transport updates change the email log status in both the database and the supplied in-memory object.
     * The timestamp is updated to the current time for status changes, but left untouched when
     * resolving an issue (RESOLVED status) to preserve the latest stored send time.
     * Resolution returns refreshed stored state rather than mutating an earlier snapshot.
     *
     * Common status values:
     * - SUCCESS: Email sent successfully
     * - FAILED: Email transmission failed
     * - RESOLVED: Issue with email has been resolved by user
     *
     * @param loggedInInfo LoggedInInfo the logged-in user session information
     * @param emailLog EmailLog the email log entry to update
     * @param emailStatus EmailStatus the new status to set
     * @param errorMessage String the error message to store, empty string if no error
     * @return EmailLog the updated transport log, or the refreshed stored state after resolution;
     *         null if the log disappeared before resolution
     * @throws SecurityException if user lacks _email WRITE privilege
     * @throws NullPointerException if emailStatus is null
     */
    public EmailLog updateEmailStatus(LoggedInInfo loggedInInfo, EmailLog emailLog, EmailStatus emailStatus, String errorMessage) {
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_email", SecurityInfoManager.WRITE, null)) {
            throw new SecurityException("missing required sec object (_email)");
        }

        Objects.requireNonNull(emailStatus, "emailStatus");
        Date newTimestamp = emailStatus == EmailStatus.RESOLVED ? null : new Date();

        emailLogDao.updateEmailStatus(emailLog.getId(), emailStatus, errorMessage, newTimestamp);
        if (emailStatus == EmailStatus.RESOLVED) {
            return emailLogDao.findFresh(emailLog.getId());
        }

        // Update object in memory so caller still has the right values
        emailLog.setStatus(emailStatus);
        emailLog.setErrorMessage(errorMessage);
        emailLog.setTimestamp(newTimestamp);

        return emailLog;
    }

    /**
     * Retrieves email status results filtered by date range, demographic, sender, and status.
     *
     * This method provides comprehensive email log querying for reporting and monitoring purposes.
     * All filter parameters are optional (can be null) to allow flexible searching. Results are
     * converted to EmailStatusResult DTOs for UI display and sorted by timestamp.
     *
     * Date parameters are parsed in yyyy-MM-dd format:
     * - dateBeginStr is set to 00:00:00 on the specified date
     * - dateEndStr is set to 23:59:59 on the specified date
     *
     * If date parsing fails, an empty list is returned.
     *
     * @param loggedInInfo LoggedInInfo the logged-in user session information
     * @param dateBeginStr String the start date in yyyy-MM-dd format, or null for no start date
     * @param dateEndStr String the end date in yyyy-MM-dd format, or null for no end date
     * @param demographicNo Integer the patient demographic number to filter by, or null for all patients
     * @param senderEmailAddress String the sender email address to filter by, or blank for all senders
     * @param emailStatus EmailStatus the email status to filter by, or null for all statuses
     * @return List&lt;EmailStatusResult&gt; list of email status results matching the filter criteria, sorted by timestamp
     * @throws RuntimeException if user lacks _email READ privilege
     */
    public List<EmailStatusResult> getEmailStatusByDateDemographicSenderStatus(LoggedInInfo loggedInInfo,
            String dateBeginStr, String dateEndStr, Integer demographicNo, String senderEmailAddress,
            EmailStatus emailStatus) {
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_email", SecurityInfoManager.READ, null)) {
            throw new RuntimeException("missing required sec object (_email)");
        }

        Date dateBegin = parseDate(dateBeginStr, "yyyy-MM-dd", "00:00:00");
        Date dateEnd = parseDate(dateEndStr, "yyyy-MM-dd", "23:59:59");
        if (dateBegin == null || dateEnd == null) {
            return Collections.emptyList();
        }

        List<EmailLog> resultList = emailLogDao.getEmailStatusByDateDemographicSenderStatus(
                dateBegin, dateEnd, demographicNo, senderEmailAddress, emailStatus);
        var linked = resultList.stream().filter(log -> log.getDemographic() != null).toList();
        var allowed = PatientRecordAccess.unlockedPatients(securityInfoManager, loggedInInfo,
                linked.stream().map(log -> log.getDemographic().getDemographicNo()).toList());
        return retriveEmailStatusResultList(linked.stream()
                .filter(log -> allowed.contains(log.getDemographic().getDemographicNo())).toList());
    }

    /**
     * Checks the current user's email access once per chart response, before looking up any targets.
     *
     * @param loggedInInfo the current user
     * @param ids email targets of the latest links in the already authorized note selection
     * @return existing log IDs, or an empty set when email notes must be hidden
     */
    public Set<Integer> findReadableEmailLogIds(LoggedInInfo loggedInInfo, Collection<Integer> ids) {
        if (ids == null || ids.isEmpty()
                || !securityInfoManager.hasPrivilege(loggedInInfo, "_email", SecurityInfoManager.READ, null)) {
            return Set.of();
        }
        return emailLogDao.findExistingIds(ids);
    }

    /**
     * Retrieves the email log associated with a case management note.
     *
     * This method enables bidirectional navigation between chart notes and email communications.
     * When an email is configured to display in the patient chart (WITH_FULL_NOTE option),
     * a case management note is created and linked to the email log. This method retrieves
     * the original email log from the note ID.
     *
     * @param loggedInInfo LoggedInInfo the logged-in user session information
     * @param noteId Long the unique identifier of the case management note
     * @return EmailLog the email log associated with the note, or null if no email link exists
     * @throws RuntimeException if user lacks _email READ privilege
     */
    public EmailLog getEmailLogByCaseManagementNoteId(LoggedInInfo loggedInInfo, Long noteId) {
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_email", SecurityInfoManager.READ, null)) {
            throw new RuntimeException("missing required sec object (_email)");
        }

        CaseManagementNoteLink caseManagementNoteLink = caseManagementManager.getLatestLinkByNote(noteId);
        if (caseManagementNoteLink == null || !caseManagementNoteLink.getTableName().equals(CaseManagementNoteLink.EMAIL)) {
            return null;
        }
        Long emailLogId = caseManagementNoteLink.getTableId();
        return emailLogDao.find(emailLogId.intValue());
    }

    /**
     * Creates a case management note in the patient chart documenting an email communication.
     *
     * This method is called when an email is configured with ChartDisplayOption.WITH_FULL_NOTE.
     * It creates a formatted chart note containing email metadata (subject, recipients, timestamp)
     * and links it to the email log for bidirectional navigation.
     *
     * The note is automatically:
     * - Signed by the current provider
     * - Associated with the current program
     * - Linked to the email log via CaseManagementNoteLink
     * - Created with doctor role (or program-specific role if available)
     *
     * @param loggedInInfo LoggedInInfo the logged-in user session information
     * @param emailLog EmailLog the email log to document in the chart
     * @throws RuntimeException if user lacks _email READ privilege
     */
    public void addEmailNote(LoggedInInfo loggedInInfo, EmailLog emailLog) {
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_email", SecurityInfoManager.READ, null)) {
            throw new RuntimeException("missing required sec object (_email)");
        }

        EmailNoteUtil emailNoteUtil = new EmailNoteUtil(loggedInInfo, emailLog, eformDataManager, formsManager, providerExtDao);
        String emailNote = emailNoteUtil.createNote();

        String providerNo = loggedInInfo.getLoggedInProviderNo();
        String programId = new EctProgram(loggedInInfo.getSession()).getProgram(providerNo);
        Date creationDate = new Date();

        // Program 0 is where a clinic without programs files its notes. Nobody is a member of it, and
        // the lookup refuses it, so such a note gets the doctor role (or "0" if renamed) like any other without a member.
        ProgramProvider programProvider = NumberUtils.toLong(programId) > 0
                ? programManager.getProgramProvider(providerNo, programId) : null;
        String role;
        if (programProvider != null && programProvider.getRoleId() != null) {
            role = String.valueOf(programProvider.getRoleId());
        } else {
            SecRole doctorRole = caseManagementManager.getSecRoleByRoleName("doctor");
            role = doctorRole != null && doctorRole.getId() != null ? String.valueOf(doctorRole.getId()) : "0";
        }

        CaseManagementNote caseManagementNote = new CaseManagementNote();
        caseManagementNote.setUpdate_date(creationDate);
        caseManagementNote.setObservation_date(creationDate);
        caseManagementNote.setDemographic_no(String.valueOf(emailLog.getDemographic().getDemographicNo()));
        caseManagementNote.setProviderNo(providerNo);
        caseManagementNote.setNote(emailNote);
        caseManagementNote.setSigned(true);
        caseManagementNote.setSigning_provider_no(providerNo);
        caseManagementNote.setProgram_no(programId);
        caseManagementNote.setReporter_caisi_role(role);
        caseManagementNote.setReporter_program_team("0");
        caseManagementNote.setHistory(emailNote);
        caseManagementManager.saveEmailNote(caseManagementNote, emailLog.getId());
    }

    /**
     * Creates and associates email attachments with an email log entry.
     *
     * This helper method creates new EmailAttachment instances linked to the email log,
     * copying metadata from the source attachments. Each attachment includes file name,
     * file path, document type, and optional document ID for referenced documents.
     *
     * @param emailLog EmailLog the email log to attach files to
     * @param emailAttachments List&lt;EmailAttachment&gt; the source attachments to copy
     */
    private void setEmailAttachments(EmailLog emailLog, List<EmailAttachment> emailAttachments) {
        List<EmailAttachment> emailAttachmentList = new ArrayList<>();
        for (EmailAttachment emailAttachment : emailAttachments) {
            emailAttachmentList.add(new EmailAttachment(emailLog, emailAttachment.getFileName(), emailAttachment.getFilePath(), emailAttachment.getDocumentType(), emailAttachment.getDocumentId()));
        }
        emailLog.setEmailAttachments(emailAttachmentList);
    }

    /**
     * Sanitizes and normalizes email data fields based on encryption settings.
     *
     * This method ensures encryption-related fields are consistent with the selected
     * encryption options. It clears encryption fields when encryption is not needed,
     * and clears the internal comment when no chart note will be created.
     *
     * Sanitization rules:
     * - If no encrypted message and no attachments: disable encryption entirely
     * - If no encrypted message and unencrypted attachments: disable encryption
     * - If encryption disabled: clear all encryption-related fields (checked first)
     * - If no attachments: disable attachment encryption
     * - If no chart note: clear internal comment
     *
     * @param emailData EmailData the email data to sanitize
     */
    private void sanitizeEmailFields(EmailData emailData) {
        // Every send path, not only the eForm setup, must strip line breaks from the subject: the
        // direct compose POST reaches here with the raw request value, and CR/LF in a subject is
        // an SMTP header injection. Done before validation so the stored and sent subjects match.
        emailData.setSubject(EmailAttachmentSettings.sanitizeSubject(emailData.getSubject()));
        // The eForm setup strips control characters from the password and clue, but the direct
        // compose and resend POSTs reach here with the raw values. Apply the same rule to every
        // path, before validation, so the length check, the stored value and the PDF password
        // all see one value (the compose page counts these fields the same way).
        emailData.setPassword(EmailAttachmentSettings.sanitizePassword(emailData.getPassword()));
        emailData.setPasswordClue(EmailAttachmentSettings.sanitizePassword(emailData.getPasswordClue()));
        if (!emailData.getIsEncrypted()) {
            // Encryption is off, so nothing below will use these fields: the encrypted message is
            // only ever sent as the password-protected PDF. Clear them first. Previously an
            // encrypted message typed before switching encryption off (and with no attachments)
            // was kept and stored although never sent, and the length check could then reject a
            // field the compose page hides and does not check, e.g. on an eForm auto-send.
            emailData.setEncryptedMessage("");
            emailData.setIsAttachmentEncrypted(false);
            emailData.setPassword("");
            emailData.setPasswordClue("");
        } else if (StringUtils.isNullOrEmpty(emailData.getEncryptedMessage()) && emailData.getAttachments().isEmpty()) {
            emailData.setIsEncrypted(false);
            emailData.setIsAttachmentEncrypted(false);
            emailData.setPassword("");
            emailData.setPasswordClue("");
        } else if (StringUtils.isNullOrEmpty(emailData.getEncryptedMessage()) && emailData.getAttachments().size() > 0 && !emailData.getIsAttachmentEncrypted()) {
            emailData.setIsEncrypted(false);
            emailData.setIsAttachmentEncrypted(false);
            emailData.setPassword("");
            emailData.setPasswordClue("");
        } else if (emailData.getAttachments().isEmpty()) {
            emailData.setIsAttachmentEncrypted(false);
        }

        if (emailData.getChartDisplayOption().equals(ChartDisplayOption.WITHOUT_NOTE)) {
            emailData.setInternalComment("");
        }
    }

    /**
     * Encrypts the email message and/or attachments as password-protected PDFs.
     *
     * This method handles encryption of PHI content for secure transmission. It converts
     * the encrypted message to a PDF attachment and encrypts selected attachments, then
     * appends the password clue to the email body.
     *
     * Encryption workflow:
     * 1. Convert encrypted message text to PDF attachment (if present)
     * 2. Collect attachments to encrypt based on isAttachmentEncrypted flag
     * 3. Encrypt all selected attachments with the provided password
     * 4. Update email attachments list with encrypted files
     * 5. Append password clue to email body
     *
     * @param emailData EmailData the email data containing content to encrypt
     * @param madeFiles List&lt;Path&gt; receives every file made here, for deletion after the send
     * @throws EmailSendingException if PDF encryption fails
     */
    private void encryptEmail(EmailData emailData, List<Path> madeFiles) throws EmailSendingException {
        // Encrypt message and attachment
        List<EmailAttachment> encryptableAttachments = new ArrayList<>();
        if (!StringUtils.isNullOrEmpty(emailData.getEncryptedMessage())) {
            encryptableAttachments.add(createMessageAttachment(emailData, madeFiles));
        }
        if (emailData.getIsAttachmentEncrypted() && !emailData.getAttachments().isEmpty()) {
            encryptableAttachments.addAll(emailData.getAttachments());
        }
        List<EmailAttachment> emailAttachments =
                encryptAttachments(encryptableAttachments, emailData.getPassword(), madeFiles);
        if (!emailData.getIsAttachmentEncrypted() && !emailData.getAttachments().isEmpty()) {
            emailAttachments.addAll(emailData.getAttachments());
        }
        emailData.setAttachments(emailAttachments);

        //append password clue
        emailData.setBody(emailData.getBody() + "\n\n*****\n" + emailData.getPasswordClue().trim() + "\n*****\n");
    }

    /**
     * Creates a PDF attachment from the encrypted message text.
     *
     * This method converts plain text message content to an HTML-formatted PDF for encryption.
     * The text is OWASP-encoded for security and newlines are converted to HTML breaks.
     *
     * @param emailData EmailData containing the encrypted message text
     * @param madeFiles List&lt;Path&gt; receives the message PDF
     * @return EmailAttachment a new attachment with the message PDF, or null if message is empty
     * @throws EmailSendingException if the message cannot be converted to PDF
     */
    private EmailAttachment createMessageAttachment(EmailData emailData, List<Path> madeFiles) throws EmailSendingException {
        if (StringUtils.isNullOrEmpty(emailData.getEncryptedMessage())) {
            return null;
        }
        String htmlSafeMessage = Encode.forHtmlContent(emailData.getEncryptedMessage()).replace("\n", "<br>");
        emailData.setEncryptedMessage(htmlSafeMessage);
        Path encryptedMessagePDF = ConvertToEdoc.saveAsTempPDF(
                emailData, new ConvertToEdoc.Services(nioFileManager, htmlPdfRenderService, servletContext));
        if (encryptedMessagePDF == null) {
            // saveAsTempPDF returns null when the conversion fails. This message is stored in the email log, so it names no content.
            throw new EmailSendingException("Encrypted message could not be converted to PDF");
        }
        madeFiles.add(encryptedMessagePDF);
        EmailAttachment emailAttachment = new EmailAttachment("message.pdf", encryptedMessagePDF.toString(), DocumentType.DOC, -1);
        return emailAttachment;
    }

    /**
     * Encrypts a list of PDF attachments with password protection.
     *
     * This method iterates through attachments and encrypts each PDF file using the
     * provided password. The given attachments keep the paths of their own files, which
     * the caller deletes.
     *
     * @param encryptableAttachments List&lt;EmailAttachment&gt; the attachments to encrypt
     * @param password String the password to protect the PDFs with
     * @param madeFiles List&lt;Path&gt; receives the encrypted files
     * @return List&lt;EmailAttachment&gt; the same attachments with the encrypted files
     * @throws EmailSendingException if PDF encryption fails for any attachment
     */
    // FindSecBugs PATH_TRAVERSAL_IN: path derived from trusted configuration/constant/DB value, not user-controllable input
    @SuppressFBWarnings(value = "PATH_TRAVERSAL_IN", justification = "path derived from trusted configuration/constant/DB value, not user-controllable input")
    private List<EmailAttachment> encryptAttachments(List<EmailAttachment> encryptableAttachments, String password,
            List<Path> madeFiles) throws EmailSendingException {
        List<EmailAttachment> encryptedAttachments = new ArrayList<>();
        for (EmailAttachment attachment : encryptableAttachments) {
            try {
                Path attachmentPDFPath = PathValidationUtils.resolveTrustedPath(new File(attachment.getFilePath())).toPath();
                attachmentPDFPath = PDFEncryptionUtil.encryptPDF(attachmentPDFPath, password);
                madeFiles.add(attachmentPDFPath);
                encryptedAttachments.add(new EmailAttachment(attachment.getFileName(), attachmentPDFPath.toString(),
                        attachment.getDocumentType(), attachment.getDocumentId()));
            } catch (IOException e) {
                logger.error("Failed to create encrypted email attachments", e);
                throw new EmailSendingException("Failed to create encrypted email attachments", e);
            }
        }
        return encryptedAttachments;
    }

    /**
     * Parses a date string with optional time component into a Date object.
     *
     * This utility method handles date parsing with configurable format and time.
     * If time is not provided or empty, the date is set to start of day (00:00:00).
     *
     * @param date String the date string to parse
     * @param format String the date format pattern (e.g., "yyyy-MM-dd")
     * @param time String the time string in HH:mm:ss format, or null/empty for start of day
     * @return Date the parsed date with time in system default timezone, or null if parsing fails
     */
    private Date parseDate(String date, String format, String time) {
        if (date == null) {
            return null;
        }
        try {
            DateTimeFormatter formatter = DateTimeFormatter.ofPattern(format);
            LocalDate localDate = LocalDate.parse(date, formatter);
            if (time == null || time.isEmpty()) {
                return Date.from(localDate.atStartOfDay(ZoneId.systemDefault()).toInstant());
            }
            LocalTime localTime = LocalTime.parse(time);
            LocalDateTime localDateTime = localDate.atTime(localTime);
            return Date.from(localDateTime.atZone(ZoneId.systemDefault()).toInstant());
        } catch (DateTimeParseException e) {
            logger.warn("A date of the search for sent emails cannot be read");
            return null;
        }
    }

    /**
     * Converts a list of EmailLog arrays into a list of EmailStatusResult DTOs.
     * This method facilitates easy transfer of data to the UI layer.
     *
     * @param resultList The list of EmailLog arrays containing email log data, demographic name, and provider name.
     * @return List of EmailStatusResult DTOs representing email status information.
     */
    private List<EmailStatusResult> retriveEmailStatusResultList(List<EmailLog> resultList) {
        List<EmailStatusResult> emailStatusResults = new ArrayList<>();
        for (EmailLog result : resultList) {
            EmailConfig emailConfig = result.getEmailConfig();
            Demographic demographic = result.getDemographic();
            Provider provider = result.getProvider();
            EmailStatusResult emailStatusResult = new EmailStatusResult(result.getId(), result.getSubject(), emailConfig.getSenderFirstName(),
                    emailConfig.getSenderLastName(), result.getFromEmail(), demographic.getFirstName(),
                    demographic.getLastName(), String.join(", ", result.getToEmail()), provider.getFirstName(), provider.getLastName(),
                    result.getIsEncrypted(), result.getStatus(), result.getErrorMessage(), result.getTimestamp());
            emailStatusResult.setStillSending(result.isStillSending());
            emailStatusResults.add(emailStatusResult);
        }
        Collections.sort(emailStatusResults);
        return emailStatusResults;
    }
}
