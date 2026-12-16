package io.github.carlos_emr.carlos.sms.model;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.commn.model.AbstractModel;
import io.github.carlos_emr.carlos.sms.SmsConsentStatus;
import io.github.carlos_emr.carlos.sms.SmsDirection;
import io.github.carlos_emr.carlos.sms.SmsProviderErrorCode;
import io.github.carlos_emr.carlos.sms.SmsProviderType;
import io.github.carlos_emr.carlos.sms.SmsRecipientPhoneType;
import io.github.carlos_emr.carlos.sms.SmsStatus;
import io.github.carlos_emr.carlos.sms.SmsMessagePurpose;
import io.github.carlos_emr.carlos.sms.command.SmsSendCommand;
import io.github.carlos_emr.carlos.sms.dto.SmsConsentDecisionDto;
import io.github.carlos_emr.carlos.sms.dto.SmsDeliveryWebhookDto;
import io.github.carlos_emr.carlos.sms.dto.SmsInboundWebhookDto;
import io.github.carlos_emr.carlos.sms.dto.SmsProviderSendResultDto;
import io.github.carlos_emr.carlos.sms.support.SmsAuditRedactor;
import io.github.carlos_emr.carlos.sms.support.SmsPhoneNumbers;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Lob;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.Temporal;
import jakarta.persistence.TemporalType;
import jakarta.persistence.UniqueConstraint;
import jakarta.persistence.Version;

import java.util.Date;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.TreeMap;

@Entity
@Table(
        name = "sms_transaction",
        uniqueConstraints = {
                // Mirrors sms_transaction_provider_message_uidx in the migration: one row per SMS-provider message id
                // so retried/redelivered webhooks reconcile onto the existing row instead of duplicating it.
                @UniqueConstraint(
                        name = "sms_transaction_provider_message_uidx",
                        columnNames = {"provider_type", "provider_message_id"}
                ),
                // The CARLOS client reference is known before provider send, so early delivery webhooks can
                // reconcile to the outbound row even before provider_message_id is written back.
                @UniqueConstraint(
                        name = "sms_transaction_client_reference_uidx",
                        columnNames = {"provider_type", "client_reference_id"}
                )
        }
)
public class SmsTransaction extends AbstractModel<Long> {
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();
    private static final int MAX_PHONE_LENGTH = 32;
    private static final int MAX_REQUESTED_BY_HEALTHCARE_PROVIDER_NO_LENGTH = 16;
    private static final int MAX_PROVIDER_MESSAGE_ID_LENGTH = 128;
    private static final int MAX_CLIENT_REFERENCE_ID_LENGTH = 64;
    private static final int MAX_REASON_CODE_LENGTH = 64;
    private static final int MAX_ERROR_MESSAGE_LENGTH = 1024;
    private static final int MAX_CLAIM_TOKEN_LENGTH = 64;
    private static final String WEBHOOK_REQUIRED_MESSAGE = "webhook is required";
    private static final String DECISION_REQUIRED_MESSAGE = "decision is required";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Long id;

    @Enumerated(EnumType.STRING)
    @Column(name = "direction", nullable = false, length = 16)
    private SmsDirection direction = SmsDirection.OUTBOUND;

    @Enumerated(EnumType.STRING)
    @Column(name = "provider_type", nullable = false, length = 16)
    private SmsProviderType providerType = SmsProviderType.STUB;

