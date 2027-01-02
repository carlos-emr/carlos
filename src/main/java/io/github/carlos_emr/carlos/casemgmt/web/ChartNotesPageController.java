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

import io.github.carlos_emr.carlos.PMmodule.dao.ProgramDao;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresSignIn;
import io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext;
import io.github.carlos_emr.carlos.casemgmt.common.ChartSessionKeys;
import io.github.carlos_emr.carlos.casemgmt.common.NoteMarkdown;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.casemgmt.service.NoteSelectionCriteria;
import io.github.carlos_emr.carlos.casemgmt.service.NoteSelectionResult;
import io.github.carlos_emr.carlos.casemgmt.service.NoteService;
import io.github.carlos_emr.carlos.commn.dao.CaseManagementIssueNotesDao;
import io.github.carlos_emr.carlos.commn.dao.SystemPreferencesDao;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.encounter.display.EchartDisplayPreferenceResolver;
import io.github.carlos_emr.carlos.encounter.pageUtil.EncounterPatientContext;
import io.github.carlos_emr.carlos.form.engine.history.ChartOpening;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.util.ConversionUtils;
import io.github.carlos_emr.carlos.utility.JsonResponseWriter;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.PatientRecordAccess;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.apache.commons.lang3.StringUtils;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;

/** The notes in the middle of an open chart: one page of them after the other, and the whole text of one. */
@Controller
public class ChartNotesPageController {
    private static final String CHART_RIGHTS = "asks for _eChart and _casemgmt.notes for the patient";
    private static final String NO_PROGRAM = "0";

    private final CaseManagementManager caseManagement;
    private final NoteService notes;
    private final GroupNoteLoader groupNotes;
    private final SecurityInfoManager security;
    private final EchartDisplayPreferenceResolver displayPreferences;
    private final SystemPreferencesDao systemPreferencesDao;
    private final ProgramDao programDao;
    private final ChartNoteLinkLoader linkLoader;
    private final GroupNoteCopies groupNoteCopies;
    private final CaseManagementIssueNotesDao issueNotes;

    @SuppressWarnings("java:S107")
    public ChartNotesPageController(CaseManagementManager caseManagement, NoteService notes, GroupNoteLoader groupNotes,
            SecurityInfoManager security, EchartDisplayPreferenceResolver displayPreferences,
            SystemPreferencesDao systemPreferencesDao, ProgramDao programDao, ChartNoteLinkLoader linkLoader,
            GroupNoteCopies groupNoteCopies, CaseManagementIssueNotesDao issueNotes) {
        this.caseManagement = caseManagement;
        this.notes = notes;
        this.groupNotes = groupNotes;
        this.security = security;
        this.displayPreferences = displayPreferences;
        this.systemPreferencesDao = systemPreferencesDao;
        this.programDao = programDao;
        this.linkLoader = linkLoader;
        this.groupNoteCopies = groupNoteCopies;
        this.issueNotes = issueNotes;
    }

    /** The next notes of the chart, newest first unless the user has chosen another order. */
    @PostMapping("/CaseManagementViewNotesPage")
    @RequiresSignIn(CHART_RIGHTS)
    public String notesPage(@ModelAttribute ChartNotesPageForm wanted, LoggedInInfo user, Model model,
            HttpServletRequest request) {
        HttpSession session = request.getSession();
        if (session.getAttribute("userrole") == null) {
            return "casemgmt/expired";
        }
        String patient = requireReadableChart(user, request);
        String provider = user.getLoggedInProviderNo();
        if (!caseManagement.isClientInProgramDomain(provider, patient)) {
            return "casemgmt/domain-error";
        }

        NoteSelectionCriteria criteria = criteria(wanted, user, patient, session);
        String program = ChartProgramContext.resolve(request);
        if (StringUtils.isNotBlank(program) && !NO_PROGRAM.equals(program)) {
            criteria.setProgramId(program);
        }
        NoteSelectionResult found = ChartOpening.TIMELINE.read(wanted.formOpening(), () -> notes.findNotes(user, criteria));
        if (found.isMoreNotes()) {
            model.addAttribute("moreNotes", true);
        }
        model.addAttribute("notesToDisplay", found.getNotes());
        // The notes older than this date are shortened, and shown on one line if the provider has chosen that.
        UserProperty staleDateProp = caseManagement.getUserProperty(provider, UserProperty.STALE_NOTEDATE);
        UserProperty staleFormatProp = caseManagement.getUserProperty(provider, UserProperty.STALE_FORMAT);
        model.addAttribute(UserProperty.STALE_NOTEDATE, staleDateProp);
        model.addAttribute(UserProperty.STALE_FORMAT, staleFormatProp);
        model.addAttribute("page", ChartNotesAjaxViewModel.assemble(
                request, user, patient, found.getNotes(), found.isMoreNotes(),
                staleDateProp, staleFormatProp, systemPreferencesDao, programDao, linkLoader, displayPreferences,
                groupNoteCopies));
        return "casemgmt/ChartNotesAjax";
    }

