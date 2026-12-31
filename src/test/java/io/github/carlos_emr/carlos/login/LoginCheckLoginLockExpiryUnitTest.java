/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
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
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.login;

import io.github.carlos_emr.CarlosProperties;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.GregorianCalendar;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Regression coverage for username-based lockout expiry in {@link LoginCheckLogin}.
 *
 * <p>{@code Login2Action} returns as soon as {@link LoginCheckLogin#isBlock(String, String)}
 * reports a block, so {@code updateLockList} never runs for a blocked username. The block
 * check itself therefore has to expire the entry, otherwise a lockout outlives
 * {@code login_max_duration} and only an administrator can clear it.
 *
 * <p>These tests drive the production API and mutate the application-scoped
 * {@link CarlosProperties} and {@link LoginList} singletons, restoring both afterwards.
 * {@code @Isolated} keeps them off the same process as other tests under parallel Surefire,
 * matching how {@code StartupUnitTest} guards its own {@code CarlosProperties} mutation.
 */
@Isolated
@Tag("unit")
@Tag("login")
@Tag("security")
@DisplayName("LoginCheckLogin username lockout expiry")
class LoginCheckLoginLockExpiryUnitTest {

    private static final String WAN_IP = "203.0.113.5";
    /** A second WAN client, used to prove a username lockout is scoped to the failing address. */
    private static final String OTHER_WAN_IP = "203.0.113.6";
    /** Matches the login_local_ip prefix configured below, so it is LAN-exempt. */
    private static final String LAN_IP = "10.255.0.7";
    private static final String USER_NAME = "lockexpiryuser";
    /** A second tracked username, used to prove the sweep is not limited to the checked key. */
    private static final String OTHER_USER_NAME = "lockexpiryotheruser";

    private static final int MAX_FAILED_TIMES = 3;
    private static final int MAX_DURATION_MINUTES = 10;

    private static final String[] TOUCHED_PROPERTIES = {
            "login_lock", "login_max_failed_times", "login_max_duration", "login_local_ip"
    };

    private final Map<String, String> previousProperties = new HashMap<>();

    @BeforeEach
    void enableUsernameLocking() {
        CarlosProperties properties = CarlosProperties.getInstance();
        for (String key : TOUCHED_PROPERTIES) {
            previousProperties.put(key, properties.getProperty(key));
        }
        properties.setProperty("login_lock", "true");
        properties.setProperty("login_max_failed_times", String.valueOf(MAX_FAILED_TIMES));
        properties.setProperty("login_max_duration", String.valueOf(MAX_DURATION_MINUTES));
        // Keeps WAN_IP off the LAN allowlist so brute force protection stays active.
        properties.setProperty("login_local_ip", "10.255");

        clearTrackedEntries();
    }

    @AfterEach
    void restoreProperties() {
        CarlosProperties properties = CarlosProperties.getInstance();
        previousProperties.forEach((key, value) -> {
            if (value == null) {
                properties.remove(key);
            } else {
                properties.setProperty(key, value);
            }
        });
        previousProperties.clear();

        clearTrackedEntries();
    }

    private static void clearTrackedEntries() {
        LoginList lockList = LoginList.getLoginListInstance();
        lockList.remove(USER_NAME);
        lockList.remove(OTHER_USER_NAME);
        // The IP-keyed fallback mode tracks under the address instead of the username.
        lockList.remove(WAN_IP);
        lockList.remove(OTHER_WAN_IP);
        lockList.remove(LAN_IP);
        // Username-mode entries are keyed by account and address; unlock clears every address.
        LoginCheckLogin loginCheck = new LoginCheckLogin();
        loginCheck.unlock(USER_NAME);
        loginCheck.unlock(OTHER_USER_NAME);
        loginCheck.unlock("LockExpiryUser");
        loginCheck.unlock("LOCKEXPIRYUSER");
    }

    /**
     * Drives the production failure path until the entry is blocked. Whether that entry is keyed
     * by username or by IP is decided by the {@code login_lock} value the caller has set, so this
     * serves both modes.
     */
    private LoginCheckLogin recordFailuresUntilBlocked() {
        LoginCheckLogin loginCheck = new LoginCheckLogin();
        // The block check is also what initializes the shared LoginList, as in Login2Action.
        assertThat(loginCheck.isBlock(WAN_IP, USER_NAME)).isFalse();

        for (int attempt = 0; attempt < MAX_FAILED_TIMES; attempt++) {
            loginCheck.updateLoginList(WAN_IP, USER_NAME);
        }
        return loginCheck;
    }

    private static LoginInfoBean trackedEntry() {
        return trackedEntry(USER_NAME);
    }

    /** The username-mode entry for {@code userName} at {@link #WAN_IP}. */
    private static LoginInfoBean trackedEntry(String userName) {
        return accountEntry(userName, WAN_IP);
    }

    private static LoginInfoBean accountEntry(String userName, String address) {
        return (LoginInfoBean) LoginList.getLoginListInstance()
                .get(new LoginCheckLogin.AccountAddressKey(userName, address));
    }

    /** The IP-mode entry, keyed by the client address alone. */
    private static LoginInfoBean addressEntry(String address) {
        return (LoginInfoBean) LoginList.getLoginListInstance().get(address);
    }

    /** The names the Unlock Account screen would list. */
    private static List<String> listedLocks() {
        List<String> names = new ArrayList<>();
        for (Object listed : new LoginCheckLogin().findLockList()) {
            names.add((String) listed);
        }
        return names;
    }

    /** Backdates the tracking window so it looks older than {@code login_max_duration}. */
    private static void expireTrackingWindow() {
        expireTrackingWindow(USER_NAME);
    }

    private static void expireTrackingWindow(String userName) {
        expire(trackedEntry(userName));
    }

    private static void expire(LoginInfoBean entry) {
        GregorianCalendar past = new GregorianCalendar();
        past.add(Calendar.MINUTE, -(MAX_DURATION_MINUTES + 1));
        entry.setStarttime(past);
    }

    @Test
    @DisplayName("should block the username while the tracking window is still open")
    void shouldBlockUserName_whenWindowStillOpen() {
        LoginCheckLogin loginCheck = recordFailuresUntilBlocked();

        assertThat(trackedEntry()).isNotNull();
        assertThat(loginCheck.isBlock(WAN_IP, USER_NAME)).isTrue();
    }

    @Test
    @DisplayName("should release the username lockout once the tracking window has elapsed")
    void shouldReleaseUserNameLockout_whenWindowElapsed() {
        LoginCheckLogin loginCheck = recordFailuresUntilBlocked();
        assertThat(loginCheck.isBlock(WAN_IP, USER_NAME)).isTrue();

        expireTrackingWindow();

        assertThat(loginCheck.isBlock(WAN_IP, USER_NAME)).isFalse();
        assertThat(trackedEntry()).isNull();
    }

    @Test
    @DisplayName("should require the full attempt allowance again after a lockout expires")
    void shouldRequireFullAllowanceAgain_whenLockoutExpired() {
        LoginCheckLogin loginCheck = recordFailuresUntilBlocked();
        expireTrackingWindow();
        assertThat(loginCheck.isBlock(WAN_IP, USER_NAME)).isFalse();

        for (int attempt = 0; attempt < MAX_FAILED_TIMES - 1; attempt++) {
            loginCheck.updateLoginList(WAN_IP, USER_NAME);
            assertThat(loginCheck.isBlock(WAN_IP, USER_NAME)).isFalse();
        }

        loginCheck.updateLoginList(WAN_IP, USER_NAME);

        assertThat(trackedEntry().getTimes()).isEqualTo(MAX_FAILED_TIMES);
        assertThat(loginCheck.isBlock(WAN_IP, USER_NAME)).isTrue();
    }

    @Test
    @DisplayName("should evict every expired entry, not only the username being checked")
    void shouldEvictEveryExpiredEntry_whenAnyUserNameChecked() {
        LoginCheckLogin loginCheck = recordFailuresUntilBlocked();
        loginCheck.updateLoginList(WAN_IP, OTHER_USER_NAME);
        expireTrackingWindow(USER_NAME);
        expireTrackingWindow(OTHER_USER_NAME);

        // Checking one username has to clear the other too: nothing else sweeps this list, so
        // entries for usernames that are never retried would otherwise leak for the life of
        // the process.
        assertThat(loginCheck.isBlock(WAN_IP, USER_NAME)).isFalse();

        assertThat(trackedEntry(USER_NAME)).isNull();
        assertThat(trackedEntry(OTHER_USER_NAME)).isNull();
    }

    @Test
    @DisplayName("should record a username failure when no block check ran first")
    void shouldRecordUserNameFailure_whenNoPrecedingBlockCheck() {
        // The forced-password-reset submit path in Login2Action records a failed attempt on a
        // fresh LoginCheckLogin that never called isBlock, so the lock list is still unresolved.
        LoginCheckLogin loginCheck = new LoginCheckLogin();

        loginCheck.updateLoginList(WAN_IP, USER_NAME);

        assertThat(trackedEntry(USER_NAME)).isNotNull();
        assertThat(trackedEntry(USER_NAME).getTimes()).isOne();
    }

    @Test
    @DisplayName("should block the IP while its tracking window is still open")
    void shouldBlockIp_whenWindowStillOpen() {
        CarlosProperties.getInstance().setProperty("login_lock", "false");
        LoginCheckLogin loginCheck = recordFailuresUntilBlocked();

        assertThat(addressEntry(WAN_IP)).isNotNull();
        assertThat(loginCheck.isBlock(WAN_IP, USER_NAME)).isTrue();
    }

    @Test
    @DisplayName("should release the IP block once its tracking window has elapsed")
    void shouldReleaseIpBlock_whenWindowElapsed() {
        CarlosProperties.getInstance().setProperty("login_lock", "false");
        LoginCheckLogin loginCheck = recordFailuresUntilBlocked();
        assertThat(loginCheck.isBlock(WAN_IP, USER_NAME)).isTrue();

        expire(addressEntry(WAN_IP));

        assertThat(loginCheck.isBlock(WAN_IP, USER_NAME)).isFalse();
        assertThat(addressEntry(WAN_IP)).isNull();
    }

    @Test
    @DisplayName("should record an IP failure when no block check ran first")
    void shouldRecordIpFailure_whenNoPrecedingBlockCheck() {
        // Same path with username locking off, where tracking falls back to the IP address.
        CarlosProperties.getInstance().setProperty("login_lock", "false");
        LoginCheckLogin loginCheck = new LoginCheckLogin();

        loginCheck.updateLoginList(WAN_IP, USER_NAME);

        assertThat(LoginList.getLoginListInstance().get(WAN_IP)).isNotNull();
    }

    @Test
    @DisplayName("should exempt a LAN client from username tracking when no block check ran first")
    void shouldExemptLanClient_whenNoPrecedingBlockCheck() {
        // bWAN defaults to WAN on a fresh instance, so the update path has to resolve the LAN
        // exemption from the address itself rather than relying on a preceding isBlock.
        LoginCheckLogin loginCheck = new LoginCheckLogin();

        loginCheck.updateLoginList(LAN_IP, USER_NAME);

        assertThat(accountEntry(USER_NAME, LAN_IP)).isNull();
        assertThat(trackedEntry(USER_NAME)).isNull();
    }

    @Test
    @DisplayName("should exempt a LAN client from IP tracking when no block check ran first")
    void shouldExemptLanClientFromIpTracking_whenNoPrecedingBlockCheck() {
        CarlosProperties.getInstance().setProperty("login_lock", "false");
        LoginCheckLogin loginCheck = new LoginCheckLogin();

        loginCheck.updateLoginList(LAN_IP, USER_NAME);

        assertThat(LoginList.getLoginListInstance().get(LAN_IP)).isNull();
    }

    @Test
    @DisplayName("should leave the account open to another address when one address locked it")
    void shouldLeaveAccountOpen_fromAnotherAddress() {
        LoginCheckLogin loginCheck = recordFailuresUntilBlocked();
        assertThat(loginCheck.isBlock(WAN_IP, USER_NAME)).isTrue();

        // A remote caller who knows a clinician's username must not be able to lock that
        // clinician out of every other address: only the failing address is refused.
        LoginCheckLogin otherAddress = new LoginCheckLogin();
        assertThat(otherAddress.isBlock(OTHER_WAN_IP, USER_NAME)).isFalse();
        for (int attempt = 0; attempt < MAX_FAILED_TIMES - 1; attempt++) {
            otherAddress.updateLoginList(OTHER_WAN_IP, USER_NAME);
        }
        assertThat(otherAddress.isBlock(OTHER_WAN_IP, USER_NAME)).isFalse();
        assertThat(new LoginCheckLogin().isBlock(WAN_IP, USER_NAME)).isTrue();

        otherAddress.updateLoginList(OTHER_WAN_IP, USER_NAME);
        assertThat(otherAddress.isBlock(OTHER_WAN_IP, USER_NAME)).isTrue();
    }

    @Test
    @DisplayName("should count every letter-case spelling of a username as one account")
    void shouldCountCaseVariantsTogether_whenUserNameCaseDiffers() {
        // The security table's collation matches user names case-insensitively, so each
        // spelling reaches the same password; separate counters would multiply the allowance.
        LoginCheckLogin loginCheck = new LoginCheckLogin();
        assertThat(loginCheck.isBlock(WAN_IP, USER_NAME)).isFalse();
        loginCheck.updateLoginList(WAN_IP, "LockExpiryUser");
        loginCheck.updateLoginList(WAN_IP, "LOCKEXPIRYUSER");
        loginCheck.updateLoginList(WAN_IP, USER_NAME);

        assertThat(loginCheck.isBlock(WAN_IP, "lockExpiryUser")).isTrue();
    }

    @Test
    @DisplayName("should list and unlock address entries beside account entries after login_lock changes")
    void shouldKeepAddressEntriesApart_whenBothLockModesHaveEntries() {
        recordFailuresUntilBlocked();
        CarlosProperties.getInstance().setProperty("login_lock", "false");
        LoginCheckLogin loginCheck = new LoginCheckLogin();
        loginCheck.updateLoginList(OTHER_WAN_IP, USER_NAME);

        // Address entries are listed as they are; account entries follow, once per name.
        assertThat(listedLocks()).containsSubsequence(OTHER_WAN_IP, USER_NAME);
        assertThat(loginCheck.unlock(USER_NAME)).isTrue();
        assertThat(listedLocks()).contains(OTHER_WAN_IP).doesNotContain(USER_NAME);
        assertThat(loginCheck.unlock(OTHER_WAN_IP)).isTrue();
        assertThat(listedLocks()).doesNotContain(OTHER_WAN_IP);
    }

    @Test
    @DisplayName("should list a username once and unlock it from every address")
    void shouldListOnceAndUnlockEveryAddress_whenLockedFromTwoAddresses() {
        recordFailuresUntilBlocked();
        LoginCheckLogin otherAddress = new LoginCheckLogin();
        for (int attempt = 0; attempt < MAX_FAILED_TIMES; attempt++) {
            otherAddress.updateLoginList(OTHER_WAN_IP, USER_NAME);
        }
        otherAddress.updateLoginList(OTHER_WAN_IP, OTHER_USER_NAME);
        assertThat(otherAddress.isBlock(OTHER_WAN_IP, USER_NAME)).isTrue();

        // The Unlock Account screen lists and posts back plain usernames.
        assertThat(listedLocks()).containsOnlyOnce(USER_NAME).containsOnlyOnce(OTHER_USER_NAME);
        assertThat(new LoginCheckLogin().unlock(USER_NAME)).isTrue();
        assertThat(listedLocks()).contains(OTHER_USER_NAME);

        assertThat(new LoginCheckLogin().isBlock(WAN_IP, USER_NAME)).isFalse();
        assertThat(new LoginCheckLogin().isBlock(OTHER_WAN_IP, USER_NAME)).isFalse();
        assertThat(listedLocks()).doesNotContain(USER_NAME);
        assertThat(new LoginCheckLogin().unlock(USER_NAME)).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {",10.255", "192.168,,10.255", " ,10.255", "10.255, "})
    @DisplayName("should keep WAN addresses under lockout when the local prefix list has a blank entry")
    void shouldKeepTrackingWanAddresses_whenLocalPrefixListHasBlankEntry(String localPrefixes) {
        // An empty prefix matched every address with startsWith(""), so one stray comma
        // exempted the whole internet from lockout and from the remote PIN.
        CarlosProperties.getInstance().setProperty("login_local_ip", localPrefixes);

        assertThat(LoginCheckLogin.ipFound(WAN_IP)).isFalse();
        assertThat(LoginCheckLogin.ipFound(LAN_IP)).isTrue();
        recordFailuresUntilBlocked();
        assertThat(new LoginCheckLogin().isBlock(WAN_IP, USER_NAME)).isTrue();
    }

    @Test
    @DisplayName("should match a local prefix written with spaces around it")
    void shouldMatchLocalPrefix_whenEntryHasSurroundingSpaces() {
        CarlosProperties.getInstance().setProperty("login_local_ip", "192.168 , 10.255 ");

        assertThat(LoginCheckLogin.ipFound(LAN_IP)).isTrue();
        assertThat(LoginCheckLogin.ipFound("192.168.4.4")).isTrue();
        assertThat(LoginCheckLogin.ipFound(WAN_IP)).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "   ", " , "})
    @DisplayName("should treat every address as WAN when no local prefix is configured")
    void shouldTreatEveryAddressAsWan_whenLocalPrefixListIsBlank(String localPrefixes) {
        // carlos.properties ships "login_local_ip =": an empty or blank list means no local range.
        CarlosProperties.getInstance().setProperty("login_local_ip", localPrefixes);

        assertThat(LoginCheckLogin.ipFound(LAN_IP)).isFalse();
        assertThat(LoginCheckLogin.ipFound(WAN_IP)).isFalse();
        LoginCheckLogin loginCheck = new LoginCheckLogin();
        for (int attempt = 0; attempt < MAX_FAILED_TIMES; attempt++) {
            loginCheck.updateLoginList(LAN_IP, USER_NAME);
        }
        assertThat(loginCheck.isBlock(LAN_IP, USER_NAME)).isTrue();
    }

    @Test
    @DisplayName("should treat every address as WAN when login_local_ip is unset")
    void shouldTreatEveryAddressAsWan_whenLocalPrefixListIsUnset() {
        CarlosProperties.getInstance().remove("login_local_ip");

        assertThat(LoginCheckLogin.ipFound(LAN_IP)).isFalse();
        assertThat(LoginCheckLogin.ipFound(WAN_IP)).isFalse();
    }

    @Test
    @DisplayName("should key the username lockout by folded name and address")
    void shouldMatchLockKeys_byFoldedNameAndAddress() {
        LoginCheckLogin.AccountAddressKey key = new LoginCheckLogin.AccountAddressKey("LockExpiryUser", WAN_IP);

        assertThat(key).isEqualTo(new LoginCheckLogin.AccountAddressKey(USER_NAME, WAN_IP))
                .hasSameHashCodeAs(new LoginCheckLogin.AccountAddressKey(USER_NAME, WAN_IP))
                .isNotEqualTo(new LoginCheckLogin.AccountAddressKey(USER_NAME, OTHER_WAN_IP))
                .isNotEqualTo(new LoginCheckLogin.AccountAddressKey(OTHER_USER_NAME, WAN_IP))
                .isNotEqualTo(USER_NAME);
        assertThat(key.displayName).isEqualTo("LockExpiryUser");
        assertThat(new LoginCheckLogin.AccountAddressKey(null, WAN_IP).foldedName).isEmpty();
        assertThat(LoginCheckLogin.foldUserName("LockExpiryUser")).isEqualTo(USER_NAME);
    }

    @Test
    @DisplayName("should enforce boundary-safe CIDR, exact IP, and legacy octet prefix rules in ipFound")
    void shouldMatchOnlyBoundarySafeAddresses_inIpFound() {
        CarlosProperties.getInstance().setProperty("login_local_ip",
                "172.16, 192.168.1., 10.0.0.0/12, 127.0.0.1, ::1, fe80::/10, bad/8, 10.0.0.0/abc, 10.0.0.0/-1, 10.0.0.0/33, 192.168.1.1., 999.1, -1.2, abc");

        // Null and malformed candidate inputs never match.
        assertThat(LoginCheckLogin.ipFound(null)).isFalse();
        assertThat(LoginCheckLogin.ipFound("not-an-ip")).isFalse();
        assertThat(LoginCheckLogin.ipFound(":::bad")).isFalse();
        assertThat(LoginCheckLogin.ipFound("10.255")).isFalse();
        assertThat(LoginCheckLogin.ipFound("-1.0.0.1")).isFalse();
        assertThat(LoginCheckLogin.ipFound("256.0.0.1")).isFalse();

        // Legacy 1-3 octet prefixes match exact octet boundaries and reject prefix collisions like 172.160.x.x.
        assertThat(LoginCheckLogin.ipFound("172.16.0.1")).isTrue();
        assertThat(LoginCheckLogin.ipFound("172.160.0.1")).isFalse();
        assertThat(LoginCheckLogin.ipFound("192.168.1.42")).isTrue();
        assertThat(LoginCheckLogin.ipFound("192.168.10.42")).isFalse();

        // CIDR IPv4 (including partial-byte /12 mask) and exact IPv4.
        assertThat(LoginCheckLogin.ipFound("10.15.255.254")).isTrue();
        assertThat(LoginCheckLogin.ipFound("10.16.0.1")).isFalse();
        assertThat(LoginCheckLogin.ipFound("127.0.0.1")).isTrue();
        assertThat(LoginCheckLogin.ipFound("127.0.0.2")).isFalse();

        // Exact IPv6 and CIDR IPv6 (with family mismatch guard).
        assertThat(LoginCheckLogin.ipFound("::1")).isTrue();
        assertThat(LoginCheckLogin.ipFound("fe80::1")).isTrue();
        assertThat(LoginCheckLogin.ipFound("fec0::1")).isFalse();
        assertThat(LoginCheckLogin.ipFound("2001:db8::1")).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {"fd12:3456:789a:1:", "FD12:3456:789A:0001:"})
    @DisplayName("should match legacy IPv6 prefixes by whole groups across equivalent spellings")
    void shouldMatchWholeIpv6Groups_whenLocalPrefixEndsInOneColon(String prefix) {
        CarlosProperties.getInstance().setProperty("login_local_ip", "10.255, " + prefix + " ");

        assertThat(LoginCheckLogin.ipFound("fd12:3456:789a:1::42")).isTrue();
        assertThat(LoginCheckLogin.ipFound("FD12:3456:789A:0001:0:0:0:42")).isTrue();
        assertThat(LoginCheckLogin.ipFound("fd12:3456:789a:10::42")).isFalse();
        assertThat(LoginCheckLogin.ipFound("fd12:3456:789b:1::42")).isFalse();
        assertThat(LoginCheckLogin.ipFound(LAN_IP)).isTrue();
    }

    @Test
    @DisplayName("should accept one through seven IPv6 prefix groups and keep the last group significant")
    void shouldMatchIpv6PrefixLengthBoundaries() {
        CarlosProperties.getInstance().setProperty("login_local_ip", "fd12:, 2001:db8:0:0:0:0:1:");

        assertThat(LoginCheckLogin.ipFound("fd12:ffff::1")).isTrue();
        assertThat(LoginCheckLogin.ipFound("fd13::1")).isFalse();
        assertThat(LoginCheckLogin.ipFound("2001:db8::1:ffff")).isTrue();
        assertThat(LoginCheckLogin.ipFound("2001:db8::2:ffff")).isFalse();

        CarlosProperties.getInstance().setProperty("login_local_ip", "0:0:0:0:0:ffff:");
        assertThat(LoginCheckLogin.ipFound("::1")).isFalse();
        assertThat(LoginCheckLogin.ipFound("192.0.2.1")).isFalse();
    }

    @Test
    @DisplayName("should treat an IPv6 address ending in a double colon as exact unless CIDR is specified")
    void shouldDistinguishCompressedIpv6AddressesFromNetworks() {
        CarlosProperties.getInstance().setProperty("login_local_ip", "2001:db8::, ::");

        assertThat(LoginCheckLogin.ipFound("2001:0db8:0:0:0:0:0:0")).isTrue();
        assertThat(LoginCheckLogin.ipFound("2001:db8::1")).isFalse();
        assertThat(LoginCheckLogin.ipFound("::1")).isFalse();

        CarlosProperties.getInstance().setProperty("login_local_ip", "2001:db8::/32");
        assertThat(LoginCheckLogin.ipFound("2001:db8::1")).isTrue();
        assertThat(LoginCheckLogin.ipFound("2001:db9::1")).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {":", "2001:db8", "2001::db8:", "2001:db8:::", "2001:00db8:",
            "2001:db8:xyz:", "2001:db8:0:0:0:0:0:1:", "2001:db8:/32"})
    @DisplayName("should ignore malformed or ambiguous IPv6 prefix entries")
    void shouldIgnoreInvalidIpv6Prefixes(String entry) {
        CarlosProperties.getInstance().setProperty("login_local_ip", entry);

        assertThat(LoginCheckLogin.ipFound("2001:db8::1")).isFalse();
        assertThat(LoginCheckLogin.ipFound("2001:0:db8::1")).isFalse();
        assertThat(LoginCheckLogin.ipFound(WAN_IP)).isFalse();
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldReportTheCommittedLockToOneId_whenAnIpv6ReservationReachesTheLimit(boolean perAccount) {
        CarlosProperties.getInstance().setProperty("login_lock", Boolean.toString(perAccount));
        String address = "2001:db8:123:4::11";
        var check = new LoginCheckLogin();
        try {
            for (int i = 0; i < MAX_FAILED_TIMES; i++) {
                assertThat(check.isBlockAndReserve(address, USER_NAME)).isFalse();
                assertThat(check.isLockedOut(address, USER_NAME)).isFalse();
                check.updateLoginList(address, USER_NAME);
            }
            assertThat(check.isLockedOut(address, USER_NAME)).isTrue();
            assertThat(check.isLockedOut("2001:db8:123:4::22", USER_NAME)).isTrue();
            assertThat(check.isLockedOut("2001:db8:123:5::11", USER_NAME)).isFalse();
            assertThat(check.isLockedOut(address, "other-user")).isEqualTo(!perAccount);
        } finally {
            check.releaseReservedAttempt();
            check.unlock(perAccount ? USER_NAME : address);
        }
    }

    @Test
    @DisplayName("should normalize IPv6 addresses to /64 across lockout tracking and unlock")
    void shouldCollapseIpv6AddressesToSlash64_acrossLockoutAndUnlock() {
        assertThat(LoginCheckLogin.normalizeLockoutIp(null)).isNull();
        assertThat(LoginCheckLogin.normalizeLockoutIp(WAN_IP)).isEqualTo(WAN_IP);
        assertThat(LoginCheckLogin.normalizeLockoutIp(":::bad")).isEqualTo(":::bad");
        assertThat(LoginCheckLogin.normalizeLockoutIp("::ffff:198.51.100.42")).isEqualTo("::ffff:198.51.100.42");
        assertThat(LoginCheckLogin.normalizeLockoutIp("2001:db8:1:2:aaaa::1")).isEqualTo("2001:db8:1:2::/64");
        assertThat(LoginCheckLogin.normalizeLockoutIp("2001:db8:1:2:bbbb::9")).isEqualTo("2001:db8:1:2::/64");

        CarlosProperties.getInstance().setProperty("login_lock", "false");
        LoginCheckLogin check1 = new LoginCheckLogin();
        check1.updateLoginList("2001:db8:1:2:aaaa::1", USER_NAME);
        LoginCheckLogin check2 = new LoginCheckLogin();
        check2.updateLoginList("2001:db8:1:2:bbbb::2", USER_NAME);
        LoginCheckLogin check3 = new LoginCheckLogin();
        check3.updateLoginList("2001:db8:1:2:cccc::3", USER_NAME);

        // Rotating the host suffix within the same /64 shares the lockout bucket.
        assertThat(new LoginCheckLogin().isBlock("2001:db8:1:2:dddd::4", USER_NAME)).isTrue();
        assertThat(new LoginCheckLogin().unlock("2001:db8:1:2:eeee::5")).isTrue();
        assertThat(new LoginCheckLogin().unlock("2001:db8:1:2:eeee::5")).isFalse();
        assertThat(new LoginCheckLogin().isBlock("2001:db8:1:2:dddd::4", USER_NAME)).isFalse();
        assertThat(new LoginCheckLogin().isPinHashUpgradeNeeded()).isFalse();
    }

    @Test
    void shouldCapDistinctNamesAtOneAddressWithoutBlockingAnotherAddress() {
        LoginList list = LoginList.getLoginListInstance();
        Map<?, ?> previous = new HashMap<>(list);
        try {
            list.clear();
            for (int i = 0; i < LoginList.MAX_NAMES_PER_ADDRESS; i++) {
                new LoginCheckLogin().updateLoginList(WAN_IP, "user" + i);
            }
            new LoginCheckLogin().updateLoginList(WAN_IP, USER_NAME);
            assertThat(list.size()).isEqualTo(LoginList.MAX_NAMES_PER_ADDRESS);
            var attempt = new LoginCheckLogin();
            assertThat(attempt.isBlockAndReserve(WAN_IP, USER_NAME)).isTrue();
            assertThat(attempt.wasRefusedAsBusy()).isTrue();
            assertThat(attempt.isBlockAndReserve(OTHER_WAN_IP, USER_NAME)).isFalse();
            attempt.releaseReservedAttempt();
        } finally {
            list.clear();
            list.putAll(previous);
        }
    }

    @Test
    @DisplayName("should evict oldest non-pending entry at capacity without evicting in-flight reservations")
    void shouldEvictOldestNonPendingEntry_whenLockListAtCapacity() {
        int previousMax = LoginCheckLogin.maxLockListEntries;
        CarlosProperties.getInstance().setProperty("login_lock", "false");
        LoginList lockList = LoginList.getLoginListInstance();
        // Other tests in the same JVM may have left unrelated addresses in the singleton.
        Map<?, ?> previousEntries = new HashMap<>(lockList);
        try {
            lockList.clear();
            LoginCheckLogin.maxLockListEntries = 2;

            // Put two non-pending entries with identical timestamps so both comparison outcomes execute.
            java.util.GregorianCalendar sameTime = new java.util.GregorianCalendar();
            LoginInfoBean b1 = new LoginInfoBean(sameTime, MAX_FAILED_TIMES, 10);
            LoginInfoBean b2 = new LoginInfoBean(sameTime, MAX_FAILED_TIMES, 10);
            lockList.put("198.51.100.1", b1);
            lockList.put("198.51.100.2", b2);

            new LoginCheckLogin().updateLoginList("198.51.100.3", USER_NAME);
            assertThat(lockList.size()).isEqualTo(2);
            assertThat(lockList.containsKey("198.51.100.3")).isTrue();

            lockList.clear();
            lockList.put("198.51.100.1", new LoginInfoBean(sameTime, 1, 10));
            lockList.put("198.51.100.2", b2);
            new LoginCheckLogin().updateLoginList("198.51.100.3", USER_NAME);
            assertThat(lockList.containsKey("198.51.100.1")).isTrue();
            assertThat(lockList.containsKey("198.51.100.2")).isFalse();

            // If every entry is locked, make room by replacing the oldest completed lock.
            lockList.clear();
            lockList.put("198.51.100.1", new LoginInfoBean(sameTime, 1, 10));
            lockList.put("198.51.100.2", new LoginInfoBean(sameTime, 1, 10));
            new LoginCheckLogin().updateLoginList("198.51.100.3", USER_NAME);
            assertThat(lockList.containsKey("198.51.100.1")).isFalse();
            assertThat(lockList.containsKey("198.51.100.2")).isTrue();
            assertThat(lockList.size()).isEqualTo(2);

            // Clear and verify in-flight pending entries are never evicted.
            lockList.clear();
            LoginCheckLogin reserved1 = new LoginCheckLogin();
            LoginCheckLogin reserved2 = new LoginCheckLogin();
            assertThat(reserved1.isBlockAndReserve("198.51.100.10", USER_NAME)).isFalse();
            assertThat(reserved2.isBlockAndReserve("198.51.100.11", USER_NAME)).isFalse();
            try {
                // Both entries have pending > 0, so adding a third must not evict either active reservation.
                new LoginCheckLogin().updateLoginList("198.51.100.12", USER_NAME);
                assertThat(lockList.containsKey("198.51.100.10")).isTrue();
                assertThat(lockList.containsKey("198.51.100.11")).isTrue();
                assertThat(lockList.containsKey("198.51.100.12")).isFalse();
            } finally {
                reserved1.releaseReservedAttempt();
                reserved2.releaseReservedAttempt();
            }
        } finally {
            LoginCheckLogin.maxLockListEntries = previousMax;
            lockList.clear();
            lockList.putAll(previousEntries);
        }
    }
}
