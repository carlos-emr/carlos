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

import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.integration.oneid.audit.OneIdSecurityAuditService;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdPrivileges;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdRegistrationProfile;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdRegistrationProfileValidator;
import io.github.carlos_emr.carlos.integration.oneid.crypto.OneIdCryptoContext;
import io.github.carlos_emr.carlos.integration.oneid.crypto.OneIdEnvelopeCipher;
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
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.integration.oneid.protocol.OneIdStrictJsonReader;
import io.github.carlos_emr.carlos.integration.oneid.protocol.OneIdTokenValidator;
import io.github.carlos_emr.carlos.integration.oneid.session.OneIdAssuranceCookie;
import io.github.carlos_emr.carlos.integration.oneid.session.PrimarySessionCompletionService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SessionConstants;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.springframework.transaction.annotation.Transactional;

import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Manages post-login "Connect ONE ID" Step-Up supplement grants without rotating the clinician's
 * existing {@code JSESSIONID}.
 *
 * <p>Security invariants enforced:</p>
 * <ul>
 *   <li>Requires a fully initialized local CARLOS session ({@code "user"}, {@code currentFacility}
 *       confirmed), {@code _oneid.use} {@code r}, and an active {@code oneid_account_link} bound
 *       to this exact {@code security_no} and {@code provider_no}.</li>
 *   <li>Rejects another clinician's ONE ID without disturbing the active local CARLOS session and
 *       immediately schedules its tokens for RFC 7009 revocation.</li>
 *   <li>Preserves {@code HttpSession.getId()} unchanged so encounter note locks, eForm approvals,
 *       email drafts, and multi-tab CSRF tokens remain unbroken.</li>
 *   <li>Binds a host-only dual-proof hex assurance cookie ({@link OneIdAssuranceCookie}), storing
 *       only its SHA-256 hash on {@code oneid_browser_grant}, and requires BOTH the live
 *       {@code HttpSession} and the matching assurance cookie on every ONE ID-gated or
 *       {@code OneAccessGatewayClient} operation.</li>
 * </ul>
 *
 * @since 2026-12-05
 */
public class OneIdStepUpService {

    /** Session attribute storing the opaque step-up supplement grant handle (never upstream tokens). */
    public static final String SESSION_STEPUP_GRANT_HANDLE = "oneIdStepUpGrantHandle";

    /** Grant flow mode value for post-login Step-Up supplement grants. */
    public static final String FLOW_MODE_STEP_UP = "STEP_UP_SUPPLEMENT";

    /** Grant status when a UAO selection picker must still complete. */
    public static final String GRANT_STATUS_PENDING_UAO = "PENDING_UAO";

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final HexFormat LOWER_HEX = HexFormat.of();
    private static final ObjectMapper MAPPER = new ObjectMapper();

    /**
     * Outcome of completing a Step-Up (or mid-session UAO switch) OIDC callback.
     *
     * @param success             boolean {@code true} if the step-up grant was bound
     * @param pickerRequired      boolean {@code true} if {@code /oneId/uaoSelect} must still be shown
     * @param grantId             Long created grant id (when successful)
     * @param selectedUaoUpi      String the organisation settled on the grant, or {@code null} when
     *                            the picker must still be shown or the completion failed
     * @param reasonCode          String denial reason code on failure
     * @param supportRef          String audit support correlation reference
     */
    public record StepUpCompletionOutcome(
            boolean success,
            boolean pickerRequired,
            Long grantId,
            String selectedUaoUpi,
            String reasonCode,
            String supportRef) {

        /**
         * An outcome that settles no organisation: every failure, and a success in which no
         * organisation is reported.
         *
         * @param success        boolean {@code true} if the step-up grant was bound
         * @param pickerRequired boolean {@code true} if {@code /oneId/uaoSelect} must still be shown
         * @param grantId        Long created grant id (when successful)
         * @param reasonCode     String denial reason code on failure
         * @param supportRef     String audit support correlation reference
         */
        public StepUpCompletionOutcome(
                boolean success, boolean pickerRequired, Long grantId, String reasonCode, String supportRef) {
            this(success, pickerRequired, grantId, null, reasonCode, supportRef);
        }
    }

    /**
     * Verified live dual-proof grant snapshot for ONE ID-gated / Provider Gateway operations.
     *
     * @param grant             OneIdBrowserGrant active verified grant
     * @param freshAuthVerified boolean {@code true} ONLY when {@code authTimeTrusted == true} and
     *                          {@code broker_auth_time} satisfies freshness + permitted {@code acr}/{@code amr}
     */
    public record VerifiedStepUpGrant(OneIdBrowserGrant grant, boolean freshAuthVerified) {
    }

