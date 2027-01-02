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

import java.io.IOException;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.carlosrx.CarlosRxFilter;
import io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext;
import io.github.carlos_emr.carlos.commn.model.Allergy;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.prescript.data.AllergyAtcClass;
import io.github.carlos_emr.carlos.prescript.data.AllergyDrugIdentifierResolver;
import io.github.carlos_emr.carlos.prescript.data.RxPatientData;
import io.github.carlos_emr.carlos.prescript.gate.RxRequestedPatientAccess;
import io.github.carlos_emr.carlos.prescript.service.AllergenSearchService;
import io.github.carlos_emr.carlos.prescript.service.RxAllergyService;
import io.github.carlos_emr.carlos.prescript.service.RxAllergyWarningService;
import io.github.carlos_emr.carlos.prescript.web.RxAllergyPageViewModelAssembler;
import io.github.carlos_emr.carlos.utility.JsonResponseWriter;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/** The allergies of a patient, and the warning about them when a drug is prescribed. */
@Controller
public class RxAllergyController {

    private final SecurityInfoManager securityInfoManager;
    private final RxAllergyService allergies;
    private final RxAllergyWarningService allergyWarnings;
    private final AllergenSearchService allergens;
    private final AllergyComposer allergyComposer;
    private final RxAllergyPageViewModelAssembler viewModelAssembler;

    public RxAllergyController(SecurityInfoManager securityInfoManager, RxAllergyService allergies,
            RxAllergyWarningService allergyWarnings, AllergenSearchService allergens,
            AllergyComposer allergyComposer, RxAllergyPageViewModelAssembler viewModelAssembler) {
        this.securityInfoManager = securityInfoManager;
        this.allergies = allergies;
        this.allergyWarnings = allergyWarnings;
        this.allergens = allergens;
        this.allergyComposer = allergyComposer;
        this.viewModelAssembler = viewModelAssembler;
    }

    @GetMapping(path = "/rx/showAllergy", params = "!method")
    @RequiresPrivilege("_allergy")
    public String showAllergies(LoggedInInfo user, HttpServletRequest request) {
        return showAllergiesPage(user, request, false);
    }

    @GetMapping(path = "/carlosrx/allergies", params = "!method")
    @RequiresPrivilege("_allergy")
    public String showAllergiesInCarlosRx(LoggedInInfo user, HttpServletRequest request) {
        return showAllergiesPage(user, request, true);
    }

    private String showAllergiesPage(LoggedInInfo user, HttpServletRequest request, boolean carlosRx) {
        RxPatientData.Patient patient = openPatient(user, request);
        if (patient == null) {
            return "error/errorpage";
        }
        RxSessionBean bean = RxRequestedPatientAccess.resolveAuthorised(request, "_allergy", "r");
        if (bean == null || !bean.isValid()) {
            return carlosRx ? errorStatus(HttpStatus.FORBIDDEN) : "redirect:" + LocalAddress.of("/rx/error.html");
        }
        request.setAttribute("page", viewModelAssembler.assembleList(user, patient, request, carlosRx));
        return carlosRx ? "carlosrx/ShowAllergies2" : "rx/ShowAllergies2";
    }

    private static String errorStatus(HttpStatus status) {
        throw new ResponseStatusException(status);
    }

    /** @return the opened patient, or {@code null} when none is named or found */
    private RxPatientData.Patient openPatient(LoggedInInfo user, HttpServletRequest request) {
        int demographicNo = RxSessionBeanResolver.requestedDemographicNo(request);
        if (demographicNo == RxSessionBeanResolver.NOT_REQUESTED) {
            return null;
        }
        if (demographicNo == RxSessionBeanResolver.INVALID) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        // The pages of the prescriptions show the patient opened last when a request names none, so a
        // patient whom the user may not see is not opened.
        RxRequestedPatientAccess.requirePatient(securityInfoManager, user, demographicNo, "_allergy", "r");
        RxSessionBeanResolver.activate(request, demographicNo, user.getLoggedInProviderNo());
        return RxSessionBeanResolver.resolvePatient(request, demographicNo);
    }

