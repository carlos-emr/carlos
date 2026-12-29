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
import java.util.Locale;

import jakarta.servlet.http.HttpServletRequest;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.admin.service.ProviderPrivilegeService.PrivilegeGrant;
import io.github.carlos_emr.carlos.admin.web.ProviderPrivilegeController;
import io.github.carlos_emr.carlos.PMmodule.dao.SecUserRoleDao;
import io.github.carlos_emr.carlos.PMmodule.model.SecUserRole;
import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.dao.RecycleBinDao;
import io.github.carlos_emr.carlos.commn.dao.SecObjPrivilegeDao;
import io.github.carlos_emr.carlos.commn.dao.SecRoleDao;
import io.github.carlos_emr.carlos.commn.model.RecycleBin;
import io.github.carlos_emr.carlos.commn.model.SecObjPrivilege;
import io.github.carlos_emr.carlos.commn.model.SecObjPrivilegePrimaryKey;
import io.github.carlos_emr.carlos.commn.model.SecRole;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdFeatureAvailability;
import io.github.carlos_emr.carlos.integration.smart.service.SmartGrantRevocationCollaborator;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/**
 * Security and workflow unit tests for {@link ProviderPrivilegeService} and
 * {@link ProviderPrivilegeController} (AUTH20-CRIT-02 / #6602).
 *
 * @since 2026-12-06
 */
@Tag("unit")
@Tag("service")
@Tag("security")
@Tag("admin")
@DisplayName("ProviderPrivilegeService and ProviderPrivilegeController security")
class ProviderPrivilegeServiceUnitTest extends CarlosUnitTestBase {

    private SecObjPrivilegeDao secObjPrivilegeDao;
    private SecRoleDao secRoleDao;
    private RecycleBinDao recycleBinDao;
    private UserAdminTargetValidator targetValidator;
    private SecUserRoleDao roleAssignments;
    private SmartGrantRevocationCollaborator smartRevocation;
    private SecurityInfoManager securityInfoManager;
    private LoggedInInfo actor;
    private ProviderPrivilegeService service;

    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private MockedStatic<CurrentRequest> servletCtx;
    private MockedStatic<LoggedInInfo> loggedInInfoStatic;

    @BeforeEach
    void setUp() {
        secObjPrivilegeDao = mock(SecObjPrivilegeDao.class);
        secRoleDao = mock(SecRoleDao.class);
        recycleBinDao = mock(RecycleBinDao.class);
        targetValidator = mock(UserAdminTargetValidator.class);
        securityInfoManager = mock(SecurityInfoManager.class);
        actor = mock(LoggedInInfo.class);
        when(actor.getLoggedInProviderNo()).thenReturn("999998");

        roleAssignments = mock(SecUserRoleDao.class);
        smartRevocation = mock(SmartGrantRevocationCollaborator.class);
        registerMock(OneIdFeatureAvailability.class, new OneIdFeatureAvailability(() -> "BC"));
        service = new ProviderPrivilegeService(secObjPrivilegeDao, secRoleDao, recycleBinDao, targetValidator,
                roleAssignments, smartRevocation);

        request = new MockHttpServletRequest("POST", "/admin/ProviderPrivilege");
        request.setRemoteAddr("192.0.2.50");
        response = new MockHttpServletResponse();
        servletCtx = mockStatic(CurrentRequest.class);
        servletCtx.when(CurrentRequest::getRequest).thenReturn(request);
        servletCtx.when(CurrentRequest::getResponse).thenReturn(response);
        loggedInInfoStatic = mockStatic(LoggedInInfo.class);
        loggedInInfoStatic.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(actor);
    }

    @AfterEach
    void tearDown() {
        loggedInInfoStatic.close();
        servletCtx.close();
    }

