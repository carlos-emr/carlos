/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
package io.github.carlos_emr.carlos.billings.ca.on;

import io.github.carlos_emr.carlos.commn.dao.BillingONExtDao;
import io.github.carlos_emr.carlos.commn.model.BillingONCHeader1;
import io.github.carlos_emr.carlos.commn.model.BillingONExt;
import io.github.carlos_emr.carlos.commn.model.BillingONPayment;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * The payments recorded on one Ontario invoice, with the amount of each, including the
 * payments OSCAR 19's correction page recorded.
 *
 * <p>CARLOS records the amounts of a payment on its {@code billing_on_payment} row, and keeps
 * the invoice header's {@code paid} equal to the payments less the refunds. OSCAR 19's
 * correction page (and its invoice-creation path) did not: it left the row's totals at zero and
 * stored the amount in a {@code billing_on_ext} {@code payment} or {@code refund} row linked to
 * the payment by {@code payment_id}, while still adding it to (or taking it from) the header's
 * {@code paid}. Imported invoices keep that shape, so reading only the totals counts those
 * payments as nothing.</p>
 *
 * <p>OSCAR 19 also rewrote every {@code payment} and {@code refund} row of an invoice, linked
 * rows included, with running totals whenever its payments window or correction page saved, so
 * a linked amount is not always the amount of that payment. A linked amount is therefore used
 * only when the invoice's payments, read that way, add up to the header's {@code paid}, and no
 * zero-total row links both a {@code payment} and a {@code refund}: a correction-page save
 * recorded one or the other, while a creation payment's rows rewritten with running totals hold
 * both, and those add up to the header whenever the payments are twice the refunds. When either
 * test fails, those payments are listed with no amount ({@link #amountsConfirmed()} is false),
 * {@link #netPaid()} falls back to the header's {@code paid}, which both OSCAR 19 and CARLOS kept
 * up to date, and the invoice totals ({@link #paid()}, {@link #refunds()}) count what those
 * payments add up to, taken from the header, so a balance worked out from them is still right.</p>
 *
 * <p>For an invoice CARLOS recorded, nothing changes: every row carries its totals, and
 * {@link #netPaid()} is the payments less the refunds, as before. One exception: invoice
 * creation links its ext rows to the creation payment, and before this ledger CARLOS rewrote
 * those rows with running totals. An invoice created unpaid and paid before then has a
 * zero-total creation payment whose linked {@code payment} holds the running total, so its
 * payments read as unconfirmed; the invoice totals still come out right.</p>
 *
 * @since 2026-12-09
 */
public final class BillingPaymentLedger {

    private static final BigDecimal ZERO = BigDecimal.ZERO.setScale(2);

    /**
     * One payment row with the amounts CARLOS counts for it.
     *
     * @param payment         the {@code billing_on_payment} row
     * @param paid            amount paid
     * @param discount        amount written off
     * @param refund          amount refunded
     * @param credit          amount credited
     * @param recordedByOscar19 true when the row has no amount of its own that can be confirmed:
     *                        one of OSCAR 19's zero-total payments, whose amount is held in a
     *                        linked {@code billing_on_ext} row, or the creation payment of a
     *                        CARLOS invoice paid before the ledger existed
     */
    public record Entry(BillingONPayment payment, BigDecimal paid, BigDecimal discount,
                        BigDecimal refund, BigDecimal credit, boolean recordedByOscar19) {
        /** Payments less refunds for this row. */
        public BigDecimal net() {
            return paid.subtract(refund);
        }
    }

    private final List<Entry> entries;
    private final BigDecimal netPaid;
    private final boolean amountsConfirmed;
    /** Net received that no listed entry carries: zero unless amounts are unconfirmed. */
    private final BigDecimal unlisted;

    private BillingPaymentLedger(List<Entry> entries, BigDecimal netPaid, boolean amountsConfirmed) {
        this.entries = Collections.unmodifiableList(entries);
        this.netPaid = netPaid;
        this.amountsConfirmed = amountsConfirmed;
        this.unlisted = amountsConfirmed ? ZERO : netPaid.subtract(net(entries));
    }

    /**
     * Reads the payments of one invoice.
     *
     * @param header   the invoice; its {@code paid} decides whether OSCAR 19 amounts are used
     * @param payments the invoice's payment rows with their {@code billingONExtItems} loaded
     *                 (for instance from
     *                 {@code BillingONPaymentDao#find3rdPartyPaymentsByBillingNoWithExtItems}),
     *                 in the order the caller wants them listed
     * @return the ledger, never {@code null}
     */
    public static BillingPaymentLedger of(BillingONCHeader1 header, List<BillingONPayment> payments) {
        List<BillingONPayment> rows = payments == null ? List.of() : payments;
        List<Entry> recorded = new ArrayList<>(rows.size());
        List<Entry> withOscar19Amounts = new ArrayList<>(rows.size());
        boolean anyOscar19 = false;
        boolean oscar19Readable = true;
        for (BillingONPayment row : rows) {
            boolean noTotals = hasNoTotals(row);
            LinkedAmount paid = noTotals ? linkedAmount(row, BillingONExtDao.KEY_PAYMENT) : LinkedAmount.ABSENT;
            LinkedAmount refund = noTotals ? linkedAmount(row, BillingONExtDao.KEY_REFUND) : LinkedAmount.ABSENT;
            if (paid.present() || refund.present()) {
                anyOscar19 = true;
                // One correction-page save recorded a payment or a refund, never both. A row
                // linking both is a creation payment whose rows were rewritten with the invoice's
                // running totals, which can happen to add up to the header (paid twice the
                // refunds), so its amounts are never taken as that payment's.
                oscar19Readable &= paid.readable() && refund.readable()
                        && !(paid.present() && refund.present());
                recorded.add(new Entry(row, ZERO, ZERO, ZERO, ZERO, true));
                withOscar19Amounts.add(new Entry(row, paid.amount(), ZERO, refund.amount(), ZERO, true));
            } else {
                Entry fromTotals = new Entry(row, money(row.getTotal_payment()), money(row.getTotal_discount()),
                        money(row.getTotal_refund()), money(row.getTotal_credit()), false);
                recorded.add(fromTotals);
                withOscar19Amounts.add(fromTotals);
            }
        }

        if (!anyOscar19) {
            return new BillingPaymentLedger(recorded, net(recorded), true);
        }
        BigDecimal headerPaid = header == null ? null : header.getPaid();
        BigDecimal candidate = net(withOscar19Amounts);
        if (oscar19Readable && headerPaid != null && candidate.compareTo(headerPaid) == 0) {
            return new BillingPaymentLedger(withOscar19Amounts, candidate, true);
        }
        return new BillingPaymentLedger(recorded, headerPaid == null ? net(recorded) : money(headerPaid), false);
    }

    /** The payment rows in the order given, with the amounts counted for each. */
    public List<Entry> entries() {
        return entries;
    }

    /** The entry for one payment row, or {@code null} when it is not on this invoice. */
    public Entry entry(Integer paymentId) {
        if (paymentId == null) {
            return null;
        }
        for (Entry entry : entries) {
            if (paymentId.equals(entry.payment().getId())) {
                return entry;
            }
        }
        return null;
    }

    /**
     * What has been received on the invoice: payments less refunds. This is the header's
     * {@code paid} when OSCAR 19 payments could not be read ({@link #amountsConfirmed()} false).
     */
    public BigDecimal netPaid() {
        return netPaid;
    }

    /**
     * Total paid on the invoice. When {@link #amountsConfirmed()} is false this also counts what
     * the unconfirmed OSCAR 19 payments add up to (the header's {@code paid} less the listed
     * entries) when that is a payment, so it can exceed the sum of the entries.
     */
    public BigDecimal paid() {
        return entries.stream().map(Entry::paid).reduce(ZERO, BigDecimal::add).add(unlisted.max(ZERO));
    }

    /**
     * Total refunded on the invoice. When {@link #amountsConfirmed()} is false this also counts
     * what the unconfirmed OSCAR 19 payments add up to when that is a refund (a negative net).
     */
    public BigDecimal refunds() {
        return entries.stream().map(Entry::refund).reduce(ZERO, BigDecimal::add).add(unlisted.min(ZERO).negate());
    }

    /** Total of the listed discounts. */
    public BigDecimal discounts() {
        return entries.stream().map(Entry::discount).reduce(ZERO, BigDecimal::add);
    }

    /** Total of the listed credits. */
    public BigDecimal credits() {
        return entries.stream().map(Entry::credit).reduce(ZERO, BigDecimal::add);
    }

    /**
     * What is still owed on the invoice: {@code total - netPaid() - discounts() + credits()},
     * rounded to cents. This is the one balance rule for a third-party invoice: the payments
     * window, the correction page, Billing History and the PDF {@code balance_owing} all use it,
     * so a refunded payment counts as owed again everywhere. It uses {@link #netPaid()}, so it is
     * right when {@link #amountsConfirmed()} is false too.
     *
     * @param total the invoice total; {@code null} counts as zero
     * @return the balance, scale 2; negative when the invoice is overpaid
     */
    public BigDecimal balance(BigDecimal total) {
        return (total == null ? BigDecimal.ZERO : total)
                .subtract(netPaid)
                .subtract(discounts())
                .add(credits())
                .setScale(2, RoundingMode.HALF_UP);
    }

    /**
     * False when the invoice holds OSCAR 19 payments whose amounts could not be confirmed: those
     * entries then carry no amount, while {@link #netPaid()}, {@link #paid()} and
     * {@link #refunds()} still count what they add up to.
     */
    public boolean amountsConfirmed() {
        return amountsConfirmed;
    }

    private static BigDecimal net(List<Entry> entries) {
        BigDecimal total = ZERO;
        for (Entry entry : entries) {
            total = total.add(entry.net());
        }
        return total;
    }

    /**
     * Whether every total on the row is zero, as on a payment OSCAR 19's correction page
     * recorded. A caller holding only some of an invoice's rows uses this to decide whether it
     * needs the whole ledger.
     */
    public static boolean hasNoTotals(BillingONPayment row) {
        return isZero(row.getTotal_payment()) && isZero(row.getTotal_refund())
                && isZero(row.getTotal_discount()) && isZero(row.getTotal_credit());
    }

    private static boolean isZero(BigDecimal value) {
        return value == null || value.signum() == 0;
    }

    private static BigDecimal money(BigDecimal value) {
        return value == null ? ZERO : value.setScale(2, RoundingMode.HALF_UP);
    }

    /** A linked amount: absent, readable, or present but not a number. */
    private record LinkedAmount(boolean present, boolean readable, BigDecimal amount) {
        static final LinkedAmount ABSENT = new LinkedAmount(false, true, ZERO);
    }

    /**
     * The newest non-blank value of {@code key} linked to this payment. Zero counts as absent,
     * so a row whose linked amount is zero is read from its totals like any other.
     */
    private static LinkedAmount linkedAmount(BillingONPayment row, String key) {
        List<BillingONExt> items = row.getBillingONExtItems();
        if (items == null) {
            return LinkedAmount.ABSENT;
        }
        BillingONExt newest = null;
        for (BillingONExt item : items) {
            if (item == null || !key.equals(item.getKeyVal()) || item.getValue() == null
                    || item.getValue().isBlank()) {
                continue;
            }
            if (newest == null || compareIds(item, newest) > 0) {
                newest = item;
            }
        }
        if (newest == null) {
            return LinkedAmount.ABSENT;
        }
        try {
            BigDecimal amount = new BigDecimal(newest.getValue().trim());
            if (amount.signum() == 0) {
                return LinkedAmount.ABSENT;
            }
            return new LinkedAmount(true, true, amount.setScale(2, RoundingMode.HALF_UP));
        } catch (NumberFormatException | ArithmeticException _) {
            return new LinkedAmount(true, false, ZERO);
        }
    }

    /** Orders by id, a row not yet persisted (null id) first. */
    private static int compareIds(BillingONExt a, BillingONExt b) {
        Integer x = a.getId();
        Integer y = b.getId();
        if (x == null) {
            return y == null ? 0 : -1;
        }
        if (y == null) {
            return 1;
        }
        return x.compareTo(y);
    }
}
