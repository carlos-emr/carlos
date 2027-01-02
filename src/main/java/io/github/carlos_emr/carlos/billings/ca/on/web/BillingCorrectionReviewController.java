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

import java.util.ArrayList;
import java.util.Enumeration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingCorrectionReviewViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.command.BillingCorrectionLineCommand;
import io.github.carlos_emr.carlos.billings.ca.on.command.BillingCorrectionSubmitCommand;
import io.github.carlos_emr.carlos.billings.ca.on.command.BillingCorrectionSubmitItemCommand;
import io.github.carlos_emr.carlos.billings.ca.on.command.BillingCorrectionValidationCommand;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingCorrectionReviewPreparationService;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingCorrectionSubmissionService;
import io.github.carlos_emr.carlos.billings.ca.on.validator.BillingValidationException;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.BillingCorrectionReviewDraft;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.BillingCorrectionReviewViewModel;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;

/**
 * The older correction, of the bills in the table {@code billing}: a review of the posted bill, and its save. No page of
 * CARLOS leads here any more (#7034).
 */
@Controller
public class BillingCorrectionReviewController {

    private static final String SERVICE_CODE_PARAMETER = "servicecode";
    private static final String REVIEW = "billing/CA/ON/billingCorrectionReview";
    private static final String RESULT = "billing/CA/ON/billingCorrectionSubmit";

    private final BillingCorrectionReviewPreparationService preparation;
    private final BillingCorrectionReviewViewModelAssembler reviews;
    private final BillingCorrectionSubmissionService bills;

    public BillingCorrectionReviewController(BillingCorrectionReviewPreparationService preparation,
                                             BillingCorrectionReviewViewModelAssembler reviews,
                                             BillingCorrectionSubmissionService bills) {
        this.preparation = preparation;
        this.reviews = reviews;
        this.bills = bills;
    }

    /** The review page without a bill. */
    @PostMapping("/billing/CA/ON/BillingCorrectionReview")
    @RequiresPrivilege(value = "_billing", level = SecurityInfoManager.WRITE)
    public String show(Model model) {
        model.addAttribute("reviewModel", BillingCorrectionReviewViewModel.builder().build());
        return REVIEW;
    }

    @PostMapping("/billing/CA/ON/BillingCorrectionValid")
    @RequiresPrivilege(value = "_billing", level = SecurityInfoManager.WRITE)
    public String review(HttpServletRequest request, Model model) {
        try {
            BillingCorrectionReviewDraft draft = preparation.prepareReviewDraft(validationCommand(request));
            BillingCorrectionReviewViewModel reviewed = reviews.assemble(draft);
            // The flow starts at the review. A bill that is reviewed again keeps the version that it came with.
            String version = request.getParameter("correctionVersion");
            model.addAttribute("correctionVersion", version == null ? bills.versionForReview(draft.billingNo()) : version);
            model.addAttribute("reviewModel", reviewed);
            return REVIEW;
        } catch (BillingValidationException refused) {
            return refuse(refused, model);
        }
    }

    @PostMapping("/billing/CA/ON/BillingCorrectionSubmit")
    @RequiresPrivilege(value = "_billing", level = SecurityInfoManager.WRITE)
    public String save(@RequestParam(name = "correctionVersion", required = false) String version,
                       HttpServletRequest request, LoggedInInfo user, Model model) {
        try {
            bills.submit(user, submitCommand(request), version);
            return RESULT;
        } catch (BillingValidationException refused) {
            return refuse(refused, model);
        }
    }

    /** The page shows the reason. The log does not: a malformed field can hold data of the patient. */
    private static String refuse(BillingValidationException refused, Model model) {
        MiscUtils.getLogger().warn("Billing correction rejected by validation: {}", refused.getClass().getSimpleName());
        model.addAttribute("correctionError", true);
        model.addAttribute("correctionErrorMessage", refused.getMessage());
        return RESULT;
    }

