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
package io.github.carlos_emr.carlos.admin.web;

import java.util.List;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.admin.gate.ViewProviderUpdateProvider2Action;
import io.github.carlos_emr.carlos.admin.gate.ViewSecurityUpdateSecurity2Action;
import io.github.carlos_emr.carlos.admin.service.UserAdminTargetValidator;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.daos.security.SecuserroleDao;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.managers.SecurityManager;
import io.github.carlos_emr.carlos.model.security.Secuserrole;
import io.github.carlos_emr.carlos.security.MfaActions2Action;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Authorization tests for staff roles, login administration, and MFA changes.
 *
 * @since 2026-12-06
 */
@Tag("unit")
@Tag("security")
@Tag("admin")
@DisplayName("Staff role and login administration")
@Isolated("Temporarily sets multisites property")
class AdminPrivilegeBoundaryAndMultisiteUnitTest extends CarlosUnitTestBase {

    private SecurityInfoManager securityInfoManager;
    private UserAdminTargetValidator targetValidator;
    private SecuserroleDao secuserroleDao;
    private LoggedInInfo actor;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private MockedStatic<ServletActionContext> servletCtx;
    private MockedStatic<LoggedInInfo> loggedInInfoStatic;
    private String previousMultisites;

    @BeforeEach
    void setUp() {
        previousMultisites = CarlosProperties.getInstance().getProperty("multisites");
        CarlosProperties.getInstance().setProperty("multisites", "on");

        securityInfoManager = createAndRegisterMock(SecurityInfoManager.class);
        targetValidator = createAndRegisterMock(UserAdminTargetValidator.class);
        when(targetValidator.changeStaffLogin(any(), any()))
                .thenAnswer(call -> call.<java.util.function.Supplier<?>>getArgument(1).get());
        secuserroleDao = createAndRegisterMock(SecuserroleDao.class);
        actor = mock(LoggedInInfo.class);
        when(actor.getLoggedInProviderNo()).thenReturn("100");

        request = new MockHttpServletRequest("POST", "/admin/test");
        response = new MockHttpServletResponse();
        servletCtx = mockStatic(ServletActionContext.class);
        servletCtx.when(ServletActionContext::getRequest).thenReturn(request);
        servletCtx.when(ServletActionContext::getResponse).thenReturn(response);
        loggedInInfoStatic = mockStatic(LoggedInInfo.class);
        loggedInInfoStatic.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(actor);
    }

    @AfterEach
    void tearDown() {
        loggedInInfoStatic.close();
        servletCtx.close();
        if (previousMultisites == null) {
            CarlosProperties.getInstance().remove("multisites");
        } else {
            CarlosProperties.getInstance().setProperty("multisites", previousMultisites);
        }
    }

    @Nested
    @DisplayName("ProviderRole2Action server-side validation")
    class ProviderRoleValidation {

        @BeforeEach
        void grantUserAdmin() {
            when(securityInfoManager.hasPrivilege(actor, "_admin.userAdmin", "r", null)).thenReturn(true);
            when(securityInfoManager.hasPrivilege(actor, "_admin.userAdmin", "w", null)).thenReturn(true);
        }

        @Test
        void shouldRefuseOutOfScopeProvider_whenSubmittingRoleAdd() {
            request.setParameter("submit", "Add");
            request.setParameter("providerId", "999998");
            request.setParameter("roleNew", "doctor");
            when(targetValidator.mayAdministerProvider(actor, "999998")).thenReturn(false);

            ProviderRole2Action action = new ProviderRole2Action(securityInfoManager, targetValidator, secuserroleDao);

            assertThatThrownBy(action::execute)
                    .isInstanceOf(SecurityException.class)
                    .hasMessage(UserAdminTargetValidator.OUT_OF_SCOPE);
        }

        @Test
        void shouldRefuseUnassignableRole_whenSubmittingPrimaryRoleChange() {
            request.setParameter("buttonSetPrimaryRole", "Update Primary EMR Role");
            request.setParameter("primaryRoleProvider", "200");
            request.setParameter("primaryRoleRole", "admin");
            when(targetValidator.mayAdministerProvider(actor, "200")).thenReturn(true);
            when(targetValidator.mayAssignRole(actor, "admin")).thenReturn(false);

            ProviderRole2Action action = new ProviderRole2Action(securityInfoManager, targetValidator, secuserroleDao);

            assertThatThrownBy(action::execute)
                    .isInstanceOf(SecurityException.class)
                    .hasMessage(UserAdminTargetValidator.OUT_OF_SCOPE);
        }

