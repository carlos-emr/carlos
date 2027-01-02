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
 * Modifications by CARLOS Contributors, 2026: rewritten from ViewClinical2Action.java and
 * ViewFlowSheetPrint2Action.java.
 */

package io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil;

import java.util.Hashtable;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.commn.dao.FlowSheetCustomizationDao;
import io.github.carlos_emr.carlos.commn.model.FlowSheetCustomization;
import io.github.carlos_emr.carlos.demographic.NamedPatientAccess;
import io.github.carlos_emr.carlos.demographic.PatientHeaderViewModelAssembler;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.MeasurementFlowSheet;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.MeasurementTemplateFlowSheetConfig;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.util.OscarRoleObjectPrivilege;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.PatientRecordAccess;

/** The flowsheets of a patient, and the pages that change what a flowsheet shows. */
@Controller
@RequiresPrivilege("_eChart")
public class FlowsheetWindowController {

    private final NamedPatientAccess patients;
    private final SecurityInfoManager security;
    private final FlowSheetCustomizationDao flowSheetCustomizationDao;
    private final PatientHeaderViewModelAssembler patientHeaders;
    private final CarlosTemplateFlowsheetPrintViewModelAssembler printViewModels;
    private final CarlosAddMeasurementDataViewModelAssembler addMeasurementViewModels;
    private final CarlosEditFlowsheetViewModelAssembler editFlowsheetViewModels;
    private final CarlosUpdateFlowsheetViewModelAssembler updateFlowsheetViewModels;
    private final CarlosNewFlowsheetViewModelAssembler newFlowsheetViewModels;
    private final CarlosTemplateFlowsheetViewModelAssembler templateFlowsheetViewModels;
    private final CarlosHealthTrackerViewModelAssembler healthTrackerViewModels;

    public FlowsheetWindowController(NamedPatientAccess patients, SecurityInfoManager security,
                                     FlowSheetCustomizationDao flowSheetCustomizationDao,
                                     PatientHeaderViewModelAssembler patientHeaders,
                                     CarlosTemplateFlowsheetPrintViewModelAssembler printViewModels,
                                     CarlosAddMeasurementDataViewModelAssembler addMeasurementViewModels,
                                     CarlosEditFlowsheetViewModelAssembler editFlowsheetViewModels,
                                     CarlosUpdateFlowsheetViewModelAssembler updateFlowsheetViewModels,
                                     CarlosNewFlowsheetViewModelAssembler newFlowsheetViewModels,
                                     CarlosTemplateFlowsheetViewModelAssembler templateFlowsheetViewModels,
                                     CarlosHealthTrackerViewModelAssembler healthTrackerViewModels) {
        this.patients = patients;
        this.security = security;
        this.flowSheetCustomizationDao = flowSheetCustomizationDao;
        this.patientHeaders = patientHeaders;
        this.printViewModels = printViewModels;
        this.addMeasurementViewModels = addMeasurementViewModels;
        this.editFlowsheetViewModels = editFlowsheetViewModels;
        this.updateFlowsheetViewModels = updateFlowsheetViewModels;
        this.newFlowsheetViewModels = newFlowsheetViewModels;
        this.templateFlowsheetViewModels = templateFlowsheetViewModels;
        this.healthTrackerViewModels = healthTrackerViewModels;
    }

    @GetMapping("/encounter/oscarMeasurements/ViewTemplateFlowSheet")
    public String flowsheet(HttpServletRequest request, LoggedInInfo user, Model model) {
        patients.require(request, user);
        String demographicNo = OscarRoleObjectPrivilege.canonicalizePositiveDemographicNo(
                request.getParameter("demographic_no"));
        String temp = request.getParameter("template");
        MeasurementFlowSheet mFlowsheet = null;
        if (user != null && user.getLoggedInProviderNo() != null
                && demographicNo != null && temp != null && !temp.isBlank()
                && OscarRoleObjectPrivilege.hasPrivilegeWithOptionalOverride(
                        security, user, "_flowsheet", "_flowsheet." + temp, SecurityInfoManager.READ, demographicNo)
                && security.isAllowedAccessToPatientRecord(user, Integer.parseInt(demographicNo))) {
            String providerNo = user.getLoggedInProviderNo();
            int patient = Integer.parseInt(demographicNo);
            List<FlowSheetCustomization> custList =
                    flowSheetCustomizationDao.getFlowSheetCustomizations(temp, providerNo, patient);
            if (custList == null) {
                custList = List.of();
            }
            mFlowsheet = MeasurementTemplateFlowSheetConfig.getInstance()
                    .getFlowSheet(temp, providerNo, patient, custList);
        }
        model.addAttribute("page", templateFlowsheetViewModels.assemble(request, user, mFlowsheet));
        return "encounter/oscarMeasurements/TemplateFlowSheet";
    }

