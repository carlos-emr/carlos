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

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import io.github.carlos_emr.carlos.commn.dao.SecurityDao;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsImportMaintenanceService;
import io.github.carlos_emr.carlos.integration.oneid.audit.OneIdSecurityAuditService;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdRegistrationProfile;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdAuthAttemptDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdBrowserGrantDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdTokenCleanupQueueDao;
import io.github.carlos_emr.carlos.integration.oneid.dto.OneIdVerifiedLogoutToken;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdAuthAttempt;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdBrowserGrant;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdExactBytes;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdProfileConfig;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdTokenCleanupQueue;
import io.github.carlos_emr.carlos.integration.oneid.protocol.OneIdKeystoreAccess;
import io.github.carlos_emr.carlos.integration.oneid.protocol.OneIdRevocationClient;
import io.github.carlos_emr.carlos.integration.oneid.protocol.OneIdTokenValidationException;
import io.github.carlos_emr.carlos.integration.oneid.protocol.OneIdTokenValidator;
import io.github.carlos_emr.carlos.integration.oneid.session.OneIdAssuranceCookie;
import io.github.carlos_emr.carlos.integration.oneid.session.PrimarySessionCompletionService;
import io.github.carlos_emr.carlos.login.NativeLocalAuthBridge;
import io.github.carlos_emr.carlos.managers.SecurityManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SessionConstants;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import javax.net.ssl.SSLContext;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.security.interfaces.RSAPrivateKey;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Supplier;

/**
 * Orchestrates distinct Disconnect, Self-Unlink, Full CARLOS Logout (including bounded 3s RFC 7009
 * revocation, `/oidc/connect/endSession` redirect, and CDS maintenance/DB-failure deny-latch
 * failover), passive {@code /oneId/logoutReturn}, and optional inbound Back-Channel Logout 1.0
 * (§7.2).
 *
 * @since 2026-12-05
 */
public class OneIdLogoutService {

    private static final Logger logger = MiscUtils.getLogger();

    /** Grant status recorded when a clinician disconnects a Step-Up session while keeping local login alive. */
    public static final String GRANT_STATUS_DISCONNECTED = "DISCONNECTED";

    /** Bounded synchronous RFC 7009 revocation timeout during browser logout. */
    public static final Duration BROWSER_REVOKE_TIMEOUT = Duration.ofSeconds(3);

    /** Conservative ceiling for end-session redirect URL (stays safely inside nginx 16k header buffer). */
    public static final int MAX_END_SESSION_REDIRECT_CHARS = 12_288;

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final HexFormat LOWER_HEX = HexFormat.of();

    /** Result of {@link #disconnect(HttpServletRequest, HttpServletResponse, String)}. */
    public record DisconnectOutcome(boolean success, boolean localSessionInvalidated, String reasonCode, String supportRef) {
    }

    /** Result of {@link #unlinkSelf(HttpServletRequest, HttpServletResponse, String, String, String)}. */
    public record UnlinkOutcome(boolean success, String reasonCode, String supportRef) {
    }

    /** Result of {@link #handleFullCarlosLogout(HttpServletRequest, HttpServletResponse, String)}. */
    public record FullLogoutOutcome(
            boolean hadFederatedGrant,
            String endSessionRedirectUrl,
            boolean brokerLogoutDeferred,
            String revocationStatus) {
    }

    /** Passive view model rendered on {@code GET /oneId/logoutReturn}. */
    public record LogoutReturnState(
            boolean localLogoutComplete,
            String revocationStatus,
            String brokerLogoutStatus,
            boolean stateVerified) {
    }

    /** Result of {@code POST /oneId/backchannelLogout}. */
    public record BackchannelLogoutOutcome(int httpStatus, String errorCode) {
    }

    private record LogoutReturnRecord(String revocationStatus, Instant createdAt) {
    }

    /** Flow type stored in {@code oneid_auth_attempt} for cluster-wide passive logout-return verification. */
    public static final String FLOW_LOGOUT_RETURN = "LOGOUT_RETURN";

    /** Pending status for an unconsumed broker end-session logout-return state row. */
    public static final String STATUS_LOGOUT_PENDING = "LOGOUT_PENDING";

    /** Consumed status after {@code GET /oneId/logoutReturn} atomically verified the broker return state. */
    public static final String STATUS_LOGOUT_CONFIRMED = "LOGOUT_CONFIRMED";

    /** TTL for broker end-session logout-return verification state. */
    public static final Duration LOGOUT_RETURN_TTL = Duration.ofMinutes(5);

    private final OneIdProfileRuntimeLoader profileLoader;
    private final OneIdBrowserGrantDao browserGrantDao;
    private final OneIdTokenCleanupQueueDao cleanupQueueDao;
    private final OneIdTokenCleanupService tokenCleanupService;
    private final OneIdAccountLinkService accountLinkService;
    private final OneIdTokenValidator tokenValidator;
    private final OneIdKeystoreAccess keystoreAccess;
    private final OneIdFederatedDenyLatch denyLatch;
    private final OneIdSecurityAuditService auditService;
    private final SecurityDao securityDao;
    private final SecurityManager securityManager;
    private final CdsImportMaintenanceService cdsMaintenanceService;
    private final OneIdAuthAttemptDao authAttemptDao;
    private OneIdRateLimiter rateLimiter;
    private PlatformTransactionManager transactionManager;
    private final Clock clock;

    /** Node-local fallback cache used only when no shared {@code authAttemptDao} is injected or during store failover. */
    private final Cache<String, LogoutReturnRecord> logoutReturnStates = Caffeine.newBuilder()
            .maximumSize(5_000)
            .expireAfterWrite(LOGOUT_RETURN_TTL)
            .build();

    /**
     * Constructs the ONE ID logout, disconnect, unlink, and back-channel logout service without
     * shared logout-return persistence (uses node-local cache fallback).
     */
    public OneIdLogoutService(
            OneIdProfileRuntimeLoader profileLoader,
            OneIdBrowserGrantDao browserGrantDao,
            OneIdTokenCleanupQueueDao cleanupQueueDao,
            OneIdTokenCleanupService tokenCleanupService,
            OneIdAccountLinkService accountLinkService,
            OneIdTokenValidator tokenValidator,
            OneIdKeystoreAccess keystoreAccess,
            OneIdFederatedDenyLatch denyLatch,
            OneIdSecurityAuditService auditService,
            SecurityDao securityDao,
            SecurityManager securityManager,
            CdsImportMaintenanceService cdsMaintenanceService,
            Clock clock) {
        this(profileLoader, browserGrantDao, cleanupQueueDao, tokenCleanupService, accountLinkService,
                tokenValidator, keystoreAccess, denyLatch, auditService, securityDao, securityManager,
                cdsMaintenanceService, null, null, null, clock);
    }

