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

import io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsImportMaintenanceService;
import io.github.carlos_emr.carlos.email.helpers.SMTPEmailSender;
import io.github.carlos_emr.carlos.integration.oneid.audit.OneIdSecurityAuditService;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdFeatureAvailability;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdRegistrationProfile;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdAuthAttemptDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdBrowserGrantDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdConsumedTokenJtiDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdTokenCleanupQueueDao;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdBrowserGrant;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdProfileConfig;
import io.github.carlos_emr.carlos.integration.oneid.protocol.OneIdKeystoreAccess;
import io.github.carlos_emr.carlos.integration.oneid.session.PrimarySessionCompletionService;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.context.ApplicationContext;
import org.springframework.context.ApplicationContextAware;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import javax.net.ssl.SSLContext;
import java.security.interfaces.RSAPrivateKey;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;

/**
 * Bounded background cleanup and reconciliation scheduler for Ontario ONE ID state (§8.2).
 *
 * <p>Runs on a recurring daemon schedule (initialized via Spring {@code init-method="start"} /
 * {@code destroy-method="stop"}) invoking {@link #runCleanupCycle()} through the Spring
 * transactional proxy. Skips cycles cleanly before clinical startup readiness, outside Ontario
 * ({@code billregion != ON}), or during active CDS maintenance/holds. Each cycle performs bounded
 * work:</p>
 * <ol>
 *   <li>Reconciles any node-local {@link OneIdFederatedDenyLatch} entries queued during maintenance
 *       or DB outages back into MariaDB, clearing pending latch entries ONLY via
 *       {@link TransactionSynchronization#afterCommit()} so rollbacks never lose reconciliation work.</li>
 *   <li>Purges expired {@code oneid_auth_attempt}, {@code oneid_consumed_token_jti}, expired
 *       {@code oneid_browser_grant}, and retained completed {@code oneid_token_cleanup_queue} rows.</li>
 *   <li>Queues the access tokens still held for grants that have ended without a logout, so that
 *       they are revoked too.</li>
 *   <li>Erases the encrypted tokens of queue rows that need no more revocation once none of them can
 *       be valid any more. A row whose revocation failed for good stays, for the operator.</li>
 *   <li>Retries due back-channel RFC 7009 token revocations (never recreating browser redirects).</li>
 *   <li>Delivers due {@code oneid_notification_outbox} notices when a production mail sender is
 *       configured (skipping delivery cleanly without exhausting rows when unconfigured).</li>
 * </ol>
 *
 * @since 2026-12-05
 */
public class OneIdCleanupScheduler implements ApplicationContextAware {

    private static final Logger logger = MiscUtils.getLogger();

    private static final int BATCH_LIMIT = 50;
    private static final long SCHEDULE_INTERVAL_SECONDS = 60L;
    private static final Duration EXPIRED_ROW_GRACE = Duration.ofHours(24);
    private static final Duration COMPLETED_CLEANUP_RETENTION = Duration.ofDays(30);
    /** No ONE ID token lives longer (specification v1.6, section 4.4: a refresh token, 24 hours at most). */
    private static final Duration LONGEST_TOKEN_LIFE = Duration.ofHours(24);

    /** Summary of a single cleanup cycle for telemetry and testing. */
    public record CleanupCycleSummary(
            boolean skipped,
            int reconciledLatches,
            int purgedAttempts,
            int purgedJtis,
            int purgedGrants,
            int purgedCleanupQueue,
            int revocationsAcknowledged,
            int notificationsDelivered) {
    }

    private final OneIdFeatureAvailability availability;
    private final OneIdProfileRuntimeLoader profileLoader;
    private final OneIdAuthAttemptDao authAttemptDao;
    private final OneIdConsumedTokenJtiDao consumedJtiDao;
    private final OneIdBrowserGrantDao browserGrantDao;
    private final OneIdTokenCleanupQueueDao cleanupQueueDao;
    private final OneIdTokenCleanupService tokenCleanupService;
    private final OneIdNotificationOutboxService outboxService;
    private final OneIdKeystoreAccess keystoreAccess;
    private final OneIdFederatedDenyLatch denyLatch;
    private final OneIdSecurityAuditService auditService;
    private final CdsImportMaintenanceService cdsMaintenanceService;
    private final BooleanSupplier startupReadySupplier;
    private final OneIdNotificationOutboxService.NotificationSender notificationSender;
    private final Clock clock;
    private final AtomicBoolean missingSenderLogged = new AtomicBoolean(false);
    private final java.util.concurrent.atomic.AtomicReference<ApplicationContext> applicationContextRef =
            new java.util.concurrent.atomic.AtomicReference<>();
    private final java.util.concurrent.atomic.AtomicReference<ScheduledExecutorService> executorRef =
            new java.util.concurrent.atomic.AtomicReference<>();

