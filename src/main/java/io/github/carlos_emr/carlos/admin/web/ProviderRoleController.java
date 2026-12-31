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

    /**
     * The list, cut to a name with the filter.
     *
     * @param done what the request before this one did, with the role and the provider that it was about
     */
    @GetOrPostMapping(value = "/admin/ProviderRole", params = {"!submit", "!buttonUpdate", "!buttonSetPrimaryRole"})
    @RequiresPrivilege({"_admin", "_admin.userAdmin"})
    public String show(@RequestParam(defaultValue = "") String keyword, @RequestParam(defaultValue = "") String done,
            @RequestParam(defaultValue = "") String role, @RequestParam(defaultValue = "") String provider,
            LoggedInInfo user, PageMessages messages, HttpServletRequest request, Model model) {
        String result = RESULTS.get(done);
        if (result != null) {
            model.addAttribute("roleResult", messages.text(result, role, provider));
        }
        model.addAttribute("roleList", list.load(user, keyword, programs.resolve(request.getServletContext())));
        return "admin/providerRole";
    }

    @PostMapping("/admin/ProviderRoleAdd")
    @RequiresPrivilege(value = {"_admin", "_admin.userAdmin"}, level = SecurityInfoManager.WRITE)
    public String add(@RequestParam String providerId, @RequestParam String roleNew,
            @RequestParam(defaultValue = "") String keyword, @RequestParam(defaultValue = "") String scrollPosition,
            LoggedInInfo user, HttpServletRequest request) {
        if (NO_ROLE.equals(roleNew)) {
            return listAfter("notAdded", roleNew, providerId, keyword, scrollPosition);
        }
        changes.add(user, providerId, roleNew, programs.resolve(request.getServletContext()), request.getRemoteAddr());
        notices.providerChanged(providerId, user, request.getRemoteAddr());
        return listAfter("added", roleNew, providerId, keyword, scrollPosition);
    }

    /** @param roleOld the role that the administrator saw in the row */
    @PostMapping("/admin/ProviderRoleUpdate")
    @RequiresPrivilege(value = {"_admin", "_admin.userAdmin"}, level = SecurityInfoManager.WRITE)
    public String update(@RequestParam String providerId, @RequestParam int roleId, @RequestParam String roleOld,
            @RequestParam String roleNew, @RequestParam(defaultValue = "") String keyword,
            @RequestParam(defaultValue = "") String scrollPosition, LoggedInInfo user, HttpServletRequest request) {
        boolean changed = !NO_ROLE.equals(roleNew) && changes.replace(user, providerId, roleId, roleOld, roleNew,
                programs.resolve(request.getServletContext()), request.getRemoteAddr());
        if (changed) {
            notices.providerChanged(providerId, user, request.getRemoteAddr());
        }
        return listAfter(changed ? "updated" : "notUpdated", roleNew, providerId, keyword, scrollPosition);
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
        return listAfter(deleted ? "deleted" : "notDeleted", roleOld, providerId, keyword, scrollPosition);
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
        return listAfter(changed ? "updated" : "notUpdated", primaryRoleRole, primaryRoleProvider, keyword, scrollPosition);
    }

    /** The list as the administrator left it: with the same filter and at the same place. */
    private static String listAfter(String done, String role, String providerNo, String keyword, String scrollPosition) {
        return "redirect:" + LocalAddress.of("/admin/ProviderRole").withOptional("keyword", keyword)
                .withOptional("scrollPosition", scrollPosition)
                .with("done", done).with("role", role).with("provider", providerNo);
    }
}
