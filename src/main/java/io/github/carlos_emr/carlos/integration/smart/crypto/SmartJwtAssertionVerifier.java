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
package io.github.carlos_emr.carlos.integration.smart.crypto;

import com.nimbusds.jose.jwk.KeyUse;
import com.nimbusds.jose.jwk.KeyOperation;
import com.nimbusds.jose.jwk.Curve;
import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSVerifier;
import com.nimbusds.jose.crypto.ECDSAVerifier;
import com.nimbusds.jose.crypto.RSASSAVerifier;
import com.nimbusds.jose.jwk.ECKey;
import com.nimbusds.jose.jwk.JWK;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import io.github.carlos_emr.carlos.integration.smart.config.SmartProtocolException;
import io.github.carlos_emr.carlos.integration.smart.dao.SmartJtiReplayDao;
import io.github.carlos_emr.carlos.integration.smart.model.SmartClient;
import io.github.carlos_emr.carlos.integration.smart.service.SmartReplayProtectionService;
import java.text.ParseException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;

/**
 * RFC 7523 {@code private_key_jwt} client assertion verifier for SMART-on-FHIR v2.0.
 *
 * <p>Enforces {@code RS384} or {@code ES384} JWS signatures verified against the client's
 * registered or published JWKS ({@link SmartJwksCacheService}), exact {@code iss == sub == client_id}, single-element exact
 * {@code aud == tokenEndpoint}, bounded expiration ({@code <= 5 minutes}), and atomic single-use
 * {@code jti} replay prevention committed via {@link SmartReplayProtectionService}
 * ({@code REQUIRES_NEW}).</p>
 *
 * @since 2026-12-21
 */
public class SmartJwtAssertionVerifier {

    /** RFC 7523 client assertion type constant. */
    public static final String CLIENT_ASSERTION_TYPE_JWT_BEARER =
            "urn:ietf:params:oauth:client-assertion-type:jwt-bearer";

    private static final Set<JWSAlgorithm> ALLOWED_ALGORITHMS = Set.of(JWSAlgorithm.RS384, JWSAlgorithm.ES384);
    private static final Duration MAX_ASSERTION_LIFETIME = Duration.ofMinutes(5);
    private static final Duration CLOCK_SKEW = Duration.ofSeconds(30);

    private final SmartReplayProtectionService replayProtectionService;
    private final SmartJwksCacheService publishedKeys;
    private final Clock clock;

    static final int MAX_JWKS_KEYS = 32;
    static final int MAX_JWKS_BYTES = 256 * 1024;
    private static final int MIN_RSA_BITS = 2048;
    private static final int MAX_RSA_BITS = 8192;
    /**
     * Constructs the verifier with inline and SSRF-hardened remote HTTPS JWKS support and a
     * rollback-safe {@code REQUIRES_NEW} replay-protection service.
     *
     * @param replayProtectionService SmartReplayProtectionService REQUIRES_NEW replay helper
     * @param clock                   Clock UTC clock
     */
    public SmartJwtAssertionVerifier(SmartReplayProtectionService replayProtectionService, Clock clock) {
        this(replayProtectionService, new SmartJwksCacheService(clock), clock);
    }

    /**
     * Constructs the verifier with a pluggable remote JWKS fetcher and rollback-safe
     * {@code REQUIRES_NEW} replay-protection service.
     *
     * @param replayProtectionService SmartReplayProtectionService REQUIRES_NEW replay helper
     * @param remoteJwksFetcher       Function mapping validated HTTPS {@code jwks_uri} to JWKS JSON
     * @param clock                   Clock UTC clock
     */
    public SmartJwtAssertionVerifier(
            SmartReplayProtectionService replayProtectionService,
            Function<String, String> remoteJwksFetcher,
            Clock clock) {
        this(replayProtectionService, remoteJwksFetcher == null
                ? new SmartJwksCacheService(clock)
                : new SmartJwksCacheService(
                        uri -> new SmartJwksCacheService.Download(remoteJwksFetcher.apply(uri), null), clock), clock);
    }

    /**
     * Constructs the verifier with the cache of published key sets and rollback-safe
     * {@code REQUIRES_NEW} replay-protection service.
     *
     * @param replayProtectionService SmartReplayProtectionService REQUIRES_NEW replay helper
     * @param publishedKeys           SmartJwksCacheService key sets published at a {@code jwks_uri}
     * @param clock                   Clock UTC clock
     */
    public SmartJwtAssertionVerifier(
            SmartReplayProtectionService replayProtectionService,
            SmartJwksCacheService publishedKeys,
            Clock clock) {
        this.replayProtectionService = Objects.requireNonNull(replayProtectionService, "replayProtectionService");
        this.publishedKeys = Objects.requireNonNull(publishedKeys, "publishedKeys");
        this.clock = clock != null ? clock : Clock.systemUTC();
    }

