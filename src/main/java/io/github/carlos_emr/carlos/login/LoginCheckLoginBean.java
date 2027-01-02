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


package io.github.carlos_emr.carlos.login;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Date;
import java.util.List;

import io.github.carlos_emr.carlos.security.PinCredentials;
import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.PMmodule.dao.SecUserRoleDao;
import io.github.carlos_emr.carlos.PMmodule.model.SecUserRole;
import io.github.carlos_emr.carlos.commn.dao.SecurityDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.managers.MfaManager;
import io.github.carlos_emr.carlos.managers.SecurityManager;
import io.github.carlos_emr.carlos.utility.EncryptionUtils;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import org.owasp.encoder.Encode;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

/**
 * Bean that validates user credentials and enforces authentication security policies for CARLOS EMR.
 *
 * <p>This bean performs the actual credential validation after {@link LoginCheckLogin} has
 * determined that the login attempt is not blocked by brute force protection.
 *
 * <p>Authentication checks performed:
 * <ul>
 *   <li>Username existence in security table</li>
 *   <li>Password validation (plain-text legacy or BCrypt hashed)</li>
 *   <li>PIN validation (local and remote access policies)</li>
 *   <li>Account expiration checking</li>
 *   <li>Password expiration warning (10 days before expiration)</li>
 *   <li>Legacy password hash migration to BCrypt</li>
 * </ul>
 *
 * <p>PIN policy enforcement:
 * <ul>
 *   <li>PIN required for WAN (remote) access when bRemotelockset == 1</li>
 *   <li>PIN required for LAN (local) access when bLocallockset == 1</li>
 *   <li>Legacy PINs are upgraded after both factors match</li>
 *   <li>PIN check skipped only when MFA is active for the system and the account</li>
 *   <li>PIN check disabled if global legacy PIN setting is off</li>
 * </ul>
 *
 * <p>Password hash migration:
 * <ul>
 *   <li>Legacy passwords (&lt; 20 chars) use plain-text comparison</li>
 *   <li>Modern passwords (&gt;= 20 chars) use BCrypt validation</li>
 *   <li>Successful legacy password login triggers automatic BCrypt migration</li>
 *   <li>Failed migration is logged but does not prevent login</li>
 * </ul>
 *
 * <p>Usage pattern:
 * <pre>
 * LoginCheckLoginBean bean = new LoginCheckLoginBean(securityManager, securityDao, providerDao, secUserRoleDao);
 * bean.ini(username, password, pin, ipAddress);
 * String[] result = bean.authenticate();
 * if (result != null &amp;&amp; result.length > 1) {
 *     // Success - result contains provider info
 *     Security security = bean.getSecurity();
 * } else if (result != null &amp;&amp; result[0].equals("expired")) {
 *     // Password expired
 * } else {
 *     // Authentication failed
 * }
 * </pre>
 *
 * @see LoginCheckLogin for brute force protection and authentication coordination
 * @see SecurityManager for password hashing and validation
 * @see MfaManager for multi-factor authentication operations
 * @since 2026-02-10
 */
public final class LoginCheckLoginBean {
    /** Logger instance for authentication events and errors */
    private static final Logger logger = MiscUtils.getLogger();

    /**
     * Legacy authentication grep anchor shared with {@link Login2Action}.
     *
     * <p>Operational log searches still use this distinctive prefix to identify credential
     * decisions emitted by the older login bean. Keep the token stable unless log dashboards and
     * runbooks are migrated at the same time.</p>
     */
    private static final String LOG_PRE = "Login!@#$: ";

    /**
     * Pre-computed BCrypt hash of a random decoy password, used only to equalize missing-user
     * authentication timing with the normal password-validation path.
     */
    @SuppressFBWarnings(value = "HARD_CODE_PASSWORD",
            justification = "BCrypt timing-equalization decoy: a pre-computed hash of a random "
                    + "throwaway password with no usable plaintext, used only to make "
                    + "missing-user paths take the same wall-clock time as real password checks")
    /** The prefix Spring Security's delegating encoder gives a BCrypt hash. */
    private static final String BCRYPT_PREFIX = "{bcrypt}";

