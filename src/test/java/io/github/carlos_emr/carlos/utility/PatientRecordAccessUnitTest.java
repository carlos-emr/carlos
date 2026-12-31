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
package io.github.carlos_emr.carlos.utility;

import static org.assertj.core.api.Assertions.assertThat;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link PatientRecordAccess#require} verifying strict canonical positive
 * demographic ID validation before privilege and patient-record lockout evaluation.
 *
 * @since 2026-12-05
 */
@DisplayName("PatientRecordAccess Canonical ID and Lockout Tests")
@Tag("unit")
@Tag("fast")
@Tag("security")
class PatientRecordAccessUnitTest {

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {
            " ", "0", "-1", "00123", "+123", " 123", "123 ",
            "42,_demographic", "2147483648", "abc", "\u0661\u0662\u0663"
    })
    @DisplayName("should reject non-canonical patient identifiers before calling SecurityInfoManager")
    void shouldRejectNonCanonicalPatientId_beforePrivilegeLookup(String patient) {
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        LoggedInInfo login = mock(LoggedInInfo.class);

        assertThatThrownBy(() -> PatientRecordAccess.require(security, login, patient, "_demographic", "r"))
                .isInstanceOf(NumberFormatException.class);
        verifyNoInteractions(security);
    }

    @Test
    @DisplayName("should throw SecurityException when login is null")
    void shouldThrowSecurityException_whenLoginIsNull() {
        SecurityInfoManager security = mock(SecurityInfoManager.class);

        assertThatThrownBy(() -> PatientRecordAccess.require(security, null, "123", "_eChart", "r"))
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_eChart)");
        verifyNoInteractions(security);
    }

    @Test
    @DisplayName("should require both privilege and patient record access for canonical ID")
    void shouldRequirePrivilegeAndPatientRecordAccess_forCanonicalId() {
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        LoggedInInfo login = mock(LoggedInInfo.class);
        when(security.hasPrivilege(login, "_eChart", "r", "123")).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(login, 123)).thenReturn(true);

        assertThatCode(() -> PatientRecordAccess.require(security, login, "123", "_eChart", "r"))
                .doesNotThrowAnyException();

        verify(security).hasPrivilege(login, "_eChart", "r", "123");
        verify(security).isAllowedAccessToPatientRecord(login, 123);
    }

    @Test
    @DisplayName("should deny when patient record access is locked out")
    void shouldDenyAccess_whenPatientRecordIsLockedOut() {
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        LoggedInInfo login = mock(LoggedInInfo.class);
        when(security.hasPrivilege(login, "_demographic", "r", "123")).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(login, 123)).thenReturn(false);

        assertThatThrownBy(() -> PatientRecordAccess.require(security, login, "123", "_demographic", "r"))
                .isInstanceOf(SecurityException.class)
                .hasMessage("Patient record access denied");
    }

    @Test
    @DisplayName("should enforce canonical patient access or general privilege in requireCanonicalOrGeneral")
    void shouldEnforceRequireCanonicalOrGeneral_forCanonicalAliasAndGeneralPaths() {
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        LoggedInInfo login = mock(LoggedInInfo.class);
        when(security.hasPrivilege(login, "_form", "r", "123")).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(login, 123)).thenReturn(true);
        when(security.hasPrivilege(login, "_form", "r", null)).thenReturn(false).thenReturn(true);

        assertThatCode(() -> PatientRecordAccess.requireCanonicalOrGeneral(security, login, "123", "_form", "r"))
                .doesNotThrowAnyException();
        assertThatThrownBy(() -> PatientRecordAccess.requireCanonicalOrGeneral(security, login, "00123", "_form", "r"))
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_form)");
        assertThatThrownBy(() -> PatientRecordAccess.requireCanonicalOrGeneral(security, login, null, "_form", "r"))
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_form)");
        assertThatCode(() -> PatientRecordAccess.requireCanonicalOrGeneral(security, login, "", "_form", "r"))
                .doesNotThrowAnyException();
    }

    @Test
    void shouldBatchBothLockoutObjects_whenFilteringRepeatedPatientIds() {
        var security = mock(SecurityInfoManager.class);
        var actor = mock(LoggedInInfo.class);
        var snapshot = mock(SecurityInfoManager.PrivilegeSnapshot.class);
        when(security.readOnlySnapshot(actor, List.of("_demographic$1", "_eChart$1", "_demographic$2", "_eChart$2")))
                .thenReturn(snapshot);
        when(snapshot.isAllowedAccessToPatientRecord(1)).thenReturn(true);

        assertThat(PatientRecordAccess.unlockedPatients(security, actor, List.of(1, 2, 1, 0, -1)))
                .containsExactly(1);
        verify(snapshot).isAllowedAccessToPatientRecord(1);
        verify(snapshot).isAllowedAccessToPatientRecord(2);
    }
}
