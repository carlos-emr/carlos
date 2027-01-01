/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.webserv;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.login.LoginCheckLogin;
import io.github.carlos_emr.carlos.login.LoginList;
import io.github.carlos_emr.carlos.managers.SecurityManager;
import io.github.carlos_emr.carlos.security.AccountLivenessResolver;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * SOAP and web logins share one lockout, driven through the real {@link LoginCheckLogin}
 * and the application-wide {@link LoginList}: failed SOAP passwords lock the web login and failed
 * web logins lock SOAP password use, at the failing address. Mutates the shared lock list and
 * application properties, hence {@code @Isolated}.
 */
@Isolated
@Tag("unit")
@Tag("security")
class WsUtilsLockoutUnitTest extends CarlosUnitTestBase {
    private static final String USER = "SoapLockUser";
    private static final String PASSWORD = "FAKE-correct-password";
    private static final String WRONG = "FAKE-wrong-password";
    private static final String WAN_IP = "203.0.113.51";
    private static final String OTHER_WAN_IP = "203.0.113.52";
    private static final int MAX_FAILED_TIMES = 3;
    private static final String[] TOUCHED_PROPERTIES = {
            "login_lock", "login_max_failed_times", "login_max_duration", "login_local_ip",
            "mandatory_password_reset"
    };

    private final Map<String, String> previousProperties = new HashMap<>();
    private Security account;
    private SecurityManager passwords;
    private ProviderDao providers;
    private AccountLivenessResolver liveness;
    private SoapTokenService tokens;

    @BeforeEach
    void setup() {
        CarlosProperties properties = CarlosProperties.getInstance();
        for (String key : TOUCHED_PROPERTIES) {
            previousProperties.put(key, properties.getProperty(key));
        }
        properties.setProperty("login_lock", "true");
        properties.setProperty("login_max_failed_times", String.valueOf(MAX_FAILED_TIMES));
        properties.setProperty("login_max_duration", "10");
        properties.setProperty("login_local_ip", "10.255");
        properties.setProperty("mandatory_password_reset", "true");
        clearLocks();

        providers = mock(ProviderDao.class);
        registerMock(ProviderDao.class, providers);
        passwords = mock(SecurityManager.class);
        registerMock(SecurityManager.class, passwords);
        tokens = mock(SoapTokenService.class);
        registerMock(SoapTokenService.class, tokens);
        liveness = mock(AccountLivenessResolver.class);
        when(liveness.isLoginLive(51)).thenReturn(true);
        registerMock(AccountLivenessResolver.class, liveness);

        account = new Security();
        account.setId(51);
        account.setUserName(USER);
        account.setProviderNo("51");
        account.setPassword("FAKE-hash");
        account.setBExpireset(0);
        account.setBLocallockset(0);
        account.setBRemotelockset(0);
        // The entity defaults to a pending forced reset; a settled account has it cleared.
        account.setForcePasswordReset(Boolean.FALSE);
        Provider provider = new Provider();
        provider.setProviderNo("51");
        provider.setStatus("1");
        when(providers.getProvider("51")).thenReturn(provider);
        when(passwords.validatePassword(PASSWORD, account)).thenReturn(true);
        when(passwords.matchesPassword(PASSWORD, account.getPassword())).thenReturn(true);
    }

    @AfterEach
    void restore() {
        CarlosProperties properties = CarlosProperties.getInstance();
        previousProperties.forEach((key, value) -> {
            if (value == null) {
                properties.remove(key);
            } else {
                properties.setProperty(key, value);
            }
        });
        previousProperties.clear();
        WsUtils.setClockForTest(java.time.Clock.systemUTC());
        clearLocks();
    }

    private static void clearLocks() {
        WsUtils.clearSoapRefusalLocks();
        LoginList lockList = LoginList.getLoginListInstance();
        lockList.remove(WAN_IP);
        lockList.remove(OTHER_WAN_IP);
        new LoginCheckLogin().unlock(USER);
    }

