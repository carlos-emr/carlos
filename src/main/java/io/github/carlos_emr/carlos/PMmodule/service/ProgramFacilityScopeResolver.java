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

import io.github.carlos_emr.carlos.PMmodule.dao.ProgramDao;
import io.github.carlos_emr.carlos.PMmodule.dao.ProgramProviderDAO;
import io.github.carlos_emr.carlos.PMmodule.model.Program;
import io.github.carlos_emr.carlos.PMmodule.model.ProgramProvider;
import io.github.carlos_emr.carlos.commn.model.Facility;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Resolves the set of programs a logged-in provider is authorized to query within their
 * current facility.
 *
 * <p>A program is authorized only when BOTH conditions hold:
 * <ol>
 *   <li>The provider holds a {@code program_provider} membership for that program
 *       (program domain membership).</li>
 *   <li>The program's {@code facilityId} equals {@code loggedInInfo.getCurrentFacility().getId()}
 *       (never matching null or cross-facility programs).</li>
 * </ol>
 * </p>
 *
 * @since 2026-12-06
 */
public final class ProgramFacilityScopeResolver {

    private ProgramFacilityScopeResolver() {
    }

    /**
     * Requires a logged-in provider with a current facility and returns the facility ID.
     *
     * @param loggedInInfo LoggedInInfo the current authenticated session context
     * @return Integer the non-null current facility identifier
     * @throws SecurityException if {@code loggedInInfo}, the provider number, or current facility is absent
     */
    public static Integer requireCurrentFacilityId(LoggedInInfo loggedInInfo) {
        if (loggedInInfo == null) {
            throw new SecurityException("Facility and program authorization requires an authenticated session");
        }
        String providerNo = loggedInInfo.getLoggedInProviderNo();
        Facility facility = loggedInInfo.getCurrentFacility();
        if (providerNo == null || providerNo.isBlank() || facility == null || facility.getId() == null) {
            throw new SecurityException("Facility and program authorization requires a current facility");
        }
        return facility.getId();
    }

    /**
     * Returns the program IDs in the acting provider's program domain that belong to the
     * current facility.
     *
     * @param loggedInInfo       LoggedInInfo the authenticated user context
     * @param programProviderDAO ProgramProviderDAO providing program domain memberships
     * @param programDao         ProgramDao used to resolve program metadata when the association is unhydrated
     * @return unmodifiable set of authorized program IDs within the current facility
     * @throws SecurityException if the authenticated user or current facility is absent
     */
    public static Set<Integer> resolveAuthorizedProgramIds(
            LoggedInInfo loggedInInfo,
            ProgramProviderDAO programProviderDAO,
            ProgramDao programDao) {
        Integer currentFacilityId = requireCurrentFacilityId(loggedInInfo);
        String providerNo = loggedInInfo.getLoggedInProviderNo();
        List<ProgramProvider> memberships = programProviderDAO == null
                ? List.of() : programProviderDAO.getProgramDomain(providerNo);
        return extractAuthorizedProgramIds(memberships, currentFacilityId, programDao);
    }

    /**
     * Filters a preloaded list of {@link ProgramProvider} domain rows to the IDs whose
     * program belongs to {@code currentFacilityId}.
     *
     * @param memberships       List of ProgramProvider domain rows for the acting provider
     * @param currentFacilityId Integer the acting user's current facility ID
     * @param programDao        ProgramDao fallback lookup when {@link ProgramProvider#getProgram()} is null; may be null
     * @return unmodifiable set of authorized program IDs within the current facility
     */
    public static Set<Integer> extractAuthorizedProgramIds(
            List<ProgramProvider> memberships,
            Integer currentFacilityId,
            ProgramDao programDao) {
        if (memberships == null || memberships.isEmpty() || currentFacilityId == null) {
            return Set.of();
        }
        Set<Integer> allowed = new LinkedHashSet<>();
        for (ProgramProvider membership : memberships) {
            if (membership == null || membership.getProgramId() == null) {
                continue;
            }
            int programId = membership.getProgramId().intValue();
            Program program = membership.getProgram();
            if (program == null && programDao != null) {
                program = programDao.getProgram(programId);
            }
            if (isProgramInFacility(program, currentFacilityId)) {
                allowed.add(programId);
            }
        }
        return Collections.unmodifiableSet(allowed);
    }

    /**
     * Checks whether the given program belongs strictly to the specified facility.
     *
     * @param program           Program the program entity to inspect
     * @param currentFacilityId Integer the required facility ID
     * @return boolean true when both are non-null and {@code program.getFacilityId()} equals {@code currentFacilityId}
     */
    public static boolean isProgramInFacility(Program program, Integer currentFacilityId) {
        return program != null
                && program.getId() != null
                && currentFacilityId != null
                && Objects.equals(program.getFacilityId(), currentFacilityId);
    }

    /**
     * Checks whether the given program is both in the specified facility and in the provider's
     * authorized program domain ID set.
     *
     * @param program              Program the candidate program
     * @param currentFacilityId    Integer the acting user's current facility ID
     * @param authorizedProgramIds Set of authorized program IDs in the provider's domain
     * @return boolean true if the program is permitted
     */
    public static boolean isProgramAuthorized(
            Program program,
            Integer currentFacilityId,
            Set<Integer> authorizedProgramIds) {
        return isProgramInFacility(program, currentFacilityId)
                && authorizedProgramIds != null
                && authorizedProgramIds.contains(program.getId());
    }
}
