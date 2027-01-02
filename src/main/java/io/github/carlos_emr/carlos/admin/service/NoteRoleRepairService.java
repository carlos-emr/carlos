/*
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 *
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.admin.service;

import java.util.List;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementNoteDAO;
import io.github.carlos_emr.carlos.commn.dao.SecRoleDao;
import io.github.carlos_emr.carlos.commn.model.SecRole;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Gives chart notes that were stored without the role of their author one role of the clinic, all at once.
 *
 * @since 2026-12-31
 */
@Service
public class NoteRoleRepairService {

    private final SecRoleDao roles;
    private final CaseManagementNoteDAO notes;

    public NoteRoleRepairService(SecRoleDao roles, @Qualifier("caseManagementNoteDAO") CaseManagementNoteDAO notes) {
        this.roles = roles;
        this.notes = notes;
    }

    @Transactional(readOnly = true)
    public List<SecRole> roles() {
        return roles.findAll();
    }

    /**
     * Stores the role in every note that has the role number 0.
     *
     * @param user who asks for it, for the audit log
     * @return false if the clinic has no such role; no note is changed then
     */
    @Transactional
    public boolean giveRoleToNotesWithoutOne(LoggedInInfo user, int role) {
        if (roles.findAll().stream().noneMatch(known -> known.getId() == role)) {
            return false;
        }
        int changed = notes.replaceUnassignedReporterRole(role);
        LogAction.addLogStrict(user, LogConst.UPDATE, "roles of chart notes", "role=" + role, null, "notes=" + changed);
        return true;
    }
}
