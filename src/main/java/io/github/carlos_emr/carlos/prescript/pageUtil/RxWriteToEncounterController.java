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

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.casemgmt.service.StaleNoteRevisionException;
import io.github.carlos_emr.carlos.casemgmt.web.formbeans.CaseManagementEntryFormBean;
import io.github.carlos_emr.carlos.encounter.data.EctProgram;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.prescript.gate.RxRequestedPatientAccess;
import io.github.carlos_emr.carlos.prescript.service.RxEncounterNoteResolver;
import io.github.carlos_emr.carlos.prescript.service.RxEncounterNoteService;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

/**
 * Appends the text of a prescription to the encounter of its patient.
 *
 * <p>The header {@code X-Carlos-Encounter-Write} tells the page what happened: {@code written}, or {@code not-written}
 * with 403 (no right to write in the chart) or 409 (another patient, or a note or a draft that has changed). Without the
 * header the page must not send the text again: a failure during the commit does not tell whether it was stored.</p>
 */
@Controller
public class RxWriteToEncounterController {

    private static final String OUTCOME = "X-Carlos-Encounter-Write";

    private final SecurityInfoManager securityInfoManager;
    private final CaseManagementManager charts;
    private final RxEncounterNoteResolver targets;
    private final RxEncounterNoteService notes;

    public RxWriteToEncounterController(SecurityInfoManager securityInfoManager, CaseManagementManager charts,
            RxEncounterNoteResolver targets, RxEncounterNoteService notes) {
        this.securityInfoManager = securityInfoManager;
        this.charts = charts;
        this.targets = targets;
        this.notes = notes;
    }

    /**
     * @param shownPatient the patient of the window that sends the text; another window can have opened another one
     * @param sign         {@code sign} if a new note is to be signed
     */
    @PostMapping({"/carlosrx/WriteToEncounter", "/rx/WriteToEncounter"})
    @RequiresPrivilege(value = "_rx", level = SecurityInfoManager.WRITE)
    public void append(@RequestParam(name = "expectedDemographicNo", required = false) String shownPatient,
            @RequestParam String body, @RequestParam(required = false) String sign, LoggedInInfo user,
            HttpServletRequest request, HttpServletResponse response) {
        String patient = requirePatient(shownPatient, user, request);
        String program = program(user, request);
        requireWritableChart(user, patient, program);

        CaseManagementEntryFormBean editor = openEditor(request, patient, program);
        CaseManagementEntryFormBean.Selection shown = editor == null ? null : editor.selection();
        RxEncounterNoteResolver.Target target = targets.resolve(user, patient, program, shown);
        CaseManagementNote saved = store(target, new RxEncounterNoteService.Text(patient, program, body,
                "sign".equals(sign)), user);
        // The window can stay open for another prescription. Only the editor that named this note goes on with it.
        if (editor != null) {
            editor.advanceIfSelected(shown.note(), target.draftId(), saved);
        }
        if (saved.getId() != null && !saved.isSigned()) {
            response.setHeader("X-Carlos-Encounter-Note-Id", saved.getId().toString());
        }
        response.setHeader(OUTCOME, "written");
    }

    /** The text goes only to the patient whom the request names, never to the one who is open in another window (#3875). */
    private String requirePatient(String shownPatient, LoggedInInfo user, HttpServletRequest request) {
        RxSessionBean bean = RxSessionBeanResolver.resolveForWrite(request);
        if (bean == null || bean.getDemographicNo() <= 0
                || !String.valueOf(bean.getDemographicNo()).equals(shownPatient)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT);
        }
        RxRequestedPatientAccess.requirePatient(securityInfoManager, user, bean.getDemographicNo(), "_rx",
                SecurityInfoManager.WRITE);
        return shownPatient;
    }

    /** The program of the chart that opened the prescription, otherwise the one in which the user works. */
    private static String program(LoggedInInfo user, HttpServletRequest request) {
        String program = ChartProgramContext.resolve(request);
        if (program == null) {
            program = new EctProgram(request.getSession()).getProgram(user.getLoggedInProviderNo());
            ChartProgramContext.remember(request, program);
        }
        return program;
    }

    private void requireWritableChart(LoggedInInfo user, String patient, String program) {
        if (!securityInfoManager.hasPrivilege(user, "_eChart", SecurityInfoManager.WRITE, patient)
                || !securityInfoManager.hasPrivilege(user, "_casemgmt.notes", SecurityInfoManager.WRITE, patient)
                || charts.hasAccessRight("note-read-only", "access", user.getLoggedInProviderNo(), patient, program)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
    }

    /**
     * Program 0 is shared by all windows of a clinic, so the editor says which note is meant. Without an editor, for
     * example from the master record, the newest draft of the user counts.
     */
    private static CaseManagementEntryFormBean openEditor(HttpServletRequest request, String patient, String program) {
        return "0".equals(program) && request.getParameter(ChartProgramContext.PARAMETER) != null
                ? (CaseManagementEntryFormBean) request.getSession()
                        .getAttribute(ChartProgramContext.formKey(request, patient))
                : null;
    }

    private CaseManagementNote store(RxEncounterNoteResolver.Target target, RxEncounterNoteService.Text text,
            LoggedInInfo user) {
        try {
            return notes.append(target, text, user);
        } catch (RuntimeException failure) {
            // Somebody else has saved the note meanwhile. The transaction has stored nothing.
            if (StaleNoteRevisionException.isConflict(failure)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT);
            }
            throw failure;
        }
    }

    @ExceptionHandler
    public void refuse(ResponseStatusException refusal, HttpServletResponse response) {
        response.setHeader(OUTCOME, "not-written");
        response.setStatus(refusal.getStatusCode().value());
    }
}
