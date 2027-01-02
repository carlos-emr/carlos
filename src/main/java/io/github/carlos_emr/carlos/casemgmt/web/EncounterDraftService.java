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

import java.util.List;
import java.util.Objects;
import java.util.function.Predicate;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.casemgmt.web.formbeans.CaseManagementEntryFormBean;
import io.github.carlos_emr.carlos.commn.dao.CasemgmtNoteLockDao;
import io.github.carlos_emr.carlos.commn.model.CasemgmtNoteLock;
import io.github.carlos_emr.carlos.encounter.pageUtil.EncounterPatientContext;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.security.NoteLockSessionHandoff;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;

/**
 * Who may store an encounter draft, and the note lock an open editor needs for it: for the chart's note editor and
 * for the measurement groups that save their readings into the open note. The lease rules are {@link NoteLockLease}'s.
 */
@Service
public class EncounterDraftService {
    /** Answers the ID of the stored draft to the editor. */
    public static final String DRAFT_ID_HEADER = "X-Carlos-Encounter-Draft-Id";
    private static final Logger logger = MiscUtils.getLogger();

    private final SecurityInfoManager securityInfoManager;
    private final CaseManagementManager caseManagementMgr;
    private final CasemgmtNoteLockDao casemgmtNoteLockDao;
    private final NoteLockLeaseService noteLockLeaseService;
    private final TransactionTemplate transactionTemplate;

    /**
     * Creates the encounter draft service.
     *
     * @param securityInfoManager SecurityInfoManager privilege and patient record checks
     * @param caseManagementMgr CaseManagementManager clinical note and draft persistence
     * @param casemgmtNoteLockDao CasemgmtNoteLockDao lock lookup and session handoff DAO
     * @param noteLockLeaseService NoteLockLeaseService transactional lock acquisition and renewal
     * @param transactionManager PlatformTransactionManager transaction manager for atomic first-history writes
     */
    public EncounterDraftService(SecurityInfoManager securityInfoManager, CaseManagementManager caseManagementMgr,
            CasemgmtNoteLockDao casemgmtNoteLockDao, NoteLockLeaseService noteLockLeaseService,
            PlatformTransactionManager transactionManager) {
        this.securityInfoManager = securityInfoManager;
        this.caseManagementMgr = caseManagementMgr;
        this.casemgmtNoteLockDao = casemgmtNoteLockDao;
        this.noteLockLeaseService = noteLockLeaseService;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
    }

    /**
     * Authorizes a draft of the open note, takes the editor's note lock and returns what stores the text.
     *
     * <p>The chart editor's autosave uses it, and an encounter measurement group, which invokes the writer inside
     * the same transaction as the readings. A refusal sets the response status and must abort that transaction.</p>
     *
     * @return the writer, or null after a refusal; the writer returns false after one of its own
     */
    public Predicate<String> authorizedDraftWriter(HttpServletRequest request, HttpServletResponse response) {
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
        if (!requireProgramNoteWriteAccess(response, loggedInInfo, demographicNo, programId)) return null;
        String noteId = request.getParameter("note_id");

        if (request.getParameter("note") == null) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return null;
        }

        // Attach the committed row to this editor only. Another window (or even a
        // note switch while saving) must not inherit this draft for an Rx paste.
        CaseManagementEntryFormBean editor = (CaseManagementEntryFormBean) request.getSession()
                .getAttribute(ChartProgramContext.formKey(request, demographicNo));
        Integer reference = authorizedAutosaveNoteReference(request, response, loggedInInfo, demographicNo, programId, noteId);
        if (reference == null) return null;

        CasemgmtNoteLock lock = editingNoteLock(request, response, demographicNo, reference, true);
        if (lock == null) return null;

