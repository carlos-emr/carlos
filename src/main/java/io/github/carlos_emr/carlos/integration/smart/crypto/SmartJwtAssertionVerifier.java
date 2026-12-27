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

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSVerifier;
import com.nimbusds.jose.crypto.ECDSAVerifier;
import com.nimbusds.jose.crypto.RSASSAVerifier;
import com.nimbusds.jose.jwk.Curve;
import com.nimbusds.jose.jwk.ECKey;
import com.nimbusds.jose.jwk.JWK;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.KeyOperation;
import com.nimbusds.jose.jwk.KeyUse;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import io.github.carlos_emr.carlos.integration.smart.config.SmartProtocolException;
import io.github.carlos_emr.carlos.integration.smart.dao.SmartJtiReplayDao;
import io.github.carlos_emr.carlos.integration.smart.model.SmartClient;
import io.github.carlos_emr.carlos.integration.smart.protocol.SmartOriginValidator;
import io.github.carlos_emr.carlos.integration.smart.service.SmartReplayProtectionService;
import io.github.carlos_emr.carlos.utility.ValidatedHttpEndpoint;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.text.ParseException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import org.apache.hc.client5.http.classic.methods.HttpGet;
import org.apache.hc.client5.http.config.ConnectionConfig;
import org.apache.hc.client5.http.config.RequestConfig;
import org.apache.hc.client5.http.impl.classic.CloseableHttpClient;
import org.apache.hc.client5.http.impl.classic.HttpClients;
import org.apache.hc.client5.http.impl.io.PoolingHttpClientConnectionManagerBuilder;
import org.apache.hc.client5.http.ssl.ClientTlsStrategyBuilder;
import org.apache.hc.client5.http.ssl.HostnameVerificationPolicy;
import org.apache.hc.client5.http.ssl.HttpsSupport;
import org.apache.hc.core5.http.ClassicHttpResponse;
import org.apache.hc.core5.http.HttpEntity;
import org.apache.hc.core5.http.ssl.TLS;
import org.apache.hc.core5.ssl.SSLContexts;
import org.apache.hc.core5.util.Timeout;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * RFC 7523 {@code private_key_jwt} client assertion verifier for SMART-on-FHIR v2.0.
 *
 * <p>Enforces {@code RS384} or {@code ES384} JWS signatures verified against the client's
 * registered JWKS (with bounded Caffeine caching, negative failure caching, rate-limited unknown
 * {@code kid} refresh, and pinned-DNS HTTPS transport via {@link ValidatedHttpEndpoint}), exact
 * {@code iss == sub == client_id}, single-element exact {@code aud == tokenEndpoint}, bounded
 * expiration ({@code <= 5 minutes}), and atomic single-use {@code jti} replay prevention committed
 * via {@link SmartReplayProtectionService} ({@code REQUIRES_NEW}).</p>
 *
 * @since 2026-12-21
 */
public class SmartJwtAssertionVerifier {

    private static final Logger LOG = LogManager.getLogger(SmartJwtAssertionVerifier.class);

    /** RFC 7523 client assertion type constant. */
    public static final String CLIENT_ASSERTION_TYPE_JWT_BEARER =
            "urn:ietf:params:oauth:client-assertion-type:jwt-bearer";

    private static final Set<JWSAlgorithm> ALLOWED_ALGORITHMS = Set.of(JWSAlgorithm.RS384, JWSAlgorithm.ES384);
    private static final Duration MAX_ASSERTION_LIFETIME = Duration.ofMinutes(5);
    private static final Duration CLOCK_SKEW = Duration.ofSeconds(30);
    private static final Duration REMOTE_JWKS_CACHE_TTL = Duration.ofMinutes(10);
    private static final Duration REMOTE_JWKS_MIN_REFRESH_INTERVAL = Duration.ofSeconds(30);
    private static final int MAX_JWKS_CACHE_ENTRIES = 500;
    private static final int REFRESH_LOCK_STRIPES = 64;

    private final SmartReplayProtectionService replayProtectionService;
    private final Function<String, String> remoteJwksFetcher;
    private final Clock clock;
    private final Cache<String, CachedJwks> remoteJwksCache;
    private final Object[] refreshLocks = createRefreshLocks();

    private static final int MAX_JWKS_KEYS = 32;
    private static final int MAX_JWKS_BYTES = 256 * 1024;
    private static final int JWKS_TIMEOUT_MS = 5_000;
    private static final long JWKS_TOTAL_DEADLINE_NANOS = Duration.ofSeconds(10).toNanos();
    private static final int MIN_RSA_BITS = 2048;

    private static final SmartOriginValidator DEFAULT_ORIGIN_VALIDATOR = new SmartOriginValidator();

    private record CachedJwks(JWKSet jwkSet, Instant fetchedAt, Instant lastRefreshAttemptAt) {
    }

    private static Object[] createRefreshLocks() {
        Object[] locks = new Object[REFRESH_LOCK_STRIPES];
        for (int i = 0; i < locks.length; i++) {
            locks[i] = new Object();
        }
        return locks;
    }

