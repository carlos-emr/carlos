/**
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
package io.github.carlos_emr.carlos.admin.service;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import io.github.carlos_emr.carlos.admin.service.ProviderPrivilegeService.Outcome;
import io.github.carlos_emr.carlos.admin.service.ProviderPrivilegeService.PrivilegeGrant;
import io.github.carlos_emr.carlos.admin.service.ProviderPrivilegeService.PrivilegeRow;
import io.github.carlos_emr.carlos.PMmodule.dao.SecUserRoleDao;
import io.github.carlos_emr.carlos.PMmodule.model.SecUserRole;
import io.github.carlos_emr.carlos.commn.dao.RecycleBinDao;
import io.github.carlos_emr.carlos.commn.dao.SecObjPrivilegeDao;
import io.github.carlos_emr.carlos.commn.dao.SecRoleDao;
import io.github.carlos_emr.carlos.commn.model.RecycleBin;
import io.github.carlos_emr.carlos.commn.model.SecObjPrivilege;
import io.github.carlos_emr.carlos.commn.model.SecObjPrivilegePrimaryKey;
import io.github.carlos_emr.carlos.commn.model.SecRole;
import io.github.carlos_emr.carlos.integration.smart.service.SmartGrantRevocationCollaborator;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Security and workflow unit tests for {@link ProviderPrivilegeService} (AUTH20-CRIT-02 / #6602).
 *
 * @since 2026-12-06
 */
@Tag("unit")
@Tag("service")
@Tag("security")
@Tag("admin")
@DisplayName("ProviderPrivilegeService security")
class ProviderPrivilegeServiceUnitTest extends CarlosUnitTestBase {

    private SecObjPrivilegeDao secObjPrivilegeDao;
    private SecRoleDao secRoleDao;
    private RecycleBinDao recycleBinDao;
    private UserAdminTargetValidator targetValidator;
    private SecUserRoleDao roleAssignments;
    private SmartGrantRevocationCollaborator smartRevocation;
    private LoggedInInfo actor;
    private ProviderPrivilegeService service;

    @BeforeEach
    void setUp() {
        secObjPrivilegeDao = mock(SecObjPrivilegeDao.class);
        secRoleDao = mock(SecRoleDao.class);
        recycleBinDao = mock(RecycleBinDao.class);
        targetValidator = mock(UserAdminTargetValidator.class);
        actor = mock(LoggedInInfo.class);
        when(actor.getLoggedInProviderNo()).thenReturn("999998");

        roleAssignments = mock(SecUserRoleDao.class);
        smartRevocation = mock(SmartGrantRevocationCollaborator.class);
        service = new ProviderPrivilegeService(secObjPrivilegeDao, secRoleDao, recycleBinDao, targetValidator,
                roleAssignments, smartRevocation);
    }

