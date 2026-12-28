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

import org.springframework.transaction.annotation.Isolation;
import java.util.stream.Stream;
import java.util.function.Supplier;
import java.util.Optional;
import java.time.Duration;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nimbusds.jose.jwk.JWK;
import com.nimbusds.jose.jwk.JWKSet;
import io.github.carlos_emr.carlos.integration.smart.config.SmartPrivileges;
import io.github.carlos_emr.carlos.integration.smart.config.SmartProtocolException;
import io.github.carlos_emr.carlos.integration.smart.crypto.SmartJwtAssertionVerifier;
import io.github.carlos_emr.carlos.integration.smart.crypto.SmartKeyEnvelopeService;
import io.github.carlos_emr.carlos.integration.smart.crypto.SmartSecretHasher;
import io.github.carlos_emr.carlos.integration.smart.dao.SmartClientDao;
import io.github.carlos_emr.carlos.integration.smart.dao.SmartPlatformConfigDao;
import io.github.carlos_emr.carlos.integration.smart.dao.SmartSigningKeyDao;
import io.github.carlos_emr.carlos.integration.smart.model.SmartClient;
import io.github.carlos_emr.carlos.integration.smart.model.SmartPlatformConfig;
import io.github.carlos_emr.carlos.integration.smart.model.SmartSigningKey;
import io.github.carlos_emr.carlos.integration.smart.protocol.SmartOriginValidator;
import io.github.carlos_emr.carlos.integration.smart.protocol.SmartScopeParser;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.DatabaseWriteConflict;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.persistence.LockModeType;
import java.security.SecureRandom;
import java.text.ParseException;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Administrative service for configuring the SMART platform, registering and toggling confidential
 * SMART-on-FHIR v2.0 clients, and managing server JWK signing key lifecycles ({@code _admin.smart r/w}).
 *
 * @since 2026-12-21
 */
public class SmartAdminService {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final SecureRandom BACKOFF_RANDOM = new SecureRandom();
    private static final int MAX_INLINE_JWKS_BYTES = 256 * 1024;
    private static final int MAX_INLINE_JWKS_KEYS = 32;
    private static final int MAX_REVOKE_RETRY_ATTEMPTS = 3;

    private final SmartPlatformConfigDao configDao;
    private final SmartClientDao clientDao;
    private final SmartSigningKeyDao signingKeyDao;
    private final SmartKeyEnvelopeService envelopeService;
    private final SmartOriginValidator originValidator;
    private final SecurityInfoManager securityInfoManager;
    private final SmartAuditService auditService;
    private final Clock clock;
    private SmartGrantRevocationCollaborator revocationCollaborator;
    private SmartJwtAssertionVerifier jwtAssertionVerifier;
    private SmartAuthorizationService authorizationService;
    private PlatformTransactionManager transactionManager;

    public SmartAdminService(
            SmartPlatformConfigDao configDao,
            SmartClientDao clientDao,
            SmartSigningKeyDao signingKeyDao,
            SmartKeyEnvelopeService envelopeService,
            SmartOriginValidator originValidator,
            SecurityInfoManager securityInfoManager,
            SmartAuditService auditService,
            Clock clock) {
        this.configDao = Objects.requireNonNull(configDao, "configDao");
        this.clientDao = Objects.requireNonNull(clientDao, "clientDao");
        this.signingKeyDao = Objects.requireNonNull(signingKeyDao, "signingKeyDao");
        this.envelopeService = Objects.requireNonNull(envelopeService, "envelopeService");
        this.originValidator = originValidator != null ? originValidator : new SmartOriginValidator();
        this.securityInfoManager = Objects.requireNonNull(securityInfoManager, "securityInfoManager");
        this.auditService = auditService;
        this.clock = clock != null ? clock : Clock.systemUTC();
    }

    /** Injects optional {@link SmartGrantRevocationCollaborator} for automatic revocation on security changes. */
    @Autowired(required = false)
    public void setRevocationCollaborator(SmartGrantRevocationCollaborator revocationCollaborator) {
        this.revocationCollaborator = revocationCollaborator;
    }

    /** Injects optional {@link SmartJwtAssertionVerifier} to evict cached remote JWKS after client updates. */
    @Autowired(required = false)
    public void setJwtAssertionVerifier(SmartJwtAssertionVerifier jwtAssertionVerifier) {
        this.jwtAssertionVerifier = jwtAssertionVerifier;
    }

