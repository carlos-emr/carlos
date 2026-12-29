/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.oneid.service;

import io.github.carlos_emr.carlos.integration.oneid.crypto.OneIdCryptoContext;
import io.github.carlos_emr.carlos.integration.oneid.crypto.OneIdEnvelopeCipher;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdNotificationOutboxDao;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdExactBytes;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdNotificationOutbox;
import io.github.carlos_emr.carlos.utility.EmailSendingException;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Transactional account-holder security notification outbox protecting recipient addresses and
 * notice payloads with {@code {ONEID1}} contextual authenticated encryption, idempotency keys,
 * bounded exponential retry backoff, and {@code _admin.oneid.recovery} manual retry support.
 *
 * @since 2026-12-05
 */
public class OneIdNotificationOutboxService {

    /** Status constants for {@code oneid_notification_outbox.status}. */
    public static final String STATUS_PENDING = "PENDING";
    public static final String STATUS_SENT = "SENT";
    public static final String STATUS_EXHAUSTED = "EXHAUSTED";

    private static final String UNCONFIRMED = EmailSendingException.Reason.UNCONFIRMED.name();

    /** Maximum automatic delivery attempts before transitioning to {@link #STATUS_EXHAUSTED}. */
    public static final int MAX_AUTOMATIC_ATTEMPTS = 5;

    /** The most unsent notices the recovery page lists at once. */
    public static final int MAX_UNSENT_NOTICES_LISTED = 100;

    /**
     * Delivery adapter invoked by background processing to dispatch decrypted security notices.
     */
    @FunctionalInterface
    public interface NotificationSender {
        /**
         * Sends a decrypted account-holder security notice.
         *
         * @param recipientEmail String verified clinician email or supervised channel destination
         * @param eventType      String ONE ID security event type
         * @param bodyText       String notice text (secret-free, PHI-free)
         * @throws Exception on transient or permanent delivery failure
         */
        void send(String recipientEmail, String eventType, String bodyText) throws Exception;
    }

    private final OneIdNotificationOutboxDao outboxDao;
    private final OneIdEnvelopeCipher cipher;
    private final Clock clock;

    /**
     * Constructs the transactional outbox service.
     *
     * @param outboxDao OneIdNotificationOutboxDao outbox DAO
     * @param cipher    OneIdEnvelopeCipher contextual {@code {ONEID1}} cipher
     * @param clock     Clock injectable UTC clock
     */
    public OneIdNotificationOutboxService(
            OneIdNotificationOutboxDao outboxDao,
            OneIdEnvelopeCipher cipher,
            Clock clock) {
        this.outboxDao = Objects.requireNonNull(outboxDao, "outboxDao");
        this.cipher = Objects.requireNonNull(cipher, "cipher");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    /**
     * Enqueues a contextual-encrypted account-holder security notice idempotently inside the
     * caller's active database transaction.
     *
     * @param deploymentId   String server-owned deployment id
     * @param idempotencyKey String deterministic unique key preventing duplicate notices
     * @param securityNo     Integer affected CARLOS {@code security_no}
     * @param eventType      String event type ({@code ACCOUNT_LINKED}, {@code ACCOUNT_UNLINKED}, etc.)
     * @param recipient      String verified notification email or supervised channel identifier
     * @param payloadText    String non-secret notification body
     * @return OneIdNotificationOutbox persisted (or existing idempotent) outbox row
     */
    @Transactional
    public OneIdNotificationOutbox enqueueInTransaction(
            String deploymentId,
            String idempotencyKey,
            Integer securityNo,
            String eventType,
            String recipient,
            String payloadText) {
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            throw new IllegalArgumentException("Outbox idempotencyKey must not be blank");
        }
        if (recipient == null || recipient.isBlank() || payloadText == null || payloadText.isBlank()) {
            throw new IllegalArgumentException("Outbox recipient and payload must not be blank");
        }
        var existing = outboxDao.findByIdempotencyKey(idempotencyKey);
        if (existing.isPresent()) {
            return existing.get();
        }
        Instant now = clock.instant();
        String ownerScope = "outbox:" + idempotencyKey;
        OneIdCryptoContext recipientCtx = new OneIdCryptoContext(
                deploymentId, "oneid_notification_outbox", ownerScope, "encrypted_recipient", "outbox_recipient");
        OneIdCryptoContext payloadCtx = new OneIdCryptoContext(
                deploymentId, "oneid_notification_outbox", ownerScope, "encrypted_payload", "outbox_payload");

        OneIdNotificationOutbox row = new OneIdNotificationOutbox();
        row.setDeploymentId(OneIdExactBytes.toUtf8Bytes(deploymentId));
        row.setIdempotencyKey(idempotencyKey);
        row.setSecurityNo(securityNo);
        row.setEventType(eventType);
        row.setStatus(STATUS_PENDING);
        row.setEncryptedRecipient(cipher.seal(recipientCtx, recipient.trim()));
        row.setEncryptedPayload(cipher.seal(payloadCtx, payloadText));
        row.setAttemptCount(0);
        row.setNextRetryAt(now);
        row.setCreatedAt(now);
        row.setUpdatedAt(now);
        outboxDao.persist(row);
        return row;
    }

    /** Bounded delivery claim lease duration before a crashed worker's row becomes re-claimable. */
    public static final Duration DELIVERY_LEASE_DURATION = Duration.ofMinutes(5);

    /** After this long no further notice is started in a cycle, so a slow mail server cannot hold up the next cycle. */
    static final Duration MAX_SENDING_TIME_PER_CYCLE = Duration.ofMinutes(1);

