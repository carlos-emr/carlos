/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.data.MeasurementMapConfig;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * The mapping of laboratory and flowsheet codes to LOINC codes: its table, and the adding, replacing and removing of
 * rows. A page that wrote gets the {@code outcome}: {@code success}, {@code failure}, or {@code failedcheck} if the
 * LOINC code is already mapped for that laboratory.
 */
@Controller
@RequiresPrivilege(value = {"_admin", "_admin.measurements"}, level = SecurityInfoManager.WRITE)
public class MeasurementMapController {

    private static final String TABLE = "encounter/oscarMeasurements/removeMeasurementMap";
    private static final String ADD_FORM = "encounter/oscarMeasurements/addMeasurementMap";

    @GetMapping("/encounter/oscarMeasurements/RemoveMeasurementMap")
    public String show() {
        return TABLE;
    }

    @PostMapping("/encounter/oscarMeasurements/RemoveMeasurementMap")
    public String remove(LoggedInInfo user, Model model, @RequestParam(required = false) Integer id) {
        if (id != null) {
            new MeasurementMapConfig().removeMapping(id, user.getLoggedInProviderNo());
        }
        model.addAttribute("outcome", id == null ? "failure" : "success");
        return TABLE;
    }

    @GetMapping("/encounter/oscarMeasurements/AddMeasurementMap")
    public String showAddForm() {
        return ADD_FORM;
    }

    @PostMapping("/encounter/oscarMeasurements/AddMeasurementMap")
    public String add(Model model, @RequestParam String identifier, @RequestParam("loinc_code") String loincCode) {
        model.addAttribute("outcome", map(identifier, loincCode));
        return ADD_FORM;
    }

    @PostMapping("/encounter/oscarMeasurements/NewMeasurementMap")
    public String addLoincCode(Model model, @RequestParam String identifier,
                               @RequestParam("loinc_code") String loincCode) {
        model.addAttribute("outcome", map(identifier, loincCode));
        return "encounter/oscarMeasurements/newMeasurementMap";
    }

    /** Maps the code of a row to another LOINC code. The old row stays if the new one cannot be written. */
    @PostMapping("/encounter/oscarMeasurements/RemapMeasurementMap")
    public String replace(LoggedInInfo user, Model model, @RequestParam int id, @RequestParam String identifier,
                          @RequestParam String name, @RequestParam String type,
                          @RequestParam("loinc_code") String loincCode) {
        String outcome = map(identifier, type, name, loincCode);
        if ("success".equals(outcome)) {
            new MeasurementMapConfig().removeMapping(id, user.getLoggedInProviderNo());
        }
        model.addAttribute("outcome", outcome);
        return "encounter/oscarMeasurements/remapMeasurementMap";
    }

    /** @param identifier "code,labType,name"; the name may itself contain commas */
    private static String map(String identifier, String loincCode) {
        String[] measurement = identifier.split(",", 3);
        return measurement.length < 3 ? "failure" : map(measurement[0], measurement[1], measurement[2], loincCode);
    }

    private static String map(String code, String labType, String name, String loincCode) {
        if (loincCode.isBlank() || "0".equals(loincCode)) {
            return "failure"; // The list says "None Selected".
        }
        MeasurementMapConfig mappings = new MeasurementMapConfig();
        if (mappings.checkLoincMapping(loincCode, labType)) {
            return "failedcheck";
        }
        mappings.mapMeasurement(code, loincCode, name, labType);
        return "success";
    }
}
