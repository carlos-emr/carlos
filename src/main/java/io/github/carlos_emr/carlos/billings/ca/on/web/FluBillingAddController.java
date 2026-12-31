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

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.billings.ca.on.service.FluBillingPersistenceService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Saves the bill for a flu shot and says in a small window whether that worked. No page of CARLOS sends this.
 *
 * @since 2026-04-05
 */
@Controller
public class FluBillingAddController {

    private final FluBillingPersistenceService bills;

    public FluBillingAddController(FluBillingPersistenceService bills) {
        this.bills = bills;
    }

    @PostMapping("/billing/CA/ON/specialtyBilling/fluBilling/DbAddFluBilling")
    @RequiresPrivilege(value = "_admin.billing", level = SecurityInfoManager.WRITE)
    public String save(@ModelAttribute FluBillForm form, LoggedInInfo user, Model model) {
        model.addAttribute("billSaved", bills.save(form, user.getLoggedInProviderNo()));
        return "billing/CA/ON/specialtyBilling/fluBilling/dbAddFluBilling";
    }
}