    /**
     * Constructs the ONE ID cleanup scheduler without a mail sender (skips outbox delivery cleanly
     * without exhausting notices).
     */
    public OneIdCleanupScheduler(
            OneIdFeatureAvailability availability,
            OneIdProfileRuntimeLoader profileLoader,
            OneIdAuthAttemptDao authAttemptDao,
            OneIdConsumedTokenJtiDao consumedJtiDao,
            OneIdBrowserGrantDao browserGrantDao,
            OneIdTokenCleanupQueueDao cleanupQueueDao,
            OneIdTokenCleanupService tokenCleanupService,
            OneIdNotificationOutboxService outboxService,
            OneIdKeystoreAccess keystoreAccess,
            OneIdFederatedDenyLatch denyLatch,
            OneIdSecurityAuditService auditService,
            CdsImportMaintenanceService cdsMaintenanceService,
            Clock clock) {
        this(availability, profileLoader, authAttemptDao, consumedJtiDao, browserGrantDao,
                cleanupQueueDao, tokenCleanupService, outboxService, keystoreAccess, denyLatch,
                auditService, cdsMaintenanceService, () -> true,
                (OneIdNotificationOutboxService.NotificationSender) null, clock);
    }

    /**
     * Constructs the ONE ID cleanup scheduler backed by Spring's production {@link JavaMailSender}
     * (automatically skipping outbox delivery without exhaustion when SMTP host is unconfigured).
     */
    public OneIdCleanupScheduler(
            OneIdFeatureAvailability availability,
            OneIdProfileRuntimeLoader profileLoader,
            OneIdAuthAttemptDao authAttemptDao,
            OneIdConsumedTokenJtiDao consumedJtiDao,
            OneIdBrowserGrantDao browserGrantDao,
            OneIdTokenCleanupQueueDao cleanupQueueDao,
            OneIdTokenCleanupService tokenCleanupService,
            OneIdNotificationOutboxService outboxService,
            OneIdKeystoreAccess keystoreAccess,
            OneIdFederatedDenyLatch denyLatch,
            OneIdSecurityAuditService auditService,
            CdsImportMaintenanceService cdsMaintenanceService,
            JavaMailSender mailSender,
            Clock clock) {
        this(availability, profileLoader, authAttemptDao, consumedJtiDao, browserGrantDao,
                cleanupQueueDao, tokenCleanupService, outboxService, keystoreAccess, denyLatch,
                auditService, cdsMaintenanceService, () -> true,
                adaptJavaMailSender(mailSender), clock);
    }

    /**
     * Constructs the ONE ID cleanup scheduler with explicit startup readiness and mail sender hooks.
     */
    public OneIdCleanupScheduler(
            OneIdFeatureAvailability availability,
            OneIdProfileRuntimeLoader profileLoader,
            OneIdAuthAttemptDao authAttemptDao,
            OneIdConsumedTokenJtiDao consumedJtiDao,
            OneIdBrowserGrantDao browserGrantDao,
            OneIdTokenCleanupQueueDao cleanupQueueDao,
            OneIdTokenCleanupService tokenCleanupService,
            OneIdNotificationOutboxService outboxService,
            OneIdKeystoreAccess keystoreAccess,
            OneIdFederatedDenyLatch denyLatch,
            OneIdSecurityAuditService auditService,
            CdsImportMaintenanceService cdsMaintenanceService,
            BooleanSupplier startupReadySupplier,
            OneIdNotificationOutboxService.NotificationSender notificationSender,
            Clock clock) {
        this.availability = Objects.requireNonNull(availability, "availability");
        this.profileLoader = Objects.requireNonNull(profileLoader, "profileLoader");
        this.authAttemptDao = Objects.requireNonNull(authAttemptDao, "authAttemptDao");
        this.consumedJtiDao = Objects.requireNonNull(consumedJtiDao, "consumedJtiDao");
        this.browserGrantDao = Objects.requireNonNull(browserGrantDao, "browserGrantDao");
        this.cleanupQueueDao = Objects.requireNonNull(cleanupQueueDao, "cleanupQueueDao");
        this.tokenCleanupService = Objects.requireNonNull(tokenCleanupService, "tokenCleanupService");
        this.outboxService = Objects.requireNonNull(outboxService, "outboxService");
        this.keystoreAccess = Objects.requireNonNull(keystoreAccess, "keystoreAccess");
        this.denyLatch = Objects.requireNonNull(denyLatch, "denyLatch");
        this.auditService = Objects.requireNonNull(auditService, "auditService");
        this.cdsMaintenanceService = cdsMaintenanceService;
        this.startupReadySupplier = Objects.requireNonNull(startupReadySupplier, "startupReadySupplier");
        this.notificationSender = notificationSender;
        this.clock = clock != null ? clock : Clock.systemUTC();
    }

