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
package io.github.carlos_emr.carlos.integration.smart.service;

import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdBrowserGrantDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdTokenCleanupQueueDao;
import io.github.carlos_emr.carlos.integration.smart.config.SmartFeatureAvailability;
import io.github.carlos_emr.carlos.integration.smart.crypto.SmartJwtAssertionVerifier;
import io.github.carlos_emr.carlos.integration.smart.dao.SmartAuthorizationDao;
import io.github.carlos_emr.carlos.integration.smart.dao.SmartClientDao;
import io.github.carlos_emr.carlos.integration.smart.dao.SmartLaunchContextDao;
import io.github.carlos_emr.carlos.integration.smart.dao.SmartPlatformConfigDao;
import io.github.carlos_emr.carlos.utility.DatabaseWriteConflict;
import jakarta.persistence.LockModeType;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.function.IntSupplier;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Lazy revocation collaborator wired into all seven CARLOS account and Ontario
 * ONE ID revocation lifecycles.
 *
 * <p>Whenever a CARLOS login,
 * provider, ONE ID browser grant, account link, profile configuration, mode switch, UAO authority,
 * or deny-latch reconciliation invalidates credentials, every matching SMART launch context,
 * authorization code, access token, and refresh token family is revoked atomically.</p>
 *
 * @since 2026-12-21
 */
public class SmartGrantRevocationCollaborator {

    private static final int MAX_LOCK_RETRY_ATTEMPTS = 3;
    private static final int PROVIDER_BATCH_SIZE = 500;
    private static final SecureRandom BACKOFF_RANDOM = new SecureRandom();

    private final SmartFeatureAvailability availability;
    private final SmartAuthorizationDao authorizationDao;
    private final SmartLaunchContextDao launchContextDao;
    private final Clock clock;
    private SmartClientDao clientDao;
    private SmartPlatformConfigDao platformConfigDao;
    private SmartAuthorizationService authorizationService;
    private SmartJwtAssertionVerifier jwtAssertionVerifier;
    private PlatformTransactionManager transactionManager;

    /**
     * Constructs the SMART revocation collaborator.
     *
     * @param availability     SmartFeatureAvailability Ontario billing region guard
     * @param authorizationDao SmartAuthorizationDao SMART grants DAO
     * @param launchContextDao SmartLaunchContextDao SMART launch handles DAO
     * @param clock            Clock UTC clock
     */
    public SmartGrantRevocationCollaborator(
            SmartFeatureAvailability availability,
            SmartAuthorizationDao authorizationDao,
            SmartLaunchContextDao launchContextDao,
            Clock clock) {
        this.availability = Objects.requireNonNull(availability, "availability");
        this.authorizationDao = Objects.requireNonNull(authorizationDao, "authorizationDao");
        this.launchContextDao = Objects.requireNonNull(launchContextDao, "launchContextDao");
        this.clock = clock != null ? clock : Clock.systemUTC();
    }

    /** Injects optional {@link SmartClientDao} to serialize per-client revocations with consent issuance. */
    @Autowired(required = false)
    public void setClientDao(SmartClientDao clientDao) {
        this.clientDao = clientDao;
    }

    /** Injects optional {@link SmartPlatformConfigDao} to serialize global revocations with token issuance/refresh. */
    @Autowired(required = false)
    public void setPlatformConfigDao(SmartPlatformConfigDao platformConfigDao) {
        this.platformConfigDao = platformConfigDao;
    }

    /** Injects optional {@link SmartAuthorizationService} to evict in-memory staged consents on revocation. */
    @Autowired(required = false)
    public void setAuthorizationService(SmartAuthorizationService authorizationService) {
        this.authorizationService = authorizationService;
    }

    /** Injects optional {@link SmartJwtAssertionVerifier} to evict cached remote JWKS on client revocation. */
    @Autowired(required = false)
    public void setJwtAssertionVerifier(SmartJwtAssertionVerifier jwtAssertionVerifier) {
        this.jwtAssertionVerifier = jwtAssertionVerifier;
    }

