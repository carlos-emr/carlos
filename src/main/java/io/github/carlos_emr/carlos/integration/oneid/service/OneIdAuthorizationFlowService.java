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

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.integration.oneid.audit.OneIdSecurityAuditService;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdJweMode;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdRegistrationProfile;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdResponseMode;
import io.github.carlos_emr.carlos.integration.oneid.crypto.OneIdCryptoContext;
import io.github.carlos_emr.carlos.integration.oneid.crypto.OneIdEnvelopeCipher;
import io.github.carlos_emr.carlos.integration.oneid.crypto.OneIdEnvelopeException;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdAuthAttemptDao;
import io.github.carlos_emr.carlos.integration.oneid.dto.OneIdVerifiedTokens;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdAuthAttempt;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdExactBytes;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdProfileConfig;
import io.github.carlos_emr.carlos.integration.oneid.protocol.OneIdErrorCatalog;
import io.github.carlos_emr.carlos.integration.oneid.protocol.OneIdKeystoreAccess;
import io.github.carlos_emr.carlos.integration.oneid.protocol.OneIdStrictJsonReader;
import io.github.carlos_emr.carlos.integration.oneid.protocol.OneIdTokenExchangeClient;
import io.github.carlos_emr.carlos.integration.oneid.protocol.OneIdTokenValidationException;
import io.github.carlos_emr.carlos.integration.oneid.protocol.OneIdTokenValidator;
import io.github.carlos_emr.carlos.integration.oneid.protocol.OneIdUaoIdentifier;
import io.github.carlos_emr.carlos.integration.oneid.session.OneIdCorrelationCookie;
import io.github.carlos_emr.carlos.integration.oneid.session.OneIdPickerReturn;
import io.github.carlos_emr.carlos.integration.oneid.session.OneIdReturnDestination;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SessionConstants;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.apache.logging.log4j.Logger;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import javax.net.ssl.SSLContext;
import java.io.IOException;
import java.net.URI;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.security.interfaces.RSAPrivateKey;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;

/**
 * Orchestrates Ontario ONE ID OIDC authorization launches, correlation cookie issuance,
 * {@code query} and zero-session {@code form_post} callbacks, {@code /oneId/callbackContinue}
 * continuation, atomic cross-node attempt claims, {@code private_key_jwt} token exchange
 * (with non-retryable {@code EXCHANGE_UNKNOWN} handling), and dispatch to Link, Direct Login,
 * or Step-Up/UAO flows (§4.2, §5.2–§5.3).
 *
 * @since 2026-12-05
 */
public class OneIdAuthorizationFlowService {

    /** Flow types persisted on {@code oneid_auth_attempt.flow_type}. */
    public static final String FLOW_DIRECT_LOGIN = "DIRECT_LOGIN";
    public static final String FLOW_STEP_UP = "STEP_UP";
    public static final String FLOW_LINK = "LINK";
    public static final String FLOW_UAO_SWITCH = "UAO_SWITCH";

    private static final Set<String> VALID_FLOW_TYPES = Set.of(
            FLOW_DIRECT_LOGIN, FLOW_STEP_UP, FLOW_LINK, FLOW_UAO_SWITCH);

    /**
     * Request attribute holding the bounded raw {@code application/x-www-form-urlencoded} POST body
     * captured before servlet parameter parsing (defense-in-depth alongside {@code oneIdRawCallbackStack}).
     */
    public static final String ATTR_CAPTURED_FORM_POST_BODY = "oneid.capturedFormPostBody";

    /** Attempt lifecycle statuses persisted on {@code oneid_auth_attempt.status}. */
    public static final String STATUS_LAUNCHED = "LAUNCHED";
    public static final String STATUS_STAGED_FORM_POST = "STAGED_FORM_POST";
    public static final String STATUS_CLAIMED = "CLAIMED";
    public static final String STATUS_EXCHANGE_UNKNOWN = "EXCHANGE_UNKNOWN";
    public static final String STATUS_PENDING_LINK_CONFIRM = "PENDING_LINK_CONFIRM";
    public static final String STATUS_COMPLETED = "COMPLETED";
    public static final String STATUS_FAILED = "FAILED";

    /** Session attribute storing staged link confirmation attempt ID (5-minute TTL). */
    public static final String SESSION_STAGED_LINK_ATTEMPT_ID = "oneIdStagedLinkAttemptId";

    /** Authorization attempt TTL in seconds (matches {@link OneIdCorrelationCookie#MAX_AGE_SECONDS}). */
    public static final int ATTEMPT_TTL_SECONDS = 300;

    /** Field of the sealed link payload that names the person who confirmed the sign-in. */
    private static final String VERIFIED_BY_OPERATOR = "verifiedByOperatorSecurityNo";

    /** Maximum permitted callback query/body payload size in bytes (16 KiB). */
    public static final int MAX_CALLBACK_BYTES = 16 * 1024;

    private static final Set<String> KNOWN_CALLBACK_KEYS = Set.of(
            "code", "state", "iss", "client_id", "error", "error_description", "error_uri");

    private static final Logger logger = MiscUtils.getLogger();
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final HexFormat LOWER_HEX = HexFormat.of();
    private static final ObjectMapper MAPPER = new ObjectMapper();

    /**
     * Launch instruction returned to web actions so they emit {@code 303 See Other} with
     * {@code Cache-Control: no-store} and {@code Referrer-Policy: no-referrer}.
     */
    public record LaunchOutcome(
            boolean launched,
            String authorizeRedirectUrl,
            String reasonCode,
            String supportRef) {
    }

    /**
     * Callback/continuation outcome telling the web action where to {@code 303} redirect.
     */
    public record CallbackOutcome(
            boolean success,
            String redirectPath,
            String reasonCode,
            String supportRef) {
    }

    /**
     * Decrypted staged link confirmation payload stored on {@code oneid_auth_attempt} for
     * {@code GET|POST /oneId/linkConfirm}.
     *
     * @param expiresAt                    Instant when the link can no longer be finished: the end of the
     *                                     staged sign-in, or of the time the local password entered
     *                                     before it is good for, whichever comes first
     * @param verifiedByOperatorSecurityNo Integer the {@code security_no} of the person who confirmed this
     *                                     sign-in on the recovery page; {@code null} while nobody has
     */
    public record StagedLinkIdentity(
            Long attemptId,
            Integer intendedSecurityNo,
            String intendedProviderNo,
            byte[] issuerExact,
            byte[] subjectExact,
            String subjectFingerprint,
            String upstreamIdp,
            String acrValue,
            List<String> amrValues,
            Instant brokerIat,
            Instant brokerAuthTime,
            Instant expiresAt,
            Integer verifiedByOperatorSecurityNo) {

        /**
         * A short code for this ONE ID that one person can read out to another.
         *
         * @return String the first eight characters of the fingerprint in two groups ({@code A1B2-C3D4})
         */
        public String checkCode() {
            return subjectFingerprint.substring(0, 4).toUpperCase(Locale.ROOT) + "-"
                    + subjectFingerprint.substring(4, 8).toUpperCase(Locale.ROOT);
        }
    }

    private final OneIdProfileRuntimeLoader profileLoader;
    private final OneIdAuthAttemptDao authAttemptDao;
    private final OneIdRateLimiter rateLimiter;
    private final OneIdEnvelopeCipher cipher;
    private final OneIdKeystoreAccess keystoreAccess;
    private final OneIdTokenExchangeClient tokenExchangeClient;
    private final OneIdTokenValidator tokenValidator;
    private final OneIdTokenCleanupService tokenCleanupService;
    private final OneIdDirectLoginService directLoginService;
    private final OneIdStepUpService stepUpService;
    private final OneIdSecurityAuditService auditService;
    private final Clock clock;
    private final PlatformTransactionManager transactionManager;

    /**
     * Constructs the authorization flow service without explicit {@link PlatformTransactionManager}
     * (used in pure unit tests with mocked DAOs).
     */
    public OneIdAuthorizationFlowService(
            OneIdProfileRuntimeLoader profileLoader,
            OneIdAuthAttemptDao authAttemptDao,
            OneIdRateLimiter rateLimiter,
            OneIdEnvelopeCipher cipher,
            OneIdKeystoreAccess keystoreAccess,
            OneIdTokenExchangeClient tokenExchangeClient,
            OneIdTokenValidator tokenValidator,
            OneIdTokenCleanupService tokenCleanupService,
            OneIdDirectLoginService directLoginService,
            OneIdStepUpService stepUpService,
            OneIdSecurityAuditService auditService,
            Clock clock) {
        this(profileLoader, authAttemptDao, rateLimiter, cipher, keystoreAccess,
                tokenExchangeClient, tokenValidator, tokenCleanupService,
                directLoginService, stepUpService, auditService, clock, null);
    }

    /**
     * Constructs the authorization flow service with an explicit {@link PlatformTransactionManager}
     * so attempt claims commit independently BEFORE outbound OIDC token exchange HTTP I/O.
     */
    public OneIdAuthorizationFlowService(
            OneIdProfileRuntimeLoader profileLoader,
            OneIdAuthAttemptDao authAttemptDao,
            OneIdRateLimiter rateLimiter,
            OneIdEnvelopeCipher cipher,
            OneIdKeystoreAccess keystoreAccess,
            OneIdTokenExchangeClient tokenExchangeClient,
            OneIdTokenValidator tokenValidator,
            OneIdTokenCleanupService tokenCleanupService,
            OneIdDirectLoginService directLoginService,
            OneIdStepUpService stepUpService,
            OneIdSecurityAuditService auditService,
            Clock clock,
            PlatformTransactionManager transactionManager) {
        this.profileLoader = Objects.requireNonNull(profileLoader, "profileLoader");
        this.authAttemptDao = Objects.requireNonNull(authAttemptDao, "authAttemptDao");
        this.rateLimiter = Objects.requireNonNull(rateLimiter, "rateLimiter");
        this.cipher = Objects.requireNonNull(cipher, "cipher");
        this.keystoreAccess = Objects.requireNonNull(keystoreAccess, "keystoreAccess");
        this.tokenExchangeClient = Objects.requireNonNull(tokenExchangeClient, "tokenExchangeClient");
        this.tokenValidator = Objects.requireNonNull(tokenValidator, "tokenValidator");
        this.tokenCleanupService = Objects.requireNonNull(tokenCleanupService, "tokenCleanupService");
        this.directLoginService = Objects.requireNonNull(directLoginService, "directLoginService");
        this.stepUpService = Objects.requireNonNull(stepUpService, "stepUpService");
        this.auditService = Objects.requireNonNull(auditService, "auditService");
        this.clock = clock != null ? clock : Clock.systemUTC();
        this.transactionManager = transactionManager;
    }