    /**
     * Constructs the ONE ID logout, disconnect, unlink, and back-channel logout service with shared
     * database-backed logout-return state verification across cluster nodes.
     */
    public OneIdLogoutService(
            OneIdProfileRuntimeLoader profileLoader,
            OneIdBrowserGrantDao browserGrantDao,
            OneIdTokenCleanupQueueDao cleanupQueueDao,
            OneIdTokenCleanupService tokenCleanupService,
            OneIdAccountLinkService accountLinkService,
            OneIdTokenValidator tokenValidator,
            OneIdKeystoreAccess keystoreAccess,
            OneIdFederatedDenyLatch denyLatch,
            OneIdSecurityAuditService auditService,
            SecurityDao securityDao,
            SecurityManager securityManager,
            CdsImportMaintenanceService cdsMaintenanceService,
            OneIdAuthAttemptDao authAttemptDao,
            Clock clock) {
        this(profileLoader, browserGrantDao, cleanupQueueDao, tokenCleanupService, accountLinkService,
                tokenValidator, keystoreAccess, denyLatch, auditService, securityDao, securityManager,
                cdsMaintenanceService, authAttemptDao, null, null, clock);
    }

    /**
     * Constructs the ONE ID logout, disconnect, unlink, and back-channel logout service with
     * rate limiting and programmatic transaction demarcation for back-channel logout.
     */
    public OneIdLogoutService(
            OneIdProfileRuntimeLoader profileLoader,
            OneIdBrowserGrantDao browserGrantDao,
            OneIdTokenCleanupQueueDao cleanupQueueDao,
            OneIdTokenCleanupService tokenCleanupService,
            OneIdAccountLinkService accountLinkService,
            OneIdTokenValidator tokenValidator,
            OneIdKeystoreAccess keystoreAccess,
            OneIdFederatedDenyLatch denyLatch,
            OneIdSecurityAuditService auditService,
            SecurityDao securityDao,
            SecurityManager securityManager,
            CdsImportMaintenanceService cdsMaintenanceService,
            OneIdAuthAttemptDao authAttemptDao,
            OneIdRateLimiter rateLimiter,
            org.springframework.transaction.PlatformTransactionManager transactionManager,
            Clock clock) {
        this.profileLoader = Objects.requireNonNull(profileLoader, "profileLoader");
        this.browserGrantDao = Objects.requireNonNull(browserGrantDao, "browserGrantDao");
        this.cleanupQueueDao = Objects.requireNonNull(cleanupQueueDao, "cleanupQueueDao");
        this.tokenCleanupService = Objects.requireNonNull(tokenCleanupService, "tokenCleanupService");
        this.accountLinkService = Objects.requireNonNull(accountLinkService, "accountLinkService");
        this.tokenValidator = Objects.requireNonNull(tokenValidator, "tokenValidator");
        this.keystoreAccess = Objects.requireNonNull(keystoreAccess, "keystoreAccess");
        this.denyLatch = Objects.requireNonNull(denyLatch, "denyLatch");
        this.auditService = Objects.requireNonNull(auditService, "auditService");
        this.securityDao = Objects.requireNonNull(securityDao, "securityDao");
        this.securityManager = Objects.requireNonNull(securityManager, "securityManager");
        this.cdsMaintenanceService = cdsMaintenanceService;
        this.authAttemptDao = authAttemptDao;
        this.rateLimiter = rateLimiter != null ? rateLimiter : new OneIdRateLimiter();
        this.transactionManager = transactionManager;
        this.clock = clock != null ? clock : Clock.systemUTC();
    }

    private org.springframework.beans.factory.ObjectProvider<io.github.carlos_emr.carlos.integration.smart.service.SmartGrantRevocationCollaborator> smartRevocationProvider;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setSmartGrantRevocation(
            org.springframework.beans.factory.ObjectProvider<io.github.carlos_emr.carlos.integration.smart.service.SmartGrantRevocationCollaborator> provider) {
        this.smartRevocationProvider = provider;
    }

    private void revokeSmartByOneIdGrantId(Long grantId, String reason) {
        if (grantId == null || smartRevocationProvider == null
                || !new io.github.carlos_emr.carlos.integration.smart.config.SmartFeatureAvailability().isOntarioBillingRegion()) {
            return;
        }
        var smart = smartRevocationProvider.getIfAvailable();
        if (smart != null) {
            smart.revokeByOneIdBrowserGrantId(grantId, reason);
        }
    }

    @Autowired(required = false)
    public void setRateLimiter(OneIdRateLimiter rateLimiter) {
        this.rateLimiter = rateLimiter;
    }

    @Autowired(required = false)
    public void setTransactionManager(PlatformTransactionManager transactionManager) {
        this.transactionManager = transactionManager;
    }

    private OneIdRateLimiter resolveRateLimiter() {
        if (rateLimiter != null) {
            return rateLimiter;
        }
        try {
            return SpringUtils.getBean(OneIdRateLimiter.class);
        } catch (RuntimeException ignored) {
            return null;
        }
    }

    private PlatformTransactionManager resolveTransactionManager() {
        if (transactionManager != null) {
            return transactionManager;
        }
        try {
            return SpringUtils.getBean(PlatformTransactionManager.class);
        } catch (RuntimeException ignored) {
            return null;
        }
    }

    private <T> T runInReadCommittedTransactionIfAvailable(Supplier<T> work) {
        PlatformTransactionManager txManager = resolveTransactionManager();
        if (txManager == null) {
            return work.get();
        }
        TransactionTemplate template = new TransactionTemplate(txManager);
        if (!TransactionSynchronizationManager.isActualTransactionActive()) {
            template.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        }
        return template.execute(status -> work.get());
    }

