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
package io.github.carlos_emr.carlos.decision;

import java.io.IOException;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import io.github.carlos_emr.SxmlMisc;
import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.decision.AntenatalRiskConfigService.InvalidConfigurationException;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.PatientRecordAccess;

/**
 * The annual review of a patient, and the clinic's two lists behind it: checklist and risks.
 *
 * @since 2026-12-29
 */
@Controller
@RequiresPrivilege("_form")
public class AnnualReviewController {

    private final SecurityInfoManager rights;
    private final PlannerPlanPersister plans;
    private final AnnualReviewViewModelAssembler viewModels;

    public AnnualReviewController(SecurityInfoManager rights, PlannerPlanPersister plans,
                                  AnnualReviewViewModelAssembler viewModels) {
        this.rights = rights;
        this.plans = plans;
        this.viewModels = viewModels;
    }

    /** @param formId the number of the annual form the planner was opened from; 0 for a form that is not saved yet */
    @GetMapping(value = "/decision/annualreview/annualreviewplanner", params = "!submit")
    public String showPlanner(@RequestParam("demographic_no") int patient,
                              @RequestParam(name = "formId", defaultValue = "0") int formId,
                              HttpServletRequest request, LoggedInInfo user, Model model) throws IOException {
        openPlan(patient, formId, true, request, user, model);
        return "decision/annualreview/annualreviewplanner";
    }

    @GetMapping("/decision/annualreview/annualreviewplannerprint")
    public String printPlan(@RequestParam("demographic_no") int patient,
                            @RequestParam(name = "formId", defaultValue = "0") int formId,
                            HttpServletRequest request, LoggedInInfo user, Model model) throws IOException {
        openPlan(patient, formId, false, request, user, model);
        return "decision/annualreview/annualreviewplannerprint";
    }

    @PostMapping("/decision/annualreview/annualreviewplannerSave")
    @RequiresPrivilege(value = "_form", level = SecurityInfoManager.WRITE)
    public String savePlan(@RequestParam("demographic_no") int patient,
                           @RequestParam(name = "formId", defaultValue = "0") int formId,
                           HttpServletRequest request, LoggedInInfo user) {
        store(patient, formId, request, user);
        return "redirect:" + LocalAddress.of("/decision/annualreview/annualreviewplanner")
                .with("demographic_no", patient).with("formId", formId);
    }

    @PostMapping("/decision/annualreview/annualreviewplannerSaveAndExit")
    @RequiresPrivilege(value = "_form", level = SecurityInfoManager.WRITE)
    public String savePlanAndClose(@RequestParam("demographic_no") int patient,
                                   @RequestParam(name = "formId", defaultValue = "0") int formId,
                                   HttpServletRequest request, LoggedInInfo user) {
        store(patient, formId, request, user);
        return "forward:/close.html";
    }

    @GetMapping("/decision/annualreview/checklistedit")
    @RequiresPrivilege(value = "_form", level = SecurityInfoManager.WRITE)
    public String showChecklist(HttpServletRequest request, HttpServletResponse response,
                                LoggedInInfo user, Model model) {
        requireAdministrator(user);
        openEditor(AnnualReviewConfig.CHECKLIST, request, response, model);
        return "decision/annualreview/checklistedit";
    }

    @GetMapping("/decision/annualreview/riskedit")
    @RequiresPrivilege(value = "_form", level = SecurityInfoManager.WRITE)
    public String showRisks(HttpServletRequest request, HttpServletResponse response,
                            LoggedInInfo user, Model model) {
        requireAdministrator(user);
        openEditor(AnnualReviewConfig.RISK, request, response, model);
        return "decision/annualreview/riskedit";
    }

    @PostMapping("/decision/annualreview/SaveAnnualReviewChecklist")
    @RequiresPrivilege(value = "_form", level = SecurityInfoManager.WRITE)
    public String saveChecklist(@ModelAttribute AnnualReviewListForm form, LoggedInInfo user,
                                HttpServletRequest request, HttpServletResponse response, Model model) {
        return replace(AnnualReviewConfig.CHECKLIST, form, user, request, response, model)
                ? "redirect:/decision/annualreview/checklistedit" : "decision/annualreview/checklistedit";
    }