    @PostMapping("/rx/inactivateAllergy")
    @RequiresPrivilege(value = "_allergy", level = SecurityInfoManager.UPDATE)
    public String inactivateAllergy(@RequestParam("ID") int allergyId, LoggedInInfo user,
            HttpServletRequest request) {
        RxPatientData.Patient patient = inactivate(allergyId, user, request);
        request.setAttribute("page", viewModelAssembler.assembleList(user, patient, request, false));
        return "rx/ShowAllergies2";
    }

    @PostMapping("/carlosrx/inactivateAllergy")
    @RequiresPrivilege(value = "_allergy", level = SecurityInfoManager.UPDATE)
    public String inactivateAllergyInCarlosRx(@RequestParam("ID") int allergyId, LoggedInInfo user,
            HttpServletRequest request) {
        RxPatientData.Patient patient = inactivate(allergyId, user, request);
        request.setAttribute("page", viewModelAssembler.assembleList(user, patient, request, true));
        return "carlosrx/ShowAllergies2";
    }

    private RxPatientData.Patient inactivate(int allergyId, LoggedInInfo user, HttpServletRequest request) {
        RxPatientData.Patient patient = openedPatient(request, SecurityInfoManager.UPDATE);
        if (!allergies.inactivateAllergy(patient.getDemographicNo(), allergyId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        log(LogConst.DELETE, allergyId, patient, user, request);
        return patient;
    }

    @PostMapping("/rx/reactivateAllergy")
    @RequiresPrivilege(value = "_allergy", level = SecurityInfoManager.UPDATE)
    public String reactivateAllergy(@RequestParam("ID") int allergyId, LoggedInInfo user,
            HttpServletRequest request) {
        RxPatientData.Patient patient = reactivate(allergyId, user, request);
        request.setAttribute("page", viewModelAssembler.assembleList(user, patient, request, false));
        return "rx/ShowAllergies2";
    }

    @PostMapping("/carlosrx/reactivateAllergy")
    @RequiresPrivilege(value = "_allergy", level = SecurityInfoManager.UPDATE)
    public String reactivateAllergyInCarlosRx(@RequestParam("ID") int allergyId, LoggedInInfo user,
            HttpServletRequest request) {
        RxPatientData.Patient patient = reactivate(allergyId, user, request);
        request.setAttribute("page", viewModelAssembler.assembleList(user, patient, request, true));
        return "carlosrx/ShowAllergies2";
    }

    private RxPatientData.Patient reactivate(int allergyId, LoggedInInfo user, HttpServletRequest request) {
        RxPatientData.Patient patient = openedPatient(request, SecurityInfoManager.UPDATE);
        if (!allergies.reactivateAllergy(user, patient, findAllergy(patient, allergyId))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT);
        }
        log("Activate", allergyId, patient, user, request);
        return patient;
    }

    /** A POST although it only reads: the patient and the drug do not belong into the logs of addresses. */
    @PostMapping({"/rx/checkDrugAllergies", "/carlosrx/checkDrugAllergies"})
    @RequiresPrivilege("_allergy")
    public void checkDrugAllergies(@RequestParam int demographicNo, @RequestParam(required = false) String atcCode,
            @RequestParam(required = false) String din, LoggedInInfo user, HttpServletResponse response)
            throws IOException {
        RxRequestedPatientAccess.requirePatient(securityInfoManager, user, demographicNo, "_allergy", "r");
        response.setHeader("Cache-Control", "no-store");
        JsonResponseWriter.write(response, allergyWarnings.check(user, demographicNo, atcCode, din));
    }

    @GetOrPostMapping("/rx/searchAllergy")
    @RequiresPrivilege("_allergy")
    public String searchAllergens(@ModelAttribute RxAllergySearchForm form, LoggedInInfo user,
            HttpServletRequest request, Model model, HttpServletResponse response) {
        return addAllergens(form, user, request, model, response, false);
    }

    @GetOrPostMapping("/carlosrx/searchAllergy")
    @RequiresPrivilege("_allergy")
    public String searchAllergensInCarlosRx(@ModelAttribute RxAllergySearchForm form, LoggedInInfo user,
            HttpServletRequest request, Model model, HttpServletResponse response) {
        return addAllergens(form, user, request, model, response, true);
    }

    private String addAllergens(RxAllergySearchForm form, LoggedInInfo user, HttpServletRequest request,
            Model model, HttpServletResponse response, boolean carlosRx) {
        if (form.searchString() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        RxSessionBean bean = RxRequestedPatientAccess.resolveAuthorised(request, "_allergy", "r");
        if (bean == null || !bean.isValid()) {
            return "redirect:" + LocalAddress.of(carlosRx ? "/carlosrx/error.html" : "/rx/error.html");
        }
        AllergenSearchService.Allergens found = allergens.search(form.searchString(), form.categories());
        if (found == null) {
            // The page says it in words. The list of the allergies loads only the results and reads the status.
            response.setStatus(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
        }
        boolean flatResults = CarlosProperties.getInstance().isPropertyActive("allergies.flat_results");
        model.addAttribute("allergens", found);
        model.addAttribute("flatResults", flatResults);
        model.addAttribute("page", viewModelAssembler.assembleSearch(
                user, bean.getDemographicNo(), found, flatResults, request, carlosRx));
        return carlosRx ? "carlosrx/ChooseAllergy2" : "rx/ChooseAllergy2";
    }

    @PostMapping("/rx/addReaction")
    @RequiresPrivilege(value = "_allergy", level = SecurityInfoManager.WRITE)
    public String showReactionForm(@RequestParam(name = "ID", required = false) String drugrefId,
            @RequestParam int type, @ModelAttribute RxReactionForm form, LoggedInInfo user, HttpServletRequest request,
            Model model) {
        return buildReactionForm(drugrefId, type, form, user, request, model, false);
    }

    @PostMapping("/carlosrx/addReaction")
    @RequiresPrivilege(value = "_allergy", level = SecurityInfoManager.WRITE)
    public String showReactionFormInCarlosRx(@RequestParam(name = "ID", required = false) String drugrefId,
            @RequestParam int type, @ModelAttribute RxReactionForm form, LoggedInInfo user, HttpServletRequest request,
            Model model) {
        return buildReactionForm(drugrefId, type, form, user, request, model, true);
    }

    private String buildReactionForm(String drugrefId, int type, RxReactionForm form, LoggedInInfo user,
            HttpServletRequest request, Model model, boolean carlosRx) {
        RxSessionBean bean = RxRequestedPatientAccess.resolveAuthorised(request, "_allergy", "r");
        if (bean == null || !bean.isValid()) {
            return "redirect:" + LocalAddress.of(carlosRx ? "/carlosrx/error.html" : "/rx/error.html");
        }
        RxPatientData.Patient patient = RxSessionBeanResolver.resolvePatient(request, bean.getDemographicNo());
        if (patient == null) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        String normalizedAtc = AllergyAtcClass.classCode(form.atc());
        Allergy original = findOriginal(form.allergyToArchive(), user, request);
        addAllergen(drugrefId, type, form, normalizedAtc, model);
        model.addAttribute("original", original);
        model.addAttribute("page", viewModelAssembler.assembleReaction(
                user, patient, drugrefId, type, form.name(), normalizedAtc,
                form.allergyToArchive(), original, request, carlosRx));
        return carlosRx ? "carlosrx/AddReaction2" : "rx/AddReaction2";
    }

    private static void addAllergen(String drugrefId, int type, RxReactionForm form, String normalizedAtc,
            Model model) {
        model.addAttribute("drugrefId", drugrefId);
        model.addAttribute("type", type);
        model.addAttribute("name", form.name());
        model.addAttribute("atc", normalizedAtc);
        model.addAttribute("allergyToArchive", form.allergyToArchive());
    }

    /** The allergy to amend, or {@code null} for a new one. A patient whom the user may not see is refused by the page. */
    private Allergy findOriginal(Integer allergyId, LoggedInInfo user, HttpServletRequest request) {
        RxSessionBean bean = allergyId == null ? null : RxSessionBeanResolver.resolve(request);
        if (bean == null || !RxRequestedPatientAccess.mayAccessPatient(securityInfoManager, user,
                bean.getDemographicNo(), "_allergy", SecurityInfoManager.READ)) {
            return null;
        }
        return allergies.getAllergy(bean.getDemographicNo(), allergyId);
    }

    /**
     * Records an allergy, or a new version of one. The header {@code X-Allergy-Invalid-Field} of a refusal names
     * the field to correct, {@code X-Allergy-Save-Token} says that an earlier attempt may have been saved.
     */
    @PostMapping({"/rx/addAllergy", "/carlosrx/addAllergy"})
    @RequiresPrivilege(value = "_allergy", level = SecurityInfoManager.WRITE)
    public String addAllergy(@RequestParam(name = "ID", defaultValue = "") String drugrefId, @RequestParam int type,
            @ModelAttribute RxAllergyForm form, LoggedInInfo user, HttpServletRequest request,
            HttpServletResponse response) {
        RxPatientData.Patient patient = openedPatient(request, SecurityInfoManager.WRITE);
        // The form names the patient it was drawn for: what was entered never goes to the chart of another one.
        if (!Integer.valueOf(patient.getDemographicNo()).equals(form.formDemographicNo())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        String chartContext = ChartProgramContext.token(request);
        Allergy original = form.allergyToArchive() == null ? null : findAllergy(patient, form.allergyToArchive());
        String refusedField = form.findRefusedField(original);
        if (refusedField != null) {
            response.setHeader("X-Allergy-Invalid-Field", refusedField);
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        HttpSession session = request.getSession(false);
        if (session == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        }
        String fingerprint = AllergySaveTokens.fingerprint(drugrefId, String.valueOf(type), form.toString());
        AllergySaveTokens.Claim claim = AllergySaveTokens.claim(session, form.saveToken(), fingerprint);
        if (claim == AllergySaveTokens.Claim.ALREADY_SAVED) {
            return showList(patient, false, chartContext, request);
        }
        if (claim != AllergySaveTokens.Claim.CLAIMED) {
            // An earlier attempt may have saved: the dialog must not report that nothing is recorded.
            response.setHeader("X-Allergy-Save-Token", "conflict");
            throw new ResponseStatusException(HttpStatus.CONFLICT);
        }
        Allergy allergy;
        try {
            allergy = allergyComposer.compose(drugrefId, type, form, original);
            saveAllergy(allergy, original, patient, user);
            AllergySaveTokens.markSaved(session, form.saveToken());
        } finally {
            AllergySaveTokens.release(session, form.saveToken());
        }
        log(LogConst.ADD, allergy.getId(), patient, user, request);
        if (original != null) {
            log(LogConst.ARCHIVE, original.getId(), patient, user, request);
        }
        boolean comparable = type != AllergyDrugIdentifierResolver.BRAND_TYPE_CODE || !allergy.getAtc().isBlank();
        return showList(patient, !comparable, chartContext, request);
    }

    private void saveAllergy(Allergy allergy, Allergy original, RxPatientData.Patient patient, LoggedInInfo user) {
        boolean saved = original == null ? allergies.addAllergy(user, patient, allergy)
                : allergies.amendAllergy(user, patient, allergy, original.getId());
        if (!saved) {
            throw new ResponseStatusException(HttpStatus.CONFLICT);
        }
    }

    private static String showList(RxPatientData.Patient patient, boolean identifiersUnresolved, String chartContext,
            HttpServletRequest request) {
        return "redirect:" + LocalAddress.of(CarlosRxFilter.route(request, "/rx/showAllergy", "/carlosrx/allergies"))
                .with("demographicNo", patient.getDemographicNo())
                .with("identifiersUnresolved", identifiersUnresolved)
                .withOptional("chartContext", chartContext);
    }

    /** The patient of the request, whose prescriptions have to be open and whom the user may change. */
    private RxPatientData.Patient openedPatient(HttpServletRequest request, String privilege) {
        RxSessionBean bean = RxRequestedPatientAccess.resolveForWrite(securityInfoManager, request, "_allergy", privilege);
        RxPatientData.Patient patient = bean == null ? null
                : RxSessionBeanResolver.resolvePatient(request, bean.getDemographicNo());
        if (patient == null) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        return patient;
    }

    private Allergy findAllergy(RxPatientData.Patient patient, int allergyId) {
        Allergy allergy = allergies.getAllergy(patient.getDemographicNo(), allergyId);
        if (allergy == null) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        return allergy;
    }

    /** Names the allergy by its number: what the patient reacts to is clinical and has no place in the audit log. */
    private static void log(String action, int allergyId, RxPatientData.Patient patient, LoggedInInfo user,
            HttpServletRequest request) {
        LogAction.addLog(user.getLoggedInProviderNo(), action, LogConst.CON_ALLERGY, String.valueOf(allergyId),
                request.getRemoteAddr(), String.valueOf(patient.getDemographicNo()), null);
    }
}
