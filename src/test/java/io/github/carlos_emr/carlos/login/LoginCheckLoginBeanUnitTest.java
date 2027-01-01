/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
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

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.PMmodule.dao.SecUserRoleDao;
import io.github.carlos_emr.carlos.PMmodule.model.SecUserRole;
import io.github.carlos_emr.carlos.commn.dao.SecurityDao;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.managers.SecurityManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.Misc;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Date;
import java.util.List;

import java.util.Arrays;
import java.util.Collections;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.AdditionalMatchers.aryEq;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Regression coverage for username-enumeration timing controls in the legacy login bean.
 */
@Tag("unit")
@Tag("security")
@DisplayName("LoginCheckLoginBean")
class LoginCheckLoginBeanUnitTest extends CarlosUnitTestBase {

    private static final String EXPECTED_MISSING_USER_DUMMY_PASSWORD_HASH =
            "{bcrypt}$2b$10$YzOXP.2axkRiYS07sVHWkuyvQjcuwR.bGeZd5WHQVJ23py57UES8C";

    private SecurityDao securityDao;
    private SecurityManager securityManager;
    private ProviderDao providerDao;
    private SecUserRoleDao secUserRoleDao;

    @BeforeEach
    void setUp() {
        securityDao = mock(SecurityDao.class);
        securityManager = mock(SecurityManager.class);
        providerDao = mock(ProviderDao.class);
        secUserRoleDao = mock(SecUserRoleDao.class);
        registerMock(SecurityDao.class, securityDao);
        registerMock(SecurityManager.class, securityManager);
        registerMock(ProviderDao.class, providerDao);
        registerMock(SecUserRoleDao.class, secUserRoleDao);
    }

    @Test
    @DisplayName("should validate dummy password hash when user is missing")
    void shouldValidateDummyPasswordHash_whenUserIsMissing() {
        String username = "nonexistentUser";
        String password = "WRONGPASS";
        when(securityDao.findByUserName(username)).thenReturn(Collections.emptyList());

        LoginCheckLoginBean bean = new LoginCheckLoginBean(securityManager, securityDao, providerDao, secUserRoleDao);
        bean.ini(username, password, "", "127.0.0.1");

        String[] result = bean.authenticate();

        assertThat(result).isNull();
        verify(securityManager).validatePassword(
                eq(password),
                argThat(security -> security != null
                        && EXPECTED_MISSING_USER_DUMMY_PASSWORD_HASH.equals(security.getPassword())));
    }

    @Test
    @DisplayName("should validate dummy password hash when missing user has null password")
    void shouldValidateDummyPasswordHash_whenMissingUserHasNullPassword() {
        String username = "nonexistentUser";
        when(securityDao.findByUserName(username)).thenReturn(Collections.emptyList());

        LoginCheckLoginBean bean = new LoginCheckLoginBean(securityManager, securityDao, providerDao, secUserRoleDao);
        bean.ini(username, null, "", "127.0.0.1");

        String[] result = bean.authenticate();

        assertThat(result).isNull();
        verify(securityManager).validatePassword(
                eq(""),
                argThat(security -> security != null
                        && EXPECTED_MISSING_USER_DUMMY_PASSWORD_HASH.equals(security.getPassword())));
    }

    @Test
    @DisplayName("shared decoy check should verify an empty password when given none")
    void shouldCheckAnEmptyPassword_whenTheSharedDecoyGetsNull() {
        LoginCheckLoginBean.validateDummyPassword(securityManager, null);

        verify(securityManager).validatePassword(
                eq(""),
                argThat(security -> security != null
                        && EXPECTED_MISSING_USER_DUMMY_PASSWORD_HASH.equals(security.getPassword())));
    }

