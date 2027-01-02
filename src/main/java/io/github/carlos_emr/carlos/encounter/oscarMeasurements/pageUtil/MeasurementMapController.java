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
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.service.MeasurementMapService;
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

    private final MeasurementMapService mappings;
    private final CarlosMeasurementMapViewModelAssembler maps;

    public MeasurementMapController(MeasurementMapService mappings,
                                    CarlosMeasurementMapViewModelAssembler maps) {
        this.mappings = mappings;
        this.maps = maps;
    }

    @GetMapping("/encounter/oscarMeasurements/RemoveMeasurementMap")
    public String show(Model model, @RequestParam(required = false) String searchstring) {
        model.addAttribute("page", maps.removeTable(searchstring, null));
        return TABLE;
    }

    @PostMapping("/encounter/oscarMeasurements/RemoveMeasurementMap")
    public String remove(LoggedInInfo user, Model model, @RequestParam(required = false) Integer id,
                         @RequestParam(required = false) String searchstring) {
        if (id != null) {
            mappings.remove(id, user.getLoggedInProviderNo());
        }
        String outcome = id == null ? "failure" : "success";
        model.addAttribute("outcome", outcome);
        model.addAttribute("page", maps.removeTable(searchstring, outcome));
        return TABLE;
    }

    @GetMapping("/encounter/oscarMeasurements/AddMeasurementMap")
    public String showAddForm(Model model, @RequestParam(required = false) String identifier,
                              @RequestParam(required = false) String searchstring) {
        model.addAttribute("page", maps.addForm(identifier, searchstring, null));
        return ADD_FORM;
    }

    @PostMapping("/encounter/oscarMeasurements/AddMeasurementMap")
    public String add(Model model, @RequestParam String identifier, @RequestParam("loinc_code") String loincCode,
                      @RequestParam(required = false) String searchstring) {
        String outcome = map(identifier, loincCode);
        model.addAttribute("outcome", outcome);
        model.addAttribute("page", maps.addForm(identifier, searchstring, outcome));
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
                          @RequestParam("loinc_code") String loincCode,
                          @RequestParam(required = false) String searchstring) {
        String outcome = mappings.replace(id, identifier, type, name, loincCode, user.getLoggedInProviderNo());
        model.addAttribute("outcome", outcome);
        model.addAttribute("page", maps.remapForm(String.valueOf(id), identifier, name, type, searchstring, outcome));
        return "encounter/oscarMeasurements/remapMeasurementMap";
    }

    /** @param identifier "code,labType,name"; the name may itself contain commas */
    private String map(String identifier, String loincCode) {
        String[] measurement = identifier.split(",", 3);
        return measurement.length < 3 ? "failure" : mappings.map(measurement[0], measurement[1], measurement[2], loincCode);
    }
}
