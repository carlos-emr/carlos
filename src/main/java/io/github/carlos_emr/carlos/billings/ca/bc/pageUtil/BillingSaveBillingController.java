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
 * Modifications by CARLOS Contributors, 2026: converted to plain Spring MVC @Controller with
 * separate endpoints for Save Bill, Another Bill, and Save and Print Receipt, delegating
 * single-transaction persistence to BcBillSaveService and shared refusals to BcBillingSessionSupport.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.text.MessageFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PostMapping;

import io.github.carlos_emr.carlos.app.mvc.access.OnlyInProvince;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.commn.dao.BillingServiceDao;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.RedirectValidationUtils;

/**
 * Saves the BC bill under review ({@code billingCreated.jsp}) through three explicit POST endpoints:
 * {@code /billing/CA/BC/SaveBilling} (Save Bill), {@code /billing/CA/BC/SaveBillingAddAnother}
 * (Another Bill), and {@code /billing/CA/BC/SaveBillingPrintReceipt} (Save and Print Receipt).
 *
 * <p>Each rendering of the review is saved once (issue #7115). All three endpoints share
 * {@link FormSubmissionGuard.Scope#BILLING_BC_SAVE}, bound to the bill's {@link BcBillStaging} key.
 * A double click, reload, or resent request replays the first save's outcome and writes nothing
 * again. Persistence runs in a single transaction inside {@link BcBillSaveService}; a finished bill
 * is closed ({@link BcBillStaging#finish}) only after commit and never for Another Bill.</p>
 *
 * @since 2026-04-27
 */
@Controller
@OnlyInProvince(OnlyInProvince.Province.BRITISH_COLUMBIA)
public class BillingSaveBillingController {

    /** Logical view name shown after Save Bill commits. */
    static final String SAVED_VIEW = "billing/CA/BC/billingSaved";
    /** Logical view name shown after Another Bill commits without a newer concurrent draft. */
    static final String BILLING_FORM_VIEW = "billing/CA/BC/billingBC";
    /** Logical view name shown when a duplicate/stale/in-progress submission is refused. */
    static final String REFUSED_VIEW = "common/formSubmissionRefused";

    /** Recorded for a repeat of a save that ended on the saved page. */
    static final String SAVED_RESULT = "saved";
    /** Recorded for a repeat of a save that went on to the next bill of the same patient. */
    static final String ANOTHER_BILL_RESULT = "anotherBill";
    private static final String NEWER_DRAFT_RESULT = "savedWithNewerDraft";
    /** Recorded, with the saved invoice numbers, for a repeat of a save that opened the receipt. */
    static final String RECEIPT_RESULT_PREFIX = "receipt:";

    private static final String MALFORMED_BILLING_REQUEST_KEY = "billing.billingSave.malformedBillingRequest";
    private static final String MALFORMED_BILLING_REQUEST_FALLBACK =
            "Malformed billing request. Please return to billing and retry.";
    private static final String MALFORMED_APPOINTMENT_NO_KEY = "billing.billingSave.malformedAppointmentNo";
    /** MessageFormat pattern consumed by {@link #formatMalformedAppointmentMessage(String, String)}. */
    private static final String MALFORMED_APPOINTMENT_NO_FALLBACK = "Malformed appointment number \"{0}\". "
            + "Please return to billing and re-select the appointment.";

    private static final Logger log = MiscUtils.getLogger();

    private final BcBillSaveService billSaveService;
    private final BillingServiceDao billingServiceDao;
    private final BillingBcFormViewModelAssembler billingBcForms;

    private enum SaveAction {
        SAVE,
        ANOTHER_BILL,
        PRINT_RECEIPT
    }

