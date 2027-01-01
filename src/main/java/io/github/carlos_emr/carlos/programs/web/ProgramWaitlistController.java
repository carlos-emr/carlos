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
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.programs.service.ProgramReferralManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;

import java.util.Locale;

/**
 * The referrals to the clinical programs, and what is done with one of them. Each change answers with the list again,
 * under the filters that the user had chosen. {@link ProgramReferralManager} checks the program, its site and the
 * access to the patient.
 *
 * @since 2026-12-13
 */
@Controller
public class ProgramWaitlistController {

    private final ProgramReferralManager referralManager;
    private final SecurityInfoManager securityInfoManager;

    public ProgramWaitlistController(ProgramReferralManager referralManager, SecurityInfoManager securityInfoManager) {
        this.referralManager = referralManager;
        this.securityInfoManager = securityInfoManager;
    }

    @GetMapping(path = "/programs/ProgramWaitlist", params = "!method")
    @RequiresPrivilege("_program")
    public String show(LoggedInInfo user, @ModelAttribute ProgramWaitlistForm form, Model model) {
        return page(user, form, model);
    }

    @PostMapping("/programs/ProgramWaitlistEnroll")
    @RequiresPrivilege(value = "_program", level = SecurityInfoManager.WRITE)
    public String enroll(LoggedInInfo user, @ModelAttribute ProgramWaitlistForm form, PageMessages messages, Model model) {
        return move("enroll", user, form, messages, model);
    }

    @PostMapping("/programs/ProgramWaitlistHold")
    @RequiresPrivilege(value = "_program", level = SecurityInfoManager.WRITE)
    public String hold(LoggedInInfo user, @ModelAttribute ProgramWaitlistForm form, PageMessages messages, Model model) {
        return move("hold", user, form, messages, model);
    }

    @PostMapping("/programs/ProgramWaitlistResume")
    @RequiresPrivilege(value = "_program", level = SecurityInfoManager.WRITE)
    public String resume(LoggedInInfo user, @ModelAttribute ProgramWaitlistForm form, PageMessages messages, Model model) {
        return move("resume", user, form, messages, model);
    }

    @PostMapping("/programs/ProgramWaitlistDecline")
    @RequiresPrivilege(value = "_program", level = SecurityInfoManager.WRITE)
    public String decline(LoggedInInfo user, @ModelAttribute ProgramWaitlistForm form, PageMessages messages, Model model) {
        return move("decline", user, form, messages, model);
    }

    @PostMapping("/programs/ProgramWaitlistWithdraw")
    @RequiresPrivilege(value = "_program", level = SecurityInfoManager.WRITE)
    public String withdraw(LoggedInInfo user, @ModelAttribute ProgramWaitlistForm form, PageMessages messages, Model model) {
        return move("withdraw", user, form, messages, model);
    }

    @PostMapping("/programs/ProgramWaitlistComplete")
    @RequiresPrivilege(value = "_program", level = SecurityInfoManager.WRITE)
    public String complete(LoggedInInfo user, @ModelAttribute ProgramWaitlistForm form, PageMessages messages, Model model) {
        return move("complete", user, form, messages, model);
    }

    private String move(String action, LoggedInInfo user, ProgramWaitlistForm form, PageMessages messages, Model model) {
        try {
            referralManager.transitionReferral(user, form.referralId(), action, form.confirmOverCapacity(), form.outcomeNotes());
            messages.addNoteText("Referral status updated.");
        } catch (IllegalArgumentException | IllegalStateException refused) {
            messages.addErrorText(refused.getMessage());
        }
        return page(user, form, model);
    }

    private String page(LoggedInInfo user, ProgramWaitlistForm form, Model model) {
        String status = StringUtils.isBlank(form.status()) ? "ACTIVE" : form.status().trim().toUpperCase(Locale.ROOT);
        model.addAttribute("accessiblePrograms", referralManager.getAccessibleProgramsForClinicalView(user));
        model.addAttribute("selectedProgramId", form.programId());
        model.addAttribute("selectedStatus", status);
        model.addAttribute("selectedAssignedProviderNo", StringUtils.trimToEmpty(form.assignedProviderNo()));
        model.addAttribute("activeProviders", referralManager.getSelectableProviders(user));
        model.addAttribute("referrals",
                referralManager.getWaitlistRows(user, form.programId(), status, form.assignedProviderNo()));
        model.addAttribute("canWriteProgram",
                securityInfoManager.hasPrivilege(user, "_program", SecurityInfoManager.WRITE, (String) null));
        return "programs/programWaitlist";
    }
}
