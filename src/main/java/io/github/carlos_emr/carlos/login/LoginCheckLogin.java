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

import java.io.Serializable;
import java.util.Enumeration;
import java.util.GregorianCalendar;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Properties;
import java.util.Vector;
import java.util.concurrent.TimeUnit;

import org.apache.commons.lang3.StringUtils;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;

import io.github.carlos_emr.CarlosProperties;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

/**
 * Coordinates authentication validation and brute force protection for CARLOS EMR login.
 *
 * <p>This class serves as a facade for the authentication subsystem, coordinating:
 * <ul>
 *   <li>User credential validation via {@link LoginCheckLoginBean}</li>
 *   <li>IP-based brute force attack mitigation via {@link LoginList}</li>
 *   <li>Username-based account lockout for enhanced security</li>
 *   <li>Local network (LAN) vs. wide area network (WAN) detection</li>
 * </ul>
 *
 * <p>Security features:
 * <ul>
 *   <li><b>IP Blocking:</b> Blocks login attempts from IPs with repeated failures (when
 *       login_lock is not "true", the default). The count is per address and covers every
 *       account.</li>
 *   <li><b>Username Lockout:</b> Blocks an account at one client address after repeated failed
 *       login attempts from that address (when login_lock=true). The count is per (user name,
 *       address), so failures from one address cannot lock the account's owner out from
 *       another, and letter-case variants of a user name share one count. This mode replaces
 *       the IP block above rather than adding to it.</li>
 *   <li><b>LAN Exemption:</b> Exempts local network IPs from brute force protection</li>
 *   <li><b>In-flight attempts:</b> No more attempts are checked at once than the failures still
 *       allowed, so a burst cannot exceed login_max_failed_times. A sign-in arriving while that
 *       many are in flight, with no failure yet deciding a lockout, waits for one to settle
 *       instead of being refused as locked; staff signing in together from one NAT address are
 *       therefore admitted one after another. If the wait runs out the refusal is reported as
 *       busy ({@link #wasRefusedAsBusy()}), never as a lockout.</li>
 *   <li><b>Timeout Management:</b> Automatically removes expired block entries</li>
 *   <li><b>Configurable Thresholds:</b> Uses login_max_failed_times and login_max_duration properties</li>
 * </ul>
 *
 * <p>Neither mode caps the failures against one account across addresses. Guessing spread over
 * K addresses gets about K times login_max_failed_times tries per login_max_duration against
 * one account. This is deliberate: a count kept per account alone, as username mode once kept
 * it, let anyone who knew a user name lock its owner out from everywhere. Nothing in this class
 * replaces that aggregate cap. What remains against distributed guessing is per address (the
 * lockout above, and the packaged nginx's rate limit on /login where it fronts CARLOS), plus the
 * second factor some accounts must also supply: an MFA code, or the PIN of an account with a
 * remote PIN signing in from a WAN address.
 *
 * <p>Configuration properties (from {@link CarlosProperties}):
 * <ul>
 *   <li>login_local_ip - Comma-separated list of local IP prefixes to exempt from blocking
 *       (entries are trimmed; blank entries are ignored)</li>
 *   <li>login_lock - "true" to enable per-address username locking, otherwise IP-based only</li>
 *   <li>login_max_failed_times - Maximum failed attempts before blocking</li>
 *   <li>login_max_duration - Duration (minutes) before removing expired block entries</li>
 * </ul>
 *
 * <p>Usage pattern:
 * <pre>
 * LoginCheckLogin cl = new LoginCheckLogin();
 * if (cl.isBlock(ip, userName)) {
 *     // Account is locked due to failed attempts
 * } else {
 *     String[] result = cl.auth(userName, password, pin, ip);
 *     if (result != null &amp;&amp; result.length > 1) {
 *         // Authentication successful
 *         Security security = cl.getSecurity();
 *     } else {
 *         // Authentication failed
 *         cl.updateLoginList(ip, userName);
 *     }
 * }
 * </pre>
 *
 * @see LoginCheckLoginBean for credential validation logic
 * @see LoginList for singleton login attempt tracking
 * @see LoginInfoBean for individual login attempt tracking
 * @since 2026-02-10
 */
public final class LoginCheckLogin {
    /** Flag indicating if client is on WAN (true) or LAN (false); LAN clients bypass brute force protection */
    boolean bWAN = true;

