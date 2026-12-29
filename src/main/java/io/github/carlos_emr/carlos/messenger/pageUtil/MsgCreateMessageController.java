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


package io.github.carlos_emr.carlos.messenger.pageUtil;

import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.form.FormField;
import io.github.carlos_emr.carlos.messenger.data.ContactIdentifier;
import io.github.carlos_emr.carlos.messenger.data.MsgMessageData;
import io.github.carlos_emr.carlos.commn.model.MessageTbl;
import io.github.carlos_emr.carlos.commn.model.OscarMsgType;
import io.github.carlos_emr.carlos.managers.MessengerDemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.util.ConversionUtils;
import io.github.carlos_emr.carlos.messenger.data.MsgProviderData;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

import io.github.carlos_emr.carlos.utility.FormSubmissionGuard;

/**
 * Struts2 Action for handling message creation and sending in the CARLOS EMR messaging system.
 *
 * <p>This action processes the message composition form submission, validates security permissions,
 * and sends the message to selected recipients. It manages attachments and saves messages
 * to the database.</p>
 *
 * <p>Key responsibilities include:
 * <ul>
 *   <li>Security validation for message write permissions</li>
 *   <li>Processing message content, subject, and attachments</li>
 *   <li>Managing recipient lists</li>
 *   <li>Associating messages with patient demographics when applicable</li>
 *   <li>Saving sent message preferences for future use</li>
 * </ul>
 * </p>
 *
 * <p><b>Attachments.</b> The message takes the attachments of the compose window it was written
 * in, named by the form's {@code attachmentKey} ({@link MsgAttachmentStaging}), and takes them
 * once. They used to come from the login-wide {@link MsgSessionBean}, so with two compose windows
 * open the message sent from one carried the chart PDFs attached in the other, for another patient
 * (issue #4673). Chart PDFs are refused on a message linked to a patient other than the one they
 * were rendered for, and a message whose attachments the session released while its window was
 * open is refused once rather than sent without them. When the message does not go out, the
 * attachments are put back and the compose page is shown again with the error and what was
 * written.</p>
 *
 * <p><b>One send per rendered form.</b> The compose page carries a {@link FormSubmissionGuard}
 * token ({@code MESSENGER_SEND}) for new messages, replies, reply-all and forwards alike. A double
 * click, a re-click during a slow send or a reload of the confirmation page repeats the token and
 * is answered with the first send's own confirmation; the cases that cannot be (still sending,
 * unconfirmed, a token of another session) get HTTP 409 and the {@code submissionRefused}
 * page. A used form submitted again with a different message is not such a repeat: the compose
 * page is shown again with HTTP 409 and the reason, never the first send's confirmation.</p>
 * 
 * @version 2.0 Struts2 migration
 * @since 2003-07-21
 * @see MsgSessionBean
 * @see MsgMessageData
 */
@PageController
public class MsgCreateMessageController extends PageSupport {
    private final transient SecurityInfoManager securityInfoManager;
    private final transient MessengerDemographicManager messengerDemographicManager;
    private final PlatformTransactionManager platformTransactionManager;

    public MsgCreateMessageController(SecurityInfoManager securityInfoManager,
            MessengerDemographicManager messengerDemographicManager,
            PlatformTransactionManager platformTransactionManager) {
        this.securityInfoManager = securityInfoManager;
        this.messengerDemographicManager = messengerDemographicManager;
        this.platformTransactionManager = platformTransactionManager;
    }

