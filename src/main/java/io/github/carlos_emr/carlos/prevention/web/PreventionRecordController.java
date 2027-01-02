/*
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
package io.github.carlos_emr.carlos.prevention.web;

import java.io.IOException;
import java.util.ConcurrentModificationException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.ResourceBundle;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.Logger;
import org.hl7.fhir.dstu3.model.Bundle;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.form.LegacyFormRefusal;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.prevention.PreventionSubmissionGuard;
import io.github.carlos_emr.carlos.prevention.PreventionTypeAliases;
import io.github.carlos_emr.carlos.prevention.service.DhirReviewService;
import io.github.carlos_emr.carlos.prevention.service.PreventionCommand;
import io.github.carlos_emr.carlos.prevention.service.PreventionRecordService;
import io.github.carlos_emr.carlos.prevention.service.PreventionRefusedException;
import io.github.carlos_emr.carlos.provider.model.PreventionManager;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;

/**
 * Stores and deletes the preventions of a patient, for the window of a prevention and for the injections of the RH form.
 *
 * <p>One rendered form saves once: a double click or a slow answer sends the same {@link PreventionSubmissionGuard}
 * token again, and the repeat gets the answer of the first save. The RH form sends no token.</p>
 */
@Controller
public class PreventionRecordController {

    /** How long a repeated submission waits for the first one's save to finish. */
    static final long REPEAT_WAIT_MILLIS = 20_000;

    private static final Logger logger = MiscUtils.getLogger();
    private static final String CLOSE = "prevention/close";
    private static final String FORM = "prevention/AddPreventionData";
    /** The answers to submissions to the DHIR that wait for a decision, by the number of the message. */
    private static final String BUNDLES = "bundles";

    private final PreventionRecordService records;
    private final DhirReviewService dhirReviews;
    private final PreventionManager warnings;
    private final AddPreventionViewModelAssembler addAssembler;
    private final DhirReviewViewModelAssembler reviewAssembler;

    /**
     * Creates the prevention record controller with its services and view-model assemblers.
     *
     * @param records         PreventionRecordService saves and deletes prevention records
     * @param dhirReviews     DhirReviewService prepares DHIR review bundles
     * @param warnings        PreventionManager clears cached prevention warnings
     * @param addAssembler    AddPreventionViewModelAssembler builds the redisplayed form view model
     * @param reviewAssembler DhirReviewViewModelAssembler builds the DHIR review view model
     */
    public PreventionRecordController(
            PreventionRecordService records,
            DhirReviewService dhirReviews,
            PreventionManager warnings,
            AddPreventionViewModelAssembler addAssembler,
            DhirReviewViewModelAssembler reviewAssembler) {
        this.records = records;
        this.dhirReviews = dhirReviews;
        this.warnings = warnings;
        this.addAssembler = addAssembler;
        this.reviewAssembler = reviewAssembler;
    }

    /** What an entry stores, and whether it is reviewed for the DHIR or deleted. */
    private enum Operation { SAVE, SAVE_AND_SUBMIT, DELETE }

    /** The buttons Delete and "Save &amp; Submit" of a page that names no address of their own must not save. */
    @PostMapping(value = "/prevention/AddPrevention", params = {"!delete", "action!=Save & Submit"})
    @RequiresPrivilege(value = "_prevention", level = SecurityInfoManager.WRITE)
    public String save(@ModelAttribute PreventionForm form, @ModelAttribute PreventionDetailsForm details, LoggedInInfo user,
            HttpServletRequest request, HttpServletResponse response, Model model) throws IOException {
        return change(Operation.SAVE, form.toCommand(details), form.carlosPreventionSubmission(), user, request, response, model);
    }

    /** Saves, and shows what would be sent to the DHIR if the patient has agreed to that. */
    @PostMapping("/prevention/AddPreventionAndSubmit")
    @RequiresPrivilege(value = "_prevention", level = SecurityInfoManager.WRITE)
    public String saveAndSubmit(@ModelAttribute PreventionForm form, @ModelAttribute PreventionDetailsForm details,
            LoggedInInfo user, HttpServletRequest request, HttpServletResponse response, Model model) throws IOException {
        return change(Operation.SAVE_AND_SUBMIT, form.toCommand(details), form.carlosPreventionSubmission(), user, request,
                response, model);
    }

