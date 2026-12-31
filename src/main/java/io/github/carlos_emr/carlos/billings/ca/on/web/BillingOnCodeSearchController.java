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

import jakarta.servlet.http.HttpServletResponse;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.RequestParam;

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingCodeSearchAjaxViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingCodeSearchViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingDiagCodeViewModelAssembler;
import io.github.carlos_emr.carlos.utility.JsonResponseWriter;

/**
 * The windows that search a service code or a diagnosis, and the suggestions while one is typed.
 *
 * @since 2026-12-29
 */
@Controller
public class BillingOnCodeSearchController {

    private final BillingCodeSearchViewModelAssembler codes;
    private final BillingCodeSearchAjaxViewModelAssembler codeSuggestions;
    private final BillingDiagCodeViewModelAssembler diagnoses;

    public BillingOnCodeSearchController(BillingCodeSearchViewModelAssembler codes,
                                         BillingCodeSearchAjaxViewModelAssembler codeSuggestions,
                                         BillingDiagCodeViewModelAssembler diagnoses) {
        this.codes = codes;
        this.codeSuggestions = codeSuggestions;
        this.diagnoses = diagnoses;
    }

    @GetMapping("/billing/CA/ON/ViewBillingCodeSearch")
    @RequiresPrivilege("_billing")
    public String showServiceCodes(@ModelAttribute BillingOnCodeSearchForm form, Model model) {
        model.addAttribute("codeSearchModel",
                codes.assembleService(form.name(), form.name1(), form.name2(), form.nameF()));
        return "billing/CA/ON/billingCodeSearch";
    }

    @GetMapping("/billing/CA/ON/ViewBillingCodeSearchAjax")
    @RequiresPrivilege("_billing")
    public void searchServiceCodes(@RequestParam(required = false) String term, HttpServletResponse response)
            throws IOException {
        JsonResponseWriter.write(response, codeSuggestions.assemble(term).getSuggestions());
    }

    /**
     * A billing page opens this window with what stands in its box for the diagnosis, a code or a text, as
     * {@code name}. The form of the window itself posts {@code coderange} and {@code codedesc}.
     */
    @GetOrPostMapping("/billing/CA/ON/ViewBillingDigSearch")
    @RequiresPrivilege("_billing")
    public String showDiagnoses(@ModelAttribute BillingOnDiagnosisSearchForm form, Model model) {
        boolean opened = form.coderange() == null && form.codedesc() == null;
        model.addAttribute("digSearchModel", diagnoses.assembleSearch(form.coderange(),
                opened ? form.name() : form.codedesc(), form.name2()));
        return "billing/CA/ON/billingDigSearch";
    }

    @GetMapping("/billing/CA/ON/ViewBillingDigSearchAjax")
    @RequiresPrivilege("_billing")
    public void searchDiagnoses(@RequestParam(required = false) String term, HttpServletResponse response)
            throws IOException {
        JsonResponseWriter.write(response, diagnoses.assembleAjax(term).getSuggestions());
    }

    /** The short description that the billing form shows beside a diagnosis. */
    @GetMapping("/billing/CA/ON/ViewBillingONDxDesc")
    @RequiresPrivilege("_billing")
    public String describeDiagnosis(@RequestParam(name = "diagnostic_code", required = false) String code, Model model) {
        model.addAttribute("dxDescModel", diagnoses.assembleDescription(code));
        return "billing/CA/ON/billingON_dx_desc";
    }

    /** The codes of the ICHPPC, the classification of health problems in primary care. */
    @GetMapping("/billing/CA/ON/ViewBillingResearchCodeSearch")
    @RequiresPrivilege("_billing")
    public String showResearchCodes(@RequestParam(required = false) String name,
                                    @RequestParam(required = false) String name1,
                                    @RequestParam(required = false) String name2, Model model) {
        model.addAttribute("codeSearchModel", codes.assembleResearch(name, name1, name2));
        return "billing/CA/ON/billingResearchCodeSearch";
    }
}