    @GetMapping("/encounter/oscarMeasurements/ViewHealthTracker")
    public String healthTracker(HttpServletRequest request, LoggedInInfo user, Model model) {
        patients.require(request, user);
        model.addAttribute("patientHeader", patientHeaders.assemble(request));
        MeasurementFlowSheet mFlowsheet = null;
        MeasurementTemplateFlowSheetConfig templateConfig = null;
        Map<String, MeasurementFlowSheet> systemFlowsheets = Map.of();
        if (canLoadHealthTracker(request, user)) {
            String providerNo = user.getLoggedInProviderNo();
            int demographicNoInt = Integer.parseInt(
                    OscarRoleObjectPrivilege.canonicalizePositiveDemographicNo(request.getParameter("demographic_no")));
            String temp = request.getParameter("template");
            if (temp == null || temp.isBlank()) {
                temp = "tracker";
            }
            List<FlowSheetCustomization> custList =
                    flowSheetCustomizationDao.getFlowSheetCustomizations(temp, providerNo, demographicNoInt);
            if (custList == null) {
                custList = List.of();
            }
            templateConfig = MeasurementTemplateFlowSheetConfig.getInstance();
            mFlowsheet = templateConfig.getFlowSheet(temp, providerNo, demographicNoInt, custList);
            if (mFlowsheet != null) {
                systemFlowsheets = new LinkedHashMap<>();
                Hashtable<String, String> displayNames = templateConfig.getFlowsheetDisplayNames();
                if (displayNames != null) {
                    for (String name : displayNames.keySet()) {
                        MeasurementFlowSheet candidate = templateConfig.getFlowSheet(name);
                        if (candidate != null) {
                            systemFlowsheets.put(name, candidate);
                        }
                    }
                }
            }
        }
        model.addAttribute("page", healthTrackerViewModels.assemble(
                request, user, mFlowsheet, templateConfig, systemFlowsheets));
        return "encounter/oscarMeasurements/HealthTracker";
    }