    @Test
    @DisplayName("should refuse a delegated _admin.userAdmin w caller who grants _admin")
    void shouldRefuseDelegatedUserAdmin_whenGrantingAdminPrivilege() {
        when(targetValidator.isFullAdmin(actor)).thenReturn(false);

        assertThatThrownBy(() -> service.addPrivileges(actor, "doctor", List.of(new PrivilegeGrant("_admin", "x", "0")),
                "192.0.2.50"))
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_admin)");
        verifyNoInteractions(secObjPrivilegeDao, recycleBinDao);
    }

    @Test
    @DisplayName("should refuse a delegated _admin.userAdmin w caller who changes the rights of the admin role")
    void shouldRefuseDelegatedUserAdmin_whenUpdatingAdminRolePrivilege() {
        when(targetValidator.isFullAdmin(actor)).thenReturn(false);

        assertThatThrownBy(() -> service.updatePrivilege(actor, "admin", "_admin", "x", "0", "192.0.2.50"))
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_admin)");
        assertThatThrownBy(() -> service.deletePrivilege(actor, "admin", "_admin", "192.0.2.50"))
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_admin)");
        verifyNoInteractions(secObjPrivilegeDao, recycleBinDao);
    }

    @Test
    @DisplayName("should refuse non-super-admin deleting _site_access_privacy or _team_access_privacy")
    void shouldRefuseNonSuperAdmin_whenDeletingSiteAccessPrivacy() {
        when(targetValidator.isFullAdmin(actor)).thenReturn(true);
        when(targetValidator.isSuperAdmin(actor)).thenReturn(false);
        when(targetValidator.isProtectedSecurityObject("_site_access_privacy")).thenReturn(true);

        assertThatThrownBy(() -> service.deletePrivilege(
                actor, "doctor", "_site_access_privacy", "192.0.2.50"))
                .isInstanceOf(SecurityException.class)
                .hasMessage(UserAdminTargetValidator.OUT_OF_SCOPE);
        verifyNoInteractions(secObjPrivilegeDao, recycleBinDao);
    }

    @Test
    @DisplayName("should refuse non-super-admin mutating privilege above their own ceiling")
    void shouldRefuseNonSuperAdmin_whenExceedingPrivilegeCeiling() {
        when(targetValidator.isFullAdmin(actor)).thenReturn(true);
        when(targetValidator.isSuperAdmin(actor)).thenReturn(false);
        when(targetValidator.isPrivilegedRoleGroup("doctor")).thenReturn(false);
        when(targetValidator.isProtectedSecurityObject("_demographic")).thenReturn(false);
        when(secRoleDao.findByName("doctor")).thenReturn(mock(SecRole.class));
        when(targetValidator.mayAssignRole(actor, "doctor")).thenReturn(true);
        when(targetValidator.hasPrivilegeCeilingFor(actor, "_demographic", "x")).thenReturn(false);

        assertThatThrownBy(() -> service.addPrivileges(
                actor,
                "doctor",
                List.of(new PrivilegeGrant("_demographic", "x", "0")),
                "192.0.2.50"))
                .isInstanceOf(SecurityException.class)
                .hasMessage(UserAdminTargetValidator.OUT_OF_SCOPE);
        verify(secObjPrivilegeDao, never()).persist(any());
    }

    @Test
    @DisplayName("should refuse non-super-admin mutating per-provider privilege for out-of-site provider")
    void shouldRefuseNonSuperAdmin_whenTargetProviderOutsideSiteScope() {
        when(targetValidator.isFullAdmin(actor)).thenReturn(true);
        when(targetValidator.isSuperAdmin(actor)).thenReturn(false);
        when(targetValidator.isPrivilegedRoleGroup("300")).thenReturn(false);
        when(targetValidator.isProtectedSecurityObject("_demographic")).thenReturn(false);
        when(secRoleDao.findByName("300")).thenReturn(null);
        when(targetValidator.mayAdministerProvider(actor, "300")).thenReturn(false);

        assertThatThrownBy(() -> service.updatePrivilege(
                actor, "300", "_demographic", "r", "0", "192.0.2.50"))
                .isInstanceOf(SecurityException.class)
                .hasMessage(UserAdminTargetValidator.OUT_OF_SCOPE);
        verifyNoInteractions(secObjPrivilegeDao, recycleBinDao);
    }

    @Test
    @DisplayName("should persist, update with recycle bin, and delete privileges for super-admin")
    void shouldExecuteAddUpdateAndDelete_forSuperAdmin() {
        when(targetValidator.isFullAdmin(actor)).thenReturn(true);
        when(targetValidator.isSuperAdmin(actor)).thenReturn(true);

        // Add
        assertThat(service.addPrivileges(actor, "doctor", List.of(new PrivilegeGrant("_demographic", "r", "1")), "192.0.2.50")
                .rows()).containsExactly(new PrivilegeRow("doctor", "_demographic", "r", Outcome.ADDED));
        ArgumentCaptor<SecObjPrivilege> added = ArgumentCaptor.forClass(SecObjPrivilege.class);
        verify(secObjPrivilegeDao).persist(added.capture());
        assertThat(added.getValue().getId().getRoleUserGroup()).isEqualTo("doctor");
        assertThat(added.getValue().getId().getObjectName()).isEqualTo("_demographic");
        assertThat(added.getValue().getPrivilege()).isEqualTo("r");
        assertThat(added.getValue().getPriority()).isEqualTo(1);

        // Update
        SecObjPrivilege existing = new SecObjPrivilege();
        existing.setId(new SecObjPrivilegePrimaryKey("doctor", "_demographic"));
        existing.setPrivilege("r");
        existing.setPriority(1);
        existing.setProviderNo("999998");
        when(secObjPrivilegeDao.find(new SecObjPrivilegePrimaryKey("doctor", "_demographic"))).thenReturn(existing);

        assertThat(service.updatePrivilege(actor, "doctor", "_demographic", "rw", "2", "192.0.2.50").rows())
                .containsExactly(new PrivilegeRow("doctor", "_demographic", "rw", Outcome.UPDATED));
        verify(recycleBinDao).persist(any(RecycleBin.class));
        verify(secObjPrivilegeDao).merge(existing);
        assertThat(existing.getPriority()).isEqualTo(2);

        // Delete
        assertThat(service.deletePrivilege(actor, "doctor", "_demographic", "192.0.2.50").rows())
                .containsExactly(new PrivilegeRow("doctor", "_demographic", "rw", Outcome.DELETED));
        verify(secObjPrivilegeDao).remove(existing.getId());
        verify(smartRevocation, org.mockito.Mockito.times(3))
                .revokeByProviderNos(List.of("doctor"), "PROVIDER_OR_ROLE_CHANGED");
    }

    @Test
    @DisplayName("should preserve grants when a global privilege is resubmitted and withdraw them on a priority change")
    void shouldRevokeOnlyOnChange_whenUpdatingGlobalPrivilege() {
        when(targetValidator.isFullAdmin(actor)).thenReturn(true);
        when(targetValidator.isSuperAdmin(actor)).thenReturn(true);
        SecObjPrivilege existing = new SecObjPrivilege();
        existing.setId(new SecObjPrivilegePrimaryKey("_all", "_edoc"));
        existing.setPrivilege("r");
        existing.setPriority(0);
        existing.setProviderNo("999997");
        when(secObjPrivilegeDao.find(existing.getId())).thenReturn(existing);

        var unchanged = service.updatePrivilege(actor, "_all", "_edoc", "r", "", "192.0.2.50");

        assertThat(unchanged.changed()).isFalse();
        assertThat(unchanged.rows()).containsExactly(new PrivilegeRow("_all", "_edoc", "r", Outcome.UPDATED));
        assertThat(existing.getProviderNo()).isEqualTo("999997");
        verify(secObjPrivilegeDao, never()).merge(any());
        verifyNoInteractions(recycleBinDao, roleAssignments, smartRevocation);

        var updated = service.updatePrivilege(actor, "_all", "_edoc", "r", "1", "192.0.2.50");

        assertThat(updated.changed()).isTrue();
        assertThat(updated.rows()).isEqualTo(unchanged.rows());
        assertThat(existing.getPriority()).isEqualTo(1);
        verify(recycleBinDao).persist(any(RecycleBin.class));
        verify(secObjPrivilegeDao).merge(existing);
        verify(smartRevocation).revokeAll("GLOBAL_PRIVILEGE_CHANGED");
    }

    @Test
    @DisplayName("should batch the direct target with each distinct active holder in provider order")
    void shouldRevokeOnlyActiveRoleHolders_whenRoleChanges() {
        when(targetValidator.isFullAdmin(actor)).thenReturn(true);
        when(targetValidator.isSuperAdmin(actor)).thenReturn(true);
        SecUserRole active = new SecUserRole();
        active.setActive(true);
        active.setProviderNo(" 101 ");
        SecUserRole another = new SecUserRole();
        another.setActive(true);
        another.setProviderNo("103");
        SecUserRole inactive = new SecUserRole();
        inactive.setActive(false);
        inactive.setProviderNo("102");
        SecUserRole blank = new SecUserRole();
        blank.setActive(true);
        blank.setProviderNo(" ");
        when(roleAssignments.getSecUserRolesByRoleName("doctor"))
                .thenReturn(java.util.Arrays.asList(another, active, inactive, active, null, blank));

        service.addPrivileges(actor, " doctor ", List.of(new PrivilegeGrant("_edoc", "r", "0")),
                "192.0.2.50");

        verify(smartRevocation).revokeByProviderNos(List.of("101", "103", "doctor"), "PROVIDER_OR_ROLE_CHANGED");
        org.mockito.Mockito.verifyNoMoreInteractions(smartRevocation);
    }

    @Test
    @DisplayName("should restrict wildcard withdrawal to patients whose privileges actually changed")
    void shouldRevokeAffectedPatients_whenGlobalEntryIsDuplicate() {
        when(targetValidator.isFullAdmin(actor)).thenReturn(true);
        when(targetValidator.isSuperAdmin(actor)).thenReturn(true);
        when(secObjPrivilegeDao.find(new SecObjPrivilegePrimaryKey("_all", "_edoc")))
                .thenReturn(new SecObjPrivilege());
        service.addPrivileges(actor, "_all", List.of(new PrivilegeGrant("_edoc", "r", "0"),
                new PrivilegeGrant("_demographic$12345", "r", "0"),
                new PrivilegeGrant("_edoc$12345", "r", "0"),
                new PrivilegeGrant("_demographic$54321", "r", "0"),
                new PrivilegeGrant("_eChart$1000000000", "r", "0"),
                new PrivilegeGrant("_edoc$2147483647", "r", "0")), "192.0.2.50");

        verify(smartRevocation).revokeByDemographicNo(12345, "PATIENT_LOCKOUT_CHANGED");
        verify(smartRevocation).revokeByDemographicNo(54321, "PATIENT_LOCKOUT_CHANGED");
        verify(smartRevocation).revokeByDemographicNo(1_000_000_000, "PATIENT_LOCKOUT_CHANGED");
        verify(smartRevocation).revokeByDemographicNo(Integer.MAX_VALUE, "PATIENT_LOCKOUT_CHANGED");
        org.mockito.Mockito.verifyNoMoreInteractions(smartRevocation);
        verifyNoInteractions(roleAssignments);
    }

    @Test
    @DisplayName("should revoke globally once for mixed patient and global wildcard changes")
    void shouldRevokeAll_whenGlobalPrivilegeChanges() {
        when(targetValidator.isFullAdmin(actor)).thenReturn(true);
        when(targetValidator.isSuperAdmin(actor)).thenReturn(true);
        service.addPrivileges(actor, "_ALL", List.of(new PrivilegeGrant("_demographic$12345", "r", "0"),
                new PrivilegeGrant("_edoc", "r", "0")), "192.0.2.50");
        verify(smartRevocation).revokeAll("GLOBAL_PRIVILEGE_CHANGED");
        org.mockito.Mockito.verifyNoMoreInteractions(smartRevocation);
        verifyNoInteractions(roleAssignments);
    }

    @Test
    @DisplayName("should avoid partial withdrawal when a wildcard object has a malformed patient suffix")
    void shouldRevokeGlobally_whenWildcardObjectHasInvalidPatientSuffix() {
        when(targetValidator.isFullAdmin(actor)).thenReturn(true);
        when(targetValidator.isSuperAdmin(actor)).thenReturn(true);
        for (String object : List.of("_edoc$", "_edoc$0", "_edoc$invalid", "_edoc$2147483648", "_edoc$0123")) {
            service.addPrivileges(actor, "_all", List.of(new PrivilegeGrant(object, "r", "0")),
                    "192.0.2.50");
        }
        verify(smartRevocation, org.mockito.Mockito.times(5)).revokeAll("GLOBAL_PRIVILEGE_CHANGED");
        org.mockito.Mockito.verifyNoMoreInteractions(smartRevocation);
    }

    @Test
    @DisplayName("should fail the write when active role membership cannot be resolved")
    void shouldPropagateFailure_whenRoleLookupFails() {
        when(targetValidator.isFullAdmin(actor)).thenReturn(true);
        when(targetValidator.isSuperAdmin(actor)).thenReturn(true);
        when(roleAssignments.getSecUserRolesByRoleName("doctor")).thenThrow(new IllegalStateException("roles"));

        assertThatThrownBy(() -> service.addPrivileges(actor, "doctor",
                List.of(new PrivilegeGrant("_edoc", "r", "0")), "192.0.2.50"))
                .isInstanceOf(IllegalStateException.class).hasMessage("roles");
        verifyNoInteractions(smartRevocation);
    }

    @Test
    @DisplayName("should refuse non-super-admin deleting explicit NORIGHTS deny row without full object ceiling")
    void shouldRefuseDeletingExplicitDenyRow_whenNonSuperAdminLacksFullCeiling() {
        when(targetValidator.isFullAdmin(actor)).thenReturn(true);
        when(targetValidator.isSuperAdmin(actor)).thenReturn(false);
        when(targetValidator.isPrivilegedRoleGroup("doctor")).thenReturn(false);
        when(targetValidator.isProtectedSecurityObject("_demographic")).thenReturn(false);
        when(secRoleDao.findByName("doctor")).thenReturn(mock(SecRole.class));
        when(targetValidator.mayAssignRole(actor, "doctor")).thenReturn(true);
        when(targetValidator.hasPrivilegeCeilingFor(actor, "_demographic", "x")).thenReturn(false);

        SecObjPrivilege denyRow = new SecObjPrivilege();
        denyRow.setId(new SecObjPrivilegePrimaryKey("doctor", "_demographic"));
        denyRow.setPrivilege("o");
        denyRow.setPriority(5);
        when(secObjPrivilegeDao.find(denyRow.getId())).thenReturn(denyRow);

        assertThatThrownBy(() -> service.deletePrivilege(
                actor, "doctor", "_demographic", "192.0.2.50"))
                .isInstanceOf(SecurityException.class)
                .hasMessage(UserAdminTargetValidator.OUT_OF_SCOPE);
        verify(secObjPrivilegeDao, never()).remove(any());
        verifyNoInteractions(recycleBinDao);
    }

    @Test
    @DisplayName("should refuse non-super-admin overwriting explicit NORIGHTS deny row or modifying row above ceiling")
    void shouldRefuseOverwritingDenyOrHigherPrivilegeRow_whenNonSuperAdminLacksCeiling() {
        when(targetValidator.isFullAdmin(actor)).thenReturn(true);
        when(targetValidator.isSuperAdmin(actor)).thenReturn(false);
        when(targetValidator.isSiteScoped(actor)).thenReturn(false);
        when(targetValidator.isPrivilegedRoleGroup("doctor")).thenReturn(false);
        when(targetValidator.isProtectedSecurityObject("_demographic")).thenReturn(false);
        when(secRoleDao.findByName("doctor")).thenReturn(mock(SecRole.class));
        when(targetValidator.mayAssignRole(actor, "doctor")).thenReturn(true);
        when(targetValidator.hasPrivilegeCeilingFor(actor, "_demographic", "r")).thenReturn(true);
        when(targetValidator.hasPrivilegeCeilingFor(actor, "_demographic", "x")).thenReturn(false);
        when(targetValidator.hasPrivilegeCeilingFor(actor, "_demographic", "w")).thenReturn(false);
        when(targetValidator.hasPrivilegeCeilingFor(actor, "_demographic", "o")).thenReturn(true);

        // Overwriting explicit NORIGHTS ('o') row without full 'x' ceiling -> refused
        SecObjPrivilege denyRow = new SecObjPrivilege();
        denyRow.setId(new SecObjPrivilegePrimaryKey("doctor", "_demographic"));
        denyRow.setPrivilege("o");
        denyRow.setPriority(5);
        when(secObjPrivilegeDao.find(denyRow.getId())).thenReturn(denyRow);

        assertThatThrownBy(() -> service.updatePrivilege(
                actor, "doctor", "_demographic", "r", "0", "192.0.2.50"))
                .isInstanceOf(SecurityException.class)
                .hasMessage(UserAdminTargetValidator.OUT_OF_SCOPE);
        assertThatThrownBy(() -> service.updatePrivilege(
                actor, "doctor", "_demographic", "o", "5", "192.0.2.50"))
                .isInstanceOf(SecurityException.class)
                .hasMessage(UserAdminTargetValidator.OUT_OF_SCOPE);
        verify(secObjPrivilegeDao, never()).merge(any());

        // Deleting existing 'w' grant row when actor lacks 'w' ceiling -> refused
        SecObjPrivilege writeRow = new SecObjPrivilege();
        writeRow.setId(new SecObjPrivilegePrimaryKey("doctor", "_demographic"));
        writeRow.setPrivilege("w");
        writeRow.setPriority(0);
        when(secObjPrivilegeDao.find(writeRow.getId())).thenReturn(writeRow);

        assertThatThrownBy(() -> service.deletePrivilege(
                actor, "doctor", "_demographic", "192.0.2.50"))
                .isInstanceOf(SecurityException.class)
                .hasMessage(UserAdminTargetValidator.OUT_OF_SCOPE);
        verify(secObjPrivilegeDao, never()).remove(any());
        verifyNoInteractions(recycleBinDao);
    }

    @Test
    @DisplayName("should refuse multisite site-scoped admin mutating clinic-wide global SecRole rows")
    void shouldRefuseGlobalRoleMutation_whenActorIsSiteScoped() {
        when(targetValidator.isFullAdmin(actor)).thenReturn(true);
        when(targetValidator.isSuperAdmin(actor)).thenReturn(false);
        when(targetValidator.isSiteScoped(actor)).thenReturn(true);
        when(targetValidator.isPrivilegedRoleGroup("doctor")).thenReturn(false);
        when(targetValidator.isProtectedSecurityObject("_demographic")).thenReturn(false);
        when(secRoleDao.findByName("doctor")).thenReturn(mock(SecRole.class));

        assertThatThrownBy(() -> service.addPrivileges(
                actor, "doctor", List.of(new PrivilegeGrant("_demographic", "r", "0")), "192.0.2.50"))
                .isInstanceOf(SecurityException.class)
                .hasMessage(UserAdminTargetValidator.OUT_OF_SCOPE);
        verifyNoInteractions(secObjPrivilegeDao, recycleBinDao);
    }

    @Test
    @DisplayName("should return safe failure message for existing or same-batch duplicate privileges and preserve legacy padded keys")
    void shouldHandleDuplicateAndLegacyPaddedKeys_withoutRollbackOnlyFailure() {
        when(targetValidator.isFullAdmin(actor)).thenReturn(true);
        when(targetValidator.isSuperAdmin(actor)).thenReturn(true);
        SecObjPrivilege existing = new SecObjPrivilege();
        existing.setId(new SecObjPrivilegePrimaryKey("doctor", "_demographic"));
        existing.setPrivilege("w");
        when(secObjPrivilegeDao.find(existing.getId())).thenReturn(existing);

        assertThat(service.addPrivileges(actor, "doctor", null, "192.0.2.50").changed()).isFalse();
        assertThat(service.addPrivileges(actor, "doctor", List.of(), "192.0.2.50").changed()).isFalse();
        var duplicate = service.addPrivileges(actor, "doctor",
                List.of(new PrivilegeGrant("_demographic", "r", "0")), "192.0.2.50");
        assertThat(duplicate.changed()).isFalse();
        verifyNoInteractions(roleAssignments, smartRevocation);

        // Existing row + null/blank grants + same-batch duplicate on a new object
        ProviderPrivilegeService.PrivilegeWriteResult result = service.addPrivileges(
                actor,
                "doctor",
                java.util.Arrays.asList(
                        null,
                        new PrivilegeGrant("   ", "r", "0"),
                        new PrivilegeGrant("_demographic", "r", "invalid"),
                        new PrivilegeGrant("_billing", "r", "0"),
                        new PrivilegeGrant("_billing", "r", "")),
                "192.0.2.50");

        verify(secObjPrivilegeDao, org.mockito.Mockito.times(1)).persist(any());
        assertThat(result.rows()).containsExactly(new PrivilegeRow("doctor", "_demographic", "r", Outcome.NOT_ADDED),
                new PrivilegeRow("doctor", "_billing", "r", Outcome.ADDED),
                new PrivilegeRow("doctor", "_billing", "r", Outcome.NOT_ADDED));
        // One new row (_billing) was written alongside the refused duplicates.
        assertThat(result.changed()).isTrue();
        verify(smartRevocation).revokeByProviderNos(List.of("doctor"), "PROVIDER_OR_ROLE_CHANGED");

        // Legacy whitespace-padded key looked up by exact key first, and trimmed fallback when exact absent
        SecObjPrivilege paddedRow = new SecObjPrivilege();
        paddedRow.setId(new SecObjPrivilegePrimaryKey(" doctor", "_demographic"));
        paddedRow.setPrivilege("r");
        paddedRow.setPriority(0);
        paddedRow.setProviderNo("999998");
        when(secObjPrivilegeDao.find(paddedRow.getId())).thenReturn(paddedRow);

        ProviderPrivilegeService.PrivilegeWriteResult updated =
                service.updatePrivilege(actor, " doctor", "_demographic", "rw", "1", "192.0.2.50");
        assertThat(updated.rows()).containsExactly(new PrivilegeRow("doctor", "_demographic", "rw", Outcome.UPDATED));
        assertThat(updated.changed()).isTrue();
        verify(secObjPrivilegeDao).merge(paddedRow);

        // Fallback to trimmed key when exact padded key is not stored
        when(secObjPrivilegeDao.find(new SecObjPrivilegePrimaryKey("doctor ", "_demographic"))).thenReturn(null);
        ProviderPrivilegeService.PrivilegeWriteResult deleted =
                service.deletePrivilege(actor, "doctor ", "_demographic", "192.0.2.50");
        assertThat(deleted.rows()).containsExactly(new PrivilegeRow("doctor", "_demographic", "w", Outcome.DELETED));
        assertThat(deleted.changed()).isTrue();
        verify(secObjPrivilegeDao).remove(existing.getId());
    }
}
