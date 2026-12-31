/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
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
