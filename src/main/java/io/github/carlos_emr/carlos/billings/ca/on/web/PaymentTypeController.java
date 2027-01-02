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

import java.io.IOException;
import java.util.function.Supplier;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import com.fasterxml.jackson.annotation.JsonInclude;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.math.NumberUtils;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.EditBillingPaymentTypeViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.service.PaymentTypeService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.JsonResponseWriter;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;

/**
 * The ways in which a private bill can be paid: cash, cheque and what else a clinic takes.
 *
 * @since 2024-12-06
 */
@Controller
public class PaymentTypeController {

    /** What the script of the page says before it sends an empty name. */
    private static final String NAME_MISSING = "Payment type can not be empty!";

    private final PaymentTypeService paymentTypes;
    private final EditBillingPaymentTypeViewModelAssembler editForm;

    public PaymentTypeController(PaymentTypeService paymentTypes, EditBillingPaymentTypeViewModelAssembler editForm) {
        this.paymentTypes = paymentTypes;
        this.editForm = editForm;
    }

    @GetMapping("/billing/CA/ON/managePaymentType")
    @RequiresPrivilege(value = "_billing", level = SecurityInfoManager.WRITE)
    public String show(Model model) {
        model.addAttribute("paymentTypeList", paymentTypes.all());
        return "billing/CA/ON/manageBillingPaymentType";
    }

    /** The form for a new type as well as for another name of an old one. */
    @GetMapping("/billing/CA/ON/EditBillingPaymentType")
    @RequiresPrivilege(value = "_admin.billing", level = SecurityInfoManager.WRITE)
    public String showEditForm(HttpServletRequest request, LoggedInInfo user, Model model) {
        model.addAttribute("paymentTypeModel", editForm.assemble(request, user));
        return "billing/CA/ON/editBillingPaymentType";
    }

    @PostMapping("/billing/CA/ON/createPaymentType")
    @RequiresPrivilege(value = "_billing", level = SecurityInfoManager.WRITE)
    public void create(@RequestParam(name = "paymentType", required = false) String name, HttpServletResponse response)
            throws IOException {
        answer(response, StringUtils.isEmpty(name) ? NAME_MISSING
                : refusalOf("create", () -> paymentTypes.create(name)));
    }

    @PostMapping("/billing/CA/ON/updatePaymentType")
    @RequiresPrivilege(value = "_billing", level = SecurityInfoManager.WRITE)
    public void update(@RequestParam(name = "oldPaymentType", required = false) String oldName,
                       @RequestParam(name = "paymentType", required = false) String name, HttpServletResponse response)
            throws IOException {
        answer(response, StringUtils.isAnyEmpty(oldName, name) ? NAME_MISSING
                : refusalOf("update", () -> paymentTypes.rename(oldName, name)));
    }

    /** The form can only show what stands in this answer, so that a failure is told the same way as a refusal. */
    private static String refusalOf(String what, Supplier<String> change) {
        try {
            return change.get();
        } catch (RuntimeException e) {
            MiscUtils.getLogger().error("Failed to {} a payment type: {}", what, LogSafe.exceptionTrace(e));
            return "Failed to " + what + " payment type; see server logs.";
        }
    }

    private static void answer(HttpServletResponse response, String refusal) throws IOException {
        JsonResponseWriter.write(response, new Answer(refusal == null ? "0" : "1", refusal));
    }

    @PostMapping("/billing/CA/ON/removePaymentType")
    @RequiresPrivilege(value = "_billing", level = SecurityInfoManager.WRITE)
    public void remove(@RequestParam(name = "paymentTypeId", required = false) String number,
                       HttpServletResponse response) throws IOException {
        int id = NumberUtils.toInt(number);
        String refusal = id == 0 ? "Invalid paymentTypeId" : paymentTypes.remove(id);
        JsonResponseWriter.write(response, new Answer(refusal == null ? 0 : 1, refusal));
    }

    /**
     * What the scripts of the page read.
     *
     * @param ret    0 if it is done, otherwise 1; the script for a removal expects a number, the others a text
     * @param reason why it is not done
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private record Answer(Object ret, String reason) {
    }
}
