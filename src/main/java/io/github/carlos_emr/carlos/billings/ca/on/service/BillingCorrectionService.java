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
package io.github.carlos_emr.carlos.billings.ca.on.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Objects;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import jakarta.servlet.http.HttpServletRequest;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.billings.ca.on.support.BillingOnConstants;
import io.github.carlos_emr.carlos.billings.ca.on.support.BillingReviewServiceParam;
import io.github.carlos_emr.carlos.commn.dao.BillingONCHeader1Dao;
import io.github.carlos_emr.carlos.commn.dao.BillingONExtDao;
import io.github.carlos_emr.carlos.commn.dao.BillingONPaymentDao;
import io.github.carlos_emr.carlos.commn.dao.BillingONRepoDao;
import io.github.carlos_emr.carlos.commn.dao.BillingPaymentTypeDao;
import io.github.carlos_emr.carlos.commn.dao.BillingServiceDao;
import io.github.carlos_emr.carlos.commn.model.BillingONCHeader1;
import io.github.carlos_emr.carlos.commn.model.BillingONExt;
import io.github.carlos_emr.carlos.commn.model.BillingONItem;
import io.github.carlos_emr.carlos.commn.model.BillingONPayment;
import io.github.carlos_emr.carlos.commn.model.BillingPaymentType;
import io.github.carlos_emr.carlos.commn.model.BillingService;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.util.DateUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.billings.ca.on.BillingPaymentLedger;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingCorrectionRefusedException.Reason;
import io.github.carlos_emr.carlos.billings.ca.on.validator.BillingValidationException;
import io.github.carlos_emr.carlos.billings.ca.on.web.BillingCorrection2Action;

/**
 * Business-logic service for the Ontario billing correction workflow,
 * extracted from the legacy action path now represented by
 * {@link BillingCorrection2Action} so the action remains a thin Struts gate.
 *
 * <p>Two public entry points map 1:1 to the two HTTP-level operations the
 * legacy action exposed:</p>
 * <ul>
 *   <li>{@link #updateInvoice(LoggedInInfo, HttpServletRequest)} — mutate
 *       a {@link BillingONCHeader1} and its items based on the form post,
 *       writing audit-trail snapshots to {@code billing_on_repo} before
 *       each header / item mutation.</li>
 *   <li>{@link #addThirdPartyPayment(LoggedInInfo, HttpServletRequest)} —
 *       record a single payment / refund against an existing bill.</li>
 * </ul>
 *
 * <p>Both throw {@link BillingValidationException} on input-validation
 * failures (the {@code BillingValidationException} → {@code
 * billingValidationError.jsp} path is wired via the package-level Struts
 * {@code <global-exception-mappings>}). Both return a Struts result string
 * that the calling action returns directly to the framework.</p>
 *
 * <p>This class deliberately does NOT enforce security — gates do that
 * in the action layer where {@link io.github.carlos_emr.carlos.managers
 * .SecurityInfoManager} is available. The service trusts that callers
 * have already verified privilege.</p>
 *
 * <p><strong>Transactional boundary:</strong> the class is annotated
 * {@code @Transactional} (see below), so {@link #updateInvoice} and the
 * {@link #addThirdPartyPayment} flow run inside a Spring-managed
 * transaction. {@link BillingValidationException} thrown from the parse
 * step rolls back any in-flight mutations cleanly. Manual
 * instantiation via {@code new} bypasses the proxy; always inject this
 * service through Spring.</p>
 *
 * @since 2026-04-25
 */
@org.springframework.stereotype.Service
@org.springframework.transaction.annotation.Transactional
public class BillingCorrectionService {

    private static final String PROVIDER_NO_PARAMETER = "provider_no";

    /** A posted service code that may be shown on the refusal page; anything else is not named. */
    private static final Pattern REFUSABLE_CODE = Pattern.compile("[A-Za-z0-9_]{1,10}");

    // Number of editable slots follows billingONCorrection.jsp: all active items, padded to six.
    private static final int MIN_CORRECTION_ROWS = 6;
    private static final Pattern SERVICE_ROW_FIELD = Pattern.compile(
            "(xml_service_code|xml_billing_unit|xml_billing_amount|servicecode|billingunit|billingamount|itemStatus)(.*)",
            Pattern.DOTALL);

    private final BillingONPaymentDao bPaymentDao;
    private final BillingONCHeader1Dao bCh1Dao;
    private final BillingONExtDao billExtDao;
    private final BillingPaymentTypeDao billingPaymentTypeDao;
    private final BillingONRepoDao billRepoDao;
    private final ProviderDao providerDao;
    private final BillingServiceDao billingServiceDao;
    private final BillingCorrectionAccessService correctionAccess;

    /**
     * Constructor-injection ctor used by Spring. Public so Struts2's
     * {@code SpringObjectFactory} (and {@code SpringUtils.getBean})
     * can resolve and instantiate the bean.
     */
    public BillingCorrectionService(BillingONPaymentDao bPaymentDao,
                             BillingONCHeader1Dao bCh1Dao,
                             BillingONExtDao billExtDao,
                             BillingPaymentTypeDao billingPaymentTypeDao,
                             BillingONRepoDao billRepoDao,
                             ProviderDao providerDao,
                             BillingServiceDao billingServiceDao, BillingCorrectionAccessService correctionAccess) {
        this.correctionAccess = correctionAccess;
        this.bPaymentDao = bPaymentDao;
        this.bCh1Dao = bCh1Dao;
        this.billExtDao = billExtDao;
        this.billingPaymentTypeDao = billingPaymentTypeDao;
        this.billRepoDao = billRepoDao;
        this.providerDao = providerDao;
        this.billingServiceDao = billingServiceDao;
    }