    private final OneIdAccountLinkDao accountLinkDao;
    private final OneIdSecurityEpochDao securityEpochDao;
    private final OneIdBrowserGrantDao browserGrantDao;
    private final OneIdTokenCleanupQueueDao cleanupQueueDao;
    private final OneIdTokenCleanupService tokenCleanupService;
    private final OneIdUaoService uaoService;
    private final OneIdEnvelopeCipher cipher;
    private final OneIdSecurityAuditService auditService;
    private final SecurityInfoManager securityInfoManager;
    private final OneIdFederatedDenyLatch denyLatch;
    private final Clock clock;

    /**
     * Constructs the Step-Up grant service without a local deny-latch (compatibility constructor).
     */
    public OneIdStepUpService(
            OneIdAccountLinkDao accountLinkDao,
            OneIdSecurityEpochDao securityEpochDao,
            OneIdBrowserGrantDao browserGrantDao,
            OneIdTokenCleanupQueueDao cleanupQueueDao,
            OneIdTokenCleanupService tokenCleanupService,
            OneIdUaoService uaoService,
            OneIdEnvelopeCipher cipher,
            OneIdSecurityAuditService auditService,
            SecurityInfoManager securityInfoManager,
            Clock clock) {
        this(accountLinkDao, securityEpochDao, browserGrantDao, cleanupQueueDao,
                tokenCleanupService, uaoService, cipher, auditService, securityInfoManager, null, clock);
    }

    /**
     * Constructs the Step-Up grant service with local deny-latch enforcement.
     */
    public OneIdStepUpService(
            OneIdAccountLinkDao accountLinkDao,
            OneIdSecurityEpochDao securityEpochDao,
            OneIdBrowserGrantDao browserGrantDao,
            OneIdTokenCleanupQueueDao cleanupQueueDao,
            OneIdTokenCleanupService tokenCleanupService,
            OneIdUaoService uaoService,
            OneIdEnvelopeCipher cipher,
            OneIdSecurityAuditService auditService,
            SecurityInfoManager securityInfoManager,
            OneIdFederatedDenyLatch denyLatch,
            Clock clock) {
        this.accountLinkDao = Objects.requireNonNull(accountLinkDao, "accountLinkDao");
        this.securityEpochDao = Objects.requireNonNull(securityEpochDao, "securityEpochDao");
        this.browserGrantDao = Objects.requireNonNull(browserGrantDao, "browserGrantDao");
        this.cleanupQueueDao = Objects.requireNonNull(cleanupQueueDao, "cleanupQueueDao");
        this.tokenCleanupService = Objects.requireNonNull(tokenCleanupService, "tokenCleanupService");
        this.uaoService = Objects.requireNonNull(uaoService, "uaoService");
        this.cipher = cipher;
        this.auditService = Objects.requireNonNull(auditService, "auditService");
        this.securityInfoManager = Objects.requireNonNull(securityInfoManager, "securityInfoManager");
        this.denyLatch = denyLatch;
        this.clock = clock != null ? clock : Clock.systemUTC();
    }