    /**
     * Constructs the verifier with inline and SSRF-hardened remote HTTPS JWKS support and a
     * rollback-safe {@code REQUIRES_NEW} replay-protection service.
     *
     * @param replayProtectionService SmartReplayProtectionService REQUIRES_NEW replay helper
     * @param clock                   Clock UTC clock
     */
    public SmartJwtAssertionVerifier(SmartReplayProtectionService replayProtectionService, Clock clock) {
        this(replayProtectionService, SmartJwtAssertionVerifier::fetchRemoteJwksDefault, clock);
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
        this.replayProtectionService = Objects.requireNonNull(replayProtectionService, "replayProtectionService");
        this.remoteJwksFetcher = remoteJwksFetcher != null
                ? remoteJwksFetcher
                : SmartJwtAssertionVerifier::fetchRemoteJwksDefault;
        this.clock = clock != null ? clock : Clock.systemUTC();
        this.remoteJwksCache = Caffeine.newBuilder()
                .maximumSize(MAX_JWKS_CACHE_ENTRIES)
                .expireAfterWrite(REMOTE_JWKS_CACHE_TTL)
                .build();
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
                SmartJwtAssertionVerifier::fetchRemoteJwksDefault, clock);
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

        JWKSet jwkSet = resolveClientJwks(client, jwt.getHeader().getKeyID(), now);
        verifySignature(jwt, jwkSet, alg);

