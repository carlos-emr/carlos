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
package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.access.OnlyInProvince;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.OnThirdPartyAddressEditViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingThirdPartyService;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingThirdPartyService.AddressSaveResult;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.OnThirdPartyAddressEditViewModel;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * The bill-to address book of the clinic as the receipt of a private bill opens it. Ontario has the same addresses with
 * pages of its own.
 *
 * @since 2026-04-13
 */
@Controller
@OnlyInProvince(OnlyInProvince.Province.BRITISH_COLUMBIA)
@RequiresPrivilege(value = "_billing", level = SecurityInfoManager.WRITE)
public class BillToAddressController {

    private final BillingThirdPartyService addresses;
    private final OnThirdPartyAddressEditViewModelAssembler editor;
    private final BcThirdPartyAddressSearchViewModelAssembler searchAssembler;

    public BillToAddressController(BillingThirdPartyService addresses,
                                   OnThirdPartyAddressEditViewModelAssembler editor,
                                   BcThirdPartyAddressSearchViewModelAssembler searchAssembler) {
        this.addresses = addresses;
        this.editor = editor;
        this.searchAssembler = searchAssembler;
    }

    /** The page sends its own searches here too. */
    @GetOrPostMapping("/billing/CA/BC/ViewOnSearch3rdBillAddr")
    public String showSearch(
            @RequestParam(name = "param", required = false) String param,
            @RequestParam(name = "param2", required = false) String param2,
            @RequestParam(name = "keyword", required = false) String keyword,
            @RequestParam(name = "search_mode", required = false) String searchMode,
            @RequestParam(name = "orderby", required = false) String orderBy,
            @RequestParam(name = "limit1", required = false) String limit1,
            @RequestParam(name = "limit2", required = false) String limit2,
            @RequestParam(name = "submit", required = false) String submit,
            Model model) {
        model.addAttribute("page", searchAssembler.assemble(
                param, param2, keyword, searchMode, orderBy, limit1, limit2, submit));
        return "billing/CA/BC/onSearch3rdBillAddr";
    }

    @PostMapping(value = "/billing/CA/BC/OnAddEdit3rdAddr", params = {"!submit", "!action"})
    public String openEditor(Model model) {
        return page(editor.beforeSearch(), model);
    }

    @PostMapping("/billing/CA/BC/OnAddEdit3rdAddrSearch")
    public String searchCompany(@RequestParam(name = "company_name", required = false) String companyName, Model model) {
        return page(editor.search(companyName), model);
    }

    /** Changes the address that the search has found. */
    @PostMapping("/billing/CA/BC/OnAddEdit3rdAddrSave")
    public String saveAddress(@RequestParam("id") Integer id,
                              @RequestParam(name = "searchedName", required = false) String searchedName,
                              HttpServletRequest request, HttpServletResponse response, Model model) {
        AddressSaveResult result = addresses.saveSearchedAddress(request, response, id, searchedName);
        return page(editor.afterSave(request, id, result), model);
    }

    /** Adds an address under a name that the search has not found. */
    @PostMapping("/billing/CA/BC/OnAddEdit3rdAddrAdd")
    public String addAddress(@RequestParam(name = "searchedName", required = false) String searchedName,
                             HttpServletRequest request, HttpServletResponse response, Model model) {
        AddressSaveResult result = addresses.saveSearchedAddress(request, response, null, searchedName);
        return page(editor.afterSave(request, null, result), model);
    }

    private static String page(OnThirdPartyAddressEditViewModel addrModel, Model model) {
        model.addAttribute("addrModel", addrModel);
        return "billing/CA/BC/onAddEdit3rdAddr";
    }
}
