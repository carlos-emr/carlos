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

import java.util.List;

import org.springframework.stereotype.Component;

import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/** Whether a user may read the notes of a chart, and one note of it in the program that the chart was opened in. */
@Component
public class ChartNoteAccessValidator {

    private final SecurityInfoManager securityInfoManager;
    private final CaseManagementManager caseManagementManager;

    public ChartNoteAccessValidator(SecurityInfoManager securityInfoManager, CaseManagementManager caseManagementManager) {
        this.securityInfoManager = securityInfoManager;
        this.caseManagementManager = caseManagementManager;
    }

    /** The rights for the chart and its notes, the lock of the record and the program domain of the patient. */
    boolean mayReadNotesOf(LoggedInInfo user, String patient) {
        return securityInfoManager.hasPrivilege(user, "_eChart", SecurityInfoManager.READ, patient)
                && securityInfoManager.hasPrivilege(user, "_casemgmt.notes", SecurityInfoManager.READ, patient)
                && securityInfoManager.isAllowedAccessToPatientRecord(user, Integer.parseInt(patient))
                && caseManagementManager.isClientInProgramDomain(user.getLoggedInProviderNo(), patient);
    }

    /** {@code false} also for a note of another patient. */
    boolean mayRead(LoggedInInfo user, String patient, String program, CaseManagementNote note) {
        return patient.equals(note.getDemographic_no())
                && mayReadNotesOf(user, patient)
                && !caseManagementManager.filterNotes(user, user.getLoggedInProviderNo(), List.of(note), program).isEmpty();
    }
}