    private static final String MISSING_USER_DUMMY_PASSWORD_HASH =
            "{bcrypt}$2b$10$YzOXP.2axkRiYS07sVHWkuyvQjcuwR.bGeZd5WHQVJ23py57UES8C"; // NOSONAR java:S2068,secrets:S8215 -- BCrypt decoy hash for timing equalization; not a usable credential // nosemgrep: generic.secrets.security.detected-bcrypt-hash.detected-bcrypt-hash -- BCrypt decoy hash for missing-user timing equalization; not a credential

    /** Security manager for password encoding, validation, and hash migration */
    private final SecurityManager securityManager;

    /** DAO for security account records */
    private final SecurityDao securityDao;

    /** DAO for provider profile records */
    private final ProviderDao providerDao;

    /** DAO for active provider role assignments */
    private final SecUserRoleDao secUserRoleDao;

    /**
     * Constructs a credential validation bean with its required collaborators.
     *
     * @param securityManager SecurityManager password encoding, validation, and hash migration service
     * @param securityDao SecurityDao DAO for security account records
     * @param providerDao ProviderDao DAO for provider profile records
     * @param secUserRoleDao SecUserRoleDao DAO for active provider role assignments
     */
    public LoginCheckLoginBean(SecurityManager securityManager, SecurityDao securityDao,
            ProviderDao providerDao, SecUserRoleDao secUserRoleDao) {
        this.securityManager = securityManager;
        this.securityDao = securityDao;
        this.providerDao = providerDao;
        this.secUserRoleDao = secUserRoleDao;
    }

    /** Username being authenticated */
    private String username = "";

    /** Plain-text password provided by user (cleared after authentication) */
    private String password = "";

    /** Provider PIN for local/remote access control */
    private String pin;

    /** Client IP address for LAN/WAN detection and audit logging */
    private String ip = "";

    /** Password hash from database for comparison */
    private String userpassword;

    /** Provider first name (populated from provider table) */
    private String firstname;

    /** Provider last name (populated from provider table) */
    private String lastname;

    /** Provider type/profession (populated from provider table) */
    private String profession;

    /** Comma-separated list of role names (populated from sec_user_role table) */
    private String rolename;

    /** Provider email address (populated from provider table) */
    private String email;

    /** Security object for authenticated user (contains password hash, PIN, expiration, etc.) */
    private Security security = null;

    /** Whether a verified password needs hash migration once caller eligibility checks succeed. */
    private boolean passwordHashUpgradeNeeded = false;
    private boolean pinHashUpgradeNeeded;

    /** Exact stored password value verified by the most recent successful {@link #passwordMatches}. */
    private String verifiedStoredPassword = null;

    /**
     * Initializes the bean with authentication credentials.
     *
     * <p>This method must be called before {@link #authenticate()}. It sets the
     * username, password, PIN, and IP address fields via their respective setters. The
     * PIN setter preserves legacy space-to-backspace transformation behavior. Passwords,
     * usernames and IP addresses are stored as supplied.
     *
     * @param user_name String the username to authenticate
     * @param password String the plain-text password
     * @param pin1 String the 4-digit provider PIN (may be null if PIN not required)
     * @param ip1 String the client IP address for LAN/WAN detection
     * @see #setUsername for username storage
     * @see #setPassword for exact password storage
     * @see #setPin for legacy PIN space-to-backspace transformation
     * @see #setIp for IP address storage
     */
    public void ini(String user_name, String password, String pin1, String ip1) {
        setUsername(user_name);
        setPassword(password);
        setPin(pin1);
        setIp(ip1);
    }

