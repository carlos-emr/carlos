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

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import io.github.carlos_emr.carlos.integration.smart.config.SmartFeatureAvailability;
import io.github.carlos_emr.carlos.integration.smart.config.SmartPrivileges;
import io.github.carlos_emr.carlos.integration.smart.config.SmartProtocolException;
import io.github.carlos_emr.carlos.integration.smart.crypto.SmartIdTokenIssuer;
import io.github.carlos_emr.carlos.integration.smart.crypto.SmartJwtAssertionVerifier;
import io.github.carlos_emr.carlos.integration.smart.crypto.SmartSecretHasher;
import io.github.carlos_emr.carlos.integration.smart.dao.SmartAuthorizationDao;
import io.github.carlos_emr.carlos.integration.smart.dao.SmartClientDao;
import io.github.carlos_emr.carlos.integration.smart.dao.SmartLaunchContextDao;
import io.github.carlos_emr.carlos.integration.smart.dao.SmartPlatformConfigDao;
import io.github.carlos_emr.carlos.integration.smart.model.SmartAuthorization;
import io.github.carlos_emr.carlos.integration.smart.model.SmartClient;
import io.github.carlos_emr.carlos.integration.smart.model.SmartLaunchContext;
import io.github.carlos_emr.carlos.integration.smart.model.SmartPlatformConfig;
import io.github.carlos_emr.carlos.integration.smart.protocol.SmartOriginValidator;
import io.github.carlos_emr.carlos.integration.smart.protocol.SmartPkceValidator;
import io.github.carlos_emr.carlos.integration.smart.protocol.SmartScopeParser;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.security.AccountLivenessResolver;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.io.IOException;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionOperations;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Core SMART-on-FHIR v2.0 OAuth2/OIDC Authorization Server orchestration service.
 *
 * <p>Implements EHR-launch-only authorization staging, clinician consent approval with #3903
 * chart-privilege verification, single-use authorization code issuance (TTL &lt;= 60s),
 * {@code private_key_jwt} and {@code client_secret_basic} client authentication, PKCE {@code S256},
 * authorization-code replay revocation, refresh-token rotation with family reuse revocation,
 * Direct ONE ID live grant enforcement + {@code offline_access} prohibition + TTL capping, OIDC
 * {@code id_token} issuance, and bearer access-token validation.</p>
 *
 * @since 2026-12-21
 */
@edu.umd.cs.findbugs.annotations.SuppressFBWarnings(
        value = "IMPROPER_UNICODE",
        justification = "ASCII HTTP Basic Authorization scheme comparison using Locale.ROOT")
public class SmartAuthorizationService {

    /** Maximum lifetime of a single-use authorization code (60 seconds). */
    public static final Duration AUTH_CODE_TTL = Duration.ofSeconds(60);

    /** Longest lifetime of an access token and of the identity token issued with it, whatever is configured. */
    static final long MAX_ACCESS_TOKEN_SECONDS = 3600;

    /** Maximum lifetime of a staged browser consent handle (5 minutes). */
    public static final Duration CONSENT_STAGE_TTL = Duration.ofMinutes(5);

    /** Longest state of an authorization request that is accepted and sent back. */
    public static final int MAX_STATE_LENGTH = 512;

    /** Keeps an authorization code that carries the nonce within the length the token endpoint accepts. */
    private static final int MAX_NONCE_LENGTH = 512;

    /** Leaves room for the longest list of scopes that a refresh may put into its access token. */
    private static final int MAX_ACCESS_TOKEN_LENGTH = 2048;

    private static final String ERR_INVALID_REQUEST = "invalid_request";
    private static final String ERR_INVALID_GRANT = "invalid_grant";
    private static final String ERR_INVALID_CLIENT = "invalid_client";
    private static final String ERR_INVALID_TOKEN = "invalid_token";
    private static final String ERR_ACCESS_DENIED = "access_denied";
    private static final String ERR_NOT_FOUND = "not_found";
    private static final String OUTCOME_DENIED = "DENIED";
    private static final String OUTCOME_SUCCESS = "SUCCESS";
    private static final String OP_AUTHORIZE_STAGE = "SMART_AUTHORIZE_STAGE";
    private static final String OP_CONSENT_DECISION = "SMART_CONSENT_DECISION";
    private static final String OP_TOKEN_EXCHANGE = "SMART_TOKEN_EXCHANGE";
    private static final String OP_BEARER_AUTH = "SMART_BEARER_AUTH";
    private static final String SCOPE_OFFLINE_ACCESS = "offline_access";
    private static final String REASON_ONEID_GRANT_MISSING = "ONEID_GRANT_MISSING";
    private static final String REASON_ACCOUNT_NOT_LIVE = "ACCOUNT_NOT_LIVE";
    private static final String REASON_CLIENT_CHANGED = "CLIENT_CHANGED";

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final TypeReference<List<String>> STRING_LIST_TYPE = new TypeReference<>() {
    };

    /** Staged pending consent handle metadata held server-side between /authorize and /smart/consent. */
    public record PendingConsent(
            String handle,
            String clientId,
            String clientDisplayName,
            String redirectUri,
            String grantedScopes,
            List<String> scopeList,
            String state,
            String nonce,
            String codeChallenge,
            Long launchContextId,
            String providerNo,
            Integer securityNo,
            Integer demographicNo,
            String encounterId,
            String serviceRequestId,
            Long oneIdBrowserGrantId,
            String authMethod,
            String fhirIssuer,
            Instant createdAt,
            Instant expiresAt) {
        @Override
        public String toString() {
            return "PendingConsent[clientId=" + clientId + ", authMethod=" + authMethod + "]";
        }
    }

    /** Result of a clinician approve/deny decision at {@code POST /smart/consent}. */
    public record ConsentOutcome(String redirectUri, String state, String authorizationCode, String errorCode) {
        @Override
        public String toString() {
            return "ConsentOutcome[approved=" + (authorizationCode != null) + ", errorCode=" + errorCode + "]";
        }
    }

    /** Token endpoint request inputs. */
    public record TokenRequest(
            String grantType,
            String code,
            String redirectUri,
            String codeVerifier,
            String refreshToken,
            String clientIdParam,
            String clientAssertionType,
            String clientAssertion,
            String authorizationHeader,
            String scope) {

        /** Backward-compatible constructor omitting the optional RFC 6749 §6 {@code scope} parameter. */
        public TokenRequest(
                String grantType,
                String code,
                String redirectUri,
                String codeVerifier,
                String refreshToken,
                String clientIdParam,
                String clientAssertionType,
                String clientAssertion,
                String authorizationHeader) {
            this(grantType, code, redirectUri, codeVerifier, refreshToken,
                    clientIdParam, clientAssertionType, clientAssertion, authorizationHeader, null);
        }

        @Override
        public String toString() {
            return "TokenRequest[grantType=" + grantType + "]";
        }
    }

    /** Verified bearer principal attached to authenticated {@code /fhir/r4/**} requests. */
    public record SmartPrincipal(
            String grantId,
            String clientId,
            String providerNo,
            Integer securityNo,
            Integer demographicNo,
            String encounterId,
            String serviceRequestId,
            String grantedScopes,
            Long oneIdBrowserGrantId,
            String authMethod) {
        @Override
        public String toString() {
            return "SmartPrincipal[grantId=" + grantId + ", clientId=" + clientId + "]";
        }
    }