    /**
     * Main execution method that processes and sends the message.
     *
     * <p>This method performs the following steps:
     * <ol>
     *   <li>Validates user has write permissions for messaging</li>
     *   <li>Retrieves message data from session bean</li>
     *   <li>Processes recipients and message content</li>
     *   <li>Creates and sends the message to all recipients</li>
     *   <li>Saves user preferences for future messages</li>
     * </ol>
     * </p>
     *
     * @return String {@code SUCCESS} if message was sent, or {@code ERROR} if no valid recipients or message creation failed
     * @throws IOException if there's an I/O error during processing
     * @throws ServletException if there's a servlet processing error
     * @throws SecurityException if user lacks message write permissions
     */
    @RequestMapping(path = "/messenger/CreateMessage", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/messenger/SentMessage.jsp")
    @Outcome(name = "error", view = "/WEB-INF/jsp/messenger/CreateMessage.jsp")
    @Outcome(name = "submissionRefused", view = "/WEB-INF/jsp/common/formSubmissionRefused.jsp")
    public String execute(HttpServletRequest request, HttpServletResponse response)
            throws IOException, ServletException {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (loggedInInfo == null || loggedInInfo.getLoggedInProviderNo() == null) {
            throw new SecurityException("No valid session found");
        }

        // Validate security permissions
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_msg", "w", null)) {
            throw new SecurityException("missing required sec object (_msg)");
        }

        // Use the authenticated session for sender identity — never trust session bean for providerNo
        String userNo = loggedInInfo.getLoggedInProviderNo();

        // Retrieve message session data for non-security fields (attachments, display name).
        // The session bean must have been initialized by MsgDisplayMessagesController before this
        // action is invoked.
        MsgSessionBean bean;
        bean = (MsgSessionBean) request.getSession().getAttribute("msgSessionBean");
        if (bean == null) {
            throw new SecurityException("Message session not initialized");
        }

        // Defensive check: verify the session bean belongs to the logged-in user
        if (!loggedInInfo.getLoggedInProviderNo().equals(bean.getProviderNo())) {
            throw new SecurityException("Cannot access another provider's messages");
        }

        String userName = bean.getUserName();
        HttpSession session = request.getSession();

        // One rendered compose form sends once (issue #4225): a double click, a second click while
        // a slow send is still out, or a reload of the "message sent" page repeats the form's
        // token, and the repeat ends as the first send did instead of delivering the message a
        // second time. It is claimed before anything is validated or taken from the compose
        // window, so a repeat never touches this window's attachments. A post without a token
        // keeps the previous behaviour.
        FormSubmissionGuard.Attempt attempt = FormSubmissionGuard.attempt(session,
                request.getParameter(FormSubmissionGuard.PARAMETER), FormSubmissionGuard.Scope.MESSENGER_SEND,
                null, FormSubmissionGuard.DEFAULT_WAIT_MILLIS);
        switch (attempt.verdict()) {
            case PROCEED, ABSENT -> { }
            case ALREADY_SAVED -> {
                return answerUsedForm(request, response, session, attempt.result());
            }
            default -> {
                return FormSubmissionGuard.refuse(request, response, attempt.verdict());
            }
        }
        try (FormSubmissionGuard.Claim claim = attempt.claim()) {
            return send(request, loggedInInfo, userNo, userName, session, claim);
        }
    }