    @Test
    @DisplayName("should validate dummy password hash when legacy password fails")
    void shouldValidateDummyPasswordHash_whenLegacyPasswordFails() {
        String username = "legacyUser";
        String providerNo = "999998";
        Security security = new Security();
        security.setProviderNo(providerNo);
        security.setPassword("legacyPassword");
        security.setBLocallockset(0);
        security.setBRemotelockset(0);
        security.setBExpireset(0);
        when(securityDao.findByUserName(username)).thenReturn(Collections.singletonList(security));
        when(secUserRoleDao.getUserRoles(providerNo)).thenReturn(Collections.emptyList());

        LoginCheckLoginBean bean = new LoginCheckLoginBean(securityManager, securityDao, providerDao, secUserRoleDao);
        bean.ini(username, "wrongPassword", "", "127.0.0.1");

        String[] result = bean.authenticate();

        assertThat(result).isNull();
        verify(securityManager).validatePassword(
                eq("wrongPassword"),
                argThat(dummySecurity -> dummySecurity != null
                        && EXPECTED_MISSING_USER_DUMMY_PASSWORD_HASH.equals(dummySecurity.getPassword())));
    }

    @Test
    @DisplayName("should exclude inactive roles from the session role string on successful login")
    void shouldExcludeInactiveRoles_fromSessionRoleStringOnSuccessfulLogin() {
        String username = "activeUser";
        String providerNo = "999998";
        // Legacy (< 20 char) password so authentication succeeds via direct comparison.
        String legacyPassword = "secret";
        Security security = new Security();
        security.setProviderNo(providerNo);
        security.setPassword(legacyPassword);
        security.setBLocallockset(0);
        security.setBRemotelockset(0);
        security.setBExpireset(0);
        when(securityDao.findByUserName(username)).thenReturn(Collections.singletonList(security));

        SecUserRole activeDoctor = new SecUserRole("doctor", providerNo);
        activeDoctor.setActive(true);
        SecUserRole inactiveAdmin = new SecUserRole("admin", providerNo);
        inactiveAdmin.setActive(false);
        when(secUserRoleDao.getUserRoles(providerNo))
                .thenReturn(Arrays.asList(activeDoctor, inactiveAdmin));

        LoginCheckLoginBean bean = new LoginCheckLoginBean(securityManager, securityDao, providerDao, secUserRoleDao);
        bean.ini(username, legacyPassword, "", "127.0.0.1");

        String[] result = bean.authenticate();

        // strAuth[4] is the comma-separated session role string; the inactive admin role must be absent.
        assertThat(result).isNotNull();
        assertThat(result[4]).isEqualTo("doctor");
    }

    /**
     * Every refusal the bean makes before reaching the account's own password check must still
     * cost one decoy BCrypt verification, otherwise a wrong PIN answers in a few milliseconds and
     * tells a caller that the username exists. An expired account is not refused before the
     * password: its expiry is told only to a caller who sent the right password, and a wrong one
     * gets the ordinary refusal, so the answer does not disclose the account's status.
     */
    @Nested
    @DisplayName("refusals before the password check")
    class RefusalsBeforePasswordCheck {
        private static final String USER = "timingUser";
        private static final String PASSWORD = "WRONGPASS";
        private static final String WAN_IP = "203.0.113.5";
        private static final String LAN_IP = "10.255.0.7";

        private MockedStatic<CarlosProperties> settings;
        private CarlosProperties properties;
        private Security account;

        @BeforeEach
        void configure() {
            properties = mock(CarlosProperties.class);
            when(properties.getProperty("mfa.legacy.pin.enable", "true")).thenReturn("true");
            when(properties.getProperty("login_local_ip")).thenReturn("10.255");
            settings = mockStatic(CarlosProperties.class);
            settings.when(CarlosProperties::getInstance).thenReturn(properties);

            account = new Security();
            account.setProviderNo("999998");
            // A modern (>= 20 character) stored hash: the real check would be one BCrypt.
            account.setPassword(EXPECTED_MISSING_USER_DUMMY_PASSWORD_HASH.replace("YzOX", "AbCd"));
            account.setPin("1234");
            account.setBLocallockset(0);
            account.setBRemotelockset(0);
            account.setBExpireset(0);
            when(securityDao.findByUserName(USER)).thenReturn(List.of(account));
            when(secUserRoleDao.getUserRoles("999998")).thenReturn(Collections.emptyList());
        }