    @GetOrPostMapping("/encounter/oscarMeasurements/ViewTemplateFlowSheetPrint")
    public String print(@RequestParam(name = "demographic_no") String patient,
                        HttpServletRequest request, LoggedInInfo user, Model model) {
        if (PatientRecordAccess.canonicalizePositiveDemographicNo(patient) == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        HttpSession session = request.getSession(false);
        if (session == null || session.getAttribute("user") == null || session.getAttribute("userrole") == null) {
            return "redirect:" + LocalAddress.of("/logoutPage");
        }
        PatientRecordAccess.require(security, user, patient, "_eChart", "r");
        PatientRecordAccess.require(security, user, patient, "_flowsheet", "r");
        String templateName = request.getParameter("template");
        MeasurementFlowSheet mFlowsheet = null;
        if (templateName != null && !templateName.isBlank()) {
            CarlosHealthTrackerReturn.fromRequest(request);
            int patientId = Integer.parseInt(patient);
            String providerNo = user.getLoggedInProviderNo();
            List<FlowSheetCustomization> customizations =
                    flowSheetCustomizationDao.getFlowSheetCustomizations(templateName, providerNo, patientId);
            if (customizations == null) {
                customizations = List.of();
            }
            mFlowsheet = MeasurementTemplateFlowSheetConfig.getInstance()
                    .getFlowSheet(templateName, providerNo, patientId, customizations);
        }
        model.addAttribute("page", printViewModels.assemble(request, user, patient, mFlowsheet));
        return "encounter/oscarMeasurements/TemplateFlowSheetPrint";
    }

    @GetMapping("/encounter/oscarMeasurements/ViewAddMeasurementData")
    public String newReading(HttpServletRequest request, LoggedInInfo user, Locale locale, Model model) {
        requireParameters(request, "demographic_no");
        patients.require(request, user);
        HttpSession session = request.getSession(false);
        if (session == null || session.getAttribute("user") == null) {
            return "redirect:" + LocalAddress.of("/logoutPage");
        }
        String templateName = request.getParameter("template");
        MeasurementFlowSheet mFlowsheet = null;
        if (templateName != null && !templateName.isBlank()) {
            int demoId = Integer.parseInt(request.getParameter("demographic_no"));
            mFlowsheet = MeasurementTemplateFlowSheetConfig.getInstance()
                    .getFlowSheet(templateName, user.getLoggedInProviderNo(), demoId);
        }
        model.addAttribute("page", addMeasurementViewModels.assemble(request, user, locale, mFlowsheet));
        return "encounter/oscarMeasurements/AddMeasurementData";
    }

    @GetMapping("/encounter/oscarMeasurements/adminFlowsheet/ViewEditFlowsheet")
    public String customization(HttpServletRequest request, LoggedInInfo user, Model model) {
        patients.require(request, user);
        if (!security.hasPrivilege(user, "_flowsheet", SecurityInfoManager.WRITE, null)) {
            return "redirect:" + LocalAddress.of("/securityError").with("type", "_flowsheet");
        }
        CarlosHealthTrackerReturn.fromRequest(request);
        String flowsheet = CarlosEditFlowsheetViewModelAssembler.resolveFlowsheet(request, null);
        String demographic = CarlosEditFlowsheetViewModelAssembler.resolveDemographic(request, null);
        boolean hasErrorMessage = request.getAttribute("errorMessage") != null;
        boolean hasDemographic = demographic != null && !demographic.isEmpty();
        boolean demographicIsNumeric = !hasDemographic || demographic.matches("\\d+");
        MeasurementTemplateFlowSheetConfig templateConfig = null;
        MeasurementFlowSheet savedFlowsheet = null;
        MeasurementFlowSheet mFlowsheet = null;
        List<FlowSheetCustomization> custList = List.of();
        boolean forAllPatients = false;
        boolean forProvider = false;
        if (!flowsheet.isEmpty() && !(hasDemographic && !demographicIsNumeric && !hasErrorMessage)) {
            String providerNo = user.getLoggedInProviderNo();
            Integer flowsheetPatient = hasDemographic && demographicIsNumeric ? Integer.valueOf(demographic) : null;
            templateConfig = MeasurementTemplateFlowSheetConfig.getInstance();
            savedFlowsheet = templateConfig.getFlowSheet(flowsheet, providerNo, flowsheetPatient);
            if (savedFlowsheet != null) {
                String scope = request.getParameter("scope");
                if ("clinic".equals(scope)) {
                    custList = flowSheetCustomizationDao.getFlowSheetCustomizations(flowsheet);
                } else if (flowsheetPatient == null) {
                    custList = flowSheetCustomizationDao.getFlowSheetCustomizations(flowsheet, providerNo);
                } else {
                    custList = flowSheetCustomizationDao.getFlowSheetCustomizations(flowsheet, providerNo, flowsheetPatient);
                }
                if (custList == null) {
                    custList = List.of();
                }
                forAllPatients = templateConfig.getFlowSheet(flowsheet) != null;
                forProvider = flowsheetPatient == null
                        || templateConfig.getFlowSheet(flowsheet, providerNo, null) != null;
                mFlowsheet = templateConfig.getFlowSheet(flowsheet, providerNo, flowsheetPatient, custList);
            }
        }
        model.addAttribute("patientHeader", patientHeaders.assemble(request));
        model.addAttribute("page", editFlowsheetViewModels.assemble(
                request, user, null, null, null,
                savedFlowsheet, mFlowsheet, custList, forAllPatients, forProvider, templateConfig));
        return "encounter/oscarMeasurements/adminFlowsheet/EditFlowsheet";
    }

    @GetMapping("/encounter/oscarMeasurements/adminFlowsheet/ViewUpdateFlowsheet")
    public String customizedMeasurement(HttpServletRequest request, LoggedInInfo user, Locale locale, Model model) {
        requireParameters(request, "flowsheet", "measurement");
        patients.require(request, user);
        HttpSession session = request.getSession(false);
        if (session == null || session.getAttribute("user") == null || session.getAttribute("userrole") == null) {
            return "redirect:" + LocalAddress.of("/logoutPage");
        }
        if (!security.hasPrivilege(user, "_flowsheet", SecurityInfoManager.WRITE, null)) {
            return "redirect:" + LocalAddress.of("/securityError").with("type", "_flowsheet");
        }
        CarlosHealthTrackerReturn.fromRequest(request);
        String flowsheet = request.getParameter("flowsheet");
        String demographic = request.getParameter("demographic");
        String scope = request.getParameter("scope");
        String providerNo = user.getLoggedInProviderNo();
        Integer flowsheetPatient = null;
        if (demographic != null && !demographic.isEmpty()) {
            try {
                flowsheetPatient = Integer.parseInt(demographic);
            } catch (NumberFormatException invalid) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
            }
        }
        List<FlowSheetCustomization> custList;
        if ("clinic".equals(scope)) {
            custList = flowSheetCustomizationDao.getFlowSheetCustomizations(flowsheet);
        } else if (flowsheetPatient == null) {
            custList = flowSheetCustomizationDao.getFlowSheetCustomizations(flowsheet, providerNo);
        } else {
            custList = flowSheetCustomizationDao.getFlowSheetCustomizations(flowsheet, providerNo, flowsheetPatient);
        }
        if (custList == null) {
            custList = List.of();
        }
        MeasurementFlowSheet mFlowsheet = MeasurementTemplateFlowSheetConfig.getInstance()
                .getFlowSheet(flowsheet, providerNo, flowsheetPatient, custList);
        model.addAttribute("patientHeader", patientHeaders.assemble(request));
        model.addAttribute("page", updateFlowsheetViewModels.assemble(request, user, locale, mFlowsheet));
        return "encounter/oscarMeasurements/adminFlowsheet/UpdateFlowsheet";
    }

