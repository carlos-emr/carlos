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

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nimbusds.jose.jwk.JWKSet;
import io.github.carlos_emr.carlos.integration.smart.config.SmartFeatureAvailability;
import io.github.carlos_emr.carlos.integration.smart.config.SmartPrivileges;
import io.github.carlos_emr.carlos.integration.smart.config.SmartProtocolException;
import io.github.carlos_emr.carlos.integration.smart.crypto.SmartKeyEnvelopeService;
import io.github.carlos_emr.carlos.integration.smart.crypto.SmartSecretHasher;
import io.github.carlos_emr.carlos.integration.smart.dao.SmartClientDao;
import io.github.carlos_emr.carlos.integration.smart.dao.SmartSigningKeyDao;
import io.github.carlos_emr.carlos.integration.smart.model.SmartClient;
import io.github.carlos_emr.carlos.integration.smart.model.SmartSigningKey;
import io.github.carlos_emr.carlos.integration.smart.protocol.SmartOriginValidator;
import io.github.carlos_emr.carlos.integration.smart.protocol.SmartScopeParser;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.text.ParseException;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.springframework.transaction.annotation.Transactional;

/**
 * Administrative service for registering SMART-on-FHIR v2.0 confidential clients and managing
 * server JWK signing keys ({@code _admin.smart r/w}).
 *
 * @since 2026-12-21
 */
public class SmartAdminService {

    private static final ObjectMapper JSON = new ObjectMapper();

    private final SmartFeatureAvailability availability;
    private final SmartClientDao clientDao;
    private final SmartSigningKeyDao signingKeyDao;
    private final SmartKeyEnvelopeService envelopeService;
    private final SmartOriginValidator originValidator;
    private final SecurityInfoManager securityInfoManager;
    private final SmartAuditService auditService;
    private final Clock clock;

    public SmartAdminService(
            SmartFeatureAvailability availability,
            SmartClientDao clientDao,
            SmartSigningKeyDao signingKeyDao,
            SmartKeyEnvelopeService envelopeService,
            SmartOriginValidator originValidator,
            SecurityInfoManager securityInfoManager,
            SmartAuditService auditService,
            Clock clock) {
        this.availability = Objects.requireNonNull(availability, "availability");
        this.clientDao = Objects.requireNonNull(clientDao, "clientDao");
        this.signingKeyDao = Objects.requireNonNull(signingKeyDao, "signingKeyDao");
        this.envelopeService = Objects.requireNonNull(envelopeService, "envelopeService");
        this.originValidator = originValidator != null ? originValidator : new SmartOriginValidator();
        this.securityInfoManager = Objects.requireNonNull(securityInfoManager, "securityInfoManager");
        this.auditService = auditService;
        this.clock = clock != null ? clock : Clock.systemUTC();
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
     * Registers or updates a confidential SMART client after validating HTTPS redirect URIs,
     * allowed scopes, and cryptographic credentials ({@code _admin.smart w}).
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
        requireAdmin(admin, "w");
        validateClientMetadata(clientId, displayName, redirectUris);
        String normalizedScopes = SmartScopeParser.format(SmartScopeParser.parse(allowedScopes));
        String secretHash = resolveClientSecretHash(authMethod, rawClientSecret, jwksUri, jwksJson);

        Instant now = clock.instant();
        SmartClient client = clientDao.findByClientId(clientId).orElseGet(SmartClient::new);
        boolean isNew = client.getId() == null;
        client.setClientId(clientId);
        client.setDisplayName(displayName.trim());
        client.setAuthMethod(authMethod);
        client.setClientSecretHash(secretHash);
        client.setJwksUri(trimToNull(jwksUri));
        client.setJwksJson(trimToNull(jwksJson));
        client.setRedirectUrisJson(serializeRedirectUris(redirectUris));
        client.setAllowedScopes(normalizedScopes);
        client.setEnabled(true);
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
        if (auditService != null) {
            auditService.record(admin.getLoggedInProviderNo(), null, "SMART_CLIENT_REGISTER",
                    "ADMIN", clientId, "SUCCESS", null, null);
        }
        return client;
    }

    private void validateClientMetadata(String clientId, String displayName, List<String> redirectUris) {
        if (clientId == null || !clientId.matches("^[A-Za-z0-9._-]{3,128}$")) {
            throw new SmartProtocolException(400, "invalid_request", "Invalid client_id format");
        }
        if (displayName == null || displayName.isBlank() || displayName.length() > 128) {
            throw new SmartProtocolException(400, "invalid_request", "Invalid display_name");
        }
        if (redirectUris == null || redirectUris.isEmpty()) {
            throw new SmartProtocolException(400, "invalid_request", "At least one HTTPS redirect_uri is required");
        }
        for (String uri : redirectUris) {
            originValidator.validateHttpsUri(uri, "redirect_uri");
        }
    }