    /**
     * Records a single 3rd-party payment or refund against an existing
     * bill. Validates {@code billing_no}, {@code amtPaid}, {@code payMethod},
     * and {@code payType} request parameters; throws
     * {@link BillingValidationException} on any rejection.
     *
     * @return Struts result string ({@code "success"})
     */
    public String addThirdPartyPayment(LoggedInInfo loggedInInfo, HttpServletRequest request) {
        String providerNo = loggedInInfo.getLoggedInProviderNo();

        // Validate billing_no first — every other validation below assumes
        // a real BillingONCHeader1 row.
        String invoiceNo = request.getParameter("billing_no");
        Integer invoiceId;
        try {
            invoiceId = Integer.valueOf(invoiceNo);
        } catch (NumberFormatException nfe) {
            MiscUtils.getLogger().error("3rd party payment: invalid billing_no '{}'", // NOSONAR javasecurity:S5145 - sanitized with LogSafe
                    LogSafe.sanitize(invoiceNo));
            throw new BillingValidationException(
                    "3rd party payment rejected: invalid billing_no ["
                    + LogSafe.sanitizeForDisplay(invoiceNo) + "]", nfe);
        }
        BillingONCHeader1 bCh1 = bCh1Dao.findForUpdate(invoiceId);
        if (bCh1 == null) {
            MiscUtils.getLogger().error("3rd party payment: billing_no '{}' not found", // NOSONAR javasecurity:S5145 - sanitized with LogSafe
                    LogSafe.sanitize(invoiceNo));
            throw new BillingValidationException(
                    "3rd party payment rejected: bill not found ["
                    + LogSafe.sanitizeForDisplay(invoiceNo) + "]");
        }

        // Validate pay amount. amtPaid may be null (param missing) or empty;
        // both throw distinct exceptions from new BigDecimal(...) — NPE for
        // null, NumberFormatException for empty/non-numeric. Without the
        // explicit null/empty check the NPE path produced an uncaught 500.
        correctionAccess.require(loggedInInfo, bCh1, bCh1.getProviderNo(), bCh1.getClinic());
        String amtPaid = request.getParameter("amtPaid");
        if (amtPaid == null || amtPaid.isEmpty()) {
            MiscUtils.getLogger().error(
                    "3rd party payment: amtPaid is missing for bill {}", invoiceId);
            throw new BillingValidationException(
                    "3rd party payment rejected: amount is missing");
        }
        BigDecimal paidAmt;
        try {
            paidAmt = new BigDecimal(amtPaid);
        } catch (NumberFormatException e) {
            MiscUtils.getLogger().error( // NOSONAR javasecurity:S5145 - sanitized with LogSafe
                    "3rd party payment: amtPaid '{}' is not a valid number for bill {}",
                    LogSafe.sanitize(amtPaid), invoiceId, e);
            throw new BillingValidationException(
                    "3rd party payment rejected: amount ["
                    + LogSafe.sanitizeForDisplay(amtPaid) + "] is not a valid number", e);
        }

        // Validate pay method
        String payMethod = request.getParameter("payMethod");
        BillingPaymentType paymentType = billingPaymentTypeDao.find(payMethod);
        if (paymentType == null) {
            MiscUtils.getLogger().error( // NOSONAR javasecurity:S5145 - sanitized with LogSafe
                    "3rd party payment: payMethod '{}' not in billing_payment_type for bill {}",
                    LogSafe.sanitize(payMethod), invoiceId);
            throw new BillingValidationException(
                    "3rd party payment rejected: pay-method ["
                    + LogSafe.sanitizeForDisplay(payMethod) + "] is not configured");
        }

        // Validate pay type
        String payType = request.getParameter("payType");
        if (payType == null
                || (!payType.equals("P") /* Payment */
                        && !payType.equals("R") /* Refund */)) {
            MiscUtils.getLogger().error( // NOSONAR javasecurity:S5145 - sanitized with LogSafe
                    "3rd party payment: payType '{}' invalid for bill {} (must be P or R)",
                    LogSafe.sanitize(payType), invoiceId);
            throw new BillingValidationException(
                    "3rd party payment rejected: pay-type ["
                    + LogSafe.sanitizeForDisplay(payType) + "] must be P (payment) or R (refund)");
        }

        createPaymentAndMergeHeader(bCh1, request.getLocale(), payType, paidAmt, payMethod, providerNo);
        return "success";
    }

