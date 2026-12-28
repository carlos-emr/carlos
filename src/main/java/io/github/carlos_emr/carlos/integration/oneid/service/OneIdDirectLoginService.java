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
import io.github.carlos_emr.carlos.PMmodule.dao.SecUserRoleDao;
import io.github.carlos_emr.carlos.PMmodule.model.SecUserRole;
import io.github.carlos_emr.carlos.commn.dao.SecurityDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.commn.service.AcceptableUseAgreementManager;
import io.github.carlos_emr.carlos.integration.oneid.audit.OneIdSecurityAuditService;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdPrivileges;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdRegistrationProfile;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdAccountLinkDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdBrowserGrantDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdSecurityEpochDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdTokenCleanupQueueDao;
import io.github.carlos_emr.carlos.integration.oneid.dto.OneIdVerifiedTokens;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdAccountLink;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdBrowserGrant;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdExactBytes;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdProfileConfig;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdSecurityEpoch;
import io.github.carlos_emr.carlos.integration.oneid.protocol.OneIdTokenValidator;
import io.github.carlos_emr.carlos.integration.oneid.session.CarlosInactivityLimit;
import io.github.carlos_emr.carlos.integration.oneid.session.CommittedOneIdPrimaryGrant;
import io.github.carlos_emr.carlos.integration.oneid.session.PrimarySessionCompletionOutcome;
import io.github.carlos_emr.carlos.integration.oneid.session.PrimarySessionCompletionRequest;
import io.github.carlos_emr.carlos.integration.oneid.session.PrimarySessionCompletionService;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.login.NativeLocalAuthBridge;
import io.github.carlos_emr.carlos.managers.MfaManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.managers.SecurityManager;
import io.github.carlos_emr.carlos.security.AccountAccessRevocationService;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PasswordPolicy;
import io.github.carlos_emr.carlos.utility.password.PasswordHashHelper;
import io.github.carlos_emr.carlos.www.admin.SecurityEditVersion;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.apache.logging.log4j.Logger;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import java.util.stream.Collectors;

/**
 * Drives Direct ONE ID Login with full native CARLOS local policy parity (§6.2):
 *
 * <ol>
 *   <li>Resolves active {@code oneid_account_link} strictly by byte-exact
 *       {@code (deploymentId, issuerBytes, subjectBytes)} with constant-time byte verification
 *       (never auto-matching by email/name/provider_no and never auto-creating local accounts).</li>
 *   <li>Re-verifies active {@code Security} ({@code expected_provider_no} intact, non-expired,
 *       not IP/account locked out), active {@code Provider}, active roles, and {@code _oneid.use r}.</li>
 *   <li>Rotates to a {@code 300s} pre-auth {@code HttpSession} carrying <strong>NO {@code "user"}</strong>
 *       attribute backed by {@code oneid_browser_grant} ({@code PENDING_LOCAL_PROOF}).</li>
 *   <li>Enforces forced password reset, native MFA (including QR enrollment, {@code TotpWindow},
 *       {@code MfaUsedCodeCache}, and 5-attempt lockout), native LAN/WAN PIN, shared-workstation
 *       local password verification whenever neither MFA nor required PIN applies (unless
 *       {@code authTimeTrusted == true} with fresh {@code auth_time} + permitted {@code acr}/{@code amr}),
 *       and {@link AcceptableUseAgreementManager} acceptance.</li>
 *   <li>Resolves UAO ({@code PENDING_LOCAL_PROOF -> PENDING_UAO}) <em>before</em> invoking
 *       {@link PrimarySessionCompletionService}, committing durable grant state +
 *       {@link LogAction#addLogStrict} prior to session publication.</li>
 *   <li>Refuses the session, with {@code REAUTH_REQUIRED}, when {@link AccountAccessRevocationService}
 *       revoked the login after its local proof was checked, including after the UAO picker.</li>
 * </ol>
 *
 * @since 2026-12-05
 */
public class OneIdDirectLoginService {

    /** Pre-auth Direct ONE ID challenge session attribute (NEVER {@code "user"}). */
    public static final String SESSION_PENDING_DIRECT_HANDLE = "oneIdPendingDirectGrantHandle";

    /** Pre-auth challenge attempt counter session attribute. */
    public static final String SESSION_PENDING_DIRECT_ATTEMPTS = "oneIdPendingDirectAttempts";

    /** Pre-auth ephemeral Base32 TOTP secret stored during in-flow native MFA QR enrollment. */
    public static final String SESSION_PENDING_MFA_ENROLL_SECRET = "oneIdPendingMfaEnrollSecret";

    /**
     * Pre-auth revocation sequence ({@link AccountAccessRevocationService#currentRevocationEpoch()})
     * taken before the local proof was checked, carried to the UAO picker so the session it
     * activates is refused if the login was revoked in between.
     */
    public static final String SESSION_DIRECT_AUTH_START_EPOCH = "oneIdDirectAuthStartEpoch";

    /** Grant flow mode value for Direct ONE ID primary sessions. */
    public static final String FLOW_MODE_DIRECT = "DIRECT_LOGIN";

    /** Grant status awaiting local CARLOS proof (MFA/PIN/password/forced reset/AUA). */
    public static final String GRANT_STATUS_PENDING_LOCAL_PROOF = "PENDING_LOCAL_PROOF";

    /** Grant status awaiting UAO selection after local proof succeeded. */
    public static final String GRANT_STATUS_PENDING_UAO = "PENDING_UAO";

    /**
     * Reason code: an MFA secret is stored for the login but cannot be read. Only an administrator's
     * MFA reset helps, so no code is asked for and no new authenticator is offered.
     */
    public static final String MFA_SECRET_UNREADABLE = "MFA_SECRET_UNREADABLE";

    /** Pre-auth challenge session TTL in seconds. */
    public static final int PRE_AUTH_CHALLENGE_TTL_SECONDS = 300;

    /** The longest a CARLOS session opened with ONE ID lasts, counted from the ONE ID sign-in: eight hours. */
    static final long MAX_SESSION_SECONDS = 8 * 3600L;

    /** The local proofs must follow within ten minutes of the ONE ID sign-in, or the user signs in again. */
    static final long MAX_PENDING_SECONDS = 600;

    private static final Logger logger = MiscUtils.getLogger();
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final HexFormat LOWER_HEX = HexFormat.of();

    /**
     * Requirements summary rendered on {@code GET /oneId/directChallenge}.
     */
    public record ChallengeViewState(
            boolean valid,
            String maskedUserName,
            boolean requiresForcedPasswordReset,
            boolean requiresMfaCode,
            boolean requiresMfaEnrollment,
            String mfaQrImageData,
            boolean requiresPin,
            boolean requiresLocalPassword,
            boolean requiresAuaAcceptance,
            int remainingAttempts,
            String reasonCode) {

        /**
         * Compatibility 10-argument constructor when no MFA QR enrollment image is active.
         */
        public ChallengeViewState(
                boolean valid,
                String maskedUserName,
                boolean requiresForcedPasswordReset,
                boolean requiresMfaCode,
                boolean requiresMfaEnrollment,
                boolean requiresPin,
                boolean requiresLocalPassword,
                boolean requiresAuaAcceptance,
                int remainingAttempts,
                String reasonCode) {
            this(valid, maskedUserName, requiresForcedPasswordReset, requiresMfaCode,
                    requiresMfaEnrollment, null, requiresPin, requiresLocalPassword,
                    requiresAuaAcceptance, remainingAttempts, reasonCode);
        }
    }

    /**
     * User-submitted proof fields on {@code POST /oneId/directChallenge}.
     */
    public record ChallengeSubmission(
            String localPassword,
            String newPassword,
            String confirmNewPassword,
            String pin,
            String mfaCode,
            boolean auaAccepted,
            boolean mobileOptimized,
            String submitType) {
    }

    /**
     * Outcome of staging a Direct ONE ID callback or submitting the Direct Login challenge.
     */
    public enum OutcomeStatus {
        /** Staged in {@code PENDING_LOCAL_PROOF}; redirect to {@code /oneId/directChallenge}. */
        CHALLENGE_REQUIRED,
        /** Local proof succeeded; UAO picker required at {@code /oneId/uaoSelect}. */
        UAO_PICKER_REQUIRED,
        /** Primary session activated; multi-facility clinician must visit {@code /select_facility}. */
        PENDING_FACILITY,
        /** Primary session activated; ready to land on clinician schedule/PMM/intake. */
        COMPLETED,
        /** Retryable local proof error (wrong password/PIN/OTP or AUA unchecked); stay on challenge. */
        RETRYABLE_PROOF_ERROR,
        /** Terminal denial (unlinked, locked out, inactive, expired, 0 active UAOs, or 5 failed attempts). */
        DENIED,
        /**
         * Forced password reset saved; this sign-in ends and the clinician signs in again with the
         * new password, as native sign-in asks after a reset it cannot continue.
         */
        PASSWORD_UPDATED
    }

    /**
     * Structured outcome returned by Direct ONE ID staging and completion steps.
     */
    public record DirectLoginOutcome(
            OutcomeStatus status,
            PrimarySessionCompletionOutcome sessionOutcome,
            String reasonCode,
            String supportRef) {
    }

