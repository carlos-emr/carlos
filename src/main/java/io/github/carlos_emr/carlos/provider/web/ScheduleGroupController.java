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
package io.github.carlos_emr.carlos.provider.web;

import java.util.Enumeration;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;

import io.github.carlos_emr.carlos.admin.service.AdminScheduleGroupService;
import io.github.carlos_emr.carlos.admin.service.UserAdminTargetValidator;
import io.github.carlos_emr.carlos.admin.web.AdminScheduleGroupViewModelAssembler;
import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.commn.service.MyGroupMembershipService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.provider.service.ScheduleGroupSaveService;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * The groups of providers whose schedules are shown side by side.
 *
 * @since 2026-12-29
 */
@Controller
public class ScheduleGroupController {

    private final UserAdminTargetValidator scope;
    private final MyGroupMembershipService memberships;
    private final ScheduleGroupViewModelAssembler assembler;
    private final ScheduleGroupSaveService groupSaver;
    private final AdminScheduleGroupViewModelAssembler adminAssembler;
    private final AdminScheduleGroupService adminGroupSaver;

    public ScheduleGroupController(UserAdminTargetValidator scope, MyGroupMembershipService memberships,
            ScheduleGroupViewModelAssembler assembler, ScheduleGroupSaveService groupSaver,
            AdminScheduleGroupViewModelAssembler adminAssembler, AdminScheduleGroupService adminGroupSaver) {
        this.scope = scope;
        this.memberships = memberships;
        this.assembler = assembler;
        this.groupSaver = groupSaver;
        this.adminAssembler = adminAssembler;
        this.adminGroupSaver = adminGroupSaver;
    }

    /** The groups in the administration; an administrator of single sites sees only the members who work there. */
    @GetMapping("/admin/ViewAdminDisplayMyGroup")
    @RequiresPrivilege({"_admin", "_admin.schedule"})
    public String showAllGroups(LoggedInInfo user, Model model) {
        model.addAttribute("page", adminAssembler.assembleList(user));
        return "admin/admindisplaymygroup";
    }

    /** The form for a new group. Only who may store one may open it. */
    @GetMapping(value = "/admin/AdminNewGroup", params = "!submit")
    @RequiresPrivilege(value = "_admin.schedule.groupCreate", level = SecurityInfoManager.WRITE)
    public String showNewGroupOfAdministration(LoggedInInfo user, Model model) {
        model.addAttribute("page", adminAssembler.assembleNewGroup(user));
        return "admin/adminnewgroup";
    }

    /** Takes the members out that are ticked in the list of the administration, and says so. */
    @PostMapping("/admin/AdminNewGroupDeleteMembers")
    @RequiresPrivilege(value = "_admin.schedule.groupCreate", level = SecurityInfoManager.WRITE)
    public String deleteMembersOfAdministration(HttpServletRequest request, LoggedInInfo user, Model model) {
        memberships.deleteSelectedMembers(user, request.getParameterMap());
        model.addAttribute("membersDeleted", true);
        return "admin/adminnewgroup";
    }

    /** The page stores the group. An administrator of single sites may only take providers who work there. */
    @PostMapping("/admin/AdminSaveMyGroup")
    @RequiresPrivilege(value = "_admin.schedule.groupCreate", level = SecurityInfoManager.WRITE)
    public String saveGroup(HttpServletRequest request, LoggedInInfo user, Model model) {
        String[] chosenRows = request.getParameterValues("data");
        if (chosenRows != null && scope.isSiteScoped(user)) {
            for (String row : chosenRows) {
                if (!scope.sharesActiveSiteWith(user, request.getParameter("provider_no" + row))) {
                    throw new SecurityException(UserAdminTargetValidator.OUT_OF_SCOPE);
                }
            }
        }
        model.addAttribute("groupSaved", adminGroupSaver.saveGroup(user, request.getParameterMap()) > 0);
        return "admin/adminsavemygroup";
    }

    /** The groups in the preferences of a provider. {@code providercontrol.jsp} includes this page, for GET and for POST. */
    @GetOrPostMapping("/provider/ViewProviderDisplayMyGroup")
    @RequiresPrivilege("_admin")
    public String showGroups(Model model) {
        model.addAttribute("page", assembler.assembleList());
        return "provider/providerdisplaymygroup";
    }

    /** {@code providercontrol.jsp} includes this page as well, for GET and for POST. */
    @GetOrPostMapping("/provider/ViewProviderNewGroup")
    @RequiresPrivilege(value = "_admin", level = SecurityInfoManager.WRITE)
    public String showNewGroup(LoggedInInfo user, Model model) {
        model.addAttribute("page", assembler.assembleNewGroup(user));
        return "provider/providernewgroup";
    }

    /** The page stores the group. An administrator of single sites may only take providers who work there. */
    @PostMapping("/provider/SaveMyGroup")
    @RequiresPrivilege(value = "_admin", level = SecurityInfoManager.WRITE)
    public String saveNewGroup(HttpServletRequest request, LoggedInInfo user) {
        if (scope.isSiteScoped(user)) {
            Enumeration<String> parameterNames = request.getParameterNames();
            while (parameterNames.hasMoreElements()) {
                String parameterName = parameterNames.nextElement();
                if (!parameterName.matches("data[0-9]+")) {
                    continue;
                }
                String[] rowNumbers = request.getParameterValues(parameterName);
                if (rowNumbers == null) {
                    continue;
                }
                for (String rowNumber : rowNumbers) {
                    String providerNo = rowNumber == null ? null : request.getParameter("provider_no" + rowNumber);
                    if (!scope.sharesActiveSiteWith(user, providerNo)) {
                        throw new SecurityException(UserAdminTargetValidator.OUT_OF_SCOPE);
                    }
                }
            }
        }
        if (groupSaver.saveNewGroup(request.getParameterMap()) == 1) {
            return "redirect:/provider/ViewProviderDisplayMyGroup";
        }
        return "provider/providersavemygroup";
    }

    /** Takes the members out that are marked in the groups of the preferences. */
    @PostMapping("/provider/DeleteMyGroupMembers")
    @RequiresPrivilege(value = "_admin", level = SecurityInfoManager.WRITE)
    public String deleteMembers(HttpServletRequest request, LoggedInInfo user) {
        memberships.deleteSelectedMembers(user, request.getParameterMap());
        return "redirect:/provider/ViewProviderDisplayMyGroup";
    }
}
