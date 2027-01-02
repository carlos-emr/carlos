/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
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

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.dao.SecUserRoleDao;
import io.github.carlos_emr.carlos.PMmodule.model.SecUserRole;
import io.github.carlos_emr.carlos.commn.dao.SecObjPrivilegeDao;
import io.github.carlos_emr.carlos.commn.dao.SecRoleDao;
import io.github.carlos_emr.carlos.commn.dao.SecurityDao;
import io.github.carlos_emr.carlos.commn.dao.SiteDao;
import io.github.carlos_emr.carlos.commn.model.SecObjPrivilege;
import io.github.carlos_emr.carlos.commn.model.SecObjPrivilegePrimaryKey;
import io.github.carlos_emr.carlos.commn.model.SecRole;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.model.security.Secuserrole;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link UserAdminTargetValidator} covering single-site delegated admin
 * privilege dominance, multisite site-access-privacy boundaries, super-root role protection,
 * and {@code secObjPrivilege} ceiling evaluation.
 *
 * @since 2026-12-06
 */
@Tag("unit")
@Tag("service")
@Tag("security")
@Tag("admin")
@DisplayName("UserAdminTargetValidator")
@Isolated("Temporarily modifies multisites and multioffice.admin.role.name properties")
class UserAdminTargetValidatorUnitTest {

    private static final String[] PROPS = {"multisites", UserAdminTargetValidator.MULTIOFFICE_ADMIN_ROLE_PROP};

    private final SecurityInfoManager securityInfoManager = mock(SecurityInfoManager.class);
    private final SiteDao siteDao = mock(SiteDao.class);
    private final SecUserRoleDao secUserRoleDao = mock(SecUserRoleDao.class);
    private final SecurityDao securityDao = mock(SecurityDao.class);
    private final SecObjPrivilegeDao secObjPrivilegeDao = mock(SecObjPrivilegeDao.class);
    private final SecRoleDao secRoleDao = mock(SecRoleDao.class);
    private final LoggedInInfo actor = mock(LoggedInInfo.class);
    private final Map<String, String> originalProps = new HashMap<>();

    private UserAdminTargetValidator validator;

    @BeforeEach
    void setUp() {
        for (String key : PROPS) {
            originalProps.put(key, CarlosProperties.getInstance().getProperty(key));
        }
        CarlosProperties.getInstance().setProperty("multisites", "off");
        CarlosProperties.getInstance().setProperty(UserAdminTargetValidator.MULTIOFFICE_ADMIN_ROLE_PROP, "siteroot");
        when(actor.getLoggedInProviderNo()).thenReturn("100");
        List<SecRole> defaultRoles = List.of(
                role("admin"), role("doctor"), role("nurse"), role("siteroot"), role("custom_super"));
        when(secRoleDao.findAllOrderByRole()).thenReturn(defaultRoles);
        validator = new UserAdminTargetValidator(
                securityInfoManager, siteDao, secUserRoleDao, securityDao, secObjPrivilegeDao, secRoleDao);
    }

    @AfterEach
    void tearDown() {
        originalProps.forEach((key, value) -> {
            if (value == null) {
                CarlosProperties.getInstance().remove(key);
            } else {
                CarlosProperties.getInstance().setProperty(key, value);
            }
        });
    }

    private static SecRole role(String name) {
        SecRole r = mock(SecRole.class);
        when(r.getName()).thenReturn(name);
        return r;
    }

    private static SecUserRole userRole(String providerNo, String roleName, boolean active) {
        SecUserRole r = new SecUserRole(roleName, providerNo);
        r.setActive(active);
        return r;
    }

    private static Secuserrole sessionRole(String roleName, int activeyn) {
        Secuserrole r = new Secuserrole();
        r.setProviderNo("100");
        r.setRoleName(roleName);
        r.setActiveyn(activeyn);
        return r;
    }