    /** Injectable local-audit writer defaulting to {@link LogAction#addLogStrict}. */
    @FunctionalInterface
    public interface StrictAuditWriter {
        void writeStrict(String providerNo, String action, String content, String contentId, String ip, String data);
    }

    private final OneIdAccountLinkDao accountLinkDao;
    private final OneIdSecurityEpochDao securityEpochDao;
    private final OneIdBrowserGrantDao browserGrantDao;
    private final OneIdTokenCleanupQueueDao cleanupQueueDao;
    private final OneIdTokenCleanupService tokenCleanupService;
    private final OneIdUaoService uaoService;
    private final OneIdRateLimiter rateLimiter;
    private final OneIdSecurityAuditService auditService;
    private final SecurityDao securityDao;
    private final ProviderDao providerDao;
    private final SecUserRoleDao secUserRoleDao;
    private final SecurityManager securityManager;
    private final SecurityInfoManager securityInfoManager;
    private final MfaManager mfaManager;
    private final PrimarySessionCompletionService primarySessionCompletionService;
    private final AccountAccessRevocationService accountAccessRevocationService;
    private final StrictAuditWriter strictAuditWriter;
    private final BooleanSupplier auaRequiredSupplier;
    private final Clock clock;

    /**
     * Constructs the Direct ONE ID Login service with production {@link LogAction#addLogStrict}
     * and {@link AcceptableUseAgreementManager#hasAUA()}.
     */
    public OneIdDirectLoginService(
            OneIdAccountLinkDao accountLinkDao,
            OneIdSecurityEpochDao securityEpochDao,
            OneIdBrowserGrantDao browserGrantDao,
            OneIdTokenCleanupQueueDao cleanupQueueDao,
            OneIdTokenCleanupService tokenCleanupService,
            OneIdUaoService uaoService,
            OneIdRateLimiter rateLimiter,
            OneIdSecurityAuditService auditService,
            SecurityDao securityDao,
            ProviderDao providerDao,
            SecUserRoleDao secUserRoleDao,
            SecurityManager securityManager,
            SecurityInfoManager securityInfoManager,
            MfaManager mfaManager,
            PrimarySessionCompletionService primarySessionCompletionService,
            AccountAccessRevocationService accountAccessRevocationService,
            Clock clock) {
        this(
                accountLinkDao,
                securityEpochDao,
                browserGrantDao,
                cleanupQueueDao,
                tokenCleanupService,
                uaoService,
                rateLimiter,
                auditService,
                securityDao,
                providerDao,
                secUserRoleDao,
                securityManager,
                securityInfoManager,
                mfaManager,
                primarySessionCompletionService,
                accountAccessRevocationService,
                (providerNo, action, content, contentId, ip, data) ->
                        LogAction.addLogStrict(providerNo, action, content, contentId, ip, null, data),
                AcceptableUseAgreementManager::hasAUA,
                clock);
    }

    /**
     * Constructs the Direct ONE ID Login service with an injectable {@link StrictAuditWriter} for tests.
     */
    public OneIdDirectLoginService(
            OneIdAccountLinkDao accountLinkDao,
            OneIdSecurityEpochDao securityEpochDao,
            OneIdBrowserGrantDao browserGrantDao,
            OneIdTokenCleanupQueueDao cleanupQueueDao,
            OneIdTokenCleanupService tokenCleanupService,
            OneIdUaoService uaoService,
            OneIdRateLimiter rateLimiter,
            OneIdSecurityAuditService auditService,
            SecurityDao securityDao,
            ProviderDao providerDao,
            SecUserRoleDao secUserRoleDao,
            SecurityManager securityManager,
            SecurityInfoManager securityInfoManager,
            MfaManager mfaManager,
            PrimarySessionCompletionService primarySessionCompletionService,
            AccountAccessRevocationService accountAccessRevocationService,
            StrictAuditWriter strictAuditWriter,
            Clock clock) {
        this(
                accountLinkDao,
                securityEpochDao,
                browserGrantDao,
                cleanupQueueDao,
                tokenCleanupService,
                uaoService,
                rateLimiter,
                auditService,
                securityDao,
                providerDao,
                secUserRoleDao,
                securityManager,
                securityInfoManager,
                mfaManager,
                primarySessionCompletionService,
                accountAccessRevocationService,
                strictAuditWriter,
                () -> false,
                clock);
    }

    /**
     * Constructs the Direct ONE ID Login service with injectable {@link StrictAuditWriter} and AUA predicate.
     */
    public OneIdDirectLoginService(
            OneIdAccountLinkDao accountLinkDao,
            OneIdSecurityEpochDao securityEpochDao,
            OneIdBrowserGrantDao browserGrantDao,
            OneIdTokenCleanupQueueDao cleanupQueueDao,
            OneIdTokenCleanupService tokenCleanupService,
            OneIdUaoService uaoService,
            OneIdRateLimiter rateLimiter,
            OneIdSecurityAuditService auditService,
            SecurityDao securityDao,
            ProviderDao providerDao,
            SecUserRoleDao secUserRoleDao,
            SecurityManager securityManager,
            SecurityInfoManager securityInfoManager,
            MfaManager mfaManager,
            PrimarySessionCompletionService primarySessionCompletionService,
            AccountAccessRevocationService accountAccessRevocationService,
            StrictAuditWriter strictAuditWriter,
            BooleanSupplier auaRequiredSupplier,
            Clock clock) {
        this.accountLinkDao = Objects.requireNonNull(accountLinkDao, "accountLinkDao");
        this.securityEpochDao = Objects.requireNonNull(securityEpochDao, "securityEpochDao");
        this.browserGrantDao = Objects.requireNonNull(browserGrantDao, "browserGrantDao");
        this.cleanupQueueDao = Objects.requireNonNull(cleanupQueueDao, "cleanupQueueDao");
        this.tokenCleanupService = Objects.requireNonNull(tokenCleanupService, "tokenCleanupService");
        this.uaoService = Objects.requireNonNull(uaoService, "uaoService");
        this.rateLimiter = Objects.requireNonNull(rateLimiter, "rateLimiter");
        this.auditService = Objects.requireNonNull(auditService, "auditService");
        this.securityDao = Objects.requireNonNull(securityDao, "securityDao");
        this.providerDao = Objects.requireNonNull(providerDao, "providerDao");
        this.secUserRoleDao = Objects.requireNonNull(secUserRoleDao, "secUserRoleDao");
        this.securityManager = Objects.requireNonNull(securityManager, "securityManager");
        this.securityInfoManager = Objects.requireNonNull(securityInfoManager, "securityInfoManager");
        this.mfaManager = Objects.requireNonNull(mfaManager, "mfaManager");
        this.primarySessionCompletionService =
                Objects.requireNonNull(primarySessionCompletionService, "primarySessionCompletionService");
        this.accountAccessRevocationService =
                Objects.requireNonNull(accountAccessRevocationService, "accountAccessRevocationService");
        this.strictAuditWriter = Objects.requireNonNull(strictAuditWriter, "strictAuditWriter");
        this.auaRequiredSupplier = Objects.requireNonNull(auaRequiredSupplier, "auaRequiredSupplier");
        this.clock = clock != null ? clock : Clock.systemUTC();
    }

