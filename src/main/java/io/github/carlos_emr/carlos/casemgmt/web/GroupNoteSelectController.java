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
import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.casemgmt.web.formbeans.CaseManagementEntryFormBean;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.GroupNoteDao;
import io.github.carlos_emr.carlos.commn.dao.SystemPreferencesDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.GroupNoteLink;
import io.github.carlos_emr.carlos.encounter.pageUtil.EncounterPatientContext;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.util.WebUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Native group selection: a read-only popup and a separate POST/redirect/GET save.
 *
 * @since 2026-10-25
 */
@PageController
public class GroupNoteSelectController extends PageSupport {
    private final SecurityInfoManager security;
    private final CaseManagementManager notes;
    private final DemographicDao demographics;
    private final GroupNoteDao links;
    private String demographicNo;
    private String programId;
    private String chartContext;
    private String groupNoteId;
    private int groupNoteCharts;
    private final PlatformTransactionManager platformTransactionManager;
    private final SystemPreferencesDao systemPreferencesDao;

    public GroupNoteSelectController(SecurityInfoManager security, CaseManagementManager notes,
            DemographicDao demographics, GroupNoteDao links, PlatformTransactionManager platformTransactionManager,
            SystemPreferencesDao systemPreferencesDao) {
        this.security = security;
        this.notes = notes;
        this.demographics = demographics;
        this.links = links;
        this.platformTransactionManager = platformTransactionManager;
        this.systemPreferencesDao = systemPreferencesDao;
    }

    /** @param earlierVersion the chart still shows a version older than the one open now */
    public record Member(String id, String name, boolean anonymous, boolean earlierVersion) { }

