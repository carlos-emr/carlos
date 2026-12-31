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

import java.util.Map;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.carlos.admin.service.PrimaryRoleProgramResolver;
import io.github.carlos_emr.carlos.admin.service.PrivilegeChangeNotificationService;
import io.github.carlos_emr.carlos.admin.service.ProviderRoleListLoader;
import io.github.carlos_emr.carlos.admin.service.ProviderRoleUpdateService;
import io.github.carlos_emr.carlos.admin.service.ProviderRoleUpdateService.Assignment;
import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * The roles of the providers: the list, and giving, changing and taking away a role. Whether this administrator may change
 * this provider and this role is decided in {@link ProviderRoleUpdateService}, under the lock of the change.
 *
 * <p>ONE ID and SMART hear about a change after it is stored.</p>
 */
@Controller
public class ProviderRoleController {

    /** What the list of roles holds instead of a role. */
    private static final String NO_ROLE = "-";

    private static final Map<String, String> RESULTS = Map.of(
            "added", "admin.providerrole.msgAdded",
            "held", "admin.providerrole.msgAlreadyHeld",
            "notAdded", "admin.providerrole.msgNotAdded",
            "updated", "admin.providerrole.msgUpdated",
            "notUpdated", "admin.providerrole.msgNotUpdated",
            "deleted", "admin.providerrole.msgDeleted",
            "notDeleted", "admin.providerrole.msgNotDeleted");

    private final ProviderRoleListLoader list;
    private final ProviderRoleUpdateService changes;
    private final PrimaryRoleProgramResolver programs;
    private final PrivilegeChangeNotificationService notices;

    public ProviderRoleController(ProviderRoleListLoader list, ProviderRoleUpdateService changes,
            PrimaryRoleProgramResolver programs, PrivilegeChangeNotificationService notices) {
        this.list = list;
        this.changes = changes;
        this.programs = programs;
        this.notices = notices;
    }

    /** The list, cut to a name with the filter, and what the change before it did. */
    @GetOrPostMapping(value = "/admin/ProviderRole", params = {"!submit", "!buttonUpdate", "!buttonSetPrimaryRole"})
    @RequiresPrivilege({"_admin", "_admin.userAdmin"})
    public String show(@RequestParam(defaultValue = "") String keyword, LoggedInInfo user, PageMessages messages,
            HttpServletRequest request, Model model) {
        ChangeNotice.take(request, ProviderRoleController.class).ifPresent(change -> model.addAttribute("roleResult",
                messages.text(RESULTS.get(change.code()), change.names().toArray())));
        model.addAttribute("roleList", list.load(user, keyword, programs.resolve(request.getServletContext())));
        return "admin/providerRole";
    }

    @PostMapping("/admin/ProviderRoleAdd")
    @RequiresPrivilege(value = {"_admin", "_admin.userAdmin"}, level = SecurityInfoManager.WRITE)
    public String add(@RequestParam String providerId, @RequestParam String roleNew,
            @RequestParam(defaultValue = "") String keyword, @RequestParam(defaultValue = "") String scrollPosition,
            LoggedInInfo user, HttpServletRequest request) {
        if (NO_ROLE.equals(roleNew)) {
            ChangeNotice.leave(request, ProviderRoleController.class, "notAdded", roleNew, providerId);
        } else {
            Assignment assignment = changes.add(user, providerId, roleNew, programs.resolve(request.getServletContext()),
                    request.getRemoteAddr());
            afterAssignment(assignment, "added", roleNew, providerId, user, request);
        }
        return listWith(keyword, scrollPosition);
    }

    /** @param roleOld the role that the administrator saw in the row */
    @PostMapping("/admin/ProviderRoleUpdate")
    @RequiresPrivilege(value = {"_admin", "_admin.userAdmin"}, level = SecurityInfoManager.WRITE)
    public String update(@RequestParam String providerId, @RequestParam int roleId, @RequestParam String roleOld,
            @RequestParam String roleNew, @RequestParam(defaultValue = "") String keyword,
            @RequestParam(defaultValue = "") String scrollPosition, LoggedInInfo user, HttpServletRequest request) {
        if (NO_ROLE.equals(roleNew)) {
            ChangeNotice.leave(request, ProviderRoleController.class, "notUpdated", roleNew, providerId);
        } else {
            Assignment assignment = changes.replace(user, providerId, roleId, roleOld, roleNew,
                    programs.resolve(request.getServletContext()), request.getRemoteAddr());
            afterAssignment(assignment, "updated", roleNew, providerId, user, request);
        }
        return listWith(keyword, scrollPosition);
    }

    /** @param roleOld the role that the administrator saw in the row */
    @PostMapping("/admin/ProviderRoleDelete")
    @RequiresPrivilege(value = {"_admin", "_admin.userAdmin"}, level = SecurityInfoManager.WRITE)
    public String delete(@RequestParam String providerId, @RequestParam int roleId, @RequestParam String roleOld,
            @RequestParam(defaultValue = "") String keyword, @RequestParam(defaultValue = "") String scrollPosition,
            LoggedInInfo user, HttpServletRequest request) {
        boolean deleted = changes.delete(user, providerId, roleId, roleOld,
                programs.resolve(request.getServletContext()), request.getRemoteAddr());
        if (deleted) {
            notices.providerChanged(providerId, user, request.getRemoteAddr());
        }
        ChangeNotice.leave(request, ProviderRoleController.class, deleted ? "deleted" : "notDeleted", roleOld, providerId);
        return listWith(keyword, scrollPosition);
    }

    @PostMapping("/admin/ProviderRoleSetPrimary")
    @RequiresPrivilege(value = {"_admin", "_admin.userAdmin"}, level = SecurityInfoManager.WRITE)
    public String setPrimary(@RequestParam String primaryRoleProvider, @RequestParam String primaryRoleRole,
            @RequestParam(defaultValue = "") String keyword, @RequestParam(defaultValue = "") String scrollPosition,
            LoggedInInfo user, HttpServletRequest request) {
        Long program = programs.resolve(request.getServletContext());
        if (program == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "providers have no primary role here");
        }
        boolean changed = changes.setPrimary(user, primaryRoleProvider, primaryRoleRole, program, request.getRemoteAddr());
        if (changed) {
            notices.providerChanged(primaryRoleProvider, user, request.getRemoteAddr());
        }
        ChangeNotice.leave(request, ProviderRoleController.class, changed ? "updated" : "notUpdated", primaryRoleRole,
                primaryRoleProvider);
        return listWith(keyword, scrollPosition);
    }

    /** @param stored the code of the notice for a role that was stored */
    private void afterAssignment(Assignment assignment, String stored, String role, String providerNo, LoggedInInfo user,
            HttpServletRequest request) {
        String code = switch (assignment) {
            case STORED -> stored;
            case HELD_ALREADY -> "held";
            case ROW_CHANGED -> "notUpdated";
        };
        if (assignment == Assignment.STORED) {
            notices.providerChanged(providerNo, user, request.getRemoteAddr());
        }
        ChangeNotice.leave(request, ProviderRoleController.class, code, role, providerNo);
    }

    /** The list as the administrator left it: with the same filter and at the same place. */
    private static String listWith(String keyword, String scrollPosition) {
        return "redirect:" + LocalAddress.of("/admin/ProviderRole").withOptional("keyword", keyword)
                .withOptional("scrollPosition", scrollPosition);
    }
}
