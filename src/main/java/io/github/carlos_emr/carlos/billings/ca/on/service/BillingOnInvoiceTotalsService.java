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
package io.github.carlos_emr.carlos.billings.ca.on.service;

import java.math.BigDecimal;
import java.util.List;

import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.billings.ca.on.BillingPaymentLedger;
import io.github.carlos_emr.carlos.commn.dao.BillingONCHeader1Dao;
import io.github.carlos_emr.carlos.commn.dao.BillingONPaymentDao;
import io.github.carlos_emr.carlos.commn.model.BillingONCHeader1;
import io.github.carlos_emr.carlos.commn.model.BillingONPayment;
import io.github.carlos_emr.carlos.utility.MiscUtils;

/**
 * Cross-DAO financial calculations on Ontario billing invoices.
 *
 * <p>Houses operations that need data beyond a single header — currently
 * only {@link #calculateBalanceOwing}, which loads payments via
 * {@link BillingONPaymentDao}. The simpler "sum the active items"
 * recompute moved to {@link BillingONCHeader1#recomputeTotalFromItems()}
 * since it's pure arithmetic on the entity's own collection.</p>
 *
 * <p>Read-only and side-effect-free. Callers decide whether to mutate
 * the entity and persist; this class never sets fields or merges.</p>
 *
 * @since 2026-04-27
 */
@Service
@org.springframework.transaction.annotation.Transactional(readOnly = true)
public class BillingOnInvoiceTotalsService {

    private final BillingONCHeader1Dao headerDao;
    private final BillingONPaymentDao paymentDao;

    public BillingOnInvoiceTotalsService(BillingONCHeader1Dao headerDao,
                                            BillingONPaymentDao paymentDao) {
        this.headerDao = headerDao;
        this.paymentDao = paymentDao;
    }

    /**
     * @return {@code total - paidTotal + refundTotal} for the invoice, or
     *         {@code null} if the invoice doesn't resolve.
     */
    public BigDecimal calculateBalanceOwing(Integer invoiceNo) {
        BillingONCHeader1 header = headerDao.find(invoiceNo);
        if (header == null) {
            MiscUtils.getLogger().error("Cannot find BillingONCHeader1 JPA Entity for Invoice No." + invoiceNo);
            return null;
        }
        List<BillingONPayment> paymentRecords = paymentDao.find3rdPartyPayRecordsByBill(header);
        BigDecimal paidTotal = BillingONPaymentDao.calculatePaymentTotal(paymentRecords);
        BigDecimal refundTotal = BillingONPaymentDao.calculateRefundTotal(paymentRecords);
        return header.getTotal().subtract(paidTotal).add(refundTotal);
    }

    /**
     * The third-party ledger balance of the invoice, the figure the staff payments screen shows (see
     * {@link #ledgerBalance}). Unlike {@link #calculateBalanceOwing} it counts discounts and credits,
     * and it reads the payments through {@link BillingPaymentLedger}, so it also counts the payments
     * OSCAR 19's correction page recorded with zero totals. It is the amount a patient may be asked
     * to pay.
     *
     * @return the balance, or {@code null} if the invoice doesn't resolve
     */
    public BigDecimal calculateLedgerBalance(Integer invoiceNo) {
        BillingONCHeader1 header = headerDao.find(invoiceNo);
        if (header == null) {
            return null;
        }
        BillingPaymentLedger ledger = BillingPaymentLedger.of(header,
                paymentDao.find3rdPartyPaymentsByBillingNoWithExtItems(invoiceNo));
        return ledgerBalance(header.getTotal(), ledger);
    }

    /**
     * The one definition of an invoice's third-party balance, shared by the staff payments screen and
     * the patient-portal payment request: {@code total - paid - discounts + credits}, read from the
     * ledger. A discount (write-off) reduces what is owed just as a payment does, so a $100 invoice
     * with $80 paid and a $20 discount owes $0.00. Anything that asks a patient for money must use
     * this figure, never the payment total alone.
     *
     * @param invoiceTotal the invoice header's total; {@code null} counts as zero
     * @param ledger       the invoice's payments
     * @return the balance; negative when the invoice is overpaid
     */
    public static BigDecimal ledgerBalance(BigDecimal invoiceTotal, BillingPaymentLedger ledger) {
        BigDecimal total = invoiceTotal == null ? BigDecimal.ZERO : invoiceTotal;
        return total.subtract(ledger.paid()).subtract(ledger.discounts()).add(ledger.credits());
    }

}
