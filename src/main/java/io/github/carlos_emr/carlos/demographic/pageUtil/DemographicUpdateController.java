/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.demographic.pageUtil;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.PostMapping;

import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.ProviderPreference;
import io.github.carlos_emr.carlos.commn.model.WaitingList;
import io.github.carlos_emr.carlos.demographic.data.DemographicMergeResolver;
import io.github.carlos_emr.carlos.demographic.data.DemographicNameAgeString;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.phone.PhoneFormErrors;
import io.github.carlos_emr.carlos.provider.model.PreventionManager;
import io.github.carlos_emr.carlos.util.StringUtils;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PatientRecordAccess;
import io.github.carlos_emr.carlos.utility.SessionConstants;
import io.github.carlos_emr.carlos.waitinglist.WaitingListAvailabilityService;
import io.github.carlos_emr.carlos.waitinglist.service.WaitingListService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Saves the master record of a patient.
 *
 * <p>A form that cannot be stored is answered with the reason and what was typed, and nothing is stored then. The checks
 * that need no lock come first; {@link MasterRecordService} repeats the ones that a colleague's save can change.</p>
 *
 * @since 2026-04-04
 */
@Controller
public class DemographicUpdateController {

    private static final Logger logger = MiscUtils.getLogger();

    /** Shows what is wrong, asks about the waiting list, or says that the record was saved. */
    private static final String RESULT_PAGE = "demographic/demographicupdatearecord";
    private static final String PATIENT = "demographicNo";
    private static final String WAITING_LIST_NOTE = "waiting_list_note";
    private static final String WAITING_LIST_DATE = "waiting_list_referral_date";

    private final SecurityInfoManager security;
    private final MasterRecordService records;
    private final DemographicDao patients;
    private final HealthNumberHolderResolver healthNumbers;
    private final DemographicMergeResolver merges;
    private final WaitingListAvailabilityService waitingLists;
    private final OscarAppointmentDao appointments;
    private final PreventionManager preventions;

    DemographicUpdateController(SecurityInfoManager security, MasterRecordService records, DemographicDao patients,
            HealthNumberHolderResolver healthNumbers, DemographicMergeResolver merges,
            WaitingListAvailabilityService waitingLists, OscarAppointmentDao appointments, PreventionManager preventions) {
        this.security = security;
        this.records = records;
        this.patients = patients;
        this.healthNumbers = healthNumbers;
        this.merges = merges;
        this.waitingLists = waitingLists;
        this.appointments = appointments;
        this.preventions = preventions;
    }

    /** Saves the record and opens it again, or shows why it was not saved. */
    @PostMapping("/demographic/DemographicUpdate")
    @RequiresPrivilege(value = "_demographic", level = SecurityInfoManager.WRITE)
    public String save(HttpServletRequest request, HttpServletResponse response, LoggedInInfo user, Model model,
            PageMessages messages) throws IOException {
        PatientFormFields fields = PatientFormFields.of(request);
        // A chosen list must still be one that the page would offer now. This comes before any write: note, date and list are
        // edited together with the patient, so a save without them would be reported as complete.
        int waitingList = fields.waitingList();
        if (waitingList != 0 && !waitingLists.isSelectable((ProviderPreference) request.getSession()
                .getAttribute(SessionConstants.LOGGED_IN_PROVIDER_PREFERENCE), waitingList)) {
            logger.warn("DemographicUpdateController: refused a waiting list that is not currently selectable");
            response.sendError(HttpServletResponse.SC_CONFLICT,
                    "The selected waiting list is no longer available. Reload the patient record and choose a current list.");
            return null;
        }

        String number = PatientRecordAccess.canonicalizePositiveDemographicNo(fields.text("demographic_no"));
        if (number == null) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return showError(messages, "Invalid patient record identifier");
        }
        // A user who is kept from this patient may neither change the record nor read it back from the page about a conflict.
        PatientRecordAccess.require(security, user, number, "_demographic", "w");
        MasterRecordCommand change = new MasterRecordCommand(Integer.parseInt(number), user.getLoggedInProviderNo(), fields,
                DemographicPhoneForm.notesLabel(request), waitingList);
        Demographic draft = patients.getDemographic(number);
        if (draft == null) {
            return showMissing(response, messages);
        }

        String refusal = findProblem(response, model, change, draft);
        if (refusal != null) {
            return refusal;
        }

