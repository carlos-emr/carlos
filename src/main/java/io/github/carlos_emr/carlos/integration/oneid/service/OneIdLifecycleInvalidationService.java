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

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.SecurityDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.integration.oneid.audit.OneIdSecurityAuditService;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdFeatureAvailability;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdAccountLinkDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdAccountLinkHistoryDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdBrowserGrantDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdProfileConfigDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdSecurityEpochDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdTokenCleanupQueueDao;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdAccountLink;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdAccountLinkHistory;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdExactBytes;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdProfileConfig;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdSecurityEpoch;
import io.github.carlos_emr.carlos.integration.oneid.protocol.OneIdTokenValidator;
import io.github.carlos_emr.carlos.integration.oneid.session.OneIdLoginPageBootstrap;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Lifecycle invalidation and post-maintenance reconciliation hooks wired into CARLOS account
 * administration actions ({@code SecurityDeleteController}, {@code SecurityUpdateController},
 * {@code MfaController}, provider/role updates, and admin "Disable &amp; Reconcile Links")
 * (§7.2).
 *
 * <p>Guarantees:</p>
 * <ul>
 *   <li>No-op with zero SQL outside Ontario ({@code billregion != ON}).</li>
 *   <li>Deleting a {@link Security} row deletes its active {@code oneid_account_link}, preserves
 *       {@code oneid_account_link_history}, advances {@code account_generation}, and revokes all
 *       grants across every node.</li>
 *   <li>Reassigning {@code security.provider_no} (even away and back later) permanently invalidates
 *       the prior link and advances {@code account_generation} so old links/grants can never revive.</li>
 *   <li>MFA reset advances {@code account_generation} and {@code direct_mode_generation} so active
 *       Direct ONE ID grants require fresh verification.</li>
 * </ul>
 *
 * @since 2026-12-05
 */
public class OneIdLifecycleInvalidationService {

    private static final Logger logger = MiscUtils.getLogger();

    /** Summary returned by {@link #disableAndReconcileLinks(Integer, String, String)}. */
    public record ReconciliationSummary(int disabledSwitches, int revokedLinks, int clearedTokens, String supportRef) {
    }

    private final OneIdFeatureAvailability availability;
    private final OneIdProfileRuntimeLoader profileLoader;
    private final OneIdProfileConfigDao profileConfigDao;
    private final OneIdAccountLinkDao accountLinkDao;
    private final OneIdAccountLinkHistoryDao linkHistoryDao;
    private final OneIdSecurityEpochDao securityEpochDao;
    private final OneIdBrowserGrantDao browserGrantDao;
    private final OneIdTokenCleanupQueueDao cleanupQueueDao;
    private final OneIdFederatedDenyLatch denyLatch;
    private final OneIdSecurityAuditService auditService;
    private final SecurityDao securityDao;
    private final ProviderDao providerDao;
    private final Clock clock;

    /**
     * Constructs the lifecycle invalidation service.
     */
    public OneIdLifecycleInvalidationService(
            OneIdFeatureAvailability availability,
            OneIdProfileRuntimeLoader profileLoader,
            OneIdProfileConfigDao profileConfigDao,
            OneIdAccountLinkDao accountLinkDao,
            OneIdAccountLinkHistoryDao linkHistoryDao,
            OneIdSecurityEpochDao securityEpochDao,
            OneIdBrowserGrantDao browserGrantDao,
            OneIdTokenCleanupQueueDao cleanupQueueDao,
            OneIdFederatedDenyLatch denyLatch,
            OneIdSecurityAuditService auditService,
            SecurityDao securityDao,
            ProviderDao providerDao,
            Clock clock) {
        this.availability = Objects.requireNonNull(availability, "availability");
        this.profileLoader = Objects.requireNonNull(profileLoader, "profileLoader");
        this.profileConfigDao = Objects.requireNonNull(profileConfigDao, "profileConfigDao");
        this.accountLinkDao = Objects.requireNonNull(accountLinkDao, "accountLinkDao");
        this.linkHistoryDao = Objects.requireNonNull(linkHistoryDao, "linkHistoryDao");
        this.securityEpochDao = Objects.requireNonNull(securityEpochDao, "securityEpochDao");
        this.browserGrantDao = Objects.requireNonNull(browserGrantDao, "browserGrantDao");
        this.cleanupQueueDao = Objects.requireNonNull(cleanupQueueDao, "cleanupQueueDao");
        this.denyLatch = Objects.requireNonNull(denyLatch, "denyLatch");
        this.auditService = Objects.requireNonNull(auditService, "auditService");
        this.securityDao = Objects.requireNonNull(securityDao, "securityDao");
        this.providerDao = Objects.requireNonNull(providerDao, "providerDao");
        this.clock = clock != null ? clock : Clock.systemUTC();
    }

