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
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.stream.IntStream;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.ManageBillingFormBillTypeViewModelAssembler;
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

    private static final int DIAGNOSES = 45;
    private static final int NEW_PREMIUMS = 10;

    private final BillingFormConfigurationService forms;
    private final ManageBillingFormBillTypeViewModelAssembler billTypes;

    public ServiceCodeFormController(BillingFormConfigurationService forms,
                                     ManageBillingFormBillTypeViewModelAssembler billTypes) {
        this.forms = forms;
        this.billTypes = billTypes;
    }

    @GetMapping("/billing/CA/ON/ManageBillingformBilltype")
    public String showBillType(HttpServletRequest request, Model model) {
        model.addAttribute("billtypeModel", billTypes.assemble(request));
        return "billing/CA/ON/manageBillingform_billtype";
    }

    @PostMapping("/billing/CA/ON/DbManageBillingformBilltype")
    public String saveBillType(@RequestParam(name = "servicetype", required = false) String form,
                               @RequestParam(name = "billtype", defaultValue = "") String billType,
                               @RequestParam(name = "billtype_old", defaultValue = "") String oldBillType,
                               HttpServletResponse response) throws IOException {
        if (isMissing(form, "servicetype", response)) {
            return null;
        }
        if (!forms.updateBillingTypeAssociation(form, billType, oldBillType)) {
            response.sendError(HttpServletResponse.SC_NOT_FOUND,
                    "Billing type entry not found for the specified service type");
            return null;
        }
        return "billing/CA/ON/dbManageBillingform_billtype";
    }

    /** Replaces the diagnoses of a form with those in the fields {@code diagcode0} to {@code diagcode44}. */
    @PostMapping("/billing/CA/ON/DbManageBillingformDx")
    public String saveDiagnoses(@RequestParam(name = "typeid", required = false) String form,
                                HttpServletRequest request, HttpServletResponse response) throws IOException {
        if (isMissing(form, "typeid", response)) {
            return null;
        }
        List<CtlDiagCode> diagnoses = new ArrayList<>();
        for (String code : filledIn(request, "diagcode", 0, DIAGNOSES)) {
            CtlDiagCode diagnosis = new CtlDiagCode();
            diagnosis.setServiceType(form);
            diagnosis.setDiagnosticCode(code);
            diagnosis.setStatus("A");
            diagnoses.add(diagnosis);
        }
        forms.replaceDiagCodes(form, diagnoses);
        return "redirect:/billing/CA/ON/ManageBillingform";
    }

    /** Adds a premium for the service codes in the fields {@code service1} to {@code service10}. */
    @PostMapping("/billing/CA/ON/DbManageBillingformPremium")
    public String savePremium(HttpServletRequest request) {
        List<CtlBillingServicePremium> premiums = new ArrayList<>();
        for (String code : filledIn(request, "service", 1, NEW_PREMIUMS)) {
            CtlBillingServicePremium premium = new CtlBillingServicePremium();
            premium.setServiceTypeName("Office");
            premium.setServiceCode(code);
            premium.setStatus("A");
            premium.setUpdateDate(new Date());
            premiums.add(premium);
        }
        forms.addPremiumServiceCodes(premiums);
        return "redirect:/billing/CA/ON/ManageBillingform";
    }

    /** Each code has a check box of its own, with {@code service} in its name. */
    @PostMapping("/billing/CA/ON/DbManageBillingformPremiumDelete")
    public String deletePremium(HttpServletRequest request) {
        forms.removePremiumServiceCodes(Collections.list(request.getParameterNames()).stream()
                .filter(name -> name.contains("service")).map(request::getParameter).toList());
        return "redirect:/billing/CA/ON/ManageBillingform";
    }

    @PostMapping("/billing/CA/ON/DbManageBillingformDelete")
    public String delete(@RequestParam(name = "servicetype", required = false) String form, HttpServletResponse response)
            throws IOException {
        if (isMissing(form, "servicetype", response)) {
            return null;
        }
        forms.deleteServiceTypeAndCascade(form);
        return "billing/CA/ON/dbManageBillingform_delete";
    }

    private static boolean isMissing(String form, String parameter, HttpServletResponse response) throws IOException {
        if (StringUtils.isEmpty(form)) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Missing " + parameter + " parameter");
            return true;
        }
        return false;
    }

    /** @return the texts of the numbered fields that are not empty */
    private static List<String> filledIn(HttpServletRequest request, String name, int first, int count) {
        return IntStream.range(first, first + count).mapToObj(number -> request.getParameter(name + number))
                .filter(StringUtils::isNotEmpty).toList();
    }
}
