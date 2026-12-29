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

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.regex.Pattern;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import io.github.carlos_emr.carlos.commn.model.EmailAttachment;
import io.github.carlos_emr.carlos.commn.model.EmailLog;
import io.github.carlos_emr.carlos.commn.model.EmailLog.EmailStatus;
import io.github.carlos_emr.carlos.commn.model.enumerator.DocumentType;
import io.github.carlos_emr.carlos.documentManager.AttachmentOwnershipService;
import io.github.carlos_emr.carlos.email.core.EmailAttachmentStaging;
import io.github.carlos_emr.carlos.email.core.EmailConsentRefusedException;
import io.github.carlos_emr.carlos.email.core.EmailData;
import io.github.carlos_emr.carlos.email.core.EmailFieldLengthException;
import io.github.carlos_emr.carlos.commn.model.EmailLog.ChartDisplayOption;
import io.github.carlos_emr.carlos.commn.model.EmailLog.TransactionType;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.EmailComposeManager;
import io.github.carlos_emr.carlos.managers.EformDataManager;
import io.github.carlos_emr.carlos.managers.EmailManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SafeEncode;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

/**
 * Struts2 action controller for handling email sending functionality within the OpenO EMR system.
 *
 * <p>This action supports multiple email sending workflows including:</p>
 * <ul>
 *   <li>Sending emails directly with healthcare data and attachments</li>
 *   <li>Sending electronic forms (EForms) via email with optional deletion after send</li>
 *   <li>Handling email encryption and password protection for PHI compliance</li>
 *   <li>Sending exactly the attachments its own compose window staged, and only when every one
 *       belongs to the email's patient (#4425)</li>
 *   <li>Canceling email operations and redirecting to source contexts</li>
 * </ul>
 *
 * <p>The action integrates with the EmailManager service for core email functionality and
 * EformDataManager for electronic form handling. All email operations are logged via
 * EmailLog entities for audit trail and compliance purposes.</p>
 *
 * <p>This action follows the 2Action pattern for Struts2 migration, using method-based
 * routing via the "method" request parameter to handle different email workflows within
 * a single action class.</p>
 *
 * <p><strong>Security Considerations:</strong> This action handles Protected Health Information (PHI)
 * and supports encryption for both email bodies and attachments. All operations are performed
 * within the context of a logged-in provider using LoggedInInfo.</p>
 *
 * @since 2026-01-24
 * @see io.github.carlos_emr.carlos.managers.EmailManager
 * @see io.github.carlos_emr.carlos.managers.EformDataManager
 * @see io.github.carlos_emr.carlos.commn.model.EmailLog
 * @see io.github.carlos_emr.carlos.email.core.EmailData
 */
@PageController
public class EmailSendController extends PageSupport {
    private static final Pattern NUMERIC_ID = Pattern.compile("\\d{1,10}");

    HttpServletRequest request = CurrentRequest.getRequest();
    HttpServletResponse response = CurrentRequest.getResponse();

    private static final Logger logger = MiscUtils.getLogger();
    private final SecurityInfoManager securityInfoManager;
    private final EmailManager emailManager;
    private final EformDataManager eformDataManager;
    private final EmailComposeManager emailComposeManager;
    private final DemographicManager demographicManager;
    private final transient AttachmentOwnershipService attachmentOwnershipService;

    /** Shown when this window's attachments are expired or do not belong to the email's patient. */
    static final String ATTACHMENTS_REFUSED_MESSAGE = "This email was not sent: this window has expired,"
            + " or its attachments do not belong to this patient. Close it and start the email again.";

    /** Struts-created: resolves the collaborators from Spring. */
    public EmailSendController() {
        this(SpringUtils.getBean(AttachmentOwnershipService.class));
    }

    EmailSendController(AttachmentOwnershipService attachmentOwnershipService) {
        this(SpringUtils.getBean(SecurityInfoManager.class), SpringUtils.getBean(EmailManager.class),
                SpringUtils.getBean(EformDataManager.class), SpringUtils.getBean(EmailComposeManager.class),
                SpringUtils.getBean(DemographicManager.class), attachmentOwnershipService);
    }

