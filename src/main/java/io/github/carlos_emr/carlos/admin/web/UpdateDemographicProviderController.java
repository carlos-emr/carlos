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
package io.github.carlos_emr.carlos.admin.web;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.carlos.admin.service.DemographicProviderReassignmentService;
import io.github.carlos_emr.carlos.admin.service.DemographicProviderReassignmentService.Position;
import io.github.carlos_emr.carlos.admin.web.UpdateDemographicProviderViewModel.ProviderOption;
import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.managers.ProviderManager2;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Administration &gt; Update Patient Provider: gives the patients of one provider to another one, for a range of last
 * names. The service also checks the right to change each of these patients.
 *
 * @since 2026-04-05
 */
@Controller
public class UpdateDemographicProviderController {


    private final DemographicProviderReassignmentService reassignments;
    private final ProviderManager2 providers;

    public UpdateDemographicProviderController(DemographicProviderReassignmentService reassignments,
                                               ProviderManager2 providers) {
        this.reassignments = reassignments;
        this.providers = providers;
    }

    /**
     * One of the four forms of the page. An empty provider means "no provider".
     *
     * @param last_name_from the first letter of the range, {@code A} to {@code Z}
     * @param last_name_to   its last letter
     */
    public record ReassignmentForm(String oldcust, String newcust, String last_name_from, String last_name_to) {
    }

    /** @param changed how many records the last change concerned */
    @GetMapping(value = "/admin/UpdateDemographicProvider", params = "!update")
    @RequiresPrivilege("_admin.misc")
    public String show(@RequestParam(required = false) Integer changed, LoggedInInfo user, Model model) {
        List<Provider> active = providers.getProviders(user, true);
        List<ProviderOption> options = active == null ? List.of() : active.stream()
                .map(provider -> new ProviderOption(provider.getProviderNo(), provider.getFormattedName()))
                .toList();
        model.addAttribute("page", new UpdateDemographicProviderViewModel(changed, options));
        return "admin/updatedemographicprovider";
    }

    @PostMapping("/admin/UpdateDemographicProviderMrp")
    @RequiresPrivilege(value = "_admin.misc", level = SecurityInfoManager.WRITE)
    public String reassignMrp(@ModelAttribute ReassignmentForm form, LoggedInInfo user) {
        return reassign(Position.MRP, form, user);
    }

    @PostMapping("/admin/UpdateDemographicProviderNurse")
    @RequiresPrivilege(value = "_admin.misc", level = SecurityInfoManager.WRITE)
    public String reassignNurse(@ModelAttribute ReassignmentForm form, LoggedInInfo user) {
        return reassign(Position.NURSE, form, user);
    }

    @PostMapping("/admin/UpdateDemographicProviderMidwife")
    @RequiresPrivilege(value = "_admin.misc", level = SecurityInfoManager.WRITE)
    public String reassignMidwife(@ModelAttribute ReassignmentForm form, LoggedInInfo user) {
        return reassign(Position.MIDWIFE, form, user);
    }

    @PostMapping("/admin/UpdateDemographicProviderResident")
    @RequiresPrivilege(value = "_admin.misc", level = SecurityInfoManager.WRITE)
    public String reassignResident(@ModelAttribute ReassignmentForm form, LoggedInInfo user) {
        return reassign(Position.RESIDENT, form, user);
    }

    private String reassign(Position position, ReassignmentForm form, LoggedInInfo user) {
        try {
            int changed = reassignments.reassign(user, position, form.oldcust(), form.newcust(), form.last_name_from(),
                    form.last_name_to());
            return "redirect:" + LocalAddress.of("/admin/UpdateDemographicProvider").with("changed", changed);
        } catch (IllegalArgumentException invalid) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid provider or name range");
        }
    }
}
