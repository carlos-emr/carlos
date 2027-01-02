/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
 *
 * Modifications by CARLOS Contributors, 2026. Derived from MsgCreateMessageController.java, MsgClearMessageController.java and MsgSendDemographicMessageController.java.
 */
package io.github.carlos_emr.carlos.messenger.pageUtil;

import java.util.EnumSet;
import java.util.Set;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.messenger.service.ComposedMessageService;
import io.github.carlos_emr.carlos.messenger.service.ComposedMessageService.Draft;
import io.github.carlos_emr.carlos.messenger.service.ComposedMessageService.RefusedMessageException;
import io.github.carlos_emr.carlos.messenger.service.MessageDeliveryService.Recipients;
import io.github.carlos_emr.carlos.util.ConversionUtils;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;

/**
 * Writing a message. Several compose windows can be open at the same time, each perhaps for another patient. What a window
 * has attached therefore stands under the key of this window ({@link MsgAttachmentStaging}), and a message takes the
 * attachments of its own window only. Each compose page that is shown sends once ({@link FormSubmissionGuard}).
 */
@Controller
public class MessageComposeController {

    private static final String COMPOSE_PAGE = "messenger/CreateMessage";
    private static final String SENT_PAGE = "messenger/SentMessage";

    private final ComposedMessageService messages;
    private final MsgSessionBeanResolver sessionBeans;
    private final MessageComposeViewModelAssembler composeAssembler;
    private final MessengerScheduleNavService scheduleNavService;

    public MessageComposeController(
            ComposedMessageService messages,
            MsgSessionBeanResolver sessionBeans,
            MessageComposeViewModelAssembler composeAssembler,
            MessengerScheduleNavService scheduleNavService) {
        this.messages = messages;
        this.sessionBeans = sessionBeans;
        this.composeAssembler = composeAssembler;
        this.scheduleNavService = scheduleNavService;
    }

    /**
     * An empty message.
     *
     * @param attachmentKey  the key under which something was attached already
     * @param forwardMessage the message whose page has the link; the window starts with the chart items saved for it
     */
    @GetOrPostMapping("/messenger/ViewCreateMessage")
    @RequiresPrivilege("_msg")
    public String show(@RequestParam(name = MsgAttachmentStaging.KEY_PARAMETER, required = false) String attachmentKey,
            @RequestParam(required = false) String forwardMessage, HttpServletRequest request, LoggedInInfo user, Model model) {
        String resolvedKey = null;
        if (MsgAttachmentStaging.isKey(attachmentKey)) {
            resolvedKey = attachmentKey;
        } else if (forwardMessage != null && forwardMessage.matches("[1-9]\\d*")
                && ConversionUtils.fromIntString(forwardMessage) > 0) {
            resolvedKey = MsgAttachmentStaging.composeKey(request.getSession(), ConversionUtils.fromIntString(forwardMessage));
        }
        sessionBeans.resolve(request.getSession(), user);
        model.addAttribute("page", composeAssembler.assemble(
                request, user, LocaleUtils.resolveBundleLocale(request), resolvedKey,
                null, null, null, null, null, null, null));
        return COMPOSE_PAGE;
    }

    /** An empty message about a patient. Pages, the REST service and installed eForms use this address. */
    @GetOrPostMapping("/messenger/SendDemoMessage")
    @RequiresPrivilege(value = "_msg", level = SecurityInfoManager.WRITE)
    public String showForPatient(@RequestParam(name = "demographic_no", required = false) String demographicNo,
            HttpServletRequest request, LoggedInInfo user, Model model) {
        sessionBeans.resolve(request.getSession(), user);
        model.addAttribute("page", composeAssembler.assemble(
                request, user, LocaleUtils.resolveBundleLocale(request), null,
                null, null, null, null, demographicNo, null, null));
        return COMPOSE_PAGE;
    }

    /** An empty message instead of the one that this window had, without its attachments. */
    @GetOrPostMapping("/messenger/ClearMessage")
    @RequiresPrivilege(value = "_msg", level = SecurityInfoManager.WRITE)
    public String clear(@RequestParam(name = MsgAttachmentStaging.KEY_PARAMETER, required = false) String attachmentKey,
            HttpServletRequest request, LoggedInInfo user, Model model) {
        MsgAttachmentStaging.discard(request.getSession(), attachmentKey);
        sessionBeans.resolve(request.getSession(), user);
        model.addAttribute("page", composeAssembler.assemble(
                request, user, LocaleUtils.resolveBundleLocale(request), null,
                null, null, null, null, null, null, null));
        return COMPOSE_PAGE;
    }