    /**
     * Launches a new OIDC authorization transaction, persisting {@code oneid_auth_attempt} and
     * emitting a ModSecurity-safe {@link OneIdCorrelationCookie}.
     *
     * @param request            HttpServletRequest current request
     * @param response           HttpServletResponse servlet response
     * @param flowType           String one of {@code DIRECT_LOGIN}, {@code STEP_UP}, {@code LINK}, {@code UAO_SWITCH}
     * @param intendedSecurityNo Integer optional authenticated {@code security_no}
     * @param intendedProviderNo String optional authenticated {@code provider_no}
     * @param returnDestination  OneIdReturnDestination closed local return destination enum
     * @param requestedUaoUpi    String optional {@code uao=<OID:UPI>} for mid-session UAO switch (OIDC Spec §3.3.1)
     * @param remoteIp           String client IP address
     * @return LaunchOutcome redirect URL or denial details
     */
    @Transactional
    public LaunchOutcome launchAuthorization(
            HttpServletRequest request,
            HttpServletResponse response,
            String flowType,
            Integer intendedSecurityNo,
            String intendedProviderNo,
            OneIdReturnDestination returnDestination,
            String requestedUaoUpi,
            String remoteIp) {
        return startAuthorization(request, response, flowType, intendedSecurityNo, intendedProviderNo,
                returnDestination, requestedUaoUpi, remoteIp);
    }

    /**
     * The work of {@link #launchAuthorization}, run in the caller's transaction. A call from this
     * class does not pass through the Spring proxy, so callers here supply the transaction
     * themselves ({@link #launchGatewayTokenRequest} uses {@link #runInNewTransaction}).
     */
    private LaunchOutcome startAuthorization(
            HttpServletRequest request,
            HttpServletResponse response,
            String flowType,
            Integer intendedSecurityNo,
            String intendedProviderNo,
            OneIdReturnDestination returnDestination,
            String requestedUaoUpi,
            String remoteIp) {
        // Reject unknown flow types before profile checks, rate limiting, or persistence.
        if (flowType == null || !VALID_FLOW_TYPES.contains(flowType)) {
            return new LaunchOutcome(false, null, "UNSUPPORTED_FLOW_TYPE", null);
        }
        if (profileLoader.getAvailability() != null && !profileLoader.getAvailability().isOntarioBillingRegion()) {
            return new LaunchOutcome(false, null, "ONEID_UNAVAILABLE", null);
        }
        String clientIpRateKey = OneIdRateLimiter.hashRateLimitIp(remoteIp);
        if (!rateLimiter.tryAcquireLaunch(clientIpRateKey, intendedSecurityNo)) {
            String ref = null;
            if (rateLimiter.tryAcquireAuditLogSlot("launch_rate_limit", clientIpRateKey)) {
                String deployId = profileLoader.getTrustRoots() != null
                        ? profileLoader.getTrustRoots().getDeploymentId() : null;
                if (deployId != null) {
                    ref = auditService.record(deployId, "ONEID_LAUNCH_RATE_LIMITED", "DENIED",
                            "RATE_LIMITED", intendedSecurityNo, intendedSecurityNo, null, remoteIp, null,
                            "launch rate limit exceeded");
                }
            }
            return new LaunchOutcome(false, null, "RATE_LIMITED", ref);
        }
        Optional<OneIdProfileRuntimeLoader.LoadedProfile> loadedOpt = profileLoader.loadActiveProfile();
        if (loadedOpt.isEmpty()) {
            return new LaunchOutcome(false, null, "ONEID_UNAVAILABLE", null);
        }
        OneIdProfileConfig config = loadedOpt.get().config();
        OneIdRegistrationProfile profile = loadedOpt.get().profile();
        String deploymentId = config.getDeploymentIdAsString();

        // Enforce independent mode switches strictly.
        if (FLOW_DIRECT_LOGIN.equals(flowType) && !config.isDirectLoginEnabled()) {
            return new LaunchOutcome(false, null, "DIRECT_LOGIN_DISABLED", null);
        }
        if ((FLOW_STEP_UP.equals(flowType) || FLOW_UAO_SWITCH.equals(flowType)) && !config.isStepUpEnabled()) {
            return new LaunchOutcome(false, null, "STEP_UP_DISABLED", null);
        }
        if (FLOW_LINK.equals(flowType) && !config.isDirectLoginEnabled() && !config.isStepUpEnabled()) {
            return new LaunchOutcome(false, null, "IDENTITY_FLOWS_DISABLED", null);
        }

        // With the gateway on, CARLOS settles the organisation before the user leaves for ONE ID
        // whenever it can (OntarioMD SSO03.01, SSO03.03, SSO03.04). A connect that can name the
        // organisation becomes a request for the gateway's token naming it; one that cannot asks
        // for identity only, and the gateway's token is asked for once the user has chosen. A
        // user with no organisation, or one asking for an organisation that is not theirs, is
        // refused here, before ONE ID is contacted.
        String launchFlowType = flowType;
        String launchUaoUpi = requestedUaoUpi != null && !requestedUaoUpi.isBlank() ? requestedUaoUpi.trim() : null;
        if (config.isGatewayEnabled() && (FLOW_STEP_UP.equals(flowType) || FLOW_UAO_SWITCH.equals(flowType))) {
            OneIdUaoService.LaunchOrganisation settled =
                    stepUpService.settleLaunchOrganisation(profile, intendedProviderNo, launchUaoUpi);
            switch (settled.status()) {
                case NAMED -> {
                    launchFlowType = FLOW_UAO_SWITCH;
                    launchUaoUpi = settled.uaoUpi();
                }
                case ASK_AFTER_SIGN_IN -> {
                    launchFlowType = FLOW_STEP_UP;
                    launchUaoUpi = null;
                }
                default -> {
                    String reason = settled.status() == OneIdUaoService.LaunchOrganisationStatus.NONE_ASSIGNED
                            ? "NO_ACTIVE_UAO" : "UAO_NOT_AUTHORIZED";
                    String ref = auditService.record(deploymentId, "ONEID_LAUNCH_DENIED", "DENIED",
                            reason, intendedSecurityNo, intendedSecurityNo, null, remoteIp, null,
                            "no organisation to name in the authorisation request");
                    return new LaunchOutcome(false, null, reason, ref);
                }
            }
        }
        boolean gatewayToken = asksForGatewayToken(config, launchFlowType, launchUaoUpi);

        // Mint independent 32-byte CSPRNG state, nonce, PKCE code_verifier, and correlation cookie.
        String state = mintBase64Url32();
        String nonce = mintBase64Url32();
        String pkceVerifier = mintBase64Url32();
        String pkceChallenge = computeS256CodeChallenge(pkceVerifier);
        String attemptHex8 = OneIdCorrelationCookie.mintAttemptHex8();
        String corrCookieValue = OneIdCorrelationCookie.mintValue();

        String stateSha = OneIdTokenValidator.sha256Hex(OneIdExactBytes.toUtf8Bytes(state));
        String corrSha = OneIdTokenValidator.sha256Hex(OneIdExactBytes.toUtf8Bytes(corrCookieValue));

        // Assemble requested scopes: approvedIdentityScopes, and approvedGatewayScopes ONLY for a
        // request that asks for the gateway's token (gateway on, organisation named).
        // NEVER request offline_access.
        Set<String> scopeSet = new LinkedHashSet<>();
        for (String scope : profile.getApprovedIdentityScopes()) {
            if (scope != null && !scope.isBlank() && !"offline_access".equalsIgnoreCase(scope.trim())) {
                scopeSet.add(scope.trim());
            }
        }
        if (gatewayToken) {
            for (String scope : profile.getApprovedGatewayScopes()) {
                if (scope != null && !scope.isBlank() && !"offline_access".equalsIgnoreCase(scope.trim())) {
                    scopeSet.add(scope.trim());
                }
            }
        }
        String requestedScopes = String.join(" ", scopeSet);

        // Resource profiles travel with the gateway scopes and under the same condition: Ontario
        // Health reads the two together to decide which resource the token is for. Several are
        // separated by a space, as the scopes are.
        Set<String> resourceProfileSet = new LinkedHashSet<>();
        if (gatewayToken) {
            for (String resourceProfile : profile.getApprovedResourceProfiles()) {
                if (resourceProfile != null && !resourceProfile.isBlank()) {
                    resourceProfileSet.add(resourceProfile.trim());
                }
            }
        }
        String requestedResourceProfiles = String.join(" ", resourceProfileSet);

        Instant now = clock.instant();
        OneIdAuthAttempt attempt = new OneIdAuthAttempt();
        attempt.setDeploymentId(config.getDeploymentId());
        attempt.setAttemptHex8(attemptHex8);
        attempt.setFlowType(launchFlowType);
        attempt.setStatus(STATUS_LAUNCHED);
        attempt.setCorrelationCookieSha256(corrSha);
        attempt.setStateSha256(stateSha);
        String clientIpSha = OneIdSecurityAuditService.hashClientIp(remoteIp);
        attempt.setClientIpSha256(clientIpSha != null ? clientIpSha : OneIdTokenValidator.sha256Hex(new byte[0]));
        attempt.setIntendedSecurityNo(intendedSecurityNo);
        attempt.setIntendedProviderNo(intendedProviderNo);
        attempt.setProfileGeneration(config.getProfileGeneration());
        attempt.setExpectedIssuerExact(OneIdExactBytes.toUtf8Bytes(profile.getIssuer()));
        attempt.setExpectedClientId(profile.getClientId());
        attempt.setReturnDestination(
                (returnDestination != null ? returnDestination : OneIdReturnDestination.PROVIDER_HOME).name());
        attempt.setRequestedScopes(requestedScopes);
        attempt.setRequestedUaoUpi(launchUaoUpi);
        attempt.setEncryptedPkceVerifier(cipher.seal(
                attemptContext(deploymentId, stateSha, "encrypted_pkce_verifier", "pkce_verifier"),
                pkceVerifier));
        attempt.setEncryptedNonce(cipher.seal(
                attemptContext(deploymentId, stateSha, "encrypted_nonce", "oidc_nonce"),
                nonce));
        attempt.setCreatedAt(now);
        attempt.setExpiresAt(now.plusSeconds(ATTEMPT_TTL_SECONDS));
        authAttemptDao.persist(attempt);

        OneIdCorrelationCookie.emit(
                response,
                request.getContextPath(),
                deploymentId,
                attemptHex8,
                corrCookieValue,
                profile.getResponseMode());

        String authorizeUrl = buildAuthorizeRedirectUrl(
                profile, requestedScopes, requestedResourceProfiles, state, nonce, pkceChallenge,
                attempt.getRequestedUaoUpi());

        auditService.record(
                deploymentId,
                "ONEID_AUTH_LAUNCHED",
                "SUCCESS",
                launchFlowType,
                intendedSecurityNo,
                intendedSecurityNo,
                null,
                remoteIp,
                null,
                "attempt=" + attemptHex8);

        return new LaunchOutcome(true, authorizeUrl, null, null);
    }