    private final SmartFeatureAvailability availability;
    private final SmartPlatformConfigDao configDao;
    private final SmartClientDao clientDao;
    private final SmartLaunchContextDao launchContextDao;
    private final SmartAuthorizationDao authorizationDao;
    private final SmartReplayProtectionService replayProtectionService;
    private final SmartJwtAssertionVerifier jwtAssertionVerifier;
    private final SmartIdTokenIssuer idTokenIssuer;
    private final SmartDirectOneIdVerifier directOneIdVerifier;
    private final SmartOriginValidator originValidator;
    private final SecurityInfoManager securityInfoManager;
    private final SmartAuditService auditService;
    private final Clock clock;
    private final Cache<String, PendingConsent> pendingConsents;
    private AccountLivenessResolver accountLivenessResolver;
    private TransactionOperations grantTransaction = TransactionOperations.withoutTransaction();

    /**
     * Constructs the SMART-on-FHIR v2.0 authorization server service with an inline fallback
     * replay-protection wrapper (convenience constructor for unit tests).
     */
    public SmartAuthorizationService(
            SmartFeatureAvailability availability,
            SmartPlatformConfigDao configDao,
            SmartClientDao clientDao,
            SmartLaunchContextDao launchContextDao,
            SmartAuthorizationDao authorizationDao,
            SmartJwtAssertionVerifier jwtAssertionVerifier,
            SmartIdTokenIssuer idTokenIssuer,
            SmartDirectOneIdVerifier directOneIdVerifier,
            SmartOriginValidator originValidator,
            SecurityInfoManager securityInfoManager,
            SmartAuditService auditService,
            Clock clock) {
        this(
                availability,
                configDao,
                clientDao,
                launchContextDao,
                authorizationDao,
                new SmartReplayProtectionService(Objects.requireNonNull(authorizationDao, "authorizationDao"), null),
                jwtAssertionVerifier,
                idTokenIssuer,
                directOneIdVerifier,
                originValidator,
                securityInfoManager,
                auditService,
                clock);
    }

    /**
     * Constructs the SMART-on-FHIR v2.0 authorization server service with a Spring-managed
     * {@link SmartReplayProtectionService} ({@code REQUIRES_NEW}).
     */
    public SmartAuthorizationService(
            SmartFeatureAvailability availability,
            SmartPlatformConfigDao configDao,
            SmartClientDao clientDao,
            SmartLaunchContextDao launchContextDao,
            SmartAuthorizationDao authorizationDao,
            SmartReplayProtectionService replayProtectionService,
            SmartJwtAssertionVerifier jwtAssertionVerifier,
            SmartIdTokenIssuer idTokenIssuer,
            SmartDirectOneIdVerifier directOneIdVerifier,
            SmartOriginValidator originValidator,
            SecurityInfoManager securityInfoManager,
            SmartAuditService auditService,
            Clock clock) {
        this.availability = Objects.requireNonNull(availability, "availability");
        this.configDao = Objects.requireNonNull(configDao, "configDao");
        this.clientDao = Objects.requireNonNull(clientDao, "clientDao");
        this.launchContextDao = Objects.requireNonNull(launchContextDao, "launchContextDao");
        this.authorizationDao = Objects.requireNonNull(authorizationDao, "authorizationDao");
        this.replayProtectionService = Objects.requireNonNull(replayProtectionService, "replayProtectionService");
        this.jwtAssertionVerifier = Objects.requireNonNull(jwtAssertionVerifier, "jwtAssertionVerifier");
        this.idTokenIssuer = Objects.requireNonNull(idTokenIssuer, "idTokenIssuer");
        this.directOneIdVerifier = Objects.requireNonNull(directOneIdVerifier, "directOneIdVerifier");
        this.originValidator = originValidator != null ? originValidator : new SmartOriginValidator();
        this.securityInfoManager = Objects.requireNonNull(securityInfoManager, "securityInfoManager");
        this.auditService = auditService;
        this.clock = clock != null ? clock : Clock.systemUTC();
        this.pendingConsents = Caffeine.newBuilder()
                .maximumSize(2_000)
                .expireAfterWrite(CONSENT_STAGE_TTL)
                .build();
    }

    /**
     * Injects the {@link AccountLivenessResolver} used to verify that native-MFA clinician logins
     * remain live on bearer, authorization-code, and refresh-token requests.
     *
     * @param accountLivenessResolver AccountLivenessResolver Spring bean
     */
    public void setAccountLivenessResolver(AccountLivenessResolver accountLivenessResolver) {
        this.accountLivenessResolver = accountLivenessResolver;
    }

    /**
     * Injects the transaction manager for the part of the token exchange that reads and writes the grant.
     *
     * @param transactionManager PlatformTransactionManager Spring bean
     */
    public void setTransactionManager(PlatformTransactionManager transactionManager) {
        TransactionTemplate template = new TransactionTemplate(transactionManager);
        template.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        this.grantTransaction = template;
    }

    /**
     * Reports whether Ontario SMART-on-FHIR is enabled (zero SQL outside Ontario).
     *
     * @return Optional&lt;SmartPlatformConfig&gt; enabled configuration row or empty when disabled
     */
    @Transactional(readOnly = true)
    public Optional<SmartPlatformConfig> loadEnabledSmartConfig() {
        return loadEnabledSmartConfigInternal();
    }

    private Optional<SmartPlatformConfig> loadEnabledSmartConfigInternal() {
        if (!availability.isOntarioBillingRegion()) {
            return Optional.empty();
        }
        return configDao.findSingleton()
                .filter(c -> c.isEnabled() && c.isSmartEnabled());
    }

    /**
     * Resolves the canonical FHIR R4 base URL ({@code <baseUrl>/fhir/r4}) from the configuration. There is
     * no fallback to the address of the request: whoever sends the request chooses that one, and the
     * audience of a client assertion is compared with this URL.
     *
     * @param config SmartPlatformConfig active platform config
     * @return String canonical FHIR R4 base URL without trailing slash
     * @throws SmartProtocolException 503 while no base URL is configured
     */
    public String resolveFhirBaseUrl(SmartPlatformConfig config) {
        String configured = config != null ? config.getFhirBaseUrl() : null;
        if (configured == null || configured.isBlank()) {
            throw new SmartProtocolException(503, "temporarily_unavailable", "FHIR base URL not configured");
        }
        String base = configured.trim();
        return base.endsWith("/") ? base.substring(0, base.length() - 1) : base;
    }

    /**
     * Returns configured allowed CORS origins from registered enabled clients and platform config.
     *
     * @return Set&lt;String&gt; canonical HTTPS origins
     */
    @Transactional(readOnly = true)
    public Set<String> resolveRegisteredCorsOrigins() {
        if (loadEnabledSmartConfigInternal().isEmpty()) {
            return Collections.emptySet();
        }
        Set<String> origins = clientDao.findAllOrdered().stream()
                .filter(SmartClient::isEnabled)
                .flatMap(c -> parseRedirectUris(c.getRedirectUrisJson()).stream())
                .map(uriStr -> {
                    try {
                        return originValidator.canonicalOrigin(originValidator.validateHttpsUri(uriStr, "redirect_uri"));
                    } catch (SmartProtocolException ignored) {
                        return null;
                    }
                })
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        return Collections.unmodifiableSet(origins);
    }

    private record RegisteredCallback(SmartClient client, String redirectUri) {
    }

    /**
     * Checks that the application may connect and that the address is registered for it, returning the
     * DB-stored registered callback address so that every further answer to the authorization request
     * uses the stored value rather than raw request input.
     *
     * @param clientId    String client identifier of the request
     * @param redirectUri String redirect address of the request
     * @return String DB-stored registered callback address matching {@code redirectUri}
     * @throws SmartProtocolException 400 when either is missing or not registered
     */
    @Transactional(readOnly = true)
    public String requireRegisteredCallback(String clientId, String redirectUri) {
        requireEnabledSmartConfig();
        return clientOfCallback(clientId, redirectUri).redirectUri();
    }