    private static SecObjPrivilege privilege(String group, String obj, String priv) {
        SecObjPrivilege p = new SecObjPrivilege();
        p.setId(new SecObjPrivilegePrimaryKey(group, obj));
        p.setPrivilege(priv);
        return p;
    }

    @Nested
    @DisplayName("Super-administrator (unrestricted full _admin w)")
    class SuperAdmin {

        @BeforeEach
        void grantSuperAdmin() {
            when(securityInfoManager.hasPrivilege(actor, "_admin", "w", null)).thenReturn(true);
        }

        @Test
        void shouldAllowEveryProviderLoginSiteAndRole_whenSingleSiteFullAdmin() {
            assertThat(validator.isSuperAdmin(actor)).isTrue();
            assertThat(validator.mayAdministerProvider(actor, "999998")).isTrue();
            assertThat(validator.mayAdministerLogin(actor, 42)).isTrue();
            assertThat(validator.mayAssignSite(actor, 99)).isTrue();
            assertThat(validator.mayAssignRole(actor, "admin")).isTrue();
            assertThat(validator.mayAssignRole(actor, "siteroot")).isTrue();
            assertThat(validator.mayAssignRole(actor, "nonexistent")).isFalse();
            // An unrestricted super-administrator may still administer their own account.
            assertThat(validator.mayAdministerProvider(actor, "100")).isTrue();
            assertThat(validator.filterAdministrableProviderNos(actor, List.of("100"))).containsExactly("100");
        }

        @Test
        void shouldManageUnconfiguredLegacyAssignments_whenSuperAdmin() {
            // A role deleted from secRole (or stored in another case) can still be cleaned up.
            assertThat(validator.mayManageExistingRole(actor, "nonexistent")).isTrue();
            assertThat(validator.mayManageExistingRole(actor, "ADMIN")).isTrue();
        }
    }

    @Nested
    @DisplayName("Delegated user admin (_admin.userAdmin w without _admin w)")
    class DelegatedUserAdmin {

        @BeforeEach
        void grantDelegatedAdminOnly() {
            when(securityInfoManager.hasPrivilege(actor, "_admin", "w", null)).thenReturn(false);
            when(secObjPrivilegeDao.findByObjectNames(List.of("_admin", "_all")))
                    .thenReturn(List.of(
                            privilege("custom_super", "_admin", "x"),
                            privilege("doctor", "_admin", "o"),
                            privilege("555", "_admin", "w")));
        }

        @Test
        void shouldRefuseAdminRoleHoldersAndDirectAdminProviders_whenActorLacksFullAdminWrite() {
            when(secUserRoleDao.getUserRoles("200")).thenReturn(List.of(userRole("200", "admin", true)));
            when(secUserRoleDao.getUserRoles("201")).thenReturn(List.of(userRole("201", "custom_super", true)));
            when(secUserRoleDao.getUserRoles("202")).thenReturn(List.of(userRole("202", "admin", false)));
            when(secUserRoleDao.getUserRoles("203")).thenReturn(List.of(userRole("203", "doctor", true)));

            assertThat(validator.mayAdministerProvider(actor, "200")).isFalse();
            assertThat(validator.mayAdministerProvider(actor, "201")).isFalse();
            assertThat(validator.mayAdministerProvider(actor, "555")).isFalse();
            assertThat(validator.mayAdministerProvider(actor, "-1")).isFalse();
            assertThat(validator.mayAdministerProvider(actor, "202")).isTrue();
            assertThat(validator.mayAdministerProvider(actor, "203")).isTrue();
        }

        @Test
        void shouldRefuseAdminLoginRecord_whenActorLacksFullAdminWrite() {
            Security adminLogin = new Security();
            adminLogin.setProviderNo("200");
            when(securityDao.find(10)).thenReturn(adminLogin);
            when(secUserRoleDao.getUserRoles("200")).thenReturn(List.of(userRole("200", "admin", true)));

            assertThat(validator.mayAdministerLogin(actor, 10)).isFalse();
            assertThat(validator.mayAdministerLogin(actor, 999)).isFalse();
        }

