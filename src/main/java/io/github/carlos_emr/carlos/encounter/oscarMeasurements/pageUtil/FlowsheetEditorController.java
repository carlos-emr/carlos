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

package io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.demographic.NamedPatientAccess;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/** The older editor of flowsheets. */
@Controller
@RequiresPrivilege("_eChart")
public class FlowsheetEditorController {

    private final NamedPatientAccess patients;

    public FlowsheetEditorController(NamedPatientAccess patients) {
        this.patients = patients;
    }

    @GetMapping("/encounter/oscarMeasurements/adminFlowsheet/ViewFlowsheetManager")
    public String list(HttpServletRequest request, LoggedInInfo user) {
        patients.require(request, user);
        return "encounter/oscarMeasurements/adminFlowsheet/FlowsheetManager";
    }

    @GetMapping("/encounter/oscarMeasurements/adminFlowsheet/ViewFlowsheetEditor")
    public String flowsheet(HttpServletRequest request, LoggedInInfo user) {
        patients.require(request, user);
        return "encounter/oscarMeasurements/adminFlowsheet/FlowsheetEditor";
    }

    @GetMapping("/encounter/oscarMeasurements/adminFlowsheet/ViewFlowsheetItemEditor")
    public String item(HttpServletRequest request, LoggedInInfo user) {
        patients.require(request, user);
        return "encounter/oscarMeasurements/adminFlowsheet/FlowsheetItemEditor";
    }

    @GetMapping("/encounter/oscarMeasurements/adminFlowsheet/ViewFlowsheetAdd")
    public String newItem(HttpServletRequest request, LoggedInInfo user) {
        patients.require(request, user);
        return "encounter/oscarMeasurements/adminFlowsheet/FlowsheetAdd";
    }

    @GetMapping("/encounter/oscarMeasurements/adminFlowsheet/ViewFlowsheetAddTarget")
    public String newTarget(HttpServletRequest request, LoggedInInfo user) {
        patients.require(request, user);
        return "encounter/oscarMeasurements/adminFlowsheet/FlowsheetAddTarget";
    }

    @GetMapping("/encounter/oscarMeasurements/adminFlowsheet/ViewFlowsheetAddWarning")
    public String newWarning(HttpServletRequest request, LoggedInInfo user) {
        patients.require(request, user);
        return "encounter/oscarMeasurements/adminFlowsheet/FlowsheetAddWarning";
    }
}