    /**
     * Delivers up to {@code batchLimit} due pending outbox notices via {@code sender}, atomically
     * claiming each row before dispatch so overlapping workers never send duplicate notices.
     *
     * <p>Not transactional on purpose; call it outside a transaction. The claim and the outcome of
     * each notice are stored on their own, so that no connection and no row lock is held while the
     * mail server is asked.</p>
     *
     * @param sender     NotificationSender delivery implementation
     * @param batchLimit int maximum rows processed in this cycle
     * @return int number of notifications successfully delivered
     */
    public int processDueDeliveries(NotificationSender sender, int batchLimit) {
        Objects.requireNonNull(sender, "sender");
        Instant started = clock.instant();
        List<OneIdNotificationOutbox> due = outboxDao.findDueForDelivery(started, Math.max(1, batchLimit));
        int delivered = 0;
        for (OneIdNotificationOutbox row : due) {
            Instant now = clock.instant();
            if (now.isAfter(started.plus(MAX_SENDING_TIME_PER_CYCLE))) {
                break;
            }
            if (row.getId() != null
                    && outboxDao.claimForDelivery(row.getId(), now, now.plus(DELIVERY_LEASE_DURATION)) == 0) {
                continue;
            }
            String errorCode = send(sender, row);
            Instant finished = clock.instant();
            int attempts = row.getAttemptCount() + 1;
            row.setAttemptCount(attempts);
            row.setLastErrorCode(errorCode);
            row.setUpdatedAt(finished);
            if (errorCode == null) {
                row.setStatus(STATUS_SENT);
                row.setNextRetryAt(null);
                delivered++;
            } else if (UNCONFIRMED.equals(errorCode) || attempts >= MAX_AUTOMATIC_ATTEMPTS) {
                // A lost acknowledgment may follow acceptance. Only an operator can requeue it.
                row.setStatus(STATUS_EXHAUSTED);
                row.setNextRetryAt(null);
            } else {
                row.setStatus(STATUS_PENDING);
                long backoffMinutes = 1L << Math.min(attempts, 6);
                row.setNextRetryAt(finished.plus(Duration.ofMinutes(backoffMinutes)));
            }
            outboxDao.merge(row);
        }
        return delivered;
    }

    /** Sends one claimed notice and returns {@code null}, or the kind of failure. */
    private String send(NotificationSender sender, OneIdNotificationOutbox row) {
        String deploymentId = OneIdExactBytes.fromUtf8Bytes(row.getDeploymentId());
        String ownerScope = "outbox:" + row.getIdempotencyKey();
        OneIdCryptoContext recipientCtx = new OneIdCryptoContext(
                deploymentId, "oneid_notification_outbox", ownerScope, "encrypted_recipient", "outbox_recipient");
        OneIdCryptoContext payloadCtx = new OneIdCryptoContext(
                deploymentId, "oneid_notification_outbox", ownerScope, "encrypted_payload", "outbox_payload");
        try {
            String recipient = cipher.open(recipientCtx, row.getEncryptedRecipient());
            String payload = cipher.open(payloadCtx, row.getEncryptedPayload());
            sender.send(recipient, row.getEventType(), payload);
            return null;
        } catch (Exception e) {
            if (e instanceof EmailSendingException failure
                    && failure.getReason() == EmailSendingException.Reason.UNCONFIRMED) {
                return UNCONFIRMED;
            }
            return e.getClass().getSimpleName();
        }
    }

    /**
     * A notice awaiting manual review. Expose delivery uncertainty without the address or text.
     */
    public record UnsentNotice(
            Long outboxId, Integer securityNo, String eventType, Date createdAt, Date lastTriedAt, boolean unconfirmed) {
    }

    /**
     * Lists the notices whose automatic delivery was given up, the latest first.
     *
     * @param deploymentId String server-owned deployment id
     * @return List&lt;UnsentNotice&gt; at most {@value #MAX_UNSENT_NOTICES_LISTED} notices
     */
    @Transactional(readOnly = true)
    public List<UnsentNotice> findUnsentNotices(String deploymentId) {
        return outboxDao.findByDeploymentAndStatus(
                        OneIdExactBytes.toUtf8Bytes(deploymentId), STATUS_EXHAUSTED, MAX_UNSENT_NOTICES_LISTED)
                .stream()
                .map(row -> new UnsentNotice(row.getId(), row.getSecurityNo(), row.getEventType(),
                        Date.from(row.getCreatedAt()), Date.from(row.getUpdatedAt()),
                        UNCONFIRMED.equals(row.getLastErrorCode())))
                .toList();
    }

    /**
     * Re-queues an {@link #STATUS_EXHAUSTED} notification for immediate retry (gated by
     * {@code _admin.oneid.recovery} at the web action layer).
     *
     * @param deploymentId String server-owned deployment id; a row of another deployment stays as it is
     * @param outboxId     Long outbox row primary key
     * @return Optional&lt;Integer&gt; {@code security_no} of the account the notice is about, or empty when
     *         nothing was re-queued
     */
    @Transactional
    public Optional<Integer> requeueExhaustedNotification(String deploymentId, Long outboxId) {
        OneIdNotificationOutbox row = outboxId == null ? null : outboxDao.find(outboxId);
        if (row == null || !STATUS_EXHAUSTED.equals(row.getStatus())
                || !Arrays.equals(OneIdExactBytes.toUtf8Bytes(deploymentId), row.getDeploymentId())) {
            return Optional.empty();
        }
        Instant now = clock.instant();
        row.setStatus(STATUS_PENDING);
        row.setAttemptCount(0);
        row.setNextRetryAt(now);
        row.setLastErrorCode(null);
        row.setUpdatedAt(now);
        outboxDao.merge(row);
        return Optional.of(row.getSecurityNo());
    }
}