    /**
     * Performs complete authentication validation of user credentials.
     *
     * <p>This method executes the full authentication flow:
     * <ol>
     *   <li>Retrieve Security record from database via {@link #getUserID()}</li>
     *   <li>Validate PIN requirements (local vs. remote access policies)</li>
     *   <li>Check account expiration date: an expired account is reported as expired only when
     *       the password is right, and its password hash is not migrated</li>
     *   <li>Calculate password expiration warning (10 days before expiry)</li>
     *   <li>Validate password (BCrypt for modern hashes, plain-text for legacy)</li>
     *   <li>Migrate legacy plain-text passwords to BCrypt on successful auth</li>
     *   <li>Return provider information array on success</li>
     * </ol>
     *
     * <p>PIN validation rules:
     * <ul>
     *   <li>PIN required for locked networks unless the system will challenge the account for MFA</li>
     *   <li>Remote (WAN) access: PIN required if bRemotelockset == 1</li>
     *   <li>Local (LAN) access: PIN required if bLocallockset == 1</li>
     *   <li>PIN must be at least 3 characters</li>
     *   <li>Tagged PIN hashes are checked independently of the legacy storage format</li>
     *   <li>PIN compared in constant time</li>
     * </ul>
     *
     * <p>A PIN refusal spends one BCrypt verification against the decoy hash before refusing, as
     * an unknown user does, so it answers no faster than a wrong password. An expired account's
     * password is checked like any other, and a wrong one gets the ordinary refusal: the expiry is
     * not disclosed to a caller who does not hold the credential.</p>
     *
     * <p>Password validation:
     * <ul>
     *   <li>Legacy passwords (&lt; 20 chars): plain-text comparison</li>
     *   <li>Modern passwords (>= 20 chars): BCrypt validation via {@link SecurityManager}</li>
     *   <li>Successful legacy password login triggers automatic BCrypt migration</li>
     *   <li>Historical space-to-backspace passwords are verified only after the exact value fails,
     *       then migrated to a hash of the exact entered password</li>
     * </ul>
     *
     * <p>Return value formats:
     * <ul>
     *   <li>Success (length 7): [providerNo, firstName, lastName, profession, roles, expiredDays, email]</li>
     *   <li>Expired (length 1): ["expired"], only for the account's right password</li>
     *   <li>Failed (null): Authentication failed or user not found</li>
     * </ul>
     *
     * @return String[] authentication result array (see description for format)
     * @see #getUserID() for Security record retrieval
     * @see #isWAN() for LAN/WAN detection
     * @see #isPinRequired(Security, String) for PIN policy checking
     * @see SecurityManager#validatePassword for BCrypt password validation
     * @see SecurityManager#upgradeSavePasswordHash for legacy password migration
     */
    public String[] authenticate() {
        pinHashUpgradeNeeded = false;
        // Retrieve Security record and populate provider info (firstname, lastname, etc.)
        security = getUserID();

        // Fail authentication if user not found in security table
        if (security == null) {
            // Result intentionally ignored; BCrypt cost matches real users to prevent username enumeration.
            validateDummyPassword();
            return cleanNullObj(LOG_PRE + "No Such User: " + username);
        }

        // Every refusal below spends the same BCrypt work as a password check, so the answer time
        // does not tell a caller that the account exists and which check refused it.
        boolean wan = isWAN();
        boolean requiresPin = isPinRequired(security, wan);
        if (requiresPin && !PinCredentials.matches(securityManager, pin, security.getPin())) {
            if (PinCredentials.usesBcrypt(pin, security.getPin())) {
                validateSpaceCompatibilityDummyPassword();
            } else {
                validateDummyPassword();
            }
            return cleanNullObj(LOG_PRE + (wan ? "Pin-remote needed: " : "Pin-local needed: ") + username);
        }

        // An expired account (expiration date missing or in the past) is told so only once the
        // password is proved: a wrong password gets the ordinary refusal, so the "expired" answer
        // never discloses an account's status to a caller who does not hold its credential. The
        // password is checked without migrating its hash, since the account will not sign in.
        if (security.getBExpireset() != null && security.getBExpireset().intValue() == 1 && (security.getDateExpiredate() == null || security.getDateExpiredate().before(new Date()))) {
            if (!passwordMatches(false)) {
                return cleanNullObj(LOG_PRE + "password failed (expired account): " + username);
            }
            return cleanNullObjExpire(LOG_PRE + "Expired: " + username);
        }

        // Calculate days until password expiration for warning message
        String expired_days = "";
        if (security.getBExpireset() != null && security.getBExpireset().intValue() == 1) {
            // Warn user if password will expire within 10 days
            long date_expireDate = security.getDateExpiredate().getTime();
            long date_now = new Date().getTime();
            long date_diff = (date_expireDate - date_now) / (24 * 3600 * 1000);

            if (security.getBExpireset().intValue() == 1 && date_diff < 11) {
                expired_days = String.valueOf(date_diff);
            }
        }

        // Verify password without mutating the database here: callers (Login2Action) must first
        // verify provider active status, forced password reset, and MFA completion before
        // persisting any hash migration (#6779).
        boolean auth = passwordMatches(true);

        // Return provider information array on successful authentication
        if (auth) {
            pinHashUpgradeNeeded = requiresPin && !PinCredentials.isHashed(security.getPin());
            String[] strAuth = new String[7];
            strAuth[0] = security.getProviderNo();
            strAuth[1] = firstname;
            strAuth[2] = lastname;
            strAuth[3] = profession;
            strAuth[4] = rolename;
            strAuth[5] = expired_days;
            strAuth[6] = email;
            return strAuth;
        }
        // Return null on failed authentication
        else {
            return cleanNullObj(LOG_PRE + "password failed: " + username);
        }
    }

