/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */

package io.github.carlos_emr.carlos.webserv;

import java.time.Clock;
import java.time.Duration;
import java.util.Date;
import java.util.Locale;
import java.util.Objects;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import jakarta.servlet.http.HttpServletRequest;

import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.login.ForcedPasswordReset;
import io.github.carlos_emr.carlos.login.LoginCheckLogin;
import io.github.carlos_emr.carlos.login.LoginCheckLoginBean;
import io.github.carlos_emr.carlos.managers.MfaManager;
import io.github.carlos_emr.carlos.managers.SecurityManager;
import io.github.carlos_emr.carlos.security.AccountLivenessResolver;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;

/**
 * Credential check shared by the SOAP {@code LoginService} and the WS-Security
 * {@code UsernameToken} validator in front of every other SOAP service.
 *
 * <p>A SOAP caller can present only a password, or a token issued after one, so SOAP must not
 * become a way round the web login's account policy. An account is refused here when the web
 * login would refuse it or would ask it for something SOAP cannot carry:</p>
 * <ul>
 *   <li>its provider record is missing or inactive ({@code provider.status = '0'});</li>
 *   <li>it has expired: {@code b_ExpireSet = 1} with a missing or past date, as at the web login,
 *       or any past date, a stricter rule SOAP has always applied;</li>
 *   <li>a forced password reset is pending while {@code mandatory_password_reset} is on (the
 *       default), since a SOAP client cannot change the password;</li>
 *   <li>its web login would demand a second factor: an MFA code, or the legacy PIN for the
 *       caller's network ({@code b_RemoteLockSet} from a WAN address, {@code b_LocalLockSet}
 *       from a {@code login_local_ip} address), unless the operator sets
 *       {@value #SECOND_FACTOR_ACCOUNTS_PROPERTY}{@code =true};</li>
 *   <li>a password lockout is active for the caller's address ({@link LoginCheckLogin}, the
 *       same lock list as the web login). A failed SOAP attempt counts toward that lockout. By
 *       default the count is per address, covering every account; with {@code login_lock=true}
 *       it is per (account, address).</li>
 * </ul>
 *
 * <p>SOAP counts the attempts the web login counts. An account the web login treats as expired
 * ({@code b_ExpireSet = 1}) and a missing PIN are refused before the password is looked at, and
 * count whatever was presented. A pending reset, an inactive provider and an MFA enrolment are
 * refused only after a correct password at the web login, which does not count it; here the
 * presented password is checked against the account and counted uniformly in an isolated
 * SOAP-only refusal counter so retries cannot bypass lockout or expose password validity via
 * BCrypt skip timing, while only a wrong password increments the shared web lock list.</p>
 */
public final class WsUtils {
    private static final Logger logger = MiscUtils.getLogger();

    /**
     * Operator opt-in that lets accounts whose web login demands a second factor (an MFA code, or
     * the legacy PIN for the caller's network) sign in over SOAP with the password or a token
     * alone. Anything but {@code true} keeps them refused.
     */
    static final String SECOND_FACTOR_ACCOUNTS_PROPERTY = "soap.auth.allow.second.factor.accounts";

    /**
     * Lock-list name for claimed names that no security row can carry. It is the bucket the web
     * login uses for malformed names, and sharing it reveals nothing because no account owns it.
     */
    static final String UNUSABLE_NAME_LOCK = "Invalid Username";

    /** {@code security.user_name} is {@code varchar(30)}: a longer claim cannot name an account. */
    private static final int MAX_USER_NAME_LENGTH = 30;

    private static final Cache<String, SoapRefusalWindow> SOAP_REFUSAL_LOCKS = Caffeine.newBuilder()
            .maximumSize(10_000)
            .expireAfterAccess(Duration.ofHours(1))
            .build();

    private static volatile Clock clock = Clock.systemUTC();

    private WsUtils() {
    }

    static void clearSoapRefusalLocks() {
        SOAP_REFUSAL_LOCKS.invalidateAll();
        SOAP_REFUSAL_LOCKS.cleanUp();
    }