        @AfterEach
        void restore() {
            settings.close();
        }

        private String[] login(String pin, String ip) {
            LoginCheckLoginBean bean = new LoginCheckLoginBean(securityManager, securityDao, providerDao, secUserRoleDao);
            bean.ini(USER, PASSWORD, pin, ip);
            return bean.authenticate();
        }

        private void verifyOnlyTheDecoyWasChecked() {
            verify(securityManager).validatePassword(eq(PASSWORD), argThat(candidate -> candidate != null
                    && EXPECTED_MISSING_USER_DUMMY_PASSWORD_HASH.equals(candidate.getPassword())));
            verify(securityManager, never()).validatePassword(any(), same(account));
        }

        @Test
        @DisplayName("should spend the decoy check when a remote PIN is wrong")
        void shouldSpendDecoyCheck_whenRemotePinIsWrong() {
            account.setBRemotelockset(1);

            assertThat(login("9999", WAN_IP)).isNull();

            verifyOnlyTheDecoyWasChecked();
        }

        @Test
        @DisplayName("should spend the decoy check when a local PIN is wrong")
        void shouldSpendDecoyCheck_whenLocalPinIsWrong() {
            account.setBLocallockset(1);

            assertThat(login("9999", LAN_IP)).isNull();

            verifyOnlyTheDecoyWasChecked();
        }

        @Test
        @DisplayName("should refuse without failing when a required PIN was never stored")
        void shouldSpendDecoyCheck_whenStoredPinIsMissing() {
            account.setBRemotelockset(1);
            account.setPin(null);

            assertThat(login("1234", WAN_IP)).isNull();

            verifyOnlyTheDecoyWasChecked();
        }

        @Test
        @DisplayName("should refuse without failing when the caller sent no PIN")
        void shouldSpendDecoyCheck_whenCallerSentNoPin() {
            account.setBRemotelockset(1);

            assertThat(login(null, WAN_IP)).isNull();

            verifyOnlyTheDecoyWasChecked();
        }

        @Test
        @DisplayName("should refuse a PIN shorter than three characters even when it matches")
        void shouldSpendDecoyCheck_whenMatchingPinIsTooShort() {
            account.setBRemotelockset(1);
            account.setPin("12");

            assertThat(login("12", WAN_IP)).isNull();

            verifyOnlyTheDecoyWasChecked();
        }

        @Test
        @DisplayName("should refuse an expired account's wrong password as any wrong password")
        void shouldRefuseAsWrongPassword_whenExpiredAccountGetsWrongPassword() {
            account.setBExpireset(1);
            account.setDateExpiredate(new Date(0));

            assertThat(login("", WAN_IP)).isNull();

            // The account's own hash is checked (one BCrypt, as for any wrong password), verify-only.
            verify(securityManager).matchesPassword(PASSWORD, account.getPassword());
            verify(securityManager, never()).validatePassword(any(), same(account));
        }

        @Test
        @DisplayName("should report the expiry only once the expired account's password is right")
        void shouldReportExpiry_whenExpiredAccountGetsRightPassword() {
            account.setBExpireset(1);
            account.setDateExpiredate(new Date(0));
            String storedHash = account.getPassword();
            // Both checks accept the password, as the real ones would. Only validatePassword also
            // re-hashes and saves a hash that needs an upgrade (a legacy SHA-1 one, a lower cost).
            when(securityManager.matchesPassword(PASSWORD, storedHash)).thenReturn(true);
            when(securityManager.validatePassword(PASSWORD, account)).thenReturn(true);

            assertThat(login("", WAN_IP)).containsExactly("expired");

            // The account will not sign in, so its stored record must not change.
            verify(securityManager, never()).validatePassword(any(), same(account));
            verify(securityManager, never()).upgradeSavePasswordHash(any(), any());
            assertThat(account.getPassword()).isEqualTo(storedHash);
        }