    @GetMapping("/encounter/oscarMeasurements/adminFlowsheet/ViewNewFlowsheet")
    @RequiresPrivilege(value = {"_admin", "_admin.flowsheet"}, level = SecurityInfoManager.WRITE)
    public String newFlowsheet(HttpServletRequest request, Model model) {
        model.addAttribute("page", newFlowsheetViewModels.assemble(request, null, null));
        return "encounter/oscarMeasurements/adminFlowsheet/NewFlowsheet";
    }

    private boolean canLoadHealthTracker(HttpServletRequest request, LoggedInInfo user) {
        try {
            HealthTrackerVisit.fromRequest(request);
        } catch (IllegalArgumentException invalidVisit) {
            return false;
        }
        if (user == null || user.getLoggedInProviderNo() == null) {
            return false;
        }
        String canonicalDemoNo = OscarRoleObjectPrivilege.canonicalizePositiveDemographicNo(
                request.getParameter("demographic_no"));
        if (canonicalDemoNo == null) {
            return false;
        }
        String temp = request.getParameter("template");
        if (temp == null || temp.isBlank()) {
            temp = "tracker";
        }
        return OscarRoleObjectPrivilege.hasPrivilegeWithOptionalOverride(
                        security, user, "_flowsheet", "_flowsheet." + temp, SecurityInfoManager.READ, canonicalDemoNo)
                && security.isAllowedAccessToPatientRecord(user, Integer.parseInt(canonicalDemoNo));
    }

    /** The page itself reads them, and cannot be drawn without them. */
    private static void requireParameters(HttpServletRequest request, String... names) {
        for (String name : names) {
            if (request.getParameter(name) == null) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
            }
        }
    }
}
