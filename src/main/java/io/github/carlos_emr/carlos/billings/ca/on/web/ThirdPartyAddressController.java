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

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.OnThirdPartyAddressEditViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.OnThirdPartyBillingAddressSearchViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingThirdPartyService;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingThirdPartyService.AddressSaveResult;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.OnThirdPartyAddressEditViewModel;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * The bill-to address book of the clinic: the window in which a bill picks an address, and the editor. In the editor the
 * user searches a company name first and then changes the address found or adds a new one.
 *
 * @since 2026-04-13
 */
@Controller
public class ThirdPartyAddressController {

    private final BillingThirdPartyService addresses;
    private final OnThirdPartyAddressEditViewModelAssembler editor;
    private final OnThirdPartyBillingAddressSearchViewModelAssembler choice;

    public ThirdPartyAddressController(BillingThirdPartyService addresses,
                                       OnThirdPartyAddressEditViewModelAssembler editor,
                                       OnThirdPartyBillingAddressSearchViewModelAssembler choice) {
        this.addresses = addresses;
        this.editor = editor;
        this.choice = choice;
    }

    @GetOrPostMapping("/billing/CA/ON/ViewOnSearch3rdBillAddr")
    @RequiresPrivilege("_billing")
    public String chooseAddress(@ModelAttribute ThirdPartyAddressSearchForm search, Model model) {
        model.addAttribute("searchAddrModel",
                choice.assemble(search.param(), search.keyword(), search.search_mode(), search.limit1()));
        return "billing/CA/ON/onSearch3rdBillAddr";
    }

    @PostMapping(value = "/billing/CA/ON/OnAddEdit3rdAddr", params = {"!submit", "!action"})
    @RequiresPrivilege(value = "_billing", level = SecurityInfoManager.WRITE)
    public String openEditor(Model model) {
        return page(editor.beforeSearch(), model);
    }

    @PostMapping("/billing/CA/ON/OnAddEdit3rdAddrSearch")
    @RequiresPrivilege(value = "_billing", level = SecurityInfoManager.WRITE)
    public String searchCompany(@RequestParam(name = "company_name", required = false) String companyName, Model model) {
        return page(editor.search(companyName), model);
    }

    /** Changes the address that the search has found. */
    @PostMapping("/billing/CA/ON/OnAddEdit3rdAddrSave")
    @RequiresPrivilege(value = "_billing", level = SecurityInfoManager.WRITE)
    public String saveAddress(@RequestParam("id") Integer id,
                              @RequestParam(name = "searchedName", required = false) String searchedName,
                              HttpServletRequest request, HttpServletResponse response, Model model) {
        AddressSaveResult result = addresses.saveSearchedAddress(request, response, id, searchedName);
        return page(editor.afterSave(request, id, result), model);
    }

    /** Adds an address under a name that the search has not found. */
    @PostMapping("/billing/CA/ON/OnAddEdit3rdAddrAdd")
    @RequiresPrivilege(value = "_billing", level = SecurityInfoManager.WRITE)
    public String addAddress(@RequestParam(name = "searchedName", required = false) String searchedName,
                             HttpServletRequest request, HttpServletResponse response, Model model) {
        AddressSaveResult result = addresses.saveSearchedAddress(request, response, null, searchedName);
        return page(editor.afterSave(request, null, result), model);
    }

    private static String page(OnThirdPartyAddressEditViewModel addrModel, Model model) {
        model.addAttribute("addrModel", addrModel);
        return "billing/CA/ON/onAddEdit3rdAddr";
    }
}