    /**
     * Completes a post-login Step-Up or mid-session UAO-switch callback without rotating the
     * clinician's existing {@code HttpSession}.
     *
     * @param request      HttpServletRequest current authenticated request
     * @param response     HttpServletResponse servlet response for emitting {@link OneIdAssuranceCookie}
     * @param config       OneIdProfileConfig active deployment config
     * @param profile      OneIdRegistrationProfile active profile
     * @param tokens       OneIdVerifiedTokens cryptographically verified broker tokens
     * @param gatewayToken boolean {@code true} when the authorisation request named the
     *                     organisation and asked for the gateway's token, which is the only kind
     *                     of token pair that is kept for the gateway. {@code false} for every
     *                     request with the gateway off, and with it on for a request that named
     *                     no organisation: the grant then settles the organisation only, and its
     *                     access token is queued for revocation at once
     * @param remoteIp     String client IP address
     * @return StepUpCompletionOutcome completion result
     */
    @Transactional
    public StepUpCompletionOutcome completeStepUp(
            HttpServletRequest request,
            HttpServletResponse response,
            OneIdProfileConfig config,
            OneIdRegistrationProfile profile,
            OneIdVerifiedTokens tokens,
            boolean gatewayToken,
            String remoteIp) {
        // Never keep a gateway token the deployment has not enabled the gateway for.
        boolean keepForGateway = gatewayToken && config.isGatewayEnabled();
        OneIdUaoService.OrganisationChoice organisationChoice = !config.isGatewayEnabled()
                ? OneIdUaoService.OrganisationChoice.REGISTERED_SOURCE
                : keepForGateway
                        ? OneIdUaoService.OrganisationChoice.TOKEN_CONFIRMS
                        : OneIdUaoService.OrganisationChoice.CARLOS_CHOOSES;
        HttpSession session = request.getSession(false);
        String deploymentId = config.getDeploymentIdAsString();
        if (session == null
                || session.getAttribute("user") == null) {
            quarantineRejectedTokens(deploymentId, null, config, profile, tokens);
            String ref = auditService.record(deploymentId, "ONEID_STEPUP_DENIED", "DENIED",
                    "SESSION_NOT_READY", null, null, null, remoteIp, null,
                    "step-up requires fully initialized session with confirmed facility");
            return new StepUpCompletionOutcome(false, false, null, "SESSION_NOT_READY", ref);
        }

        Security security = (Security) session.getAttribute(SessionConstants.LOGGED_IN_SECURITY);
        String providerNo = String.valueOf(session.getAttribute("user"));
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(session);
        if (security == null || security.getSecurityNo() == null
                || !Objects.equals(providerNo, security.getProviderNo())
                || loggedInInfo == null
                || !securityInfoManager.hasPrivilege(loggedInInfo, OneIdPrivileges.USE, "r", null)) {
            quarantineRejectedTokens(deploymentId, security != null ? security.getSecurityNo() : null,
                    config, profile, tokens);
            String ref = auditService.record(deploymentId, "ONEID_STEPUP_DENIED", "DENIED",
                    "MISSING_PRIVILEGE", security != null ? security.getSecurityNo() : null, null,
                    null, remoteIp, null, "missing _oneid.use r or mismatched security record");
            return new StepUpCompletionOutcome(false, false, null, "MISSING_PRIVILEGE", ref);
        }

        // Verify the ONE ID subject belongs strictly to THIS exact security_no and provider_no.
        Optional<OneIdAccountLink> linkOpt = accountLinkDao.findByDeploymentAndSecurityNo(
                config.getDeploymentId(), security.getSecurityNo());
        if (linkOpt.isEmpty()
                || !Objects.equals(providerNo, linkOpt.get().getExpectedProviderNo())
                || !MessageDigest.isEqual(linkOpt.get().getIssuerExact(), tokens.issuerExact())
                || !MessageDigest.isEqual(linkOpt.get().getSubjectExact(), tokens.subjectExact())) {
            // Reject mismatched clinician's ONE ID WITHOUT disturbing the active local CARLOS session.
            quarantineRejectedTokens(deploymentId, security.getSecurityNo(), config, profile, tokens);
            String ref = auditService.record(deploymentId, "ONEID_STEPUP_SUBJECT_MISMATCH", "DENIED",
                    "SUBJECT_MISMATCH", security.getSecurityNo(), security.getSecurityNo(),
                    null, remoteIp, null, "ONE ID subject did not match active local account link");
            return new StepUpCompletionOutcome(false, false, null, "SUBJECT_MISMATCH", ref);
        }

        OneIdAccountLink link = linkOpt.get();
        OneIdUaoService.ResolutionResult uaoResult = uaoService.resolveInitialUao(
                profile, tokens, providerNo, organisationChoice);
        if (uaoResult.status() == OneIdUaoService.ResolutionStatus.DENIED) {
            quarantineRejectedTokens(deploymentId, security.getSecurityNo(), config, profile, tokens);
            String ref = auditService.record(deploymentId, "ONEID_STEPUP_UAO_DENIED", "DENIED",
                    uaoResult.reasonCode(), security.getSecurityNo(), security.getSecurityNo(),
                    null, remoteIp, null, "UAO/entitlement resolution denied step-up grant");
            return new StepUpCompletionOutcome(false, false, null, uaoResult.reasonCode(), ref);
        }

        // Synchronize grant supersession and installation per HttpSession so concurrent Step-Up or
        // UAO-switch callbacks cannot orphan an active grant with an unreachable session handle.
        synchronized (session) {
            Instant now = clock.instant();
            supersedeExistingStepUpGrant(session, now);

            OneIdSecurityEpoch epoch = securityEpochDao.findBySecurityNo(security.getSecurityNo()).orElse(null);
            long accountGen = epoch != null ? epoch.getAccountGeneration() : 1L;

            String rawGrantHandle = mintHexSecret32();
            String grantHandleSha = OneIdTokenValidator.sha256Hex(OneIdExactBytes.toUtf8Bytes(rawGrantHandle));
            String rawAssuranceCookie = OneIdAssuranceCookie.mintValue();
            String assuranceCookieSha = OneIdTokenValidator.sha256Hex(OneIdExactBytes.toUtf8Bytes(rawAssuranceCookie));

            boolean pickerRequired = uaoResult.status() == OneIdUaoService.ResolutionStatus.PICKER_REQUIRED;
            Instant absoluteExpiresAt = computeBoundedAbsoluteExpiry(now, profile, tokens);
            Instant idleExpiresAt = now.plusSeconds(Math.max(
                    OneIdRegistrationProfileValidator.MIN_IDLE_SECONDS, profile.getMaxIdleSeconds()));

            OneIdBrowserGrant grant = new OneIdBrowserGrant();
            grant.setDeploymentId(config.getDeploymentId());
            grant.setGrantHandleSha256(grantHandleSha);
            grant.setAssuranceCookieSha256(assuranceCookieSha);
            grant.setFlowMode(FLOW_MODE_STEP_UP);
            grant.setStatus(pickerRequired
                    ? GRANT_STATUS_PENDING_UAO : PrimarySessionCompletionService.GRANT_STATUS_ACTIVE);
            grant.setSecurityNo(security.getSecurityNo());
            grant.setExpectedProviderNo(providerNo);
            grant.setLinkGeneration(link.getLinkGeneration());
            grant.setAccountGeneration(accountGen);
            grant.setProfileGeneration(config.getProfileGeneration());
            grant.setModeGeneration(config.getStepUpModeGeneration());
            grant.setGatewayGeneration(config.isGatewayEnabled() ? config.getGatewayModeGeneration() : null);
            grant.setIssuerExact(tokens.issuerExact());
            grant.setSubjectExact(tokens.subjectExact());
            grant.setBrokerSidExact(tokens.brokerSidExact());
            if (uaoResult.selectedUao() != null) {
                grant.setSelectedUaoUpi(uaoResult.selectedUao().uaoUpi());
                grant.setSelectedUaoName(uaoResult.selectedUao().friendlyName());
            }
            if (uaoResult.availableOptions() != null && !uaoResult.availableOptions().isEmpty()) {
                grant.setEncryptedEntitlements(
                        uaoService.encryptGrantEntitlements(deploymentId, grantHandleSha, uaoResult.availableOptions()));
            }
            if (keepForGateway && cipher != null
                    && tokens.rawAccessToken() != null && !tokens.rawAccessToken().isBlank()) {
                grant.setEncryptedAccessToken(cipher.seal(
                        new OneIdCryptoContext(
                                deploymentId,
                                "oneid_browser_grant",
                                "encrypted_access_token",
                                grantHandleSha,
                                "grant_access_token"),
                        tokens.rawAccessToken()));
                grant.setAccessTokenExpiresAt(tokens.accessTokenExpiresAt());
                // Kept with the token they came with, and only for a gateway token.
                grant.setEncryptedLaunchContext(OneIdSealedLaunchContext.seal(
                        cipher, deploymentId, grantHandleSha, tokens.launchParameters()));
            }
            if (keepForGateway) {
                // The organisation the token itself names. The gateway refuses the grant unless
                // this is the organisation selected on it. A token pair that was not asked to
                // name an organisation records none: nothing relies on what it happens to say.
                grant.setTokenUaoUpi(OneIdUaoService.tokenOrganisation(tokens).uaoUpi());
            }
            grant.setUpstreamIdp(tokens.upstreamIdp());
            grant.setAcrValue(tokens.acrValue());
            grant.setAmrValues(serializeAmrValues(tokens.amrValues()));
            grant.setBrokerIat(tokens.brokerIat());
            grant.setBrokerAuthTime(tokens.brokerAuthTime());
            grant.setIdleExpiresAt(idleExpiresAt);
            grant.setAbsoluteExpiresAt(absoluteExpiresAt);
            grant.setBrokerExpiresAt(tokens.brokerExpiresAt());
            grant.setCreatedAt(now);
            grant.setUpdatedAt(now);
            browserGrantDao.persist(grant);

            // Quarantine tokens (HELD_BY_ACTIVE_GRANT for a gateway token, PENDING_REVOKE when identity-only;
            // unsolicited refresh_token always enters PENDING_REVOKE immediately per DC_GR_14).
            tokenCleanupService.quarantineTokens(
                    deploymentId,
                    grant.getId(),
                    security.getSecurityNo(),
                    config.getProfileGeneration(),
                    profile,
                    tokens,
                    keepForGateway,
                    absoluteExpiresAt);

            // Bind onto existing HttpSession WITHOUT rotating JSESSIONID, and emit dual-proof hex cookie.
            session.setAttribute(SESSION_STEPUP_GRANT_HANDLE, rawGrantHandle); // nosemgrep: tainted-session-from-http-request -- server-minted opaque grant handle
            OneIdAssuranceCookie.emit(response, request.getContextPath(), deploymentId, rawAssuranceCookie);

            String ref = auditService.recordInTransaction(
                    deploymentId,
                    "ONEID_STEPUP_CONNECTED",
                    "SUCCESS",
                    pickerRequired ? GRANT_STATUS_PENDING_UAO : null,
                    security.getSecurityNo(),
                    security.getSecurityNo(),
                    grant.getId(),
                    remoteIp,
                    null,
                    "step-up connected without session rotation");
            return new StepUpCompletionOutcome(
                    true, pickerRequired, grant.getId(), grant.getSelectedUaoUpi(), null, ref);
        }
    }