    /** Injects optional {@link SmartAuthorizationService} to evict cached CORS origins after config or client updates. */
    @Autowired(required = false)
    public void setAuthorizationService(SmartAuthorizationService authorizationService) {
        this.authorizationService = authorizationService;
    }

    /** Injects optional {@link PlatformTransactionManager} for retrying transient InnoDB conflicts in admin revocations. */
    @Autowired(required = false)
    public void setTransactionManager(PlatformTransactionManager transactionManager) {
        this.transactionManager = transactionManager;
    }

    /** Reads platform settings for the SMART administration page. */
    @Transactional(readOnly = true)
    public SmartPlatformConfig platformConfig(LoggedInInfo admin) {
        requireAdmin(admin, "r");
        return configDao.findSingleton().orElseThrow(() -> new SmartProtocolException(
                503, "temporarily_unavailable", "SMART platform configuration row missing"));
    }

    /** Changes the SMART issuer and switch independently of provincial integrations. */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void savePlatformConfig(LoggedInInfo admin, boolean enabled, String fhirBaseUrl) {
        requireAdmin(admin, "w");
        String base = trimToNull(fhirBaseUrl);
        if (base != null) {
            String normalized = normalizeValidFhirBaseUrlOrNull(base);
            if (normalized == null) {
                if (enabled) {
                    throw new SmartProtocolException(400, "invalid_request", "Invalid FHIR R4 base URL");
                }
                // Emergency kill-switch must never be blocked by a pre-filled invalid URL; clear it cleanly.
                base = null;
            } else {
                base = normalized;
            }
        } else if (enabled) {
            throw new SmartProtocolException(400, "invalid_request", "FHIR base URL required");
        }
        SmartPlatformConfig config = lockPlatformConfig();
        if (enabled && !hasSigningKey()) {
            storeFirstSigningKey(generateFirstSigningKey(admin.getLoggedInProviderNo()));
        }
        boolean wasEnabled = config.isSmartEnabled();
        String previousBase = config.getFhirBaseUrl();
        boolean issuerChanged = !Objects.equals(previousBase, base);
        if (wasEnabled == enabled && !issuerChanged) {
            return;
        }

        String actor = admin.getLoggedInProviderNo();
        config.setSmartEnabled(enabled);
        config.setFhirBaseUrl(base);
        config.setLastUpdateUser(actor);
        config.setLastUpdateDate(clock.instant());

        if (revocationCollaborator != null) {
            if (wasEnabled && !enabled) {
                revocationCollaborator.revokeAll("SMART_PLATFORM_DISABLED");
            } else if (issuerChanged) {
                // An upgraded, disabled installation may still have live legacy offline grants.
                revocationCollaborator.revokeAll("SMART_ISSUER_CHANGED");
            }
        }

        invalidateCorsOriginsAfterCommit();

        if (wasEnabled != enabled) {
            recordAdminSuccess(actor, enabled ? "SMART_PLATFORM_ENABLED" : "SMART_PLATFORM_DISABLED", null);
        }
        if (issuerChanged) {
            recordAdminSuccess(actor, "SMART_PLATFORM_ISSUER_UPDATED", null);
        }
    }

    private String normalizeValidFhirBaseUrlOrNull(String candidate) {
        if (candidate == null || candidate.length() > 512) {
            return null;
        }
        try {
            var uri = originValidator.validateHttpsUri(candidate, "FHIR base URL");
            if (uri.getRawQuery() != null || !uri.getRawPath().matches(".*/fhir/r4/?")) {
                return null;
            }
            return candidate.endsWith("/") ? candidate.substring(0, candidate.length() - 1) : candidate;
        } catch (SmartProtocolException invalid) {
            return null;
        }
    }

    /**
     * Lists all registered SMART clients after checking {@code _admin.smart r}.
     */
    @Transactional(readOnly = true)
    public List<SmartClient> listClients(LoggedInInfo admin) {
        requireAdmin(admin, "r");
        return clientDao.findAllOrdered();
    }