    /**
     * Answers a submission of a compose form that has already sent a message.
     *
     * <p>The same message again (a double click, a re-click during a slow send, a reload of the
     * confirmation page) ends as the first send did: its confirmation, for what was sent. A
     * <em>different</em> message is not a repeat: the user went back to the used page, changed the
     * text or the recipients and sent again. Confirming the first send for it would tell them a
     * message was sent that never was, so the compose page is shown again (HTTP 409) with what
     * they submitted and the reason. That rendering has a token of its own, so sending from it
     * delivers the changed message once.</p>
     */
    private String answerUsedForm(HttpServletRequest request, HttpServletResponse response,
            HttpSession session, String savedResult) {
        String[] saved = savedResult == null ? new String[0] : savedResult.split(":", 3);
        String identity = saved.length == 3 ? saved[1] : "";
        boolean versioned = identity.startsWith(SAVED_SEND_VERSION);
        int intentSeparator = versioned ? identity.indexOf('.', SAVED_SEND_VERSION.length()) : -1;
        String savedDigest = intentSeparator < 0 ? identity
                : identity.substring(SAVED_SEND_VERSION.length(), intentSeparator);
        boolean sameMessage = saved.length == 3 && java.security.MessageDigest.isEqual(
                contentDigest().getBytes(java.nio.charset.StandardCharsets.UTF_8),
                savedDigest.getBytes(java.nio.charset.StandardCharsets.UTF_8))
                // Attachments staged for this window after it sent are not part of what was sent.
                && MsgAttachmentStaging.peek(session, attachmentKey) == null;
        if (sameMessage) {
            // Confirm what the first send delivered, never what this repeat carries, with the same
            // after-send warnings: the browser ends on this page, so a warning the first send
            // raised ("sent, but not linked to the patient") would otherwise never be seen. The
            // repeat retries none of those steps.
            String sentTo = saved[2];
            java.util.regex.Matcher warnings = AFTER_SEND_WARNINGS.matcher(sentTo);
            if (versioned && warnings.lookingAt()) {
                // A result saved before a warning was added has fewer digits; the missing ones were not raised.
                String digits = warnings.group(1);
                for (int i = 0; i < digits.length(); i++) {
                    if (digits.charAt(i) == '1') {
                        request.setAttribute(AFTER_SEND_FAILURES[i], Boolean.TRUE);
                    }
                }
                sentTo = sentTo.substring(warnings.end());
            }
            if (archiveRequested(request) && (intentSeparator < 0
                    || !archiveIntent(request).equals(identity.substring(intentSeparator + 1)))) {
                // The reply was already delivered. The sent page tells the clinician how to
                // archive the source from the inbox without resending or altering a different reply.
                request.setAttribute(ARCHIVE_AFTER_SEND_FAILED, Boolean.TRUE);
            }
            request.setAttribute("SentMessageProvs", sentTo);
            return SUCCESS;
        }
        MiscUtils.getLogger().info("Refused a changed message submitted from a compose form that had already sent");
        response.setStatus(HttpServletResponse.SC_CONFLICT);
        response.setHeader("Cache-Control", "no-store");
        String linkedPatient = demographic_no == null || demographic_no.isEmpty() || "null".equals(demographic_no)
                ? null : demographic_no;
        // Nothing is taken from the window: anything it has staged since stays under its key.
        return redisplay(request, session, null,
                LocaleUtils.getMessage(request, "messenger.CreateMessage.msgChangedAfterSend"),
                ConversionUtils.fromIntString(linkedPatient));
    }

    /**
     * Stores the message id, versioned content and archive intent, warning bits and recipient text.
     * An older result has an unversioned digest and its entire recipient field is literal text.
     */
    private String savedResult(HttpServletRequest request,
            String messageId, String sentToWho, String afterSendWarnings) {
        return messageId + ":" + SAVED_SEND_VERSION + contentDigest() + "." + archiveIntent(request) + ":"
                + afterSendWarnings + ":" + (sentToWho == null ? "" : sentToWho);
    }

    /**
     * The after-send warnings of this request, as {@link #savedResult} records them. While the steps
     * after delivery have still to run ({@code archivePending}), a requested archive counts as not
     * done, so a repeat that arrives meanwhile says how to archive the message from the inbox.
     */
    private String afterSendWarnings(HttpServletRequest request, boolean archivePending) {
        StringBuilder digits = new StringBuilder(AFTER_SEND_FAILURES.length);
        for (String attribute : AFTER_SEND_FAILURES) {
            boolean raised = Boolean.TRUE.equals(request.getAttribute(attribute))
                    || archivePending && archiveRequested(request) && ARCHIVE_AFTER_SEND_FAILED.equals(attribute);
            digits.append(raised ? '1' : '0');
        }
        return digits.toString();
    }

    /**
     * A digest of the message as this submission carries it: the ticked recipients (in any order),
     * the subject, the body and the linked patient. Two submissions of one rendered form are the
     * same message exactly when their digests are equal. Only the digest is kept in the session.
     */
    private String contentDigest() {
        List<String> recipients = new ArrayList<>();
        if (provider != null) {
            for (String id : provider) {
                if (id != null && !id.isBlank() && !recipients.contains(id.trim())) {
                    recipients.add(id.trim());
                }
            }
        }
        java.util.Collections.sort(recipients);
        try {
            java.security.MessageDigest digest = java.security.MessageDigest.getInstance("SHA-256");
            for (String part : new String[]{String.join(",", recipients), subject, message, demographic_no}) {
                byte[] bytes = (part == null ? "" : part).getBytes(java.nio.charset.StandardCharsets.UTF_8);
                // Length-prefixed, so text moved from one field to the next is a different message.
                digest.update(java.nio.ByteBuffer.allocate(4).putInt(bytes.length).array());
                digest.update(bytes);
            }
            return java.util.HexFormat.of().formatHex(digest.digest());
        } catch (java.security.NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("SHA-256 is required by every Java runtime", impossible);
        }
    }

