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
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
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
import jakarta.servlet.http.HttpSession;
import jakarta.servlet.http.HttpSessionBindingEvent;
import jakarta.servlet.http.HttpSessionBindingListener;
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

    /** Maximum lifetime of a staged browser consent handle (5 minutes). */
    public static final Duration CONSENT_STAGE_TTL = Duration.ofMinutes(5);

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

        PostRollbackRevocationException(
                SmartAuthorization auth,
                String clientId,
                String operation,
                String correlationId,
                String reason,
                String publicMessage,
                Instant now) {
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
    // Only the session holds a live binding. Never retain the HTTP session, its ID or credentials.
    private static final String SESSION_BINDING = SmartAuthorizationService.class.getName() + ".lifetime";

    private static final class SessionLifetime implements HttpSessionBindingListener {
        private volatile boolean ended;

        @Override
        public void valueUnbound(HttpSessionBindingEvent event) {
            ended = true;
        }
    }

    private final Cache<String, SessionLifetime> grantSessions = Caffeine.newBuilder()
            .maximumSize(100_000)
            .expireAfterWrite(AUTH_CODE_TTL.plusHours(1))
            .build();
    private final Cache<String, PendingConsent> pendingConsents;
    private final Cache<Long, String> activeHandleByLaunchId;
    private AccountLivenessResolver accountLivenessResolver;
    private PlatformTransactionManager transactionManager;
    private CaseManagementManager caseManagementManager;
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

    /**
     * Validates an incoming {@code GET|POST /fhir/r4/smart/authorize} EHR-launch request and stages
     * an opaque consent handle for {@code /smart/consent}.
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
            String requestBaseUrl,
            String correlationId,
            Integer expectedSecurityNo,
            String expectedProviderNo) {
        SmartPlatformConfig config = requireEnabledSmartConfig();
        String expectedAud = resolveFhirBaseUrl(config, requestBaseUrl);

        if (!"code".equals(responseType)) {
            throw new SmartProtocolException(400, "unsupported_response_type", "Only response_type=code is supported");
        }
        if (state == null || state.isBlank() || state.length() > 512) {
            throw new SmartProtocolException(400, ERR_INVALID_REQUEST, "Valid state parameter is required");
        }
        if (aud == null || !normalizeUrl(aud).equals(normalizeUrl(expectedAud))) {
            throw new SmartProtocolException(400, ERR_INVALID_REQUEST, "Invalid aud parameter");
        }
        SmartPkceValidator.validateChallenge(codeChallenge, codeChallengeMethod);

        SmartClient client = clientDao.findByClientId(clientId)
                .filter(SmartClient::isEnabled)
                .orElseThrow(() -> new SmartProtocolException(400, "unauthorized_client", "Unknown or disabled SMART client"));

        List<String> registeredRedirects = parseRedirectUris(client.getRedirectUrisJson());
        if (redirectUri == null || !registeredRedirects.contains(redirectUri)) {
            throw new SmartProtocolException(400, ERR_INVALID_REQUEST, "redirect_uri does not match registered URI");
        }
        originValidator.validateHttpsUri(redirectUri, "redirect_uri");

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
            recordAudit(launchCtx.getProviderNo(), launchCtx.getDemographicNo(), OP_AUTHORIZE_STAGE,
                    clientId, OUTCOME_DENIED, correlationId, "LAUNCH_CLIENT_MISMATCH");
            throw new SmartProtocolException(400, "unauthorized_client", "Launch handle is bound to another SMART client");
        }
        if ((expectedSecurityNo != null && !Objects.equals(expectedSecurityNo, launchCtx.getSecurityNo()))
                || (expectedProviderNo != null && !Objects.equals(expectedProviderNo, launchCtx.getProviderNo()))) {
            recordAudit(expectedProviderNo, launchCtx.getDemographicNo(), OP_AUTHORIZE_STAGE,
                    clientId, OUTCOME_DENIED, correlationId, "LAUNCH_OWNER_MISMATCH");
            throw new SmartProtocolException(
                    403, ERR_ACCESS_DENIED, "Launch handle does not belong to the active clinician session");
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

        String handle = SmartSecretHasher.generateOpaqueToken();
        PendingConsent staged = new PendingConsent(
                handle,
                client.getClientId(),
                client.getDisplayName(),
                redirectUri,
                canonicalScope,
                scopeTokens,
                state,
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
     * Processes a clinician's approve/deny consent submission at {@code POST /smart/consent},
     * verifying clinician identity, #3903 patient-chart authorization, live client configuration,
     * single-use launch consumption on both approval and denial, and issuing a single-use
     * authorization code (&lt;= 60s TTL).
     */
    @Transactional
    public ConsentOutcome decideConsent(
            String handle,
            LoggedInInfo staff,
            boolean approved,
            String correlationId) {
        PendingConsent staged = abandonPendingConsent(handle).orElse(null);
        Instant now = clock.instant();
        if (staged == null || !now.isBefore(staged.expiresAt())) {
            throw new SmartProtocolException(400, ERR_INVALID_REQUEST, "Consent request expired or not found");
        }
        if (staff == null || staff.getLoggedInSecurity() == null || staff.getLoggedInProviderNo() == null) {
            throw new SmartProtocolException(403, ERR_ACCESS_DENIED, "Authenticated clinician required");
        }
        boolean identityMatches = Objects.equals(staff.getLoggedInSecurity().getSecurityNo(), staged.securityNo())
                && Objects.equals(staff.getLoggedInProviderNo(), staged.providerNo());
        boolean chartAuthorized = identityMatches
                && !SmartPrivileges.isMergedChart(demographicMergedDao, staged.demographicNo())
                && SmartPrivileges.hasPatientChartAccess(securityInfoManager, staff, staged.demographicNo())
                && SmartPrivileges.isInProgramDomain(
                        caseManagementManager, staff.getLoggedInProviderNo(), staged.demographicNo());

        if (!approved || !chartAuthorized) {
            if (identityMatches && staged.launchContextId() != null) {
                // Consume the launch handle on denial as well to prevent consent-fatigue replay loops.
                launchContextDao.consumeAtomically(staged.launchContextId(), now);
            }
            recordAudit(staff.getLoggedInProviderNo(), staged.demographicNo(), OP_CONSENT_DECISION,
                    staged.clientId(), OUTCOME_DENIED, correlationId,
                    !identityMatches ? "SESSION_MISMATCH" : (!chartAuthorized ? "CHART_ACCESS_DENIED" : "USER_DENIED"));
            return new ConsentOutcome(staged.redirectUri(), staged.state(), null, ERR_ACCESS_DENIED);
        }

        // Re-verify client enablement, registered redirect_uri, and allowed_scopes under PESSIMISTIC_READ
        // so concurrent per-client revocation/config edits serialize with consent commit.
        SmartClient liveClient = findEnabledClientWithReadLock(staged.clientId()).orElse(null);
        if (liveClient == null || !parseRedirectUris(liveClient.getRedirectUrisJson()).contains(staged.redirectUri())) {
            if (staged.launchContextId() != null) {
                launchContextDao.consumeAtomically(staged.launchContextId(), now);
            }
            recordAudit(staff.getLoggedInProviderNo(), staged.demographicNo(), OP_CONSENT_DECISION,
                    staged.clientId(), OUTCOME_DENIED, correlationId, REASON_CLIENT_CONFIG_CHANGED);
            throw new SmartProtocolException(
                    400, "unauthorized_client", "SMART client or redirect_uri is no longer enabled");
        }
        if (!areScopesWithinClientAllowlist(staged.grantedScopes(), liveClient.getAllowedScopes())) {
            if (staged.launchContextId() != null) {
                launchContextDao.consumeAtomically(staged.launchContextId(), now);
            }
            recordAudit(staff.getLoggedInProviderNo(), staged.demographicNo(), OP_CONSENT_DECISION,
                    staged.clientId(), OUTCOME_DENIED, correlationId, REASON_CLIENT_CONFIG_CHANGED);
            return new ConsentOutcome(staged.redirectUri(), staged.state(), null, ERR_ACCESS_DENIED);
        }

        boolean isDirectOneId = staged.oneIdBrowserGrantId() != null
                || SmartLaunchContext.AUTH_METHOD_ONEID_DIRECT.equals(staged.authMethod());
        if (isDirectOneId) {
            if (staged.oneIdBrowserGrantId() == null) {
                recordAudit(staff.getLoggedInProviderNo(), staged.demographicNo(), OP_CONSENT_DECISION,
                        staged.clientId(), OUTCOME_DENIED, correlationId, REASON_ONEID_GRANT_MISSING);
                return new ConsentOutcome(staged.redirectUri(), staged.state(), null, ERR_ACCESS_DENIED);
            }
            SmartDirectOneIdVerifier.VerificationResult check =
                    directOneIdVerifier.verify(staged.oneIdBrowserGrantId());
            if (!check.valid()) {
                recordAudit(staff.getLoggedInProviderNo(), staged.demographicNo(), OP_CONSENT_DECISION,
                        staged.clientId(), OUTCOME_DENIED, correlationId, check.refusalReason());
                return new ConsentOutcome(staged.redirectUri(), staged.state(), null, ERR_ACCESS_DENIED);
            }
        } else if (!isNativeAccountLive(staged.securityNo(), staged.providerNo())) {
            recordAudit(staff.getLoggedInProviderNo(), staged.demographicNo(), OP_CONSENT_DECISION,
                    staged.clientId(), OUTCOME_DENIED, correlationId, REASON_ACCOUNT_NOT_LIVE);
            return new ConsentOutcome(staged.redirectUri(), staged.state(), null, ERR_ACCESS_DENIED);
        }

        int consumed = launchContextDao.consumeAtomically(staged.launchContextId(), now);
        if (consumed != 1) {
            recordAudit(staff.getLoggedInProviderNo(), staged.demographicNo(), OP_CONSENT_DECISION,
                    staged.clientId(), OUTCOME_DENIED, correlationId, "LAUNCH_ALREADY_CONSUMED");
            return new ConsentOutcome(staged.redirectUri(), staged.state(), null, ERR_ACCESS_DENIED);
        }

        String rawCode = SmartSecretHasher.generateOpaqueToken();
        SmartAuthorization auth = new SmartAuthorization();
        auth.setGrantId(UUID.randomUUID().toString());
        bindGrantToSession(auth.getGrantId(), staff.getSession());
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

        recordSuccessAudit(staged.providerNo(), staged.demographicNo(), "SMART_AUTHZ_CODE_ISSUED",
                staged.clientId(), correlationId);
        return new ConsentOutcome(staged.redirectUri(), staged.state(), rawCode, null);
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
     * remote {@code jwks_uri} fetch) runs strictly outside database transactions so slow or
     * adversarial remote JWKS endpoints cannot exhaust the EMR database connection pool, and any
     * post-failure family revocation runs strictly after Phase 3 rolls back and releases row locks.</p>
     */
    public Map<String, Object> exchangeToken(TokenRequest request, String correlationId) {
        // Phase 1 (short read-only DB TX): load enabled config + client metadata.
        ClientAuthCandidate candidate = executeInTransaction(true, () -> loadClientAuthCandidate(request));

        // Phase 2 (no DB TX): cryptographic client verification & any remote JWKS HTTPS fetch.
        verifyClientCredentialsOutsideTx(candidate, request);

        // Phase 3 (short read-write DB TX): re-check live config/client and perform grant exchange.
        try {
            return executeInTransaction(false, () -> {
                SmartPlatformConfig liveConfig = requireEnabledSmartConfig();
                String liveBaseUrl = resolveFhirBaseUrl(liveConfig, request.requestBaseUrl());
                SmartClient liveClient = clientDao.findByClientId(candidate.client().getClientId())
                        .filter(SmartClient::isEnabled)
                        .orElseThrow(() -> new SmartProtocolException(
                                401, ERR_INVALID_CLIENT, "Unknown SMART client"));
                if (!sameClientCredentials(candidate.client(), liveClient)) {
                    throw new SmartProtocolException(
                            401, ERR_INVALID_CLIENT, "SMART client credentials changed during authentication");
                }
                if ("authorization_code".equals(request.grantType())) {
                    return handleAuthorizationCodeGrant(liveConfig, liveBaseUrl, liveClient, request, correlationId);
                }
                if ("refresh_token".equals(request.grantType())) {
                    return handleRefreshTokenGrant(liveConfig, liveBaseUrl, liveClient, request, correlationId);
                }
                throw new SmartProtocolException(400, "unsupported_grant_type", "Unsupported grant_type");
            });
        } catch (PostRollbackRevocationException revoke) {
            // Phase 3 has rolled back and released all InnoDB locks; safe to revoke family in REQUIRES_NEW.
            replayProtectionService.revokeGrantAndFamily(
                    revoke.grantId, revoke.refreshFamilyId, revoke.reason, revoke.now);
            recordAudit(revoke.providerNo, revoke.demographicNo, revoke.operation,
                    revoke.clientId, OUTCOME_DENIED, revoke.correlationId, revoke.reason);
            throw new SmartProtocolException(400, ERR_INVALID_GRANT, revoke.publicMessage);
        }
    }

    private static boolean sameClientCredentials(SmartClient before, SmartClient after) {
        return Objects.equals(before.getAuthMethod(), after.getAuthMethod())
                && Objects.equals(before.getClientSecretHash(), after.getClientSecretHash())
                && Objects.equals(before.getJwksUri(), after.getJwksUri())
                && Objects.equals(before.getJwksJson(), after.getJwksJson());
    }

    private <T> T executeInTransaction(boolean readOnly, Supplier<T> action) {
        if (transactionManager == null) {
            return action.get();
        }
        TransactionTemplate template = new TransactionTemplate(transactionManager);
        template.setReadOnly(readOnly);
        return template.execute(status -> action.get());
    }

    /**
     * Authenticates a Bearer access token on {@code /fhir/r4/**}, executing the full Direct ONE ID
     * live validation predicate whenever the SMART grant is ONE ID-backed, re-validating granted
     * scopes against the client's current allowlist, and verifying {@link AccountLivenessResolver}
     * for native-MFA grants.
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
        if (rawAccessToken == null || rawAccessToken.isBlank() || rawAccessToken.length() > 512) {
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
            recordAudit(auth.getProviderNo(), auth.getDemographicNo(), OP_BEARER_AUTH,
                    auth.getClientId(), OUTCOME_DENIED, correlationId, REASON_CLIENT_CONFIG_CHANGED);
            throw new SmartProtocolException(401, ERR_INVALID_TOKEN, "Granted scopes are no longer permitted for client");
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
        // An issued offline family survives logout, even after a narrower refresh scope.
        if ((isDirectOneId || auth.getRefreshFamilyId() == null) && !hasLiveSession(auth)) {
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
                auth.getGrantedScopes(),
                auth.getOneIdBrowserGrantId(),
                auth.getAuthMethod());
    }

    private void bindGrantToSession(String grantId, HttpSession session) {
        if (session != null) {
            try {
                synchronized (session) {
                    SessionLifetime lifetime = (SessionLifetime) session.getAttribute(SESSION_BINDING);
                    if (lifetime == null) {
                        lifetime = new SessionLifetime();
                        session.setAttribute(SESSION_BINDING, lifetime);
                    }
                    grantSessions.put(grantId, lifetime);
                    return;
                }
            } catch (IllegalStateException expired) {
                // Concurrent logout invalidated the session before consent could be saved.
            }
        }
        throw new SmartProtocolException(401, ERR_ACCESS_DENIED, "Clinician session ended");
    }

    private boolean hasLiveSession(SmartAuthorization auth) {
        SessionLifetime lifetime = auth.getGrantId() == null ? null : grantSessions.getIfPresent(auth.getGrantId());
        return lifetime != null && !lifetime.ended;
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

        if (!parseRedirectUris(client.getRedirectUrisJson()).contains(auth.getRedirectUri())
                || !areScopesWithinClientAllowlist(auth.getGrantedScopes(), client.getAllowedScopes())) {
            revokeEntireGrant(auth, REASON_CLIENT_CONFIG_CHANGED, now);
            recordAudit(auth.getProviderNo(), auth.getDemographicNo(), OP_TOKEN_EXCHANGE,
                    client.getClientId(), OUTCOME_DENIED, correlationId, REASON_CLIENT_CONFIG_CHANGED);
            throw new SmartProtocolException(400, ERR_INVALID_GRANT, "Client configuration no longer permits grant");
        }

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

        long accessTtlSec = boundedTtl(config.getAccessTokenTtlSeconds(), 60, 3600);
        long refreshTtlSec = boundedTtl(config.getRefreshTokenTtlSeconds(), 300, 86400);
        Instant accessExp = capExpiry(now.plusSeconds(accessTtlSec), cap);
        Instant grantExp = requestsOffline
                ? capExpiry(now.plusSeconds(refreshTtlSec), cap)
                : accessExp;
        if (!accessExp.isAfter(now)) {
            revokeEntireGrant(auth, "ONEID_GRANT_EXPIRED", now);
            throw new SmartProtocolException(400, ERR_INVALID_GRANT, "Bound session lifetime exhausted");
        }

        if (!hasLiveSession(auth)) {
            throw new SmartProtocolException(400, ERR_INVALID_GRANT, "Clinician session ended");
        }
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
            throw new PostRollbackRevocationException(
                    auth, client.getClientId(), OP_TOKEN_EXCHANGE, correlationId,
                    "CONCURRENT_REVOCATION", "Authorization grant was concurrently revoked", now);
        }

        recordSuccessAudit(auth.getProviderNo(), auth.getDemographicNo(), "SMART_TOKEN_ISSUED",
                client.getClientId(), correlationId);
        return buildTokenResponse(auth, fhirBaseUrl, rawAccessToken, rawRefreshToken, now, accessExp);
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

        // RFC 6749 §6: optional scope parameter may narrow granted scopes, never escalate them.
        String effectiveScopes = prior.getGrantedScopes();
        if (request.scope() != null && !request.scope().isBlank()) {
            List<SmartScopeParser.ParsedScope> narrowed =
                    SmartScopeParser.validateAgainstAllowlist(request.scope(), prior.getGrantedScopes());
            effectiveScopes = SmartScopeParser.format(narrowed);
        }
        if (!SmartScopeParser.containsScope(client.getAllowedScopes(), SCOPE_OFFLINE_ACCESS)
                || !areScopesWithinClientAllowlist(effectiveScopes, client.getAllowedScopes())) {
            revokeEntireGrant(prior, REASON_CLIENT_CONFIG_CHANGED, now);
            recordAudit(prior.getProviderNo(), prior.getDemographicNo(), "SMART_REFRESH_ROTATE",
                    client.getClientId(), OUTCOME_DENIED, correlationId, REASON_CLIENT_CONFIG_CHANGED);
            throw new SmartProtocolException(400, ERR_INVALID_GRANT, "Client scopes no longer permit refresh grant");
        }

        if (!isNativeAccountLive(prior.getSecurityNo(), prior.getProviderNo())) {
            revokeEntireGrant(prior, REASON_ACCOUNT_NOT_LIVE, now);
            recordAudit(prior.getProviderNo(), prior.getDemographicNo(), "SMART_REFRESH_ROTATE",
                    client.getClientId(), OUTCOME_DENIED, correlationId, REASON_ACCOUNT_NOT_LIVE);
            throw new SmartProtocolException(400, ERR_INVALID_GRANT, "Clinician account is no longer active");
        }

        int rotated = replayProtectionService.consumeRefreshAtomically(prior.getId(), now);
        if (rotated != 1) {
            revokeEntireGrant(prior, "REFRESH_TOKEN_REUSE", now);
            throw new SmartProtocolException(400, ERR_INVALID_GRANT, "Refresh token already rotated");
        }

        long accessTtlSec = boundedTtl(config.getAccessTokenTtlSeconds(), 60, 3600);
        Instant accessExp = capExpiry(now.plusSeconds(accessTtlSec), prior.getExpiresAt());
        String newAccessToken = SmartSecretHasher.generateOpaqueToken();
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
        next.setGrantedScopes(effectiveScopes);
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

        // Persist and flush `next` (status = ACTIVE) BEFORE locking `prior` (status = ROTATED) so
        // refresh rotation and concurrent revocations acquire secondary-index locks in identical
        // ascending ('ACTIVE' -> 'ROTATED') order without AB-BA deadlocks. On failure, throwing
        // PostRollbackRevocationException rolls back `next` and releases all InnoDB locks BEFORE
        // the outer exchangeToken() invokes REQUIRES_NEW revokeGrantAndFamily.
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
        return buildTokenResponse(next, fhirBaseUrl, newAccessToken, newRefreshToken, now, accessExp);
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
            return new ClientAuthCandidate(client, fhirBaseUrl, tokenEndpoint, true, null);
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
            return new ClientAuthCandidate(client, fhirBaseUrl, tokenEndpoint, false, pair[1]);
        }

        throw new SmartProtocolException(401, ERR_INVALID_CLIENT, "Confidential client authentication is required");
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
            throw new SmartProtocolException(401, ERR_INVALID_CLIENT, "Invalid client credentials");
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
            String fhirBaseUrl,
            String rawAccessToken,
            String rawRefreshToken,
            Instant now,
            Instant accessExp) {
        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("access_token", rawAccessToken);
        resp.put("token_type", "Bearer");
        resp.put("expires_in", Math.max(1L, Duration.between(now, accessExp).getSeconds()));
        resp.put("scope", auth.getGrantedScopes());
        if (rawRefreshToken != null) {
            resp.put("refresh_token", rawRefreshToken);
        }
        if (SmartScopeParser.containsScope(auth.getGrantedScopes(), "openid")
                && SmartScopeParser.containsScope(auth.getGrantedScopes(), "fhirUser")) {
            resp.put("id_token", idTokenIssuer.issueIdToken(
                    fhirBaseUrl, auth.getClientId(), auth.getProviderNo(), now, accessExp));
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