        @Test
        void shouldWithholdAdminAndCustomAdminGrantingRoles_fromAssignableRoles() {
            assertThat(validator.assignableRoleNames(actor))
                    .containsExactly("doctor", "nurse", "siteroot")
                    .doesNotContain("admin", "custom_super");
            assertThat(validator.mayAssignRole(actor, "admin")).isFalse();
            assertThat(validator.mayAssignRole(actor, "custom_super")).isFalse();
            assertThat(validator.mayAssignRole(actor, "doctor")).isTrue();
        }

        @Test
        void shouldWithholdRolesGrantingUnheldProtectedRights_fromDelegatedAdmin() {
            for (String right : List.of("r", "u", "w", "d")) {
                when(securityInfoManager.hasPrivilege(actor, "_admin.document", right, null)).thenReturn(true);
            }
            when(securityInfoManager.hasPrivilege(actor, "_team_access_privacy", "r", null)).thenReturn(true);
            when(securityInfoManager.hasPrivilege(actor, "_admin.userAdmin", "w", null)).thenReturn(true);
            when(secObjPrivilegeDao.findByObjectName("_admin.%")).thenReturn(java.util.Arrays.asList(
                    privilege("doctor", "_admin.document", "x"),     // held by the actor
                    privilege("doctor", "_admin.reporting", "o"),    // a deny only narrows the target
                    privilege("doctor", "xadmin.reporting", "r"),    // LIKE '_' wildcard match, not protected
                    privilege("nurse", "_admin.reporting", "r"),     // not held by the actor
                    privilege("siteroot", "_admin.userAdmin", "w"),  // re-delegation, held but never assignable
                    privilege(null, "_admin.reporting", "r"),
                    new SecObjPrivilege(),
                    null));
            when(secObjPrivilegeDao.findByObjectName("_site_access_privacy%")).thenReturn(null);
            when(secObjPrivilegeDao.findByObjectName("_team_access_privacy%"))
                    .thenReturn(List.of(privilege("doctor", "_team_access_privacy", "r")));

            assertThat(validator.assignableRoleNames(actor)).containsExactly("doctor");
            assertThat(validator.mayAssignRole(actor, "nurse")).isFalse();
            assertThat(validator.mayAssignRole(actor, "siteroot")).isFalse();
            assertThat(validator.mayManageExistingRole(actor, "nurse")).isFalse();
            assertThat(validator.mayManageExistingRole(actor, "doctor")).isTrue();
        }

        @Test
        void shouldRefuseOwnAccount_whenActorIsNotSuperAdmin() {
            when(secUserRoleDao.getUserRoles("203")).thenReturn(List.of(userRole("203", "doctor", true)));

            assertThat(validator.mayAdministerProvider(actor, "100")).isFalse();
            assertThat(validator.mayAdministerProvider(actor, " 100 ")).isFalse();
            assertThat(validator.filterAdministrableProviderNos(actor, List.of("100", " 100", "203")))
                    .containsExactly("203");
            Security ownLogin = new Security();
            ownLogin.setProviderNo("100");
            when(securityDao.find(11)).thenReturn(ownLogin);
            assertThat(validator.mayAdministerLogin(actor, 11)).isFalse();
        }

        @Test
        void shouldManageOnlyAssignableExistingRoles_whenActorLacksFullAdminWrite() {
            assertThat(validator.mayManageExistingRole(actor, "doctor")).isTrue();
            assertThat(validator.mayManageExistingRole(actor, "admin")).isFalse();
            assertThat(validator.mayManageExistingRole(actor, "custom_super")).isFalse();
            assertThat(validator.mayManageExistingRole(actor, "nonexistent")).isFalse();
        }
    }

