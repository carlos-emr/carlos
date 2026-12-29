/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.login;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.SecurityDao;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.managers.MfaManager;
import io.github.carlos_emr.carlos.managers.SecurityManager;
import io.github.carlos_emr.carlos.security.PinCredentials;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import org.apache.commons.codec.binary.Base32;
import org.apache.logging.log4j.Logger;

import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.InvalidKeyException;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.Locale;
import java.util.Set;

/**
 * Narrow public bridge exposing CARLOS's native local authentication policy primitives
 * ({@link TotpGenerator}, DB-backed {@link SecurityDao#recordMfaAttempt}, {@link LoginCheckLogin}
 * IP lockout, {@link PinCredentials}, forced-password-reset policy, and password verification) to
 * {@code io.github.carlos_emr.carlos.integration.oneid.service.OneIdDirectLoginService} and
 * {@code OneIdLinkStartController} so Direct ONE ID Login enforces identical local controls without
 * duplicating or weakening native rules.
 *
 * @since 2026-12-05
 */
public final class NativeLocalAuthBridge {

    /** Maximum invalid OTP attempts allowed inside a single pending challenge (mirrors Login2Action). */
    public static final int MAX_PENDING_MFA_ATTEMPTS = 5;

    private static final int[] TOTP_STEP_OFFSETS = {0, -1, 1};

    private static final Logger logger = MiscUtils.getLogger();

    private NativeLocalAuthBridge() {
    }

    /**
     * Checks whether the client IP or username is currently blocked by CARLOS's native lockout list.
     * Only failures that have been counted block: a request whose own attempt is still reserved may ask.
     *
     * @param remoteIp String remote client IP address
     * @param userName String CARLOS {@code security.user_name}
     * @return boolean {@code true} when blocked
     */
    public static boolean isIpOrAccountBlocked(String remoteIp, String userName) {
        if (remoteIp == null || remoteIp.isBlank()) {
            return false;
        }
        return new LoginCheckLogin().isLockedOut(remoteIp, userName != null ? userName : "");
    }

    /**
     * Evaluates CARLOS's fail-closed {@code mandatory_password_reset} property. A missing key counts as
     * enabled ({@code getBooleanProperty} would answer {@code false} for it), and so does an unrecognized value.
     *
     * @return boolean {@code true} unless explicitly set to {@code false}, {@code no}, {@code off}, or {@code 0}
     */
    public static boolean isMandatoryPasswordResetEnabled() {
        String value = CarlosProperties.getInstance().getProperty("mandatory_password_reset", "true");
        if (value == null || value.trim().isEmpty()) {
            return true;
        }
        String normalized = value.trim().toLowerCase(Locale.ROOT);
        if (Set.of("false", "no", "off", "0").contains(normalized)) {
            return false;
        }
        if (!Set.of("true", "yes", "on", "1").contains(normalized)) {
            logger.warn("Unrecognized mandatory_password_reset value {}; defaulting to enabled", // NOSONAR javasecurity:S5145 - sanitized with LogSafe
                    LogSafe.sanitize(value));
        }
        return true;
    }

    /**
     * Returns whether a CARLOS {@code Security} account's expiry date has passed.
     *
     * @param security Security row to inspect
     * @param now      Instant current UTC time
     * @return boolean {@code true} if expired
     */
    public static boolean isAccountExpired(Security security, Instant now) {
        if (security == null || security.getBExpireset() == null || security.getBExpireset() != 1) {
            return false;
        }
        Date expireDate = security.getDateExpiredate();
        return expireDate == null || expireDate.toInstant().isBefore(now);
    }

    /**
     * Computes CARLOS's password-expiry warning string ({@code expired_days}) matching
     * {@link LoginCheckLoginBean}.
     *
     * @param security Security row
     * @param now      Instant current UTC time
     * @return String days remaining when within 10 days, otherwise empty string
     */
    public static String computeExpiredDays(Security security, Instant now) {
        if (security == null || security.getBExpireset() == null || security.getBExpireset() != 1
                || security.getDateExpiredate() == null) {
            return "";
        }
        long diffDays = (security.getDateExpiredate().getTime() - now.toEpochMilli()) / (24L * 3600L * 1000L);
        return diffDays < 11 ? String.valueOf(diffDays) : "";
    }

    /**
     * Returns whether forced password reset is required for {@code security}. The web login, SOAP and OAuth
     * authentication and the check of open sessions all ask here, so they refuse the same accounts.
     *
     * @param security Security row
     * @return boolean {@code true} when forced reset must complete before chart access
     */
    public static boolean requiresForcedPasswordReset(Security security) {
        return security != null
                && isMandatoryPasswordResetEnabled()
                && Boolean.TRUE.equals(security.isForcePasswordReset());
    }

    /**
     * Returns whether native PIN verification applies to this login from {@code remoteIp}.
     *
     * @param security Security row
     * @param remoteIp String client IP address
     * @return boolean {@code true} when PIN is required
     */
    public static boolean requiresPin(Security security, String remoteIp) {
        if (security == null || !MfaManager.isOscarLegacyPinEnabled()) {
            return false;
        }
        if (MfaManager.isOscarMfaEnabled() && Boolean.TRUE.equals(security.isUsingMfa())) {
            return false;
        }
        boolean localPin = security.getBLocallockset() != null && security.getBLocallockset() == 1;
        boolean remotePin = security.getBRemotelockset() != null && security.getBRemotelockset() == 1;
        if (!localPin && !remotePin) {
            return false;
        }
        LoginCheckLoginBean bean = new LoginCheckLoginBean();
        bean.ini(security.getUserName() != null ? security.getUserName() : "", "", "",
                remoteIp != null ? remoteIp : "");
        boolean isWan = bean.isWAN();
        return isWan ? remotePin : localPin;
    }

