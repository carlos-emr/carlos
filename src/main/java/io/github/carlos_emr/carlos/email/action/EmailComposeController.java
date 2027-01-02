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

import java.util.List;
import java.util.Locale;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.app.tracing.RequestNumber;
import io.github.carlos_emr.carlos.commn.dao.EmailLogDao.RecipientsChangedException;
import io.github.carlos_emr.carlos.commn.model.EmailAttachment;
import io.github.carlos_emr.carlos.commn.model.EmailLog;
import io.github.carlos_emr.carlos.commn.model.EmailLog.EmailStatus;
import io.github.carlos_emr.carlos.eform.util.EFormRenderMessage;
import io.github.carlos_emr.carlos.email.core.EmailAttachmentSettings;
import io.github.carlos_emr.carlos.email.core.EmailAttachmentStaging;
import io.github.carlos_emr.carlos.email.core.EmailComposeStaging;
import io.github.carlos_emr.carlos.email.core.EmailConsentRefusedException;
import io.github.carlos_emr.carlos.email.core.EmailFailureMessage;
import io.github.carlos_emr.carlos.email.core.EmailFieldLengthException;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.EformDataManager;
import io.github.carlos_emr.carlos.managers.EmailComposeManager;
import io.github.carlos_emr.carlos.managers.EmailManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.util.StringUtils;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PDFGenerationException;

/**
 * The window in which staff write an email to a patient, for an eForm that was just saved or as a copy of an
 * earlier email. It sends the email or gives it up.
 *
 * <p>Several of these windows can be open in one session. The files of each stay on the server under a key of
 * their own, which sends them once; no window can send what another one shows.</p>
 */
@Controller
public class EmailComposeController {

    private static final Logger logger = MiscUtils.getLogger();
    private static final String WINDOW = "email/emailCompose";
    private static final EmailComposeFieldLimits FIELD_LIMITS = EmailComposeFieldLimits.defaults();
    private static final String REFUSED = "This email was not sent: this window has expired,"
            + " or its attachments do not belong to this patient. Close it and start the email again.";

    private final EmailComposeManager emailComposeManager;
    private final EmailManager emailManager;
    private final DemographicManager demographicManager;
    private final EformDataManager eformDataManager;
    private final SecurityInfoManager rights;

    public EmailComposeController(EmailComposeManager emailComposeManager, EmailManager emailManager,
            DemographicManager demographicManager, EformDataManager eformDataManager, SecurityInfoManager rights) {
        this.emailComposeManager = emailComposeManager;
        this.emailManager = emailManager;
        this.demographicManager = demographicManager;
        this.eformDataManager = eformDataManager;
        this.rights = rights;
    }

    /** Opens the window for the eForm that was just saved; the saving left a draft under this key. */
    @GetMapping("/email/emailComposeAction")
    @RequiresPrivilege(value = "_email", level = SecurityInfoManager.WRITE)
    public String composeForEForm(
            @RequestParam(name = EmailComposeStaging.DRAFT_PARAMETER, required = false) String key,
            LoggedInInfo user, Locale locale, HttpServletRequest request, HttpServletResponse response, Model model) {
        HttpSession session = request.getSession();
        EmailAttachmentSettings draft = EmailComposeStaging.take(session, key);
        if (draft == null) {
            response.setStatus(HttpServletResponse.SC_GONE);
            return "email/emailComposeDraftExpired";
        }
        try {
            showDraft(draft, session, user, locale, request, response, model);
            return window(model);
        } catch (SecurityException e) {
            EmailComposeStaging.restore(session, key, draft);
            throw e;
        } catch (PDFGenerationException | RuntimeException e) {
            // With its draft back, the window can be loaded again to try once more.
            EmailComposeStaging.restore(session, key, draft);
            model.addAttribute("composeLocale", LocaleUtils.resolveBundleLocale(request));
            model.addAttribute("errorMessage",
                    reportFailure(request, "the eForm email", e, EmailFailureMessage.EFORM_ATTACHMENTS_KEY, locale));
            return "email/emailComposeError";
        }
    }

