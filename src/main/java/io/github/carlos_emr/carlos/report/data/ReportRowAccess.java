/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.report.data;

import io.github.carlos_emr.carlos.demographic.PatientReadAccess;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import java.util.Optional;
import java.util.Set;

/** Resolve restrictions before opening a streaming database cursor or committing a response. */
public record ReportRowAccess(Optional<Set<String>> providers, Optional<Set<String>> sites,
                              Set<Integer> denied) {
    public static ReportRowAccess resolve(SecurityInfoManager security, LoggedInInfo login) {
        var resolver = ReportCohortAccessResolver.withSecurityManager(security);
        return new ReportRowAccess(resolver.resolveAllowedProviderNos(login), resolver.resolveAllowedSiteNames(login),
                PatientReadAccess.deniedPatients(security, login, "_demographic", SecurityInfoManager.READ));
    }

    /** Arbitrary SQL projections have no trustworthy row identity and may include aggregates. */
    public void requireUnrestricted() {
        if (providers.isPresent() || sites.isPresent() || !denied.isEmpty()) {
            throw new SecurityException("This report cannot enforce the account's patient or site restrictions");
        }
    }

    /** The export joins the demographic, so its MRP is available without querying inside the cursor. */
    public boolean allowsAppointment(Integer patient, String provider, String location, String responsibleProvider) {
        return (patient == null || !denied.contains(patient))
                && providers.map(ids -> provider != null && ids.contains(provider)).orElse(true)
                && sites.map(names -> location == null || location.isBlank()
                        ? responsibleProvider == null || responsibleProvider.isBlank()
                                || providers.map(ids -> ids.contains(responsibleProvider.trim())).orElse(false)
                        : names.contains(location)).orElse(true);
    }

    public static void audit(LoggedInInfo login, String report) {
        LogAction.addLog(login, LogConst.READ, LogConst.CON_DEMOGRAPHIC_REPORT, null, null, report);
    }
}
