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
package io.github.carlos_emr.carlos.integration.oneid.service;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.github.benmanes.caffeine.cache.Ticker;

import java.time.Duration;
import java.util.HashSet;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Always-on, bounded in-memory Caffeine rate limiter for Ontario ONE ID endpoints and broker
 * refusal lockout tracking.
 *
 * <p>Protects launch, callback, JWKS, back-channel logout, and local proof endpoints from flooding
 * without depending on optional external proxies. The broker-refusal counter is intentionally
 * decoupled from OIDC callback arrival so repeated broker redirects can never reset an active
 * lockout.</p>
 *
 * @since 2026-12-05
 */
public class OneIdRateLimiter {

    /** Maximum authorization launches per IP per minute. */
    public static final int LAUNCH_PER_IP_PER_MINUTE = 30;

    /** Maximum authorization launches per security_no per minute. */
    public static final int LAUNCH_PER_ACCOUNT_PER_MINUTE = 15;

    /** Maximum callback / continuation submissions per IP per minute. */
    public static final int CALLBACK_PER_IP_PER_MINUTE = 45;

    /** Maximum local challenge failures per account before temporary lockout (matches native 5-attempt lockout). */
    public static final int MAX_LOCAL_PROOF_FAILURES = 5;

    /** Maximum broker-refusal strikes per account within the lockout window. */
    public static final int MAX_BROKER_REFUSALS = 10;

    private static final long MAX_CACHE_ENTRIES = 50_000L;

    private final Cache<String, AtomicInteger> minuteBuckets;
    private final Cache<String, AtomicInteger> lockoutCounters;

    /** The logins one of whose local proofs is being checked now. Guarded by itself. */
    private final Set<Integer> proofsInCheck = new HashSet<>();

    /**
     * Constructs the rate limiter using the system monotonic clock.
     */
    public OneIdRateLimiter() {
        this(Ticker.systemTicker());
    }

    /**
     * Constructs the rate limiter with an injectable Caffeine {@link Ticker} for deterministic tests.
     *
     * @param ticker Ticker monotonic clock source
     */
    public OneIdRateLimiter(Ticker ticker) {
        Objects.requireNonNull(ticker, "ticker");
        this.minuteBuckets = Caffeine.newBuilder()
                .expireAfterWrite(Duration.ofMinutes(1))
                .maximumSize(MAX_CACHE_ENTRIES)
                .ticker(ticker)
                .build();
        this.lockoutCounters = Caffeine.newBuilder()
                .expireAfterWrite(Duration.ofMinutes(15))
                .maximumSize(MAX_CACHE_ENTRIES)
                .ticker(ticker)
                .build();
    }

    /**
     * Checks and consumes one launch permit for {@code clientIpHash} and optional {@code securityNo}.
     *
     * @param clientIpHash String SHA-256 hex of client IP
     * @param securityNo   Integer optional CARLOS {@code security_no}
     * @return boolean {@code true} if within budget; {@code false} if rate-limited
     */
    public boolean tryAcquireLaunch(String clientIpHash, Integer securityNo) {
        if (clientIpHash != null && !tryIncrement(minuteBuckets, "launch:ip:" + clientIpHash, LAUNCH_PER_IP_PER_MINUTE)) {
            return false;
        }
        if (securityNo != null && !tryIncrement(minuteBuckets, "launch:sec:" + securityNo, LAUNCH_PER_ACCOUNT_PER_MINUTE)) {
            return false;
        }
        return true;
    }

    /**
     * Checks and consumes one callback/continuation permit for {@code clientIpHash}.
     *
     * @param clientIpHash String SHA-256 hex of client IP
     * @return boolean {@code true} if within budget; {@code false} if rate-limited
     */
    public boolean tryAcquireCallback(String clientIpHash) {
        if (clientIpHash == null) {
            return true;
        }
        return tryIncrement(minuteBuckets, "cb:ip:" + clientIpHash, CALLBACK_PER_IP_PER_MINUTE);
    }

