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
 * Modifications by CARLOS Contributors, 2026: rewritten from ViewBillingCorrection2Action.java,
 * ViewBillingCorrectionValid2Action.java, ViewBillingCorrectionReview2Action.java and BillingCorrectionSubmit2Action.java.
 */

package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import java.util.regex.Pattern;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.logging.log4j.Logger;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.app.mvc.access.OnlyInProvince;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.BcCorrectionStaging.StagedCorrection;
import io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.BillingCorrectionSubmitService.StaleCorrectionException;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PatientRecordAccess;

/**
 * The correction of a bill in four steps: the bill, the check of what was entered, the review, and the save.
 *
 * <p>Between the check and the save the correction waits under a key of its own ({@link BcCorrectionStaging}), so
 * two windows never save each other's work (#7114). Each step asks for the patient of the stored bill, never for one
 * that the request names.</p>
 *
 * @since 2026-04-13
 */
@Controller
@OnlyInProvince(OnlyInProvince.Province.BRITISH_COLUMBIA)
public class BcCorrectionController {

    /** Tells the result that somebody changed the bill after the correction was started. */
    static final String STALE_ATTRIBUTE = "correctionStale";

    private static final Logger LOG = MiscUtils.getLogger();
    private static final String RESULT = "billing/CA/BC/billingCorrectionSubmit";
    private static final Pattern ROW_STATE = Pattern.compile("[0-9a-f]{64}");

    private final SecurityInfoManager rights;
    private final BillingCorrectionSubmitService corrections;
    private final BcCorrectionViewModelAssembler correctionViewModel;
    private final BcCorrectionValidationService validationService;

    public BcCorrectionController(SecurityInfoManager rights, BillingCorrectionSubmitService corrections,
                                  BcCorrectionViewModelAssembler correctionViewModel,
                                  BcCorrectionValidationService validationService) {
        this.rights = rights;
        this.corrections = corrections;
        this.correctionViewModel = correctionViewModel;
        this.validationService = validationService;
    }

    /** Shows the bill of the number that was entered. For anything else the page only asks for a number. */
    @GetOrPostMapping("/billing/CA/BC/ViewBillingCorrection")
    @RequiresPrivilege(value = "_billing", level = SecurityInfoManager.WRITE)
    public String open(@RequestParam(name = "billing_no", required = false) String entered, LoggedInInfo user,
            Model model) {
        Integer invoice = BcCorrectionStaging.invoiceNumber(entered);
        boolean loadInvoice = false;
        if (invoice != null) {
            String rowState = corrections.rowState(invoice);
            // Without a bill there is nothing to protect: the page stays empty and the number can be mended.
            if (rowState != null) {
                requireAccess(user, corrections.invoicePatient(invoice));
                loadInvoice = true;
            }
            model.addAttribute(BcCorrectionStaging.INVOICE_NUMBER_ATTRIBUTE, invoice);
            model.addAttribute(BcCorrectionStaging.ROW_STATE_ATTRIBUTE, rowState);
        }
        model.addAttribute("correctionPage", correctionViewModel.assemble(invoice, loadInvoice));
        return "billing/CA/BC/billingCorrection";
    }