        EncounterEditorDraft editorDraft = EncounterEditorDraft.of(request, demographicNo);
        return text -> {
            Integer savedDraft = editorDraft.replace(request.getParameter("encounterDraftId"), openedDraftId -> openedDraftId == null
                    ? caseManagementMgr.replaceTmpSaveWithOwnedLock(lock, programId, noteId, text)
                    : caseManagementMgr.replaceTmpSaveWithOwnedLock(lock, programId, noteId, text, openedDraftId));
            if (savedDraft != null) {
                // A measurement group can still be undone; its draft would then not exist.
                EncounterEditorDraft.afterCommit(() -> {
                    if (editor != null) editor.trackDraft(savedDraft);
                    response.setHeader(DRAFT_ID_HEADER, savedDraft.toString());
                });
                return true;
            }
            if (matchesAutosaveSelection(request, demographicNo, reference, null)) {
                response.setHeader("X-Carlos-Note-Lock-Lost", "true");
            }
            response.setStatus(HttpServletResponse.SC_CONFLICT);
            return false;
        };
    }

    /** A draft may refer only to this chart's authorized, selected note; a new note uses zero. */
    private Integer authorizedAutosaveNoteReference(HttpServletRequest request, HttpServletResponse response, LoggedInInfo login,
            String patient, String program, String rawId) {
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
        if (!matchesAutosaveSelection(request, patient, selectedId, selected)) {
            response.setStatus(HttpServletResponse.SC_CONFLICT);
            return null;
        }
        return selectedId;
    }

    boolean canReadAutosaveNote(LoggedInInfo login, String patient, String program, CaseManagementNote note) {
        return note != null && patient.equals(note.getDemographic_no())
                && !caseManagementMgr.filterNotes(login, login.getLoggedInProviderNo(), List.of(note), program).isEmpty();
    }

    private static boolean matchesAutosaveSelection(HttpServletRequest request, String patient, long reference,
            CaseManagementNote selected) {
        CaseManagementEntryFormBean form = (CaseManagementEntryFormBean) request.getSession()
                .getAttribute(ChartProgramContext.formKey(request, patient));
        if (form == null) return true;
        CaseManagementNote current = form.getCaseNote();
        long expected = current == null || current.getId() == null ? 0 : Math.max(0, current.getId());
        return expected == reference && (selected == null
                || Objects.equals(current.getProgram_no(), selected.getProgram_no()));
    }

    /** Program read-only rights constrain module write grants in every note editor. */
    boolean requireProgramNoteWriteAccess(HttpServletResponse response, LoggedInInfo login, String patient,
            String program) {
        if (caseManagementMgr.hasAccessRight("note-read-only", "access",
                login.getLoggedInProviderNo(), patient, program)) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            return false;
        }
        return true;
    }

    /** A note saved before histories were kept: its own text becomes its first history. */
    void storeFirstHistory(CaseManagementNote note) {
        transactionTemplate.executeWithoutResult(status -> {
            note.setHistory(note.getNote());
            caseManagementMgr.saveNoteSimple(note);
            caseManagementMgr.addNewNoteLink(note.getId());
        });
    }

    /** {@link #ownedNoteLock} for a request that changes the note, which an editor opened by a plain link starts with. */
    CasemgmtNoteLock editingNoteLock(HttpServletRequest request, HttpServletResponse response, String patient,
            long selectedId, boolean autosave) {
        if (!takeLockOnFirstEdit(request, response, patient, selectedId)) return null;
        return ownedNoteLock(request, response, patient, selectedId, autosave);
    }

    /**
     * Locks the note of an editor that was opened by a plain link, and stores the note's first history,
     * now that the note is being changed. A note that another editor holds, or that has been saved again
     * since it was opened, is left alone: the caller then finds no lock of this editor and refuses the
     * change, as for any lost lock.
     *
     * @return false after answering a conflict that is worth trying again, because the lock could not be read
     */
    boolean takeLockOnFirstEdit(HttpServletRequest request, HttpServletResponse response, String patient,
            long selectedId) {
        HttpSession session = request.getSession();
        CaseManagementEntryFormBean form = (CaseManagementEntryFormBean) session.getAttribute( // NOSONAR javabugs:S2259 - getSession() never returns null
                ChartProgramContext.formKey(request, patient));
        if (selectedId <= 0 || form == null || !form.isLockPending()) return true;
        CaseManagementNote opened = form.getCaseNote();
        if (opened == null || !Long.valueOf(selectedId).equals(opened.getId())) return true;
        try {
            CaseManagementNote newest = StringUtils.isBlank(opened.getUuid()) ? null
                    : caseManagementMgr.getMostRecentNote(opened.getUuid());
            if (newest != null && !Objects.equals(newest.getId(), opened.getId())) return true;
            CasemgmtNoteLock lock = noteLockLeaseService.acquire(selectedId, Integer.valueOf(patient),
                    requireLoggedInInfo(request).getLoggedInProviderNo(), request.getRemoteAddr(), session.getId(),
                    System.currentTimeMillis(), NoteLockLease.timeoutMillis());
            if (lock.isLocked() || !session.getId().equals(lock.getSessionId())) return true;
            // The stored row, not the form's copy, which a draft save may already have given the typed text.
            CaseManagementNote stored = caseManagementMgr.getNote(String.valueOf(selectedId));
            if (stored != null && StringUtils.isEmpty(stored.getHistory())) storeFirstHistory(stored);
            storeCachedNoteLock(session, "casemgmtNoteLock" + patient, lock);
            form.setLockPending(false);
            return true;
        } catch (RuntimeException failed) {
            logger.warn("Note lock could not be taken for an edit ({})", failed.getClass().getSimpleName());
            response.setStatus(HttpServletResponse.SC_CONFLICT);
            return false;
        }
    }

    /** Resolves this editor's persisted lock without replacing another window's patient cache. */
    CasemgmtNoteLock ownedNoteLock(HttpServletRequest request, HttpServletResponse response, String patient,
            long selectedId, boolean autosave) {
        String sessionId = request.getSession().getId();
        String provider = requireLoggedInInfo(request).getLoggedInProviderNo();
        CasemgmtNoteLock cached = (CasemgmtNoteLock) request.getSession().getAttribute("casemgmtNoteLock" + patient); // nosemgrep: tainted-session-from-http-request, tainted-session-from-http-request-deepsemgrep -- authorized patient's cached lock
        try {
            // A credential change may have rotated this session's identifier and failed to move its
            // locks. Retry that move first; while it is still pending, the lease is not known to be
            // lost, so answer an unmarked conflict and let the editor retry.
            if (!NoteLockSessionHandoff.resumePending(casemgmtNoteLockDao, request.getSession())) {
                response.setStatus(HttpServletResponse.SC_CONFLICT);
                return null;
            }
            // A request that proves this editor holds its lock is also proof that the editor is
            // open, so each one renews the lease; a renewal that finds the row gone to another
            // editor at that moment is a lost lock like any other.
            long now = System.currentTimeMillis();
            if (cached != null && cached.getNoteId() != null && Math.max(0L, cached.getNoteId()) == selectedId) {
                CasemgmtNoteLock stored = casemgmtNoteLockDao.find(cached.getId());
                // The row holds the lock; the cached copy only names it. "Continue in this window"
                // moves the lock (updateNoteLock) while the chart opens the note (edit) in a second
                // request. An edit that read the row just before the move can store its copy, which
                // still names the window the lock came from, just after the move stored its own. The
                // row is then this session's and the copy is stale: believe the row and correct the copy.
                if (ownsNoteLock(stored, patient, selectedId, provider, sessionId)
                        && noteLockLeaseService.renew(stored, now)) {
                    if (!ownsNoteLock(cached, patient, selectedId, provider, sessionId)) {
                        replaceCachedNoteLockIfCurrent(request.getSession(), "casemgmtNoteLock" + patient,
                                cached, stored);
                    }
                    return stored;
                }
            } else {
                // A separate program's editor has a separate form but shares the patient
                // lock cache. Its own database lock remains usable by this same session.
                for (CasemgmtNoteLock stored : casemgmtNoteLockDao.findBySession(sessionId)) {
                    if (ownsNoteLock(stored, patient, selectedId, provider, sessionId)
                            && noteLockLeaseService.renew(stored, now)) return stored;
                }
            }
            if (!autosave || matchesAutosaveSelection(request, patient, selectedId, null)) {
                response.setHeader("X-Carlos-Note-Lock-Lost", "true");
            }
        } catch (RuntimeException failedLockRead) {
            logger.warn("Note lock validation failed ({})", failedLockRead.getClass().getSimpleName());
        }
        response.setStatus(HttpServletResponse.SC_CONFLICT);
        return null;
    }

    private static boolean ownsNoteLock(CasemgmtNoteLock lock, String patient, long noteId,
                                        String provider, String sessionId) {
        return lock != null && lock.getNoteId() != null && Math.max(0L, lock.getNoteId()) == noteId
                && patient.equals(String.valueOf(lock.getDemographicNo()))
                && Objects.equals(provider, lock.getProviderNo()) && Objects.equals(sessionId, lock.getSessionId());
    }

    /** Coordinates cache installation with conditional removal, without holding database locks. */
    static void storeCachedNoteLock(HttpSession session, String key, CasemgmtNoteLock lock) {
        synchronized (org.springframework.web.util.WebUtils.getSessionMutex(session)) {
            session.setAttribute(key, lock); // nosemgrep: tainted-session-from-http-request, tainted-session-from-http-request-deepsemgrep -- server-owned note lock under its authenticated patient cache key
        }
    }

    /** Puts the row in place of a stale cached copy of it, unless a newer editor has replaced that copy. */
    static void replaceCachedNoteLockIfCurrent(HttpSession session, String key, CasemgmtNoteLock stale,
                                                       CasemgmtNoteLock row) {
        synchronized (org.springframework.web.util.WebUtils.getSessionMutex(session)) {
            if (session.getAttribute(key) == stale) { // nosemgrep: tainted-session-from-http-request, tainted-session-from-http-request-deepsemgrep -- server-owned cache key checked against exact captured lock object
                session.setAttribute(key, row); // nosemgrep: tainted-session-from-http-request, tainted-session-from-http-request-deepsemgrep -- the database row of the lock this session holds, under its authenticated patient cache key
            }
        }
    }

    private static LoggedInInfo requireLoggedInInfo(HttpServletRequest request) {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (loggedInInfo == null) {
            throw new SecurityException("missing required sec object (_demographic)");
        }
        return loggedInInfo;
    }
}
