package io.github.carlos_emr.carlos.commn.model;

import io.github.carlos_emr.carlos.commn.model.converter.EmailLogChartDisplayOptionConverter;
import io.github.carlos_emr.carlos.commn.model.converter.EmailLogConsentStatusConverter;
import io.github.carlos_emr.carlos.commn.model.converter.EmailLogStatusConverter;
import io.github.carlos_emr.carlos.commn.model.converter.EmailLogTransactionTypeConverter;
import jakarta.persistence.*;

import java.nio.charset.StandardCharsets;

import org.apache.commons.codec.binary.Base64;

import java.util.Date;
import java.util.List;

/**
 * Entity representing an email communication log in the healthcare system.
 * 
 * <p>This class tracks all email communications sent through the OpenO EMR system,
 * including clinical communications, patient correspondence, consultation requests,
 * and other healthcare-related notifications. It provides comprehensive audit trail
 * capabilities for regulatory compliance (HIPAA/PIPEDA) and supports encrypted
 * messaging for protected health information (PHI).</p>
 * 
 * <p>Key features:</p>
 * <ul>
 *   <li>Base64-encoded storage of email body and encrypted messages for security</li>
 *   <li>Support for multiple transaction types (eForm, consultation, tickler, direct)</li>
 *   <li>Attachment management with encryption support</li>
 *   <li>Status tracking (pending, success, failed, resolved) for delivery monitoring</li>
 *   <li>Patient and provider associations for clinical context</li>
 *   <li>Chart display options for clinical note integration</li>
 *   <li>Password-protected encrypted messages with password clues</li>
 * </ul>
 * 
 * <p>The email body and encrypted messages are stored as Base64-encoded byte arrays
 * to ensure proper handling of special characters and to maintain data integrity
 * across different character encodings.</p>
 * 
 * @see EmailConfig Email configuration settings for SMTP/API providers
 * @see EmailAttachment File attachments associated with email logs
 * @see Demographic Patient demographic information
 * @see Provider Healthcare provider information
 * @since 2026-01-14
 */
@Entity
@Table(name = "emailLog")
public class EmailLog extends AbstractModel<Integer> implements Comparable<EmailLog> {

    /** Body retained after a portal invitation send finishes; the activation code is discarded. */
    /** What a sent myCarlos device code email keeps instead of its body (mycarlos#141). */
    public static final String MYCARLOS_CODE_BODY_FORGOTTEN =
            "This myCarlos device code is not kept by CARLOS. A new code is sent when the patient asks again from the myCarlos app.";

    public static final String PORTAL_INVITE_BODY_FORGOTTEN =
            "This invitation's code is not kept by CARLOS. Resend the invitation to issue a new code.";

    /**
     * Enumeration of possible email delivery statuses.
     * Used for tracking the lifecycle and delivery state of email communications.
     */
    public enum EmailStatus {
        /**
         * Delivery outcome is unconfirmed: the log row exists but transport completion was not
         * recorded.
         *
         * <p>The initial state of every send. It exists so an interrupted send is not recorded as
         * a failed one -- if the status write after transport never lands, the row stays PENDING
         * rather than claiming a delivered message failed, which previously invited an admin to
         * resend and deliver the patient a duplicate.</p>
         *
         * <p>A row stuck in PENDING can be reviewed by an admin after the active-send guard period
         * and marked RESOLVED. It is deliberately not aged out automatically: a sweep would have
         * to guess whether the message reached the patient, and only a human can establish that.</p>
         *
         * @since 2026-08-20
         */
        PENDING("admin.manageEmails.pending"),
        /** Delivery was unconfirmed in the release-line mailer. Existing log rows keep this state. */
        UNCONFIRMED("admin.manageEmails.unconfirmed"),
        /**
         * The configured transport accepted the send without a synchronous error.
         *
         * <p>Acceptance is not delivery: a relay or API can still bounce or drop the message, and
         * nothing writes that back. User-facing views therefore label this status "Accepted by
         * mail server" rather than presenting it as a completed send (issue #3834).</p>
         */
        SUCCESS("admin.manageEmails.acceptedByMailServer"),
        /** Email failed to send due to an error */
        FAILED("admin.manageEmails.failed"),
        /** A failed or unconfirmed email was manually reviewed and resolved */
        RESOLVED("admin.manageEmails.resolved"),
        /** Email was blocked before transmission by a compliance control */
        BLOCKED("admin.manageEmails.blocked");