    /**
     * Validates and sends the message of one claimed submission. {@code claim} is null for a post
     * that carried no token.
     */
    private String send(HttpServletRequest request,
            LoggedInInfo loggedInInfo, String userNo, String userName, HttpSession session,
                        FormSubmissionGuard.Claim claim) {
        // This compose window's own attachments, taken once so a second submit of the same form
        // cannot send them again. Every path below that does not send puts them back.
        MsgAttachmentStaging.Staged staged = MsgAttachmentStaging.take(session, attachmentKey);
        String att = staged == null ? null : staged.itemAttachment();
        String pdfAtt = staged == null ? null : staged.pdfAttachment();
        // A failure before the message is stored must not lose this window's attachments.
        boolean sent = false;
        try {
            String message = this.getMessage();
            String[] providers = this.getProvider();
            String subject = this.getSubject();

            // Counted, never listed: the ids are posted text naming providers.
            MiscUtils.getLogger().debug("Recipients ticked: {}", providers == null ? 0 : providers.length);
            MiscUtils.getLogger().debug("Subject length: " + (subject != null ? subject.length() : 0));
            MiscUtils.getLogger().debug("Message length: " + (message != null ? message.length() : 0));

            String sentToWho = null;
            String messageId = null;
            String demographic_no = this.getDemographic_no();
            if (demographic_no != null && (demographic_no.equals("") || "null".equals(demographic_no))) {
                demographic_no = null;
            }
            // ConversionUtils.fromIntString() returns 0 for null/invalid input, never null.
            int parsedDemoNo = ConversionUtils.fromIntString(demographic_no);

            // The session keeps a few compose windows' attachments, and staging in other windows
            // released this one's while it was open. Its page may show them, so the message is not
            // sent without them unannounced: the first send is refused with the reason, and sending
            // again goes out without them.
            if (staged == null && MsgAttachmentStaging.claimDropped(session, attachmentKey)) {
                MiscUtils.getLogger().warn("Refused a message whose attachments were released before it was sent");
                return redisplay(request,
                        session, null, "This message was not sent: its attachments were released because"
                        + " attachments were being prepared in too many other windows at once. Attach them again,"
                        + " or send the message again without them.", parsedDemoNo);
            }

            // Chart PDFs go only on a message linked to the patient they were rendered for: the
            // linked patient can be changed or cleared after attaching.
            if (pdfAtt != null && staged.pdfDemographicNo() != parsedDemoNo) {
                MiscUtils.getLogger().warn("Refused a message whose chart PDFs were attached for another patient");
                return redisplay(request,
                        session, staged, "The attached chart documents were prepared for a different patient"
                        + " than the one this message is linked to. Attach them again for the linked patient,"
                        + " or clear the message.", parsedDemoNo);
            }

            // A message holds a fixed amount of PDF text (MessageTbl.PDF_ATTACHMENT_MAX_BYTES) and the database cuts the
            // rest off without a word, so what does not fit is refused here, with everything kept, and not stored in two.
            if (!MsgMessageData.pdfAttachmentFits(pdfAtt)) {
                MiscUtils.getLogger().warn("Refused a message whose chart PDFs are larger than a message can hold");
                return redisplay(request, session, staged, MsgAttachPDFController.PDFS_TOO_LARGE, parsedDemoNo);
            }

            java.util.ArrayList<MsgProviderData> providerListing;


            subject = (subject == null) ? "" : subject.trim();
            // messagetbl.thesubject holds MessageTbl.SUBJECT_MAX_LENGTH characters (code points) and
            // the packaged database cuts a longer subject off without an error, so it is refused here,
            // with what was written kept. The compose page checks the same before posting; this is
            // the check that holds.
            if (!MessageTbl.subjectFits(subject)) {
                MiscUtils.getLogger().info("Refused a message whose subject is longer than a message subject can hold");
                return redisplay(request, session, staged,
                        LocaleUtils.getMessage(request, "messenger.CreateMessage.msgSubjectTooLong"), parsedDemoNo);
            }
            if (subject.isEmpty()) {
                subject = "none";
            }

            //FIXME remove MsgMessageData.getDups4/getProviderStructure/sendMessage2/createSentToString (JDBC-based) and migrate to MessagingManager/MessagingManagerImpl (Hibernate-based)
            MsgMessageData messageData = new MsgMessageData();
            providers = messageData.getDups4(providers);
            providerListing = messageData.getProviderStructure(loggedInInfo, providers);

            if (providerListing == null || providerListing.isEmpty()) {
                MiscUtils.getLogger().warn("No valid recipients after deduplication; message not sent");
                return redisplay(request,
                        session, staged, "No valid recipients selected. Please select at least one recipient.",
                        parsedDemoNo);
            }

            // A ticked recipient who is no longer an active provider has no member data and is left
            // out of the listing (#6934). The message still goes to the others; the sent page names
            // them and says that not everyone chosen received it. Counted from the de-duplicated ids
            // the listing was built from, one entry at most for each.
            int ticked = providers.length;
            int notReached = ticked - providerListing.size();
            sentToWho = messageData.createSentToString(providerListing);
            if (sentToWho != null) {
                sentToWho = sentToWho.trim();
            }
            // The message and its delivery rows commit together, in a transaction the claim
            // observes: a send that rolled back leaves the form submittable, and one whose commit
            // could not be confirmed never sends again from the same rendering.
            final String sendSubject = subject;
            final String sendTo = sentToWho;
            final ArrayList<MsgProviderData> recipients = providerListing;
            messageId = new TransactionTemplate(platformTransactionManager).execute(status -> {
                if (claim != null) {
                    claim.storageStarted();
                }
                String stored = messageData.sendMessage2(message, sendSubject, userName, sendTo, userNo, recipients,
                        att, pdfAtt, OscarMsgType.GENERAL_TYPE);
                if (stored == null || stored.isEmpty()) {
                    status.setRollbackOnly();
                }
                return stored;
            });
            sent = messageId != null && !messageId.isEmpty();
            if (sent && notReached > 0) {
                // Counted, never named: the log carries no provider number.
                MiscUtils.getLogger().warn("Message not delivered to {} of its {} recipients, who are not active providers",
                        notReached, ticked);
                request.setAttribute(RECIPIENTS_NOT_REACHED, Boolean.TRUE);
            }
            if (claim != null && sent) {
                // Recorded now, so a failure in the steps below still leaves the form sent; the
                // repeat is answered only once the claim closes, with what is recorded last.
                claim.saved(savedResult(request, messageId, sentToWho, afterSendWarnings(request, true)));
            }

            if (messageId == null || messageId.isEmpty()) {
                MiscUtils.getLogger().error("sendMessage2 returned null or empty messageId");
                return redisplay(request, session, staged, "Failed to send message. Please try again.", parsedDemoNo);
            }

            request.setAttribute("SentMessageProvs", sentToWho);
            // Delivery has succeeded. Report each remaining failure on the sent
            // page so an error response cannot invite sending the same reply again.
            // A failed patient link must remain visible, separately from archiving.
            if (parsedDemoNo > 0) {
                try {
                    Integer parsedMessageId = ConversionUtils.fromIntString(messageId);
                    if (parsedMessageId <= 0) {
                        throw new IllegalStateException("Sent message has no usable patient-link id");
                    }
                    messengerDemographicManager.attachDemographicToMessage(loggedInInfo, parsedMessageId, parsedDemoNo);
                } catch (RuntimeException failed) {
                    reportAfterSendFailure(request, PATIENT_LINK_AFTER_SEND_FAILED, "patient link", failed);
                }
            }
            // A reply or forward of a message whose chart items were saved has sent them; the next
            // reply or forward of that message starts without them, as it did when sending cleared
            // the messenger bean (issue #4673).
            try {
                MsgAttachmentStaging.releaseSource(session, attachmentKey, staged);
            } catch (RuntimeException failed) {
                reportAfterSendFailure(request, ATTACHMENTS_AFTER_SEND_FAILED, "saved attachment cleanup", failed);
            }

            if (archiveRequested(request)) {
                if (Boolean.TRUE.equals(request.getAttribute(RECIPIENTS_NOT_REACHED))) {
                    // The reply did not reach everyone it was addressed to, so the message replied to
                    // stays in the inbox to follow up; the sent page says how to archive it.
                    request.setAttribute(ARCHIVE_AFTER_SEND_FAILED, Boolean.TRUE);
                } else {
                    archiveRepliedMessage(request, userNo);
                }
            }
            if (claim != null) {
                // A repeat of this form (a double click, a reload) shows these warnings too.
                claim.saved(savedResult(request, messageId, sentToWho, afterSendWarnings(request, false)));
            }
            return SUCCESS;
        } catch (RuntimeException e) {
            if (!sent) {
                MsgAttachmentStaging.restore(session, attachmentKey, staged);
            }
            throw e;
        }
    }