    private org.springframework.beans.factory.ObjectProvider<io.github.carlos_emr.carlos.integration.smart.service.SmartGrantRevocationCollaborator> smartRevocationProvider;
    private org.springframework.transaction.PlatformTransactionManager transactionManager;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setSmartGrantRevocation(
            org.springframework.beans.factory.ObjectProvider<io.github.carlos_emr.carlos.integration.smart.service.SmartGrantRevocationCollaborator> provider) {
        this.smartRevocationProvider = provider;
    }

    /**
     * Sets the transaction manager used for cleanup batches when no {@link ApplicationContext}
     * lookup is used.
     *
     * @param transactionManager PlatformTransactionManager transaction manager to use
     */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setTransactionManager(org.springframework.transaction.PlatformTransactionManager transactionManager) {
        this.transactionManager = transactionManager;
    }

    private io.github.carlos_emr.carlos.integration.smart.service.SmartGrantRevocationCollaborator resolveSmartRevocationIfOntario() {
        if (smartRevocationProvider == null || !availability.isOntarioBillingRegion()) {
            return null;
        }
        return smartRevocationProvider.getIfAvailable();
    }

    /**
     * Adapts Spring's {@link JavaMailSender} to {@link OneIdNotificationOutboxService.NotificationSender},
     * returning {@code null} whenever SMTP host configuration is absent or blank so outbox rows remain
     * {@code PENDING} rather than burning retries into {@code EXHAUSTED}.
     *
     * @param mailSender JavaMailSender optional Spring mail sender bean
     * @return NotificationSender active mail adapter or {@code null} when unconfigured
     */
    public static OneIdNotificationOutboxService.NotificationSender adaptJavaMailSender(JavaMailSender mailSender) {
        if (mailSender == null) {
            return null;
        }
        if (mailSender instanceof JavaMailSenderImpl impl) {
            String host = impl.getHost();
            if (host == null || host.isBlank() || host.startsWith("${")) {
                return null;
            }
        }
        return (recipientEmail, eventType, bodyText) -> {
            SimpleMailMessage message = new SimpleMailMessage();
            message.setTo(recipientEmail);
            message.setSubject("CARLOS EMR ONE ID Security Notice: " + eventType);
            message.setText(bodyText);
            try {
                mailSender.send(message);
            } catch (MailSendException failure) {
                throw SMTPEmailSender.deliveryFailure(failure);
            }
        };
    }

    @Override
    public void setApplicationContext(ApplicationContext applicationContext) {
        this.applicationContextRef.set(applicationContext);
    }

    /**
     * Starts the recurring background cleanup daemon thread (called by Spring {@code init-method}).
     */
    public synchronized void start() {
        if (executorRef.get() != null || !availability.isOntarioBillingRegion()) {
            return;
        }
        ScheduledExecutorService svc = Executors.newSingleThreadScheduledExecutor(runnable -> {
            Thread t = new Thread(runnable, "carlos-oneid-cleanup");
            t.setDaemon(true);
            return t;
        });
        svc.scheduleWithFixedDelay(
                this::invokeScheduledCycleSafely,
                SCHEDULE_INTERVAL_SECONDS,
                SCHEDULE_INTERVAL_SECONDS,
                TimeUnit.SECONDS);
        this.executorRef.set(svc);
    }

    /**
     * Stops the background cleanup daemon thread cleanly (called by Spring {@code destroy-method}).
     */
    public synchronized void stop() {
        ScheduledExecutorService svc = executorRef.getAndSet(null);
        if (svc != null) {
            svc.shutdownNow();
        }
    }

    private void invokeScheduledCycleSafely() {
        try {
            OneIdCleanupScheduler target = this;
            ApplicationContext ctx = this.applicationContextRef.get();
            if (ctx != null && ctx.containsBean("oneIdCleanupScheduler")) {
                target = ctx.getBean("oneIdCleanupScheduler", OneIdCleanupScheduler.class);
            }
            target.runCleanupCycle();
        } catch (Throwable failure) {
            // Whatever leaves this method, a missing class for example, would end the schedule until the next restart.
            logger.warn("ONE ID scheduled cleanup cycle encountered {}", failure.getClass().getSimpleName());
        }
    }