    @Test
    void shouldRejectMalformedOrUnheldPrivileges_whenDelegatedAdministrationIsEvaluated() {
        assertThat(validator.mayAdministerProvider(null, "200")).isFalse();
        assertThat(validator.mayAdministerLogin(actor, null)).isFalse();
        assertThat(validator.assignableRoleNames(null)).isEmpty();
        assertThat(validator.hasPrivilegeCeilingFor(actor, "_document,$42", "r")).isFalse();
        assertThat(validator.hasPrivilegeCeilingFor(actor, "_document$", "r")).isFalse();
        assertThat(validator.hasPrivilegeCeilingFor(actor, "_document", " ")).isFalse();
        assertThat(validator.hasPrivilegeCeilingFor(actor, "_document", "z")).isFalse();

        for (String right : List.of("r", "u", "w", "d")) {
            assertThat(validator.hasPrivilegeCeilingFor(actor, "_document$42", "x")).isFalse();
            when(securityInfoManager.hasPrivilegeReadOnly(actor, "_document", right, "42")).thenReturn(true);
        }
        assertThat(validator.hasPrivilegeCeilingFor(actor, "_document$42", "x")).isTrue();
    }

    @Nested
    @DisplayName("Multisite site-scoped administrator")
    class SiteScopedAdmin {

        @Test
        void shouldCheckEffectiveSitePrivacyAfterSavingRoles() {
            SecObjPrivilege inherited = privilege("200", "_site_access_privacy", "r");
            inherited.setPriority(1);
            SecObjPrivilege override = privilege("nurse", "_site_access_privacy", "o");
            override.setPriority(2);
            when(secObjPrivilegeDao.findByObjectNames(List.of("_site_access_privacy")))
                    .thenReturn(List.of(inherited, override));
            when(secUserRoleDao.getUserRoles("200")).thenReturn(List.of(new SecUserRole("nurse", "200")));
            assertThatThrownBy(() -> validator.requireEffectiveSitePrivacy("200"))
                    .isInstanceOf(SecurityException.class);
            when(secUserRoleDao.getUserRoles("200")).thenReturn(List.of());
            validator.requireEffectiveSitePrivacy("200");
        }

        @BeforeEach
        void enableMultisiteSiteScope() {
            CarlosProperties.getInstance().setProperty("multisites", "on");
            when(securityInfoManager.hasPrivilege(actor, "_admin", "w", null)).thenReturn(true);
            when(securityInfoManager.hasPrivilegeOrThrow(actor, "_site_access_privacy", "r", null)).thenReturn(true);
            when(siteDao.findActiveSiteIdsByProviderNo("100")).thenReturn(Set.of(1));
            when(siteDao.findActiveSiteIdsByProviderNo("200")).thenReturn(Set.of(1));
            when(siteDao.findActiveSiteIdsByProviderNo("300")).thenReturn(Set.of(2));
        }

        @Test
        void shouldEnforceSharedActiveSiteAndSuperRootExclusion_forSiteScopedAdmin() {
            when(secUserRoleDao.getUserRoles("200")).thenReturn(List.of(userRole("200", "doctor", true)));
            when(secUserRoleDao.getUserRoles("205")).thenReturn(List.of(userRole("205", "siteroot", true)));
            when(siteDao.findActiveSiteIdsByProviderNo("205")).thenReturn(Set.of(1));
            when(secUserRoleDao.getUserRoles("206")).thenReturn(List.of(userRole("206", "siteroot", false)));
            when(siteDao.findActiveSiteIdsByProviderNo("206")).thenReturn(Set.of(1));

            assertThat(validator.isSiteScoped(actor)).isTrue();
            assertThat(validator.isSuperAdmin(actor)).isFalse();
            assertThat(validator.mayAdministerProvider(actor, "200")).isTrue();
            assertThat(validator.mayAdministerProvider(actor, "300")).isFalse();
            assertThat(validator.mayAdministerProvider(actor, "205")).isFalse();
            assertThat(validator.mayAdministerProvider(actor, "206")).isTrue();
            assertThat(validator.mayAdministerProvider(actor, "-1")).isFalse();
            assertThat(validator.mayAdministerProvider(actor, " ")).isFalse();
        }