    @RequestMapping(path = "/casemgmt/ViewGroupNoteSelect", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/casemgmt/groupNoteSelect.jsp")
    public String execute() throws Exception {
        HttpServletRequest request = CurrentRequest.getRequest();
        HttpServletResponse response = CurrentRequest.getResponse();
        if (!"GET".equals(request.getMethod()) && !"HEAD".equals(request.getMethod())) {
            return refuse(response, 405, "GET, HEAD");
        }
        Selection selection = authorize(request, response);
        if (selection == null) return NONE;
        if ("0".equals(selection.noteId())) {
            request.setAttribute("groupNoteUnsaved", true);
            return SUCCESS;
        }
        List<GroupNoteLink> existing = links.findLinksOfEveryRevision(Integer.parseInt(selection.noteId()));
        List<Member> members = members(selection, existing);
        List<Member> current = new ArrayList<>();
        Set<Integer> listed = new HashSet<>();
        Set<Integer> upToDate = new HashSet<>();
        for (var link : existing) {
            if (selection.noteId().equals(String.valueOf(link.getNoteId()))) upToDate.add(link.getDemographicNo());
        }
        for (var link : existing) {
            if (!link.isActive() || !canRead(selection.login(), link.getDemographicNo())) continue;
            // A patient linked on two revisions of the note is one member of the group.
            if (!listed.add(link.getDemographicNo())) continue;
            Demographic client = demographics.getDemographic(String.valueOf(link.getDemographicNo()));
            if (client != null) current.add(new Member(String.valueOf(link.getDemographicNo()),
                    client.getFormattedName(), link.isAnonymous(), !upToDate.contains(link.getDemographicNo())));
        }
        request.setAttribute("groupNoteMembers", members);
        request.setAttribute("groupNoteCurrentMembers", current);
        request.setAttribute("groupNotePatient", demographicNo);
        request.setAttribute("groupNoteProgram", programId);
        request.setAttribute("groupNoteId", selection.noteId());
        request.setAttribute("groupNoteContext", chartContext);
        return SUCCESS;
    }

    @RequestMapping(path = "/casemgmt/SaveGroupNoteSelection", method = {RequestMethod.GET, RequestMethod.POST})
    public String save() throws Exception {
        HttpServletRequest request = CurrentRequest.getRequest();
        HttpServletResponse response = CurrentRequest.getResponse();
        if (!"POST".equals(request.getMethod())) return refuse(response, 405, "POST");
        Selection selection = authorize(request, response);
        if (selection == null) return NONE;
        String count = "0";
        String[] rawAnonymous = request.getParameterValues("num_anonymous");
        if (rawAnonymous != null) {
            try { count = number(request, "num_anonymous", true); }
            catch (IllegalArgumentException invalid) { return refuse(response, 400, null); }
            if (Integer.parseInt(count) != 0) return refuse(response, 400, null);
        }
        Set<String> available = new LinkedHashSet<>();
        List<GroupNoteLink> existing = links.findLinksOfEveryRevision(Integer.parseInt(selection.noteId()));
        for (Member member : members(selection, existing)) available.add(member.id());
        Set<String> selected = new LinkedHashSet<>();
        String[] posted = request.getParameterValues("group_client_id");
        if (posted != null) for (String value : posted) {
            String patient;
            try { patient = positive(value); }
            catch (IllegalArgumentException invalid) { return refuse(response, 400, null); }
            if (!available.contains(patient)) return refuse(response, 403, null);
            selected.add(patient);
        }
        // Replacing or clearing a group also retires its old recipients. Authorize
        // that complete set before GroupNoteAction changes its first link/patient.
        for (var link : existing) {
            if (!canWriteRecipient(selection.login(), link.getDemographicNo())) return refuse(response, 403, null);
        }
        CaseManagementEntryFormBean detached = new CaseManagementEntryFormBean();
        detached.setNoteId(selection.noteId());
        detached.setGroupNote(true);
        detached.setGroupNoteClientIds(selected.toArray(String[]::new));
        detached.setGroupNoteTotalAnonymous(Integer.parseInt(count));
        synchronized (WebUtils.getSessionMutex(request.getSession())) {
            if (request.getSession().getAttribute(selection.formKey()) != selection.form()
                    || !selection.noteId().equals(selectedNoteId(selection.form()))) {
                return refuse(response, 409, null);
            }
        }
        saveGroupNote(selection.login(), detached, programId);
        groupNoteId = selection.noteId();
        groupNoteCharts = selected.size();
        // Do not publish over another editor which became current while the persistence call ran.
        synchronized (WebUtils.getSessionMutex(request.getSession())) {
            if (request.getSession().getAttribute(selection.formKey()) == selection.form()
                    && selection.noteId().equals(selectedNoteId(selection.form()))) {
                selection.form().setGroupNote(true);
                selection.form().setGroupNoteClientIds(detached.getGroupNoteClientIds());
                selection.form().setGroupNoteTotalAnonymous(detached.getGroupNoteTotalAnonymous());
            }
        }
        LocalAddress saved = LocalAddress.of("/casemgmt/ViewGroupNoteSelectAction")
                .withOptional("demographicNo", demographicNo)
                .withOptional("programId", programId)
                .withOptional("chartContext", chartContext)
                .withOptional("groupNoteId", groupNoteId)
                .withOptional("groupNoteCharts", groupNoteCharts);
        response.setStatus(HttpServletResponse.SC_SEE_OTHER);
        // localPath refuses every address of another host, and LocalAddress encodes the values.
        response.setHeader("Location", ContainerRequestPath.localPath(request, saved.toString())); // NOSONAR javasecurity:S5146
        return NONE;
    }

    protected void saveGroupNote(LoggedInInfo login, CaseManagementEntryFormBean form, String program) {
        // Existing DAO/service REQUIRED transactions join this boundary: a failed
        // replacement must not leave the old recipients partially retired.
        new TransactionTemplate(platformTransactionManager)
                .executeWithoutResult(status -> {
                    if (!links.lockNoteForGroupUpdate(Integer.valueOf(form.getNoteId()))) {
                        throw new SecurityException("Group source note is unavailable");
                    }
                    var actualMembers = GroupNoteAction.membersForSave(form.getNoteId());
                    Set<Integer> eligible = new LinkedHashSet<>(
                            demographics.getDemographicNosByProvider(login.getLoggedInProviderNo(), true));
                    for (var member : actualMembers) {
                        if (!member.link().isAnonymous()) eligible.add(member.link().getDemographicNo());
                    }
                    if (form.getGroupNoteClientIds() != null) for (String patient : form.getGroupNoteClientIds()) {
                        int target = Integer.parseInt(patient);
                        if (!eligible.contains(target) || !canRead(login, target) || !canWriteRecipient(login, target)
                                || !isNamedRecipient(demographics.getDemographic(patient))) {
                            throw new SecurityException("Group recipient is not writable");
                        }
                    }
                    for (var member : actualMembers) {
                        if (!canWriteRecipient(login, member.link().getDemographicNo())) {
                            throw new SecurityException("Existing group recipient is not writable");
                        }
                    }
                    GroupNoteAction.saveGroupNote(login, form, program, actualMembers);
                });
    }

    private Selection authorize(HttpServletRequest request, HttpServletResponse response) {
        String noteId;
        try {
            demographicNo = EncounterPatientContext.requireDemographicNo(request);
            noteId = number(request, "noteId", !"POST".equals(request.getMethod()));
        } catch (IllegalArgumentException invalid) { refuse(response, 400, null); return null; }
        // Both values are derived from the signed window/per-patient capture, never posted program hints.
        chartContext = ChartProgramContext.token(request);
        programId = ChartProgramContext.resolve(request);
        if (programId == null) { refuse(response, 400, null); return null; }
        LoggedInInfo login = LoggedInInfo.getLoggedInInfoFromSession(request);
        boolean groupNotesEnabled = systemPreferencesDao.isReadBooleanPreference(
                io.github.carlos_emr.carlos.commn.model.SystemPreferences.CLINIC_SETTINGS_KEYS.enable_group_notes);
        if (login == null || !groupNotesEnabled
                || !security.hasPrivilege(login, "_eChart", "w", demographicNo)
                || !security.hasPrivilege(login, "_casemgmt.notes", "w", demographicNo)
                || !security.isAllowedAccessToPatientRecord(login, Integer.parseInt(demographicNo))) {
            refuse(response, 403, null); return null;
        }
        String provider = login.getLoggedInProviderNo();
        if (notes.hasAccessRight("note-read-only", "access", provider, demographicNo, programId)
                || !notes.isClientInProgramDomain(provider, demographicNo)) {
            refuse(response, 403, null); return null;
        }
        String key = ChartProgramContext.formKey(request, demographicNo);
        Object value = request.getSession().getAttribute(key);
        if (!(value instanceof CaseManagementEntryFormBean form)
                || !noteId.equals(selectedNoteId(form))) {
            refuse(response, 409, null); return null;
        }
        if ("0".equals(noteId)) return new Selection(login, form, key, noteId);
        CaseManagementNote note = notes.getNote(noteId);
        if (note == null || !demographicNo.equals(note.getDemographic_no())
                || notes.filterNotes(login, provider, List.of(note), programId).isEmpty()) {
            refuse(response, 403, null); return null;
        }
        return new Selection(login, form, key, noteId);
    }

    private static String selectedNoteId(CaseManagementEntryFormBean form) {
        // Native edit and committed revisions publish caseNote; the independent legacy
        // noteId field can be absent or stale and must not authorize a different editor.
        CaseManagementNote selected = form.getCaseNote();
        if (selected == null) return null;
        Long id = selected.getId();
        return id == null || id <= 0 ? "0" : id.toString();
    }

    private List<Member> members(Selection selection, List<GroupNoteLink> existing) {
        List<Member> result = new ArrayList<>();
        for (Integer patient : roster(selection.login(), existing)) {
            if (patient == null || demographicNo.equals(patient.toString())
                    || !canRead(selection.login(), patient) || !canWriteRecipient(selection.login(), patient)) continue;
            Demographic client = demographics.getDemographic(patient.toString());
            if (isNamedRecipient(client)) result.add(new Member(patient.toString(), client.getFormattedName(), false, false));
        }
        return result;
    }

    private static boolean isNamedRecipient(Demographic client) {
        return client != null && !"one-time-anonymous".equals(client.getAnonymous());
    }

    private Set<Integer> roster(LoggedInInfo login, List<GroupNoteLink> existing) {
        Set<Integer> patients = new LinkedHashSet<>(
                demographics.getDemographicNosByProvider(login.getLoggedInProviderNo(), true));
        for (var link : existing) {
            if (link.isActive() && !link.isAnonymous()) patients.add(link.getDemographicNo());
        }
        return patients;
    }

    private boolean canRead(LoggedInInfo login, int patient) {
        return security.isAllowedAccessToPatientRecord(login, patient)
                && security.hasPrivilege(login, "_demographic", "r", String.valueOf(patient));
    }

    private boolean canWriteRecipient(LoggedInInfo login, int patient) {
        return GroupNoteCopies.mayWriteIn(security, notes, login, patient, programId);
    }

    private static String positive(String value) {
        if (value == null || !value.matches("[0-9]{1,10}")) throw new IllegalArgumentException();
        int parsed = Integer.parseInt(value);
        if (parsed <= 0) throw new IllegalArgumentException();
        return Integer.toString(parsed);
    }

    private static String number(HttpServletRequest request, String name, boolean zero) {
        String[] values = request.getParameterValues(name);
        if (values == null || values.length == 0) throw new IllegalArgumentException();
        String result = null;
        for (String value : values) {
            String next = zero && value != null && value.matches("0{1,10}") ? "0" : positive(value);
            if (result != null && !result.equals(next)) throw new IllegalArgumentException();
            result = next;
        }
        return result;
    }

    private static String refuse(HttpServletResponse response, int status, String allow) {
        response.setStatus(status);
        if (allow != null) response.setHeader("Allow", allow);
        return NONE;
    }

    private record Selection(LoggedInInfo login, CaseManagementEntryFormBean form, String formKey, String noteId) { }
    public String getDemographicNo() { return demographicNo; }
    public String getProgramId() { return programId; }
    public String getChartContext() { return chartContext; }
    public String getGroupNoteId() { return groupNoteId; }
    /** How many other charts the note was just entered in, for the chart window that asks about them on its next save. */
    public int getGroupNoteCharts() { return groupNoteCharts; }
}