    /**
     * Stages a verified Direct ONE ID OIDC callback into a {@code 300s} pre-auth session carrying
     * NO {@code "user"} attribute and a {@code PENDING_LOCAL_PROOF} grant row.
     *
     * @param request  HttpServletRequest callback request
     * @param config   OneIdProfileConfig active config
     * @param profile  OneIdRegistrationProfile active profile
     * @param tokens   OneIdVerifiedTokens cryptographically verified tokens
     * @param remoteIp String client IP address
     * @return DirectLoginOutcome {@code CHALLENGE_REQUIRED} or {@code DENIED}
     */
    @Transactional
    public DirectLoginOutcome stageDirectLoginChallenge(
            HttpServletRequest request,
            OneIdProfileConfig config,
            OneIdRegistrationProfile profile,
            OneIdVerifiedTokens tokens,
            String remoteIp) {
        String deploymentId = config.getDeploymentIdAsString();
        Instant now = clock.instant();

        // 1. Byte-exact link lookup + constant-time verification (never auto-match or auto-create).
        Optional<OneIdAccountLink> linkOpt = accountLinkDao.findByDeploymentAndIdentity(
                config.getDeploymentId(), tokens.issuerExact(), tokens.subjectExact());
        if (linkOpt.isEmpty()
                || !MessageDigest.isEqual(linkOpt.get().getIssuerExact(), tokens.issuerExact())
                || !MessageDigest.isEqual(linkOpt.get().getSubjectExact(), tokens.subjectExact())) {
            quarantineRejected(deploymentId, null, config, profile, tokens);
            String ref = auditService.record(deploymentId, "ONEID_DIRECT_UNLINKED", "DENIED",
                    "ACCOUNT_NOT_LINKED", null, null, null, remoteIp, null,
                    "unlinked ONE ID subject presented at Direct Login");
            return new DirectLoginOutcome(OutcomeStatus.DENIED, null, "ACCOUNT_NOT_LINKED", ref);
        }

        OneIdAccountLink link = linkOpt.get();
        String eligibilityFailure = checkLocalAccountEligibility(link, remoteIp, now);
        if (eligibilityFailure != null) {
            rateLimiter.recordBrokerRefusal(link.getSecurityNo());
            quarantineRejected(deploymentId, link.getSecurityNo(), config, profile, tokens);
            String ref = auditService.record(deploymentId, "ONEID_DIRECT_ELIGIBILITY_DENIED", "DENIED",
                    eligibilityFailure, link.getSecurityNo(), null, null, remoteIp, null,
                    "local account eligibility check failed");
            return new DirectLoginOutcome(OutcomeStatus.DENIED, null, eligibilityFailure, ref);
        }

        if (hasUnreadableMfaSecret(findSecurity(link.getSecurityNo()))) {
            // Told here, on the way back from ONE ID: the page with the local proof only reads, so it
            // could neither end the sign-in nor leave an audit row and a reference for the user.
            quarantineRejected(deploymentId, link.getSecurityNo(), config, profile, tokens);
            String ref = auditService.record(deploymentId, "ONEID_DIRECT_MFA_UNREADABLE", "DENIED",
                    MFA_SECRET_UNREADABLE, link.getSecurityNo(), null, null, remoteIp, null,
                    "stored MFA secret could not be read; an administrator must reset it");
            return new DirectLoginOutcome(OutcomeStatus.DENIED, null, MFA_SECRET_UNREADABLE, ref);
        }

        // Pre-validate UAO / federation entitlements so 0 active UAOs or invalid entitlements fail early.
        // A sign-in never asks for the gateway's token: the user is not known until ONE ID has
        // answered, so the request cannot name the organisation, and a request for a health
        // service that names none would have ONE ID's own picker make the choice (OntarioMD
        // SSO03.01 forbids that). With the gateway on CARLOS therefore chooses here, whatever the
        // tokens say, and the gateway's token is asked for later by a connect that names the
        // organisation settled on this grant.
        OneIdUaoService.ResolutionResult uaoCheck =
                uaoService.resolveInitialUao(
                        profile, tokens, link.getExpectedProviderNo(),
                        config.isGatewayEnabled()
                                ? OneIdUaoService.OrganisationChoice.CARLOS_CHOOSES
                                : OneIdUaoService.OrganisationChoice.REGISTERED_SOURCE);
        if (uaoCheck.status() == OneIdUaoService.ResolutionStatus.DENIED) {
            quarantineRejected(deploymentId, link.getSecurityNo(), config, profile, tokens);
            String ref = auditService.record(deploymentId, "ONEID_DIRECT_UAO_DENIED", "DENIED",
                    uaoCheck.reasonCode(), link.getSecurityNo(), null, null, remoteIp, null,
                    "UAO/entitlement resolution denied Direct Login");
            return new DirectLoginOutcome(OutcomeStatus.DENIED, null, uaoCheck.reasonCode(), ref);
        }

        OneIdSecurityEpoch epoch = securityEpochDao.findBySecurityNo(link.getSecurityNo()).orElse(null);
        long accountGen = epoch != null ? epoch.getAccountGeneration() : 1L;

        String rawHandle = mintHexSecret32();
        String handleSha = OneIdTokenValidator.sha256Hex(OneIdExactBytes.toUtf8Bytes(rawHandle));
        // The tokens prove who signed in; the CARLOS session that follows does not use them, so their
        // ten-minute life does not end it. The user may go on after ONE ID's own session has ended
        // (Ontario Health ONE ID specification, DC_GR_14).
        Instant sessionEndsAt = now.plusSeconds(MAX_SESSION_SECONDS);

        OneIdBrowserGrant grant = new OneIdBrowserGrant();
        grant.setDeploymentId(config.getDeploymentId());
        grant.setGrantHandleSha256(handleSha);
        grant.setFlowMode(FLOW_MODE_DIRECT);
        grant.setStatus(GRANT_STATUS_PENDING_LOCAL_PROOF);
        grant.setSecurityNo(link.getSecurityNo());
        grant.setExpectedProviderNo(link.getExpectedProviderNo());
        grant.setLinkGeneration(link.getLinkGeneration());
        grant.setAccountGeneration(accountGen);
        grant.setProfileGeneration(config.getProfileGeneration());
        grant.setModeGeneration(config.getDirectModeGeneration());
        grant.setGatewayGeneration(config.isGatewayEnabled() ? config.getGatewayModeGeneration() : null);
        grant.setIssuerExact(tokens.issuerExact());
        grant.setSubjectExact(tokens.subjectExact());
        grant.setBrokerSidExact(tokens.brokerSidExact());
        if (uaoCheck.selectedUao() != null) {
            grant.setSelectedUaoUpi(uaoCheck.selectedUao().uaoUpi());
            grant.setSelectedUaoName(uaoCheck.selectedUao().friendlyName());
        }
        if (uaoCheck.availableOptions() != null && !uaoCheck.availableOptions().isEmpty()) {
            grant.setEncryptedEntitlements(
                    uaoService.encryptGrantEntitlements(deploymentId, handleSha, uaoCheck.availableOptions()));
        }
        // The sign-in's access token is not a gateway token (see above): it is not kept, no launch
        // context is kept with it, and the grant records no token organisation. The gateway
        // refuses this grant until a connect naming its organisation has added a step-up grant.
        grant.setUpstreamIdp(tokens.upstreamIdp());
        grant.setAcrValue(tokens.acrValue());
        grant.setAmrValues(OneIdStepUpService.serializeAmrValues(tokens.amrValues()));
        grant.setBrokerIat(tokens.brokerIat());
        grant.setBrokerAuthTime(tokens.brokerAuthTime());
        grant.setIdleExpiresAt(idleEnd(now, sessionEndsAt));
        grant.setAbsoluteExpiresAt(sessionEndsAt);
        // The column is required, and every check ends the grant at the earliest of the three times.
        grant.setBrokerExpiresAt(sessionEndsAt);
        grant.setCreatedAt(now);
        grant.setUpdatedAt(now);
        browserGrantDao.persist(grant);

        // Kept to the session's end: signing out sends the ID token back so that ONE ID ends its session too.
        tokenCleanupService.quarantineTokens(
                deploymentId,
                grant.getId(),
                link.getSecurityNo(),
                config.getProfileGeneration(),
                profile,
                tokens,
                false,
                sessionEndsAt);

        // Rotate to a 300s pre-auth session carrying NO "user" attribute (LoginFilter blocks all clinical routes).
        HttpSession oldSession = request.getSession(false);
        if (oldSession != null) {
            try {
                oldSession.invalidate();
            } catch (IllegalStateException ignored) {
                // Already invalid.
            }
        }
        HttpSession preAuthSession = request.getSession(true);
        preAuthSession.setMaxInactiveInterval(PRE_AUTH_CHALLENGE_TTL_SECONDS);
        preAuthSession.setAttribute(SESSION_PENDING_DIRECT_HANDLE, rawHandle); // nosemgrep: tainted-session-from-http-request -- server-minted opaque handle
        preAuthSession.setAttribute(SESSION_PENDING_DIRECT_ATTEMPTS, 0);

        String ref = auditService.recordInTransaction(
                deploymentId,
                "ONEID_DIRECT_CHALLENGE_STAGED",
                "SUCCESS",
                null,
                link.getSecurityNo(),
                null,
                grant.getId(),
                remoteIp,
                null,
                "pre-auth local proof staged");
        return new DirectLoginOutcome(OutcomeStatus.CHALLENGE_REQUIRED, null, null, ref);
    }

    /**
     * Inspects the staged {@code PENDING_LOCAL_PROOF} grant and returns which local proof controls
     * must be rendered on {@code GET /oneId/directChallenge}.
     *
     * @param request  HttpServletRequest current pre-auth request
     * @param config   OneIdProfileConfig active config
     * @param profile  OneIdRegistrationProfile active profile
     * @param remoteIp String client IP
     * @return ChallengeViewState view model for the challenge form
     */
    public ChallengeViewState inspectPendingChallenge(
            HttpServletRequest request,
            OneIdProfileConfig config,
            OneIdRegistrationProfile profile,
            String remoteIp) {
        Optional<PendingGrantContext> ctxOpt = resolvePendingGrant(request, config);
        if (ctxOpt.isEmpty() || !GRANT_STATUS_PENDING_LOCAL_PROOF.equals(ctxOpt.get().grant().getStatus())) {
            return new ChallengeViewState(false, "", false, false, false, null, false, false, false, 0, "NO_PENDING_CHALLENGE");
        }
        PendingGrantContext ctx = ctxOpt.get();
        Security security = findSecurity(ctx.grant().getSecurityNo());
        if (security == null || !Objects.equals(security.getProviderNo(), ctx.grant().getExpectedProviderNo())) {
            return new ChallengeViewState(false, "", false, false, false, null, false, false, false, 0, "ACCOUNT_CHANGED");
        }
        ProofRequirements reqs = computeProofRequirements(security, profile, ctx.grant(), remoteIp, clock.instant());
        if (reqs.mfaUnreadable()) {
            return new ChallengeViewState(false, "", false, false, false, null, false, false, false, 0, MFA_SECRET_UNREADABLE);
        }
        HttpSession preAuthSession = request.getSession(false);
        String qrImageData = null;
        if (reqs.mfaEnrollment() && preAuthSession != null) {
            String pendingSecret = resolveOrMintPendingMfaEnrollSecret(preAuthSession);
            qrImageData = mfaManager.getQRCodeImageData(security.getSecurityNo(), pendingSecret);
        }
        int usedAttempts = readPendingAttempts(preAuthSession);
        int remaining = Math.max(0, NativeLocalAuthBridge.MAX_PENDING_MFA_ATTEMPTS - usedAttempts);
        return new ChallengeViewState(
                true,
                maskUserName(security.getUserName()),
                reqs.forcedReset(),
                reqs.mfaCode(),
                reqs.mfaEnrollment(),
                qrImageData,
                reqs.pin(),
                reqs.localPassword(),
                reqs.auaRequired(),
                remaining,
                null);
    }

