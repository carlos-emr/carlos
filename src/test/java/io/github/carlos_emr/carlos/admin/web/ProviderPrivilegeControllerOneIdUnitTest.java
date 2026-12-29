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

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.PMmodule.dao.SecUserRoleDao;
import io.github.carlos_emr.carlos.PMmodule.model.SecUserRole;
import io.github.carlos_emr.carlos.admin.service.ProviderPrivilegeService;
import io.github.carlos_emr.carlos.admin.service.ProviderPrivilegeService.PrivilegeWriteResult;
import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdLifecycleInvalidationService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Pins which providers {@link ProviderPrivilegeController} names to ONE ID after a privilege write.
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
class ProviderPrivilegeControllerOneIdUnitTest extends CarlosUnitTestBase {

    private static final String ADMIN_NO = "999998";

    private SecurityInfoManager securityInfoManager;
    private ProviderPrivilegeService providerPrivilegeService;
    private OneIdLifecycleInvalidationService lifecycle;
    private List<String> roleLookups;
    private List<SecUserRole> holders;
    private LoggedInInfo loggedInInfo;
    private MockedStatic<CurrentRequest> servletActionContextMock;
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
                .thenReturn(new PrivilegeWriteResult("added", true));
        when(providerPrivilegeService.deletePrivilege(any(), any(), any(), any(), any()))
                .thenReturn(new PrivilegeWriteResult("deleted", true));
        when(providerPrivilegeService.updatePrivilege(any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(new PrivilegeWriteResult("updated", true));

        request = new MockHttpServletRequest("POST", "/carlos/admin/providerPrivilege");
        request.setRemoteAddr("192.0.2.10");
        MockHttpServletResponse response = new MockHttpServletResponse();
        servletActionContextMock = mockStatic(CurrentRequest.class);
        servletActionContextMock.when(CurrentRequest::getRequest).thenReturn(request);
        servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);
        loggedInInfoMock = mockStatic(LoggedInInfo.class);
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(loggedInInfo);
    }

    @AfterEach
    void tearDown() {
        loggedInInfoMock.close();
        servletActionContextMock.close();
    }

    private ProviderPrivilegeController action(boolean oneIdWired) {
        Function<String, List<SecUserRole>> roleHolders = roleName -> {
            roleLookups.add(roleName);
            return holders;
        };
        return new ProviderPrivilegeController(securityInfoManager, providerPrivilegeService,
                () -> oneIdWired ? lifecycle : null, roleHolders);
    }

    private void holder(String providerNo) {
        SecUserRole role = new SecUserRole();
        role.setRoleName("doctor");
        role.setActive(true);
        role.setProviderNo(providerNo);
        holders.add(role);
    }

    @Test
    @DisplayName("should refuse a privilege edit without a logged-in actor")
    void shouldRejectPrivilegeEdit_whenSessionIsMissing() {
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(null);
        request.setParameter("submit", "Delete");
        org.assertj.core.api.Assertions.assertThatThrownBy(action(true)::execute)
                .isInstanceOf(SecurityException.class);
        verifyNoInteractions(providerPrivilegeService, lifecycle);
    }

    @Test
    @DisplayName("should skip ONE ID recipient lookup for the wildcard role")
    void shouldSkipOneIdNotification_whenWildcardChanges() throws Exception {
        request.setParameter("submit", "Delete");
        request.setParameter("roleUserGroup", "_ALL");
        request.setParameter("objectName", "_edoc");
        assertThat(action(true).execute()).isEqualTo(PageSupport.SUCCESS);
        assertThat(roleLookups).isEmpty();
        verifyNoInteractions(lifecycle);
    }