    @Test
    @DisplayName("should refuse delegated _admin.userAdmin w caller attempting to grant _admin via ProviderPrivilegeController")
    void shouldRefuseDelegatedUserAdmin_whenGrantingAdminPrivilege() {
        when(securityInfoManager.hasPrivilege(actor, "_admin", "w", null)).thenReturn(false);
        when(securityInfoManager.hasPrivilege(actor, "_admin.userAdmin", "w", null)).thenReturn(true);
        when(targetValidator.isFullAdmin(actor)).thenReturn(false);

        request.setParameter("submit", "Add");
        request.setParameter("roleUserGroup", "doctor");
        request.setParameter("object$_admin", "1");
        request.setParameter("privilege$_admin$x", "1");
        request.setParameter("priority$_admin", "0");

        ProviderPrivilegeController action = newController(ProviderPrivilegeController.class, securityInfoManager, service);

        assertThatThrownBy(action::execute)
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_admin)");
        verifyNoInteractions(secObjPrivilegeDao, recycleBinDao);
    }

    @Test
    @DisplayName("should refuse delegated _admin.userAdmin w caller attempting to modify admin role privileges")
    void shouldRefuseDelegatedUserAdmin_whenUpdatingAdminRolePrivilege() {
        when(securityInfoManager.hasPrivilege(actor, "_admin", "w", null)).thenReturn(false);
        when(securityInfoManager.hasPrivilege(actor, "_admin.userAdmin", "w", null)).thenReturn(true);
        when(targetValidator.isFullAdmin(actor)).thenReturn(false);

        request.setParameter("buttonUpdate", "Update");
        request.setParameter("roleUserGroup", "admin");
        request.setParameter("objectName", "_admin");
        request.setParameter("privilegex", "1");
        request.setParameter("priority", "0");

        ProviderPrivilegeController action = newController(ProviderPrivilegeController.class, securityInfoManager, service);

        assertThatThrownBy(action::execute)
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
                actor, "doctor", "_site_access_privacy", "192.0.2.50", Locale.ENGLISH))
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
                "192.0.2.50",
                Locale.ENGLISH))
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
                actor, "300", "_demographic", "r", "0", "192.0.2.50", Locale.ENGLISH))
                .isInstanceOf(SecurityException.class)
                .hasMessage(UserAdminTargetValidator.OUT_OF_SCOPE);
        verifyNoInteractions(secObjPrivilegeDao, recycleBinDao);
    }

    @Test
    @DisplayName("should persist, update with recycle bin, and delete privileges for super-admin via action")
    void shouldExecuteAddUpdateAndDelete_forSuperAdmin() throws Exception {
        when(securityInfoManager.hasPrivilege(actor, "_admin", "w", null)).thenReturn(true);
        when(targetValidator.isFullAdmin(actor)).thenReturn(true);
        when(targetValidator.isSuperAdmin(actor)).thenReturn(true);

        // Add
        request.setParameter("submit", "Add");
        request.setParameter("roleUserGroup", "doctor");
        request.setParameter("object$_demographic", "1");
        request.setParameter("privilege$_demographic$r", "1");
        request.setParameter("priority$_demographic", "1");
        ProviderPrivilegeController addAction = newController(ProviderPrivilegeController.class, securityInfoManager, service);
        assertThat(addAction.execute()).isEqualTo(PageSupport.SUCCESS);
        ArgumentCaptor<SecObjPrivilege> added = ArgumentCaptor.forClass(SecObjPrivilege.class);
        verify(secObjPrivilegeDao).persist(added.capture());
        assertThat(added.getValue().getId().getRoleUserGroup()).isEqualTo("doctor");
        assertThat(added.getValue().getId().getObjectName()).isEqualTo("_demographic");
        assertThat(added.getValue().getPrivilege()).isEqualTo("r");
        assertThat(added.getValue().getPriority()).isEqualTo(1);
        assertThat(request.getAttribute(ProviderPrivilegeController.MESSAGE_ATTRIBUTE)).asString().isNotEmpty();

        // Update
        SecObjPrivilege existing = new SecObjPrivilege();
        existing.setId(new SecObjPrivilegePrimaryKey("doctor", "_demographic"));
        existing.setPrivilege("r");
        existing.setPriority(1);
        existing.setProviderNo("999998");
        when(secObjPrivilegeDao.find(new SecObjPrivilegePrimaryKey("doctor", "_demographic"))).thenReturn(existing);

        request.removeAllParameters();
        request.setParameter("buttonUpdate", "Update");
        request.setParameter("roleUserGroup", "doctor");
        request.setParameter("objectName", "_demographic");
        request.setParameter("privileger", "1");
        request.setParameter("privilegew", "1");
        request.setParameter("priority", "2");
        ProviderPrivilegeController updateAction = newController(ProviderPrivilegeController.class, securityInfoManager, service);
        assertThat(updateAction.execute()).isEqualTo(PageSupport.SUCCESS);
        verify(recycleBinDao).persist(any(RecycleBin.class));
        verify(secObjPrivilegeDao).merge(existing);
        assertThat(existing.getPriority()).isEqualTo(2);

        // Delete
        request.removeAllParameters();
        request.setParameter("submit", "Delete");
        request.setParameter("roleUserGroup", "doctor");
        request.setParameter("objectName", "_demographic");
        ProviderPrivilegeController deleteAction = newController(ProviderPrivilegeController.class, securityInfoManager, service);
        assertThat(deleteAction.execute()).isEqualTo(PageSupport.SUCCESS);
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

        var unchanged = service.updatePrivilege(actor, "_all", "_edoc", "r", "", "192.0.2.50", Locale.ENGLISH);

        assertThat(unchanged.changed()).isFalse();
        assertThat(unchanged.message()).contains("_all/_edoc/r");
        assertThat(existing.getProviderNo()).isEqualTo("999997");
        verify(secObjPrivilegeDao, never()).merge(any());
        verifyNoInteractions(recycleBinDao, roleAssignments, smartRevocation);

        var updated = service.updatePrivilege(actor, "_all", "_edoc", "r", "1", "192.0.2.50", Locale.ENGLISH);

        assertThat(updated.changed()).isTrue();
        assertThat(updated.message()).isEqualTo(unchanged.message());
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
                "192.0.2.50", Locale.ENGLISH);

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
                new PrivilegeGrant("_edoc$2147483647", "r", "0")), "192.0.2.50", Locale.ENGLISH);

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
                new PrivilegeGrant("_edoc", "r", "0")), "192.0.2.50", Locale.ENGLISH);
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
                    "192.0.2.50", Locale.ENGLISH);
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
                List.of(new PrivilegeGrant("_edoc", "r", "0")), "192.0.2.50", Locale.ENGLISH))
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
                actor, "doctor", "_demographic", "192.0.2.50", Locale.ENGLISH))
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
                actor, "doctor", "_demographic", "r", "0", "192.0.2.50", Locale.ENGLISH))
                .isInstanceOf(SecurityException.class)
                .hasMessage(UserAdminTargetValidator.OUT_OF_SCOPE);
        assertThatThrownBy(() -> service.updatePrivilege(
                actor, "doctor", "_demographic", "o", "5", "192.0.2.50", Locale.ENGLISH))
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
                actor, "doctor", "_demographic", "192.0.2.50", Locale.ENGLISH))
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
                actor, "doctor", List.of(new PrivilegeGrant("_demographic", "r", "0")), "192.0.2.50", Locale.ENGLISH))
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
        when(secObjPrivilegeDao.find(existing.getId())).thenReturn(existing);

        assertThat(service.addPrivileges(actor, "doctor", null, "192.0.2.50", null).changed()).isFalse();
        assertThat(service.addPrivileges(actor, "doctor", List.of(), "192.0.2.50", null).changed()).isFalse();
        var duplicate = service.addPrivileges(actor, "doctor",
                List.of(new PrivilegeGrant("_demographic", "r", "0")), "192.0.2.50", null);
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
                "192.0.2.50",
                null);

        verify(secObjPrivilegeDao, org.mockito.Mockito.times(1)).persist(any());
        assertThat(result.message()).contains("doctor").contains("_demographic").doesNotContain("PRIMARY");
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
                service.updatePrivilege(actor, " doctor", "_demographic", "rw", "1", "192.0.2.50", Locale.ENGLISH);
        assertThat(updated.message()).contains("doctor");
        assertThat(updated.changed()).isTrue();
        verify(secObjPrivilegeDao).merge(paddedRow);

        // Fallback to trimmed key when exact padded key is not stored
        when(secObjPrivilegeDao.find(new SecObjPrivilegePrimaryKey("doctor ", "_demographic"))).thenReturn(null);
        ProviderPrivilegeService.PrivilegeWriteResult deleted =
                service.deletePrivilege(actor, "doctor ", "_demographic", "192.0.2.50", Locale.ENGLISH);
        assertThat(deleted.message()).contains("doctor");
        assertThat(deleted.changed()).isTrue();
        verify(secObjPrivilegeDao).remove(existing.getId());
    }

    @Test
    @DisplayName("should handle localized submit labels, roleUserGroup1 fallback, custom object$Name1, and unrecognized actions in ProviderPrivilegeController")
    void shouldHandleLocalizedAndCustomParameters_inProviderPrivilegeController() throws Exception {
        when(securityInfoManager.hasPrivilege(actor, "_admin", "w", null)).thenReturn(true);
        when(targetValidator.isFullAdmin(actor)).thenReturn(true);
        when(targetValidator.isSuperAdmin(actor)).thenReturn(true);

        // Localized French Add with roleUserGroup1 fallback, blank object$Name1, and non-blank custom object$Name1
        request.addPreferredLocale(Locale.FRENCH);
        request.setParameter("submit", "Ajouter");
        request.setParameter("roleUserGroup", "");
        request.setParameter("roleUserGroup1", "200");
        request.setParameter("object$Name1", "_customObj");
        request.setParameter("privilege$Name1$r", "1");
        request.setParameter("priority$Name1", "0");
        ProviderPrivilegeController frenchAdd = newController(ProviderPrivilegeController.class, securityInfoManager, service);
        assertThat(frenchAdd.execute()).isEqualTo(PageSupport.SUCCESS);
        verify(secObjPrivilegeDao).persist(any(SecObjPrivilege.class));

        // Blank custom object$Name1 skipped
        request.removeAllParameters();
        request.setParameter("submit", "Add");
        request.setParameter("roleUserGroup", "doctor");
        request.setParameter("object$Name1", "   ");
        assertThat(newController(ProviderPrivilegeController.class, securityInfoManager, service).execute()).isEqualTo(PageSupport.SUCCESS);

        // Localized French Delete
        request.removeAllParameters();
        request.addPreferredLocale(Locale.FRENCH);
        request.setParameter("submit", "Supprimer");
        request.setParameter("roleUserGroup", "doctor");
        request.setParameter("objectName", "_demographic");
        assertThat(newController(ProviderPrivilegeController.class, securityInfoManager, service).execute()).isEqualTo(PageSupport.SUCCESS);

        // Empty buttonUpdate with null submit -> dispatchWrite returns ""
        request.removeAllParameters();
        request.setParameter("buttonUpdate", "");
        assertThat(newController(ProviderPrivilegeController.class, securityInfoManager, service).execute()).isEqualTo(PageSupport.SUCCESS);

        // Unrecognized submit label -> dispatchWrite returns ""
        request.removeAllParameters();
        request.setParameter("submit", "UnknownAction");
        assertThat(newController(ProviderPrivilegeController.class, securityInfoManager, service).execute()).isEqualTo(PageSupport.SUCCESS);

        // Null locale and null parameterNames from servlet request
        HttpServletRequest nullMetaReq = mock(HttpServletRequest.class);
        when(nullMetaReq.getMethod()).thenReturn("POST");
        when(nullMetaReq.getLocale()).thenReturn(null);
        when(nullMetaReq.getRemoteAddr()).thenReturn("192.0.2.50");
        when(nullMetaReq.getParameter("submit")).thenReturn("Add");
        when(nullMetaReq.getParameter("roleUserGroup")).thenReturn("doctor");
        when(nullMetaReq.getParameterNames()).thenReturn(null);
        servletCtx.when(CurrentRequest::getRequest).thenReturn(nullMetaReq);
        assertThat(newController(ProviderPrivilegeController.class, securityInfoManager, service).execute()).isEqualTo(PageSupport.SUCCESS);

        when(nullMetaReq.getParameter("buttonUpdate")).thenReturn("Update");
        when(nullMetaReq.getParameter("objectName")).thenReturn("_demographic");
        when(nullMetaReq.getParameter("priority")).thenReturn("0");
        assertThat(newController(ProviderPrivilegeController.class, securityInfoManager, service).execute()).isEqualTo(PageSupport.SUCCESS);
    }
}
