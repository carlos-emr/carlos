/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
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
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.casemgmt.web;

import io.github.carlos_emr.carlos.app.ContainerRequestPath;
import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresSignIn;
import io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.casemgmt.web.formbeans.CaseManagementEntryFormBean;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.GroupNoteDao;
import io.github.carlos_emr.carlos.commn.dao.SystemPreferencesDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.GroupNoteLink;
import io.github.carlos_emr.carlos.commn.model.SystemPreferences;
import io.github.carlos_emr.carlos.encounter.pageUtil.EncounterPatientContext;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.util.WebUtils;

/**
 * The window that chooses the other patients whose charts get the note that is open in the editor.
 *
 * <p>The note, the program and the patient are those of the chart window that opened it. A window that is left open
 * while the editor goes on to another note is refused.</p>
 *
 * @since 2026-10-25
 */
@Controller
@RequiresSignIn("checks _eChart, _casemgmt.notes and _demographic for the patient")
public class GroupNoteSelectController {

    private static final String PAGE = "casemgmt/groupNoteSelect";

    private final SecurityInfoManager security;
    private final CaseManagementManager notes;
    private final DemographicDao demographics;
    private final GroupNoteDao links;
    private final SystemPreferencesDao preferences;
    private final GroupNotePersister groups;

    public GroupNoteSelectController(SecurityInfoManager security, CaseManagementManager notes,
            DemographicDao demographics, GroupNoteDao links, SystemPreferencesDao preferences, GroupNotePersister groups) {
        this.security = security;
        this.notes = notes;
        this.demographics = demographics;
        this.links = links;
        this.preferences = preferences;
        this.groups = groups;
    }

    @GetMapping("/casemgmt/ViewGroupNoteSelect")
    public String show(HttpServletRequest request, LoggedInInfo user, Model model) {
        OpenNote note = openNote(request, user, number(request, "noteId", true));
        if (note.id() == 0) {
            model.addAttribute("groupNoteUnsaved", true);
            return PAGE;
        }
        List<GroupNoteLink> existing = links.findLinksOfEveryRevision(note.id());
        model.addAttribute("groupNoteMembers", candidates(user, note, existing));
        model.addAttribute("groupNoteCurrentMembers", currentMembers(user, note, existing));
        model.addAttribute("groupNotePatient", note.patient());
        model.addAttribute("groupNoteProgram", note.program());
        model.addAttribute("groupNoteId", String.valueOf(note.id()));
        model.addAttribute("groupNoteContext", note.chartContext());
        return PAGE;
    }