    /**
     * Shows this window's compose page again with {@code error}: its attachments are put back
     * under the same key, and the subject, body, linked patient and ticked recipients are kept, so
     * sending again, as the refusals say, reaches the same people. (The page used to come back
     * empty, and the attachments were already gone.)
     */
    private String redisplay(HttpServletRequest request,
            HttpSession session, MsgAttachmentStaging.Staged staged, String error,
                             int demographicNo) {
        if (MsgAttachmentStaging.isKey(attachmentKey)) {
            MsgAttachmentStaging.restore(session, attachmentKey, staged);
            request.setAttribute(MsgAttachmentStaging.KEY_ATTRIBUTE, attachmentKey);
        }
        request.setAttribute("createMessageError", error);
        request.setAttribute("ReSubject", subject);
        request.setAttribute("ReText", message);
        request.setAttribute("replyList", tickedRecipients(provider));
        request.setAttribute("archiveMessageId", archiveMessageId(request));
        if (demographicNo > 0) {
            request.setAttribute("demographic_no", Integer.toString(demographicNo));
        } else if (demographic_no != null && !demographic_no.isBlank() && !"null".equals(demographic_no)) {
            // An unreadable number is shown again as it was sent.
            request.setAttribute("demographic_no", demographic_no);
        }
        return ERROR;
    }

