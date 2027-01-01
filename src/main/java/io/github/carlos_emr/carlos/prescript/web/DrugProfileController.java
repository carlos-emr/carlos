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

    private final SecurityInfoManager securityInfoManager;
    private final MedicationReconciliationService reconciliations;
    private final RxTopLinksViewModelAssembler topLinks;

    DrugProfileController(SecurityInfoManager securityInfoManager, MedicationReconciliationService reconciliations,
            RxTopLinksViewModelAssembler topLinks) {
        this.securityInfoManager = securityInfoManager;
        this.reconciliations = reconciliations;
        this.topLinks = topLinks;
    }

    /** The list of drugs that the prescribing page loads. */
    @GetMapping("/rx/ViewListDrugs")
    public String showList(LoggedInInfo user, HttpServletRequest request) {
        requireRightToPatient(user, request);
        return "rx/ListDrugs";
    }

    @GetMapping("/carlosrx/ViewListDrugs")
    public String showListInCarlosRx(LoggedInInfo user, HttpServletRequest request) {
        requireRightToPatient(user, request);
        return "carlosrx/ListDrugs";
    }

    /** The time line. Its own form sends the chosen drugs in a POST, so that they do not stand in the address. */
    @GetOrPostMapping("/rx/ViewChartDrugProfile")
    public String showTimeLine(LoggedInInfo user, HttpServletRequest request) {
        requireRightToPatient(user, request);
        return "rx/chartDrugProfile";
    }

    @GetOrPostMapping("/carlosrx/ViewChartDrugProfile")
    public String showTimeLineInCarlosRx(LoggedInInfo user, HttpServletRequest request) {
        requireRightToPatient(user, request);
        return "carlosrx/chartDrugProfile";
    }

    /** The directions that the patient got before for the drug of a card. */
    @GetMapping("/rx/ViewDisplayMedHistory")
    public String showEarlierDirections(LoggedInInfo user, HttpServletRequest request) {
        requireRightToPatient(user, request);
        return "rx/displayMedHistory";
    }

    @GetMapping("/carlosrx/ViewDisplayMedHistory")
    public String showEarlierDirectionsInCarlosRx(LoggedInInfo user, HttpServletRequest request) {
        requireRightToPatient(user, request);
        return "carlosrx/displayMedHistory";
    }

    /** The list for the printer, which the messenger attaches as a PDF too. */
    @GetMapping("/rx/ViewPrintDrugProfile2")
    public String showForPrint(LoggedInInfo user, HttpServletRequest request) {
        requireRightToPatient(user, request);
        return "rx/PrintDrugProfile2";
    }

    @GetMapping("/carlosrx/ViewPrintDrugProfile2")
    public String showForPrintInCarlosRx(LoggedInInfo user, HttpServletRequest request) {
        requireRightToPatient(user, request);
        return "carlosrx/PrintDrugProfile2";
    }

    /** When a prescription was printed, faxed or given again. */
    @GetMapping("/rx/ViewShowPreviousPrints")
    public String showEarlierPrints(LoggedInInfo user, HttpServletRequest request) {
        requireRightToPatient(user, request);
        return "rx/ShowPreviousPrints";
    }

    @GetMapping("/carlosrx/ViewShowPreviousPrints")
    public String showEarlierPrintsInCarlosRx(LoggedInInfo user, HttpServletRequest request) {
        requireRightToPatient(user, request);
        return "carlosrx/ShowPreviousPrints";
    }

    /** All prescriptions of one drug, which can be prescribed again from here. */
    @GetMapping("/rx/ViewStaticScript2")
    public String showPrescriptionsOfDrug(LoggedInInfo user, HttpServletRequest request) {
        requireRightToPatient(user, request);
        return "rx/StaticScript2";
    }

    @GetMapping("/carlosrx/ViewStaticScript2")
    public String showPrescriptionsOfDrugInCarlosRx(LoggedInInfo user, HttpServletRequest request) {
        requireRightToPatient(user, request);
        return "carlosrx/StaticScript2";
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

    @GetOrPostMapping("/carlosrx/ViewTopLinks")
    @RequiresPrivilege("_newCasemgmt.doctorName")
    public String showTopLinksInCarlosRx() {
        return "carlosrx/TopLinks";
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

    private void requireRightToPatient(LoggedInInfo user, HttpServletRequest request) {
        RxRequestedPatientAccess.require(securityInfoManager, user, request, "_rx", "r");
    }
}
