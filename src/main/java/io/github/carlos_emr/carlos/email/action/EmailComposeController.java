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
package io.github.carlos_emr.carlos.email.action;

import java.util.ArrayList;
import java.util.List;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import org.apache.logging.log4j.Logger;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.model.EmailAttachment;
import io.github.carlos_emr.carlos.documentManager.PdfPreviewCapabilityService;
import io.github.carlos_emr.carlos.commn.model.EmailConfig;
import io.github.carlos_emr.carlos.commn.model.EmailLog.TransactionType;
import io.github.carlos_emr.carlos.email.core.EmailAttachmentSettings;
import io.github.carlos_emr.carlos.email.core.EmailAttachmentStaging;
import io.github.carlos_emr.carlos.email.core.EmailComposeStaging;
import io.github.carlos_emr.carlos.email.core.EmailFailureMessage;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.EmailComposeManager;
import io.github.carlos_emr.carlos.util.StringUtils;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PDFGenerationException;

import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

/**
 * Struts2 action for composing and preparing email messages with patient-related attachments.
 *
 * This action handles the preparation of email composition screens for sending electronic forms (eForms),
 * documents, laboratory results, and other patient health information via email. It manages session-based
 * email composition data, prepares attachments with optional PDF encryption, retrieves patient email consent
 * status, and validates recipient information before presenting the compose interface.
 *
 * Key Features:
 * <ul>
 *   <li>Prepares email composition interface for eForms and patient documents</li>
 *   <li>Manages session-based email composition state (survives redirects)</li>
 *   <li>Handles multiple attachment types: eForms, eDocuments, lab results, forms, HRM documents</li>
 *   <li>Generates and manages PDF password encryption for patient privacy</li>
 *   <li>Validates patient email consent status before sending</li>
 *   <li>Retrieves and validates recipient email addresses</li>
 *   <li>Sanitizes attachment filenames for security</li>
 *   <li>Validates the numeric form ID (fid) from the staged draft to prevent injection attacks</li>
 * </ul>
 *
 * Healthcare Context:
 * This action is part of OpenO EMR's secure patient communication system, ensuring that Protected Health
 * Information (PHI) is transmitted with appropriate encryption, consent verification, and audit logging.
 * It supports PIPEDA/HIPAA compliance by enforcing patient consent for email communications and providing
 * password-protected PDF attachments.
 *
 * Session Management:
 * The eForm save stages one immutable draft in the HTTP session under a one-time key and redirects
 * here with that key (#4101). This action takes exactly that draft, once, and transfers it to request
 * attributes for JSP rendering, so two windows that save close together each open their own email.
 * The attachments it prepares are staged the same way, under a new one-time key bound to the draft's
 * patient that the page posts back to the send (#4425), so one window's compose cannot change what
 * another window sends.
 *
 * Security Considerations:
 * <ul>
 *   <li>Validates the staged draft's fid to ensure numeric format (prevents injection)</li>
 *   <li>Uses log-safe sanitization for invalid staged fid values in logs</li>
 *   <li>Proposes a random PDF password, which staff give to the patient outside the email</li>
 *   <li>Sanitizes attachment filenames through EmailComposeManager</li>
 *   <li>Session cleanup prevents information leakage across requests</li>
 * </ul>
 *
 * @see io.github.carlos_emr.carlos.managers.EmailComposeManager
 * @see io.github.carlos_emr.carlos.managers.DemographicManager
 * @see io.github.carlos_emr.carlos.commn.model.EmailAttachment
 * @see io.github.carlos_emr.carlos.commn.model.EmailConfig
 * @see io.github.carlos_emr.carlos.commn.model.EmailLog.TransactionType
 * @since 2026-01-24
 */
@PageController
public class EmailComposeController extends PageSupport {
    private final SecurityInfoManager securityInfoManager;

    HttpServletRequest request = CurrentRequest.getRequest();
    HttpServletResponse response = CurrentRequest.getResponse();

    private static final Logger logger = MiscUtils.getLogger();
    private final DemographicManager demographicManager;
    private final EmailComposeManager emailComposeManager;
    private final PdfPreviewCapabilityService pdfPreviewCapabilityService;

    private static final String[] EMAIL_SESSION_KEYS = {
        "attachEFormItSelf", "fdid", "demographicId",
        "emailPDFPassword", "emailPDFPasswordClue",
        "attachedDocuments", "attachedLabs", "attachedForms",
        "attachedEForms", "attachedHRMDocuments",
        "deleteEFormAfterEmail", "isEmailEncrypted",
        "isEmailAttachmentEncrypted", "isEmailAutoSend",
        "openEFormAfterEmail", "senderEmail", "subjectEmail",
        "bodyEmail", "encryptedMessageEmail",
        "emailPatientChartOption",
        // The session-wide attachment list that versions before #4425 kept.
        "emailAttachmentList"
    };

