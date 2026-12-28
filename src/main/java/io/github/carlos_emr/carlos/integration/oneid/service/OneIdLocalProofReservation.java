/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.integration.oneid.service;

import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.login.LoginCheckLogin;

/**
 * The right to check one local proof (password, PIN or authenticator code) of one login, held from
 * before the check until its result has been counted.
 *
 * <p>The limits on wrong answers hold only if every answer is counted before the next one is
 * checked. Requests that arrive together therefore take turns for each login, on top of the slot
 * that native sign-in reserves for each address. A request waits a limited time for its turn, so
 * take the reservation outside any database transaction and close it only after the transaction
 * that counted the answer has ended.</p>
 *
 * @since 2026-12-24
 */
public final class OneIdLocalProofReservation implements AutoCloseable {

    /** Refusal: too many wrong answers for this login, or from this address. */
    public static final String LOCKED_OUT = "ACCOUNT_OR_IP_LOCKED";

    /** Refusal: other answers were still being checked when the wait ran out. Nothing is counted. */
    public static final String BUSY = "SIGN_IN_BUSY";

    private static final long MAX_WAIT_MILLIS = 10_000L;

    private final OneIdRateLimiter limiter;
    private final Integer securityNo;
    private final String userName;
    private final String remoteIp;
    private final LoginCheckLogin nativeAttempt = new LoginCheckLogin();
    private boolean accountHeld;
    private String refusalCode;

    private OneIdLocalProofReservation(OneIdRateLimiter limiter, Security account, String remoteIp) {
        this.limiter = limiter;
        this.securityNo = account == null ? null : account.getSecurityNo();
        this.userName = account == null || account.getUserName() == null ? "" : account.getUserName();
        this.remoteIp = remoteIp;
    }

    /**
     * Waits for this login's turn and reserves the attempt. The caller closes the result in every case.
     *
     * @param limiter  OneIdRateLimiter counts the wrong answers for each login; {@code null} leaves
     *                 only the native limit
     * @param account  Security the login whose proof is to be checked
     * @param remoteIp String client address; the native limit is skipped when it is blank
     * @return OneIdLocalProofReservation the reservation, or a refusal to be read with {@link #refusalCode()}
     */
    public static OneIdLocalProofReservation reserve(OneIdRateLimiter limiter, Security account, String remoteIp) {
        return reserve(limiter, account, remoteIp, MAX_WAIT_MILLIS);
    }

    static OneIdLocalProofReservation reserve(
            OneIdRateLimiter limiter, Security account, String remoteIp, long maxWaitMillis) {
        OneIdLocalProofReservation reservation = new OneIdLocalProofReservation(limiter, account, remoteIp);
        reservation.refusalCode = reservation.acquire(maxWaitMillis);
        return reservation;
    }

    /** A reservation of nothing, for a request that has no login whose proof could be checked. */
    static OneIdLocalProofReservation none() {
        return new OneIdLocalProofReservation(null, null, null);
    }

    private String acquire(long maxWaitMillis) {
        // The login's turn comes first: a request that waits for it must not keep an address slot
        // from the other people signing in at the clinic.
        if (limiter != null && securityNo != null) {
            accountHeld = limiter.beginLocalProof(securityNo, maxWaitMillis);
            if (!accountHeld) {
                return BUSY;
            }
            if (limiter.isAccountLockedOut(securityNo)) {
                return LOCKED_OUT;
            }
        }
        if (remoteIp != null && !remoteIp.isBlank() && nativeAttempt.isBlockAndReserve(remoteIp, userName)) {
            return nativeAttempt.wasRefusedAsBusy() ? BUSY : LOCKED_OUT;
        }
        return null;
    }

    /**
     * @return String {@link #LOCKED_OUT} or {@link #BUSY} when no proof may be checked, or {@code null}
     */
    public String refusalCode() {
        return refusalCode;
    }

    /**
     * @param accountNo Integer {@code security_no} of the login whose proof is about to be checked
     * @return boolean {@code true} when this reservation was taken for that login
     */
    boolean isFor(Integer accountNo) {
        return securityNo != null && securityNo.equals(accountNo);
    }

    /** Counts the reserved attempt as a wrong answer in the native limit. */
    public void recordFailedAttempt() {
        if (remoteIp != null && !remoteIp.isBlank()) {
            nativeAttempt.updateLoginList(remoteIp, userName);
        }
    }

    /** Gives up what is still reserved and lets the next request for this login go on. */
    @Override
    public void close() {
        nativeAttempt.releaseReservedAttempt();
        if (accountHeld) {
            accountHeld = false;
            limiter.endLocalProof(securityNo);
        }
    }
}
