package io.github.carlos_emr.carlos.email.helpers;

import java.io.File;
import java.io.IOException;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import io.github.carlos_emr.carlos.email.core.BoundedEmailOutputStream;
import io.github.carlos_emr.carlos.email.core.EmailInlineImage;
import java.net.URLConnection;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import java.util.Properties;
import java.util.Set;
import java.util.TreeSet;

import jakarta.mail.Address;
import jakarta.mail.MessagingException;
import jakarta.mail.SendFailedException;
import jakarta.mail.internet.MimeMessage;
import jakarta.mail.internet.MimeUtility;

import org.eclipse.angus.mail.smtp.SMTPAddressFailedException;
import org.eclipse.angus.mail.smtp.SMTPSendFailedException;
import org.eclipse.angus.mail.util.CRLFOutputStream;

import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.commn.model.EmailAttachment;
import io.github.carlos_emr.carlos.commn.model.EmailConfig;
import io.github.carlos_emr.carlos.commn.model.EmailLog;
import io.github.carlos_emr.carlos.commn.model.OutboundEmailArchive;
import io.github.carlos_emr.carlos.email.archive.OutboundEmailArchiveAttachmentDto;
import io.github.carlos_emr.carlos.email.core.OutboundEmailTransport;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.managers.NioFileManager;
import io.github.carlos_emr.carlos.utility.EmailSendingException;
import io.github.carlos_emr.carlos.utility.EmailSendingException.Refusal;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.FileSystemResource;
import org.springframework.mail.MailAuthenticationException;
import org.springframework.mail.MailPreparationException;
import io.github.carlos_emr.carlos.email.core.EmailConfigSecrets;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.mail.javamail.MimeMessageHelper;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * SMTP email sender for CARLOS EMR healthcare system.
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
public class SMTPEmailSender implements OutboundEmailTransport {
    static final long MAX_PREPARED_MESSAGE_BYTES = 50L * 1024L * 1024L;
    static final int SMTP_CONNECTION_TIMEOUT_MILLIS = 30_000;
    static final int SMTP_IO_TIMEOUT_MILLIS = 60_000;
    /** Bounds the walk over per-recipient refusals when logging them. */
    private static final int MAX_LOGGED_REFUSALS = 64;
    /** The command prefix Angus sends for the envelope sender ({@code SMTPTransport.mailFrom}). */
    private static final String MAIL_FROM_COMMAND = "MAIL FROM:";
    /** The command Angus sends to start the message content; the content follows only a 354 reply. */
    private static final String DATA_COMMAND = "DATA";
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();
    private static final HexFormat HEX_FORMAT = HexFormat.of();
    private static final String DEFAULT_ATTACHMENT_CONTENT_TYPE = "application/octet-stream";
    private static final String RFC822_CONTENT_TYPE = "message/rfc822";

    private final Logger logger = MiscUtils.getLogger();
    private LoggedInInfo loggedInInfo;

    private SecurityInfoManager securityInfoManager = SpringUtils.getBean(SecurityInfoManager.class);
    private JavaMailSender javaMailSender = SpringUtils.getBean(JavaMailSender.class);
    private NioFileManager nioFileManager = SpringUtils.getBean(NioFileManager.class);

    private EmailConfig emailConfig;
    private String[] recipients = new String[0];
    private String subject;
    private String body;
    private String htmlBody;
    private EmailInlineImage inlineImage;
    private List<EmailAttachment> attachments;
    private MimeMessage preparedMessage;
    private List<PreparedAttachment> preparedAttachments = List.of();
    private List<Path> preparedAttachmentSnapshots = List.of();

    /**
     * Metadata captured for an attachment that has been embedded in a prepared SMTP message.
     *
     * @since 2026-07-20
     */
    public static final class PreparedAttachment {
        private final EmailAttachment attachment;
        private final String contentType;
        private final String sha256Hash;
        private final long byteSize;

        private PreparedAttachment(EmailAttachment attachment, String contentType, String sha256Hash, long byteSize) {
            this.attachment = attachment;
            this.contentType = contentType;
            this.sha256Hash = sha256Hash;
            this.byteSize = byteSize;
        }

        public EmailAttachment getAttachment() {
            return attachment;
        }

        public String getContentType() {
            return contentType;
        }

        public String getSha256Hash() {
            return sha256Hash;
        }