    /**
     * Runs one bounded cleanup and reconciliation cycle.
     *
     * <p>DB deny-latch reconciliation and expired-row purges commit inside a short local
     * transaction before outbound RFC 7009 HTTP revocations, notification delivery, and
     * {@code REQUIRES_NEW} audit recording execute, so a downstream failure never rolls back
     * committed revocations or holds a DB connection across network I/O.</p>
     *
     * @return CleanupCycleSummary counts for observability
     */
    public CleanupCycleSummary runCleanupCycle() {
        if (!availability.isOntarioBillingRegion()
                || !startupReadySupplier.getAsBoolean()
                || (cdsMaintenanceService != null && cdsMaintenanceService.isClinicalAccessBlocked())) {
            return new CleanupCycleSummary(true, 0, 0, 0, 0, 0, 0, 0);
        }

        Instant now = clock.instant();
        int[] dbCounts = runInTransactionIfAvailable(() -> {
            int reconciled = reconcileDenyLatches(now);
            Instant expiryCutoff = now.minus(EXPIRED_ROW_GRACE);
            int purgedAttempts = authAttemptDao.deleteExpiredBefore(expiryCutoff);
            int purgedJtis = consumedJtiDao.deleteExpiredBefore(expiryCutoff);
            int purgedGrants = browserGrantDao.deleteExpiredBefore(expiryCutoff);
            int purgedQueue = cleanupQueueDao.deleteCompletedRetainedBefore(now.minus(COMPLETED_CLEANUP_RETENTION));
            return new int[]{reconciled, purgedAttempts, purgedJtis, purgedGrants, purgedQueue};
        });
        int reconciled = dbCounts[0];
        int purgedAttempts = dbCounts[1];
        int purgedJtis = dbCounts[2];
        int purgedGrants = dbCounts[3];
        int purgedQueue = dbCounts[4];

        queueTokensOfEndedGrants(now);
        eraseTokensNoLongerValid(now);
        int revokedAck = processDueRevocationsOutsideTx();
        int delivered = processDueNotificationsOutsideTx();

        if (reconciled > 0 || purgedAttempts > 0 || purgedJtis > 0 || purgedGrants > 0 || purgedQueue > 0) {
            try {
                auditService.record(
                        profileLoader.getTrustRoots().getDeploymentId(),
                        "ONEID_CLEANUP_SWEEP",
                        "SUCCESS",
                        "COMPLETED",
                        null,
                        null,
                        null,
                        null,
                        null,
                        "reconciled=" + reconciled + " attempts=" + purgedAttempts
                                + " jtis=" + purgedJtis + " grants=" + purgedGrants);
            } catch (RuntimeException auditErr) {
                logger.warn("ONE ID cleanup sweep audit write failed: {}",
                        auditErr.getClass().getSimpleName());
            }
        }

        return new CleanupCycleSummary(
                false, reconciled, purgedAttempts, purgedJtis, purgedGrants, purgedQueue, revokedAck, delivered);
    }

    /** Its own short transaction: a failure here must not undo the purge or stop the revocations. */
    private void queueTokensOfEndedGrants(Instant now) {
        try {
            cleanupQueueDao.transitionHeldToPendingByEndedGrant(now, BATCH_LIMIT);
        } catch (RuntimeException queueErr) {
            logger.warn("ONE ID tokens of ended grants not queued for revocation due to {}",
                    queueErr.getClass().getSimpleName());
        }
    }

    /** On its own like the step before: a failure here must not stop the revocations. */
    private void eraseTokensNoLongerValid(Instant now) {
        try {
            cleanupQueueDao.eraseTokensRetainedBefore(now.minus(LONGEST_TOKEN_LIFE), now, BATCH_LIMIT);
        } catch (RuntimeException eraseErr) {
            logger.warn("ONE ID tokens that are no longer valid not erased due to {}",
                    eraseErr.getClass().getSimpleName());
        }
    }

    private int processDueRevocationsOutsideTx() {
        Optional<OneIdProfileRuntimeLoader.LoadedProfile> loadedOpt = profileLoader.loadActiveProfile();
        if (loadedOpt.isEmpty()) {
            return 0;
        }
        OneIdProfileConfig config = loadedOpt.get().config();
        OneIdRegistrationProfile profile = loadedOpt.get().profile();
        try {
            OneIdProfileRuntimeLoader.ProfileSecrets secrets = profileLoader.decryptSecrets(config);
            SSLContext ssl = profile.isOidcMtlsEnabled()
                    ? keystoreAccess.buildMtlsSslContext(
                            profile.getOidcMtlsKeystorePath(),
                            toChars(secrets.oidcMtlsKeystorePassword()),
                            profile.getOidcMtlsKeyAlias(),
                            null)
                    : null;
            return tokenCleanupService.processDueRevocations(
                    alias -> loadSigningKey(profile, secrets, alias),
                    BATCH_LIMIT,
                    ssl);
        } catch (RuntimeException revErr) {
            logger.warn("ONE ID background revocation sweep skipped due to {}",
                    revErr.getClass().getSimpleName());
            return 0;
        }
    }

