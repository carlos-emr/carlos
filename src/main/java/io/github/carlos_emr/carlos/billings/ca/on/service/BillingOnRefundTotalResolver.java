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
import java.util.Optional;

import io.github.carlos_emr.carlos.billings.ca.on.BillingPaymentLedger;
import io.github.carlos_emr.carlos.commn.dao.BillingONExtDao;
import io.github.carlos_emr.carlos.commn.dao.BillingONPaymentDao;
import io.github.carlos_emr.carlos.commn.model.BillingONCHeader1;

/**
 * Works out an Ontario invoice's refunds to date, the value its {@code refund} account row
 * should hold.
 *
 * <p>CARLOS keeps that total in the invoice-level {@code refund} row (no {@code payment_id}),
 * and it is read from there whenever the invoice has one. An imported OSCAR 19 invoice may
 * have none: OSCAR 19's correction page stored each refund's amount in a {@code refund} row
 * linked to that refund's zero-total payment, one row per refund. Reading the newest of those
 * rows ({@link BillingONExtDao#getAccountVal}) gives the last refund alone, so the first
 * CARLOS write would store too small a total. When the invoice's {@link BillingPaymentLedger}
 * confirms the linked amounts, its {@link BillingPaymentLedger#refunds()} is the total.</p>
 *
 * <p>When the ledger cannot confirm them, OSCAR 19 had rewritten the linked rows with running
 * totals (its payments window and correction save set every {@code refund} row of the invoice
 * to one value), so the newest linked row is the best figure there is and is used as before.</p>
 *
 * <p>Only {@code refund} needs this. OSCAR 19 linked {@code payment}, {@code refund},
 * {@code payDate}, {@code payMethod} and {@code provider_no} rows to a correction-page payment
 * ({@code BillingONPaymentDaoImpl.addPaymentItems} in the OSCAR 19 code), never
 * {@code discount} or {@code credit}; those it wrote by rewriting every row of the key with the
 * running total, so their newest row is already the invoice's value. The invoice's paid total
 * is read from the header, which OSCAR 19 kept current.</p>
 *
 * @since 2026-12-09
 */
public final class BillingOnRefundTotalResolver {

    private BillingOnRefundTotalResolver() {
    }

    /**
     * The invoice's refunds to date. Call it before recording a new payment or refund and
     * before changing the header's {@code paid}: the ledger checks the linked amounts against
     * the header, so a header already moved by an unrecorded payment reads as unconfirmed.
     *
     * @param billingNo  the invoice number
     * @param invoice    the invoice, with its current {@code paid}
     * @param extDao     reads the invoice's {@code refund} rows
     * @param paymentDao reads the invoice's payments for the ledger
     * @return the refunds to date, never {@code null}
     * @throws io.github.carlos_emr.carlos.billings.ca.on.validator.BillingValidationException
     *         when the stored {@code refund} row it falls back to is not an amount
     */
    public static BigDecimal resolve(int billingNo, BillingONCHeader1 invoice, BillingONExtDao extDao,
                                     BillingONPaymentDao paymentDao) {
        return fromLinkedRefunds(billingNo, invoice, extDao, paymentDao)
                .orElseGet(() -> extDao.getAccountVal(billingNo, BillingONExtDao.KEY_REFUND));
    }

    /**
     * The refunds to date when they come from the payment ledger rather than a stored
     * {@code refund} row: the invoice has no invoice-level {@code refund} row and its ledger
     * confirms the linked OSCAR 19 amounts. Empty otherwise, when the stored row is the value.
     * For a page that reads the stored row its own way and must not fail on a corrupt one.
     *
     * @param billingNo  the invoice number
     * @param invoice    the invoice, with its current {@code paid}
     * @param extDao     reads the invoice's {@code refund} rows
     * @param paymentDao reads the invoice's payments for the ledger
     * @return the ledger's refunds, or empty when the stored row is the value
     */
    public static Optional<BigDecimal> fromLinkedRefunds(int billingNo, BillingONCHeader1 invoice,
                                                         BillingONExtDao extDao, BillingONPaymentDao paymentDao) {
        if (!extDao.findInvoiceRows(billingNo, BillingONExtDao.KEY_REFUND).isEmpty()) {
            return Optional.empty();
        }
        BillingPaymentLedger ledger = BillingPaymentLedger.of(invoice,
                paymentDao.find3rdPartyPaymentsByBillingNoWithExtItems(billingNo));
        return ledger.amountsConfirmed() ? Optional.of(ledger.refunds()) : Optional.empty();
    }
}