    private RegisteredCallback clientOfCallback(String clientId, String redirectUri) {
        SmartClient client = clientDao.findByClientId(clientId)
                .filter(SmartClient::isEnabled)
                .orElseThrow(() -> new SmartProtocolException(400, "unauthorized_client", "Unknown or disabled SMART client"));
        String registeredRedirectUri = redirectUri == null ? null
                : parseRedirectUris(client.getRedirectUrisJson()).stream()
                        .filter(redirectUri::equals)
                        .findFirst()
                        .orElse(null);
        if (registeredRedirectUri == null) {
            throw new SmartProtocolException(400, ERR_INVALID_REQUEST, "redirect_uri does not match registered URI");
        }
        originValidator.validateHttpsUri(registeredRedirectUri, "redirect_uri");
        return new RegisteredCallback(client, registeredRedirectUri);
    }

    /** The same for a request without a {@code nonce}. */
    @Transactional(readOnly = true)
    public PendingConsent stageAuthorizeRequest(
            String clientId, String redirectUri, String responseType, String scope, String state, String aud,
            String launchToken, String codeChallenge, String codeChallengeMethod, String correlationId) {
        return stageAuthorizeRequest(clientId, redirectUri, responseType, scope, state, aud, launchToken,
                codeChallenge, codeChallengeMethod, null, correlationId);
    }

    /**
     * Validates an incoming {@code GET|POST /fhir/r4/smart/authorize} EHR-launch request and stages
     * an opaque consent handle for {@code /smart/consent}.
     *
     * @param nonce String optional value the application wants back in the identity token
     *              (OpenID Connect Core 3.1.2.1)
     */
    @Transactional(readOnly = true)
    public PendingConsent stageAuthorizeRequest(
            String clientId,
            String redirectUri,
            String responseType,
            String scope,
            String state,
            String aud,
            String launchToken,
            String codeChallenge,
            String codeChallengeMethod,
            String nonce,
            String correlationId) {
        SmartPlatformConfig config = requireEnabledSmartConfig();
        String expectedAud = resolveFhirBaseUrl(config);
        RegisteredCallback registered = clientOfCallback(clientId, redirectUri);
        SmartClient client = registered.client();

        if (!"code".equals(responseType)) {
            throw new SmartProtocolException(400, "unsupported_response_type", "Only response_type=code is supported");
        }
        if (state == null || state.isBlank() || state.length() > MAX_STATE_LENGTH) {
            throw new SmartProtocolException(400, ERR_INVALID_REQUEST, "Valid state parameter is required");
        }
        if (nonce != null && nonce.length() > MAX_NONCE_LENGTH) {
            throw new SmartProtocolException(400, ERR_INVALID_REQUEST, "nonce parameter is too long");
        }
        if (aud == null || !normalizeUrl(aud).equals(normalizeUrl(expectedAud))) {
            throw new SmartProtocolException(400, ERR_INVALID_REQUEST, "Invalid aud parameter");
        }
        SmartPkceValidator.validateChallenge(codeChallenge, codeChallengeMethod);

        List<SmartScopeParser.ParsedScope> validatedScopes =
                SmartScopeParser.validateAgainstAllowlist(scope, client.getAllowedScopes());
        String canonicalScope = SmartScopeParser.format(validatedScopes);
        List<String> scopeTokens = validatedScopes.stream().map(SmartScopeParser.ParsedScope::raw).toList();

        if (launchToken == null || launchToken.isBlank()) {
            throw new SmartProtocolException(400, ERR_INVALID_REQUEST, "EHR launch token is required");
        }
        if (!SmartScopeParser.containsScope(canonicalScope, "launch")) {
            throw new SmartProtocolException(400, "invalid_scope", "EHR launch requires the launch scope");
        }
        Instant now = clock.instant();
        SmartLaunchContext launchCtx = launchContextDao
                .findByLaunchTokenHash(SmartSecretHasher.sha256Hex(launchToken))
                .orElseThrow(() -> new SmartProtocolException(400, ERR_INVALID_REQUEST, "Invalid or expired launch handle"));
        if (launchCtx.getConsumedAt() != null || !now.isBefore(launchCtx.getExpiresAt())) {
            throw new SmartProtocolException(400, ERR_INVALID_REQUEST, "Launch handle expired or already used");
        }

        boolean isDirectOneId = launchCtx.getOneIdBrowserGrantId() != null
                || SmartLaunchContext.AUTH_METHOD_ONEID_DIRECT.equals(launchCtx.getAuthMethod());
        if (isDirectOneId && SmartScopeParser.containsScope(canonicalScope, SCOPE_OFFLINE_ACCESS)) {
            recordAudit(launchCtx.getProviderNo(), launchCtx.getDemographicNo(), OP_AUTHORIZE_STAGE,
                    clientId, OUTCOME_DENIED, correlationId, "OFFLINE_ACCESS_FORBIDDEN_ON_DIRECT_ONEID");
            throw new SmartProtocolException(
                    400, "invalid_scope", "offline_access is not permitted on Direct ONE ID sessions");
        }
        if (isDirectOneId) {
            if (launchCtx.getOneIdBrowserGrantId() == null) {
                recordAudit(launchCtx.getProviderNo(), launchCtx.getDemographicNo(), OP_AUTHORIZE_STAGE,
                        clientId, OUTCOME_DENIED, correlationId, REASON_ONEID_GRANT_MISSING);
                throw new SmartProtocolException(401, "login_required", "Direct ONE ID session grant is missing");
            }
            SmartDirectOneIdVerifier.VerificationResult check =
                    directOneIdVerifier.verify(launchCtx.getOneIdBrowserGrantId());
            if (!check.valid()) {
                recordAudit(launchCtx.getProviderNo(), launchCtx.getDemographicNo(), OP_AUTHORIZE_STAGE,
                        clientId, OUTCOME_DENIED, correlationId, check.refusalReason());
                throw new SmartProtocolException(401, "login_required", "Direct ONE ID session is no longer active");
            }
        } else if (!isNativeAccountLive(launchCtx.getSecurityNo(), launchCtx.getProviderNo())) {
            recordAudit(launchCtx.getProviderNo(), launchCtx.getDemographicNo(), OP_AUTHORIZE_STAGE,
                    clientId, OUTCOME_DENIED, correlationId, REASON_ACCOUNT_NOT_LIVE);
            throw new SmartProtocolException(401, "login_required", "Clinician account is no longer active");
        }

        if (asksForIdToken(canonicalScope)) {
            idTokenIssuer.requireSigningKey();
        }

        String handle = SmartSecretHasher.generateOpaqueToken();
        PendingConsent staged = new PendingConsent(
                handle,
                client.getClientId(),
                client.getDisplayName(),
                registered.redirectUri(),
                canonicalScope,
                scopeTokens,
                state,
                nonce,
                codeChallenge,
                launchCtx.getId(),
                launchCtx.getProviderNo(),
                launchCtx.getSecurityNo(),
                launchCtx.getDemographicNo(),
                launchCtx.getEncounterId(),
                launchCtx.getServiceRequestId(),
                launchCtx.getOneIdBrowserGrantId(),
                launchCtx.getAuthMethod(),
                expectedAud,
                now,
                now.plus(CONSENT_STAGE_TTL));
        pendingConsents.put(handle, staged);
        recordAudit(launchCtx.getProviderNo(), launchCtx.getDemographicNo(), OP_AUTHORIZE_STAGE,
                clientId, OUTCOME_SUCCESS, correlationId, null);
        return staged;
    }

    /**
     * Reads a live staged consent handle without consuming it (for rendering {@code GET /smart/consent}).
     *
     * @param handle String opaque session-bound consent handle
     * @return Optional&lt;PendingConsent&gt; staged consent request if unexpired
     */
    public Optional<PendingConsent> getPendingConsent(String handle) {
        if (handle == null || handle.isBlank()) {
            return Optional.empty();
        }
        PendingConsent staged = pendingConsents.getIfPresent(handle);
        if (staged == null || !clock.instant().isBefore(staged.expiresAt())) {
            pendingConsents.invalidate(handle);
            return Optional.empty();
        }
        return Optional.of(staged);
    }

