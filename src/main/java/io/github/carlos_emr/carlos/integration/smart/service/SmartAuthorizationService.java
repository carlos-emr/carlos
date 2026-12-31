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

import org.springframework.transaction.TransactionDefinition;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicMergedDao;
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
import jakarta.persistence.LockModeType;
import java.io.IOException;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Core SMART-on-FHIR v2.0 OAuth2/OIDC Authorization Server orchestration service.
 *
 * <p>Implements EHR-launch-only authorization staging, clinician consent approval with #3903
 * chart-privilege verification, single-use authorization code issuance (TTL &lt;= 60s),
 * {@code private_key_jwt} and {@code client_secret_basic} client authentication (strictly outside
 * DB transactions), PKCE {@code S256}, authorization-code replay revocation, refresh-token rotation
 * with locking CAS concurrent-revocation verification and family reuse revocation, Direct ONE ID
 * live grant enforcement + {@code offline_access} prohibition + TTL capping, OIDC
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

    /** Keep a binding until the latest possible expiry of a token issued against its code. */
    static final Duration SESSION_GRANT_TTL = AUTH_CODE_TTL.plusHours(1);

    /** Maximum lifetime of a staged browser consent handle (5 minutes). */
    public static final Duration CONSENT_STAGE_TTL = Duration.ofMinutes(5);

    /** TTL for cached registered CORS origins (multi-node safe bounded staleness). */
    static final Duration CORS_ORIGINS_CACHE_TTL = Duration.ofSeconds(30);

    private static final int MAX_BASIC_AUTH_HEADER_BYTES = 512;
    private static final String MSG_CLIENT_AUTH_FAILED = "Client authentication failed";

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
    private static final String REASON_CLIENT_CONFIG_CHANGED = "CLIENT_CONFIG_CHANGED";
    private static final String REASON_SESSION_ENDED = "SESSION_ENDED";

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
            String requestBaseUrl,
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
                String authorizationHeader,
                String requestBaseUrl) {
            this(grantType, code, redirectUri, codeVerifier, refreshToken,
                    clientIdParam, clientAssertionType, clientAssertion, authorizationHeader, requestBaseUrl, null);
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

    private record ClientAuthCandidate(
            SmartClient client,
            String fhirBaseUrl,
            String tokenEndpoint,
            boolean jwtAssertion,
            String basicSecret) {
    }

    private record GrantPrecheck(
            boolean authorizationCodeGrant,
            SmartAuthorization auth,
            Instant now,
            Instant accessExp,
            Instant grantExp,
            boolean requestsOffline,
            String effectiveScopes,
            String idToken) {
    }

    private static final class PostRollbackRevocationException extends RuntimeException {
        private static final long serialVersionUID = 1L;
        final String grantId;
        final String refreshFamilyId;
        final String providerNo;
        final Integer demographicNo;
        final String clientId;
        final String operation;
        final String correlationId;
        final String reason;
        final String publicMessage;
        final Instant now;
        final int httpStatus;
        final String errorCode;

        PostRollbackRevocationException(
                SmartAuthorization auth,
                String clientId,
                String operation,
                String correlationId,
                String reason,
                String publicMessage,
                Instant now) {
            this(auth, clientId, operation, correlationId, reason, publicMessage, now, 400, ERR_INVALID_GRANT);
        }

        PostRollbackRevocationException(
                SmartAuthorization auth,
                String clientId,
                String operation,
                String correlationId,
                String reason,
                String publicMessage,
                Instant now,
                int httpStatus,
                String errorCode) {
            super(reason);
            this.grantId = auth.getGrantId();
            this.refreshFamilyId = auth.getRefreshFamilyId();
            this.providerNo = auth.getProviderNo();
            this.demographicNo = auth.getDemographicNo();
            this.clientId = clientId;
            this.operation = operation;
            this.correlationId = correlationId;
            this.reason = reason;
            this.publicMessage = publicMessage;
            this.now = now;
            this.httpStatus = httpStatus;
            this.errorCode = errorCode;
        }
    }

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
    private final Cache<String, SmartSessionBinding> grantSessions = Caffeine.newBuilder()
            .maximumSize(100_000)
            .expireAfterWrite(SESSION_GRANT_TTL)
            .build();
    private final Cache<String, PendingConsent> pendingConsents;
    private final Cache<Long, String> activeHandleByLaunchId;
    private final AtomicLong corsOriginsGeneration = new AtomicLong();
    private final Cache<Long, Set<String>> corsOriginsCache;
    private AccountLivenessResolver accountLivenessResolver;
    private PlatformTransactionManager transactionManager;
    private CaseManagementManager caseManagementManager;
    private DemographicDao demographicDao;
    private DemographicMergedDao demographicMergedDao;

    /**
     * Constructs the SMART-on-FHIR v2.0 authorization server service with an inline fallback
     * replay-protection wrapper (convenience constructor for unit tests).
     */
    public SmartAuthorizationService(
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
        this.activeHandleByLaunchId = Caffeine.newBuilder()
                .maximumSize(2_000)
                .expireAfterWrite(CONSENT_STAGE_TTL)
                .build();
        this.corsOriginsCache = Caffeine.newBuilder()
                .maximumSize(1)
                .expireAfterWrite(CORS_ORIGINS_CACHE_TTL)
                .ticker(() -> {
                    Instant now = this.clock.instant();
                    return now.getEpochSecond() * 1_000_000_000L + now.getNano();
                })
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
     * Injects the {@link PlatformTransactionManager} used to scope database transactions in
     * {@link #exchangeToken(TokenRequest, String)} strictly around DB operations so remote JWKS
     * verification never holds a MariaDB pool connection.
     *
     * @param transactionManager PlatformTransactionManager Spring transaction manager
     */
    @Autowired(required = false)
    public void setTransactionManager(PlatformTransactionManager transactionManager) {
        this.transactionManager = transactionManager;
    }

    /** Injects {@link CaseManagementManager} for CAISI program-domain enforcement during consent. */
    @Autowired(required = false)
    public void setCaseManagementManager(CaseManagementManager caseManagementManager) {
        this.caseManagementManager = caseManagementManager;
    }

    /** Supplies the chart lookup to recheck launch eligibility at consent. */
    public void setDemographicDao(DemographicDao demographicDao) {
        this.demographicDao = demographicDao;
    }

    /** Injects {@link DemographicMergedDao} to block consent on merged child charts. */
    @Autowired(required = false)
    public void setDemographicMergedDao(DemographicMergedDao demographicMergedDao) {
        this.demographicMergedDao = demographicMergedDao;
    }

    /**
     * Evicts all staged in-memory consent flows for {@code clientId}.
     *
     * @param clientId String target OAuth2 client identifier
     */
    public void invalidatePendingConsentsByClientId(String clientId) {
        if (clientId == null || clientId.isBlank()) {
            return;
        }
        String trimmed = clientId.trim();
        pendingConsents.asMap().entrySet().removeIf(entry -> {
            PendingConsent staged = entry.getValue();
            if (staged != null && trimmed.equals(staged.clientId())) {
                if (staged.launchContextId() != null) {
                    activeHandleByLaunchId.asMap().remove(staged.launchContextId(), entry.getKey());
                }
                return true;
            }
            return false;
        });
    }

    /**
     * Evicts all staged in-memory consent flows bound to {@code demographicNo}.
     *
     * @param demographicNo Integer target patient demographic number
     */
    public void invalidatePendingConsentsByDemographicNo(Integer demographicNo) {
        if (demographicNo == null || demographicNo <= 0) {
            return;
        }
        pendingConsents.asMap().entrySet().removeIf(entry -> {
            PendingConsent staged = entry.getValue();
            if (staged != null && demographicNo.equals(staged.demographicNo())) {
                if (staged.launchContextId() != null) {
                    activeHandleByLaunchId.asMap().remove(staged.launchContextId(), entry.getKey());
                }
                return true;
            }
            return false;
        });
    }

    /** Evicts all staged in-memory consent flows across the deployment. */
    public void invalidateAllPendingConsents() {
        pendingConsents.invalidateAll();
        activeHandleByLaunchId.invalidateAll();
    }

    /**
     * Reports whether the clinic has enabled SMART-on-FHIR.
     *
     * @return Optional&lt;SmartPlatformConfig&gt; enabled configuration row or empty when disabled
     */
    @Transactional(readOnly = true)
    public Optional<SmartPlatformConfig> loadEnabledSmartConfig() {
        return loadEnabledSmartConfigInternal();
    }

    private Optional<SmartPlatformConfig> loadEnabledSmartConfigInternal() {
        return configDao.findSingleton()
                .filter(SmartPlatformConfig::isSmartEnabled);
    }

    /**
     * Resolves the canonical FHIR R4 base URL ({@code <baseUrl>/fhir/r4}) strictly from
     * administrator-configured {@link SmartPlatformConfig#getFhirBaseUrl()}. Fails closed with
     * HTTP 503 if unconfigured; untrusted request {@code Host} headers are never accepted.
     *
     * @param config         SmartPlatformConfig active platform config
     * @param requestBaseUrl String ignored legacy parameter (retained for binary compatibility)
     * @return String canonical FHIR R4 base URL without trailing slash
     */
    public String resolveFhirBaseUrl(SmartPlatformConfig config, String requestBaseUrl) {
        String configured = config != null ? config.getFhirBaseUrl() : null;
        if (configured == null || configured.isBlank()) {
            throw new SmartProtocolException(503, "temporarily_unavailable", "FHIR base URL not configured");
        }
        String base = configured.trim();
        if (base.length() > 512) {
            throw new SmartProtocolException(503, "temporarily_unavailable", "FHIR base URL is invalid");
        }
        try {
            var uri = originValidator.validateHttpsUri(base, "FHIR base URL");
            if (uri.getRawQuery() != null || !uri.getRawPath().matches(".*/fhir/r4/?")) {
                throw new SmartProtocolException(503, "temporarily_unavailable", "FHIR base URL is invalid");
            }
        } catch (SmartProtocolException invalid) {
            throw new SmartProtocolException(503, "temporarily_unavailable", "FHIR base URL is invalid");
        }
        return base.endsWith("/") ? base.substring(0, base.length() - 1) : base;
    }

    /**
     * Returns configured allowed CORS origins from registered enabled clients and platform config.
     *
     * <p>Deliberately non-{@code @Transactional}: reads are served from a short-lived (30s)
     * Caffeine cache and only open a short read-only transaction on cache miss using a narrow
     * {@code redirectUrisJson} projection.</p>
     *
     * @return Set&lt;String&gt; canonical HTTPS origins
     */
    public Set<String> resolveRegisteredCorsOrigins() {
        return corsOriginsCache.get(corsOriginsGeneration.get(),
                ignored -> executeInTransaction(true, this::loadRegisteredCorsOrigins));
    }

    /**
     * Advance the key after commit so an in-flight read can only populate the old generation.
     * The commit callback must not wait for a cache loader that may need its database connection.
     */
    public void invalidateCorsOriginCache() {
        corsOriginsGeneration.incrementAndGet();
    }

    private Set<String> loadRegisteredCorsOrigins() {
        if (loadEnabledSmartConfigInternal().isEmpty()) {
            return Collections.emptySet();
        }
        Set<String> origins = clientDao.findEnabledRedirectUrisJson().stream()
                .flatMap(json -> parseRedirectUris(json).stream())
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

    /**
     * Validates an incoming {@code GET|POST /fhir/r4/smart/authorize} EHR-launch request and stages
     * an opaque consent handle for {@code /smart/consent}.
     */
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
            String requestBaseUrl,
            String correlationId) {
        return stageAuthorizeRequest(
                clientId, redirectUri, responseType, scope, state, aud, launchToken,
                codeChallenge, codeChallengeMethod, requestBaseUrl, correlationId, null, null);
    }

    /**
     * Validates an incoming {@code GET|POST /fhir/r4/smart/authorize} EHR-launch request,
     * verifies the active clinician session matches the launch owner before staging or auditing
     * success, and stages at most one opaque consent handle per launch context.
     *
     * <p>Deliberately non-{@code @Transactional}: DB reads run in a short read-only transaction
     * and PHIPA audit persistence runs strictly after the read connection is released.</p>
     */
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
            String requestBaseUrl,
            String correlationId,
            Integer expectedSecurityNo,
            String expectedProviderNo) {
        return stageAuthorizeRequest(clientId, redirectUri, responseType, scope, state, aud, launchToken,
                codeChallenge, codeChallengeMethod, requestBaseUrl, correlationId, expectedSecurityNo,
                expectedProviderNo, null);
    }

    /** Stage the authenticated launch, retaining an optional OpenID nonce only until its code is exchanged. */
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
            String requestBaseUrl,
            String correlationId,
            Integer expectedSecurityNo,
            String expectedProviderNo,
            String nonce) {
        List<SmartAuditService.AuditEntry> pendingAudits = new ArrayList<>();
        try {
            return executeInTransaction(true, () -> {
                SmartPlatformConfig config = requireEnabledSmartConfig();
                String expectedAud = resolveFhirBaseUrl(config, requestBaseUrl);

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

                RegisteredCallback callback = clientOfCallback(clientId, redirectUri);
                SmartClient client = callback.client();

                List<SmartScopeParser.ParsedScope> validatedScopes =
                        SmartScopeParser.validateAgainstAllowlist(scope, client.getAllowedScopes());
                if (validatedScopes.stream().anyMatch(s -> "system".equals(s.context()))) {
                    throw new SmartProtocolException(400, "invalid_scope", "System scopes are not supported for EHR launch");
                }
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
                if (launchCtx.getClientId() != null && !launchCtx.getClientId().isBlank()
                        && !launchCtx.getClientId().equals(client.getClientId())) {
                    queueAudit(pendingAudits, launchCtx.getProviderNo(), launchCtx.getDemographicNo(),
                            OP_AUTHORIZE_STAGE, clientId, OUTCOME_DENIED, correlationId, "LAUNCH_CLIENT_MISMATCH");
                    throw new SmartProtocolException(400, "unauthorized_client", "Launch handle is bound to another SMART client");
                }
                if ((expectedSecurityNo != null && !Objects.equals(expectedSecurityNo, launchCtx.getSecurityNo()))
                        || (expectedProviderNo != null && !Objects.equals(expectedProviderNo, launchCtx.getProviderNo()))) {
                    queueAudit(pendingAudits, expectedProviderNo, launchCtx.getDemographicNo(),
                            OP_AUTHORIZE_STAGE, clientId, OUTCOME_DENIED, correlationId, "LAUNCH_OWNER_MISMATCH");
                    throw new SmartProtocolException(
                            403, ERR_ACCESS_DENIED, "Launch handle does not belong to the active clinician session");
                }

                boolean isDirectOneId = launchCtx.getOneIdBrowserGrantId() != null
                        || SmartLaunchContext.AUTH_METHOD_ONEID_DIRECT.equals(launchCtx.getAuthMethod());
                if (isDirectOneId && SmartScopeParser.containsScope(canonicalScope, SCOPE_OFFLINE_ACCESS)) {
                    queueAudit(pendingAudits, launchCtx.getProviderNo(), launchCtx.getDemographicNo(),
                            OP_AUTHORIZE_STAGE, clientId, OUTCOME_DENIED, correlationId,
                            "OFFLINE_ACCESS_FORBIDDEN_ON_DIRECT_ONEID");
                    throw new SmartProtocolException(
                            400, "invalid_scope", "offline_access is not permitted on Direct ONE ID sessions");
                }
                if (isDirectOneId) {
                    if (launchCtx.getOneIdBrowserGrantId() == null) {
                        queueAudit(pendingAudits, launchCtx.getProviderNo(), launchCtx.getDemographicNo(),
                                OP_AUTHORIZE_STAGE, clientId, OUTCOME_DENIED, correlationId,
                                REASON_ONEID_GRANT_MISSING);
                        throw new SmartProtocolException(401, "login_required", "Direct ONE ID session grant is missing");
                    }
                    SmartDirectOneIdVerifier.VerificationResult check =
                            directOneIdVerifier.verify(launchCtx.getOneIdBrowserGrantId());
                    if (!check.valid()) {
                        queueAudit(pendingAudits, launchCtx.getProviderNo(), launchCtx.getDemographicNo(),
                                OP_AUTHORIZE_STAGE, clientId, OUTCOME_DENIED, correlationId, check.refusalReason());
                        throw new SmartProtocolException(401, "login_required", "Direct ONE ID session is no longer active");
                    }
                } else if (!isNativeAccountLive(launchCtx.getSecurityNo(), launchCtx.getProviderNo())) {
                    queueAudit(pendingAudits, launchCtx.getProviderNo(), launchCtx.getDemographicNo(),
                            OP_AUTHORIZE_STAGE, clientId, OUTCOME_DENIED, correlationId, REASON_ACCOUNT_NOT_LIVE);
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
                        callback.redirectUri(),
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
                if (staged.launchContextId() == null) {
                    pendingConsents.put(handle, staged);
                } else {
                    // Publish before releasing the per-launch update. A concurrent replacement must
                    // always be able to invalidate the entry indexed by the preceding request.
                    activeHandleByLaunchId.asMap().compute(staged.launchContextId(), (id, previousHandle) -> {
                        if (previousHandle != null) {
                            pendingConsents.invalidate(previousHandle);
                        }
                        pendingConsents.put(handle, staged);
                        return handle;
                    });
                }
                queueAudit(pendingAudits, launchCtx.getProviderNo(), launchCtx.getDemographicNo(),
                        OP_AUTHORIZE_STAGE, clientId, OUTCOME_SUCCESS, correlationId, null);
                return staged;
            });
        } finally {
            flushPendingAudits(pendingAudits);
        }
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
        // The bounded caches can evict different entries. Never render a displaced handle,
        // even when the launch index discarded its mapping before the next staging request.
        if (staged == null || !clock.instant().isBefore(staged.expiresAt())
                || (staged.launchContextId() != null
                        && !handle.equals(activeHandleByLaunchId.getIfPresent(staged.launchContextId())))) {
            pendingConsents.invalidate(handle);
            if (staged != null && staged.launchContextId() != null) {
                activeHandleByLaunchId.asMap().remove(staged.launchContextId(), handle);
            }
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
        if (staged != null && staged.launchContextId() != null
                && !activeHandleByLaunchId.asMap().remove(staged.launchContextId(), handle)) {
            return Optional.empty();
        }
        return Optional.ofNullable(staged);
    }

    /**
     * Abandons a staged consent request denied during {@code GET /smart/consent}, consuming the
     * underlying launch handle when the active clinician matches the launch owner so a failing
     * launch cannot be replayed indefinitely, and recording a PHIPA denial audit outside any TX.
     */
    public void denyPendingConsentOnGet(
            String handle,
            LoggedInInfo staff,
            boolean sameClinician,
            String denialReason,
            String correlationId) {
        PendingConsent staged = abandonPendingConsent(handle).orElse(null);
        if (staged == null) {
            return;
        }
        Instant now = clock.instant();
        if (sameClinician && staged.launchContextId() != null) {
            executeInTransaction(false, () -> launchContextDao.consumeAtomically(staged.launchContextId(), now));
        }
        String actorProviderNo = staff != null ? staff.getLoggedInProviderNo() : null;
        recordAudit(actorProviderNo, staged.demographicNo(), OP_CONSENT_DECISION,
                staged.clientId(), OUTCOME_DENIED, correlationId, denialReason);
    }

    /**
     * Processes a clinician's approve/deny consent submission at {@code POST /smart/consent},
     * verifying clinician identity, #3903 patient-chart authorization, live client configuration,
     * single-use launch consumption on both approval and denial, and issuing a single-use
     * authorization code (&lt;= 60s TTL).
     */
    public ConsentOutcome decideConsent(
            String handle,
            LoggedInInfo staff,
            boolean approved,
            String correlationId) {
        return decideConsent(handle, staff, approved, null, correlationId);
    }

    /**
     * Processes a clinician's approve/deny consent submission at {@code POST /smart/consent} with an
     * optional explicit denial category (e.g., {@code ASSURANCE_UNVERIFIED}).
     *
     * <p>Deliberately non-{@code @Transactional}: DB mutations execute in a short write transaction
     * holding {@code PESSIMISTIC_READ} on the singleton SMART config row (serializing with global
     * {@code revokeAll}), while denial audits and post-rollback launch consumption execute strictly
     * after releasing the write connection to avoid nested {@code REQUIRES_NEW} pool deadlocks.</p>
     */
    public ConsentOutcome decideConsent(
            String handle,
            LoggedInInfo staff,
            boolean approved,
            String explicitDenialReason,
            String correlationId) {
        PendingConsent staged = abandonPendingConsent(handle).orElse(null);
        Instant now = clock.instant();
        if (staged == null || !now.isBefore(staged.expiresAt())) {
            throw new SmartProtocolException(400, ERR_INVALID_REQUEST, "Consent request expired or not found");
        }
        if (staff == null || staff.getLoggedInSecurity() == null || staff.getLoggedInProviderNo() == null) {
            throw new SmartProtocolException(403, ERR_ACCESS_DENIED, "Authenticated clinician required");
        }
        List<SmartAuditService.AuditEntry> pendingAudits = new ArrayList<>();
        Long[] launchToConsumeAfterRollback = new Long[1];
        try {
            return executeInTransaction(false, () -> {
                Optional<SmartPlatformConfig> lockedConfig = configDao.findSingletonForReadLock();
                if (lockedConfig.isPresent() && !lockedConfig.get().isSmartEnabled()) {
                    throw new SmartProtocolException(
                            404, ERR_NOT_FOUND, "SMART-on-FHIR authorization server is disabled");
                }
                boolean identityMatches = Objects.equals(staff.getLoggedInSecurity().getSecurityNo(), staged.securityNo())
                        && Objects.equals(staff.getLoggedInProviderNo(), staged.providerNo());
                boolean chartAuthorized = identityMatches && SmartPrivileges.hasLaunchChartAccess(
                        securityInfoManager, caseManagementManager, demographicDao, demographicMergedDao,
                        staff, staged.demographicNo());

                // Re-verify client enablement and registered redirect_uri under PESSIMISTIC_READ
                // BEFORE emitting any callback redirect (approval or denial).
                SmartClient liveClient = findEnabledClientWithReadLock(staged.clientId()).orElse(null);
                boolean liveCallbackAllowed = liveClient != null
                        && parseRedirectUris(liveClient.getRedirectUrisJson()).contains(staged.redirectUri());

                if (!approved || !chartAuthorized) {
                    if (!liveCallbackAllowed) {
                        if (identityMatches && staged.launchContextId() != null) {
                            launchToConsumeAfterRollback[0] = staged.launchContextId();
                        }
                        queueAudit(pendingAudits, staff.getLoggedInProviderNo(), staged.demographicNo(),
                                OP_CONSENT_DECISION, staged.clientId(), OUTCOME_DENIED, correlationId,
                                REASON_CLIENT_CONFIG_CHANGED);
                        throw new SmartProtocolException(
                                400, "unauthorized_client", "SMART client or redirect_uri is no longer enabled");
                    }
                    if (identityMatches && staged.launchContextId() != null) {
                        // Consume the launch handle on denial as well to prevent consent-fatigue replay loops.
                        launchContextDao.consumeAtomically(staged.launchContextId(), now);
                    }
                    String denialReason = !identityMatches ? "SESSION_MISMATCH"
                            : (!chartAuthorized ? "CHART_ACCESS_DENIED"
                                    : (explicitDenialReason != null && !explicitDenialReason.isBlank()
                                            ? explicitDenialReason : "USER_DENIED"));
                    queueAudit(pendingAudits, staff.getLoggedInProviderNo(), staged.demographicNo(),
                            OP_CONSENT_DECISION, staged.clientId(), OUTCOME_DENIED, correlationId, denialReason);
                    return new ConsentOutcome(staged.redirectUri(), staged.state(), null, ERR_ACCESS_DENIED);
                }

                if (!liveCallbackAllowed) {
                    if (staged.launchContextId() != null) {
                        launchToConsumeAfterRollback[0] = staged.launchContextId();
                    }
                    queueAudit(pendingAudits, staff.getLoggedInProviderNo(), staged.demographicNo(),
                            OP_CONSENT_DECISION, staged.clientId(), OUTCOME_DENIED, correlationId,
                            REASON_CLIENT_CONFIG_CHANGED);
                    throw new SmartProtocolException(
                            400, "unauthorized_client", "SMART client or redirect_uri is no longer enabled");
                }
                if (!areScopesWithinClientAllowlist(staged.grantedScopes(), liveClient.getAllowedScopes())) {
                    if (staged.launchContextId() != null) {
                        launchContextDao.consumeAtomically(staged.launchContextId(), now);
                    }
                    queueAudit(pendingAudits, staff.getLoggedInProviderNo(), staged.demographicNo(),
                            OP_CONSENT_DECISION, staged.clientId(), OUTCOME_DENIED, correlationId,
                            REASON_CLIENT_CONFIG_CHANGED);
                    return new ConsentOutcome(staged.redirectUri(), staged.state(), null, ERR_ACCESS_DENIED);
                }

                boolean isDirectOneId = staged.oneIdBrowserGrantId() != null
                        || SmartLaunchContext.AUTH_METHOD_ONEID_DIRECT.equals(staged.authMethod());
                if (isDirectOneId) {
                    if (staged.oneIdBrowserGrantId() == null) {
                        queueAudit(pendingAudits, staff.getLoggedInProviderNo(), staged.demographicNo(),
                                OP_CONSENT_DECISION, staged.clientId(), OUTCOME_DENIED, correlationId,
                                REASON_ONEID_GRANT_MISSING);
                        return new ConsentOutcome(staged.redirectUri(), staged.state(), null, ERR_ACCESS_DENIED);
                    }
                    SmartDirectOneIdVerifier.VerificationResult check =
                            directOneIdVerifier.verify(staged.oneIdBrowserGrantId());
                    if (!check.valid()) {
                        queueAudit(pendingAudits, staff.getLoggedInProviderNo(), staged.demographicNo(),
                                OP_CONSENT_DECISION, staged.clientId(), OUTCOME_DENIED, correlationId,
                                check.refusalReason());
                        return new ConsentOutcome(staged.redirectUri(), staged.state(), null, ERR_ACCESS_DENIED);
                    }
                } else if (!isNativeAccountLive(staged.securityNo(), staged.providerNo())) {
                    queueAudit(pendingAudits, staff.getLoggedInProviderNo(), staged.demographicNo(),
                            OP_CONSENT_DECISION, staged.clientId(), OUTCOME_DENIED, correlationId,
                            REASON_ACCOUNT_NOT_LIVE);
                    return new ConsentOutcome(staged.redirectUri(), staged.state(), null, ERR_ACCESS_DENIED);
                }

                int consumed = launchContextDao.consumeAtomically(staged.launchContextId(), now);
                if (consumed != 1) {
                    queueAudit(pendingAudits, staff.getLoggedInProviderNo(), staged.demographicNo(),
                            OP_CONSENT_DECISION, staged.clientId(), OUTCOME_DENIED, correlationId,
                            "LAUNCH_ALREADY_CONSUMED");
                    return new ConsentOutcome(staged.redirectUri(), staged.state(), null, ERR_ACCESS_DENIED);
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
                auth.setRedirectUri(staged.redirectUri());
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
                SmartSessionBinding binding = SmartSessionBinding.forSession(staff.getSession());
                binding.trackGrant(auth.getGrantId());
                grantSessions.put(auth.getGrantId(), binding);

                recordSuccessAudit(staged.providerNo(), staged.demographicNo(), "SMART_AUTHZ_CODE_ISSUED",
                        staged.clientId(), correlationId);
                return new ConsentOutcome(staged.redirectUri(), staged.state(), rawCode, null);
            });
        } finally {
            if (launchToConsumeAfterRollback[0] != null) {
                Long launchId = launchToConsumeAfterRollback[0];
                executeInTransaction(false, () -> launchContextDao.consumeAtomically(launchId, now));
            }
            flushPendingAudits(pendingAudits);
        }
    }

    private Optional<SmartClient> findEnabledClientWithReadLock(String clientId) {
        Optional<SmartClient> locked = clientDao.findByClientIdWithLock(clientId, LockModeType.PESSIMISTIC_READ);
        Optional<SmartClient> resolved = locked.isPresent() ? locked : clientDao.findByClientId(clientId);
        return resolved.filter(SmartClient::isEnabled);
    }

    /**
     * Handles {@code POST /fhir/r4/smart/token} for {@code authorization_code} and
     * {@code refresh_token} grants.
     *
     * <p>Deliberately non-{@code @Transactional}: client authentication (including any outbound
     * remote {@code jwks_uri} fetch) runs strictly outside database transactions, single-use
     * code/refresh consumption executes via {@code REQUIRES_NEW} strictly between short transactions
     * (never nested inside an active DB transaction), and Phase 3 holds {@code PESSIMISTIC_READ} on
     * the singleton SMART config row so concurrent global revocations serialize without AB-BA
     * deadlocks.</p>
     */
    public Map<String, Object> exchangeToken(TokenRequest request, String correlationId) {
        // Phase 1 (short read-only DB TX): load enabled config + client metadata.
        ClientAuthCandidate candidate = executeInTransaction(true, () -> loadClientAuthCandidate(request));

        // Phase 2 (no DB TX): cryptographic client verification & any remote JWKS HTTPS fetch.
        verifyClientCredentialsOutsideTx(candidate, request);

        try {
            // Phase 2.5a (short read-only DB TX): validate grant preconditions BEFORE claiming code/refresh.
            GrantPrecheck precheck = executeInTransaction(true, () -> precheckGrantForClaim(candidate, request, correlationId));

            // Phase 2.5b (no outer TX -> single REQUIRES_NEW connection): atomically claim single-use token.
            if (precheck.authorizationCodeGrant()) {
                int claimed = replayProtectionService.consumeCodeAtomically(precheck.auth().getId(), precheck.now());
                if (claimed != 1) {
                    throw new PostRollbackRevocationException(
                            precheck.auth(), candidate.client().getClientId(), OP_TOKEN_EXCHANGE, correlationId,
                            "AUTH_CODE_REPLAY", "Authorization code already consumed", precheck.now());
                }
            } else {
                int rotated = replayProtectionService.consumeRefreshAtomically(precheck.auth().getId(), precheck.now());
                if (rotated != 1) {
                    throw new PostRollbackRevocationException(
                            precheck.auth(), candidate.client().getClientId(), "SMART_REFRESH_ROTATE", correlationId,
                            "REFRESH_TOKEN_REUSE", "Refresh token already rotated", precheck.now());
                }
            }

            // Phase 3 (short read-write DB TX, ZERO nested REQUIRES_NEW calls inside):
            // re-check live config under PESSIMISTIC_READ (serializes with revokeAll) and activate grant.
            return executeInTransaction(false, () -> {
                SmartPlatformConfig liveConfig = requireEnabledSmartConfigWithReadLock();
                String liveBaseUrl = resolveFhirBaseUrl(liveConfig, request.requestBaseUrl());
                if (!candidate.fhirBaseUrl().equals(liveBaseUrl)) {
                    throw new PostRollbackRevocationException(
                            precheck.auth(), candidate.client().getClientId(), OP_TOKEN_EXCHANGE, correlationId,
                            "SMART_ISSUER_CHANGED", "SMART issuer changed during token exchange", precheck.now(),
                            401, ERR_INVALID_CLIENT);
                }
                SmartClient liveClient = findEnabledClientWithReadLock(candidate.client().getClientId())
                        .orElseThrow(() -> new PostRollbackRevocationException(
                                precheck.auth(), candidate.client().getClientId(), OP_TOKEN_EXCHANGE, correlationId,
                                REASON_CLIENT_CONFIG_CHANGED, "Unknown SMART client", precheck.now(),
                                401, ERR_INVALID_CLIENT));
                if (!sameClientCredentials(candidate.client(), liveClient)) {
                    throw new PostRollbackRevocationException(
                            precheck.auth(), candidate.client().getClientId(), OP_TOKEN_EXCHANGE, correlationId,
                            REASON_CLIENT_CONFIG_CHANGED, "SMART client credentials changed during authentication",
                            precheck.now(), 401, ERR_INVALID_CLIENT);
                }
                if (precheck.authorizationCodeGrant()) {
                    return activateAuthorizationCodeGrant(liveBaseUrl, liveClient, precheck, correlationId);
                }
                return completeRefreshTokenGrant(liveBaseUrl, liveClient, precheck, correlationId);
            });
        } catch (PostRollbackRevocationException revoke) {
            // Outer TX has rolled back and released all InnoDB locks; safe to revoke family in REQUIRES_NEW.
            replayProtectionService.revokeGrantAndFamily(
                    revoke.grantId, revoke.refreshFamilyId, revoke.reason, revoke.now);
            recordAudit(revoke.providerNo, revoke.demographicNo, revoke.operation,
                    revoke.clientId, OUTCOME_DENIED, revoke.correlationId, revoke.reason);
            throw new SmartProtocolException(revoke.httpStatus, revoke.errorCode, revoke.publicMessage);
        }
    }

    private GrantPrecheck precheckGrantForClaim(
            ClientAuthCandidate candidate, TokenRequest request, String correlationId) {
        SmartPlatformConfig liveConfig = requireEnabledSmartConfig();
        String liveBaseUrl = resolveFhirBaseUrl(liveConfig, request.requestBaseUrl());
        if (!candidate.fhirBaseUrl().equals(liveBaseUrl)) {
            throw new SmartProtocolException(401, ERR_INVALID_CLIENT, "SMART issuer changed during authentication");
        }
        SmartClient liveClient = clientDao.findByClientId(candidate.client().getClientId())
                .filter(SmartClient::isEnabled)
                .orElseThrow(() -> new SmartProtocolException(401, ERR_INVALID_CLIENT, "Unknown SMART client"));
        if (!sameClientCredentials(candidate.client(), liveClient)) {
            throw new SmartProtocolException(
                    401, ERR_INVALID_CLIENT, "SMART client credentials changed during authentication");
        }
        if ("authorization_code".equals(request.grantType())) {
            return precheckAuthorizationCodeGrant(liveConfig, liveClient, request, correlationId);
        }
        if ("refresh_token".equals(request.grantType())) {
            return precheckRefreshTokenGrant(liveConfig, liveClient, request, correlationId);
        }
        throw new SmartProtocolException(400, "unsupported_grant_type", "Unsupported grant_type");
    }

    private static boolean sameClientCredentials(SmartClient before, SmartClient after) {
        return Objects.equals(before.getRedirectUrisJson(), after.getRedirectUrisJson())
                && Objects.equals(before.getAllowedScopes(), after.getAllowedScopes())
                && Objects.equals(before.getAuthMethod(), after.getAuthMethod())
                && Objects.equals(before.getClientSecretHash(), after.getClientSecretHash())
                && Objects.equals(before.getJwksUri(), after.getJwksUri())
                && Objects.equals(before.getJwksJson(), after.getJwksJson());
    }

    private <T> T executeInTransaction(boolean readOnly, Supplier<T> action) {
        if (transactionManager == null) {
            return action.get();
        }
        TransactionTemplate template = new TransactionTemplate(transactionManager);
        template.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        template.setReadOnly(readOnly);
        return template.execute(status -> action.get());
    }

    /**
     * Authenticates a Bearer access token on {@code /fhir/r4/**}, executing the full Direct ONE ID
     * live validation predicate whenever the SMART grant is ONE ID-backed, re-validating granted
     * scopes against the client's current allowlist, and verifying {@link AccountLivenessResolver}
     * for native-MFA grants.
     *
     * <p>Deliberately non-{@code @Transactional}: DB reads execute in a short read-only transaction
     * and any denial audit persists strictly after releasing that read connection.</p>
     *
     * @param rawAccessToken String presented Bearer token
     * @param correlationId  String request correlation id
     * @return SmartPrincipal authenticated SMART grant principal
     */
    public SmartPrincipal authenticateBearerToken(String rawAccessToken, String correlationId) {
        List<SmartAuditService.AuditEntry> pendingAudits = new ArrayList<>();
        try {
            return executeInTransaction(true, () -> {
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
                if (!areScopesWithinClientAllowlist(auth.getGrantedScopes(), client.getAllowedScopes())) {
                    queueAudit(pendingAudits, auth.getProviderNo(), auth.getDemographicNo(), OP_BEARER_AUTH,
                            auth.getClientId(), OUTCOME_DENIED, correlationId, REASON_CLIENT_CONFIG_CHANGED);
                    throw new SmartProtocolException(
                            401, ERR_INVALID_TOKEN, "Granted scopes are no longer permitted for client");
                }
                boolean isDirectOneId = auth.getOneIdBrowserGrantId() != null
                        || SmartLaunchContext.AUTH_METHOD_ONEID_DIRECT.equals(auth.getAuthMethod());
                if (isDirectOneId) {
                    if (auth.getOneIdBrowserGrantId() == null) {
                        queueAudit(pendingAudits, auth.getProviderNo(), auth.getDemographicNo(), OP_BEARER_AUTH,
                                auth.getClientId(), OUTCOME_DENIED, correlationId, REASON_ONEID_GRANT_MISSING);
                        throw new SmartProtocolException(
                                401, ERR_INVALID_TOKEN, "Bound Direct ONE ID grant is missing");
                    }
                    SmartDirectOneIdVerifier.VerificationResult oneIdCheck =
                            directOneIdVerifier.verify(auth.getOneIdBrowserGrantId());
                    if (!oneIdCheck.valid()) {
                        queueAudit(pendingAudits, auth.getProviderNo(), auth.getDemographicNo(), OP_BEARER_AUTH,
                                auth.getClientId(), OUTCOME_DENIED, correlationId, oneIdCheck.refusalReason());
                        throw new SmartProtocolException(
                                401, ERR_INVALID_TOKEN, "Bound Direct ONE ID grant is no longer active");
                    }
                } else if (!isNativeAccountLive(auth.getSecurityNo(), auth.getProviderNo())) {
                    queueAudit(pendingAudits, auth.getProviderNo(), auth.getDemographicNo(), OP_BEARER_AUTH,
                            auth.getClientId(), OUTCOME_DENIED, correlationId, REASON_ACCOUNT_NOT_LIVE);
                    throw new SmartProtocolException(401, ERR_INVALID_TOKEN, "Clinician account is no longer active");
                }
                // An issued offline family survives logout, even after a narrower refresh scope.
                if ((isDirectOneId || auth.getRefreshFamilyId() == null) && !hasLiveSession(auth)) {
                    queueAudit(pendingAudits, auth.getProviderNo(), auth.getDemographicNo(), OP_BEARER_AUTH,
                            auth.getClientId(), OUTCOME_DENIED, correlationId, REASON_SESSION_ENDED);
                    throw new SmartProtocolException(401, ERR_INVALID_TOKEN, "Clinician session ended");
                }
                return new SmartPrincipal(
                        auth.getGrantId(),
                        auth.getClientId(),
                        auth.getProviderNo(),
                        auth.getSecurityNo(),
                        auth.getDemographicNo(),
                        auth.getEncounterId(),
                        auth.getServiceRequestId(),
                        Objects.requireNonNullElse(carriedText(rawAccessToken), auth.getGrantedScopes()),
                        auth.getOneIdBrowserGrantId(),
                        auth.getAuthMethod());
            });
        } finally {
            flushPendingAudits(pendingAudits);
        }
    }

    private boolean hasLiveSession(SmartAuthorization auth) {
        SmartSessionBinding lifetime = auth.getGrantId() == null ? null : grantSessions.getIfPresent(auth.getGrantId());
        return lifetime != null && lifetime.isLive();
    }

    private GrantPrecheck precheckAuthorizationCodeGrant(
            SmartPlatformConfig config,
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
            throw new PostRollbackRevocationException(
                    auth, client.getClientId(), OP_TOKEN_EXCHANGE, correlationId,
                    "AUTH_CODE_REPLAY", "Authorization code replay detected", now);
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

        if (!parseRedirectUris(client.getRedirectUrisJson()).contains(auth.getRedirectUri())
                || !areScopesWithinClientAllowlist(auth.getGrantedScopes(), client.getAllowedScopes())) {
            throw new PostRollbackRevocationException(
                    auth, client.getClientId(), OP_TOKEN_EXCHANGE, correlationId,
                    REASON_CLIENT_CONFIG_CHANGED, "Client configuration no longer permits grant", now);
        }

        boolean isDirectOneId = auth.getOneIdBrowserGrantId() != null
                || SmartLaunchContext.AUTH_METHOD_ONEID_DIRECT.equals(auth.getAuthMethod());
        boolean requestsOffline = SmartScopeParser.containsScope(auth.getGrantedScopes(), SCOPE_OFFLINE_ACCESS);
        if (isDirectOneId && requestsOffline) {
            throw new PostRollbackRevocationException(
                    auth, client.getClientId(), OP_TOKEN_EXCHANGE, correlationId,
                    "OFFLINE_ACCESS_FORBIDDEN", "offline_access is forbidden on Direct ONE ID sessions", now);
        }

        Instant cap = null;
        if (isDirectOneId) {
            if (auth.getOneIdBrowserGrantId() == null) {
                throw new PostRollbackRevocationException(
                        auth, client.getClientId(), OP_TOKEN_EXCHANGE, correlationId,
                        REASON_ONEID_GRANT_MISSING, "Direct ONE ID grant is missing", now);
            }
            SmartDirectOneIdVerifier.VerificationResult oneIdCheck =
                    directOneIdVerifier.verify(auth.getOneIdBrowserGrantId());
            if (!oneIdCheck.valid()) {
                throw new PostRollbackRevocationException(
                        auth, client.getClientId(), OP_TOKEN_EXCHANGE, correlationId,
                        oneIdCheck.refusalReason(), "Direct ONE ID grant is no longer active", now);
            }
            cap = oneIdCheck.lifetimeCap();
        } else if (!isNativeAccountLive(auth.getSecurityNo(), auth.getProviderNo())) {
            throw new PostRollbackRevocationException(
                    auth, client.getClientId(), OP_TOKEN_EXCHANGE, correlationId,
                    REASON_ACCOUNT_NOT_LIVE, "Clinician account is no longer active", now);
        }

        long accessTtlSec = boundedTtl(config.getAccessTokenTtlSeconds(), 60, MAX_ACCESS_TOKEN_SECONDS);
        long refreshTtlSec = boundedTtl(config.getRefreshTokenTtlSeconds(), 300, 86400);
        Instant accessExp = capExpiry(now.plusSeconds(accessTtlSec), cap);
        Instant grantExp = requestsOffline
                ? capExpiry(now.plusSeconds(refreshTtlSec), cap)
                : accessExp;
        if (!accessExp.isAfter(now)) {
            throw new PostRollbackRevocationException(
                    auth, client.getClientId(), OP_TOKEN_EXCHANGE, correlationId,
                    "ONEID_GRANT_EXPIRED", "Bound session lifetime exhausted", now);
        }

        if (!hasLiveSession(auth)) {
            throw new PostRollbackRevocationException(
                    auth, client.getClientId(), OP_TOKEN_EXCHANGE, correlationId,
                    REASON_SESSION_ENDED, "Clinician session ended", now);
        }
        String idToken = issueIdToken(auth, auth.getGrantedScopes(), carriedText(request.code()),
                resolveFhirBaseUrl(config, request.requestBaseUrl()), now, accessExp);
        return new GrantPrecheck(true, auth, now, accessExp, grantExp, requestsOffline, auth.getGrantedScopes(), idToken);
    }

    private Map<String, Object> activateAuthorizationCodeGrant(
            String fhirBaseUrl,
            SmartClient client,
            GrantPrecheck precheck,
            String correlationId) {
        SmartAuthorization auth = precheck.auth();
        Instant now = precheck.now();
        String rawAccessToken = SmartSecretHasher.generateOpaqueToken();
        String rawRefreshToken = precheck.requestsOffline() ? SmartSecretHasher.generateOpaqueToken() : null;
        String refreshFamilyId = precheck.requestsOffline() ? UUID.randomUUID().toString() : null;
        String accessTokenHash = SmartSecretHasher.sha256Hex(rawAccessToken);
        String refreshTokenHash = rawRefreshToken != null ? SmartSecretHasher.sha256Hex(rawRefreshToken) : null;

        // Atomic CAS activation prevents a lost-update race from resurrecting a concurrently revoked grant.
        int activated = authorizationDao.activateConsumedCodeAtomically(
                auth.getId(),
                accessTokenHash,
                precheck.accessExp(),
                refreshTokenHash,
                refreshFamilyId,
                precheck.grantExp(),
                now);
        if (activated != 1) {
            throw new PostRollbackRevocationException(
                    auth, client.getClientId(), OP_TOKEN_EXCHANGE, correlationId,
                    "CONCURRENT_REVOCATION", "Authorization grant was concurrently revoked", now);
        }

        recordSuccessAudit(auth.getProviderNo(), auth.getDemographicNo(), "SMART_TOKEN_ISSUED",
                client.getClientId(), correlationId);
        return buildTokenResponse(auth, precheck.effectiveScopes(), precheck.idToken(),
                rawAccessToken, rawRefreshToken, now, precheck.accessExp());
    }

    private GrantPrecheck precheckRefreshTokenGrant(
            SmartPlatformConfig config,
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
            throw new PostRollbackRevocationException(
                    prior, client.getClientId(), "SMART_REFRESH_ROTATE", correlationId,
                    "OFFLINE_ACCESS_FORBIDDEN", "Refresh tokens are forbidden on Direct ONE ID grants", now);
        }

        if (prior.getRefreshConsumedAt() != null
                || !SmartAuthorization.STATUS_ACTIVE.equals(prior.getStatus())) {
            throw new PostRollbackRevocationException(
                    prior, client.getClientId(), "SMART_REFRESH_ROTATE", correlationId,
                    "REFRESH_TOKEN_REUSE", "Refresh token reuse detected; family revoked", now);
        }

        if (!now.isBefore(prior.getExpiresAt())) {
            throw new SmartProtocolException(400, ERR_INVALID_GRANT, "Refresh token expired");
        }

        // RFC 6749 §6: optional scope parameter may narrow granted scopes, never escalate them.
        String effectiveScopes = prior.getGrantedScopes();
        if (request.scope() != null && !request.scope().isBlank()) {
            if (!SmartScopeParser.covers(prior.getGrantedScopes(), request.scope())) {
                throw new SmartProtocolException(400, "invalid_scope", "Requested scope exceeds approved scopes");
            }
            List<SmartScopeParser.ParsedScope> narrowed = SmartScopeParser.parse(request.scope());
            effectiveScopes = SmartScopeParser.format(narrowed);
        }
        if (!parseRedirectUris(client.getRedirectUrisJson()).contains(prior.getRedirectUri())
                || !SmartScopeParser.containsScope(client.getAllowedScopes(), SCOPE_OFFLINE_ACCESS)
                || !areScopesWithinClientAllowlist(effectiveScopes, client.getAllowedScopes())) {
            throw new PostRollbackRevocationException(
                    prior, client.getClientId(), "SMART_REFRESH_ROTATE", correlationId,
                    REASON_CLIENT_CONFIG_CHANGED, "Client scopes no longer permit refresh grant", now);
        }

        if (!isNativeAccountLive(prior.getSecurityNo(), prior.getProviderNo())) {
            throw new PostRollbackRevocationException(
                    prior, client.getClientId(), "SMART_REFRESH_ROTATE", correlationId,
                    REASON_ACCOUNT_NOT_LIVE, "Clinician account is no longer active", now);
        }

        long accessTtlSec = boundedTtl(config.getAccessTokenTtlSeconds(), 60, MAX_ACCESS_TOKEN_SECONDS);
        Instant accessExp = capExpiry(now.plusSeconds(accessTtlSec), prior.getExpiresAt());
        // A narrower access token does not change the original grant or extend its expiry (RFC 6749 §6).
        String idToken = issueIdToken(prior, effectiveScopes, null,
                resolveFhirBaseUrl(config, request.requestBaseUrl()), now, accessExp);
        return new GrantPrecheck(false, prior, now, accessExp, prior.getExpiresAt(), true, effectiveScopes, idToken);
    }

    private Map<String, Object> completeRefreshTokenGrant(
            String fhirBaseUrl,
            SmartClient client,
            GrantPrecheck precheck,
            String correlationId) {
        SmartAuthorization prior = precheck.auth();
        Instant now = precheck.now();
        Instant accessExp = precheck.accessExp();
        String newAccessToken = newToken(prior.getGrantedScopes().equals(precheck.effectiveScopes())
                ? null : precheck.effectiveScopes());
        String newRefreshToken = precheck.requestsOffline() ? SmartSecretHasher.generateOpaqueToken() : null;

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
        next.setRefreshTokenHash(newRefreshToken != null ? SmartSecretHasher.sha256Hex(newRefreshToken) : null);
        next.setRefreshFamilyId(prior.getRefreshFamilyId());
        next.setStatus(SmartAuthorization.STATUS_ACTIVE);
        next.setExpiresAt(precheck.grantExp());
        next.setCreatedAt(now);
        next.setLastUpdateUser(prior.getProviderNo());
        next.setLastUpdateDate(now);

        // Persist and flush `next` (status = ACTIVE) BEFORE locking `prior` (status = ROTATED) while
        // holding PESSIMISTIC_READ on the singleton config row so concurrent global revocations
        // serialize cleanly without InnoDB AB-BA deadlocks.
        authorizationDao.persist(next);
        authorizationDao.flush();

        int stillRotated = authorizationDao.confirmRotatedNotRevokedAtomically(prior.getId(), now);
        if (stillRotated != 1 || !isNativeAccountLive(prior.getSecurityNo(), prior.getProviderNo())) {
            throw new PostRollbackRevocationException(
                    prior, client.getClientId(), "SMART_REFRESH_ROTATE", correlationId,
                    "CONCURRENT_REVOCATION", "Refresh grant was concurrently revoked", now);
        }

        recordSuccessAudit(prior.getProviderNo(), prior.getDemographicNo(), "SMART_REFRESH_ROTATED",
                client.getClientId(), correlationId);
        return buildTokenResponse(next, precheck.effectiveScopes(), precheck.idToken(),
                newAccessToken, newRefreshToken, now, accessExp);
    }

    private SmartPlatformConfig requireEnabledSmartConfigWithReadLock() {
        return configDao.findSingletonForReadLock()
                .or(configDao::findSingleton)
                .filter(SmartPlatformConfig::isSmartEnabled)
                .orElseThrow(() -> new SmartProtocolException(
                        404, ERR_NOT_FOUND, "SMART-on-FHIR authorization server is disabled"));
    }

    private static void queueAudit(
            List<SmartAuditService.AuditEntry> pendingAudits,
            String providerNo,
            Integer demographicNo,
            String op,
            String clientId,
            String outcome,
            String corrId,
            String errCat) {
        pendingAudits.add(new SmartAuditService.AuditEntry(
                providerNo, demographicNo, op, "SMART_SERVER", clientId, outcome, corrId, errCat));
    }

    private void flushPendingAudits(List<SmartAuditService.AuditEntry> pendingAudits) {
        if (auditService == null || pendingAudits == null || pendingAudits.isEmpty()) {
            return;
        }
        for (SmartAuditService.AuditEntry entry : pendingAudits) {
            auditService.record(
                    entry.providerNo(),
                    entry.demographicNo(),
                    entry.operation(),
                    entry.actorRole(),
                    entry.clientId(),
                    entry.outcome(),
                    entry.correlationId(),
                    entry.errorCategory());
        }
    }

    private ClientAuthCandidate loadClientAuthCandidate(TokenRequest request) {
        SmartPlatformConfig config = requireEnabledSmartConfig();
        String fhirBaseUrl = resolveFhirBaseUrl(config, request.requestBaseUrl());
        String tokenEndpoint = fhirBaseUrl + "/smart/token";

        boolean hasAssertion = (request.clientAssertion() != null && !request.clientAssertion().isBlank())
                || (request.clientAssertionType() != null && !request.clientAssertionType().isBlank());
        boolean hasBasicAuth = request.authorizationHeader() != null
                && request.authorizationHeader().length() > 6
                && "basic ".equals(request.authorizationHeader().substring(0, 6).toLowerCase(java.util.Locale.ROOT));
        if (hasAssertion && hasBasicAuth) {
            throw new SmartProtocolException(
                    400, ERR_INVALID_REQUEST, "Multiple client authentication methods are not allowed");
        }

        // Client-independent syntactic checks run BEFORE client lookup to eliminate 401-vs-400 oracles.
        validateTokenRequestSyntaxBeforeClientLookup(request);

        if (request.clientAssertion() != null && !request.clientAssertion().isBlank()) {
            String jwtSubject = extractJwtSubjectUnsafe(request.clientAssertion());
            String clientId = request.clientIdParam();
            if (clientId != null && !clientId.isBlank() && !clientId.equals(jwtSubject)) {
                throw new SmartProtocolException(401, ERR_INVALID_CLIENT, MSG_CLIENT_AUTH_FAILED);
            }
            String effectiveClientId = (clientId != null && !clientId.isBlank()) ? clientId : jwtSubject;
            SmartClient client = clientDao.findByClientId(effectiveClientId)
                    .filter(SmartClient::isEnabled)
                    .orElseThrow(() -> new SmartProtocolException(401, ERR_INVALID_CLIENT, MSG_CLIENT_AUTH_FAILED));
            if (!SmartClient.AUTH_PRIVATE_KEY_JWT.equals(client.getAuthMethod())) {
                throw new SmartProtocolException(401, ERR_INVALID_CLIENT, MSG_CLIENT_AUTH_FAILED);
            }
            return new ClientAuthCandidate(client, fhirBaseUrl, tokenEndpoint, true, null);
        }

        if (hasBasicAuth) {
            if (request.authorizationHeader().getBytes(StandardCharsets.UTF_8).length > MAX_BASIC_AUTH_HEADER_BYTES) {
                throw new SmartProtocolException(401, ERR_INVALID_CLIENT, MSG_CLIENT_AUTH_FAILED);
            }
            String[] pair = decodeBasicAuth(request.authorizationHeader().substring(6).trim());
            if (request.clientIdParam() != null && !request.clientIdParam().isBlank()
                    && !request.clientIdParam().equals(pair[0])) {
                throw new SmartProtocolException(401, ERR_INVALID_CLIENT, MSG_CLIENT_AUTH_FAILED);
            }
            SmartClient client = clientDao.findByClientId(pair[0])
                    .filter(SmartClient::isEnabled)
                    .orElseThrow(() -> new SmartProtocolException(401, ERR_INVALID_CLIENT, MSG_CLIENT_AUTH_FAILED));
            if (!SmartClient.AUTH_CLIENT_SECRET_BASIC.equals(client.getAuthMethod())) {
                throw new SmartProtocolException(401, ERR_INVALID_CLIENT, MSG_CLIENT_AUTH_FAILED);
            }
            return new ClientAuthCandidate(client, fhirBaseUrl, tokenEndpoint, false, pair[1]);
        }

        throw new SmartProtocolException(401, ERR_INVALID_CLIENT, MSG_CLIENT_AUTH_FAILED);
    }

    private static void validateTokenRequestSyntaxBeforeClientLookup(TokenRequest request) {
        if (!"authorization_code".equals(request.grantType())
                && !"refresh_token".equals(request.grantType())) {
            throw new SmartProtocolException(400, "unsupported_grant_type", "Unsupported grant_type");
        }
    }

    private void verifyClientCredentialsOutsideTx(ClientAuthCandidate candidate, TokenRequest request) {
        if (candidate.jwtAssertion()) {
            jwtAssertionVerifier.verify(
                    candidate.client(),
                    request.clientAssertionType(),
                    request.clientAssertion(),
                    candidate.tokenEndpoint());
            return;
        }
        if (!SmartSecretHasher.verifyClientSecret(candidate.basicSecret(), candidate.client().getClientSecretHash())) {
            throw new SmartProtocolException(401, ERR_INVALID_CLIENT, MSG_CLIENT_AUTH_FAILED);
        }
    }

    private static boolean areScopesWithinClientAllowlist(String grantedScopes, String allowedScopes) {
        if (grantedScopes == null || grantedScopes.isBlank()
                || allowedScopes == null || allowedScopes.isBlank()) {
            return false;
        }
        try {
            SmartScopeParser.validateAgainstAllowlist(grantedScopes, allowedScopes);
            return true;
        } catch (SmartProtocolException ignored) {
            return false;
        }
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

    private void recordSuccessAudit(
            String providerNo, Integer demographicNo, String op, String clientId, String corrId) {
        if (auditService != null) {
            auditService.recordSuccess(providerNo, demographicNo, op, "SMART_SERVER", clientId, corrId, null);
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

    /** RFC 6749 section 2.3.1 form-encodes each field before Base64 encoding the pair. */
    static boolean fitsBasicHeader(String clientId, String secret) {
        int bytes = URLEncoder.encode(clientId, StandardCharsets.UTF_8).length() + 1
                + URLEncoder.encode(secret, StandardCharsets.UTF_8).length();
        return "Basic ".length() + 4L * ((bytes + 2L) / 3) <= MAX_BASIC_AUTH_HEADER_BYTES;
    }

    private static String[] decodeBasicAuth(String encoded) {
        try {
            String decoded = new String(Base64.getDecoder().decode(encoded), StandardCharsets.UTF_8);
            int idx = decoded.indexOf(':');
            if (idx <= 0 || idx == decoded.length() - 1) {
                throw new SmartProtocolException(401, ERR_INVALID_CLIENT, MSG_CLIENT_AUTH_FAILED);
            }
            // RFC 6749 §2.3.1: client_id and client_secret are application/x-www-form-urlencoded before Base64.
            String clientId = URLDecoder.decode(decoded.substring(0, idx), StandardCharsets.UTF_8);
            String clientSecret = URLDecoder.decode(decoded.substring(idx + 1), StandardCharsets.UTF_8);
            return new String[] {clientId, clientSecret};
        } catch (IllegalArgumentException e) {
            throw new SmartProtocolException(401, ERR_INVALID_CLIENT, MSG_CLIENT_AUTH_FAILED);
        }
    }

    private static String extractJwtSubjectUnsafe(String compactJwt) {
        try {
            return com.nimbusds.jwt.SignedJWT.parse(compactJwt).getJWTClaimsSet().getSubject();
        } catch (Exception e) {
            throw new SmartProtocolException(401, ERR_INVALID_CLIENT, MSG_CLIENT_AUTH_FAILED);
        }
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

    static final long MAX_ACCESS_TOKEN_SECONDS = 3600;

    public static final int MAX_STATE_LENGTH = 512;

    private static final int MAX_NONCE_LENGTH = 512;

    private static final int MAX_ACCESS_TOKEN_LENGTH = 2048;

    private record RegisteredCallback(SmartClient client, String redirectUri) {
    }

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

    private static boolean asksForIdToken(String scopes) {
        return SmartScopeParser.containsScope(scopes, "openid");
    }

    private String issueIdToken(SmartAuthorization auth, String scopes, String nonce, String fhirBaseUrl,
            Instant now, Instant accessExp) {
        return asksForIdToken(scopes)
                ? idTokenIssuer.issueIdToken(
                        fhirBaseUrl, auth.getClientId(), auth.getProviderNo(),
                        SmartScopeParser.containsScope(scopes, "fhirUser"), nonce, now, accessExp)
                : null;
    }

    public static Duration maximumGrantLifetime(SmartPlatformConfig config, String grantedScopes) {
        return Duration.ofSeconds(SmartScopeParser.containsScope(grantedScopes, SCOPE_OFFLINE_ACCESS)
                ? boundedTtl(config.getRefreshTokenTtlSeconds(), 300, 86400)
                : boundedTtl(config.getAccessTokenTtlSeconds(), 60, MAX_ACCESS_TOKEN_SECONDS));
    }

    private static String newToken(String carried) {
        String random = SmartSecretHasher.generateOpaqueToken();
        return carried == null ? random : random + "."
                + Base64.getUrlEncoder().withoutPadding().encodeToString(carried.getBytes(StandardCharsets.UTF_8));
    }

    private static String carriedText(String token) {
        int dot = token.indexOf('.');
        return dot < 0 ? null : new String(Base64.getUrlDecoder().decode(token.substring(dot + 1)), StandardCharsets.UTF_8);
    }
}
