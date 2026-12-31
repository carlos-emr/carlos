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
package io.github.carlos_emr.carlos.billings.ca.on.web;

import java.util.ArrayList;
import java.util.List;

import jakarta.servlet.http.HttpServletRequest;

import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingFormConfigurationService;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.ManageBillingLocationViewModel;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.ManageBillingLocationViewModel.ClinicLocationRow;
import io.github.carlos_emr.carlos.commn.dao.ClinicLocationDao;
import io.github.carlos_emr.carlos.commn.model.ClinicLocation;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

/**
 * The places at which a clinic sees its patients, as the bills name them.
 *
 * @since 2026-04-13
 */
@Controller
@RequiresPrivilege(value = "_admin.billing", level = SecurityInfoManager.WRITE)
public class BillingLocationController {

    private static final String LOCATIONS = "/billing/CA/ON/ManageBillingLocation";
    private static final int CLINIC = 1;
    private static final int NEW_LOCATIONS = 5;

    private final BillingFormConfigurationService configuration;
    private final ClinicLocationDao locations;

    public BillingLocationController(BillingFormConfigurationService configuration, ClinicLocationDao locations) {
        this.configuration = configuration;
        this.locations = locations;
    }

    @GetMapping(path = LOCATIONS, params = "!submit")
    public String show(Model model) {
        model.addAttribute("manageLocationModel", new ManageBillingLocationViewModel(locations.findByClinicNo(CLINIC).stream()
                .map(location -> new ClinicLocationRow(location.getClinicLocationNo(), location.getClinicLocationName()))
                .toList()));
        return "billing/CA/ON/manageBillingLocation";
    }

    @PostMapping("/billing/CA/ON/ManageBillingLocationDelete")
    public String delete(@RequestParam(name = "location_no", defaultValue = "") String locationNo) {
        if (!locationNo.isEmpty()) {
            configuration.deleteLocation(locationNo);
        }
        return "redirect:" + LOCATIONS;
    }

    /** Adds the places in the fields {@code location1} to {@code location5} that have a description. */
    @PostMapping("/billing/CA/ON/DbManageBillingLocation")
    public String add(HttpServletRequest request) {
        List<ClinicLocation> added = new ArrayList<>();
        for (int i = 1; i <= NEW_LOCATIONS; i++) {
            String number = request.getParameter("location" + i);
            String description = request.getParameter("location" + i + "desc");
            if (StringUtils.isNoneEmpty(number, description)) {
                ClinicLocation location = new ClinicLocation();
                location.setClinicLocationNo(number);
                location.setClinicNo(CLINIC);
                location.setClinicLocationName(description);
                added.add(location);
            }
        }
        configuration.saveLocations(added);
        return "redirect:" + LOCATIONS;
    }
}