    /**
     * Checks and consumes one generic endpoint permit under {@code bucket} and {@code limit}.
     *
     * @param bucket String logical bucket prefix
     * @param key    String scoped key (e.g., hashed IP or security number)
     * @param limit  int maximum requests per minute
     * @return boolean {@code true} if permitted
     */
    public boolean tryAcquirePerMinute(String bucket, String key, int limit) {
        if (key == null || key.isBlank()) {
            return true;
        }
        return tryIncrement(minuteBuckets, bucket + ":" + key, limit);
    }

    /**
     * Returns whether {@code securityNo} is currently locked out from Direct ONE ID proof or
     * excessive broker refusals.
     *
     * @param securityNo Integer CARLOS {@code security_no}
     * @return boolean {@code true} if locked out
     */
    public boolean isAccountLockedOut(Integer securityNo) {
        if (securityNo == null) {
            return false;
        }
        AtomicInteger proofCount = lockoutCounters.getIfPresent("proof:" + securityNo);
        if (proofCount != null && proofCount.get() >= MAX_LOCAL_PROOF_FAILURES) {
            return true;
        }
        AtomicInteger refusalCount = lockoutCounters.getIfPresent("refusal:" + securityNo);
        return refusalCount != null && refusalCount.get() >= MAX_BROKER_REFUSALS;
    }

    /**
     * Waits until no other local proof of this login is being checked and marks this one as such, so
     * that a burst of answers cannot be checked before the first wrong one is counted.
     *
     * @param securityNo    Integer CARLOS {@code security_no}
     * @param maxWaitMillis long the longest wait, in milliseconds
     * @return boolean {@code true} when the caller may check its proof, and must then call
     *         {@link #endLocalProof(Integer)}; {@code false} when the wait ran out or was interrupted
     */
    boolean beginLocalProof(Integer securityNo, long maxWaitMillis) {
        long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(maxWaitMillis);
        synchronized (proofsInCheck) {
            while (!proofsInCheck.add(securityNo)) {
                long remaining = deadline - System.nanoTime();
                if (remaining <= 0L) {
                    return false;
                }
                try {
                    TimeUnit.NANOSECONDS.timedWait(proofsInCheck, remaining);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return false;
                }
            }
            return true;
        }
    }

    /**
     * Ends what {@link #beginLocalProof(Integer, long)} began and wakes the requests that wait.
     *
     * @param securityNo Integer CARLOS {@code security_no}
     */
    void endLocalProof(Integer securityNo) {
        synchronized (proofsInCheck) {
            proofsInCheck.remove(securityNo);
            proofsInCheck.notifyAll();
        }
    }

    /**
     * Records one failed Direct ONE ID local proof attempt and returns the updated failure count.
     *
     * @param securityNo Integer CARLOS {@code security_no}
     * @return int updated failure count in current window
     */
    public int recordLocalProofFailure(Integer securityNo) {
        if (securityNo == null) {
            return 0;
        }
        return incrementCounter(lockoutCounters, "proof:" + securityNo);
    }

    /**
     * Clears the local proof failure counter ONLY after a clinician completes genuine local proof
     * (never invoked on OIDC broker arrival).
     *
     * @param securityNo Integer CARLOS {@code security_no}
     */
    public void clearLocalProofFailures(Integer securityNo) {
        if (securityNo != null) {
            lockoutCounters.invalidate("proof:" + securityNo);
        }
    }

    /**
     * Records a broker refusal or policy denial strike for {@code securityNo}.
     *
     * @param securityNo Integer CARLOS {@code security_no}
     * @return int updated refusal count in current window
     */
    public int recordBrokerRefusal(Integer securityNo) {
        if (securityNo == null) {
            return 0;
        }
        return incrementCounter(lockoutCounters, "refusal:" + securityNo);
    }

    private static boolean tryIncrement(Cache<String, AtomicInteger> cache, String key, int limit) {
        AtomicInteger counter = cache.get(key, k -> new AtomicInteger(0));
        return counter != null && counter.incrementAndGet() <= limit;
    }

    private static int incrementCounter(Cache<String, AtomicInteger> cache, String key) {
        AtomicInteger counter = cache.get(key, k -> new AtomicInteger(0));
        return counter != null ? counter.incrementAndGet() : 1;
    }
}