    /** The files are kept in the session that began this request: if it ended meanwhile, nobody could send them. */
    private void showDraft(EmailAttachmentSettings draft, HttpSession session, LoggedInInfo user, Locale locale,
            HttpServletRequest request, HttpServletResponse response, Model model) throws PDFGenerationException {
        Integer demographicNo = Integer.valueOf(draft.demographicNo());
        Integer eForm = Integer.valueOf(draft.fdid());
        showPatient(demographicNo, user, model);
        showAddressesInChart(demographicNo, user, model);
        model.addAttribute("senderEmail", draft.senderEmail());
        model.addAttribute("subjectEmail", draft.subjectEmail());
        model.addAttribute("bodyEmail", draft.bodyEmail());
        model.addAttribute("encryptedMessageEmail", draft.encryptedMessageEmail());
        model.addAttribute("isEmailEncrypted", draft.isEmailEncrypted());
        model.addAttribute("isEmailAttachmentEncrypted", draft.isEmailAttachmentEncrypted());
        model.addAttribute("emailPatientChartOption", draft.emailPatientChartOption());
        model.addAttribute("openEFormAfterEmail", draft.openAfterEmail());
        boolean passwordProposed = draft.emailPDFPassword() == null;
        if (passwordProposed) {
            proposePassword(locale, model);
        } else {
            showPassword(draft.emailPDFPassword(), draft.emailPDFPasswordClue(), false, model);
        }

        List<EmailAttachment> attachments =
                emailComposeManager.prepareAttachments(request, response, draft, demographicNo);
        // Sent by itself, the email would reach the patient before anyone has seen the password to pass on.
        boolean passwordNeeded = draft.isEmailEncrypted()
                && (!StringUtils.isNullOrEmpty(draft.encryptedMessageEmail())
                        || (draft.isEmailAttachmentEncrypted() && !attachments.isEmpty()));
        model.addAttribute("isEmailAutoSend", draft.isEmailAutoSend() && !(passwordProposed && passwordNeeded));
        keepFiles(session, demographicNo, attachments, eForm, draft.deleteEFormAfterEmail(), model);
    }

    /** Opens the window with the text of an earlier email, for a copy of it. */
    @PostMapping("/admin/ManageEmailsResend")
    @RequiresPrivilege(value = "_admin.email", level = SecurityInfoManager.WRITE)
    public String composeCopy(@RequestParam Integer logId, LoggedInInfo user, Locale locale,
            HttpServletRequest request, HttpServletResponse response, Model model) {
        if (!mayWriteEmail(user)) {
            throw new SecurityException("missing required sec object (_email)");
        }
        return openEarlier(logId, false, user, locale, request, response, model);
    }

    /**
     * Opens an email from its note in the chart. Who may write email can send it again from here. For anyone else
     * the window only shows it, without the encrypted message and the password, and has no files to send.
     */
    @GetMapping("/email/ViewSentEmail")
    @RequiresPrivilege("_email")
    public String showSent(@RequestParam Integer logId, LoggedInInfo user, Locale locale,
            HttpServletRequest request, HttpServletResponse response, Model model) {
        return openEarlier(logId, !mayWriteEmail(user), user, locale, request, response, model);
    }

    private boolean mayWriteEmail(LoggedInInfo user) {
        return rights.hasPrivilege(user, "_email", SecurityInfoManager.WRITE, null);
    }

