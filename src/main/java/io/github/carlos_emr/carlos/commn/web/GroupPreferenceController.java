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

package io.github.carlos_emr.carlos.commn.web;

import org.apache.commons.lang3.StringUtils;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.commn.dao.CtlBillingServiceDao;
import io.github.carlos_emr.carlos.commn.service.GroupBillingFormService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/** Administration > Group Preferences: the default billing form of the provider groups. */
@Controller
@RequiresPrivilege(value = "_admin", level = SecurityInfoManager.WRITE)
public class GroupPreferenceController {

    private final CtlBillingServiceDao billingForms;
    private final GroupBillingFormService groupForms;

    public GroupPreferenceController(CtlBillingServiceDao billingForms, GroupBillingFormService groupForms) {
        this.billingForms = billingForms;
        this.groupForms = groupForms;
    }

    /** @param chosenForm the form whose groups get a tick; without one there is nothing to save */
    @GetMapping(value = "/admin/GroupPreference", params = "!method")
    public String show(@RequestParam(defaultValue = "") String chosenForm,
                       @RequestParam(defaultValue = "false") boolean saved, Model model) {
        model.addAttribute("forms", billingForms.getUniqueServiceTypes());
        model.addAttribute("chosenForm", chosenForm);
        model.addAttribute("groups", groupForms.groups(chosenForm));
        model.addAttribute("saved", saved);
        return "admin/groupPreferences";
    }

    @PostMapping("/admin/GroupPreferenceSave")
    public String save(@ModelAttribute GroupPreferenceForm form, LoggedInInfo user) {
        if (StringUtils.isBlank(form.chosenForm())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        groupForms.setDefault(user, form.chosenForm(), form.data(), form.released());
        return "redirect:" + LocalAddress.of("/admin/GroupPreference").with("chosenForm", form.chosenForm())
                .with("saved", true);
    }
}