    /**
     * Disconnects ONE ID for the current browser session ({@code POST /oneId/disconnect}).
     *
     * <p>On Step-Up sessions, marks the grant {@code DISCONNECTED}, zeroes
     * {@code encrypted_access_token}, deletes the assurance cookie at {@code Path=<contextPath>},
     * transitions {@code HELD_BY_ACTIVE_GRANT -> PENDING_REVOKE}, and keeps the local CARLOS
     * password session alive. On Direct ONE ID sessions, also invalidates the local
     * {@code HttpSession} and clears deployment ONE ID cookies. Store failures never prevent
     * latching the grant handle, clearing session/cookie state, or invalidating a Direct session.</p>
     *
     * <p>A Direct ONE ID session can also hold a step-up grant (a reconnect after its first
     * token expired, or an organisation switch), and that is the grant the gateway uses. Every
     * grant the session holds is ended, each in the way described above: a disconnect that
     * ended only the direct grant would leave the grant in use active, with its sealed token,
     * until the expiry sweep.</p>
     *
     * @param request  HttpServletRequest current POST request
     * @param response HttpServletResponse current response
     * @param remoteIp String client IP
     * @return DisconnectOutcome result
     */
    public DisconnectOutcome disconnect(
            HttpServletRequest request, HttpServletResponse response, String remoteIp) {
        HttpSession session = request.getSession(false);
        if (session == null || session.getAttribute("user") == null) {
            return new DisconnectOutcome(false, false, "NOT_AUTHENTICATED", null);
        }

        String directHandle = nonBlankString(session.getAttribute(SessionConstants.ONEID_PRIMARY_GRANT_HANDLE));
        String stepUpHandle = nonBlankString(session.getAttribute(OneIdStepUpService.SESSION_STEPUP_GRANT_HANDLE));
        boolean isDirect = directHandle != null;

        if (directHandle == null && stepUpHandle == null) {
            // No active ONE ID grant attached; clear any stale assurance cookie without killing local session.
            OneIdGrantEnforcementService.clearDeploymentOneIdCookies(request, response);
            return new DisconnectOutcome(true, false, "ALREADY_DISCONNECTED", null);
        }

        // Every grant the session holds is ended, not only the first found: see the method Javadoc.
        String directSha = directHandle == null
                ? null : OneIdTokenValidator.sha256Hex(OneIdExactBytes.toUtf8Bytes(directHandle));
        String stepUpSha = stepUpHandle == null
                ? null : OneIdTokenValidator.sha256Hex(OneIdExactBytes.toUtf8Bytes(stepUpHandle));
        Instant now = clock.instant();
        String deploymentId = profileLoader.getTrustRoots().getDeploymentId();
        Integer actorSecNo = extractSecurityNo(request);

        boolean maintenanceBlocked = cdsMaintenanceService != null && cdsMaintenanceService.isClinicalAccessBlocked();
        boolean storeFailed = false;
        String ref = null;
        if (maintenanceBlocked) {
            denyLatch.denyGrantHandle(stepUpSha, true);
            denyLatch.denyGrantHandle(directSha, true);
        } else {
            Long stepUpGrantId = null;
            Long directGrantId = null;
            try {
                // Commit both grant revocations in a short local transaction before outbound HTTP calls.
                Long[] ended = runInTransactionIfAvailable(() -> {
                    Long sId = endGrantInStore(stepUpSha, GRANT_STATUS_DISCONNECTED, now);
                    Long dId = endGrantInStore(
                            directSha, PrimarySessionCompletionService.GRANT_STATUS_REVOKED, now);
                    return new Long[]{sId, dId};
                });
                stepUpGrantId = ended[0];
                directGrantId = ended[1];
            } catch (RuntimeException storeErr) {
                // Fail-closed local disconnect: latch handle for deferred DB reconciliation and finish local cleanup.
                logger.warn("ONE ID disconnect store failure; latching deny-latch and clearing session: {}",
                        storeErr.getClass().getSimpleName());
                denyLatch.denyGrantHandle(stepUpSha, true);
                denyLatch.denyGrantHandle(directSha, true);
                storeFailed = true;
            }
            if (!storeFailed) {
                // Opportunistic bounded back-channel revocation runs outside DB transaction.
                if (stepUpGrantId != null) {
                    attemptBoundedRevocationQuietly(stepUpGrantId);
                }
                if (directGrantId != null) {
                    attemptBoundedRevocationQuietly(directGrantId);
                }
                try {
                    ref = auditService.record(
                            deploymentId,
                            "ONEID_SESSION_DISCONNECTED",
                            "SUCCESS",
                            isDirect ? "DIRECT_LOGOUT" : "STEP_UP_DISCONNECTED",
                            actorSecNo,
                            actorSecNo,
                            null,
                            remoteIp,
                            null,
                            "ONE ID disconnected for browser session");
                } catch (RuntimeException auditErr) {
                    logger.warn("ONE ID disconnect audit write failed after revocation commit: {}",
                            auditErr.getClass().getSimpleName());
                }
            }
        }

        OneIdAssuranceCookie.clear(response, request.getContextPath(), deploymentId);
        session.removeAttribute(OneIdStepUpService.SESSION_STEPUP_GRANT_HANDLE);

        if (isDirect) {
            session.removeAttribute(SessionConstants.ONEID_PRIMARY_GRANT_HANDLE);
            try {
                session.invalidate();
            } catch (IllegalStateException ignored) {
                // Already invalidated.
            }
            OneIdGrantEnforcementService.clearDeploymentOneIdCookies(request, response);
            return new DisconnectOutcome(
                    true, true, storeFailed ? "DIRECT_DISCONNECTED_DEFERRED" : "DIRECT_DISCONNECTED", ref);
        }

        // Local CARLOS password session stays 100% alive!
        return new DisconnectOutcome(
                true, false, storeFailed ? "STEP_UP_DISCONNECTED_DEFERRED" : "STEP_UP_DISCONNECTED", ref);
    }

