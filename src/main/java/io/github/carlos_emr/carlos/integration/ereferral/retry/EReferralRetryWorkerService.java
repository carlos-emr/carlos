/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; version 3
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
package io.github.carlos_emr.carlos.integration.ereferral.retry;

import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralMessageLogDao;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralRequestDao;
import io.github.carlos_emr.carlos.integration.ereferral.messaging.EReferralActorRole;
import io.github.carlos_emr.carlos.integration.ereferral.messaging.EReferralEventCode;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralMessageLog;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralRequest;
import io.github.carlos_emr.carlos.integration.smart.config.SmartFeatureAvailability;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralConfigDao;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralConfig;
import io.github.carlos_emr.carlos.integration.smart.service.SmartAuditService;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Bounded exponential-backoff retry worker, dead-letter promoter, and non-PHI clinical admin
 * alerting service for outbound Ontario eReferral–eConsult {@code $process-message} deliveries.
 *
 * <p>Guarantees:</p>
 * <ul>
 *   <li><strong>Zero SQL outside Ontario:</strong> immediately returns when {@code billregion != ON}
 *       without touching any DAO.</li>
 *   <li><strong>CDS maintenance aware:</strong> defers retries while clinical import maintenance is active.</li>
 *   <li><strong>Cluster-safe DB row claim:</strong> atomically transitions each due row to
 *       {@code IN_FLIGHT} with a bounded lease before executing outbound HTTP I/O completely outside
 *       any database transaction, and writes outcomes via atomic CAS so concurrent {@code CANCELLED}
 *       revocation transitions are never resurrected.</li>
 *   <li><strong>Bounded exponential backoff:</strong> {@code 60s * 2^(attempt-1)}, promoting to
 *       {@code dead_lettered = true} upon non-retryable 4xx or exceeding {@code max_retry_attempts}
 *       (default 5) and emitting a strictly non-PHI admin alert in {@code fhir_smart_audit_log}.</li>
 * </ul>
 *
 * @since 2026-12-21
 */
public class EReferralRetryWorkerService {

    private static final Logger LOG = LogManager.getLogger(EReferralRetryWorkerService.class);
    private static final long INITIAL_BACKOFF_SECONDS = 60L;
    private static final long IN_FLIGHT_LEASE_SECONDS = 300L;
    private static final int BATCH_LIMIT = 25;

    /** Pluggable redelivery callback invoked for each due {@link EReferralMessageLog} row. */
    @FunctionalInterface
    public interface RetryDeliveryHandler {
        RetryAttemptOutcome attemptRedelivery(EReferralMessageLog entry);
    }

    /** Result of a single retry attempt (strictly zero PHI). */
    public record RetryAttemptOutcome(boolean delivered, int httpStatus, String errorCategory) {
    }

    /** Sweep summary returned to schedulers and tests. */
    public record RetrySweepSummary(int processed, int delivered, int rescheduled, int deadLettered) {
    }

    private final SmartFeatureAvailability availability;
    private final EReferralConfigDao configDao;
    private final EReferralMessageLogDao messageLogDao;
    private final SmartAuditService auditService;
    private final Clock clock;
    private final AtomicBoolean lease = new AtomicBoolean(false);
    private EReferralRequestDao requestDao;
    private TransactionTemplate transactionTemplate;
    private BooleanSupplier maintenanceActiveSupplier = () -> false;
    private RetryDeliveryHandler retryDeliveryHandler = entry ->
            new RetryAttemptOutcome(false, 503, "RETRY_HANDLER_UNCONFIGURED");

    public EReferralRetryWorkerService(
            SmartFeatureAvailability availability,
            EReferralConfigDao configDao,
            EReferralMessageLogDao messageLogDao,
            SmartAuditService auditService,
            Clock clock) {
        this.availability = Objects.requireNonNull(availability, "availability");
        this.configDao = Objects.requireNonNull(configDao, "configDao");
        this.messageLogDao = Objects.requireNonNull(messageLogDao, "messageLogDao");
        this.auditService = auditService;
        this.clock = clock != null ? clock : Clock.systemUTC();
    }

    /** Injects optional {@link EReferralRequestDao} so dead-letter requeue refuses revoked referrals. */
    @Autowired(required = false)
    public void setRequestDao(EReferralRequestDao requestDao) {
        this.requestDao = requestDao;
    }

    public void setMaintenanceActiveSupplier(BooleanSupplier maintenanceActiveSupplier) {
        if (maintenanceActiveSupplier != null) {
            this.maintenanceActiveSupplier = maintenanceActiveSupplier;
        }
    }

    public void setRetryDeliveryHandler(RetryDeliveryHandler retryDeliveryHandler) {
        if (retryDeliveryHandler != null) {
            this.retryDeliveryHandler = retryDeliveryHandler;
        }
    }

    public void setTransactionManager(PlatformTransactionManager transactionManager) {
        this.transactionTemplate = transactionManager != null ? new TransactionTemplate(transactionManager) : null;
    }