        private final String messageKey;

        EmailStatus(String messageKey) {
            this.messageKey = messageKey;
        }

        /**
         * @return the resource-bundle key for the status tag shown to staff; the stored value and
         *         the Manage Emails filter value stay the enum name
         */
        public String getMessageKey() {
            return messageKey;
        }
    }

    /**
     * Enumeration of the patient email consent state evaluated at send time.
     */
    public enum EmailConsentStatus {
        /** Patient has explicitly opted in to email communication */
        OPT_IN("email.consent.status.optIn"),
        /** Patient has explicitly opted out of email communication */
        OPT_OUT("email.consent.status.optOut"),
        /** Explicit consent is not established; a documented confirmation is required */
        UNKNOWN("email.consent.status.unknown"),
        /** Email consent tracking is not configured with an active consent type */
        NOT_CONFIGURED("email.consent.status.notConfigured");

        private final String messageKey;

        EmailConsentStatus(String messageKey) {
            this.messageKey = messageKey;
        }

        /** @return the resource-bundle key for the user-facing consent-state label */
        public String getMessageKey() {
            return messageKey;
        }
    }

    /**
     * Enumeration defining how email content should be displayed in patient charts.
     * Controls integration of email correspondence into clinical documentation.
     */
    public enum ChartDisplayOption {
        /** Do not add email content as a clinical note in the patient chart */
        WITHOUT_NOTE("doNotAddAsNote"),
        /** Add the complete email content as a clinical note in the patient chart */
        WITH_FULL_NOTE("addFullNote");

        private final String value;

        ChartDisplayOption(String value) {
            this.value = value;
        }

        /**
         * Gets the string value associated with this chart display option.
         * 
         * @return String the configuration value for this display option
         */
        public String getValue() {
            return value;
        }
    }

    /**
     * Enumeration of transaction types that can generate email communications.
     * Identifies the source workflow or feature that initiated the email.
     */
    public enum TransactionType {
        /** Email originated from an electronic form (eForm) submission */
        EFORM,
        /** Email related to a consultation request or referral */
        CONSULTATION,
        /** Email generated from a tickler or reminder notification */
        TICKLER,
        /** Direct email communication not tied to a specific transaction type */
        DIRECT,
        /**
         * A patient portal invitation sent by the invite delivery workflow. Deliberately absent from
         * {@code EmailData.parseTransactionType}, so a compose request cannot claim to be an invitation.
         */
        PORTAL_INVITE,
        /**
         * The code that approves a patient's new myCarlos device (clinic code v1, mycarlos#141), sent by
         * the device-code job. Its body is cleared once sent, and it is absent from
         * {@code EmailData.parseTransactionType} like {@link #PORTAL_INVITE}.
         */
        MYCARLOS_CODE,
        /**
         * An appointment reminder sent by the reminder job as the system provider (#5887). Exactly 20
         * characters, the width of {@code emailLog.transactionType}. Absent from
         * {@code EmailData.parseTransactionType}, like {@link #PORTAL_INVITE}.
         */
        APPOINTMENT_REMINDER
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    private String fromEmail;

    private String toEmail;

    private String subject;

    @Lob
    @Column(columnDefinition = "BLOB")
    private byte[] body;

    /**
     * Text sent below the body (issue #3981). Kept apart from {@link #body} because the chart
     * note is built from the body, and the footer is never charted.
     */
    @Lob
    @Column(columnDefinition = "BLOB")
    private byte[] footer;

    @Convert(converter = EmailLogStatusConverter.class)
    private EmailStatus status;

    private String errorMessage;

    /** Durable portal lifecycle; SMTP acceptance and portal publication are separate operations. */
    public enum PortalDeliveryState {
        PREPARING, READY, SENDING, SENT, PUBLISHED, REVOKE_PENDING, REVOKED
    }

    @Enumerated(EnumType.STRING)
    @Column(length = 32)
    private PortalDeliveryState portalDeliveryState;
    @Column(length = 64)
    private String portalSourceReference;
    private Long portalSecretId;
    @Column(length = 512)
    private String portalOrigin;
    @Column(length = 64)
    private String portalClinicId;

