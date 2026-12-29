/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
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

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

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
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.admin.gate.ViewProviderUpdateProviderController;
import io.github.carlos_emr.carlos.admin.gate.ViewSecurityUpdateSecurityController;
import io.github.carlos_emr.carlos.admin.service.UserAdminTargetValidator;
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.dao.MyGroupDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderSiteDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.commn.web.GroupPreferenceController;
import io.github.carlos_emr.carlos.daos.security.SecuserroleDao;
import io.github.carlos_emr.carlos.managers.ProviderManager2;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.managers.SecurityManager;
import io.github.carlos_emr.carlos.model.security.Secuserrole;
import io.github.carlos_emr.carlos.provider.web.ProviderPropertyController;
import io.github.carlos_emr.carlos.security.MfaController;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.util.LabelValueBean;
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
 * Security boundary unit tests across admin role/provider/group/MFA/preference actions
 * covering #6546, #6603, #6612, #6726, and #6811.
 *
 * @since 2026-12-06
 */
@Tag("unit")
@Tag("web")
@Tag("security")
@Tag("admin")
@DisplayName("Admin privilege ceiling, multisite scope, and preference security")
@Isolated("Temporarily sets multisites property")
class AdminPrivilegeBoundaryAndMultisiteUnitTest extends CarlosUnitTestBase {