    /**
     * Says whether an authorisation request asks for the gateway's token.
     *
     * <p>Only a request that names the organisation does, and only with the gateway on. ONE ID
     * shows its own organisation picker to a request that asks for a health service without
     * naming one, and OntarioMD requires that the choice be made in the EMR (SSO03.01), so a
     * request that names no organisation asks for identity scopes alone.</p>
     *
     * @param config          OneIdProfileConfig active deployment config
     * @param flowType        String the flow type of the request
     * @param requestedUaoUpi String the organisation the request names, or {@code null}
     * @return boolean {@code true} when the gateway scopes and resource profiles are requested
     *         and the token pair that comes back is validated and kept as a gateway token
     */
    static boolean asksForGatewayToken(OneIdProfileConfig config, String flowType, String requestedUaoUpi) {
        return config.isGatewayEnabled()
                && FLOW_UAO_SWITCH.equals(flowType)
                && requestedUaoUpi != null
                && !requestedUaoUpi.isBlank();
    }

    /**
     * Says what the access token of a callback may say about the gateway as an audience.
     *
     * <p>A token asked for as the gateway's must name the gateway. The token of a request that
     * asked for identity only (a sign-in, or the first trip of a connect by a user with several
     * organisations) may name it: CARLOS sends no {@code aud}, and the specification makes the
     * gateway the default audience. That holds for a clinic that does not use the gateway too,
     * and it gives such a token no use there: only a token asked for as the gateway's is kept.</p>
     *
     * @param gatewayToken boolean whether the request asked for the gateway's token
     * @return OneIdTokenValidator.GatewayAudience the rule the validator applies
     */
    static OneIdTokenValidator.GatewayAudience gatewayAudience(boolean gatewayToken) {
        return gatewayToken
                ? OneIdTokenValidator.GatewayAudience.REQUIRED
                : OneIdTokenValidator.GatewayAudience.PERMITTED;
    }

    /**
     * Handles {@code GET|POST /oneId/callback}. Under {@code FORM_POST}, runs strictly without
     * creating or touching {@code HttpSession}, stages encrypted callback parameters with a
     * one-use continuation token, and returns a {@code 303} redirect to
     * {@code GET /oneId/callbackContinue?ct=<hex64>}. Under {@code QUERY}, claims and completes
     * the transaction directly.
     *
     * @param request  HttpServletRequest callback request
     * @param response HttpServletResponse servlet response
     * @param remoteIp String client IP
     * @return CallbackOutcome redirect destination
     */
    public CallbackOutcome handleCallback(
            HttpServletRequest request, HttpServletResponse response, String remoteIp) {
        if (profileLoader.getAvailability() != null && !profileLoader.getAvailability().isOntarioBillingRegion()) {
            return failureOutcome(request, null, null, "ONEID_UNAVAILABLE", remoteIp, "inactive profile");
        }
        String ipRateKey = OneIdRateLimiter.hashRateLimitIp(remoteIp);
        if (!rateLimiter.tryAcquireCallback(ipRateKey)) {
            String deployId = profileLoader.getTrustRoots() != null
                    ? profileLoader.getTrustRoots().getDeploymentId() : null;
            return failureOutcome(request, deployId, null, "RATE_LIMITED", remoteIp, "callback rate limit");
        }
        Optional<OneIdProfileRuntimeLoader.LoadedProfile> loadedOpt = profileLoader.loadActiveProfile();
        if (loadedOpt.isEmpty()) {
            return failureOutcome(request, null, null, "ONEID_UNAVAILABLE", remoteIp, "inactive profile");
        }
        OneIdProfileConfig config = loadedOpt.get().config();
        OneIdRegistrationProfile profile = loadedOpt.get().profile();
        String deploymentId = config.getDeploymentIdAsString();

        // Reject duplicate security cookie names (JSESSIONID / CARLOS_ONEID_CORR_* / ASSURANCE_*).
        if (OneIdCorrelationCookie.hasDuplicateSecurityCookies(request)) {
            return failureOutcome(request, deploymentId, null, "DUPLICATE_SECURITY_COOKIE", remoteIp,
                    "duplicate security cookie header rejected");
        }

        // Enforce exact registered HTTP method for the configured response_mode.
        boolean isFormPost = profile.getResponseMode() == OneIdResponseMode.FORM_POST;
        String method = request.getMethod();
        if (isFormPost && !"POST".equalsIgnoreCase(method)) {
            return failureOutcome(request, deploymentId, null, "METHOD_NOT_REGISTERED", remoteIp,
                    "expected POST for form_post response_mode");
        }
        if (!isFormPost && !"GET".equalsIgnoreCase(method)) {
            return failureOutcome(request, deploymentId, null, "METHOD_NOT_REGISTERED", remoteIp,
                    "expected GET for query response_mode");
        }

        // Parse & strictly validate parameters (single-occurrence known keys, <= 16 KiB, valid UTF-8).
        Map<String, String> params;
        try {
            params = isFormPost
                    ? parseAndValidateFormPostCallback(request, profile)
                    : parseAndValidateQueryCallback(request);
        } catch (IllegalArgumentException invalidCallback) {
            return failureOutcome(request, deploymentId, null, "MALFORMED_CALLBACK", remoteIp,
                    invalidCallback.getMessage());
        }

        String state = params.get("state");
        if (state == null || state.isBlank()) {
            return failureOutcome(request, deploymentId, null, "MISSING_STATE", remoteIp, "state missing");
        }
        String code = params.get("code");
        String error = params.get("error");
        // Require exactly one of code or error.
        boolean hasCode = code != null && !code.isBlank();
        boolean hasError = error != null && !error.isBlank();
        if (hasCode == hasError) {
            return failureOutcome(request, deploymentId, null, "INVALID_CODE_ERROR_PAIR", remoteIp,
                    "callback must contain exactly one of code or error");
        }

        String stateSha = OneIdTokenValidator.sha256Hex(OneIdExactBytes.toUtf8Bytes(state));
        Optional<OneIdAuthAttempt> attemptOpt = authAttemptDao.findByStateSha256(stateSha);
        if (attemptOpt.isEmpty()
                || !Arrays.equals(attemptOpt.get().getDeploymentId(), config.getDeploymentId())) {
            return failureOutcome(request, deploymentId, null, "UNKNOWN_STATE", remoteIp, "unknown state");
        }
        OneIdAuthAttempt attempt = attemptOpt.get();
        Instant now = clock.instant();
        if (!STATUS_LAUNCHED.equals(attempt.getStatus())
                || !now.isBefore(attempt.getExpiresAt())
                || attempt.getProfileGeneration() != config.getProfileGeneration()) {
            return failureOutcome(request, deploymentId, attempt.getIntendedSecurityNo(), "ATTEMPT_EXPIRED_OR_REPLAYED",
                    remoteIp, "attempt expired, claimed, or stale generation");
        }

        // Verify correlation cookie matches attempt (fails safely without disturbing active sessions).
        Optional<String> corrVal = OneIdCorrelationCookie.extractSingleValidValue(
                request, deploymentId, attempt.getAttemptHex8());
        if (corrVal.isEmpty()) {
            return failureOutcome(request, deploymentId, attempt.getIntendedSecurityNo(), "MISSING_CORRELATION_COOKIE",
                    remoteIp, "correlation cookie missing or duplicated");
        }
        String presentedCorrSha = OneIdTokenValidator.sha256Hex(OneIdExactBytes.toUtf8Bytes(corrVal.get()));
        if (!MessageDigest.isEqual(
                OneIdExactBytes.toUtf8Bytes(presentedCorrSha),
                OneIdExactBytes.toUtf8Bytes(attempt.getCorrelationCookieSha256()))) {
            return failureOutcome(request, deploymentId, attempt.getIntendedSecurityNo(), "CORRELATION_MISMATCH",
                    remoteIp, "correlation cookie mismatch");
        }

        // RFC 9207 / Ontario Spec §4.2.3 byte-exact iss and client_id check PRIOR to token exchange.
        String iss = params.get("iss");
        if (iss != null && !MessageDigest.isEqual(
                OneIdExactBytes.toUtf8Bytes(iss), attempt.getExpectedIssuerExact())) {
            return failureOutcome(request, deploymentId, attempt.getIntendedSecurityNo(), "ISS_MISMATCH",
                    remoteIp, "RFC 9207 callback iss mismatch");
        }
        String clientIdParam = params.get("client_id");
        if (clientIdParam != null && !MessageDigest.isEqual(
                OneIdExactBytes.toUtf8Bytes(clientIdParam),
                OneIdExactBytes.toUtf8Bytes(attempt.getExpectedClientId()))) {
            return failureOutcome(request, deploymentId, attempt.getIntendedSecurityNo(), "CLIENT_ID_MISMATCH",
                    remoteIp, "callback client_id mismatch");
        }

        if (isFormPost) {
            // Zero-session form_post staging: NEVER touch HttpSession here!
            String continuationToken = mintHex32();
            String contSha = OneIdTokenValidator.sha256Hex(OneIdExactBytes.toUtf8Bytes(continuationToken));
            boolean stagedOk = runInNewTransaction(() -> {
                int staged = authAttemptDao.claimAtomically(
                        attempt.getId(), STATUS_LAUNCHED, STATUS_STAGED_FORM_POST, now);
                if (staged != 1) {
                    return false;
                }
                attempt.setStatus(STATUS_STAGED_FORM_POST);
                attempt.setContinuationTokenSha256(contSha);
                attempt.setEncryptedStagedPayload(sealCallbackPayload(deploymentId, stateSha, params));
                authAttemptDao.merge(attempt);
                return true;
            });
            if (!stagedOk) {
                return failureOutcome(request, deploymentId, attempt.getIntendedSecurityNo(), "ATTEMPT_ALREADY_CLAIMED",
                        remoteIp, "concurrent form_post claim rejected");
            }

            String continuePath = prefixContext(request.getContextPath(), "/oneId/callbackContinue")
                    + "?ct=" + continuationToken;
            return new CallbackOutcome(true, continuePath, null, null);
        }

        // Direct QUERY completion: atomically claim LAUNCHED -> CLAIMED across cluster nodes.
        return claimAndComplete(request, response, config, profile, attempt, STATUS_LAUNCHED, params, remoteIp);
    }