    /**
     * Checks the submitted password against the account's stored one without writing to the
     * database. When {@code trackUpgrade} is {@code true} and the password matches a legacy or
     * lower-cost form, sets {@link #isPasswordHashUpgradeNeeded()} so the caller can perform the
     * conditional hash upgrade after all eligibility checks succeed.
     *
     * @param trackUpgrade whether to flag a matching legacy or lower-cost hash for deferred
     *                     migration by the caller; {@code false} for expired accounts
     * @return {@code true} when the password matches; never when the stored password is missing
     *         or blank, or the submitted one is empty
     */
    private boolean passwordMatches(boolean trackUpgrade) {
        passwordHashUpgradeNeeded = false;
        verifiedStoredPassword = null;
        userpassword = security.getPassword();
        // An account with no stored password (the column defaults to '') and an attempt with no
        // password are never a match. A blank stored value is shorter than 20 characters, so it went
        // to the plaintext comparison, where an empty submission equalled it: anyone could sign in
        // to such an account by its user name alone (#7055). The decoy keeps this refusal as slow as
        // any other.
        if (userpassword == null || userpassword.isBlank() || password == null || password.isEmpty()) {
            validateDummyPassword();
            return false;
        }
        boolean auth = userpassword.length() < 20
                ? matchPlaintextPassword(trackUpgrade)
                : matchHashedPassword(trackUpgrade);
        if (auth) {
            verifiedStoredPassword = userpassword;
        }
        return auth;
    }

    private boolean matchPlaintextPassword(boolean trackUpgrade) {
        // Legacy password (< 20 chars): compare without prefix-length timing leakage.
        boolean auth = MessageDigest.isEqual(
                password.getBytes(StandardCharsets.UTF_8),
                userpassword.getBytes(StandardCharsets.UTF_8));
        if (!auth && password.indexOf(' ') >= 0) {
            auth = MessageDigest.isEqual(
                    password.replace(' ', '\b').getBytes(StandardCharsets.UTF_8),
                    userpassword.getBytes(StandardCharsets.UTF_8));
        }
        if (auth && trackUpgrade) {
            passwordHashUpgradeNeeded = true;
        }
        // Plaintext comparison is fast; always spend one decoy BCrypt check so timing matches
        // hashed accounts regardless of whether the caller later migrates the hash.
        validateDummyPassword();
        return auth;
    }

    private boolean matchHashedPassword(boolean trackUpgrade) {
        // Hashed password (>= 20 chars): BCrypt, or legacy SHA-1 until the first eligible sign-in
        boolean auth = this.securityManager.matchesPassword(this.password, userpassword);
        boolean matchedLegacySpace = false;
        if (!auth && password.indexOf(' ') >= 0) {
            // Older login code replaced ASCII spaces before checking or upgrading passwords.
            // Verify that historical candidate without mutating the row here.
            matchedLegacySpace = this.securityManager.matchesPassword(password.replace(' ', '\b'), userpassword);
            auth = matchedLegacySpace;
        }
        if (auth && trackUpgrade && (matchedLegacySpace || EncryptionUtils.isPasswordHashUpgradeNeeded(userpassword))) {
            passwordHashUpgradeNeeded = true;
        }
        if (!auth && isCheckedWithoutBcrypt(userpassword)) {
            // A legacy SHA-1 hash was checked without BCrypt: spend the decoy, so the refusal
            // takes as long as for a BCrypt account or a missing one.
            validateDummyPassword();
        }
        return auth;
    }

