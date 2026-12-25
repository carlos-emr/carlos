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
package io.github.carlos_emr.carlos.email.helpers;

import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import java.util.Properties;

import jakarta.mail.MessagingException;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import jakarta.mail.internet.MimeUtility;

import org.apache.commons.lang3.exception.ExceptionUtils;
import org.apache.logging.log4j.Logger;
import org.eclipse.angus.mail.smtp.SMTPAddressFailedException;
import org.eclipse.angus.mail.smtp.SMTPSendFailedException;
import org.eclipse.angus.mail.smtp.SMTPSenderFailedException;
import io.github.carlos_emr.carlos.commn.model.EmailAttachment;
import io.github.carlos_emr.carlos.commn.model.EmailConfig;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.EmailSendingException;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import org.springframework.mail.MailAuthenticationException;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.mail.javamail.MimeMessageHelper;

import com.fasterxml.jackson.databind.JsonNode;

/**
 * SMTP email sender for OpenO EMR healthcare system.
 *
 * <p>Provides secure email transmission functionality with TLS encryption for
 * healthcare communications. This class handles the construction and delivery
 * of email messages with support for attachments, ensuring all email operations
 * comply with security requirements through privilege checks.</p>
 *
 * <p>The sender uses JavaMailSender with configurable SMTP settings extracted
 * from EmailConfig objects. All email transmissions require the _email write
 * privilege.</p>
 *
 * <p>Features:</p>
 * <ul>
 *   <li>TLS 1.2 encryption for secure transmission</li>
 *   <li>Multi-recipient support</li>
 *   <li>File attachment handling</li>
 *   <li>Security privilege validation</li>
 *   <li>Configurable SMTP server settings</li>
 * </ul>
 *
 * @see io.github.carlos_emr.carlos.commn.model.EmailConfig
 * @see io.github.carlos_emr.carlos.commn.model.EmailAttachment
 * @see io.github.carlos_emr.carlos.utility.EmailSendingException
 * @see io.github.carlos_emr.carlos.managers.SecurityInfoManager
 * @since 2026-01-24
 */
public class SMTPEmailSender {
    private final Logger logger = MiscUtils.getLogger();
    private LoggedInInfo loggedInInfo;

    private SecurityInfoManager securityInfoManager = SpringUtils.getBean(SecurityInfoManager.class);
    private JavaMailSender javaMailSender = SpringUtils.getBean(JavaMailSender.class);

    private EmailConfig emailConfig;
    private String[] recipients = new String[0];
    private String subject;
    private String body;
    private List<EmailAttachment> attachments;

    /**
     * Private default constructor to prevent instantiation without required parameters.
     */
    private SMTPEmailSender() {
    }

    /**
     * Constructs an SMTP email sender with all required email components.
     *
     * <p>Initializes a new email sender instance with the specified configuration,
     * recipients, subject, body content, and optional attachments. The logged-in
     * user context is required for security privilege validation during send operations.</p>
     *
     * @param loggedInInfo LoggedInInfo the current user's session information for security validation
     * @param emailConfig EmailConfig the SMTP server configuration including host, port, and credentials
     * @param recipients String[] array of recipient email addresses
     * @param subject String the email subject line
     * @param body String the email body content (plain text)
     * @param attachments List&lt;EmailAttachment&gt; optional list of file attachments, may be null
     */
    public SMTPEmailSender(LoggedInInfo loggedInInfo, EmailConfig emailConfig, String[] recipients, String subject, String body, List<EmailAttachment> attachments) {
        this.loggedInInfo = loggedInInfo;
        this.emailConfig = emailConfig;
        this.recipients = recipients;
        this.subject = subject;
        this.body = body;
        this.attachments = attachments;
    }

    /**
     * Sends the configured email message via SMTP with TLS encryption.
     *
     * <p>Validates user privileges, creates a TLS-enabled mail sender, constructs
     * a MIME message with the configured subject, body, and attachments, and
     * transmits the message to all specified recipients.</p>
     *
     * <p>Security: Requires the _email write privilege. Throws RuntimeException
     * if the user lacks required permissions.</p>
     *
     * @throws EmailSendingException if email transmission fails due to network errors,
     *         invalid configuration, authentication failure, or attachment processing errors; its reason is
     *         {@code UNCONFIRMED} when the server got the message and may have accepted it
     * @throws RuntimeException if the user lacks required _email write privilege
     */
    public void send() throws EmailSendingException {
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_email", SecurityInfoManager.WRITE, null)) {
            throw new RuntimeException("missing required sec object (_email)");
        }