    static void setClockForTest(Clock testClock) {
        clock = testClock;
    }

    private static final class SoapRefusalWindow {
        private long windowStartMillis;
        private int count;

        synchronized boolean isBlocked(long nowMillis, int maxFailedTimes, long durationMillis) {
            if (nowMillis - windowStartMillis >= durationMillis) {
                count = 0;
                return false;
            }
            return count >= maxFailedTimes;
        }

        synchronized void record(long nowMillis, long durationMillis) {
            if (nowMillis - windowStartMillis >= durationMillis) {
                windowStartMillis = nowMillis;
                count = 0;
            }
            count++;
        }
    }

    /**
     * Checks a SOAP credential and, when it is accepted, sets up the request's
     * {@link LoggedInInfo}.
     *
     * @param request        the HTTP request carrying the SOAP call; its remote address (already
     *                       resolved by {@code XforwardHeaderFilter}) scopes the lockout and the
     *                       LAN/WAN PIN rule exactly as for the web login
     * @param claimedAccount the account name the caller asked for (the {@code LoginService} user
     *                       name, or {@code securityId:<id>} for a UsernameToken); used as the
     *                       lock-list name only when no security record matched
     * @param security       the matching security record, or {@code null} when none matched
     * @param securityToken  the account's password or a live SOAP token; {@code null} is refused
     * @return {@code true} when the caller is authenticated; every refusal returns {@code false}
     *         without saying why (the reason is logged server-side)
     */
    public static boolean checkAuthenticationAndSetLoggedInInfo(HttpServletRequest request, String claimedAccount,
            Security security, String securityToken) {
        if (request == null) {
            return false;
        }
        String ip = request.getRemoteAddr();
        if (securityToken == null) {
            logRefusal("no credential", security, ip);
            return false;
        }

        Provider provider = security == null || security.getProviderNo() == null ? null
                : SpringUtils.getBean(ProviderDao.class).getProvider(security.getProviderNo());
        String refusal = security == null ? "unknown account" : refusalBeforeCredential(security, ip);
        String refusalAfterCredential = refusal == null ? refusalAfterCredential(security, provider) : null;

        // Token-shaped credentials (ct1.<base64url>) are 256-bit random bearer values, never
        // passwords. Always perform the token lookup uniformly so refusal timing does not
        // distinguish existing vs. non-existent or policy-refused accounts.
        if (SoapTokenService.looksLikeToken(securityToken)) {
            boolean tokenValid = checkToken(security, securityToken);
            if (refusal != null) {
                logRefusal(refusal, security, ip);
                return false;
            }
            if (refusalAfterCredential != null) {
                logRefusal(refusalAfterCredential, security, ip);
                return false;
            }
            if (tokenValid) {
                establish(request, security, provider);
                return true;
            }
            logRefusal("invalid or expired token", security, ip);
            return false;
        }

        String lockName = lockName(claimedAccount, security);
        LoginCheckLogin lockout = new LoginCheckLogin();
        if (lockout.isBlockAndReserve(ip, lockName)) {
            // No BCrypt: a lockout is reached the same way for every name, existing or not. A
            // busy refusal (other attempts from this address still in flight when the wait ran
            // out) counted nothing, and is logged as such.
            logRefusal(lockout.wasRefusedAsBusy() ? "busy" : "locked out", security, ip);
            return false;
        }

        try {
            if (refusalAfterCredential != null && isSoapRefusalBlocked(ip, lockName)) {
                logRefusal("locked out (SOAP refusal)", security, ip);
                return false;
            }
            SecurityManager passwords = SpringUtils.getBean(SecurityManager.class);
            if (refusal != null) {
                // Spend the same BCrypt work as a real check before refusing.
                LoginCheckLoginBean.validateDummyPassword(passwords, securityToken);
            } else if (refusalAfterCredential != null) {
                // Count SOAP-refused attempts uniformly in the isolated SOAP-only counter regardless
                // of password validity so repeated retries cannot bypass lockout or expose password
                // validity via BCrypt skip timing. Keep the shared web LoginList untouched on valid
                // passwords so a misconfigured integration cannot lock clinic web logins.
                recordSoapRefusalFailure(ip, lockName);
                if (passwordMatchesWithoutUpgrade(passwords, securityToken, security)) {
                    logRefusal(refusalAfterCredential, security, ip);
                    return false;
                }
                refusal = refusalAfterCredential + ", invalid credential";
            } else if (passwordAccepted(passwords, securityToken, security)) {
                establish(request, security, provider);
                return true;
            } else {
                refusal = "invalid credential";
            }

            // Every password refusal counts, whatever the reason, committing the reserved attempt
            // slot atomically under the shared lock-list monitor (#6778).
            lockout.updateLoginList(ip, lockName);
            logRefusal(refusal, security, ip);
            return false;
        } finally {
            lockout.releaseReservedAttempt();
        }
    }