    /**
     * Abandons a staged consent request (e.g., when CDS maintenance starts before consent completes).
     *
     * @param handle String opaque consent handle
     * @return Optional&lt;PendingConsent&gt; abandoned consent metadata for callback redirection
     */
    public Optional<PendingConsent> abandonPendingConsent(String handle) {
        if (handle == null || handle.isBlank()) {
            return Optional.empty();
        }
        PendingConsent staged = pendingConsents.asMap().remove(handle);
        return Optional.ofNullable(staged);
    }

    /**
     * Ends a staged consent request that CARLOS itself refuses, before or in place of the clinician's
     * decision, consumes the underlying EHR launch handle so it cannot be replayed, and records why.
     *
     * @param handle        String opaque consent handle
     * @param providerNo    String provider signed in now, who need not be the one the launch belongs to
     * @param reason        String fixed reason for the audit log
     * @param correlationId String correlation id of the request
     */
    @Transactional
    public void refuseConsent(String handle, String providerNo, String reason, String correlationId) {
        abandonPendingConsent(handle).ifPresent(staged -> {
            consumeLaunchContext(staged.launchContextId(), clock.instant());
            recordAudit(providerNo, staged.demographicNo(),
                    OP_CONSENT_DECISION, staged.clientId(), OUTCOME_DENIED, correlationId, reason);
        });
    }

    /**
     * Processes a clinician's approve/deny consent submission at {@code POST /smart/consent},
     * verifying clinician identity, #3903 patient-chart authorization, single-use launch consumption,
     * and issuing a single-use authorization code (&lt;= 60s TTL).
     */
    @Transactional
    public ConsentOutcome decideConsent(
            String handle,
            LoggedInInfo staff,
            boolean approved,
            String correlationId) {
        PendingConsent staged = pendingConsents.asMap().remove(handle);
        Instant now = clock.instant();
        if (staged == null || !now.isBefore(staged.expiresAt())) {
            throw new SmartProtocolException(400, ERR_INVALID_REQUEST, "Consent request expired or not found");
        }
        if (staff == null || staff.getLoggedInSecurity() == null || staff.getLoggedInProviderNo() == null) {
            throw new SmartProtocolException(403, ERR_ACCESS_DENIED, "Authenticated clinician required");
        }
        // The entry of the application may have changed while the clinician was asked.
        RegisteredCallback registered = clientOfCallback(staged.clientId(), staged.redirectUri());
        boolean identityMatches = Objects.equals(staff.getLoggedInSecurity().getSecurityNo(), staged.securityNo())
                && Objects.equals(staff.getLoggedInProviderNo(), staged.providerNo());
        boolean chartAuthorized = identityMatches
                && SmartPrivileges.hasPatientChartAccess(securityInfoManager, staff, staged.demographicNo());

        if (!approved || !chartAuthorized) {
            consumeLaunchContext(staged.launchContextId(), now);
            recordAudit(staff.getLoggedInProviderNo(), staged.demographicNo(), OP_CONSENT_DECISION,
                    staged.clientId(), OUTCOME_DENIED, correlationId,
                    !identityMatches ? "SESSION_MISMATCH" : (!chartAuthorized ? "CHART_ACCESS_DENIED" : "USER_DENIED"));
            return new ConsentOutcome(registered.redirectUri(), staged.state(), null, ERR_ACCESS_DENIED);
        }

        boolean isDirectOneId = staged.oneIdBrowserGrantId() != null
                || SmartLaunchContext.AUTH_METHOD_ONEID_DIRECT.equals(staged.authMethod());
        if (isDirectOneId) {
            if (staged.oneIdBrowserGrantId() == null) {
                consumeLaunchContext(staged.launchContextId(), now);
                recordAudit(staff.getLoggedInProviderNo(), staged.demographicNo(), OP_CONSENT_DECISION,
                        staged.clientId(), OUTCOME_DENIED, correlationId, REASON_ONEID_GRANT_MISSING);
                return new ConsentOutcome(registered.redirectUri(), staged.state(), null, ERR_ACCESS_DENIED);
            }
            SmartDirectOneIdVerifier.VerificationResult check =
                    directOneIdVerifier.verify(staged.oneIdBrowserGrantId());
            if (!check.valid()) {
                consumeLaunchContext(staged.launchContextId(), now);
                recordAudit(staff.getLoggedInProviderNo(), staged.demographicNo(), OP_CONSENT_DECISION,
                        staged.clientId(), OUTCOME_DENIED, correlationId, check.refusalReason());
                return new ConsentOutcome(registered.redirectUri(), staged.state(), null, ERR_ACCESS_DENIED);
            }
        } else if (!isNativeAccountLive(staged.securityNo(), staged.providerNo())) {
            consumeLaunchContext(staged.launchContextId(), now);
            recordAudit(staff.getLoggedInProviderNo(), staged.demographicNo(), OP_CONSENT_DECISION,
                    staged.clientId(), OUTCOME_DENIED, correlationId, REASON_ACCOUNT_NOT_LIVE);
            return new ConsentOutcome(registered.redirectUri(), staged.state(), null, ERR_ACCESS_DENIED);
        }

        int consumed = launchContextDao.consumeAtomically(staged.launchContextId(), now);
        if (consumed != 1) {
            recordAudit(staff.getLoggedInProviderNo(), staged.demographicNo(), OP_CONSENT_DECISION,
                    staged.clientId(), OUTCOME_DENIED, correlationId, "LAUNCH_ALREADY_CONSUMED");
            return new ConsentOutcome(registered.redirectUri(), staged.state(), null, ERR_ACCESS_DENIED);
        }

        String rawCode = newToken(staged.nonce());
        SmartAuthorization auth = new SmartAuthorization();
        auth.setGrantId(UUID.randomUUID().toString());
        auth.setClientId(staged.clientId());
        auth.setProviderNo(staged.providerNo());
        auth.setSecurityNo(staged.securityNo());
        auth.setDemographicNo(staged.demographicNo());
        auth.setEncounterId(staged.encounterId());
        auth.setServiceRequestId(staged.serviceRequestId());
        auth.setOneIdBrowserGrantId(staged.oneIdBrowserGrantId());
        auth.setAuthMethod(staged.authMethod());
        auth.setRedirectUri(registered.redirectUri());
        auth.setGrantedScopes(staged.grantedScopes());
        auth.setCodeHash(SmartSecretHasher.sha256Hex(rawCode));
        auth.setCodeChallenge(staged.codeChallenge());
        auth.setCodeExpiresAt(now.plus(AUTH_CODE_TTL));
        auth.setStatus(SmartAuthorization.STATUS_CODE_ISSUED);
        auth.setExpiresAt(now.plus(AUTH_CODE_TTL));
        auth.setCreatedAt(now);
        auth.setLastUpdateUser(staged.providerNo());
        auth.setLastUpdateDate(now);
        authorizationDao.persist(auth);

        recordAudit(staged.providerNo(), staged.demographicNo(), "SMART_AUTHZ_CODE_ISSUED",
                staged.clientId(), OUTCOME_SUCCESS, correlationId, null);
        return new ConsentOutcome(registered.redirectUri(), staged.state(), rawCode, null);
    }

    private void consumeLaunchContext(Long launchContextId, Instant now) {
        if (launchContextId != null) {
            launchContextDao.consumeAtomically(launchContextId, now);
        }
    }

