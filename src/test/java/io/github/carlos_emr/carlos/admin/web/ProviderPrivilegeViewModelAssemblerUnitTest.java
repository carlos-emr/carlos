/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.admin.web;

import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import io.github.carlos_emr.carlos.admin.service.UserAdminTargetValidator;
import io.github.carlos_emr.carlos.commn.dao.ProviderDataDao;
import io.github.carlos_emr.carlos.commn.dao.SecObjPrivilegeDao;
import io.github.carlos_emr.carlos.commn.dao.SecObjectNameDao;
import io.github.carlos_emr.carlos.commn.dao.SecPrivilegeDao;
import io.github.carlos_emr.carlos.commn.dao.SecRoleDao;
import io.github.carlos_emr.carlos.commn.model.ProviderData;
import io.github.carlos_emr.carlos.commn.model.SecObjPrivilege;
import io.github.carlos_emr.carlos.commn.model.SecObjPrivilegePrimaryKey;
import io.github.carlos_emr.carlos.commn.model.SecObjectName;
import io.github.carlos_emr.carlos.commn.model.SecPrivilege;
import io.github.carlos_emr.carlos.commn.model.SecRole;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link ProviderPrivilegeViewModelAssembler}.
 *
 * @since 2027-01-01
 */
@Tag("unit")
@Tag("admin")
@DisplayName("ProviderPrivilegeViewModelAssembler")
class ProviderPrivilegeViewModelAssemblerUnitTest {

    private final SecRoleDao roleDao = mock(SecRoleDao.class);
    private final SecPrivilegeDao privilegeDao = mock(SecPrivilegeDao.class);
    private final SecObjectNameDao objectDao = mock(SecObjectNameDao.class);
    private final ProviderDataDao providerDao = mock(ProviderDataDao.class);
    private final SecObjPrivilegeDao grantDao = mock(SecObjPrivilegeDao.class);
    private final UserAdminTargetValidator targetValidator = mock(UserAdminTargetValidator.class);

    private final ProviderPrivilegeViewModelAssembler assembler = new ProviderPrivilegeViewModelAssembler(
            roleDao, privilegeDao, objectDao, providerDao, grantDao, targetValidator);

