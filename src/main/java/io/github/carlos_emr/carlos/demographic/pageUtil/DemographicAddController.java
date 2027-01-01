/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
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
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.demographic.pageUtil;

import java.time.LocalDate;
import java.util.List;
import java.util.Locale;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.dao.ProgramDao;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.PMmodule.service.ProgramManager;
import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.EFormDao;
import io.github.carlos_emr.carlos.commn.dao.ProfessionalSpecialistDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.dao.WaitingListNameDao;
import io.github.carlos_emr.carlos.commn.model.ConsentType;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.demographic.data.ProvinceNames;
import io.github.carlos_emr.carlos.managers.PatientConsentManager;
import io.github.carlos_emr.carlos.managers.ProgramManager2;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * The form for a new patient. What its parts below {@code /WEB-INF/jsp/demographic/} show is read here.
 *
 * @since 2026-04-04
 */
@Controller
public class DemographicAddController {

    private final MasterRecordCountries masterRecordCountries;
    private final UserPropertyDAO userPropertyDAO;
    private final ProviderDao providerDao;
    private final PatientConsentManager patientConsentManager;
    private final DemographicDao demographicDao;
    private final WaitingListNameDao waitingListNameDao;
    private final EFormDao eFormDao;
    private final ProgramDao programDao;
    private final ProgramManager programManager;
    private final ProgramManager2 programManager2;
    private final ProfessionalSpecialistDao professionalSpecialistDao;
    private final FirstNationsModuleViewModelAssembler firstNations;
    private final DemographicAddViewModelAssembler addViewModelAssembler;

    /**
     * Creates the patient registration controller.
     *
     * @param masterRecordCountries MasterRecordCountries for country-of-origin options
     * @param userPropertyDAO UserPropertyDAO for provider defaults
     * @param providerDao ProviderDao for active provider lists
     * @param patientConsentManager PatientConsentManager for active consent types
     * @param demographicDao DemographicDao for roster/patient statuses
     * @param waitingListNameDao WaitingListNameDao for waiting list names
     * @param eFormDao EFormDao for registration intake eForm lookup
     * @param programDao ProgramDao for legacy fragment attributes
     * @param programManager ProgramManager for legacy fragment attributes
     * @param programManager2 ProgramManager2 for current program lookup
     * @param professionalSpecialistDao ProfessionalSpecialistDao for referral doctors
     * @param firstNations FirstNationsModuleViewModelAssembler for First Nations module
     * @param addViewModelAssembler DemographicAddViewModelAssembler for scriptlet-free registration pages
     */
    public DemographicAddController(MasterRecordCountries masterRecordCountries, UserPropertyDAO userPropertyDAO, ProviderDao providerDao,
            PatientConsentManager patientConsentManager, DemographicDao demographicDao,
            WaitingListNameDao waitingListNameDao, EFormDao eFormDao, ProgramDao programDao,
            ProgramManager programManager, ProgramManager2 programManager2,
            ProfessionalSpecialistDao professionalSpecialistDao,
            FirstNationsModuleViewModelAssembler firstNations,
            DemographicAddViewModelAssembler addViewModelAssembler) {
        this.masterRecordCountries = masterRecordCountries;
        this.userPropertyDAO = userPropertyDAO;
        this.providerDao = providerDao;
        this.patientConsentManager = patientConsentManager;
        this.demographicDao = demographicDao;
        this.waitingListNameDao = waitingListNameDao;
        this.eFormDao = eFormDao;
        this.programDao = programDao;
        this.programManager = programManager;
        this.programManager2 = programManager2;
        this.professionalSpecialistDao = professionalSpecialistDao;
        this.firstNations = firstNations;
        this.addViewModelAssembler = addViewModelAssembler;
    }

    /** Opens the form. Several pages post to it with the appointment that is being booked. */
    @GetOrPostMapping("/demographic/DemographicAdd")
    @RequiresPrivilege(value = "_demographic", level = SecurityInfoManager.WRITE)
    public String show(HttpServletRequest request, LoggedInInfo user, Model model) {
        CarlosProperties settings = CarlosProperties.getInstance();
        model.addAttribute("curUser_no", user.getLoggedInProviderNo());
        model.addAttribute("oscarProps", settings);
        model.addAttribute("recordScripts", MasterRecordScriptOptions.forRegistration(settings));
        model.addAttribute("phonePrefix", DemographicPhoneForm.clinicPrefix(settings));
        model.addAttribute("countryList", masterRecordCountries.options());
        model.addAttribute("pNames", ProvinceNames.getInstance());
        model.addAttribute("privateConsentEnabled", "true".equals(settings.getProperty("privateConsentEnabled")));
        if (settings.getBooleanProperty("USE_NEW_PATIENT_CONSENT_MODULE", "true")) {
            model.addAttribute("consentTypes", consentTypes());
        }
        if ("true".equals(settings.getProperty("FIRST_NATIONS_MODULE", "false"))) {
            model.addAttribute("firstNations", firstNations.forNewPatient(user));
        }
        addToday(model);
        addDefaults(model, user.getLoggedInProviderNo(), settings);
        addCollaborators(model);
        model.addAttribute("addPage", addViewModelAssembler.assemble(
                request,
                user,
                settings,
                (String) model.getAttribute("prov"),
                (String) model.getAttribute("defaultCity"),
                (String) model.getAttribute("HCType"),
                (String) model.getAttribute("defaultProvince"),
                (String) model.getAttribute("defaultSex"),
                (String) model.getAttribute("phonePrefix"),
                (String) model.getAttribute("today"),
                (List<io.github.carlos_emr.carlos.commn.model.Provider>) model.getAttribute("doctors"),
                (List<io.github.carlos_emr.carlos.commn.model.Provider>) model.getAttribute("nurses"),
                (List<io.github.carlos_emr.carlos.commn.model.Provider>) model.getAttribute("midwifes")));
        // A refused form comes back here with the reasons. This page puts the entries into the form again.
        return request.getAttribute("phoneMessagesByInput") == null ? "demographic/add" : "demographic/phonePostback";
    }

