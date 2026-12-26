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
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nimbusds.jose.jwk.JWKSet;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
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
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Supplier;
import java.util.stream.Stream;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Administrative service for registering SMART-on-FHIR v2.0 confidential clients and managing
 * server JWK signing keys ({@code _admin.smart r/w}).
 *
 * @since 2026-12-21
 */
public class SmartAdminService {

    private static final ObjectMapper JSON = new ObjectMapper();

    /**
     * How long applications can still fetch a key after it was replaced: the longest life of an identity
     * token plus five minutes for clocks that differ. OpenID Connect Core 10.1.1 asks to keep a replaced
     * key published for a while; afterwards nothing it signed is valid any more.
     */
    private static final Duration PUBLISHED_AFTER_REPLACEMENT =
            Duration.ofSeconds(SmartAuthorizationService.MAX_ACCESS_TOKEN_SECONDS).plusMinutes(5);

    /**
     * A signing key applications can fetch.
     *
     * @param key   the stored key
     * @param until when it stops being published; null for the key in use
     */
    public record PublishedKey(SmartSigningKey key, Instant until) {
    }

    /** A key that was not withdrawn, and when it was replaced; null for the key in use. */
    private record TrustedKey(SmartSigningKey key, Instant replacedAt) {
    }

    private final SmartFeatureAvailability availability;
    private final SmartClientDao clientDao;
    private final SmartSigningKeyDao signingKeyDao;
    private final SmartKeyEnvelopeService envelopeService;
    private final SmartGrantRevocationCollaborator grantRevocation;
    private final SmartOriginValidator originValidator;
    private final SecurityInfoManager securityInfoManager;
    private final SmartAuditService auditService;
    private final Clock clock;

