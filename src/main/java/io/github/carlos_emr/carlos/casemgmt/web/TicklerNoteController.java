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

import java.io.IOException;
import java.util.Map;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext;
import io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementNoteDAO;
import io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementNoteLinkDAO;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNoteLink;
import io.github.carlos_emr.carlos.encounter.data.EctProgram;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.managers.TicklerManager;
import io.github.carlos_emr.carlos.utility.CachedDateFormats;
import io.github.carlos_emr.carlos.utility.JsonResponseWriter;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * The chart note that belongs to a tickler, as the dialog of the tickler lists shows it.
 *
 * <p>The patient is always the one of the stored tickler, never one that the request names.</p>
 */
@Controller
public class TicklerNoteController {

    private static final String OBSERVATION_TIME = "yyyy-MM-dd HH:mm";

    private final SecurityInfoManager securityInfoManager;
    private final TicklerManager ticklerManager;
    private final CaseManagementNoteLinkDAO noteLinks;
    private final CaseManagementNoteDAO notes;
    private final EncounterDraftService encounterDrafts;

    public TicklerNoteController(SecurityInfoManager securityInfoManager, TicklerManager ticklerManager,
            CaseManagementNoteLinkDAO noteLinks, @Qualifier("caseManagementNoteDAO") CaseManagementNoteDAO notes,
            EncounterDraftService encounterDrafts) {
        this.securityInfoManager = securityInfoManager;
        this.ticklerManager = ticklerManager;
        this.noteLinks = noteLinks;
        this.notes = notes;
        this.encounterDrafts = encounterDrafts;
    }

    private record StoredTickler(int id, int patient) { }

    private record TicklerNote(String noteId, String note, String revision, String obsDate, String editor) { }

    /** Answers with an empty object for a tickler without a note. */
    @GetMapping("/CaseManagementEntryTicklerNote")
    @RequiresPrivilege("_demographic")
    public void show(@RequestParam("ticklerNo") int ticklerNo, LoggedInInfo user, HttpServletRequest request,
            HttpServletResponse response) throws IOException {
        StoredTickler tickler = requireTickler(ticklerNo, user);
        String patient = Integer.toString(tickler.patient());
        requireReadableChart(user, tickler.patient());

        CaseManagementNoteLink link = noteLinks.getLastLinkByTableId(CaseManagementNoteLink.TICKLER, (long) tickler.id());
        if (link == null) {
            JsonResponseWriter.write(response, Map.of());
            return;
        }
        CaseManagementNote note = notes.getNote(link.getNoteId());
        String program = ChartProgramContext.resolveForPatient(request, tickler.patient());
        if (program == null) {
            program = new EctProgram(request.getSession()).getProgram(user.getLoggedInProviderNo());
        }
        if (!encounterDrafts.canReadAutosaveNote(user, patient, program, note)) {
            throw new SecurityException("Tickler note access denied");
        }
        JsonResponseWriter.write(response, new TicklerNote(note.getId().toString(), note.getNote(), note.getRevision(),
                note.getObservation_date() == null ? "" : CachedDateFormats.format(note.getObservation_date(), OBSERVATION_TIME),
                note.getProviderName()));
    }

    /** Asks for the right to read ticklers before it looks for the tickler, so that nobody can try numbers. */
    private StoredTickler requireTickler(int id, LoggedInInfo user) {
        if (id <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        if (!securityInfoManager.hasPrivilege(user, "_tickler", SecurityInfoManager.READ, null)) {
            throw new SecurityException("missing required sec object (_tickler)");
        }
        Integer patient = ticklerManager.getTicklerDemographicNo(user, id);
        if (patient == null || patient <= 0) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        return new StoredTickler(id, patient);
    }

    private void requireReadableChart(LoggedInInfo user, int patient) {
        for (String object : new String[]{"_tickler", "_eChart", "_casemgmt.notes"}) {
            if (!securityInfoManager.hasPrivilege(user, object, SecurityInfoManager.READ, Integer.toString(patient))) {
                throw new SecurityException("missing required sec object (" + object + ")");
            }
        }
        if (!securityInfoManager.isAllowedAccessToPatientRecord(user, patient)) {
            throw new SecurityException("Patient record access denied");
        }
    }
}