    /**
     * Creates the BC billing save controller.
     *
     * @param billSaveService   BcBillSaveService transactional persistence service
     * @param billingServiceDao BillingServiceDao used to verify validation rule availability before writing
     * @param billingBcForms    BillingBcFormViewModelAssembler building the {@code billingBC.jsp} view model
     */
    public BillingSaveBillingController(BcBillSaveService billSaveService, BillingServiceDao billingServiceDao,
            BillingBcFormViewModelAssembler billingBcForms) {
        this.billSaveService = billSaveService;
        this.billingServiceDao = billingServiceDao;
        this.billingBcForms = billingBcForms;
    }

    /**
     * Saves the reviewed BC bill and closes its staged draft, showing the saved confirmation page.
     *
     * @param request HttpServletRequest the incoming POST request
     * @param response HttpServletResponse the response used for error statuses and plain-text refusals
     * @return String logical view name, or {@code null} when a direct response or redirect was sent
     * @throws IOException if writing a direct response or redirect fails
     */
    @PostMapping(value = "/billing/CA/BC/SaveBilling", params = "!submit")
    @RequiresPrivilege(value = "_billing", level = SecurityInfoManager.WRITE)
    public String save(HttpServletRequest request, HttpServletResponse response) throws IOException {
        return handleSave(request, response, SaveAction.SAVE);
    }

    /**
     * Saves the reviewed BC bill and keeps the staged draft open for another bill, unless a newer
     * draft was saved concurrently (which returns HTTP 409).
     *
     * @param request HttpServletRequest the incoming POST request
     * @param response HttpServletResponse the response used for error statuses and plain-text refusals
     * @return String logical view name, or {@code null} when a direct response was sent
     * @throws IOException if writing a direct response fails
     */
    @PostMapping("/billing/CA/BC/SaveBillingAddAnother")
    @RequiresPrivilege(value = "_billing", level = SecurityInfoManager.WRITE)
    public String addAnother(HttpServletRequest request, HttpServletResponse response) throws IOException {
        return handleSave(request, response, SaveAction.ANOTHER_BILL);
    }

    /**
     * Saves the reviewed BC bill, closes its staged draft, and redirects to the receipt view.
     *
     * @param request HttpServletRequest the incoming POST request
     * @param response HttpServletResponse the response used for error statuses, refusals, and the receipt redirect
     * @return String logical view name for refusal/replay cases, or {@code null} after sending a redirect or error
     * @throws IOException if writing a direct response or redirect fails
     */
    @PostMapping("/billing/CA/BC/SaveBillingPrintReceipt")
    @RequiresPrivilege(value = "_billing", level = SecurityInfoManager.WRITE)
    public String printReceipt(HttpServletRequest request, HttpServletResponse response) throws IOException {
        return handleSave(request, response, SaveAction.PRINT_RECEIPT);
    }

    private String handleSave(HttpServletRequest request, HttpServletResponse response, SaveAction action)
            throws IOException {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        // One save per rendered review (issue #7115), claimed before the bill is read or validated.
        // A repeat of a saved review ends as the first save did and writes nothing.
        FormSubmissionGuard.Attempt attempt = FormSubmissionGuard.attempt(request.getSession(),
                request.getParameter(FormSubmissionGuard.PARAMETER), FormSubmissionGuard.Scope.BILLING_BC_SAVE,
                request.getParameter(BcBillStaging.KEY_PARAMETER), FormSubmissionGuard.DEFAULT_WAIT_MILLIS);
        switch (attempt.verdict()) {
            case PROCEED -> {
                try (FormSubmissionGuard.Claim claim = attempt.claim()) {
                    return saveReviewedBill(request, response, loggedInInfo, claim, action);
                }
            }
            case ALREADY_SAVED -> {
                return answerSavedRepeat(request, response, attempt.result());
            }
            // Every review page issues a token, so a post without one came from no review page.
            case ABSENT -> {
                FormSubmissionGuard.refuse(request, response, FormSubmissionGuard.Verdict.STALE);
                return REFUSED_VIEW;
            }
            default -> {
                FormSubmissionGuard.refuse(request, response, attempt.verdict());
                return REFUSED_VIEW;
            }
        }
    }

