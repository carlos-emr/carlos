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

package io.github.carlos_emr.carlos.webserv;

import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** Patient decisions used by SOAP single-record operations and feeds. */
@Tag("unit")
class SoapPatientAccessUnitTest {
    @Test
    void shouldDenyBeforePolicyLookup_whenPatientIsUnspecified() {
        SecurityInfoManager policy = mock(SecurityInfoManager.class);
        LoggedInInfo caller = mock(LoggedInInfo.class);

        assertThat(SoapPatientAccess.allowed(policy, caller, "_rx", "r", null, false)).isFalse();
        assertThat(SoapPatientAccess.allowed(policy, caller, "_rx", "r", 0, false)).isFalse();
        assertThat(SoapPatientAccess.allowed(policy, null, "_rx", "r", 12, false)).isFalse();
        verifyNoInteractions(policy);
    }

    @Test
    void shouldDeclineRecordScopeWithoutCallingPolicy_whenIdentityOrPatientIsMissing() {
        SecurityInfoManager policy = mock(SecurityInfoManager.class);
        LoggedInInfo caller = mock(LoggedInInfo.class);

        assertThat(SoapPatientAccess.allowsRecordRead(policy, caller, "_rx", "r", null)).isFalse();
        assertThat(SoapPatientAccess.allowsRecordRead(policy, caller, "_rx", "r", 0)).isFalse();
        assertThat(SoapPatientAccess.allowsRecordRead(policy, null, "_rx", "r", 12)).isFalse();
        verifyNoInteractions(policy);
    }

    @Test
    void shouldRequireChartAccessForARecord_whenTheCallerHasTheModuleRight() {
        SecurityInfoManager policy = mock(SecurityInfoManager.class);
        LoggedInInfo caller = mock(LoggedInInfo.class);
        when(policy.hasPrivilegeOrThrow(caller, "_rx", "r", "12")).thenReturn(true);
        when(policy.isAllowedAccessToPatientRecord(caller, 12)).thenReturn(false);

        assertThat(SoapPatientAccess.allowsRecordRead(policy, caller, "_rx", "r", 12)).isFalse();

        verify(policy).isAllowedAccessToPatientRecord(caller, 12);
    }

    @Test
    void shouldUseReadOnlyPolicyAndChartAccess_oncePerPatientInAFeed() {
        SecurityInfoManager policy = mock(SecurityInfoManager.class);
        LoggedInInfo caller = mock(LoggedInInfo.class);
        when(policy.hasPrivilegeReadOnlyOrThrow(caller, "_rx", "r", "11")).thenReturn(true);
        when(policy.hasPrivilegeReadOnlyOrThrow(caller, "_rx", "r", "12")).thenReturn(true);
        when(policy.isAllowedAccessToPatientRecord(caller, 12)).thenReturn(true);

        var visible = SoapPatientAccess.<Integer>patientRows(policy, caller, "_rx", id -> id);

        assertThat(List.of(11, 11, 12, 12, 0).stream().filter(visible).toList()).containsExactly(12, 12);
        verify(policy).hasPrivilegeReadOnlyOrThrow(caller, "_rx", "r", "11");
        verify(policy).isAllowedAccessToPatientRecord(caller, 11);
        verify(policy).isAllowedAccessToPatientRecord(caller, 12);
    }

    @Test
    void shouldFaultTheFeed_whenThePolicyCannotBeRead() {
        SecurityInfoManager policy = mock(SecurityInfoManager.class);
        LoggedInInfo caller = mock(LoggedInInfo.class);
        when(policy.hasPrivilegeReadOnlyOrThrow(caller, "_rx", "r", "11"))
                .thenThrow(new IllegalStateException("Private database diagnostic"));
        var readable = SoapPatientAccess.<Integer>patientRows(policy, caller, "_rx", id -> id);

        assertThatThrownBy(() -> readable.test(11))
                .isInstanceOf(jakarta.xml.ws.soap.SOAPFaultException.class)
                .hasMessage("Patient access could not be verified");
        verify(policy, org.mockito.Mockito.never()).isAllowedAccessToPatientRecord(caller, 11);
    }
}
