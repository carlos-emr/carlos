/**
 * SPDX-License-Identifier: GPL-3.0-or-later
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
 */
package io.github.carlos_emr.carlos.commn.dao;

import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.SecObjPrivilege;
import io.github.carlos_emr.carlos.commn.model.SecObjPrivilegePrimaryKey;
import io.github.carlos_emr.carlos.model.security.Secuserrole;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.util.Date;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("SecObjPrivilegeDao Integration Tests")
@Tag("integration")
@Tag("dao")
@Tag("security")
@Transactional
class SecObjPrivilegeDaoIntegrationTest extends CarlosTestBase {

    @Autowired
    private SecObjPrivilegeDao secObjPrivilegeDao;

    @Autowired
    private io.github.carlos_emr.carlos.daos.security.SecuserroleDao secuserroleDao;

    @Autowired
    private io.github.carlos_emr.carlos.daos.security.SecobjprivilegeDao secobjprivilegeDao;

    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager entityManager;

    @Test
    @DisplayName("findByFormNamePrivilegeAndProviderNo should ignore inactive provider roles")
    void shouldIgnoreProviderRoles_whenInactive() {
        createRole("inactiveRole", "999901", 0);
        createPrivilege("inactiveRole", "testFormInactive", "|r|");
        entityManager.flush();
        entityManager.clear();

        List<Object[]> result = secObjPrivilegeDao.findByFormNamePrivilegeAndProviderNo(
                "testFormInactive", "|r|", "999901");

        assertThat(result).isEmpty();
    }

    @Test
    @DisplayName("findByFormNamePrivilegeAndProviderNo should return active provider roles")
    void shouldReturnProviderRoles_whenActive() {
        createRole("activeRole", "999902", 1);
        createPrivilege("activeRole", "testFormActive", "|w|");
        entityManager.flush();
        entityManager.clear();

        List<Object[]> result = secObjPrivilegeDao.findByFormNamePrivilegeAndProviderNo(
                "testFormActive", "|w|", "999902");

        assertThat(result).hasSize(1);
        assertThat(result.get(0)[0]).isInstanceOf(SecObjPrivilege.class);
        assertThat(result.get(0)[1]).isInstanceOf(Secuserrole.class);
    }

    @Test
    @DisplayName("should enforce NORIGHTS precedence, _all lockouts, equal-priority ties, and role normalization end to end")
    void shouldEnforceNoRightsPrecedenceAndNormalization_whenEvaluatedAgainstDatabase() {
        io.github.carlos_emr.carlos.managers.SecurityInfoManagerImpl realSecurityInfoManager =
                new io.github.carlos_emr.carlos.managers.SecurityInfoManagerImpl();
        org.springframework.test.util.ReflectionTestUtils.setField(
                realSecurityInfoManager, "secUserRoleDao", secuserroleDao);
        org.springframework.test.util.ReflectionTestUtils.setField(
                realSecurityInfoManager, "secobjprivilegeDao", secobjprivilegeDao);

        createRole("itDoc", "998801", 1);
        createRole("itRestricted", "998801", 1);
        createRole("itInactiveAdmin", "998801", 0);
        // General per-provider priority-0 denial overrides role grant.
        createPrivilege("itDoc", "_itTickler", "x", 0);
        createPrivilege("998801", "_itTickler", "o", 0);
        // Patient-specific priority-0 provider lockout overrides priority-1 role grant.
        createPrivilege("itDoc", "_demographic", "x", 0);
        createPrivilege("itDoc", "_eChart$7701", "x", 0);
        createPrivilege("itDoc", "_demographic$7701", "x", 1);
        createPrivilege("998801", "_demographic$7701", "o", 0);
        // Equal positive-priority role tie deterministically denies.
        createPrivilege("itDoc", "_itTie", "x", 1);
        createPrivilege("itRestricted", "_itTie", "o", 1);
        // _all NORIGHTS denies general and patient access.
        createPrivilege("itDoc", "_itAllDenied", "x", 0);
        createPrivilege("_all", "_itAllDenied", "o", 0);
        createPrivilege("itDoc", "_demographic$7702", "x", 0);
        createPrivilege("_all", "_eChart$7702", "o", 0);
        // Mixed-case / padded roleUserGroup still enforces lockout.
        createPrivilege("itDoc", "_eChart$7703", "x", 0);
        createPrivilege("  ITDOC  ", "_demographic$7703", "o", 0);
        // Inactive role must never grant.
        createPrivilege("itInactiveAdmin", "_itAdminOnly", "x", 0);
        entityManager.flush();
        entityManager.clear();

        LoggedInInfo login = new LoggedInInfo();
        Provider provider = new Provider();
        provider.setProviderNo("998801");
        login.setLoggedInProvider(provider);

        // Ordinary patient 7700 has zero _demographic$7700 / _eChart$7700 rows and must remain allowed.
        assertThat(realSecurityInfoManager.hasPrivilegeReadOnly(login, "_demographic", "r", "7700")).isTrue();
        assertThat(realSecurityInfoManager.isAllowedAccessToPatientRecord(login, 7700)).isTrue();
        assertThat(realSecurityInfoManager.hasPrivilegeReadOnly(login, "_itTickler", "r", null)).isFalse();
        assertThat(realSecurityInfoManager.hasPrivilegeReadOnly(login, "_demographic", "r", "7701")).isFalse();
        assertThat(realSecurityInfoManager.isAllowedAccessToPatientRecord(login, 7701)).isFalse();
        assertThat(realSecurityInfoManager.hasPrivilegeReadOnly(login, "_itTie", "r", null)).isFalse();
        assertThat(realSecurityInfoManager.hasPrivilegeReadOnly(login, "_itAllDenied", "r", null)).isFalse();
        assertThat(realSecurityInfoManager.isAllowedAccessToPatientRecord(login, 7702)).isFalse();
        assertThat(realSecurityInfoManager.isAllowedAccessToPatientRecord(login, 7703)).isFalse();
        assertThat(realSecurityInfoManager.hasPrivilegeReadOnly(login, "_itAdminOnly", "r", null)).isFalse();
        assertThat(realSecurityInfoManager.hasPrivilegeReadOnly(login, "_demographic", "r", "007701")).isFalse();
    }

    private void createRole(String roleName, String providerNo, int activeyn) {
        Secuserrole role = new Secuserrole();
        role.setRoleName(roleName);
        role.setProviderNo(providerNo);
        role.setOrgcd("R0000001");
        role.setActiveyn(activeyn);
        role.setLastUpdateDate(new Date());
        entityManager.persist(role);
    }

    private void createPrivilege(String roleName, String objectName, String privilegeCode) {
        createPrivilege(roleName, objectName, privilegeCode, 1);
    }

    private void createPrivilege(String roleName, String objectName, String privilegeCode, int priority) {
        SecObjPrivilege privilege = new SecObjPrivilege();
        privilege.setId(new SecObjPrivilegePrimaryKey(roleName, objectName));
        privilege.setPrivilege(privilegeCode);
        privilege.setPriority(priority);
        entityManager.persist(privilege);
    }
}