    @PostMapping("/decision/annualreview/SaveAnnualReviewRisk")
    @RequiresPrivilege(value = "_form", level = SecurityInfoManager.WRITE)
    public String saveRisks(@ModelAttribute AnnualReviewListForm form, LoggedInInfo user,
                            HttpServletRequest request, HttpServletResponse response, Model model) {
        return replace(AnnualReviewConfig.RISK, form, user, request, response, model)
                ? "redirect:/decision/annualreview/riskedit" : "decision/annualreview/riskedit";
    }

    /** The page reads these checked numbers and view model, never the parameters, so it shows the plan of this patient only. */
    private void openPlan(int patient, int formId, boolean includeRisks, HttpServletRequest request,
                          LoggedInInfo user, Model model) throws IOException {
        requirePatient(patient, user, SecurityInfoManager.READ);
        model.addAttribute("demographicNo", patient);
        model.addAttribute("formId", formId);
        model.addAttribute("page", viewModels.assemble(patient, formId, includeRisks, request.getServletContext()));
    }

    private static void openEditor(AnnualReviewConfig config, HttpServletRequest request,
                                   HttpServletResponse response, Model model) {
        try {
            String xml = config.read(request.getServletContext());
            model.addAttribute("page", new AnnualReviewEditorViewModel(
                    xml, AnnualReviewConfig.revision(xml), null, false));
        } catch (IOException unavailable) {
            response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
            model.addAttribute("page", new AnnualReviewEditorViewModel(
                    "", "", "Cannot read the configuration. Check storage, the 1 MiB editor limit and that the file is stored in UTF-8.", true));
        }
    }

    private void store(int patient, int formId, HttpServletRequest request, LoggedInInfo user) {
        requirePatient(patient, user, SecurityInfoManager.WRITE);
        plans.addAnnualReviewPlan(new PlannerPlanPersister.Plan(patient, formId, user.getLoggedInProviderNo(),
                SxmlMisc.createXmlDataString(request, "risk_"), SxmlMisc.createXmlDataString(request, "checklist_")));
    }

    private void requirePatient(int patient, LoggedInInfo user, String right) {
        PatientRecordAccess.require(rights, user, String.valueOf(patient), "_form", right);
    }

    /** Both lists apply to every patient of the clinic, so the right to fill in forms is not enough for them. */
    private void requireAdministrator(LoggedInInfo user) {
        if (!rights.hasPrivilege(user, "_admin", SecurityInfoManager.WRITE, null)
                && !rights.hasPrivilege(user, "_admin.misc", SecurityInfoManager.WRITE, null)) {
            throw new SecurityException("missing required sec object (_admin)");
        }
    }

    /** @return whether the list was replaced; if not, the editor is told why and gets the text back */
    private boolean replace(AnnualReviewConfig list, AnnualReviewListForm form, LoggedInInfo user,
                            HttpServletRequest request, HttpServletResponse response, Model model) {
        requireAdministrator(user);
        String error;
        try {
            if (list.saveIfCurrent(request.getServletContext(), form.revision(), form.checklist())) {
                LogAction.addLogSynchronous(user.getLoggedInProviderNo(), LogConst.UPDATE,
                        LogConst.CON_ANNUAL_REVIEW_CONFIG, list.name(), user.getIp());
                return true;
            }
            response.setStatus(HttpServletResponse.SC_CONFLICT);
            error = "Configuration changed. Reopen the editor before saving.";
        } catch (InvalidConfigurationException | IOException _) {
            error = "Unable to save the configuration. Check the XML and storage settings.";
        }
        String xml = StringUtils.defaultString(form.checklist());
        model.addAttribute("annualReviewError", error);
        model.addAttribute("annualReviewXml", xml);
        model.addAttribute("page", new AnnualReviewEditorViewModel(
                xml, StringUtils.defaultString(form.revision()), error, false));
        return false;
    }
}
