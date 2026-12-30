/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.report.service;

import io.github.carlos_emr.carlos.PMmodule.dao.SecUserRoleDao;
import io.github.carlos_emr.carlos.PMmodule.model.SecUserRole;
import io.github.carlos_emr.carlos.admin.service.UserAdminTargetValidator;
import io.github.carlos_emr.carlos.commn.IsPropertiesOn;
import io.github.carlos_emr.carlos.commn.dao.SecObjPrivilegeDao;
import io.github.carlos_emr.carlos.commn.dao.SecRoleDao;
import io.github.carlos_emr.carlos.commn.dao.SecurityDao;
import io.github.carlos_emr.carlos.commn.dao.SiteDao;
import io.github.carlos_emr.carlos.commn.model.ProviderData;
import io.github.carlos_emr.carlos.commn.model.SecObjPrivilege;
import io.github.carlos_emr.carlos.commn.model.SecObjPrivilegePrimaryKey;
import io.github.carlos_emr.carlos.commn.model.SecRole;
import io.github.carlos_emr.carlos.daos.security.SecuserroleDao;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdLifecycleInvalidationService;
import io.github.carlos_emr.carlos.integration.smart.config.SmartFeatureAvailability;
import io.github.carlos_emr.carlos.integration.smart.service.SmartGrantRevocationCollaborator;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.model.security.Secuserrole;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.persistence.TypedQuery;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.test.util.ReflectionTestUtils;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

@Tag("unit") @Tag("security")
class ReportProviderRoleServiceUnitTest {
    private final SecurityInfoManager security = mock(SecurityInfoManager.class);
    private final SecuserroleDao roles = mock(SecuserroleDao.class);
    private final SecRoleDao configuredRoles = mock(SecRoleDao.class);
    private final SecUserRoleDao targetRoles = mock(SecUserRoleDao.class);
    private final SecObjPrivilegeDao privileges = mock(SecObjPrivilegeDao.class);
    private final SiteDao sites = mock(SiteDao.class);
    private final EntityManager entityManager = mock(EntityManager.class);
    @SuppressWarnings("unchecked")
    private final TypedQuery<Secuserrole> assignments = mock(TypedQuery.class, RETURNS_SELF);
    private final LoggedInInfo user = mock(LoggedInInfo.class);
    private final SmartGrantRevocationCollaborator revocation = mock(SmartGrantRevocationCollaborator.class);
    private final ReportProviderRoleService service = new ReportProviderRoleService(security, roles,
            new UserAdminTargetValidator(security, sites, targetRoles, mock(SecurityDao.class), privileges, configuredRoles));
    private MockedStatic<LogAction> audit;

    @BeforeEach
    void prepare() {
        ReflectionTestUtils.setField(service, "entityManager", entityManager);
        when(user.getLoggedInProviderNo()).thenReturn("999990");
        when(configuredRoles.findAllOrderByRole()).thenReturn(ReportProviderRoleService.CLINICAL_ROLES.stream()
                .map(name -> {
                    SecRole role = new SecRole();
                    role.setName(name);
                    return role;
                }).toList());
        when(entityManager.createQuery(anyString(), eq(Secuserrole.class))).thenReturn(assignments);
        service.setSmartGrantRevocationCollaborator(revocation);
        audit = mockStatic(LogAction.class);
    }

    @AfterEach
    void closeAudit() {
        audit.close();
    }

    private void allow() {
        when(security.hasPrivilege(user, "_admin.userAdmin", "w", null)).thenReturn(true);
        provider("999998");
    }

    private void provider(String number) {
        when(entityManager.find(ProviderData.class, number, LockModeType.PESSIMISTIC_WRITE)).thenReturn(new ProviderData());
    }

    private static Secuserrole assignment(int id, String name) {
        Secuserrole row = new Secuserrole();
        row.setId(id);
        row.setRoleName(name);
        return row;
    }

    private void restrictDoctor() {
        SecObjPrivilege grant = new SecObjPrivilege();
        grant.setId(new SecObjPrivilegePrimaryKey("doctor", "_admin.billing"));
        grant.setPrivilege("w");
        when(privileges.findByObjectName("_admin.%")).thenReturn(List.of(grant));
    }

