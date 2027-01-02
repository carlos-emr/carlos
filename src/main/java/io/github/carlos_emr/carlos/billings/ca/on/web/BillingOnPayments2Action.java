/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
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

import io.github.carlos_emr.carlos.billings.ca.on.service.BillingCorrectionAccessService;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import java.math.BigDecimal;
import java.text.NumberFormat;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.ResourceBundle;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.commn.dao.BillingONCHeader1Dao;
import io.github.carlos_emr.carlos.commn.dao.BillingONExtDao;
import io.github.carlos_emr.carlos.commn.dao.BillingONItemDao;
import io.github.carlos_emr.carlos.commn.dao.BillingONPaymentDao;
import io.github.carlos_emr.carlos.commn.dao.BillingOnItemPaymentDao;
import io.github.carlos_emr.carlos.commn.dao.BillingOnTransactionDao;
import io.github.carlos_emr.carlos.commn.dao.BillingPaymentTypeDao;
import io.github.carlos_emr.carlos.commn.model.BillingONCHeader1;
import io.github.carlos_emr.carlos.commn.model.BillingONItem;
import io.github.carlos_emr.carlos.commn.model.BillingONPayment;
import io.github.carlos_emr.carlos.commn.model.BillingOnItemPayment;
import io.github.carlos_emr.carlos.commn.model.BillingPaymentType;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import io.github.carlos_emr.carlos.billings.ca.on.BillingDates;
import io.github.carlos_emr.carlos.billings.ca.on.BillingPaymentLedger;
import io.github.carlos_emr.carlos.billings.ca.on.dto.BillingClaimItemDto;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingPaymentDeletionService;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingPaymentSaveService;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.BillingOnThirdPartyPaymentsViewModel;


import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
/**
 * Multi-method third-party payment manager: routes by {@code method=}
 * request parameter to {@code listPayments}, {@code savePayment},
 * {@code deletePayment}, {@code viewPayment}, or {@code viewPayment_ext}.
 * Strict-parses each item amount through
 * {@code BillingMoney} and rejects
 * the request as a JSON {@code {"ret":1,"reason":...}} body if any value
 * is malformed. Requires {@code _billing w}.
 *
 * <p>A save is accepted once per rendering of the payments window (issue #4225):
 * {@code listPayments} issues a {@link FormSubmissionGuard.Scope#BILLING_ON_PAYMENT}
 * token bound to the invoice, and {@code savePayment} claims it, so a double click, a
 * repeat after a lost response, or Save followed by Save &amp; settle on the same page
 * records the payment once. A repeat of a saved rendering is answered {@code {"ret":0}}
 * without writing; the window reloads after every answer, which issues a fresh token.</p>
 *
 * <p>Split candidate per the one-method-per-action convention; carved out
 * later because the JSP serializes a variable-width "items" list and the
 * single-method split needs a typed command first.</p>
 */
public class BillingOnPayments2Action extends ActionSupport {
    private SecurityInfoManager securityInfoManager;

    HttpServletRequest request = ServletActionContext.getRequest();
    HttpServletResponse response = ServletActionContext.getResponse();

    private static Logger logger = MiscUtils.getLogger();

    private BillingONItemDao billingONItemDao;
    private BillingONPaymentDao billingONPaymentDao;
    private BillingPaymentTypeDao billingPaymentTypeDao;
    private BillingONCHeader1Dao billingClaimDAO;
    private BillingONExtDao billingONExtDao;
    private BillingOnItemPaymentDao billingOnItemPaymentDao;
    private BillingOnTransactionDao billingOnTransactionDao;
    private BillingPaymentSaveService billingPaymentSaveService;
    private BillingPaymentDeletionService billingPaymentDeletionService;
    private final transient PlatformTransactionManager transactionManager;

    private static final ObjectMapper objectMapper = new ObjectMapper();

    public BillingOnPayments2Action() {
        this(
                SpringUtils.getBean(SecurityInfoManager.class),
                SpringUtils.getBean(BillingONItemDao.class),
                SpringUtils.getBean(BillingONPaymentDao.class),
                SpringUtils.getBean(BillingPaymentTypeDao.class),
                SpringUtils.getBean(BillingONCHeader1Dao.class),
                SpringUtils.getBean(BillingONExtDao.class),
                SpringUtils.getBean(BillingOnItemPaymentDao.class),
                SpringUtils.getBean(BillingOnTransactionDao.class),
                SpringUtils.getBean(BillingPaymentSaveService.class),
                SpringUtils.getBean(BillingPaymentDeletionService.class),
                SpringUtils.getBean(PlatformTransactionManager.class));
    }

    BillingOnPayments2Action(SecurityInfoManager securityInfoManager,
                             BillingONItemDao billingONItemDao,
                             BillingONPaymentDao billingONPaymentDao,
                             BillingPaymentTypeDao billingPaymentTypeDao,
                             BillingONCHeader1Dao billingClaimDAO,
                             BillingONExtDao billingONExtDao,
                             BillingOnItemPaymentDao billingOnItemPaymentDao,
                             BillingOnTransactionDao billingOnTransactionDao,
                             BillingPaymentSaveService billingPaymentSaveService,
                             BillingPaymentDeletionService billingPaymentDeletionService,
                             PlatformTransactionManager transactionManager) {
        this.securityInfoManager = securityInfoManager;
        this.billingONItemDao = billingONItemDao;
        this.billingONPaymentDao = billingONPaymentDao;
        this.billingPaymentTypeDao = billingPaymentTypeDao;
        this.billingClaimDAO = billingClaimDAO;
        this.billingONExtDao = billingONExtDao;
        this.billingOnItemPaymentDao = billingOnItemPaymentDao;
        this.billingOnTransactionDao = billingOnTransactionDao;
        this.billingPaymentSaveService = billingPaymentSaveService;
        this.billingPaymentDeletionService = billingPaymentDeletionService;
        this.transactionManager = transactionManager;
    }