    /**
     * Handles {@code POST /fhir/r4/smart/token} for {@code authorization_code} and
     * {@code refresh_token} grants.
     *
     * <p>The client is authenticated before the transaction begins: that step may ask the partner's server
     * for its keys, and a request that waits for it must not hold a database connection meanwhile.</p>
     *
     * <p>The grant runs at {@code READ_COMMITTED}: {@link SmartReplayProtectionService} uses up the code in a
     * transaction of its own, and this one then writes the same row. On the default repeatable
     * snapshot MariaDB 11.8 refuses that second write with error 1020
     * ({@code innodb_snapshot_isolation}).</p>
     */
    public Map<String, Object> exchangeToken(TokenRequest request, String correlationId) {
        SmartPlatformConfig config = requireEnabledSmartConfig();
        String fhirBaseUrl = resolveFhirBaseUrl(config);
        String tokenEndpoint = fhirBaseUrl + "/smart/token";
        SmartClient client = authenticateClient(request, tokenEndpoint);
        try {
            return grantTransaction.execute(
                    status -> exchangeGrant(config, fhirBaseUrl, client, request, correlationId));
        } catch (RefreshTokenGoneException gone) {
            throw refuseUsedRefreshToken(gone.prior, client, correlationId);
        }
    }

    /**
     * Ends the family of a refresh token that another request used up or revoked first. This runs after the
     * exchange has been rolled back: it changes the rows that the exchange may still have locked.
     */
    private SmartProtocolException refuseUsedRefreshToken(
            SmartAuthorization prior, SmartClient client, String correlationId) {
        boolean revoked = authorizationDao.findByGrantId(prior.getGrantId())
                .map(current -> SmartAuthorization.STATUS_REVOKED.equals(current.getStatus()))
                .orElse(true);
        String reason = revoked ? "CONCURRENT_REVOCATION" : "REFRESH_TOKEN_REUSE";
        revokeEntireGrant(prior, reason, clock.instant());
        recordAudit(prior.getProviderNo(), prior.getDemographicNo(), "SMART_REFRESH_ROTATE",
                client.getClientId(), OUTCOME_DENIED, correlationId, reason);
        return new SmartProtocolException(400, ERR_INVALID_GRANT,
                revoked ? "Refresh grant was concurrently revoked" : "Refresh token already rotated");
    }

    /** Another request used up or revoked this refresh token first; rolls the exchange back. */
    private static final class RefreshTokenGoneException extends RuntimeException {
        private static final long serialVersionUID = 1L;
        private final transient SmartAuthorization prior;

        private RefreshTokenGoneException(SmartAuthorization prior) {
            super("refresh token already used or revoked", null, false, false);
            this.prior = prior;
        }
    }

    private Map<String, Object> exchangeGrant(SmartPlatformConfig config, String fhirBaseUrl, SmartClient client,
            TokenRequest request, String correlationId) {
        if ("authorization_code".equals(request.grantType())) {
            return handleAuthorizationCodeGrant(config, fhirBaseUrl, client, request, correlationId);
        }
        if ("refresh_token".equals(request.grantType())) {
            return handleRefreshTokenGrant(config, fhirBaseUrl, client, request, correlationId);
        }
        throw new SmartProtocolException(400, "unsupported_grant_type", "Unsupported grant_type");
    }

    /**
     * Authenticates a Bearer access token on {@code /fhir/r4/**}, executing the full Direct ONE ID
     * live validation predicate whenever the SMART grant is ONE ID-backed, and verifying
     * {@link AccountLivenessResolver} for native-MFA grants.
     *
     * @param rawAccessToken String presented Bearer token
     * @param correlationId  String request correlation id
     * @return SmartPrincipal authenticated SMART grant principal
     */
    @Transactional(readOnly = true)
    public SmartPrincipal authenticateBearerToken(String rawAccessToken, String correlationId) {
        if (loadEnabledSmartConfigInternal().isEmpty()) {
            throw new SmartProtocolException(404, ERR_NOT_FOUND, "SMART FHIR server is disabled");
        }
        if (rawAccessToken == null || rawAccessToken.isBlank() || rawAccessToken.length() > MAX_ACCESS_TOKEN_LENGTH) {
            throw new SmartProtocolException(401, ERR_INVALID_TOKEN, "Missing or malformed bearer token");
        }
        Instant now = clock.instant();
        SmartAuthorization auth = authorizationDao
                .findByAccessTokenHash(SmartSecretHasher.sha256Hex(rawAccessToken))
                .orElseThrow(() -> new SmartProtocolException(401, ERR_INVALID_TOKEN, "Unknown bearer token"));
        if (!SmartAuthorization.STATUS_ACTIVE.equals(auth.getStatus())
                || auth.getAccessExpiresAt() == null
                || auth.getExpiresAt() == null
                || !now.isBefore(auth.getAccessExpiresAt())
                || !now.isBefore(auth.getExpiresAt())) {
            throw new SmartProtocolException(401, ERR_INVALID_TOKEN, "Bearer token expired or revoked");
        }
        SmartClient client = clientDao.findByClientId(auth.getClientId()).orElse(null);
        if (client == null || !client.isEnabled()) {
            throw new SmartProtocolException(401, ERR_INVALID_TOKEN, "SMART client is disabled");
        }
        boolean isDirectOneId = auth.getOneIdBrowserGrantId() != null
                || SmartLaunchContext.AUTH_METHOD_ONEID_DIRECT.equals(auth.getAuthMethod());
        if (isDirectOneId) {
            if (auth.getOneIdBrowserGrantId() == null) {
                recordAudit(auth.getProviderNo(), auth.getDemographicNo(), OP_BEARER_AUTH,
                        auth.getClientId(), OUTCOME_DENIED, correlationId, REASON_ONEID_GRANT_MISSING);
                throw new SmartProtocolException(401, ERR_INVALID_TOKEN, "Bound Direct ONE ID grant is missing");
            }
            SmartDirectOneIdVerifier.VerificationResult oneIdCheck =
                    directOneIdVerifier.verify(auth.getOneIdBrowserGrantId());
            if (!oneIdCheck.valid()) {
                recordAudit(auth.getProviderNo(), auth.getDemographicNo(), OP_BEARER_AUTH,
                        auth.getClientId(), OUTCOME_DENIED, correlationId, oneIdCheck.refusalReason());
                throw new SmartProtocolException(401, ERR_INVALID_TOKEN, "Bound Direct ONE ID grant is no longer active");
            }
        } else if (!isNativeAccountLive(auth.getSecurityNo(), auth.getProviderNo())) {
            recordAudit(auth.getProviderNo(), auth.getDemographicNo(), OP_BEARER_AUTH,
                    auth.getClientId(), OUTCOME_DENIED, correlationId, REASON_ACCOUNT_NOT_LIVE);
            throw new SmartProtocolException(401, ERR_INVALID_TOKEN, "Clinician account is no longer active");
        }
        String narrowedScopes = carriedText(rawAccessToken);
        return new SmartPrincipal(
                auth.getGrantId(),
                auth.getClientId(),
                auth.getProviderNo(),
                auth.getSecurityNo(),
                auth.getDemographicNo(),
                auth.getEncounterId(),
                auth.getServiceRequestId(),
                narrowedScopes != null ? narrowedScopes : auth.getGrantedScopes(),
                auth.getOneIdBrowserGrantId(),
                auth.getAuthMethod());
    }

