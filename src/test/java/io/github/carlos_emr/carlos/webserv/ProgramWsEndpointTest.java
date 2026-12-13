/**
 * Copyright (c) 2026. CARLOS EMR Project. All Rights Reserved.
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
package io.github.carlos_emr.carlos.webserv;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import java.util.Collections;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.Mock;

import io.github.carlos_emr.carlos.PMmodule.model.Program;
import io.github.carlos_emr.carlos.PMmodule.model.ProgramProvider;
import io.github.carlos_emr.carlos.managers.ProgramManager2;
import io.github.carlos_emr.carlos.test.base.CarlosSoapTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.webserv.transfer_objects.ProgramProviderTransfer;
import io.github.carlos_emr.carlos.webserv.transfer_objects.ProgramTransfer;

/**
 * SOAP endpoint tests for {@link ProgramWs} using CXF local transport.
 *
 * @since 2026-03-31
 * @see CarlosSoapTestBase
 */
@Tag("unit")
@Tag("endpoint")
@Tag("soap")
@DisplayName("ProgramWs SOAP endpoint tests")
class ProgramWsEndpointTest extends CarlosSoapTestBase {

    @Mock
    private ProgramManager2 mockProgramManager;
    private io.github.carlos_emr.carlos.managers.SecurityInfoManager permissions;

    @Override
    protected Object getServiceBean() {
        ProgramWs ws = new ProgramWs();
        injectDependency(ws, "programManager", mockProgramManager);
        permissions = authorizeEndpoint("r", "_pmm.programList", "_pmm.staffList");
        injectDependency(ws, "securityInfoManager", permissions);
        return ws;
    }

    @Override
    protected Class<?> getServiceInterface() {
        return ProgramWs.class;
    }

    @Test
    @DisplayName("should return all programs via SOAP")
    void shouldReturnAllPrograms_viaSoap() {
        grantEndpointPrivileges(permissions, "r", "_admin");
        Program program = new Program();
        program.setId(1);
        program.setName("Test Program");
        program.setFacilityId(1);
        when(mockProgramManager.getAllPrograms(any(LoggedInInfo.class)))
            .thenReturn(List.of(program));

        ProgramWs proxy = createClient(ProgramWs.class);
        ProgramTransfer[] results = proxy.getAllPrograms();

        assertThat(results).hasSize(1);
        assertThat(results[0].getName()).isEqualTo("Test Program");
    }

    @Test
    @DisplayName("should return null or empty array when no programs (JAXB empty array serialization)")
    void shouldReturnEmptyArray_whenNoProgramsExist() {
        when(mockProgramManager.getAllPrograms(any(LoggedInInfo.class)))
            .thenReturn(Collections.emptyList());

        ProgramWs proxy = createClient(ProgramWs.class);
        ProgramTransfer[] results = proxy.getAllPrograms();

        assertThat(results).isNullOrEmpty();
    }

    @Test
    @DisplayName("should return all program providers via SOAP")
    void shouldReturnAllProgramProviders_viaSoap() {
        grantEndpointPrivileges(permissions, "r", "_admin");
        ProgramProvider pp = new ProgramProvider();
        pp.setProgramId(1L);
        pp.setProviderNo("999");
        when(mockProgramManager.getAllProgramProviders(any(LoggedInInfo.class)))
            .thenReturn(List.of(pp));

        ProgramWs proxy = createClient(ProgramWs.class);
        ProgramProviderTransfer[] results = proxy.getAllProgramProviders();

        assertThat(results).hasSize(1);
        assertThat(results[0].getProviderNo()).isEqualTo("999");
    }

    @Test
    @DisplayName("should return only assigned programs and staff to a non-admin caller")
    void shouldReturnOnlyAssignedProgramsAndStaff_whenCallerIsNotAnAdmin() {
        authorizeEndpoint("r", "_pmm.programList", "_pmm.staffList");
        when(mockLoggedInInfo.getLoggedInProviderNo()).thenReturn("301");

        Program assignedProgram = new Program();
        assignedProgram.setId(1);
        assignedProgram.setName("Assigned Program");
        assignedProgram.setFacilityId(1);
        Program otherProgram = new Program();
        otherProgram.setId(2);
        otherProgram.setName("Other Program");
        otherProgram.setFacilityId(1);

        ProgramProvider assignedStaff = new ProgramProvider();
        assignedStaff.setProgramId(1L);
        assignedStaff.setProviderNo("301");
        ProgramProvider otherStaff = new ProgramProvider();
        otherStaff.setProgramId(2L);
        otherStaff.setProviderNo("302");

        when(mockProgramManager.getProgramDomain(mockLoggedInInfo, "301")).thenReturn(List.of(assignedStaff));
        when(mockProgramManager.getAllPrograms(mockLoggedInInfo)).thenReturn(List.of(assignedProgram, otherProgram));
        when(mockProgramManager.getAllProgramProviders(mockLoggedInInfo)).thenReturn(List.of(assignedStaff, otherStaff));

        ProgramWs proxy = createClient(ProgramWs.class);

        assertThat(proxy.getAllPrograms()).extracting(ProgramTransfer::getName).containsExactly("Assigned Program");
        assertThat(proxy.getAllProgramProviders()).extracting(ProgramProviderTransfer::getProviderNo).containsExactly("301");
    }
}
