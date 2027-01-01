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
/*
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

import java.util.Collections;
import java.util.List;
import java.util.Map;

import jakarta.servlet.http.HttpServletRequest;

import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import io.github.carlos_emr.carlos.PMmodule.utility.RoleCache;
import io.github.carlos_emr.carlos.admin.service.PrivilegeChangeNotificationService;
import io.github.carlos_emr.carlos.admin.service.ProviderPrivilegeService;
import io.github.carlos_emr.carlos.admin.service.ProviderPrivilegeService.Outcome;
import io.github.carlos_emr.carlos.admin.service.ProviderPrivilegeService.PrivilegeGrant;
import io.github.carlos_emr.carlos.admin.service.ProviderPrivilegeService.PrivilegeWriteResult;
import io.github.carlos_emr.carlos.admin.service.RoleCatalogueService;
import io.github.carlos_emr.carlos.admin.service.RoleCatalogueService.NameSearch;
import io.github.carlos_emr.carlos.admin.service.RoleCatalogueService.NameState;
import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * The roles of the clinic: their names, and what a role or a single provider may do.
 *
 * <p>Whether this administrator may change this role, this provider and this security object is decided in
 * {@link RoleCatalogueService} and {@link ProviderPrivilegeService}, under the lock of the change.</p>
 */
@Controller
public class RoleController {

    /** The field for a security object that has no row in the list yet. */
    private static final String TYPED_OBJECT = "Name1";

    private static final Map<String, String> NAME_RESULTS = Map.of(
            "added", "admin.provideraddrole.msgAdded",
            "updated", "admin.provideraddrole.msgUpdated");

    private static final Map<NameState, String> NAME_STATES = Map.of(
            NameState.TOO_SHORT, "admin.provideraddrole.msgTypeRole",
            NameState.FREE, "admin.provideraddrole.msgNewRole",
            NameState.EDITABLE, "admin.provideraddrole.msgCanEdit",
            NameState.BLOCKED, "admin.provideraddrole.msgCannotSave");

    private static final Map<Outcome, String> PRIVILEGE_RESULTS = Map.of(
            Outcome.ADDED, "admin.providerPrivilege.msgAdded",
            Outcome.NOT_ADDED, "admin.providerPrivilege.msgUpdateFailed",
            Outcome.UPDATED, "admin.providerPrivilege.msgUpdated",
            Outcome.NOT_UPDATED, "admin.providerPrivilege.msgUpdateFailed",
            Outcome.DELETED, "admin.providerPrivilege.msgDeleted",
            Outcome.NOT_DELETED, "admin.providerPrivilege.msgDeleteFailed");

    private final RoleCatalogueService catalogue;
    private final ProviderPrivilegeService privileges;
    private final PrivilegeChangeNotificationService notices;
    private final SecurityInfoManager rights;
    private final RoleCache roleCache;
    private final ProviderPrivilegeViewModelAssembler privilegeViews;

    public RoleController(RoleCatalogueService catalogue, ProviderPrivilegeService privileges,
            PrivilegeChangeNotificationService notices, SecurityInfoManager rights, RoleCache roleCache,
            ProviderPrivilegeViewModelAssembler privilegeViews) {
        this.catalogue = catalogue;
        this.privileges = privileges;
        this.notices = notices;
        this.rights = rights;
        this.roleCache = roleCache;
        this.privilegeViews = privilegeViews;
    }

    /**
     * What the page "Add A Role" shows.
     *
     * @param name      the name in the field
     * @param message   the key of the text above the form
     * @param saved     whether the text says that the name was stored
     * @param addable   whether this user can add the name as a new role
     * @param renamable whether this user can give the role of this name another one
     * @param names     the names of all roles, which the field suggests
     */
    public record RoleNamePage(String name, String message, boolean saved, boolean addable, boolean renamable,
            List<String> names) {
    }

    /** The empty form, or the name that the change before it stored. */
    @GetMapping(value = "/admin/ProviderAddRole", params = "!submit")
    @RequiresPrivilege({"_admin", "_admin.userAdmin"})
    public String showNames(HttpServletRequest request, Model model) {
        return ChangeNotice.take(request, RoleController.class)
                .map(change -> namePage(change.names().getFirst(), NAME_RESULTS.get(change.code()), true, null, model))
                .orElseGet(() -> namePage("", "admin.provideraddrole.title2", false, null, model));
    }

    @GetOrPostMapping("/admin/ProviderAddRoleSearch")
    @RequiresPrivilege({"_admin", "_admin.userAdmin"})
    public String searchName(@RequestParam(name = "role_name", defaultValue = "") String name, LoggedInInfo user, Model model) {
        boolean mayChange = (rights.hasPrivilege(user, "_admin", SecurityInfoManager.WRITE, null)
                || rights.hasPrivilege(user, "_admin.userAdmin", SecurityInfoManager.WRITE, null))
                && !catalogue.isSiteScoped(user);
        NameSearch found = catalogue.search(user, name, mayChange);
        return namePage(found.name(), NAME_STATES.get(found.state()), false, mayChange ? found.state() : null, model);
    }

    /** @param searchedName the name that was looked up; a text that was changed after the search is not stored */
    @PostMapping("/admin/ProviderAddRoleAdd")
    @RequiresPrivilege(value = {"_admin", "_admin.userAdmin"}, level = SecurityInfoManager.WRITE)
    public String addName(@RequestParam("role_name") String name, @RequestParam String searchedName, LoggedInInfo user,
            HttpServletRequest request, Model model) {
        boolean stored = name.equals(searchedName) && catalogue.add(user, name, request.getRemoteAddr());
        return afterChange(stored, "added", name, request, model);
    }

