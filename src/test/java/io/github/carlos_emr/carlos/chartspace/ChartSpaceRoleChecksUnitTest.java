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
package io.github.carlos_emr.carlos.chartspace;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.model.security.Secuserrole;
import io.github.carlos_emr.carlos.util.OscarRoleObjectPrivilege;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import java.util.List;
import java.util.Properties;
import java.util.Vector;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

/**
 * Unit tests for {@link ChartSpaceRoleChecks#legacy} (#4349) on release/2026.08: the checks run the
 * legacy code's own rules, which read the login's live active roles and fail closed where a
 * security object has rules (#6958). Only the stored privilege rows are supplied; the rest of
 * {@link OscarRoleObjectPrivilege} runs for real.
 *
 * @since 2026-12-10
 */
@Tag("unit")
@Tag("chartspace")
@DisplayName("ChartSpace legacy role checks")
class ChartSpaceRoleChecksUnitTest {

    private LoggedInInfo login;
    private SecurityInfoManager security;
    private ChartSpaceRoleChecks checks;
    private MockedStatic<OscarRoleObjectPrivilege> rows;

    @BeforeEach
    void setUp() {
        login = mock(LoggedInInfo.class);
        when(login.getLoggedInProviderNo()).thenReturn("999998");
        security = mock(SecurityInfoManager.class);
        Secuserrole doctor = new Secuserrole();
        doctor.setRoleName("doctor");
        when(security.getRoles(login)).thenReturn(List.of(doctor));
        checks = ChartSpaceRoleChecks.legacy(security);
        rows = mockStatic(OscarRoleObjectPrivilege.class, CALLS_REAL_METHODS);
        // No stored rules unless a test adds them.
        rows.when(() -> OscarRoleObjectPrivilege.getPrivilegeRows(anyString())).thenReturn(List.of());
    }

    @AfterEach
    void tearDown() {
        rows.close();
    }

    @Test
    @DisplayName("should show a navbar box whose module has no rules, as the legacy page does")
    void shouldShowBox_whenModuleHasNoRules() {
        assertThat(checks.canReadNavbarModule(login, "_allergies", 2)).isTrue();
        verify(security, never()).hasPrivilege(login, "_allergies", "r", "2");
    }

    @Test
    @DisplayName("should enforce a module's rules through SecurityInfoManager once it has any")
    void shouldEnforceModuleRules_whenConfigured() {
        rows.when(() -> OscarRoleObjectPrivilege.getPrivilegeRows("_allergies"))
                .thenReturn(List.of(new OscarRoleObjectPrivilege.PrivilegeRow("_allergies", "doctor", "o", 0)));

        assertThat(checks.canReadNavbarModule(login, "_allergies", 2)).isFalse();

        when(security.hasPrivilege(login, "_allergies", "r", "2")).thenReturn(true);
        assertThat(checks.canReadNavbarModule(login, "_allergies", 2)).isTrue();
    }

    @Test
    @DisplayName("should hide a navbar box when a rule for this patient applies to the login")
    void shouldHideBox_whenPatientRuleAppliesToLogin() {
        rows.when(() -> OscarRoleObjectPrivilege.getPrivilegeRows("_allergies$2"))
                .thenReturn(List.of(new OscarRoleObjectPrivilege.PrivilegeRow("_allergies$2", "doctor", "o", 0)));

        assertThat(checks.canReadNavbarModule(login, "_allergies", 2)).isFalse();
    }

    @Test
    @DisplayName("should refuse a history box's notes without _casemgmt.notes read")
    void shouldRefuseIssueNotes_withoutNotesRead() {
        assertThat(checks.canReadIssueNotes(login, "SocHistory", 2)).isFalse();
    }

    @Test
    @DisplayName("should allow an issue without a section privilege on _casemgmt.notes read alone")
    void shouldAllowIssueNotes_withNotesReadAndNoSection() {
        when(security.hasPrivilege(login, "_casemgmt.notes", "r", "2")).thenReturn(true);

        assertThat(checks.canReadIssueNotes(login, "SocHistory", 2)).isTrue();
    }

    @Test
    @DisplayName("should also need the section's _newCasemgmt read for the four sections that have one")
    void shouldNeedSectionRead_forRiskFactors() {
        when(security.hasPrivilege(login, "_casemgmt.notes", "r", "2")).thenReturn(true);

        assertThat(checks.canReadIssueNotes(login, "RiskFactors", 2)).isFalse();

        when(security.hasPrivilege(login, "_newCasemgmt.riskFactors", "r", "2")).thenReturn(true);
        assertThat(checks.canReadIssueNotes(login, "RiskFactors", 2)).isTrue();
    }

    @Test
    @DisplayName("should enforce an issue's own rules once it has any")
    void shouldEnforceIssueOverride_whenConfigured() {
        when(security.hasPrivilege(login, "_casemgmt.notes", "r", "2")).thenReturn(true);
        rows.when(() -> OscarRoleObjectPrivilege.getPrivilegeRows("_SocHistory"))
                .thenReturn(List.of(new OscarRoleObjectPrivilege.PrivilegeRow("_SocHistory", "doctor", "o", 0)));

        assertThat(checks.canReadIssueNotes(login, "SocHistory", 2)).isFalse();
    }

    @Test
    @DisplayName("should check an eForm role type with the provider number and live active roles")
    void shouldCheckEFormRole_withLiveRoles() {
        Vector<Object> rights = new Vector<>(List.of(new Properties(), new Vector<String>()));
        rows.when(() -> OscarRoleObjectPrivilege.getPrivilegeProp("_eform.FAKE_ROLE")).thenReturn(rights);
        rows.when(() -> OscarRoleObjectPrivilege.checkPrivilege("999998", List.of("doctor"), rights,
                SecurityInfoManager.READ)).thenReturn(true);

        assertThat(checks.canSeeEFormRole(login, "FAKE_ROLE")).isTrue();
    }

    @Test
    @DisplayName("should hide an eForm role type that has no rules, as the legacy lists do")
    void shouldHideEFormRole_whenItHasNoRules() {
        rows.when(() -> OscarRoleObjectPrivilege.getPrivilegeProp("_eform.FAKE_ROLE"))
                .thenReturn(new Vector<>(List.of(new Properties(), new Vector<String>())));

        assertThat(checks.canSeeEFormRole(login, "FAKE_ROLE")).isFalse();
    }

    @Test
    @DisplayName("should hide every role-restricted eForm from a login without a provider number")
    void shouldHideEFormRole_withoutProviderNumber() {
        when(login.getLoggedInProviderNo()).thenReturn(" ");

        assertThat(checks.canSeeEFormRole(login, "FAKE_ROLE")).isFalse();
    }
}
