/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 *
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.webserv.rest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.Date;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import io.github.carlos_emr.carlos.PMmodule.model.ProgramProvider;
import io.github.carlos_emr.carlos.commn.model.Admission;
import io.github.carlos_emr.carlos.PMmodule.service.AdmissionManager;
import io.github.carlos_emr.carlos.commn.exception.AccessDeniedException;
import io.github.carlos_emr.carlos.managers.ProgramManager2;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.webserv.rest.to.AbstractSearchResponse;
import io.github.carlos_emr.carlos.webserv.rest.to.model.AdmissionTo1;
import io.github.carlos_emr.carlos.webserv.rest.to.model.ProgramTo1;

/**
 * Unit tests for {@link ProgramService}.
 *
 * <p>Verifies the {@code _pmm_management} read privilege check added to the
 * program JAX-RS endpoints (issue #2798). Uses a testable subclass that
 * overrides {@code getLoggedInInfo()} to bypass the CXF HTTP request context,
 * with constructor-injected dependencies.</p>
 *
 * @since 2026-06-29
 * @see ProgramService
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("ProgramService Unit Tests")
@Tag("unit")
@Tag("fast")
class ProgramServiceUnitTest extends CarlosUnitTestBase {

    private static final String SECURITY_OBJECT = "_pmm_management";
    private static final int CURRENT_FACILITY_ID = 7;

    private static ProgramProvider domainMembership(int programId, Integer facilityId) {
        io.github.carlos_emr.carlos.PMmodule.model.Program program = new io.github.carlos_emr.carlos.PMmodule.model.Program();
        program.setId(programId);
        program.setFacilityId(facilityId);
        ProgramProvider pp = new ProgramProvider();
        pp.setProgramId((long) programId);
        pp.setProgram(program);
        return pp;
    }

    @Mock
    private ProgramManager2 mockProgramManager;

    @Mock
    private AdmissionManager mockAdmissionManager;

    @Mock
    private SecurityInfoManager mockSecurityInfoManager;

    private ProgramService service;

    @BeforeEach
    void setUp() {
        LoggedInInfo loggedInInfo = new LoggedInInfo();
        loggedInInfo.setIp("127.0.0.1");
        io.github.carlos_emr.carlos.commn.model.Provider provider = new io.github.carlos_emr.carlos.commn.model.Provider();
        provider.setProviderNo("999998");
        loggedInInfo.setLoggedInProvider(provider);
        io.github.carlos_emr.carlos.commn.model.Facility facility = new io.github.carlos_emr.carlos.commn.model.Facility();
        facility.setId(CURRENT_FACILITY_ID);
        loggedInInfo.setCurrentFacility(facility);

        service = new ProgramService(mockProgramManager, mockAdmissionManager, mockSecurityInfoManager) {
            @Override
            protected LoggedInInfo getLoggedInInfo() {
                return loggedInInfo;
            }
        };
    }

    /**
     * Grants exactly one privilege action on the program security object; every other
     * action is denied. Stubbing the precise action (rather than {@code anyString()})
     * lets the deny tests prove each endpoint checks read ("r") specifically — granting
     * only "w" must still be rejected.
     */
    private void grantOnly(String action) {
        when(mockSecurityInfoManager.hasPrivilege(any(), eq(SECURITY_OBJECT), anyString(), nullable(String.class)))
                .thenReturn(false);
        when(mockSecurityInfoManager.hasPrivilege(any(), eq(SECURITY_OBJECT), eq(action), nullable(String.class)))
                .thenReturn(true);
    }

    @Nested
    @DisplayName("getProgramList")
    @Tag("read")
    class GetProgramList {

        @Test
        @DisplayName("should return program response when caller has _pmm_management read privilege")
        void shouldReturnProgramResponse_whenGrantedReadOnly() throws Exception {
            grantOnly("r");
            when(mockProgramManager.getProgramDomain(any(), any())).thenReturn(new ArrayList<ProgramProvider>());

            AbstractSearchResponse<ProgramTo1> response = service.getProgramList();

            assertThat(response).isNotNull();
            assertThat(response.getTotal()).isZero();
        }

        @Test
        @DisplayName("should throw AccessDeniedException for getProgramList when only write is granted")
        void shouldThrowAccessDenied_forGetProgramListWhenOnlyWriteGranted() {
            grantOnly("w");

            assertThatThrownBy(() -> service.getProgramList())
                    .isInstanceOf(AccessDeniedException.class);

            verifyNoInteractions(mockProgramManager);
        }
    }

    @Nested
    @DisplayName("getPatientList")
    @Tag("read")
    class GetPatientList {

        @Test
        @DisplayName("should return admission response when caller has _pmm_management read privilege")
        void shouldReturnAdmissionResponse_whenGrantedReadOnly() throws Exception {
            grantOnly("r");
            when(mockProgramManager.getProgramDomain(any(), any()))
                    .thenReturn(new ArrayList<>(java.util.List.of(domainMembership(1, CURRENT_FACILITY_ID))));
            when(mockAdmissionManager.findAdmissionsByProgramAndDate(any(), any(), any(Date.class), anyInt(), anyInt()))
                    .thenReturn(new ArrayList<Admission>());

            AbstractSearchResponse<AdmissionTo1> response = service.getPatientList("1", "2026-01-15", 0, 10);

            assertThat(response).isNotNull();
            assertThat(response.getContent()).isEmpty();
            assertThat(response.getTotal()).isZero();
        }

        @Test
        @DisplayName("should throw AccessDeniedException for getPatientList when only write is granted")
        void shouldThrowAccessDenied_forGetPatientListWhenOnlyWriteGranted() {
            grantOnly("w");

            assertThatThrownBy(() -> service.getPatientList("1", null, 0, 10))
                    .isInstanceOf(AccessDeniedException.class);

            verifyNoInteractions(mockAdmissionManager);
        }

        @Test
        @DisplayName("should deny a program outside the provider's program domain")
        void shouldThrowAccessDenied_forProgramOutsideDomain() {
            grantOnly("r");
            when(mockProgramManager.getProgramDomain(any(), any()))
                    .thenReturn(new ArrayList<>(java.util.List.of(domainMembership(1, CURRENT_FACILITY_ID))));

            assertThatThrownBy(() -> service.getPatientList("2", "2026-01-15", 0, 10))
                    .isInstanceOf(AccessDeniedException.class);

            verifyNoInteractions(mockAdmissionManager);
        }

        @Test
        @DisplayName("should deny a domain program that belongs to another facility")
        void shouldThrowAccessDenied_forProgramInOtherFacility() {
            grantOnly("r");
            when(mockProgramManager.getProgramDomain(any(), any()))
                    .thenReturn(new ArrayList<>(java.util.List.of(
                            domainMembership(1, CURRENT_FACILITY_ID + 1), domainMembership(3, null))));

            assertThatThrownBy(() -> service.getPatientList("1", "2026-01-15", 0, 10))
                    .isInstanceOf(AccessDeniedException.class);
            assertThatThrownBy(() -> service.getPatientList("3", "2026-01-15", 0, 10))
                    .isInstanceOf(AccessDeniedException.class);

            verifyNoInteractions(mockAdmissionManager);
        }

        @Test
        @DisplayName("should not default to a cross-facility program when programNo is omitted")
        void shouldRejectDefaultProgram_whenOnlyOtherFacilityProgramsInDomain() {
            grantOnly("r");
            when(mockProgramManager.getProgramDomain(any(), any()))
                    .thenReturn(new ArrayList<>(java.util.List.of(domainMembership(1, CURRENT_FACILITY_ID + 1))));
            when(mockProgramManager.getCurrentProgramInDomain(any(), any()))
                    .thenReturn(domainMembership(1, CURRENT_FACILITY_ID + 1));

            assertThatThrownBy(() -> service.getPatientList(null, "2026-01-15", 0, 10))
                    .isInstanceOf(Exception.class);

            verifyNoInteractions(mockAdmissionManager);
        }
    }
}
