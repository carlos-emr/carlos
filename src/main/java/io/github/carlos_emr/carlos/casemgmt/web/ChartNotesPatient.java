/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.casemgmt.web;

import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.DemographicExt;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/** The requested chart's patient and consent. Either read can return no row. */
public record ChartNotesPatient(int patientNo, Demographic demographic, DemographicExt informedConsent) {
    public static ChartNotesPatient load(DemographicManager manager, LoggedInInfo login, int patientNo) {
        return new ChartNotesPatient(patientNo, manager.getDemographic(login, patientNo),
                manager.getDemographicExt(login, patientNo, "informedConsent"));
    }
}