    private SecurityInfoManager securityInfoManager;
    private UserAdminTargetValidator targetValidator;
    private SecuserroleDao secuserroleDao;
    private LoggedInInfo actor;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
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
        loggedInInfoStatic = mockStatic(LoggedInInfo.class);
        loggedInInfoStatic.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(actor);
    }

    @AfterEach
    void tearDown() {
        loggedInInfoStatic.close();
        if (previousMultisites == null) {
            CarlosProperties.getInstance().remove("multisites");
        } else {
            CarlosProperties.getInstance().setProperty("multisites", previousMultisites);
        }
    }

    @Nested
    @DisplayName("ProviderRoleController server-side validation")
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

            ProviderRoleController action = new ProviderRoleController(securityInfoManager, targetValidator, secuserroleDao);

            assertThatThrownBy(() -> action.execute(request, response))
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

            ProviderRoleController action = new ProviderRoleController(securityInfoManager, targetValidator, secuserroleDao);

            assertThatThrownBy(() -> action.execute(request, response))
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
            ProviderRoleController action = newController(ProviderRoleController.class, securityInfoManager);

            assertThatThrownBy(() -> action.execute(request, response)).isInstanceOf(SecurityException.class)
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
            when(targetValidator.mayManageExistingRole(actor, "doctor")).thenReturn(true);
            when(secuserroleDao.findById(Integer.MAX_VALUE)).thenReturn(existing);
            ProviderRoleController action = new ProviderRoleController(securityInfoManager, targetValidator, secuserroleDao);

            request.setParameter("roleId", " 2147483647 ");
            assertThat(action.execute(request, response)).isEqualTo(PageSupport.SUCCESS);
            verify(secuserroleDao).findById(Integer.MAX_VALUE);
            verify(targetValidator).mayManageExistingRole(actor, "doctor");

            request.setParameter("roleId", "2147483648");
            assertThat(action.execute(request, response)).isEqualTo(PageSupport.NONE);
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

            ProviderRoleController action = new ProviderRoleController(securityInfoManager, targetValidator, secuserroleDao);

            assertThat(action.execute(request, response)).isEqualTo(PageSupport.NONE);
            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
        }

        @Test
        void shouldRejectWith400_whenRoleIdIsNonNumeric() throws Exception {
            request.setParameter("submit", "Delete");
            request.setParameter("providerId", "200");
            request.setParameter("roleNew", "-");
            request.setParameter("roleId", "not-a-number");
            when(targetValidator.mayAdministerProvider(actor, "200")).thenReturn(true);

            ProviderRoleController action = new ProviderRoleController(securityInfoManager, targetValidator, secuserroleDao);

            assertThat(action.execute(request, response)).isEqualTo(PageSupport.NONE);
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
            when(targetValidator.mayManageExistingRole(actor, "doctor")).thenReturn(true);
            Secuserrole owned = new Secuserrole();
            owned.setId(77);
            owned.setProviderNo("200");
            owned.setRoleName("doctor");
            when(secuserroleDao.findById(77)).thenReturn(owned);

            ProviderRoleController action = new ProviderRoleController(securityInfoManager, targetValidator, secuserroleDao);

            assertThat(action.execute(request, response)).isEqualTo(PageSupport.SUCCESS);
        }

        @Test
        void shouldCoverRoleIdNullMissingAndUnassignableExistingBranches_inProviderRoleController() throws Exception {
            when(targetValidator.mayAdministerProvider(actor, "200")).thenReturn(true);

            // Non-primary unassignable target role -> SecurityException
            request.setParameter("submit", "Add");
            request.setParameter("providerId", "200");
            request.setParameter("roleNew", "admin");
            when(targetValidator.mayAssignRole(actor, "admin")).thenReturn(false);
            ProviderRoleController badNewRole = new ProviderRoleController(securityInfoManager, targetValidator, secuserroleDao);
            assertThatThrownBy(() -> badNewRole.execute(request, response))
                    .isInstanceOf(SecurityException.class)
                    .hasMessage(UserAdminTargetValidator.OUT_OF_SCOPE);

            // Blank roleId skips lookup -> SUCCESS
            request.removeAllParameters();
            request.setParameter("submit", "Add");
            request.setParameter("providerId", "200");
            request.setParameter("roleNew", "doctor");
            request.setParameter("roleId", "   ");
            when(targetValidator.mayAssignRole(actor, "doctor")).thenReturn(true);
            assertThat(new ProviderRoleController(securityInfoManager, targetValidator, secuserroleDao).execute(request, response))
                    .isEqualTo(PageSupport.SUCCESS);

            // Add never reads the row's roleId, so a row that no longer exists does not refuse it
            request.setParameter("roleId", "999");
            when(secuserroleDao.findById(999)).thenReturn(null);
            assertThat(new ProviderRoleController(securityInfoManager, targetValidator, secuserroleDao).execute(request, response))
                    .isEqualTo(PageSupport.SUCCESS);

            // Missing roleId row on Delete -> 400
            request.setParameter("submit", "Delete");
            assertThat(new ProviderRoleController(securityInfoManager, targetValidator, secuserroleDao).execute(request, response))
                    .isEqualTo(PageSupport.NONE);
            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);

            // Owned role row with null roleName -> SUCCESS
            response = new MockHttpServletResponse();
            Secuserrole nullNameRole = new Secuserrole();
            nullNameRole.setId(88);
            nullNameRole.setProviderNo("200");
            nullNameRole.setRoleName(null);
            when(secuserroleDao.findById(88)).thenReturn(nullNameRole);
            request.setParameter("roleId", "88");
            assertThat(new ProviderRoleController(securityInfoManager, targetValidator, secuserroleDao).execute(request, response))
                    .isEqualTo(PageSupport.SUCCESS);

            // Owned role row holding unassignable admin role -> SecurityException
            Secuserrole privilegedExisting = new Secuserrole();
            privilegedExisting.setId(89);
            privilegedExisting.setProviderNo("200");
            privilegedExisting.setRoleName("admin");
            when(secuserroleDao.findById(89)).thenReturn(privilegedExisting);
            request.setParameter("roleId", "89");
            ProviderRoleController privAction = new ProviderRoleController(securityInfoManager, targetValidator, secuserroleDao);
            assertThatThrownBy(() -> privAction.execute(request, response))
                    .isInstanceOf(SecurityException.class)
                    .hasMessage(UserAdminTargetValidator.OUT_OF_SCOPE);
        }

        @Test
        @DisplayName("Add from a row holding a role above the delegate's ceiling adds; Update and Delete of that row are refused")
        void shouldAddAssignableRole_fromARowHoldingARoleAboveTheDelegatesCeiling() throws Exception {
            when(targetValidator.mayAdministerProvider(actor, "200")).thenReturn(true);
            when(targetValidator.mayAssignRole(actor, "receptionist")).thenReturn(true);
            when(targetValidator.mayManageExistingRole(actor, "doctor")).thenReturn(false);
            Secuserrole aboveCeiling = new Secuserrole();
            aboveCeiling.setId(90);
            aboveCeiling.setProviderNo("200");
            aboveCeiling.setRoleName("doctor");
            when(secuserroleDao.findById(90)).thenReturn(aboveCeiling);

            // The row's form posts its own roleId and roleOld with every button.
            request.setParameter("providerId", "200");
            request.setParameter("roleNew", "receptionist");
            request.setParameter("roleId", "90");
            request.setParameter("roleOld", "doctor");

            request.setParameter("submit", "Add");
            assertThat(new ProviderRoleController(securityInfoManager, targetValidator, secuserroleDao).execute(request, response))
                    .isEqualTo(PageSupport.SUCCESS);
            verify(secuserroleDao, never()).findById(90);

            request.setParameter("submit", "Delete");
            assertThatThrownBy(() -> new ProviderRoleController(securityInfoManager, targetValidator, secuserroleDao).execute(request, response))
                    .isInstanceOf(SecurityException.class)
                    .hasMessage(UserAdminTargetValidator.OUT_OF_SCOPE);

            request.removeParameter("submit");
            request.setParameter("buttonUpdate", "Update");
            assertThatThrownBy(() -> new ProviderRoleController(securityInfoManager, targetValidator, secuserroleDao).execute(request, response))
                    .isInstanceOf(SecurityException.class)
                    .hasMessage(UserAdminTargetValidator.OUT_OF_SCOPE);
        }

        @Test
        @DisplayName("the page's fixed Add word skips the row's roleId in every language; any other submit still has it checked")
        void shouldSkipTheRowCheck_onlyForTheFixedAddWord() throws Exception {
            when(targetValidator.mayAdministerProvider(actor, "200")).thenReturn(true);
            when(targetValidator.mayAssignRole(actor, "receptionist")).thenReturn(true);
            when(targetValidator.mayManageExistingRole(actor, "doctor")).thenReturn(false);
            Secuserrole aboveCeiling = new Secuserrole();
            aboveCeiling.setId(90);
            aboveCeiling.setProviderNo("200");
            aboveCeiling.setRoleName("doctor");
            when(secuserroleDao.findById(90)).thenReturn(aboveCeiling);
            request.setParameter("providerId", "200");
            request.setParameter("roleNew", "receptionist");
            request.setParameter("roleId", "90");
            request.setParameter("roleOld", "doctor");

            // A French page labels the button "Ajouter" and still posts Add: the row is not read.
            request.addPreferredLocale(java.util.Locale.FRENCH);
            request.setParameter("submit", "Add");
            assertThat(new ProviderRoleController(securityInfoManager, targetValidator, secuserroleDao).execute(request, response))
                    .isEqualTo(PageSupport.SUCCESS);
            verify(secuserroleDao, never()).findById(90);

            // The label itself is no word the page posts: the row is checked.
            request.setParameter("submit", "Ajouter");
            assertThatThrownBy(() -> new ProviderRoleController(securityInfoManager, targetValidator, secuserroleDao).execute(request, response))
                    .isInstanceOf(SecurityException.class)
                    .hasMessage(UserAdminTargetValidator.OUT_OF_SCOPE);

            // Without a roleId there is no row to check.
            request.setParameter("roleId", "");
            assertThat(new ProviderRoleController(securityInfoManager, targetValidator, secuserroleDao).execute(request, response))
                    .isEqualTo(PageSupport.SUCCESS);
        }

        @Test
        void shouldRejectMixedOrBlankMutationIntentsAndMissingRoleId_inProviderRoleController() throws Exception {
            when(targetValidator.mayAdministerProvider(actor, "200")).thenReturn(true);
            when(targetValidator.mayAssignRole(actor, "doctor")).thenReturn(true);
            when(targetValidator.mayManageExistingRole(actor, "doctor")).thenReturn(true);

            // Mixed: empty buttonSetPrimaryRole= alongside buttonUpdate (Codex P1 bypass) -> 400
            request.setParameter("buttonSetPrimaryRole", "");
            request.setParameter("primaryRoleProvider", "200");
            request.setParameter("primaryRoleRole", "doctor");
            request.setParameter("buttonUpdate", "Update");
            request.setParameter("providerId", "999");
            request.setParameter("roleNew", "admin");
            assertThat(new ProviderRoleController(securityInfoManager, targetValidator, secuserroleDao).execute(request, response))
                    .isEqualTo(PageSupport.NONE);
            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);

            // Mixed: buttonSetPrimaryRole + submit -> 400
            response = new MockHttpServletResponse();
            request.removeAllParameters();
            request.setParameter("buttonSetPrimaryRole", "Update Primary");
            request.setParameter("submit", "Add");
            assertThat(new ProviderRoleController(securityInfoManager, targetValidator, secuserroleDao).execute(request, response))
                    .isEqualTo(PageSupport.NONE);
            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);

            // Single blank write parameter on POST -> 400
            response = new MockHttpServletResponse();
            request.removeAllParameters();
            request.setParameter("buttonSetPrimaryRole", "   ");
            assertThat(new ProviderRoleController(securityInfoManager, targetValidator, secuserroleDao).execute(request, response))
                    .isEqualTo(PageSupport.NONE);
            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);

            // buttonUpdate with missing roleId -> 400 (prevents JSP 500 NumberFormatException)
            response = new MockHttpServletResponse();
            request.removeAllParameters();
            request.setParameter("buttonUpdate", "Update");
            request.setParameter("providerId", "200");
            request.setParameter("roleNew", "doctor");
            assertThat(new ProviderRoleController(securityInfoManager, targetValidator, secuserroleDao).execute(request, response))
                    .isEqualTo(PageSupport.NONE);
            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);

            // submit=Delete with missing or overflowing roleId -> 400
            response = new MockHttpServletResponse();
            request.removeAllParameters();
            request.setParameter("submit", "Delete");
            request.setParameter("providerId", "200");
            request.setParameter("roleId", "99999999999");
            assertThat(new ProviderRoleController(securityInfoManager, targetValidator, secuserroleDao).execute(request, response))
                    .isEqualTo(PageSupport.NONE);
            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);

            // Valid 10-digit roleId owned by target provider -> SUCCESS
            response = new MockHttpServletResponse();
            Secuserrole tenDigitRole = new Secuserrole();
            tenDigitRole.setId(1234567890);
            tenDigitRole.setProviderNo("200");
            tenDigitRole.setRoleName("doctor");
            when(secuserroleDao.findById(1234567890)).thenReturn(tenDigitRole);
            request.setParameter("roleId", "1234567890");
            assertThat(new ProviderRoleController(securityInfoManager, targetValidator, secuserroleDao).execute(request, response))
                    .isEqualTo(PageSupport.SUCCESS);

            // Non-positive ("0") and sub-'0' ("/") roleId -> 400
            for (String badRoleId : List.of("0", "/")) {
                response = new MockHttpServletResponse();
                request.setParameter("roleId", badRoleId);
                assertThat(new ProviderRoleController(securityInfoManager, targetValidator, secuserroleDao).execute(request, response))
                        .isEqualTo(PageSupport.NONE);
                assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
            }

            // Delete from a French page with missing roleId -> 400
            response = new MockHttpServletResponse();
            request.removeAllParameters();
            request.addPreferredLocale(java.util.Locale.FRENCH);
            request.setParameter("submit", "Delete");
            request.setParameter("providerId", "200");
            assertThat(new ProviderRoleController(securityInfoManager, targetValidator, secuserroleDao).execute(request, response))
                    .isEqualTo(PageSupport.NONE);
            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);

            // Out-of-scope primaryRoleProvider -> SecurityException
            request.removeAllParameters();
            request.setParameter("buttonSetPrimaryRole", "Update");
            request.setParameter("primaryRoleProvider", "999");
            request.setParameter("primaryRoleRole", "doctor");
            when(targetValidator.mayAdministerProvider(actor, "999")).thenReturn(false);
            ProviderRoleController outOfScopePrimary = new ProviderRoleController(securityInfoManager, targetValidator, secuserroleDao);
            assertThatThrownBy(() -> outOfScopePrimary.execute(request, response))
                    .isInstanceOf(SecurityException.class)
                    .hasMessage(UserAdminTargetValidator.OUT_OF_SCOPE);

            // Null locale on servlet request falls back to default locale
            HttpServletRequest nullLocaleReq = mock(HttpServletRequest.class);
            when(nullLocaleReq.getMethod()).thenReturn("POST");
            when(nullLocaleReq.getLocale()).thenReturn(null);
            when(nullLocaleReq.getParameter("submit")).thenReturn("Add");
            when(nullLocaleReq.getParameter("providerId")).thenReturn("200");
            when(nullLocaleReq.getParameter("roleNew")).thenReturn("doctor");
            assertThat(new ProviderRoleController(securityInfoManager, targetValidator, secuserroleDao).execute(nullLocaleReq, response))
                    .isEqualTo(PageSupport.SUCCESS);
        }

        @Test
        void shouldValidateTenDigitKeywordAndRejectInvalidKeyword_inViewSecurityUpdateSecurityController() throws Exception {
            request.setMethod("GET");
            request.setParameter("keyword", "1234567890");
            when(targetValidator.mayAdministerLogin(actor, 1234567890)).thenReturn(false);

            ViewSecurityUpdateSecurityController outOfScopeTenDigit = newController(ViewSecurityUpdateSecurityController.class);
            assertThatThrownBy(() -> outOfScopeTenDigit.execute(request, response))
                    .isInstanceOf(SecurityException.class)
                    .hasMessage(UserAdminTargetValidator.OUT_OF_SCOPE);

            // Blank / non-numeric / overflowing / non-positive keyword fails closed with 400: the page
            // has no login to show without a checked identifier.
            for (String badKeyword : List.of("  ", "not-numeric", "-5", "0", "99999999999")) {
                response = new MockHttpServletResponse();
                request.setParameter("keyword", badKeyword);
                assertThat(newController(ViewSecurityUpdateSecurityController.class).execute(request, response)).isEqualTo(PageSupport.NONE);
                assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
            }
        }
    }

    @Nested
    @DisplayName("Provider, site, group, view-gate, and MFA scope checks")
    class TargetAndSiteBoundaries {

        @Test
        void shouldRefuseCrossSiteSites_inProviderAddAndProviderUpdate() {
            when(securityInfoManager.hasPrivilege(actor, "_admin.userAdmin", "w", null)).thenReturn(true);
            when(targetValidator.isSiteScoped(actor)).thenReturn(true);
            when(targetValidator.mayAdministerProvider(actor, "200")).thenReturn(true);
            when(targetValidator.mayAssignSites(actor, List.of(1, 2))).thenReturn(false);

            request.setParameter("provider_no", "200");
            request.setParameter("sites", new String[]{"1", "2"});

            ProviderAddARecordController addAction = new ProviderAddARecordController(securityInfoManager, targetValidator);
            ProviderUpdateController updateAction = new ProviderUpdateController(securityInfoManager, targetValidator);

            assertThatThrownBy(() -> addAction.execute(request, response))
                    .isInstanceOf(SecurityException.class)
                    .hasMessage(UserAdminTargetValidator.OUT_OF_SCOPE);
            assertThatThrownBy(() -> updateAction.execute(request, response))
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
            assertThatThrownBy(() -> newController(ViewSecurityUpdateSecurityController.class).execute(request, response))
                    .isInstanceOf(SecurityException.class)
                    .hasMessage(UserAdminTargetValidator.OUT_OF_SCOPE);

            request.setParameter("keyword", "999998");
            assertThatThrownBy(() -> newController(ViewProviderUpdateProviderController.class).execute(request))
                    .isInstanceOf(SecurityException.class)
                    .hasMessage(UserAdminTargetValidator.OUT_OF_SCOPE);

            SecurityManager securityManager = mock(SecurityManager.class);
            io.github.carlos_emr.carlos.security.AccountAccessRevocationService revocations =
                    mock(io.github.carlos_emr.carlos.security.AccountAccessRevocationService.class);
            Security adminSec = new Security();
            adminSec.setProviderNo("999998");
            when(securityManager.find(actor, 42)).thenReturn(adminSec);

            request.setMethod("POST");
            request.setParameter("method", MfaController.METHOD_RESET_MFA);
            request.setParameter("securityId", "42");
            MfaController mfaAction = new MfaController(
                    securityManager, securityInfoManager, revocations, targetValidator);

            assertThatThrownBy(() -> mfaAction.execute(request, response))
                    .isInstanceOf(SecurityException.class)
                    .hasMessage(UserAdminTargetValidator.OUT_OF_SCOPE);
            verifyNoInteractions(revocations);
        }

        @Test
        void shouldRefuseCrossSiteMember_inAdminSaveMyGroup() throws Exception {
            when(securityInfoManager.hasPrivilege(actor, "_admin.schedule.groupCreate", "w", null)).thenReturn(true);
            when(targetValidator.isSiteScoped(actor)).thenReturn(true);
            when(targetValidator.sharesActiveSiteWith(actor, "300")).thenReturn(false);
            request.setParameter("data", new String[]{"1"});
            request.setParameter("provider_no1", "300");

            AdminSaveMyGroupController action = new AdminSaveMyGroupController(securityInfoManager, targetValidator);

            assertThatThrownBy(() -> action.execute(request, response))
                    .isInstanceOf(SecurityException.class)
                    .hasMessage(UserAdminTargetValidator.OUT_OF_SCOPE);

            // In-scope site member -> SUCCESS
            when(targetValidator.sharesActiveSiteWith(actor, "200")).thenReturn(true);
            request.setParameter("provider_no1", "200");
            assertThat(new AdminSaveMyGroupController(securityInfoManager, targetValidator).execute(request, response))
                    .isEqualTo(PageSupport.SUCCESS);

            // Null data parameter under site-scoped actor -> SUCCESS
            request.removeAllParameters();
            assertThat(new AdminSaveMyGroupController(securityInfoManager, targetValidator).execute(request, response))
                    .isEqualTo(PageSupport.SUCCESS);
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
            ProviderUpdateController outOfScopeUpdate = new ProviderUpdateController(securityInfoManager, targetValidator);
            assertThatThrownBy(() -> outOfScopeUpdate.execute(request, response))
                    .isInstanceOf(SecurityException.class)
                    .hasMessage(UserAdminTargetValidator.OUT_OF_SCOPE);

            // Invalid site identifier -> 400 on both ProviderAdd and ProviderUpdate
            request.setParameter("provider_no", "200");
            request.setParameter("sites", new String[]{"not-a-number"});
            assertThat(new ProviderAddARecordController(securityInfoManager, targetValidator).execute(request, response))
                    .isEqualTo(PageSupport.NONE);
            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);

            response = new MockHttpServletResponse();
            assertThat(new ProviderUpdateController(securityInfoManager, targetValidator).execute(request, response))
                    .isEqualTo(PageSupport.NONE);
            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);

            // Valid in-scope site -> SUCCESS on both
            response = new MockHttpServletResponse();
            request.setParameter("sites", new String[]{"1"});
            assertThat(new ProviderAddARecordController(securityInfoManager, targetValidator).execute(request, response))
                    .isEqualTo(PageSupport.SUCCESS);
            assertThat(new ProviderUpdateController(securityInfoManager, targetValidator).execute(request, response))
                    .isEqualTo(PageSupport.SUCCESS);

            // Null sites under site-scoped multisite -> SUCCESS on both
            request.removeParameter("sites");
            assertThat(new ProviderAddARecordController(securityInfoManager, targetValidator).execute(request, response))
                    .isEqualTo(PageSupport.SUCCESS);
            assertThat(new ProviderUpdateController(securityInfoManager, targetValidator).execute(request, response))
                    .isEqualTo(PageSupport.SUCCESS);

            // Multisite enabled + non-site-scoped actor -> skips site validation on both
            when(targetValidator.isSiteScoped(actor)).thenReturn(false);
            assertThat(new ProviderAddARecordController(securityInfoManager, targetValidator).execute(request, response))
                    .isEqualTo(PageSupport.SUCCESS);
            assertThat(new ProviderUpdateController(securityInfoManager, targetValidator).execute(request, response))
                    .isEqualTo(PageSupport.SUCCESS);

            // Multisite disabled -> skips site validation on both
            CarlosProperties.getInstance().setProperty("multisites", "off");
            assertThat(new ProviderAddARecordController(securityInfoManager, targetValidator).execute(request, response))
                    .isEqualTo(PageSupport.SUCCESS);
            assertThat(new ProviderUpdateController(securityInfoManager, targetValidator).execute(request, response))
                    .isEqualTo(PageSupport.SUCCESS);
        }

        @Test
        void shouldAuthorizeAFullWidthLoginIdBeforeSelectingItForDisplay() throws Exception {
            when(securityInfoManager.hasPrivilege(actor, "_admin.userAdmin", "r", null)).thenReturn(true);
            when(targetValidator.mayAdministerLogin(actor, Integer.MAX_VALUE)).thenReturn(true);
            request.setParameter("keyword", Integer.toString(Integer.MAX_VALUE));
            assertThat(newController(ViewSecurityUpdateSecurityController.class).execute(request, response)).isEqualTo("success");
            assertThat(request.getAttribute("securityEditId")).isEqualTo(Integer.MAX_VALUE);
            verify(targetValidator).mayAdministerLogin(actor, Integer.MAX_VALUE);
        }

        @Test
        void shouldRequireFullAdminWriteAndPostForSave_inGroupPreferenceController() {
            MyGroupDao myGroupDao = createAndRegisterMock(MyGroupDao.class);
            when(securityInfoManager.hasPrivilege(actor, "_pref", "w", null)).thenReturn(true);
            when(securityInfoManager.hasPrivilege(actor, "_admin", "w", null)).thenReturn(false);

            request.setMethod("POST");
            request.setParameter("method", "save");
            GroupPreferenceController blocked = newController(GroupPreferenceController.class);
            assertThatThrownBy(() -> blocked.execute(request, response))
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (_admin)");

            when(securityInfoManager.hasPrivilege(actor, "_admin", "w", null)).thenReturn(true);
            request.setMethod("GET");
            GroupPreferenceController getSave = newController(GroupPreferenceController.class);
            assertThat(getSave.execute(request, response)).isEqualTo(PageSupport.NONE);
            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            verifyNoInteractions(myGroupDao);
        }
    }

    @Nested
    @DisplayName("ProviderPropertyController lab privileges, site filtering, and JSP encoding (#6811)")
    class ProviderPreferencesHardening {

        private UserPropertyDAO userPropertyDAO;
        private ProviderDao providerDao;
        private ProviderSiteDao providerSiteDao;
        private ProviderManager2 providerManager2;

        @BeforeEach
        void setUpPrefs() {
            userPropertyDAO = createAndRegisterMock(UserPropertyDAO.class);
            providerDao = createAndRegisterMock(ProviderDao.class);
            providerSiteDao = createAndRegisterMock(ProviderSiteDao.class);
            providerManager2 = createAndRegisterMock(ProviderManager2.class);
        }

        @Test
        void shouldThrowSecurityException_whenLabPrivilegesMissingForLabPreferenceMethods() {
            when(securityInfoManager.hasPrivilege(actor, "_pref", "r", null)).thenReturn(true);
            when(securityInfoManager.hasPrivilege(actor, "_pref", "w", null)).thenReturn(true);
            when(securityInfoManager.hasPrivilege(actor, "_lab", "r", null)).thenReturn(false);
            when(securityInfoManager.hasPrivilege(actor, "_lab", "w", null)).thenReturn(false);

            ProviderPropertyController action = newController(ProviderPropertyController.class);
            action.init();

            assertThatThrownBy(() -> action.viewLabRecall(request))
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (_lab)");
            assertThatThrownBy(() -> action.viewLabMacroPrefs(request))
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (_lab)");
            assertThatThrownBy(() -> action.saveLabMacroPrefs(request, response))
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (_lab)");
            assertThatThrownBy(() -> action.viewHl7LabResultPrefs(request))
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (_lab)");
        }

        @Test
        @SuppressWarnings("unchecked")
        void shouldFilterProviderDropdownsBySharedSite_whenSiteAccessPrivacyIsActive() {
            when(securityInfoManager.hasPrivilege(actor, "_lab", "r", null)).thenReturn(true);
            when(securityInfoManager.hasPrivilegeOrThrow(actor, "_site_access_privacy", "r", null)).thenReturn(true);
            Provider shared = new Provider();
            shared.setProviderNo("101");
            shared.setLastName("FAKE-Shared");
            shared.setFirstName("Doc");
            shared.setStatus("1");
            when(providerSiteDao.findActiveProvidersBySharedSites("100")).thenReturn(List.of(shared));

            ProviderPropertyController action = newController(ProviderPropertyController.class);
            action.init();

            assertThat(action.viewLabRecall(request)).isEqualTo("genLabRecallPrefs");
            List<LabelValueBean> recallProviders = (List<LabelValueBean>) request.getAttribute("providerSelect");
            assertThat(recallProviders).extracting(LabelValueBean::getValue).containsExactly("", "101");

            assertThat(action.viewTicklerTaskAssignee(request)).isEqualTo(PageSupport.SUCCESS);
            List<LabelValueBean> ticklerProviders = (List<LabelValueBean>) request.getAttribute("providerSelect");
            assertThat(ticklerProviders).extracting(LabelValueBean::getValue).containsExactly("", "101");
            verify(providerDao, never()).getProviders(true);
        }

        @Test
        void shouldFailClosed_whenSiteAccessPrivacyLookupFails() {
            when(securityInfoManager.hasPrivilege(actor, "_pref", "r", null)).thenReturn(true);
            when(securityInfoManager.hasPrivilegeOrThrow(actor, "_site_access_privacy", "r", null))
                    .thenThrow(new IllegalStateException("privilege lookup failed"));

            ProviderPropertyController action = newController(ProviderPropertyController.class);
            action.init();

            // A failed lookup must not read as "not site-restricted" and offer every provider.
            assertThatThrownBy(() -> action.viewTicklerTaskAssignee(request)).isInstanceOf(IllegalStateException.class);
            verify(providerDao, never()).getProviders(true);
        }

        @Test
        void shouldEncodeDropdownOptionsWithCarlosHelpers_inSetGenPropertyJsp() throws Exception {
            String jsp = Files.readString(
                    Path.of("src/main/webapp/WEB-INF/jsp/provider/setGenProperty.jsp"), StandardCharsets.UTF_8);
            assertThat(jsp)
                    .contains("${carlos:forHtmlAttribute(dropOpt.value)}")
                    .contains("${carlos:forHtml(dropOpt.label)}")
                    .doesNotContain("value=\"${dropOpt.value}\"");
        }

        @Test
        void shouldEnforceSiteScopedTicklerAssigneeAndNullDropdownFallback_inProviderPropertyController() {
            when(securityInfoManager.hasPrivilege(actor, "_pref", "r", null)).thenReturn(true);
            when(securityInfoManager.hasPrivilege(actor, "_pref", "w", null)).thenReturn(true);
            when(securityInfoManager.hasPrivilegeOrThrow(actor, "_site_access_privacy", "r", null)).thenReturn(true);

            Provider shared = new Provider();
            shared.setProviderNo("101");
            shared.setLastName("FAKE-Shared");
            shared.setFirstName("Doc");
            shared.setStatus("1");
            when(providerSiteDao.findActiveProvidersBySharedSites("100")).thenReturn(List.of(shared));

            ProviderPropertyController action = newController(ProviderPropertyController.class);
            action.init();

            // execute() with unknown method (non-mutating fallback to view) and null method
            request.setMethod("GET");
            request.setParameter("method", "unknownMethod");
            assertThat(action.execute(request, response, PageRequests.messages())).isEqualTo(PageSupport.SUCCESS);
            request.removeParameter("method");
            assertThat(action.execute(request, response, PageRequests.messages())).isEqualTo(PageSupport.SUCCESS);

            // Site-scoped saveTicklerTaskAssignee: blank, -1, out-of-site -> error; shared -> success
            request.setMethod("POST");
            request.setParameter("taskAssigneeSelection.value", " ");
            request.setParameter("taskAssigneeMRP.value", "provider");
            assertThat(action.saveTicklerTaskAssignee(request, response)).isEqualTo(PageSupport.ERROR);

            request.setParameter("taskAssigneeSelection.value", "-1");
            assertThat(action.saveTicklerTaskAssignee(request, response)).isEqualTo(PageSupport.ERROR);

            request.setParameter("taskAssigneeSelection.value", "300");
            assertThat(action.saveTicklerTaskAssignee(request, response)).isEqualTo(PageSupport.ERROR);

            request.setParameter("taskAssigneeSelection.value", "101");
            assertThat(action.saveTicklerTaskAssignee(request, response)).isEqualTo("complete");

            // Null return from findActiveProvidersBySharedSites and getProviders(true)
            when(providerSiteDao.findActiveProvidersBySharedSites("100")).thenReturn(null);
            assertThat(action.viewTicklerTaskAssignee(request)).isEqualTo(PageSupport.SUCCESS);

            when(securityInfoManager.hasPrivilegeOrThrow(actor, "_site_access_privacy", "r", null)).thenReturn(false);
            when(providerDao.getProviders(true)).thenReturn(null);
            assertThat(action.viewTicklerTaskAssignee(request)).isEqualTo(PageSupport.SUCCESS);

            // Non-site-scoped saveTicklerTaskAssignee rejecting "-1" active provider
            Provider systemProvider = new Provider();
            systemProvider.setProviderNo("-1");
            systemProvider.setStatus("1");
            when(providerDao.getProvider("-1")).thenReturn(systemProvider);
            request.setParameter("taskAssigneeSelection.value", "-1");
            assertThat(action.saveTicklerTaskAssignee(request, response)).isEqualTo(PageSupport.ERROR);

            // saveLabRecallPrefs rejecting system provider "-1" even if present in getProviders(true)
            when(securityInfoManager.hasPrivilege(actor, "_lab", "w", null)).thenReturn(true);
            when(securityInfoManager.hasPrivilege(actor, "_lab", "r", null)).thenReturn(true);
            when(providerDao.getProviders(true)).thenReturn(List.of(systemProvider));
            request.setMethod("POST");
            request.setParameter("labRecallDelegate.value", "-1");
            assertThat(action.saveLabRecallPrefs(request, response)).isEqualTo("genLabRecallPrefs");
            assertThat(request.getAttribute("status")).isEqualTo("error");
            assertThat(request.getAttribute("providermsgSuccess")).isEqualTo("provider.setLabRecall.msgInvalidDelegate");
        }

        @Test
        void shouldEnforceSiteScopeAcrossSelectedGroups_inGroupPreferenceController() {
            io.github.carlos_emr.carlos.commn.dao.MyGroupDao myGroupDao =
                    createAndRegisterMock(io.github.carlos_emr.carlos.commn.dao.MyGroupDao.class);
            when(securityInfoManager.hasPrivilege(actor, "_admin", "w", null)).thenReturn(true);
            when(targetValidator.isSiteScoped(actor)).thenReturn(true);

            io.github.carlos_emr.carlos.commn.model.MyGroup inSite =
                    new io.github.carlos_emr.carlos.commn.model.MyGroup();
            inSite.setId(new io.github.carlos_emr.carlos.commn.model.MyGroupPrimaryKey("G1", "101"));
            io.github.carlos_emr.carlos.commn.model.MyGroup crossSite =
                    new io.github.carlos_emr.carlos.commn.model.MyGroup();
            crossSite.setId(new io.github.carlos_emr.carlos.commn.model.MyGroupPrimaryKey("G1", "300"));
            when(myGroupDao.getGroupByGroupNo("G1")).thenReturn(List.of(inSite, crossSite));
            when(myGroupDao.getGroupByGroupNo("G_NULL")).thenReturn(null);
            when(targetValidator.sharesActiveSiteWith(actor, "101")).thenReturn(true);
            when(targetValidator.sharesActiveSiteWith(actor, "300")).thenReturn(false);

            // Cross-site member in selected group aborts atomically before any merge()
            request.setMethod("POST");
            request.setParameter("method", "save");
            request.setParameter("chosenForm", "ON");
            request.setParameter("data", new String[]{"G_NULL", "G1"});
            GroupPreferenceController crossSiteAction = newController(GroupPreferenceController.class);
            assertThatThrownBy(() -> crossSiteAction.execute(request, response))
                    .isInstanceOf(SecurityException.class)
                    .hasMessage(UserAdminTargetValidator.OUT_OF_SCOPE);
            verify(myGroupDao, never()).merge(any());

            // In-scope group and empty-group clear-form succeed and merge all rows
            io.github.carlos_emr.carlos.commn.model.MyGroup clearedRow =
                    new io.github.carlos_emr.carlos.commn.model.MyGroup();
            clearedRow.setId(new io.github.carlos_emr.carlos.commn.model.MyGroupPrimaryKey("", "101"));
            when(myGroupDao.getGroupByGroupNo("G_OK")).thenReturn(List.of(inSite));
            when(myGroupDao.getGroupByGroupNo("")).thenReturn(List.of(clearedRow));
            request.setParameter("data", new String[]{"G_OK", ""});
            assertThat(newController(GroupPreferenceController.class).execute(request, response)).isEqualTo("saved");
            verify(myGroupDao).merge(inSite);
            verify(myGroupDao).merge(clearedRow);
            assertThat(inSite.getDefaultBillingForm()).isEqualTo("ON");
            assertThat(clearedRow.getDefaultBillingForm()).isNull();

            // Null MyGroup primary key under site-scoped actor -> OUT_OF_SCOPE
            io.github.carlos_emr.carlos.commn.model.MyGroup nullIdRow =
                    new io.github.carlos_emr.carlos.commn.model.MyGroup();
            when(myGroupDao.getGroupByGroupNo("G_NULLID")).thenReturn(List.of(nullIdRow));
            request.setParameter("data", new String[]{"G_NULLID"});
            GroupPreferenceController nullIdAction = newController(GroupPreferenceController.class);
            assertThatThrownBy(() -> nullIdAction.execute(request, response))
                    .isInstanceOf(SecurityException.class)
                    .hasMessage(UserAdminTargetValidator.OUT_OF_SCOPE);

            // Non-site-scoped actor bypasses site filter
            when(targetValidator.isSiteScoped(actor)).thenReturn(false);
            request.setParameter("data", new String[]{"G_OK"});
            assertThat(newController(GroupPreferenceController.class).execute(request, response)).isEqualTo("saved");
        }
    }
}