    /** Needs only the number of the record and the patient. */
    @PostMapping("/prevention/DeletePrevention")
    @RequiresPrivilege(value = "_prevention", level = SecurityInfoManager.WRITE)
    public String delete(@ModelAttribute PreventionForm form, LoggedInInfo user, HttpServletRequest request,
            HttpServletResponse response, Model model) throws IOException {
        return change(Operation.DELETE, form.toDeletion(), form.carlosPreventionSubmission(), user, request, response, model);
    }

    /** @param rendering names the rendering of the window that sends this, {@code null} from the RH form */
    private String change(Operation operation, PreventionCommand command, String rendering, LoggedInInfo user,
            HttpServletRequest request, HttpServletResponse response, Model model) throws IOException {
        String patient = command.patient();
        if (patient == null) {
            return badRequest(response);
        }
        records.requireWriteAccess(user, command);
        if (operation != Operation.DELETE && StringUtils.isBlank(command.date())) {
            return badRequest(response);
        }

        // Claimed before the record is checked: once an edit or a deletion is stored, the record that it changed is gone,
        // and a repeat must still read as what was saved, not as a request for a missing record.
        PreventionSubmissionGuard.Attempt attempt = rendering == null ? null
                : PreventionSubmissionGuard.attempt(request.getSession(), rendering, patient, command.recordId(),
                        REPEAT_WAIT_MILLIS);
        PreventionSubmissionGuard.Verdict verdict = attempt == null ? PreventionSubmissionGuard.Verdict.PROCEED : attempt.verdict();
        if (verdict == PreventionSubmissionGuard.Verdict.ALREADY_SAVED) {
            return answerSaved(operation, command, attempt.savedId(), user, request, model);
        }
        if (verdict == PreventionSubmissionGuard.Verdict.IN_PROGRESS) {
            return conflict(request, response, "oscarprevention.addpreventiondata.submitInProgress");
        }

        Integer number;
        try (PreventionSubmissionGuard.Claim claim = attempt == null ? null : attempt.claim()) {
            boolean deleting = operation == Operation.DELETE;
            records.requireUsable(user, command, deleting);
            if (!deleting && records.lacksOutcome(command)) {
                return conflict(request, response, "form.engine.operation.preventionStatus");
            }
            // Asked last, so that a request that is wrong in itself gets the answer for that.
            if (verdict == PreventionSubmissionGuard.Verdict.STALE) {
                return conflict(request, response, "oscarprevention.addpreventiondata.submitStale");
            }
            if (!deleting && records.hasExpiredLot(command)) {
                return conflict(request, response, "prevention.cvc.lotExpired");
            }
            Runnable storageStarts = claim == null ? () -> { } : claim::storageStarted;
            number = deleting ? records.delete(user, command, storageStarts) : records.save(user, command, storageStarts);
            if (claim != null) {
                claim.saved(number);
            }
            // Before the claim ends, so that a waiting repeat that closes its window refreshes the opener with the new record.
            warnings.removePrevention(patient);
        } catch (PreventionRefusedException refused) {
            return badRequest(response);
        } catch (ConcurrentModificationException changed) {
            LegacyFormRefusal.reject(request, response, changed);
            return null;
        } catch (SecurityException denied) {
            throw denied;
        } catch (IllegalArgumentException unreadable) {
            return formAgain(HttpServletResponse.SC_BAD_REQUEST,
                    "Check the prevention date, next date, and patient record before saving.", user, request, response, model);
        } catch (RuntimeException failure) {
            logger.error("Unable to save prevention: {}", LogSafe.exceptionTrace(failure));
            return formAgain(HttpServletResponse.SC_INTERNAL_SERVER_ERROR,
                    "Unable to save the prevention. No changes were saved. Please try again.", user, request, response, model);
        }

        audit(operation, command, number, user);
        if (operation != Operation.DELETE && command.recordId() == null && !command.isInjection()
                && PreventionCommand.GIVEN.equals(command.given())) {
            // Only a completion that is new can add a line to the encounter of the flowsheet that opened the window.
            // A refusal, an edit, a deletion and a repeat leave without this receipt; the page must not guess it.
            model.addAttribute("completedPrevention", Map.of("patient", patient, "provider", user.getLoggedInProviderNo(),
                    "type", PreventionTypeAliases.current(command.type()), "date", command.date()));
        }
        return answerSaved(operation, command, number, user, request, model);
    }