        @Test
        @DisplayName("should report a legacy expired account's expiry without migrating its password")
        void shouldReportExpiryWithoutMigratingHash_whenExpiredLegacyAccountGetsRightPassword() {
            account.setBExpireset(1);
            account.setDateExpiredate(new Date(0));
            account.setPassword(PASSWORD);

            assertThat(login("", WAN_IP)).containsExactly("expired");

            verify(securityManager, never()).upgradeSavePasswordHash(any(), any());
            // A plain comparison is free: the decoy keeps the answer as slow as a hashed account's.
            verify(securityManager).validatePassword(eq(PASSWORD), argThat(candidate -> candidate != null
                    && EXPECTED_MISSING_USER_DUMMY_PASSWORD_HASH.equals(candidate.getPassword())));
        }

        @Test
        @DisplayName("should refuse a legacy expired account's wrong password as any wrong password")
        void shouldRefuseAsWrongPassword_whenExpiredLegacyAccountGetsWrongPassword() {
            account.setBExpireset(1);
            account.setDateExpiredate(new Date(0));
            account.setPassword("different");

            assertThat(login("", WAN_IP)).isNull();

            verify(securityManager, never()).upgradeSavePasswordHash(any(), any());
        }

        @Test
        void shouldDeferPinMigrationUntilEligible_andAcceptTheTaggedHashOnNextLogin() {
            account.setBRemotelockset(1);
            when(securityManager.matchesPassword(PASSWORD, account.getPassword())).thenReturn(false, true);
            var check = new LoginCheckLoginBean(securityManager, securityDao, providerDao, secUserRoleDao);
            check.ini(USER, PASSWORD, "1234", WAN_IP);
            assertThat(check.authenticate()).isNull();
            assertThat(check.isPinHashUpgradeNeeded()).isFalse();
            check.ini(USER, PASSWORD, "1234", WAN_IP);
            assertThat(check.authenticate()).isNotNull();
            assertThat(check.isPinHashUpgradeNeeded()).isTrue();
            account.setPin("{bcrypt}tagged");
            when(securityManager.matchesPassword("1234", account.getPin())).thenReturn(true);
            assertThat(login("1234", WAN_IP)).isNotNull();
            verify(securityManager, never()).upgradeVerifiedPin(any(), any());
        }

        @Test
        @DisplayName("should go on to the real password check when the required PIN matches")
        void shouldCheckRealPassword_whenRequiredPinMatches() {
            account.setBRemotelockset(1);

            assertThat(login("1234", WAN_IP)).isNull();

            verify(securityManager).matchesPassword(eq(PASSWORD), eq(account.getPassword()));
            verify(securityManager, never()).validatePassword(any(), same(account));
        }

        @Test
        @DisplayName("should compare the stored form when PINs are kept encrypted")
        void shouldCheckRealPassword_whenEncryptedPinMatches() {
            when(properties.isPINEncripted()).thenReturn(true);
            account.setBRemotelockset(1);
            account.setPin(Misc.encryptPIN("1234"));

            assertThat(login("1234", WAN_IP)).isNull();

            verify(securityManager).matchesPassword(eq(PASSWORD), eq(account.getPassword()));
            verify(securityManager, never()).validatePassword(any(), same(account));
        }

        @Test
        void shouldRestorePinWhenMfaIsDisabledForEnrolledAccount() {
            account.setBRemotelockset(1);
            account.setUsingMfa(true);
            when(properties.getProperty("mfa.enabled")).thenReturn(" false ");
            assertThat(LoginCheckLoginBean.isPinRequired(account, WAN_IP)).isTrue();
            when(properties.getProperty("mfa.legacy.pin.enable", "false")).thenReturn("true");
            for (String enabled : java.util.List.of("true ", "yes", "typo")) {
                when(properties.getProperty("mfa.enabled")).thenReturn(enabled);
                assertThat(LoginCheckLoginBean.isPinRequired(account, WAN_IP)).isFalse();
            }
        }

