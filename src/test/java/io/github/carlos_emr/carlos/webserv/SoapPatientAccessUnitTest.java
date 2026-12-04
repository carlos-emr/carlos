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

package io.github.carlos_emr.carlos.webserv;

import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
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
    void shouldUseReadOnlyPolicyAndChartAccess_oncePerPatientInAFeed() {
        SecurityInfoManager policy = mock(SecurityInfoManager.class);
        LoggedInInfo caller = mock(LoggedInInfo.class);
        when(policy.hasPrivilegeReadOnly(caller, "_rx", "r", "11")).thenReturn(true);
        when(policy.hasPrivilegeReadOnly(caller, "_rx", "r", "12")).thenReturn(true);
        when(policy.isAllowedAccessToPatientRecord(caller, 12)).thenReturn(true);

        var visible = SoapPatientAccess.<Integer>patientRows(policy, caller, "_rx", id -> id);

        assertThat(List.of(11, 11, 12, 12, 0).stream().filter(visible).toList()).containsExactly(12, 12);
        verify(policy).hasPrivilegeReadOnly(caller, "_rx", "r", "11");
        verify(policy).isAllowedAccessToPatientRecord(caller, 11);
        verify(policy).isAllowedAccessToPatientRecord(caller, 12);
    }

    @Test
    void shouldAdvanceBeyondBlockedPage_whenCursorIsInclusive() {
        List<Date> calls = new ArrayList<>();

        List<Date> rows = SoapPatientAccess.readablePage(new Date(0), true, 3, (after, limit) -> {
            calls.add(after);
            return after.getTime() == 0 ? List.of(new Date(3), new Date(5)) : List.of(new Date(9));
        }, row -> row.getTime() > 6, row -> row);

        assertThat(calls).containsExactly(new Date(0), new Date(6));
        assertThat(rows).containsExactly(new Date(9));
    }

    @Test
    void shouldStopAfterBoundedWork_whenEveryPageIsBlocked() {
        List<Date> calls = new ArrayList<>();

        List<Date> rows = SoapPatientAccess.readablePage(new Date(0), false, 1, (after, limit) -> {
            calls.add(after);
            return List.of(new Date(after.getTime() + 1));
        }, row -> false, row -> row);

        assertThat(rows).isEmpty();
        assertThat(calls).hasSize(SoapPatientAccess.MAX_BLOCKED_PAGES);
    }
}
