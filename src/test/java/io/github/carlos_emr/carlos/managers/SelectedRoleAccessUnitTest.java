/*
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.managers;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.dao.SecObjPrivilegeDao;
import io.github.carlos_emr.carlos.commn.model.SecObjPrivilege;
import io.github.carlos_emr.carlos.commn.model.SecObjPrivilegePrimaryKey;
import io.github.carlos_emr.carlos.model.security.Secuserrole;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("unit")
@DisplayName("Live roles selected by the signed-in session")
class SelectedRoleAccessUnitTest {
    private static final String OBJECT = "_appointment";
    private static final String PROVIDER = "999998";
    private final LoggedInInfo user = mock(LoggedInInfo.class);
    private final SecurityInfoManager security = mock(SecurityInfoManager.class);
    private final SecObjPrivilegeDao privileges = mock(SecObjPrivilegeDao.class);
    private final SelectedRoleAccess roles = new SelectedRoleAccess(security, privileges);

    @Test
    void shouldCheckTheSelectedRolesAgain_forEveryDecision() {
        when(user.getLoggedInProviderNo()).thenReturn(PROVIDER);
        when(security.getRoles(user)).thenReturn(List.of(role("doctor"), role("receptionist")));
        when(privileges.findByObjectNames(List.of(OBJECT))).thenReturn(List.of(grant("doctor", "w")));

        assertThat(roles.allows(user, "receptionist", PROVIDER, OBJECT, "w")).isFalse();
        assertThat(roles.allows(user, "receptionist, DOCTOR ", PROVIDER, OBJECT, "w")).isTrue();
        when(security.getRoles(user)).thenReturn(List.of(role("receptionist")));
        assertThat(roles.allows(user, "receptionist, DOCTOR ", PROVIDER, OBJECT, "w")).isFalse();
    }

    @Test
    void shouldKeepTheProviderRule_whenThePageSelectsOnlyARole() {
        when(user.getLoggedInProviderNo()).thenReturn(PROVIDER);
        when(security.getRoles(user)).thenReturn(List.of(role("doctor")));
        when(privileges.findByObjectNames(List.of(OBJECT)))
                .thenReturn(List.of(grant("doctor", "w"), grant(PROVIDER, "o")));

        assertThat(roles.allows(user, "doctor", "", OBJECT, "w")).isFalse();
    }

    @Test
    void shouldKeepAConfiguredRoleSeparate_whenItsNameIsAlsoTheProviderNumber() {
        when(user.getLoggedInProviderNo()).thenReturn(PROVIDER);
        when(security.isRoleGroup(PROVIDER)).thenReturn(true);
        when(privileges.findByObjectNames(List.of(OBJECT))).thenReturn(List.of(grant(PROVIDER, "w")));

        assertThat(roles.allows(user, "doctor", PROVIDER, OBJECT, "w")).isFalse();
        when(security.getRoles(user)).thenReturn(List.of(role(PROVIDER)));
        assertThat(roles.allows(user, "doctor", PROVIDER, OBJECT, "w")).isTrue();
    }

    @Test
    void shouldRequireTheSignedInIdentity_whenTheSessionOnlyNamesRoles() {
        assertThat(roles.allows(user, "doctor", PROVIDER, OBJECT, "w")).isFalse();
        verifyNoInteractions(security, privileges);
    }

    private static Secuserrole role(String name) {
        var role = new Secuserrole();
        role.setRoleName(name);
        return role;
    }

    private static SecObjPrivilege grant(String name, String right) {
        var grant = new SecObjPrivilege();
        grant.setId(new SecObjPrivilegePrimaryKey(name, OBJECT));
        grant.setPrivilege(right);
        return grant;
    }
}
