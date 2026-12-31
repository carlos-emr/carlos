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

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.AddEditServiceCodeViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.service.ServiceCodePersister;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.AddEditServiceCodeViewModel;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * The administration page of the OHIP service codes and their fees. A code has one entry for each issue date. The user
 * searches a code first and then changes one of its entries or adds another one.
 *
 * @since 2026-04-13
 */
@Controller
@RequiresPrivilege(value = "_admin.billing", level = SecurityInfoManager.WRITE)
public class ServiceCodeController {

    private final AddEditServiceCodeViewModelAssembler editor;
    private final ServiceCodePersister serviceCodes;

    public ServiceCodeController(AddEditServiceCodeViewModelAssembler editor, ServiceCodePersister serviceCodes) {
        this.editor = editor;
        this.serviceCodes = serviceCodes;
    }

    @GetMapping(value = "/billing/CA/ON/AddEditServiceCode", params = {"!submitFrm", "!action"})
    public String openEditor(Model model) {
        return page(editor.beforeSearch(), model);
    }

    @PostMapping("/billing/CA/ON/AddEditServiceCodeSearch")
    public String searchCode(@RequestParam("service_code") String serviceCode, Model model) {
        return page(editor.search(serviceCode), model);
    }

    /** Fills the fields with another entry of the code that was searched. */
    @PostMapping("/billing/CA/ON/AddEditServiceCodeEntry")
    public String chooseEntry(@RequestParam("service_code") String serviceCode,
                              @RequestParam("billingservice_no") int entryNo, Model model) {
        return page(editor.chooseEntry(serviceCode, entryNo), model);
    }

    @PostMapping("/billing/CA/ON/AddEditServiceCodeSave")
    public String saveEntry(@ModelAttribute ServiceCodeForm entry, Model model) {
        return page(editor.afterSave(serviceCodes.saveEntry(entry)), model);
    }

    @PostMapping("/billing/CA/ON/AddEditServiceCodeAdd")
    public String addEntry(@ModelAttribute ServiceCodeForm entry, Model model) {
        return page(editor.afterSave(serviceCodes.addEntry(entry)), model);
    }

    private static String page(AddEditServiceCodeViewModel addEditModel, Model model) {
        model.addAttribute("addEditModel", addEditModel);
        return "billing/CA/ON/addEditServiceCode";
    }
}
