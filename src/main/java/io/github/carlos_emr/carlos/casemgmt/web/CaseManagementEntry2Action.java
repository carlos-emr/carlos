/**
 * Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
 */

package io.github.carlos_emr.carlos.casemgmt.web;

import io.github.carlos_emr.carlos.security.NoteLockSessionHandoff;
import io.github.carlos_emr.carlos.casemgmt.common.ChartEditorForms;
import io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext;

import io.github.carlos_emr.carlos.casemgmt.common.ChartSessionKeys;
import io.github.carlos_emr.carlos.casemgmt.common.NoteAuditData;
import io.github.carlos_emr.carlos.casemgmt.dao.*;
import io.github.carlos_emr.carlos.casemgmt.model.*;
import io.github.carlos_emr.carlos.commn.dao.*;
import io.github.carlos_emr.carlos.commn.model.*;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.*;
import org.apache.struts2.ActionSupport;
import io.github.carlos_emr.carlos.model.security.Secrole;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.module.SimpleModule;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.math.NumberUtils;
import org.apache.logging.log4j.Logger;
import org.apache.struts2.ServletActionContext;
import org.apache.struts2.action.SessionAware;
import org.apache.struts2.interceptor.parameter.StrutsParameter;
import io.github.carlos_emr.carlos.PMmodule.dao.ProgramAccessDAO;
import io.github.carlos_emr.carlos.PMmodule.dao.ProgramProviderDAO;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.PMmodule.model.DefaultRoleAccess;
import io.github.carlos_emr.carlos.PMmodule.model.Program;
import io.github.carlos_emr.carlos.PMmodule.model.ProgramAccess;
import io.github.carlos_emr.carlos.PMmodule.model.ProgramProvider;
import io.github.carlos_emr.carlos.daos.security.SecroleDao;
import io.github.carlos_emr.carlos.PMmodule.service.AdmissionManager;
import io.github.carlos_emr.carlos.PMmodule.service.ProgramManager;
import io.github.carlos_emr.carlos.PMmodule.service.ProviderManager;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.casemgmt.service.NoteLockLostException;
import io.github.carlos_emr.carlos.casemgmt.service.StaleNoteRevisionException;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementPrint;
import io.github.carlos_emr.carlos.casemgmt.service.ChartPrintDateRange;
import io.github.carlos_emr.carlos.casemgmt.service.ClientImageManager;
import io.github.carlos_emr.carlos.casemgmt.web.CaseManagementViewAction.IssueDisplay;
import io.github.carlos_emr.carlos.casemgmt.web.formbeans.CaseManagementEntryFormBean;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.managers.TicklerManager;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.context.support.WebApplicationContextUtils;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.appt.ApptStatusData;
import io.github.carlos_emr.carlos.form.JSONUtil;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.encounter.data.EctProgram;
import io.github.carlos_emr.carlos.encounter.pageUtil.EctSessionBean;
import io.github.carlos_emr.carlos.encounter.pageUtil.EncounterPatientContext;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.util.UtilDateUtilities;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;
import java.io.InputStream;
import java.io.PrintWriter;
import java.io.Serializable;
import java.text.ParseException;
import java.util.*;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

public class CaseManagementEntry2Action extends ActionSupport implements SessionAware {

    HttpServletRequest request = ServletActionContext.getRequest();
    HttpServletResponse response = ServletActionContext.getResponse();
    private static Logger logger = MiscUtils.getLogger();

    private transient CaseManagementNoteDAO caseManagementNoteDao;
    private transient CaseManagementIssueDAO caseManagementIssueDao;
    private transient CaseManagementNoteExtDAO caseManagementNoteExtDao;
    private transient IssueDAO issueDao;
    private transient CasemgmtNoteLockDao casemgmtNoteLockDao;
    private transient TicklerManager ticklerManager;
    private transient SecurityInfoManager securityInfoManager;

    
    private static final ObjectMapper objectMapper = new ObjectMapper();

    /** Fixed date patterns used in this action; formatters are cached per-thread by {@link CachedDateFormats}. */
    private static final String DD_MMM_YYYY_HMM_PATTERN = "dd-MMM-yyyy H:mm";
    private static final String DD_MMM_YYYY_PATTERN = "dd-MMM-yyyy";
    private static final String HEADER_PATTERN = "yyyy-MM-dd.HH.mm.ss";
    private static final String YYYY_MM_DD_PATTERN = "yyyy-MM-dd";
    private static final String YYYY_MM_DD_HHMM_PATTERN = "yyyy-MM-dd HH:mm";
    /** Request attribute set when a save is refused for an unreadable encounter date (closeWithError.jsp). */
    static final String OBSERVATION_DATE_REJECTED = "observationDateRejected";
    private static final String NOTE_INPUT_REJECTED = "noteInputRejected";
    private static final String NOTE_LOCK_SESSION_PREFIX = "casemgmtNoteLock";
    private static final String CASE_MANAGEMENT_LIST_CHAIN = "list";
    @SuppressWarnings("java:S1075") // fixed allowlist target; making this configurable would weaken redirect hardening
    private static final String CASE_MANAGEMENT_LIST_REDIRECT_PATH = "/CaseManagementView?method=view";
    private static final int REMOVED_ISSUE_MESSAGE_OVERHEAD = 64;

    private boolean requireNotePost() {
        if ("POST".equals(request.getMethod())) {
            return true;
        }
        response.setHeader("Allow", "POST");
        response.setStatus(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        return false;
    }

    private static String appendRemovedIssueMessage(String noteText, Locale locale, ResourceBundle props, CharSequence issueNames) {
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

    static {
        SimpleModule module = new SimpleModule();
        module.addSerializer(java.sql.Date.class, new JsDateSerializer());
        objectMapper.registerModule(module);
    }

    static final Set<String> POST_ONLY_METHODS = Set.of(
            "save", "saveAndExit", "autosave", "cancel", "ajaxsave",
            "issueNoteSave", "issueNoteSaveJson", "ticklerSaveNote",
            "isNoteEdited", "updateNoteLock", "renewNoteLock", "releaseNoteLock",
            "makeIssue", "issueAdd", "submitChangeDiagnosis", "ajaxChangeDiagnosis",
            "issueChange", "issueDelete");

    // Whitelist for the 'from' request parameter — only "casemgmt" is a known valid value
    private static final Set<String> ALLOWED_FROM_VALUES = Set.of("casemgmt");

    // Whitelist for the 'note_sort' request parameter — matches values used in sortNotes/sortNotes_old
    private static final Set<String> ALLOWED_NOTE_SORT_VALUES = Set.of(
            "observation_date_asc", "observation_date_desc",
            "providerName", "programName", "roleName", "update_date");

    private static final String ISSUE_LIST_AJAX_RESULT = "issueList_ajax";
    /**
     * Request parameter naming the patient issue (casemgmt_issue id) an issue change, delete or
     * re-code targets. The page captures it when the user clicks; a list position is never trusted,
     * because an editor refresh can rebuild and reorder the session's issue list (#6090).
     */
    static final String CASE_ISSUE_ID_PARAM = "caseIssueId";
    /** The single issue attribute an issue-change click sets, and its strict true/false value. */
    static final String ISSUE_FIELD_PARAM = "issueField";
    static final String ISSUE_VALUE_PARAM = "issueValue";
    /** Issue attribute names, as the editor posts them and as IssueDisplay shows a set flag. */
    private static final String ISSUE_ACUTE = "acute";
    private static final String ISSUE_CERTAIN = "certain";
    private static final String ISSUE_MAJOR = "major";
    private static final String ISSUE_RESOLVED = "resolved";
    private static final Set<String> ISSUE_CHANGE_FIELDS = Set.of(ISSUE_ACUTE, ISSUE_CERTAIN, ISSUE_MAJOR, ISSUE_RESOLVED);
    private static final Set<String> ALLOWED_CHAIN_RESULT_NAMES = Set.of("list", "view", ISSUE_LIST_AJAX_RESULT);
    private static final Set<String> NOTE_WRITE_METHODS = Set.of(
            "issueNoteSave", "issueNoteSaveJson", "ajaxsave", "save", "saveAndExit", "ticklerSaveNote");
    private static final Set<String> NOTE_LOCK_METHODS = Set.of("isNoteEdited", "updateNoteLock", "renewNoteLock");
    public static final String DRAFT_ID_HEADER = "X-Carlos-Encounter-Draft-Id";
    private static final String AUTHORIZED_NOTE_PROGRAM = CaseManagementEntry2Action.class.getName() + ".authorizedNoteProgram";
    /**
     * Suffix of the session key that holds the forms read-only GETs display, one per note and the most
     * recent {@link #MAX_READER_FORMS} of them. They are kept apart from the active editor's form (under
     * {@link ChartProgramContext#formKey}), so reading a note never replaces the form of a note this
     * session is editing, and two windows reading different notes of one chart each keep their own;
     * Edit binds the reader's form to the active editor only once it succeeds (#6132).
     */
    public static final String READER_FORM_SUFFIX = ".readers";
    /** How many notes' reader forms a session keeps per chart: the least recently opened is dropped. */
    static final int MAX_READER_FORMS = 8;
    /** Request attribute carrying the form the classic page displays for a read-only GET. */
    public static final String READER_FORM_ATTRIBUTE = CaseManagementEntry2Action.class.getName() + ".readerForm";
    /** Request attribute the classic page reads: this session's server-verified lock owns the note it renders. */
    public static final String NOTE_LOCK_OWNED_ATTRIBUTE = "noteLockOwnedByThisSession";
    /**
     * Request parameter naming one classic Edit attempt: 32 lowercase hex digits the page draws when the
     * clinician chooses Edit. Edit and the page's Cancel both send it, so the server gives back exactly
     * the lock that attempt created, even when the answer to Edit was lost (#6132).
     */
    static final String EDIT_ATTEMPT_PARAM = "editAttempt";
    /** Request attribute: the Edit attempt a page rendered again after a Save continues, for its Cancel. */
    public static final String EDIT_ATTEMPT_ATTRIBUTE = "noteEditAttempt";
    /** Session key of the classic Edit attempts this session has seen, by patient and attempt. */
    private static final String EDIT_ATTEMPTS_KEY = CaseManagementEntry2Action.class.getName() + ".editAttempts";
    /**
     * Beyond this many Edit attempts a session forgets its oldest settled ones (over, with nothing left to
     * give back: cancelled, refused, or saved and exited). An attempt whose lock may still stand is kept.
     */
    static final int MAX_EDIT_ATTEMPTS = 32;
    /**
     * The most Edit attempts a session keeps whatever their state; only a memory bound. Reaching it takes
     * that many editors left open or give-backs still failing in one session.
     */
    static final int MAX_EDIT_ATTEMPTS_KEPT = 256;
    private static final java.util.regex.Pattern EDIT_ATTEMPT_FORMAT = java.util.regex.Pattern.compile("[0-9a-f]{32}");

    public String execute() throws Exception {
        String operation = request.getParameter("method") != null ? request.getParameter("method")
                : (String) request.getAttribute("method");
        if ("releaseNoteLock".equals(operation) && !requireNoteReleasePost()) return NONE;
        if (NOTE_LOCK_METHODS.contains(operation == null ? "" : operation) && !requireNoteLockAccess()) return NONE;
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (loggedInInfo == null) {
            logger.error("Illegal operation! Empty user session");
            return null;
        }

        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_demographic", "r", null)) {
            throw new SecurityException("missing required security object (_demographic)");
        }

        if (NOTE_WRITE_METHODS.contains(operation == null ? "" : operation) && !requireNoteWriteAccess()) {
            return NONE;
        }
        if (Set.of("makeIssue", "issueAdd", "issueDelete", "issueChange",
                "submitChangeDiagnosis", "ajaxChangeDiagnosis").contains(operation == null ? "" : operation)) {
            if (!requireIssueWriteAccess()) return NONE;
        }
        if (!restoreFromSession()) return NONE;

        String result = dispatchRequest();
        if ("view".equals(result)) {
            prepareBillingUrl(getDemographicNo(request));
            markNoteLockOwned(getDemographicNo(request));
        }
        return result;
    }

    /** Refuse note writes before restoring or mutating a patient-scoped session form. */
    private boolean requireNoteWriteAccess() {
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
        if (!requireProgramNoteWriteAccess(login, patient, program)) return false;
        request.setAttribute(AUTHORIZED_NOTE_PROGRAM, program);
        request.setAttribute("casemgmt_DemoNo", patient);
        return true;
    }

    /** Lock probes can create rows, and recovery changes their owner session. */
    private boolean requireNoteLockAccess() {
        if (!requireNoteWriteAccess()) return false;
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
    private Long authorizedNoteLockReference(String value, String patient, LoggedInInfo login) {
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
            if (!authorizeEditorNoteReference(login, patient, program, note)) return null;
        }
        return noteId;
    }

    /** Program read-only rights constrain module write grants in every note editor. */
    private boolean requireProgramNoteWriteAccess(LoggedInInfo login, String patient, String program) {
        if (caseManagementMgr.hasAccessRight("note-read-only", "access",
                login.getLoggedInProviderNo(), patient, program)) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            return false;
        }
        return true;
    }

    /** Match the issue editor's permission and enforce access before session or database writes. */
    private boolean requireIssueWriteAccess() {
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
                || !securityInfoManager.hasPrivilege(user, "_demographic", "r", demographicNo)
                || !securityInfoManager.hasPrivilege(user, "_casemgmt.issues", "w", demographicNo)
                || !securityInfoManager.isAllowedAccessToPatientRecord(user, patient)) {
            throw new SecurityException("missing required sec object (_casemgmt.issues)");
        }
        // Read only this session's existing form after numeric patient validation and record authorization;
        // the note/issue owners are checked below before any mutation. No request value is stored here.
        // nosemgrep: tainted-session-from-http-request, tainted-session-from-http-request-deepsemgrep
        CaseManagementEntryFormBean form = (CaseManagementEntryFormBean) request.getSession().getAttribute(ChartProgramContext.formKey(request, demographicNo));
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

    /** Authorize the current stored issue, rather than a rendered/session permission snapshot. */
    private void requireCurrentIssueWriteAccess(CaseManagementIssue current, String patient) {
        LoggedInInfo user = LoggedInInfo.getLoggedInInfoFromSession(request);
        int programId = currentIssueProgram(user);
        if (current == null || !Integer.valueOf(patient).equals(current.getDemographic_no())
                || !caseManagementMgr.canWriteIssue(user, current, programId)) {
            throw new SecurityException("missing required sec object (_casemgmt.issues)");
        }
    }

    private int currentIssueProgram(LoggedInInfo user) {
        String program = ChartProgramContext.resolve(request);
        if (program == null || program.isBlank()) {
            program = new EctProgram(request.getSession()).getProgram(user.getLoggedInProviderNo());
        }
        return Integer.parseInt(program);
    }

    /**
     * The caller's login. {@link #execute()} already answers a session without one before it
     * dispatches, but these methods are public and reached directly in tests and by legacy
     * callers, so refuse here instead of failing with a NullPointerException.
     */
    private LoggedInInfo requireLoggedInInfo() {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (loggedInInfo == null) {
            throw new SecurityException("missing required sec object (_demographic)");
        }
        return loggedInInfo;
    }

    /** Check the replacement role before mutating either the stored issue or the session. */
    private void requireReplacementIssueWriteAccess(CaseManagementIssue current, Issue replacement) {
        CaseManagementIssue candidate = copyIssueForRevision(current);
        candidate.setIssue(replacement);
        candidate.setIssue_id(replacement.getId());
        candidate.setType(replacement.getType());
        LoggedInInfo user = requireLoggedInInfo();
        if (!caseManagementMgr.canWriteIssue(user, candidate, currentIssueProgram(user))) {
            throw new SecurityException("missing required sec object (_casemgmt.issues)");
        }
    }

    private String dispatchRequest() throws Exception {
        String method = request.getParameter("method") != null ? request.getParameter("method") : (String) request.getAttribute("method");
        if (method != null && POST_ONLY_METHODS.contains(method) && !"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST");
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }

        if ("setUpMainEncounter".equals(method)) {
            return setUpMainEncounter();
        } else if ("isNoteEdited".equals(method)) {
            return isNoteEdited();
        } else if ("updateNoteLock".equals(method)) {
            return updateNoteLock();
        } else if ("renewNoteLock".equals(method)) {
            return renewNoteLock();
        } else if ("issueNoteSaveJson".equals(method)) {
            return issueNoteSaveJson();
        } else if ("issueNoteSave".equals(method)) {
            return issueNoteSave();
        } else if ("save".equals(method)) {
            return save();
        } else if ("ajaxsave".equals(method)) {
            return ajaxsave();
        } else if ("releaseNoteLock".equals(method)) {
            return releaseNoteLock();
        } else if ("saveAndExit".equals(method)) {
            return saveAndExit();
        } else if ("cancel".equals(method)) {
            return cancel();
        } else if ("exit".equals(method)) {
            return exit();
        } else if ("addNewIssue".equals(method)) {
            return addNewIssue();
        } else if ("issueList".equals(method)) {
            return issueList();
        } else if ("issueSearch".equals(method)) {
            return issueSearch();
        } else if ("makeIssue".equals(method)) {
            return makeIssue();
        } else if ("issueAdd".equals(method)) {
            return issueAdd();
        } else if ("changeDiagnosis".equals(method)) {
            return changeDiagnosis();
        } else if ("submitChangeDiagnosis".equals(method)) {
            return submitChangeDiagnosis();
        } else if ("ajaxChangeDiagnosis".equals(method)) {
            return ajaxChangeDiagnosis();
        } else if ("issueDelete".equals(method)) {
            return issueDelete();
        } else if ("issueChange".equals(method)) {
            return issueChange();
        } else if ("notehistory".equals(method)) {
            return notehistory();
        } else if ("issuehistory".equals(method)) {
            return issuehistory();
        } else if ("history".equals(method)) {
            return history();
        } else if ("autosave".equals(method)) {
            return autosave();
        } else if ("restore".equals(method)) {
            return restore();
        } else if ("cleanup".equals(method)) {
            return cleanup();
        } else if ("displayNotes".equals(method)) {
            return displayNotes();
        } else if ("print".equals(method)) {
            return print();
        } else if ("ticklerSaveNote".equals(method)) {
            return ticklerSaveNote();
        } else if ("ticklerGetNote".equals(method)) {
            return ticklerGetNote();
        }

