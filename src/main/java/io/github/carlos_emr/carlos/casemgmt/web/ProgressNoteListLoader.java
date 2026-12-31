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
import io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementNoteDAO;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementIssue;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;

/** The progress notes below the tabs of the tabbed chart, as the user has chosen and ordered them. */
@Service
public class ProgressNoteListLoader {
    /** The number and the code of an issue, as the check boxes of the issues send them. */
    private static final Pattern CHECKED_ISSUE = Pattern.compile("\\d{1,10}\\.(\\d{1,10})");
    private static final String ALL_ROLES = "a";

    private final CaseManagementNoteDAO notes;
    private final CaseManagementManager caseManagement;
    private final GroupNoteLoader groupNotes;

    public ProgressNoteListLoader(@Qualifier("caseManagementNoteDAO") CaseManagementNoteDAO notes,
            CaseManagementManager caseManagement, GroupNoteLoader groupNotes) {
        this.notes = notes;
        this.caseManagement = caseManagement;
        this.groupNotes = groupNotes;
    }

    /**
     * The patient's notes that the user may see.
     *
     * @param byRole whether the choice of roles counts, which it does only while programs are on
     */
    List<NoteDisplay> load(LoggedInInfo user, int patient, String program, ChartViewForm chosen, boolean byRole) {
        Collection<CaseManagementNote> own = caseManagement.filterNotes(user, user.getLoggedInProviderNo(),
                notes.findNotesByDemographicAndIssueCode(patient, checkedIssueCodes(chosen.check_issue())), program);
        caseManagement.getEditors(own);
        Map<Long, List<CaseManagementIssue>> issues = issues(own);
        List<NoteDisplay> shown = new ArrayList<>();
        for (CaseManagementNote note : own) {
            shown.add(new NoteDisplayLocal(user, note, issues.getOrDefault(note.getId(), List.of())));
        }
        shown.addAll(groupNotes.load(user, patient));
        if (!chosen.forgetsFilters()) {
            if (byRole) {
                keepRoles(shown, chosen.filter_roles());
            }
            keepProviders(shown, chosen.filter_providers());
        }
        sort(shown, chosen.forgetsFilters() ? null : chosen.note_sort());
        return shown;
    }

    private static String[] checkedIssueCodes(String[] checked) {
        return checked == null ? new String[0] : Arrays.stream(checked).map(CHECKED_ISSUE::matcher)
                .filter(issue -> issue.matches()).map(issue -> issue.group(1)).toArray(String[]::new);
    }

    private Map<Long, List<CaseManagementIssue>> issues(Collection<CaseManagementNote> own) {
        List<Long> ids = own.stream().map(CaseManagementNote::getId).filter(Objects::nonNull).toList();
        return ids.isEmpty() ? Collections.emptyMap() : notes.getTimelineIssues(ids);
    }

    private static void keepRoles(List<NoteDisplay> shown, String[] roles) {
        if (roles != null) {
            Set<String> kept = new HashSet<>(Arrays.asList(roles));
            shown.removeIf(note -> !kept.contains(ALL_ROLES) && !kept.contains(note.getRoleName()));
        }
    }

    private static void keepProviders(List<NoteDisplay> shown, String[] providers) {
        // An empty first text is the entry of the list that means all.
        if (providers != null && providers.length > 0 && !providers[0].isEmpty()) {
            Set<String> kept = new HashSet<>(Arrays.asList(providers));
            shown.removeIf(note -> !kept.contains(note.getProviderName()));
        }
    }

    // FindSecBugs IMPROPER_UNICODE: compares the value of a property, not text that decides about access.
    @SuppressFBWarnings(value = "IMPROPER_UNICODE",
            justification = "compares the value of a property, not text that decides about access")
    private static void sort(List<NoteDisplay> shown, String chosen) {
        String order = chosen;
        if (StringUtils.isEmpty(order)) {
            order = CarlosProperties.getInstance().getProperty("CMESort", "").trim().equalsIgnoreCase("UP")
                    ? "observation_date_asc" : "observation_date_desc";
        }
        switch (order) {
            case "providerName" -> Collections.sort(shown, NoteDisplay.noteProviderComparator);
            case "programName" -> Collections.sort(shown, NoteDisplay.noteProgramComparator);
            case "roleName" -> Collections.sort(shown, NoteDisplay.noteRoleComparator);
            case "observation_date_asc" -> Collections.sort(shown, NoteDisplay.observationDateComparator(true));
            case "observation_date_desc" -> Collections.sort(shown, NoteDisplay.noteObservationDateComparator);
            default -> {
                // Any other order leaves the notes as they were read.
            }
        }
    }
}
