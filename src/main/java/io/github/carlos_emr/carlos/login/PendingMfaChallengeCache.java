/**
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 */
package io.github.carlos_emr.carlos.login;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.github.benmanes.caffeine.cache.Ticker;

import java.security.SecureRandom;
import java.time.Duration;
import java.util.Arrays;
import java.util.Base64;
import java.util.Objects;

/**
 * Short-lived, server-side transient store for pending MFA challenge state.
 *
 * <p>Password/PIN authentication succeeds before OTP validation, but the HTTP session must not
 * become a container for authenticated domain objects or MFA registration secrets during that
 * gap. Sessions can be serialized to disk, replicated across nodes, and inspected in diagnostic
 * dumps. This cache keeps the sensitive pending state process-local and gives the session only an
 * opaque random token plus non-secret routing hints.</p>
 *
 * <p>Entries expire five minutes after write, matching the pending-MFA session lifetime created by
 * {@link Login2Action}. Retryable invalid-code submissions use {@link #peek(String)} so the same
 * challenge can remain live until success, explicit failure, exhaustion, or TTL expiry.</p>
 */
public final class PendingMfaChallengeCache {
    private static final long MAX_SIZE = 10_000L;
    private static final Duration TTL = Duration.ofMinutes(5);
    private static final int TOKEN_BYTES = 32;

    private static final PendingMfaChallengeCache INSTANCE = new PendingMfaChallengeCache();

    private final Cache<String, PendingMfaChallenge> cache;
    private final SecureRandom secureRandom = new SecureRandom();

    private PendingMfaChallengeCache() {
        this(Ticker.systemTicker());
    }

    PendingMfaChallengeCache(Ticker ticker) {
        this.cache = Caffeine.newBuilder()
                .expireAfterWrite(TTL)
                .maximumSize(MAX_SIZE)
                .ticker(Objects.requireNonNull(ticker, "ticker must not be null"))
                .build();
    }

    public static PendingMfaChallengeCache getInstance() {
        return INSTANCE;
    }

    private static final int MAX_CHALLENGES_PER_ACCOUNT = 3;

    /** Returns null when the account already has three live challenges on this node. */
    synchronized String store(PendingMfaChallenge challenge) {
        Objects.requireNonNull(challenge, "challenge must not be null");
        long active = cache.asMap().values().stream()
                .filter(value -> value.securityNo().equals(challenge.securityNo()))
                .limit(MAX_CHALLENGES_PER_ACCOUNT).count();
        if (active >= MAX_CHALLENGES_PER_ACCOUNT) {
            return null;
        }
        String token = generateToken();
        cache.put(token, challenge);
        return token;
    }

    PendingMfaChallenge peek(String token) {
        if (token == null || token.isEmpty()) {
            return null;
        }
        return cache.getIfPresent(token);
    }

    PendingMfaChallenge consume(String token) {
        if (token == null || token.isEmpty()) {
            return null;
        }
        // Atomically remove and return the challenge so only one concurrent valid OTP submit can
        // complete login. getIfPresent + invalidate would allow two threads to observe the same
        // challenge before either removes it.
        return cache.asMap().remove(token);
    }

    void invalidate(String token) {
        if (token == null || token.isEmpty()) {
            return;
        }
        cache.invalidate(token);
    }

    /**
     * Evicts all pending MFA challenges associated with {@code securityNo} so administrative
     * edits, password changes, MFA resets, deletions, or provider deactivations immediately abort
     * any in-flight MFA login window.
     *
     * @param securityNo Integer the target {@code security_no}
     * @return int number of pending challenges removed
     */
    public int evictBySecurityNo(Integer securityNo) {
        if (securityNo == null) {
            return 0;
        }
        int[] removed = {0};
        cache.asMap().entrySet().removeIf(entry -> {
            if (securityNo.equals(entry.getValue().securityNo())) {
                removed[0]++;
                return true;
            }
            return false;
        });
        return removed[0];
    }

    long size() {
        cache.cleanUp();
        return cache.estimatedSize();
    }

    private String generateToken() {
        byte[] bytes = new byte[TOKEN_BYTES];
        secureRandom.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    /**
     * Immutable MFA challenge payload kept out of the HTTP session.
     *
     * <p>The {@code authResult} array is copied on construction and access because it is the
     * legacy {@link LoginCheckLogin#auth} success contract. The optional registration secret is
     * present only while the user is proving ownership of a newly generated MFA seed. The
     * {@code verifiedPasswordHash} pins the exact stored password hash verified before the MFA
     * challenge so a concurrent password rotation aborts completion. The optional password-upgrade
     * pair carries the expected prior stored value and newly computed BCrypt hash so legacy hash
     * migration runs via conditional {@code UPDATE} only after OTP verification succeeds.
     * The authentication epoch tracks revocation from the start of password verification.</p>
     */
    static record PendingMfaChallenge(Integer securityNo, String providerNo, String[] authResult,
                                      String registrationSecret,
                                      String verifiedPasswordHash,
                                      String pendingUpgradeExpectedHash,
                                      String pendingUpgradeNewHash,
                                      long authStartEpoch) {

        PendingMfaChallenge(Integer securityNo, String providerNo, String[] authResult,
                            String registrationSecret) {
            this(securityNo, providerNo, authResult, registrationSecret, null, null, null, 0L);
        }

        PendingMfaChallenge {
            Objects.requireNonNull(securityNo, "securityNo must not be null");
            Objects.requireNonNull(providerNo, "providerNo must not be null");
            Objects.requireNonNull(authResult, "authResult must not be null");
            if (authResult.length == 0) {
                throw new IllegalArgumentException("authResult must not be empty");
            }
            authResult = Arrays.copyOf(authResult, authResult.length);
        }

        @Override
        public String[] authResult() {
            return Arrays.copyOf(authResult, authResult.length);
        }

        @Override
        public String toString() {
            return "PendingMfaChallenge[securityNo=" + securityNo + ", providerNo=" + providerNo + "]";
        }
    }
}
