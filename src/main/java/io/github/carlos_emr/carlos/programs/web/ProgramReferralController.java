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
 */
package io.github.carlos_emr.carlos.programs.web;

import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.commn.model.ClinicalProgram;
import io.github.carlos_emr.carlos.commn.model.ClinicalProgramReferral;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.programs.service.ClinicalProgramManager;
import io.github.carlos_emr.carlos.programs.service.ProgramReferralManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Refers a patient to a clinical program, from the chart, the patient record or the schedule.
 * {@link ProgramReferralManager} checks the program, its site and the access to the patient.
 *
 * @since 2026-12-13
 */
@Controller
public class ProgramReferralController {

    private static final String PAGE = "programs/programReferralForm";

    private final ProgramReferralManager referralManager;
    private final ClinicalProgramManager clinicalProgramManager;

    public ProgramReferralController(ProgramReferralManager referralManager,
            ClinicalProgramManager clinicalProgramManager) {
        this.referralManager = referralManager;
        this.clinicalProgramManager = clinicalProgramManager;
    }

    @GetMapping(path = "/programs/ProgramReferral", params = "!method")
    @RequiresPrivilege(value = "_program", level = SecurityInfoManager.WRITE)
    public String show(LoggedInInfo user, @RequestParam(required = false) Integer demographicNo, Model model) {
        return page(user, ProgramReferralForm.blank(demographicNo), model);
    }

    @PostMapping("/programs/ProgramReferralSave")
    @RequiresPrivilege(value = "_program", level = SecurityInfoManager.WRITE)
    public String save(LoggedInInfo user, @ModelAttribute ProgramReferralForm form, PageMessages messages, Model model) {
        ClinicalProgramReferral created;
        try {
            created = referralManager.referPatient(user, form.toDto());
        } catch (IllegalArgumentException | IllegalStateException refused) {
            messages.addErrorText(refused.getMessage());
            return page(user, form, model);
        }
        messages.addNoteText(answer(user, created));
        model.addAttribute("referralSaved", true);
        return page(user, ProgramReferralForm.blank(form.demographicNo()), model);
    }

    /** What became of a referral to a confidential program is for its staff only: the answer does not say it. */
    private String answer(LoggedInInfo user, ClinicalProgramReferral created) {
        if (referralManager.getAvailableProgramsForReferral(user).stream()
                .anyMatch(program -> program.isConfidential() && program.getId().equals(created.getProgramId()))) {
            return "Referral request submitted for review.";
        }
        return ClinicalProgramReferral.STATUS_ENROLLED.equals(created.getStatus())
                ? "Patient directly enrolled in the selected clinical program."
                : "Patient added to the clinical program waitlist.";
    }

    private String page(LoggedInInfo user, ProgramReferralForm form, Model model) {
        model.addAttribute("referralForm", form);
        if (form.demographicNo() != null && form.demographicNo() > 0) {
            model.addAttribute("patientDisplayName", referralManager.getPatientDisplayName(user, form.demographicNo()));
        }
        List<ClinicalProgram> programs = referralManager.getAvailableProgramsForReferral(user);
        Map<Integer, Long> enrolled =
                clinicalProgramManager.getEnrolledCounts(user, programs.stream().map(ClinicalProgram::getId).toList());
        Set<Integer> ownPrograms = clinicalProgramManager.getActiveStaffProgramIds(user);
        Map<Integer, Long> enrolledCounts = new HashMap<>();
        Map<Integer, Integer> capacities = new HashMap<>();
        Map<Integer, Boolean> atCapacity = new HashMap<>();
        for (ClinicalProgram program : programs) {
            Integer id = program.getId();
            if (program.isConfidential() && !ownPrograms.contains(id)) {
                // How full a confidential program is, is for its own staff only.
                atCapacity.put(id, false);
                continue;
            }
            long count = enrolled.getOrDefault(id, 0L);
            Integer capacity = program.getCapacity();
            enrolledCounts.put(id, count);
            capacities.put(id, capacity);
            atCapacity.put(id, capacity != null && capacity > 0 && count >= capacity);
        }
        model.addAttribute("availablePrograms", programs);
        model.addAttribute("visibleEnrolledCounts", enrolledCounts);
        model.addAttribute("visibleCapacities", capacities);
        model.addAttribute("atCapacityFlags", atCapacity);
        model.addAttribute("activeProviders", referralManager.getSelectableProviders(user));
        return PAGE;
    }
}
