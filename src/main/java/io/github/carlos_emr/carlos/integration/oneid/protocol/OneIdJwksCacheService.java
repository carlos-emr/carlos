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
package io.github.carlos_emr.carlos.integration.oneid.protocol;

import com.fasterxml.jackson.databind.JsonNode;
import com.nimbusds.jose.jwk.RSAKey;

import javax.net.ssl.SSLContext;
import java.security.interfaces.RSAPublicKey;
import java.text.ParseException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Thread-safe, single-flight broker JWKS cache keyed by {@code (profileGeneration, issuer, jwksUrl)}.
 *
 * <p>Enforces:</p>
 * <ul>
 *   <li>1-hour cache TTL.</li>
 *   <li>Single-flight unknown-{@code kid} refresh throttled to at most once every 60 seconds per
 *       cache key with an observable miss counter.</li>
 *   <li>Single-flight means one result for everyone who waits: a caller that arrives while a fetch
 *       runs gets its keys, or its failure. A failure is remembered for a few seconds, so that a
 *       broker that does not answer is not asked again for each caller in turn.</li>
 *   <li>Strict duplicate-key JSON parsing before JWK evaluation.</li>
 *   <li>Rejection of duplicate {@code kid} entries, non-RSA keys, RSA keys smaller than 2048 bits,
 *       and incompatible {@code use}/{@code alg}/{@code key_ops} metadata.</li>
 *   <li>Fail-closed behavior when no trusted verifying key exists.</li>
 * </ul>
 *
 * @since 2026-12-05
 */
public class OneIdJwksCacheService {

    /** Cache entry TTL (1 hour). */
    public static final Duration CACHE_TTL = Duration.ofHours(1);

    /** Minimum interval between unknown-{@code kid} forced refreshes (60 seconds). */
    public static final Duration UNKNOWN_KID_REFRESH_MIN_INTERVAL = Duration.ofSeconds(60);

    /** How long a failed fetch answers for the callers that waited for it or come right after it. */
    static final Duration FAILURE_MEMORY = Duration.ofSeconds(5);

    /** Longest wait for the fetch of another caller: a little more than a fetch can take. */
    private static final Duration MAX_WAIT_FOR_REFRESH =
            OneIdPinnedHttpsTransport.DEFAULT_WALL_CLOCK_TIMEOUT.plusSeconds(3);

    private final OneIdPinnedHttpsTransport transport;
    private final Clock clock;
    private final Duration maxWaitForRefresh;
    private final ConcurrentHashMap<CacheKey, CacheEntry> cache = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<CacheKey, Instant> lastForcedRefreshAttempts = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<CacheKey, FailedFetch> failedFetches = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<CacheKey, ReentrantLock> refreshLocks = new ConcurrentHashMap<>();
    private final AtomicLong unknownKidMissCounter = new AtomicLong();

    /**
     * Cache key isolating JWKS snapshots per profile generation, issuer, and JWKS URL.
     */
    public record CacheKey(long profileGeneration, String issuer, String jwksUrl) {
        public CacheKey {
            Objects.requireNonNull(issuer, "issuer");
            Objects.requireNonNull(jwksUrl, "jwksUrl");
        }
    }

    private record CacheEntry(
            Map<String, RSAPublicKey> keysByKid,
            Instant fetchedAt,
            Instant expiresAt) {
    }

    private record FailedFetch(RuntimeException failure, Instant failedAt) {
        /** A clock that was set back does not make the failure last longer. */
        boolean isRecent(Instant now) {
            return !now.isBefore(failedAt) && now.isBefore(failedAt.plus(FAILURE_MEMORY));
        }
    }

    /**
     * Constructs the JWKS cache service.
     *
     * @param transport OneIdPinnedHttpsTransport pinned HTTPS transport
     * @param clock     Clock injectable UTC clock
     */
    public OneIdJwksCacheService(OneIdPinnedHttpsTransport transport, Clock clock) {
        this(transport, clock, MAX_WAIT_FOR_REFRESH);
    }

    OneIdJwksCacheService(OneIdPinnedHttpsTransport transport, Clock clock, Duration maxWaitForRefresh) {
        this.transport = Objects.requireNonNull(transport, "transport");
        this.clock = Objects.requireNonNull(clock, "clock");
        this.maxWaitForRefresh = Objects.requireNonNull(maxWaitForRefresh, "maxWaitForRefresh");
    }

