/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.managers;

import java.util.List;

import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicPharmacyDao;
import io.github.carlos_emr.carlos.commn.dao.PharmacyInfoDao;
import io.github.carlos_emr.carlos.commn.model.DemographicPharmacy;
import io.github.carlos_emr.carlos.commn.model.PharmacyInfo;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.log.LogAction;

/**
 * Will provide access to pharmacy data.
 * <p>
 * Future Use: Add privacy, sec, and consent profiles
 * <p>
 * None of these methods checks privileges. {@code addPharmacy},
 * {@code removePharmacy}, {@code getDemographicPharmacy} and
 * {@code savePharmacyInfo} have had no production caller since the unused
 * {@code ContactController} pharmacy routes were removed (issue #3509); they stay
 * for the planned move of {@code PharmacyService} off its DAOs. A new caller
 * must authorize the request for the owning patient first. The former
 * {@code setDoNotContact} was removed rather than kept, because it wrote a
 * "do not contact" flag into a consent field with no caller to show which
 * polarity was intended.
 */
@Service
public class PharmacyManager {

    //private Logger logger=MiscUtils.getLogger();

    @Autowired
    private DemographicPharmacyDao demographicPharmacyDao;
    @Autowired
    private PharmacyInfoDao pharmacyInfoDao;
    @Autowired
    private DemographicDao demographicDao;

    public List<DemographicPharmacy> getPharmacies(LoggedInInfo loggedInInfo, Integer demographicId) {
        List<DemographicPharmacy> result = demographicPharmacyDao.findAllByDemographicId(demographicId);

        if (result != null) {
            LogAction.addLogSynchronous(loggedInInfo, "PharmacyManager.getPharmacies", "demographicNo=" + demographicId);
            result = addDetails(loggedInInfo, result);
        }

        return result;
    }

    public DemographicPharmacy getDemographicPharmacy(LoggedInInfo loggedInInfo, Integer demographicPharmacyId) {
        DemographicPharmacy demographicPharmacy = demographicPharmacyDao.find(demographicPharmacyId);

        if (demographicPharmacy != null) {
            LogAction.addLogSynchronous(loggedInInfo, "PharmacyManager.getPharmacy", "demographicPharmacyId=" + demographicPharmacyId);
            demographicPharmacy = addDetails(loggedInInfo, demographicPharmacy);
        }
        return demographicPharmacy;
    }

    /** Locks the patient before the list is read, as {@code RxPharmacyService} does. */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public DemographicPharmacy addPharmacy(LoggedInInfo loggedInInfo, Integer demographicId, Integer pharmacyId, Integer preferredOrder) {
        if (!demographicDao.lockForMerge(demographicId)) {
            throw new IllegalArgumentException("Unable to locate the patient");
        }
        DemographicPharmacy result = demographicPharmacyDao.addPharmacyToDemographic(pharmacyId, demographicId, preferredOrder);

        if (result != null) {
            //--- log action ---
            LogAction.addLogSynchronous(loggedInInfo, "PharmacyManager.addPharmacy", "demographicNo=" + demographicId + ",pharmacyId=" + pharmacyId);
        }

        return result;
    }

    /** Locks the patient before the list is read, as {@code RxPharmacyService} does. */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void removePharmacy(LoggedInInfo loggedInInfo, Integer demographicId, Integer pharmacyId) {
        demographicDao.lockForMerge(demographicId);
        DemographicPharmacy pharmacy = demographicPharmacyDao.find(pharmacyId);
        if (pharmacy == null) {
            throw new IllegalArgumentException("Unable to locate pharmacy association with id " + pharmacyId);
        }

        if (pharmacy.getDemographicNo() != demographicId) {
            throw new IllegalArgumentException("Pharmacy association with id " + pharmacyId + " doesn't belong to demographic record with ID " + demographicId);
        }

        pharmacy.setStatus("0");
        demographicPharmacyDao.saveEntity(pharmacy);

        //--- log action ---
        LogAction.addLogSynchronous(loggedInInfo, "PharmacyManager.removePharmacy", "demographicNo=" + demographicId + ",pharmacyId=" + pharmacyId);
    }

    public PharmacyInfo getPharmacy(LoggedInInfo loggedInInfo, Integer pharmacyId) {
        return pharmacyInfoDao.find(pharmacyId);
    }

    public Integer savePharmacyInfo(LoggedInInfo loggedInInfo, PharmacyInfo pharmacyInfo) {

        // not sure what the server is set to pass.
        if (pharmacyInfo.getId() != null && pharmacyInfo.getId() == 0) {
            pharmacyInfo.setId(null);
        }

        if (pharmacyInfo.getId() == null) {
            pharmacyInfoDao.persist(pharmacyInfo);
            LogAction.addLogSynchronous(loggedInInfo, "PharmacyManager.createPharmacy", "Added New Pharmacy Contact to PharmacyInfo");

        } else {
            pharmacyInfoDao.merge(pharmacyInfo);
            LogAction.addLogSynchronous(loggedInInfo, "PharmacyManager.createPharmacy", "Saved Edited Pharmacy Contact");
        }

        return pharmacyInfo.getId();
    }

    private final List<DemographicPharmacy> addDetails(LoggedInInfo loggedInInfo, List<DemographicPharmacy> demographicPharmacyList) {
        for (DemographicPharmacy demographicPharmacy : demographicPharmacyList) {
            demographicPharmacy = addDetails(loggedInInfo, demographicPharmacy);
        }
        return demographicPharmacyList;
    }

    private final DemographicPharmacy addDetails(LoggedInInfo loggedInInfo, DemographicPharmacy demographicPharmacy) {
        // would rather have this done in the JPA as a join, but...
        LogAction.addLogSynchronous(loggedInInfo, "PharmacyManager.addDetails", "pharmacyId=" + demographicPharmacy.getPharmacyId());
        PharmacyInfo pharmacyInfo = pharmacyInfoDao.getPharmacy(demographicPharmacy.getPharmacyId());
        demographicPharmacy.setDetails(pharmacyInfo);
        return demographicPharmacy;
    }

}