    /**
     * Self-unlinks the authenticated clinician's ONE ID account ({@code POST /oneId/unlink}),
     * requiring fresh local password proof before severing the link across every node while
     * leaving independent local password sessions alive. Free-text notes are intentionally omitted
     * from persisted audit history to prevent accidental PHI retention.
     *
     * @param request       HttpServletRequest current POST request
     * @param response      HttpServletResponse current response
     * @param localPassword String clinician's local CARLOS password proof
     * @param reasonNote    String ignored optional parameter (not persisted to prevent PHI retention)
     * @param remoteIp      String client IP
     * @return UnlinkOutcome result
     */
    public UnlinkOutcome unlinkSelf(
            HttpServletRequest request,
            HttpServletResponse response,
            String localPassword,
            String reasonNote,
            String remoteIp) {
        LoggedInInfo info = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (info == null || info.getLoggedInSecurity() == null) {
            return new UnlinkOutcome(false, "NOT_AUTHENTICATED", null);
        }
        Integer secNo = info.getLoggedInSecurity().getSecurityNo();
        Security security = secNo == null ? null : securityDao.find(secNo.intValue());
        String deploymentId = profileLoader.getTrustRoots().getDeploymentId();
        if (security == null) {
            String refusalRef = auditService.record(deploymentId, "ONEID_UNLINK_PROOF_FAILED", "DENIED",
                    "INVALID_LOCAL_PASSWORD", secNo, secNo, null, remoteIp, null,
                    "wrong local password entered to remove the ONE ID link");
            return new UnlinkOutcome(false, "INVALID_LOCAL_PASSWORD", refusalRef);
        }
        OneIdRateLimiter limiter = resolveRateLimiter();
        String proofRefusal;
        try (OneIdLocalProofReservation reservation =
                OneIdLocalProofReservation.reserve(limiter, security, remoteIp)) {
            if (reservation.refusalCode() != null) {
                proofRefusal = reservation.refusalCode();
            } else if (!NativeLocalAuthBridge.verifyLocalPassword(securityManager, security, localPassword)) {
                reservation.recordFailedAttempt();
                int failures = limiter != null ? limiter.recordLocalProofFailure(secNo) : 0;
                boolean locked = failures >= OneIdRateLimiter.MAX_LOCAL_PROOF_FAILURES
                        || NativeLocalAuthBridge.isIpOrAccountBlocked(remoteIp, security.getUserName());
                proofRefusal = locked ? OneIdLocalProofReservation.LOCKED_OUT : "INVALID_LOCAL_PASSWORD";
            } else {
                if (limiter != null) {
                    limiter.clearLocalProofFailures(secNo);
                }
                proofRefusal = null;
            }
        }
        if (proofRefusal != null) {
            String refusalRef = auditService.record(deploymentId, "ONEID_UNLINK_PROOF_FAILED", "DENIED",
                    proofRefusal, secNo, secNo, null, remoteIp, null,
                    OneIdLocalProofReservation.LOCKED_OUT.equals(proofRefusal)
                            ? "local password proof for ONE ID unlink refused due to lockout"
                            : "wrong local password entered to remove the ONE ID link");
            return new UnlinkOutcome(false, proofRefusal, refusalRef);
        }
        Instant now = clock.instant();
        String supportRef = accountLinkService.unlinkAccount(new OneIdAccountLinkService.UnlinkRequest(
                deploymentId,
                secNo,
                secNo,
                info.getLoggedInProviderNo(),
                false,
                now,
                "SELF_UNLINK",
                null,
                remoteIp));

        // Clear any local ONE ID handle/assurance cookie while keeping independent local password session alive.
        HttpSession session = request.getSession(false);
        if (session != null) {
            Object directObj = session.getAttribute(SessionConstants.ONEID_PRIMARY_GRANT_HANDLE);
            Object stepUpObj = session.getAttribute(OneIdStepUpService.SESSION_STEPUP_GRANT_HANDLE);
            if (stepUpObj instanceof String s) {
                denyLatch.denyGrantHandle(OneIdTokenValidator.sha256Hex(OneIdExactBytes.toUtf8Bytes(s)), false);
                session.removeAttribute(OneIdStepUpService.SESSION_STEPUP_GRANT_HANDLE);
            }
            if (directObj instanceof String s) {
                denyLatch.denyGrantHandle(OneIdTokenValidator.sha256Hex(OneIdExactBytes.toUtf8Bytes(s)), false);
            }
        }
        OneIdAssuranceCookie.clear(response, request.getContextPath(), deploymentId);
        return new UnlinkOutcome(true, "UNLINKED", supportRef);
    }

    /**
     * Coordinates ONE ID federated logout inside {@link io.github.carlos_emr.carlos.login.Logout2Action}.
     *
     * <p>Snapshots the live ONE ID handle before local session invalidation (the caller ALWAYS
     * invalidates {@code HttpSession} immediately regardless of whether this method succeeds or
     * encounters CDS maintenance/DB/broker errors). During CDS maintenance or MariaDB errors, sets
     * the node-local deny-latch + deferred reconciliation and returns {@code brokerLogoutDeferred=true}
     * so {@code Logout2Action} renders local completion directly instead of redirecting into a 503
     * maintenance barrier.</p>
     *
     * @param rawHandleFromSession String snapshot of Direct or Step-Up handle taken before invalidation (may be null)
     * @param actorSecurityNo      Integer snapshot of actor security_no (may be null)
     * @param request              HttpServletRequest logout request
     * @param response             HttpServletResponse logout response
     * @param remoteIp             String client IP
     * @return FullLogoutOutcome redirect URL (if broker end-session applies) or local completion status
     */
    @Transactional
    public FullLogoutOutcome handleFullCarlosLogout(
            String rawHandleFromSession,
            Integer actorSecurityNo,
            HttpServletRequest request,
            HttpServletResponse response,
            String remoteIp) {
        return handleFullCarlosLogout(rawHandleFromSession, null, actorSecurityNo, request, response, remoteIp);
    }