    static String maskUserName(String userName) {
        if (userName == null || userName.isBlank()) {
            return "";
        }
        String trimmed = userName.trim();
        if (trimmed.length() <= 2) {
            return "*".repeat(trimmed.length());
        }
        return trimmed.charAt(0) + "***" + trimmed.charAt(trimmed.length() - 1);
    }

    /**
     * Waits for the turn of the login behind this request's pending sign-in and reserves the check of
     * its local proof. Runs outside a transaction, because it can wait for other requests.
     *
     * @param request  HttpServletRequest current pre-auth POST request
     * @param config   OneIdProfileConfig active config
     * @param remoteIp String client IP
     * @return OneIdLocalProofReservation for {@link #submitLocalProof}; the caller closes it once that
     *         method has returned
     */
    public OneIdLocalProofReservation reserveLocalProof(
            HttpServletRequest request, OneIdProfileConfig config, String remoteIp) {
        Security security = resolvePendingGrant(request, config)
                .map(ctx -> findSecurity(ctx.grant().getSecurityNo()))
                .orElse(null);
        return security == null
                ? OneIdLocalProofReservation.none()
                : OneIdLocalProofReservation.reserve(rateLimiter, security, remoteIp);
    }

    /**
     * Validates submitted local proofs (forced reset, MFA/TOTP with QR enrollment and replay guard,
     * PIN, local password fallback, AUA acceptance) and either transitions to {@code PENDING_UAO} or
     * completes primary session activation through {@link PrimarySessionCompletionService}.
     *
     * @param request    HttpServletRequest current pre-auth POST request
     * @param response   HttpServletResponse current response
     * @param config     OneIdProfileConfig active config
     * @param profile    OneIdRegistrationProfile active profile
     * @param submission ChallengeSubmission clinician's submitted proof fields
     * @param remoteIp   String client IP
     * @param reservation OneIdLocalProofReservation from {@link #reserveLocalProof}, taken for this request
     * @return DirectLoginOutcome completion, UAO picker requirement, retryable error, or terminal denial
     */
    // The attempt counter commits its own change to the login row while this transaction is open, and
    // the enrollment and the password reset then lock that row here. At REPEATABLE READ this
    // transaction would still hold the row as it was before, and MariaDB (from 11.6.2,
    // innodb_snapshot_isolation) refuses the lock with error 1020 and rolls everything back.
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public DirectLoginOutcome submitLocalProof(
            HttpServletRequest request,
            HttpServletResponse response,
            OneIdProfileConfig config,
            OneIdRegistrationProfile profile,
            ChallengeSubmission submission,
            String remoteIp,
            OneIdLocalProofReservation reservation) {
        String deploymentId = config.getDeploymentIdAsString();
        Instant now = clock.instant();
        // Taken before the live eligibility read and the proof checks, as native sign-in takes it
        // before the password check: a revocation that lands after this point refuses the session
        // this proof would activate, here or after the UAO picker.
        long authStartEpoch = accountAccessRevocationService.currentRevocationEpoch();
        Optional<PendingGrantContext> ctxOpt = resolvePendingGrant(request, config);
        if (ctxOpt.isEmpty() || !GRANT_STATUS_PENDING_LOCAL_PROOF.equals(ctxOpt.get().grant().getStatus())) {
            String ref = auditService.record(deploymentId, "ONEID_DIRECT_PROOF_MISSING", "DENIED",
                    "NO_PENDING_CHALLENGE", null, null, null, remoteIp, null, "missing or expired pending grant");
            return new DirectLoginOutcome(OutcomeStatus.DENIED, null, "NO_PENDING_CHALLENGE", ref);
        }

        PendingGrantContext ctx = ctxOpt.get();
        OneIdBrowserGrant grant = ctx.grant();
        HttpSession preAuthSession = request.getSession(false);

        if (OneIdLocalProofReservation.BUSY.equals(reservation.refusalCode())) {
            // Another request may still be checking an answer for this sign-in: leave it as it is.
            String ref = auditService.record(deploymentId, "ONEID_DIRECT_PROOF_REFUSED", "DENIED",
                    OneIdLocalProofReservation.BUSY, grant.getSecurityNo(), null, grant.getId(), remoteIp, null,
                    "local proof not checked: other proofs were still being checked");
            return new DirectLoginOutcome(OutcomeStatus.DENIED, null, OneIdLocalProofReservation.BUSY, ref);
        }

        // Re-verify active link, security epoch, Security, Provider, roles, expiry, lockout, and _oneid.use r.
        String liveValidationError = reservation.refusalCode() != null
                ? reservation.refusalCode()
                : revalidateLinkEpochAndEligibility(config, grant, remoteIp, now);
        if (liveValidationError == null && !reservation.isFor(grant.getSecurityNo())) {
            // The pending sign-in was replaced after the reservation: this login's turn was not taken.
            liveValidationError = "REAUTH_REQUIRED";
        }
        if (liveValidationError != null) {
            revokePendingGrant(grant, preAuthSession, now);
            String ref = auditService.record(deploymentId, "ONEID_DIRECT_ELIGIBILITY_DENIED", "DENIED",
                    liveValidationError, grant.getSecurityNo(), null, grant.getId(), remoteIp, null,
                    "live link/epoch/eligibility check failed on submit");
            return new DirectLoginOutcome(OutcomeStatus.DENIED, null, liveValidationError, ref);
        }

        Security security = findSecurity(grant.getSecurityNo());
        ProofRequirements reqs = computeProofRequirements(security, profile, grant, remoteIp, now);
        if (reqs.mfaUnreadable()) {
            revokePendingGrant(grant, preAuthSession, now);
            String ref = auditService.record(deploymentId, "ONEID_DIRECT_MFA_UNREADABLE", "DENIED",
                    MFA_SECRET_UNREADABLE, security.getSecurityNo(), null, grant.getId(), remoteIp, null,
                    "stored MFA secret could not be read; an administrator must reset it");
            return new DirectLoginOutcome(OutcomeStatus.DENIED, null, MFA_SECRET_UNREADABLE, ref);
        }

        // 1. AUA acceptance check (matches native login AUA policy).
        if (reqs.auaRequired() && !submission.auaAccepted()) {
            return new DirectLoginOutcome(OutcomeStatus.RETRYABLE_PROOF_ERROR, null, "AUA_REQUIRED", null);
        }

        // 2. Forced password reset check (requires valid current password + compliant new password).
        // Only checked here; the new password is saved once every other proof has passed (below).
        String passwordResetVersion = null;
        if (reqs.forcedReset()) {
            if (!NativeLocalAuthBridge.verifyLocalPassword(securityManager, security, submission.localPassword())) {
                return handleFailedProofAttempt(
                        deploymentId, security, grant, preAuthSession, remoteIp, now, reservation, "INVALID_LOCAL_PASSWORD");
            }
            if (submission.newPassword() != null && PasswordHashHelper.exceedsBcryptLimit(submission.newPassword())) {
                return new DirectLoginOutcome(OutcomeStatus.RETRYABLE_PROOF_ERROR, null, "NEW_PASSWORD_TOO_LONG", null);
            }
            if (submission.newPassword() == null
                    || !Objects.equals(submission.newPassword(), submission.confirmNewPassword())
                    || PasswordPolicy.validate(
                            submission.newPassword(),
                            io.github.carlos_emr.CarlosProperties.getInstance()).messageKey() != null) {
                return new DirectLoginOutcome(OutcomeStatus.RETRYABLE_PROOF_ERROR, null, "PASSWORD_POLICY_VIOLATION", null);
            }
            if (repeatsEarlierPassword(submission, security)) {
                return new DirectLoginOutcome(OutcomeStatus.RETRYABLE_PROOF_ERROR, null, "NEW_PASSWORD_USED_BEFORE", null);
            }
            // The login state and password hash the current password was just checked against.
            passwordResetVersion = SecurityEditVersion.forPasswordReset(security);
        } else if (reqs.localPassword()) {
            // Shared/unclassified workstation local password verification when neither MFA nor PIN applies.
            if (!NativeLocalAuthBridge.verifyLocalPassword(securityManager, security, submission.localPassword())) {
                return handleFailedProofAttempt(
                        deploymentId, security, grant, preAuthSession, remoteIp, now, reservation, "INVALID_LOCAL_PASSWORD");
            }
        }

        // 3. Native LAN/WAN PIN verification.
        if (reqs.pin()) {
            if (!NativeLocalAuthBridge.verifyLocalPin(securityManager, security, submission.pin())) {
                return handleFailedProofAttempt(
                        deploymentId, security, grant, preAuthSession, remoteIp, now, reservation, "INVALID_PIN");
            }
        }

        // 4. Native MFA verification or in-flow QR enrollment (DB-backed SecurityDao.MfaAttempt + lockout).
        String enrolledMfaSecret = null;
        if (reqs.mfaCode()) {
            String secret = readMfaSecretFailClosed(security);
            SecurityDao.MfaAttempt attempt = NativeLocalAuthBridge.verifyTotpWithReplayGuard(
                    securityDao, security, secret, submission.mfaCode(), now, reqs.forcedReset());
            if (attempt == SecurityDao.MfaAttempt.BLOCKED) {
                revokePendingGrant(grant, preAuthSession, now);
                String ref = auditService.record(deploymentId, "ONEID_DIRECT_MFA_LOCKED", "DENIED",
                        "ACCOUNT_OR_IP_LOCKED", security.getSecurityNo(), null, grant.getId(),
                        remoteIp, null, "DB-backed MFA attempt limit reached or MFA secret unavailable");
                return new DirectLoginOutcome(OutcomeStatus.DENIED, null, "ACCOUNT_OR_IP_LOCKED", ref);
            }
            if (attempt != SecurityDao.MfaAttempt.ACCEPTED) {
                return handleFailedProofAttempt(
                        deploymentId, security, grant, preAuthSession, remoteIp, now, reservation, "INVALID_MFA_CODE");
            }
        } else if (reqs.mfaEnrollment()) {
            String pendingSecret = preAuthSession != null
                    && preAuthSession.getAttribute(SESSION_PENDING_MFA_ENROLL_SECRET) instanceof String s
                    && !s.isBlank()
                    ? s : null;
            if (pendingSecret == null) {
                return new DirectLoginOutcome(
                        OutcomeStatus.RETRYABLE_PROOF_ERROR, null, "MFA_ENROLLMENT_REQUIRED", null);
            }
            SecurityDao.MfaAttempt attempt = NativeLocalAuthBridge.verifyTotpWithReplayGuard(
                    securityDao, security, pendingSecret, submission.mfaCode(), now, reqs.forcedReset());
            if (attempt == SecurityDao.MfaAttempt.BLOCKED) {
                revokePendingGrant(grant, preAuthSession, now);
                String ref = auditService.record(deploymentId, "ONEID_DIRECT_MFA_LOCKED", "DENIED",
                        "ACCOUNT_OR_IP_LOCKED", security.getSecurityNo(), null, grant.getId(),
                        remoteIp, null, "DB-backed MFA attempt limit reached during enrollment");
                return new DirectLoginOutcome(OutcomeStatus.DENIED, null, "ACCOUNT_OR_IP_LOCKED", ref);
            }
            if (attempt != SecurityDao.MfaAttempt.ACCEPTED) {
                return handleFailedProofAttempt(
                        deploymentId, security, grant, preAuthSession, remoteIp, now, reservation, "INVALID_MFA_CODE");
            }
            enrolledMfaSecret = pendingSecret;
        }

        // Every proof has passed. An MFA enrollment is saved first, as a native sign-in completes MFA
        // before its forced reset page: a refused enrollment then leaves the password untouched.
        if (enrolledMfaSecret != null) {
            Provider enrollProvider = providerDao.getProvider(security.getProviderNo());
            LoggedInInfo enrollInfo = new LoggedInInfo();
            enrollInfo.setLoggedInProvider(enrollProvider);
            enrollInfo.setLoggedInSecurity(security);
            try {
                mfaManager.saveMfaSecret(enrollInfo, security, enrolledMfaSecret);
            } catch (Exception enrollFailure) {
                revokePendingGrant(grant, preAuthSession, now);
                String ref = auditService.record(deploymentId, "ONEID_DIRECT_MFA_ENROLLMENT_FAILED", "DENIED",
                        "MFA_ENROLLMENT_FAILED", security.getSecurityNo(), null, grant.getId(),
                        remoteIp, null, "failed to persist newly enrolled MFA secret");
                return new DirectLoginOutcome(OutcomeStatus.DENIED, null, "MFA_ENROLLMENT_FAILED", ref);
            }
            preAuthSession.removeAttribute(SESSION_PENDING_MFA_ENROLL_SECRET);
            if (passwordResetVersion != null) {
                // The enrollment changed the login row this transaction has held under lock since
                // the enrollment checked it against the proof-time version, moving lastUpdateDate
                // on. Write it out, since the reset reads the row again under lock and would
                // otherwise discard it, and bind the reset to the row as the enrollment left it.
                // Read it back for that: MariaDB keeps lastUpdateDate in whole seconds only.
                securityDao.flush();
                passwordResetVersion = SecurityEditVersion.forPasswordReset(
                        securityDao.findForUpdate(security.getSecurityNo()));
            }
        }

        if (passwordResetVersion != null) {
            DirectLoginOutcome refused = saveForcedPasswordReset(deploymentId, security, grant, preAuthSession,
                    passwordResetVersion, submission.newPassword(), remoteIp, now, authStartEpoch);
            if (refused != null) {
                return refused;
            }
        }

        // Genuine local proof succeeded: clear local failure counters (never cleared on broker arrival).
        rateLimiter.clearLocalProofFailures(security.getSecurityNo());

        if (passwordResetVersion != null) {
            // The reset revokes this login's sessions and moves its revocation sequence on once this
            // transaction commits, so a session activated here would be ended by its own reset.
            // The sign-in stops here instead and the clinician signs in again with the new password.
            revokePendingGrant(grant, preAuthSession, now);
            String ref = auditService.recordInTransaction(deploymentId, "ONEID_DIRECT_PASSWORD_RESET", "SUCCESS",
                    "PASSWORD_UPDATED", security.getSecurityNo(), null, grant.getId(), remoteIp, null,
                    "forced password reset saved; Direct ONE ID sign-in ends for a fresh sign-in");
            return new DirectLoginOutcome(OutcomeStatus.PASSWORD_UPDATED, null, "PASSWORD_UPDATED", ref);
        }

        // 5. Resolve UAO BEFORE invoking PrimarySessionCompletionService so /select_facility never conflicts.
        if (grant.getSelectedUaoUpi() == null || grant.getSelectedUaoUpi().isBlank()) {
            if (grant.getId() != null) {
                int transitioned = browserGrantDao.transitionStatusConditionally(
                        grant.getId(), GRANT_STATUS_PENDING_LOCAL_PROOF, GRANT_STATUS_PENDING_UAO, now);
                if (transitioned != 1) {
                    String ref = auditService.record(deploymentId, "ONEID_DIRECT_CONCURRENT_CLAIM", "DENIED",
                            "CONCURRENT_GRANT_TRANSITION", security.getSecurityNo(), null, grant.getId(),
                            remoteIp, null, "concurrent Direct Login proof submission rejected");
                    return new DirectLoginOutcome(OutcomeStatus.DENIED, null, "CONCURRENT_GRANT_TRANSITION", ref);
                }
            }
            grant.setStatus(GRANT_STATUS_PENDING_UAO);
            grant.setUpdatedAt(now);
            if (grant.getId() == null) {
                browserGrantDao.merge(grant);
            }
            preAuthSession.setAttribute(SESSION_DIRECT_AUTH_START_EPOCH, authStartEpoch);
            return new DirectLoginOutcome(OutcomeStatus.UAO_PICKER_REQUIRED, null, null, null);
        }

        return activateDirectPrimarySession(
                request, response, config, security, grant, GRANT_STATUS_PENDING_LOCAL_PROOF,
                ctx.rawHandle(), submission.mobileOptimized(), submission.submitType(), remoteIp, now,
                authStartEpoch);
    }