    /**
     * Mutates an invoice header and its items based on the form post.
     * Returns:
     * <ul>
     *   <li>{@code "loadOnly"} — GET-load (no {@code xml_billing_no} posted),
     *       caller renders the form view</li>
     *   <li>{@code "submitClose"} — successful save, default close behaviour</li>
     *   <li>{@code "closeReload"} — Save&amp;Correct Another submitted</li>
     *   <li>{@code "adminReload"} — admin-flow reload</li>
     *   <li>throws {@link BillingValidationException} on header-update or
     *       item-fee-parse failure, a blank service date on a changed header, or a
     *       service row that no longer matches the bill's lines — Spring's {@code @Transactional} proxy
     *       rolls back any dirty-flushed mutations the method made before
     *       the throw, leaving the persistent state untouched. Returning a
     *       failure string would commit those partial mutations.</li>
     *   <li>throws {@link BillingCorrectionRefusedException} (rolled back the same way) when the
     *       posted {@code correctionVersion} is not the bill's current
     *       {@link BillingOnCorrectionVersion} (the bill changed after the page was rendered), when a
     *       settle finds the payments already above the corrected total, or when a line's amount
     *       is not a number or is left blank for a code with no current fee in the schedule; the
     *       action shows it on {@code billingCorrectionRefused.jsp}.</li>
     * </ul>
     */
    public String updateInvoice(LoggedInInfo loggedInInfo, HttpServletRequest request) {
        String rawBillingNo = request.getParameter("xml_billing_no");
        if (rawBillingNo == null || rawBillingNo.isEmpty()) {
            return "loadOnly";
        }
        Integer billingNo;
        try {
            billingNo = Integer.parseInt(rawBillingNo);
        } catch (NumberFormatException e) {
            MiscUtils.getLogger().error("updateInvoice: invalid xml_billing_no '{}'", // NOSONAR javasecurity:S5145 - sanitized with LogSafe
                    LogSafe.sanitize(rawBillingNo), e);
            throw new BillingValidationException(
                    "Bill change rejected: invalid bill identifier ("
                    + LogSafe.sanitizeForDisplay(rawBillingNo) + ")", e);
        }
        // Serialize status transitions with other payment writers so repeated
        // settlement submissions cannot collect the same balance twice. Fetch
        // items after taking the lock: the entity rejects unloaded collections.
        BillingONCHeader1 bCh1 = bCh1Dao.findForUpdate(billingNo);
        if (bCh1 != null) {
            correctionAccess.require(loggedInInfo, bCh1, request.getParameter(PROVIDER_NO_PARAMETER),
                    request.getParameter("site"));
            bCh1 = bCh1Dao.findWithItems(billingNo);
        }
        if (bCh1 == null) {
            MiscUtils.getLogger().error("updateInvoice: bill {} not found", // NOSONAR javasecurity:S5145 - sanitized with LogSafe
                    LogSafe.sanitize(rawBillingNo));
            throw new BillingValidationException(
                    "Bill change rejected: bill ("
                    + LogSafe.sanitizeForDisplay(rawBillingNo) + ") not found");
        }
        // Only a form rendered from this version may update the locked invoice.
        String postedVersion = request.getParameter("correctionVersion");
        if (postedVersion == null || postedVersion.isBlank()
                || !postedVersion.equals(BillingOnCorrectionVersion.of(bCh1, billExtDao.getBillTo(bCh1),
                        billExtDao.getDueDate(bCh1), billExtDao.getUseBillTo(bCh1)))) {
            throw new BillingCorrectionRefusedException(Reason.STALE, null);
        }

        String oldStatus = bCh1.getStatus();
        // Read, price and pair the posted lines before anything is written, so a refused line
        // leaves no header change and no audit-trail row behind.
        LineCorrection lines = readLineCorrection(request, bCh1);
        if (!updateBillingONCHeader1(bCh1, loggedInInfo, request)) {
            // Throw rather than return "failure": the class is @Transactional
            // and Spring only rolls back on exceptions. A return string would
            // commit any dirty-flushed item mutations made before this point.
            throw newHeaderUpdateRejected(rawBillingNo);
        }

        if (lines != null) {
            applyLineCorrection(bCh1, lines, request.getLocale());
            // Recompute the header total from its own active items; refuse
            // the save if any fee fails to parse. The arithmetic lives on
            // the entity (rich-domain query) since it reads only the
            // entity's own state.
            java.util.Optional<java.math.BigDecimal> newTotal = bCh1.recomputeTotalFromItems();
            if (newTotal.isEmpty()) {
                // Same rationale as the header-update throw above: returning
                // "failure" here would commit the dirty-flushed item edits
                // (delete flags, fee changes, new items added) while leaving
                // the header total stale — an inconsistent persistent state.
                throw newItemFeeUnparseable();
            }
            java.math.BigDecimal current = bCh1.getTotal();
            if (current == null || current.compareTo(newTotal.get()) != 0) {
                bCh1.setTotal(newTotal.get());
            }
        }

        // Paired and new lines now carry the form's O/S status. Compute the total first, then
        // hide them from ordinary readers. Individually removed lines are already D and stay so.
        if (bCh1.isDeleted()) {
            bCh1.getBillingItems().forEach(BillingONItem::deleteWithBill);
        }
        bCh1Dao.merge(bCh1);

        // A bill settled by this save is settled for its corrected total, so both settlements run
        // after the items are repriced and the total recomputed above: a Ministry invoice records
        // its own payment row, any other invoice collects its outstanding third-party balance.
        String payProgram = bCh1.getPayProgram();
        if (bCh1.isSettled() && !BillingONCHeader1.SETTLED.equals(oldStatus)
                && ("HCP".equals(payProgram) || "RMB".equals(payProgram) || "WCB".equals(payProgram))) {
            recordMinistrySettlement(bCh1, loggedInInfo.getLoggedInProviderNo());
        } else if (bCh1.isSettled() && !BillingONCHeader1.SETTLED.equals(oldStatus)) {
            settleThirdPartyBalance(bCh1, request.getLocale(), loggedInInfo.getLoggedInProviderNo());
        }

        // Update Bill To if changed.
        if (request.getParameter("billTo") != null) {
            BillingONExt billExt = billExtDao.getBillTo(bCh1);
            if (billExt != null) {
                billExt.setValue(request.getParameter("billTo"));
                billExtDao.merge(billExt);
            } else {
                billExt = new BillingONExt();
                billExt.setBillingNo(bCh1.getId());
                billExt.setDateTime(new Date());
                billExt.setDemographicNo(bCh1.getDemographicNo());
                billExt.setKeyVal("billTo");
                billExt.setPaymentId(Integer.valueOf(0));
                billExt.setStatus('1');
                billExt.setValue(request.getParameter("billTo"));
                billExtDao.persist(billExt);
            }
        }

        // Update Due Date if changed.
        if (request.getParameter("invoiceDueDate") != null) {
            BillingONExt billExt = billExtDao.getDueDate(bCh1);
            if (billExt != null) {
                billExt.setValue(request.getParameter("invoiceDueDate"));
                billExtDao.merge(billExt);
            } else {
                billExt = new BillingONExt();
                billExt.setBillingNo(bCh1.getId());
                billExt.setDateTime(new Date());
                billExt.setDemographicNo(bCh1.getDemographicNo());
                billExt.setKeyVal("dueDate");
                billExt.setPaymentId(Integer.valueOf(0));
                billExt.setStatus('1');
                billExt.setValue(request.getParameter("invoiceDueDate"));
                billExtDao.persist(billExt);
            }
        }

        // Update Use Bill To for Reprint if changed
        BillingONExt billExt = billExtDao.getUseBillTo(bCh1);
        if (billExt != null) {
            if (request.getParameter("overrideUseDemoContact") != null) {
                billExt.setValue(request.getParameter("overrideUseDemoContact"));
                billExt.setStatus('1');
                billExtDao.merge(billExt);
            } else {
                billExt.setStatus('0');
                billExtDao.merge(billExt);
            }
        } else if (request.getParameter("overrideUseDemoContact") != null) {
            billExt = new BillingONExt();
            billExt.setBillingNo(bCh1.getId());
            billExt.setDateTime(new Date());
            billExt.setDemographicNo(bCh1.getDemographicNo());
            billExt.setKeyVal("useBillTo");
            billExt.setPaymentId(Integer.valueOf(0));
            billExt.setValue(request.getParameter("overrideUseDemoContact"));
            billExt.setStatus('1');
            billExtDao.persist(billExt);
        }

        if ("Save&Correct Another".equals(request.getParameter("submit"))) {
            return "closeReload";
        } else if (request.getParameter("adminSubmit") != null) {
            return "adminReload";
        } else {
            return "submitClose";
        }
    }

    /**
     * Applies header-level changes to bCh1 (status, payProgram, dates,
     * provider, etc.) and writes an audit-trail snapshot to BillingONRepo
     * before mutating. Returns {@code false} if the helper detects a
     * non-fatal situation that should route the caller to the legacy
     * {@code "failure"} result; throws {@link BillingValidationException}
     * for input-validation failures.
     */
    static String defaultPaymentType(List<BillingPaymentType> types) {
        if (types == null || types.isEmpty() || types.getFirst() == null || types.getFirst().getId() == null) {
            throw new BillingValidationException("No payment type is configured for third-party billing");
        }
        return String.valueOf(types.getFirst().getId());
    }