    private Map<String, Object> handleAuthorizationCodeGrant(
            SmartPlatformConfig config,
            String fhirBaseUrl,
            SmartClient client,
            TokenRequest request,
            String correlationId) {
        if (request.code() == null || request.code().isBlank()) {
            throw new SmartProtocolException(400, ERR_INVALID_REQUEST, "Authorization code is required");
        }
        Instant now = clock.instant();
        SmartAuthorization auth = authorizationDao.findByCodeHash(SmartSecretHasher.sha256Hex(request.code()))
                .orElseThrow(() -> new SmartProtocolException(400, ERR_INVALID_GRANT, "Invalid authorization code"));

        // Detect authorization code replay and immediately revoke all tokens from that authorization grant.
        if (auth.getCodeConsumedAt() != null || !SmartAuthorization.STATUS_CODE_ISSUED.equals(auth.getStatus())) {
            revokeEntireGrant(auth, "AUTH_CODE_REPLAY", now);
            recordAudit(auth.getProviderNo(), auth.getDemographicNo(), OP_TOKEN_EXCHANGE,
                    client.getClientId(), OUTCOME_DENIED, correlationId, "AUTH_CODE_REPLAY");
            throw new SmartProtocolException(400, ERR_INVALID_GRANT, "Authorization code replay detected");
        }

        if (!client.getClientId().equals(auth.getClientId())) {
            throw new SmartProtocolException(400, ERR_INVALID_GRANT, "Client mismatch for authorization code");
        }
        if (request.redirectUri() == null || !request.redirectUri().equals(auth.getRedirectUri())) {
            throw new SmartProtocolException(400, ERR_INVALID_GRANT, "redirect_uri mismatch");
        }
        if (auth.getCodeExpiresAt() == null || !now.isBefore(auth.getCodeExpiresAt())) {
            throw new SmartProtocolException(400, ERR_INVALID_GRANT, "Authorization code expired");
        }

        SmartPkceValidator.verify(request.codeVerifier(), auth.getCodeChallenge());
        requireStillRegistered(client, auth, OP_TOKEN_EXCHANGE, now, correlationId);

        // Evaluate all pre-issuance checks BEFORE claiming the code so any REQUIRES_NEW revocation
        // executes while outer TX1 holds zero row locks on fhir_smart_authorization.
        boolean isDirectOneId = auth.getOneIdBrowserGrantId() != null
                || SmartLaunchContext.AUTH_METHOD_ONEID_DIRECT.equals(auth.getAuthMethod());
        boolean requestsOffline = SmartScopeParser.containsScope(auth.getGrantedScopes(), SCOPE_OFFLINE_ACCESS);
        if (isDirectOneId && requestsOffline) {
            revokeEntireGrant(auth, "OFFLINE_ACCESS_FORBIDDEN", now);
            throw new SmartProtocolException(
                    400, ERR_INVALID_GRANT, "offline_access is forbidden on Direct ONE ID sessions");
        }

        Instant cap = null;
        if (isDirectOneId) {
            if (auth.getOneIdBrowserGrantId() == null) {
                revokeEntireGrant(auth, REASON_ONEID_GRANT_MISSING, now);
                recordAudit(auth.getProviderNo(), auth.getDemographicNo(), OP_TOKEN_EXCHANGE,
                        client.getClientId(), OUTCOME_DENIED, correlationId, REASON_ONEID_GRANT_MISSING);
                throw new SmartProtocolException(400, ERR_INVALID_GRANT, "Direct ONE ID grant is missing");
            }
            SmartDirectOneIdVerifier.VerificationResult oneIdCheck =
                    directOneIdVerifier.verify(auth.getOneIdBrowserGrantId());
            if (!oneIdCheck.valid()) {
                revokeEntireGrant(auth, oneIdCheck.refusalReason(), now);
                recordAudit(auth.getProviderNo(), auth.getDemographicNo(), OP_TOKEN_EXCHANGE,
                        client.getClientId(), OUTCOME_DENIED, correlationId, oneIdCheck.refusalReason());
                throw new SmartProtocolException(400, ERR_INVALID_GRANT, "Direct ONE ID grant is no longer active");
            }
            cap = oneIdCheck.lifetimeCap();
        } else if (!isNativeAccountLive(auth.getSecurityNo(), auth.getProviderNo())) {
            revokeEntireGrant(auth, REASON_ACCOUNT_NOT_LIVE, now);
            recordAudit(auth.getProviderNo(), auth.getDemographicNo(), OP_TOKEN_EXCHANGE,
                    client.getClientId(), OUTCOME_DENIED, correlationId, REASON_ACCOUNT_NOT_LIVE);
            throw new SmartProtocolException(400, ERR_INVALID_GRANT, "Clinician account is no longer active");
        }

        long accessTtlSec = boundedTtl(config.getAccessTokenTtlSeconds(), 60, MAX_ACCESS_TOKEN_SECONDS);
        Instant accessExp = capExpiry(now.plusSeconds(accessTtlSec), cap);
        Instant grantExp = requestsOffline
                ? capExpiry(now.plus(maximumGrantLifetime(config, auth.getGrantedScopes())), cap)
                : accessExp;
        if (!accessExp.isAfter(now)) {
            revokeEntireGrant(auth, "ONEID_GRANT_EXPIRED", now);
            throw new SmartProtocolException(400, ERR_INVALID_GRANT, "Bound session lifetime exhausted");
        }

        // Signed before the code is used up: a signing problem must not cost the clinician the launch.
        String idToken = issueIdToken(
                auth, auth.getGrantedScopes(), carriedText(request.code()), fhirBaseUrl, now, accessExp);

        int claimed = replayProtectionService.consumeCodeAtomically(auth.getId(), now);
        if (claimed != 1) {
            revokeEntireGrant(auth, "AUTH_CODE_REPLAY", now);
            throw new SmartProtocolException(400, ERR_INVALID_GRANT, "Authorization code already consumed");
        }

        String rawAccessToken = SmartSecretHasher.generateOpaqueToken();
        String rawRefreshToken = requestsOffline ? SmartSecretHasher.generateOpaqueToken() : null;
        String refreshFamilyId = requestsOffline ? UUID.randomUUID().toString() : null;
        String accessTokenHash = SmartSecretHasher.sha256Hex(rawAccessToken);
        String refreshTokenHash = rawRefreshToken != null ? SmartSecretHasher.sha256Hex(rawRefreshToken) : null;

        // Atomic CAS activation prevents a lost-update race from resurrecting a concurrently revoked grant.
        int activated = authorizationDao.activateConsumedCodeAtomically(
                auth.getId(),
                accessTokenHash,
                accessExp,
                refreshTokenHash,
                refreshFamilyId,
                grantExp,
                now);
        if (activated != 1) {
            revokeEntireGrant(auth, "CONCURRENT_REVOCATION", now);
            recordAudit(auth.getProviderNo(), auth.getDemographicNo(), OP_TOKEN_EXCHANGE,
                    client.getClientId(), OUTCOME_DENIED, correlationId, "CONCURRENT_REVOCATION");
            throw new SmartProtocolException(400, ERR_INVALID_GRANT, "Authorization grant was concurrently revoked");
        }

        recordAudit(auth.getProviderNo(), auth.getDemographicNo(), "SMART_TOKEN_ISSUED",
                client.getClientId(), OUTCOME_SUCCESS, correlationId, null);
        return buildTokenResponse(
                auth, auth.getGrantedScopes(), idToken, rawAccessToken, rawRefreshToken, now, accessExp);
    }

