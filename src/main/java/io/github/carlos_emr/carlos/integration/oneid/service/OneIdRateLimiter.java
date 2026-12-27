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
import io.github.carlos_emr.carlos.integration.oneid.audit.OneIdSecurityAuditService;

import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.UnknownHostException;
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

    /** Maximum public JWKS fetches per IP per minute. */
    public static final int JWKS_PER_IP_PER_MINUTE = 120;

    /** Maximum back-channel logout requests per IP per minute. */
    public static final int BACKCHANNEL_LOGOUT_PER_IP_PER_MINUTE = 60;

    /** Maximum local challenge failures per account before temporary lockout (matches native 5-attempt lockout). */
    public static final int MAX_LOCAL_PROOF_FAILURES = 5;

    /** Maximum broker-refusal strikes per account within the lockout window. */
    public static final int MAX_BROKER_REFUSALS = 10;

    private static final String UNKNOWN_KEY = "unknown";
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
     * Normalizes a client IP literal (collapsing IPv6 addresses to their {@code /64} prefix to
     * prevent address-rotation rate-limit evasion, and mapping missing/unparseable values to a
     * shared fallback bucket) before computing its SHA-256 hex digest.
     *
     * @param rawIp String raw remote address
     * @return String non-null 64-char SHA-256 hex key for rate limiting
     */
    public static String hashRateLimitIp(String rawIp) {
        String normalized = normalizeRateLimitIp(rawIp);
        String hashed = OneIdSecurityAuditService.hashClientIp(normalized);
        return hashed != null ? hashed : UNKNOWN_KEY;
    }

    static String normalizeRateLimitIp(String rawIp) {
        if (rawIp == null || rawIp.isBlank()) {
            return UNKNOWN_KEY;
        }
        String candidate = rawIp.trim();
        if (candidate.startsWith("[") && candidate.endsWith("]") && candidate.length() > 2) {
            candidate = candidate.substring(1, candidate.length() - 1);
        }
        int zoneIdx = candidate.indexOf('%');
        if (zoneIdx >= 0) {
            candidate = candidate.substring(0, zoneIdx);
        }
        try {
            InetAddress addr = InetAddress.ofLiteral(candidate);
            if (addr instanceof Inet6Address) {
                byte[] bytes = addr.getAddress();
                for (int i = 8; i < bytes.length; i++) {
                    bytes[i] = 0;
                }
                return InetAddress.getByAddress(bytes).getHostAddress() + "/64";
            }
            return addr.getHostAddress();
        } catch (IllegalArgumentException | UnknownHostException e) {
            return UNKNOWN_KEY;
        }
    }

    /**
     * Checks and consumes one launch permit for {@code clientIpHash} and optional {@code securityNo}.
     *
     * @param clientIpHash String SHA-256 hex of client IP
     * @param securityNo   Integer optional CARLOS {@code security_no}
     * @return boolean {@code true} if within budget; {@code false} if rate-limited
     */
    public boolean tryAcquireLaunch(String clientIpHash, Integer securityNo) {
        String ipKey = (clientIpHash == null || clientIpHash.isBlank()) ? UNKNOWN_KEY : clientIpHash;
        if (!tryIncrement(minuteBuckets, "launch:ip:" + ipKey, LAUNCH_PER_IP_PER_MINUTE)) {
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
        String ipKey = (clientIpHash == null || clientIpHash.isBlank()) ? UNKNOWN_KEY : clientIpHash;
        return tryIncrement(minuteBuckets, "cb:ip:" + ipKey, CALLBACK_PER_IP_PER_MINUTE);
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
        String effectiveKey = (key == null || key.isBlank()) ? UNKNOWN_KEY : key;
        return tryIncrement(minuteBuckets, bucket + ":" + effectiveKey, limit);
    }

    /**
     * Returns {@code true} at most once per minute per {@code (bucket, key)} so repeated unauthenticated
     * rejection or rate-limit floods coalesce into a single audit row per window.
     *
     * @param bucket String logical audit bucket
     * @param key    String scoped key (typically hashed client IP + reason)
     * @return boolean {@code true} if an audit row should be persisted for this window
     */
    public boolean tryAcquireAuditLogSlot(String bucket, String key) {
        return tryAcquirePerMinute("audit:" + bucket, key, 1);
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
