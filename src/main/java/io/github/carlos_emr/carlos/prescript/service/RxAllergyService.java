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
package io.github.carlos_emr.carlos.prescript.service;

import java.util.Date;
import java.util.function.IntBinaryOperator;

import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.carlosrx.CarlosRxAllergyWrite;
import io.github.carlos_emr.carlos.commn.dao.AllergyDao;
import io.github.carlos_emr.carlos.commn.dao.PartialDateDao;
import io.github.carlos_emr.carlos.commn.model.Allergy;
import io.github.carlos_emr.carlos.commn.model.PartialDate;
import io.github.carlos_emr.carlos.prescript.data.RxPatientData;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;

/**
 * Changes the allergies on a patient's chart. A change of an allergy that this patient does not have, or one that the
 * current list contradicts, such as "No Known Drug Allergies" beside a drug allergy, is not made: the method then
 * returns {@code false} and has written nothing.
 */
@Service
public class RxAllergyService {

    private static final Logger logger = MiscUtils.getLogger();

    private final AllergyDao allergyDao;
    private final PartialDateDao partialDateDao;

    public RxAllergyService(@Qualifier("allergyDao") AllergyDao allergyDao, PartialDateDao partialDateDao) {
        this.allergyDao = allergyDao;
        this.partialDateDao = partialDateDao;
    }

    /** The allergy with this number, or {@code null} if this patient has none with it. */
    public Allergy getAllergy(int demographicNo, int allergyId) {
        Allergy allergy = findOwnAllergy(demographicNo, allergyId);
        if (allergy != null) {
            PartialDate startDate = partialDateDao.getPartialDate(PartialDate.ALLERGIES, allergyId,
                    PartialDate.ALLERGIES_STARTDATE);
            if (startDate != null) {
                allergy.setStartDateFormat(startDate.getFormat());
            }
        }
        return allergy;
    }

    public boolean addAllergy(LoggedInInfo user, RxPatientData.Patient patient, Allergy allergy) {
        return CarlosRxAllergyWrite.apply(user, patient, allergy, null, () -> {
            allergy.setProviderNo(user.getLoggedInProviderNo());
            store(patient, allergy);
            return true;
        });
    }

    /**
     * Archives an allergy and records its new version, or does neither. The original has to be active still:
     * a form that was opened before somebody else changed the same allergy must not add a second active version.
     */
    public boolean amendAllergy(LoggedInInfo user, RxPatientData.Patient patient, Allergy amended, int originalId) {
        return CarlosRxAllergyWrite.apply(user, patient, amended, originalId, () -> {
            // The conditional update decides between two amendments at the same time, so it comes first.
            if (allergyDao.archiveIfActive(originalId, patient.getDemographicNo()) != 1) {
                return false;
            }
            // Whoever amends an allergy did not enter it. Old records do not say who did.
            amended.setProviderNo(allergyDao.find(originalId).getProviderNo());
            store(patient, amended);
            return true;
        });
    }

    public boolean reactivateAllergy(LoggedInInfo user, RxPatientData.Patient patient, Allergy allergy) {
        return CarlosRxAllergyWrite.apply(user, patient, allergy, null,
                () -> changeStatus(patient.getDemographicNo(), allergy.getId(), allergyDao::activateIfArchived));
    }

    /** Takes an allergy off the active list. It stays on the chart. */
    @Transactional
    public boolean inactivateAllergy(int demographicNo, int allergyId) {
        return changeStatus(demographicNo, allergyId, allergyDao::archiveIfActive);
    }

    /**
     * Changes the status alone, never the row that was read: it may hold what another user has replaced since.
     * An allergy that has the wanted status already is a success.
     */
    private boolean changeStatus(int demographicNo, int allergyId, IntBinaryOperator changeOfStatus) {
        if (findOwnAllergy(demographicNo, allergyId) == null) {
            return false;
        }
        changeOfStatus.applyAsInt(allergyId, demographicNo);
        return true;
    }

    private Allergy findOwnAllergy(int demographicNo, int allergyId) {
        Allergy allergy = allergyDao.find(allergyId);
        if (allergy != null && allergy.getDemographicNo() != demographicNo) {
            logger.warn("Allergy {} belongs to patient {}, not to patient {} of the request",
                    allergyId, allergy.getDemographicNo(), demographicNo);
            return null;
        }
        return allergy;
    }

    private void store(RxPatientData.Patient patient, Allergy allergy) {
        allergy.setDemographicNo(patient.getDemographicNo());
        allergy.setEntryDate(new Date());
        allergyDao.persist(allergy);
        partialDateDao.setPartialDate(PartialDate.ALLERGIES, allergy.getId(), PartialDate.ALLERGIES_STARTDATE,
                allergy.getStartDateFormat());
    }
}