    /**
     * Coordinates ONE ID federated logout for a session that may hold two grants: a Direct ONE ID
     * grant and a step-up grant made by a later reconnect or organisation switch.
     *
     * <p>{@code rawHandleFromSession} names the grant whose ID token is used for the broker's
     * end-session redirect and whose revocation result is reported; the caller passes the grant
     * the gateway uses (the step-up grant when the session holds one). {@code additionalRawHandle}
     * names the session's other grant, which is ended in the same way: status {@code REVOKED},
     * sealed access token cleared, tokens moved to the revocation queue, handle refused on this
     * node, and one bounded revocation attempt. Without it, the other grant would stay active
     * after logout until the expiry sweep. Everything else is as described on
     * {@link #handleFullCarlosLogout(String, Integer, HttpServletRequest, HttpServletResponse, String)}.</p>
     *
     * @param rawHandleFromSession String snapshot of the handle of the grant in use (may be null)
     * @param additionalRawHandle  String snapshot of the session's other grant handle (may be null)
     * @param actorSecurityNo      Integer snapshot of actor security_no (may be null)
     * @param request              HttpServletRequest logout request
     * @param response             HttpServletResponse logout response
     * @param remoteIp             String client IP
     * @return FullLogoutOutcome redirect URL (if broker end-session applies) or local completion status
     */
    public FullLogoutOutcome handleFullCarlosLogout(
            String rawHandleFromSession,
            String additionalRawHandle,
            Integer actorSecurityNo,
            HttpServletRequest request,
            HttpServletResponse response,
            String remoteIp) {
        String primaryHandle = nonBlankString(rawHandleFromSession);
        String additionalHandle = nonBlankString(additionalRawHandle);
        if (primaryHandle == null) {
            primaryHandle = additionalHandle;
            additionalHandle = null;
        }
        if (primaryHandle == null) {
            // Ordinary native password logout: ZERO SQL!
            return new FullLogoutOutcome(false, null, false, "NONE");
        }
        if (primaryHandle.equals(additionalHandle)) {
            additionalHandle = null;
        }

        String handleSha = OneIdTokenValidator.sha256Hex(OneIdExactBytes.toUtf8Bytes(primaryHandle));
        String additionalSha = additionalHandle == null
                ? null : OneIdTokenValidator.sha256Hex(OneIdExactBytes.toUtf8Bytes(additionalHandle));
        OneIdGrantEnforcementService.clearDeploymentOneIdCookies(request, response);

        // Failover / CDS maintenance safety: latch immediately and avoid redirecting into 503 /oneId/logoutReturn.
        if (cdsMaintenanceService != null && cdsMaintenanceService.isClinicalAccessBlocked()) {
            denyLatch.denyGrantHandle(handleSha, true);
            denyLatch.denyGrantHandle(additionalSha, true);
            return new FullLogoutOutcome(true, null, true, "DEFERRED_MAINTENANCE");
        }

        try {
            Optional<OneIdProfileRuntimeLoader.LoadedProfile> loadedOpt = profileLoader.loadActiveProfile();
            Instant now = clock.instant();

            // Commit all DB grant revocations inside a short local transaction BEFORE outbound HTTP I/O.
            record RevokedLogoutGrants(Long additionalGrantId, OneIdBrowserGrant primaryGrant) { }
            RevokedLogoutGrants revoked = runInTransactionIfAvailable(() -> {
                Long extraId = endGrantInStore(
                        additionalSha, PrimarySessionCompletionService.GRANT_STATUS_REVOKED, now);
                Optional<OneIdBrowserGrant> gOpt = browserGrantDao.findByGrantHandleSha256(handleSha);
                if (gOpt.isEmpty()) {
                    return new RevokedLogoutGrants(extraId, null);
                }
                OneIdBrowserGrant g = gOpt.get();
                g.setStatus(PrimarySessionCompletionService.GRANT_STATUS_REVOKED);
                g.setEncryptedAccessToken(null);
                g.setUpdatedAt(now);
                browserGrantDao.merge(g);
                cleanupQueueDao.transitionHeldToPendingByGrantId(g.getId(), now);
                revokeSmartByOneIdGrantId(g.getId(), "ONEID_FULL_LOGOUT");
                return new RevokedLogoutGrants(extraId, g);
            });

            Long additionalGrantId = revoked.additionalGrantId();
            if (additionalGrantId != null) {
                recordAuditQuietly(
                        profileLoader.getTrustRoots().getDeploymentId(),
                        "ONEID_FULL_LOGOUT",
                        "SUCCESS",
                        "ADDITIONAL_SESSION_GRANT",
                        actorSecurityNo,
                        actorSecurityNo,
                        additionalGrantId,
                        remoteIp,
                        "CARLOS logout invalidated the session's other ONE ID grant");
            }

            OneIdBrowserGrant grant = revoked.primaryGrant();
            denyLatch.denyGrantHandle(handleSha, false);
            if (grant == null) {
                if (additionalGrantId != null) {
                    attemptBoundedRevocationQuietly(additionalGrantId);
                }
                return new FullLogoutOutcome(true, null, true, "GRANT_NOT_FOUND");
            }

            if (loadedOpt.isEmpty()) {
                return new FullLogoutOutcome(true, null, true, "PENDING_RETRY");
            }

            OneIdProfileConfig config = loadedOpt.get().config();
            OneIdRegistrationProfile profile = loadedOpt.get().profile();
            OneIdProfileRuntimeLoader.ProfileSecrets secrets = profileLoader.decryptSecrets(config);

            String revocationStatus = "PENDING_RETRY";
            String idTokenHint = null;
            Optional<OneIdTokenCleanupQueue> queueRowOpt = cleanupQueueDao.findByGrantId(grant.getId());
            if (queueRowOpt.isPresent()) {
                idTokenHint = tokenCleanupService.decryptIdTokenHint(queueRowOpt.get()).orElse(null);
            }

            try {
                SSLContext overrideSsl = loadOptionalOidcMtls(
                        config.getDeploymentIdAsString(), config.getProfileGeneration(), profile, () -> secrets);
                OneIdRevocationClient.RevocationOutcome revOutcome = tokenCleanupService.revokeGrantTokensNow(
                        grant.getId(),
                        alias -> loadSigningPrivateKey(profile, secrets, alias),
                        BROWSER_REVOKE_TIMEOUT,
                        overrideSsl);
                revocationStatus = revOutcome == OneIdRevocationClient.RevocationOutcome.ACKNOWLEDGED
                        ? "ACKNOWLEDGED"
                        : "PENDING_RETRY";
            } catch (RuntimeException revErr) {
                logger.warn("Bounded RFC 7009 logout revocation deferred for retry: {}",
                        revErr.getClass().getSimpleName());
                revocationStatus = "PENDING_RETRY";
            }
            if (additionalGrantId != null) {
                // Its result is not reported: the queue row stays PENDING_REVOKE for the retry job.
                attemptBoundedRevocationQuietly(additionalGrantId);
            }

            Integer subjectSecNo = actorSecurityNo != null ? actorSecurityNo : grant.getSecurityNo();
            recordAuditQuietly(
                    config.getDeploymentIdAsString(),
                    "ONEID_FULL_LOGOUT",
                    "SUCCESS",
                    revocationStatus,
                    subjectSecNo,
                    subjectSecNo,
                    grant.getId(),
                    remoteIp,
                    "CARLOS logout invalidated ONE ID grant");

            final String finalIdTokenHint = idTokenHint;
            final String finalRevStatus = revocationStatus;
            String endSessionUrl = runInTransactionIfAvailable(() ->
                    buildEndSessionRedirectUrl(config, profile, finalIdTokenHint, finalRevStatus, remoteIp));
            if (endSessionUrl == null) {
                return new FullLogoutOutcome(true, null, true, revocationStatus);
            }
            return new FullLogoutOutcome(true, endSessionUrl, false, revocationStatus);
        } catch (RuntimeException dbOrCryptoError) {
            logger.warn("ONE ID logout DB/broker error; latching node-local deny-latch: {}",
                    dbOrCryptoError.getClass().getSimpleName());
            denyLatch.denyGrantHandle(handleSha, true);
            denyLatch.denyGrantHandle(additionalSha, true);
            return new FullLogoutOutcome(true, null, true, "DEFERRED_STORE_ERROR");
        }
    }