    /**
     * Cleans sensitive data and logs failed authentication attempt.
     *
     * <p>This method is called when authentication fails for reasons other than
     * password expiration (e.g., invalid credentials, missing PIN, user not found).
     *
     * <p>Security measures:
     * <ul>
     *   <li>Drops object references to userpassword and password fields after the failed attempt</li>
     *   <li>Logs failed attempt with OWASP-encoded username for PHI protection</li>
     *   <li>Returns null to indicate authentication failure</li>
     * </ul>
     *
     * @param errorMsg String the error message to log (not exposed to user for security)
     * @return null to indicate authentication failure
     * @see #cleanNullObjExpire for expired password cleanup
     */
    private String[] cleanNullObj(String errorMsg) {
        logger.warn(errorMsg);
        // SECURITY: OWASP encode username for HTML context to prevent injection in logs
        LogAction.addLogSynchronous("", "failed", LogConst.CON_LOGIN, Encode.forHtmlContent(username), ip);
        // Drop references after the failed attempt. These are immutable Strings, so this does not
        // wipe already-allocated heap contents.
        userpassword = null;
        password = null;
        return null;
    }

    /**
     * Builds a throwaway security record for the missing-user password validation path.
     *
     * @return Security object containing only the precomputed BCrypt dummy password hash
     */
    @SuppressFBWarnings(value = "HARD_CODE_PASSWORD",
            justification = "Sets the BCrypt timing-equalization decoy hash; see MISSING_USER_DUMMY_PASSWORD_HASH")
    // BCrypt timing-equalization decoy — sets dummy hash, not a real credential
    private static Security missingUserDummySecurity() {
        Security dummySecurity = new Security();
        dummySecurity.setPassword(MISSING_USER_DUMMY_PASSWORD_HASH);
        return dummySecurity;
    }

    @SuppressFBWarnings(value = "HARD_CODE_PASSWORD",
            justification = "Timing-only verification against the precomputed dummy BCrypt hash; "
                    + "neither result can authorize a login")
    private void validateDummyPassword() {
        validateDummyPassword(securityManager, password);
        validateSpaceCompatibilityDummyPassword();
    }

    @SuppressFBWarnings(value = "HARD_CODE_PASSWORD",
            justification = "Timing-only verification against the precomputed dummy BCrypt hash; "
                    + "the result can never authorize a login")
    private void validateSpaceCompatibilityDummyPassword() {
        if (password != null && password.indexOf(' ') >= 0) {
            // A failed real BCrypt login with spaces performs the same compatibility check.
            // Keep missing-user, PIN-failure, and legacy-plaintext failures at the same BCrypt work factor.
            securityManager.matchesPassword(password.replace(' ', '\b'), MISSING_USER_DUMMY_PASSWORD_HASH);
        }
    }

    /**
     * Spends one BCrypt verification against the decoy hash, for a caller about to refuse an
     * attempt without checking the account's own password.
     *
     * <p>Shared with the SOAP authentication path ({@code WsUtils}) so a refusal there costs what
     * a real password check costs. The result is always {@code false} and is discarded.</p>
     *
     * @param securityManager the manager that verifies passwords
     * @param password        the credential the caller sent; {@code null} is checked as empty
     */
    @SuppressFBWarnings(value = "HARD_CODE_PASSWORD",
            justification = "Timing-only verification against the precomputed dummy BCrypt hash; "
                    + "the result can never authorize a login")
    // BCrypt timing-equalization decoy: the result is discarded and cannot authorize anything.
    public static void validateDummyPassword(SecurityManager securityManager, String password) {
        securityManager.validatePassword(password == null ? "" : password, missingUserDummySecurity());
    }