    /**
     * Completes a staged {@code form_post} callback via top-level same-origin
     * {@code GET /oneId/callbackContinue?ct=<64-hex>}, where the browser sends both its original
     * {@code SameSite=Lax} {@code JSESSIONID} and the correlation cookie.
     *
     * @param request           HttpServletRequest top-level GET request
     * @param response          HttpServletResponse servlet response
     * @param continuationToken String 64-character lowercase hex continuation token
     * @param remoteIp          String client IP
     * @return CallbackOutcome redirect destination
     */
    public CallbackOutcome handleFormPostContinuation(
            HttpServletRequest request,
            HttpServletResponse response,
            String continuationToken,
            String remoteIp) {
        if (profileLoader.getAvailability() != null && !profileLoader.getAvailability().isOntarioBillingRegion()) {
            return failureOutcome(request, null, null, "ONEID_UNAVAILABLE", remoteIp, "inactive profile");
        }
        String ipRateKey = OneIdRateLimiter.hashRateLimitIp(remoteIp);
        if (!rateLimiter.tryAcquireCallback(ipRateKey)) {
            String deployId = profileLoader.getTrustRoots() != null
                    ? profileLoader.getTrustRoots().getDeploymentId() : null;
            return failureOutcome(request, deployId, null, "RATE_LIMITED", remoteIp,
                    "callback continuation rate limit");
        }
        Optional<OneIdProfileRuntimeLoader.LoadedProfile> loadedOpt = profileLoader.loadActiveProfile();
        if (loadedOpt.isEmpty()) {
            return failureOutcome(request, null, null, "ONEID_UNAVAILABLE", remoteIp, "inactive profile");
        }
        OneIdProfileConfig config = loadedOpt.get().config();
        OneIdRegistrationProfile profile = loadedOpt.get().profile();
        String deploymentId = config.getDeploymentIdAsString();

        if (continuationToken == null || !continuationToken.matches("^[0-9a-f]{64}$")) {
            return failureOutcome(request, deploymentId, null, "INVALID_CONTINUATION_TOKEN", remoteIp,
                    "malformed continuation token");
        }
        if (OneIdCorrelationCookie.hasDuplicateSecurityCookies(request)) {
            return failureOutcome(request, deploymentId, null, "DUPLICATE_SECURITY_COOKIE", remoteIp,
                    "duplicate security cookie header rejected");
        }

        String contSha = OneIdTokenValidator.sha256Hex(OneIdExactBytes.toUtf8Bytes(continuationToken));
        Optional<OneIdAuthAttempt> attemptOpt = authAttemptDao.findByContinuationTokenSha256(contSha);
        if (attemptOpt.isEmpty()
                || !Arrays.equals(attemptOpt.get().getDeploymentId(), config.getDeploymentId())) {
            return failureOutcome(request, deploymentId, null, "UNKNOWN_CONTINUATION_TOKEN", remoteIp,
                    "continuation token not found");
        }
        OneIdAuthAttempt attempt = attemptOpt.get();
        Instant now = clock.instant();
        if (!STATUS_STAGED_FORM_POST.equals(attempt.getStatus())
                || !now.isBefore(attempt.getExpiresAt())
                || attempt.getProfileGeneration() != config.getProfileGeneration()) {
            return failureOutcome(request, deploymentId, attempt.getIntendedSecurityNo(), "ATTEMPT_EXPIRED_OR_REPLAYED",
                    remoteIp, "staged continuation expired or already used");
        }

        Optional<String> corrVal = OneIdCorrelationCookie.extractSingleValidValue(
                request, deploymentId, attempt.getAttemptHex8());
        if (corrVal.isEmpty()) {
            return failureOutcome(request, deploymentId, attempt.getIntendedSecurityNo(), "MISSING_CORRELATION_COOKIE",
                    remoteIp, "correlation cookie missing on continuation");
        }
        String presentedCorrSha = OneIdTokenValidator.sha256Hex(OneIdExactBytes.toUtf8Bytes(corrVal.get()));
        if (!MessageDigest.isEqual(
                OneIdExactBytes.toUtf8Bytes(presentedCorrSha),
                OneIdExactBytes.toUtf8Bytes(attempt.getCorrelationCookieSha256()))) {
            return failureOutcome(request, deploymentId, attempt.getIntendedSecurityNo(), "CORRELATION_MISMATCH",
                    remoteIp, "correlation cookie mismatch on continuation");
        }

        Map<String, String> stagedParams = openCallbackPayload(
                deploymentId, attempt.getStateSha256(), attempt.getEncryptedStagedPayload());
        return claimAndComplete(
                request, response, config, profile, attempt, STATUS_STAGED_FORM_POST, stagedParams, remoteIp);
    }

    /**
     * Loads and decrypts a staged link confirmation identity for {@code GET|POST /oneId/linkConfirm}.
     *
     * @param attemptId   Long staged attempt id from session
     * @param securityNo  Integer authenticated {@code security_no}
     * @param config      OneIdProfileConfig active config
     * @return Optional&lt;StagedLinkIdentity&gt; decrypted staged link identity if unexpired and matching
     */
    public Optional<StagedLinkIdentity> loadStagedLinkIdentity(
            Long attemptId, Integer securityNo, OneIdProfileConfig config) {
        if (attemptId == null || securityNo == null || config == null) {
            return Optional.empty();
        }
        OneIdAuthAttempt attempt = authAttemptDao.find(attemptId);
        if (attempt == null
                || !Arrays.equals(attempt.getDeploymentId(), config.getDeploymentId())
                || !FLOW_LINK.equals(attempt.getFlowType())
                || !STATUS_PENDING_LINK_CONFIRM.equals(attempt.getStatus())
                || !Objects.equals(securityNo, attempt.getIntendedSecurityNo())) {
            return Optional.empty();
        }
        return openStagedLinkIdentity(attempt, config);
    }

    private Optional<StagedLinkIdentity> openStagedLinkIdentity(OneIdAuthAttempt attempt, OneIdProfileConfig config) {
        // The attempt is created in the request that checked the local password.
        Instant passwordGoodUntil = attempt.getCreatedAt().plus(OneIdAccountLinkService.MAX_LOCAL_REAUTH_AGE);
        Instant endsAt = passwordGoodUntil.isBefore(attempt.getExpiresAt())
                ? passwordGoodUntil : attempt.getExpiresAt();
        if (!clock.instant().isBefore(endsAt) || attempt.getEncryptedStagedPayload() == null) {
            return Optional.empty();
        }
        String deploymentId = config.getDeploymentIdAsString();
        String json = cipher.open(
                attemptContext(deploymentId, attempt.getStateSha256(), "encrypted_staged_payload", "staged_link"),
                attempt.getEncryptedStagedPayload());
        try {
            JsonNode root = OneIdStrictJsonReader.parseStrictObject(json);
            byte[] issuerExact = Base64.getDecoder().decode(root.get("issuerB64").asText());
            byte[] subjectExact = Base64.getDecoder().decode(root.get("subjectB64").asText());
            List<String> amr = new ArrayList<>();
            if (root.has("amr") && root.get("amr").isArray()) {
                for (JsonNode n : root.get("amr")) {
                    if (n.isTextual()) {
                        amr.add(n.asText());
                    }
                }
            }
            Instant brokerIat = Instant.ofEpochSecond(root.get("brokerIat").asLong());
            Instant brokerAuthTime = root.has("brokerAuthTime") && !root.get("brokerAuthTime").isNull()
                    ? Instant.ofEpochSecond(root.get("brokerAuthTime").asLong()) : null;
            return Optional.of(new StagedLinkIdentity(
                    attempt.getId(),
                    attempt.getIntendedSecurityNo(),
                    attempt.getIntendedProviderNo(),
                    issuerExact,
                    subjectExact,
                    root.get("subjectFingerprint").asText(),
                    root.has("upstreamIdp") && root.get("upstreamIdp").isTextual()
                            ? root.get("upstreamIdp").asText() : null,
                    root.has("acr") && root.get("acr").isTextual() ? root.get("acr").asText() : null,
                    List.copyOf(amr),
                    brokerIat,
                    brokerAuthTime,
                    endsAt,
                    root.has(VERIFIED_BY_OPERATOR) ? root.get(VERIFIED_BY_OPERATOR).asInt() : null));
        } catch (Exception e) {
            return Optional.empty();
        }
    }