        @Test
        void shouldTreatTheSuperRootHolder_asTheUnrestrictedAdministratorDespiteSitePrivacy() {
            // The shipped configuration names admin as the super-root role and the seed grants admin
            // _site_access_privacy: the installation's real administrators must stay unrestricted.
            when(securityInfoManager.getRoles(actor)).thenReturn(List.of(sessionRole("SiteRoot", 1)));
            when(secUserRoleDao.getUserRoles("205")).thenReturn(List.of(userRole("205", "siteroot", true)));
            when(secUserRoleDao.getUserRoles("210")).thenReturn(List.of(userRole("210", "admin", true)));

            assertThat(validator.isSiteScoped(actor)).isFalse();
            assertThat(validator.isSuperAdmin(actor)).isTrue();
            assertThat(validator.mayAdministerProvider(actor, "300")).as("no shared site").isTrue();
            assertThat(validator.mayAdministerProvider(actor, "205")).as("another super-root holder").isTrue();
            assertThat(validator.mayAdministerProvider(actor, "210")).as("an admin holder").isTrue();
            assertThat(validator.mayAdministerProvider(actor, "100")).as("own account").isTrue();
            assertThat(validator.filterAdministrableProviderNos(actor, List.of("300", "205", "210")))
                    .containsExactlyInAnyOrder("300", "205", "210");
            assertThat(validator.mayAssignRole(actor, "siteroot")).isTrue();
            assertThat(validator.mayAssignRole(actor, "admin")).isTrue();
            assertThat(validator.mayAssignSite(actor, 2)).isTrue();
            assertThat(validator.hasPrivilegeCeilingFor(actor, "_admin", "x")).isTrue();
            assertThat(validator.isPrivilegedRoleGroup("siteroot")).isTrue();

            // An inactive super-root assignment does not count.
            when(securityInfoManager.getRoles(actor)).thenReturn(List.of(sessionRole("siteroot", 0)));
            assertThat(validator.isSiteScoped(actor)).isTrue();
            assertThat(validator.mayAdministerProvider(actor, "205")).isFalse();

            // Nor does the role without full _admin write: such a holder stays site-scoped.
            when(securityInfoManager.getRoles(actor)).thenReturn(List.of(sessionRole("siteroot", 1)));
            when(securityInfoManager.hasPrivilege(actor, "_admin", "w", null)).thenReturn(false);
            assertThat(validator.isSiteScoped(actor)).isTrue();
            assertThat(validator.isSuperAdmin(actor)).isFalse();

            // With no super-root role configured nobody is exempt.
            when(securityInfoManager.hasPrivilege(actor, "_admin", "w", null)).thenReturn(true);
            CarlosProperties.getInstance().setProperty(UserAdminTargetValidator.MULTIOFFICE_ADMIN_ROLE_PROP, " ");
            assertThat(validator.isSiteScoped(actor)).isTrue();
            assertThat(validator.mayAdministerProvider(actor, "300")).isFalse();
        }

        @Test
        void shouldNotSiteScope_whenNoAdministratorIsSignedIn() {
            // No actor holds no site privacy; callers refuse such a request on their own checks.
            assertThat(validator.isSiteScoped(null)).isFalse();
        }

        @Test
        void shouldFailClosed_whenSitePrivacyPolicyCannotBeRead() {
            var failure = new IllegalStateException("Site policy unavailable");
            when(securityInfoManager.hasPrivilegeOrThrow(actor, "_site_access_privacy", "r", null)).thenThrow(failure);

            assertThatThrownBy(() -> validator.isSuperAdmin(actor)).isSameAs(failure);
            assertThatThrownBy(() -> validator.mayAdministerProvider(actor, "300")).isSameAs(failure);
        }

