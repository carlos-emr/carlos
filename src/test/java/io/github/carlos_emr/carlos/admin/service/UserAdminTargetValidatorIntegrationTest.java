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

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import org.springframework.transaction.support.TransactionTemplate;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.dao.ProgramProviderDAO;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.PMmodule.dao.SecUserRoleDao;
import io.github.carlos_emr.carlos.commn.dao.OscarLogDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderSiteDao;
import io.github.carlos_emr.carlos.commn.dao.RecycleBinDao;
import io.github.carlos_emr.carlos.commn.dao.SecObjPrivilegeDao;
import io.github.carlos_emr.carlos.commn.dao.SecRoleDao;
import io.github.carlos_emr.carlos.commn.dao.SecurityDao;
import io.github.carlos_emr.carlos.commn.dao.SiteDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.ProviderSite;
import io.github.carlos_emr.carlos.commn.model.ProviderSitePK;
import io.github.carlos_emr.carlos.commn.model.SecObjPrivilege;
import io.github.carlos_emr.carlos.commn.model.SecObjPrivilegePrimaryKey;
import io.github.carlos_emr.carlos.commn.model.SecRole;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.commn.model.Site;
import io.github.carlos_emr.carlos.daos.security.SecobjprivilegeDao;
import io.github.carlos_emr.carlos.daos.security.SecuserroleDao;
import io.github.carlos_emr.carlos.admin.service.RoleCatalogueService.NameSearch;
import io.github.carlos_emr.carlos.admin.service.RoleCatalogueService.NameState;
import io.github.carlos_emr.carlos.integration.smart.service.SmartGrantRevocationCollaborator;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManagerImpl;
import io.github.carlos_emr.carlos.model.security.Secuserrole;
import io.github.carlos_emr.carlos.report.service.ReportProviderRoleService;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * H2 integration tests for {@link UserAdminTargetValidator} and {@link ProviderPrivilegeService}
 * verifying real JPA/Hibernate queries across single-site delegated admin privilege dominance
 * and multisite active-site isolation.
 *
 * @since 2026-12-06
 */
@Tag("integration")
@Tag("service")
@Tag("security")
@Tag("admin")
@Transactional
@DisplayName("UserAdminTargetValidator and ProviderPrivilegeService H2 Integration")
@Isolated("Temporarily sets multisites and multioffice.admin.role.name properties")
class UserAdminTargetValidatorIntegrationTest extends CarlosTestBase {

    private static final String IP = "192.0.2.10";
    private static final String[] PROPS = {"multisites", UserAdminTargetValidator.MULTIOFFICE_ADMIN_ROLE_PROP};

    @Autowired
    private SiteDao siteDao;
    @Autowired
    private ProviderDao providerDao;
    @Autowired
    private ProviderSiteDao providerSiteDao;
    @Autowired
    private SecUserRoleDao pmSecUserRoleDao;
    @Autowired
    @Qualifier("secUserRoleDao")
    private SecuserroleDao secuserroleDao;
    @Autowired
    private SecobjprivilegeDao secobjprivilegeDao;
    @Autowired
    private SecurityDao securityDao;
    @Autowired
    private SecObjPrivilegeDao secObjPrivilegeDao;
    @Autowired
    private SecRoleDao secRoleDao;
    @Autowired
    private RecycleBinDao recycleBinDao;
    @Autowired
    private PlatformTransactionManager transactionManager;
    private SmartGrantRevocationCollaborator smartRevocation;
    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager entityManager;

    private final Map<String, String> originalProps = new HashMap<>();
    private SecurityInfoManager realSecurityInfoManager;
    private UserAdminTargetValidator validator;
    private ProviderPrivilegeService privilegeService;

    private Integer activeSiteA;
    private Integer activeSiteB;
    private Integer inactiveSiteC;

