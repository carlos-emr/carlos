/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.admin.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

import jakarta.servlet.http.HttpServletRequest;

import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.PMmodule.model.SecUserRole;
import io.github.carlos_emr.carlos.admin.service.ProviderPrivilegeService;
import io.github.carlos_emr.carlos.admin.service.ProviderPrivilegeService.PrivilegeWriteResult;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdLifecycleInvalidationService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Pins which providers {@link ProviderPrivilege2Action} names to ONE ID after a privilege write.
 *
 * <p>A privilege row belongs to one provider (the page's {@code roleUserGroup1}) or to a role
 * ({@code roleUserGroup}). ONE ID must hear about the provider, or about every holder of the role,
 * so that their ONE ID grants are checked again; it used to be sent a parameter the page never
 * posts, and so revoked nothing.</p>
 *
 * @since 2026-12-10
 */
@Tag("unit")
@Tag("security")
@Tag("admin")
@Tag("oneid")
@DisplayName("Provider Privilege tells ONE ID about the provider or role it changed")
class ProviderPrivilege2ActionOneIdUnitTest extends CarlosUnitTestBase {

    private static final String ADMIN_NO = "999998";

    private SecurityInfoManager securityInfoManager;
    private ProviderPrivilegeService providerPrivilegeService;
    private OneIdLifecycleInvalidationService lifecycle;
    private List<String> roleLookups;
    private List<SecUserRole> holders;
    private LoggedInInfo loggedInInfo;
    private MockedStatic<ServletActionContext> servletActionContextMock;
    private MockedStatic<LoggedInInfo> loggedInInfoMock;
    private MockHttpServletRequest request;

    @BeforeEach
    void setUp() {
        securityInfoManager = mock(SecurityInfoManager.class);
        providerPrivilegeService = mock(ProviderPrivilegeService.class);
        lifecycle = mock(OneIdLifecycleInvalidationService.class);
        roleLookups = new ArrayList<>();
        holders = new ArrayList<>();
        loggedInInfo = mock(LoggedInInfo.class);
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn(ADMIN_NO);
        when(securityInfoManager.hasPrivilege(eq(loggedInInfo), eq("_admin"), eq("w"), isNull())).thenReturn(true);
        when(providerPrivilegeService.addPrivileges(any(), anyString(), anyList(), any(), any()))
                .thenAnswer(inv -> {
                    List<ProviderPrivilegeService.PrivilegeGrant> grants = inv.getArgument(2);
                    return new PrivilegeWriteResult("added", true,
                            grants.stream().map(ProviderPrivilegeService.PrivilegeGrant::objectName).toList());
                });
        when(providerPrivilegeService.deletePrivilege(any(), any(), any(), any(), any()))
                .thenReturn(new PrivilegeWriteResult("deleted", true));
        when(providerPrivilegeService.updatePrivilege(any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(new PrivilegeWriteResult("updated", true));

        request = new MockHttpServletRequest("POST", "/carlos/admin/providerPrivilege");
        request.setRemoteAddr("192.0.2.10");
        MockHttpServletResponse response = new MockHttpServletResponse();
        servletActionContextMock = mockStatic(ServletActionContext.class);
        servletActionContextMock.when(ServletActionContext::getRequest).thenReturn(request);
        servletActionContextMock.when(ServletActionContext::getResponse).thenReturn(response);
        loggedInInfoMock = mockStatic(LoggedInInfo.class);
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(loggedInInfo);
    }

    @AfterEach
    void tearDown() {
        loggedInInfoMock.close();
        servletActionContextMock.close();
    }

    private ProviderPrivilege2Action action(boolean oneIdWired) {
        Function<String, List<SecUserRole>> roleHolders = roleName -> {
            roleLookups.add(roleName);
            return holders;
        };
        return new ProviderPrivilege2Action(securityInfoManager, providerPrivilegeService,
                () -> oneIdWired ? lifecycle : null, roleHolders);
    }

    private void holder(String providerNo) {
        SecUserRole role = new SecUserRole();
        role.setRoleName("doctor");
        role.setProviderNo(providerNo);
        holders.add(role);
    }

    @Test
    @DisplayName("should tell ONE ID about the provider a privilege was added for")
    void shouldNotifyTheProvider_whenAPrivilegeIsAddedForOneProvider() throws Exception {
        request.setParameter("submit", "Add");
        request.setParameter("roleUserGroup", "");
        request.setParameter("roleUserGroup1", "101");
        request.setParameter("object$_oneid.use", "_oneid.use");

        assertThat(action(true).execute()).isEqualTo(ActionSupport.SUCCESS);

        verify(providerPrivilegeService).addPrivileges(eq(loggedInInfo), eq("101"), anyList(), any(), any());
        verify(lifecycle).onProviderOrRoleChanged("101", ADMIN_NO, "192.0.2.10");
        verifyNoMoreInteractions(lifecycle);
    }

    @Test
    @DisplayName("should tell ONE ID about every holder of a role whose privilege row was deleted")
    void shouldNotifyEveryHolder_whenARolePrivilegeIsDeleted() throws Exception {
        holder("101");
        holder("102");
        holder("101");
        request.setParameter("submit", "Delete");
        request.setParameter("roleUserGroup", "doctor");
        request.setParameter("objectName", "_oneid.use");

        action(true).execute();

        assertThat(roleLookups).containsExactly("doctor");
        verify(lifecycle).onProviderOrRoleChanged("101", ADMIN_NO, "192.0.2.10");
        verify(lifecycle).onProviderOrRoleChanged("102", ADMIN_NO, "192.0.2.10");
        // The row's owner is also sent as a provider number; a role name matches no ONE ID link.
        verify(lifecycle).onProviderOrRoleChanged("doctor", ADMIN_NO, "192.0.2.10");
        verifyNoMoreInteractions(lifecycle);
    }

    @Test
    @DisplayName("should tell ONE ID about the owner of a privilege row that was updated")
    void shouldNotifyTheRowOwner_whenAPrivilegeIsUpdated() throws Exception {
        request.setParameter("buttonUpdate", "Update");
        request.setParameter("roleUserGroup", " 101 ");
        request.setParameter("objectName", "_oneid.use");
        request.setParameter("privilege", "r");

        action(true).execute();

        verify(lifecycle).onProviderOrRoleChanged("101", ADMIN_NO, "192.0.2.10");
        verifyNoMoreInteractions(lifecycle);
    }

    @Test
    @DisplayName("should send ONE ID nothing when the service refused the write and changed no row")
    void shouldSendNothing_whenTheWriteChangedNoRow() throws Exception {
        holder("101");
        when(providerPrivilegeService.deletePrivilege(any(), any(), any(), any(), any()))
                .thenReturn(new PrivilegeWriteResult("not deleted", false));
        request.setParameter("submit", "Delete");
        request.setParameter("roleUserGroup", "doctor");
        request.setParameter("objectName", "_oneid.use");

        assertThat(action(true).execute()).isEqualTo(ActionSupport.SUCCESS);

        assertThat(request.getAttribute(ProviderPrivilege2Action.MESSAGE_ATTRIBUTE)).isEqualTo("not deleted");
        assertThat(roleLookups).isEmpty();
        verifyNoInteractions(lifecycle);
    }

    @Test
    @DisplayName("should still tell the other holders and show the saved change when ONE ID fails for one provider")
    void shouldNotifyTheRemainingHolders_whenOneProviderFails() throws Exception {
        holder("101");
        holder("102");
        doThrow(new IllegalStateException("ONE ID store unavailable"))
                .when(lifecycle).onProviderOrRoleChanged("doctor", ADMIN_NO, "192.0.2.10");
        doThrow(new IllegalStateException("ONE ID store unavailable"))
                .when(lifecycle).onProviderOrRoleChanged("101", ADMIN_NO, "192.0.2.10");
        request.setParameter("submit", "Delete");
        request.setParameter("roleUserGroup", "doctor");
        request.setParameter("objectName", "_oneid.use");

        assertThat(action(true).execute()).isEqualTo(ActionSupport.SUCCESS);

        assertThat(request.getAttribute(ProviderPrivilege2Action.MESSAGE_ATTRIBUTE)).isEqualTo("deleted");
        verify(lifecycle).onProviderOrRoleChanged("doctor", ADMIN_NO, "192.0.2.10");
        verify(lifecycle).onProviderOrRoleChanged("101", ADMIN_NO, "192.0.2.10");
        verify(lifecycle).onProviderOrRoleChanged("102", ADMIN_NO, "192.0.2.10");
        verifyNoMoreInteractions(lifecycle);
    }

    @Test
    @DisplayName("should still tell the row owner when the role holders cannot be read")
    void shouldNotifyTheRowOwner_whenRoleHoldersCannotBeRead() throws Exception {
        request.setParameter("buttonUpdate", "Update");
        request.setParameter("roleUserGroup", "101");
        request.setParameter("objectName", "_oneid.use");
        request.setParameter("privilege", "r");
        ProviderPrivilege2Action failingHolders = new ProviderPrivilege2Action(securityInfoManager,
                providerPrivilegeService, () -> lifecycle, roleName -> {
                    throw new IllegalStateException("role table unavailable");
                });

        assertThat(failingHolders.execute()).isEqualTo(ActionSupport.SUCCESS);

        verify(lifecycle).onProviderOrRoleChanged("101", ADMIN_NO, "192.0.2.10");
        verifyNoMoreInteractions(lifecycle);
    }

    @Test
    @DisplayName("should show the saved change when the ONE ID lifecycle service cannot be found")
    void shouldReturnSuccess_whenTheLifecycleLookupFails() throws Exception {
        request.setParameter("submit", "Delete");
        request.setParameter("roleUserGroup", "doctor");
        request.setParameter("objectName", "_oneid.use");
        ProviderPrivilege2Action failingLookup = new ProviderPrivilege2Action(securityInfoManager,
                providerPrivilegeService, () -> {
                    throw new IllegalStateException("context closed");
                }, roleName -> holders);

        assertThat(failingLookup.execute()).isEqualTo(ActionSupport.SUCCESS);

        assertThat(request.getAttribute(ProviderPrivilege2Action.MESSAGE_ATTRIBUTE)).isEqualTo("deleted");
        verifyNoInteractions(lifecycle);
    }

    @Test
    @DisplayName("should send ONE ID nothing and look up no role where ONE ID is not wired")
    void shouldSendNothing_whereOneIdIsNotWired() throws Exception {
        request.setParameter("submit", "Delete");
        request.setParameter("roleUserGroup", "doctor");
        request.setParameter("objectName", "_oneid.use");

        action(false).execute();

        verify(providerPrivilegeService).deletePrivilege(eq(loggedInInfo), eq("doctor"), eq("_oneid.use"), any(), any());
        assertThat(roleLookups).isEmpty();
        verifyNoInteractions(lifecycle);
    }

    @Test
    @DisplayName("should send ONE ID nothing when the request names no write it recognizes")
    void shouldSendNothing_whenNoWriteIsRecognized() throws Exception {
        request.setParameter("submit", "Something else");
        request.setParameter("roleUserGroup", "doctor");

        action(true).execute();

        verify(providerPrivilegeService, never()).deletePrivilege(any(), any(), any(), any(), any());
        assertThat(roleLookups).isEmpty();
        verifyNoInteractions(lifecycle);
    }

    @Test
    @DisplayName("should revoke SMART grants for row owner and all role holders outside Ontario when ONE ID is absent")
    void shouldRevokeSmartGrantsForProviderAndRoleHolders_whenOneIdIsNotWired() throws Exception {
        holder("101");
        holder("102");
        var smartRevocation = mock(
                io.github.carlos_emr.carlos.integration.smart.service.SmartGrantRevocationCollaborator.class);
        request.setParameter("submit", "Delete");
        request.setParameter("roleUserGroup", "doctor");
        request.setParameter("objectName", "_demographic");
        ProviderPrivilege2Action nonOntarioAction = new ProviderPrivilege2Action(
                securityInfoManager, providerPrivilegeService, () -> null, () -> smartRevocation, roleName -> holders);

        assertThat(nonOntarioAction.execute()).isEqualTo(ActionSupport.SUCCESS);

        verify(smartRevocation).revokeByProviderNo("doctor", "PROVIDER_OR_ROLE_CHANGED");
        verify(smartRevocation).revokeByProviderNo("101", "PROVIDER_OR_ROLE_CHANGED");
        verify(smartRevocation).revokeByProviderNo("102", "PROVIDER_OR_ROLE_CHANGED");
        verifyNoMoreInteractions(smartRevocation);
        verifyNoInteractions(lifecycle);
    }

    @Test
    @DisplayName("should revoke patient-scoped SMART grants when _all patient lockout row changes")
    void shouldRevokePatientSmartGrants_whenAllPatientLockoutChanges() throws Exception {
        var smartRevocation = mock(
                io.github.carlos_emr.carlos.integration.smart.service.SmartGrantRevocationCollaborator.class);
        request.setParameter("submit", "Add");
        request.setParameter("roleUserGroup", "_all");
        request.setParameter("object$Name1", "_demographic$12345");
        request.setParameter("privilege$Name1$o", "o");
        request.setParameter("object$_edoc", "_edoc");
        request.setParameter("privilege$_edoc$r", "r");
        when(providerPrivilegeService.addPrivileges(any(), eq("_all"), anyList(), any(), any()))
                .thenReturn(new PrivilegeWriteResult("added", true, List.of("_demographic$12345")));
        ProviderPrivilege2Action allAction = new ProviderPrivilege2Action(
                securityInfoManager, providerPrivilegeService, () -> lifecycle, () -> smartRevocation,
                roleName -> {
                    roleLookups.add(roleName);
                    return holders;
                });

        assertThat(allAction.execute()).isEqualTo(ActionSupport.SUCCESS);

        verify(smartRevocation).revokeByDemographicNo(12345, "PATIENT_LOCKOUT_CHANGED");
        verifyNoMoreInteractions(smartRevocation);
        assertThat(roleLookups).isEmpty();
    }

    @Test
    @DisplayName("should revoke all SMART grants when a global _all security object row changes")
    void shouldRevokeAllSmartGrants_whenGlobalAllPrivilegeChanges() throws Exception {
        var smartRevocation = mock(
                io.github.carlos_emr.carlos.integration.smart.service.SmartGrantRevocationCollaborator.class);
        request.setParameter("buttonUpdate", "Update");
        request.setParameter("roleUserGroup", "_all");
        request.setParameter("objectName", "_edoc");
        request.setParameter("privilege$o", "o");
        ProviderPrivilege2Action allAction = new ProviderPrivilege2Action(
                securityInfoManager, providerPrivilegeService, () -> null, () -> smartRevocation, roleName -> holders);

        assertThat(allAction.execute()).isEqualTo(ActionSupport.SUCCESS);

        verify(smartRevocation).revokeAll("GLOBAL_PRIVILEGE_CHANGED");
        verifyNoMoreInteractions(smartRevocation);
    }

    @Test
    @DisplayName("should survive SMART revocation lookup and runtime failures while guarding malformed _all object names")
    void shouldSurviveSmartRevocationFailuresAndMalformedAllObjects_whenPrivilegeChanges() throws Exception {
        // 1. smartRevocationLookup throws and revokeByProviderNo throws: action still succeeds and notifies ONE ID.
        holder("101");
        request.setParameter("submit", "Delete");
        request.setParameter("roleUserGroup", "doctor");
        request.setParameter("objectName", "_demographic");
        ProviderPrivilege2Action failingLookup = new ProviderPrivilege2Action(
                securityInfoManager, providerPrivilegeService, () -> lifecycle,
                () -> {
                    throw new IllegalStateException("smart bean unavailable");
                },
                roleName -> holders);
        assertThat(failingLookup.execute()).isEqualTo(ActionSupport.SUCCESS);

        var throwingSmart = mock(
                io.github.carlos_emr.carlos.integration.smart.service.SmartGrantRevocationCollaborator.class);
        org.mockito.Mockito.doThrow(new IllegalStateException("db lock"))
                .when(throwingSmart).revokeByProviderNo(any(), any());
        ProviderPrivilege2Action failingProviderRevoke = new ProviderPrivilege2Action(
                securityInfoManager, providerPrivilegeService, () -> null, () -> throwingSmart, roleName -> holders);
        assertThat(failingProviderRevoke.execute()).isEqualTo(ActionSupport.SUCCESS);

        // 2. _all with null smartRevocation collaborator returns cleanly.
        request.removeAllParameters();
        request.setParameter("submit", "Delete");
        request.setParameter("roleUserGroup", "_all");
        request.setParameter("objectName", "_demographic$12345");
        ProviderPrivilege2Action nullSmartAll = new ProviderPrivilege2Action(
                securityInfoManager, providerPrivilegeService, () -> lifecycle, () -> null, roleName -> holders);
        assertThat(nullSmartAll.execute()).isEqualTo(ActionSupport.SUCCESS);

        // 3a. _all patient-scoped revocation failure is caught and logged safely.
        org.mockito.Mockito.doThrow(new IllegalStateException("patient revoke err"))
                .when(throwingSmart).revokeByDemographicNo(eq(12345), any());
        request.removeAllParameters();
        request.setParameter("submit", "Add");
        request.setParameter("roleUserGroup", "_all");
        request.setParameter("object$Name1", "_demographic$12345");
        request.setParameter("privilege$Name1$o", "o");
        ProviderPrivilege2Action throwingPatientAll = new ProviderPrivilege2Action(
                securityInfoManager, providerPrivilegeService, () -> null, () -> throwingSmart, roleName -> holders);
        assertThat(throwingPatientAll.execute()).isEqualTo(ActionSupport.SUCCESS);
        verify(throwingSmart).revokeByDemographicNo(12345, "PATIENT_LOCKOUT_CHANGED");

        // 3b. _all global revocation failure plus malformed $ suffixes, blank custom Name1, null objectName, and null submit.
        org.mockito.Mockito.doThrow(new IllegalStateException("global revoke err"))
                .when(throwingSmart).revokeAll(any());
        request.removeAllParameters();
        request.setParameter("submit", "Add");
        request.setParameter("roleUserGroup", "_all");
        request.setParameter("object$Name1", "   ");
        request.setParameter("object$$999", "on");
        request.setParameter("object$_demographic$", "on");
        request.setParameter("object$_demographic$abc", "on");
        request.setParameter("privilege$_demographic$abc$o", "o");
        ProviderPrivilege2Action throwingAll = new ProviderPrivilege2Action(
                securityInfoManager, providerPrivilegeService, () -> null, () -> throwingSmart, roleName -> holders);
        assertThat(throwingAll.execute()).isEqualTo(ActionSupport.SUCCESS);
        verify(throwingSmart).revokeAll("GLOBAL_PRIVILEGE_CHANGED");

        // _all Delete with missing objectName triggers empty-object-list global revocation; POST with no submit is a no-op.
        request.removeAllParameters();
        request.setParameter("submit", "Delete");
        request.setParameter("roleUserGroup", "_all");
        assertThat(throwingAll.execute()).isEqualTo(ActionSupport.SUCCESS);

        request.removeAllParameters();
        assertThat(throwingAll.execute()).isEqualTo(ActionSupport.SUCCESS);
    }
}
