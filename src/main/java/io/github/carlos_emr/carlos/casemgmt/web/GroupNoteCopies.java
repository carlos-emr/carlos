/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.casemgmt.web;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.commn.dao.GroupNoteDao;
import io.github.carlos_emr.carlos.commn.dao.SystemPreferencesDao;
import io.github.carlos_emr.carlos.commn.model.GroupNoteLink;
import io.github.carlos_emr.carlos.commn.model.SystemPreferences;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;

/**
 * The other charts a group note was entered in, and replacing the version they show.
 *
 * <p>A group link shows one saved revision of the note. It never follows the note by itself: text added after the
 * note was shared can be about its own patient only. The person saving the note is asked instead, and only that
 * answer moves the links, together with the save.</p>
 *
 * @since 2026-12-24
 */
public final class GroupNoteCopies {

    private final GroupNoteDao links;
    private final SecurityInfoManager security;
    private final CaseManagementManager notes;
    private final SystemPreferencesDao preferences;

    GroupNoteCopies(GroupNoteDao links, SecurityInfoManager security, CaseManagementManager notes,
                    SystemPreferencesDao preferences) {
        this.links = links;
        this.security = security;
        this.notes = notes;
        this.preferences = preferences;
    }

    static GroupNoteCopies fromContext() {
        return new GroupNoteCopies(SpringUtils.getBean(GroupNoteDao.class), SpringUtils.getBean(SecurityInfoManager.class),
                SpringUtils.getBean(CaseManagementManager.class), SpringUtils.getBean(SystemPreferencesDao.class));
    }

    /**
     * For an editor page: how many other charts would change if the user has their version replaced on saving.
     *
     * @param login the signed-in user
     * @param note the note open in the editor; a note that was never saved has no links
     * @param programId the program of this chart window
     * @return the number of charts to ask about, 0 for no question
     */
    public static int chartsToAskAbout(LoggedInInfo login, CaseManagementNote note, String programId) {
        if (login == null || programId == null || programId.isBlank()
                || note == null || note.getId() == null || note.getId() <= 0) {
            return 0;
        }
        SystemPreferencesDao preferences = SpringUtils.getBean(SystemPreferencesDao.class);
        return isEnabled(preferences) ? fromContext().replaceableCharts(login, note.getId(), programId) : 0;
    }

    /** Counts the linked charts this user may write in; the others keep their version whatever the answer is. */
    int replaceableCharts(LoggedInInfo login, long noteId, String programId) {
        return (int) linksByPatient(noteId).keySet().stream()
                .filter(patient -> mayReplace(login, patient, programId)).count();
    }

    /**
     * Shows the version just saved in the linked charts. Call it inside the save's transaction, after the new
     * revision was stored: a save that is rolled back then leaves the links alone as well.
     *
     * <p>Each chart needs the same permissions as entering a note into it; a chart without them keeps its version.
     * A link that was withdrawn while this save was running stays withdrawn.</p>
     *
     * @param login the signed-in user
     * @param openedNoteId the revision the save started from
     * @param savedNoteId the revision it stored
     * @param programId the program of this chart window
     */
    void replaceWith(LoggedInInfo login, long openedNoteId, long savedNoteId, String programId) {
        if (!isEnabled(preferences) || programId == null || programId.isBlank()) {
            return;
        }
        for (Map.Entry<Integer, List<GroupNoteLink>> chart : linksByPatient(openedNoteId).entrySet()) {
            if (!mayReplace(login, chart.getKey(), programId)) {
                continue;
            }
            boolean replaced = false;
            boolean anonymous = false;
            for (GroupNoteLink link : chart.getValue()) {
                if (links.retireLink(link.getId())) {
                    replaced = true;
                    anonymous |= link.isAnonymous();
                }
            }
            if (replaced) {
                GroupNoteLink current = new GroupNoteLink();
                current.setNoteId(Math.toIntExact(savedNoteId));
                current.setDemographicNo(chart.getKey());
                current.setAnonymous(anonymous);
                current.setActive(true);
                links.persist(current);
            }
        }
    }

    private Map<Integer, List<GroupNoteLink>> linksByPatient(long noteId) {
        Map<Integer, List<GroupNoteLink>> charts = new LinkedHashMap<>();
        for (GroupNoteLink link : links.findLinksOfEveryRevision(Math.toIntExact(noteId))) {
            if (link.isActive() && link.getDemographicNo() != null) {
                charts.computeIfAbsent(link.getDemographicNo(), patient -> new ArrayList<>()).add(link);
            }
        }
        return charts;
    }

    private boolean mayReplace(LoggedInInfo login, int patient, String programId) {
        return mayEnterIn(security, notes, login, patient, programId);
    }

    /** The one rule for entering a group note into another chart and for replacing it there. */
    static boolean mayEnterIn(SecurityInfoManager security, CaseManagementManager notes, LoggedInInfo login,
                              int patient, String programId) {
        return security.hasPrivilege(login, "_demographic", "r", String.valueOf(patient))
                && mayWriteIn(security, notes, login, patient, programId);
    }

    /** The one rule for withdrawing a group note from another chart. */
    static boolean mayWriteIn(SecurityInfoManager security, CaseManagementManager notes, LoggedInInfo login,
                              int patient, String programId) {
        String target = Integer.toString(patient);
        String provider = login.getLoggedInProviderNo();
        return security.isAllowedAccessToPatientRecord(login, patient)
                && security.hasPrivilege(login, "_eChart", "w", target)
                && security.hasPrivilege(login, "_casemgmt.notes", "w", target)
                && !notes.hasAccessRight("note-read-only", "access", provider, target, programId)
                && notes.isClientInProgramDomain(provider, target);
    }

    private static boolean isEnabled(SystemPreferencesDao preferences) {
        return preferences != null
                && preferences.isReadBooleanPreference(SystemPreferences.CLINIC_SETTINGS_KEYS.enable_group_notes);
    }
}