        @Test
        void shouldRestrictSiteAssignmentAdminRoleAndUnrestrictedAdminTargets_forSiteScopedAdmin() {
            when(secObjPrivilegeDao.findByObjectNames(List.of("_admin", "_all")))
                    .thenReturn(List.of(privilege("custom_super", "_admin", "w")));
            when(secUserRoleDao.getUserRoles("210")).thenReturn(List.of(userRole("210", "admin", true)));
            when(siteDao.findActiveSiteIdsByProviderNo("210")).thenReturn(Set.of(1));

            assertThat(validator.mayAssignSite(actor, 1)).isTrue();
            assertThat(validator.mayAssignSite(actor, 2)).isFalse();
            assertThat(validator.mayAssignSites(actor, List.of(1))).isTrue();
            assertThat(validator.mayAssignSites(actor, List.of(1, 2))).isFalse();
            assertThat(validator.mayAssignRole(actor, "siteroot")).isFalse();
            assertThat(validator.mayAssignRole(actor, "admin")).isFalse();
            assertThat(validator.mayAssignRole(actor, "custom_super")).isFalse();
            assertThat(validator.mayAssignRole(actor, "doctor")).isTrue();
            assertThat(validator.mayAdministerProvider(actor, "210")).isFalse();
            assertThat(validator.mayAdministerProvider(actor, "100")).isFalse();

            // Site-scoped administrators may only delegate protected grants they hold.
            when(secObjPrivilegeDao.findByObjectName("_admin.%"))
                    .thenReturn(List.of(privilege("nurse", "_admin.reporting", "r")));
            assertThat(validator.mayAssignRole(actor, "nurse")).isFalse();

            // Batch filtering hoists actor lookups and matches per-target decisions
            when(secUserRoleDao.getUserRoles("200")).thenReturn(List.of(userRole("200", "doctor", true)));
            assertThat(validator.filterAdministrableProviderNos(actor, List.of("200", "200", "210", "300", "-1", " ")))
                    .containsExactly("200");
            verify(siteDao).findActiveSiteIdsByProviderNo("200");
            verify(siteDao, never()).getActiveSitesByProviderNo("200");
            assertThat(validator.filterAdministrableProviderNos(actor, List.of())).isEmpty();
            assertThat(validator.filterAdministrableProviderNos(null, List.of("200"))).isEmpty();
            assertThat(validator.assignedActiveSiteIds(null)).isEmpty();
            assertThat(validator.sharesActiveSiteWith(null, "200")).isFalse();
            when(siteDao.findActiveSiteIdsByProviderNo("100")).thenReturn(Set.of());
            assertThat(validator.filterAdministrableProviderNos(actor, List.of("200"))).isEmpty();
            assertThat(validator.sharesActiveSiteWith(actor, "200")).isFalse();
            when(securityInfoManager.hasPrivilegeOrThrow(actor, "_site_access_privacy", "r", null)).thenReturn(false);
            assertThat(validator.filterAdministrableProviderNos(actor, java.util.Arrays.asList("200", null)))
                    .containsExactly("200");
        }