    /**
     * Settles, before the user is sent to ONE ID, which organisation a connect is to name.
     *
     * @param profile         OneIdRegistrationProfile active registration profile
     * @param providerNo      String CARLOS {@code provider_no} of the signed-in user
     * @param requestedUaoUpi String the organisation asked for, or {@code null}
     * @return OneIdUaoService.LaunchOrganisation see {@link OneIdUaoService#settleLaunchOrganisation}
     */
    public OneIdUaoService.LaunchOrganisation settleLaunchOrganisation(
            OneIdRegistrationProfile profile, String providerNo, String requestedUaoUpi) {
        return uaoService.settleLaunchOrganisation(profile, providerNo, requestedUaoUpi);
    }

    /**
     * Verifies BOTH the live {@code HttpSession} grant handle and the matching host-only hex
     * {@link OneIdAssuranceCookie} (plus live link/epoch/generation/expiry/profile invariants) for
     * any ONE ID-gated or {@code OneAccessGatewayClient} operation.
     *
     * @param request              HttpServletRequest current request
     * @param config               OneIdProfileConfig active deployment config
     * @param profile              OneIdRegistrationProfile active profile
     * @param requireFreshAuth     boolean {@code true} when caller requires fresh/phishing-resistant auth evidence
     * @return Optional&lt;VerifiedStepUpGrant&gt; verified grant, or empty if dual-proof fails or fresh auth absent
     */
    public Optional<VerifiedStepUpGrant> verifyDualProofGrant(
            HttpServletRequest request,
            OneIdProfileConfig config,
            OneIdRegistrationProfile profile,
            boolean requireFreshAuth) {
        if (request == null || config == null || profile == null) {
            return Optional.empty();
        }
        HttpSession session = request.getSession(false);
        if (session == null || session.getAttribute("user") == null) {
            return Optional.empty();
        }

        // Support either Direct ONE ID primary grant or post-login Step-Up supplement grant.
        String primaryHandle = asNonBlankString(session.getAttribute(SessionConstants.ONEID_PRIMARY_GRANT_HANDLE));
        String stepUpHandle = asNonBlankString(session.getAttribute(SESSION_STEPUP_GRANT_HANDLE));
        String activeHandle = stepUpHandle != null ? stepUpHandle : primaryHandle;
        return verifyGrantByHandle(request, session, config, profile, requireFreshAuth, activeHandle);
    }

