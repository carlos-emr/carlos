package io.github.carlos_emr.carlos.email.admin;

import java.io.UncheckedIOException;
import java.io.IOException;
import io.github.carlos_emr.carlos.managers.*;
import org.apache.struts2.ActionSupport;
import org.apache.logging.log4j.Logger;
import org.apache.struts2.ServletActionContext;
import io.github.carlos_emr.carlos.commn.model.EmailAttachment;
import io.github.carlos_emr.carlos.commn.model.EmailConfig;
import io.github.carlos_emr.carlos.commn.model.EmailLog;
import io.github.carlos_emr.carlos.commn.model.EmailLog.EmailStatus;
import io.github.carlos_emr.carlos.commn.model.EmailLog.TransactionType;
import io.github.carlos_emr.carlos.commn.model.enumerator.DocumentType;
import io.github.carlos_emr.carlos.documentManager.DocumentAttachmentManager;
import io.github.carlos_emr.carlos.documentManager.PdfPreviewCapabilityService;
import io.github.carlos_emr.carlos.email.action.EmailCompose2Action;
import io.github.carlos_emr.carlos.email.core.EmailComposeSubmissionStateService;
import io.github.carlos_emr.carlos.email.core.EmailComposeSubmissionStateService.EmailComposeSubmissionContext;
import io.github.carlos_emr.carlos.email.core.EmailComposeWorkingDirectory;
import io.github.carlos_emr.carlos.email.core.EmailPdfPasswordService;
import io.github.carlos_emr.carlos.email.core.EmailData;
import io.github.carlos_emr.carlos.email.core.EmailFailureMessage;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.email.core.EmailStatusResult;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PDFGenerationException;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import io.github.carlos_emr.carlos.form.JSONUtil;
import io.github.carlos_emr.carlos.util.StringUtils;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.MissingResourceException;
import java.util.ResourceBundle;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

/**
 * Struts2 action for managing and administering emails in the OpenO EMR system.
 *
 * This action handles the email management interface in the Admin section, providing
 * functionality for viewing, searching, filtering, and resending previously sent patient
 * emails. It supports comprehensive email log management including status tracking,
 * sender filtering, date range queries, and patient-specific email history.
 *
 * <p>Key healthcare functionalities:</p>
 * <ul>
 *   <li>Email log retrieval with multi-criteria filtering (status, sender, date range, patient)</li>
 *   <li>Email resend capability with full attachment and encryption reconstruction</li>
 *   <li>Support for various document types (eForms, eDocs, Labs, HRM reports, clinical forms)</li>
 *   <li>Email status management and resolution tracking</li>
 *   <li>Patient consent verification and email validation</li>
 * </ul>
 *
 * <p>This is a method-based Struts2 action following the 2Action pattern, routing
 * requests via the "method" parameter to different handler methods. The main entry
 * point {@link #execute()} delegates to specialized methods based on the requested operation.</p>
 *
 * <p>Security: All operations respect the _email security privilege and maintain
 * audit trails through the LoggedInInfo context.</p>
 *
 * @see EmailManager
 * @see EmailComposeManager
 * @see EmailLog
 * @see EmailAttachment
 * @see DocumentAttachmentManager
 * @since 2026-01-24
 */
public class ManageEmails2Action extends ActionSupport {
    HttpServletRequest request = ServletActionContext.getRequest();
    HttpServletResponse response = ServletActionContext.getResponse();
    private static final Logger logger = MiscUtils.getLogger();
    private static final String ERROR_MESSAGE_ATTRIBUTE = "errorMessage";
    private static final String EMAIL_SECURITY_OBJECT = "_email";
    private static final String EMAIL_RESEND_MISSING_PATIENT_ERROR = "This email cannot be copied because it is not associated with a patient. Please generate a new email instead.";

