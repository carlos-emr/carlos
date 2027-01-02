/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.prescript.web;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresSignIn;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.prescript.gate.RxRequestedPatientAccess;
import io.github.carlos_emr.carlos.prescript.pageUtil.RxSessionBeanResolver;
import io.github.carlos_emr.carlos.prescript.service.MedicationReconciliationService;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * The pages about the drugs of one patient. Each shows the patient whom the request names, never the one who was
 * opened last (#3875, #3908), and CARLOS Rx has its own page for each.
 *
 * @since 2026-12-31
 */
@Controller
@RequiresPrivilege("_rx")
public class DrugProfileController {

    private static final String REDIRECT_RX_ERROR = "redirect:/rx/error.html";
    private static final String REDIRECT_CARLOSRX_ERROR = "redirect:/carlosrx/error.html";
    private static final String REDIRECT_LOGOUT = "redirect:/logoutPage";

    private final SecurityInfoManager securityInfoManager;
    private final MedicationReconciliationService reconciliations;
    private final RxTopLinksViewModelAssembler topLinks;
    private final RxTopLinks2ViewModelAssembler topLinks2;
    private final MedicationListViewModelAssembler medicationLists;
    private final DrugProfilePrintViewModelAssembler printProfiles;
    private final PreviousPrintsViewModelAssembler previousPrints;
    private final StaticScriptViewModelAssembler staticScripts;
    private final ChartDrugProfileViewModelAssembler chartProfiles;
    private final MedHistoryViewModelAssembler medHistories;

    DrugProfileController(SecurityInfoManager securityInfoManager,
            MedicationReconciliationService reconciliations,
            RxTopLinksViewModelAssembler topLinks,
            RxTopLinks2ViewModelAssembler topLinks2,
            MedicationListViewModelAssembler medicationLists,
            DrugProfilePrintViewModelAssembler printProfiles,
            PreviousPrintsViewModelAssembler previousPrints,
            StaticScriptViewModelAssembler staticScripts,
            ChartDrugProfileViewModelAssembler chartProfiles,
            MedHistoryViewModelAssembler medHistories) {
        this.securityInfoManager = securityInfoManager;
        this.reconciliations = reconciliations;
        this.topLinks = topLinks;
        this.topLinks2 = topLinks2;
        this.medicationLists = medicationLists;
        this.printProfiles = printProfiles;
        this.previousPrints = previousPrints;
        this.staticScripts = staticScripts;
        this.chartProfiles = chartProfiles;
        this.medHistories = medHistories;
    }

    /** The list of drugs that the prescribing page loads. */
    @GetMapping("/rx/ViewListDrugs")
    public String showList(LoggedInInfo user, HttpServletRequest request, Model model) {
        requireRightToPatient(user, request);
        if (readyOrThrow(medicationLists.assemble(user, request, false), model)) {
            return "rx/ListDrugs";
        }
        return REDIRECT_RX_ERROR;
    }

    @GetMapping("/carlosrx/ViewListDrugs")
    public String showListInCarlosRx(LoggedInInfo user, HttpServletRequest request, Model model) {
        requireRightToPatient(user, request);
        if (readyOrThrow(medicationLists.assemble(user, request, true), model)) {
            return "carlosrx/ListDrugs";
        }
        return REDIRECT_CARLOSRX_ERROR;
    }

    /** The time line. Its own form sends the chosen drugs in a POST, so that they do not stand in the address. */
    @GetOrPostMapping("/rx/ViewChartDrugProfile")
    public String showTimeLine(LoggedInInfo user, HttpServletRequest request, Model model) {
        requireRightToPatient(user, request);
        ChartDrugProfileViewModel view = timelineReadyOrThrow(chartProfiles.assemble(user, request), model);
        model.addAttribute("timelineView", view.timelineView());
        return "rx/chartDrugProfile";
    }

    @GetOrPostMapping("/carlosrx/ViewChartDrugProfile")
    public String showTimeLineInCarlosRx(LoggedInInfo user, HttpServletRequest request, Model model) {
        requireRightToPatient(user, request);
        ChartDrugProfileViewModel view = timelineReadyOrThrow(chartProfiles.assemble(user, request), model);
        model.addAttribute("timelineView", view.timelineView());
        return "carlosrx/chartDrugProfile";
    }

    /** The directions that the patient got before for the drug of a card. */
    @GetMapping("/rx/ViewDisplayMedHistory")
    public String showEarlierDirections(LoggedInInfo user, HttpServletRequest request, Model model) {
        requireRightToPatient(user, request);
        model.addAttribute("page", medHistories.assemble(user, request, false));
        return "rx/displayMedHistory";
    }

    @GetMapping("/carlosrx/ViewDisplayMedHistory")
    public String showEarlierDirectionsInCarlosRx(LoggedInInfo user, HttpServletRequest request,
            HttpServletResponse response, Model model) {
        requireRightToPatient(user, request);
        MedHistoryViewModel view = medHistories.assemble(user, request, true);
        if (view.serverError()) {
            response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
        }
        model.addAttribute("page", view);
        return "carlosrx/displayMedHistory";
    }

    /** The list for the printer, which the messenger attaches as a PDF too. */
    @GetMapping("/rx/ViewPrintDrugProfile2")
    public String showForPrint(LoggedInInfo user, HttpServletRequest request, Model model) {
        requireRightToPatient(user, request);
        if (readyOrThrow(printProfiles.assemble(user, request, false), model)) {
            return "rx/PrintDrugProfile2";
        }
        return REDIRECT_RX_ERROR;
    }

    @GetMapping("/carlosrx/ViewPrintDrugProfile2")
    public String showForPrintInCarlosRx(LoggedInInfo user, HttpServletRequest request, Model model) {
        requireRightToPatient(user, request);
        if (readyOrThrow(printProfiles.assemble(user, request, true), model)) {
            return "carlosrx/PrintDrugProfile2";
        }
        return REDIRECT_CARLOSRX_ERROR;
    }

    /** When a prescription was printed, faxed or given again. */
    @GetMapping("/rx/ViewShowPreviousPrints")
    public String showEarlierPrints(LoggedInInfo user, HttpServletRequest request, Model model) {
        requireRightToPatient(user, request);
        if (readyOrThrow(previousPrints.assemble(user, request, false), model)) {
            return "rx/ShowPreviousPrints";
        }
        return REDIRECT_RX_ERROR;
    }

    @GetMapping("/carlosrx/ViewShowPreviousPrints")
    public String showEarlierPrintsInCarlosRx(LoggedInInfo user, HttpServletRequest request, Model model) {
        requireRightToPatient(user, request);
        if (readyOrThrow(previousPrints.assemble(user, request, true), model)) {
            return "carlosrx/ShowPreviousPrints";
        }
        return REDIRECT_CARLOSRX_ERROR;
    }

    /** All prescriptions of one drug, which can be prescribed again from here. */
    @GetMapping("/rx/ViewStaticScript2")
    public String showPrescriptionsOfDrug(LoggedInInfo user, HttpServletRequest request, Model model) {
        requireRightToPatient(user, request);
        DrugProfileOutcome<StaticScriptViewModel> outcome = staticScripts.assemble(user, request, false);
        if (outcome instanceof DrugProfileOutcome.Ready(StaticScriptViewModel value)) {
            model.addAttribute("page", value);
            return "rx/StaticScript2";
        }
        if (outcome instanceof DrugProfileOutcome.Redirect(String target)
                && "/logoutPage".equals(target)) {
            return REDIRECT_LOGOUT;
        }
        return REDIRECT_RX_ERROR;
    }

    @GetMapping("/carlosrx/ViewStaticScript2")
    public String showPrescriptionsOfDrugInCarlosRx(LoggedInInfo user, HttpServletRequest request, Model model) {
        requireRightToPatient(user, request);
        DrugProfileOutcome<StaticScriptViewModel> outcome = staticScripts.assemble(user, request, true);
        if (outcome instanceof DrugProfileOutcome.Ready(StaticScriptViewModel value)) {
            model.addAttribute("page", value);
            return "carlosrx/StaticScript2";
        }
        if (outcome instanceof DrugProfileOutcome.Redirect(String target)
                && "/logoutPage".equals(target)) {
            return REDIRECT_LOGOUT;
        }
        return REDIRECT_CARLOSRX_ERROR;
    }

    /**
     * The bar above the prescriptions: title, name, sex, age, phone number and doctor of the patient, as the request
     * gives them. No page of CARLOS opens it; the address stays for pages that clinics have written (#5340).
     */
    @GetOrPostMapping("/rx/ViewTopLinks")
    @RequiresPrivilege("_newCasemgmt.doctorName")
    public String showTopLinks(LoggedInInfo user, HttpServletRequest request, Model model) {
        model.addAttribute("rxTopLinks", topLinks.assemble(user, request));
        return "rx/TopLinks";
    }

    /** Shared header fragment included by authorized Rx and allergy pages. */
    @GetOrPostMapping("/rx/TopLinksFragment")
    @RequiresSignIn("shared prescription header fragment included by authorized rx and allergy pages")
    public String showTopLinksFragment(LoggedInInfo user, HttpServletRequest request, Model model) {
        model.addAttribute("rxTopLinks", topLinks.assemble(user, request));
        return "rx/TopLinks";
    }

    /** Shared CARLOS Rx header bar rendered for callers with {@code _newCasemgmt.doctorName}. */
    @GetOrPostMapping("/carlosrx/ViewTopLinks")
    @RequiresPrivilege("_newCasemgmt.doctorName")
    public String showTopLinksInCarlosRx(LoggedInInfo user, HttpServletRequest request, Model model) {
        model.addAttribute("rxTopLinks", topLinks.assemble(user, request));
        return "carlosrx/TopLinks";
    }

    /** Shared header fragment included by authorized CARLOS Rx and allergy pages. */
    @GetOrPostMapping("/carlosrx/TopLinksFragment")
    @RequiresSignIn("shared prescription header fragment included by authorized carlosrx and allergy pages")
    public String showTopLinksFragmentInCarlosRx(LoggedInInfo user, HttpServletRequest request, Model model) {
        model.addAttribute("rxTopLinks", topLinks.assemble(user, request));
        return "carlosrx/TopLinks";
    }

    /** Prescribing workspace header fragment for classic Rx. */
    @GetMapping("/rx/TopLinks2Fragment")
    public String showTopLinks2Fragment(LoggedInInfo user, HttpServletRequest request, Model model) {
        requireRightToPatient(user, request);
        if (readyOrThrow(topLinks2.assemble(user, request, false), model)) {
            return "forward:/WEB-INF/jsp/rx/TopLinks2.jspf";
        }
        return REDIRECT_RX_ERROR;
    }

    /** Prescribing workspace header fragment for CARLOS Rx. */
    @GetMapping("/carlosrx/TopLinks2Fragment")
    public String showTopLinks2FragmentInCarlosRx(LoggedInInfo user, HttpServletRequest request, Model model) {
        requireRightToPatient(user, request);
        if (readyOrThrow(topLinks2.assemble(user, request, true), model)) {
            return "forward:/WEB-INF/jsp/carlosrx/TopLinks2.jspf";
        }
        return REDIRECT_CARLOSRX_ERROR;
    }

    /** Records that the drugs of the patient have been compared with what the patient takes. */
    @PostMapping({"/rx/ViewCompleteMedRec", "/carlosrx/ViewCompleteMedRec"})
    @RequiresPrivilege(value = "_measurement", level = SecurityInfoManager.WRITE)
    public void completeReconciliation(LoggedInInfo user, HttpServletRequest request, HttpServletResponse response) {
        String named = request.getParameter("demographicNo");
        int demographicNo = RxSessionBeanResolver.requestedDemographicNo(request);
        if (named == null || !named.matches("[0-9]{1,10}") || demographicNo <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        RxRequestedPatientAccess.requirePatient(securityInfoManager, user, demographicNo, "_measurement", "w");
        reconciliations.recordCompletion(user, demographicNo);
        response.setStatus(HttpServletResponse.SC_NO_CONTENT);
    }

    private static ChartDrugProfileViewModel timelineReadyOrThrow(
            DrugProfileOutcome<ChartDrugProfileViewModel> outcome, Model model) {
        return switch (outcome) {
            case DrugProfileOutcome.Ready(ChartDrugProfileViewModel value) -> {
                model.addAttribute("page", value);
                yield value;
            }
            case DrugProfileOutcome.Error(int status) ->
                    throw new ResponseStatusException(HttpStatus.valueOf(status));
            case DrugProfileOutcome.Redirect(String ignored) ->
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        };
    }

    private static <T> boolean readyOrThrow(DrugProfileOutcome<T> outcome, Model model) {
        return switch (outcome) {
            case DrugProfileOutcome.Ready(T value) -> {
                model.addAttribute("page", value);
                yield true;
            }
            case DrugProfileOutcome.Redirect(String ignored) -> false;
            case DrugProfileOutcome.Error(int status) ->
                    throw new ResponseStatusException(HttpStatus.valueOf(status));
        };
    }

    private void requireRightToPatient(LoggedInInfo user, HttpServletRequest request) {
        RxRequestedPatientAccess.require(securityInfoManager, user, request, "_rx", "r");
    }
}
