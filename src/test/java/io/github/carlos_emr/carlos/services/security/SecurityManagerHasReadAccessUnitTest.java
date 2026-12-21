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
package io.github.carlos_emr.carlos.services.security;

import io.github.carlos_emr.carlos.commn.dao.SecObjPrivilegeDao;
import io.github.carlos_emr.carlos.commn.model.SecObjPrivilege;
import io.github.carlos_emr.carlos.commn.model.SecObjPrivilegePrimaryKey;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Verifies that legacy {@link SecurityManager} methods ({@code hasReadAccess},
 * {@code hasWriteAccess}, {@code hasDeleteAccess}, and {@code hasPrivilege}) fail closed when
 * zero {@code secObjPrivilege} rows exist and honor explicit {@code o} denials and row priorities
 * via {@link io.github.carlos_emr.carlos.util.OscarRoleObjectPrivilege}.
 *
 * @since 2026-10-15
 */
@DisplayName("SecurityManager fail-closed and priority-aware privilege checks")
@Tag("unit")
@Tag("security")
class SecurityManagerHasReadAccessUnitTest extends CarlosUnitTestBase {

    /** The session role list of the seeded test login: userrole + "," + provider number. */
    private static final String SEEDED_LOGIN = "doctor,admin,999998";

    private SecObjPrivilegeDao secObjPrivilegeDao;

    @BeforeEach
    void setUp() {
        secObjPrivilegeDao = mock(SecObjPrivilegeDao.class);
        registerMock(SecObjPrivilegeDao.class, secObjPrivilegeDao);
    }

    private void rows(String objectName, SecObjPrivilege... privileges) {
        when(secObjPrivilegeDao.findByObjectNames(List.of(objectName))).thenReturn(List.of(privileges));
    }

    private static SecObjPrivilege row(String roleUserGroup, String objectName, String privilege, int priority) {
        SecObjPrivilege sop = new SecObjPrivilege();
        sop.setId(new SecObjPrivilegePrimaryKey(roleUserGroup, objectName));
        sop.setPrivilege(privilege);
        sop.setPriority(priority);
        return sop;
    }

    @Test
    @DisplayName("should deny read when the login's only row is the seeded doctor o")
    void shouldDenyRead_whenSeededDoctorRowIsBareO() {
        rows("_episode", row("doctor", "_episode", "o", 0));

        assertThat(new SecurityManager().hasReadAccess("_episode", SEEDED_LOGIN)).isFalse();
        verify(secObjPrivilegeDao).findByObjectNames(List.of("_episode"));
    }

    @Test
    @DisplayName("should grant read when the provider number holds x beside the doctor o at priority 0")
    void shouldGrantRead_whenProviderNumberRowHoldsX() {
        rows("_episode", row("doctor", "_episode", "o", 0), row("999998", "_episode", "x", 0));

        assertThat(new SecurityManager().hasReadAccess("_episode", SEEDED_LOGIN)).isTrue();
    }

    @Test
    @DisplayName("should grant read when the doctor role holds x")
    void shouldGrantRead_whenDoctorRoleHoldsX() {
        rows("_episode", row("doctor", "_episode", "x", 0));

        assertThat(new SecurityManager().hasReadAccess("_episode", SEEDED_LOGIN)).isTrue();
    }

    @Test
    @DisplayName("should fail closed across read, write, delete, and hasPrivilege when no rows exist")
    void shouldFailClosed_whenObjectHasNoRowsInDatabase() {
        rows("_episode");

        SecurityManager manager = new SecurityManager();
        assertThat(manager.hasReadAccess("_episode", SEEDED_LOGIN)).isFalse();
        assertThat(manager.hasWriteAccess("_episode", SEEDED_LOGIN)).isFalse();
        assertThat(manager.hasWriteAccess("_episode", SEEDED_LOGIN, false)).isFalse();
        assertThat(manager.hasWriteAccess("_episode", SEEDED_LOGIN, true)).isFalse();
        assertThat(manager.hasDeleteAccess("_episode", SEEDED_LOGIN)).isFalse();
        assertThat(SecurityManager.hasPrivilege("_episode", SEEDED_LOGIN)).isFalse();
    }

    @Test
    @DisplayName("should honor higher-priority NORIGHTS over lower-priority grant across all methods")
    void shouldHonorHigherPriorityNoRights_overLowerPriorityGrant() {
        rows("_rx", row("restricted", "_rx", "o", 1), row("doctor", "_rx", "x", 0));

        SecurityManager manager = new SecurityManager();
        String login = "doctor,restricted,999998";
        assertThat(manager.hasReadAccess("_rx", login)).isFalse();
        assertThat(manager.hasWriteAccess("_rx", login)).isFalse();
        assertThat(manager.hasDeleteAccess("_rx", login)).isFalse();
        assertThat(SecurityManager.hasPrivilege("_rx", login)).isFalse();
    }

    @Test
    @DisplayName("should deny when per-provider priority-0 NORIGHTS overrides doctor grant")
    void shouldDeny_whenPerProviderPriorityZeroNoRightsOverridesDoctorGrant() {
        rows("_rx", row("doctor", "_rx", "x", 0), row("999998", "_rx", "o", 0));

        SecurityManager manager = new SecurityManager();
        assertThat(manager.hasReadAccess("_rx", SEEDED_LOGIN)).isFalse();
        assertThat(manager.hasWriteAccess("_rx", SEEDED_LOGIN, true)).isFalse();
    }
}
