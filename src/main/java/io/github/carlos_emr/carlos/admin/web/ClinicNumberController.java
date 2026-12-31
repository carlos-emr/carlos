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
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.admin.web;

import java.io.IOException;
import java.util.Objects;

import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.admin.service.ClinicNumberService;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.JsonResponseWriter;
import io.github.carlos_emr.carlos.utility.LocaleUtils;

/**
 * Administration &gt; Billing &gt; Manage Clinic NBR Codes. The script of the page sends its two forms and reads
 * the JSON answers.
 *
 * @since 2026-12-19
 */
@Controller
public class ClinicNumberController {

    private final ClinicNumberService clinicNumbers;

    public ClinicNumberController(ClinicNumberService clinicNumbers) {
        this.clinicNumbers = clinicNumbers;
    }

    @GetMapping("/admin/ViewClinicNbrManage")
    @RequiresPrivilege("_admin")
    public String show(HttpServletRequest request, Model model) {
        model.addAttribute("clinicNumbers", clinicNumbers.inUse());
        model.addAttribute("serverStartTime", Objects.toString(CarlosProperties.getInstance().getStartTime(), ""));
        model.addAttribute("pageLang", LocaleUtils.resolveBundleLocale(request).getLanguage());
        return "admin/clinicNbrManage";
    }

    /** Answers with the number of the new row: the page lists and removes codes by it, not by their value. */
    @PostMapping("/admin/clinicNbrManageAdd")
    @RequiresPrivilege(value = "_admin", level = SecurityInfoManager.WRITE)
    public void add(@RequestParam(defaultValue = "") String nbr, @RequestParam(defaultValue = "") String nbrDesc,
            HttpServletResponse response) throws IOException {
        Integer id = null;
        String error = "";
        if (nbr.isEmpty()) {
            error = "Add Failure: Cannot add NBR with empty value.";
        } else {
            int added = clinicNumbers.add(nbr, nbrDesc);
            if (added == 0) {
                error = "Add Failure: Could not add entry to database.";
            } else {
                id = added;
            }
        }
        JsonResponseWriter.write(response, new Added("add", nbr, nbrDesc, id, id != null, error));
    }

    @PostMapping("/admin/clinicNbrManageRemove")
    @RequiresPrivilege(value = "_admin", level = SecurityInfoManager.WRITE)
    public void remove(@RequestParam int nbr, HttpServletResponse response) throws IOException {
        boolean removed = clinicNumbers.remove(nbr);
        JsonResponseWriter.write(response, new Removed("remove", nbr, removed,
                removed ? "" : "Remove Failure: Could not remove entry from database."));
    }

    private record Added(String method, String nbr, String nbrDesc,
            @JsonInclude(JsonInclude.Include.NON_NULL) Integer id, boolean success, String error) {
    }

    private record Removed(String method, int nbr, boolean success, String error) {
    }
}
