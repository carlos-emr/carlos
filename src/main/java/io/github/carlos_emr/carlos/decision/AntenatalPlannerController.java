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
import java.nio.charset.CharacterCodingException;

import jakarta.servlet.http.HttpServletRequest;

import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import io.github.carlos_emr.SxmlMisc;
import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.decision.AntenatalRiskConfigService.InvalidConfigurationException;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PatientRecordAccess;

/**
 * The planner of care during a pregnancy, and the clinic's two lists behind it: checklist and risks.
 *
 * @since 2026-12-29
 */
@Controller
@RequiresPrivilege("_form")
public class AntenatalPlannerController {

    private static final Logger logger = MiscUtils.getLogger();

    private final SecurityInfoManager rights;
    private final PlannerPlanPersister plans;
    private final AntenatalChecklistConfigService checklists;
    private final AntenatalRiskConfigService riskLists;
    private final AntenatalPlannerViewModelAssembler viewModels;

    public AntenatalPlannerController(SecurityInfoManager rights, PlannerPlanPersister plans,
                                      AntenatalChecklistConfigService checklists,
                                      AntenatalRiskConfigService riskLists,
                                      AntenatalPlannerViewModelAssembler viewModels) {
        this.rights = rights;
        this.plans = plans;
        this.checklists = checklists;
        this.riskLists = riskLists;
        this.viewModels = viewModels;
    }

    /** @param formId the number of the antenatal record that the planner was opened from; 0 for an unsaved one */
    @GetMapping(value = "/decision/antenatal/antenatalplanner", params = "!submit")
    public String showPlanner(@RequestParam("demographic_no") int patient,
                              @RequestParam(name = "formId", defaultValue = "0") int formId,
                              HttpServletRequest request, LoggedInInfo user, Model model) throws IOException {
        openPlan(patient, formId, true, request, user, model);
        return "decision/antenatal/antenatalplanner";
    }

    @GetMapping("/decision/antenatal/antenatalplannerprint")
    public String printPlan(@RequestParam("demographic_no") int patient,
                            @RequestParam(name = "formId", defaultValue = "0") int formId,
                            HttpServletRequest request, LoggedInInfo user, Model model) throws IOException {
        openPlan(patient, formId, false, request, user, model);
        return "decision/antenatal/antenatalplannerprint";
    }

    @PostMapping("/decision/antenatal/antenatalplannerSave")
    @RequiresPrivilege(value = "_form", level = SecurityInfoManager.WRITE)
    public String savePlan(@RequestParam("demographic_no") int patient,
                           @RequestParam(name = "formId", defaultValue = "0") int formId,
                           HttpServletRequest request, LoggedInInfo user) {
        store(patient, formId, request, user);
        return "redirect:" + LocalAddress.of("/decision/antenatal/antenatalplanner")
                .with("demographic_no", patient).with("formId", formId);
    }

    @PostMapping("/decision/antenatal/antenatalplannerSaveAndExit")
    @RequiresPrivilege(value = "_form", level = SecurityInfoManager.WRITE)
    public String savePlanAndClose(@RequestParam("demographic_no") int patient,
                                   @RequestParam(name = "formId", defaultValue = "0") int formId,
                                   HttpServletRequest request, LoggedInInfo user) {
        store(patient, formId, request, user);
        return "forward:/close.html";
    }

    @GetMapping(value = "/decision/antenatal/obarchecklistedit_99_12", params = "!submit")
    public String showChecklist(HttpServletRequest request, Model model) throws IOException {
        openList(AntenatalConfigLocation.CHECKLIST_FILE_NAME, request, model);
        return "decision/antenatal/obarchecklistedit_99_12";
    }

    @GetMapping("/decision/antenatal/obarriskedit_99_12")
    public String showRisks(HttpServletRequest request, Model model) throws IOException {
        openList(AntenatalConfigLocation.RISK_FILE_NAME, request, model);
        return "decision/antenatal/obarriskedit_99_12";
    }

    @PostMapping("/decision/antenatal/SaveAntenatalChecklistConfig")
    @RequiresPrivilege(value = "_form", level = SecurityInfoManager.WRITE)
    public String saveChecklist(@RequestParam(name = "checklist", required = false) String xml, LoggedInInfo user,
                                Model model) {
        requireAdministrator(user, "_admin");
        try {
            checklists.save(xml);
        } catch (InvalidConfigurationException | IOException refused) {
            reopenList(AntenatalConfigLocation.CHECKLIST_FILE_NAME, xml, refused, model);
            return "decision/antenatal/obarchecklistedit_99_12";
        }
        audit(user, LogConst.CON_ANTENATAL_CHECKLIST_CONFIG);
        return "redirect:" + LocalAddress.of("/decision/antenatal/obarchecklistedit_99_12").with("saved", true);
    }

