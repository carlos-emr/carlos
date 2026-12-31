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
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;

import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.ManageBillingFormBillTypeViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.ManageBillingFormViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingFormConfigurationService;
import io.github.carlos_emr.carlos.commn.model.CtlBillingServicePremium;
import io.github.carlos_emr.carlos.commn.model.CtlDiagCode;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

/**
 * The forms on which the billing page offers its service codes, each with its diagnoses, its type of bill and the
 * codes that get a premium.
 *
 * @since 2026-04-05
 */
@Controller
@RequiresPrivilege(value = "_admin.billing", level = SecurityInfoManager.WRITE)
public class ServiceCodeFormController {

    private static final String FORMS = "/billing/CA/ON/ManageBillingform";
    private static final String TO_FORMS = "redirect:" + FORMS;
    private static final String PAGE = "billing/CA/ON/manageBillingform";
    /** What the list of the page sends for "Add/Delete Form". */
    private static final String NEW_FORM = "000";

    private final BillingFormConfigurationService configuration;
    private final ManageBillingFormViewModelAssembler pages;
    private final ManageBillingFormBillTypeViewModelAssembler billTypes;

    public ServiceCodeFormController(BillingFormConfigurationService configuration, ManageBillingFormViewModelAssembler pages,
                                     ManageBillingFormBillTypeViewModelAssembler billTypes) {
        this.configuration = configuration;
        this.pages = pages;
        this.billTypes = billTypes;
    }

    /** The button Manage of the page sends its choice with POST. */
    @GetOrPostMapping(FORMS)
    public String show(@RequestParam(required = false) String billingform,
                       @RequestParam(required = false) String reportAction, Model model) {
        model.addAttribute("manageBillingformModel", pages.assemble(billingform, reportAction));
        return PAGE;
    }

    /** Shows the page again with what was typed if the form is refused. */
    @PostMapping("/billing/CA/ON/DbManageBillingformAdd")
    public String add(@Valid @ModelAttribute NewServiceCodeForm form, BindingResult problems, PageMessages messages,
                      Model model) {
        if (problems.hasErrors()) {
            messages.addErrors(problems);
        } else if (configuration.add(form.typeid(), form.type(), form.groups(), form.billtype())) {
            return TO_FORMS;
        } else {
            messages.addError("billing.manageBillingform_add.msgIdExists", form.typeid());
        }
        model.addAttribute("newForm", form);
        model.addAttribute("manageBillingformModel", pages.assemble(NEW_FORM, null));
        return PAGE;
    }

    /** Replaces the service codes of a form with those that are filled in. */
    @PostMapping("/billing/CA/ON/DbManageBillingformService")
    public String saveServices(@Valid @ModelAttribute BillingFormServicesForm form, HttpServletRequest request) {
        configuration.replaceServiceCodes(form.typeid(), form.rows(request));
        return TO_FORMS;
    }

    @GetMapping("/billing/CA/ON/ManageBillingformBilltype")
    public String showBillType(HttpServletRequest request, Model model) {
        model.addAttribute("billtypeModel", billTypes.assemble(request));
        return "billing/CA/ON/manageBillingform_billtype";
    }

    @PostMapping("/billing/CA/ON/DbManageBillingformBilltype")
    public String saveBillType(@Valid @ModelAttribute DefaultBillTypeForm form, HttpServletResponse response)
            throws IOException {
        if (!configuration.updateBillingTypeAssociation(form.servicetype(), form.billtype(), form.billtype_old())) {
            response.sendError(HttpServletResponse.SC_NOT_FOUND,
                    "Billing type entry not found for the specified service type");
            return null;
        }
        return "billing/CA/ON/dbManageBillingform_billtype";
    }

    /** Replaces the diagnoses of a form with those that are filled in. */
    @PostMapping("/billing/CA/ON/DbManageBillingformDx")
    public String saveDiagnoses(@Valid @ModelAttribute BillingFormDiagnosesForm form) {
        List<CtlDiagCode> diagnoses = new ArrayList<>();
        for (String code : filledIn(form.diagcode())) {
            CtlDiagCode diagnosis = new CtlDiagCode();
            diagnosis.setServiceType(form.typeid());
            diagnosis.setDiagnosticCode(code);
            diagnosis.setStatus("A");
            diagnoses.add(diagnosis);
        }
        configuration.replaceDiagCodes(form.typeid(), diagnoses);
        return TO_FORMS;
    }

    /** Adds a premium for each service code that is filled in. */
    @PostMapping("/billing/CA/ON/DbManageBillingformPremium")
    public String savePremium(@RequestParam List<String> service) {
        List<CtlBillingServicePremium> premiums = new ArrayList<>();
        for (String code : filledIn(service)) {
            CtlBillingServicePremium premium = new CtlBillingServicePremium();
            premium.setServiceTypeName("Office");
            premium.setServiceCode(code);
            premium.setStatus("A");
            premium.setUpdateDate(new Date());
            premiums.add(premium);
        }
        configuration.addPremiumServiceCodes(premiums);
        return TO_FORMS;
    }

    /** @param service the codes with a tick; {@code null} if there is none */
    @PostMapping("/billing/CA/ON/DbManageBillingformPremiumDelete")
    public String deletePremium(@RequestParam(required = false) List<String> service) {
        if (service != null) {
            configuration.removePremiumServiceCodes(service);
        }
        return TO_FORMS;
    }

    @PostMapping("/billing/CA/ON/DbManageBillingformDelete")
    public String delete(@Valid @ModelAttribute BillingFormDeletionForm form) {
        configuration.deleteServiceTypeAndCascade(form.servicetype());
        return "billing/CA/ON/dbManageBillingform_delete";
    }

    private static List<String> filledIn(List<String> codes) {
        return codes.stream().filter(StringUtils::isNotEmpty).toList();
    }
}
