/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.SequencedMap;
import java.util.stream.Stream;

import org.apache.commons.lang3.StringUtils;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.billings.ca.bc.service.BcBillingCodeService;
import io.github.carlos_emr.carlos.commn.model.BillingService;
import io.github.carlos_emr.carlos.commn.model.Billingreferral;
import io.github.carlos_emr.carlos.commn.model.DiagnosticCode;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

/**
 * The lists of diagnoses, service codes and referral doctors that open beside a bill. A list writes the codes that the
 * user ticks into the bill, or the only one that it finds, and changes the description of a code.
 *
 * @since 2026-12-29
 */
@Controller
public class BillingCodeSearchController {

    private final BcBillingCodeService codes;

    public BillingCodeSearchController(BcBillingCodeService codes) {
        this.codes = codes;
    }

    /** The list of the correction page, which has a search of its own by description or range. */
    @GetMapping("/billing/CA/BC/ViewBillingDigSearch")
    @RequiresPrivilege(value = "_billing", level = SecurityInfoManager.WRITE)
    public String searchDiagnosisForCorrection(@RequestParam(defaultValue = "") String name,
                                               @RequestParam(defaultValue = "") String codedesc,
                                               @RequestParam(defaultValue = "") String coderange, Model model) {
        String wanted = Stream.of(codedesc, coderange, name).filter(text -> !text.isEmpty()).findFirst().orElse("");
        List<DiagnosticCode> found = codes.findDiagnoses(wanted);
        if (found.size() == 1) {
            DiagnosticCode diagnosis = found.getFirst();
            String text = diagnosis.getDiagnosticCode() + "|" + StringUtils.trimToEmpty(diagnosis.getDescription());
            return fillIn("serviceform", "xml_diagnostic_detail", fields("xml_diagnostic_detail", List.of(text)), model);
        }
        model.addAttribute("diagnoses", found);
        return "billing/CA/BC/billingDigSearch";
    }

    @GetMapping("/billing/CA/BC/ViewBillingDigNewSearch")
    @RequiresPrivilege(value = "_billing", level = SecurityInfoManager.WRITE)
    public String searchDiagnoses(@ModelAttribute BillingCodeSearchForm form, Model model) {
        List<DiagnosticCode> found = codes.findDiagnoses(form.name(), form.name1(), form.name2());
        if (found.size() == 1) {
            String code = found.getFirst().getDiagnosticCode();
            return fillIn(form.formName(), form.formElement(), fields("xml_diagnostic_detail", List.of(code)), model);
        }
        model.addAttribute("diagnoses", found);
        return "billing/CA/BC/billingDigNewSearch";
    }

    @GetMapping("/billing/CA/BC/ViewBillingCodeNewSearch")
    @RequiresPrivilege(value = "_billing", level = SecurityInfoManager.WRITE)
    public String searchServiceCodes(@ModelAttribute BillingCodeSearchForm form, Model model) {
        List<BillingService> found = codes.findServiceCodes(form.name(), form.name1(), form.name2());
        if (found.size() == 1) {
            String code = found.getFirst().getServiceCode();
            SequencedMap<String, String> fields = fields("xml_other", List.of(code));
            fields.putAll(fields("xml_diagnostic_detail", codes.diagnosesOf(code)));
            return fillIn(form.formName(), form.formElement(), fields, model);
        }
        model.addAttribute("serviceCodes", found);
        return "billing/CA/BC/billingCodeNewSearch";
    }

    @GetMapping("/billing/CA/BC/ViewBillingReferCodeSearch")
    @RequiresPrivilege(value = "_billing", level = SecurityInfoManager.WRITE)
    public String searchReferralDoctors(@ModelAttribute BillingCodeSearchForm form, Model model) {
        List<Billingreferral> found = codes.findReferralDoctors(form.name(), form.name1(), form.name2());
        if (found.size() == 1) {
            String number = found.getFirst().getReferralNo();
            return fillIn(form.formName(), form.formElement(), fields("xml_refer", List.of(number)), model);
        }
        model.addAttribute("doctors", found);
        return "billing/CA/BC/billingReferCodeSearch";
    }