        // Defaulting to edit method
        return edit();
    }

    static Integer parseEncounterMessageId(String value) {
        if (StringUtils.isBlank(value)) return null;
        int id = Integer.parseInt(value);
        if (id <= 0) throw new NumberFormatException("Message ID must be positive");
        return id;
    }

    private boolean requireNoteReleasePost() {
        if ("POST".equals(request.getMethod())) return true;
        response.setHeader("Allow", "POST");
        response.setStatus(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        return false;
    }

    /**
     * Prepares the chart page, loading a nonblank msgId for the current demographic into
     * the encounterMessage request attribute after access/link checks.
     * @return chart layout result, or NONE after a controlled invalid/missing-message response
     * @throws java.io.IOException if sending an error response fails
     */
    public String setUpMainEncounter() throws java.io.IOException {
        String demono = getDemographicNo(request);
        Integer messageId;
        try {
            messageId = parseEncounterMessageId(request.getParameter("msgId"));
        } catch (NumberFormatException _) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Invalid encounter message ID");
            return NONE;
        }
        if (messageId != null) {
            try {
                String text = SpringUtils.getBean(io.github.carlos_emr.carlos.messenger.service.MessageEncounterService.class)
                        .load(LoggedInInfo.getLoggedInInfoFromSession(request), messageId, Integer.parseInt(demono));
                request.setAttribute("encounterMessage", text);
            } catch (IllegalArgumentException _) {
                response.sendError(HttpServletResponse.SC_NOT_FOUND, "Encounter message no longer exists");
                return NONE;
            }
        }
        logger.debug("client Image?");

        //get client image
        ClientImage img = clientImageMgr.getClientImage(Integer.parseInt(demono));
        if (img != null) {
            request.setAttribute("image_exists", "true");
            request.setAttribute("demographicNo", demono);
        }
        return "setUpMainEncounterPage";
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    public String edit() throws Exception {
        logger.debug("Edit Starts");
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        String providerNo = loggedInInfo.getLoggedInProviderNo();

        long start = System.currentTimeMillis();
        long beginning = start;
        long current = 0;
        HttpSession session = request.getSession();
        if (session == null || session.getAttribute("userrole") == null) {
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
                return NONE;
            }
            if (previousNoteId < 0) {
                response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
                return NONE;
            }
        }

        CaseManagementEntryFormBean cform = new CaseManagementEntryFormBean();
        cform.setChain("");
        request.setAttribute("change_flag", "false");
        request.setAttribute("from", "casemgmt");

        logger.debug("Get demo and providers no");
        String demono = getDemographicNo(request);
        Integer demographicNo = Integer.parseInt(demono);
        // Opening the editor by GET (a link, a note search result) only reads. The note lock and an
        // old note's history are stored when the chart editor opens by POST. The classic editor
        // requests its lock separately when the clinician chooses Edit.
        boolean opensForEditing = "POST".equals(request.getMethod());
        current = System.currentTimeMillis();
        logger.debug("Get demo and providers no " + String.valueOf(current - start));
        start = current;

        String programIdString = ChartProgramContext.resolve(request);
        Integer programId = null;
        try {
            programId = Integer.parseInt(programIdString);
        } catch (Exception e) {
            logger.warn("Unable to parse encounter program identifier ({})", e.getClass().getSimpleName());
        }

        request.setAttribute("demoName", getDemoName(demono));
        request.setAttribute("demoAge", getDemoAge(demono));
        request.setAttribute("demoDOB", getDemoDOB(demono));

        /* process the request from other module */
        if (!"casemgmt".equalsIgnoreCase(request.getParameter("from"))) {

            // no demographic number, no page
            if (request.getParameter("demographicNo") == null || "".equals(request.getParameter("demographicNo"))) {
                return "NoDemoERR";
            }
            request.setAttribute("from", "");
        }

        /* prepare url for billing */
        if (request.getParameter("from") != null) {
            request.setAttribute("from", sanitizeFromParam(request.getParameter("from")));
        }

        prepareBillingUrl(demono);

        /* remove this patient's remembered echart string; other open charts keep theirs */
        session.removeAttribute(ChartSessionKeys.lastSavedNoteText(demono)); // nosemgrep: tainted-session-from-http-request, tainted-session-from-http-request-deepsemgrep -- ChartSessionKeys accepts only a digits-only patient number

        logger.debug("Get Issues and filter them");
        current = System.currentTimeMillis();
        logger.debug("Get Issues and filter them " + String.valueOf(current - start));
        start = current;

        cform.setDemoNo(demono);
        CaseManagementNote note = null;
        // The provider's unsaved text, when this chart opens on a restored draft.
        String restoredDraft = null;
        String savedText = "";

        String nId = request.getParameter("noteId");
        int requestedNoteId = 0;
        if (StringUtils.isNotBlank(nId) && !"null".equalsIgnoreCase(nId)) {
            try {
                requestedNoteId = Integer.parseInt(nId);
            } catch (NumberFormatException invalidNoteId) {
                response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
                return NONE;
            }
        }
        String forceNote = request.getParameter("forceNote");
        if (forceNote == null) forceNote = "false";

        logger.debug("NoteId {}", LogSafe.sanitize(nId));

        CaseManagementTmpSave tmpsavenote = caseManagementMgr.getTmpSave(providerNo, demono, programIdString);
        current = System.currentTimeMillis();
        logger.debug("Get tmp note " + String.valueOf(current - start));
        start = current;

        logger.debug("Get Note for editing");

        // create a new note
        if (request.getParameter("note_edit") != null && request.getParameter("note_edit").equals("new")) {
            logger.debug("NEW NOTE GENERATED");
            request.setAttribute("newNote", "true"); // nosemgrep: tainted-session-from-http-request, tainted-session-from-http-request-deepsemgrep
            request.setAttribute("issueStatusChanged", "false"); // nosemgrep: tainted-session-from-http-request, tainted-session-from-http-request-deepsemgrep
            request.setAttribute("newNoteIdx", request.getParameter("newNoteIdx"));

            note = new CaseManagementNote();
            note.setProviderNo(providerNo);
            Provider prov = new Provider();
            prov.setProviderNo(providerNo);
            note.setProvider(prov);
            note.setDemographic_no(demono);

            if (!CarlosProperties.getInstance().isPropertyActive("encounter.empty_new_note")) {
                this.insertReason(request, note);
            } else {
                note.setNote("");
                note.setEncounter_type("");
            }

            EctSessionBean bean = EncounterPatientContext.findEncounter(request, demono);
            String encType = request.getParameter("encType");

            if (encType == null || encType.equals("")) {
                note.setEncounter_type("");
            } else {
                note.setEncounter_type(encType);
            }
            if (StringUtils.isBlank(encType) && bean != null && StringUtils.isNotBlank(bean.encType)) {
                note.setEncounter_type(bean.encType);
            }

            // A current-editor reconciliation must not erase its recoverable draft.
            if (!"true".equals(request.getParameter("preserveIssueEditor"))) {
                resetTemp(providerNo, demono, programIdString);
            }

        }
        // A ranked clinic draft can belong to a different editor for this patient.
        else if (tmpsavenote != null && !forceNote.equals("true")
                && (requestedNoteId <= 0 || Objects.equals(tmpsavenote.getNoteId(), requestedNoteId))) {
            logger.debug("tempsavenote is NOT NULL");
            CaseManagementNote original = tmpsavenote.getNoteId() != null && tmpsavenote.getNoteId() > 0
                    ? caseManagementMgr.getNote(String.valueOf(tmpsavenote.getNoteId())) : null;
            if (original != null && !authorizeEditorNoteReference(loggedInInfo, demono, programIdString, original)) return NONE;
            note = restoreDraftNote(original, tmpsavenote.getNote(), providerNo, demono);
            restoredDraft = note.getNote();
            if (original != null) savedText = StringUtils.defaultString(original.getNote());
            if (tmpsavenote.getId() != null) {
                request.setAttribute("encounterDraftId", tmpsavenote.getId());
                response.setHeader(DRAFT_ID_HEADER, tmpsavenote.getId().toString());
            }
            if (original == null) {
                // Keep the draft text even if its original note no longer exists. Render it
                // as a new note so the save and lock paths do not reuse the orphaned ID.
                request.setAttribute("newNote", "true");
                request.setAttribute("issueStatusChanged", "false");
                request.setAttribute("noteId", "0");
            } else {
                request.setAttribute("newNote", "false");
                request.setAttribute("noteId", String.valueOf(note.getId()));
            }

            logger.debug("Restored temp note id={} noteLength={}",
                    LogSafe.sanitize(String.valueOf(note.getId())),
                    note.getNote() == null ? 0 : note.getNote().length());

        }
        // get an existing non-temp note?
        else if (requestedNoteId > 0) {
            logger.debug("Using nId {} to fetch note", LogSafe.sanitize(nId));
            // nosemgrep: tainted-session-from-http-request, tainted-session-from-http-request-deepsemgrep -- value is hardcoded literal "false", not user input
            request.setAttribute("newNote", "false");
            note = caseManagementMgr.getNote(nId);
            if (note == null) {
                response.setStatus(HttpServletResponse.SC_NOT_FOUND);
                return NONE;
            }
            if (!authorizeEditorNoteReference(loggedInInfo, demono, programIdString, note)) return NONE;

            if (note.getHistory() == null || note.getHistory().equals("")) {
                keepOriginalAsHistory(note, nId, opensForEditing);
            }

        }
        // no note specified, get last unsigned
        else {
            // A hack to load last unsigned note when not specifying a particular note to edit
            // if there is no unsigned note load a new one
            if ((note = getLastSaved(request, demono, providerNo)) == null) {
                request.setAttribute("newNote", "true"); // nosemgrep: tainted-session-from-http-request, tainted-session-from-http-request-deepsemgrep
                request.setAttribute("issueStatusChanged", "false"); // nosemgrep: tainted-session-from-http-request, tainted-session-from-http-request-deepsemgrep
                note = this.makeNewNote(providerNo, demono, request);
            } else {
                if (!authorizeEditorNoteReference(loggedInInfo, demono, programIdString, note)) return NONE;
                request.setAttribute("newNote", "false"); // nosemgrep: tainted-session-from-http-request, tainted-session-from-http-request-deepsemgrep -- hardcoded literal
            }
        }
        current = System.currentTimeMillis();
        logger.debug("Get note to edit " + String.valueOf(current - start));
        start = current;

        /*
         * do the restore if(restore != null && restore.booleanValue() == true) { String tmpsavenote = this.caseManagementMgr.restoreTmpSave(providerNo,demono,programId); if(tmpsavenote != null) { note.setNote(tmpsavenote); } }
         */
        logger.debug("Set Encounter Type: {}", LogSafe.sanitize(note.getEncounter_type()));
        logger.debug("Fetched Note {}", LogSafe.sanitize(String.valueOf(note.getId())));

        logger.debug("Populate Note with editors");
        this.caseManagementMgr.getEditors(note);
        current = System.currentTimeMillis();
        logger.debug("Populate Note with editors " + String.valueOf(current - start));
        start = current;

        // put the new/retrieved not in the form object for rendering on page
        cform.setCaseNote(note);
        logger.debug("Loaded note into form id={} noteLength={}",
                LogSafe.sanitize(String.valueOf(note.getId())),
                cform.getCaseNote_note() == null ? 0 : cform.getCaseNote_note().length());
        /* set issue checked list */

        // get issues for current demographic, based on providers rights
        boolean useNewCaseMgmt = Boolean.parseBoolean((String) session.getAttribute("newCaseManagement"));

        current = System.currentTimeMillis();

        cform.setIssueCheckList(issueCheckList(useNewCaseMgmt, note, providerNo, demographicNo, programId));

        cform.setSign("off");
        cform.setIncludeIssue(includeIssueSetting(note));

        String chain = request.getParameter("chain");

        current = System.currentTimeMillis();
        logger.debug("The End of Edit " + String.valueOf(current - beginning));
        start = current;

        // A saved note loaded into the editor is audited as edit/CME note, by its id. A new note
        // that has not been saved is not: nothing was read or changed, and the row used to be
        // written with the text "null" as its note id. No row carries the note text (NoteAuditData).
        if (note.getId() != null && note.getId() > 0) {
            LogAction.addLog(LoggedInInfo.getLoggedInInfoFromSession(request).getLoggedInProviderNo(), LogConst.EDIT, LogConst.CON_CME_NOTE, String.valueOf(note.getId()), request.getRemoteAddr(), demono, NoteAuditData.describe(note));
        }

        //check to see if someone else is editing note in this chart
        String ipAddress = request.getRemoteAddr();
        Long note_id = note.getId() != null && note.getId() >= 0 ? note.getId() : 0L;
        NoteOpenLock noteOpenLock = checkNoteLockOnOpen(opensForEditing, note_id, demographicNo, providerNo, ipAddress,
                session.getId());

        // A chart replacement (previousNoteId) retires the previous editor's lock below, so the new
        // editor must hold its own lock for this session first. Only a POST takes a lock; a GET reads
        // and must not retire one either, so it is refused here too.
        CasemgmtNoteLock openedLock = noteOpenLock.lock();
        if (previousNoteId != null && (openedLock == null || noteOpenLock.lockedByAnotherProvider()
                || !Objects.equals(openedLock.getSessionId(), session.getId()))) {
            response.setStatus(HttpServletResponse.SC_CONFLICT);
            return NONE;
        }

        if (opensForEditing && noteOpenLock.lockedByAnotherProvider()) {
            note = makeNewNote(providerNo, demono, request);
            if (restoredDraft != null) {
                // The draft was this provider's unsaved edit of the note now being edited elsewhere.
                // A blank note would have its first autosave replace that draft; carry the text into
                // the new note, as is done for a draft whose note no longer exists.
                note.setNote(restoredDraft);
                savedText = "";
            }
            // Everything the form was given above described the note that is being edited
            // elsewhere. The new note is saved now, so it must not carry that note's ticked
            // issues or its include-issues setting, and the page has to treat it as a new note.
            caseManagementMgr.getEditors(note);
            cform.setCaseNote(note);
            cform.setIssueCheckList(issueCheckList(useNewCaseMgmt, note, providerNo, demographicNo, programId));
            cform.setIncludeIssue(includeIssueSetting(note));
            request.setAttribute("newNote", "true"); // nosemgrep: tainted-session-from-http-request, tainted-session-from-http-request-deepsemgrep -- a literal, not user input
            request.setAttribute("issueStatusChanged", "false"); // nosemgrep: tainted-session-from-http-request, tainted-session-from-http-request-deepsemgrep -- a literal, not user input
            note_id = 0L;
            openedLock = isNoteEdited(note_id, demographicNo, providerNo, ipAddress, session.getId());
            session.setAttribute(ChartSessionKeys.noteLockedElsewhere(demono), Boolean.TRUE); // nosemgrep: tainted-session-from-http-request, tainted-session-from-http-request-deepsemgrep -- a constant under a digits-only patient key
        }
        // The form crosses a request boundary before ChartNotesAjax renders this editor.
        // Carry only the comparison, keeping the original chart text out of the page.
        if (restoredDraft != null) {
            // When another provider holds the lock, the new editor carries this text.
            // Keep the original identity until autosave rebinds it. A paste must not
            // consume the locked note's draft as if it belonged to the new note.
            cform.trackDraft(tmpsavenote.getId());
            cform.setRestoredDraftPending(!restoredDraft.replace("\r\n", "\n").equals(savedText.replace("\r\n", "\n")));
        }
        // A successful chart replacement may open a different editor. Retire only
        // the originating editor's lock, after acquiring its replacement, and bind
        // the delete to the authenticated provider, patient and HTTP session.
        if (previousNoteId != null && !previousNoteId.equals(note_id)) {
            casemgmtNoteLockDao.removeForSession(providerNo, demographicNo, previousNoteId, session.getId());
        }
        // The legacy autosave must name the final editor note, including an unsigned
        // fallback or the new note substituted when the originally requested one is locked.
        request.setAttribute("noteId", note.getId() == null || note.getId() <= 0 ? "0" : note.getId().toString());

        String frmName = ChartProgramContext.formKey(request, demono);
        logger.debug("Stored note form id={} noteLength={}",
                LogSafe.sanitize(String.valueOf(note.getId())),
                cform.getCaseNote_note() == null ? 0 : cform.getCaseNote_note().length());
        synchronized (org.springframework.web.util.WebUtils.getSessionMutex(session)) {
            cacheNoteLock(session, demono, openedLock);
            if (opensForEditing) {
                mySessionMap.put(frmName, cform);
                ChartEditorForms.opened(request, demono);
            } else {
                // A read-only GET shows its own form. It must not replace the form of a note this
                // session holds the lock on, or that editor's Save would load this note's form
                // (#6132). Edit binds the displayed note and its form together once it succeeds.
                rememberReaderForm(frmName, cform);
                request.setAttribute(READER_FORM_ATTRIBUTE, cform);
                if (!activeEditorHoldsItsLock(demono, (CaseManagementEntryFormBean) mySessionMap.get(frmName))) {
                    mySessionMap.put(frmName, cform);
                }
            }
        }

        String fwd, finalFwd = null;
        String chainResult = sanitizeChainResultName(chain);
        if (chainResult != null) {
            fwd = chainResult;
        } else {
            if (StringUtils.isNotBlank(chain)) {
                logger.warn("Rejected invalid chain result target");
            }
            String ajax = request.getParameter("ajax");
            if (ajax != null && ajax.equalsIgnoreCase("true")) {
                fwd = ISSUE_LIST_AJAX_RESULT;
            } else {
                fwd = "view";
            }
        }

        // A one-use handoff to this patient's next note list. Keyed by patient so another chart's
        // note list neither consumes nor applies it (issue #4673).
        setOrRemove(session, ChartSessionKeys.noteFilterHandoff("note_sort", demono), sanitizeNoteSortParam(request.getParameter("note_sort")));
        setOrRemove(session, ChartSessionKeys.noteFilterHandoff("filter_roles", demono), sanitizeIdFilterArray(request.getParameterValues("filter_roles")));
        setOrRemove(session, ChartSessionKeys.noteFilterHandoff("filter_provider", demono), sanitizeIdFilterArray(request.getParameterValues("filter_providers")));
        setOrRemove(session, ChartSessionKeys.noteFilterHandoff("issues", demono), sanitizeIdFilterArray(request.getParameterValues("issues")));

        return fwd;
    }

    /** Authorizes a referenced note before its history, editor model or links can be changed. */
    private boolean authorizeEditorNoteReference(LoggedInInfo login, String patient, String program, CaseManagementNote note) {
        if (!patient.equals(note.getDemographic_no())
                || !securityInfoManager.hasPrivilege(login, "_eChart", "r", patient)
                || !securityInfoManager.hasPrivilege(login, "_casemgmt.notes", "r", patient)
                || !securityInfoManager.isAllowedAccessToPatientRecord(login, Integer.parseInt(patient))
                || !caseManagementMgr.isClientInProgramDomain(login.getLoggedInProviderNo(), patient)
                || ((program != null && !"0".equals(program) || CarlosProperties.getInstance().isFacilityFilteringEnabled())
                    && caseManagementMgr.filterNotes(login,
                    login.getLoggedInProviderNo(), List.of(note), program).isEmpty())) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            return false;
        }
        return true;
    }

    /**
     * Returns {@code value} only when it is in the {@link #ALLOWED_FROM_VALUES} whitelist;
     * otherwise returns {@code null}.  Prevents trust-boundary violations (CWE-501) when
     * the raw "from" request parameter is stored as a request/session attribute.
     */
    static String sanitizeFromParam(String value) {
        if (value == null) return null;
        return ALLOWED_FROM_VALUES.contains(value) ? value : null;
    }

    /**
     * Returns {@code value} only when it is in the {@link #ALLOWED_NOTE_SORT_VALUES} whitelist;
     * otherwise returns {@code null}.  Prevents trust-boundary violations (CWE-501) when
     * the raw "note_sort" request parameter is stored in the HttpSession.
     */
    static String sanitizeNoteSortParam(String value) {
        if (value == null) return null;
        return ALLOWED_NOTE_SORT_VALUES.contains(value) ? value : null;
    }

    /**
     * Filters an array of filter-ID strings so that only well-formed values survive.
     * <p>Accepted tokens: {@code "a"} (all), {@code "n"} (none), and digit-only strings
     * representing database primary-key IDs.  Any other value is silently dropped.
     * Returns an empty array (not {@code null}) if all values are rejected, which causes
     * {@link #setOrRemove} to clear the session attribute rather than leave stale data.
     *
     * @param values raw parameter values from the HTTP request; may be {@code null}
     * @return sanitized array, or {@code null} when the input is {@code null}
     */
    static String[] sanitizeIdFilterArray(String[] values) {
        if (values == null) return null;
        List<String> sanitized = new ArrayList<>();
        for (String v : values) {
            if (v != null && (v.equals("a") || v.equals("n") || v.matches("\\d+"))) {
                sanitized.add(v);
            }
        }
        return sanitized.toArray(new String[0]);
    }

    /**
     * Resolves the reporter program team identifier for a case-management note.
     *
     * @param admissionManager AdmissionManager used to load the admission for the current program and demographic
     * @param programNo String program identifier associated with the note; may be null
     * @param demographicNo String demographic identifier associated with the note; may be null
     * @return String team identifier when an admission with a non-null team ID exists; otherwise "0"
     */
    static String resolveReporterProgramTeamId(AdmissionManager admissionManager, String programNo, String demographicNo) {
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
            logger.error("Error resolving reporter program team admission lookup (programNoPresent={}, demographicNoPresent={}, exceptionType={})",
                    StringUtils.isNotBlank(programNo), StringUtils.isNotBlank(demographicNo),
                    e.getClass().getSimpleName(), e);
            return "0";
        }
    }

    private void setOrRemove(HttpSession session, String key, String value) {
        if (value != null) {
            session.setAttribute(key, value); // nosemgrep: tainted-session-from-http-request, tainted-session-from-http-request-deepsemgrep
        }
    }

    private void setOrRemove(HttpSession session, String key, String[] values) {
        if (values == null) {
            return;
        } else if (values.length > 0) {
            session.setAttribute(key, values); // nosemgrep: tainted-session-from-http-request, tainted-session-from-http-request-deepsemgrep
        } else {
            session.removeAttribute(key);
        }
    }

    private CaseManagementNote makeNewNote(String providerNo, String demographicNo, HttpServletRequest request) {
        CaseManagementNote note = new CaseManagementNote();
        note.setProviderNo(providerNo);
        Provider prov = new Provider();
        prov.setProviderNo(providerNo);
        note.setProvider(prov);
        note.setDemographic_no(demographicNo);

        if (!CarlosProperties.getInstance().isPropertyActive("encounter.empty_new_note")) {
            this.insertReason(request, note);
        } else {
            note.setNote("");
            note.setEncounter_type("");
        }
        EctSessionBean bean = EncounterPatientContext.findEncounter(request, demographicNo);
        String encType = request.getParameter("encType");

        if (encType == null || encType.equals("")) {
            note.setEncounter_type("");
        } else {
            note.setEncounter_type(encType);
        }
        if (StringUtils.isBlank(encType) && bean != null && StringUtils.isNotBlank(bean.encType)) {
            note.setEncounter_type(bean.encType);
        }
        return note;
    }

    /** Restore draft content without discarding text when the referenced note is missing. */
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

    /**
     * An old note that has no history yet: the editor's form keeps the original text as its history,
     * so a save carries it into the next revision. It is stored right away only when the editor
     * opens by POST. (The note is detached here: setting the history writes nothing by itself.)
     *
     * @param note the saved note being opened
     * @param noteId the request's note id, for the note link
     * @param opensForEditing true when the editor opens by POST
     */
    private void keepOriginalAsHistory(CaseManagementNote note, String noteId, boolean opensForEditing) {
        note.setHistory(note.getNote());
        if (opensForEditing) {
            caseManagementMgr.saveNoteSimple(note);
            caseManagementMgr.addNewNoteLink(Long.parseLong(noteId));
        }
    }

    /**
     * The note lock as the editor opens: the lock taken for this session (by POST only) and whether
     * another provider holds the note.
     *
     * @param lock the lock {@link #isNoteEdited(Long, Integer, String, String, String)} took or refreshed,
     *        or null when the editor opened by GET
     * @param lockedByAnotherProvider true when another provider holds the note
     */
    private record NoteOpenLock(CasemgmtNoteLock lock, boolean lockedByAnotherProvider) {
    }

    /**
     * Checks the note's lock as the editor opens. By POST it takes (or refreshes) this session's lock
     * through {@link #isNoteEdited(Long, Integer, String, String, String)}. A GET only looks at the lock
     * and leaves this session's cached lock as it is, so an editor already open for this chart keeps
     * its own.
     */
    private NoteOpenLock checkNoteLockOnOpen(boolean opensForEditing, Long noteId, Integer demographicNo,
            String providerNo, String ipAddress, String sessionId) {
        if (opensForEditing) {
            // NoteLockLease.acquire never returns null: it returns the held lock or the one it creates.
            // The session id is the caller's own session, already checked, not a second getSession().
            CasemgmtNoteLock lock = isNoteEdited(noteId, demographicNo, providerNo, ipAddress, sessionId); // nosemgrep: tainted-session-from-http-request, tainted-session-from-http-request-deepsemgrep -- the remote address and session id are the container's, not request input; the lock is built here
            return new NoteOpenLock(lock, lock.isLocked());
        }
        return new NoteOpenLock(null, isLockedByAnotherProvider(noteId, demographicNo, providerNo));
    }

    /**
     * Caches the lock this editor took for the chart, under the session mutex held by the caller,
     * together with the editor's form. A GET took no lock and leaves the cache as it is.
     */
    private static void cacheNoteLock(HttpSession session, String demono, CasemgmtNoteLock lock) {
        if (lock != null) {
            session.setAttribute(NOTE_LOCK_SESSION_PREFIX + demono, lock); // nosemgrep: tainted-session-from-http-request, tainted-session-from-http-request-deepsemgrep -- publish this authorized editor's cache and form together
        }
    }

    /** The reader forms of a chart context, by note id, most recently opened last. Under the session mutex. */
    @SuppressWarnings("unchecked")
    private LinkedHashMap<Long, CaseManagementEntryFormBean> readerForms(String frmName, boolean create) {
        if (mySessionMap == null) return null;
        Object held = mySessionMap.get(frmName + READER_FORM_SUFFIX);
        if (held instanceof LinkedHashMap<?, ?> map) return (LinkedHashMap<Long, CaseManagementEntryFormBean>) map;
        if (!create) return null;
        LinkedHashMap<Long, CaseManagementEntryFormBean> fresh = new LinkedHashMap<>();
        mySessionMap.put(frmName + READER_FORM_SUFFIX, fresh); // nosemgrep: tainted-session-from-http-request, tainted-session-from-http-request-deepsemgrep -- the form this request built for the authorized patient and chart
        return fresh;
    }

    /** Keeps the form a read-only GET displays, under its note, dropping the least recently opened beyond the cap. */
    private void rememberReaderForm(String frmName, CaseManagementEntryFormBean form) {
        LinkedHashMap<Long, CaseManagementEntryFormBean> forms = readerForms(frmName, true);
        if (forms == null) return;
        Long noteId = noteIdOf(form);
        forms.remove(noteId); // an open of the same note again moves it to the end
        forms.put(noteId, form);
        while (forms.size() > MAX_READER_FORMS) {
            forms.remove(forms.keySet().iterator().next());
        }
    }

    /** The form a read-only GET displayed for this note, or null. */
    private CaseManagementEntryFormBean readerFormFor(String frmName, long noteId) {
        synchronized (org.springframework.web.util.WebUtils.getSessionMutex(request.getSession())) {
            LinkedHashMap<Long, CaseManagementEntryFormBean> forms = readerForms(frmName, false);
            CaseManagementEntryFormBean form = forms == null ? null : forms.get(noteId);
            return form != null && form.getCaseNote() != null && noteIdOf(form) == noteId ? form : null;
        }
    }

    /**
     * Whether the form in the chart's active-editor slot belongs to a note this session still holds
     * the lock on: an editor that is open and must not be replaced by a form opened only to read.
     * A lock read that fails counts as held, so that a reader never replaces an open editor's form and
     * Edit of another note is refused while the lock cannot be read.
     * Read-only: it changes no lock, session entry or response status.
     */
    private boolean activeEditorHoldsItsLock(String patient, CaseManagementEntryFormBean active) {
        if (active == null || active.getCaseNote() == null) return false;
        try {
            return readOwnedNoteLock(patient, noteIdOf(active)) != null;
        } catch (RuntimeException failedLockRead) {
            logger.warn("Note lock check failed; the open editor is kept ({})", failedLockRead.getClass().getSimpleName());
            return true;
        }
    }

    /** The id of the note a form edits, 0 for a note not saved yet. */
    private static long noteIdOf(CaseManagementEntryFormBean form) {
        Long id = form.getCaseNote().getId();
        return id == null ? 0L : Math.max(0L, id);
    }

    /**
     * Tells the classic page, for a POST it renders again (an ordinary Save forwards back to it), that
     * this session's lock owns the note the page shows, so the clinician can keep editing without
     * going back to Edit. A fresh read-only GET never sets it: reading stays behind the Edit button.
     * Verified against the persisted lock, not just the cache. The page also learns which Edit attempt it
     * continues, so its Cancel can give back the lock that attempt created.
     */
    private void markNoteLockOwned(String patient) {
        if (!"POST".equals(request.getMethod()) || mySessionMap == null) return;
        CaseManagementEntryFormBean active = (CaseManagementEntryFormBean) mySessionMap.get(ChartProgramContext.formKey(request, patient));
        if (active == null || active.getCaseNote() == null) return;
        CasemgmtNoteLock owned = findOwnedNoteLock(patient, noteIdOf(active));
        if (owned == null) return;
        request.setAttribute(NOTE_LOCK_OWNED_ATTRIBUTE, "true");
        String attempt = continuedEditAttempt(patient, owned);
        if (attempt != null) request.setAttribute(EDIT_ATTEMPT_ATTRIBUTE, attempt); // nosemgrep: tainted-session-from-http-request, tainted-session-from-http-request-deepsemgrep -- a format-checked attempt id this session registered for the patient
    }

    /**
     * The classic Edit attempt a page rendered again by POST continues (after a Save, or an issue change
     * that went through the issue search page, which carries it along), or null. A page that posts its own
     * attempt continues only that one, while it is still open for this patient: a second window editing
     * the same note through a lock it did not create keeps its own attempt, whose Cancel gives back
     * nothing, and never takes the other window's. A page that posts none continues the attempt that
     * created the lock this session holds on the note.
     */
    private String continuedEditAttempt(String patient, CasemgmtNoteLock owned) {
        HttpSession session = request.getSession();
        synchronized (org.springframework.web.util.WebUtils.getSessionMutex(session)) {
            LinkedHashMap<String, EditAttempt> attempts = editAttempts(session, false);
            if (attempts == null) return null;
            String posted = request.getParameter(EDIT_ATTEMPT_PARAM);
            if (isEditAttemptId(posted)) {
                EditAttempt mine = attempts.get(editAttemptKey(patient, posted));
                return mine != null && !mine.cancelled() ? posted : null;
            }
            String prefix = editAttemptKey(patient, "");
            for (Map.Entry<String, EditAttempt> entry : attempts.entrySet()) {
                EditAttempt known = entry.getValue();
                if (entry.getKey().startsWith(prefix) && !known.cancelled()
                        && known.lockId() != null && known.lockId().equals(owned.getId())) {
                    return entry.getKey().substring(prefix.length());
                }
            }
            return null;
        }
    }

    /**
     * What the server knows of one classic Edit attempt (#6132): the lock row the attempt created (null
     * when it created none, because the session already held the row through another editor, or once that
     * row is given back), and whether the attempt is over: the page's Cancel was chosen, the Edit was
     * refused, or its editor saved and exited. An attempt that is over and still names a row has not given
     * it back yet (a delete failed); one that is over and names none is settled. An Edit that arrives after
     * its attempt is over is refused and gives back anything it took.
     *
     * @param lockId the row this attempt created and has not given back, or null
     * @param cancelled whether the attempt is over (cancelled, refused, or saved and exited)
     */
    private record EditAttempt(Long lockId, boolean cancelled) implements Serializable {
        private static final long serialVersionUID = 1L;
    }

    /** This session's Edit attempts, by {@link #editAttemptKey}; created when {@code create}. Under the session mutex. */
    @SuppressWarnings("unchecked")
    private static LinkedHashMap<String, EditAttempt> editAttempts(HttpSession session, boolean create) {
        Object held = session.getAttribute(EDIT_ATTEMPTS_KEY);
        if (held instanceof LinkedHashMap<?, ?> map) return (LinkedHashMap<String, EditAttempt>) map;
        if (!create) return null;
        LinkedHashMap<String, EditAttempt> fresh = new LinkedHashMap<>();
        session.setAttribute(EDIT_ATTEMPTS_KEY, fresh); // nosemgrep: tainted-session-from-http-request, tainted-session-from-http-request-deepsemgrep -- server-owned map; its keys are format-checked attempt ids of an authorized patient
        return fresh;
    }

    /**
     * Records what is known of an attempt. Beyond {@link #MAX_EDIT_ATTEMPTS} the oldest settled attempts
     * (over, nothing left to give back) are forgotten first, never one whose lock may still stand: an
     * editor left open while many later attempts come and go keeps its own. An editor that saved and
     * exited settles its attempt ({@link #finishEditAttempt}), so finished editors do not fill these
     * places. A cancellation that came before its Edit is settled too, and is forgotten only once more
     * than {@link #MAX_EDIT_ATTEMPTS} attempts are known and it is the oldest settled one: far later than a
     * delayed Edit request arrives. {@link #MAX_EDIT_ATTEMPTS_KEPT} bounds the memory only. Under the
     * session mutex.
     */
    private static void rememberEditAttempt(LinkedHashMap<String, EditAttempt> attempts, String key, EditAttempt attempt) {
        attempts.remove(key);
        attempts.put(key, attempt);
        Iterator<Map.Entry<String, EditAttempt>> oldest = attempts.entrySet().iterator();
        while (attempts.size() > MAX_EDIT_ATTEMPTS && oldest.hasNext()) {
            Map.Entry<String, EditAttempt> entry = oldest.next();
            if (!entry.getKey().equals(key) && entry.getValue().cancelled() && entry.getValue().lockId() == null) {
                oldest.remove();
            }
        }
        while (attempts.size() > MAX_EDIT_ATTEMPTS_KEPT) {
            attempts.remove(attempts.keySet().iterator().next());
        }
    }

    /** An attempt is kept per patient: the same id sent for another patient's chart names nothing. */
    private static String editAttemptKey(String patient, String attempt) {
        return patient + ":" + attempt;
    }

    private static boolean isEditAttemptId(String value) {
        return value != null && EDIT_ATTEMPT_FORMAT.matcher(value).matches();
    }

    /** Whether the page's Cancel has been chosen for this attempt of this patient. */
    private static boolean editAttemptCancelled(HttpSession session, String patient, String attempt) {
        synchronized (org.springframework.web.util.WebUtils.getSessionMutex(session)) {
            LinkedHashMap<String, EditAttempt> attempts = editAttempts(session, false);
            EditAttempt known = attempts == null ? null : attempts.get(editAttemptKey(patient, attempt));
            return known != null && known.cancelled();
        }
    }

    /**
     * Marks the classic Edit attempt this request names as finished, once its editor has saved and given
     * back its lock (Save and exit). From then on it is settled: an Edit under it is refused, its Cancel
     * finds nothing to give back, and the session may forget it before a cancellation that still guards
     * against a delayed Edit. An attempt that is already over is left as it is, so one whose give-back is
     * pending keeps naming its row.
     */
    private void finishEditAttempt(HttpSession session, String patient) {
        String attempt = request.getParameter(EDIT_ATTEMPT_PARAM);
        if (!isEditAttemptId(attempt)) return;
        String key = editAttemptKey(patient, attempt);
        synchronized (org.springframework.web.util.WebUtils.getSessionMutex(session)) {
            LinkedHashMap<String, EditAttempt> attempts = editAttempts(session, false);
            EditAttempt known = attempts == null ? null : attempts.get(key);
            if (known != null && !known.cancelled()) {
                attempts.put(key, new EditAttempt(null, true));
            }
        }
    }

    /** Records that a cancelled attempt's row is given back, unless the attempt names another row by now. */
    private static void settleEditAttempt(HttpSession session, String key, Long lockId) {
        synchronized (org.springframework.web.util.WebUtils.getSessionMutex(session)) {
            LinkedHashMap<String, EditAttempt> attempts = editAttempts(session, false);
            EditAttempt now = attempts == null ? null : attempts.get(key);
            if (now != null && now.cancelled() && lockId != null && lockId.equals(now.lockId())) {
                attempts.put(key, new EditAttempt(null, true));
            }
        }
    }

    /**
     * Gives back the row a refused Edit created; a row the session held before is never touched. When the
     * page named its attempt, the attempt keeps naming the row until the delete is confirmed, so that a
     * failed delete is retried by the chart's next lock request or classic Cancel
     * ({@link #retryPendingGiveBacks}) even after the page has closed. A refused attempt counts as
     * cancelled from then on.
     */
    private void giveBackRefusedLock(HttpSession session, String patient, String attempt, CasemgmtNoteLock created,
                                     String provider, String sessionId) {
        String key = attempt == null || created.getId() == null ? null : editAttemptKey(patient, attempt);
        if (key != null) {
            synchronized (org.springframework.web.util.WebUtils.getSessionMutex(session)) {
                rememberEditAttempt(editAttempts(session, true), key, new EditAttempt(created.getId(), true));
            }
        }
        casemgmtNoteLockDao.removeForSession(provider, Integer.valueOf(patient), created.getNoteId(), sessionId);
        if (key != null) settleEditAttempt(session, key, created.getId());
    }

    /**
     * Gives back the rows that cancelled attempts of this chart still name because an earlier delete
     * failed, as the chart's next lock request or classic Cancel arrives: the page that named a row may
     * have closed already. The current request's own attempt is left to that request, and the row this
     * session's lock cache names is left alone: an editor of this session has taken it (over) since, or
     * its own release is still pending, and either way that editor gives it back. A failure is logged
     * and left for the next request; the session's end releases whatever remains.
     */
    private void retryPendingGiveBacks(HttpSession session, String patient, String provider, String exceptKey) {
        Map<String, Long> pending = new LinkedHashMap<>();
        synchronized (org.springframework.web.util.WebUtils.getSessionMutex(session)) {
            LinkedHashMap<String, EditAttempt> attempts = editAttempts(session, false);
            if (attempts == null) return;
            Object cached = session.getAttribute(NOTE_LOCK_SESSION_PREFIX + patient); // nosemgrep: tainted-session-from-http-request, tainted-session-from-http-request-deepsemgrep -- FP (CWE-501): read of own-session lock keyed by a validated patient number
            Long inUse = cached instanceof CasemgmtNoteLock cachedLock ? cachedLock.getId() : null;
            String prefix = editAttemptKey(patient, "");
            for (Map.Entry<String, EditAttempt> entry : attempts.entrySet()) {
                EditAttempt known = entry.getValue();
                if (entry.getKey().startsWith(prefix) && !entry.getKey().equals(exceptKey)
                        && known.cancelled() && known.lockId() != null && !known.lockId().equals(inUse)) {
                    pending.put(entry.getKey(), known.lockId());
                }
            }
        }
        for (Map.Entry<String, Long> entry : pending.entrySet()) {
            try {
                casemgmtNoteLockDao.removeByIdForSession(entry.getValue(), provider, Integer.valueOf(patient), session.getId());
                settleEditAttempt(session, entry.getKey(), entry.getValue());
            } catch (RuntimeException failedGiveBack) {
                logger.warn("Note lock give-back retry failed ({})", failedGiveBack.getClass().getSimpleName());
            }
        }
    }

    /**
     * Whether another provider holds the lock on this saved note of the chart: the case in which
     * {@link #isNoteEdited(Long, Integer, String, String, String)} reports the note as locked. It
     * only reads, and takes or changes no lock. A new note (id 0) is never locked by another provider,
     * and neither is a note whose lock nobody has renewed within the lease ({@link NoteLockLease}).
     *
     * @param noteId the saved note's id, or 0 for a new note
     * @param demographicNo the chart's patient
     * @param providerNo the provider opening the note
     * @return true when another provider's live lock stands on that note
     */
    static boolean isLockedByAnotherProvider(Long noteId, Integer demographicNo, String providerNo) {
        return NoteLockLease.heldByAnother(SpringUtils.getBean(CasemgmtNoteLockDao.class), noteId, demographicNo,
                providerNo, System.currentTimeMillis(), NoteLockLease.timeoutMillis());
    }

    static CasemgmtNoteLock isNoteEdited(Long note_id, Integer demographicNo, String providerNo, String ipAddress, String sessionId) {
        return NoteLockLease.acquire(SpringUtils.getBean(CasemgmtNoteLockDao.class), note_id, demographicNo,
                providerNo, ipAddress, sessionId, System.currentTimeMillis(), NoteLockLease.timeoutMillis());
    }

    /**
     * The lock request of the classic page's Edit button and of the chart's own editor
     * ({@code method=isNoteEdited}, POST only): takes this session's lock on the note, or reports who holds
     * it. Writes the JSON {@code {"isNoteEdited": state, "ownedBySession": boolean, "lockTaken": boolean}},
     * where state is {@code unlocked}, {@code user} or {@code other} from the lock, or a refusal that keeps
     * no lock: {@code reload} (the classic page's reader form is gone), {@code stale} (the page shows a
     * revision that is no longer the latest), {@code editorOpen} (another note of this chart is open for
     * editing) or {@code cancelled} (the page's Cancel for this Edit attempt came first). The Edit attempt
     * the classic page names is recorded for its Cancel (#6132).
     *
     * @return {@link #NONE} after a refused access check or a malformed request, whose status is set;
     *         otherwise {@code null}, once the JSON answer is written
     * @throws IOException when the JSON answer cannot be written to the response
     * @throws Exception declared for the action's dispatcher; otherwise a {@link RuntimeException} when the
     *         note or the lock store cannot be read or written, which the page treats as a lost answer
     */
    // FindSecBugs XSS_SERVLET: response is JSON/encoded/static/binary/text content, not an HTML XSS sink.
    @SuppressFBWarnings(value = "XSS_SERVLET", justification = "response is JSON/encoded/static/binary/text content, not an HTML XSS sink")
    public String isNoteEdited() throws Exception {
        if (!requireNoteLockAccess()) return NONE;
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        String providerNo = loggedInInfo.getLoggedInProviderNo();

        String demoNo = getDemographicNo(request);
        Long noteId = authorizedNoteLockReference(request.getParameter("noteId"), demoNo, loggedInInfo);
        if (noteId == null) return NONE;
        // The classic page names each Edit attempt, so its Cancel can settle what this attempt took
        // even when this answer never reaches the page (#6132).
        String attempt = request.getParameter(EDIT_ATTEMPT_PARAM);
        if (attempt != null && !isEditAttemptId(attempt)) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }
        String ipAddress = request.getRemoteAddr();
        String sessionId = request.getSession().getId();

        logger.debug("WEB isNoteEdited CALLED");
        HttpSession session = request.getSession();
        Integer patient = Integer.parseInt(demoNo);
        String frmName = ChartProgramContext.formKey(request, demoNo);
        retryPendingGiveBacks(session, demoNo, providerNo, attempt == null ? null : editAttemptKey(demoNo, attempt));
        // The classic page opened this note read-only by GET; its Edit button is what calls here. The
        // form that page displays waits in the reader slot until Edit succeeds (#6132).
        // Looked up by this note: a second window reading another note of the chart does not hide it.
        CaseManagementEntryFormBean reader = readerFormFor(frmName, noteId);
        // The classic page says so when it is the one asking (the chart's own editor does not). Its
        // reader form can be gone (more than MAX_READER_FORMS notes were opened since, or the session
        // was replaced): then the stale and editorOpen checks cannot be made, so Edit is refused and
        // the clinician reloads the note, rather than being granted a lock the checks never saw.
        if ("true".equals(request.getParameter("classicEdit")) && reader == null) {
            writeLockAnswer("reload", false, false);
            return null;
        }

        if (reader != null) {
            // Edit grants nothing over a revision that is no longer the latest: the page shows an
            // old row, `previousRevision` would refuse the Save, and the answer `ownedBySession`
            // would let the clinician type into a note that cannot be saved.
            if (isStaleRevision(noteId)) {
                writeLockAnswer("stale", false, false);
                return null;
            }
            // Another note of this chart is open for editing by this session: the classic page may
            // not take over the form its Save would load. Finish or cancel that editor first.
            CaseManagementEntryFormBean active = (CaseManagementEntryFormBean) mySessionMap.get(frmName);
            if (active != null && active.getCaseNote() != null && noteIdOf(active) != noteId
                    && activeEditorHoldsItsLock(demoNo, active)) {
                writeLockAnswer("editorOpen", false, false);
                return null;
            }
        }

        // The page's Cancel for this attempt came first (it gave this answer up for lost): take nothing.
        if (attempt != null && editAttemptCancelled(session, demoNo, attempt)) {
            writeLockAnswer("cancelled", false, false);
            return null;
        }

        CasemgmtNoteLock casemgmtNoteLock = isNoteEdited(noteId, patient, providerNo, ipAddress, sessionId);

        String ret = "unlocked";
        if (casemgmtNoteLock.isLocked()) {
            ret = "other";
        } else if (casemgmtNoteLock.isLockedBySameUser()) {
            ret = "user";
        }
        boolean ownedBySession = !casemgmtNoteLock.isLocked() && Objects.equals(casemgmtNoteLock.getSessionId(), sessionId);
        // The call that took the lock reports whether it took the row itself (created it, or was handed
        // an idle one), in the same step, so a row that appeared or went away between a look and the
        // lock cannot be mistaken.
        boolean lockTaken = ownedBySession && casemgmtNoteLock.isTakenByThisRequest();
        if (ownedBySession && reader != null && isStaleRevision(noteId)) {
            // A newer revision was saved between the check above and the lock: give back the lock this
            // request took, and refuse Edit.
            if (lockTaken) {
                giveBackRefusedLock(session, demoNo, attempt, casemgmtNoteLock, providerNo, sessionId);
            }
            writeLockAnswer("stale", false, false);
            return null;
        }
        if (ownedBySession && reader != null) {
            // Whether this Edit may become the chart's editor is decided again here, in one step with
            // binding the displayed note's form and recording the attempt: an Edit of another note of
            // this chart can pass the check above at the same time, and only one of them may own the
            // form that Save loads. The page's Cancel may also have come first, after it gave this
            // answer up for lost.
            String refused = null;
            synchronized (org.springframework.web.util.WebUtils.getSessionMutex(session)) {
                LinkedHashMap<String, EditAttempt> attempts = attempt == null ? null : editAttempts(session, true);
                EditAttempt earlier = attempts == null ? null : attempts.get(editAttemptKey(demoNo, attempt));
                CaseManagementEntryFormBean active = (CaseManagementEntryFormBean) mySessionMap.get(frmName);
                if (earlier != null && earlier.cancelled()) {
                    refused = "cancelled";
                } else if (active != null && active.getCaseNote() != null && noteIdOf(active) != noteId
                        && activeEditorHoldsItsLock(demoNo, active)) {
                    refused = "editorOpen";
                } else {
                    // A repeat of an attempt whose answer was lost finds the row that attempt created.
                    if (earlier != null && earlier.lockId() != null && earlier.lockId().equals(casemgmtNoteLock.getId())) {
                        lockTaken = true;
                    }
                    if (attempts != null) {
                        rememberEditAttempt(attempts, editAttemptKey(demoNo, attempt),
                                new EditAttempt(lockTaken ? casemgmtNoteLock.getId() : null, false));
                    }
                    storeCachedNoteLock(session, NOTE_LOCK_SESSION_PREFIX + demoNo, casemgmtNoteLock);
                    if (active == null || active.getCaseNote() == null || noteIdOf(active) != noteId) {
                        mySessionMap.put(frmName, reader);
                    }
                }
            }
            if (refused != null) {
                // Give back the row this request took; a row the session already held stays.
                if (casemgmtNoteLock.isTakenByThisRequest()) {
                    giveBackRefusedLock(session, demoNo, attempt, casemgmtNoteLock, providerNo, sessionId);
                }
                writeLockAnswer(refused, false, false);
                return null;
            }
        } else if (ownedBySession) {
            storeCachedNoteLock(session, NOTE_LOCK_SESSION_PREFIX + demoNo, casemgmtNoteLock);
        }
        writeLockAnswer(ret, ownedBySession, lockTaken);
        return null;
    }

    /**
     * Whether the saved note the page shows is no longer the latest revision of its chain. A new
     * note (id 0 or the -1 sentinel) and a note with no chain identity are never stale.
     */
    private boolean isStaleRevision(long noteId) {
        if (noteId <= 0) return false;
        CaseManagementNote note = caseManagementMgr.getNote(Long.toString(noteId));
        if (note == null || StringUtils.isBlank(note.getUuid())) return false;
        CaseManagementNote latest = caseManagementMgr.getMostRecentNote(note.getUuid());
        return latest != null && latest.getId() != null && !latest.getId().equals(noteId);
    }

    /** The JSON the classic page reads: the lock state, whether this session owns it, and whether this request took it. */
    private void writeLockAnswer(String state, boolean ownedBySession, boolean lockTaken) throws IOException {
        Map<String, String> jsonMap = new HashMap<String, String>();
        jsonMap.put("isNoteEdited", state);
        ObjectNode json = objectMapper.valueToTree(jsonMap);
        json.put("ownedBySession", ownedBySession);
        json.put("lockTaken", lockTaken);
        response.setContentType("application/json");
        response.setCharacterEncoding("UTF-8");
        response.getWriter().write(json.toString());
    }

    //Change IP Address and Session Id of note lock
    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    public String updateNoteLock() {
        if (!requireNoteLockAccess()) return NONE;
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_demographic", "w", null)) {
            throw new SecurityException("missing required security object (_demographic)");
        }

        String demoNo = EncounterPatientContext.requireDemographicNo(request);
        String value = request.getParameter("noteId");
        HttpSession session = request.getSession();
        CasemgmtNoteLock cached = null;
        if (value == null || "null".equalsIgnoreCase(value)) {
            // The classic chart omits noteId. Recover only its authenticated patient's own cache.
            Object saved = session.getAttribute(NOTE_LOCK_SESSION_PREFIX + demoNo);
            if (!(saved instanceof CasemgmtNoteLock lock)) return null;
            cached = lock;
            if (!Integer.valueOf(demoNo).equals(cached.getDemographicNo())
                    || !loggedInInfo.getLoggedInProviderNo().equals(cached.getProviderNo())) {
                response.setStatus(HttpServletResponse.SC_FORBIDDEN);
                return NONE;
            }
            value = cached.getNoteId() == null ? null : cached.getNoteId().toString();
        }
        Long noteId = authorizedNoteLockReference(value, demoNo, loggedInInfo);
        if (noteId == null) return NONE;
        CasemgmtNoteLock casemgmtNoteLock;
        if (cached != null) {
            casemgmtNoteLock = cached.getId() == null ? null : casemgmtNoteLockDao.find(cached.getId());
        } else if (noteId == 0L) {
            // Every provider writing a new note holds a lock on note 0; recover this provider's own.
            casemgmtNoteLock = NoteLockLease.findNewNoteLock(casemgmtNoteLockDao, Integer.valueOf(demoNo),
                    loggedInInfo.getLoggedInProviderNo(), session.getId(), System.currentTimeMillis(),
                    NoteLockLease.timeoutMillis());
        } else {
            casemgmtNoteLock = casemgmtNoteLockDao.findByNoteDemo(Integer.valueOf(demoNo), noteId);
        }
        if (casemgmtNoteLock == null) {
            logger.warn("updateNoteLock: lock not found - lock may have been released");
            return null;
        }
        if (!Integer.valueOf(demoNo).equals(casemgmtNoteLock.getDemographicNo())
                || !noteId.equals(casemgmtNoteLock.getNoteId())
                || !loggedInInfo.getLoggedInProviderNo().equals(casemgmtNoteLock.getProviderNo())) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            return NONE;
        }
        if (cached != null && !Objects.equals(cached.getId(), casemgmtNoteLock.getId())) {
            response.setStatus(HttpServletResponse.SC_CONFLICT);
            return NONE;
        }
        // A provider may recover their own editor from another session, never another provider's.
        // The row above was this provider's when it was read. If it had gone idle, another
        // provider asking for the note can be handed it before the write below; writing the whole
        // row would then take the note back from them unseen. Move it only while it is still the
        // row that was read, and answer as for any other lock that changed hands.
        Date now = new Date();
        if (casemgmtNoteLockDao.moveToSession(casemgmtNoteLock.getId(), casemgmtNoteLock.getProviderNo(),
                casemgmtNoteLock.getSessionId(), request.getRemoteAddr(), session.getId(), now) != 1) {
            response.setStatus(HttpServletResponse.SC_CONFLICT);
            return NONE;
        }
        casemgmtNoteLock.setIpAddress(request.getRemoteAddr());
        casemgmtNoteLock.setSessionId(session.getId());
        // This window is the editor from now on; its lease starts here.
        casemgmtNoteLock.setLockAcquired(now);
        logger.debug("UPDATING LOCK DEMO {} LOCK IP {}", LogSafe.sanitize(demoNo), LogSafe.sanitize(casemgmtNoteLock.getIpAddress()));
        storeCachedNoteLock(session, NOTE_LOCK_SESSION_PREFIX + demoNo, casemgmtNoteLock);
        return null;
    }

    /**
     * The open editor's periodic report that it is still there, which keeps its note lock from
     * going idle (see {@link NoteLockLease}). It renews only a lock this session already holds on
     * the named note and never takes one.
     *
     * <p>Answers 204 when the lock was renewed. When this session does not hold the lock there
     * is nothing to renew and the answer is 200, with {@code X-Carlos-Note-Lock-Lost} when the
     * loss is certain. That is not an error: the report runs unseen in every open editor and only
     * asks. The editor is told its lock is gone where it always was, by its next save or draft
     * save, which is refused.</p>
     *
     * @return NONE after setting the HTTP status
     */
    public String renewNoteLock() {
        if (!requireNoteLockAccess()) return NONE;
        String demoNo = EncounterPatientContext.requireDemographicNo(request);
        Long noteId = compactNoteReference(request.getParameter("noteId"));
        if (noteId == null) return NONE;
        // Finding the lock this session holds renews its lease, as it does for a save.
        boolean renewed = ownedNoteLock(demoNo, noteId, true) != null;
        response.setStatus(renewed ? HttpServletResponse.SC_NO_CONTENT : HttpServletResponse.SC_OK);
        return NONE;
    }

    /**
     * The patient's issues as the editor's check list, with the issues of one note ticked.
     *
     * @param useNewCaseMgmt whether the session uses the current chart (issues in their display
     *        order, matched by id) or the old one (matched by issue code)
     * @param note the note the editor is about to show; a new note ticks nothing
     * @param providerNo the signed-in provider, whose rights decide which issues are listed
     * @param demographicNo the patient
     * @param programId the chart's program, or null
     * @return a new list on every call, so a second note never inherits the first one's ticks
     */
    private List<CheckBoxBean> issueCheckList(boolean useNewCaseMgmt, CaseManagementNote note, String providerNo,
                                              Integer demographicNo, Integer programId) {
        CaseManagementView2Action caseManagementViewAction = new CaseManagementView2Action();
        ArrayList<CheckBoxBean> checkedList = new ArrayList<CheckBoxBean>();
        caseManagementViewAction.addLocalIssues(providerNo, checkedList, demographicNo, false, programId);
        if (useNewCaseMgmt) {
            caseManagementViewAction.sortIssuesByOrderId(checkedList);
            for (CaseManagementIssue cmi : note.getIssues()) {
                SetChecked(checkedList, cmi.getId().intValue());
            }
        } else { // old CME
            for (CaseManagementIssue cmi : note.getIssues()) {
                setChecked_oldCme(checkedList, cmi);
            }
        }
        return checkedList;
    }

    /** The form's include-issues setting for the note the editor is about to show. */
    private static String includeIssueSetting(CaseManagementNote note) {
        return note.isIncludeissue() ? "on" : "off";
    }

    private void setChecked_oldCme(List<CheckBoxBean> checkedList, CaseManagementIssue cmi) {
        for (CheckBoxBean cbb : checkedList) {
            if (cbb.getIssueDisplay().code.equals(cmi.getIssue().getCode())) {
                cbb.setChecked("on");
                return;
            }
        }
    }

    public void resetTemp(String providerNo, String demoNo, String programId) {
        try {
            this.caseManagementMgr.deleteTmpSave(providerNo, demoNo, programId);
        } catch (Exception e) {
            logger.warn("Warning ({})", e.getClass().getSimpleName());
        }
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    // FindSecBugs XSS_SERVLET: response is JSON/encoded/static/binary/text content, not an HTML XSS sink.
    @SuppressFBWarnings(value = {"XSS_SERVLET", "IMPROPER_UNICODE"}, justification = "XSS_SERVLET: response is JSON/encoded/static/binary/text content, not an HTML XSS sink. case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    public String issueNoteSaveJson() throws Exception {
        if (!requireNoteWriteAccess()) return NONE;
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        String strNote = request.getParameter("value");
        String appointmentNo = request.getParameter("appointment_no");
        String providerNo = loggedInInfo.getLoggedInProviderNo();
        String noteId = request.getParameter("noteId");
        String demographicNo = getDemographicNo(request);
        String issueCode = request.getParameter("issue_id");
        String issueAlphaCode = request.getParameter("issue_code");
        String archived = request.getParameter("archived");

        CasemgmtNoteLock chartLock = heldNoteLock(demographicNo);
        if (chartLock == null) {
            logger.debug("issueNoteSaveJson rejected: no valid lock for demographic {}", LogSafe.sanitize(demographicNo));
            return null;
        }

        Date noteDate = new Date();

        strNote = StringUtils.trimToNull(strNote);
        if ((archived == null || !archived.equalsIgnoreCase("true")) && (strNote == null || strNote.equals("")))
            return null;

        CaseManagementNote note = new CaseManagementNote();
        if (!noteId.equals("0")) {
            note = this.caseManagementMgr.getNote(noteId);
            if (note == null || !Objects.equals(demographicNo, note.getDemographic_no())) {
                throw new SecurityException("JSON note save references a note outside this patient chart");
            }
            String program = (String) request.getAttribute(AUTHORIZED_NOTE_PROGRAM);
            if (!canReadAutosaveNote(loggedInInfo, demographicNo, program, note)) {
                throw new SecurityException("Clinical note access denied");
            }
            if ((archived == null || !archived.equalsIgnoreCase("true")) && (request.getParameter("sign") == null || !request.getParameter("sign").equalsIgnoreCase("true")) && note.getNote().equalsIgnoreCase(strNote))
                return null;

            CaseManagementNote draft = note.copyForRevision();
            draft.setId(note.getId());
            note = draft;
            note.setRevision(Integer.parseInt(note.getRevision()) + 1 + "");

            if (archived != null && archived.equalsIgnoreCase("true")) note.setArchived(true);

        } else {
            note.setDemographic_no(demographicNo);

            CaseManagementIssue cIssue;
            if (issueAlphaCode != null && issueAlphaCode.length() > 0)
                cIssue = this.caseManagementMgr.getIssueByIssueCode(demographicNo, issueAlphaCode);
            else cIssue = this.caseManagementMgr.getIssueById(demographicNo, issueCode);

            Set<CaseManagementIssue> issueSet = new HashSet<CaseManagementIssue>();
            Set<CaseManagementNote> noteSet = new HashSet<CaseManagementNote>();

            if (cIssue == null) {
                Issue issue;
                if (issueAlphaCode != null && issueAlphaCode.length() > 0)
                    issue = this.caseManagementMgr.getIssueByCode(issueAlphaCode);
                else issue = this.caseManagementMgr.getIssue(issueCode);

                cIssue = prepareCaseIssue(demographicNo, issue, 10016);
                cIssue.setNotes(noteSet);
            }

            issueSet.add(cIssue);
            note.setIssues(issueSet);
            note.setCreate_date(noteDate);
            note.setObservation_date(noteDate);
            note.setRevision("1");

        }

        try {
            note.setAppointmentNo(Integer.parseInt(appointmentNo));
        } catch (Exception e) {
            // No appointment number set for this encounter
        }

        if (strNote != null) note.setNote(strNote);

        note.setProviderNo(providerNo);
        note.setProvider(loggedInInfo.getLoggedInProvider());

        if (request.getParameter("sign") != null && request.getParameter("sign").equalsIgnoreCase("true")) {
            note.setSigning_provider_no(providerNo);
            note.setSigned(true);
            if (request.getParameter("appendSignText") != null && request.getParameter("appendSignText").equalsIgnoreCase("true")) {
                Date now = new Date();
                ResourceBundle props = ResourceBundle.getBundle("oscarResources", Locale.ENGLISH);

                ProviderDao providerDao = (ProviderDao) SpringUtils.getBean(ProviderDao.class);
                String providerName = providerDao.getProviderName(providerNo);

                String signature = "[" + props.getString("encounter.class.EctSaveEncounterAction.msgSigned") + " " + CachedDateFormats.format(now, DD_MMM_YYYY_HMM_PATTERN, Locale.ENGLISH) + " " + props.getString("encounter.class.EctSaveEncounterAction.msgSigBy") + " " + providerName + "]";
                note.setNote(note.getNote() + "\n" + signature);
            }
        } else if (!note.isSigned() && (archived == null || !archived.equalsIgnoreCase("true"))) {
            note.setSigned(false);
            note.setSigning_provider_no("");
        }

        if (CarlosProperties.getInstance().isProgramsEnabled()) {
            // Determines what program & role to assign the note to
            ProgramProviderDAO programProviderDao = (ProgramProviderDAO) SpringUtils.getBean(ProgramProviderDAO.class);
            ProviderDefaultProgramDao defaultProgramDao = (ProviderDefaultProgramDao) SpringUtils.getBean(ProviderDefaultProgramDao.class);
            boolean programSet = false;

            List<ProviderDefaultProgram> programs = defaultProgramDao.getProgramByProviderNo(providerNo);
            HashMap<Program, List<Secrole>> rolesForDemo = getAllProviderAccessibleRolesForDemo(providerNo, demographicNo);
            for (ProviderDefaultProgram pdp : programs) {
                for (Program p : rolesForDemo.keySet()) {
                    if (pdp.getProgramId() == p.getId().intValue()) {
                        List<ProgramProvider> programProviderList = programProviderDao.getProgramProviderByProviderProgramId(providerNo, (long) pdp.getProgramId());

                        note.setProgram_no("" + pdp.getProgramId());
                        note.setReporter_caisi_role("" + programProviderList.get(0).getRoleId());

                        programSet = true;
                    }
                }
            }

            if (!programSet && !rolesForDemo.isEmpty()) {
                Program program = rolesForDemo.keySet().iterator().next();
                ProgramProvider programProvider = programProviderDao.getProgramProvider(providerNo, (long) program.getId());
                note.setProgram_no("" + programProvider.getProgramId());
                note.setReporter_caisi_role("" + programProvider.getRoleId());
            }

        }

        note.setReporter_program_team("0");

        CaseManagementCPP cpp = this.caseManagementMgr.getCPP(demographicNo);
        if (cpp == null) {
            cpp = new CaseManagementCPP();
            cpp.setDemographic_no(demographicNo);
        }

        try {
            CaseManagementNote submitted = note;
            CaseManagementCPP chartSummary = cpp;
            note = saveWhileHoldingNoteLock(chartLock,
                    () -> caseManagementMgr.saveNoteRevision(chartSummary, submitted, providerNo, null, null, null)).note();
        } catch (NoteLockLostException lost) {
            // As when the lock was already gone before the save started.
            logger.debug("issueNoteSaveJson rejected: lock lost before the save for demographic {}",
                    LogSafe.sanitize(demographicNo));
            return null;
        } catch (RuntimeException e) {
            if (!StaleNoteRevisionException.isConflict(e)) throw e;
            response.setStatus(HttpServletResponse.SC_CONFLICT);
            return null;
        }

        // The appointment must not be signed when the note revision was rejected.
        if ("true".equalsIgnoreCase(request.getParameter("sign"))
                && "true".equalsIgnoreCase(request.getParameter("signAndExit"))) {
            OscarAppointmentDao appointmentDao = SpringUtils.getBean(OscarAppointmentDao.class);
            try {
                Appointment appointment = appointmentDao.find(Integer.parseInt(appointmentNo));
                if (appointment != null
                        && Objects.equals(String.valueOf(appointment.getDemographicNo()), demographicNo)) {
                    ApptStatusData statusData = new ApptStatusData();
                    statusData.setApptStatus(appointment.getStatus());
                    // Archive only after the note succeeds, before changing the appointment.
                    SpringUtils.getBean(AppointmentArchiveDao.class).archiveAppointment(appointment);
                    appointment.setStatus(statusData.signStatus());
                    appointmentDao.merge(appointment);
                }
            } catch (Exception e) {
                logger.error("Unable to update encounter appointment ({})", e.getClass().getSimpleName());
            }
        }

        HashMap<String, Object> hashMap = new HashMap<String, Object>();
        hashMap.put("id", note.getId());
        ObjectNode json = objectMapper.valueToTree(hashMap);
        response.setContentType("application/json");
        response.setCharacterEncoding("UTF-8");
        response.getWriter().write(json.toString());

        return null;
    }

    /*
     * value (note)
     * appointmentNo
     * demographicNo
     * noteId
     * issueChange
     * archived
     *
     * session form caseManagementEntryForm + demoNo
     *
     */
    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    public String issueNoteSave() throws Exception {
        if (!requireNoteWriteAccess()) return NONE;
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        String providerNo = loggedInInfo.getLoggedInProviderNo();

        String strNote = request.getParameter("value");
        String appointmentNo = request.getParameter("appointmentNo");
        HttpSession session = request.getSession();

        String[] extNames = {"startdate", "resolutiondate", "proceduredate", "ageatonset", "problemstatus", "treatment", "exposuredetail", "relationship", "lifestage", "hidecpp", "problemdescription", "procedure"};
        String[] extKeys = {CaseManagementNoteExt.STARTDATE, CaseManagementNoteExt.RESOLUTIONDATE, CaseManagementNoteExt.PROCEDUREDATE, CaseManagementNoteExt.AGEATONSET, CaseManagementNoteExt.PROBLEMSTATUS, CaseManagementNoteExt.TREATMENT, CaseManagementNoteExt.EXPOSUREDETAIL, CaseManagementNoteExt.RELATIONSHIP, CaseManagementNoteExt.LIFESTAGE, CaseManagementNoteExt.HIDECPP, CaseManagementNoteExt.PROBLEMDESC, CaseManagementNoteExt.PROCEDURE};

        logger.debug("Saving note");
        strNote = StringUtils.trimToNull(strNote);
        if (strNote == null || strNote.equals("")) return null;

        String userName = loggedInInfo.getLoggedInProvider().getFullName();

        String demo = getDemographicNo(request);

        CasemgmtNoteLock chartLock = heldNoteLock(demo);
        if (chartLock == null) {
            logger.debug("issueNoteSave rejected: no valid lock for demographic {}", demo);
            return "windowCloseError";
        }

        String noteId = request.getParameter("noteId");
        logger.debug("SAVING NOTE {}", LogSafe.sanitize(noteId));
        String issueChange = request.getParameter("issueChange");
        String archived = request.getParameter("archived");
        int newPos = Integer.parseInt(request.getParameter("position"));

        CaseManagementNote note;
        boolean newNote = false;
        // we don't want to try to remove an issue from a new note so we test here
        if (noteId.isEmpty()) noteId = "0";

        if (noteId.equals("0")) {
            note = new CaseManagementNote();
            note.setDemographic_no(demo);
            newNote = true;
        } else {
            note = this.caseManagementMgr.getNote(noteId);
            if (note == null || !Objects.equals(demo, note.getDemographic_no())) {
                throw new SecurityException("CPP note save references a note outside this patient chart");
            }
            String program = (String) request.getAttribute(AUTHORIZED_NOTE_PROGRAM);
            if (!canReadAutosaveNote(loggedInInfo, demo, program, note)) {
                throw new SecurityException("Clinical note access denied");
            }
            boolean extChanged = false;
            List<CaseManagementNoteExt> cmeList = caseManagementNoteExtDao.getExtByNote(Long.valueOf(noteId));

            // EVERY ROW A KEY HOLDS, NOT JUST THE FIRST. getExtByNote() orders id desc, so the
            // first match is the NEWEST row, and this loop used to stop there. A note that already
            // carries several rows for one key can hold different values in them, and
            // NotesService.getNote() reads to the end of that list, so it reports the OLDEST.
            // Submitting the value the newest row already held therefore looked like "nothing
            // changed": the save returned early below, the reconciliation further down never ran,
            // and the chart went on showing the older value. Walking every row makes disagreement
            // between them a change in its own right.
            extNames:
            for (int i = 0; i < extNames.length; i++) {
                boolean extKeyMatched = false;

                String submitted = request.getParameter(extNames[i]);
                // Resolved once per key: the date fields are normalised for comparison, and
                // re-normalising an already-normalised value on a second row would compare the
                // wrong thing.
                String comparableDate = i <= 2 ? partialFullDate(submitted, partialDateFormat(submitted)) : null;
                String comparableValue = i <= 2 ? partialDateFormat(submitted) : submitted;
                // A date the write loop below would discard cannot change anything. A null format
                // is an empty or malformed submission, and writePartialDate() skips exactly that,
                // so counting it as a change would re-save an otherwise unchanged note.
                if (i <= 2 && comparableValue == null) continue;
                for (CaseManagementNoteExt cme : cmeList) {
                    if (!cme.getKeyVal().equals(extKeys[i])) continue;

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
                // THE SUBMITTED VALUE, NOT THE COMPARISON FORM. partialDateFormat() returns the
                // EMPTY STRING for a full YYYY-MM-DD date -- that is its marker for "full
                // precision" -- so comparableValue is "" exactly when the clinician typed a
                // complete date. Testing it here would read a newly added full date as nothing
                // added, and the early return below would then discard it. comparableValue exists
                // only to compare against a stored row's precision marker.
                if (filled(submitted) && !extKeyMatched) { // new ext value(s) added
                    extChanged = true;
                    break extNames;
                }
            }

            // A position-only edit must reach the transactional reorder below even when the
            // authored text, issues and extensions are unchanged (issue #5186).
            if (strNote.equals(note.getNote()) && !issueChange.equals("true") && !extChanged
                    && newPos == note.getPosition() && (archived == null || archived.equalsIgnoreCase("false")))
                return null;
            // Keep submitted edits off a potentially managed historical row until the service
            // validates the revision and commits every part of the CPP save together.
            CaseManagementNote draft = note.copyForRevision();
            draft.setId(note.getId());
            note = draft;
        }
        note.setNote(strNote);
        note.setProviderNo(loggedInInfo.getLoggedInProviderNo());
        note.setSigning_provider_no(loggedInInfo.getLoggedInProviderNo());
        note.setSigned(true);
        note.setProvider(loggedInInfo.getLoggedInProvider());

        String logAction = new String();
        if (archived == null || archived.equalsIgnoreCase("false")) {
            note.setArchived(false);
        } else {
            note.setArchived(true);
            logger.debug("Setting archived to true");
            logAction = LogConst.ARCHIVE;
        }

        logger.debug("Note archived {}", LogSafe.sanitize(String.valueOf(note.isArchived())));
        // Reuse the program whose permission was checked, including a legacy default.
        // Capturing a token here would move the existing legacy form to a different key.
        String programId = (String) request.getAttribute(AUTHORIZED_NOTE_PROGRAM);
        note.setProgram_no(programId);

        WebApplicationContext ctx = this.getSpringContext();

        if (CarlosProperties.getInstance().isProgramsEnabled()) {
            ProgramManager programManager = (ProgramManager) ctx.getBean(ProgramManager.class);
            AdmissionManager admissionManager = (AdmissionManager) ctx.getBean(AdmissionManager.class);

            String role = null;
            try {
                role = String.valueOf((programManager.getProgramProvider(note.getProviderNo(), note.getProgram_no())).getRole().getId());
            } catch (Exception e) {
                logger.error("Error ({})", e.getClass().getSimpleName());
                role = "0";
            }

            note.setReporter_caisi_role(role);

            String team = resolveReporterProgramTeamId(admissionManager, note.getProgram_no(), note.getDemographic_no());
            note.setReporter_program_team(team);
        } else {
            note.setReporter_caisi_role("0");
            note.setReporter_program_team("0");
        }
        if (appointmentNo != null && appointmentNo.length() > 0) {
            try {
                note.setAppointmentNo(Integer.parseInt(appointmentNo));
            } catch (NumberFormatException e) {
                logger.debug("no appt no");
            }
        }
        // update note issues
        String sessionFrmName = ChartProgramContext.formKey(request, demo);
        CaseManagementEntryFormBean sessionFrm = (CaseManagementEntryFormBean) session.getAttribute(sessionFrmName); // nosemgrep: tainted-session-from-http-request, tainted-session-from-http-request-deepsemgrep -- FP (CWE-501): read of own-session form bean keyed by validated demographic scope
        Set<CaseManagementIssue> issueSet = new HashSet<CaseManagementIssue>();
        Set<CaseManagementNote> noteSet = new HashSet<CaseManagementNote>();
        String[] issue_id = request.getParameterValues("issue_id");
        List<CheckBoxBean> existingCaseIssueList = sessionFrm.getIssueCheckList();
        ArrayList<CheckBoxBean> caseIssueList = new ArrayList<CheckBoxBean>();

        // copy existing issues for sessionfrm
        if (existingCaseIssueList != null) {
            caseIssueList.addAll(existingCaseIssueList);
        }

        // first we check if any notes have been removed
        Set<CaseManagementIssue> noteIssues = note.getIssues();
        Iterator<CaseManagementIssue> iter = noteIssues.iterator();
        CaseManagementIssue cIssue;
        boolean issueExists;
        StringBuilder issueNames = new StringBuilder();
        int j;

        // we need the defining issue as originally passed in
        String reloadQuery = request.getParameter("reloadUrl");
        String[] params = reloadQuery.split("&");
        String cppStrIssue = new String();
        for (int p = 0; p < params.length; ++p) {
            String[] keyVal = params[p].split("=");
            if (keyVal[0].equalsIgnoreCase("issue_code")) {
                cppStrIssue = keyVal[1];
                break;
            }
        }

        boolean removed = false;

        // we've removed all issues so record that
        ResourceBundle props = ResourceBundle.getBundle("oscarResources");
        if (issue_id == null) {
            while (iter.hasNext()) {
                cIssue = iter.next();
                issueNames.append(cIssue.getIssue().getDescription() + "\n");
            }

            strNote = appendRemovedIssueMessage(strNote, request.getLocale(), props, issueNames);
            note.setNote(strNote);
            removed = true;
        } else {
            // check to see if we have removed any issues
            while (iter.hasNext()) {
                cIssue = iter.next();
                issueExists = false;
                for (j = 0; j < issue_id.length; ++j) {
                    if (Long.parseLong(issue_id[j]) == cIssue.getIssue_id()) {
                        issueExists = true;
                        break;
                    }
                }

                if (!issueExists) {
                    issueNames.append(cIssue.getIssue().getDescription() + "\n");
                    if (cIssue.getIssue().getCode().equalsIgnoreCase(cppStrIssue)) {
                        removed = true;
                    }
                }
            }

            // if we have removed an issue add it to message body
            if (issueNames.length() > 0) {
                strNote = appendRemovedIssueMessage(strNote, request.getLocale(), props, issueNames);
                note.setNote(strNote);
            }

            for (int idx = 0; idx < issue_id.length; ++idx) {
                cIssue = this.caseManagementMgr.getIssueById(demo, issue_id[idx]);
                if (cIssue == null) {
                    Issue issue = this.caseManagementMgr.getIssue(issue_id[idx]);
                    cIssue = prepareCaseIssue(demo, issue, Integer.parseInt(programId));
                    cIssue.setNotes(noteSet);

                    // we have a new issue so add it to sessionfrm list
                    CheckBoxBean checkbox = new CheckBoxBean();
                    checkbox.setIssue(cIssue);
                    checkbox.setChecked("off");
                    checkbox.setUsed(true);
                    caseIssueList.add(checkbox);
                }
                issueSet.add(cIssue);

            } // end for

        }
        note.setIssues(issueSet);

        // now we can update the order of the notes if necessary
        // if the note has been removed or archived we move notes up in the order
        // else we check if position has changed and move the note down
        int position = -1;

        List<Issue> cppIssue = caseManagementMgr.getIssueInfoByCode(providerNo, cppStrIssue);
        List<CaseManagementNote> curCPPNotes = new ArrayList<CaseManagementNote>();
        if (cppIssue.size() > 0) {
            String[] strIssueId = {String.valueOf(cppIssue.get(0).getId())};
            curCPPNotes = this.caseManagementMgr.getActiveNotes(demo, strIssueId);
        }

        Map<Long, Integer> notePositions = new HashMap<>();
        CaseManagementNote curNote;
        long nId = Long.parseLong(noteId);
        int numNotes = curCPPNotes.size();
        // Alas we have to cycle through to make sure an ordering has been set
        // this is for legacy data
        for (int idx = 1; idx < curCPPNotes.size(); ++idx) {
            curNote = curCPPNotes.get(idx);
            if (curNote.getPosition() == 0) {
                if (curNote.getId() == nId) {
                    note.setPosition(idx);
                } else {
                    notePositions.put(curNote.getId(), idx);
                }
            }
        }

        if (removed || note.isArchived()) {
            position = note.getPosition();
            for (CaseManagementNote c : curCPPNotes) {
                int currentPosition = notePositions.getOrDefault(c.getId(), c.getPosition());
                if (c.getId() == nId) {
                    continue;
                } else if (position < currentPosition) {
                    newPos = currentPosition - 1;
                    notePositions.put(c.getId(), newPos);
                }
            }
        } else if ((newPos != note.getPosition() && !(newPos == numNotes && note.getPosition() == (numNotes - 1))) || newNote) {
            for (CaseManagementNote c : curCPPNotes) {
                int currentPosition = notePositions.getOrDefault(c.getId(), c.getPosition());
                if (c.getId() != nId) {
                    if (currentPosition >= newPos
                            && (newNote || (newPos < note.getPosition() && currentPosition < note.getPosition()))) {
                        position = currentPosition + 1;
                        notePositions.put(c.getId(), position);
                    } else if ((!newNote && newPos > note.getPosition()) && currentPosition <= newPos && currentPosition > note.getPosition()) {
                        position = currentPosition - 1;
                        notePositions.put(c.getId(), position);
                    }

                }
            }

            if (newPos == numNotes && !newNote) {
                --newPos;
            }
            note.setPosition(newPos);
        }

        String authorizedProgram = (String) request.getAttribute(AUTHORIZED_NOTE_PROGRAM);
        for (CaseManagementNote sibling : curCPPNotes) {
            if (notePositions.containsKey(sibling.getId())
                    && !canReadAutosaveNote(loggedInInfo, demo, authorizedProgram, sibling)) {
                throw new SecurityException("Clinical note access denied");
            }
        }

        int revision;

        if (note.getRevision() != null) {
            revision = Integer.parseInt(note.getRevision());
            ++revision;
        } else revision = 1;

        note.setRevision(String.valueOf(revision));
        Date now = new Date();
        if (newNote && note.getObservation_date() == null) {
            note.setObservation_date(now);
        }

        note.setUpdate_date(now);
        if (note.getCreate_date() == null) note.setCreate_date(now);

        /* save note including add signature */
        // This patient's own last eChart text: another chart's would be looked for, and removed,
        // in this patient's eChart record (issue #4673).
        String lastSavedNoteString = (String) session.getAttribute(ChartSessionKeys.lastSavedNoteText(demo)); // nosemgrep: tainted-session-from-http-request, tainted-session-from-http-request-deepsemgrep -- ChartSessionKeys accepts only a digits-only patient number
        List<CaseManagementNoteExt> submittedExtensions = readSubmittedCppExtensions(extNames, extKeys);
        String savedStr;
        try {
            // The lock checked above is checked again inside the save's transaction and held
            // until it commits, as for the full and compact saves.
            CaseManagementNote submitted = note;
            var savedRevision = saveWhileHoldingNoteLock(chartLock, () -> caseManagementMgr.saveCppNoteRevision(
                    submitted, userName, lastSavedNoteString, notePositions, submittedExtensions));
            note = savedRevision.note();
            savedStr = savedRevision.legacyChartText();
        } catch (NoteLockLostException lost) {
            // As when the lock was already gone before the save started.
            logger.debug("issueNoteSave rejected: lock lost before the save for demographic {}", demo);
            return "windowCloseError";
        } catch (RuntimeException e) {
            if (!StaleNoteRevisionException.isConflict(e)) throw e;
            response.setStatus(HttpServletResponse.SC_CONFLICT);
            return null;
        }
        logger.debug("Saved note");
        if (issue_id != null) {
            bindSavedCppIssues(caseIssueList, note.getIssues());
            sessionFrm.setIssueCheckList(caseIssueList);
        }
        /* remember the str written into this patient's echart */
        io.github.carlos_emr.carlos.utility.BoundedSessionAttributes.put(session, "savedNoteText", ChartSessionKeys.lastSavedNoteText(demo), savedStr); // nosemgrep: tainted-session-from-http-request, tainted-session-from-http-request-deepsemgrep

        caseManagementMgr.getEditors(note);

        if (newNote) {
            logAction = LogConst.ADD;
        } else if (note.isArchived()) {
            logAction = LogConst.ARCHIVE;
        } else {
            logAction = LogConst.UPDATE;
        }

        LogAction.addLog(providerNo, logAction, LogConst.CON_CME_NOTE, String.valueOf(note.getId()), request.getRemoteAddr(), demo, NoteAuditData.describe(note));

        String f = request.getParameter("forward");
        if (f != null && f.equals("none")) {
            response.setContentType("text/plain");
            response.setCharacterEncoding("UTF-8");
            response.getWriter().println(note.getId()); // nosemgrep: java.lang.security.audit.xss.no-direct-response-writer.no-direct-response-writer -- text/plain response writing numeric note id
            return null;
        }

        this.setReloadUrl("/CaseManagementView?" + reloadUrl);
        return "listCPPNotes";
    }

    /** Publish persisted issue identities only after the CPP transaction has committed. */
    private static void bindSavedCppIssues(List<CheckBoxBean> checkboxes, Set<CaseManagementIssue> savedIssues) {
        Map<Long, CaseManagementIssue> savedByIssue = new HashMap<>();
        for (CaseManagementIssue issue : savedIssues) savedByIssue.put(issue.getIssue_id(), issue);
        for (CheckBoxBean checkbox : checkboxes) {
            if (checkbox.getIssue().getId() != null) continue;
            CaseManagementIssue saved = savedByIssue.get(checkbox.getIssue().getIssue_id());
            if (saved != null) checkbox.setIssue(saved);
        }
    }

    /** Resolve CPP form fields without writing or changing persisted extension rows. */
    private List<CaseManagementNoteExt> readSubmittedCppExtensions(String[] names, String[] keys) {
        List<CaseManagementNoteExt> submitted = new ArrayList<>();
        for (int i = 0; i < names.length; i++) {
            String value = request.getParameter(names[i]);
            if (value == null) continue;
            CaseManagementNoteExt extension = new CaseManagementNoteExt();
            extension.setKeyVal(keys[i]);
            boolean dateField = i <= 2;
            if (!dateField) extension.setValue(value);
            if (!dateField || writePartialDate(value, extension)) submitted.add(extension);
        }
        return submitted;
    }

    /** Bind a new note to this chart's appointment, without changing an existing note's visit. */
    static int resolveNoteAppointmentNo(CaseManagementNote note, String requestAppointmentNo,
                                        String sessionAppointmentNo,
                                        java.util.function.IntFunction<Appointment> findAppointment) {
        if (note.getId() != null && note.getId() > 0) return note.getAppointmentNo();
        String candidate = requestAppointmentNo != null ? requestAppointmentNo : sessionAppointmentNo;
        if (candidate == null || !candidate.matches("[0-9]{1,9}") || "0".equals(candidate)) return 0;
        int appointmentNo = Integer.parseInt(candidate);
        Appointment appointment = findAppointment.apply(appointmentNo);
        if (appointment == null || !String.valueOf(appointment.getDemographicNo()).equals(note.getDemographic_no())) {
            return 0;
        }
        return appointmentNo;
    }

    /** Rebuilds a patient-bound billing link for every full editor response. */
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "Canonicalizes a configured province code, not a patient/provider identity or an authorization decision")
    private void prepareBillingUrl(String demono) throws java.io.UnsupportedEncodingException {
        HttpSession session = request.getSession();
        String url = "";
        if ("casemgmt".equals(request.getAttribute("from"))) {

            String province = CarlosProperties.getInstance().getProperty("billregion", "").trim().toUpperCase(java.util.Locale.ROOT);

            EctSessionBean bean = encounterForPatient(demono);

            if (bean.appointmentNo == null) {
                bean.appointmentNo = "0";
            }
            // casemgmt_oscar_baseurl is already the application root (Index2.jsp stores the context
            // path, and navigation.jsp appends routes to it directly), so the context path must not
            // be added again. An absent or blank base (session not entered through Index2) falls back
            // to the request's own context path rather than rendering a literal "null/billing".
            String bsurl = (String) session.getAttribute("casemgmt_oscar_baseurl");
            if (StringUtils.isBlank(bsurl)) {
                bsurl = request.getContextPath();
            }
            Date today = new Date();
            Calendar todayCal = Calendar.getInstance();
            todayCal.setTime(today);

            String Hour = Integer.toString(todayCal.get(Calendar.HOUR));
            String Min = Integer.toString(todayCal.get(Calendar.MINUTE));

            String default_view = CarlosProperties.getInstance().getProperty("default_view", "");

            url = bsurl + "/billing?billRegion=" + java.net.URLEncoder.encode(province, "UTF-8") + "&billForm=" + java.net.URLEncoder.encode(default_view, "UTF-8") + "&hotclick=" + java.net.URLEncoder.encode("", "UTF-8") + "&appointment_no=" + bean.appointmentNo + "&appointment_date=" + bean.appointmentDate + "&start_time=" + Hour + ":" + Min + "&demographic_no=" + bean.demographicNo
                    + "&providerview=" + bean.curProviderNo + "&user_no=" + bean.providerNo + "&apptProvider_no=" + bean.curProviderNo + "&bNewForm=1&status=t";

            request.setAttribute("billing_url", url);
        }

    }

    /** Builds missing legacy billing metadata from this request's patient, never another window. */
    private EctSessionBean encounterForPatient(String demographicNo) {
        EctSessionBean bean = EncounterPatientContext.findEncounter(request, demographicNo);
        if (bean == null) {
            LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
            var demographic = SpringUtils.getBean(DemographicManager.class).getDemographic(loggedInInfo, demographicNo);
            bean = new EctSessionBean();
            bean.demographicNo = demographicNo;
            bean.providerNo = loggedInInfo.getLoggedInProviderNo();
            bean.curProviderNo = bean.providerNo;
            bean.patientFirstName = demographic == null ? "" : demographic.getFirstName();
            bean.patientLastName = demographic == null ? "" : demographic.getLastName();
        }
        String requestedAppointment = request.getParameter("appointmentNo");
        if (StringUtils.isBlank(requestedAppointment)) requestedAppointment = bean.appointmentNo;
        bean.appointmentNo = "0";
        bean.appointmentDate = UtilDateUtilities.DateToString(new Date(), "yyyy-MM-dd");
        if (requestedAppointment != null && requestedAppointment.matches("[1-9][0-9]{0,8}")) {
            Appointment appointment = SpringUtils.getBean(OscarAppointmentDao.class).find(Integer.valueOf(requestedAppointment));
            if (appointment != null && demographicNo.equals(String.valueOf(appointment.getDemographicNo()))) {
                bean.appointmentNo = requestedAppointment;
                bean.appointmentDate = UtilDateUtilities.DateToString(appointment.getAppointmentDate(), "yyyy-MM-dd");
            }
        }
        return bean;
    }

    private void bindNoteAppointment(CaseManagementNote note) {
        EctSessionBean encounter = EncounterPatientContext.findEncounter(request, note.getDemographic_no());
        note.setAppointmentNo(resolveNoteAppointmentNo(note, request.getParameter("appointmentNo"),
                encounter == null ? null : encounter.appointmentNo,
                id -> SpringUtils.getBean(OscarAppointmentDao.class).find(id)));
    }

    private long noteSave() throws Exception {
        return noteSave(null, null);
    }

    // FindSecBugs IMPROPER_UNICODE: compares on/persist/null/empty form flags and sentinels, not provider identities or secrets.
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive form flags and null/empty sentinels; provider identities and secrets are not case-folded")
    private long noteSave(CaseManagementEntryFormBean stagedForm, CaseManagementIssue removedIssue) throws Exception {
        if (!requireNoteWriteAccess()) return -1L;
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        String providerNo = loggedInInfo.getLoggedInProviderNo();

        //Before we do anything we make sure we still have the lock on the note
        HttpSession session = request.getSession();
        String demo = getDemographicNo(request);
        String sessionFrmName = ChartProgramContext.formKey(request, demo);

        CaseManagementEntryFormBean sessionFrm = stagedForm != null ? stagedForm
                : (CaseManagementEntryFormBean) session.getAttribute(sessionFrmName); // nosemgrep: tainted-session-from-http-request, tainted-session-from-http-request-deepsemgrep -- FP (CWE-501): read of own-session form bean keyed by validated demographic scope

        if (sessionFrm == null) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return -1L;
        }
        CaseManagementNote note = sessionFrm.getCaseNote();
        if (note == null || !demo.equals(note.getDemographic_no())) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            return -1L;
        }
        CasemgmtNoteLock selectedLock = fullFormNoteLock(demo, note);
        if (selectedLock == null) return -1L;
        List<CheckBoxBean> checklist = sessionFrm.getIssueCheckList();
        List<CheckBoxBean> checkedlist = checklist == null ? null : new ArrayList<>(checklist);
        boolean deletingById = removedIssue != null && "true".equals(request.getParameter("issueSelectionById"));
        if (!deletingById && !matchesRenderedIssueChecklist(checkedlist)) {
            response.setStatus(HttpServletResponse.SC_CONFLICT);
            return -1L;
        }
        String noteTxt = this.getCaseNote_note();
        noteTxt = StringUtils.trimToNull(noteTxt);
        if (noteTxt == null || noteTxt.equals("")) return -1L;

        // Read the encounter date before the session note is touched: an unreadable one refuses
        // the whole save (#4711) and must leave the note the chart still shows unchanged.
        Date dateObserve;
        try {
            dateObserve = NoteObservationDate.parse(this.getObservation_date(), LocaleUtils.resolveBundleLocale(request));
            if (rejectFutureObservationDate(dateObserve)) return -1L;
        } catch (ParseException unreadable) {
            rejectObservationDate();
            return -1L;
        }

        NoteTimes times = readNoteTimes(true);
        if (times == null) return -1L;

        bindNoteAppointment(note);
        note.setNote(noteTxt);

        Provider provider = loggedInInfo.getLoggedInProvider();
        String userName = provider != null ? provider.getFullName() : "";

        CaseManagementCPP cpp = this.caseManagementMgr.getCPP(demo);
        if (cpp == null) {
            cpp = new CaseManagementCPP();
            cpp.setDemographic_no(demo);
        }
        String lastSavedNoteString = (String) session.getAttribute(ChartSessionKeys.lastSavedNoteText(demo)); // nosemgrep: tainted-session-from-http-request, tainted-session-from-http-request-deepsemgrep -- ChartSessionKeys accepts only a digits-only patient number

        // bug fix - encounter type was not being updated.
        String encounterType = request.getParameter("caseNote.encounter_type");
        if (encounterType != null) {
            note.setEncounter_type(encounterType);
        }

        times.applyTo(note);

        String sign = request.getParameter("sign");
        if (sign == null) {
            note.setSigning_provider_no("");
            note.setSigned(false);
            sessionFrm.setSign("off");
        } else if (sign.equalsIgnoreCase("persist")) {

            if (note.isSigned()) {
                note.setSigning_provider_no(providerNo);
                note.setSigned(true);
            } else {
                note.setSigning_provider_no("");
                note.setSigned(false);
                sessionFrm.setSign("off");
            }
        } else if (sign.equalsIgnoreCase("on")) {
            note.setSigning_provider_no(providerNo);
            note.setSigned(true);
        } else {
            note.setSigning_provider_no("");
            note.setSigned(false);
            sessionFrm.setSign("off");
        }

        note.setProviderNo(providerNo);
        if (provider != null) note.setProvider(provider);

        // if this is an update, don't overwrite the program id
        if (note.getProgram_no() == null || note.getProgram_no().equals("") || "0".equals(note.getProgram_no())) {
            String programId = ChartProgramContext.resolve(request);
            if (programId == null || "null".equalsIgnoreCase(programId)) {
                EctProgram ectProgram = new EctProgram(session);
                programId = ectProgram.getProgram(providerNo);
                ChartProgramContext.remember(request, programId); // nosemgrep: tainted-session-from-http-request, tainted-session-from-http-request-deepsemgrep
            }
            note.setProgram_no(programId);
        }

        /* get the checked issue save into note */
        // this goes into the database casemgmt_issue table
        List<CaseManagementIssue> issuelist = new ArrayList<CaseManagementIssue>();

        // this is for debugging, please keep it for future development
        // System.out.println("Checkedlist from sessionFrm: " + Arrays.toString(checkedlist));
        // this gets attached to the CaseManagementNote object
        Set<CaseManagementIssue> issueset = new HashSet<CaseManagementIssue>();
        Set<CaseManagementNote> noteSet = new HashSet<CaseManagementNote>();
        String ongoing = "";
        note.setIssues(issueset);
        if (checkedlist != null) {
            ongoing = prepareCheckedIssues(request, demo, issuelist, checkedlist, issueset, noteSet, removedIssue);
        }

        if (removedIssue != null) checkedlist.removeIf(checkbox -> removedIssue.getId().equals(checkbox.getIssue().getId()));

        sessionFrm.setIssueCheckList(checkedlist);
        note.setIssues(issueset);

        /* remove signature and the related issues from note */
        String noteString = note.getNote();
        noteString = removeCurrentIssue(noteString);
        note.setNote(noteString);

        String resident = request.getParameter("resident");
        if (resident != null && !"null".equalsIgnoreCase(resident) && !"".equalsIgnoreCase(resident)) {
            String reviewer = request.getParameter("reviewer");
            String residentMsg = "";
            ProviderDataDao providerDataDao = SpringUtils.getBean(ProviderDataDao.class);

            if (!"null".equalsIgnoreCase(reviewer) && !"".equalsIgnoreCase(reviewer)) {
                ProviderData providerData = providerDataDao.find(reviewer);
                residentMsg = "\n\n***Reviewed with " + providerData.getLastName() + ", " + providerData.getFirstName() + "***\n";
            }

            String supervisor = request.getParameter("supervisor");
            if (!"null".equalsIgnoreCase(supervisor) && !"".equalsIgnoreCase(supervisor)) {
                ProviderData providerData = providerDataDao.find(supervisor);
                residentMsg = "\n\n***Not yet verified by " + providerData.getLastName() + ", " + providerData.getFirstName() + "***\n";
            }

            noteString = note.getNote();
            noteString += residentMsg;
            note.setNote(noteString);

        }

        /* add issues into notes */
        String includeIssue = request.getParameter("includeIssue");
        if (includeIssue == null || !includeIssue.equals("on")) {
            /* set includeissue in note */
            note.setIncludeissue(false);
            sessionFrm.setIncludeIssue("off");
        } else {
            note.setIncludeissue(true);
            /* add the related issues to note */

            String issueString = new String();
            issueString = createIssueString(issueset);
            // insert the string before signiture

            int index = noteString.indexOf("\n[[");
            if (index >= 0) {
                String begString = noteString.substring(0, index);
                String endString = noteString.substring(index + 1);
                note.setNote(begString + issueString + endString);
            } else {
                note.setNote(noteString + issueString);
            }
        }

        // update appointment and add verify message to note if verified
        String verifyStr = request.getParameter("verify");
        boolean verify = false;
        if (verifyStr != null && verifyStr.equalsIgnoreCase("on")) {
            verify = true;
        }

        Date now = new Date();

        ResourceBundle props = ResourceBundle.getBundle("oscarResources", request.getLocale());
        if (dateObserve != null) {
            note.setObservation_date(dateObserve);
        } else if ((note.getId() == null || note.getId() <= 0) && note.getObservation_date() == null) {
            note.setObservation_date(now);
        }

        note.setUpdate_date(now);

        try {
            // The lock found above is checked again inside the save's transaction and held until
            // it commits, so a save that was overtaken by a takeover stores nothing.
            CaseManagementNote submitted = note;
            CaseManagementCPP chartSummary = cpp;
            String ongoingIssues = ongoing;
            boolean verified = verify;
            String draftProgram = ChartProgramContext.resolve(request);
            Integer openedDraftId = openedDraftId();
            note = caseManagementMgr.saveWithOwnedNoteLock(selectedLock, () -> {
                if (openedDraftId != null) {
                    return caseManagementMgr.saveCaseManagementNote(loggedInInfo, submitted, issuelist, chartSummary, ongoingIssues,
                            verified, request.getLocale(), now, userName, providerNo, request.getRemoteAddr(),
                            lastSavedNoteString, draftProgram, removedIssue, openedDraftId);
                }
                return removedIssue == null
                        ? caseManagementMgr.saveCaseManagementNote(loggedInInfo, submitted, issuelist, chartSummary, ongoingIssues,
                            verified, request.getLocale(), now, userName, providerNo, request.getRemoteAddr(),
                            lastSavedNoteString, draftProgram)
                        : caseManagementMgr.saveCaseManagementNote(loggedInInfo, submitted, issuelist, chartSummary, ongoingIssues,
                            verified, request.getLocale(), now, userName, providerNo, request.getRemoteAddr(),
                            lastSavedNoteString, draftProgram, removedIssue);
            }, CaseManagementNote::getId);
        } catch (NoteLockLostException lost) {
            response.setHeader("X-Carlos-Note-Lock-Lost", "true");
            response.setStatus(HttpServletResponse.SC_CONFLICT);
            return -1;
        } catch (RuntimeException e) {
            if (!StaleNoteRevisionException.isConflict(e)) throw e;
            response.setStatus(HttpServletResponse.SC_CONFLICT);
            return -1;
        }
        // Publish generated issue identities only after the note transaction commits.
        if (checkedlist != null) {
            for (CheckBoxBean checkbox : checkedlist) {
                for (CaseManagementIssue savedIssue : issuelist) {
                    if (checkbox.getIssue().getIssue_id() == savedIssue.getIssue_id()) {
                        checkbox.setIssue(savedIssue);
                        break;
                    }
                }
            }
        }
        caseManagementMgr.getEditors(note);
        this.setCaseNote(note);
        sessionFrm.setCaseNote(note);

        // Another program window can own the patient's cached lock. Only the exact lock this
        // full save ran under follows the note to its new revision; its stored row was pointed
        // there inside the save's transaction.
        selectedLock.setNoteId(note.getId());
        CasemgmtNoteLock cached = (CasemgmtNoteLock) session.getAttribute(NOTE_LOCK_SESSION_PREFIX + demo); // nosemgrep: tainted-session-from-http-request, tainted-session-from-http-request-deepsemgrep -- own-session lock keyed by validated patient
        if (cached != null && Objects.equals(cached.getId(), selectedLock.getId())) {
            // Do not reinstall an older editor's cache over one published during this read.
            cached.setNoteId(note.getId());
        }

        return note.getId();
    }

    private boolean containsIssue(List<CaseManagementIssue> issuelist, CaseManagementIssue issue) {
        for (CaseManagementIssue tempIssue : issuelist) {
            if (tempIssue == issue || (tempIssue.getId() != null && tempIssue.getId().equals(issue.getId()))) return true;
        }

        return (false);
    }

    private void copyIssueDisplayToCaseManagementIssue(CaseManagementIssue caseManagementIssue, IssueDisplay issueDisplay) {
        caseManagementIssue.setAcute(ISSUE_ACUTE.equals(issueDisplay.acute));
        caseManagementIssue.setCertain(ISSUE_CERTAIN.equals(issueDisplay.certain));
        caseManagementIssue.setMajor(ISSUE_MAJOR.equals(issueDisplay.major));
        caseManagementIssue.setResolved(ISSUE_RESOLVED.equals(issueDisplay.resolved));
    }

    /** Validates the rendered order before applying positional issue selections. */
    private boolean matchesRenderedIssueChecklist(List<CheckBoxBean> checklist) {
        String[] rendered = request.getParameterValues("renderedIssueIdentity");
        if (rendered == null) {
            // A missing checkbox can clear a link, so a nonempty checklist always needs its identities.
            return (checklist == null || checklist.isEmpty()) && request.getParameterMap().keySet().stream()
                    .noneMatch(name -> name.startsWith("issueCheckList[") && name.endsWith("].checked"));
        }

        int size = checklist == null ? 0 : checklist.size();
        if (rendered.length != size + 1 || !"".equals(rendered[0])) return false;
        for (int index = 0; index < size; index++) {
            CaseManagementIssue issue = checklist.get(index).getIssue();
            String identity = Objects.toString(issue.getId(), "") + ":" + Objects.toString(issue.getIssue_id(), "");
            if (!identity.equals(rendered[index + 1])) return false;
        }
        return true;
    }

    // The case-insensitive comparison reads a fixed editor checkbox token. Issue authorization
    // uses patient ownership and write permission.
    @SuppressFBWarnings(value = "IMPROPER_UNICODE",
            justification = "Compares a fixed editor checkbox token. Issue authorization uses patient ownership and write permission.")
    private String prepareCheckedIssues(HttpServletRequest request, String demo, List<CaseManagementIssue> issuelist,
                                        List<CheckBoxBean> checkedlist, Set issueset, Set noteSet,
                                        CaseManagementIssue removedIssue) {
        int demographicNo = Integer.parseInt(demo);
        boolean selectionById = "true".equals(request.getParameter("issueSelectionById"));
        Set<String> selectedIssues = submittedIssueIds(request, "selectedCaseIssueId");
        Set<String> selectedCatalogIssues = submittedIssueIds(request, "selectedCatalogIssueId");
        boolean legacy = !Boolean.parseBoolean((String) request.getSession().getAttribute("newCaseManagement"));
        StringBuilder ongoing = new StringBuilder();

        for (int i = 0; i < checkedlist.size(); i++) {
            CheckBoxBean checkBoxBean = checkedlist.get(i);
            CaseManagementIssue editorIssue = checkBoxBean.getIssue();
            Long existingId = editorIssue.getId();
            if (removedIssue != null && removedIssue.getId().equals(existingId)) continue;
            IssueDisplay issueDisplay = checkBoxBean.getIssueDisplay();
            boolean persisted = existingId != null && existingId > 0;
            String editorChecked = checkBoxBean.getChecked();
            boolean editorSelected = editorChecked != null && "on".equals(editorChecked.toLowerCase(Locale.ROOT));
            boolean selected;
            if (selectionById) {
                selected = persisted ? selectedIssues.contains(existingId.toString())
                        : selectedCatalogIssues.contains(Long.toString(editorIssue.getIssue_id()));
            } else {
                selected = removedIssue == null && WebUtils.isChecked(request, "issueCheckList[" + i + "].checked");
            }
            // Old delete callers that lack the ID selection preserve the editor's associations.
            boolean isChecked = selected || (editorSelected && (legacy && persisted || removedIssue != null && !selectionById));

            if (removedIssue != null && persisted) {
                CaseManagementIssue stored = caseManagementIssueDao.findById(existingId);
                if (stored == null || !Integer.valueOf(demographicNo).equals(stored.getDemographic_no())) continue;
                // The delete saves associations by patient-issue identity. It has no flag edits
                // for the remaining stored issues, whose session flags may now be stale.
                CaseManagementIssue retained = copyIssueForRevision(stored);
                checkBoxBean.setIssue(retained);
                boolean keep = issueDisplay.isWriteAccess() ? isChecked : editorSelected;
                if (keep) {
                    issueset.add(retained);
                    checkBoxBean.setUsed(true);
                }
                checkBoxBean.setChecked(keep ? "on" : "off");
                if (!stored.isResolved()) ongoing.append(issueDisplay.getDescription()).append('\n');
                continue;
            }

            if (!issueDisplay.isWriteAccess()) {
                // Disabled controls are omitted from Form.serialize. Retain only the
                // server-selected association, without rewriting this issue's flags or date.
                CaseManagementIssue existing = caseManagementIssueDao.getIssuebyId(demo,
                        String.valueOf(checkBoxBean.getIssue().getIssue_id()));
                if (existing != null) {
                    if (editorSelected) issueset.add(copyIssueForRevision(existing));
                    if (!existing.isResolved()) ongoing.append(issueDisplay.getDescription()).append('\n');
                }
                continue;
            }

            if ("unresolved".equals(issueDisplay.resolved)) {
                ongoing.append(issueDisplay.getDescription()).append('\n');
            }

            CaseManagementIssue caseManagementIssue = findCheckedIssue(demo, issueDisplay, isChecked, issuelist);

            if (caseManagementIssue == null) continue;
            copyIssueDisplayToCaseManagementIssue(caseManagementIssue, issueDisplay);

            if (isChecked) {
                checkBoxBean.setChecked("on");
                checkBoxBean.setUsed(true);
                caseManagementIssue.setNotes(noteSet);

                issueset.add(caseManagementIssue);
            } else {
                checkBoxBean.setChecked("off");
                boolean isLocal = "local".equals(issueDisplay.location);
                if (!isLocal) {
                    checkBoxBean.setUsed(false);
                } else {
                    checkBoxBean.setUsed(caseManagementNoteDao.haveIssue(issueDisplay.code, demographicNo));
                }
            }

            if (!containsIssue(issuelist, caseManagementIssue)) issuelist.add(caseManagementIssue);
        }
        return ongoing.toString();
    }

    private static Set<String> submittedIssueIds(HttpServletRequest request, String parameter) {
        String[] values = request.getParameterValues(parameter);
        return values == null ? Set.of() : new HashSet<>(Arrays.asList(values));
    }

    private CaseManagementIssue findCheckedIssue(String demo, IssueDisplay display, boolean checked,
                                                 List<CaseManagementIssue> pending) {
        CaseManagementIssue existing = caseManagementIssueDao.getIssuebyIssueCode(demo, display.code);
        if (existing != null) return copyIssueForRevision(existing);
        if (!checked) return null;
        Issue issue = issueDao.findIssueByCode(display.code);
        return issue == null ? null : prepareCheckedIssue(demo, issue, pending);
    }

    private CaseManagementIssue prepareCheckedIssue(String demo, Issue issue, List<CaseManagementIssue> pending) {
        CaseManagementIssue existing = caseManagementIssueDao.getIssuebyId(demo, String.valueOf(issue.getId()));
        if (existing != null) return copyIssueForRevision(existing);
        for (CaseManagementIssue prepared : pending) {
            if (prepared.getIssue_id() == issue.getId()) return prepared;
        }
        // Persist with the note transaction, keeping the chart's origin rather than a shared note's program.
        String program = ChartProgramContext.resolve(request);
        Integer origin = program != null && program.matches("[1-9][0-9]*") ? Integer.valueOf(program) : null;
        return prepareCaseIssue(demo, issue, origin);
    }

    private static CaseManagementIssue copyIssueForRevision(CaseManagementIssue issue) {
        CaseManagementIssue copy = new CaseManagementIssue(issue);
        copy.setId(issue.getId());
        copy.setProgram_id(issue.getProgram_id());
        copy.setNotes(new HashSet<>());
        return copy;
    }

    public String save() throws Exception {
        if (!requireNoteWriteAccess()) return NONE;
        HttpSession session = request.getSession();
        if (session == null || session.getAttribute("userrole") == null) return "expired";

        request.setAttribute("change_flag", "false");

        String demono = getDemographicNo(request);
        // Check the selected program editor, not the patient-wide cache another window may own.
        // noteSave repeats this check after preparing display metadata, so a takeover in between
        // cannot turn an initially valid request into a write under the replacement lock.
        String unsavedNoteText = request.getParameter("caseNote_note");
        if (unsavedNoteText == null) unsavedNoteText = this.getCaseNote_note();
        CaseManagementEntryFormBean selectedForm = (CaseManagementEntryFormBean) session.getAttribute(
                ChartProgramContext.formKey(request, demono)); // nosemgrep: tainted-session-from-http-request, tainted-session-from-http-request-deepsemgrep -- read of this session's validated patient/program editor form
        if (selectedForm != null && selectedForm.getCaseNote() != null
                && demono.equals(selectedForm.getCaseNote().getDemographic_no())
                && fullFormNoteLock(demono, selectedForm.getCaseNote()) == null) {
            return rejectedFullFormSave(unsavedNoteText, "view");
        }

        request.setAttribute("demoName", getDemoName(demono));
        request.setAttribute("demoAge", getDemoAge(demono));
        request.setAttribute("demoDOB", getDemoDOB(demono));

        request.setAttribute("from", sanitizeFromParam(request.getParameter("from")));
        long noteId = noteSave();
        if (noteId < 0) return rejectedFullFormSave(unsavedNoteText, "view");


        /* prepare the message */
        addActionMessage(getText("note.saved"));
        String chain = request.getParameter("chain");
        String chainResult = sanitizeChainResultName(chain);

        if (chainResult != null) {
            return chainResult;
        } else if (StringUtils.isNotBlank(chain)) {
            logger.warn("Rejected invalid chain result target");
        }

        return "view";
    }

    /**
     * Refuses a note save whose encounter date {@link NoteObservationDate} cannot read (#4711),
     * with 400 instead of the unhandled {@code ParseException} that answered 500. The posted value
     * is not logged: it is client-supplied text about a patient's visit.
     */
    private void rejectObservationDate() {
        logger.warn("Note save refused: the posted encounter date could not be read");
        response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
        request.setAttribute(OBSERVATION_DATE_REJECTED, Boolean.TRUE);
    }

    /** A future clinical date is invalid; refuse before touching the draft or persistent state. */
    private boolean rejectFutureObservationDate(Date date) {
        if (date == null || !date.after(new Date())) return false;
        response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
        request.setAttribute(OBSERVATION_DATE_REJECTED, Boolean.TRUE);
        request.setAttribute("DateError", ResourceBundle.getBundle("oscarResources", request.getLocale())
                .getString("encounter.observationDateFuture.msg"));
        return true;
    }

    /** Keep a rejected full-form draft available when the response replaces the editor page. */
    private String rejectedFullFormSave(String unsavedNoteText, String fallbackResult) {
        if (Boolean.TRUE.equals(request.getAttribute(OBSERVATION_DATE_REJECTED))
                || Boolean.TRUE.equals(request.getAttribute(NOTE_INPUT_REJECTED))) {
            request.setAttribute("unsavedNoteText", unsavedNoteText);
            return "windowCloseError";
        }
        if (response.getStatus() != HttpServletResponse.SC_CONFLICT) return fallbackResult;
        request.setAttribute("noteRevisionConflict", Boolean.TRUE);
        request.setAttribute("unsavedNoteText", unsavedNoteText);
        return RequestNegotiation.isAjax(request) ? NONE : "windowCloseError";
    }

    /** Preserve missing fields, clear explicit blanks, and validate every value before applying any. */
    private NoteTimes readNoteTimes() {
        return readNoteTimes(false);
    }

    /** Preserve missing fields, clear explicit blanks, and validate encounter duration (enforcing mandatory duration on note saves). */
    private NoteTimes readNoteTimes(boolean enforceMandatory) {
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
            io.github.carlos_emr.carlos.commn.dao.SystemPreferencesDao prefDao =
                    SpringUtils.getBean(io.github.carlos_emr.carlos.commn.dao.SystemPreferencesDao.class);
            return prefDao != null && prefDao.isReadBooleanPreference(
                    io.github.carlos_emr.carlos.commn.model.SystemPreferences.CLINIC_SETTINGS_KEYS.enable_encounter_time);
        } catch (RuntimeException ignored) {
            return false;
        }
    }

    private static final class NoteTimes {
        private final Integer[] values;
        private final boolean[] supplied;

        private NoteTimes(Integer[] values, boolean[] supplied) {
            this.values = values;
            this.supplied = supplied;
        }

        private void applyTo(CaseManagementNote note) {
            if (supplied[0]) note.setHourOfEncounterTime(values[0]);
            if (supplied[1]) note.setMinuteOfEncounterTime(values[1]);
        }
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    public String ajaxsave() throws Exception {
        if (!requireNoteWriteAccess()) return NONE;
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        String providerNo = loggedInInfo.getLoggedInProviderNo();
        HttpSession session = request.getSession();
        if (session.getAttribute("userrole") == null) return "expired";
        // An issue-only revision must retain the note's indentation and final signature newline.
        String noteTxt = request.getParameter("noteTxt");
        if (StringUtils.isBlank(noteTxt)) return null;
        String demo = getDemographicNo(request);

        Date dateObserve;
        try {
            dateObserve = NoteObservationDate.parse(request.getParameter("obsDate"), LocaleUtils.resolveBundleLocale(request));
            if (rejectFutureObservationDate(dateObserve)) return null;
        } catch (ParseException unreadable) {
            rejectObservationDate();
            return null;
        }
        String noteId = request.getParameter("nId");
        Long reference = compactNoteReference(noteId);
        if (reference == null) return null;
        boolean newNote = reference == 0;
        String program = (String) request.getAttribute(AUTHORIZED_NOTE_PROGRAM);
        String sessionName = ChartProgramContext.formKey(request, demo);
        CaseManagementEntryFormBean sessionFrm = (CaseManagementEntryFormBean) session.getAttribute(sessionName); // nosemgrep: tainted-session-from-http-request, tainted-session-from-http-request-deepsemgrep -- own-session editor selected by authenticated chart context
        CaseManagementNote selected = sessionFrm == null ? null : sessionFrm.getCaseNote();
        if (selected == null || !demo.equals(selected.getDemographic_no())) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            return null;
        }
        long selectedId = selected.getId() == null ? 0 : Math.max(0, selected.getId());
        // The client saves the old editor before asynchronously opening the next note.
        // Bind to that editor, then find its own lock; the patient cache can already
        // contain the next editor's lock while this save-before-switch is in flight.
        if (selectedId != reference) {
            response.setStatus(HttpServletResponse.SC_CONFLICT);
            return null;
        }
        CasemgmtNoteLock selectedLock = ownedNoteLock(demo, selectedId);
        if (selectedLock == null) return null;
        CaseManagementNote source = newNote ? null : caseManagementMgr.getNote(noteId);
        if (!newNote && (source == null || !demo.equals(source.getDemographic_no()))) {
            response.setStatus(HttpServletResponse.SC_NOT_FOUND);
            return null;
        }
        if (!newNote && program != null && !"0".equals(program) && caseManagementMgr.filterNotes(
                loggedInInfo, providerNo, List.of(source), program).isEmpty()) {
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
            if (checkedlist == null || numIssues < 0 || numIssues > checkedlist.size()) throw new NumberFormatException();
        } catch (NumberFormatException invalidForm) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return null;
        }
        if (!matchesRenderedIssueChecklist(checkedlist)) {
            response.setStatus(HttpServletResponse.SC_CONFLICT);
            return null;
        }
        NoteTimes times = readNoteTimes(true);
        if (times == null) return null;
        Date now = new Date();
        CaseManagementNote note = newNote ? new CaseManagementNote() : source.copyForRevision();
        if (!newNote) note.setId(source.getId());
        note.setDemographic_no(demo);
        bindNoteAppointment(note);
        if (dateObserve != null) note.setObservation_date(dateObserve);
        else if (newNote && note.getObservation_date() == null) note.setObservation_date(now);
        String history = newNote ? "" : "---------History Record---------" + StringUtils.defaultString(source.getHistory());
        note.setNote(noteTxt);
        note.setHistory(noteTxt + "[[" + now + "]]" + history);
        note.setSigning_provider_no(note.isSigned() ? providerNo : "");
        note.setProviderNo(providerNo);
        Provider provider = loggedInInfo.getLoggedInProvider();
        if (provider != null) note.setProvider(provider);
        if (newNote) {
            note.setProgram_no(program);
            AdmissionManager admissions = getSpringContext().getBean(AdmissionManager.class);
            note.setReporter_program_team(resolveReporterProgramTeamId(admissions, program, demo));
        }

        List<CaseManagementIssue> issues = new ArrayList<>();
        Set<CaseManagementIssue> selectedIssues = new LinkedHashSet<>();
        List<CheckBoxBean> stagedCheckboxes = new ArrayList<>(checkedlist);
        for (int i = 0; i < numIssues; i++) {
            CheckBoxBean original = checkedlist.get(i);
            CaseManagementIssue originalIssue = original.getIssue();
            if (originalIssue == null || !Integer.valueOf(demo).equals(originalIssue.getDemographic_no())) {
                response.setStatus(HttpServletResponse.SC_FORBIDDEN);
                return null;
            }
            CaseManagementIssue issue = new CaseManagementIssue(originalIssue);
            issue.setId(originalIssue.getId());
            issue.setProgram_id(originalIssue.getProgram_id());
            issue.setNotes(new HashSet<>());
            boolean checked = "on".equalsIgnoreCase(request.getParameter("issue" + i));
            if (checked) selectedIssues.add(issue);
            issues.add(issue);
            CheckBoxBean checkbox = new CheckBoxBean();
            checkbox.setIssue(issue);
            checkbox.setChecked(checked ? "on" : "off");
            checkbox.setIssueDisplay(original.getIssueDisplay());
            checkbox.setUsed(original.isUsed());
            stagedCheckboxes.set(i, checkbox);
        }
        note.setIssues(selectedIssues);
        note.setIncludeissue(false);
        note.setUpdate_date(now);
        if (note.getCreate_date() == null) note.setCreate_date(now);
        note.setEncounter_type(request.getParameter("caseNote.encounter_type"));
        times.applyTo(note);

        CaseManagementManager.CompactSaveResult saved;
        try {
            // As for the full form: the lock is checked again inside the save's transaction.
            CaseManagementNote submitted = note;
            Integer openedDraftId = openedDraftId();
            saved = caseManagementMgr.saveWithOwnedNoteLock(selectedLock,
                    () -> openedDraftId == null
                            ? caseManagementMgr.saveCompactNoteRevision(loggedInInfo, submitted, issues, program)
                            : caseManagementMgr.saveCompactNoteRevision(loggedInInfo, submitted, issues, program, openedDraftId),
                    result -> result.note().getId());
        } catch (NoteLockLostException lost) {
            response.setHeader("X-Carlos-Note-Lock-Lost", "true");
            response.setStatus(HttpServletResponse.SC_CONFLICT);
            return null;
        } catch (RuntimeException error) {
            if (!StaleNoteRevisionException.isConflict(error)) throw error;
            response.setStatus(HttpServletResponse.SC_CONFLICT);
            return null;
        }
        note = saved.note();
        for (int i = 0; i < numIssues; i++) stagedCheckboxes.get(i).setIssue(saved.issues().get(i));
        caseManagementMgr.getEditors(note);
        sessionFrm.setCaseNote(note);
        sessionFrm.setIssueCheckList(stagedCheckboxes);
        // The stored lock row followed the note to this revision inside the save's transaction.
        selectedLock.setNoteId(note.getId());
        CasemgmtNoteLock cachedLock = (CasemgmtNoteLock) session.getAttribute(NOTE_LOCK_SESSION_PREFIX + demo); // nosemgrep: tainted-session-from-http-request, tainted-session-from-http-request-deepsemgrep -- own-session patient lock cache
        if (cachedLock != null && Objects.equals(cachedLock.getId(), selectedLock.getId())) {
            // Update the captured cache object without reinstalling it over a newer editor's cache.
            cachedLock.setNoteId(note.getId());
        }
        publishCommittedEditor(session, sessionName, sessionFrm, sessionFrm);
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
        return ISSUE_LIST_AJAX_RESULT;
    }

    /** Publishes a committed editor only while it is still selected, without holding database locks. */
    private static void publishCommittedEditor(HttpSession session, String key,
                                              CaseManagementEntryFormBean expected,
                                              CaseManagementEntryFormBean committed) {
        synchronized (org.springframework.web.util.WebUtils.getSessionMutex(session)) {
            if (session.getAttribute(key) == expected) {
                session.setAttribute(key, committed); // nosemgrep: tainted-session-from-http-request, tainted-session-from-http-request-deepsemgrep -- committed form retains its authenticated chart context and current editor identity
            }
        }
    }

    /** Coordinates cache installation with conditional removal, without holding database locks. */
    private static void storeCachedNoteLock(HttpSession session, String key, CasemgmtNoteLock lock) {
        synchronized (org.springframework.web.util.WebUtils.getSessionMutex(session)) {
            session.setAttribute(key, lock); // nosemgrep: tainted-session-from-http-request, tainted-session-from-http-request-deepsemgrep -- server-owned note lock under its authenticated patient cache key
        }
    }

    /** Puts the row in place of a stale cached copy of it, unless a newer editor has replaced that copy. */
    private static void replaceCachedNoteLockIfCurrent(HttpSession session, String key, CasemgmtNoteLock stale,
                                                       CasemgmtNoteLock row) {
        synchronized (org.springframework.web.util.WebUtils.getSessionMutex(session)) {
            if (session.getAttribute(key) == stale) {
                session.setAttribute(key, row); // nosemgrep: tainted-session-from-http-request, tainted-session-from-http-request-deepsemgrep -- the database row of the lock this session holds, under its authenticated patient cache key
            }
        }
    }

    /** Removes only the captured cache object if a newer editor has not replaced it. */
    private static void removeCachedNoteLockIfCurrent(HttpSession session, String key, CasemgmtNoteLock expected) {
        if (expected == null) return;
        synchronized (org.springframework.web.util.WebUtils.getSessionMutex(session)) {
            if (session.getAttribute(key) == expected) {
                session.removeAttribute(key); // nosemgrep: tainted-session-from-http-request, tainted-session-from-http-request-deepsemgrep -- only the exact previously authorized cache object
            }
        }
    }

    /** New editor DOM IDs are zero-prefixed counters (01) or legacy decimal IDs (0.1). */
    private Long compactNoteReference(String raw) {
        if (raw != null && raw.matches("0[0-9]*(?:\\.[0-9]+)?")) return 0L;
        try {
            if (raw == null || !raw.matches("[1-9][0-9]*")) throw new NumberFormatException();
            return Long.valueOf(raw);
        } catch (NumberFormatException invalidReference) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return null;
        }
    }

    /** A stale full form must never replace the note another window selected in this session. */
    private CasemgmtNoteLock fullFormNoteLock(String patient, CaseManagementNote selected) {
        long selectedId = selected.getId() == null ? 0L : Math.max(0L, selected.getId());
        String[] references = request.getParameterValues("noteId");
        // Older unsaved legacy forms did not post an ID. They remain new-note writes;
        // a persisted editor always needs the identity that was actually rendered.
        if (references == null || references.length == 0) {
            if (selectedId != 0) {
                response.setStatus(HttpServletResponse.SC_CONFLICT);
                return null;
            }
        } else {
            for (String raw : references) {
                Long reference = compactNoteReference(raw);
                if (reference == null || reference != selectedId) {
                    response.setStatus(HttpServletResponse.SC_CONFLICT);
                    return null;
                }
            }
        }
        return ownedNoteLock(patient, selectedId);
    }

    /** Resolves this editor's persisted lock without replacing another window's patient cache. */
    private CasemgmtNoteLock ownedNoteLock(String patient, long selectedId) {
        return ownedNoteLock(patient, selectedId, false);
    }

    /**
     * The persisted lock this session holds on the note, or null with 409. Unless an autosave's selection has moved
     * on, a missing lock also sets {@code X-Carlos-Note-Lock-Lost}. With no session at all it returns null and sets
     * nothing, as the expired-session paths answer that case.
     */
    private CasemgmtNoteLock ownedNoteLock(String patient, long selectedId, boolean autosave) {
        HttpSession session = request.getSession(false);
        if (session == null) {
            return null;
        }
        CasemgmtNoteLock owned;
        try {
            if (!NoteLockSessionHandoff.resumePending(casemgmtNoteLockDao, session)) {
                response.setStatus(HttpServletResponse.SC_CONFLICT);
                return null;
            }
            owned = readOwnedNoteLock(patient, selectedId);
            if (owned != null && !NoteLockLease.renew(casemgmtNoteLockDao, owned, System.currentTimeMillis())) {
                owned = null;
            }
            if (owned != null) {
                String cacheKey = NOTE_LOCK_SESSION_PREFIX + patient;
                CasemgmtNoteLock cached = (CasemgmtNoteLock) session.getAttribute(cacheKey);
                String provider = LoggedInInfo.requireLoggedInInfoFromSession(request).getLoggedInProviderNo();
                if (cached != null && Objects.equals(cached.getId(), owned.getId())
                        && !ownsNoteLock(cached, patient, selectedId, provider, session.getId())) {
                    replaceCachedNoteLockIfCurrent(session, cacheKey, cached, owned);
                }
            }
        } catch (RuntimeException failedLockRead) {
            logger.warn("Note lock validation failed ({})", failedLockRead.getClass().getSimpleName());
            response.setStatus(HttpServletResponse.SC_CONFLICT);
            return null;
        }
        if (owned == null) {
            if (!autosave || matchesAutosaveSelection(patient, selectedId, null)) {
                response.setHeader("X-Carlos-Note-Lock-Lost", "true");
            }
            response.setStatus(HttpServletResponse.SC_CONFLICT);
        }
        return owned;
    }

    /**
     * The persisted lock this session holds on the note, or null; a lock read that fails also gives null,
     * which refuses a save. Changes no response status or session entry.
     */
    private CasemgmtNoteLock findOwnedNoteLock(String patient, long selectedId) {
        try {
            return readOwnedNoteLock(patient, selectedId);
        } catch (RuntimeException failedLockRead) {
            logger.warn("Note lock validation failed ({})", failedLockRead.getClass().getSimpleName());
            return null;
        }
    }

    /** As {@link #findOwnedNoteLock}, except that a lock read that fails throws instead of reading as "no lock". */
    private CasemgmtNoteLock readOwnedNoteLock(String patient, long selectedId) {
        HttpSession session = request.getSession(false);
        if (session == null) {
            return null;
        }
        String sessionId = session.getId();
        String provider = LoggedInInfo.requireLoggedInInfoFromSession(request).getLoggedInProviderNo();
        CasemgmtNoteLock cached = (CasemgmtNoteLock) session.getAttribute(NOTE_LOCK_SESSION_PREFIX + patient); // nosemgrep: tainted-session-from-http-request, tainted-session-from-http-request-deepsemgrep -- authorized patient's cached lock
        if (cached != null && cached.getNoteId() != null && Math.max(0L, cached.getNoteId()) == selectedId) {
            CasemgmtNoteLock stored = casemgmtNoteLockDao.find(cached.getId());
            if (ownsNoteLock(stored, patient, selectedId, provider, sessionId)) return stored;
        } else {
            // A separate program's editor has a separate form but shares the patient
            // lock cache. Its own database lock remains usable by this same session.
            for (CasemgmtNoteLock stored : casemgmtNoteLockDao.findBySession(sessionId)) {
                if (ownsNoteLock(stored, patient, selectedId, provider, sessionId)) return stored;
            }
        }
        return null;
    }

    private static boolean ownsNoteLock(CasemgmtNoteLock lock, String patient, long noteId,
                                        String provider, String sessionId) {
        return lock != null && lock.getNoteId() != null && Math.max(0L, lock.getNoteId()) == noteId
                && patient.equals(String.valueOf(lock.getDemographicNo()))
                && Objects.equals(provider, lock.getProviderNo()) && Objects.equals(sessionId, lock.getSessionId());
    }

    private boolean isChartSessionExpired() {
        HttpSession session = request.getSession(false);
        return session == null || session.getAttribute("userrole") == null;
    }

    /**
     * Checks whether the current HTTP session holds a valid note lock for the given demographic.
     * The session-stored lock names the row; the row decides. The lock is held when that row still
     * exists and names the current request's session, which fails when another window or session
     * has taken the lock over and when this session's identifier has changed since. A stored copy
     * that still names the window a "continue in this window" move took the lock from (see
     * {@link #ownedNoteLock(String, long, boolean)}) is replaced by the row.
     *
     * @param demo String the demographic number to check lock ownership for
     * @return boolean true if this session owns the lock, false otherwise
     */
    private boolean hasNoteLock(String demo) {
        return heldNoteLock(demo) != null;
    }

    /**
     * The chart window's note lock as it is stored now, when this session holds it
     * ({@link #hasNoteLock}). A CPP save hands it to
     * {@link CaseManagementManager#saveWithOwnedNoteLock} so that the check holds until the save
     * commits: an idle lock can otherwise be handed to another editor between the check and the
     * commit ({@code CasemgmtNoteLockDao.claimIdle}).
     *
     * @param demo String the demographic number to check lock ownership for
     * @return CasemgmtNoteLock the stored lock, or null when this session does not hold it
     */
    private CasemgmtNoteLock heldNoteLock(String demo) {
        HttpSession session = request.getSession(false);
        if (session == null) {
            return null;
        }
        CasemgmtNoteLock casemgmtNoteLockSession = (CasemgmtNoteLock) session.getAttribute(NOTE_LOCK_SESSION_PREFIX + demo); // nosemgrep: tainted-session-from-http-request, tainted-session-from-http-request-deepsemgrep -- FP (CWE-501): read of own-session lock keyed by demographic scope
        try {
            if (casemgmtNoteLockSession == null) {
                return null;
            }
            CasemgmtNoteLock casemgmtNoteLock = casemgmtNoteLockDao.find(casemgmtNoteLockSession.getId());
            String currentSessionId = session.getId();
            // The stored row decides, not the session's copy of it: a "continue in this window" move
            // leaves the copy naming the window the lock was taken from (release/2026.08, #7019).
            if (casemgmtNoteLock == null || !Objects.equals(currentSessionId, casemgmtNoteLock.getSessionId())) {
                return null;
            }
            if (!Objects.equals(currentSessionId, casemgmtNoteLockSession.getSessionId())) {
                replaceCachedNoteLockIfCurrent(session, NOTE_LOCK_SESSION_PREFIX + demo, casemgmtNoteLockSession,
                        casemgmtNoteLock);
            }
            return casemgmtNoteLock;
        } catch (Exception e) {
            logger.warn("Lock check failed unexpectedly ({})", e.getClass().getSimpleName());
            return null;
        }
    }

    /**
     * Runs a CPP save while the chart window still holds its note lock, inside the save's own
     * transaction. A CPP item is a note of its own, not the note the lock is on, so the lock stays
     * on the note it names.
     *
     * @throws NoteLockLostException when the lock went to another editor before the save; nothing
     *         is stored
     */
    private <T> T saveWhileHoldingNoteLock(CasemgmtNoteLock chartLock, java.util.concurrent.Callable<T> save)
            throws Exception {
        Long lockedNote = chartLock.getNoteId();
        return caseManagementMgr.saveWithOwnedNoteLock(chartLock, save, saved -> lockedNote);
    }

    private void releaseNoteLock(String providerNo, Integer demographicNo, Long noteId) {
        HttpSession session = request.getSession(false);
        if (session != null) {
            logger.debug("REMOVING LOCK FOR PROVIDER " + providerNo + " DEMO " + demographicNo + " NOTE ID " + noteId);
            casemgmtNoteLockDao.removeForSession(providerNo, demographicNo, noteId, session.getId());
        }
    }

    /**
     * Idempotently releases only the requested provider/patient/note lock owned by this HTTP session.
     * The native force flag retains that same persisted ownership boundary. Another editor's
     * patient-level cached lock is preserved; a matching cache is cleared only after its row is deleted.
     * <p>The classic page's Cancel names its Edit attempt instead ({@link #releaseEditAttempt}).</p>
     *
     * @return {@code null} after a release by note, which writes no body (the chart editor and its beacons);
     *         {@link #NONE} after a method-not-allowed response, a malformed request, or the JSON answer to a
     *         release that names an Edit attempt
     */
    public String releaseNoteLock() {
        if (!requireNoteReleasePost()) return NONE;
        String attempt = request.getParameter(EDIT_ATTEMPT_PARAM);
        if (attempt != null) return releaseEditAttempt(attempt);
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        HttpSession session = request.getSession(false);
        if (loggedInInfo == null || session == null) return NONE;
        String providerNo = loggedInInfo.getLoggedInProviderNo();
        String demoNo = getDemographicNo(request);
        String noteId = request.getParameter("noteId");
        ChartProgramContext.formKey(request, demoNo);

        try {
            int selectedPatient = Integer.parseInt(demoNo);
            long selectedNote = Long.parseLong(noteId);
            // A different program window may own this patient's cached lock. The
            // persisted delete binds all four identities, including the actual
            // HTTP session, so releasing an older editor does not depend on that
            // cache or broaden the native force=true operation's ownership.
            int released = casemgmtNoteLockDao.removeForSession(providerNo, selectedPatient,
                    selectedNote, session.getId());
            if (released > 0) {
                refreshAfterRelease(session, demoNo, selectedPatient, selectedNote, providerNo);
            }
        } catch (NumberFormatException invalid) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        } catch (RuntimeException failure) {
            logger.warn("Note lock release or cache refresh failed ({})", failure.getClass().getSimpleName());
            response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
            return NONE;
        }

        return null;
    }

    // Serialize only post-delete refreshes for a chart. If another release deletes
    // the selected row during a query, its refresh runs next and repairs the cache.
    // Keep the servlet session mutex out of database calls.
    private static final com.google.common.util.concurrent.Striped<java.util.concurrent.locks.Lock>
            RELEASE_REFRESH = com.google.common.util.concurrent.Striped.lock(256);

    private void refreshAfterRelease(HttpSession session, String demo, int patient, long note, String provider) {
        String cacheKey = NOTE_LOCK_SESSION_PREFIX + demo;
        var refresh = RELEASE_REFRESH.get(session.getId() + ":" + patient);
        refresh.lock();
        try {
            CasemgmtNoteLock cached = (CasemgmtNoteLock) session.getAttribute(cacheKey);
            if (cached == null || !Objects.equals(cached.getDemographicNo(), patient)
                    || !Objects.equals(cached.getNoteId(), note)
                    || !Objects.equals(cached.getProviderNo(), provider)
                    || !Objects.equals(cached.getSessionId(), session.getId())) {
                return;
            }
            removeCachedNoteLockIfCurrent(session, cacheKey, cached);
            CasemgmtNoteLock remaining = newestHeldNoteLock(session.getId(), patient, provider);
            if (remaining != null) {
                replaceCachedNoteLockIfCurrent(session, cacheKey, null, remaining);
            }
        } finally {
            refresh.unlock();
        }
    }

    /**
     * Gives back the lock one classic Edit attempt created, for the page's Cancel (#6132). The lock the
     * session held before that attempt (the chart's own editor on the same note) is kept, and an attempt
     * whose answer was lost on the way to the page is still settled. Like any release, it needs no
     * clinical write right: the row must be this provider's, patient's and session's.
     *
     * <p>Answers JSON {@code releaseNoteLock}: {@code released} (deleted now), {@code notHeld} (this
     * attempt holds no lock: it created none, it was given back already, or another session took the row
     * over) or {@code cancelled} (the attempt was not answered here yet; when it arrives it is refused and
     * gives back what it took). The page closes only on one of these. A database failure answers
     * {@code failed} with HTTP 500 and the attempt keeps naming its row, so Cancel can be chosen again.</p>
     *
     * @param attempt the Edit attempt the page named
     * @return NONE: the answer is written here
     */
    private String releaseEditAttempt(String attempt) {
        String patient;
        try {
            patient = EncounterPatientContext.requireDemographicNo(request);
        } catch (IllegalArgumentException invalidPatient) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }
        if (!isEditAttemptId(attempt)) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }
        HttpSession session = request.getSession();
        String key = editAttemptKey(patient, attempt);
        String provider = LoggedInInfo.getLoggedInInfoFromSession(request).getLoggedInProviderNo();
        retryPendingGiveBacks(session, patient, provider, key);
        boolean unanswered;
        Long lockId;
        synchronized (org.springframework.web.util.WebUtils.getSessionMutex(session)) {
            LinkedHashMap<String, EditAttempt> attempts = editAttempts(session, true);
            EditAttempt known = attempts.get(key);
            unanswered = known == null;
            lockId = known == null ? null : known.lockId();
            if (known == null || !known.cancelled()) {
                rememberEditAttempt(attempts, key, new EditAttempt(lockId, true));
            }
        }
        if (unanswered) return writeReleaseAnswer("cancelled");
        if (lockId == null) return writeReleaseAnswer("notHeld");

        int released;
        try {
            // One conditional delete by the row this attempt created: a Save may have moved that row to
            // the note's next revision, and a row created since for the same note is another editor's.
            released = casemgmtNoteLockDao.removeByIdForSession(lockId, provider, Integer.valueOf(patient), session.getId());
        } catch (RuntimeException failedRelease) {
            // The lock may still stand: the attempt keeps naming it, and the page keeps its window open.
            logger.warn("Classic note editor lock release failed ({})", failedRelease.getClass().getSimpleName());
            response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
            return writeReleaseAnswer("failed");
        }
        settleEditAttempt(session, key, lockId);
        CasemgmtNoteLock cached = (CasemgmtNoteLock) session.getAttribute(NOTE_LOCK_SESSION_PREFIX + patient); // nosemgrep: tainted-session-from-http-request, tainted-session-from-http-request-deepsemgrep -- FP (CWE-501): read of own-session lock keyed by a validated patient number
        if (released > 0 && cached != null && lockId.equals(cached.getId())) {
            // As releaseNoteLock does: an editor of this session still open on another note of the
            // chart keeps the cache, which CPP saves and issue deletes read the chart's lock through.
            String cacheKey = NOTE_LOCK_SESSION_PREFIX + patient;
            CasemgmtNoteLock stillHeld = newestHeldNoteLock(session.getId(), Integer.parseInt(patient), provider);
            if (stillHeld == null) {
                removeCachedNoteLockIfCurrent(session, cacheKey, cached);
            } else {
                replaceCachedNoteLockIfCurrent(session, cacheKey, cached, stillHeld);
            }
        }
        return writeReleaseAnswer(released > 0 ? "released" : "notHeld");
    }

    /** Writes the JSON a classic page's release reads, {@code {"releaseNoteLock": state}}; state is a server literal. */
    // FindSecBugs XSS_SERVLET: response is JSON/encoded/static/binary/text content, not an HTML XSS sink.
    @SuppressFBWarnings(value = "XSS_SERVLET", justification = "response is JSON/encoded/static/binary/text content, not an HTML XSS sink")
    private String writeReleaseAnswer(String state) {
        ObjectNode json = objectMapper.createObjectNode();
        json.put("releaseNoteLock", state);
        response.setContentType("application/json");
        response.setCharacterEncoding("UTF-8");
        try {
            response.getWriter().write(json.toString());
        } catch (IOException unwritable) {
            logger.warn("Note lock release answer could not be written ({})", unwritable.getClass().getSimpleName());
        }
        return NONE;
    }

    /**
     * The newest lock this session still holds on the patient's notes for this provider, or null.
     * A release can remove the cached lock while an editor in this session is still open on
     * another of the patient's notes: an Edit that took another note's free lock while the open
     * note had unsaved text gives that lock back when the user keeps the open note
     * (newCaseManagementView.js.jsp, abandonSwitch), and another program window's editor shares
     * the patient's cache. CPP saves and issue deletes find the chart's lock only through that
     * cache ({@link #heldNoteLock(String)}), so the cache is pointed at the row that editor still holds
     * rather than left empty. Each open editor renews its row about once a minute, which keeps it
     * the newest. Under NoteLockLease, idleness permits another editor to take over.
     * An undisplaced holder can still save after an idle period.
     */
    private CasemgmtNoteLock newestHeldNoteLock(String sessionId, int patient, String provider) {
        return casemgmtNoteLockDao.findBySession(sessionId).stream()
                .filter(held -> Objects.equals(held.getDemographicNo(), patient)
                        && Objects.equals(provider, held.getProviderNo()))
                .max(Comparator.comparing(CasemgmtNoteLock::getLockAcquired,
                                Comparator.nullsFirst(Comparator.naturalOrder()))
                        .thenComparing(CasemgmtNoteLock::getId, Comparator.nullsFirst(Comparator.naturalOrder())))
                .orElse(null);
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    public String saveAndExit() throws Exception {
        if (!requireNoteWriteAccess()) return NONE;
        logger.debug("saveandexit");

        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        String providerNo = loggedInInfo.getLoggedInProviderNo();

        HttpSession session = request.getSession();

        String demoNo = getDemographicNo(request);

        if (session == null || session.getAttribute("userrole") == null) return "expired";

        request.setAttribute("change_flag", "false");

        addActionMessage(getText("note.saved"));

        String priorNote = this.getNoteId();
        // Full form posts replace the editor page; retain the raw draft before noteSave normalizes it.
        String unsavedNoteText = request.getParameter("caseNote_note");
        if (unsavedNoteText == null) unsavedNoteText = this.getCaseNote_note();
        Long noteId = noteSave();
        if (noteId < 0) {
            return rejectedFullFormSave(unsavedNoteText, "windowCloseError");
        }
        CasemgmtNoteLock cached = (CasemgmtNoteLock) session.getAttribute(NOTE_LOCK_SESSION_PREFIX + demoNo); // nosemgrep: tainted-session-from-http-request, tainted-session-from-http-request-deepsemgrep -- own-session patient lock cache
        if (cached != null && Objects.equals(cached.getNoteId(), noteId)) {
            removeCachedNoteLockIfCurrent(session, NOTE_LOCK_SESSION_PREFIX + demoNo, cached);
        }

        releaseNoteLock(providerNo, Integer.parseInt(demoNo), noteId);
        // The classic editor is finished: its Edit attempt no longer takes a place among the open ones (#6132).
        finishEditAttempt(session, demoNo);
        this.setMethod("view");
        String error = (String) request.getAttribute("DateError");
        if (error != null) {
            return "windowCloseError";
        }

        String toBill = request.getParameter("toBill");

        if (toBill != null && toBill.equalsIgnoreCase("true")) {
            String region = this.getBillRegion();
            // Try to get appointment number from the note first, before the action field
            Integer noteApptNo = this.getCaseNote() != null ? this.getCaseNote().getAppointmentNo() : null;
            String appointmentNo = (noteApptNo != null && noteApptNo > 0) ?
                String.valueOf(noteApptNo) : this.getAppointmentNo();
            String date = this.getAppointmentDate();
            String start_time = this.getStart_time();
            String apptProvider = this.getApptProvider();
            if (apptProvider == null || apptProvider.isEmpty() || "none".equals(apptProvider)) {
                apptProvider = providerNo;
            }
            String providerview = loggedInInfo.getLoggedInProviderNo();
            String defaultView = CarlosProperties.getInstance().getProperty("default_view", "");

            Set setIssues = this.getCaseNote().getIssues();
            Iterator iter = setIssues.iterator();
            StringBuilder dxCodes = new StringBuilder();
            String strDxCode;
            int dxNum = 0;
            while (iter.hasNext()) {
                CaseManagementIssue cIssue = (CaseManagementIssue) iter.next();
                dxCodes.append("&dxCode");
                strDxCode = String.valueOf(cIssue.getIssue().getCode());
                if (strDxCode.length() > 3) {
                    strDxCode = strDxCode.substring(0, 3);
                }

                if (dxNum > 0) {
                    dxCodes.append(String.valueOf(dxNum));
                }

                dxCodes.append("=" + strDxCode);
                ++dxNum;
            }

            String contextPath = request.getContextPath();
            String url = contextPath + "/billing?billRegion=" + region
                    + "&billForm=" + defaultView
                    + "&hotclick=&appointment_no="
                    + appointmentNo
                    + "&amp;status=t&demographic_no=" + demoNo
                    + "&providerview=" + providerview
                    + "&user_no=" + providerNo
                    + "&apptProvider_no=" + apptProvider
                    + "&appointment_date=" + date
                    + "&start_time=" + start_time
                    + "&bNewForm=1" + dxCodes.toString();
            logger.debug("Redirecting to billing form for appointment_no={}, demographic_no={}",
                    appointmentNo, demoNo);
            sendBillingRedirect(url);
            return NONE;
        }

        String chain = request.getParameter("chain");

        if (chain != null && !chain.equals("")) {
            if (isAllowedInternalRedirectChain(chain)) {
                sendCaseManagementListRedirect(response, request.getContextPath());
                return NONE;
            } else {
                logger.warn("Rejected invalid chain redirect target");
                // Fall through to return "windowClose" without redirect
            }
        }

        return "windowClose";
    }

    // FindSecBugs UNVALIDATED_REDIRECT: redirect target is a fixed same-origin billing path (contextPath + "/billing"); only query parameters (billing/appointment request and session values) vary and cannot alter the host or scheme.
    @SuppressFBWarnings(value = "UNVALIDATED_REDIRECT", justification = "redirect target is a fixed same-origin billing path (contextPath + \"/billing\"); only query parameters (billing/appointment request and session values) vary and cannot alter the host or scheme")
    private void sendBillingRedirect(String url) throws IOException {
        response.sendRedirect(url);
    }

    public String cancel() {
        LoggedInInfo loggedInInfo = LoggedInInfo.requireLoggedInInfoFromSession(request);
        String providerNo = loggedInInfo.getLoggedInProviderNo();

        HttpSession session = request.getSession();
        if (session == null || session.getAttribute("userrole") == null) return "expired";

        String programNo = ChartProgramContext.resolve(request);

        String demo = this.getDemographicNo();
        Integer selected = openedDraftId();
        String draftId = selected != null && selected > 0 ? selected.toString() : request.getParameter("encounterDraftId");

        try {
            logger.debug("CANCEL P:" + providerNo + " D:" + demo + " PROG:" + programNo);
            if (StringUtils.isNotBlank(draftId)) {
                if (!requireNoteWriteAccess()) return NONE;
                int requestedDraft = Integer.parseInt(draftId);
                if (requestedDraft <= 0) throw new NumberFormatException("Invalid draft identifier");
                String patient = (String) request.getAttribute("casemgmt_DemoNo");
                CaseManagementEntryFormBean editor = (CaseManagementEntryFormBean) session.getAttribute(
                        ChartProgramContext.formKey(request, patient));
                this.caseManagementMgr.discardTmpSave(providerNo, patient,
                        (String) request.getAttribute(AUTHORIZED_NOTE_PROGRAM), requestedDraft);
                if (editor != null) editor.forgetDraft(requestedDraft);
            } else if (selected == null) {
                this.caseManagementMgr.deleteTmpSave(providerNo, demo, programNo);
            }
        } catch (NumberFormatException invalidDraft) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        } catch (Exception e) {
            logger.warn("Warning ({})", e.getClass().getSimpleName());
        }

        return "windowClose";
    }

    public String exit() {
        request.setAttribute("change_flag", "false");
        return "list";
    }

    public String addNewIssue() {
        logger.debug("addNewIssue");

        HttpSession session = request.getSession();
        if (session == null || session.getAttribute("userrole") == null) return "expired";

        request.setAttribute("change_flag", "true");
        String demono = getDemographicNo(request);
        String sessionFrmName = ChartProgramContext.formKey(request, demono);
        CaseManagementEntryFormBean sessionFrm = (CaseManagementEntryFormBean) session.getAttribute(sessionFrmName); // nosemgrep: tainted-session-from-http-request, tainted-session-from-http-request-deepsemgrep -- FP (CWE-501): read of own-session form bean keyed by validated demographic scope
        CaseManagementNote note = sessionFrm.getCaseNote();
        String noteTxt = this.getCaseNote_note();
        noteTxt = StringUtils.trimToNull(noteTxt);
        note.setNote(noteTxt);

        request.setAttribute("demoName", getDemoName(demono));
        request.setAttribute("demoAge", getDemoAge(demono));
        request.setAttribute("demoDOB", getDemoDOB(demono));

        request.setAttribute("from", sanitizeFromParam(request.getParameter("from")));

        this.setShowList("false");
        this.setSearString("");
        return "IssueSearch";
    }

    public String issueList() throws Exception {
        HttpSession session = request.getSession();
        if (session == null || session.getAttribute("userrole") == null) {
            response.sendError(HttpServletResponse.SC_FORBIDDEN);
            return null;
        }

        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        String programId = ChartProgramContext.resolve(request);
        String providerNo = loggedInInfo.getLoggedInProviderNo();

        // get the issue list have search string
        String search = request.getParameter("issueSearch");
        if (search == null || search.isEmpty()) {
            search = request.getParameter("term");
        }

        List<Issue> searchResults = caseManagementMgr.searchIssues(providerNo, programId, search);

        JSONUtil.jsonResponse(response, JsonUtil.pojoCollectionToJson(searchResults));
        return null;
    }

    public String issueSearch() {
        logger.debug("issueSearch");

        LoggedInInfo loggedInInfo = LoggedInInfo.requireLoggedInInfoFromSession(request);
        String providerNo = loggedInInfo.getLoggedInProviderNo();

        HttpSession session = request.getSession();
        String programId = ChartProgramContext.resolve(request);

        request.setAttribute("change_flag", "true");

        request.setAttribute("from", sanitizeFromParam(request.getParameter("from")));
        this.setShowList("true");

        String demono = getDemographicNo(request);
        request.setAttribute("demoName", getDemoName(demono));
        request.setAttribute("demoAge", getDemoAge(demono));
        request.setAttribute("demoDOB", getDemoDOB(demono));

        // get the issue list have search string
        String search = this.getSearString();

        List<Issue> searchResults;
        searchResults = caseManagementMgr.searchIssues(providerNo, programId, search);

        List<Issue> filteredSearchResults = new ArrayList<Issue>();

        // remove issues which we already have - we don't want duplicates
        List existingIssues = caseManagementMgr.filterIssues(loggedInInfo, loggedInInfo.getLoggedInProviderNo(), caseManagementMgr.getIssues(Integer.parseInt(demono)), programId);
        Map existingIssuesMap = convertIssueListToMap(existingIssues);
        for (Iterator<Issue> iter = searchResults.iterator(); iter.hasNext(); ) {
            Issue issue = iter.next();
            if (existingIssuesMap.get(issue.getId()) == null) {
                filteredSearchResults.add(issue);
            }
        }

        CheckIssueBoxBean[] issueList = new CheckIssueBoxBean[filteredSearchResults.size()];
        for (int i = 0; i < filteredSearchResults.size(); i++) {
            Issue issue = filteredSearchResults.get(i);
            issueList[i] = new CheckIssueBoxBean();
            issueList[i].setIssue(issue);
        }
        logger.debug("Community issue reconciliation complete");
        String sessionFrmName = ChartProgramContext.formKey(request, demono);
        CaseManagementEntryFormBean sessionFrm = (CaseManagementEntryFormBean) session.getAttribute(sessionFrmName); // nosemgrep: tainted-session-from-http-request, tainted-session-from-http-request-deepsemgrep -- FP (CWE-501): read of own-session form bean keyed by validated demographic scope
        sessionFrm.setNewIssueCheckList(issueList);
        sessionFrm.setShowList("true");

        if (request.getParameter("change_diagnosis") != null)
            request.setAttribute("change_diagnosis", request.getParameter("change_diagnosis"));
        if (singleIssueParameter("changeDiagnosisIssueId") != null)
            request.setAttribute("changeDiagnosisIssueId", singleIssueParameter("changeDiagnosisIssueId"));

        return "IssueSearch";
    }

    // we need to convert single issue into checkbox array so we can play nicely with CaseManagementEntryFormBean
    public String makeIssue() throws Exception {
        if (!requireIssueWriteAccess()) return NONE;
        if (readNoteTimes() == null) return NONE;
        HttpSession session = request.getSession();
        // grab the issue we want to add
        String issueId = request.getParameter("newIssueId");

        String sessionFrmName = ChartProgramContext.formKey(request, this.getDemographicNo(request));
        CaseManagementEntryFormBean sessionFrm = (CaseManagementEntryFormBean) session.getAttribute(sessionFrmName); // nosemgrep: tainted-session-from-http-request, tainted-session-from-http-request-deepsemgrep -- FP (CWE-501): read of own-session form bean keyed by validated demographic scope

        // check to see if this issue has already been associated with this demographic
        long lIssueId = Long.parseLong(issueId);
        List<CheckBoxBean> existingCaseIssueList = sessionFrm.getIssueCheckList();
        if (existingCaseIssueList != null) {
            for (CheckBoxBean checkBoxBean : existingCaseIssueList) {
                if (checkBoxBean.getIssue().getIssue_id() == lIssueId) {
                    break;
                }
            }
        }

        // if issue hasn't been added, add it
        // if it has do nothing;-> change to if it's already added, still keep it but won't
        CheckIssueBoxBean[] caseIssueList = new CheckIssueBoxBean[1];

        caseIssueList[0] = new CheckIssueBoxBean();
        Issue issue = caseManagementMgr.getIssue(issueId);
        caseIssueList[0].setIssue(issue);
        caseIssueList[0].setChecked(true);
        sessionFrm.setNewIssueCheckList(caseIssueList);

        return issueAdd();
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    public String issueAdd() throws Exception {
        if (!requireIssueWriteAccess()) return NONE;
        NoteTimes times = readNoteTimes();
        if (times == null) return NONE;
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        String providerNo = loggedInInfo.getLoggedInProviderNo();

        HttpSession session = request.getSession();
        if (session == null || session.getAttribute("userrole") == null) return "expired";

        String changeDiagnosis = request.getParameter("change_diagnosis");
        if (changeDiagnosis != null && changeDiagnosis.equalsIgnoreCase("true")) {
            return submitChangeDiagnosis();
        }
        try {
            if (rejectFutureObservationDate(NoteObservationDate.parse(this.getObservation_date(),
                    LocaleUtils.resolveBundleLocale(request)))) {
                return rejectedFullFormSave(this.getCaseNote_note(), "view");
            }
        } catch (ParseException unreadable) {
            // IssueSearch sends no encounter date; keep the existing draft date in this path.
        }
        logger.debug("issueAdd");
        request.setAttribute("change_flag", "true");
        request.setAttribute("from", sanitizeFromParam(request.getParameter("from")));

        String demono = getDemographicNo(request);
        request.setAttribute("demoName", getDemoName(demono));
        request.setAttribute("demoAge", getDemoAge(demono));
        request.setAttribute("demoDOB", getDemoDOB(demono));

        String sessionFrmName = ChartProgramContext.formKey(request, demono);
        CaseManagementEntryFormBean sessionFrm = (CaseManagementEntryFormBean) session.getAttribute(sessionFrmName); // nosemgrep: tainted-session-from-http-request, tainted-session-from-http-request-deepsemgrep -- FP (CWE-501): read of own-session form bean keyed by validated demographic scope

        if (sessionFrm != null) {
            if (sessionFrm.getCaseNote() != null) {
                // IssueSearch.jsp, the page that posts here, sends no date at all. Only a readable one
                // replaces the note's: nulling it (as this used to) made the next save stamp "now".
                try {
                    Date posted = NoteObservationDate.parse(this.getObservation_date(), LocaleUtils.resolveBundleLocale(request));
                    if (posted != null) sessionFrm.getCaseNote().setObservation_date(posted);
                } catch (ParseException unreadable) {
                    logger.debug("issueAdd kept the note's encounter date: the posted one could not be read");
                }
            }
            if (this.getCaseNote() != null && this.getCaseNote().getEncounter_type() != null)
                sessionFrm.getCaseNote().setEncounter_type(this.getCaseNote().getEncounter_type());
            if (sessionFrm.getCaseNote() != null) times.applyTo(sessionFrm.getCaseNote());
        }

        // add checked new issues to client's issue list
        // client's old issues
                List<CheckBoxBean> oldList = sessionFrm.getIssueCheckList();
        // client's new issues
        CheckIssueBoxBean[] issueList = sessionFrm.getNewIssueCheckList();
        int k = 0;
        if (issueList != null) {
            for (int i = 0; i < issueList.length; i++) {

                // duplicated issues should be discarded.
                if (caseManagementIssueDao.getIssuebyId(demono, String.valueOf(issueList[i].getIssue().getId())) != null) {
                    continue;
                }

                if (issueList[i].isChecked()) k++;
            }
        }

        List<CheckBoxBean> caseIssueList = new ArrayList<CheckBoxBean>();
        for (CheckBoxBean bean : oldList) {
            caseIssueList.add(bean);
        }
        k = 0;

        String programIdStr = ChartProgramContext.resolve(request);
        Integer programId = null;
        if (programIdStr != null) programId = Integer.valueOf(programIdStr);

        Properties dxProps = new Properties();
        try {
            InputStream is = getClass().getResourceAsStream("/caisi_issues_dx.properties");
            dxProps.load(is);
        } catch (IOException e) {
            logger.warn("Unable to load Dx properties file");
        }

        if (issueList != null) {
            CaseManagementView2Action caseManagementViewAction = new CaseManagementView2Action();

            for (int i = 0; i < issueList.length; i++) {
                if (issueList[i].isChecked()) {
                    if (caseManagementIssueDao.getIssuebyId(demono, String.valueOf(issueList[i].getIssue().getId())) != null) {
                        //issue already added
                        for (int j = 0; j < oldList.size(); j++) {
                            if (oldList.get(j).getIssue().getIssue_id() == issueList[i].getIssue().getId().longValue()) { //find old issue and check it
                                caseIssueList.get(j).setChecked("on");
                                caseIssueList.get(j).getIssue().setAcute(false);
                                caseIssueList.get(j).getIssue().setCertain(false);
                                caseIssueList.get(j).getIssue().setMajor(false);
                                caseIssueList.get(j).getIssue().setResolved(false);

                                caseIssueList.get(j).getIssueDisplay().setAcute("chronic");
                                caseIssueList.get(j).getIssueDisplay().setCertain("uncertain");
                                caseIssueList.get(j).getIssueDisplay().setMajor("not major");
                                caseIssueList.get(j).getIssueDisplay().setResolved("unresolved");
                            }
                        }
                    } else {
                        CheckBoxBean newBean = new CheckBoxBean();
                        CaseManagementIssue cmi = newIssueToCIssue(sessionFrm, issueList[i].getIssue(), programId);
                        newBean.setIssue(cmi);
                        newBean.setChecked("on");
                        IssueDisplay issueDisplay = caseManagementViewAction.getIssueDisplay(providerNo, programId, cmi);
                        newBean.setIssueDisplay(issueDisplay);

                        // should issue be automagically added to Dx? check config file
                        if (dxProps != null && dxProps.get(issueList[i].getIssue().getCode()) != null) {
                            String codingSystem = dxProps.getProperty("coding_system");
                            if (newBean.getIssue().isCertain()) {
                                logger.debug("adding to Dx");
                                this.caseManagementMgr.saveToDx(loggedInInfo, getDemographicNo(request), issueList[i].getIssue().getCode(), codingSystem, false);
                                newBean.getIssue().setMajor(true);
                            }
                        }
                        caseIssueList.add(newBean);

                        k++;
                    }
                }
            }
        }
        this.setIssueCheckList(caseIssueList);
        sessionFrm.setIssueCheckList(caseIssueList);

        String ajax = request.getParameter("ajax");
        if (ajax != null && ajax.equalsIgnoreCase("true")) {
            request.setAttribute("caseManagementEntryForm", sessionFrm);
            return ISSUE_LIST_AJAX_RESULT;
        } else return "view";
    }

    public String changeDiagnosis() {
        logger.debug("changeDiagnosis");
        if (isChartSessionExpired()) return "expired";

        // Carry the patient issue's identity, not its list position, to the IssueSearch page (#6090).
        Long caseIssueId = parsePositiveIssueId(singleIssueParameter(CASE_ISSUE_ID_PARAM));
        if (caseIssueId == null) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }
        String inds = String.valueOf(caseIssueId);
        String demono = getDemographicNo(request);
        request.setAttribute("demoName", getDemoName(demono));
        request.setAttribute("demoAge", getDemoAge(demono));
        request.setAttribute("demoDOB", getDemoDOB(demono));
        request.setAttribute("from", sanitizeFromParam(request.getParameter("from")));
        request.setAttribute("change_diagnosis", Boolean.valueOf(true));
        request.setAttribute("changeDiagnosisIssueId", inds);
        this.setShowList("false");
        this.setSearString("");
        return "IssueSearch";
    }

    public String submitChangeDiagnosis() {
        if (!requireIssueWriteAccess()) return NONE;
        logger.debug("submitChangeDiagnosis");
        if (isChartSessionExpired()) return "expired";

        request.setAttribute("change_flag", "true");
        request.setAttribute("from", sanitizeFromParam(request.getParameter("from")));

        String demono = getDemographicNo(request);
        request.setAttribute("demoName", getDemoName(demono));
        request.setAttribute("demoAge", getDemoAge(demono));
        request.setAttribute("demoDOB", getDemoDOB(demono));

        // changeDiagnosisIssueId names the patient issue chosen on the editor page; resolve it by
        // identity in this editor's list rather than by a position the list may no longer hold.
        List<CheckBoxBean> oldList = this.getIssueCheckList();
        if (oldList == null) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }
        CheckBoxBean target = resolveTargetIssue(oldList, demono, singleIssueParameter("changeDiagnosisIssueId"));
        if (target == null) return NONE;

        CheckIssueBoxBean substitution = firstCheckedIssue(this.getNewIssueCheckList());
        String origIssueDesc = null;
        String newIssueDesc = null;
        if (substitution != null) {
            // An unknown replacement is refused before anything changes, as ajaxChangeDiagnosis does.
            Long substitutionId = substitution.getIssue() == null ? null : substitution.getIssue().getId();
            Issue newIssue = substitutionId == null ? null : caseManagementMgr.getIssue(String.valueOf(substitutionId));
            if (newIssue == null) {
                response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
                return NONE;
            }
            newIssueDesc = newIssue.getDescription();
            origIssueDesc = recodeIssue(target, demono, newIssue);
        } else {
            requireCurrentIssueWriteAccess(caseManagementIssueDao.findById(target.getIssue().getId()), demono);
        }

        this.setIssueCheckList(oldList);
        if (origIssueDesc != null)
            this.caseManagementMgr.changeIssueInCPP(demono, origIssueDesc, newIssueDesc);

        return "view";
    }

    /**
     * Returns the first replacement issue the IssueSearch page marked as chosen.
     *
     * @param issueList the posted replacement candidates, possibly {@code null}
     * @return the chosen candidate, or {@code null} when none was chosen
     */
    private static CheckIssueBoxBean firstCheckedIssue(CheckIssueBoxBean[] issueList) {
        if (issueList == null) return null;
        for (CheckIssueBoxBean curr : issueList) {
            if (curr != null && curr.isChecked() && curr.getIssue() != null) return curr;
        }
        return null;
    }

    /**
     * Points a patient issue at a different coded issue, keeping the row's display in step so the
     * editor shows the new code and description without a reload.
     */
    private String recodeIssue(CheckBoxBean target, String patient, Issue newIssue) {
        record Recode(CaseManagementIssue issue, String previousDescription) {}
        Recode saved = caseManagementMgr.updateExistingIssue(target.getIssue().getId(), current -> {
            requireCurrentIssueWriteAccess(current, patient);
            requireReplacementIssueWriteAccess(current, newIssue);
            Issue previous = current.getIssue();
            String description = previous == null ? null : previous.getDescription();
            current.setIssue(newIssue);
            current.setIssue_id(newIssue.getId());
            current.setType(newIssue.getType());
            return new Recode(current, description);
        });
        target.setIssue(copyIssueForRevision(saved.issue()));
        IssueDisplay display = target.getIssueDisplay();
        if (display != null) {
            display.setCode(newIssue.getCode());
            display.setCodeType(newIssue.getType());
            display.setDescription(newIssue.getDescription());
            showIssueFlags(display, saved.issue());
        }
        return saved.previousDescription();
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    public String ajaxChangeDiagnosis() {
        if (!requireIssueWriteAccess()) return NONE;
        logger.debug("ajaxChangeDiagnosis");

        HttpSession session = request.getSession();
        if (session == null || session.getAttribute("userrole") == null) return "expired";

        String demono = getDemographicNo(request);
        String sessionFrmName = ChartProgramContext.formKey(request, demono);
        CaseManagementEntryFormBean sessionFrm = (CaseManagementEntryFormBean) session.getAttribute(sessionFrmName); // nosemgrep: tainted-session-from-http-request, tainted-session-from-http-request-deepsemgrep -- FP (CWE-501): read of own-session form bean keyed by validated demographic scope
        List<CheckBoxBean> curIssues = sessionFrm == null ? null : sessionFrm.getIssueCheckList();
        if (curIssues == null || sessionFrm.getCaseNote() == null) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }

        // changeDiagnosisIssueId holds the patient issue chosen by its Change link, captured at that
        // click; resolve it by identity so a rebuilt list cannot re-code a different issue (#6090).
        CheckBoxBean target = resolveTargetIssue(curIssues, demono, singleIssueParameter("changeDiagnosisIssueId"));
        if (target == null) return NONE;
        Long substitutionId = parsePositiveIssueId(request.getParameter("newIssueId"));
        Issue iss = substitutionId == null ? null : caseManagementMgr.getIssue(String.valueOf(substitutionId));
        if (iss == null) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }

        recodeIssue(target, demono, iss);

        // update form with new issue list
        Set<CaseManagementIssue> issueset = new HashSet<CaseManagementIssue>();
        for (CheckBoxBean checkBoxBean : curIssues) {
            if ("on".equalsIgnoreCase(checkBoxBean.getChecked())) issueset.add(checkBoxBean.getIssue());
        }
        sessionFrm.getCaseNote().setIssues(issueset);
        request.setAttribute("caseManagementEntryForm", sessionFrm);

        return ISSUE_LIST_AJAX_RESULT;
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    public String issueDelete() throws Exception {
        if (!requireIssueWriteAccess()) return NONE;
        // Validate the submitted editor before staging either an issue-only deletion
        // or the transaction that also saves its required note revision.
        try {
            if (rejectFutureObservationDate(NoteObservationDate.parse(this.getObservation_date(),
                    LocaleUtils.resolveBundleLocale(request)))) {
                return rejectedFullFormSave(this.getCaseNote_note(), "view");
            }
        } catch (ParseException unreadable) {
            rejectObservationDate();
            return rejectedFullFormSave(this.getCaseNote_note(), "view");
        }
        NoteTimes times = readNoteTimes();
        if (times == null) return rejectedFullFormSave(this.getCaseNote_note(), "view");
        logger.debug("issueDelete");

        HttpSession session = request.getSession();
        if (session == null || session.getAttribute("userrole") == null) {
            response.sendError(HttpServletResponse.SC_FORBIDDEN);
            return null;
        }

        String demono = getDemographicNo(request);
        String sessionFrmName = ChartProgramContext.formKey(request, demono);
        CaseManagementEntryFormBean sessionFrm = (CaseManagementEntryFormBean) session.getAttribute(sessionFrmName); // nosemgrep: tainted-session-from-http-request, tainted-session-from-http-request-deepsemgrep -- FP (CWE-501): read of own-session form bean keyed by validated demographic scope
        if (sessionFrm == null || sessionFrm.getCaseNote() == null || sessionFrm.getIssueCheckList() == null) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }
        // Existing-note deletion also saves the editor. Refuse known failures before
        // staging a new form; all database writes then share the manager transaction.
        boolean savesNote = sessionFrm.getCaseNote().getId() != null;
        if (savesNote) {
            if (!requireNoteWriteAccess()) return NONE;
            if (!hasNoteLock(demono)) {
                response.setStatus(HttpServletResponse.SC_CONFLICT);
                return Boolean.parseBoolean(request.getParameter("ajax")) ? NONE
                        : rejectedFullFormSave(request.getParameter("caseNote_note"), "view");
            }
            if (!demono.equals(sessionFrm.getCaseNote().getDemographic_no())) {
                response.setStatus(HttpServletResponse.SC_FORBIDDEN);
                return NONE;
            }
            if (StringUtils.isBlank(this.getCaseNote_note())) {
                response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
                return NONE;
            }
        }
        List<CheckBoxBean> oldList = sessionFrm.getIssueCheckList();
        // The page names the issue it rendered; a list position could point at another issue
        // once an editor refresh has rebuilt or reordered the session list (#6090).
        CheckBoxBean target = resolveTargetIssue(oldList, demono);
        if (target == null) return NONE;
        int index = oldList.indexOf(target);
        CaseManagementIssue removedIssue = caseManagementIssueDao.findById(target.getIssue().getId());
        requireCurrentIssueWriteAccess(removedIssue, demono);
        if (savesNote) {
            CaseManagementEntryFormBean staged = new CaseManagementEntryFormBean();
            org.springframework.beans.BeanUtils.copyProperties(sessionFrm, staged);
            CaseManagementNote stagedNote = sessionFrm.getCaseNote().copyForRevision();
            stagedNote.setId(sessionFrm.getCaseNote().getId());
            staged.setCaseNote(stagedNote);
            List<CheckBoxBean> stagedIssues = new ArrayList<>();
            for (CheckBoxBean original : oldList) {
                CheckBoxBean checkbox = new CheckBoxBean();
                checkbox.setIssue(copyIssueForRevision(original.getIssue()));
                checkbox.setIssueDisplay(original.getIssueDisplay());
                checkbox.setChecked(original.getChecked());
                checkbox.setUsed(original.isUsed());
                stagedIssues.add(checkbox);
            }
            staged.setIssueCheckList(stagedIssues);
            // noteSave excludes the deleted issue and publishes only committed identities.
            if (noteSave(staged, removedIssue) < 0) {
                return Boolean.parseBoolean(request.getParameter("ajax")) ? NONE
                        : rejectedFullFormSave(request.getParameter("caseNote_note"), "view");
            }
            publishCommittedEditor(session, sessionFrmName, sessionFrm, staged);
            sessionFrm = staged;
        } else {
            // An issue-only editor has no note revision to save and retains its own grants.
            caseManagementMgr.deleteIssueById(removedIssue);
            List<CheckBoxBean> remaining = new ArrayList<>(oldList);
            remaining.remove(index);
            sessionFrm.setIssueCheckList(remaining);
            times.applyTo(sessionFrm.getCaseNote());
        }
        this.setIssueCheckList(sessionFrm.getIssueCheckList());
        request.setAttribute("change_flag", "true");
        request.setAttribute("from", sanitizeFromParam(request.getParameter("from")));
        request.setAttribute("demoName", getDemoName(demono));
        request.setAttribute("demoAge", getDemoAge(demono));
        request.setAttribute("demoDOB", getDemoDOB(demono));

        String ajax = request.getParameter("ajax");
        if (ajax != null && ajax.equalsIgnoreCase("true")) {
            request.setAttribute("caseManagementEntryForm", sessionFrm);
            return ISSUE_LIST_AJAX_RESULT;
        } else return "view";
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    public String issueChange() throws Exception {
        if (!requireIssueWriteAccess()) return NONE;
        NoteTimes times = readNoteTimes();
        if (times == null) return NONE;
        logger.debug("issueChange");

        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        String providerNo = loggedInInfo.getLoggedInProviderNo();

        HttpSession session = request.getSession();
        if (session == null || session.getAttribute("userrole") == null) {
            response.sendError(HttpServletResponse.SC_FORBIDDEN);
            return NONE;
        }
        String field = request.getParameter(ISSUE_FIELD_PARAM);
        Optional<Boolean> value = parseIssueFlag(request.getParameter(ISSUE_VALUE_PARAM));
        String demono = getDemographicNo(request);
        String sessionFrmName = ChartProgramContext.formKey(request, demono);
        CaseManagementEntryFormBean sessionFrm = (CaseManagementEntryFormBean) session.getAttribute(sessionFrmName); // nosemgrep: tainted-session-from-http-request, tainted-session-from-http-request-deepsemgrep -- FP (CWE-501): read of own-session form bean keyed by validated demographic scope
        // Resolve the clicked issue by identity before touching the session editor, so a
        // refused or stale request leaves the note times and every issue unchanged.
        CheckBoxBean target = issueChangeTarget(sessionFrm, demono, field, value.isPresent());
        if (target == null) return NONE;

        request.setAttribute("from", sanitizeFromParam(request.getParameter("from")));
        request.setAttribute("change_flag", "true");
        request.setAttribute("issueStatusChanged", "true"); // nosemgrep: tainted-session-from-http-request, tainted-session-from-http-request-deepsemgrep

        request.setAttribute("demoName", getDemoName(demono));
        request.setAttribute("demoAge", getDemoAge(demono));
        request.setAttribute("demoDOB", getDemoDOB(demono));

        CaseManagementIssue changed = caseManagementMgr.updateExistingIssue(target.getIssue().getId(), current -> {
            requireCurrentIssueWriteAccess(current, demono);
            applyIssueFlag(current, field, value.orElseThrow());
            return current;
        });
        target.setIssue(copyIssueForRevision(changed));
        showIssueFlags(target.getIssueDisplay(), changed);
        if (sessionFrm.getCaseNote() != null) times.applyTo(sessionFrm.getCaseNote());

        String ajax = request.getParameter("ajax");
        if (ajax != null && ajax.equalsIgnoreCase("true")) {
            request.setAttribute("caseManagementEntryForm", sessionFrm);
            return ISSUE_LIST_AJAX_RESULT;
        } else return "view";
    }

    /**
     * Sets exactly the attribute the user clicked; the other attributes keep their stored values
     * rather than whatever the serialized form happened to hold for that row.
     */
    private static void applyIssueFlag(CaseManagementIssue issue, String field, boolean value) {
        switch (field) {
            case ISSUE_ACUTE -> issue.setAcute(value);
            case ISSUE_CERTAIN -> issue.setCertain(value);
            case ISSUE_MAJOR -> issue.setMajor(value);
            default -> issue.setResolved(value);
        }
    }

    private static void showIssueFlags(IssueDisplay display, CaseManagementIssue issue) {
        if (display == null) return;
        display.setAcute(issue.isAcute() ? ISSUE_ACUTE : "chronic");
        display.setCertain(issue.isCertain() ? ISSUE_CERTAIN : "uncertain");
        display.setMajor(issue.isMajor() ? ISSUE_MAJOR : "not major");
        display.setResolved(issue.isResolved() ? ISSUE_RESOLVED : "unresolved");
    }

    /**
     * Validates an issue-change request and resolves its target, or sets the refusal status:
     * 400 for an unknown attribute, a value other than true/false or no editor, the statuses of
     * {@link #resolveTargetIssue(List, String)} for the id.
     *
     * @return the clicked issue's entry, or {@code null} after the response status has been set
     */
    private CheckBoxBean issueChangeTarget(CaseManagementEntryFormBean sessionFrm, String demographicNo,
                                           String field, boolean valueIsFlag) {
        if (field == null || !ISSUE_CHANGE_FIELDS.contains(field) || !valueIsFlag
                || sessionFrm == null || sessionFrm.getIssueCheckList() == null) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return null;
        }
        return resolveTargetIssue(sessionFrm.getIssueCheckList(), demographicNo);
    }

    /** Parses an issue attribute value strictly; anything but {@code true}/{@code false} is empty. */
    static Optional<Boolean> parseIssueFlag(String raw) {
        if ("true".equals(raw)) return Optional.of(Boolean.TRUE);
        if ("false".equals(raw)) return Optional.of(Boolean.FALSE);
        return Optional.empty();
    }

    /**
     * Finds the patient issue named by {@link #CASE_ISSUE_ID_PARAM} in this editor's session list.
     *
     * <p>The id is the persistent {@code casemgmt_issue} key the page rendered with the control the
     * user clicked. The session list identifies what the editor rendered, and mutation paths
     * independently authorize the current database row. A malformed id answers 400; an id that is not
     * (or no longer) in the editor answers 409, so a stale page never mutates a different issue.</p>
     *
     * @return the matching entry, or {@code null} after the response status has been set
     */
    private CheckBoxBean resolveTargetIssue(List<CheckBoxBean> issues, String demographicNo) {
        return resolveTargetIssue(issues, demographicNo, singleIssueParameter(CASE_ISSUE_ID_PARAM));
    }

    private CheckBoxBean resolveTargetIssue(List<CheckBoxBean> issues, String demographicNo, String rawId) {
        Long id = parsePositiveIssueId(rawId);
        if (id == null) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return null;
        }
        CheckBoxBean match = null;
        for (CheckBoxBean entry : issues) {
            if (entry == null || entry.getIssue() == null || !id.equals(entry.getIssue().getId())) continue;
            if (match != null) {
                // Two rows with one identity cannot be told apart; refuse rather than guess.
                response.setStatus(HttpServletResponse.SC_CONFLICT);
                return null;
            }
            match = entry;
        }
        if (match == null) {
            response.setStatus(HttpServletResponse.SC_CONFLICT);
            return null;
        }
        Integer owner = match.getIssue().getDemographic_no();
        if (owner == null || !demographicNo.equals(String.valueOf(owner))) {
            throw new SecurityException("missing required patient scope for clinical issue");
        }
        return match;
    }

    private String singleIssueParameter(String name) {
        String[] values = request.getParameterValues(name);
        return values != null && values.length == 1 ? values[0] : null;
    }

    private static Long parsePositiveIssueId(String raw) {
        if (raw == null || !raw.matches("[1-9]\\d{0,18}")) return null;
        try {
            return Long.valueOf(raw);
        } catch (NumberFormatException _) {
            // Nineteen digits can still exceed Long.MAX_VALUE.
            return null;
        }
    }

    public String notehistory() {
        if (isChartSessionExpired()) return "expired";
        AuthorizedNoteHistory access = authorizedNoteHistory();
        return access == null ? refuseNoteHistory() : prepareNoteHistoryView(access);
    }

    /** Both revision-history entry points enforce the chart's patient, domain and program boundary. */
    private AuthorizedNoteHistory authorizedNoteHistory() {
        Long noteId = parseExistingNoteId(request.getParameter("noteId"));
        if (noteId == null || noteId <= 0) return null;
        String demono = authorizedHistoryPatient();
        if (demono == null) return null;
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        CaseManagementNote selectedNote = caseManagementMgr.getNote(noteId.toString());
        if (selectedNote == null || parseExistingNoteId(selectedNote.getDemographic_no()) == null) {
            return null;
        }
        boolean linkedGroupNote = !demono.equals(selectedNote.getDemographic_no());

        // The note text is rendered by showHistory.jsp through the null-safe encoder with
        // line breaks preserved (carlos:forHtmlContentWithBreaks). Splicing "<br/>" into
        // the stored text here forced the view to emit it raw, which made a stored
        // "</p><script>" in a note execute in the history popup.
        List<CaseManagementNote> history;
        if (linkedGroupNote) {
            history = linkedGroupNoteHistory(loggedInInfo, Integer.parseInt(demono), noteId, selectedNote);
        } else {
            history = caseManagementMgr.getHistory(noteId.toString());
        }
        if (history == null || history.isEmpty() || history.stream().anyMatch(note -> note == null
                || !selectedNote.getDemographic_no().equals(note.getDemographic_no()))) {
            return null;
        }
        String programId = ChartProgramContext.resolve(request);
        if (!linkedGroupNote && programId != null && !programId.isEmpty() && !"0".equals(programId)) {
            // Match the chart's role/program/facility filter. Reject the whole expansion if any
            // row is hidden: a visible row's cumulative text may contain that earlier revision.
            List<CaseManagementNote> visible = caseManagementMgr.filterNotes(loggedInInfo,
                    loggedInInfo.getLoggedInProviderNo(), history, programId);
            if (visible.size() != history.size()) {
                return null;
            }
        }
        return new AuthorizedNoteHistory(demono, noteId, selectedNote, history, linkedGroupNote);
    }

    /** Shared patient, record and domain boundary for individual-note and issue histories. */
    private String authorizedHistoryPatient() {
        Long demographicId = parseExistingNoteId(getDemographicNo(request));
        LoggedInInfo login = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (login == null || demographicId == null || demographicId <= 0 || demographicId > Integer.MAX_VALUE) {
            return null;
        }
        // Scoped grants and locks use the same canonical patient key as the database.
        String patient = demographicId.toString();
        if (!securityInfoManager.hasPrivilege(login, "_demographic", "r", patient)
                || !securityInfoManager.hasPrivilege(login, "_casemgmt.notes", "r", patient)
                || !securityInfoManager.isAllowedAccessToPatientRecord(login, demographicId.intValue())) {
            return null;
        }
        String provider = login.getLoggedInProviderNo();
        return caseManagementMgr.isClientInProgramDomain(provider, patient) ? patient : null;
    }

    private record AuthorizedNoteHistory(String patient, long noteId, CaseManagementNote selectedNote,
                                         List<CaseManagementNote> history, boolean linkedGroupNote) { }

    private String prepareNoteHistoryView(AuthorizedNoteHistory access) {
        try {
            LogAction.addLogStrict(LoggedInInfo.getLoggedInInfoFromSession(request),
                    LogConst.READ, LogConst.CON_CME_NOTE,
                    Long.toString(access.noteId()), access.patient(), null);
        } catch (RuntimeException auditFailure) {
            logger.error("Note history withheld because its read audit could not be persisted");
            response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
            return NONE;
        }
        request.setAttribute("demoName", getDemoName(access.patient()));
        request.setAttribute("history", access.history());
        request.setAttribute("showStoredNoteHistory", !access.linkedGroupNote());
        ResourceBundle props = ResourceBundle.getBundle("oscarResources");
        request.setAttribute("title", props.getString("encounter.noteHistory.title"));
        return "showHistory";
    }

    /**
     * GroupNoteLink grants access to one saved revision, not its entire UUID chain.
     * Match the modern chart's facility and active-link contract after authorizing
     * clinical read on the recipient. Access to the owner's full chart is not required.
     */
    private List<CaseManagementNote> linkedGroupNoteHistory(LoggedInInfo loggedInInfo, int demographicNo,
                                                           long selectedId, CaseManagementNote selected) {
        if (!Objects.equals(selectedId, selected.getId()) || selectedId > Integer.MAX_VALUE) return null;
        io.github.carlos_emr.carlos.commn.dao.SystemPreferencesDao prefs = null;
        try {
            prefs = SpringUtils.getBean(io.github.carlos_emr.carlos.commn.dao.SystemPreferencesDao.class);
        } catch (RuntimeException ignored) {
            return null;
        }
        if (prefs == null
                || !prefs.isReadBooleanPreference(
                        io.github.carlos_emr.carlos.commn.model.SystemPreferences.CLINIC_SETTINGS_KEYS.enable_group_notes)) return null;
        Set<Long> linkedIds = new HashSet<>();
        for (GroupNoteLink link : SpringUtils.getBean(GroupNoteDao.class).findLinksByDemographic(demographicNo)) {
            if (link.isActive() && Objects.equals(link.getDemographicNo(), demographicNo)
                    && link.getNoteId() != null && link.getNoteId() > 0) linkedIds.add(link.getNoteId().longValue());
        }
        if (!linkedIds.contains(selectedId)) return null;
        List<CaseManagementNote> history = StringUtils.isBlank(selected.getUuid())
                ? List.of(selected) : caseManagementMgr.getHistory(Long.toString(selectedId));
        List<CaseManagementNote> visible = new ArrayList<>();
        for (CaseManagementNote note : history) {
            if (note == null || !Objects.equals(selected.getDemographic_no(), note.getDemographic_no())
                    || !Objects.equals(selected.getUuid(), note.getUuid())) return null;
            if (note.getId() == null || note.getId() > selectedId || !linkedIds.contains(note.getId())) continue;
            // Stored cumulative prose may contain unshared revisions. Keep it off the
            // request-owned view model as well as disabling the JSP's legacy expansion.
            CaseManagementNote shared = note.copyForRevision();
            shared.setId(note.getId());
            shared.setHistory(null);
            visible.add(shared);
        }
        return visible.stream().anyMatch(note -> Objects.equals(selectedId, note.getId())) ? visible : null;
    }

    /**
     * Refuses note, issue or revision history before any clinical text or demographic name is
     * exposed to the view. The bare 403 carries no patient identifier or reason.
     */
    private String refuseNoteHistory() {
        response.setStatus(HttpServletResponse.SC_FORBIDDEN);
        return NONE;
    }

    public String issuehistory() {
        if (isChartSessionExpired()) return "expired";

        String demono = authorizedHistoryPatient();
        if (demono == null) return refuseNoteHistory();
        LoggedInInfo login = LoggedInInfo.getLoggedInInfoFromSession(request);
        String program = ChartProgramContext.resolve(request);
        String issueIds = request.getParameter("issueIds");

        List<CaseManagementNote> history = new ArrayList<CaseManagementNote>();
        List<CaseManagementNote> temp = caseManagementMgr.getIssueHistory(issueIds, demono);
        if (temp == null || temp.stream().anyMatch(note -> note == null
                || !demono.equals(note.getDemographic_no()))) return refuseNoteHistory();
        if (program != null && !"0".equals(program)
                && caseManagementMgr.filterNotes(login, login.getLoggedInProviderNo(), temp, program).size() != temp.size()) {
            return refuseNoteHistory();
        }

        ArrayList<Boolean> current = new ArrayList<Boolean>(history.size());
        for (Iterator<CaseManagementNote> iter = temp.listIterator(); iter.hasNext(); ) {
            CaseManagementNote historyNote = iter.next();
            CaseManagementNote recentNote = caseManagementMgr.getMostRecentNote(historyNote.getUuid());

            if (!recentNote.isLocked()) {
                history.add(historyNote);
                if (recentNote.getUpdate_date().compareTo(historyNote.getUpdate_date()) > 0) {
                    current.add(Boolean.valueOf(false));
                } else current.add(Boolean.valueOf(true));
            }
        }

        request.setAttribute("demoName", getDemoName(demono));
        request.setAttribute("history", history);
        request.setAttribute("current", current);

        StringBuilder title = new StringBuilder();
        String arrIssues[] = issueIds.split(",");
        ResourceBundle props = ResourceBundle.getBundle("oscarResources");
        if (arrIssues != null) {
            for (int idx = 0; idx < arrIssues.length; ++idx) {
                String tempArrIssue = StringUtils.trimToNull(arrIssues[idx]);
                if (tempArrIssue == null) continue;
                Issue i = this.caseManagementMgr.getIssue(tempArrIssue);
                title.append(i.getDescription());
                if (idx < arrIssues.length - 1) title.append(", ");
            }
        }
        title.append(" " + props.getString("encounter.history.title"));
        request.setAttribute("title", title.toString());

        return "showHistory";
    }

    public String history() {
        HttpSession session = request.getSession(false);
        if (session == null || session.getAttribute("userrole") == null) return "expired";

        AuthorizedNoteHistory access = authorizedNoteHistory();
        if (access == null) return refuseNoteHistory();
        // A shared group-note link grants only its explicitly shared revisions. Its stored
        // cumulative history can include private owner revisions, so use the bounded view.
        if (access.linkedGroupNote()) return prepareNoteHistoryView(access);
        String demono = access.patient();
        request.setAttribute("demoName", getDemoName(demono));
        request.setAttribute("demoAge", getDemoAge(demono));
        request.setAttribute("demoDOB", getDemoDOB(demono));

        String noteid = request.getParameter("noteId");
        CaseManagementNote note = access.selectedNote();

        request.setAttribute("history", note.getHistory());
        setCaseNote_history(note.getHistory());
        LogAction.addLog(LoggedInInfo.getLoggedInInfoFromSession(request).getLoggedInProviderNo(),
                LogConst.READ, LogConst.CON_CME_NOTE, noteid, request.getRemoteAddr(), demono, NoteAuditData.describe(note));
        return "historyview";
    }

    /**
     * Saves the selected chart draft while its note lease is still owned. A 409 carries
     * {@code X-Carlos-Note-Lock-Lost: true} only when the current editor's lease is confirmed
     * absent. A lookup failure or superseded selection returns an unmarked 409.
     *
     * @return null after setting the HTTP status
     */
    public String autosave() {
        logger.debug("autosave");

        var writer = authorizedDraftWriter();
        if (writer == null) return null;
        String note = request.getParameter("note");
        try {
            if (!writer.test(note)) return null;
        } catch (RuntimeException failure) {
            logger.warn("Encounter autosave failed ({})", failure.getClass().getSimpleName());
            response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
            return null;
        }
        getCaseNote().setNote(note);
        response.setStatus(HttpServletResponse.SC_OK);
        return null;
    }

    /**
     * Uses the chart editor's autosave authorization and lease for an encounter measurement group.
     * The caller invokes the writer inside the same transaction as the readings.
     * A refusal sets the response status and must abort that transaction.
     */
    public static java.util.function.Predicate<String> measurementDraftWriter() {
        return new CaseManagementEntry2Action().authorizedDraftWriter();
    }

    // A draft replacement commits before its response reaches the editor. Remember the last
    // committed ID per editor, so a lost response does not strand that revision on retry or sign.
    // The manager still checks the provider, patient and selected note before removing any draft.
    private static final String EDITOR_DRAFTS = CaseManagementEntry2Action.class.getName() + ".editorDrafts";

    /** One editor serializes its saves and publishes only committed draft ids. */
    private static final class EditorDraft implements java.io.Serializable {
        private static final long serialVersionUID = 1L;
        private int id;

        synchronized int currentOr(int fallback) {
            return id > 0 ? id : fallback;
        }

        synchronized Integer replace(int selection, boolean deferCommit, java.util.function.IntFunction<Integer> save) {
            Integer saved = save.apply(currentOr(selection));
            if (saved != null && !deferCommit) id = saved;
            return saved;
        }

        synchronized void committed(int saved) {
            id = saved;
        }
    }

    @SuppressWarnings("unchecked")
    private EditorDraft editorDraft() {
        String key = request.getParameter("encounterDraftEditor");
        if (key == null || !key.matches("[0-9a-f-]{36}(?:[.][0-9]{1,10})?")) return null;
        HttpSession session = request.getSession();
        synchronized (org.springframework.web.util.WebUtils.getSessionMutex(session)) {
            var editors = (java.util.LinkedHashMap<String, java.io.Serializable>)
                    session.getAttribute(EDITOR_DRAFTS);
            if (editors == null) {
                editors = new java.util.LinkedHashMap<>(16, 0.75f, true);
                session.setAttribute(EDITOR_DRAFTS, editors);
            }
            var existing = editors.get(key);
            if (existing instanceof EditorDraft draft) return draft;
            var draft = new EditorDraft();
            // Sessions restored across a release upgrade may still hold the previous committed id.
            if (existing instanceof java.util.concurrent.atomic.AtomicInteger previous) {
                draft.committed(previous.get());
            }
            editors.put(key, draft);
            if (editors.size() > 256) editors.pollFirstEntry();
            return draft;
        }
    }

    private Integer openedDraftId() {
        String value = request.getParameter("encounterDraftId");
        if (value == null) return null; // Older clients omit the field.
        var editor = editorDraft();
        int selected = NumberUtils.toInt(value, 0);
        return editor == null ? selected : editor.currentOr(selected);
    }

    private java.util.function.Predicate<String> authorizedDraftWriter() {
        if (!"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST");
            response.setStatus(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return null;
        }

        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (loggedInInfo == null) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            return null;
        }
        String demographicNo;
        try {
            demographicNo = EncounterPatientContext.requireDemographicNo(request);
        } catch (IllegalArgumentException invalidPatient) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return null;
        }
        String programId = ChartProgramContext.resolve(request);
        if (programId == null) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return null;
        }
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_eChart", "w", demographicNo)
                || !securityInfoManager.hasPrivilege(loggedInInfo, "_casemgmt.notes", "w", demographicNo)
                || !securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, Integer.parseInt(demographicNo))) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            return null;
        }
        if (!requireProgramNoteWriteAccess(loggedInInfo, demographicNo, programId)) return null;
        String noteId = request.getParameter("note_id");

        if (request.getParameter("note") == null) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return null;
        }

        // Attach the committed row to this editor only. Another window (or even a
        // note switch while saving) must not inherit this draft for an Rx paste.
        CaseManagementEntryFormBean draftForm = (CaseManagementEntryFormBean) request.getSession()
                .getAttribute(ChartProgramContext.formKey(request, demographicNo));
        Integer reference = authorizedAutosaveNoteReference(loggedInInfo, demographicNo, programId, noteId);
        if (reference == null) return null;

        CasemgmtNoteLock lock = ownedNoteLock(demographicNo, reference, true);
        if (lock == null) return null;

        var editor = editorDraft();
        Integer selection = openedDraftId();
        return text -> {
            Integer savedDraft;
            boolean syncActive = org.springframework.transaction.support.TransactionSynchronizationManager.isSynchronizationActive();
            if (editor == null || selection == null) {
                savedDraft = selection == null
                        ? caseManagementMgr.replaceTmpSaveWithOwnedLock(lock, programId, noteId, text)
                        : caseManagementMgr.replaceTmpSaveWithOwnedLock(lock, programId, noteId, text, selection);
            } else {
                savedDraft = editor.replace(selection, syncActive, previous ->
                        caseManagementMgr.replaceTmpSaveWithOwnedLock(lock, programId, noteId, text, previous));
            }
            if (savedDraft != null) {
                int committedDraft = savedDraft;
                if (syncActive) {
                    org.springframework.transaction.support.TransactionSynchronizationManager.registerSynchronization(
                            new org.springframework.transaction.support.TransactionSynchronization() {
                                @Override
                                public void afterCommit() {
                                    if (editor != null && selection != null) {
                                        editor.committed(committedDraft);
                                    }
                                    if (draftForm != null) draftForm.trackDraft(committedDraft);
                                    response.setHeader(DRAFT_ID_HEADER, Integer.toString(committedDraft));
                                }
                            });
                } else {
                    if (draftForm != null) draftForm.trackDraft(committedDraft);
                    response.setHeader(DRAFT_ID_HEADER, Integer.toString(committedDraft));
                }
                return true;
            }
            if (matchesAutosaveSelection(demographicNo, reference, null)) {
                response.setHeader("X-Carlos-Note-Lock-Lost", "true");
            }
            response.setStatus(HttpServletResponse.SC_CONFLICT);
            return false;
        };
    }

    /** A draft may refer only to this chart's authorized, selected note; a new note uses zero. */
    private Integer authorizedAutosaveNoteReference(LoggedInInfo login, String patient, String program, String rawId) {
        int reference;
        try {
            reference = rawId == null || rawId.isEmpty() ? 0 : Integer.parseInt(rawId);
        } catch (NumberFormatException invalidReference) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return null;
        }
        CaseManagementNote selected = reference > 0 ? caseManagementMgr.getNote(Integer.toString(reference)) : null;
        if (reference > 0 && !canReadAutosaveNote(login, patient, program, selected)) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            return null;
        }
        int selectedId = Math.max(0, reference);
        if (!matchesAutosaveSelection(patient, selectedId, selected)) {
            response.setStatus(HttpServletResponse.SC_CONFLICT);
            return null;
        }
        return selectedId;
    }

    private boolean canReadAutosaveNote(LoggedInInfo login, String patient, String program, CaseManagementNote note) {
        return note != null && patient.equals(note.getDemographic_no())
                && !caseManagementMgr.filterNotes(login, login.getLoggedInProviderNo(), List.of(note), program).isEmpty();
    }

    private boolean matchesAutosaveSelection(String patient, long reference, CaseManagementNote selected) {
        HttpSession session = request.getSession(false);
        if (session == null) {
            return false;
        }
        CaseManagementEntryFormBean form = (CaseManagementEntryFormBean) session.getAttribute(ChartProgramContext.formKey(request, patient));
        if (form == null) return true;
        CaseManagementNote current = form.getCaseNote();
        long expected = current == null || current.getId() == null ? 0 : Math.max(0, current.getId());
        return expected == reference && (selected == null
                || Objects.equals(current.getProgram_no(), selected.getProgram_no()));
    }

    public String restore() throws Exception {

        // Tell this patient's next chart view that its unsaved draft is being restored. Keyed by
        // patient: another chart's view must not consume the signal and withhold its own prompt.
        String demono = getDemographicNo(request);
        if (ChartSessionKeys.isPatientNumber(demono)) {
            request.getSession().setAttribute(ChartSessionKeys.draftRestoring(demono), "true"); // nosemgrep: tainted-session-from-http-request, tainted-session-from-http-request-deepsemgrep
        }
        request.setAttribute("restore", Boolean.valueOf(true));

        return edit();
    }

    /**
     * A signed window releases only its own editor. Legacy patient-only callers also release
     * their encounter metadata. A request that names no patient or names two releases nothing.
     *
     * @return NONE: cleanup does not render a view
     */
    public String cleanup() {
        clearPatientChartSession();
        return NONE;
    }

    /** Session cleanup is a void operation; its action wrapper supplies the Struts result. */
    private void clearPatientChartSession() {
        String demoNo;
        try {
            demoNo = EncounterPatientContext.requireDemographicNo(request);
        } catch (IllegalArgumentException noPatient) {
            // No chart to release, and every key below needs its patient: this used to fail with
            // a 500 when the encounter entry was forgotten.
            return;
        }
        if (ChartProgramContext.token(request) != null) {
            ChartEditorForms.closePage(request, demoNo);
            return;
        }
        String sessionFrmName = ChartProgramContext.formKey(request, demoNo);

        HttpSession session = request.getSession();
        synchronized (org.springframework.web.util.WebUtils.getSessionMutex(session)) {
            session.removeAttribute(sessionFrmName);
        }
        EncounterPatientContext.forgetEncounter(request, demoNo);
        // The text this chart's last save wrote into the legacy eChart record, and a pending draft
        // restore: kept per patient (issue #4673). Opening the editor again starts without them,
        // as it always did.
        request.getSession().removeAttribute(ChartSessionKeys.lastSavedNoteText(demoNo)); // nosemgrep: tainted-session-from-http-request, tainted-session-from-http-request-deepsemgrep -- ChartSessionKeys accepts only a digits-only patient number
        request.getSession().removeAttribute(ChartSessionKeys.draftRestoring(demoNo)); // nosemgrep: tainted-session-from-http-request, tainted-session-from-http-request-deepsemgrep -- ChartSessionKeys accepts only a digits-only patient number
    }

    public String[] getIssueIds(List<Issue> issues) {
        String[] issueIds = new String[issues.size()];
        int idx = 0;
        for (Issue i : issues) {
            issueIds[idx] = String.valueOf(i.getId());
            ++idx;
        }
        return issueIds;
    }

    public String displayNotes() throws Exception {
        response.setCharacterEncoding(java.nio.charset.StandardCharsets.UTF_8.name());
        doDisplayNotes(request, response.getWriter());
        return null;
    }

    public void doDisplayNotes(HttpServletRequest request, PrintWriter out) throws Exception {
        String patient = requirePrintReadAccess(request);
        if (patient == null) return;
        LoggedInInfo login = LoggedInInfo.getLoggedInInfoFromSession(request);
        String ids = request.getParameter("notes2print");
        String[] noteIds = StringUtils.isEmpty(ids) ? new String[0] : ids.split(",", -1);
        List<Long> selectedIds = new ArrayList<>();
        for (String id : noteIds) {
            Long selectedId = parseExistingNoteId(id);
            if (selectedId == null || selectedId <= 0) {
                response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
                return;
            }
            selectedIds.add(selectedId);
        }
        List<CaseManagementNote> selectedNotes = new ArrayList<>();
        String program = ChartProgramContext.resolve(request);
        for (Long id : selectedIds) {
            CaseManagementNote note = caseManagementMgr.getNote(id.toString());
            if (note == null || !authorizeEditorNoteReference(login, patient, program, note)) {
                response.setStatus(HttpServletResponse.SC_FORBIDDEN);
                return;
            }
            selectedNotes.add(note);
        }
        String textStr;

        ResourceBundle props = ResourceBundle.getBundle("oscarResources", request.getLocale());

        response.setContentType("text/html;charset=UTF-8");
        out.println("<!DOCTYPE html><html><head><meta http-equiv='Content-Type' content='text/html; charset=UTF-8'></head><body>");

        for (CaseManagementNote note : selectedNotes) {
            if (note.isLocked()) {
                String observation = NoteObservationDate.format(note.getObservation_date());
                if (observation.isEmpty()) observation = props.getString("provider.providerencountersingle.unknown");
                textStr = observation + " " + note.getProviderName() + " " + props.getString("encounter.noteBrowser.msgNoteLocked");
            } else {
                textStr = note.getNote();
            }
            textStr = SafeEncode.forHtmlContent(textStr).replace("\n", "<br>");
            // textStr is SafeEncode.forHtmlContent output followed only by fixed br tags.
            // nosemgrep: java.lang.security.audit.xss.no-direct-response-writer.no-direct-response-writer
            out.println(textStr);
            out.println("<br><br>");
        }

        out.println("</body></html>");
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    public String print() throws Exception {
        String patient = requirePrintReadAccess(request);
        if (patient == null) return NONE;
        Date now = new Date();
        String headerDate = CachedDateFormats.format(now, HEADER_PATTERN);

        response.setContentType("application/pdf"); // octet-stream
        response.setHeader("Content-Disposition", "attachment; filename=\"Encounter-" + headerDate + ".pdf\"");

        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        Integer demographicNo = Integer.valueOf(patient);
        String ids = request.getParameter("notes2print");

        String pStartDate = null;
        String pEndDate = null;
        String pType = null;

        Calendar cStartDate = null;
        Calendar cEndDate = null;

        pStartDate = request.getParameter("pStartDate");
        pEndDate = request.getParameter("pEndDate");
        pType = request.getParameter("pType");

        try {
            if ("dates".equals(pType)) {
                cStartDate = ChartPrintDateRange.parseDialogDate(pStartDate, LocaleUtils.resolveBundleLocale(request));
                cEndDate = ChartPrintDateRange.parseDialogDate(pEndDate, LocaleUtils.resolveBundleLocale(request));
                ChartPrintDateRange.from(cStartDate, cEndDate);
            }
        } catch (IllegalArgumentException _) {
            sendPrintError(HttpServletResponse.SC_BAD_REQUEST, "Invalid print date range");
            return null;
        }

        boolean printAllNotes = "ALL_NOTES".equals(ids);
        String[] noteIds;
        if (ids.length() > 0) {
            noteIds = ids.split(",");
        } else {
            noteIds = new String[]{};
        }
        boolean printCPP = request.getParameter("printCPP").equalsIgnoreCase("true");
        boolean printRx = request.getParameter("printRx").equalsIgnoreCase("true");
        boolean printLabs = request.getParameter("printLabs") != null && request.getParameter("printLabs").equalsIgnoreCase("true");
        boolean printPreventions = request.getParameter("printPreventions") != null && request.getParameter("printPreventions").equalsIgnoreCase("true");
        boolean printAllergies = request.getParameter("printAllergies") != null && request.getParameter("printAllergies").equalsIgnoreCase("true");

        // Each printed section's own read boundary comes before anything that reads that section, the CDS
        // check included: its answer would otherwise tell a reader without it that imported data exists.
        String unreadableSection = CaseManagementPrint.unreadablePrintedSection(
                object -> securityInfoManager.hasPrivilege(loggedInInfo, object, SecurityInfoManager.READ, patient),
                printRx, printLabs, printPreventions, printAllergies);
        if (unreadableSection != null) {
            sendPrintError(HttpServletResponse.SC_FORBIDDEN, "missing required sec object (" + unreadableSection + ")");
            return NONE;
        }

        java.util.Set<String> projectedCategories = CaseManagementPrint.printedCdsCategories(printAllNotes, noteIds,
                printCPP, printRx, printLabs, printPreventions, printAllergies);
        if (!projectedCategories.isEmpty()) {
            try {
                SpringUtils.getBean(io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsLegacyProjectionService.class)
                        .requireSupported(demographicNo, projectedCategories);
            } catch (io.github.carlos_emr.carlos.commn.model.CdsLegacyProjectionException unsupported) {
                response.setHeader("Content-Disposition", null);
                response.setStatus(HttpServletResponse.SC_CONFLICT);
                response.setContentType("text/plain;charset=UTF-8");
                response.setHeader("Cache-Control", "no-store");
                response.getWriter().write(unsupported.getMessage());
                return NONE;
            }
        }

        CaseManagementPrint cmp = new CaseManagementPrint();
        try {
            cmp.doPrint(loggedInInfo, demographicNo, printAllNotes, noteIds, printCPP, printRx, printLabs, printPreventions, printAllergies, "dates".equals(pType), cStartDate, cEndDate, request,
                    auditedChartPrintOutput(loggedInInfo, patient, response.getOutputStream()));
        } catch (CaseManagementPrint.NoteAccessDeniedException deniedNote) {
            sendPrintError(HttpServletResponse.SC_FORBIDDEN, "Selected note access denied");
        } catch (Exception e) {
            // Replace an uncommitted PDF with the container error page. A merge that has already
            // committed bytes can only be logged; an error page would corrupt the partial PDF.
            logger.error("Encounter chart print failed ({})", e.getClass().getSimpleName());
            sendPrintError(HttpServletResponse.SC_INTERNAL_SERVER_ERROR, "Unable to generate the chart print");
        }

        return null;
    }

    /** Audit the first disclosed PDF byte, after renderer authorization and before disclosure. */
    private java.io.OutputStream auditedChartPrintOutput(LoggedInInfo login, String patient,
                                                        java.io.OutputStream destination) {
        return new java.io.FilterOutputStream(destination) {
            private boolean recorded;
            private void audit() {
                if (!recorded) {
                    LogAction.addLogStrict(login, "print", "echart", patient, patient, null);
                    recorded = true;
                }
            }
            @Override
            public void write(int value) throws IOException {
                audit();
                out.write(value);
            }
            @Override
            public void write(byte[] bytes, int offset, int length) throws IOException {
                if (length > 0) audit();
                out.write(bytes, offset, length);
            }
        };
    }

    /** Clears failed PDF output while retaining the request's security, cache and session headers. */
    private void sendPrintError(int status, String message) throws IOException {
        if (response.isCommitted()) return;
        response.resetBuffer();
        for (String header : List.of("Content-Type", "Content-Disposition", "Content-Length", "Content-Encoding")) {
            // Tomcat 11 removes null headers. Header removal also avoids charset-monitor wrappers
            // that expect a non-null argument to setContentType.
            response.setHeader(header, null);
        }
        response.sendError(status, message);
    }

    /** Direct print routes need the same patient boundary as the chart that normally opens them. */
    private String requirePrintReadAccess(HttpServletRequest printRequest) {
        String patient;
        try {
            patient = EncounterPatientContext.requireDemographicNo(printRequest);
        } catch (IllegalArgumentException invalidPatient) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return null;
        }
        LoggedInInfo login = LoggedInInfo.getLoggedInInfoFromSession(printRequest);
        PatientRecordAccess.require(securityInfoManager, login, patient, "_demographic", "r");
        PatientRecordAccess.require(securityInfoManager, login, patient, "_eChart", "r");
        PatientRecordAccess.require(securityInfoManager, login, patient, "_casemgmt.notes", "r");
        ChartProgramContext.resolve(printRequest);
        return patient;
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    public String getRefNo(String referal) {
        if (referal == null) return "";
        int start = referal.indexOf("<rdohip>");
        int end = referal.indexOf("</rdohip>");
        String ref = new String();

        if (start >= 0 && end >= 0) {
            String subreferal = referal.substring(start + 8, end);
            if (!"".equalsIgnoreCase(subreferal.trim())) {
                ref = subreferal;

            }
        }
        return ref;
    }

    /**
     * gets all the notes
     * if we have a key, and the note is locked, consider it
     * caisi - filter notes
     * grab the last one, where i am providers, and it's not signed
     *
     * @param request
     * @param demono
     * @param providerNo
     */
    public CaseManagementNote getLastSaved(HttpServletRequest request, String demono, String providerNo) {
        HttpSession session = request.getSession();
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        String programId = ChartProgramContext.resolve(request);
        if (programId == null) {
            // Selecting an unsigned note retains the authenticated legacy default;
            // this does not capture a context or widen the separate draft lookup.
            programId = new EctProgram(session).getProgram(loggedInInfo.getLoggedInProviderNo());
        }
        return caseManagementMgr.getLastSaved(programId, demono, providerNo);
    }

    /*
     * Insert encounter reason for new note
     */
    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    protected void insertReason(HttpServletRequest request, CaseManagementNote note) {
        String encounterText = "";
        String apptDate = request.getParameter("appointmentDate");
        String reason = request.getParameter("reason");
        String appointmentNo = request.getParameter("appointmentNo");

        if (appointmentNo != null && !appointmentNo.isEmpty() && !"null".equals(appointmentNo)) {
            OscarAppointmentDao apptDao = SpringUtils.getBean(OscarAppointmentDao.class);
            Appointment appt = apptDao.find(Integer.parseInt(appointmentNo));
            if (appt != null) {
                reason = appt.getReason();
            }
        }
        if (reason == null) {
            reason = "";
        }

        if (apptDate == null || apptDate.equals("") || apptDate.equalsIgnoreCase("null")) {
            encounterText = "\n[" + UtilDateUtilities.DateToString(new Date(), "dd-MMM-yyyy", request.getLocale()) + " .: " + reason + "] \n";
        } else {
            apptDate = convertDateFmt(apptDate, request);
            encounterText = "\n[" + apptDate + " .: " + reason + "]\n";
        }

        note.setNote(encounterText);
        String encType = request.getParameter("encType");

        if (encType == null || encType.equals("")) {
            note.setEncounter_type("");
        } else {
            note.setEncounter_type(encType);
        }
    }

    protected String convertDateFmt(String strOldDate, HttpServletRequest request) {
        String strNewDate = new String();
        if (strOldDate != null && strOldDate.length() > 0) {
            try {

                Date tempDate = CachedDateFormats.parse(strOldDate, YYYY_MM_DD_PATTERN, request.getLocale());
                strNewDate = CachedDateFormats.format(tempDate, DD_MMM_YYYY_PATTERN, request.getLocale());

            } catch (ParseException ex) {
                MiscUtils.getLogger().error("Error ({})", ex.getClass().getSimpleName());
            }
        }

        return strNewDate;
    }

    /*
     * Retrieve CPP issuesIf not in session, load them
     */
    protected HashMap getCPPIssues(HttpServletRequest request, String providerNo) {
        HttpSession session = request.getSession();
        HashMap<String, Issue> issues = session == null ? null : (HashMap<String, Issue>) session.getAttribute("CPPIssues");
        if (issues == null) {
            String[] issueCodes = {"SocHistory", "MedHistory", "Concerns", "Reminders", "FamHistory"};
            issues = new HashMap<String, Issue>();
            for (String issue : issueCodes) {
                List<Issue> i = caseManagementMgr.getIssueInfoByCode(providerNo, issue);
                issues.put(issue, i.get(0));
            }

            if (session != null) {
                session.setAttribute("CPPIssues", issues); // nosemgrep: tainted-session-from-http-request, tainted-session-from-http-request-deepsemgrep
            }
        }
        return issues;
    }

    boolean filled(String s) {
        return (s != null && s.length() > 0);
    }

    public boolean haveIssue(Long issid, List allNotes) {
        Iterator itr = allNotes.iterator();
        while (itr.hasNext()) {
            CaseManagementNote note = (CaseManagementNote) itr.next();
            Set issues = note.getIssues();
            Iterator its = issues.iterator();
            while (its.hasNext()) {
                CaseManagementIssue iss = (CaseManagementIssue) its.next();
                if (iss.getId().intValue() == issid.intValue()) return true;
            }
        }
        return false;
    }

    private String partialDateFormat(String dateValue) {
        if (!filled(dateValue)) return null;

        dateValue = dateValue.trim();
        dateValue = dateValue.replace("/", "-");
        if (dateValue.length() == 4 && NumberUtils.isDigits(dateValue)) return PartialDate.YEARONLY;

        String[] dateParts = dateValue.split("-");
        if (dateParts.length == 2 && NumberUtils.isDigits(dateParts[0]) && NumberUtils.isDigits(dateParts[1])) {
            if (dateParts[0].length() == 4 && dateParts[1].length() >= 1 && dateParts[1].length() <= 2)
                return PartialDate.YEARMONTH;
        }
        if (dateParts.length == 3 && NumberUtils.isDigits(dateParts[0]) && NumberUtils.isDigits(dateParts[1]) && NumberUtils.isDigits(dateParts[2])) {
            if (dateParts[0].length() == 4 && dateParts[1].length() >= 1 && dateParts[1].length() <= 2 && dateParts[2].length() >= 1 && dateParts[2].length() <= 2)
                return ""; // full date
        }
        return null;
    }

    private String partialFullDate(String dateValue, String type) {
        if (type == null) return null;

        dateValue = dateValue.replace("/", "-");
        if (type.equals(PartialDate.YEARONLY)) return dateValue + "-01-01";
        if (type.equals(PartialDate.YEARMONTH)) return dateValue + "-01";
        return dateValue;
    }

    private boolean writePartialDate(String dateValue, CaseManagementNoteExt cme) {
        if (cme == null) return false;

        String type = partialDateFormat(dateValue);
        if (type == null) return false;

        cme.setValue(type);
        cme.setDateValue(partialFullDate(dateValue, type));
        return true;
    }

    private boolean nullEmptyEqual(String s1, String s2) {
        if (s1 == null) s1 = "";
        if (s2 == null) s2 = "";
        return s1.trim().equals(s2.trim());
    }

    /**
     * Parses the {@code noteId} request parameter for {@link #ticklerSaveNote()} into an existing
     * note's primary key, or {@code null} when there is no existing note to revise.
     * <p>The tickler-note dialog's hidden {@code noteId} field is client-populated; a stale or
     * malformed value (historically the literal string {@code "undefined"}, see the tickler-note
     * "undefined" display bug) must not blow up note persistence with an uncaught
     * {@link NumberFormatException} — it should be treated the same as "no existing note".
     */
    static Long parseExistingNoteId(String noteId) {
        if (noteId == null || !noteId.matches("\\d+") || noteId.equals("0")) {
            return null;
        }
        try {
            return Long.valueOf(noteId);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /**
     * Computes the next revision number for {@link #ticklerSaveNote()} from the prior note's
     * stored revision. A non-numeric {@code priorRevision} must not throw an uncaught
     * {@link NumberFormatException} and abort the save; it is treated as if this were the first
     * revision instead.
     */
    static String nextRevision(String priorRevision) {
        try {
            return String.valueOf(Integer.parseInt(priorRevision) + 1);
        } catch (NumberFormatException e) {
            return "1";
        }
    }

    /**
     * Prepends the new note text to the prior note's history for {@link #ticklerSaveNote()}.
     * Legacy notes can have a {@code null} or empty stored history; concatenating that directly
     * would persist the literal text {@code "null"} into the new note's history instead of
     * being treated as "no prior history".
     */
    static String combineHistory(String newNote, String priorHistory) {
        return (priorHistory == null || priorHistory.isEmpty())
                ? newNote
                : newNote + "\n" + priorHistory;
    }

    /** Appends a visible note and its tickler link in one transaction. */
    public String ticklerSaveNote() {
        if (!requireNoteWriteAccess()) return NONE;
        String strNote = request.getParameter("value");
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        String demographicNo = getDemographicNo(request);
        AuthorizedTickler tickler = authorizedTickler();
        if (tickler == null) return NONE;
        if (!Integer.valueOf(demographicNo).equals(tickler.demographicNo())
                || !securityInfoManager.hasPrivilege(loggedInInfo, "_tickler", "w", demographicNo)) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            return NONE;
        }
        if (StringUtils.isBlank(strNote)) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }
        Long noteId = parseExistingNoteId(request.getParameter("noteId"));
        String program = (String) request.getAttribute(AUTHORIZED_NOTE_PROGRAM);
        var transactions = new org.springframework.transaction.support.TransactionTemplate(
                SpringUtils.getBean(org.springframework.transaction.PlatformTransactionManager.class));
        transactions.setIsolationLevel(org.springframework.transaction.TransactionDefinition.ISOLATION_READ_COMMITTED);
        return transactions.execute(status -> persistTicklerNote(loggedInInfo, tickler, program, strNote, noteId));
    }

    private String persistTicklerNote(LoggedInInfo login, AuthorizedTickler tickler, String program,
            String strNote, Long existingNoteId) {
        String demographicNo = Integer.toString(tickler.demographicNo());
        var locked = SpringUtils.getBean(io.github.carlos_emr.carlos.commn.dao.TicklerDao.class).findForUpdate(tickler.id());
        if (locked == null || !Integer.valueOf(tickler.demographicNo()).equals(locked.getDemographicNo())) {
            response.setStatus(HttpServletResponse.SC_CONFLICT);
            return NONE;
        }
        var links = SpringUtils.getBean(CaseManagementNoteLinkDAO.class);
        var latest = links.getLastLinkByTableId(CaseManagementNoteLink.TICKLER, (long) tickler.id());
        int revisionStatus = ticklerNoteLinkStatus(tickler, existingNoteId, latest, links);
        CaseManagementNote existingNote = null;
        if (existingNoteId != null && revisionStatus != HttpServletResponse.SC_FORBIDDEN) {
            existingNote = this.caseManagementNoteDao.getNote(existingNoteId);
            if (!canReadAutosaveNote(login, demographicNo, program, existingNote)) {
                revisionStatus = HttpServletResponse.SC_FORBIDDEN;
            }
        }
        if (revisionStatus != HttpServletResponse.SC_OK) {
            response.setStatus(revisionStatus);
            return NONE;
        }

        Issue issue = this.issueDao.findIssueByTypeAndCode("system", "TicklerNote");
        if (issue == null) {
            logger.error("missing TicklerNote issue, please run all database updates");
            response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
            return NONE;
        }

        Date creationDate = new Date();
        String provider = login.getLoggedInProviderNo();
        CaseManagementNote cmn = new CaseManagementNote();
        cmn.setAppointmentNo(0);
        cmn.setArchived(false);
        cmn.setCreate_date(creationDate);
        cmn.setDemographic_no(demographicNo);
        cmn.setEncounter_type(EncounterUtil.EncounterType.FACE_TO_FACE_WITH_CLIENT.getOldDbValue());
        cmn.setNote(strNote);
        cmn.setObservation_date(creationDate);
        cmn.setProviderNo(provider);
        cmn.setRevision(existingNote == null ? "1" : nextRevision(existingNote.getRevision()));
        cmn.setSigned(true);
        cmn.setSigning_provider_no(provider);
        cmn.setUpdate_date(creationDate);
        cmn.setHistory(combineHistory(strNote, existingNote == null ? null : existingNote.getHistory()));
        cmn.setReporter_program_team("null");
        if (existingNote == null) {
            cmn.setProgram_no(program);
            determineNoteRole(cmn, provider, demographicNo);
        } else {
            cmn.setUuid(existingNote.getUuid());
            cmn.setProgram_no(StringUtils.defaultIfBlank(existingNote.getProgram_no(), "0"));
            cmn.setReporter_caisi_role(existingNote.getReporter_caisi_role());
        }

        caseManagementMgr.saveTicklerNote(cmn, tickler.id());

        CaseManagementIssue cmi = caseManagementMgr.getIssueById(demographicNo.toString(), issue.getId().toString());

        if (cmi == null) {
            //save issue..this will make it a "cpp looking" issue in the eChart
            cmi = new CaseManagementIssue();
            cmi.setAcute(false);
            cmi.setCertain(false);
            cmi.setDemographic_no(Integer.valueOf(demographicNo));
            cmi.setIssue_id(issue.getId());
            cmi.setMajor(false);
            cmi.setProgram_id(Integer.parseInt(cmn.getProgram_no()));
            cmi.setResolved(false);
            cmi.setType(issue.getRole());
            cmi.setUpdate_date(creationDate);
            caseManagementIssueDao.saveIssue(cmi);
        }

        cmn.getIssues().add(cmi);

        caseManagementNoteDao.updateNote(cmn);
        return null;
    }

    private static int ticklerNoteLinkStatus(AuthorizedTickler tickler, Long submittedNoteId, CaseManagementNoteLink latest,
            CaseManagementNoteLinkDAO links) {
        if (submittedNoteId == null) return latest == null ? HttpServletResponse.SC_OK : HttpServletResponse.SC_CONFLICT;
        if (latest == null) return HttpServletResponse.SC_FORBIDDEN;
        if (submittedNoteId.equals(latest.getNoteId())) return HttpServletResponse.SC_OK;

        boolean historical = links.getLinkByNote(submittedNoteId).stream()
                .anyMatch(link -> Objects.equals(link.getTableName(), CaseManagementNoteLink.TICKLER)
                        && Objects.equals(link.getTableId(), (long) tickler.id()));
        return historical ? HttpServletResponse.SC_CONFLICT : HttpServletResponse.SC_FORBIDDEN;
    }

    // FindSecBugs XSS_SERVLET: response is JSON/encoded/static/binary/text content, not an HTML XSS sink.
    @SuppressFBWarnings(value = "XSS_SERVLET", justification = "response is JSON/encoded/static/binary/text content, not an HTML XSS sink")
    public String ticklerGetNote() throws IOException {
        AuthorizedTickler tickler = authorizedTickler();
        if (tickler == null) return NONE;
        String patient = Integer.toString(tickler.demographicNo());
        LoggedInInfo login = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (!securityInfoManager.hasPrivilege(login, "_tickler", "r", patient)
                || !securityInfoManager.hasPrivilege(login, "_eChart", "r", patient)
                || !securityInfoManager.hasPrivilege(login, "_casemgmt.notes", "r", patient)
                || !securityInfoManager.isAllowedAccessToPatientRecord(login, tickler.demographicNo())) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            return NONE;
        }

        CaseManagementNoteLinkDAO caseManagementNoteLinkDao = (CaseManagementNoteLinkDAO) SpringUtils.getBean(CaseManagementNoteLinkDAO.class);
        CaseManagementNoteLink link = caseManagementNoteLinkDao.getLastLinkByTableId(CaseManagementNoteLink.TICKLER,
                Long.valueOf(tickler.id()));
        ObjectNode json = (ObjectNode) objectMapper.readTree("{}");

        if (link != null) {
            Long noteId = link.getNoteId();

            CaseManagementNote note = this.caseManagementNoteDao.getNote(noteId);
            String program = ChartProgramContext.resolveForPatient(request, tickler.demographicNo());
            if (program == null) program = new EctProgram(request.getSession()).getProgram(login.getLoggedInProviderNo());
            if (!canReadAutosaveNote(login, patient, program, note)) {
                response.setStatus(HttpServletResponse.SC_FORBIDDEN);
                return NONE;
            }

            Map<String, Serializable> hashMap = new HashMap<String, Serializable>();
            hashMap.put("noteId", note.getId().toString());
            hashMap.put("note", note.getNote());
            hashMap.put("revision", note.getRevision());
            hashMap.put("obsDate", note.getObservation_date() == null ? ""
                    : CachedDateFormats.format(note.getObservation_date(), YYYY_MM_DD_HHMM_PATTERN));
            hashMap.put("editor", note.getProviderName());
            json = objectMapper.valueToTree(hashMap);
        }
        response.setContentType("application/json");
        response.setCharacterEncoding("UTF-8");
        response.getWriter().write(json.toString());
        return null;
    }

    private record AuthorizedTickler(int id, int demographicNo) { }

    /** Resolves scalar identifiers before any patient entity or note link can be loaded. */
    private AuthorizedTickler authorizedTickler() {
        String raw = request.getParameter("ticklerNo");
        Integer id;
        try {
            if (raw == null || !raw.matches("[1-9]\\d*")) throw new NumberFormatException();
            id = Integer.valueOf(raw);
        } catch (NumberFormatException _) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return null;
        }
        LoggedInInfo login = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (login == null || !securityInfoManager.hasPrivilege(login, "_tickler", "r", null)) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            return null;
        }
        Integer patient = ticklerManager.getTicklerDemographicNo(login, id);
        if (patient == null || patient <= 0) {
            response.setStatus(HttpServletResponse.SC_NOT_FOUND);
            return null;
        }
        return new AuthorizedTickler(id, patient);
    }

    public static boolean determineNoteRole(CaseManagementNote note, String providerNo, String demographicNo) {
        if (!CarlosProperties.getInstance().isProgramsEnabled()) {
            // Clinic notes still require a reporter role, even without a program assignment.
            note.setReporter_caisi_role("0");
            return false;
        }
        // Determines what program & role to assign the note to
        ProgramProviderDAO programProviderDao = (ProgramProviderDAO) SpringUtils.getBean(ProgramProviderDAO.class);
        ProviderDefaultProgramDao defaultProgramDao = (ProviderDefaultProgramDao) SpringUtils.getBean(ProviderDefaultProgramDao.class);
        boolean programSet = false;

        if (note.getProgram_no() != null && note.getProgram_no().length() > 0 && !"null".equals(note.getProgram_no())) {
            try {
                Long programId = Long.valueOf(note.getProgram_no());
                if (programId > 0) {
                    ProgramProvider pp = programProviderDao.getProgramProvider(note.getProviderNo(), programId);
                    if (pp != null) {
                        note.setReporter_caisi_role(String.valueOf(pp.getRoleId()));
                        programSet = true;
                    }
                }
            } catch (NumberFormatException e) {
                // Invalid program number format, skip program provider lookup
            }
        }

        if (!programSet) {
            List<ProviderDefaultProgram> programs = defaultProgramDao.getProgramByProviderNo(providerNo);
            HashMap<Program, List<Secrole>> rolesForDemo = getAllProviderAccessibleRolesForDemo(providerNo, demographicNo);
            for (ProviderDefaultProgram pdp : programs) {
                for (Program p : rolesForDemo.keySet()) {
                    if (pdp.getProgramId() == p.getId().intValue()) {
                        List<ProgramProvider> programProviderList = programProviderDao.getProgramProviderByProviderProgramId(providerNo, (long) pdp.getProgramId());

                        note.setProgram_no("" + pdp.getProgramId());
                        note.setReporter_caisi_role("" + programProviderList.get(0).getRoleId());

                        programSet = true;
                    }
                }
            }
        }
        return programSet;
    }

    protected String relateIssueString = "Issues related to this note:";
    protected transient CaseManagementManager caseManagementMgr;
    protected transient ClientImageManager clientImageMgr;
    protected transient ProviderManager providerMgr;

    public CaseManagementEntry2Action() {
        this(
                SpringUtils.getBean(CaseManagementNoteDAO.class),
                SpringUtils.getBean(CaseManagementIssueDAO.class),
                SpringUtils.getBean(CaseManagementNoteExtDAO.class),
                SpringUtils.getBean(IssueDAO.class),
                SpringUtils.getBean(CasemgmtNoteLockDao.class),
                SpringUtils.getBean(TicklerManager.class),
                SpringUtils.getBean(SecurityInfoManager.class),
                SpringUtils.getBean(CaseManagementManager.class),
                SpringUtils.getBean(ClientImageManager.class),
                SpringUtils.getBean(ProviderManager.class));
    }

    public CaseManagementEntry2Action(
            CaseManagementNoteDAO caseManagementNoteDao,
            CaseManagementIssueDAO caseManagementIssueDao,
            CaseManagementNoteExtDAO caseManagementNoteExtDao,
            IssueDAO issueDao,
            CasemgmtNoteLockDao casemgmtNoteLockDao,
            TicklerManager ticklerManager,
            SecurityInfoManager securityInfoManager,
            CaseManagementManager caseManagementMgr,
            ClientImageManager clientImageMgr,
            ProviderManager providerMgr) {
        this.caseManagementNoteDao = caseManagementNoteDao;
        this.caseManagementIssueDao = caseManagementIssueDao;
        this.caseManagementNoteExtDao = caseManagementNoteExtDao;
        this.issueDao = issueDao;
        this.casemgmtNoteLockDao = casemgmtNoteLockDao;
        this.ticklerManager = ticklerManager;
        this.securityInfoManager = securityInfoManager;
        this.caseManagementMgr = caseManagementMgr;
        this.clientImageMgr = clientImageMgr;
        this.providerMgr = providerMgr;
    }
    /** Canonical explicit patient, null when invalid, or a trusted internal-forward attribute when absent. */
    protected String getDemographicNo(HttpServletRequest request) {
        if (request.getParameterValues("demographicNo") == null
                && request.getParameterValues("demographic_no") == null) {
            // Legacy internal forwards may carry an already authorized request attribute.
            return (String) request.getAttribute("casemgmt_DemoNo");
        }
        try {
            String patient = EncounterPatientContext.requireDemographicNo(request);
            demographicNo = patient;
            request.setAttribute("casemgmt_DemoNo", patient);
            return patient;
        } catch (IllegalArgumentException invalidPatient) {
            // An explicit invalid identity must never fall back to an earlier chart value.
            return null;
        }
    }

    protected String getDemoName(String demoNo) {
        if (demoNo == null) {
            return "";
        }
        return caseManagementMgr.getDemoName(demoNo);
    }

    protected String getDemoSex(String demoNo) {
        if (demoNo == null) {
            return "";
        }
        return caseManagementMgr.getDemoGender(demoNo);
    }

    protected String getDemoAge(String demoNo) {
        if (demoNo == null) return "";
        return caseManagementMgr.getDemoAge(demoNo);
    }

    protected String getDemoDOB(String demoNo) {
        if (demoNo == null) return "";
        return caseManagementMgr.getDemoDOB(demoNo);
    }



    protected void SetChecked(List<CheckBoxBean> checkedlist, int id) {
        for (int i = 0; i < checkedlist.size(); i++) {
            if (checkedlist.get(i).getIssue().getId().intValue() == id) {
                checkedlist.get(i).setChecked("on");
                break;
            }
        }
    }

    protected boolean inCheckList(Long id, int[] list) {
        boolean ret = false;
        for (int i = 0; i < list.length; i++) {
            if (list[i] == id.intValue())
                ret = true;
        }
        return ret;
    }

    protected WebApplicationContext getSpringContext() {
        return WebApplicationContextUtils.getWebApplicationContext(ServletActionContext.getServletContext());
    }

    /* remove related issue list from note */
    protected String removeCurrentIssue(String noteString) {
        noteString = noteString.replaceAll("\r\n", "\n");
        noteString = noteString.replaceAll("\r", "\n");
        String rt = noteString;
        int index = noteString.indexOf("\n[" + relateIssueString);
        if (index >= 0) {
            String begString = noteString.substring(0, index);
            String endString = noteString.substring(index);
            endString = endString.substring(endString.indexOf("]\n") + 2);
            rt = begString + endString;
        }
        return rt;
    }

    /* remove signiature string */
    protected String removeSignature(String note) {
        note = note.replaceAll("\r\n", "\n");
        note = note.replaceAll("\r", "\n");
        String rt = note;
        String subStr = "\n[[";
        int indexb = note.lastIndexOf(subStr);
        if (indexb >= 0) {
            String subNote = note.substring(indexb);
            int indexe = subNote.indexOf("]]\n");
            if (indexe < 0)
                return rt;
            String begNote = note.substring(0, indexb);
            String endNote = subNote.substring(indexe + 3);
            // String midNote = subNote.substring(subStr.length());
            // String[] sp = midNote.split(" ");
            // midNote = "[" + sp[0] + " " + sp[1] + "]";
            rt = begNote + endNote;
        }
        return rt;
    }

    /* create related issue string */
    protected String createIssueString(Set<CaseManagementIssue> issuelist) {
        if (issuelist.isEmpty())
            return "";
        StringBuilder text = new StringBuilder("\n[").append(relateIssueString);
        for (CaseManagementIssue issue : issuelist) {
            text.append('\n').append(issue.getIssue().getDescription()).append("\t\t\n")
                    .append(issue.isCertain() ? ISSUE_CERTAIN : "uncertain").append("  ")
                    .append(issue.isAcute() ? ISSUE_ACUTE : "chronic").append("  ")
                    .append(issue.isMajor() ? ISSUE_MAJOR : "not major").append("  ")
                    .append(issue.isResolved() ? ISSUE_RESOLVED : "unresolved");
        }
        return text.append("]\n").toString();
    }

    protected CaseManagementIssue newIssueToCIssue(String demographicNo, Issue iss, Integer programId) {
        CaseManagementIssue cIssue = prepareCaseIssue(demographicNo, iss, programId);
        caseManagementMgr.saveAndUpdateCaseIssues(List.of(cIssue));
        return cIssue;
    }

    /** Prepare a new issue for a caller that controls its persistence transaction. */
    private static CaseManagementIssue prepareCaseIssue(String demographicNo, Issue iss, Integer programId) {
        CaseManagementIssue cIssue = new CaseManagementIssue();
        cIssue.setAcute(false);
        cIssue.setCertain(false);
        cIssue.setDemographic_no(Integer.valueOf(demographicNo));
        cIssue.setIssue_id(iss.getId().longValue());
        cIssue.setIssue(iss);
        cIssue.setMajor(false);
        cIssue.setNotes(new HashSet());
        cIssue.setResolved(false);
        String issueType = iss.getRole();
        cIssue.setType(issueType);
        cIssue.setUpdate_date(new Date());
        cIssue.setProgram_id(programId);
        return cIssue;
    }

    /**
     * @param programId is optional, can be null for none.
     */
    protected CaseManagementIssue newIssueToCIssue(CaseManagementEntryFormBean cform, Issue iss, Integer programId) {
        return newIssueToCIssue(this.getDemographicNo(), iss, programId);
    }

    protected Map<Long, CaseManagementIssue> convertIssueListToMap(List<CaseManagementIssue> issueList) {
        Map<Long, CaseManagementIssue> map = new HashMap<Long, CaseManagementIssue>();
        for (Iterator<CaseManagementIssue> iter = issueList.iterator(); iter.hasNext(); ) {
            CaseManagementIssue issue = iter.next();
            map.put(issue.getIssue().getId(), issue);
        }
        return map;
    }

    //TODO: update access model
    public void setCPPMedicalHistory(CaseManagementCPP cpp, String providerNo, List accessRight) {

        if (caseManagementMgr.greaterEqualLevel(3, providerNo)) {
            String mHis = cpp.getMedicalHistory();
            if (mHis != null) {
                mHis = mHis.replaceAll("\r\n", "\n");
                mHis = mHis.replaceAll("\r", "\n");
            }
            List<CaseManagementIssue> allIssues = caseManagementMgr.getIssues(Integer.parseInt(cpp.getDemographic_no()));

            Iterator<CaseManagementIssue> itr = allIssues.iterator();
            while (itr.hasNext()) {
                CaseManagementIssue cis = itr.next();
                String issustring = cis.getIssue().getDescription();
                if (cis.isMajor() && cis.isResolved()) {
                    if (mHis != null && mHis.indexOf(issustring) < 0)
                        mHis = mHis + issustring + ";\n";
                } else {

                    if (mHis != null && mHis.indexOf(issustring) >= 0)
                        mHis = mHis.replaceAll(issustring + ";\n", "");
                }
            }
            if (mHis != null) {
                mHis = mHis.replaceAll("\r\n", "\n");
                mHis = mHis.replaceAll("\r", "\n");
            }
            cpp.setMedicalHistory(mHis);
        }
    }

    private Map<String, Object> mySessionMap;

    @Override
    public void withSession(Map<String, Object> session) {
        this.mySessionMap = session;
    }

    private boolean restoreFromSession() {
        String patient = null;
        if (request.getParameterValues("demographicNo") != null
                || request.getParameterValues("demographic_no") != null) {
            try {
                // Struts can join repeated String values with commas. Identity comes from
                // the raw request, using the same canonicalization as write authorization.
                patient = EncounterPatientContext.requireDemographicNo(request);
            } catch (IllegalArgumentException invalidPatient) {
                response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
                return false;
            }
            demographicNo = patient;
            request.setAttribute("casemgmt_DemoNo", patient);
        }
        if (this.caseNote == null) {
            this.caseNote = new CaseManagementNote();
        }

        if (patient != null) {
            String sessionName = ChartProgramContext.formKey(request, patient);
            HttpSession session = request.getSession(false);
            CaseManagementEntryFormBean sessionFrm = null;
            if (mySessionMap != null) {
                sessionFrm = (CaseManagementEntryFormBean) mySessionMap.get(sessionName);
            } else if (session != null) {
                sessionFrm = (CaseManagementEntryFormBean) session.getAttribute(sessionName);
            }
            if (sessionFrm != null) {
                this.issueCheckList = sessionFrm.getIssueCheckList();
                this.newIssueCheckList = sessionFrm.getNewIssueCheckList();
            }
        }
        return true;
    }

    private CaseManagementNote caseNote;
    private CaseManagementCPP cpp;
    private String demoNo;
    private String noteId;
        private List<CheckBoxBean> issueCheckList;
    private CheckIssueBoxBean[] newIssueCheckList;
    private List newIssueList;
    private String sign;
    private String includeIssue;
    private String method;
    private String showList;
    private String searString;
    private String demographicNo;
    private String providerNo;
    private String programNo;
    private String demoName;
    private String caseNote_note;
    private String caseNote_history;
    private String chain;
    private String appointmentNo;
    private String appointmentDate;
    private String startTime;
    private String billRegion;
    private String apptProvider;
    private String providerview;

    private String observation_date;

    private boolean groupNote;
    private String[] groupNoteClientIds;
    private int groupNoteTotalAnonymous;

    private Integer hourOfEncounterTime;
    private Integer minuteOfEncounterTime;
    private Integer hourOfEncTransportationTime;
    private Integer minuteOfEncTransportationTime;

    private String reloadUrl;

    public String getObservation_date() {
        return this.observation_date;
    }

    @StrutsParameter
    public void setObservation_date(String date) {
        this.observation_date = date;
    }

    public String getCaseNote_history() {
        return caseNote_history;
    }

    @StrutsParameter
    public void setCaseNote_history(String caseNote_history) {
        this.caseNote_history = caseNote_history;
    }

    public String getIncludeIssue() {
        return includeIssue;
    }

    @StrutsParameter
    public void setIncludeIssue(String includeIssue) {
        this.includeIssue = includeIssue;
    }

    @StrutsParameter(depth = 1)
    public List<CheckBoxBean> getIssueCheckList() {
        return issueCheckList;
    }

    @StrutsParameter
    public void setIssueCheckList(List<CheckBoxBean> issueCheckList) {
        // Only set if it's a valid list with persisted objects (not from Struts parameter binding)
        // During parameter binding, Struts creates NEW unpersisted objects which causes errors
        // We read form values directly from request parameters in issueChange() instead
        if (issueCheckList != null && !issueCheckList.isEmpty()) {
            try {
                CheckBoxBean firstItem = issueCheckList.get(0);
                // Check if the first item has a persisted issue (has an ID)
                if (firstItem != null && firstItem.getIssue() != null && firstItem.getIssue().getId() != null) {
                    this.issueCheckList = issueCheckList;
                }
            } catch (IndexOutOfBoundsException | NullPointerException e) {
                // Expected during Struts parameter binding with unpersisted objects
                logger.debug("Ignoring issueCheckList from Struts binding: {}", e.getMessage());
            }
        }
    }

    public String getMethod() {
        return method;
    }

    @StrutsParameter
    public void setMethod(String method) {
        this.method = method;
    }

    @StrutsParameter(depth = 1)
    public CheckIssueBoxBean[] getNewIssueCheckList() {
        return newIssueCheckList;
    }

    @StrutsParameter
    public void setNewIssueCheckList(CheckIssueBoxBean[] newIssueCheckList) {
        this.newIssueCheckList = newIssueCheckList;
    }

    @StrutsParameter(depth = 1)
    public List getNewIssueList() {
        return newIssueList;
    }

    @StrutsParameter
    public void setNewIssueList(List newIssueList) {
        this.newIssueList = newIssueList;
    }

    public String getNoteId() {
        return noteId;
    }

    @StrutsParameter
    public void setNoteId(String noteId) {
        this.noteId = noteId;
    }

    public String getSearString() {
        return searString;
    }

    @StrutsParameter
    public void setSearString(String searString) {
        this.searString = searString;
    }

    public String getShowList() {
        return showList;
    }

    @StrutsParameter
    public void setShowList(String showList) {
        this.showList = showList;
    }

    public String getSign() {
        return sign;
    }

    @StrutsParameter
    public void setSign(String sign) {
        this.sign = sign;
    }

    @StrutsParameter(depth = 1)
    public CaseManagementNote getCaseNote() {
        return caseNote;
    }

    @StrutsParameter
    public void setCaseNote(CaseManagementNote caseNote) {
        this.caseNote = caseNote;
    }

    public String getDemoNo() {
        return demoNo;
    }

    @StrutsParameter
    public void setDemoNo(String demoNo) {
        this.demoNo = demoNo;
    }

    public String getDemographicNo() {
        return demographicNo;
    }

    @StrutsParameter
    public void setDemographicNo(String demographicNo) {
        this.demographicNo = demographicNo;
    }

    public String getDemoName() {
        return demoName;
    }

    @StrutsParameter
    public void setDemoName(String demoName) {
        this.demoName = demoName;
    }

    public String getProviderNo() {
        return providerNo;
    }

    @StrutsParameter
    public void setProviderNo(String providerNo) {
        this.providerNo = providerNo;
    }

    public String getProgramNo() {
        return programNo;
    }

    @StrutsParameter
    public void setProgramNo(String programNo) {
        this.programNo = programNo;
    }


    @StrutsParameter(depth = 1)
    public CaseManagementCPP getCpp() {
        return cpp;
    }

    @StrutsParameter
    public void setCpp(CaseManagementCPP cpp) {
        this.cpp = cpp;
    }

    public String getCaseNote_note() {
        this.caseNote_note = getCaseNote().getNote();
        return caseNote_note;
    }

    @StrutsParameter
    public void setCaseNote_note(String caseNote_note) {

        this.caseNote.setNote(caseNote_note);
        this.caseNote_note = caseNote_note;
    }

    public String getChain() {
        return chain;
    }

    @StrutsParameter
    public void setChain(String chain) {
        this.chain = chain;
    }

    public String getAppointmentNo() {
        return appointmentNo;
    }

    @StrutsParameter
    public void setAppointmentNo(String appointmentNo) {
        this.appointmentNo = appointmentNo;
    }

    public String getAppointmentDate() {
        return this.appointmentDate;
    }

    @StrutsParameter
    public void setAppointmentDate(String appointmentDate) {
        this.appointmentDate = appointmentDate;
    }

    public String getStart_time() {
        return this.startTime;
    }

    @StrutsParameter
    public void setStart_time(String startTime) {
        this.startTime = startTime;
    }

    public String getBillRegion() {
        return this.billRegion;
    }

    @StrutsParameter
    public void setBillRegion(String billRegion) {
        this.billRegion = billRegion;
    }

    public String getApptProvider() {
        return this.apptProvider;
    }

    @StrutsParameter
    public void setApptProvider(String apptProvider) {
        this.apptProvider = apptProvider;
    }

    public String getProviderview() {
        return this.providerview;
    }

    @StrutsParameter
    public void setProviderview(String providerview) {
        this.providerview = providerview;
    }

    public boolean isGroupNote() {
        return groupNote;
    }

    @StrutsParameter
    public void setGroupNote(boolean groupNote) {
        this.groupNote = groupNote;
    }

    public String[] getGroupNoteClientIds() {
        return groupNoteClientIds;
    }

    @StrutsParameter
    public void setGroupNoteClientIds(String[] groupNoteClientIds) {
        this.groupNoteClientIds = groupNoteClientIds;
    }

    public String getStartTime() {
        return startTime;
    }

    @StrutsParameter
    public void setStartTime(String startTime) {
        this.startTime = startTime;
    }

    public int getGroupNoteTotalAnonymous() {
        return groupNoteTotalAnonymous;
    }

    @StrutsParameter
    public void setGroupNoteTotalAnonymous(int groupNoteTotalAnonymous) {
        this.groupNoteTotalAnonymous = groupNoteTotalAnonymous;
    }

    public String getTrimmedNoteText() {
        return StringUtils.trimToNull(this.getCaseNote_note());
    }

    public Integer getHourOfEncounterTime() {
        return hourOfEncounterTime;
    }

    // readNoteTimes validates the raw duration fields together, including repeated blank
    // controls. Binding their String[] to Integer here would fail before that validation.
    public void setHourOfEncounterTime(Integer hourOfEncounterTime) {
        this.hourOfEncounterTime = hourOfEncounterTime;
    }

    public Integer getMinuteOfEncounterTime() {
        return minuteOfEncounterTime;
    }

    public void setMinuteOfEncounterTime(Integer minuteOfEncounterTime) {
        this.minuteOfEncounterTime = minuteOfEncounterTime;
    }

    public Integer getHourOfEncTransportationTime() {
        return hourOfEncTransportationTime;
    }

    public void setHourOfEncTransportationTime(Integer hourOfEncTransportationTime) {
        this.hourOfEncTransportationTime = hourOfEncTransportationTime;
    }

    public Integer getMinuteOfEncTransportationTime() {
        return minuteOfEncTransportationTime;
    }

    public void setMinuteOfEncTransportationTime(Integer minuteOfEncTransportationTime) {
        this.minuteOfEncTransportationTime = minuteOfEncTransportationTime;
    }

    public String getReloadUrl() {
        return reloadUrl;
    }

    @StrutsParameter
    public void setReloadUrl(String reloadUrl) {
        this.reloadUrl = reloadUrl;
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

    // FindSecBugs UNVALIDATED_REDIRECT: this sink redirects only to the fixed case-management list path under the servlet context after RedirectValidationUtils validates the final root-relative URL.
    @SuppressFBWarnings(value = "UNVALIDATED_REDIRECT", justification = "redirect target is a fixed case-management path under the servlet context and is validated with RedirectValidationUtils before sendRedirect")
    private static void sendCaseManagementListRedirect(HttpServletResponse response, String contextPath)
            throws IOException {
        response.sendRedirect(caseManagementListRedirectUrl(contextPath));
    }

    /**
     * Returns a whitelisted Struts result name for the legacy {@code chain} parameter.
     *
     * @param chain raw requested result name
     * @return safe result name, or null when absent or unsafe
     */
    static String sanitizeChainResultName(String chain) {
        String trimmedChain = StringUtils.trimToNull(chain);
        if (trimmedChain == null || !ALLOWED_CHAIN_RESULT_NAMES.contains(trimmedChain)) {
            return null;
        }
        return trimmedChain;
    }

    /**
     * Returns a map of programs and accessible roles for a given provider and demographic.
     * This is an independent copy of the equivalent method formerly in NotePermissions2Action (GPL2-only),
     * mirroring the private copy already present in NotesService (GPL2+).
     */
    private static HashMap<Program, List<Secrole>> getAllProviderAccessibleRolesForDemo(String providerNo, String demoNo) {
        ProgramProviderDAO programProviderDao = (ProgramProviderDAO) SpringUtils.getBean(ProgramProviderDAO.class);
        ProgramAccessDAO programAccessDAO = (ProgramAccessDAO) SpringUtils.getBean(ProgramAccessDAO.class);
        SecroleDao secroleDao = (SecroleDao) SpringUtils.getBean(SecroleDao.class);
        RoleProgramAccessDAO roleProgramAccessDao = (RoleProgramAccessDAO) SpringUtils.getBean(RoleProgramAccessDAO.class);
        AdmissionDao admissionDao = (AdmissionDao) SpringUtils.getBean(AdmissionDao.class);

        HashMap<Program, List<Secrole>> visibleRoles = new HashMap<Program, List<Secrole>>();

        @SuppressWarnings("unchecked")
        List<ProgramProvider> programProviderList = programProviderDao.getProgramProvidersByProvider(providerNo);

        List<Integer> demoPrograms = new ArrayList<Integer>();
        for (Admission a : admissionDao.getCurrentAdmissions(Integer.parseInt(demoNo))) {
            demoPrograms.add(a.getProgramId());
        }

        for (ProgramProvider provider : programProviderList) {
            if (!demoPrograms.contains(provider.getProgram().getId()))
                continue;

            if (!visibleRoles.containsKey(provider.getProgram())) {
                visibleRoles.put(provider.getProgram(), new ArrayList<Secrole>());
            }

            List<Secrole> roleList = visibleRoles.get(provider.getProgram());
            if (!roleList.contains(provider.getRole())) {
                roleList.add(provider.getRole());

                // This role definitely has access to these permissions -> get role names and add to list
                List<DefaultRoleAccess> defaultAccess = roleProgramAccessDao.getDefaultSpecificAccessRightByRole(provider.getRoleId(), "read%notes");
                for (DefaultRoleAccess access : defaultAccess) {
                    String roleName = access.getAccess_type().getName().substring(5, access.getAccess_type().getName().length() - 6);
                    Secrole role = secroleDao.getRoleByName(roleName);
                    if (!roleList.contains(role))
                        roleList.add(role);
                }

                // This role also has access to these permissions -> add them to the list as well
                List<ProgramAccess> programAccess = programAccessDAO.getProgramAccessListByType(provider.getProgramId(), "read%notes");
                for (ProgramAccess access : programAccess) {
                    if (access.getRoles().contains(provider.getRole())) {
                        String roleName = access.getAccessType().getName().substring(5, access.getAccessType().getName().length() - 6);
                        Secrole role = secroleDao.getRoleByName(roleName);
                        if (!roleList.contains(role))
                            roleList.add(role);
                    }
                }
            }
        }

        return visibleRoles;
    }

}