        javaMailSender = createTLSMailSender(emailConfig);
        OutgoingMessage message = new OutgoingMessage(javaMailSender.createMimeMessage().getSession());
        try {
            MimeMessageHelper helper = new MimeMessageHelper(message, true);
            helper.setFrom(emailConfig.getSenderEmail(), emailConfig.getSenderFullName());
            helper.setTo(recipients);
            setSubject(helper, message, subject);
            helper.setText(body, false);
            addAttachments(helper, attachments);
            javaMailSender.send(message);
        } catch (Exception e) {
            int refusal = refusalCode(e);
            EmailSendingException.Reason reason = reasonOf(e, refusal, message);
            throw new EmailSendingException(reason, refusal, "Mail server exchange failed: " + reason, e);
        }
    }

    /** Knows how much of itself the mail server got, which decides what a later failure means. */
    private static final class OutgoingMessage extends MimeMessage {
        private boolean begun;
        private boolean handedOver;

        OutgoingMessage(Session session) {
            super(session);
        }

        @Override
        public void writeTo(OutputStream server, String[] ignoredHeaders) throws IOException, MessagingException {
            begun = true;
            super.writeTo(server, ignoredHeaders);
            handedOver = true;
        }
    }

    private static EmailSendingException.Reason reasonOf(Exception failure, int refusal, OutgoingMessage message) {
        if (refusal > 0) {
            return EmailSendingException.Reason.REFUSED;
        }
        if (message.handedOver) {
            // RFC 5321 section 4.2.5: only a reply tells whether the server took responsibility for the message.
            return EmailSendingException.Reason.UNCONFIRMED;
        }
        if (failure instanceof MailAuthenticationException) {
            return EmailSendingException.Reason.SIGN_IN_REFUSED;
        }
        return !message.begun && ExceptionUtils.indexOfType(failure, IOException.class) >= 0
                ? EmailSendingException.Reason.UNREACHABLE : EmailSendingException.Reason.OTHER;
    }

    /** @return the 4xx or 5xx code with which the server refused the sender, a recipient or the message, or 0 */
    private static int refusalCode(Throwable failure) {
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            int code = switch (cause) {
                case SMTPSendFailedException refused -> refused.getReturnCode();
                case SMTPSenderFailedException refused -> refused.getReturnCode();
                case SMTPAddressFailedException refused -> refused.getReturnCode();
                default -> 0;
            };
            if (code >= 400 && code <= 599) {
                return code;
            }
        }
        if (failure instanceof MailSendException send) {
            // Spring keeps the failure of each message here and not as the cause.
            for (Exception each : send.getMessageExceptions()) {
                int code = refusalCode(each);
                if (code > 0) {
                    return code;
                }
            }
        }
        return 0;
    }

    /**
     * Length of the {@code "Subject: "} prefix that shares the first header line with the value.
     */
    private static final int SUBJECT_PREFIX_LENGTH = "Subject: ".length();

    /** RFC 5322 section 2.1.1 hard limit on a header line, excluding the CRLF. */
    private static final int MAX_HEADER_LINE_LENGTH = 998;

    /**
     * UTF-8 bytes per RFC 2047 encoded-word: 45 bytes become 60 Base64 characters, so
     * {@code =?UTF-8?B?...?=} is 72 characters, inside the 75-character encoded-word limit.
     */
    private static final int ENCODED_WORD_MAX_BYTES = 45;

    /**
     * Sets the subject so that no header line exceeds the RFC 5322 998-character limit.
     *
     * <p>Jakarta Mail leaves an all-ASCII subject unencoded and folds it only at whitespace, so an
     * unbroken run of characters (a pasted URL or identifier) near the 1,024-character
     * {@code emailLog.subject} limit becomes a single over-long line that SMTP servers may reject.
     * Such a subject is written as RFC 2047 Base64 encoded-words instead, which fold between words
     * and decode back to exactly the same text. Every other subject keeps the standard encoding.</p>
     *
     * @param helper the helper used for the ordinary case
     * @param message the message whose {@code Subject} header is set directly when encoding is forced
     * @param subject the subject; line breaks were already stripped or are folded as whitespace
     * @throws MessagingException if the header cannot be set
     */
    static void setSubject(MimeMessageHelper helper, MimeMessage message, String subject) throws MessagingException {
        if (subject == null || SUBJECT_PREFIX_LENGTH + longestUnbrokenRun(subject) <= MAX_HEADER_LINE_LENGTH) {
            helper.setSubject(subject);
            return;
        }
        message.setHeader("Subject", MimeUtility.fold(SUBJECT_PREFIX_LENGTH, toEncodedWords(subject)));
    }

    /**
     * @return the length of the longest run of characters without whitespace, which is the shortest
     *         line Jakarta Mail can fold that run onto
     */
    static int longestUnbrokenRun(String value) {
        int longest = 0;
        int current = 0;
        for (int i = 0; i < value.length(); i++) {
            if (Character.isWhitespace(value.charAt(i))) {
                current = 0;
            } else {
                current++;
                longest = Math.max(longest, current);
            }
        }
        return longest;
    }

    /**
     * Encodes the whole value as space-separated UTF-8 Base64 encoded-words, never splitting a code
     * point across words. Whitespace between adjacent encoded-words is ignored by decoders
     * (RFC 2047 section 6.2), so the decoded subject is unchanged.
     */
    static String toEncodedWords(String value) {
        StringBuilder words = new StringBuilder();
        StringBuilder chunk = new StringBuilder();
        int chunkBytes = 0;
        int i = 0;
        while (i < value.length()) {
            int codePoint = value.codePointAt(i);
            String character = new String(Character.toChars(codePoint));
            int bytes = character.getBytes(StandardCharsets.UTF_8).length;
            if (chunkBytes + bytes > ENCODED_WORD_MAX_BYTES) {
                appendEncodedWord(words, chunk);
                chunk.setLength(0);
                chunkBytes = 0;
            }
            chunk.append(character);
            chunkBytes += bytes;
            i += Character.charCount(codePoint);
        }
        appendEncodedWord(words, chunk);
        return words.toString();
    }

    private static void appendEncodedWord(StringBuilder words, CharSequence chunk) {
        if (chunk.length() == 0) {
            return;
        }
        if (words.length() > 0) {
            words.append(' ');
        }
        words.append("=?UTF-8?B?")
                .append(Base64.getEncoder().encodeToString(chunk.toString().getBytes(StandardCharsets.UTF_8)))
                .append("?=");
    }

    /**
     * Creates a JavaMailSender configured for TLS-encrypted SMTP transmission.
     *
     * <p>Parses the EmailConfig's JSON configuration to extract SMTP server settings
     * (host, port, username, password) and constructs a JavaMailSenderImpl with
     * TLS 1.2 encryption enabled. The mail sender is configured with SMTP authentication
     * and requires STARTTLS for secure transmission.</p>
     *
     * <p>SMTP Properties configured:</p>
     * <ul>
     *   <li>Transport protocol: smtp</li>
     *   <li>SMTP authentication: enabled</li>
     *   <li>STARTTLS: enabled and required</li>
     *   <li>SSL protocol: TLSv1.2</li>
     *   <li>Debug mode: disabled</li>
     * </ul>
     *
     * @param emailConfig EmailConfig the email configuration containing JSON-encoded SMTP settings
     * @return JavaMailSender configured mail sender instance ready for message transmission
     * @throws EmailSendingException if the configuration JSON is invalid or missing required fields
     */
    protected JavaMailSender createTLSMailSender(EmailConfig emailConfig) throws EmailSendingException {
        JavaMailSenderImpl mailSender = new JavaMailSenderImpl();
        JsonNode jsonNode = EmailTransportConfiguration.parse(emailConfig);
        mailSender.setHost(EmailTransportConfiguration.requiredText(jsonNode, "host"));
        mailSender.setPort(EmailTransportConfiguration.port(jsonNode));
        mailSender.setUsername(EmailTransportConfiguration.requiredText(jsonNode, "username"));
        mailSender.setPassword(EmailTransportConfiguration.requiredCredential(jsonNode, "password"));

        Properties properties = new Properties();
        properties.put("mail.transport.protocol", "smtp");
        properties.put("mail.smtp.auth", "true");
        properties.put("mail.smtp.starttls.enable", "true");
        properties.put("mail.smtp.starttls.required", "true");
        properties.put("mail.smtp.ssl.checkserveridentity", "true");
        properties.put("mail.smtp.ssl.protocols", "TLSv1.2 TLSv1.3");
        properties.put("mail.smtp.connectiontimeout", "30000");
        properties.put("mail.smtp.timeout", "30000");
        properties.put("mail.smtp.writetimeout", "30000");
        properties.put("mail.debug", "false");

        mailSender.setJavaMailProperties(properties);
        return mailSender;
    }

    /**
     * Attaches files to the email message being constructed.
     *
     * <p>Iterates through the provided list of EmailAttachment objects and adds
     * each file to the MIME message using the MimeMessageHelper. If the attachments
     * list is null, no action is taken.</p>
     *
     * @param helper MimeMessageHelper the message helper for adding attachments to the MIME message
     * @param attachments List&lt;EmailAttachment&gt; list of file attachments to add, may be null
     * @throws MessagingException if attachment processing fails due to invalid file paths
     *         or I/O errors when accessing attachment files
     */
    // FindSecBugs PATH_TRAVERSAL_IN: path derived from trusted configuration/constant/DB value, not user-controllable input
    @SuppressFBWarnings(value = "PATH_TRAVERSAL_IN", justification = "path derived from trusted configuration/constant/DB value, not user-controllable input")
    private void addAttachments(MimeMessageHelper helper, List<EmailAttachment> attachments) throws MessagingException {
        if (attachments == null) {
            return;
        }

        for (EmailAttachment attachment : attachments) {
            helper.addAttachment(attachment.getFileName(), PathValidationUtils.resolveTrustedPath(new File(attachment.getFilePath())));
        }
    }

}