    private boolean updateBillingONCHeader1(BillingONCHeader1 bCh1, LoggedInInfo loggedInInfo, HttpServletRequest request) {
        String providerNo = loggedInInfo.getLoggedInProviderNo();
        Locale locale = request.getLocale();

        String status = requireParam(request, "status").substring(0, 1);

        String payProgram = "";
        if (status.equals("N"))
            payProgram = "NOT";
        else
            payProgram = request.getParameter("payProgram");

        boolean nowMohPayProgram = ("HCP".equals(payProgram) || "RMB".equals(payProgram) || "WCB".equals(payProgram));
        boolean was3rdPartyPayProgram = "thirdParty".equals(request.getParameter("oldStatus"));

        if (hasInvoiceChanged(bCh1, request)) {
            // Parse input dates BEFORE writing the audit-trail row so a BVE
            // on bad input leaves no orphan repo entry.
            Date billingDate;
            try {
                billingDate = DateUtils.parseDate(request.getParameter("xml_appointment_date"), locale);
            } catch (java.text.ParseException e) {
                String rawAppt = request.getParameter("xml_appointment_date");
                MiscUtils.getLogger().error("Invalid billing date: {}", LogSafe.sanitize(rawAppt), e); // NOSONAR javasecurity:S5145 - sanitized with LogSafe
                throw new BillingValidationException(
                        "Bill correction rejected: appointment date ["
                        + LogSafe.sanitizeForDisplay(rawAppt)
                        + "] is not in a recognised format", e);
            }
            if (billingDate == null) {
                // A changed header stores the posted date, and a bill cannot be saved without one.
                throw new BillingValidationException(
                        "Bill correction rejected: the service date is blank; enter the service date and save again.");
            }

            Date visitDate;
            try {
                visitDate = DateUtils.parseDate(request.getParameter("xml_vdate"), locale);
            } catch (java.text.ParseException e) {
                String rawVisit = request.getParameter("xml_vdate");
                MiscUtils.getLogger().error("Invalid visit date: {}", LogSafe.sanitize(rawVisit), e); // NOSONAR javasecurity:S5145 - sanitized with LogSafe
                throw new BillingValidationException(
                        "Bill correction rejected: visit date ["
                        + LogSafe.sanitizeForDisplay(rawVisit)
                        + "] is not in a recognised format", e);
            }

            // The OHIP and RMA numbers belong to the provider the bill is saved under. Looked up
            // before the audit-trail row for the same reason as the dates above.
            Provider billingProvider = providerDao.getProvider(request.getParameter(PROVIDER_NO_PARAMETER));
            if (billingProvider == null) {
                throw new BillingValidationException(
                        "Billing correction rejected: provider not found [provider_no="
                                + LogSafe.sanitize(request.getParameter(PROVIDER_NO_PARAMETER)) + "]");
            }

            // Audit-trail snapshot of the BEFORE state.
            billRepoDao.createBillingONCHeader1Entry(bCh1, locale);

            String manualReview = "";
            if (request.getParameter("m_review") != null) {
                manualReview = "Y";
            }

            bCh1.setStatusStrict(status);

            if (!(was3rdPartyPayProgram || nowMohPayProgram)) {
                // From Ministry-of-Health → 3rd-party: default payee to first.
                List<BillingPaymentType> paymentTypes = billingPaymentTypeDao.findAll();
                bCh1.setPayee(defaultPaymentType(paymentTypes));
            } else if (was3rdPartyPayProgram && nowMohPayProgram) {
                // From 3rd-party → MOH: default payee to "P".
                bCh1.setPayee(BillingOnConstants.CLAIMHEADER1_PAYEE);
            }

            bCh1.setPayProgram(payProgram);
            bCh1.setRefNum(request.getParameter("rdohip"));
            bCh1.setVisitType(request.getParameter("visittype"));
            bCh1.setFaciltyNum(request.getParameter("clinic_ref_code"));
            bCh1.setManReview(manualReview);
            bCh1.setBillingDate(billingDate);
            // visitDate may be null when xml_vdate was blank (outpatient bills
            // legitimately have no admission date). DateUtils.parseDate("")
            // returns null rather than throwing, so the parse-or-throw branch
            // above does not fire for empty input. The setter accepts null
            // and stores it as the empty admission_date sentinel.
            bCh1.setAdmissionDate(visitDate);
            bCh1.setProviderNo(request.getParameter(PROVIDER_NO_PARAMETER));
            bCh1.setComment(request.getParameter("comment"));
            bCh1.setProviderOhipNo(billingProvider.getOhipNo());
            bCh1.setProviderRmaNo(billingProvider.getRmaNo());
            bCh1.setCreator(providerNo);
            bCh1.setClinic(request.getParameter("site"));
            bCh1.setProvince(request.getParameter("hc_type"));
            bCh1.setLocation(request.getParameter("xml_slicode"));
        }

        if (was3rdPartyPayProgram && nowMohPayProgram) {
            // Status changed 3rd-party → MOH AND there are 3rd-party payments
            // already received → refund the difference.
            // Payments less refunds, counting OSCAR 19 correction-page payments (see BillingPaymentLedger).
            BigDecimal reversedFunds = paymentLedger(bCh1).netPaid();
            int doReverse = reversedFunds.compareTo(new BigDecimal("0.00"));

            if (doReverse < 0) {
                MiscUtils.getLogger().warn(
                        "updateBillingONCHeader1: amount owing on bill {} is negative ({}); cannot return payment to third party. Likely concurrent payment write.",
                        bCh1.getId(), reversedFunds);
                throw new BillingValidationException(
                        "Bill " + bCh1.getId()
                        + " could not be updated — a concurrent payment landed while you were editing. "
                        + "Refresh the bill and retry.");
            }

            if (doReverse > 0) {
                createPaymentAndMergeHeader(bCh1, locale, BillingONPayment.REFUND, reversedFunds, "", providerNo);
            }
        }

        return true;
    }

    /** The invoice's payments, read as {@link BillingPaymentLedger} reads them. */
    private BillingPaymentLedger paymentLedger(BillingONCHeader1 bCh1) {
        return BillingPaymentLedger.of(bCh1, bPaymentDao.find3rdPartyPaymentsByBillingNoWithExtItems(bCh1.getId()));
    }

    private void recordMinistrySettlement(BillingONCHeader1 bill, String providerNo) {
        requireInvoiceBalance(bill);
        BigDecimal outstanding = bill.getTotal().subtract(bill.getPaid());
        if (outstanding.signum() < 0) {
            throw paidExceedsTotal(bill);
        }
        if (outstanding.signum() == 0) {
            return;
        }
        BillingONPayment payment = new BillingONPayment();
        payment.setBillingNo(bill.getId());
        payment.setBillingOnCheader1(bill);
        payment.setPaymentDate(new Date());
        payment.setCreator(providerNo);
        // The status shortcut does not specify a cash/debit/other payment method.
        payment.setPaymentTypeId(0);
        payment.setTotal_payment(outstanding);
        bPaymentDao.persist(payment);
        bill.setPaid(bill.getPaid().add(outstanding));
        // Reprint reads the invoice payment extension rather than header.paid.
        billExtDao.setExtItem(bill.getId(), bill.getDemographicNo(), BillingONExtDao.KEY_PAYMENT,
                bill.getPaid().toPlainString(), payment.getPaymentDate(), '1');
    }

