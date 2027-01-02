/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * Modifications by CARLOS Contributors, 2026: rewritten from DbTicklerAdd2Action.java.
 */

package io.github.carlos_emr.carlos.tickler.service;

import java.util.Date;

import org.apache.commons.lang3.math.NumberUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementIssueDAO;
import io.github.carlos_emr.carlos.casemgmt.dao.IssueDAO;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementIssue;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import io.github.carlos_emr.carlos.casemgmt.model.Issue;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementNoteProgramResolver;
import io.github.carlos_emr.carlos.casemgmt.service.SignedEncounterNoteAccess;
import io.github.carlos_emr.carlos.commn.model.Tickler;
import io.github.carlos_emr.carlos.encounter.data.EctProgram;
import io.github.carlos_emr.carlos.encounter.data.EctProgramManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;

/** Writes the text of a tickler as a signed note into the chart of its patient. */
@Service
public class TicklerNoteService {

    private static final Logger logger = MiscUtils.getLogger();

    private final SecurityInfoManager security;
    private final CaseManagementManager notes;
    private final IssueDAO issues;
    private final CaseManagementIssueDAO issuesOfPatients;
    private final CaseManagementNoteProgramResolver roles;
    private final EctProgramManager programs;

    public TicklerNoteService(SecurityInfoManager security, CaseManagementManager notes, IssueDAO issues,
            @Qualifier("caseManagementIssueDAO") CaseManagementIssueDAO issuesOfPatients,
            CaseManagementNoteProgramResolver roles, EctProgramManager programs) {
        this.security = security;
        this.notes = notes;
        this.issues = issues;
        this.issuesOfPatients = issuesOfPatients;
        this.roles = roles;
        this.programs = programs;
    }

    /**
     * Stores the note with its link to the tickler and the issue "TicklerNote", under which the chart shows it.
     *
     * @param encounterType what the note names as the kind of the encounter, so that it is not taken for a visit
     * @throws SecurityException if the user may not sign notes of this patient
     */
    @Transactional
    public void write(LoggedInInfo user, Tickler tickler, String encounterType) {
        String provider = user.getLoggedInProviderNo();
        String patient = tickler.getDemographicNo().toString();
        String program = EctProgram.programFor(programs, provider);
        if (!SignedEncounterNoteAccess.allowed(security, notes, user, tickler.getDemographicNo(), program)) {
            throw new SecurityException("missing required sec object (_casemgmt.notes)");
        }
        CaseManagementNote note = signedNote(tickler.getMessage(), patient, provider, encounterType);
        note.setProgram_no(program);
        roles.determineNoteRole(note, provider, patient);

        Issue issue = issues.findIssueByTypeAndCode("system", "TicklerNote");
        if (issue == null) {
            logger.warn("The issue TicklerNote is missing: the note of a tickler is stored without it");
        } else {
            note.getIssues().add(issueOf(patient, issue, note));
        }
        notes.saveTicklerNote(note, tickler.getId());
    }

    private static CaseManagementNote signedNote(String text, String patient, String provider, String encounterType) {
        Date now = new Date();
        CaseManagementNote note = new CaseManagementNote();
        note.setAppointmentNo(0);
        note.setArchived(false);
        note.setDemographic_no(patient);
        note.setEncounter_type(encounterType);
        note.setNote(text);
        note.setHistory(text);
        note.setRevision("1");
        note.setProviderNo(provider);
        note.setSigned(true);
        note.setSigning_provider_no(provider);
        note.setCreate_date(now);
        note.setObservation_date(now);
        note.setUpdate_date(now);
        // The text that notes without a team have in this column.
        note.setReporter_program_team("null");
        return note;
    }

    private CaseManagementIssue issueOf(String patient, Issue issue, CaseManagementNote note) {
        CaseManagementIssue known = notes.getIssueById(patient, issue.getId().toString());
        if (known != null) {
            return known;
        }
        CaseManagementIssue added = new CaseManagementIssue();
        added.setDemographic_no(Integer.valueOf(patient));
        added.setIssue_id(issue.getId());
        added.setType(issue.getRole());
        added.setProgram_id(NumberUtils.toInt(note.getProgram_no(), 0));
        added.setAcute(false);
        added.setCertain(false);
        added.setMajor(false);
        added.setResolved(false);
        added.setUpdate_date(note.getUpdate_date());
        issuesOfPatients.saveIssue(added);
        return added;
    }
}
