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
import java.sql.Timestamp;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.billings.ca.on.BillingDates;
import io.github.carlos_emr.carlos.billings.ca.on.validator.BillingValidationException;
import io.github.carlos_emr.carlos.billings.ca.on.web.ThirdPartyPaymentForm;
import io.github.carlos_emr.carlos.commn.dao.BillingONCHeader1Dao;
import io.github.carlos_emr.carlos.commn.dao.BillingONExtDao;
import io.github.carlos_emr.carlos.commn.dao.BillingONItemDao;
import io.github.carlos_emr.carlos.commn.dao.BillingONPaymentDao;
import io.github.carlos_emr.carlos.commn.dao.BillingOnItemPaymentDao;
import io.github.carlos_emr.carlos.commn.dao.BillingOnTransactionDao;
import io.github.carlos_emr.carlos.commn.model.BillingONCHeader1;
import io.github.carlos_emr.carlos.commn.model.BillingONItem;
import io.github.carlos_emr.carlos.commn.model.BillingONPayment;
import io.github.carlos_emr.carlos.commn.model.BillingOnItemPayment;
import io.github.carlos_emr.carlos.commn.model.BillingOnTransaction;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;

/**
 * Atomic save of a third-party payment row + cascading header / ext / per-item
 * writes. Mirrors {@link BillingPaymentDeletionService} for the inverse path.
 *
 * <p>The full ~10-write sequence (header {@code paid} merge, 5 ext-key
 * upserts, payment row, per-item ItemPayment + Transaction rows) runs under
 * one {@code @Transactional} boundary, so any throw aborts the entire save
 * and leaves the DB exactly as it was before the call.</p>
 *
 * @since 2026-04-30
 */
@Service
@Transactional
public class BillingPaymentSaveService {

    private static final String PAYMENT = "payment";
    private static final String REFUND = "refund";
    private static final String CREDIT = "credit";
    private static final List<String> SELECTIONS = List.of(PAYMENT, REFUND, CREDIT);

    private final BillingONCHeader1Dao bCh1Dao;
    private final BillingONExtDao bExtDao;
    private final BillingONItemDao bItemDao;
    private final BillingONPaymentDao bPaymentDao;
    private final BillingOnItemPaymentDao bItemPaymentDao;
    private final BillingOnTransactionDao bTransactionDao;
    private final BillingThirdPartyService thirdPartyService;

    public BillingPaymentSaveService(BillingONCHeader1Dao bCh1Dao,
                                     BillingONExtDao bExtDao,
                                     BillingONItemDao bItemDao,
                                     BillingONPaymentDao bPaymentDao,
                                     BillingOnItemPaymentDao bItemPaymentDao,
                                     BillingOnTransactionDao bTransactionDao,
                                     BillingThirdPartyService thirdPartyService) {
        this.bCh1Dao = bCh1Dao;
        this.bExtDao = bExtDao;
        this.bItemDao = bItemDao;
        this.bPaymentDao = bPaymentDao;
        this.bItemPaymentDao = bItemPaymentDao;
        this.bTransactionDao = bTransactionDao;
        this.thirdPartyService = thirdPartyService;
    }

    /**
     * Records what the payments window sends: the amounts of its rows, the settled invoice, or both.
     *
     * @throws BillingValidationException with the reason for the user; nothing is recorded then
     */
    public void save(ThirdPartyPaymentForm form, String providerNo) {
        Command payment = read(form, providerNo);
        if (Stream.of(payment.sumPaid, payment.sumDiscount, payment.sumRefund, payment.sumCredit)
                .anyMatch(sum -> sum.signum() > 0)) {
            saveThirdPartyPayment(payment);
        } else if (payment.newStatus == null || !updateStatusOnly(payment.billNo, payment.newStatus)) {
            throw new BillingValidationException("Payments, discounts and refunds can't be all zeros!!");
        }
    }

