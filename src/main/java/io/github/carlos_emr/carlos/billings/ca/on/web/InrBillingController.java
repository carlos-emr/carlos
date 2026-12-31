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
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.SortedSet;
import java.util.TreeSet;
import java.util.function.IntFunction;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingInrReportViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.InrBillingUpdateViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingInrCreationService;
import io.github.carlos_emr.carlos.billings.ca.on.service.InrBatchBillingService.BillWriter;
import io.github.carlos_emr.carlos.billings.ca.on.service.InrBatchBillingService;
import io.github.carlos_emr.carlos.billings.ca.on.service.InrBillPersister;
import io.github.carlos_emr.carlos.billings.ca.on.service.InrBillingRecordService;
import io.github.carlos_emr.carlos.billings.ca.on.service.InrClaimPersister;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard.Verdict;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;

/**
 * The monthly bills for INR management.
 *
 * @since 2026-04-05
 */
@Controller
public class InrBillingController {

    private static final Logger logger = MiscUtils.getLogger();

    private static final Pattern CHOSEN_ROW = Pattern.compile("inrbilling(\\d+)");

    private final BillingInrReportViewModelAssembler report;
    private final InrBillingUpdateViewModelAssembler editForm;
    private final BillingInrCreationService creation;
    private final InrBatchBillingService batches;
    private final InrBillPersister bills;
    private final InrClaimPersister claims;
    private final InrBillingRecordService records;

    public InrBillingController(BillingInrReportViewModelAssembler report, InrBillingUpdateViewModelAssembler editForm,
                                BillingInrCreationService creation, InrBatchBillingService batches,
                                InrBillPersister bills, InrClaimPersister claims, InrBillingRecordService records) {
        this.report = report;
        this.editForm = editForm;
        this.creation = creation;
        this.batches = batches;
        this.bills = bills;
        this.claims = claims;
        this.records = records;
    }

    @GetMapping("/billing/CA/ON/ViewInrReportINR")
    @RequiresPrivilege("_billing")
    public String showReport(HttpServletRequest request, LoggedInInfo user, Model model) {
        model.addAttribute("reportInrModel", report.assemble(request, user));
        return "billing/CA/ON/inr/reportINR";
    }

    /** The page says that nothing was added if it finds no {@code billSaved}. */
    @PostMapping("/billing/CA/ON/inr/DbINRbilling")
    @RequiresPrivilege(value = "_admin.billing", level = SecurityInfoManager.WRITE)
    public String create(@ModelAttribute InrBillForm form, LoggedInInfo user, Model model) {
        Integer patientNo = number(form.demoid());
        if (patientNo != null) {
            creation.create(new BillingInrCreationService.Command(patientNo, form.demo_name(), form.demo_hin(),
                    form.demo_dob(), form.provider_no(), form.provider_ohip_no(), form.provider_rma_no(),
                    user.getLoggedInProviderNo(), form.diag_code(), form.service_code(), form.service_desc(),
                    form.service_amount(), form.service_unit()));
            model.addAttribute("billSaved", true);
        }
        return "billing/CA/ON/inr/dbINRbilling";
    }

    @GetMapping("/billing/CA/ON/InrUpdateINRbilling")
    @RequiresPrivilege(value = "_billing", level = SecurityInfoManager.WRITE)
    public String showEditForm(HttpServletRequest request, Model model) {
        model.addAttribute("inrUpdateModel", editForm.assemble(request));
        return "billing/CA/ON/inr/updateINRbilling";
    }

    @PostMapping(value = "/billing/CA/ON/inr/DbUpdateINRbilling", params = "!inraction")
    @RequiresPrivilege(value = "_admin.billing", level = SecurityInfoManager.WRITE)
    public String update(@ModelAttribute InrRowForm form, Model model) {
        return change("update", form.billinginr_no(), rowNo -> records.update(rowNo, new InrBillingRecordService.Change(
                form.demo_hin(), form.demo_dob(), form.service_code(), form.diag_code())), model);
    }

    @PostMapping("/billing/CA/ON/inr/DbDeleteINRbilling")
    @RequiresPrivilege(value = "_admin.billing", level = SecurityInfoManager.WRITE)
    public String delete(@RequestParam(name = "billinginr_no", defaultValue = "") String rowNo, Model model) {
        return change("delete", rowNo, records::delete, model);
    }

