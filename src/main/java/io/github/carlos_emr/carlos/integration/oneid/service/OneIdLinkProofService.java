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

import io.github.carlos_emr.carlos.commn.dao.SecurityDao;
import io.github.carlos_emr.carlos.commn.dao.SecurityDao.MfaAttempt;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.login.NativeLocalAuthBridge;
import io.github.carlos_emr.carlos.managers.MfaManager;
import io.github.carlos_emr.carlos.managers.SecurityManager;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import java.time.Instant;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

/**
 * Asks a signed-in user for the password, and where the account needs them for the PIN and the authenticator code,
 * before a ONE ID identity is linked. Wrong answers count towards the lock of the account and of the address, as they
 * do when signing in: each count is stored at once, whatever becomes of the request.
 */
@Service
public class OneIdLinkProofService {

    private final SecurityManager passwords;
    private final SecurityDao accounts;
    private final MfaManager authenticators;
    private final ObjectProvider<OneIdRateLimiter> attempts;

    public OneIdLinkProofService(SecurityManager passwords, SecurityDao accounts, MfaManager authenticators,
            ObjectProvider<OneIdRateLimiter> attempts) {
        this.passwords = passwords;
        this.accounts = accounts;
        this.authenticators = authenticators;
        this.attempts = attempts;
    }

    /** What the user typed. */
    public record LocalProof(String password, String pin, String code) {

        /** Names no value: these are secrets. */
        @Override
        public String toString() {
            return "LocalProof";
        }
    }

    /**
     * @param account the row of the account as it is now
     * @return the reason of the refusal, or {@code null} when everything is right
     */
    public String refusal(Security account, LocalProof proof, String remoteIp, Instant now) {
        OneIdRateLimiter limiter = attempts.getObject();
        try (OneIdLocalProofReservation reservation = OneIdLocalProofReservation.reserve(limiter, account, remoteIp)) {
            return reservation.refusalCode() != null
                    ? reservation.refusalCode()
                    : check(account, proof, remoteIp, now, limiter, reservation);
        }
    }

    private String check(Security account, LocalProof proof, String remoteIp, Instant now, OneIdRateLimiter limiter,
            OneIdLocalProofReservation reservation) {
        if (!NativeLocalAuthBridge.verifyLocalPassword(passwords, account, proof.password())
                || (NativeLocalAuthBridge.requiresPin(account, remoteIp)
                && !NativeLocalAuthBridge.verifyLocalPin(passwords, account, proof.pin()))) {
            return countFailure(limiter, account, remoteIp, reservation);
        }
        if (MfaManager.isOscarMfaEnabled() && Boolean.TRUE.equals(account.isUsingMfa())) {
            String secret;
            try {
                secret = authenticators.getMfaSecret(account);
            } catch (Exception e) {
                // Stored with an encryption key this server no longer has, or damaged: no code can
                // be checked, and only an administrator's MFA reset helps.
                MiscUtils.getLogger().warn("ONE ID link start: the stored MFA secret could not be read: {}",
                        e.getClass().getSimpleName());
                return OneIdDirectLoginService.MFA_SECRET_UNREADABLE;
            }
            MfaAttempt attempt =
                    NativeLocalAuthBridge.verifyTotpWithReplayGuard(accounts, account, secret, proof.code(), now);
            if (attempt != MfaAttempt.ACCEPTED) {
                String refusal = countFailure(limiter, account, remoteIp, reservation);
                return attempt == MfaAttempt.BLOCKED ? OneIdLocalProofReservation.LOCKED_OUT : refusal;
            }
        }
        limiter.clearLocalProofFailures(account.getSecurityNo());
        return null;
    }

    private static String countFailure(OneIdRateLimiter limiter, Security account, String remoteIp,
            OneIdLocalProofReservation reservation) {
        reservation.recordFailedAttempt();
        boolean locked = limiter.recordLocalProofFailure(account.getSecurityNo())
                >= OneIdRateLimiter.MAX_LOCAL_PROOF_FAILURES
                || NativeLocalAuthBridge.isIpOrAccountBlocked(remoteIp, account.getUserName());
        return locked ? OneIdLocalProofReservation.LOCKED_OUT : "REAUTH_REQUIRED";
    }
}