    /**
     * Collects what is still owing on a third-party invoice this save settled, as one payment.
     *
     * <p>Runs after the items are repriced, so the outstanding amount is the corrected total less
     * the payments already recorded (counting OSCAR 19 correction-page payments, see
     * {@link BillingPaymentLedger}). The header row lock taken by {@link #updateInvoice} keeps a
     * competing settle from collecting it twice.</p>
     *
     * @throws BillingValidationException when the invoice's total or paid amount is missing, as the
     *         Ministry settle refuses it; the transaction rolls back
     * @throws BillingCorrectionRefusedException {@link BillingCorrectionRefusedException.Reason#PAID_EXCEEDS_TOTAL}
     *         when the payments already exceed the corrected total; the transaction rolls back
     */
    private void settleThirdPartyBalance(BillingONCHeader1 bCh1, Locale locale, String providerNo) {
        // Legacy rows can hold NULL here: the subtraction below and createPayment's running paid
        // total would otherwise fail with a NullPointerException, shown to the user as a 500.
        requireInvoiceBalance(bCh1);
        BigDecimal outstanding = paymentLedger(bCh1).balance(bCh1.getTotal());
        if (outstanding.signum() < 0) {
            throw paidExceedsTotal(bCh1);
        }
        if (outstanding.signum() > 0) {
            createPaymentAndMergeHeader(bCh1, locale, BillingONPayment.PAYMENT, outstanding, "", providerNo);
        }
    }

    /**
     * Refuses a settle on an invoice whose total or paid amount is missing: there is no balance to
     * collect. Both settle paths answer it with the same validation error page.
     */
    private static void requireInvoiceBalance(BillingONCHeader1 bill) {
        if (bill.getTotal() == null || bill.getPaid() == null) {
            throw new BillingValidationException("Bill could not be settled: missing invoice balance; refresh and retry.");
        }
    }

    /**
     * The refusal for a settle that finds more paid than the invoice's total. Settling cannot
     * collect a negative balance, and the refund belongs in the Payments window.
     */
    private static BillingCorrectionRefusedException paidExceedsTotal(BillingONCHeader1 bill) {
        MiscUtils.getLogger().warn( // NOSONAR javasecurity:S5145 - sanitized with LogSafe
                "Bill correction refused: payments on bill {} exceed its corrected total; nothing saved",
                LogSafe.sanitize(String.valueOf(bill.getId())));
        return new BillingCorrectionRefusedException(BillingCorrectionRefusedException.Reason.PAID_EXCEEDS_TOTAL, null);
    }

    /**
     * Records a payment or refund on the invoice, then brings the invoice's running-total
     * extension rows up to date.
     *
     * <p>The invoice's account values are its {@linkplain BillingONExtDao#ACCOUNT_KEYS account
     * key} rows: {@code payment} holds the paid total (the header's {@code paid}),
     * {@code refund} the refunds, {@code payMethod} the last method and {@code payDate} the date
     * of the last payment or refund, which Billing History shows as the settle date.
     * {@code setExtItem} updates the invoice-level row, adding one beside the rows linked to the
     * creation payment the first time, as the payments window's
     * {@code BillingThirdPartyService.updateKeyValue} does; reprint, the
     * payments window, payment deletion and Billing History read that row back.</p>
     */
    private void createPaymentAndMergeHeader(BillingONCHeader1 bCh1, Locale locale, String payType,
            BigDecimal paidAmt, String payMethod, String providerNo) {
        // Read before createPayment moves the header's paid (see BillingOnRefundTotalResolver).
        BigDecimal refundsBefore = BillingONPayment.REFUND.equals(payType)
                ? BillingOnRefundTotalResolver.resolve(bCh1.getId(), bCh1, billExtDao, bPaymentDao)
                : null;
        bPaymentDao.createPayment(bCh1, locale, payType, paidAmt, payMethod, providerNo);
        bCh1Dao.merge(bCh1);

        Date now = new Date();
        billExtDao.setExtItem(bCh1.getId(), bCh1.getDemographicNo(), BillingONExtDao.KEY_PAYMENT,
                bCh1.getPaid().toPlainString(), now, '1');
        billExtDao.setExtItem(bCh1.getId(), bCh1.getDemographicNo(), BillingONExtDao.KEY_PAY_DATE,
                DateUtils.formatDateTime(now, locale), now, '1');
        if (refundsBefore != null) {
            BigDecimal refunds = refundsBefore.add(paidAmt);
            billExtDao.setExtItem(bCh1.getId(), bCh1.getDemographicNo(), BillingONExtDao.KEY_REFUND,
                    refunds.toPlainString(), now, '1');
        }
        if (payMethod != null && !payMethod.isBlank()) {
            billExtDao.setExtItem(bCh1.getId(), bCh1.getDemographicNo(), BillingONExtDao.KEY_PAY_METHOD,
                    payMethod, now, '1');
        }
    }

    /**
     * A posted service row: the line built from the row's edited values, the stored line the row
     * was rendered from ({@code null} for a row added on the page), and whether its fee was priced
     * here from the schedule for the posted units.
     */
    private record PostedRow(BillingONItem item, BillingONItem stored, boolean pricedFromSchedule) {
    }

    /** The posted lines of a correction, read and checked before anything is written. */
    private record LineCorrection(Date serviceDate, List<PostedRow> rows, List<BillingONItem> removed) {
    }