    @PostMapping("/messenger/CreateMessage")
    @RequiresPrivilege(value = "_msg", level = SecurityInfoManager.WRITE)
    public String send(@ModelAttribute MessageComposeForm form,
            @RequestParam(name = FormSubmissionGuard.PARAMETER, required = false) String token, HttpServletRequest request,
            HttpServletResponse response, LoggedInInfo user, Model model) {
        MsgSessionBean sender = sessionBeans.resolve(request.getSession(), user);
        // Before anything is taken from the compose window, so that a repeated form leaves its attachments alone.
        FormSubmissionGuard.Attempt attempt = FormSubmissionGuard.attempt(request.getSession(), token,
                FormSubmissionGuard.Scope.MESSENGER_SEND, null, FormSubmissionGuard.DEFAULT_WAIT_MILLIS);
        switch (attempt.verdict()) {
            case PROCEED, ABSENT -> {
                try (FormSubmissionGuard.Claim claim = attempt.claim()) {
                    return sendOnce(form, claim, sender.getUserName(), request, user, model);
                }
            }
            case ALREADY_SAVED -> {
                return answerUsedForm(form, SentMessageReceipt.read(attempt.result()), request, response, user, model);
            }
            default -> {
                FormSubmissionGuard.refuse(request, response, attempt.verdict());
                return "common/formSubmissionRefused";
            }
        }
    }

    /** @param claim {@code null} for a form without a token */
    private String sendOnce(MessageComposeForm form, FormSubmissionGuard.Claim claim, String senderName,
            HttpServletRequest request, LoggedInInfo user, Model model) {
        HttpSession session = request.getSession();
        // Taken, so that a second click cannot send them again. They come back if the message does not go out.
        MsgAttachmentStaging.Staged attachments = MsgAttachmentStaging.take(session, form.attachmentKey());
        if (attachments == null && MsgAttachmentStaging.claimDropped(session, form.attachmentKey())) {
            // The page may still show them, so the message does not go out without them until the user has been told.
            MiscUtils.getLogger().warn("Refused a message whose attachments were released before it was sent");
            return composeAgain(form, "This message was not sent: its attachments were released because"
                    + " attachments were being prepared in too many other windows at once. Attach them again,"
                    + " or send the message again without them.", request, user, model);
        }
        Recipients recipients;
        int messageId;
        try {
            Draft draft = draft(form, attachments);
            recipients = messages.check(user, draft);
            messageId = messages.send(user, senderName, draft, recipients, claim == null ? () -> { } : claim::storageStarted);
        } catch (RefusedMessageException refused) {
            MiscUtils.getLogger().info("Refused a message: {}", refused.getRefusal());
            MsgAttachmentStaging.restore(session, form.attachmentKey(), attachments);
            return composeAgain(form, reason(refused.getRefusal(), request), request, user, model);
        } catch (RuntimeException failure) {
            MsgAttachmentStaging.restore(session, form.attachmentKey(), attachments);
            throw failure;
        }
        Set<AfterSendWarning> warnings = EnumSet.noneOf(AfterSendWarning.class);
        if (recipients.missed() > 0) {
            warnings.add(AfterSendWarning.RECIPIENTS_MISSED);
        }
        // At once, so that nothing that happens from here on lets the same form send again.
        receipt(claim, form, messageId, form.isArchiveRequested() ? with(warnings, AfterSendWarning.NOT_ARCHIVED) : warnings, recipients);
        finish(form, messageId, attachments, warnings, session, user);
        return showSent(receipt(claim, form, messageId, warnings, recipients), warnings, request, user, model);
    }

    private static Draft draft(MessageComposeForm form, MsgAttachmentStaging.Staged attachments) {
        return attachments == null
                ? new Draft(form.subject(), form.message(), form.provider(), form.patientNo(), null, null, 0)
                : new Draft(form.subject(), form.message(), form.provider(), form.patientNo(), attachments.itemAttachment(),
                        attachments.pdfAttachment(), attachments.pdfDemographicNo());
    }

    private static Set<AfterSendWarning> with(Set<AfterSendWarning> warnings, AfterSendWarning another) {
        Set<AfterSendWarning> all = EnumSet.of(another);
        all.addAll(warnings);
        return all;
    }

    private static SentMessageReceipt receipt(FormSubmissionGuard.Claim claim, MessageComposeForm form, int messageId,
            Set<AfterSendWarning> warnings, Recipients recipients) {
        SentMessageReceipt receipt = SentMessageReceipt.of(form, warnings, recipients.names());
        if (claim != null) {
            claim.saved(receipt.write(messageId));
        }
        return receipt;
    }