    /**
     * Completes Direct ONE ID primary session activation after UAO selection on
     * {@code POST /oneId/uaoSelect} when the grant was in {@code PENDING_UAO}.
     *
     * @param request         HttpServletRequest current pre-auth request
     * @param response        HttpServletResponse current response
     * @param config          OneIdProfileConfig active config
     * @param mobileOptimized boolean mobile UI flag
     * @param submitType      String mobile/full-site mode
     * @param remoteIp        String client IP
     * @return DirectLoginOutcome completed or pending-facility outcome
     */
    @Transactional
    public DirectLoginOutcome completeAfterUaoSelection(
            HttpServletRequest request,
            HttpServletResponse response,
            OneIdProfileConfig config,
            boolean mobileOptimized,
            String submitType,
            String remoteIp) {
        String deploymentId = config.getDeploymentIdAsString();
        Instant now = clock.instant();
        Optional<PendingGrantContext> ctxOpt = resolveGrantAwaitingOrganisation(request, config);
        if (ctxOpt.isEmpty() || ctxOpt.get().grant().getSelectedUaoUpi() == null) {
            return new DirectLoginOutcome(OutcomeStatus.DENIED, null, "UAO_NOT_BOUND", null);
        }
        OneIdBrowserGrant grant = ctxOpt.get().grant();
        HttpSession preAuthSession = request.getSession(false);

        // The revocation sequence the local proof was checked under. Without it, or with one ahead
        // of the current sequence (the counter is per JVM and restarts from zero), this request
        // cannot tell whether the login was revoked after the proof, so it asks for a new sign-in.
        Object storedEpoch = preAuthSession == null ? null : preAuthSession.getAttribute(SESSION_DIRECT_AUTH_START_EPOCH);
        if (!(storedEpoch instanceof Long authStartEpoch)
                || authStartEpoch > accountAccessRevocationService.currentRevocationEpoch()) {
            revokePendingGrant(grant, preAuthSession, now);
            String ref = auditService.record(deploymentId, "ONEID_DIRECT_UAO_REAUTH_REQUIRED", "DENIED",
                    "REAUTH_REQUIRED", grant.getSecurityNo(), null, grant.getId(), remoteIp, null,
                    "local proof revocation sequence missing after UAO selection");
            return new DirectLoginOutcome(OutcomeStatus.DENIED, null, "REAUTH_REQUIRED", ref);
        }

        // Revalidate live account link, security epoch, Security, Provider, roles, lockout, expiry,
        // and _oneid.use r BEFORE activating the primary session so recovery unlink or privilege
        // revocation during the UAO picker window immediately blocks login.
        String liveValidationError = revalidateLinkEpochAndEligibility(config, grant, remoteIp, now);
        if (liveValidationError != null) {
            revokePendingGrant(grant, preAuthSession, now);
            String ref = auditService.record(deploymentId, "ONEID_DIRECT_UAO_POST_ELIGIBILITY_DENIED", "DENIED",
                    liveValidationError, grant.getSecurityNo(), null, grant.getId(), remoteIp, null,
                    "live link/epoch/eligibility check failed after UAO selection");
            return new DirectLoginOutcome(OutcomeStatus.DENIED, null, liveValidationError, ref);
        }

        Security security = findSecurity(grant.getSecurityNo());
        if (security == null || !Objects.equals(security.getProviderNo(), grant.getExpectedProviderNo())) {
            revokePendingGrant(grant, preAuthSession, now);
            return new DirectLoginOutcome(OutcomeStatus.DENIED, null, "ACCOUNT_CHANGED", null);
        }
        return activateDirectPrimarySession(
                request, response, config, security, grant, GRANT_STATUS_PENDING_UAO,
                ctxOpt.get().rawHandle(), mobileOptimized, submitType, remoteIp, now, authStartEpoch);
    }