    /**
     * Validates what was entered, works out the amounts, stages the correction, and redirects to the review page.
     *
     * @param rowState the state of the bill when it was shown
     */
    @PostMapping("/billing/CA/BC/ViewBillingCorrectionValid")
    @RequiresPrivilege(value = "_billing", level = SecurityInfoManager.WRITE)
    public String check(@RequestParam("xml_billing_no") String entered,
            @RequestParam(BcCorrectionStaging.ROW_STATE_ATTRIBUTE) String rowState,
            LoggedInInfo user, HttpServletRequest request) {
        Integer invoice = BcCorrectionStaging.invoiceNumber(entered);
        if (invoice == null || !ROW_STATE.matcher(rowState).matches()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        requireAccess(user, corrections.invoicePatient(invoice));
        boolean privateBill = corrections.isPrivateBill(invoice);
        // Staged under its own key, never the login-wide session: another window must not replace it (issue #7114).
        StagedCorrection staged = validationService.validate(request.getParameterMap(), privateBill, rowState);
        String correctionKey = BcCorrectionStaging.stage(request, staged);
        return "redirect:" + LocalAddress.of("/billing/CA/BC/ViewBillingCorrectionReview")
                .with(BcCorrectionStaging.KEY_PARAMETER, correctionKey);
    }

    @GetMapping("/billing/CA/BC/ViewBillingCorrectionReview")
    @RequiresPrivilege(value = "_billing", level = SecurityInfoManager.WRITE)
    public String review(LoggedInInfo user, HttpServletRequest request, Model model) {
        StagedCorrection correction = BcCorrectionStaging.find(request);
        if (correction == null) {
            return expired(model);
        }
        requireAccess(user, patientOf(correction));
        String key = request.getParameter(BcCorrectionStaging.KEY_PARAMETER);
        model.addAttribute("billing", correction.billing());
        model.addAttribute("billingDataBean", correction.data());
        model.addAttribute("billingPatientDataBean", correction.patient());
        model.addAttribute("reviewPage", BcCorrectionReviewViewModel.from(correction));
        model.addAttribute(BcCorrectionStaging.KEY_PARAMETER, key);
        model.addAttribute("formSubmissionToken", FormSubmissionGuard.issue(request.getSession(),
                FormSubmissionGuard.Scope.BILLING_BC_CORRECTION, key));
        return "billing/CA/BC/billingCorrectionReview";
    }

    @PostMapping("/billing/CA/BC/BillingCorrectionSubmit")
    @RequiresPrivilege(value = "_billing", level = SecurityInfoManager.WRITE)
    public String save(LoggedInInfo user, HttpServletRequest request, HttpServletResponse response, Model model) {
        FormSubmissionGuard.Attempt attempt = FormSubmissionGuard.attempt(request.getSession(),
                request.getParameter(FormSubmissionGuard.PARAMETER), FormSubmissionGuard.Scope.BILLING_BC_CORRECTION,
                request.getParameter(BcCorrectionStaging.KEY_PARAMETER), FormSubmissionGuard.DEFAULT_WAIT_MILLIS);
        return switch (attempt.verdict()) {
            // The first click saved it; the second one shows the same result.
            case ALREADY_SAVED -> RESULT;
            case PROCEED -> {
                try (FormSubmissionGuard.Claim claim = attempt.claim()) {
                    yield save(claim, user, request, model);
                }
            }
            // Every review page has a mark, so a request without one came from no review page.
            case ABSENT -> refuse(FormSubmissionGuard.Verdict.STALE, request, response);
            default -> refuse(attempt.verdict(), request, response);
        };
    }

    private String save(FormSubmissionGuard.Claim claim, LoggedInInfo user, HttpServletRequest request, Model model) {
        StagedCorrection correction = BcCorrectionStaging.find(request);
        if (correction == null) {
            LOG.warn("BC billing correction submitted with no staged correction");
            return expired(model);
        }
        requireAccess(user, patientOf(correction));
        try {
            corrections.submit(user.getLoggedInProviderNo(), correction.data(), correction.billing(),
                    correction.rowState(), claim);
        } catch (StaleCorrectionException _) {
            LOG.warn("BC billing correction refused: the invoice changed after the correction was started");
            // It can never be saved any more.
            BcCorrectionStaging.remove(request);
            model.addAttribute(STALE_ATTRIBUTE, true);
            return failed(model);
        } catch (ArrayIndexOutOfBoundsException | NumberFormatException unreadable) {
            LOG.warn("BC billing correction with an unreadable number or date: {}", LogSafe.exceptionTrace(unreadable));
            return failed(model);
        }
        claim.saved(correction.data().getBilling_no());
        BcCorrectionStaging.remove(request);
        return RESULT;
    }

    private static String refuse(FormSubmissionGuard.Verdict verdict, HttpServletRequest request,
            HttpServletResponse response) {
        FormSubmissionGuard.refuse(request, response, verdict);
        return "common/formSubmissionRefused";
    }

    private static String expired(Model model) {
        model.addAttribute(BcCorrectionStaging.EXPIRED_ATTRIBUTE, true);
        return failed(model);
    }

    private static String failed(Model model) {
        model.addAttribute(BcCorrectionStaging.ERROR_ATTRIBUTE, true);
        return RESULT;
    }

    private Integer patientOf(StagedCorrection correction) {
        Integer invoice = BcCorrectionStaging.invoiceNumber(correction.data().getBilling_no());
        return invoice == null ? null : corrections.invoicePatient(invoice);
    }

    /** @param patient the patient of the stored bill, {@code null} if there is no such bill */
    private void requireAccess(LoggedInInfo user, Integer patient) {
        if (patient == null || patient <= 0) {
            throw new SecurityException("Invoice unavailable");
        }
        PatientRecordAccess.require(rights, user, patient.toString(), "_billing", "w");
    }
}
