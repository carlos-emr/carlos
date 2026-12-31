/*
 * Copyright (c) 2026 CARLOS EMR Project. All Rights Reserved.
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
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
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
 * Modifications by CARLOS Contributors, 2026: rewritten from ViewMeasurementMap2Action.java and
 * ViewClinical2Action.java.
 */

package io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.demographic.NamedPatientAccess;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/** The pages that open the settings of the measurements, and the mapping of laboratory codes to them. */
@Controller
@RequiresPrivilege("_eChart")
public class MeasurementSettingsController {

    private final NamedPatientAccess patients;

    public MeasurementSettingsController(NamedPatientAccess patients) {
        this.patients = patients;
    }

    @GetMapping("/encounter/oscarMeasurements/ViewCustomization")
    public String settings(HttpServletRequest request, LoggedInInfo user) {
        patients.require(request, user);
        return "encounter/oscarMeasurements/Customization";
    }

    @GetMapping("/encounter/oscarMeasurements/ViewExportMeasurement")
    public String export(HttpServletRequest request, LoggedInInfo user) {
        patients.require(request, user);
        return "encounter/oscarMeasurements/exportMeasurement";
    }

    @GetMapping("/encounter/oscarMeasurements/ViewViewMeasurementMap")
    @RequiresPrivilege({"_admin", "_admin.measurements"})
    public String mapping() {
        return "encounter/oscarMeasurements/viewMeasurementMap";
    }

    @GetMapping("/encounter/oscarMeasurements/ViewAddMeasurementMap")
    @RequiresPrivilege({"_admin", "_admin.measurements"})
    public String newMapping() {
        return "encounter/oscarMeasurements/addMeasurementMap2";
    }

    @GetMapping("/encounter/oscarMeasurements/ViewNewMeasurementMap")
    @RequiresPrivilege({"_admin", "_admin.measurements"})
    public String newCode() {
        return "encounter/oscarMeasurements/newMeasurementMap";
    }

    @GetMapping("/encounter/oscarMeasurements/ViewRemapMeasurementMap")
    @RequiresPrivilege({"_admin", "_admin.measurements"})
    public String changeMapping() {
        return "encounter/oscarMeasurements/remapMeasurementMap";
    }
}