    /**
     * Lists the ONE ID sign-ins of this deployment that wait for the user to confirm the link.
     *
     * @param config OneIdProfileConfig active config
     * @return List&lt;StagedLinkIdentity&gt; staged identities, oldest first
     */
    public List<StagedLinkIdentity> findStagedLinkIdentities(OneIdProfileConfig config) {
        return authAttemptDao.findUnexpired(
                        config.getDeploymentId(), FLOW_LINK, STATUS_PENDING_LINK_CONFIRM, clock.instant())
                .stream()
                .map(attempt -> openStagedLinkIdentity(attempt, config))
                .flatMap(Optional::stream)
                .toList();
    }

    /**
     * Reads one staged link sign-in for the person who is about to confirm it, and keeps its row
     * locked until the caller's transaction ends.
     *
     * @param attemptId Long staged attempt id
     * @param config    OneIdProfileConfig active config
     * @return Optional&lt;StagedLinkIdentity&gt; the staged identity while it still waits
     */
    public Optional<StagedLinkIdentity> lockStagedLinkIdentity(Long attemptId, OneIdProfileConfig config) {
        return authAttemptDao.findForUpdate(attemptId)
                .filter(attempt -> Arrays.equals(attempt.getDeploymentId(), config.getDeploymentId())
                        && FLOW_LINK.equals(attempt.getFlowType())
                        && STATUS_PENDING_LINK_CONFIRM.equals(attempt.getStatus()))
                .flatMap(attempt -> openStagedLinkIdentity(attempt, config));
    }

    /**
     * Writes into the sealed sign-in who confirmed it. The name travels inside the encrypted and
     * authenticated payload, so it holds for exactly this ONE ID and ends with this sign-in.
     *
     * @param staged             StagedLinkIdentity the sign-in from {@link #lockStagedLinkIdentity}
     * @param operatorSecurityNo Integer {@code security_no} of the confirming person
     * @param config             OneIdProfileConfig active config
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void recordOperatorVerification(
            StagedLinkIdentity staged, Integer operatorSecurityNo, OneIdProfileConfig config) {
        OneIdAuthAttempt attempt = authAttemptDao.findForUpdate(staged.attemptId()).orElseThrow();
        OneIdCryptoContext context = attemptContext(config.getDeploymentIdAsString(), attempt.getStateSha256(),
                "encrypted_staged_payload", "staged_link");
        ObjectNode payload = (ObjectNode) OneIdStrictJsonReader.parseStrictObject(
                cipher.open(context, attempt.getEncryptedStagedPayload()));
        payload.put(VERIFIED_BY_OPERATOR, operatorSecurityNo);
        attempt.setEncryptedStagedPayload(cipher.seal(context, payload.toString()));
        authAttemptDao.merge(attempt);
    }

    /**
     * Erases a staged link confirmation attempt on completion or user cancellation.
     *
     * @param attemptId Long attempt id
     * @param completed boolean {@code true} if committed; {@code false} if cancelled
     */
    @Transactional
    public void eraseStagedLinkAttempt(Long attemptId, boolean completed) {
        if (attemptId == null) {
            return;
        }
        // Another person may be confirming this sign-in at the same moment. Without the lock MariaDB
        // refuses the later of the two updates, and the sign-in would stay open.
        OneIdAuthAttempt attempt = authAttemptDao.findForUpdate(attemptId).orElse(null);
        if (attempt == null) {
            return;
        }
        attempt.setStatus(completed ? STATUS_COMPLETED : STATUS_FAILED);
        attempt.setEncryptedStagedPayload(null);
        authAttemptDao.merge(attempt);
    }