    /** Sends the browser on with 303, so that a reload of the window does not save the selection again. */
    @PostMapping("/casemgmt/SaveGroupNoteSelection")
    public void save(HttpServletRequest request, HttpServletResponse response, LoggedInInfo user) {
        OpenNote note = openNote(request, user, number(request, "noteId", false));
        if (request.getParameterValues("num_anonymous") != null && number(request, "num_anonymous", true) != 0) {
            throw badRequest();
        }
        List<GroupNoteLink> existing = links.findLinksOfEveryRevision(note.id());
        Set<Integer> selected = selectedPatients(request, candidates(user, note, existing));
        // A new selection also withdraws the note from the charts that have it now.
        for (GroupNoteLink link : existing) {
            if (!GroupNoteCopies.mayWriteIn(security, notes, user, link.getDemographicNo(), note.program())) {
                throw new SecurityException("Existing group recipient is not writable");
            }
        }
        HttpSession session = request.getSession();
        synchronized (WebUtils.getSessionMutex(session)) {
            if (!note.isStillOpenIn(session)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT);
            }
        }
        groups.replaceMembers(user, note.id(), note.program(), selected);
        // Another note can have been opened in the editor meanwhile. It is not a group note.
        synchronized (WebUtils.getSessionMutex(session)) {
            if (note.isStillOpenIn(session)) {
                note.form().setGroupNote(true);
                note.form().setGroupNoteClientIds(selected.stream().map(String::valueOf).toArray(String[]::new));
                note.form().setGroupNoteTotalAnonymous(0);
            }
        }
        LocalAddress saved = LocalAddress.of("/casemgmt/ViewGroupNoteSelectAction")
                .with("demographicNo", note.patient())
                .with("programId", note.program())
                .withOptional("chartContext", note.chartContext())
                .with("groupNoteId", note.id())
                // The chart window asks about these charts when its note is saved again.
                .with("groupNoteCharts", selected.size());
        response.setStatus(HttpServletResponse.SC_SEE_OTHER);
        // localPath refuses every address of another host, and LocalAddress encodes the values.
        response.setHeader("Location", ContainerRequestPath.localPath(request, saved.toString())); // NOSONAR javasecurity:S5146
    }

    private static Set<Integer> selectedPatients(HttpServletRequest request, List<GroupNoteMember> candidates) {
        Set<Integer> selected = new LinkedHashSet<>();
        String[] posted = request.getParameterValues("group_client_id");
        if (posted == null) {
            return selected;
        }
        Set<String> available = new HashSet<>();
        candidates.forEach(candidate -> available.add(candidate.id()));
        for (String value : posted) {
            int patient = number(value, false);
            if (!available.contains(String.valueOf(patient))) {
                throw new SecurityException("Group recipient is not writable");
            }
            selected.add(patient);
        }
        return selected;
    }

    private OpenNote openNote(HttpServletRequest request, LoggedInInfo user, int noteId) {
        String patient = EncounterPatientContext.requireDemographicNo(request);
        // Both come from the chart window that opened this one, never from a program number in the request.
        String chartContext = ChartProgramContext.token(request);
        String program = ChartProgramContext.resolve(request);
        if (program == null) {
            throw badRequest();
        }
        requireAccess(user, patient, program);
        String key = ChartProgramContext.formKey(request, patient);
        if (!(request.getSession().getAttribute(key) instanceof CaseManagementEntryFormBean form)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT);
        }
        OpenNote note = new OpenNote(noteId, patient, program, chartContext, key, form);
        if (!note.isSelectedIn(form)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT);
        }
        if (noteId != 0) {
            requireReadable(user, note);
        }
        return note;
    }

    private void requireAccess(LoggedInInfo user, String patient, String program) {
        if (!preferences.isReadBooleanPreference(SystemPreferences.CLINIC_SETTINGS_KEYS.enable_group_notes)) {
            throw new SecurityException("Group notes are switched off");
        }
        for (String object : new String[] {"_eChart", "_casemgmt.notes"}) {
            if (!security.hasPrivilege(user, object, SecurityInfoManager.WRITE, patient)) {
                throw new SecurityException("missing required sec object (" + object + ")");
            }
        }
        String provider = user.getLoggedInProviderNo();
        if (!security.isAllowedAccessToPatientRecord(user, Integer.parseInt(patient))
                || notes.hasAccessRight("note-read-only", "access", provider, patient, program)
                || !notes.isClientInProgramDomain(provider, patient)) {
            throw new SecurityException("Notes of this chart are not writable");
        }
    }

    private void requireReadable(LoggedInInfo user, OpenNote open) {
        CaseManagementNote note = notes.getNote(String.valueOf(open.id()));
        if (note == null || !open.patient().equals(note.getDemographic_no())
                || notes.filterNotes(user, user.getLoggedInProviderNo(), List.of(note), open.program()).isEmpty()) {
            throw new SecurityException("Group source note is unavailable");
        }
    }

    /** The patients of the user, and those who have the note already. */
    private List<GroupNoteMember> candidates(LoggedInInfo user, OpenNote note, List<GroupNoteLink> existing) {
        Set<Integer> patients = new LinkedHashSet<>(
                demographics.getDemographicNosByProvider(user.getLoggedInProviderNo(), true));
        for (GroupNoteLink link : existing) {
            if (link.isActive() && !link.isAnonymous()) {
                patients.add(link.getDemographicNo());
            }
        }
        List<GroupNoteMember> result = new ArrayList<>();
        for (Integer patient : patients) {
            if (patient == null || note.patient().equals(patient.toString())
                    || !GroupNoteCopies.mayEnterIn(security, notes, user, patient, note.program())) {
                continue;
            }
            Demographic client = demographics.getDemographic(patient.toString());
            if (GroupNotePersister.isNamed(client)) {
                result.add(new GroupNoteMember(patient.toString(), client.getFormattedName(), false, false));
            }
        }
        return result;
    }

    /** A patient who is linked on two revisions of the note is one member of the group. */
    private List<GroupNoteMember> currentMembers(LoggedInInfo user, OpenNote note, List<GroupNoteLink> existing) {
        Set<Integer> upToDate = new HashSet<>();
        for (GroupNoteLink link : existing) {
            if (Integer.valueOf(note.id()).equals(link.getNoteId())) {
                upToDate.add(link.getDemographicNo());
            }
        }
        List<GroupNoteMember> result = new ArrayList<>();
        Set<Integer> listed = new HashSet<>();
        for (GroupNoteLink link : existing) {
            Integer patient = link.getDemographicNo();
            if (!link.isActive() || !mayRead(user, patient) || !listed.add(patient)) {
                continue;
            }
            Demographic client = demographics.getDemographic(String.valueOf(patient));
            if (client != null) {
                result.add(new GroupNoteMember(String.valueOf(patient), client.getFormattedName(), link.isAnonymous(),
                        !upToDate.contains(patient)));
            }
        }
        return result;
    }

    private boolean mayRead(LoggedInInfo user, int patient) {
        return security.isAllowedAccessToPatientRecord(user, patient)
                && security.hasPrivilege(user, "_demographic", SecurityInfoManager.READ, String.valueOf(patient));
    }

    /** A number that is sent more than once has to be the same each time. */
    private static int number(HttpServletRequest request, String name, boolean mayBeZero) {
        String[] values = request.getParameterValues(name);
        if (values == null || values.length == 0) {
            throw badRequest();
        }
        int result = number(values[0], mayBeZero);
        for (String value : values) {
            if (number(value, mayBeZero) != result) {
                throw badRequest();
            }
        }
        return result;
    }

    private static int number(String value, boolean mayBeZero) {
        if (value == null || !value.matches("[0-9]{1,10}")) {
            throw badRequest();
        }
        long number = Long.parseLong(value);
        if (number > Integer.MAX_VALUE || number == 0 && !mayBeZero) {
            throw badRequest();
        }
        return (int) number;
    }

    private static ResponseStatusException badRequest() {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST);
    }

    /**
     * The note of the editor in the chart window that opened this one.
     *
     * @param id 0 if it has never been saved
     * @param key where the session keeps the form of that editor
     */
    private record OpenNote(int id, String patient, String program, String chartContext, String key,
                            CaseManagementEntryFormBean form) {

        boolean isStillOpenIn(HttpSession session) {
            return session.getAttribute(key) == form && isSelectedIn(form);
        }

        /** The number field of the form can be empty or old; the note itself says which one is edited. */
        boolean isSelectedIn(CaseManagementEntryFormBean editor) {
            CaseManagementNote selected = editor.getCaseNote();
            if (selected == null) {
                return false;
            }
            Long number = selected.getId();
            return id == (number == null || number <= 0 ? 0 : number);
        }
    }
}
