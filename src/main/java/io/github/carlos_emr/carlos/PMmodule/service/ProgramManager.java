/**
 * Copyright (c) 2024. Magenta Health. All Rights Reserved.
 * <p>
 * Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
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
 * This software was written for
 * Centre for Research on Inner City Health, St. Michael's Hospital,
 * Toronto, Ontario, Canada
 * <p>
 * Modifications made by Magenta Health in 2024.
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.PMmodule.service;

import io.github.carlos_emr.carlos.PMmodule.dao.DefaultRoleAccessDAO;
import io.github.carlos_emr.carlos.PMmodule.dao.ProgramAccessDAO;
import io.github.carlos_emr.carlos.PMmodule.dao.ProgramDao;
import io.github.carlos_emr.carlos.PMmodule.dao.ProgramProviderDAO;
import io.github.carlos_emr.carlos.PMmodule.dao.ProgramTeamDAO;
import io.github.carlos_emr.carlos.PMmodule.model.AccessType;
import io.github.carlos_emr.carlos.PMmodule.model.DefaultRoleAccess;
import io.github.carlos_emr.carlos.PMmodule.model.Program;
import io.github.carlos_emr.carlos.PMmodule.model.ProgramAccess;
import io.github.carlos_emr.carlos.PMmodule.model.ProgramProvider;
import io.github.carlos_emr.carlos.PMmodule.model.ProgramTeam;
import io.github.carlos_emr.carlos.commn.dao.AdmissionDao;
import io.github.carlos_emr.carlos.commn.model.Admission;
import io.github.carlos_emr.carlos.util.LabelValueBean;

import java.util.List;

public interface ProgramManager {

    boolean getEnabled();

    void setEnabled(boolean enabled);

    void setProgramDao(ProgramDao dao);

    void setProgramProviderDAO(ProgramProviderDAO dao);

    void setProgramTeamDAO(ProgramTeamDAO dao);

    void setProgramAccessDAO(ProgramAccessDAO dao);

    void setAdmissionDao(AdmissionDao dao);

    void setDefaultRoleAccessDAO(DefaultRoleAccessDAO dao);

    Program getProgram(String programId);

    Program getProgram(Integer programId);

    Program getProgram(Long programId);

    List<Program> getActiveProgramByFacility(String providerNo, Integer facilityId);

    String getProgramName(String programId);

    Integer getProgramIdByProgramName(String programName);

    List<Program> getAllPrograms();

    List<Program> getAllPrograms(String programStatus, String type, int facilityId);

    List<Program> getCommunityPrograms(Integer facilityId);

    List<Program> getPrograms(Integer facilityId);

    List<Program> getPrograms();

    List<Program> getServicePrograms();

    Program[] getExternalPrograms();

    boolean isServiceProgram(String programId);

    boolean isCommunityProgram(String programId);

    void saveProgram(Program program);

    void removeProgram(String programId);

    List<ProgramProvider> getProgramProviders(String programId);

    List<ProgramProvider> getProgramProvidersByProvider(String providerNo);

    ProgramProvider getProgramProvider(String id);

    ProgramProvider getProgramProvider(String providerNo, String programId);

    void saveProgramProvider(ProgramProvider pp);

    void deleteProgramProvider(String id);

    void deleteProgramProviderByProgramId(Long programId);

    List<ProgramTeam> getProgramTeams(String programId);

    ProgramTeam getProgramTeam(String id);

    void saveProgramTeam(ProgramTeam team);

    /**
     * Deletes a team only when it has no provider or admission references.
     *
     * @param id team identifier
     * @throws org.springframework.dao.DataIntegrityViolationException if the team is still in use
     */
    void deleteProgramTeam(String id);

    boolean teamNameExists(Integer programId, String teamName);

    List<ProgramAccess> getProgramAccesses(String programId);

    ProgramAccess getProgramAccess(String id);

    void saveProgramAccess(ProgramAccess pa);

    void deleteProgramAccess(String id);

    List<AccessType> getAccessTypes();

    AccessType getAccessType(Long id);

    List<ProgramProvider> getAllProvidersInTeam(Integer programId, Integer teamId);

    List<Admission> getAllClientsInTeam(Integer programId, Integer teamId);

    /**
     * Returns whether any admission (current or discharged) in the given program references the team.
     *
     * @param programId Integer program identifier
     * @param teamId Integer team identifier
     * @return boolean {@code true} if at least one admission references the team
     * @throws IllegalArgumentException if either identifier is null or non-positive
     */
    boolean hasAnyAdmissionsInTeam(Integer programId, Integer teamId);

    List<Program> search(Program criteria);

    List<Program> searchByFacility(Program criteria, Integer facilityId);

    Program getHoldingTankProgram();

    ProgramAccess getProgramAccess(String programId, String accessTypeId);

    List<Program> getProgramDomain(String providerNo);

    List<Program> getActiveProgramDomain(String providerNo);

    Program[] getCommunityPrograms();

    List<LabelValueBean> getProgramBeans(String providerNo);

    List<DefaultRoleAccess> getDefaultRoleAccesses();

    DefaultRoleAccess getDefaultRoleAccess(String id);

    void saveDefaultRoleAccess(DefaultRoleAccess dra);

    void deleteDefaultRoleAccess(String id);

    DefaultRoleAccess findDefaultRoleAccess(long roleId, long accessTypeId);

    List<Program> getAllProgramsByRole(String providerNo, int roleId);
}