    private CallbackOutcome claimAndComplete(
            HttpServletRequest request,
            HttpServletResponse response,
            OneIdProfileConfig config,
            OneIdRegistrationProfile profile,
            OneIdAuthAttempt attempt,
            String expectedStatus,
            Map<String, String> params,
            String remoteIp) {
        String deploymentId = config.getDeploymentIdAsString();
        Instant now = clock.instant();

        // Step 1 (committed independently BEFORE any outbound HTTP call): atomic single-use claim
        // across cluster nodes so a post-redemption crash or rollback can never make a redeemed
        // authorization code retryable.
        int claimed = runInNewTransaction(
                () -> authAttemptDao.claimAtomically(attempt.getId(), expectedStatus, STATUS_CLAIMED, now));
        if (claimed != 1) {
            return failureOutcome(request, deploymentId, attempt.getIntendedSecurityNo(), "ATTEMPT_ALREADY_CLAIMED",
                    remoteIp, "attempt replay blocked by atomic claim");
        }
        attempt.setStatus(STATUS_CLAIMED);
        attempt.setClaimedAt(now);

        // Clear the single-use correlation cookie immediately.
        OneIdCorrelationCookie.clear(
                response, request.getContextPath(), deploymentId, attempt.getAttemptHex8(), profile.getResponseMode());

        // Map broker error strictly through allowlisted Ontario error catalog.
        String brokerError = params.get("error");
        if (brokerError != null && !brokerError.isBlank()) {
            OneIdErrorCatalog.MappedError mapped = OneIdErrorCatalog.mapBrokerError(brokerError);
            persistAttemptStatus(attempt, STATUS_FAILED, null, null);
            if (attempt.getIntendedSecurityNo() != null) {
                rateLimiter.recordBrokerRefusal(attempt.getIntendedSecurityNo());
            }
            String mappedCode = mapped.allowlistedCode() != null ? mapped.allowlistedCode() : "BROKER_ERROR";
            return auditedFailureOutcome(request, deploymentId, attempt.getIntendedSecurityNo(),
                    mappedCode, remoteIp, "broker returned allowlisted error");
        }

        // Decrypt PKCE verifier + nonce and exchange code via private_key_jwt OUTSIDE DB transaction.
        String pkceVerifier = cipher.open(
                attemptContext(deploymentId, attempt.getStateSha256(), "encrypted_pkce_verifier", "pkce_verifier"),
                attempt.getEncryptedPkceVerifier());
        String expectedNonce = cipher.open(
                attemptContext(deploymentId, attempt.getStateSha256(), "encrypted_nonce", "oidc_nonce"),
                attempt.getEncryptedNonce());

        OneIdProfileRuntimeLoader.ProfileSecrets secrets;
        try {
            secrets = profileLoader.decryptSecrets(config);
        } catch (RuntimeException unreadable) {
            return keyFailure(request, deploymentId, attempt, remoteIp, "KEY_PASSPHRASES_UNREADABLE",
                    "saved key file passphrases could not be decrypted", unreadable);
        }
        RSAPrivateKey signingKey;
        SSLContext oidcMtls;
        Map<String, RSAPrivateKey> decryptionKeys;
        String keyFile = "signing keystore";
        try {
            signingKey = loadSigningPrivateKey(profile, secrets);
            keyFile = "OIDC mTLS keystore";
            oidcMtls = loadOptionalOidcMtls(profile, secrets);
            keyFile = "decryption keystore";
            decryptionKeys = loadOptionalDecryptionKeys(profile, secrets);
        } catch (RuntimeException unusable) {
            return keyFailure(request, deploymentId, attempt, remoteIp, "KEY_FILE_UNUSABLE",
                    "configured key file could not be opened: " + keyFile, unusable);
        }

        // The same answer the launch gave: it decided which scopes were requested.
        boolean gatewayToken = asksForGatewayToken(config, attempt.getFlowType(), attempt.getRequestedUaoUpi());
        Set<String> requestedScopeSet = new LinkedHashSet<>(Arrays.asList(attempt.getRequestedScopes().split("\\s+")));
        OneIdTokenExchangeClient.TokenExchangeResult exchangeResult;
        try {
            exchangeResult = tokenExchangeClient.exchangeCode(
                    profile,
                    signingKey,
                    params.get("code"),
                    pkceVerifier,
                    requestedScopeSet,
                    gatewayToken,
                    oidcMtls);
        } catch (RuntimeException exchangeFailure) {
            persistAttemptStatus(attempt, STATUS_EXCHANGE_UNKNOWN, null, null);
            return auditedFailureOutcome(request, deploymentId, attempt.getIntendedSecurityNo(),
                    "UNKNOWN_REMOTE_OUTCOME", remoteIp, "unexpected failure during token exchange");
        }

        if (exchangeResult.status() == OneIdTokenExchangeClient.ExchangeStatus.EXCHANGE_UNKNOWN) {
            // Non-retry rule: transition to EXCHANGE_UNKNOWN, audit UNKNOWN_REMOTE_OUTCOME, NEVER retry.
            persistAttemptStatus(attempt, STATUS_EXCHANGE_UNKNOWN, null, null);
            return auditedFailureOutcome(request, deploymentId, attempt.getIntendedSecurityNo(),
                    "UNKNOWN_REMOTE_OUTCOME", remoteIp, "ambiguous socket timeout during token exchange");
        }
        if (exchangeResult.status() != OneIdTokenExchangeClient.ExchangeStatus.SUCCESS) {
            if (exchangeResult.cleanupAccessToken() != null || exchangeResult.cleanupRefreshToken() != null) {
                runInNewTransaction(() -> {
                    tokenCleanupService.quarantineRejectedRawTokens(
                            deploymentId,
                            attempt.getIntendedSecurityNo(),
                            config.getProfileGeneration(),
                            profile,
                            exchangeResult.cleanupAccessToken(),
                            exchangeResult.cleanupRefreshToken(),
                            now.plus(Duration.ofMinutes(15)));
                    return null;
                });
            }
            persistAttemptStatus(attempt, STATUS_FAILED, null, null);
            String code = exchangeResult.mappedErrorCode() != null
                    ? exchangeResult.mappedErrorCode() : "TOKEN_EXCHANGE_FAILED";
            return auditedFailureOutcome(request, deploymentId, attempt.getIntendedSecurityNo(), code,
                    remoteIp, exchangeResult.diagnosticReason());
        }

        // Validate ID token + Access token (JWE, RS256, JWKS, DC_GR_10 jti replay, Gateway aud).
        OneIdVerifiedTokens verifiedTokens;
        try {
            verifiedTokens = tokenValidator.validateTokenPair(
                    profile,
                    config.getProfileGeneration(),
                    exchangeResult,
                    expectedNonce,
                    params.get("code"),
                    gatewayAudience(gatewayToken),
                    decryptionKeys,
                    oidcMtls);
        } catch (OneIdTokenValidationException validationError) {
            quarantineExchangeTokensSafely(deploymentId, attempt.getIntendedSecurityNo(),
                    config.getProfileGeneration(), profile, exchangeResult, now);
            persistAttemptStatus(attempt, STATUS_FAILED, null, null);
            return auditedFailureOutcome(request, deploymentId, attempt.getIntendedSecurityNo(),
                    validationError.getReason().name(), remoteIp, validationError.getMessage());
        } catch (RuntimeException postRedemptionFailure) {
            quarantineExchangeTokensSafely(deploymentId, attempt.getIntendedSecurityNo(),
                    config.getProfileGeneration(), profile, exchangeResult, now);
            persistAttemptStatus(attempt, STATUS_EXCHANGE_UNKNOWN, null, null);
            return auditedFailureOutcome(request, deploymentId, attempt.getIntendedSecurityNo(),
                    "UNKNOWN_REMOTE_OUTCOME", remoteIp, "unexpected post-redemption failure");
        }

        // Dispatch by flow type (durably marking EXCHANGE_UNKNOWN if completion fails post-redemption).
        try {
            if (FLOW_LINK.equals(attempt.getFlowType())) {
                // Quarantine linking tokens immediately for revocation (linking never holds an active gateway token).
                runInNewTransaction(() -> {
                    tokenCleanupService.quarantineTokens(
                            deploymentId,
                            null,
                            attempt.getIntendedSecurityNo(),
                            config.getProfileGeneration(),
                            profile,
                            verifiedTokens,
                            false,
                            now.plus(Duration.ofMinutes(10)));

                    attempt.setStatus(STATUS_PENDING_LINK_CONFIRM);
                    attempt.setExpiresAt(now.plusSeconds(ATTEMPT_TTL_SECONDS));
                    attempt.setEncryptedStagedPayload(
                            sealStagedLinkIdentity(deploymentId, attempt.getStateSha256(), verifiedTokens));
                    authAttemptDao.merge(attempt);
                    return null;
                });

                if (request.getSession(false) != null) {
                    request.getSession(false).setAttribute(SESSION_STAGED_LINK_ATTEMPT_ID, attempt.getId());
                }
                return new CallbackOutcome(
                        true, OneIdReturnDestination.ONEID_LINK_CONFIRM.resolvePath(request.getContextPath()), null, null);
            }

            if (FLOW_DIRECT_LOGIN.equals(attempt.getFlowType())) {
                persistAttemptStatus(attempt, STATUS_COMPLETED, null, null);
                OneIdDirectLoginService.DirectLoginOutcome directOutcome =
                        directLoginService.stageDirectLoginChallenge(request, config, profile, verifiedTokens, remoteIp);
                if (directOutcome.status() == OneIdDirectLoginService.OutcomeStatus.CHALLENGE_REQUIRED) {
                    return new CallbackOutcome(
                            true,
                            OneIdReturnDestination.ONEID_DIRECT_CHALLENGE.resolvePath(request.getContextPath()),
                            null,
                            directOutcome.supportRef());
                }
                return statusRedirectOutcome(request, directOutcome.reasonCode(), directOutcome.supportRef());
            }

            // For UAO_SWITCH, verify the broker-returned UAO claim matches the clinician's requested UAO.
            // With the gateway off that claim is the ID token's, as before. With it on, it is the
            // organisation the token pair names (the access token's claim first): the ID token's
            // claim is optional, and a switch must not fail because only the access token carries it.
            if (FLOW_UAO_SWITCH.equals(attempt.getFlowType())) {
                String requestedUao = attempt.getRequestedUaoUpi() != null
                        ? attempt.getRequestedUaoUpi().trim() : "";
                String claimedUao = config.isGatewayEnabled()
                        ? OneIdUaoService.tokenOrganisation(verifiedTokens).uaoUpi()
                        : verifiedTokens.brokerSelectedUaoUpi();
                String returnedUao = claimedUao != null ? claimedUao.trim() : "";
                // "Matches" allows for the two notations ONE ID uses for one organisation.
                if (requestedUao.isEmpty()
                        || returnedUao.isEmpty()
                        || OneIdUaoService.NOT_AUTHORIZED_PLACEHOLDER.equalsIgnoreCase(returnedUao)
                        || !OneIdUaoIdentifier.same(requestedUao, returnedUao)) {
                    runInNewTransaction(() -> {
                        tokenCleanupService.quarantineTokens(
                                deploymentId,
                                null,
                                attempt.getIntendedSecurityNo(),
                                config.getProfileGeneration(),
                                profile,
                                verifiedTokens,
                                false,
                                now.plus(Duration.ofMinutes(15)));
                        return null;
                    });
                    persistAttemptStatus(attempt, STATUS_FAILED, null, null);
                    return auditedFailureOutcome(request, deploymentId, attempt.getIntendedSecurityNo(),
                            "UAO_SWITCH_MISMATCH", remoteIp,
                            "broker UAO claim missing or did not match requested UAO switch");
                }
            }

            // STEP_UP or verified UAO_SWITCH
            persistAttemptStatus(attempt, STATUS_COMPLETED, null, null);
            OneIdStepUpService.StepUpCompletionOutcome stepUpOutcome = stepUpService.completeStepUp(
                    request, response, config, profile, verifiedTokens, gatewayToken, remoteIp);
            if (!stepUpOutcome.success()) {
                return statusRedirectOutcome(request, stepUpOutcome.reasonCode(), stepUpOutcome.supportRef());
            }
            OneIdReturnDestination requested = OneIdReturnDestination.parseOrDefault(
                    attempt.getReturnDestination(), OneIdReturnDestination.PROVIDER_ONEID_ACCOUNT);
            HttpSession stepUpSession = request.getSession(false);
            if (stepUpOutcome.pickerRequired()) {
                // The picker ends this flow. Keep the way back, for the grant it is about to
                // complete and for a short time only, so the user still lands where the
                // reconnect started.
                OneIdPickerReturn.keep(
                        stepUpSession, requested, pendingStepUpHandleSha(stepUpSession), clock.instant());
                return new CallbackOutcome(
                        true,
                        OneIdReturnDestination.ONEID_UAO_SELECT.resolvePath(request.getContextPath()),
                        null,
                        stepUpOutcome.supportRef());
            }
            // A destination kept for an earlier, abandoned picker must not outlive this grant.
            OneIdPickerReturn.discard(stepUpSession);
            if (config.isGatewayEnabled() && !gatewayToken) {
                // The sign-in settled the organisation without asking; now ask ONE ID for the
                // gateway's token, naming it. The user is already signed in there.
                return continueWithGatewayTokenRequest(
                        request, response, requested, stepUpOutcome.selectedUaoUpi(), remoteIp,
                        stepUpOutcome.supportRef());
            }
            return new CallbackOutcome(
                    true, requested.resolvePath(request.getContextPath()), null, stepUpOutcome.supportRef());
        } catch (RuntimeException postRedemptionError) {
            persistAttemptStatus(attempt, STATUS_EXCHANGE_UNKNOWN, null, null);
            return auditedFailureOutcome(request, deploymentId, attempt.getIntendedSecurityNo(),
                    "UNKNOWN_REMOTE_OUTCOME", remoteIp, "post-redemption completion failure");
        }
    }

    /**
     * Sends the user back to ONE ID for the gateway's token, naming the organisation CARLOS has
     * just settled. This is the second request of a connect that could not name its organisation
     * at the start: the first signed the user in, CARLOS then took the only organisation or asked,
     * and this one names the result. It ends at the destination the connect asked for.
     *
     * @param request           HttpServletRequest current request
     * @param response          HttpServletResponse servlet response
     * @param securityNo        Integer the signed-in user's {@code security_no}
     * @param providerNo        String the signed-in user's {@code provider_no}
     * @param returnDestination OneIdReturnDestination where the connect is to end
     * @param uaoUpi            String the organisation settled on the session's step-up grant
     * @param remoteIp          String client IP address
     * @return LaunchOutcome the redirect to ONE ID, or why the request was not sent
     */
    public LaunchOutcome launchGatewayTokenRequest(
            HttpServletRequest request,
            HttpServletResponse response,
            Integer securityNo,
            String providerNo,
            OneIdReturnDestination returnDestination,
            String uaoUpi,
            String remoteIp) {
        if (uaoUpi == null || uaoUpi.isBlank()) {
            return new LaunchOutcome(false, null, "NO_ACTIVE_UAO", null);
        }
        return runInNewTransaction(() -> startAuthorization(
                request, response, FLOW_UAO_SWITCH, securityNo, providerNo, returnDestination, uaoUpi, remoteIp));
    }

