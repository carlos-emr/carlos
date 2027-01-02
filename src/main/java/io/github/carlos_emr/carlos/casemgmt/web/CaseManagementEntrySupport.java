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
import io.github.carlos_emr.carlos.PMmodule.dao.ProgramDao;
import io.github.carlos_emr.carlos.PMmodule.service.AdmissionManager;
import io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext;
import io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementIssueDAO;
import io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementNoteDAO;
import io.github.carlos_emr.carlos.casemgmt.dao.IssueDAO;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementIssue;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import io.github.carlos_emr.carlos.casemgmt.model.Issue;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.casemgmt.service.PatientIssuesChangedException;
import io.github.carlos_emr.carlos.casemgmt.service.StaleNoteRevisionException;
import io.github.carlos_emr.carlos.casemgmt.web.formbeans.CaseManagementEntryFormBean;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderDataDao;
import io.github.carlos_emr.carlos.commn.dao.SystemPreferencesDao;
import io.github.carlos_emr.carlos.commn.model.Admission;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.commn.model.CasemgmtNoteLock;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.SystemPreferences;
import io.github.carlos_emr.carlos.encounter.data.EctProgram;
import io.github.carlos_emr.carlos.encounter.pageUtil.EctSessionBean;
import io.github.carlos_emr.carlos.encounter.pageUtil.EncounterPatientContext;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.managers.SelectedRoleAccess;
import io.github.carlos_emr.carlos.util.UtilDateUtilities;
import io.github.carlos_emr.carlos.utility.CachedDateFormats;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.RedirectValidationUtils;
import io.github.carlos_emr.carlos.utility.WebUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.math.NumberUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.ResourceBundle;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.function.Function;
import java.util.function.IntFunction;

/**
 * Shared non-controller support for chart note entry, lock handling, and issue editing controllers.
 * Holds no mutable request state; every per-request value is passed explicitly or returned in records.
 *
 * @since 2026-12-31
 */
@Service
public class CaseManagementEntrySupport {

    private static final Logger logger = MiscUtils.getLogger();

    static final String DD_MMM_YYYY_PATTERN = "dd-MMM-yyyy";
    static final String YYYY_MM_DD_PATTERN = "yyyy-MM-dd";
    static final String OBSERVATION_DATE_REJECTED = "observationDateRejected";
    static final String NOTE_INPUT_REJECTED = "noteInputRejected";
    static final String CHANGE_DIAGNOSIS_ISSUE_ID = "changeDiagnosisIssueId";
    static final String RELATE_ISSUE_STRING = "Issues related to this note:";
    /**
     * Request attribute holding the server-resolved authorized program for the current write.
     * Kept as a string literal so non-controller classes never reference a controller class.
     */
    static final String AUTHORIZED_NOTE_PROGRAM =
            "io.github.carlos_emr.carlos.casemgmt.web.CaseManagementEntryController.authorizedNoteProgram";

    private static final String CASE_MANAGEMENT_LIST_CHAIN = "list";
    @SuppressWarnings("java:S1075") // fixed allowlist target; making this configurable would weaken redirect hardening
    private static final String CASE_MANAGEMENT_LIST_REDIRECT_PATH = "/CaseManagementView";
    private static final int REMOVED_ISSUE_MESSAGE_OVERHEAD = 64;

    private static final Set<String> ALLOWED_FROM_VALUES = Set.of("casemgmt");
    private static final Set<String> ALLOWED_NOTE_SORT_VALUES = Set.of(
            "observation_date_asc", "observation_date_desc",
            "providerName", "programName", "roleName", "update_date");
    private static final Set<String> ALLOWED_CHAIN_RESULT_NAMES = Set.of("list", "view", "issueList_ajax");

    private final CaseManagementManager caseManagementMgr;
    private final CaseManagementIssueDAO caseManagementIssueDao;
    private final CaseManagementNoteDAO caseManagementNoteDao;
    private final IssueDAO issueDao;
    private final SecurityInfoManager securityInfoManager;
    private final EncounterDraftService encounterDrafts;
    private final CaseManagementIssueListLoader issueListLoader;
    private final ProviderDataDao providerDataDao;
    private final AdmissionManager admissionManager;
    private final DemographicManager demographicManager;
    private final OscarAppointmentDao appointmentDao;
    private final SystemPreferencesDao systemPreferencesDao;
    private final NoteLockService noteLockService;
    private final GroupNoteReplacementService groupNoteReplacementService;
    private final ChartNoteAccessValidator noteAccess;
    private final SelectedRoleAccess selectedRoles;
    private final ProgramDao programDao;
    private final GroupNoteCopies groupNoteCopies;

    /**
     * Creates the shared note entry support service.
     *
     * @param caseManagementMgr CaseManagementManager clinical note and issue manager
     * @param caseManagementIssueDao CaseManagementIssueDAO issue persistence
     * @param caseManagementNoteDao CaseManagementNoteDAO note persistence queries
     * @param issueDao IssueDAO catalogue issue lookup
     * @param securityInfoManager SecurityInfoManager privilege and patient-access checks
     * @param encounterDrafts EncounterDraftService draft and lock ownership checks
     * @param issueListLoader CaseManagementIssueListLoader issue display loader
     * @param providerDataDao ProviderDataDao reviewer/supervisor lookup
     * @param admissionManager AdmissionManager program team resolution
     * @param demographicManager DemographicManager patient lookup for billing URLs
     * @param appointmentDao OscarAppointmentDao appointment validation and metadata lookup
     * @param systemPreferencesDao SystemPreferencesDao clinic preference lookup
     * @param noteLockService NoteLockService transactional lock mutations and lookups
     * @param groupNoteReplacementService GroupNoteReplacementService transactional group note link updates
     * @param noteAccess ChartNoteAccessValidator per-note read authorization
     * @param selectedRoles SelectedRoleAccess session-selected role checks
     * @param programDao ProgramDao program lookup for encounter-time settings
     * @param groupNoteCopies GroupNoteCopies group note copy lookup service
     */
    @SuppressWarnings("java:S107")
    public CaseManagementEntrySupport(CaseManagementManager caseManagementMgr,
                                      @Qualifier("caseManagementIssueDAO") CaseManagementIssueDAO caseManagementIssueDao,
                                      @Qualifier("caseManagementNoteDAO") CaseManagementNoteDAO caseManagementNoteDao,
                                      IssueDAO issueDao,
                                      SecurityInfoManager securityInfoManager,
                                      EncounterDraftService encounterDrafts,
                                      CaseManagementIssueListLoader issueListLoader,
                                      ProviderDataDao providerDataDao,
                                      AdmissionManager admissionManager,
                                      DemographicManager demographicManager,
                                      OscarAppointmentDao appointmentDao,
                                      SystemPreferencesDao systemPreferencesDao,
                                      NoteLockService noteLockService,
                                      GroupNoteReplacementService groupNoteReplacementService,
                                      ChartNoteAccessValidator noteAccess,
                                      SelectedRoleAccess selectedRoles,
                                      ProgramDao programDao,
                                      GroupNoteCopies groupNoteCopies) {
        this.caseManagementMgr = caseManagementMgr;
        this.caseManagementIssueDao = caseManagementIssueDao;
        this.caseManagementNoteDao = caseManagementNoteDao;
        this.issueDao = issueDao;
        this.securityInfoManager = securityInfoManager;
        this.encounterDrafts = encounterDrafts;
        this.issueListLoader = issueListLoader;
        this.providerDataDao = providerDataDao;
        this.admissionManager = admissionManager;
        this.demographicManager = demographicManager;
        this.appointmentDao = appointmentDao;
        this.systemPreferencesDao = systemPreferencesDao;
        this.noteLockService = noteLockService;
        this.groupNoteReplacementService = groupNoteReplacementService;
        this.noteAccess = noteAccess;
        this.selectedRoles = selectedRoles;
        this.programDao = programDao;
        this.groupNoteCopies = groupNoteCopies;
    }