    @PostMapping("/billing/CA/BC/BillingDigNewConfirm")
    @RequiresPrivilege(value = "_billing", level = SecurityInfoManager.WRITE)
    public String confirmDiagnoses(@ModelAttribute BillingCodeSelectionForm form, Model model) {
        return fillIn(form, fields("xml_diagnostic_detail", form.selected()), model);
    }

    /** Beside each service code goes the first of the diagnoses that the clinic has stored for it. */
    @PostMapping("/billing/CA/BC/BillingCodeNewConfirm")
    @RequiresPrivilege(value = "_billing", level = SecurityInfoManager.WRITE)
    public String confirmServiceCodes(@ModelAttribute BillingCodeSelectionForm form, Model model) {
        List<String> diagnoses = form.selected().stream()
                .map(codes::diagnosesOf).map(stored -> stored.isEmpty() ? "" : stored.getFirst()).toList();
        SequencedMap<String, String> fields = fields("xml_other", form.selected());
        fields.putAll(fields("xml_diagnostic_detail", diagnoses));
        return fillIn(form, fields, model);
    }

    @PostMapping("/billing/CA/BC/BillingReferCodeConfirm")
    @RequiresPrivilege(value = "_billing", level = SecurityInfoManager.WRITE)
    public String confirmReferralDoctors(@ModelAttribute BillingCodeSelectionForm form, Model model) {
        return fillIn(form, fields("xml_refer", form.selected()), model);
    }

    @PostMapping("/billing/CA/BC/ViewBillingDigUpdate")
    @RequiresPrivilege(value = {"_admin.billing", "_admin"}, level = SecurityInfoManager.WRITE)
    public String updateDiagnosisForCorrection(@RequestParam String code, @RequestParam String description) {
        return updated(codes.describeDiagnosis(code, description));
    }

    @PostMapping(value = "/billing/CA/BC/BillingDigNewUpdate", params = "!update")
    @RequiresPrivilege(value = "_billing", level = SecurityInfoManager.WRITE)
    public String updateDiagnosis(@RequestParam String code, @RequestParam String description) {
        return updated(codes.describeDiagnosis(code, description));
    }

    @PostMapping(value = "/billing/CA/BC/BillingCodeNewUpdate", params = "!update")
    @RequiresPrivilege(value = "_billing", level = SecurityInfoManager.WRITE)
    public String updateServiceCode(@RequestParam String code, @RequestParam String description) {
        return updated(codes.describeServiceCode(code, description));
    }

    /** A bill has three fields for the codes of one kind, for example {@code xml_other1} to {@code xml_other3}. */
    private static SequencedMap<String, String> fields(String kind, List<String> codes) {
        SequencedMap<String, String> fields = new LinkedHashMap<>();
        for (int i = 0; i < 3; i++) {
            fields.put(kind + (i + 1), i < codes.size() ? codes.get(i) : "");
        }
        return fields;
    }

    /** Without a ticked code the page says so and leads back to the list. */
    private static String fillIn(BillingCodeSelectionForm form, SequencedMap<String, String> fields, Model model) {
        return form.selected().isEmpty() ? "billing/CA/BC/billingCodesTaken" : fillIn(form.formName(), form.formElement(), fields, model);
    }

    /**
     * Writes codes into the page that opened the list, and closes the list.
     *
     * @param form   the form there, or nothing for that of a new bill
     * @param field  the only field to fill, with the first code, or nothing for all fields
     * @param fields the fields with their codes, in the order of the codes
     */
    private static String fillIn(String form, String field, SequencedMap<String, String> fields, Model model) {
        model.addAttribute("form", form.isEmpty() ? "BillingCreateBillingForm" : form);
        model.addAttribute("fields", field.isEmpty() ? fields : Map.of(field, fields.firstEntry().getValue()));
        return "billing/CA/BC/billingCodesTaken";
    }

    private static String updated(boolean known) {
        if (!known) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        return "billing/CA/BC/billingCodeUpdated";
    }
}