        @Test
        @DisplayName("should not ask an MFA account for the legacy PIN")
        void shouldCheckRealPassword_whenAccountUsesMfa() {
            when(properties.getProperty("mfa.enabled")).thenReturn("true");
            when(properties.getProperty("mfa.legacy.pin.enable", "false")).thenReturn("true");
            account.setBRemotelockset(1);
            account.setUsingMfa(true);

            assertThat(login("", WAN_IP)).isNull();

            verify(securityManager).matchesPassword(eq(PASSWORD), eq(account.getPassword()));
            verify(securityManager, never()).validatePassword(any(), same(account));
        }

        @Test
        @DisplayName("should not ask for the PIN when the legacy PIN is switched off")
        void shouldCheckRealPassword_whenLegacyPinIsDisabled() {
            when(properties.getProperty("mfa.legacy.pin.enable", "true")).thenReturn("false");
            account.setBRemotelockset(1);

            assertThat(login("", WAN_IP)).isNull();

            verify(securityManager).matchesPassword(eq(PASSWORD), eq(account.getPassword()));
            verify(securityManager, never()).validatePassword(any(), same(account));
        }

        @Test
        @DisplayName("should flag deferred hash upgrade without mutating DB when legacy SHA-1 matches")
        void shouldFlagDeferredUpgradeWithoutDbWrite_whenLegacyShaMatches() {
            String legacySha = "7267-11149695-127-16-336863-53-84-12179-12519-1289323";
            account.setPassword(legacySha);
            when(securityManager.matchesPassword(PASSWORD, legacySha)).thenReturn(true);

            LoginCheckLogin check = new LoginCheckLogin(securityManager, securityDao, providerDao, secUserRoleDao);
            assertThat(check.isPasswordHashUpgradeNeeded()).isFalse();
            assertThat(check.getVerifiedStoredPassword()).isNull();
            String[] result = check.auth(USER, PASSWORD, "", WAN_IP);

            assertThat(result).isNotNull();
            assertThat(check.isPasswordHashUpgradeNeeded()).isTrue();
            assertThat(check.getVerifiedStoredPassword()).isEqualTo(legacySha);
            verify(securityManager, never()).upgradeSavePasswordHash(any(), any());
            verify(securityManager, never()).validatePassword(any(), same(account));

            // Current-cost BCrypt auth reports no upgrade needed
            String currentBcrypt = io.github.carlos_emr.carlos.utility.password.PasswordHashHelper.encodePassword(PASSWORD);
            account.setPassword(currentBcrypt);
            when(securityManager.matchesPassword(PASSWORD, currentBcrypt)).thenReturn(true);
            LoginCheckLogin currentCheck = new LoginCheckLogin(securityManager, securityDao, providerDao, secUserRoleDao);
            assertThat(currentCheck.auth(USER, PASSWORD, "", WAN_IP)).isNotNull();
            assertThat(currentCheck.isPasswordHashUpgradeNeeded()).isFalse();
            assertThat(currentCheck.getVerifiedStoredPassword()).isEqualTo(currentBcrypt);
            assertThat(LoginCheckLoginBean.isCheckedWithoutBcrypt(null)).isTrue();
            Security nullLock = new Security();
            nullLock.setUsingMfa(false);
            nullLock.setBRemotelockset(null);
            assertThat(LoginCheckLoginBean.isPinRequired(nullLock, WAN_IP)).isFalse();
        }

        @Test
        @DisplayName("should refuse login and spend decoy BCrypt when stored password is null")
        void shouldRefuseAndSpendDecoy_whenStoredPasswordIsNull() {
            account.setPassword(null);

            LoginCheckLoginBean bean = new LoginCheckLoginBean(securityManager, securityDao, providerDao, secUserRoleDao);
            bean.ini(USER, PASSWORD, "", WAN_IP);
            assertThat(bean.authenticate()).isNull();
            assertThat(bean.isPasswordHashUpgradeNeeded()).isFalse();
            verify(securityManager, never()).matchesPassword(any(), any());
        }

