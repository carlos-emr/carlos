/**
 * Copyright (c) 2014-2015. KAI Innovations Inc. All Rights Reserved.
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
 */

package io.github.carlos_emr.carlos.prescript.pageUtil;

import io.github.carlos_emr.CarlosProperties;

import io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext;
import io.github.carlos_emr.carlos.casemgmt.web.formbeans.CaseManagementEntryFormBean;

import io.github.carlos_emr.carlos.prescript.gate.RxRequestedPatientAccess;

import io.github.carlos_emr.carlos.PMmodule.service.ProgramManager;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import io.github.carlos_emr.carlos.casemgmt.service.StaleNoteRevisionException;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.commn.dao.CaseManagementTmpSaveDao;
import io.github.carlos_emr.carlos.commn.model.CaseManagementTmpSave;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import io.github.carlos_emr.carlos.encounter.data.EctProgram;

import java.text.SimpleDateFormat;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;
import java.util.Date;
import java.util.List;
import java.util.Objects;

import java.util.Locale;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

@PageController
public class RxWriteToEncounterController extends PageSupport {
    private final SecurityInfoManager securityInfoManager;

    private RxSessionBean rxSessionBean = null;
    private final CaseManagementManager caseManagementMgr;
    private final CaseManagementTmpSaveDao caseManagementTmpSaveDao;
    private final ProgramManager programManager;

    public RxWriteToEncounterController(SecurityInfoManager securityInfoManager,
            CaseManagementManager caseManagementMgr,
            @Qualifier("caseManagementTmpSaveDao") CaseManagementTmpSaveDao caseManagementTmpSaveDao,
            ProgramManager programManager) {
        this.securityInfoManager = securityInfoManager;
        this.caseManagementMgr = caseManagementMgr;
        this.caseManagementTmpSaveDao = caseManagementTmpSaveDao;
        this.programManager = programManager;
    }


