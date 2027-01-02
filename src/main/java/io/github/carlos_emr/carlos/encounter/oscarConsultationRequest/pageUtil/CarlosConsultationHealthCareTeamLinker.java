/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 *
 * Extracted from CarlosConsultationFormRequestViewModelAssembler.java so the
 * health care team contact write executes in a dedicated transactional service.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil;

import java.sql.Timestamp;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.commn.dao.DemographicContactDao;
import io.github.carlos_emr.carlos.commn.model.DemographicContact;
import io.github.carlos_emr.carlos.utility.ClinicFacilityFallback;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Persists a professional health care team link when opening a consultation request whose
 * stored specialist ID references a directory specialist not yet linked to the patient's team.
 *
 * @since 2027-01-02
 */
@Service
public class CarlosConsultationHealthCareTeamLinker {

    private final DemographicContactDao demographicContactDao;

    /**
     * Creates a linker backed by the supplied contact DAO.
     *
     * @param demographicContactDao DemographicContactDao used to persist the created link
     */
    public CarlosConsultationHealthCareTeamLinker(DemographicContactDao demographicContactDao) {
        this.demographicContactDao = demographicContactDao;
    }

    /**
     * Creates and persists a professional {@link DemographicContact} entry linking a directory
     * specialist to the patient's health care team within a single transaction.
     *
     * @param user LoggedInInfo authenticated user creating the link
     * @param demographicNo int patient demographic number
     * @param contactId int positive directory specialist ID
     * @param role String resolved specialty role ID (defaults to {@code "0"} when null)
     * @return DemographicContact the persisted contact link entity
     */
    @Transactional
    public DemographicContact createLinkedContact(LoggedInInfo user, int demographicNo, int contactId, String role) {
        DemographicContact dc = buildDemographicContact(user, demographicNo, contactId, role);
        demographicContactDao.persist(dc);
        return dc;
    }

    private static DemographicContact buildDemographicContact(LoggedInInfo user, int demographicNo,
                                                              int contactId, String role) {
        DemographicContact dc = new DemographicContact();
        dc.setFacilityId(ClinicFacilityFallback.getDefaultFacilityId());
        dc.setCreator(user.getLoggedInProviderNo());
        Timestamp now = new Timestamp(System.currentTimeMillis());
        dc.setCreated(now);
        dc.setUpdateDate(now);
        dc.setDeleted(Boolean.FALSE);
        dc.setDemographicNo(demographicNo);
        dc.setContactId(String.valueOf(contactId));
        dc.setRole(role == null ? "0" : role);
        dc.setType(3);
        dc.setCategory("professional");
        return dc;
    }
}