    public PortalDeliveryState getPortalDeliveryState() { return portalDeliveryState; }

    /**
     * True when portal password delivery for this email is not finished: the password is neither
     * published nor revoked, or the transport status was never recorded. Such an email belongs on
     * the recovery page, never back in the resend flow.
     */
    public boolean isPortalDeliveryUnresolved() {
        if (portalDeliveryState == null) {
            return false;
        }
        if (status == EmailStatus.PENDING) {
            return true;
        }
        // A published password for a failed email, or a revoked one for a delivered email, is a
        // contradiction staff must see, not a finished delivery.
        if (portalDeliveryState == PortalDeliveryState.PUBLISHED) {
            return status == EmailStatus.FAILED;
        }
        if (portalDeliveryState == PortalDeliveryState.REVOKED) {
            return status == EmailStatus.SUCCESS;
        }
        return true;
    }
    public void setPortalDeliveryState(PortalDeliveryState value) { portalDeliveryState = value; }
    public String getPortalSourceReference() { return portalSourceReference; }
    public void setPortalSourceReference(String value) { portalSourceReference = value; }
    public Long getPortalSecretId() { return portalSecretId; }
    public void setPortalSecretId(Long value) { portalSecretId = value; }
    public String getPortalOrigin() { return portalOrigin; }
    public void setPortalOrigin(String value) { portalOrigin = value; }
    public String getPortalClinicId() { return portalClinicId; }
    public void setPortalClinicId(String value) { portalClinicId = value; }


    @Temporal(TemporalType.TIMESTAMP)
    private Date timestamp = new Date();

    @Lob
    @Column(columnDefinition = "BLOB")
    private byte[] encryptedMessage;

    private String password;

    private String passwordClue;

    private boolean isEncrypted;

    private boolean isAttachmentEncrypted;

    @Convert(converter = EmailLogChartDisplayOptionConverter.class)
    private ChartDisplayOption chartDisplayOption;

    @Lob
    @Column(columnDefinition = "BLOB")
    private byte[] internalComment;

    @Convert(converter = EmailLogTransactionTypeConverter.class)
    private TransactionType transactionType;

    private String additionalParams;

    @Convert(converter = EmailLogConsentStatusConverter.class)
    private EmailConsentStatus consentStatus;

    private Integer consentId;

    @Temporal(TemporalType.TIMESTAMP)
    private Date consentLastUpdateDate;

    private boolean consentOverride;

    private String consentOverrideReason;

    @ManyToOne
    @JoinColumn(name = "DemographicNo")
    private Demographic demographic;

    @ManyToOne
    @JoinColumn(name = "ProviderNo")
    private Provider provider;

    @ManyToOne
    @JoinColumn(name = "configId")
    private EmailConfig emailConfig;

    @OneToMany(mappedBy = "emailLog", fetch = FetchType.EAGER, cascade = {CascadeType.PERSIST, CascadeType.MERGE})
    private List<EmailAttachment> emailAttachments;

    /**
     * Default constructor for JPA entity instantiation.
     */
    public EmailLog() {
    }

    /**
     * Constructs a new EmailLog with essential email details.
     * The email body is automatically Base64-encoded for secure storage.
     * 
     * @param emailConfig EmailConfig the email configuration used to send this email
     * @param fromEmail String the sender's email address
     * @param toEmail String[] array of recipient email addresses
     * @param subject String the email subject line
     * @param body String the email message body (will be Base64-encoded)
     * @param status EmailStatus the initial delivery status of the email
     */
    public EmailLog(EmailConfig emailConfig, String fromEmail, String[] toEmail, String subject, String body, EmailStatus status) {
        this.emailConfig = emailConfig;
        this.fromEmail = fromEmail;
        this.toEmail = toEmail != null ? String.join(";", toEmail) : "";
        this.subject = subject;
        this.body = body == null ? null : Base64.encodeBase64(body.getBytes(StandardCharsets.UTF_8));
        this.status = status;
        this.timestamp = new Date();
    }

    /**
     * Gets the unique identifier for this email log entry.
     * 
     * @return Integer the email log ID
     */
    public Integer getId() {
        return id;
    }