    private static boolean isSoapRefusalBlocked(String ip, String lockName) {
        SoapRefusalWindow window = SOAP_REFUSAL_LOCKS.getIfPresent(soapRefusalLockKey(ip, lockName));
        if (window == null) {
            return false;
        }
        return window.isBlocked(clock.millis(), maxFailedTimes(), lockDurationMillis());
    }

    private static void recordSoapRefusalFailure(String ip, String lockName) {
        String key = soapRefusalLockKey(ip, lockName);
        SoapRefusalWindow window = SOAP_REFUSAL_LOCKS.get(key, ignored -> new SoapRefusalWindow());
        window.record(clock.millis(), lockDurationMillis());
    }

    private static String soapRefusalLockKey(String ip, String lockName) {
        boolean perUser = "true".equals(Objects.toString(
                CarlosProperties.getInstance().getProperty("login_lock"), "").trim());
        String addr = Objects.toString(ip, "");
        return perUser ? addr + '\0' + lockName.toLowerCase(Locale.ROOT) : addr;
    }

    private static int maxFailedTimes() {
        return parsePositiveIntProperty("login_max_failed_times", 3);
    }

    private static long lockDurationMillis() {
        return parsePositiveIntProperty("login_max_duration", 10) * 60_000L;
    }

    private static int parsePositiveIntProperty(String key, int defaultValue) {
        String raw = CarlosProperties.getInstance().getProperty(key);
        if (raw == null) {
            return defaultValue;
        }
        try {
            return Math.max(1, Integer.parseInt(raw.trim()));
        } catch (NumberFormatException ignored) {
            return defaultValue;
        }
    }

    /**
     * Returns why the account is refused before its credential is looked at, as the web login
     * refuses an expired account or a missing PIN, or {@code null} when nothing does.
     */
    private static String refusalBeforeCredential(Security security, String ip) {
        if (isExpiredAtWebLogin(security)) {
            return "expired";
        }
        if (!secondFactorAccountsAllowed() && LoginCheckLoginBean.isPinRequired(security, ip)) {
            return "second factor required (PIN)";
        }
        return null;
    }

    /**
     * Returns why the account is refused once its credential is right, as the web login turns a
     * correct password into the reset page, the "inactive" message or the MFA challenge, or
     * {@code null} when the account may sign in over SOAP.
     */
    private static String refusalAfterCredential(Security security, Provider provider) {
        Date expiry = security.getDateExpiredate();
        if (expiry != null && expiry.before(new Date())) {
            // SOAP has always refused any past expiry date. The web login enforces the date only
            // with b_ExpireSet = 1 (refused before the password, above) and otherwise admits the
            // account, so this stricter refusal does not count a correct password either.
            return "expired (date without b_ExpireSet)";
        }
        if (ForcedPasswordReset.isMandatoryPasswordResetEnabled() && Boolean.TRUE.equals(security.isForcePasswordReset())) {
            // The web login sends such an account through the reset, which a SOAP client cannot do,
            // so it is refused here. When an operator turned mandatory_password_reset off, the web
            // login admits the account and so does SOAP: the entity defaults the flag to true, and
            // refusing it regardless would lock every never-reset integration account out.
            return "password reset pending";
        }
        if (provider == null || "0".equals(provider.getStatus())) {
            return "inactive provider";
        }
        if (!SpringUtils.getBean(AccountLivenessResolver.class).isLoginLive(security.getId())) {
            return "account not live";
        }
        if (!secondFactorAccountsAllowed() && MfaManager.isOscarMfaEnabled() && security.isUsingMfa()) {
            return "second factor required (MFA)";
        }
        return null;
    }