    private String openEarlier(Integer logId, boolean viewOnly, LoggedInInfo user, Locale locale,
            HttpServletRequest request, HttpServletResponse response, Model model) {
        EmailLog earlier = emailComposeManager.prepareEmailForResend(user, logId);
        if (earlier == null) {
            response.setStatus(HttpServletResponse.SC_NOT_FOUND);
            return closeWith(LocaleUtils.getMessage(locale, "admin.manageEmails.notFound"), model);
        }
        if (earlier.isStillSending()) {
            response.setStatus(HttpServletResponse.SC_CONFLICT);
            return closeWith(LocaleUtils.getMessage(locale, "admin.manageEmails.stillSending"), model);
        }
        List<EmailAttachment> stillInChart = emailComposeManager.currentAttachments(earlier);
        model.addAttribute("emailAttachmentsLeftOut", earlier.getEmailAttachments() != null
                && stillInChart.size() < earlier.getEmailAttachments().size());
        Integer demographicNo = earlier.getDemographic().getDemographicNo();
        showPatient(demographicNo, user, model);
        showAddressesInChart(demographicNo, user, model);
        showEarlier(earlier, viewOnly, locale, model);
        HttpSession session = request.getSession();
        try {
            List<EmailAttachment> files =
                    emailComposeManager.prepareAttachmentsAgain(request, response, earlier, stillInChart);
            if (viewOnly) {
                model.addAttribute("emailAttachmentList", files);
            } else {
                keepFiles(session, demographicNo, files, null, false, model);
            }
        } catch (SecurityException e) {
            throw e;
        } catch (PDFGenerationException | RuntimeException e) {
            return closeWith(reportFailure(request, "attachments to resend an email", e,
                    EmailFailureMessage.RESEND_ATTACHMENTS_KEY, locale), model);
        }
        return window(model);
    }

    private void showEarlier(EmailLog earlier, boolean viewOnly, Locale locale, Model model) {
        model.addAttribute("emailViewOnly", viewOnly);
        // The patient may have the first one: the page says so and asks before it sends the copy.
        model.addAttribute("isUnconfirmedEmailCopy", !viewOnly && earlier.getStatus() == EmailStatus.UNCONFIRMED);
        model.addAttribute("senderConfigId",
                earlier.getEmailConfig() == null ? null : earlier.getEmailConfig().getId());
        model.addAttribute("senderEmail", earlier.getFromEmail());
        model.addAttribute("subjectEmail", earlier.getSubject());
        model.addAttribute("bodyEmail", earlier.getBody());
        model.addAttribute("isEmailEncrypted", earlier.getIsEncrypted());
        model.addAttribute("isEmailAttachmentEncrypted", earlier.getIsAttachmentEncrypted());
        model.addAttribute("emailPatientChartOption", earlier.getChartDisplayOption().getValue());
        model.addAttribute("emailAdditionalParams", earlier.getAdditionalParams());
        boolean clueGivesPasswordAway = EmailComposeManager.clueGivesPasswordAway(earlier.getPasswordClue());
        if (viewOnly) {
            // What was encrypted is for those who may write email: the message, the password, and a clue that says
            // how to work the password out. The page tells the user so.
            showPassword(null, clueGivesPasswordAway ? null : earlier.getPasswordClue(), false, model);
            return;
        }
        model.addAttribute("encryptedMessageEmail", earlier.getEncryptedMessage());
        if (clueGivesPasswordAway) {
            proposePassword(locale, model);
        } else {
            showPassword(earlier.getPassword(), earlier.getPasswordClue(), false, model);
        }
    }