    /**
     * Takes the bill the review names for this request alone and saves it. Another review of the
     * same bill holds another token, so without this both could bill it.
     */
    private String saveReviewedBill(HttpServletRequest request, HttpServletResponse response,
            LoggedInInfo loggedInInfo, FormSubmissionGuard.Claim claim, SaveAction action) throws IOException {
        BcBillStaging.SaveAttempt start = BcBillStaging.beginSave(request,
                request.getParameter(BcBillStaging.REVISION_PARAMETER));
        switch (start.outcome()) {
            case STARTED -> {
                try {
                    return saveBill(request, response, loggedInInfo, claim, start.bill(), action);
                } finally {
                    BcBillStaging.endSave(request);
                }
            }
            case BUSY -> {
                FormSubmissionGuard.refuse(request, response, FormSubmissionGuard.Verdict.IN_PROGRESS);
                return REFUSED_VIEW;
            }
            case STALE -> {
                FormSubmissionGuard.refuse(request, response, FormSubmissionGuard.Verdict.STALE);
                return REFUSED_VIEW;
            }
            default -> {
                BcBillingSessionSupport.rejectExpiredBillingSession(request, response);
                return null;
            }
        }
    }

    /**
     * Validates and saves the bill, then routes to the view or redirect requested by the pressed button.
     * Returns before writing anything when validation rules are unavailable or a value is unusable.
     */
    private String saveBill(HttpServletRequest request, HttpServletResponse response,
            LoggedInInfo loggedInInfo, FormSubmissionGuard.Claim claim, BillingSessionBean bean, SaveAction action)
            throws IOException {
        // Recheck mandatory rule availability at the write boundary, including submissions whose review was bypassed.
        try {
            if (billingServiceDao.findTimeRules() == null || billingServiceDao.findAllConditionRules() == null) {
                throw new org.springframework.dao.DataRetrievalFailureException("Billing rules are unavailable");
            }
        } catch (jakarta.persistence.PersistenceException | org.springframework.dao.DataAccessException
                | org.springframework.transaction.TransactionException unavailable) {
            response.sendError(HttpServletResponse.SC_SERVICE_UNAVAILABLE,
                    "Billing validation rules are unavailable. Retry before saving.");
            return null;
        }

        bean.setCreator(loggedInInfo.getLoggedInProviderNo());

        log.debug("BC billing appointment link present={}", bean.getApptNo() != null);

        ArrayList<BillingBillingManager.BillingItem> billItem = bean.getBillItem();

        int appointmentNo;
        int paymentMethod;
        Integer wcbId = null;
        Map<String, Double> priceOverrides;
        try {
            appointmentNo = parseOptionalAppointmentNo(bean.getApptNo());
        } catch (IllegalArgumentException malformedAppointmentNo) {
            rejectMalformedAppointmentNo(request, response, bean.getApptNo(), malformedAppointmentNo);
            return null;
        }
        try {
            paymentMethod = parseRequiredInteger(bean.getPaymentType(), "payment type");
            if ("WCB".equals(bean.getBillingType())) {
                wcbId = parseRequiredInteger(bean.getWcbId(), "WCB id");
            }
            priceOverrides = parsePriceOverrides(request, billItem);
        } catch (IllegalArgumentException malformedBillingValue) {
            rejectMalformedBillingValue(request, response, malformedBillingValue);
            return null;
        }

        List<String> savedBillingIds = billSaveService.save(
                bean, billItem, appointmentNo, paymentMethod, wcbId, priceOverrides, claim);

        // Committed: a repeat of this review now ends where this request does.
        if (action == SaveAction.ANOTHER_BILL) {
            if (BcBillStaging.keepNewerDraftAfterSave(request, bean)) {
                claim.saved(NEWER_DRAFT_RESULT);
                return reportNewerDraft(request, response);
            }
            claim.saved(ANOTHER_BILL_RESULT);
            request.setAttribute("billingBcForm", billingBcForms.assemble(request, loggedInInfo));
            return BILLING_FORM_VIEW;
        }

        boolean receipt = action == SaveAction.PRINT_RECEIPT;
        claim.saved(receipt ? RECEIPT_RESULT_PREFIX + String.join(",", savedBillingIds) : SAVED_RESULT);
        // Saved and finished with: nothing can bill this bill again.
        BcBillStaging.finish(request);
        if (receipt) {
            String redirectUrl = receiptRedirectUrl(request.getContextPath(), savedBillingIds);
            sendReceiptRedirect(response, redirectUrl);
            return null;
        }

        return SAVED_VIEW;
    }

