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
package io.github.carlos_emr.carlos.encounter.immunization.config.pageUtil;

import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.encounter.immunization.service.ImmunizationSetGrid;
import io.github.carlos_emr.carlos.encounter.immunization.service.ImmunizationSetPersister;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.apache.commons.collections4.ListUtils;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.List;

/** The immunization sets of the clinic, which are the templates for the schedules of patients. */
@Controller
public class ImmunizationSetController {

    private static final String TO_LIST = "redirect:/encounter/immunization/config/initConfig";

    private final SecurityInfoManager security;
    private final ImmunizationSetPersister persister;
    private final ImmunizationSetViewModelAssembler viewModels;

    /**
     * Creates the controller with privilege checks, set persistence, and view-model assembly.
     *
     * @param security   SecurityInfoManager privilege checks
     * @param persister  ImmunizationSetPersister set mutation service
     * @param viewModels ImmunizationSetViewModelAssembler builds list, display, and grid view models
     */
    public ImmunizationSetController(
            SecurityInfoManager security,
            ImmunizationSetPersister persister,
            ImmunizationSetViewModelAssembler viewModels) {
        this.security = security;
        this.persister = persister;
        this.viewModels = viewModels;
    }

    /** @param stat 0 for the sets in use, 2 for the deleted ones */
    @GetMapping("/encounter/immunization/config/initConfig")
    @RequiresPrivilege(value = "_prevention", level = SecurityInfoManager.WRITE)
    public String list(HttpServletRequest request, LoggedInInfo user, Model model,
            @RequestParam(defaultValue = "0") int stat) {
        requireChartRead(user);
        model.addAttribute("page", viewModels.assembleList(stat, request.getContextPath()));
        return "encounter/immunization/config/AdministrateImmunizationSets";
    }

    @GetMapping("/encounter/immunization/config/ImmunizationSetDisplay")
    @RequiresPrivilege(value = "_prevention", level = SecurityInfoManager.WRITE)
    public String show(HttpServletRequest request, LoggedInInfo user, Model model, @RequestParam int setId) {
        requireChartRead(user);
        model.addAttribute("page", viewModels.assembleDisplay(setId, request.getContextPath()));
        return "encounter/immunization/config/ImmunizationSetDisplay";
    }

    /** Shows the empty grid of a new set, or the form for its name and size again with what is wrong. */
    @PostMapping("/encounter/immunization/config/CreateInitImmunization")
    @RequiresPrivilege(value = "_prevention", level = SecurityInfoManager.WRITE)
    public String showGrid(LoggedInInfo user, @Valid @ModelAttribute NewImmunizationSetForm form,
            BindingResult problems, PageMessages messages, Model model) {
        requireChartRead(user);
        if (problems.hasErrors()) {
            messages.addErrors(problems);
            return "encounter/immunization/config/CreateImmunizationSetInit";
        }
        model.addAttribute("page", viewModels.assembleConfig(
                form.setName(), Integer.parseInt(form.numRows()), Integer.parseInt(form.numCols())));
        return "encounter/immunization/config/CreateImmunizationSetConfig";
    }

    /** Stores a new set, whose author is the user. {@link ImmunizationSetGrid} names the fields of the grid. */
    @PostMapping("/encounter/immunization/config/CreateImmunizationSetConfig")
    @RequiresPrivilege(value = "_prevention", level = SecurityInfoManager.WRITE)
    public String create(HttpServletRequest request, LoggedInInfo user, @RequestParam(defaultValue = "") String name) {
        persister.create(name, user.getLoggedInProviderNo(), ImmunizationSetGrid.of(request::getParameter));
        return TO_LIST;
    }

    /** @param chkSetId the sets that were ticked */
    @PostMapping(value = "/encounter/immunization/config/deleteImmunizationSet", params = "!operation")
    @RequiresPrivilege(value = "_demographic", level = SecurityInfoManager.WRITE)
    public String delete(@RequestParam(required = false) List<Integer> chkSetId) {
        persister.setDeleted(ListUtils.emptyIfNull(chkSetId), true);
        return TO_LIST;
    }

    /** Takes deleted sets back into use, and shows the deleted ones again. */
    @PostMapping("/encounter/immunization/config/restoreImmunizationSet")
    @RequiresPrivilege(value = "_demographic", level = SecurityInfoManager.WRITE)
    public String restore(@RequestParam(required = false) List<Integer> chkSetId) {
        persister.setDeleted(ListUtils.emptyIfNull(chkSetId), false);
        return TO_LIST + "?stat=" + ImmunizationSetPersister.DELETED;
    }

    private void requireChartRead(LoggedInInfo user) {
        if (!security.hasPrivilege(user, "_eChart", SecurityInfoManager.READ, (String) null)) {
            throw new SecurityException("missing required sec object (_eChart)");
        }
    }
}
