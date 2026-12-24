/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.admin.service;

import io.github.carlos_emr.carlos.PMmodule.dao.SecUserRoleDao;
import io.github.carlos_emr.carlos.commn.dao.SecObjPrivilegeDao;
import io.github.carlos_emr.carlos.commn.dao.SecRoleDao;
import io.github.carlos_emr.carlos.commn.dao.SecurityDao;
import io.github.carlos_emr.carlos.commn.dao.SiteDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.ProviderData;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.daos.security.SecuserroleDao;
import io.github.carlos_emr.carlos.model.security.Secuserrole;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@Tag("unit")
class ProviderRoleUpdateServiceUnitTest {
    private final UserAdminTargetValidator scope = mock(UserAdminTargetValidator.class);
    private final SecuserroleDao roles = mock(SecuserroleDao.class);
    private final EntityManager entityManager = mock(EntityManager.class);
    private final LoggedInInfo actor = new LoggedInInfo();
    private final ProviderRoleUpdateService service = new ProviderRoleUpdateService(scope, roles);

    private Secuserrole lockedRole(String roleName) {
        ReflectionTestUtils.setField(service, "entityManager", entityManager);
        when(entityManager.find(ProviderData.class, "74", LockModeType.PESSIMISTIC_WRITE)).thenReturn(new ProviderData());
        when(scope.mayAdministerProvider(actor, "74")).thenReturn(true);
        var row = new Secuserrole();
        row.setProviderNo("74");
        row.setRoleName(roleName);
        when(entityManager.find(Secuserrole.class, 12, LockModeType.PESSIMISTIC_WRITE)).thenReturn(row);
        return row;
    }

    @Test
    void shouldRefuseEveryRoleChange_whenADelegatedAdministratorTargetsTheirOwnAccount() {
        // A real validator: the actor is a delegated user administrator (_admin.userAdmin w, no
        // _admin w), so the role-administration lock admits them and only the self-target rule refuses.
        var privileges = mock(SecurityInfoManager.class);
        var targets = new UserAdminTargetValidator(privileges, mock(SiteDao.class),
                mock(SecUserRoleDao.class), mock(SecurityDao.class), mock(SecObjPrivilegeDao.class), mock(SecRoleDao.class));
        var ownService = new ProviderRoleUpdateService(targets, roles);
        ReflectionTestUtils.setField(ownService, "entityManager", entityManager);
        when(entityManager.find(ProviderData.class, "74", LockModeType.PESSIMISTIC_WRITE)).thenReturn(new ProviderData());
        var self = new LoggedInInfo();
        var provider = new Provider();
        provider.setProviderNo("74");
        self.setLoggedInProvider(provider);
        when(privileges.hasPrivilege(self, "_admin.userAdmin", "w", null)).thenReturn(true);
        targets.lockForStaffAdministration(self);
        assertThat(targets.mayAdministerProvider(self, "75")).as("another ordinary account").isTrue();

        assertThatThrownBy(() -> ownService.add(self, "74", "doctor")).isInstanceOf(SecurityException.class);
        assertThatThrownBy(() -> ownService.replace(self, "74", 12, "nurse", "doctor"))
                .isInstanceOf(SecurityException.class);
        assertThatThrownBy(() -> ownService.delete(self, "74", 12, "nurse")).isInstanceOf(SecurityException.class);
        verifyNoInteractions(roles);
    }

    @Test
    void shouldPreserveAPromotionCommittedBeforeTheDelegatedUpdateObtainedTheLock() {
        var promoted = lockedRole("root");

        assertThatThrownBy(() -> service.replace(actor, "74", 12, "nurse", "doctor"))
                .isInstanceOf(SecurityException.class);
        assertThat(promoted.getRoleName()).isEqualTo("root");
        verifyNoInteractions(roles);
    }

    @Test
    void shouldLeaveAReplacementIntact_whenDeletingFromAStaleRoleForm() {
        var replacement = lockedRole("doctor");
        when(scope.mayManageExistingRole(actor, "doctor")).thenReturn(true);

        assertThat(service.delete(actor, "74", 12, "nurse")).isFalse();

        assertThat(replacement.getRoleName()).isEqualTo("doctor");
        verifyNoInteractions(roles);
    }

    @Test
    void shouldDeleteOnlyTheRoleConfirmedUnderTheProviderAndAssignmentLocks() {
        lockedRole("nurse");
        when(scope.mayManageExistingRole(actor, "nurse")).thenReturn(true);

        assertThat(service.delete(actor, "74", 12, "nurse")).isTrue();

        var order = inOrder(entityManager, scope, roles);
        order.verify(scope).lockForStaffAdministration(actor);
        order.verify(entityManager).find(ProviderData.class, "74", LockModeType.PESSIMISTIC_WRITE);
        order.verify(scope).mayAdministerProvider(actor, "74");
        order.verify(entityManager).find(Secuserrole.class, 12, LockModeType.PESSIMISTIC_WRITE);
        order.verify(scope).mayManageExistingRole(actor, "nurse");
        order.verify(roles).deleteById(12);
    }

    @Test
    void shouldOnlyWriteIfTheLockedRoleMatchesTheSubmittedVersionAndScope() {
        lockedRole("nurse");
        when(scope.mayManageExistingRole(actor, "nurse")).thenReturn(true);
        when(scope.mayAssignRole(actor, "doctor")).thenReturn(true);

        assertThat(service.replace(actor, "74", 12, "nurse", "doctor")).isTrue();

        var order = inOrder(entityManager, scope, roles);
        order.verify(entityManager).find(ProviderData.class, "74", LockModeType.PESSIMISTIC_WRITE);
        order.verify(scope).mayAdministerProvider(actor, "74");
        order.verify(entityManager).find(Secuserrole.class, 12, LockModeType.PESSIMISTIC_WRITE);
        order.verify(scope).mayManageExistingRole(actor, "nurse");
        order.verify(scope).mayAssignRole(actor, "doctor");
        order.verify(roles).updateRoleName(12, "doctor");
    }

    @Test
    void shouldDeleteAnUnconfiguredLegacyRole_whenTheExistingAssignmentMayBeManaged() {
        // A super-administrator may remove a row whose role was since deleted from secRole: the
        // existing-role ceiling goes through mayManageExistingRole, not the assignable-role list.
        lockedRole("retired-role");
        when(scope.mayManageExistingRole(actor, "retired-role")).thenReturn(true);

        assertThat(service.delete(actor, "74", 12, "retired-role")).isTrue();

        verify(scope, never()).mayAssignRole(actor, "retired-role");
        verify(roles).deleteById(12);
    }
}
