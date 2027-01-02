/**
 * Copyright (c) 2024. Magenta Health. All Rights Reserved.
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
 * Modifications made by Magenta Health in 2024.
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */

package io.github.carlos_emr.carlos.commn.dao;

import java.util.List;

import io.github.carlos_emr.carlos.commn.model.DemographicPharmacy;

public interface DemographicPharmacyDao extends AbstractDao<DemographicPharmacy>, CdsExportPatientTableReadDao {

    /**
     * Adds the pharmacy to those of the patient, or moves it to that place. The caller has a transaction with
     * {@link org.springframework.transaction.annotation.Isolation#READ_COMMITTED} that holds the lock of the patient
     * ({@link DemographicDao#lockForMerge}): with REPEATABLE READ the list could be read as it was before the lock, and
     * the change that another user has just made would be lost.
     */
    public DemographicPharmacy addPharmacyToDemographic(Integer pharmacyId, Integer demographicNo,
                                                        Integer preferredOrder);

    /**
     * Takes the pharmacy off the list of the patient, also when it is there more than once, and numbers the others from
     * 1. The caller has the same transaction and lock as for {@link #addPharmacyToDemographic}.
     */
    public void unlinkPharmacy(Integer pharmacyId, Integer demographicNo);

    public List<DemographicPharmacy> findByDemographicId(Integer demographicNo);

    public List<DemographicPharmacy> findAllByDemographicId(Integer demographicNo);

    /** @return the numbers of the patients who use the pharmacy now, each once and in ascending order */
    public List<Integer> findDemographicNosByPharmacyId(Integer pharmacyId);

    public Long getTotalDemographicsPreferedToPharmacyByPharmacyId(Integer pharmacyId);
}