    private String resolveClientSecretHash(
            String authMethod, String rawClientSecret, String jwksUri, String jwksJson) {
        if (SmartClient.AUTH_PRIVATE_KEY_JWT.equals(authMethod)) {
            validatePrivateKeyJwtMaterial(jwksUri, jwksJson);
            return null;
        }
        if (SmartClient.AUTH_CLIENT_SECRET_BASIC.equals(authMethod)) {
            return SmartSecretHasher.hashClientSecret(rawClientSecret);
        }
        throw new SmartProtocolException(400, "invalid_request", "Unsupported client auth_method");
    }

    private void validatePrivateKeyJwtMaterial(String jwksUri, String jwksJson) {
        if ((jwksJson == null || jwksJson.isBlank()) && (jwksUri == null || jwksUri.isBlank())) {
            throw new SmartProtocolException(
                    400, "invalid_request", "private_key_jwt client requires jwks_json or jwks_uri");
        }
        if (jwksUri != null && !jwksUri.isBlank()) {
            originValidator.validateHttpsUri(jwksUri, "jwks_uri");
        }
        if (jwksJson != null && !jwksJson.isBlank()) {
            try {
                JWKSet.parse(jwksJson);
            } catch (ParseException e) {
                throw new SmartProtocolException(400, "invalid_request", "Invalid inline JWKS JSON");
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

    /** Tells whether CARLOS has a key to sign identity tokens with. */
    @Transactional(readOnly = true)
    public boolean hasSigningKey() {
        return signingKeyDao.findPrimaryActiveKey().isPresent();
    }

    /** Lists the server's signing keys, newest first, after checking {@code _admin.smart r}. */
    @Transactional(readOnly = true)
    public List<SmartSigningKey> listSigningKeys(LoggedInInfo admin) {
        requireAdmin(admin, "r");
        return signingKeyDao.findActiveKeys();
    }

    /**
     * Makes, without storing it, the key that switching SMART on needs. The caller has checked
     * {@code _admin.ereferral w}, the right to switch SMART on: without this key that switch would
     * leave every application that signs clinicians in with an error, so {@code _admin.smart} is not
     * asked for. Replacing a key later does need it.
     *
     * @throws IllegalStateException when this server cannot encrypt the private key
     */
    public SmartSigningKey generateFirstSigningKey(String actor) {
        return envelopeService.generateSigningKey(null, actor, clock.instant());
    }

    /**
     * Stores the key made by {@link #generateFirstSigningKey}, unless another one was stored in the
     * meantime. Call it while holding the lock on the settings row, so that two saves cannot both store one.
     */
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

    /**
     * Generates and activates a new server JWK signing key
     * ({@link SmartKeyEnvelopeService#SIGNING_ALGORITHMS}).
     */
    @Transactional
    public SmartSigningKey rotateSigningKey(LoggedInInfo admin, String algorithm) {
        requireAdmin(admin, "w");
        Instant now = clock.instant();
        SmartSigningKey created = envelopeService.generateSigningKey(algorithm, admin.getLoggedInProviderNo(), now);
        signingKeyDao.persist(created);
        if (auditService != null) {
            auditService.record(admin.getLoggedInProviderNo(), null, "SMART_SIGNING_KEY_ROTATED",
                    "ADMIN", null, "SUCCESS", null, null);
        }
        return created;
    }

    /**
     * Signature type of the identity tokens CARLOS issues now, for the discovery document. Without a key
     * it is the type the first key will have.
     */
    @Transactional(readOnly = true)
    public String idTokenSigningAlgorithm() {
        if (!availability.isOntarioBillingRegion()) {
            return SmartKeyEnvelopeService.DEFAULT_SIGNING_ALGORITHM;
        }
        return signingKeyDao.findPrimaryActiveKey()
                .map(SmartSigningKey::getAlgorithm)
                .orElse(SmartKeyEnvelopeService.DEFAULT_SIGNING_ALGORITHM);
    }

    /**
     * Exports the public JWKS document served at {@code GET /fhir/r4/smart/jwks}.
     *
     * @return Map&lt;String, Object&gt; public JWK Set (never containing private material)
     */
    @Transactional(readOnly = true)
    public Map<String, Object> exportPublicJwks() {
        if (!availability.isOntarioBillingRegion()) {
            return Map.of("keys", List.of());
        }
        return envelopeService.exportPublicJwks(signingKeyDao.findActiveKeys());
    }

    private void requireAdmin(LoggedInInfo admin, String privilege) {
        if (!availability.isOntarioBillingRegion()) {
            throw new SmartProtocolException(404, "not_found", "SMART administration unavailable outside Ontario");
        }
        if (admin == null || !securityInfoManager.hasPrivilege(admin, SmartPrivileges.SMART_ADMIN, privilege, null)) {
            throw new SmartProtocolException(403, "access_denied", "Missing _admin.smart privilege");
        }
    }
}
