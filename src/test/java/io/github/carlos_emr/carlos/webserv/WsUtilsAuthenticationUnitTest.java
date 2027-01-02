/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.webserv;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.SecurityDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.login.LoginCheckLogin;
import io.github.carlos_emr.carlos.managers.SecurityManager;
import io.github.carlos_emr.carlos.security.AccountLivenessResolver;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.password.PasswordHashHelper;
import java.util.Date;
import java.util.function.Consumer;
import java.util.stream.Stream;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedConstruction;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.util.ReflectionTestUtils;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * SOAP password and token authentication must apply the same account policy as the web login:
 * it refuses inactive, expired, reset-pending and second-factor accounts, and shares the web
 * login's lockout. Every refusal of a password spends one BCrypt check, so the answer time does not
 * reveal which accounts exist or what state they are in. There are two exceptions. An active
 * lockout refuses before any check, the same way for every name, existing or not. A live token is
 * recognized without BCrypt whether it is accepted or refused by a rule checked after the
 * credential, which tells the caller only that the random token it already holds is live.
 */
@Tag("unit")
@Tag("security")
class WsUtilsAuthenticationUnitTest extends CarlosUnitTestBase {
    private static final String TOKEN = "ct1." + "A".repeat(43);
    private static final String PASSWORD = "FAKE-password";
    private static final String USER = "soapuser";
    private static final String WAN_IP = "203.0.113.41";
    private static final String LAN_IP = "10.255.0.41";
    private static final String DECOY_HASH =
            "{bcrypt}$2b$10$YzOXP.2axkRiYS07sVHWkuyvQjcuwR.bGeZd5WHQVJ23py57UES8C";

    private Security account;
    private Provider provider;
    private SoapTokenService tokens;
    private SecurityManager passwords;
    private ProviderDao providers;
    private AccountLivenessResolver liveness;
    private CarlosProperties properties;
    private MockedStatic<CarlosProperties> settings;
    private MockedConstruction<LoginCheckLogin> lockouts;
    private boolean locked;
    private MockHttpServletRequest request;

    @BeforeEach
    void setup() {
        providers = mock(ProviderDao.class);
        registerMock(ProviderDao.class, providers);
        tokens = mock(SoapTokenService.class);
        passwords = mock(SecurityManager.class);
        liveness = mock(AccountLivenessResolver.class);
        when(liveness.isLoginLive(41)).thenReturn(true);
        registerMock(SoapTokenService.class, tokens);
        registerMock(SecurityManager.class, passwords);
        registerMock(AccountLivenessResolver.class, liveness);

        properties = mock(CarlosProperties.class);
        when(properties.getProperty("mfa.enabled")).thenReturn("true");
        when(properties.getProperty("mfa.legacy.pin.enable", "true")).thenReturn("true");
        when(properties.getProperty("mfa.legacy.pin.enable", "false")).thenReturn("true");
        when(properties.getProperty("login_local_ip")).thenReturn("10.255");
        settings = mockStatic(CarlosProperties.class);
        settings.when(CarlosProperties::getInstance).thenReturn(properties);
        lockouts = mockConstruction(LoginCheckLogin.class, (lockout, context) -> {
            when(lockout.isBlock(anyString(), anyString())).thenAnswer(invocation -> locked);
            when(lockout.isBlockAndReserve(anyString(), anyString())).thenAnswer(invocation -> locked);
        });

        account = new Security();
        account.setId(41);
        account.setUserName(USER);
        account.setProviderNo("41");
        account.setPassword("FAKE-hash");
        account.setBExpireset(0);
        account.setBLocallockset(0);
        account.setBRemotelockset(0);
        // The entity defaults to a pending forced reset; a settled account has it cleared.
        account.setForcePasswordReset(Boolean.FALSE);
        provider = new Provider();
        provider.setProviderNo("41");
        provider.setStatus("1");
        when(providers.getProvider("41")).thenReturn(provider);
        request = new MockHttpServletRequest();
        request.setRemoteAddr(WAN_IP);
    }

    @AfterEach
    void restore() {
        WsUtils.clearSoapRefusalLocks();
        lockouts.close();
        settings.close();
    }

    private boolean authenticate(String credential) {
        return WsUtils.checkAuthenticationAndSetLoggedInInfo(request, USER, account, credential,
                providers, passwords, liveness, tokens);
    }