    private static BillingCorrectionValidationCommand validationCommand(HttpServletRequest request) {
        return new BillingCorrectionValidationCommand(
                request.getParameter("xml_diagnostic_detail"),
                request.getParameter("rd"),
                nullToEmpty(request.getParameter("roster")),
                request.getParameter("m_review") != null,
                request.getParameter("rdohip"),
                request.getParameter("referral") != null,
                request.getParameter("hc_type"),
                request.getParameter("hc_sex"),
                request.getParameter("specialty"),
                xmlParameters(request),
                serviceLines(request),
                request.getParameter("xml_billing_no"),
                request.getParameter("hin"),
                firstNonBlank(request.getParameter("xml_dob"), request.getParameter("dob")),
                request.getParameter("visittype"),
                request.getParameter("xml_vdate"),
                request.getParameter("status"),
                request.getParameter("clinic_ref_code"),
                request.getParameter("provider_no"),
                request.getParameter("xml_appointment_date"),
                request.getParameter("update_date"),
                request.getParameter("demo_name"),
                request.getParameter("demo_address"),
                request.getParameter("demo_province"),
                request.getParameter("demo_city"),
                request.getParameter("demo_postal"),
                request.getParameter("demo_sex"));
    }

    private static Map<String, String> xmlParameters(HttpServletRequest request) {
        Map<String, String> values = new LinkedHashMap<>();
        Enumeration<String> names = request.getParameterNames();
        while (names.hasMoreElements()) {
            String name = names.nextElement();
            if (name.startsWith("xml_")) {
                values.put(name, request.getParameter(name));
            }
        }
        return values;
    }

    private static List<BillingCorrectionLineCommand> serviceLines(HttpServletRequest request) {
        Map<Integer, String> serviceCodeParams = new TreeMap<>();
        Enumeration<String> names = request.getParameterNames();
        while (names.hasMoreElements()) {
            String name = names.nextElement();
            if (!name.startsWith(SERVICE_CODE_PARAMETER)) {
                continue;
            }
            String suffix = name.substring(SERVICE_CODE_PARAMETER.length());
            try {
                serviceCodeParams.put(Integer.parseInt(suffix), suffix);
            } catch (NumberFormatException _) {
                // Ignore non-indexed helper params; the JSP emits numeric suffixes.
            }
        }
        List<BillingCorrectionLineCommand> lines = new ArrayList<>();
        for (String suffix : serviceCodeParams.values()) {
            String serviceCode = request.getParameter(SERVICE_CODE_PARAMETER + suffix);
            String billingUnit = request.getParameter("billingunit" + suffix);
            String billingAmount = request.getParameter("billingamount" + suffix);
            if (isBlank(serviceCode) && isBlank(billingUnit) && isBlank(billingAmount)) {
                continue;
            }
            lines.add(new BillingCorrectionLineCommand(serviceCode, billingUnit, billingAmount));
        }
        return lines;
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }

    private static String firstNonBlank(String primary, String fallback) {
        return isBlank(primary) ? fallback : primary;
    }

    private static boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }

    private static BillingCorrectionSubmitCommand submitCommand(HttpServletRequest request) {
        return new BillingCorrectionSubmitCommand(
                request.getParameter("billingNo"),
                request.getParameter("content"),
                request.getParameter("total"),
                request.getParameter("hin"),
                request.getParameter("dob"),
                request.getParameter("visitType"),
                request.getParameter("visitDate"),
                request.getParameter("status"),
                request.getParameter("clinicRefCode"),
                request.getParameter("providerNo"),
                request.getParameter("billingDate"),
                itemCommands(request));
    }

    private static List<BillingCorrectionSubmitItemCommand> itemCommands(HttpServletRequest request) {
        int count = parseItemCount(request.getParameter("itemCount"));
        List<BillingCorrectionSubmitItemCommand> items = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            items.add(new BillingCorrectionSubmitItemCommand(
                    request.getParameter("serviceCode_" + i),
                    request.getParameter("description_" + i),
                    request.getParameter("serviceValue_" + i),
                    request.getParameter("diagCode_" + i),
                    request.getParameter("quantity_" + i)));
        }
        return items;
    }

    private static int parseItemCount(String raw) {
        if (raw == null || raw.isEmpty()) {
            return 0;
        }
        try {
            return Integer.parseInt(raw);
        } catch (NumberFormatException e) {
            throw new BillingValidationException("Billing correction rejected: invalid item count ["
                    + LogSafe.sanitizeForDisplay(raw) + "]", e);
        }
    }
}