        @ParameterizedTest
        @ValueSource(strings = {"", "   "})
        @DisplayName("should refuse an empty password for an account whose stored password is blank (#7055)")
        void shouldRefuseAndSpendDecoy_whenStoredPasswordIsBlankAndSubmittedIsEmpty(String stored) {
            account.setPassword(stored);

            LoginCheckLoginBean bean = new LoginCheckLoginBean(securityManager, securityDao, providerDao, secUserRoleDao);
            bean.ini(USER, "", "", WAN_IP);

            assertThat(bean.authenticate()).isNull();
            assertThat(bean.isPasswordHashUpgradeNeeded()).isFalse();
            assertThat(bean.getVerifiedStoredPassword()).isNull();
            verify(securityManager, never()).matchesPassword(any(), any());
            verify(securityManager).validatePassword(eq(""), argThat(candidate -> candidate != null
                    && EXPECTED_MISSING_USER_DUMMY_PASSWORD_HASH.equals(candidate.getPassword())));
        }

        @Test
        @DisplayName("should refuse any password for an account whose stored password is blank (#7055)")
        void shouldRefuseAndSpendDecoy_whenStoredPasswordIsBlankAndSubmittedIsNot() {
            account.setPassword("");

            assertThat(login("", WAN_IP)).isNull();

            verify(securityManager, never()).matchesPassword(any(), any());
            verifyOnlyTheDecoyWasChecked();
        }

        @Test
        @DisplayName("should refuse an empty password even when the stored hash would accept it (#7055)")
        void shouldRefuseWithoutChecking_whenSubmittedPasswordIsEmpty() {
            when(securityManager.matchesPassword("", account.getPassword())).thenReturn(true);

            LoginCheckLoginBean bean = new LoginCheckLoginBean(securityManager, securityDao, providerDao, secUserRoleDao);
            bean.ini(USER, "", "", WAN_IP);

            assertThat(bean.authenticate()).isNull();
            verify(securityManager, never()).matchesPassword(any(), any());
            verify(securityManager).validatePassword(eq(""), argThat(candidate -> candidate != null
                    && EXPECTED_MISSING_USER_DUMMY_PASSWORD_HASH.equals(candidate.getPassword())));
        }

        @Test
        @DisplayName("should refuse an empty password for an account with a legacy plaintext password (#7055)")
        void shouldRefuse_whenSubmittedPasswordIsEmptyForLegacyAccount() {
            account.setPassword("legacyPass");

            LoginCheckLoginBean bean = new LoginCheckLoginBean(securityManager, securityDao, providerDao, secUserRoleDao);
            bean.ini(USER, null, "", WAN_IP);

            assertThat(bean.authenticate()).isNull();
            assertThat(bean.isPasswordHashUpgradeNeeded()).isFalse();
        }

        @Test
        @DisplayName("should refuse a second attempt on a bean whose failed attempt dropped its password (#7055)")
        void shouldRefuseAndSpendDecoy_whenTheBeanIsReusedAfterAFailedAttempt() {
            LoginCheckLoginBean bean = new LoginCheckLoginBean(securityManager, securityDao, providerDao, secUserRoleDao);
            bean.ini(USER, PASSWORD, "", WAN_IP);
            assertThat(bean.authenticate()).isNull();
            clearInvocations(securityManager);

            // The failed attempt dropped the submitted password, so the next one carries none.
            assertThat(bean.authenticate()).isNull();

            verify(securityManager, never()).matchesPassword(any(), any());
            verify(securityManager).validatePassword(eq(""), argThat(candidate -> candidate != null
                    && EXPECTED_MISSING_USER_DUMMY_PASSWORD_HASH.equals(candidate.getPassword())));
        }

