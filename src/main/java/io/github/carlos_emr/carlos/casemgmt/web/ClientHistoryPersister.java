/**
 * Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: GPL-3.0-or-later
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
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.casemgmt.web;

import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementCPP;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Saves the texts of a patient's history: a patient has one row of them. */
@Service
public class ClientHistoryPersister {
    private final CaseManagementManager caseManagement;

    public ClientHistoryPersister(CaseManagementManager caseManagement) {
        this.caseManagement = caseManagement;
    }

    /** Writes over the patient's row, or adds it. The patient and the row come from here and never from the form. */
    @Transactional
    public void save(String patient, String providerNo, ClientHistoryForm form) {
        CaseManagementCPP stored = caseManagement.getCPP(patient);
        CaseManagementCPP history = new CaseManagementCPP();
        history.setId(stored == null ? null : stored.getId());
        history.setDemographic_no(patient);
        history.setPrimaryPhysician(StringUtils.defaultString(form.primaryPhysician()));
        history.setPrimaryCounsellor(StringUtils.defaultString(form.primaryCounsellor()));
        history.setOtherFileNumber(form.otherFileNumber());
        history.setSocialHistory(form.socialHistory());
        history.setFamilyHistory(form.familyHistory());
        history.setMedicalHistory(form.medicalHistory());
        history.setPastMedications(form.pastMedications());
        history.setOtherSupportSystems(form.otherSupportSystems());
        history.setReminders(form.reminders());
        history.setOngoingConcerns(form.ongoingConcerns());
        caseManagement.saveCPP(history, providerNo);
    }
}