        @Test
        @SuppressWarnings("deprecation")
        void shouldProtectTheSameStaffAccount_whenUsingTheOriginalPublicConstructor() {
            request.setParameter("submit", "Add");
            request.setParameter("providerId", "protected");
            request.setParameter("roleNew", "doctor");
            when(targetValidator.mayAdministerProvider(actor, "protected")).thenReturn(false);
            ProviderRole2Action action = new ProviderRole2Action(securityInfoManager);

            assertThatThrownBy(action::execute).isInstanceOf(SecurityException.class)
                    .hasMessage(UserAdminTargetValidator.OUT_OF_SCOPE);
        }

        @Test
        void shouldAcceptFullWidthAssignmentIdAndRefuseOverflow_whenEditingAnOwnedRole() throws Exception {
            request.setParameter("buttonUpdate", "Update");
            request.setParameter("providerId", "200");
            request.setParameter("roleNew", "doctor");
            when(targetValidator.mayAdministerProvider(actor, "200")).thenReturn(true);
            when(targetValidator.mayAssignRole(actor, "doctor")).thenReturn(true);
            Secuserrole existing = new Secuserrole();
            existing.setProviderNo("200");
            existing.setRoleName("doctor");
            when(secuserroleDao.findById(Integer.MAX_VALUE)).thenReturn(existing);
            ProviderRole2Action action = new ProviderRole2Action(securityInfoManager, targetValidator, secuserroleDao);

            request.setParameter("roleId", " 2147483647 ");
            assertThat(action.execute()).isEqualTo(ActionSupport.SUCCESS);
            assertThat(request.getAttribute("clinicRoleChange")).isEqualTo(
                    new ProviderRole2Action.RoleChange("200", "doctor", Integer.MAX_VALUE));

            request.setParameter("roleId", "2147483648");
            assertThat(action.execute()).isEqualTo(ActionSupport.NONE);
            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
        }

        @Test
        void shouldRejectWith400_whenRoleIdBelongsToDifferentProvider() throws Exception {
            request.setParameter("buttonUpdate", "Update");
            request.setParameter("providerId", "200");
            request.setParameter("roleNew", "doctor");
            request.setParameter("roleId", "77");
            when(targetValidator.mayAdministerProvider(actor, "200")).thenReturn(true);
            when(targetValidator.mayAssignRole(actor, "doctor")).thenReturn(true);
            Secuserrole other = new Secuserrole();
            other.setId(77);
            other.setProviderNo("300");
            other.setRoleName("nurse");
            when(secuserroleDao.findById(77)).thenReturn(other);

            ProviderRole2Action action = new ProviderRole2Action(securityInfoManager, targetValidator, secuserroleDao);

            assertThat(action.execute()).isEqualTo(ActionSupport.NONE);
            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
        }

        @Test
        void shouldRejectWith400_whenRoleIdIsNonNumeric() throws Exception {
            request.setParameter("submit", "Delete");
            request.setParameter("providerId", "200");
            request.setParameter("roleNew", "-");
            request.setParameter("roleId", "not-a-number");
            when(targetValidator.mayAdministerProvider(actor, "200")).thenReturn(true);

            ProviderRole2Action action = new ProviderRole2Action(securityInfoManager, targetValidator, secuserroleDao);

            assertThat(action.execute()).isEqualTo(ActionSupport.NONE);
            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
        }

        @Test
        void shouldAllowInScopeRoleUpdate_whenRoleIdMatchesTargetProvider() throws Exception {
            request.setParameter("buttonUpdate", "Update");
            request.setParameter("providerId", "200");
            request.setParameter("roleNew", "nurse");
            request.setParameter("roleId", "77");
            when(targetValidator.mayAdministerProvider(actor, "200")).thenReturn(true);
            when(targetValidator.mayAssignRole(actor, "nurse")).thenReturn(true);
            when(targetValidator.mayAssignRole(actor, "doctor")).thenReturn(true);
            Secuserrole owned = new Secuserrole();
            owned.setId(77);
            owned.setProviderNo("200");
            owned.setRoleName("doctor");
            when(secuserroleDao.findById(77)).thenReturn(owned);

            ProviderRole2Action action = new ProviderRole2Action(securityInfoManager, targetValidator, secuserroleDao);

            assertThat(action.execute()).isEqualTo(ActionSupport.SUCCESS);
        }