    /**
     * Sends the email of a window. An email that could not be sent comes back filled in, with a new key for the
     * next attempt.
     */
    @PostMapping("/email/SendEmail")
    @RequiresPrivilege(value = "_email", level = SecurityInfoManager.WRITE)
    public String send(@ModelAttribute EmailForm form, LoggedInInfo user, HttpServletRequest request, Model model) {
        HttpSession session = request.getSession();
        EmailAttachmentStaging.Prepared prepared = EmailAttachmentStaging.take(session, form.emailAttachmentKey());
        if (prepared == null) {
            logger.warn("Email send refused: no attachments are staged for this compose window");
            return closeWith(REFUSED, model);
        }
        if (!emailComposeManager.mayBeSentTo(user, prepared, form.demographicId())) {
            return refuse(prepared, model);
        }
        try {
            if (!emailComposeManager.areAddressesOf(user, form.demographicId(), form.receiverEmailAddress())) {
                return refuse(prepared, model);
            }
        } catch (RuntimeException e) {
            logger.warn("Email recipient lookup unavailable ({})", e.getClass().getSimpleName());
            model.addAttribute("recipientCheckUnavailable", true);
            return showAgain(form, prepared, user, session, model);
        }
        EmailLog email;
        try {
            email = emailManager.sendEmail(user, form.toEmail(prepared, user.getLoggedInProviderNo()));
        } catch (RecipientsChangedException _) {
            return refuse(prepared, model);
        } catch (EmailFieldLengthException e) {
            // The message has sizes and names of fields, nothing that was written.
            logger.warn("Email rejected before sending: {}", e.getMessage());
            model.addAttribute("emailLengthViolations", e.getViolations());
            return showAgain(form, prepared, user, session, model);
        } catch (EmailConsentRefusedException _) {
            model.addAttribute("emailConsentRefused", true);
            return showAgain(form, prepared, user, session, model);
        }
        if (email.getStatus() == EmailStatus.FAILED) {
            model.addAttribute("failedEmailLog", email);
            return showAgain(form, prepared, user, session, model);
        }
        emailComposeManager.discardPreparedAttachments(prepared.attachments());
        showOutcome(email, form, prepared, user, model);
        return window(model);
    }

    private void showOutcome(EmailLog email, EmailForm form, EmailAttachmentStaging.Prepared prepared,
            LoggedInInfo user, Model model) {
        boolean sent = email.getStatus() == EmailStatus.SUCCESS;
        model.addAttribute("isEmailSuccessful", sent);
        model.addAttribute("emailLog", email);
        model.addAttribute("isOpenEForm", form.openEFormAfterEmail());
        model.addAttribute("fdid", prepared.formDataId());
        if (sent && prepared.deleteAfterSend()) {
            try {
                eformDataManager.removeEFormData(user, prepared.formDataId(), prepared.demographicNo());
            } catch (RuntimeException e) {
                logger.warn("Email delivered but eForm retirement failed ({})", e.getClass().getSimpleName());
                model.addAttribute("isEmailError", true);
                model.addAttribute("emailErrorMessage", "Email sent. The eForm could not be retired. "
                        + "Check the chart before removing the form. Do not resend the email.");
            }
        }
    }

    /** Gives up the email of a window. The window of an eForm goes back to its eForm, any other one closes. */
    @PostMapping("/email/CancelEmail")
    @RequiresPrivilege(value = "_email", level = SecurityInfoManager.WRITE)
    public String cancel(@RequestParam(required = false) String emailAttachmentKey,
            @RequestParam(required = false) Integer fdid, HttpServletRequest request) {
        EmailAttachmentStaging.Prepared prepared =
                EmailAttachmentStaging.take(request.getSession(), emailAttachmentKey);
        if (prepared != null) {
            emailComposeManager.discardPreparedAttachments(prepared.attachments());
        }
        if (fdid == null) {
            return "email/emailCancelled";
        }
        return "redirect:"
                + LocalAddress.of("/eform/efmshowform_data").with("fdid", fdid).with("parentAjaxId", "eforms");
    }

    private void showPatient(Integer demographicNo, LoggedInInfo user, Model model) {
        String[] consent = emailComposeManager.getEmailConsentStatus(user, demographicNo);
        model.addAttribute("emailConsentName", consent[0]);
        model.addAttribute("emailConsentStatus", consent[1]);
        model.addAttribute("demographicId", demographicNo);
        model.addAttribute("receiverName", demographicManager.getDemographicFormattedName(user, demographicNo));
        model.addAttribute("senderAccounts", emailComposeManager.getAllSenderAccounts());
    }

    private void showAddressesInChart(Integer demographicNo, LoggedInInfo user, Model model) {
        List<?>[] addresses = emailComposeManager.getRecipients(user, demographicNo);
        model.addAttribute("receiverEmailList", addresses[0]);
        model.addAttribute("invalidReceiverEmailList", addresses[1]);
    }