    /**
     * Resolves a validated RSA (&gt;= 2048-bit) signing public key by {@code kid}, performing a
     * single-flight fetch on cache miss/expiry or a 60s-throttled forced refresh on unknown {@code kid}.
     * An unknown {@code kid} is refused only after a fetch that is already running has ended without it.
     *
     * @param key         CacheKey {@code (profileGeneration, issuer, jwksUrl)}
     * @param kid         String required JWS header {@code kid}
     * @param overrideSsl SSLContext optional dedicated OIDC mTLS SSL context
     * @return Optional&lt;RSAPublicKey&gt; trusted verifying key, or empty if absent/untrusted
     */
    public Optional<RSAPublicKey> resolveSigningKey(CacheKey key, String kid, SSLContext overrideSsl) {
        Objects.requireNonNull(key, "key");
        if (kid == null || kid.isBlank()) {
            return Optional.empty();
        }
        Instant now = clock.instant();
        CacheEntry entry = cache.get(key);
        if (entry != null && now.isBefore(entry.expiresAt())) {
            RSAPublicKey hit = entry.keysByKid().get(kid);
            if (hit != null) {
                return Optional.of(hit);
            }
            unknownKidMissCounter.incrementAndGet();
            CacheEntry refreshed = refreshSingleFlight(key, overrideSsl, kid);
            return refreshed == null ? Optional.empty() : Optional.ofNullable(refreshed.keysByKid().get(kid));
        }

        CacheEntry loaded = refreshSingleFlight(key, overrideSsl, null);
        if (loaded == null) {
            return Optional.empty();
        }
        RSAPublicKey found = loaded.keysByKid().get(kid);
        if (found == null) {
            unknownKidMissCounter.incrementAndGet();
        }
        return Optional.ofNullable(found);
    }

    /**
     * Evicts all cached JWKS entries (for example upon profile rotation or key withdrawal).
     */
    public void invalidateAll() {
        cache.clear();
        lastForcedRefreshAttempts.clear();
        failedFetches.clear();
    }

    /**
     * Returns cumulative count of unknown-{@code kid} cache misses for operational metrics.
     *
     * @return long miss count
     */
    public long getUnknownKidMissCount() {
        return unknownKidMissCounter.get();
    }

    /**
     * Returns the keys of one fetch to every caller that needs one at the same time.
     *
     * @param unknownKid String the {@code kid} a still valid key set lacks, or {@code null} when no
     *                   valid key set is cached
     */
    private CacheEntry refreshSingleFlight(CacheKey key, SSLContext overrideSsl, String unknownKid) {
        ReentrantLock lock = refreshLocks.computeIfAbsent(key, k -> new ReentrantLock());
        awaitTurn(lock);
        try {
            Instant now = clock.instant();
            // What another caller fetched while this one waited for its turn.
            CacheEntry existing = cache.get(key);
            if (existing != null && now.isBefore(existing.expiresAt())
                    && (unknownKid == null || existing.keysByKid().containsKey(unknownKid))) {
                return existing;
            }
            FailedFetch failed = failedFetches.get(key);
            if (failed != null && failed.isRecent(now)) {
                throw failed.failure();
            }
            if (unknownKid != null) {
                Instant lastAttempt = lastForcedRefreshAttempts.get(key);
                if (lastAttempt != null
                        && Duration.between(lastAttempt, now)
                        .compareTo(UNKNOWN_KID_REFRESH_MIN_INTERVAL) < 0) {
                    return existing;
                }
                // Record forced refresh timestamp BEFORE outbound HTTP call so failed fetches are also throttled.
                lastForcedRefreshAttempts.put(key, now);
            }

            try {
                CacheEntry updated = new CacheEntry(fetchKeys(key, overrideSsl), now, now.plus(CACHE_TTL));
                cache.put(key, updated);
                failedFetches.remove(key);
                return updated;
            } catch (RuntimeException failure) {
                // An interrupt ended this caller's request only: the next one asks for itself.
                if (!Thread.currentThread().isInterrupted()) {
                    failedFetches.put(key, new FailedFetch(failure, clock.instant()));
                }
                throw failure;
            }
        } finally {
            lock.unlock();
        }
    }