    /**
     * Sweeps due {@code RETRY_PENDING} outbound messages with bounded exponential backoff.
     * Deliberately NOT {@code @Transactional}: each row claim and outcome update runs in its own
     * short transaction so external HTTP I/O never holds a database connection or rolls back
     * previously delivered messages.
     */
    public RetrySweepSummary processDueRetries() {
        if (!availability.isOntarioBillingRegion() || maintenanceActiveSupplier.getAsBoolean()) {
            return new RetrySweepSummary(0, 0, 0, 0);
        }
        if (!lease.compareAndSet(false, true)) {
            return new RetrySweepSummary(0, 0, 0, 0);
        }
        try {
            Optional<EReferralConfig> configOpt = inShortTx(configDao::findSingleton);
            if (configOpt.isEmpty() || !configOpt.get().isEnabled() || !configOpt.get().isDirectMessagingEnabled()) {
                return new RetrySweepSummary(0, 0, 0, 0);
            }
            int maxRetries = Math.max(1, configOpt.get().getMaxRetryAttempts());
            // Keep the eligibility cutoff fixed so another worker's rescheduled rows stay out of this sweep.
            LocalDateTime cutoff = utcNow();
            List<EReferralMessageLog> due = inShortTx(() -> messageLogDao.findDueRetries(cutoff, BATCH_LIMIT));

            int processed = 0;
            int delivered = 0;
            int rescheduled = 0;
            int deadLettered = 0;

            for (EReferralMessageLog entry : due) {
                LocalDateTime leaseUntil = LocalDateTime.now(clock.withZone(ZoneOffset.UTC))
                        .plusSeconds(IN_FLIGHT_LEASE_SECONDS)
                        .truncatedTo(java.time.temporal.ChronoUnit.MILLIS); // next_retry_at is DATETIME(3)
                if (entry.getId() != null) {
                    int claimed = inShortTx(() -> messageLogDao.claimForDelivery(entry.getId(), cutoff, leaseUntil));
                    if (claimed != 1) {
                        continue;
                    }
                }
                processed++;
                RetryAttemptOutcome outcome;
                try {
                    outcome = retryDeliveryHandler.attemptRedelivery(entry);
                } catch (RuntimeException ex) {
                    LOG.warn("eReferral retry delivery handler threw ({}) for correlationId={}",
                            ex.getClass().getSimpleName(), entry.getCorrelationId());
                    outcome = new RetryAttemptOutcome(false, 502, "DELIVERY_HANDLER_ERROR");
                }
                RetryAttemptOutcome finalOutcome = outcome;
                int outcomeCode = inShortTx(() -> persistAttemptOutcome(entry, finalOutcome, maxRetries, leaseUntil));
                if (outcomeCode == 1) {
                    delivered++;
                } else if (outcomeCode == 2) {
                    deadLettered++;
                } else if (outcomeCode == 3) {
                    rescheduled++;
                }
            }
            return new RetrySweepSummary(processed, delivered, rescheduled, deadLettered);
        } finally {
            lease.set(false);
        }
    }

    /** The current time as the table keeps it, to the millisecond, so that a reservation can be recognised by its time. */
    private LocalDateTime utcNow() {
        return LocalDateTime.now(clock.withZone(ZoneOffset.UTC)).truncatedTo(ChronoUnit.MILLIS);
    }

    /** @return int 1 delivered, 2 given up, 3 to be tried again, 0 when the message changed meanwhile and was left alone */
    private int persistAttemptOutcome(
            EReferralMessageLog entry,
            RetryAttemptOutcome outcome,
            int maxRetries,
            LocalDateTime leaseUntil) {
        LocalDateTime completedAt = utcNow();
        int nextAttempt = entry.getRetryCount();
        String newOutcome;
        boolean newDeadLettered;
        LocalDateTime newNextRetryAt;
        String newErrorCategory;
        int resultCode;

        if (outcome.delivered()) {
            newOutcome = EReferralMessageLog.OUTCOME_SENT;
            newDeadLettered = false;
            newNextRetryAt = null;
            newErrorCategory = null;
            resultCode = 1;
        } else {
            nextAttempt = entry.getRetryCount() + 1;
            newErrorCategory = outcome.errorCategory();
            boolean nonRetryable4xx = outcome.httpStatus() >= 400
                    && outcome.httpStatus() < 500
                    && outcome.httpStatus() != 408
                    && outcome.httpStatus() != 429;
            if (nonRetryable4xx || nextAttempt >= maxRetries) {
                newDeadLettered = true;
                newOutcome = EReferralMessageLog.OUTCOME_DEAD_LETTER;
                newNextRetryAt = null;
                resultCode = 2;
            } else {
                long backoffSeconds = computeBackoffSeconds(nextAttempt);
                newDeadLettered = false;
                newOutcome = EReferralMessageLog.OUTCOME_RETRY_PENDING;
                newNextRetryAt = completedAt.plusSeconds(backoffSeconds);
                resultCode = 3;
            }
        }

        if (entry.getId() != null) {
            int updated = messageLogDao.completeInFlightAttempt(
                    entry.getId(),
                    leaseUntil,
                    outcome.httpStatus(),
                    nextAttempt,
                    newOutcome,
                    newDeadLettered,
                    newNextRetryAt,
                    newErrorCategory,
                    completedAt);
            if (updated != 1) {
                // Row was concurrently cancelled (e.g., referral revoked during HTTP I/O) or lease superseded.
                return 0;
            }
        }

        entry.setHttpStatus(outcome.httpStatus());
        entry.setRetryCount(nextAttempt);
        entry.setOutcome(newOutcome);
        entry.setDeadLettered(newDeadLettered);
        entry.setNextRetryAt(newNextRetryAt);
        entry.setErrorCategory(newErrorCategory);
        entry.setLastUpdateUser("retry-worker");
        entry.setLastUpdateDate(completedAt);
        if (entry.getId() == null) {
            messageLogDao.merge(entry);
        }
        if (resultCode == 2) {
            emitDeadLetterAlert(entry);
        }
        return resultCode;
    }