    /** Bean responsible for actual credential validation */
    /** Dedicated private monitor serializing all compound operations on the shared {@link LoginList}. */
    private static final Object LOCK_LIST_MONITOR = new Object();
    private static final String PROP_LOGIN_LOCK = "login_lock";
    private static final String PROP_MAX_FAILED_TIMES = "login_max_failed_times";
    private static final String PROP_MAX_DURATION = "login_max_duration";

    LoginCheckLoginBean lb = null;

    /** Login info bean for tracking current login attempt */
    LoginInfoBean linfo = null;

    /** Singleton registry of blocked IPs and usernames with failed login attempts */
    LoginList llist = null;

    /**
     * How long {@link #isBlockAndReserve(String, String)} waits, by default, for attempts already
     * in flight under the same lockout key to settle before refusing a sign-in as busy. An attempt
     * holds its slot for one credential check, well under a second; a burst of failures decides
     * the lockout as soon as the first slots settle, so waiters are not held for a failing burst.
     */
    static final long DEFAULT_RESERVATION_WAIT_MILLIS = 10_000L;

    /** In-flight attempt slot reserved by {@link #isBlockAndReserve(String, String)} for this request. */
    private AttemptReservation activeReservation = null;

    /** Upper bound on the wait in {@link #isBlockAndReserve(String, String)}, in milliseconds. */
    private final long reservationWaitMillis;

    /** Whether the last {@link #isBlockAndReserve(String, String)} refusal was "busy" rather than a lockout. */
    private boolean refusedAsBusy = false;

    /**
     * Constructs a new LoginCheckLogin instance for authentication coordination.
     *
     * <p>Initializes with WAN mode enabled (brute force protection active).
     * Call {@link #auth} to validate credentials and {@link #isBlock} to check
     * if IP or username is currently blocked.
     */
    public LoginCheckLogin() {
        this(DEFAULT_RESERVATION_WAIT_MILLIS);
    }

    /**
     * Constructs an instance whose {@link #isBlockAndReserve(String, String)} waits at most the
     * given time for in-flight attempts to settle. Tests use it to reach the busy refusal quickly.
     *
     * @param reservationWaitMillis long the longest wait, in milliseconds; negative means none
     */
    LoginCheckLogin(long reservationWaitMillis) {
        this.reservationWaitMillis = Math.max(0L, reservationWaitMillis);
    }

