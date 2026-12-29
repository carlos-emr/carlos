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
import java.util.Date;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.billings.ca.on.BillingPaymentLedger;
import io.github.carlos_emr.carlos.billings.ca.on.validator.BillingValidationException;
import io.github.carlos_emr.carlos.commn.dao.BillingONCHeader1Dao;
import io.github.carlos_emr.carlos.commn.dao.BillingONExtDao;
import io.github.carlos_emr.carlos.commn.dao.BillingONPaymentDao;
import io.github.carlos_emr.carlos.commn.dao.BillingOnItemPaymentDao;
import io.github.carlos_emr.carlos.commn.model.BillingONCHeader1;
import io.github.carlos_emr.carlos.commn.model.BillingONExt;
import io.github.carlos_emr.carlos.commn.model.BillingONPayment;

/**
 * Atomic deletion of a third-party payment row, its item-payment allocation
 * rows, and the cascading header / ext updates. These writes
 * (item-payment delete, payment.remove, header.merge, ext payment-key update,
 * ext refund-key update) used to live inline in
 * {@code BillingOnPaymentsController.deletePayment} with no @Transactional
 * boundary — a mid-sequence failure left the header `paid` total stale, the
 * item-payment allocations orphaned, and the ext keys out of sync with the
 * underlying payment table.
 *
 * <p>Lifting them into a single {@code @Transactional} method gives us
 * rollback semantics: if any of the writes fails, none of them takes
 * effect.</p>
 *
 * @since 2026-04-30
 */
@Service
@Transactional
public class BillingPaymentDeletionService {

    // These linked rows describe one receipt. Creation and imported rows can also link invoice details to it.
    private static final Set<String> RECEIPT_KEYS = Set.of(BillingONExtDao.KEY_PAYMENT, BillingONExtDao.KEY_REFUND,
            BillingONExtDao.KEY_DISCOUNT, BillingONExtDao.KEY_CREDIT, BillingONExtDao.KEY_PAY_DATE, BillingONExtDao.KEY_PAY_METHOD);

    private final BillingONPaymentDao billingONPaymentDao;
    private final BillingONCHeader1Dao billingClaimDao;
    private final BillingONExtDao billingONExtDao;
    private final BillingOnItemPaymentDao billingOnItemPaymentDao;

    public BillingPaymentDeletionService(BillingONPaymentDao billingONPaymentDao,
                                         BillingONCHeader1Dao billingClaimDao,
                                         BillingONExtDao billingONExtDao,
                                         BillingOnItemPaymentDao billingOnItemPaymentDao) {
        this.billingONPaymentDao = billingONPaymentDao;
        this.billingClaimDao = billingClaimDao;
        this.billingONExtDao = billingONExtDao;
        this.billingOnItemPaymentDao = billingOnItemPaymentDao;
    }