        @Test
        void shouldCoverRoleIdNullMissingAndUnassignableExistingBranches_inProviderRole2Action() throws Exception {
            when(targetValidator.mayAdministerProvider(actor, "200")).thenReturn(true);

            // Non-primary unassignable target role -> SecurityException
            request.setParameter("submit", "Add");
            request.setParameter("providerId", "200");
            request.setParameter("roleNew", "admin");
            when(targetValidator.mayAssignRole(actor, "admin")).thenReturn(false);
            ProviderRole2Action badNewRole = new ProviderRole2Action(securityInfoManager, targetValidator, secuserroleDao);
            assertThatThrownBy(badNewRole::execute)
                    .isInstanceOf(SecurityException.class)
                    .hasMessage(UserAdminTargetValidator.OUT_OF_SCOPE);

            // Blank roleId skips lookup -> SUCCESS
            request.removeAllParameters();
            request.setParameter("submit", "Add");
            request.setParameter("providerId", "200");
            request.setParameter("roleNew", "doctor");
            request.setParameter("roleId", "   ");
            when(targetValidator.mayAssignRole(actor, "doctor")).thenReturn(true);
            assertThat(new ProviderRole2Action(securityInfoManager, targetValidator, secuserroleDao).execute())
                    .isEqualTo(ActionSupport.SUCCESS);

            // Missing roleId row -> 400
            request.setParameter("roleId", "999");
            when(secuserroleDao.findById(999)).thenReturn(null);
            assertThat(new ProviderRole2Action(securityInfoManager, targetValidator, secuserroleDao).execute())
                    .isEqualTo(ActionSupport.NONE);
            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);

            // Owned role row with null roleName -> SUCCESS
            response = new MockHttpServletResponse();
            servletCtx.when(ServletActionContext::getResponse).thenReturn(response);
            Secuserrole nullNameRole = new Secuserrole();
            nullNameRole.setId(88);
            nullNameRole.setProviderNo("200");
            nullNameRole.setRoleName(null);
            when(secuserroleDao.findById(88)).thenReturn(nullNameRole);
            request.setParameter("roleId", "88");
            assertThat(new ProviderRole2Action(securityInfoManager, targetValidator, secuserroleDao).execute())
                    .isEqualTo(ActionSupport.SUCCESS);

