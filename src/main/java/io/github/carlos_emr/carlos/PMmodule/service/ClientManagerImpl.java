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
import io.github.carlos_emr.carlos.PMmodule.exception.AlreadyAdmittedException;
import io.github.carlos_emr.carlos.PMmodule.exception.AlreadyQueuedException;
import io.github.carlos_emr.carlos.PMmodule.exception.ServiceRestrictionException;
import io.github.carlos_emr.carlos.PMmodule.model.ClientReferral;
import io.github.carlos_emr.carlos.PMmodule.model.ProgramClientRestriction;
import io.github.carlos_emr.carlos.PMmodule.model.ProgramQueue;
import io.github.carlos_emr.carlos.PMmodule.web.formbean.ClientSearchFormBean;
import io.github.carlos_emr.carlos.phone.MachinePhoneInput;
import io.github.carlos_emr.carlos.phone.PatientPhoneCompanions;
import io.github.carlos_emr.carlos.phone.PhoneFields;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicExtDao;
import io.github.carlos_emr.carlos.commn.dao.JointAdmissionDao;
import io.github.carlos_emr.carlos.commn.model.Admission;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.DemographicExt;
import io.github.carlos_emr.carlos.commn.model.JointAdmission;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

@Transactional
public class ClientManagerImpl implements ClientManager {

    private DemographicDao dao;
    private DemographicExtDao demographicExtDao;
    private ClientReferralDAO referralDAO;
    private JointAdmissionDao jointAdmissionDao;
    private ProgramQueueManager queueManager;
    private AdmissionManager admissionManager;
    private ClientRestrictionManager clientRestrictionManager;

    private boolean outsideOfDomainEnabled;

    public boolean isOutsideOfDomainEnabled() {
        return outsideOfDomainEnabled;
    }

    public Demographic getClientByDemographicNo(String demographicNo) {
        if (demographicNo == null || demographicNo.length() == 0) {
            return null;
        }
        return dao.getClientByDemographicNo(Integer.valueOf(demographicNo));
    }

    public List<Demographic> getClients() {
        return dao.getClients();
    }

    public List<Demographic> search(ClientSearchFormBean criteria, boolean returnOptinsOnly, boolean excludeMerged) {
        return dao.search(criteria, returnOptinsOnly, excludeMerged);
    }

    public List<Demographic> search(ClientSearchFormBean criteria) {
        return dao.search(criteria);
    }

    @Override
    public io.github.carlos_emr.carlos.commn.dao.QueryPage<Demographic> searchClientPage(ClientSearchFormBean criteria,
            int page, int sort, boolean descending) {
        return dao.searchClientPage(criteria, page, sort, descending);
    }

    public List<ClientReferral> getReferrals() {
        return referralDAO.getReferrals();
    }

    public List<ClientReferral> getReferrals(String clientId) {
        return referralDAO.getReferrals(Long.valueOf(clientId));
    }

    public List<ClientReferral> getReferralsByFacility(Integer clientId, Integer facilityId) {
        return referralDAO.getReferralsByFacility(clientId.longValue(), facilityId);
    }

    public List<ClientReferral> getActiveReferrals(String clientId, String sourceFacilityId) {
        List<ClientReferral> results = referralDAO.getActiveReferrals(Long.valueOf(clientId), Integer.parseInt(sourceFacilityId));

        return results;
    }

    public ClientReferral getClientReferral(String id) {
        return referralDAO.getClientReferral(Long.valueOf(id));
    }

    /*
     * This should always be a new one. add the queue to the program.
     */
    public void saveClientReferral(ClientReferral referral) {

        referralDAO.saveClientReferral(referral);
        addClientReferralToProgramQueue(referral);
    }


    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    public void addClientReferralToProgramQueue(ClientReferral referral) {
        if (referral.getStatus().equalsIgnoreCase(ClientReferral.STATUS_ACTIVE)) {
            ProgramQueue queue = new ProgramQueue();
            queue.setClientId(referral.getClientId());
            queue.setNotes(referral.getNotes());
            queue.setProgramId(referral.getProgramId());
            queue.setProviderNo(Long.parseLong(referral.getProviderNo()));
            queue.setReferralDate(referral.getReferralDate());
            queue.setStatus(ProgramQueue.STATUS_ACTIVE);
            queue.setReferralId(referral.getId());
            queue.setTemporaryAdmission(referral.isTemporaryAdmission());
            queue.setPresentProblems(referral.getPresentProblems());
            queue.setVacancyName(referral.getSelectVacancy());

            queueManager.saveProgramQueue(queue);
        }
    }