    /**
     * Lists all active (including grace-period retiring) server OIDC signing keys after checking
     * {@code _admin.smart r}.
     *
     * @param admin LoggedInInfo authenticated SMART administrator
     * @return List&lt;SmartSigningKey&gt; active signing keys ordered newest first
     */
    @Transactional(readOnly = true)
    public List<SmartSigningKey> listActiveSigningKeys(LoggedInInfo admin) {
        requireAdmin(admin, "r");
        return signingKeyDao.findActiveKeys();
    }

    /**
     * Registers an enabled confidential SMART client or updates an existing registration
     * without changing its enabled state ({@code _admin.smart w}).
     */
    @Transactional
    public SmartClient registerClient(
            LoggedInInfo admin,
            String clientId,
            String displayName,
            String authMethod,
            String rawClientSecret,
            String jwksUri,
            String jwksJson,
            List<String> redirectUris,
            String allowedScopes) {
        return registerClient(
                admin, clientId, displayName, authMethod, rawClientSecret,
                jwksUri, jwksJson, redirectUris, allowedScopes, null);
    }

    /**
     * Registers or updates a confidential SMART client. A null {@code enabled} preserves the
     * locked registration's state and defaults to enabled for a new client. Changes to enablement,
     * credentials, redirect URIs or allowed scopes revoke active grants and evict cached remote JWKS.
     */
    @Transactional
    public SmartClient registerClient(
            LoggedInInfo admin,
            String clientId,
            String displayName,
            String authMethod,
            String rawClientSecret,
            String jwksUri,
            String jwksJson,
            List<String> redirectUris,
            String allowedScopes,
            boolean enabled) {
        return registerClient(
                admin, clientId, displayName, authMethod, rawClientSecret,
                jwksUri, jwksJson, redirectUris, allowedScopes, Boolean.valueOf(enabled));
    }

    /**
     * Registers or updates a confidential SMART client; when {@code enabled} is {@code null},
     * preserves an existing client's enabled flag (preventing metadata edits from silently
     * re-enabling a disabled client) and defaults newly created clients to enabled.
     */
    @Transactional
    public SmartClient registerClient(
            LoggedInInfo admin,
            String clientId,
            String displayName,
            String authMethod,
            String rawClientSecret,
            String jwksUri,
            String jwksJson,
            List<String> redirectUris,
            String allowedScopes,
            Boolean enabled) {
        requireAdmin(admin, "w");
        List<String> normalizedRedirects = validateAndNormalizeClientMetadata(clientId, displayName, redirectUris);
        List<SmartScopeParser.ParsedScope> parsedScopes = accept("allowedScopes", "smart.admin.error.scopes",
                () -> SmartScopeParser.parse(allowedScopes));
        if (parsedScopes.stream().anyMatch(s -> "system".equals(s.context()))) {
            throw new SmartProtocolException(400, "invalid_scope", "System scopes are not supported for EHR launch");
        }
        String normalizedScopes = SmartScopeParser.format(parsedScopes);
        String serializedRedirects = serializeRedirectUris(normalizedRedirects);
        boolean isPrivateKeyJwt = SmartClient.AUTH_PRIVATE_KEY_JWT.equals(authMethod);
        if (!isPrivateKeyJwt || trimToNull(jwksUri) != null && trimToNull(jwksJson) != null) {
            // Never accept a private key pasted into the form, even for a different authentication method.
            validateKeySources(jwksUri, jwksJson);
        }
        String normalizedJwksUri = isPrivateKeyJwt ? trimToNull(jwksUri) : null;
        String normalizedJwksJson = isPrivateKeyJwt ? trimToNull(jwksJson) : null;

        Instant now = clock.instant();
        SmartClient client = findClientForUpdate(clientId).orElseGet(SmartClient::new);
        boolean isNew = client.getId() == null;
        if (isNew
                && (clientDao.findByClientIdCaseInsensitive(clientId, LockModeType.PESSIMISTIC_WRITE).isPresent()
                        || isRegisteredInOtherLetters(clientId))) {
            throw new SmartClientEntryException("clientId", "smart.admin.error.clientIdCase");
        }
        if (SmartClient.AUTH_CLIENT_SECRET_BASIC.equals(authMethod) && rawClientSecret != null
                && !SmartAuthorizationService.fitsBasicHeader(clientId, rawClientSecret)) {
            throw new SmartClientEntryException("clientSecret", "smart.admin.error.clientSecretTooLong");
        }
        String secretHash = resolveClientSecretHash(
                authMethod, rawClientSecret, jwksUri, jwksJson, client.getClientSecretHash());
        boolean effectiveEnabled = enabled != null ? enabled : (isNew || client.isEnabled());
        boolean securityConfigChanged = !isNew && (client.isEnabled() != effectiveEnabled
                || !Objects.equals(client.getAuthMethod(), authMethod)
                || !Objects.equals(client.getClientSecretHash(), secretHash)
                || !Objects.equals(client.getJwksUri(), normalizedJwksUri)
                || !Objects.equals(client.getJwksJson(), normalizedJwksJson)
                || !Objects.equals(client.getRedirectUrisJson(), serializedRedirects)
                || !SmartScopeParser.covers(normalizedScopes, client.getAllowedScopes()));

        client.setClientId(clientId);
        client.setDisplayName(displayName.trim());
        client.setAuthMethod(authMethod);
        client.setClientSecretHash(secretHash);
        client.setJwksUri(normalizedJwksUri);
        client.setJwksJson(normalizedJwksJson);
        client.setRedirectUrisJson(serializedRedirects);
        client.setAllowedScopes(normalizedScopes);
        client.setEnabled(effectiveEnabled);
        if (isNew) {
            client.setCreatedAt(now);
        }
        client.setLastUpdateUser(admin.getLoggedInProviderNo());
        client.setLastUpdateDate(now);
        if (isNew) {
            clientDao.persist(client);
        } else {
            clientDao.merge(client);
        }
        if (securityConfigChanged && revocationCollaborator != null
                && revocationCollaborator.revokeByClientId(clientId, "CLIENT_CONFIG_CHANGED") > 0) {
            recordAdminSuccess(admin.getLoggedInProviderNo(), "SMART_CLIENT_GRANTS_REVOKED", clientId);
        }
        invalidateClientJwksAfterCommit(clientId);
        invalidateCorsOriginsAfterCommit();
        recordAdminSuccess(admin.getLoggedInProviderNo(), "SMART_CLIENT_REGISTER", clientId);
        return client;
    }