    /**
     * Ends a repeat of a saved review where its first save ended, without writing: the saved page,
     * the bill form for the next bill, a 409 for a kept newer draft, or the receipt redirect.
     */
    private String answerSavedRepeat(HttpServletRequest request, HttpServletResponse response, String result)
            throws IOException {
        if (result.startsWith(RECEIPT_RESULT_PREFIX)) {
            List<String> savedIds = Arrays.asList(result.substring(RECEIPT_RESULT_PREFIX.length()).split(","));
            sendReceiptRedirect(response, receiptRedirectUrl(request.getContextPath(), savedIds));
            return null;
        }
        if (NEWER_DRAFT_RESULT.equals(result)) {
            return reportNewerDraft(request, response);
        }
        if (ANOTHER_BILL_RESULT.equals(result)) {
            // The bill was kept open for the next one; show its form again.
            if (BcBillStaging.resume(request) == null) {
                BcBillingSessionSupport.rejectExpiredBillingSession(request, response);
                return null;
            }
            LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
            request.setAttribute("billingBcForm", billingBcForms.assemble(request, loggedInInfo));
            return BILLING_FORM_VIEW;
        }
        return SAVED_VIEW;
    }

    private static String reportNewerDraft(HttpServletRequest request, HttpServletResponse response) throws IOException {
        response.setStatus(HttpServletResponse.SC_CONFLICT);
        BcBillingSessionSupport.preparePlainTextRejection(response);
        BcBillingSessionSupport.writeBody(request, response,
                BcBillingSessionSupport.message(request.getLocale(), "billing.billingSave.newerDraft",
                        "Bill saved. Do not submit it again. A newer draft was kept in the other window."));
        return null;
    }

    /**
     * Rejects non-empty appointment numbers that cannot be parsed before any billing writes occur.
     */
    private void rejectMalformedAppointmentNo(HttpServletRequest request, HttpServletResponse response,
            String rawAppointmentNo, IllegalArgumentException malformedAppointmentNo) throws IOException {
        log.warn("Rejected BC billing save because appointment number is malformed: "
                        + "method={}, uri={}, remote={}, apptNo={}, trace={}",
                LogSafe.sanitize(request.getMethod()),
                LogSafe.sanitizeUri(request.getRequestURI()),
                LogSafe.sanitize(request.getRemoteAddr()),
                LogSafe.sanitize(rawAppointmentNo),
                LogSafe.exceptionTrace(malformedAppointmentNo));
        String messagePattern = BcBillingSessionSupport.message(request.getLocale(),
                MALFORMED_APPOINTMENT_NO_KEY, MALFORMED_APPOINTMENT_NO_FALLBACK);
        response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
        BcBillingSessionSupport.preparePlainTextRejection(response);
        BcBillingSessionSupport.writeBody(request, response,
                formatMalformedAppointmentMessage(messagePattern, rawAppointmentNo));
    }