    @Enumerated(EnumType.STRING)
    @Column(name = "message_purpose", nullable = false, length = 32)
    private SmsMessagePurpose messagePurpose = SmsMessagePurpose.PATIENT_MESSAGE;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 32)
    private SmsStatus status = SmsStatus.QUEUED;

    @Column(name = "demographic_no")
    private Integer demographicNo;

    @Column(name = "requested_by_healthcare_provider_no", length = MAX_REQUESTED_BY_HEALTHCARE_PROVIDER_NO_LENGTH)
    private String requestedByHealthcareProviderNo;

    @Column(name = "requested_by_security_no")
    private Integer requestedBySecurityNo;

    @Column(name = "appointment_no")
    private Integer appointmentNo;

    @Column(name = "from_phone_number", length = MAX_PHONE_LENGTH)
    private String fromPhoneNumber;

    @Column(name = "to_phone_number", length = MAX_PHONE_LENGTH)
    private String toPhoneNumber;

    @Enumerated(EnumType.STRING)
    @Column(name = "recipient_phone_type", length = 16)
    private SmsRecipientPhoneType recipientPhoneType;

    @Column(name = "provider_message_id", length = MAX_PROVIDER_MESSAGE_ID_LENGTH)
    private String providerMessageId;

    @Column(name = "client_reference_id", length = MAX_CLIENT_REFERENCE_ID_LENGTH)
    private String clientReferenceId;

    @Lob
    @Column(name = "message_body", columnDefinition = "TEXT")
    private String messageBody;

    @Column(name = "message_body_sha256", nullable = false, length = 64)
    private String messageBodySha256 = SmsAuditRedactor.digest("", 64);

    @Column(name = "message_body_length", nullable = false)
    private int messageBodyLength;

    @Column(name = "consent_reason_code", length = MAX_REASON_CODE_LENGTH)
    private String consentReasonCode;

    // Consent audit snapshot: the consent state, Consent row and that row's edit date the decision relied
    // on. consent_id is deliberately not a foreign key so the SMS record survives consent-table cleanup.
    @Enumerated(EnumType.STRING)
    @Column(name = "consent_status", length = 32)
    private SmsConsentStatus consentStatus;

    @Column(name = "consent_id")
    private Integer consentId;

    @Temporal(TemporalType.TIMESTAMP)
    @Column(name = "consent_last_update_date")
    private Date consentLastUpdateDate;

    @Column(name = "error_code", length = MAX_REASON_CODE_LENGTH)
    private String errorCode;

    @Column(name = "error_message", length = MAX_ERROR_MESSAGE_LENGTH)
    private String errorMessage;

    @Column(name = "provider_metadata", columnDefinition = "TEXT")
    private String providerMetadata;

    @Column(name = "attempt_count", nullable = false)
    private int attemptCount;

    @Temporal(TemporalType.TIMESTAMP)
    @Column(name = "created_at", nullable = false)
    private Date createdAt = new Date();

    @Temporal(TemporalType.TIMESTAMP)
    @Column(name = "updated_at", nullable = false)
    private Date updatedAt = new Date();

    @Temporal(TemporalType.TIMESTAMP)
    @Column(name = "next_attempt_at")
    private Date nextAttemptAt;

    /**
     * The moment after which this text must not be sent at all (#884): an appointment reminder never arrives after
     * its appointment. A text still waiting then is failed by the queue instead. {@code null}: no limit. Stored as
     * server wall-clock time in a {@code DATETIME}, like {@code next_attempt_at}.
     */
    @Temporal(TemporalType.TIMESTAMP)
    @Column(name = "expires_at")
    private Date expiresAt;

    @Temporal(TemporalType.TIMESTAMP)
    @Column(name = "last_attempt_at")
    private Date lastAttemptAt;

    @Temporal(TemporalType.TIMESTAMP)
    @Column(name = "sent_at")
    private Date sentAt;

    @Temporal(TemporalType.TIMESTAMP)
    @Column(name = "delivered_at")
    private Date deliveredAt;

    @Temporal(TemporalType.TIMESTAMP)
    @Column(name = "received_at")
    private Date receivedAt;

    @Temporal(TemporalType.TIMESTAMP)
    @Column(name = "provider_event_at")
    private Date providerEventAt;

    @Column(name = "claim_token", length = MAX_CLAIM_TOKEN_LENGTH)
    private String claimToken;

    // Optimistic-lock guard. The queue worker claims a row, calls the SMS provider, then writes the
    // result in a separate transaction; that detached write can race a delivery/inbound webhook updating
    // the same row. @Version turns a silent lost update into a detectable conflict so the recorder can
    // drop the stale worker write and let the most recent authoritative write stand.
    @Version
    @Column(name = "version", nullable = false)
    private long version;

    public SmsTransaction() {
        // Required by JPA.
    }

    public static SmsTransaction outboundAttempt(SmsSendCommand command, SmsProviderType providerType) {
        Objects.requireNonNull(command, "command is required");
        SmsTransaction transaction = new SmsTransaction();
        transaction.direction = SmsDirection.OUTBOUND;
        transaction.providerType = providerType == null ? SmsProviderType.STUB : providerType;
        transaction.status = SmsStatus.QUEUED;
        transaction.demographicNo = command.demographicNo();
        transaction.requestedByHealthcareProviderNo = trimTo(
                command.requestedByHealthcareProviderNo(),
                MAX_REQUESTED_BY_HEALTHCARE_PROVIDER_NO_LENGTH
        );
        transaction.requestedBySecurityNo = command.requestedBySecurityNo();
        transaction.appointmentNo = command.appointmentNo();
        transaction.messagePurpose = command.messagePurpose();
        transaction.toPhoneNumber = normalizePhone(command.recipientPhoneNumber());
        transaction.recipientPhoneType = command.recipientPhoneType();
        transaction.messageBody = command.body();
        transaction.nextAttemptAt = new Date();
        transaction.expiresAt = command.expiresAt() == null ? null : Date.from(command.expiresAt());
        transaction.refreshBodyAudit();
        return transaction;
    }

    /**
     * A new queued row that sends this waiting text through {@code providerType}, for a retired provider's text
     * moved to the provider the clinic selects now. It names the same patient, requester, appointment, recipient,
     * text and purpose, and keeps the consent snapshot the text was queued on, as a freshly queued row carries
     * the decision that admitted it; the worker checks consent again before sending, as for any row. It starts
     * due now, with no attempts, no provider message id, and no client reference until it has an id of its own.
     * This row is left as it is; the caller closes it.
     *
     * @param providerType the provider that sends the text now
     * @return the unsaved new row
     */
    public SmsTransaction queuedCopyFor(SmsProviderType providerType) {
        Objects.requireNonNull(providerType, "providerType is required");
        SmsTransaction copy = new SmsTransaction();
        copy.direction = SmsDirection.OUTBOUND;
        copy.providerType = providerType;
        copy.status = SmsStatus.QUEUED;
        copy.messagePurpose = messagePurpose;
        copy.demographicNo = demographicNo;
        copy.requestedByHealthcareProviderNo = requestedByHealthcareProviderNo;
        copy.requestedBySecurityNo = requestedBySecurityNo;
        copy.appointmentNo = appointmentNo;
        copy.toPhoneNumber = toPhoneNumber;
        copy.recipientPhoneType = recipientPhoneType;
        copy.messageBody = messageBody;
        copy.consentStatus = consentStatus;
        copy.consentId = consentId;
        copy.consentLastUpdateDate = copyOf(consentLastUpdateDate);
        copy.nextAttemptAt = new Date();
        // A moved text keeps its limit: changing provider never lets a reminder arrive late.
        copy.expiresAt = copyOf(expiresAt);
        copy.refreshBodyAudit();
        return copy;
    }

    public static SmsTransaction inboundMessage(SmsInboundWebhookDto webhook) {
        Objects.requireNonNull(webhook, WEBHOOK_REQUIRED_MESSAGE);
        SmsTransaction transaction = new SmsTransaction();
        transaction.direction = SmsDirection.INBOUND;
        transaction.providerType = webhook.providerType() == null ? SmsProviderType.STUB : webhook.providerType();
        transaction.messagePurpose = SmsMessagePurpose.PATIENT_MESSAGE;
        transaction.status = SmsStatus.RECEIVED;
        transaction.providerMessageId = trimTo(webhook.providerMessageId(), MAX_PROVIDER_MESSAGE_ID_LENGTH);
        transaction.fromPhoneNumber = normalizePhone(webhook.fromPhoneNumber());
        transaction.toPhoneNumber = normalizePhone(webhook.toPhoneNumber());
        transaction.messageBody = webhook.body();
        transaction.providerMetadata = providerMetadataJson(webhook.providerMetadata());
        transaction.receivedAt = webhook.receivedAt() == null ? new Date() : Date.from(webhook.receivedAt());
        transaction.refreshBodyAudit();
        return transaction;
    }

    public static SmsTransaction deliveryEvent(SmsDeliveryWebhookDto webhook) {
        Objects.requireNonNull(webhook, WEBHOOK_REQUIRED_MESSAGE);
        if (isBlank(webhook.providerMessageId()) && isBlank(webhook.clientReferenceId())) {
            throw new IllegalArgumentException(
                    "providerMessageId or clientReferenceId is required for delivery webhooks"
            );
        }
        SmsTransaction transaction = new SmsTransaction();
        transaction.direction = SmsDirection.OUTBOUND;
        transaction.providerType = webhook.providerType() == null ? SmsProviderType.STUB : webhook.providerType();
        transaction.messagePurpose = SmsMessagePurpose.PATIENT_MESSAGE;
        transaction.providerMessageId = trimTo(webhook.providerMessageId(), MAX_PROVIDER_MESSAGE_ID_LENGTH);
        transaction.clientReferenceId = trimTo(webhook.clientReferenceId(), MAX_CLIENT_REFERENCE_ID_LENGTH);
        transaction.markDeliveryEvent(webhook);
        return transaction;
    }

    public void markConsentBlocked(SmsConsentDecisionDto decision) {
        Objects.requireNonNull(decision, DECISION_REQUIRED_MESSAGE);
        if (decision.allowed()) {
            throw new IllegalArgumentException("a blocking consent decision is required");
        }
        status = decision.blockedStatus();
        messageBody = null;
        nextAttemptAt = null;
        applyConsentSnapshot(decision);
        consentReasonCode = trimTo(decision.reasonCode(), MAX_REASON_CODE_LENGTH);
        errorMessage = trimTo(decision.operatorMessage(), MAX_ERROR_MESSAGE_LENGTH);
        clearClaim();
        touch();
    }

    /**
     * Stores the consent record a permitted send relied on, leaving the row's status untouched.
     * Blocking decisions go through {@link #markConsentBlocked}, which records the same snapshot.
     */
    public void recordConsentDecision(SmsConsentDecisionDto decision) {
        Objects.requireNonNull(decision, DECISION_REQUIRED_MESSAGE);
        if (!decision.allowed()) {
            throw new IllegalArgumentException("a permitting consent decision is required");
        }
        if (decision.consentStatus() == null) {
            // A send with no recorded consent state is exactly what the audit snapshot exists to rule out.
            throw new IllegalArgumentException("a permitting consent decision must name the consent state it relied on");
        }
        applyConsentSnapshot(decision);
        touch();
    }

    /**
     * @return {@code true} when the stored snapshot already names the consent state, record and edit date
     *         the given decision relied on, so recording it again would change nothing
     */
    public boolean hasConsentSnapshot(SmsConsentDecisionDto decision) {
        Objects.requireNonNull(decision, DECISION_REQUIRED_MESSAGE);
        // Epoch millis rather than equals(): a loaded row holds a java.sql.Timestamp, which never equals a Date.
        Long storedUpdate = consentLastUpdateDate == null ? null : consentLastUpdateDate.getTime();
        Long decisionUpdate = decision.consentLastUpdateDate() == null
                ? null
                : decision.consentLastUpdateDate().toEpochMilli();
        return consentStatus == decision.consentStatus()
                && Objects.equals(consentId, decision.consentId())
                && Objects.equals(storedUpdate, decisionUpdate);
    }

    private void applyConsentSnapshot(SmsConsentDecisionDto decision) {
        consentStatus = decision.consentStatus();
        consentId = decision.consentId();
        consentLastUpdateDate = decision.consentLastUpdateDate() == null
                ? null
                : Date.from(decision.consentLastUpdateDate());
    }

    public void markSending(Date attemptAt) {
        Date safeAttemptAt = copyOf(attemptAt);
        if (safeAttemptAt == null) {
            safeAttemptAt = new Date();
        }
        status = SmsStatus.SENDING;
        attemptCount++;
        lastAttemptAt = safeAttemptAt;
        nextAttemptAt = null;
        touch();
    }

    /**
     * Restarts the stale-send clock of a claimed row just before its provider call, so stale recovery measures
     * from the send rather than from the claim. The attempt count is unchanged: this is the same attempt.
     */
    public void renewSendingClaim(Date attemptAt) {
        Date safeAttemptAt = copyOf(attemptAt);
        if (safeAttemptAt == null) {
            safeAttemptAt = new Date();
        }
        lastAttemptAt = safeAttemptAt;
        touch();
    }

    /**
     * Tags the row with the worker-run claim token for traceability. Set after {@link #markSending}
     * or {@link #markStaleRecoveryStarted} when a worker claims the row.
     */
    public void assignClaimToken(String claimToken) {
        this.claimToken = trimTo(claimToken, MAX_CLAIM_TOKEN_LENGTH);
        touch();
    }

    public void assignClientReferenceId(String clientReferenceId) {
        this.clientReferenceId = trimTo(blankToNull(clientReferenceId), MAX_CLIENT_REFERENCE_ID_LENGTH);
        touch();
    }

    /**
     * Reverts a claim that was taken but never sent (e.g. the SMS-provider rate limiter denied the
     * token after the row was already claimed). The row returns to {@link SmsStatus#QUEUED}, the
     * attempt increment from the claim is rolled back, and the row is made due again so the worker
     * or scheduler retries it without burning a real attempt.
     */
    public void markClaimReleased(Date dueAt) {
        Date safeDueAt = copyOf(dueAt);
        if (safeDueAt == null) {
            safeDueAt = new Date();
        }
        status = SmsStatus.QUEUED;
        if (attemptCount > 0) {
            attemptCount--;
        }
        nextAttemptAt = safeDueAt;
        clearClaim();
        touch();
    }

    /**
     * Reverts a claim that was taken but never sent, as {@link #markClaimReleased(Date)} does, and records why
     * the text waits: {@code reason}'s CARLOS code and fixed message. Used when the SMS provider asked CARLOS to
     * send more slowly, which uses none of the text's attempts, so staff can see why it is still queued.
     */
    public void markClaimReleased(Date dueAt, SmsProviderErrorCode reason) {
        Objects.requireNonNull(reason, "reason is required");
        errorCode = trimTo(reason.name(), MAX_REASON_CODE_LENGTH);
        errorMessage = trimTo(reason.message(), MAX_ERROR_MESSAGE_LENGTH);
        markClaimReleased(dueAt);
    }

    public void markStaleRecoveryStarted(Date recoveryAt) {
        Date safeRecoveryAt = copyOf(recoveryAt);
        if (safeRecoveryAt == null) {
            safeRecoveryAt = new Date();
        }
        status = SmsStatus.SENDING;
        lastAttemptAt = safeRecoveryAt;
        nextAttemptAt = null;
        touch();
    }

    public void markProviderResult(SmsProviderSendResultDto providerResult) {
        Objects.requireNonNull(providerResult, "providerResult is required");
        status = providerResult.status() == null ? SmsStatus.FAILED : providerResult.status();
        String resultProviderMessageId = trimTo(providerResult.providerMessageId(), MAX_PROVIDER_MESSAGE_ID_LENGTH);
        if (!isBlank(resultProviderMessageId) || isBlank(providerMessageId)) {
            providerMessageId = resultProviderMessageId;
        }
        errorCode = trimTo(providerResult.errorCode(), MAX_REASON_CODE_LENGTH);
        errorMessage = trimTo(providerResult.errorMessage(), MAX_ERROR_MESSAGE_LENGTH);
        nextAttemptAt = null;
        clearClaim();
        if (status == SmsStatus.SENT && sentAt == null) {
            sentAt = new Date();
        }
        if (status == SmsStatus.DELIVERED && deliveredAt == null) {
            deliveredAt = new Date();
        }
        touch();
    }

    public void markRetryScheduled(SmsProviderSendResultDto providerResult, Date nextAttemptAt) {
        Objects.requireNonNull(providerResult, "providerResult is required");
        status = SmsStatus.QUEUED;
        providerMessageId = trimTo(providerResult.providerMessageId(), MAX_PROVIDER_MESSAGE_ID_LENGTH);
        errorCode = trimTo(providerResult.errorCode(), MAX_REASON_CODE_LENGTH);
        errorMessage = trimTo(providerResult.errorMessage(), MAX_ERROR_MESSAGE_LENGTH);
        this.nextAttemptAt = copyOf(nextAttemptAt);
        clearClaim();
        touch();
    }

    /**
     * @return whether this is a message CARLOS sent and whose delivery is still open: it has a recipient
     *         (a placeholder row created from an unmatched callback has none) and its status is
     *         {@code SENDING} or {@code SENT}
     */
    public boolean isAwaitingCarrierOutcome() {
        return !isBlank(toPhoneNumber) && (status == SmsStatus.SENDING || status == SmsStatus.SENT);
    }

    private boolean isBlockedByConsent() {
        return status == SmsStatus.CONSENT_BLOCKED || status == SmsStatus.OPTOUT_BLOCKED;
    }

    /**
     * A real message waiting in the queue, for its first attempt or for a retry. A placeholder row
     * created from an unmatched callback has no recipient and only ever records callbacks.
     */
    private boolean isWaitingInQueue() {
        return !isBlank(toPhoneNumber) && status == SmsStatus.QUEUED;
    }

    public void markDeliveryEvent(SmsDeliveryWebhookDto webhook) {
        Objects.requireNonNull(webhook, WEBHOOK_REQUIRED_MESSAGE);
        SmsStatus webhookStatus = webhook.status() == null ? SmsStatus.FAILED : webhook.status();
        Date webhookEventAt = webhook.eventAt() == null ? null : Date.from(webhook.eventAt());
        if (shouldIgnoreDeliveryEvent(webhookStatus, webhookEventAt)) {
            return;
        }

        Date appliedEventAt = webhookEventAt == null ? new Date() : webhookEventAt;
        status = webhookStatus;
        if (!isBlank(webhook.providerMessageId()) && isBlank(providerMessageId)) {
            providerMessageId = trimTo(webhook.providerMessageId(), MAX_PROVIDER_MESSAGE_ID_LENGTH);
        }
        if (!isBlank(webhook.clientReferenceId()) && isBlank(clientReferenceId)) {
            clientReferenceId = trimTo(webhook.clientReferenceId(), MAX_CLIENT_REFERENCE_ID_LENGTH);
        }
        errorCode = trimTo(webhook.errorCode(), MAX_REASON_CODE_LENGTH);
        errorMessage = trimTo(webhook.errorMessage(), MAX_ERROR_MESSAGE_LENGTH);
        String providerMetadataJson = providerMetadataJson(webhook.providerMetadata());
        if (providerMetadataJson != null) {
            providerMetadata = providerMetadataJson;
        }
        if (webhookEventAt != null || providerEventAt == null) {
            providerEventAt = appliedEventAt;
        }
        if (status == SmsStatus.DELIVERED && (deliveredAt == null || webhookEventAt != null)) {
            deliveredAt = appliedEventAt;
        }
        clearClaim();
        touch();
    }

    @PrePersist
    void beforePersist() {
        Date now = new Date();
        if (createdAt == null) {
            createdAt = now;
        }
        updatedAt = now;
        refreshBodyAudit();
    }

    @PreUpdate
    void beforeUpdate() {
        touch();
        refreshBodyAudit();
    }

    private void touch() {
        updatedAt = new Date();
    }

    private void refreshBodyAudit() {
        if (messageBody == null) {
            return; // Preserve the original fingerprint when a denied body is discarded.
        }
        String body = messageBody;
        messageBodyLength = body.length();
        messageBodySha256 = SmsAuditRedactor.digest(body, 64);
    }

    private void clearClaim() {
        claimToken = null;
    }

    private boolean shouldIgnoreDeliveryEvent(SmsStatus webhookStatus, Date webhookEventAt) {
        if (webhookEventAt != null && providerEventAt != null && webhookEventAt.before(providerEventAt)) {
            return true;
        }
        if (isBlockedByConsent()) {
            // The message was never sent, so no callback can be about it, and the record of the consent
            // block must stay as it is.
            return true;
        }
        if (isWaitingInQueue() && attemptCount == 0
                && (webhookStatus == SmsStatus.SENT || webhookStatus == SmsStatus.DELIVERED)) {
            // Preserve the first queued send without adopting a callback's provider state.
            // Real early callbacks follow markSending; attempted retries can still accept delivery.
            return true;
        }
        if (isWaitingInQueue() && webhookStatus == SmsStatus.FAILED) {
            // Either the message has not gone out yet, or this is a late failure report for an earlier
            // attempt and a retry is already scheduled. Failing it here would cancel a send that is still
            // due. A report that it was sent or delivered is still applied, which stops the retry.
            return true;
        }
        if (status == SmsStatus.DELIVERED && webhookStatus != SmsStatus.DELIVERED) {
            return true;
        }
        if (status == SmsStatus.FAILED && webhookStatus == SmsStatus.SENT && providerEventAt != null
                && (webhookEventAt == null || !webhookEventAt.after(providerEventAt))) {
            // The failure came from a carrier report, and this "sent" report is not newer than it, so it
            // says nothing new. Accepting it would reopen the row, and the same two callbacks replayed in
            // turn would fail it again and again. A newer one is applied. So is any "sent" report for a
            // failure CARLOS recorded itself (no carrier report yet), such as an unknown outcome: the
            // message did go out.
            return true;
        }
        return status == SmsStatus.DELIVERED
                && webhookEventAt != null
                && deliveredAt != null
                && webhookEventAt.before(deliveredAt);
    }

    private static String normalizePhone(String phoneNumber) {
        return SmsPhoneNumbers.normalizeToE164(phoneNumber)
                .orElse(trimTo(phoneNumber, MAX_PHONE_LENGTH));
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    private static String blankToNull(String value) {
        return isBlank(value) ? null : value;
    }

    private static String trimTo(String value, int maxLength) {
        if (value == null || value.length() <= maxLength) {
            return value;
        }
        return value.substring(0, maxLength);
    }

    private static String providerMetadataJson(Map<String, String> providerMetadata) {
        if (providerMetadata == null || providerMetadata.isEmpty()) {
            return null;
        }
        try {
            return OBJECT_MAPPER.writeValueAsString(new TreeMap<>(providerMetadata));
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("providerMetadata must be serializable", e);
        }
    }

    public SmsSendCommand toSendCommand() {
        return new SmsSendCommand(
                demographicNo,
                toPhoneNumber,
                recipientPhoneType,
                messageBody,
                messagePurpose,
                requestedByHealthcareProviderNo,
                requestedBySecurityNo,
                appointmentNo,
                expiresAt == null ? null : expiresAt.toInstant()
        );
    }

    /** Whether this text may no longer be sent at {@code now}, because its limit has been reached. */
    public boolean expiredBy(Date now) {
        return expiresAt != null && !now.before(expiresAt);
    }

    public Date getExpiresAt() {
        return copyOf(expiresAt);
    }

    @Override
    public Long getId() {
        return id;
    }

    public SmsDirection getDirection() {
        return direction;
    }

    public SmsProviderType getProviderType() {
        return providerType;
    }

    public SmsMessagePurpose getMessagePurpose() {
        return messagePurpose;
    }

    public SmsStatus getStatus() {
        return status;
    }

    public Integer getDemographicNo() {
        return demographicNo;
    }

    public String getRequestedByHealthcareProviderNo() {
        return requestedByHealthcareProviderNo;
    }

    public Integer getRequestedBySecurityNo() {
        return requestedBySecurityNo;
    }

    public Integer getAppointmentNo() {
        return appointmentNo;
    }

    public String getFromPhoneNumber() {
        return fromPhoneNumber;
    }

    public String getToPhoneNumber() {
        return toPhoneNumber;
    }

    public SmsRecipientPhoneType getRecipientPhoneType() {
        return recipientPhoneType;
    }

    public String getProviderMessageId() {
        return providerMessageId;
    }

    public String getClientReferenceId() {
        return clientReferenceId;
    }

    public String providerClientReferenceId() {
        if (!isBlank(clientReferenceId)) {
            return clientReferenceId;
        }
        if (id == null) {
            return null;
        }
        return clientReferenceIdFor(id);
    }

    public static String clientReferenceIdFor(Long transactionId) {
        Objects.requireNonNull(transactionId, "sms_transaction id is required before SMS provider send");
        return "sms-transaction-" + transactionId;
    }

    /**
     * Runs the caller-provided audit action before exposing the stored full body.
     */
    public Optional<String> readFullMessageBodyWithAudit(Runnable auditAction) {
        Objects.requireNonNull(auditAction, "auditAction is required");
        auditAction.run();
        return Optional.ofNullable(messageBody);
    }

    public String getMessageBodySha256() {
        return messageBodySha256;
    }

    /**
     * Whether the full message text is still stored, without reading it. A consent-blocked row keeps
     * only the body length and hash, so there is nothing to open, and asking the audited read path
     * would record a read of nothing.
     */
    public boolean hasStoredMessageBody() {
        return messageBody != null;
    }

    public int getMessageBodyLength() {
        return messageBodyLength;
    }

    public String getConsentReasonCode() {
        return consentReasonCode;
    }

    public SmsConsentStatus getConsentStatus() {
        return consentStatus;
    }

    public Integer getConsentId() {
        return consentId;
    }

    public Date getConsentLastUpdateDate() {
        return copyOf(consentLastUpdateDate);
    }

    public String getErrorCode() {
        return errorCode;
    }

    public String getErrorMessage() {
        return errorMessage;
    }

    public String getProviderMetadata() {
        return providerMetadata;
    }

    public int getAttemptCount() {
        return attemptCount;
    }

    public Date getCreatedAt() {
        return copyOf(createdAt);
    }

    public Date getUpdatedAt() {
        return copyOf(updatedAt);
    }

    public Date getNextAttemptAt() {
        return copyOf(nextAttemptAt);
    }

    public Date getLastAttemptAt() {
        return copyOf(lastAttemptAt);
    }

    public Date getSentAt() {
        return copyOf(sentAt);
    }

    public Date getDeliveredAt() {
        return copyOf(deliveredAt);
    }

    public Date getReceivedAt() {
        return copyOf(receivedAt);
    }

    public Date getProviderEventAt() {
        return copyOf(providerEventAt);
    }

    public String getClaimToken() {
        return claimToken;
    }

    public long getVersion() {
        return version;
    }

    private static Date copyOf(Date date) {
        return date == null ? null : new Date(date.getTime());
    }
}
