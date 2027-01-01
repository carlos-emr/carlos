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
 *
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.eform.web;

import jakarta.servlet.http.HttpServletRequest;

import org.apache.commons.lang3.StringUtils;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.eform.service.EFormGroupService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.RequestNegotiation;
import io.github.carlos_emr.carlos.utility.ScheduleNav;

/**
 * Administration &gt; Forms/eForms &gt; Manage eForm Groups: what the forms of the page change. Each change ends on the page
 * with the group that was changed.
 *
 * @since 2026-12-31
 */
@Controller
@RequiresPrivilege(value = {"_admin.eform", "_admin"}, level = SecurityInfoManager.WRITE)
public class EFormGroupController {

    private final EFormGroupService groups;

    public EFormGroupController(EFormGroupService groups) {
        this.groups = groups;
    }

    @PostMapping("/eform/addGroup")
    public String create(@RequestParam(required = false) String groupName, HttpServletRequest request) {
        if (!EFormGroupService.isUsableName(groupName)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        groups.create(groupName);
        return groupsPage(groupName, request);
    }

    /** @param fid the form; the page sends none if the library has no form to choose, and then nothing changes */
    @PostMapping("/eform/addToGroup")
    public String addForm(@RequestParam(required = false) Integer fid,
            @RequestParam(required = false) String groupName, HttpServletRequest request) {
        if (fid != null) {
            if (StringUtils.isEmpty(groupName)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
            }
            groups.addForm(groupName, fid);
        }
        return groupsPage(groupName, request);
    }

    @PostMapping("/eforms/removeFromGroup")
    public String removeForm(@RequestParam Integer fid, @RequestParam String groupName, HttpServletRequest request) {
        if (fid <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        groups.removeForm(groupName, fid);
        return groupsPage(groupName, request);
    }

    @PostMapping("/eforms/delGroup")
    public String delete(@RequestParam("group_name") String groupName, HttpServletRequest request) {
        groups.delete(groupName);
        return groupsPage(null, request);
    }

    /**
     * The list of groups, with the one that was open. A page of the schedule goes back to Administration, because only that
     * page has the navigation bar; a panel that is already inside it loads the list alone.
     */
    private static String groupsPage(String groupName, HttpServletRequest request) {
        LocalAddress page;
        if (ScheduleNav.isActive(request) && !RequestNegotiation.isAjax(request)) {
            page = LocalAddress.of("/administration").with("show", "FormsGroups");
        } else {
            page = LocalAddress.of("/eform/efmmanageformgroups").withOptional("orderby", request.getParameter("orderby"));
        }
        return "redirect:" + page.withOptional("group_view", groupName)
                .withOptional(ScheduleNav.PARAM, ScheduleNav.paramValue(request));
    }
}