    /**
     * The address of the form that "Create new patient" on the search pages uses. It is no redirect: these pages post the
     * appointment that is being booked and the search terms (#6918).
     */
    @GetOrPostMapping("/demographic/ViewDemographicAddARecordHtm")
    @RequiresPrivilege(value = "_demographic", level = SecurityInfoManager.WRITE)
    public String openFromSearch() {
        return "forward:/demographic/DemographicAdd";
    }

    /** Reads the card of a new patient. */
    @GetMapping("/demographic/ViewAddNewDemographicSwipe")
    @RequiresPrivilege(value = "_demographic", level = SecurityInfoManager.WRITE)
    public String readCard(@org.springframework.web.bind.annotation.RequestParam(value = "card_no", required = false) String cardNo,
            Model model) {
        model.addAttribute("swipe", HealthCardSwipeViewModel.of(cardNo));
        return "demographic/addnewdemographicswipe";
    }

    /** Reads the card of a patient in the master record. */
    @GetMapping("/demographic/ViewZdemographicSwipe")
    @RequiresPrivilege("_demographic")
    public String readCardOfPatient() {
        return "demographic/zdemographicswipe";
    }

    private List<ConsentType> consentTypes() {
        List<ConsentType> active = patientConsentManager.getActiveConsentTypes();
        return active == null ? List.of() : active.stream().filter(type -> !type.isRetiredProviderFilter()).toList();
    }

    private static void addToday(Model model) {
        LocalDate today = LocalDate.now();
        model.addAttribute("today", today.toString());
        model.addAttribute("curYear", String.valueOf(today.getYear()));
        model.addAttribute("curMonth", "%02d".formatted(today.getMonthValue()));
        model.addAttribute("curDay", "%02d".formatted(today.getDayOfMonth()));
    }

    /** What the form begins with: the choice of the user before the one of the clinic. */
    // FindSecBugs IMPROPER_UNICODE: compares two settings of the clinic; decides about no right.
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "compares two settings of the clinic; decides about no right")
    private void addDefaults(Model model, String provider, CarlosProperties settings) {
        String province = StringUtils.trimToEmpty(settings.getProperty("billregion", "")).toUpperCase(Locale.ROOT);
        String billingCentre = StringUtils.trimToEmpty(settings.getProperty("billcenter", "")).toUpperCase(Locale.ROOT);
        String cardType = chosenPreference(provider, UserProperty.HC_TYPE,
                StringUtils.defaultIfEmpty(settings.getProperty("hctype", ""), settings.getProperty("billregion", "")));
        model.addAttribute("prov", province);
        model.addAttribute("billingCentre", billingCentre);
        model.addAttribute("defaultCity", "ON".equals(province) && "N".equals(billingCentre) ? "Toronto" : "");
        model.addAttribute("HCType", cardType);
        model.addAttribute("defaultProvince", cardType);
        model.addAttribute("defaultSex",
                chosenPreference(provider, UserProperty.DEFAULT_SEX, settings.getProperty("defaultsex", "")));
    }

    /** The parts of the page read some lists themselves. */
    private void addCollaborators(Model model) {
        model.addAttribute("doctors", providerDao.getActiveProvidersByRole("doctor"));
        model.addAttribute("nurses", providerDao.getActiveProvidersByRole("nurse"));
        model.addAttribute("midwifes", providerDao.getActiveProvidersByRole("midwife"));
        model.addAttribute("userPropertyDAO", userPropertyDAO);
        model.addAttribute("providerDao", providerDao);
        model.addAttribute("demographicDao", demographicDao);
        model.addAttribute("waitingListNameDao", waitingListNameDao);
        model.addAttribute("eformDao", eFormDao);
        model.addAttribute("programDao", programDao);
        model.addAttribute("programManager", programManager);
        model.addAttribute("programManager2", programManager2);
        model.addAttribute("professionalSpecialistDao", professionalSpecialistDao);
    }

    /**
     * The user's own default, or the clinic's when the user has none. Preferences stores a row for
     * every field on each save, so a blank row means "no choice", as a missing one does.
     */
    private String chosenPreference(String providerNo, String name, String clinicDefault) {
        UserProperty preference = userPropertyDAO.getProp(providerNo, name);
        return StringUtils.defaultIfBlank(preference == null ? null : preference.getValue(), clinicDefault);
    }
}