    public List<ClientReferral> searchReferrals(ClientReferral referral) {
        return referralDAO.search(referral);
    }

    public void saveJointAdmission(JointAdmission admission) {
        if (admission == null) {
            throw new IllegalArgumentException();
        }

        jointAdmissionDao.persist(admission);
    }

    public List<JointAdmission> getDependents(Integer clientId) {
        return jointAdmissionDao.getSpouseAndDependents(clientId);
    }

    public List<Integer> getDependentsList(Integer clientId) {
        List<Integer> list = new ArrayList<Integer>();
        List<JointAdmission> jadms = jointAdmissionDao.getSpouseAndDependents(clientId);
        for (JointAdmission jadm : jadms) {
            list.add(jadm.getClientId());
        }
        return list;
    }

    public JointAdmission getJointAdmission(Integer clientId) {
        return jointAdmissionDao.getJointAdmission(clientId);
    }

    public boolean isClientDependentOfFamily(Integer clientId) {

        JointAdmission clientsJadm = null;
        if (clientId != null) {
            clientsJadm = getJointAdmission(Integer.valueOf(clientId.toString()));
        }
        if (clientsJadm != null && clientsJadm.getHeadClientId() != null) {
            return true;
        }
        return false;
    }


    public boolean isClientFamilyHead(Integer clientId) {

        List<JointAdmission> dependentList = getDependents(Integer.valueOf(clientId.toString()));
        if (dependentList != null && dependentList.size() > 0) {
            return true;
        }
        return false;
    }

    public void removeJointAdmission(Integer clientId, String providerNo) {
        jointAdmissionDao.removeJointAdmission(clientId, providerNo);
    }

    public void removeJointAdmission(JointAdmission admission) {
        jointAdmissionDao.removeJointAdmission(admission);
    }

    public void processReferral(ClientReferral referral) throws AlreadyAdmittedException, AlreadyQueuedException, ServiceRestrictionException {
        processReferral(referral, false);
    }

    public void processReferral(ClientReferral referral, boolean override) throws AlreadyAdmittedException, AlreadyQueuedException, ServiceRestrictionException {
        if (!override) {
            // check if there's a service restriction in place on this individual for this program
            ProgramClientRestriction restrInPlace = clientRestrictionManager.checkClientRestriction(referral.getProgramId().intValue(), referral.getClientId().intValue(), new Date());
            if (restrInPlace != null) {
                throw new ServiceRestrictionException("service restriction in place", restrInPlace);
            }
        }

        Admission currentAdmission = admissionManager.getCurrentAdmission(String.valueOf(referral.getProgramId()), referral.getClientId().intValue());
        if (currentAdmission != null) {
            referral.setStatus(ClientReferral.STATUS_REJECTED);
            referral.setCompletionNotes("Client currently admitted");
            referral.setCompletionDate(new Date());

            //saveClientReferral(referral); //???what's the point to save it if it's already admitted
            throw new AlreadyAdmittedException();
        }

        ProgramQueue queue = queueManager.getActiveProgramQueue(String.valueOf(referral.getProgramId()), String.valueOf(referral.getClientId()));
        if (queue != null) {
            referral.setStatus(ClientReferral.STATUS_REJECTED);
            referral.setCompletionNotes("Client already in queue");
            referral.setCompletionDate(new Date());

            //saveClientReferral(referral); //???what's the point to save it if's already in queue
            throw new AlreadyQueuedException();
        }

        saveClientReferral(referral);
        List<JointAdmission> dependents = getDependents(Long.valueOf(referral.getClientId()).intValue());
        for (JointAdmission jadm : dependents) {
            referral.setClientId(Long.valueOf(jadm.getClientId()));
            saveClientReferral(referral);
        }

    }

    public void saveClient(Demographic client) {
        dao.saveClient(client);
    }

    public DemographicExt getDemographicExt(String id) {
        return demographicExtDao.getDemographicExt(Integer.valueOf(id));
    }

    public List<DemographicExt> getDemographicExtByDemographicNo(int demographicNo) {
        return demographicExtDao.getDemographicExtByDemographicNo(demographicNo);
    }