    private void recordAuditQuietly(
            String deploymentId,
            String eventType,
            String outcome,
            String reasonCode,
            Integer securityNo,
            Integer actorSecurityNo,
            Long grantId,
            String remoteIp,
            String summary) {
        try {
            auditService.record(
                    deploymentId, eventType, outcome, reasonCode,
                    securityNo, actorSecurityNo, grantId, remoteIp, null, summary);
        } catch (RuntimeException auditErr) {
            logger.warn("ONE ID logout audit write failed after revocation commit: {}",
                    auditErr.getClass().getSimpleName());
        }
    }

    private <T> T runInTransactionIfAvailable(java.util.function.Supplier<T> work) {
        if (io.github.carlos_emr.carlos.utility.SpringUtils.getBeanFactory() == null) {
            return work.get();
        }
        org.springframework.transaction.PlatformTransactionManager txManager;
        try {
            txManager = io.github.carlos_emr.carlos.utility.SpringUtils.getBean(
                    org.springframework.transaction.PlatformTransactionManager.class);
        } catch (RuntimeException ignored) {
            return work.get();
        }
        return new org.springframework.transaction.support.TransactionTemplate(txManager)
                .execute(status -> work.get());
    }

    /**
     * Evaluates passive {@code GET /oneId/logoutReturn} strictly without creating or accessing
     * {@code HttpSession}. Verifies and atomically consumes cluster-shared logout-return state when
     * {@code authAttemptDao} is configured, falling back to the node-local cache otherwise. Stale or
     * unknown {@code state} values never affect later sign-ins.
     *
     * @param stateParam String optional query {@code state} returned by Ontario Health
     * @return LogoutReturnState status summary separating Local, Revocation, and Broker outcomes
     */
    @Transactional
    public LogoutReturnState inspectLogoutReturn(String stateParam) {
        if (stateParam != null && stateParam.matches("^[0-9a-f]{32}$")) {
            if (authAttemptDao != null) {
                String stateSha = OneIdTokenValidator.sha256Hex(OneIdExactBytes.toUtf8Bytes(stateParam));
                Optional<OneIdAuthAttempt> attemptOpt = authAttemptDao.findByStateSha256(stateSha);
                if (attemptOpt.isPresent()) {
                    OneIdAuthAttempt attempt = attemptOpt.get();
                    Instant now = clock.instant();
                    if (FLOW_LOGOUT_RETURN.equals(attempt.getFlowType())
                            && attempt.getExpiresAt() != null
                            && now.isBefore(attempt.getExpiresAt())
                            && authAttemptDao.claimAtomically(
                                    attempt.getId(), STATUS_LOGOUT_PENDING, STATUS_LOGOUT_CONFIRMED, now) == 1) {
                        String revStatus = attempt.getReturnDestination() != null
                                ? attempt.getReturnDestination()
                                : "UNKNOWN";
                        return new LogoutReturnState(true, revStatus, "CONFIRMED", true);
                    }
                    return new LogoutReturnState(true, "UNKNOWN", "UNCONFIRMED", false);
                }
            }
            LogoutReturnRecord record = logoutReturnStates.asMap().remove(stateParam);
            if (record != null) {
                return new LogoutReturnState(true, record.revocationStatus(), "CONFIRMED", true);
            }
        }
        return new LogoutReturnState(true, "UNKNOWN", "UNCONFIRMED", false);
    }

    /**
     * Handles optional OIDC Back-Channel Logout 1.0 ({@code POST /oneId/backchannelLogout}).
     *
     * <p>Disabled unless {@code inboundBackchannelLogoutEnabled == true}. Validates the JWE/RS256
     * {@code logout_token} (enforcing {@code iss}, {@code aud}, forbidden {@code nonce}, required
     * backchannel-logout {@code events} URI, and atomic {@code jti} replay insert) and revokes
     * matching {@code broker_sid_exact} and/or {@code (issuer_exact, subject_exact)} grants across
     * all nodes, sign-ins that are not completed yet included.</p>
     *
     * @param rawLogoutToken String {@code logout_token} form parameter
     * @param remoteIp       String caller IP
     * @return BackchannelLogoutOutcome HTTP 200 on success, 404 when disabled, or 400 on invalid token
     */
    public BackchannelLogoutOutcome handleBackchannelLogout(String rawLogoutToken, String remoteIp) {
        if (cdsMaintenanceService != null && cdsMaintenanceService.isClinicalAccessBlocked()) {
            return new BackchannelLogoutOutcome(HttpServletResponse.SC_SERVICE_UNAVAILABLE, "maintenance_active");
        }
        String ipRateKey = OneIdRateLimiter.hashRateLimitIp(remoteIp);
        if (!rateLimiter.tryAcquirePerMinute("bcl", ipRateKey, OneIdRateLimiter.BACKCHANNEL_LOGOUT_PER_IP_PER_MINUTE)) {
            return new BackchannelLogoutOutcome(429, "rate_limited");
        }
        Optional<OneIdProfileRuntimeLoader.LoadedProfile> loadedOpt = profileLoader.loadActiveProfile();
        if (loadedOpt.isEmpty() || !loadedOpt.get().profile().isInboundBackchannelLogoutEnabled()) {
            return new BackchannelLogoutOutcome(HttpServletResponse.SC_NOT_FOUND, "backchannel_logout_disabled");
        }
        if (rawLogoutToken == null || rawLogoutToken.isBlank() || rawLogoutToken.length() > 16_384) {
            return new BackchannelLogoutOutcome(HttpServletResponse.SC_BAD_REQUEST, "invalid_request");
        }

        OneIdProfileConfig config = loadedOpt.get().config();
        OneIdRegistrationProfile profile = loadedOpt.get().profile();
        String deploymentId = config.getDeploymentIdAsString();

        try {
            // Reject malformed, downgraded, or wrong-typ tokens before decrypting secrets or loading keystores.
            OneIdTokenValidator.preValidateLogoutTokenStructure(profile, rawLogoutToken);

            Map<String, RSAPrivateKey> decryptionKeys = loadOptionalDecryptionKeys(
                    deploymentId, config.getProfileGeneration(), profile, () -> profileLoader.decryptSecrets(config));
            SSLContext overrideSsl = loadOptionalOidcMtls(
                    deploymentId, config.getProfileGeneration(), profile, () -> profileLoader.decryptSecrets(config));

            // Verify the notice, including any remote JWKS fetch, before taking database locks.
            OneIdVerifiedLogoutToken verified = tokenValidator.verifyLogoutTokenClaims(
                    profile, config.getProfileGeneration(), rawLogoutToken, decryptionKeys, overrideSsl);

            Instant now = clock.instant();
            boolean hasSid = verified.brokerSidExact() != null && verified.brokerSidExact().length > 0
                    && !new String(verified.brokerSidExact(), StandardCharsets.UTF_8).isBlank();
            boolean hasSub = verified.subjectExact() != null && verified.subjectExact().length > 0
                    && !new String(verified.subjectExact(), StandardCharsets.UTF_8).isBlank();
            runInReadCommittedTransactionIfAvailable(() -> {
                tokenValidator.consumeLogoutToken(profile, verified);
                int revoked = 0;
                // OIDC Back-Channel Logout 1.0 §2.6: when sid is present, revoke only that broker session;
                // only when sid is absent revoke all sessions matching (iss, sub).
                if (hasSid) {
                    List<OneIdBrowserGrant> bySid = browserGrantDao.findActiveByBrokerSid(
                            config.getDeploymentId(), verified.brokerSidExact());
                    revoked += revokeMatchingGrants(bySid, now);
                } else if (hasSub) {
                    List<OneIdBrowserGrant> bySub = browserGrantDao.findActiveByIdentity(
                            config.getDeploymentId(), verified.issuerExact(), verified.subjectExact());
                    revoked += revokeMatchingGrants(bySub, now);
                }
                auditService.recordInTransaction(
                        deploymentId,
                        "ONEID_BACKCHANNEL_LOGOUT",
                        "SUCCESS",
                        "REVOKED_" + revoked,
                        null,
                        null,
                        null,
                        remoteIp,
                        null,
                        "backchannel logout revoked grants=" + revoked);
                return revoked;
            });
            return new BackchannelLogoutOutcome(HttpServletResponse.SC_OK, null);
        } catch (OneIdTokenValidationException invalid) {
            if (rateLimiter.tryAcquireAuditLogSlot("bcl_rejected", ipRateKey + ":" + invalid.getReason().name())) {
                runInTransaction(() -> auditService.record(
                        deploymentId,
                        "ONEID_BACKCHANNEL_LOGOUT_REJECTED",
                        "DENIED",
                        invalid.getReason().name(),
                        null,
                        null,
                        null,
                        remoteIp,
                        null,
                        "rejected invalid logout_token"));
            }
            return new BackchannelLogoutOutcome(HttpServletResponse.SC_BAD_REQUEST, "invalid_logout_token");
        }
    }