    private void assertDenied(String number, String role) {
        assertThatThrownBy(() -> service.update(user, number, role)).isInstanceOf(SecurityException.class);
        var request = Map.of(number, role);
        assertThatThrownBy(() -> service.add(user, request)).isInstanceOf(SecurityException.class);
        verifyNoInteractions(roles, assignments, revocation);
        audit.verifyNoInteractions();
    }

    @Test
    void shouldRefuseAllWrites_whenCallerHasOnlyReportRead() {
        assertThat(service.canManage(null)).isFalse();
        assertThat(service.canManage(user)).isFalse();
        assertDenied("999998", "doctor");
        verifyNoInteractions(entityManager);
    }

    @Test
    void shouldRejectSelfAndFullAdminTargets_whenUserAdministrationIsDelegated() {
        allow();
        assertThat(service.canManage(user)).isTrue();
        provider("999990");
        assertDenied("999990", "nurse");
        SecUserRole admin = new SecUserRole("admin", "999998");
        admin.setActive(true);
        when(targetRoles.getUserRoles("999998")).thenReturn(List.of(admin));
        assertDenied("999998", "nurse");
    }

    @Test
    void shouldRejectAnotherSite_whenAdministratorIsSiteScoped() {
        allow();
        when(security.hasPrivilegeOrThrow(user, "_site_access_privacy", "r", null)).thenReturn(true);
        when(sites.findActiveSiteIdsByProviderNo("999990")).thenReturn(Set.of(1));
        when(sites.findActiveSiteIdsByProviderNo("999998")).thenReturn(Set.of(2));
        try (var properties = mockStatic(IsPropertiesOn.class)) {
            properties.when(IsPropertiesOn::isMultisitesEnable).thenReturn(true);
            assertDenied("999998", "nurse");
        }
    }

    @Test
    void shouldRejectDoctor_whenItsGrantsExceedTheDelegatedCeiling() {
        allow();
        restrictDoctor();
        assertDenied("999998", "doctor");
    }

    @Test
    void shouldPreserveAllRows_whenLaterClinicalRoleExceedsTheCeiling() {
        allow();
        restrictDoctor();
        when(assignments.getResultList()).thenReturn(List.of(assignment(1, "nurse"), assignment(2, "doctor")));
        assertThatThrownBy(() -> service.update(user, "999998", "resident")).isInstanceOf(SecurityException.class);
        verifyNoInteractions(roles, revocation);
        audit.verifyNoInteractions();
    }