    /** Injects optional {@link PlatformTransactionManager} to retry transient InnoDB lock/deadlock failures cleanly. */
    @Autowired(required = false)
    public void setTransactionManager(PlatformTransactionManager transactionManager) {
        this.transactionManager = transactionManager;
    }

    /**
     * Revokes all SMART authorizations and unconsumed launch handles for a {@code security_no}.
     *
     * @param securityNo Integer CARLOS {@code security.security_no}
     * @param reason     String non-PHI revocation reason token
     * @return int number of revoked SMART authorization rows
     */
    public int revokeBySecurityNo(Integer securityNo, String reason) {
        if (securityNo == null) {
            return 0;
        }
        return executeRevocationWithRetry(() -> {
            Instant now = clock.instant();
            launchContextDao.invalidateBySecurityNo(securityNo, now);
            return authorizationDao.revokeBySecurityNo(securityNo, safeReason(reason), now);
        });
    }

    /**
     * Revokes all SMART authorizations for a CARLOS {@code provider_no}.
     *
     * @param providerNo String CARLOS {@code provider.provider_no}
     * @param reason     String non-PHI revocation reason token
     * @return int number of revoked SMART authorization rows
     */
    public int revokeByProviderNo(String providerNo, String reason) {
        if (providerNo == null || providerNo.isBlank()) {
            return 0;
        }
        String trimmed = providerNo.trim();
        return executeRevocationWithRetry(() -> {
            Instant now = clock.instant();
            launchContextDao.invalidateByProviderNo(trimmed, now);
            return authorizationDao.revokeByProviderNo(trimmed, safeReason(reason), now);
        });
    }

    /**
     * Withdraws launches and grants for a role change in bounded batches. All batches join
     * the privilege write transaction so a failure rolls back the entire change.
     *
     * @param providerNos sorted, distinct provider numbers including the direct privilege target
     * @param reason non-PHI revocation reason token
     * @return number of revoked SMART authorization rows
     */
    public int revokeByProviderNos(List<String> providerNos, String reason) {
        if (providerNos.isEmpty()) {
            return 0;
        }
        return executeRevocationWithRetry(() -> {
            Instant now = clock.instant();
            String reasonCode = safeReason(reason);
            int revoked = 0;
            for (int start = 0; start < providerNos.size(); start += PROVIDER_BATCH_SIZE) {
                List<String> batch = providerNos.subList(start, Math.min(start + PROVIDER_BATCH_SIZE, providerNos.size()));
                launchContextDao.invalidateByProviderNos(batch, now);
                revoked += authorizationDao.revokeByProviderNos(batch, reasonCode, now);
            }
            return revoked;
        });
    }

    /**
     * Revokes all SMART authorizations and launch handles tied to a specific ONE ID browser grant id.
     *
     * @param oneIdBrowserGrantId Long {@code oneid_browser_grant.id}
     * @param reason              String non-PHI revocation reason token
     * @return int number of revoked SMART authorization rows
     */
    public int revokeByOneIdBrowserGrantId(Long oneIdBrowserGrantId, String reason) {
        if (oneIdBrowserGrantId == null) {
            return 0;
        }
        return executeRevocationWithRetry(() -> {
            Instant now = clock.instant();
            launchContextDao.invalidateByOneIdBrowserGrantId(oneIdBrowserGrantId, now);
            return authorizationDao.revokeByOneIdBrowserGrantId(oneIdBrowserGrantId, safeReason(reason), now);
        });
    }

