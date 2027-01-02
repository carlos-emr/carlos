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
 * Modifications by CARLOS Contributors, 2026: rewritten from SaveBillingPreferences2Action.java and
 * ViewBillingPreferences2Action.java.
 */

package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.carlos.app.mvc.access.OnlyInProvince;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.billings.ca.bc.service.BillingPreferencesService;
import io.github.carlos_emr.carlos.billings.ca.bc.service.BillingPreferencesService.Preferences;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * "BC Billing Preferences" of the signed-in user. A provider number in the request has no effect.
 *
 * @since 2026-12-31
 */
@Controller
@OnlyInProvince(OnlyInProvince.Province.BRITISH_COLUMBIA)
@RequiresPrivilege(value = "_billing", level = SecurityInfoManager.WRITE)
public class BillingPreferencesController {

    private final BillingPreferencesService preferences;
    private final BillingPreferencesViewModelAssembler preferencesViewModel;

    public BillingPreferencesController(BillingPreferencesService preferences,
                                        BillingPreferencesViewModelAssembler preferencesViewModel) {
        this.preferences = preferences;
        this.preferencesViewModel = preferencesViewModel;
    }

    @GetMapping("/billing/CA/BC/viewBillingPreferencesAction")
    public String show(LoggedInInfo user, Model model) {
        Preferences stored = preferences.of(user);
        model.addAttribute("defaultBillingProvider", stored.defaultBillingProvider());
        model.addAttribute("referral", String.valueOf(stored.referral()));
        model.addAttribute("defaultBillingForm", stored.defaultBillingForm());
        model.addAttribute("defaultServiceLocation", stored.defaultServiceLocation());
        model.addAttribute("payeeProviderNo", stored.payeeProviderNo());
        model.addAttribute("invoicePayeeInfo", stored.invoicePayeeInfo());
        model.addAttribute("billingProviderList", preferences.billingProviders(user));
        model.addAttribute("billingFormList", preferences.billingForms());
        model.addAttribute("serviceLocationList", preferences.serviceLocations());
        model.addAttribute("providerList", preferences.payees(user));
        model.addAttribute("preferencesPage", preferencesViewModel.assemble(user));
        return "billing/CA/BC/billingPreferences";
    }

    /** Saves the page, and shows it again as it is stored. */
    @PostMapping("/billing/CA/BC/saveBillingPreferencesAction")
    public String save(@ModelAttribute BillingPreferencesForm form, LoggedInInfo user, Model model) {
        if (form.referral() == null || form.payeeProviderNo() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        preferences.save(user, form.preferences());
        return show(user, model);
    }
}
