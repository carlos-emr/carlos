/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.admin.service;

import io.github.carlos_emr.carlos.admin.service.ProviderRoleUpdateService.Assignment;
import io.github.carlos_emr.carlos.PMmodule.dao.ProgramProviderDAO;
import io.github.carlos_emr.carlos.PMmodule.dao.SecUserRoleDao;
import io.github.carlos_emr.carlos.PMmodule.model.ProgramProvider;
import io.github.carlos_emr.carlos.commn.dao.RecycleBinDao;
import io.github.carlos_emr.carlos.commn.dao.SecObjPrivilegeDao;
import io.github.carlos_emr.carlos.commn.dao.SecRoleDao;
import io.github.carlos_emr.carlos.commn.dao.SecurityDao;
import io.github.carlos_emr.carlos.commn.dao.SiteDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.ProviderData;
import io.github.carlos_emr.carlos.commn.model.RecycleBin;
import io.github.carlos_emr.carlos.commn.model.SecRole;
import io.github.carlos_emr.carlos.config.DaoCacheSupport;
import io.github.carlos_emr.carlos.daos.security.SecuserroleDao;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.model.security.Secuserrole;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@Tag("unit")
class ProviderRoleUpdateServiceUnitTest extends CarlosUnitTestBase {
    private static final String IP = "192.0.2.10";
    private final UserAdminTargetValidator scope = mock(UserAdminTargetValidator.class);
    private final SecuserroleDao roles = mock(SecuserroleDao.class);
    private final EntityManager entityManager = mock(EntityManager.class);
    private final SecRoleDao configured = mock(SecRoleDao.class);
    private final ProgramProviderDAO memberships = mock(ProgramProviderDAO.class);
    private final RecycleBinDao recycleBin = mock(RecycleBinDao.class);
    private final LoggedInInfo actor = new LoggedInInfo();
    private final ProviderRoleUpdateService service =
            new ProviderRoleUpdateService(scope, roles, configured, memberships, recycleBin);

    @BeforeEach
    void signIn() {
        Provider administrator = new Provider();
        administrator.setProviderNo("999998");
        actor.setLoggedInProvider(administrator);
    }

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
        var ownService = new ProviderRoleUpdateService(targets, roles, configured, memberships, recycleBin);
        ReflectionTestUtils.setField(ownService, "entityManager", entityManager);
        when(entityManager.find(ProviderData.class, "74", LockModeType.PESSIMISTIC_WRITE)).thenReturn(new ProviderData());
        var self = new LoggedInInfo();
        var provider = new Provider();
        provider.setProviderNo("74");
        self.setLoggedInProvider(provider);
        when(privileges.hasPrivilege(self, "_admin.userAdmin", "w", null)).thenReturn(true);
        targets.lockForStaffAdministration(self);
        assertThat(targets.mayAdministerProvider(self, "75")).as("another ordinary account").isTrue();