    private org.springframework.beans.factory.ObjectProvider<io.github.carlos_emr.carlos.integration.smart.service.SmartGrantRevocationCollaborator> smartRevocationProvider;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setSmartGrantRevocation(
            org.springframework.beans.factory.ObjectProvider<io.github.carlos_emr.carlos.integration.smart.service.SmartGrantRevocationCollaborator> provider) {
        this.smartRevocationProvider = provider;
    }

    private io.github.carlos_emr.carlos.integration.smart.service.SmartGrantRevocationCollaborator resolveSmartRevocationIfOntario() {
        if (smartRevocationProvider == null || !availability.isOntarioBillingRegion()) {
            return null;
        }
        return smartRevocationProvider.getIfAvailable();
    }

    /**
     * Invoked when a {@code Security} account is hard-deleted in {@code SecurityDeleteController}.
     * Preserves {@code oneid_account_link_history} while removing the active link, bumping
     * {@code account_generation}, and revoking all grants/tokens for {@code securityNo}.
     *
     * @param securityNo      Integer deleted security_no
     * @param actorSecurityNo Integer admin security_no (nullable)
     * @param actorProviderNo String admin provider_no
     * @param remoteIp        String admin client IP
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void onSecurityDeleted(
            Integer securityNo, Integer actorSecurityNo, String actorProviderNo, String remoteIp) {
        if (!availability.isOntarioBillingRegion() || securityNo == null) {
            return;
        }
        severAccountLinkAndRevokeGrants(securityNo, "SECURITY_DELETED", actorSecurityNo, actorProviderNo, remoteIp);
    }

    /**
     * Invoked when a {@code Security} record is updated in {@code SecurityUpdateController}. If
     * {@code provider_no} changed or the account was marked expired, severs the ONE ID link and
     * bumps {@code account_generation} so reassigning away and back never revives old links/grants.
     *
     * @param securityNo      Integer updated security_no
     * @param oldProviderNo   String previous provider_no
     * @param newProviderNo   String new provider_no
     * @param accountExpired  boolean {@code true} if the updated record is expired
     * @param actorSecurityNo Integer admin security_no (nullable)
     * @param actorProviderNo String admin provider_no
     * @param remoteIp        String admin client IP
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void onSecurityUpdated(
            Integer securityNo,
            String oldProviderNo,
            String newProviderNo,
            boolean accountExpired,
            Integer actorSecurityNo,
            String actorProviderNo,
            String remoteIp) {
        if (!availability.isOntarioBillingRegion() || securityNo == null) {
            return;
        }
        boolean providerChanged = !Objects.equals(oldProviderNo, newProviderNo);
        if (providerChanged) {
            severAccountLinkAndRevokeGrants(
                    securityNo, "SECURITY_PROVIDER_REASSIGNED", actorSecurityNo, actorProviderNo, remoteIp);
        } else if (accountExpired) {
            bumpEpochAndRevokeGrantsOnly(securityNo, "SECURITY_EXPIRED", actorSecurityNo, actorProviderNo, remoteIp);
        }
    }

    /**
     * Invoked when an administrator resets a user's MFA secret in {@code MfaController}.
     * Advances ONLY the affected user's {@code account_generation} and revokes their active grants
     * (never advancing deployment-wide {@code direct_mode_generation}, so unrelated clinicians stay signed in).
     *
     * @param securityNo      Integer affected security_no
     * @param actorProviderNo String admin provider_no
     * @param remoteIp        String admin client IP
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void onMfaReset(Integer securityNo, String actorProviderNo, String remoteIp) {
        if (!availability.isOntarioBillingRegion() || securityNo == null) {
            return;
        }
        bumpEpochAndRevokeGrantsOnly(securityNo, "MFA_RESET", null, actorProviderNo, remoteIp);
    }

    /**
     * Invoked when a {@code Provider} is deactivated or their security roles/privileges change.
     *
     * @param providerNo      String affected provider_no
     * @param actorProviderNo String admin provider_no
     * @param remoteIp        String admin client IP
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void onProviderOrRoleChanged(String providerNo, String actorProviderNo, String remoteIp) {
        if (!availability.isOntarioBillingRegion() || providerNo == null || providerNo.isBlank()) {
            return;
        }
        var smart = resolveSmartRevocationIfOntario();
        if (smart != null) {
            smart.revokeByProviderNo(providerNo, "PROVIDER_OR_ROLE_CHANGED");
        }
        List<OneIdAccountLink> links = accountLinkDao.findByExpectedProviderNo(providerNo);
        for (OneIdAccountLink link : links) {
            bumpEpochAndRevokeGrantsOnly(
                    link.getSecurityNo(), "PROVIDER_OR_ROLE_CHANGED", null, actorProviderNo, remoteIp);
        }
    }

    /**
     * Executes the administrative <strong>"Disable &amp; Reconcile Links"</strong> bulk-maintenance
     * and post-CDS-import procedure (§7.2): disables all three independent ONE ID mode switches,
     * advances every mode generation, clears all stored encrypted access tokens and transitions
     * cleanup queue rows to {@code PENDING_REVOKE}, and removes any active link whose
     * {@code Security.providerNo != expectedProviderNo} or whose {@code Provider} is inactive.
     *
     * @param actorSecurityNo Integer admin security_no
     * @param reasonCode      String allowlisted non-PHI operational reason code
     * @param remoteIp        String admin client IP
     * @return ReconciliationSummary counts and audit supportRef
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ReconciliationSummary disableAndReconcileLinks(
            Integer actorSecurityNo, String reasonCode, String remoteIp) {
        String deploymentId = profileLoader.getTrustRoots().getDeploymentId();
        byte[] deployBytes = OneIdExactBytes.toUtf8Bytes(deploymentId);
        Instant now = clock.instant();
        String safeCode = normalizeReasonCode(reasonCode, "ADMIN_DISABLE_AND_RECONCILE");

        int disabledSwitches = 0;
        Optional<OneIdProfileConfig> cfgOpt = profileConfigDao.findByDeploymentIdForUpdate(deployBytes);
        if (cfgOpt.isPresent()) {
            OneIdProfileConfig cfg = cfgOpt.get();
            if (cfg.isDirectLoginEnabled()) {
                cfg.setDirectLoginEnabled(false);
                cfg.setDirectModeGeneration(cfg.getDirectModeGeneration() + 1L);
                disabledSwitches++;
            }
            if (cfg.isStepUpEnabled()) {
                cfg.setStepUpEnabled(false);
                cfg.setStepUpModeGeneration(cfg.getStepUpModeGeneration() + 1L);
                disabledSwitches++;
            }
            if (cfg.isGatewayEnabled()) {
                cfg.setGatewayEnabled(false);
                cfg.setGatewayModeGeneration(cfg.getGatewayModeGeneration() + 1L);
                disabledSwitches++;
            }
            cfg.setProfileGeneration(cfg.getProfileGeneration() + 1L);
            cfg.setUpdatedAt(now);
            profileConfigDao.merge(cfg);
            // A login page loaded before commit could otherwise cache the old switch again.
            runAfterCommit(OneIdLoginPageBootstrap::invalidateCache);
        }

        int clearedTokens = browserGrantDao.clearAccessTokensByDeployment(deployBytes, now);
        browserGrantDao.revokeAllNonRevokedByDeployment(deployBytes, now);
        cleanupQueueDao.transitionHeldToPendingByDeployment(deployBytes, now);
        var smart = resolveSmartRevocationIfOntario();
        if (smart != null) {
            smart.revokeAllOneIdBacked(safeCode);
        }

        int revokedLinks = 0;
        List<OneIdAccountLink> allLinks = accountLinkDao.findAllByDeploymentId(deployBytes);
        for (OneIdAccountLink link : allLinks) {
            Security sec = link.getSecurityNo() == null ? null : securityDao.find(link.getSecurityNo().intValue());
            Provider prov = (sec != null && sec.getProviderNo() != null)
                    ? providerDao.getProvider(sec.getProviderNo())
                    : null;
            boolean inconsistent = sec == null
                    || !Objects.equals(sec.getProviderNo(), link.getExpectedProviderNo())
                    || prov == null
                    || !"1".equals(prov.getStatus());
            if (inconsistent) {
                severAccountLinkAndRevokeGrants(
                        link.getSecurityNo(),
                        "BULK_RECONCILE_MISMATCH",
                        actorSecurityNo,
                        null,
                        remoteIp);
                revokedLinks++;
            } else {
                bumpEpochAndRevokeGrantsOnly(
                        link.getSecurityNo(),
                        safeCode,
                        actorSecurityNo,
                        null,
                        remoteIp);
            }
        }

        String supportRef = auditService.record(
                deploymentId,
                "ONEID_DISABLE_AND_RECONCILE",
                "SUCCESS",
                safeCode,
                null,
                actorSecurityNo,
                null,
                remoteIp,
                null,
                "reasonCode=" + safeCode + " revokedLinks=" + revokedLinks + " clearedTokens=" + clearedTokens);

        return new ReconciliationSummary(disabledSwitches, revokedLinks, clearedTokens, supportRef);
    }

    private void severAccountLinkAndRevokeGrants(
            Integer securityNo, String reasonCode, Integer actorSecurityNo, String actorProviderNo, String remoteIp) {
        Instant now = clock.instant();
        String deploymentId = profileLoader.getTrustRoots().getDeploymentId();
        byte[] deployBytes = OneIdExactBytes.toUtf8Bytes(deploymentId);
        String safeCode = normalizeReasonCode(reasonCode, "LIFECYCLE_UNLINK");

        Optional<OneIdAccountLink> linkOpt = accountLinkDao.findByDeploymentAndSecurityNo(deployBytes, securityNo);
        if (linkOpt.isPresent()) {
            OneIdAccountLink link = linkOpt.get();
            OneIdAccountLinkHistory history = new OneIdAccountLinkHistory();
            history.setDeploymentId(deployBytes);
            history.setSecurityNo(securityNo);
            history.setExpectedProviderNo(link.getExpectedProviderNo());
            history.setIssuerExact(link.getIssuerExact());
            history.setSubjectExact(link.getSubjectExact());
            history.setSubjectFingerprint(link.getSubjectFingerprint());
            history.setLinkGeneration(link.getLinkGeneration());
            history.setEventType("UNLINKED");
            history.setReasonCode(safeCode);
            history.setReasonNote(null);
            history.setSupportRef(OneIdSecurityAuditService.newSupportRef());
            history.setActorSecurityNo(actorSecurityNo);
            history.setEventTime(now);
            linkHistoryDao.persist(history);

            accountLinkDao.deleteByDeploymentAndSecurityNo(deployBytes, securityNo);
        }

        bumpEpochAndRevokeGrantsOnly(securityNo, safeCode, actorSecurityNo, actorProviderNo, remoteIp);
    }

    /**
     * Revokes active ONE ID browser grants and advances the account generation epoch when a local
     * credential or MFA state changes, guarded to Ontario billing regions so non-Ontario installs
     * never query absent {@code oneid_*} tables.
     *
     * <p>Users who change their own password or PIN in a session opened with ONE ID stay signed in:
     * the grant that session depends on moves to the new account generation. Every other grant of
     * the login ends, connections made with <em>Connect ONE ID</em> in the same session included.</p>
     *
     * @param securityNo      Integer CARLOS {@code security.security_no}
     * @param reasonCode      String non-PHI lifecycle reason token
     * @param actorSecurityNo Integer acting user's security_no (nullable)
     * @param actorProviderNo String acting provider number (nullable)
     * @param remoteIp        String client address (nullable)
     * @param keptGrantHandle String handle of the Direct ONE ID grant of the session to keep, or
     *                        {@code null} when every session of the login has to end
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void onAccountGrantsRevoked(Integer securityNo, String reasonCode, Integer actorSecurityNo,
            String actorProviderNo, String remoteIp, String keptGrantHandle) {
        if (!availability.isOntarioBillingRegion() || securityNo == null) {
            return;
        }
        bumpEpochAndRevokeGrantsOnly(
                securityNo, reasonCode, actorSecurityNo, actorProviderNo, remoteIp, keptGrantHandle);
    }

    private void bumpEpochAndRevokeGrantsOnly(
            Integer securityNo, String reasonCode, Integer actorSecurityNo, String actorProviderNo, String remoteIp) {
        bumpEpochAndRevokeGrantsOnly(securityNo, reasonCode, actorSecurityNo, actorProviderNo, remoteIp, null);
    }

    private void bumpEpochAndRevokeGrantsOnly(Integer securityNo, String reasonCode, Integer actorSecurityNo,
            String actorProviderNo, String remoteIp, String keptGrantHandle) {
        Instant now = clock.instant();
        String deploymentId = profileLoader.getTrustRoots().getDeploymentId();
        byte[] deployBytes = OneIdExactBytes.toUtf8Bytes(deploymentId);
        String safeCode = normalizeReasonCode(reasonCode, "LIFECYCLE_INVALIDATION");

        OneIdSecurityEpoch epoch = securityEpochDao.findBySecurityNoForUpdate(securityNo).orElse(null);
        long invalidatedGeneration;
        if (epoch == null) {
            epoch = new OneIdSecurityEpoch();
            epoch.setSecurityNo(securityNo);
            epoch.setAccountGeneration(2L);
            epoch.setUpdatedAt(now);
            securityEpochDao.persist(epoch);
            invalidatedGeneration = 1L;
        } else {
            invalidatedGeneration = epoch.getAccountGeneration();
            epoch.setAccountGeneration(invalidatedGeneration + 1L);
            epoch.setUpdatedAt(now);
            securityEpochDao.merge(epoch);
        }

        // In its new generation the kept grant passes the deny latch below, which stops at the old one.
        // It is moved only while it is still active, so a logout notice that came first stays in force.
        String keptHandleSha = keptGrantHandle == null
                ? null : OneIdTokenValidator.sha256Hex(OneIdExactBytes.toUtf8Bytes(keptGrantHandle));
        boolean sessionKept = keptHandleSha != null && browserGrantDao.moveActiveGrantToAccountGeneration(
                deployBytes, securityNo, keptHandleSha, invalidatedGeneration, epoch.getAccountGeneration(), now) == 1;
        if (sessionKept) {
            browserGrantDao.revokeOthersByDeploymentAndSecurityNo(deployBytes, securityNo, keptHandleSha, now);
        } else {
            browserGrantDao.revokeByDeploymentAndSecurityNo(deployBytes, securityNo, now);
        }
        // The grant of a kept session holds no token: every held one belongs to a grant that ends here.
        cleanupQueueDao.transitionHeldToPendingByDeploymentAndSecurityNo(deployBytes, securityNo, now);
        var smart = resolveSmartRevocationIfOntario();
        if (smart != null) {
            smart.revokeBySecurityNo(securityNo, safeCode);
        }
        // Scope local deny latch to invalidatedGeneration and defer until commit when inside a tx
        // so a rolled-back transaction never poisons the in-memory deny latch.
        runAfterCommit(() -> denyLatch.denySecurityNoUpToGeneration(securityNo, invalidatedGeneration, false));

        // Some callers know only the provider number of the person who acted, so the detail keeps it.
        String actor = actorProviderNo == null || actorProviderNo.isBlank()
                ? "" : " actorProviderNo=" + actorProviderNo;
        try {
            auditService.record(
                    deploymentId,
                    "ONEID_LIFECYCLE_INVALIDATION",
                    "SUCCESS",
                    safeCode,
                    securityNo,
                    actorSecurityNo,
                    null,
                    remoteIp,
                    null,
                    "reasonCode=" + safeCode + actor + (sessionKept ? " currentSession=kept" : ""));
        } catch (RuntimeException auditErr) {
            logger.warn("Lifecycle audit write failed after ONE ID invalidation: {}",
                    auditErr.getClass().getSimpleName());
        }
    }

    private static void runAfterCommit(Runnable action) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            action.run();
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                action.run();
            }
        });
    }

    /**
     * Maps any supplied operational reason strictly to an allowlisted uppercase non-PHI code token
     * so free text (which could accidentally contain PHI) is never persisted to audit/history tables.
     */
    public static String normalizeReasonCode(String raw, String defaultCode) {
        if (raw == null || raw.isBlank()) {
            return defaultCode;
        }
        String candidate = raw.trim().toUpperCase(java.util.Locale.ROOT);
        if (candidate.matches("^[A-Z0-9_.-]{1,64}$")) {
            return candidate;
        }
        return defaultCode;
    }
}