    public String execute() throws Exception {
        requireBillingWritePrivilege();

        PaymentCommand command = PaymentCommand.from(request.getParameter("method"));
        if (command.requiresPost() && !BillingRequestGuards.requirePost(request, response)) {
            return NONE;
        }
        return switch (command) {
            case LIST -> listPayments();
            case SAVE -> savePayment();
            case DELETE -> deletePayment();
            case VIEW -> viewPayment();
            case VIEW_EXT -> viewPayment_ext();
        };
    }

    private enum PaymentCommand {
        LIST("listPayments", false),
        SAVE("savePayment", true),
        DELETE("deletePayment", true),
        VIEW("viewPayment", false),
        VIEW_EXT("viewPayment_ext", false);

        private final String method;
        private final boolean requiresPost;

        PaymentCommand(String method, boolean requiresPost) {
            this.method = method;
            this.requiresPost = requiresPost;
        }

        private boolean requiresPost() {
            return requiresPost;
        }

        private static PaymentCommand from(String method) {
            for (PaymentCommand command : values()) {
                if (command.method.equals(method)) {
                    return command;
                }
            }
            return LIST;
        }
    }

    private void requireClaim(BillingONCHeader1 header) {
        if (header == null) throw new SecurityException("Missing payment claim");
        SpringUtils.getBean(BillingCorrectionAccessService.class).require(
                LoggedInInfo.getLoggedInInfoFromSession(request), header, header.getProviderNo(), header.getClinic());
    }

    private void requirePaymentClaim(BillingONPayment payment) {
        if (payment == null) throw new SecurityException("Missing payment");
        Integer billingNo = payment.getBillingNo();
        if (billingNo == null && payment.getBillingONCheader1() != null) {
            billingNo = payment.getBillingONCheader1().getId();
        }
        if (billingNo == null) throw new SecurityException("Missing payment claim");
        requireClaim(billingClaimDAO.find(billingNo));
    }