    /**
     * Reports whether checking a password against {@code storedHash} spends no BCrypt work, so a
     * caller refusing that password must spend the decoy ({@link #validateDummyPassword(
     * SecurityManager, String)}) for the refusal to take as long as any other. A hash without the
     * {@value #BCRYPT_PREFIX} prefix is a legacy SHA-1 one (an OSCAR 19 import keeps it until the
     * account's first successful sign-in), checked with a single SHA-1 digest.
     *
     * @param storedHash the account's stored password hash
     * @return {@code true} unless {@code storedHash} is a BCrypt hash
     */
    public static boolean isCheckedWithoutBcrypt(String storedHash) {
        return storedHash == null || !storedHash.startsWith(BCRYPT_PREFIX);
    }

    /**
     * Reports whether the web login would demand the legacy PIN from this account at this
     * address.
     *
     * <p>The rule: the legacy PIN is enabled ({@code mfa.legacy.pin.enable}), MFA is not active
     * for this login, and the account's lock flag for the caller's network is set
     * ({@code b_RemoteLockSet} from a WAN address, {@code b_LocalLockSet} from an address in
     * {@code login_local_ip}).</p>
     *
     * @param security the account; must not be {@code null}
     * @param ip       the caller's address, as {@code request.getRemoteAddr()} reports it
     * @return {@code true} when a web login from {@code ip} must supply the PIN
     */
    public static boolean isPinRequired(Security security, String ip) {
        return isPinRequired(security, !LoginCheckLogin.ipFound(ip));
    }

    private static boolean isPinRequired(Security security, boolean wan) {
        if (!MfaManager.isOscarLegacyPinEnabled() || (MfaManager.isOscarMfaEnabled() && security.isUsingMfa())) {
            return false;
        }
        Integer lockFlag = wan ? security.getBRemotelockset() : security.getBLocallockset();
        return lockFlag != null && lockFlag.intValue() == 1;
    }

    /**
     * Cleans sensitive data and logs expired password authentication attempt.
     *
     * <p>This method is called when authentication fails due to account expiration.
     * Unlike {@link #cleanNullObj}, this returns a special "expired" indicator
     * that allows the caller to distinguish between expired accounts and invalid credentials.
     *
     * <p>Security measures:
     * <ul>
     *   <li>Drops object references to userpassword and password fields after the expired attempt</li>
     *   <li>Logs expiration event with OWASP-encoded username for PHI protection</li>
     *   <li>Returns ["expired"] array to indicate account expiration</li>
     * </ul>
     *
     * @param errorMsg String the error message to log (not exposed to user for security)
     * @return String[] array containing single "expired" element
     * @see #cleanNullObj for general authentication failure cleanup
     */
    private String[] cleanNullObjExpire(String errorMsg) {
        logger.warn(errorMsg);
        // SECURITY: OWASP encode username for HTML context to prevent injection in logs
        LogAction.addLogSynchronous("", "expired", LogConst.CON_LOGIN, Encode.forHtmlContent(username), ip);
        // Drop references after the expired attempt. These are immutable Strings, so this does not
        // wipe already-allocated heap contents.
        userpassword = null;
        password = null;
        return new String[]{"expired"};
    }