    private DirectLoginOutcome activateDirectPrimarySession(
            HttpServletRequest request,
            HttpServletResponse response,
            OneIdProfileConfig config,
            Security security,
            OneIdBrowserGrant grant,
            String expectedFromStatus,
            String rawHandle,
            boolean mobileOptimized,
            String submitType,
            String remoteIp,
            Instant now,
            long authStartEpoch) {
        String deploymentId = config.getDeploymentIdAsString();
        // A revocation already recorded since the proof refuses before anything is activated, so no
        // grant transition is made for it. Neither path writes the strict sign-in audit row: it is
        // written only once completion's own revocation check has passed.
        if (accountAccessRevocationService.wasRevokedSince(
                security.getSecurityNo(), security.getProviderNo(), authStartEpoch)) {
            revokePendingGrant(grant, request.getSession(false), now);
            return revokedDuringSignIn(deploymentId, security, grant, remoteIp, null);
        }
        Provider provider = providerDao.getProvider(security.getProviderNo());
        if (provider == null || !"1".equals(provider.getStatus())) {
            revokePendingGrant(grant, request.getSession(false), now);
            String ref = auditService.record(deploymentId, "ONEID_DIRECT_PROVIDER_INACTIVE", "DENIED",
                    "PROVIDER_INACTIVE", security.getSecurityNo(), null, grant.getId(), remoteIp, null,
                    "provider inactive before session activation");
            return new DirectLoginOutcome(OutcomeStatus.DENIED, null, "PROVIDER_INACTIVE", ref);
        }

        List<SecUserRole> roles = secUserRoleDao.getUserRoles(provider.getProviderNo());
        String roleCsv = roles == null ? "" : roles.stream()
                .map(SecUserRole::getRoleName)
                .filter(Objects::nonNull)
                .collect(Collectors.joining(","));
        String expiredDays = NativeLocalAuthBridge.computeExpiredDays(security, now);
        String[] strAuth = {
                provider.getProviderNo(),
                provider.getFirstName() != null ? provider.getFirstName() : "",
                provider.getLastName() != null ? provider.getLastName() : "",
                "",
                roleCsv,
                expiredDays
        };

        // Filled when the grant is committed, written once completion's revocation check has passed.
        AtomicReference<String> signInAuditData = new AtomicReference<>();
        PrimarySessionCompletionRequest completionRequest = PrimarySessionCompletionRequest
                .builder(request, response, security, strAuth)
                .remoteIp(remoteIp)
                .mobileOptimized(mobileOptimized)
                .submitType(submitType)
                // One that lands while the session is being activated is caught after the session
                // is registered; completion then unwinds it and runs the failure callback below.
                .revokedSinceAuthentication(() -> accountAccessRevocationService.wasRevokedSince(
                        security.getSecurityNo(), security.getProviderNo(), authStartEpoch))
                .oneIdGrantCommitCallback((pendingFacility, resolvedFacilityId) -> {
                    String targetStatus = pendingFacility
                            ? PrimarySessionCompletionService.GRANT_STATUS_PENDING_FACILITY
                            : PrimarySessionCompletionService.GRANT_STATUS_ACTIVE;
                    if (grant.getId() != null) {
                        int claimed = browserGrantDao.transitionStatusConditionally(
                                grant.getId(), expectedFromStatus, targetStatus, now);
                        if (claimed != 1) {
                            throw new ConcurrentGrantTransitionException();
                        }
                    }
                    grant.setStatus(targetStatus);
                    // The user has just answered the local proof: the inactivity limit starts here.
                    grant.setIdleExpiresAt(idleEnd(now, grant.getAbsoluteExpiresAt()));
                    grant.setUpdatedAt(now);
                    if (grant.getId() == null) {
                        browserGrantDao.merge(grant);
                    }
                    signInAuditData.set(resolvedFacilityId != null
                            ? "grantId=" + grant.getId() + ",facilityId=" + resolvedFacilityId
                            : "grantId=" + grant.getId() + ",pendingFacility=" + pendingFacility);
                    return new CommittedOneIdPrimaryGrant(
                            rawHandle, grant.getId(), deploymentId, security.getSecurityNo());
                })
                .oneIdActivationAuditRecorder(() -> strictAuditWriter.writeStrict(
                        provider.getProviderNo(),
                        "oneid_direct_login",
                        "oneid",
                        String.valueOf(grant.getId()),
                        remoteIp,
                        signInAuditData.get()))
                .oneIdPreActivationFailureCallback(committed -> {
                    // Compensating cleanup: mark staged grant REVOKED and queue token revocation.
                    grant.setStatus(PrimarySessionCompletionService.GRANT_STATUS_REVOKED);
                    grant.setEncryptedAccessToken(null);
                    grant.setAccessTokenExpiresAt(null);
                    grant.setUpdatedAt(clock.instant());
                    browserGrantDao.merge(grant);
                    if (grant.getId() != null) {
                        cleanupQueueDao.transitionHeldToPendingByGrantId(grant.getId(), clock.instant());
                    }
                })
                .build();

        PrimarySessionCompletionOutcome outcome;
        try {
            outcome = primarySessionCompletionService.completePrimarySession(completionRequest);
        } catch (ConcurrentGrantTransitionException concurrentLoss) {
            String ref = auditService.record(deploymentId, "ONEID_DIRECT_CONCURRENT_CLAIM", "DENIED",
                    "CONCURRENT_GRANT_TRANSITION", security.getSecurityNo(), null, grant.getId(),
                    remoteIp, null, "concurrent Direct Login activation rejected");
            return new DirectLoginOutcome(OutcomeStatus.DENIED, null, "CONCURRENT_GRANT_TRANSITION", ref);
        }
        if (outcome.getStatus() == PrimarySessionCompletionOutcome.Status.MISSING_PROVIDER) {
            String ref = auditService.record(deploymentId, "ONEID_DIRECT_MISSING_PROVIDER", "DENIED",
                    "MISSING_PROVIDER", security.getSecurityNo(), null, grant.getId(), remoteIp, null,
                    "provider record missing during activation");
            return new DirectLoginOutcome(OutcomeStatus.DENIED, outcome, "MISSING_PROVIDER", ref);
        }
        if (outcome.getStatus() == PrimarySessionCompletionOutcome.Status.REVOKED) {
            return revokedDuringSignIn(deploymentId, security, grant, remoteIp, outcome);
        }

        String ref = auditService.recordInTransaction(
                deploymentId,
                "ONEID_DIRECT_LOGIN_ACTIVATED",
                "SUCCESS",
                outcome.getStatus().name(),
                security.getSecurityNo(),
                security.getSecurityNo(),
                grant.getId(),
                remoteIp,
                null,
                "Direct ONE ID primary session activated");

        OutcomeStatus status = outcome.getStatus() == PrimarySessionCompletionOutcome.Status.PENDING_FACILITY
                ? OutcomeStatus.PENDING_FACILITY
                : OutcomeStatus.COMPLETED;
        return new DirectLoginOutcome(status, outcome, null, ref);
    }