    /**
     * Reads the posted service rows, prices them and pairs each with the stored line it was
     * rendered from. Writes nothing: every refusal happens here, before the header is touched.
     *
     * <p>Each row of the correction page posts the values it was rendered with
     * ({@code xml_service_code}, {@code xml_billing_unit} and {@code xml_billing_amount}, numbered
     * from 1) beside the edited ones ({@code servicecode}, {@code billingunit} and
     * {@code billingamount}, numbered from 0). A row is paired with the first unpaired active line,
     * in id order (the order the page renders them), whose stored code, units and amount equal the
     * row's rendered values, so an edit lands on the line it was made to even when several lines
     * share a code (#7154 A6). Individually removed lines are never paired. A row with no
     * rendered values was added on the page and becomes a new line. A row whose rendered values
     * match no remaining line comes from a page that is out of date, and the save is refused rather
     * than guess which line it meant. A row whose code was changed is a new line, and the line it
     * was rendered from is soft-deleted, as is an active line whose row was explicitly
     * cleared. Incomplete row controls are refused.</p>
     *
     * @throws BillingCorrectionRefusedException when a row's amount is not a number, or is blank
     *         and its code has no current fee in the schedule
     * @throws BillingValidationException when the posted service date cannot be parsed, a blank
     *         amount must be priced without a service date, or a row no longer matches the bill
     */
    private LineCorrection readLineCorrection(HttpServletRequest request, BillingONCHeader1 bCh1) {
        List<BillingONItem> active = bCh1.correctionItems();
        int slots = active.isEmpty() ? 0 : Math.max(MIN_CORRECTION_ROWS, active.size());
        validateServiceRowFields(request, slots);
        if (bCh1.getBillingItems().isEmpty()) {
            return null;
        }
        // The single diagnosis input displays the last active line. Only an explicit change
        // to that value applies to all lines. Compare against the same ordered items as the JSP.
        String displayedDx = active.isEmpty() ? "" : nullToEmpty(active.getLast().getDx());
        String postedDx = request.getParameter("xml_diagnostic_detail");
        String dx = postedDx == null ? displayedDx : postedDx.trim();
        if (dx.length() > 4) {
            throw new BillingValidationException("Bill correction rejected: diagnosis exceeds four characters.");
        }
        boolean diagnosisChanged = !dx.equals(displayedDx.trim());

        String serviceDateStr = request.getParameter("xml_appointment_date");
        // A blank date parses to null: a bill with no billing date (an OSCAR 19 row) posts one.
        // Typed amounts are saved without a date; a blank amount needs one to be priced.
        Date serviceDate;
        try {
            serviceDate = DateUtils.parseDate(serviceDateStr, request.getLocale());
        } catch (java.text.ParseException e) {
            MiscUtils.getLogger().error( // NOSONAR javasecurity:S5145 - sanitized with LogSafe
                    "Bill item save: unparseable xml_appointment_date={}; aborting",
                    LogSafe.sanitize(serviceDateStr), e);
            throw new BillingValidationException(
                    "Bill item save aborted: unparseable xml_appointment_date ["
                    + LogSafe.sanitizeForDisplay(serviceDateStr) + "]", e);
        }

        boolean ministry = !"N".equals(requireParam(request, "status").substring(0, 1))
                && request.getParameter("payProgram") != null
                && request.getParameter("payProgram").matches("HCP|RMB|WCB");
        Set<BillingONItem> paired = Collections.newSetFromMap(new IdentityHashMap<>());
        Set<BillingONItem> kept = Collections.newSetFromMap(new IdentityHashMap<>());
        List<PostedRow> rows = new ArrayList<>();
        for (int i = 0; i < slots; i++) {
            // Pair every rendered row, cleared ones included, so pairing follows the page's order.
            BillingONItem stored = renderedLine(request, i, active, paired);
            String serviceCodeId = request.getParameter("servicecode" + i);
            String unit = request.getParameter("billingunit" + i);
            String fee = request.getParameter("billingamount" + i);
            boolean hasEdits = serviceCodeId != null || unit != null || fee != null
                    || request.getParameter("itemStatus" + i) != null;
            // Omitted amount has always requested schedule pricing for a new or changed code.
            boolean newCode = serviceCodeId != null && !serviceCodeId.isEmpty()
                    && (stored == null || !serviceCodeId.trim().equals(nullToEmpty(stored.getServiceCode()).trim()));
            if ((stored != null || hasEdits) && (serviceCodeId == null || unit == null || (fee == null && !newCode))) {
                throw incompleteRow(i);
            }
            if (serviceCodeId == null || serviceCodeId.isEmpty()) {
                continue;
            }
            if (newCode) {
                // The row's code was changed: that is a different service, not a correction of
                // this line. The row becomes a new line, priced as one, and the line it was
                // rendered from is soft-deleted (never repriced across codes).
                stored = null;
            }
            String itemStatus = "O";
            if (request.getParameter("itemStatus" + i) != null)
                itemStatus = "S";

            MiscUtils.getLogger().info("({}) Unit Amount:{}",
                    LogSafe.sanitize(serviceCodeId), LogSafe.sanitize(unit)); // NOSONAR javasecurity:S5145 — sanitized with LogSafe
            unit = unit.isBlank() ? "1" : unit.trim();
            // The legacy correction form and ser_num column allow five characters.
            // Preserve plain decimal quantities on existing third-party bills.
            boolean invalidUnits = ministry
                    ? !BillingReviewServiceParam.isMinistryServiceCount(unit)
                        && !preservesHistoricalMinistryLine(bCh1, stored, unit, fee)
                    : unit.length() > 5 || !unit.matches("-?\\d+(?:\\.\\d+)?");
            if (invalidUnits) {
                throw new BillingCorrectionRefusedException(Reason.INVALID_UNITS, Integer.toString(i + 1));
            }
            BigDecimal unitAmt = new BigDecimal(unit);

            fee = fee == null ? "" : fee.trim();
            boolean pricedHere = false;
            if (fee.isEmpty()) {
                // A blank amount is priced from the schedule for the service date. With no date
                // there is nothing to price against, so the operator is asked for one.
                if (serviceDate == null) {
                    throw new BillingValidationException("Bill correction rejected: service row " + (i + 1)
                            + " has no amount and the bill has no service date to price it from;"
                            + " enter the service date or type the amount.");
                }
                // A code the schedule does not know, or one that ended before the service date,
                // has no fee to take, so the correction is refused and the page names the code.
                BillingService bService = findCorrectionFee(serviceCodeId, serviceDate);
                if (bService == null || (bService.getTerminationDate() != null
                        && !bService.getTerminationDate().after(serviceDate))
                        || (!nullToEmpty(bService.getPercentage()).isBlank()
                        && FeeScheduleImportService.isPercentageCode(bService))) {
                    throw new BillingCorrectionRefusedException(Reason.ITEM_FEE_UNAVAILABLE,
                            refusableCode(serviceCodeId));
                }
                fee = parseCorrectionFee(nullToEmpty(bService.getValue()).trim(), serviceCodeId, ministry)
                        .multiply(unitAmt).setScale(2, RoundingMode.HALF_UP).toPlainString();
                pricedHere = true;
            } else {
                parseCorrectionFee(fee, serviceCodeId, ministry);
            }

            BillingONItem bItem = new BillingONItem();
            bItem.setServiceCode(serviceCodeId);
            bItem.setServiceCount(unit);
            bItem.setFee(fee);
            bItem.setServiceDate(serviceDate);
            bItem.setDx(stored != null && !diagnosisChanged ? stored.getDx() : dx);
            bItem.setStatusStrict(itemStatus);
            bItem.setCh1Id(bCh1.getId());
            bItem.setTranscId(bCh1.getTranscId());
            bItem.setRecId(BillingOnConstants.ITEM_REORDIDENTIFICATION);
            rows.add(new PostedRow(bItem, stored, pricedHere));
            if (stored != null) {
                kept.add(stored);
            }
        }
        List<BillingONItem> removed = active.stream().filter(stored -> !kept.contains(stored)).toList();
        return new LineCorrection(serviceDate, rows, removed);
    }

    /** A header edit may keep an existing Ministry line with legacy whole units. */
    private static boolean preservesHistoricalMinistryLine(BillingONCHeader1 bill, BillingONItem stored,
                                                           String units, String fee) {
        return stored != null && String.valueOf(bill.getPayProgram()).matches("HCP|RMB|WCB")
                && units.matches("[0-9]{1,5}") && units.equals(stored.getServiceCount())
                && Objects.equals(fee, stored.getFee());
    }