    private final DemographicManager demographicManager = SpringUtils.getBean(DemographicManager.class);
    private final EmailComposeManager emailComposeManager = SpringUtils.getBean(EmailComposeManager.class);
    private final EmailManager emailManager = SpringUtils.getBean(EmailManager.class);
    private final DocumentAttachmentManager documentAttachmentManager = SpringUtils.getBean(DocumentAttachmentManager.class);
    private static final String EMAIL_ERROR_MESSAGE = "emailErrorMessage";
    private static final String IS_EMAIL_ERROR = "isEmailError";
    private static final String COMPOSE_RESULT = "compose";
    private final FormsManager formsManager = SpringUtils.getBean(FormsManager.class);
    private final SecurityInfoManager securityInfoManager = SpringUtils.getBean(SecurityInfoManager.class);
    private final transient EmailPdfPasswordService emailPdfPasswordService = SpringUtils.getBean(EmailPdfPasswordService.class);
    private final transient EmailComposeSubmissionStateService emailComposeSubmissionStateService =
            SpringUtils.getBean(EmailComposeSubmissionStateService.class);
    private final PdfPreviewCapabilityService pdfPreviewCapabilityService =
            SpringUtils.getBean(PdfPreviewCapabilityService.class);

    /**
     * Main entry point for the ManageEmails2Action, routing requests to appropriate handler methods.
     *
     * This method examines the "method" parameter from the HTTP request and delegates to
     * the corresponding method handler. Supported methods include "fetchEmails" for retrieving
     * email logs based on search criteria, "resendEmail" for preparing a previously sent email
     * for resending, and "setResolved" for resolving failed or unconfirmed sends.
     *
     * If no method parameter is provided or the method is not recognized, defaults to displaying
     * the email management interface via {@link #showEmailManager()}.
     *
     * @return String Struts2 result name ("show", "emailstatus", "compose", or null for errors)
     * @see #fetchEmails()
     * @see #resendEmail()
     * @see #showEmailManager()
     */
    public String execute() {
        // Chart email links use this same action to prepare a copy. Authorize before loading
        // patient content; administrative search and recovery retain the additional admin gate.
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        String mtd = request.getParameter("method");
        if ("resendEmail".equals(mtd)) {
            return resendEmail();
        }
        if (!hasManageEmailsReadAccess(loggedInInfo)) {
            throw new SecurityException(
                    "missing required sec object (_email and (_admin or _admin.email))");
        }

        if ("fetchEmails".equals(mtd)) {
            return fetchEmails();

        } else if ("setResolved".equals(mtd)) {
            if (!"POST".equals(request.getMethod())) {
                response.setHeader("Allow", "POST");
                response.setStatus(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
                return null;
            }
            setResolved();
            return null;
        }

        return showEmailManager();
    }

    private boolean hasManageEmailsReadAccess(LoggedInInfo loggedInInfo) {
        boolean canReadEmail = securityInfoManager.hasPrivilege(
                loggedInInfo, EMAIL_SECURITY_OBJECT, SecurityInfoManager.READ, null);
        if (!canReadEmail) {
            return false;
        }
        return securityInfoManager.hasPrivilege(
                loggedInInfo, "_admin", SecurityInfoManager.READ, null)
                || securityInfoManager.hasPrivilege(
                        loggedInInfo, "_admin.email", SecurityInfoManager.READ, null);
    }

    /**
     * Displays the email management interface with available email statuses and sender accounts.
     *
     * This method prepares the initial view for the email management page by populating
     * request attributes with all possible email statuses (PENDING, SUCCESS, FAILED, RESOLVED)
     * and the list of configured sender email accounts. This data is used to populate
     * the filter dropdowns on the email management interface.
     *
     * The email management interface allows administrators to search and filter sent emails
     * by various criteria including status, sender, date range, and patient.
     *
     * @return String Struts2 result name "show" to display the email management page
     * @see EmailStatus
     * @see EmailConfig
     */
    public String showEmailManager() {
        request.setAttribute("emailStatusList", EmailStatus.values());
        // The Type filter's one choice (#5887): its value is the name fetchEmails compares against.
        request.setAttribute("emailReminderType", TransactionType.APPOINTMENT_REMINDER);
        request.setAttribute("senderAccountList", emailComposeManager.getAllSenderAccounts());
        return "show";
    }

    /**
     * Retrieves and filters email logs based on specified search criteria.
     *
     * This method is invoked from the 'Admin > Emails > Manage Emails' page when the user
     * clicks the 'Fetch Emails' button. It supports multi-criteria filtering including
     * email status, sender email address, date range (begin/end), and specific patient
     * demographic number.
     *
     * Special handling for default values: The value '-1' in dropdown fields (emailStatus
     * and senderEmailAddress) represents 'All' and is converted to null to retrieve all
     * records without that filter applied. Empty or "null" string values for demographic_no
     * are also normalized to null.
     *
     * The method delegates to {@link EmailManager#getEmailStatusByDateDemographicSenderStatus}
     * to retrieve matching email records and populates the request with the results for
     * display on the email status results page.
     *
     * @return String Struts2 result name "emailstatus" to display filtered email results
     * @see EmailManager#getEmailStatusByDateDemographicSenderStatus
     * @see EmailStatusResult
     */
    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    public String fetchEmails() {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        request.setAttribute("canResolveEmails", securityInfoManager.hasPrivilege(
                loggedInInfo, EMAIL_SECURITY_OBJECT, SecurityInfoManager.WRITE, null));
        String emailStatus = request.getParameter("emailStatus");
        String senderEmailAddress = request.getParameter("senderEmailAddress");
        String dateBeginStr = request.getParameter("dateBegin");
        String dateEndStr = request.getParameter("dateEnd");
        String demographic_no = request.getParameter("demographic_no");

        if (emailStatus != null && emailStatus.equals("-1")) {
            emailStatus = null;
        }
        if (senderEmailAddress != null && senderEmailAddress.equals("-1")) {
            senderEmailAddress = null;
        }
        if (demographic_no != null && ("null".equalsIgnoreCase(demographic_no) || "".equals(demographic_no))) {
            demographic_no = null;
        }

        try {
            // The Type filter (#5887) offers appointment reminders only; any other value means every type.
            EmailLog.TransactionType emailType = EmailLog.TransactionType.APPOINTMENT_REMINDER.name()
                    .equals(request.getParameter("emailType")) ? EmailLog.TransactionType.APPOINTMENT_REMINDER : null;
            List<EmailStatusResult> emailStatusResults = emailType == null
                    ? emailManager.getEmailStatusByDateDemographicSenderStatus(loggedInInfo, dateBeginStr, dateEndStr, demographic_no, senderEmailAddress, emailStatus)
                    : emailManager.getEmailStatusByDateDemographicSenderStatus(loggedInInfo, dateBeginStr, dateEndStr, demographic_no, senderEmailAddress, emailStatus, emailType);
            request.setAttribute("emailStatusResults", emailStatusResults);
        } catch (IllegalArgumentException e) {
            logger.warn("Invalid email search filters", e);
            request.setAttribute("emailValidationError", e.getMessage());
            request.setAttribute("emailStatusResults", List.of());
        }

        return "emailstatus";
    }

    /**
     * Marks a specific email log entry as resolved.
     *
     * This method updates the status of an email log to RESOLVED, typically used when
     * an administrator has addressed a failed or unconfirmed email. The method validates
     * the provided log ID to ensure it is a valid integer before processing.
     *
     * If the log ID is invalid (not an integer), the method returns a JSON error response
     * to the client and does not modify any data. Upon successful validation, the email
     * status is updated via {@link EmailManager#resolveEmailStatus}.
     *
     * @see EmailManager#resolveEmailStatus
     * @see EmailStatus#RESOLVED
     */
    public void setResolved() {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (!securityInfoManager.hasPrivilege(
                loggedInInfo, EMAIL_SECURITY_OBJECT, SecurityInfoManager.WRITE, null)) {
            writeResolveError(HttpServletResponse.SC_FORBIDDEN,
                    "admin.manageEmails.resolveForbidden");
            return;
        }
        String emailLogId = request.getParameter("logId");
        if (!StringUtils.isInteger(emailLogId)) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            JSONUtil.jsonResponse(response, ERROR_MESSAGE_ATTRIBUTE, "Invalid email log id");
            return;
        }
        EmailManager.EmailResolutionResult result = emailManager.resolveEmailStatus(
                loggedInInfo, Integer.parseInt(emailLogId));
        if (EmailManager.EmailResolutionResult.RESOLVED.equals(result)) {
            response.setStatus(HttpServletResponse.SC_NO_CONTENT);
        } else if (EmailManager.EmailResolutionResult.NOT_FOUND.equals(result)) {
            writeResolveError(HttpServletResponse.SC_NOT_FOUND,
                    "admin.manageEmails.resolveNotFound");
        } else if (EmailManager.EmailResolutionResult.PENDING_TOO_RECENT.equals(result)) {
            writeResolveError(HttpServletResponse.SC_CONFLICT,
                    "admin.manageEmails.pendingTooRecent");
        } else if (EmailManager.EmailResolutionResult.NOT_RESOLVABLE.equals(result)) {
            writeResolveError(HttpServletResponse.SC_CONFLICT,
                    "admin.manageEmails.resolveInvalidState");
        } else {
            writeResolveError(HttpServletResponse.SC_CONFLICT,
                    "admin.manageEmails.resolveConflict");
        }
    }

