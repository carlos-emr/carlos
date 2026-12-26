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
import io.github.carlos_emr.carlos.integration.smart.dao.SmartAuthorizationDao;
import io.github.carlos_emr.carlos.integration.smart.dao.SmartLaunchContextDao;
import java.time.Clock;
import java.time.Instant;
import java.util.Objects;
import org.springframework.transaction.annotation.Transactional;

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

    private final SmartFeatureAvailability availability;
    private final SmartAuthorizationDao authorizationDao;
    private final SmartLaunchContextDao launchContextDao;
    private final Clock clock;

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

    /**
     * Revokes all SMART authorizations and unconsumed launch handles for a {@code security_no}.
     *
     * @param securityNo Integer CARLOS {@code security.security_no}
     * @param reason     String non-PHI revocation reason token
     * @return int number of revoked SMART authorization rows
     */
    @Transactional
    public int revokeBySecurityNo(Integer securityNo, String reason) {
        if (securityNo == null) {
            return 0;
        }
        Instant now = clock.instant();
        launchContextDao.invalidateBySecurityNo(securityNo, now);
        return authorizationDao.revokeBySecurityNo(securityNo, safeReason(reason), now);
    }

    /**
     * Revokes all SMART authorizations for a CARLOS {@code provider_no}.
     *
     * @param providerNo String CARLOS {@code provider.provider_no}
     * @param reason     String non-PHI revocation reason token
     * @return int number of revoked SMART authorization rows
     */
    @Transactional
    public int revokeByProviderNo(String providerNo, String reason) {
        if (providerNo == null || providerNo.isBlank()) {
            return 0;
        }
        Instant now = clock.instant();
        String trimmed = providerNo.trim();
        launchContextDao.invalidateByProviderNo(trimmed, now);
        return authorizationDao.revokeByProviderNo(trimmed, safeReason(reason), now);
    }

    /**
     * Revokes all SMART authorizations and launch handles tied to a specific ONE ID browser grant id.
     *
     * @param oneIdBrowserGrantId Long {@code oneid_browser_grant.id}
     * @param reason              String non-PHI revocation reason token
     * @return int number of revoked SMART authorization rows
     */
    @Transactional
    public int revokeByOneIdBrowserGrantId(Long oneIdBrowserGrantId, String reason) {
        if (oneIdBrowserGrantId == null) {
            return 0;
        }
        Instant now = clock.instant();
        launchContextDao.invalidateByOneIdBrowserGrantId(oneIdBrowserGrantId, now);
        return authorizationDao.revokeByOneIdBrowserGrantId(oneIdBrowserGrantId, safeReason(reason), now);
    }

    /**
     * Revokes all active SMART authorizations belonging to a specific OAuth2 {@code client_id}.
     *
     * @param clientId String OAuth2 client identifier
     * @param reason   String non-PHI revocation reason token
     * @return int number of revoked SMART authorization rows
     */
    @Transactional
    public int revokeByClientId(String clientId, String reason) {
        if (clientId == null || clientId.isBlank()) {
            return 0;
        }
        Instant now = clock.instant();
        return authorizationDao.revokeByClientId(clientId.trim(), safeReason(reason), now);
    }

    /**
     * Invalidates unconsumed EHR launch handles and revokes session-bound (non-{@code offline_access})
     * SMART authorizations for a clinician login upon explicit CARLOS logout.
     *
     * @param securityNo Integer CARLOS {@code security.security_no}
     * @return int number of revoked SMART authorization rows
     */
    @Transactional
    public int revokeNativeSessionOnLogout(Integer securityNo) {
        if (securityNo == null) {
            return 0;
        }
        Instant now = clock.instant();
        launchContextDao.invalidateBySecurityNo(securityNo, now);
        return authorizationDao.revokeNonOfflineBySecurityNo(securityNo, "CLINICIAN_LOGOUT", now);
    }

    /**
     * Revokes every active SMART authorization and unconsumed launch handle across the deployment,
     * covering both native MFA and ONE ID-backed sessions.
     *
     * @param reason String non-PHI revocation reason token
     * @return int number of revoked SMART authorization rows
     */
    @Transactional
    public int revokeAll(String reason) {
        Instant now = clock.instant();
        launchContextDao.invalidateAll(now);
        return authorizationDao.revokeAll(safeReason(reason), now);
    }

    /**
     * Revokes every ONE ID-backed SMART authorization across the deployment (used on ONE ID profile
     * activation, mode switch disablement, or bulk disable-and-reconcile).
     *
     * @param reason String non-PHI revocation reason token
     * @return int number of revoked SMART authorization rows
     */
    @Transactional
    public int revokeAllOneIdBacked(String reason) {
        Instant now = clock.instant();
        launchContextDao.invalidateAllOneIdBacked(now);
        return authorizationDao.revokeAllOneIdBacked(safeReason(reason), now);
    }

    /**
     * Atomically revokes a provider's ONE ID browser grants, queued tokens, and ONE ID-backed SMART
     * authorizations in one {@code @Transactional} boundary when a UAO authority is deactivated.
     *
     * @param browserGrantDao OneIdBrowserGrantDao optional ONE ID grant DAO
     * @param cleanupQueueDao OneIdTokenCleanupQueueDao optional ONE ID cleanup queue DAO
     * @param deploymentBytes byte[] UTF-8 deployment id
     * @param providerNo      String provider whose UAO authority was deactivated
     * @param uaoUpi          String deactivated UAO UPI
     * @return int number of revoked SMART authorization rows
     */
    @Transactional
    public int revokeOnUaoDeactivation(
            OneIdBrowserGrantDao browserGrantDao,
            OneIdTokenCleanupQueueDao cleanupQueueDao,
            byte[] deploymentBytes,
            String providerNo,
            String uaoUpi) {
        if (!availability.isOntarioBillingRegion() || providerNo == null || providerNo.isBlank()) {
            return 0;
        }
        Instant now = clock.instant();
        String trimmed = providerNo.trim();
        if (browserGrantDao != null && deploymentBytes != null && uaoUpi != null) {
            browserGrantDao.revokeByDeploymentProviderAndUao(deploymentBytes, trimmed, uaoUpi, now);
        }
        if (cleanupQueueDao != null && deploymentBytes != null && uaoUpi != null) {
            cleanupQueueDao.transitionHeldToPendingByRevokedProviderAndUao(deploymentBytes, trimmed, uaoUpi, now);
        }
        launchContextDao.invalidateOneIdBackedByProviderNo(trimmed, now);
        return authorizationDao.revokeOneIdBackedByProviderNo(trimmed, "ONEID_UAO_DEACTIVATED", now);
    }

    private static String safeReason(String reason) {
        if (reason == null || reason.isBlank()) {
            return "LIFECYCLE_REVOKED";
        }
        String trimmed = reason.trim();
        return trimmed.length() > 64 ? trimmed.substring(0, 64) : trimmed;
    }
}