    private void awaitTurn(ReentrantLock lock) {
        boolean acquired = false;
        try {
            acquired = lock.tryLock(maxWaitForRefresh.toMillis(), TimeUnit.MILLISECONDS); // NOSONAR java:S2222 - the caller, refreshSingleFlight, unlocks it in its finally
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        if (!acquired) {
            throw new OneIdTokenValidationException(
                    OneIdTokenValidationException.Reason.JWKS_UNAVAILABLE,
                    "Gave up waiting for the running fetch of the broker JWKS");
        }
    }

    private Map<String, RSAPublicKey> fetchKeys(CacheKey key, SSLContext overrideSsl) {
        OneIdPinnedHttpsTransport.HttpResponseData response = transport.get(
                key.jwksUrl(), OneIdPinnedHttpsTransport.Lane.JWKS, overrideSsl, null);
        if (response.statusCode() != 200) {
            throw new OneIdTokenValidationException(
                    OneIdTokenValidationException.Reason.JWKS_UNAVAILABLE,
                    "Broker JWKS endpoint returned HTTP " + response.statusCode());
        }
        if (response.contentType() == null
                || !response.contentType().toLowerCase(Locale.ROOT).contains("json")) {
            throw new OneIdTokenValidationException(
                    OneIdTokenValidationException.Reason.JWKS_UNAVAILABLE,
                    "Broker JWKS endpoint returned non-JSON content type");
        }

        Map<String, RSAPublicKey> parsedKeys = parseAndValidateJwks(response.bodyBytes());
        if (parsedKeys.isEmpty()) {
            throw new OneIdTokenValidationException(
                    OneIdTokenValidationException.Reason.JWKS_INVALID,
                    "Broker JWKS contains zero valid RS256 signing keys (>= 2048 bits)");
        }
        return parsedKeys;
    }

    /**
     * Parses raw JWKS JSON bytes with strict duplicate-key detection and enforces RSA &gt;= 2048,
     * compatible {@code use}/{@code alg}/{@code key_ops}, and unique {@code kid} values.
     *
     * @param jwksBytes byte[] UTF-8 JWKS JSON payload
     * @return Map&lt;String, RSAPublicKey&gt; immutable map from {@code kid} to validated RSA public key
     */
    public static Map<String, RSAPublicKey> parseAndValidateJwks(byte[] jwksBytes) {
        JsonNode root;
        try {
            root = OneIdStrictJsonReader.parseStrictObject(jwksBytes, OneIdStrictJsonReader.MAX_OIDC_PAYLOAD_BYTES);
        } catch (IllegalArgumentException e) {
            throw new OneIdTokenValidationException(
                    OneIdTokenValidationException.Reason.JWKS_INVALID,
                    "Broker JWKS failed strict JSON parsing", e);
        }

        JsonNode keysNode = root.get("keys");
        if (keysNode == null || !keysNode.isArray()) {
            throw new OneIdTokenValidationException(
                    OneIdTokenValidationException.Reason.JWKS_INVALID,
                    "Broker JWKS missing 'keys' array");
        }

        Set<String> seenKids = new HashSet<>();
        Map<String, RSAPublicKey> verified = new LinkedHashMap<>();
        for (JsonNode jwkNode : keysNode) {
            if (!jwkNode.isObject()) {
                throw new OneIdTokenValidationException(
                        OneIdTokenValidationException.Reason.JWKS_INVALID,
                        "Broker JWKS contains non-object entry");
            }
            String kid = textOrNull(jwkNode, "kid");
            if (kid == null) {
                continue;
            }
            // Track every non-blank kid BEFORE metadata filtering so duplicate kids are rejected in any order.
            if (!seenKids.add(kid)) {
                throw new OneIdTokenValidationException(
                        OneIdTokenValidationException.Reason.JWKS_INVALID,
                        "Broker JWKS contains duplicate kid entry: " + kid);
            }
            String kty = textOrNull(jwkNode, "kty");
            if (!"RSA".equals(kty)) {
                continue;
            }
            String use = textOrNull(jwkNode, "use");
            if (use != null && !"sig".equals(use)) {
                continue;
            }
            String alg = textOrNull(jwkNode, "alg");
            if (alg != null && !"RS256".equals(alg)) {
                continue;
            }
            JsonNode keyOps = jwkNode.get("key_ops");
            if (keyOps != null) {
                if (!keyOps.isArray()) {
                    throw new OneIdTokenValidationException(
                            OneIdTokenValidationException.Reason.JWKS_INVALID,
                            "Broker JWK key_ops must be an array");
                }
                boolean supportsVerify = false;
                for (JsonNode op : keyOps) {
                    if (op.isTextual() && "verify".equals(op.asText())) {
                        supportsVerify = true;
                        break;
                    }
                }
                if (!supportsVerify) {
                    continue;
                }
            }

            try {
                RSAKey rsaKey = RSAKey.parse(jwkNode.toString());
                if (rsaKey.isPrivate()) {
                    throw new OneIdTokenValidationException(
                            OneIdTokenValidationException.Reason.JWKS_INVALID,
                            "Broker JWKS unexpectedly contained private key material");
                }
                RSAPublicKey pub = rsaKey.toRSAPublicKey();
                if (pub.getModulus().bitLength() < OneIdKeystoreAccess.MIN_RSA_KEY_BITS) {
                    throw new OneIdTokenValidationException(
                            OneIdTokenValidationException.Reason.JWKS_INVALID,
                            "Broker JWK '" + kid + "' RSA key size is below mandatory 2048-bit minimum");
                }
                verified.put(kid, pub);
            } catch (ParseException | com.nimbusds.jose.JOSEException e) {
                throw new OneIdTokenValidationException(
                        OneIdTokenValidationException.Reason.JWKS_INVALID,
                        "Broker JWK '" + kid + "' could not be parsed as RSA public key", e);
            }
        }
        return Collections.unmodifiableMap(verified);
    }

    private static String textOrNull(JsonNode node, String field) {
        JsonNode child = node.get(field);
        return child != null && child.isTextual() && !child.asText().isBlank() ? child.asText() : null;
    }
}