    /**
     * Result for a request whose key finds no usable draft: missing, unknown, already used, or dropped
     * for a newer save (#4101). The eForm error page needs an eForm to show anything, and there is none
     * here, so this has its own page, worded from the bundle, naming no patient, eForm or key.
     */
    static final String DRAFT_EXPIRED_RESULT = "draftExpired";

    public EmailComposeController(SecurityInfoManager securityInfoManager, DemographicManager demographicManager,
            EmailComposeManager emailComposeManager, PdfPreviewCapabilityService pdfPreviewCapabilityService) {
        this.securityInfoManager = securityInfoManager;
        this.demographicManager = demographicManager;
        this.emailComposeManager = emailComposeManager;
        this.pdfPreviewCapabilityService = pdfPreviewCapabilityService;
    }


    /**
     * Executes the default action for email composition.
     *
     * This method serves as the main entry point for the Struts2 action and delegates to
     * prepareComposeEFormMailer() to handle the email composition preparation logic.
     *
     * @return String the Struts2 result name: "compose" for successful preparation,
     *         {@link #DRAFT_EXPIRED_RESULT} if there is no usable draft for the window's key, or
     *         "eFormError" if PDF generation fails
     * @see #prepareComposeEFormMailer()
     */
    @RequestMapping(path = "/email/emailComposeAction", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(name = "compose", view = "/WEB-INF/jsp/email/emailCompose.jsp")
    @Outcome(name = "eFormError", view = "/WEB-INF/jsp/email/emailComposeError.jsp")
    @Outcome(name = "draftExpired", view = "/WEB-INF/jsp/email/emailComposeDraftExpired.jsp")
    public String execute() {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_email", "w", null)) {
            throw new SecurityException("missing required sec object (_email)");
        }

        return prepareComposeEFormMailer();
    }

