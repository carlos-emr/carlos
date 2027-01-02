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

import java.io.IOException;

import jakarta.persistence.LockTimeoutException;
import jakarta.persistence.OptimisticLockException;
import jakarta.persistence.PessimisticLockException;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingOnEditPrivateCodeViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.service.ServiceCodePersister;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.BillingOnEditPrivateCodeViewModel;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

import org.springframework.dao.ConcurrencyFailureException;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * The administration page of the private service codes, which the clinic defines for services that OHIP does not pay. The
 * user searches a code first and then adds it, changes it or deletes it.
 *
 * @since 2026-04-13
 */
@Controller
@RequiresPrivilege(value = "_admin.billing", level = SecurityInfoManager.WRITE)
public class PrivateServiceCodeController {

    private final BillingOnEditPrivateCodeViewModelAssembler editor;
    private final ServiceCodePersister serviceCodes;

    public PrivateServiceCodeController(BillingOnEditPrivateCodeViewModelAssembler editor,
                                        ServiceCodePersister serviceCodes) {
        this.editor = editor;
        this.serviceCodes = serviceCodes;
    }

    @GetMapping(value = "/billing/CA/ON/ViewBillingONEditPrivateCode", params = {"!submit", "!action"})
    public String openEditor(Model model) {
        return page(editor.beforeSearch(), model);
    }

    @PostMapping("/billing/CA/ON/BillingONPrivateCodeSearch")
    public String searchCode(@RequestParam("service_code") String code, Model model) {
        return page(editor.search(code), model);
    }

    @PostMapping("/billing/CA/ON/BillingONPrivateCodeSave")
    public String saveCode(@ModelAttribute PrivateServiceCodeForm code, Model model) {
        return page(editor.afterChange(serviceCodes.savePrivateCode(code)), model);
    }

    @PostMapping("/billing/CA/ON/BillingONPrivateCodeAdd")
    public String addCode(@ModelAttribute PrivateServiceCodeForm code, Model model) {
        return page(editor.afterChange(serviceCodes.addPrivateCode(code)), model);
    }

    @PostMapping("/billing/CA/ON/BillingONPrivateCodeDelete")
    public String deleteCode(@RequestParam("service_code") String code, Model model) {
        return page(editor.afterChange(serviceCodes.deletePrivateCode(code)), model);
    }

    /** Another user has changed the codes at the same moment. Nothing is saved, and a search shows the code as it is. */
    @ExceptionHandler({ConcurrencyFailureException.class, OptimisticLockException.class, PessimisticLockException.class,
            LockTimeoutException.class})
    public void refuseConcurrentChange(HttpServletResponse response) throws IOException {
        response.sendError(HttpServletResponse.SC_CONFLICT, "Please search the service code first.");
    }

    private static String page(BillingOnEditPrivateCodeViewModel privateCodeModel, Model model) {
        model.addAttribute("privateCodeModel", privateCodeModel);
        return "billing/CA/ON/billingONEditPrivateCode";
    }
}
