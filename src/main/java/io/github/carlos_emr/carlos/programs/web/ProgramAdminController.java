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

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.commn.IsPropertiesOn;
import io.github.carlos_emr.carlos.commn.dao.SiteDao;
import io.github.carlos_emr.carlos.commn.model.ClinicalProgram;
import io.github.carlos_emr.carlos.commn.model.ClinicalProgramStaff;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Site;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.programs.service.ClinicalProgramManager;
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
 * The clinical programs of the clinic and the staff assigned to them: the list, the form of one program, and each
 * change with an address of its own. {@link ClinicalProgramManager} decides which programs a user may see and change.
 *
 * @since 2026-12-13
 */
@Controller
public class ProgramAdminController {

    private static final String LIST_PAGE = "programs/programAdminList";
    private static final String FORM_PAGE = "programs/programAdminForm";

    private final ClinicalProgramManager clinicalProgramManager;
    private final ProviderDao providerDao;
    private final SiteDao siteDao;
    private final SecurityInfoManager securityInfoManager;

    public ProgramAdminController(ClinicalProgramManager clinicalProgramManager, ProviderDao providerDao,
            SiteDao siteDao, SecurityInfoManager securityInfoManager) {
        this.clinicalProgramManager = clinicalProgramManager;
        this.providerDao = providerDao;
        this.siteDao = siteDao;
        this.securityInfoManager = securityInfoManager;
    }

    @GetMapping(path = "/programs/ProgramAdmin", params = "!method")
    @RequiresPrivilege({"_admin", "_admin.programs"})
    public String list(LoggedInInfo user, Model model) {
        return listPage(user, model);
    }

    /** @param id the program, or nothing for the empty form of a new one */
    @GetMapping("/programs/ProgramAdminEdit")
    @RequiresPrivilege(value = {"_admin", "_admin.programs"}, level = SecurityInfoManager.WRITE)
    public String edit(LoggedInInfo user, @RequestParam(required = false) Integer id, Model model) {
        ClinicalProgram program = clinicalProgramManager.getProgramForEdit(user, id);
        ProgramAdminForm form = program == null ? ProgramAdminForm.ofNewProgram() : ProgramAdminForm.of(program);
        return formPage(user, form, form.id(), model);
    }

    @PostMapping("/programs/ProgramAdminSave")
    @RequiresPrivilege(value = {"_admin", "_admin.programs"}, level = SecurityInfoManager.WRITE)
    public String save(LoggedInInfo user, @ModelAttribute ProgramAdminForm form, PageMessages messages, Model model) {
        ClinicalProgram saved;
        try {
            saved = clinicalProgramManager.saveProgram(user, form.toDto());
        } catch (IllegalArgumentException | IllegalStateException refused) {
            messages.addErrorText(refused.getMessage());
            return formPage(user, form, null, model);
        }
        messages.addNoteText("Clinical program saved.");
        return formPage(user, ProgramAdminForm.of(saved), saved.getId(), model);
    }

    @PostMapping("/programs/ProgramAdminActivate")
    @RequiresPrivilege(value = {"_admin", "_admin.programs"}, level = SecurityInfoManager.WRITE)
    public String activate(LoggedInInfo user, @RequestParam int id, PageMessages messages, Model model) {
        clinicalProgramManager.setActive(user, id, true);
        messages.addNoteText("Clinical program activated.");
        return listPage(user, model);
    }

    @PostMapping("/programs/ProgramAdminDeactivate")
    @RequiresPrivilege(value = {"_admin", "_admin.programs"}, level = SecurityInfoManager.WRITE)
    public String deactivate(LoggedInInfo user, @RequestParam int id, PageMessages messages, Model model) {
        clinicalProgramManager.setActive(user, id, false);
        messages.addNoteText("Clinical program deactivated.");
        return listPage(user, model);
    }

    @PostMapping("/programs/ProgramAdminAddStaff")
    @RequiresPrivilege(value = {"_admin", "_admin.programs"}, level = SecurityInfoManager.WRITE)
    public String addStaff(LoggedInInfo user, @RequestParam int id, @RequestParam String staffProviderNo,
            @RequestParam(defaultValue = "false") boolean staffIsLead, PageMessages messages, Model model) {
        try {
            clinicalProgramManager.addStaff(user, id, staffProviderNo, staffIsLead);
            messages.addNoteText("Staff member assigned to program.");
        } catch (IllegalArgumentException | IllegalStateException refused) {
            messages.addErrorText(refused.getMessage());
        }
        return edit(user, id, model);
    }