    /**
     * Enables or disables an existing SMART client ({@code _admin.smart w}), immediately revoking
     * all active grants and evicting cached remote JWKS for {@code clientId}.
     *
     * @param admin    LoggedInInfo authenticated SMART administrator
     * @param clientId String target client identifier
     * @param enabled  boolean desired enabled state
     */
    @Transactional
    public void setClientEnabled(LoggedInInfo admin, String clientId, boolean enabled) {
        requireAdmin(admin, "w");
        String trimmed = trimToNull(clientId);
        if (trimmed == null) {
            throw new SmartProtocolException(400, "invalid_request", "client_id is required");
        }
        SmartClient client = findClientForUpdate(trimmed)
                .or(() -> clientDao.findByClientIdCaseInsensitive(trimmed, LockModeType.PESSIMISTIC_WRITE))
                .orElseThrow(() -> new SmartProtocolException(404, "not_found", "Unknown SMART client"));
        String canonicalClientId = client.getClientId() != null ? client.getClientId() : trimmed;
        client.setEnabled(enabled);
        client.setLastUpdateUser(admin.getLoggedInProviderNo());
        client.setLastUpdateDate(clock.instant());
        clientDao.merge(client);
        if (!enabled && revocationCollaborator != null) {
            revocationCollaborator.revokeByClientId(canonicalClientId, "CLIENT_DISABLED");
        }
        invalidateClientJwksAfterCommit(canonicalClientId);
        invalidateCorsOriginsAfterCommit();
        recordAdminSuccess(
                admin.getLoggedInProviderNo(),
                enabled ? "SMART_CLIENT_ENABLED" : "SMART_CLIENT_DISABLED",
                canonicalClientId);
    }

    private java.util.Optional<SmartClient> findClientForUpdate(String clientId) {
        java.util.Optional<SmartClient> locked = clientDao.findByClientIdWithLock(clientId, LockModeType.PESSIMISTIC_WRITE);
        return locked.isPresent() ? locked : clientDao.findByClientId(clientId);
    }