    private void runInTransaction(Runnable work) {
        if (transactionManager == null) {
            work.run();
            return;
        }
        new org.springframework.transaction.support.TransactionTemplate(transactionManager)
                .executeWithoutResult(status -> work.run());
    }

    /**
     * Builds the Ontario Health {@code /oidc/connect/endSession} redirect URL carrying the exact
     * outer wire {@code id_token_hint}, {@code client_id}, exact registered
     * {@code post_logout_redirect_uri}, and optional one-use {@code state}, guarding total header
     * size against nginx {@code 16k} limits.
     */
    String buildEndSessionRedirectUrl(
            OneIdRegistrationProfile profile, String idTokenHint, String revocationStatus) {
        return buildEndSessionRedirectUrl(null, profile, idTokenHint, revocationStatus, null);
    }

    private String buildEndSessionRedirectUrl(
            OneIdProfileConfig config,
            OneIdRegistrationProfile profile,
            String idTokenHint,
            String revocationStatus,
            String remoteIp) {
        String endSession = profile.getEndSessionUrl();
        String postLogout = profile.getPostLogoutRedirectUri();
        if (endSession == null || endSession.isBlank() || postLogout == null || postLogout.isBlank()) {
            return null;
        }
        String oneUseState = mintStateHex32();
        Instant now = clock.instant();
        String safeRevStatus = (revocationStatus == null || revocationStatus.isBlank())
                ? "UNKNOWN"
                : revocationStatus.substring(0, Math.min(revocationStatus.length(), 64));
        if (authAttemptDao != null) {
            String deploymentId = config != null
                    ? config.getDeploymentIdAsString()
                    : (profile.getDeploymentId() != null
                            ? profile.getDeploymentId()
                            : profileLoader.getTrustRoots().getDeploymentId());
            String stateSha = OneIdTokenValidator.sha256Hex(OneIdExactBytes.toUtf8Bytes(oneUseState));
            OneIdAuthAttempt logoutAttempt = new OneIdAuthAttempt();
            logoutAttempt.setDeploymentId(OneIdExactBytes.toUtf8Bytes(deploymentId));
            logoutAttempt.setAttemptHex8(oneUseState.substring(0, 8));
            logoutAttempt.setFlowType(FLOW_LOGOUT_RETURN);
            logoutAttempt.setStatus(STATUS_LOGOUT_PENDING);
            logoutAttempt.setCorrelationCookieSha256(stateSha);
            logoutAttempt.setStateSha256(stateSha);
            logoutAttempt.setClientIpSha256(OneIdSecurityAuditService.hashClientIp(remoteIp));
            logoutAttempt.setProfileGeneration(config != null ? config.getProfileGeneration() : 0L);
            logoutAttempt.setExpectedIssuerExact(OneIdExactBytes.toUtf8Bytes(
                    profile.getIssuer() != null ? profile.getIssuer() : ""));
            logoutAttempt.setExpectedClientId(profile.getClientId() != null ? profile.getClientId() : "");
            logoutAttempt.setReturnDestination(safeRevStatus);
            logoutAttempt.setRequestedScopes("");
            logoutAttempt.setEncryptedPkceVerifier("");
            logoutAttempt.setEncryptedNonce("");
            logoutAttempt.setCreatedAt(now);
            logoutAttempt.setExpiresAt(now.plus(LOGOUT_RETURN_TTL));
            authAttemptDao.persist(logoutAttempt);
        } else {
            logoutReturnStates.put(oneUseState, new LogoutReturnRecord(safeRevStatus, now));
        }

        StringBuilder sb = new StringBuilder(endSession);
        sb.append(endSession.contains("?") ? '&' : '?');
        sb.append("client_id=").append(urlEncode(profile.getClientId()));
        sb.append("&post_logout_redirect_uri=").append(urlEncode(postLogout));
        sb.append("&state=").append(oneUseState);
        if (idTokenHint != null && !idTokenHint.isBlank()) {
            String candidate = sb + "&id_token_hint=" + urlEncode(idTokenHint);
            if (candidate.length() <= MAX_END_SESSION_REDIRECT_CHARS) {
                return candidate;
            }
            logger.warn("Omitting oversized id_token_hint from endSession redirect to stay within 16k header budget");
        }
        return sb.toString();
    }

