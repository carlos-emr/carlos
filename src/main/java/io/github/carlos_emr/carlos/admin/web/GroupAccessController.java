/*
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 *
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.admin.web;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.carlos.admin.service.GroupAccessRestrictionService;
import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/** Administration &gt; Schedule Management &gt; Access Control: which providers may not open a schedule. */
@Controller
@RequiresPrivilege(value = "_admin", level = SecurityInfoManager.WRITE)
public class GroupAccessController {

    private final GroupAccessRestrictionService restrictions;

    public GroupAccessController(GroupAccessRestrictionService restrictions) {
        this.restrictions = restrictions;
    }

    /** @param chosen the group or the provider whose schedule was chosen on the page */
    @GetMapping(value = "/admin/GroupNoAcl", params = "!method")
    public String show(@RequestParam(name = "chosen_group", defaultValue = "") String chosen, Model model) {
        model.addAttribute("chosenGroup", chosen);
        model.addAttribute("access", restrictions.load(chosen));
        return "admin/groupnoacl";
    }

    /** @param restricted numbers of the ticked providers; none lifts all restrictions */
    @PostMapping("/admin/GroupNoAclSave")
    public String save(@RequestParam("chosen_group") String chosen,
            @RequestParam(name = "data", required = false) List<String> restricted, LoggedInInfo user) {
        if (chosen.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        restrictions.replace(chosen, restricted == null ? List.of() : restricted, user.getLoggedInProviderNo());
        return "redirect:" + LocalAddress.of("/admin/GroupNoAcl").with("chosen_group", chosen);
    }
}
