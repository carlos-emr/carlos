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

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.dao.SecUserRoleDao;
import io.github.carlos_emr.carlos.PMmodule.model.SecUserRole;
import io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementNoteDAO;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementIssue;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import io.github.carlos_emr.carlos.commn.dao.CaseManagementIssueNotesDao;
import io.github.carlos_emr.carlos.commn.dao.GroupNoteDao;
import io.github.carlos_emr.carlos.commn.dao.SystemPreferencesDao;
import io.github.carlos_emr.carlos.commn.model.GroupNoteLink;
import io.github.carlos_emr.carlos.commn.model.SystemPreferences;
import io.github.carlos_emr.carlos.model.security.Secrole;
import io.github.carlos_emr.carlos.services.security.RolesManager;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * The notes of other charts that name a patient as a member of their group. The patient's chart shows them, and lets
 * the reader expand them, but they stay the notes of the chart that they were written in.
 */
@Service
public class GroupNoteLoader {
    private static final Logger logger = MiscUtils.getLogger();

    private final CaseManagementNoteDAO notes;
    private final GroupNoteDao links;
    private final SecUserRoleDao userRoles;
    private final RolesManager roles;
    private final SystemPreferencesDao preferences;
    private final CaseManagementIssueNotesDao issueNotes;

    public GroupNoteLoader(@Qualifier("caseManagementNoteDAO") CaseManagementNoteDAO notes, GroupNoteDao links,
            SecUserRoleDao userRoles, RolesManager roles, SystemPreferencesDao preferences,
            CaseManagementIssueNotesDao issueNotes) {
        this.notes = notes;
        this.links = links;
        this.userRoles = userRoles;
        this.roles = roles;
        this.preferences = preferences;
        this.issueNotes = issueNotes;
    }

    /** The group notes of this patient that the reader may see, for reading only. */
    List<NoteDisplay> load(LoggedInInfo reader, int patient) {
        List<NoteDisplay> shown = new ArrayList<>();
        if (!isEnabled()) {
            return shown;
        }
        List<SecUserRole> held = userRoles.getUserRoles(reader.getLoggedInProviderNo());
        List<GroupNoteLink> linked = links.findLinksByDemographic(patient);
        Set<Long> superseded = notes.getSupersededNoteIds(linked.stream().map(link -> Long.valueOf(link.getNoteId())).toList());
        for (GroupNoteLink link : linked) {
            try {
                CaseManagementNote note = notes.getNote(Long.valueOf(link.getNoteId()));
                String owner = mayRead(held, note) ? owner(note) : null;
                if (owner != null) {
                    shown.add(display(reader, patient, note, owner, superseded.contains(note.getId())));
                }
            } catch (RuntimeException failure) {
                // One note that cannot be read must not hide the others.
                logger.error("A group note could not be shown: {}", LogSafe.exceptionTrace(failure));
            }
        }
        return shown;
    }

    private NoteDisplay display(LoggedInInfo reader, int patient, CaseManagementNote note, String owner,
            boolean superseded) {
        // The page works with the patient of the chart. The stored note keeps its own.
        CaseManagementNote copy = note.copyForRevision();
        copy.setId(note.getId());
        copy.setDemographic_no(String.valueOf(patient));
        List<CaseManagementIssue> issues = note.getId() == null ? List.of()
                : issueNotes.getNoteIssues(note.getId().intValue());
        NoteDisplayLocal shown = new NoteDisplayLocal(reader, copy, issues);
        shown.setReadOnly(true);
        shown.setGroupNote(true);
        shown.setNewerRevision(superseded);
        // The number is enough. Loading the owner would normalize empty columns of that patient.
        shown.setLocation(owner);
        return shown;
    }

    /** Whether the chart of this patient shows this note of another chart, so that the reader may expand it there. */
    boolean mayExpand(LoggedInInfo reader, int patient, CaseManagementNote note) {
        if (!isEnabled() || owner(note) == null
                || note.getId() == null || note.getId() <= 0 || note.getId() > Integer.MAX_VALUE) {
            return false;
        }
        Integer id = note.getId().intValue();
        return links.findLinksByDemographic(patient).stream().anyMatch(link -> link.isActive()
                && Integer.valueOf(patient).equals(link.getDemographicNo()) && id.equals(link.getNoteId()))
                && mayRead(userRoles.getUserRoles(reader.getLoggedInProviderNo()), note);
    }

    boolean isEnabled() {
        try {
            return preferences.isReadBooleanPreference(SystemPreferences.CLINIC_SETTINGS_KEYS.enable_group_notes);
        } catch (RuntimeException _) {
            return false;
        }
    }

    /**
     * With programs on, the reader needs an active assignment of the reporter's role. While programs are off a
     * note carries no reporter role, so whoever may open the chart reads its group notes, as DefaultNoteService does.
     */
    private boolean mayRead(List<SecUserRole> held, CaseManagementNote note) {
        if (!CarlosProperties.getInstance().isProgramsEnabled()) {
            return true;
        }
        String reporterRole = note.getReporter_caisi_role();
        // 0 means that no role was recorded, and the lookup throws for it.
        if (reporterRole == null || !reporterRole.matches("[1-9][0-9]{0,8}")) {
            return false;
        }
        Secrole reporter = roles.getRole(reporterRole);
        return reporter != null && reporter.getRoleName() != null && held != null
                && held.stream().anyMatch(role -> role.getActive() && reporter.getRoleName().equals(role.getRoleName()));
    }

    /** The number of the patient whose chart has the note, or null if the note does not name one. */
    private static String owner(CaseManagementNote note) {
        try {
            int patient = Integer.parseInt(note.getDemographic_no());
            return patient > 0 ? Integer.toString(patient) : null;
        } catch (NumberFormatException _) {
            return null;
        }
    }
}