    private BillingService findCorrectionFee(String serviceCode, Date serviceDate) {
        boolean privateCode = serviceCode.startsWith("_");
        Comparator<BillingService> priority = Comparator
                .comparing((BillingService fee) -> fee.getRegion() != null)
                .thenComparing(BillingService::getBillingserviceDate)
                .thenComparing(BillingService::getId, Comparator.nullsFirst(Comparator.naturalOrder()));
        return billingServiceDao.findByServiceCodes(List.of(serviceCode)).stream()
                .filter(fee -> {
                    Date effective = fee.getBillingserviceDate();
                    String region = fee.getRegion();
                    return effective != null && !effective.after(serviceDate)
                            && (region == null || (!privateCode && BillingOnConstants.isOntarioRegion(region)));
                })
                .max(priority)
                .orElse(null);
    }

    private static BigDecimal parseCorrectionFee(String fee, String serviceCode, boolean ministry) {
        try {
            BigDecimal amount = new BigDecimal(fee);
            if (ministry && amount.signum() < 0) {
                throw new BillingCorrectionRefusedException(Reason.NEGATIVE_MINISTRY_FEE, refusableCode(serviceCode));
            }
            return amount;
        } catch (NumberFormatException e) {
            throw new BillingCorrectionRefusedException(Reason.ITEM_FEE_UNAVAILABLE, refusableCode(serviceCode));
        }
    }

    /** Reject controls outside the rendered range and ambiguous repeated values, before any mutation. */
    private static void validateServiceRowFields(HttpServletRequest request, int slots) {
        for (var entry : request.getParameterMap().entrySet()) {
            Matcher field = SERVICE_ROW_FIELD.matcher(entry.getKey());
            if (!field.matches()) {
                continue;
            }
            String suffix = field.group(2);
            int index;
            try {
                index = Integer.parseInt(suffix);
            } catch (NumberFormatException malformed) {
                throw new BillingCorrectionRefusedException(Reason.UNSUPPORTED_ROWS, null);
            }
            int first = field.group(1).startsWith("xml_") ? 1 : 0;
            if (!suffix.equals(Integer.toString(index)) || index < first || index - first >= slots
                    || entry.getValue().length != 1) {
                throw new BillingCorrectionRefusedException(Reason.UNSUPPORTED_ROWS, null);
            }
        }
    }

    private static BillingCorrectionRefusedException incompleteRow(int slot) {
        return new BillingCorrectionRefusedException(Reason.INCOMPLETE_ROW, Integer.toString(slot + 1));
    }

    /**
     * The active line service row {@code slot} was rendered from, taken from {@code active} in
     * order and marked paired; {@code null} when the row was rendered empty (a row added on the
     * page).
     *
     * @throws BillingCorrectionRefusedException when the row's rendered values match no unpaired line
     */
    private static BillingONItem renderedLine(HttpServletRequest request, int slot, List<BillingONItem> active,
                                              Set<BillingONItem> paired) {
        String renderedCode = request.getParameter("xml_service_code" + (slot + 1));
        String renderedUnits = request.getParameter("xml_billing_unit" + (slot + 1));
        String renderedFee = request.getParameter("xml_billing_amount" + (slot + 1));
        if (slot >= active.size()) {
            // The JSP posts three blank originals for a spare row. Older callers omit all three.
            if (!(renderedCode == null && renderedUnits == null && renderedFee == null)
                    && !("".equals(renderedCode) && "".equals(renderedUnits) && "".equals(renderedFee))) {
                throw incompleteRow(slot);
            }
            return null;
        }
        if ("".equals(renderedCode)) {
            // A legacy item already missing its code can be explicitly replaced. Its unchanged
            // blank code does not express an intent to remove the item.
            BillingONItem candidate = active.get(slot);
            String editedCode = request.getParameter("servicecode" + slot);
            String version = request.getParameter("correctionVersion");
            if (nullToEmpty(candidate.getServiceCode()).isEmpty() && editedCode != null && !editedCode.isBlank()
                    && version != null && !version.isBlank()
                    && Objects.equals(renderedUnits, nullToEmpty(candidate.getServiceCount()))
                    && Objects.equals(renderedFee, nullToEmpty(candidate.getFee())) && paired.add(candidate)) {
                return candidate;
            }
        }
        if (renderedCode == null || renderedCode.isEmpty()) {
            throw incompleteRow(slot);
        }
        if (renderedUnits == null || renderedFee == null) {
            // A narrow legacy caller omits both NULL originals. Only a current version, unique code
            // and complete edit identify that exact stored row without treating a missing value as blank.
            String version = request.getParameter("correctionVersion");
            BillingONItem candidate = active.get(slot);
            String editedUnits = request.getParameter("billingunit" + slot);
            if (renderedUnits == null && renderedFee == null && version != null && !version.isBlank()
                    && renderedCode.equals(candidate.getServiceCode())
                    && candidate.getServiceCount() == null && candidate.getFee() == null
                    && renderedCode.equals(request.getParameter("servicecode" + slot))
                    && editedUnits != null && editedUnits.matches("\\d+") && request.getParameter("billingamount" + slot) != null
                    && active.stream().filter(item -> renderedCode.equals(item.getServiceCode())).count() == 1
                    && paired.add(candidate)) {
                return candidate;
            }
            throw incompleteRow(slot);
        }
        for (BillingONItem stored : active) {
            if (!paired.contains(stored)
                    && renderedCode.equals(nullToEmpty(stored.getServiceCode()))
                    && renderedUnits.equals(nullToEmpty(stored.getServiceCount()))
                    && renderedFee.equals(nullToEmpty(stored.getFee()))) {
                paired.add(stored);
                return stored;
            }
        }
        // A complete original tuple can also be stale. Never apply its edits to a leftover line.
        throw incompleteRow(slot);
    }

    /**
     * Applies a {@link #readLineCorrection read} correction: each paired line takes its row's
     * values, each new row is appended, and each explicitly cleared or replaced line is soft-deleted. A
     * changed or deleted line's old values go to the audit trail first.
     */
    private void applyLineCorrection(BillingONCHeader1 bCh1, LineCorrection lines, Locale locale) {
        Date serviceDate = lines.serviceDate();
        for (PostedRow row : lines.rows()) {
            BillingONItem bItemCurrent = row.item();
            String dx = bItemCurrent.getDx();
            BillingONItem bItemExisting = row.stored();
            if (bItemExisting != null) {
                boolean wasSettled = BillingONItem.SETTLED.equals(bItemExisting.correctionStatus());
                boolean statusChanged = bItemExisting.isDeleted() != bCh1.isDeleted()
                        || wasSettled != BillingONItem.SETTLED.equals(bItemCurrent.getStatus());

                String fee = bItemCurrent.getFee();
                String unit = bItemCurrent.getServiceCount();

                // Null-safe: lines imported from OSCAR 19 can hold NULL units, fee, dx or date.
                boolean unitsChanged = !Objects.equals(bItemExisting.getServiceCount(), unit);
                if (unitsChanged
                        || !Objects.equals(bItemExisting.getFee(), fee)
                        || !Objects.equals(bItemExisting.getDx(), dx)
                        || differentDay(bItemExisting.getServiceDate(), serviceDate)
                        || statusChanged) {
                    billRepoDao.createBillingONItemEntry(bItemExisting, locale);
                }

                if (!row.pricedFromSchedule() && unitsChanged) {
                    fee = lineTotalForChangedUnits(bItemExisting.getFee(), bItemExisting.getServiceCount(), fee, unit);
                }

                bItemExisting.setServiceCount(unit);
                bItemExisting.setFee(fee);
                bItemExisting.setServiceDate(bItemCurrent.getServiceDate());
                bItemExisting.setDx(dx);
                bItemExisting.setStatusStrict(bItemCurrent.getStatus());
            } else {
                // New billing item — append.
                bCh1.addBillingItem(bItemCurrent);
            }
        }

        // Soft-delete every active line no posted row kept — the rows the user removed in the
        // form, and lines whose row now names another code. markDeleted() flips status, leaving
        // the row in place so a recovery rerun can resurrect it; its values before the deletion
        // go to the audit trail like any other line change.
        for (BillingONItem stored : lines.removed()) {
            billRepoDao.createBillingONItemEntry(stored, locale);
            stored.markDeleted();
        }
    }

