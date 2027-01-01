/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 * <p>
 * Modifications by CARLOS Contributors, 2026: rewritten from ViewWCBController.java and WcbFormController.java.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.billings.ca.bc.wcb;

import java.io.IOException;
import java.time.LocalDate;
import java.util.Optional;
import java.util.regex.Pattern;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.app.mvc.access.OnlyInProvince;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.WCBForm;
import io.github.carlos_emr.carlos.entities.WCB;
import io.github.carlos_emr.carlos.form.StaleFormRevisionException;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.RefusalNotice;

/**
 * The physician's report to WorkSafeBC: a new one to fill in, a saved one to read. The links of the chart's forms lead here.
 *
 * @since 2026-12-31
 */
@Controller
@OnlyInProvince(OnlyInProvince.Province.BRITISH_COLUMBIA)
@RequiresPrivilege(value = "_billing", level = SecurityInfoManager.WRITE)
public class WcbReportController {

    private static final String ADDRESS = "/billing/CA/BC/viewformwcb";
    private static final String REFUSED_VIEW = "common/formSubmissionRefused";
    private static final Pattern POSITIVE_ID = Pattern.compile("[1-9]\\d{0,8}");

    private final WcbReportService reports;
    private final WcbReportLoader pages;

    public WcbReportController(WcbReportService reports, WcbReportLoader pages) {
        this.reports = reports;
        this.pages = pages;
    }

    /**
     * @param report    number of a saved one, or 0 for a new one
     * @param physician who bills the visit, for a new one
     */
    @GetMapping(ADDRESS)
    public String show(@RequestParam("demographic_no") int demographicNo, @RequestParam("formId") int report,
                       @RequestParam(name = "provNo", required = false) String physician,
                       @RequestParam(name = "hideToBill", required = false) String hideToBill,
                       @RequestParam(name = "billingcode", required = false) String billingCode,
                       LoggedInInfo user, HttpServletRequest request, Model model) {
        WCBForm form;
        boolean readonly;
        if (report == 0) {
            form = pages.blank(demographicNo, physician, user);
            readonly = false;
            model.addAttribute("formSubmissionToken", FormSubmissionGuard.issue(request.getSession(),
                    FormSubmissionGuard.Scope.WCB_REPORT_ADD, Integer.toString(demographicNo)));
        } else {
            WCB saved = reports.ofPatient(Integer.toString(report), demographicNo)
                    .orElseThrow(() -> new SecurityException("WCB report unavailable for this patient"));
            form = pages.saved(saved);
            readonly = true;
            model.addAttribute("readonly", "true");
        }
        model.addAttribute("WCBForm", form);
        model.addAttribute("wcbPage", pages.page(form, readonly, hideToBill != null, billingCode));
        return "billing/CA/BC/formwcb";
    }

    /** Shows the report as it is saved. */
    @PostMapping(value = "/billing/CA/BC/formwcb", params = {"!saveAndClose", "!saveandbill"})
    public String save(@Valid @ModelAttribute WcbReportForm form, LoggedInInfo user, HttpServletRequest request,
            HttpServletResponse response) throws IOException {
        FormSubmissionGuard.Attempt attempt = attemptAdd(form, request);
        return switch (attempt.verdict()) {
            case ALREADY_SAVED -> {
                Integer savedId = parseSavedId(attempt.result());
                yield savedId == null
                        ? refuseRepeat(request, response, FormSubmissionGuard.Verdict.UNCONFIRMED)
                        : redirectToReport(form.demographicNo(), savedId);
            }
            case PROCEED, ABSENT -> {
                WCB saved = add(form, user, request, response, attempt.claim());
                yield saved == null ? null : redirectToReport(form.demographicNo(), saved.getId());
            }
            default -> refuseRepeat(request, response, attempt.verdict());
        };
    }