    private void writeResolveError(int status, String messageKey) {
        response.setStatus(status);
        JSONUtil.jsonResponse(response, ERROR_MESSAGE_ATTRIBUTE, getLocalizedMessage(messageKey));
    }

    private String getLocalizedMessage(String messageKey) {
        try {
            return ResourceBundle.getBundle("oscarResources", request.getLocale()).getString(messageKey);
        } catch (MissingResourceException e) {
            logger.warn("Missing localized email-management message {}; using English", messageKey);
            return ResourceBundle.getBundle("oscarResources", Locale.ENGLISH).getString(messageKey);
        }
    }

    /**
     * Prepares a previously sent email for resending by reconstructing its full state.
     *
     * This method is invoked from the 'Admin > Emails > Manage Emails' section when a user
     * clicks the 'Resend' button on a specific email log entry. It retrieves the original
     * email details and reconstructs all associated data including attachments, encryption
     * settings, patient information, and sender configuration.
     *
     * The method performs the following operations:
     * <ul>
     *   <li>Validates the email log ID parameter</li>
     *   <li>Retrieves the original email log via {@link EmailComposeManager#prepareEmailForResend}</li>
     *   <li>Refreshes all email attachments by re-rendering PDF documents</li>
     *   <li>Retrieves patient consent status and email addresses</li>
     *   <li>Populates request attributes for the email compose page</li>
     *   <li>Binds the attachments to this window's own one-time compose submission token, together
     *       with the logged email's patient as trusted context, for the send (#4425)</li>
     * </ul>
     *
     * If PDF regeneration fails for any attachment, an error message is set and the user
     * is advised to create a new email instead of resending. The method returns null in
     * case of validation errors (invalid log ID).
     *
     * An email whose delivery another workflow owns is never composed here: an unresolved
     * portal password email goes to {@code /email/portalDelivery}, and a patient portal
     * invitation to the patient's {@code /demographic/portalManage} page.
     *
     * Email data including the footer, encryption settings, chart display options, and additional
     * parameters are preserved from the original email for potential modification before
     * resending. A new PDF passphrase and delivery instruction are generated for each
     * resend instead of reusing the original email's password values.
     *
     * @return String Struts2 result name "compose" to display the email composition page, or null if validation fails
     * @see EmailComposeManager#prepareEmailForResend
     * @see #refreshEmailAttachments
     * @see EmailLog
     * @see TransactionType#DIRECT
     */
    // FindSecBugs UNVALIDATED_REDIRECT: the target is this application's context path, a fixed
    // route and a parsed integer id; no request text reaches the URL.
    @SuppressFBWarnings(value = "UNVALIDATED_REDIRECT", justification = "Fixed internal route with an integer id")
    public String resendEmail() {
        if (!"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST");
            response.setStatus(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        // This endpoint is also used by the patient-chart email-note viewer, not only by the
        // administration screen. Require the same email-read privilege enforced by
        // EmailComposeManager without incorrectly restricting chart users to the admin role.
        if (!securityInfoManager.hasPrivilege(loggedInInfo, EMAIL_SECURITY_OBJECT, SecurityInfoManager.READ, null)) {
            throw new SecurityException("missing required sec object (_email)");
        }

        String emailLogId = request.getParameter("logId");
        if (!StringUtils.isInteger(emailLogId)) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            JSONUtil.jsonResponse(response, ERROR_MESSAGE_ATTRIBUTE, "Invalid email log id");
            return null;
        }

        /*
         * The purpose of the EmailComposeManager is to help prepare all necessary data to display on the emailCompose.jsp page.
         */
        EmailLog emailLog;
        try {
            emailLog = emailComposeManager.prepareEmailForResend(loggedInInfo, Integer.parseInt(emailLogId));
        } catch (EmailComposeManager.PortalInviteEmailException portalInvite) {
            // An invitation is never reopened: its code must not reach this window. The patient's portal
            // page, which checks its own privileges, resolves the delivery and resends with a new code.
            try {
                response.sendRedirect(request.getContextPath() + "/demographic/portalManage?demographicNo="
                        + portalInvite.demographicNo());
            } catch (IOException redirectFailure) {
                throw new UncheckedIOException(redirectFailure);
            }
            return NONE;
        } catch (EmailComposeManager.DeviceCodeEmailException deviceCode) {
            // The device asks for a new code itself; nothing here can send this one again.
            JSONUtil.errorResponse(response, ERROR_MESSAGE_ATTRIBUTE,
                    "A myCarlos device code email is not sent again from here; the device asks for a new code.");
            return null;
        }
        // Recovery has one owner, which also handles its authorization and portal errors, and
        // shows its own "still sending" state for a fresh email.
        if (emailLog != null && emailLog.isPortalDeliveryUnresolved()) {
            try {
                response.sendRedirect(request.getContextPath() + "/email/portalDelivery?emailLogId=" + emailLog.getId());
            } catch (IOException redirectFailure) {
                throw new UncheckedIOException(redirectFailure);
            }
            return NONE;
        }

        if (emailLog != null && EmailStatus.UNCONFIRMED.equals(emailLog.getStatus())) {
            response.setStatus(HttpServletResponse.SC_CONFLICT);
            JSONUtil.jsonResponse(response, ERROR_MESSAGE_ATTRIBUTE,
                    getLocalizedMessage("admin.manageEmails.deliveryUnconfirmed"));
            return NONE;
        }

        // A fresh PENDING record may still be in the synchronous transport call. Waiting before
        // exposing recovery avoids opening a duplicate while the first request is still active.
        if (emailLog != null && EmailStatus.PENDING.equals(emailLog.getStatus())
                && !emailManager.isManuallyResolvable(emailLog)) {
            return showEmailComposeError(getLocalizedMessage("admin.manageEmails.pendingTooRecent"));
        }

        if (emailLog == null || emailLog.getDemographic() == null || emailLog.getDemographic().getDemographicNo() == null) {
            return showEmailComposeError(EMAIL_RESEND_MISSING_PATIENT_ERROR);
        }

        // A stale PENDING record has no conclusive outcome. Warn, but let the administrator decide
        // after checking what the patient received; otherwise a genuinely interrupted send would
        // be stranded permanently.
        if (EmailStatus.PENDING.equals(emailLog.getStatus())) {
            request.setAttribute("isPendingEmailResend", true);
        }

        EmailComposeWorkingDirectory workingDirectory;
        try {
            workingDirectory = emailComposeSubmissionStateService.createWorkingDirectory();
        } catch (IllegalStateException e) {
            logger.warn("Unable to create resend email compose working directory");
            EmailCompose2Action.cleanupEmailSessionAttributes(request);
            request.setAttribute(EMAIL_ERROR_MESSAGE, EmailCompose2Action.EMAIL_COMPOSE_STATE_UNAVAILABLE_MESSAGE);
            request.setAttribute(IS_EMAIL_ERROR, true);
            return COMPOSE_RESULT;
        }

        List<EmailAttachment> emailAttachmentList = new ArrayList<>();
        try {
            emailAttachmentList = refreshEmailAttachments(request, response, emailLog, workingDirectory);
        } catch (SecurityException e) {
            workingDirectory.close();
            throw e;
        } catch (PDFGenerationException | RuntimeException e) {
            workingDirectory.close();
            String reference = EmailFailureMessage.newReference();
            logger.error("Unable to prepare attachments to resend an email; causeType={}, reference={}{}",
                    e.getClass().getName(), reference, LogSafe.exceptionTrace(e));
            EmailCompose2Action.cleanupEmailSessionAttributes(request);
            request.setAttribute(EMAIL_ERROR_MESSAGE, EmailFailureMessage.format(LocaleUtils.resolveBundleLocale(request),
                    EmailFailureMessage.RESEND_ATTACHMENTS_KEY, reference));
            request.setAttribute(IS_EMAIL_ERROR, true);
            return COMPOSE_RESULT;
        }

        int demographicNo;
        String[] emailConsent;
        String receiverName;
        List<?>[] receiverEmailList;
        List<EmailConfig> senderAccounts;
        try {
            demographicNo = emailLog.getDemographic().getDemographicNo();
            emailConsent = emailComposeManager.getEmailConsentStatus(loggedInInfo, demographicNo);
            receiverName = demographicManager.getDemographicFormattedName(loggedInInfo, demographicNo);
            receiverEmailList = emailComposeManager.getRecipients(loggedInInfo, demographicNo);
            senderAccounts = emailComposeManager.getAllSenderAccounts();
        } catch (RuntimeException e) {
            return resendComposeUnavailable(workingDirectory);
        }
        EmailComposeSubmissionStateService.EmailPdfPasswordSubmissionState emailPdfPasswordSubmissionState;
        io.github.carlos_emr.carlos.email.core.ClinicEmailFooterSnapshot clinic;
        try {
            clinic = SpringUtils.getBean(io.github.carlos_emr.carlos.email.core.ClinicEmailFooterService.class).snapshot();
            emailPdfPasswordSubmissionState = emailComposeSubmissionStateService.preparePdfPasswordSubmissionState(
                    request,
                    emailPdfPasswordService,
                    emailAttachmentList,
                    EmailComposeSubmissionContext.direct(String.valueOf(demographicNo)).withClinicFooter(clinic),
                    workingDirectory);
        } catch (RuntimeException e) {
            return resendComposeUnavailable(workingDirectory);
        }

        request.setAttribute("demographicId", demographicNo);
        request.setAttribute("transactionType", TransactionType.DIRECT);
        request.setAttribute("emailConsentName", emailConsent[0]);
        request.setAttribute("emailConsentStatus", emailConsent[1]);
        request.setAttribute("emailConsentMessageKey", emailConsent[2]);
        request.setAttribute("receiverName", receiverName);
        request.setAttribute("receiverEmailList", receiverEmailList[0]);
        request.setAttribute("invalidReceiverEmailList", receiverEmailList[1]);
        request.setAttribute("senderAccounts", senderAccounts);
        request.setAttribute("senderConfigId", emailLog.getEmailConfig() != null ? emailLog.getEmailConfig().getId() : null);
        request.setAttribute("senderEmail", emailLog.getFromEmail());
        request.setAttribute("subjectEmail", emailLog.getSubject());
        // Map the stored two-field log back into the single "Message" field (issue #3118). For an
        // encrypted log, prefer encryptedMessage because the body may be the unified workflow's
        // fixed notice; for an unencrypted log, use the body. This precedence is intentionally
        // fail-safe when historical records happen to contain both legacy channels.
        boolean isEmailEncrypted = EmailData.resolveMergedMessageEncryption(
                emailLog.getIsEncrypted(), emailLog.getBody(), emailLog.getEncryptedMessage());
        request.setAttribute("message", EmailData.mergeMessage(
                isEmailEncrypted, emailLog.getBody(), emailLog.getEncryptedMessage()));
        // A resend is a new email. Its historical combined footer remains audit-only;
        // the new optional personal text is the current user's default; the clinic preview is current.
        String personalDefault = SpringUtils.getBean(io.github.carlos_emr.carlos.email.core.EmailFooterService.class)
                .ownFooter(loggedInInfo.getLoggedInProviderNo());
        request.setAttribute("footerEmail", personalDefault);
        request.setAttribute("personalFooterRevision",
                io.github.carlos_emr.carlos.email.core.EmailFooterService.revisionOf(
                        loggedInInfo.getLoggedInProviderNo(), personalDefault));
        io.github.carlos_emr.carlos.email.core.ClinicEmailFooterService.expose(request, clinic);
        request.setAttribute("emailPDFPassword", emailPdfPasswordSubmissionState.emailPDFPassword());
        request.setAttribute("emailPDFPasswordClue", emailPdfPasswordSubmissionState.emailPDFPasswordClue());
        request.setAttribute("emailAttachmentList", emailAttachmentList);
        request.setAttribute("isEmailEncrypted", isEmailEncrypted);
        request.setAttribute("isEmailAttachmentEncrypted", emailLog.getIsAttachmentEncrypted());
        request.setAttribute("emailPatientChartOption", emailLog.getChartDisplayOption().getValue());
        request.setAttribute("emailAdditionalParams", emailLog.getAdditionalParams());
        EmailCompose2Action.cleanupEmailSessionAttributes(request);
        request.setAttribute(
                EmailComposeSubmissionStateService.EMAIL_PDF_PASSWORD_TOKEN_PARAM,
                emailPdfPasswordSubmissionState.emailPDFPasswordToken());
        return COMPOSE_RESULT;
    }