    /** The two rules of the native forced reset: not the current password, and none the clinic's history rule forbids. */
    private boolean repeatsEarlierPassword(ChallengeSubmission submission, Security security) {
        boolean currentAllowed = Boolean.parseBoolean(io.github.carlos_emr.CarlosProperties.getInstance()
                .getProperty("IGNORE_PASSWORD_REQUIREMENTS"));
        return (!currentAllowed && Objects.equals(submission.newPassword(), submission.localPassword()))
                || securityManager.checkPasswordAgainstPrevious(submission.newPassword(), security.getProviderNo());
    }

    /**
     * Saves a forced password reset once every proof of the Direct ONE ID challenge has passed.
     *
     * <p>The reset goes through {@link AccountAccessRevocationService#resetPasswordAndRevoke}, as a
     * native forced reset does: it is written only while the login row still matches the state the
     * current password was checked against, and it removes the login's persisted grants and, once
     * the transaction commits, ends its sessions.</p>
     *
     * <p>It runs after any MFA enrollment of the same challenge. A refused reset leaves that
     * enrollment saved: its one-time code was verified, and the next sign-in asks for it.</p>
     *
     * @param passwordResetVersion String the {@link SecurityEditVersion#forPasswordReset} of the login
     *                             the current password was checked against, or of the row as an MFA
     *                             enrollment in this transaction left it
     * @return DirectLoginOutcome the refusal, or {@code null} when the new password was saved
     */
    private DirectLoginOutcome saveForcedPasswordReset(
            String deploymentId,
            Security security,
            OneIdBrowserGrant grant,
            HttpSession preAuthSession,
            String passwordResetVersion,
            String newPassword,
            String remoteIp,
            Instant now,
            long authStartEpoch) {
        // A login revoked while its proof was checked is not given a new password by this sign-in.
        if (accountAccessRevocationService.wasRevokedSince(
                security.getSecurityNo(), security.getProviderNo(), authStartEpoch)) {
            revokePendingGrant(grant, preAuthSession, now);
            return revokedDuringSignIn(deploymentId, security, grant, remoteIp, null);
        }
        if (!accountAccessRevocationService.resetPasswordAndRevoke(
                security.getSecurityNo(), passwordResetVersion, securityManager.encodePassword(newPassword))) {
            revokePendingGrant(grant, preAuthSession, now);
            String ref = auditService.record(deploymentId, "ONEID_DIRECT_PASSWORD_RESET_STALE", "DENIED",
                    "ACCOUNT_CHANGED", security.getSecurityNo(), null, grant.getId(), remoteIp, null,
                    "login changed after its forced password reset was checked; nothing saved");
            return new DirectLoginOutcome(OutcomeStatus.DENIED, null, "ACCOUNT_CHANGED", ref);
        }
        return null;
    }

    /**
     * Denies a sign-in whose login was revoked after its local proof was checked; the caller has
     * already revoked the pending grant and discarded the session.
     */
    private DirectLoginOutcome revokedDuringSignIn(
            String deploymentId,
            Security security,
            OneIdBrowserGrant grant,
            String remoteIp,
            PrimarySessionCompletionOutcome outcome) {
        String ref = auditService.record(deploymentId, "ONEID_DIRECT_LOGIN_REVOKED", "DENIED",
                "REAUTH_REQUIRED", security.getSecurityNo(), null, grant.getId(), remoteIp, null,
                "login revoked during Direct ONE ID sign-in");
        return new DirectLoginOutcome(OutcomeStatus.DENIED, outcome, "REAUTH_REQUIRED", ref);
    }

    private DirectLoginOutcome handleFailedProofAttempt(
            String deploymentId,
            Security security,
            OneIdBrowserGrant grant,
            HttpSession preAuthSession,
            String remoteIp,
            Instant now,
            OneIdLocalProofReservation reservation,
            String reasonCode) {
        boolean isMfaFailure = "INVALID_MFA_CODE".equals(reasonCode);
        if (!isMfaFailure) {
            reservation.recordFailedAttempt();
        }
        int totalFailures = rateLimiter.recordLocalProofFailure(security.getSecurityNo());
        int sessionAttempts = readPendingAttempts(preAuthSession) + 1;
        if (preAuthSession != null) {
            preAuthSession.setAttribute(SESSION_PENDING_DIRECT_ATTEMPTS, sessionAttempts);
        }
        boolean nativeBlocked = !isMfaFailure
                && NativeLocalAuthBridge.isIpOrAccountBlocked(remoteIp, security.getUserName());
        if (nativeBlocked
                || sessionAttempts >= NativeLocalAuthBridge.MAX_PENDING_MFA_ATTEMPTS
                || totalFailures >= OneIdRateLimiter.MAX_LOCAL_PROOF_FAILURES) {
            if (isMfaFailure) {
                reservation.recordFailedAttempt();
            }
            revokePendingGrant(grant, preAuthSession, now);
            String terminalReason = nativeBlocked ? "ACCOUNT_OR_IP_LOCKED" : "PROOF_ATTEMPTS_EXCEEDED";
            String ref = auditService.record(deploymentId, "ONEID_DIRECT_PROOF_LOCKOUT", "DENIED",
                    terminalReason, security.getSecurityNo(), null, grant.getId(), remoteIp, null,
                    "Direct ONE ID local proof locked after failed attempts");
            return new DirectLoginOutcome(OutcomeStatus.DENIED, null, terminalReason, ref);
        }
        return new DirectLoginOutcome(OutcomeStatus.RETRYABLE_PROOF_ERROR, null, reasonCode, null);
    }

    private String revalidateLinkEpochAndEligibility(
            OneIdProfileConfig config, OneIdBrowserGrant grant, String remoteIp, Instant now) {
        Optional<OneIdAccountLink> linkOpt = accountLinkDao.findByDeploymentAndSecurityNo(
                config.getDeploymentId(), grant.getSecurityNo());
        if (linkOpt.isEmpty() || linkOpt.get().getLinkGeneration() != grant.getLinkGeneration()) {
            return "LINK_CHANGED";
        }
        OneIdSecurityEpoch epoch = securityEpochDao.findBySecurityNo(grant.getSecurityNo()).orElse(null);
        long liveAccountGen = epoch != null ? epoch.getAccountGeneration() : 1L;
        if (liveAccountGen != grant.getAccountGeneration()) {
            return "ACCOUNT_EPOCH_CHANGED";
        }
        return checkLocalAccountEligibility(linkOpt.get(), remoteIp, now);
    }

    private String resolveOrMintPendingMfaEnrollSecret(HttpSession preAuthSession) {
        Object existing = preAuthSession.getAttribute(SESSION_PENDING_MFA_ENROLL_SECRET);
        if (existing instanceof String secret && !secret.isBlank()) {
            return secret;
        }
        String fresh = MfaManager.generateMfaSecret();
        preAuthSession.setAttribute(SESSION_PENDING_MFA_ENROLL_SECRET, fresh);
        return fresh;
    }

    private Security findSecurity(Integer securityNo) {
        return securityNo == null ? null : securityDao.find(securityNo.intValue());
    }

    private String checkLocalAccountEligibility(OneIdAccountLink link, String remoteIp, Instant now) {
        Security security = findSecurity(link.getSecurityNo());
        if (security == null || !Objects.equals(security.getProviderNo(), link.getExpectedProviderNo())) {
            return "SECURITY_PROVIDER_MISMATCH";
        }
        if (NativeLocalAuthBridge.isAccountExpired(security, now)) {
            return "ACCOUNT_EXPIRED";
        }
        if (rateLimiter.isAccountLockedOut(security.getSecurityNo())
                || NativeLocalAuthBridge.isIpOrAccountBlocked(remoteIp, security.getUserName())) {
            return "ACCOUNT_OR_IP_LOCKED";
        }
        Provider provider = providerDao.getProvider(security.getProviderNo());
        if (provider == null || !"1".equals(provider.getStatus())) {
            return "PROVIDER_INACTIVE";
        }
        List<SecUserRole> roles = secUserRoleDao.getUserRoles(provider.getProviderNo());
        if (roles == null || roles.isEmpty()) {
            return "NO_ACTIVE_ROLES";
        }
        LoggedInInfo transientInfo = new LoggedInInfo();
        transientInfo.setLoggedInProvider(provider);
        transientInfo.setLoggedInSecurity(security);
        if (!securityInfoManager.hasPrivilegeReadOnly(transientInfo, OneIdPrivileges.USE, "r", null)) {
            return "MISSING_ONEID_PRIVILEGE";
        }
        return null;
    }