    /** The page closes the window if there is no {@code errorCode}. */
    private static String change(String operation, String typedRowNo, IntFunction<List<String>> change, Model model) {
        Integer rowNo = number(typedRowNo);
        if (rowNo == null) {
            model.addAttribute("errorCode", StringUtils.isBlank(typedRowNo) ? "Missing billing INR number."
                    : "Invalid billing INR number.");
        } else {
            model.addAttribute("errorCode", String.join("\n", change.apply(rowNo)));
            model.addAttribute("inraction", operation);
            model.addAttribute("billinginr_no", typedRowNo.trim());
        }
        return "billing/CA/ON/inr/dbUpdateINRbilling";
    }

    /** Bills the chosen rows in a clinic that does not use the Ontario billing (isNewONbilling). */
    @PostMapping("/billing/CA/ON/ViewInrGenINRbilling")
    @RequiresPrivilege(value = "_billing", level = SecurityInfoManager.WRITE)
    public String generate(@ModelAttribute InrBatchForm form, LoggedInInfo user, Locale language,
                           HttpServletRequest request, HttpServletResponse response, Model model) {
        String refusal = generateOnce(request, response, user, language, model, (row, serviceDate) ->
                bills.persist(row, serviceDate, form.clinic_no(), form.xml_location(), user.getLoggedInProviderNo(),
                        form.curDate()));
        if (refusal == null) {
            response.setContentType("text/html;charset=UTF-8");
            try {
                response.getWriter().print("<script>self.close();</script>");
            } catch (IOException notSent) {
                // The bills are stored: an error page would make the user send them once more.
                logger.warn("The bills are saved, but the window was not told to close: {}",
                        LogSafe.exceptionTrace(notSent));
            }
        }
        return refusal;
    }

    /** Claims the chosen rows from the Ministry. */
    @PostMapping("/billing/CA/ON/ViewInrOnGenINRbilling")
    @RequiresPrivilege(value = "_billing", level = SecurityInfoManager.WRITE)
    public String generateForOhip(@ModelAttribute InrBatchForm form, LoggedInInfo user, Locale language,
                                  HttpServletRequest request, HttpServletResponse response, Model model) {
        String refusal = generateOnce(request, response, user, language, model, (row, serviceDate) ->
                claims.persist(row, serviceDate, form.clinic_no(), form.xml_location(), user.getLoggedInProviderNo()));
        return refusal != null ? refusal : "redirect:/billing/CA/ON/ViewInrReportINR?provider_no=all";
    }

    /**
     * Bills the chosen rows, once for each time that the report was shown.
     *
     * @return {@code null} if they are billed, by this request or by an earlier one from the same page; otherwise the page
     *         that says why nothing was billed
     */
    private String generateOnce(HttpServletRequest request, HttpServletResponse response, LoggedInInfo user,
                                Locale language, Model model, BillWriter writer) {
        // Read before the claim, so nothing can fail between taking the token and closing it.
        SortedSet<Integer> rows = chosenRows(request);
        FormSubmissionGuard.Attempt attempt = FormSubmissionGuard.attempt(request.getSession(),
                request.getParameter(FormSubmissionGuard.PARAMETER), FormSubmissionGuard.Scope.INR_BATCH, null,
                FormSubmissionGuard.DEFAULT_WAIT_MILLIS);
        if (attempt.verdict() == Verdict.ALREADY_SAVED) {
            return null;
        }
        if (attempt.verdict() != Verdict.PROCEED) {
            // Every report carries a token. A request without one cannot be told from a repeat, so it bills nothing.
            FormSubmissionGuard.refuse(request, response,
                    attempt.verdict() == Verdict.ABSENT ? Verdict.STALE : attempt.verdict());
            return "common/formSubmissionRefused";
        }
        try (FormSubmissionGuard.Claim claim = attempt.claim()) {
            String refusal = batches.bill(rows, request.getParameter("xml_appointment_date"), language, claim, writer);
            if (refusal == null) {
                claim.saved("billed");
                return null;
            }
            response.setStatus(HttpServletResponse.SC_CONFLICT);
            response.setHeader("Cache-Control", "no-store");
            model.addAttribute("reportInrModel", report.assembleAfterRefusal(request, user, refusal));
            return "billing/CA/ON/inr/reportINR";
        }
    }

    /** Each row has a check box of its own, named after its number. */
    private static SortedSet<Integer> chosenRows(HttpServletRequest request) {
        SortedSet<Integer> rows = new TreeSet<>();
        for (String name : Collections.list(request.getParameterNames())) {
            Matcher row = CHOSEN_ROW.matcher(name);
            if (row.matches()) {
                rows.add(Integer.valueOf(row.group(1)));
            }
        }
        return rows;
    }

    /** @return {@code null} if the text is no number */
    private static Integer number(String text) {
        try {
            return Integer.valueOf(StringUtils.trimToEmpty(text));
        } catch (NumberFormatException _) {
            return null;
        }
    }
}