    @Test
    void shouldRefuseWholeBatch_whenLaterProviderIsOutOfScope() {
        allow();
        provider("999990");
        var batch = new LinkedHashMap<String, String>();
        batch.put("999998", "resident");
        batch.put("999990", "nurse");
        assertThatThrownBy(() -> service.add(user, batch)).isInstanceOf(SecurityException.class);
        verify(assignments).getResultList();
        verifyNoInteractions(roles, revocation);
        audit.verifyNoInteractions();
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "-1", "123abc", "１２３"})
    void shouldRefuseInvalidProvider_beforeReadingAssignments(String number) {
        allow();
        assertThatThrownBy(() -> service.update(user, number, "nurse")).isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(entityManager, roles);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"admin", "doctor,admin", "", "Doctor", "<script>"})
    void shouldRefuseInvalidRoles_beforeReadingAssignments(String role) {
        allow();
        assertThatThrownBy(() -> service.update(user, "999998", role)).isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(roles);
    }

    @Test
    void shouldRefuseUpdate_whenNoClinicalRoleExists() {
        allow();
        when(assignments.getResultList()).thenReturn(List.of(assignment(1, null), assignment(2, "other program")));
        assertThatThrownBy(() -> service.update(user, "999998", "doctor")).isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(roles, revocation);
        audit.verifyNoInteractions();
    }

    @Test
    void shouldAuditOnlyClinicalChanges_whenFullAdminUpdatesMultipleAssignments() {
        provider("999998");
        when(security.hasPrivilege(user, "_admin", "w", null)).thenReturn(true);
        assertThat(service.canManage(user)).isTrue();
        Secuserrole nurse = assignment(1, "nurse");
        when(assignments.getResultList()).thenReturn(List.of(nurse, assignment(2, "admin"), assignment(3, "resident")));
        // The DAO updates the managed entity in place.
        doAnswer(call -> {
            nurse.setRoleName("doctor");
            return null;
        }).when(roles).updateRoleName(1, "doctor");
        service.update(user, "999998", "doctor");
        var order = inOrder(configuredRoles, entityManager, assignments, roles);
        order.verify(configuredRoles).lockRoleAdministration();
        order.verify(entityManager).find(ProviderData.class, "999998", LockModeType.PESSIMISTIC_WRITE);
        order.verify(assignments).setParameter("provider", "999998");
        order.verify(assignments).setLockMode(LockModeType.PESSIMISTIC_WRITE);
        order.verify(assignments).getResultList();
        order.verify(roles).updateRoleName(1, "doctor");
        order.verify(roles).updateRoleName(3, "doctor");
        verifyNoMoreInteractions(roles);
        audit.verify(() -> LogAction.addLogStrict(user, LogConst.UPDATE, LogConst.CON_ROLE, "999998|nurse>doctor", null, null));
        audit.verify(() -> LogAction.addLogStrict(user, LogConst.UPDATE, LogConst.CON_ROLE, "999998|resident>doctor", null, null));
        audit.verifyNoMoreInteractions();
        verify(revocation).revokeByProviderNo("999998", "PROVIDER_OR_ROLE_CHANGED");
    }

    @Test
    void shouldValidateEntireBatch_beforeAnyWrite() {
        allow();
        var batch = new LinkedHashMap<String, String>();
        batch.put("999998", "doctor");
        batch.put("999997", "admin");
        assertThatThrownBy(() -> service.add(user, batch)).isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(roles, revocation);
        audit.verifyNoInteractions();
    }

    @Test
    void shouldCreateAllowedRole_whenProviderHasNone() {
        allow();
        service.add(user, Map.of("999998", "resident"));
        var saved = ArgumentCaptor.forClass(Secuserrole.class);
        verify(roles).save(saved.capture());
        assertThat(saved.getValue().getRoleName()).isEqualTo("resident");
        assertThat(saved.getValue().getProviderNo()).isEqualTo("999998");
        assertThat(saved.getValue().getActiveyn()).isNull();
        audit.verify(() -> LogAction.addLogStrict(user, LogConst.ADD, LogConst.CON_ROLE, "999998|resident", null, null));
    }

    @Test
    void shouldPropagateAuditFailure_beforeRevokingGrants() {
        allow();
        var failure = new IllegalStateException("audit unavailable");
        audit.when(() -> LogAction.addLogStrict(user, LogConst.ADD, LogConst.CON_ROLE, "999998|nurse", null, null))
                .thenThrow(failure);
        var request = Map.of("999998", "nurse");
        assertThatThrownBy(() -> service.add(user, request)).isSameAs(failure);
        verifyNoInteractions(revocation);
    }

    @Test
    void shouldPreserveExistingAssignments_whenAddingRoles() {
        allow();
        when(assignments.getResultList()).thenReturn(List.of(new Secuserrole()));
        service.add(user, Map.of("999998", "doctor"));
        verifyNoInteractions(roles, revocation);
        audit.verifyNoInteractions();
    }

    @Test
    void shouldRefuseUnknownProvider_whenAddingRoles() {
        when(security.hasPrivilege(user, "_admin", "w", null)).thenReturn(true);
        var request = Map.of("0", "doctor");
        assertThatThrownBy(() -> service.add(user, request)).isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(roles);
    }

    @Test
    void shouldRevokeSmartAndOntarioOneIdGrants_whenClinicalRolesChange() {
        allow();
        var oneIdLifecycle = mock(OneIdLifecycleInvalidationService.class);
        service.setOneIdLifecycleInvalidationService(oneIdLifecycle);
        service.setSmartFeatureAvailability(
                new SmartFeatureAvailability(() -> "ON"));

        Secuserrole clinical = assignment(1, "nurse");
        Secuserrole current = assignment(2, "doctor");
        when(assignments.getResultList()).thenReturn(List.of(current), List.of(current, clinical));

        service.update(user, "999998", "doctor");
        verify(roles, never()).updateRoleName(any(), any());
        verifyNoInteractions(revocation, oneIdLifecycle);
        audit.verifyNoInteractions();

        service.update(user, "999998", "doctor");
        verify(roles).updateRoleName(1, "doctor");
        verify(roles, never()).updateRoleName(eq(2), any());
        verify(revocation).revokeByProviderNo("999998", "PROVIDER_OR_ROLE_CHANGED");
        verify(oneIdLifecycle).onProviderOrRoleChanged("999998", "999990", null);

        provider("999997");
        when(assignments.getResultList()).thenReturn(List.of());
        service.add(user, Map.of("999997", "resident"));
        verify(revocation).revokeByProviderNo("999997", "PROVIDER_OR_ROLE_CHANGED");
        verify(oneIdLifecycle).onProviderOrRoleChanged("999997", "999990", null);
    }

    @Test
    void shouldSkipOneIdRevocationOutsideOntario_whenClinicalRolesChange() {
        allow();
        var oneIdLifecycle = mock(OneIdLifecycleInvalidationService.class);
        service.setOneIdLifecycleInvalidationService(oneIdLifecycle);
        service.setSmartFeatureAvailability(
                new SmartFeatureAvailability(() -> "BC"));

        Secuserrole clinical = assignment(1, "nurse");
        when(assignments.getResultList()).thenReturn(List.of(clinical));

        service.update(user, "999998", "doctor");
        verify(revocation).revokeByProviderNo("999998", "PROVIDER_OR_ROLE_CHANGED");
        verifyNoInteractions(oneIdLifecycle);
    }

    @Test
    void shouldResolveRevocationCollaboratorsViaObjectProviders_whenDirectBeansUnset() {
        allow();
        var oneIdLifecycle = mock(OneIdLifecycleInvalidationService.class);
        @SuppressWarnings("unchecked")
        ObjectProvider<SmartGrantRevocationCollaborator> smartProvider =
                mock(ObjectProvider.class);
        @SuppressWarnings("unchecked")
        ObjectProvider<OneIdLifecycleInvalidationService> oneIdProvider =
                mock(ObjectProvider.class);
        @SuppressWarnings("unchecked")
        ObjectProvider<SmartFeatureAvailability> availProvider =
                mock(ObjectProvider.class);
        when(smartProvider.getIfAvailable()).thenReturn(revocation);
        when(oneIdProvider.getIfAvailable()).thenReturn(oneIdLifecycle);
        when(availProvider.getIfAvailable()).thenReturn(
                new SmartFeatureAvailability(() -> "ON"));

        service.setSmartGrantRevocationCollaborator(null);
        service.add(user, Map.of("999998", "nurse"));
        verifyNoInteractions(revocation, oneIdLifecycle);

        service.setSmartRevocationProvider(smartProvider);
        service.setOneIdLifecycleProvider(oneIdProvider);
        service.setAvailabilityProvider(availProvider);

        Secuserrole clinical = assignment(1, "nurse");
        when(assignments.getResultList()).thenReturn(List.of(clinical));

        service.update(user, "999998", "doctor");
        verify(revocation).revokeByProviderNo("999998", "PROVIDER_OR_ROLE_CHANGED");
        verify(oneIdLifecycle).onProviderOrRoleChanged("999998", "999990", null);

        // When Ontario is active but OneIdLifecycleInvalidationService is unavailable, still succeeds cleanly.
        when(oneIdProvider.getIfAvailable()).thenReturn(null);
        service.update(user, "999998", "resident");
        verify(revocation, times(2)).revokeByProviderNo("999998", "PROVIDER_OR_ROLE_CHANGED");
    }
}