    private List<String> validateAndNormalizeClientMetadata(
            String clientId, String displayName, List<String> redirectUris) {
        if (clientId == null || !clientId.matches("^[A-Za-z0-9._-]{3,128}$")) {
            throw new SmartClientEntryException("clientId", "smart.admin.error.clientId");
        }
        if (displayName == null || displayName.isBlank() || displayName.length() > 128) {
            throw new SmartClientEntryException("displayName", "smart.admin.error.displayName");
        }
        if (redirectUris == null || redirectUris.isEmpty()) {
            throw new SmartClientEntryException("redirectUris", "smart.admin.error.redirectUris");
        }
        List<String> normalized = new ArrayList<>(redirectUris.size());
        for (String uri : redirectUris) {
            accept("redirectUris", "smart.admin.error.redirectUris",
                    () -> originValidator.validateHttpsUri(uri, "redirect_uri"));
            normalized.add(uri.trim());
        }
        return normalized;
    }

    private String resolveClientSecretHash(
            String authMethod, String rawClientSecret, String jwksUri, String jwksJson, String existingHash) {
        if (SmartClient.AUTH_PRIVATE_KEY_JWT.equals(authMethod)) {
            validatePrivateKeyJwtMaterial(jwksUri, jwksJson);
            return null;
        }
        if (SmartClient.AUTH_CLIENT_SECRET_BASIC.equals(authMethod)) {
            if (existingHash != null && SmartSecretHasher.verifyClientSecret(rawClientSecret, existingHash)) {
                return existingHash;
            }
            return accept("clientSecret", "smart.admin.error.clientSecret",
                    () -> SmartSecretHasher.hashClientSecret(rawClientSecret));
        }
        throw new SmartClientEntryException("authMethod", "smart.admin.error.authMethod");
    }

    private void validatePrivateKeyJwtMaterial(String jwksUri, String jwksJson) {
        boolean hasUri = jwksUri != null && !jwksUri.isBlank();
        boolean hasJson = jwksJson != null && !jwksJson.isBlank();
        if (!hasUri && !hasJson) {
            throw new SmartClientEntryException("jwksJson", "smart.admin.error.keySetMissing");
        }
        if (hasUri && hasJson) {
            throw new SmartProtocolException(
                    400, "invalid_request", "Specify either jwks_uri or inline jwks_json, not both");
        }
        if (hasUri) {
            var validatedUri = originValidator.validateHttpsUri(jwksUri, "jwks_uri");
            if (validatedUri.getRawQuery() != null) {
                throw new SmartProtocolException(
                        400, "invalid_request", "jwks_uri must not contain a query string");
            }
        }
        if (hasJson) {
            if (jwksJson.length() <= MAX_INLINE_JWKS_BYTES && holdsSecretKey(jwksJson)) {
                throw new SmartClientEntryException("jwksJson", "smart.admin.error.privateKey");
            }
            String trimmedJson = jwksJson.trim();
            if (trimmedJson.length() > MAX_INLINE_JWKS_BYTES) {
                throw new SmartProtocolException(400, "invalid_request", "Inline JWKS JSON exceeds maximum size");
            }
            JWKSet parsed;
            try {
                parsed = JWKSet.parse(trimmedJson);
            } catch (ParseException e) {
                throw new SmartClientEntryException("jwksJson", "smart.admin.error.keySet");
            }
            List<JWK> keys = parsed.getKeys();
            if (keys.isEmpty() || keys.size() > MAX_INLINE_JWKS_KEYS) {
                throw new SmartProtocolException(400, "invalid_request", "Inline JWKS must contain 1 to 32 public keys");
            }
            if (keys.stream().anyMatch(JWK::isPrivate)) {
                throw new SmartProtocolException(
                        400, "invalid_request", "Inline JWKS must contain public keys only");
            }
            if (keys.stream().noneMatch(SmartJwtAssertionVerifier::supportsClientAssertion)) {
                throw new SmartProtocolException(
                        400, "invalid_request", "Inline JWKS must include a public key for verifying "
                                + "ES384 (P-384) or RS384 (>= 2048-bit) signatures");
            }
        }
    }

    private static String serializeRedirectUris(List<String> redirectUris) {
        try {
            return JSON.writeValueAsString(redirectUris);
        } catch (JsonProcessingException e) {
            throw new SmartProtocolException(500, "server_error", "Failed to serialize redirect URIs");
        }
    }

    private static String trimToNull(String value) {
        return (value == null || value.isBlank()) ? null : value.trim();
    }

