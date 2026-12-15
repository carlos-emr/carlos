/**
 * Copyright (c) 2024. Magenta Health. All Rights Reserved.
 * <p>
 * Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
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

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

public class ProgramManagerImpl implements ProgramManager {

    private ProgramDao programDao;
    private ProgramProviderDAO programProviderDAO;
    private ProgramTeamDAO programTeamDAO;
    private ProgramAccessDAO programAccessDAO;
    private AdmissionDao admissionDao;
    private DefaultRoleAccessDAO defaultRoleAccessDAO;

    private boolean enabled;

    public boolean getEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public void setProgramDao(ProgramDao dao) {
        this.programDao = dao;
    }

    public void setProgramProviderDAO(ProgramProviderDAO dao) {
        this.programProviderDAO = dao;
    }

    public void setProgramTeamDAO(ProgramTeamDAO dao) {
        this.programTeamDAO = dao;
    }

    public void setProgramAccessDAO(ProgramAccessDAO dao) {
        this.programAccessDAO = dao;
    }

    public void setAdmissionDao(AdmissionDao dao) {
        this.admissionDao = dao;
    }

    public void setDefaultRoleAccessDAO(DefaultRoleAccessDAO dao) {
        this.defaultRoleAccessDAO = dao;
    }

    public Program getProgram(String programId) {
        return programDao.getProgram(Integer.valueOf(programId));
    }

    public Program getProgram(Integer programId) {
        return programDao.getProgram(programId);
    }

    public Program getProgram(Long programId) {
        return programDao.getProgram(Integer.valueOf(programId.intValue()));
    }

    public List<Program> getActiveProgramByFacility(String providerNo, Integer facilityId) {
        List<Program> programs = new ArrayList<Program>();
        for (ProgramProvider programProvider : programProviderDAO.getProgramDomainByFacility(providerNo, facilityId)) {
            Program program = this.getProgram(programProvider.getProgramId());
            if (program.isActive()) {
                programs.add(program);
            }
        }
        return programs;
    }

    public String getProgramName(String programId) {
        return programDao.getProgramName(Integer.valueOf(programId));
    }

    public Integer getProgramIdByProgramName(String programName) {
        return programDao.getProgramIdByProgramName(programName);
    }

    public List<Program> getAllPrograms() {
        return programDao.getAllPrograms();
    }

    public List<Program> getAllPrograms(String programStatus, String type, int facilityId) {
        return programDao.getAllPrograms(programStatus, type, facilityId);
    }

    public List<Program> getCommunityPrograms(Integer facilityId) {
        return programDao.getPrograms();
    }

    public List<Program> getPrograms(Integer facilityId) {
        return programDao.getAllPrograms();
    }

    public List<Program> getPrograms() {
        return programDao.getPrograms();
    }

    public List<Program> getServicePrograms() {
        return programDao.getProgramsByType(null, Program.SERVICE_TYPE, null);
    }

    public Program[] getExternalPrograms() {
        return programDao.getProgramsByType(null, Program.EXTERNAL_TYPE, true).toArray(new Program[0]);
    }

    public boolean isServiceProgram(String programId) {
        return programDao.isServiceProgram(Integer.valueOf(programId));
    }

    public boolean isCommunityProgram(String programId) {
        return programDao.isCommunityProgram(Integer.valueOf(programId));
    }

    public void saveProgram(Program program) {
        if (program.isHoldingTank()) {
            programDao.resetHoldingTank();
        }
        programDao.saveProgram(program);
    }

    public void removeProgram(String programId) {
        programDao.removeProgram(Integer.valueOf(programId));
    }

    public List<ProgramProvider> getProgramProviders(String programId) {
        return programProviderDAO.getProgramProviders(Long.valueOf(programId));
    }

    public List<ProgramProvider> getProgramProvidersByProvider(String providerNo) {
        return programProviderDAO.getProgramProvidersByProvider(providerNo);
    }

    public ProgramProvider getProgramProvider(String id) {
        return programProviderDAO.getProgramProvider(Long.valueOf(id));
    }

    public ProgramProvider getProgramProvider(String providerNo, String programId) {
        return programProviderDAO.getProgramProvider(providerNo, Long.valueOf(programId));
    }

    public void saveProgramProvider(ProgramProvider pp) {
        programProviderDAO.saveProgramProvider(pp);
    }

    public void deleteProgramProvider(String id) {
        programProviderDAO.deleteProgramProvider(Long.valueOf(id));
    }

    public void deleteProgramProviderByProgramId(Long programId) {
        programProviderDAO.deleteProgramProviderByProgramId(programId);
    }

    public List<ProgramTeam> getProgramTeams(String programId) {
        return programTeamDAO.getProgramTeams(Integer.valueOf(programId));
    }

    public ProgramTeam getProgramTeam(String id) {
        return programTeamDAO.getProgramTeam(Integer.valueOf(id));
    }

    public void saveProgramTeam(ProgramTeam team) {
        programTeamDAO.saveProgramTeam(team);
    }

    /** {@inheritDoc} */
    @Override
    public void deleteProgramTeam(String id) {
        final Integer teamId;
        try {
            teamId = Integer.valueOf(id);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Program team ID must be an integer", e);
        }
        ProgramTeam team = programTeamDAO.getProgramTeam(teamId);
        if (team != null && (hasAnyAdmissionsInTeam(team.getProgramId(), teamId)
                || !getAllProvidersInTeam(team.getProgramId(), teamId).isEmpty())) {
            throw new org.springframework.dao.DataIntegrityViolationException("Program team is still referenced");
        }
        programTeamDAO.deleteProgramTeam(teamId);
    }

    public boolean teamNameExists(Integer programId, String teamName) {
        return programTeamDAO.teamNameExists(programId, teamName);
    }

    public List<ProgramAccess> getProgramAccesses(String programId) {
        return programAccessDAO.getAccessListByProgramId(Long.valueOf(programId));
    }

    public ProgramAccess getProgramAccess(String id) {
        return programAccessDAO.getProgramAccess(Long.valueOf(id));
    }

    public void saveProgramAccess(ProgramAccess pa) {
        programAccessDAO.saveProgramAccess(pa);
    }

    public void deleteProgramAccess(String id) {
        programAccessDAO.deleteProgramAccess(Long.valueOf(id));
    }

    public List<AccessType> getAccessTypes() {
        return programAccessDAO.getAccessTypes();
    }

    public AccessType getAccessType(Long id) {
        return programAccessDAO.getAccessType(id);
    }

    public List<ProgramProvider> getAllProvidersInTeam(Integer programId, Integer teamId) {
        return this.programProviderDAO.getProgramProvidersInTeam(programId, teamId);
    }

    public List<Admission> getAllClientsInTeam(Integer programId, Integer teamId) {
        return admissionDao.getAdmissionsInTeam(programId, teamId);
    }

    /** {@inheritDoc} */
    @Override
    public boolean hasAnyAdmissionsInTeam(Integer programId, Integer teamId) {
        return admissionDao.hasAnyAdmissionsInTeam(programId, teamId);
    }

    public List<Program> search(Program criteria) {
        return this.programDao.search(criteria);
    }

    public List<Program> searchByFacility(Program criteria, Integer facilityId) {
        return this.programDao.searchByFacility(criteria, facilityId);
    }

    public Program getHoldingTankProgram() {
        return this.programDao.getHoldingTankProgram();
    }

    public ProgramAccess getProgramAccess(String programId, String accessTypeId) {
        return this.programAccessDAO.getProgramAccess(Long.valueOf(programId), Long.valueOf(accessTypeId));
    }

    public List<Program> getProgramDomain(String providerNo) {
        List<Program> programDomain = new ArrayList<Program>();

        for (Iterator<?> i = programProviderDAO.getProgramDomain(providerNo).iterator(); i.hasNext(); ) {
            ProgramProvider programProvider = (ProgramProvider) i.next();
            Program p = getProgram(programProvider.getProgramId());
            if (p != null)
                programDomain.add(p);
        }

        return programDomain;
    }

    public List<Program> getActiveProgramDomain(String providerNo) {
        List<Program> programDomain = new ArrayList<Program>();

        for (Iterator<?> i = programProviderDAO.getActiveProgramDomain(providerNo).iterator(); i.hasNext(); ) {
            ProgramProvider programProvider = (ProgramProvider) i.next();
            Program p = getProgram(programProvider.getProgramId());
            if (p != null)
                programDomain.add(p);
        }

        return programDomain;
    }

    public Program[] getCommunityPrograms() {
        return programDao.getProgramsByType(null, Program.COMMUNITY_TYPE, null).toArray(new Program[0]);
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    public List<LabelValueBean> getProgramBeans(String providerNo) {
        if (providerNo == null || "".equalsIgnoreCase(providerNo.trim())) return new ArrayList<LabelValueBean>();
        ArrayList<LabelValueBean> pList = new ArrayList<LabelValueBean>();
        List<Program> programs = programDao.getProgramsByType(null, Program.COMMUNITY_TYPE, null);
        for (Program program : programs) {
            pList.add(new LabelValueBean(program.getName(), program.getId().toString()));
        }
        return pList;
    }

    public List<DefaultRoleAccess> getDefaultRoleAccesses() {
        return defaultRoleAccessDAO.getDefaultRoleAccesses();
    }

    public DefaultRoleAccess getDefaultRoleAccess(String id) {
        return defaultRoleAccessDAO.getDefaultRoleAccess(Long.valueOf(id));
    }

    public void saveDefaultRoleAccess(DefaultRoleAccess dra) {
        defaultRoleAccessDAO.saveDefaultRoleAccess(dra);
    }

    public void deleteDefaultRoleAccess(String id) {
        defaultRoleAccessDAO.deleteDefaultRoleAccess(Long.valueOf(id));
    }

    public DefaultRoleAccess findDefaultRoleAccess(long roleId, long accessTypeId) {
        return defaultRoleAccessDAO.find(Long.valueOf(roleId), Long.valueOf(accessTypeId));
    }

    public List<Program> getAllProgramsByRole(String providerNo, int roleId) {
        List<Program> results = new ArrayList<Program>();
        List<ProgramProvider> ppList = programProviderDAO.getProgramProvidersByProvider(providerNo);
        for (ProgramProvider pp : ppList) {
            if (pp.getRoleId().intValue() == roleId) {
                Program p = programDao.getProgram(pp.getProgramId().intValue());
                results.add(p);
            }
        }
        return results;
    }
}