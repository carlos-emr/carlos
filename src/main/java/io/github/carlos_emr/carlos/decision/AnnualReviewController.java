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
import java.util.Date;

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
import io.github.carlos_emr.carlos.commn.dao.DesAnnualReviewPlanDao;
import io.github.carlos_emr.carlos.commn.model.DesAnnualReviewPlan;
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
    private final DesAnnualReviewPlanDao plans;

    public AnnualReviewController(SecurityInfoManager rights, DesAnnualReviewPlanDao plans) {
        this.rights = rights;
        this.plans = plans;
    }

    /** @param formId the number of the annual form the planner was opened from; 0 for a form that is not saved yet */
    @GetMapping(value = "/decision/annualreview/annualreviewplanner", params = "!submit")
    public String showPlanner(@RequestParam("demographic_no") int patient,
                              @RequestParam(name = "formId", defaultValue = "0") int formId,
                              LoggedInInfo user, Model model) {
        openPlan(patient, formId, user, model);
        return "decision/annualreview/annualreviewplanner";
    }

    @GetMapping("/decision/annualreview/annualreviewplannerprint")
    public String printPlan(@RequestParam("demographic_no") int patient,
                            @RequestParam(name = "formId", defaultValue = "0") int formId,
                            LoggedInInfo user, Model model) {
        openPlan(patient, formId, user, model);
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
    public String showChecklist(LoggedInInfo user) {
        requireAdministrator(user);
        return "decision/annualreview/checklistedit";
    }

    @GetMapping("/decision/annualreview/riskedit")
    @RequiresPrivilege(value = "_form", level = SecurityInfoManager.WRITE)
    public String showRisks(LoggedInInfo user) {
        requireAdministrator(user);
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

    /** The page reads these checked numbers, never the parameters, so it shows the plan of this patient only. */
    private void openPlan(int patient, int formId, LoggedInInfo user, Model model) {
        requirePatient(patient, user, SecurityInfoManager.READ);
        model.addAttribute("demographicNo", patient);
        model.addAttribute("formId", formId);
    }

    /** Adds a plan. The earlier ones stay, and the planner shows the newest. */
    private void store(int patient, int formId, HttpServletRequest request, LoggedInInfo user) {
        requirePatient(patient, user, SecurityInfoManager.WRITE);
        Date now = new Date();
        DesAnnualReviewPlan plan = new DesAnnualReviewPlan();
        plan.setDesDate(now);
        plan.setDesTime(now);
        plan.setProviderNo(user.getLoggedInProviderNo());
        plan.setDemographicNo(patient);
        plan.setFormNo(formId);
        plan.setRiskContent(SxmlMisc.createXmlDataString(request, "risk_"));
        plan.setChecklistContent(SxmlMisc.createXmlDataString(request, "checklist_"));
        plans.persist(plan);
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
        try {
            if (list.saveIfCurrent(request.getServletContext(), form.revision(), form.checklist())) {
                LogAction.addLogSynchronous(user.getLoggedInProviderNo(), LogConst.UPDATE,
                        LogConst.CON_ANNUAL_REVIEW_CONFIG, list.name(), user.getIp());
                return true;
            }
            response.setStatus(HttpServletResponse.SC_CONFLICT);
            model.addAttribute("annualReviewError", "Configuration changed. Reopen the editor before saving.");
        } catch (InvalidConfigurationException | IOException _) {
            model.addAttribute("annualReviewError",
                    "Unable to save the configuration. Check the XML and storage settings.");
        }
        model.addAttribute("annualReviewXml", StringUtils.defaultString(form.checklist()));
        return false;
    }
}
