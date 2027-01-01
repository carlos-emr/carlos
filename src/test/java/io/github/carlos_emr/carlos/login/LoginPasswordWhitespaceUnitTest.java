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
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.PMmodule.dao.SecUserRoleDao;
import io.github.carlos_emr.carlos.commn.dao.SecurityDao;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.managers.SecurityManager;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.password.PasswordHashHelper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Collections;
import java.util.Date;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.*;

/**
 * Exercises the real password encoders and migration with a mocked account store.
 * @since 2026-10-05
 */
@Tag("unit")
@Tag("security")
@DisplayName("Login password whitespace")
class LoginPasswordWhitespaceUnitTest extends CarlosUnitTestBase {
    // Synthetic historical fixtures: signed-byte SHA-1 of the literal / transformed value.
    private static final String RAW = " Legacy1!  X ";
    private static final String RAW_SHA = "7267-11149695-127-16-336863-53-84-12179-12519-1289323";
    private static final String TRANSFORMED_SHA = "-51-96-92-5847585-113118-44-100112-8974-1940754051-124";
    private SecurityDao dao;
    private SecurityManager manager;
    private ProviderDao providerDao;
    private SecUserRoleDao roles;
    private Security account;

    @BeforeEach
    void setUp() {
        dao = mock(SecurityDao.class);
        manager = spy(new SecurityManager());
        ReflectionTestUtils.setField(manager, "securityDao", dao);
        providerDao = mock(ProviderDao.class);
        roles = mock(SecUserRoleDao.class);
        when(roles.getUserRoles("999998")).thenReturn(Collections.emptyList());
        account = new Security();
        account.setId(42);
        account.setProviderNo("999998");
        account.setBLocallockset(0);
        account.setBRemotelockset(0);
        account.setBExpireset(0);
        when(dao.findByUserName("whitespaceFixture")).thenReturn(Collections.singletonList(account));
        when(dao.upgradePasswordHashIfUnchanged(eq(42), anyString(), anyString(), any(Date.class))).thenReturn(1);
    }

    private String[] login(String value) {
        LoginCheckLoginBean bean = new LoginCheckLoginBean(manager, dao, providerDao, roles);
        bean.ini("whitespaceFixture", value, "", "127.0.0.1");
        return bean.authenticate();
    }

    @ParameterizedTest
    @ValueSource(strings = {"Leading1! ", " Leading1!", "Middle1! X", "Many1!  X", " Both1!  X ", "Tabs1!\tX", "Unicode1!\u00a0X", "Ordinary1!"})
    void shouldAuthenticateExactNewPassword_withoutChangingItsHash(String raw) {
        String hash = PasswordHashHelper.encodePassword(raw);
        account.setPassword(hash);
        LoginCheckLoginBean bean = new LoginCheckLoginBean(manager, dao, providerDao, roles);
        bean.ini("whitespaceFixture", raw, "", "127.0.0.1");
        assertThat(bean.authenticate()).hasSize(7);
        assertThat(bean.isPasswordHashUpgradeNeeded()).isFalse();
        assertThat(account.getPassword()).isEqualTo(hash);
        verify(dao, never()).merge(any(Security.class));
        verify(dao, never()).upgradePasswordHashIfUnchanged(any(), any(), any(), any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"plaintext", "sha", "bcrypt"})
    void shouldMigrateHistoricalSpaceTransformation_toTheExactEnteredValue(String format) {
        String transformed = RAW.replace(' ', '\b');
        String stored = switch (format) {
            case "plaintext" -> transformed;
            case "sha" -> TRANSFORMED_SHA;
            default -> PasswordHashHelper.encodePassword(transformed);
        };
        account.setPassword(stored);

        // #6779: authenticate() must verify without mutating the DB, flagging deferred upgrade.
        LoginCheckLoginBean first = new LoginCheckLoginBean(manager, dao, providerDao, roles);
        first.ini("whitespaceFixture", RAW, "", "127.0.0.1");
        assertThat(first.authenticate()).hasSize(7);
        assertThat(first.isPasswordHashUpgradeNeeded()).isTrue();
        assertThat(account.getPassword()).isEqualTo(stored);
        verify(dao, never()).merge(any(Security.class));
        verify(dao, never()).upgradePasswordHashIfUnchanged(any(), any(), any(), any());

        // Post-eligibility deferred upgrade (invoked by Login2Action) uses conditional UPDATE.
        assertThat(manager.upgradeSavePasswordHash(RAW, account)).isTrue();
        assertThat(account.getPassword()).startsWith("{bcrypt}");
        assertThat(PasswordHashHelper.matches(RAW, account.getPassword())).isTrue();
        assertThat(PasswordHashHelper.matches(transformed, account.getPassword())).isFalse();
        verify(dao).upgradePasswordHashIfUnchanged(eq(42), eq(stored), eq(account.getPassword()), any(Date.class));
        verify(dao, never()).merge(any(Security.class));

        String migratedHash = account.getPassword();
        LoginCheckLoginBean second = new LoginCheckLoginBean(manager, dao, providerDao, roles);
        second.ini("whitespaceFixture", RAW, "", "127.0.0.1");
        assertThat(second.authenticate()).hasSize(7);
        assertThat(second.isPasswordHashUpgradeNeeded()).isFalse();
        assertThat(login(transformed)).isNull();
        assertThat(account.getPassword()).isEqualTo(migratedHash);
    }

