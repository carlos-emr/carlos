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

import java.io.IOException;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import io.github.carlos_emr.carlos.admin.service.NoteRoleRepairService;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.RefusalNotice;

/**
 * Administration &gt; Fix notes with invalid role.
 *
 * @since 2026-04-05
 */
@Controller
@RequiresPrivilege(value = "_admin", level = SecurityInfoManager.WRITE)
public class FixRolesOnNotesController {

    private final NoteRoleRepairService repair;

    public FixRolesOnNotesController(NoteRoleRepairService repair) {
        this.repair = repair;
    }

    /** @param fixed whether the page confirms a repair instead of offering one */
    @GetMapping(value = "/admin/FixRolesOnNotes", params = "!action")
    public String show(@RequestParam(name = "fixed", defaultValue = "false") boolean fixed, Model model) {
        model.addAttribute("fixed", fixed);
        if (!fixed) {
            model.addAttribute("roles", repair.roles());
        }
        return "admin/fixRolesOnNotes";
    }

    @PostMapping("/admin/FixRolesOnNotesRun")
    public String run(@RequestParam("role_to") int role, LoggedInInfo user, HttpServletRequest request,
            HttpServletResponse response) throws IOException {
        if (!repair.giveRoleToNotesWithoutOne(user, role)) {
            RefusalNotice.send(request, response, HttpServletResponse.SC_BAD_REQUEST,
                    "admin.fixRolesOnNotes.errorRole", "Must set a valid destination role");
            return null;
        }
        return "redirect:/admin/FixRolesOnNotes?fixed=true";
    }
}