    private ProofRequirements computeProofRequirements(
            Security security,
            OneIdRegistrationProfile profile,
            OneIdBrowserGrant grant,
            String remoteIp,
            Instant now) {
        boolean forcedReset = NativeLocalAuthBridge.requiresForcedPasswordReset(security);
        boolean mfaRequired = MfaManager.isOscarMfaEnabled() && Boolean.TRUE.equals(security.isUsingMfa());
        String mfaSecret = mfaRequired ? readMfaSecretFailClosed(security) : null;
        boolean mfaEnrolled = mfaRequired && mfaSecret != null && !mfaSecret.isBlank();
        boolean mfaCode = mfaRequired && mfaEnrolled;
        // A secret that is stored but cannot be read (the encryption key was replaced, or the value is
        // damaged) is not a missing one: a new set-up would be refused when it is saved, because the
        // login already has a secret, so none is offered.
        boolean mfaUnreadable = mfaRequired && !mfaEnrolled && !security.isMfaRegistrationNeeded();
        boolean mfaEnrollment = mfaRequired && !mfaEnrolled && !mfaUnreadable;
        boolean pin = NativeLocalAuthBridge.requiresPin(security, remoteIp);
        boolean freshPhishingResistant = OneIdStepUpService.evaluateFreshAuthEvidence(profile, grant, now);
        // Require local password during initial MFA enrollment (unless a forced reset already
        // verifies the current password) and on shared/unclassified workstations whenever neither
        // MFA nor PIN applies unless registration attests fresh phishing-resistant auth evidence.
        boolean localPassword = !forcedReset && (mfaEnrollment || (!mfaCode && !pin && !freshPhishingResistant));
        boolean auaRequired = auaRequiredSupplier.getAsBoolean();
        return new ProofRequirements(
                forcedReset, mfaCode, mfaEnrollment, mfaUnreadable, pin, localPassword, auaRequired);
    }

    /** Tells a stored MFA secret that cannot be read from one that was never set up. */
    private boolean hasUnreadableMfaSecret(Security security) {
        if (!MfaManager.isOscarMfaEnabled() || !Boolean.TRUE.equals(security.isUsingMfa())
                || security.isMfaRegistrationNeeded()) {
            return false;
        }
        String secret = readMfaSecretFailClosed(security);
        return secret == null || secret.isBlank();
    }

    /**
     * Verifies a {@code PENDING_UAO} Direct ONE ID grant held in the pre-auth session before
     * rendering or processing {@code /oneId/uaoSelect}, enforcing {@code FLOW_MODE_DIRECT},
     * {@code GRANT_STATUS_PENDING_UAO}, active mode/profile generations, expiry, and live
     * account link + security epoch generations.
     *
     * @param request HttpServletRequest current pre-auth request
     * @param config  OneIdProfileConfig active deployment config
     * @return Optional&lt;OneIdBrowserGrant&gt; verified pending-UAO direct grant, or empty
     */
    public Optional<OneIdBrowserGrant> verifyPendingUaoGrant(
            HttpServletRequest request, OneIdProfileConfig config) {
        return findGrantAwaitingOrganisation(request, config);
    }

    private String readMfaSecretFailClosed(Security security) {
        try {
            return mfaManager.getMfaSecret(security);
        } catch (Exception e) {
            logger.warn("Unable to read MFA secret for ONE ID Direct Login securityNo={}: {}",
                    security.getSecurityNo(), e.getClass().getSimpleName());
            return null;
        }
    }

    /**
     * Finds the pending sign-in of this session that waits for an organisation: its local proof is
     * done, and it is neither ended nor past one of its limits.
     *
     * @param request HttpServletRequest current pre-auth request
     * @param config  OneIdProfileConfig active config
     * @return Optional&lt;OneIdBrowserGrant&gt; the grant; empty when the organisation picker has nothing to serve
     */
    public Optional<OneIdBrowserGrant> findGrantAwaitingOrganisation(
            HttpServletRequest request, OneIdProfileConfig config) {
        if (request == null || config == null || !config.isDirectLoginEnabled()) {
            return Optional.empty();
        }
        Optional<OneIdBrowserGrant> grantOpt = resolveGrantAwaitingOrganisation(request, config)
                .map(PendingGrantContext::grant);
        if (grantOpt.isEmpty()) {
            return Optional.empty();
        }
        OneIdBrowserGrant grant = grantOpt.get();
        Optional<OneIdAccountLink> linkOpt = accountLinkDao.findByDeploymentAndSecurityNo(
                config.getDeploymentId(), grant.getSecurityNo());
        if (linkOpt.isEmpty()
                || !Objects.equals(linkOpt.get().getExpectedProviderNo(), grant.getExpectedProviderNo())
                || linkOpt.get().getLinkGeneration() != grant.getLinkGeneration()) {
            return Optional.empty();
        }
        OneIdSecurityEpoch epoch = securityEpochDao.findBySecurityNo(grant.getSecurityNo()).orElse(null);
        long liveAccountGen = epoch != null ? epoch.getAccountGeneration() : 1L;
        if (liveAccountGen != grant.getAccountGeneration()) {
            return Optional.empty();
        }
        return Optional.of(grant);
    }

    private Optional<PendingGrantContext> resolveGrantAwaitingOrganisation(
            HttpServletRequest request, OneIdProfileConfig config) {
        return resolvePendingGrant(request, config)
                .filter(ctx -> GRANT_STATUS_PENDING_UAO.equals(ctx.grant().getStatus()));
    }

    private Optional<PendingGrantContext> resolvePendingGrant(
            HttpServletRequest request, OneIdProfileConfig config) {
        HttpSession session = request.getSession(false);
        if (session == null) {
            return Optional.empty();
        }
        Object attr;
        try {
            attr = session.getAttribute(SESSION_PENDING_DIRECT_HANDLE);
        } catch (IllegalStateException endedMeanwhile) {
            // A request that was checked before this one has ended the sign-in.
            return Optional.empty();
        }
        if (!(attr instanceof String rawHandle) || rawHandle.isBlank()) {
            return Optional.empty();
        }
        String handleSha = OneIdTokenValidator.sha256Hex(OneIdExactBytes.toUtf8Bytes(rawHandle));
        Optional<OneIdBrowserGrant> grantOpt = browserGrantDao.findByGrantHandleSha256(handleSha);
        if (grantOpt.isEmpty()) {
            return Optional.empty();
        }
        OneIdBrowserGrant grant = grantOpt.get();
        Instant now = clock.instant();
        if (!FLOW_MODE_DIRECT.equals(grant.getFlowMode())
                || !Arrays.equals(grant.getDeploymentId(), config.getDeploymentId())
                || (!GRANT_STATUS_PENDING_LOCAL_PROOF.equals(grant.getStatus())
                        && !GRANT_STATUS_PENDING_UAO.equals(grant.getStatus()))
                || grant.getProfileGeneration() != config.getProfileGeneration()
                || grant.getModeGeneration() != config.getDirectModeGeneration()
                || (grant.getCreatedAt() != null
                        && !now.isBefore(grant.getCreatedAt().plusSeconds(MAX_PENDING_SECONDS)))
                || !now.isBefore(grant.getIdleExpiresAt())
                || !now.isBefore(grant.getAbsoluteExpiresAt())
                || !now.isBefore(grant.getBrokerExpiresAt())) {
            return Optional.empty();
        }
        return Optional.of(new PendingGrantContext(rawHandle, grant));
    }

    private void revokePendingGrant(OneIdBrowserGrant grant, HttpSession preAuthSession, Instant now) {
        grant.setStatus(PrimarySessionCompletionService.GRANT_STATUS_REVOKED);
        grant.setEncryptedAccessToken(null);
        grant.setAccessTokenExpiresAt(null);
        grant.setUpdatedAt(now);
        browserGrantDao.merge(grant);
        if (grant.getId() != null) {
            cleanupQueueDao.transitionHeldToPendingByGrantId(grant.getId(), now);
        }
        if (preAuthSession != null) {
            try {
                preAuthSession.invalidate();
            } catch (IllegalStateException ignored) {
                // Already invalid.
            }
        }
    }

    private static final class ConcurrentGrantTransitionException extends RuntimeException {
        private static final long serialVersionUID = 1L;
    }

    private void quarantineRejected(
            String deploymentId,
            Integer securityNo,
            OneIdProfileConfig config,
            OneIdRegistrationProfile profile,
            OneIdVerifiedTokens tokens) {
        tokenCleanupService.quarantineTokens(
                deploymentId,
                null,
                securityNo,
                config.getProfileGeneration(),
                profile,
                tokens,
                false,
                clock.instant().plus(Duration.ofMinutes(15)));
    }

    private static int readPendingAttempts(HttpSession session) {
        if (session == null) {
            return 0;
        }
        Object val = session.getAttribute(SESSION_PENDING_DIRECT_ATTEMPTS);
        return val instanceof Integer n ? n : 0;
    }

    /** The end of the user's inactivity limit when the user acts at {@code now}, never after the session's own end. */
    private static Instant idleEnd(Instant now, Instant sessionEndsAt) {
        Instant idle = now.plusSeconds(CarlosInactivityLimit.seconds());
        return idle.isAfter(sessionEndsAt) ? sessionEndsAt : idle;
    }

    private static String mintHexSecret32() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return LOWER_HEX.formatHex(bytes);
    }

    private record PendingGrantContext(String rawHandle, OneIdBrowserGrant grant) {
    }

    private record ProofRequirements(
            boolean forcedReset,
            boolean mfaCode,
            boolean mfaEnrollment,
            boolean mfaUnreadable,
            boolean pin,
            boolean localPassword,
            boolean auaRequired) {
    }
}