    private static Command read(ThirdPartyPaymentForm form, String providerNo) {
        if (form.billingNo() == null) {
            throw new BillingValidationException("Missing 'billingNo' parameter; payment not saved");
        }
        int rows = form.itemId().size();
        if (form.sel().size() != rows || form.payment().size() != rows || form.discount().size() != rows) {
            throw new BillingValidationException("The rows of the form are not complete; payment not saved");
        }
        List<Line> lines = IntStream.range(0, rows).mapToObj(row -> line(form, row)).toList();
        int paymentType = Objects.requireNonNullElse(form.paymentType(), 0);
        return new Command(form.billingNo(), paymentDate(form.paymentDate()), providerNo, paymentType,
                Integer.toString(paymentType), sum(lines, PAYMENT, line -> line.amount),
                sum(lines, PAYMENT, line -> line.discount), sum(lines, REFUND, line -> line.amount),
                sum(lines, CREDIT, line -> line.amount), form.status(), lines);
    }

    private static Line line(ThirdPartyPaymentForm form, int row) {
        Integer itemId = form.itemId().get(row);
        String selection = form.sel().get(row);
        if (itemId == null || !SELECTIONS.contains(selection)) {
            throw new BillingValidationException("Row " + row + " of the form is not complete; payment not saved");
        }
        return new Line(itemId, selection, amount(form.payment().get(row), row),
                PAYMENT.equals(selection) ? amount(form.discount().get(row), row) : BigDecimal.ZERO);
    }

    /** An empty field counts as zero. */
    private static BigDecimal amount(String typed, int row) {
        if (typed.isBlank()) {
            return BigDecimal.ZERO;
        }
        String problem = "cannot be negative";
        try {
            BigDecimal amount = new BigDecimal(typed.trim());
            if (amount.signum() >= 0) {
                return amount;
            }
        } catch (NumberFormatException _) {
            problem = "is not a valid number";
        }
        throw new BillingValidationException(
                "Invalid amount on row " + row + ": [" + typed + "] " + problem + "; payment not saved");
    }

    private static Date paymentDate(String typed) {
        try {
            return java.sql.Date.valueOf(BillingDates.normalizeIsoDateText(typed, "paymentDate"));
        } catch (IllegalArgumentException notADate) {
            throw new BillingValidationException(
                    "Missing or unparseable 'paymentDate' parameter; payment not saved", notADate);
        }
    }