    @PostMapping("/programs/ProgramAdminRemoveStaff")
    @RequiresPrivilege(value = {"_admin", "_admin.programs"}, level = SecurityInfoManager.WRITE)
    public String removeStaff(LoggedInInfo user, @RequestParam int id, @RequestParam String staffProviderNo,
            PageMessages messages, Model model) {
        if (clinicalProgramManager.removeStaff(user, id, staffProviderNo)) {
            messages.addNoteText("Staff member removed from program (historical referral assignments preserved).");
        } else {
            messages.addErrorText("Unable to remove staff member.");
        }
        return edit(user, id, model);
    }

    private String listPage(LoggedInInfo user, Model model) {
        List<ClinicalProgram> programs = clinicalProgramManager.getProgramsForAdmin(user);
        Map<Integer, Long> enrolled =
                clinicalProgramManager.getEnrolledCounts(user, programs.stream().map(ClinicalProgram::getId).toList());
        Set<Integer> ownPrograms = clinicalProgramManager.getActiveStaffProgramIds(user);
        Map<Integer, String> enrolledDisplay = new HashMap<>();
        for (ClinicalProgram program : programs) {
            Integer id = program.getId();
            // How many patients a confidential program has is for its own staff only.
            enrolledDisplay.put(id, program.isConfidential() && !ownPrograms.contains(id)
                    ? "Restricted" : Long.toString(enrolled.getOrDefault(id, 0L)));
        }
        model.addAttribute("programs", programs);
        model.addAttribute("enrolledDisplay", enrolledDisplay);
        boolean multisite = IsPropertiesOn.isMultisitesEnable();
        model.addAttribute("multisiteEnabled", multisite);
        if (multisite) {
            Map<Integer, String> siteNames = new HashMap<>();
            siteDao.getAllSites().forEach(site -> siteNames.put(site.getSiteId(), site.getName()));
            model.addAttribute("siteNames", siteNames);
        }
        boolean canWriteProgramAdmin = securityInfoManager.hasPrivilege(user, "_admin", SecurityInfoManager.WRITE, (String) null)
                || securityInfoManager.hasPrivilege(user, "_admin.programs", SecurityInfoManager.WRITE, (String) null);
        model.addAttribute("canWriteProgramAdmin", canWriteProgramAdmin);
        return LIST_PAGE;
    }

    /** @param staffOf the stored program whose staff the page lists, or {@code null} after a refused save */
    private String formPage(LoggedInInfo user, ProgramAdminForm form, Integer staffOf, Model model) {
        model.addAttribute("programForm", form);
        boolean multisite = IsPropertiesOn.isMultisitesEnable();
        boolean siteRestricted = clinicalProgramManager.isSiteRestricted(user);
        model.addAttribute("multisiteEnabled", multisite);
        model.addAttribute("siteRestricted", siteRestricted);
        if (multisite) {
            List<Site> sites = clinicalProgramManager.getSelectableSites(user);
            model.addAttribute("availableSites", sites);
            Integer selected = form.siteId();
            // The site of a refused form is any number that was sent: its name is not for a user of one site.
            if (selected != null && (staffOf != null || !siteRestricted)
                    && sites.stream().noneMatch(site -> selected.equals(site.getSiteId()))) {
                model.addAttribute("inactiveSelectedSite", siteDao.getById(selected));
            }
        }
        List<Provider> providers = clinicalProgramManager.getSelectableProviders(user);
        model.addAttribute("activeProviders", providers);
        if (staffOf != null) {
            List<ClinicalProgramStaff> staff = clinicalProgramManager.getActiveStaff(user, staffOf);
            model.addAttribute("programStaff", staff);
            model.addAttribute("providerNames", namesOf(staff, providers));
        }
        return FORM_PAGE;
    }

    /** The names by provider number; staff that cannot be chosen any more is looked up one by one. */
    private Map<String, String> namesOf(List<ClinicalProgramStaff> staff, List<Provider> providers) {
        Map<String, String> names = new HashMap<>();
        providers.forEach(provider -> names.put(provider.getProviderNo(), provider.getFormattedName()));
        for (ClinicalProgramStaff member : staff) {
            names.computeIfAbsent(member.getProviderNo(), number -> {
                Provider provider = providerDao.getProvider(number);
                return provider == null ? number : provider.getFormattedName();
            });
        }
        return names;
    }
}