    /**
     * Rejects malformed required billing fields before any database mutation occurs.
     */
    private void rejectMalformedBillingValue(HttpServletRequest request, HttpServletResponse response,
            IllegalArgumentException malformedBillingValue) throws IOException {
        log.warn("Rejected BC billing save because a required numeric field is malformed: "
                        + "method={}, uri={}, remote={}, trace={}",
                LogSafe.sanitize(request.getMethod()),
                LogSafe.sanitizeUri(request.getRequestURI()),
                LogSafe.sanitize(request.getRemoteAddr()),
                LogSafe.exceptionTrace(malformedBillingValue));
        response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
        BcBillingSessionSupport.preparePlainTextRejection(response);
        BcBillingSessionSupport.writeBody(request, response,
                BcBillingSessionSupport.message(request.getLocale(),
                        MALFORMED_BILLING_REQUEST_KEY,
                        MALFORMED_BILLING_REQUEST_FALLBACK));
    }

    /**
     * Formats the localized malformed-appointment response body, recovering unescaped single quotes
     * in translated {@link MessageFormat} patterns when the placeholder would otherwise stay literal.
     *
     * @param messagePattern String localized MessageFormat pattern
     * @param rawAppointmentNo String raw appointment value from the staged bill
     * @return String sanitized plain-text message body
     */
    static String formatMalformedAppointmentMessage(String messagePattern, String rawAppointmentNo) {
        String sanitizedAppointmentNo = LogSafe.sanitizeForDisplay(rawAppointmentNo);
        MessagePatternResult result = formatMessagePatternOnce(
                messagePattern, sanitizedAppointmentNo, MALFORMED_APPOINTMENT_NO_FALLBACK);
        if (result.usedFallback()) {
            return result.message();
        }

        String formatted = result.message();
        if (containsUnsubstitutedAppointmentPlaceholder(formatted, sanitizedAppointmentNo)) {
            if (!hasUnescapedSingleQuote(messagePattern)) {
                log.warn("Billing save message pattern left appointment placeholder unsubstituted: "
                        + "pattern={}", LogSafe.sanitize(messagePattern));
                return formatted;
            }
            log.warn("Billing save message pattern left appointment placeholder unsubstituted; "
                    + "retrying with escaped single quotes");
            result = formatMessagePatternOnce(
                    escapeUnescapedSingleQuotes(messagePattern),
                    sanitizedAppointmentNo,
                    MALFORMED_APPOINTMENT_NO_FALLBACK);
            formatted = result.message();
            if (containsUnsubstitutedAppointmentPlaceholder(formatted, sanitizedAppointmentNo)) {
                log.warn("Billing save message pattern still left appointment placeholder "
                                + "unsubstituted after quote recovery: pattern={}",
                        LogSafe.sanitize(messagePattern));
            }
        }
        return formatted;
    }

    private static MessagePatternResult formatMessagePatternOnce(String messagePattern,
            String sanitizedAppointmentNo, String fallbackPattern) {
        try {
            return new MessagePatternResult(
                    MessageFormat.format(messagePattern, sanitizedAppointmentNo), false);
        } catch (IllegalArgumentException e) {
            log.warn("Billing save message pattern is invalid; using hardcoded fallback: pattern={}, trace={}",
                    LogSafe.sanitize(messagePattern), LogSafe.exceptionTrace(e));
            return new MessagePatternResult(
                    fallbackPattern.replace("{0}", sanitizedAppointmentNo), true);
        }
    }

    private static boolean containsUnsubstitutedAppointmentPlaceholder(String formatted,
            String sanitizedAppointmentNo) {
        if (!formatted.contains("{0}")) {
            return false;
        }
        if (sanitizedAppointmentNo == null || sanitizedAppointmentNo.isEmpty()) {
            return true;
        }
        return formatted.replace(sanitizedAppointmentNo, "").contains("{0}");
    }

    private static boolean hasUnescapedSingleQuote(String messagePattern) {
        for (int i = 0; i < messagePattern.length(); i++) {
            if (messagePattern.charAt(i) == '\'') {
                if (i + 1 < messagePattern.length() && messagePattern.charAt(i + 1) == '\'') {
                    i++;
                    continue;
                }
                return true;
            }
        }
        return false;
    }

