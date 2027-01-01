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
import io.github.carlos_emr.carlos.commn.service.FlowsheetCreationService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/** Administration: a new flowsheet for the clinic. It has no measurements yet, so the editor opens next. */
@Controller
public class FlowsheetCreateController {

    private static final String FORM = "encounter/oscarMeasurements/adminFlowsheet/NewFlowsheet";

    private final FlowsheetCreationService flowsheets;
    private final SecurityInfoManager securityInfoManager;

    public FlowsheetCreateController(FlowsheetCreationService flowsheets, SecurityInfoManager securityInfoManager) {
        this.flowsheets = flowsheets;
        this.securityInfoManager = securityInfoManager;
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
                return created(attempt.result(), displayName, user, model);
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
                return refused("Diagnosis code triggers are required to create a flowsheet.", response, model);
            }
            if (problems.hasFieldErrors("displayName")) {
                return refused("A display name is required to create a flowsheet.", response, model);
            }
            if (problems.hasErrors()) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
            }
            FlowsheetCreationService.Entry entry = form.entry();
            String name = flowsheets.create(entry, () -> {
                if (claim != null) claim.storageStarted();
            });
            if (claim != null) claim.saved(name);
            return created(name, entry.displayName(), user, model);
        }
    }

    /** The editor of the flowsheet, or a confirmation for whoever may create flowsheets but not edit them. */
    private String created(String name, String displayName, LoggedInInfo user, Model model) {
        if (!securityInfoManager.hasPrivilege(user, "_flowsheet", SecurityInfoManager.WRITE, null)) {
            model.addAttribute("createdFlowsheetName", displayName);
            return FORM;
        }
        model.addAttribute("flowsheet", name);
        return "encounter/oscarMeasurements/adminFlowsheet/EditFlowsheet";
    }

    private static String refused(String message, HttpServletResponse response, Model model) {
        response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
        model.addAttribute("errorMessage", message);
        return FORM;
    }
}