    /** The page gives the number to the bill form that opened the window, and closes. */
    @PostMapping("/billing/CA/BC/formwcbSaveAndClose")
    public String saveAndClose(@Valid @ModelAttribute WcbReportForm form, LoggedInInfo user, HttpServletRequest request,
            HttpServletResponse response, Model model) throws IOException {
        FormSubmissionGuard.Attempt attempt = attemptAdd(form, request);
        return switch (attempt.verdict()) {
            case ALREADY_SAVED -> {
                Integer savedId = parseSavedId(attempt.result());
                if (savedId == null) {
                    yield refuseRepeat(request, response, FormSubmissionGuard.Verdict.UNCONFIRMED);
                }
                model.addAttribute("WCBFormId", savedId);
                yield "billing/CA/BC/wcbClose";
            }
            case PROCEED, ABSENT -> {
                WCB saved = add(form, user, request, response, attempt.claim());
                if (saved == null) {
                    yield null;
                }
                model.addAttribute("WCBFormId", saved.getId());
                yield "billing/CA/BC/wcbClose";
            }
            default -> refuseRepeat(request, response, attempt.verdict());
        };
    }

    /** Opens a bill for the visit with the codes and the diagnosis of the report. */
    @PostMapping("/billing/CA/BC/formwcbSaveAndBill")
    public String saveAndBill(@Valid @ModelAttribute WcbReportForm form, LoggedInInfo user, HttpServletRequest request,
            HttpServletResponse response) throws IOException {
        FormSubmissionGuard.Attempt attempt = attemptAdd(form, request);
        return switch (attempt.verdict()) {
            case ALREADY_SAVED -> {
                Integer savedId = parseSavedId(attempt.result());
                Optional<WCB> existing = savedId == null
                        ? Optional.empty()
                        : reports.ofPatient(Integer.toString(savedId), form.demographicNo());
                if (existing.isEmpty()) {
                    yield refuseRepeat(request, response, FormSubmissionGuard.Verdict.UNCONFIRMED);
                }
                WcbBillHandover.give(request, existing.get());
                yield forwardToBill(form, user);
            }
            case PROCEED, ABSENT -> {
                WCB saved = add(form, user, request, response, attempt.claim());
                if (saved == null) {
                    yield null;
                }
                WcbBillHandover.give(request, saved);
                yield forwardToBill(form, user);
            }
            default -> refuseRepeat(request, response, attempt.verdict());
        };
    }

    private static FormSubmissionGuard.Attempt attemptAdd(WcbReportForm form, HttpServletRequest request) {
        return FormSubmissionGuard.attempt(request.getSession(), request.getParameter(FormSubmissionGuard.PARAMETER),
                FormSubmissionGuard.Scope.WCB_REPORT_ADD, Integer.toString(form.demographicNo()),
                FormSubmissionGuard.DEFAULT_WAIT_MILLIS);
    }

    private static Integer parseSavedId(String result) {
        return result != null && POSITIVE_ID.matcher(result).matches() ? Integer.valueOf(result) : null;
    }

    private static String redirectToReport(int demographicNo, Integer reportId) {
        return "redirect:" + LocalAddress.of(ADDRESS).with("demographic_no", demographicNo).with("formId", reportId);
    }

    private static String forwardToBill(WcbReportForm form, LoggedInInfo user) {
        return "forward:" + LocalAddress.of("/billing").with("newWCBClaim", 1).with("billRegion", "BC").with("billForm", "GP")
                .with("appointment_no", 0).with("appointment_date", LocalDate.now()).with("bNewForm", 1).with("status", "t")
                .with("user_no", user.getLoggedInProviderNo()).with("providerview", form.physician())
                .with("apptProvider_no", form.physician());
    }

    private static String refuseRepeat(HttpServletRequest request, HttpServletResponse response,
            FormSubmissionGuard.Verdict verdict) {
        FormSubmissionGuard.refuse(request, response, verdict);
        return REFUSED_VIEW;
    }

    /** @return {@code null} if an installed form keeps the reports; the answer is written then */
    private WCB add(WcbReportForm form, LoggedInInfo user, HttpServletRequest request, HttpServletResponse response,
            FormSubmissionGuard.Claim claim) throws IOException {
        try (FormSubmissionGuard.Claim active = claim) {
            WCB saved = reports.add(form, user.getLoggedInProviderNo(), active);
            if (active != null && saved.getId() > 0) {
                active.saved(Integer.toString(saved.getId()));
            }
            return saved;
        } catch (StaleFormRevisionException _) {
            RefusalNotice.send(request, response, HttpStatus.CONFLICT.value(), "error.nativeForm.staleEditor",
                    "The report was not saved");
            return null;
        }
    }
}