        String jtiHash = SmartSecretHasher.sha256Hex(jti);
        // Retain the jti through exp + CLOCK_SKEW so an assertion cannot be replayed during the skew window.
        if (!replayProtectionService.recordJtiIfFresh(clientId, jtiHash, exp.plus(CLOCK_SKEW), now)) {
            throw new SmartProtocolException(401, "invalid_client", "Client assertion jti replay detected");
        }
    }

    /**
     * Evicts any cached remote JWKS entries for the specified {@code clientId}.
     *
     * @param clientId String client identifier whose remote JWKS cache should be cleared
     */
    public void invalidateClientJwks(String clientId) {
        if (clientId == null || clientId.isBlank()) {
            return;
        }
        String prefix = clientId + "|";
        remoteJwksCache.asMap().keySet().removeIf(k -> k.startsWith(prefix));
    }

    private JWKSet resolveClientJwks(SmartClient client, String requestedKid, Instant now) {
        String inlineJson = client.getJwksJson();
        if (inlineJson != null && !inlineJson.isBlank()) {
            return parseJwksJson(inlineJson);
        }
        String jwksUri = client.getJwksUri();
        if (jwksUri == null || jwksUri.isBlank()) {
            throw new SmartProtocolException(401, "invalid_client", "Client has no valid registered JWKS");
        }
        String cacheKey = client.getClientId() + "|" + jwksUri.trim();
        CachedJwks entry = remoteJwksCache.getIfPresent(cacheKey);
        if (entry == null || needsJwksRefresh(entry, requestedKid, now)) {
            Object stripeLock = refreshLocks[Math.floorMod(cacheKey.hashCode(), REFRESH_LOCK_STRIPES)];
            synchronized (stripeLock) {
                CachedJwks current = remoteJwksCache.getIfPresent(cacheKey);
                if (current == null) {
                    CachedJwks fetched = fetchAndParseRemoteJwks(jwksUri, now);
                    remoteJwksCache.put(cacheKey, fetched);
                    entry = fetched;
                } else if (needsJwksRefresh(current, requestedKid, now)) {
                    CachedJwks fetched = fetchAndParseRemoteJwks(jwksUri, now);
                    // On an unknown-kid forced refresh, do not clobber a valid unexpired cached
                    // JWKSet with a transient upstream failure; record the attempt timestamp only.
                    boolean currentUnexpiredValid = current.jwkSet() != null
                            && now.isBefore(current.fetchedAt().plus(REMOTE_JWKS_CACHE_TTL));
                    if (fetched.jwkSet() == null && currentUnexpiredValid) {
                        CachedJwks preserved = new CachedJwks(current.jwkSet(), current.fetchedAt(), now);
                        remoteJwksCache.put(cacheKey, preserved);
                        entry = preserved;
                    } else {
                        remoteJwksCache.put(cacheKey, fetched);
                        entry = fetched;
                    }
                } else {
                    entry = current;
                }
            }
        }
        if (entry == null || entry.jwkSet() == null) {
            throw new SmartProtocolException(401, "invalid_client", "Client has no valid registered JWKS");
        }
        return entry.jwkSet();
    }

    private static boolean needsJwksRefresh(CachedJwks entry, String requestedKid, Instant now) {
        if (entry == null) {
            return true;
        }
        if (now.isBefore(entry.lastRefreshAttemptAt().plus(REMOTE_JWKS_MIN_REFRESH_INTERVAL))) {
            return false;
        }
        if (!now.isBefore(entry.fetchedAt().plus(REMOTE_JWKS_CACHE_TTL))) {
            return true;
        }
        if (entry.jwkSet() == null) {
            return true;
        }
        return requestedKid != null && !requestedKid.isBlank() && !containsKid(entry.jwkSet(), requestedKid);
    }

    private CachedJwks fetchAndParseRemoteJwks(String jwksUri, Instant now) {
        try {
            String rawJson = remoteJwksFetcher.apply(jwksUri);
            if (rawJson == null || rawJson.isBlank() || rawJson.length() > MAX_JWKS_BYTES) {
                return new CachedJwks(null, now, now);
            }
            return new CachedJwks(parseJwksJson(rawJson), now, now);
        } catch (RuntimeException ex) {
            LOG.warn("Remote SMART JWKS fetch failed ({})", ex.getClass().getSimpleName());
            // Negative-cache remote fetch/validation errors to prevent outbound fetch amplification.
            return new CachedJwks(null, now, now);
        }
    }

    private static boolean containsKid(JWKSet jwkSet, String kid) {
        return jwkSet.getKeys().stream().anyMatch(k -> kid.equals(k.getKeyID()));
    }

    private static JWKSet parseJwksJson(String rawJson) {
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

    /** Checks whether a registered key can verify at least one permitted client assertion algorithm. */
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
            if (rsaKey.size() < MIN_RSA_BITS) {
                return null;
            }
            return new RSASSAVerifier(rsaKey.toPublicJWK());
        }
        return null;
    }

    /**
     * Fetches a remote HTTPS JWKS document using CARLOS's single-resolution pinned-DNS HTTP client
     * ({@link ValidatedHttpEndpoint#pinnedDnsResolver()}) to eliminate DNS-rebinding TOCTOU SSRF.
     *
     * @param rawJwksUri String client-registered HTTPS {@code jwks_uri}
     * @return String raw JWKS JSON body, or {@code null} on non-200, oversized, or network failure
     */
    static String fetchRemoteJwksDefault(String rawJwksUri) {
        java.net.URI validatedUri = DEFAULT_ORIGIN_VALIDATOR.validateHttpsUri(rawJwksUri, "jwks_uri");
        if (validatedUri.getRawQuery() != null) {
            return null;
        }
        ValidatedHttpEndpoint endpoint;
        try {
            endpoint = ValidatedHttpEndpoint.resolve(validatedUri.toString(), null);
        } catch (ValidatedHttpEndpoint.ValidationException e) {
            return null;
        }
        if (!endpoint.isHttps()) {
            return null;
        }
        long deadlineNanos = System.nanoTime() + JWKS_TOTAL_DEADLINE_NANOS;
        ConnectionConfig connConfig = ConnectionConfig.custom()
                .setConnectTimeout(Timeout.ofMilliseconds(JWKS_TIMEOUT_MS))
                .setSocketTimeout(Timeout.ofMilliseconds(JWKS_TIMEOUT_MS))
                .build();
        var connManager = PoolingHttpClientConnectionManagerBuilder.create()
                .setDnsResolver(endpoint.pinnedDnsResolver())
                .setTlsSocketStrategy(ClientTlsStrategyBuilder.create()
                        .setTlsVersions(TLS.V_1_2, TLS.V_1_3)
                        .setSslContext(SSLContexts.createDefault())
                        .setHostVerificationPolicy(HostnameVerificationPolicy.BOTH)
                        .setHostnameVerifier(HttpsSupport.getDefaultHostnameVerifier())
                        .buildClassic())
                .setDefaultConnectionConfig(connConfig)
                .build();
        RequestConfig requestConfig = RequestConfig.custom()
                .setConnectionRequestTimeout(Timeout.ofMilliseconds(JWKS_TIMEOUT_MS))
                .setResponseTimeout(Timeout.ofMilliseconds(JWKS_TIMEOUT_MS))
                .setRedirectsEnabled(false)
                .build();
        try (CloseableHttpClient client = HttpClients.custom()
                .setConnectionManager(connManager)
                .setDefaultRequestConfig(requestConfig)
                .disableRedirectHandling()
                .disableAutomaticRetries()
                .disableCookieManagement()
                .build()) {
            HttpGet get = new HttpGet(endpoint.uri());
            get.setHeader("Accept", "application/jwk-set+json, application/json");
            return client.execute(get, response -> readBoundedJwksBody(response, get, deadlineNanos));
        } catch (IOException e) {
            return null;
        }
    }

    private static String readBoundedJwksBody(ClassicHttpResponse response, HttpGet request, long deadlineNanos)
            throws IOException {
        if (response.getCode() != 200) {
            // HttpClient otherwise drains an unbounded error response on handler return.
            request.cancel();
            return null;
        }
        if (System.nanoTime() > deadlineNanos) {
            request.cancel();
            return null;
        }
        HttpEntity entity = response.getEntity();
        if (entity == null) {
            return null;
        }
        try (InputStream in = entity.getContent();
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            if (in == null) {
                return null;
            }
            byte[] buf = new byte[4096];
            int total = 0;
            int read;
            while ((read = in.read(buf)) != -1) {
                if (System.nanoTime() > deadlineNanos) {
                    request.cancel();
                    return null;
                }
                total += read;
                if (total > MAX_JWKS_BYTES) {
                    request.cancel();
                    return null;
                }
                out.write(buf, 0, read);
            }
            return out.toString(StandardCharsets.UTF_8);
        }
    }
}