    /**
     * The web login's expiry rule: {@code b_ExpireSet = 1} with a missing or past date. SOAP's
     * stricter rule (any past date) is applied after the credential, in
     * {@link #refusalAfterCredential}.
     */
    private static boolean isExpiredAtWebLogin(Security security) {
        Date expiry = security.getDateExpiredate();
        return Integer.valueOf(1).equals(security.getBExpireset())
                && (expiry == null || expiry.before(new Date()));
    }

    private static boolean secondFactorAccountsAllowed() {
        String value = CarlosProperties.getInstance().getProperty(SECOND_FACTOR_ACCOUNTS_PROPERTY);
        return Boolean.parseBoolean(Objects.toString(value, "").trim());
    }

    /**
     * Picks the lock-list name. A matched record uses its stored user name, so SOAP and web
     * failures against one account share one counter whatever identifier the caller used.
     */
    private static String lockName(String claimedAccount, Security security) {
        if (security != null && security.getUserName() != null) {
            return security.getUserName();
        }
        if (claimedAccount == null || claimedAccount.isEmpty() || claimedAccount.length() > MAX_USER_NAME_LENGTH) {
            return UNUSABLE_NAME_LOCK;
        }
        return claimedAccount;
    }

    private static void establish(HttpServletRequest request, Security security, Provider provider) {
        LoggedInInfo loggedInInfo = new LoggedInInfo();
        loggedInInfo.setLoggedInSecurity(security);
        loggedInInfo.setLoggedInProvider(provider);
        LoggedInInfo.setLoggedInInfoIntoRequest(request, loggedInInfo);
    }

    private static void logRefusal(String reason, Security security, String ip) {
        // The reason is for operators only; the SOAP fault never carries it. No user name,
        // credential or patient data is logged: the security id identifies the account.
        logger.warn("SOAP authentication refused: reason={}, securityId={}, remote={}", reason,
                security == null ? "none" : security.getId(), LogSafe.sanitize(ip)); // NOSONAR javasecurity:S5145 - sanitized with LogSafe
    }

    /**
     * Checks the password against the account's stored hash, migrating a correct legacy hash to
     * BCrypt as {@link SecurityManager#validatePassword} does. A legacy SHA-1 hash (an OSCAR 19
     * import keeps one until the account's first successful sign-in) is checked without BCrypt, so
     * a refused password against it also spends the decoy BCrypt check: otherwise the refusal would
     * come back faster than an unknown account's and tell the caller the account exists.
     */
    private static boolean passwordAccepted(SecurityManager passwords, String password, Security security) {
        if (passwords.validatePassword(password, security)) {
            return true;
        }
        if (LoginCheckLoginBean.isCheckedWithoutBcrypt(security.getPassword())) {
            LoginCheckLoginBean.validateDummyPassword(passwords, password);
        }
        return false;
    }

    /**
     * Verifies a password without upgrading or persisting the stored hash, keeping the same
     * decoy-BCrypt timing equalization when a legacy SHA-1 hash refuses the password.
     */
    private static boolean passwordMatchesWithoutUpgrade(SecurityManager passwords, String password, Security security) {
        if (passwords.matchesPassword(password, security.getPassword())) {
            return true;
        }
        if (LoginCheckLoginBean.isCheckedWithoutBcrypt(security.getPassword())) {
            LoginCheckLoginBean.validateDummyPassword(passwords, password);
        }
        return false;
    }

    private static boolean checkToken(Security security, String securityToken) {
        return SpringUtils.getBean(SoapTokenService.class).validate(security, securityToken);
    }

    public static String generateSecurityToken(Security security) {
        return SpringUtils.getBean(SoapTokenService.class).issue(security);
    }
}