    /**
     * Gets the email configuration used to send this email.
     * 
     * @return EmailConfig the email configuration containing SMTP/API settings
     */
    public EmailConfig getEmailConfig() {
        return emailConfig;
    }

    /**
     * Sets the email configuration for this email log.
     * 
     * @param emailConfig EmailConfig the email configuration to associate with this log
     */
    public void setEmailConfig(EmailConfig emailConfig) {
        this.emailConfig = emailConfig;
    }

    /**
     * Gets the sender's email address.
     * 
     * @return String the from email address
     */
    public String getFromEmail() {
        return fromEmail;
    }

    /**
     * Sets the sender's email address.
     * 
     * @param fromEmail String the from email address
     */
    public void setFromEmail(String fromEmail) {
        this.fromEmail = fromEmail;
    }

    /**
     * Gets the recipient email addresses as an array.
     * Multiple recipients are stored internally as semicolon-separated values
     * and returned as an array.
     * 
     * @return String[] array of recipient email addresses
     */
    public String[] getToEmail() {
        // Null-safe: a legacy row (or a not-yet-populated entity) can have a NULL toEmail column,
        // and the constructor/setter coalesce a null/empty recipient list to "". Both cases return
        // an empty array rather than NPEing in the getter or handing callers (Manage Emails view,
        // EmailNoteUtil) a stray one-element [""] from "".split(";").
        return (toEmail == null || toEmail.isEmpty()) ? new String[0] : toEmail.split(";");
    }

    /**
     * Sets the recipient email addresses.
     * Multiple recipients are joined with semicolons for storage.
     * 
     * @param toEmail String[] array of recipient email addresses
     */
    public void setToEmail(String[] toEmail) {
        this.toEmail = toEmail != null ? String.join(";", toEmail) : "";
    }

    /**
     * Gets the email subject line.
     * 
     * @return String the email subject
     */
    public String getSubject() {
        return subject;
    }

    /**
     * Sets the email subject line.
     * 
     * @param subject String the email subject
     */
    public void setSubject(String subject) {
        this.subject = subject;
    }

    /**
     * Gets the email body content.
     * The body is stored as Base64-encoded bytes and automatically decoded when retrieved.
     * 
     * @return String the decoded email body content, or empty when the stored value is null
     */
    public String getBody() {
        return decodeBlob(body);
    }