    /**
     * Verifies the grant a Direct ONE ID session was opened with, whatever step-up grant the
     * session also holds, by the same checks as {@link #verifyDualProofGrant}.
     *
     * <p>A session keeps the handle of a step-up grant after that grant has ended without a
     * disconnect. The organisation picker uses this method then, so that it serves the grant the
     * ONE ID account page shows as the session's (OntarioMD SSO03.05). The gateway never does:
     * it refuses a session whose step-up grant has ended until the user connects again.</p>
     *
     * @param request          HttpServletRequest current request
     * @param config           OneIdProfileConfig active deployment config
     * @param profile          OneIdRegistrationProfile active profile
     * @param requireFreshAuth boolean {@code true} when caller requires fresh auth evidence
     * @return Optional&lt;VerifiedStepUpGrant&gt; the verified Direct grant, or empty when the
     *         session was not opened with ONE ID or that grant fails a check
     */
    public Optional<VerifiedStepUpGrant> verifyPrimaryGrant(
            HttpServletRequest request,
            OneIdProfileConfig config,
            OneIdRegistrationProfile profile,
            boolean requireFreshAuth) {
        if (request == null || config == null || profile == null) {
            return Optional.empty();
        }
        HttpSession session = request.getSession(false);
        if (session == null || session.getAttribute("user") == null) {
            return Optional.empty();
        }
        String primaryHandle = asNonBlankString(session.getAttribute(SessionConstants.ONEID_PRIMARY_GRANT_HANDLE));
        return verifyGrantByHandle(request, session, config, profile, requireFreshAuth, primaryHandle);
    }