    @ParameterizedTest
    @ValueSource(strings = {"plaintext", "sha"})
    void shouldMigrateLiteralLegacySpaces_withoutTransformingThem(String format) {
        String stored = "sha".equals(format) ? RAW_SHA : RAW;
        account.setPassword(stored);
        LoginCheckLoginBean bean = new LoginCheckLoginBean(manager, dao, providerDao, roles);
        bean.ini("whitespaceFixture", RAW, "", "127.0.0.1");
        assertThat(bean.authenticate()).hasSize(7);
        assertThat(bean.isPasswordHashUpgradeNeeded()).isTrue();
        assertThat(account.getPassword()).isEqualTo(stored);
        verify(dao, never()).upgradePasswordHashIfUnchanged(any(), any(), any(), any());

        assertThat(manager.upgradeSavePasswordHash(RAW, account)).isTrue();
        assertThat(PasswordHashHelper.matches(RAW, account.getPassword())).isTrue();
        verify(dao).upgradePasswordHashIfUnchanged(eq(42), eq(stored), eq(account.getPassword()), any(Date.class));
    }

    @ParameterizedTest
    @ValueSource(strings = {"Legacy1!  X", " Legacy1!  X", " Legacy1! X ", " Legacy1!  Y "})
    void shouldRejectTrimmedCollapsedAndIncorrectPasswords_withoutMutation(String wrong) {
        String hash = PasswordHashHelper.encodePassword(RAW);
        account.setPassword(hash);
        assertThat(login(wrong)).isNull();
        assertThat(account.getPassword()).isEqualTo(hash);
        verify(dao, never()).merge(any(Security.class));
    }

    @ParameterizedTest
    @ValueSource(strings = {"missing", "plaintext", "bcrypt"})
    void shouldPerformTwoEncoderChecks_forFailedSpacePasswords(String kind) {
        if ("missing".equals(kind)) {
            when(dao.findByUserName("whitespaceFixture")).thenReturn(Collections.emptyList());
        } else {
            account.setPassword("plaintext".equals(kind) ? "different" : PasswordHashHelper.encodePassword("different"));
        }
        assertThat(login(RAW)).isNull();
        verify(manager, times(2)).matchesPassword(any(), anyString());
        verify(dao, never()).merge(any(Security.class));
    }

    /**
     * An unprefixed SHA-1 hash (an OSCAR 19 import keeps one until its first sign-in) is checked
     * without BCrypt, so a refused password spends the decoy's BCrypt checks, as many as a missing
     * account spends: one, and a second for the historical form of a password with a space. The
     * account's own hash is not BCrypt, so every BCrypt check here is the decoy's.
     */
    @ParameterizedTest
    @CsvSource({"Different1!X,1", "' Different1!  X ',2"})
    void shouldSpendTheDecoyChecks_whenALegacyShaHashRefusesThePassword(String wrong, int bcryptChecks) {
        account.setPassword(RAW_SHA);
        assertThat(login(wrong)).isNull();
        verify(manager, times(bcryptChecks)).matchesPassword(any(),
                argThat(hash -> hash != null && hash.startsWith("{bcrypt}")));
        assertThat(account.getPassword()).isEqualTo(RAW_SHA);
        verify(dao, never()).merge(any(Security.class));
    }