    /**
     * Sets the email body content.
     * The body is automatically Base64-encoded before storage.
     * 
     * @param body String the email body content to encode and store
     */
    public void setBody(String body) {
        this.body = body == null ? null : Base64.encodeBase64(body.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * Gets the footer sent below the body. Stored Base64-encoded like the body.
     *
     * @return String the decoded footer, or empty for a row written before the footer existed
     * @since 2026-09-29
     */
    public String getFooter() {
        return footer == null ? "" : new String(Base64.decodeBase64(footer), StandardCharsets.UTF_8);
    }

    /**
     * Sets the footer sent below the body. It is Base64-encoded before storage.
     *
     * @param footer String the footer to encode and store
     * @since 2026-09-29
     */
    public void setFooter(String footer) {
        this.footer = footer == null ? null : Base64.encodeBase64(footer.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * Gets the current delivery status of the email.
     * 
     * @return EmailStatus the email delivery status (PENDING, SUCCESS, FAILED, or RESOLVED)
     */
    public EmailStatus getStatus() {
        return status;
    }

    /**
     * Sets the delivery status of the email.
     * 
     * @param status EmailStatus the email delivery status
     */
    public void setStatus(EmailStatus status) {
        this.status = status;
    }

    /**
     * Gets the delivery-status detail message.
     * 
     * @return String the pending-delivery or failure detail, or null if no detail was recorded
     */
    public String getErrorMessage() {
        return errorMessage;
    }

    /**
     * Sets the delivery-status detail message.
     * 
     * @param errorMessage String describing an unconfirmed or failed delivery
     */
    public void setErrorMessage(String errorMessage) {
        this.errorMessage = errorMessage;
    }

    /**
     * Gets the timestamp when this email log entry was created.
     * 
     * @return Date the creation timestamp
     */
    public Date getTimestamp() {
        return timestamp;
    }

    /**
     * Sets the timestamp for this email log entry.
     * 
     * @param timestamp Date the timestamp to set
     */
    public void setTimestamp(Date timestamp) {
        this.timestamp = timestamp;
    }

    /**
     * Gets the encrypted message content.
     * The encrypted message is stored as Base64-encoded bytes and automatically decoded.
     * 
     * @return String the decoded encrypted message content, or empty when the stored value is null
     */
    public String getEncryptedMessage() {
        return decodeBlob(encryptedMessage);
    }

    /**
     * Sets the encrypted message content.
     * The message is automatically Base64-encoded before storage.
     * 
     * @param encryptedMessage String the encrypted message content to encode and store
     */
    public void setEncryptedMessage(String encryptedMessage) {
        this.encryptedMessage = encryptedMessage == null ? null : Base64.encodeBase64(encryptedMessage.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * Gets the password used for message encryption.
     * 
     * @return String the encryption password
     */
    public String getPassword() {
        return password;
    }

    /**
     * Sets the password for message encryption.
     * 
     * @param password String the password to use for encryption
     */
    public void setPassword(String password) {
        this.password = password;
    }

    /**
     * Gets the password hint/clue for encrypted messages.
     * Helps recipients remember the password without storing it directly.
     * 
     * @return String the password clue
     */
    public String getPasswordClue() {
        return passwordClue;
    }

    /**
     * Sets the password hint/clue for encrypted messages.
     * 
     * @param passwordClue String the password clue to help recipients
     */
    public void setPasswordClue(String passwordClue) {
        this.passwordClue = passwordClue;
    }

    /**
     * Checks if the email message is encrypted.
     * 
     * @return boolean true if the message content is encrypted, false otherwise
     */
    public boolean getIsEncrypted() {
        return isEncrypted;
    }

    /**
     * Sets whether the email message is encrypted.
     * 
     * @param isEncrypted boolean true to mark the message as encrypted
     */
    public void setIsEncrypted(boolean isEncrypted) {
        this.isEncrypted = isEncrypted;
    }

    /**
     * Checks if email attachments are encrypted.
     * 
     * @return boolean true if attachments are encrypted, false otherwise
     */
    public boolean getIsAttachmentEncrypted() {
        return isAttachmentEncrypted;
    }

    /**
     * Sets whether email attachments are encrypted.
     * 
     * @param isAttachmentEncrypted boolean true to mark attachments as encrypted
     */
    public void setIsAttachmentEncrypted(boolean isAttachmentEncrypted) {
        this.isAttachmentEncrypted = isAttachmentEncrypted;
    }

    /**
     * Gets the chart display option for this email.
     * Determines how/if this email should be added to the patient's clinical chart.
     * 
     * @return ChartDisplayOption the chart display setting
     */
    public ChartDisplayOption getChartDisplayOption() {
        return chartDisplayOption;
    }

    /**
     * Sets the chart display option for this email.
     * 
     * @param chartDisplayOption ChartDisplayOption the chart display setting
     */
    public void setChartDisplayOption(ChartDisplayOption chartDisplayOption) {
        this.chartDisplayOption = chartDisplayOption;
    }

    /**
     * Gets the internal comment for this email log.
     * Internal comments are stored as Base64-encoded bytes and automatically decoded.
     * Used for staff notes that are not part of the clinical record.
     * 
     * @return String the decoded internal comment, or empty when the stored value is null
     */
    public String getInternalComment() {
        return decodeBlob(internalComment);
    }

    /**
     * Sets the internal comment for this email log.
     * The comment is automatically Base64-encoded before storage.
     * 
     * @param internalComment String the internal comment to encode and store
     */
    public void setInternalComment(String internalComment) {
        this.internalComment = internalComment == null ? null : Base64.encodeBase64(internalComment.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * Gets the transaction type that generated this email.
     * 
     * @return TransactionType the source transaction type (EFORM, CONSULTATION, TICKLER, or DIRECT)
     */
    public TransactionType getTransactionType() {
        return transactionType;
    }

    /**
     * Sets the transaction type that generated this email.
     * 
     * @param transactionType TransactionType the source transaction type
     */
    public void setTransactionType(TransactionType transactionType) {
        this.transactionType = transactionType;
    }

    /**
     * Gets the patient demographic associated with this email.
     * Links the email to a specific patient record when applicable.
     * 
     * @return Demographic the patient demographic record, or null if not patient-specific
     */
    public Demographic getDemographic() {
        return demographic;
    }

    /**
     * Sets the patient demographic associated with this email.
     * 
     * @param demographic Demographic the patient demographic record
     */
    public void setDemographic(Demographic demographic) {
        this.demographic = demographic;
    }

    /**
     * Gets the healthcare provider associated with this email.
     * Identifies the provider who sent or is responsible for the email.
     * 
     * @return Provider the healthcare provider record, or null if not provider-specific
     */
    public Provider getProvider() {
        return provider;
    }

    /**
     * Sets the healthcare provider associated with this email.
     * 
     * @param provider Provider the healthcare provider record
     */
    public void setProvider(Provider provider) {
        this.provider = provider;
    }

    /**
     * Gets additional parameters as a string.
     * Used for storing transaction-type-specific metadata or custom parameters.
     * 
     * @return String the additional parameters
     */
    public String getAdditionalParams() {
        return additionalParams;
    }

    /**
     * Sets additional parameters for this email log.
     * 
     * @param additionalParams String the additional parameters to store
     */
    public void setAdditionalParams(String additionalParams) {
        this.additionalParams = additionalParams;
    }

    /** @return the patient consent state captured when this send was attempted */
    public EmailConsentStatus getConsentStatus() {
        return consentStatus;
    }

    /** @param consentStatus the patient consent state captured for this send attempt */
    public void setConsentStatus(EmailConsentStatus consentStatus) {
        this.consentStatus = consentStatus;
    }

    /** @return the source consent-record identifier, or {@code null} when no record exists */
    public Integer getConsentId() {
        return consentId;
    }

    /** @param consentId the source consent-record identifier, or {@code null} */
    public void setConsentId(Integer consentId) {
        this.consentId = consentId;
    }

    /** @return a defensive copy of the source consent record's update time */
    public Date getConsentLastUpdateDate() {
        return consentLastUpdateDate != null ? new Date(consentLastUpdateDate.getTime()) : null;
    }

    /** @param consentLastUpdateDate source consent update time, defensively copied */
    public void setConsentLastUpdateDate(Date consentLastUpdateDate) {
        this.consentLastUpdateDate = consentLastUpdateDate != null ? new Date(consentLastUpdateDate.getTime()) : null;
    }

    /** @return whether an unknown-consent send was permitted by a documented override */
    public boolean getConsentOverride() {
        return consentOverride;
    }

    /** @param consentOverride whether a documented unknown-consent override was applied */
    public void setConsentOverride(boolean consentOverride) {
        this.consentOverride = consentOverride;
    }

    /** @return the persisted override reason, or {@code null} when no override was applied */
    public String getConsentOverrideReason() {
        return consentOverrideReason;
    }

    /** @param consentOverrideReason the override reason to persist */
    public void setConsentOverrideReason(String consentOverrideReason) {
        this.consentOverrideReason = consentOverrideReason;
    }

    /**
     * Gets the list of file attachments associated with this email.
     * 
     * @return List&lt;EmailAttachment&gt; the list of email attachments
     */
    public List<EmailAttachment> getEmailAttachments() {
        return emailAttachments;
    }

    /**
     * Sets the list of file attachments for this email.
     * 
     * @param emailAttachments List&lt;EmailAttachment&gt; the list of attachments to associate
     */
    public void setEmailAttachments(List<EmailAttachment> emailAttachments) {
        this.emailAttachments = emailAttachments;
    }

    /**
     * Compares this email log to another based on timestamp.
     * Enables chronological sorting of email logs.
     * 
     * @param other EmailLog the email log to compare to
     * @return int negative if this is earlier, positive if later, zero if equal
     */
    @Override
    public int compareTo(EmailLog other) {
        // Compare based on the timestamp
        return this.timestamp.compareTo(other.timestamp);
    }

    /**
     * Decodes a Base64 BLOB column. The columns are nullable, and rows written outside this
     * entity (a legacy or adopted database, an import) can hold NULL, which would otherwise throw
     * and turn a resend or view of that email into a 500. NULL reads as empty text.
     */
    private static String decodeBlob(byte[] stored) {
        if (stored == null) {
            return "";
        }
        return new String(Base64.decodeBase64(stored), StandardCharsets.UTF_8);
    }
}