    /**
     * Generates and activates a new server JWK signing key ({@code ES384} or {@code RS384}) and
     * marks all prior active keys as retired so they leave JWKS after the OIDC verification grace
     * window. A permission lookup can read the database before rotation acquires the locks.
     * Read committed isolation lets the rotation see changes committed while it waited.
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public SmartSigningKey rotateSigningKey(LoggedInInfo admin, String algorithm) {
        requireAdmin(admin, "w");
        beginKeyChange(admin.getLoggedInProviderNo());
        Instant now = clock.instant();
        String actor = admin.getLoggedInProviderNo();
        SmartSigningKey created = envelopeService.generateSigningKey(algorithm, actor, now);
        signingKeyDao.persist(created);
        signingKeyDao.markRetiredExcept(created.getKid(), actor, now);
        recordAdminSuccess(actor, "SMART_SIGNING_KEY_ROTATED", null);
        return created;
    }

    /**
     * Immediately deactivates an active server signing key ({@code _admin.smart w}) so a
     * compromised key is removed from {@code GET /fhir/r4/smart/jwks} without waiting for the
     * routine retirement grace window.
     *
     * @param admin LoggedInInfo authenticated SMART administrator
     * @param kid   String JWK key identifier to deactivate immediately
     * @return int number of deactivated keys (0 or 1)
     */
    @Transactional
    public int deactivateSigningKey(LoggedInInfo admin, String kid) {
        requireAdmin(admin, "w");
        configDao.findSingletonForUpdate();
        String trimmed = trimToNull(kid);
        if (trimmed == null || !trimmed.matches("^[A-Za-z0-9._-]{1,64}$")) {
            throw new SmartProtocolException(400, "invalid_request", "Invalid signing key id");
        }
        int deactivated = signingKeyDao.deactivateByKid(trimmed, admin.getLoggedInProviderNo(), clock.instant());
        if (deactivated == 0) {
            throw new SmartProtocolException(404, "not_found", "Active signing key not found");
        }
        recordAdminSuccess(admin.getLoggedInProviderNo(), "SMART_SIGNING_KEY_DEACTIVATED", null);
        return deactivated;
    }

