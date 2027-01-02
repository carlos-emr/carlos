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
package io.github.carlos_emr.carlos.oscarWorkflow;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * The Rh negative pregnancies that are being followed, with the week of each and what is due.
 *
 * @since 2026-04-14
 */
@Controller
public class WorkFlowListController {

    private final WorkFlowListViewModelAssembler viewModelAssembler;

    /**
     * Creates the controller with its view model assembler.
     *
     * @param viewModelAssembler WorkFlowListViewModelAssembler assembler for active RH workflow rows
     */
    public WorkFlowListController(WorkFlowListViewModelAssembler viewModelAssembler) {
        this.viewModelAssembler = viewModelAssembler;
    }

    /**
     * Renders the active RH workflow queue for the signed-in caller.
     *
     * @param request HttpServletRequest the incoming request
     * @param user    LoggedInInfo the authenticated caller
     * @param model   Model the view model map
     * @return String logical view name {@code oscarWorkflow/WorkFlowList}
     */
    @GetMapping("/oscarWorkflow/WorkFlowList")
    @RequiresPrivilege("_rx")
    public String show(HttpServletRequest request, LoggedInInfo user, Model model) {
        Object name = request.getAttribute("name");
        String headerName = name instanceof String text ? text : "";
        model.addAttribute("page", viewModelAssembler.assemble(user, request.getContextPath(), headerName));
        return "oscarWorkflow/WorkFlowList";
    }
}