    /**
     * Retrieves Security record and populates provider information fields.
     *
     * <p>This method performs multiple database queries to collect all user information:
     * <ol>
     *   <li>Query security table for username to get Security record</li>
     *   <li>Query provider table for first name, last name, profession, email</li>
     *   <li>Query sec_user_role table for comma-separated role list</li>
     * </ol>
     *
     * <p>Side effects - populates instance fields:
     * <ul>
     *   <li>firstname - Provider's first name</li>
     *   <li>lastname - Provider's last name</li>
     *   <li>profession - Provider type/specialty</li>
     *   <li>email - Provider email address</li>
     *   <li>rolename - Comma-separated list of role names (e.g., "doctor,admin")</li>
     * </ul>
     *
     * @return Security the user's security record, or null if user not found
     * @see SecurityDao#findByUserName for database lookup
     */
    private Security getUserID() {

        List<Security> results = securityDao.findByUserName(username);
        Security security = null;
        if (results.size() > 0) security = results.get(0);

        if (security == null) {
            return null;
        }

        // Populate provider information from provider table
        Provider provider = providerDao.getProvider(security.getProviderNo());

        if (provider != null) {
            firstname = provider.getFirstName();
            lastname = provider.getLastName();
            profession = provider.getProviderType();
            email = provider.getEmail();
        }

        // Build comma-separated role list from sec_user_role table
        List<SecUserRole> roles = secUserRoleDao.getUserRoles(security.getProviderNo());
        for (SecUserRole role : roles) {
            // Only active (activeyn = 1) role assignments belong in the session role string;
            // an inactive assignment must not grant access. Boolean.TRUE.equals is null-tolerant.
            if (!Boolean.TRUE.equals(role.getActive())) {
                continue;
            }
            if (rolename == null) {
                rolename = role.getRoleName();
            } else {
                rolename += "," + role.getRoleName();
            }
        }

        return security;
    }

    /**
     * Determines if client is on wide area network (WAN) vs. local area network (LAN).
     *
     * <p>This method checks if the client IP matches any configured local network prefixes.
     * LAN clients are exempt from certain security restrictions like PIN requirements
     * and brute force protection.
     *
     * @return boolean true if client is on WAN (remote access), false if on LAN (local access)
     * @see LoginCheckLogin#ipFound for IP prefix matching logic
     */
    public boolean isWAN() {
        boolean bWAN = true;
        // Check if IP matches any configured local network prefix
        if (LoginCheckLogin.ipFound(ip)) bWAN = false;
        return bWAN;
    }

    /**
     * Sets the username for authentication.
     *
     * @param user_name String the username to authenticate
     */
    public void setUsername(String user_name) {
        this.username = user_name;
    }

    /**
     * Sets the exact password for authentication without trimming or replacing whitespace.
     * Historical space-to-backspace compatibility is handled only after exact verification fails.
     *
     * @param password String the plain-text password
     */
    public void setPassword(String password) {
        this.password = password == null ? "" : password;
    }

    /**
     * Sets the provider PIN for local/remote access control using the legacy space-to-backspace
     * transformation.
     *
     * <p>This method replaces ASCII space characters with backspace characters. It does not trim or
     * remove all whitespace.
     *
     * @param pin1 String the 4-digit provider PIN (may be null)
     */
    public void setPin(String pin1) {
        if (pin1 != null) {
            // Preserve legacy space-to-backspace behavior.
            this.pin = pin1.replace(' ', '\b');
        }
    }

    /**
     * Sets the client IP address for LAN/WAN detection and audit logging.
     *
     * @param ip1 String the client IP address
     */
    public void setIp(String ip1) {
        this.ip = ip1;
    }

    /**
     * Retrieves the Security object for the authenticated user.
     *
     * <p>This method should be called after {@link #authenticate()} returns
     * a successful result. The Security object contains the user's credentials,
     * PIN, MFA settings, and expiration configuration.
     *
     * @return Security the authenticated user's security record, or null if not yet authenticated
     * @see #authenticate() for authentication method that must be called first
     */
    public Security getSecurity() {
        return (security);
    }

    /**
     * Reports whether the password verified by {@link #authenticate()} came from a legacy or
     * lower-cost format that should be migrated via
     * {@link SecurityManager#upgradeSavePasswordHash(CharSequence, Security)} once caller
     * eligibility checks succeed.
     *
     * @return boolean {@code true} if a deferred hash upgrade is needed
     */
    public boolean isPasswordHashUpgradeNeeded() {
        return passwordHashUpgradeNeeded;
    }

    /**
     * Returns the exact stored password value verified during the most recent successful
     * authentication, or {@code null} when authentication did not verify a stored password.
     *
     * @return String the verified stored password value
     */
    public String getVerifiedStoredPassword() {
        return verifiedStoredPassword;
    }


    /** The caller may migrate this verified PIN after provider and reset checks pass. */
    public boolean isPinHashUpgradeNeeded() {
        return pinHashUpgradeNeeded;
    }
}