    private int revokeMatchingGrants(List<OneIdBrowserGrant> grants, Instant now) {
        List<OneIdBrowserGrant> active = grants.stream()
                .filter(grant -> !PrimarySessionCompletionService.GRANT_STATUS_REVOKED.equals(grant.getStatus()))
                .toList();
        // The broker has already signed out these grants. Deny them locally even if the
        // database work fails, and let the existing cleanup worker reconcile a rollback.
        List<String> handles = active.stream().map(OneIdBrowserGrant::getGrantHandleSha256).toList();
        handles.forEach(handle -> denyLatch.denyGrantHandle(handle, false));
        if (!handles.isEmpty() && TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCompletion(int status) {
                    if (status == STATUS_COMMITTED) {
                        handles.forEach(denyLatch::markGrantReconciled);
                    } else {
                        handles.forEach(handle -> denyLatch.denyGrantHandle(handle, true));
                    }
                }
            });
        }
        for (OneIdBrowserGrant grant : active) {
            grant.setStatus(PrimarySessionCompletionService.GRANT_STATUS_REVOKED);
            grant.setEncryptedAccessToken(null);
            grant.setUpdatedAt(now);
            browserGrantDao.merge(grant);
            cleanupQueueDao.transitionHeldToPendingByGrantId(grant.getId(), now);
            revokeSmartByOneIdGrantId(grant.getId(), "ONEID_BACKCHANNEL_LOGOUT");
        }
        return active.size();
    }

    /**
     * Ends one of the session's grants in the store: the given status, the sealed access token
     * cleared, its tokens moved from held to pending revocation, and the handle refused on this
     * node. A handle that names no stored grant is still refused.
     *
     * @param handleSha String SHA-256 of the grant handle, or {@code null} when the session holds none
     * @param endStatus String the status to record
     * @param now       Instant the time of the change
     * @return Long the id of the grant that was ended, or {@code null} when there was none
     */
    private Long endGrantInStore(String handleSha, String endStatus, Instant now) {
        if (handleSha == null) {
            return null;
        }
        Optional<OneIdBrowserGrant> grantOpt = browserGrantDao.findByGrantHandleSha256(handleSha);
        Long grantId = null;
        if (grantOpt.isPresent()) {
            OneIdBrowserGrant grant = grantOpt.get();
            grant.setStatus(endStatus);
            grant.setEncryptedAccessToken(null);
            grant.setUpdatedAt(now);
            browserGrantDao.merge(grant);
            cleanupQueueDao.transitionHeldToPendingByGrantId(grant.getId(), now);
            grantId = grant.getId();
            revokeSmartByOneIdGrantId(grantId, "ONEID_" + endStatus);
        }
        denyLatch.denyGrantHandle(handleSha, false);
        return grantId;
    }

    private static String nonBlankString(Object value) {
        return value instanceof String text && !text.isBlank() ? text : null;
    }

    private void attemptBoundedRevocationQuietly(Long grantId) {
        try {
            Optional<OneIdProfileRuntimeLoader.LoadedProfile> loadedOpt = profileLoader.loadActiveProfile();
            if (loadedOpt.isEmpty()) {
                return;
            }
            OneIdProfileConfig config = loadedOpt.get().config();
            OneIdRegistrationProfile profile = loadedOpt.get().profile();
            OneIdProfileRuntimeLoader.ProfileSecrets secrets = profileLoader.decryptSecrets(config);
            SSLContext ssl = loadOptionalOidcMtls(
                    config.getDeploymentIdAsString(), config.getProfileGeneration(), profile, () -> secrets);
            tokenCleanupService.revokeGrantTokensNow(
                    grantId,
                    alias -> loadSigningPrivateKey(profile, secrets, alias),
                    BROWSER_REVOKE_TIMEOUT,
                    ssl);
        } catch (RuntimeException deferred) {
            logger.warn("Disconnect revocation deferred to background retry: {}",
                    deferred.getClass().getSimpleName());
        }
    }

    private RSAPrivateKey loadSigningPrivateKey(
            OneIdRegistrationProfile profile, OneIdProfileRuntimeLoader.ProfileSecrets secrets, String alias) {
        String effectiveAlias = (alias != null && !alias.isBlank()) ? alias : profile.getActiveSigningKeyAlias();
        char[] ksPass = toChars(secrets.signingKeystorePassword());
        char[] keyPass = secrets.signingKeyPassword() != null
                ? toChars(secrets.signingKeyPassword())
                : java.util.Arrays.copyOf(ksPass, ksPass.length);
        try {
            return keystoreAccess.loadValidatedRsaKey(
                    profile.getSigningKeystorePath(), ksPass, keyPass, effectiveAlias).privateKey();
        } finally {
            java.util.Arrays.fill(ksPass, '\0');
            java.util.Arrays.fill(keyPass, '\0');
        }
    }

    private Map<String, RSAPrivateKey> loadOptionalDecryptionKeys(
            String deploymentId,
            long profileGeneration,
            OneIdRegistrationProfile profile,
            java.util.function.Supplier<OneIdProfileRuntimeLoader.ProfileSecrets> secretsSupplier) {
        return keystoreAccess.loadCachedDecryptionKeys(deploymentId, profileGeneration, profile, secretsSupplier);
    }

    private SSLContext loadOptionalOidcMtls(
            String deploymentId,
            long profileGeneration,
            OneIdRegistrationProfile profile,
            java.util.function.Supplier<OneIdProfileRuntimeLoader.ProfileSecrets> secretsSupplier) {
        return keystoreAccess.loadCachedOidcMtls(deploymentId, profileGeneration, profile, secretsSupplier);
    }

    private static Integer extractSecurityNo(HttpServletRequest request) {
        LoggedInInfo info = LoggedInInfo.getLoggedInInfoFromSession(request);
        return (info != null && info.getLoggedInSecurity() != null)
                ? info.getLoggedInSecurity().getSecurityNo()
                : null;
    }

    private static String mintStateHex32() {
        byte[] bytes = new byte[16];
        RANDOM.nextBytes(bytes);
        return LOWER_HEX.formatHex(bytes);
    }

    private static char[] toChars(String value) {
        return value == null ? new char[0] : value.toCharArray();
    }

    private static String urlEncode(String value) {
        return URLEncoder.encode(value != null ? value : "", StandardCharsets.UTF_8);
    }
}
