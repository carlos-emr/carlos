/**
 * Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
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

import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.GroupNoteDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.GroupNoteLink;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Enters a group note in the charts of the chosen patients.
 *
 * @since 2026-12-31
 */
@Service
public class GroupNotePersister {

    private final GroupNoteDao links;
    private final DemographicDao demographics;
    private final SecurityInfoManager security;
    private final CaseManagementManager notes;

    public GroupNotePersister(GroupNoteDao links, DemographicDao demographics, SecurityInfoManager security,
                              CaseManagementManager notes) {
        this.links = links;
        this.demographics = demographics;
        this.security = security;
        this.notes = notes;
    }

    /**
     * Withdraws the note, in all its revisions, from the charts that have it and enters this revision in the chosen
     * ones. Two selections for the same note follow each other; the second replaces the first as a whole.
     *
     * @param program the program of the chart window
     * @param patients whose charts show the note from now on; none withdraws it everywhere
     * @throws SecurityException if the user may not write in one of the charts concerned; nothing is changed then
     */
    @Transactional
    public void replaceMembers(LoggedInInfo user, int noteId, String program, Set<Integer> patients) {
        if (!links.lockNoteForGroupUpdate(noteId)) {
            throw new SecurityException("Group source note is unavailable");
        }
        // Read behind the lock: the page of the user can be older than a selection that has just been saved.
        List<GroupNoteLink> current = links.findLinksOfEveryRevision(noteId);
        requireRecipients(user, program, patients, current);
        for (GroupNoteLink link : current) {
            if (!GroupNoteCopies.mayWriteIn(security, notes, user, link.getDemographicNo(), program)) {
                throw new SecurityException("Existing group recipient is not writable");
            }
        }
        for (GroupNoteLink link : current) {
            withdraw(link);
        }
        for (Integer patient : patients) {
            GroupNoteLink link = new GroupNoteLink();
            link.setNoteId(noteId);
            link.setDemographicNo(patient);
            link.setActive(true);
            links.persist(link);
        }
    }

    private void requireRecipients(LoggedInInfo user, String program, Set<Integer> patients, List<GroupNoteLink> current) {
        Set<Integer> eligible = new HashSet<>(
                demographics.getDemographicNosByProvider(user.getLoggedInProviderNo(), true));
        for (GroupNoteLink link : current) {
            if (!link.isAnonymous()) {
                eligible.add(link.getDemographicNo());
            }
        }
        for (Integer patient : patients) {
            if (!eligible.contains(patient) || !GroupNoteCopies.mayEnterIn(security, notes, user, patient, program)
                    || !isNamed(demographics.getDemographic(patient.toString()))) {
                throw new SecurityException("Group recipient is not writable");
            }
        }
    }

    private void withdraw(GroupNoteLink link) {
        if (link.isAnonymous()) {
            // This record was made for the one note only.
            Demographic patient = demographics.getDemographic(String.valueOf(link.getDemographicNo()));
            if (patient != null) {
                patient.setPatientStatus("DL");
            }
        }
        link.setActive(false);
        links.merge(link);
    }

    /** @return {@code false} for a missing record and for one that stands for an unnamed visitor of one group visit */
    static boolean isNamed(Demographic patient) {
        return patient != null && !"one-time-anonymous".equals(patient.getAnonymous());
    }
}