    CaseManagementManager caseManagementMgr() {
        return caseManagementMgr;
    }

    ProviderDataDao providerDataDao() {
        return providerDataDao;
    }

    CaseManagementIssue findCaseManagementIssueById(Long id) {
        return caseManagementIssueDao.findById(id);
    }

    /** Per-request editor state resolved from the validated patient parameter and HTTP session. */
    record EditorContext(String patient, CaseManagementEntryFormBean sessionForm,
                         List<CheckBoxBean> issueCheckList, CheckIssueBoxBean[] newIssueCheckList) {
    }

    /** Outcome of a full-form note save without mutating controller fields. */
    record NoteSaveResult(long noteId, CaseManagementNote savedNote) {
        static final NoteSaveResult REJECTED = new NoteSaveResult(-1L, null);
    }

    /** Authorized editor form, copied note revision, and verified lock for a full-form note save. */
    record StagedFullNoteSave(LoggedInInfo loggedInInfo, String providerNo, HttpSession session, String demo,
                              String sessionFrmName, CaseManagementEntryFormBean sessionFrm,
                              CaseManagementNote opened, Integer selectedDraft,
                              CaseManagementNote note, CasemgmtNoteLock selectedLock) {
    }

    /**
     * Authorizes the full-form note write, copies the editor note under the form monitor, and acquires/verifies the
     * note lock inside this Spring service bean.
     */
    StagedFullNoteSave prepareFullNoteSave(HttpServletRequest request, HttpServletResponse response,
                                           CaseManagementEntryFormBean stagedForm) {
        if (!requireNoteWriteAccess(request, response)) {
            return null;
        }
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        String providerNo = loggedInInfo.getLoggedInProviderNo();

        HttpSession session = request.getSession();
        String demo = getDemographicNo(request);
        String sessionFrmName = ChartProgramContext.formKey(request, demo);

        // nosemgrep: tainted-session-from-http-request, tainted-session-from-http-request-deepsemgrep -- FP (CWE-501): read of own-session form bean keyed by validated demographic scope
        CaseManagementEntryFormBean sessionFrm = stagedForm != null ? stagedForm
                : (CaseManagementEntryFormBean) session.getAttribute(sessionFrmName);
        if (sessionFrm == null) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            request.setAttribute(NOTE_INPUT_REJECTED, Boolean.TRUE);
            return null;
        }
        CaseManagementNote opened;
        Integer selectedDraft;
        CaseManagementNote note;
        synchronized (sessionFrm) {
            opened = sessionFrm.getCaseNote();
            if (opened == null || !demo.equals(opened.getDemographic_no())) {
                response.setStatus(HttpServletResponse.SC_FORBIDDEN);
                return null;
            }
            selectedDraft = sessionFrm.selectedDraftId();
            note = opened.copyForRevision();
            note.setId(opened.getId());
        }
        CasemgmtNoteLock selectedLock = fullFormNoteLock(request, response, demo, note);
        if (selectedLock == null) {
            return null;
        }
        return new StagedFullNoteSave(loggedInInfo, providerNo, session, demo, sessionFrmName, sessionFrm,
                opened, selectedDraft, note, selectedLock);
    }

    /** Validated encounter duration values parsed atomically from the request. */
    static final class NoteTimes {
        private final Integer[] values;
        private final boolean[] supplied;

        NoteTimes(Integer[] values, boolean[] supplied) {
            this.values = values;
            this.supplied = supplied;
        }

        void applyTo(CaseManagementNote note) {
            if (supplied[0]) {
                note.setHourOfEncounterTime(values[0]);
            }
            if (supplied[1]) {
                note.setMinuteOfEncounterTime(values[1]);
            }
        }
    }

    /** Refuses note writes before restoring or mutating a patient-scoped session form. */
    boolean requireNoteWriteAccess(HttpServletRequest request, HttpServletResponse response) {
        if (!"POST".equals(request.getMethod())) {
            response.setStatus(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            response.setHeader("Allow", "POST");
            return false;
        }
        String patient;
        try {
            patient = EncounterPatientContext.requireDemographicNo(request);
        } catch (IllegalArgumentException invalidPatient) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return false;
        }
        LoggedInInfo login = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (login == null || !securityInfoManager.hasPrivilege(login, "_eChart", "w", patient)
                || !securityInfoManager.hasPrivilege(login, "_casemgmt.notes", "w", patient)
                || !securityInfoManager.isAllowedAccessToPatientRecord(login, Integer.valueOf(patient))) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            return false;
        }
        String program = ChartProgramContext.resolve(request);
        if (program == null) {
            // Legacy entry points have no window token. Use the authenticated
            // provider's default, as noteSave does, never the posted programId.
            program = new EctProgram(request.getSession()).getProgram(login.getLoggedInProviderNo());
        }
        if (!caseManagementMgr.isClientInProgramDomain(login.getLoggedInProviderNo(), patient)) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            return false;
        }
        if (!encounterDrafts.requireProgramNoteWriteAccess(response, login, patient, program)) {
            return false;
        }
        request.setAttribute(AUTHORIZED_NOTE_PROGRAM, program);
        request.setAttribute("casemgmt_DemoNo", patient);
        return true;
    }

    /** Lock probes can create rows, and recovery changes their owner session. */
    boolean requireNoteLockAccess(HttpServletRequest request, HttpServletResponse response) {
        if (!requireNoteWriteAccess(request, response)) {
            return false;
        }
        LoggedInInfo login = LoggedInInfo.getLoggedInInfoFromSession(request);
        String patient = EncounterPatientContext.requireDemographicNo(request);
        for (String module : List.of("_demographic", "_eChart", "_casemgmt.notes")) {
            if (!securityInfoManager.hasPrivilege(login, module, "r", patient)) {
                response.setStatus(HttpServletResponse.SC_FORBIDDEN);
                return false;
            }
        }
        return true;
    }

    /** Authorizes stored notes before a native lock probe or recovery can touch a lock row. */
    Long authorizedNoteLockReference(HttpServletRequest request, HttpServletResponse response,
                                     String value, String patient, LoggedInInfo login) {
        long noteId;
        try {
            if (value == null || !("-1".equals(value) || value.matches("[0-9]+"))) {
                throw new NumberFormatException("Invalid note lock reference");
            }
            noteId = Long.parseLong(value);
        } catch (NumberFormatException invalidNote) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return null;
        }
        // Zero is a new editor; -1 is the persisted legacy unsaved-editor sentinel.
        if (noteId > 0) {
            CaseManagementNote note = caseManagementMgr.getNote(Long.toString(noteId));
            if (note == null) {
                response.setStatus(HttpServletResponse.SC_NOT_FOUND);
                return null;
            }
            String program = (String) request.getAttribute(AUTHORIZED_NOTE_PROGRAM);
            if (!authorizeEditorNoteReference(response, login, patient, program, note)) {
                return null;
            }
        }
        return noteId;
    }

    /** Authorizes a referenced note before its history, editor model or links can be changed. */
    boolean authorizeEditorNoteReference(HttpServletResponse response,
                                         LoggedInInfo login, String patient, String program,
                                         CaseManagementNote note) {
        if (!noteAccess.mayRead(login, patient, program, note)) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            return false;
        }
        return true;
    }

    /** Matches the issue editor's permission and enforces access before session or database writes. */
    boolean requireIssueWriteAccess(HttpServletRequest request, HttpServletResponse response) {
        if (!"POST".equals(request.getMethod())) {
            response.setStatus(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            response.setHeader("Allow", "POST");
            return false;
        }
        LoggedInInfo user = LoggedInInfo.getLoggedInInfoFromSession(request);
        String demographicNo = getDemographicNo(request);
        Integer patient;
        try {
            patient = Integer.valueOf(demographicNo);
        } catch (NumberFormatException _) {
            throw new SecurityException("missing required patient scope for issue write");
        }
        if (user == null || patient <= 0
                || !securityInfoManager.hasPrivilege(user, "_demographic", "r", demographicNo)) {
            throw new SecurityException("missing required sec object (_demographic)");
        }
        if (!securityInfoManager.hasPrivilege(user, "_casemgmt.issues", "w", demographicNo)
                || !securityInfoManager.isAllowedAccessToPatientRecord(user, patient)) {
            throw new SecurityException("missing required sec object (_casemgmt.issues)");
        }
        // nosemgrep: tainted-session-from-http-request, tainted-session-from-http-request-deepsemgrep
        CaseManagementEntryFormBean form = (CaseManagementEntryFormBean) request.getSession()
                .getAttribute(ChartProgramContext.formKey(request, demographicNo));
        if (form != null) {
            if (form.getCaseNote() != null && form.getCaseNote().getDemographic_no() != null
                    && !demographicNo.equals(form.getCaseNote().getDemographic_no())) {
                throw new SecurityException("missing required patient scope for issue note");
            }
            if (form.getIssueCheckList() != null) {
                for (CheckBoxBean entry : form.getIssueCheckList()) {
                    if (entry == null || entry.getIssue() == null
                            || !patient.equals(entry.getIssue().getDemographic_no())) {
                        throw new SecurityException("missing required patient scope for clinical issue");
                    }
                }
            }
        }
        return true;
    }

    /** Authorizes the current stored issue, rather than a rendered/session permission snapshot. */
    CaseManagementIssue requireCurrentIssueWriteAccess(HttpServletRequest request,
                                                       CaseManagementIssue selected, String patient) {
        Long issueId = selected == null ? null : selected.getId();
        CaseManagementIssue current = issueId == null ? null : caseManagementIssueDao.findById(issueId);
        LoggedInInfo user = LoggedInInfo.getLoggedInInfoFromSession(request);
        int programId = currentIssueProgram(request, user);
        if (current == null || !Integer.valueOf(patient).equals(current.getDemographic_no())
                || !caseManagementMgr.canWriteIssue(user, current, programId)) {
            throw new SecurityException("missing required sec object (_casemgmt.issues)");
        }
        return current;
    }

    /** Checks the replacement role before mutating either the stored issue or the session. */
    void requireReplacementIssueWriteAccess(HttpServletRequest request,
                                            CaseManagementIssue current, Issue replacement) {
        CaseManagementIssue candidate = new CaseManagementIssue(current);
        candidate.setIssue(replacement);
        LoggedInInfo user = requireLoggedInInfo(request);
        if (!caseManagementMgr.canWriteIssue(user, candidate, currentIssueProgram(request, user))) {
            throw new SecurityException("missing required sec object (_casemgmt.issues)");
        }
    }

    LoggedInInfo requireLoggedInInfo(HttpServletRequest request) {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (loggedInInfo == null) {
            throw new SecurityException("missing required sec object (_demographic)");
        }
        return loggedInInfo;
    }

    int currentIssueProgram(HttpServletRequest request, LoggedInInfo user) {
        String program = ChartProgramContext.resolve(request);
        if (program == null || program.isBlank()) {
            program = new EctProgram(request.getSession()).getProgram(user.getLoggedInProviderNo());
        }
        return Integer.parseInt(program);
    }

    /** Canonical explicit patient, null when invalid, or a trusted internal-forward attribute when absent. */
    String getDemographicNo(HttpServletRequest request) {
        if (request.getParameterValues("demographicNo") == null
                && request.getParameterValues("demographic_no") == null) {
            return (String) request.getAttribute("casemgmt_DemoNo");
        }
        try {
            String patient = EncounterPatientContext.requireDemographicNo(request);
            request.setAttribute("casemgmt_DemoNo", patient);
            return patient;
        } catch (IllegalArgumentException invalidPatient) {
            return null;
        }
    }

    String getDemoName(String demoNo) {
        if (demoNo == null) {
            return "";
        }
        return caseManagementMgr.getDemoName(demoNo);
    }

    String getDemoAge(String demoNo) {
        if (demoNo == null) {
            return "";
        }
        return caseManagementMgr.getDemoAge(demoNo);
    }

    String getDemoDOB(String demoNo) {
        if (demoNo == null) {
            return "";
        }
        return caseManagementMgr.getDemoDOB(demoNo);
    }

    void populatePatientHeader(HttpServletRequest request, String demono) {
        request.setAttribute("demoName", getDemoName(demono));
        request.setAttribute("demoAge", getDemoAge(demono));
        request.setAttribute("demoDOB", getDemoDOB(demono));
        if (demono != null) {
            request.setAttribute("demographicNo", demono);
        }
    }

    /** Validates the patient parameter and loads this session's editor snapshot without mutating shared state. */
    EditorContext restoreEditor(HttpServletRequest request, HttpServletResponse response) {
        String patient = null;
        if (request.getParameterValues("demographicNo") != null
                || request.getParameterValues("demographic_no") != null) {
            try {
                // Canonicalize from the raw request rather than comma-joined form binding.
                patient = EncounterPatientContext.requireDemographicNo(request);
            } catch (IllegalArgumentException invalidPatient) {
                response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
                return null;
            }
            request.setAttribute("casemgmt_DemoNo", patient);
        }
        CaseManagementEntryFormBean sessionFrm = null;
        List<CheckBoxBean> issueCheckList = null;
        CheckIssueBoxBean[] newIssueCheckList = null;
        if (patient != null) {
            String sessionName = ChartProgramContext.formKey(request, patient);
            HttpSession session = request.getSession(false);
            if (session != null) {
                // nosemgrep: tainted-session-from-http-request, tainted-session-from-http-request-deepsemgrep -- FP (CWE-501): own-session form bean keyed by validated demographic scope
                sessionFrm = (CaseManagementEntryFormBean) session.getAttribute(sessionName);
            }
            if (sessionFrm != null) {
                issueCheckList = sessionFrm.getIssueCheckList();
                newIssueCheckList = sessionFrm.getNewIssueCheckList();
            }
        }
        return new EditorContext(patient, sessionFrm, issueCheckList, newIssueCheckList);
    }

    /** Returns the editor that this session has open for the patient of the request. */
    CaseManagementEntryFormBean openEditor(HttpServletRequest request) {
        // nosemgrep: tainted-session-from-http-request, tainted-session-from-http-request-deepsemgrep -- FP (CWE-501): read of own-session form bean keyed by validated demographic scope
        return (CaseManagementEntryFormBean) request.getSession()
                .getAttribute(ChartProgramContext.formKey(request, getDemographicNo(request)));
    }

    boolean hasNoteLock(HttpServletRequest request, String demo) {
        return noteLockService.hasNoteLock(request, demo);
    }

    CasemgmtNoteLock heldNoteLock(HttpServletRequest request, String demo) {
        return noteLockService.heldNoteLock(request, demo);
    }

    /** The editor page view name, with the patient-bound billing link and view model prepared. */
    String editorPage(HttpServletRequest request) {
        prepareBillingUrl(request, getDemographicNo(request));
        return publishEditor(request);
    }

    /** Publishes the classic note editor model and returns its view name. */
    String publishEditor(HttpServletRequest request) {
        request.setAttribute("page", CaseManagementEntryViewModel.assemble(
                request, LoggedInInfo.getLoggedInInfoFromSession(request), selectedRoles, groupNoteCopies));
        return "casemgmt/CaseManagementEntry";
    }

    /** Publishes the note issue list fragment model and returns its view name. */
    String publishIssueList(HttpServletRequest request, CaseManagementEntryFormBean form) {
        request.setAttribute(NoteIssueListViewModel.ATTRIBUTE, NoteIssueListViewModel.assemble(
                request, LoggedInInfo.getLoggedInInfoFromSession(request), form, systemPreferencesDao, programDao,
                groupNoteCopies));
        return "casemgmt/noteIssueList";
    }

    /** Publishes the issue search page model and returns its view name. */
    String publishIssueSearch(HttpServletRequest request, CheckIssueBoxBean[] results) {
        request.setAttribute("page", IssueSearchViewModel.assemble(request, results));
        return "casemgmt/IssueSearch";
    }

    /** Checks a general security object against the session-selected role set. */
    boolean allowsSelectedRole(HttpServletRequest request, String object, String right) {
        HttpSession session = request.getSession(false);
        String userRole = session == null ? null : (String) session.getAttribute("userrole");
        String user = session == null ? null : (String) session.getAttribute("user");
        return selectedRoles.allows(LoggedInInfo.getLoggedInInfoFromSession(request), userRole, user, object, right);
    }

    /** Rebuilds a patient-bound billing link for every full editor response. */
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "Canonicalizes a configured province code, not a patient/provider identity or an authorization decision")
    void prepareBillingUrl(HttpServletRequest request, String demono) {
        HttpSession session = request.getSession();
        if ("casemgmt".equals(request.getAttribute("from"))) {
            String province = CarlosProperties.getInstance().getProperty("billregion", "")
                    .trim().toUpperCase(Locale.ROOT);
            EctSessionBean bean = encounterForPatient(request, demono);
            if (bean.appointmentNo == null) {
                bean.appointmentNo = "0";
            }
            String bsurl = (String) session.getAttribute("casemgmt_oscar_baseurl");
            if (StringUtils.isBlank(bsurl)) {
                bsurl = request.getContextPath();
            }
            String defaultView = CarlosProperties.getInstance().getProperty("default_view", "");
            String url = bsurl + "/billing?billRegion=" + URLEncoder.encode(province, StandardCharsets.UTF_8)
                    + "&billForm=" + URLEncoder.encode(defaultView, StandardCharsets.UTF_8)
                    + "&hotclick=" + URLEncoder.encode("", StandardCharsets.UTF_8)
                    + "&appointment_no=" + bean.appointmentNo
                    + "&appointment_date=" + bean.appointmentDate
                    + "&start_time=" + bean.startTime
                    + "&demographic_no=" + bean.demographicNo
                    + "&providerview=" + bean.curProviderNo
                    + "&user_no=" + bean.providerNo
                    + "&apptProvider_no=" + bean.curProviderNo
                    + "&bNewForm=1&status=t";
            request.setAttribute("billing_url", url);
        }
    }

    /** Builds missing legacy billing metadata from this request's patient, never another window. */
    EctSessionBean encounterForPatient(HttpServletRequest request, String demographicNo) {
        EctSessionBean bean = EncounterPatientContext.findEncounter(request, demographicNo);
        if (bean == null) {
            LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
            var demographic = demographicManager.getDemographic(loggedInInfo, demographicNo);
            bean = new EctSessionBean();
            bean.demographicNo = demographicNo;
            bean.providerNo = loggedInInfo.getLoggedInProviderNo();
            bean.curProviderNo = bean.providerNo;
            bean.patientFirstName = demographic == null ? "" : demographic.getFirstName();
            bean.patientLastName = demographic == null ? "" : demographic.getLastName();
        }
        String requestedAppointment = request.getParameter("appointmentNo");
        if (StringUtils.isBlank(requestedAppointment)) {
            requestedAppointment = bean.appointmentNo;
        }
        bean.appointmentNo = "0";
        bean.appointmentDate = UtilDateUtilities.DateToString(new Date(), "yyyy-MM-dd");
        bean.startTime = UtilDateUtilities.DateToString(new Date(), "HH:mm");
        if (requestedAppointment != null && requestedAppointment.matches("[1-9][0-9]{0,8}")) {
            Appointment appointment = appointmentDao.find(Integer.valueOf(requestedAppointment));
            if (appointment != null && demographicNo.equals(String.valueOf(appointment.getDemographicNo()))) {
                bean.appointmentNo = requestedAppointment;
                bean.appointmentDate = UtilDateUtilities.DateToString(appointment.getAppointmentDate(), "yyyy-MM-dd");
                if (appointment.getStartTime() != null) {
                    bean.startTime = UtilDateUtilities.DateToString(appointment.getStartTime(), "HH:mm");
                }
            }
        }
        return bean;
    }

    void bindNoteAppointment(HttpServletRequest request, CaseManagementNote note) {
        EctSessionBean encounter = EncounterPatientContext.findEncounter(request, note.getDemographic_no());
        note.setAppointmentNo(resolveNoteAppointmentNo(note, request.getParameter("appointmentNo"),
                encounter == null ? null : encounter.appointmentNo,
                id -> appointmentDao.find(id)));
    }

    /** Refuses a note save whose encounter date cannot be read without logging client-supplied text. */
    void rejectObservationDate(HttpServletRequest request, HttpServletResponse response) {
        logger.warn("Note save refused: the posted encounter date could not be read");
        response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
        request.setAttribute(OBSERVATION_DATE_REJECTED, Boolean.TRUE);
    }

    /** Refuses a future clinical encounter date before touching the draft or persistent state. */
    boolean rejectFutureObservationDate(HttpServletRequest request, HttpServletResponse response, Date date) {
        if (date == null || !date.after(new Date())) {
            return false;
        }
        response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
        request.setAttribute(OBSERVATION_DATE_REJECTED, Boolean.TRUE);
        request.setAttribute("DateError", ResourceBundle.getBundle("oscarResources", request.getLocale())
                .getString("encounter.observationDateFuture.msg"));
        return true;
    }

    /** Keeps a rejected full-form draft available when the response replaces the editor page. */
    String rejectedFullFormSave(HttpServletRequest request, HttpServletResponse response, String unsavedNoteText) {
        boolean inputRejected = isInputRejected(request);
        if (inputRejected || response.getStatus() == HttpServletResponse.SC_CONFLICT) {
            if (!inputRejected) {
                request.setAttribute("noteRevisionConflict", Boolean.TRUE);
            }
            request.setAttribute("unsavedNoteText", unsavedNoteText);
        }
        return "casemgmt/closeWithError";
    }

    /** Returns the rejection page when a reason was recorded, or re-renders the editor page. */
    String editorAfterRejection(HttpServletRequest request, HttpServletResponse response, String unsavedNoteText) {
        return isInputRejected(request) || response.getStatus() == HttpServletResponse.SC_CONFLICT
                ? rejectedFullFormSave(request, response, unsavedNoteText)
                : editorPage(request);
    }

    static boolean isInputRejected(HttpServletRequest request) {
        return Boolean.TRUE.equals(request.getAttribute(OBSERVATION_DATE_REJECTED))
                || Boolean.TRUE.equals(request.getAttribute(NOTE_INPUT_REJECTED));
    }

    NoteTimes readNoteTimes(HttpServletRequest request, HttpServletResponse response) {
        return readNoteTimes(request, response, false);
    }

    NoteTimes readNoteTimes(HttpServletRequest request, HttpServletResponse response, boolean enforceMandatory) {
        String[] fields = {"hourOfEncounterTime", "minuteOfEncounterTime"};
        Integer[] values = new Integer[fields.length];
        boolean[] supplied = new boolean[fields.length];
        try {
            for (int i = 0; i < fields.length; i++) {
                String raw = request.getParameter(fields[i]);
                supplied[i] = raw != null;
                if (StringUtils.isNotEmpty(raw)) {
                    values[i] = Integer.valueOf(raw);
                }
                String[] repeated = request.getParameterValues(fields[i]);
                if (repeated != null) {
                    for (String value : repeated) {
                        Integer parsed = StringUtils.isEmpty(value) ? null : Integer.valueOf(value);
                        if (!Objects.equals(values[i], parsed)) {
                            throw new NumberFormatException("Conflicting encounter durations");
                        }
                    }
                }
            }
            if ((values[0] != null && (values[0] < 0 || values[0] > 999))
                    || (values[1] != null && (values[1] < 0 || values[1] > 59))) {
                throw new NumberFormatException("Out-of-range encounter duration");
            }
            if (enforceMandatory
                    && CarlosProperties.getInstance().isPropertyActive("ENCOUNTER_TIME_MANDATORY")
                    && isEncounterTimeEnabled()) {
                int hours = values[0] != null ? values[0] : 0;
                int minutes = values[1] != null ? values[1] : 0;
                if (hours == 0 && minutes == 0) {
                    throw new NumberFormatException("Encounter duration is mandatory");
                }
            }
        } catch (NumberFormatException invalidDuration) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            request.setAttribute(NOTE_INPUT_REJECTED, Boolean.TRUE);
            return null;
        }
        return new NoteTimes(values, supplied);
    }

    private boolean isEncounterTimeEnabled() {
        try {
            return systemPreferencesDao.isReadBooleanPreference(
                    SystemPreferences.CLINIC_SETTINGS_KEYS.enable_encounter_time);
        } catch (RuntimeException ignored) {
            return false;
        }
    }

    /** New editor DOM IDs are zero-prefixed counters (01) or legacy decimal IDs (0.1). */
    Long compactNoteReference(HttpServletResponse response, String raw) {
        if (raw != null && raw.matches("0[0-9]*(?:\\.[0-9]+)?")) {
            return 0L;
        }
        try {
            if (raw == null || !raw.matches("[1-9][0-9]*")) {
                throw new NumberFormatException();
            }
            return Long.valueOf(raw);
        } catch (NumberFormatException invalidReference) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return null;
        }
    }

    /** Prevents a stale full form from replacing the note another window selected in this session. */
    CasemgmtNoteLock fullFormNoteLock(HttpServletRequest request, HttpServletResponse response,
                                      String patient, CaseManagementNote selected) {
        long selectedId = selected.getId() == null ? 0L : Math.max(0L, selected.getId());
        String[] references = request.getParameterValues("noteId");
        if (references == null || references.length == 0) {
            if (selectedId != 0) {
                response.setStatus(HttpServletResponse.SC_CONFLICT);
                return null;
            }
        } else {
            for (String raw : references) {
                Long reference = compactNoteReference(response, raw);
                if (reference == null || reference != selectedId) {
                    response.setStatus(HttpServletResponse.SC_CONFLICT);
                    return null;
                }
            }
        }
        return encounterDrafts.editingNoteLock(request, response, patient, selectedId, false);
    }

    Integer openedDraftId(HttpServletRequest request, String patient) {
        return EncounterEditorDraft.of(request, patient).opened(request.getParameter("encounterDraftId"));
    }

    /**
     * Wraps a note save so linked group note charts move to the new revision in the same transaction
     * when {@code replaceGroupNote=true} is posted.
     */
    <T> Callable<T> replacingGroupNoteCopies(HttpServletRequest request, Long openedNoteId,
                                             Callable<T> save, Function<T, Long> savedNoteId) {
        if (openedNoteId == null || openedNoteId <= 0 || !"true".equals(request.getParameter("replaceGroupNote"))) {
            return save;
        }
        LoggedInInfo login = LoggedInInfo.getLoggedInInfoFromSession(request);
        String program = ChartProgramContext.resolve(request);
        return () -> {
            T saved = save.call();
            groupNoteReplacementService.replaceWith(login, openedNoteId, savedNoteId.apply(saved), program);
            return saved;
        };
    }

    /** Keeps the chart lock on the encounter note while saving a separate CPP revision. */
    <T> T saveWhileHoldingNoteLock(CasemgmtNoteLock chartLock, Callable<T> save) throws Exception {
        Long encounter = chartLock.getNoteId();
        return caseManagementMgr.saveWithOwnedNoteLock(chartLock, save, saved -> encounter);
    }

    /** Collects the editor checklist issues for saving with the note. */
    String prepareCheckedIssues(HttpServletRequest request, String demo, List<CaseManagementIssue> issuelist,
                                        List<CheckBoxBean> checkedlist, Set<CaseManagementIssue> issueset,
                                        Map<CheckBoxBean, CaseManagementIssue> listed, String ongoing,
                                        CaseManagementIssue removedIssue) {
        Map<CheckBoxBean, Long> uncheckedLocalIssues = new LinkedHashMap<>();

        for (int i = 0; i < checkedlist.size(); i++) {
            CheckBoxBean checkBoxBean = checkedlist.get(i);
            if (removedIssue != null && removedIssue.getId().equals(checkBoxBean.getIssue().getId())) {
                continue;
            }
            IssueDisplay issueDisplay = withChosenMarks(request, i, checkBoxBean.getIssueDisplay());
            Long row = checkBoxBean.getIssue().getId();
            boolean hasRow = row != null && row > 0;
            boolean legacy = !Boolean.parseBoolean((String) request.getSession().getAttribute("newCaseManagement"));
            boolean isChecked = WebUtils.isChecked(request, "issueCheckList[" + i + "].checked")
                    || (legacy && hasRow && "on".equalsIgnoreCase(checkBoxBean.getChecked()));
            CaseManagementIssue stored = hasRow ? caseManagementIssueDao.findById(row) : null;
            if (hasRow && (stored == null || !Integer.valueOf(demo).equals(stored.getDemographic_no()))) {
                CaseManagementIssue replacement = isChecked
                        ? replaceDeletedIssue(request, demo, checkBoxBean, issueDisplay, issuelist) : null;
                listed.put(checkBoxBean, replacement);
                if (replacement != null) {
                    checkBoxBean.setChecked("on");
                    checkBoxBean.setUsed(true);
                    issueset.add(replacement);
                    if (!containsIssue(issuelist, replacement)) {
                        issuelist.add(replacement);
                    }
                }
                continue;
            }

            if (!issueDisplay.isWriteAccess()) {
                CaseManagementIssue existing = hasRow ? stored : caseManagementIssueDao.getIssuebyId(demo,
                        String.valueOf(checkBoxBean.getIssue().getIssue_id()));
                if (existing != null) {
                    listed.put(checkBoxBean, copyIssueForRevision(existing));
                    if ("on".equalsIgnoreCase(checkBoxBean.getChecked())) {
                        issueset.add(listed.get(checkBoxBean));
                    }
                    if (!existing.isResolved()) {
                        ongoing += issueDisplay.getDescription() + "\n";
                    }
                }
                continue;
            }

            if ("unresolved".equals(issueDisplay.resolved)) {
                ongoing = ongoing + issueDisplay.getDescription() + "\n";
            }

            CaseManagementIssue caseManagementIssue = hasRow ? copyIssueForRevision(checkBoxBean.getIssue())
                    : findCheckedIssue(request, demo, issueDisplay, isChecked, issuelist);
            if (caseManagementIssue == null) {
                continue;
            }
            copyIssueDisplayToCaseManagementIssue(caseManagementIssue, issueDisplay);
            if (hasRow) {
                caseManagementIssue.takeOver(stored);
                caseManagementIssue.setIssue(stored.getIssue());
                caseManagementIssue.setProgram_id(stored.getProgram_id());
            }

            if (isChecked) {
                checkBoxBean.setChecked("on");
                checkBoxBean.setUsed(true);
                issueset.add(caseManagementIssue);
            } else {
                checkBoxBean.setChecked("off");
                if ("local".equals(issueDisplay.location)) {
                    uncheckedLocalIssues.put(checkBoxBean, caseManagementIssue.getId());
                } else {
                    checkBoxBean.setUsed(false);
                }
            }

            if (!containsIssue(issuelist, caseManagementIssue)) {
                issuelist.add(caseManagementIssue);
            }
            listed.put(checkBoxBean, caseManagementIssue);
        }
        if (!uncheckedLocalIssues.isEmpty()) {
            Set<Long> used = caseManagementNoteDao.findUsedIssueIds(
                    Integer.valueOf(demo), uncheckedLocalIssues.values());
            uncheckedLocalIssues.forEach((checkbox, id) -> checkbox.setUsed(used.contains(id)));
        }
        return ongoing;
    }

    CaseManagementIssue replaceDeletedIssue(HttpServletRequest request, String demo, CheckBoxBean entry,
                                            IssueDisplay marks, List<CaseManagementIssue> pending) {
        if (!marks.isWriteAccess()) {
            return null;
        }
        long diagnosis = entry.getIssue().getIssue_id();
        for (CaseManagementIssue present : caseManagementIssueDao.getIssuesByDemographic(demo)) {
            if (present.getIssue_id() == diagnosis) {
                return copyIssueForRevision(present);
            }
        }
        Issue known = issueDao.getIssue(diagnosis);
        if (known == null) {
            return null;
        }
        CaseManagementIssue issue = prepareCheckedIssue(request, demo, known, pending);
        copyIssueDisplayToCaseManagementIssue(issue, marks);
        return issue;
    }

    void showStored(HttpServletRequest request, CheckBoxBean entry, CaseManagementIssue stored) {
        if (stored.getId().equals(entry.getIssue().getId()) && stored.getIssue_id() != entry.getIssue().getIssue_id()) {
            LoggedInInfo user = LoggedInInfo.getLoggedInInfoFromSession(request);
            entry.setIssueDisplay(issueListLoader.getIssueDisplay(user, user.getLoggedInProviderNo(),
                    currentIssueProgram(request, user), stored));
        } else {
            showStatus(entry.getIssueDisplay(), stored);
        }
        entry.setIssue(stored);
    }

    private CaseManagementIssue findCheckedIssue(HttpServletRequest request, String demo, IssueDisplay display,
                                                 boolean checked, List<CaseManagementIssue> pending) {
        CaseManagementIssue existing = caseManagementIssueDao.getIssuebyIssueCode(demo, display.code);
        if (existing != null) {
            return copyIssueForRevision(existing);
        }
        if (!checked) {
            return null;
        }
        Issue issue = issueDao.findIssueByCode(display.code);
        return issue == null ? null : prepareCheckedIssue(request, demo, issue, pending);
    }

    private CaseManagementIssue prepareCheckedIssue(HttpServletRequest request, String demo, Issue issue,
                                                    List<CaseManagementIssue> pending) {
        CaseManagementIssue existing = caseManagementIssueDao.getIssuebyId(demo, String.valueOf(issue.getId()));
        if (existing != null) {
            return copyIssueForRevision(existing);
        }
        for (CaseManagementIssue prepared : pending) {
            boolean hasRow = prepared.getId() != null && prepared.getId() > 0;
            if (!hasRow && prepared.getIssue_id() == issue.getId()) {
                return prepared;
            }
        }
        String program = ChartProgramContext.resolve(request);
        Integer origin = program != null && program.matches("[1-9][0-9]*") ? Integer.valueOf(program) : null;
        return prepareCaseIssue(demo, issue, origin);
    }

    static Integer parseEncounterMessageId(String value) {
        if (StringUtils.isBlank(value)) {
            return null;
        }
        int id = Integer.parseInt(value);
        if (id <= 0) {
            throw new NumberFormatException("Message ID must be positive");
        }
        return id;
    }

    static String appendRemovedIssueMessage(String noteText, Locale locale,
                                            ResourceBundle props, CharSequence issueNames) {
        String originalNote = StringUtils.defaultString(noteText);
        return new StringBuilder(originalNote.length() + issueNames.length() + REMOVED_ISSUE_MESSAGE_OVERHEAD)
                .append(originalNote)
                .append('\n')
                .append(CachedDateFormats.format(new Date(), DD_MMM_YYYY_PATTERN, locale))
                .append(' ')
                .append(props.getString("encounter.removedIssue.Msg"))
                .append(":\n")
                .append(issueNames)
                .toString();
    }

    static String comparableNoteText(String text) {
        return StringUtils.defaultString(text).replace("\r\n", "\n").strip();
    }

    static String sanitizeFromParam(String value) {
        if (value == null) {
            return null;
        }
        return ALLOWED_FROM_VALUES.contains(value) ? value : null;
    }

    static String sanitizeNoteSortParam(String value) {
        if (value == null) {
            return null;
        }
        return ALLOWED_NOTE_SORT_VALUES.contains(value) ? value : null;
    }

    static String[] sanitizeIdFilterArray(String[] values) {
        if (values == null) {
            return null;
        }
        List<String> sanitized = new ArrayList<>();
        for (String v : values) {
            if (v != null && (v.equals("a") || v.equals("n") || v.matches("\\d+"))) {
                sanitized.add(v);
            }
        }
        return sanitized.toArray(new String[0]);
    }

    static String sanitizeChainResultName(String chain) {
        String trimmedChain = StringUtils.trimToNull(chain);
        if (trimmedChain == null || !ALLOWED_CHAIN_RESULT_NAMES.contains(trimmedChain)) {
            return null;
        }
        return trimmedChain;
    }

    static boolean isAllowedInternalRedirectChain(String chain) {
        return CASE_MANAGEMENT_LIST_CHAIN.equals(StringUtils.trimToEmpty(chain));
    }

    static String caseManagementListRedirectUrl(String contextPath) {
        String redirectUrl = StringUtils.defaultString(contextPath) + CASE_MANAGEMENT_LIST_REDIRECT_PATH;
        if (!RedirectValidationUtils.isValidRelativeRedirect(redirectUrl)) {
            throw new IllegalArgumentException("Unsafe case-management redirect context path");
        }
        return redirectUrl;
    }

    static String resolveReporterProgramTeamId(AdmissionManager admissionManager,
                                               String programNo, String demographicNo) {
        if (!NumberUtils.isParsable(programNo) || !NumberUtils.isParsable(demographicNo)) {
            return "0";
        }
        int parsedProgramNo = Integer.parseInt(programNo);
        int parsedDemographicNo = Integer.parseInt(demographicNo);
        if (parsedProgramNo <= 0 || parsedDemographicNo <= 0) {
            return "0";
        }
        try {
            Admission admission = admissionManager.getAdmission(String.valueOf(parsedProgramNo), parsedDemographicNo);
            if (admission == null || admission.getTeamId() == null) {
                return "0";
            }
            return String.valueOf(admission.getTeamId());
        } catch (Exception e) {
            logger.error("Error resolving reporter program team admission lookup (programNoPresent={}, demographicNoPresent={}): {}",
                    StringUtils.isNotBlank(programNo), StringUtils.isNotBlank(demographicNo),
                    LogSafe.exceptionTrace(e));
            return "0";
        }
    }

    static CaseManagementNote restoreDraftNote(CaseManagementNote original, String draftText,
                                               String providerNo, String demographicNo) {
        CaseManagementNote restored = original;
        if (restored == null) {
            restored = new CaseManagementNote();
            restored.setProviderNo(providerNo);
            Provider provider = new Provider();
            provider.setProviderNo(providerNo);
            restored.setProvider(provider);
            restored.setDemographic_no(demographicNo);
        } else if (!Objects.equals(demographicNo, restored.getDemographic_no())) {
            throw new SecurityException("Draft references a note outside this patient chart");
        } else {
            restored = original.copyForRevision();
            restored.setId(original.getId());
        }
        restored.setNote(draftText == null ? "" : draftText);
        return restored;
    }

    static int resolveNoteAppointmentNo(CaseManagementNote note, String requestAppointmentNo,
                                        String sessionAppointmentNo,
                                        IntFunction<Appointment> findAppointment) {
        if (note.getId() != null && note.getId() > 0) {
            return note.getAppointmentNo();
        }
        String candidate = requestAppointmentNo != null ? requestAppointmentNo : sessionAppointmentNo;
        if (candidate == null || !candidate.matches("[0-9]{1,9}") || "0".equals(candidate)) {
            return 0;
        }
        int appointmentNo = Integer.parseInt(candidate);
        Appointment appointment = findAppointment.apply(appointmentNo);
        if (appointment == null || !String.valueOf(appointment.getDemographicNo()).equals(note.getDemographic_no())) {
            return 0;
        }
        return appointmentNo;
    }

    static String issueIdentity(CaseManagementIssue issue) {
        return Objects.toString(issue.getId(), "") + ":" + issue.getIssue_id();
    }

    static CheckBoxBean findIssueMutationTarget(HttpServletRequest request,
                                                List<CheckBoxBean> checklist, String parameter) {
        String[] values = request.getParameterValues(parameter);
        if (checklist == null || values == null || values.length != 1) {
            return null;
        }
        try {
            Long id = Long.valueOf(StringUtils.substringBefore(values[0], ":"));
            if (id > 0) {
                for (CheckBoxBean entry : checklist) {
                    if (entry != null && entry.getIssue() != null && id.equals(entry.getIssue().getId())) {
                        return entry;
                    }
                }
            }
        } catch (NumberFormatException _) {
            // Refuse malformed or overflowing ids before attempting a write.
        }
        return null;
    }

    static boolean matchesRenderedIssueChecklist(HttpServletRequest request, List<CheckBoxBean> checklist) {
        String[] rendered = request.getParameterValues("renderedIssueIdentity");
        if (rendered == null) {
            return CollectionUtils.isEmpty(checklist) && request.getParameterMap().keySet().stream()
                    .noneMatch(name -> name.startsWith("issueCheckList[") && name.endsWith("].checked"));
        }
        int size = checklist == null ? 0 : checklist.size();
        if (rendered.length != size + 1 || !"".equals(rendered[0])) {
            return false;
        }
        for (int index = 0; index < size; index++) {
            if (!issueIdentity(checklist.get(index).getIssue()).equals(rendered[index + 1])) {
                return false;
            }
        }
        return true;
    }

    static boolean containsIssue(List<CaseManagementIssue> issuelist, CaseManagementIssue issue) {
        return indexOfIssue(issuelist, issue) >= 0;
    }

    static int indexOfIssue(List<CaseManagementIssue> issuelist, CaseManagementIssue issue) {
        for (int i = 0; i < issuelist.size(); i++) {
            CaseManagementIssue tempIssue = issuelist.get(i);
            if (tempIssue == issue || (tempIssue.getId() != null && tempIssue.getId().equals(issue.getId()))) {
                return i;
            }
        }
        return -1;
    }

    static void copyIssueDisplayToCaseManagementIssue(CaseManagementIssue caseManagementIssue,
                                                      IssueDisplay issueDisplay) {
        caseManagementIssue.setAcute("acute".equals(issueDisplay.acute));
        caseManagementIssue.setCertain("certain".equals(issueDisplay.certain));
        caseManagementIssue.setMajor("major".equals(issueDisplay.major));
        caseManagementIssue.setResolved("resolved".equals(issueDisplay.resolved));
    }

    static IssueDisplay withChosenMarks(HttpServletRequest request, int index, IssueDisplay listed) {
        if (!listed.isWriteAccess()) {
            return listed;
        }
        String field = "issueCheckList[" + index + "].issueDisplay.";
        IssueDisplay chosen = new IssueDisplay(listed);
        chosen.setAcute(oneOf(request.getParameter(field + "acute"), "acute", "chronic", listed.getAcute()));
        chosen.setCertain(oneOf(request.getParameter(field + "certain"), "certain", "uncertain", listed.getCertain()));
        chosen.setMajor(oneOf(request.getParameter(field + "major"), "major", "not major", listed.getMajor()));
        chosen.setResolved(oneOf(request.getParameter(field + "resolved"), "resolved", "unresolved", listed.getResolved()));
        return chosen;
    }

    private static String oneOf(String sent, String first, String second, String otherwise) {
        return first.equals(sent) || second.equals(sent) ? sent : otherwise;
    }

    static void removeRepeatedIssues(List<CheckBoxBean> entries) {
        Map<Long, CheckBoxBean> rows = new HashMap<>();
        entries.removeIf(entry -> {
            Long row = entry.getIssue().getId();
            CheckBoxBean first = row == null ? null : rows.putIfAbsent(row, entry);
            if (first == null) {
                return false;
            }
            if ("on".equals(entry.getChecked())) {
                first.setChecked("on");
            }
            first.setUsed(first.isUsed() || entry.isUsed());
            return true;
        });
    }

    static void showStatus(IssueDisplay display, CaseManagementIssue issue) {
        display.setAcute(issue.isAcute() ? "acute" : "chronic");
        display.setCertain(issue.isCertain() ? "certain" : "uncertain");
        display.setMajor(issue.isMajor() ? "major" : "not major");
        display.setResolved(issue.isResolved() ? "resolved" : "unresolved");
    }

    static void showDiagnosis(IssueDisplay display, Issue diagnosis) {
        display.setCode(diagnosis.getCode());
        display.setCodeType(diagnosis.getType());
        display.setDescription(diagnosis.getDescription());
    }

    static CaseManagementIssue copyIssueForRevision(CaseManagementIssue issue) {
        CaseManagementIssue copy = new CaseManagementIssue(issue);
        copy.setId(issue.getId());
        copy.setProgram_id(issue.getProgram_id());
        copy.setNotes(new HashSet<>());
        return copy;
    }

    static CaseManagementIssue prepareCaseIssue(String demographicNo, Issue iss, Integer programId) {
        CaseManagementIssue cIssue = new CaseManagementIssue();
        cIssue.setAcute(false);
        cIssue.setCertain(false);
        cIssue.setDemographic_no(Integer.valueOf(demographicNo));
        cIssue.setIssue_id(iss.getId());
        cIssue.setIssue(iss);
        cIssue.setMajor(false);
        cIssue.setNotes(new HashSet<>());
        cIssue.setResolved(false);
        cIssue.setType(iss.getRole());
        cIssue.setUpdate_date(new Date());
        cIssue.setProgram_id(programId);
        return cIssue;
    }

    static Map<Long, CaseManagementIssue> convertIssueListToMap(List<CaseManagementIssue> issueList) {
        Map<Long, CaseManagementIssue> map = new HashMap<>();
        for (CaseManagementIssue issue : issueList) {
            map.put(issue.getIssue().getId(), issue);
        }
        return map;
    }

    static void setChecked(List<CheckBoxBean> checkedlist, int id) {
        for (CheckBoxBean checkBoxBean : checkedlist) {
            if (checkBoxBean.getIssue().getId().intValue() == id) {
                checkBoxBean.setChecked("on");
                break;
            }
        }
    }

    static String removeCurrentIssue(String noteString) {
        noteString = noteString.replace("\r\n", "\n");
        noteString = noteString.replace("\r", "\n");
        String rt = noteString;
        int index = noteString.indexOf("\n[" + RELATE_ISSUE_STRING);
        if (index >= 0) {
            String begString = noteString.substring(0, index);
            String endString = noteString.substring(index);
            endString = endString.substring(endString.indexOf("]\n") + 2);
            rt = begString + endString;
        }
        return rt;
    }

    static String createIssueString(Set<CaseManagementIssue> issuelist) {
        if (issuelist.isEmpty()) {
            return "";
        }
        StringBuilder rt = new StringBuilder("\n[").append(RELATE_ISSUE_STRING);
        Iterator<CaseManagementIssue> itr = issuelist.iterator();
        while (itr.hasNext()) {
            CaseManagementIssue iss = itr.next();
            rt.append('\n').append(iss.getIssue().getDescription()).append("\t\t\n");
            rt.append(iss.isCertain() ? "certain  " : "uncertain  ");
            rt.append(iss.isAcute() ? "acute  " : "chronic  ");
            rt.append(iss.isMajor() ? "major  " : "not major  ");
            rt.append(iss.isResolved() ? "resolved" : "unresolved");
        }
        return rt.append("]\n").toString();
    }

    static boolean isIssuesConflict(RuntimeException failure) {
        return failure instanceof PatientIssuesChangedException || StaleNoteRevisionException.isConflict(failure);
    }

    static void markIssuesChanged(HttpServletResponse response) {
        response.setHeader("X-Carlos-Issues-Changed", "true");
    }

    static boolean isIssueNumber(String value) {
        return value != null && value.matches("[0-9]{1,18}");
    }

    static boolean isPositiveIssueId(String value) {
        return isIssueNumber(value) && Long.parseLong(value) > 0;
    }

    static void publishCommittedEditor(HttpSession session, String key,
                                       CaseManagementEntryFormBean expected,
                                       CaseManagementEntryFormBean committed) {
        synchronized (org.springframework.web.util.WebUtils.getSessionMutex(session)) {
            if (session.getAttribute(key) == expected) {
                // nosemgrep: tainted-session-from-http-request, tainted-session-from-http-request-deepsemgrep -- committed form retains its authenticated chart context and current editor identity
                session.setAttribute(key, committed);
            }
        }
    }
}