    private static String escapeUnescapedSingleQuotes(String messagePattern) {
        StringBuilder escaped = new StringBuilder(messagePattern.length());
        for (int i = 0; i < messagePattern.length(); i++) {
            char current = messagePattern.charAt(i);
            if (current != '\'') {
                escaped.append(current);
                continue;
            }
            escaped.append("''");
            if (i + 1 < messagePattern.length() && messagePattern.charAt(i + 1) == '\'') {
                i++;
            }
        }
        return escaped.toString();
    }

    private record MessagePatternResult(String message, boolean usedFallback) {
    }

    // Package-private so the receipt redirect shape can be tested without saving bills.
    static String receiptRedirectUrl(String contextPath, Iterable<String> billingIds) {
        StringBuilder redirectUrl = new StringBuilder(contextPath == null ? "" : contextPath);
        redirectUrl.append("/billing/CA/BC/billingViewReceipt");
        char separator = '?';
        for (String billingId : billingIds) {
            redirectUrl.append(separator).append("billing_no=")
                    .append(URLEncoder.encode(String.valueOf(billingId), StandardCharsets.UTF_8));
            separator = '&';
        }
        return redirectUrl.toString();
    }

    // nosemgrep: java.lang.security.audit.unvalidated-redirect.unvalidated-redirect -- redirectUrl is generated server-side by receiptRedirectUrl(...), URL-encodes billing_no values, and is accepted only after RedirectValidationUtils.isValidRelativeRedirect(...)
    private void sendReceiptRedirect(HttpServletResponse response, String redirectUrl) throws IOException {
        if (!RedirectValidationUtils.isValidRelativeRedirect(redirectUrl)) {
            log.error("Refused unsafe BC billing receipt redirect: redirectUrl={}",
                    LogSafe.sanitize(redirectUrl));
            response.sendError(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
            return;
        }
        response.sendRedirect(redirectUrl);
    }

    /**
     * Parses the optional BC appointment number. Blank and legacy literal {@code "null"} mean no
     * linked appointment; any other non-numeric value is rejected.
     */
    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    private static int parseOptionalAppointmentNo(String raw) {
        if (raw == null || raw.trim().isEmpty() || raw.trim().equalsIgnoreCase("null")) {
            return 0;
        }
        try {
            return Integer.parseInt(raw.trim());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("malformed BC billing appointment number", e);
        }
    }

    private static int parseRequiredInteger(String raw, String fieldName) {
        if (raw == null || raw.trim().isEmpty()) {
            throw new IllegalArgumentException("missing BC billing " + fieldName);
        }
        try {
            return Integer.parseInt(raw.trim());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("malformed BC billing " + fieldName, e);
        }
    }

    private static Map<String, Double> parsePriceOverrides(HttpServletRequest request,
            Iterable<BillingBillingManager.BillingItem> billItems) {
        Map<String, Double> priceOverrides = new HashMap<>();
        if (billItems == null) {
            return priceOverrides;
        }
        for (BillingBillingManager.BillingItem billItem : billItems) {
            String serviceCode = billItem.getServiceCode();
            String updatedPrice = request.getParameter("dispPrice+" + serviceCode);
            if (updatedPrice == null || updatedPrice.trim().isEmpty()) {
                continue;
            }
            try {
                double parsedPrice = Double.parseDouble(updatedPrice.trim());
                if (!Double.isFinite(parsedPrice)) {
                    throw new NumberFormatException("non-finite price");
                }
                priceOverrides.put(serviceCode, parsedPrice);
            } catch (NumberFormatException e) {
                throw new IllegalArgumentException(
                        "malformed BC billing display price for service code "
                                + LogSafe.sanitizeForDisplay(serviceCode),
                        e);
            }
        }
        return priceOverrides;
    }
}
