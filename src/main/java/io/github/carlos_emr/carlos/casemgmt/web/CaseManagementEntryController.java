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
 * Modifications by CARLOS Contributors, 2026.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.casemgmt.web;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.service.AdmissionManager;
import io.github.carlos_emr.carlos.PMmodule.service.ProgramManager;
import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext;
import io.github.carlos_emr.carlos.casemgmt.common.ChartSessionKeys;
import io.github.carlos_emr.carlos.casemgmt.common.NoteAuditData;
import io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementNoteExtDAO;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementIssue;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNoteExt;
import io.github.carlos_emr.carlos.casemgmt.model.ClientImage;
import io.github.carlos_emr.carlos.casemgmt.model.Issue;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.casemgmt.service.ClientImageManager;
import io.github.carlos_emr.carlos.casemgmt.service.NoteLockLostException;
import io.github.carlos_emr.carlos.casemgmt.service.PatientIssuesChangedException;
import io.github.carlos_emr.carlos.casemgmt.service.StaleNoteRevisionException;
import io.github.carlos_emr.carlos.casemgmt.web.formbeans.CaseManagementEntryFormBean;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.commn.model.CaseManagementTmpSave;
import io.github.carlos_emr.carlos.commn.model.CasemgmtNoteLock;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.PartialDate;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.encounter.data.EctProgram;
import io.github.carlos_emr.carlos.encounter.display.EchartDisplayPreferenceResolver;
import io.github.carlos_emr.carlos.encounter.display.EchartHeaderViewModelAssembler;
import io.github.carlos_emr.carlos.encounter.pageUtil.EctSessionBean;
import io.github.carlos_emr.carlos.encounter.pageUtil.EncounterPatientContext;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.managers.SelectedRoleAccess;
import io.github.carlos_emr.carlos.messenger.service.MessageEncounterService;
import io.github.carlos_emr.carlos.util.UtilDateUtilities;
import io.github.carlos_emr.carlos.utility.BoundedSessionAttributes;
import io.github.carlos_emr.carlos.utility.CachedDateFormats;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.util.WebUtils;

import java.io.IOException;
import java.text.ParseException;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.ResourceBundle;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Chart note editor endpoints: setup, open/edit, restore draft, full save, save-before-switch,
 * save-and-exit, discard draft, autosave, release editor, and CPP item note save.
 *
 * <p>Each operation has its own address and refuses the retired {@code method} parameter.
 * Lock lease endpoints live in {@link CaseManagementNoteLockController}; issue and tickler-note
 * endpoints live in {@link CaseManagementIssueController}. This controller is a stateless
 * singleton holding zero mutable per-request fields.</p>
 */
@Controller
public class CaseManagementEntryController {

    private static final Logger logger = MiscUtils.getLogger();
    private static final Pattern TYPED_PARTIAL_DATE =
            Pattern.compile("([0-9]{4})(?:[-/]([0-9]{1,2})(?:[-/]([0-9]{1,2}))?)?");

    /** Request attribute set when a save is refused for an unreadable encounter date (closeWithError.jsp). */
    static final String OBSERVATION_DATE_REJECTED = CaseManagementEntrySupport.OBSERVATION_DATE_REJECTED;

    private final CaseManagementEntrySupport support;
    private final CaseManagementManager caseManagementMgr;
    private final CaseManagementNoteExtDAO caseManagementNoteExtDao;
    private final ClientImageManager clientImageMgr;
    private final EncounterDraftService encounterDrafts;
    private final CaseManagementIssueListLoader issueListLoader;
    private final MessageEncounterService messageEncounterService;
    private final ChartNoteAccessValidator noteAccess;
    private final ProgramManager programManager;
    private final AdmissionManager admissionManager;
    private final DemographicManager demographicManager;
    private final OscarAppointmentDao appointmentDao;
    private final NoteLockService noteLockService;
    private final SelectedRoleAccess selectedRoles;
    private final UserPropertyDAO userPropertyDao;
    private final EchartDisplayPreferenceResolver displayPreferences;
    private final EchartHeaderViewModelAssembler headerAssembler;

    /**
     * Creates the chart note entry controller.
     *
     * @param support CaseManagementEntrySupport shared authorization and request helpers
     * @param caseManagementMgr CaseManagementManager clinical note manager
     * @param caseManagementNoteExtDao CaseManagementNoteExtDAO CPP note extension queries
     * @param clientImageMgr ClientImageManager patient photo lookup
     * @param encounterDrafts EncounterDraftService draft persistence and lock ownership checks
     * @param issueListLoader CaseManagementIssueListLoader issue checklist loader
     * @param messageEncounterService MessageEncounterService linked encounter message loader
     * @param noteAccess ChartNoteAccessValidator per-note read authorization
     * @param programManager ProgramManager provider role lookup
     * @param admissionManager AdmissionManager program team lookup
     * @param demographicManager DemographicManager patient header preparation
     * @param appointmentDao OscarAppointmentDao appointment reason lookup
     * @param noteLockService NoteLockService transactional note lock mutations and lookups
     * @param selectedRoles SelectedRoleAccess session-selected role checks for chart photo display
     * @param userPropertyDao UserPropertyDAO window size/maximize properties
     * @param displayPreferences EchartDisplayPreferenceResolver viewer display settings
     * @param headerAssembler EchartHeaderViewModelAssembler chart header builder
     */
    @SuppressWarnings("java:S107")
    public CaseManagementEntryController(CaseManagementEntrySupport support,
                                         CaseManagementManager caseManagementMgr,
                                         CaseManagementNoteExtDAO caseManagementNoteExtDao,
                                         ClientImageManager clientImageMgr,
                                         EncounterDraftService encounterDrafts,
                                         CaseManagementIssueListLoader issueListLoader,
                                         MessageEncounterService messageEncounterService,
                                         ChartNoteAccessValidator noteAccess,
                                         ProgramManager programManager,
                                         AdmissionManager admissionManager,
                                         DemographicManager demographicManager,
                                         OscarAppointmentDao appointmentDao,
                                         NoteLockService noteLockService,
                                         SelectedRoleAccess selectedRoles,
                                         UserPropertyDAO userPropertyDao,
                                         EchartDisplayPreferenceResolver displayPreferences,
                                         EchartHeaderViewModelAssembler headerAssembler) {
        this.support = support;
        this.caseManagementMgr = caseManagementMgr;
        this.caseManagementNoteExtDao = caseManagementNoteExtDao;
        this.clientImageMgr = clientImageMgr;
        this.encounterDrafts = encounterDrafts;
        this.issueListLoader = issueListLoader;
        this.messageEncounterService = messageEncounterService;
        this.noteAccess = noteAccess;
        this.programManager = programManager;
        this.admissionManager = admissionManager;
        this.demographicManager = demographicManager;
        this.appointmentDao = appointmentDao;
        this.noteLockService = noteLockService;
        this.selectedRoles = selectedRoles;
        this.userPropertyDao = userPropertyDao;
        this.displayPreferences = displayPreferences;
        this.headerAssembler = headerAssembler;
    }

