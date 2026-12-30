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
package io.github.carlos_emr.carlos.casemgmt.service;

import io.github.carlos_emr.carlos.casemgmt.dao.RoleProgramAccessDAO;
import io.github.carlos_emr.carlos.PMmodule.dao.ProgramProviderDAO;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementIssue;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Issue searches retain the program DAO's positive Long identifier range.
 * @since 2026-10-24
 */
@Tag("unit")
@Tag("casemgmt")
@DisplayName("Issue search program identifier boundaries")
class CaseManagementIssueProgramIdUnitTest extends CarlosUnitTestBase {
    private ProgramProviderDAO programs;
    private CaseManagementManagerImpl manager;
    private List<CaseManagementIssue> issues;

    private org.mockito.MockedStatic<io.github.carlos_emr.CarlosProperties> configuration;

    @org.junit.jupiter.api.AfterEach
    void closeConfiguration() {
        configuration.close();
    }

    @BeforeEach
    void setUp() {
        var properties = org.mockito.Mockito.spy(io.github.carlos_emr.CarlosProperties.getInstance());
        when(properties.isProgramsEnabled()).thenReturn(true);
        configuration = org.mockito.Mockito.mockStatic(io.github.carlos_emr.CarlosProperties.class);
        configuration.when(io.github.carlos_emr.CarlosProperties::getInstance).thenReturn(properties);
        programs = mock(ProgramProviderDAO.class);
        manager = new CaseManagementManagerImpl();
        manager.setProgramProviderDao(programs);
        issues = List.of(mock(CaseManagementIssue.class));
    }

    @org.junit.jupiter.api.Test
    void shouldUseTheActiveClinicRoleToSearchIssues_whenProgramsAreOff() {
        configuration.when(io.github.carlos_emr.CarlosProperties::getInstance).thenCallRealMethod();
        var roles = mock(io.github.carlos_emr.carlos.services.security.RolesManager.class);
        var assignments = mock(io.github.carlos_emr.carlos.PMmodule.dao.SecUserRoleDao.class);
        var assignment = new io.github.carlos_emr.carlos.PMmodule.model.SecUserRole();
        assignment.setRoleName("doctor");
        var role = new io.github.carlos_emr.carlos.model.security.Secrole();
        role.setName("doctor");
        var dao = mock(io.github.carlos_emr.carlos.casemgmt.dao.IssueDAO.class);
        manager.setIssueDAO(dao);
        org.springframework.test.util.ReflectionTestUtils.setField(manager, "secUserRoleDao", assignments);
        org.springframework.test.util.ReflectionTestUtils.setField(manager, "roleManager", roles);
        manager.setRoleProgramAccessDAO(mock(RoleProgramAccessDAO.class));
        role.setId(1L);
        when(assignments.getUserRoles("999998")).thenReturn(List.of(assignment));
        when(roles.getRoles()).thenReturn(List.of(role));
        when(dao.searchCount("headache", List.of(role))).thenReturn(2);

        assertThat(manager.searchIssuesCount("999998", "0", "headache")).isEqualTo(2);
        manager.searchIssues("999998", "0", "headache", 0, 10);
        verify(dao).search("headache", List.of(role), 0, 10);
        verifyNoInteractions(programs);
    }

    @ParameterizedTest
    @ValueSource(longs = {1L, 1_000_000_000L, Long.MAX_VALUE})
    void shouldQueryProgramMembership_whenIdentifierIsAnyPositiveLong(long program) {
        when(programs.getProgramProviderByProviderProgramId("999998", program)).thenReturn(List.of());
        String id = Long.toString(program);

        assertThat(manager.searchIssuesCount("999998", id, "headache")).isZero();
        assertThat(manager.searchIssues("999998", id, "headache")).isEmpty();
        assertThat(manager.filterIssues(null, "999998", issues, id)).isEmpty();

        verify(programs, times(3)).getProgramProviderByProviderProgramId("999998", program);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"0", "-1", "invalid", "9223372036854775808"})
    void shouldReturnNoIssues_whenProgramIdentifierIsInvalid(String program) {
        assertThat(manager.searchIssuesCount("999998", program, "headache")).isZero();
        assertThat(manager.searchIssues("999998", program, "headache")).isEmpty();
        assertThat(manager.filterIssues(null, "999998", issues, program)).isEmpty();
        verifyNoInteractions(programs);
    }
}
