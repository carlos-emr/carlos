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
import java.util.Map;
import java.util.Optional;

import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.PostMapping;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.DemographicCust;
import io.github.carlos_emr.carlos.commn.model.ProviderPreference;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.managers.PatientConsentManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.phone.PhoneFormErrors;
import io.github.carlos_emr.carlos.phone.PhoneFormResult;
import io.github.carlos_emr.carlos.phone.PhoneFormValidator;
import io.github.carlos_emr.carlos.phone.PhoneFormValidator.NewPatientHomeSource;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SessionConstants;
import io.github.carlos_emr.carlos.waitinglist.WaitingListAvailabilityService;
import io.github.carlos_emr.carlos.waitinglist.service.WaitingListService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Registers a new patient.
 *
 * <p>One form registers one patient (issue #4225). The result page comes straight from the POST, so loading it again sends
 * the form again, like a double click or a second click while a slow save is out; a patient without a health number has no
 * other protection against that. A repeat is answered with the result page of the first registration, or with HTTP 409 when
 * its outcome is not known.</p>
 *
 * <p>An entry that cannot be stored is shown above the form with everything that was typed. The form is {@code
 * autocomplete="off"}, so the browser's Back would bring it back empty.</p>
 *
 * @since 2026-04-04
 */
@Controller
public class DemographicAddRecordController {

    private static final Logger logger = MiscUtils.getLogger();

    private static final String FORM_AGAIN = "forward:/demographic/DemographicAdd";
    private static final String PROBLEMS = "fieldLengthValidationErrors";
    private static final String CLINIC_PREFIX = "clinic:";

    private final PatientRegistrationService registrations;
    private final DemographicDao patients;
    private final HealthNumberHolderResolver healthNumbers;
    private final WaitingListAvailabilityService waitingLists;
    private final PatientConsentManager consents;

    DemographicAddRecordController(PatientRegistrationService registrations, DemographicDao patients,
            HealthNumberHolderResolver healthNumbers, WaitingListAvailabilityService waitingLists,
            PatientConsentManager consents) {
        this.registrations = registrations;
        this.patients = patients;
        this.healthNumbers = healthNumbers;
        this.waitingLists = waitingLists;
        this.consents = consents;
    }

    /** Registers the patient and shows the result, or shows the form again with the reason. */
    @PostMapping("/demographic/DemographicAddRecord")
    @RequiresPrivilege(value = "_demographic", level = SecurityInfoManager.WRITE)
    public String register(HttpServletRequest request, HttpServletResponse response, LoggedInInfo user, Model model)
            throws IOException {
        PatientFormFields fields = PatientFormFields.of(request);
        // Claimed before the checks: once the first save has stored the patient, the check of the health number would refuse
        // the repeat as a duplicate of the patient it has just made. A form without a token is not protected.
        FormSubmissionGuard.Attempt attempt = FormSubmissionGuard.attempt(request.getSession(),
                fields.text(FormSubmissionGuard.PARAMETER), FormSubmissionGuard.Scope.DEMOGRAPHIC_ADD,
                fields.text("homePhoneBinding"), FormSubmissionGuard.DEFAULT_WAIT_MILLIS);
        switch (attempt.verdict()) {
            case PROCEED, ABSENT -> { }
            case ALREADY_SAVED -> {
                return showRegistered(model, fields, attempt.result(), patients.getDemographic(attempt.result()));
            }
            default -> {
                FormSubmissionGuard.refuse(request, response, attempt.verdict());
                return "common/formSubmissionRefused";
            }
        }
        try (FormSubmissionGuard.Claim claim = attempt.claim()) {
            return checkAndRegister(request, response, user, model, fields, claim);
        } catch (DemographicConsentInput.InvalidChoiceException _) {
            model.addAttribute("invalidConsent", true);
            return showFormAgain(response, model);
        }
    }

    private String checkAndRegister(HttpServletRequest request, HttpServletResponse response, LoggedInInfo user, Model model,
            PatientFormFields fields, FormSubmissionGuard.Claim claim) throws IOException {
        // A chosen waiting list must still be offered to this provider now, before any write.
        int waitingList = fields.waitingList();
        if (waitingList != 0 && !waitingLists.isSelectable((ProviderPreference) request.getSession()
                .getAttribute(SessionConstants.LOGGED_IN_PROVIDER_PREFERENCE), waitingList)) {
            logger.warn("DemographicAddRecordController: refused a waiting list that is not currently selectable");
            response.sendError(HttpServletResponse.SC_CONFLICT,
                    "The selected waiting list is no longer available. Reload the registration form and choose a current list.");
            return null;
        }
        PhoneFormResult phones = checkPhones(request, fields, claim != null);
        if (phones.refused()) {
            PhoneFormErrors.refuse(request, response, phones, DemographicPhoneForm.LABELS);
            return FORM_AGAIN;
        }

        List<String> problems = new ArrayList<>();
        Demographic patient = PatientRegistrationCommand.patient(fields, user.getLoggedInProviderNo(), problems);
        DemographicPhoneForm.applyNumbers(patient, phones.toStore());
        DemographicCust custom = PatientRegistrationCommand.custom(fields);
        problems.addAll(PatientRegistrationCommand.tooLong(fields, patient, custom, waitingList));
        String refusal = findProblem(response, model, fields, patient, problems, waitingList);
        if (refusal != null) {
            return refusal;
        }

        // The consents are read before the registration stores anything and uses up the token of the form.
        List<DemographicConsentInput> choices =
                CarlosProperties.getInstance().getBooleanProperty("USE_NEW_PATIENT_CONSENT_MODULE", "true")
                        ? DemographicConsentInput.parse(consents.getActiveConsentTypes(), fields::all, false) : List.of();
        // The claim watches the transaction: after a rollback the form can be sent again, after an unknown end it cannot.
        String number = String.valueOf(registrations.register(user,
                new PatientRegistrationCommand(fields, patient, custom, phones, choices, waitingList),
                claim == null ? () -> { } : claim::storageStarted));
        if (claim != null) {
            claim.saved(number);
        }
        LogAction.addLog(user.getLoggedInProviderNo(), "add", "demographic", number, request.getRemoteAddr(), number);
        return showRegistered(model, fields, number, patient);
    }

    /**
     * Checks the phone numbers. The form shows the home phone with the prefix of the clinic, which alone is no number. A form
     * with a token says which prefix it had, or that a laboratory report has filled the field in; for another form only the
     * prefix that is set now counts.
     */
    private static PhoneFormResult checkPhones(HttpServletRequest request, PatientFormFields fields, boolean hasToken) {
        String binding = fields.text("homePhoneBinding");
        String prefix = hasToken && binding != null && binding.startsWith(CLINIC_PREFIX)
                ? binding.substring(CLINIC_PREFIX.length())
                : DemographicPhoneForm.clinicPrefix(CarlosProperties.getInstance());
        return PhoneFormValidator.checkNewPatient(DemographicPhoneForm.values(fields, prefix, null, Map.of()),
                DemographicPhoneForm.notesLabel(request),
                "lab".equals(binding) ? NewPatientHomeSource.LAB_SUPPLIED : NewPatientHomeSource.CLINIC_DEFAULT);
    }

    /** The form with the reason why the patient cannot be stored, or {@code null}. */
    private String findProblem(HttpServletResponse response, Model model, PatientFormFields fields, Demographic patient,
            List<String> problems, int waitingList) {
        if (!problems.isEmpty()) {
            logger.warn("DemographicAddRecordController: rejected demographic input: {}",
                    LogSafe.sanitize(String.join("; ", problems)));
            model.addAttribute(PROBLEMS, problems);
            return showFormAgain(response, model);
        }
        if (waitingList != 0 && !WaitingListService.isUsableDate(fields.text("waiting_list_referral_date"))) {
            logger.warn("DemographicAddRecordController: refused an unreadable waiting-list date");
            model.addAttribute("invalidWaitingListDate", true);
            model.addAttribute(PROBLEMS, List.of("Waiting list referral date is not a valid calendar date (yyyy-mm-dd)."));
            return showFormAgain(response, model);
        }
        boolean hasNoName = StringUtils.isAnyBlank(patient.getLastName(), patient.getFirstName());
        boolean hasNoSex = StringUtils.isBlank(patient.getSex());
        if (hasNoName || hasNoSex) {
            model.addAttribute("missingRegistrationName", hasNoName);
            model.addAttribute("missingRegistrationSex", hasNoSex);
            return showFormAgain(response, model);
        }
        Optional<Demographic> holder = healthNumbers.otherHolder(fields, null);
        if (holder.isPresent()) {
            model.addAttribute("hinDuplicateDemo", holder.get());
            return showEntriesAgain(model);
        }
        return null;
    }

    private static String showFormAgain(HttpServletResponse response, Model model) {
        response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
        return showEntriesAgain(model);
    }

    /** Like a refused phone number, but without a message at a number: the form puts the entries back. */
    private static String showEntriesAgain(Model model) {
        model.addAttribute("phoneMessagesByInput", Map.of());
        return FORM_AGAIN;
    }

    /**
     * The result page of a registered patient, with the appointment that the form came from. A repeat of the form ends here,
     * too. Name, chart number and doctor are those of the stored patient, never of the repeat, which stored nothing.
     *
     * @param saved the patient, or {@code null} if it cannot be read any more
     */
    private static String showRegistered(Model model, PatientFormFields fields, String number, Demographic saved) {
        String bufName = saved == null ? fields.text("last_name") + "," + fields.text("first_name")
                : saved.getLastName() + "," + saved.getFirstName();
        String bufChart = StringUtils.trimToEmpty(saved == null ? fields.text("chart_no") : saved.getChartNo());
        String bufDoctorNo = StringUtils.trimToEmpty(saved == null ? fields.text("staff") : saved.getProviderNo());
        model.addAttribute("demographicNo", number);
        model.addAttribute("bufName", bufName);
        model.addAttribute("bufChart", bufChart);
        model.addAttribute("bufDoctorNo", bufDoctorNo);
        model.addAttribute("startTime", fields.text("start_time"));
        model.addAttribute("endTime", fields.text("end_time"));
        model.addAttribute("providerNo", fields.text("provider_no"));
        model.addAttribute("appointmentDate", fields.text("appointment_date"));
        model.addAttribute("year2", fields.text("year"));
        model.addAttribute("month2", fields.text("month"));
        model.addAttribute("day2", fields.text("day"));
        for (String name : List.of("fromAppt", "bFirstDisp", "duration", "creator", "messageId", "notes", "reason", "location",
                "resources", "type", "style", "billing", "status", "createdatetime", "remarks")) {
            model.addAttribute(name, fields.text(name));
        }
        model.addAttribute("result", RegistrationResultViewModel.of(number, fields, bufName, bufChart, bufDoctorNo));
        return "demographic/demographicaddarecord";
    }
}