    @Test
    void shouldReportExpiry_withoutCompatibilityMigration() {
        String hash = PasswordHashHelper.encodePassword(RAW.replace(' ', '\b'));
        account.setPassword(hash);
        account.setBExpireset(1);
        account.setDateExpiredate(new Date(0));
        // The expiry is told only for the right password, here matched by the historical
        // space-to-backspace form; an expired account's hash is never upgraded.
        assertThat(login(RAW)).containsExactly("expired");
        assertThat(account.getPassword()).isEqualTo(hash);
        verify(manager, never()).upgradeSavePasswordHash(any(), any());
        verify(dao, never()).merge(any(Security.class));
    }

    @Test
    void shouldSignIn_whenTheHistoricalSpaceHashCannotBeUpgraded() {
        String hash = PasswordHashHelper.encodePassword(RAW.replace(' ', '\b'));
        account.setPassword(hash);
        when(dao.upgradePasswordHashIfUnchanged(eq(42), eq(hash), anyString(), any(Date.class))).thenReturn(0);
        // Authentication succeeds and requests deferred upgrade; when the conditional UPDATE sees
        // a concurrent change (0 rows updated), upgradeSavePasswordHash returns false and leaves
        // the historical hash untouched without aborting sign-in.
        LoginCheckLoginBean bean = new LoginCheckLoginBean(manager, dao, providerDao, roles);
        bean.ini("whitespaceFixture", RAW, "", "127.0.0.1");
        assertThat(bean.authenticate()).hasSize(7);
        assertThat(bean.isPasswordHashUpgradeNeeded()).isTrue();
        try (LogCapture logs = LogCapture.forLogger(SecurityManager.class)) {
            assertThat(manager.upgradeSavePasswordHash(RAW, account)).isFalse();
            assertThat(logs.messages()).anyMatch(m -> m.contains("Skipped password hash upgrade"));
        }
        assertThat(account.getPassword()).isEqualTo(hash);
        verify(dao, never()).merge(any(Security.class));
    }

    @Test
    void shouldRefuseExpiredAccount_asAWrongPassword() {
        String hash = PasswordHashHelper.encodePassword("different");
        account.setPassword(hash);
        account.setBExpireset(1);
        account.setDateExpiredate(new Date(0));
        assertThat(login(RAW)).isNull();
        assertThat(account.getPassword()).isEqualTo(hash);
        verify(manager, never()).upgradeSavePasswordHash(any(), any());
        verify(dao, never()).merge(any(Security.class));
    }

    @Test
    void shouldRejectMissingRequiredPin_beforeCompatibilityMigration() {
        String hash = PasswordHashHelper.encodePassword(RAW.replace(' ', '\b'));
        account.setPassword(hash);
        account.setBRemotelockset(1);
        account.setPin("1234");
        CarlosProperties properties = mock(CarlosProperties.class);
        when(properties.getProperty("mfa.legacy.pin.enable", "true")).thenReturn("true");
        try (MockedStatic<CarlosProperties> settings = mockStatic(CarlosProperties.class)) {
            settings.when(CarlosProperties::getInstance).thenReturn(properties);
            LoginCheckLoginBean bean = spy(new LoginCheckLoginBean(manager, dao, providerDao, roles));
            doReturn(true).when(bean).isWAN();
            bean.ini("whitespaceFixture", RAW, "", "127.0.0.1");
            assertThat(bean.authenticate()).isNull();
        }
        verifyAccountHashUntouched(hash);
        verify(dao, never()).merge(any(Security.class));
    }

    private void verifyAccountHashUntouched(String hash) {
        verify(manager, never()).validatePassword(any(), same(account));
        verify(manager, never()).matchesPassword(any(), eq(hash));
        verify(manager, never()).upgradeSavePasswordHash(any(), any());
    }
}