        @Test
        void shouldProtectCaseInsensitiveCommaAndScopedObjects_forNonSuperAdmin() {
            assertThat(validator.isProtectedSecurityObject("_admin")).isTrue();
            assertThat(validator.isProtectedSecurityObject("_ADMIN")).isTrue();
            assertThat(validator.isProtectedSecurityObject("_admin.billing")).isTrue();
            assertThat(validator.isProtectedSecurityObject("_ALL")).isTrue();
            assertThat(validator.isProtectedSecurityObject("_SITE_ACCESS_PRIVACY")).isTrue();
            assertThat(validator.isProtectedSecurityObject("_team_access_privacy")).isTrue();
            assertThat(validator.isProtectedSecurityObject("_site_access_privacy$12")).isTrue();
            assertThat(validator.isProtectedSecurityObject("_demographic,_admin")).isTrue();
            assertThat(validator.isProtectedSecurityObject("_demographic")).isFalse();

            assertThat(validator.isPrivilegedRoleGroup("admin")).isTrue();
            assertThat(validator.isPrivilegedRoleGroup("ADMIN")).isTrue();
            assertThat(validator.isPrivilegedRoleGroup("_PRINCIPAL")).isTrue();
            assertThat(validator.isPrivilegedRoleGroup("SiteRoot")).isTrue();
            assertThat(validator.isPrivilegedRoleGroup("doctor")).isFalse();

            when(securityInfoManager.hasPrivilege(actor, "_demographic", "r", null)).thenReturn(true);
            when(securityInfoManager.hasPrivilege(actor, "_demographic", "w", null)).thenReturn(false);
            // A resource suffix is checked read-only against that resource, so its own override decides.
            when(securityInfoManager.hasPrivilegeReadOnly(actor, "_demographic", "r", "81")).thenReturn(true);
            assertThat(validator.hasPrivilegeCeilingFor(actor, "_demographic$81", "r")).isTrue();
            assertThat(validator.hasPrivilegeCeilingFor(actor, "_demographic$82", "r")).isFalse();
            // A suffix carrying another '$' is malformed: refused before any lookup, even one that would grant.
            when(securityInfoManager.hasPrivilegeReadOnly(actor, "_demographic", "r", "81$82")).thenReturn(true);
            assertThat(validator.hasPrivilegeCeilingFor(actor, "_demographic$81$82", "r")).isFalse();
            assertThat(validator.hasPrivilegeCeilingFor(actor, "_demographic", "r")).isTrue();
            assertThat(validator.hasPrivilegeCeilingFor(actor, "_demographic", "w")).isFalse();
            assertThat(validator.hasPrivilegeCeilingFor(actor, "_demographic", "x")).isFalse();
            assertThat(validator.hasPrivilegeCeilingFor(actor, "_admin", "r")).isFalse();
            assertThat(validator.hasPrivilegeCeilingFor(actor, "_demographic,_admin", "r")).isFalse();
            assertThat(validator.hasPrivilegeCeilingFor(actor, "_site_access_privacy", "o")).isFalse();
            assertThat(validator.hasPrivilegeCeilingFor(actor, "_demographic$", "r")).isFalse();

            // Scoped $ override uses hasPrivilegeReadOnly so patient-specific deny overrides base grant
            when(securityInfoManager.hasPrivilegeReadOnly(actor, "_demographic", "r", "123")).thenReturn(false);
            when(securityInfoManager.hasPrivilegeReadOnly(actor, "_demographic", "r", "456")).thenReturn(true);
            assertThat(validator.hasPrivilegeCeilingFor(actor, "_demographic$123", "r")).isFalse();
            assertThat(validator.hasPrivilegeCeilingFor(actor, "_demographic$456", "r")).isTrue();
        }
    }

    @Nested
    @DisplayName("Shared staff administration lock")
    class StaffAdministrationLock {

        @Test
        void shouldTakeTheLockThenRefuse_whenNoAdministratorIsSignedIn() {
            assertThatThrownBy(() -> validator.lockForStaffAdministration(null))
                    .isInstanceOf(SecurityException.class)
                    .hasMessage(UserAdminTargetValidator.OUT_OF_SCOPE);
            verify(secRoleDao).lockRoleAdministration();
        }

        @Test
        void shouldAllowFullAndDelegatedAdministrators_afterRecheckingUnderTheLock() {
            when(securityInfoManager.hasPrivilege(actor, "_admin", "w", null)).thenReturn(true);
            validator.lockForStaffAdministration(actor);

            when(securityInfoManager.hasPrivilege(actor, "_admin", "w", null)).thenReturn(false);
            when(securityInfoManager.hasPrivilege(actor, "_admin.userAdmin", "w", null)).thenReturn(true);
            assertThat(validator.changeStaffLogin(actor, () -> "written")).isEqualTo("written");
            verify(secRoleDao, times(2)).lockRoleAdministration();
        }

