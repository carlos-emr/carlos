/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.login;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.managers.MfaManager;
import io.github.carlos_emr.carlos.managers.SecurityManager;
import org.apache.commons.codec.binary.Base32;

import javax.crypto.spec.SecretKeySpec;
import java.security.InvalidKeyException;
import java.security.MessageDigest;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.Locale;

/**
 * Narrow public bridge exposing CARLOS's native local authentication policy primitives
 * ({@link TotpWindow}, {@link MfaUsedCodeCache}, {@link LoginCheckLogin} IP lockout, PIN checks,
 * forced-password-reset policy, and password/PIN verification) to
 * {@code io.github.carlos_emr.carlos.integration.oneid.service.OneIdDirectLoginService} so Direct
 * ONE ID Login enforces identical local controls without duplicating or weakening native rules.
 *
 * @since 2026-12-05
 */
public final class NativeLocalAuthBridge {

    /** Maximum invalid OTP attempts allowed inside a single pending challenge (mirrors Login2Action). */
    public static final int MAX_PENDING_MFA_ATTEMPTS = 5;

    private NativeLocalAuthBridge() {
    }

    /**
     * Checks whether the client IP or username is currently blocked by CARLOS's native lockout list.
     *
     * @param remoteIp String remote client IP address
     * @param userName String CARLOS {@code security.user_name}
     * @return boolean {@code true} when blocked
     */
    public static boolean isIpOrAccountBlocked(String remoteIp, String userName) {
        if (remoteIp == null || remoteIp.isBlank()) {
            return false;
        }
        return new LoginCheckLogin().isBlock(remoteIp, userName != null ? userName : "");
    }

    /**
     * Records a failed local proof attempt against CARLOS's native IP/account lockout tracker.
     *
     * @param remoteIp String remote client IP address
     * @param userName String CARLOS {@code security.user_name}
     */
    public static void recordFailedAttempt(String remoteIp, String userName) {
        if (remoteIp == null || remoteIp.isBlank()) {
            return;
        }
        new LoginCheckLogin().updateLoginList(remoteIp, userName != null ? userName : "");
    }

    /**
     * Evaluates CARLOS's fail-closed {@code mandatory_password_reset} property using the exact same
     * semantics as {@link Login2Action}.
     *
     * @return boolean {@code true} unless explicitly set to {@code false}, {@code no}, {@code off}, or {@code 0}
     */
    public static boolean isMandatoryPasswordResetEnabled() {
        String value = CarlosProperties.getInstance().getProperty("mandatory_password_reset", "true");
        if (value == null || value.trim().isEmpty()) {
            return true;
        }
        String normalized = value.trim().toLowerCase(Locale.ROOT);
        if ("false".equals(normalized) || "no".equals(normalized)
                || "off".equals(normalized) || "0".equals(normalized)) {
            return false;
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
     * Returns whether forced password reset is required for {@code security}.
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
        // Native Login2Action suppresses legacy PIN whenever MFA is enabled for the account.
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
     * Verifies a submitted TOTP code against {@code base32Secret} using CARLOS's exact
     * {@link TotpWindow} tolerance and {@link MfaUsedCodeCache} atomic replay protection.
     *
     * @param securityNo   Integer CARLOS {@code security.security_no}
     * @param base32Secret String Base32 TOTP shared secret
     * @param submittedOtp String 6-digit submitted OTP
     * @param now          Instant current UTC time
     * @return boolean {@code true} only when the code matches within {@link TotpWindow} and was unused
     */
    public static boolean verifyTotpWithReplayGuard(
            Integer securityNo, String base32Secret, String submittedOtp, Instant now) {
        if (securityNo == null || base32Secret == null || base32Secret.isBlank()
                || submittedOtp == null || !submittedOtp.matches("\\d{6}")) {
            return false;
        }
        byte[] keyBytes = new Base32().decode(base32Secret);
        if (keyBytes == null || keyBytes.length == 0) {
            return false;
        }
        try {
            TotpGenerator generator = new TotpGenerator();
            SecretKeySpec key = new SecretKeySpec(keyBytes, generator.getAlgorithm());
            boolean matched = false;
            for (int stepOffset = -TotpWindow.STEP_TOLERANCE;
                    stepOffset <= TotpWindow.STEP_TOLERANCE;
                    stepOffset++) {
                Instant candidateTime = now.plus(TotpWindow.TIME_STEP.multipliedBy(stepOffset));
                String expected = generator.generateOneTimePasswordString(key, candidateTime);
                if (MessageDigest.isEqual(
                        expected.getBytes(StandardCharsets.UTF_8),
                        submittedOtp.getBytes(StandardCharsets.UTF_8))) {
                    matched = true;
                    break;
                }
            }
            if (!matched) {
                return false;
            }
            return MfaUsedCodeCache.getInstance().recordIfUnused(securityNo, submittedOtp);
        } catch (InvalidKeyException invalidKey) {
            return false;
        }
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
     * Verifies a plaintext PIN against {@code security} using CARLOS's
     * {@link SecurityManager#validatePin}.
     *
     * @param securityManager SecurityManager native PIN verifier
     * @param security        Security row
     * @param rawPin          String submitted local PIN
     * @return boolean {@code true} if PIN matches
     */
    public static boolean verifyLocalPin(
            SecurityManager securityManager, Security security, String rawPin) {
        if (securityManager == null || security == null || rawPin == null || rawPin.isEmpty()) {
            return false;
        }
        return securityManager.validatePin(rawPin, security);
    }
}