    private String showEmailComposeError(String errorMessage) {
        request.setAttribute(EMAIL_ERROR_MESSAGE, errorMessage);
        request.setAttribute(IS_EMAIL_ERROR, true);
        return COMPOSE_RESULT;
    }

    private String resendComposeUnavailable(EmailComposeWorkingDirectory workingDirectory) {
        workingDirectory.close();
        logger.warn("Unable to prepare resend email compose state");
        EmailCompose2Action.cleanupEmailSessionAttributes(request);
        request.setAttribute(EMAIL_ERROR_MESSAGE, EmailCompose2Action.EMAIL_COMPOSE_STATE_UNAVAILABLE_MESSAGE);
        request.setAttribute(IS_EMAIL_ERROR, true);
        return COMPOSE_RESULT;
    }

    /**
     * Refreshes email attachments by re-rendering documents to PDF format.
     *
     * This private helper method processes all attachments associated with an email log,
     * regenerating PDF versions of various document types. It is used when resending emails
     * to ensure that all attachments are current and accessible.
     *
     * The method handles the following document types:
     * <ul>
     *   <li>EFORM - Electronic forms rendered to PDF</li>
     *   <li>DOC - Electronic documents rendered to PDF</li>
     *   <li>LAB - Laboratory results rendered to PDF</li>
     *   <li>HRM - Hospital Report Manager reports rendered to PDF</li>
     *   <li>FORM - Clinical forms rendered to PDF</li>
     * </ul>
     *
     * For each attachment, the method:
     * <ol>
     *   <li>Renders the document to PDF using the appropriate manager</li>
     *   <li>Updates the attachment's file path to the newly generated PDF</li>
     *   <li>Calculates and updates the file size</li>
     * </ol>
     *
     * Security: Verifies the user has READ privilege for _email before processing.
     *
     * @param request HttpServletRequest containing the user session with LoggedInInfo
     * @param response HttpServletResponse for potential error handling
     * @param emailLog EmailLog containing the list of attachments to refresh
     * @return List<EmailAttachment> the updated list of email attachments with refreshed PDF paths and sizes
     * @throws PDFGenerationException if any document cannot be rendered to PDF
     * @throws SecurityException if the user lacks required _email security privilege
     * @see DocumentAttachmentManager#renderDocument
     * @see FormsManager#renderForm
     * @see DocumentType
     */
    private List<EmailAttachment> refreshEmailAttachments(
            HttpServletRequest request,
            HttpServletResponse response,
            EmailLog emailLog,
            EmailComposeWorkingDirectory workingDirectory
    ) throws PDFGenerationException {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        // Kept as defence in depth behind the execute() gate: this method renders patient
        // documents to PDF, and is private but reachable from any future caller in this class.
        // SecurityException rather than RuntimeException to match the project standard and the
        // gate above -- it is a RuntimeException subtype, so existing handlers are unaffected.
        if (!securityInfoManager.hasPrivilege(loggedInInfo, EMAIL_SECURITY_OBJECT, SecurityInfoManager.READ, null)) {
            throw new SecurityException("missing required sec object (_email)");
        }

        List<EmailAttachment> emailAttachmentList = emailLog.getEmailAttachments();
        for (EmailAttachment emailAttachment : emailAttachmentList) {
            switch (emailAttachment.getDocumentType()) {
                case EFORM:
                    Path eFormPDFPath = documentAttachmentManager.renderDocument(loggedInInfo, DocumentType.EFORM, emailAttachment.getDocumentId());
                    eFormPDFPath = ownGeneratedPdf(eFormPDFPath, workingDirectory);
                    emailAttachment.setFilePath(eFormPDFPath.toString());
                    emailAttachment.setFileSize(emailComposeManager.getFileSize(eFormPDFPath));
                    break;
                case DOC:
                    Path eDocPDFPath = documentAttachmentManager.renderDocument(loggedInInfo, DocumentType.DOC, emailAttachment.getDocumentId());
                    eDocPDFPath = ownGeneratedPdf(eDocPDFPath, workingDirectory);
                    emailAttachment.setFilePath(eDocPDFPath.toString());
                    emailAttachment.setFileSize(emailComposeManager.getFileSize(eDocPDFPath));
                    break;
                case LAB:
                    Path labPDFPath = documentAttachmentManager.renderDocument(loggedInInfo, DocumentType.LAB, emailAttachment.getDocumentId());
                    labPDFPath = ownGeneratedPdf(labPDFPath, workingDirectory);
                    emailAttachment.setFilePath(labPDFPath.toString());
                    emailAttachment.setFileSize(emailComposeManager.getFileSize(labPDFPath));
                    break;
                case HRM:
                    Path hrmPDFPath = documentAttachmentManager.renderDocument(loggedInInfo, DocumentType.HRM, emailAttachment.getDocumentId());
                    hrmPDFPath = ownGeneratedPdf(hrmPDFPath, workingDirectory);
                    emailAttachment.setFilePath(hrmPDFPath.toString());
                    emailAttachment.setFileSize(emailComposeManager.getFileSize(hrmPDFPath));
                    break;
                case FORM:
                    Path formPDFPath = formsManager.renderForm(request, response, emailAttachment.getDocumentId(), emailLog.getDemographic().getDemographicNo());
                    formPDFPath = ownGeneratedPdf(formPDFPath, workingDirectory);
                    emailAttachment.setFilePath(formPDFPath.toString());
                    emailAttachment.setFileSize(emailComposeManager.getFileSize(formPDFPath));
                    break;
                default:
                    break;
            }
            if (emailAttachment.getFilePath() != null && !emailAttachment.getFilePath().isBlank()) {
                emailAttachment.setPreviewToken(pdfPreviewCapabilityService.issue(
                        request, loggedInInfo, Path.of(emailAttachment.getFilePath())));
            }
        }
        return emailAttachmentList;
    }

    private static Path ownGeneratedPdf(
            Path generatedPdf,
            EmailComposeWorkingDirectory workingDirectory
    ) throws PDFGenerationException {
        try {
            return workingDirectory.adoptGeneratedPdf(generatedPdf);
        } catch (java.io.IOException e) {
            throw new PDFGenerationException("Unable to secure generated email attachment", e);
        }
    }
}