    private Map<String, Object> handleRefreshTokenGrant(
            SmartPlatformConfig config,
            String fhirBaseUrl,
            SmartClient client,
            TokenRequest request,
            String correlationId) {
        if (request.refreshToken() == null || request.refreshToken().isBlank()) {
            throw new SmartProtocolException(400, ERR_INVALID_REQUEST, "refresh_token is required");
        }
        Instant now = clock.instant();
        SmartAuthorization prior = authorizationDao
                .findByRefreshTokenHash(SmartSecretHasher.sha256Hex(request.refreshToken()))
                .orElseThrow(() -> new SmartProtocolException(400, ERR_INVALID_GRANT, "Invalid refresh_token"));

        if (!client.getClientId().equals(prior.getClientId())) {
            throw new SmartProtocolException(400, ERR_INVALID_GRANT, "Client mismatch for refresh_token");
        }
        if (prior.getOneIdBrowserGrantId() != null
                || SmartLaunchContext.AUTH_METHOD_ONEID_DIRECT.equals(prior.getAuthMethod())) {
            revokeEntireGrant(prior, "OFFLINE_ACCESS_FORBIDDEN", now);
            throw new SmartProtocolException(400, ERR_INVALID_GRANT, "Refresh tokens are forbidden on Direct ONE ID grants");
        }

        if (prior.getRefreshConsumedAt() != null
                || !SmartAuthorization.STATUS_ACTIVE.equals(prior.getStatus())) {
            revokeEntireGrant(prior, "REFRESH_TOKEN_REUSE", now);
            recordAudit(prior.getProviderNo(), prior.getDemographicNo(), "SMART_REFRESH_ROTATE",
                    client.getClientId(), OUTCOME_DENIED, correlationId, "REFRESH_TOKEN_REUSE");
            throw new SmartProtocolException(400, ERR_INVALID_GRANT, "Refresh token reuse detected; family revoked");
        }

        if (!now.isBefore(prior.getExpiresAt())) {
            throw new SmartProtocolException(400, ERR_INVALID_GRANT, "Refresh token expired");
        }
        requireStillRegistered(client, prior, "SMART_REFRESH_ROTATE", now, correlationId);

        // RFC 6749 section 6: a refresh may ask for fewer scopes than were approved, never for more. That
        // narrows this access token only; the refresh token keeps what the clinician approved.
        boolean narrows = request.scope() != null && !request.scope().isBlank();
        if (narrows && !SmartScopeParser.covers(prior.getGrantedScopes(), request.scope())) {
            throw new SmartProtocolException(400, "invalid_scope", "Requested scope exceeds the approved scopes");
        }
        String effectiveScopes = narrows
                ? SmartScopeParser.format(SmartScopeParser.parse(request.scope()))
                : prior.getGrantedScopes();

        if (!isNativeAccountLive(prior.getSecurityNo(), prior.getProviderNo())) {
            revokeEntireGrant(prior, REASON_ACCOUNT_NOT_LIVE, now);
            recordAudit(prior.getProviderNo(), prior.getDemographicNo(), "SMART_REFRESH_ROTATE",
                    client.getClientId(), OUTCOME_DENIED, correlationId, REASON_ACCOUNT_NOT_LIVE);
            throw new SmartProtocolException(400, ERR_INVALID_GRANT, "Clinician account is no longer active");
        }

        long accessTtlSec = boundedTtl(config.getAccessTokenTtlSeconds(), 60, MAX_ACCESS_TOKEN_SECONDS);
        Instant accessExp = capExpiry(now.plusSeconds(accessTtlSec), prior.getExpiresAt());
        String idToken = issueIdToken(prior, effectiveScopes, null, fhirBaseUrl, now, accessExp);

        // First the old token, then the renewed grant, in this one transaction. A revocation from elsewhere
        // either came first, and nothing is left to use up here, or it waits for this row and then finds the
        // renewed grant as well.
        if (authorizationDao.consumeRefreshAtomically(prior.getId(), now) != 1) {
            throw new RefreshTokenGoneException(prior);
        }

        String newAccessToken = newToken(narrows ? effectiveScopes : null);
        String newRefreshToken = SmartSecretHasher.generateOpaqueToken();

        SmartAuthorization next = new SmartAuthorization();
        next.setGrantId(UUID.randomUUID().toString());
        next.setClientId(prior.getClientId());
        next.setProviderNo(prior.getProviderNo());
        next.setSecurityNo(prior.getSecurityNo());
        next.setDemographicNo(prior.getDemographicNo());
        next.setEncounterId(prior.getEncounterId());
        next.setServiceRequestId(prior.getServiceRequestId());
        next.setOneIdBrowserGrantId(null);
        next.setAuthMethod(prior.getAuthMethod());
        next.setRedirectUri(prior.getRedirectUri());
        next.setGrantedScopes(prior.getGrantedScopes());
        next.setCodeChallenge(prior.getCodeChallenge());
        next.setAccessTokenHash(SmartSecretHasher.sha256Hex(newAccessToken));
        next.setAccessExpiresAt(accessExp);
        next.setRefreshTokenHash(SmartSecretHasher.sha256Hex(newRefreshToken));
        next.setRefreshFamilyId(prior.getRefreshFamilyId());
        next.setStatus(SmartAuthorization.STATUS_ACTIVE);
        next.setExpiresAt(prior.getExpiresAt());
        next.setCreatedAt(now);
        next.setLastUpdateUser(prior.getProviderNo());
        next.setLastUpdateDate(now);
        authorizationDao.persist(next);

        recordAudit(prior.getProviderNo(), prior.getDemographicNo(), "SMART_REFRESH_ROTATED",
                client.getClientId(), OUTCOME_SUCCESS, correlationId, null);
        return buildTokenResponse(next, effectiveScopes, idToken, newAccessToken, newRefreshToken, now, accessExp);
    }

    /**
     * Refuses a grant that goes beyond what is registered for the application today. A save that takes
     * something away ends the grants of that moment, but not a consent page that a clinician has still open.
     * The scopes are not quietly reduced: a renewed refresh token must have the scope of the one it replaces
     * (RFC 6749 section 6).
     */
    private void requireStillRegistered(
            SmartClient client, SmartAuthorization auth, String operation, Instant now, String correlationId) {
        if (SmartScopeParser.covers(client.getAllowedScopes(), auth.getGrantedScopes())
                && parseRedirectUris(client.getRedirectUrisJson()).contains(auth.getRedirectUri())) {
            return;
        }
        revokeEntireGrant(auth, REASON_CLIENT_CHANGED, now);
        recordAudit(auth.getProviderNo(), auth.getDemographicNo(), operation,
                client.getClientId(), OUTCOME_DENIED, correlationId, REASON_CLIENT_CHANGED);
        throw new SmartProtocolException(
                400, ERR_INVALID_GRANT, "The registration of the client no longer allows this grant");
    }

    private SmartClient authenticateClient(TokenRequest request, String tokenEndpoint) {
        boolean hasAssertion = (request.clientAssertion() != null && !request.clientAssertion().isBlank())
                || (request.clientAssertionType() != null && !request.clientAssertionType().isBlank());
        boolean hasBasicAuth = request.authorizationHeader() != null
                && request.authorizationHeader().length() > 6
                && "basic ".equals(request.authorizationHeader().substring(0, 6).toLowerCase(java.util.Locale.ROOT));
        if (hasAssertion && hasBasicAuth) {
            throw new SmartProtocolException(
                    400, ERR_INVALID_REQUEST, "Multiple client authentication methods are not allowed");
        }

        if (request.clientAssertion() != null && !request.clientAssertion().isBlank()) {
            String jwtSubject = extractJwtSubjectUnsafe(request.clientAssertion());
            String clientId = request.clientIdParam();
            if (clientId != null && !clientId.isBlank() && !clientId.equals(jwtSubject)) {
                throw new SmartProtocolException(401, ERR_INVALID_CLIENT, "client_id does not match client_assertion subject");
            }
            String effectiveClientId = (clientId != null && !clientId.isBlank()) ? clientId : jwtSubject;
            SmartClient client = clientDao.findByClientId(effectiveClientId)
                    .filter(SmartClient::isEnabled)
                    .orElseThrow(() -> new SmartProtocolException(401, ERR_INVALID_CLIENT, "Unknown SMART client"));
            if (!SmartClient.AUTH_PRIVATE_KEY_JWT.equals(client.getAuthMethod())) {
                throw new SmartProtocolException(401, ERR_INVALID_CLIENT, "Client is not configured for private_key_jwt");
            }
            jwtAssertionVerifier.verify(client, request.clientAssertionType(), request.clientAssertion(), tokenEndpoint);
            return client;
        }

        if (hasBasicAuth) {
            String[] pair = decodeBasicAuth(request.authorizationHeader().substring(6).trim());
            if (request.clientIdParam() != null && !request.clientIdParam().isBlank()
                    && !request.clientIdParam().equals(pair[0])) {
                throw new SmartProtocolException(401, ERR_INVALID_CLIENT, "client_id does not match Basic credentials");
            }
            SmartClient client = clientDao.findByClientId(pair[0])
                    .filter(SmartClient::isEnabled)
                    .orElseThrow(() -> new SmartProtocolException(401, ERR_INVALID_CLIENT, "Unknown SMART client"));
            if (!SmartClient.AUTH_CLIENT_SECRET_BASIC.equals(client.getAuthMethod())) {
                throw new SmartProtocolException(
                        401, ERR_INVALID_CLIENT, "Client is not configured for client_secret_basic");
            }
            if (!SmartSecretHasher.verifyClientSecret(pair[1], client.getClientSecretHash())) {
                throw new SmartProtocolException(401, ERR_INVALID_CLIENT, "Invalid client credentials");
            }
            return client;
        }

        throw new SmartProtocolException(401, ERR_INVALID_CLIENT, "Confidential client authentication is required");
    }

