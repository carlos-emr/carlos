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
 * Modifications by CARLOS Contributors, 2026: rewritten from FlowSheetCustom2Action.java.
 */
package io.github.carlos_emr.carlos.commn.web;

import java.util.List;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.commn.dao.FlowSheetCustomizationDao;
import io.github.carlos_emr.carlos.commn.model.FlowSheetCustomization;
import io.github.carlos_emr.carlos.commn.service.FlowsheetCreationService;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.MeasurementFlowSheet;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.MeasurementTemplateFlowSheetConfig;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.CarlosEditFlowsheetViewModelAssembler;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.CarlosHealthTrackerReturn;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.CarlosNewFlowsheetViewModelAssembler;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/** Administration: a new flowsheet for the clinic. It has no measurements yet, so the editor opens next. */
@Controller
public class FlowsheetCreateController {

    private static final String FORM = "encounter/oscarMeasurements/adminFlowsheet/NewFlowsheet";

    private final FlowsheetCreationService flowsheets;
    private final FlowSheetCustomizationDao flowSheetCustomizationDao;
    private final SecurityInfoManager securityInfoManager;
    private final CarlosEditFlowsheetViewModelAssembler editFlowsheetViewModels;
    private final CarlosNewFlowsheetViewModelAssembler newFlowsheetViewModels;

    public FlowsheetCreateController(FlowsheetCreationService flowsheets,
                                     FlowSheetCustomizationDao flowSheetCustomizationDao,
                                     SecurityInfoManager securityInfoManager,
                                     CarlosEditFlowsheetViewModelAssembler editFlowsheetViewModels,
                                     CarlosNewFlowsheetViewModelAssembler newFlowsheetViewModels) {
        this.flowsheets = flowsheets;
        this.flowSheetCustomizationDao = flowSheetCustomizationDao;
        this.securityInfoManager = securityInfoManager;
        this.editFlowsheetViewModels = editFlowsheetViewModels;
        this.newFlowsheetViewModels = newFlowsheetViewModels;
    }

    /**
     * Creates one flowsheet for each time the form was opened: a double click or a reload of the answer shows the flowsheet
     * that the first request created, never what the repeat sends.
     */
    @PostMapping("/encounter/oscarMeasurements/adminFlowsheet/CreateFlowsheet")
    @RequiresPrivilege(value = {"_admin", "_admin.flowsheet"}, level = SecurityInfoManager.WRITE)
    public String create(@Valid @ModelAttribute FlowsheetCreateForm form, BindingResult problems,
                         HttpServletRequest request, HttpServletResponse response, LoggedInInfo user, Model model) {
        FormSubmissionGuard.Attempt attempt = FormSubmissionGuard.attempt(request.getSession(),
                request.getParameter(FormSubmissionGuard.PARAMETER), FormSubmissionGuard.Scope.FLOWSHEET_CREATE,
                null, FormSubmissionGuard.DEFAULT_WAIT_MILLIS);
        FormSubmissionGuard.Verdict verdict = attempt.verdict();
        if (verdict == FormSubmissionGuard.Verdict.ALREADY_SAVED) {
            String displayName = flowsheets.displayName(attempt.result());
            if (displayName != null) {
                return created(request, attempt.result(), displayName, user, model);
            }
            verdict = FormSubmissionGuard.Verdict.UNCONFIRMED;
        }
        if (verdict != FormSubmissionGuard.Verdict.PROCEED && verdict != FormSubmissionGuard.Verdict.ABSENT) {
            FormSubmissionGuard.refuse(request, response, verdict);
            return "common/formSubmissionRefused";
        }
        try (FormSubmissionGuard.Claim claim = attempt.claim()) {
            // Preserve the legacy check order (dxcodeTriggers before displayName) and messages for NewFlowsheet.jsp.
            if (problems.hasFieldErrors("dxcodeTriggers")) {
                return refused(request, "Diagnosis code triggers are required to create a flowsheet.", response, model);
            }
            if (problems.hasFieldErrors("displayName")) {
                return refused(request, "A display name is required to create a flowsheet.", response, model);
            }
            if (problems.hasErrors()) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
            }
            FlowsheetCreationService.Entry entry = form.entry();
            String name = flowsheets.create(entry, () -> {
                if (claim != null) claim.storageStarted();
            });
            if (claim != null) claim.saved(name);
            return created(request, name, entry.displayName(), user, model);
        }
    }

    /** The editor of the flowsheet, or a confirmation for whoever may create flowsheets but not edit them. */
    private String created(HttpServletRequest request, String name, String displayName, LoggedInInfo user, Model model) {
        if (!securityInfoManager.hasPrivilege(user, "_flowsheet", SecurityInfoManager.WRITE, null)) {
            model.addAttribute("createdFlowsheetName", displayName);
            model.addAttribute("page", newFlowsheetViewModels.assemble(request, displayName, null));
            return FORM;
        }
        model.addAttribute("flowsheet", name);
        CarlosHealthTrackerReturn.fromRequest(request);
        String flowsheet = CarlosEditFlowsheetViewModelAssembler.resolveFlowsheet(request, name);
        String demographic = CarlosEditFlowsheetViewModelAssembler.resolveDemographic(request, null);
        boolean hasDemographic = demographic != null && !demographic.isEmpty();
        boolean demographicIsNumeric = !hasDemographic || demographic.matches("\\d+");
        MeasurementTemplateFlowSheetConfig templateConfig = null;
        MeasurementFlowSheet savedFlowsheet = null;
        MeasurementFlowSheet mFlowsheet = null;
        List<FlowSheetCustomization> custList = List.of();
        boolean forAllPatients = false;
        boolean forProvider = false;
        if (!flowsheet.isEmpty() && !(hasDemographic && !demographicIsNumeric)) {
            String providerNo = user.getLoggedInProviderNo();
            Integer flowsheetPatient = hasDemographic ? Integer.valueOf(demographic) : null;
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
        model.addAttribute("page", editFlowsheetViewModels.assemble(
                request, user, name, null, null,
                savedFlowsheet, mFlowsheet, custList, forAllPatients, forProvider, templateConfig));
        return "encounter/oscarMeasurements/adminFlowsheet/EditFlowsheet";
    }

    private String refused(HttpServletRequest request, String message, HttpServletResponse response, Model model) {
        response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
        model.addAttribute("errorMessage", message);
        model.addAttribute("page", newFlowsheetViewModels.assemble(request, null, message));
        return FORM;
    }
}