    /**
     * Constructs the verifier directly from a {@link SmartJtiReplayDao} (convenience constructor
     * for unit tests).
     *
     * @param jtiReplayDao SmartJtiReplayDao replay-prevention DAO
     * @param clock        Clock UTC clock
     */
    public SmartJwtAssertionVerifier(SmartJtiReplayDao jtiReplayDao, Clock clock) {
        this(new SmartReplayProtectionService(null, Objects.requireNonNull(jtiReplayDao, "jtiReplayDao")),
                new SmartJwksCacheService(clock), clock);
    }

    /**
     * Constructs the verifier directly from a {@link SmartJtiReplayDao} and remote JWKS fetcher.
     *
     * @param jtiReplayDao      SmartJtiReplayDao replay-prevention DAO
     * @param remoteJwksFetcher Function mapping validated HTTPS {@code jwks_uri} to JWKS JSON
     * @param clock             Clock UTC clock
     */
    public SmartJwtAssertionVerifier(
            SmartJtiReplayDao jtiReplayDao,
            Function<String, String> remoteJwksFetcher,
            Clock clock) {
        this(new SmartReplayProtectionService(null, Objects.requireNonNull(jtiReplayDao, "jtiReplayDao")),
                remoteJwksFetcher, clock);
    }

    /**
     * Verifies a {@code private_key_jwt} assertion and consumes its {@code jti} atomically.
     *
     * @param client          SmartClient registered confidential client
     * @param assertionType   String submitted {@code client_assertion_type}
     * @param rawAssertion    String compact JWS {@code client_assertion}
     * @param tokenEndpoint   String canonical token endpoint URI expected in {@code aud}
     */
    public void verify(
            SmartClient client,
            String assertionType,
            String rawAssertion,
            String tokenEndpoint) {
        Objects.requireNonNull(client, "client");
        if (!CLIENT_ASSERTION_TYPE_JWT_BEARER.equals(assertionType)) {
            throw new SmartProtocolException(401, "invalid_client", "Unsupported client_assertion_type");
        }
        if (rawAssertion == null || rawAssertion.isBlank() || rawAssertion.length() > 16_384) {
            throw new SmartProtocolException(401, "invalid_client", "Missing or oversized client_assertion");
        }

        SignedJWT jwt;
        JWTClaimsSet claims;
        try {
            jwt = SignedJWT.parse(rawAssertion);
            claims = jwt.getJWTClaimsSet();
        } catch (ParseException e) {
            throw new SmartProtocolException(401, "invalid_client", "Malformed client_assertion JWT");
        }

        JWSAlgorithm alg = jwt.getHeader().getAlgorithm();
        if (alg == null || !ALLOWED_ALGORITHMS.contains(alg)) {
            throw new SmartProtocolException(401, "invalid_client", "Unsupported client_assertion algorithm");
        }

        String clientId = client.getClientId();
        if (!clientId.equals(claims.getIssuer()) || !clientId.equals(claims.getSubject())) {
            throw new SmartProtocolException(401, "invalid_client", "Assertion iss/sub mismatch");
        }

        List<String> audiences = claims.getAudience();
        if (audiences == null || audiences.size() != 1 || !tokenEndpoint.equals(audiences.getFirst())) {
            throw new SmartProtocolException(401, "invalid_client", "Assertion audience mismatch");
        }

        Instant now = clock.instant();
        Date expDate = claims.getExpirationTime();
        if (expDate == null) {
            throw new SmartProtocolException(401, "invalid_client", "Assertion missing exp");
        }
        Instant exp = expDate.toInstant();
        if (!exp.isAfter(now.minus(CLOCK_SKEW))) {
            throw new SmartProtocolException(401, "invalid_client", "Assertion expired");
        }
        if (exp.isAfter(now.plus(MAX_ASSERTION_LIFETIME).plus(CLOCK_SKEW))) {
            throw new SmartProtocolException(401, "invalid_client", "Assertion lifetime exceeds 5 minutes");
        }
        Date nbfDate = claims.getNotBeforeTime();
        if (nbfDate != null && nbfDate.toInstant().isAfter(now.plus(CLOCK_SKEW))) {
            throw new SmartProtocolException(401, "invalid_client", "Assertion not yet valid");
        }
        Date iatDate = claims.getIssueTime();
        if (iatDate != null && iatDate.toInstant().isAfter(now.plus(CLOCK_SKEW))) {
            throw new SmartProtocolException(401, "invalid_client", "Assertion iat in future");
        }

        String jti = claims.getJWTID();
        if (jti == null || jti.isBlank() || jti.length() > 256) {
            throw new SmartProtocolException(401, "invalid_client", "Assertion missing valid jti");
        }

        verifyWithKeysOf(client, jwt, alg);

        String jtiHash = SmartSecretHasher.sha256Hex(jti);
        // Retain the jti through exp + CLOCK_SKEW so an assertion cannot be replayed during the skew window.
        if (!replayProtectionService.recordJtiIfFresh(clientId, jtiHash, exp.plus(CLOCK_SKEW), now)) {
            throw new SmartProtocolException(401, "invalid_client", "Client assertion jti replay detected");
        }
    }