    private LoginCheckLogin lockout() {
        assertThat(lockouts.constructed()).hasSize(1);
        return lockouts.constructed().get(0);
    }

    private void verifyOnlyTheDecoyWasChecked(String credential) {
        verify(passwords).validatePassword(eq(credential),
                argThat(candidate -> candidate != null && DECOY_HASH.equals(candidate.getPassword())));
        verify(passwords, never()).validatePassword(any(), same(account));
    }

    @Test
    void shouldEstablishTheSoapPrincipal_withAPersistedTokenWithoutIssuingAnother() {
        when(tokens.validate(account, TOKEN)).thenReturn(true);
        assertThat(authenticate(TOKEN)).isTrue();
        assertThat(LoggedInInfo.getLoggedInInfoFromRequest(request).getLoggedInSecurity()).isSameAs(account);
        assertThat(LoggedInInfo.getLoggedInInfoFromRequest(request).getLoggedInProvider()).isSameAs(provider);
        verifyNoInteractions(passwords);
        verify(tokens, never()).issue(any());
    }

    @Test
    void shouldAcceptALiveToken_whenThePasswordLockoutIsActive() {
        // A token proves an earlier successful sign-in, like a web session: the lockout guards
        // password guessing and does not end sessions that already exist.
        locked = true;
        when(tokens.validate(account, TOKEN)).thenReturn(true);
        assertThat(authenticate(TOKEN)).isTrue();
        assertThat(lockouts.constructed()).isEmpty();
    }

    @Test
    void shouldRetainPasswordAuthentication_withoutRequiringTokenStorage() {
        when(passwords.validatePassword(PASSWORD, account)).thenReturn(true);
        assertThat(authenticate(PASSWORD)).isTrue();
        verifyNoInteractions(tokens);
        verify(lockout()).isBlockAndReserve(WAN_IP, USER);
        verify(lockout(), never()).updateLoginList(anyString(), anyString());
        verify(lockout()).releaseReservedAttempt();
    }

    @Test
    void shouldRefuseAuthentication_whenTheProviderRecordIsMissing() {
        when(tokens.validate(account, TOKEN)).thenReturn(true);
        when(providers.getProvider("41")).thenReturn(null);

        assertThat(authenticate(TOKEN)).isFalse();
        assertThat(LoggedInInfo.getLoggedInInfoFromRequest(request)).isNull();
    }

    @Test
    void shouldRefuseAuthentication_whenTheRequestIsMissing() {
        assertThat(WsUtils.checkAuthenticationAndSetLoggedInInfo(null, USER, account, TOKEN,
                providers, passwords, liveness, tokens)).isFalse();
        verifyNoInteractions(providers, passwords, tokens);
    }

    @Test
    void shouldRejectHistoricalDeterministicTokens_withoutRegeneratingOrAcceptingThem() {
        assertThat(authenticate("123456789012345")).isFalse();
        assertThat(LoggedInInfo.getLoggedInInfoFromRequest(request)).isNull();
        verifyNoInteractions(tokens);
        verify(passwords).validatePassword("123456789012345", account);
        // A failed SOAP password counts toward the same lockout as a failed web login.
        verify(lockout()).updateLoginList(WAN_IP, USER);
    }

    @Test
    void shouldRejectNullCredentials_withoutCallingEitherVerifier() {
        assertThat(authenticate(null)).isFalse();
        verifyNoInteractions(tokens, passwords);
        assertThat(lockouts.constructed()).isEmpty();
    }