    @Test
    void shouldFilterProtectedRolesObjectsAndProviders_forDelegatedFullAdmin() {
        SecRole adminRole = role("admin");
        SecRole doctorRole = role("doctor");
        when(roleDao.findAllOrderByRole()).thenReturn(List.of(adminRole, doctorRole));

        SecPrivilege read = right("r", "Read Only");
        SecPrivilege own = right("o", "Own Only");
        when(privilegeDao.findAll()).thenReturn(List.of(read, own));

        SecObjectName protectedObj = object("_admin", null);
        SecObjectName queueObj = object("_queue.1", "FAKE Queue");
        SecObjectName scopedObj = object("_edoc$1", "Ignored");
        when(objectDao.findAll()).thenReturn(List.of(protectedObj, queueObj, scopedObj));
        when(objectDao.findDistinctObjectNames()).thenReturn(List.of("_queue.1", "_billing"));

        ProviderData allowed = provider("101", "FAKE-Allowed", "Ann");
        ProviderData hidden = provider("202", "FAKE-Hidden", "Bob");
        when(providerDao.findAllOrderByLastName()).thenReturn(List.of(allowed, hidden));

        SecObjPrivilege allowedRow = grant("101", "_billing", "r", 3);
        SecObjPrivilege hiddenRow = grant("202", "_billing", "r", 1);
        SecObjPrivilege protectedRow = grant("doctor", "_admin", "r", 0);
        when(grantDao.findByRoleUserGroup("%")).thenReturn(List.of(allowedRow, hiddenRow, protectedRow));

        when(targetValidator.isFullAdmin(any())).thenReturn(true);
        when(targetValidator.isSuperAdmin(any())).thenReturn(false);
        when(targetValidator.isSiteScoped(any())).thenReturn(false);
        when(targetValidator.assignableRoleNames(any())).thenReturn(List.of("admin", "doctor"));
        when(targetValidator.isPrivilegedRoleGroup("admin")).thenReturn(true);
        when(targetValidator.isProtectedSecurityObject("_admin")).thenReturn(true);
        when(targetValidator.filterAdministrableProviderNos(any(), anyList())).thenReturn(Set.of("101"));
        when(targetValidator.mayAdministerProvider(any(), any())).thenAnswer(call -> "101".equals(call.getArgument(1)));

        ProviderPrivilegeViewModel model = assembler.assemble(new LoggedInInfo(), null);

        assertThat(model.keyword()).isEmpty();
        assertThat(model.roleNames()).containsExactly("doctor");
        assertThat(model.providers()).extracting(ProviderPrivilegeViewModel.ProviderOption::providerNo)
                .containsExactly("101");
        assertThat(model.securityObjects()).containsExactly(
                new ProviderPrivilegeViewModel.SecurityObjectOption("_queue.1", "(FAKE Queue)"),
                new ProviderPrivilegeViewModel.SecurityObjectOption("_billing", ""));
        assertThat(model.rights()).extracting(
                ProviderPrivilegeViewModel.RightOption::code,
                ProviderPrivilegeViewModel.RightOption::displayDesc,
                ProviderPrivilegeViewModel.RightOption::startsNewLine)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple("r", "Read O", false),
                        org.assertj.core.groups.Tuple.tuple("o", "Own O", true));
        assertThat(model.entries()).extracting(
                ProviderPrivilegeViewModel.PrivilegeEntry::roleUserGroup,
                ProviderPrivilegeViewModel.PrivilegeEntry::roleDisplayName,
                ProviderPrivilegeViewModel.PrivilegeEntry::editable)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple("101", "FAKE-Allowed,Ann", true),
                        org.assertj.core.groups.Tuple.tuple("doctor", "doctor", false));
    }

    @Test
    void shouldSearchByObjectName_whenKeywordIsNotARoleName() {
        when(roleDao.findAllOrderByRole()).thenReturn(List.of(role("doctor")));
        when(grantDao.findByObjectName("_bill%")).thenReturn(List.of(grant("doctor", "_billing", "rw", 2)));
        when(targetValidator.isFullAdmin(any())).thenReturn(true);
        when(targetValidator.isSuperAdmin(any())).thenReturn(true);

        ProviderPrivilegeViewModel model = assembler.assemble(new LoggedInInfo(), "_bill");

        assertThat(model.entries()).singleElement().satisfies(entry -> {
            assertThat(entry.objectName()).isEqualTo("_billing");
            assertThat(entry.privilege()).isEqualTo("rw");
            assertThat(entry.priority()).isEqualTo("2");
            assertThat(entry.editable()).isTrue();
        });
    }

    private static SecRole role(String name) {
        SecRole role = new SecRole();
        role.setName(name);
        return role;
    }

    private static SecPrivilege right(String code, String description) {
        SecPrivilege privilege = new SecPrivilege();
        privilege.setPrivilege(code);
        privilege.setDescription(description);
        return privilege;
    }

    private static SecObjectName object(String id, String description) {
        SecObjectName obj = new SecObjectName();
        obj.setId(id);
        obj.setDescription(description);
        return obj;
    }

    private static ProviderData provider(String id, String lastName, String firstName) {
        ProviderData data = new ProviderData();
        data.set(id);
        data.setLastName(lastName);
        data.setFirstName(firstName);
        return data;
    }

    private static SecObjPrivilege grant(String roleOrProvider, String objectName, String privilege, int priority) {
        SecObjPrivilege grant = new SecObjPrivilege();
        grant.setId(new SecObjPrivilegePrimaryKey(roleOrProvider, objectName));
        grant.setPrivilege(privilege);
        grant.setPriority(priority);
        return grant;
    }
}