    private NoteSelectionCriteria criteria(ChartNotesPageForm wanted, LoggedInInfo user, String patient, HttpSession session) {
        NoteSelectionCriteria criteria = new NoteSelectionCriteria();
        if (StringUtils.isNotEmpty(wanted.numToReturn())) {
            criteria.setMaxResults(ConversionUtils.fromIntString(wanted.numToReturn()));
        }
        criteria.setFirstResult(ConversionUtils.fromIntString(wanted.offset()));
        criteria.setDemographicId(ConversionUtils.fromIntString(patient));
        criteria.setUserRole(ActiveRoleNames.of(security, user));
        criteria.setUserName(user.getLoggedInProviderNo());

        String order = chosen(session, patient, "note_sort", wanted.note_sort());
        if (StringUtils.isNotEmpty(order)) {
            criteria.setNoteSort(order);
        }
        criteria.getRoles().addAll(chosen(session, patient, "filter_roles", wanted.filter_roles()));
        List<String> providers = chosen(session, patient, "filter_providers", wanted.filter_providers());
        List<String> oneProvider = chosen(session, patient, "filter_provider", wanted.filter_provider());
        criteria.getProviders().addAll(wanted.filter_providers() == null && providers.isEmpty() ? oneProvider : providers);
        criteria.getIssues().addAll(chosen(session, patient, "issues", wanted.issues()));
        return criteria;
    }

    /**
     * What the request says, or else what the editor of this patient has left in the session. That serves one request,
     * and is taken away also if the request says something: it would come back when the user clears the filter.
     */
    private static String chosen(HttpSession session, String patient, String name, String sent) {
        Object left = takeHandoff(session, patient, name);
        return sent == null ? (String) left : sent;
    }

    private static List<String> chosen(HttpSession session, String patient, String name, String[] sent) {
        Object left = takeHandoff(session, patient, name);
        if (sent != null) {
            return List.of(sent);
        }
        return left instanceof String[] several ? Arrays.asList(several) : left instanceof String one ? List.of(one) : List.of();
    }

    private static Object takeHandoff(HttpSession session, String patient, String name) {
        String key = ChartSessionKeys.noteFilterHandoff(name, patient);
        Object left = session.getAttribute(key);
        session.removeAttribute(key);
        return left;
    }

    /**
     * The whole text of a note that the chart shows shortened, as HTML or, for the editor, as JSON.
     *
     * <p>A note of this patient needs the program and the role of its author. A note of another patient is shown only if
     * this chart lists it as a group note, and never to the editor.</p>
     */
    @PostMapping("/CaseManagementViewNote")
    @RequiresSignIn(CHART_RIGHTS)
    public String note(LoggedInInfo user, Model model, HttpServletRequest request, HttpServletResponse response)
            throws IOException {
        String patient = requireReadableChart(user, request);
        String program = ChartProgramContext.resolve(request);
        String noteId = requireNoteId(request);
        String provider = user.getLoggedInProviderNo();
        if (!caseManagement.isClientInProgramDomain(provider, patient)) {
            throw new SecurityException("Patient program domain access denied");
        }
        CaseManagementNote note = caseManagement.getNote(noteId);
        if (note == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        if (!patient.equals(note.getDemographic_no())) {
            if (!asksForDisplayOnly(request) || !groupNotes.mayExpand(user, Integer.parseInt(patient), note)) {
                throw new SecurityException("Note patient context mismatch");
            }
        } else if (caseManagement.filterNotes(user, provider, List.of(note), program).isEmpty()) {
            throw new SecurityException("Note access denied");
        }

        boolean raw = Boolean.parseBoolean(request.getParameter("raw"));
        if (raw && "json".equals(request.getParameter("format"))) {
            JsonResponseWriter.write(response,
                    new EditorNote(note.getId().toString(), patient, Objects.toString(note.getNote(), "")));
            return null;
        }
        boolean formattedNote = !raw && showsFormatting(user, note);
        model.addAttribute("noteStr", note.getNote());
        model.addAttribute("raw", raw);
        model.addAttribute("formattedNote", formattedNote);
        model.addAttribute("page", DisplayNoteViewModel.of(note.getNote(), raw, formattedNote));
        return "casemgmt/displayNote";
    }

    /** What the editor compares with the note that it asked for. */
    public record EditorNote(String noteId, String patient, String text) {
    }

    /** One note, which the request may name several times but not with different numbers. */
    private static String requireNoteId(HttpServletRequest request) {
        String[] sent = request.getParameterValues("noteId");
        if (sent == null || sent.length == 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        long note = positiveNumber(sent[0]);
        for (String other : sent) {
            if (positiveNumber(other) != note) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
            }
        }
        return Long.toString(note);
    }

    private static long positiveNumber(String text) {
        try {
            if (text.matches("[0-9]{1,19}") && Long.parseLong(text) > 0) {
                return Long.parseLong(text);
            }
        } catch (NumberFormatException _) {
            // Nineteen digits can be more than a number holds.
        }
        throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
    }

    private static boolean asksForDisplayOnly(HttpServletRequest request) {
        String[] raw = request.getParameterValues("raw");
        return raw != null && raw.length > 0 && Arrays.stream(raw).allMatch("false"::equals);
    }

    /** Formatting is off unless the clinic and the provider switch it on, and then for notes typed in the chart only. */
    private boolean showsFormatting(LoggedInInfo user, CaseManagementNote note) {
        // The property of the clinic comes first: while it is off, no issue is read.
        return NoteMarkdown.isClinicEnabled() && displayPreferences.isNoteFormattingShown(user.getLoggedInProviderNo())
                && new NoteDisplayLocal(user, note, note.getId() == null ? List.of()
                        : issueNotes.getNoteIssues(note.getId().intValue())).isTypedEncounterNote();
    }

    /** The patient of the request, if the user may read the chart and its notes. */
    private String requireReadableChart(LoggedInInfo user, HttpServletRequest request) {
        String patient = EncounterPatientContext.requireDemographicNo(request);
        PatientRecordAccess.require(security, user, patient, "_eChart", SecurityInfoManager.READ);
        PatientRecordAccess.require(security, user, patient, "_casemgmt.notes", SecurityInfoManager.READ);
        return patient;
    }
}