    /**
     * Checks if an IP address matches any configured local network prefix.
     *
     * <p>Local network IPs are exempt from brute force protection. The login_local_ip
     * property contains a comma-separated list of IP prefixes (e.g., "192.168,10.0,172.16").
     *
     * <p>Example configuration:
     * <pre>login_local_ip=192.168,10.0,172.16</pre>
     * This would match: 192.168.1.100, 10.0.0.50, 172.16.254.1
     *
     * <p>Entries are trimmed and blank entries are skipped. An empty prefix would match every
     * address, so a stray comma ({@code ",192.168"}) used to exempt every client from lockout
     * and from the remote PIN.</p>
     *
     * @param IPToCheck String the IP address to check
     * @return boolean true if IP starts with any configured local prefix, false otherwise
     */
    static boolean ipFound(String IPToCheck) {
        String prop = CarlosProperties.getInstance().getProperty("login_local_ip");
        if (!StringUtils.isEmpty(prop)) {
            String[] props = prop.split(",");
            // Check each configured local IP prefix
            for (String p : props) {
                String prefix = p.trim();
                if (!prefix.isEmpty() && IPToCheck.startsWith(prefix)) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * Checks if an IP address is currently blocked due to failed login attempts.
     *
     * <p>This method:
     * <ol>
     *   <li>Checks if IP is on local network (exempted from blocking)</li>
     *   <li>Removes expired block entries from the login list</li>
     *   <li>Checks if the IP has a block status (status == 0)</li>
     * </ol>
     *
     * <p>Local network (LAN) IPs are never blocked. Only WAN IPs are subject to
     * brute force protection.
     *
     * @param ip String the IP address to check
     * @return boolean true if IP is blocked, false if IP is allowed to attempt login
     * @see #ipFound for local network detection
     * @see LoginInfoBean#getTimeOutStatus for timeout checking
     */
    public boolean isBlock(String ip) {
        boolean bBlock = false;

        // Check if IP is on local network (LAN clients bypass brute force protection)
        if (ipFound(ip)) bWAN = false;

        GregorianCalendar now = new GregorianCalendar();
        LoginList lockList = lockList();

        // Clean up expired block entries and check block status for WAN clients only
        if (bWAN) {
            synchronized (LOCK_LIST_MONITOR) {
                // Remove timed-out block entries
                removeExpired(lockList, now);

                // Check if this IP is blocked (status == 0 or pending slots exhausted)
                LoginInfoBean entry = (LoginInfoBean) lockList.get(ip);
                if (entry != null && entry.isBlocked()) {
                    bBlock = true;
                }
            }
        }

        return bBlock;
    }

    /**
     * Checks if a username or IP is currently blocked due to failed login attempts.
     *
     * <p>This method provides username-based account lockout when the login_lock
     * property is set to "true". Otherwise, it falls back to IP-based blocking.
     *
     * <p>The username lockout is scoped to the client address: failures from one address block
     * that account at that address only. A count kept per account alone let anyone who knew a
     * user name lock its owner out from everywhere by failing a few logins. Letter-case variants
     * of a user name share one count, because the security table matches user names
     * case-insensitively and each spelling reaches the same password.
     *
     * <p>Expired entries are dropped here, which is what bounds a username lockout to
     * {@code login_max_duration}. Callers return as soon as this reports a block, so
     * {@link #updateLockList} never runs for a blocked username and cannot expire the entry
     * on its behalf; without the sweep below only an administrator using {@code UnLock2Action}
     * could release the account.
     *
     * @param ip String the client IP address (used for LAN detection and to scope the lockout)
     * @param userName String the username attempting to log in
     * @return boolean true if username is blocked, false if allowed to attempt login
     * @see #isBlock(String) for IP-based blocking (fallback mode)
     */
    public boolean isBlock(String ip, String userName) {
        Properties p = CarlosProperties.getInstance();
        // Check configuration to determine if username-based locking is enabled
        if (!p.getProperty(PROP_LOGIN_LOCK, "").trim().equals("true")) {
            return isBlock(ip);
        }

        boolean bBlock = false;
        // Check if IP is on local network (LAN clients bypass brute force protection)
        if (ipFound(ip)) bWAN = false;

        GregorianCalendar now = new GregorianCalendar();
        // Login2Action builds a LoginCheckLogin per request, so the synchronized modifier on
        // updateLockList() serializes nothing across requests; the shared LoginList is the only
        // usable monitor. The sweep and the status read have to be one step, or a concurrent
        // failure can insert a replacement entry in between that this thread then removes,
        // restarting the attempt counter and letting an attacker stay under the threshold.
        // The local holds a stable reference so the monitor cannot be the reassignable field.
        LoginList lockList = lockList();
        synchronized (LOCK_LIST_MONITOR) {
            // Sweep every timed-out entry, not just this username's: with login_lock=true
            // nothing else evicts the shared list, so entries for usernames that are never
            // retried would otherwise accumulate for the life of the process. This mirrors
            // what the IP path already does in isBlock(String).
            removeExpired(lockList, now);

            // Check if this username is blocked at this address (status == 0 or pending slots exhausted); an
            // elapsed tracking window is already gone, so the next failure opens a fresh one.
            LoginInfoBean entry = (LoginInfoBean) lockList.get(new AccountAddressKey(userName, ip));
            if (entry != null && entry.isBlocked()) {
                bBlock = true;
            }
        }

        return bBlock;
    }

    /**
     * Whether counted failures have locked this address, or this user name at it. Unlike
     * {@link #isBlock(String, String)} it leaves out attempts that are still being checked, so the
     * request that holds one of them is not refused because of its own.
     *
     * @param ip String the client IP address
     * @param userName String the username attempting authentication
     * @return boolean {@code true} when locked out; always {@code false} for a LAN-exempt address
     */
    boolean isLockedOut(String ip, String userName) {
        if (ipFound(ip)) {
            return false;
        }
        boolean useUsernameLock = CarlosProperties.getInstance()
                .getProperty(PROP_LOGIN_LOCK, "").trim().equals("true");
        LoginList lockList = lockList();
        synchronized (LOCK_LIST_MONITOR) {
            removeExpired(lockList, new GregorianCalendar());
            LoginInfoBean entry = (LoginInfoBean) lockList.get(
                    useUsernameLock ? new AccountAddressKey(userName, ip) : ip);
            return entry != null && entry.getStatus() == 0;
        }
    }

    /**
     * Atomically checks lockout state and reserves one in-flight attempt slot before expensive
     * credential verification (BCrypt) runs.
     *
     * <p>Prevents check-then-act TOCTOU races where parallel login requests all pass
     * {@link #isBlock(String, String)} before the first BCrypt failure calls
     * {@link #updateLoginList(String, String)}. Callers that receive {@code false} (not blocked)
     * MUST settle the reservation in a {@code try/finally} block via
     * {@link #updateLoginList(String, String)} on failure and {@link #releaseReservedAttempt()}
     * in {@code finally}.</p>
     *
     * <p>No more attempts run at once than the failures still allowed. When that many are in
     * flight and no committed failure has locked the key, this waits, up to the instance's wait
     * bound, for one of them to settle: a success frees its slot, a failure may decide the
     * lockout. Every settlement wakes the waiters to look again. A caller refused because the
     * wait ran out, or because its thread was interrupted, is told so by
     * {@link #wasRefusedAsBusy()}; nothing is counted against the account for it. The wait
     * holds only the shared list's monitor, released while waiting, never this instance's.</p>
     *
     * @param ip String the client IP address
     * @param userName String the username attempting authentication
     * @return boolean {@code true} if refused (locked out, or still busy when the wait ran out);
     *         {@code false} if an attempt slot was reserved or the client is LAN-exempt
     */
    public boolean isBlockAndReserve(String ip, String userName) {
        synchronized (this) {
            releaseReservedAttempt();
            refusedAsBusy = false;
            if (ipFound(ip)) {
                bWAN = false;
                return false;
            }
        }
        Properties p = CarlosProperties.getInstance();
        boolean useUsernameLock = p.getProperty(PROP_LOGIN_LOCK, "").trim().equals("true");

        int maxFailedTimes = parseIntProperty(p, PROP_MAX_FAILED_TIMES, 3);
        int maxDuration = parseIntProperty(p, PROP_MAX_DURATION, 10);
        if (maxFailedTimes < 1) {
            // Zero or less has always meant that the first failure locks, which is what 1 does
            // here, and what updateLoginList still records for it. Refusing every WAN sign-in
            // instead would lock every remote user out, including on installs that carried the
            // value over from an earlier release.
            maxFailedTimes = 1;
        }

        Object key = useUsernameLock ? new AccountAddressKey(userName, ip) : ip;
        LoginList lockList = lockList();
        long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(reservationWaitMillis);
        AttemptReservation reservation = null;
        boolean busy = false;
        synchronized (LOCK_LIST_MONITOR) {
            for (;;) {
                GregorianCalendar now = new GregorianCalendar();
                removeExpired(lockList, now);
                LoginInfoBean entry = (LoginInfoBean) lockList.get(key);
                if (entry == null) {
                    entry = LoginInfoBean.forPendingReservation(now, maxFailedTimes, maxDuration);
                    lockList.put(key, entry);
                    reservation = new AttemptReservation(lockList, key, entry);
                    break;
                }
                if (entry.tryReservePending(now, maxFailedTimes, maxDuration)) {
                    reservation = new AttemptReservation(lockList, key, entry);
                    break;
                }
                if (!entry.isHeldOnlyByPendingAttempts()) {
                    // Committed failures locked the key: refuse now, as before.
                    break;
                }
                long remaining = deadline - System.nanoTime();
                if (remaining <= 0L) {
                    busy = true;
                    break;
                }
                try {
                    // Releases the monitor while waiting; every settlement calls notifyAll.
                    TimeUnit.NANOSECONDS.timedWait(LOCK_LIST_MONITOR, remaining);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    busy = true;
                    break;
                }
            }
        }
        synchronized (this) {
            // Nothing else uses an instance concurrently in practice (one per request), but a
            // reservation recorded meanwhile must not leak a pending slot.
            releaseReservedAttempt();
            activeReservation = reservation;
            refusedAsBusy = busy;
        }
        return reservation == null;
    }

    /**
     * Reports whether the last {@link #isBlockAndReserve(String, String)} refusal came from
     * attempts still in flight outlasting the wait rather than from a lockout. Nothing was
     * counted against the account; the caller should ask the user to try again in a moment
     * instead of saying the account is locked.
     *
     * @return boolean {@code true} when the last refusal was "busy", {@code false} otherwise
     */
    public synchronized boolean wasRefusedAsBusy() {
        return refusedAsBusy;
    }

    /**
     * Releases any uncommitted in-flight attempt slot previously reserved by
     * {@link #isBlockAndReserve(String, String)}. Safe and idempotent to invoke in a
     * {@code finally} block after both successful and failed authentication attempts.
     */
    public synchronized void releaseReservedAttempt() {
        AttemptReservation reservation = this.activeReservation;
        if (reservation == null) {
            return;
        }
        this.activeReservation = null;
        LoginList lockList = reservation.lockList;
        synchronized (LOCK_LIST_MONITOR) {
            reservation.entry.releasePending();
            if (lockList.get(reservation.key) == reservation.entry && reservation.entry.isEmpty()) {
                lockList.remove(reservation.key);
            }
            // A freed slot may admit a sign-in waiting in isBlockAndReserve.
            LOCK_LIST_MONITOR.notifyAll();
        }
    }

    /**
     * Resolves the application-scoped lock list, caching it in {@link #llist}.
     *
     * <p>The block checks resolve it lazily, but the forced-password-reset submit path in
     * {@code Login2Action} records a failed attempt without ever calling {@code isBlock}, so the
     * update paths cannot assume the field is already populated.
     *
     * @return the shared LoginList singleton, never null
     */
    private LoginList lockList() {
        // Wait for singleton LoginList to initialize
        while (llist == null) {
            llist = LoginList.getLoginListInstance();
        }
        return llist;
    }

    /**
     * Drops every entry whose tracking window has elapsed and that has no in-flight attempts.
     * The caller holds the list's monitor. Keys are client addresses (IP mode) or
     * {@link AccountAddressKey}s (username mode); both can be present after {@code login_lock}
     * is changed, so keys are not cast.
     */
    private static void removeExpired(LoginList lockList, GregorianCalendar now) {
        for (Enumeration e = lockList.keys(); e.hasMoreElements(); ) {
            Object tracked = e.nextElement();
            // A Hashtable holds no null values, and the caller's monitor keeps the entry in place.
            LoginInfoBean entry = (LoginInfoBean) lockList.get(tracked);
            if (entry.getPending() == 0 && entry.getTimeOutStatus(now)) {
                lockList.remove(tracked);
            }
        }
    }

    private static int parseIntProperty(Properties p, String key, int defaultValue) {
        String raw = p.getProperty(key);
        if (raw == null || raw.isBlank()) {
            return defaultValue;
        }
        try {
            return Integer.parseInt(raw.trim());
        } catch (NumberFormatException e) {
            MiscUtils.getLogger().warn("Malformed integer property {}='{}'; using default {}",
                    LogSafe.sanitize(key), LogSafe.sanitize(raw), defaultValue);
            return defaultValue;
        }
    }

    /**
     * Authenticates user credentials (username, password, and PIN).
     *
     * <p>This method delegates to {@link LoginCheckLoginBean} for actual credential
     * validation. The authentication result is returned as a String array with different
     * meanings based on array length:
     *
     * <p>Success (length > 1): Array contains:
     * <pre>
     * [0] = provider number
     * [1] = first name
     * [2] = last name
     * [3] = profession
     * [4] = roles
     * [5] = expired days (for password expiration warning)
     * [6] = email
     * </pre>
     *
     * <p>Failure:
     * <ul>
     *   <li>{@code ["expired"]} - Password has expired</li>
     *   <li>{@code null} - Authentication failed (invalid credentials)</li>
     * </ul>
     *
     * @param user_name String the username (validated to alphanumeric format)
     * @param password String the plain-text password
     * @param pin String the 4-digit provider PIN
     * @param ip String the client IP address for audit logging
     * @return String[] authentication result array (see description for format)
     * @see LoginCheckLoginBean#authenticate for validation logic
     * @see #getSecurity for retrieving the Security object after successful authentication
     */
    public String[] auth(String user_name, String password, String pin, String ip) {
        lb = new LoginCheckLoginBean();
        lb.ini(user_name, password, pin, ip);
        return lb.authenticate();
    }

    /**
     * Retrieves the Security object for the authenticated user.
     *
     * <p>This method only works after calling {@link #auth} successfully.
     * If auth() has not been called or authentication failed, this will return null.
     *
     * <p>The Security object contains:
     * <ul>
     *   <li>Security number (primary key)</li>
     *   <li>Username</li>
     *   <li>Password hash</li>
     *   <li>Provider number</li>
     *   <li>PIN</li>
     *   <li>MFA configuration (if enabled)</li>
     *   <li>Force password reset flag</li>
     *   <li>Account expiration date</li>
     * </ul>
     *
     * @return Security the authenticated user's security record, or null if auth not yet called
     * @see #auth for authentication method that must be called first
     */
    public Security getSecurity() {
        return (lb.getSecurity());
    }

    /**
     * Reports whether the most recent successful {@link #auth(String, String, String, String)}
     * verified a legacy or lower-cost password hash that should be upgraded once all caller
     * eligibility checks (active provider, forced reset, MFA) have succeeded.
     *
     * @return boolean {@code true} when a deferred password-hash migration is needed
     */
    public boolean isPasswordHashUpgradeNeeded() {
        return lb != null && lb.isPasswordHashUpgradeNeeded();
    }

    /**
     * Returns the exact stored password value verified during the most recent successful
     * {@link #auth} call, or {@code null} when none succeeded.
     *
     * @return String the verified stored password hash/value for conditional-update preconditions
     */
    public String getVerifiedStoredPassword() {
        return lb != null ? lb.getVerifiedStoredPassword() : null;
    }

    /**
     * Records a failed login attempt for IP or username-based blocking.
     *
     * <p>When an attempt slot was previously reserved on this instance via
     * {@link #isBlockAndReserve(String, String)}, that pending slot is atomically committed as a
     * failed attempt instead of double-counting. Otherwise this delegates to either
     * {@link #updateLoginList(String)} for IP-based blocking or
     * {@link #updateLockList(String, String)} for per-address username blocking, depending on the
     * {@code login_lock} configuration property.</p>
     *
     * @param ip String the client IP address
     * @param userName String the username that failed authentication
     * @see #isBlock(String, String) to check if IP or username is now blocked
     */
    public synchronized void updateLoginList(String ip, String userName) {
        if (commitReservedAttemptFailure(ip, userName)) {
            return;
        }
        Properties p = CarlosProperties.getInstance();
        // Resolve the LAN exemption here rather than relying on a preceding isBlock: the
        // forced-password-reset submit path in Login2Action records a failure on a fresh
        // LoginCheckLogin, where bWAN is still at its WAN default. Without this a LAN client
        // failing that form would be tracked, and could be locked out, despite the exemption.
        if (ipFound(ip)) bWAN = false;

        // Choose blocking strategy based on configuration
        if (!p.getProperty(PROP_LOGIN_LOCK, "").trim().equals("true")) {
            updateLoginList(ip);
        } else {
            updateLockList(ip, userName);
        }
    }

    private boolean commitReservedAttemptFailure(String ip, String userName) {
        AttemptReservation reservation = this.activeReservation;
        if (reservation == null) {
            return false;
        }
        this.activeReservation = null;
        LoginList lockList = reservation.lockList;
        GregorianCalendar now = new GregorianCalendar();
        LoginInfoBean committed = null;
        synchronized (LOCK_LIST_MONITOR) {
            if (lockList.get(reservation.key) == reservation.entry) {
                reservation.entry.commitPendingFailure(now);
                linfo = reservation.entry;
                committed = reservation.entry;
            } else {
                // Entry was unlocked/removed while this attempt was in flight; release pending only.
                reservation.entry.releasePending();
            }
            // Waiters in isBlockAndReserve re-check: a slot is free, or the lockout is now decided.
            LOCK_LIST_MONITOR.notifyAll();
        }
        if (committed != null) {
            String target = reservation.key instanceof AccountAddressKey ? LogSafe.sanitize(userName) : LogSafe.sanitize(ip);
            MiscUtils.getLogger().debug("{}  status: {} times: {} time: ", target, committed.getStatus(), committed.getTimes());
        }
        return true;
    }

    /**
     * Records a failed login attempt for IP-based blocking.
     *
     * <p>For WAN clients, this method:
     * <ol>
     *   <li>Creates a new LoginInfoBean if this is the first failed attempt from this IP</li>
     *   <li>Updates existing LoginInfoBean if IP already has failed attempts</li>
     *   <li>Blocks the IP if failed attempts exceed login_max_failed_times threshold</li>
     * </ol>
     *
     * <p>LAN clients (bWAN == false) are never tracked or blocked.
     *
     * @param ip String the client IP address that failed authentication
     * @see LoginInfoBean#updateLoginInfoBean for attempt tracking logic
     */
    public synchronized void updateLoginList(String ip) {
        Properties p = CarlosProperties.getInstance();
        // Resolve the LAN exemption from the address so this overload is correct even when no
        // block check has run on this instance yet.
        if (ipFound(ip)) bWAN = false;

        // Only track WAN clients (LAN clients are exempt from brute force protection)
        if (bWAN) {
            // Reachable without a preceding isBlock on the forced-password-reset path, where a
            // fresh LoginCheckLogin has not resolved the singleton yet.
            LoginList lockList = lockList();
            GregorianCalendar now = new GregorianCalendar();
            // Same monitor as the sweep in isBlock(String): the lookup, increment and write-back
            // have to be one step, or concurrent failures read the same count and one increment
            // is lost, letting an attacker exceed login_max_failed_times.
            synchronized (LOCK_LIST_MONITOR) {
                // Create new tracking entry if first failure from this IP
                if (lockList.get(ip) == null) {
                    linfo = new LoginInfoBean(now, parseIntProperty(p, PROP_MAX_FAILED_TIMES, 3),
                            parseIntProperty(p, PROP_MAX_DURATION, 10));
                }
                // Update existing tracking entry
                else {
                    linfo = (LoginInfoBean) lockList.get(ip);
                    linfo.updateLoginInfoBean(now, 1);
                }
                lockList.put(ip, linfo);
                // A failure recorded outside a reservation may decide a lockout for waiters.
                LOCK_LIST_MONITOR.notifyAll();
            }
            // Read through the entry this thread just wrote: re-reading the shared list here can
            // race with an expiry sweep that has since removed it.
            MiscUtils.getLogger().debug("{}  status: {} times: {} time: ", ip, linfo.getStatus(), linfo.getTimes());
        }
    }

    /**
     * Records a failed login attempt for username-based blocking.
     *
     * <p>For WAN clients, this method:
     * <ol>
     *   <li>Creates a new LoginInfoBean if this is the first failed attempt for this username</li>
     *   <li>Updates existing LoginInfoBean if username already has failed attempts</li>
     *   <li>Blocks the username if failed attempts exceed login_max_failed_times threshold</li>
     * </ol>
     *
     * <p>The count is kept per (user name, client address), as {@link #isBlock(String, String)}
     * reads it, so a failure from one address never blocks the account at another.
     *
     * <p>LAN clients are never tracked or blocked.
     *
     * @param ip String the client IP address that failed authentication
     * @param userName String the username that failed authentication
     * @see LoginInfoBean#updateLoginInfoBean for attempt tracking logic
     */
    public synchronized void updateLockList(String ip, String userName) {
        Properties p = CarlosProperties.getInstance();
        if (ipFound(ip)) bWAN = false;
        // Only track WAN clients (LAN clients are exempt from brute force protection)
        if (bWAN) {
            AccountAddressKey key = new AccountAddressKey(userName, ip);
            GregorianCalendar now = new GregorianCalendar();
            // Same monitor as the expiry sweep in isBlock(String, String). The lookup, increment
            // and write-back have to be one step: concurrent failures otherwise read the same
            // count and one increment is lost, and an entry expired between the lookup and the
            // write would be silently resurrected.
            LoginList lockList = lockList();
            synchronized (LOCK_LIST_MONITOR) {
                // Create new tracking entry if first failure for this username at this address
                if (lockList.get(key) == null) {
                    linfo = new LoginInfoBean(now, parseIntProperty(p, PROP_MAX_FAILED_TIMES, 3),
                            parseIntProperty(p, PROP_MAX_DURATION, 10));
                }
                // Update existing tracking entry
                else {
                    linfo = (LoginInfoBean) lockList.get(key);
                    linfo.updateLoginInfoBean(now, 1);
                }
                // Hashtable.put keeps the key already stored, so the listed spelling stays the
                // first one seen while the entry lives.
                lockList.put(key, linfo);
                // A failure recorded outside a reservation may decide a lockout for waiters.
                LOCK_LIST_MONITOR.notifyAll();
            }
            // Read through the entry this thread just wrote: re-reading the shared list here
            // can race with an expiry sweep that has since removed it.
            MiscUtils.getLogger().debug("{}  status: {} times: {} time: ", LogSafe.sanitize(userName), linfo.getStatus(), linfo.getTimes());
        }
    }

    /**
     * Unlocks a blocked username, removing it from the login attempt tracking list.
     *
     * <p>This method is typically called by administrators to manually unblock
     * an account that was locked due to failed login attempts. The name is a client address
     * (IP mode) or a user name; a user name is unlocked at every address and in every letter
     * case, matching the single entry {@link #findLockList} shows for it.
     *
     * @param userName String the username (or client address) to unlock
     * @return boolean true if username was found and removed from block list, false if not found
     * @see #findLockList for retrieving all currently blocked usernames/IPs
     */
    public boolean unlock(String userName) {
        LoginList lockList = lockList();
        // One step under the shared monitor: two administrators unlocking the same entry at once
        // cannot both see success (and both write an unlock audit row).
        synchronized (LOCK_LIST_MONITOR) {
            boolean removed = lockList.remove(userName) != null;
            String folded = foldUserName(userName);
            for (Iterator<?> keys = lockList.keySet().iterator(); keys.hasNext(); ) {
                if (keys.next() instanceof AccountAddressKey account && account.foldedName.equals(folded)) {
                    keys.remove();
                    removed = true;
                }
            }
            if (removed) {
                // Sign-ins waiting on the removed entry start afresh.
                LOCK_LIST_MONITOR.notifyAll();
            }
            return removed;
        }
    }

    /**
     * Retrieves the list of all currently blocked usernames or IPs.
     *
     * <p>This method returns all entries in the login tracking list, including:
     * <ul>
     *   <li>Blocked usernames (if username-based locking is enabled)</li>
     *   <li>Blocked IP addresses (if IP-based blocking is enabled)</li>
     *   <li>Entries with failed attempts that haven't yet reached block threshold</li>
     * </ul>
     *
     * <p>Administrators can use this to view currently locked accounts and
     * selectively unlock them using {@link #unlock}. A user name tracked at several addresses,
     * or in several letter cases, is listed once. Each address keeps the spelling first recorded
     * there; when those differ, which address's spelling is listed is not defined.
     *
     * @return Vector list of blocked usernames or IP addresses (String objects)
     * @deprecated Use List instead of Vector for thread-safe collections
     * @see #unlock for manually unlocking a blocked username/IP
     */
    @Deprecated
    public Vector<String> findLockList() {
        Vector<String> ret = new Vector<>();
        Map<String, String> accounts = new LinkedHashMap<>();

        LoginList lockList = lockList();
        synchronized (LOCK_LIST_MONITOR) {
            // Collect all keys (usernames or IPs) that have at least one committed failure;
            // pure in-flight reservations (times == 0) are not locked entries.
            for (Enumeration e = lockList.keys(); e.hasMoreElements(); ) {
                Object tracked = e.nextElement();
                LoginInfoBean entry = (LoginInfoBean) lockList.get(tracked);
                if (entry.getTimes() <= 0) {
                    continue;
                }
                if (tracked instanceof AccountAddressKey account) {
                    accounts.putIfAbsent(account.foldedName, account.displayName);
                } else {
                    ret.add((String) tracked);
                }
            }
        }
        ret.addAll(accounts.values());
        return ret;
    }

    /**
     * Folds a user name the way the lockout compares it: without letter case, as the security
     * table's collation matches user names. Callers that compare names against the lock list
     * (the Unlock Account screen's site filter) use the same fold.
     *
     * @param userName the user name; {@code null} folds to the empty string
     * @return the folded name, never {@code null}
     */
    // FindSecBugs IMPROPER_UNICODE: folds a user name to match the security table's
    // case-insensitive collation for lockout counting and unlock listing; it grants nothing, and
    // a fold that merges more spellings only makes the lockout count stricter.
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "folds a user name to match the "
            + "security table's case-insensitive collation for lockout counting; it grants nothing")
    public static String foldUserName(String userName) {
        return Objects.toString(userName, "").toLowerCase(Locale.ROOT);
    }

    /**
     * Lock-list key for the username lockout: one user name at one client address.
     *
     * <p>Equality ignores the letter case of the name, because the security table matches user
     * names case-insensitively, and keeps the spelling first recorded for display on the Unlock
     * Account screen, which posts it back to {@link #unlock}.</p>
     */
    static final class AccountAddressKey implements Serializable {
        private static final long serialVersionUID = 1L;

        final String displayName;
        final String foldedName;
        final String address;

        AccountAddressKey(String userName, String address) {
            this.displayName = Objects.toString(userName, "");
            this.foldedName = foldUserName(userName);
            this.address = address;
        }

        @Override
        public boolean equals(Object other) {
            if (!(other instanceof AccountAddressKey key)) {
                return false;
            }
            return foldedName.equals(key.foldedName) && Objects.equals(address, key.address);
        }

        @Override
        public int hashCode() {
            return Objects.hash(foldedName, address);
        }
    }

    /** Per-request handle tracking one reserved in-flight attempt slot in {@link LoginList}. */
    private static final class AttemptReservation {
        final LoginList lockList;
        final Object key;
        final LoginInfoBean entry;

        AttemptReservation(LoginList lockList, Object key, LoginInfoBean entry) {
            this.lockList = lockList;
            this.key = key;
            this.entry = entry;
        }
    }

    /** Whether this login verified a legacy PIN that needs a deferred upgrade. */
    public boolean isPinHashUpgradeNeeded() {
        return lb != null && lb.isPinHashUpgradeNeeded();
    }
}
