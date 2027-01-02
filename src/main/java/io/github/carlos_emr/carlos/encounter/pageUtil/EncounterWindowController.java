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
 * Modifications by CARLOS Contributors, 2026: rewritten from ViewClinical2Action.java.
 */

package io.github.carlos_emr.carlos.encounter.pageUtil;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.demographic.NamedPatientAccess;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.PatientRecordAccess;

/** The windows of an encounter that show a page or print a retained chart revision, and what all pages say about the program. */
@Controller
@RequiresPrivilege("_eChart")
public class EncounterWindowController {

    private static final String ECHART_SECURITY_REDIRECT = "redirect:/securityError?type=_eChart";
    private static final String FORM_SECURITY_REDIRECT = "redirect:/securityError?type=_form";

    private final NamedPatientAccess patients;
    private final SecurityInfoManager securityInfoManager;
    private final CarlosEncounterErrorViewModelAssembler errorAssembler;
    private final CarlosFormListViewModelAssembler formListAssembler;
    private final CarlosEchartHistoryPrintViewModelAssembler echartHistoryPrintAssembler;
    private final CarlosEncounterPrintViewModelAssembler encounterPrintAssembler;

    /**
     * Creates the controller with patient access checking, security evaluation, and view-model assemblers.
     *
     * @param patients                    NamedPatientAccess validates patient parameters and chart locks
     * @param securityInfoManager         SecurityInfoManager verifies patient-scoped privileges
     * @param errorAssembler              CarlosEncounterErrorViewModelAssembler builds {@code error.jsp} page data
     * @param formListAssembler           CarlosFormListViewModelAssembler builds {@code formlist.jsp} page data
     * @param echartHistoryPrintAssembler CarlosEchartHistoryPrintViewModelAssembler builds {@code echarthistoryprint.jsp} page data
     * @param encounterPrintAssembler     CarlosEncounterPrintViewModelAssembler builds {@code encounterPrint.jsp} page data
     */
    public EncounterWindowController(
            NamedPatientAccess patients,
            SecurityInfoManager securityInfoManager,
            CarlosEncounterErrorViewModelAssembler errorAssembler,
            CarlosFormListViewModelAssembler formListAssembler,
            CarlosEchartHistoryPrintViewModelAssembler echartHistoryPrintAssembler,
            CarlosEncounterPrintViewModelAssembler encounterPrintAssembler) {
        this.patients = patients;
        this.securityInfoManager = securityInfoManager;
        this.errorAssembler = errorAssembler;
        this.formListAssembler = formListAssembler;
        this.echartHistoryPrintAssembler = echartHistoryPrintAssembler;
        this.encounterPrintAssembler = encounterPrintAssembler;
    }

    @GetMapping("/encounter/ViewAbout")
    public String about(HttpServletRequest request, LoggedInInfo user, Model model) {
        patients.require(request, user);
        model.addAttribute("page", new AboutViewModel(CarlosProperties.getBuildDate(), CarlosProperties.getBuildTag()));
        return "encounter/About";
    }

    @GetMapping("/encounter/ViewHelp")
    public String help(HttpServletRequest request, LoggedInInfo user) {
        patients.require(request, user);
        return "encounter/Help";
    }

    @GetMapping("/encounter/ViewLicense")
    public String license(HttpServletRequest request, LoggedInInfo user) {
        patients.require(request, user);
        return "encounter/License";
    }

    @GetMapping("/encounter/ViewError")
    public String error(HttpServletRequest request, LoggedInInfo user, Model model) {
        patients.require(request, user);
        model.addAttribute("page", errorAssembler.assemble());
        return "encounter/error";
    }

    @GetMapping("/encounter/ViewFormlist")
    public String forms(
            @RequestParam(name = "demographic_no", required = false) String demoNo,
            @RequestParam(name = "provider_no", required = false) String provNo,
            @RequestParam(name = "limit1", required = false) String limit1,
            @RequestParam(name = "limit2", required = false) String limit2,
            HttpServletRequest request,
            LoggedInInfo user,
            Model model) {
        patients.require(request, user);
        String patient = PatientRecordAccess.canonicalizePositiveDemographicNo(demoNo);
        if (patient == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        try {
            model.addAttribute("page",
                    formListAssembler.assemble(user, request.getContextPath(), patient, provNo, limit1, limit2));
        } catch (SecurityException noAccess) {
            return FORM_SECURITY_REDIRECT;
        }
        return "encounter/formlist";
    }

    @GetMapping("/encounter/ViewEcharthistoryprint")
    public String printOlderChart(
            @RequestParam(name = "echartid", required = false) String echartid,
            HttpServletRequest request,
            LoggedInInfo user,
            Model model) {
        patients.require(request, user);
        String printedPatient = requirePrintedPatient(request);
        if (!canReadPatientChart(user, printedPatient)) {
            return ECHART_SECURITY_REDIRECT;
        }
        model.addAttribute("page", echartHistoryPrintAssembler.assemble(user, printedPatient, echartid));
        return "encounter/echarthistoryprint";
    }

    @GetMapping("/encounter/ViewEncounterPrint")
    public String printEncounter(
            @RequestParam(name = "echartid", required = false) String echartid,
            HttpServletRequest request,
            LoggedInInfo user,
            Model model) {
        patients.require(request, user);
        String printedPatient = requirePrintedPatient(request);
        if (!canReadPatientChart(user, printedPatient)) {
            return ECHART_SECURITY_REDIRECT;
        }
        model.addAttribute("page", encounterPrintAssembler.assemble(user, printedPatient, echartid));
        return "encounter/encounterPrint";
    }

    private static String requirePrintedPatient(HttpServletRequest request) {
        try {
            return EncounterPatientContext.requireDemographicNo(request);
        } catch (IllegalArgumentException invalidPatient) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, invalidPatient.getMessage());
        }
    }

    private boolean canReadPatientChart(LoggedInInfo user, String printedPatient) {
        return securityInfoManager.hasPrivilege(user, "_eChart", SecurityInfoManager.READ, printedPatient)
                && securityInfoManager.isAllowedAccessToPatientRecord(user, Integer.valueOf(printedPatient));
    }
}
