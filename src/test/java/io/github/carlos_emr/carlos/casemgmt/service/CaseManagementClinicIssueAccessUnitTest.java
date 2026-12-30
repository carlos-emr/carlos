/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.casemgmt.service;

import static org.mockito.Mockito.verify;
import java.util.Set;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.dao.ProgramProviderDAO;
import io.github.carlos_emr.carlos.PMmodule.dao.SecUserRoleDao;
import io.github.carlos_emr.carlos.PMmodule.model.SecUserRole;
import io.github.carlos_emr.carlos.PMmodule.service.ProgramManager;
import io.github.carlos_emr.carlos.casemgmt.dao.RoleProgramAccessDAO;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementIssue;
import io.github.carlos_emr.carlos.casemgmt.model.Issue;
import io.github.carlos_emr.carlos.model.security.Secrole;
import io.github.carlos_emr.carlos.services.security.RolesManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@Tag("unit")
class CaseManagementClinicIssueAccessUnitTest {
    private final CaseManagementManagerImpl manager = new CaseManagementManagerImpl();
    private final RoleProgramAccessDAO grants = mock(RoleProgramAccessDAO.class);
    private final ProgramProviderDAO memberships = mock(ProgramProviderDAO.class);
    private final ProgramManager programs = mock(ProgramManager.class);
    private final LoggedInInfo actor = mock(LoggedInInfo.class);
    private final CarlosProperties settings = mock(CarlosProperties.class);

    @BeforeEach
    void configureClinicRoles() {
        var assignments = mock(SecUserRoleDao.class);
        var roles = mock(RolesManager.class);
        var assigned = mock(SecUserRole.class);
        when(assigned.getRoleName()).thenReturn("doctor");
        when(assignments.getUserRoles("17")).thenReturn(List.of(assigned));
        when(roles.getRoles()).thenReturn(List.of(role(1, "Doctor"), role(2, "Nurse")));
        when(actor.getLoggedInProviderNo()).thenReturn("17");
        ReflectionTestUtils.setField(manager, "secUserRoleDao", assignments);
        manager.setRolesManager(roles);
        manager.setRoleProgramAccessDAO(grants);
        manager.setProgramProviderDao(memberships);
        manager.setProgramManager(programs);
    }

    @Test
    void shouldUseClinicWriteGrants_whenProgramsAreDisabled() {
        try (var properties = mockStatic(CarlosProperties.class)) {
            properties.when(CarlosProperties::getInstance).thenReturn(settings);
            assertThat(manager.canWriteIssue(actor, issue("doctor"), 0)).isTrue();
            when(grants.findIssueRolesGrantedTo(List.of(1L), true)).thenReturn(Set.of(2L));
            assertThat(manager.canWriteIssue(actor, issue("nurse"), 0)).isFalse();
            when(grants.findIssueRolesGrantedTo(List.of(1L), false)).thenReturn(Set.of(2L));
            assertThat(manager.canWriteIssue(actor, issue("nurse"), 0)).isTrue();
            verifyNoInteractions(memberships, programs);
        }
    }


    private static CaseManagementIssue issue(String role) {
        var catalogue = new Issue();
        catalogue.setRole(role);
        var issue = new CaseManagementIssue();
        issue.setIssue(catalogue);
        return issue;
    }

    private static Secrole role(long id, String name) {
        var role = new Secrole();
        role.setId(id);
        role.setName(name);
        return role;
    }

    @Test
    void shouldReadGrantsOncePerDisplay_andRecheckOnSave() {
        try (var properties = mockStatic(CarlosProperties.class)) {
            properties.when(CarlosProperties::getInstance).thenReturn(settings);
            when(grants.findIssueRolesGrantedTo(List.of(1L), false)).thenReturn(Set.of(2L)).thenReturn(Set.of());
            var display = manager.issueWriteAccessForDisplay(actor, 0);
            for (int i = 0; i < 40; i++) {
                assertThat(display.test(issue("NURSE"))).isTrue();
                assertThat(display.test(issue("doctor"))).isTrue();
                assertThat(display.test(issue("unknown"))).isFalse();
            }
            verify(grants).findIssueRolesGrantedTo(List.of(1L), false);
            assertThat(manager.canWriteIssue(actor, issue("nurse"), 0)).isFalse();
        }
    }
}