    private static BigDecimal sum(List<Line> lines, String selection, Function<Line, BigDecimal> value) {
        return lines.stream().filter(line -> line.selection.equals(selection)).map(value)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    /**
     * Atomically apply the payment-save sequence. Any failure rolls back
     * the entire batch.
     *
     * @throws BillingValidationException if the bill row no longer exists
     */
    public void saveThirdPartyPayment(Command cmd) {
        Objects.requireNonNull(cmd, "cmd");

        BillingONCHeader1 cheader1 = bCh1Dao.findForUpdate(cmd.billNo);
        if (cheader1 == null) {
            throw new BillingValidationException(
                    "Bill " + cmd.billNo + " no longer exists; payment not saved");
        }
        requireThirdPartyBill(cheader1, "payment not saved");

        boolean toUpdateChl = false;
        if (cmd.newStatus != null && !cmd.newStatus.equals(cheader1.getStatus())) {
            requireSettlement(cheader1, cmd.newStatus, "payment not saved");
            cheader1.setStatusStrict(cmd.newStatus);
            toUpdateChl = true;
        }

        String demographicNo = cheader1.getDemographicNo().toString();
        Map<Integer, BillingONItem> billItemsById = requireExistingActionableItems(cmd);

        // Read the refunds to date before the header's paid moves: on an imported OSCAR 19
        // invoice they may come from the payment ledger, which checks against that header.
        BigDecimal refundsBefore = cmd.sumRefund.compareTo(BigDecimal.ZERO) > 0
                ? BillingOnRefundTotalResolver.resolve(cmd.billNo, cheader1, bExtDao, bPaymentDao)
                : null;

        // 1. billing_on_ext: net payment key (also bumps header.paid).
        // Refunds reduce the invoice's paid aggregate; the positive refund
        // total is still stored separately below for audit/display.
        if (cmd.sumPaid.compareTo(BigDecimal.ZERO) > 0 || cmd.sumRefund.compareTo(BigDecimal.ZERO) > 0) {
            toUpdateChl = true;
            BigDecimal newPaid = money(cheader1.getPaid())
                    .add(money(cmd.sumPaid))
                    .subtract(money(cmd.sumRefund))
                    .setScale(2, RoundingMode.HALF_UP);
            cheader1.setPaid(newPaid);
            upsertExtKey(cmd.billNo, demographicNo, BillingONExtDao.KEY_PAYMENT, newPaid.toPlainString());
        }
        if (toUpdateChl) {
            bCh1Dao.merge(cheader1);
        }

        // 2. billing_on_ext: discount
        if (cmd.sumDiscount.compareTo(BigDecimal.ZERO) > 0) {
            BigDecimal extDiscount = bExtDao.getAccountVal(cmd.billNo, BillingONExtDao.KEY_DISCOUNT);
            upsertExtKey(cmd.billNo, demographicNo, BillingONExtDao.KEY_DISCOUNT,
                    cmd.sumDiscount.add(extDiscount).toString());
        }
        // 3. billing_on_ext: refund
        if (refundsBefore != null) {
            upsertExtKey(cmd.billNo, demographicNo, BillingONExtDao.KEY_REFUND,
                    cmd.sumRefund.add(refundsBefore).toString());
        }
        // 4. billing_on_ext: credit
        if (cmd.sumCredit.compareTo(BigDecimal.ZERO) > 0) {
            BigDecimal extCredit = bExtDao.getAccountVal(cmd.billNo, BillingONExtDao.KEY_CREDIT);
            upsertExtKey(cmd.billNo, demographicNo, BillingONExtDao.KEY_CREDIT,
                    cmd.sumCredit.add(extCredit).toString());
        }
        // 5. billing_on_ext: pay-method
        upsertExtKey(cmd.billNo, demographicNo, BillingONExtDao.KEY_PAY_METHOD, cmd.paymentTypeIdRaw);

        // 6. billing_on_payment: parent row
        BillingONPayment billPayment = new BillingONPayment();
        billPayment.setBillingOnCheader1(cheader1);
        billPayment.setBillingNo(cmd.billNo);
        billPayment.setCreator(cmd.creatorProviderNo);
        billPayment.setPaymentDate(cmd.paymentDate);
        billPayment.setPaymentTypeId(cmd.paymentTypeId);
        billPayment.setTotal_payment(cmd.sumPaid);
        billPayment.setTotal_discount(cmd.sumDiscount);
        billPayment.setTotal_refund(cmd.sumRefund);
        billPayment.setTotal_credit(cmd.sumCredit);
        bPaymentDao.persist(billPayment);

        // 7. billing_on_item_payment + billing_on_transaction per row
        Timestamp paymentTimestamp = new Timestamp(cmd.paymentDate.getTime());
        for (Line line : cmd.items) {
            if (isActionable(line)) {
                saveLine(line, billItemsById.get(line.itemId), cheader1, billPayment, paymentTimestamp);
            } else if (!SELECTIONS.contains(line.selection)) {
                // Skipped rather than failing the whole batch, but logged: a typo in the form, or a selection that this
                // class does not know yet, must not drop a payment row out of balance silently.
                MiscUtils.getLogger().warn("Skipping payment-save row for itemId={} with unknown selection [{}]",
                        () -> line.itemId, () -> LogSafe.sanitize(line.selection));
            }
        }
    }

    /** One row of billing_on_item_payment and its row of billing_on_transaction, in the column of the selection. */
    private void saveLine(Line line, BillingONItem item, BillingONCHeader1 invoice, BillingONPayment payment, Timestamp paidAt) {
        BillingOnItemPayment itemPayment = new BillingOnItemPayment();
        itemPayment.setBillingOnItemId(line.itemId);
        itemPayment.setBillingOnPaymentId(payment.getId());
        itemPayment.setCh1Id(payment.getBillingNo());
        itemPayment.setPaymentTimestamp(paidAt);
        switch (line.selection) {
            case REFUND -> itemPayment.setRefund(line.amount);
            case CREDIT -> itemPayment.setCredit(line.amount);
            default -> {
                itemPayment.setPaid(line.amount);
                itemPayment.setDiscount(line.discount);
            }
        }
        bItemPaymentDao.persist(itemPayment);

        BillingOnTransaction transaction = bTransactionDao.getTransTemplate(invoice, item, payment, payment.getCreator(),
                itemPayment.getId());
        switch (line.selection) {
            case REFUND -> transaction.setServiceCodeRefund(line.amount);
            case CREDIT -> transaction.setServiceCodeCredit(line.amount);
            default -> {
                transaction.setServiceCodePaid(line.amount);
                transaction.setServiceCodeDiscount(line.discount);
            }
        }
        bTransactionDao.persist(transaction);
    }

    /**
     * Atomically apply a header-status-only update under the same row lock used
     * by full payment saves.
     *
     * @return whether the status has changed
     */
    public boolean updateStatusOnly(int billNo, String newStatus) {
        BillingONCHeader1 cheader1 = bCh1Dao.findForUpdate(billNo);
        if (cheader1 == null) {
            throw new BillingValidationException(
                    "Bill " + billNo + " no longer exists; status not updated");
        }
        requireThirdPartyBill(cheader1, "status not updated");
        if (newStatus == null || newStatus.equals(cheader1.getStatus())) {
            return false;
        }
        requireSettlement(cheader1, newStatus, "status not updated");
        cheader1.setStatusStrict(newStatus);
        bCh1Dao.merge(cheader1);
        return true;
    }

    /** Payments belong to third-party bills; a Ministry (HCP, RMB, WCB) or deleted bill takes none (#7154 F2). */
    private static void requireThirdPartyBill(BillingONCHeader1 header, String outcome) {
        if (!header.acceptsThirdPartyPayments()) {
            throw new BillingValidationException(
                    "Payments can only be recorded on a third-party bill that is not deleted; " + outcome + ".");
        }
    }

    /**
     * The payments window only settles, and only an open or patient-billed bill (or one with no
     * status): a billed (B) or bad-debt (X) bill is not settled from here (#7154 F1).
     */
    private static void requireSettlement(BillingONCHeader1 header, String newStatus, String outcome) {
        if (!BillingONCHeader1.SETTLED.equals(newStatus)) {
            throw new BillingValidationException(
                    "Only Settle can be set from the payments window; " + outcome + ".");
        }
        String current = header.getStatus();
        if (current != null && !current.isBlank()
                && !BillingONCHeader1.OPEN.equals(current) && !"P".equals(current)) {
            throw new BillingValidationException(
                    "This bill cannot be settled from its current status; " + outcome + ".");
        }
    }

    private Map<Integer, BillingONItem> requireExistingActionableItems(Command cmd) {
        Map<Integer, BillingONItem> billItemsById = new HashMap<>();
        for (Line line : cmd.items) {
            if (!isActionable(line)) {
                continue;
            }
            BillingONItem billItem = billItemsById.get(line.itemId);
            if (billItem == null) {
                billItem = bItemDao.find(line.itemId);
                if (billItem == null) {
                    throw new BillingValidationException(
                            "Billing item " + line.itemId + " no longer exists; payment not saved for bill "
                                    + cmd.billNo);
                }
                if (!Objects.equals(billItem.getCh1Id(), cmd.billNo)) {
                    throw new BillingValidationException(
                            "Billing item " + line.itemId + " does not belong to bill " + cmd.billNo
                                    + "; payment not saved");
                }
                if (billItem.isDeleted()) {
                    // A correction keeps the row and marks it. Its payment would count in the total of the invoice, and the
                    // window would not list it any more.
                    throw new BillingValidationException(
                            "Service " + billItem.getServiceCode() + " is not on bill " + cmd.billNo
                                    + " any more; payment not saved. Open the payments window again.");
                }
                billItemsById.put(line.itemId, billItem);
            }
        }
        return billItemsById;
    }

    private static boolean isActionable(Line line) {
        return switch (line.selection) {
            case PAYMENT -> line.amount.signum() != 0 || line.discount.signum() != 0;
            case REFUND, CREDIT -> line.amount.signum() != 0;
            default -> false;
        };
    }

    private void upsertExtKey(int billNo, String demoNo, String key, String value) {
        String billNoStr = Integer.toString(billNo);
        if (thirdPartyService.keyExists(billNoStr, key)) {
            thirdPartyService.updateKeyValue(billNoStr, key, value);
        } else {
            thirdPartyService.add3rdBillExt(billNoStr, demoNo, key, value);
        }
    }

    private static BigDecimal money(BigDecimal value) {
        return value == null ? BigDecimal.ZERO.setScale(2) : value.setScale(2, RoundingMode.HALF_UP);
    }

    /** One row of the payment form, already parsed and validated. */
    public static final class Line {
        public final int itemId;
        /** "payment", "refund", or "credit". Other values are ignored. */
        public final String selection;
        /** payment / refund / credit value (>= 0). */
        public final BigDecimal amount;
        /** discount value (>= 0); meaningful only when selection == "payment". */
        public final BigDecimal discount;

        public Line(int itemId, String selection, BigDecimal amount, BigDecimal discount) {
            this.itemId = itemId;
            this.selection = Objects.requireNonNull(selection, "selection");
            this.amount = Objects.requireNonNull(amount, "amount");
            this.discount = Objects.requireNonNull(discount, "discount");
        }
    }

    /**
     * The payment form, parsed and validated. Holds primitive / immutable values only — no
     * Hibernate-managed entities — so the caller cannot accidentally hand the
     * service a stale entity attached to a different session.
     */
    public static final class Command {
        public final int billNo;
        public final Date paymentDate;
        public final String creatorProviderNo;
        public final int paymentTypeId;
        public final String paymentTypeIdRaw;
        public final BigDecimal sumPaid;
        public final BigDecimal sumDiscount;
        public final BigDecimal sumRefund;
        public final BigDecimal sumCredit;
        /** New header status; null means "leave unchanged". */
        public final String newStatus;
        public final List<Line> items;

        public Command(int billNo,
                       Date paymentDate,
                       String creatorProviderNo,
                       int paymentTypeId,
                       String paymentTypeIdRaw,
                       BigDecimal sumPaid,
                       BigDecimal sumDiscount,
                       BigDecimal sumRefund,
                       BigDecimal sumCredit,
                       String newStatus,
                       List<Line> items) {
            this.billNo = billNo;
            this.paymentDate = Objects.requireNonNull(paymentDate, "paymentDate");
            this.creatorProviderNo = creatorProviderNo;
            this.paymentTypeId = paymentTypeId;
            this.paymentTypeIdRaw = Objects.requireNonNull(paymentTypeIdRaw, "paymentTypeIdRaw");
            this.sumPaid = Objects.requireNonNull(sumPaid, "sumPaid");
            this.sumDiscount = Objects.requireNonNull(sumDiscount, "sumDiscount");
            this.sumRefund = Objects.requireNonNull(sumRefund, "sumRefund");
            this.sumCredit = Objects.requireNonNull(sumCredit, "sumCredit");
            this.newStatus = newStatus;
            this.items = List.copyOf(Objects.requireNonNull(items, "items"));
        }
    }
}