    public SmartAdminService(
            SmartFeatureAvailability availability,
            SmartClientDao clientDao,
            SmartSigningKeyDao signingKeyDao,
            SmartKeyEnvelopeService envelopeService,
            SmartGrantRevocationCollaborator grantRevocation,
            SmartOriginValidator originValidator,
            SecurityInfoManager securityInfoManager,
            SmartAuditService auditService,
            Clock clock) {
        this.availability = Objects.requireNonNull(availability, "availability");
        this.clientDao = Objects.requireNonNull(clientDao, "clientDao");
        this.signingKeyDao = Objects.requireNonNull(signingKeyDao, "signingKeyDao");
        this.envelopeService = Objects.requireNonNull(envelopeService, "envelopeService");
        this.grantRevocation = Objects.requireNonNull(grantRevocation, "grantRevocation");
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
     *
     * <p>A save that takes a scope away or changes how or where the application connects also ends the access
     * it has now, in the same transaction, so that a clinician has to open it again under the new entry.
     * {@code READ_COMMITTED}, because that end waits for a refresh in progress and must then see its new
     * token; on the default snapshot MariaDB 11.8 refuses such a write with error 1020.</p>
     *
     * @throws SmartClientEntryException when an entry is not acceptable
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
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
        String normalizedScopes = accept("allowedScopes", "smart.admin.error.scopes",
                () -> SmartScopeParser.format(SmartScopeParser.parse(allowedScopes)));
        String secretHash = resolveClientSecretHash(authMethod, rawClientSecret, jwksUri, jwksJson);

        Instant now = clock.instant();
        SmartClient client = clientDao.findByClientId(clientId).orElseGet(SmartClient::new);
        if (client.getId() == null && isRegisteredInOtherLetters(clientId)) {
            throw new SmartClientEntryException("clientId", "smart.admin.error.clientIdCase");
        }
        boolean isNew = client.getId() == null;
        boolean endsAccess = !isNew && !(SmartScopeParser.covers(normalizedScopes, client.getAllowedScopes())
                && connectsAsBefore(client, authMethod, rawClientSecret, jwksUri, jwksJson, redirectUris));
        client.setClientId(clientId);
        client.setDisplayName(displayName.trim());
        client.setAuthMethod(authMethod);
        client.setClientSecretHash(secretHash);
        client.setJwksUri(trimToNull(jwksUri));
        client.setJwksJson(trimToNull(jwksJson));
        client.setRedirectUrisJson(serializeRedirectUris(redirectUris));
        client.setAllowedScopes(normalizedScopes);
        if (isNew) {
            client.setEnabled(true);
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
        if (endsAccess && grantRevocation.revokeByClientId(clientId, "CLIENT_CHANGED") > 0 && auditService != null) {
            auditService.record(admin.getLoggedInProviderNo(), null, "SMART_CLIENT_GRANTS_REVOKED",
                    "ADMIN", clientId, "SUCCESS", null, null);
        }
        return client;
    }

    private static boolean connectsAsBefore(SmartClient registered, String authMethod, String rawClientSecret,
            String jwksUri, String jwksJson, List<String> redirectUris) {
        return registered.getAuthMethod().equals(authMethod)
                && (registered.getClientSecretHash() == null
                        || SmartSecretHasher.verifyClientSecret(rawClientSecret, registered.getClientSecretHash()))
                && Objects.equals(registered.getJwksUri(), trimToNull(jwksUri))
                && Objects.equals(registered.getJwksJson(), trimToNull(jwksJson))
                && Objects.equals(registered.getRedirectUrisJson(), serializeRedirectUris(redirectUris));
    }

    /** The unique key of the table ignores case, so the database takes only one of two such ids. */
    // Ids hold ASCII letters, digits, dots, hyphens and underscores only, so no language changes the comparison.
    @SuppressFBWarnings(value = "IMPROPER_UNICODE",
            justification = "Client ids hold ASCII letters, digits, dots, hyphens and underscores only")
    private boolean isRegisteredInOtherLetters(String clientId) {
        return clientDao.findAllOrdered().stream()
                .anyMatch(registered -> clientId.equalsIgnoreCase(registered.getClientId()));
    }

    private void validateClientMetadata(String clientId, String displayName, List<String> redirectUris) {
        if (clientId == null || !clientId.matches("^[A-Za-z0-9._-]{3,128}$")) {
            throw new SmartClientEntryException("clientId", "smart.admin.error.clientId");
        }
        if (displayName == null || displayName.isBlank() || displayName.length() > 128) {
            throw new SmartClientEntryException("displayName", "smart.admin.error.displayName");
        }
        if (redirectUris == null || redirectUris.isEmpty()) {
            throw new SmartClientEntryException("redirectUris", "smart.admin.error.redirectUris");
        }
        for (String uri : redirectUris) {
            accept("redirectUris", "smart.admin.error.redirectUris",
                    () -> originValidator.validateHttpsUri(uri, "redirect_uri"));
        }
    }

    private String resolveClientSecretHash(
            String authMethod, String rawClientSecret, String jwksUri, String jwksJson) {
        // Both are stored whichever method is chosen, so both are checked for either.
        validateKeySources(jwksUri, jwksJson);
        if (SmartClient.AUTH_PRIVATE_KEY_JWT.equals(authMethod)) {
            if (trimToNull(jwksJson) == null && trimToNull(jwksUri) == null) {
                throw new SmartClientEntryException("jwksJson", "smart.admin.error.keySetMissing");
            }
            return null;
        }
        if (SmartClient.AUTH_CLIENT_SECRET_BASIC.equals(authMethod)) {
            return accept("clientSecret", "smart.admin.error.clientSecret",
                    () -> SmartSecretHasher.hashClientSecret(rawClientSecret));
        }
        throw new SmartClientEntryException("authMethod", "smart.admin.error.authMethod");
    }

    private void validateKeySources(String jwksUri, String jwksJson) {
        if (trimToNull(jwksJson) != null) {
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

    /**
     * Finds the private part ({@code d}, or {@code priv} for newer key types) or shared value ({@code k})
     * of a key by name (RFC 7517 and 7518). The key parser would pass over a key of a type it does not know.
     */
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

    /** Lists the signing keys applications can fetch, newest first, after checking {@code _admin.smart r}. */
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

    /**
     * Waits for a change that another request has begun, then stores the dates worked out for keys replaced
     * before CARLOS noted when. Without them the change would count such a key as replaced today and publish
     * it again, perhaps the very key that was replaced because somebody else had copied it.
     */
    private void beginKeyChange(String actor) {
        signingKeyDao.lockForChange();
        Instant now = clock.instant();
        for (TrustedKey trusted : trustedKeys()) {
            if (trusted.key().getRetiredAt() == null && trusted.replacedAt() != null) {
                signingKeyDao.retire(trusted.key().getKid(), trusted.replacedAt(), actor, now);
            }
        }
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
     * Generates a new server JWK signing key ({@link SmartKeyEnvelopeService#SIGNING_ALGORITHMS}), signs
     * with it from now on and marks the earlier keys as replaced.
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public SmartSigningKey rotateSigningKey(LoggedInInfo admin, String algorithm) {
        requireAdmin(admin, "w");
        beginKeyChange(admin.getLoggedInProviderNo());
        SmartSigningKey created = replaceSigningKey(admin.getLoggedInProviderNo(), algorithm);
        if (auditService != null) {
            auditService.record(admin.getLoggedInProviderNo(), null, "SMART_SIGNING_KEY_ROTATED",
                    "ADMIN", null, "SUCCESS", null, null);
        }
        return created;
    }

    private SmartSigningKey replaceSigningKey(String actor, String algorithm) {
        Instant now = clock.instant();
        SmartSigningKey created = envelopeService.generateSigningKey(algorithm, actor, now);
        signingKeyDao.persist(created);
        signingKeyDao.retireOthers(created.getKid(), actor, now);
        return created;
    }

    /**
     * Ends the trust in a key at once, for a key that may have become known ({@code _admin.smart w}). When it
     * is the key in use, a new one of the same signature type takes over. A key withdrawn before stays as it is.
     */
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

    /**
     * Switches a registered application on or off ({@code _admin.smart w}). While it is off, CARLOS refuses
     * its launches, token requests and access tokens.
     */
    @Transactional
    public void setClientEnabled(LoggedInInfo admin, String clientId, boolean enabled) {
        requireAdmin(admin, "w");
        String actor = admin.getLoggedInProviderNo();
        if (clientDao.setEnabled(clientId, enabled, actor, clock.instant()) && auditService != null) {
            auditService.record(actor, null, enabled ? "SMART_CLIENT_ENABLED" : "SMART_CLIENT_DISABLED",
                    "ADMIN", clientId, "SUCCESS", null, null);
        }
    }

    /**
     * Signature types of the identity tokens CARLOS publishes verification keys for (distinct, newest first),
     * for the discovery documents. Without a published key it falls back to the active key or the type the
     * first key will have.
     *
     * @return List&lt;String&gt; distinct JWS signing algorithms for published verification keys
     */
    @Transactional(readOnly = true)
    public List<String> idTokenSigningAlgorithm() {
        if (!availability.isOntarioBillingRegion()) {
            return List.of(SmartKeyEnvelopeService.DEFAULT_SIGNING_ALGORITHM);
        }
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
        return envelopeService.exportPublicJwks(publishedKeys().stream().map(PublishedKey::key).toList());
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
