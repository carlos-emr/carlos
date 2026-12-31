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
import java.util.List;

import jakarta.servlet.http.HttpServletResponse;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingCodeSearchAjaxViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingCodeSearchViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingDiagCodeViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.service.DiagCodeDescriptionPersister;
import io.github.carlos_emr.carlos.billings.ca.on.service.ServiceCodePersister;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.JsonResponseWriter;

/**
 * The windows that search a service code or a diagnosis, and the suggestions while one is typed. A window gives the codes
 * that were ticked to the page that opened it, and can change the description of a code.
 *
 * @since 2026-12-29
 */
@Controller
public class BillingOnCodeSearchController {

    private final BillingCodeSearchViewModelAssembler codes;
    private final BillingCodeSearchAjaxViewModelAssembler codeSuggestions;
    private final BillingDiagCodeViewModelAssembler diagnoses;
    private final ServiceCodePersister codeDescriptions;
    private final DiagCodeDescriptionPersister diagnosisDescriptions;

    public BillingOnCodeSearchController(BillingCodeSearchViewModelAssembler codes,
                                         BillingCodeSearchAjaxViewModelAssembler codeSuggestions,
                                         BillingDiagCodeViewModelAssembler diagnoses,
                                         ServiceCodePersister codeDescriptions,
                                         DiagCodeDescriptionPersister diagnosisDescriptions) {
        this.codes = codes;
        this.codeSuggestions = codeSuggestions;
        this.diagnoses = diagnoses;
        this.codeDescriptions = codeDescriptions;
        this.diagnosisDescriptions = diagnosisDescriptions;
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
    /**
     * Gives the ticked service codes to the page that opened the window.
     *
     * @param nameF the field there that gets the first code; without one the three fields of a new bill are filled
     */
    @PostMapping("/billing/CA/ON/BillingCodeConfirm")
    @RequiresPrivilege(value = "_billing", level = SecurityInfoManager.WRITE)
    public String confirmServiceCodes(@RequestParam(required = false) List<String> selected,
            @RequestParam(required = false) String nameF, Model model) {
        model.addAttribute("codeSelection", codes.assembleSelection(selected, nameF));
        return "billing/CA/ON/billingCodeConfirm";
    }

    /** Gives the ticked ICHPPC codes to the page that opened the window. */
    @PostMapping("/billing/CA/ON/BillingResearchCodeUpdate")
    @RequiresPrivilege(value = "_billing", level = SecurityInfoManager.WRITE)
    public String confirmResearchCodes(@RequestParam(required = false) List<String> selected, Model model) {
        model.addAttribute("codeSelection", codes.assembleSelection(selected, null));
        return "billing/CA/ON/billingResearchCodeUpdate";
    }

    @PostMapping(value = "/billing/CA/ON/BillingCodeUpdate", params = "!update")
    @RequiresPrivilege(value = "_billing", level = SecurityInfoManager.WRITE)
    public String updateServiceCode(@RequestParam String code, @RequestParam String description) {
        return updated(codeDescriptions.updateDescriptionByServiceCode(code, description), "billing/CA/ON/billingCodeUpdate");
    }

    @PostMapping("/billing/CA/ON/BillingDigUpdate")
    @RequiresPrivilege(value = "_billing", level = SecurityInfoManager.WRITE)
    public String updateDiagnosis(@RequestParam String code, @RequestParam String description) {
        return updated(diagnosisDescriptions.updateDescription(code, description), "billing/CA/ON/billingDigUpdate");
    }

    private static String updated(int rows, String page) {
        if (rows == 0) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        return page;
    }
}