    /** Form field: Send and Archive asks for the message replied to to be archived once the reply is sent. */
    static final String ARCHIVE_AFTER_SEND = "archiveAfterSend";
    /** Request attribute for the sent page: the reply went out, but the message replied to is still in the inbox. */
    static final String ARCHIVE_AFTER_SEND_FAILED = "archiveAfterSendFailed";
    /** The message was sent, but its patient-record link was not saved. */
    static final String PATIENT_LINK_AFTER_SEND_FAILED = "patientLinkAfterSendFailed";
    /** The message was sent, but saved chart attachments could not be released. */
    static final String ATTACHMENTS_AFTER_SEND_FAILED = "attachmentsAfterSendFailed";
    /** The message was sent, but not to every recipient ticked: one is no longer an active provider. */
    static final String RECIPIENTS_NOT_REACHED = "recipientsNotReached";
    /**
     * The sent page's warnings that a repeat of the same form shows again, in their recorded order.
     * A new warning goes at the end, so a result saved before it was added still reads.
     */
    private static final String[] AFTER_SEND_FAILURES = {
            PATIENT_LINK_AFTER_SEND_FAILED, ATTACHMENTS_AFTER_SEND_FAILED, ARCHIVE_AFTER_SEND_FAILED,
            RECIPIENTS_NOT_REACHED};
    /**
     * The recorded warning digits at the start of a saved result's recipient part ({@link #savedResult}).
     * A result saved before {@link #RECIPIENTS_NOT_REACHED} was added has three digits: a session
     * can outlive a redeploy, so both are read.
     */
    private static final java.util.regex.Pattern AFTER_SEND_WARNINGS =
            java.util.regex.Pattern.compile("([01]{3," + AFTER_SEND_FAILURES.length + "}):");
    private static final String SAVED_SEND_VERSION = "v2.";

    private boolean archiveRequested(HttpServletRequest request) {
        return "1".equals(request.getParameter(ARCHIVE_AFTER_SEND));
    }

    private String archiveIntent(HttpServletRequest request) {
        return archiveRequested(request) ? "archive-" + archiveMessageId(request) : "send";
    }

    private void reportAfterSendFailure(HttpServletRequest request,
            String attribute, String operation, RuntimeException failed) {
        // Exception messages can include clinical values; log only the operation and type.
        MiscUtils.getLogger().error("Message sent; {} failed ({})", operation, failed.getClass().getSimpleName());
        request.setAttribute(attribute, Boolean.TRUE);
    }