    /**
     * Revokes all active SMART authorizations, invalidates client-bound launch contexts, evicts
     * staged in-memory consents, and evicts cached remote JWKS belonging to a specific OAuth2
     * {@code client_id}.
     *
     * @param clientId String OAuth2 client identifier
     * @param reason   String non-PHI revocation reason token
     * @return int number of revoked SMART authorization rows
     */
    public int revokeByClientId(String clientId, String reason) {
        if (clientId == null || clientId.isBlank()) {
            return 0;
        }
        String trimmed = clientId.trim();
        return executeRevocationWithRetry(() -> {
            Instant now = clock.instant();
            String canonicalClientId = resolveCanonicalClientIdForLock(trimmed);
            if (authorizationService != null) {
                authorizationService.invalidatePendingConsentsByClientId(canonicalClientId);
            }
            launchContextDao.invalidateByClientId(canonicalClientId, now);
            int revoked = authorizationDao.revokeByClientId(canonicalClientId, safeReason(reason), now);
            runAfterCommitOrNow(() -> {
                if (authorizationService != null) {
                    authorizationService.invalidatePendingConsentsByClientId(canonicalClientId);
                }
                if (jwtAssertionVerifier != null) {
                    jwtAssertionVerifier.invalidateClientJwks(canonicalClientId);
                }
            });
            return revoked;
        });
    }

    private String resolveCanonicalClientIdForLock(String clientId) {
        if (clientDao == null) {
            return clientId;
        }
        var locked = clientDao.findByClientIdWithLock(clientId, LockModeType.PESSIMISTIC_WRITE);
        if (locked.isEmpty()) {
            locked = clientDao.findByClientIdCaseInsensitive(clientId, LockModeType.PESSIMISTIC_WRITE);
        }
        return locked.map(io.github.carlos_emr.carlos.integration.smart.model.SmartClient::getClientId).orElse(clientId);
    }

    /**
     * Revokes all active SMART authorizations and unconsumed launch contexts bound to a specific
     * patient {@code demographic_no} (e.g. when a global {@code _all} patient lockout is applied).
     *
     * @param demographicNo Integer target patient demographic number
     * @param reason        String non-PHI revocation reason token
     * @return int number of revoked SMART authorization rows
     */
    public int revokeByDemographicNo(Integer demographicNo, String reason) {
        if (demographicNo == null || demographicNo <= 0) {
            return 0;
        }
        return executeRevocationWithRetry(() -> {
            Instant now = clock.instant();
            if (authorizationService != null) {
                authorizationService.invalidatePendingConsentsByDemographicNo(demographicNo);
            }
            launchContextDao.invalidateByDemographicNo(demographicNo, now);
            int revoked = authorizationDao.revokeByDemographicNo(demographicNo, safeReason(reason), now);
            runAfterCommitOrNow(() -> {
                if (authorizationService != null) {
                    authorizationService.invalidatePendingConsentsByDemographicNo(demographicNo);
                }
            });
            return revoked;
        });
    }

    /**
     * Withdraws this browser's launches and non-offline grants. Another node may still
     * hold a live session for the same account, so never infer ownership from security_no.
     *
     * @param grantIds grant identifiers issued during this session
     * @param launchHashes digests of the session's launch handles
     * @return number of revoked authorizations
     */
    public int revokeSessionOnLogout(List<String> grantIds, List<String> launchHashes) {
        if (grantIds.isEmpty() && launchHashes.isEmpty()) {
            return 0;
        }
        return executeRevocationWithRetry(() -> {
            Instant now = clock.instant();
            if (!launchHashes.isEmpty()) {
                launchContextDao.invalidateByTokenHashes(launchHashes, now);
            }
            return grantIds.isEmpty() ? 0
                    : authorizationDao.revokeNonOfflineByGrantIds(grantIds, "CLINICIAN_LOGOUT", now);
        });
    }

    /**
     * Revokes every active SMART authorization and unconsumed launch handle across the deployment,
     * covering both native MFA and ONE ID-backed sessions.
     *
     * @param reason String non-PHI revocation reason token
     * @return int number of revoked SMART authorization rows
     */
    public int revokeAll(String reason) {
        return executeRevocationWithRetry(() -> {
            Instant now = clock.instant();
            if (platformConfigDao != null) {
                platformConfigDao.findSingletonForUpdate();
            }
            if (authorizationService != null) {
                authorizationService.invalidateAllPendingConsents();
            }
            launchContextDao.invalidateAll(now);
            int revoked = authorizationDao.revokeAll(safeReason(reason), now);
            runAfterCommitOrNow(() -> {
                if (authorizationService != null) {
                    authorizationService.invalidateAllPendingConsents();
                }
            });
            return revoked;
        });
    }