    private int processDueNotificationsOutsideTx() {
        if (notificationSender != null) {
            return outboxService.processDueDeliveries(notificationSender, BATCH_LIMIT);
        }
        if (missingSenderLogged.compareAndSet(false, true)) {
            logger.warn("ONE ID notification outbox delivery skipped: no production NotificationSender configured");
        }
        return 0;
    }

    private <T> T runInTransactionIfAvailable(java.util.function.Supplier<T> work) {
        org.springframework.transaction.PlatformTransactionManager txManager = this.transactionManager;
        if (txManager == null) {
            ApplicationContext ctx = applicationContextRef.get();
            if (ctx != null) {
                try {
                    txManager = ctx.getBean(org.springframework.transaction.PlatformTransactionManager.class);
                } catch (org.springframework.beans.BeansException ignored) {
                    txManager = null;
                }
            }
        }
        if (txManager == null) {
            return work.get();
        }
        return new org.springframework.transaction.support.TransactionTemplate(txManager)
                .execute(status -> work.get());
    }

    private int reconcileDenyLatches(Instant now) {
        var smart = resolveSmartRevocationIfOntario();
        List<String> handles = denyLatch.snapshotPendingGrantReconciliations();
        List<String> handlesToClear = new ArrayList<>();
        for (String handleSha : handles) {
            Optional<OneIdBrowserGrant> grantOpt = browserGrantDao.findByGrantHandleSha256(handleSha);
            if (grantOpt.isPresent()) {
                OneIdBrowserGrant grant = grantOpt.get();
                if (!PrimarySessionCompletionService.GRANT_STATUS_REVOKED.equals(grant.getStatus())) {
                    grant.setStatus(PrimarySessionCompletionService.GRANT_STATUS_REVOKED);
                    grant.setEncryptedAccessToken(null);
                    grant.setUpdatedAt(now);
                    browserGrantDao.merge(grant);
                    cleanupQueueDao.transitionHeldToPendingByGrantId(grant.getId(), now);
                }
                if (smart != null) {
                    smart.revokeByOneIdBrowserGrantId(grant.getId(), "ONEID_DENY_LATCH_RECONCILED");
                }
            }
            handlesToClear.add(handleSha);
        }

        List<Integer> securityNos = denyLatch.snapshotPendingSecurityReconciliations();
        List<Integer> securityNosToClear = new ArrayList<>();
        for (Integer secNo : securityNos) {
            browserGrantDao.revokeActiveBySecurityNo(secNo, now);
            cleanupQueueDao.transitionHeldToPendingBySecurityNo(secNo, now);
            if (smart != null) {
                smart.revokeBySecurityNo(secNo, "ONEID_DENY_LATCH_RECONCILED");
            }
            securityNosToClear.add(secNo);
        }

        // Remove pending latch entries ONLY after transaction commits so rollbacks preserve retry work.
        Runnable clearReconciled = () -> {
            for (String h : handlesToClear) {
                denyLatch.markGrantReconciled(h);
            }
            for (Integer s : securityNosToClear) {
                denyLatch.markSecurityReconciled(s);
            }
        };
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    clearReconciled.run();
                }
            });
        } else {
            clearReconciled.run();
        }
        return handlesToClear.size() + securityNosToClear.size();
    }

    private RSAPrivateKey loadSigningKey(
            OneIdRegistrationProfile profile, OneIdProfileRuntimeLoader.ProfileSecrets secrets, String alias) {
        String effectiveAlias = (alias != null && !alias.isBlank()) ? alias : profile.getActiveSigningKeyAlias();
        char[] ksPass = toChars(secrets.signingKeystorePassword());
        char[] keyPass = secrets.signingKeyPassword() != null ? toChars(secrets.signingKeyPassword()) : ksPass;
        return keystoreAccess.loadValidatedRsaKey(
                profile.getSigningKeystorePath(), ksPass, keyPass, effectiveAlias).privateKey();
    }

    private static char[] toChars(String value) {
        return value == null ? new char[0] : value.toCharArray();
    }
}
