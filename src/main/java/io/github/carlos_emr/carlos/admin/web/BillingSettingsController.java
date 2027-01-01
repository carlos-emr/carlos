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

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.admin.service.BillingSettings;
import io.github.carlos_emr.carlos.admin.service.BillingSettingsService;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingFormData;
import io.github.carlos_emr.carlos.clinic.ClinicData;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * What a clinic in British Columbia sets for its bills. In Ontario the page says that there is nothing to set.
 *
 * @since 2026-04-05
 */
@Controller
public class BillingSettingsController {

    private final BillingSettingsService billingSettings;
    private final SecurityInfoManager rights;

    public BillingSettingsController(BillingSettingsService billingSettings, SecurityInfoManager rights) {
        this.billingSettings = billingSettings;
        this.rights = rights;
    }

    @GetMapping(value = "/admin/BillingSettings", params = "!dboperation")
    @RequiresPrivilege("_admin")
    public String show(LoggedInInfo user, Model model) {
        model.addAttribute("ontarioBilling", CarlosProperties.getInstance().isOntarioBillingRegion());
        if (hasSettings()) {
            BillingFormData lists = new BillingFormData();
            model.addAttribute("settings", billingSettings.load());
            model.addAttribute("serviceLocations", lists.getVisitType("BC"));
            model.addAttribute("billingForms", lists.getFormList());
            model.addAttribute("clinicAddress", new ClinicData().getLabel());
            model.addAttribute("maySave", rights.hasPrivilege(user, "_admin", "w", null));
        }
        return "admin/billingSettings";
    }

    @PostMapping("/admin/BillingSettingsSave")
    @RequiresPrivilege(value = "_admin", level = SecurityInfoManager.WRITE)
    public String save(@RequestParam(name = "auto_populate_refer", required = false) boolean autoPopulateReferrer,
            @RequestParam(name = "bc_default_service_location", required = false) String serviceLocation,
            @RequestParam(name = "default_billing_form", required = false) String billingForm,
            @RequestParam(name = "invoice_use_custom_clinic_info", required = false) boolean customClinicInfo,
            @RequestParam(name = "invoice_custom_clinic_info", required = false) String clinicInfo,
            LoggedInInfo user, Model model) {
        if (hasSettings()) {
            billingSettings.save(new BillingSettings(autoPopulateReferrer, serviceLocation, billingForm,
                    customClinicInfo, clinicInfo));
            model.addAttribute("saved", true);
        }
        return show(user, model);
    }

    private static boolean hasSettings() {
        return CarlosProperties.getInstance().isBritishColumbiaBillingRegion();
    }
}