    private boolean soap(String address, String credential) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr(address);
        return WsUtils.checkAuthenticationAndSetLoggedInInfo(request, "securityId:51", account, credential,
                providers, passwords, liveness, tokens);
    }

    @Test
    void shouldLockTheWebLogin_afterRepeatedSoapPasswordFailures() {
        for (int attempt = 0; attempt < MAX_FAILED_TIMES; attempt++) {
            assertThat(soap(WAN_IP, WRONG)).isFalse();
        }

        // Login2Action asks with the name as typed; the count is the account's, in any case.
        assertThat(new LoginCheckLogin().isBlock(WAN_IP, USER.toLowerCase(java.util.Locale.ROOT))).isTrue();
        assertThat(soap(WAN_IP, PASSWORD)).isFalse();
        verify(passwords, never()).validatePassword(PASSWORD, account);
        // Only the failing address is locked.
        assertThat(soap(OTHER_WAN_IP, PASSWORD)).isTrue();
    }

    @Test
    void shouldRefuseSoapPasswords_afterRepeatedWebLoginFailures() {
        LoginCheckLogin webLogin = new LoginCheckLogin();
        for (int attempt = 0; attempt < MAX_FAILED_TIMES; attempt++) {
            webLogin.updateLoginList(WAN_IP, USER.toUpperCase(java.util.Locale.ROOT));
        }

        assertThat(soap(WAN_IP, PASSWORD)).isFalse();
        verify(passwords, never()).validatePassword(any(), same(account));
    }

    @Test
    void shouldLockTheAddress_whenTheLockoutIsKeyedByAddress() {
        CarlosProperties.getInstance().setProperty("login_lock", "false");
        for (int attempt = 0; attempt < MAX_FAILED_TIMES; attempt++) {
            assertThat(soap(WAN_IP, WRONG)).isFalse();
        }

        assertThat(new LoginCheckLogin().isBlock(WAN_IP, "anyOtherUser")).isTrue();
        assertThat(soap(WAN_IP, PASSWORD)).isFalse();
        verify(passwords, times(MAX_FAILED_TIMES)).validatePassword(WRONG, account);
        verify(passwords, never()).validatePassword(PASSWORD, account);
    }

    @Test
    void shouldLeaveTheAddressOpen_whenAResetPendingAccountRetriesItsCorrectPassword() {
        // Address-keyed lockout (the default): one integration retrying the right password for an
        // account SOAP refuses must not lock web sign-ins and other integrations at its address.
        CarlosProperties.getInstance().setProperty("login_lock", "false");
        account.setForcePasswordReset(Boolean.TRUE);
        for (int attempt = 0; attempt <= MAX_FAILED_TIMES; attempt++) {
            assertThat(soap(WAN_IP, PASSWORD)).isFalse();
        }

        assertThat(new LoginCheckLogin().isBlock(WAN_IP, "anyOtherUser")).isFalse();
    }

    @Test
    void shouldLeaveTheAddressOpen_whenAResetPendingAccountGetsWrongPasswords() {
        CarlosProperties.getInstance().setProperty("login_lock", "false");
        account.setForcePasswordReset(Boolean.TRUE);
        for (int attempt = 0; attempt < MAX_FAILED_TIMES; attempt++) {
            assertThat(soap(WAN_IP, WRONG)).isFalse();
        }

        assertThat(new LoginCheckLogin().isBlock(WAN_IP, "anyOtherUser")).isFalse();
    }

    @Test
    void shouldLeaveBrowserLoginUnlocked_whenSoapIntegrationRetriesExpiredCt1Tokens() {
        // Task 14 / Review Focus #6: retrying expired/revoked ct1. bearer tokens must never lock
        // the account or client IP out of web login or subsequent password auth.
        String expiredToken = "ct1." + "Z".repeat(43);
        for (int attempt = 0; attempt < 50; attempt++) {
            assertThat(soap(WAN_IP, expiredToken)).isFalse();
        }

        assertThat(new LoginCheckLogin().isBlock(WAN_IP, USER)).isFalse();
        assertThat(soap(WAN_IP, PASSWORD)).isTrue();
    }

    @Test
    void shouldLogABusyRefusal_asBusyRatherThanLockedOut() {
        // Other attempts from the address still in flight when the wait ran out: refused without a
        // password check, and logged as busy so an operator does not look for a lockout.
        try (var lockouts = org.mockito.Mockito.mockConstruction(LoginCheckLogin.class, (lockout, context) -> {
                 when(lockout.isBlockAndReserve(any(), any())).thenReturn(true);
                 when(lockout.wasRefusedAsBusy()).thenReturn(true);
             });
             var log = io.github.carlos_emr.carlos.test.logging.LogCapture.forLogger(WsUtils.class)) {
            assertThat(soap(WAN_IP, PASSWORD)).isFalse();

            assertThat(lockouts.constructed()).hasSize(1);
            assertThat(log.messages()).anySatisfy(message -> assertThat(message)
                    .contains("reason=busy", "securityId=51").doesNotContain("locked out", USER, PASSWORD));
        }
        verify(passwords, never()).validatePassword(PASSWORD, account);
        verify(passwords, never()).matchesPassword(any(), any());
    }

    @Test
    void shouldLockOutSoapWithoutLockingWebLogin_whenResetPendingAccountRetriesValidPassword() {
        CarlosProperties.getInstance().setProperty("login_lock", "false");
        account.setForcePasswordReset(Boolean.TRUE);
        java.time.Instant t0 = java.time.Instant.parse("2026-12-27T12:00:00Z");
        WsUtils.setClockForTest(java.time.Clock.fixed(t0, java.time.ZoneOffset.UTC));

        for (int attempt = 0; attempt < MAX_FAILED_TIMES; attempt++) {
            assertThat(soap(WAN_IP, PASSWORD)).isFalse();
        }
        // Attempt N+1 must fail fast without invoking password verification, while web login stays open.
        assertThat(soap(WAN_IP, PASSWORD)).isFalse();
        verify(passwords, times(MAX_FAILED_TIMES)).validatePassword(org.mockito.ArgumentMatchers.eq(PASSWORD), any());
        assertThat(new LoginCheckLogin().isBlock(WAN_IP, "anyOtherUser")).isFalse();

        // After login_max_duration elapses, the isolated window resets.
        WsUtils.setClockForTest(java.time.Clock.fixed(t0.plus(java.time.Duration.ofMinutes(10)), java.time.ZoneOffset.UTC));
        assertThat(soap(WAN_IP, PASSWORD)).isFalse();
        verify(passwords, times(MAX_FAILED_TIMES + 1)).validatePassword(org.mockito.ArgumentMatchers.eq(PASSWORD), any());
    }

    @Test
    void shouldShareRefusalCounterAcrossAnIpv6Prefix() {
        account.setForcePasswordReset(Boolean.TRUE);
        for (int i = 0; i <= MAX_FAILED_TIMES; i++) {
            assertThat(soap("2001:db8:1:2::" + i, WRONG)).isFalse();
        }
        verify(passwords, times(MAX_FAILED_TIMES)).validatePassword(org.mockito.ArgumentMatchers.eq(WRONG), any());
    }

    @Test
    void shouldScopeIsolatedSoapRefusalLockoutPerUser_withFallbackPropertyDefaults() {
        CarlosProperties.getInstance().setProperty("login_lock", "true");
        CarlosProperties.getInstance().remove("login_max_failed_times");
        CarlosProperties.getInstance().setProperty("login_max_duration", "not-a-number");
        account.setForcePasswordReset(Boolean.TRUE);

        for (int attempt = 0; attempt < 3; attempt++) {
            assertThat(soap(WAN_IP, PASSWORD)).isFalse();
        }
        assertThat(soap(WAN_IP, PASSWORD)).isFalse();
        verify(passwords, times(3)).validatePassword(org.mockito.ArgumentMatchers.eq(PASSWORD), any());

        // Another IP is not blocked by WAN_IP's isolated SOAP refusal lockout.
        assertThat(soap(OTHER_WAN_IP, PASSWORD)).isFalse();
        verify(passwords, times(4)).validatePassword(org.mockito.ArgumentMatchers.eq(PASSWORD), any());
    }
}