    /**
     * Loads the requested patient and any linked message before rendering the chart layout.
     *
     * @param request HttpServletRequest the current GET request
     * @param response HttpServletResponse the response receiving any error status
     * @return String view name for the encounter layout, or null after an error or redirect
     * @throws IOException if sending an error response fails
     */
    @GetMapping(value = "/CaseManagementEntrySetUpMainEncounter", params = "!method")
    @RequiresPrivilege("_demographic")
    public String setUpMainEncounter(HttpServletRequest request, HttpServletResponse response)
            throws IOException {
        String patientNumber = support.getDemographicNo(request);
        if (patientNumber == null) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return null;
        }
        int patientNo = Integer.parseInt(patientNumber);
        Integer messageId;
        try {
            messageId = CaseManagementEntrySupport.parseEncounterMessageId(request.getParameter("msgId"));
        } catch (NumberFormatException _) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Invalid encounter message ID");
            return null;
        }
        LoggedInInfo login = LoggedInInfo.getLoggedInInfoFromSession(request);
        String message = null;
        if (messageId != null) {
            try {
                message = messageEncounterService.load(login, messageId, patientNo);
            } catch (IllegalArgumentException _) {
                response.sendError(HttpServletResponse.SC_NOT_FOUND, "Encounter message no longer exists");
                return null;
            }
        }
        Demographic headerPatient = ChartHeaderPatient.prepare(request, response, demographicManager, login, patientNo);
        if (headerPatient == null) {
            return null;
        }
        if (message != null) {
            request.setAttribute("encounterMessage", message);
        }
        request.setAttribute("demographicNo", patientNumber);
        HttpSession session = request.getSession(false);
        request.setAttribute("canViewPhoto", session != null && selectedRoles.allows(login,
                (String) session.getAttribute("userrole"), (String) session.getAttribute("user"),
                "_newCasemgmt.photo", SecurityInfoManager.READ));
        request.setAttribute("imageMissingPlaceholderUrl", ClientImage.imageMissingPlaceholderUrl);
        ClientImage img = clientImageMgr.getClientImage(patientNo);
        if (img != null) {
            request.setAttribute("image_exists", "true");
        }
        request.setAttribute("page", EncounterLayoutViewModel.assemble(
                request, login, headerPatient, patientNumber, demographicManager,
                userPropertyDao, displayPreferences, headerAssembler, selectedRoles));
        return "casemgmt/newEncounterLayout";
    }

    /**
     * Opens the note editor for a new note, a restored draft, a requested note revision, or the
     * last unsigned note. GET opens saved notes read-only without taking a lock until first edit.
     *
     * @param request HttpServletRequest the current GET or POST request
     * @param response HttpServletResponse the response receiving any status or draft header
     * @return String literal view name, {@code forward:/CaseManagementView}, or null on error status
     * @throws Exception if loading the note or sending an error fails
     */
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    @GetOrPostMapping(value = "/CaseManagementEntry", params = "!method")
    @RequiresPrivilege("_demographic")
    public String edit(HttpServletRequest request, HttpServletResponse response) throws Exception {
        logger.debug("Edit Starts");
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        String providerNo = loggedInInfo.getLoggedInProviderNo();

        long beginning = System.currentTimeMillis();
        HttpSession session = request.getSession();
        if (session.getAttribute("userrole") == null) {
            response.sendError(HttpServletResponse.SC_FORBIDDEN);
            return null;
        }

        Long previousNoteId = null;
        String previousNote = request.getParameter("previousNoteId");
        if (previousNote != null) {
            try {
                previousNoteId = Long.valueOf(previousNote);
            } catch (NumberFormatException _) {
                response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
                return null;
            }
            if (previousNoteId < 0) {
                response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
                return null;
            }
        }

        boolean openedByLink = "GET".equals(request.getMethod()) || "HEAD".equals(request.getMethod());
        if (openedByLink) {
            previousNoteId = null;
        }
        boolean newNoteRequested = "new".equals(request.getParameter("note_edit"));
        if (openedByLink && newNoteRequested) {
            response.setHeader("Allow", "POST");
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return null;
        }

        CaseManagementEntryFormBean cform = new CaseManagementEntryFormBean();
        cform.setChain("");
        cform.setPageId(StringUtils.defaultIfEmpty(EncounterEditorDraft.page(request), UUID.randomUUID().toString()));
        request.setAttribute("change_flag", "false");
        request.setAttribute("from", "casemgmt");

        String demono = support.getDemographicNo(request);
        if (demono == null) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return "casemgmt/noDemo";
        }
        Integer demographicNo = Integer.parseInt(demono);

        String programIdString = ChartProgramContext.resolve(request);
        Integer programId = null;
        try {
            programId = Integer.parseInt(programIdString);
        } catch (Exception e) {
            logger.warn("Unable to parse encounter program identifier: {}", LogSafe.exceptionTrace(e));
        }

        support.populatePatientHeader(request, demono);

        if (!"casemgmt".equalsIgnoreCase(request.getParameter("from"))) {
            if (request.getParameter("demographicNo") == null || request.getParameter("demographicNo").isEmpty()) {
                return "casemgmt/noDemo";
            }
            request.setAttribute("from", "");
        }

        if (request.getParameter("from") != null) {
            request.setAttribute("from", CaseManagementEntrySupport.sanitizeFromParam(request.getParameter("from")));
        }

        support.prepareBillingUrl(request, demono);
        // nosemgrep: tainted-session-from-http-request, tainted-session-from-http-request-deepsemgrep -- ChartSessionKeys accepts only a digits-only patient number
        session.removeAttribute(ChartSessionKeys.lastSavedNoteText(demono));

        cform.setDemoNo(demono);
        CaseManagementNote note;
        String restoredDraft = null;
        String savedText = "";

        String nId = request.getParameter("noteId");
        int requestedNoteId = 0;
        if (StringUtils.isNotBlank(nId) && !"null".equalsIgnoreCase(nId)) {
            try {
                requestedNoteId = Integer.parseInt(nId);
            } catch (NumberFormatException invalidNoteId) {
                response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
                return null;
            }
        }
        String forceNote = request.getParameter("forceNote");
        if (forceNote == null) {
            forceNote = "false";
        }
        int openedOnNoteId = 0;
        if (requestedNoteId > 0 && !"true".equals(forceNote) && "true".equals(request.getParameter("openingNote"))) {
            CaseManagementNote named = caseManagementMgr.getNote(nId);
            if (named == null) {
                response.setStatus(HttpServletResponse.SC_NOT_FOUND);
                return null;
            }
            if (!support.authorizeEditorNoteReference(response, loggedInInfo, demono, programIdString, named)) {
                return null;
            }
            requestedNoteId = editableRevisionOf(loggedInInfo, demono, programIdString, named);
            nId = String.valueOf(requestedNoteId);
            openedOnNoteId = requestedNoteId;
        }

        logger.debug("NoteId {}", LogSafe.sanitize(nId));

        CaseManagementTmpSave tmpsavenote = draftWorthKeeping(loggedInInfo, demono, programIdString, openedOnNoteId);
        boolean mayResume = !newNoteRequested || "true".equals(request.getParameter("resumeDraft"));
        boolean opensOnDraft = tmpsavenote != null && mayResume && !"true".equals(forceNote)
                && (requestedNoteId <= 0 || Objects.equals(tmpsavenote.getNoteId(), requestedNoteId));
        CaseManagementNote newerRevision = tmpsavenote == null ? null : caseManagementMgr.getNewerRevision(tmpsavenote);
        if (newerRevision != null) {
            if (noteAccess.mayReadNotesOf(loggedInInfo, demono)) {
                publishOutdatedDraft(request, tmpsavenote);
            }
            if (opensOnDraft && mayOpenNewestRevision(loggedInInfo, demono, programIdString, newerRevision)) {
                requestedNoteId = Math.toIntExact(newerRevision.getId());
                nId = String.valueOf(requestedNoteId);
            }
            opensOnDraft = false;
        }

        if (newNoteRequested && !opensOnDraft) {
            logger.debug("NEW NOTE GENERATED");
            // nosemgrep: tainted-session-from-http-request, tainted-session-from-http-request-deepsemgrep
            request.setAttribute("newNote", "true");
            // nosemgrep: tainted-session-from-http-request, tainted-session-from-http-request-deepsemgrep
            request.setAttribute("issueStatusChanged", "false");
            request.setAttribute("newNoteIdx", request.getParameter("newNoteIdx"));

            note = makeNewNote(providerNo, demono, request);
            if (!"true".equals(request.getParameter("preserveIssueEditor")) && newerRevision == null) {
                resetTemp(providerNo, demono, programIdString);
            }
        } else if (opensOnDraft) {
            logger.debug("tempsavenote is NOT NULL");
            CaseManagementNote original = tmpsavenote.getNoteId() != null && tmpsavenote.getNoteId() > 0
                    ? caseManagementMgr.getNote(String.valueOf(tmpsavenote.getNoteId())) : null;
            if (original != null && !support.authorizeEditorNoteReference(response,
                    loggedInInfo, demono, programIdString, original)) {
                return null;
            }
            note = CaseManagementEntrySupport.restoreDraftNote(original, tmpsavenote.getNote(), providerNo, demono);
            restoredDraft = note.getNote();
            if (original != null) {
                savedText = StringUtils.defaultString(original.getNote());
            }
            if (tmpsavenote.getId() != null) {
                request.setAttribute("encounterDraftId", tmpsavenote.getId());
                response.setHeader(EncounterDraftService.DRAFT_ID_HEADER, tmpsavenote.getId().toString());
            }
            if (original == null) {
                request.setAttribute("newNote", "true");
                request.setAttribute("issueStatusChanged", "false");
                request.setAttribute("noteId", "0");
            } else {
                request.setAttribute("newNote", "false");
                request.setAttribute("noteId", String.valueOf(note.getId()));
            }
            // nosemgrep: semgrep.carlos.crlf-injection-logs -- the id is sanitized and the length is a number, not text
            logger.debug("Restored temp note id={} noteLength={}",
                    LogSafe.sanitize(String.valueOf(note.getId())),
                    note.getNote() == null ? 0 : note.getNote().length());
        } else if (requestedNoteId > 0) {
            logger.debug("Using nId {} to fetch note", LogSafe.sanitize(nId));
            // nosemgrep: tainted-session-from-http-request, tainted-session-from-http-request-deepsemgrep -- value is hardcoded literal "false", not user input
            request.setAttribute("newNote", "false");
            note = caseManagementMgr.getNote(nId);
            if (note == null) {
                response.setStatus(HttpServletResponse.SC_NOT_FOUND);
                return null;
            }
            if (!support.authorizeEditorNoteReference(response, loggedInInfo, demono, programIdString, note)) {
                return null;
            }
            if (StringUtils.isEmpty(note.getHistory())) {
                if (openedByLink) {
                    note.setHistory(note.getNote());
                } else {
                    encounterDrafts.storeFirstHistory(note);
                }
            }
        } else {
            note = getLastSaved(request, demono, providerNo);
            if (note == null) {
                // nosemgrep: tainted-session-from-http-request, tainted-session-from-http-request-deepsemgrep
                request.setAttribute("newNote", "true");
                // nosemgrep: tainted-session-from-http-request, tainted-session-from-http-request-deepsemgrep
                request.setAttribute("issueStatusChanged", "false");
                note = makeNewNote(providerNo, demono, request);
            } else {
                if (!support.authorizeEditorNoteReference(response, loggedInInfo, demono, programIdString, note)) {
                    return null;
                }
                // nosemgrep: tainted-session-from-http-request, tainted-session-from-http-request-deepsemgrep -- hardcoded literal
                request.setAttribute("newNote", "false");
            }
        }

        caseManagementMgr.getEditors(note);
        cform.setCaseNote(note);
        boolean useNewCaseMgmt = Boolean.parseBoolean((String) session.getAttribute("newCaseManagement"));
        cform.setIssueCheckList(issueCheckList(request, useNewCaseMgmt, note, providerNo, demographicNo, programId));
        cform.setSign("off");
        cform.setIncludeIssue(includeIssueSetting(note));

        logger.debug("The End of Edit {}", System.currentTimeMillis() - beginning);

        if (note.getId() != null && note.getId() > 0) {
            LogAction.addLog(loggedInInfo.getLoggedInProviderNo(), LogConst.EDIT, LogConst.CON_CME_NOTE,
                    String.valueOf(note.getId()), request.getRemoteAddr(), demono, NoteAuditData.describe(note));
        }

        String ipAddress = request.getRemoteAddr();
        CasemgmtNoteLock casemgmtNoteLock;
        Long noteId = note.getId() != null && note.getId() >= 0 ? note.getId() : 0L;
        if (openedByLink && noteId > 0) {
            casemgmtNoteLock = noteLockService.look(noteId, demographicNo, providerNo, session.getId());
        } else {
            casemgmtNoteLock = noteLockService.acquire(noteId, demographicNo, providerNo, ipAddress, session.getId());
        }
        cform.setLockPending(casemgmtNoteLock == null);

        if (previousNoteId != null && (casemgmtNoteLock.isLocked()
                || !Objects.equals(casemgmtNoteLock.getSessionId(), session.getId()))) {
            response.setStatus(HttpServletResponse.SC_CONFLICT);
            return null;
        }

        if (casemgmtNoteLock != null && casemgmtNoteLock.isLocked()) {
            note = makeNewNote(providerNo, demono, request);
            if (restoredDraft != null) {
                note.setNote(restoredDraft);
                savedText = "";
            }
            caseManagementMgr.getEditors(note);
            cform.setCaseNote(note);
            cform.setIssueCheckList(issueCheckList(request, useNewCaseMgmt, note, providerNo, demographicNo, programId));
            cform.setIncludeIssue(includeIssueSetting(note));
            // nosemgrep: tainted-session-from-http-request, tainted-session-from-http-request-deepsemgrep -- literal
            request.setAttribute("newNote", "true");
            // nosemgrep: tainted-session-from-http-request, tainted-session-from-http-request-deepsemgrep -- literal
            request.setAttribute("issueStatusChanged", "false");
            noteId = 0L;
            casemgmtNoteLock = noteLockService.acquire(noteId, demographicNo, providerNo, ipAddress, session.getId());
            // nosemgrep: tainted-session-from-http-request, tainted-session-from-http-request-deepsemgrep -- constant under digits-only patient key
            session.setAttribute(ChartSessionKeys.noteLockedElsewhere(demono), Boolean.TRUE);
        }
        if (restoredDraft != null) {
            cform.trackDraft(tmpsavenote.getId());
            cform.setRestoredDraftPending(
                    !restoredDraft.replace("\r\n", "\n").equals(savedText.replace("\r\n", "\n")));
        }
        if (previousNoteId != null && !previousNoteId.equals(noteId)) {
            noteLockService.removeForSession(providerNo, demographicNo, previousNoteId, session.getId());
        }
        request.setAttribute("noteId", note.getId() == null || note.getId() <= 0 ? "0" : note.getId().toString());

        String frmName = ChartProgramContext.formKey(request, demono);
        ClosedChartEditors.releaseUnused(session);
        synchronized (WebUtils.getSessionMutex(session)) {
            if (casemgmtNoteLock != null) {
                // nosemgrep: tainted-session-from-http-request, tainted-session-from-http-request-deepsemgrep -- publish authorized editor's cache and form together
                session.setAttribute("casemgmtNoteLock" + demono, casemgmtNoteLock);
            }
            session.setAttribute(frmName, cform);
        }

        // One-use handoff to this patient's next note list.
        setOrRemove(session, ChartSessionKeys.noteFilterHandoff("note_sort", demono),
                CaseManagementEntrySupport.sanitizeNoteSortParam(request.getParameter("note_sort")));
        setOrRemove(session, ChartSessionKeys.noteFilterHandoff("filter_roles", demono),
                CaseManagementEntrySupport.sanitizeIdFilterArray(request.getParameterValues("filter_roles")));
        setOrRemove(session, ChartSessionKeys.noteFilterHandoff("filter_provider", demono),
                CaseManagementEntrySupport.sanitizeIdFilterArray(request.getParameterValues("filter_providers")));
        setOrRemove(session, ChartSessionKeys.noteFilterHandoff("issues", demono),
                CaseManagementEntrySupport.sanitizeIdFilterArray(request.getParameterValues("issues")));

        String chain = request.getParameter("chain");
        return switch (StringUtils.trimToEmpty(chain)) {
            case "list" -> "forward:/CaseManagementView";
            case "view" -> support.publishEditor(request);
            case "issueList_ajax" -> support.publishIssueList(request, cform);
            default -> {
                if (StringUtils.isNotBlank(chain)) {
                    logger.warn("Rejected invalid chain result target");
                }
                yield "true".equalsIgnoreCase(request.getParameter("ajax"))
                        ? support.publishIssueList(request, cform)
                        : support.publishEditor(request);
            }
        };
    }

    /**
     * Restores a patient's unsaved draft by marking the restore flag in session and opening the editor.
     *
     * @param request HttpServletRequest the current GET request
     * @param response HttpServletResponse the response receiving any status or draft header
     * @return String literal view name, {@code forward:/CaseManagementView}, or null on error status
     * @throws Exception if opening the editor fails
     */
    @GetMapping(value = "/CaseManagementEntryRestoreDraft", params = "!method")
    @RequiresPrivilege("_demographic")
    public String restore(HttpServletRequest request, HttpServletResponse response) throws Exception {
        String demono = support.getDemographicNo(request);
        if (ChartSessionKeys.isPatientNumber(demono)) {
            // nosemgrep: tainted-session-from-http-request, tainted-session-from-http-request-deepsemgrep
            request.getSession().setAttribute(ChartSessionKeys.draftRestoring(demono), "true");
        }
        request.setAttribute("restore", Boolean.TRUE);
        return edit(request, response);
    }

    /**
     * Saves the full note editor form and returns the editor, issue fragment, or note list forward.
     *
     * @param request HttpServletRequest the current POST request
     * @param response HttpServletResponse the response receiving any conflict/refusal status
     * @return String literal view name, {@code forward:/CaseManagementView}, or null on refusal
     * @throws Exception if saving the note fails unexpectedly
     */
    @PostMapping(value = "/CaseManagementEntrySave", params = "!method")
    @RequiresPrivilege("_demographic")
    public String save(HttpServletRequest request, HttpServletResponse response) throws Exception {
        if (!support.requireNoteWriteAccess(request, response)
                || support.restoreEditor(request, response) == null) {
            return null;
        }
        HttpSession session = request.getSession();
        if (session == null || session.getAttribute("userrole") == null) {
            return "casemgmt/expired";
        }
        request.setAttribute("change_flag", "false");
        String demono = support.getDemographicNo(request);
        support.populatePatientHeader(request, demono);
        request.setAttribute("from", CaseManagementEntrySupport.sanitizeFromParam(request.getParameter("from")));

        String unsavedNoteText = request.getParameter("caseNote_note");
        CaseManagementEntrySupport.StagedFullNoteSave stagedSave = support.prepareFullNoteSave(request, response, null);
        CaseManagementEntrySupport.NoteSaveResult saved = stagedSave == null
                ? CaseManagementEntrySupport.NoteSaveResult.REJECTED
                : new CaseManagementNoteSaver(support).save(stagedSave, request, response, null, null);
        if (saved.noteId() < 0) {
            return support.editorAfterRejection(request, response, unsavedNoteText);
        }

        String chain = request.getParameter("chain");
        return switch (StringUtils.trimToEmpty(chain)) {
            case "list" -> "forward:/CaseManagementView";
            case "issueList_ajax" -> support.publishIssueList(request, null);
            default -> {
                if (StringUtils.isNotBlank(chain) && !"view".equals(StringUtils.trimToEmpty(chain))) {
                    logger.warn("Rejected invalid chain result target");
                }
                yield support.editorPage(request);
            }
        };
    }

    /**
     * Saves the currently open note before switching to another note in the chart.
     *
     * @param request HttpServletRequest the current POST request
     * @param response HttpServletResponse the response receiving conflict or lock-lost headers
     * @return String issue list fragment view name, expired view, or null on empty/refused request
     * @throws Exception if persisting the compact revision fails unexpectedly
     */
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    @PostMapping(value = "/CaseManagementEntrySaveBeforeSwitch", params = "!method")
    @RequiresPrivilege("_demographic")
    public String ajaxsave(HttpServletRequest request, HttpServletResponse response) throws Exception {
        if (!support.requireNoteWriteAccess(request, response)
                || support.restoreEditor(request, response) == null) {
            return null;
        }
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        String providerNo = loggedInInfo.getLoggedInProviderNo();
        HttpSession session = request.getSession();
        if (session.getAttribute("userrole") == null) {
            return "casemgmt/expired";
        }
        String noteTxt = request.getParameter("noteTxt");
        if (StringUtils.isBlank(noteTxt)) {
            return null;
        }
        String demo = support.getDemographicNo(request);

        Date dateObserve;
        try {
            dateObserve = NoteObservationDate.parse(
                    request.getParameter("obsDate"), LocaleUtils.resolveBundleLocale(request));
            if (support.rejectFutureObservationDate(request, response, dateObserve)) {
                return null;
            }
        } catch (ParseException unreadable) {
            support.rejectObservationDate(request, response);
            return null;
        }
        String noteId = request.getParameter("nId");
        Long reference = support.compactNoteReference(response, noteId);
        if (reference == null) {
            return null;
        }
        boolean newNote = reference == 0;
        String program = (String) request.getAttribute(CaseManagementEntrySupport.AUTHORIZED_NOTE_PROGRAM);
        String sessionName = ChartProgramContext.formKey(request, demo);
        // nosemgrep: tainted-session-from-http-request, tainted-session-from-http-request-deepsemgrep -- own-session editor selected by authenticated chart context
        CaseManagementEntryFormBean sessionFrm = (CaseManagementEntryFormBean) session.getAttribute(sessionName);
        CaseManagementNote selected = sessionFrm == null ? null : sessionFrm.getCaseNote();
        if (selected == null || !demo.equals(selected.getDemographic_no())) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            return null;
        }
        long selectedId = selected.getId() == null ? 0 : Math.max(0, selected.getId());
        if (selectedId != reference) {
            response.setStatus(HttpServletResponse.SC_CONFLICT);
            return null;
        }
        CasemgmtNoteLock selectedLock = encounterDrafts.editingNoteLock(request, response, demo, selectedId, false);
        if (selectedLock == null) {
            return null;
        }
        CaseManagementNote source = newNote ? null : caseManagementMgr.getNote(noteId);
        if (!newNote && (source == null || !demo.equals(source.getDemographic_no()))) {
            response.setStatus(HttpServletResponse.SC_NOT_FOUND);
            return null;
        }
        if (!newNote && caseManagementMgr.filterNotes(loggedInInfo, providerNo, List.of(source), program).isEmpty()) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            return null;
        }
        if (!newNote && !Objects.equals(selected.getProgram_no(), source.getProgram_no())) {
            response.setStatus(HttpServletResponse.SC_CONFLICT);
            return null;
        }

        List<CheckBoxBean> checklist = sessionFrm.getIssueCheckList();
        List<CheckBoxBean> checkedlist = checklist == null ? null : new ArrayList<>(checklist);
        int numIssues;
        try {
            numIssues = Integer.parseInt(request.getParameter("numIssues"));
            if (checkedlist == null || numIssues < 0 || numIssues > checkedlist.size()) {
                throw new NumberFormatException();
            }
        } catch (NumberFormatException invalidForm) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return null;
        }
        if (!CaseManagementEntrySupport.matchesRenderedIssueChecklist(request, checkedlist)) {
            response.setStatus(HttpServletResponse.SC_CONFLICT);
            return null;
        }
        CaseManagementEntrySupport.NoteTimes times = support.readNoteTimes(request, response, true);
        if (times == null) {
            return null;
        }
        Date now = new Date();
        CaseManagementNote note = newNote ? new CaseManagementNote() : source.copyForRevision();
        if (!newNote) {
            note.setId(source.getId());
        }
        note.setDemographic_no(demo);
        support.bindNoteAppointment(request, note);
        if (dateObserve != null) {
            note.setObservation_date(dateObserve);
        } else if (newNote && note.getObservation_date() == null) {
            note.setObservation_date(now);
        }
        String history = newNote ? "" : "---------History Record---------" + StringUtils.defaultString(source.getHistory());
        note.setNote(noteTxt);
        note.setHistory(noteTxt + "[[" + now + "]]" + history);
        note.setSigned(false);
        note.setSigning_provider_no("");
        note.setProviderNo(providerNo);
        Provider provider = loggedInInfo.getLoggedInProvider();
        if (provider != null) {
            note.setProvider(provider);
        }
        if (newNote) {
            note.setProgram_no(program);
            note.setReporter_program_team(
                    CaseManagementEntrySupport.resolveReporterProgramTeamId(admissionManager, program, demo));
        }

        List<CaseManagementIssue> issues = new ArrayList<>();
        int[] issuePositions = new int[numIssues];
        Set<CaseManagementIssue> selectedIssues = new LinkedHashSet<>();
        List<CheckBoxBean> stagedCheckboxes = new ArrayList<>(checkedlist);
        for (int i = 0; i < numIssues; i++) {
            CheckBoxBean original = checkedlist.get(i);
            CaseManagementIssue originalIssue = original.getIssue();
            if (originalIssue == null || !Integer.valueOf(demo).equals(originalIssue.getDemographic_no())) {
                response.setStatus(HttpServletResponse.SC_FORBIDDEN);
                return null;
            }
            boolean checked = "on".equalsIgnoreCase(request.getParameter("issue" + i));
            CaseManagementIssue issue = CaseManagementEntrySupport.copyIssueForRevision(originalIssue);
            Long row = originalIssue.getId();
            if (checked && row != null && row > 0 && support.findCaseManagementIssueById(row) == null) {
                CaseManagementIssue replacement = support.replaceDeletedIssue(
                        request, demo, original, original.getIssueDisplay(), issues);
                if (replacement != null) {
                    issue = replacement;
                } else {
                    checked = false;
                }
            }
            int existingIndex = CaseManagementEntrySupport.indexOfIssue(issues, issue);
            if (existingIndex < 0) {
                existingIndex = issues.size();
                issues.add(issue);
            } else {
                issue = issues.get(existingIndex);
            }
            issuePositions[i] = existingIndex;
            if (checked) {
                selectedIssues.add(issue);
            }
            CheckBoxBean checkbox = new CheckBoxBean();
            checkbox.setIssue(issue);
            checkbox.setChecked(checked ? "on" : "off");
            checkbox.setIssueDisplay(original.getIssueDisplay());
            checkbox.setUsed(original.isUsed());
            stagedCheckboxes.set(i, checkbox);
        }
        note.setIssues(selectedIssues);
        note.setUpdate_date(now);
        if (note.getCreate_date() == null) {
            note.setCreate_date(now);
        }
        note.setEncounter_type(request.getParameter("caseNote.encounter_type"));
        times.applyTo(note);

        CaseManagementManager.CompactSaveResult saved;
        try {
            CaseManagementNote submitted = note;
            Integer openedDraftId = support.openedDraftId(request, demo);
            saved = caseManagementMgr.saveWithOwnedNoteLock(selectedLock, support.replacingGroupNoteCopies(request,
                    selectedId, () -> openedDraftId == null
                            ? caseManagementMgr.saveCompactNoteRevision(loggedInInfo, submitted, issues, program)
                            : caseManagementMgr.saveCompactNoteRevision(loggedInInfo, submitted, issues, program,
                            openedDraftId),
                    result -> result.note().getId()), result -> result.note().getId());
        } catch (NoteLockLostException lost) {
            response.setHeader("X-Carlos-Note-Lock-Lost", "true");
            response.setStatus(HttpServletResponse.SC_CONFLICT);
            return null;
        } catch (RuntimeException error) {
            if (!CaseManagementEntrySupport.isIssuesConflict(error)) {
                throw error;
            }
            if (error instanceof PatientIssuesChangedException) {
                CaseManagementEntrySupport.markIssuesChanged(response);
            }
            response.setStatus(HttpServletResponse.SC_CONFLICT);
            return null;
        }
        note = saved.note();
        for (int i = 0; i < numIssues; i++) {
            CaseManagementIssue issue = saved.issues().get(issuePositions[i]);
            if (issue == null) {
                stagedCheckboxes.set(i, null);
            } else {
                support.showStored(request, stagedCheckboxes.get(i), issue);
            }
        }
        stagedCheckboxes.removeIf(Objects::isNull);
        CaseManagementEntrySupport.removeRepeatedIssues(stagedCheckboxes);
        caseManagementMgr.getEditors(note);
        sessionFrm.setCaseNote(note);
        sessionFrm.setIssueCheckList(stagedCheckboxes);
        selectedLock.setNoteId(note.getId());
        // nosemgrep: tainted-session-from-http-request, tainted-session-from-http-request-deepsemgrep -- own-session patient lock cache
        CasemgmtNoteLock cachedLock = (CasemgmtNoteLock) session.getAttribute("casemgmtNoteLock" + demo);
        if (cachedLock != null && Objects.equals(cachedLock.getId(), selectedLock.getId())) {
            cachedLock.setNoteId(note.getId());
        }
        CaseManagementEntrySupport.publishCommittedEditor(session, sessionName, sessionFrm, sessionFrm);
        CaseManagementEntryFormBean newform = new CaseManagementEntryFormBean();
        newform.setCaseNote(note);
        newform.setIssueCheckList(stagedCheckboxes);
        request.setAttribute("caseManagementEntryForm", newform);
        request.setAttribute("newNote", "false");
        request.setAttribute("ajaxsave", note.getId());
        request.setAttribute("origNoteId", noteId);
        request.setAttribute("noteTxt", noteTxt);
        LogAction.addLog(providerNo, newNote ? LogConst.ADD : LogConst.UPDATE, LogConst.CON_CME_NOTE,
                String.valueOf(note.getId()), request.getRemoteAddr(), demo, NoteAuditData.describe(note));
        return support.publishIssueList(request, newform);
    }

    /**
     * Saves the full note editor form, releases its lock, and closes or redirects to billing/list.
     *
     * @param request HttpServletRequest the current POST request
     * @param response HttpServletResponse the response receiving redirect or refusal status
     * @return String close view, error close view, expired view, or null after redirect/refusal
     * @throws Exception if saving the note or redirecting fails
     */
    @PostMapping(value = "/CaseManagementEntrySaveAndExit", params = "!method")
    @RequiresPrivilege("_demographic")
    public String saveAndExit(HttpServletRequest request, HttpServletResponse response) throws Exception {
        if (!support.requireNoteWriteAccess(request, response)
                || support.restoreEditor(request, response) == null) {
            return null;
        }
        logger.debug("saveandexit");

        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        String providerNo = loggedInInfo.getLoggedInProviderNo();
        HttpSession session = request.getSession();
        String demoNo = support.getDemographicNo(request);
        if (session.getAttribute("userrole") == null) {
            return "casemgmt/expired";
        }
        request.setAttribute("change_flag", "false");

        String unsavedNoteText = request.getParameter("caseNote_note");
        FormSubmissionGuard.Attempt attempt = FormSubmissionGuard.attempt(session,
                request.getParameter(FormSubmissionGuard.PARAMETER), FormSubmissionGuard.Scope.CHART_NOTE_EXIT,
                demoNo, FormSubmissionGuard.DEFAULT_WAIT_MILLIS);
        CaseManagementEntrySupport.NoteSaveResult repeated = answerRepeatedExit(request, response, attempt,
                unsavedNoteText);
        if (repeated != null) {
            return repeated.noteId() < 0
                    ? support.rejectedFullFormSave(request, response, unsavedNoteText)
                    : leaveSavedChart(request, response, demoNo, repeated.savedNote());
        }
        try (FormSubmissionGuard.Claim claim = attempt.claim()) {
            return saveNoteAndExit(request, response, claim, session, providerNo, demoNo, unsavedNoteText);
        }
    }

    /**
     * Discards an active draft associated with the editor when present and closes the window.
     *
     * @param request HttpServletRequest the current POST request
     * @param response HttpServletResponse the response receiving any refusal status
     * @return String close view, expired view, or null on invalid draft or refused access
     */
    @PostMapping(value = "/CaseManagementEntryDiscardDraft", params = "!method")
    @RequiresPrivilege("_demographic")
    public String cancel(HttpServletRequest request, HttpServletResponse response) {
        LoggedInInfo loggedInInfo = support.requireLoggedInInfo(request);
        String providerNo = loggedInInfo.getLoggedInProviderNo();
        HttpSession session = request.getSession();
        if (session.getAttribute("userrole") == null) {
            return "casemgmt/expired";
        }
        String programNo = ChartProgramContext.resolve(request);
        String demo = support.getDemographicNo(request);
        String draftId = request.getParameter("encounterDraftId");

        try {
            logger.debug("CANCEL P:{} D:{} PROG:{}", LogSafe.sanitize(providerNo),
                    LogSafe.sanitize(demo), LogSafe.sanitize(programNo));
            if (StringUtils.isBlank(draftId) && StringUtils.isNotBlank(demo)) {
                Integer unheardOf = support.openedDraftId(request, demo);
                if (unheardOf != null && unheardOf > 0) {
                    draftId = unheardOf.toString();
                }
            }
            if (StringUtils.isNotBlank(draftId)) {
                if (!support.requireNoteWriteAccess(request, response)) {
                    return null;
                }
                if (Integer.parseInt(draftId) <= 0) {
                    throw new NumberFormatException("Invalid draft identifier");
                }
                String patient = (String) request.getAttribute("casemgmt_DemoNo");
                int requestedDraft = support.openedDraftId(request, patient);
                CaseManagementEntryFormBean editor = (CaseManagementEntryFormBean) session.getAttribute(
                        ChartProgramContext.formKey(request, patient));
                caseManagementMgr.discardTmpSave(providerNo, patient,
                        (String) request.getAttribute(CaseManagementEntrySupport.AUTHORIZED_NOTE_PROGRAM),
                        requestedDraft);
                if (editor != null) {
                    editor.forgetDraft(requestedDraft);
                }
            }
        } catch (NumberFormatException invalidDraft) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return null;
        } catch (Exception e) {
            logger.warn("Discard draft failed: {}", LogSafe.exceptionTrace(e));
        }
        return "casemgmt/close";
    }

    /**
     * Saves the selected chart draft while its note lease is still owned.
     *
     * @param request HttpServletRequest the current POST request
     * @param response HttpServletResponse the response receiving status 200, 409, or 500
     */
    @PostMapping(value = "/CaseManagementEntrySaveDraft", params = "!method")
    @RequiresPrivilege("_demographic")
    public void autosave(HttpServletRequest request, HttpServletResponse response) {
        if (support.restoreEditor(request, response) == null) {
            return;
        }
        logger.debug("autosave");
        var writer = encounterDrafts.authorizedDraftWriter(request, response);
        if (writer == null) {
            return;
        }
        String note = request.getParameter("note");
        try {
            if (!writer.test(note)) {
                return;
            }
        } catch (RuntimeException failure) {
            logger.warn("Encounter autosave failed: {}", LogSafe.exceptionTrace(failure));
            response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
            return;
        }
        response.setStatus(HttpServletResponse.SC_OK);
    }

    /**
     * Releases session state held by one patient's chart editor without rendering a view.
     *
     * @param request HttpServletRequest the current POST request
     * @param response HttpServletResponse the HTTP response
     */
    @PostMapping(value = "/CaseManagementEntryReleaseEditor", params = "!method")
    @RequiresPrivilege("_demographic")
    public void cleanup(HttpServletRequest request, HttpServletResponse response) {
        clearPatientChartSession(request);
    }

    /**
     * Saves a CPP item note revision while holding the open chart's encounter note lock.
     *
     * @param request HttpServletRequest the current POST request
     * @param response HttpServletResponse the response receiving headers, status, or text/plain note ID
     * @return String error close view, redirect to the note list, or null when written/refused
     * @throws Exception if persisting the CPP revision fails unexpectedly
     */
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    @PostMapping(value = "/CaseManagementEntryIssueNoteSave", params = "!method")
    @RequiresPrivilege("_demographic")
    public String issueNoteSave(HttpServletRequest request, HttpServletResponse response) throws Exception {
        if (!support.requireNoteWriteAccess(request, response)
                || support.restoreEditor(request, response) == null) {
            return null;
        }
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        String providerNo = loggedInInfo.getLoggedInProviderNo();

        String strNote = StringUtils.trimToNull(request.getParameter("value"));
        String appointmentNo = request.getParameter("appointmentNo");
        HttpSession session = request.getSession();

        String[] extNames = {"startdate", "resolutiondate", "proceduredate", "ageatonset", "problemstatus",
                "treatment", "exposuredetail", "relationship", "lifestage", "hidecpp", "problemdescription",
                "procedure"};
        String[] extKeys = {CaseManagementNoteExt.STARTDATE, CaseManagementNoteExt.RESOLUTIONDATE,
                CaseManagementNoteExt.PROCEDUREDATE, CaseManagementNoteExt.AGEATONSET,
                CaseManagementNoteExt.PROBLEMSTATUS, CaseManagementNoteExt.TREATMENT,
                CaseManagementNoteExt.EXPOSUREDETAIL, CaseManagementNoteExt.RELATIONSHIP,
                CaseManagementNoteExt.LIFESTAGE, CaseManagementNoteExt.HIDECPP,
                CaseManagementNoteExt.PROBLEMDESC, CaseManagementNoteExt.PROCEDURE};

        if (strNote == null || strNote.isEmpty()) {
            return null;
        }
        String userName = loggedInInfo.getLoggedInProvider().getFullName();
        String demo = support.getDemographicNo(request);

        CasemgmtNoteLock chartLock = noteLockService.heldNoteLock(request, demo);
        if (chartLock == null) {
            logger.debug("issueNoteSave rejected: no valid lock for demographic {}", LogSafe.sanitize(demo));
            return "casemgmt/closeWithError";
        }

        for (int i = 0; i <= 2; i++) {
            String typed = request.getParameter(extNames[i]);
            if (StringUtils.isBlank(typed) || partialFullDate(typed) != null) {
                continue;
            }
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            response.setHeader("X-Carlos-Cpp-Date-Field", extNames[i]);
            return null;
        }

        String reloadUrl = request.getParameter("reloadUrl");
        boolean leadsToList = !"none".equals(request.getParameter("forward"));
        if (reloadUrl == null
                || (leadsToList && !reloadUrl.chars().allMatch(c -> c > ' ' && c < 0x7F && c != '#'))) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return null;
        }

        String noteId = request.getParameter("noteId");
        String newPosition = request.getParameter("position");
        if (noteId == null || !noteId.matches("[0-9]{0,18}")
                || newPosition == null || !newPosition.matches("-?[0-9]{1,9}")) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return null;
        }
        boolean issueChange = "true".equals(request.getParameter("issueChange"));
        String archived = request.getParameter("archived");
        int newPos = Integer.parseInt(newPosition);

        CaseManagementNote note;
        boolean newNote = false;
        if (noteId.isEmpty()) {
            noteId = "0";
        }

        if ("0".equals(noteId)) {
            note = new CaseManagementNote();
            note.setDemographic_no(demo);
            newNote = true;
        } else {
            note = caseManagementMgr.getNote(noteId);
            if (note == null || !Objects.equals(demo, note.getDemographic_no())) {
                throw new SecurityException("CPP note save references a note outside this patient chart");
            }
            String program = (String) request.getAttribute(CaseManagementEntrySupport.AUTHORIZED_NOTE_PROGRAM);
            if (!encounterDrafts.canReadAutosaveNote(loggedInInfo, demo, program, note)) {
                throw new SecurityException("Clinical note access denied");
            }
            boolean extChanged = false;
            List<CaseManagementNoteExt> cmeList = caseManagementNoteExtDao.getExtByNote(Long.valueOf(noteId));
            extNames:
            for (int i = 0; i < extNames.length; i++) {
                boolean extKeyMatched = false;
                String submitted = request.getParameter(extNames[i]);
                if (i <= 2) {
                    submitted = StringUtils.trim(submitted);
                }
                String comparableDate = i <= 2 ? partialFullDate(submitted) : null;
                String comparableValue = i <= 2 && filled(submitted) ? partialDateFormat(submitted) : submitted;
                if (i <= 2 && comparableValue == null) continue;
                for (CaseManagementNoteExt cme : cmeList) {
                    if (!cme.getKeyVal().equals(extKeys[i])) {
                        continue;
                    }
                    if (i <= 2 && !nullEmptyEqual(cme.getDateValueStr(), comparableDate)) {
                        extChanged = true;
                        break extNames;
                    }
                    if (!nullEmptyEqual(cme.getValue(), comparableValue)) {
                        extChanged = true;
                        break extNames;
                    }
                    extKeyMatched = true;
                }
                if (filled(submitted) && !extKeyMatched) {
                    extChanged = true;
                    break extNames;
                }
            }

            if (strNote.equals(note.getNote()) && !issueChange && !extChanged
                    && newPos == note.getPosition() && (archived == null || archived.equalsIgnoreCase("false"))) {
                return null;
            }
            CaseManagementNote draft = note.copyForRevision();
            draft.setId(note.getId());
            note = draft;
        }
        note.setNote(strNote);
        note.setProviderNo(providerNo);
        note.setSigning_provider_no(providerNo);
        note.setSigned(true);
        note.setProvider(loggedInInfo.getLoggedInProvider());
        note.setArchived(archived != null && !archived.equalsIgnoreCase("false"));

        String programId = (String) request.getAttribute(CaseManagementEntrySupport.AUTHORIZED_NOTE_PROGRAM);
        note.setProgram_no(programId);

        if (CarlosProperties.getInstance().isProgramsEnabled()) {
            String role;
            try {
                role = String.valueOf(programManager.getProgramProvider(note.getProviderNo(), note.getProgram_no())
                        .getRole().getId());
            } catch (Exception e) {
                logger.error("Error resolving program provider role: {}", LogSafe.exceptionTrace(e));
                role = "0";
            }
            note.setReporter_caisi_role(role);
            note.setReporter_program_team(CaseManagementEntrySupport.resolveReporterProgramTeamId(
                    admissionManager, note.getProgram_no(), note.getDemographic_no()));
        } else {
            note.setReporter_caisi_role("0");
            note.setReporter_program_team("0");
        }
        note.setAppointmentNo(CaseManagementEntrySupport.resolveNoteAppointmentNo(
                note, appointmentNo, null, id -> appointmentDao.find(id)));

        String sessionFrmName = ChartProgramContext.formKey(request, demo);
        // nosemgrep: tainted-session-from-http-request, tainted-session-from-http-request-deepsemgrep -- FP (CWE-501): read of own-session form bean keyed by validated demographic scope
        CaseManagementEntryFormBean sessionFrm = (CaseManagementEntryFormBean) session.getAttribute(sessionFrmName);
        if (sessionFrm == null) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return null;
        }
        Set<CaseManagementIssue> issueSet = new HashSet<>();
        Set<CaseManagementNote> noteSet = new HashSet<>();
        String[] issueIds = request.getParameterValues("issue_id");
        List<CheckBoxBean> existingCaseIssueList = sessionFrm.getIssueCheckList();
        ArrayList<CheckBoxBean> caseIssueList = new ArrayList<>();
        if (existingCaseIssueList != null) {
            caseIssueList.addAll(existingCaseIssueList);
        }

        Set<CaseManagementIssue> noteIssues = note.getIssues();
        Iterator<CaseManagementIssue> iter = noteIssues.iterator();
        StringBuilder issueNames = new StringBuilder();

        String[] params = reloadUrl.split("&");
        String cppStrIssue = "";
        for (String param : params) {
            String[] keyVal = param.split("=", 2);
            if (keyVal[0].equalsIgnoreCase("issue_code")) {
                if (keyVal.length < 2 || keyVal[1].isEmpty()) {
                    response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
                    return null;
                }
                cppStrIssue = keyVal[1];
                break;
            }
        }

        boolean removed = false;
        ResourceBundle props = ResourceBundle.getBundle("oscarResources");
        if (issueIds == null) {
            while (iter.hasNext()) {
                CaseManagementIssue cIssue = iter.next();
                issueNames.append(cIssue.getIssue().getDescription()).append('\n');
            }
            strNote = CaseManagementEntrySupport.appendRemovedIssueMessage(
                    strNote, request.getLocale(), props, issueNames);
            note.setNote(strNote);
            removed = true;
        } else {
            while (iter.hasNext()) {
                CaseManagementIssue cIssue = iter.next();
                boolean issueExists = false;
                for (String submittedId : issueIds) {
                    if (Long.parseLong(submittedId) == cIssue.getIssue_id()) {
                        issueExists = true;
                        break;
                    }
                }
                if (!issueExists) {
                    issueNames.append(cIssue.getIssue().getDescription()).append('\n');
                    if (cIssue.getIssue().getCode().equalsIgnoreCase(cppStrIssue)) {
                        removed = true;
                    }
                }
            }
            if (issueNames.length() > 0) {
                strNote = CaseManagementEntrySupport.appendRemovedIssueMessage(
                        strNote, request.getLocale(), props, issueNames);
                note.setNote(strNote);
            }
            for (String submittedId : issueIds) {
                CaseManagementIssue cIssue = caseManagementMgr.getIssueById(demo, submittedId);
                if (cIssue == null) {
                    Issue issue = caseManagementMgr.getIssue(submittedId);
                    cIssue = CaseManagementEntrySupport.prepareCaseIssue(demo, issue, Integer.parseInt(programId));
                    cIssue.setNotes(noteSet);
                    CheckBoxBean checkbox = new CheckBoxBean();
                    checkbox.setIssue(cIssue);
                    checkbox.setChecked("off");
                    checkbox.setUsed(true);
                    caseIssueList.add(checkbox);
                }
                issueSet.add(cIssue);
            }
        }
        note.setIssues(issueSet);

        List<Issue> cppIssue = caseManagementMgr.getIssueInfoByCode(providerNo, cppStrIssue);
        List<CaseManagementNote> curCPPNotes = new ArrayList<>();
        if (!cppIssue.isEmpty()) {
            curCPPNotes = caseManagementMgr.getActiveNotes(demo, new String[]{String.valueOf(cppIssue.get(0).getId())});
        }

        Map<Long, Integer> notePositions = new HashMap<>();
        long nId = Long.parseLong(noteId);
        int numNotes = curCPPNotes.size();
        for (int idx = 1; idx < curCPPNotes.size(); idx++) {
            CaseManagementNote curNote = curCPPNotes.get(idx);
            if (curNote.getPosition() == 0) {
                if (curNote.getId() == nId) {
                    note.setPosition(idx);
                } else {
                    notePositions.put(curNote.getId(), idx);
                }
            }
        }

        if (removed || note.isArchived()) {
            int position = note.getPosition();
            for (CaseManagementNote c : curCPPNotes) {
                int currentPosition = notePositions.getOrDefault(c.getId(), c.getPosition());
                if (c.getId() != nId && position < currentPosition) {
                    notePositions.put(c.getId(), currentPosition - 1);
                }
            }
        } else if ((newPos != note.getPosition() && !(newPos == numNotes && note.getPosition() == (numNotes - 1)))
                || newNote) {
            for (CaseManagementNote c : curCPPNotes) {
                int currentPosition = notePositions.getOrDefault(c.getId(), c.getPosition());
                if (c.getId() != nId) {
                    if (currentPosition >= newPos
                            && (newNote || (newPos < note.getPosition() && currentPosition < note.getPosition()))) {
                        notePositions.put(c.getId(), currentPosition + 1);
                    } else if (!newNote && newPos > note.getPosition()
                            && currentPosition <= newPos && currentPosition > note.getPosition()) {
                        notePositions.put(c.getId(), currentPosition - 1);
                    }
                }
            }
            if (newPos == numNotes && !newNote) {
                --newPos;
            }
            note.setPosition(newPos);
        }

        for (CaseManagementNote sibling : curCPPNotes) {
            if (notePositions.containsKey(sibling.getId())
                    && !encounterDrafts.canReadAutosaveNote(loggedInInfo, demo, programId, sibling)) {
                throw new SecurityException("Clinical note access denied");
            }
        }

        int revision = note.getRevision() != null ? Integer.parseInt(note.getRevision()) + 1 : 1;
        note.setRevision(String.valueOf(revision));
        Date now = new Date();
        if (newNote && note.getObservation_date() == null) {
            note.setObservation_date(now);
        }
        note.setUpdate_date(now);
        if (note.getCreate_date() == null) {
            note.setCreate_date(now);
        }

        // nosemgrep: tainted-session-from-http-request, tainted-session-from-http-request-deepsemgrep -- ChartSessionKeys accepts only a digits-only patient number
        String lastSavedNoteString = (String) session.getAttribute(ChartSessionKeys.lastSavedNoteText(demo));
        List<CaseManagementNoteExt> submittedExtensions = readSubmittedCppExtensions(request, extNames, extKeys);
        String savedStr;
        try {
            CaseManagementNote submitted = note;
            var savedRevision = support.saveWhileHoldingNoteLock(chartLock,
                    () -> caseManagementMgr.saveCppNoteRevision(submitted, userName, lastSavedNoteString,
                            notePositions, submittedExtensions));
            note = savedRevision.note();
            savedStr = savedRevision.legacyChartText();
        } catch (NoteLockLostException lost) {
            return "casemgmt/closeWithError";
        } catch (RuntimeException e) {
            if (!StaleNoteRevisionException.isConflict(e)) {
                throw e;
            }
            response.setStatus(HttpServletResponse.SC_CONFLICT);
            return null;
        }
        if (issueIds != null) {
            bindSavedCppIssues(caseIssueList, note.getIssues());
            sessionFrm.setIssueCheckList(caseIssueList);
        }
        // nosemgrep: tainted-session-from-http-request, tainted-session-from-http-request-deepsemgrep
        BoundedSessionAttributes.put(session, "savedNoteText", ChartSessionKeys.lastSavedNoteText(demo), savedStr);
        caseManagementMgr.getEditors(note);

        String logAction = newNote ? LogConst.ADD : (note.isArchived() ? LogConst.ARCHIVE : LogConst.UPDATE);
        LogAction.addLog(providerNo, logAction, LogConst.CON_CME_NOTE, String.valueOf(note.getId()),
                request.getRemoteAddr(), demo, NoteAuditData.describe(note));

        if (!leadsToList) {
            response.setContentType("text/plain");
            response.setCharacterEncoding("UTF-8");
            // nosemgrep: java.lang.security.audit.xss.no-direct-response-writer.no-direct-response-writer -- text/plain response writing numeric note id
            response.getWriter().println(note.getId());
            return null;
        }
        return "redirect:/CaseManagementViewListNotes?" + reloadUrl;
    }

    /**
     * Deletes the provider's temporary autosave draft for the specified patient and program.
     *
     * @param providerNo String provider number
     * @param demoNo String demographic number
     * @param programId String program identifier
     */
    public void resetTemp(String providerNo, String demoNo, String programId) {
        try {
            caseManagementMgr.deleteTmpSave(providerNo, demoNo, programId);
        } catch (Exception e) {
            logger.warn("Failed to reset temporary note draft: {}", LogSafe.exceptionTrace(e));
        }
    }

    /**
     * Returns the last unsigned saved note for the given patient and provider in the current program.
     *
     * @param request HttpServletRequest the current request
     * @param demono String patient demographic number
     * @param providerNo String provider number
     * @return CaseManagementNote the last unsigned note, or null if none exists
     */
    public CaseManagementNote getLastSaved(HttpServletRequest request, String demono, String providerNo) {
        HttpSession session = request.getSession();
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        String programId = ChartProgramContext.resolve(request);
        if (programId == null) {
            programId = new EctProgram(session).getProgram(loggedInInfo.getLoggedInProviderNo());
        }
        return caseManagementMgr.getLastSaved(programId, demono, providerNo);
    }

    /**
     * Populates a new note's encounter header text and type from the request or appointment.
     *
     * @param request HttpServletRequest the current request
     * @param note CaseManagementNote the note being initialized
     */
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    protected void insertReason(HttpServletRequest request, CaseManagementNote note) {
        String apptDate = request.getParameter("appointmentDate");
        String reason = request.getParameter("reason");
        String appointmentNo = request.getParameter("appointmentNo");
        if (appointmentNo != null && !appointmentNo.isEmpty() && !"null".equals(appointmentNo)) {
            Appointment appt = appointmentDao.find(Integer.parseInt(appointmentNo));
            if (appt != null) {
                reason = appt.getReason();
            }
        }
        if (reason == null) {
            reason = "";
        }
        String encounterText;
        if (apptDate == null || apptDate.isEmpty() || apptDate.equalsIgnoreCase("null")) {
            encounterText = "\n[" + UtilDateUtilities.DateToString(new Date(), "dd-MMM-yyyy", request.getLocale())
                    + " .: " + reason + "] \n";
        } else {
            apptDate = convertDateFmt(apptDate, request);
            encounterText = "\n[" + apptDate + " .: " + reason + "]\n";
        }
        note.setNote(encounterText);
        String encType = request.getParameter("encType");
        note.setEncounter_type(StringUtils.isEmpty(encType) ? "" : encType);
    }

    /**
     * Converts a {@code yyyy-MM-dd} date string to {@code dd-MMM-yyyy} using the request locale.
     *
     * @param strOldDate String the input date string
     * @param request HttpServletRequest the current request providing locale
     * @return String the formatted date, or empty string on missing/unparseable input
     */
    protected String convertDateFmt(String strOldDate, HttpServletRequest request) {
        String strNewDate = "";
        if (strOldDate != null && !strOldDate.isEmpty()) {
            try {
                Date tempDate = CachedDateFormats.parse(
                        strOldDate, CaseManagementEntrySupport.YYYY_MM_DD_PATTERN, request.getLocale());
                strNewDate = CachedDateFormats.format(
                        tempDate, CaseManagementEntrySupport.DD_MMM_YYYY_PATTERN, request.getLocale());
            } catch (ParseException ex) {
                logger.error("Error converting date format: {}", LogSafe.exceptionTrace(ex));
            }
        }
        return strNewDate;
    }

    private CaseManagementNote makeNewNote(String providerNo, String demographicNo, HttpServletRequest request) {
        CaseManagementNote note = new CaseManagementNote();
        note.setProviderNo(providerNo);
        Provider prov = new Provider();
        prov.setProviderNo(providerNo);
        note.setProvider(prov);
        note.setDemographic_no(demographicNo);

        if (!CarlosProperties.getInstance().isPropertyActive("encounter.empty_new_note")) {
            insertReason(request, note);
        } else {
            note.setNote("");
            note.setEncounter_type("");
        }
        EctSessionBean bean = EncounterPatientContext.findEncounter(request, demographicNo);
        String encType = request.getParameter("encType");
        if (StringUtils.isEmpty(encType)) {
            note.setEncounter_type("");
        } else {
            note.setEncounter_type(encType);
        }
        if (StringUtils.isBlank(encType) && bean != null && StringUtils.isNotBlank(bean.encType)) {
            note.setEncounter_type(bean.encType);
        }
        return note;
    }

    private boolean mayOpenNewestRevision(LoggedInInfo login, String patient, String program,
                                          CaseManagementNote newest) {
        return (newest.isSigned() || Objects.equals(login.getLoggedInProviderNo(), newest.getProviderNo()))
                && noteAccess.mayRead(login, patient, program, newest);
    }

    private int editableRevisionOf(LoggedInInfo login, String patient, String program, CaseManagementNote note) {
        CaseManagementNote newest = StringUtils.isBlank(note.getUuid()) ? null
                : caseManagementMgr.getMostRecentNote(note.getUuid());
        if (newest == null || Objects.equals(newest.getId(), note.getId())) {
            return Math.toIntExact(note.getId());
        }
        return mayOpenNewestRevision(login, patient, program, newest) ? Math.toIntExact(newest.getId()) : 0;
    }

    private CaseManagementTmpSave draftWorthKeeping(LoggedInInfo login, String patient, String program,
                                                    int openedOnNoteId) {
        String provider = login.getLoggedInProviderNo();
        CaseManagementTmpSave draft = firstDraft(provider, patient, program, openedOnNoteId);
        while (draft != null && draft.getId() != null) {
            CaseManagementNote newest = caseManagementMgr.getNewerRevision(draft);
            if (newest == null || !noteAccess.mayReadNotesOf(login, patient)
                    || hasUnsavedText(login, patient, program, draft, newest)) {
                return draft;
            }
            caseManagementMgr.discardTmpSave(provider, patient, program, draft.getId());
            CaseManagementTmpSave next = firstDraft(provider, patient, program, openedOnNoteId);
            if (next != null && draft.getId().equals(next.getId())) {
                return null;
            }
            draft = next;
        }
        return draft;
    }

    private CaseManagementTmpSave firstDraft(String provider, String patient, String program, int openedOnNoteId) {
        CaseManagementTmpSave own = openedOnNoteId <= 0 ? null
                : caseManagementMgr.getTmpSaveOfNote(provider, patient, program, openedOnNoteId);
        return own != null ? own : caseManagementMgr.getTmpSave(provider, patient, program);
    }

    private boolean hasUnsavedText(LoggedInInfo login, String patient, String program,
                                   CaseManagementTmpSave draft, CaseManagementNote newest) {
        String text = CaseManagementEntrySupport.comparableNoteText(draft.getNote());
        return !text.isEmpty() && !(text.equals(CaseManagementEntrySupport.comparableNoteText(newest.getNote()))
                && noteAccess.mayRead(login, patient, program, newest));
    }

    private void publishOutdatedDraft(HttpServletRequest request, CaseManagementTmpSave draft) {
        if (draft.getId() == null) {
            return;
        }
        request.setAttribute("outdatedDraftId", draft.getId());
        request.setAttribute("outdatedDraftText", draft.getNote());
    }

    private void setOrRemove(HttpSession session, String key, String value) {
        if (value != null) {
            // nosemgrep: tainted-session-from-http-request, tainted-session-from-http-request-deepsemgrep
            session.setAttribute(key, value);
        }
    }

    private void setOrRemove(HttpSession session, String key, String[] values) {
        if (values == null) {
            return;
        }
        if (values.length > 0) {
            // nosemgrep: tainted-session-from-http-request, tainted-session-from-http-request-deepsemgrep
            session.setAttribute(key, values);
        } else {
            session.removeAttribute(key);
        }
    }

    private List<CheckBoxBean> issueCheckList(HttpServletRequest request, boolean useNewCaseMgmt,
                                              CaseManagementNote note, String providerNo,
                                              Integer demographicNo, Integer programId) {
        ArrayList<CheckBoxBean> checkedList = new ArrayList<>();
        issueListLoader.addLocalIssues(LoggedInInfo.getLoggedInInfoFromSession(request), providerNo, checkedList,
                demographicNo, false, programId);
        if (useNewCaseMgmt) {
            CaseManagementIssueListLoader.sortIssuesByOrderId(checkedList);
            for (CaseManagementIssue cmi : note.getIssues()) {
                CaseManagementEntrySupport.setChecked(checkedList, cmi.getId().intValue());
            }
        } else {
            for (CaseManagementIssue cmi : note.getIssues()) {
                setCheckedOldCme(checkedList, cmi);
            }
        }
        return checkedList;
    }

    private static String includeIssueSetting(CaseManagementNote note) {
        return note.isIncludeissue() ? "on" : "off";
    }

    private static void setCheckedOldCme(List<CheckBoxBean> checkedList, CaseManagementIssue cmi) {
        for (CheckBoxBean cbb : checkedList) {
            if (cbb.getIssue().getIssue_id() == cmi.getIssue_id()) {
                cbb.setChecked("on");
                return;
            }
        }
    }

    private static void bindSavedCppIssues(List<CheckBoxBean> checkboxes, Set<CaseManagementIssue> savedIssues) {
        Map<Long, CaseManagementIssue> savedByIssue = new HashMap<>();
        for (CaseManagementIssue issue : savedIssues) {
            savedByIssue.put(issue.getIssue_id(), issue);
        }
        for (CheckBoxBean checkbox : checkboxes) {
            if (checkbox.getIssue().getId() != null) {
                continue;
            }
            CaseManagementIssue saved = savedByIssue.get(checkbox.getIssue().getIssue_id());
            if (saved != null) {
                checkbox.setIssue(saved);
            }
        }
    }

    private List<CaseManagementNoteExt> readSubmittedCppExtensions(HttpServletRequest request,
                                                                   String[] names, String[] keys) {
        List<CaseManagementNoteExt> submitted = new ArrayList<>();
        for (int i = 0; i < names.length; i++) {
            String value = request.getParameter(names[i]);
            if (value == null) {
                continue;
            }
            CaseManagementNoteExt extension = new CaseManagementNoteExt();
            extension.setKeyVal(keys[i]);
            boolean dateField = i <= 2;
            if (!dateField) {
                extension.setValue(value);
            }
            if (!dateField || writePartialDate(value, extension)) {
                submitted.add(extension);
            }
        }
        return submitted;
    }

    private CaseManagementEntrySupport.NoteSaveResult answerRepeatedExit(HttpServletRequest request,
                                                                         HttpServletResponse response,
                                                                         FormSubmissionGuard.Attempt attempt,
                                                                         String unsavedNoteText) {
        FormSubmissionGuard.Verdict reason = attempt.verdict();
        if (reason == FormSubmissionGuard.Verdict.ALREADY_SAVED) {
            ChartNoteSubmission saved = ChartNoteSubmission.parse(attempt.result());
            if (!saved.isFromEditorOf(request)) {
                return null;
            }
            CaseManagementNote stored = saved.isRepeatedBy(request)
                    ? caseManagementMgr.getNote(saved.noteId()) : null;
            if (stored != null) {
                return new CaseManagementEntrySupport.NoteSaveResult(stored.getId(), stored);
            }
            reason = FormSubmissionGuard.Verdict.UNCONFIRMED;
        } else if (reason != FormSubmissionGuard.Verdict.IN_PROGRESS
                && reason != FormSubmissionGuard.Verdict.UNCONFIRMED) {
            return null;
        }
        FormSubmissionGuard.refuse(request, response, reason);
        return CaseManagementEntrySupport.NoteSaveResult.REJECTED;
    }

    private String saveNoteAndExit(HttpServletRequest request, HttpServletResponse response,
                                   FormSubmissionGuard.Claim claim, HttpSession session,
                                   String providerNo, String demoNo, String unsavedNoteText) throws Exception {
        CaseManagementEntrySupport.StagedFullNoteSave stagedSave = support.prepareFullNoteSave(request, response, null);
        CaseManagementEntrySupport.NoteSaveResult saved = stagedSave == null
                ? CaseManagementEntrySupport.NoteSaveResult.REJECTED
                : new CaseManagementNoteSaver(support).save(stagedSave, request, response, null, claim);
        if (saved.noteId() < 0) {
            return support.rejectedFullFormSave(request, response, unsavedNoteText);
        }
        // nosemgrep: tainted-session-from-http-request, tainted-session-from-http-request-deepsemgrep -- own-session patient lock cache
        CasemgmtNoteLock cached = (CasemgmtNoteLock) session.getAttribute("casemgmtNoteLock" + demoNo);
        if (cached != null && Objects.equals(cached.getNoteId(), saved.noteId())) {
            NoteLockService.removeCachedNoteLockIfCurrent(session, "casemgmtNoteLock" + demoNo, cached);
        }
        noteLockService.removeForSession(providerNo, Integer.parseInt(demoNo), saved.noteId(), session.getId());
        if (request.getAttribute("DateError") != null) {
            return "casemgmt/closeWithError";
        }
        return leaveSavedChart(request, response, demoNo, saved.savedNote());
    }

    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    private String leaveSavedChart(HttpServletRequest request, HttpServletResponse response,
                                   String demoNo, CaseManagementNote savedNote) throws IOException {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        String providerNo = loggedInInfo.getLoggedInProviderNo();
        HttpSession session = request.getSession();
        if ("true".equals(request.getParameter("releaseEditor"))) {
            ClosedChartEditors.release(session, ChartProgramContext.formKey(request, demoNo),
                    EncounterEditorDraft.page(request));
        }

        String toBill = request.getParameter("toBill");
        if (toBill != null && toBill.equalsIgnoreCase("true")) {
            String region = request.getParameter("billRegion");
            Integer noteApptNo = savedNote != null ? savedNote.getAppointmentNo() : null;
            String appointmentNo = (noteApptNo != null && noteApptNo > 0)
                    ? String.valueOf(noteApptNo) : request.getParameter("appointmentNo");
            String date = request.getParameter("appointmentDate");
            String startTime = request.getParameter("start_time");
            String apptProvider = request.getParameter("apptProvider");
            if (apptProvider == null || apptProvider.isEmpty() || "none".equals(apptProvider)) {
                apptProvider = providerNo;
            }
            String providerview = loggedInInfo.getLoggedInProviderNo();
            String defaultView = CarlosProperties.getInstance().getProperty("default_view", "");

            Set<CaseManagementIssue> setIssues = savedNote != null && savedNote.getIssues() != null
                    ? savedNote.getIssues() : Set.of();
            StringBuilder dxCodes = new StringBuilder();
            int dxNum = 0;
            for (CaseManagementIssue cIssue : setIssues) {
                dxCodes.append("&dxCode");
                String strDxCode = String.valueOf(cIssue.getIssue().getCode());
                if (strDxCode.length() > 3) {
                    strDxCode = strDxCode.substring(0, 3);
                }
                if (dxNum > 0) {
                    dxCodes.append(dxNum);
                }
                dxCodes.append('=').append(strDxCode);
                dxNum++;
            }

            String url = request.getContextPath() + "/billing?billRegion=" + region
                    + "&billForm=" + defaultView
                    + "&hotclick=&appointment_no=" + appointmentNo
                    + "&status=t&demographic_no=" + demoNo
                    + "&providerview=" + providerview
                    + "&user_no=" + providerNo
                    + "&apptProvider_no=" + apptProvider
                    + "&appointment_date=" + date
                    + "&start_time=" + startTime
                    + "&bNewForm=1" + dxCodes;
            logger.debug("Redirecting to billing form for appointment_no={}, demographic_no={}",
                    LogSafe.sanitize(appointmentNo), LogSafe.sanitize(demoNo));
            sendBillingRedirect(response, url);
            return null;
        }

        String chain = request.getParameter("chain");
        if (chain != null && !chain.isEmpty()) {
            if (CaseManagementEntrySupport.isAllowedInternalRedirectChain(chain)) {
                sendCaseManagementListRedirect(response, request.getContextPath());
                return null;
            }
            logger.warn("Rejected invalid chain redirect target");
        }
        return "casemgmt/close";
    }

    @SuppressFBWarnings(value = "UNVALIDATED_REDIRECT", justification = "redirect target is a fixed same-origin billing path (contextPath + \"/billing\"); only query parameters (billing/appointment request and session values) vary and cannot alter the host or scheme")
    private static void sendBillingRedirect(HttpServletResponse response, String url) throws IOException {
        response.sendRedirect(url);
    }

    @SuppressFBWarnings(value = "UNVALIDATED_REDIRECT", justification = "redirect target is a fixed case-management path under the servlet context and is validated with RedirectValidationUtils before sendRedirect")
    private static void sendCaseManagementListRedirect(HttpServletResponse response, String contextPath)
            throws IOException {
        response.sendRedirect(CaseManagementEntrySupport.caseManagementListRedirectUrl(contextPath));
    }

    private void clearPatientChartSession(HttpServletRequest request) {
        String demoNo;
        try {
            demoNo = EncounterPatientContext.requireDemographicNo(request);
        } catch (IllegalArgumentException noPatient) {
            return;
        }
        String sessionFrmName = ChartProgramContext.formKey(request, demoNo);
        HttpSession session = request.getSession();
        if (request.getParameter("encounterDraftEditor") != null) {
            ClosedChartEditors.release(session, sessionFrmName, EncounterEditorDraft.page(request));
            return;
        }
        synchronized (WebUtils.getSessionMutex(session)) {
            session.removeAttribute(sessionFrmName);
        }
        EncounterPatientContext.forgetEncounter(request, demoNo);
        // nosemgrep: tainted-session-from-http-request, tainted-session-from-http-request-deepsemgrep -- ChartSessionKeys accepts only a digits-only patient number
        session.removeAttribute(ChartSessionKeys.lastSavedNoteText(demoNo));
        // nosemgrep: tainted-session-from-http-request, tainted-session-from-http-request-deepsemgrep -- ChartSessionKeys accepts only a digits-only patient number
        session.removeAttribute(ChartSessionKeys.draftRestoring(demoNo));
    }

    private static boolean filled(String s) {
        return s != null && !s.isEmpty();
    }

    private static String partialDateFormat(String dateValue) {
        if (partialFullDate(dateValue) == null) {
            return null;
        }
        return switch (dateValue.trim().split("[-/]").length) {
            case 1 -> PartialDate.YEARONLY;
            case 2 -> PartialDate.YEARMONTH;
            default -> "";
        };
    }

    private static String partialFullDate(String dateValue) {
        Matcher typed = TYPED_PARTIAL_DATE.matcher(StringUtils.trimToEmpty(dateValue));
        if (!typed.matches()) {
            return null;
        }
        try {
            LocalDate day = LocalDate.of(Integer.parseInt(typed.group(1)),
                    typed.group(2) == null ? 1 : Integer.parseInt(typed.group(2)),
                    typed.group(3) == null ? 1 : Integer.parseInt(typed.group(3)));
            return day.getYear() == 0 ? null : day.toString();
        } catch (DateTimeException impossible) {
            return null;
        }
    }

    private static boolean writePartialDate(String dateValue, CaseManagementNoteExt cme) {
        if (StringUtils.isBlank(dateValue)) {
            cme.setValue("");
            return true;
        }
        String type = partialDateFormat(dateValue);
        if (type == null) {
            return false;
        }
        cme.setValue(type);
        cme.setDateValue(partialFullDate(dateValue));
        return true;
    }

    private static boolean nullEmptyEqual(String s1, String s2) {
        String first = s1 == null ? "" : s1.trim();
        String second = s2 == null ? "" : s2.trim();
        return first.equals(second);
    }
}
