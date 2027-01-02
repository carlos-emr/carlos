/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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



import jakarta.validation.Valid;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import io.github.carlos_emr.carlos.app.mvc.PageMessages;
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

    private final BillingFormConfigurationService configuration;
    private final ClinicLocationDao places;

    public BillingLocationController(BillingFormConfigurationService configuration, ClinicLocationDao places) {
        this.configuration = configuration;
        this.places = places;
    }

    @GetMapping(path = LOCATIONS, params = "!submit")
    public String show(Model model) {
        return page(NewBillingLocationsForm.EMPTY, model);
    }

    @PostMapping("/billing/CA/ON/ManageBillingLocationDelete")
    public String delete(@RequestParam(name = "location_no", defaultValue = "") String locationNo) {
        if (!locationNo.isEmpty()) {
            configuration.deleteLocation(locationNo);
        }
        return "redirect:" + LOCATIONS;
    }

    /** Adds all places that were typed, or none of them. */
    @PostMapping("/billing/CA/ON/DbManageBillingLocation")
    public String add(@Valid @ModelAttribute NewBillingLocationsForm form, BindingResult problems, PageMessages messages,
                      Model model) {
        if (problems.hasErrors()) {
            messages.addErrors(problems);
            return page(form, model);
        }
        configuration.saveLocations(form.places().stream().map(BillingLocationController::location).toList());
        return "redirect:" + LOCATIONS;
    }

    private static ClinicLocation location(NewBillingLocationsForm.Line line) {
        ClinicLocation location = new ClinicLocation();
        location.setClinicLocationNo(line.number());
        location.setClinicNo(CLINIC);
        location.setClinicLocationName(line.description());
        return location;
    }

    private String page(NewBillingLocationsForm form, Model model) {
        model.addAttribute("newLocations", form.lines());
        model.addAttribute("manageLocationModel", new ManageBillingLocationViewModel(places.findByClinicNo(CLINIC).stream()
                .map(location -> new ClinicLocationRow(location.getClinicLocationNo(), location.getClinicLocationName()))
                .toList()));
        return "billing/CA/ON/manageBillingLocation";
    }
}
