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
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.PMmodule.dao.SecUserRoleDao;
import io.github.carlos_emr.carlos.PMmodule.model.SecUserRole;
import io.github.carlos_emr.carlos.commn.dao.SecurityDao;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.managers.MfaManager;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.SecurityManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.password.PasswordHashHelper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.mock;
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

        LoginCheckLoginBean bean = new LoginCheckLoginBean();
        bean.ini(username, password, "", "127.0.0.1");

        String[] result = bean.authenticate();

        assertThat(result).isNull();
        verify(securityManager).validatePassword(
                eq(password),
                argThat(security -> security != null
                        && EXPECTED_MISSING_USER_DUMMY_PASSWORD_HASH.equals(security.getPassword())));
    }

    @Test
    @DisplayName("should sanitize missing username for failed login audit log")
    void shouldSanitizeMissingUsername_forFailedLoginAuditLog() {
        String username = "missing\r\n<script>";
        String password = "WRONGPASS";
        String ip = "127.0.0.1";
        when(securityDao.findByUserName(username)).thenReturn(Collections.emptyList());

        LoginCheckLoginBean bean = new LoginCheckLoginBean();
        bean.ini(username, password, "", ip);

        String[] result = bean.authenticate();

        assertThat(result).isNull();
        logActionMock.verify(() -> LogAction.addLogSynchronous(
                "", "failed", LogConst.CON_LOGIN, LogSafe.sanitize(username), ip));
    }

    @Test
    @DisplayName("should validate dummy password hash when missing user has null password")
    void shouldValidateDummyPasswordHash_whenMissingUserHasNullPassword() {
        String username = "nonexistentUser";
        when(securityDao.findByUserName(username)).thenReturn(Collections.emptyList());

        LoginCheckLoginBean bean = new LoginCheckLoginBean();
        bean.ini(username, null, "", "127.0.0.1");

        String[] result = bean.authenticate();

        assertThat(result).isNull();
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

        LoginCheckLoginBean bean = new LoginCheckLoginBean();
        bean.ini(username, "wrongPassword", "", "127.0.0.1");

        String[] result = bean.authenticate();

        assertThat(result).isNull();
        verify(securityManager).validatePassword(
                eq("wrongPassword"),
                argThat(dummySecurity -> dummySecurity != null
                        && EXPECTED_MISSING_USER_DUMMY_PASSWORD_HASH.equals(dummySecurity.getPassword())));
    }

    @Test
    @DisplayName("should reject remote login when PIN hash validation fails")
    void shouldRejectRemoteLogin_whenPinHashValidationFails() {
        String originalLegacyPinSetting = CarlosProperties.getInstance().getProperty(MfaManager.MFA_LEGACY_PIN_ENABLE);
        CarlosProperties.getInstance().setProperty(MfaManager.MFA_LEGACY_PIN_ENABLE, "true");
        String username = "remoteUser";
        String password = "validPassword";
        String pin = "1234";
        Security security = pinProtectedSecurity();
        when(securityDao.findByUserName(username)).thenReturn(Collections.singletonList(security));
        when(secUserRoleDao.getUserRoles(security.getProviderNo())).thenReturn(Collections.emptyList());
        when(securityManager.validatePin(pin, security)).thenReturn(false);

        try {
            LoginCheckLoginBean bean = new LoginCheckLoginBean();
            bean.ini(username, password, pin, "203.0.113.10");

            String[] result = bean.authenticate();

            assertThat(result).isNull();
            verify(securityManager).validatePin(pin, security);
            verify(securityManager, never()).validatePassword(any(), same(security));
            verify(securityManager).validatePassword(eq(password),
                    argThat(dummy -> dummy != null
                            && EXPECTED_MISSING_USER_DUMMY_PASSWORD_HASH.equals(dummy.getPassword())));
            verify(securityManager, never()).upgradeSavePinHash(any(), any());
        } finally {
            restoreProperty(MfaManager.MFA_LEGACY_PIN_ENABLE, originalLegacyPinSetting);
        }
    }

    @Test
    @DisplayName("should sanitize username for expired credential audit log")
    void shouldSanitizeUsername_forExpiredCredentialAuditLog() {
        String username = "expired\r\n<script>";
        String providerNo = "999997";
        String ip = "127.0.0.1";
        Security security = new Security();
        security.setProviderNo(providerNo);
        security.setPassword("legacyPassword");
        security.setBLocallockset(0);
        security.setBRemotelockset(0);
        security.setBExpireset(1);
        security.setDateExpiredate(new Date(System.currentTimeMillis() - TimeUnit.DAYS.toMillis(1)));
        when(securityDao.findByUserName(username)).thenReturn(Collections.singletonList(security));
        when(secUserRoleDao.getUserRoles(providerNo)).thenReturn(Collections.emptyList());

        LoginCheckLoginBean bean = new LoginCheckLoginBean();
        bean.ini(username, "legacyPassword", "", ip);

        String[] result = bean.authenticate();

        assertThat(result).containsExactly("expired");
        logActionMock.verify(() -> LogAction.addLogSynchronous(
                "", "expired", LogConst.CON_LOGIN, LogSafe.sanitize(username), ip));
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

        LoginCheckLoginBean bean = new LoginCheckLoginBean();
        bean.ini(username, legacyPassword, "", "127.0.0.1");

        String[] result = bean.authenticate();

        // strAuth[4] is the comma-separated session role string; the inactive admin role must be absent.
        assertThat(result).isNotNull();
        assertThat(result[4]).isEqualTo("doctor");
    }

    @Test
    @DisplayName("should not upgrade PIN hash when password validation fails")
    void shouldNotUpgradePinHash_whenPasswordValidationFails() {
        String originalLegacyPinSetting = CarlosProperties.getInstance().getProperty(MfaManager.MFA_LEGACY_PIN_ENABLE);
        CarlosProperties.getInstance().setProperty(MfaManager.MFA_LEGACY_PIN_ENABLE, "true");
        String username = "remoteUser";
        String password = "wrongPassword";
        String pin = "1234";
        Security security = pinProtectedSecurity();
        when(securityDao.findByUserName(username)).thenReturn(Collections.singletonList(security));
        when(secUserRoleDao.getUserRoles(security.getProviderNo())).thenReturn(Collections.emptyList());
        when(securityManager.validatePin(pin, security)).thenReturn(true);
        when(securityManager.matchesPassword(password, security.getPassword())).thenReturn(false);

        try {
            LoginCheckLoginBean bean = new LoginCheckLoginBean();
            bean.ini(username, password, pin, "203.0.113.10");

            String[] result = bean.authenticate();
            bean.upgradeValidatedPinIfNeeded();

            assertThat(result).isNull();
            verify(securityManager).validatePin(pin, security);
            verify(securityManager).matchesPassword(password, security.getPassword());
            verify(securityManager, never()).validatePassword(any(), same(security));
            verify(securityManager, never()).upgradeSavePinHash(any(), any());
        } finally {
            restoreProperty(MfaManager.MFA_LEGACY_PIN_ENABLE, originalLegacyPinSetting);
        }
    }

    @Test
    @DisplayName("should ignore deferred PIN upgrade failure when explicitly requested")
    void shouldIgnoreDeferredPinUpgradeFailure_whenExplicitlyRequested() {
        String originalLegacyPinSetting = CarlosProperties.getInstance().getProperty(MfaManager.MFA_LEGACY_PIN_ENABLE);
        CarlosProperties.getInstance().setProperty(MfaManager.MFA_LEGACY_PIN_ENABLE, "true");
        String username = "remoteUser";
        String password = "validPassword";
        String pin = "1234";
        Security security = pinProtectedSecurity();
        when(securityDao.findByUserName(username)).thenReturn(Collections.singletonList(security));
        when(secUserRoleDao.getUserRoles(security.getProviderNo())).thenReturn(Collections.emptyList());
        when(securityManager.validatePin(pin, security)).thenReturn(true);
        when(securityManager.matchesPassword(password, security.getPassword())).thenReturn(true);
        when(securityManager.isPinHashUpgradeNeeded(security)).thenReturn(true);
        when(securityManager.upgradeSavePinHash(pin, security)).thenThrow(new RuntimeException("boom"));

        try {
            LoginCheckLoginBean bean = new LoginCheckLoginBean();
            bean.ini(username, password, pin, "203.0.113.10");

            String[] result = bean.authenticate();

            assertThat(result).isNotNull();
            bean.upgradeValidatedPinIfNeeded();
            verify(securityManager).validatePin(pin, security);
            verify(securityManager).matchesPassword(password, security.getPassword());
            verify(securityManager, never()).validatePassword(any(), same(security));
            verify(securityManager).upgradeSavePinHash(pin, security);
        } finally {
            restoreProperty(MfaManager.MFA_LEGACY_PIN_ENABLE, originalLegacyPinSetting);
        }
    }

    @Test
    @DisplayName("should upgrade PIN hash when explicitly requested after successful authentication")
    void shouldUpgradePinHash_whenExplicitlyRequestedAfterSuccessfulAuthentication() {
        String originalLegacyPinSetting = CarlosProperties.getInstance().getProperty(MfaManager.MFA_LEGACY_PIN_ENABLE);
        CarlosProperties.getInstance().setProperty(MfaManager.MFA_LEGACY_PIN_ENABLE, "true");
        String username = "remoteUser";
        String password = "validPassword";
        String pin = "1234";
        Security security = pinProtectedSecurity();
        when(securityDao.findByUserName(username)).thenReturn(Collections.singletonList(security));
        when(secUserRoleDao.getUserRoles(security.getProviderNo())).thenReturn(Collections.emptyList());
        when(securityManager.validatePin(pin, security)).thenReturn(true);
        when(securityManager.matchesPassword(password, security.getPassword())).thenReturn(true);
        when(securityManager.isPinHashUpgradeNeeded(security)).thenReturn(true);
        when(securityManager.upgradeSavePinHash(pin, security)).thenReturn(true);

        try {
            LoginCheckLoginBean bean = new LoginCheckLoginBean();
            bean.ini(username, password, pin, "203.0.113.10");

            String[] result = bean.authenticate();

            assertThat(result).isNotNull();
            bean.upgradeValidatedPinIfNeeded();
            verify(securityManager).validatePin(pin, security);
            verify(securityManager).matchesPassword(password, security.getPassword());
            verify(securityManager, never()).validatePassword(any(), same(security));
            verify(securityManager).upgradeSavePinHash(pin, security);
        } finally {
            restoreProperty(MfaManager.MFA_LEGACY_PIN_ENABLE, originalLegacyPinSetting);
        }
    }

    @Test
    @DisplayName("should authenticate remote login when PIN hash validates")
    void shouldAuthenticateRemoteLogin_whenPinHashValidates() {
        String originalLegacyPinSetting = CarlosProperties.getInstance().getProperty(MfaManager.MFA_LEGACY_PIN_ENABLE);
        CarlosProperties.getInstance().setProperty(MfaManager.MFA_LEGACY_PIN_ENABLE, "true");
        String username = "remoteUser";
        String password = "validPassword";
        String pin = "1234";
        Security security = pinProtectedSecurity();
        when(securityDao.findByUserName(username)).thenReturn(Collections.singletonList(security));
        when(secUserRoleDao.getUserRoles(security.getProviderNo())).thenReturn(Collections.emptyList());
        when(securityManager.validatePin(pin, security)).thenReturn(true);
        when(securityManager.matchesPassword(password, security.getPassword())).thenReturn(true);
        // Stored PIN is already a current-strength hash, so nothing should be rewritten.
        when(securityManager.isPinHashUpgradeNeeded(security)).thenReturn(false);

        try {
            LoginCheckLoginBean bean = new LoginCheckLoginBean();
            bean.ini(username, password, pin, "203.0.113.10");

            String[] result = bean.authenticate();

            assertThat(result).isNotNull();
            assertThat(result[0]).isEqualTo(security.getProviderNo());
            verify(securityManager).validatePin(pin, security);
            verify(securityManager).matchesPassword(password, security.getPassword());
            verify(securityManager, never()).validatePassword(any(), same(security));
            verify(securityManager, never()).upgradeSavePinHash(any(), any());
        } finally {
            restoreProperty(MfaManager.MFA_LEGACY_PIN_ENABLE, originalLegacyPinSetting);
        }
    }

    @Test
    @DisplayName("should flag a deferred hash upgrade without writing when a legacy SHA-1 password matches")
    void shouldFlagDeferredUpgradeWithoutDbWrite_whenLegacyShaMatches() {
        String username = "legacyShaUser";
        String password = "validPassword";
        String legacySha = "7267-11149695-127-16-336863-53-84-12179-12519-1289323";
        Security security = unlockedSecurity(legacySha);
        when(securityDao.findByUserName(username)).thenReturn(Collections.singletonList(security));
        when(secUserRoleDao.getUserRoles(security.getProviderNo())).thenReturn(Collections.emptyList());
        when(securityManager.matchesPassword(password, legacySha)).thenReturn(true);

        LoginCheckLogin check = new LoginCheckLogin();
        assertThat(check.isPasswordHashUpgradeNeeded()).isFalse();
        assertThat(check.getVerifiedStoredPassword()).isNull();
        String[] result = check.auth(username, password, "", "203.0.113.5");

        // The bean only reports the upgrade; Login2Action performs it after the remaining
        // eligibility checks, through SecurityDao#upgradePasswordHashIfUnchanged (#6779).
        assertThat(result).isNotNull();
        assertThat(check.isPasswordHashUpgradeNeeded()).isTrue();
        assertThat(check.getVerifiedStoredPassword()).isEqualTo(legacySha);
        verify(securityManager, never()).upgradeSavePasswordHash(any(), any());
        verify(securityManager, never()).upgradeSavePasswordHash(any(), any(), any());
        verify(securityManager, never()).validatePassword(any(), same(security));

        // A current-cost BCrypt hash needs no upgrade.
        String currentBcrypt = PasswordHashHelper.encodePassword(password);
        security.setPassword(currentBcrypt);
        when(securityManager.matchesPassword(password, currentBcrypt)).thenReturn(true);
        LoginCheckLogin currentCheck = new LoginCheckLogin();
        assertThat(currentCheck.auth(username, password, "", "203.0.113.5")).isNotNull();
        assertThat(currentCheck.isPasswordHashUpgradeNeeded()).isFalse();
        assertThat(currentCheck.getVerifiedStoredPassword()).isEqualTo(currentBcrypt);
        assertThat(LoginCheckLoginBean.isCheckedWithoutBcrypt(null)).isTrue();
        Security nullLock = new Security();
        nullLock.setUsingMfa(false);
        nullLock.setBRemotelockset(null);
        assertThat(LoginCheckLoginBean.isPinRequired(nullLock, "203.0.113.5")).isFalse();
    }

    @Test
    @DisplayName("should refuse login and spend the decoy BCrypt when the stored password is null")
    void shouldRefuseAndSpendDecoy_whenStoredPasswordIsNull() {
        String username = "nullPasswordUser";
        String password = "WRONGPASS";
        Security security = unlockedSecurity(null);
        when(securityDao.findByUserName(username)).thenReturn(Collections.singletonList(security));
        when(secUserRoleDao.getUserRoles(security.getProviderNo())).thenReturn(Collections.emptyList());

        LoginCheckLoginBean bean = new LoginCheckLoginBean();
        bean.ini(username, password, "", "203.0.113.5");

        assertThat(bean.authenticate()).isNull();
        assertThat(bean.isPasswordHashUpgradeNeeded()).isFalse();
        verify(securityManager, never()).matchesPassword(any(), any());
        verify(securityManager).validatePassword(eq(password),
                argThat(dummy -> dummy != null
                        && EXPECTED_MISSING_USER_DUMMY_PASSWORD_HASH.equals(dummy.getPassword())));
    }

    private Security unlockedSecurity(String storedPassword) {
        Security security = new Security();
        security.setSecurityNo(4343);
        security.setProviderNo("999998");
        security.setPassword(storedPassword);
        security.setBLocallockset(0);
        security.setBRemotelockset(0);
        security.setBExpireset(0);
        security.setUsingMfa(false);
        return security;
    }

    private Security pinProtectedSecurity() {
        Security security = new Security();
        security.setSecurityNo(4242);
        security.setProviderNo("999998");
        security.setPassword("{bcrypt}$2a$10$abcdefghijklmnopqrstuu7V7GZt1WT0fDfDJW7wZzY8ZzY8ZzY8Z");
        // A structurally valid bcrypt hash, not a placeholder: the stored PIN reaches
        // BCryptPasswordEncoder's parser through the hash-upgrade check, which throws on anything
        // that is tagged {bcrypt} but not actually bcrypt-shaped.
        security.setPin("{bcrypt}$2a$10$N9qo8uLOickgx2ZMRZoMyeIjZAgcfl7p92ldGxad68LJZdL17lhWy");
        security.setBLocallockset(0);
        security.setBRemotelockset(1);
        security.setBExpireset(0);
        security.setUsingMfa(false);
        return security;
    }

    private void restoreProperty(String key, String value) {
        if (value == null) {
            CarlosProperties.getInstance().remove(key);
        } else {
            CarlosProperties.getInstance().setProperty(key, value);
        }
    }
}