    /**
     * One line of the audit for each stored change, filed under the patient: which record was added, replaced or deleted
     * and by whom. Never the type, the comment, the lot or the result. An edit stores a new record and names the one that it replaces.
     */
    private static void audit(Operation operation, PreventionCommand command, Integer number, LoggedInInfo user) {
        String action;
        String data = null;
        if (command.recordId() == null) {
            action = LogConst.ADD;
        } else if (operation == Operation.DELETE) {
            action = LogConst.DELETE;
        } else {
            action = LogConst.UPDATE;
            data = "previousId=" + command.recordId();
        }
        LogAction.addLog(user, action, LogConst.CON_PREVENTION, String.valueOf(number), command.patient(), data);
    }

    /** @param number {@code null} if a repeat does not know which record the first submission has stored */
    private String answerSaved(Operation operation, PreventionCommand command, Integer number, LoggedInInfo user,
            HttpServletRequest request, Model model) {
        if (operation != Operation.SAVE_AND_SUBMIT || number == null) {
            return CLOSE;
        }
        Optional<Bundle> bundle = dhirReviews.prepare(user, command, number);
        if (bundle.isEmpty()) {
            return CLOSE;
        }
        HttpSession session = request.getSession(false);
        remember(request.getSession(), bundle.get());
        boolean hasOneId = session != null && session.getAttribute("oneIdEmail") != null;
        model.addAttribute("page", reviewAssembler.assemble(user, bundle.get(), number, command.patient(), hasOneId));
        return "prevention/review";
    }

    @SuppressWarnings("unchecked") // Only this class and the submission of a bundle use the attribute.
    private static void remember(HttpSession session, Bundle bundle) {
        synchronized (session) {
            Map<String, Bundle> bundles = (Map<String, Bundle>) session.getAttribute(BUNDLES);
            if (bundles == null) {
                bundles = new HashMap<>();
            }
            bundles.put(bundle.getId(), bundle);
            session.setAttribute(BUNDLES, bundles);
        }
    }

    private static String badRequest(HttpServletResponse response) throws IOException {
        response.sendError(HttpServletResponse.SC_BAD_REQUEST);
        return null;
    }

    private String formAgain(int status, String error, LoggedInInfo user, HttpServletRequest request,
            HttpServletResponse response, Model model) {
        response.setStatus(status);
        model.addAttribute("page", addAssembler.assemble(user, request, List.of(error)));
        return FORM;
    }

    /** Refuses a repeated or old form, a lot that has expired, or an edit without an outcome. Nothing was stored by this request. */
    // FindSecBugs XSS_SERVLET: only fixed resource-bundle messages, served as non-sniffable plain text.
    @SuppressFBWarnings(value = "XSS_SERVLET", justification = "Only constant-key localized messages; UTF-8 text/plain and nosniff; no request values are written")
    private static String conflict(HttpServletRequest request, HttpServletResponse response, String message) throws IOException {
        response.setStatus(HttpServletResponse.SC_CONFLICT);
        response.setContentType("text/plain;charset=UTF-8");
        response.setHeader("Cache-Control", "no-store");
        response.setHeader("X-Content-Type-Options", "nosniff");
        response.getWriter().print(ResourceBundle.getBundle("oscarResources", request.getLocale()).getString(message));
        return null;
    }
}
