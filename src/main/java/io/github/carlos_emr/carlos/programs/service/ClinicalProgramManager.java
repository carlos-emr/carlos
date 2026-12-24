/**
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
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.programs.service;

import io.github.carlos_emr.carlos.commn.model.ClinicalProgram;
import io.github.carlos_emr.carlos.commn.model.ClinicalProgramStaff;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Site;
import io.github.carlos_emr.carlos.programs.dto.ClinicalProgramFormDto;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Service interface for administering {@link ClinicalProgram} definitions and staff assignments.
 *
 * @since 2026-12-13
 */
public interface ClinicalProgramManager {

    void requireAdminPrivilege(LoggedInInfo loggedInInfo, String right);

    List<ClinicalProgram> getProgramsForAdmin(LoggedInInfo loggedInInfo);

    ClinicalProgram getProgramForEdit(LoggedInInfo loggedInInfo, Integer programId);

    ClinicalProgram saveProgram(LoggedInInfo loggedInInfo, ClinicalProgramFormDto form);

    boolean setActive(LoggedInInfo loggedInInfo, Integer programId, boolean active);

    List<ClinicalProgramStaff> getActiveStaff(LoggedInInfo loggedInInfo, Integer programId);

    ClinicalProgramStaff addStaff(LoggedInInfo loggedInInfo, Integer programId, String providerNo, boolean lead);

    boolean removeStaff(LoggedInInfo loggedInInfo, Integer programId, String providerNo);

    Map<Integer, Long> getEnrolledCounts(LoggedInInfo loggedInInfo, Collection<Integer> programIds);

    Set<Integer> getActiveStaffProgramIds(LoggedInInfo loggedInInfo);

    boolean isSiteRestricted(LoggedInInfo loggedInInfo);

    List<Site> getSelectableSites(LoggedInInfo loggedInInfo);

    List<Provider> getSelectableProviders(LoggedInInfo loggedInInfo);
}
