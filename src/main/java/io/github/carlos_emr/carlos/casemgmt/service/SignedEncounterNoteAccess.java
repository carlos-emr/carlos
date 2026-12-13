/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.casemgmt.service;

import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/** Write access for optional signed encounter notes produced outside the editor. */
public final class SignedEncounterNoteAccess {
    private SignedEncounterNoteAccess() { }

    /** Tests both chart write privileges, the patient restriction and the program's read-only rule. */
    public static boolean allowed(SecurityInfoManager security, CaseManagementManager notes, LoggedInInfo actor,
                                  int patient, String program) {
        String id = String.valueOf(patient);
        return actor != null && actor.getLoggedInProviderNo() != null && !actor.getLoggedInProviderNo().isBlank()
                && patient > 0 && security.hasPrivilege(actor, "_eChart", "w", id)
                && security.hasPrivilege(actor, "_casemgmt.notes", "w", id)
                && security.isAllowedAccessToPatientRecord(actor, patient)
                && !notes.hasAccessRight("note-read-only", "access", actor.getLoggedInProviderNo(), id, program);
    }
}