        @Test
        @DisplayName("should compare PINs byte-wise in constant time")
        void shouldComparePins_inConstantTime() {
            account.setBRemotelockset(1);

            try (MockedStatic<MessageDigest> digest = mockStatic(MessageDigest.class, CALLS_REAL_METHODS)) {
                assertThat(login("9999", WAN_IP)).isNull();

                digest.verify(() -> MessageDigest.isEqual(
                        aryEq("9999".getBytes(StandardCharsets.UTF_8)),
                        aryEq("1234".getBytes(StandardCharsets.UTF_8))));
            }
        }

        @Test
        @DisplayName("should skip extra dummy BCrypt when a wrong BCrypt PIN already spent one BCrypt and password has no space")
        void shouldSkipExtraDummyBcrypt_whenWrongHashedPinAlreadySpentOneAndPasswordHasNoSpace() {
            account.setBRemotelockset(1);
            String bcryptPin = "{bcrypt}$2a$10$7EqJtq98hPqEX7fNZaFWoOHi6M1y8b1R6r2s3t4u5v6w7x8y9z0ab";
            account.setPin(bcryptPin);
            when(securityManager.matchesPassword("9999", bcryptPin)).thenReturn(false);

            assertThat(login("9999", WAN_IP)).isNull();

            verify(securityManager).matchesPassword("9999", bcryptPin);
            verify(securityManager, never()).validatePassword(any(), any());
        }

        @Test
        @DisplayName("should run only space-compatibility dummy BCrypt when a wrong BCrypt PIN already spent one and password has a space")
        void shouldRunOnlySpaceCompatibilityDummy_whenWrongHashedPinAlreadySpentOneAndPasswordHasSpace() {
            account.setBRemotelockset(1);
            String bcryptPin = "{bcrypt}$2a$10$7EqJtq98hPqEX7fNZaFWoOHi6M1y8b1R6r2s3t4u5v6w7x8y9z0ab";
            account.setPin(bcryptPin);
            when(securityManager.matchesPassword("9999", bcryptPin)).thenReturn(false);

            LoginCheckLoginBean bean = new LoginCheckLoginBean(securityManager, securityDao, providerDao, secUserRoleDao);
            bean.ini(USER, "WRONG PASS", "9999", WAN_IP);
            assertThat(bean.authenticate()).isNull();

            verify(securityManager).matchesPassword("9999", bcryptPin);
            verify(securityManager).matchesPassword("WRONG\bPASS", EXPECTED_MISSING_USER_DUMMY_PASSWORD_HASH);
            verify(securityManager, never()).validatePassword(any(), any());
        }

        @Test
        @DisplayName("should detect when PinCredentials.matches executes BCrypt verification")
        void shouldDetectBcryptPinExecution_inPinCredentialsUsesBcrypt() {
            String bcryptPin = "{bcrypt}$2a$10$7EqJtq98hPqEX7fNZaFWoOHi6M1y8b1R6r2s3t4u5v6w7x8y9z0ab";
            assertThat(io.github.carlos_emr.carlos.security.PinCredentials.usesBcrypt("1234", bcryptPin)).isTrue();
            assertThat(io.github.carlos_emr.carlos.security.PinCredentials.usesBcrypt("1234", "{pin-sha384}" + bcryptPin)).isTrue();
            assertThat(io.github.carlos_emr.carlos.security.PinCredentials.usesBcrypt("1".repeat(73), bcryptPin)).isFalse();
            assertThat(io.github.carlos_emr.carlos.security.PinCredentials.usesBcrypt("", bcryptPin)).isFalse();
            assertThat(io.github.carlos_emr.carlos.security.PinCredentials.usesBcrypt(null, bcryptPin)).isFalse();
            assertThat(io.github.carlos_emr.carlos.security.PinCredentials.usesBcrypt("1234", "")).isFalse();
            assertThat(io.github.carlos_emr.carlos.security.PinCredentials.usesBcrypt("1234", "1234")).isFalse();
            assertThat(io.github.carlos_emr.carlos.security.PinCredentials.usesBcrypt("1234", null)).isFalse();
        }
    }
}