        public long getByteSize() {
            return byteSize;
        }
    }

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
     * Adds the formatted (HTML) version sent alongside the plain-text body (issue #3981): an email
     * with a footer goes out as multipart/alternative, with the clinic logo, when given, carried
     * inline for the HTML's {@code cid:} reference. Without it (null) the email is plain text only.
     * Call before {@link #prepareArtifactBytes()}.
     *
     * @param htmlBody the HTML document, or null for plain text only
     * @param inlineImage the clinic logo the HTML refers to, or null
     * @since 2026-10-08
     */
    public void setFormattedVersion(String htmlBody, EmailInlineImage inlineImage) {
        this.htmlBody = htmlBody;
        this.inlineImage = htmlBody == null ? null : inlineImage;
    }

    /**
     * Sends the configured email message via SMTP with TLS encryption.
     *
     * <p>Validates user privileges, creates a TLS-enabled mail sender, constructs
     * a MIME message with the configured subject, body, and attachments, and
     * transmits the message to all specified recipients.</p>
     *
     * <p>Security: Requires the _email write privilege. Throws SecurityException
     * if the user lacks required permissions.</p>
     *
     * @throws EmailSendingException if email transmission fails due to network errors,
     *         invalid configuration, authentication failure, or attachment processing errors
     * @throws SecurityException if the user lacks required _email write privilege
     */
    public void send() throws EmailSendingException {
        prepareArtifactBytes();
        sendPrepared();
    }

    /**
     * Builds, finalizes, and serializes the SMTP message that will later be sent.
     *
     * <p>Attachments are read once into the prepared MIME message and their archive
     * metadata is recorded from that same byte snapshot. Callers must archive the
     * returned RFC 822 bytes before invoking {@link #sendPrepared()}.</p>
     *
     * @return finalized RFC 822 message bytes suitable for outbound archive storage
     * @throws EmailSendingException if message construction, attachment reading, or serialization fails
     * @throws SecurityException if the current user lacks the required "_email" write privilege
     * @since 2026-07-20
     */
    public byte[] prepareArtifactBytes() throws EmailSendingException {
        assertEmailWritePrivilege();

        if (preparedMessage != null) {
            throw new EmailSendingException("SMTP message has already been prepared");
        }
        List<Path> attachmentSnapshotPaths = new ArrayList<>();
        try {
            javaMailSender = createTLSMailSender(emailConfig);
            MimeMessage message = javaMailSender.createMimeMessage();
            // UTF-8 for every text part: without it the HTML part is written in the platform's
            // single-byte charset while labelled UTF-8, and accented text arrives garbled.
            MimeMessageHelper helper = new MimeMessageHelper(message, true, StandardCharsets.UTF_8.name());
            helper.setFrom(emailConfig.getSenderEmail(), emailConfig.getSenderFullName());
            helper.setTo(recipients);
            setSubject(helper, message, subject);
            if (htmlBody == null) {
                helper.setText(body, false);
            } else {
                // multipart/alternative: mail apps show the formatted version, simple ones the text.
                helper.setText(body, htmlBody);
                if (inlineImage != null) {
                    // After setText, into the related part the HTML refers to through cid:.
                    helper.addInline(inlineImage.contentId(), inlineImage.fileName(),
                            new ByteArrayResource(inlineImage.bytes()), inlineImage.contentType());
                }
            }
            List<PreparedAttachment> attachmentSnapshots = addAttachments(helper, attachments, attachmentSnapshotPaths);
            message.saveChanges();
            ByteArrayOutputStream outputStream = new ByteArrayOutputStream();
            // Match SMTP's line endings before archiving, including plain-text bodies entered
            // with LF or CR. Bound the normalized bytes that will actually be transmitted.
            message.writeTo(new CRLFOutputStream(
                    new BoundedEmailOutputStream(outputStream, MAX_PREPARED_MESSAGE_BYTES)));
            preparedAttachments = attachmentSnapshots;
            preparedAttachmentSnapshots = List.copyOf(attachmentSnapshotPaths);
            preparedMessage = message;
            return outputStream.toByteArray();
        } catch (SecurityException | EmailSendingException e) {
            deleteAttachmentSnapshots(attachmentSnapshotPaths);
            throw e;
        } catch (Exception e) {
            deleteAttachmentSnapshots(attachmentSnapshotPaths);
            throw new EmailSendingException("The SMTP message could not be prepared.", e);
        }
    }

    /**
     * Sends the message previously finalized by {@link #prepareArtifactBytes()}.
     *
     * @throws EmailSendingException if the message has not been prepared or transport delivery fails
     * @throws SecurityException if the current user lacks the required "_email" write privilege
     * @since 2026-07-20
     */
    public void sendPrepared() throws EmailSendingException {
        try {
            assertEmailWritePrivilege();
            if (preparedMessage == null) {
                throw new EmailSendingException("SMTP message must be prepared before sending");
            }
            javaMailSender.send(preparedMessage);
        } catch (SecurityException | EmailSendingException e) {
            throw e;
        } catch (MailAuthenticationException | MailPreparationException e) {
            throw new EmailSendingException("SMTP failed before accepting the message.", e);
        } catch (Exception e) {
            Optional<Refusal> unsent = definitelyUnsent(e);
            if (unsent.isPresent()) {
                throw new EmailSendingException("SMTP failed before accepting the message.", e, unsent.get());
            }
            // A lost SMTP acknowledgement cannot prove non-delivery; do not invite a duplicate.
            throw new EmailSendingException(
                    "SMTP transport did not confirm whether the message was accepted.", e, true);
        } finally {
            discardPrepared();
        }
    }

    /**
     * Returns which address the server refused when the failure proves the message never left
     * ({@link Refusal#NONE} when no address was refused), or empty when it cannot be shown.
     */
    private Optional<Refusal> definitelyUnsent(Exception failure) {
        if (!(failure instanceof org.springframework.mail.MailSendException sendFailure)) {
            return Optional.empty();
        }
        // This sender dispatches exactly one message, and only four shapes prove it never left:
        // - connect time: Spring reports the same exception as both the top-level cause and that
        //   message's failure;
        // - refused at MAIL FROM: see isRefusedAtSender;
        // - refused at RCPT TO: see isRefusedAtRecipients;
        // - the DATA command itself refused, before any content: see isRefusedAtData.
        // Failures once the content has been sent have no top-level cause and are none of the
        // refusal shapes, and closing an accepted connection has no failed message; both stay
        // uncertain. Do not infer the stage from a TLS/timeout exception type or from remote
        // diagnostic text.
        Exception[] messageFailures = sendFailure.getMessageExceptions();
        if (messageFailures.length != 1) {
            return Optional.empty();
        }
        if (sendFailure.getCause() != null && messageFailures[0] == sendFailure.getCause()) {
            return Optional.of(Refusal.NONE);
        }
        if (isRefusedAtSender(messageFailures[0])) {
            SMTPSendFailedException refused = (SMTPSendFailedException) messageFailures[0];
            logSenderRefusal(refused);
            return Optional.of(refusesSenderAddress(refused.getReturnCode()) ? Refusal.SENDER : Refusal.NONE);
        }
        if (isRefusedAtRecipients(messageFailures[0])) {
            logRecipientRefusal((SendFailedException) messageFailures[0]);
            return Optional.of(Refusal.RECIPIENT);
        }
        if (isRefusedAtData(messageFailures[0])) {
            logDataRefusal((SMTPSendFailedException) messageFailures[0]);
            // Neither address was refused, so staff get no address-specific hint.
            return Optional.of(Refusal.NONE);
        }
        return Optional.empty();
    }

    /**
     * Recognises a failed MAIL FROM, for example a relay that will not send for the clinic's
     * domain. Angus sends MAIL FROM before any RCPT TO or DATA and on any reply other than 250,
     * including a dropped connection it reads as code -1, throws {@code SMTPSendFailedException}
     * carrying the command it sent, so no part of the message has been transmitted.
     *
     * <p>The signal is CARLOS's own command, not the server's text. The same exception class is
     * thrown after the message content (command {@code "."}), where acceptance cannot be ruled
     * out, so matching on the class alone would be wrong. Angus never lists a sent address in this exception; the check keeps a future
     * library change from turning a possibly delivered message into a definite failure.</p>
     */
    private static boolean isRefusedAtSender(Exception messageFailure) {
        if (!(messageFailure instanceof SMTPSendFailedException refused)) {
            return false;
        }
        String command = refused.getCommand();
        return command != null && command.startsWith(MAIL_FROM_COMMAND)
                && isEmpty(refused.getValidSentAddresses());
    }

    /**
     * Recognises the server refusing the DATA command itself, for example a temporary 451 or a
     * policy 554 after the recipients were accepted. Angus sends DATA, and on any reply other than
     * 354 ("start mail input"), including a dropped connection it reads as code -1, throws
     * {@code SMTPSendFailedException} carrying that command. The content is sent only after a 354.
     *
     * <p>The command is matched exactly. A failure after the content carries {@code "."} as its
     * command and may follow acceptance, so it must never match. BDAT (chunking) would send content
     * with the command; CARLOS does not enable it, and Angus reports its failures differently, but
     * the exact match keeps it out regardless. As at MAIL FROM, a listed sent address keeps the
     * outcome uncertain.</p>
     *
     * <p>Only an orderly close or an unreadable reply becomes code -1. A read error at DATA (a
     * timeout or reset), or a failure of the RSET Angus sends after the refusal, surfaces as a
     * plain {@code MessagingException} instead and stays uncertain.</p>
     */
    private static boolean isRefusedAtData(Exception messageFailure) {
        return messageFailure instanceof SMTPSendFailedException refused
                && DATA_COMMAND.equals(refused.getCommand())
                && isEmpty(refused.getValidSentAddresses());
    }

    /**
     * Recognises the server refusing recipients at RCPT TO (#3857). Spring reports that failure
     * with no top-level cause, so the connect-time shape misses it.
     *
     * <p>The signal is the mail library's own address accounting, not the server's text. When any
     * recipient is refused (5xx, or 4xx such as greylisting) and partial sends are off, which
     * {@link #applyAllOrNothingRecipients} pins, the transport resets the session before DATA and
     * throws exactly {@code SendFailedException}: no valid-sent address, and every address listed
     * as invalid or valid-but-unsent. The exact class matters. {@code SMTPSendFailedException} is
     * a subclass, and at the end of the content (command {@code "."}) a failure may follow
     * acceptance, so it must never match. Any valid-sent address likewise means a copy may have gone out.</p>
     */
    private static boolean isRefusedAtRecipients(Exception messageFailure) {
        if (messageFailure == null || messageFailure.getClass() != SendFailedException.class) {
            return false;
        }
        SendFailedException refused = (SendFailedException) messageFailure;
        return isEmpty(refused.getValidSentAddresses())
                && !(isEmpty(refused.getInvalidAddresses()) && isEmpty(refused.getValidUnsentAddresses()));
    }

    private static boolean isEmpty(Address[] addresses) {
        return addresses == null || addresses.length == 0;
    }

    /**
     * Logs why the server refused, for an operator telling a mistyped address (550) from a relay
     * or policy block (551/553/554) or a temporary refusal (4xx). Only counts and numeric reply
     * codes are logged: the addresses and the server's text can identify the patient.
     */
    private void logRecipientRefusal(SendFailedException refused) {
        // One SMTPAddressFailedException per refused RCPT, 5xx and 4xx alike. The invalid-address
        // list alone would miss temporary refusals, and valid-unsent also holds accepted addresses.
        Set<Integer> replyCodes = new TreeSet<>();
        int refusedRecipients = 0;
        Exception next = refused.getNextException();
        for (int depth = 0; next != null && depth < MAX_LOGGED_REFUSALS; depth++) {
            if (next instanceof SMTPAddressFailedException addressFailure) {
                refusedRecipients++;
                replyCodes.add(addressFailure.getReturnCode());
            }
            next = next instanceof MessagingException messaging ? messaging.getNextException() : null;
        }
        logger.warn("SMTP server refused the message at RCPT TO; refusedRecipients={}, replyCodes={}",
                refusedRecipients, replyCodes);
    }

    /**
     * Whether a failed MAIL FROM is the server refusing the sending address, which staff can act
     * on, rather than the server going away: 421 is "service closing" and -1 is Angus's code for
     * a dropped connection or an unreadable reply. Those are still definite failures.
     */
    private static boolean refusesSenderAddress(int replyCode) {
        return replyCode >= 400 && replyCode <= 599 && replyCode != 421;
    }

    /**
     * Logs the reply code for an operator telling a policy block (5xx) from a temporary refusal
     * (4xx) or a dropped connection (-1). Not the command or the server's text: both can carry an
     * address.
     */
    private void logSenderRefusal(SMTPSendFailedException refused) {
        logger.warn("SMTP server did not accept MAIL FROM; replyCode={}", refused.getReturnCode());
    }

    /** Logs only the reply code for a refused DATA command; the server's text can carry an address. */
    private void logDataRefusal(SMTPSendFailedException refused) {
        logger.warn("SMTP server did not accept DATA; replyCode={}", refused.getReturnCode());
    }

    /**
     * Releases any attachment snapshots held by a prepared message that will not be sent.
     */
    public void discardPrepared() {
        deleteAttachmentSnapshots(preparedAttachmentSnapshots);
        preparedAttachmentSnapshots = List.of();
        preparedAttachments = List.of();
        preparedMessage = null;
    }

    /**
     * Returns attachment metadata captured while preparing the current SMTP message.
     *
     * @return prepared attachment metadata, or an empty list when no message has been prepared
     * @since 2026-07-20
     */
    public List<PreparedAttachment> getPreparedAttachments() {
        return preparedAttachments;
    }

    // --- OutboundEmailTransport ---------------------------------------------------------------
    // send(), prepareArtifactBytes(), sendPrepared() and discardPrepared() above are the
    // interface methods directly; they carry no SMTP-specific aliases. Two public names for one
    // operation would let a caller -- or a mock -- bind to the name the archive path does not
    // use, which is the same class of silent divergence this interface exists to remove.

    @Override
    public String getArchiveArtifactType() {
        return OutboundEmailArchive.ARTIFACT_TYPE_SMTP_RFC822;
    }

    @Override
    public String getArchiveContentType() {
        return RFC822_CONTENT_TYPE;
    }

    @Override
    public String getArchiveFileName(EmailLog emailLog) {
        return "outbound-email-" + (emailLog != null ? emailLog.getId() : null) + ".eml";
    }

    /**
     * Derives archive attachment metadata from the MIME parts captured while preparing the
     * message, so the recorded hash and size describe the bytes actually attached rather than a
     * re-read of the source file, which could have changed underneath us.
     */
    @Override
    public List<OutboundEmailArchiveAttachmentDto> describePreparedAttachments() throws EmailSendingException {
        if (preparedMessage == null) {
            throw new EmailSendingException("SMTP message must be prepared before describing its attachments");
        }
        List<PreparedAttachment> snapshots = getPreparedAttachments();
        if (snapshots == null || snapshots.isEmpty()) {
            return List.of();
        }

        List<OutboundEmailArchiveAttachmentDto> attachmentDtos = new ArrayList<>();
        for (PreparedAttachment preparedAttachment : snapshots) {
            if (preparedAttachment == null || preparedAttachment.getAttachment() == null) {
                throw new EmailSendingException("Prepared attachment is required for archive metadata");
            }
            EmailAttachment attachment = preparedAttachment.getAttachment();
            OutboundEmailArchiveAttachmentDto attachmentDto = new OutboundEmailArchiveAttachmentDto();
            attachmentDto.setFileName(attachment.getFileName());
            attachmentDto.setContentType(preparedAttachment.getContentType());
            attachmentDto.setSha256Hash(preparedAttachment.getSha256Hash());
            attachmentDto.setByteSize(preparedAttachment.getByteSize());
            attachmentDto.setSourceDocumentType(attachment.getDocumentType() != null ? attachment.getDocumentType().name() : null);
            attachmentDto.setSourceDocumentId(attachment.getDocumentId());
            attachmentDtos.add(attachmentDto);
        }
        return attachmentDtos;
    }

    private void assertEmailWritePrivilege() {
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_email", SecurityInfoManager.WRITE, null)) {
            throw new SecurityException("missing required sec object (_email)");
        }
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
     * <p>All required fields are validated here, before any message bytes are built. An
     * archive-first caller writes a durable eDoc artifact between preparation and transport, so a
     * configuration that could never have sent must fail before that artifact exists rather than
     * after.</p>
     *
     * @param emailConfig EmailConfig the email configuration containing JSON-encoded SMTP settings
     * @return JavaMailSender configured mail sender instance ready for message transmission
     * @throws EmailSendingException if the configuration JSON is invalid or missing required fields
     */
    protected JavaMailSender createTLSMailSender(EmailConfig emailConfig) throws EmailSendingException {
        JavaMailSenderImpl mailSender = new JavaMailSenderImpl();
        JsonNode jsonNode = parseConfig(emailConfig);
        String host = requiredText(jsonNode, "host", emailConfig).trim();
        String port = requiredText(jsonNode, "port", emailConfig).trim();
        String username = requiredText(jsonNode, "username", emailConfig).trim();
        // Decrypt the at-rest credential only here, at send time. Legacy plaintext passwords
        // pass through unchanged during the migration window. Missing or blank passwords fail
        // before an archive is created for this authenticated transport.
        JsonNode passwordNode = jsonNode.get("password");
        if (passwordNode != null && !passwordNode.isNull() && !passwordNode.isValueNode()) {
            throw invalidConfiguration(emailConfig);
        }
        String password = (passwordNode != null && !passwordNode.isNull())
                ? EmailConfigSecrets.decryptSecret(passwordNode.asText())
                : null;

        if (password == null || password.isBlank()) {
            throw invalidConfiguration(emailConfig);
        }
        mailSender.setHost(host);
        mailSender.setPort(parsePort(port, invalidConfiguration(emailConfig).getMessage()));
        mailSender.setUsername(username);
        mailSender.setPassword(password);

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

        applySmtpTimeouts(properties);
        applyAllOrNothingRecipients(properties);
        mailSender.setJavaMailProperties(properties);
        return mailSender;
    }

    /** Parses active SMTP configuration without retaining credential-bearing parser errors. */
    protected JsonNode parseConfig(EmailConfig emailConfig) throws EmailSendingException {
        String configJson = emailConfig != null ? emailConfig.getConfigDetailsJson() : null;
        if (configJson == null || configJson.isBlank()) {
            throw invalidConfiguration(emailConfig);
        }
        try {
            JsonNode config = OBJECT_MAPPER.readTree(configJson);
            if (config == null || !config.isObject()) {
                throw invalidConfiguration(emailConfig);
            }
            return config;
        } catch (IOException e) {
            // Do not retain a Jackson cause: parse exceptions may include fragments of the config
            // JSON, which contains the credential this change is intended to protect.
            throw invalidConfiguration(emailConfig);
        }
    }

    protected String requiredText(JsonNode config, String field, EmailConfig emailConfig)
            throws EmailSendingException {
        JsonNode value = config.get(field);
        if (value == null || value.isNull() || value.asText().isBlank()) {
            throw invalidConfiguration(emailConfig);
        }
        return value.asText();
    }

    protected EmailSendingException invalidConfiguration(EmailConfig emailConfig) {
        String senderEmail = emailConfig != null ? emailConfig.getSenderEmail() : "unknown";
        return new EmailSendingException("Invalid credentials configured for " + senderEmail);
    }

    /**
     * Pins the transport to all-or-nothing recipients: one refused recipient means nobody is sent
     * the message, which is the behaviour {@link #isRefusedAtRecipients} reports as FAILED. With
     * partial sends on, the other recipients would receive it. The exact-class check there does
     * not depend on this pin; the pin keeps the delivery behaviour from changing silently.
     * {@code reportsuccess} is pinned off too: with it on, Angus throws a
     * {@code SendFailedException} even after a successful send, so every delivered email would be
     * recorded as unconfirmed.
     */
    static void applyAllOrNothingRecipients(Properties properties) {
        properties.put("mail.smtp.sendpartial", "false");
        properties.put("mail.smtp.reportsuccess", "false");
    }

    static void applySmtpTimeouts(Properties properties) {
        properties.put("mail.smtp.connectiontimeout",
                String.valueOf(SMTP_CONNECTION_TIMEOUT_MILLIS));
        properties.put("mail.smtp.timeout", String.valueOf(SMTP_IO_TIMEOUT_MILLIS));
        properties.put("mail.smtp.writetimeout", String.valueOf(SMTP_IO_TIMEOUT_MILLIS));
    }

    /**
     * Parses the configured SMTP port, failing closed on a non-numeric or out-of-range value.
     *
     * @param port configured port value
     * @param invalidCredentialsMessage PHI-free failure message reused across all validation paths
     * @return the parsed port
     * @throws EmailSendingException if the port is not a valid TCP port number
     */
    protected int parsePort(String port, String invalidCredentialsMessage) throws EmailSendingException {
        try {
            int parsedPort = Integer.parseInt(port);
            if (parsedPort < 1 || parsedPort > 65535) {
                throw new EmailSendingException(invalidCredentialsMessage);
            }
            return parsedPort;
        } catch (NumberFormatException e) {
            // No cause: report the sanitized message only, never the parser exception or the
            // stored configuration value it would quote (release #3929 transport-config hardening).
            throw new EmailSendingException(invalidCredentialsMessage);
        }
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
    private List<PreparedAttachment> addAttachments(MimeMessageHelper helper,
                                                     List<EmailAttachment> attachments,
                                                     List<Path> attachmentSnapshotPaths) throws MessagingException, IOException {
        if (attachments == null || attachments.isEmpty()) {
            return List.of();
        }

        List<PreparedAttachment> attachmentSnapshots = new ArrayList<>();
        long remainingAttachmentBytes = MAX_PREPARED_MESSAGE_BYTES;
        for (EmailAttachment attachment : attachments) {
            if (attachment == null || attachment.getFilePath() == null) {
                throw new MessagingException("Email attachment path is required");
            }
            if (attachment.getFileName() == null || attachment.getFileName().isBlank()) {
                throw new MessagingException("Email attachment file name is required");
            }

            Path attachmentPath = PathValidationUtils.resolveTrustedPath(new File(attachment.getFilePath())).toPath();
            String contentType = resolveAttachmentContentType(helper, attachment, attachmentPath);
            Path attachmentSnapshot = nioFileManager.createManagedTempFile(
                    "carlos-smtp-attachment-", ".snapshot");
            // Register before copying so any checked or unchecked preparation failure cleans up.
            attachmentSnapshotPaths.add(attachmentSnapshot);
            try (InputStream source = Files.newInputStream(attachmentPath);
                    OutputStream target = new BoundedEmailOutputStream(Files.newOutputStream(attachmentSnapshot),
                            remainingAttachmentBytes)) {
                // Preserve the managed file's owner-only permissions: replacing it copies source permissions.
                source.transferTo(target);
            }
            long byteSize = Files.size(attachmentSnapshot);
            remainingAttachmentBytes -= byteSize;
            String sha256Hash = sha256Hex(attachmentSnapshot);
            helper.addAttachment(attachment.getFileName(), new FileSystemResource(attachmentSnapshot), contentType);
            attachmentSnapshots.add(new PreparedAttachment(attachment, contentType, sha256Hash, byteSize));
        }
        return List.copyOf(attachmentSnapshots);
    }

    private void deleteAttachmentSnapshots(List<Path> snapshotPaths) {
        for (Path snapshotPath : snapshotPaths) {
            try {
                Files.deleteIfExists(snapshotPath);
            } catch (IOException | RuntimeException e) {
                logger.warn("Unable to delete prepared SMTP attachment snapshot; causeType={}",
                        e.getClass().getSimpleName());
            }
        }
    }

    private String resolveAttachmentContentType(MimeMessageHelper helper, EmailAttachment attachment, Path attachmentPath) {
        String fileName = attachment.getFileName();
        String contentType = null;
        if (fileName != null && !fileName.isBlank()) {
            contentType = helper.getFileTypeMap().getContentType(fileName);
        }

        if (isBlankOrDefaultContentType(contentType)) {
            try {
                contentType = Files.probeContentType(attachmentPath);
            } catch (IOException ignored) {
                // MIME probing is optional; filename detection and octet-stream remain available.
            }
        }

        if (isBlankOrDefaultContentType(contentType) && attachmentPath.getFileName() != null) {
            contentType = URLConnection.guessContentTypeFromName(attachmentPath.getFileName().toString());
        }

        return contentType != null && !contentType.isBlank() ? contentType : DEFAULT_ATTACHMENT_CONTENT_TYPE;
    }

    private boolean isBlankOrDefaultContentType(String contentType) {
        return contentType == null || contentType.isBlank() || DEFAULT_ATTACHMENT_CONTENT_TYPE.equals(contentType);
    }

    private String sha256Hex(Path path) throws IOException {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            try (InputStream inputStream = Files.newInputStream(path)) {
                byte[] buffer = new byte[8192];
                int bytesRead;
                while ((bytesRead = inputStream.read(buffer)) != -1) {
                    digest.update(buffer, 0, bytesRead);
                }
            }
            return HEX_FORMAT.formatHex(digest.digest());
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 digest is unavailable", e);
        }
    }

}
