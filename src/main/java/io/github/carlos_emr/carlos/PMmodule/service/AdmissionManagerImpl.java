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

import java.util.ArrayList;
import java.util.Date;
import java.util.List;

import io.github.carlos_emr.carlos.PMmodule.dao.ClientReferralDAO;
import io.github.carlos_emr.carlos.PMmodule.dao.ProgramClientStatusDAO;
import io.github.carlos_emr.carlos.PMmodule.dao.ProgramDao;
import io.github.carlos_emr.carlos.PMmodule.dao.ProgramQueueDao;
import io.github.carlos_emr.carlos.PMmodule.dao.VacancyDao;
import io.github.carlos_emr.carlos.PMmodule.exception.AdmissionException;
import io.github.carlos_emr.carlos.PMmodule.exception.AlreadyAdmittedException;
import io.github.carlos_emr.carlos.PMmodule.exception.ProgramFullException;
import io.github.carlos_emr.carlos.PMmodule.exception.ServiceRestrictionException;
import io.github.carlos_emr.carlos.PMmodule.model.AdmissionSearchBean;
import io.github.carlos_emr.carlos.PMmodule.model.ClientReferral;
import io.github.carlos_emr.carlos.PMmodule.model.Program;
import io.github.carlos_emr.carlos.PMmodule.model.ProgramClientRestriction;
import io.github.carlos_emr.carlos.PMmodule.model.ProgramQueue;
import io.github.carlos_emr.carlos.PMmodule.model.Vacancy;
import io.github.carlos_emr.carlos.commn.dao.AdmissionDao;
import io.github.carlos_emr.carlos.commn.model.Admission;
import io.github.carlos_emr.carlos.commn.model.JointAdmission;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.log.LogAction;

@Transactional
public class AdmissionManagerImpl implements AdmissionManager {

    private AdmissionDao dao;
    private ProgramDao programDao;
    private ProgramQueueDao programQueueDao;
    private ClientReferralDAO clientReferralDAO;
    private ProgramClientStatusDAO programClientStatusDAO;
    private ClientRestrictionManager clientRestrictionManager;

    public List<Admission> getAdmissions_archiveView(String programId, Integer demographicNo) {
        return dao.getAdmissions_archiveView(Integer.valueOf(programId), demographicNo);
    }

    public Admission getAdmission(String programId, Integer demographicNo) {
        return dao.getAdmission(Integer.valueOf(programId), demographicNo);
    }

    public Admission getCurrentAdmission(String programId, Integer demographicNo) {
        return dao.getCurrentAdmission(Integer.valueOf(programId), demographicNo);
    }

    public List<Admission> getAdmissionsByFacility(Integer demographicNo, Integer facilityId) {
        return dao.getAdmissionsByFacility(demographicNo, facilityId);
    }

    public List<Admission> getCurrentAdmissionsByFacility(Integer demographicNo, Integer facilityId) {
        return dao.getCurrentAdmissionsByFacility(demographicNo, facilityId);
    }

    public List<Admission> getAdmissions() {
        return dao.getAdmissions();
    }

    public List<Admission> getAdmissions(Integer demographicNo) {
        return dao.getAdmissions(demographicNo);
    }

    public List<Admission> getCurrentAdmissions(Integer demographicNo) {
        return dao.getCurrentAdmissions(demographicNo);
    }


    public List<Admission> getCurrentServiceProgramAdmission(Integer demographicNo) {
        return dao.getCurrentServiceProgramAdmission(programDao, demographicNo);
    }

    public Admission getCurrentExternalProgramAdmission(Integer demographicNo) {
        return dao.getCurrentExternalProgramAdmission(programDao, demographicNo);
    }

    public Admission getCurrentCommunityProgramAdmission(Integer demographicNo) {
        return dao.getCurrentCommunityProgramAdmission(programDao, demographicNo);
    }

    public List<Admission> getCurrentAdmissionsByProgramId(String programId) {
        return dao.getCurrentAdmissionsByProgramId(Integer.valueOf(programId));
    }

    public Admission getAdmission(Long id) {
        return dao.getAdmission(id.intValue());
    }

    public Admission getAdmission(Integer id) {
        return dao.getAdmission(id);
    }

    public Admission getTemporaryAdmission(Integer demographicNo) {
        return dao.getTemporaryAdmission(demographicNo);
    }

    public List<Admission> getCurrentTemporaryProgramAdmission(Integer demographicNo) {
        Admission admission = dao.getTemporaryAdmission(demographicNo);
        if (admission != null) {
            List<Admission> results = new ArrayList<Admission>();
            results.add(admission);
            return results;
        }
        return null;
    }

    public boolean isDependentInDifferentProgramFromHead(Integer demographicNo, List<JointAdmission> dependentList) {
        return false;
    }

    public List search(AdmissionSearchBean searchBean) {
        return dao.search(searchBean);
    }

    public void setAdmissionDao(AdmissionDao dao) {
        this.dao = dao;
    }

    @Autowired
    public void setProgramDao(ProgramDao programDao) {
        this.programDao = programDao;
    }

    @Autowired
    public void setProgramQueueDao(ProgramQueueDao dao) {
        this.programQueueDao = dao;
    }

    @Autowired
    public void setClientReferralDAO(ClientReferralDAO dao) {
        this.clientReferralDAO = dao;
    }


    @Autowired
    public void setProgramClientStatusDAO(ProgramClientStatusDAO programClientStatusDAO) {
        this.programClientStatusDAO = programClientStatusDAO;
    }

    @Autowired
    public void setClientRestrictionManager(ClientRestrictionManager clientRestrictionManager) {
        this.clientRestrictionManager = clientRestrictionManager;
    }


    public boolean isActiveInCurrentFacility(LoggedInInfo loggedInInfo, int demographicId) {
        List<Admission> results = getCurrentAdmissionsByFacility(demographicId, loggedInInfo.getCurrentFacility().getId());
        if (results != null && results.size() > 0) return (true);

        return (false);
    }

    public List getActiveAnonymousAdmissions() {
        return dao.getActiveAnonymousAdmissions();
    }

    public boolean wasInProgram(Integer programId, Integer clientId) {
        if (dao.getAdmission(programId, clientId) != null)
            return true;
        else
            return false;

    }


    public List<Admission> findAdmissionsByProgramAndDate(LoggedInInfo loggedInInfo, Integer programNo, Date day, int startIndex, int numToReturn) {
        List<Admission> results = dao.findAdmissionsByProgramAndDate(programNo, day, startIndex, numToReturn);

        for (Admission result : results) {
            LogAction.addLogSynchronous(loggedInInfo, "AdmissionManager.findAdmissionsByProgramAndDate", "admission id=" + result.getId());
        }
        return results;
    }

    public Integer findAdmissionsByProgramAndDateAsCount(LoggedInInfo loggedInInfo, Integer programNo, Date day) {
        Integer count = dao.findAdmissionsByProgramAndDateAsCount(programNo, day);

        return count;
    }
}