    /** What belongs to a message that has gone out. What fails becomes a warning, so that nobody sends the message again. */
    private void finish(MessageComposeForm form, int messageId, MsgAttachmentStaging.Staged attachments,
            Set<AfterSendWarning> warnings, HttpSession session, LoggedInInfo user) {
        if (form.patientNo() > 0 && !messages.linkToPatient(user, messageId, form.patientNo())) {
            warnings.add(AfterSendWarning.NOT_LINKED_TO_PATIENT);
        }
        try {
            MsgAttachmentStaging.releaseSource(session, form.attachmentKey(), attachments);
        } catch (RuntimeException failure) {
            MiscUtils.getLogger().error("A message was sent and the saved attachments were not released: {}",
                    LogSafe.exceptionTrace(failure));
            warnings.add(AfterSendWarning.ATTACHMENTS_NOT_RELEASED);
        }
        Integer answered = form.answeredMessage();
        // A message whose answer has not reached everybody stays in the inbox, to be followed up.
        if (form.isArchiveRequested() && (warnings.contains(AfterSendWarning.RECIPIENTS_MISSED)
                || answered != null && !messages.archive(user, answered))) {
            warnings.add(AfterSendWarning.NOT_ARCHIVED);
        }
    }

    private String showSent(SentMessageReceipt receipt, Set<AfterSendWarning> warnings, HttpServletRequest request,
            LoggedInInfo user, Model model) {
        MessengerScheduleNav scheduleNav = scheduleNavService.resolve(
                request.getParameter(MessengerScheduleNavService.PARAM), user);
        String ctx = request.getContextPath() == null ? "" : request.getContextPath();
        String composeUrl = ctx + "/messenger/ViewCreateMessage" + scheduleNav.firstQuerySuffix();
        String inboxUrl = ctx + "/messenger/DisplayMessages" + scheduleNav.firstQuerySuffix();
        model.addAttribute("page", new SentMessageViewModel(
                scheduleNav,
                receipt.recipients(),
                warnings.contains(AfterSendWarning.RECIPIENTS_MISSED),
                warnings.contains(AfterSendWarning.NOT_LINKED_TO_PATIENT),
                warnings.contains(AfterSendWarning.ATTACHMENTS_NOT_RELEASED),
                warnings.contains(AfterSendWarning.NOT_ARCHIVED),
                composeUrl,
                inboxUrl));
        return SENT_PAGE;
    }

    /**
     * A form that has sent before. The same message again ends as the first time, with the same warnings, and nothing is done
     * twice. Another message in this form (the user went back and changed it) was not sent, and the page says so.
     *
     * @param sent {@code null} if the first answer was not recorded
     */
    private String answerUsedForm(MessageComposeForm form, SentMessageReceipt sent, HttpServletRequest request,
            HttpServletResponse response, LoggedInInfo user, Model model) {
        // What this window has attached since then is not part of what was sent.
        if (sent != null && sent.isFor(form) && MsgAttachmentStaging.peek(request.getSession(), form.attachmentKey()) == null) {
            boolean archivingIsNew = form.isArchiveRequested() && !sent.asksForTheSameAfterwards(form);
            return showSent(sent, archivingIsNew ? with(sent.warnings(), AfterSendWarning.NOT_ARCHIVED) : sent.warnings(),
                    request, user, model);
        }
        MiscUtils.getLogger().info("Refused a changed message submitted from a compose form that had already sent");
        response.setStatus(HttpServletResponse.SC_CONFLICT);
        response.setHeader("Cache-Control", "no-store");
        return composeAgain(form, LocaleUtils.getMessage(request, "messenger.CreateMessage.msgChangedAfterSend"),
                request, user, model);
    }

    private static String reason(ComposedMessageService.Refusal refusal, HttpServletRequest request) {
        return switch (refusal) {
            case PDFS_OF_ANOTHER_PATIENT -> "The attached chart documents were prepared for a different patient"
                    + " than the one this message is linked to. Attach them again for the linked patient,"
                    + " or clear the message.";
            case PDFS_TOO_LARGE -> MsgAttachmentStaging.PDFS_TOO_LARGE;
            case SUBJECT_TOO_LONG -> LocaleUtils.getMessage(request, "messenger.CreateMessage.msgSubjectTooLong");
            case NO_RECIPIENT -> "No valid recipients selected. Please select at least one recipient.";
            case NOT_STORED -> "Failed to send message. Please try again.";
        };
    }

    /** The compose page with everything that was sent, so that nothing has to be written again. */
    private String composeAgain(MessageComposeForm form, String error, HttpServletRequest request,
            LoggedInInfo user, Model model) {
        String key = MsgAttachmentStaging.isKey(form.attachmentKey()) ? form.attachmentKey() : null;
        String demographicNo = form.patientNo() > 0 ? Integer.toString(form.patientNo()) : form.patient();
        model.addAttribute("page", composeAssembler.assemble(
                request,
                user,
                LocaleUtils.resolveBundleLocale(request),
                key,
                form.subject(),
                form.message(),
                form.readableRecipients(),
                form.answeredMessage(),
                demographicNo,
                null,
                error));
        return COMPOSE_PAGE;
    }
}