    public DemographicExt getDemographicExt(int demographicNo, String key) {
        return demographicExtDao.getDemographicExt(demographicNo, key);
    }

    public void updateDemographicExt(DemographicExt de) {
        if (!PhoneFields.isContactKey("demographicExt", de.getKey())) {
            demographicExtDao.updateDemographicExt(de);
            return;
        }
        String sent = de.storedValue();
        String key = de.getKey();
        Integer patient = de.getDemographicNo();
        String provider = de.getProviderNo();
        boolean hidden = de.isHidden();
        if (de.getId() != null) {
            var current = demographicExtDao.find(de.getId());
            if (current == null) throw new IllegalArgumentException("Missing demographic extension");
            // A caller may already have mutated this very managed instance.
            demographicExtDao.refresh(current);
            if (!patient.equals(current.getDemographicNo())) throw new IllegalArgumentException("Different patient");
            de = current;
        }
        if (dao.findForUpdate(patient) == null) throw new IllegalArgumentException("Missing patient");
        var input = MachinePhoneInput.read("demographicExt", key, key.equals(de.getKey()) && de.getId() != null
                ? de.storedValue() : null, sent);
        de.setProviderNo(provider);
        de.setHidden(hidden);
        de.setKey(key);
        if (input.changed()) de.setValue(input.normalized());
        demographicExtDao.saveEntity(de);
        PatientPhoneCompanions.record(demographicExtDao, patient, provider, de, List.of(input));
    }

    public void saveDemographicExt(int demographicNo, String key, String value) {
        if (key == null || key.isEmpty() || value == null) {
            demographicExtDao.saveDemographicExt(demographicNo, key, value);
            return;
        }
        if (dao.findForUpdate(demographicNo) == null) throw new IllegalArgumentException("Missing patient");
        var row = demographicExtDao.getDemographicExt(demographicNo, key);
        String actual = row == null ? key : row.getKey();
        if (!PhoneFields.isContactKey("demographicExt", actual)) {
            demographicExtDao.saveDemographicExt(demographicNo, key, value);
            return;
        }
        var input = MachinePhoneInput.read("demographicExt", actual, row == null ? null : row.storedValue(), value);
        if (!input.changed()) return;
        if (row == null) row = new DemographicExt(null, demographicNo, actual, input.normalized());
        else row.setValue(input.normalized());
        demographicExtDao.saveEntity(row);
        PatientPhoneCompanions.record(demographicExtDao, demographicNo, row.getProviderNo(), row, List.of(input));
    }

    public void removeDemographicExt(String id) {
        demographicExtDao.removeDemographicExt(Integer.valueOf(id));
    }

    public void removeDemographicExt(int demographicNo, String key) {
        demographicExtDao.removeDemographicExt(demographicNo, key);
    }

    // By type, as the setters below: the bean is autowired by name, and the DAO's bean is named
    // jointAdmissionDaoImpl, so without this every PMM client view failed with a
    // NullPointerException at its dependents list.
    @Autowired
    public void setJointAdmissionDao(JointAdmissionDao jointAdmissionDao) {
        this.jointAdmissionDao = jointAdmissionDao;
    }

    @Autowired
    public void setDemographicDao(DemographicDao dao) {
        this.dao = dao;
    }

    @Autowired
    public void setDemographicExtDao(DemographicExtDao dao) {
        this.demographicExtDao = dao;
    }

    @Autowired
    public void setClientReferralDAO(ClientReferralDAO dao) {
        this.referralDAO = dao;
    }

    @Autowired
    public void setProgramQueueManager(ProgramQueueManager mgr) {
        this.queueManager = mgr;
    }

    @Autowired
    public void setAdmissionManager(AdmissionManager mgr) {
        this.admissionManager = mgr;
    }

    @Autowired
    public void setClientRestrictionManager(ClientRestrictionManager clientRestrictionManager) {
        this.clientRestrictionManager = clientRestrictionManager;
    }

    @Autowired
    public void setOutsideOfDomainEnabled(boolean outsideOfDomainEnabled) {
        this.outsideOfDomainEnabled = outsideOfDomainEnabled;
    }


    public boolean checkHealthCardExists(String hin, String hcType) {
        List<Demographic> results = this.dao.searchByHealthCard(hin, hcType);
        return (results.size() > 0) ? true : false;
    }
}