    private CallbackOutcome continueWithGatewayTokenRequest(
            HttpServletRequest request,
            HttpServletResponse response,
            OneIdReturnDestination returnDestination,
            String uaoUpi,
            String remoteIp,
            String supportRef) {
        // The user the step-up was just completed for is the session's, which is what the
        // completion verified; the request is made in that user's name.
        HttpSession session = request.getSession(false);
        Object sessionSecurity = session != null ? session.getAttribute(SessionConstants.LOGGED_IN_SECURITY) : null;
        Object sessionProvider = session != null ? session.getAttribute("user") : null;
        if (!(sessionSecurity instanceof Security security) || security.getSecurityNo() == null
                || !(sessionProvider instanceof String providerNo) || providerNo.isBlank()) {
            return statusRedirectOutcome(request, "SESSION_NOT_READY", null);
        }
        LaunchOutcome launch = launchGatewayTokenRequest(
                request, response, security.getSecurityNo(), providerNo, returnDestination, uaoUpi, remoteIp);
        if (!launch.launched()) {
            // The session keeps the grant that settled the organisation; a later connect names it.
            // The preceding step-up's success reference cannot identify a failed launch.
            return statusRedirectOutcome(request, launch.reasonCode(), launch.supportRef());
        }
        return new CallbackOutcome(true, launch.authorizeRedirectUrl(), null, supportRef);
    }

    /**
     * Returns the SHA-256 of the step-up grant handle the session holds, or {@code null}.
     * {@link OneIdStepUpService#completeStepUp} has just put the new grant's handle there.
     */
    private static String pendingStepUpHandleSha(HttpSession session) {
        if (session == null) {
            return null;
        }
        Object handle = session.getAttribute(OneIdStepUpService.SESSION_STEPUP_GRANT_HANDLE);
        if (!(handle instanceof String raw) || raw.isBlank()) {
            return null;
        }
        return OneIdTokenValidator.sha256Hex(OneIdExactBytes.toUtf8Bytes(raw));
    }

    private void persistAttemptStatus(
            OneIdAuthAttempt attempt, String status, String stagedPayload, Instant newExpiresAt) {
        runInNewTransaction(() -> {
            attempt.setStatus(status);
            attempt.setEncryptedStagedPayload(stagedPayload);
            if (newExpiresAt != null) {
                attempt.setExpiresAt(newExpiresAt);
            }
            authAttemptDao.merge(attempt);
            return null;
        });
    }

    private <T> T runInNewTransaction(Supplier<T> work) {
        if (transactionManager == null) {
            return work.get();
        }
        TransactionTemplate template = new TransactionTemplate(transactionManager);
        template.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        return template.execute(status -> work.get());
    }

