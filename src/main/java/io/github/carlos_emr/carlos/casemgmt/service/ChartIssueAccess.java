/**
 * Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
 * Modifications made by CARLOS Contributors in 2026: render native medication precision.
 */

package io.github.carlos_emr.carlos.casemgmt.service;

import java.util.Map;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.util.OscarRoleObjectPrivilege;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/** Patient-specific read checks shared by chart readers and print services. */
public final class ChartIssueAccess {
    private ChartIssueAccess() { }

    private static final Map<String, String> CPP_SECTION_PRIVILEGES = Map.of(
            "omeds", "_newCasemgmt.otherMeds",
            "riskfactors", "_newCasemgmt.riskFactors",
            "famhistory", "_newCasemgmt.familyHistory",
            "medhistory", "_newCasemgmt.medicalHistory");

    /**
     * Whether a login may read the notes of one CPP issue code for a patient: {@code _casemgmt.notes}
     * read with the optional {@code "_" + code} override, and for the four sections that have one,
     * the section's {@code _newCasemgmt.*} read. ChartSpace's history boxes (#4349) make the same
     * check, so a box is closed there exactly when its notes are refused here.
     *
     * @param securityInfoManager SecurityInfoManager resolving live active roles and privileges
     * @param loggedInInfo        LoggedInInfo the signed-in user
     * @param demoNo              String the patient
     * @param code                String the CPP issue code, such as {@code RiskFactors}
     * @return boolean {@code true} when the issue's notes may be read
     */
    public static boolean canReadIssueCode(SecurityInfoManager securityInfoManager, LoggedInInfo loggedInInfo,
                                           String demoNo, String code) {
        String sectionPrivilege = CPP_SECTION_PRIVILEGES.get(OscarRoleObjectPrivilege.asciiLowerCase(code));
        boolean issueAllowed = OscarRoleObjectPrivilege.hasPrivilegeWithOptionalOverride(
                securityInfoManager, loggedInInfo, "_casemgmt.notes", "_" + code,
                SecurityInfoManager.READ, demoNo);
        return issueAllowed && (sectionPrivilege == null
                || securityInfoManager.hasPrivilege(loggedInInfo, sectionPrivilege, SecurityInfoManager.READ, demoNo));
    }
}