    /** @param searchedName the name that the role has now */
    @PostMapping("/admin/ProviderAddRoleSave")
    @RequiresPrivilege(value = {"_admin", "_admin.userAdmin"}, level = SecurityInfoManager.WRITE)
    public String renameRole(@RequestParam("role_name") String name, @RequestParam String searchedName, LoggedInInfo user,
            HttpServletRequest request, Model model) {
        return afterChange(catalogue.rename(user, searchedName, name, request.getRemoteAddr()), "updated", name, request, model);
    }

    private String afterChange(boolean stored, String done, String name, HttpServletRequest request, Model model) {
        if (!stored) {
            return namePage(name, NAME_STATES.get(NameState.BLOCKED), false, null, model);
        }
        roleCache.reload();
        ChangeNotice.leave(request, RoleController.class, done, name);
        return "redirect:/admin/ProviderAddRole";
    }

    private String namePage(String name, String message, boolean saved, NameState offered, Model model) {
        model.addAttribute("rolePage", new RoleNamePage(name, message, saved, offered == NameState.FREE,
                offered == NameState.EDITABLE, catalogue.names()));
        return "admin/providerAddRole";
    }

    /** The list, cut to a role or a security object with the filter. */
    @GetOrPostMapping(value = "/admin/ProviderPrivilege", params = {"!submit", "!buttonUpdate"})
    @RequiresPrivilege(value = {"_admin", "_admin.userAdmin"}, level = SecurityInfoManager.WRITE)
    public String showPrivileges(@RequestParam(defaultValue = "") String keyword, LoggedInInfo user, Model model) {
        model.addAttribute("page", privilegeViews.assemble(user, keyword));
        return "admin/providerPrivilege";
    }

    /** @param roleUserGroup1 the provider that the rights are for if no role was chosen */
    @PostMapping("/admin/ProviderPrivilegeAdd")
    @RequiresPrivilege(value = "_admin", level = SecurityInfoManager.WRITE)
    public String addPrivileges(@RequestParam(defaultValue = "") String roleUserGroup,
            @RequestParam(defaultValue = "") String roleUserGroup1,
            @RequestParam(defaultValue = "") String keyword, LoggedInInfo user, HttpServletRequest request,
            PageMessages messages, Model model) {
        String owner = StringUtils.defaultIfBlank(roleUserGroup, roleUserGroup1).trim();
        PrivilegeWriteResult result = privileges.addPrivileges(user, owner, tickedObjects(request), request.getRemoteAddr());
        return afterPrivilegeChange(result, owner, keyword, user, request, messages, model);
    }

    @PostMapping("/admin/ProviderPrivilegeUpdate")
    @RequiresPrivilege(value = "_admin", level = SecurityInfoManager.WRITE)
    public String updatePrivilege(@RequestParam String roleUserGroup, @RequestParam String objectName,
            @RequestParam(defaultValue = "") String priority,
            @RequestParam(defaultValue = "") String keyword, LoggedInInfo user, HttpServletRequest request,
            PageMessages messages, Model model) {
        PrivilegeWriteResult result = privileges.updatePrivilege(user, roleUserGroup, objectName,
                tickedLetters(request, "privilege"), priority, request.getRemoteAddr());
        return afterPrivilegeChange(result, roleUserGroup, keyword, user, request, messages, model);
    }

    @PostMapping("/admin/ProviderPrivilegeDelete")
    @RequiresPrivilege(value = "_admin", level = SecurityInfoManager.WRITE)
    public String deletePrivilege(@RequestParam String roleUserGroup, @RequestParam String objectName,
            @RequestParam(defaultValue = "") String keyword, LoggedInInfo user, HttpServletRequest request,
            PageMessages messages, Model model) {
        PrivilegeWriteResult result = privileges.deletePrivilege(user, roleUserGroup, objectName, request.getRemoteAddr());
        return afterPrivilegeChange(result, roleUserGroup, keyword, user, request, messages, model);
    }

    /**
     * Shows the list with a line for each row. There can be a line for every security object, too many for the address of a
     * redirect; the service refuses a request that is sent again, because the row is stored or gone already.
     */
    private String afterPrivilegeChange(PrivilegeWriteResult result, String owner, String keyword, LoggedInInfo user,
            HttpServletRequest request, PageMessages messages, Model model) {
        if (result.changed()) {
            notices.privilegesChanged(owner, user, request.getRemoteAddr());
        }
        model.addAttribute("privilegeResults", result.rows().stream().map(row -> messages.text(
                PRIVILEGE_RESULTS.get(row.outcome()), row.roleUserGroup(), row.objectName(), row.privilege())).toList());
        model.addAttribute("page", privilegeViews.assemble(user, keyword));
        return "admin/providerPrivilege";
    }

    /** The names of the fields hold the security object: {@code object$_x}, {@code privilege$_x$r}, {@code priority$_x}. */
    private static List<PrivilegeGrant> tickedObjects(HttpServletRequest request) {
        return Collections.list(request.getParameterNames()).stream().filter(field -> field.startsWith("object$"))
                .map(field -> field.substring("object$".length()))
                .map(field -> new PrivilegeGrant(TYPED_OBJECT.equals(field) ? request.getParameter("object$" + field).trim() : field,
                        tickedLetters(request, "privilege$" + field + "$"), request.getParameter("priority$" + field)))
                .filter(grant -> !grant.objectName().isEmpty()).toList();
    }

    /** The letters that stand behind the prefix in the names of the ticked boxes. */
    private static String tickedLetters(HttpServletRequest request, String prefix) {
        return String.join("", Collections.list(request.getParameterNames()).stream().filter(field -> field.startsWith(prefix))
                .map(field -> field.substring(prefix.length())).toList());
    }
}