        assertThatThrownBy(() -> ownService.add(self, "74", "doctor", null, IP)).isInstanceOf(SecurityException.class);
        assertThatThrownBy(() -> ownService.replace(self, "74", 12, "nurse", "doctor", null, IP))
                .isInstanceOf(SecurityException.class);
        assertThatThrownBy(() -> ownService.delete(self, "74", 12, "nurse", null, IP)).isInstanceOf(SecurityException.class);
        assertThatThrownBy(() -> ownService.setPrimary(self, "74", "doctor", 10016, IP)).isInstanceOf(SecurityException.class);
        verifyNoInteractions(roles, memberships, recycleBin);
        logActionMock.verifyNoInteractions();
    }

    @Test
    void shouldPreserveAPromotionCommittedBeforeTheDelegatedUpdateObtainedTheLock() {
        var promoted = lockedRole("root");

        assertThatThrownBy(() -> service.replace(actor, "74", 12, "nurse", "doctor", null, IP))
                .isInstanceOf(SecurityException.class);
        assertThat(promoted.getRoleName()).isEqualTo("root");
        verifyNoInteractions(roles);
    }

    @Test
    void shouldLeaveAReplacementIntact_whenDeletingFromAStaleRoleForm() {
        var replacement = lockedRole("doctor");
        when(scope.mayManageExistingRole(actor, "doctor")).thenReturn(true);

        assertThat(service.delete(actor, "74", 12, "nurse", null, IP)).isFalse();

        assertThat(replacement.getRoleName()).isEqualTo("doctor");
        verifyNoInteractions(roles);
    }

    @Test
    void shouldDeleteOnlyTheRoleConfirmedUnderTheProviderAndAssignmentLocks() {
        lockedRole("nurse");
        when(scope.mayManageExistingRole(actor, "nurse")).thenReturn(true);

        assertThat(service.delete(actor, "74", 12, "nurse", null, IP)).isTrue();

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

        assertThat(service.replace(actor, "74", 12, "nurse", "doctor", null, IP)).isEqualTo(Assignment.STORED);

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

        assertThat(service.delete(actor, "74", 12, "retired-role", null, IP)).isTrue();

        verify(scope, never()).mayAssignRole(actor, "retired-role");
        verify(roles).deleteById(12);
    }

    @Test
    void shouldRefuseARoleOfAnotherProvider_forEveryChangeOfARow() {
        lockedRole("nurse").setProviderNo("75");
        when(scope.mayManageExistingRole(actor, "nurse")).thenReturn(true);
        when(scope.mayAssignRole(actor, "doctor")).thenReturn(true);

        assertThatThrownBy(() -> service.replace(actor, "74", 12, "nurse", "doctor", null, IP))
                .isInstanceOf(SecurityException.class).hasMessage(UserAdminTargetValidator.OUT_OF_SCOPE);
        assertThatThrownBy(() -> service.delete(actor, "74", 12, "nurse", null, IP))
                .isInstanceOf(SecurityException.class).hasMessage(UserAdminTargetValidator.OUT_OF_SCOPE);

        verifyNoInteractions(roles, memberships, recycleBin);
    }

    @Test
    void shouldRefuseARoleAboveTheAdministrator_forEveryRoleThatIsGiven() {
        lockedRole("nurse");
        when(scope.mayManageExistingRole(actor, "nurse")).thenReturn(true);

        for (String above : new String[]{"admin", "", null}) {
            assertThatThrownBy(() -> service.add(actor, "74", above, 10016L, IP))
                    .isInstanceOf(SecurityException.class).hasMessage(UserAdminTargetValidator.OUT_OF_SCOPE);
            assertThatThrownBy(() -> service.replace(actor, "74", 12, "nurse", above, 10016L, IP))
                    .isInstanceOf(SecurityException.class).hasMessage(UserAdminTargetValidator.OUT_OF_SCOPE);
            assertThatThrownBy(() -> service.setPrimary(actor, "74", above, 10016, IP))
                    .isInstanceOf(SecurityException.class).hasMessage(UserAdminTargetValidator.OUT_OF_SCOPE);
        }

        verifyNoInteractions(roles, memberships, recycleBin);
        logActionMock.verifyNoInteractions();
    }

    @Test
    void shouldStoreTheRoleWithItsAuditRow_whenARoleIsAdded() {
        lockedRole("nurse");
        when(scope.mayAssignRole(actor, "doctor")).thenReturn(true);

        assertThat(service.add(actor, "74", "doctor", null, IP)).isEqualTo(Assignment.STORED);

        var added = ArgumentCaptor.forClass(Secuserrole.class);
        verify(roles).save(added.capture());
        assertThat(added.getValue()).satisfies(row -> {
            assertThat(row.getProviderNo()).isEqualTo("74");
            assertThat(row.getRoleName()).isEqualTo("doctor");
            assertThat(row.getActiveyn()).isEqualTo(1);
        });
        logActionMock.verify(() -> LogAction.addLogStrict("999998", LogConst.ADD, LogConst.CON_ROLE, "74|doctor", IP, null, null));
        verifyNoInteractions(memberships, recycleBin);
    }

    /** The cache of the roles is cleared after the transaction, so inside it the cache still holds the deleted role. */
    @Test
    void shouldPassThePrimaryRoleToAStoredRole_whenTheCacheStillHoldsTheDeletedOne() {
        Secuserrole deleted = lockedRole("nurse");
        Secuserrole kept = new Secuserrole();
        kept.setRoleName("doctor");
        when(scope.mayManageExistingRole(actor, "nurse")).thenReturn(true);
        when(roles.findActiveByProviderNo("74")).thenAnswer(_ ->
                DaoCacheSupport.isAuthorizationCacheBypassed() ? List.of(kept) : List.of(deleted, kept));
        SecRole nurse = configuredRole(3, "nurse");
        SecRole doctor = configuredRole(5, "doctor");
        ProgramProvider membership = new ProgramProvider();
        membership.setRoleId(nurse.getId().longValue());
        when(memberships.getProgramProvider("74", 10016L, 3L)).thenReturn(membership);

        assertThat(service.delete(actor, "74", 12, "nurse", 10016L, IP)).isTrue();

        assertThat(membership.getRoleId()).isEqualTo(doctor.getId().longValue());
        verify(memberships).saveProgramProvider(membership);
    }

    private SecRole configuredRole(int id, String name) {
        SecRole role = new SecRole();
        ReflectionTestUtils.setField(role, "id", id);
        role.setName(name);
        when(configured.findByName(name)).thenReturn(role);
        return role;
    }

    @Test
    void shouldStoreNoSecondRow_forARoleThatTheProviderHolds() {
        Secuserrole held = lockedRole("doctor");
        when(scope.mayAssignRole(actor, "doctor")).thenReturn(true);
        when(roles.findActiveByProviderNo("74")).thenReturn(List.of(held));

        assertThat(service.add(actor, "74", "doctor", 10016L, IP)).isEqualTo(Assignment.HELD_ALREADY);

        verify(roles, never()).save(any());
        verifyNoInteractions(memberships);
        logActionMock.verifyNoInteractions();
    }

    @Test
    void shouldChangeNothing_whenAnotherRowHoldsTheNewRole() {
        Secuserrole changed = lockedRole("nurse");
        changed.setId(12);
        Secuserrole other = new Secuserrole();
        other.setId(13);
        other.setRoleName("doctor");
        when(scope.mayManageExistingRole(actor, "nurse")).thenReturn(true);
        when(scope.mayAssignRole(actor, "doctor")).thenReturn(true);
        when(roles.findActiveByProviderNo("74")).thenReturn(List.of(changed, other));

        assertThat(service.replace(actor, "74", 12, "nurse", "doctor", 10016L, IP)).isEqualTo(Assignment.HELD_ALREADY);

        verify(roles, never()).updateRoleName(any(), any());
        verifyNoInteractions(memberships, recycleBin);
        logActionMock.verifyNoInteractions();
    }

    @Test
    void shouldChangeNothing_whenAColleagueWasFaster() {
        lockedRole("receptionist");
        when(scope.mayManageExistingRole(actor, "receptionist")).thenReturn(true);
        when(scope.mayAssignRole(actor, "doctor")).thenReturn(true);

        assertThat(service.replace(actor, "74", 12, "nurse", "doctor", null, IP)).isEqualTo(Assignment.ROW_CHANGED);
        assertThat(service.replace(actor, "74", 13, "nurse", "doctor", null, IP)).isEqualTo(Assignment.ROW_CHANGED);

        verifyNoInteractions(roles, memberships, recycleBin);
    }

    @Test
    void shouldKeepACopyOfTheOldRole_whenItIsReplacedOrDeleted() {
        lockedRole("nurse");
        when(scope.mayManageExistingRole(actor, "nurse")).thenReturn(true);
        when(scope.mayAssignRole(actor, "doctor")).thenReturn(true);

        service.replace(actor, "74", 12, "nurse", "doctor", null, IP);
        service.delete(actor, "74", 12, "nurse", null, IP);

        var copies = ArgumentCaptor.forClass(RecycleBin.class);
        verify(recycleBin, times(2)).persist(copies.capture());
        assertThat(copies.getAllValues()).allSatisfy(copy -> {
            assertThat(copy.getProviderNo()).isEqualTo("999998");
            assertThat(copy.getTableName()).isEqualTo("secUserRole");
            assertThat(copy.getKeyword()).isEqualTo("74|nurse");
        }).extracting(RecycleBin::getTableContent).containsExactly(
                "<provider_no>74</provider_no><role_name>nurse</role_name><role_id>12</role_id>",
                "<provider_no>74</provider_no><role_name>nurse</role_name>");
        logActionMock.verify(() -> LogAction.addLogStrict("999998", LogConst.UPDATE, LogConst.CON_ROLE, "74|nurse>doctor", IP, null, null));
        logActionMock.verify(() -> LogAction.addLogStrict("999998", LogConst.DELETE, LogConst.CON_ROLE, "74|nurse", IP, null, null));
    }
}