    private void verifyWithKeysOf(SmartClient client, SignedJWT jwt, JWSAlgorithm alg) {
        boolean registered = client.getJwksJson() != null && !client.getJwksJson().isBlank();
        if (registered || client.getJwksUri() == null || client.getJwksUri().isBlank()) {
            verifySignature(jwt, parseRegisteredJwks(client.getJwksJson()), alg);
            return;
        }
        JWKSet keys = publishedKeys.current(client);
        if (keys == null) {
            throw new SmartProtocolException(401, "invalid_client", "Client has no valid registered JWKS");
        }
        try {
            verifySignature(jwt, keys, alg);
        } catch (SmartProtocolException notSignedWithTheseKeys) {
            // The partner may have replaced its keys since the last download.
            JWKSet newer = publishedKeys.newerThan(keys, client);
            if (newer == null) {
                throw notSignedWithTheseKeys;
            }
            verifySignature(jwt, newer, alg);
        }
    }

    private static JWKSet parseRegisteredJwks(String rawJson) {
        if (rawJson == null || rawJson.isBlank() || rawJson.length() > MAX_JWKS_BYTES) {
            throw new SmartProtocolException(401, "invalid_client", "Client has no valid registered JWKS");
        }
        try {
            JWKSet parsed = JWKSet.parse(rawJson);
            if (parsed.getKeys().size() > MAX_JWKS_KEYS) {
                throw new SmartProtocolException(401, "invalid_client", "Client JWKS exceeds maximum key count");
            }
            return parsed;
        } catch (ParseException e) {
            throw new SmartProtocolException(401, "invalid_client", "Registered client JWKS is invalid");
        }
    }

    private static void verifySignature(SignedJWT jwt, JWKSet jwkSet, JWSAlgorithm alg) {
        String kid = jwt.getHeader().getKeyID();
        List<JWK> candidates = jwkSet.getKeys().stream()
                .filter(k -> kid == null || kid.isBlank() || kid.equals(k.getKeyID()))
                .toList();
        if (candidates.isEmpty()) {
            throw new SmartProtocolException(401, "invalid_client", "No matching JWK found for kid");
        }
        for (JWK candidate : candidates) {
            try {
                JWSVerifier verifier = buildVerifier(candidate, alg);
                if (verifier != null && jwt.verify(verifier)) {
                    return;
                }
            } catch (JOSEException ignored) {
                // Try remaining candidate keys before failing closed.
            }
        }
        throw new SmartProtocolException(401, "invalid_client", "Client assertion signature verification failed");
    }

    private static JWSVerifier buildVerifier(JWK jwk, JWSAlgorithm alg) throws JOSEException {
        if (jwk.getKeyUse() != null && !KeyUse.SIGNATURE.equals(jwk.getKeyUse())) {
            return null;
        }
        if (jwk.getKeyOperations() != null && !jwk.getKeyOperations().isEmpty()
                && !jwk.getKeyOperations().contains(KeyOperation.VERIFY)) {
            return null;
        }
        if (jwk.getAlgorithm() != null && !alg.getName().equals(jwk.getAlgorithm().getName())) {
            return null;
        }
        if (JWSAlgorithm.ES384.equals(alg) && jwk instanceof ECKey ecKey) {
            if (!Curve.P_384.equals(ecKey.getCurve())) {
                return null;
            }
            return new ECDSAVerifier(ecKey.toPublicJWK());
        }
        if (JWSAlgorithm.RS384.equals(alg) && jwk instanceof RSAKey rsaKey) {
            int bits = rsaKey.size();
            if (bits < MIN_RSA_BITS || bits > MAX_RSA_BITS) {
                return null;
            }
            return new RSASSAVerifier(rsaKey.toPublicJWK());
        }
        return null;
    }

    public static boolean supportsClientAssertion(JWK key) {
        for (JWSAlgorithm algorithm : ALLOWED_ALGORITHMS) {
            try {
                if (buildVerifier(key, algorithm) != null) {
                    return true;
                }
            } catch (JOSEException ignored) {
                // A key that cannot initialize the verifier is unusable for this algorithm.
            }
        }
        return false;
    }

    /** A changed registration must not reuse the partner's former verification keys. */
    public void invalidateClientJwks(String clientId) {
        publishedKeys.invalidate(clientId);
    }
}
