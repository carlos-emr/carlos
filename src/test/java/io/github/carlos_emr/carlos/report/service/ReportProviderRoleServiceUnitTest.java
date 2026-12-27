/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.report.service;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.daos.security.SecuserroleDao;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.model.security.Secuserrole;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

@Tag("unit") @Tag("security")
class ReportProviderRoleServiceUnitTest {
    SecurityInfoManager security;
    SecuserroleDao roles;
    ProviderDao providers;
    LoggedInInfo user;
    ReportProviderRoleService service;
    @BeforeEach void prepare() {
        security=mock(SecurityInfoManager.class); roles=mock(SecuserroleDao.class);
        providers=mock(ProviderDao.class); user=mock(LoggedInInfo.class);
        service=new ReportProviderRoleService(security,roles,providers);
    }
    void allow() {
        when(security.hasPrivilege(user,"_admin.userAdmin","w",null)).thenReturn(true);
        when(providers.getProvider("999998")).thenReturn(new Provider());
    }
    @Test void shouldRefuseAllWrites_whenCallerHasOnlyReportRead() {
        assertThatThrownBy(()->service.update(user,"999998","doctor")).isInstanceOf(SecurityException.class);
        assertThatThrownBy(()->service.add(user,Map.of("999998","doctor"))).isInstanceOf(SecurityException.class);
        verifyNoInteractions(roles,providers);
    }
    @ParameterizedTest @ValueSource(strings={"admin","doctor,admin","", "Doctor", "<script>"})
    void shouldRefuseInvalidRolesBeforeReadingAssignments(String role) {
        allow();
        assertThatThrownBy(()->service.update(user,"999998",role)).isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(roles);
    }
    @Test void shouldUpdateOnlyClinicalAssignments_whenProviderAlsoHasAdminRole() {
        allow();
        Secuserrole clinical=new Secuserrole(); clinical.setId(1); clinical.setRoleName("nurse");
        Secuserrole admin=new Secuserrole(); admin.setId(2); admin.setRoleName("admin");
        when(roles.findByProviderNo("999998")).thenReturn(List.of(clinical,admin));
        service.update(user,"999998","doctor");
        verify(roles).updateRoleName(1,"doctor"); verify(roles,never()).updateRoleName(eq(2),any());
    }
    @Test void shouldValidateEntireBatchBeforeAnyWrite() {
        allow(); var batch=new LinkedHashMap<String,String>();
        batch.put("999998","doctor"); batch.put("999997","admin");
        assertThatThrownBy(()->service.add(user,batch)).isInstanceOf(IllegalArgumentException.class);
        verify(roles,never()).save(any());
    }
    @Test void shouldCreateAllowedRole_whenProviderHasNone() {
        allow(); service.add(user,Map.of("999998","resident"));
        var saved=org.mockito.ArgumentCaptor.forClass(Secuserrole.class);verify(roles).save(saved.capture());
        assertThat(saved.getValue().getRoleName()).isEqualTo("resident");
        assertThat(saved.getValue().getProviderNo()).isEqualTo("999998");
    }
    @Test void shouldPreserveExistingAssignments_whenAddingRoles() {
        allow();when(roles.findByProviderNo("999998")).thenReturn(List.of(new Secuserrole()));
        service.add(user,Map.of("999998","doctor"));verify(roles,never()).save(any());
    }
    @Test void shouldRefuseUnknownProvider() {
        when(security.hasPrivilege(user,"_admin","w",null)).thenReturn(true);
        assertThatThrownBy(()->service.add(user,Map.of("0","doctor"))).isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(roles);
    }

    @Test void shouldRevokeSmartAndOntarioOneIdGrants_whenClinicalRolesChange() {
        allow();
        when(user.getLoggedInProviderNo()).thenReturn("999990");
        var smartRevocation = mock(io.github.carlos_emr.carlos.integration.smart.service.SmartGrantRevocationCollaborator.class);
        var oneIdLifecycle = mock(io.github.carlos_emr.carlos.integration.oneid.service.OneIdLifecycleInvalidationService.class);
        service.setSmartGrantRevocationCollaborator(smartRevocation);
        service.setOneIdLifecycleInvalidationService(oneIdLifecycle);
        service.setSmartFeatureAvailability(
                new io.github.carlos_emr.carlos.integration.smart.config.SmartFeatureAvailability(() -> "ON"));

        Secuserrole clinical = new Secuserrole();
        clinical.setId(1);
        clinical.setRoleName("nurse");
        Secuserrole current = new Secuserrole();
        current.setId(2);
        current.setRoleName("doctor");
        when(roles.findByProviderNo("999998")).thenReturn(List.of(current), List.of(current, clinical));

        service.update(user, "999998", "doctor");
        verify(roles, never()).updateRoleName(any(), any());
        verifyNoInteractions(smartRevocation, oneIdLifecycle);

        service.update(user, "999998", "doctor");
        verify(roles).updateRoleName(1, "doctor");
        verify(roles, never()).updateRoleName(eq(2), any());
        verify(smartRevocation).revokeByProviderNo("999998", "PROVIDER_OR_ROLE_CHANGED");
        verify(oneIdLifecycle).onProviderOrRoleChanged("999998", "999990", null);

        when(providers.getProvider("999997")).thenReturn(new Provider());
        when(roles.findByProviderNo("999997")).thenReturn(List.of());
        service.add(user, Map.of("999997", "resident"));
        verify(smartRevocation).revokeByProviderNo("999997", "PROVIDER_OR_ROLE_CHANGED");
        verify(oneIdLifecycle).onProviderOrRoleChanged("999997", "999990", null);
    }