    private boolean isNativeAccountLive(Integer securityNo, String providerNo) {
        if (accountLivenessResolver == null) {
            return true;
        }
        if (securityNo == null || !accountLivenessResolver.isLoginLive(securityNo)) {
            return false;
        }
        return providerNo == null || providerNo.isBlank() || accountLivenessResolver.isProviderLive(providerNo);
    }

    private static boolean asksForIdToken(String scopes) {
        return SmartScopeParser.containsScope(scopes, "openid");
    }

    /** The signed identity token, or null when these scopes do not ask for one. */
    private String issueIdToken(SmartAuthorization auth, String scopes, String nonce, String fhirBaseUrl,
            Instant now, Instant accessExp) {
        return asksForIdToken(scopes)
                ? idTokenIssuer.issueIdToken(
                        fhirBaseUrl, auth.getClientId(), auth.getProviderNo(),
                        SmartScopeParser.containsScope(scopes, "fhirUser"), nonce, now, accessExp)
                : null;
    }

    /**
     * An authorization code or an access token: a random part and, after a dot, a text that belongs to this
     * one token. A code carries the nonce of the launch, an access token the scopes of a refresh that asked
     * for fewer than were approved. The application brings the text back with the token, so that a restart
     * in between loses nothing. It cannot change it, because a token is found only by the hash of the whole.
     */
    private static String newToken(String carried) {
        String random = SmartSecretHasher.generateOpaqueToken();
        return carried == null ? random : random + "."
                + Base64.getUrlEncoder().withoutPadding().encodeToString(carried.getBytes(StandardCharsets.UTF_8));
    }

    private static String carriedText(String token) {
        int dot = token.indexOf('.');
        return dot < 0 ? null : new String(Base64.getUrlDecoder().decode(token.substring(dot + 1)), StandardCharsets.UTF_8);
    }

    private Map<String, Object> buildTokenResponse(
            SmartAuthorization auth,
            String scopes,
            String idToken,
            String rawAccessToken,
            String rawRefreshToken,
            Instant now,
            Instant accessExp) {
        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("access_token", rawAccessToken);
        resp.put("token_type", "Bearer");
        resp.put("expires_in", Math.max(1L, Duration.between(now, accessExp).getSeconds()));
        resp.put("scope", scopes);
        if (rawRefreshToken != null) {
            resp.put("refresh_token", rawRefreshToken);
        }
        if (idToken != null) {
            resp.put("id_token", idToken);
        }
        if (auth.getDemographicNo() != null) {
            resp.put("patient", String.valueOf(auth.getDemographicNo()));
        }
        if (auth.getEncounterId() != null && !auth.getEncounterId().isBlank()) {
            resp.put("encounter", auth.getEncounterId());
        }
        if (auth.getServiceRequestId() != null && !auth.getServiceRequestId().isBlank()) {
            resp.put("serviceRequest", auth.getServiceRequestId());
        }
        resp.put("need_patient_banner", Boolean.TRUE);
        return resp;
    }

    private void revokeEntireGrant(SmartAuthorization auth, String reason, Instant now) {
        replayProtectionService.revokeGrantAndFamily(
                auth.getGrantId(), auth.getRefreshFamilyId(), reason, now);
    }

    private SmartPlatformConfig requireEnabledSmartConfig() {
        return loadEnabledSmartConfigInternal().orElseThrow(() -> new SmartProtocolException(
                404, ERR_NOT_FOUND, "SMART-on-FHIR authorization server is disabled"));
    }

    private void recordAudit(
            String providerNo,
            Integer demographicNo,
            String op,
            String clientId,
            String outcome,
            String corrId,
            String errCat) {
        if (auditService != null) {
            auditService.record(providerNo, demographicNo, op, "SMART_SERVER", clientId, outcome, corrId, errCat);
        }
    }

    private static List<String> parseRedirectUris(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            List<String> uris = JSON.readValue(json, STRING_LIST_TYPE);
            return uris == null ? List.of() : uris;
        } catch (IOException e) {
            return List.of();
        }
    }

    private static String[] decodeBasicAuth(String encoded) {
        try {
            String decoded = new String(Base64.getDecoder().decode(encoded), StandardCharsets.UTF_8);
            int idx = decoded.indexOf(':');
            if (idx <= 0 || idx == decoded.length() - 1) {
                throw new SmartProtocolException(401, ERR_INVALID_CLIENT, "Malformed Basic authorization header");
            }
            // RFC 6749 §2.3.1: client_id and client_secret are application/x-www-form-urlencoded before Base64.
            String clientId = URLDecoder.decode(decoded.substring(0, idx), StandardCharsets.UTF_8);
            String clientSecret = URLDecoder.decode(decoded.substring(idx + 1), StandardCharsets.UTF_8);
            return new String[] {clientId, clientSecret};
        } catch (IllegalArgumentException e) {
            throw new SmartProtocolException(401, ERR_INVALID_CLIENT, "Invalid Base64 Basic authorization header");
        }
    }

    private static String extractJwtSubjectUnsafe(String compactJwt) {
        try {
            return com.nimbusds.jwt.SignedJWT.parse(compactJwt).getJWTClaimsSet().getSubject();
        } catch (Exception e) {
            throw new SmartProtocolException(401, ERR_INVALID_CLIENT, "Malformed client_assertion");
        }
    }

    /**
     * Tells how long a grant with these scopes can last. Renewing the access does not extend it, and
     * the end of a ONE ID session ends it earlier.
     *
     * @param config        SmartPlatformConfig configured token lifetimes
     * @param grantedScopes String space-delimited scopes of the grant
     * @return Duration longest lifetime, counted from the token exchange
     */
    public static Duration maximumGrantLifetime(SmartPlatformConfig config, String grantedScopes) {
        return Duration.ofSeconds(SmartScopeParser.containsScope(grantedScopes, SCOPE_OFFLINE_ACCESS)
                ? boundedTtl(config.getRefreshTokenTtlSeconds(), 300, 86400)
                : boundedTtl(config.getAccessTokenTtlSeconds(), 60, MAX_ACCESS_TOKEN_SECONDS));
    }

    private static long boundedTtl(int configured, long minSec, long maxSec) {
        return Math.max(minSec, Math.min(configured, maxSec));
    }

    private static Instant capExpiry(Instant candidate, Instant cap) {
        return (cap != null && cap.isBefore(candidate)) ? cap : candidate;
    }

    private static String normalizeUrl(String url) {
        String trimmed = url.trim();
        return trimmed.endsWith("/") ? trimmed.substring(0, trimmed.length() - 1) : trimmed;
    }
}