    private <T> T inShortTx(Supplier<T> work) {
        if (transactionTemplate == null) {
            return work.get();
        }
        return transactionTemplate.execute(status -> work.get());
    }

    /**
     * Safely re-queues a dead-lettered message for manual redelivery by an authorized administrator. A revocation notice
     * is queued only when it can be sent now, and only for the partner address it is for. When none was recorded, the
     * administrator decides with this that it is for the present one.
     *
     * @return boolean whether the message was queued
     */
    @Transactional
    public boolean requeueDeadLetterMessage(long messageLogId, String adminProviderNo, String correlationId) {
        if (!availability.isOntarioBillingRegion()) {
            return false;
        }
        EReferralMessageLog entry = messageLogDao.find(messageLogId);
        if (entry == null || !entry.isDeadLettered()
                || !EReferralMessageLog.DIRECTION_OUTBOUND.equals(entry.getDirection())) {
            return false;
        }
        if (entry.isReconciliationNotification()) {
            // Only the exact, locked parent can establish that this notification is still current.
            if (requestDao == null || requestDao.findByFhirServiceRequestIdForUpdate(entry.getServiceRequestRef())
                    .filter(EReferralRequest::allowsReconciliationNotification).isEmpty()) {
                return false;
            }
        } else if (requestDao != null
                && entry.getServiceRequestRef() != null
                && !entry.getServiceRequestRef().isBlank()
                && !"revoke-service-request".equals(entry.getEventCode())) {
            Optional<EReferralRequest> parent = requestDao
                    .findByFhirServiceRequestIdForUpdate(entry.getServiceRequestRef())
                    .or(() -> requestDao.findByFhirServiceRequestId(entry.getServiceRequestRef()));
            if (parent.isPresent() && parent.get().isRevoked()) {
                return false;
            }
        }
        if (EReferralEventCode.REVOKE_SERVICE_REQUEST.getCode().equals(entry.getEventCode())) {
            String address = configDao.findSingleton().filter(EReferralConfig::isMessageDeliveryConfigured)
                    .map(EReferralConfig::findPartnerMessagingUrl).orElse(null);
            if (address != null && entry.getSourceEndpoint().isEmpty()) {
                entry.setPartnerAddress(address);
            }
            if (!entry.isForPartnerAt(address)) {
                return false;
            }
        }
        LocalDateTime now = utcNow();
        // A correction may have cancelled the row while we waited for the referral lock.
        if (messageLogDao.requeueDeadLetterIfCurrent(messageLogId, adminProviderNo, now) != 1) {
            return false;
        }

        if (auditService != null) {
            auditService.recordInTransaction(
                    adminProviderNo,
                    null,
                    "EREFERRAL_ADMIN_REQUEUE",
                    EReferralActorRole.RMS_SOURCE.getWireCode(),
                    null,
                    "REQUEUED",
                    correlationId != null ? correlationId : UUID.randomUUID().toString(),
                    null);
        }
        return true;
    }

    /** Computes deterministic bounded exponential backoff delay in seconds. */
    public static long computeBackoffSeconds(int attemptNumber) {
        int clamped = Math.max(1, Math.min(attemptNumber, 6));
        return INITIAL_BACKOFF_SECONDS * (1L << (clamped - 1));
    }

    private void emitDeadLetterAlert(EReferralMessageLog entry) {
        LOG.warn("eReferral message dead-lettered [messageHeaderId={}, event={}, correlationId={}, category={}]",
                entry.getMessageHeaderId(), entry.getEventCode(), entry.getCorrelationId(), entry.getErrorCategory());
        if (auditService != null) {
            auditService.recordInTransaction(
                    "retry-worker",
                    null,
                    "EREFERRAL_DEAD_LETTER_ALERT",
                    EReferralActorRole.RMS_SOURCE.getWireCode(),
                    null,
                    "DEAD_LETTER",
                    entry.getCorrelationId(),
                    entry.getErrorCategory());
        }
    }
}
