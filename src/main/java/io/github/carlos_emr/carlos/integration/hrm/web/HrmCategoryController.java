/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.integration.hrm.web;

import io.github.carlos_emr.carlos.app.mvc.access.OnlyInProvince;
import io.github.carlos_emr.carlos.app.mvc.access.OnlyInProvince.Province;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HrmFacilitySubClassRule;
import io.github.carlos_emr.carlos.integration.hrm.service.HrmCategoryService;
import io.github.carlos_emr.carlos.integration.hrm.web.HrmAdminCategoriesViewModel.Outcome;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * The categories of hospital reports, and the mappings that say which reports of a hospital belong to them.
 *
 * @since 2026-12-29
 */
@Controller
@OnlyInProvince(Province.ONTARIO)
public class HrmCategoryController {

    /** What the columns of the two tables hold. */
    private static final int LONGEST_TEXT = 255;
    private static final int LONGEST_FACILITY_ID = 50;

    private final HrmCategoryService categories;
    private final HrmAdminCategoriesViewModelAssembler viewModels;

    public HrmCategoryController(HrmCategoryService categories, HrmAdminCategoriesViewModelAssembler viewModels) {
        this.categories = categories;
        this.viewModels = viewModels;
    }

    /** @param outcome what the user has just done, if the page is the answer to that */
    @GetMapping("/admin/ViewHrmCategories")
    @RequiresPrivilege({"_hrm.administrator", "_admin.hrm"})
    public String show(@RequestParam(required = false) Outcome outcome, LoggedInInfo user, Model model) {
        return page(outcome, List.of(), user, model);
    }

    @PostMapping("/admin/SaveHrmCategory")
    @RequiresPrivilege(value = {"_hrm.administrator", "_admin.hrm"}, level = SecurityInfoManager.WRITE)
    public String saveCategory(@ModelAttribute HrmCategoryForm form, LoggedInInfo user, Model model) {
        List<String> errors = new ArrayList<>();
        String name = required("Category name", form.categoryName(), LONGEST_TEXT, errors);
        String mnemonic = optional("Subclass mnemonic", form.subClassNameMnemonic(), LONGEST_TEXT, errors);
        String facilityId = optional("Sending facility ID", form.sendingFacilityId(), LONGEST_FACILITY_ID, errors);
        if (errors.isEmpty() && !categories.saveCategory(user, form.categoryId(), name, mnemonic, facilityId)) {
            errors.add("Selected HRM category was not found");
        }
        return errors.isEmpty()
                ? "redirect:/admin/ViewHrmCategories?outcome=CATEGORY_SAVED" : page(null, errors, user, model);
    }

    @PostMapping("/admin/SaveHrmSubClassMapping")
    @RequiresPrivilege(value = {"_hrm.administrator", "_admin.hrm"}, level = SecurityInfoManager.WRITE)
    public String saveMapping(@ModelAttribute HrmSubClassMappingForm form, LoggedInInfo user, Model model) {
        List<String> errors = new ArrayList<>();
        HrmFacilitySubClassRule mapping = new HrmFacilitySubClassRule();
        mapping.setClassName(required("Report class", form.className(), LONGEST_TEXT, errors));
        mapping.setSubClassName(required("Subclass name", form.subClassName(), LONGEST_TEXT, errors));
        mapping.setSubClassMnemonic(optional("Subclass mnemonic", form.subClassMnemonic(), LONGEST_TEXT, errors));
        mapping.setSubClassDescription(
                optional("Subclass description", form.subClassDescription(), LONGEST_TEXT, errors));
        mapping.setSendingFacilityId(Objects.requireNonNullElse(
                optional("Sending facility ID", form.sendingFacilityId(), LONGEST_FACILITY_ID, errors), "*"));
        if (form.hrmCategoryId() == null) {
            errors.add("Target HRM category is required");
        }
        if (errors.isEmpty() && !categories.saveMapping(user, mapping, form.hrmCategoryId())) {
            errors.add("Selected HRM category was not found");
        }
        return errors.isEmpty()
                ? "redirect:/admin/ViewHrmCategories?outcome=MAPPING_SAVED" : page(null, errors, user, model);
    }

    @PostMapping("/admin/DeleteHrmSubClassMapping")
    @RequiresPrivilege(value = {"_hrm.administrator", "_admin.hrm"}, level = SecurityInfoManager.WRITE)
    public String deleteMapping(@RequestParam Integer mappingId, LoggedInInfo user) {
        return categories.deleteMapping(user, mappingId)
                ? "redirect:/admin/ViewHrmCategories?outcome=MAPPING_DELETED"
                : "redirect:/admin/ViewHrmCategories?outcome=MAPPING_NOT_FOUND";
    }

    private String page(Outcome outcome, List<String> errors, LoggedInInfo user, Model model) {
        model.addAttribute("hrmAdminCategories", viewModels.assemble(user, outcome, errors));
        return "hospitalReportManager/adminHrmCategories";
    }

    /** The text without the blanks around it. Adds an error if there is none, or if it is too long. */
    private static String required(String label, String entered, int longest, List<String> errors) {
        String text = optional(label, entered, longest, errors);
        if (text == null) {
            errors.add(label + " is required");
        }
        return text;
    }

    /** The text without the blanks around it, {@code null} if there is none. Adds an error if it is too long. */
    private static String optional(String label, String entered, int longest, List<String> errors) {
        String text = StringUtils.trimToNull(entered);
        if (text != null && text.length() > longest) {
            errors.add(label + " exceeds maximum length of " + longest + " characters");
        }
        return text;
    }
}