    /**
     * Prepares the email composition interface with patient information, attachments, and email settings.
     *
     * This method orchestrates the complete email composition preparation workflow:
     * <ol>
     *   <li>Takes the draft the eForm save staged under the request's one-time key (#4101)</li>
     *   <li>Validates the draft's form ID (fid) for numeric format to prevent injection</li>
     *   <li>Retrieves patient email consent status and validates consent settings</li>
     *   <li>Fetches patient demographic information for recipient name display</li>
     *   <li>Retrieves and validates recipient email addresses (separates valid/invalid)</li>
     *   <li>Loads available sender email account configurations</li>
     *   <li>Proposes a random PDF password if the eForm set none; an email that uses it waits for staff</li>
     *   <li>Prepares all attachment types: eForms, eDocuments, labs, forms, HRM documents</li>
     *   <li>Sanitizes attachment filenames for security</li>
     *   <li>Transfers the draft's values to request attributes for JSP rendering</li>
     *   <li>Stages the prepared attachments under this window's own key for the send (#4425)</li>
     * </ol>
     *
     * Session State Consumed:
     * The eForm save stages an {@link EmailComposeStaging.Draft} (template id, patient, message,
     * options and attachment selections) under a one-time key passed as the {@code draft}
     * parameter. This takes exactly that draft, once, and reads nothing else from the session, so
     * another window's save cannot change it. A missing, unknown, reused or dropped key shows the
     * "draft expired" page ({@link #DRAFT_EXPIRED_RESULT}), never another window's draft. If any later step of
     * preparing the compose fails (the patient, consent, recipient or sender lookups, the PDF
     * password, or the attachments), the draft goes back under its key, so refreshing retries.
     *
     * Request Parameters:
     * <ul>
     *   <li>draft (String) - the one-time key of the draft the eForm save staged</li>
     *   <li>The template id and saved eForm id come from the staged draft, not URL parameters.</li>
     * </ul>
     *
     * Request Attributes Set:
     * <ul>
     *   <li>transactionType (TransactionType) - set to EFORM for transaction logging</li>
     *   <li>emailConsentName (String) - patient consent form name</li>
     *   <li>emailConsentStatus (String) - patient email consent status (Yes/No)</li>
     *   <li>receiverName (String) - formatted patient name for display</li>
     *   <li>receiverEmailList (List) - list of valid recipient email addresses</li>
     *   <li>invalidReceiverEmailList (List) - list of invalid email addresses</li>
     *   <li>senderAccounts (List&lt;EmailConfig&gt;) - available sender account configurations</li>
     *   <li>emailPDFPassword (String) - generated or existing PDF password</li>
     *   <li>emailPDFPasswordClue (String) - password hint for recipient</li>
     *   <li>emailPasswordProposed (Boolean) - whether CARLOS chose the password, so staff must pass it on</li>
     *   <li>demographicId (String) - patient demographic identifier</li>
     *   <li>fdid (String) - form data ID</li>
     *   <li>fid (String) - validated form ID or null if invalid</li>
     *   <li>emailAttachmentList (List&lt;EmailAttachment&gt;) - prepared and sanitized attachments, for display</li>
     *   <li>emailAttachmentKey (String) - the one-time key the send uses to take this window's attachments</li>
     * </ul>
     *
     * Session State Written:
     * The prepared attachments are staged in {@link EmailAttachmentStaging} under a new one-time key,
     * bound to this draft's patient (#4425). Nothing session-wide is overwritten, so composing for
     * another patient in another window cannot change what this window sends.
     *
     * Security Features:
     * <ul>
     *   <li>Validates the staged draft's fid with a regex to ensure numeric format only</li>
     *   <li>Logs warnings for invalid staged fid values using log-safe sanitization</li>
     *   <li>Proposes random PDF passwords, never made from patient details</li>
     *   <li>Sanitizes all attachment filenames to prevent path traversal attacks</li>
     *   <li>Verifies patient email consent before allowing composition</li>
     *   <li>Reads one immutable draft per window, so overlapping saves cannot mix two patients</li>
     * </ul>
     *
     * Error Handling:
     * If PDF generation fails for any attachment (eForm, document, lab, form, HRM), the method
     * returns the "eFormError" result to a dedicated email error page with a descriptive message.
     * It does not forward to the eForm viewer, which would render a blank template under /email/.
     * The restored draft lets the page retry the same compose URL. This prevents incomplete
     * emails from being composed when required attachments cannot be generated. Without a usable
     * draft for the request's key, it returns {@link #DRAFT_EXPIRED_RESULT} with HTTP 410.
     *
     * @return String the Struts2 result name: "compose" for successful preparation,
     *         {@link #DRAFT_EXPIRED_RESULT} if there is no usable draft for the key, or "eFormError" if
     *         PDF generation fails for any attachment
     * @see io.github.carlos_emr.carlos.managers.EmailComposeManager#getEmailConsentStatus(LoggedInInfo, Integer)
     * @see io.github.carlos_emr.carlos.managers.EmailComposeManager#getRecipients(LoggedInInfo, Integer)
     * @see io.github.carlos_emr.carlos.managers.EmailComposeManager#createEmailPDFPassword()
     * @see io.github.carlos_emr.carlos.managers.EmailComposeManager#prepareEFormAttachments(LoggedInInfo, String, String[], Integer)
     * @see io.github.carlos_emr.carlos.managers.EmailComposeManager#sanitizeAttachments(List)
     * @see #cleanupEmailSessionAttributes(HttpServletRequest)
     * @see #emailComposeError(HttpServletRequest, String)
     */
    public String prepareComposeEFormMailer() {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        // Take exactly the draft the eForm save staged for this window (#4101). Everything below
        // reads this one immutable snapshot and never the session again, so another window's save
        // cannot change what this window shows or sends, even while its attachments are rendered.
        HttpSession session = request.getSession();
        String draftKey = request.getParameter(EmailComposeStaging.DRAFT_PARAMETER);
        EmailComposeStaging.Draft draft = EmailComposeStaging.take(session, draftKey);
        if (draft == null) {
            return draftExpired();
        }
        // Fields that versions before #4101 staged one by one; nothing reads them now.
        cleanupEmailSessionAttributes(request);
        // After a failed preparation, the same window gets its draft back under its own key, so a
        // refresh retries.
        Runnable restoreDraft = () -> EmailComposeStaging.restore(session, draftKey, draft);

        EmailAttachmentSettings staged = draft.settings();
        boolean attachEFormItSelf = staged.attachEFormItSelf();
        String fdid = attachEFormItSelf ? staged.fdid() : "";
        String demographicId = staged.demographicNo();
        String fid = draft.fid();
        String emailPDFPassword = staged.emailPDFPassword();
        String emailPDFPasswordClue = staged.emailPDFPasswordClue();
        boolean passwordProposed = emailPDFPassword == null;
        String[] attachedDocuments = staged.attachedDocuments();
        String[] attachedLabs = staged.attachedLabs();
        String[] attachedForms = staged.attachedForms();
        String[] attachedEForms = staged.attachedEForms();
        String[] attachedHRMDocuments = staged.attachedHRMDocuments();

        Integer demographicNo = parseDemographicNo(demographicId);
        if (demographicNo == null) {
            // The eForm save only stages a draft for a patient, so this should not happen; staff see
            // the expired page, and the log says why (no ids: the value itself is not trusted).
            logger.warn("eForm email draft had no usable patient number; showing the draft-expired page");
            return draftExpired();
        }

        // Validate the draft's fid is numeric if provided
        if (fid != null && !fid.matches("\\d+")) {
            logger.warn("Invalid (non-numeric) draft fid received; ignoring it");
            fid = null;
        }

        // Every lookup from here on runs after take() has consumed the draft, so all of them sit
        // inside the restoring try: a transient failure (a database error, for one) must leave the
        // window retryable rather than reporting it as expired on refresh.
        String[] emailConsent;
        String receiverName;
        List<?>[] receiverEmailList;
        List<EmailConfig> senderAccounts;
        List<EmailAttachment> emailAttachmentList = new ArrayList<>();
        try {
            emailConsent = emailComposeManager.getEmailConsentStatus(loggedInInfo, demographicNo);

            receiverName = demographicManager.getDemographicFormattedName(loggedInInfo, demographicNo);
            receiverEmailList = emailComposeManager.getRecipients(loggedInInfo, demographicNo);

            senderAccounts = emailComposeManager.getAllSenderAccounts();

            if (passwordProposed) {
                emailPDFPassword = emailComposeManager.createEmailPDFPassword();
                emailPDFPasswordClue = LocaleUtils.getMessage(LocaleUtils.resolveBundleLocale(request),
                        "email.compose.text.passwordClue");
            }

            // Email attachments must belong to the email's patient: each prepare call refuses a record
            // of another patient the way it refuses one it cannot find.
            emailAttachmentList.addAll(emailComposeManager.prepareEFormAttachments(loggedInInfo, fdid, attachedEForms, demographicNo));
            emailAttachmentList.addAll(emailComposeManager.prepareEDocAttachments(loggedInInfo, attachedDocuments, demographicNo));
            emailAttachmentList.addAll(emailComposeManager.prepareLabAttachments(loggedInInfo, attachedLabs, demographicNo));
            emailAttachmentList.addAll(emailComposeManager.prepareHRMAttachments(loggedInInfo, attachedHRMDocuments, demographicNo));
            emailAttachmentList.addAll(emailComposeManager.prepareFormAttachments(request, response, attachedForms, demographicNo));
            emailComposeManager.sanitizeAttachments(emailAttachmentList);
            for (EmailAttachment attachment : emailAttachmentList) {
                attachment.setPreviewToken(pdfPreviewCapabilityService.issue(
                        request, loggedInInfo, java.nio.file.Path.of(attachment.getFilePath())));
            }
        } catch (SecurityException e) {
            // A missing privilege is a refusal, not a preparation failure: it goes to the access-denied
            // page rather than the generic "try again" message. The draft still goes back, like any
            // failure after take(). The attachment types already prepared are deleted: a retry
            // renders them again.
            emailComposeManager.discardPreparedAttachments(emailAttachmentList);
            restoreDraft.run();
            throw e;
        } catch (PDFGenerationException | RuntimeException e) {
            // The exception's text can name a file or repeat document content, so neither the log nor
            // the page gets it: the log has its class and a reference, the page a fixed message with
            // the same reference for staff to quote.
            String reference = EmailFailureMessage.newReference();
            // exceptionTrace gives the types and code locations, never a message.
            logger.error("Unable to prepare the eForm email; causeType={}, reference={}{}",
                    e.getClass().getName(), reference, LogSafe.exceptionTrace(e));
            // A later attachment type was refused (another patient's record) or failed after the
            // earlier ones were rendered: delete those, as a retry renders them again.
            emailComposeManager.discardPreparedAttachments(emailAttachmentList);
            restoreDraft.run();
            return emailComposeError(request, EmailFailureMessage.format(LocaleUtils.resolveBundleLocale(request),
                    EmailFailureMessage.EFORM_ATTACHMENTS_KEY, reference));
        }

        // Set request attributes for JSP (from the draft and computed values)
        request.setAttribute("transactionType", TransactionType.EFORM);
        request.setAttribute("emailConsentName", emailConsent[0]);
        request.setAttribute("emailConsentStatus", emailConsent[1]);
        request.setAttribute("receiverName", receiverName);
        request.setAttribute("receiverEmailList", receiverEmailList[0]);
        request.setAttribute("invalidReceiverEmailList", receiverEmailList[1]);
        request.setAttribute("senderAccounts", senderAccounts);
        request.setAttribute("emailPDFPassword", emailPDFPassword);
        request.setAttribute("emailPDFPasswordClue", emailPDFPasswordClue);
        request.setAttribute("emailPasswordProposed", passwordProposed);
        request.setAttribute("senderEmail", staged.senderEmail());
        request.setAttribute("subjectEmail", staged.subjectEmail());
        request.setAttribute("bodyEmail", staged.bodyEmail());
        request.setAttribute("encryptedMessageEmail", staged.encryptedMessageEmail());
        request.setAttribute("emailPatientChartOption", staged.emailPatientChartOption());
        request.setAttribute("demographicId", demographicId);
        request.setAttribute("fdid", staged.fdid());
        request.setAttribute("fid", fid);
        request.setAttribute("openEFormAfterEmail", staged.openAfterEmail());
        request.setAttribute("deleteEFormAfterEmail", staged.deleteEFormAfterEmail());
        request.setAttribute("isEmailEncrypted", staged.isEmailEncrypted());
        request.setAttribute("isEmailAttachmentEncrypted", staged.isEmailAttachmentEncrypted());
        // Sent by itself, the email would reach the patient before anyone has seen the password to pass on.
        // As in EmailManager, only a protected message or encrypted attachments use the password.
        boolean usesPassword = staged.isEmailEncrypted()
                && (!StringUtils.isNullOrEmpty(staged.encryptedMessageEmail())
                        || (staged.isEmailAttachmentEncrypted() && !emailAttachmentList.isEmpty()));
        request.setAttribute("isEmailAutoSend",
                staged.isEmailAutoSend() && !(passwordProposed && usesPassword));
        // Stage this window's attachments under its own key, bound to this patient (#4425). The send
        // takes exactly this entry, so another window's compose or resend cannot change what this
        // window sends.
        EmailAttachmentStaging.Staged stagedAttachments;
        try {
            Integer savedForm = parseDemographicNo(staged.fdid());
            stagedAttachments = EmailAttachmentStaging.stage(session, demographicNo, emailAttachmentList,
                    savedForm, staged.deleteEFormAfterEmail());
        } catch (RuntimeException e) {
            // Nothing was staged (for example, the session ended meanwhile), so no window can send
            // these files. Discard them and let a live compose window retry from its original draft.
            emailComposeManager.discardPreparedAttachments(emailAttachmentList);
            restoreDraft.run();
            throw e;
        }
        request.setAttribute("emailAttachmentList", stagedAttachments.prepared().attachments());
        request.setAttribute(EmailAttachmentStaging.KEY_ATTRIBUTE, stagedAttachments.key());

        return "compose";
    }