    /**
     * The fee (line total) to store for an existing item whose unit count a correction changed.
     *
     * <p>A billing item's fee is its line total, the unit fee times the units, and the correction
     * page shows and posts back that stored total. When the posted amount is still the stored
     * total, the operator changed only the units: the unit fee is the stored total divided by the
     * stored units, and the new total is that times the new units (2 → 3 units of a $10.00 code:
     * $20.00 → $30.00). Multiplying the posted total by the new units instead would claim $60.00.
     * When the operator also typed a different amount, the typed amount is the new line total, as
     * the column shows totals, and is kept as typed. So is the posted amount when the stored one
     * cannot be divided by its units (not a number, or no units).</p>
     *
     * @param storedFee   the item's stored fee (line total)
     * @param storedUnits the item's stored unit count
     * @param postedFee   the amount posted for the item
     * @param newUnits    the validated unit count, possibly fractional for third-party bills
     * @return the line total to store
     */
    static String lineTotalForChangedUnits(String storedFee, String storedUnits, String postedFee, String newUnits) {
        if (storedFee == null || postedFee == null || storedUnits == null) {
            return postedFee;
        }
        BigDecimal stored;
        BigDecimal posted;
        BigDecimal oldUnits;
        try {
            stored = new BigDecimal(storedFee.trim());
            posted = new BigDecimal(postedFee.trim());
            oldUnits = new BigDecimal(storedUnits.trim());
        } catch (NumberFormatException _) {
            return postedFee;
        }
        if (posted.compareTo(stored) != 0 || oldUnits.signum() <= 0) {
            return postedFee;
        }
        // Round only the final total. Rounding a recurring unit price first can lose a cent
        // at the half-cent boundary (e.g. $10.01 for 6 units corrected to 3 units).
        return stored.multiply(new BigDecimal(newUnits)).divide(oldUnits, 2, RoundingMode.HALF_UP).toPlainString();
    }

    /**
     * Header-change detection. Compares the persisted bCh1 against the form
     * post field by field. Throws {@link BillingValidationException} if the
     * stored admission/billing date itself is unparseable (data corruption
     * — the operator needs to know rather than getting a phantom audit
     * entry from sentinel-string mismatches).
     */
    private boolean hasInvoiceChanged(BillingONCHeader1 bCh1, HttpServletRequest request) {
        Locale locale = request.getLocale();

        String admissionDateStr;
        String billingDateStr;
        try {
            admissionDateStr = DateUtils.formatDate(bCh1.getAdmissionDate(), locale);
            billingDateStr = DateUtils.formatDate(bCh1.getBillingDate(), locale);
        } catch (java.text.ParseException e) {
            MiscUtils.getLogger().error(
                    "Bill {} has unparseable admission/billing date; aborting change-detection to avoid phantom audit entry",
                    bCh1.getId(), e);
            throw new BillingValidationException(
                    "Bill " + bCh1.getId()
                            + " has unparseable admission/billing date; refusing to compare or persist", e);
        }

        String manualReview = request.getParameter("m_review") != null ? "Y" : "";
        String status = requireParam(request, "status").substring(0, 1);

        // Legacy rows can hold NULL where the page posts "": both read as blank.
        return differs(bCh1.getStatus(), status)
                || differs(bCh1.getPayProgram(), request.getParameter("payProgram"))
                || differs(bCh1.getRefNum(), request.getParameter("rdohip"))
                || differs(bCh1.getVisitType(), request.getParameter("visittype"))
                || differs(admissionDateStr, request.getParameter("xml_vdate"))
                || differs(bCh1.getFaciltyNum(), request.getParameter("clinic_ref_code"))
                || differs(bCh1.getManReview(), manualReview)
                || differs(billingDateStr, request.getParameter("xml_appointment_date"))
                || differs(bCh1.getComment(), request.getParameter("comment"))
                || differs(bCh1.getProviderNo(), request.getParameter(PROVIDER_NO_PARAMETER))
                || differs(bCh1.getLocation(), request.getParameter("xml_slicode"))
                || differs(bCh1.getClinic(), request.getParameter("site"))
                || differs(bCh1.getProvince(), request.getParameter("hc_type"));
    }

    /** Whether two service dates differ, either of which may be NULL (compared by instant). */
    private static boolean differentDay(Date stored, Date posted) {
        if (stored == null || posted == null) {
            return stored != posted;
        }
        return stored.compareTo(posted) != 0;
    }

    private static boolean differs(String stored, String posted) {
        return !Objects.equals(nullToEmpty(stored), nullToEmpty(posted));
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }

    /**
     * The posted service code as the refusal page may show it: a plain code is named, anything
     * else (markup, an over-long value) is not echoed back and the page names no code.
     *
     * @param code a posted, non-empty service code
     */
    private static String refusableCode(String code) {
        return REFUSABLE_CODE.matcher(code).matches() ? code : null;
    }

    private static BillingValidationException newHeaderUpdateRejected(String rawBillingNo) {
        // Log with sanitized id for audit; user message is plain to avoid
        // round-tripping unsanitized data through the rendered error page.
        MiscUtils.getLogger().error("updateInvoice header rejected for bill {}", // NOSONAR javasecurity:S5145 - sanitized with LogSafe
                LogSafe.sanitize(rawBillingNo));
        return new BillingValidationException(
                "Bill change rejected: header update failed; please refresh and retry.");
    }

    private static String requireParam(HttpServletRequest request, String name) {
        String value = request.getParameter(name);
        if (value == null || value.isEmpty()) {
            throw new BillingValidationException("Bill correction rejected: missing required field [" + name + "]");
        }
        return value;
    }

    private static BillingValidationException newItemFeeUnparseable() {
        return new BillingValidationException(
                "Bill change rejected: one or more item fees could not be parsed; refresh and retry.");
    }
}
