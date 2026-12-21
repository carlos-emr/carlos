/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-3.0-or-later */
package io.github.carlos_emr.carlos.lab.service;

import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.documentManager.IncomingDocumentCapacityResponse;
import io.github.carlos_emr.carlos.hospitalReportManager.HRMReportAccess;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToDemographicDao;
import io.github.carlos_emr.carlos.lab.ca.on.LabResultData;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.commn.model.PatientLabRouting;
import io.github.carlos_emr.carlos.commn.model.ProviderLabRoutingModel;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;

/** Applies the same stored-owner checks to REST inbox rows and outstanding counts. */
@Service
public class InboxReportAccessService {
    private final SecurityInfoManager security;
    private final PatientLabRoutingDao routes;
    private final HRMDocumentToDemographicDao reports;

    /** Uses live privileges and the routing table belonging to each report type. */
    public InboxReportAccessService(SecurityInfoManager security, PatientLabRoutingDao routes, HRMDocumentToDemographicDao reports) {
        this.security = security;
        this.routes = routes;
        this.reports = reports;
    }

    /** Check provider inbox access before fetching any results or routes. */
    public void requireInbox(LoggedInInfo user) {
        if (user == null || user.getLoggedInProviderNo() == null || user.getLoggedInProviderNo().isBlank()
                || !(security.hasPrivilegeReadOnly(user, "_lab", "r", null)
                || security.hasPrivilegeReadOnly(user, "_edoc", "r", null))) {
            throw new SecurityException("Inbox read access required");
        }
    }

    /** Applies the displayed and stored chart checks to a provider-routed inbox result. */
    public boolean canRead(LoggedInInfo user, Integer report, String type, Integer displayedPatient) {
        return canRead(user, report, type, displayedPatient, null);
    }

    private record Key(Integer report, String type) { }

    /** Resolve lab owners in bounded batches. Numeric identifiers can overlap across report types. */
    public int countVisible(LoggedInInfo user, List<ProviderLabRoutingModel> pending) {
        int count = 0;
        for (int start = 0; start < pending.size(); start += 500) {
            var batch = pending.subList(start, Math.min(start + 500, pending.size()));
            var numbers = batch.stream().filter(row -> !LabResultData.DOCUMENT.equals(row.getLabType())
                            && !LabResultData.HRM.equals(row.getLabType()))
                    .map(ProviderLabRoutingModel::getLabNo).filter(id -> id != null && id > 0).distinct().toList();
            Map<Key, List<PatientLabRouting>> byReport = numbers.isEmpty() ? Map.of()
                    : routes.findRoutesByLabNos(numbers).stream().collect(Collectors.groupingBy(
                            row -> new Key(row.getLabNo(), row.getLabType())));
            for (var item : batch) {
                var key = new Key(item.getLabNo(), item.getLabType());
                if (canRead(user, key.report(), key.type(), null, byReport.getOrDefault(key, List.of()))) count++;
            }
        }
        return count;
    }

    private boolean canRead(LoggedInInfo user, Integer report, String type, Integer displayedPatient,
                            List<PatientLabRouting> knownOwners) {
        if (user == null || report == null || report <= 0 || type == null || type.isBlank()) return false;
        // The provider inbox lists routed hospital reports under chart visibility, independently
        // of the _hrm viewer. Never let an unmatched sentinel bypass a stored chart restriction.
        if (LabResultData.HRM.equals(type)) {
            return (displayedPatient == null || displayedPatient == -1
                    || HRMReportAccess.inboxPatientFilter(security, user).test(displayedPatient))
                    && HRMReportAccess.listFilter(security, user, false).test(reports.findByHrmDocumentId(report));
        }
        String module = LabResultData.DOCUMENT.equals(type) ? "_edoc" : "_lab";
        boolean unmatchedLab = !LabResultData.DOCUMENT.equals(type)
                && PatientLabRoutingDao.UNMATCHED.equals(displayedPatient);
        boolean matched = displayedPatient != null && displayedPatient != -1 && !unmatchedLab;
        if (matched && !readablePatient(user, module, displayedPatient)) return false;
        if (LabResultData.DOCUMENT.equals(type)) {
            try {
                IncomingDocumentCapacityResponse.requireStoredDocumentListReadAccess(security, user, report);
                return true;
            } catch (SecurityException denied) {
                return false;
            }
        }
        if (!security.hasPrivilegeReadOnly(user, module, "r", null)) return false;
        var owners = knownOwners == null ? routes.findByLabNoAndLabType(report, type) : knownOwners;
        // Unmatched labs are a provider work queue. A claimed chart must be a stored owner.
        boolean found = !matched;
        for (var owner : owners) {
            Integer patient = owner.getDemographicNo();
            if (PatientLabRoutingDao.UNMATCHED.equals(patient)) continue;
            if (patient == null || patient < 0) return false;
            if (!readablePatient(user, module, patient)) return false;
            if (patient.equals(displayedPatient)) found = true;
        }
        return found;
    }

    private boolean readablePatient(LoggedInInfo user, String module, Integer patient) {
        return patient > 0 && security.hasPrivilegeReadOnly(user, module, "r", patient.toString())
                && security.isAllowedAccessToPatientRecord(user, patient);
    }
}