    @Test void shouldSkipOneIdRevocationOutsideOntario_whenClinicalRolesChange() {
        allow();
        var smartRevocation = mock(io.github.carlos_emr.carlos.integration.smart.service.SmartGrantRevocationCollaborator.class);
        var oneIdLifecycle = mock(io.github.carlos_emr.carlos.integration.oneid.service.OneIdLifecycleInvalidationService.class);
        service.setSmartGrantRevocationCollaborator(smartRevocation);
        service.setOneIdLifecycleInvalidationService(oneIdLifecycle);
        service.setSmartFeatureAvailability(
                new io.github.carlos_emr.carlos.integration.smart.config.SmartFeatureAvailability(() -> "BC"));

        Secuserrole clinical = new Secuserrole();
        clinical.setId(1);
        clinical.setRoleName("nurse");
        when(roles.findByProviderNo("999998")).thenReturn(List.of(clinical));

        service.update(user, "999998", "doctor");
        verify(smartRevocation).revokeByProviderNo("999998", "PROVIDER_OR_ROLE_CHANGED");
        verifyNoInteractions(oneIdLifecycle);
    }

    @Test void shouldResolveRevocationCollaboratorsViaObjectProviders_whenDirectBeansUnset() {
        allow();
        when(user.getLoggedInProviderNo()).thenReturn("999990");
        var smartRevocation = mock(io.github.carlos_emr.carlos.integration.smart.service.SmartGrantRevocationCollaborator.class);
        var oneIdLifecycle = mock(io.github.carlos_emr.carlos.integration.oneid.service.OneIdLifecycleInvalidationService.class);
        @SuppressWarnings("unchecked")
        org.springframework.beans.factory.ObjectProvider<io.github.carlos_emr.carlos.integration.smart.service.SmartGrantRevocationCollaborator> smartProvider =
                mock(org.springframework.beans.factory.ObjectProvider.class);
        @SuppressWarnings("unchecked")
        org.springframework.beans.factory.ObjectProvider<io.github.carlos_emr.carlos.integration.oneid.service.OneIdLifecycleInvalidationService> oneIdProvider =
                mock(org.springframework.beans.factory.ObjectProvider.class);
        @SuppressWarnings("unchecked")
        org.springframework.beans.factory.ObjectProvider<io.github.carlos_emr.carlos.integration.smart.config.SmartFeatureAvailability> availProvider =
                mock(org.springframework.beans.factory.ObjectProvider.class);
        when(smartProvider.getIfAvailable()).thenReturn(smartRevocation);
        when(oneIdProvider.getIfAvailable()).thenReturn(oneIdLifecycle);
        when(availProvider.getIfAvailable()).thenReturn(
                new io.github.carlos_emr.carlos.integration.smart.config.SmartFeatureAvailability(() -> "ON"));

        service.setSmartRevocationProvider(smartProvider);
        service.setOneIdLifecycleProvider(oneIdProvider);
        service.setAvailabilityProvider(availProvider);

        Secuserrole clinical = new Secuserrole();
        clinical.setId(1);
        clinical.setRoleName("nurse");
        when(roles.findByProviderNo("999998")).thenReturn(List.of(clinical));

        service.update(user, "999998", "doctor");
        verify(smartRevocation).revokeByProviderNo("999998", "PROVIDER_OR_ROLE_CHANGED");
        verify(oneIdLifecycle).onProviderOrRoleChanged("999998", "999990", null);

        // When Ontario is active but OneIdLifecycleInvalidationService is unavailable, still succeeds cleanly.
        when(oneIdProvider.getIfAvailable()).thenReturn(null);
        service.update(user, "999998", "resident");
        verify(smartRevocation, times(2)).revokeByProviderNo("999998", "PROVIDER_OR_ROLE_CHANGED");
    }
}