        boolean onChosenList;
        try {
            onChosenList = records.save(user, change, draft);
        } catch (DemographicConsentInput.InvalidChoiceException _) {
            return showProblem(response, model, "invalidConsent");
        } catch (MasterRecordRefusedException refused) {
            return switch (refused.reason()) {
                case MasterRecordRefusedException.Missing _ -> showMissing(response, messages);
                case MasterRecordRefusedException.Stale stale -> showConflict(response, model, change, stale);
                case MasterRecordRefusedException.TooLong tooLong -> showProblems(response, model, tooLong.problems());
                case MasterRecordRefusedException.Phones phones -> {
                    PhoneFormErrors.refuse(request, response, phones.result(), DemographicPhoneForm.LABELS);
                    yield "forward:/demographic/DemographicEdit";
                }
            };
        }
        forgetWhatIsCached(number);
        LogAction.addLog(user.getLoggedInProviderNo(), LogConst.UPDATE, LogConst.CON_DEMOGRAPHIC, number,
                request.getRemoteAddr(), number);
        return onChosenList ? reopen(model, change) : askForWaitingList(model, change);
    }

    /**
     * Applies the form to a copy of the patient and checks it.
     *
     * @return the page that shows what cannot be stored, or {@code null}
     */
    private String findProblem(HttpServletResponse response, Model model, MasterRecordCommand change, Demographic draft) {
        List<String> problems = change.applyTo(draft);
        problems.addAll(0, draft.validateFieldLengths());
        problems.addAll(change.customRow(null).validateFieldLengths());
        if (change.waitingList() != 0) {
            problems.addAll(WaitingList.validateNoteLength(change.fields().text(WAITING_LIST_NOTE)));
        }
        if (!problems.isEmpty()) {
            return showProblems(response, model, problems);
        }
        if (change.waitingList() != 0 && !WaitingListService.isUsableDate(change.fields().text(WAITING_LIST_DATE))) {
            return showProblem(response, model, "invalidWaitingListDate");
        }
        Optional<Demographic> holder = healthNumbers.otherHolder(change.fields(), change.patient());
        if (holder.isPresent()) {
            model.addAttribute("hinDuplicateDemo", holder.get());
            return RESULT_PAGE;
        }
        return null;
    }

    private void forgetWhatIsCached(String patient) {
        try {
            DemographicNameAgeString.resetDemographic(patient);
        } catch (RuntimeException failure) {
            logger.error("The name and age of a saved patient stay in the cache: {}", LogSafe.exceptionTrace(failure));
        }
        preventions.removePrevention(patient);
    }

    /** The patient has never been on the chosen list: the page asks, and adds the patient itself. */
    private String askForWaitingList(Model model, MasterRecordCommand change) {
        String patient = String.valueOf(change.patient());
        model.addAttribute(PATIENT, patient);
        model.addAttribute("wlDemoNo", patient);
        model.addAttribute("wlListId", String.valueOf(change.waitingList()));
        model.addAttribute("wlNote", StringUtils.noNull(change.fields().text(WAITING_LIST_NOTE)));
        model.addAttribute("wlReferralDate", StringUtils.noNull(change.fields().text(WAITING_LIST_DATE)));
        model.addAttribute("addToWl", true);
        model.addAttribute("needsWlConfirm", !appointments.findNonCancelledFutureAppointments(change.patient()).isEmpty());
        return RESULT_PAGE;
    }

    /** Opens the record. If it cannot be opened, the page says that it was saved: a bare 409 would read as a failed save. */
    private String reopen(Model model, MasterRecordCommand change) {
        if (!canReopen(change.patient())) {
            model.addAttribute(PATIENT, String.valueOf(change.patient()));
            return RESULT_PAGE;
        }
        return "redirect:" + LocalAddress.of("/demographic/DemographicEdit").with("demographic_no", change.patient());
    }

    private boolean canReopen(int patient) {
        try {
            return merges.findHead(patient) != null;
        } catch (RuntimeException failure) {
            logger.warn("Chart resolution unavailable after demographic save: {}", LogSafe.exceptionTrace(failure));
            return false;
        }
    }

    private static String showError(PageMessages messages, String text) {
        messages.addErrorText(text);
        return "error/errorpage";
    }

    private static String showMissing(HttpServletResponse response, PageMessages messages) {
        logger.warn("DemographicUpdateController: patient record not found");
        response.setStatus(HttpServletResponse.SC_NOT_FOUND);
        return showError(messages, "Patient record not found");
    }

    private static String showProblem(HttpServletResponse response, Model model, String problem) {
        logger.warn("DemographicUpdateController: refused the form ({})", problem);
        model.addAttribute(problem, true);
        response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
        return RESULT_PAGE;
    }

    /**
     * Shows which fields cannot be stored.
     *
     * @param problems one message for each field with its limit, never with the value
     */
    private static String showProblems(HttpServletResponse response, Model model, List<String> problems) {
        logger.warn("DemographicUpdateController: rejected demographic input: {}", LogSafe.sanitize(String.join("; ", problems)));
        model.addAttribute("fieldLengthValidationErrors", problems);
        response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
        return RESULT_PAGE;
    }

    /**
     * Shows what was typed beside the current values, with a link to the current record and a form that saves the same
     * entries again on purpose, bound to the current version. The page is never cached.
     */
    private static String showConflict(HttpServletResponse response, Model model, MasterRecordCommand change,
            MasterRecordRefusedException.Stale stale) {
        logger.info("DemographicUpdateController: refused a Master Record form rendered from an older version of the record");
        response.setStatus(HttpServletResponse.SC_CONFLICT);
        response.setHeader("Cache-Control", "no-store");
        List<String[]> draft = new ArrayList<>();
        for (String name : change.fields().names()) {
            // The page has the current version, and CSRFGuard adds a fresh token.
            if (!DemographicEditVersion.PARAMETER.equals(name) && !"CSRF-TOKEN".equals(name)) {
                for (String value : change.fields().all(name)) {
                    draft.add(new String[] {name, value});
                }
            }
        }
        model.addAttribute(PATIENT, String.valueOf(change.patient()));
        model.addAttribute("conflictDifferences", stale.differences());
        model.addAttribute("conflictVersion", stale.currentVersion());
        model.addAttribute("conflictDraft", draft);
        return "demographic/demographicUpdateConflict";
    }
}