    private void invalidateClientJwksAfterCommit(String clientId) {
        if (jwtAssertionVerifier == null || clientId == null || clientId.isBlank()) {
            return;
        }
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    jwtAssertionVerifier.invalidateClientJwks(clientId);
                }
            });
            return;
        }
        jwtAssertionVerifier.invalidateClientJwks(clientId);
    }

    private void invalidateCorsOriginsAfterCommit() {
        if (authorizationService == null) {
            return;
        }
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    authorizationService.invalidateCorsOriginCache();
                }
            });
            return;
        }
        authorizationService.invalidateCorsOriginCache();
    }

    /**
     * Exports the public JWKS document served at {@code GET /fhir/r4/smart/jwks}.
     *
     * @return Map&lt;String, Object&gt; public JWK Set (never containing private material)
     */
    @Transactional(readOnly = true)
    public Map<String, Object> exportPublicJwks() {
        return envelopeService.exportPublicJwks(publishedKeys().stream().map(PublishedKey::key).toList());
    }

    private void recordAdminSuccess(String actorProviderNo, String eventType, String clientId) {
        if (auditService != null) {
            auditService.recordSuccess(actorProviderNo, null, eventType, "ADMIN", clientId, null, null);
        }
    }

    /**
     * Revokes exactly one explicitly selected scope and audits the actor and target atomically,
     * retrying transient InnoDB lock/deadlock conflicts cleanly across fresh transactions.
     */
    public int revokeGrants(LoggedInInfo admin, String clientId, String providerNo, boolean revokeAll) {
        requireAdmin(admin, "w");
        String client = trimToNull(clientId);
        String provider = trimToNull(providerNo);
        if ((clientId != null ? 1 : 0) + (providerNo != null ? 1 : 0) + (revokeAll ? 1 : 0) != 1
                || (clientId != null && (client == null || client.isEmpty() || clientId.length() > 128))
                || (providerNo != null && (provider == null || provider.isEmpty() || providerNo.length() > 16))) {
            throw new SmartProtocolException(400, "invalid_request", "Select one revocation target");
        }
        java.util.function.IntSupplier work = () -> {
            int count;
            String operation;
            if (client != null) {
                operation = "ADMIN_SMART_CLIENT_REVOKE";
                count = revocationCollaborator.revokeByClientId(client, operation);
            } else if (provider != null) {
                operation = "ADMIN_SMART_REVOKE";
                count = revocationCollaborator.revokeByProviderNo(provider, operation);
            } else {
                operation = "ADMIN_SMART_REVOKE_ALL";
                count = revocationCollaborator.revokeAll(operation);
            }
            if (auditService != null) {
                auditService.recordSuccess(
                        admin.getLoggedInProviderNo(), null, operation, "ADMIN", client, null, provider);
            }
            return count;
        };
        if (transactionManager == null || TransactionSynchronizationManager.isActualTransactionActive()) {
            return work.getAsInt();
        }
        TransactionTemplate txTemplate = new TransactionTemplate(transactionManager);
        txTemplate.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRED);
        for (int attempt = 1; ; attempt++) {
            try {
                return txTemplate.execute(status -> work.getAsInt());
            } catch (RuntimeException ex) {
                if (!DatabaseWriteConflict.isConflict(ex) || attempt >= MAX_REVOKE_RETRY_ATTEMPTS) {
                    throw ex;
                }
                try {
                    Thread.sleep(10L + BACKOFF_RANDOM.nextInt(Math.max(1, 30 * attempt)));
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                }
            }
        }
    }

    /** Ends only grants established through the Ontario identity service. */
    public int revokeOneIdGrants(LoggedInInfo admin) {
        requireAdmin(admin, "w");
        int revoked = revocationCollaborator.revokeAllOneIdBacked("ADMIN_SMART_REVOKE_ALL");
        recordAdminSuccess(admin.getLoggedInProviderNo(), "SMART_ONEID_GRANTS_REVOKED", null);
        return revoked;
    }

    private void requireAdmin(LoggedInInfo admin, String privilege) {
        if (admin == null || !securityInfoManager.hasPrivilege(admin, SmartPrivileges.SMART_ADMIN, privilege, null)) {
            throw new SmartProtocolException(403, "access_denied", "Missing _admin.smart privilege");
        }
    }

    private static final Duration PUBLISHED_AFTER_REPLACEMENT =
            Duration.ofSeconds(SmartAuthorizationService.MAX_ACCESS_TOKEN_SECONDS).plusMinutes(5);

    public record PublishedKey(SmartSigningKey key, Instant until) {
    }

    private record TrustedKey(SmartSigningKey key, Instant replacedAt) {
    }

    @SuppressFBWarnings(value = "IMPROPER_UNICODE",
            justification = "Client ids hold ASCII letters, digits, dots, hyphens and underscores only")
    private boolean isRegisteredInOtherLetters(String clientId) {
        return clientDao.findAllOrdered().stream()
                .anyMatch(registered -> clientId.equalsIgnoreCase(registered.getClientId()));
    }

    private static boolean holdsSecretKey(String pasted) {
        if (pasted.contains("PRIVATE KEY-----")) {
            return true;
        }
        try {
            JsonNode entered = JSON.readTree(pasted);
            return Stream.of("d", "k", "priv").anyMatch(name -> entered.findValue(name) != null);
        } catch (JsonProcessingException notJson) {
            return false;
        }
    }

    private static <V> V accept(String field, String messageKey, Supplier<V> check) {
        try {
            return check.get();
        } catch (SmartProtocolException | IllegalArgumentException refused) {
            throw new SmartClientEntryException(field, messageKey);
        }
    }

    @Transactional(readOnly = true)
    public boolean hasSigningKey() {
        return signingKeyDao.findPrimaryActiveKey().isPresent();
    }

    @Transactional(readOnly = true)
    public List<PublishedKey> listSigningKeys(LoggedInInfo admin) {
        requireAdmin(admin, "r");
        return publishedKeys();
    }

    private List<PublishedKey> publishedKeys() {
        Instant now = clock.instant();
        List<PublishedKey> published = new ArrayList<>();
        for (TrustedKey trusted : trustedKeys()) {
            Instant until = trusted.replacedAt() != null
                    ? trusted.replacedAt().plus(PUBLISHED_AFTER_REPLACEMENT) : null;
            if (until == null || now.isBefore(until)) {
                published.add(new PublishedKey(trusted.key(), until));
            }
        }
        return published;
    }

    private List<TrustedKey> trustedKeys() {
        List<TrustedKey> trusted = new ArrayList<>();
        Instant nextMadeAt = null;
        for (SmartSigningKey key : signingKeyDao.findActiveKeys()) {
            // Keys replaced before CARLOS noted when: the next newer key took over the day it was made.
            trusted.add(new TrustedKey(key, key.getRetiredAt() != null ? key.getRetiredAt() : nextMadeAt));
            if (key.getRetiredAt() == null) {
                nextMadeAt = key.getCreatedAt();
            }
        }
        return trusted;
    }

    // The common migration seeds this row even when the first signing key has yet to be created.
    private SmartPlatformConfig lockPlatformConfig() {
        return configDao.findSingletonForUpdate().orElseThrow(() -> new SmartProtocolException(
                503, "temporarily_unavailable", "SMART platform configuration row missing"));
    }

    private void beginKeyChange(String actor) {
        lockPlatformConfig();
        signingKeyDao.lockForChange();
        Instant now = clock.instant();
        for (TrustedKey trusted : trustedKeys()) {
            if (trusted.key().getRetiredAt() == null && trusted.replacedAt() != null) {
                signingKeyDao.retire(trusted.key().getKid(), trusted.replacedAt(), actor, now);
            }
        }
    }

    public SmartSigningKey generateFirstSigningKey(String actor) {
        return envelopeService.generateSigningKey(null, actor, clock.instant());
    }

    @Transactional
    public void storeFirstSigningKey(SmartSigningKey key) {
        if (hasSigningKey()) {
            return;
        }
        signingKeyDao.persist(key);
        if (auditService != null) {
            auditService.record(key.getLastUpdateUser(), null, "SMART_SIGNING_KEY_CREATED",
                    "ADMIN", null, "SUCCESS", null, null);
        }
    }

    private SmartSigningKey replaceSigningKey(String actor, String algorithm) {
        Instant now = clock.instant();
        SmartSigningKey created = envelopeService.generateSigningKey(algorithm, actor, now);
        signingKeyDao.persist(created);
        signingKeyDao.retireOthers(created.getKid(), actor, now);
        return created;
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void withdrawSigningKey(LoggedInInfo admin, String kid) {
        requireAdmin(admin, "w");
        String actor = admin.getLoggedInProviderNo();
        beginKeyChange(actor);
        Optional<SmartSigningKey> inUse = signingKeyDao.findPrimaryActiveKey();
        if (!signingKeyDao.withdraw(kid, actor, clock.instant())) {
            return;
        }
        if (inUse.isPresent() && inUse.get().getKid().equals(kid)) {
            replaceSigningKey(actor, inUse.get().getAlgorithm());
        }
        if (auditService != null) {
            auditService.record(actor, null, "SMART_SIGNING_KEY_WITHDRAWN", "ADMIN", null, "SUCCESS", null, null);
        }
    }

    @Transactional(readOnly = true)
    public List<String> idTokenSigningAlgorithm() {
        List<String> published = publishedKeys().stream()
                .map(pk -> pk.key().getAlgorithm())
                .filter(alg -> alg != null && !alg.isBlank())
                .distinct()
                .toList();
        if (!published.isEmpty()) {
            return published;
        }
        return List.of(signingKeyDao.findPrimaryActiveKey()
                .map(SmartSigningKey::getAlgorithm)
                .filter(alg -> alg != null && !alg.isBlank())
                .orElse(SmartKeyEnvelopeService.DEFAULT_SIGNING_ALGORITHM));
    }

    private void validateKeySources(String jwksUri, String jwksJson) {
        if (trimToNull(jwksJson) != null) {
            if (jwksJson.length() > MAX_INLINE_JWKS_BYTES) {
                throw new SmartClientEntryException("jwksJson", "smart.admin.error.keySet");
            }
            if (holdsSecretKey(jwksJson)) {
                throw new SmartClientEntryException("jwksJson", "smart.admin.error.privateKey");
            }
            try {
                JWKSet.parse(jwksJson);
            } catch (ParseException e) {
                throw new SmartClientEntryException("jwksJson", "smart.admin.error.keySet");
            }
        }
        if (trimToNull(jwksUri) != null) {
            accept("jwksUri", "ereferral.admin.error.address",
                    () -> originValidator.validateHttpsUri(jwksUri, "jwks_uri"));
        }
    }
}