    private int executeRevocationWithRetry(IntSupplier action) {
        if (transactionManager == null || TransactionSynchronizationManager.isActualTransactionActive()) {
            return action.getAsInt();
        }
        TransactionTemplate txTemplate = new TransactionTemplate(transactionManager);
        txTemplate.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        txTemplate.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRED);
        for (int attempt = 1; ; attempt++) {
            try {
                int[] revoked = new int[1];
                txTemplate.executeWithoutResult(status -> revoked[0] = action.getAsInt());
                return revoked[0];
            } catch (RuntimeException ex) {
                if (!DatabaseWriteConflict.isConflict(ex) || attempt >= MAX_LOCK_RETRY_ATTEMPTS) {
                    throw ex;
                }
                sleepBackoff(attempt);
            }
        }
    }

    private static void sleepBackoff(int attempt) {
        long delayMs = 10L + BACKOFF_RANDOM.nextInt(Math.max(1, 30 * attempt));
        try {
            Thread.sleep(delayMs);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
    }

    private static void runAfterCommitOrNow(Runnable action) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    action.run();
                }
            });
            return;
        }
        action.run();
    }

    /**
     * Revokes every ONE ID-backed SMART authorization across the deployment (used on ONE ID profile
     * activation, mode switch disablement, or bulk disable-and-reconcile).
     *
     * @param reason String non-PHI revocation reason token
     * @return int number of revoked SMART authorization rows
     */
    public int revokeAllOneIdBacked(String reason) {
        return executeRevocationWithRetry(() -> {
            Instant now = clock.instant();
            launchContextDao.invalidateAllOneIdBacked(now);
            return authorizationDao.revokeAllOneIdBacked(safeReason(reason), now);
        });
    }

    /**
     * Atomically revokes a provider's ONE ID browser grants, queued tokens, and ONE ID-backed SMART
     * authorizations in one transaction boundary when a UAO authority is deactivated.
     *
     * @param browserGrantDao OneIdBrowserGrantDao optional ONE ID grant DAO
     * @param cleanupQueueDao OneIdTokenCleanupQueueDao optional ONE ID cleanup queue DAO
     * @param deploymentBytes byte[] UTF-8 deployment id
     * @param providerNo      String provider whose UAO authority was deactivated
     * @param uaoUpi          String deactivated UAO UPI
     * @return int number of revoked SMART authorization rows
     */
    public int revokeOnUaoDeactivation(
            OneIdBrowserGrantDao browserGrantDao,
            OneIdTokenCleanupQueueDao cleanupQueueDao,
            byte[] deploymentBytes,
            String providerNo,
            String uaoUpi) {
        if (!availability.isOntarioBillingRegion() || providerNo == null || providerNo.isBlank()) {
            return 0;
        }
        String trimmed = providerNo.trim();
        return executeRevocationWithRetry(() -> {
            Instant now = clock.instant();
            if (browserGrantDao != null && deploymentBytes != null && uaoUpi != null) {
                browserGrantDao.revokeByDeploymentProviderAndUao(deploymentBytes, trimmed, uaoUpi, now);
            }
            if (cleanupQueueDao != null && deploymentBytes != null && uaoUpi != null) {
                cleanupQueueDao.transitionHeldToPendingByRevokedProviderAndUao(deploymentBytes, trimmed, uaoUpi, now);
            }
            launchContextDao.invalidateOneIdBackedByProviderNo(trimmed, now);
            return authorizationDao.revokeOneIdBackedByProviderNo(trimmed, "ONEID_UAO_DEACTIVATED", now);
        });
    }

    private static String safeReason(String reason) {
        if (reason == null || reason.isBlank()) {
            return "LIFECYCLE_REVOKED";
        }
        String trimmed = reason.trim();
        return trimmed.length() > 64 ? trimmed.substring(0, 64) : trimmed;
    }
}