    /**
     * Atomically delete a third-party payment and rebalance the header /
     * ext-keys: the invoice's {@code payment} and {@code refund}, and its
     * {@code discount} and {@code credit} less what this payment carried.
     * Throws (so the surrounding tx rolls back) if the payment id is unknown.
     *
     * @return the bill the payment was taken off and that bill's patient (null when the bill has
     *         none), so the caller can audit the deletion once it has committed
     * @throws PaymentNotFoundException when no payment row exists for {@code paymentId}
     * @throws BillingValidationException before any write when the bill is a Ministry or deleted bill,
     *         when ownership or the payment amount cannot be confirmed, or when deleting it would leave the invoice's net paid below zero
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public DeletedPayment deletePayment(int paymentId) {
        // With MariaDB's default REPEATABLE READ, the owner lookup would establish a
        // snapshot before obtaining the invoice lock and hide a writer that wins it.
        billingONPaymentDao.requireReadCommittedForDeletion();
        Date now = new Date();
        BillingONPayment payment = billingONPaymentDao.find(paymentId);
        if (payment == null) {
            throw new PaymentNotFoundException(paymentId);
        }
        Integer billingNo = payment.getBillingNo();
        if (billingNo == null && payment.getBillingONCheader1() != null) {
            billingNo = payment.getBillingONCheader1().getId();
        }
        if (billingNo == null) {
            throw new IllegalStateException("BillingONPayment paymentId=" + paymentId
                    + " is missing its parent billing number");
        }
        BillingONCHeader1 ch1 = billingClaimDao.findForUpdate(billingNo);
        if (ch1 == null) {
            throw new IllegalStateException("BillingONCHeader1 billingNo=" + billingNo
                    + " not found for paymentId=" + paymentId);
        }
        if (!ch1.acceptsThirdPartyPayments()) {
            // A refund row left on a bill that moved back to the Ministry stays here until the
            // bill is third-party again (#7154 F2).
            throw new BillingValidationException("Payments on a Ministry or deleted bill cannot be deleted here.");
        }

        // Check before hydrating the extensions. Older schemas allow a null billing number,
        // which the primitive field in BillingONExt cannot load.
        if (billingONExtDao.hasUnownedExtensionForPayment(paymentId, billingNo)) {
            throw new BillingValidationException(
                    "This payment has extension records that cannot be matched to its invoice. It was not deleted.");
        }

        // Read the invoice's payments before the row goes, so a payment OSCAR 19's correction
        // page recorded (zero totals, amount on a linked ext row) is still counted.
        BillingPaymentLedger ledger = BillingPaymentLedger.of(ch1,
                billingONPaymentDao.find3rdPartyPaymentsByBillingNoWithExtItems(billingNo));
        BillingPaymentLedger.Entry removed = ledger.entry(paymentId);
        if (removed == null) {
            // The locked invoice's fresh payment query excludes a payment deleted
            // or moved while this request was waiting for the invoice lock.
            throw new PaymentNotFoundException(paymentId);
        }
        if (removed.recordedByOscar19() && !ledger.amountsConfirmed()) {
            // A zero-total payment whose linked amount was later overwritten with running totals
            // (by OSCAR 19, or by CARLOS before the ledger): its amount is not known, and taking
            // it off the invoice would leave the balance wrong. The message names no system,
            // since the row may be a CARLOS creation payment as well as an imported one.
            throw new BillingValidationException("The amount of this payment cannot be confirmed from"
                    + " its stored records, so it cannot be deleted. Record a refund for it instead.");
        }

        BigDecimal removedNet = removed.net();
        BigDecimal removedRefund = removed.refund();
        BigDecimal netPaid = ledger.netPaid().subtract(removedNet).setScale(2, RoundingMode.HALF_UP);
        if (netPaid.signum() < 0) {
            // Deleting a payment that later refunds were taken from would leave the invoice with
            // less than nothing received. getAccountVal refuses a negative stored payment, so
            // writing one would break every later read of the invoice (#7154 C1).
            throw new BillingValidationException("Delete the refunds recorded after this payment first.");
        }

        if (billingOnItemPaymentDao.hasUnownedAllocationForPayment(paymentId, billingNo)) {
            throw new BillingValidationException(
                    "This payment has item allocations that cannot be matched to its invoice. It was not deleted.");
        }

        // Read invoice account amounts before the cascade can remove a linked fallback row.
        // With unconfirmed OSCAR 19 amounts the ledger cannot say which refunds they hold, so the
        // invoice's own refund value keeps them and only this payment's refund comes off it.
        BigDecimal refundBefore = ledger.amountsConfirmed()
                ? ledger.refunds()
                : billingONExtDao.getAccountVal(billingNo, BillingONExtDao.KEY_REFUND);
        // Never below zero: getAccountVal refuses a negative stored refund, so writing one would
        // break every later refund read on the invoice. It can only go negative when the stored
        // value already disagrees with the payment rows.
        BigDecimal refund = refundBefore.subtract(removedRefund).max(BigDecimal.ZERO)
                .setScale(2, RoundingMode.HALF_UP);
        retainInvoiceDetails(removed.payment(), billingNo);
        reduceAccountVal(billingNo, ch1.getDemographicNo(), BillingONExtDao.KEY_DISCOUNT, removed.discount(), now);
        reduceAccountVal(billingNo, ch1.getDemographicNo(), BillingONExtDao.KEY_CREDIT, removed.credit(), now);
        billingOnItemPaymentDao.deleteByPaymentId(paymentId);
        billingONPaymentDao.remove(paymentId);
        ch1.setPaid(netPaid);
        billingClaimDao.merge(ch1);

        // Use BigDecimal.toPlainString() rather than NumberFormat.getCurrencyInstance().
        // The legacy code used the platform-default currency formatter and stripped
        // a literal "$" — on a non-CA-locale JVM that stored "€1,234.56" into
        // billing_on_ext, then the read path's `new BigDecimal(ext.getValue())`
        // threw NumberFormatException. Plain decimal with 2-place scaling matches
        // the format other paths use to write into this column.
        billingONExtDao.setExtItem(billingNo, ch1.getDemographicNo(),
                BillingONExtDao.KEY_PAYMENT,
                netPaid.toPlainString(),
                now, '1');
        billingONExtDao.setExtItem(billingNo, ch1.getDemographicNo(),
                BillingONExtDao.KEY_REFUND,
                refund.toPlainString(),
                now, '1');
        return new DeletedPayment(billingNo, ch1.getDemographicNo());
    }

    private void retainInvoiceDetails(BillingONPayment payment, int billingNo) {
        var linked = payment.getBillingONExtItems();
        if (linked.stream().allMatch(BillingPaymentDeletionService::isReceiptField)) {
            return;
        }

        // The DAO orders linked values first and invoice-level values last, in ascending ID within each
        // group. Detach only the effective metadata of each key/status, so an old linked value cannot
        // shadow a later edit or a value on a surviving payment once it becomes invoice-level.
        Map<InvoiceField, Integer> effective = new HashMap<>();
        for (BillingONExt ext : billingONExtDao.getClaimExtItems(billingNo)) {
            if (!isReceiptField(ext)) {
                effective.put(InvoiceField.of(ext), ext.getId());
            }
        }
        linked.removeIf(ext -> {
            if (isReceiptField(ext) || !Objects.equals(effective.get(InvoiceField.of(ext)), ext.getId())) {
                return false;
            }
            ext.setPaymentId(null);
            return true;
        });
    }

    private static boolean isReceiptField(BillingONExt ext) {
        String key = ext.getKeyVal();
        return key != null && RECEIPT_KEYS.contains(key);
    }

    private record InvoiceField(String key, char status) {
        private static InvoiceField of(BillingONExt ext) {
            // The total's account reader considers both statuses and prefers the invoice-level row.
            return new InvoiceField(ext.getKeyVal(), BillingONExtDao.KEY_TOTAL.equals(ext.getKeyVal()) ? ' ' : ext.getStatus());
        }
    }

    /**
     * What a committed deletion removed a payment from, for the caller's audit row: the invoice
     * and its patient (null when the invoice has none). Carries no amounts.
     */
    public record DeletedPayment(int billingNo, Integer demographicNo) {
    }

    /**
     * Takes {@code removed} off the invoice's {@code key} value, never below zero (as for the
     * refund above: {@code getAccountVal} refuses a negative stored amount). Writes nothing when
     * the deleted payment carried none of it.
     */
    private void reduceAccountVal(int billingNo, Integer demographicNo, String key, BigDecimal removed, Date now) {
        if (removed.signum() == 0) {
            return;
        }
        BigDecimal remaining = billingONExtDao.getAccountVal(billingNo, key).subtract(removed)
                .max(BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
        billingONExtDao.setExtItem(billingNo, demographicNo, key, remaining.toPlainString(), now, '1');
    }

    /**
     * Distinct exception so the calling controller can render the up-to-date
     * payment list (a likely concurrent-edit / stale-page scenario) rather
     * than the generic failure page that any other DAO error would produce.
     * {@link io.github.carlos_emr.carlos.billings.ca.on.web.BillingOnPaymentsController#deletePayment}
     * catches this explicitly.
     */
    public static class PaymentNotFoundException extends RuntimeException {
        private static final long serialVersionUID = 1L;
        public PaymentNotFoundException(int paymentId) {
            super(String.format("BillingONPayment paymentId=%d not found", paymentId));
        }
    }
}