        @Test
        void shouldRefuseBeforeTheWrite_whenTheAdministratorNoLongerHoldsUserAdminWrite() {
            // Rights read after the lock decide: a grant removed a moment earlier is honoured.
            assertThatThrownBy(() -> validator.changeStaffLogin(actor, () -> {
                throw new AssertionError("The login writer ran without current authority");
            })).isInstanceOf(SecurityException.class).hasMessage(UserAdminTargetValidator.OUT_OF_SCOPE);
            verify(secRoleDao).lockRoleAdministration();
        }

        @Test
        void shouldPassTheStoredFormerRoleToTheWriter_whenTheAssignmentBelongsToTheTarget() {
            when(securityInfoManager.hasPrivilege(actor, "_admin", "w", null)).thenReturn(true);
            when(secUserRoleDao.find(12L)).thenReturn(userRole("200", "doctor", true));

            assertThat(validator.changeStaffRole(actor, "200", "nurse", 12, former -> "was " + former))
                    .isEqualTo("was doctor");
            // A delete names no new role, and a page that checks the assignment itself passes none.
            assertThat(validator.changeStaffRole(actor, "200", null, null, former -> "former " + former))
                    .isEqualTo("former null");
            verify(secRoleDao, times(2)).lockRoleAdministration();
        }

        @Test
        void shouldRefuseBeforeTheWriter_whenTheTargetRoleOrAssignmentIsOutOfScope() {
            when(securityInfoManager.hasPrivilege(actor, "_admin", "w", null)).thenReturn(true);
            when(secUserRoleDao.find(13L)).thenReturn(userRole("201", "doctor", true));
            Function<String, String> writer = former -> {
                throw new AssertionError("The role writer ran for a refused change");
            };

            // An unconfigured role, a missing assignment, and another provider's assignment.
            for (Runnable change : List.<Runnable>of(
                    () -> validator.changeStaffRole(actor, "200", "nonexistent", null, writer),
                    () -> validator.changeStaffRole(actor, "200", "nurse", 12, writer),
                    () -> validator.changeStaffRole(actor, "200", "nurse", 13, writer))) {
                assertThatThrownBy(change::run)
                        .isInstanceOf(SecurityException.class)
                        .hasMessage(UserAdminTargetValidator.OUT_OF_SCOPE);
            }
        }

        @Test
        void shouldRefuseADelegatedAdministrator_whenTheTargetOrStoredRoleIsAdministrative() {
            when(securityInfoManager.hasPrivilege(actor, "_admin.userAdmin", "w", null)).thenReturn(true);
            when(secUserRoleDao.getUserRoles("200")).thenReturn(List.of(userRole("200", "admin", true)));
            when(secUserRoleDao.getUserRoles("203")).thenReturn(List.of(userRole("203", "doctor", true)));
            when(secUserRoleDao.find(14L)).thenReturn(userRole("203", "admin", true));
            Function<String, String> writer = former -> {
                throw new AssertionError("The role writer ran for a refused change");
            };

            assertThatThrownBy(() -> validator.changeStaffRole(actor, "200", "-", null, writer))
                    .isInstanceOf(SecurityException.class)
                    .hasMessage(UserAdminTargetValidator.OUT_OF_SCOPE);
            // The target is ordinary, but the stored assignment it would replace grants administration.
            assertThatThrownBy(() -> validator.changeStaffRole(actor, "203", "-", 14, writer))
                    .isInstanceOf(SecurityException.class)
                    .hasMessage(UserAdminTargetValidator.OUT_OF_SCOPE);
        }
    }
}