    @Test
    @DisplayName("should still notify a direct provider when Spring has no role holders for that name")
    void shouldNotifyProvider_whenRoleLookupReturnsNull() throws Exception {
        request.setParameter("submit", "Delete");
        request.setParameter("roleUserGroup", "101");
        request.setParameter("objectName", "_oneid.use");
        when(providerPrivilegeService.deletePrivilege(any(), any(), any(), any(), any()))
                .thenReturn(new PrivilegeWriteResult(null, true));
        SecUserRoleDao roles = createAndRegisterMock(SecUserRoleDao.class);
        when(roles.getSecUserRolesByRoleName("101")).thenReturn(null);
        try (var lookup = mockStatic(OneIdProviderChangeInterceptor.class)) {
            lookup.when(OneIdProviderChangeInterceptor::lookupLifecycleService).thenReturn(lifecycle);
            assertThat(new ProviderPrivilegeController(securityInfoManager, providerPrivilegeService).execute())
                    .isEqualTo(PageSupport.SUCCESS);
        }
        verify(roles).getSecUserRolesByRoleName("101");
        verify(lifecycle).onProviderOrRoleChanged("101", ADMIN_NO, "192.0.2.10");
        verifyNoMoreInteractions(lifecycle);
    }

    @Test
    @DisplayName("should tell ONE ID about the provider a privilege was added for")
    void shouldNotifyTheProvider_whenAPrivilegeIsAddedForOneProvider() throws Exception {
        request.setParameter("submit", "Add");
        request.setParameter("roleUserGroup", "");
        request.setParameter("roleUserGroup1", "101");
        request.setParameter("object$_oneid.use", "_oneid.use");

        assertThat(action(true).execute()).isEqualTo(PageSupport.SUCCESS);

        verify(providerPrivilegeService).addPrivileges(eq(loggedInInfo), eq("101"), anyList(), any(), any());
        verify(lifecycle).onProviderOrRoleChanged("101", ADMIN_NO, "192.0.2.10");
        verifyNoMoreInteractions(lifecycle);
    }

    @Test
    @DisplayName("should tell ONE ID about every active holder of a role whose privilege row was deleted")
    void shouldNotifyEveryHolder_whenARolePrivilegeIsDeleted() throws Exception {
        holder("101");
        holder("102");
        holder("101");
        holder("103");
        holders.getLast().setActive(false);
        holders.add(null);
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

        assertThat(action(true).execute()).isEqualTo(PageSupport.SUCCESS);

        assertThat(request.getAttribute(ProviderPrivilegeController.MESSAGE_ATTRIBUTE)).isEqualTo("not deleted");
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

        assertThat(action(true).execute()).isEqualTo(PageSupport.SUCCESS);

        assertThat(request.getAttribute(ProviderPrivilegeController.MESSAGE_ATTRIBUTE)).isEqualTo("deleted");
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
        ProviderPrivilegeController failingHolders = new ProviderPrivilegeController(securityInfoManager,
                providerPrivilegeService, () -> lifecycle, roleName -> {
                    throw new IllegalStateException("role table unavailable");
                });

        assertThat(failingHolders.execute()).isEqualTo(PageSupport.SUCCESS);

        verify(lifecycle).onProviderOrRoleChanged("101", ADMIN_NO, "192.0.2.10");
        verifyNoMoreInteractions(lifecycle);
    }

    @Test
    @DisplayName("should show the saved change when the ONE ID lifecycle service cannot be found")
    void shouldReturnSuccess_whenTheLifecycleLookupFails() throws Exception {
        request.setParameter("submit", "Delete");
        request.setParameter("roleUserGroup", "doctor");
        request.setParameter("objectName", "_oneid.use");
        ProviderPrivilegeController failingLookup = new ProviderPrivilegeController(securityInfoManager,
                providerPrivilegeService, () -> {
                    throw new IllegalStateException("context closed");
                }, roleName -> holders);

        assertThat(failingLookup.execute()).isEqualTo(PageSupport.SUCCESS);

        assertThat(request.getAttribute(ProviderPrivilegeController.MESSAGE_ATTRIBUTE)).isEqualTo("deleted");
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
}