            // Owned role row holding unassignable admin role -> SecurityException
            Secuserrole privilegedExisting = new Secuserrole();
            privilegedExisting.setId(89);
            privilegedExisting.setProviderNo("200");
            privilegedExisting.setRoleName("admin");
            when(secuserroleDao.findById(89)).thenReturn(privilegedExisting);
            request.setParameter("roleId", "89");
            ProviderRole2Action privAction = new ProviderRole2Action(securityInfoManager, targetValidator, secuserroleDao);
            assertThatThrownBy(privAction::execute)
                    .isInstanceOf(SecurityException.class)
                    .hasMessage(UserAdminTargetValidator.OUT_OF_SCOPE);
        }
    }

    @Nested
    @DisplayName("Provider, login and MFA access")
    class TargetAndSiteBoundaries {

        @Test
        void shouldRefuseCrossSiteSites_inProviderAddAndProviderUpdate() {
            when(securityInfoManager.hasPrivilege(actor, "_admin.userAdmin", "w", null)).thenReturn(true);
            when(targetValidator.isSiteScoped(actor)).thenReturn(true);
            when(targetValidator.mayAdministerProvider(actor, "200")).thenReturn(true);
            when(targetValidator.mayAssignSites(actor, List.of(1, 2))).thenReturn(false);

            request.setParameter("provider_no", "200");
            request.setParameter("sites", new String[]{"1", "2"});

            ProviderAddARecord2Action addAction = new ProviderAddARecord2Action(securityInfoManager, targetValidator);
            ProviderUpdate2Action updateAction = new ProviderUpdate2Action(securityInfoManager, targetValidator);

            assertThatThrownBy(addAction::execute)
                    .isInstanceOf(SecurityException.class)
                    .hasMessage(UserAdminTargetValidator.OUT_OF_SCOPE);
            assertThatThrownBy(updateAction::execute)
                    .isInstanceOf(SecurityException.class)
                    .hasMessage(UserAdminTargetValidator.OUT_OF_SCOPE);
        }

        @Test
        void shouldRefuseOutOfScopeProvider_inViewGatesAndMfaReset() {
            when(securityInfoManager.hasPrivilege(actor, "_admin.userAdmin", "r", null)).thenReturn(true);
            when(securityInfoManager.hasPrivilege(actor, "_admin.userAdmin", "w", null)).thenReturn(true);
            when(targetValidator.mayAdministerLogin(actor, 42)).thenReturn(false);
            when(targetValidator.mayAdministerProvider(actor, "999998")).thenReturn(false);

            request.setMethod("GET");
            request.setParameter("keyword", "42");
            assertThatThrownBy(() -> new ViewSecurityUpdateSecurity2Action().execute())
                    .isInstanceOf(SecurityException.class)
                    .hasMessage(UserAdminTargetValidator.OUT_OF_SCOPE);

            request.setParameter("keyword", "999998");
            assertThatThrownBy(() -> new ViewProviderUpdateProvider2Action().execute())
                    .isInstanceOf(SecurityException.class)
                    .hasMessage(UserAdminTargetValidator.OUT_OF_SCOPE);

            SecurityManager securityManager = mock(SecurityManager.class);
            io.github.carlos_emr.carlos.security.AccountAccessRevocationService revocations =
                    mock(io.github.carlos_emr.carlos.security.AccountAccessRevocationService.class);
            Security adminSec = new Security();
            adminSec.setProviderNo("999998");
            when(securityManager.find(actor, 42)).thenReturn(adminSec);

            request.setMethod("POST");
            request.setParameter("method", MfaActions2Action.METHOD_RESET_MFA);
            request.setParameter("securityId", "42");
            MfaActions2Action mfaAction = new MfaActions2Action(
                    securityManager, securityInfoManager, revocations, targetValidator);

            assertThatThrownBy(mfaAction::execute)
                    .isInstanceOf(SecurityException.class)
                    .hasMessage(UserAdminTargetValidator.OUT_OF_SCOPE);
            verifyNoInteractions(revocations);
        }

        @Test
        void shouldCoverProviderAddAndUpdateSiteBranches_whenMultisiteToggledOrSitesInvalid() throws Exception {
            when(securityInfoManager.hasPrivilege(actor, "_admin.userAdmin", "w", null)).thenReturn(true);
            when(targetValidator.isSiteScoped(actor)).thenReturn(true);
            when(targetValidator.mayAdministerProvider(actor, "200")).thenReturn(true);
            when(targetValidator.mayAdministerProvider(actor, "999")).thenReturn(false);
            when(targetValidator.mayAssignSites(actor, List.of(1))).thenReturn(true);

            // ProviderUpdate out-of-scope target provider -> SecurityException
            request.setParameter("provider_no", "999");
            ProviderUpdate2Action outOfScopeUpdate = new ProviderUpdate2Action(securityInfoManager, targetValidator);
            assertThatThrownBy(outOfScopeUpdate::execute)
                    .isInstanceOf(SecurityException.class)
                    .hasMessage(UserAdminTargetValidator.OUT_OF_SCOPE);

            // Invalid site identifier -> 400 on both ProviderAdd and ProviderUpdate
            request.setParameter("provider_no", "200");
            request.setParameter("sites", new String[]{"not-a-number"});
            assertThat(new ProviderAddARecord2Action(securityInfoManager, targetValidator).execute())
                    .isEqualTo(ActionSupport.NONE);
            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);

            response = new MockHttpServletResponse();
            servletCtx.when(ServletActionContext::getResponse).thenReturn(response);
            assertThat(new ProviderUpdate2Action(securityInfoManager, targetValidator).execute())
                    .isEqualTo(ActionSupport.NONE);
            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);

            // Valid in-scope site -> SUCCESS on both
            response = new MockHttpServletResponse();
            servletCtx.when(ServletActionContext::getResponse).thenReturn(response);
            request.setParameter("sites", new String[]{"1"});
            assertThat(new ProviderAddARecord2Action(securityInfoManager, targetValidator).execute())
                    .isEqualTo(ActionSupport.SUCCESS);
            assertThat(new ProviderUpdate2Action(securityInfoManager, targetValidator).execute())
                    .isEqualTo(ActionSupport.SUCCESS);

            // Null sites under site-scoped multisite -> SUCCESS on both
            request.removeParameter("sites");
            assertThat(new ProviderAddARecord2Action(securityInfoManager, targetValidator).execute())
                    .isEqualTo(ActionSupport.SUCCESS);
            assertThat(new ProviderUpdate2Action(securityInfoManager, targetValidator).execute())
                    .isEqualTo(ActionSupport.SUCCESS);

            // Multisite disabled -> skips site validation on both
            CarlosProperties.getInstance().setProperty("multisites", "off");
            assertThat(new ProviderAddARecord2Action(securityInfoManager, targetValidator).execute())
                    .isEqualTo(ActionSupport.SUCCESS);
            assertThat(new ProviderUpdate2Action(securityInfoManager, targetValidator).execute())
                    .isEqualTo(ActionSupport.SUCCESS);
        }

        @Test
        void shouldAuthorizeAFullWidthLoginIdBeforeSelectingItForDisplay() throws Exception {
            when(securityInfoManager.hasPrivilege(actor, "_admin.userAdmin", "r", null)).thenReturn(true);
            when(targetValidator.mayAdministerLogin(actor, Integer.MAX_VALUE)).thenReturn(true);
            request.setParameter("keyword", Integer.toString(Integer.MAX_VALUE));
            assertThat(new ViewSecurityUpdateSecurity2Action().execute()).isEqualTo("success");
            assertThat(request.getAttribute("securityEditId")).isEqualTo(Integer.MAX_VALUE);
            verify(targetValidator).mayAdministerLogin(actor, Integer.MAX_VALUE);
        }
    }
}