    /** @return the patient number, or null when the draft has none that parses */
    private static Integer parseDemographicNo(String demographicId) {
        if (demographicId == null) {
            return null;
        }
        try {
            return Integer.valueOf(demographicId);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /**
     * Removes the compose fields that versions before #4101 staged as separate session attributes.
     * Nothing writes them any more, so clearing them cannot affect another window's keyed draft.
     *
     * @param request the HTTP servlet request containing the session to clean up
     * @since 2025-01-18
     */
    protected static void cleanupEmailSessionAttributes(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        if (session == null) {
            return;
        }

        for (String key : EMAIL_SESSION_KEYS) {
            session.removeAttribute(key);
        }
    }

    /**
     * Shows the "draft expired" page: this window's one-time draft is gone, so 410 Gone. The page
     * tells staff to close the window and email the eForm again.
     *
     * @return {@link #DRAFT_EXPIRED_RESULT}
     */
    private String draftExpired() {
        response.setStatus(HttpServletResponse.SC_GONE);
        return DRAFT_EXPIRED_RESULT;
    }

    /**
     * Handles email composition errors by setting error message and returning error result.
     *
     * This method is called when email composition preparation fails, typically due to PDF generation
     * errors for attachments. It sets the error message as a request attribute for display on the
     * error page.
     *
     * Common Error Scenarios:
     * <ul>
     *   <li>PDF generation failure for eForms, documents, or forms</li>
     *   <li>Missing or inaccessible attachment files</li>
     *   <li>File I/O errors during attachment preparation</li>
     *   <li>Encryption errors for PDF password protection</li>
     * </ul>
     *
     * @param request HttpServletRequest the HTTP servlet request to store the error message
     * @param errorMessage String the error message to display to the user: fixed or bundle text,
     *                     never an exception's own message
     * @return String the Struts2 result name "eFormError" which maps to the error display page
     * @see io.github.carlos_emr.carlos.utility.PDFGenerationException
     */
    private String emailComposeError(HttpServletRequest request, String errorMessage) {
        request.setAttribute("errorMessage", errorMessage);
        return "eFormError";
    }
}
