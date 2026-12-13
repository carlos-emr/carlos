/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later */
package io.github.carlos_emr.carlos.lab.service;

import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.documentManager.IncomingDocumentCapacityResponse;
import io.github.carlos_emr.carlos.hospitalReportManager.HRMReportAccess;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToDemographicDao;
import io.github.carlos_emr.carlos.lab.ca.on.LabResultData;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.springframework.stereotype.Service;

/** Applies the same stored-owner checks to REST inbox rows and outstanding counts. */
@Service
public class InboxReportAccess {
    private final SecurityInfoManager security;
    private final PatientLabRoutingDao routes;
    private final HRMDocumentToDemographicDao reports;

    /** Uses live privileges and the routing table belonging to each report type. */
    public InboxReportAccess(SecurityInfoManager security, PatientLabRoutingDao routes, HRMDocumentToDemographicDao reports) {
        this.security = security;
        this.routes = routes;
        this.reports = reports;
    }

    /** Permits a report only if both the displayed patient and every stored patient are readable. */
    public boolean canRead(LoggedInInfo user, Integer report, String type, Integer displayedPatient) {
        if (user == null || report == null || report <= 0 || type == null || type.isBlank()) return false;
        String module = switch (type) {
            case LabResultData.DOCUMENT -> "_edoc";
            case LabResultData.HRM -> "_hrm";
            default -> "_lab";
        };
        // The inbox uses -1 for an unmatched report. Its stored routes still apply.
        if (displayedPatient != null && displayedPatient != -1
                && !readablePatient(user, module, displayedPatient)) return false;
        if (LabResultData.DOCUMENT.equals(type)) {
            try {
                IncomingDocumentCapacityResponse.requireStoredDocumentListReadAccess(security, user, report);
                return true;
            } catch (SecurityException denied) {
                return false;
            }
        }
        if (!security.hasPrivilegeReadOnly(user, module, "r", null)) return false;
        if (LabResultData.HRM.equals(type)) {
            return HRMReportAccess.mayReadReport(security, reports, user, report);
        }
        for (var owner : routes.findByLabNoAndLabType(report, type)) {
            Integer patient = owner.getDemographicNo();
            if (patient != null && patient > 0 && !readablePatient(user, module, patient)) return false;
        }
        return true;
    }

    private boolean readablePatient(LoggedInInfo user, String module, Integer patient) {
        return patient > 0 && security.hasPrivilegeReadOnly(user, module, "r", patient.toString())
                && security.isAllowedAccessToPatientRecord(user, patient);
    }
}