    /**
     * Parses a {@code QUERY} callback query string strictly: <= 16 KiB, valid UTF-8, rejecting
     * duplicate known keys while ignoring unknown extension parameters as inert data.
     */
    static Map<String, String> parseAndValidateQueryCallback(HttpServletRequest request) {
        String rawQuery = request.getQueryString();
        if (rawQuery == null || rawQuery.isEmpty()) {
            throw new IllegalArgumentException("Empty query string");
        }
        return parseStrictFormEncoded(rawQuery.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * Parses a {@code FORM_POST} callback strictly: validates {@code Origin},
     * {@code Sec-Fetch-Mode: navigate}, {@code Sec-Fetch-Dest: document},
     * {@code application/x-www-form-urlencoded}, <= 16 KiB cap, valid UTF-8, and rejects duplicate
     * known keys across BOTH query string and POST body.
     */
    static Map<String, String> parseAndValidateFormPostCallback(
            HttpServletRequest request, OneIdRegistrationProfile profile) {
        String origin = request.getHeader("Origin");
        String expectedOrigin = extractOrigin(profile.getIssuer());
        if (origin == null || !origin.equals(expectedOrigin)) {
            throw new IllegalArgumentException("form_post Origin mismatch");
        }
        String fetchMode = request.getHeader("Sec-Fetch-Mode");
        String fetchDest = request.getHeader("Sec-Fetch-Dest");
        if (fetchMode != null && !"navigate".equalsIgnoreCase(fetchMode.trim())) {
            throw new IllegalArgumentException("form_post invalid Sec-Fetch-Mode");
        }
        if (fetchDest != null && !"document".equalsIgnoreCase(fetchDest.trim())) {
            throw new IllegalArgumentException("form_post invalid Sec-Fetch-Dest");
        }
        String contentType = request.getContentType();
        if (contentType == null
                || !contentType.toLowerCase(java.util.Locale.ROOT).startsWith("application/x-www-form-urlencoded")) {
            throw new IllegalArgumentException("form_post requires application/x-www-form-urlencoded");
        }
        long contentLength = request.getContentLengthLong();
        if (contentLength > MAX_CALLBACK_BYTES) {
            throw new IllegalArgumentException("form_post body exceeds 16 KiB cap");
        }

        byte[] bodyBytes;
        Object preCaptured = request.getAttribute(ATTR_CAPTURED_FORM_POST_BODY);
        if (preCaptured instanceof byte[] capturedBytes) {
            if (capturedBytes.length > MAX_CALLBACK_BYTES) {
                throw new IllegalArgumentException("form_post body exceeds 16 KiB cap");
            }
            bodyBytes = capturedBytes;
        } else {
            try {
                bodyBytes = readCappedBytes(request, MAX_CALLBACK_BYTES);
            } catch (IOException e) {
                throw new IllegalArgumentException("Unable to read form_post body", e);
            }
        }
        Map<String, String> bodyParams = parseStrictFormEncoded(bodyBytes);

        // Also inspect query string if present to reject duplicate known keys split across query & body.
        String rawQuery = request.getQueryString();
        if (rawQuery != null && !rawQuery.isEmpty()) {
            Map<String, String> queryParams = parseStrictFormEncoded(rawQuery.getBytes(StandardCharsets.UTF_8));
            for (String key : KNOWN_CALLBACK_KEYS) {
                if (queryParams.containsKey(key) && bodyParams.containsKey(key)) {
                    throw new IllegalArgumentException("Duplicate known callback parameter across query and body: " + key);
                }
            }
        }
        return bodyParams;
    }

    /**
     * Parses a URL-encoded query/body byte array strictly with UTF-8 validation, 16 KiB size cap,
     * and single-occurrence enforcement for all known OIDC callback keys.
     *
     * @param rawBytes byte[] raw encoded bytes
     * @return Map&lt;String, String&gt; parsed single-valued known parameters
     */
    public static Map<String, String> parseStrictFormEncoded(byte[] rawBytes) {
        if (rawBytes == null || rawBytes.length == 0 || rawBytes.length > MAX_CALLBACK_BYTES) {
            throw new IllegalArgumentException("Callback payload size out of bounds");
        }
        String decodedUtf8;
        try {
            decodedUtf8 = StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(rawBytes))
                    .toString();
        } catch (CharacterCodingException badUtf8) {
            throw new IllegalArgumentException("Callback payload contains invalid UTF-8", badUtf8);
        }

        Map<String, String> result = new LinkedHashMap<>();
        String[] pairs = decodedUtf8.split("&", -1);
        for (String pair : pairs) {
            if (pair.isEmpty()) {
                continue;
            }
            int eq = pair.indexOf('=');
            String rawKey = eq >= 0 ? pair.substring(0, eq) : pair;
            String rawVal = eq >= 0 ? pair.substring(eq + 1) : "";
            String key = URLDecoder.decode(rawKey, StandardCharsets.UTF_8);
            String val = URLDecoder.decode(rawVal, StandardCharsets.UTF_8);
            if (KNOWN_CALLBACK_KEYS.contains(key)) {
                if (result.containsKey(key)) {
                    throw new IllegalArgumentException("Duplicate known callback parameter: " + key);
                }
                result.put(key, val);
            }
            // Unknown extension parameters are intentionally ignored as inert data.
        }
        return result;
    }

    /**
     * Computes the RFC 7636 PKCE {@code S256} code challenge from {@code codeVerifier}.
     *
     * @param codeVerifier String high-entropy base64url PKCE verifier
     * @return String base64url (no padding) SHA-256 challenge
     */
    public static String computeS256CodeChallenge(String codeVerifier) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(codeVerifier.getBytes(StandardCharsets.US_ASCII));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(digest);
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("SHA-256 unavailable", impossible);
        }
    }

    private static String buildAuthorizeRedirectUrl(
            OneIdRegistrationProfile profile,
            String requestedScopes,
            String requestedResourceProfiles,
            String state,
            String nonce,
            String codeChallenge,
            String requestedUaoUpi) {
        StringBuilder sb = new StringBuilder(profile.getAuthorizeUrl());
        sb.append(profile.getAuthorizeUrl().contains("?") ? '&' : '?');
        appendQueryParam(sb, "response_type", "code", true);
        appendQueryParam(sb, "client_id", profile.getClientId(), false);
        appendQueryParam(sb, "redirect_uri", profile.getCallbackUri(), false);
        appendQueryParam(sb, "scope", requestedScopes, false);
        appendQueryParam(sb, "state", state, false);
        appendQueryParam(sb, "nonce", nonce, false);
        appendQueryParam(sb, "code_challenge", codeChallenge, false);
        appendQueryParam(sb, "code_challenge_method", "S256", false);
        if (profile.getResponseMode() == OneIdResponseMode.FORM_POST) {
            appendQueryParam(sb, "response_mode", "form_post", false);
        }
        if (requestedUaoUpi != null && !requestedUaoUpi.isBlank()) {
            appendQueryParam(sb, "uao", requestedUaoUpi, false);
        }
        if (requestedResourceProfiles != null && !requestedResourceProfiles.isBlank()) {
            appendQueryParam(sb, "_profile", requestedResourceProfiles, false);
        }
        return sb.toString();
    }

    private static void appendQueryParam(StringBuilder sb, String key, String value, boolean first) {
        if (!first) {
            sb.append('&');
        }
        sb.append(URLEncoder.encode(key, StandardCharsets.UTF_8));
        sb.append('=');
        sb.append(URLEncoder.encode(value != null ? value : "", StandardCharsets.UTF_8));
    }

    private RSAPrivateKey loadSigningPrivateKey(
            OneIdRegistrationProfile profile, OneIdProfileRuntimeLoader.ProfileSecrets secrets) {
        char[] ksPass = toChars(secrets.signingKeystorePassword());
        char[] keyPass = secrets.signingKeyPassword() != null ? toChars(secrets.signingKeyPassword()) : ksPass;
        return keystoreAccess.loadValidatedRsaKey(
                profile.getSigningKeystorePath(), ksPass, keyPass, profile.getActiveSigningKeyAlias())
                .privateKey();
    }

    private SSLContext loadOptionalOidcMtls(
            OneIdRegistrationProfile profile, OneIdProfileRuntimeLoader.ProfileSecrets secrets) {
        if (!profile.isOidcMtlsEnabled()) {
            return null;
        }
        return keystoreAccess.buildMtlsSslContext(
                profile.getOidcMtlsKeystorePath(),
                toChars(secrets.oidcMtlsKeystorePassword()),
                profile.getOidcMtlsKeyAlias(),
                null);
    }

    private Map<String, RSAPrivateKey> loadOptionalDecryptionKeys(
            OneIdRegistrationProfile profile, OneIdProfileRuntimeLoader.ProfileSecrets secrets) {
        if (profile.getJweMode() != OneIdJweMode.REQUIRED) {
            return Map.of();
        }
        char[] ksPass = toChars(secrets.decryptionKeystorePassword());
        char[] keyPass = secrets.decryptionKeyPassword() != null ? toChars(secrets.decryptionKeyPassword()) : ksPass;
        return keystoreAccess.loadDecryptionKeys(profile, ksPass, keyPass);
    }

    private String sealCallbackPayload(String deploymentId, String stateSha, Map<String, String> params) {
        try {
            String json = MAPPER.writeValueAsString(params);
            return cipher.seal(
                    attemptContext(deploymentId, stateSha, "encrypted_staged_payload", "staged_form_post"),
                    json);
        } catch (Exception e) {
            throw new IllegalStateException("Unable to encrypt form_post continuation payload", e);
        }
    }

    private Map<String, String> openCallbackPayload(String deploymentId, String stateSha, String ciphertext) {
        String json = cipher.open(
                attemptContext(deploymentId, stateSha, "encrypted_staged_payload", "staged_form_post"),
                ciphertext);
        JsonNode root = OneIdStrictJsonReader.parseStrictObject(json);
        Map<String, String> map = new LinkedHashMap<>();
        root.fields().forEachRemaining(entry -> {
            if (entry.getValue().isTextual()) {
                map.put(entry.getKey(), entry.getValue().asText());
            }
        });
        return map;
    }

    private String sealStagedLinkIdentity(String deploymentId, String stateSha, OneIdVerifiedTokens tokens) {
        ObjectNode node = MAPPER.createObjectNode();
        node.put("issuerB64", Base64.getEncoder().encodeToString(tokens.issuerExact()));
        node.put("subjectB64", Base64.getEncoder().encodeToString(tokens.subjectExact()));
        node.put("subjectFingerprint", tokens.subjectFingerprint());
        if (tokens.upstreamIdp() != null) {
            node.put("upstreamIdp", tokens.upstreamIdp());
        }
        if (tokens.acrValue() != null) {
            node.put("acr", tokens.acrValue());
        }
        var amrArr = node.putArray("amr");
        for (String a : tokens.amrValues()) {
            amrArr.add(a);
        }
        node.put("brokerIat", tokens.brokerIat().getEpochSecond());
        if (tokens.brokerAuthTime() != null) {
            node.put("brokerAuthTime", tokens.brokerAuthTime().getEpochSecond());
        }
        return cipher.seal(
                attemptContext(deploymentId, stateSha, "encrypted_staged_payload", "staged_link"),
                node.toString());
    }

    /**
     * Ends a callback whose keys cannot be loaded. The user gets the audit reference.
     * The settings page's Validate shows the administrator the same cause.
     */
    private CallbackOutcome keyFailure(
            HttpServletRequest request,
            String deploymentId,
            OneIdAuthAttempt attempt,
            String remoteIp,
            String reasonCode,
            String detail,
            RuntimeException failure) {
        // The exception's text can hold the path and the alias, so only its kind is logged.
        logger.error("ONE ID callback ended, {}: {}", detail, kindOf(failure));
        persistAttemptStatus(attempt, STATUS_FAILED, null, null);
        return auditedFailureOutcome(request, deploymentId, attempt.getIntendedSecurityNo(), reasonCode, remoteIp, detail);
    }

    private static String kindOf(RuntimeException failure) {
        String kind = failure.getClass().getSimpleName();
        if (failure instanceof OneIdEnvelopeException envelope) {
            return kind + " " + envelope.getReason();
        }
        return failure.getCause() == null ? kind : kind + " / " + failure.getCause().getClass().getSimpleName();
    }

    private CallbackOutcome failureOutcome(
            HttpServletRequest request,
            String deploymentId,
            Integer securityNo,
            String reasonCode,
            String remoteIp,
            String detail) {
        // Before the claim, repeated anonymous rejections and throttled requests can share an audit row.
        boolean coalesce = securityNo == null || "RATE_LIMITED".equals(reasonCode);
        if (deploymentId == null || (coalesce && !rateLimiter.tryAcquireAuditLogSlot(
                "cb_reject", OneIdRateLimiter.hashRateLimitIp(remoteIp) + ":"
                        + (reasonCode != null ? reasonCode : "UNKNOWN")))) {
            return statusRedirectOutcome(request, reasonCode, null);
        }
        return auditedFailureOutcome(request, deploymentId, securityNo, reasonCode, remoteIp, detail);
    }

    // Each claimed attempt needs its own audit and reference. Direct sign-ins have no intended
    // security number, and several clinicians can share the same clinic address.
    private CallbackOutcome auditedFailureOutcome(
            HttpServletRequest request,
            String deploymentId,
            Integer securityNo,
            String reasonCode,
            String remoteIp,
            String detail) {
        String ref = auditService.record(deploymentId, "ONEID_CALLBACK_REJECTED", "DENIED",
                reasonCode, securityNo, securityNo, null, remoteIp, null, detail);
        return statusRedirectOutcome(request, reasonCode, ref);
    }

    private static CallbackOutcome statusRedirectOutcome(
            HttpServletRequest request, String reasonCode, String supportRef) {
        String base = OneIdReturnDestination.ONEID_STATUS.resolvePath(request.getContextPath());
        StringBuilder sb = new StringBuilder(base).append("?reason=")
                .append(URLEncoder.encode(reasonCode != null ? reasonCode : "ONEID_ERROR", StandardCharsets.UTF_8));
        if (supportRef != null && !supportRef.isBlank()) {
            sb.append("&ref=").append(URLEncoder.encode(supportRef, StandardCharsets.UTF_8));
        }
        return new CallbackOutcome(false, sb.toString(), reasonCode, supportRef);
    }

    private static OneIdCryptoContext attemptContext(
            String deploymentId, String stateSha, String column, String purpose) {
        return new OneIdCryptoContext(deploymentId, "oneid_auth_attempt", column, stateSha, purpose);
    }

    private static byte[] readCappedBytes(HttpServletRequest request, int cap) throws IOException {
        try (var in = request.getInputStream()) {
            byte[] buf = in.readNBytes(cap + 1);
            if (buf.length > cap) {
                throw new IllegalArgumentException("Callback body exceeds 16 KiB limit");
            }
            return buf;
        }
    }

    private static String extractOrigin(String url) {
        URI uri = URI.create(url);
        int port = uri.getPort();
        if (port > 0 && !(port == 443 && "https".equalsIgnoreCase(uri.getScheme()))) {
            return uri.getScheme().toLowerCase(java.util.Locale.ROOT) + "://" + uri.getHost() + ":" + port;
        }
        return uri.getScheme().toLowerCase(java.util.Locale.ROOT) + "://" + uri.getHost();
    }

    private static String prefixContext(String contextPath, String path) {
        String prefix = (contextPath == null || "/".equals(contextPath)) ? "" : contextPath;
        return prefix + path;
    }

    private static char[] toChars(String s) {
        return s != null ? s.toCharArray() : new char[0];
    }

    private static String mintBase64Url32() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private void quarantineExchangeTokensSafely(
            String deploymentId,
            Integer securityNo,
            long profileGeneration,
            OneIdRegistrationProfile profile,
            OneIdTokenExchangeClient.TokenExchangeResult exchangeResult,
            Instant now) {
        String accessToken = exchangeResult.rawAccessToken() != null
                ? exchangeResult.rawAccessToken() : exchangeResult.cleanupAccessToken();
        String refreshToken = exchangeResult.rawRefreshToken() != null
                ? exchangeResult.rawRefreshToken() : exchangeResult.cleanupRefreshToken();
        if (accessToken == null && refreshToken == null) {
            return;
        }
        try {
            runInNewTransaction(() -> {
                tokenCleanupService.quarantineRejectedRawTokens(
                        deploymentId,
                        securityNo,
                        profileGeneration,
                        profile,
                        accessToken,
                        refreshToken,
                        now.plus(Duration.ofMinutes(15)));
                return null;
            });
        } catch (RuntimeException quarantineFailure) {
            logger.warn("Unable to quarantine rejected ONE ID raw tokens for revocation: {}",
                    quarantineFailure.getClass().getSimpleName());
        }
    }

    private static String mintHex32() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return LOWER_HEX.formatHex(bytes);
    }
}