    /**
     * Says whether a grant is inside its idle, absolute and ONE ID session limits.
     *
     * @param grant OneIdBrowserGrant the grant, or {@code null}
     * @param now   Instant the time to judge by
     * @return boolean {@code false} for no grant and for a grant without an idle or absolute limit
     */
    public static boolean isInsideLimits(OneIdBrowserGrant grant, Instant now) {
        return grant != null && now != null
                && grant.getIdleExpiresAt() != null && now.isBefore(grant.getIdleExpiresAt())
                && grant.getAbsoluteExpiresAt() != null && now.isBefore(grant.getAbsoluteExpiresAt())
                && (grant.getBrokerExpiresAt() == null || now.isBefore(grant.getBrokerExpiresAt()));
    }

    /**
     * Verifies a {@code PENDING_UAO} Step-Up grant bound to the current authenticated browser
     * session before permitting UAO selection on {@code /oneId/uaoSelect}, enforcing dual-proof
     * assurance cookie verification, mode/profile generations, expiry, session identity, live
     * account link/epoch, and local deny-latch checks.
     *
     * @param request HttpServletRequest current authenticated request
     * @param config  OneIdProfileConfig active deployment config
     * @param profile OneIdRegistrationProfile active profile
     * @return Optional&lt;OneIdBrowserGrant&gt; verified pending-UAO Step-Up grant, or empty
     */
    public Optional<OneIdBrowserGrant> verifyPendingUaoGrant(
            HttpServletRequest request,
            OneIdProfileConfig config,
            OneIdRegistrationProfile profile) {
        if (request == null || config == null || profile == null) {
            return Optional.empty();
        }
        HttpSession session = request.getSession(false);
        if (session == null || session.getAttribute("user") == null) {
            return Optional.empty();
        }
        String stepUpHandle = asNonBlankString(session.getAttribute(SESSION_STEPUP_GRANT_HANDLE));
        if (stepUpHandle == null) {
            return Optional.empty();
        }
        String deploymentId = config.getDeploymentIdAsString();
        String handleSha = OneIdTokenValidator.sha256Hex(OneIdExactBytes.toUtf8Bytes(stepUpHandle));
        if (denyLatch != null && denyLatch.isGrantHandleDenied(handleSha)) {
            return Optional.empty();
        }
        Optional<OneIdBrowserGrant> grantOpt = browserGrantDao.findByGrantHandleSha256(handleSha);
        if (grantOpt.isEmpty()) {
            return Optional.empty();
        }
        OneIdBrowserGrant grant = grantOpt.get();
        if (!GRANT_STATUS_PENDING_UAO.equals(grant.getStatus())
                || !FLOW_MODE_STEP_UP.equals(grant.getFlowMode())
                || !Arrays.equals(grant.getDeploymentId(), config.getDeploymentId())
                || !config.isStepUpEnabled()
                || grant.getModeGeneration() != config.getStepUpModeGeneration()
                || grant.getProfileGeneration() != config.getProfileGeneration()
                || !isInsideLimits(grant, clock.instant())) {
            return Optional.empty();
        }
        Optional<String> cookieVal = OneIdAssuranceCookie.extractSingleValidValue(request, deploymentId);
        if (cookieVal.isEmpty() || grant.getAssuranceCookieSha256() == null) {
            return Optional.empty();
        }
        String presentedSha = OneIdTokenValidator.sha256Hex(OneIdExactBytes.toUtf8Bytes(cookieVal.get()));
        if (!MessageDigest.isEqual(
                OneIdExactBytes.toUtf8Bytes(presentedSha),
                OneIdExactBytes.toUtf8Bytes(grant.getAssuranceCookieSha256()))) {
            return Optional.empty();
        }
        Security security = (Security) session.getAttribute(SessionConstants.LOGGED_IN_SECURITY);
        if (security == null || !Objects.equals(security.getSecurityNo(), grant.getSecurityNo())
                || !Objects.equals(String.valueOf(session.getAttribute("user")), grant.getExpectedProviderNo())) {
            return Optional.empty();
        }
        if (denyLatch != null
                && denyLatch.isSecurityNoDeniedForGeneration(grant.getSecurityNo(), grant.getAccountGeneration())) {
            return Optional.empty();
        }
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

    private Optional<VerifiedStepUpGrant> verifyGrantByHandle(
            HttpServletRequest request,
            HttpSession session,
            OneIdProfileConfig config,
            OneIdRegistrationProfile profile,
            boolean requireFreshAuth,
            String activeHandle) {
        if (activeHandle == null) {
            return Optional.empty();
        }
        String deploymentId = config.getDeploymentIdAsString();

        String handleSha = OneIdTokenValidator.sha256Hex(OneIdExactBytes.toUtf8Bytes(activeHandle));
        if (denyLatch != null && denyLatch.isGrantHandleDenied(handleSha)) {
            return Optional.empty();
        }
        Optional<OneIdBrowserGrant> grantOpt = browserGrantDao.findByGrantHandleSha256(handleSha);
        if (grantOpt.isEmpty()) {
            return Optional.empty();
        }
        OneIdBrowserGrant grant = grantOpt.get();
        if (!PrimarySessionCompletionService.GRANT_STATUS_ACTIVE.equals(grant.getStatus())
                || !Arrays.equals(grant.getDeploymentId(), config.getDeploymentId())) {
            return Optional.empty();
        }

        // For step-up grants, enforce mandatory dual-proof hex assurance cookie verification.
        if (FLOW_MODE_STEP_UP.equals(grant.getFlowMode())) {
            if (!config.isStepUpEnabled() || grant.getModeGeneration() != config.getStepUpModeGeneration()) {
                return Optional.empty();
            }
            Optional<String> cookieVal = OneIdAssuranceCookie.extractSingleValidValue(request, deploymentId);
            if (cookieVal.isEmpty() || grant.getAssuranceCookieSha256() == null) {
                return Optional.empty();
            }
            String presentedSha = OneIdTokenValidator.sha256Hex(OneIdExactBytes.toUtf8Bytes(cookieVal.get()));
            if (!MessageDigest.isEqual(
                    OneIdExactBytes.toUtf8Bytes(presentedSha),
                    OneIdExactBytes.toUtf8Bytes(grant.getAssuranceCookieSha256()))) {
                return Optional.empty();
            }
        } else {
            if (!config.isDirectLoginEnabled() || grant.getModeGeneration() != config.getDirectModeGeneration()) {
                return Optional.empty();
            }
        }

        Instant now = clock.instant();
        if (grant.getProfileGeneration() != config.getProfileGeneration()
                || !now.isBefore(grant.getIdleExpiresAt())
                || !now.isBefore(grant.getAbsoluteExpiresAt())
                || !now.isBefore(grant.getBrokerExpiresAt())) {
            return Optional.empty();
        }

        Security security = (Security) session.getAttribute(SessionConstants.LOGGED_IN_SECURITY);
        if (security == null || !Objects.equals(security.getSecurityNo(), grant.getSecurityNo())
                || !Objects.equals(String.valueOf(session.getAttribute("user")), grant.getExpectedProviderNo())) {
            return Optional.empty();
        }
        if (denyLatch != null
                && denyLatch.isSecurityNoDeniedForGeneration(grant.getSecurityNo(), grant.getAccountGeneration())) {
            return Optional.empty();
        }

        // Verify live account link and security epoch generations so revoked/unlinked accounts fail immediately.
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

        boolean freshAuthVerified = evaluateFreshAuthEvidence(profile, grant, now);
        if (requireFreshAuth && !freshAuthVerified) {
            return Optional.empty();
        }
        return Optional.of(new VerifiedStepUpGrant(grant, freshAuthVerified));
    }

    /**
     * Serializes verified OIDC {@code amr} claim entries losslessly as a JSON array string so
     * individual entries containing commas or whitespace preserve exact boundaries.
     *
     * @param amrValues List&lt;String&gt; verified {@code amr} claim entries
     * @return String JSON array string, or {@code null} when empty
     */
    public static String serializeAmrValues(List<String> amrValues) {
        if (amrValues == null || amrValues.isEmpty()) {
            return null;
        }
        try {
            return MAPPER.writeValueAsString(amrValues);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Unable to serialize AMR values", e);
        }
    }

    /**
     * Parses a persisted {@code amr_values} column value strictly as a JSON array of strings.
     *
     * @param stored String persisted JSON array value
     * @return List&lt;String&gt; decoded exact AMR entries, or empty list if null/invalid
     */
    public static List<String> parseAmrValues(String stored) {
        if (stored == null || stored.isBlank()) {
            return List.of();
        }
        String trimmed = stored.trim();
        if (!trimmed.startsWith("[")) {
            return List.of();
        }
        try {
            JsonNode arr = OneIdStrictJsonReader.parseStrict(trimmed);
            if (!arr.isArray()) {
                return List.of();
            }
            List<String> values = new ArrayList<>();
            for (JsonNode elem : arr) {
                if (!elem.isTextual()) {
                    return List.of();
                }
                values.add(elem.asText());
            }
            return List.copyOf(values);
        } catch (IllegalArgumentException invalidJson) {
            return List.of();
        }
    }

    /**
     * Evaluates whether the grant carries trusted fresh authentication evidence per profile policy
     * (never conflating {@code broker_iat} with {@code auth_time}).
     *
     * <p>Fail-closed invariant: even when {@code authTimeTrusted == true}, at least one configured
     * {@code permittedAcrValues} or {@code permittedAmrValues} allowlist MUST be non-empty and
     * matched by the grant before broker authentication time is accepted as fresh phishing-resistant
     * proof.</p>
     *
     * @param profile OneIdRegistrationProfile active profile
     * @param grant   OneIdBrowserGrant grant to evaluate
     * @param now     Instant current UTC time
     * @return boolean {@code true} only when {@code authTimeTrusted == true}, assurance allowlists
     *         are configured, and {@code brokerAuthTime}, {@code acr}, and {@code amr} satisfy bounds
     */
    public static boolean evaluateFreshAuthEvidence(
            OneIdRegistrationProfile profile, OneIdBrowserGrant grant, Instant now) {
        if (profile == null || grant == null || !profile.isAuthTimeTrusted() || grant.getBrokerAuthTime() == null) {
            return false;
        }
        // Fail closed if authTimeTrusted is enabled without any permitted ACR or AMR strength policy.
        if (profile.getPermittedAcrValues().isEmpty() && profile.getPermittedAmrValues().isEmpty()) {
            return false;
        }
        long ageSeconds = Duration.between(grant.getBrokerAuthTime(), now).getSeconds();
        if (ageSeconds < -profile.getClockSkewSeconds() || ageSeconds > profile.getMaxFreshAuthAgeSeconds()) {
            return false;
        }
        if (!profile.getPermittedAcrValues().isEmpty()) {
            if (grant.getAcrValue() == null || !profile.getPermittedAcrValues().contains(grant.getAcrValue())) {
                return false;
            }
        }
        if (!profile.getPermittedAmrValues().isEmpty()) {
            List<String> grantAmrs = parseAmrValues(grant.getAmrValues());
            if (grantAmrs.isEmpty()) {
                return false;
            }
            boolean anyPermitted = false;
            for (String amr : grantAmrs) {
                if (profile.getPermittedAmrValues().contains(amr)) {
                    anyPermitted = true;
                    break;
                }
            }
            if (!anyPermitted) {
                return false;
            }
        }
        return true;
    }

    private void supersedeExistingStepUpGrant(HttpSession session, Instant now) {
        String existingHandle = asNonBlankString(session.getAttribute(SESSION_STEPUP_GRANT_HANDLE));
        if (existingHandle == null) {
            return;
        }
        String handleSha = OneIdTokenValidator.sha256Hex(OneIdExactBytes.toUtf8Bytes(existingHandle));
        browserGrantDao.findByGrantHandleSha256(handleSha).ifPresent(oldGrant -> {
            if (oldGrant.getId() != null) {
                int updated = browserGrantDao.transitionStatusConditionally(
                        oldGrant.getId(),
                        oldGrant.getStatus(),
                        PrimarySessionCompletionService.GRANT_STATUS_REVOKED,
                        now);
                if (updated == 0) {
                    oldGrant.setStatus(PrimarySessionCompletionService.GRANT_STATUS_REVOKED);
                    oldGrant.setEncryptedAccessToken(null);
                    oldGrant.setAccessTokenExpiresAt(null);
                    oldGrant.setUpdatedAt(now);
                    browserGrantDao.merge(oldGrant);
                } else {
                    oldGrant.setStatus(PrimarySessionCompletionService.GRANT_STATUS_REVOKED);
                    oldGrant.setEncryptedAccessToken(null);
                    oldGrant.setAccessTokenExpiresAt(null);
                    oldGrant.setUpdatedAt(now);
                }
                cleanupQueueDao.transitionHeldToPendingByGrantId(oldGrant.getId(), now);
            } else {
                oldGrant.setStatus(PrimarySessionCompletionService.GRANT_STATUS_REVOKED);
                oldGrant.setEncryptedAccessToken(null);
                oldGrant.setAccessTokenExpiresAt(null);
                oldGrant.setUpdatedAt(now);
                browserGrantDao.merge(oldGrant);
            }
        });
    }

    private void quarantineRejectedTokens(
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

    private static Instant computeBoundedAbsoluteExpiry(
            Instant now, OneIdRegistrationProfile profile, OneIdVerifiedTokens tokens) {
        Instant maxLocal = now.plusSeconds(Math.max(
                OneIdRegistrationProfileValidator.MIN_GRANT_LIFETIME_SECONDS, profile.getMaxGrantLifetimeSeconds()));
        Instant broker = tokens.brokerExpiresAt();
        return (broker != null && broker.isBefore(maxLocal)) ? broker : maxLocal;
    }

    private static String mintHexSecret32() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return LOWER_HEX.formatHex(bytes);
    }

    private static String asNonBlankString(Object value) {
        return (value instanceof String str && !str.isBlank()) ? str : null;
    }
}