    private void requireBillingWritePrivilege() {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_billing", "w", null)) {
            throw new SecurityException("missing required sec object (_billing)");
        }
    }

    public String listPayments() throws java.io.IOException {
        return listPayments(java.util.Collections.emptyList());
    }

    private String listPayments(List<String> errors) throws java.io.IOException {
        requireBillingWritePrivilege();

        // billingNo is required for the legitimate flow (caller passes it from
        // the parent invoice). A direct GET without the param previously NPE'd
        // here with NumberFormatException("Cannot parse null string"); 400 with
        // a clear message is the right response.
        String billingNoParam = request.getParameter("billingNo");
        Integer billingNo;
        try {
            billingNo = Integer.parseInt(billingNoParam);
        } catch (NumberFormatException e) {
            try {
                response.sendError(HttpServletResponse.SC_BAD_REQUEST,
                        "billingNo parameter is required");
            } catch (java.io.IOException ignore) {
                // Container is shutting down or response already committed.
            }
            return NONE;
        }

        BillingONCHeader1 cheader = billingClaimDAO.find(billingNo);
        if (cheader == null) {
            // Concurrent delete or otherwise-missing claim — surface a 404
            // so the popup can close cleanly. Letting cheader.getTotal()
            // NPE here would render a generic 500 instead.
            response.sendError(jakarta.servlet.http.HttpServletResponse.SC_NOT_FOUND,
                    "Billing record not found: " + billingNo);
            return NONE;
        }
        requireClaim(cheader);
        BigDecimal total = cheader.getTotal() == null ? BigDecimal.ZERO : cheader.getTotal();

        // The ledger counts payments OSCAR 19's correction page recorded with zero totals.
        BillingPaymentLedger ledger = BillingPaymentLedger.of(cheader,
                billingONPaymentDao.find3rdPartyPaymentsByBillingNoWithExtItems(billingNo));
        List<BillingPaymentLedger.Entry> paymentLists = ledger.entries();

        // Net of refunds: a refunded payment is owed again (#7154 C1).
        BigDecimal balance = ledger.balance(total);
        request.setAttribute("balance", balance);

        List<BillingONItem> items = billingONItemDao.getActiveBillingItemByCh1Id(billingNo);
        List<BillingClaimItemDto> itemDataList = new ArrayList<BillingClaimItemDto>();
        for (BillingONItem item : items) {
            List<BillingOnItemPayment> paymentList = billingOnItemPaymentDao.getAllByItemId(item.getId());
            BigDecimal payment = BigDecimal.ZERO;
            BigDecimal discount = BigDecimal.ZERO;
            BigDecimal refund = BigDecimal.ZERO;
            BigDecimal credit = BigDecimal.ZERO;
            for (BillingOnItemPayment payIter : paymentList) {
                payment = payment.add(payIter.getPaid());
                discount = discount.add(payIter.getDiscount());
                refund = refund.add(payIter.getRefund());
                credit = credit.add(payIter.getCredit());
            }

            BillingClaimItemDto itemData = new BillingClaimItemDto();
            itemData = itemData.withId(item.getId().toString());
            itemData = itemData.withServiceCode(item.getServiceCode());
            itemData = itemData.withFee(item.getFee());
            itemData = itemData.withPaid(payment.toString());
            itemData = itemData.withDiscount(discount.toString());
            itemData = itemData.withRefund(refund.toString());
            itemData = itemData.withCredit(credit.toString());

            itemDataList.add(itemData);
        }

        request.setAttribute("itemDataList", itemDataList);
        List<BillingPaymentType> paymentTypes = billingPaymentTypeDao.findAll();
        request.setAttribute("paymentTypeList", paymentTypes);

        request.setAttribute("paymentsViewModel",
                buildPaymentsViewModel(billingNo, itemDataList, paymentLists, unlistedNet(ledger),
                        total, balance, errors));
        request.setAttribute("formSubmissionToken", FormSubmissionGuard.issue(request.getSession(),
                FormSubmissionGuard.Scope.BILLING_ON_PAYMENT, String.valueOf(billingNo)));

        return SUCCESS;
    }

    /**
     * Assembles the BillingOnThirdPartyPaymentsViewModel that the JSP renders. Public
     * so the defensive JSP fallback can invoke it directly when the action
     * chain wasn't traversed.
     *
     * <p>Replicates the per-item arithmetic the legacy JSP scriptlet ran
     * inline (fee/paid/refund/discount/credit → balance, paid sign, balance sign)
     * and the per-payment total/balance computation. Balances are net of refunds,
     * as {@link BillingPaymentLedger#balance} is.</p>
     *
     * @param billingNo billing-record id (echoed back in the form)
     * @param itemDataList per-item data (already loaded)
     * @param paymentLists existing payment rows (already loaded)
     * @param total invoice total (BigDecimal, may be null)
     * @param balance overall balance (BigDecimal, may be null)
     * @param errors validation errors to surface at the bottom of the page
     * @return populated view model (never null)
     */
    public BillingOnThirdPartyPaymentsViewModel buildPaymentsViewModel(
            Integer billingNo,
            List<BillingClaimItemDto> itemDataList,
            List<BillingPaymentLedger.Entry> paymentLists,
            BigDecimal total,
            BigDecimal balance,
            List<String> errors) {
        return buildPaymentsViewModel(billingNo, itemDataList, paymentLists, BigDecimal.ZERO,
                total, balance, errors);
    }

    /**
     * {@link #buildPaymentsViewModel(Integer, List, List, BigDecimal, BigDecimal, List)} for an
     * invoice whose ledger could not confirm some OSCAR 19 amounts.
     *
     * @param unlistedNet what the payments listed with no amount add up to, net of refunds, as
     *                    the page balance counts it ({@link #unlistedNet}); zero when every amount
     *                    is listed. The running balance takes it off at the last of those
     *                    payments, so the last row agrees with the page balance.
     */
    public BillingOnThirdPartyPaymentsViewModel buildPaymentsViewModel(
            Integer billingNo,
            List<BillingClaimItemDto> itemDataList,
            List<BillingPaymentLedger.Entry> paymentLists,
            BigDecimal unlistedNet,
            BigDecimal total,
            BigDecimal balance,
            List<String> errors) {

        NumberFormat currency = NumberFormat.getCurrencyInstance();

        // Per-item summary rows
        List<BillingOnThirdPartyPaymentsViewModel.ItemSummary> items = new ArrayList<>();
        if (itemDataList != null) {
            for (BillingClaimItemDto billItemData : itemDataList) {
                ParsedAmount itemTotalParsed = parseDec(billItemData.getFee());
                ParsedAmount itemPaidParsed = parseDec(billItemData.getPaid());
                // BillingClaimItemDto already refuses a malformed refund, so it never makes the
                // amount unreadable.
                ParsedAmount itemRefundParsed = parseDec(billItemData.getRefund());
                ParsedAmount itemDiscountParsed = parseDec(billItemData.getDiscount());
                ParsedAmount itemCreditParsed = parseDec(billItemData.getCredit());
                BigDecimal itemTotal = itemTotalParsed.value().setScale(2, java.math.RoundingMode.HALF_UP);
                BigDecimal itemPaid = itemPaidParsed.value().setScale(2, java.math.RoundingMode.HALF_UP);
                BigDecimal itemRefund = itemRefundParsed.value().setScale(2, java.math.RoundingMode.HALF_UP);
                BigDecimal itemDiscount = itemDiscountParsed.value().setScale(2, java.math.RoundingMode.HALF_UP);
                BigDecimal itemCredit = itemCreditParsed.value().setScale(2, java.math.RoundingMode.HALF_UP);
                BigDecimal itemBalance = itemTotal.subtract(itemPaid).add(itemRefund)
                        .subtract(itemDiscount).add(itemCredit);
                BigDecimal realPaid = itemPaid.subtract(itemCredit);
                boolean amountUnreadable = itemTotalParsed.unreadable()
                        || itemPaidParsed.unreadable()
                        || itemDiscountParsed.unreadable()
                        || itemCreditParsed.unreadable();

                String realPaidSign = realPaid.compareTo(BigDecimal.ZERO) < 0 ? "-" : "";
                String balanceSign = itemBalance.compareTo(BigDecimal.ZERO) < 0 ? "-" : "";

                items.add(new BillingOnThirdPartyPaymentsViewModel.ItemSummary(
                        nullToEmpty(billItemData.getId()),
                        nullToEmpty(billItemData.serviceCode()),
                        nullToEmpty(billItemData.getFee()),
                        realPaidSign + currency.format(realPaid.abs()),
                        balanceSign + currency.format(itemBalance.abs()),
                        amountUnreadable));
            }
        }

        // Existing payment rows
        List<BillingOnThirdPartyPaymentsViewModel.PaymentRow> paymentRows = new ArrayList<>();
        BigDecimal sumOfPay = BigDecimal.ZERO;
        BigDecimal sumOfDiscount = BigDecimal.ZERO;
        BigDecimal sumOfCredit = BigDecimal.ZERO;
        BigDecimal headerTotal = total;
        if (paymentLists != null && !paymentLists.isEmpty() && headerTotal == null) {
            headerTotal = paymentLists.get(0).payment().getBillingONCheader1().getTotal();
        }
        // An OSCAR 19 payment carries its linked amount when the ledger confirmed it, and none
        // otherwise (a confirmed linked amount is never zero).
        boolean amountsUnconfirmed = paymentLists != null && paymentLists.stream()
                .anyMatch(e -> e.recordedByOscar19() && e.paid().signum() == 0 && e.refund().signum() == 0);
        int lastUnlisted = -1;
        if (amountsUnconfirmed && unlistedNet != null && unlistedNet.signum() != 0) {
            for (int i = 0; i < paymentLists.size(); i++) {
                if (paymentLists.get(i).recordedByOscar19()) {
                    lastUnlisted = i;
                }
            }
        }
        if (paymentLists != null) {
            for (int i = 0; i < paymentLists.size(); i++) {
                BillingPaymentLedger.Entry entry = paymentLists.get(i);
                BillingONPayment pmt = entry.payment();
                // Net of refunds, so a refund row raises the running balance again.
                sumOfPay = sumOfPay.add(entry.net());
                if (i == lastUnlisted) {
                    // The unconfirmed payments are all in by now; which of them carries what is
                    // not known, so the rows before this one leave them out.
                    sumOfPay = sumOfPay.add(unlistedNet);
                }
                sumOfDiscount = sumOfDiscount.add(entry.discount());
                sumOfCredit = sumOfCredit.add(entry.credit());
                BigDecimal rowBalance = headerTotal == null
                        ? BigDecimal.ZERO
                        : headerTotal.subtract(sumOfPay).subtract(sumOfDiscount).add(sumOfCredit);
                String rowBalSign = rowBalance.compareTo(BigDecimal.ZERO) < 0 ? "-" : "";

                String paymentTypeName = "";
                int paymentTypeId = pmt.getPaymentTypeId();
                if (paymentTypeId > 0) {
                    BillingPaymentType ptype = billingPaymentTypeDao.find(paymentTypeId);
                    if (ptype != null && ptype.getPaymentType() != null) {
                        paymentTypeName = ptype.getPaymentType();
                    }
                }

                paymentRows.add(new BillingOnThirdPartyPaymentsViewModel.PaymentRow(
                        String.valueOf(pmt.getId()),
                        String.valueOf(entry.paid()),
                        paymentTypeName,
                        pmt.getPaymentDateFormatted(),
                        String.valueOf(entry.discount()),
                        String.valueOf(entry.credit()),
                        String.valueOf(entry.refund()),
                        rowBalSign + currency.format(rowBalance.abs())));
            }
        }

        BigDecimal totalForDisplay = total == null ? BigDecimal.ZERO : total;
        BigDecimal balanceForDisplay = balance == null ? BigDecimal.ZERO : balance;
        String totalDisplay = currency.format(totalForDisplay);
        String balanceDisplay = balanceForDisplay.compareTo(BigDecimal.ZERO) < 0
                ? "-" + currency.format(balanceForDisplay.abs())
                : currency.format(balanceForDisplay);

        return BillingOnThirdPartyPaymentsViewModel.builder()
                .today(new SimpleDateFormat("yyyy-MM-dd").format(new Date()))
                .billingNo(billingNo == null ? "" : String.valueOf(billingNo))
                .itemCount(itemDataList == null ? 0 : itemDataList.size())
                .items(items)
                .payments(paymentRows)
                .totalDisplay(totalDisplay)
                .balanceDisplay(balanceDisplay)
                .errors(errors == null ? java.util.Collections.emptyList() : errors)
                .amountsUnconfirmed(amountsUnconfirmed)
                .build();
    }

    /**
     * What the payments listed with no amount add up to, net of refunds, as the page balance
     * counts them: {@link BillingPaymentLedger#netPaid()} less the listed payments' nets. Zero
     * when the ledger confirmed every amount.
     */
    static BigDecimal unlistedNet(BillingPaymentLedger ledger) {
        BigDecimal listed = ledger.entries().stream()
                .map(BillingPaymentLedger.Entry::net)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        return ledger.netPaid().subtract(listed);
    }

    /**
     * The amounts the payment page shows. A payment OSCAR 19's correction page recorded has zero
     * totals and its amount on a linked ext row, so the invoice's ledger supplies them.
     */
    private void setPaymentAmounts(BillingONPayment billPayment) {
        BillingPaymentLedger.Entry entry = null;
        Integer billingNo = billPayment.getBillingNo();
        BillingONCHeader1 header = billingNo == null ? null : billingClaimDAO.find(billingNo);
        if (header != null) {
            entry = BillingPaymentLedger.of(header,
                    billingONPaymentDao.find3rdPartyPaymentsByBillingNoWithExtItems(billingNo))
                    .entry(billPayment.getId());
        }
        request.setAttribute("paymentAmountPaid", entry == null ? billPayment.getTotal_payment() : entry.paid());
        request.setAttribute("paymentAmountDiscount", entry == null ? billPayment.getTotal_discount() : entry.discount());
        request.setAttribute("paymentAmountCredit", entry == null ? billPayment.getTotal_credit() : entry.credit());
        request.setAttribute("paymentAmountRefund", entry == null ? billPayment.getTotal_refund() : entry.refund());
    }

    record ParsedAmount(BigDecimal value, boolean unreadable) { }

    static ParsedAmount parseDec(String s) {
        if (s == null || s.isEmpty()) return new ParsedAmount(BigDecimal.ZERO, false);
        try {
            return new ParsedAmount(new BigDecimal(s), false);
        } catch (NumberFormatException e) {
            MiscUtils.getLogger().warn( // NOSONAR javasecurity:S5145 - sanitized with LogSafe
                    "BillingOnPayments view: rendering 0.00 for unparseable amount [{}] (length={}); amountUnreadable=true",
                    LogSafe.sanitize(s), s.length(), e);
            return new ParsedAmount(BigDecimal.ZERO, true);
        }
    }

    private static String nullToEmpty(String s) { return s == null ? "" : s; }

    public String savePayment() throws ParseException {
        // POST gate: financial write — HttpMethodGuardFilter's MUTATOR_METHOD_PARAMS
        // matches the bare token "save" but not "savePayment", so a forged GET
        // would otherwise drive ~10 DAO writes. CSRFGuard's body-token check
        // only fires on non-GET, so this gate is the line of defense.
        if (!BillingRequestGuards.requirePost(request, response)) {
            return null;
        }

        String paymentdate1 = request.getParameter("paymentDate");
        SimpleDateFormat sim = new SimpleDateFormat("yyyy-MM-dd");
        Date paymentdate;
        try {
            // SimpleDateFormat alone reads 2026-02-31 as 3 March, and 31-01-2026 as a day in year 36.
            paymentdate = sim.parse(BillingDates.normalizeIsoDateText(paymentdate1, "paymentDate"));
        } catch (java.text.ParseException | IllegalArgumentException e) {
            return writeRejectionJson("Missing or unparseable 'paymentDate' parameter; payment not saved");
        }

        // Required-numeric form inputs — return a structured JSON rejection on
        // malformed/forged requests instead of letting Integer.parseInt throw
        // and producing a generic 500.
        int itemSize;
        int billNo;
        try {
            itemSize = Integer.parseInt(request.getParameter("size"));
        } catch (NumberFormatException e) {
            return writeRejectionJson("Missing or non-numeric 'size' parameter; payment not saved");
        }
        try {
            billNo = Integer.parseInt(request.getParameter("billingNo"));
        } catch (NumberFormatException e) {
            return writeRejectionJson("Missing or non-numeric 'billingNo' parameter; payment not saved");
        }

        // One save per rendering of the window. A page rendered before the token existed
        // presents none (ABSENT) and keeps the unguarded behaviour.
        FormSubmissionGuard.Attempt attempt = FormSubmissionGuard.attempt(request.getSession(),
                request.getParameter(FormSubmissionGuard.PARAMETER), FormSubmissionGuard.Scope.BILLING_ON_PAYMENT,
                String.valueOf(billNo), FormSubmissionGuard.DEFAULT_WAIT_MILLIS);
        switch (attempt.verdict()) {
            case PROCEED, ABSENT -> {
                // First submission of this rendering, or a page without a token: save below.
            }
            case ALREADY_SAVED -> {
                // The first submission of this rendering saved: end as it did, writing nothing.
                ObjectNode repeat = objectMapper.createObjectNode();
                repeat.put("ret", 0);
                return writeJsonResponse(repeat, "savePayment repeat JSON response");
            }
            default -> {
                return writeRejectionJson(ResourceBundle.getBundle("oscarResources", request.getLocale())
                        .getString(FormSubmissionGuard.messageKey(attempt.verdict())));
            }
        }
        // A rejection below writes nothing and frees the token, so the corrected form can be sent again.
        try (FormSubmissionGuard.Claim claim = attempt.claim()) {
            return recordPayment(claim, paymentdate, itemSize, billNo);
        }
    }

    /**
     * Validates the posted lines and records them (or only the status change) for invoice
     * {@code billNo}, telling {@code claim} (null for a submission without a token) when storage
     * starts and what was saved.
     */
    private String recordPayment(FormSubmissionGuard.Claim claim, Date paymentdate, int itemSize, int billNo) {
        // Pre-flight existence check. The transactional service would throw
        // BillingValidationException on a concurrent delete, but catching
        // it here returns "failure" so callers stay on the payment page
        // instead of routing to the generic error mapping.
        BillingONCHeader1 cheader1 = billingClaimDAO.find(billNo);
        if (cheader1 == null) {
            return writeRejectionJson("Billing record " + billNo
                    + " no longer exists; payment not saved");
        }
        requireClaim(cheader1);
        String curProviderNo = (String) request.getSession().getAttribute("user"); // NOSONAR javabugs:S2259 - getSession() never returns null
        String paymentTypeId = request.getParameter("paymentType");
        int paymentTypeIdInt;
        if (paymentTypeId == null || paymentTypeId.isEmpty()) {
            paymentTypeId = "0";
            paymentTypeIdInt = 0;
        } else {
            // Guard against forged/typo'd non-numeric paymentType — the
            // form's hidden input is "0" or a positive integer, never
            // alphanumeric.
            try {
                paymentTypeIdInt = Integer.parseInt(paymentTypeId);
            } catch (NumberFormatException e) {
                return writeRejectionJson("Non-numeric 'paymentType' parameter; payment not saved");
            }
        }

        // Validate every amount upfront AND collect into a Line list. If
        // anything fails, write a rejection JSON response and abort BEFORE
        // any DAO write — silently zeroing on parse failure used to mask user
        // typos and write $0 rows.
        BigDecimal sumPaid = BigDecimal.ZERO;
        BigDecimal sumRefund = BigDecimal.ZERO;
        BigDecimal sumCredit = BigDecimal.ZERO;
        BigDecimal sumDiscount = BigDecimal.ZERO;
        java.util.List<BillingPaymentSaveService.Line> lines = new java.util.ArrayList<>();
        for (int i = 0; i < itemSize; i++) {
            String payment = request.getParameter("payment" + i);
            String discount = request.getParameter("discount" + i);
            String itemId = request.getParameter("itemId" + i);
            int itemIdInt;
            try {
                itemIdInt = Integer.parseInt(itemId);
            } catch (NumberFormatException e) {
                return writeRejectionJson("Invalid itemId on row " + i + ": " + itemId
                        + "; payment not saved");
            }
            // Skip rows whose item id no longer exists — concurrent delete
            // or stale form submit. Read-only lookup; safe to early-continue.
            if (billingONItemDao.find(itemIdInt) == null) {
                continue;
            }
            String sel = request.getParameter("sel" + i);
            if (sel == null) {
                // Java's switch over a null String NPEs before reaching default —
                // mirror the other defensive parses and reject cleanly via JSON
                // instead of letting the NPE bubble into a generic 500.
                return writeRejectionJson("Missing 'sel" + i + "' parameter; payment not saved");
            }
            try {
                BigDecimal amount;
                BigDecimal disc = BigDecimal.ZERO;
                switch (sel) {
                    case "payment" -> {
                        amount = parseStrictAmount(payment);
                        disc = parseStrictAmount(discount);
                        if (amount.signum() > 0) sumPaid = sumPaid.add(amount);
                        if (disc.signum() > 0) sumDiscount = sumDiscount.add(disc);
                    }
                    case "refund" -> {
                        amount = parseStrictAmount(payment);
                        if (amount.signum() > 0) sumRefund = sumRefund.add(amount);
                    }
                    case "credit" -> {
                        amount = parseStrictAmount(payment);
                        if (amount.signum() > 0) sumCredit = sumCredit.add(amount);
                    }
                    default -> {
                        // unknown selection — keep the row out of the persist list
                        continue;
                    }
                }
                lines.add(new BillingPaymentSaveService.Line(itemIdInt, sel, amount, disc));
            } catch (NumberFormatException e) {
                return writeRejectionJson("Invalid amount on row " + i + ": " + e.getMessage()
                        + "; payment not saved");
            }
        }

        String status = request.getParameter("status");
        boolean statusChanges = status != null && !status.equals(cheader1.getStatus());

        ObjectNode ret = objectMapper.createObjectNode();
        if (sumPaid.signum() == 0 && sumDiscount.signum() == 0
                && sumRefund.signum() == 0 && sumCredit.signum() == 0) {
            // All-zeros early-return path: nothing to persist except possibly
            // the status change. Delegate to the transactional service so the
            // parent invoice row is locked before the header aggregate changes.
            if (statusChanges) {
                try {
                    inTransaction(claim, () -> billingPaymentSaveService.updateStatusOnly(billNo, status));
                } catch (io.github.carlos_emr.carlos.billings.ca.on.validator.BillingValidationException e) {
                    // Rolled back: the claim frees the token, and the window shows the reason.
                    logger.warn("savePayment status refused: {}", e.getMessage());
                    return writeRejectionJson(e.getMessage());
                }
                if (claim != null) claim.saved(String.valueOf(billNo));
                ret.put("ret", 0);
            } else {
                ret.put("ret", 1);
                ret.put("reason", "Payments, discounts and refunds can't be all zeros!!");
            }
            return writeJsonResponse(ret, "savePayment zero-totals JSON response");
        }

        // Atomic write phase: hand the validated, parsed input to the
        // @Transactional service so any DAO failure rolls the whole batch
        // back instead of leaving the header + ext keys + payment row in
        // inconsistent state.
        BillingPaymentSaveService.Command cmd = new BillingPaymentSaveService.Command(
                billNo, paymentdate, curProviderNo,
                paymentTypeIdInt, String.valueOf(paymentTypeIdInt),
                sumPaid, sumDiscount, sumRefund, sumCredit,
                statusChanges ? status : null,
                lines);
        try {
            inTransaction(claim, () -> billingPaymentSaveService.saveThirdPartyPayment(cmd));
        } catch (io.github.carlos_emr.carlos.billings.ca.on.validator.BillingValidationException e) {
            // The transaction rolled back, so the claim frees the token for a corrected retry.
            logger.warn("savePayment rejected: {}", e.getMessage());
            return writeRejectionJson(e.getMessage());
        }
        if (claim != null) claim.saved(String.valueOf(billNo));

        ret.put("ret", 0);
        return writeJsonResponse(ret, "savePayment success JSON response");
    }

    /**
     * Runs {@code write} in a transaction the claim can observe: the claim learns whether it
     * committed (a repeat is then answered without writing) or rolled back (the token is freed).
     * The payment services join this transaction.
     */
    private void inTransaction(FormSubmissionGuard.Claim claim, Runnable write) {
        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            if (claim != null) claim.storageStarted();
            write.run();
        });
    }

    // FindSecBugs XSS_SERVLET: response is JSON/encoded/static/binary/text content, not an HTML XSS sink.
    @SuppressFBWarnings(value = "XSS_SERVLET", justification = "response is JSON/encoded/static/binary/text content, not an HTML XSS sink")
    private String writeJsonResponse(ObjectNode body, String label) {
        response.setCharacterEncoding("utf-8");
        response.setContentType("application/json");
        try {
            response.getWriter().print(body.toString());
            response.getWriter().flush();
            response.getWriter().close();
        } catch (Exception e) {
            logger.error("Failed to write {}", label, e);
            return "failure";
        }
        return null;
    }

    public String deletePayment() throws java.io.IOException {
        // POST gate: destructive write — HttpMethodGuardFilter's MUTATOR_METHOD_PARAMS
        // matches the bare token "delete" but not "deletePayment", so a forged
        // GET could otherwise wipe a payment + rebalance the header. CSRFGuard's
        // body-token check only fires on non-GET.
        if (!BillingRequestGuards.requirePost(request, response)) {
            return "failure";
        }

        // The four writes (payment.remove + header.merge + 2× ext.setExtItem)
        // are bundled under @Transactional inside BillingPaymentDeletionService —
        // a mid-sequence failure rolls back, keeping the header `paid` total
        // and ext keys in sync with the underlying payment table.
        int paymentId;
        BillingPaymentDeletionService.DeletedPayment deleted;
        try {
            paymentId = Integer.parseInt(request.getParameter("id"));
            requirePaymentClaim(billingONPaymentDao.find(paymentId));
            deleted = billingPaymentDeletionService.deletePayment(paymentId);
        } catch (NumberFormatException nfe) {
            logger.warn("deletePayment: invalid id parameter: {}", // NOSONAR javasecurity:S5145 - sanitized with LogSafe
                    io.github.carlos_emr.carlos.utility.LogSafe.sanitize(request.getParameter("id")), nfe);
            return "failure";
        } catch (io.github.carlos_emr.carlos.billings.ca.on.validator.BillingValidationException refused) {
            // A payment the service will not delete (an OSCAR 19 payment whose amount is not
            // known): list the payments again with the reason, which names no patient data.
            logger.warn("deletePayment: refused for paymentId {}", // NOSONAR javasecurity:S5145 - sanitized with LogSafe
                    io.github.carlos_emr.carlos.utility.LogSafe.sanitize(request.getParameter("id")));
            return listPayments(List.of(refused.getMessage()));
        } catch (io.github.carlos_emr.carlos.billings.ca.on.service.BillingPaymentDeletionService.PaymentNotFoundException notFound) {
            // Distinct outcome — operator hit "delete" on a row that's
            // already gone (concurrent edit, or stale page). Render the
            // current payment list rather than the generic failure page so
            // they see the up-to-date state.
            logger.warn("deletePayment: paymentId not found: {}", // NOSONAR javasecurity:S5145 - sanitized with LogSafe
                    io.github.carlos_emr.carlos.utility.LogSafe.sanitize(request.getParameter("id")), notFound);
            return listPayments();
        } catch (SecurityException denied) {
            throw denied;
        } catch (Exception ex) {
            logger.error("Failed to delete payment: {}", // NOSONAR javasecurity:S5145 - sanitized with LogSafe
                    io.github.carlos_emr.carlos.utility.LogSafe.sanitize(request.getParameter("id")), ex);
            return "failure";
        }

        auditPaymentDeletion(deleted, paymentId);
        return listPayments();

    }

    /**
     * Records who removed the payment from which invoice. It runs after the deletion has
     * committed (the service's transaction ended when it returned), and names the payment only:
     * no amounts. {@code LogAction.addLogSynchronous} swallows a persistence failure, but it
     * throws when the session no longer has a signed-in user; either way the deletion stands, so
     * the operator still sees the payments rather than an error page that reads as "not deleted".
     */
    private void auditPaymentDeletion(BillingPaymentDeletionService.DeletedPayment deleted, int paymentId) {
        try {
            LogAction.addLogSynchronous(LoggedInInfo.getLoggedInInfoFromSession(request), LogConst.DELETE,
                    LogConst.CON_BILLING, String.valueOf(deleted.billingNo()),
                    ViewBillingOnHistory2Action.auditPatientNumber(String.valueOf(deleted.demographicNo())),
                    "paymentId=" + paymentId);
        } catch (RuntimeException auditFailure) {
            logger.warn("deletePayment: audit entry not written for paymentId {}", // NOSONAR javasecurity:S5145 - numeric id
                    paymentId, auditFailure);
        }
    }

    // FindSecBugs XSS_SERVLET: response is JSON/encoded/static/binary/text content, not an HTML XSS sink.
    @SuppressFBWarnings(value = "XSS_SERVLET", justification = "response is JSON/encoded/static/binary/text content, not an HTML XSS sink")
    public String viewPayment() {
        requireBillingWritePrivilege();
        String id = request.getParameter("paymentId");
        int paymentId = 0;
        try {
            paymentId = Integer.parseInt(id);
            if (paymentId == 0) {
                return "failure";
            }
        } catch (NumberFormatException e) {
            logger.error("Invalid paymentId parameter {}", LogSafe.sanitize(id), e); // NOSONAR javasecurity:S5145 - sanitized with LogSafe
            return "failure";
        }
        BillingONPayment billPayment = billingONPaymentDao.find(paymentId);
        if (billPayment == null) {
            return "failure";
        }
        requirePaymentClaim(billPayment);
        List<BillingOnItemPayment> itemPaymentList = billingOnItemPaymentDao.getItemsByPaymentId(paymentId);
        if (itemPaymentList == null) {
            return "failure";
        }
        ArrayNode payDetail = objectMapper.createArrayNode();

        // payment date object
        ObjectNode paymentDateObj = objectMapper.createObjectNode();
        paymentDateObj.put("paymentDate", new SimpleDateFormat("yyyy-MM-dd").format(billPayment.getPaymentDate()));
        payDetail.add(paymentDateObj);

        // payment type object
        ObjectNode typeObj = objectMapper.createObjectNode();
        typeObj.put("paymentType", billPayment.getPaymentTypeId());
        payDetail.add(typeObj);

        for (BillingOnItemPayment itemPayment : itemPaymentList) {
            ObjectNode itemObj = objectMapper.createObjectNode();
            itemObj.put("id", itemPayment.getBillingOnItemId());
            if (itemPayment.getRefund().compareTo(BigDecimal.ZERO) == 0) {
                itemObj.put("type", "payment");
                itemObj.put("payment", itemPayment.getPaid());
                itemObj.put("discount", itemPayment.getDiscount());
            } else {
                itemObj.put("type", "refund");
                itemObj.put("refund", itemPayment.getRefund());
            }
            payDetail.add(itemObj);
        }
        response.setCharacterEncoding("utf-8");
        response.setContentType("application/json");
        try {
            response.getWriter().print(payDetail.toString());
            response.getWriter().flush();
            response.getWriter().close();
        } catch (Exception e) {
            logger.error("Failed to write viewPayment JSON response", e);
            return "failure";
        }

        return null;
    }

    public String viewPayment_ext() {
        requireBillingWritePrivilege();

        // 1.get payment details according to billing_on_item_payment
        String billPaymentIdRaw = request.getParameter("billPaymentId");
        int billPaymentId;
        try {
            billPaymentId = Integer.parseInt(billPaymentIdRaw);
        } catch (NumberFormatException e) {
            // Forward to the failure result so the user sees an error
            // instead of a silent empty render. Returning null here would
            // produce a blank page with no operator feedback.
            logger.error("Invalid billPaymentId parameter {}", LogSafe.sanitize(billPaymentIdRaw), e); // NOSONAR javasecurity:S5145 - sanitized with LogSafe
            return "failure";
        }
        BillingONPayment billPayment = billingONPaymentDao.find(billPaymentId);
        if (billPayment == null) {
            logger.warn("viewPayment_ext: billPaymentId not found: {}", // NOSONAR javasecurity:S5145 - sanitized with LogSafe
                    LogSafe.sanitize(billPaymentIdRaw));
            return "failure";
        }
        requirePaymentClaim(billPayment);
        request.setAttribute("billPayment", billPayment);
        setPaymentAmounts(billPayment);
        // Pre-resolve the human-readable payment-type name so the JSP body
        // (billingON3rdViewPayment.jsp) does not need to call
        // BillingPaymentTypeDao via SpringUtils.getBean inline.
        String paymentTypeName = "";
        BillingPaymentType paymentType = billingPaymentTypeDao.find(billPayment.getPaymentTypeId());
        if (paymentType != null && paymentType.getPaymentType() != null) {
            paymentTypeName = paymentType.getPaymentType();
        }
        request.setAttribute("paymentTypeName", paymentTypeName);

        List<BillingClaimItemDto> itemDataList = new ArrayList<BillingClaimItemDto>();
        List<BillingOnItemPayment> itemPaymentList = billingOnItemPaymentDao.getItemsByPaymentId(billPaymentId);
        for (BillingOnItemPayment itemPayment : itemPaymentList) {
            BillingONItem billItemList = billingONItemDao.find(itemPayment.getBillingOnItemId());
            if (billItemList == null) {
                continue;
            }
            BillingClaimItemDto itemData = new BillingClaimItemDto();
            itemData = itemData.withId(Integer.toString(itemPayment.getBillingOnItemId()));
            itemData = itemData.withServiceCode(billItemList.getServiceCode());
            itemData = itemData.withFee(billItemList.getFee());
            itemData = itemData.withPaid(itemPayment.getPaid().toString());
            itemData = itemData.withDiscount(itemPayment.getDiscount().toString());
            itemData = itemData.withRefund(itemPayment.getRefund().toString());
            itemData = itemData.withCredit(itemPayment.getCredit().toString());
            itemData = itemData.withClaimHeaderId(String.valueOf(itemPayment.getCh1Id()));
            String ptName = "";
            Integer ch1_id = itemPayment.getCh1Id();
            BillingONCHeader1 ch1 = billingClaimDAO.find(ch1_id);
            if (ch1 != null) {
                requireClaim(ch1);
                ptName = ch1.getDemographicName();
                if (ptName == null)
                    ptName = "";
            }
            itemData = itemData.withPatientName(ptName);
            itemDataList.add(itemData);
        }

        request.setAttribute("itemDataList", itemDataList);

        return "viewPayment";
    }

    public void setBillingONPaymentDao(BillingONPaymentDao paymentDao) {
        this.billingONPaymentDao = paymentDao;
    }

    public void setBillingPaymentTypeDao(BillingPaymentTypeDao paymentTypeDao) {
        this.billingPaymentTypeDao = paymentTypeDao;
    }

    public void setBillingONCHeader1Dao(BillingONCHeader1Dao billingDao) {
        this.billingClaimDAO = billingDao;
    }

    public void setBillingONExtDao(BillingONExtDao billingExtDao) {
        this.billingONExtDao = billingExtDao;
    }

    public void setBillingONItemDao(BillingONItemDao billingOnItemDao) {
        this.billingONItemDao = billingOnItemDao;
    }

    public void setBillingOnItemPaymentDao(BillingOnItemPaymentDao billingOnItemPaymentDao) {
        this.billingOnItemPaymentDao = billingOnItemPaymentDao;
    }

    public void setBillingOnTransactionDao(
            BillingOnTransactionDao billingOnTransactionDao) {
        this.billingOnTransactionDao = billingOnTransactionDao;
    }

    /**
     * Parse a user-entered amount strictly. Empty/null is allowed and yields
     * zero (the user simply did not fill that cell); any other unparseable
     * input throws {@link NumberFormatException} with the offending value
     * embedded so the caller can surface a useful rejection message.
     */
    static BigDecimal parseStrictAmount(String raw) {
        if (raw == null || raw.trim().isEmpty()) {
            return BigDecimal.ZERO;
        }
        try {
            BigDecimal parsed = new BigDecimal(raw.trim());
            if (parsed.signum() < 0) {
                throw new NumberFormatException(String.format("[%s] cannot be negative", raw));
            }
            return parsed;
        } catch (NumberFormatException e) {
            if (e.getMessage() != null && e.getMessage().contains("cannot be negative")) {
                throw e;
            }
            throw new NumberFormatException(String.format("[%s] is not a valid number", raw));
        }
    }

    /**
     * Write a {@code {"ret":1,"reason":...}} JSON rejection to the response
     * and return the appropriate Struts result string. Mirrors the existing
     * "all zeros" rejection at the top of {@link #savePayment()}.
     */
    // FindSecBugs XSS_SERVLET: response is JSON/encoded/static/binary/text content, not an HTML XSS sink.
    @SuppressFBWarnings(value = "XSS_SERVLET", justification = "response is JSON/encoded/static/binary/text content, not an HTML XSS sink")
    private String writeRejectionJson(String reason) {
        ObjectNode ret = objectMapper.createObjectNode();
        ret.put("ret", 1);
        ret.put("reason", reason);
        response.setCharacterEncoding("utf-8");
        response.setContentType("application/json");
        try {
            response.getWriter().print(ret.toString());
            response.getWriter().flush();
            response.getWriter().close();
        } catch (Exception e) {
            logger.error("Failed to write rejection JSON response", e);
            return "failure";
        }
        return null;
    }
}