    @Test
    void shouldSpendTheDecoyCheckAndCountTheFailure_whenTheAccountIsUnknown() {
        assertThat(WsUtils.checkAuthenticationAndSetLoggedInInfo(request, "nosuchuser", null, PASSWORD,
                providers, passwords, liveness, tokens)).isFalse();
        verify(passwords).validatePassword(eq(PASSWORD),
                argThat(candidate -> candidate != null && DECOY_HASH.equals(candidate.getPassword())));
        verifyNoInteractions(tokens);
        verify(lockout()).updateLoginList(WAN_IP, "nosuchuser");
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"a-name-longer-than-thirty-chars"})
    void shouldShareOneLockName_whenTheClaimedNameCannotExist(String claimed) {
        // No security row can carry such a name, so one shared bucket reveals nothing.
        assertThat(WsUtils.checkAuthenticationAndSetLoggedInInfo(request, claimed, null, PASSWORD,
                providers, passwords, liveness, tokens)).isFalse();
        verify(lockout()).updateLoginList(WAN_IP, "Invalid Username");
    }

    @Test
    void shouldCountUnderTheClaimedName_whenTheMatchedRecordHasNoUserName() {
        account.setUserName(null);
        assertThat(authenticate(PASSWORD)).isFalse();
        verify(lockout()).isBlockAndReserve(WAN_IP, USER);
        verify(lockout()).updateLoginList(WAN_IP, USER);
    }

    /**
     * Accounts the web login refuses before it looks at the password, counting the attempt
     * whatever was typed: an expired account, and one whose network needs a PIN the call lacks.
     */
    static Stream<Arguments> refusedBeforeThePassword() {
        return Stream.of(
                Arguments.of("expired", (Consumer<WsUtilsAuthenticationUnitTest>) t -> {
                    t.account.setBExpireset(1);
                    t.account.setDateExpiredate(new Date(0));
                }),
                Arguments.of("expiry enforced without a date", (Consumer<WsUtilsAuthenticationUnitTest>) t ->
                        t.account.setBExpireset(1)),
                Arguments.of("remote PIN required", (Consumer<WsUtilsAuthenticationUnitTest>) t ->
                        t.account.setBRemotelockset(1)),
                Arguments.of("local PIN required", (Consumer<WsUtilsAuthenticationUnitTest>) t -> {
                    t.account.setBLocallockset(1);
                    t.request.setRemoteAddr(LAN_IP);
                }));
    }

    /**
     * Accounts the web login refuses only after a correct password, which it does not count as a
     * failed attempt: it shows the MFA challenge, the reset page or the "inactive" message. A past
     * expiry date without {@code b_ExpireSet = 1} belongs here too: the web login admits that
     * account, and only SOAP's older, stricter expiry rule refuses it.
     */
    static Stream<Arguments> refusedAfterThePassword() {
        return Stream.of(
                Arguments.of("past expiry date the web login does not enforce", (Consumer<WsUtilsAuthenticationUnitTest>) t ->
                        t.account.setDateExpiredate(new Date(0))),
                Arguments.of("forced password reset", (Consumer<WsUtilsAuthenticationUnitTest>) t ->
                        t.account.setForcePasswordReset(Boolean.TRUE)),
                Arguments.of("inactive provider", (Consumer<WsUtilsAuthenticationUnitTest>) t ->
                        t.provider.setStatus("0")),
                Arguments.of("missing provider", (Consumer<WsUtilsAuthenticationUnitTest>) t ->
                        when(t.providers.getProvider("41")).thenReturn(null)),
                Arguments.of("no provider number", (Consumer<WsUtilsAuthenticationUnitTest>) t ->
                        t.account.setProviderNo(null)),
                Arguments.of("MFA enrolled", (Consumer<WsUtilsAuthenticationUnitTest>) t ->
                        t.account.setUsingMfa(true)));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("refusedBeforeThePassword")
    void shouldRefuseAndCountTheCorrectPassword_whenThePolicyRefusesBeforeThePassword(String state,
            Consumer<WsUtilsAuthenticationUnitTest> arrange) {
        arrange.accept(this);
        when(passwords.validatePassword(PASSWORD, account)).thenReturn(true);

        assertThat(authenticate(PASSWORD)).as(state).isFalse();

        assertThat(LoggedInInfo.getLoggedInInfoFromRequest(request)).isNull();
        verifyOnlyTheDecoyWasChecked(PASSWORD);
        verify(lockout()).updateLoginList(request.getRemoteAddr(), USER);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("refusedAfterThePassword")
    void shouldRefuseTheCorrectPasswordWithoutCountingIt_whenThePolicyRefusesAfterThePassword(String state,
            Consumer<WsUtilsAuthenticationUnitTest> arrange) {
        // An integration that keeps retrying the right password must not lock every account at
        // its address under the default address-keyed lockout; the web login does not count it.
        arrange.accept(this);
        when(passwords.matchesPassword(PASSWORD, account.getPassword())).thenReturn(true);

        assertThat(authenticate(PASSWORD)).as(state).isFalse();

        assertThat(LoggedInInfo.getLoggedInInfoFromRequest(request)).isNull();
        verifyOnlyTheDecoyWasChecked(PASSWORD);
        verify(passwords, never()).matchesPassword(any(), any());
        verify(lockout(), never()).updateLoginList(anyString(), anyString());
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("refusedAfterThePassword")
    void shouldIsolateAWrongPassword_whenThePolicyRefusesAfterThePassword(String state,
            Consumer<WsUtilsAuthenticationUnitTest> arrange) {
        arrange.accept(this);

        assertThat(authenticate(PASSWORD)).as(state).isFalse();

        verifyOnlyTheDecoyWasChecked(PASSWORD);
        verify(passwords, never()).matchesPassword(any(), any());
        verify(lockout(), never()).updateLoginList(anyString(), anyString());
    }

    @Test
    void shouldRefuseALiveTokenWithoutCountingIt_whenThePolicyRefusesAfterThePassword() {
        // A token issued before the account was enrolled in MFA still proves the earlier sign-in
        // and must not trigger password lockout.
        account.setUsingMfa(true);
        when(tokens.validate(account, TOKEN)).thenReturn(true);

        assertThat(authenticate(TOKEN)).isFalse();

        assertThat(LoggedInInfo.getLoggedInInfoFromRequest(request)).isNull();
        assertThat(lockouts.constructed()).isEmpty();
    }

    @Test
    void shouldRefuseWithoutCountingLockout_whenLoginIsNoLongerLiveInLivenessResolver() {
        when(liveness.isLoginLive(41)).thenReturn(false);
        when(passwords.matchesPassword(PASSWORD, account.getPassword())).thenReturn(true);

        assertThat(authenticate(PASSWORD)).isFalse();
        assertThat(LoggedInInfo.getLoggedInInfoFromRequest(request)).isNull();
        verify(lockout(), never()).updateLoginList(anyString(), anyString());
    }

    @Test
    void shouldLeaveLanAccountsWithoutALocalPinOpen_whenOnlyTheRemotePinIsSet() {
        // The web login asks a LAN client for the local PIN only; SOAP applies the same rule.
        account.setBRemotelockset(1);
        request.setRemoteAddr(LAN_IP);
        when(passwords.validatePassword(PASSWORD, account)).thenReturn(true);
        assertThat(authenticate(PASSWORD)).isTrue();
    }

    @Test
    void shouldRestoreRemotePinForMfaAccountWhenMfaDisabled() {
        when(properties.getProperty("mfa.enabled")).thenReturn(" false ");
        account.setUsingMfa(true);
        account.setBRemotelockset(1);
        assertThat(authenticate(PASSWORD)).isFalse();
        verifyOnlyTheDecoyWasChecked(PASSWORD);
    }

    @Test
    void shouldBucketUnknownSecurityIds() {
        assertThat(WsUtils.checkAuthenticationAndSetLoggedInInfo(request, "securityId:41", null, PASSWORD,
                providers, passwords, liveness, tokens)).isFalse();
        verify(lockout()).isBlockAndReserve(WAN_IP, WsUtils.UNUSABLE_NAME_LOCK);
    }

    @Test
    void shouldAdmitAnMfaFlaggedAccount_whenMfaIsSwitchedOff() {
        // With MFA off the web login asks no MFA code, and the legacy PIN flags are clear.
        when(properties.getProperty("mfa.enabled")).thenReturn("false");
        account.setUsingMfa(true);
        when(passwords.validatePassword(PASSWORD, account)).thenReturn(true);
        assertThat(authenticate(PASSWORD)).isTrue();
    }

    @Test
    void shouldAdmitAnAccount_beforeItsExpiryDate() {
        account.setBExpireset(1);
        account.setDateExpiredate(new Date(System.currentTimeMillis() + 86_400_000L));
        when(passwords.validatePassword(PASSWORD, account)).thenReturn(true);
        assertThat(authenticate(PASSWORD)).isTrue();
    }

    @Test
    void shouldPerformUniformTokenLookupWithoutLockout_whenThePolicyRefusesBeforeThePassword() {
        account.setBRemotelockset(1);
        when(tokens.validate(account, TOKEN)).thenReturn(true);
        assertThat(authenticate(TOKEN)).isFalse();
        verify(tokens).validate(account, TOKEN);
        verifyNoInteractions(passwords);
        assertThat(lockouts.constructed()).isEmpty();
    }

    @Test
    void shouldNotCountExpiredOrInvalidTokens_towardPasswordLockout() {
        when(tokens.validate(account, TOKEN)).thenReturn(false);
        when(passwords.validatePassword(PASSWORD, account)).thenReturn(true);

        for (int i = 0; i < 50; i++) {
            assertThat(authenticate(TOKEN)).isFalse();
        }
        assertThat(lockouts.constructed()).isEmpty();
        assertThat(authenticate(PASSWORD)).isTrue();
    }

    @Test
    void shouldRefuseWithoutAnyPasswordWork_whenTheAddressIsLockedOut() {
        locked = true;
        when(passwords.validatePassword(PASSWORD, account)).thenReturn(true);
        assertThat(authenticate(PASSWORD)).isFalse();
        verifyNoInteractions(passwords);
        verify(lockout(), never()).updateLoginList(anyString(), anyString());
    }

    static Stream<Arguments> secondFactorAccounts() {
        return Stream.of(
                Arguments.of("MFA enrolled", (Consumer<WsUtilsAuthenticationUnitTest>) t ->
                        t.account.setUsingMfa(true)),
                Arguments.of("remote PIN required", (Consumer<WsUtilsAuthenticationUnitTest>) t ->
                        t.account.setBRemotelockset(1)));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("secondFactorAccounts")
    void shouldAdmitSecondFactorAccounts_whenTheOperatorOptsIn(String state,
            Consumer<WsUtilsAuthenticationUnitTest> arrange) {
        arrange.accept(this);
        when(properties.getProperty("soap.auth.allow.second.factor.accounts")).thenReturn(" true ");
        when(passwords.validatePassword(PASSWORD, account)).thenReturn(true);
        assertThat(authenticate(PASSWORD)).as(state).isTrue();
    }

    @Test
    void shouldAdmitAFlaggedReset_whenMandatoryPasswordResetIsOff() {
        // The web login lets a flagged account in when the operator turned mandatory resets off; SOAP follows.
        when(properties.getProperty("mandatory_password_reset", "true")).thenReturn("false");
        account.setForcePasswordReset(Boolean.TRUE);
        when(passwords.validatePassword(PASSWORD, account)).thenReturn(true);
        assertThat(authenticate(PASSWORD)).isTrue();
    }

    @Test
    void shouldKeepRefusingOtherPolicies_whenTheSecondFactorOptInIsSet() {
        when(properties.getProperty("soap.auth.allow.second.factor.accounts")).thenReturn("true");
        provider.setStatus("0");
        when(passwords.validatePassword(PASSWORD, account)).thenReturn(true);
        assertThat(authenticate(PASSWORD)).isFalse();
    }

    @Test
    void shouldLogTheRefusalReason_withoutTheCredentialOrUserName() {
        account.setUsingMfa(true);
        try (LogCapture logs = LogCapture.forLogger(WsUtils.class)) {
            assertThat(authenticate(PASSWORD)).isFalse();
            assertThat(String.join("\n", logs.messages()))
                    .contains("second factor")
                    .contains("securityId=41")
                    .doesNotContain(PASSWORD)
                    .doesNotContain(USER);
        }
    }

    @Test
    void shouldPropagateTokenStorageFailures_withoutSilentlyFallingBackToPasswordAuthentication() {
        when(tokens.validate(account, TOKEN)).thenThrow(new IllegalStateException("FAKE-database-unavailable"));
        assertThatThrownBy(() -> authenticate(TOKEN))
                .isInstanceOf(IllegalStateException.class).hasMessage("FAKE-database-unavailable");
        verifyNoInteractions(passwords);
        assertThat(LoggedInInfo.getLoggedInInfoFromRequest(request)).isNull();
    }

    @Test
    void shouldDelegateIssuance_toTheTransactionalTokenService() {
        when(tokens.issue(account)).thenReturn(TOKEN);
        assertThat(WsUtils.generateSecurityToken(account, tokens)).isEqualTo(TOKEN);
        verify(tokens).issue(account);
    }

    /**
     * An OSCAR 19 import keeps its unprefixed SHA-1 hash until the account's first successful
     * sign-in, and a password is checked against it with one SHA-1 digest, no BCrypt. A wrong
     * password must then still spend the decoy BCrypt check, or the refusal would come back faster
     * than an unknown account's and tell the caller the account exists. Uses the real password
     * encoders and hash migration with a mocked account store.
     */
    @Nested
    class LegacyPasswordHash {
        // Synthetic fixture: signed-byte SHA-1 of LEGACY_PASSWORD, the format OSCAR 19 stored.
        private static final String LEGACY_PASSWORD = " Legacy1!  X ";
        private static final String LEGACY_SHA = "7267-11149695-127-16-336863-53-84-12179-12519-1289323";

        private SecurityDao store;

        @BeforeEach
        void useTheRealPasswordCheck() {
            store = mock(SecurityDao.class);
            passwords = spy(new SecurityManager());
            ReflectionTestUtils.setField(passwords, "securityDao", store);
            registerMock(SecurityManager.class, passwords);
            account.setPassword(LEGACY_SHA);
        }

        private void verifyTheDecoyWasChecked(String credential) {
            verify(passwords).validatePassword(eq(credential),
                    argThat(candidate -> candidate != null && DECOY_HASH.equals(candidate.getPassword())));
        }

        @Test
        void shouldSpendTheDecoyCheck_whenALegacyHashRefusesThePassword() {
            assertThat(authenticate(PASSWORD)).isFalse();
            verify(passwords).validatePassword(PASSWORD, account);
            verifyTheDecoyWasChecked(PASSWORD);
            verify(lockout()).updateLoginList(WAN_IP, USER);
            assertThat(account.getPassword()).isEqualTo(LEGACY_SHA);
        }

        @Test
        void shouldSpendTheDecoyCheck_whenARefusedAccountsLegacyHashRefusesThePassword() {
            provider.setStatus("0");
            assertThat(authenticate(PASSWORD)).isFalse();
            verify(passwords, never()).matchesPassword(PASSWORD, LEGACY_SHA);
            verifyTheDecoyWasChecked(PASSWORD);
            verify(lockout(), never()).updateLoginList(anyString(), anyString());
            verifyNoInteractions(store);
        }

        @Test
        void shouldNotMutateDatabase_whenARefusedAccountsLegacyHashMatchesThePassword() {
            // #6779: an inactive/refused SOAP login with the right legacy password must NOT
            // trigger a hash migration or any DB write.
            provider.setStatus("0");
            assertThat(authenticate(LEGACY_PASSWORD)).isFalse();
            assertThat(account.getPassword()).isEqualTo(LEGACY_SHA);
            verifyNoInteractions(store);
            verify(lockout(), never()).updateLoginList(anyString(), anyString());
        }

        @Test
        void shouldUpgradeTheHashConditionallyWithoutTheDecoy_whenALegacyHashAcceptsThePassword() {
            when(store.upgradePasswordHashIfUnchanged(eq(41), eq(LEGACY_SHA), anyString(), any(Date.class)))
                    .thenReturn(1);
            assertThat(authenticate(LEGACY_PASSWORD)).isTrue();
            assertThat(account.getPassword()).startsWith("{bcrypt}");
            assertThat(PasswordHashHelper.matches(LEGACY_PASSWORD, account.getPassword())).isTrue();
            verify(store).upgradePasswordHashIfUnchanged(eq(41), eq(LEGACY_SHA), eq(account.getPassword()), any(Date.class));
            verify(store, never()).merge(any());
            verify(passwords, times(1)).validatePassword(any(), any());
        }

        @Test
        void shouldSpendNoDecoy_whenABcryptHashRefusesThePassword() {
            // The account's own BCrypt check already costs what the decoy costs.
            account.setPassword(PasswordHashHelper.encodePassword("FAKE-other-password"));
            assertThat(authenticate(PASSWORD)).isFalse();
            verify(passwords, times(1)).validatePassword(any(), any());
            verify(passwords).validatePassword(PASSWORD, account);
        }

        @Test
        void shouldSpendOnlyDecoy_whenARefusedAccountsBcryptHashRefusesThePassword() {
            provider.setStatus("0");
            String bcryptHash = PasswordHashHelper.encodePassword("FAKE-other-password");
            account.setPassword(bcryptHash);
            assertThat(authenticate(PASSWORD)).isFalse();
            verify(passwords, never()).matchesPassword(PASSWORD, bcryptHash);
            verifyOnlyTheDecoyWasChecked(PASSWORD);
            verify(lockout(), never()).updateLoginList(anyString(), anyString());
            verifyNoInteractions(store);
        }
    }
}