    EmailSendController(SecurityInfoManager securityInfoManager, EmailManager emailManager,
            EformDataManager eformDataManager, EmailComposeManager emailComposeManager,
            DemographicManager demographicManager, AttachmentOwnershipService attachmentOwnershipService) {
        this.securityInfoManager = securityInfoManager;
        this.emailManager = emailManager;
        this.eformDataManager = eformDataManager;
        this.emailComposeManager = emailComposeManager;
        this.demographicManager = demographicManager;
        this.attachmentOwnershipService = attachmentOwnershipService;
    }

    /**
     * Main execution method that routes to specific email handling methods based on the "method" request parameter.
     *
     * <p>This method implements method-based routing for the following email workflows:</p>
     * <ul>
     *   <li><strong>sendDirectEmail</strong> - Sends email directly without EForm context</li>
     *   <li><strong>cancel</strong> - Cancels email operation and redirects to source</li>
     *   <li><strong>default</strong> - Sends email with EForm context (if no method parameter specified)</li>
     * </ul>
     *
     * @return String Struts2 result identifier - "success" for successful email operations,
     *         or transaction type name for cancel operations
     */
    @RequestMapping(path = "/email/emailSendAction", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/email/emailCompose.jsp")
    @Outcome(name = "EFORM", forward = "/eform/efmshowform_data")
    public String execute () {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_email", "w", null)) {
            throw new SecurityException("missing required sec object (_email)");
        }

        // Every route mutates: sendDirectEmail and the default sendEFormEmail deliver mail and
        // persist an EmailLog (and may delete the eForm), and cancel only ever arrives from the
        // compose form's POST. HttpMethodGuardFilter does not classify this route, so the
        // POST-only gate lives here, before any parameter is parsed or any side effect fires.
        if (!"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST");
            try {
                response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED, "POST required");
            } catch (IOException e) {
                throw new RuntimeException(e);
            }
            return NONE;
        }

        // Every route parses demographicId into an int (EmailData.setDemographicNo, and the retry
        // form's consent lookup). A tampered or overlong value would surface as a
        // NumberFormatException, i.e. a server error, instead of a refused request.
        if (!isValidDemographicId(request.getParameter("demographicId"))) {
            try {
                response.sendError(HttpServletResponse.SC_BAD_REQUEST, "demographicId must be a patient number");
            } catch (IOException e) {
                throw new RuntimeException(e);
            }
            return NONE;
        }

        if ("sendDirectEmail".equals(request.getParameter("method"))) {
            return sendDirectEmail();
        } else if ("cancel".equals(request.getParameter("method"))) {
            return cancel();
        }
        return sendEFormEmail();
    }

    /**
     * Sends an email with electronic form (EForm) context and optionally deletes the EForm after successful send.
     *
     * <p>This method handles the complete workflow for emailing EForms including:</p>
     * <ul>
     *   <li>Processing email send operation via EmailManager</li>
     *   <li>Optionally deleting the source EForm if send is successful and deletion is requested</li>
     *   <li>Setting request attributes for success status, EForm opening preference, and email log</li>
     * </ul>
     *
     * <p>The method checks the "deleteEFormAfterEmail" request parameter to determine if the
     * EForm should be removed after successful email delivery. This is useful for workflows
     * where the EForm is a temporary artifact used only for email generation.</p>
     *
     * @return String Struts2 SUCCESS result for rendering the email result page
     */
    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    public String sendEFormEmail() {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        Optional<EmailAttachmentStaging.Prepared> attachments = takeVerifiedAttachments(request);
        if (attachments.isEmpty()) {
            refuseSend();
            return SUCCESS;
        }
        EmailLog emailLog;
        try {
            emailLog = sendEmail(request, attachments.get());
        } catch (io.github.carlos_emr.carlos.commn.dao.EmailLogDao.RecipientsChangedException e) {
            emailComposeManager.discardPreparedAttachments(attachments.get().attachments());
            refuseSend();
            return SUCCESS;
        } catch (EmailFieldLengthException e) {
            return rejectOverLengthFields(e);
        } catch (EmailConsentRefusedException _) {
            return rejectWithoutConsent();
        }

        if (emailLog.getStatus() == EmailStatus.FAILED) {
            return offerRetry(emailLog, attachments.get());
        }
        boolean isEmailSuccessful = emailLog.getStatus() == EmailStatus.SUCCESS;
        request.setAttribute("isEmailSuccessful", isEmailSuccessful);
        var prepared = attachments.get();
        if (isEmailSuccessful && prepared.deleteAfterSend()) {
            try {
                eformDataManager.removeEFormData(loggedInInfo, prepared.formDataId(), prepared.demographicNo());
            } catch (RuntimeException failure) {
                logger.warn("Email delivered but eForm retirement failed ({})", failure.getClass().getSimpleName());
                request.setAttribute("isEmailError", true);
                request.setAttribute("emailErrorMessage", "Email sent. The eForm could not be retired. "
                        + "Check the chart before removing the form. Do not resend the email.");
            }
        }
        request.setAttribute("isOpenEForm", request.getParameter("openEFormAfterEmail"));
        request.setAttribute("fdid", prepared.formDataId() == null ? null : prepared.formDataId().toString());
        request.setAttribute("emailLog", emailLog);
        return SUCCESS;
    }

    /**
     * Sends an email directly without electronic form (EForm) context.
     *
     * <p>This method provides a simplified email sending workflow for scenarios where
     * the email is not associated with an EForm. It handles:</p>
     * <ul>
     *   <li>Processing the email send operation via EmailManager</li>
     *   <li>Setting request attributes for success status and email log</li>
     * </ul>
     *
     * <p>Unlike sendEFormEmail(), this method does not handle EForm deletion or opening
     * preferences, making it suitable for general-purpose email sending within the EMR.</p>
     *
     * @return String Struts2 SUCCESS result for rendering the email result page
     */
    public String sendDirectEmail() {
        Optional<EmailAttachmentStaging.Prepared> attachments = takeVerifiedAttachments(request);
        if (attachments.isEmpty()) {
            refuseSend();
            return SUCCESS;
        }
        EmailLog emailLog;
        try {
            emailLog = sendEmail(request, attachments.get());
        } catch (io.github.carlos_emr.carlos.commn.dao.EmailLogDao.RecipientsChangedException e) {
            emailComposeManager.discardPreparedAttachments(attachments.get().attachments());
            refuseSend();
            return SUCCESS;
        } catch (EmailFieldLengthException e) {
            return rejectOverLengthFields(e);
        } catch (EmailConsentRefusedException _) {
            return rejectWithoutConsent();
        }
        if (emailLog.getStatus() == EmailStatus.FAILED) {
            return offerRetry(emailLog, attachments.get());
        }
        boolean isEmailSuccessful = emailLog.getStatus() == EmailStatus.SUCCESS;
        request.setAttribute("isEmailSuccessful", isEmailSuccessful);
        request.setAttribute("emailLog", emailLog);
        return SUCCESS;
    }

    /**
     * Shows the filled form again after a send that delivered nothing. An unconfirmed send never gets
     * here: the patient may have that email, so the page must not invite a second one.
     */
    private String offerRetry(EmailLog failed, EmailAttachmentStaging.Prepared attachments) {
        stageRetry(request, attachments);
        restoreComposeForm();
        request.setAttribute("failedEmailLog", failed);
        return SUCCESS;
    }

    /**
     * Renders the compose result page with one i18n'd error per over-length field instead of
     * sending. The compose page checks the same limits before submitting, so this is the
     * server-side backstop for scripted or tampered submissions and for limits the browser
     * measured differently.
     *
     * @param e the validation failure raised before anything was persisted or sent
     * @return Struts2 SUCCESS result, which renders the failure panel of the compose page
     */
    private String rejectOverLengthFields(EmailFieldLengthException e) {
        // Sizes and message keys only; the field content is PHI and is never logged.
        logger.warn("Email rejected before sending: {}", e.getMessage());
        request.setAttribute("emailLengthViolations", e.getViolations());
        restoreComposeForm();
        return SUCCESS;
    }

    /** Shows the filled form again: once the consent in the chart is changed, it can be sent from there. */
    private String rejectWithoutConsent() {
        request.setAttribute("emailConsentRefused", true);
        restoreComposeForm();
        return SUCCESS;
    }

    /**
     * Re-populates the compose page from the rejected POST so the provider can shorten the
     * reported fields and send again from the same window.
     *
     * <p>{@code isEmailSuccessful} is deliberately left unset: the page then renders the editable
     * form, with the length errors above it, instead of the sent/failed result panel. The compose
     * page reads most of its values from request attributes whose names differ from the POST
     * parameter names ({@code encryptedMessage} is rendered from {@code encryptedMessageEmail},
     * {@code patientChartOption} from {@code emailPatientChartOption}, and so on), so each one is
     * copied across here. Every value is output-encoded by the page; values the page writes
     * unencoded (the transaction type, the patient id and the eForm flags) are normalised to an
     * enum name, an integer or a boolean first.</p>
     */
    private void restoreComposeForm() {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        TransactionType transactionType = parseTransactionType(request.getParameter("transactionType"));
        request.setAttribute("transactionType", transactionType);
        // Range-checked, not just digit-checked: a ten-digit id passes NUMERIC_ID but would
        // overflow the Integer the consent lookup below needs, turning the rejection into a 500.
        Integer demographicNo = parseDemographicId(request.getParameter("demographicId"));
        String demographicId = demographicNo == null ? null : demographicNo.toString();
        request.setAttribute("demographicId", demographicId);
        request.setAttribute("fid", numericOrNull(request.getParameter("fid")));
        request.setAttribute("openEFormAfterEmail", "true".equals(request.getParameter("openEFormAfterEmail")));
        // Never auto-send the retry: the provider has to see and fix the reported fields. The
        // explicit false also stops the page picking up a session-scoped value by EL scope lookup.
        request.setAttribute("isEmailAutoSend", false);
        request.setAttribute("isUnconfirmedEmailCopy", "true".equals(request.getParameter("unconfirmedEmailCopy")));

        // Sender and recipients. Only the hidden recipient inputs are submitted (the visible ones
        // are disabled), and they are exactly what this send would have used, so they are echoed
        // as the valid list; a recipient the provider removed stays removed.
        request.setAttribute("senderAccounts", emailComposeManager.getAllSenderAccounts());
        request.setAttribute("senderConfigId", numericOrNull(request.getParameter("senderConfigId")));
        String[] recipients = request.getParameterValues("receiverEmailAddress");
        request.setAttribute("receiverEmailList", recipients == null
                ? Collections.emptyList() : new ArrayList<>(Arrays.asList(recipients)));
        request.setAttribute("invalidReceiverEmailList", Collections.emptyList());
        if (demographicNo != null) {
            request.setAttribute("receiverName", demographicManager.getDemographicFormattedName(loggedInInfo, demographicNo));
            String[] emailConsent = emailComposeManager.getEmailConsentStatus(loggedInInfo, demographicNo);
            request.setAttribute("emailConsentName", emailConsent[0]);
            request.setAttribute("emailConsentStatus", emailConsent[1]);
        }

        // Provider-entered text, under the attribute names the page renders.
        request.setAttribute("subjectEmail", request.getParameter("subjectEmail"));
        request.setAttribute("bodyEmail", request.getParameter("bodyEmail"));
        request.setAttribute("encryptedMessageEmail", request.getParameter("encryptedMessage"));
        request.setAttribute("emailPDFPassword", request.getParameter("emailPDFPassword"));
        request.setAttribute("emailPDFPasswordClue", request.getParameter("emailPDFPasswordClue"));
        request.setAttribute("emailPasswordProposed", "true".equals(request.getParameter("emailPasswordProposed")));
        request.setAttribute("internalComment", request.getParameter("internalComment"));
        request.setAttribute("emailAdditionalParams", request.getParameter("additionalURLParams"));
        String chartOption = request.getParameter("patientChartOption");
        request.setAttribute("emailPatientChartOption", isChartOption(chartOption) ? chartOption : null);

        // Encryption choices. Echo what was submitted so the re-rendered form never carries a
        // weaker encryption state than the one the provider chose (Copilot review on #3906).
        request.setAttribute("isEmailEncrypted", "true".equals(request.getParameter("isEmailEncrypted")));
        request.setAttribute("isEmailAttachmentEncrypted",
                "true".equals(request.getParameter("isEmailAttachmentEncrypted")));
    }

    private static String numericOrNull(String value) {
        return value != null && NUMERIC_ID.matcher(value).matches() ? value : null;
    }

    /**
     * Parses a submitted patient number, or returns {@code null} when it is absent, not all
     * digits, or too large for an {@code int}. Never throws: the value comes from a hidden form
     * field and may be tampered with or overlong.
     */
    static Integer parseDemographicId(String value) {
        if (numericOrNull(value) == null) {
            return null;
        }
        try {
            return Integer.valueOf(value);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /**
     * Whether a submitted {@code demographicId} can be sent on to the routes: absent or blank
     * (a direct email with no patient), or a parseable patient number.
     */
    static boolean isValidDemographicId(String value) {
        return value == null || value.isEmpty() || parseDemographicId(value) != null;
    }

    private static TransactionType parseTransactionType(String value) {
        for (TransactionType type : TransactionType.values()) {
            if (type.name().equals(value)) {
                return type;
            }
        }
        return null;
    }

    private static boolean isChartOption(String value) {
        for (ChartDisplayOption option : ChartDisplayOption.values()) {
            if (option.getValue().equals(value)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Cancels the email operation and redirects the user back to the appropriate source context.
     *
     * <p>This method handles the cancel workflow by:</p>
     * <ul>
     *   <li>Preparing email fields from the request (to determine transaction type)</li>
     *   <li>Performing context-specific redirects based on the transaction type</li>
     *   <li>For EFORM transactions: redirects to the EForm display page with original form data</li>
     * </ul>
     *
     * <p>The method uses the transaction type from the email data to determine the
     * appropriate return destination, ensuring users are returned to their original
     * workflow context when canceling an email operation.</p>
     *
     * @return String Struts2 result identifier matching the transaction type name
     * @throws RuntimeException if IOException occurs during redirect for EFORM transactions
     */
    // FindSecBugs UNVALIDATED_REDIRECT: redirect target is a same-origin application path or validated internal path, not an attacker-controlled external URL.
    @SuppressFBWarnings(value = "UNVALIDATED_REDIRECT", justification = "redirect target is a same-origin application path or validated internal path, not an attacker-controlled external URL")
    public String cancel() {
        // Discard this window's staged attachments and their files; nothing will send them now.
        EmailAttachmentStaging.Prepared staged = EmailAttachmentStaging.take(
                request.getSession(), request.getParameter(EmailAttachmentStaging.KEY_PARAMETER));
        if (staged != null) {
            emailComposeManager.discardPreparedAttachments(staged.attachments());
        }
        EmailData emailData = prepareEmailFields(request, List.of());
        String emailRedirect = emailData.getTransactionType().name();
        if (emailData.getTransactionType().equals(EmailLog.TransactionType.EFORM)) {
            try {
                response.sendRedirect(request.getContextPath() + "/eform/efmshowform_data?fdid="
                        + SafeEncode.forUriComponent(request.getParameter("fdid")) + "&parentAjaxId=eforms");
            } catch (IOException e) {
                throw new RuntimeException(e);
            }
        }
        return emailRedirect;
    }

    /**
     * Sends an email using the EmailManager service with data extracted from the HTTP request.
     *
     * <p>This private helper method coordinates the email sending process by:</p>
     * <ul>
     *   <li>Retrieving logged-in provider information from the session</li>
     *   <li>Preparing email data from request parameters via prepareEmailFields()</li>
     *   <li>Delegating to EmailManager for actual email transmission</li>
     *   <li>Deleting the attachment files prepared for this window, unless the send failed and can be retried</li>
     * </ul>
     *
     * @param request HttpServletRequest containing email parameters and session data
     * @param attachments the verified attachments this window staged, from {@link #takeVerifiedAttachments}
     * @return EmailLog entity containing the result of the email send operation including
     *         status (SUCCESS/FAILURE), timestamps, and any error messages
     */
    private EmailLog sendEmail(HttpServletRequest request, EmailAttachmentStaging.Prepared attachments) {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        // Encrypting an email points its attachments at encrypted files; a retry needs the originals.
        EmailData emailData = prepareEmailFields(request, EmailAttachmentStaging.copiesOf(attachments.attachments()));
        try {
            EmailLog emailLog = emailManager.sendEmail(loggedInInfo, emailData);
            if (emailLog.getStatus() != EmailStatus.FAILED) {
                // The key is used up, so no one can send these files again; a resend prepares its own.
                // After a failed send the filled form comes back and its retry still needs them.
                emailComposeManager.discardPreparedAttachments(attachments.attachments());
            }
            return emailLog;
        } catch (EmailFieldLengthException | EmailConsentRefusedException e) {
            // Validation consumed the original key. Give this window a fresh key even when it
            // has no attachments, so a corrected retry can send exactly once.
            stageRetry(request, attachments);
            throw e;
        }
    }

    /**
     * Takes the attachments this compose window staged and verifies they may go to this patient
     * (#4425).
     *
     * <p>The window's {@value EmailAttachmentStaging#KEY_PARAMETER} takes its own entry, once, so a
     * compose or resend in another window can no longer change what this one sends. The send is
     * refused (returns an empty {@code Optional}) when:</p>
     * <ul>
     *   <li>nothing is staged under the key: already sent or cancelled, dropped, or forged;</li>
     *   <li>the email's {@code demographicId} is not the patient the attachments were prepared for;</li>
     *   <li>any eForm, document, lab or HRM attachment's record does not belong to that patient, as
     *       {@link AttachmentOwnershipService} reads it now.</li>
     * </ul>
     *
     * <p>Encounter-form ({@link DocumentType#FORM}) attachments have no common owner column to
     * check; they were rendered server-side for the bound patient, which the second rule enforces.
     * The entry is consumed even when refused, so a refused window cannot be retried into sending.</p>
     *
     * @param request the send request
     * @return a mutable copy of the verified attachments (an empty list when the window staged
     *         none), or an empty {@code Optional} to refuse the send
     */
    Optional<EmailAttachmentStaging.Prepared> takeVerifiedAttachments(HttpServletRequest request) {
        EmailAttachmentStaging.Prepared prepared = EmailAttachmentStaging.take(
                request.getSession(), request.getParameter(EmailAttachmentStaging.KEY_PARAMETER));
        if (prepared == null) {
            logger.warn("Email send refused: no attachments are staged for this compose window");
            return Optional.empty();
        }
        if (!verifyAttachments(request, prepared)) {
            if (!Boolean.TRUE.equals(request.getAttribute("recipientCheckUnavailable"))) {
                emailComposeManager.discardPreparedAttachments(prepared.attachments());
            }
            return Optional.empty();
        }
        return Optional.of(prepared);
    }

    private void stageRetry(HttpServletRequest request, EmailAttachmentStaging.Prepared attachments) {
        EmailAttachmentStaging.Staged retry = EmailAttachmentStaging.stage(
                request.getSession(), attachments.demographicNo(), attachments.attachments(),
                attachments.formDataId(), attachments.deleteAfterSend());
        request.setAttribute("fdid", attachments.formDataId() == null ? null : attachments.formDataId().toString());
        request.setAttribute("deleteEFormAfterEmail", attachments.deleteAfterSend());
        request.setAttribute(EmailAttachmentStaging.KEY_ATTRIBUTE, retry.key());
        request.setAttribute("emailAttachmentList", retry.prepared().attachments());
    }

    private boolean verifyAttachments(HttpServletRequest request, EmailAttachmentStaging.Prepared prepared) {
        Integer demographicNo = parseDemographicNo(request.getParameter("demographicId"));
        if (demographicNo == null || demographicNo != prepared.demographicNo()) {
            logger.warn("Email send refused: the email's patient is not the patient its attachments were prepared for");
            return false;
        }
        Map<DocumentType, List<Integer>> idsByType = new EnumMap<>(DocumentType.class);
        for (EmailAttachment attachment : prepared.attachments()) {
            DocumentType type = attachment.getDocumentType();
            if (type == null) {
                logger.warn("Email send refused: an attachment has no document type");
                return false;
            }
            if (type != DocumentType.FORM) {
                idsByType.computeIfAbsent(type, t -> new ArrayList<>()).add(attachment.getDocumentId());
            }
        }
        if (prepared.formDataId() != null) {
            var ids = idsByType.computeIfAbsent(DocumentType.EFORM, type -> new ArrayList<>());
            if (!ids.contains(prepared.formDataId())) ids.add(prepared.formDataId());
        }
        if (!attachmentOwnershipService.allBelongToDemographic(idsByType, demographicNo)) {
            logger.warn("Email send refused: an attachment does not belong to the email's patient");
            return false;
        }
        var actor = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (prepared.deleteAfterSend() && (!securityInfoManager.hasPrivilege(actor, "_eform", SecurityInfoManager.DELETE, null)
                || !securityInfoManager.hasPrivilege(actor, "_eform", SecurityInfoManager.DELETE, demographicNo.toString())
                || !securityInfoManager.isAllowedAccessToPatientRecord(actor, demographicNo))) {
            return false;
        }
        try {
            return currentRecipients(request, demographicNo);
        } catch (RuntimeException failure) {
            logger.warn("Email recipient lookup unavailable ({})", failure.getClass().getSimpleName());
            stageRetry(request, prepared);
            request.setAttribute("recipientCheckUnavailable", true);
            return false;
        }
    }

    private boolean currentRecipients(HttpServletRequest request, Integer patient) {
        String[] requested = request.getParameterValues("receiverEmailAddress");
        if (requested == null || requested.length == 0) return false;
        var actor = LoggedInInfo.getLoggedInInfoFromSession(request);
        List<?>[] recipients = emailComposeManager.getRecipients(actor, patient);
        if (recipients == null || recipients.length == 0 || recipients[0] == null) return false;
        for (String address : requested) {
            if (address == null || address.isBlank() || !recipients[0].contains(address)) return false;
        }
        return true;
    }

    /** Reports a refused send on the compose page, which alerts and closes the window. */
    private void refuseSend() {
        if (Boolean.TRUE.equals(request.getAttribute("recipientCheckUnavailable"))) {
            restoreComposeForm();
            return;
        }
        request.setAttribute("isEmailError", true);
        request.setAttribute("emailErrorMessage", ATTACHMENTS_REFUSED_MESSAGE);
    }

    private static Integer parseDemographicNo(String demographicId) {
        if (demographicId == null) {
            return null;
        }
        try {
            return Integer.valueOf(demographicId.trim());
        } catch (NumberFormatException _) {
            return null;
        }
    }

    /**
     * Extracts and prepares email data from HTTP request parameters and session attributes.
     *
     * <p>This private helper method performs comprehensive email data preparation including:</p>
     * <ul>
     *   <li>Extracting sender and recipient email addresses</li>
     *   <li>Retrieving subject, body, and internal comment fields</li>
     *   <li>Processing encryption settings (email body and attachment encryption)</li>
     *   <li>Handling password protection parameters (password and password clue)</li>
     *   <li>Retrieving patient chart display options and demographic information</li>
     *   <li>Extracting transaction type and additional URL parameters</li>
     *   <li>Attaching the verified attachments this window staged (#4425)</li>
     * </ul>
     *
     * <p>The method supports PHI protection through encryption options and associates
     * emails with specific healthcare providers and patients for audit trail purposes.</p>
     *
     * @param request HttpServletRequest containing email form parameters and session data
     * @param emailAttachmentList the attachments to send; never read from the session here
     * @return EmailData populated data transfer object containing all email parameters
     *         ready for processing by EmailManager
     */
    private EmailData prepareEmailFields(HttpServletRequest request, List<EmailAttachment> emailAttachmentList) {
        String senderConfigId = request.getParameter("senderConfigId");
        String[] receiverEmails = request.getParameterValues("receiverEmailAddress");
        String subject = request.getParameter("subjectEmail");
        String body = request.getParameter("bodyEmail");
        String encryptedMessage = request.getParameter("encryptedMessage");
        String password = request.getParameter("emailPDFPassword");
        String passwordClue = request.getParameter("emailPDFPasswordClue");
        String isEncrypted = request.getParameter("isEmailEncrypted");
        String isAttachmentEncrypted = request.getParameter("isEmailAttachmentEncrypted");
        String chartDisplayOption = request.getParameter("patientChartOption");
        String internalComment = request.getParameter("internalComment");
        String transactionType = request.getParameter("transactionType");
        String demographicNo = request.getParameter("demographicId");
        String additionalParams = request.getParameter("additionalURLParams");

        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        String providerNo = loggedInInfo.getLoggedInProviderNo();

        EmailData emailData = new EmailData();
        emailData.setSenderConfigId(senderConfigId);
        emailData.setRecipients(receiverEmails);
        emailData.setSubject(subject);
        emailData.setBody(body);
        emailData.setEncryptedMessage(encryptedMessage);
        emailData.setPassword(password);
        emailData.setPasswordClue(passwordClue);
        emailData.setIsEncrypted(isEncrypted);
        emailData.setIsAttachmentEncrypted(isAttachmentEncrypted);
        emailData.setChartDisplayOption(chartDisplayOption);
        emailData.setInternalComment(internalComment);
        emailData.setTransactionType(transactionType);
        emailData.setDemographicNo(demographicNo);
        emailData.setProviderNo(providerNo);
        emailData.setAdditionalParams(additionalParams);
        emailData.setAttachments(emailAttachmentList);

        return emailData;
    }
}