    @BeforeEach
    void setUpFixtures() {
        for (String key : PROPS) {
            originalProps.put(key, CarlosProperties.getInstance().getProperty(key));
        }
        CarlosProperties.getInstance().setProperty("multisites", "off");
        CarlosProperties.getInstance().setProperty(UserAdminTargetValidator.MULTIOFFICE_ADMIN_ROLE_PROP, "siteroot6860");

        SecurityInfoManagerImpl securityImpl = new SecurityInfoManagerImpl();
        ReflectionTestUtils.setField(securityImpl, "secUserRoleDao", secuserroleDao);
        ReflectionTestUtils.setField(securityImpl, "secRoleDao", secRoleDao);
        ReflectionTestUtils.setField(securityImpl, "secobjprivilegeDao", secobjprivilegeDao);
        realSecurityInfoManager = securityImpl;

        validator = new UserAdminTargetValidator(
                realSecurityInfoManager, siteDao, pmSecUserRoleDao, securityDao, secObjPrivilegeDao, secRoleDao);
        smartRevocation = org.mockito.Mockito.mock(SmartGrantRevocationCollaborator.class);
        privilegeService = new ProviderPrivilegeService(
                secObjPrivilegeDao, secRoleDao, recycleBinDao, validator, pmSecUserRoleDao, smartRevocation);

        mergeRole(686001, "admin");
        mergeRole(686002, "doctor");
        mergeRole(686003, "delegated_ua6860");
        mergeRole(686004, "siteroot6860");
        mergeRole(686005, "siteadmin6860");
        mergeRole(686008, "reporting6860");

        savePrivilege("admin", "_admin", "x");
        savePrivilege("delegated_ua6860", "_admin.userAdmin", "w");
        savePrivilege("siteadmin6860", "_admin", "w");
        savePrivilege("siteadmin6860", "_site_access_privacy", "r");
        savePrivilege("reporting6860", "_admin.reporting", "r");

        activeSiteA = createSite("FAKE-SiteA-6860", (byte) 1);
        activeSiteB = createSite("FAKE-SiteB-6860", (byte) 1);
        inactiveSiteC = createSite("FAKE-SiteC-6860", (byte) 0);

        // Providers
        createProvider("686001", "SuperAdmin");
        assignRole("686001", "admin");

        createProvider("686002", "DelegatedUA");
        assignRole("686002", "delegated_ua6860");

        createProvider("686003", "SiteAdminA");
        assignRole("686003", "siteadmin6860");
        linkSite("686003", activeSiteA);
        linkSite("686003", inactiveSiteC);

        createProvider("686004", "DocSiteA");
        assignRole("686004", "doctor");
        linkSite("686004", activeSiteA);

        createProvider("686005", "DocSiteB");
        assignRole("686005", "doctor");
        linkSite("686005", activeSiteB);

        createProvider("686006", "SuperRootSiteA");
        assignRole("686006", "siteroot6860");
        linkSite("686006", activeSiteA);

        createProvider("686007", "DocInactiveSiteC");
        assignRole("686007", "doctor");
        linkSite("686007", inactiveSiteC);

        hibernateTemplate.flush();
        entityManager.flush();
    }