    /**
     * Send and Archive (#6042): archives the message replied to, only now that the reply is sent.
     * The page used to archive it first, with a background POST, and then submit the reply; a
     * refused reply (attachments released, chart PDFs for another patient or too large, no valid
     * recipient, a failed send) left the message archived with no reply.
     *
     * <p>It archives as the inbox's Archive button does ({@link MsgBulkOperationHelper}): only this
     * provider's own local recipient rows for that message change, so a message the provider did
     * not receive is left alone. The reply is never undone: when the archive fails, the sent page
     * says the message is still in the inbox.</p>
     */
    private void archiveRepliedMessage(HttpServletRequest request, String providerNo) {
        Integer original = archiveMessageId(request);
        if (original == null) {
            return;
        }
        try {
            MsgBulkOperationHelper.updateSelectedMessages(request, providerNo,
                    new String[]{original.toString()}, msg -> msg.setDeleted(true));
        } catch (RuntimeException failed) {
            MiscUtils.getLogger().error("Send and Archive: the reply was sent, the message replied to was not archived ({})",
                    failed.getClass().getSimpleName());
            request.setAttribute(MsgBulkOperationHelper.ATTR_UPDATE_FAILURE_COUNT, 1);
        }
        if (request.getAttribute(MsgBulkOperationHelper.ATTR_UPDATE_FAILURE_COUNT) != null) {
            request.setAttribute(ARCHIVE_AFTER_SEND_FAILED, Boolean.TRUE);
        }
    }

    /**
     * Optional compose carrier naming the message replied to. Send and Archive archives it after the
     * reply is sent, and only this provider's own rows for it ({@link #archiveRepliedMessage}).
     */
    private static Integer archiveMessageId(HttpServletRequest request) {
        String[] values = request.getParameterValues("archiveMessageId");
        if (values == null || values.length == 0) return null;
        Integer selected = null;
        for (String value : values) {
            if (value == null || !value.matches("[0-9]{1,10}")) return null;
            try {
                int candidate = Integer.parseInt(value);
                if (candidate <= 0 || selected != null && selected != candidate) return null;
                selected = candidate;
            } catch (NumberFormatException invalidMessage) {
                return null;
            }
        }
        return selected;
    }

    /**
     * The recipients ticked on a refused message, as the compose page's {@code replyList}, which
     * it ticks again. An id that is not a contact's composite id is left out.
     */
    static List<ContactIdentifier> tickedRecipients(String[] providers) {
        List<ContactIdentifier> ticked = new ArrayList<>();
        if (providers == null) {
            return ticked;
        }
        for (String id : providers) {
            if (id == null || id.isBlank()) {
                continue;
            }
            try {
                ticked.add(new ContactIdentifier(id.trim()));
            } catch (NumberFormatException | ArrayIndexOutOfBoundsException notAContact) {
                // Not a recipient the page offers, so there is nothing to tick for it.
            }
        }
        return ticked;
    }

    @FormField
    private String[] provider = new String[0];
    @FormField
    private String message;
    @FormField
    private String subject;
    @FormField
    private String demographic_no;
    @FormField
    private String attachmentKey;

    /** @return the key of the compose window this message was written in */
    public String getAttachmentKey() {
        return attachmentKey;
    }

    /** @param attachmentKey the key of the compose window this message was written in */
    public void setAttachmentKey(String attachmentKey) {
        this.attachmentKey = attachmentKey;
    }

    /** @return String[] array of recipient provider numbers */
    public String[] getProvider() {
        return provider;
    }

    /** @param provider String[] array of recipient provider numbers */
    public void setProvider(String[] provider) {
        this.provider = provider;
    }

    /** @return String the message body content (may contain HTML/Markdown) */
    public String getMessage() {
        return message;
    }

    /** @param message String the message body content */
    public void setMessage(String message) {
        this.message = message;
    }

    /** @return String the message subject line */
    public String getSubject() {
        return subject;
    }

    /** @param subject String the message subject line */
    public void setSubject(String subject) {
        this.subject = subject;
    }

    /** @return String the demographic number to associate with this message, or null */
    public String getDemographic_no() {
        return demographic_no;
    }

    /** @param demographic_no String the demographic number to associate with this message */
    public void setDemographic_no(String demographic_no) {
        this.demographic_no = demographic_no;
    }
}