    @PostMapping("/decision/antenatal/SaveAntenatalRiskConfig")
    @RequiresPrivilege(value = "_form", level = SecurityInfoManager.WRITE)
    public String saveRisks(@RequestParam(name = "checklist", required = false) String xml, LoggedInInfo user,
                            Model model) {
        requireAdministrator(user, "_admin", "_admin.misc");
        try {
            riskLists.save(xml);
        } catch (InvalidConfigurationException | IOException refused) {
            reopenList(AntenatalConfigLocation.RISK_FILE_NAME, xml, refused, model);
            return "decision/antenatal/obarriskedit_99_12";
        }
        audit(user, LogConst.CON_ANTENATAL_RISK_CONFIG);
        return "redirect:" + LocalAddress.of("/decision/antenatal/obarriskedit_99_12").with("saved", true);
    }

    /** The page reads these checked numbers and view model, never the parameters, so it shows the plan of this patient only. */
    private void openPlan(int patient, int formId, boolean includeRisks, HttpServletRequest request,
                          LoggedInInfo user, Model model) throws IOException {
        requirePatient(patient, user, SecurityInfoManager.READ);
        model.addAttribute("demographicNo", patient);
        model.addAttribute("formId", formId);
        model.addAttribute("page", viewModels.assemble(patient, formId, includeRisks, request.getServletContext()));
    }

    private void store(int patient, int formId, HttpServletRequest request, LoggedInInfo user) {
        requirePatient(patient, user, SecurityInfoManager.WRITE);
        plans.addAntenatalPlan(new PlannerPlanPersister.Plan(patient, formId, user.getLoggedInProviderNo(),
                SxmlMisc.createXmlDataString(request, "risk_"), SxmlMisc.createXmlDataString(request, "checklist_")));
    }

    private void requirePatient(int patient, LoggedInInfo user, String right) {
        PatientRecordAccess.require(rights, user, String.valueOf(patient), "_form", right);
    }

    private static void openList(String fileName, HttpServletRequest request, Model model) throws IOException {
        model.addAttribute("readOnlyReason", AntenatalConfigLocation.readOnlyReason(fileName));
        try {
            model.addAttribute("xml", AntenatalConfigLocation.read(fileName, request.getServletContext()));
        } catch (CharacterCodingException anotherEncoding) {
            // The planner reads the encoding that the document names. The editor stores UTF-8 and must not guess.
            model.addAttribute("readOnlyReason", "The configured list is not stored in UTF-8, so it cannot be edited here. "
                    + "Convert the file to UTF-8 first.");
        }
    }

    /** Shows the editor again with the refused text, so that nobody has to type it twice. */
    private static void reopenList(String fileName, String xml, Exception refused, Model model) {
        model.addAttribute("xml", StringUtils.defaultString(xml));
        model.addAttribute("readOnlyReason", AntenatalConfigLocation.readOnlyReason(fileName));
        if (refused instanceof InvalidConfigurationException) {
            model.addAttribute("refusal", refused.getMessage());
        } else {
            logger.error("The clinic's version of {} could not be stored: {}", fileName, LogSafe.exceptionTrace(refused));
            model.addAttribute("refusal", "The list could not be saved; the existing configuration was not changed.");
        }
    }

    /** Both lists apply to every patient of the clinic, so the right to fill in forms is not enough to change them. */
    private void requireAdministrator(LoggedInInfo user, String... objects) {
        for (String object : objects) {
            if (rights.hasPrivilege(user, object, SecurityInfoManager.WRITE, null)) {
                return;
            }
        }
        throw new SecurityException("missing required sec object (_admin)");
    }

    /**
     * Written in this thread: the executor behind the other audit calls drops what still waits when the server stops,
     * and nothing else tells later who changed a list that every antenatal planner of the clinic uses.
     */
    private static void audit(LoggedInInfo user, String list) {
        LogAction.addLogSynchronous(user.getLoggedInProviderNo(), LogConst.UPDATE, list, null, user.getIp());
    }
}
