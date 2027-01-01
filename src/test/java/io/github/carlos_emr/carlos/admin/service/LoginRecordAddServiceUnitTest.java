/*
 * SPDX-License-Identifier: GPL-3.0-or-later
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
package io.github.carlos_emr.carlos.admin.service;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.admin.web.LoginRecordCreateForm;
import io.github.carlos_emr.carlos.commn.dao.SecurityDao;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.managers.SecurityManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link LoginRecordAddService}.
 *
 * @since 2027-01-01
 */
@Tag("unit")
@Tag("admin")
@Tag("security")
@Isolated("Temporarily configures clinic password policy")
@DisplayName("LoginRecordAddService")
class LoginRecordAddServiceUnitTest extends CarlosUnitTestBase {

    private final SecurityDao securityDao = mock(SecurityDao.class);
    private final SecurityManager securityManager = mock(SecurityManager.class);
    private final ProviderLoginCreationService loginCreation = mock(ProviderLoginCreationService.class);
    private final LoginRecordAddService service = new LoginRecordAddService(securityDao, securityManager, loginCreation);
    private final LoggedInInfo actor = new LoggedInInfo();
    private final Map<String, String> previousProperties = new HashMap<>();

    @BeforeEach
    void setUp() {
        lenient().when(securityDao.findByProviderNo(anyString())).thenReturn(List.of());
        lenient().when(securityDao.findByUserName(anyString())).thenReturn(List.of());
        lenient().when(loginCreation.isEligibleProvider(actor, "990001")).thenReturn(true);
        lenient().when(loginCreation.assignableRoleNames(actor)).thenReturn(List.of("doctor", "receptionist"));
        lenient().when(securityManager.encodePassword(anyString())).thenReturn("encoded-fake-hash");
        setPolicy("IGNORE_PASSWORD_REQUIREMENTS", "false");
        setPolicy("password_min_length", "8");
        setPolicy("password_min_groups", "3");
        setPolicy("password_group_lower_chars", "abcdefghijklmnopqrstuvwxyz");
        setPolicy("password_group_upper_chars", "ABCDEFGHIJKLMNOPQRSTUVWXYZ");
        setPolicy("password_group_digits", "0123456789");
        setPolicy("password_group_special", "!");
    }

    @AfterEach
    void restorePolicy() {
        CarlosProperties props = CarlosProperties.getInstance();
        previousProperties.forEach((key, value) -> {
            if (value == null) {
                props.remove(key);
            } else {
                props.setProperty(key, value);
            }
        });
    }

    private void setPolicy(String key, String value) {
        CarlosProperties props = CarlosProperties.getInstance();
        previousProperties.putIfAbsent(key, props.getProperty(key));
        props.setProperty(key, value);
    }

    private static LoginRecordCreateForm validForm(String userName, String password, String confirm,
                                                   String providerNo, String roleName, String pin, String enableMfa) {
        return new LoginRecordCreateForm(userName, password, confirm, providerNo, roleName,
                0, "2100-01-01", 1, 1, pin, pin, "0", enableMfa);
    }

    @Test
    void shouldCreateLoginAndAssignRole_whenFormIsValid() {
        LoginRecordAddService.AddResult result = service.addLogin(actor,
                validForm(" fakeuser01 ", "FakePass1!", "FakePass1!", "990001", "doctor", "1234", "0"));

        assertThat(result).isEqualTo(
                new LoginRecordAddService.AddResult("admin.securityaddsecurity.msgAdditionSuccess", "doctor"));
        ArgumentCaptor<Security> saved = ArgumentCaptor.forClass(Security.class);
        verify(loginCreation).createLoginWithRole(eq(actor), saved.capture(), eq("doctor"));
        assertThat(saved.getValue().getUserName()).isEqualTo("fakeuser01");
        assertThat(saved.getValue().getProviderNo()).isEqualTo("990001");
        assertThat(saved.getValue().getPassword()).isEqualTo("encoded-fake-hash");
    }

    @Test
    void shouldClearLockFlags_whenMfaIsEnabled() {
        service.addLogin(actor,
                validForm("fakemfa01", "FakePass1!", "FakePass1!", "990001", "doctor", "", "1"));

        ArgumentCaptor<Security> saved = ArgumentCaptor.forClass(Security.class);
        verify(loginCreation).createLoginWithRole(eq(actor), saved.capture(), eq("doctor"));
        assertThat(saved.getValue().isUsingMfa()).isTrue();
        assertThat(saved.getValue().getBLocallockset()).isZero();
        assertThat(saved.getValue().getBRemotelockset()).isZero();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "bad name!", "a123456789012345678901234567890"})
    void shouldReject_whenUserNameIsInvalid(String userName) {
        LoginRecordAddService.AddResult result = service.addLogin(actor,
                validForm(userName, "FakePass1!", "FakePass1!", "990001", "doctor", "", "0"));

        assertThat(result.messageKey()).isEqualTo("admin.securityaddsecurity.msgUserNameInvalid");
        assertThat(result.assignedRole()).isNull();
        verify(loginCreation, never()).createLoginWithRole(any(), any(), any());
    }

    @Test
    void shouldReject_whenProviderAlreadyHasLogin() {
        when(securityDao.findByProviderNo("990001")).thenReturn(List.of(new Security()));

        LoginRecordAddService.AddResult result = service.addLogin(actor,
                validForm("fakeuser01", "FakePass1!", "FakePass1!", "990001", "doctor", "", "0"));

        assertThat(result.messageKey()).isEqualTo("admin.securityaddsecurity.msgLoginAlreadyExistsForProvider");
        verify(loginCreation, never()).createLoginWithRole(any(), any(), any());
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"admin", "unknown"})
    void shouldReject_whenRoleIsNotAssignable(String role) {
        LoginRecordAddService.AddResult result = service.addLogin(actor,
                validForm("fakeuser01", "FakePass1!", "FakePass1!", "990001", role, "", "0"));

        assertThat(result.messageKey()).isEqualTo("admin.securityaddsecurity.msgRoleInvalid");
        verify(loginCreation, never()).createLoginWithRole(any(), any(), any());
    }

    @Test
    void shouldReportRoleInvalid_whenRoleDisappearsBeforeWrite() {
        doThrow(new ProviderLoginCreationService.UnknownRoleException())
                .when(loginCreation).createLoginWithRole(any(), any(), any());

        LoginRecordAddService.AddResult result = service.addLogin(actor,
                validForm("fakeuser01", "FakePass1!", "FakePass1!", "990001", "doctor", "", "0"));

        assertThat(result).isEqualTo(
                new LoginRecordAddService.AddResult("admin.securityaddsecurity.msgRoleInvalid", null));
    }

    @Test
    void shouldRedactCredentials_whenFormIsConvertedToString() {
        LoginRecordCreateForm form = validForm(
                "fakeuser01", "FAKE-secret-pass", "FAKE-secret-pass", "990001", "doctor", "9876", "0");

        assertThat(form.toString()).doesNotContain("FAKE-secret-pass", "9876");
    }
}