    private void proposePassword(Locale locale, Model model) {
        showPassword(emailComposeManager.createEmailPDFPassword(),
                LocaleUtils.getMessage(locale, "email.compose.text.passwordClue"), true, model);
    }

    private static void showPassword(String password, String clue, boolean proposed, Model model) {
        model.addAttribute("emailPDFPassword", password);
        model.addAttribute("emailPDFPasswordClue", clue);
        model.addAttribute("emailPasswordProposed", proposed);
    }

    /** Keeps the files of a window for its next attempt to send them. */
    private void keepFiles(HttpSession session, int demographicNo, List<EmailAttachment> attachments, Integer eForm,
            boolean deleteEFormAfterSend, Model model) {
        EmailAttachmentStaging.Staged kept;
        try {
            kept = EmailAttachmentStaging.stage(session, demographicNo, attachments, eForm, deleteEFormAfterSend);
        } catch (RuntimeException e) {
            // The session may have ended. Without a key nobody can send these files.
            emailComposeManager.discardPreparedAttachments(attachments);
            throw e;
        }
        model.addAttribute("fdid", eForm);
        model.addAttribute("emailAttachmentKey", kept.key());
        model.addAttribute("emailAttachmentList", kept.prepared().attachments());
    }

    private String showAgain(EmailForm form, EmailAttachmentStaging.Prepared prepared, LoggedInInfo user,
            HttpSession session, Model model) {
        showPatient(prepared.demographicNo(), user, model);
        model.addAttribute("receiverEmailList", form.receiverEmailAddress());
        model.addAttribute("senderConfigId", form.senderConfigId());
        model.addAttribute("subjectEmail", form.subjectEmail());
        model.addAttribute("bodyEmail", form.bodyEmail());
        model.addAttribute("encryptedMessageEmail", form.encryptedMessage());
        model.addAttribute("isEmailEncrypted", form.isEmailEncrypted());
        model.addAttribute("isEmailAttachmentEncrypted", form.isEmailAttachmentEncrypted());
        showPassword(form.emailPDFPassword(), form.emailPDFPasswordClue(), form.emailPasswordProposed(), model);
        model.addAttribute("emailPatientChartOption", form.chartDisplayOption().getValue());
        model.addAttribute("internalComment", form.internalComment());
        model.addAttribute("emailAdditionalParams", form.additionalURLParams());
        model.addAttribute("openEFormAfterEmail", form.openEFormAfterEmail());
        model.addAttribute("isUnconfirmedEmailCopy", form.unconfirmedEmailCopy());
        keepFiles(session, prepared.demographicNo(), prepared.attachments(), prepared.formDataId(),
                prepared.deleteAfterSend(), model);
        return window(model);
    }

    private String refuse(EmailAttachmentStaging.Prepared prepared, Model model) {
        emailComposeManager.discardPreparedAttachments(prepared.attachments());
        return closeWith(REFUSED, model);
    }

    /** The page shows this message and closes its window. */
    private static String closeWith(String message, Model model) {
        model.addAttribute("isEmailError", true);
        model.addAttribute("emailErrorMessage", message);
        return window(model);
    }

    private static String window(Model model) {
        model.addAttribute("emailFieldLimits", FIELD_LIMITS);
        return WINDOW;
    }

    /**
     * Logs why files could not be prepared, and gives the message for staff. The text of the exception can name a
     * file or quote a document, so neither of them has it; both have the same reference.
     */
    private static String reportFailure(HttpServletRequest request, String what, Exception e, String messageKey,
            Locale locale) {
        String reference = RequestNumber.current();
        logger.error("Unable to prepare {}; causeType={}, reference={}{}",
                what, e.getClass().getName(), reference, LogSafe.exceptionTrace(e));
        return EFormRenderMessage.withOverflowAdvice(request,
                EmailFailureMessage.format(locale, messageKey, reference), e);
    }
}
