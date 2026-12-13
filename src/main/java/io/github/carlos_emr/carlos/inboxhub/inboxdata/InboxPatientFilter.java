/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later */
package io.github.carlos_emr.carlos.inboxhub.inboxdata;

import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.documentManager.IncomingDocumentCapacityResponse;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import java.util.HashMap;
import java.util.Map;

/** Request-local visibility decisions shared by Inbox Hub rows and patient counts. */
public final class InboxPatientFilter {
    private final SecurityInfoManager security;
    private final LoggedInInfo actor;
    private final Map<Integer, Boolean> labPatients = new HashMap<>();
    private final Map<Integer, Boolean> documents = new HashMap<>();

    /** Binds this snapshot to the provider making the request. */
    public InboxPatientFilter(SecurityInfoManager security, LoggedInInfo actor) {
        this.security = security;
        this.actor = actor;
    }

    /** Checks all patient links and active queues before including a document or its count. */
    public boolean document(int id) {
        if (actor == null || id <= 0) return false;
        return documents.computeIfAbsent(id, number -> {
            try {
                IncomingDocumentCapacityResponse.requireStoredDocumentListReadAccess(security, actor, number);
                return true;
            } catch (SecurityException denied) {
                return false;
            }
        });
    }

    /** A routed, unmatched lab can be listed, but every known patient must be readable. */
    public boolean lab(int id, String type, Integer displayed) {
        if (actor == null || id <= 0 || type == null || type.isBlank()
                || !security.hasPrivilegeReadOnly(actor, "_lab", "r", null)) return false;
        boolean matched = displayed != null && displayed != -1 && !PatientLabRoutingDao.UNMATCHED.equals(displayed);
        if (matched && !readable(displayed)) return false;
        boolean found = !matched;
        for (var link : SpringUtils.getBean(PatientLabRoutingDao.class).findByLabNoAndLabType(id, type)) {
            Integer patient = link.getDemographicNo();
            // Unlinking retains a routing row with a zero patient. Other linked patients
            // still need to be checked, even when this row is shown as unmatched.
            if (PatientLabRoutingDao.UNMATCHED.equals(patient)) continue;
            if (patient == null || !readable(patient)) return false;
            if (patient.equals(displayed)) found = true;
        }
        return found;
    }

    private boolean readable(int patient) {
        return patient > 0 && labPatients.computeIfAbsent(patient, number ->
                security.hasPrivilegeReadOnly(actor, "_lab", "r", number.toString())
                        && security.isAllowedAccessToPatientRecord(actor, number));
    }
}
