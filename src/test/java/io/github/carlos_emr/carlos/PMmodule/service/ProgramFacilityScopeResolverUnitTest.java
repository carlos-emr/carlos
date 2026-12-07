/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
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
package io.github.carlos_emr.carlos.PMmodule.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.carlos_emr.carlos.PMmodule.model.Program;
import io.github.carlos_emr.carlos.PMmodule.model.ProgramProvider;
import io.github.carlos_emr.carlos.commn.model.Facility;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Unit tests for {@link ProgramFacilityScopeResolver}: only programs in the acting provider's
 * program domain AND in the current facility are authorized (#6867, #6659).
 *
 * @since 2026-12-06
 */
@Tag("unit")
@Tag("fast")
@DisplayName("ProgramFacilityScopeResolver Unit Tests")
class ProgramFacilityScopeResolverUnitTest {

    private static Program program(int id, Integer facilityId) {
        Program program = new Program();
        program.setId(id);
        program.setFacilityId(facilityId);
        return program;
    }

    private static ProgramProvider membership(Program program) {
        ProgramProvider pp = new ProgramProvider();
        pp.setProgramId((long) program.getId());
        pp.setProgram(program);
        return pp;
    }

    @Test
    void shouldKeepOnlyCurrentFacilityPrograms_whenDomainSpansFacilities() {
        List<ProgramProvider> domain = List.of(
                membership(program(1, 7)), membership(program(2, 8)), membership(program(3, null)));

        Set<Integer> allowed = ProgramFacilityScopeResolver.extractAuthorizedProgramIds(domain, 7, null);

        assertThat(allowed).containsExactly(1);
    }

    @Test
    void shouldReturnEmpty_whenNoMembershipsOrNoFacility() {
        assertThat(ProgramFacilityScopeResolver.extractAuthorizedProgramIds(List.of(), 7, null)).isEmpty();
        assertThat(ProgramFacilityScopeResolver.extractAuthorizedProgramIds(null, 7, null)).isEmpty();
        assertThat(ProgramFacilityScopeResolver.extractAuthorizedProgramIds(
                        List.of(membership(program(1, 7))), null, null))
                .isEmpty();
    }

    @Test
    void shouldNeverMatchNullFacilityProgram_whenCurrentFacilityIsSet() {
        assertThat(ProgramFacilityScopeResolver.isProgramInFacility(program(1, null), 7)).isFalse();
        assertThat(ProgramFacilityScopeResolver.isProgramInFacility(null, 7)).isFalse();
        assertThat(ProgramFacilityScopeResolver.isProgramInFacility(program(1, 7), null)).isFalse();
        assertThat(ProgramFacilityScopeResolver.isProgramInFacility(program(1, 7), 7)).isTrue();
    }

    @Test
    void shouldRequireBothFacilityAndDomain_whenCheckingProgramAuthorized() {
        Program inFacility = program(1, 7);

        assertThat(ProgramFacilityScopeResolver.isProgramAuthorized(inFacility, 7, Set.of(1))).isTrue();
        assertThat(ProgramFacilityScopeResolver.isProgramAuthorized(inFacility, 7, Set.of(2))).isFalse();
        assertThat(ProgramFacilityScopeResolver.isProgramAuthorized(inFacility, 8, Set.of(1))).isFalse();
        assertThat(ProgramFacilityScopeResolver.isProgramAuthorized(inFacility, 7, null)).isFalse();
    }

    @Test
    void shouldThrowSecurityException_whenSessionOrFacilityMissing() {
        assertThatThrownBy(() -> ProgramFacilityScopeResolver.requireCurrentFacilityId(null))
                .isInstanceOf(SecurityException.class);

        LoggedInInfo noFacility = new LoggedInInfo();
        assertThatThrownBy(() -> ProgramFacilityScopeResolver.requireCurrentFacilityId(noFacility))
                .isInstanceOf(SecurityException.class);

        LoggedInInfo withFacilityNoProvider = new LoggedInInfo();
        Facility facility = new Facility();
        facility.setId(7);
        withFacilityNoProvider.setCurrentFacility(facility);
        assertThatThrownBy(() -> ProgramFacilityScopeResolver.requireCurrentFacilityId(withFacilityNoProvider))
                .isInstanceOf(SecurityException.class);
    }
}
