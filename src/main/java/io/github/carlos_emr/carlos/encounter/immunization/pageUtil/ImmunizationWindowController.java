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
 * Modifications by CARLOS Contributors, 2026: rewritten from ViewClinical2Action.java.
 */

package io.github.carlos_emr.carlos.encounter.immunization.pageUtil;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.demographic.NamedPatientAccess;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/** The window for one dose of a schedule, and the first page of a new set of immunizations. */
@Controller
@RequiresPrivilege("_eChart")
public class ImmunizationWindowController {

    private final NamedPatientAccess patients;
    private final ImmunizationScheduleViewModelAssembler viewModels;

    /**
     * Creates the controller with patient access checking and dose-editor view-model assembly.
     *
     * @param patients   NamedPatientAccess validates optional patient parameters and chart locks
     * @param viewModels ImmunizationScheduleViewModelAssembler builds {@code ScheduleEdit.jsp} data
     */
    public ImmunizationWindowController(
            NamedPatientAccess patients,
            ImmunizationScheduleViewModelAssembler viewModels) {
        this.patients = patients;
        this.viewModels = viewModels;
    }

    @GetMapping("/encounter/immunization/ViewScheduleEdit")
    public String dose(HttpServletRequest request, LoggedInInfo user, Model model) {
        String node = request.getParameter("node");
        if (node == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        Integer patient = patients.require(request, user);
        model.addAttribute("page", viewModels.assembleScheduleEdit(user, patient, node, request.getParameter("name")));
        return "encounter/immunization/ScheduleEdit";
    }

    @GetMapping("/encounter/immunization/config/ViewCreateImmunizationSetInit")
    public String newSet(HttpServletRequest request, LoggedInInfo user) {
        patients.require(request, user);
        return "encounter/immunization/config/CreateImmunizationSetInit";
    }
}