    /**
     * Verifies a submitted TOTP code against {@code base32Secret} in CARLOS's exact
     * {@code {0, -1, 1}} step-offset order and commits DB-backed replay &amp; cross-node lockout
     * accounting via {@link SecurityDao#recordMfaAttempt(Security, Long)}.
     *
     * <p>Returns {@link SecurityDao.MfaAttempt#BLOCKED} when {@code securityDao}, {@code security},
     * or {@code base32Secret} is missing/undecodable. For any null, malformed, or non-matching
     * {@code submittedOtp}, passes {@code matchedStep = null} to
     * {@link SecurityDao#recordMfaAttempt(Security, Long)} so malformed guesses cannot bypass the
     * account-wide MFA attempt limit.</p>
     *
     * @param securityDao  SecurityDao DB-backed MFA attempt recorder
     * @param security     Security freshly loaded login row
     * @param base32Secret String Base32 TOTP shared secret
     * @param submittedOtp String submitted OTP code
     * @param now          Instant current UTC time
     * @return SecurityDao.MfaAttempt ACCEPTED, INVALID, or BLOCKED
     */
    public static SecurityDao.MfaAttempt verifyTotpWithReplayGuard(
            SecurityDao securityDao,
            Security security,
            String base32Secret,
            String submittedOtp,
            Instant now) {
        return verifyTotpWithReplayGuard(securityDao, security, base32Secret, submittedOtp, now, false);
    }

    /**
     * As {@link #verifyTotpWithReplayGuard(SecurityDao, Security, String, String, Instant)}, for a
     * challenge that asks for the code and for a forced password reset together.
     *
     * @param beforeForcedReset boolean {@code true} only when the caller has just checked the current
     *                          password and saves the new one after the code is accepted; the pending
     *                          reset then does not refuse the code
     * @return SecurityDao.MfaAttempt ACCEPTED, INVALID, or BLOCKED
     */
    public static SecurityDao.MfaAttempt verifyTotpWithReplayGuard(
            SecurityDao securityDao,
            Security security,
            String base32Secret,
            String submittedOtp,
            Instant now,
            boolean beforeForcedReset) {
        if (securityDao == null || security == null || security.getId() == null
                || base32Secret == null || base32Secret.isBlank()) {
            return SecurityDao.MfaAttempt.BLOCKED;
        }
        byte[] keyBytes;
        try {
            keyBytes = new Base32().decode(base32Secret);
        } catch (IllegalArgumentException malformed) {
            return SecurityDao.MfaAttempt.BLOCKED;
        }
        if (keyBytes == null || keyBytes.length == 0) {
            return SecurityDao.MfaAttempt.BLOCKED;
        }
        Long matchedStep = null;
        if (submittedOtp != null && submittedOtp.matches("\\d{6}")) {
            try {
                TotpGenerator generator = new TotpGenerator();
                SecretKeySpec key = new SecretKeySpec(keyBytes, generator.getAlgorithm());
                Instant effectiveNow = now != null ? now : Instant.now();
                Duration timeStep = generator.getTimeStep();
                for (int offset : TOTP_STEP_OFFSETS) {
                    Instant candidate = effectiveNow.plus(timeStep.multipliedBy(offset));
                    String expected = generator.generateOneTimePasswordString(key, candidate);
                    if (MessageDigest.isEqual(
                            expected.getBytes(StandardCharsets.UTF_8),
                            submittedOtp.getBytes(StandardCharsets.UTF_8))) {
                        matchedStep = candidate.getEpochSecond() / timeStep.toSeconds();
                        break;
                    }
                }
            } catch (InvalidKeyException invalidKey) {
                return SecurityDao.MfaAttempt.BLOCKED;
            }
        }
        SecurityDao.MfaAttempt attempt = beforeForcedReset
                ? securityDao.recordMfaAttemptBeforeForcedReset(security, matchedStep)
                : securityDao.recordMfaAttempt(security, matchedStep);
        return attempt != null ? attempt : SecurityDao.MfaAttempt.BLOCKED;
    }

    /**
     * Verifies a plaintext password against {@code security.getPassword()} using CARLOS's
     * {@link SecurityManager#matchesPassword}.
     *
     * @param securityManager SecurityManager native password verifier
     * @param security        Security row
     * @param rawPassword     String submitted local password
     * @return boolean {@code true} if password matches
     */
    public static boolean verifyLocalPassword(
            SecurityManager securityManager, Security security, String rawPassword) {
        if (securityManager == null || security == null || rawPassword == null || rawPassword.isEmpty()) {
            return false;
        }
        return securityManager.matchesPassword(rawPassword, security.getPassword());
    }

    /**
     * Verifies a plaintext PIN against {@code security.getPin()} using CARLOS's
     * {@link PinCredentials#matches(SecurityManager, String, String)}.
     *
     * @param securityManager SecurityManager native credential verifier
     * @param security        Security row
     * @param rawPin          String submitted local PIN
     * @return boolean {@code true} if PIN matches
     */
    public static boolean verifyLocalPin(
            SecurityManager securityManager, Security security, String rawPin) {
        if (securityManager == null || security == null || rawPin == null || rawPin.isEmpty()) {
            return false;
        }
        return PinCredentials.matches(securityManager, rawPin, security.getPin());
    }
}