    @Test
    @DisplayName("should mark the privilege transaction for rollback if SMART withdrawal fails")
    void shouldRollBackPrivilegeWrite_whenSmartWithdrawalFails() {
        TransactionInterceptor transactions = new TransactionInterceptor();
        transactions.setTransactionManager(transactionManager);
        transactions.setTransactionAttributeSource(new AnnotationTransactionAttributeSource());
        ProxyFactory factory = new ProxyFactory(privilegeService);
        factory.addAdvice(transactions);
        ProviderPrivilegeService transactionalService = (ProviderPrivilegeService) factory.getProxy();
        whenWithdrawalFails();
        LoggedInInfo admin = actorInfo("686001");
        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            assertThat(status.isRollbackOnly()).isFalse();
            assertThatThrownBy(() -> transactionalService.addPrivileges(admin, "siteadmin6860",
                    List.of(new ProviderPrivilegeService.PrivilegeGrant("_admin.reporting", "r", "0")),
                    IP))
                    .isInstanceOf(IllegalStateException.class).hasMessage("withdrawal failed");
            assertThat(status.isRollbackOnly()).isTrue();
            status.setRollbackOnly();
        });
    }

    @Test
    @DisplayName("should mark the whole role change for rollback if the primary role cannot be stored")
    void shouldRollBackTheRoleChange_whenThePrimaryRoleCannotBeStored() {
        ProgramProviderDAO memberships = org.mockito.Mockito.mock(ProgramProviderDAO.class);
        org.mockito.Mockito.doThrow(new IllegalStateException("FAKE failure")).when(memberships)
                .saveProgramProvider(org.mockito.ArgumentMatchers.any());
        TransactionInterceptor transactions = new TransactionInterceptor();
        transactions.setTransactionManager(transactionManager);
        transactions.setTransactionAttributeSource(new AnnotationTransactionAttributeSource());
        ProxyFactory factory = new ProxyFactory(roleChanges(memberships));
        factory.setProxyTargetClass(true);
        factory.addAdvice(transactions);
        ProviderRoleUpdateService changes = (ProviderRoleUpdateService) factory.getProxy();
        LoggedInInfo admin = actorInfo("686001");

        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            assertThat(status.isRollbackOnly()).isFalse();
            assertThatThrownBy(() -> changes.add(admin, "686004", "reporting6860", 10016L, IP))
                    .isInstanceOf(IllegalStateException.class).hasMessage("FAKE failure");
            assertThat(status.isRollbackOnly()).isTrue();
            status.setRollbackOnly();
        });
    }

    private ProviderRoleUpdateService roleChanges(ProgramProviderDAO memberships) {
        ProviderRoleUpdateService changes =
                new ProviderRoleUpdateService(validator, secuserroleDao, secRoleDao, memberships, recycleBinDao);
        ReflectionTestUtils.setField(changes, "entityManager", entityManager);
        return changes;
    }

    private void whenWithdrawalFails() {
        org.mockito.Mockito.when(smartRevocation.revokeByProviderNos(
                List.of("686003", "siteadmin6860"), "PROVIDER_OR_ROLE_CHANGED"))
                .thenThrow(new IllegalStateException("withdrawal failed"));
    }

    @AfterEach
    void tearDownProps() {
        originalProps.forEach((key, value) -> {
            if (value == null) {
                CarlosProperties.getInstance().remove(key);
            } else {
                CarlosProperties.getInstance().setProperty(key, value);
            }
        });
    }

    private void mergeRole(int roleNo, String roleName) {
        if (secRoleDao.findByName(roleName) != null) {
            return;
        }
        SecRole role = new SecRole();
        role.setName(roleName);
        role.setDescription("Test role " + roleNo);
        secRoleDao.persist(role);
        entityManager.flush();
    }

    private void savePrivilege(String roleGroup, String obj, String priv) {
        SecObjPrivilegePrimaryKey pk = new SecObjPrivilegePrimaryKey(roleGroup, obj);
        SecObjPrivilege existing = secObjPrivilegeDao.find(pk);
        if (existing == null) {
            SecObjPrivilege row = new SecObjPrivilege();
            row.setId(pk);
            row.setPrivilege(priv);
            row.setPriority(0);
            row.setProviderNo("999998");
            secObjPrivilegeDao.persist(row);
        }
    }

    private Integer createSite(String name, byte status) {
        Site site = new Site();
        site.setName(name);
        site.setShortName(name.substring(0, Math.min(10, name.length())));
        site.setBgColor("#FFFFFF");
        site.setStatus(status);
        siteDao.persist(site);
        entityManager.flush();
        return site.getSiteId();
    }

    private void createProvider(String providerNo, String lastName) {
        Provider p = new Provider(providerNo, lastName, "doctor", "F", "GP", "Test");
        p.setStatus("1");
        providerDao.saveProvider(p);
    }

    private void assignRole(String providerNo, String roleName) {
        Secuserrole sur = new Secuserrole();
        sur.setProviderNo(providerNo);
        sur.setRoleName(roleName);
        sur.setActiveyn(1);
        secuserroleDao.save(sur);
    }

    private void linkSite(String providerNo, Integer siteId) {
        ProviderSite ps = new ProviderSite();
        ps.setId(new ProviderSitePK(providerNo, siteId));
        providerSiteDao.persist(ps);
    }

    private LoggedInInfo actorInfo(String providerNo) {
        LoggedInInfo info = new LoggedInInfo();
        Provider p = providerDao.getProvider(providerNo);
        info.setLoggedInProvider(p);
        return info;
    }

    @Test
    void shouldAuditLockedClinicalRows_whenDelegatedAdministratorEditsBilledVisitRoles() {
        mergeRole(686009, "nurse");
        createProvider("686009", "BilledVisit");
        entityManager.flush();
        LoggedInInfo delegated = actorInfo("686002");
        var report = new ReportProviderRoleService(realSecurityInfoManager, secuserroleDao, validator);
        ReflectionTestUtils.setField(report, "entityManager", entityManager);
        Object previousLogDao = ReflectionTestUtils.getField(LogAction.class, "oscarLogDao");
        try {
            ReflectionTestUtils.setField(LogAction.class, "oscarLogDao", applicationContext.getBean(OscarLogDao.class));
            report.add(delegated, Map.of("686009", "nurse"));
            report.update(delegated, "686009", "doctor");
            report.update(delegated, "686009", "doctor");
            entityManager.flush();
            assertThat(entityManager.createQuery(
                    "select r.roleName from Secuserrole r where r.providerNo = '686009'", String.class)
                    .getResultList()).containsExactly("doctor");
            assertThat(entityManager.createQuery(
                    "select l.contentId from OscarLog l where l.providerNo = '686002' and l.content = :content", String.class)
                    .setParameter("content", LogConst.CON_ROLE).getResultList())
                    .containsExactlyInAnyOrder("686009|nurse", "686009|nurse>doctor");
        } finally {
            ReflectionTestUtils.setField(LogAction.class, "oscarLogDao", previousLogDao);
        }
    }

    @Test
    @DisplayName("should enforce delegated admin privilege dominance against real H2 role and privilege rows")
    void shouldEnforcePrivilegeDominance_forDelegatedAdminInH2() {
        LoggedInInfo delegated = actorInfo("686002");
        LoggedInInfo superAdmin = actorInfo("686001");

        assertThat(validator.mayAdministerProvider(delegated, "686001")).isFalse();
        assertThat(validator.mayAdministerProvider(delegated, "686004")).isTrue();
        assertThat(validator.mayAssignRole(delegated, "admin")).isFalse();
        assertThat(validator.mayAssignRole(delegated, "doctor")).isTrue();
        // Role ceiling: no role granting a protected right the delegate lacks, and no re-delegation.
        assertThat(validator.mayAssignRole(delegated, "reporting6860")).isFalse();
        assertThat(validator.mayAssignRole(delegated, "delegated_ua6860")).isFalse();
        // A delegated administrator never administers their own account.
        assertThat(validator.mayAdministerProvider(delegated, "686002")).isFalse();

        assertThat(validator.changeStaffLogin(delegated, () -> "ordinary login")).isEqualTo("ordinary login");
        assertThatThrownBy(() -> validator.changeStaffLogin(actorInfo("686004"),
                () -> { throw new AssertionError("A non-administrator reached the login writer"); }))
                .isInstanceOf(SecurityException.class);

        ProviderRoleUpdateService roleChanges = roleChanges(org.mockito.Mockito.mock(ProgramProviderDAO.class));
        mergeRole(686009, "nurse");
        roleChanges.add(delegated, "686004", "nurse", null, IP);
        assertThatThrownBy(() -> roleChanges.add(delegated, "686001", "nurse", null, IP))
                .isInstanceOf(SecurityException.class);
        assertThat(secuserroleDao.findActiveByProviderNo("686004")).hasSize(2);
        assertThat(secuserroleDao.findActiveByProviderNo("686001")).hasSize(1);

        assertThat(validator.mayAdministerProvider(superAdmin, "686001")).isTrue();
        assertThat(validator.mayAssignRole(superAdmin, "admin")).isTrue();
        assertThat(validator.mayAssignRole(superAdmin, "reporting6860")).isTrue();

        assertThatThrownBy(() -> privilegeService.addPrivileges(
                delegated,
                "delegated_ua6860",
                List.of(new ProviderPrivilegeService.PrivilegeGrant("_admin", "x", "0")),
                IP))
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_admin)");
    }

    @Test
    @DisplayName("should enforce multisite active-site and super-root boundaries against real H2 site links")
    void shouldEnforceMultisiteBoundaries_forSiteScopedAdminInH2() {
        CarlosProperties.getInstance().setProperty("multisites", "on");
        LoggedInInfo siteAdminA = actorInfo("686003");

        Security loginB = new Security();
        loginB.setUserName("docsiteb6860");
        loginB.setProviderNo("686005");
        securityDao.persist(loginB);
        entityManager.flush();

        assertThat(validator.isSiteScoped(siteAdminA)).isTrue();
        assertThat(validator.mayAdministerProvider(siteAdminA, "686004")).isTrue();
        assertThat(validator.mayAdministerProvider(siteAdminA, "686001")).isFalse();
        assertThat(validator.mayAdministerProvider(siteAdminA, "686005")).isFalse();
        assertThat(validator.mayAdministerProvider(siteAdminA, "686006")).isFalse();
        assertThat(validator.mayAdministerProvider(siteAdminA, "686007")).isFalse();
        assertThat(siteDao.findProviderNosSharingActiveSite("686003"))
                .containsExactlyInAnyOrder("686003", "686004", "686006");
        assertThat(providerSiteDao.findLinksAtSharedActiveSites("686003"))
                .allSatisfy(link -> assertThat(link.getId().getSiteId()).isEqualTo(activeSiteA))
                .extracting(link -> link.getId().getProviderNo())
                .containsExactlyInAnyOrder("686003", "686004", "686006");
        assertThat(validator.filterAdministrableProviderNos(siteAdminA,
                List.of("686001", "686003", "686004", "686005", "686006", "686007")))
                .containsExactly("686004");
        assertThat(validator.mayAdministerLogin(siteAdminA, loginB.getSecurityNo())).isFalse();
        assertThat(validator.mayAssignSite(siteAdminA, activeSiteA)).isTrue();
        assertThat(validator.mayAssignSite(siteAdminA, activeSiteB)).isFalse();
        assertThat(validator.mayAssignSite(siteAdminA, inactiveSiteC)).isFalse();
        assertThat(validator.mayAssignRole(siteAdminA, "siteroot6860")).isFalse();
        assertThat(validator.mayAssignRole(siteAdminA, "admin")).isFalse();

        // ProviderSiteDao.findActiveProvidersBySharedSites must exclude providers sharing only inactiveSiteC (686007)
        assertThat(providerSiteDao.findActiveProvidersBySharedSites("686003"))
                .extracting(Provider::getProviderNo)
                .contains("686004")
                .doesNotContain("686005", "686007");

        assertThatThrownBy(() -> privilegeService.deletePrivilege(
                siteAdminA, "siteadmin6860", "_site_access_privacy", IP))
                .isInstanceOf(SecurityException.class)
                .hasMessage(UserAdminTargetValidator.OUT_OF_SCOPE);
    }

    @Test
    @DisplayName("should keep the shipped super-root admin role unrestricted when the seed grants it site access privacy")
    void shouldKeepTheSuperRootAdministratorUnrestricted_whenTheSeedGrantsItSitePrivacy() {
        // The shipped configuration: multioffice.admin.role.name=admin, and the seed data grants the
        // admin role _site_access_privacy (x) beside _admin (x).
        CarlosProperties.getInstance().setProperty("multisites", "on");
        CarlosProperties.getInstance().setProperty(UserAdminTargetValidator.MULTIOFFICE_ADMIN_ROLE_PROP, "admin");
        savePrivilege("admin", "_site_access_privacy", "x");
        hibernateTemplate.flush();
        entityManager.flush();
        // 686001 holds admin and has no site of its own.
        LoggedInInfo superAdmin = actorInfo("686001");
        LoggedInInfo siteAdminA = actorInfo("686003");

        assertThat(realSecurityInfoManager.hasPrivilege(superAdmin, "_site_access_privacy", "r", null)).isTrue();
        assertThat(validator.isSiteScoped(superAdmin)).isFalse();
        assertThat(validator.isSuperAdmin(superAdmin)).isTrue();
        assertThat(validator.mayAdministerProvider(superAdmin, "686001")).isTrue();
        assertThat(validator.mayAdministerProvider(superAdmin, "686005")).isTrue();
        assertThat(validator.mayAdministerProvider(superAdmin, "686003")).isTrue();
        assertThat(validator.mayAssignRole(superAdmin, "admin")).isTrue();
        assertThat(validator.mayAssignSite(superAdmin, activeSiteB)).isTrue();
        assertThat(privilegeService.addPrivileges(superAdmin, "siteadmin6860",
                List.of(new ProviderPrivilegeService.PrivilegeGrant("_admin.reporting", "r", "0")),
                IP).changed())
                .isTrue();
        assertThat(secObjPrivilegeDao.find(new SecObjPrivilegePrimaryKey("siteadmin6860", "_admin.reporting")))
                .isNotNull();

        // A site administrator still reaches neither the super-root role nor the accounts holding it.
        assertThat(validator.isSiteScoped(siteAdminA)).isTrue();
        assertThat(validator.mayAdministerProvider(siteAdminA, "686001")).isFalse();
        assertThat(validator.mayAssignRole(siteAdminA, "admin")).isFalse();
    }

    @Test
    void shouldRejectConflictingNames_whenSavingCatalogueChanges() {
        RoleCatalogueService catalogue = new RoleCatalogueService(secRoleDao, validator);
        LoggedInInfo actor = actorInfo("686002");
        createProvider("AB7068", "RoleConflict");
        savePrivilege("OldGrant", "_appointment", "r");
        assignRole("686004", "OldAssignment");
        entityManager.flush();
        assertThat(catalogue.add(actor, "Care Team", IP)).isTrue();
        for (String name : new String[]{"", "A", "123", "-123", "１２３", "12 34", "AB7068", "ab7068", "_all",
                "_principal", "Admin", "SiteRoot6860", "OldGrant", "oldgrant", "oldassignment", "Care Team",
                "care TEAM", "CareTeam", " Care Team", "Care  Team", "Care,Admin", "Care$Team",
                "ABCDEFGHIJKLMNOPQRSTUVWXYZ12345"}) {
            assertThat(catalogue.add(actor, name, IP)).as("add %s", name).isFalse();
            assertThat(catalogue.rename(actor, "Care Team", name, IP)).as("rename to %s", name).isFalse();
        }
        assertThat(catalogue.rename(actor, "Care Team", "Intake", IP)).isTrue();
        entityManager.flush();
        entityManager.clear();
        assertThat(secRoleDao.findByName("Care Team")).isNull();
        assertThat(secRoleDao.findByName("Intake").getDescription()).isEqualTo("Intake");
        assertThat(entityManager.createQuery("select concat(l.action, '|', l.contentId, '|', l.ip) from OscarLog l"
                + " where l.providerNo = '686002' and l.content = 'role'", String.class).getResultList())
                .containsExactlyInAnyOrder("add|Care Team|" + IP, "update|Intake|" + IP);
    }

    @Test
    void shouldPreserveProtectedAndReferencedRoles_whenEditingCatalogue() {
        RoleCatalogueService catalogue = new RoleCatalogueService(secRoleDao, validator);
        LoggedInInfo actor = actorInfo("686001");
        for (String original : new String[]{"admin", "siteroot6860", "doctor", "reporting6860", "missing", ""}) {
            assertThat(catalogue.rename(actor, original, "Intake", IP)).as("rename %s", original).isFalse();
        }
        assertThat(secRoleDao.findByName("Intake")).isNull();
        CarlosProperties.getInstance().setProperty("multisites", "on");
        for (String mayNot : new String[]{"686003", "686004"}) {
            assertThatThrownBy(() -> catalogue.add(actorInfo(mayNot), "Intake", IP)).isInstanceOf(SecurityException.class);
            assertThatThrownBy(() -> catalogue.rename(actorInfo(mayNot), "doctor", "Intake", IP))
                    .isInstanceOf(SecurityException.class);
        }
        assertThat(secRoleDao.findByName("Intake")).isNull();
    }

    @Test
    void shouldSayWhatANameIsGoodFor_whenItIsLookedUp() {
        RoleCatalogueService catalogue = new RoleCatalogueService(secRoleDao, validator);
        LoggedInInfo actor = actorInfo("686002");
        mergeRole(686009, "Care Team");

        assertThat(catalogue.search(actor, "C", true)).isEqualTo(new NameSearch("C", NameState.TOO_SHORT));
        assertThat(catalogue.search(actor, "Intake", true)).isEqualTo(new NameSearch("Intake", NameState.FREE));
        assertThat(catalogue.search(actor, "Care  Team", true)).isEqualTo(new NameSearch("Care  Team", NameState.BLOCKED));
        assertThat(catalogue.search(actor, "Care Team", true)).isEqualTo(new NameSearch("Care Team", NameState.EDITABLE));
        assertThat(catalogue.search(actor, "doctor", true)).isEqualTo(new NameSearch("doctor", NameState.BLOCKED));
        assertThat(catalogue.search(actor, "doctor", false)).isEqualTo(new NameSearch("doctor", NameState.EDITABLE));
    }
}
