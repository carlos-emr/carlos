/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
import io.github.carlos_emr.carlos.carlosrx.RxProfileUpdate;
import io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext;
import io.github.carlos_emr.carlos.encounter.data.EctProgram;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.RxSourceVersionValidator;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.prescript.gate.RxRequestedPatientAccess;
import io.github.carlos_emr.carlos.prescript.service.RxSavedDrugService;
import io.github.carlos_emr.carlos.utility.DatabaseWriteConflict;
import io.github.carlos_emr.carlos.utility.JsonResponseWriter;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;

import org.apache.logging.log4j.Logger;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.server.ResponseStatusException;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;
import java.util.Map;
import java.util.Set;

/**
 * Changes of a drug that is saved in the chart, from the list of the medications.
 *
 * @since 2026-12-31
 */
@Controller
public class RxSavedDrugController {

    private static final Logger logger = MiscUtils.getLogger();

    private final SecurityInfoManager securityInfoManager;
    private final RxSavedDrugService drugs;

    RxSavedDrugController(SecurityInfoManager securityInfoManager, RxSavedDrugService drugs) {
        this.securityInfoManager = securityInfoManager;
        this.drugs = drugs;
    }

    /** Archives a drug that was entered by mistake. A drug that has left the list already stays as it is. */
    @PostMapping({"/rx/deleteDrug", "/carlosrx/deleteDrug"})
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @RequiresPrivilege(value = "_rx", level = SecurityInfoManager.UPDATE)
    public void deleteDrug(@RequestParam(required = false) String deleteRxId, LoggedInInfo user,
            HttpServletRequest request) {
        int patient = requirePatient(request);
        // The id of the link that was clicked: a word and the number of the drug.
        if (deleteRxId == null || !deleteRxId.matches("[^_]+_\\d{1,9}")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        int drugId = Integer.parseInt(deleteRxId.substring(deleteRxId.indexOf('_') + 1));
        RxSavedDrugService.Outcome outcome = drugs.delete(patient, drugId);
        requireOwnDrug(outcome);
        if (outcome == RxSavedDrugService.Outcome.DONE) {
            audit(user, LogConst.DELETE, drugId, patient, null, request);
        }
    }

    /**
     * Discontinues a drug and files the reason and the comment as a note in the chart.
     *
     * <p>The answer names the drug and the reason. An {@code error} for the page: {@code STALE_RX_DISCONTINUE} when
     * the drug has left the current list, {@code RX_DISCONTINUE_FAILED} when nothing could be stored.</p>
     */
    @PostMapping({"/rx/discontinueDrug", "/carlosrx/discontinueDrug"})
    @RequiresPrivilege(value = "_rx", level = SecurityInfoManager.UPDATE)
    public void discontinueDrug(@RequestParam(required = false) String drugId,
            @RequestParam(required = false) String reason, @RequestParam(required = false) String comment,
            LoggedInInfo user, HttpServletRequest request, HttpServletResponse response) throws IOException {
        int patient = requirePatient(request);
        int drug;
        try {
            drug = Integer.parseInt(drugId);
        } catch (NumberFormatException _) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        if (reason == null || reason.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        String chartProgram = chartProgram(user, patient, request);
        RxSavedDrugService.Outcome outcome;
        try {
            outcome = drugs.discontinue(user, patient, drug, reason, comment, chartProgram != null ? chartProgram
                    : new EctProgram(request.getSession()).getProgram(user.getLoggedInProviderNo()));
        } catch (RuntimeException failure) {
            logger.error("Prescription discontinuation was rolled back ({})", LogSafe.exceptionTrace(failure));
            answerError(response, HttpServletResponse.SC_INTERNAL_SERVER_ERROR, "RX_DISCONTINUE_FAILED");
            return;
        }
        requireOwnDrug(outcome);
        if (outcome == RxSavedDrugService.Outcome.ARCHIVED) {
            answerError(response, HttpServletResponse.SC_CONFLICT, "STALE_RX_DISCONTINUE");
            return;
        }
        audit(user, LogConst.DISCONTINUE, drug, patient, "Prescription discontinued", request);
        JsonResponseWriter.write(response, Map.of("id", String.valueOf(drug), "reason", reason));
    }

    private static void answerError(HttpServletResponse response, int status, String error) throws IOException {
        JsonResponseWriter.write(response, status, Map.of("error", error));
    }

    /**
     * The program that the chart in this window was opened with, {@code null} without one. A window of its own must
     * not take over the program of another chart window.
     */
    private static String chartProgram(LoggedInInfo user, int patient, HttpServletRequest request) {
        String program = ChartProgramContext.token(request) == null ? null
                : ChartProgramContext.resolveForPatient(request, patient);
        if (program != null) {
            // A window can outlive the membership of the provider in its program.
            new EctProgram(request.getSession()).requireAvailableProgram(user.getLoggedInProviderNo(), program);
        }
        return program;
    }

    /** Shows a drug in the medications of the chart, or hides it there. Answers {@code ok}. */
    @PostMapping({"/rx/hideCpp", "/carlosrx/hideCpp"})
    @RequiresPrivilege(value = "_rx", level = SecurityInfoManager.UPDATE)
    public void hideFromChart(@RequestParam(required = false) String prescriptId,
            @RequestParam(required = false) String value, LoggedInInfo user, HttpServletRequest request,
            HttpServletResponse response) throws IOException {
        int drugId = requireNumber(prescriptId);
        int patient = drugs.patientOf(drugId).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        // The page names only the drug, so the right is asked for the patient who has it.
        RxRequestedPatientAccess.requirePatient(securityInfoManager, user, patient, "_rx", "u");
        boolean hide = Boolean.parseBoolean(value);
        changeList(patient, Set.of(drugId), () -> drugs.hideFromChart(patient, drugId, hide), request, response);
    }

    /** Two drugs of the patient change places in the list. Answers {@code ok}. */
    @PostMapping({"/rx/reorderDrug", "/carlosrx/reorderDrug"})
    @RequiresPrivilege(value = "_rx", level = SecurityInfoManager.UPDATE)
    public void swapPositions(@RequestParam(required = false) String demographicNo,
            @RequestParam(required = false) String drugId, @RequestParam(required = false) String swapDrugId,
            LoggedInInfo user, HttpServletRequest request, HttpServletResponse response) throws IOException {
        int patient = requireNumber(demographicNo);
        int drug = requireNumber(drugId);
        int other = requireNumber(swapDrugId);
        RxRequestedPatientAccess.requirePatient(securityInfoManager, user, patient, "_rx", "u");
        if (drug == other) {
            throw new ResponseStatusException(HttpStatus.CONFLICT);
        }
        changeList(patient, Set.of(drug, other), () -> drugs.swapPositions(patient, drug, other), request, response);
    }

    /**
     * Makes a change that a card on one of the prescribing pages would not notice. While a card prescribes one of the
     * drugs again, nothing is changed: the answer is 409, and its header lets the page say what to do first.
     */
    private static void changeList(int patient, Set<Integer> drugIds, Runnable change, HttpServletRequest request,
            HttpServletResponse response) throws IOException {
        boolean changed;
        try {
            changed = RxProfileUpdate.applyUnlessStaged(request.getSession(false), patient, drugIds, change);
        } catch (RuntimeException failure) {
            if (!isConflict(failure)) {
                throw failure;
            }
            throw new ResponseStatusException(HttpStatus.CONFLICT);
        }
        if (!changed) {
            response.setHeader("X-Carlos-Rx-Review", "staged-renewal");
            throw new ResponseStatusException(HttpStatus.CONFLICT);
        }
        response.setContentType("text/plain");
        response.setCharacterEncoding("UTF-8");
        response.getWriter().println("ok");
    }

    private static int requireNumber(String value) {
        if (value == null || !value.matches(RxStagedCards.UP_TO_NINE_DIGITS)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        return Integer.parseInt(value);
    }

    /** The patient whose page the request names, never the one that was opened last (#3875). */
    private int requirePatient(HttpServletRequest request) {
        RxSessionBean bean = RxRequestedPatientAccess.resolveForWrite(securityInfoManager, request, "_rx", "u");
        if (bean == null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT);
        }
        return bean.getDemographicNo();
    }

    private static void requireOwnDrug(RxSavedDrugService.Outcome outcome) {
        if (outcome == RxSavedDrugService.Outcome.NOT_FOUND || outcome == RxSavedDrugService.Outcome.OTHER_PATIENT) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
    }

    /** Names the drug by its number only: what it is stays in its row. */
    private static void audit(LoggedInInfo user, String action, int drugId, int patient, String data,
            HttpServletRequest request) {
        LogAction.addLog(user.getLoggedInProviderNo(), action, LogConst.CON_PRESCRIPTION, String.valueOf(drugId),
                request.getRemoteAddr(), String.valueOf(patient), data);
    }

    private static boolean isConflict(RuntimeException failure) {
        return failure instanceof RxSourceVersionValidator.Conflict || DatabaseWriteConflict.isConflict(failure);
    }

    /**
     * Marks a drug as long-term medication or not.
     *
     * <p>Answers JSON: {@code success}, and {@code error} when the page has a text for the reason. The drug must
     * belong to the patient whose page the request names, never to the one that was opened last (#3875).</p>
     */
    @PostMapping({"/rx/updateLongTermStatus", "/carlosrx/updateLongTermStatus"})
    @RequiresPrivilege(value = "_rx", level = SecurityInfoManager.WRITE)
    public void updateLongTermStatus(@RequestParam(required = false) String ltDrugId,
            @RequestParam(required = false) String isLongTerm, @RequestParam(required = false) String originalVersion,
            LoggedInInfo user, HttpServletRequest request, HttpServletResponse response) throws IOException {
        // A malformed id is answered like a missing one.
        if (ltDrugId == null || !ltDrugId.matches(RxStagedCards.UP_TO_NINE_DIGITS)) {
            JsonResponseWriter.write(response, Map.of("success", false));
            return;
        }
        RxSessionBean bean = RxRequestedPatientAccess.resolveForWrite(securityInfoManager, request, "_rx", "w");
        if (bean == null) {
            response.sendError(HttpServletResponse.SC_CONFLICT);
            return;
        }
        Long shownVersion;
        try {
            shownVersion = RxSourceVersionValidator.originalVersion(originalVersion);
        } catch (IllegalArgumentException _) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return;
        }
        try {
            switch (drugs.changeLongTerm(user, bean.getDemographicNo(), Integer.parseInt(ltDrugId), shownVersion,
                    Boolean.parseBoolean(isLongTerm))) {
                case DONE -> JsonResponseWriter.write(response, Map.of("success", true));
                case ARCHIVED -> JsonResponseWriter.write(response, Map.of("success", false));
                case TREATMENT_TYPE_REQUIRES_REVIEW -> JsonResponseWriter.write(response,
                        Map.of("success", false, "error", "TREATMENT_TYPE_REQUIRES_REVIEW"));
                case NOT_FOUND -> response.sendError(HttpServletResponse.SC_NOT_FOUND);
                case OTHER_PATIENT -> response.sendError(HttpServletResponse.SC_FORBIDDEN);
                case CHANGED_SINCE_SHOWN -> response.sendError(HttpServletResponse.SC_CONFLICT);
                default -> throw new IllegalStateException("No answer for this outcome");
            }
        } catch (RxSavedDrugService.NotSavedException _) {
            JsonResponseWriter.write(response, Map.of("success", false));
        } catch (RuntimeException failure) {
            if (!isConflict(failure)) {
                throw failure;
            }
            JsonResponseWriter.write(response, HttpServletResponse.SC_CONFLICT,
                    Map.of("success", false, "error", "RX_SOURCE_CHANGED"));
        }
    }
}