    /**
     * Appends prescription text to the originating patient's encounter.
     *
     * <p>After the session and prescription-write privilege check, known pre-write
     * rejection returns HTTP 405 (non-POST), 403 (chart write access denied), or 409
     * (missing or changed Rx patient context, or an unsafe/stale draft reference), with
     * {@code X-Carlos-Encounter-Write: not-written}.
     * Successful completion sets that header to {@code written}. Exceptions after
     * persistence may mean the write committed: absence of the header is never
     * proof that retrying is safe.</p>
     *
     * @return {@link #NONE}, since this action owns the HTTP response
     * @throws SecurityException if the session or required prescription write privilege is absent
     * @throws IOException if request/response processing fails
     * @throws ServletException if servlet processing fails
     */
    @RequestMapping(path = {"/carlosrx/WriteToEncounter", "/rx/WriteToEncounter"},
            method = {RequestMethod.GET, RequestMethod.POST})
    public String execute(HttpServletRequest request, HttpServletResponse response)
            throws IOException, ServletException {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        checkPrivilege(loggedInInfo, "w");
        if (!"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST");
            return rejectBeforeWrite(response, HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        }

        HttpSession session = request.getSession(false);
        // Writes clinical text to a chart: only the bean of the patient the request explicitly names,
        // never the active-patient fallback (#3875). ViewScript2.jsp posts demographicNo.
        rxSessionBean = session == null ? null : RxSessionBeanResolver.resolveForWrite(request);
        if (rxSessionBean == null) {
            return rejectBeforeWrite(response, HttpServletResponse.SC_CONFLICT);
        }
        String demographicNo = String.valueOf(rxSessionBean.getDemographicNo());
        // Bind the append to the originating prescription window. Another tab may
        // have changed RxSessionBean since this window rendered or queued its fax.
        if (rxSessionBean.getDemographicNo() <= 0
                || !demographicNo.equals(request.getParameter("expectedDemographicNo"))) {
            return rejectBeforeWrite(response, HttpServletResponse.SC_CONFLICT);
        }
        // Patient-level _rx write AND access to this patient's record (the shared Rx write check).
        RxRequestedPatientAccess.requirePatient(securityInfoManager, loggedInInfo,
                rxSessionBean.getDemographicNo(), "_rx", SecurityInfoManager.WRITE);
        String programNo = ChartProgramContext.resolve(request);
        if (programNo == null) {
            programNo = new EctProgram(session).getProgram(loggedInInfo.getLoggedInProviderNo());
            ChartProgramContext.remember(request, programNo);
        }


        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_eChart", "w", demographicNo)
                || !securityInfoManager.hasPrivilege(loggedInInfo, "_casemgmt.notes", "w", demographicNo)
                || caseManagementMgr.hasAccessRight("note-read-only", "access",
                    loggedInInfo.getLoggedInProviderNo(), demographicNo, programNo)) {
            return rejectBeforeWrite(response, HttpServletResponse.SC_FORBIDDEN);
        }
        // Program 0 is shared by every clinic window. Only an entry without an
        // editor (e.g. Master Record) should rank this provider's drafts by date.
        CaseManagementEntryFormBean editor = "0".equals(programNo) && request.getParameter(ChartProgramContext.PARAMETER) != null
                ? (CaseManagementEntryFormBean) session.getAttribute(ChartProgramContext.formKey(request, demographicNo))
                : null;
        CaseManagementNote opened = null;
        CaseManagementTmpSave tmpSave;
        if (editor == null) {
            tmpSave = caseManagementMgr.getTmpSave(loggedInInfo.getLoggedInProviderNo(), demographicNo, programNo);
            // Text typed for an older version of a note cannot be saved there any more. The chart keeps it
            // for copying, so the prescription goes where it goes when there is no draft.
            if (caseManagementMgr.getNewerRevision(tmpSave) != null) tmpSave = null;
        } else {
            Integer selected;
            synchronized (editor) {
                opened = editor.getCaseNote();
                selected = editor.selectedDraftId();
            }
            tmpSave = selected == null ? null : caseManagementTmpSaveDao.find(selected.intValue());
            if (selected != null && (tmpSave == null
                    || !loggedInInfo.getLoggedInProviderNo().equals(tmpSave.getProviderNo())
                    || !Integer.valueOf(demographicNo).equals(tmpSave.getDemographicNo())
                    || Objects.requireNonNullElse(tmpSave.getNoteId(), 0) != selectedNoteId(opened))) {
                return rejectBeforeWrite(response, HttpServletResponse.SC_CONFLICT);
            }
        }
        Integer capturedDraftId = tmpSave == null ? null : tmpSave.getId();
        if (tmpSave != null && (capturedDraftId == null || capturedDraftId <= 0)) {
            return rejectBeforeWrite(response, HttpServletResponse.SC_CONFLICT);
        }
        CaseManagementNote saved;
        Date today = new Date();
        if (tmpSave != null) {
            // Persist clinical text, not a JavaScript string literal. Apply output
            // encoding at the rendering boundary, as for the non-draft paths below.
            String noteBody = generateNote(loggedInInfo, request.getParameter("body"), false);

            if (tmpSave.getNoteId() != null && tmpSave.getNoteId() > 0) {
                CaseManagementNote note = caseManagementMgr.getNote(String.valueOf(tmpSave.getNoteId()));
                // A draft is keyed to the requested patient, but a legacy or forged note_id
                // may reference a different record. Never append to that record or consume
                // the draft. Explicitly selected shared notes can retain their own program.
                if (note == null || !demographicNo.equals(note.getDemographic_no())
                        || !mayAppendDirectly(note, loggedInInfo.getLoggedInProviderNo())) {
                    return rejectBeforeWrite(response, HttpServletResponse.SC_CONFLICT);
                }
                if (requiresNoteVisibility(programNo) && caseManagementMgr.filterNotes(loggedInInfo,
                        loggedInInfo.getLoggedInProviderNo(), List.of(note), programNo).isEmpty()) {
                    return rejectBeforeWrite(response, HttpServletResponse.SC_FORBIDDEN);
                }
                // A draft cannot replace clinical text saved after it was captured. Leave both
                // versions intact for the editor's normal revision/conflict workflow.
                if (note.getUpdate_date() == null || tmpSave.getUpdateDate() == null
                        || note.getUpdate_date().after(tmpSave.getUpdateDate())) {
                    return rejectBeforeWrite(response, HttpServletResponse.SC_CONFLICT);
                }
                saved = appendRevision(caseManagementMgr, note, tmpSave.getNote() + "\n" + noteBody, today);
            } else {
                saved = createAndSaveNewNote(loggedInInfo, demographicNo, programNo, caseManagementMgr, today, tmpSave.getNote() + "\n" + noteBody, request.getParameter("sign"));
            }
        } else {
            CaseManagementNote note = editor == null
                    ? getLastSaved(request, demographicNo, loggedInInfo.getLoggedInProviderNo(), caseManagementMgr)
                    : selectedNote(opened, caseManagementMgr);
            if (note != null && demographicNo.equals(note.getDemographic_no())
                    && mayAppendDirectly(note, loggedInInfo.getLoggedInProviderNo())
                    && (!requiresNoteVisibility(programNo) || !caseManagementMgr.filterNotes(loggedInInfo,
                        loggedInInfo.getLoggedInProviderNo(), List.of(note), programNo).isEmpty())) {
                String noteBody = generateNote(loggedInInfo, request.getParameter("body"), false);
                saved = appendRevision(caseManagementMgr, note, note.getNote() + "\n" + noteBody, today);
            } else {
                // Legacy automatic selection omits facility filtering and may return a hidden
                // or protected note. Prescribing still
                // works by adding a fresh note owned by this provider in this chart program.
                String noteBody = generateNote(loggedInInfo, request.getParameter("body"), true);
                saved = createAndSaveNewNote(loggedInInfo, demographicNo, programNo, caseManagementMgr, today, noteBody, request.getParameter("sign"));
            }
        }
        if (saved == null) return rejectBeforeWrite(response, HttpServletResponse.SC_CONFLICT);
        // The popup can stay open for another paste without reloading the chart.
        // Advance only the editor that supplied this selection, even for a signed note.
        if (editor != null) editor.advanceIfSelected(opened, capturedDraftId, saved);
        if (capturedDraftId != null) caseManagementTmpSaveDao.removeCaptured(capturedDraftId);
        if (saved.getId() != null && !saved.isSigned()) {
            response.setHeader("X-Carlos-Encounter-Note-Id", saved.getId().toString());
        }
        // Never emit this for an exception after persistence: the append may
        // already have committed, so the client must not blindly repeat it.
        response.setHeader("X-Carlos-Encounter-Write", "written");
        return NONE;
    }

    private String rejectBeforeWrite(HttpServletResponse response, int status) {
        response.setHeader("X-Carlos-Encounter-Write", "not-written");
        response.setStatus(status);
        return NONE;
    }

    private static long selectedNoteId(CaseManagementNote selected) {
        return selected == null ? 0 : Math.max(0L, Objects.requireNonNullElse(selected.getId(), 0L));
    }

    private static CaseManagementNote selectedNote(CaseManagementNote opened, CaseManagementManager manager) {
        long id = selectedNoteId(opened);
        return id == 0 ? null : manager.getNote(Long.toString(id));
    }

    private static boolean requiresNoteVisibility(String programNo) {
        return !"0".equals(programNo) || CarlosProperties.getInstance().isFacilityFilteringEnabled();
    }

    /** Direct Rx append cannot perform the explicit editor's signed-note amendment workflow. */
    private static boolean mayAppendDirectly(CaseManagementNote note, String providerNo) {
        return providerNo.equals(note.getProviderNo()) && !note.isSigned()
                && !note.isLocked() && !note.isArchived();
    }

    /** Saves a detached submission through the note chain's transactional optimistic-lock check. */
    private CaseManagementNote appendRevision(CaseManagementManager manager, CaseManagementNote source, String text, Date updated) {
        CaseManagementNote revision = source.copyForRevision();
        revision.setId(source.getId());
        revision.setNote(text);
        revision.setUpdate_date(updated);
        int previousRevision;
        try {
            previousRevision = Integer.parseInt(source.getRevision());
        } catch (NumberFormatException legacyRevision) {
            previousRevision = 0;
        }
        revision.setRevision(String.valueOf(previousRevision + 1));
        String previousHistory = source.getHistory();
        if (previousHistory == null || previousHistory.isEmpty()) previousHistory = source.getNote();
        revision.setHistory(text + "\n   ----------------History Record----------------   " + previousHistory);
        try {
            return Objects.requireNonNull(manager.saveNoteRevisionSimple(revision));
        } catch (RuntimeException failure) {
            if (!StaleNoteRevisionException.isConflict(failure)) throw failure;
            return null;
        }
    }

    private String generateNote(LoggedInInfo loggedInInfo, String noteBody, boolean addDateString) {

        SimpleDateFormat df = new SimpleDateFormat("dd-MMM-yyyy", Locale.getDefault());
        String formattedDate = df.format(new Date());

        String dateString = "[" + formattedDate + " .:Rx]\n\n";
        String note = addDateString ? dateString : "";
        note += noteBody;
        return note;
    }

    private void checkPrivilege(LoggedInInfo loggedInInfo, String privilege) {
        if (loggedInInfo == null || !securityInfoManager.hasPrivilege(loggedInInfo, "_rx", privilege, null)) {
            throw new SecurityException("missing required sec object (_rx)");
        }
    }

    public CaseManagementNote getLastSaved(HttpServletRequest request, String demono, String providerNo, CaseManagementManager caseManagementMgr) {
        String programId = ChartProgramContext.resolve(request);
        return caseManagementMgr.getLastSaved(programId, demono, providerNo);
    }

    private CaseManagementNote createAndSaveNewNote(LoggedInInfo loggedInInfo, String demographicNo, String programNo, CaseManagementManager caseManagementMgr, Date today, String noteBody, String signNote) {
        CaseManagementNote note;
        note = new CaseManagementNote();
        note.setObservation_date(today);
        note.setCreate_date(today);
        note.setDemographic_no(demographicNo);
        note.setProvider(loggedInInfo.getLoggedInProvider());
        note.setProviderNo(loggedInInfo.getLoggedInProviderNo());
        note.setSigned(false);
        note.setSigning_provider_no("");
        if ("sign".equals(signNote)) {
            note.setSigned(true);
            note.setSigning_provider_no(loggedInInfo.getLoggedInProviderNo());
        }
        note.setProgram_no(programNo);
        note.setNote(noteBody);
        note.setIncludeissue(false);
        String role = "0";
        if (!"0".equals(programNo)) {
            try {
                role = String.valueOf(programManager.getProgramProvider(note.getProviderNo(), programNo).getRole().getId());
            } catch (Exception _) {
                role = "0";
            }
        }
        note.setReporter_caisi_role(role);
        note.setReporter_program_team("0");
        note.setLocked(false);
        note.setHistory(noteBody);
        note.setUpdate_date(today);
        caseManagementMgr.saveNoteSimple(note);
        return note;
    }

}
