/*
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.log;

import java.util.Map;

/**
 * Readable names for the audited actions whose log rows are stored under the name of a Java method.
 *
 * <p>Most audited actions store what they were about in {@code log.content} or {@code log.contentId}. Most actions
 * listed here store only the patient, so a page that shows the patient's audit trail has to say what they mean.</p>
 */
public final class AuditActionLabels {

    private static final Map<String, String> MESSAGE_KEYS = Map.of(
            "DemographicManager.mergeDemographics", "admin.logReport.action.patientsMerged",
            "DemographicManager.unmergeDemographics", "admin.logReport.action.patientsUnmerged",
            "DemographicManager.getMergedDemographics", "admin.logReport.action.mergedChartsRead",
            "DemographicManager.findSDMByDemographicNo", "admin.logReport.action.decisionMakersRead",
            "PatientConsentManager.getAllConsentsByDemographic", "admin.logReport.action.consentsRead",
            "PatientConsentManager.changeConsent", "admin.logReport.action.consentChanged");

    private AuditActionLabels() {
    }

    /**
     * @param action String the audited action, as stored in {@code log.action}
     * @return String the {@code oscarResources} key of its readable name, or {@code null} when the action is shown
     *     as stored
     */
    public static String messageKey(String action) {
        return action == null ? null : MESSAGE_KEYS.get(action);
    }
}
